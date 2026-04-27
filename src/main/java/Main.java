import java.awt.BorderLayout;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Image;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Taskbar;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTextArea;
import javax.swing.SwingWorker;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

public class Main {
    public static void main(String[] args) {
        Thread.setDefaultUncaughtExceptionHandler(CrashReporter::record);
        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (Exception ignored) {
                // Fall back to the default Swing look and feel.
            }

            AppFonts.configureDefaults();
            AppIconFactory.installAppIcon();

            DependencyBootstrapFrame frame = new DependencyBootstrapFrame();
            frame.setVisible(true);
        });
    }
}

class CrashReporter {
    private static final Path LOG_PATH = new File("last-crash.log").toPath();

    static void record(Thread thread, Throwable throwable) {
        try {
            StringWriter stack = new StringWriter();
            throwable.printStackTrace(new PrintWriter(stack));
            String report = "time=" + LocalDateTime.now()
                    + System.lineSeparator()
                    + "thread=" + (thread == null ? "unknown" : thread.getName())
                    + System.lineSeparator()
                    + stack
                    + System.lineSeparator();
            Files.write(
                    LOG_PATH,
                    report.getBytes(StandardCharsets.UTF_8),
                    StandardOpenOption.CREATE,
                    StandardOpenOption.TRUNCATE_EXISTING,
                    StandardOpenOption.WRITE);
        } catch (Exception ignored) {
            // Best effort crash logging.
        }

        SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(
                null,
                "程式發生未預期錯誤，詳細資訊已寫入 last-crash.log。",
                "程式錯誤",
                JOptionPane.ERROR_MESSAGE));
    }
}

class DependencyBootstrapFrame extends JFrame {
    private JLabel statusLabel;
    private JProgressBar progressBar;
    private JTextArea logArea;

    DependencyBootstrapFrame() {
        super("BigB 啟動中");

        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(560, 360));
        setIconImage(AppIconFactory.createAppIconImage(256));

        JPanel root = new GradientPanel();
        root.setLayout(new BorderLayout(16, 16));
        root.setBorder(BorderFactory.createEmptyBorder(20, 20, 20, 20));

        root.add(createHeader(), BorderLayout.NORTH);
        root.add(createCenterPanel(), BorderLayout.CENTER);
        root.add(createStatusPanel(), BorderLayout.SOUTH);

        setContentPane(root);
        pack();
        setLocationRelativeTo(null);

