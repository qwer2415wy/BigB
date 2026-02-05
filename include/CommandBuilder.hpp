#ifndef COMMAND_BUILDER_HPP
#define COMMAND_BUILDER_HPP

#include <string>
#include <vector>
#include "ActorManager.hpp"

struct ClipTime {
    double start;
    double end;
};

class CommandBuilder {
public:
    CommandBuilder();

    void setPreview(const std::string& path, double start, double end);
    void setMainVideo(const std::string& path, double start, double end);
    void setActorAssets(const std::vector<AssetConfig>& assets);
    
    void setOutput(const std::string& path);
    void setEncoder(const std::string& encoder);
    void setExecutable(const std::string& path);

    std::string build() const;

private:
    std::string m_previewPath;
    ClipTime m_previewTrim = {0, 0};
    
    std::string m_mainPath;
    ClipTime m_mainTrim = {0, 0};

    std::vector<AssetConfig> m_assets;
    
    std::string m_outputPath;
    std::string m_encoder = "h264_nvenc"; 
    std::string m_ffmpegExe = "ffmpeg"; 

    std::string formatTime(double seconds) const;
};

#endif
