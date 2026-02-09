#include "TranscriptionAnalyzer.hpp"
#include <algorithm>
#include <sstream>
#include <iostream>
#include "json.hpp"

using json = nlohmann::json;

void TranscriptionAnalyzer::setSegments(const std::vector<TranscriptionSegment>& segments) {
    m_segments = segments;
}

bool TranscriptionAnalyzer::parseJson(const std::string& jsonContent) {
    m_segments.clear();
    try {
        json j = json::parse(jsonContent);
        json trans;
        if (j.is_array()) trans = j;
        else if (j.contains("transcription") && j["transcription"].is_array()) trans = j["transcription"];
        else if (j.contains("result") && j["result"].contains("transcription")) trans = j["result"]["transcription"];

        if (!trans.is_null()) {
            for (const auto& item : trans) {
                TranscriptionSegment seg;
                double fromVal = 0, toVal = 0;
                if (item.contains("from")) fromVal = item["from"].get<double>();
                else if (item.contains("offsets") && item["offsets"].contains("from")) fromVal = item["offsets"]["from"].get<double>();
                
                if (item.contains("to")) toVal = item["to"].get<double>();
                else if (item.contains("offsets") && item["offsets"].contains("to")) toVal = item["offsets"]["to"].get<double>();

                seg.start = fromVal / 1000.0;
                seg.end = toVal / 1000.0;
                if (item.contains("text")) seg.text = item["text"].get<std::string>();
                
                if (!seg.text.empty() && seg.text != "[BLANK_AUDIO]") {
                    m_segments.push_back(seg);
                }
            }
        }
    } catch (...) {
        return false;
    }
    return !m_segments.empty();
}

double TranscriptionAnalyzer::findStartKeyword(const std::vector<std::string>& keywords) const {
    double lastEnd = -1.0;
    // Head section is usually within first 10 seconds of analysis
    for (const auto& segment : m_segments) {
        if (segment.start > 10.0) continue; 
        for (const auto& kw : keywords) {
            if (segment.text.find(kw) != std::string::npos) {
                if (segment.end > lastEnd) {
                    lastEnd = segment.end;
                }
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