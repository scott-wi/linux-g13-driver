package com.booker.g13;

import java.awt.*;
import java.util.*;
import javax.swing.*;

/** Keys that can be absent from a keyboard or intercepted by the desktop. */
final class SpecialKeyPanel extends JPanel {
    final JComboBox<String> category = new JComboBox<>();
    final JComboBox<JavaToLinuxKeymapping.KeyMapping> key = new JComboBox<>();
    private final Map<String, java.util.List<JavaToLinuxKeymapping.KeyMapping>> groups = new LinkedHashMap<>();

    SpecialKeyPanel(String action) {
        super(new BorderLayout(8, 8));
        for (String group : new String[]{"Media", "Function keys (F1–F24)", "Navigation", "System and applications", "Other keyboard keys"})
            groups.put(group, new ArrayList<>());
        for (var mapping : JavaToLinuxKeymapping.mappings()) {
            if (mapping.linuxCode() >= 272 && mapping.linuxCode() <= 279) continue;
            String name = mapping.name();
            String group = name.startsWith("Media —") ? "Media" : name.matches("F\\d+") ? "Function keys (F1–F24)"
                : Set.of(99, 102, 103, 104, 105, 106, 107, 108, 109, 110, 111, 119).contains(mapping.linuxCode()) ? "Navigation"
                : name.contains(" —") ? "System and applications" : "Other keyboard keys";
            groups.get(group).add(mapping);
        }
        int code = -1;
        if (action.startsWith("p,k.")) try { code = Integer.parseInt(action.substring(4)); } catch (NumberFormatException ignored) {}
        String selectedGroup = "Media";
        for (var group : groups.entrySet()) for (var mapping : group.getValue())
            if (mapping.linuxCode() == code) selectedGroup = group.getKey();
        if (code > 0 && !JavaToLinuxKeymapping.C_CODE_TO_DATA.containsKey(code)) {
            groups.get("Other keyboard keys").add(new JavaToLinuxKeymapping.KeyMapping("Linux key " + code, code, -1));
            selectedGroup = "Other keyboard keys";
        }
        groups.keySet().forEach(category::addItem);
        category.addActionListener(e -> refresh()); category.setSelectedItem(selectedGroup); refresh();
        for (int i = 0; i < key.getItemCount(); i++) if (key.getItemAt(i).linuxCode() == code) key.setSelectedIndex(i);
        JPanel rows = new JPanel(new GridLayout(0, 1, 8, 8));
        rows.add(new JLabel("Special key type")); rows.add(category); rows.add(new JLabel("Key")); rows.add(key);
        key.setMaximumRowCount(18); add(rows, BorderLayout.NORTH);
    }
    private void refresh() {
        key.removeAllItems(); for (var mapping : groups.get(category.getSelectedItem())) key.addItem(mapping);
    }
    String action() {
        int code = ((JavaToLinuxKeymapping.KeyMapping)key.getSelectedItem()).linuxCode();
        if (code < 1 || code > 767) throw new IllegalArgumentException("Choose a valid special key.");
        return "p,k." + code;
    }
}
