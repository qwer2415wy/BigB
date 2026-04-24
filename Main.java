import java.awt.BorderLayout;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.GradientPaint;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Image;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Adjustable;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.Scrollable;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.plaf.basic.BasicScrollBarUI;

public class Main {
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (Exception ignored) {
                // 如果系統外觀不可用，Swing 預設外觀也可以正常顯示。
            }

            AppFonts.configureDefaults();

            VideoWorkflowFrame frame = new VideoWorkflowFrame();
            frame.setVisible(true);
        });
    }
}

class VideoWorkflowFrame extends JFrame {
    private static final int COMPACT_LAYOUT_WIDTH = 1180;
    private final InputMaterialPanel inputMaterialPanel = new InputMaterialPanel();
    private final JPanel inputCard = createCard("1. 輸入設定", createInputPanel());
    private final JPanel automationCard = createCard("2. 自動化設定", createAutomationPanel());
    private final JPanel logCard = createCard("3. 日誌", createLogPanel());
    private JButton startButton;

    VideoWorkflowFrame() {
        super("影片自動化流程工具 - Ver1.1");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(760, 560));
        setIconImage(AppIconFactory.createAppIconImage(256));
        setLocationRelativeTo(null);

        GradientPanel root = new GradientPanel();
        root.setLayout(new BorderLayout(18, 18));
        root.setBorder(BorderFactory.createEmptyBorder(26, 30, 30, 30));

        root.add(createHeader(), BorderLayout.NORTH);
        root.add(createMainScrollPane(), BorderLayout.CENTER);
        root.add(createStatusPanel(), BorderLayout.SOUTH);

