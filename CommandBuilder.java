import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

class CommandBuilder {
    private static final int PLACEMENT_BEFORE_PREVIEW = 0;
    private static final int PLACEMENT_BEFORE_MAIN = 1;
    private static final int PLACEMENT_AFTER_MAIN = 2;
    private static final int PLACEMENT_ALWAYS_ON_TOP = 3;
    private static final int PLACEMENT_DURING_PREVIEW = 4;
    private static final int PLACEMENT_DURING_MAIN = 5;
    private static final int PLACEMENT_CUSTOM = 6;

    private static final int TYPE_MEDIA = 0;

    private String previewPath;
    private ClipTime previewTrim = new ClipTime(0.0, 0.0);

    private String mainPath;
    private ClipTime mainTrim = new ClipTime(0.0, 0.0);

    private List<AssetConfigData> assets = new ArrayList<>();
    private String outputPath;
    private String encoder = "h264_nvenc";
    private String ffmpegExe = "ffmpeg";

    void setPreview(String path, double start, double end) {
        previewPath = path;
        previewTrim = new ClipTime(start, end);
    }

    void setMainVideo(String path, double start, double end) {
        mainPath = path;
        mainTrim = new ClipTime(start, end);
    }

    void setActorAssets(List<AssetConfigData> assetList) {
        assets = new ArrayList<>();
        if (assetList == null) {
            return;
        }
        for (AssetConfigData asset : assetList) {
            assets.add(asset.copy());
        }
    }

    void setOutput(String path) {
        outputPath = path;
    }

    void setEncoder(String value) {
        if (value != null && !value.trim().isEmpty()) {
            encoder = value;
        }
    }

    void setExecutable(String path) {
        if (path != null && !path.trim().isEmpty()) {
            ffmpegExe = path;
        }
    }

