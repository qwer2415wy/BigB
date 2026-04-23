import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.filechooser.FileNameExtensionFilter;

class ActorEditorPanel extends JPanel {
    private final DefaultListModel<ActorConfigData> actorListModel = new DefaultListModel<>();
    private final JList<ActorConfigData> actorList = new JList<>(actorListModel);
    private final JTextField actorNameField = new JTextField();
    private final JTextArea startKeywordsArea = new JTextArea(4, 24);
    private final JTextArea endKeywordsArea = new JTextArea(4, 24);
    private final JLabel fileLabel = new JLabel("目前檔案：未命名設定檔");
    private final JLabel saveStateLabel = new JLabel("儲存狀態：尚未儲存");
    private final JLabel assetSummaryLabel = new JLabel("素材數量：0");
    private final JLabel statusLabel = new JLabel("尚未開啟演員設定檔");

    private File currentFile;
    private boolean loadingSelection;
    private boolean dirty;
    private int editingIndex = -1;

    ActorEditorPanel() {
        super(new BorderLayout(14, 14));
        setOpaque(false);
        setPreferredSize(new Dimension(820, 520));
        buildLayout();
    }

    void loadFile(File file) {
        try {
            loadSession(file, ActorConfigStore.load(file), false);
            setStatus("已載入：" + file.getAbsolutePath(), true);
        } catch (IOException exception) {
            setStatus("載入失敗：" + exception.getMessage(), false);
        }
    }

    void loadSession(File file, List<ActorConfigData> actors, boolean dirtyState) {
        currentFile = file;
        dirty = dirtyState;
        actorListModel.clear();
        for (ActorConfigData actor : actors) {
            actorListModel.addElement(actor.copy());
        }
        if (!actors.isEmpty()) {
            actorList.setSelectedIndex(0);
        } else {
            clearEditor();
        }
        updateStatusLabel();
    }

