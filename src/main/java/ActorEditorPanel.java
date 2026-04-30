import java.awt.BorderLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import javax.swing.BorderFactory;
import javax.swing.DefaultComboBoxModel;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingUtilities;
import javax.swing.border.TitledBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.filechooser.FileNameExtensionFilter;

class ActorEditorPanel extends JPanel {
    private static final int COMPACT_ASSET_LAYOUT_WIDTH = 900;

    private static final Color PANEL_BG = new Color(245, 238, 215);
    private static final Color CARD_BG = new Color(251, 247, 235);
    private static final Color BORDER = new Color(197, 178, 137);
    private static final Color TITLE = new Color(54, 62, 49);
    private static final Color TEXT = new Color(63, 57, 47);
    private static final Color OK = new Color(48, 97, 61);
    private static final Color WARN = new Color(148, 66, 47);

    private static final String[] ASSET_TYPES = {
            "\u5a92\u9ad4\u7d20\u6750",
            "\u6587\u5b57\u7d20\u6750"
    };

    private static final String[] PLACEMENT_LABELS = {
            "\u9810\u544a\u524d",
            "\u6b63\u7247\u524d",
            "\u6b63\u7247\u5f8c",
            "\u5168\u7a0b\u7f6e\u9802",
            "\u9810\u544a\u5340\u6bb5",
            "\u6b63\u7247\u5340\u6bb5",
            "\u96a8\u6a5f\u63d2\u5165"
    };

    private final DefaultListModel<ActorConfigData> actorListModel = new DefaultListModel<>();
    private final JList<ActorConfigData> actorList = new JList<>(actorListModel);
    private final DefaultListModel<AssetConfigData> assetListModel = new DefaultListModel<>();
    private final JList<AssetConfigData> assetList = new JList<>(assetListModel);

    private final JTextField actorNameField = new JTextField();
    private final JTextArea startKeywordsArea = new JTextArea(4, 24);
    private final JTextArea endKeywordsArea = new JTextArea(4, 24);

    private final JTextField assetNameField = new JTextField();
    private final JComboBox<String> assetTypeComboBox = new JComboBox<>(new DefaultComboBoxModel<>(ASSET_TYPES));
    private final JComboBox<String> assetPlacementComboBox =
            new JComboBox<>(new DefaultComboBoxModel<>(PLACEMENT_LABELS));
    private final JTextField assetPathField = new JTextField();
    private final JTextArea assetTextArea = new JTextArea(4, 24);
    private final JTextField assetFontSizeField = new JTextField();
    private final JLabel assetTextLabel = new JLabel("\u6587\u5b57\u5167\u5bb9");
    private final JLabel assetFontSizeLabel = new JLabel("\u5b57\u9ad4\u5927\u5c0f");
    private JScrollPane assetTextScrollPane;
    private final JTextField assetFadeInField = new JTextField();
    private final JTextField assetFadeOutField = new JTextField();
    private final JCheckBox assetEnabledCheckBox = new JCheckBox("\u555f\u7528\u6b64\u7d20\u6750");
    private final JCheckBox assetRandomInsertCheckBox = new JCheckBox("\u5141\u8a31\u96a8\u6a5f\u63d2\u5165");

    private final JLabel fileLabel = new JLabel("\u76ee\u524d\u6a94\u6848\uff1a\u672a\u547d\u540d\u8a2d\u5b9a\u6a94");
    private final JLabel saveStateLabel = new JLabel("\u5132\u5b58\u72c0\u614b\uff1a\u5df2\u5132\u5b58");
    private final JLabel assetSummaryLabel = new JLabel("\u7d20\u6750\u6578\u91cf\uff1a0");
    private final JLabel statusLabel = new JLabel("\u76ee\u524d\u6b63\u5728\u7de8\u8f2f\u65b0\u8a2d\u5b9a");
    private final AssetPreviewPanel assetPreviewPanel = new AssetPreviewPanel();

    private File currentFile;
    private boolean dirty;
    private boolean loadingActor;
    private boolean loadingAsset;
    private int editingIndex = -1;
    private int editingAssetIndex = -1;
    private JScrollPane bodyScrollPane;
    private JScrollPane actorListScrollPane;
    private JScrollPane assetListScrollPane;

    ActorEditorPanel() {
        super(new BorderLayout(14, 14));
        setOpaque(false);
        setPreferredSize(new Dimension(860, 540));
        assetPreviewPanel.setMoveListener(this::moveSelectedAssetTo);
        buildLayout();
        createNewConfig();
        dirty = false;
        updateHeaderState();
    }

    void loadFile(File file) {
        try {
            loadSession(file, ActorConfigStore.load(file), false);
            setStatus("\u5df2\u8f09\u5165\uff1a" + file.getAbsolutePath(), true);
        } catch (IOException exception) {
            setStatus("\u8f09\u5165\u5931\u6557\uff1a" + exception.getMessage(), false);
        }
    }

    void loadSession(File file, List<ActorConfigData> actors, boolean dirtyState) {
        currentFile = file;
        dirty = dirtyState;
        actorListModel.clear();
        for (ActorConfigData actor : actors) {
            actorListModel.addElement(actor.copy());
        }
        if (!actorListModel.isEmpty()) {
            actorList.setSelectedIndex(0);
        } else {
            clearActorEditor();
        }
        updateHeaderState();
    }

    boolean confirmCloseEditor() {
        applyActorEditorToSelected();
        if (!dirty) {
            return true;
        }

        Object[] options = {
                "\u5132\u5b58\u5f8c\u95dc\u9589",
                "\u4e0d\u5132\u5b58",
                "\u53d6\u6d88"
        };
        int choice = JOptionPane.showOptionDialog(
                this,
                "\u8a2d\u5b9a\u5c1a\u672a\u5132\u5b58\uff0c\u8981\u5148\u5132\u5b58\u518d\u95dc\u9589\u55ce\uff1f",
                "\u672a\u5132\u5b58\u7684\u8b8a\u66f4",
                JOptionPane.YES_NO_CANCEL_OPTION,
                JOptionPane.WARNING_MESSAGE,
                null,
                options,
                options[0]);
        if (choice == 0) {
            return saveJsonFile();
        }
        return choice == 1;
    }

    boolean isDirty() {
        applyActorEditorToSelected();
        return dirty;
    }

    File getCurrentFile() {
        return currentFile;
    }

    List<ActorConfigData> getActorConfigs() {
        applyActorEditorToSelected();
        return actorsFromModel();
    }

