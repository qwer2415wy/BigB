#include "SilenceDetector.hpp"
#include <regex>
#include <iostream>
#include <algorithm>

SilenceDetector::SilenceDetector(double noiseThreshold, double minDuration)
    : m_noiseThreshold(noiseThreshold), m_minDuration(minDuration) {}

bool SilenceDetector::parseLog(const std::string& ffmpegLog) {
    m_intervals.clear();
    
    // Regex for: [silencedetect @ 000001f3f6e5c3c0] silence_start: 1.234
    // and: [silencedetect @ 000001f3f6e5c3c0] silence_end: 2.345 | silence_duration: 1.111
    std::regex startRegex(R"(silence_start: ([\d\.]+))");
    std::regex endRegex(R"(silence_end: ([\d\.]+) \| silence_duration: ([\d\.]+))");

    auto lines = std::vector<std::string>();
    size_t pos = 0;
    size_t prev = 0;
    while ((pos = ffmpegLog.find('\n', prev)) != std::string::npos) {
        lines.push_back(ffmpegLog.substr(prev, pos - prev));
        prev = pos + 1;
    }
    lines.push_back(ffmpegLog.substr(prev));

    SilenceInterval currentInterval = {0, 0, 0};
    bool foundStart = false;

    for (const auto& line : lines) {
        std::smatch match;
        if (std::regex_search(line, match, startRegex)) {
            currentInterval.start = std::stod(match[1].str());
            foundStart = true;
        } else if (std::regex_search(line, match, endRegex)) {
            if (foundStart) {
                currentInterval.end = std::stod(match[1].str());
                currentInterval.duration = std::stod(match[2].str());
                m_intervals.push_back(currentInterval);
                foundStart = false;
            }
        }
    }

    return !m_intervals.empty();
}

double SilenceDetector::getFirstNonSilentPointAfter(double timestamp, double padding) const {
    // If no silence is detected, just return the timestamp
    if (m_intervals.empty()) return timestamp;

    for (const auto& interval : m_intervals) {
        // If the silence interval ends after our search timestamp
        // And the silence was long enough (at least 0.3s) to be a real break after countdown
        if (interval.end > timestamp && interval.duration > 0.3) {
            return std::max(0.0, interval.end - 0.05); 
        }
    }

    return timestamp;
}

double SilenceDetector::getLastNonSilentPointBefore(double timestamp, double minBound, double padding) const {
    // If no silence is detected, return the original timestamp
    if (m_intervals.empty()) return timestamp;

    // Search backwards for the last silence that starts after minBound and before the timestamp
    double lastPoint = timestamp;
    for (const auto& interval : m_intervals) {
        // We only care about silences that occur between our start and end points
        if (interval.start < timestamp && interval.start > minBound) {
            // We want the LATEST such silence start (closest to our keyword)
            lastPoint = interval.start;
        }
    }

    // Add a bit of padding so we don't cut off the last word's tail
    return std::max(minBound, lastPoint + 0.2);
}
