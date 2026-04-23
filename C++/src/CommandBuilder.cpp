#include "CommandBuilder.hpp"
#include <sstream>
#include <iomanip>
#include <vector>

CommandBuilder::CommandBuilder() {}

void CommandBuilder::setPreview(const std::string& path, double s, double e) { m_previewPath = path; m_previewTrim = {s, e}; }
void CommandBuilder::setMainVideo(const std::string& path, double s, double e) { m_mainPath = path; m_mainTrim = {s, e}; }
void CommandBuilder::setActorAssets(const std::vector<AssetConfig>& assets) { m_assets = assets; }
void CommandBuilder::setOutput(const std::string& path) { m_outputPath = path; }
void CommandBuilder::setEncoder(const std::string& encoder) { m_encoder = encoder; }
void CommandBuilder::setExecutable(const std::string& path) { m_ffmpegExe = path; }

static std::string san(const std::string& path) {
    std::string p = path; for (char& c : p) if (c == '\\') c = '/'; return p;
}

static std::string sanDrawText(const std::string& text) {
    std::string out;
    for (char c : text) {
        if (c == '\\') out += "\\\\";
        else if (c == ':') out += "\\:";
        else if (c == '\'') out += "'\\''";
        else out += c;
    }
    return out;
}

static std::string getFontFileArg(const std::string& path) {
    if (path.empty()) return "";
    return ":fontfile='" + sanDrawText(path) + "'";
}

static std::string getEnableStr(const AssetConfig& a) {
    if (a.startTime < 0 && a.endTime < 0) return "";
    float s = (a.startTime < 0) ? 0 : a.startTime;
    if (a.endTime < 0) return ":enable='gt(t," + std::to_string(s) + ")'";
    return ":enable='between(t," + std::to_string(s) + "," + std::to_string(a.endTime) + ")'";
}

std::string CommandBuilder::formatTime(double s) const {
    if (s < 0) s = 0;
    std::ostringstream oss; oss << std::fixed << std::setprecision(3) << s; return oss.str();
}