    private void buildLayout() {
        add(createHeaderPanel(), BorderLayout.NORTH);

        bodyScrollPane = new JScrollPane(createBody());
        bodyScrollPane.setBorder(BorderFactory.createEmptyBorder());
        bodyScrollPane.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        bodyScrollPane.getVerticalScrollBar().setUnitIncrement(18);
        styleScrollPane(bodyScrollPane, false);
        add(bodyScrollPane, BorderLayout.CENTER);

        statusLabel.setFont(AppFonts.ui(java.awt.Font.BOLD, 13));
        statusLabel.setForeground(TEXT);
        add(statusLabel, BorderLayout.SOUTH);

        actorList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        actorList.setFont(AppFonts.ui(java.awt.Font.PLAIN, 14));
        actorList.setBackground(CARD_BG);
        actorList.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                applyActorEditorToSelected();
                showSelectedActor();
            }
        });

        assetList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        assetList.setFont(AppFonts.ui(java.awt.Font.PLAIN, 13));
        assetList.setBackground(CARD_BG);
        assetList.setCellRenderer(new AssetListCellRenderer());
        assetList.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                applyAssetEditorToSelected();
                showSelectedAsset();
            }
        });
        assetList.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent event) {
                toggleAssetEnabledFromList(event);
            }
        });

        DocumentListener dirtyListener = new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) {
                onEditorChanged();
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                onEditorChanged();
            }

            @Override
            public void changedUpdate(DocumentEvent event) {
                onEditorChanged();
            }
        };

        actorNameField.getDocument().addDocumentListener(dirtyListener);
        startKeywordsArea.getDocument().addDocumentListener(dirtyListener);
        endKeywordsArea.getDocument().addDocumentListener(dirtyListener);
        assetNameField.getDocument().addDocumentListener(dirtyListener);
        assetPathField.getDocument().addDocumentListener(dirtyListener);
        assetTextArea.getDocument().addDocumentListener(dirtyListener);
        assetFontSizeField.getDocument().addDocumentListener(dirtyListener);
        assetFadeInField.getDocument().addDocumentListener(dirtyListener);
        assetFadeOutField.getDocument().addDocumentListener(dirtyListener);

        assetTypeComboBox.addActionListener(event -> {
            updateAssetTypeFieldState();
            onEditorChanged();
        });
        assetPlacementComboBox.addActionListener(event -> onEditorChanged());

        installWheelForwarding(this);
    }

    private JPanel createHeaderPanel() {
        JPanel header = new JPanel(new BorderLayout(0, 10));
        header.setOpaque(true);
        header.setBackground(PANEL_BG);
        header.add(createTopStatusPanel(), BorderLayout.NORTH);
        header.add(createToolbarPanel(), BorderLayout.CENTER);
        return header;
    }

    private JPanel createTopStatusPanel() {
        JPanel panel = new JPanel(new FlowLayout(FlowLayout.LEFT, 14, 8));
        decorateCard(panel, null, 10, 12);
        fileLabel.setFont(AppFonts.ui(java.awt.Font.BOLD, 13));
        fileLabel.setForeground(TEXT);
        saveStateLabel.setFont(AppFonts.ui(java.awt.Font.BOLD, 13));
        panel.add(fileLabel);
        panel.add(saveStateLabel);
        return panel;
    }

    private JPanel createToolbarPanel() {
        JPanel toolbar = new JPanel(new BorderLayout(10, 0));
        toolbar.setOpaque(true);
        toolbar.setBackground(PANEL_BG);

        JPanel fileActions = createToolbarGroup("\u6a94\u6848");
        fileActions.add(createActionButton("\u65b0\u589e\u8a2d\u5b9a", this::createNewConfig));
        fileActions.add(createActionButton("\u958b\u555f", this::chooseJsonFile));
        fileActions.add(createActionButton("\u5132\u5b58", this::saveJsonFile));
        fileActions.add(createActionButton("\u53e6\u5b58\u65b0\u6a94", this::saveJsonFileAs));

        JPanel actorActions = createToolbarGroup("\u6f14\u54e1");
        actorActions.add(createActionButton("\u65b0\u589e\u6f14\u54e1", this::addActor));
        actorActions.add(createActionButton("\u522a\u9664\u6f14\u54e1", this::deleteSelectedActor));

        toolbar.add(fileActions, BorderLayout.WEST);
        toolbar.add(actorActions, BorderLayout.CENTER);
        return toolbar;
    }

    private JPanel createToolbarGroup(String title) {
        JPanel group = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 6));
        decorateCard(group, title, 8, 10);
        return group;
    }

    private JPanel createBody() {
        JPanel body = new JPanel(new GridBagLayout());
        body.setOpaque(true);
        body.setBackground(PANEL_BG);

        actorListScrollPane = new JScrollPane(actorList);
        actorListScrollPane.setPreferredSize(new Dimension(250, 320));
        actorListScrollPane.setBorder(createSectionBorder("\u6f14\u54e1\u5217\u8868"));
        styleScrollPane(actorListScrollPane, true);

        assetListScrollPane = new JScrollPane(assetList);
        assetListScrollPane.setPreferredSize(new Dimension(250, 260));
        assetListScrollPane.setBorder(createSectionBorder("\u7d20\u6750\u6e05\u55ae"));
        styleScrollPane(assetListScrollPane, true);

        JPanel actorSettingsPanel = createActorSettingsPanel();
        JPanel assetSettingsPanel = createAssetSettingsPanel();

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(0, 0, 12, 12);
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.weightx = 0.30;
        gbc.weighty = 0.46;
        gbc.fill = GridBagConstraints.BOTH;
        body.add(actorListScrollPane, gbc);

        gbc.gridx = 1;
        gbc.weightx = 0.70;
        body.add(actorSettingsPanel, gbc);

        gbc.insets = new Insets(0, 0, 0, 12);
        gbc.gridx = 0;
        gbc.gridy = 1;
        gbc.weightx = 0.30;
        gbc.weighty = 0.54;
        body.add(assetListScrollPane, gbc);

        gbc.insets = new Insets(0, 0, 0, 0);
        gbc.gridx = 1;
        gbc.weightx = 0.70;
        body.add(assetSettingsPanel, gbc);
        return body;
    }

    private JPanel createActorSettingsPanel() {
        JPanel panel = new JPanel(new GridBagLayout());
        decorateCard(panel, "\u6f14\u54e1\u8a2d\u5b9a", 12, 14);

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(8, 8, 8, 8);
        gbc.anchor = GridBagConstraints.WEST;
        gbc.fill = GridBagConstraints.HORIZONTAL;

        addLabel(panel, "\u6f14\u54e1\u540d\u7a31", gbc, 0);
        addField(panel, actorNameField, gbc, 0);

        addLabel(panel, "\u958b\u5834\u95dc\u9375\u5b57", gbc, 1);
        addArea(
                panel,
                startKeywordsArea,
                gbc,
                1,
                "\u6bcf\u884c\u4e00\u500b\u95dc\u9375\u5b57\uff0c\u4f8b\u5982\uff1a3 / 2 / \u958b\u59cb / \u5927\u5bb6\u597d");

        addLabel(panel, "\u7d50\u5c3e\u95dc\u9375\u5b57", gbc, 2);
        addArea(
                panel,
                endKeywordsArea,
                gbc,
                2,
                "\u6bcf\u884c\u4e00\u500b\u95dc\u9375\u5b57\uff0c\u4f8b\u5982\uff1a\u63b0\u63b0 / \u518d\u898b / Bye / \u7d50\u675f");

        assetSummaryLabel.setFont(AppFonts.ui(java.awt.Font.BOLD, 13));
        assetSummaryLabel.setForeground(TEXT);
        gbc.gridx = 1;
        gbc.gridy = 3;
        gbc.weightx = 1;
        panel.add(assetSummaryLabel, gbc);
        return panel;
    }

    private JPanel createAssetSettingsPanel() {
        JPanel panel = new JPanel(new BorderLayout(12, 12));
        decorateCard(panel, "\u7d20\u6750\u7de8\u8f2f", 12, 14);

        JPanel topBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        topBar.setOpaque(true);
        topBar.setBackground(CARD_BG);
        topBar.add(createActionButton("\u65b0\u589e\u7d20\u6750", this::addAsset));
        topBar.add(createActionButton("\u522a\u9664\u7d20\u6750", this::deleteSelectedAsset));
        panel.add(topBar, BorderLayout.NORTH);

        JScrollPane assetEditorScroll = new JScrollPane(createAssetEditorPanel());
        assetEditorScroll.setBorder(createSectionBorder("\u7d20\u6750\u8a73\u7d30\u8a2d\u5b9a"));
        assetEditorScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        assetEditorScroll.getVerticalScrollBar().setUnitIncrement(18);
        styleScrollPane(assetEditorScroll, true);

        JPanel center = new JPanel(new BorderLayout(0, 12));
        center.setOpaque(true);
        center.setBackground(CARD_BG);
        center.add(assetEditorScroll, BorderLayout.CENTER);

        JPanel previewSection = new JPanel(new BorderLayout(0, 8));
        previewSection.setOpaque(true);
        previewSection.setBackground(CARD_BG);
        assetPreviewPanel.setBorder(createSectionBorder("\u7d20\u6750\u9810\u89bd"));
        assetPreviewPanel.setPreferredSize(new Dimension(100, 250));
        previewSection.add(assetPreviewPanel, BorderLayout.CENTER);

        JPanel previewActions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        previewActions.setOpaque(true);
        previewActions.setBackground(CARD_BG);
        previewActions.add(createSecondaryButton("\u6c34\u5e73\u7f6e\u4e2d", this::centerSelectedAssetHorizontally));
        previewActions.add(createSecondaryButton("\u5782\u76f4\u7f6e\u4e2d", this::centerSelectedAssetVertically));
        previewSection.add(previewActions, BorderLayout.SOUTH);

        center.add(previewSection, BorderLayout.SOUTH);

        panel.add(center, BorderLayout.CENTER);
        return panel;
    }

    private JPanel createAssetEditorPanel() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setOpaque(true);
        panel.setBackground(CARD_BG);

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(8, 8, 8, 8);
        gbc.anchor = GridBagConstraints.WEST;
        gbc.fill = GridBagConstraints.HORIZONTAL;

        addLabel(panel, "\u7d20\u6750\u540d\u7a31", gbc, 0);
        addField(panel, assetNameField, gbc, 0);

        addLabel(panel, "\u7d20\u6750\u985e\u578b", gbc, 1);
        assetTypeComboBox.setFont(AppFonts.ui(java.awt.Font.PLAIN, 14));
        gbc.gridx = 1;
        gbc.gridy = 1;
        gbc.weightx = 1;
        panel.add(assetTypeComboBox, gbc);

        addLabel(panel, "\u6a94\u6848\u8def\u5f91", gbc, 2);
        JPanel pathRow = new JPanel(new BorderLayout(8, 0));
        pathRow.setOpaque(true);
        pathRow.setBackground(CARD_BG);
        assetPathField.setFont(AppFonts.ui(java.awt.Font.PLAIN, 14));
        pathRow.add(assetPathField, BorderLayout.CENTER);
        pathRow.add(createSecondaryButton("\u9078\u64c7\u6a94\u6848", this::chooseAssetPath), BorderLayout.EAST);
        gbc.gridx = 1;
        gbc.gridy = 2;
        gbc.weightx = 1;
        panel.add(pathRow, gbc);

        addConfiguredLabel(panel, assetTextLabel, gbc, 3);
        assetTextScrollPane = createAreaScrollPane(
                assetTextArea,
                "\u6587\u5b57\u7d20\u6750\u53ef\u76f4\u63a5\u8f38\u5165\u5167\u5bb9\uff0c\u5a92\u9ad4\u7d20\u6750\u53ef\u4ee5\u4fdd\u6301\u7a7a\u767d");
        gbc.gridx = 1;
        gbc.gridy = 3;
        gbc.weightx = 1;
        gbc.weighty = 0.4;
        gbc.fill = GridBagConstraints.BOTH;
        panel.add(assetTextScrollPane, gbc);
        gbc.fill = GridBagConstraints.HORIZONTAL;

        addConfiguredLabel(panel, assetFontSizeLabel, gbc, 4);
        addField(panel, assetFontSizeField, gbc, 4);

        GridBagConstraints pairGbc = new GridBagConstraints();
        addLabel(panel, "\u8f49\u5834\u6f38\u5165 / \u6f38\u51fa", gbc, 5);
        JPanel fadeRow = new JPanel(new GridBagLayout());
        fadeRow.setOpaque(true);
        fadeRow.setBackground(CARD_BG);
        pairGbc.insets = new Insets(0, 0, 0, 8);
        pairGbc.fill = GridBagConstraints.HORIZONTAL;
        pairGbc.weightx = 0;
        fadeRow.add(createMiniLabel("\u6f38\u5165"), pairGbc);
        pairGbc.gridx = 1;
        pairGbc.weightx = 0.5;
        assetFadeInField.setFont(AppFonts.ui(java.awt.Font.PLAIN, 14));
        fadeRow.add(assetFadeInField, pairGbc);
        pairGbc.gridx = 2;
        pairGbc.weightx = 0;
        fadeRow.add(createMiniLabel("\u6f38\u51fa"), pairGbc);
        pairGbc.gridx = 3;
        pairGbc.weightx = 0.5;
        pairGbc.insets = new Insets(0, 0, 0, 0);
        assetFadeOutField.setFont(AppFonts.ui(java.awt.Font.PLAIN, 14));
        fadeRow.add(assetFadeOutField, pairGbc);
        gbc.gridx = 1;
        gbc.gridy = 5;
        gbc.weightx = 1;
        panel.add(fadeRow, gbc);

        addLabel(panel, "\u51fa\u73fe\u4f4d\u7f6e", gbc, 6);
        assetPlacementComboBox.setFont(AppFonts.ui(java.awt.Font.PLAIN, 14));
        gbc.gridx = 1;
        gbc.gridy = 6;
        gbc.weightx = 1;
        panel.add(assetPlacementComboBox, gbc);

        gbc.gridx = 0;
        gbc.gridy = 7;
        gbc.weighty = 1;
        panel.add(new JLabel(), gbc);

        updateAssetTypeFieldState();
        return panel;
    }

    private void addLabel(JPanel panel, String text, GridBagConstraints gbc, int row) {
        JLabel label = new JLabel(text);
        label.setFont(AppFonts.ui(java.awt.Font.BOLD, 13));
        label.setForeground(TEXT);
        gbc.gridx = 0;
        gbc.gridy = row;
        gbc.weightx = 0;
        gbc.weighty = 0;
        panel.add(label, gbc);
    }

    private void addConfiguredLabel(JPanel panel, JLabel label, GridBagConstraints gbc, int row) {
        label.setFont(AppFonts.ui(java.awt.Font.BOLD, 13));
        label.setForeground(TEXT);
        gbc.gridx = 0;
        gbc.gridy = row;
        gbc.weightx = 0;
        gbc.weighty = 0;
        panel.add(label, gbc);
    }

    private void addField(JPanel panel, JTextField field, GridBagConstraints gbc, int row) {
        field.setFont(AppFonts.ui(java.awt.Font.PLAIN, 14));
        gbc.gridx = 1;
        gbc.gridy = row;
        gbc.weightx = 1;
        panel.add(field, gbc);
    }

    private JLabel createMiniLabel(String text) {
        JLabel label = new JLabel(text);
        label.setFont(AppFonts.ui(java.awt.Font.BOLD, 12));
        label.setForeground(TEXT);
        return label;
    }

    private void addArea(JPanel panel, JTextArea area, GridBagConstraints gbc, int row, String tooltip) {
        JScrollPane scrollPane = createAreaScrollPane(area, tooltip);
        gbc.gridx = 1;
        gbc.gridy = row;
        gbc.weightx = 1;
        gbc.weighty = 0.4;
        gbc.fill = GridBagConstraints.BOTH;
        panel.add(scrollPane, gbc);
        gbc.fill = GridBagConstraints.HORIZONTAL;
    }

    private JScrollPane createAreaScrollPane(JTextArea area, String tooltip) {
        area.setFont(AppFonts.ui(java.awt.Font.PLAIN, 14));
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setToolTipText(tooltip);
        JScrollPane scrollPane = new JScrollPane(area);
        scrollPane.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED);
        styleScrollPane(scrollPane, true);
        return scrollPane;
    }

    private JButton createActionButton(String text, Runnable action) {
        JButton button = new CoffeeButton(text);
        button.setFont(AppFonts.ui(java.awt.Font.BOLD, 13));
        button.setForeground(Color.WHITE);
        button.setBorder(BorderFactory.createEmptyBorder(8, 16, 8, 16));
        button.setFocusPainted(false);
        button.addActionListener(event -> action.run());
        return button;
    }

    private JButton createSecondaryButton(String text, Runnable action) {
        JButton button = createActionButton(text, action);
        button.setFont(AppFonts.ui(java.awt.Font.BOLD, 12));
        return button;
    }

    private void chooseJsonFile() {
        if (!resolveUnsavedChanges("\u958b\u555f\u8a2d\u5b9a")) {
            return;
        }
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("\u958b\u555f\u8a2d\u5b9a");
        chooser.setFileFilter(new FileNameExtensionFilter("JSON \u8a2d\u5b9a\u6a94 (*.json)", "json"));
        FileDialogMemory.prepare(chooser, currentFile);
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            File selectedFile = chooser.getSelectedFile();
            FileDialogMemory.remember(selectedFile);
            loadFile(selectedFile);
        }
    }

    private void chooseAssetPath() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("\u9078\u64c7\u7d20\u6750\u6a94\u6848");
        FileDialogMemory.prepare(chooser, currentFile);
        if (currentFile != null && currentFile.getParentFile() != null) {
            chooser.setCurrentDirectory(currentFile.getParentFile());
        }
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            File selectedFile = chooser.getSelectedFile();
            FileDialogMemory.remember(selectedFile);
            assetPathField.setText(selectedFile.getAbsolutePath());
            detectSelectedAssetDimensions(selectedFile);
            onEditorChanged();
        }
    }

    private void detectSelectedAssetDimensions(File selectedFile) {
        ActorConfigData actor = actorList.getSelectedValue();
        if (actor == null || editingAssetIndex < 0 || editingAssetIndex >= actor.assets.size() || selectedFile == null) {
            return;
        }

        AssetConfigData asset = actor.assets.get(editingAssetIndex);
        if (assetTypeComboBox.getSelectedIndex() == 1) {
            asset.width = 1920;
            asset.height = 100;
            return;
        }

        try {
            java.awt.image.BufferedImage image = ImageIO.read(selectedFile);
            if (image != null) {
                asset.width = image.getWidth();
                asset.height = image.getHeight();
                return;
            }
        } catch (IOException ignored) {
            // fall through to default preview sizing
        }

        if (asset.width <= 0) {
            asset.width = 1920;
        }
        if (asset.height <= 0) {
            asset.height = 1080;
        }
    }

    private void createNewConfig() {
        if (!resolveUnsavedChanges("\u65b0\u589e\u8a2d\u5b9a")) {
            return;
        }
        List<ActorConfigData> actors = new ArrayList<>();
        actors.add(ActorConfigData.createDefault("Default Actor"));
        loadSession(null, actors, false);
        setStatus("\u5df2\u5efa\u7acb\u65b0\u8a2d\u5b9a", true);
    }

    private void addActor() {
        applyActorEditorToSelected();
        ActorConfigData actor = ActorConfigData.createDefault("New Actor");
        actorListModel.addElement(actor);
        actorList.setSelectedIndex(actorListModel.size() - 1);
        markDirty();
        setStatus("\u5df2\u65b0\u589e\u6f14\u54e1", true);
    }

    private void deleteSelectedActor() {
        int index = actorList.getSelectedIndex();
        if (index < 0) {
            setStatus("\u8acb\u5148\u9078\u64c7\u8981\u522a\u9664\u7684\u6f14\u54e1", false);
            return;
        }

        String actorName = actorListModel.get(index).name;
        int confirm = JOptionPane.showConfirmDialog(
                this,
                "\u78ba\u5b9a\u8981\u522a\u9664\u6f14\u54e1\u300c" + actorName + "\u300d\u55ce\uff1f",
                "\u522a\u9664\u6f14\u54e1",
                JOptionPane.YES_NO_OPTION);
        if (confirm != JOptionPane.YES_OPTION) {
            return;
        }

        actorListModel.remove(index);
        if (actorListModel.isEmpty()) {
            clearActorEditor();
        } else {
            actorList.setSelectedIndex(Math.min(index, actorListModel.size() - 1));
        }
        markDirty();
        setStatus("\u5df2\u522a\u9664\u6f14\u54e1", true);
    }

    private void addAsset() {
        ActorConfigData actor = actorList.getSelectedValue();
        if (actor == null) {
            setStatus("\u8acb\u5148\u9078\u64c7\u6f14\u54e1", false);
            return;
        }

        applyAssetEditorToSelected();
        AssetConfigData asset = AssetConfigData.createDefault();
        actor.assets.add(asset);
        refreshAssetList(actor);
        assetList.setSelectedIndex(actor.assets.size() - 1);
        markDirty();
        setStatus("\u5df2\u65b0\u589e\u7d20\u6750", true);
    }

    private void deleteSelectedAsset() {
        ActorConfigData actor = actorList.getSelectedValue();
        int index = assetList.getSelectedIndex();
        if (actor == null || index < 0 || index >= actor.assets.size()) {
            setStatus("\u8acb\u5148\u9078\u64c7\u8981\u522a\u9664\u7684\u7d20\u6750", false);
            return;
        }

        String assetName = actor.assets.get(index).displayName();
        int confirm = JOptionPane.showConfirmDialog(
                this,
                "\u78ba\u5b9a\u8981\u522a\u9664\u7d20\u6750\u300c" + assetName + "\u300d\u55ce\uff1f",
                "\u522a\u9664\u7d20\u6750",
                JOptionPane.YES_NO_OPTION);
        if (confirm != JOptionPane.YES_OPTION) {
            return;
        }

        actor.assets.remove(index);
        refreshAssetList(actor);
        if (!actor.assets.isEmpty()) {
            assetList.setSelectedIndex(Math.min(index, actor.assets.size() - 1));
        } else {
            clearAssetEditor();
        }
        updateAssetSummary(actor);
        markDirty();
        setStatus("\u5df2\u522a\u9664\u7d20\u6750", true);
    }

    private boolean saveJsonFile() {
        applyActorEditorToSelected();
        if (currentFile == null) {
            return saveJsonFileAs();
        }
        try {
            ActorConfigStore.save(currentFile, actorsFromModel());
            dirty = false;
            updateHeaderState();
            setStatus("\u5df2\u5132\u5b58\uff1a" + currentFile.getAbsolutePath(), true);
            return true;
        } catch (IOException exception) {
            setStatus("\u5132\u5b58\u5931\u6557\uff1a" + exception.getMessage(), false);
            return false;
        }
    }

    private boolean saveJsonFileAs() {
        applyActorEditorToSelected();
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("\u53e6\u5b58\u65b0\u6a94");
        chooser.setFileFilter(new FileNameExtensionFilter("JSON \u8a2d\u5b9a\u6a94 (*.json)", "json"));
        FileDialogMemory.prepare(chooser, currentFile);
        if (currentFile != null) {
            chooser.setSelectedFile(currentFile);
        }

        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
            return false;
        }

        File selected = chooser.getSelectedFile();
        if (!selected.getName().toLowerCase(Locale.ROOT).endsWith(".json")) {
            selected = new File(selected.getParentFile(), selected.getName() + ".json");
        }
        currentFile = selected;
        FileDialogMemory.remember(currentFile);
        return saveJsonFile();
    }

    private void showSelectedActor() {
        loadingActor = true;
        ActorConfigData actor = actorList.getSelectedValue();
        editingIndex = actorList.getSelectedIndex();

        if (actor == null) {
            clearActorEditor();
            loadingActor = false;
            return;
        }

        actorNameField.setText(actor.name);
        startKeywordsArea.setText(String.join("\n", actor.startKeywords));
        endKeywordsArea.setText(String.join("\n", actor.endKeywords));
        refreshAssetList(actor);
        updateAssetSummary(actor);

        if (!actor.assets.isEmpty()) {
            assetList.setSelectedIndex(0);
        } else {
            clearAssetEditor();
        }

        loadingActor = false;
    }

    private void showSelectedAsset() {
        loadingAsset = true;
        ActorConfigData actor = actorList.getSelectedValue();
        int index = assetList.getSelectedIndex();
        editingAssetIndex = index;

        if (actor == null || index < 0 || index >= actor.assets.size()) {
            clearAssetEditor();
            loadingAsset = false;
            return;
        }

        AssetConfigData asset = actor.assets.get(index);
        assetNameField.setText(asset.name);
        assetTypeComboBox.setSelectedIndex(clampAssetType(asset.type));
        assetPathField.setText(asset.path);
        assetTextArea.setText(asset.text);
        assetFontSizeField.setText(Integer.toString(asset.fontSize));
        assetFadeInField.setText(formatTime(asset.fadeIn));
        assetFadeOutField.setText(formatTime(asset.fadeOut));
        assetPlacementComboBox.setSelectedIndex(asset.randomInsert ? 6 : clampPlacement(asset.placement));
        updateAssetTypeFieldState();
        refreshPreview();
        loadingAsset = false;
    }

    private void refreshAssetList(ActorConfigData actor) {
        loadingAsset = true;
        assetListModel.clear();
        for (AssetConfigData asset : actor.assets) {
            assetListModel.addElement(asset);
        }
        loadingAsset = false;
    }

    private void updateAssetSummary(ActorConfigData actor) {
        assetSummaryLabel.setText("\u7d20\u6750\u6578\u91cf\uff1a" + actor.assetCount());
    }

    private void clearActorEditor() {
        loadingActor = true;
        editingIndex = -1;
        actorNameField.setText("");
        startKeywordsArea.setText("");
        endKeywordsArea.setText("");
        assetListModel.clear();
        assetSummaryLabel.setText("\u7d20\u6750\u6578\u91cf\uff1a0");
        clearAssetEditor();
        loadingActor = false;
    }

    private void clearAssetEditor() {
        loadingAsset = true;
        editingAssetIndex = -1;
        assetNameField.setText("");
        assetTypeComboBox.setSelectedIndex(0);
        assetPathField.setText("");
        assetTextArea.setText("");
        assetFontSizeField.setText("60");
        assetFadeInField.setText("0.0");
        assetFadeOutField.setText("0.0");
        assetPlacementComboBox.setSelectedIndex(1);
        updateAssetTypeFieldState();
        refreshPreview();
        loadingAsset = false;
    }

    private void applyActorEditorToSelected() {
        if (loadingActor || editingIndex < 0 || editingIndex >= actorListModel.size()) {
            return;
        }

        ActorConfigData actor = actorListModel.get(editingIndex);
        actor.name = safeText(actorNameField.getText(), "Untitled Actor");
        actor.startKeywords = splitLines(startKeywordsArea.getText());
        actor.endKeywords = splitLines(endKeywordsArea.getText());
        actorList.repaint();
        updateAssetSummary(actor);
    }

    private void applyAssetEditorToSelected() {
        if (loadingAsset) {
            return;
        }
        ActorConfigData actor = actorList.getSelectedValue();
        if (actor == null || editingAssetIndex < 0 || editingAssetIndex >= actor.assets.size()) {
            return;
        }

        AssetConfigData asset = actor.assets.get(editingAssetIndex);
        asset.name = safeText(assetNameField.getText(), "");
        asset.type = assetTypeComboBox.getSelectedIndex();
        asset.path = assetPathField.getText().trim();
        asset.text = assetTextArea.getText();
        asset.fontSize = parseInt(assetFontSizeField.getText(), 60);
        asset.fadeIn = parseFloat(assetFadeInField.getText(), 0.0f);
        asset.fadeOut = parseFloat(assetFadeOutField.getText(), 0.0f);
        int placementSelection = assetPlacementComboBox.getSelectedIndex();
        asset.randomInsert = placementSelection == 6;
        asset.placement = asset.randomInsert ? 1 : placementSelection;
        asset.startTime = -1.0f;
        asset.endTime = -1.0f;
        assetList.repaint();
        updateAssetSummary(actor);
        refreshPreview();
    }

    private void onEditorChanged() {
        if (!loadingActor) {
            applyActorEditorToSelected();
        }
        if (!loadingAsset) {
            applyAssetEditorToSelected();
        }
        if (!loadingActor && !loadingAsset) {
            markDirty();
        }
    }

    private void refreshPreview() {
        ActorConfigData actor = actorList.getSelectedValue();
        List<AssetConfigData> assets = actor == null ? new ArrayList<>() : actor.assets;
        assetPreviewPanel.setPreviewAssets(assets, assetList.getSelectedIndex());
    }

    private void moveSelectedAssetTo(int assetIndex, int x, int y) {
        ActorConfigData actor = actorList.getSelectedValue();
        if (actor == null || assetIndex < 0 || assetIndex >= actor.assets.size()) {
            return;
        }
        AssetConfigData asset = actor.assets.get(assetIndex);
        asset.x = x;
        asset.y = y;
        assetList.repaint();
        refreshPreview();
        markDirty();
    }

    private void centerSelectedAssetHorizontally() {
        centerSelectedAsset(true, false);
    }

    private void centerSelectedAssetVertically() {
        centerSelectedAsset(false, true);
    }

    private void centerSelectedAsset(boolean horizontal, boolean vertical) {
        ActorConfigData actor = actorList.getSelectedValue();
        int index = assetList.getSelectedIndex();
        if (actor == null || index < 0 || index >= actor.assets.size()) {
            return;
        }

        AssetConfigData asset = actor.assets.get(index);
        if (horizontal) {
            asset.x = 960;
        }
        if (vertical) {
            asset.y = 540;
        }
        assetList.repaint();
        refreshPreview();
        markDirty();
    }

    private void toggleAssetEnabledFromList(MouseEvent event) {
        int index = assetList.locationToIndex(event.getPoint());
        if (index < 0) {
            return;
        }
        Rectangle cellBounds = assetList.getCellBounds(index, index);
        if (cellBounds == null || event.getX() > cellBounds.x + 28) {
            return;
        }

        ActorConfigData actor = actorList.getSelectedValue();
        if (actor == null || index >= actor.assets.size()) {
            return;
        }

        AssetConfigData asset = actor.assets.get(index);
        asset.enabled = !asset.enabled;
        assetList.repaint(cellBounds);
        refreshPreview();
        markDirty();
        event.consume();
    }

    private void updateAssetTypeFieldState() {
        boolean textAsset = assetTypeComboBox.getSelectedIndex() == 1;
        assetTextLabel.setVisible(textAsset);
        if (assetTextScrollPane != null) {
            assetTextScrollPane.setVisible(textAsset);
        }
        assetFontSizeLabel.setVisible(textAsset);
        assetFontSizeField.setVisible(textAsset);
        revalidate();
        repaint();
    }

    private final class AssetListCellRenderer extends JCheckBox implements javax.swing.ListCellRenderer<AssetConfigData> {
        AssetListCellRenderer() {
            setOpaque(true);
            setFont(AppFonts.ui(java.awt.Font.PLAIN, 13));
        }

        @Override
        public Component getListCellRendererComponent(
                JList<? extends AssetConfigData> list,
                AssetConfigData value,
                int index,
                boolean isSelected,
                boolean cellHasFocus) {
            setText(value == null ? "" : value.displayName());
            setSelected(value != null && value.enabled);
            setBackground(isSelected ? list.getSelectionBackground() : CARD_BG);
            setForeground(isSelected ? list.getSelectionForeground() : TEXT);
            setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
            return this;
        }
    }

    private void markDirty() {
        dirty = true;
        updateHeaderState();
    }

    private void updateHeaderState() {
        String fileName = currentFile == null
                ? "\u672a\u547d\u540d\u8a2d\u5b9a\u6a94"
                : currentFile.getName();
        fileLabel.setText("\u76ee\u524d\u6a94\u6848\uff1a" + fileName);
        if (dirty) {
            saveStateLabel.setText("\u5132\u5b58\u72c0\u614b\uff1a\u5c1a\u672a\u5132\u5b58");
            saveStateLabel.setForeground(WARN);
        } else {
            saveStateLabel.setText("\u5132\u5b58\u72c0\u614b\uff1a\u5df2\u5132\u5b58");
            saveStateLabel.setForeground(OK);
        }
    }

    private boolean resolveUnsavedChanges(String actionLabel) {
        applyActorEditorToSelected();
        if (!dirty) {
            return true;
        }

        int choice = JOptionPane.showConfirmDialog(
                this,
                "\u76ee\u524d\u8a2d\u5b9a\u5c1a\u672a\u5132\u5b58\uff0c\u8981\u5148\u5132\u5b58\u518d" + actionLabel + "\u55ce\uff1f",
                "\u672a\u5132\u5b58\u7684\u8b8a\u66f4",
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

    private List<ActorConfigData> actorsFromModel() {
        List<ActorConfigData> actors = new ArrayList<>();
        for (int i = 0; i < actorListModel.size(); i++) {
            actors.add(actorListModel.get(i).copy());
        }
        return actors;
    }

    private void setStatus(String text, boolean ok) {
        statusLabel.setText(text);
        statusLabel.setForeground(ok ? OK : WARN);
    }

    private void decorateCard(JPanel panel, String title, int verticalPadding, int horizontalPadding) {
        panel.setOpaque(true);
        panel.setBackground(CARD_BG);
        panel.setBorder(createSectionBorder(title, verticalPadding, horizontalPadding));
    }

    private TitledBorder createSectionBorder(String title) {
        return createSectionBorder(title, 10, 12);
    }

    private TitledBorder createSectionBorder(String title, int verticalPadding, int horizontalPadding) {
        TitledBorder border = BorderFactory.createTitledBorder(
                BorderFactory.createCompoundBorder(
                        BorderFactory.createLineBorder(BORDER),
                        BorderFactory.createEmptyBorder(verticalPadding, horizontalPadding, verticalPadding, horizontalPadding)),
                title == null ? "" : title);
        border.setTitleFont(AppFonts.ui(java.awt.Font.BOLD, 13));
        border.setTitleColor(TITLE);
        return border;
    }

    private void styleScrollPane(JScrollPane scrollPane, boolean cardSurface) {
        scrollPane.setOpaque(true);
        scrollPane.getViewport().setOpaque(true);
        scrollPane.setBackground(cardSurface ? CARD_BG : PANEL_BG);
        scrollPane.getViewport().setBackground(cardSurface ? CARD_BG : PANEL_BG);
        scrollPane.setBorder(BorderFactory.createLineBorder(BORDER));
    }

    private void installWheelForwarding(Component component) {
        component.addMouseWheelListener(this::forwardWheelToBodyScrollPane);
        if (component instanceof Container) {
            for (Component child : ((Container) component).getComponents()) {
                installWheelForwarding(child);
            }
        }
    }

    private void forwardWheelToBodyScrollPane(MouseWheelEvent event) {
        if (bodyScrollPane == null || event.isConsumed()) {
            return;
        }
        Point point = SwingUtilities.convertPoint(event.getComponent(), event.getPoint(), bodyScrollPane);
        MouseWheelEvent forwarded = new MouseWheelEvent(
                bodyScrollPane,
                event.getID(),
                event.getWhen(),
                event.getModifiersEx(),
                point.x,
                point.y,
                point.x,
                point.y,
                event.getClickCount(),
                event.isPopupTrigger(),
                event.getScrollType(),
                event.getScrollAmount(),
                event.getWheelRotation(),
                event.getPreciseWheelRotation());
        bodyScrollPane.dispatchEvent(forwarded);
        event.consume();
    }

    private static String safeText(String value, String fallback) {
        String text = value == null ? "" : value.trim();
        return text.isEmpty() ? fallback : text;
    }

    private static List<String> splitLines(String text) {
        List<String> lines = new ArrayList<>();
        if (text == null) {
            return lines;
        }
        String[] parts = text.split("\\R");
        for (String part : parts) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                lines.add(trimmed);
            }
        }
        return lines;
    }

    private static int parseInt(String text, int fallback) {
        try {
            return Integer.parseInt(text.trim());
        } catch (Exception exception) {
            return fallback;
        }
    }

    private static float parseFloat(String text, float fallback) {
        try {
            return Float.parseFloat(text.trim());
        } catch (Exception exception) {
            return fallback;
        }
    }

    private static String formatTime(float value) {
        if (value == (long) value) {
            return String.format(Locale.ROOT, "%d.0", (long) value);
        }
        return String.format(Locale.ROOT, "%s", value);
    }

    private static int clampAssetType(int type) {
        if (type < 0 || type >= ASSET_TYPES.length) {
            return 0;
        }
        return type;
    }

    private static int clampPlacement(int placement) {
        if (placement < 0 || placement >= PLACEMENT_LABELS.length) {
            return 1;
        }
        return placement;
    }
}

