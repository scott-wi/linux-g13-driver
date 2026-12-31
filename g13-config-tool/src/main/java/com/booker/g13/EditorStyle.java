package com.booker.g13;

import java.awt.*;
import javax.swing.*;
import javax.swing.border.AbstractBorder;
import javax.swing.plaf.basic.BasicScrollBarUI;
import javax.swing.plaf.metal.MetalComboBoxButton;

/** Shared spacing and focus indicators for command and macro fields. */
final class EditorStyle {
    private EditorStyle() {}

    static void field(JComponent input) {
        if (input instanceof JComboBox<?> combo) {
            for (Component child : combo.getComponents()) {
                if (child instanceof MetalComboBoxButton arrow) {
                    arrow.setContentAreaFilled(false);
                    arrow.setBorder(BorderFactory.createEmptyBorder(0, 5, 0, 6));
                    arrow.setComboIcon(EditorButton.Glyph.EXPAND);
                }
            }
        }
        if (input instanceof JSpinner spinner && spinner.getEditor() instanceof JSpinner.DefaultEditor editor) {
            editor.getTextField().setBorder(BorderFactory.createEmptyBorder(5, 4, 5, 5));
            spinner.setBackground(editor.getTextField().getBackground());
        }
        input.setBorder(new FieldBorder());
    }

    static final class FieldBorder extends AbstractBorder {
        @Override public Insets getBorderInsets(Component c, Insets insets) {
            if (c instanceof JComboBox<?>) insets.set(1, 6, 1, 2);
            else if (c instanceof JSpinner) insets.set(2, 3, 2, 3);
            else insets.set(7, 10, 7, 10);
            return insets;
        }

        @Override public void paintBorder(Component c, Graphics graphics, int x, int y, int w, int h) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(UIManager.getColor("Panel.background"));
                g.setStroke(new BasicStroke(3));
                g.drawRoundRect(x, y, w - 1, h - 1, 10, 10);
                g.setStroke(new BasicStroke(c.hasFocus() ? 2f : 1f));
                g.setColor(c.hasFocus() ? UiTheme.outline() : UIManager.getColor("Separator.foreground"));
                g.drawRoundRect(x + 1, y + 1, w - 3, h - 3, 10, 10);
            } finally { g.dispose(); }
        }
    }

    static void verticalScroll(JScrollPane pane) {
        JScrollBar bar = pane.getVerticalScrollBar();
        bar.setPreferredSize(new Dimension(12, 0));
        bar.setUI(new BasicScrollBarUI() {
            @Override protected JButton createDecreaseButton(int direction) { return spacer(); }
            @Override protected JButton createIncreaseButton(int direction) { return spacer(); }

            private JButton spacer() {
                JButton button = new JButton();
                button.setPreferredSize(new Dimension(0, 0));
                return button;
            }

            @Override protected void paintTrack(Graphics g, JComponent c, Rectangle bounds) {
                g.setColor(pane.getViewport().getBackground());
                g.fillRect(bounds.x, bounds.y, bounds.width, bounds.height);
            }

            @Override protected void paintThumb(Graphics graphics, JComponent c, Rectangle bounds) {
                Graphics2D g = (Graphics2D) graphics.create();
                try {
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g.setColor(isDragging || isThumbRollover() ? UiTheme.accent() : UIManager.getColor("Button.disabledText"));
                    g.fillRoundRect(bounds.x + 2, bounds.y + 3, bounds.width - 5, bounds.height - 6, 8, 8);
                } finally { g.dispose(); }
            }
        });
    }
}