        appendLog("正在安裝程式依賴，請稍候...");
        updateStatus("正在安裝程式依賴", 0);
        installDependencies();
    }

    private JPanel createHeader() {
        JPanel panel = new JPanel(new BorderLayout(8, 6));
        panel.setOpaque(false);

        JLabel title = new JLabel("正在安裝程式依賴");
        title.setFont(AppFonts.display(Font.BOLD, 28));
        title.setForeground(new Color(248, 246, 235));

        JLabel subtitle = new JLabel("確認依賴完成後，才會進入主頁。");
        subtitle.setFont(AppFonts.ui(Font.PLAIN, 14));
        subtitle.setForeground(new Color(230, 226, 212));

        panel.add(title, BorderLayout.NORTH);
        panel.add(subtitle, BorderLayout.SOUTH);
        return panel;
    }

    private JPanel createCenterPanel() {
        JPanel card = new JPanel(new BorderLayout(12, 12));
        card.setOpaque(true);
        card.setBackground(new Color(246, 239, 217));
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(200, 184, 146)),
                BorderFactory.createEmptyBorder(18, 18, 18, 18)));

        logArea = new JTextArea();
        logArea.setEditable(false);
        logArea.setLineWrap(true);
        logArea.setWrapStyleWord(true);
        logArea.setFont(AppFonts.ui(Font.PLAIN, 13));
        logArea.setForeground(new Color(236, 236, 224));
        logArea.setBackground(new Color(22, 31, 33));
        logArea.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

        JScrollPane scrollPane = new JScrollPane(logArea);
        scrollPane.setBorder(BorderFactory.createLineBorder(new Color(69, 85, 80)));
        scrollPane.setPreferredSize(new Dimension(480, 160));

        card.add(scrollPane, BorderLayout.CENTER);
        return card;
    }

    private JPanel createStatusPanel() {
        JPanel panel = new JPanel(new BorderLayout(12, 0));
        panel.setOpaque(false);

        statusLabel = new JLabel("狀態：準備中");
        statusLabel.setFont(AppFonts.ui(Font.BOLD, 13));
        statusLabel.setForeground(new Color(236, 232, 214));

        progressBar = new JProgressBar();
        progressBar.setStringPainted(true);
        progressBar.setString("0%");
        progressBar.setValue(0);

        panel.add(statusLabel, BorderLayout.WEST);
        panel.add(progressBar, BorderLayout.CENTER);
        return panel;
    }

    private void installDependencies() {
        new SwingWorker<DependencyManager.DependencyStatus, Void>() {
            @Override
            protected DependencyManager.DependencyStatus doInBackground() {
                DependencyManager dependencyManager = new DependencyManager();
                dependencyManager.setProgressListener(new DependencyManager.ProgressListener() {
                    @Override
                    public void onMessage(String message) {
                        // Keep startup messaging generic for users.
                    }

                    @Override
                    public void onProgress(String label, int percent) {
                        SwingUtilities.invokeLater(() -> updateStatus("正在安裝程式依賴", percent));
                    }
                });
                return dependencyManager.ensureDependencies(true, "base", true);
            }

            @Override
            protected void done() {
                try {
                    DependencyManager.DependencyStatus status = get();
                    if (status.ffmpegReady && status.whisperReady()) {
                        updateStatus("程式依賴安裝完成", 100);
                        appendLog("程式依賴安裝完成，正在進入主頁...");

                        SwingUtilities.invokeLater(() -> {
                            VideoWorkflowFrame frame = new VideoWorkflowFrame(status);
                            frame.setVisible(true);
                            dispose();
                        });
                        return;
                    }

                    updateStatus("程式依賴尚未完成", 0);
                    appendLog("程式依賴尚未安裝完成，請檢查網路連線後重新啟動。");
                } catch (Exception exception) {
                    updateStatus("程式依賴安裝失敗", 0);
                    appendLog("程式依賴安裝失敗：" + normalizeExceptionMessage(exception));
                }
            }
        }.execute();
    }

    private void updateStatus(String text, int progress) {
        statusLabel.setText("狀態：" + text);
        progressBar.setValue(progress);
        progressBar.setString(progress + "%");
    }

    private void appendLog(String line) {
        if (!logArea.getText().isEmpty()) {
            logArea.append("\n");
        }
        logArea.append(line == null ? "" : line);
        logArea.setCaretPosition(logArea.getDocument().getLength());
    }

    private String normalizeExceptionMessage(Exception exception) {
        if (exception == null) {
            return "未知錯誤";
        }
        if (exception.getMessage() == null || exception.getMessage().trim().isEmpty()) {
            return exception.toString();
        }
        return exception.getMessage();
    }
}

class VideoWorkflowFrame extends JFrame {
    private static final Path RUN_LOG_PATH = new File("last-run.log").toPath();

    private final DependencyManager.DependencyStatus dependencyStatus;
    private final InputMaterialPanel inputMaterialPanel = new InputMaterialPanel();

    private JTextArea logArea;
    private JLabel statusValueLabel;
    private JProgressBar progressBar;
    private JButton startButton;

    VideoWorkflowFrame(DependencyManager.DependencyStatus dependencyStatus) {
        super("影片自動化流程工具 - Ver1.1");
        this.dependencyStatus = dependencyStatus;

        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(860, 620));
        setIconImage(AppIconFactory.createAppIconImage(256));