class ResponsiveAssetPanel extends JPanel {
    private final int compactLayoutWidth;
    private final Component listPane;
    private final Component editorPane;
    private boolean compactLayout;

    ResponsiveAssetPanel(int compactLayoutWidth, Component listPane, Component editorPane) {
        super(new GridBagLayout());
        this.compactLayoutWidth = compactLayoutWidth;
        this.listPane = listPane;
        this.editorPane = editorPane;
        setOpaque(false);
        rebuildLayout(true);
    }

    @Override
    public void doLayout() {
        rebuildLayout(false);
        super.doLayout();
    }

    private void rebuildLayout(boolean force) {
        int width = getWidth();
        boolean shouldCompact = width > 0 && width < compactLayoutWidth;
        if (!force && shouldCompact == compactLayout) {
            return;
        }

        compactLayout = shouldCompact;
        removeAll();

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(6, 6, 6, 6);
        gbc.fill = GridBagConstraints.BOTH;
        gbc.gridx = 0;
        gbc.gridy = 0;

        if (compactLayout) {
            gbc.weightx = 1;
            gbc.weighty = 0.45;
            add(listPane, gbc);

            gbc.gridy = 1;
            gbc.weighty = 0.55;
            add(editorPane, gbc);
        } else {
            gbc.weightx = 0.34;
            gbc.weighty = 1;
            add(listPane, gbc);

            gbc.gridx = 1;
            gbc.weightx = 0.66;
            add(editorPane, gbc);
        }

        revalidate();
        repaint();
    }
}

