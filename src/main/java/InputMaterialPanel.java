import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.prefs.Preferences;
import javax.swing.BorderFactory;
import javax.swing.DefaultComboBoxModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.filechooser.FileNameExtensionFilter;

class InputMaterialPanel extends JPanel {
    private static final String PREVIEW_PLACEHOLDER = "尚未選擇預告片（可選）";
    private static final String MAIN_PLACEHOLDER = "尚未選擇正片影片";
    private static final String ACTOR_PLACEHOLDER = "尚未開啟演員設定檔";
    private static final String OUTPUT_PLACEHOLDER = "尚未指定輸出檔案";

    private final JTextField previewVideoPathField = new JTextField(PREVIEW_PLACEHOLDER);
    private final JTextField mainVideoPathField = new JTextField(MAIN_PLACEHOLDER);
    private final JTextField actorConfigField = new JTextField(ACTOR_PLACEHOLDER);
    private final JTextField outputPathField = new JTextField(OUTPUT_PLACEHOLDER);

    private final JLabel previewCheckLabel = new JLabel("預告片格式：未選擇（可略過）");
    private final JLabel mainVideoCheckLabel = new JLabel("正片格式：尚未檢查");
    private final JLabel actorFileLabel = new JLabel("目前檔案：未開啟");
    private final JLabel actorSummaryLabel = new JLabel("演員摘要：尚未載入");
    private final JLabel actorSelectLabel = new JLabel("使用演員");
    private final JLabel statusLabel = new JLabel("請先選擇正片、輸出檔案與演員設定。");

    private final DefaultComboBoxModel<String> actorComboModel = new DefaultComboBoxModel<>();
    private final JComboBox<String> actorComboBox = new JComboBox<>(actorComboModel);

    private File actorConfigFile;
    private File outputFile;
    private Runnable readinessChangeListener;
    private List<ActorConfigData> actorConfigs = new ArrayList<>();

    private boolean previewVideoOk = true;
    private boolean mainVideoOk;
    private boolean actorConfigOk;
    private boolean outputPathOk;
    private boolean actorConfigDirty;

    InputMaterialPanel() {
        super(new GridBagLayout());
        setOpaque(false);
        buildLayout();
        loadLastActorConfigIfPresent();
        updateStatus();
    }

    private void buildLayout() {
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(7, 4, 7, 4);
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.anchor = GridBagConstraints.WEST;

        addLabel("預告片", gbc, 0);
        addPathField(previewVideoPathField, gbc, 0);
        addButton("選擇", gbc, 0, this::choosePreviewVideoFile);
        addButton("清除", gbc, 0, this::clearPreviewVideoFile, 3);
        addInfoLabel(previewCheckLabel, gbc, 1);

        addLabel("正片影片", gbc, 2);
        addPathField(mainVideoPathField, gbc, 2);
        addButton("選擇", gbc, 2, this::chooseMainVideoFile);
        addButton("清除", gbc, 2, this::clearMainVideoFile, 3);
        addInfoLabel(mainVideoCheckLabel, gbc, 3);

        addLabel("演員設定檔", gbc, 4);
        addPathField(actorConfigField, gbc, 4);
        addButton("管理設定", gbc, 4, this::openActorEditor);
        addActorConfigSummary(gbc, 5);
        addActorSelector(gbc, 7);

        addLabel("輸出檔案", gbc, 8);
        addPathField(outputPathField, gbc, 8);
        addButton("選擇路徑", gbc, 8, this::chooseOutputFile);
        addButton("清除", gbc, 8, this::clearOutputFile, 3);

        addStatus(gbc, 10);
    }

    private void addLabel(String text, GridBagConstraints gbc, int row) {
        JLabel label = new JLabel(text);
        label.setFont(AppFonts.ui(java.awt.Font.BOLD, 13));
        label.setForeground(new Color(50, 63, 60));
        gbc.gridx = 0;
        gbc.gridy = row;
        gbc.gridwidth = 1;
        gbc.weightx = 0;
        add(label, gbc);
    }

