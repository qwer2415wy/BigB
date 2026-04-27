import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.swing.SwingWorker;

class VideoProcessingPipeline extends SwingWorker<Void, PipelineEvent> {
    interface Listener {
        void onStatus(String status, int progress);

        void onLog(String message);

        void onCompleted();

        void onFailed(Exception exception);
    }

    private final ProcessingRequest request;
    private final Listener listener;

    VideoProcessingPipeline(ProcessingRequest request, Listener listener) {
        this.request = request;
        this.listener = listener;
    }

    @Override
    protected Void doInBackground() throws Exception {
        final int totalSteps = 6;

        publishStepStatus(1, totalSteps, "初始化處理流程", 3);
        publish(PipelineEvent.log("[Step 1/6] 開始建立處理請求"));
        publish(PipelineEvent.log("主片：" + filePath(request.mainVideo)));
        publish(PipelineEvent.log("預告片：" + filePath(request.previewVideo)));
        publish(PipelineEvent.log("輸出：" + filePath(request.outputVideo)));
        publish(PipelineEvent.log("使用演員：" + request.actor));

        DependencyManager dependencyManager = new DependencyManager();
        dependencyManager.setProgressListener(new DependencyManager.ProgressListener() {
            @Override
            public void onMessage(String message) {
                publish(PipelineEvent.log(message));
            }

            @Override
            public void onProgress(String label, int percent) {
                int mappedProgress = 8 + (int) Math.round(percent * 0.22);
                publish(PipelineEvent.status("狀態：" + label + " " + percent + "%", mappedProgress));
            }
        });

        publishStepStatus(2, totalSteps, "檢查依賴", 8);
        autoPrepareDependencies(dependencyManager);
        publish(PipelineEvent.log("FFmpeg 可用：" + dependencyManager.getFFmpegPath()));

        boolean whisperReady = dependencyManager.checkWhisper() && dependencyManager.checkWhisperModel("base");
        if (whisperReady) {
            publish(PipelineEvent.log("Whisper 可用：" + dependencyManager.getWhisperPath()));
        } else {
            publish(PipelineEvent.log("Whisper 尚未就緒，將使用靜音偵測與預設裁切策略。"));
        }

        boolean useGpu = dependencyManager.hasEncoder("h264_nvenc");
        publish(PipelineEvent.log(useGpu
                ? "偵測到 NVIDIA NVENC，將使用硬編碼。"
                : "未偵測到可用 NVENC，改用 libx264 軟編碼。"));

        publishStepStatus(3, totalSteps, "分析預告片", 15);
        TrimResult previewTrim = analyzeVideo(request.previewVideo, "Preview", dependencyManager, whisperReady, 15, 35);

        publishStepStatus(4, totalSteps, "分析正片", 40);
        TrimResult mainTrim = analyzeVideo(request.mainVideo, "Main", dependencyManager, whisperReady, 40, 70);

        publishStepStatus(5, totalSteps, "建立輸出命令", 80);
        int enabledAssets = countEnabledAssets(request.actor.assets);
        publish(PipelineEvent.log("已讀取演員關鍵字：開場 " + request.actor.startKeywords.size()
                + " 組，結尾 " + request.actor.endKeywords.size() + " 組。"));
        publish(PipelineEvent.log("已套用演員素材設定：總數 " + request.actor.assetCount()
                + "，啟用 " + enabledAssets + "。"));

        CommandBuilder commandBuilder = new CommandBuilder();
        commandBuilder.setExecutable(dependencyManager.getFFmpegPath());
        commandBuilder.setEncoder(useGpu ? "h264_nvenc" : "libx264");
        if (request.previewVideo != null) {
            commandBuilder.setPreview(request.previewVideo.getAbsolutePath(), previewTrim.start, previewTrim.end);
        }
        commandBuilder.setMainVideo(request.mainVideo.getAbsolutePath(), mainTrim.start, mainTrim.end);
        commandBuilder.setActorAssets(request.actor.assets);
        commandBuilder.setOutput(request.outputVideo.getAbsolutePath());

        String renderCommand = commandBuilder.build();
        publishStepStatus(6, totalSteps, "執行最終輸出", 90);
        publish(PipelineEvent.log("[Step 6/6] 執行最終轉檔命令..."));
        CommandResult renderResult = runShellCommand(renderCommand);
        if (renderResult.exitCode != 0) {
            String tail = tailText(renderResult.output, 20);
            throw new IllegalStateException("最終輸出失敗，退出碼=" + renderResult.exitCode
                    + (tail.isEmpty() ? "" : "\n" + tail));
        }

        publish(PipelineEvent.status("流程完成（6/6）", 100));
        publish(PipelineEvent.log("輸出完成：" + request.outputVideo.getAbsolutePath()));
        return null;
    }

    @Override
    protected void process(List<PipelineEvent> chunks) {
        for (PipelineEvent event : chunks) {
            if (event.status != null && event.progress >= 0) {
                listener.onStatus(event.status, event.progress);
            }
            if (event.logLine != null) {
                listener.onLog(event.logLine);
            }
        }
    }

    @Override
    protected void done() {
        try {
            get();
            listener.onCompleted();
        } catch (Exception exception) {
            Throwable cause = exception.getCause() == null ? exception : exception.getCause();
            if (cause instanceof Exception) {
                listener.onFailed((Exception) cause);
            } else {
                listener.onFailed(new RuntimeException(cause));
            }
        }
    }

    private int countEnabledAssets(List<AssetConfigData> assets) {
        int count = 0;
        for (AssetConfigData asset : assets) {
            if (asset.enabled) {
                count++;
            }
        }
        return count;
    }

    private String filePath(File file) {
        return file == null ? "未提供" : file.getAbsolutePath();
    }

    private void publishStepStatus(int step, int total, String label, int progress) {
        publish(PipelineEvent.status("狀態：" + label + " (" + step + "/" + total + ")", progress));
        publish(PipelineEvent.log("[Step " + step + "/" + total + "] " + label));
    }