    String build() {
        if (mainPath == null || mainPath.trim().isEmpty()) {
            return "Error: No main video.";
        }

        StringBuilder command = new StringBuilder();
        command.append("\"").append(sanitizePath(ffmpegExe)).append("\" -y ");

        boolean useGpu = "h264_nvenc".equals(encoder);
        if (useGpu) {
            command.append("-hwaccel cuda -hwaccel_device 0 ");
        }

        int previewIndex = -1;
        int mainIndex = -1;
        List<Integer> assetIndices = new ArrayList<>();
        int currentInputIndex = 0;

        if (notBlank(previewPath)) {
            command.append("-i \"").append(sanitizePath(previewPath)).append("\" ");
            previewIndex = currentInputIndex++;
        }

        command.append("-i \"").append(sanitizePath(mainPath)).append("\" ");
        mainIndex = currentInputIndex++;

        for (AssetConfigData asset : assets) {
            if (asset.enabled && asset.type == TYPE_MEDIA && notBlank(asset.path)) {
                boolean isImage = isImage(asset.path);
                if (isImage && asset.placement != PLACEMENT_ALWAYS_ON_TOP) {
                    command.append("-loop 1 -t 3 ");
                }
                command.append("-i \"").append(sanitizePath(asset.path)).append("\" ");
                assetIndices.add(currentInputIndex++);
            } else {
                assetIndices.add(-1);
            }
        }

        command.append("-filter_complex \"");

        List<PadPair> pads = new ArrayList<>();
        addSequentialAssets(command, pads, assetIndices, PLACEMENT_BEFORE_PREVIEW);

        if (previewIndex != -1) {
            String previewVideoBase = "pvv_base";
            String previewAudio = "pva";
            command.append("[").append(previewIndex).append(":v]trim=start=")
                    .append(formatTime(previewTrim.start)).append(":end=")
                    .append(formatTime(previewTrim.end)).append(",setpts=PTS-STARTPTS,")
                    .append("scale=1920:1080:force_original_aspect_ratio=decrease,")
                    .append("pad=1920:1080:(ow-iw)/2:(oh-ih)/2,setsar=1,fps=30[")
                    .append(previewVideoBase).append("];");

            command.append("[").append(previewIndex).append(":a]atrim=start=")
                    .append(formatTime(previewTrim.start)).append(":end=")
                    .append(formatTime(previewTrim.end)).append(",asetpts=PTS-STARTPTS,")
                    .append("aresample=async=1:min_comp=0.01,aformat=sample_rates=48000:channel_layouts=stereo[")
                    .append(previewAudio).append("];");

            String currentVideo = previewVideoBase;
            int previewOverlayIndex = 0;
            for (int i = 0; i < assets.size(); i++) {
                AssetConfigData asset = assets.get(i);
                if (!asset.enabled || asset.placement != PLACEMENT_DURING_PREVIEW) {
                    continue;
                }

                String nextVideo = "pv_ov" + previewOverlayIndex++;
                if (asset.type == TYPE_MEDIA) {
                    if (assetIndices.get(i) == -1) {
                        continue;
                    }
                    boolean isImage = isImage(asset.path);
                    String overlaySource = "pv_ovs" + previewOverlayIndex;
                    command.append("[").append(assetIndices.get(i)).append(":v]setsar=1[")
                            .append(overlaySource).append("];");
                    command.append("[").append(currentVideo).append("][").append(overlaySource)
                            .append("]overlay=x=").append(asset.x).append("-w/2:y=").append(asset.y).append("-h/2")
                            .append(enableClause(asset));
                    if (!isImage) {
                        command.append(":shortest=1");
                    }
                    command.append("[").append(nextVideo).append("];");
                } else {
                    command.append("[").append(currentVideo).append("]drawtext=text='")
                            .append(sanitizeDrawText(asset.text)).append("'")
                            .append(fontFileArg(asset.path)).append(":fontsize=")
                            .append(asset.fontSize)
                            .append(":fontcolor=white:x=").append(asset.x).append("-text_w/2:y=")
                            .append(asset.y).append("-text_h/2")
                            .append(enableClause(asset))
                            .append("[").append(nextVideo).append("];");
                }
                currentVideo = nextVideo;
            }
            pads.add(new PadPair(currentVideo, previewAudio));
        }

        addSequentialAssets(command, pads, assetIndices, PLACEMENT_BEFORE_MAIN);

        String mainVideoBase = "mvv_base";
        String mainAudio = "mva";
        command.append("[").append(mainIndex).append(":v]trim=start=")
                .append(formatTime(mainTrim.start)).append(":end=")
                .append(formatTime(mainTrim.end)).append(",setpts=PTS-STARTPTS,")
                .append("scale=1920:1080:force_original_aspect_ratio=decrease,")
                .append("pad=1920:1080:(ow-iw)/2:(oh-ih)/2,setsar=1,fps=30[")
                .append(mainVideoBase).append("];");
        command.append("[").append(mainIndex).append(":a]atrim=start=")
                .append(formatTime(mainTrim.start)).append(":end=")
                .append(formatTime(mainTrim.end)).append(",asetpts=PTS-STARTPTS,")
                .append("aresample=async=1:min_comp=0.01,aformat=sample_rates=48000:channel_layouts=stereo[")
                .append(mainAudio).append("];");

        String currentMainVideo = mainVideoBase;
        int mainOverlayIndex = 0;
        for (int i = 0; i < assets.size(); i++) {
            AssetConfigData asset = assets.get(i);
            if (!asset.enabled || (asset.placement != PLACEMENT_DURING_MAIN && asset.placement != PLACEMENT_CUSTOM)) {
                continue;
            }

            String nextVideo = "mv_ov" + mainOverlayIndex++;
            if (asset.type == TYPE_MEDIA) {
                if (assetIndices.get(i) == -1) {
                    continue;
                }
                boolean isImage = isImage(asset.path);
                String overlaySource = "mv_ovs" + mainOverlayIndex;
                command.append("[").append(assetIndices.get(i)).append(":v]setsar=1[").append(overlaySource).append("];");
                command.append("[").append(currentMainVideo).append("][").append(overlaySource)
                        .append("]overlay=x=").append(asset.x).append("-w/2:y=").append(asset.y).append("-h/2")
                        .append(enableClause(asset));
                if (!isImage) {
                    command.append(":shortest=1");
                }
                command.append("[").append(nextVideo).append("];");
            } else {
                command.append("[").append(currentMainVideo).append("]drawtext=text='")
                        .append(sanitizeDrawText(asset.text)).append("'")
                        .append(fontFileArg(asset.path)).append(":fontsize=")
                        .append(asset.fontSize)
                        .append(":fontcolor=white:x=").append(asset.x).append("-text_w/2:y=")
                        .append(asset.y).append("-text_h/2")
                        .append(enableClause(asset))
                        .append("[").append(nextVideo).append("];");
            }
            currentMainVideo = nextVideo;
        }
        pads.add(new PadPair(currentMainVideo, mainAudio));

        addSequentialAssets(command, pads, assetIndices, PLACEMENT_AFTER_MAIN);

        for (PadPair pair : pads) {
            command.append("[").append(pair.videoPad).append("][").append(pair.audioPad).append("]");
        }
        command.append("concat=n=").append(pads.size()).append(":v=1:a=1[conV][conA];");

        String finalVideo = "conV";
        int topIndex = 0;
        for (int i = 0; i < assets.size(); i++) {
            AssetConfigData asset = assets.get(i);
            if (!asset.enabled || asset.placement != PLACEMENT_ALWAYS_ON_TOP) {
                continue;
            }

            String nextVideo = "topv" + topIndex;
            if (asset.type == TYPE_MEDIA) {
                if (assetIndices.get(i) == -1) {
                    continue;
                }
                boolean isImage = isImage(asset.path);
                String overlaySource = "ovsrc" + topIndex;
                command.append("[").append(assetIndices.get(i)).append(":v]setsar=1[").append(overlaySource).append("];");
                command.append("[").append(finalVideo).append("][").append(overlaySource)
                        .append("]overlay=x=").append(asset.x).append("-w/2:y=").append(asset.y).append("-h/2")
                        .append(enableClause(asset));
                if (!isImage) {
                    command.append(":shortest=1");
                }
                command.append("[").append(nextVideo).append("];");
            } else {
                command.append("[").append(finalVideo).append("]drawtext=text='")
                        .append(sanitizeDrawText(asset.text)).append("'")
                        .append(fontFileArg(asset.path)).append(":fontsize=")
                        .append(asset.fontSize)
                        .append(":fontcolor=white:x=").append(asset.x).append("-text_w/2:y=")
                        .append(asset.y).append("-text_h/2")
                        .append(enableClause(asset))
                        .append("[").append(nextVideo).append("];");
            }
            finalVideo = nextVideo;
            topIndex++;
        }

        command.append("[conA]loudnorm=I=-16[afin]\" ");
        command.append("-map \"").append("[").append(finalVideo).append("]\" -map \"[afin]\" ");

        if (useGpu) {
            command.append("-c:v h264_nvenc -preset p1 -tune hq -rc vbr -b:v 8M -maxrate:v 12M ")
                    .append("-bufsize:v 12M -spatial-aq 1 ");
        } else {
            command.append("-c:v libx264 -preset veryfast -b:v 8M ");
        }

        command.append("-pix_fmt yuv420p \"").append(sanitizePath(outputPath)).append("\"");
        return command.toString();
    }

