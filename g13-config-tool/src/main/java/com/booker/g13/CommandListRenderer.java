package com.booker.g13;

import java.awt.Component;
import java.util.Properties;
import javax.swing.*;

/** Command names retain the list foreground; only the action details carry a type color. */
final class CommandListRenderer extends DefaultListCellRenderer {
    private record Detail(String text, int light, int dark) {}

    @Override public Component getListCellRendererComponent(JList<?> list, Object value, int index,
            boolean selected, boolean focus) {
        super.getListCellRendererComponent(list, value, index, selected, focus);
        Properties command = (Properties) value;
        String name = command.getProperty("name", "Unnamed command");
        Detail detail = detail(command);
        String color = String.format("#%06X", UiTheme.isDark() ? detail.dark() : detail.light());
        setText("<html><nobr>" + escape(name) + " <font color=\"" + color + "\">["
                + escape(detail.text()) + "]</font></nobr></html>");
        setToolTipText(command.getProperty("unsupported", name + " [" + detail.text() + "]"));
        getAccessibleContext().setAccessibleName(name + " [" + detail.text() + "]");
        return this;
    }

    private static Detail detail(Properties command) {
        String action = command.getProperty("action", "");
        if (command.containsKey("unsupported")) return unknown("Unsupported");
        if (action.startsWith("p,k.")) {
            try {
                int code = Integer.parseInt(action.substring(4));
                String key = JavaToLinuxKeymapping.cKeyCodeToString(code);
                if (code == 1) key = "Esc";
                return new Detail(key, 0x806000, 0xFFE066);
            } catch (IllegalArgumentException ignored) { return unknown("Unknown key"); }
        }
        if (action.equals("s")) return new Detail("Macro", 0x7436A8, 0xE0ADFF);
        if (action.equals("joystick")) return new Detail("Joystick", 0x1855A0, 0xA3D4FF);
        if (action.startsWith("c,")) return new Detail("Key Combination", 0x00666E, 0x73F0F0);
        if (action.startsWith("b,")) {
            try {
                int bank = Integer.parseInt(action.substring(2));
                if (bank >= 0 && bank < 3) return new Detail("Layout M" + (bank + 1), 0x216B32, 0x9BE6A8);
            } catch (IllegalArgumentException ignored) { }
        }
        return unknown("Unknown action");
    }

    private static Detail unknown(String text) { return new Detail(text, 0x5F6B7A, 0xC5CEDB); }

    private static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;");
    }
}
