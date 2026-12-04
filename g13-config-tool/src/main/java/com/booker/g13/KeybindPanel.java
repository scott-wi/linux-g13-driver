package com.booker.g13;

import java.awt.*;
import java.awt.event.*;
import java.io.IOException;
import java.util.*;
import javax.swing.*;

/** Reusable profile commands; assignment only stores a reference to the selected command. */
public class KeybindPanel extends JPanel {
    private final DefaultListModel<Properties> commands = new DefaultListModel<>();
    private final JList<Properties> list = new JList<>(commands);
    private final JLabel selectedKey = new JLabel("Select a keypad button to assign a command");
    private final JButton assign = new JButton("Assign to button");
    private final JButton unassign = new JButton("Unassign button");
    private final JComboBox<String> joystick = new JComboBox<>(new String[]{"Mapped keys", "Analog joystick"});
    private Properties bindings;
    private int bank;
    private Key key;
    private boolean loading;
    public KeybindPanel() {
        super(new BorderLayout(8, 10)); setBorder(UiTheme.sectionBorder("Commands"));
        JPanel settings = new JPanel(new GridLayout(0, 1, 6, 6));
        JButton color = new JButton("Screen color…"); settings.add(color); settings.add(joystick); settings.add(selectedKey);
        add(settings, BorderLayout.NORTH);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setCellRenderer(new DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(JList<?> l, Object value, int i, boolean selected, boolean focus) {
                super.getListCellRendererComponent(l, value, i, selected, focus);
                Properties p = (Properties)value; setText(p.getProperty("name", "Unnamed command") + (p.containsKey("unsupported") ? " (unsupported)" : ""));
                setToolTipText(p.getProperty("unsupported", p.getProperty("name"))); return this;
            }
        });
        list.addListSelectionListener(e -> assign.setEnabled(key != null && list.getSelectedValue() != null && !list.getSelectedValue().containsKey("unsupported")));
        list.addMouseListener(new MouseAdapter() { @Override public void mouseClicked(MouseEvent e) { if (e.getClickCount() == 2 && list.locationToIndex(e.getPoint()) >= 0) edit(false); } });
        add(new JScrollPane(list), BorderLayout.CENTER);
        JPanel buttons = new JPanel(new GridLayout(0, 2, 6, 6));
        JButton create = new JButton("New command…"), edit = new JButton("Edit command…"), delete = new JButton("Delete command");
        buttons.add(create); buttons.add(edit); buttons.add(delete); buttons.add(new JLabel()); buttons.add(assign); buttons.add(unassign); add(buttons, BorderLayout.SOUTH);
        create.addActionListener(e -> edit(true)); edit.addActionListener(e -> edit(false)); delete.addActionListener(e -> delete());
        assign.addActionListener(e -> {
            if (key == null || list.getSelectedValue() == null) return;
            if ("joystick".equals(list.getSelectedValue().getProperty("action"))) {
                if (key.getG13KeyCode() < 35 || key.getG13KeyCode() > 39) {
                    JOptionPane.showMessageDialog(this, "Assign a joystick command to a joystick direction or its press button."); return;
                }
                if (key.getG13KeyCode() >= 36) { bindings.setProperty("stick", "absolute"); loading = true; joystick.setSelectedIndex(1); loading = false; }
            }
            bindings.setProperty("G" + key.getG13KeyCode(), "q," + list.getSelectedValue().getProperty("id")); save();
        });
        unassign.addActionListener(e -> { if (key != null) { bindings.remove("G" + key.getG13KeyCode()); save(); } });
        joystick.addActionListener(e -> { if (!loading && bindings != null) { bindings.setProperty("stick", joystick.getSelectedIndex() == 1 ? "absolute" : "keys"); save(); } });
        color.addActionListener(e -> {
            if (bindings == null) return;
            String[] rgb = bindings.getProperty("color", "255,255,255").split(",");
            Color chosen = JColorChooser.showDialog(this, "Screen color", new Color(Integer.parseInt(rgb[0]), Integer.parseInt(rgb[1]), Integer.parseInt(rgb[2])));
            if (chosen != null) { bindings.setProperty("color", chosen.getRed() + "," + chosen.getGreen() + "," + chosen.getBlue()); save(); }
        });
        setSelectedKey(null);
    }
    public void setBindings(int bank, Properties bindings) {
        this.bank = bank; this.bindings = bindings; loading = true;
        joystick.setSelectedIndex("absolute".equals(bindings.getProperty("stick")) ? 1 : 0); loading = false;
        reloadCommands(); setSelectedKey(null);
    }
    void reloadCommands() {
        String selected = list.getSelectedValue() == null ? "" : list.getSelectedValue().getProperty("id");
        try { commands.clear(); for (Properties p : CommandStore.load(Configs.getConfigDir())) { commands.addElement(p); if (selected.equals(p.getProperty("id"))) list.setSelectedValue(p, true); } }
        catch (IOException e) { error(e); }
    }
    public void setSelectedKey(Key key) {
        this.key = key; selectedKey.setText(key == null ? "Select a keypad button to assign a command" : "Selected: " + ImageMap.keyName(key));
        unassign.setEnabled(key != null); assign.setEnabled(key != null && list.getSelectedValue() != null && !list.getSelectedValue().containsKey("unsupported"));
        if (key != null && bindings != null) {
            String reference = bindings.getProperty("G" + key.getG13KeyCode(), "");
            if (reference.startsWith("q,")) for (int i = 0; i < commands.size(); i++) if (reference.substring(2).equals(commands.get(i).getProperty("id"))) { list.setSelectedIndex(i); list.ensureIndexIsVisible(i); break; }
        }
    }
    String commandName(String id) { for (int i = 0; i < commands.size(); i++) if (id.equals(commands.get(i).getProperty("id"))) return commands.get(i).getProperty("name"); return "Missing command"; }
    private void edit(boolean create) {
        Properties original = create ? new Properties() : list.getSelectedValue(); if (original == null) return;
        if (create) original.setProperty("id", UUID.randomUUID().toString());
        Properties edited = CommandEditor.show(this, original); if (edited == null) return;
        try { CommandStore.save(Configs.getConfigDir(), edited); reloadCommands();
            for (int i = 0; i < commands.size(); i++) if (edited.getProperty("id").equals(commands.get(i).getProperty("id"))) { list.setSelectedIndex(i); list.ensureIndexIsVisible(i); break; }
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