    private TrimResult analyzeVideo(
            File video,
            String label,
            DependencyManager dependencyManager,
            boolean whisperReady,
            int minProgress,
            int maxProgress) throws Exception {
        if (video == null) {
            publish(PipelineEvent.log(label + "：未提供，略過分析。"));
            return new TrimResult(0.0, -1.0, 0.0);
        }

        publish(PipelineEvent.log("--- 分析 " + label + " ---"));
        double duration = probeDuration(video, dependencyManager.getFFprobePath());
        final double headSize = 5.0;
        final double tailSize = 10.0;
        boolean isLong = duration > (headSize + tailSize + 5.0);
        publish(PipelineEvent.log(label + " 長度：" + formatSeconds(duration)));

        TranscriptionAnalyzer analyzer = new TranscriptionAnalyzer();
        SilenceDetector silenceDetector = new SilenceDetector();

        File tempWav = null;
        File whisperJson = null;
        try {
            if (whisperReady) {
                tempWav = File.createTempFile("bigb_" + label.toLowerCase(Locale.ROOT) + "_", ".wav");
                whisperJson = new File(tempWav.getAbsolutePath() + ".json");

                List<String> extractCommand = new ArrayList<>();
                extractCommand.add(dependencyManager.getFFmpegPath());
                extractCommand.add("-y");
                extractCommand.add("-i");
                extractCommand.add(video.getAbsolutePath());
                if (isLong) {
                    extractCommand.add("-filter_complex");
                    extractCommand.add("[0:a]atrim=start=0:end=" + String.format(Locale.US, "%.3f", headSize) + "[h];"
                            + "[0:a]atrim=start=" + String.format(Locale.US, "%.3f", duration - tailSize)
                            + ":end=" + String.format(Locale.US, "%.3f", duration) + "[t];"
                            + "[h][t]concat=n=2:v=0:a=1[outa]");
                    extractCommand.add("-map");
                    extractCommand.add("[outa]");
                }
                extractCommand.add("-ar");
                extractCommand.add("16000");
                extractCommand.add("-ac");
                extractCommand.add("1");
                extractCommand.add("-c:a");
                extractCommand.add("pcm_s16le");
                extractCommand.add(tempWav.getAbsolutePath());

                CommandResult extractResult = runProcess(extractCommand);
                requireSuccess(extractResult, label + " 音訊抽取", 20);
                publish(PipelineEvent.log(label + "：已抽出音訊 wav。"));

                CommandResult whisperResult = runProcess(Arrays.asList(
                        dependencyManager.getWhisperPath(),
                        "-m", dependencyManager.getWhisperModelPath(),
                        "-f", tempWav.getAbsolutePath(),
                        "-oj",
                        "-ml", "1",
                        "-sow",
                        "-l", "zh",
                        "--prompt", "這是繁體中文影片，請保留口語與片頭片尾關鍵字。"));
                requireSuccess(whisperResult, label + " Whisper 轉錄", 20);

                if (whisperJson.isFile()) {
                    String json = new String(Files.readAllBytes(whisperJson.toPath()), StandardCharsets.UTF_8);
                    boolean parsed = analyzer.parseJson(json);
                    publish(PipelineEvent.log(label + "：Whisper "
                            + (parsed ? "轉錄結果已載入。" : "轉錄完成，但 JSON 解析失敗。")));
                }
            }

            CommandResult silenceResult = runProcess(Arrays.asList(
                    dependencyManager.getFFmpegPath(),
                    "-i", video.getAbsolutePath(),
                    "-af", "silencedetect=n=-40dB:d=0.1",
                    "-f", "null",
                    "-"));
            requireSuccess(silenceResult, label + " 靜音偵測", 20);
            silenceDetector.parseLog(silenceResult.output);
            publish(PipelineEvent.status("狀態：分析 " + label + " 完成", maxProgress));

            boolean isPreviewClip = "Preview".equalsIgnoreCase(label);
            double previewCountdownEnd = isPreviewClip ? analyzer.findPreviewCountdownEnd() : 0.0;
            double rawStart = isPreviewClip
                    ? analyzer.findPreviewStartKeyword(request.actor.startKeywords)
                    : analyzer.findStartKeyword(request.actor.startKeywords);
            double rawEnd = analyzer.findEndKeyword(request.actor.endKeywords);
            if (rawStart <= 0.0 && rawEnd <= 0.0) {
                publish(PipelineEvent.log(label + " transcript sample: " + analyzer.describeSampleSegments(6)));
            }

            double globalKeywordStart = rawStart;
            double globalKeywordEnd = rawEnd;
            if (isLong) {
                if (rawStart > headSize) {
                    globalKeywordStart = (rawStart - headSize) + (duration - tailSize);
                }
                if (rawEnd > headSize) {
                    globalKeywordEnd = (rawEnd - headSize) + (duration - tailSize);
                } else if (rawEnd > 0.0) {
                    globalKeywordEnd = rawEnd;
                }
            }

            double p1 = silenceDetector.getFirstNonSilentPointAfter(0.0);
            double p2 = silenceDetector.getFirstNonSilentPointAfter(p1 + 0.2);
            double p3 = silenceDetector.getFirstNonSilentPointAfter(p2 + 0.2);

            double trimStart;
            double previewCueBoundary = -1.0;
            double previewCueTailPadding = 0.0;
            String trimStartMode;
            if (globalKeywordStart > 0.0 && (!isLong || globalKeywordStart < headSize)) {
                if (isLong) {
                    trimStart = silenceDetector.getFirstNonSilentPointAfter(globalKeywordStart + 0.1);
                    trimStartMode = "keyword+silence";
                } else {
                    if (previewCountdownEnd > 0.0) {
                        previewCueTailPadding = 0.60;
                        previewCueBoundary = silenceDetector.getBestSpeechStartAfter(
                                previewCountdownEnd + 0.10,
                                1.4,
                                0.08);
                        trimStart = Math.min(
                                duration,
                                Math.max(previewCountdownEnd + previewCueTailPadding, previewCueBoundary));
                        trimStartMode = "countdown-clear";
                    } else {
                        previewCueTailPadding = 0.30;
                        previewCueBoundary = silenceDetector.getBestSpeechStartAfter(globalKeywordStart, 1.2, 0.12);
                        if (previewCueBoundary > globalKeywordStart + 0.05) {
                            trimStart = Math.min(duration, Math.max(previewCueBoundary, globalKeywordStart + previewCueTailPadding));
                            trimStartMode = "keyword-boundary+tail";
                        } else {
                            trimStart = Math.min(duration, globalKeywordStart + Math.max(0.35, previewCueTailPadding));
                            trimStartMode = "keyword-tail-fallback";
                        }
                    }
                }
            } else {
                trimStart = (p3 < headSize && p3 > 0.0)
                        ? p3
                        : ((p2 < headSize && p2 > 0.0) ? p2 : p1);
                trimStartMode = "fallback";
            }

            List<TranscriptionSegment> segments = analyzer.getSegments();
            if (!segments.isEmpty()) {
                TranscriptionSegment lastSegment = segments.get(segments.size() - 1);
                double globalLastStart = lastSegment.start;
                if (isLong && lastSegment.start > headSize) {
                    globalLastStart = (lastSegment.start - headSize) + (duration - tailSize);
                }
                if (globalLastStart > (duration - 3.0)
                        && (lastSegment.text.contains("好") || lastSegment.text.contains("OK"))) {
                    if (globalKeywordEnd == 0.0 || globalKeywordEnd > globalLastStart) {
                        globalKeywordEnd = globalLastStart;
                    }
                }
            }

            if (!segments.isEmpty()) {
                TranscriptionSegment lastSegment = segments.get(segments.size() - 1);
                double globalLastStart = lastSegment.start;
                double globalLastEnd = lastSegment.end;
                if (isLong && lastSegment.start > headSize) {
                    globalLastStart = (lastSegment.start - headSize) + (duration - tailSize);
                }
                if (isLong && lastSegment.end > headSize) {
                    globalLastEnd = (lastSegment.end - headSize) + (duration - tailSize);
                }
                if (globalLastStart > (duration - 3.0)) {
                    String normalizedLastSegment = normalizeComparableText(lastSegment.text);
                    if (normalizedLastSegment.contains("好")
                            || normalizedLastSegment.contains("好的")
                            || normalizedLastSegment.contains("ok")) {
                        if (globalKeywordEnd == 0.0 || globalKeywordEnd > globalLastStart) {
                            globalKeywordEnd = globalLastStart;
                        }
                    }
                }
                if (!isLong && globalKeywordEnd <= 0.0) {
                    String normalizedLastSegment = normalizeComparableText(lastSegment.text);
                    if (globalLastEnd > (duration - 0.8)
                            && (normalizedLastSegment.contains("好")
                            || normalizedLastSegment.contains("好的")
                            || normalizedLastSegment.contains("ok"))) {
                        globalKeywordEnd = globalLastStart;
                    }
                }
            }

            boolean useKeywordBoundForShortPreview = !isLong && globalKeywordEnd > trimStart;
            double searchEnd = useKeywordBoundForShortPreview
                    ? globalKeywordEnd
                    : (globalKeywordEnd > (duration - 3.0) ? globalKeywordEnd : duration);
            double endPadding = useKeywordBoundForShortPreview ? 0.0 : 0.2;
            double silenceStartBeforeEnd = -1.0;
            double trimEnd;
            if (useKeywordBoundForShortPreview) {
                silenceStartBeforeEnd = silenceDetector.getLastSilenceStartBefore(searchEnd, trimStart, 0.45, 0.75);
                if (silenceStartBeforeEnd <= trimStart) {
                    silenceStartBeforeEnd = silenceDetector.getBestOutroSilenceStart(duration, trimStart, 0.35, 2.2);
                }
                trimEnd = silenceStartBeforeEnd > trimStart
                        ? silenceStartBeforeEnd
                        : silenceDetector.getLastNonSilentPointBefore(searchEnd, trimStart, endPadding);
            } else {
                trimEnd = silenceDetector.getLastNonSilentPointBefore(searchEnd, trimStart, endPadding);
            }

            if (duration > 0 && (trimEnd <= trimStart || trimEnd > duration)) {
                trimEnd = duration;
            }
            if (trimEnd <= trimStart) {
                trimEnd = trimStart + 0.5;
            }

            publish(PipelineEvent.log(label + " 裁切：" + formatSeconds(trimStart) + " -> " + formatSeconds(trimEnd)));
            publish(PipelineEvent.log(label + " keyword debug: rawStart=" + formatSeconds(rawStart)
                    + ", rawEnd=" + formatSeconds(rawEnd)
                    + ", globalStart=" + formatSeconds(globalKeywordStart)
                    + ", globalEnd=" + formatSeconds(globalKeywordEnd)
                    + ", p1=" + formatSeconds(p1)
                    + ", p2=" + formatSeconds(p2)
                    + ", p3=" + formatSeconds(p3)
                    + ", countdownEnd=" + formatSeconds(previewCountdownEnd)
                    + ", cueBoundary=" + formatSeconds(previewCueBoundary)
                    + ", cueTailPadding=" + formatSeconds(previewCueTailPadding)
                    + ", trimStart=" + formatSeconds(trimStart)
                    + ", trimStartMode=" + trimStartMode
                    + ", endPadding=" + formatSeconds(endPadding)
                    + ", silenceStartBeforeEnd=" + formatSeconds(silenceStartBeforeEnd)
                    + ", searchEnd=" + formatSeconds(searchEnd)
                    + ", isLong=" + isLong));
            return new TrimResult(trimStart, trimEnd, duration);
        } finally {
            if (tempWav != null) {
                tempWav.delete();
            }
            if (whisperJson != null) {
                whisperJson.delete();
            }
            publish(PipelineEvent.status("狀態：分析 " + label + " 收尾中", minProgress));
        }
    }

