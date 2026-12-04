package com.booker.g13;

import java.awt.*;
import java.awt.event.*;
import java.util.*;
import javax.swing.*;

/** Modal, staged command editing: Cancel never writes profile data. */
final class CommandEditor {
    private CommandEditor() {}
    record View(JPanel panel, java.util.function.Supplier<Properties> commit, MacroEditorPanel macro) {}
    static Properties show(Component owner, Properties original) {
        View view = build(original);
        JDialog dialog = new JDialog(SwingUtilities.getWindowAncestor(owner), "Edit command", Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        Properties[] result = new Properties[1];
        JPanel content = new JPanel(new BorderLayout(12, 12));
        content.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        content.add(view.panel(), BorderLayout.CENTER);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        JButton cancel = new JButton("Cancel"), save = new JButton("Save command");
        buttons.add(cancel); buttons.add(save); content.add(buttons, BorderLayout.SOUTH);
        cancel.addActionListener(event -> dialog.dispose());
        save.addActionListener(event -> {
            try { result[0] = view.commit().get(); dialog.dispose(); }
            catch (IllegalArgumentException error) { JOptionPane.showMessageDialog(dialog, error.getMessage(), "Command error", JOptionPane.ERROR_MESSAGE); }
        });
        dialog.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowClosed(java.awt.event.WindowEvent event) {
                if (view.macro().isRecording()) view.macro().startStopRecording();
            }
        });
        content.registerKeyboardAction(event -> dialog.dispose(), KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_IN_FOCUSED_WINDOW);
        dialog.setContentPane(content); dialog.getRootPane().setDefaultButton(save);
        dialog.setMinimumSize(new Dimension(600, 500)); dialog.setResizable(true); dialog.pack();
        dialog.setLocationRelativeTo(owner); dialog.setVisible(true);
        return result[0];
    }
    /** Focus stays here while capturing, so Tab, Enter, Space and Escape are keys too. */
    static final class KeyCaptureButton extends JButton {
        private final JComboBox<JavaToLinuxKeymapping.KeyMapping> keys;
        private boolean capturing;
        private int pressed = KeyEvent.VK_UNDEFINED;
        KeyCaptureButton(JComboBox<JavaToLinuxKeymapping.KeyMapping> keys) {
            super("Press a key…");
            this.keys = keys;
            setToolTipText("Click, then press one keyboard key. Click again or move focus to cancel.");
            addActionListener(e -> {
                if (capturing) stop();
                else { capturing = true; pressed = KeyEvent.VK_UNDEFINED; setFocusTraversalKeysEnabled(false); setText("Press a key now…"); requestFocusInWindow(); }
            });
            addFocusListener(new FocusAdapter() {
                @Override public void focusLost(FocusEvent e) { stop(); }
            });
        }
        private void stop() {
            capturing = false; pressed = KeyEvent.VK_UNDEFINED;
            setFocusTraversalKeysEnabled(true); setText("Press a key…");
        }
        @Override protected void processKeyEvent(KeyEvent event) {
            if (!capturing) { super.processKeyEvent(event); return; }
            event.consume();
            if (event.getID() == KeyEvent.KEY_PRESSED && pressed == KeyEvent.VK_UNDEFINED) {
                var mapping = JavaToLinuxKeymapping.mappings().stream()
                        .filter(k -> k.javaCode() == event.getKeyCode() && k.javaLocation() == event.getKeyLocation())
                        .findFirst().orElseGet(() -> JavaToLinuxKeymapping.C_CODE_TO_DATA.get(JavaToLinuxKeymapping.keyEventToCCode(event)));
                if (mapping == null) { setText("Unknown key — try another…"); return; }
                keys.setSelectedItem(mapping); pressed = event.getKeyCode();
                setText("Selected: " + mapping.name() + " — release key");
            } else if (event.getID() == KeyEvent.KEY_RELEASED && event.getKeyCode() == pressed) stop();
        }
    }
    static View build(Properties original) {
        Properties draft = new Properties(); draft.putAll(original);
        JTextField name = new JTextField(draft.getProperty("name", "New command"), 28);
        JComboBox<String> type = new JComboBox<>(new String[]{"Keyboard / mouse / media", "Key combination", "Macro", "Switch layout", "Joystick"});
        if (draft.containsKey("unsupported")) type.addItem("Unsupported Windows command");
        String action = draft.getProperty("action", "p,k.1");
        int initial = draft.containsKey("unsupported") ? 5 : action.startsWith("c,") ? 1 : action.equals("s") ? 2 : action.startsWith("b,") ? 3 : action.equals("joystick") ? 4 : 0;
        type.setSelectedIndex(initial);
        JComboBox<JavaToLinuxKeymapping.KeyMapping> key = new JComboBox<>(JavaToLinuxKeymapping.mappings().toArray(JavaToLinuxKeymapping.KeyMapping[]::new));
        key.setMaximumRowCount(18);
        if (action.startsWith("p,k.")) try { key.setSelectedItem(JavaToLinuxKeymapping.C_CODE_TO_DATA.get(Integer.parseInt(action.substring(4)))); } catch (IllegalArgumentException ignored) {}
        DefaultListModel<JavaToLinuxKeymapping.KeyMapping> chordModel = new DefaultListModel<>();
        for (var mapping : JavaToLinuxKeymapping.mappings()) chordModel.addElement(mapping);
        JList<JavaToLinuxKeymapping.KeyMapping> chord = new JList<>(chordModel);
        chord.setVisibleRowCount(12);
        if (action.startsWith("c,")) {
            Set<Integer> codes = new HashSet<>();
            for (String code : action.substring(2).split(",")) codes.add(Integer.parseInt(code));
            for (int i = 0; i < chordModel.size(); i++) if (codes.contains(chordModel.get(i).linuxCode())) chord.addSelectionInterval(i, i);
        }
        JComboBox<String> bank = new JComboBox<>(new String[]{"M1", "M2", "M3"});
        if (action.startsWith("b,")) bank.setSelectedIndex(Integer.parseInt(action.substring(2)));
        MacroEditorPanel macro = new MacroEditorPanel(); macro.editDraft(draft);
        JComboBox<String> playback = new JComboBox<>(new String[]{"Once", "While held", "Toggle on / off", "Fixed count"});
        playback.setSelectedIndex(switch (draft.getProperty("repeatmode", "none")) { case "pressed" -> 1; case "toggle" -> 2; case "count" -> 3; default -> 0; });
        JSpinner delay = new JSpinner(new SpinnerNumberModel(Integer.parseInt(draft.getProperty("repeatdelay", "0")), 0, 60000, 1));
        JSpinner count = new JSpinner(new SpinnerNumberModel(Math.max(2, Integer.parseInt(draft.getProperty("repeatcount", "2"))), 2, 100000, 1));
        JPanel macroCard = new JPanel(new BorderLayout(8, 8)); macroCard.add(macro, BorderLayout.CENTER);
        JPanel repeat = new JPanel(new GridLayout(0, 2, 8, 8));
        repeat.add(new JLabel("Playback")); repeat.add(playback);
        repeat.add(new JLabel("Repeat delay (ms)")); repeat.add(delay);
        repeat.add(new JLabel("Repeat count")); repeat.add(count);
        macroCard.add(repeat, BorderLayout.SOUTH);
        playback.addActionListener(e -> { count.setEnabled(playback.getSelectedIndex() == 3); delay.setEnabled(playback.getSelectedIndex() != 0); });
        count.setEnabled(playback.getSelectedIndex() == 3); delay.setEnabled(playback.getSelectedIndex() != 0);
        JPanel cards = new JPanel(new CardLayout(8, 8));
        KeyCaptureButton capture = new KeyCaptureButton(key);
        JPanel keyControls = new JPanel(new BorderLayout(8, 8));
        keyControls.add(key, BorderLayout.NORTH); keyControls.add(capture, BorderLayout.CENTER);
        keyControls.add(new JLabel("Capture one key; use Key combination for shortcuts."), BorderLayout.SOUTH);
        JPanel keyCard = new JPanel(new BorderLayout()); keyCard.add(keyControls, BorderLayout.NORTH);
        cards.add(keyCard, "0"); cards.add(new JScrollPane(chord), "1"); cards.add(macroCard, "2");
        JPanel bankCard = new JPanel(new BorderLayout()); bankCard.add(bank, BorderLayout.NORTH); cards.add(bankCard, "3");
        cards.add(new JLabel("Assign to the joystick directions or press button."), "4");
        JTextArea unsupported = new JTextArea("This Windows command is preserved but cannot run on this device. Choose another command type to replace its behavior.");
        unsupported.setEditable(false); unsupported.setLineWrap(true); unsupported.setWrapStyleWord(true); cards.add(unsupported, "5");
        type.addActionListener(e -> ((CardLayout)cards.getLayout()).show(cards, "" + type.getSelectedIndex()));
        ((CardLayout)cards.getLayout()).show(cards, "" + initial);
        JPanel metadata = new JPanel(new GridLayout(0, 2, 8, 8));
        metadata.add(new JLabel("Command name")); metadata.add(name); metadata.add(new JLabel("Command type")); metadata.add(type);
        JPanel panel = new JPanel(new BorderLayout(12, 12)); panel.add(metadata, BorderLayout.NORTH); panel.add(cards, BorderLayout.CENTER);
        panel.setPreferredSize(new Dimension(650, 610));
        if (draft.containsKey("unsupported")) {
            JTextArea warning = new JTextArea("Windows command preserved: " + draft.getProperty("unsupported") + ". Choose a supported type to replace its behavior.");
            warning.setEditable(false); warning.setLineWrap(true); warning.setWrapStyleWord(true); panel.add(warning, BorderLayout.SOUTH);
        }
        return new View(panel, () -> {
                if (capture.capturing) throw new IllegalArgumentException("Release the captured key or cancel key capture before saving.");
                if (macro.isRecording()) throw new IllegalArgumentException("Stop recording before saving the command.");
                try { delay.commitEdit(); count.commitEdit(); }
                catch (java.text.ParseException error) { throw new IllegalArgumentException("Enter valid numeric playback settings."); }
                if (name.getText().isBlank()) throw new IllegalArgumentException("Enter a command name.");
                switch (type.getSelectedIndex()) {
                    case 0 -> draft.setProperty("action", "p,k." + ((JavaToLinuxKeymapping.KeyMapping)key.getSelectedItem()).linuxCode());
                    case 1 -> {
                        if (chord.isSelectionEmpty()) throw new IllegalArgumentException("Select the keys in the combination (Ctrl-click for multiple keys).");
                        draft.setProperty("action", "c," + chord.getSelectedValuesList().stream().map(v -> "" + v.linuxCode()).collect(java.util.stream.Collectors.joining(",")));
                    }
                    case 2 -> {
                        macro.commitDraft(); validateSequence(draft.getProperty("sequence", ""));
                        draft.setProperty("action", "s");
                        draft.setProperty("repeatmode", new String[]{"none", "pressed", "toggle", "count"}[playback.getSelectedIndex()]);
                        draft.setProperty("repeatdelay", delay.getValue().toString()); draft.setProperty("repeatcount", count.getValue().toString());
                    }
                    case 3 -> draft.setProperty("action", "b," + bank.getSelectedIndex());
                    case 4 -> draft.setProperty("action", "joystick");
                }
                draft.setProperty("name", name.getText().strip()); if (type.getSelectedIndex() != 5) draft.remove("unsupported");
                return draft;
        }, macro);
    }
    static void validateSequence(String sequence) {
        if (sequence.isBlank()) throw new IllegalArgumentException("Record a macro or enter text first.");
        Set<Integer> held = new HashSet<>();
        for (String token : sequence.split(",")) {
            String[] step = token.split("\\.");
            if (step.length != 2) throw new IllegalArgumentException("Invalid macro step.");
            int value = Integer.parseInt(step[1]);
            switch (step[0]) {
                case "kd" -> { if (value < 1 || value > 767 || !held.add(value)) throw new IllegalArgumentException("Macro has duplicate or invalid key presses."); }
                case "ku" -> { if (!held.remove(value)) throw new IllegalArgumentException("Macro releases a key that was not pressed."); }
                case "d" -> { if (value < 0 || value > 60000) throw new IllegalArgumentException("Delays must be 0–60000 ms."); }
                default -> throw new IllegalArgumentException("Invalid macro step.");
            }
        }
        if (!held.isEmpty()) throw new IllegalArgumentException("Macro has keys without a matching release.");
    }
}