        setContentPane(root);
        pack();
        fitWindowToScreen();
    }

    private JPanel createHeader() {
        JPanel panel = transparentPanel(new BorderLayout(12, 8));

        JLabel title = new JLabel("影片自動化流程");
        title.setFont(AppFonts.display(Font.BOLD, 34));
        title.setForeground(new Color(248, 246, 235));

        JLabel subtitle = new JLabel("版權：SunOfficial.TOP 2026 | 聯絡：contact@sunofficial.top");
        subtitle.setFont(AppFonts.ui(Font.PLAIN, 15));
        subtitle.setForeground(new Color(224, 220, 200));

        panel.add(title, BorderLayout.NORTH);
        panel.add(subtitle, BorderLayout.SOUTH);
        return panel;
    }

    private JPanel createMainPanel() {
        JPanel panel = transparentPanel(new GridBagLayout());
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(8, 8, 8, 8);
        gbc.fill = GridBagConstraints.BOTH;

        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.weightx = 0.58;
        gbc.weighty = 1;
        panel.add(createCard("1. 輸入素材", createInputPanel()), gbc);

        gbc.gridx = 1;
        gbc.weightx = 0.42;
        panel.add(createCard("2. 自動化設定", createAutomationPanel()), gbc);

        gbc.gridx = 0;
        gbc.gridy = 1;
        gbc.gridwidth = 2;
        gbc.weightx = 1;
        gbc.weighty = 0.75;
        panel.add(createCard("3. 執行紀錄", createLogPanel()), gbc);

        return panel;
    }

    // 導入輸入Class項目
    private JScrollPane createMainScrollPane() {
        ResponsiveMainPanel panel = new ResponsiveMainPanel(
                COMPACT_LAYOUT_WIDTH,
                inputCard,
                automationCard,
                logCard);
        JScrollPane scrollPane = new JScrollPane(panel);
        scrollPane.setBorder(BorderFactory.createEmptyBorder());
        scrollPane.setOpaque(false);
        scrollPane.getViewport().setOpaque(false);
        scrollPane.getVerticalScrollBar().setUnitIncrement(18);
        scrollPane.getHorizontalScrollBar().setUnitIncrement(18);
        styleScrollPane(scrollPane);
        return scrollPane;
    }

    private JPanel createInputPanel() {
        return inputMaterialPanel;
    }

    private JPanel createAutomationPanel() {
        JPanel panel = transparentPanel(new GridBagLayout());
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.anchor = GridBagConstraints.WEST;
        gbc.insets = new Insets(2, 4, 8, 4);

        panel.add(option("偵測倒數片段"), gbc);
        gbc.gridy = 1;
        panel.add(option("尋找 Bye Bye 結尾"), gbc);
        gbc.gridy = 2;
        panel.add(option("標準化音量"), gbc);
        gbc.gridy = 3;
        panel.add(option("可用時使用 NVIDIA NVENC"), gbc);

        startButton = primaryButton("開始處理");
        startButton.setEnabled(false);
        inputMaterialPanel.setReadinessChangeListener(this::syncStartButtonState);
        gbc.gridy = 4;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1;
        gbc.insets = new Insets(22, 4, 4, 4);
        panel.add(startButton, gbc);

        return panel;
    }

    private void syncStartButtonState() {
        if (startButton != null) {
            startButton.setEnabled(inputMaterialPanel.isReadyForProcessing());
        }
    }

    private JScrollPane createLogPanel() {
        JTextArea log = new JTextArea();
        log.setEditable(false);
        log.setLineWrap(true);
        log.setWrapStyleWord(true);
        log.setText("就緒。\nJava UI 骨架已建立。\n下一步：把按鈕接到實際的影片處理服務。");
        log.setFont(AppFonts.mono(Font.PLAIN, 13));
        log.setForeground(new Color(236, 236, 224));
        log.setBackground(new Color(22, 31, 33));
        log.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

        JScrollPane scrollPane = new JScrollPane(log);
        scrollPane.setBorder(BorderFactory.createLineBorder(new Color(69, 85, 80)));
        styleScrollPane(scrollPane);
        return scrollPane;
    }

    private JPanel createStatusPanel() {
        JPanel panel = transparentPanel(new BorderLayout(16, 0));
        JLabel status = new JLabel("狀態：等待輸入");
        status.setForeground(new Color(236, 232, 214));
        status.setFont(AppFonts.ui(Font.BOLD, 13));

        JProgressBar progressBar = new JProgressBar();
        progressBar.setStringPainted(true);
        progressBar.setString("0%");
        progressBar.setValue(0);

        panel.add(status, BorderLayout.WEST);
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

        JLabel label = new JLabel(title);
        label.setFont(AppFonts.display(Font.BOLD, 20));
        label.setForeground(new Color(43, 58, 54));

        card.add(label, BorderLayout.NORTH);
        card.add(content, BorderLayout.CENTER);
        return card;
    }

    private JCheckBox option(String text) {
        return new HandwrittenCheckBox(text, true);
    }

    private JButton primaryButton(String text) {
        return coffeeButton(text);
    }

    private JButton coffeeButton(String text) {
        JButton button = new CoffeeButton(text);
        button.setFont(AppFonts.ui(Font.BOLD, 13));
        button.setForeground(Color.WHITE);
        button.setBackground(new Color(70, 42, 27));
        button.setBorder(BorderFactory.createEmptyBorder(8, 16, 8, 16));
        button.setFocusPainted(false);
        return button;
    }

    private JPanel transparentPanel(java.awt.LayoutManager layout) {
        JPanel panel = new JPanel(layout);
        panel.setOpaque(false);
        return panel;
    }

    private void styleScrollPane(JScrollPane scrollPane) {
        scrollPane.getVerticalScrollBar().setOpaque(false);
        scrollPane.getHorizontalScrollBar().setOpaque(false);
        scrollPane.getVerticalScrollBar().setUI(new MinimalScrollBarUI());
        scrollPane.getHorizontalScrollBar().setUI(new MinimalScrollBarUI());
    }

    private void fitWindowToScreen() {
        Rectangle bounds = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        Dimension minimum = getMinimumSize();
        Dimension packed = getSize();

        int maxWidth = Math.max(minimum.width, Math.min(bounds.width - 48, (int) Math.round(bounds.width * 0.9)));
        int maxHeight = Math.max(minimum.height, Math.min(bounds.height - 40, (int) Math.round(bounds.height * 0.84)));

        int targetWidth = Math.min(Math.max(packed.width, minimum.width), maxWidth);
        int targetHeight = Math.min(Math.max(packed.height, minimum.height), maxHeight);

        setSize(targetWidth, targetHeight);
        setLocation(
                bounds.x + Math.max((bounds.width - targetWidth) / 2, 0),
                bounds.y + Math.max((bounds.height - targetHeight) / 2, 0));
    }
}

