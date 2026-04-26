import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

class DependencyManager {
    private static final String[] FFmpeg_EXECUTABLE_CANDIDATES = {
            "ffmpeg.exe",
            "ffmpeg"
    };

    private static final String[] FFPROBE_EXECUTABLE_CANDIDATES = {
            "ffprobe.exe",
            "ffprobe"
    };

    private static final String[] WHISPER_EXECUTABLE_CANDIDATES = {
            "whisper.exe",
            "whisper",
            "whisper-cli.exe",
            "whisper-cli",
            "main.exe"
    };

    interface ProgressListener {
        void onMessage(String message);
    }

    private static final String TOOLS_DIR = "tools";
    private static final String MODELS_DIR = "models";

    private String ffmpegPath = "";
    private String ffprobePath = "";
    private String whisperPath = "";
    private String whisperModelPath = "";
    private ProgressListener progressListener;

    void setProgressListener(ProgressListener listener) {
        progressListener = listener;
    }

    DependencyStatus probeDependencies() {
        boolean ffmpegCommandReady = checkCommand("ffmpeg", "-version");
        boolean ffprobeCommandReady = checkCommand("ffprobe", "-version");
        boolean ffmpegReady = checkFFmpeg();
        boolean whisperBinaryReady = checkWhisper();
        boolean whisperModelReady = checkWhisperModel("base");
        return new DependencyStatus(
                ffmpegReady,
                ffmpegCommandReady,
                ffprobeCommandReady,
                whisperBinaryReady,
                whisperModelReady,
                ffmpegPath,
                ffprobePath,
                whisperPath,
                whisperModelPath);
    }

    DependencyStatus ensureDependencies(boolean installWhisper, String modelName, boolean showProgress) {
        DependencyStatus status = probeDependencies();

        if (!status.ffmpegReady) {
            emit("[Dependency] 未找到 FFmpeg / FFprobe，開始自動安裝...");
            if (!installFFmpeg(showProgress)) {
                emit("[Dependency] FFmpeg 自動安裝失敗。");
            }
            status = probeDependencies();
        } else {
            emit("[Dependency] 已找到 FFmpeg / FFprobe。");
        }

        if (!installWhisper) {
            return status;
        }

        if (!status.whisperBinaryReady) {
            emit("[Dependency] 未找到 Whisper 執行檔，開始自動安裝...");
            if (!installWhisper(showProgress)) {
                emit("[Dependency] Whisper 執行檔自動安裝失敗。");
            }
            status = probeDependencies();
        } else {
            emit("[Dependency] 已找到 Whisper 執行檔。");
        }

        if (!status.whisperModelReady) {
            String resolvedModel = normalizeModelName(modelName);
            emit("[Dependency] 未找到 Whisper 模型 ggml-" + resolvedModel + ".bin，開始自動下載...");
            if (!downloadWhisperModel(resolvedModel)) {
                emit("[Dependency] Whisper 模型自動下載失敗。");
            }
            status = probeDependencies();
        } else {
            emit("[Dependency] 已找到 Whisper 模型。");
        }

        return status;
    }

    boolean checkFFmpeg() {
        Path appDir = getAppDir();
        Path toolsDir = appDir.resolve(TOOLS_DIR);
        for (String ffmpegCandidate : FFmpeg_EXECUTABLE_CANDIDATES) {
            Path localFfmpeg = toolsDir.resolve(ffmpegCandidate);
            if (!Files.isRegularFile(localFfmpeg)) {
                continue;
            }
            for (String ffprobeCandidate : FFPROBE_EXECUTABLE_CANDIDATES) {
                Path localFfprobe = toolsDir.resolve(ffprobeCandidate);
                if (Files.isRegularFile(localFfprobe)) {
                    ffmpegPath = localFfmpeg.toAbsolutePath().toString();
                    ffprobePath = localFfprobe.toAbsolutePath().toString();
                    return true;
                }
            }
        }

        if (checkCommand("ffmpeg", "-version")
                && checkCommand("ffprobe", "-version")) {
            ffmpegPath = "ffmpeg";
            ffprobePath = "ffprobe";
            return true;
        }
        return false;
    }