    private void addPathField(JTextField field, GridBagConstraints gbc, int row) {
        field.setEditable(false);
        field.setFont(AppFonts.ui(java.awt.Font.PLAIN, 13));
        gbc.gridx = 1;
        gbc.gridy = row;
        gbc.gridwidth = 1;
        gbc.weightx = 1;
        add(field, gbc);
    }

    private void addButton(String text, GridBagConstraints gbc, int row, Runnable action) {
        addButton(text, gbc, row, action, 2);
    }

    private void addButton(String text, GridBagConstraints gbc, int row, Runnable action, int column) {
        JButton button = new CoffeeButton(text);
        button.setFont(AppFonts.ui(java.awt.Font.BOLD, 13));
        button.setForeground(Color.WHITE);
        button.setBorder(BorderFactory.createEmptyBorder(8, 16, 8, 16));
        button.setFocusPainted(false);
        button.addActionListener(event -> action.run());

        gbc.gridx = column;
        gbc.gridy = row;
        gbc.gridwidth = 1;
        gbc.weightx = 0;
        add(button, gbc);
    }

    private void addInfoLabel(JLabel label, GridBagConstraints gbc, int row) {
        label.setFont(AppFonts.ui(java.awt.Font.BOLD, 13));
        label.setForeground(new Color(70, 42, 27));
        gbc.gridx = 1;
        gbc.gridy = row;
        gbc.gridwidth = 2;
        gbc.weightx = 1;
        add(label, gbc);
    }

    private void addActorSelector(GridBagConstraints gbc, int row) {
        actorSelectLabel.setFont(AppFonts.ui(java.awt.Font.BOLD, 13));
        actorSelectLabel.setForeground(new Color(50, 63, 60));
        gbc.gridx = 0;
        gbc.gridy = row;
        gbc.gridwidth = 1;
        gbc.weightx = 0;
        add(actorSelectLabel, gbc);

        actorComboBox.setFont(AppFonts.ui(java.awt.Font.PLAIN, 13));
        actorComboBox.setEnabled(false);
        actorComboModel.addElement("尚未載入演員資料");
        gbc.gridx = 1;
        gbc.gridy = row;
        gbc.gridwidth = 3;
        gbc.weightx = 1;
        add(actorComboBox, gbc);
    }

    private void addActorConfigSummary(GridBagConstraints gbc, int row) {
        actorFileLabel.setFont(AppFonts.ui(java.awt.Font.BOLD, 13));
        actorFileLabel.setForeground(new Color(70, 42, 27));
        gbc.gridx = 1;
        gbc.gridy = row;
        gbc.gridwidth = 3;
        gbc.weightx = 1;
        add(actorFileLabel, gbc);

        actorSummaryLabel.setFont(AppFonts.ui(java.awt.Font.PLAIN, 13));
        actorSummaryLabel.setForeground(new Color(70, 42, 27));
        gbc.gridx = 1;
        gbc.gridy = row + 1;
        gbc.gridwidth = 3;
        gbc.weightx = 1;
        add(actorSummaryLabel, gbc);
    }

    private void addStatus(GridBagConstraints gbc, int row) {
        statusLabel.setFont(AppFonts.ui(java.awt.Font.BOLD, 13));
        statusLabel.setForeground(new Color(70, 42, 27));
        statusLabel.setBorder(BorderFactory.createEmptyBorder(10, 0, 0, 0));
        gbc.gridx = 0;
        gbc.gridy = row;
        gbc.gridwidth = 4;
        gbc.weightx = 1;
        add(statusLabel, gbc);
    }

