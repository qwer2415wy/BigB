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
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import java.awt.Window;
import javax.swing.filechooser.FileNameExtensionFilter;

class InputMaterialPanel extends JPanel {
    private static final Pattern ACTOR_NAME_PATTERN =
            Pattern.compile("\"name\"\\s*:\\s*\"((?:\\\\.|[^\"])*)\"");

    private final JTextField videoPathField = new JTextField("尚未選擇影片");
    private final JTextField actorConfigField = new JTextField("尚未載入演員列表");
    private final JTextField outputFolderField = new JTextField("尚未選擇輸出資料夾");
    private final JLabel videoCheckLabel = new JLabel("影片格式：尚未檢查");
    private final JLabel statusLabel = new JLabel("請先選擇來源影片與演員設定檔。");
    private final DefaultListModel<String> actorListModel = new DefaultListModel<>();
    private final JList<String> actorList = new JList<>(actorListModel);
    private File actorConfigFile;
    private File outputFolder;

    private boolean videoFormatOk;
    private boolean actorConfigOk;

    InputMaterialPanel() {
        super(new GridBagLayout());
        setOpaque(false);
        buildLayout();
    }

    private void buildLayout() {
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(7, 4, 7, 4);
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.anchor = GridBagConstraints.WEST;

        addLabel("影片檔案", gbc, 0);
        addPathField(videoPathField, gbc, 0);
        addButton("瀏覽", gbc, 0, this::chooseVideoFile);

        addInfoLabel(videoCheckLabel, gbc, 1);

        addLabel("演員設定", gbc, 2);
        addPathField(actorConfigField, gbc, 2);
        addButton("載入演員", gbc, 2, this::chooseActorConfig);

        addLabel("輸出資料夾", gbc, 3);
        addPathField(outputFolderField, gbc, 3);
        addButton("選擇位置", gbc, 3, this::chooseOutputFolder);

        addEditorButton(gbc, 4);
        addActorList(gbc, 5);
        addStatus(gbc, 6);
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
        JButton button = new CoffeeButton(text);
        button.setFont(AppFonts.ui(java.awt.Font.BOLD, 13));
        button.setForeground(Color.WHITE);
        button.setBorder(BorderFactory.createEmptyBorder(8, 16, 8, 16));
        button.setFocusPainted(false);
        button.addActionListener(event -> action.run());

        gbc.gridx = 2;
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

    private void addActorList(GridBagConstraints gbc, int row) {
        JLabel label = new JLabel("演員清單");
        label.setFont(AppFonts.ui(java.awt.Font.BOLD, 13));
        label.setForeground(new Color(50, 63, 60));
        gbc.gridx = 0;
        gbc.gridy = row;
        gbc.gridwidth = 1;
        gbc.weightx = 0;
        gbc.weighty = 0;
        add(label, gbc);

        actorList.setFont(AppFonts.ui(java.awt.Font.PLAIN, 13));
        actorList.setVisibleRowCount(4);
        actorListModel.addElement("尚未載入演員資料");

        JScrollPane scrollPane = new JScrollPane(actorList);
        scrollPane.setBorder(BorderFactory.createLineBorder(new Color(200, 184, 146)));
        gbc.gridx = 1;
        gbc.gridy = row;
        gbc.gridwidth = 2;
        gbc.weightx = 1;
        gbc.weighty = 0.35;
        gbc.fill = GridBagConstraints.BOTH;
        add(scrollPane, gbc);
        gbc.fill = GridBagConstraints.HORIZONTAL;
    }

    private void addEditorButton(GridBagConstraints gbc, int row) {
        JButton editorButton = new CoffeeButton("編輯演員");
        editorButton.setFont(AppFonts.ui(java.awt.Font.BOLD, 13));
        editorButton.setForeground(Color.WHITE);
        editorButton.setBorder(BorderFactory.createEmptyBorder(8, 16, 8, 16));
        editorButton.setFocusPainted(false);
        editorButton.addActionListener(event -> openActorEditor());

        gbc.gridx = 1;
        gbc.gridy = row;
        gbc.gridwidth = 2;
        gbc.weightx = 1;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        add(editorButton, gbc);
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

    private void chooseVideoFile() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("選擇來源影片");
        chooser.setFileFilter(new FileNameExtensionFilter("影片檔案 (*.mp4, *.mov, *.mkv)", "mp4", "mov", "mkv"));

        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            File selectedFile = chooser.getSelectedFile();
            videoPathField.setText(selectedFile.getAbsolutePath());
            validateVideoFile(selectedFile);
            updateStatus();
        }
    }