class ResponsiveMainPanel extends JPanel implements Scrollable {
    private final int compactLayoutWidth;
    private final Component inputCard;
    private final Component automationCard;
    private final Component logCard;
    private boolean compactLayout;

    ResponsiveMainPanel(int compactLayoutWidth, Component inputCard, Component automationCard, Component logCard) {
        super(new GridBagLayout());
        this.compactLayoutWidth = compactLayoutWidth;
        this.inputCard = inputCard;
        this.automationCard = automationCard;
        this.logCard = logCard;
        setOpaque(false);
        rebuildLayout(true);
    }

    @Override
    public void doLayout() {
        rebuildLayout(false);
        super.doLayout();
    }

    @Override
    public Dimension getPreferredScrollableViewportSize() {
        return getPreferredSize();
    }

    @Override
    public int getScrollableUnitIncrement(java.awt.Rectangle visibleRect, int orientation, int direction) {
        return 24;
    }

    @Override
    public int getScrollableBlockIncrement(java.awt.Rectangle visibleRect, int orientation, int direction) {
        return Math.max(visibleRect.height - 48, 48);
    }

    @Override
    public boolean getScrollableTracksViewportWidth() {
        return true;
    }

    @Override
    public boolean getScrollableTracksViewportHeight() {
        return false;
    }

    private void rebuildLayout(boolean force) {
        int availableWidth = getWidth();
        boolean shouldCompact = availableWidth > 0 && availableWidth < compactLayoutWidth;
        if (!force && shouldCompact == compactLayout) {
            return;
        }

        compactLayout = shouldCompact;
        removeAll();

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(8, 8, 8, 8);
        gbc.fill = GridBagConstraints.BOTH;
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.weightx = 1;
        gbc.weighty = 0;

        if (compactLayout) {
            add(inputCard, gbc);

            gbc.gridy = 1;
            add(automationCard, gbc);

            gbc.gridy = 2;
            gbc.weighty = 1;
            add(logCard, gbc);
        } else {
            gbc.weightx = 0.58;
            gbc.weighty = 1;
            add(inputCard, gbc);

            gbc.gridx = 1;
            gbc.weightx = 0.42;
            add(automationCard, gbc);

            gbc.gridx = 0;
            gbc.gridy = 1;
            gbc.gridwidth = 2;
            gbc.weightx = 1;
            gbc.weighty = 0.75;
            add(logCard, gbc);
        }

        revalidate();
        repaint();
    }
}

class MinimalScrollBarUI extends BasicScrollBarUI {
    private static final Dimension ZERO_BUTTON_SIZE = new Dimension(0, 0);
    private static final Color THUMB = new Color(109, 84, 64, 170);
    private static final Color THUMB_HOVER = new Color(129, 99, 74, 210);
    private static final Color TRACK = new Color(255, 248, 233, 70);

    @Override
    protected JButton createDecreaseButton(int orientation) {
        return createZeroButton();
    }

    @Override
    protected JButton createIncreaseButton(int orientation) {
        return createZeroButton();
    }

    @Override
    protected void paintTrack(Graphics graphics, javax.swing.JComponent component, Rectangle trackBounds) {
        Graphics2D g2 = (Graphics2D) graphics.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setColor(TRACK);
        g2.fillRoundRect(trackBounds.x, trackBounds.y, trackBounds.width, trackBounds.height, 10, 10);
        g2.dispose();
    }