    private void buildLayout() {
        add(createHeaderPanel(), BorderLayout.NORTH);
        add(createBody(), BorderLayout.CENTER);
        add(statusLabel, BorderLayout.SOUTH);

        statusLabel.setFont(AppFonts.ui(java.awt.Font.BOLD, 13));
        statusLabel.setForeground(new Color(70, 42, 27));

        actorList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        actorList.setFont(AppFonts.ui(java.awt.Font.PLAIN, 14));
        actorList.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                applyEditorToSelected();
                showSelectedActor();
            }
        });

        DocumentListener dirtyListener = new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) {
                handleEditorChange();
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                handleEditorChange();
            }

            @Override
            public void changedUpdate(DocumentEvent event) {
                handleEditorChange();
            }
        };
        actorNameField.getDocument().addDocumentListener(dirtyListener);
        startKeywordsArea.getDocument().addDocumentListener(dirtyListener);
        endKeywordsArea.getDocument().addDocumentListener(dirtyListener);
    }

    private JPanel createHeaderPanel() {
        JPanel panel = new JPanel(new BorderLayout(0, 10));
        panel.setOpaque(false);
        panel.add(createFileStatusPanel(), BorderLayout.NORTH);
        panel.add(createToolbar(), BorderLayout.CENTER);
        return panel;
    }

    private JPanel createFileStatusPanel() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setOpaque(false);
        panel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(200, 184, 146)),
                BorderFactory.createEmptyBorder(10, 12, 10, 12)));

        fileLabel.setFont(AppFonts.ui(java.awt.Font.BOLD, 13));
        fileLabel.setForeground(new Color(50, 63, 60));
        saveStateLabel.setFont(AppFonts.ui(java.awt.Font.BOLD, 13));
        saveStateLabel.setForeground(new Color(70, 42, 27));

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.anchor = GridBagConstraints.WEST;
        gbc.insets = new Insets(0, 0, 4, 18);
        panel.add(fileLabel, gbc);

        gbc.gridx = 1;
        gbc.insets = new Insets(0, 0, 4, 0);
        panel.add(saveStateLabel, gbc);

        return panel;
    }

    private JPanel createToolbar() {
        JPanel toolbar = new JPanel(new BorderLayout(10, 0));
        toolbar.setOpaque(false);

        JPanel fileGroup = createToolbarGroup("檔案");
        fileGroup.add(button("新建設定檔", this::createNewConfig));
        fileGroup.add(button("開啟檔案", this::chooseJsonFile));
        fileGroup.add(button("儲存", this::saveJsonFile));
        fileGroup.add(button("另存新檔", this::saveJsonFileAs));

        JPanel actorGroup = createToolbarGroup("演員");
        actorGroup.add(button("新增演員", this::addActor));
        actorGroup.add(button("刪除演員", this::deleteSelectedActor));

        toolbar.add(fileGroup, BorderLayout.WEST);
        toolbar.add(actorGroup, BorderLayout.CENTER);
        return toolbar;
    }

    private JPanel createToolbarGroup(String title) {
        JPanel group = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 6));
        group.setOpaque(false);
        group.setBorder(BorderFactory.createTitledBorder(title));
        return group;
    }

    private JPanel createBody() {
        JPanel body = new JPanel(new BorderLayout(14, 0));
        body.setOpaque(false);

        JScrollPane listScroll = new JScrollPane(actorList);
        listScroll.setPreferredSize(new Dimension(230, 420));
        listScroll.setBorder(BorderFactory.createTitledBorder("此設定檔包含的演員"));
        body.add(listScroll, BorderLayout.WEST);
        body.add(createEditor(), BorderLayout.CENTER);
        return body;
    }

    private JPanel createEditor() {
        JPanel editor = new JPanel(new GridBagLayout());
        editor.setOpaque(false);
        editor.setBorder(BorderFactory.createTitledBorder("選取演員的詳細內容"));

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(8, 8, 8, 8);
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.anchor = GridBagConstraints.WEST;

        addLabel(editor, "演員名稱", gbc, 0);
        actorNameField.setFont(AppFonts.ui(java.awt.Font.PLAIN, 14));
        addField(editor, actorNameField, gbc, 0);

        addLabel(editor, "開頭關鍵字", gbc, 1);
        addArea(editor, startKeywordsArea, gbc, 1, "每行一個關鍵字，例如：3、2、三、二");

        addLabel(editor, "結尾關鍵字", gbc, 2);
        addArea(editor, endKeywordsArea, gbc, 2, "每行一個關鍵字，例如：掰掰、再見、Bye、謝謝");

        assetSummaryLabel.setFont(AppFonts.ui(java.awt.Font.BOLD, 13));
        assetSummaryLabel.setForeground(new Color(70, 42, 27));
        gbc.gridx = 1;
        gbc.gridy = 3;
        gbc.weightx = 1;
        editor.add(assetSummaryLabel, gbc);

        return editor;
    }

    private void addLabel(JPanel panel, String text, GridBagConstraints gbc, int row) {
        JLabel label = new JLabel(text);
        label.setFont(AppFonts.ui(java.awt.Font.BOLD, 13));
        label.setForeground(new Color(50, 63, 60));
        gbc.gridx = 0;
        gbc.gridy = row;
        gbc.weightx = 0;
        gbc.weighty = 0;
        panel.add(label, gbc);
    }

    private void addField(JPanel panel, JTextField field, GridBagConstraints gbc, int row) {
        gbc.gridx = 1;
        gbc.gridy = row;
        gbc.weightx = 1;
        panel.add(field, gbc);
    }

    private void addArea(JPanel panel, JTextArea area, GridBagConstraints gbc, int row, String tooltip) {
        area.setFont(AppFonts.ui(java.awt.Font.PLAIN, 14));
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setToolTipText(tooltip);
        JScrollPane scrollPane = new JScrollPane(area);
        gbc.gridx = 1;
        gbc.gridy = row;
        gbc.weightx = 1;
        gbc.weighty = 0.4;
        gbc.fill = GridBagConstraints.BOTH;
        panel.add(scrollPane, gbc);
        gbc.fill = GridBagConstraints.HORIZONTAL;
    }

    private JButton button(String text, Runnable action) {
        JButton button = new CoffeeButton(text);
        button.setFont(AppFonts.ui(java.awt.Font.BOLD, 13));
        button.setForeground(Color.WHITE);
        button.setBorder(BorderFactory.createEmptyBorder(8, 16, 8, 16));
        button.setFocusPainted(false);
        button.addActionListener(event -> action.run());
        return button;
    }

    private void chooseJsonFile() {
        if (!resolveUnsavedChanges("開啟其他演員設定檔")) {
            return;
        }
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("開啟演員設定檔");
        chooser.setFileFilter(new FileNameExtensionFilter("JSON 設定檔 (*.json)", "json"));
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            loadFile(chooser.getSelectedFile());
        }
    }

    private void createNewConfig() {
        if (!resolveUnsavedChanges("建立新的演員設定檔")) {
            return;
        }
        List<ActorConfigData> actors = new ArrayList<>();
        actors.add(ActorConfigData.createDefault("Default Actor"));
        loadSession(null, actors, true);
        setStatus("已建立新的演員設定檔，請記得儲存。", true);
    }

    private void addActor() {
        applyEditorToSelected();
        ActorConfigData actor = ActorConfigData.createDefault("New Actor");
        actorListModel.addElement(actor);
        actorList.setSelectedIndex(actorListModel.size() - 1);
        markDirty();
        setStatus("已新增演員，請編輯後儲存。", true);
    }

    private void deleteSelectedActor() {
        int index = actorList.getSelectedIndex();
        if (index < 0) {
            setStatus("請先選擇要刪除的演員。", false);
            return;
        }

        int confirm = JOptionPane.showConfirmDialog(
                this,
                "確定要刪除「" + actorListModel.get(index).name + "」嗎？",
                "刪除演員",
                JOptionPane.YES_NO_OPTION);
        if (confirm != JOptionPane.YES_OPTION) {
            return;
        }

        actorListModel.remove(index);
        if (!actorListModel.isEmpty()) {
            actorList.setSelectedIndex(Math.min(index, actorListModel.size() - 1));
        } else {
            clearEditor();
        }
        markDirty();
        setStatus("已刪除演員，請記得儲存。", true);
    }

    boolean saveJsonFile() {
        applyEditorToSelected();
        if (currentFile == null) {
            return saveJsonFileAs();
        }

        try {
            ActorConfigStore.save(currentFile, actorsFromModel());
            dirty = false;
            updateStatusLabel();
            setStatus("已儲存：" + currentFile.getAbsolutePath(), true);
            return true;
        } catch (IOException exception) {
            setStatus("儲存失敗：" + exception.getMessage(), false);
            return false;
        }
    }

    boolean saveJsonFileAs() {
        applyEditorToSelected();
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("另存演員設定檔");
        chooser.setSelectedFile(new File(currentFile == null ? "actor-config.json" : currentFile.getName()));
        chooser.setFileFilter(new FileNameExtensionFilter("JSON 設定檔 (*.json)", "json"));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
            return false;
        }

        File selectedFile = chooser.getSelectedFile();
        if (!selectedFile.getName().toLowerCase().endsWith(".json")) {
            selectedFile = new File(selectedFile.getParentFile(), selectedFile.getName() + ".json");
        }

        currentFile = selectedFile;
        return saveJsonFile();
    }

    private void showSelectedActor() {
        if (loadingSelection) {
            return;
        }

        ActorConfigData actor = actorList.getSelectedValue();
        if (actor == null) {
            clearEditor();
            return;
        }

        loadingSelection = true;
        editingIndex = actorList.getSelectedIndex();
        actorNameField.setText(actor.name);
        startKeywordsArea.setText(String.join("\n", actor.startKeywords));
        endKeywordsArea.setText(String.join("\n", actor.endKeywords));
        assetSummaryLabel.setText("素材數量：" + actor.assetCount() + "（素材詳細 CRUD 之後可再拆成下一個面板）");
        loadingSelection = false;
    }

    private void applyEditorToSelected() {
        if (loadingSelection) {
            return;
        }

        int index = editingIndex;
        if (index < 0 || index >= actorListModel.size()) {
            return;
        }

        ActorConfigData actor = actorListModel.get(index);
        String name = actorNameField.getText().trim();
        actor.name = name.isEmpty() ? "未命名演員" : name;
        actor.startKeywords = linesToList(startKeywordsArea.getText());
        actor.endKeywords = linesToList(endKeywordsArea.getText());
        actorList.repaint();
    }

    private void handleEditorChange() {
        if (loadingSelection) {
            return;
        }
        markDirty();
    }

    private void markDirty() {
        if (!dirty) {
            dirty = true;
            updateStatusLabel();
        }
    }

    private List<String> linesToList(String text) {
        List<String> values = new ArrayList<>();
        String[] lines = text.split("\\R");
        for (String line : lines) {
            String value = line.trim();
            if (!value.isEmpty()) {
                values.add(value);
            }
        }
        return values;
    }

    private List<ActorConfigData> actorsFromModel() {
        List<ActorConfigData> actors = new ArrayList<>();
        for (int i = 0; i < actorListModel.size(); i++) {
            actors.add(actorListModel.get(i));
        }
        return actors;
    }

    private void clearEditor() {
        loadingSelection = true;
        editingIndex = -1;
        actorNameField.setText("");
        startKeywordsArea.setText("");
        endKeywordsArea.setText("");
        assetSummaryLabel.setText("素材數量：0");
        loadingSelection = false;
    }

    private void setStatus(String text, boolean ok) {
        statusLabel.setText(text);
        statusLabel.setForeground(ok ? new Color(43, 92, 59) : new Color(150, 45, 35));
    }

    private void updateStatusLabel() {
        String fileName = currentFile == null ? "未命名設定檔" : currentFile.getName();
        fileLabel.setText("目前檔案：" + fileName);
        if (dirty) {
            saveStateLabel.setText("儲存狀態：已修改未儲存");
            saveStateLabel.setForeground(new Color(150, 45, 35));
        } else {
            saveStateLabel.setText("儲存狀態：已儲存");
            saveStateLabel.setForeground(new Color(43, 92, 59));
        }
        setStatus("目前正在編輯「" + fileName + "」。", true);
    }

    private boolean resolveUnsavedChanges(String actionLabel) {
        applyEditorToSelected();
        if (!dirty) {
            return true;
        }

        int choice = JOptionPane.showConfirmDialog(
                this,
                "目前設定尚未儲存，是否先儲存再" + actionLabel + "？",
                "尚未儲存的變更",
                JOptionPane.YES_NO_CANCEL_OPTION,
                JOptionPane.WARNING_MESSAGE);
        if (choice == JOptionPane.CANCEL_OPTION || choice == JOptionPane.CLOSED_OPTION) {
            return false;
        }
        if (choice == JOptionPane.YES_OPTION) {
            return saveJsonFile();
        }
        return true;
    }

    boolean confirmCloseEditor() {
        applyEditorToSelected();
        if (!dirty) {
            return true;
        }

        Object[] options = {"儲存並關閉", "直接關閉", "取消"};
        int choice = JOptionPane.showOptionDialog(
                this,
                "演員設定已修改但尚未儲存，是否要先儲存？",
                "尚未儲存的變更",
                JOptionPane.YES_NO_CANCEL_OPTION,
                JOptionPane.WARNING_MESSAGE,
                null,
                options,
                options[0]);
        if (choice == 0) {
            return saveJsonFile();
        }
        if (choice == 1) {
            return true;
        }
        return false;
    }

    boolean isDirty() {
        applyEditorToSelected();
        return dirty;
    }

    File getCurrentFile() {
        return currentFile;
    }

    List<ActorConfigData> getActorConfigs() {
        applyEditorToSelected();
        return actorsFromModel();
    }
}