        JPanel root = new GradientPanel();
        root.setLayout(new BorderLayout(16, 16));
        root.setBorder(BorderFactory.createEmptyBorder(20, 20, 20, 20));

        root.add(createHeader(), BorderLayout.NORTH);
        root.add(createMainScrollPane(), BorderLayout.CENTER);
        root.add(createStatusPanel(), BorderLayout.SOUTH);

        setContentPane(root);
        announceDependencyStatus();
        syncStartButtonState();
        pack();
        fitWindowToScreen();
        setLocationRelativeTo(null);
    }

    private void fitWindowToScreen() {
        Rectangle screenBounds = GraphicsEnvironment
                .getLocalGraphicsEnvironment()
                .getMaximumWindowBounds();
        int width = Math.min(Math.max(getWidth(), 860), Math.max(860, screenBounds.width - 80));
        int height = Math.min(Math.max(getHeight(), 620), Math.max(620, screenBounds.height - 80));
        setSize(width, height);
    }

    private JPanel createHeader() {
        JPanel panel = new JPanel(new BorderLayout(8, 6));
        panel.setOpaque(false);

        JLabel title = new JLabel("影片自動化流程");
        title.setFont(AppFonts.display(Font.BOLD, 32));
        title.setForeground(new Color(248, 246, 235));

        JLabel subtitle = new JLabel("啟動時先掃描依賴，按下開始處理後自動補齊缺少的 FFmpeg / Whisper。");
        subtitle.setFont(AppFonts.ui(Font.PLAIN, 14));
        subtitle.setForeground(new Color(230, 226, 212));

        panel.add(title, BorderLayout.NORTH);
        panel.add(subtitle, BorderLayout.SOUTH);
        return panel;
    }

    private JScrollPane createMainScrollPane() {
        JScrollPane scrollPane = new JScrollPane(createCenterPanel());
        scrollPane.setBorder(BorderFactory.createEmptyBorder());
        scrollPane.setOpaque(false);
        scrollPane.getViewport().setOpaque(false);
        scrollPane.getVerticalScrollBar().setUnitIncrement(18);
        scrollPane.getHorizontalScrollBar().setUnitIncrement(18);
        return scrollPane;
    }

    private java.awt.Component createCenterPanel() {
        JPanel leftPanel = new JPanel();
        leftPanel.setOpaque(false);
        leftPanel.setLayout(new BoxLayout(leftPanel, BoxLayout.Y_AXIS));
        leftPanel.add(createCard("1. 輸入設定", inputMaterialPanel));
        leftPanel.add(createCard("2. 執行控制", createAutomationPanel()));

        JPanel rightPanel = new JPanel(new BorderLayout());
        rightPanel.setOpaque(false);
        rightPanel.add(createCard("3. 日誌", createLogPanel()), BorderLayout.CENTER);

        JSplitPane splitPane = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, leftPanel, rightPanel);
        splitPane.setOpaque(false);
        splitPane.setBorder(BorderFactory.createEmptyBorder());
        splitPane.setResizeWeight(0.58);
        splitPane.setContinuousLayout(true);
        splitPane.setDividerSize(10);
        splitPane.setEnabled(false);
        return splitPane;
    }

    private JPanel createAutomationPanel() {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setOpaque(false);

        JLabel hint = new JLabel("缺少 FFmpeg 或 Whisper 時，流程會在開始處理時自動下載。");
        hint.setFont(AppFonts.ui(Font.PLAIN, 13));
        hint.setForeground(new Color(70, 42, 27));

        startButton = new CoffeeButton("開始處理");
        startButton.setFont(AppFonts.ui(Font.BOLD, 14));
        startButton.setForeground(Color.WHITE);
        startButton.setBorder(BorderFactory.createEmptyBorder(10, 18, 10, 18));
        startButton.setFocusPainted(false);
        startButton.addActionListener(event -> startProcessing());

        inputMaterialPanel.setReadinessChangeListener(this::syncStartButtonState);

        panel.add(hint, BorderLayout.NORTH);
        panel.add(startButton, BorderLayout.WEST);
        return panel;
    }

    private JScrollPane createLogPanel() {
        logArea = new JTextArea();
        logArea.setEditable(false);
        logArea.setLineWrap(true);
        logArea.setWrapStyleWord(true);
        logArea.setFont(AppFonts.ui(Font.PLAIN, 13));
        logArea.setForeground(new Color(236, 236, 224));
        logArea.setBackground(new Color(22, 31, 33));
        logArea.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        logArea.setText("啟動時會先掃描 FFmpeg 與 Whisper，真正開始處理時會自動補齊缺少的依賴。");

        JScrollPane scrollPane = new JScrollPane(logArea);
        scrollPane.setBorder(BorderFactory.createLineBorder(new Color(69, 85, 80)));
        scrollPane.setPreferredSize(new Dimension(420, 180));
        return scrollPane;
    }

    private JPanel createStatusPanel() {
        JPanel panel = new JPanel(new BorderLayout(12, 0));
        panel.setOpaque(false);

        statusValueLabel = new JLabel("狀態：等待輸入設定");
        statusValueLabel.setFont(AppFonts.ui(Font.BOLD, 13));
        statusValueLabel.setForeground(new Color(236, 232, 214));

        progressBar = new JProgressBar();
        progressBar.setStringPainted(true);
        progressBar.setString("0%");
        progressBar.setValue(0);

        panel.add(statusValueLabel, BorderLayout.WEST);
        panel.add(progressBar, BorderLayout.CENTER);
        return panel;
    }

    private JPanel createCard(String title, java.awt.Component content) {
        JPanel card = new JPanel(new BorderLayout(12, 12));
        card.setOpaque(true);
        card.setBackground(new Color(246, 239, 217));
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(200, 184, 146)),
                BorderFactory.createEmptyBorder(18, 18, 18, 18)));
        card.setAlignmentX(LEFT_ALIGNMENT);
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE));

        JLabel label = new JLabel(title);
        label.setFont(AppFonts.display(Font.BOLD, 20));
        label.setForeground(new Color(43, 58, 54));

        card.add(label, BorderLayout.NORTH);
        card.add(content, BorderLayout.CENTER);
        return card;
    }

    private void syncStartButtonState() {
        if (startButton != null) {
            startButton.setEnabled(inputMaterialPanel.isReadyForProcessing());
        }
    }

    private void startProcessing() {
        try {
            ProcessingRequest request = buildProcessingRequest();
            if (request == null) {
                return;
            }

            startButton.setEnabled(false);
            clearRunLog();
            appendLog("");
            appendLog("[Preflight] 已建立處理請求");
            appendLog("主影片：" + request.mainVideo.getAbsolutePath());
            appendLog("預覽影片：" + filePath(request.previewVideo));
            appendLog("輸出：" + request.outputVideo.getAbsolutePath());
            appendLog("演員設定：" + request.actor);

            new VideoProcessingPipeline(request, new VideoProcessingPipeline.Listener() {
                @Override
                public void onStatus(String status, int progress) {
                    updateProcessingState(status, progress);
                }

                @Override
                public void onLog(String message) {
                    appendLog(message);
                }

                @Override
                public void onCompleted() {
                    updateProcessingState("狀態：處理完成", 100);
                    appendLog("處理完成，輸出影片已建立。");
                    syncStartButtonState();
                }

                @Override
                public void onFailed(Exception exception) {
                    updateProcessingState("狀態：處理失敗", 0);
                    appendLog("錯誤：" + normalizeExceptionMessage(exception));
                    syncStartButtonState();
                }
            }).execute();
        } catch (Throwable throwable) {
            updateProcessingState("狀態：啟動失敗", 0);
            appendLog("錯誤：無法啟動處理流程。");
            appendLog(throwable.toString());
            syncStartButtonState();
        }
    }

    private ProcessingRequest buildProcessingRequest() {
        if (!inputMaterialPanel.isReadyForProcessing()) {
            updateProcessingState("狀態：輸入設定未完成", 0);
            appendLog("提示：請先填齊主影片、輸出檔案與演員設定。");
            return null;
        }

        ActorConfigData selectedActor = inputMaterialPanel.getSelectedActorConfig();
        if (selectedActor == null) {
            updateProcessingState("狀態：尚未選擇演員設定", 0);
            appendLog("提示：請先選擇要套用的演員設定。");
            return null;
        }

        File mainVideo = inputMaterialPanel.getMainVideoFile();
        File outputVideo = inputMaterialPanel.getOutputFile();
        if (mainVideo == null || outputVideo == null) {
            updateProcessingState("狀態：檔案路徑未完成", 0);
            appendLog("提示：請確認主影片與輸出檔案路徑都已設定。");
            return null;
        }

        return new ProcessingRequest(
                inputMaterialPanel.getPreviewVideoFile(),
                mainVideo,
                outputVideo,
                selectedActor);
    }

    private void updateProcessingState(String text, int progress) {
        if (statusValueLabel != null) {
            statusValueLabel.setText(text);
        }
        if (progressBar != null) {
            progressBar.setValue(progress);
            progressBar.setString(progress + "%");
        }
    }

    private void clearRunLog() {
        try {
            Files.write(
                    RUN_LOG_PATH,
                    new byte[0],
                    StandardOpenOption.CREATE,
                    StandardOpenOption.TRUNCATE_EXISTING,
                    StandardOpenOption.WRITE);
        } catch (Exception ignored) {
            // Keep the UI responsive even if the log cannot be cleared.
        }
    }

    private void appendLog(String line) {
        try {
            String text = (line == null ? "" : line) + System.lineSeparator();
            Files.write(
                    RUN_LOG_PATH,
                    text.getBytes(StandardCharsets.UTF_8),
                    StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND,
                    StandardOpenOption.WRITE);
        } catch (Exception ignored) {
            // Keep the UI responsive even if the log cannot be written.
        }

        if (logArea == null) {
            return;
        }
        if (!logArea.getText().isEmpty()) {
            logArea.append("\n");
        }
        logArea.append(line == null ? "" : line);
        logArea.setCaretPosition(logArea.getDocument().getLength());
    }

    private String normalizeExceptionMessage(Exception exception) {
        if (exception == null) {
            return "未知錯誤";
        }
        if (exception.getMessage() == null || exception.getMessage().trim().isEmpty()) {
            return exception.toString();
        }
        return exception.getMessage();
    }

    private String filePath(File file) {
        return file == null ? "未提供" : file.getAbsolutePath();
    }

    private void announceDependencyStatus() {
        appendLog("[Startup] 啟動掃描依賴");
        if (dependencyStatus.ffmpegReady) {
            appendLog("FFmpeg：已就緒");
            appendLog("ffmpeg：" + dependencyStatus.ffmpegPath);
            appendLog("ffprobe：" + dependencyStatus.ffprobePath);
        } else {
            appendLog("FFmpeg：尚未就緒，開始處理時會自動下載。");
            appendMissingFfmpegDetails();
        }

        if (dependencyStatus.whisperReady()) {
            appendLog("Whisper：已就緒");
            appendLog("whisper：" + dependencyStatus.whisperPath);
            appendLog("model：" + dependencyStatus.whisperModelPath);
        } else if (dependencyStatus.whisperBinaryReady) {
            appendLog("Whisper：已找到執行檔，但缺少模型 ggml-base.bin；啟動後會在背景自動下載。");
        } else if (dependencyStatus.whisperModelReady) {
            appendLog("Whisper：已找到模型，但缺少執行檔");
        } else {
            appendLog("Whisper：未就緒，開始處理時會自動下載；若仍失敗則退回靜音偵測策略。");
        }

        if (dependencyStatus.ffmpegReady) {
            updateProcessingState("狀態：依賴掃描完成，可開始處理", 0);
        } else {
            updateProcessingState("狀態：依賴掃描完成，開始時將自動安裝缺少項目", 0);
        }
    }

    private void warmUpMissingDependencies() {
        if (dependencyStatus.ffmpegReady && dependencyStatus.whisperReady()) {
            return;
        }

        appendLog("[Startup] 偵測到缺少依賴，開始背景補齊 FFmpeg / Whisper...");
        new SwingWorker<DependencyManager.DependencyStatus, String>() {
            @Override
            protected DependencyManager.DependencyStatus doInBackground() {
                DependencyManager dependencyManager = new DependencyManager();
                dependencyManager.setProgressListener(new DependencyManager.ProgressListener() {
                    @Override
                    public void onMessage(String message) {
                        publish(message);
                    }

                    @Override
                    public void onProgress(String label, int percent) {
                        SwingUtilities.invokeLater(() ->
                                updateProcessingState("狀態：" + label + " " + percent + "%", Math.max(1, Math.min(45, percent / 2))));
                    }
                });
                return dependencyManager.ensureDependencies(true, "base", true);
            }

            @Override
            protected void process(java.util.List<String> chunks) {
                for (String chunk : chunks) {
                    appendLog(chunk);
                }
            }

            @Override
            protected void done() {
                try {
                    DependencyManager.DependencyStatus status = get();
                    if (status.ffmpegReady && status.whisperReady()) {
                        updateProcessingState("狀態：依賴掃描完成，可開始處理", 0);
                        appendLog("[Startup] FFmpeg / Whisper 背景補齊完成。重新開始處理時即可直接使用。");
                    } else {
                        updateProcessingState("狀態：依賴掃描完成，開始時將自動安裝缺少項目", 0);
                        if (!status.ffmpegReady) {
                            appendLog("[Startup] FFmpeg 背景補齊未完成，開始處理時會再嘗試一次。");
                        }
                        if (!status.whisperBinaryReady || !status.whisperModelReady) {
                            appendLog("[Startup] Whisper 背景補齊未完成，開始處理時會再嘗試一次。");
                        }
                    }
                } catch (Exception exception) {
                    updateProcessingState("狀態：依賴掃描完成，開始時將自動安裝缺少項目", 0);
                    appendLog("[Startup] 依賴背景補齊失敗：" + normalizeExceptionMessage(exception));
                }
            }
        }.execute();
    }

    private void appendMissingFfmpegDetails() {
        String toolsPath = new DependencyManager().getToolsDirectoryPath();
        boolean ffmpegFound = dependencyStatus.ffmpegCommandReady;
        boolean ffprobeFound = dependencyStatus.ffprobeCommandReady;

        if (ffmpegFound && ffprobeFound) {
            appendLog("提示：系統 PATH 已有 ffmpeg 與 ffprobe，但啟動掃描尚未成功接管。");
            appendLog("開始處理時程式會再嘗試接管；若仍失敗，建議重新啟動程式。");
            return;
        }

        if (ffmpegFound && !ffprobeFound) {
            appendLog("提示：已找到 ffmpeg，但找不到 ffprobe。");
            appendLog("開始處理時會嘗試自動下載完整 FFmpeg；也可以手動把 ffprobe.exe 放到 " + toolsPath + "。");
            return;
        }

        if (!ffmpegFound && ffprobeFound) {
            appendLog("提示：已找到 ffprobe，但找不到 ffmpeg。");
            appendLog("開始處理時會嘗試自動下載完整 FFmpeg；也可以手動把 ffmpeg.exe 放到 " + toolsPath + "。");
            return;
        }

        appendLog("提示：目前找不到 ffmpeg 與 ffprobe。");
        appendLog("開始處理時程式會自動下載，或你也可以把 ffmpeg.exe / ffprobe.exe 放到 " + toolsPath + "。");
    }
}