    @Override
    protected void paintThumb(Graphics graphics, javax.swing.JComponent component, Rectangle thumbBounds) {
        if (thumbBounds.isEmpty() || !scrollbar.isEnabled()) {
            return;
        }

        Graphics2D g2 = (Graphics2D) graphics.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setColor(isThumbRollover() ? THUMB_HOVER : THUMB);

        int inset = 2;
        int arc = 10;
        if (scrollbar.getOrientation() == Adjustable.VERTICAL) {
            g2.fillRoundRect(
                    thumbBounds.x + inset,
                    thumbBounds.y + inset,
                    Math.max(thumbBounds.width - inset * 2, 6),
                    Math.max(thumbBounds.height - inset * 2, 18),
                    arc,
                    arc);
        } else {
            g2.fillRoundRect(
                    thumbBounds.x + inset,
                    thumbBounds.y + inset,
                    Math.max(thumbBounds.width - inset * 2, 18),
                    Math.max(thumbBounds.height - inset * 2, 6),
                    arc,
                    arc);
        }
        g2.dispose();
    }

    private JButton createZeroButton() {
        JButton button = new JButton();
        button.setPreferredSize(ZERO_BUTTON_SIZE);
        button.setMinimumSize(ZERO_BUTTON_SIZE);
        button.setMaximumSize(ZERO_BUTTON_SIZE);
        button.setOpaque(false);
        button.setFocusable(false);
        button.setBorder(BorderFactory.createEmptyBorder());
        return button;
    }
}

class CoffeeButton extends JButton {
    private static final Color NORMAL = new Color(70, 42, 27);
    private static final Color HOVER = new Color(91, 56, 36);
    private static final Color PRESSED = new Color(48, 29, 19);

    CoffeeButton(String text) {
        super(text);
        setContentAreaFilled(false);
        setBorderPainted(false);
        setOpaque(false);
        setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        Graphics2D g2 = (Graphics2D) graphics.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        Color fill = NORMAL;
        if (getModel().isPressed()) {
            fill = PRESSED;
        } else if (getModel().isRollover()) {
            fill = HOVER;
        }

        g2.setColor(fill);
        g2.fillRoundRect(0, 0, getWidth(), getHeight(), 10, 10);
        g2.dispose();

        super.paintComponent(graphics);
    }
}

class HandwrittenCheckBox extends JCheckBox {
    private static final int BOX_SIZE = 18;