    boolean checkWhisper() {
        Path appDir = getAppDir();
        for (String candidate : WHISPER_EXECUTABLE_CANDIDATES) {
            Path localWhisper = appDir.resolve(TOOLS_DIR).resolve(candidate);
            if (Files.isRegularFile(localWhisper)) {
                whisperPath = localWhisper.toAbsolutePath().toString();
                return true;
            }
        }
        for (String candidate : WHISPER_EXECUTABLE_CANDIDATES) {
            if (isCommandAvailable(Arrays.asList(candidate, "--help"))) {
                whisperPath = candidate;
                return true;
            }
        }
        return false;
    }

    boolean checkWhisperModel(String modelName) {
        String resolvedName = normalizeModelName(modelName);
        Path modelFile = getModelsDir().resolve("ggml-" + resolvedName + ".bin");
        if (Files.isRegularFile(modelFile)) {
            whisperModelPath = modelFile.toAbsolutePath().toString();
            return true;
        }
        return false;
    }

    boolean hasEncoder(String encoderName) {
        if (ffmpegPath == null || ffmpegPath.isEmpty()) {
            return false;
        }
        CommandResult result = runCommand(Arrays.asList(
                ffmpegPath,
                "-hide_banner",
                "-f", "lavfi",
                "-i", "nullsrc",
                "-c:v", encoderName,
                "-t", "0.01",
                "-f", "null",
                "-"));
        return result.exitCode == 0;
    }

    boolean installFFmpeg(boolean showProgress) {
        if (isMac()) {
            return installFfmpegWithHomebrew();
        }
        if (!isWindows()) {
            emit("[Dependency] 目前僅支援在 Windows 自動下載 FFmpeg，或在 macOS 使用 Homebrew 安裝。");
            return false;
        }

        Path toolsDir = getAppDir().resolve(TOOLS_DIR);
        Path zipFile = toolsDir.resolve("ffmpeg.zip");
        String url = "https://www.gyan.dev/ffmpeg/builds/ffmpeg-release-essentials.zip";

        try {
            emit("[Dependency] 開始安裝 FFmpeg...");
            Files.createDirectories(toolsDir);

            emit("[Dependency] 下載 FFmpeg 壓縮檔...");
            String downloadScript = "$ProgressPreference='" + (showProgress ? "Continue" : "SilentlyContinue") + "'; "
                    + "Invoke-WebRequest -Uri '" + psQuote(url) + "' -OutFile '" + psQuote(zipFile.toString()) + "'";
            if (!runPowerShell(downloadScript)) {
                emit("[Dependency] FFmpeg 下載失敗。");
                return false;
            }

            emit("[Dependency] 解壓縮 FFmpeg...");
            String unzipScript = "Expand-Archive -Path '" + psQuote(zipFile.toString())
                    + "' -DestinationPath '" + psQuote(toolsDir.toString()) + "' -Force";
            if (!runPowerShell(unzipScript)) {
                emit("[Dependency] FFmpeg 解壓縮失敗。");
                return false;
            }

            Path ffmpegExe = findFileRecursively(toolsDir, "ffmpeg.exe");
            Path ffprobeExe = findFileRecursively(toolsDir, "ffprobe.exe");
            if (ffmpegExe == null || ffprobeExe == null) {
                emit("[Dependency] 解壓後找不到 ffmpeg.exe 或 ffprobe.exe。");
                return false;
            }

            Files.copy(ffmpegExe, toolsDir.resolve("ffmpeg.exe"), StandardCopyOption.REPLACE_EXISTING);
            Files.copy(ffprobeExe, toolsDir.resolve("ffprobe.exe"), StandardCopyOption.REPLACE_EXISTING);
            Files.deleteIfExists(zipFile);

            emit("[Dependency] FFmpeg 安裝完成。");
            return checkFFmpeg();
        } catch (IOException exception) {
            emit("[Dependency] FFmpeg 安裝失敗：" + exception.getMessage());
            return false;
        }
    }