class GradientPanel extends JPanel {
    private final Color top = new Color(61, 87, 84);
    private final Color bottom = new Color(32, 48, 49);

    @Override
    protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        Graphics2D g2 = (Graphics2D) graphics.create();
        g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g2.setPaint(new GradientPaint(0, 0, top, 0, getHeight(), bottom));
        g2.fillRect(0, 0, getWidth(), getHeight());
        g2.dispose();
    }
}

class CoffeeButton extends JButton {
    CoffeeButton(String text) {
        super(text);
        setContentAreaFilled(false);
        setBorderPainted(false);
        setOpaque(false);
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        Graphics2D g2 = (Graphics2D) graphics.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setColor(getModel().isPressed() ? new Color(92, 57, 39) : new Color(70, 42, 27));
        g2.fillRoundRect(0, 0, getWidth(), getHeight(), 18, 18);
        g2.dispose();
        super.paintComponent(graphics);
    }
}

class AppFonts {
    private static final String UI_FONT = pickFont(
            "Microsoft JhengHei UI",
            "Microsoft JhengHei",
            "Noto Sans TC",
            "PingFang TC",
            "Dialog");
    private static final String DISPLAY_FONT = pickFont(
            "Microsoft JhengHei UI",
            "Microsoft JhengHei",
            "Noto Sans TC",
            UI_FONT);

