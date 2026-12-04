package com.booker.g13;

import java.awt.*;
import java.util.*;
import javax.swing.*;

/** Edits held combinations using the native c,<codes> encoding. */
final class ChordEditorPanel extends JPanel {
    private static final int[] MODIFIERS = {29, 97, 42, 54, 56, 100, 125, 126};
    final JComboBox<JavaToLinuxKeymapping.KeyMapping> primary = new JComboBox<>();
    final CommandEditor.KeyCaptureButton capture = new CommandEditor.KeyCaptureButton(primary);
    private final Map<Integer, JCheckBox> modifiers = new LinkedHashMap<>();
    final JList<JavaToLinuxKeymapping.KeyMapping> additional;
    private final String original;
    private final Set<Integer> originalCodes = new LinkedHashSet<>();
    private boolean invalidOriginal;

    ChordEditorPanel(String action) {
        super(new BorderLayout(8, 8));
        original = action.startsWith("c,") ? action : null;
        if (original != null) for (String token : action.substring(2).split(",", -1)) {
            try {
                int code = Integer.parseInt(token);
                if (code < 1 || code > 767 || !originalCodes.add(code)) invalidOriginal = true;
            } catch (NumberFormatException error) { invalidOriginal = true; }
        }
        var mappings = new ArrayList<>(JavaToLinuxKeymapping.mappings());
        for (int code : originalCodes) if (mappings.stream().noneMatch(k -> k.linuxCode() == code))
            mappings.add(new JavaToLinuxKeymapping.KeyMapping("Linux key " + code, code, -1));
        primary.addItem(null);
        for (var mapping : mappings) primary.addItem(mapping);
        primary.setMaximumRowCount(18);
        primary.setToolTipText("Choose or capture the primary key; leave blank for a modifiers-only combination.");
        JPanel top = new JPanel(new GridBagLayout());
        GridBagConstraints row = new GridBagConstraints();
        row.gridx = 0; row.gridy = GridBagConstraints.RELATIVE; row.weightx = 1;
        row.fill = GridBagConstraints.HORIZONTAL; row.insets = new Insets(4, 0, 4, 0);
        top.add(new JLabel("Primary key"), row);
        JPanel primaryRow = new JPanel(new BorderLayout(8, 8));
        primaryRow.add(primary, BorderLayout.CENTER); primaryRow.add(capture, BorderLayout.EAST);
        top.add(primaryRow, row);
        JPanel modifierPanel = new JPanel(new GridLayout(0, 2, 8, 8));
        for (int code : MODIFIERS) {
            String label = mappings.stream().filter(k -> k.linuxCode() == code).findFirst().orElseThrow().name();
            JCheckBox box = new JCheckBox(label, originalCodes.contains(code));
            modifiers.put(code, box); modifierPanel.add(box);
        }
        top.add(new JLabel("Modifiers (held until the G13 button is released)"), row); top.add(modifierPanel, row);
        add(top, BorderLayout.NORTH);
        var extraMappings = mappings.stream().filter(k -> !modifiers.containsKey(k.linuxCode())).toList();
        additional = new JList<>(extraMappings.toArray(JavaToLinuxKeymapping.KeyMapping[]::new));
        additional.setVisibleRowCount(6);
        boolean foundPrimary = false;
        for (int code : originalCodes) {
            if (modifiers.containsKey(code)) continue;
            var mapping = mappings.stream().filter(k -> k.linuxCode() == code).findFirst().orElseThrow();
            if (!foundPrimary) { primary.setSelectedItem(mapping); foundPrimary = true; }
            else additional.addSelectionInterval(extraMappings.indexOf(mapping), extraMappings.indexOf(mapping));
        }
        JPanel extras = new JPanel(new BorderLayout(8, 8));
        extras.add(new JLabel("Additional held keys (Ctrl-click to select or clear)"), BorderLayout.NORTH);
        extras.add(new JScrollPane(additional), BorderLayout.CENTER);
        add(extras, BorderLayout.CENTER);
        if (invalidOriginal) add(new JLabel("Invalid combination: replace this command before saving."), BorderLayout.SOUTH);
    }

    String action() {
        if (capture.isCapturing()) throw new IllegalArgumentException("Release the captured key or cancel key capture before saving.");
        if (invalidOriginal) throw new IllegalArgumentException("The imported combination contains duplicate or invalid keys. Choose another command type to replace it.");
        Set<Integer> codes = new LinkedHashSet<>();
        modifiers.forEach((code, box) -> { if (box.isSelected()) codes.add(code); });
        var key = (JavaToLinuxKeymapping.KeyMapping)primary.getSelectedItem();
        if (key != null) addCode(codes, key.linuxCode());
        for (var extra : additional.getSelectedValuesList()) addCode(codes, extra.linuxCode());
        if (codes.isEmpty()) throw new IllegalArgumentException("Choose at least one key or modifier.");
        // Preserve imported press/release order when viewing or renaming a command.
        if (original != null && codes.equals(originalCodes)) return original;
        return "c," + codes.stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(","));
    }
    private static void addCode(Set<Integer> codes, int code) {
        if (code < 1 || code > 767 || !codes.add(code))
            throw new IllegalArgumentException("The combination contains duplicate or invalid keys.");
    }
}