    boolean installWhisper(boolean showProgress) {
        if (isMac()) {
            return installWhisperWithHomebrew();
        }
        if (!isWindows()) {
            emit("[Dependency] 目前僅支援在 Windows 自動下載 Whisper.cpp，或在 macOS 使用 Homebrew 安裝。");
            return false;
        }

        Path toolsDir = getAppDir().resolve(TOOLS_DIR);
        Path zipFile = toolsDir.resolve("whisper.zip");
        String url = "https://github.com/ggerganov/whisper.cpp/releases/download/v1.5.4/whisper-cublas-12.2.0-bin-x64.zip";

        try {
            emit("[Dependency] 開始安裝 Whisper.cpp...");
            Files.createDirectories(toolsDir);

            emit("[Dependency] 下載 Whisper.cpp 壓縮檔...");
            String downloadScript = "$ProgressPreference='" + (showProgress ? "Continue" : "SilentlyContinue") + "'; "
                    + "Invoke-WebRequest -Uri '" + psQuote(url) + "' -OutFile '" + psQuote(zipFile.toString()) + "'";
            if (!runPowerShell(downloadScript)) {
                emit("[Dependency] Whisper.cpp 下載失敗。");
                return false;
            }

            emit("[Dependency] 解壓縮 Whisper.cpp...");
            String unzipScript = "Expand-Archive -Path '" + psQuote(zipFile.toString())
                    + "' -DestinationPath '" + psQuote(toolsDir.toString()) + "' -Force";
            if (!runPowerShell(unzipScript)) {
                emit("[Dependency] Whisper.cpp 解壓縮失敗。");
                return false;
            }

            Path whisperExe = null;
            for (String candidate : WHISPER_EXECUTABLE_CANDIDATES) {
                whisperExe = findFileRecursively(toolsDir, candidate);
                if (whisperExe != null) {
                    break;
                }
            }
            if (whisperExe == null) {
                emit("[Dependency] 解壓後找不到 whisper.exe、whisper-cli.exe 或 main.exe。");
                return false;
            }

            Files.copy(whisperExe, toolsDir.resolve(whisperExe.getFileName()), StandardCopyOption.REPLACE_EXISTING);
            Files.deleteIfExists(zipFile);

            emit("[Dependency] Whisper.cpp 安裝完成。");
            return checkWhisper();
        } catch (IOException exception) {
            emit("[Dependency] Whisper.cpp 安裝失敗：" + exception.getMessage());
            return false;
        }
    }

    boolean downloadWhisperModel(String modelName) {
        String resolvedName = normalizeModelName(modelName);
        Path modelsDir = getModelsDir();
        Path modelFile = modelsDir.resolve("ggml-" + resolvedName + ".bin");
        String url = "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-" + resolvedName + ".bin";

        try {
            emit("[Dependency] 下載 Whisper 模型：" + resolvedName + "...");
            Files.createDirectories(modelsDir);

            if (isWindows()) {
                String script = "$ProgressPreference='Continue'; Invoke-WebRequest -Uri '" + psQuote(url)
                        + "' -OutFile '" + psQuote(modelFile.toString()) + "'";
                if (!runPowerShell(script)) {
                    emit("[Dependency] Whisper 模型下載失敗。");
                    return false;
                }
            } else {
                CommandResult result = runCommand(Arrays.asList(
                        "curl",
                        "-L",
                        "-o", modelFile.toString(),
                        url));
                if (result.exitCode != 0) {
                    emit("[Dependency] Whisper 模型下載失敗。\n" + result.output.trim());
                    return false;
                }
            }

            whisperModelPath = modelFile.toAbsolutePath().toString();
            emit("[Dependency] Whisper 模型下載完成：" + modelFile.getFileName());
            return true;
        } catch (IOException exception) {
            emit("[Dependency] Whisper 模型下載失敗：" + exception.getMessage());
            return false;
        }
    }

    String getFFmpegPath() {
        return ffmpegPath;
    }

    String getFFprobePath() {
        return ffprobePath;
    }

    String getWhisperPath() {
        return whisperPath;
    }

    String getWhisperModelPath() {
        return whisperModelPath;
    }

    private String normalizeModelName(String modelName) {
        return modelName == null || modelName.trim().isEmpty() ? "base" : modelName.trim();
    }

    private Path getAppDir() {
        return Paths.get(System.getProperty("user.dir", ".")).toAbsolutePath();
    }

    private Path getModelsDir() {
        return Paths.get(System.getProperty("user.home", "."), ".bigb", MODELS_DIR).toAbsolutePath();
    }

    private boolean isCommandAvailable(List<String> command) {
        return runCommand(command).exitCode == 0;
    }