    static void configureDefaults() {
        Font base = ui(Font.PLAIN, 13);
        for (Object key : UIManager.getDefaults().keySet()) {
            Object value = UIManager.get(key);
            if (value instanceof Font) {
                UIManager.put(key, base);
            }
        }

        UIManager.put("FileChooser.openDialogTitleText", "開啟");
        UIManager.put("FileChooser.saveDialogTitleText", "儲存");
        UIManager.put("FileChooser.openButtonText", "開啟");
        UIManager.put("FileChooser.saveButtonText", "儲存");
        UIManager.put("FileChooser.cancelButtonText", "取消");
        UIManager.put("FileChooser.lookInLabelText", "查詢位置");
        UIManager.put("FileChooser.fileNameLabelText", "檔案名稱");
        UIManager.put("FileChooser.filesOfTypeLabelText", "檔案類型");
        UIManager.put("FileChooser.upFolderToolTipText", "上一層資料夾");
        UIManager.put("FileChooser.homeFolderToolTipText", "桌面");
        UIManager.put("FileChooser.newFolderToolTipText", "新增資料夾");
    }

    static Font ui(int style, int size) {
        return new Font(UI_FONT, style, size);
    }

    static Font display(int style, int size) {
        return new Font(DISPLAY_FONT, style, size);
    }

