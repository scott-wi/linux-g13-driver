package com.booker.g13;

import java.awt.*;
import java.awt.event.*;
import java.util.*;
import javax.swing.*;

/** Modal, staged command editing: Cancel never writes profile data. */
final class CommandEditor {
    private CommandEditor() {}
    record View(JPanel panel, java.util.function.Supplier<Properties> commit, MacroEditorPanel macro,
                KeypressCapture capture, boolean quickCapture) {}

    /** Changes stay in the dialog until the command passes validation and is saved. */
    static final class Assignments extends JPanel {
        final Set<CommandStore.Assignment> removed = new HashSet<>();

        Assignments(Properties[] layouts, String id) {
            super(new BorderLayout(0, 8));
            setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(0, 1, 0, 0, UIManager.getColor("Separator.foreground")),
                    BorderFactory.createEmptyBorder(0, 16, 0, 0)));
            JLabel title = new JLabel("Assigned buttons");
            title.setFont(title.getFont().deriveFont(Font.BOLD));
            add(title, BorderLayout.NORTH);
            int gap = 6;
            JPanel rows = new JPanel(new GridLayout(0, 1, 0, gap));
            JLabel empty = new JLabel("No buttons assigned", SwingConstants.CENTER);
            empty.setForeground(UiTheme.muted());
            String reference = "q," + id;
            var keys = Key.getAllMasks().stream().sorted(Comparator.comparingInt(Key::getG13KeyCode)).toList();
            for (int bank = 0; bank < 3; bank++) {
                for (Key key : keys) {
                    var assignment = new CommandStore.Assignment(bank, key.getG13KeyCode());
                    if (!reference.equals(layouts[bank].getProperty(assignment.property()))) continue;
                    JPanel row = new JPanel(new BorderLayout(12, 0));
                    String label = "M" + (bank + 1) + " · " + ImageMap.keyName(key);
                    row.add(new JLabel(label), BorderLayout.CENTER);
                    JButton remove = EditorButton.tool(EditorButton.Glyph.REMOVE, "Remove " + label);
                    remove.getAccessibleContext().setAccessibleName("Remove " + label);
                    remove.addActionListener(event -> {
                        removed.add(assignment);
                        rows.remove(row);
                        if (rows.getComponentCount() == 0) rows.add(empty);
                        rows.revalidate();
                        rows.repaint();
                    });
                    row.add(remove, BorderLayout.LINE_END);
                    rows.add(row);
                }
            }
            if (rows.getComponentCount() == 0) {
                add(empty, BorderLayout.CENTER);
                return;
            }
            JPanel holder = new JPanel(new BorderLayout());
            holder.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 6));
            holder.add(rows, BorderLayout.NORTH);
            JScrollPane scroll = new JScrollPane(holder, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                    ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
            scroll.setBorder(null);
            EditorStyle.verticalScroll(scroll);
            int step = rows.getComponent(0).getPreferredSize().height + gap;
            scroll.getVerticalScrollBar().setUnitIncrement(step);
            int width = holder.getPreferredSize().width + scroll.getVerticalScrollBar().getPreferredSize().width;
            scroll.setPreferredSize(new Dimension(width, Math.min(5, rows.getComponentCount()) * step));
            add(scroll, BorderLayout.CENTER);
            JLabel hint = new JLabel("Removals apply on save.");
            hint.setForeground(UiTheme.muted());
            add(hint, BorderLayout.SOUTH);
        }
    }

    static Properties show(Component owner, Properties original, boolean quickAssignment, Assignments assignments) {
        View view = build(original, quickAssignment, assignments);
        JDialog dialog = new JDialog(SwingUtilities.getWindowAncestor(owner), "Edit command", Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        Properties[] result = new Properties[1];
        JPanel content = new JPanel(new BorderLayout(12, 12));
        content.setBorder(BorderFactory.createEmptyBorder(16, 18, 14, 18));
        content.add(view.panel(), BorderLayout.CENTER);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        JButton cancel = new EditorButton("Cancel", null);
        JButton save = new EditorButton("Save command", null);
        save.setForeground(UiTheme.isDark() ? new Color(0x101B2C) : Color.WHITE);
        save.setFont(save.getFont().deriveFont(Font.BOLD));
        cancel.setVerifyInputWhenFocusTarget(false);
        buttons.add(cancel); buttons.add(save); content.add(buttons, BorderLayout.SOUTH);
        cancel.addActionListener(event -> dialog.dispose());
        save.addActionListener(event -> {
            if (!view.macro().finishDelay()) return;
            try { result[0] = view.commit().get(); dialog.dispose(); }
            catch (IllegalArgumentException error) { JOptionPane.showMessageDialog(dialog, error.getMessage(), "Command error", JOptionPane.ERROR_MESSAGE); }
        });
        dialog.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowOpened(java.awt.event.WindowEvent event) {
                if (quickAssignment) SwingUtilities.invokeLater(() -> beginQuickAssignment(view, () -> save.doClick()));
            }
            @Override public void windowClosed(java.awt.event.WindowEvent event) {
                if (view.macro().isRecording()) view.macro().startStopRecording();
            }
        });
        content.registerKeyboardAction(event -> dialog.dispose(), KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_IN_FOCUSED_WINDOW);
        dialog.setContentPane(content); dialog.getRootPane().setDefaultButton(save);
        dialog.setResizable(true);
        Runnable resize = () -> {
            dialog.setMinimumSize(null);
            dialog.pack();
            Insets frame = dialog.getInsets();
            Dimension min = content.getMinimumSize();
            dialog.setMinimumSize(new Dimension(Math.max(600, min.width + frame.left + frame.right),
                    Math.max(260, min.height + frame.top + frame.bottom)));
        };
        view.panel().addPropertyChangeListener("commandType", event -> resize.run());
        resize.run();
        dialog.setLocationRelativeTo(owner); dialog.setVisible(true);
        return result[0];
    }
    static void beginQuickAssignment(View view, Runnable apply) {
        if (!view.quickCapture()) return;
        view.capture().onCaptured = apply; view.capture().start();
    }
    static View build(Properties original) { return build(original, false); }
    static View build(Properties original, boolean quickAssignment) { return build(original, quickAssignment, null); }
    static View build(Properties original, boolean quickAssignment, Assignments assignments) {
        Properties draft = new Properties(); draft.putAll(original);
        JTextField name = new JTextField(draft.getProperty("name", "New command"), 28);
        JComboBox<String> type = new JComboBox<>(new String[]{"Keypress", "Mouse", "Special Key", "Macro", "Switch layout", "Joystick"});
        if (draft.containsKey("unsupported")) type.addItem("Unsupported Windows command");
        String action = draft.getProperty("action", "");
        int code = -1;
        if (action.startsWith("p,k.")) try { code = Integer.parseInt(action.substring(4)); } catch (NumberFormatException ignored) {}
        int initial = draft.containsKey("unsupported") ? 6 : action.equals("s") ? 3
            : action.startsWith("b,") ? 4 : action.equals("joystick") ? 5 : code >= 272 && code <= 279 ? 1
            : code > 0 && (code >= 183 && code <= 194 || code == 99 || code >= 102 && code <= 119
                || JavaToLinuxKeymapping.C_CODE_TO_DATA.get(code) == null
                || JavaToLinuxKeymapping.C_CODE_TO_DATA.get(code).javaCode() < 0) ? 2 : 0;
        type.setSelectedIndex(initial);
        boolean quickCapture = quickAssignment && initial == 0;
        KeypressCapture capture = new KeypressCapture(action);
        JComboBox<JavaToLinuxKeymapping.KeyMapping> mouse = new JComboBox<>(JavaToLinuxKeymapping.mappings().stream()
                .filter(JavaToLinuxKeymapping.KeyMapping::isMouseButton).toArray(JavaToLinuxKeymapping.KeyMapping[]::new));
        if (code >= 272 && code <= 279) mouse.setSelectedItem(JavaToLinuxKeymapping.C_CODE_TO_DATA.get(code));
        SpecialKeyPanel special = new SpecialKeyPanel(action);
        JComboBox<String> bank = new JComboBox<>(new String[]{"M1", "M2", "M3"});
        if (action.startsWith("b,")) bank.setSelectedIndex(Integer.parseInt(action.substring(2)));
        MacroEditorPanel macro = new MacroEditorPanel(); macro.editDraft(draft);
        JComboBox<String> playback = new JComboBox<>(new String[]{"Once", "While held", "Toggle on / off", "Fixed count"});
        playback.setSelectedIndex(switch (draft.getProperty("repeatmode", "none")) { case "pressed" -> 1; case "toggle" -> 2; case "count" -> 3; default -> 0; });
        JSpinner delay = new JSpinner(new SpinnerNumberModel(Integer.parseInt(draft.getProperty("repeatdelay", "0")), 0, 60000, 1));
        JSpinner count = new JSpinner(new SpinnerNumberModel(Math.max(2, Integer.parseInt(draft.getProperty("repeatcount", "2"))), 2, 100000, 1));
        JPanel macroCard = new JPanel(new BorderLayout(8, 8));
        macroCard.add(macro, BorderLayout.CENTER);
        EditorStyle.field(playback);
        EditorStyle.field(delay);
        EditorStyle.field(count);
        EditorStyle.field(mouse);
        EditorStyle.field(bank);
        JPanel repeat = new JPanel(new FlowLayout(FlowLayout.LEADING, 8, 0));
        repeat.add(label("Playback", playback));
        repeat.add(playback);
        JLabel delayLabel = label("Repeat delay (ms)", delay);
        JLabel countLabel = label("Count", count);
        repeat.add(delayLabel);
        repeat.add(delay);
        repeat.add(countLabel);
        repeat.add(count);
        MacroColor macroColor = new MacroColor(draft.getProperty("color"));
        JPanel settings = new JPanel(new BorderLayout(0, 8));
        settings.add(repeat, BorderLayout.NORTH);
        settings.add(macroColor, BorderLayout.SOUTH);
        macroCard.add(settings, BorderLayout.SOUTH);
        // Reserve one row for the widest mode before hiding unused repeat controls.
        int macroWidth = Math.max(650, macroCard.getPreferredSize().width);
        Runnable updatePlayback = () -> {
            boolean repeats = playback.getSelectedIndex() != 0;
            boolean fixed = playback.getSelectedIndex() == 3;
            delayLabel.setVisible(repeats);
            delay.setVisible(repeats);
            countLabel.setVisible(fixed);
            count.setVisible(fixed);
            repeat.revalidate();
            repeat.repaint();
        };
        playback.addActionListener(e -> updatePlayback.run());
        updatePlayback.run();
        JPanel cards = new JPanel(new CardLayout());
        JPanel keyControls = new JPanel(new BorderLayout(8, 12));
        capture.setPreferredSize(new Dimension(400, 90)); keyControls.add(capture, BorderLayout.CENTER);
        keyControls.add(new JLabel(quickCapture ? "Release all keys to assign. Cancel leaves the button unchanged."
                : "Capture a key or combo, then Save command to apply."), BorderLayout.SOUTH);
        JPanel keyCard = new JPanel(new BorderLayout()); keyCard.add(keyControls, BorderLayout.NORTH);
        cards.add(keyCard, "0");
        JPanel mouseCard = new JPanel(new BorderLayout(8, 8)); mouseCard.add(new JLabel("Mouse button"), BorderLayout.NORTH);
        mouseCard.add(mouse, BorderLayout.CENTER);
        JPanel mouseWrapper = new JPanel(new BorderLayout()); mouseWrapper.add(mouseCard, BorderLayout.NORTH);
        cards.add(mouseWrapper, "1"); cards.add(special, "2"); cards.add(macroCard, "3");
        JPanel bankCard = new JPanel(new BorderLayout()); bankCard.add(bank, BorderLayout.NORTH); cards.add(bankCard, "4");
        cards.add(new JLabel("Assign to the joystick directions or press button."), "5");
        JTextArea unsupported = new JTextArea("This Windows command is preserved but cannot run on this device. Choose another command type to replace its behavior.");
        unsupported.setEditable(false); unsupported.setLineWrap(true); unsupported.setWrapStyleWord(true); cards.add(unsupported, "6");
        JPanel metadata = new JPanel(new BorderLayout(12, 0));
        metadata.add(field("Command name", name), BorderLayout.CENTER);
        JPanel choices = new JPanel(new BorderLayout(12, 0));
        choices.add(field("Command type", type), BorderLayout.CENTER);
        JPanel format = field("Macro type", macro.macroType);
        choices.add(format, BorderLayout.LINE_END);
        metadata.add(choices, BorderLayout.LINE_END);
        JPanel panel = new JPanel(new BorderLayout(18, 14));
        panel.add(metadata, BorderLayout.NORTH);
        panel.add(cards, BorderLayout.CENTER);
        if (assignments != null) panel.add(assignments, BorderLayout.LINE_END);
        Runnable showType = () -> {
            capture.cancel();
            format.setVisible(type.getSelectedIndex() == 3);
            ((CardLayout)cards.getLayout()).show(cards, "" + type.getSelectedIndex());
            boolean isMacro = type.getSelectedIndex() == 3;
            cards.setMinimumSize(isMacro ? new Dimension(macroWidth, 300) : new Dimension(500, 80));
            cards.setPreferredSize(new Dimension(isMacro ? macroWidth : 560,
                    switch (type.getSelectedIndex()) { case 0 -> 140; case 2 -> 160; case 3 -> 480 + macroColor.getPreferredSize().height + 8; default -> 80; }));
            panel.revalidate(); panel.firePropertyChange("commandType", -1, type.getSelectedIndex());
        };
        type.addActionListener(e -> showType.run()); showType.run();
        if (draft.containsKey("unsupported")) {
            JTextArea warning = new JTextArea("Windows command preserved: " + draft.getProperty("unsupported") + ". Choose a supported type to replace its behavior.");
            warning.setEditable(false); warning.setLineWrap(true); warning.setWrapStyleWord(true); panel.add(warning, BorderLayout.SOUTH);
        }
        return new View(panel, () -> {
                if (macro.isRecording()) throw new IllegalArgumentException("Stop recording before saving the command.");
                try { delay.commitEdit(); count.commitEdit(); }
                catch (java.text.ParseException error) { throw new IllegalArgumentException("Enter valid numeric playback settings."); }

                switch (type.getSelectedIndex()) {
                    case 0 -> draft.setProperty("action", capture.action());
                    case 1 -> draft.setProperty("action", "p,k." + ((JavaToLinuxKeymapping.KeyMapping)mouse.getSelectedItem()).linuxCode());
                    case 2 -> draft.setProperty("action", special.action());
                    case 3 -> {
                        macro.commitDraft(); validateSequence(draft.getProperty("sequence", ""));
                        draft.setProperty("action", "s");
                        macroColor.save(draft);
                        draft.setProperty("repeatmode", new String[]{"none", "pressed", "toggle", "count"}[playback.getSelectedIndex()]);
                        draft.setProperty("repeatdelay", delay.getValue().toString()); draft.setProperty("repeatcount", count.getValue().toString());
                    }
                    case 4 -> draft.setProperty("action", "b," + bank.getSelectedIndex());
                    case 5 -> draft.setProperty("action", "joystick");
                }
                String commandName = name.getText().strip();
                if (commandName.isEmpty() || commandName.equals("New command")
                        || quickAssignment && commandName.equals(CommandStore.bindingName(action))) commandName = CommandStore.bindingName(draft.getProperty("action"));
                draft.setProperty("name", commandName);
                if (type.getSelectedIndex() != 6) draft.remove("unsupported");
                return draft;
        }, macro, capture, quickCapture);
    }

    static final class MacroColor extends JPanel {
        private final JButton choose = new JButton();
        private final JButton clear = new JButton("Clear color");
        private Color selected;

        MacroColor(String value) {
            super(new FlowLayout(FlowLayout.LEADING, 8, 0));
            add(label("LCD color while running", choose));
            add(choose);
            add(clear);
            choose.addActionListener(event -> {
                Color color = ScreenColorPicker.showDialog(this, "Macro LCD color", selected);
                if (color != null) select(color);
            });
            clear.addActionListener(event -> select(null));
            select(ScreenColorPicker.parse(value));
        }

        void select(Color color) {
            selected = color;
            choose.setText(color == null ? "Choose color…" : ScreenColorPicker.hex(color) + "…");
            choose.setIcon(new ScreenColorPicker.Swatch(color));
            choose.setToolTipText(color == null ? "No macro color" : "Change LCD color");
            clear.setEnabled(color != null);
        }

        void save(Properties draft) {
            if (selected == null) draft.remove("color");
            else draft.setProperty("color", ScreenColorPicker.rgb(selected));
        }
    }
    private static JLabel label(String text, JComponent component) {
        JLabel label = new JLabel(text);
        label.setLabelFor(component);
        label.setForeground(UiTheme.muted());
        return label;
    }

    private static JPanel field(String text, JComponent component) {
        EditorStyle.field(component);
        JPanel field = new JPanel(new BorderLayout(0, 5));
        field.add(label(text, component), BorderLayout.NORTH);
        field.add(component, BorderLayout.CENTER);
        return field;
    }

    static void validateSequence(String sequence) {
        if (sequence.isBlank()) throw new IllegalArgumentException("Add an event, record a macro, or enter text first.");
        Set<Integer> held = new HashSet<>();
        for (String token : sequence.split(",")) {
            String[] step = token.split("\\.");
            if (step.length != 2) throw new IllegalArgumentException("Invalid macro step.");
            int value = Integer.parseInt(step[1]);
            switch (step[0]) {
                case "kd" -> { if (value < 1 || value > 767 || !held.add(value)) throw new IllegalArgumentException("Macro has duplicate or invalid key presses."); }
                case "ku" -> { if (!held.remove(value)) throw new IllegalArgumentException("Macro releases a key that was not pressed."); }
                case "d" -> { if (value < 0 || value > 60000) throw new IllegalArgumentException("Delays must be 0–60000 ms."); }
                case "wv", "wh" -> { if (value != -1 && value != 1) throw new IllegalArgumentException("Wheel steps must be -1 or 1."); }
                default -> throw new IllegalArgumentException("Invalid macro step.");
            }
        }
        if (!held.isEmpty()) throw new IllegalArgumentException("Macro has keys without a matching release.");
    }
}