    private double probeDuration(File video, String ffprobePath) throws Exception {
        CommandResult result = runProcess(Arrays.asList(
                ffprobePath,
                "-v", "error",
                "-show_entries", "format=duration",
                "-of", "default=noprint_wrappers=1:nokey=1",
                video.getAbsolutePath()));
        if (result.exitCode != 0) {
            throw new IllegalStateException("無法讀取影片長度：" + video.getAbsolutePath());
        }

        String[] lines = result.output.split("\\R");
        for (String line : lines) {
            String trimmed = line.trim();
            if (!trimmed.isEmpty()) {
                try {
                    return Double.parseDouble(trimmed);
                } catch (NumberFormatException ignored) {
                    // keep scanning
                }
            }
        }
        throw new IllegalStateException("ffprobe 沒有回傳有效的 duration。");
    }

    private String normalizeComparableText(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        String normalized = text.toLowerCase(Locale.ROOT);
        normalized = normalized
                .replace("準", "准")
                .replace("備", "备")
                .replace("開", "开")
                .replace("結", "结")
                .replace("見", "见")
                .replace("臺", "台")
                .replace("嗎", "吗")
                .replace("號", "号");
        normalized = normalized
                .replace("零", "0")
                .replace("〇", "0")
                .replace("一", "1")
                .replace("二", "2")
                .replace("兩", "2")
                .replace("三", "3")
                .replace("四", "4")
                .replace("五", "5")
                .replace("六", "6")
                .replace("七", "7")
                .replace("八", "8")
                .replace("九", "9");
        normalized = normalized
                .replace(" ", "")
                .replace("\t", "")
                .replace("\n", "")
                .replace("\r", "");
        return normalized;
    }

    private CommandResult runProcess(List<String> command) {
        ProcessBuilder processBuilder = new ProcessBuilder(new ArrayList<>(command));
        processBuilder.redirectErrorStream(true);
        try {
            Process process = processBuilder.start();
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int length;
            while ((length = process.getInputStream().read(buffer)) != -1) {
                output.write(buffer, 0, length);
            }
            int exitCode = process.waitFor();
            return new CommandResult(exitCode, new String(output.toByteArray(), Charset.defaultCharset()));
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return new CommandResult(-1, exception.getMessage());
        } catch (IOException exception) {
            return new CommandResult(-1, exception.getMessage());
        }
    }

    private CommandResult runShellCommand(String commandText) {
        String wrapped = "\"" + commandText + "\"";
        return runProcess(Arrays.asList("cmd.exe", "/d", "/s", "/c", wrapped));
    }

    private void autoPrepareDependencies(DependencyManager dependencyManager) {
        publish(PipelineEvent.log("開始檢查並自動補齊 FFmpeg / Whisper 依賴..."));
        DependencyManager.DependencyStatus status = dependencyManager.ensureDependencies(true, "base", true);

        if (!status.ffmpegReady) {
            throw new IllegalStateException(
                    "找不到 ffmpeg / ffprobe，且自動安裝失敗。"
                            + "\n請確認網路可用，或手動將 ffmpeg.exe / ffprobe.exe 放到 "
                            + dependencyManager.getToolsDirectoryPath() + "。");
        }

        if (status.whisperReady()) {
            publish(PipelineEvent.log("Whisper 依賴已就緒。"));
            return;
        }

        if (!status.whisperBinaryReady && !status.whisperModelReady) {
            publish(PipelineEvent.log("Whisper 執行檔與模型仍未就緒，將退回靜音偵測策略。"));
            return;
        }

        if (!status.whisperBinaryReady) {
            publish(PipelineEvent.log("Whisper 執行檔仍未就緒，將退回靜音偵測策略。"));
            return;
        }

        publish(PipelineEvent.log("Whisper 模型仍未就緒，將退回靜音偵測策略。"));
    }

    private void requireSuccess(CommandResult result, String stepName, int tailLines) {
        if (result.exitCode == 0) {
            return;
        }
        String tail = tailText(result.output, tailLines);
        throw new IllegalStateException(stepName + " 失敗，退出碼=" + result.exitCode
                + (tail.isEmpty() ? "" : "\n" + tail));
    }

    private String formatSeconds(double value) {
        return String.format(Locale.US, "%.3fs", value);
    }

