package com.booker.g13;

import java.awt.*;
import java.awt.dnd.DragSource;
import java.awt.event.*;
import java.io.IOException;
import java.util.*;
import javax.swing.*;

/** Reusable profile commands; assignment only stores a reference to the selected command. */
public class KeybindPanel extends JPanel {
    private final DefaultListModel<Properties> commands = new DefaultListModel<>();
    private final JList<Properties> list = new JList<>(commands) {
        // Clip long names inside the viewport so the action chip stays in view.
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
    };
    private Properties draggedCommand;
    private static final String DRAG_HINT = "Drag a command onto a button";
    private final JLabel selectedKey = new JLabel(DRAG_HINT);
    private final JButton assign = new JButton("Assign to button");
    private final JButton unassign = new JButton("Unassign button");
    private final JButton color = new JButton("Screen color…");
    private final JComboBox<String> joystick = new JComboBox<>(new String[]{"Mapped keys", "Analog joystick"});
    private Properties[] layouts;
    private Properties bindings;
    private int bank;
    private Key key;
    private boolean loading;
    private boolean quickAssignment;
    java.util.function.BiFunction<Properties, CommandEditor.Assignments, Properties> commandEditor =
            (original, assignments) -> CommandEditor.show(this, original, quickAssignment, assignments);
    public KeybindPanel() {
        super(new BorderLayout(8, 10)); setBorder(UiTheme.sectionBorder("Commands"));
        JPanel settings = new JPanel(new GridLayout(0, 1, 6, 6));
        settings.add(color); settings.add(joystick); settings.add(selectedKey);
        add(settings, BorderLayout.NORTH);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setCellRenderer(new CommandListRenderer());
        list.addListSelectionListener(e -> assign.setEnabled(key != null && list.getSelectedValue() != null && !list.getSelectedValue().containsKey("unsupported")));
        list.addMouseListener(new MouseAdapter() {
            private void popup(MouseEvent e) {
                if (!e.isPopupTrigger()) return;
                int index = list.locationToIndex(e.getPoint());
                if (index < 0 || !list.getCellBounds(index, index).contains(e.getPoint())) return;
                list.setSelectedIndex(index);
                associationMenu(list.getSelectedValue()).show(list, e.getX(), e.getY());
            }
            @Override public void mousePressed(MouseEvent e) { popup(e); }
            @Override public void mouseReleased(MouseEvent e) { popup(e); }
            @Override public void mouseClicked(MouseEvent e) {
                int index = list.locationToIndex(e.getPoint());
                if (SwingUtilities.isLeftMouseButton(e) && e.getClickCount() == 2 && index >= 0
                        && list.getCellBounds(index, index).contains(e.getPoint())) { list.setSelectedIndex(index); edit(false); }
            }
        });
        add(new JScrollPane(list), BorderLayout.CENTER);
        JPanel buttons = new JPanel(new GridLayout(0, 2, 6, 6));
        JButton create = new JButton("New command…"), edit = new JButton("Edit command…"), delete = new JButton("Delete command");
        buttons.add(create); buttons.add(edit); buttons.add(delete); buttons.add(new JLabel()); buttons.add(assign); buttons.add(unassign); add(buttons, BorderLayout.SOUTH);
        create.addActionListener(e -> edit(true)); edit.addActionListener(e -> edit(false)); delete.addActionListener(e -> delete());
        assign.addActionListener(e -> assignCommand(key, list.getSelectedValue()));
        unassign.addActionListener(e -> unassignKey());
        joystick.addActionListener(e -> { if (!loading && bindings != null) { bindings.setProperty("stick", joystick.getSelectedIndex() == 1 ? "absolute" : "keys"); save(); } });
        color.addActionListener(e -> {
            if (bindings == null) return;
            Properties edited = bindings;
            Color chosen = ScreenColorPicker.showDialog(this, "Screen color", layoutColor());
            if (chosen != null && bindings == edited) {
                bindings.setProperty("color", ScreenColorPicker.rgb(chosen));
                showLayoutColor();
                save();
            }
        });
        setSelectedKey(null);
    }
    Color layoutColor() {
        Color value = ScreenColorPicker.parse(bindings.getProperty("color"));
        return value == null ? Color.WHITE : value;
    }

    private void showLayoutColor() {
        Color current = layoutColor();
        color.setIcon(new ScreenColorPicker.Swatch(current));
        color.setToolTipText("Screen color " + ScreenColorPicker.hex(current));
    }

