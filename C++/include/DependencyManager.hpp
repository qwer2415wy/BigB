#ifndef DEPENDENCY_MANAGER_HPP
#define DEPENDENCY_MANAGER_HPP

#include <string>
#include <filesystem>

class DependencyManager {
public:
    // 檢查 FFmpeg 是否可用 (檢查系統 PATH 或本地 tools 目錄)
    bool checkFFmpeg();

    // 檢查 Whisper.cpp 是否可用
    bool checkWhisper();
    bool checkWhisperModel(const std::string& modelName);
    bool hasEncoder(const std::string& encoderName);

    // 嘗試自動安裝
    bool installFFmpeg(bool showProgress = true);
    bool installWhisper(bool showProgress = true);

    // 嘗試下載 Whisper 模型
    bool downloadWhisperModel(const std::string& modelName = "base");

    // 取得 FFmpeg 執行檔的絕對路徑 (若在系統 PATH 則回傳 "ffmpeg")
    std::string getFFmpegPath() const;
    std::string getFFprobePath() const;

    // 取得 Whisper 相關路徑
    std::string getWhisperPath() const;
    std::string getWhisperModelPath() const;

private:
    std::string getAppDir() const;
    std::string m_ffmpegPath;
    std::string m_ffprobePath;
    std::string m_whisperPath;
    std::string m_whisperModelPath;
    const std::string m_localToolsDir = "tools"; // 安裝目錄
    const std::string m_modelDir = "models";     // 模型目錄

    bool isCommandAvailable(const std::string& cmd);
    bool downloadAndExtract(const std::string& url, const std::string& outputDir);
};

#endif // DEPENDENCY_MANAGER_HPP