class AssetPreviewPanel extends JPanel {
    private static final Color SURFACE = new Color(247, 242, 228);
    private static final Color FRAME = new Color(189, 171, 132);
    private static final Color GUIDE = new Color(213, 201, 173);
    private static final Color TEXT = new Color(78, 70, 56);
    private static final int SOURCE_WIDTH = 1920;
    private static final int SOURCE_HEIGHT = 1080;

    private List<AssetConfigData> assets = new ArrayList<>();
    private int selectedIndex = -1;
    private AssetMoveListener moveListener;
    private Rectangle selectedBounds;
    private Rectangle stageBounds;
    private boolean dragging;
    private int dragOffsetX;
    private int dragOffsetY;

    AssetPreviewPanel() {
        setOpaque(true);
        setBackground(SURFACE);
        MouseAdapter dragHandler = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent event) {
                beginDrag(event);
            }

            @Override
            public void mouseDragged(MouseEvent event) {
                dragSelectedAsset(event);
            }

            @Override
            public void mouseReleased(MouseEvent event) {
                dragging = false;
            }
        };
        addMouseListener(dragHandler);
        addMouseMotionListener(dragHandler);
    }

    void setMoveListener(AssetMoveListener moveListener) {
        this.moveListener = moveListener;
    }

    void setPreviewAssets(List<AssetConfigData> assets, int selectedIndex) {
        this.assets = assets == null ? new ArrayList<>() : assets;
        this.selectedIndex = selectedIndex;
        repaint();
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        Graphics2D g2 = (Graphics2D) graphics.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        int width = getWidth();
        int height = getHeight();
        int padding = 18;
        int titleHeight = 28;
        int availableWidth = Math.max(160, width - padding * 2);
        int availableHeight = Math.max(120, height - titleHeight - padding * 2);
        float canvasScale = Math.min(availableWidth / (float) SOURCE_WIDTH, availableHeight / (float) SOURCE_HEIGHT);
        int stageWidth = Math.max(160, Math.round(SOURCE_WIDTH * canvasScale));
        int stageHeight = Math.max(90, Math.round(SOURCE_HEIGHT * canvasScale));
        int stageX = (width - stageWidth) / 2;
        int stageY = titleHeight + Math.max(8, (availableHeight - stageHeight) / 2);
        stageBounds = new Rectangle(stageX, stageY, stageWidth, stageHeight);
        selectedBounds = null;

        g2.setColor(SURFACE);
        g2.fillRoundRect(stageX, stageY, stageWidth, stageHeight, 20, 20);
        g2.setColor(FRAME);
        g2.drawRoundRect(stageX, stageY, stageWidth, stageHeight, 20, 20);

        g2.setColor(TEXT);
        g2.setFont(AppFonts.ui(java.awt.Font.BOLD, 13));
        g2.drawString("\u6a21\u64ec\u756b\u5e03 1920 x 1080", stageX, 18);

        g2.setColor(GUIDE);
        g2.drawLine(stageX + stageWidth / 2, stageY + 10, stageX + stageWidth / 2, stageY + stageHeight - 10);
        g2.drawLine(stageX + 10, stageY + stageHeight / 2, stageX + stageWidth - 10, stageY + stageHeight / 2);

        for (int i = 0; i < assets.size(); i++) {
            AssetConfigData asset = assets.get(i);
            if (!asset.enabled) {
                continue;
            }

            float effectiveWidth = asset.width > 0 ? asset.width : SOURCE_WIDTH;
            float effectiveHeight = asset.height > 0 ? asset.height : SOURCE_HEIGHT;
            if (asset.type == 1 && effectiveHeight <= 0) {
                effectiveHeight = 100.0f;
            }
            if (asset.type == 0 && asset.placement != 3) {
                float fitRatio = Math.min(SOURCE_WIDTH / effectiveWidth, SOURCE_HEIGHT / effectiveHeight);
                effectiveWidth *= fitRatio;
                effectiveHeight *= fitRatio;
            }

            int previewWidth = Math.max(32, Math.round(effectiveWidth * canvasScale));
            int previewHeight = Math.max(24, Math.round(effectiveHeight * canvasScale));
            int anchorX = stageX + Math.round(asset.x * canvasScale);
            int anchorY = stageY + Math.round(asset.y * canvasScale);
            int x = anchorX - previewWidth / 2;
            int y = anchorY - previewHeight / 2;

            Color fillColor = asset.type == 1 ? new Color(123, 88, 52, 170) : new Color(87, 121, 91, 155);
            Color strokeColor = i == selectedIndex ? new Color(198, 86, 48) : new Color(90, 84, 71);

            g2.setColor(new Color(255, 214, 88, i == selectedIndex ? 60 : 30));
            g2.drawLine(stageX, anchorY, stageX + stageWidth, anchorY);
            g2.drawLine(anchorX, stageY, anchorX, stageY + stageHeight);

            g2.setColor(fillColor);
            g2.fillRoundRect(x, y, previewWidth, previewHeight, 16, 16);
            g2.setColor(strokeColor);
            g2.drawRoundRect(x, y, previewWidth, previewHeight, 16, 16);

            if (asset.type == 1) {
                int scaledFontSize = Math.max(12, Math.round(asset.fontSize * canvasScale));
                g2.setFont(AppFonts.ui(java.awt.Font.BOLD, scaledFontSize));
                FontMetrics metrics = g2.getFontMetrics();
                String text = asset.text == null || asset.text.trim().isEmpty() ? asset.displayName() : asset.text.trim();
                int textWidth = metrics.stringWidth(text);
                int textX = anchorX - textWidth / 2;
                int textY = anchorY + (metrics.getAscent() - metrics.getDescent()) / 2;
                g2.setColor(new Color(255, 255, 255, 235));
                g2.drawString(text, textX, textY);
            } else {
                g2.setColor(new Color(255, 255, 255, 230));
                g2.setFont(AppFonts.ui(java.awt.Font.BOLD, 12));
                String label = asset.displayName();
                if (label.length() > 18) {
                    label = label.substring(0, 18) + "...";
                }
                g2.drawString(label, x + 10, Math.min(y + 20, y + previewHeight - 8));
            }

            g2.setColor(new Color(198, 86, 48));
            g2.drawLine(anchorX - 8, anchorY, anchorX + 8, anchorY);
            g2.drawLine(anchorX, anchorY - 8, anchorX, anchorY + 8);
            if (i == selectedIndex) {
                selectedBounds = new Rectangle(x, y, previewWidth, previewHeight);
            }
        }

        if (assets.isEmpty()) {
            g2.setColor(TEXT);
            g2.setFont(AppFonts.ui(java.awt.Font.PLAIN, 13));
            g2.drawString("\u76ee\u524d\u6c92\u6709\u7d20\u6750", stageX + 16, stageY + 30);
        }

        g2.dispose();
    }

    private void beginDrag(MouseEvent event) {
        if (selectedBounds == null || selectedIndex < 0 || selectedIndex >= assets.size()) {
            return;
        }
        AssetConfigData asset = assets.get(selectedIndex);
        if (!asset.enabled || !selectedBounds.contains(event.getPoint())) {
            return;
        }
        dragging = true;
        dragOffsetX = event.getX() - selectedBounds.x;
        dragOffsetY = event.getY() - selectedBounds.y;
    }

    private void dragSelectedAsset(MouseEvent event) {
        if (!dragging || moveListener == null || selectedBounds == null || stageBounds == null
                || selectedIndex < 0 || selectedIndex >= assets.size()) {
            return;
        }

        float canvasScale = stageBounds.width / (float) SOURCE_WIDTH;
        int x = Math.round((event.getX() - stageBounds.x) / canvasScale);
        int y = Math.round((event.getY() - stageBounds.y) / canvasScale);
        x = Math.max(0, Math.min(SOURCE_WIDTH, x));
        y = Math.max(0, Math.min(SOURCE_HEIGHT, y));
        moveListener.onAssetMoved(selectedIndex, x, y);
    }

    interface AssetMoveListener {
        void onAssetMoved(int assetIndex, int x, int y);
    }
}

