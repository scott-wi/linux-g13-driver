package com.booker.g13;

import java.awt.*;
import java.awt.event.*;
import java.awt.image.BufferedImage;
import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.plaf.basic.BasicSliderUI;

/** Opaque RGB colors for the G13 backlight. Edits stay local until Apply. */
final class ScreenColorPicker extends JPanel {
    private final Wheel wheel = new Wheel();
    private final JSlider brightness = new JSlider(0, 255);
    private final JLabel percent = new JLabel("100%", SwingConstants.TRAILING);
    private final JTextField hex = new JTextField(9);
    private final JTextField rgb = new JTextField(13);
    private final JLabel preview = new JLabel();
    private final JLabel error = new JLabel();
    private final JButton apply = new EditorButton("Apply color", null);
    private final Color original;
    private Color selected;
    private float hue, saturation;
    private boolean updating;

    static Color showDialog(Component owner, String title, Color current) {
        JDialog dialog = new JDialog(SwingUtilities.getWindowAncestor(owner), title, Dialog.ModalityType.APPLICATION_MODAL);
        ScreenColorPicker picker = new ScreenColorPicker(current);
        Color[] result = {null};
        picker.apply.addActionListener(event -> {
            result[0] = picker.selection();
            dialog.dispose();
        });
        dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        dialog.setContentPane(picker);
        dialog.getRootPane().setDefaultButton(picker.apply);
        dialog.pack();
        dialog.setResizable(false);
        dialog.setLocationRelativeTo(owner);
        dialog.setVisible(true);
        return result[0];
    }

