import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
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
        dependencyManager.setProgressListener(message -> publish(PipelineEvent.log(message)));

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
        publish(PipelineEvent.log(label + " 長度：" + formatSeconds(duration)));

        TranscriptionAnalyzer analyzer = new TranscriptionAnalyzer();
        SilenceDetector silenceDetector = new SilenceDetector();

        File tempWav = null;
        File whisperJson = null;
        try {
            if (whisperReady) {
                tempWav = File.createTempFile("bigb_" + label.toLowerCase(Locale.ROOT) + "_", ".wav");
                whisperJson = new File(tempWav.getAbsolutePath() + ".json");

                CommandResult extractResult = runProcess(Arrays.asList(
                        dependencyManager.getFFmpegPath(),
                        "-y",
                        "-i", video.getAbsolutePath(),
                        "-ar", "16000",
                        "-ac", "1",
                        "-c:a", "pcm_s16le",
                        tempWav.getAbsolutePath()));
                requireSuccess(extractResult, label + " 音訊抽取", 20);
                publish(PipelineEvent.log(label + "：已抽出音訊 wav。"));

                CommandResult whisperResult = runProcess(Arrays.asList(
                        dependencyManager.getWhisperPath(),
                        "-m", dependencyManager.getWhisperModelPath(),
                        "-f", tempWav.getAbsolutePath(),
                        "-oj",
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

            double rawStart = analyzer.findStartKeyword(request.actor.startKeywords);
            double rawEnd = analyzer.findEndKeyword(request.actor.endKeywords);

            double trimStart = rawStart > 0.0
                    ? silenceDetector.getFirstNonSilentPointAfter(rawStart + 0.1)
                    : silenceDetector.getFirstNonSilentPointAfter(0.0);

            double searchEnd = rawEnd > 0.0 ? rawEnd : duration;
            double trimEnd = silenceDetector.getLastNonSilentPointBefore(searchEnd, trimStart);

            if (duration > 0 && (trimEnd <= trimStart || trimEnd > duration)) {
                trimEnd = duration;
            }
            if (trimEnd <= trimStart) {
                trimEnd = trimStart + 0.5;
            }

            publish(PipelineEvent.log(label + " 裁切：" + formatSeconds(trimStart) + " -> " + formatSeconds(trimEnd)));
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

    private void ensureDependencies(DependencyManager dependencyManager) {
        publish(PipelineEvent.log("開始檢查 FFmpeg / FFprobe..."));
        if (dependencyManager.checkFFmpeg()) {
            publish(PipelineEvent.log("已找到 FFmpeg / FFprobe。"));
            return;
        }
        throw new IllegalStateException(
                "找不到 ffmpeg / ffprobe。"
                        + "\n請先安裝 FFmpeg 並加入系統 PATH，"
                        + "\n或將 ffmpeg.exe / ffprobe.exe 放到專案的 tools 資料夾。");
    }

    private void autoPrepareDependencies(DependencyManager dependencyManager) {
        publish(PipelineEvent.log("開始檢查並自動補齊 FFmpeg / Whisper 依賴..."));
        DependencyManager.DependencyStatus status = dependencyManager.ensureDependencies(true, "base", true);

        if (!status.ffmpegReady) {
            throw new IllegalStateException(
                    "找不到 ffmpeg / ffprobe，且自動安裝失敗。"
                            + "\n請確認網路可用，或手動將 ffmpeg.exe / ffprobe.exe 放到專案的 tools 資料夾。");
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
