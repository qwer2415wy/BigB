#ifndef SILENCE_DETECTOR_HPP
#define SILENCE_DETECTOR_HPP

#include <string>
#include <vector>

struct SilenceInterval {
    double start;
    double end;
    double duration;
};

class SilenceDetector {
public:
    explicit SilenceDetector(double noiseThreshold = -40.0, double minDuration = 0.2);

    // Parses the output of ffmpeg -af silencedetect
    bool parseLog(const std::string& ffmpegLog);

    // Get the first non-silent point after a specific timestamp
    double getFirstNonSilentPointAfter(double timestamp, double padding = -0.2) const;

    // Get the last non-silent point before a specific timestamp, but after minBound
    double getLastNonSilentPointBefore(double timestamp, double minBound, double padding = 0.2) const;

    const std::vector<SilenceInterval>& getSilenceIntervals() const { return m_intervals; }

private:
    double m_noiseThreshold;
    double m_minDuration;
    std::vector<SilenceInterval> m_intervals;
};

#endif // SILENCE_DETECTOR_HPP
