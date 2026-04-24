import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

class TranscriptionSegment {
    final double start;
    final double end;
    final String text;

    TranscriptionSegment(double start, double end, String text) {
        this.start = start;
        this.end = end;
        this.text = text == null ? "" : text;
    }
}

class TranscriptionAnalyzer {
    private final List<TranscriptionSegment> segments = new ArrayList<>();

    void setSegments(List<TranscriptionSegment> newSegments) {
        segments.clear();
        if (newSegments != null) {
            segments.addAll(newSegments);
        }
    }

    boolean parseJson(String jsonContent) {
        segments.clear();
        if (jsonContent == null || jsonContent.trim().isEmpty()) {
            return false;
        }

        String transcriptionArray = resolveTranscriptionArray(jsonContent);
        if (transcriptionArray == null) {
            return false;
        }

        List<String> objects = splitTopLevelObjects(transcriptionArray);
        for (String object : objects) {
            String text = readStringField(object, "text", "");
            if (text.isEmpty() || "[BLANK_AUDIO]".equals(text)) {
                continue;
            }

            double fromMs = readNumberField(object, "from", Double.NaN);
            double toMs = readNumberField(object, "to", Double.NaN);
            if (Double.isNaN(fromMs) || Double.isNaN(toMs)) {
                String offsets = readObjectFieldRaw(object, "offsets");
                if (offsets != null) {
                    if (Double.isNaN(fromMs)) {
                        fromMs = readNumberField(offsets, "from", Double.NaN);
                    }
                    if (Double.isNaN(toMs)) {
                        toMs = readNumberField(offsets, "to", Double.NaN);
                    }
                }
            }

            if (Double.isNaN(fromMs) || Double.isNaN(toMs)) {
                continue;
            }

            segments.add(new TranscriptionSegment(fromMs / 1000.0, toMs / 1000.0, text));
        }
        return !segments.isEmpty();
    }

    boolean parseSrt(String srtContent) {
        segments.clear();
        if (srtContent == null || srtContent.trim().isEmpty()) {
            return false;
        }

        String normalized = srtContent.replace("\r\n", "\n").replace('\r', '\n');
        String[] blocks = normalized.split("\n\\s*\n");
        Pattern timePattern = Pattern.compile(
                "(\\d{2}:\\d{2}:\\d{2}[,.]\\d{3})\\s*-->\\s*(\\d{2}:\\d{2}:\\d{2}[,.]\\d{3})");

        for (String block : blocks) {
            String[] lines = block.trim().split("\n");
            if (lines.length < 2) {
                continue;
            }

            int timeLineIndex = lines[0].contains("-->") ? 0 : 1;
            if (timeLineIndex >= lines.length) {
                continue;
            }

            Matcher matcher = timePattern.matcher(lines[timeLineIndex]);
            if (!matcher.find()) {
                continue;
            }

            double start = parseSrtTime(matcher.group(1));
            double end = parseSrtTime(matcher.group(2));
            if (start < 0 || end < 0) {
                continue;
            }

            StringBuilder textBuilder = new StringBuilder();
            for (int i = timeLineIndex + 1; i < lines.length; i++) {
                if (!lines[i].trim().isEmpty()) {
                    if (textBuilder.length() > 0) {
                        textBuilder.append(' ');
                    }
                    textBuilder.append(lines[i].trim());
                }
            }

            String text = textBuilder.toString();
            if (!text.isEmpty()) {
                segments.add(new TranscriptionSegment(start, end, text));
            }
        }

        return !segments.isEmpty();
    }

    List<TranscriptionSegment> getSegments() {
        return Collections.unmodifiableList(segments);
    }

    double findStartKeyword() {
        return findStartKeyword(Arrays.asList("3", "2"));
    }

    double findStartKeyword(List<String> keywords) {
        List<String> resolvedKeywords = resolveKeywords(keywords, Arrays.asList("3", "2"));
        double lastEnd = -1.0;
        for (TranscriptionSegment segment : segments) {
            double duration = segment.end - segment.start;
            if (duration > 5.0) {
                continue;
            }
            for (String keyword : resolvedKeywords) {
                if (segment.text.contains(keyword)) {
                    lastEnd = segment.end;
                }
            }
        }
        return lastEnd < 0.0 ? 0.0 : lastEnd;
    }

    double findEndKeyword() {
        return findEndKeyword(Arrays.asList("掰掰", "Bye"));
    }

    double findEndKeyword(List<String> keywords) {
        List<String> resolvedKeywords = resolveKeywords(keywords, Arrays.asList("掰掰", "Bye"));
        double lastTimestamp = 0.0;
        for (TranscriptionSegment segment : segments) {
            for (String keyword : resolvedKeywords) {
                if (segment.text.contains(keyword)) {
                    lastTimestamp = segment.start;
                }
            }
        }
        return lastTimestamp;
    }

    private List<String> resolveKeywords(List<String> keywords, List<String> fallback) {
        if (keywords == null || keywords.isEmpty()) {
            return fallback;
        }
        return keywords;
    }