class ActorConfigData {
    String name;
    List<String> startKeywords = new ArrayList<>();
    List<String> endKeywords = new ArrayList<>();
    List<AssetConfigData> assets = new ArrayList<>();

    static ActorConfigData createDefault(String name) {
        ActorConfigData actor = new ActorConfigData();
        actor.name = name;
        actor.startKeywords.add("3");
        actor.startKeywords.add("2");
        actor.startKeywords.add("\u958b\u59cb");
        actor.startKeywords.add("\u5927\u5bb6\u597d");
        actor.endKeywords.add("\u63b0\u63b0");
        actor.endKeywords.add("\u518d\u898b");
        actor.endKeywords.add("Bye");
        actor.endKeywords.add("\u7d50\u675f");
        return actor;
    }

    int assetCount() {
        return assets.size();
    }

    ActorConfigData copy() {
        ActorConfigData actor = new ActorConfigData();
        actor.name = name;
        actor.startKeywords = new ArrayList<>(startKeywords);
        actor.endKeywords = new ArrayList<>(endKeywords);
        for (AssetConfigData asset : assets) {
            actor.assets.add(asset.copy());
        }
        return actor;
    }

    @Override
    public String toString() {
        return name == null || name.trim().isEmpty() ? "Untitled Actor" : name;
    }
}