    private void choosePreviewVideoFile() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("選擇預告片（可略過）");
        chooser.setFileFilter(new FileNameExtensionFilter("影片檔案 (*.mp4, *.mov, *.mkv)", "mp4", "mov", "mkv"));
        FileDialogMemory.prepare(chooser, getPreviewVideoFile());

        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            File selectedFile = chooser.getSelectedFile();
            FileDialogMemory.remember(selectedFile);
            previewVideoPathField.setText(selectedFile.getAbsolutePath());
            validatePreviewVideoFile(selectedFile);
            updateStatus();
        }
    }

    private void chooseMainVideoFile() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("選擇正片影片");
        chooser.setFileFilter(new FileNameExtensionFilter("影片檔案 (*.mp4, *.mov, *.mkv)", "mp4", "mov", "mkv"));
        FileDialogMemory.prepare(chooser, getMainVideoFile());

        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            File selectedFile = chooser.getSelectedFile();
            FileDialogMemory.remember(selectedFile);
            mainVideoPathField.setText(selectedFile.getAbsolutePath());
            validateMainVideoFile(selectedFile);
            updateStatus();
        }
    }

    private void clearPreviewVideoFile() {
        previewVideoPathField.setText(PREVIEW_PLACEHOLDER);
        previewVideoOk = true;
        previewCheckLabel.setText("預告片格式：未選擇（可略過）");
        previewCheckLabel.setForeground(new Color(70, 42, 27));
        updateStatus();
    }

    private void clearMainVideoFile() {
        mainVideoPathField.setText(MAIN_PLACEHOLDER);
        mainVideoOk = false;
        mainVideoCheckLabel.setText("正片格式：尚未檢查");
        mainVideoCheckLabel.setForeground(new Color(70, 42, 27));
        updateStatus();
    }

    private void chooseOutputFile() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("選擇輸出檔案");
        chooser.setFileFilter(new FileNameExtensionFilter("MP4 影片 (*.mp4)", "mp4"));
        FileDialogMemory.prepare(chooser, outputFile);
        if (outputFile != null) {
            File parent = outputFile.getParentFile();
            if (parent != null && parent.isDirectory()) {
                chooser.setCurrentDirectory(parent);
            }
            chooser.setSelectedFile(outputFile);
        } else {
            chooser.setSelectedFile(new File("output_final.mp4"));
        }

        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }

        File selectedFile = chooser.getSelectedFile();
        if (!selectedFile.getName().toLowerCase().endsWith(".mp4")) {
            selectedFile = new File(selectedFile.getParentFile(), selectedFile.getName() + ".mp4");
        }

        if (selectedFile.isFile()) {
            int choice = JOptionPane.showConfirmDialog(
                    this,
                    "檔案已存在，是否覆蓋？\n" + selectedFile.getAbsolutePath(),
                    "覆蓋確認",
                    JOptionPane.YES_NO_OPTION,
                    JOptionPane.WARNING_MESSAGE);
            if (choice != JOptionPane.YES_OPTION) {
                return;
            }
        }

        outputFile = selectedFile;
        FileDialogMemory.remember(outputFile);
        outputPathField.setText(outputFile.getAbsolutePath());
        outputPathOk = true;
        updateStatus();
    }

    private void clearOutputFile() {
        outputFile = null;
        outputPathField.setText(OUTPUT_PLACEHOLDER);
        outputPathOk = false;
        updateStatus();
    }

    private void openActorEditor() {
        Window owner = SwingUtilities.getWindowAncestor(this);
        String fileName = actorConfigFile == null ? "未命名設定檔" : actorConfigFile.getName();
        JDialog dialog = new JDialog(owner, "管理演員設定 - " + fileName, java.awt.Dialog.ModalityType.APPLICATION_MODAL);
        ActorEditorPanel editorPanel = new ActorEditorPanel();
        editorPanel.loadSession(actorConfigFile, getEditorSeedActors(), actorConfigDirty);

        dialog.setLayout(new BorderLayout());
        dialog.add(editorPanel, BorderLayout.CENTER);
        dialog.setDefaultCloseOperation(JDialog.DO_NOTHING_ON_CLOSE);
        dialog.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent event) {
                if (editorPanel.confirmCloseEditor()) {
                    dialog.dispose();
                }
            }
        });
        dialog.pack();

        java.awt.Rectangle screenBounds = java.awt.GraphicsEnvironment
                .getLocalGraphicsEnvironment()
                .getMaximumWindowBounds();
        int dialogWidth = Math.min(Math.max(dialog.getWidth(), 860), Math.max(screenBounds.width - 60, 640));
        int dialogHeight = Math.min(Math.max(dialog.getHeight(), 620), Math.max(screenBounds.height - 80, 520));
        dialog.setSize(dialogWidth, dialogHeight);
        dialog.setLocationRelativeTo(this);
        dialog.setVisible(true);

        actorConfigFile = editorPanel.getCurrentFile();
        actorConfigDirty = editorPanel.isDirty();
        actorConfigs = copyActors(editorPanel.getActorConfigs());
        ActorConfigMemory.remember(actorConfigFile);
        refreshActorConfigView();
        updateStatus();
    }

    private void validatePreviewVideoFile(File file) {
        VideoCheckResult result = checkVideoFile(file);
        previewVideoOk = result.ok();
        previewCheckLabel.setText("預告片格式：" + result.message());
        previewCheckLabel.setForeground(result.ok() ? new Color(43, 92, 59) : new Color(150, 45, 35));
    }

    private void loadLastActorConfigIfPresent() {
        File remembered = ActorConfigMemory.load();
        if (remembered == null || !remembered.isFile()) {
            return;
        }
        try {
            actorConfigFile = remembered;
            actorConfigDirty = false;
            actorConfigs = copyActors(ActorConfigStore.load(remembered));
            refreshActorConfigView();
        } catch (IOException exception) {
            actorConfigFile = null;
            actorConfigDirty = false;
            actorConfigs = new ArrayList<>();
            refreshActorConfigView("無法載入上次的演員設定檔", false);
        }
    }

    private void validateMainVideoFile(File file) {
        VideoCheckResult result = checkVideoFile(file);
        mainVideoOk = result.ok();
        mainVideoCheckLabel.setText("正片格式：" + result.message());
        mainVideoCheckLabel.setForeground(result.ok() ? new Color(43, 92, 59) : new Color(150, 45, 35));
    }

    private VideoCheckResult checkVideoFile(File file) {
        if (file == null || !file.isFile()) {
            return new VideoCheckResult(false, "找不到影片檔案。");
        }

        String lowerName = file.getName().toLowerCase();
        boolean extensionOk = lowerName.endsWith(".mp4")
                || lowerName.endsWith(".mov")
                || lowerName.endsWith(".mkv");
        if (!extensionOk) {
            return new VideoCheckResult(false, "副檔名不支援，請選擇 MP4、MOV 或 MKV。");
        }

        try {
            byte[] header = readHeader(file, 16);
            if (header.length < 12) {
                return new VideoCheckResult(false, "檔案太小，無法辨識為有效影片。");
            }

            if (isMp4OrMov(header)) {
                return new VideoCheckResult(true, "檢查通過，辨識為 MP4/MOV 容器。");
            }

            if (isMkv(header)) {
                return new VideoCheckResult(true, "檢查通過，辨識為 MKV 容器。");
            }

            return new VideoCheckResult(false, "檔頭無法辨識，請確認為有效影片。");
        } catch (IOException exception) {
            return new VideoCheckResult(false, "讀取檔案失敗：" + exception.getMessage());
        }
    }

    private byte[] readHeader(File file, int maxBytes) throws IOException {
        byte[] buffer = new byte[maxBytes];
        try (InputStream inputStream = Files.newInputStream(file.toPath())) {
            int length = inputStream.read(buffer);
            if (length <= 0) {
                return new byte[0];
            }

            byte[] header = new byte[length];
            System.arraycopy(buffer, 0, header, 0, length);
            return header;
        }
    }

    private boolean isMp4OrMov(byte[] header) {
        return header.length > 8
                && header[4] == 'f'
                && header[5] == 't'
                && header[6] == 'y'
                && header[7] == 'p';
    }

    private boolean isMkv(byte[] header) {
        return header.length > 4
                && (header[0] & 0xFF) == 0x1A
                && (header[1] & 0xFF) == 0x45
                && (header[2] & 0xFF) == 0xDF
                && (header[3] & 0xFF) == 0xA3;
    }

    private List<ActorConfigData> getEditorSeedActors() {
        if (!actorConfigs.isEmpty()) {
            return copyActors(actorConfigs);
        }
        List<ActorConfigData> actors = new ArrayList<>();
        actors.add(ActorConfigData.createDefault("Default Actor"));
        return actors;
    }

    private List<ActorConfigData> copyActors(List<ActorConfigData> source) {
        List<ActorConfigData> copy = new ArrayList<>();
        for (ActorConfigData actor : source) {
            copy.add(actor.copy());
        }
        return copy;
    }

    private void refreshActorConfigView() {
        refreshActorConfigView(null, !actorConfigs.isEmpty());
    }

    private void refreshActorConfigView(String message, boolean valid) {
        actorComboModel.removeAllElements();
        actorConfigOk = valid;
        actorConfigField.setText(actorConfigFile == null ? ACTOR_PLACEHOLDER : actorConfigFile.getAbsolutePath());

        if (actorConfigFile == null) {
            actorFileLabel.setText("目前檔案：未開啟");
        } else {
            String dirtySuffix = actorConfigDirty ? "（已修改未儲存）" : "";
            actorFileLabel.setText("目前檔案：" + actorConfigFile.getName() + dirtySuffix);
        }

        if (!valid) {
            actorSelectLabel.setText("使用演員");
            actorSummaryLabel.setText("演員摘要：" + (message == null ? "尚未載入" : message));
            actorComboModel.addElement(message == null ? "尚未載入演員資料" : message);
            actorComboBox.setEnabled(false);
            return;
        }

        for (ActorConfigData actor : actorConfigs) {
            actorComboModel.addElement(actor.toString());
        }
        actorComboBox.setEnabled(true);
        actorComboBox.setSelectedIndex(0);
        actorSelectLabel.setText("使用演員（" + actorConfigs.size() + " 位）");
        actorSummaryLabel.setText("演員摘要：已載入 " + actorConfigs.size() + " 位演員"
                + (actorConfigDirty ? "，尚未儲存" : ""));
    }

    private void updateStatus() {
        if (mainVideoOk && actorConfigOk && outputPathOk && previewVideoOk) {
            statusLabel.setText("輸入素材已就緒，可以進入自動化設定。");
            statusLabel.setForeground(new Color(43, 92, 59));
        } else if (!mainVideoOk) {
            statusLabel.setText("請先選擇有效的正片影片。預告片可略過，但正片必填。");
            statusLabel.setForeground(new Color(133, 91, 35));
        } else if (!actorConfigOk) {
            statusLabel.setText("正片檢查通過，請再開啟演員設定檔。");
            statusLabel.setForeground(new Color(133, 91, 35));
        } else if (!outputPathOk) {
            statusLabel.setText("請再指定輸出檔案路徑（MP4）。");
            statusLabel.setForeground(new Color(133, 91, 35));
        } else if (!previewVideoOk) {
            statusLabel.setText("預告片格式不正確。若不需要，可保持未選擇。");
            statusLabel.setForeground(new Color(133, 91, 35));
        } else {
            statusLabel.setText("請選擇正片、輸出檔案與有效的演員設定檔。");
            statusLabel.setForeground(new Color(70, 42, 27));
        }
        notifyReadinessChanged();
    }

    boolean isReadyForProcessing() {
        return mainVideoOk && actorConfigOk && outputPathOk && previewVideoOk;
    }

    ActorConfigData getSelectedActorConfig() {
        if (!actorConfigOk || actorConfigs.isEmpty()) {
            return null;
        }
        int selectedIndex = actorComboBox.getSelectedIndex();
        if (selectedIndex < 0 || selectedIndex >= actorConfigs.size()) {
            selectedIndex = 0;
        }
        return actorConfigs.get(selectedIndex).copy();
    }

    File getPreviewVideoFile() {
        String path = previewVideoPathField.getText();
        if (path == null || path.trim().isEmpty() || PREVIEW_PLACEHOLDER.equals(path)) {
            return null;
        }
        File file = new File(path.trim());
        return file.isFile() ? file : null;
    }

    File getMainVideoFile() {
        String path = mainVideoPathField.getText();
        if (path == null || path.trim().isEmpty() || MAIN_PLACEHOLDER.equals(path)) {
            return null;
        }
        File file = new File(path.trim());
        return file.isFile() ? file : null;
    }

    File getOutputFile() {
        return outputFile;
    }

    void setReadinessChangeListener(Runnable listener) {
        readinessChangeListener = listener;
        notifyReadinessChanged();
    }

    private void notifyReadinessChanged() {
        if (readinessChangeListener != null) {
            readinessChangeListener.run();
        }
    }

    private static class VideoCheckResult {
        private final boolean ok;
        private final String message;

        VideoCheckResult(boolean ok, String message) {
            this.ok = ok;
            this.message = message;
        }

        boolean ok() {
            return ok;
        }

        String message() {
            return message;
        }
    }
}