    private void addSequentialAssets(StringBuilder command,
                                     List<PadPair> pads,
                                     List<Integer> assetIndices,
                                     int placement) {
        for (int i = 0; i < assets.size(); i++) {
            AssetConfigData asset = assets.get(i);
            if (!asset.enabled || asset.placement != placement) {
                continue;
            }
            if (asset.type == TYPE_MEDIA && assetIndices.get(i) == -1) {
                continue;
            }

            String videoPad = "v_as" + i;
            String audioPad = "a_as" + i;

            if (asset.type == TYPE_MEDIA) {
                String scaledVideo = "sv" + i;
                String bgVideo = "bgv" + i;
                command.append("[").append(assetIndices.get(i)).append(":v]scale=1920:1080:force_original_aspect_ratio=decrease,")
                        .append("setsar=1[").append(scaledVideo).append("];");
                command.append("color=c=black:s=1920x1080:r=30[").append(bgVideo).append("];");
                command.append("[").append(bgVideo).append("][").append(scaledVideo).append("]overlay=x=")
                        .append(asset.x).append("-w/2:y=").append(asset.y).append("-h/2:shortest=1");

                if (asset.fadeIn > 0.01f) {
                    command.append(",fade=t=in:st=0:d=").append(asset.fadeIn);
                }
                if (asset.fadeOut > 0.01f) {
                    command.append(",fade=t=out:st=").append(3.0f - asset.fadeOut).append(":d=").append(asset.fadeOut);
                }
                command.append("[").append(videoPad).append("];");

                if (isImage(asset.path)) {
                    command.append("anullsrc=r=48000:cl=stereo:d=3[").append(audioPad).append("];");
                } else {
                    command.append("[").append(assetIndices.get(i)).append(":a]aresample=async=1,")
                            .append("aformat=sample_rates=48000:channel_layouts=stereo");
                    if (asset.fadeIn > 0.01f) {
                        command.append(",afade=t=in:st=0:d=").append(asset.fadeIn);
                    }
                    if (asset.fadeOut > 0.01f) {
                        command.append(",afade=t=out:st=").append(3.0f - asset.fadeOut).append(":d=").append(asset.fadeOut);
                    }
                    command.append("[").append(audioPad).append("];");
                }
            } else {
                String bgVideo = "tbg" + i;
                command.append("color=c=black:s=1920x1080:r=30:d=3[").append(bgVideo).append("];");
                command.append("[").append(bgVideo).append("]drawtext=text='").append(sanitizeDrawText(asset.text)).append("'")
                        .append(fontFileArg(asset.path))
                        .append(":fontsize=").append(asset.fontSize)
                        .append(":fontcolor=white:x=").append(asset.x).append("-text_w/2:y=")
                        .append(asset.y).append("-text_h/2");
                if (asset.fadeIn > 0.01f) {
                    command.append(",fade=t=in:st=0:d=").append(asset.fadeIn);
                }
                if (asset.fadeOut > 0.01f) {
                    command.append(",fade=t=out:st=").append(3.0f - asset.fadeOut).append(":d=").append(asset.fadeOut);
                }
                command.append("[").append(videoPad).append("];");
                command.append("anullsrc=r=48000:cl=stereo:d=3[").append(audioPad).append("];");
            }

            pads.add(new PadPair(videoPad, audioPad));
        }
    }