    private String tailText(String text, int maxLines) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        String[] lines = text.split("\\R");
        int from = Math.max(0, lines.length - maxLines);
        StringBuilder builder = new StringBuilder();
        for (int i = from; i < lines.length; i++) {
            if (!lines[i].trim().isEmpty()) {
                if (builder.length() > 0) {
                    builder.append('\n');
                }
                builder.append(lines[i]);
            }
        }
        return builder.toString();
    }

    private static class TrimResult {
        final double start;
        final double end;
        final double duration;

        TrimResult(double start, double end, double duration) {
            this.start = Math.max(0.0, start);
            this.end = end;
            this.duration = duration;
        }
    }

    private static class CommandResult {
        final int exitCode;
        final String output;

        CommandResult(int exitCode, String output) {
            this.exitCode = exitCode;
            this.output = output == null ? "" : output;
        }
    }
}

class ProcessingRequest {
    final File previewVideo;
    final File mainVideo;
    final File outputVideo;
    final ActorConfigData actor;

    ProcessingRequest(File previewVideo, File mainVideo, File outputVideo, ActorConfigData actor) {
        this.previewVideo = previewVideo;
        this.mainVideo = mainVideo;
        this.outputVideo = outputVideo;
        this.actor = actor;
    }
}

class PipelineEvent {
    final String status;
    final int progress;
    final String logLine;

    private PipelineEvent(String status, int progress, String logLine) {
        this.status = status;
        this.progress = progress;
        this.logLine = logLine;
    }

    static PipelineEvent status(String status, int progress) {
        return new PipelineEvent(status, progress, null);
    }

    static PipelineEvent log(String line) {
        return new PipelineEvent(null, -1, line);
    }
}

class TranscriptionSegment {
    final double start;
    final double end;
    final String text;

    TranscriptionSegment(double start, double end, String text) {
        this.start = start;
        this.end = end;
        this.text = text == null ? "" : text;
    }
}

class TranscriptionAnalyzer {
    private final List<TranscriptionSegment> segments = new ArrayList<>();

    void setSegments(List<TranscriptionSegment> newSegments) {
        segments.clear();
        if (newSegments != null) {
            segments.addAll(newSegments);
        }
    }

    boolean parseJson(String jsonContent) {
        segments.clear();
        if (jsonContent == null || jsonContent.trim().isEmpty()) {
            return false;
        }

        String transcriptionArray = resolveTranscriptionArray(jsonContent);
        if (transcriptionArray == null) {
            return false;
        }

        List<String> objects = splitTopLevelObjects(transcriptionArray);
        for (String object : objects) {
            String text = readStringField(object, "text", "");
            if (text.isEmpty() || "[BLANK_AUDIO]".equals(text)) {
                continue;
            }

            double fromMs = readNumberField(object, "from", Double.NaN);
            double toMs = readNumberField(object, "to", Double.NaN);
            if (Double.isNaN(fromMs) || Double.isNaN(toMs)) {
                String offsets = readObjectFieldRaw(object, "offsets");
                if (offsets != null) {
                    if (Double.isNaN(fromMs)) {
                        fromMs = readNumberField(offsets, "from", Double.NaN);
                    }
                    if (Double.isNaN(toMs)) {
                        toMs = readNumberField(offsets, "to", Double.NaN);
                    }
                }
            }

            if (Double.isNaN(fromMs) || Double.isNaN(toMs)) {
                continue;
            }

            segments.add(new TranscriptionSegment(fromMs / 1000.0, toMs / 1000.0, text));
        }
        return !segments.isEmpty();
    }

    boolean parseSrt(String srtContent) {
        segments.clear();
        if (srtContent == null || srtContent.trim().isEmpty()) {
            return false;
        }

        String normalized = srtContent.replace("\r\n", "\n").replace('\r', '\n');
        String[] blocks = normalized.split("\n\\s*\n");
        Pattern timePattern = Pattern.compile(
                "(\\d{2}:\\d{2}:\\d{2}[,.]\\d{3})\\s*-->\\s*(\\d{2}:\\d{2}:\\d{2}[,.]\\d{3})");

        for (String block : blocks) {
            String[] lines = block.trim().split("\n");
            if (lines.length < 2) {
                continue;
            }

            int timeLineIndex = lines[0].contains("-->") ? 0 : 1;
            if (timeLineIndex >= lines.length) {
                continue;
            }

            Matcher matcher = timePattern.matcher(lines[timeLineIndex]);
            if (!matcher.find()) {
                continue;
            }

            double start = parseSrtTime(matcher.group(1));
            double end = parseSrtTime(matcher.group(2));
            if (start < 0 || end < 0) {
                continue;
            }

            StringBuilder textBuilder = new StringBuilder();
            for (int i = timeLineIndex + 1; i < lines.length; i++) {
                if (!lines[i].trim().isEmpty()) {
                    if (textBuilder.length() > 0) {
                        textBuilder.append(' ');
                    }
                    textBuilder.append(lines[i].trim());
                }
            }

            String text = textBuilder.toString();
            if (!text.isEmpty()) {
                segments.add(new TranscriptionSegment(start, end, text));
            }
        }

        return !segments.isEmpty();
    }

    List<TranscriptionSegment> getSegments() {
        return Collections.unmodifiableList(segments);
    }