class FileDialogMemory {
    private static final Preferences PREFS = Preferences.userNodeForPackage(FileDialogMemory.class);
    private static final String KEY_LAST_DIRECTORY = "fileDialog.lastDirectory";
    private static File lastDirectory;

    static void prepare(JFileChooser chooser, File preferredFile) {
        File directory = resolveDirectory(preferredFile);
        if (directory == null) {
            if (lastDirectory == null) {
                loadFromPreferences();
            }
            directory = lastDirectory;
        }
        if (directory != null && directory.isDirectory()) {
            chooser.setCurrentDirectory(directory);
        }
    }

    static void remember(File selectedFile) {
        File directory = resolveDirectory(selectedFile);
        if (directory != null && directory.isDirectory()) {
            lastDirectory = directory;
            saveToPreferences(directory);
        }
    }

    private static void loadFromPreferences() {
        try {
            String path = PREFS.get(KEY_LAST_DIRECTORY, null);
            if (path == null || path.trim().isEmpty()) {
                return;
            }
            File directory = new File(path);
            if (directory.isDirectory()) {
                lastDirectory = directory;
            }
        } catch (SecurityException ignored) {
            // 無法存取偏好設定時，忽略即可。
        }
    }

    private static void saveToPreferences(File directory) {
        try {
            PREFS.put(KEY_LAST_DIRECTORY, directory.getAbsolutePath());
        } catch (SecurityException ignored) {
            // 無法寫入偏好設定時，忽略即可。
        }
    }

    private static File resolveDirectory(File file) {
        if (file == null) {
            return null;
        }
        if (file.isDirectory()) {
            return file;
        }
        File parent = file.getParentFile();
        return parent != null && parent.isDirectory() ? parent : null;
    }
}

class ActorConfigMemory {
    private static final Preferences PREFS = Preferences.userNodeForPackage(ActorConfigMemory.class);
    private static final String KEY_LAST_ACTOR_CONFIG = "actorConfig.lastFile";

    static File load() {
        try {
            String path = PREFS.get(KEY_LAST_ACTOR_CONFIG, null);
            if (path == null || path.trim().isEmpty()) {
                return null;
            }
            File file = new File(path);
            return file.isFile() ? file : null;
        } catch (SecurityException ignored) {
            return null;
        }
    }

    static void remember(File file) {
        try {
            if (file == null || !file.isFile()) {
                PREFS.remove(KEY_LAST_ACTOR_CONFIG);
                return;
            }
            PREFS.put(KEY_LAST_ACTOR_CONFIG, file.getAbsolutePath());
        } catch (SecurityException ignored) {
            // Best effort only.
        }
    }
}