    ScreenColorPicker(Color current) {
        super(new BorderLayout(24, 18));
        original = current;
        setBorder(BorderFactory.createEmptyBorder(20, 22, 16, 22));
        add(wheel, BorderLayout.CENTER);

        JPanel details = new JPanel();
        details.setLayout(new BoxLayout(details, BoxLayout.Y_AXIS));
        JPanel comparison = new JPanel(new GridLayout(1, 2, 8, 0));
        JLabel before = new JLabel();
        before.setIcon(new Swatch(current, 104, 56));
        before.getAccessibleContext().setAccessibleName(current == null ? "No current color" : "Current " + hex(current));
        comparison.add(field("Current", before));
        comparison.add(field("New", preview));
        details.add(comparison);
        details.add(Box.createVerticalStrut(16));
        details.add(field("Hex", hex));
        details.add(Box.createVerticalStrut(12));
        details.add(field("RGB", rgb));
        details.add(Box.createVerticalStrut(14));
        details.add(brightnessControl());
        add(details, BorderLayout.LINE_END);

        JPanel footer = new JPanel(new BorderLayout());
        footer.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, UIManager.getColor("Separator.foreground")),
                BorderFactory.createEmptyBorder(12, 0, 0, 0)));
        JButton reset = new EditorButton("Reset", null);
        reset.addActionListener(event -> reset());
        footer.add(reset, BorderLayout.LINE_START);
        error.setForeground(UiTheme.warning());
        error.setHorizontalAlignment(SwingConstants.CENTER);
        footer.add(error, BorderLayout.CENTER);
        JPanel buttons = new JPanel(new GridLayout(1, 2, 8, 0));
        JButton cancel = new EditorButton("Cancel", null);
        cancel.addActionListener(event -> SwingUtilities.getWindowAncestor(this).dispose());
        registerKeyboardAction(event -> cancel.doClick(), KeyStroke.getKeyStroke("ESCAPE"), WHEN_IN_FOCUSED_WINDOW);
        apply.setForeground(UiTheme.isDark() ? new Color(0x101B2C) : Color.WHITE);
        apply.setFont(apply.getFont().deriveFont(Font.BOLD));
        buttons.add(cancel);
        buttons.add(apply);
        footer.add(buttons, BorderLayout.LINE_END);
        add(footer, BorderLayout.SOUTH);

        hex.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 15));
        watch(hex, "Use six hex digits, e.g. #FF8030");
        watch(rgb, "Use three values from 0 to 255");
        reset();
    }

    private JPanel field(String title, JComponent control) {
        JPanel panel = new JPanel(new BorderLayout(0, 5));
        JLabel label = new JLabel(title);
        label.setForeground(UiTheme.muted());
        label.setLabelFor(control);
        panel.add(label, BorderLayout.NORTH);
        panel.add(control);
        return panel;
    }

    private JPanel brightnessControl() {
        brightness.getAccessibleContext().setAccessibleName("Brightness");
        brightness.setUI(new BasicSliderUI(brightness) {
            @Override public void paintTrack(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                int x = xPositionForValue(0), end = xPositionForValue(255);
                int y = trackRect.y + trackRect.height / 2;
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setPaint(new GradientPaint(x, y, Color.BLACK, end, y, Color.getHSBColor(hue, saturation, 1)));
                g.fillRoundRect(Math.min(x, end) - 4, y - 5, Math.abs(end - x) + 8, 10, 10, 10);
                g.setColor(UIManager.getColor("Separator.foreground"));
                g.drawRoundRect(Math.min(x, end) - 4, y - 5, Math.abs(end - x) + 8, 10, 10, 10);
                g.dispose();
            }
            @Override protected Dimension getThumbSize() { return new Dimension(20, 24); }
            @Override public void paintThumb(Graphics g) {
                marker(g, thumbRect.x + thumbRect.width / 2, thumbRect.y + thumbRect.height / 2, selected);
            }
        });
        brightness.setOpaque(false);
        brightness.addChangeListener(event -> {
            if (!updating) showColor(Color.getHSBColor(hue, saturation, brightness.getValue() / 255f), null);
        });
        JPanel control = new JPanel(new BorderLayout(0, 5));
        percent.setPreferredSize(percent.getPreferredSize());
        JLabel label = new JLabel("Brightness");
        label.setForeground(UiTheme.muted());
        label.setLabelFor(brightness);
        control.add(label, BorderLayout.LINE_START);
        control.add(percent, BorderLayout.LINE_END);
        control.add(brightness, BorderLayout.SOUTH);
        return control;
    }

    private void watch(JTextField input, String hint) {
        EditorStyle.field(input);
        input.setToolTipText(hint);
        input.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { changed(); }
            public void removeUpdate(DocumentEvent e) { changed(); }
            public void changedUpdate(DocumentEvent e) { changed(); }
            private void changed() {
                if (updating) return;
                String text = input.getText().strip();
                Color color = input == rgb ? parse(text) : parseHex(text);
                if (color != null) {
                    select(color, input);
                } else {
                    input.setForeground(UiTheme.warning());
                    error.setText(hint);
                    apply.setEnabled(false);
                }
            }
        });
        input.addActionListener(event -> {
            if (apply.isEnabled()) apply.doClick();
            else input.selectAll();
        });
    }

    private static Color parseHex(String text) {
        String digits = text.startsWith("#") ? text.substring(1) : text;
        return digits.matches("[0-9a-fA-F]{6}") ? new Color(Integer.parseInt(digits, 16)) : null;
    }

    void reset() {
        hue = 0;
        select(original == null ? Color.RED : original, null);
    }

    private void select(Color color, JTextField source) {
        float[] hsb = Color.RGBtoHSB(color.getRed(), color.getGreen(), color.getBlue(), null);
        if (hsb[1] > 0) hue = hsb[0];
        saturation = hsb[1];
        showColor(color, source);
    }

    private void showColor(Color color, JTextField source) {
        updating = true;
        try {
            selected = color;
            int value = Math.max(color.getRed(), Math.max(color.getGreen(), color.getBlue()));
            brightness.setValue(value);
            percent.setText(Math.round(value * 100f / 255) + "%");
            preview.setIcon(new Swatch(color, 104, 56));
            preview.getAccessibleContext().setAccessibleName("New " + hex(color));
            if (source != hex) hex.setText(hex(color));
            if (source != rgb) rgb.setText(rgb(color));
            hex.setForeground(UIManager.getColor("TextField.foreground"));
            rgb.setForeground(UIManager.getColor("TextField.foreground"));
            error.setText("");
            apply.setEnabled(true);
            brightness.repaint();
            wheel.repaint();
        } finally { updating = false; }
    }

    Color selection() { return apply.isEnabled() ? selected : null; }

    static String hex(Color color) { return String.format("#%06X", color.getRGB() & 0xffffff); }

    static String rgb(Color color) { return color.getRed() + "," + color.getGreen() + "," + color.getBlue(); }

    static Color parse(String value) {
        if (value == null) return null;
        String[] rgb = value.split(",", -1);
        if (rgb.length != 3) return null;
        try {
            return new Color(Integer.parseInt(rgb[0].strip()), Integer.parseInt(rgb[1].strip()), Integer.parseInt(rgb[2].strip()));
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    record Swatch(Color color, int width, int height) implements Icon {
        Swatch(Color color) { this(color, 18, 18); }
        public int getIconWidth() { return width; }
        public int getIconHeight() { return height; }
        public void paintIcon(Component owner, Graphics graphics, int x, int y) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int arc = Math.min(16, width / 2);
            if (color != null) {
                g.setColor(color);
                g.fillRoundRect(x, y, width - 1, height - 1, arc, arc);
            } else {
                g.setColor(UiTheme.muted());
                g.drawLine(x + 2, y + height - 3, x + width - 3, y + 2);
            }
            g.setColor(new Color(UiTheme.isDark() ? 0x66ffffff : 0x55000000, true));
            g.drawRoundRect(x, y, width - 1, height - 1, arc, arc);
            g.dispose();
        }
    }

    private static void marker(Graphics graphics, int x, int y, Color color) {
        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(0x99000000, true));
        g.fillOval(x - 10, y - 10, 20, 20);
        g.setColor(Color.WHITE);
        g.fillOval(x - 9, y - 9, 18, 18);
        g.setColor(color);
        g.fillOval(x - 6, y - 6, 12, 12);
        g.dispose();
    }

    private final class Wheel extends JPanel {
        private BufferedImage disk;
        private static final int INSET = 15;

        Wheel() {
            setPreferredSize(new Dimension(302, 302));
            setFocusable(true);
            setCursor(Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR));
            getAccessibleContext().setAccessibleName("Color wheel");
            getAccessibleContext().setAccessibleDescription("Left and right change hue. Up and down change saturation.");
            addFocusListener(new FocusAdapter() {
                @Override public void focusGained(FocusEvent event) { repaint(); }
                @Override public void focusLost(FocusEvent event) { repaint(); }
            });
            MouseAdapter drag = new MouseAdapter() {
                private boolean dragging;
                @Override public void mousePressed(MouseEvent e) {
                    if (!SwingUtilities.isLeftMouseButton(e) || distance(e) > radius() + 9) return;
                    dragging = true;
                    requestFocusInWindow();
                    pick(e);
                }
                @Override public void mouseDragged(MouseEvent e) {
                    if (dragging) pick(e);
                }
                @Override public void mouseReleased(MouseEvent e) { dragging = false; }
            };
            addMouseListener(drag);
            addMouseMotionListener(drag);
            addKeyListener(new KeyAdapter() {
                @Override public void keyPressed(KeyEvent event) {
                    float step = event.isShiftDown() ? 10 : 1;
                    switch (event.getKeyCode()) {
                        case KeyEvent.VK_LEFT -> hue -= step / 360;
                        case KeyEvent.VK_RIGHT -> hue += step / 360;
                        case KeyEvent.VK_UP -> saturation = Math.min(1, saturation + step / 100);
                        case KeyEvent.VK_DOWN -> saturation = Math.max(0, saturation - step / 100);
                        default -> { return; }
                    }
                    hue -= (float) Math.floor(hue);
                    pick();
                }
            });
        }

        private int radius() { return Math.min(getWidth(), getHeight()) / 2 - INSET; }
        private double distance(MouseEvent event) {
            return Math.hypot(event.getX() - getWidth() / 2, event.getY() - getHeight() / 2);
        }

        private void pick(MouseEvent event) {
            double x = event.getX() - getWidth() / 2;
            double y = event.getY() - getHeight() / 2;
            hue = angle(x, y);
            saturation = (float) Math.min(1, distance(event) / radius());
            pick();
        }

        private void pick() {
            // A black starting color should still allow a single click to pick a hue.
            int value = brightness.getValue();
            showColor(Color.getHSBColor(hue, saturation, value == 0 ? 1 : value / 255f), null);
        }

        private static float angle(double x, double y) {
            return (float) (Math.atan2(-y, x) / (2 * Math.PI));
        }

        private static BufferedImage render(int radius) {
            BufferedImage image = new BufferedImage(radius * 2, radius * 2, BufferedImage.TYPE_INT_ARGB);
            for (int y = -radius; y < radius; y++) {
                for (int x = -radius; x < radius; x++) {
                    double r = Math.hypot(x + .5, y + .5);
                    if (r > radius) continue;
                    int rgb = Color.HSBtoRGB(angle(x + .5, y + .5), (float) (r / radius), 1);
                    int alpha = (int) (255 * Math.min(1, radius - r));
                    image.setRGB(x + radius, y + radius, (alpha << 24) | (rgb & 0xffffff));
                }
            }
            return image;
        }

        @Override protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            int r = radius(), cx = getWidth() / 2, cy = getHeight() / 2;
            if (r <= 0) return;
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int pixels = (int) Math.ceil(r * g.getTransform().getScaleX());
            if (disk == null || disk.getWidth() != pixels * 2) disk = render(pixels);
            g.drawImage(disk, cx - r, cy - r, 2*r, 2*r, null);
            if (hasFocus()) {
                g.setColor(UiTheme.outline());
                g.setStroke(new BasicStroke(2));
                g.drawOval(cx - r - 5, cy - r - 5, 2*r + 10, 2*r + 10);
            }
            double angle = hue * Math.PI * 2;
            marker(g, cx + (int) Math.round(r * saturation * Math.cos(angle)),
                    cy - (int) Math.round(r * saturation * Math.sin(angle)), selected);
            g.dispose();
        }
    }
}
