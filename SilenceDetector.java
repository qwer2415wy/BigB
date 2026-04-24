import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

class SilenceInterval {
    final double start;
    final double end;
    final double duration;

    SilenceInterval(double start, double end, double duration) {
        this.start = start;
        this.end = end;
        this.duration = duration;
    }
}

class SilenceDetector {
    private static final Pattern START_PATTERN = Pattern.compile("silence_start:\\s*([\\d.]+)");
    private static final Pattern END_PATTERN = Pattern.compile("silence_end:\\s*([\\d.]+)\\s*\\|\\s*silence_duration:\\s*([\\d.]+)");

    private final double noiseThreshold;
    private final double minDuration;
    private final List<SilenceInterval> intervals = new ArrayList<>();

    SilenceDetector() {
        this(-40.0, 0.2);
    }

    SilenceDetector(double noiseThreshold, double minDuration) {
        this.noiseThreshold = noiseThreshold;
        this.minDuration = minDuration;
    }

    boolean parseLog(String ffmpegLog) {
        intervals.clear();
        if (ffmpegLog == null || ffmpegLog.isEmpty()) {
            return false;
        }

        String[] lines = ffmpegLog.replace("\r\n", "\n").replace('\r', '\n').split("\n");
        double currentStart = -1.0;

        for (String line : lines) {
            Matcher startMatcher = START_PATTERN.matcher(line);
            if (startMatcher.find()) {
                currentStart = parseDouble(startMatcher.group(1), -1.0);
                continue;
            }

            Matcher endMatcher = END_PATTERN.matcher(line);
            if (endMatcher.find() && currentStart >= 0.0) {
                double end = parseDouble(endMatcher.group(1), -1.0);
                double duration = parseDouble(endMatcher.group(2), -1.0);
                if (end >= 0.0 && duration >= 0.0) {
                    if (duration >= minDuration) {
                        intervals.add(new SilenceInterval(currentStart, end, duration));
                    }
                }
                currentStart = -1.0;
            }
        }

        return !intervals.isEmpty();
    }

    double getFirstNonSilentPointAfter(double timestamp) {
        return getFirstNonSilentPointAfter(timestamp, -0.2);
    }

    double getFirstNonSilentPointAfter(double timestamp, double padding) {
        if (intervals.isEmpty()) {
            return timestamp;
        }
        for (SilenceInterval interval : intervals) {
            if (interval.end > (timestamp + 0.05)) {
                return Math.max(0.0, interval.end - 0.05);
            }
        }
        return timestamp;
    }

    double getLastNonSilentPointBefore(double timestamp, double minBound) {
        return getLastNonSilentPointBefore(timestamp, minBound, 0.2);
    }

    double getLastNonSilentPointBefore(double timestamp, double minBound, double padding) {
        if (intervals.isEmpty()) {
            return timestamp;
        }

        double lastPoint = timestamp;
        for (SilenceInterval interval : intervals) {
            if (interval.start < timestamp && interval.start > minBound) {
                lastPoint = interval.start;
            }
        }
        return Math.max(minBound, lastPoint + 0.2);
    }

    List<SilenceInterval> getSilenceIntervals() {
        return Collections.unmodifiableList(intervals);
    }

    double getNoiseThreshold() {
        return noiseThreshold;
    }

    double getMinDuration() {
        return minDuration;
    }

    private double parseDouble(String text, double fallback) {
        try {
            return Double.parseDouble(text);
        } catch (NumberFormatException exception) {
            return fallback;
        }
    }
}
