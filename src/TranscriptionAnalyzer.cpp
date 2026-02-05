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
    
    // Look for the start of the segments array
    size_t pos = jsonContent.find("\"transcription\":");
    if (pos == std::string::npos) pos = 0; // Fallback to start of file

    while (true) {
        TranscriptionSegment seg;
        
        // Find next "text"
        size_t textKey = jsonContent.find("\"text\":", pos);
        if (textKey == std::string::npos) break;
        
        // Extract text content
        size_t quoteStart = jsonContent.find("\"", textKey + 7);
        if (quoteStart == std::string::npos) break;
        quoteStart++;
        size_t quoteEnd = jsonContent.find("\"", quoteStart);
        if (quoteEnd == std::string::npos) break;
        seg.text = jsonContent.substr(quoteStart, quoteEnd - quoteStart);

        // Look for timing info (could be "start"/"end" or "from"/"to" inside "offsets")
        // We look backwards or forwards within a small window around the text
        size_t searchPos = jsonContent.rfind("{", textKey);
        
        // Try to find start time: "start": or "from":
        size_t startKey = jsonContent.find("\"start\":", searchPos);
        if (startKey == std::string::npos) startKey = jsonContent.find("\"from\":", searchPos);
        
        if (startKey != std::string::npos) {
            size_t valStart = jsonContent.find_first_of("0123456789", startKey);
            size_t valEnd = jsonContent.find_first_not_of("0123456789.", valStart);
            seg.start = std::stod(jsonContent.substr(valStart, valEnd - valStart));
        }

        // Try to find end time: "end": or "to":
        size_t endKey = jsonContent.find("\"end\":", startKey != std::string::npos ? startKey : searchPos);
        if (endKey == std::string::npos) endKey = jsonContent.find("\"to\":", searchPos);

        if (endKey != std::string::npos) {
            size_t valStart = jsonContent.find_first_of("0123456789", endKey);
            size_t valEnd = jsonContent.find_first_not_of("0123456789.", valStart);
            seg.end = std::stod(jsonContent.substr(valStart, valEnd - valStart));
        }

        // Convert ms to s if needed (whisper uses ms in some versions)
        if (seg.start > 1000.0 || seg.end > 1000.0) {
            seg.start /= 1000.0;
            seg.end /= 1000.0;
        }

        m_segments.push_back(seg);
        pos = quoteEnd + 1;
    }
    return !m_segments.empty();
}

double TranscriptionAnalyzer::findStartKeyword(const std::vector<std::string>& keywords) const {
    double lastStart = -1.0;
    for (const auto& segment : m_segments) {
        for (const auto& kw : keywords) {
            if (segment.text.find(kw) != std::string::npos) {
                lastStart = segment.start;
            }
        }
    }
    return (lastStart < 0.0) ? 0.0 : lastStart;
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