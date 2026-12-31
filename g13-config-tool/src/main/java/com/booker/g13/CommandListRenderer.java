package com.booker.g13;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.Properties;
import javax.swing.*;
import javax.swing.border.Border;

/** Keep the action visible at the trailing edge when a long command name is clipped. */
final class CommandListRenderer extends JPanel implements ListCellRenderer<Properties> {
    private static final Border PADDING = BorderFactory.createEmptyBorder(4, 9, 4, 9);
    private static final Border ROW = BorderFactory.createEmptyBorder(5, 10, 5, 10);
    private final JLabel name = new JLabel();
    private final JLabel chip = new JLabel("", SwingConstants.CENTER) {
        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(getBackground());
                g.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12);
            } finally { g.dispose(); }
            super.paintComponent(graphics);
        }
    };

    CommandListRenderer() {
        super(new BorderLayout(10, 0));
        name.putClientProperty("html.disable", Boolean.TRUE);
        chip.setBorder(BorderFactory.createEmptyBorder(3, 10, 3, 10));
        add(name, BorderLayout.CENTER);
        add(chip, BorderLayout.LINE_END);
    }

    @Override public Component getListCellRendererComponent(JList<? extends Properties> list, Properties command,
            int index, boolean selected, boolean focus) {
        String title = command.getProperty("name", "Unnamed command");
        CommandChip detail = CommandChip.forCommand(command);
        setBackground(selected ? list.getSelectionBackground() : list.getBackground());
        name.setForeground(selected ? list.getSelectionForeground() : list.getForeground());
        name.setFont(list.getFont());
        name.setEnabled(list.isEnabled());
        name.setText(CommandChip.compactLabel(title));
        Color color = "s".equals(command.getProperty("action")) ? ScreenColorPicker.parse(command.getProperty("color")) : null;
        name.setIcon(color == null ? null : new ScreenColorPicker.Swatch(color));
        setComponentOrientation(list.getComponentOrientation());
        setBorder(focus ? BorderFactory.createCompoundBorder(UIManager.getBorder("List.focusCellHighlightBorder"), PADDING) : ROW);
        chip.setText(detail.text());
        chip.setFont(list.getFont().deriveFont(Font.BOLD, list.getFont().getSize2D() * 0.86f));
        chip.setBackground(detail.background());
        chip.setForeground(detail.foreground());

        String description = title + " [" + detail.text() + "]";
        if (color != null) description += " · LCD " + ScreenColorPicker.hex(color);
        setToolTipText(command.getProperty("unsupported", description));
        getAccessibleContext().setAccessibleName(description);
        // Offscreen list rendering has no native peer to validate the row layout.
        setSize(list.getWidth(), getPreferredSize().height);
        doLayout();
        return this;
    }
}
