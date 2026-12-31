package com.booker.g13;

import java.awt.*;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.AffineTransform;
import java.awt.geom.NoninvertibleTransformException;
import java.awt.geom.Point2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.HexFormat;
import java.beans.PropertyChangeListener;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.Map;
import java.util.HashSet;
import java.util.HashMap;
import javax.swing.*;

/** Scalable G13 image map. The image, outlines, and hit testing share one transform. */
public class ImageMap extends JComponent {
    private static final long serialVersionUID = 1L;
    public static final ImageIcon G13_KEYPAD = ImageIconHelper.loadEmbeddedImage("/com/booker/g13/images/g13.gif");
    private final List<ImageMapListener> listeners = new ArrayList<>();
    private static final int MIN_LABEL_SIZE = 8;
    private final Set<Integer> heldShifts = new HashSet<>();
    private final KeyEventDispatcher shiftPreview = this::handleShift;
    private final PropertyChangeListener windowChanged = event -> clearShift();
    private final Map<Key, Rectangle> labelAreas = new HashMap<>();
    private Key selected;
    private Key mouseover;
    private Point dropBadge;
    private boolean focusKeys;
    // The LCD in the 491 x 710 keypad image, before scaling or theatre cropping.
    private static final Rectangle LCD = new Rectangle(157, 30, 174, 51);
    private Color screenColor = Color.WHITE;

    private String lcdFrame = "";
    private BufferedImage lcdPixels;

    void setScreen(Color color, String frame) {
        if (screenColor.equals(color) && lcdFrame.equals(frame)) return;
        screenColor = color;
        lcdFrame = frame;
        lcdPixels = frame.isEmpty() ? null : decodeLcd(frame, color);
        repaint();
    }

    private static BufferedImage decodeLcd(String frame, Color backlight) {
        // G13 USB reports store vertical strips of eight pixels, low bit at the top.
        byte[] bytes = HexFormat.of().parseHex(frame);
        BufferedImage pixels = new BufferedImage(160, 43, BufferedImage.TYPE_INT_ARGB);
        int brightness = 299 * backlight.getRed() + 587 * backlight.getGreen() + 114 * backlight.getBlue();
        int ink = brightness < 128000 ? Color.WHITE.getRGB() : Color.BLACK.getRGB();
        for (int y = 0; y < pixels.getHeight(); y++) {
            for (int x = 0; x < pixels.getWidth(); x++) {
                if ((bytes[160 * (y / 8) + x] & (1 << (y % 8))) != 0) pixels.setRGB(x, y, ink);
            }
        }
        return pixels;
    }

    private static final Color HARDWARE_FILL = new Color(255, 211, 65, 80);
    private Set<Integer> hardwareHighlights = Set.of();
    private Map<Integer, Long> lastPressEvents;
    private final Map<Integer, Long> pulseUntil = new HashMap<>();

    void clearHardwareState() {
        lastPressEvents = null;
        pulseUntil.clear();
        if (!hardwareHighlights.isEmpty()) { hardwareHighlights = Set.of(); repaint(); }
    }

    void setHardwareState(Set<Integer> pressed, Map<Integer, Long> events, long now) {
        if (lastPressEvents != null) events.forEach((key, stamp) -> {
            if (!stamp.equals(lastPressEvents.get(key))) pulseUntil.put(key, now + 180_000_000L);
        });
        lastPressEvents = Map.copyOf(events);
        pulseUntil.values().removeIf(deadline -> now >= deadline);
        Set<Integer> highlights = new HashSet<>(pressed);
        highlights.addAll(pulseUntil.keySet());
        if (!highlights.equals(hardwareHighlights)) {
            hardwareHighlights = Set.copyOf(highlights);
            repaint();
        }
    }

    boolean hardwareHighlighted(int key) { return hardwareHighlights.contains(key); }

    @Override public void addNotify() {
        super.addNotify();
        KeyboardFocusManager manager = KeyboardFocusManager.getCurrentKeyboardFocusManager();
        manager.addKeyEventDispatcher(shiftPreview);
        manager.addPropertyChangeListener("focusedWindow", windowChanged);
    }

    @Override public void removeNotify() {
        KeyboardFocusManager manager = KeyboardFocusManager.getCurrentKeyboardFocusManager();
        manager.removeKeyEventDispatcher(shiftPreview);
        manager.removePropertyChangeListener("focusedWindow", windowChanged);
        clearShift();
        super.removeNotify();
    }

