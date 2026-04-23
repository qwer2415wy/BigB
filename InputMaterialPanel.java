import java.awt.Color;
import java.awt.BorderLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.DefaultComboBoxModel;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import java.awt.Window;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import javax.swing.filechooser.FileNameExtensionFilter;

class InputMaterialPanel extends JPanel {
    private final JTextField previewVideoPathField = new JTextField("尚未選擇預告片（可選）");
    private final JTextField mainVideoPathField = new JTextField("尚未選擇正片影片");
    private final JTextField actorConfigField = new JTextField("尚未開啟演員設定檔");
    private final JTextField outputPathField = new JTextField("尚未選擇輸出檔案");
    private final JLabel previewCheckLabel = new JLabel("預告片格式：未選擇（可略過）");
    private final JLabel mainVideoCheckLabel = new JLabel("正片格式：尚未檢查");
    private final JLabel actorFileLabel = new JLabel("目前檔案：未開啟");
    private final JLabel actorSummaryLabel = new JLabel("演員摘要：尚未載入");
    private final JLabel actorSelectLabel = new JLabel("使用演員");
    private final JLabel statusLabel = new JLabel("請先選擇正片、輸出檔案與演員設定檔。");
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
        updateStatus();
    }

    private void buildLayout() {
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(7, 4, 7, 4);
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.anchor = GridBagConstraints.WEST;

        addLabel("預告片", gbc, 0);
        addPathField(previewVideoPathField, gbc, 0);
        addButton("瀏覽", gbc, 0, this::choosePreviewVideoFile);
        addButton("清空", gbc, 0, this::clearPreviewVideoFile, 3);

        addInfoLabel(previewCheckLabel, gbc, 1);

        addLabel("正片影片", gbc, 2);
        addPathField(mainVideoPathField, gbc, 2);
        addButton("瀏覽", gbc, 2, this::chooseMainVideoFile);
        addButton("清空", gbc, 2, this::clearMainVideoFile, 3);

        addInfoLabel(mainVideoCheckLabel, gbc, 3);

        addLabel("演員設定檔", gbc, 4);
        addPathField(actorConfigField, gbc, 4);
        addButton("管理設定", gbc, 4, this::openActorEditor);

        addActorConfigSummary(gbc, 5);
        addActorSelector(gbc, 7);

        addLabel("輸出檔案", gbc, 8);
        addPathField(outputPathField, gbc, 8);
        addButton("選擇位置", gbc, 8, this::chooseOutputFile);
        addButton("清空", gbc, 8, this::clearOutputFile, 3);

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
        gbc.weighty = 0;
        add(actorSelectLabel, gbc);

        actorComboBox.setFont(AppFonts.ui(java.awt.Font.PLAIN, 13));
        actorComboBox.setEnabled(false);
        actorComboModel.addElement("尚未載入演員資料");
        gbc.gridx = 1;
        gbc.gridy = row;
        gbc.gridwidth = 3;
        gbc.weightx = 1;
        gbc.weighty = 0;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        add(actorComboBox, gbc);
        gbc.fill = GridBagConstraints.HORIZONTAL;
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
        gbc.gridwidth = 3;
        gbc.weightx = 1;
        gbc.weighty = 0;
        add(statusLabel, gbc);
    }

    private void choosePreviewVideoFile() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("選擇預告片（可略過）");
        chooser.setFileFilter(new FileNameExtensionFilter("影片檔案 (*.mp4, *.mov, *.mkv)", "mp4", "mov", "mkv"));

        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            File selectedFile = chooser.getSelectedFile();
            previewVideoPathField.setText(selectedFile.getAbsolutePath());
            validatePreviewVideoFile(selectedFile);
            updateStatus();
        }
    }

    private void chooseMainVideoFile() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("選擇正片影片");
        chooser.setFileFilter(new FileNameExtensionFilter("影片檔案 (*.mp4, *.mov, *.mkv)", "mp4", "mov", "mkv"));

        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            File selectedFile = chooser.getSelectedFile();
            mainVideoPathField.setText(selectedFile.getAbsolutePath());
            validateMainVideoFile(selectedFile);
            updateStatus();
        }
    }

    private void clearPreviewVideoFile() {
        previewVideoPathField.setText("尚未選擇預告片（可選）");
        previewVideoOk = true;
        previewCheckLabel.setText("預告片格式：未選擇（可略過）");
        previewCheckLabel.setForeground(new Color(70, 42, 27));
        updateStatus();
    }

    private void clearMainVideoFile() {
        mainVideoPathField.setText("尚未選擇正片影片");
        mainVideoOk = false;
        mainVideoCheckLabel.setText("正片格式：尚未檢查");
        mainVideoCheckLabel.setForeground(new Color(70, 42, 27));
        updateStatus();
    }

    private void chooseActorConfig() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("開啟演員設定檔");
        chooser.setFileFilter(new FileNameExtensionFilter("JSON 設定檔 (*.json)", "json"));

        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            File selectedFile = chooser.getSelectedFile();
            actorConfigFile = selectedFile;
            actorConfigField.setText(selectedFile.getAbsolutePath());
            loadActors(selectedFile);
            updateStatus();
        }
    }

    private void chooseOutputFile() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("選擇輸出檔案");
        chooser.setFileFilter(new FileNameExtensionFilter("MP4 影片 (*.mp4)", "mp4"));
        if (outputFile != null) {
            File parent = outputFile.getParentFile();
            if (parent != null && parent.isDirectory()) {
                chooser.setCurrentDirectory(parent);
            }
            chooser.setSelectedFile(outputFile);
        } else {
            chooser.setSelectedFile(new File("output_final.mp4"));
        }

        if (chooser.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
            File selectedFile = chooser.getSelectedFile();
            if (!selectedFile.getName().toLowerCase().endsWith(".mp4")) {
                selectedFile = new File(selectedFile.getParentFile(), selectedFile.getName() + ".mp4");
            }

            if (selectedFile.isFile()) {
                int choice = JOptionPane.showConfirmDialog(
                        this,
                        "檔案已存在，是否覆寫？\n" + selectedFile.getAbsolutePath(),
                        "覆寫確認",
                        JOptionPane.YES_NO_OPTION,
                        JOptionPane.WARNING_MESSAGE);
                if (choice != JOptionPane.YES_OPTION) {
                    return;
                }
            }

            outputFile = selectedFile;
            outputPathField.setText(outputFile.getAbsolutePath());
            outputPathOk = true;
            updateStatus();
        }
    }

    private void clearOutputFile() {
        outputFile = null;
        outputPathField.setText("尚未選擇輸出檔案");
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
        dialog.setLocationRelativeTo(this);
        dialog.setVisible(true);

        actorConfigFile = editorPanel.getCurrentFile();
        actorConfigDirty = editorPanel.isDirty();
        actorConfigs = copyActors(editorPanel.getActorConfigs());
        refreshActorConfigView();
        updateStatus();
    }

    private void validatePreviewVideoFile(File file) {
        VideoCheckResult result = checkVideoFile(file);
        previewVideoOk = result.ok();
        previewCheckLabel.setText("預告片格式：" + result.message());
        previewCheckLabel.setForeground(result.ok() ? new Color(43, 92, 59) : new Color(150, 45, 35));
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

            return new VideoCheckResult(false, "副檔名正確，但檔頭不像支援的影片格式。");
        } catch (IOException exception) {
            return new VideoCheckResult(false, "無法讀取檔案：" + exception.getMessage());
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

    private void loadActors(File file) {
        if (file == null || !file.isFile()) {
            actorConfigs = new ArrayList<>();
            actorConfigFile = null;
            actorConfigDirty = false;
            refreshActorConfigView("找不到演員設定檔", false);
            return;
        }

        if (!file.getName().toLowerCase().endsWith(".json")) {
            actorConfigs = new ArrayList<>();
            actorConfigFile = file;
            actorConfigDirty = false;
            refreshActorConfigView("請選擇 JSON 設定檔", false);
            return;
        }

        try {
            String json = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
            String actorArray = JsonLite.extractActorsArray(json);
            List<String> objects = JsonLite.splitTopLevelObjects(actorArray);
            if (objects.isEmpty()) {
                actorConfigs = new ArrayList<>();
                actorConfigFile = file;
                actorConfigDirty = false;
                refreshActorConfigView("未找到演員設定陣列", false);
                return;
            }

            for (String object : objects) {
                if (!hasRequiredActorFields(object)) {
                    actorConfigs = new ArrayList<>();
                    actorConfigFile = file;
                    actorConfigDirty = false;
                    refreshActorConfigView("演員設定檔缺少必要欄位", false);
                    return;
                }
            }

            actorConfigs = copyActors(ActorConfigStore.load(file));
            actorConfigFile = file;
            actorConfigDirty = false;

            if (actorConfigs.isEmpty()) {
                refreshActorConfigView("未找到有效的演員設定", false);
                return;
            }
            refreshActorConfigView(null, true);
        } catch (IOException exception) {
            actorConfigs = new ArrayList<>();
            actorConfigFile = file;
            actorConfigDirty = false;
            refreshActorConfigView("讀取失敗：" + exception.getMessage(), false);
        }
    }

    private boolean hasRequiredActorFields(String objectJson) {
        return JsonLite.hasStringField(objectJson, "name")
                && JsonLite.hasArrayField(objectJson, "assets")
                && JsonLite.hasArrayField(objectJson, "startKeywords")
                && JsonLite.hasArrayField(objectJson, "endKeywords");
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
        actorConfigField.setText(actorConfigFile == null ? "尚未開啟演員設定檔" : actorConfigFile.getAbsolutePath());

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
        actorSummaryLabel.setText("演員摘要：已載入 " + actorConfigs.size() + " 位演員" + (actorConfigDirty ? "，尚未儲存" : ""));
    }

    private void updateStatus() {
        if (mainVideoOk && actorConfigOk && outputPathOk && previewVideoOk) {
            statusLabel.setText("輸入素材已就緒，可以進入自動化設定。");
            statusLabel.setForeground(new Color(43, 92, 59));
        } else if (!mainVideoOk) {
            statusLabel.setText("請先選擇有效的正片影片。預告片可略過，但正片必填。");
            statusLabel.setForeground(new Color(133, 91, 35));
        } else if (!actorConfigOk) {
            statusLabel.setText("正片檢查通過，請再開啟包含必要欄位的演員設定檔。");
            statusLabel.setForeground(new Color(133, 91, 35));
        } else if (!outputPathOk) {
            statusLabel.setText("請再指定輸出檔案路徑（MP4）。");
            statusLabel.setForeground(new Color(133, 91, 35));
        } else if (!previewVideoOk) {
            statusLabel.setText("預告片格式不正確。若不需要，可保持未選擇；若有選擇，請提供有效影片。");
            statusLabel.setForeground(new Color(133, 91, 35));
        } else {
            statusLabel.setText("請選擇正片、輸出檔案與有效的演員設定檔。預告片為可選。");
            statusLabel.setForeground(new Color(70, 42, 27));
        }
        notifyReadinessChanged();
    }

    boolean isReadyForProcessing() {
        return mainVideoOk && actorConfigOk && outputPathOk && previewVideoOk;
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
