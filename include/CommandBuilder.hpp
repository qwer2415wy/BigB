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

    void setPreview(const std::string& path);
    void setMainVideo(const std::string& path);
    void setIntro(const std::string& path);
    void setTrailer(const std::string& path);
    void setBar(const std::string& path, const std::string& barType = "image");

    void setPreviewTrim(double tIn, double tOut);
    void setMainTrim(double tIn, double tOut);

    void setOutput(const std::string& path);
    void setEncoder(const std::string& encoder);
    void setExecutable(const std::string& path);

    std::string build() const;

private:
    std::string m_previewPath;
    std::string m_mainVideoPath;
    std::string m_introPath;
    std::string m_trailerPath;
    std::string m_barPath;
    std::string m_barType; 
    
    std::string m_outputPath;
    std::string m_encoder = "libx264"; 
    std::string m_ffmpegExe = "ffmpeg"; 

    ClipTimeRange m_previewTrim = {0.0, 99999.0};
    ClipTimeRange m_mainTrim = {0.0, 99999.0};

    std::string formatTime(double seconds) const;
};

#endif // COMMAND_BUILDER_HPP