    String describeSampleSegments(int limit) {
        if (segments.isEmpty()) {
            return "(empty)";
        }
        int max = Math.max(1, limit);
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < segments.size() && i < max; i++) {
            TranscriptionSegment segment = segments.get(i);
            if (builder.length() > 0) {
                builder.append(" | ");
            }
            builder.append(String.format(Locale.US, "[%.3f-%.3f]%s", segment.start, segment.end, segment.text));
        }
        return builder.toString();
    }

    double findStartKeyword() {
        return findStartKeyword(Arrays.asList("3", "2"));
    }

    double findPreviewCountdownEnd() {
        double countdownMatch = -1.0;
        for (TranscriptionSegment segment : segments) {
            if (segment.start > 6.0) {
                break;
            }
            double duration = segment.end - segment.start;
            if (duration > 5.0) {
                continue;
            }
            String normalizedSegmentText = normalizeComparableText(segment.text);
            if (normalizedSegmentText.contains("32")
                    || normalizedSegmentText.contains("321")
                    || normalizedSegmentText.contains("323")) {
                countdownMatch = segment.end;
            }
        }
        return countdownMatch < 0.0 ? 0.0 : countdownMatch;
    }

    double findPreviewStartKeyword(List<String> keywords) {
        List<String> resolvedKeywords = resolveKeywords(keywords, Arrays.asList("3", "2", "32"));
        double countdownMatch = findPreviewCountdownEnd();
        double keywordMatch = -1.0;
        for (TranscriptionSegment segment : segments) {
            if (segment.start > 6.0) {
                break;
            }
            double duration = segment.end - segment.start;
            if (duration > 5.0) {
                continue;
            }
            String normalizedSegmentText = normalizeComparableText(segment.text);
            for (String keyword : resolvedKeywords) {
                if (normalizedSegmentText.contains(normalizeComparableText(keyword))) {
                    keywordMatch = segment.end;
                }
            }
        }
        if (countdownMatch > 0.0) {
            return countdownMatch;
        }
        if (keywordMatch > 0.0) {
            return keywordMatch;
        }
        return findStartKeyword(keywords);
    }

    double findStartKeyword(List<String> keywords) {
        List<String> resolvedKeywords = resolveKeywords(keywords, Arrays.asList("3", "2"));
        double lastEnd = -1.0;
        for (TranscriptionSegment segment : segments) {
            double duration = segment.end - segment.start;
            if (duration > 5.0) {
                continue;
            }
            String normalizedSegmentText = normalizeComparableText(segment.text);
            for (String keyword : resolvedKeywords) {
                if (normalizedSegmentText.contains(normalizeComparableText(keyword))) {
                    lastEnd = segment.end;
                }
            }
        }
        return lastEnd < 0.0 ? 0.0 : lastEnd;
    }

    double findEndKeyword() {
        return findEndKeyword(Arrays.asList("掰掰", "Bye"));
    }

    double findEndKeyword(List<String> keywords) {
        List<String> resolvedKeywords = resolveKeywords(keywords, Arrays.asList("掰掰", "Bye"));
        double lastTimestamp = 0.0;
        for (TranscriptionSegment segment : segments) {
            String normalizedSegmentText = normalizeComparableText(segment.text);
            for (String keyword : resolvedKeywords) {
                if (normalizedSegmentText.contains(normalizeComparableText(keyword))) {
                    lastTimestamp = segment.start;
                }
            }
        }
        return lastTimestamp;
    }

    private List<String> resolveKeywords(List<String> keywords, List<String> fallback) {
        if (keywords == null || keywords.isEmpty()) {
            return fallback;
        }
        return keywords;
    }

    private String normalizeComparableText(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        String normalized = text.toLowerCase(Locale.ROOT);
        normalized = normalized
                .replace("準", "准")
                .replace("備", "备")
                .replace("開", "开")
                .replace("結", "结")
                .replace("見", "见")
                .replace("臺", "台")
                .replace("嗎", "吗")
                .replace("號", "号");
        normalized = normalized
                .replace("零", "0")
                .replace("〇", "0")
                .replace("一", "1")
                .replace("二", "2")
                .replace("兩", "2")
                .replace("三", "3")
                .replace("四", "4")
                .replace("五", "5")
                .replace("六", "6")
                .replace("七", "7")
                .replace("八", "8")
                .replace("九", "9");
        normalized = normalized
                .replace(" ", "")
                .replace("\t", "")
                .replace("\n", "")
                .replace("\r", "");
        return normalized;
    }

    private String resolveTranscriptionArray(String jsonContent) {
        String trimmed = jsonContent.trim();
        if (trimmed.startsWith("[")) {
            return trimmed;
        }

        String transcription = readArrayFieldRaw(trimmed, "transcription");
        if (transcription != null) {
            return transcription;
        }

        String resultObject = readObjectFieldRaw(trimmed, "result");
        if (resultObject != null) {
            return readArrayFieldRaw(resultObject, "transcription");
        }

        return null;
    }

    private List<String> splitTopLevelObjects(String arrayJson) {
        List<String> objects = new ArrayList<>();
        int start = arrayJson.indexOf('[');
        int end = arrayJson.lastIndexOf(']');
        if (start < 0 || end <= start) {
            return objects;
        }

        String body = arrayJson.substring(start + 1, end);
        int depth = 0;
        int objectStart = -1;
        boolean inString = false;
        boolean escaping = false;

        for (int i = 0; i < body.length(); i++) {
            char c = body.charAt(i);
            if (escaping) {
                escaping = false;
                continue;
            }
            if (inString && c == '\\') {
                escaping = true;
                continue;
            }
            if (c == '"') {
                inString = !inString;
                continue;
            }
            if (inString) {
                continue;
            }

            if (c == '{') {
                if (depth == 0) {
                    objectStart = i;
                }
                depth++;
            } else if (c == '}') {
                depth--;
                if (depth == 0 && objectStart >= 0) {
                    objects.add(body.substring(objectStart, i + 1));
                    objectStart = -1;
                }
            }
        }
        return objects;
    }

    private String readStringField(String objectJson, String field, String fallback) {
        Pattern pattern = Pattern.compile("\"" + Pattern.quote(field) + "\"\\s*:\\s*\"((?:\\\\.|[^\"])*)\"");
        Matcher matcher = pattern.matcher(objectJson);
        return matcher.find() ? unescape(matcher.group(1)) : fallback;
    }

    private double readNumberField(String objectJson, String field, double fallback) {
        Pattern pattern = Pattern.compile("\"" + Pattern.quote(field) + "\"\\s*:\\s*(-?\\d+(?:\\.\\d+)?)");
        Matcher matcher = pattern.matcher(objectJson);
        if (!matcher.find()) {
            return fallback;
        }
        try {
            return Double.parseDouble(matcher.group(1));
        } catch (NumberFormatException exception) {
            return fallback;
        }
    }

    private String readArrayFieldRaw(String objectJson, String field) {
        Pattern pattern = Pattern.compile("\"" + Pattern.quote(field) + "\"\\s*:");
        Matcher matcher = pattern.matcher(objectJson);
        if (!matcher.find()) {
            return null;
        }
        int start = objectJson.indexOf('[', matcher.end());
        if (start < 0) {
            return null;
        }
        int end = findMatchingBracket(objectJson, start, '[', ']');
        return end < 0 ? null : objectJson.substring(start, end + 1);
    }

    private String readObjectFieldRaw(String objectJson, String field) {
        Pattern pattern = Pattern.compile("\"" + Pattern.quote(field) + "\"\\s*:");
        Matcher matcher = pattern.matcher(objectJson);
        if (!matcher.find()) {
            return null;
        }
        int start = objectJson.indexOf('{', matcher.end());
        if (start < 0) {
            return null;
        }
        int end = findMatchingBracket(objectJson, start, '{', '}');
        return end < 0 ? null : objectJson.substring(start, end + 1);
    }

    private int findMatchingBracket(String text, int start, char open, char close) {
        int depth = 0;
        boolean inString = false;
        boolean escaping = false;
        for (int i = start; i < text.length(); i++) {
            char c = text.charAt(i);
            if (escaping) {
                escaping = false;
                continue;
            }
            if (inString && c == '\\') {
                escaping = true;
                continue;
            }
            if (c == '"') {
                inString = !inString;
                continue;
            }
            if (inString) {
                continue;
            }
            if (c == open) {
                depth++;
            } else if (c == close) {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
        }
        return -1;
    }

    private String unescape(String value) {
        StringBuilder builder = new StringBuilder();
        boolean escaping = false;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (escaping) {
                switch (c) {
                    case 'n':
                        builder.append('\n');
                        break;
                    case 'r':
                        builder.append('\r');
                        break;
                    case 't':
                        builder.append('\t');
                        break;
                    case '\\':
                        builder.append('\\');
                        break;
                    case '"':
                        builder.append('"');
                        break;
                    default:
                        builder.append(c);
                        break;
                }
                escaping = false;
            } else if (c == '\\') {
                escaping = true;
            } else {
                builder.append(c);
            }
        }
        if (escaping) {
            builder.append('\\');
        }
        return builder.toString();
    }

    private double parseSrtTime(String value) {
        String normalized = value.replace(',', '.');
        String[] parts = normalized.split(":");
        if (parts.length != 3) {
            return -1.0;
        }
        try {
            double hours = Double.parseDouble(parts[0]);
            double minutes = Double.parseDouble(parts[1]);
            double seconds = Double.parseDouble(parts[2]);
            return hours * 3600.0 + minutes * 60.0 + seconds;
        } catch (NumberFormatException exception) {
            return -1.0;
        }
    }
}