    // Observe either Shift across the editor without consuming text or shortcut input.
    boolean handleShift(KeyEvent event) {
        if (event.getKeyCode() != KeyEvent.VK_SHIFT) return false;
        boolean wasEmpty = heldShifts.isEmpty();
        if (event.getID() == KeyEvent.KEY_PRESSED && event.getComponent() != null
                && SwingUtilities.getWindowAncestor(event.getComponent()) == SwingUtilities.getWindowAncestor(this)) {
            heldShifts.add(event.getKeyLocation());
        } else if (event.getID() == KeyEvent.KEY_RELEASED) {
            heldShifts.remove(event.getKeyLocation());
        }
        if (wasEmpty != heldShifts.isEmpty()) repaint();
        return false;
    }

    private void clearShift() {
        if (heldShifts.isEmpty()) return;
        heldShifts.clear();
        repaint();
    }

    public ImageMap() {
        setPreferredSize(new Dimension(G13_KEYPAD.getIconWidth(), G13_KEYPAD.getIconHeight()));
        setMinimumSize(new Dimension(320, 460));
        setToolTipText(" ");
        MouseAdapter mouse = new MouseAdapter() {
            @Override public void mouseMoved(MouseEvent event) {
                setHoverKey(keyAt(event.getPoint()));
            }

            @Override public void mouseExited(MouseEvent event) {
                setHoverKey(null);
            }

            @Override public void mouseClicked(MouseEvent event) {
                selectKey(keyAt(event.getPoint()));
            }
        };
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
    }

    public void addListener(ImageMapListener listener) {
        synchronized (listeners) { listeners.add(listener); }
    }

    public void removeListener(ImageMapListener listener) {
        synchronized (listeners) { listeners.remove(listener); }
    }

    void selectKey(Key next) {
        if (selected == next) return;
        selected = next;
        repaint();
        fireSelected();
    }

    void showDropTarget(Key key, Point point) {
        setHoverKey(key);
        dropBadge = key == null ? null : point;
        repaint();
    }

    private void setHoverKey(Key next) {
        if (mouseover == next) return;
        mouseover = next;
        repaint();
        fireMouseover();
    }

    private void fireSelected() {
        synchronized (listeners) { for (ImageMapListener listener : listeners) listener.selected(selected); }
    }

    private void fireMouseover() {
        synchronized (listeners) { for (ImageMapListener listener : listeners) listener.mouseover(mouseover); }
    }

    public void setFocusKeys(boolean focusKeys) {
        if (this.focusKeys == focusKeys) return;
        this.focusKeys = focusKeys;
        mouseover = null;
        repaint();
    }

    private Rectangle viewBounds() {
        if (!focusKeys) return new Rectangle(0, 0, G13_KEYPAD.getIconWidth(), G13_KEYPAD.getIconHeight());
        Rectangle keys = new Rectangle(LCD);
        for (Key key : Key.getAllMasks()) {
            keys.add(key.getShape().getBounds());
        }
        keys.grow(12, 12);
        // Focus vertically on the controls, but keep the complete chassis width.
        // Key polygons are inset from the image silhouette, especially on the left.
        keys.x = 0;
        keys.width = G13_KEYPAD.getIconWidth();
        return keys;
    }

    private AffineTransform imageTransform() {
        Rectangle view = viewBounds();
        double scale = Math.min((double) getWidth() / view.width, (double) getHeight() / view.height);
        if (!Double.isFinite(scale) || scale <= 0) scale = 1;
        double x = (getWidth() - view.width * scale) / 2.0 - view.x * scale;
        double y = (getHeight() - view.height * scale) / 2.0 - view.y * scale;
        AffineTransform transform = AffineTransform.getTranslateInstance(x, y);
        transform.scale(scale, scale);
        return transform;
    }

    private Key keyAt(Point point) {
        try {
            Point2D imagePoint = imageTransform().inverseTransform(point, null);
            return Key.getKeyAt((int) Math.floor(imagePoint.getX()), (int) Math.floor(imagePoint.getY()));
        } catch (NoninvertibleTransformException error) {
            return null;
        }
    }

    Point imagePointToComponent(double x, double y) {
        Point2D result = imageTransform().transform(new Point2D.Double(x, y), null);
        return new Point((int) Math.round(result.getX()), (int) Math.round(result.getY()));
    }

    Key keyAtComponent(Point point) { return keyAt(point); }
    Key selectedKey() { return selected; }

    @Override public String getToolTipText(MouseEvent event) {
        Key key = keyAt(event.getPoint());
        if (key == null) return null;
        return "<html><b>" + keyName(key) + "</b><br>" + html(key.getMappedValue())
                + ("N/A".equals(key.getRepeats()) ? "" : "<br>Repeats: " + html(key.getRepeats())) + "</html>";
    }