    public void setBindings(int bank, Properties[] layouts) {
        this.layouts = layouts;
        this.bank = bank;
        this.bindings = layouts[bank];
        showLayoutColor();
        loading = true;
        joystick.setSelectedIndex("absolute".equals(bindings.getProperty("stick")) ? 1 : 0); loading = false;
        reloadCommands(); setSelectedKey(null);
    }
    void reloadCommands() {
        String selected = list.getSelectedValue() == null ? "" : list.getSelectedValue().getProperty("id");
        try { commands.clear(); for (Properties p : CommandStore.load(Configs.getConfigDir())) { commands.addElement(p); if (selected.equals(p.getProperty("id"))) list.setSelectedValue(p, true); } }
        catch (IOException e) { error(e); }
    }
    public void setSelectedKey(Key key) {
        this.key = key; selectedKey.setText(key == null ? DRAG_HINT : "Selected: " + ImageMap.keyName(key));
        updateUnassignButton();
        assign.setEnabled(key != null && list.getSelectedValue() != null && !list.getSelectedValue().containsKey("unsupported"));
        if (key != null && bindings != null) {
            String reference = bindings.getProperty("G" + key.getG13KeyCode(), "");
            if (reference.startsWith("q,")) for (int i = 0; i < commands.size(); i++) if (reference.substring(2).equals(commands.get(i).getProperty("id"))) { list.setSelectedIndex(i); list.ensureIndexIsVisible(i); break; }
        }
    }
    Properties commandById(String id) {
        for (int i = 0; i < commands.size(); i++)
            if (id.equals(commands.get(i).getProperty("id"))) return commands.get(i);
        return null;
    }

    Properties assignedCommand() {
        if (key == null || bindings == null) return null;
        String reference = bindings.getProperty("G" + key.getG13KeyCode(), "");
        return reference.startsWith("q,") ? commandById(reference.substring(2)) : null;
    }
    void editKeyCommand(Key selected) {
        setSelectedKey(selected);
        if (selected == null) return;
        Properties command = assignedCommand();
        quickAssignment = true;
        try { edit(command, command == null); } finally { quickAssignment = false; }
    }
    JPopupMenu associationMenu(Properties command) {
        JPopupMenu menu = new JPopupMenu();
        JMenuItem remove = new JMenuItem("Remove command association");
        remove.setEnabled(command != null && command == assignedCommand());
        remove.addActionListener(e -> unassignKey());
        menu.add(remove);
        return menu;
    }
    private void updateUnassignButton() {
        unassign.setEnabled(key != null && bindings != null && bindings.containsKey("G" + key.getG13KeyCode()));
    }

    private void unassignKey() {
        if (key != null && bindings != null) { bindings.remove("G" + key.getG13KeyCode()); updateUnassignButton(); save(); }
    }

    private static boolean accepts(Key target, Properties command) {
        if (target == null || command == null || command.containsKey("unsupported")) return false;
        int code = target.getG13KeyCode();
        return !"joystick".equals(command.getProperty("action")) || (code >= 35 && code <= 39);
    }

    private boolean assignCommand(Key target, Properties command) {
        if (bindings == null || target == null || command == null || command.containsKey("unsupported")) return false;
        if (!accepts(target, command)) {
            JOptionPane.showMessageDialog(this, "Assign a joystick command to a joystick direction or its press button.");
            return false;
        }
        Properties updated = (Properties) bindings.clone();
        boolean analog = "joystick".equals(command.getProperty("action")) && target.getG13KeyCode() >= 36;
        if (analog) updated.setProperty("stick", "absolute");
        updated.setProperty("G" + target.getG13KeyCode(), "q," + command.getProperty("id"));
        try {
            Configs.saveBindings(bank, updated);
        } catch (IOException e) {
            error(e);
            return false;
        }
        bindings.putAll(updated);
        updateUnassignButton();
        if (analog) {
            loading = true;
            joystick.setSelectedIndex(1);
            loading = false;
        }
        firePropertyChange("bindingsSaved", false, true);
        return true;
    }

