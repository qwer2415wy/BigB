class PipelineEvent {
    final String status;
    final int progress;
    final String logLine;

    private PipelineEvent(String status, int progress, String logLine) {
        this.status = status;
        this.progress = progress;
        this.logLine = logLine;
    }

    static PipelineEvent status(String status, int progress) {
        return new PipelineEvent(status, progress, null);
    }

    static PipelineEvent log(String line) {
        return new PipelineEvent(null, -1, line);
    }
}