class ActorConfigData {
    String name;
    List<String> startKeywords = new ArrayList<>();
    List<String> endKeywords = new ArrayList<>();
    String assetsJson = "[]";

    static ActorConfigData createDefault(String name) {
        ActorConfigData actor = new ActorConfigData();
        actor.name = name;
        actor.startKeywords.add("3");
        actor.startKeywords.add("2");
        actor.startKeywords.add("三");
        actor.startKeywords.add("二");
        actor.endKeywords.add("掰掰");
        actor.endKeywords.add("再見");
        actor.endKeywords.add("Bye");
        actor.endKeywords.add("謝謝");
        return actor;
    }

    int assetCount() {
        return JsonLite.countTopLevelObjects(assetsJson);
    }

    ActorConfigData copy() {
        ActorConfigData actor = new ActorConfigData();
        actor.name = name;
        actor.startKeywords = new ArrayList<>(startKeywords);
        actor.endKeywords = new ArrayList<>(endKeywords);
        actor.assetsJson = assetsJson;
        return actor;
    }

    @Override
    public String toString() {
        return name == null || name.trim().isEmpty() ? "未命名演員" : name;
    }
}

class ActorConfigStore {
    static List<ActorConfigData> load(File file) throws IOException {
        String json = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        String actorArray = JsonLite.extractActorsArray(json);
        List<String> objects = JsonLite.splitTopLevelObjects(actorArray);
        List<ActorConfigData> actors = new ArrayList<>();
        for (String object : objects) {
            ActorConfigData actor = new ActorConfigData();
            actor.name = JsonLite.readStringField(object, "name", "未命名演員");
            actor.startKeywords = JsonLite.readStringArrayField(object, "startKeywords");
            actor.endKeywords = JsonLite.readStringArrayField(object, "endKeywords");
            actor.assetsJson = JsonLite.readArrayFieldRaw(object, "assets", "[]");
            actors.add(actor);
        }
        return actors;
    }

