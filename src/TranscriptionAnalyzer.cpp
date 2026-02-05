#include "TranscriptionAnalyzer.hpp"
#include <algorithm>
#include <sstream>
#include <iostream>

void TranscriptionAnalyzer::setSegments(const std::vector<TranscriptionSegment>& segments) {
    m_segments = segments;
}

bool TranscriptionAnalyzer::parseJson(const std::string& jsonContent) {
    m_segments.clear();
    
    size_t pos = 0;
    while ((pos = jsonContent.find("\"text\":", pos)) != std::string::npos) {
        TranscriptionSegment seg;
        
        size_t quoteStart = jsonContent.find("\"", pos + 7);
        if (quoteStart == std::string::npos) break;
        quoteStart++;
        size_t quoteEnd = jsonContent.find("\"", quoteStart);
        if (quoteEnd == std::string::npos) break;
        seg.text = jsonContent.substr(quoteStart, quoteEnd - quoteStart);
        
        if (seg.text == "ctx" || seg.text.find("[") != std::string::npos) {
            pos = quoteEnd + 1;
            continue;
        }

        size_t objStart = jsonContent.rfind("{", pos);
        size_t fromKey = jsonContent.find("\"from\":", objStart);
        size_t toKey = jsonContent.find("\"to\":", objStart);
        
        if (fromKey != std::string::npos && toKey != std::string::npos) {
            auto getVal = [&](size_t k) {
                size_t vs = jsonContent.find_first_of("0123456789", k);
                size_t ve = jsonContent.find_first_not_of("0123456789", vs);
                return std::stod(jsonContent.substr(vs, ve - vs));
            };
            seg.start = getVal(fromKey) / 1000.0;
            seg.end = getVal(toKey) / 1000.0;
        }

        if (!seg.text.empty()) m_segments.push_back(seg);
        pos = quoteEnd + 1;
    }
    return !m_segments.empty();
}

double TranscriptionAnalyzer::findStartKeyword(const std::vector<std::string>& keywords) const {
    double lastEnd = -1.0;
    for (const auto& segment : m_segments) {
        double duration = segment.end - segment.start;
        // Countdown segments are typically short. Avoid matching keywords in long sentences.
        if (duration > 2.0) continue;

        for (const auto& kw : keywords) {
            if (segment.text.find(kw) != std::string::npos) {
                lastEnd = segment.end;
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