    void enableCommandDrag(ImageMap map) {
        // Let Swing recognize a list drag, but keep this in-app gesture local.
        // A native drag can override our cursor even after the key accepts the drop.
        list.setTransferHandler(new TransferHandler() {
            @Override public int getSourceActions(JComponent source) { return COPY; }
            @Override public void exportAsDrag(JComponent source, InputEvent event, int action) {
                Properties command = list.getSelectedValue();
                if (command == null || command.containsKey("unsupported")) return;
                draggedCommand = command;
                list.requestFocusInWindow();
                list.setAutoscrolls(false);
            }
        });
        if (!GraphicsEnvironment.isHeadless()) list.setDragEnabled(true);
        MouseAdapter gesture = new MouseAdapter() {
            @Override public void mouseDragged(MouseEvent event) {
                if (draggedCommand == null) return;
                Point point = SwingUtilities.convertPoint(list, event.getPoint(), map);
                Key target = dropTarget(map, point);
                Cursor cursor = target == null ? DragSource.DefaultCopyNoDrop : DragSource.DefaultCopyDrop;
                list.setCursor(cursor);
                map.setCursor(cursor);
                map.showDropTarget(target, point);
            }

            @Override public void mouseReleased(MouseEvent event) {
                if (draggedCommand == null) return;
                Point point = SwingUtilities.convertPoint(list, event.getPoint(), map);
                Key target = dropTarget(map, point);
                Properties command = draggedCommand;
                cancelDrag(map);
                if (target != null && assignCommand(target, command)) map.selectKey(target);
            }
        };
        list.addMouseMotionListener(gesture);
        list.addMouseListener(gesture);
        list.addFocusListener(new FocusAdapter() {
            @Override public void focusLost(FocusEvent event) { cancelDrag(map); }
        });
        list.addKeyListener(new KeyAdapter() {
            @Override public void keyPressed(KeyEvent event) {
                if (event.getKeyCode() == KeyEvent.VK_ESCAPE) cancelDrag(map);
            }
        });
    }

    private Key dropTarget(ImageMap map, Point point) {
        if (!map.isVisible() || !map.contains(point) || draggedCommand != list.getSelectedValue()) return null;
        Key target = map.keyAtComponent(point);
        return accepts(target, draggedCommand) ? target : null;
    }

    private void cancelDrag(ImageMap map) {
        if (draggedCommand == null) return;
        draggedCommand = null;
        list.setAutoscrolls(true);
        list.setCursor(null);
        map.setCursor(null);
        map.showDropTarget(null, null);
    }

    private void edit(boolean create) {
        if (!create && list.getSelectedValue() == null) return;
        edit(create ? null : list.getSelectedValue(), false);
    }
    private void edit(Properties original, boolean assignAfterSave) {
        boolean create = original == null;
        if (create) original = new Properties();
        if (create) original.setProperty("id", UUID.randomUUID().toString());
        String id = original.getProperty("id");
        CommandEditor.Assignments assignments = create ? null : new CommandEditor.Assignments(layouts, id);
        Properties edited = commandEditor.apply(original, assignments);
        if (edited == null) return;
        Set<CommandStore.Assignment> removals = assignments == null ? Set.of() : assignments.removed;
        try {
            CommandStore.save(Configs.getConfigDir(), edited, removals);
            // The preview and the editor share the cached M1–M3 banks.
            for (var assignment : removals)
                assignment.removeFrom(layouts[assignment.bank()], id);
            reloadCommands();
            updateUnassignButton();
            for (int i = 0; i < commands.size(); i++) if (edited.getProperty("id").equals(commands.get(i).getProperty("id"))) { list.setSelectedIndex(i); list.ensureIndexIsVisible(i); break; }
            if (assignAfterSave) assignCommand(key, edited);
            firePropertyChange("bindingsSaved", false, true); }
        catch (IOException e) { error(e); }
    }
    private void delete() {
        Properties command = list.getSelectedValue(); if (command == null) return;
        String reference = "q," + command.getProperty("id");
        try {
            for (int i = 0; i < 3; i++) if (Configs.loadBindings(i).containsValue(reference)) { JOptionPane.showMessageDialog(this, "Unassign this command from M1–M3 before deleting it."); return; }
            if (JOptionPane.showConfirmDialog(this, "Delete command “" + command.getProperty("name") + "”?", "Delete command", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
            Properties compatibilityBank = Configs.loadBindings(3);
            compatibilityBank.entrySet().removeIf(entry -> reference.equals(entry.getValue()));
            Configs.saveBindings(3, compatibilityBank);
            java.nio.file.Files.delete(Configs.getConfigDir().resolve("commands").resolve(command.getProperty("id") + ".properties")); reloadCommands();
        } catch (IOException e) { error(e); }
    }
    private void save() { try { Configs.saveBindings(bank, bindings); firePropertyChange("bindingsSaved", false, true); } catch (IOException e) { error(e); } }
    private void error(Exception e) { JOptionPane.showMessageDialog(this, e.getMessage(), "Command error", JOptionPane.ERROR_MESSAGE); }
}