    static void save(File file, List<ActorConfigData> actors) throws IOException {
        StringBuilder json = new StringBuilder();
        json.append("[\n");
        for (int i = 0; i < actors.size(); i++) {
            ActorConfigData actor = actors.get(i);
            json.append("  {\n");
            json.append("    \"name\": \"").append(JsonLite.escape(actor.name)).append("\",\n");
            json.append("    \"assets\": ").append(actor.assetsJson == null ? "[]" : actor.assetsJson).append(",\n");
            json.append("    \"startKeywords\": ").append(JsonLite.writeStringArray(actor.startKeywords)).append(",\n");
            json.append("    \"endKeywords\": ").append(JsonLite.writeStringArray(actor.endKeywords)).append("\n");
            json.append("  }");
            if (i < actors.size() - 1) {
                json.append(",");
            }
            json.append("\n");
        }
        json.append("]\n");
        Files.write(file.toPath(), json.toString().getBytes(StandardCharsets.UTF_8));
    }
}

class JsonLite {
    static String extractActorsArray(String json) {
        String trimmed = json.trim();
        if (trimmed.startsWith("[")) {
            return trimmed;
        }
        return readArrayFieldRaw(trimmed, "actors", "[]");
    }

    static List<String> splitTopLevelObjects(String arrayJson) {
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
            if (c == '\\' && inString) {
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

    static String readStringField(String objectJson, String field, String fallback) {
        Pattern pattern = Pattern.compile("\"" + Pattern.quote(field) + "\"\\s*:\\s*\"((?:\\\\.|[^\"])*)\"");
        Matcher matcher = pattern.matcher(objectJson);
        return matcher.find() ? unescape(matcher.group(1)) : fallback;
    }

    static boolean hasStringField(String objectJson, String field) {
        Pattern pattern = Pattern.compile("\"" + Pattern.quote(field) + "\"\\s*:\\s*\"");
        return pattern.matcher(objectJson).find();
    }

    static List<String> readStringArrayField(String objectJson, String field) {
        String raw = readArrayFieldRaw(objectJson, field, "[]");
        List<String> values = new ArrayList<>();
        Pattern stringPattern = Pattern.compile("\"((?:\\\\.|[^\"])*)\"");
        Matcher matcher = stringPattern.matcher(raw);
        while (matcher.find()) {
            values.add(unescape(matcher.group(1)));
        }
        return values;
    }

    static String readArrayFieldRaw(String objectJson, String field, String fallback) {
        Pattern pattern = Pattern.compile("\"" + Pattern.quote(field) + "\"\\s*:");
        Matcher matcher = pattern.matcher(objectJson);
        if (!matcher.find()) {
            return fallback;
        }

        int start = objectJson.indexOf('[', matcher.end());
        if (start < 0) {
            return fallback;
        }

        int end = findMatchingBracket(objectJson, start, '[', ']');
        return end < 0 ? fallback : objectJson.substring(start, end + 1);
    }

    static boolean hasArrayField(String objectJson, String field) {
        Pattern pattern = Pattern.compile("\"" + Pattern.quote(field) + "\"\\s*:");
        Matcher matcher = pattern.matcher(objectJson);
        if (!matcher.find()) {
            return false;
        }
        int start = objectJson.indexOf('[', matcher.end());
        if (start < 0) {
            return false;
        }
        return findMatchingBracket(objectJson, start, '[', ']') >= 0;
    }

    static int countTopLevelObjects(String arrayJson) {
        return splitTopLevelObjects(arrayJson == null ? "[]" : arrayJson).size();
    }

    static String writeStringArray(List<String> values) {
        StringBuilder json = new StringBuilder("[");
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) {
                json.append(", ");
            }
            json.append("\"").append(escape(values.get(i))).append("\"");
        }
        json.append("]");
        return json.toString();
    }

    static String escape(String text) {
        if (text == null) {
            return "";
        }
        return text
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\r", "\\r")
                .replace("\n", "\\n")
                .replace("\t", "\\t");
    }

    static String unescape(String text) {
        StringBuilder result = new StringBuilder();
        boolean escaping = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (!escaping && c == '\\') {
                escaping = true;
                continue;
            }
            if (escaping) {
                if (c == 'n') {
                    result.append('\n');
                } else if (c == 'r') {
                    result.append('\r');
                } else if (c == 't') {
                    result.append('\t');
                } else {
                    result.append(c);
                }
                escaping = false;
            } else {
                result.append(c);
            }
        }
        return result.toString();
    }

    private static int findMatchingBracket(String text, int start, char open, char close) {
        int depth = 0;
        boolean inString = false;
        boolean escaping = false;
        for (int i = start; i < text.length(); i++) {
            char c = text.charAt(i);
            if (escaping) {
                escaping = false;
                continue;
            }
            if (c == '\\' && inString) {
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
}
