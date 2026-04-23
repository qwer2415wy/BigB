import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.GradientPaint;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.RenderingHints;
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
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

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
    VideoWorkflowFrame() {
        super("影片自動化流程工具 - Java Ver1");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(980, 680));
        setLocationRelativeTo(null);

        GradientPanel root = new GradientPanel();
        root.setLayout(new BorderLayout(18, 18));
        root.setBorder(BorderFactory.createEmptyBorder(26, 30, 30, 30));

        root.add(createHeader(), BorderLayout.NORTH);
        root.add(createMainPanel(), BorderLayout.CENTER);
        root.add(createStatusPanel(), BorderLayout.SOUTH);

        setContentPane(root);
        pack();
    }

    private JPanel createHeader() {
        JPanel panel = transparentPanel(new BorderLayout(12, 8));

        JLabel title = new JLabel("影片自動化流程");
        title.setFont(AppFonts.display(Font.BOLD, 34));
        title.setForeground(new Color(248, 246, 235));

        JLabel subtitle = new JLabel("Java 重建工作區 - 先完成 UI，再逐步接回影片處理流程。");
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
        gbc.weightx = 0.58;
        gbc.weighty = 0.75;
        panel.add(createCard("3. 輸出設定", createOutputPanel()), gbc);

        gbc.gridx = 1;
        gbc.weightx = 0.42;
        panel.add(createCard("4. 執行紀錄", createLogPanel()), gbc);

        return panel;
    }

    // 導入輸入Class項目
    private JPanel createInputPanel() {
        return new InputMaterialPanel();
    }

    private JPanel createAutomationPanel() {
        JPanel panel = transparentPanel(new GridBagLayout());
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.anchor = GridBagConstraints.WEST;
        gbc.insets = new Insets(8, 4, 8, 4);

        panel.add(option("偵測倒數片段"), gbc);
        gbc.gridy = 1;
        panel.add(option("尋找 Bye Bye 結尾"), gbc);
        gbc.gridy = 2;
        panel.add(option("標準化音量"), gbc);
        gbc.gridy = 3;
        panel.add(option("可用時使用 NVIDIA NVENC"), gbc);

        JButton start = primaryButton("開始處理");
        gbc.gridy = 4;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1;
        gbc.insets = new Insets(22, 4, 4, 4);
        panel.add(start, gbc);

        return panel;
    }

    private JPanel createOutputPanel() {
        JPanel panel = transparentPanel(new GridBagLayout());
        GridBagConstraints gbc = formConstraints();

        addLabel(panel, "輸出資料夾", gbc, 0);
        addField(panel, ".\\exports", gbc, 0);

        addLabel(panel, "解析度", gbc, 1);
        addField(panel, "1920 x 1080", gbc, 1);

        addLabel(panel, "編碼格式", gbc, 2);
        addField(panel, "H.264 / h264_nvenc，可自動 fallback", gbc, 2);

        return panel;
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

    private GridBagConstraints formConstraints() {
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(7, 4, 7, 4);
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.anchor = GridBagConstraints.WEST;
        return gbc;
    }

    private void addLabel(JPanel panel, String text, GridBagConstraints gbc, int row) {
        JLabel label = new JLabel(text);
        label.setFont(AppFonts.ui(Font.BOLD, 13));
        label.setForeground(new Color(50, 63, 60));
        gbc.gridx = 0;
        gbc.gridy = row;
        gbc.weightx = 0;
        panel.add(label, gbc);
    }

    private void addField(JPanel panel, String text, GridBagConstraints gbc, int row) {
        JTextField field = new JTextField(text);
        field.setFont(AppFonts.ui(Font.PLAIN, 13));
        gbc.gridx = 1;
        gbc.gridy = row;
        gbc.weightx = 1;
        panel.add(field, gbc);
    }

    private JCheckBox option(String text) {
        JCheckBox checkBox = new JCheckBox(text, true);
        checkBox.setOpaque(false);
        checkBox.setFont(AppFonts.ui(Font.PLAIN, 14));
        checkBox.setForeground(new Color(43, 58, 54));
        return checkBox;
    }

    private JButton primaryButton(String text) {
        return coffeeButton(text);
    }

    private JButton secondaryButton(String text) {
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