    private String formatTime(double seconds) {
        double value = Math.max(0.0, seconds);
        return String.format(Locale.US, "%.3f", value);
    }

    private boolean isImage(String path) {
        if (!notBlank(path)) {
            return false;
        }
        String lower = path.toLowerCase(Locale.ROOT);
        return lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg");
    }

    private String enableClause(AssetConfigData asset) {
        if (asset.startTime < 0.0f && asset.endTime < 0.0f) {
            return "";
        }
        float start = asset.startTime < 0.0f ? 0.0f : asset.startTime;
        if (asset.endTime < 0.0f) {
            return ":enable='gt(t," + start + ")'";
        }
        return ":enable='between(t," + start + "," + asset.endTime + ")'";
    }

    private String fontFileArg(String path) {
        if (!notBlank(path)) {
            return "";
        }
        return ":fontfile='" + sanitizeDrawText(path) + "'";
    }

    private String sanitizePath(String path) {
        if (path == null) {
            return "";
        }
        return path.replace('\\', '/');
    }

    private String sanitizeDrawText(String text) {
        if (text == null) {
            return "";
        }
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\\') {
                out.append("\\\\");
            } else if (c == ':') {
                out.append("\\:");
            } else if (c == '\'') {
                out.append("'\\''");
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    private boolean notBlank(String value) {
        return value != null && !value.trim().isEmpty();
    }

    private static class ClipTime {
        final double start;
        final double end;

        ClipTime(double start, double end) {
            this.start = start;
            this.end = end;
        }
    }

    private static class PadPair {
        final String videoPad;
        final String audioPad;

        PadPair(String videoPad, String audioPad) {
            this.videoPad = videoPad;
            this.audioPad = audioPad;
        }
    }
}