std::string CommandBuilder::build() const {
    if (m_mainPath.empty()) return "Error: No main video.";

    std::ostringstream cmd;
    cmd << "\"" << san(m_ffmpegExe) << "\" -y ";

    // Optimization: Stable Hardware Acceleration
    bool isGpu = (m_encoder == "h264_nvenc");
    if (isGpu) {
        // Global hardware acceleration (decoding part)
        cmd << "-hwaccel cuda -hwaccel_device 0 ";
    }

    int idxPreview = -1, idxMain = -1;
    std::vector<int> assetIndices;
    int cur = 0;

    if (!m_previewPath.empty()) { 
        cmd << "-i \"" << san(m_previewPath) << "\" "; 
        idxPreview = cur++; 
    }
    
    cmd << "-i \"" << san(m_mainPath) << "\" "; 
    idxMain = cur++;

    for (const auto& a : m_assets) {
        if (a.enabled && a.type == AssetType::MEDIA && !a.path.empty()) {
            bool isImg = (a.path.find(".png") != std::string::npos || a.path.find(".jpg") != std::string::npos);
            if (isImg && a.placement != AssetPlacement::ALWAYS_ON_TOP) cmd << "-loop 1 -t 3 ";
            cmd << "-i \"" << san(a.path) << "\" ";
            assetIndices.push_back(cur++);
        } else {
            assetIndices.push_back(-1);
        }
    }

    cmd << "-filter_complex \"";

    struct PadPair { std::string v; std::string a; };
    std::vector<PadPair> pads;

    auto addSeqAsset = [&](AssetPlacement p) {
        for (size_t i = 0; i < m_assets.size(); ++i) {
            const auto& a = m_assets[i];
            if (!a.enabled || a.placement != p) continue;
            if (a.type == AssetType::MEDIA && assetIndices[i] == -1) continue;

            std::string v = "v_as" + std::to_string(i), aOut = "a_as" + std::to_string(i);
            
            if (a.type == AssetType::MEDIA) {
                std::string scaledV = "sv" + std::to_string(i);
                std::string bgV = "bgv" + std::to_string(i);
                cmd << "[" << assetIndices[i] << ":v]scale=1920:1080:force_original_aspect_ratio=decrease,setsar=1[" << scaledV << "];";
                cmd << "color=c=black:s=1920x1080:r=30[" << bgV << "];";
                cmd << "[" << bgV << "][" << scaledV << "]overlay=x=" << a.x << "-w/2:y=" << a.y << "-h/2:shortest=1";
                if (a.fadeIn > 0.01f) cmd << ",fade=t=in:st=0:d=" << a.fadeIn;
                if (a.fadeOut > 0.01f) cmd << ",fade=t=out:st=" << (3.0f - a.fadeOut) << ":d=" << a.fadeOut;
                cmd << "[" << v << "];";

                if (a.path.find(".png") != std::string::npos || a.path.find(".jpg") != std::string::npos) {
                    cmd << "anullsrc=r=48000:cl=stereo:d=3[" << aOut << "];"; 
                } else {
                    cmd << "[" << assetIndices[i] << ":a]aresample=async=1,aformat=sample_rates=48000:channel_layouts=stereo";
                    if (a.fadeIn > 0.01f) cmd << ",afade=t=in:st=0:d=" << a.fadeIn;
                    if (a.fadeOut > 0.01f) cmd << ",afade=t=out:st=" << (3.0f - a.fadeOut) << ":d=" << a.fadeOut;
                    cmd << "[" << aOut << "];";
                }
            } else {
                // TEXT Asset
                std::string bgV = "tbg" + std::to_string(i);
                cmd << "color=c=black:s=1920x1080:r=30:d=3[" << bgV << "];";
                cmd << "[" << bgV << "]drawtext=text='" << sanDrawText(a.text) << "'" << getFontFileArg(a.path) << ":fontsize=" << a.fontSize 
                    << ":fontcolor=white:x=" << a.x << "-text_w/2:y=" << a.y << "-text_h/2";
                if (a.fadeIn > 0.01f) cmd << ",fade=t=in:st=0:d=" << a.fadeIn;
                if (a.fadeOut > 0.01f) cmd << ",fade=t=out:st=" << (3.0f - a.fadeOut) << ":d=" << a.fadeOut;
                cmd << "[" << v << "];";
                cmd << "anullsrc=r=48000:cl=stereo:d=3[" << aOut << "];";
            }
            pads.push_back({v, aOut});
        }
    };

    addSeqAsset(AssetPlacement::BEFORE_PREVIEW);

    if (idxPreview != -1) {
        std::string v = "pvv_base", a = "pva";
        cmd << "[" << idxPreview << ":v]trim=start=" << formatTime(m_previewTrim.start) << ":end=" << formatTime(m_previewTrim.end) << ",setpts=PTS-STARTPTS,"
            << "scale=1920:1080:force_original_aspect_ratio=decrease,pad=1920:1080:(ow-iw)/2:(oh-ih)/2,setsar=1,fps=30[" << v << "];";
        cmd << "[" << idxPreview << ":a]atrim=start=" << formatTime(m_previewTrim.start) << ":end=" << formatTime(m_previewTrim.end) << ",asetpts=PTS-STARTPTS,"
            << "aresample=async=1:min_comp=0.01,aformat=sample_rates=48000:channel_layouts=stereo[" << a << "];";
        
        // Apply overlays during preview
        std::string curV = v;
        int pTopIdx = 0;
        for (size_t i = 0; i < m_assets.size(); ++i) {
            const auto& asset = m_assets[i];
            if (!asset.enabled || asset.placement != AssetPlacement::DURING_PREVIEW) continue;
            
            std::string nextV = "pv_ov" + std::to_string(pTopIdx++);
            if (asset.type == AssetType::MEDIA) {
                if (assetIndices[i] == -1) continue;
                bool isImg = (asset.path.find(".png") != std::string::npos || asset.path.find(".jpg") != std::string::npos);
                std::string ovsrc = "pv_ovs" + std::to_string(pTopIdx);
                cmd << "[" << assetIndices[i] << ":v]setsar=1[" << ovsrc << "];";
                cmd << "[" << curV << "][" << ovsrc << "]overlay=x=" << asset.x << "-w/2:y=" << asset.y << "-h/2" << getEnableStr(asset);
                if (!isImg) cmd << ":shortest=1";
                cmd << "[" << nextV << "];";
            } else {
                cmd << "[" << curV << "]drawtext=text='" << sanDrawText(asset.text) << "'" << getFontFileArg(asset.path) << ":fontsize=" << asset.fontSize 
                    << ":fontcolor=white:x=" << asset.x << "-text_w/2:y=" << asset.y << "-text_h/2" << getEnableStr(asset) << "[" << nextV << "];";
            }
            curV = nextV;
        }
        pads.push_back({curV, a});
    }

    addSeqAsset(AssetPlacement::BEFORE_MAIN_FEATURE);

    std::string mvv_base = "mvv_base", mva = "mva";
    cmd << "[" << idxMain << ":v]trim=start=" << formatTime(m_mainTrim.start) << ":end=" << formatTime(m_mainTrim.end) << ",setpts=PTS-STARTPTS,"
        << "scale=1920:1080:force_original_aspect_ratio=decrease,pad=1920:1080:(ow-iw)/2:(oh-ih)/2,setsar=1,fps=30[" << mvv_base << "];";
    cmd << "[" << idxMain << ":a]atrim=start=" << formatTime(m_mainTrim.start) << ":end=" << formatTime(m_mainTrim.end) << ",asetpts=PTS-STARTPTS,"
        << "aresample=async=1:min_comp=0.01,aformat=sample_rates=48000:channel_layouts=stereo[" << mva << "];";

    // Apply overlays during main feature
    std::string curMV = mvv_base;
    int mTopIdx = 0;
    for (size_t i = 0; i < m_assets.size(); ++i) {
        const auto& asset = m_assets[i];
        if (!asset.enabled) continue;
        if (asset.placement != AssetPlacement::DURING_MAIN && asset.placement != AssetPlacement::CUSTOM) continue;

        std::string nextV = "mv_ov" + std::to_string(mTopIdx++);
        if (asset.type == AssetType::MEDIA) {
            if (assetIndices[i] == -1) continue;
            bool isImg = (asset.path.find(".png") != std::string::npos || asset.path.find(".jpg") != std::string::npos);
            std::string ovsrc = "mv_ovs" + std::to_string(mTopIdx);
            cmd << "[" << assetIndices[i] << ":v]setsar=1[" << ovsrc << "];";
            cmd << "[" << curMV << "][" << ovsrc << "]overlay=x=" << asset.x << "-w/2:y=" << asset.y << "-h/2" << getEnableStr(asset);
            if (!isImg) cmd << ":shortest=1";
            cmd << "[" << nextV << "];";
        } else {
            cmd << "[" << curMV << "]drawtext=text='" << sanDrawText(asset.text) << "'" << getFontFileArg(asset.path) << ":fontsize=" << asset.fontSize 
                << ":fontcolor=white:x=" << asset.x << "-text_w/2:y=" << asset.y << "-text_h/2" << getEnableStr(asset) << "[" << nextV << "];";
        }
        curMV = nextV;
    }
    pads.push_back({curMV, mva});

    addSeqAsset(AssetPlacement::AFTER_MAIN);

    // CRITICAL FIX: Interleave [v][a] pads for concat
    for (const auto& p : pads) cmd << "[" << p.v << "][" << p.a << "]";
    cmd << "concat=n=" << pads.size() << ":v=1:a=1[conV][conA];";

    std::string finV = "conV";
    int topIdx = 0;
    for (size_t i = 0; i < m_assets.size(); ++i) {
        const auto& a = m_assets[i];
        if (!a.enabled || a.placement != AssetPlacement::ALWAYS_ON_TOP) continue;

        std::string nextV = "topv" + std::to_string(topIdx);
        if (a.type == AssetType::MEDIA) {
            if (assetIndices[i] == -1) continue;
            bool isImg = (a.path.find(".png") != std::string::npos || a.path.find(".jpg") != std::string::npos);
            std::string ovsrc = "ovsrc" + std::to_string(topIdx);
            cmd << "[" << assetIndices[i] << ":v]setsar=1[" << ovsrc << "];";
            cmd << "[" << finV << "][" << ovsrc << "]overlay=x=" << a.x << "-w/2:y=" << a.y << "-h/2" << getEnableStr(a);
            if (!isImg) cmd << ":shortest=1";
            cmd << "[" << nextV << "];";
        } else {
            // TEXT always on top
            cmd << "[" << finV << "]drawtext=text='" << sanDrawText(a.text) << "'" << getFontFileArg(a.path) << ":fontsize=" << a.fontSize 
                << ":fontcolor=white:x=" << a.x << "-text_w/2:y=" << a.y << "-text_h/2" << getEnableStr(a) << "[" << nextV << "];";
        }
        finV = nextV; topIdx++;
    }

    cmd << "[conA]loudnorm=I=-16[afin]\" ";
    cmd << "-map \"[" << finV << "]\" -map \"[afin]\" ";
    
    if (isGpu) {
        // High performance NVENC flags: zero-latency, high speed preset
        cmd << "-c:v h264_nvenc -preset p1 -tune hq -rc vbr -b:v 8M -maxrate:v 12M -bufsize:v 12M -spatial-aq 1 ";
    } else {
        cmd << "-c:v libx264 -preset veryfast -b:v 8M ";
    }
    
    cmd << "-pix_fmt yuv420p \"" << san(m_outputPath) << "\"";

    return cmd.str();
}