class SilenceInterval {
    final double start;
    final double end;
    final double duration;

    SilenceInterval(double start, double end, double duration) {
        this.start = start;
        this.end = end;
        this.duration = duration;
    }
}

class SilenceDetector {
    private static final Pattern START_PATTERN = Pattern.compile("silence_start:\\s*([\\d.]+)");
    private static final Pattern END_PATTERN = Pattern.compile("silence_end:\\s*([\\d.]+)\\s*\\|\\s*silence_duration:\\s*([\\d.]+)");

    private final double noiseThreshold;
    private final double minDuration;
    private final List<SilenceInterval> intervals = new ArrayList<>();

    SilenceDetector() {
        this(-40.0, 0.2);
    }

    SilenceDetector(double noiseThreshold, double minDuration) {
        this.noiseThreshold = noiseThreshold;
        this.minDuration = minDuration;
    }

    boolean parseLog(String ffmpegLog) {
        intervals.clear();
        if (ffmpegLog == null || ffmpegLog.isEmpty()) {
            return false;
        }

        String[] lines = ffmpegLog.replace("\r\n", "\n").replace('\r', '\n').split("\n");
        double currentStart = -1.0;

        for (String line : lines) {
            Matcher startMatcher = START_PATTERN.matcher(line);
            if (startMatcher.find()) {
                currentStart = parseDouble(startMatcher.group(1), -1.0);
                continue;
            }

            Matcher endMatcher = END_PATTERN.matcher(line);
            if (endMatcher.find() && currentStart >= 0.0) {
                double end = parseDouble(endMatcher.group(1), -1.0);
                double duration = parseDouble(endMatcher.group(2), -1.0);
                if (end >= 0.0 && duration >= 0.0) {
                    if (duration >= minDuration) {
                        intervals.add(new SilenceInterval(currentStart, end, duration));
                    }
                }
                currentStart = -1.0;
            }
        }

        return !intervals.isEmpty();
    }

    double getFirstNonSilentPointAfter(double timestamp) {
        return getFirstNonSilentPointAfter(timestamp, -0.2);
    }

    double getFirstNonSilentPointAfter(double timestamp, double padding) {
        if (intervals.isEmpty()) {
            return timestamp;
        }
        for (SilenceInterval interval : intervals) {
            if (interval.end > (timestamp + 0.05)) {
                return Math.max(0.0, interval.end - 0.05);
            }
        }
        return timestamp;
    }

    double getLastNonSilentPointBefore(double timestamp, double minBound) {
        return getLastNonSilentPointBefore(timestamp, minBound, 0.2);
    }

    double getLastNonSilentPointBefore(double timestamp, double minBound, double padding) {
        if (intervals.isEmpty()) {
            return timestamp;
        }

        double lastPoint = timestamp;
        for (SilenceInterval interval : intervals) {
            if (interval.start < timestamp && interval.start > minBound) {
                lastPoint = interval.start;
            }
        }
        return Math.max(minBound, lastPoint + padding);
    }

    double getLastSilenceStartBefore(double timestamp, double minBound, double minSilenceDuration) {
        return getLastSilenceStartBefore(timestamp, minBound, minSilenceDuration, Double.POSITIVE_INFINITY);
    }

    double getLastSilenceStartBefore(double timestamp, double minBound, double minSilenceDuration, double maxGapToTimestamp) {
        if (intervals.isEmpty()) {
            return -1.0;
        }

        double candidate = -1.0;
        for (SilenceInterval interval : intervals) {
            if (interval.duration >= minSilenceDuration
                    && interval.start < timestamp
                    && interval.start > minBound
                    && (timestamp - interval.end) <= maxGapToTimestamp) {
                candidate = interval.start;
            }
        }
        return candidate;
    }

    double getBestSpeechStartAfter(double timestamp, double maxWindow, double minSilenceDuration) {
        if (intervals.isEmpty()) {
            return -1.0;
        }

        double bestStart = -1.0;
        double bestScore = Double.NEGATIVE_INFINITY;
        double windowEnd = timestamp + Math.max(0.2, maxWindow);
        for (SilenceInterval interval : intervals) {
            if (interval.duration < minSilenceDuration) {
                continue;
            }
            if (interval.end <= (timestamp + 0.03) || interval.start >= windowEnd) {
                continue;
            }

            double gap = Math.max(0.0, interval.start - timestamp);
            double score = (interval.duration * 4.0) - gap;
            double candidateStart = Math.max(timestamp + 0.02, interval.end - 0.03);
            if (score > bestScore
                    || (Math.abs(score - bestScore) < 0.05 && candidateStart > bestStart)) {
                bestScore = score;
                bestStart = candidateStart;
            }
        }
        return bestStart;
    }

    double getBestOutroSilenceStart(double totalDuration, double minBound, double minSilenceDuration, double maxTailDuration) {
        if (intervals.isEmpty()) {
            return -1.0;
        }

        double bestStart = -1.0;
        double bestDuration = -1.0;
        for (SilenceInterval interval : intervals) {
            double tailAfterSilence = totalDuration - interval.end;
            if (interval.start <= minBound || interval.duration < minSilenceDuration || tailAfterSilence > maxTailDuration) {
                continue;
            }
            if (interval.duration > bestDuration
                    || (Math.abs(interval.duration - bestDuration) < 0.05 && interval.start > bestStart)) {
                bestStart = interval.start;
                bestDuration = interval.duration;
            }
        }
        return bestStart;
    }

    List<SilenceInterval> getSilenceIntervals() {
        return Collections.unmodifiableList(intervals);
    }

    double getNoiseThreshold() {
        return noiseThreshold;
    }

    double getMinDuration() {
        return minDuration;
    }

    private double parseDouble(String text, double fallback) {
        try {
            return Double.parseDouble(text);
        } catch (NumberFormatException exception) {
            return fallback;
        }
    }
}

class CommandBuilder {
    private static final int PLACEMENT_BEFORE_PREVIEW = 0;
    private static final int PLACEMENT_BEFORE_MAIN = 1;
    private static final int PLACEMENT_AFTER_MAIN = 2;
    private static final int PLACEMENT_ALWAYS_ON_TOP = 3;
    private static final int PLACEMENT_DURING_PREVIEW = 4;
    private static final int PLACEMENT_DURING_MAIN = 5;
    private static final int PLACEMENT_CUSTOM = 6;

    private static final int TYPE_MEDIA = 0;

    private String previewPath;
    private ClipTime previewTrim = new ClipTime(0.0, 0.0);

    private String mainPath;
    private ClipTime mainTrim = new ClipTime(0.0, 0.0);

    private List<AssetConfigData> assets = new ArrayList<>();
    private String outputPath;
    private String encoder = "h264_nvenc";
    private String ffmpegExe = "ffmpeg";

    void setPreview(String path, double start, double end) {
        previewPath = path;
        previewTrim = new ClipTime(start, end);
    }

    void setMainVideo(String path, double start, double end) {
        mainPath = path;
        mainTrim = new ClipTime(start, end);
    }

    void setActorAssets(List<AssetConfigData> assetList) {
        assets = new ArrayList<>();
        if (assetList == null) {
            return;
        }
        for (AssetConfigData asset : assetList) {
            assets.add(asset.copy());
        }
    }

