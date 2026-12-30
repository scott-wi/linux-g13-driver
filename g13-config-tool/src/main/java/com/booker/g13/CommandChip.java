package com.booker.g13;

import java.awt.Color;
import java.util.Properties;

/** Action colors shared by the command list and the keypad, independent of the command name. */
record CommandChip(String text, int light, int dark) {
    private static final Color DARK_INK = new Color(0x101827);

    Color background() { return new Color(UiTheme.isDark() ? dark : light); }
    Color foreground() { return UiTheme.isDark() ? DARK_INK : Color.WHITE; }

    static String compactLabel(String label) {
        if ("Space".equalsIgnoreCase(label)) return "␣";
        if (label.matches("(?i)(?:layout:?|switch layout:?|switch to) M[1-3]"))
            return label.substring(label.length() - 2).toUpperCase(java.util.Locale.ROOT);
        return label;
    }

    static CommandChip forCommand(Properties command) {
        if (command == null) return unknown("Missing command");
        if (command.containsKey("unsupported")) return unknown("Unsupported");
        return forAction(command.getProperty("action", ""));
    }

    static CommandChip forAction(String action) {
        if (action.startsWith("p,k.")) {
            try {
                int code = Integer.parseInt(action.substring(4));
                String key = JavaToLinuxKeymapping.cKeyCodeToString(code);
                if (code == 1) key = "Esc";
                if (code == 57) key = "␣";
                return new CommandChip(key, 0x806000, 0xFFE066);
            } catch (IllegalArgumentException ignored) { return unknown("Unknown key"); }
        }
        if (action.equals("s")) return new CommandChip("Macro", 0x7436A8, 0xE0ADFF);
        if (action.equals("joystick")) return new CommandChip("Joystick", 0x1855A0, 0xA3D4FF);
        if (action.startsWith("c,")) return new CommandChip("Key Combination", 0x00666E, 0x73F0F0);
        if (action.startsWith("b,")) {
            try {
                int bank = Integer.parseInt(action.substring(2));
                if (bank >= 0 && bank < 3) return new CommandChip("M" + (bank + 1), 0x216B32, 0x9BE6A8);
            } catch (IllegalArgumentException ignored) { }
        }
        return unknown("Unknown action");
    }

    private static CommandChip unknown(String text) { return new CommandChip(text, 0x5F6B7A, 0xC5CEDB); }
}