class AssetConfigData {
    String name = "";
    String path = "";
    String text = "";
    int fontSize = 60;
    int type;
    int placement = 1;
    int x;
    int y;
    float fadeIn;
    float fadeOut;
    float overlapNext;
    int width;
    int height;
    boolean enabled = true;
    int layer;
    boolean randomInsert;
    float startTime = -1.0f;
    float endTime = -1.0f;

    static AssetConfigData createDefault() {
        AssetConfigData asset = new AssetConfigData();
        asset.name = "New Asset";
        return asset;
    }

    AssetConfigData copy() {
        AssetConfigData asset = new AssetConfigData();
        asset.name = name;
        asset.path = path;
        asset.text = text;
        asset.fontSize = fontSize;
        asset.type = type;
        asset.placement = placement;
        asset.x = x;
        asset.y = y;
        asset.fadeIn = fadeIn;
        asset.fadeOut = fadeOut;
        asset.overlapNext = overlapNext;
        asset.width = width;
        asset.height = height;
        asset.enabled = enabled;
        asset.layer = layer;
        asset.randomInsert = randomInsert;
        asset.startTime = startTime;
        asset.endTime = endTime;
        return asset;
    }

    String displayName() {
        return name == null || name.trim().isEmpty() ? "Untitled Asset" : name;
    }

