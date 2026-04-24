import java.io.File;

class ProcessingRequest {
    final File previewVideo;
    final File mainVideo;
    final File outputVideo;
    final ActorConfigData actor;

    ProcessingRequest(File previewVideo, File mainVideo, File outputVideo, ActorConfigData actor) {
        this.previewVideo = previewVideo;
        this.mainVideo = mainVideo;
        this.outputVideo = outputVideo;
        this.actor = actor;
    }
}