    private static String pickFont(String... candidates) {
        Set<String> availableFonts = new HashSet<>(Arrays.asList(
                GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()));
        for (String candidate : candidates) {
            if (availableFonts.contains(candidate)) {
                return candidate;
            }
        }
        return "Dialog";
    }
}

class AppIconFactory {
    static void installAppIcon() {
        if (!Taskbar.isTaskbarSupported()) {
            return;
        }
        try {
            Taskbar.getTaskbar().setIconImage(createAppIconImage(512));
        } catch (UnsupportedOperationException | SecurityException ignored) {
            // Some platforms or launch modes do not allow setting a taskbar icon.
        }
    }

    static Image createAppIconImage(int size) {
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = image.createGraphics();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setPaint(new GradientPaint(0, 0, new Color(73, 49, 37), size, size, new Color(130, 91, 58)));
        g2.fillRoundRect(0, 0, size, size, size / 4, size / 4);

        g2.setColor(new Color(248, 239, 220));
        g2.setStroke(new BasicStroke(Math.max(4, size / 24f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        int inset = size / 5;
        g2.drawLine(inset, inset, size - inset, inset);
        g2.drawLine(inset, size / 2, size - inset, size / 2);
        g2.drawLine(inset, size - inset, size - inset, size - inset);
        g2.dispose();
        return image;
    }
}
