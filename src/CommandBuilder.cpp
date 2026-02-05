#include "CommandBuilder.hpp"
#include <sstream>
#include <iomanip>
#include <iostream>
#include <vector>

CommandBuilder::CommandBuilder() : m_encoder("h264_nvenc") {
    m_trimRange = {0.0, 99999.0};
}

void CommandBuilder::setMainVideo(const std::string& path) { m_mainVideoPath = path; }
void CommandBuilder::setIntro(const std::string& path) { m_introPath = path; }
void CommandBuilder::setTrailer(const std::string& path) { m_trailerPath = path; }
void CommandBuilder::setBar(const std::string& path, const std::string& barType) { 
    m_barPath = path; 
    m_barType = barType;
}
void CommandBuilder::setTrimRange(double tIn, double tOut) {
    m_trimRange = {tIn, tOut};
}
void CommandBuilder::setOutput(const std::string& path) { m_outputPath = path; }
void CommandBuilder::setEncoder(const std::string& encoder) { m_encoder = encoder; }
void CommandBuilder::setExecutable(const std::string& path) { m_ffmpegExe = path; }

// Helper to sanitize paths for FFmpeg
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

    if (m_mainVideoPath.empty() || m_outputPath.empty()) {

        return "Error: Main video and Output path are required.";

    }



    std::ostringstream cmd;

    cmd << "\"" << sanitizePath(m_ffmpegExe) << "\" -y ";



    // Dynamically track indices

    int idxTrailer = -1, idxIntro = -1, idxMain = -1, idxBar = -1;

    int currentIdx = 0;



    if (!m_trailerPath.empty()) { cmd << "-i \"" << sanitizePath(m_trailerPath) << "\" "; idxTrailer = currentIdx++; }

    if (!m_introPath.empty()) { cmd << "-i \"" << sanitizePath(m_introPath) << "\" "; idxIntro = currentIdx++; }

    

    // Main video

    cmd << "-i \"" << sanitizePath(m_mainVideoPath) << "\" "; 

    idxMain = currentIdx++;



    if (!m_barPath.empty()) { cmd << "-i \"" << sanitizePath(m_barPath) << "\" "; idxBar = currentIdx++; }



    cmd << "-filter_complex \"";



        // 1. Process Main Video



        std::string startT = formatTime(m_trimRange.start);



        std::string endT = formatTime(m_trimRange.end);



    



        cmd << "[" << idxMain << ":v]trim=start=" << startT;



        if (m_trimRange.end < 36000.0) cmd << ":end=" << endT;



        cmd << ",setpts=PTS-STARTPTS,scale=1920:1080,setsar=1,fps=30[main_v_cut];";



        



        cmd << "[" << idxMain << ":a]atrim=start=" << startT;



        if (m_trimRange.end < 36000.0) cmd << ":end=" << endT;



        cmd << ",asetpts=PTS-STARTPTS,aformat=sample_rates=48000:channel_layouts=stereo[main_a_cut];";



    



        // 2. Process Bar



        std::string lastV = "main_v_cut";



        if (idxBar != -1) {



            cmd << "[" << idxBar << ":v]loop=loop=-1:size=32767:start=0[bar_looped];";



            cmd << "[main_v_cut][bar_looped]overlay=x=0:y=0:shortest=1,setsar=1,fps=30[main_with_bar];";



            lastV = "main_with_bar";



        }



    



        // 3. Process Assets



        if (idxTrailer != -1) {



            cmd << "[" << idxTrailer << ":v]scale=1920:1080,setsar=1,fps=30[trailer_v];";



            cmd << "[" << idxTrailer << ":a]aformat=sample_rates=48000:channel_layouts=stereo[trailer_a];";



        }



        if (idxIntro != -1) {



            cmd << "[" << idxIntro << ":v]scale=1920:1080,setsar=1,fps=30[intro_v];";



            cmd << "[" << idxIntro << ":a]aformat=sample_rates=48000:channel_layouts=stereo[intro_a];";



        }



    



    // 4. Concat

    int n = 1;

    if (idxTrailer != -1) { cmd << "[trailer_v][trailer_a]"; n++; }

    if (idxIntro != -1) { cmd << "[intro_v][intro_a]"; n++; }

    

    cmd << "[" << lastV << "][main_a_cut]concat=n=" << n << ":v=1:a=1[v_concat][a_concat];";



    // 5. Audio Normalize

    cmd << "[a_concat]loudnorm=I=-16:TP=-1.5:LRA=11[a_final]\" ";



    cmd << "-map \"[v_concat]\" -map \"[a_final]\" ";

    cmd << "-c:v " << m_encoder << " -b:v 6M -pix_fmt yuv420p ";

    cmd << "\"" << sanitizePath(m_outputPath) << "\"";



    return cmd.str();

}