    private String resolveTranscriptionArray(String jsonContent) {
        String trimmed = jsonContent.trim();
        if (trimmed.startsWith("[")) {
            return trimmed;
        }

        String transcription = readArrayFieldRaw(trimmed, "transcription");
        if (transcription != null) {
            return transcription;
        }

        String resultObject = readObjectFieldRaw(trimmed, "result");
        if (resultObject != null) {
            return readArrayFieldRaw(resultObject, "transcription");
        }

        return null;
    }

    private List<String> splitTopLevelObjects(String arrayJson) {
        List<String> objects = new ArrayList<>();
        int start = arrayJson.indexOf('[');
        int end = arrayJson.lastIndexOf(']');
        if (start < 0 || end <= start) {
            return objects;
        }

        String body = arrayJson.substring(start + 1, end);
        int depth = 0;
        int objectStart = -1;
        boolean inString = false;
        boolean escaping = false;

        for (int i = 0; i < body.length(); i++) {
            char c = body.charAt(i);
            if (escaping) {
                escaping = false;
                continue;
            }
            if (inString && c == '\\') {
                escaping = true;
                continue;
            }
            if (c == '"') {
                inString = !inString;
                continue;
            }
            if (inString) {
                continue;
            }

            if (c == '{') {
                if (depth == 0) {
                    objectStart = i;
                }
                depth++;
            } else if (c == '}') {
                depth--;
                if (depth == 0 && objectStart >= 0) {
                    objects.add(body.substring(objectStart, i + 1));
                    objectStart = -1;
                }
            }
        }
        return objects;
    }

    private String readStringField(String objectJson, String field, String fallback) {
        Pattern pattern = Pattern.compile("\"" + Pattern.quote(field) + "\"\\s*:\\s*\"((?:\\\\.|[^\"])*)\"");
        Matcher matcher = pattern.matcher(objectJson);
        return matcher.find() ? unescape(matcher.group(1)) : fallback;
    }

    private double readNumberField(String objectJson, String field, double fallback) {
        Pattern pattern = Pattern.compile("\"" + Pattern.quote(field) + "\"\\s*:\\s*(-?\\d+(?:\\.\\d+)?)");
        Matcher matcher = pattern.matcher(objectJson);
        if (!matcher.find()) {
            return fallback;
        }
        try {
            return Double.parseDouble(matcher.group(1));
        } catch (NumberFormatException exception) {
            return fallback;
        }
    }

    private String readArrayFieldRaw(String objectJson, String field) {
        Pattern pattern = Pattern.compile("\"" + Pattern.quote(field) + "\"\\s*:");
        Matcher matcher = pattern.matcher(objectJson);
        if (!matcher.find()) {
            return null;
        }
        int start = objectJson.indexOf('[', matcher.end());
        if (start < 0) {
            return null;
        }
        int end = findMatchingBracket(objectJson, start, '[', ']');
        return end < 0 ? null : objectJson.substring(start, end + 1);
    }

    private String readObjectFieldRaw(String objectJson, String field) {
        Pattern pattern = Pattern.compile("\"" + Pattern.quote(field) + "\"\\s*:");
        Matcher matcher = pattern.matcher(objectJson);
        if (!matcher.find()) {
            return null;
        }
        int start = objectJson.indexOf('{', matcher.end());
        if (start < 0) {
            return null;
        }
        int end = findMatchingBracket(objectJson, start, '{', '}');
        return end < 0 ? null : objectJson.substring(start, end + 1);
    }

    private int findMatchingBracket(String text, int start, char open, char close) {
        int depth = 0;
        boolean inString = false;
        boolean escaping = false;
        for (int i = start; i < text.length(); i++) {
            char c = text.charAt(i);
            if (escaping) {
                escaping = false;
                continue;
            }
            if (inString && c == '\\') {
                escaping = true;
                continue;
            }
            if (c == '"') {
                inString = !inString;
                continue;
            }
            if (inString) {
                continue;
            }
            if (c == open) {
                depth++;
            } else if (c == close) {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
        }
        return -1;
    }

    private String unescape(String value) {
        StringBuilder builder = new StringBuilder();
        boolean escaping = false;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (escaping) {
                switch (c) {
                    case 'n':
                        builder.append('\n');
                        break;
                    case 'r':
                        builder.append('\r');
                        break;
                    case 't':
                        builder.append('\t');
                        break;
                    case '\\':
                        builder.append('\\');
                        break;
                    case '"':
                        builder.append('"');
                        break;
                    default:
                        builder.append(c);
                        break;
                }
                escaping = false;
            } else if (c == '\\') {
                escaping = true;
            } else {
                builder.append(c);
            }
        }
        if (escaping) {
            builder.append('\\');
        }
        return builder.toString();
    }

    private double parseSrtTime(String value) {
        String normalized = value.replace(',', '.');
        String[] parts = normalized.split(":");
        if (parts.length != 3) {
            return -1.0;
        }
        try {
            double hours = Double.parseDouble(parts[0]);
            double minutes = Double.parseDouble(parts[1]);
            double seconds = Double.parseDouble(parts[2]);
            return hours * 3600.0 + minutes * 60.0 + seconds;
        } catch (NumberFormatException exception) {
            return -1.0;
        }
    }
}