    private boolean checkCommand(String executable, String... args) {
        List<String> command = new ArrayList<>();
        command.add(executable);
        command.addAll(Arrays.asList(args));
        return isCommandAvailable(command);
    }

    private boolean runPowerShell(String script) {
        if (!isWindows()) {
            return false;
        }
        CommandResult result = runCommand(Arrays.asList(
                "powershell",
                "-NoProfile",
                "-ExecutionPolicy", "Bypass",
                "-Command", script));
        return result.exitCode == 0;
    }

    private Path findFileRecursively(Path root, String fileName) throws IOException {
        try (Stream<Path> stream = Files.walk(root)) {
            return stream
                    .filter(path -> Files.isRegularFile(path)
                            && path.getFileName().toString().toLowerCase(Locale.ROOT)
                            .equals(fileName.toLowerCase(Locale.ROOT)))
                    .findFirst()
                    .orElse(null);
        }
    }

    private String psQuote(String text) {
        return text.replace("'", "''");
    }

    private boolean installFfmpegWithHomebrew() {
        if (!checkCommand("brew", "--version")) {
            emit("[Dependency] 找不到 Homebrew，無法自動安裝 FFmpeg。請先安裝 brew。\nhttps://brew.sh/");
            return false;
        }
        emit("[Dependency] 使用 Homebrew 安裝 FFmpeg...");
        CommandResult result = runCommand(Arrays.asList("brew", "install", "ffmpeg"));
        if (result.exitCode != 0) {
            emit("[Dependency] Homebrew 安裝 FFmpeg 失敗。\n" + result.output.trim());
            return false;
        }
        emit("[Dependency] FFmpeg 安裝完成。");
        return checkFFmpeg();
    }

    private boolean installWhisperWithHomebrew() {
        if (!checkCommand("brew", "--version")) {
            emit("[Dependency] 找不到 Homebrew，無法自動安裝 Whisper.cpp。請先安裝 brew。\nhttps://brew.sh/");
            return false;
        }
        emit("[Dependency] 使用 Homebrew 安裝 Whisper.cpp...");
        CommandResult result = runCommand(Arrays.asList("brew", "install", "whisper-cpp"));
        if (result.exitCode != 0) {
            emit("[Dependency] Homebrew 安裝 Whisper.cpp 失敗。\n" + result.output.trim());
            return false;
        }
        emit("[Dependency] Whisper.cpp 安裝完成。");
        return checkWhisper();
    }

    private boolean isWindows() {
        return osName().contains("win");
    }

    private boolean isMac() {
        return osName().contains("mac");
    }

    private String osName() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
    }

    private void emit(String message) {
        if (progressListener != null && message != null && !message.isEmpty()) {
            progressListener.onMessage(message);
        }
    }

    private CommandResult runCommand(List<String> command) {
        ProcessBuilder processBuilder = new ProcessBuilder(new ArrayList<>(command));
        processBuilder.redirectErrorStream(true);
        try {
            Process process = processBuilder.start();
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            byte[] buffer = new byte[2048];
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

    static class DependencyStatus {
        final boolean ffmpegReady;
        final boolean ffmpegCommandReady;
        final boolean ffprobeCommandReady;
        final boolean whisperBinaryReady;
        final boolean whisperModelReady;
        final String ffmpegPath;
        final String ffprobePath;
        final String whisperPath;
        final String whisperModelPath;

        DependencyStatus(
                boolean ffmpegReady,
                boolean ffmpegCommandReady,
                boolean ffprobeCommandReady,
                boolean whisperBinaryReady,
                boolean whisperModelReady,
                String ffmpegPath,
                String ffprobePath,
                String whisperPath,
                String whisperModelPath) {
            this.ffmpegReady = ffmpegReady;
            this.ffmpegCommandReady = ffmpegCommandReady;
            this.ffprobeCommandReady = ffprobeCommandReady;
            this.whisperBinaryReady = whisperBinaryReady;
            this.whisperModelReady = whisperModelReady;
            this.ffmpegPath = ffmpegPath == null ? "" : ffmpegPath;
            this.ffprobePath = ffprobePath == null ? "" : ffprobePath;
            this.whisperPath = whisperPath == null ? "" : whisperPath;
            this.whisperModelPath = whisperModelPath == null ? "" : whisperModelPath;
        }

        boolean whisperReady() {
            return whisperBinaryReady && whisperModelReady;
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
