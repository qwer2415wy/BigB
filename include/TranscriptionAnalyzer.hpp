#ifndef TRANSCRIPTION_ANALYZER_HPP
#define TRANSCRIPTION_ANALYZER_HPP

#include <string>
#include <vector>

struct TranscriptionSegment {
    double start;
    double end;
    std::string text;
};

class TranscriptionAnalyzer {
public:
    TranscriptionAnalyzer() = default;

    // Simulates or wraps whisper.cpp results
    void setSegments(const std::vector<TranscriptionSegment>& segments);

    // Parse whisper.cpp JSON output
    bool parseJson(const std::string& jsonContent);
    bool parseSrt(const std::string& srtContent);

    const std::vector<TranscriptionSegment>& getSegments() const { return m_segments; }

    // Find the first occurrence of keywords like "3, 2" or "3, 2, 1"
    double findStartKeyword(const std::vector<std::string>& keywords = {"3", "2"}) const;

    // Find the last occurrence of keywords like "掰掰" or "Bye Bye"
    double findEndKeyword(const std::vector<std::string>& keywords = {"掰掰", "Bye"}) const;

private:
    std::vector<TranscriptionSegment> m_segments;
};

#endif // TRANSCRIPTION_ANALYZER_HPP