    void setOutput(String path) {
        outputPath = path;
    }

    void setEncoder(String value) {
        if (value != null && !value.trim().isEmpty()) {
            encoder = value;
        }
    }

    void setExecutable(String path) {
        if (path != null && !path.trim().isEmpty()) {
            ffmpegExe = path;
        }
    }

    String build() {
        if (mainPath == null || mainPath.trim().isEmpty()) {
            return "Error: No main video.";
        }

        StringBuilder command = new StringBuilder();
        command.append("\"").append(sanitizePath(ffmpegExe)).append("\" -y ");

        boolean useGpu = "h264_nvenc".equals(encoder);
        if (useGpu) {
            command.append("-hwaccel cuda -hwaccel_device 0 ");
        }

        int previewIndex = -1;
        int mainIndex = -1;
        List<Integer> assetIndices = new ArrayList<>();
        int currentInputIndex = 0;

        if (notBlank(previewPath)) {
            command.append("-i \"").append(sanitizePath(previewPath)).append("\" ");
            previewIndex = currentInputIndex++;
        }

        command.append("-i \"").append(sanitizePath(mainPath)).append("\" ");
        mainIndex = currentInputIndex++;

        for (AssetConfigData asset : assets) {
            if (asset.enabled && asset.type == TYPE_MEDIA && notBlank(asset.path)) {
                boolean isImage = isImage(asset.path);
                if (isImage && asset.placement != PLACEMENT_ALWAYS_ON_TOP) {
                    command.append("-loop 1 -t 3 ");
                }
                command.append("-i \"").append(sanitizePath(asset.path)).append("\" ");
                assetIndices.add(currentInputIndex++);
            } else {
                assetIndices.add(-1);
            }
        }

        command.append("-filter_complex \"");

        List<PadPair> pads = new ArrayList<>();
        addSequentialAssets(command, pads, assetIndices, PLACEMENT_BEFORE_PREVIEW);

        if (previewIndex != -1) {
            String previewVideoBase = "pvv_base";
            String previewAudio = "pva";
            command.append("[").append(previewIndex).append(":v]trim=start=")
                    .append(formatTime(previewTrim.start)).append(":end=")
                    .append(formatTime(previewTrim.end)).append(",setpts=PTS-STARTPTS,")
                    .append("scale=1920:1080:force_original_aspect_ratio=decrease,")
                    .append("pad=1920:1080:(ow-iw)/2:(oh-ih)/2,setsar=1,fps=30[")
                    .append(previewVideoBase).append("];");

            command.append("[").append(previewIndex).append(":a]atrim=start=")
                    .append(formatTime(previewTrim.start)).append(":end=")
                    .append(formatTime(previewTrim.end)).append(",asetpts=PTS-STARTPTS,")
                    .append("aresample=async=1:min_comp=0.01,aformat=sample_rates=48000:channel_layouts=stereo[")
                    .append(previewAudio).append("];");

            String currentVideo = previewVideoBase;
            int previewOverlayIndex = 0;
            for (int i = 0; i < assets.size(); i++) {
                AssetConfigData asset = assets.get(i);
                if (!asset.enabled || asset.placement != PLACEMENT_DURING_PREVIEW) {
                    continue;
                }

                String nextVideo = "pv_ov" + previewOverlayIndex++;
                if (asset.type == TYPE_MEDIA) {
                    if (assetIndices.get(i) == -1) {
                        continue;
                    }
                    boolean isImage = isImage(asset.path);
                    String overlaySource = "pv_ovs" + previewOverlayIndex;
                    command.append("[").append(assetIndices.get(i)).append(":v]setsar=1[")
                            .append(overlaySource).append("];");
                    command.append("[").append(currentVideo).append("][").append(overlaySource)
                            .append("]overlay=x=").append(asset.x).append("-w/2:y=").append(asset.y).append("-h/2")
                            .append(enableClause(asset));
                    if (!isImage) {
                        command.append(":shortest=1");
                    }
                    command.append("[").append(nextVideo).append("];");
                } else {
                    command.append("[").append(currentVideo).append("]drawtext=text='")
                            .append(sanitizeDrawText(asset.text)).append("'")
                            .append(fontFileArg(asset.path)).append(":fontsize=")
                            .append(asset.fontSize)
                            .append(":fontcolor=white:x=").append(asset.x).append("-text_w/2:y=")
                            .append(asset.y).append("-text_h/2")
                            .append(enableClause(asset))
                            .append("[").append(nextVideo).append("];");
                }
                currentVideo = nextVideo;
            }
            pads.add(new PadPair(currentVideo, previewAudio));
        }

        addSequentialAssets(command, pads, assetIndices, PLACEMENT_BEFORE_MAIN);

        String mainVideoBase = "mvv_base";
        String mainAudio = "mva";
        command.append("[").append(mainIndex).append(":v]trim=start=")
                .append(formatTime(mainTrim.start)).append(":end=")
                .append(formatTime(mainTrim.end)).append(",setpts=PTS-STARTPTS,")
                .append("scale=1920:1080:force_original_aspect_ratio=decrease,")
                .append("pad=1920:1080:(ow-iw)/2:(oh-ih)/2,setsar=1,fps=30[")
                .append(mainVideoBase).append("];");
        command.append("[").append(mainIndex).append(":a]atrim=start=")
                .append(formatTime(mainTrim.start)).append(":end=")
                .append(formatTime(mainTrim.end)).append(",asetpts=PTS-STARTPTS,")
                .append("aresample=async=1:min_comp=0.01,aformat=sample_rates=48000:channel_layouts=stereo[")
                .append(mainAudio).append("];");

        String currentMainVideo = mainVideoBase;
        int mainOverlayIndex = 0;
        for (int i = 0; i < assets.size(); i++) {
            AssetConfigData asset = assets.get(i);
            if (!asset.enabled || (asset.placement != PLACEMENT_DURING_MAIN && asset.placement != PLACEMENT_CUSTOM)) {
                continue;
            }

            String nextVideo = "mv_ov" + mainOverlayIndex++;
            if (asset.type == TYPE_MEDIA) {
                if (assetIndices.get(i) == -1) {
                    continue;
                }
                boolean isImage = isImage(asset.path);
                String overlaySource = "mv_ovs" + mainOverlayIndex;
                command.append("[").append(assetIndices.get(i)).append(":v]setsar=1[").append(overlaySource).append("];");
                command.append("[").append(currentMainVideo).append("][").append(overlaySource)
                        .append("]overlay=x=").append(asset.x).append("-w/2:y=").append(asset.y).append("-h/2")
                        .append(enableClause(asset));
                if (!isImage) {
                    command.append(":shortest=1");
                }
                command.append("[").append(nextVideo).append("];");
            } else {
                command.append("[").append(currentMainVideo).append("]drawtext=text='")
                        .append(sanitizeDrawText(asset.text)).append("'")
                        .append(fontFileArg(asset.path)).append(":fontsize=")
                        .append(asset.fontSize)
                        .append(":fontcolor=white:x=").append(asset.x).append("-text_w/2:y=")
                        .append(asset.y).append("-text_h/2")
                        .append(enableClause(asset))
                        .append("[").append(nextVideo).append("];");
            }
            currentMainVideo = nextVideo;
        }
        pads.add(new PadPair(currentMainVideo, mainAudio));

        addSequentialAssets(command, pads, assetIndices, PLACEMENT_AFTER_MAIN);

        for (PadPair pair : pads) {
            command.append("[").append(pair.videoPad).append("][").append(pair.audioPad).append("]");
        }
        command.append("concat=n=").append(pads.size()).append(":v=1:a=1[conV][conA];");

        String finalVideo = "conV";
        int topIndex = 0;
        for (int i = 0; i < assets.size(); i++) {
            AssetConfigData asset = assets.get(i);
            if (!asset.enabled || asset.placement != PLACEMENT_ALWAYS_ON_TOP) {
                continue;
            }

            String nextVideo = "topv" + topIndex;
            if (asset.type == TYPE_MEDIA) {
                if (assetIndices.get(i) == -1) {
                    continue;
                }
                boolean isImage = isImage(asset.path);
                String overlaySource = "ovsrc" + topIndex;
                command.append("[").append(assetIndices.get(i)).append(":v]setsar=1[").append(overlaySource).append("];");
                command.append("[").append(finalVideo).append("][").append(overlaySource)
                        .append("]overlay=x=").append(asset.x).append("-w/2:y=").append(asset.y).append("-h/2")
                        .append(enableClause(asset));
                if (!isImage) {
                    command.append(":shortest=1");
                }
                command.append("[").append(nextVideo).append("];");
            } else {
                command.append("[").append(finalVideo).append("]drawtext=text='")
                        .append(sanitizeDrawText(asset.text)).append("'")
                        .append(fontFileArg(asset.path)).append(":fontsize=")
                        .append(asset.fontSize)
                        .append(":fontcolor=white:x=").append(asset.x).append("-text_w/2:y=")
                        .append(asset.y).append("-text_h/2")
                        .append(enableClause(asset))
                        .append("[").append(nextVideo).append("];");
            }
            finalVideo = nextVideo;
            topIndex++;
        }

        command.append("[conA]loudnorm=I=-16[afin]\" ");
        command.append("-map \"[").append(finalVideo).append("]\" -map \"[afin]\" ");

        if (useGpu) {
            command.append("-c:v h264_nvenc -preset p1 -tune hq -rc vbr -b:v 8M -maxrate:v 12M ")
                    .append("-bufsize:v 12M -spatial-aq 1 ");
        } else {
            command.append("-c:v libx264 -preset veryfast -b:v 8M ");
        }

        command.append("-pix_fmt yuv420p \"").append(sanitizePath(outputPath)).append("\"");
        return command.toString();
    }