    private static String html(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    @Override protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            AffineTransform imageTransform = imageTransform();
            double scale = imageTransform.getScaleX();
            g.transform(imageTransform);
            g.clip(viewBounds());
            g.drawImage(G13_KEYPAD.getImage(), 0, 0, this);
            paintScreen(g);
            g.setStroke(new BasicStroke((float) Math.max(0.8, 1.25 / Math.max(scale, 0.01))));
            if (selected != null) {
                g.setColor(UiTheme.selectedFill());
                g.fill(selected.getShape());
                g.setColor(UiTheme.accent());
                g.draw(selected.getShape());
            }
            if (mouseover != null && mouseover != selected) {
                g.setColor(UiTheme.hoverFill());
                g.fill(mouseover.getShape());
                g.setColor(UiTheme.outline());
                g.draw(mouseover.getShape());
            }
            g.setColor(HARDWARE_FILL);
            for (Key key : Key.getAllMasks()) if (hardwareHighlighted(key.getG13KeyCode())) g.fill(key.getShape());
            paintBindingLabels(g, scale);
            Color outline = UiTheme.outline();
            for (Key key : Key.getAllMasks()) {
                g.setColor(hardwareHighlighted(key.getG13KeyCode()) ? new Color(255, 211, 65, 210)
                        : new Color(outline.getRed(), outline.getGreen(), outline.getBlue(), 150));
                g.draw(key.getShape());
            }
            if (dropBadge != null) paintDropBadge((Graphics2D) graphics);
        } finally {
            g.dispose();
        }
    }

    private void paintScreen(Graphics2D g) {
        int x = LCD.x, y = LCD.y, w = LCD.width, h = LCD.height;
        // Keep the middle at the reported RGB value, with a little reflection at the edges.
        g.setPaint(new LinearGradientPaint(x, y, x, y + h, new float[]{0, .35f, .65f, 1},
                new Color[]{screenColor.brighter(), screenColor, screenColor, screenColor.darker()}));
        g.fillRoundRect(x, y, w, h, 7, 7);
        if (lcdPixels != null) g.drawImage(lcdPixels, x + 7, y + 4, 160, 43, null);
    }

    // Draw next to the pointer in component pixels so the badge stays legible at any zoom.
    private void paintDropBadge(Graphics2D graphics) {
        Graphics2D badge = (Graphics2D) graphics.create();
        try {
            badge.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int x = dropBadge.x + (dropBadge.x + 34 <= getWidth() ? 22 : -22);
            int y = dropBadge.y + (dropBadge.y + 34 <= getHeight() ? 22 : -22);
            badge.setColor(new Color(11, 21, 31));
            badge.fillOval(x - 12, y - 12, 24, 24);
            badge.setColor(new Color(42, 217, 154));
            badge.fillOval(x - 10, y - 10, 20, 20);
            badge.setColor(new Color(11, 21, 31));
            badge.fillRect(x - 6, y - 1, 13, 3);
            badge.fillRect(x - 1, y - 6, 3, 13);
        } finally { badge.dispose(); }
    }

    static String keyName(Key key) {
        int code = key.getG13KeyCode();
        if (code < 22) return "G" + (code + 1);
        return switch (code) {
            case 24 -> "Light";
            case 25, 26, 27, 28 -> "LCD " + (code - 24);
            case 29, 30, 31 -> "M" + (code - 28);
            case 32 -> "MR";
            case 33 -> "Thumb 1";
            case 34 -> "Thumb 2";
            case 35 -> "Stick";
            case 36 -> "Up";
            case 37 -> "Left";
            case 38 -> "Right";
            case 39 -> "Down";
            default -> "G" + code;
        };
    }

    static String bindingLabel(Key key) {
        String value = key.getMappedValue();
        if ("Unassigned".equals(value)) return "—";
        return CommandChip.compactLabel(value.replaceAll("\\s+", " ").strip());
    }

    static Font fitFont(Graphics2D g, Font font, String text, int width, float minimum) {
        double needed = font.getStringBounds(text, g.getFontRenderContext()).getWidth();
        if (needed <= width || font.getSize2D() <= minimum) return font;
        float size = Math.max(minimum, (float) (font.getSize2D() * width / needed));
        Font fitted = font.deriveFont(size);
        // Integer glyph advances can round up on some displays.
        while (size > minimum && g.getFontMetrics(fitted).stringWidth(text) > width) {
            size = Math.max(minimum, size - 0.5f);
            fitted = font.deriveFont(size);
        }
        return fitted;
    }

    static void drawLabel(Graphics2D g, String text, Font font, Rectangle area, float minimum, CommandChip chip) {
        if (g.getFontMetrics(font).getHeight() > area.height) {
            font = font.deriveFont(Math.max(minimum, font.getSize2D() * area.height / g.getFontMetrics(font).getHeight()));
        }
        int padding = chip == null ? 2 : 3;
        int width = area.width - 2 * padding;
        if (width <= 0) return;
        Font fitted = fitFont(g, font, text, width, minimum);
        FontMetrics metrics = g.getFontMetrics(fitted);
        int textWidth = metrics.stringWidth(text);
        if (chip != null) {
            double chipWidth = Math.min(area.width, Math.max(area.height + 2, textWidth + 2 * padding));
            double radius = area.height * 0.56;
            g.setColor(chip.background());
            g.fill(new RoundRectangle2D.Double(area.getCenterX() - chipWidth / 2, area.y,
                    chipWidth, area.height, radius, radius));
            g.setColor(chip.foreground());
        }
        // Keep the start readable when the minimum font size still overflows.
        g.clipRect(area.x + padding, area.y, width, area.height);
        g.setFont(fitted);
        int x = area.x + padding + Math.max(0, (width - textWidth) / 2);
        int baseline = area.y + (area.height - metrics.getHeight()) / 2 + metrics.getAscent();
        g.drawString(text, x, baseline);
    }

    CommandChip previewChip(Key key) {
        return heldShifts.isEmpty() ? null : key.chip();
    }

    static Shape labelShape(Key key) {
        // Lay out Thumb 1 along its long axis. The image and hit polygon stay upright.
        return key.getG13KeyCode() == 33
                ? AffineTransform.getQuadrantRotateInstance(1).createTransformedShape(key.getShape())
                : key.getShape();
    }

    // Find a text rectangle wholly inside the polygon, including slanted edge keys.
    static Rectangle labelBounds(Shape shape, int height) {
        Rectangle bounds = shape.getBounds();
        Rectangle best = new Rectangle();
        for (int y = bounds.y + 2; y + height <= bounds.y + bounds.height - 2; y++) {
            int left = bounds.x + 2, right = bounds.x + bounds.width - 2;
            while (left < right && !shape.contains(left, y, 1, height)) left++;
            while (right > left && !shape.contains(right - 1, y, 1, height)) right--;
            if (right - left > best.width || (right - left == best.width
                    && Math.abs(y + height / 2.0 - bounds.getCenterY())
                    < Math.abs(best.getCenterY() - bounds.getCenterY())))
                best = new Rectangle(left, y, right - left, height);
        }
        return best;
    }

    private void paintBindingLabels(Graphics2D graphics, double scale) {
        // The focused view spends extra space on longer names rather than oversized type.
        double size = focusKeys ? Math.max(9 / scale, Math.min(9, 18 / scale)) : Math.max(9, 9 / scale);
        Font font = new Font(Font.SANS_SERIF, Font.BOLD, 9).deriveFont((float) size);
        float minimum = (float) (MIN_LABEL_SIZE / scale);
        Font headerFont = font.deriveFont(Font.PLAIN, Math.max(minimum, font.getSize2D() * 0.78f));
        for (Key key : Key.getAllMasks()) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                Shape shape = labelShape(key);
                if (key.getG13KeyCode() == 33) g.rotate(-Math.PI / 2);
                g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                int lineHeight = g.getFontMetrics(font).getHeight();
                int headerHeight = g.getFontMetrics(headerFont).getHeight();
                boolean twoLines = shape.getBounds().height >= lineHeight + headerHeight + 4;
                if (!twoLines) lineHeight = Math.min(lineHeight, shape.getBounds().height - 4);
                if (lineHeight < g.getFontMetrics(font.deriveFont(minimum)).getHeight()) continue;
                int height = lineHeight + (twoLines ? headerHeight : 0);
                Rectangle area = labelAreas.get(key);
                if (area == null || area.height != height) {
                    area = labelBounds(shape, height);
                    labelAreas.put(key, area);
                }
                if (area.width <= 4) continue;
                CommandChip chip = previewChip(key);
                String label = chip == null ? bindingLabel(key) : chip.text();
                if (label.isEmpty()) continue;
                g.clip(shape);
                g.setColor(new Color(12, 18, 27));
                g.fill(shape);
                // Retain visible selection/hover feedback beneath the high-contrast text.
                if (key == selected || key == mouseover) {
                    g.setColor(key == selected ? UiTheme.selectedFill() : UiTheme.hoverFill());
                    g.fill(shape);
                }
                if (hardwareHighlighted(key.getG13KeyCode())) {
                    g.setColor(HARDWARE_FILL);
                    g.fill(shape);
                }
                if (twoLines) {
                    g.setColor(new Color(167, 190, 215));
                    Graphics2D header = (Graphics2D) g.create();
                    try {
                        drawLabel(header, keyName(key), headerFont,
                                new Rectangle(area.x, area.y, area.width, headerHeight), minimum, null);
                    } finally { header.dispose(); }
                    area = new Rectangle(area.x, area.y + headerHeight, area.width, lineHeight);
                }
                g.setColor(Color.WHITE);
                drawLabel(g, label, font, area, minimum, chip);
            } finally { g.dispose(); }
        }
    }
}
