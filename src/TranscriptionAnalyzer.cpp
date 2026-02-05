#include "TranscriptionAnalyzer.hpp"
#include <algorithm>
#include <sstream>
#include <iostream>

void TranscriptionAnalyzer::setSegments(const std::vector<TranscriptionSegment>& segments) {
    m_segments = segments;
}

static double srtTimeToSeconds(const std::string& timeStr) {
    // Format: 00:00:01,500
    int h, m, s, ms;
    if (sscanf(timeStr.c_str(), "%d:%d:%d,%d", &h, &m, &s, &ms) == 4) {
        return h * 3600.0 + m * 60.0 + s + ms / 1000.0;
    }
    return 0.0;
}

bool TranscriptionAnalyzer::parseSrt(const std::string& srtContent) {
    m_segments.clear();
    std::stringstream ss(srtContent);
    std::string line;
    
    TranscriptionSegment currentSeg;
    int state = 0; // 0: Index, 1: Time, 2: Text

    while (std::getline(ss, line)) {
        if (line.empty() || line == "\r") {
            if (state == 2) {
                m_segments.push_back(currentSeg);
                currentSeg.text = "";
            }
            state = 0;
            continue;
        }

        if (state == 0) {
            state = 1;
        } else if (state == 1) {
            // Time line: 00:00:00,000 --> 00:00:02,000
            size_t arrowPos = line.find(" --> ");
            if (arrowPos != std::string::npos) {
                currentSeg.start = srtTimeToSeconds(line.substr(0, arrowPos));
                currentSeg.end = srtTimeToSeconds(line.substr(arrowPos + 5));
                state = 2;
            }
        } else if (state == 2) {
            if (!currentSeg.text.empty()) currentSeg.text += " ";
            currentSeg.text += line;
        }
    }
    
    // Last segment
    if (state == 2 && !currentSeg.text.empty()) {
        m_segments.push_back(currentSeg);
    }

    return !m_segments.empty();
}

bool TranscriptionAnalyzer::parseJson(const std::string& jsonContent) {
    m_segments.clear();
    
    size_t pos = 0;
    while ((pos = jsonContent.find("\"text\":", pos)) != std::string::npos) {
        TranscriptionSegment seg;
        
        // 1. Extract Text
        size_t quoteStart = jsonContent.find("\"", pos + 7);
        if (quoteStart == std::string::npos) break;
        quoteStart++;
        size_t quoteEnd = jsonContent.find("\"", quoteStart);
        if (quoteEnd == std::string::npos) break;
        seg.text = jsonContent.substr(quoteStart, quoteEnd - quoteStart);
        
        // Skip some internal markers
        if (seg.text == "ctx" || seg.text.find("[") != std::string::npos) {
            pos = quoteEnd + 1;
            continue;
        }

        // 2. Look for Timing inside "offsets"
        size_t objStart = jsonContent.rfind("{", pos);
        
        // whisper.cpp uses "from" and "to" inside "offsets" in milliseconds
        size_t fromKey = jsonContent.find("\"from\":", objStart);
        size_t toKey = jsonContent.find("\"to\":", objStart);
        
        if (fromKey != std::string::npos && toKey != std::string::npos) {
            auto getVal = [&](size_t k) {
                size_t vs = jsonContent.find_first_of("0123456789", k);
                size_t ve = jsonContent.find_first_not_of("0123456789.", vs); // Added dot for decimal
                std::string vStr = jsonContent.substr(vs, ve - vs);
                try { return std::stod(vStr); } catch (...) { return 0.0; }
            };
            seg.start = getVal(fromKey) / 1000.0;
            seg.end = getVal(toKey) / 1000.0;
        } else {
            // Fallback for top-level "start"/"end"
            size_t sKey = jsonContent.find("\"start\":", objStart);
            size_t eKey = jsonContent.find("\"end\":", objStart);
            if (sKey != std::string::npos && eKey != std::string::npos) {
                auto getVal = [&](size_t k) {
                    size_t vs = jsonContent.find_first_of("0123456789", k);
                    size_t ve = jsonContent.find_first_not_of("0123456789.", vs);
                    return std::stod(jsonContent.substr(vs, ve - vs));
                };
                double s = getVal(sKey);
                double e = getVal(eKey);
                seg.start = (s > 500.0) ? s / 1000.0 : s;
                seg.end = (e > 500.0) ? e / 1000.0 : e;
            }
        }

        if (!seg.text.empty()) {
            m_segments.push_back(seg);
        }
        pos = quoteEnd + 1;
    }
    return !m_segments.empty();
}

double TranscriptionAnalyzer::findStartKeyword(const std::vector<std::string>& keywords) const {
    double lastEnd = -1.0;
    for (const auto& segment : m_segments) {
        for (const auto& kw : keywords) {
            if (segment.text.find(kw) != std::string::npos) {
                lastEnd = segment.end; // Use segment end
            }
        }
    }
    return (lastEnd < 0.0) ? 0.0 : lastEnd;
}

double TranscriptionAnalyzer::findEndKeyword(const std::vector<std::string>& keywords) const {
    double lastTimestamp = 0.0;
    for (const auto& segment : m_segments) {
        for (const auto& kw : keywords) {
            if (segment.text.find(kw) != std::string::npos) lastTimestamp = segment.start;
        }
    }
    return lastTimestamp;
}