    private void chooseActorConfig() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("選擇演員設定檔");
        chooser.setFileFilter(new FileNameExtensionFilter("JSON 設定檔 (*.json)", "json"));

        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            File selectedFile = chooser.getSelectedFile();
            actorConfigFile = selectedFile;
            actorConfigField.setText(selectedFile.getAbsolutePath());
            loadActors(selectedFile);
            updateStatus();
        }
    }

    private void chooseOutputFolder() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("選擇輸出資料夾");
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        chooser.setAcceptAllFileFilterUsed(false);
        if (outputFolder != null && outputFolder.isDirectory()) {
            chooser.setCurrentDirectory(outputFolder);
            chooser.setSelectedFile(outputFolder);
        }

        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            outputFolder = chooser.getSelectedFile();
            outputFolderField.setText(outputFolder.getAbsolutePath());
        }
    }

    private void openActorEditor() {
        Window owner = SwingUtilities.getWindowAncestor(this);
        JDialog dialog = new JDialog(owner, "演員設定 CRUD", java.awt.Dialog.ModalityType.APPLICATION_MODAL);
        ActorEditorPanel editorPanel = new ActorEditorPanel();
        if (actorConfigFile != null && actorConfigFile.isFile()) {
            editorPanel.loadFile(actorConfigFile);
        }

        dialog.setLayout(new BorderLayout());
        dialog.add(editorPanel, BorderLayout.CENTER);
        dialog.pack();
        dialog.setLocationRelativeTo(this);
        dialog.setVisible(true);

        if (actorConfigFile != null && actorConfigFile.isFile()) {
            loadActors(actorConfigFile);
            updateStatus();
        }
    }

    private void validateVideoFile(File file) {
        VideoCheckResult result = checkVideoFile(file);
        videoFormatOk = result.ok();
        videoCheckLabel.setText("影片格式：" + result.message());
        videoCheckLabel.setForeground(result.ok() ? new Color(43, 92, 59) : new Color(150, 45, 35));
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
        actorListModel.clear();
        actorConfigOk = false;

        if (file == null || !file.isFile()) {
            actorListModel.addElement("找不到 actors.json");
            return;
        }

        if (!file.getName().toLowerCase().endsWith(".json")) {
            actorListModel.addElement("請選擇 JSON 設定檔");
            return;
        }

        try {
            String json = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
            List<String> actors = parseActorNames(json);

            if (actors.isEmpty()) {
                actorListModel.addElement("未找到演員 name 欄位");
                return;
            }

            for (String actor : actors) {
                actorListModel.addElement(actor);
            }
            actorConfigOk = true;
        } catch (IOException exception) {
            actorListModel.addElement("讀取失敗：" + exception.getMessage());
        }
    }

    private List<String> parseActorNames(String json) {
        List<String> actors = new ArrayList<>();
        Matcher matcher = ACTOR_NAME_PATTERN.matcher(json);
        while (matcher.find()) {
            actors.add(unescapeJsonString(matcher.group(1)));
        }
        return actors;
    }

    private String unescapeJsonString(String text) {
        return text
                .replace("\\\"", "\"")
                .replace("\\\\", "\\")
                .replace("\\/", "/")
                .replace("\\n", "\n")
                .replace("\\r", "\r")
                .replace("\\t", "\t");
    }

    private void updateStatus() {
        if (videoFormatOk && actorConfigOk) {
            statusLabel.setText("輸入素材已就緒，可以進入自動化設定。");
            statusLabel.setForeground(new Color(43, 92, 59));
        } else if (videoFormatOk) {
            statusLabel.setText("影片格式檢查通過，請再載入有效的 actors.json。");
            statusLabel.setForeground(new Color(133, 91, 35));
        } else if (actorConfigOk) {
            statusLabel.setText("演員清單已載入，請再選擇有效的來源影片。");
            statusLabel.setForeground(new Color(133, 91, 35));
        } else {
            statusLabel.setText("請選擇有效影片，並載入包含演員 name 欄位的 actors.json。");
            statusLabel.setForeground(new Color(70, 42, 27));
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
