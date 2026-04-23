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
import javax.swing.filechooser.FileNameExtensionFilter;

class ActorEditorPanel extends JPanel {
    private final DefaultListModel<ActorConfigData> actorListModel = new DefaultListModel<>();
    private final JList<ActorConfigData> actorList = new JList<>(actorListModel);
    private final JTextField actorNameField = new JTextField();
    private final JTextArea startKeywordsArea = new JTextArea(4, 24);
    private final JTextArea endKeywordsArea = new JTextArea(4, 24);
    private final JLabel assetSummaryLabel = new JLabel("素材數量：0");
    private final JLabel statusLabel = new JLabel("尚未載入 actors.json");

    private File currentFile;
    private boolean loadingSelection;

    ActorEditorPanel() {
        super(new BorderLayout(14, 14));
        setOpaque(false);
        setPreferredSize(new Dimension(820, 520));
        buildLayout();
    }

    void loadFile(File file) {
        try {
            List<ActorConfigData> actors = ActorConfigStore.load(file);
            currentFile = file;
            actorListModel.clear();
            for (ActorConfigData actor : actors) {
                actorListModel.addElement(actor);
            }
            if (!actors.isEmpty()) {
                actorList.setSelectedIndex(0);
            } else {
                clearEditor();
            }
            setStatus("已載入：" + file.getAbsolutePath(), true);
        } catch (IOException exception) {
            setStatus("載入失敗：" + exception.getMessage(), false);
        }
    }

    private void buildLayout() {
        add(createToolbar(), BorderLayout.NORTH);
        add(createBody(), BorderLayout.CENTER);
        add(statusLabel, BorderLayout.SOUTH);

        statusLabel.setFont(AppFonts.ui(java.awt.Font.BOLD, 13));
        statusLabel.setForeground(new Color(70, 42, 27));

        actorList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        actorList.setFont(AppFonts.ui(java.awt.Font.PLAIN, 14));
        actorList.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                showSelectedActor();
            }
        });
    }

    private JPanel createToolbar() {
        JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        toolbar.setOpaque(false);
        toolbar.add(button("開啟 JSON", this::chooseJsonFile));
        toolbar.add(button("新增演員", this::addActor));
        toolbar.add(button("套用修改", this::applyEditorToSelected));
        toolbar.add(button("刪除演員", this::deleteSelectedActor));
        toolbar.add(button("儲存 JSON", this::saveJsonFile));
        return toolbar;
    }

    private JPanel createBody() {
        JPanel body = new JPanel(new BorderLayout(14, 0));
        body.setOpaque(false);

        JScrollPane listScroll = new JScrollPane(actorList);
        listScroll.setPreferredSize(new Dimension(230, 420));
        listScroll.setBorder(BorderFactory.createTitledBorder("演員列表"));
        body.add(listScroll, BorderLayout.WEST);
        body.add(createEditor(), BorderLayout.CENTER);
        return body;
    }

    private JPanel createEditor() {
        JPanel editor = new JPanel(new GridBagLayout());
        editor.setOpaque(false);
        editor.setBorder(BorderFactory.createTitledBorder("演員內容"));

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
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("開啟 actors.json");
        chooser.setFileFilter(new FileNameExtensionFilter("JSON 設定檔 (*.json)", "json"));
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            loadFile(chooser.getSelectedFile());
        }
    }

    private void addActor() {
        applyEditorToSelected();
        ActorConfigData actor = ActorConfigData.createDefault("New Actor");
        actorListModel.addElement(actor);
        actorList.setSelectedIndex(actorListModel.size() - 1);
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
        setStatus("已刪除演員，記得儲存 JSON。", true);
    }

    private void saveJsonFile() {
        applyEditorToSelected();
        if (currentFile == null) {
            JFileChooser chooser = new JFileChooser();
            chooser.setDialogTitle("儲存 actors.json");
            chooser.setSelectedFile(new File("actors.json"));
            chooser.setFileFilter(new FileNameExtensionFilter("JSON 設定檔 (*.json)", "json"));
            if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
                return;
            }
            currentFile = chooser.getSelectedFile();
        }

        try {
            ActorConfigStore.save(currentFile, actorsFromModel());
            setStatus("已儲存：" + currentFile.getAbsolutePath(), true);
        } catch (IOException exception) {
            setStatus("儲存失敗：" + exception.getMessage(), false);
        }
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

        int index = actorList.getSelectedIndex();
        if (index < 0) {
            return;
        }

        ActorConfigData actor = actorListModel.get(index);
        String name = actorNameField.getText().trim();
        actor.name = name.isEmpty() ? "未命名演員" : name;
        actor.startKeywords = linesToList(startKeywordsArea.getText());
        actor.endKeywords = linesToList(endKeywordsArea.getText());
        actorList.repaint();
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
        actorNameField.setText("");
        startKeywordsArea.setText("");
        endKeywordsArea.setText("");
        assetSummaryLabel.setText("素材數量：0");
    }

    private void setStatus(String text, boolean ok) {
        statusLabel.setText(text);
        statusLabel.setForeground(ok ? new Color(43, 92, 59) : new Color(150, 45, 35));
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
