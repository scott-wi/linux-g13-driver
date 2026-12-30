package com.booker.g13;

import java.awt.*;
import javax.swing.*;

/** Compact command editor actions. Swing still handles focus, key bindings and accessibility. */
final class EditorButton extends JButton {
    enum Glyph implements Icon {
        ADD, DELAY, EDIT, DELETE, RECORD, STOP, REMOVE, PRESS, RELEASE, SCROLL, EXPAND;

        @Override public int getIconWidth() { return 18; }
        @Override public int getIconHeight() { return 18; }

        @Override public void paintIcon(Component owner, Graphics graphics, int x, int y) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.translate(x, y);
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.setColor(owner.isEnabled() ? owner.getForeground() : UIManager.getColor("Button.disabledText"));
                switch (this) {
                    case EXPAND -> g.drawPolyline(new int[]{5, 9, 13}, new int[]{7, 11, 7}, 3);
                    case ADD -> {
                        g.drawLine(3, 9, 15, 9);
                        g.drawLine(9, 3, 9, 15);
                    }
                    case DELAY -> {
                        g.drawOval(2, 2, 14, 14);
                        g.drawLine(9, 5, 9, 9);
                        g.drawLine(9, 9, 12, 11);
                    }
                    case EDIT -> {
                        g.drawPolygon(new int[]{2, 3, 13, 16, 6}, new int[]{16, 12, 2, 5, 15}, 5);
                        g.drawLine(11, 4, 14, 7);
                    }
                    case DELETE -> {
                        g.drawLine(2, 5, 16, 5);
                        g.drawLine(7, 2, 11, 2);
                        g.drawPolyline(new int[]{4, 5, 13, 14}, new int[]{5, 16, 16, 5}, 4);
                        g.drawLine(8, 8, 8, 13);
                        g.drawLine(10, 8, 10, 13);
                    }
                    case RECORD, STOP -> {
                        if (owner.isEnabled()) g.setColor(UiTheme.isDark() ? new Color(0xFF818B) : new Color(0xC42A41));
                        if (this == RECORD) g.fillOval(3, 3, 12, 12);
                        else g.fillRoundRect(3, 3, 12, 12, 3, 3);
                    }
                    case REMOVE -> {
                        g.drawLine(5, 5, 13, 13);
                        g.drawLine(5, 13, 13, 5);
                    }
                    case PRESS, RELEASE -> {
                        if (this == RELEASE) g.rotate(Math.PI, 9, 9);
                        g.drawLine(9, 2, 9, 13);
                        g.drawPolyline(new int[]{4, 9, 14}, new int[]{9, 14, 9}, 3);
                    }
                    case SCROLL -> {
                        g.drawRoundRect(4, 1, 10, 16, 9, 9);
                        g.drawLine(9, 5, 9, 8);
                    }
                }
            } finally { g.dispose(); }
        }
    }

    EditorButton(String text, Glyph icon) {
        super(text, icon);
        setContentAreaFilled(false);
        setDisabledIcon(icon);
        setFocusPainted(false);
        setBorderPainted(false);
        setRolloverEnabled(true);
        setIconTextGap(6);
        setBorder(BorderFactory.createEmptyBorder(7, 11, 7, 11));
    }

    static JButton tool(Glyph icon, String label) {
        EditorButton button = new EditorButton("", icon);
        button.setBorder(BorderFactory.createEmptyBorder(7, 7, 7, 7));
        button.setToolTipText(label);
        button.getAccessibleContext().setAccessibleName(label);
        return button;
    }

    @Override protected void paintComponent(Graphics graphics) {
        boolean primary = isDefaultButton();
        boolean hover = isEnabled() && (getModel().isRollover() || getModel().isPressed());
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            if (primary || hover || getIcon() == Glyph.ADD) {
                Color fill = primary ? UiTheme.accent() : UIManager.getColor("List.background");
                if (hover) fill = primary ? fill.darker() : UIManager.getColor("List.selectionBackground");
                g.setColor(fill);
                g.fillRoundRect(1, 1, getWidth() - 2, getHeight() - 2, 12, 12);
            }
            if (hasFocus()) {
                g.setColor(primary ? getForeground() : UiTheme.outline());
                g.setStroke(new BasicStroke(1.6f));
                g.drawRoundRect(3, 3, getWidth() - 7, getHeight() - 7, 9, 9);
            }
        } finally { g.dispose(); }
        super.paintComponent(graphics);
    }
}