    HandwrittenCheckBox(String text, boolean selected) {
        super(text, selected);
        setOpaque(false);
        setFocusPainted(false);
        setBorderPainted(false);
        setContentAreaFilled(false);
        setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        setFont(AppFonts.display(Font.PLAIN, 16));
        setForeground(new Color(62, 44, 34));
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        Graphics2D g2 = (Graphics2D) graphics.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        int boxX = 2;
        int boxY = (getHeight() - BOX_SIZE) / 2;
        Color strokeColor = getModel().isRollover() ? new Color(101, 64, 44) : new Color(78, 52, 38);

        g2.setColor(new Color(252, 247, 232, 210));
        g2.fillRoundRect(boxX, boxY, BOX_SIZE, BOX_SIZE, 6, 6);

        g2.setColor(strokeColor);
        g2.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g2.drawRoundRect(boxX, boxY + 1, BOX_SIZE - 2, BOX_SIZE - 2, 6, 6);
        g2.drawRoundRect(boxX + 1, boxY, BOX_SIZE - 3, BOX_SIZE - 3, 5, 5);

        if (isSelected()) {
            g2.setStroke(new BasicStroke(2.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.drawLine(boxX + 4, boxY + 10, boxX + 8, boxY + 14);
            g2.drawLine(boxX + 8, boxY + 14, boxX + 15, boxY + 5);
            g2.drawLine(boxX + 4, boxY + 11, boxX + 8, boxY + 15);
            g2.drawLine(boxX + 8, boxY + 15, boxX + 14, boxY + 6);
        }

        FontMetrics metrics = g2.getFontMetrics(getFont());
        int textX = boxX + BOX_SIZE + 10;
        int textY = (getHeight() - metrics.getHeight()) / 2 + metrics.getAscent();
        g2.setFont(getFont());
        g2.setColor(isEnabled() ? getForeground() : new Color(120, 108, 97));
        g2.drawString(getText(), textX, textY);
        g2.dispose();
    }

    @Override
    public Dimension getPreferredSize() {
        FontMetrics metrics = getFontMetrics(getFont());
        int width = BOX_SIZE + 16 + metrics.stringWidth(getText());
        int height = Math.max(BOX_SIZE + 6, metrics.getHeight() + 6);
        return new Dimension(width, height);
    }
}

class AppFonts {
    private static final String UI_FONT = pickFont(
            "Microsoft JhengHei UI",
            "Microsoft JhengHei",
            "Noto Sans CJK TC",
            "Noto Sans TC",
            "PMingLiU",
            "Dialog");
    private static final String DISPLAY_FONT = pickFont(
            "Microsoft JhengHei UI",
            "Microsoft JhengHei",
            "Noto Serif CJK TC",
            "Noto Sans CJK TC",
            "Dialog");
    private static final String MONO_FONT = pickFont(
            "Cascadia Mono",
            "Microsoft JhengHei UI",
            "Microsoft JhengHei",
            "Noto Sans Mono CJK TC",
            "Monospaced");

    static void configureDefaults() {
        Font base = ui(Font.PLAIN, 13);
        String[] keys = {
                "Button.font",
                "CheckBox.font",
                "Label.font",
                "ProgressBar.font",
                "ScrollPane.font",
                "TextArea.font",
                "TextField.font"
        };
        for (String key : keys) {
            UIManager.put(key, base);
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
        UIManager.put("FileChooser.listViewButtonToolTipText", "清單");
        UIManager.put("FileChooser.detailsViewButtonToolTipText", "詳細資料");
        }

    static Font ui(int style, int size) {
        return new Font(UI_FONT, style, size);
    }

    static Font display(int style, int size) {
        return new Font(DISPLAY_FONT, style, size);
    }

    static Font mono(int style, int size) {
        return new Font(MONO_FONT, style, size);
    }

    private static String pickFont(String... candidates) {
        Set<String> availableFonts = new HashSet<>(
                Arrays.asList(GraphicsEnvironment
                        .getLocalGraphicsEnvironment()
                        .getAvailableFontFamilyNames()));

        for (String candidate : candidates) {
            if (availableFonts.contains(candidate)) {
                return candidate;
            }
        }

        return "Dialog";
    }
}

class GradientPanel extends JPanel {
    @Override
    protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        Graphics2D g2 = (Graphics2D) graphics.create();
        g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        GradientPaint paint = new GradientPaint(
                0, 0, new Color(29, 50, 52),
                getWidth(), getHeight(), new Color(111, 70, 42));
        g2.setPaint(paint);
        g2.fillRect(0, 0, getWidth(), getHeight());
        g2.dispose();
    }
}

class AppIconFactory {
    static Image createAppIconImage(int size) {
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = image.createGraphics();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);

        g2.setPaint(new GradientPaint(
                0, 0, new Color(33, 56, 58),
                size, size, new Color(116, 72, 43)));

        float corner = size * 0.26f;
        g2.fill(new RoundRectangle2D.Float(0, 0, size, size, corner, corner));

        g2.setColor(new Color(255, 248, 231, 230));
        int triangleWidth = Math.round(size * 0.33f);
        int triangleHeight = Math.round(size * 0.4f);
        int centerX = Math.round(size * 0.53f);
        int centerY = size / 2;
        int[] xPoints = {
                centerX - triangleWidth / 2,
                centerX - triangleWidth / 2,
                centerX + triangleWidth / 2
        };
        int[] yPoints = {
                centerY - triangleHeight / 2,
                centerY + triangleHeight / 2,
                centerY
        };
        g2.fillPolygon(xPoints, yPoints, 3);

        g2.setColor(new Color(255, 255, 255, 75));
        g2.setStroke(new BasicStroke(Math.max(2f, size * 0.03f)));
        g2.draw(new RoundRectangle2D.Float(
                size * 0.07f,
                size * 0.07f,
                size * 0.86f,
                size * 0.86f,
                corner * 0.9f,
                corner * 0.9f));

        g2.dispose();
        return image;
    }
}
