package com.booker.g13;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import javax.swing.*;

/** Manually insert native macro events without sending input to the desktop. */
final class MacroEventPanel extends JPanel {
    private static final String KEY = "Keyboard";
    private static final String COMBO = "Key combination";
    private static final String MOUSE = "Mouse button";
    private static final String WHEEL = "Mouse wheel";
    private static final String DOWN = "Press only";
    private static final String UP = "Release only";
    private static final String DOUBLE = "Double-click";
    private static final String[] DIRECTIONS = {"Scroll up", "Scroll down", "Scroll left", "Scroll right"};

    final JComboBox<String> type = new JComboBox<>();
    final JComboBox<JavaToLinuxKeymapping.KeyMapping> key = new JComboBox<>();
    final KeypressCapture capture = new KeypressCapture("");
    final JComboBox<String> action = new JComboBox<>();
    private final JLabel inputLabel = new JLabel();
    private final JPanel input = new JPanel(new CardLayout());
    private final JPanel inputRow = row(inputLabel, input);
    private final JLabel actionLabel = new JLabel("Action");
    private final Map<String, List<JavaToLinuxKeymapping.KeyMapping>> groups = SpecialKeyPanel.keyGroups();

    MacroEventPanel() {
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        EditorStyle.field(type);
        EditorStyle.field(key);
        EditorStyle.field(action);
        groups.put(KEY, groups.remove(SpecialKeyPanel.OTHER_KEYS));
        groups.put(MOUSE, JavaToLinuxKeymapping.mappings().stream()
                .filter(JavaToLinuxKeymapping.KeyMapping::isMouseButton).toList());
        type.addItem(KEY);
        type.addItem(COMBO);
        groups.keySet().stream().filter(group -> !KEY.equals(group)).forEach(type::addItem);
        type.addItem(WHEEL);
        key.setMaximumRowCount(18);
        key.setPrototypeDisplayValue(JavaToLinuxKeymapping.mappings().stream()
                .max(Comparator.comparingInt(mapping -> mapping.name().length())).orElseThrow());
        add(row(new JLabel("Event type"), type));
        input.add(key, KEY);
        input.add(capture, COMBO);
        add(inputRow);
        add(row(actionLabel, action));
        type.addActionListener(event -> updateChoices());
        updateChoices();
    }

    private static JPanel row(JLabel label, JComponent field) {
        JPanel row = new JPanel(new BorderLayout(0, 4));
        row.setBorder(BorderFactory.createEmptyBorder(0, 0, 10, 0));
        row.add(label, BorderLayout.NORTH);
        row.add(field, BorderLayout.CENTER);
        return row;
    }

    private void updateChoices() {
        String group = (String) type.getSelectedItem();
        boolean mouse = MOUSE.equals(group);
        boolean wheel = WHEEL.equals(group);
        boolean combo = COMBO.equals(group);
        capture.cancel();
        ((CardLayout) input.getLayout()).show(input, combo ? COMBO : KEY);
        inputLabel.setText(combo ? "Key combination" : mouse ? "Mouse button" : "Key");
        inputRow.setVisible(!wheel);
        key.removeAllItems();
        if (!wheel && !combo) groups.get(group).forEach(key::addItem);
        actionLabel.setText(wheel ? "Direction" : "Action");
        action.setModel(new DefaultComboBoxModel<>(wheel ? DIRECTIONS : mouse
                ? new String[]{"Click", DOUBLE, DOWN, UP}
                : new String[]{"Press and release", DOWN, UP}));
        revalidate();
        repaint();
    }

    List<String> steps() {
        if (WHEEL.equals(type.getSelectedItem())) {
            return List.of(switch (action.getSelectedIndex()) {
                case 0 -> "wv.1";
                case 1 -> "wv.-1";
                case 2 -> "wh.-1";
                case 3 -> "wh.1";
                default -> throw new IllegalArgumentException("Choose a scroll direction.");
            });
        }
        List<Integer> codes;
        if (COMBO.equals(type.getSelectedItem())) {
            codes = capture.codes();
        } else {
            var selected = (JavaToLinuxKeymapping.KeyMapping) key.getSelectedItem();
            if (selected == null) throw new IllegalArgumentException("Choose a key or button.");
            codes = List.of(selected.linuxCode());
        }
        List<String> steps = new ArrayList<>();
        if (!UP.equals(action.getSelectedItem())) {
            for (int code : codes) steps.add("kd." + code);
        }
        if (!DOWN.equals(action.getSelectedItem())) {
            for (int i = codes.size() - 1; i >= 0; i--) steps.add("ku." + codes.get(i));
        }
        if (DOUBLE.equals(action.getSelectedItem())) {
            steps.add("d.50");
            steps.add("kd." + codes.get(0));
            steps.add("ku." + codes.get(0));
        }
        return steps;
    }

    static List<String> showDialog(Component owner, int position) {
        MacroEventPanel picker = new MacroEventPanel();
        JPanel content = new JPanel(new BorderLayout(0, 12));
        content.add(picker, BorderLayout.CENTER);
        content.add(new JLabel(position == 0 ? "Add to the end of the sequence." : "Insert after step " + position + "."),
                BorderLayout.SOUTH);
        String[] options = {"Add event", "Cancel"};
        while (JOptionPane.showOptionDialog(owner, content, "Add macro event", JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE, null, options, options[0]) == 0) {
            try { return picker.steps(); }
            catch (IllegalArgumentException e) {
                JOptionPane.showMessageDialog(owner, e.getMessage(), "Macro event", JOptionPane.ERROR_MESSAGE);
            }
        }
        return List.of();
    }
}