    private void addSequentialAssets(StringBuilder command,
                                     List<PadPair> pads,
                                     List<Integer> assetIndices,
                                     int placement) {
        for (int i = 0; i < assets.size(); i++) {
            AssetConfigData asset = assets.get(i);
            if (!asset.enabled || asset.placement != placement) {
                continue;
            }
            if (asset.type == TYPE_MEDIA && assetIndices.get(i) == -1) {
                continue;
            }

            String videoPad = "v_as" + i;
            String audioPad = "a_as" + i;

            if (asset.type == TYPE_MEDIA) {
                String scaledVideo = "sv" + i;
                String bgVideo = "bgv" + i;
                command.append("[").append(assetIndices.get(i)).append(":v]scale=1920:1080:force_original_aspect_ratio=decrease,")
                        .append("setsar=1[").append(scaledVideo).append("];");
                command.append("color=c=black:s=1920x1080:r=30[").append(bgVideo).append("];");
                command.append("[").append(bgVideo).append("][").append(scaledVideo).append("]overlay=x=")
                        .append(asset.x).append("-w/2:y=").append(asset.y).append("-h/2:shortest=1");

                if (asset.fadeIn > 0.01f) {
                    command.append(",fade=t=in:st=0:d=").append(asset.fadeIn);
                }
                if (asset.fadeOut > 0.01f) {
                    command.append(",fade=t=out:st=").append(3.0f - asset.fadeOut).append(":d=").append(asset.fadeOut);
                }
                command.append("[").append(videoPad).append("];");

                if (isImage(asset.path)) {
                    command.append("anullsrc=r=48000:cl=stereo:d=3[").append(audioPad).append("];");
                } else {
                    command.append("[").append(assetIndices.get(i)).append(":a]aresample=async=1,")
                            .append("aformat=sample_rates=48000:channel_layouts=stereo");
                    if (asset.fadeIn > 0.01f) {
                        command.append(",afade=t=in:st=0:d=").append(asset.fadeIn);
                    }
                    if (asset.fadeOut > 0.01f) {
                        command.append(",afade=t=out:st=").append(3.0f - asset.fadeOut).append(":d=").append(asset.fadeOut);
                    }
                    command.append("[").append(audioPad).append("];");
                }
            } else {
                String bgVideo = "tbg" + i;
                command.append("color=c=black:s=1920x1080:r=30:d=3[").append(bgVideo).append("];");
                command.append("[").append(bgVideo).append("]drawtext=text='").append(sanitizeDrawText(asset.text)).append("'")
                        .append(fontFileArg(asset.path))
                        .append(":fontsize=").append(asset.fontSize)
                        .append(":fontcolor=white:x=").append(asset.x).append("-text_w/2:y=")
                        .append(asset.y).append("-text_h/2");
                if (asset.fadeIn > 0.01f) {
                    command.append(",fade=t=in:st=0:d=").append(asset.fadeIn);
                }
                if (asset.fadeOut > 0.01f) {
                    command.append(",fade=t=out:st=").append(3.0f - asset.fadeOut).append(":d=").append(asset.fadeOut);
                }
                command.append("[").append(videoPad).append("];");
                command.append("anullsrc=r=48000:cl=stereo:d=3[").append(audioPad).append("];");
            }

            pads.add(new PadPair(videoPad, audioPad));
        }
    }

    private String formatTime(double seconds) {
        double value = Math.max(0.0, seconds);
        return String.format(Locale.US, "%.3f", value);
    }

    private boolean isImage(String path) {
        if (!notBlank(path)) {
            return false;
        }
        String lower = path.toLowerCase(Locale.ROOT);
        return lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg");
    }

    private String enableClause(AssetConfigData asset) {
        if (asset.startTime < 0.0f && asset.endTime < 0.0f) {
            return "";
        }
        float start = asset.startTime < 0.0f ? 0.0f : asset.startTime;
        if (asset.endTime < 0.0f) {
            return ":enable='gt(t," + start + ")'";
        }
        return ":enable='between(t," + start + "," + asset.endTime + ")'";
    }

    private String fontFileArg(String path) {
        if (!notBlank(path)) {
            return "";
        }
        return ":fontfile='" + sanitizeDrawText(path) + "'";
    }

    private String sanitizePath(String path) {
        if (path == null) {
            return "";
        }
        return path.replace('\\', '/');
    }

    private String sanitizeDrawText(String text) {
        if (text == null) {
            return "";
        }
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\\') {
                out.append("\\\\");
            } else if (c == ':') {
                out.append("\\:");
            } else if (c == '\'') {
                out.append("'\\''");
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    private boolean notBlank(String value) {
        return value != null && !value.trim().isEmpty();
    }

    private static class ClipTime {
        final double start;
        final double end;

        ClipTime(double start, double end) {
            this.start = start;
            this.end = end;
        }
    }

    private static class PadPair {
        final String videoPad;
        final String audioPad;

        PadPair(String videoPad, String audioPad) {
            this.videoPad = videoPad;
            this.audioPad = audioPad;
        }
    }
}
