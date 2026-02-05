#include "CommandBuilder.hpp"
#include <sstream>
#include <iomanip>
#include <iostream>
#include <vector>

CommandBuilder::CommandBuilder() : m_encoder("h264_nvenc") {
    m_previewTrim = {0.0, 99999.0};
    m_mainTrim = {0.0, 99999.0};
}

void CommandBuilder::setPreview(const std::string& path) { m_previewPath = path; }
void CommandBuilder::setMainVideo(const std::string& path) { m_mainVideoPath = path; }
void CommandBuilder::setIntro(const std::string& path) { m_introPath = path; }
void CommandBuilder::setTrailer(const std::string& path) { m_trailerPath = path; }
void CommandBuilder::setBar(const std::string& path, const std::string& barType) { 
    m_barPath = path; m_barType = barType;
}
void CommandBuilder::setPreviewTrim(double tIn, double tOut) { m_previewTrim = {tIn, tOut}; }
void CommandBuilder::setMainTrim(double tIn, double tOut) { m_mainTrim = {tIn, tOut}; }
void CommandBuilder::setOutput(const std::string& path) { m_outputPath = path; }
void CommandBuilder::setEncoder(const std::string& encoder) { m_encoder = encoder; }
void CommandBuilder::setExecutable(const std::string& path) { m_ffmpegExe = path; }

static std::string sanitizePath(const std::string& path) {
    if (path.empty()) return "";
    std::string p = path;
    for (size_t i = 0; i < p.length(); ++i) {
        if (p[i] == '\\') p[i] = '/';
    }
    return p;
}

std::string CommandBuilder::formatTime(double seconds) const {
    std::ostringstream oss;
    oss << std::fixed << std::setprecision(3) << seconds;
    return oss.str();
}

std::string CommandBuilder::build() const {
    if (m_mainVideoPath.empty() || m_outputPath.empty()) return "Error: Missing paths.";

    std::ostringstream cmd;
    // Added -hwaccel auto for hardware acceleration if available
    cmd << "\"" << sanitizePath(m_ffmpegExe) << "\" -hwaccel auto -y ";

    int idxPreview = -1, idxIntro = -1, idxMain = -1, idxTrailer = -1, idxBar = -1;
    int cur = 0;

    if (!m_previewPath.empty()) { cmd << "-i \"" << sanitizePath(m_previewPath) << "\" "; idxPreview = cur++; }
    if (!m_introPath.empty()) { cmd << "-i \"" << sanitizePath(m_introPath) << "\" "; idxIntro = cur++; }
    cmd << "-i \"" << sanitizePath(m_mainVideoPath) << "\" "; idxMain = cur++;
    if (!m_trailerPath.empty()) { cmd << "-i \"" << sanitizePath(m_trailerPath) << "\" "; idxTrailer = cur++; }
    if (!m_barPath.empty()) { cmd << "-i \"" << sanitizePath(m_barPath) << "\" "; idxBar = cur++; }

    cmd << "-filter_complex \"";

    // 1. Process Preview
    if (idxPreview != -1) {
        std::string s = formatTime(m_previewTrim.start), e = formatTime(m_previewTrim.end);
        cmd << "[" << idxPreview << ":v]trim=start=" << s << ":end=" << e << ",setpts=PTS-STARTPTS,scale=1920:1080,fps=30[pv];";
        cmd << "[" << idxPreview << ":a]atrim=start=" << s << ":end=" << e << ",asetpts=PTS-STARTPTS,aformat=sample_rates=48000:channel_layouts=stereo[pa];";
    }

    // 2. Process Intro
    if (idxIntro != -1) {
        cmd << "[" << idxIntro << ":v]scale=1920:1080,setsar=1,fps=30[iv];";
        cmd << "[" << idxIntro << ":a]aformat=sample_rates=48000:channel_layouts=stereo[ia];";
    }

    // 3. Process Main + Bar
    std::string sM = formatTime(m_mainTrim.start), eM = formatTime(m_mainTrim.end);
    cmd << "[" << idxMain << ":v]trim=start=" << sM << ":end=" << eM << ",setpts=PTS-STARTPTS,scale=1920:1080,setsar=1,fps=30[mv_cut];";
    cmd << "[" << idxMain << ":a]atrim=start=" << sM << ":end=" << eM << ",asetpts=PTS-STARTPTS,aformat=sample_rates=48000:channel_layouts=stereo[ma_cut];";

    std::string finalMainV = "mv_cut";
    if (idxBar != -1) {
        // Use 'format=rgba' to ensure alpha is preserved, then overlay
        cmd << "[" << idxBar << ":v]loop=loop=-1:size=32767:start=0,format=rgba[bar_l];";
        cmd << "[mv_cut][bar_l]overlay=x=0:y=0:shortest=1,fps=30[mv_bar];";
        finalMainV = "mv_bar";
    }

    // 4. Process Trailer
    if (idxTrailer != -1) {
        cmd << "[" << idxTrailer << ":v]scale=1920:1080,setsar=1,fps=30[tv];";
        cmd << "[" << idxTrailer << ":a]aformat=sample_rates=48000:channel_layouts=stereo[ta];";
    }

    // 5. Concat in Order: Preview -> Intro -> Main -> Trailer
    int n = 0;
    if (idxPreview != -1) { cmd << "[pv][pa]"; n++; }
    if (idxIntro != -1) { cmd << "[iv][ia]"; n++; }
    cmd << "[" << finalMainV << "][ma_cut]"; n++;
    if (idxTrailer != -1) { cmd << "[tv][ta]"; n++; }

    cmd << "concat=n=" << n << ":v=1:a=1[v_con][a_con];";
    cmd << "[a_con]loudnorm=I=-16:TP=-1.5:LRA=11[a_fin]\" ";

    cmd << "-map \"[v_con]\" -map \"[a_fin]\" -c:v " << m_encoder << " -b:v 6M -pix_fmt yuv420p \"" << sanitizePath(m_outputPath) << "\"";

    return cmd.str();
}