#ifndef COMMAND_BUILDER_HPP
#define COMMAND_BUILDER_HPP

#include <string>
#include <vector>
#include <optional>

struct ClipTimeRange {
    double start;
    double end;
};

class CommandBuilder {
public:
    CommandBuilder();

    // 設定主要素材路徑
    void setMainVideo(const std::string& path);
    void setIntro(const std::string& path);
    void setTrailer(const std::string& path);
    
    // 設定資訊欄 (Bar)
    // barType: "image" or "video"
    void setBar(const std::string& path, const std::string& barType = "image");

    // 設定剪輯時間點 (Phase 1 算出來的結果)
    void setTrimRange(double tIn, double tOut);

    // 設定輸出路徑
    void setOutput(const std::string& path);

    // 設定編碼器 (預設 h264_nvenc, 若無則自動降級為 libx264 - 這裡先由外部傳入)
    void setEncoder(const std::string& encoder);

    // 設定 FFmpeg 執行檔路徑 (預設 "ffmpeg")
    void setExecutable(const std::string& path);

    // 生成最終 FFmpeg 指令
    std::string build() const;

private:
    std::string m_mainVideoPath;
    std::string m_introPath;
    std::string m_trailerPath;
    std::string m_barPath;
    std::string m_barType; // "image" or "video"
    
    std::string m_outputPath;
    std::string m_encoder = "libx264"; // Default fallback
    std::string m_ffmpegExe = "ffmpeg"; 

    ClipTimeRange m_trimRange = {0.0, 0.0};

    // Helper methods
    std::string formatTime(double seconds) const;
};

#endif // COMMAND_BUILDER_HPP