    @Override
    public String toString() {
        String prefix = type == 1 ? "[T] " : "[M] ";
        return prefix + displayName();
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
            actor.name = JsonLite.readStringField(object, "name", "Untitled Actor");
            actor.startKeywords = JsonLite.readStringArrayField(object, "startKeywords");
            actor.endKeywords = JsonLite.readStringArrayField(object, "endKeywords");
            actor.assets = JsonLite.readAssetArrayField(object, "assets");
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
            json.append("    \"assets\": ").append(JsonLite.writeAssetArray(actor.assets)).append(",\n");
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

    static List<AssetConfigData> readAssetArrayField(String objectJson, String field) {
        String raw = readArrayFieldRaw(objectJson, field, "[]");
        List<String> objects = splitTopLevelObjects(raw);
        List<AssetConfigData> assets = new ArrayList<>();
        for (String object : objects) {
            AssetConfigData asset = new AssetConfigData();
            asset.name = readStringField(object, "name", "");
            asset.path = readStringField(object, "path", "");
            asset.text = readStringField(object, "text", "");
            asset.fontSize = readIntField(object, "fontSize", 60);
            asset.type = readIntField(object, "type", 0);
            asset.placement = readIntField(object, "placement", 1);
            asset.x = readIntField(object, "x", 0);
            asset.y = readIntField(object, "y", 0);
            asset.fadeIn = readFloatField(object, "fadeIn", 0.0f);
            asset.fadeOut = readFloatField(object, "fadeOut", 0.0f);
            asset.overlapNext = readFloatField(object, "overlapNext", 0.0f);
            asset.width = readIntField(object, "width", 0);
            asset.height = readIntField(object, "height", 0);
            asset.enabled = readBooleanField(object, "enabled", true);
            asset.layer = readIntField(object, "layer", 0);
            asset.randomInsert = readBooleanField(object, "randomInsert", false);
            asset.startTime = readFloatField(object, "startTime", -1.0f);
            asset.endTime = readFloatField(object, "endTime", -1.0f);
            assets.add(asset);
        }
        return assets;
    }

    static String writeAssetArray(List<AssetConfigData> assets) {
        StringBuilder json = new StringBuilder("[");
        for (int i = 0; i < assets.size(); i++) {
            AssetConfigData asset = assets.get(i);
            if (i > 0) {
                json.append(", ");
            }
            json.append("{");
            json.append("\"name\": \"").append(escape(asset.name)).append("\", ");
            json.append("\"path\": \"").append(escape(asset.path)).append("\", ");
            json.append("\"text\": \"").append(escape(asset.text)).append("\", ");
            json.append("\"fontSize\": ").append(asset.fontSize).append(", ");
            json.append("\"type\": ").append(asset.type).append(", ");
            json.append("\"placement\": ").append(asset.placement).append(", ");
            json.append("\"x\": ").append(asset.x).append(", ");
            json.append("\"y\": ").append(asset.y).append(", ");
            json.append("\"fadeIn\": ").append(writeFloat(asset.fadeIn)).append(", ");
            json.append("\"fadeOut\": ").append(writeFloat(asset.fadeOut)).append(", ");
            json.append("\"overlapNext\": ").append(writeFloat(asset.overlapNext)).append(", ");
            json.append("\"width\": ").append(asset.width).append(", ");
            json.append("\"height\": ").append(asset.height).append(", ");
            json.append("\"enabled\": ").append(asset.enabled).append(", ");
            json.append("\"layer\": ").append(asset.layer).append(", ");
            json.append("\"randomInsert\": ").append(asset.randomInsert).append(", ");
            json.append("\"startTime\": ").append(writeFloat(asset.startTime)).append(", ");
            json.append("\"endTime\": ").append(writeFloat(asset.endTime));
            json.append("}");
        }
        json.append("]");
        return json.toString();
    }

    static int readIntField(String objectJson, String field, int fallback) {
        String value = readPrimitiveField(objectJson, field);
        if (value == null) {
            return fallback;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException exception) {
            return fallback;
        }
    }

    static float readFloatField(String objectJson, String field, float fallback) {
        String value = readPrimitiveField(objectJson, field);
        if (value == null) {
            return fallback;
        }
        try {
            return Float.parseFloat(value);
        } catch (NumberFormatException exception) {
            return fallback;
        }
    }

    static boolean readBooleanField(String objectJson, String field, boolean fallback) {
        String value = readPrimitiveField(objectJson, field);
        if (value == null) {
            return fallback;
        }
        if ("true".equalsIgnoreCase(value)) {
            return true;
        }
        if ("false".equalsIgnoreCase(value)) {
            return false;
        }
        return fallback;
    }

    private static String readPrimitiveField(String objectJson, String field) {
        Pattern pattern = Pattern.compile("\"" + Pattern.quote(field) + "\"\\s*:\\s*(-?\\d+(?:\\.\\d+)?|true|false)");
        Matcher matcher = pattern.matcher(objectJson);
        return matcher.find() ? matcher.group(1) : null;
    }

    private static String writeFloat(float value) {
        if (value == (long) value) {
            return String.format(Locale.ROOT, "%d.0", (long) value);
        }
        return String.format(Locale.ROOT, "%s", value);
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
