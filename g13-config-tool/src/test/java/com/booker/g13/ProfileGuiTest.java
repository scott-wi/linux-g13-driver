package com.booker.g13;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;
import javax.swing.*;

/** Swing interactions run headless with an isolated XDG_CONFIG_HOME. */
public class ProfileGuiTest {
    static <T> T find(Container parent, Class<T> type) {
        for (Component c : parent.getComponents()) {
            if (type.isInstance(c)) return type.cast(c);
            if (c instanceof Container container) { T found = find(container, type); if (found != null) return found; }
        }
        return null;
    }
    static JButton button(Container parent, String label) {
        for (Component c : parent.getComponents()) {
            if (c instanceof JButton b && b.getText().equals(label)) return b;
            if (c instanceof Container container) { JButton b = button(container, label); if (b != null) return b; }
        }
        return null;
    }
    static JToggleButton toggle(Container parent, String label) {
        for (Component c : parent.getComponents()) {
            if (c instanceof JToggleButton b && (label.equals(b.getText()) || label.equals(b.getName()))) return b;
            if (c instanceof Container container) { JToggleButton b = toggle(container, label); if (b != null) return b; }
        }
        return null;
    }
    static JCheckBox checkbox(Container parent, String label) {
        for (Component c : parent.getComponents()) {
            if (c instanceof JCheckBox box && box.getText().equals(label)) return box;
            if (c instanceof Container container) { JCheckBox box = checkbox(container, label); if (box != null) return box; }
        }
        return null;
    }
    static JMenuItem menuItem(JPopupMenu menu, String label) {
        for (Component component : menu.getComponents())
            if (component instanceof JMenuItem item && label.equals(item.getText())) return item;
        return null;
    }
    static JTextField textField(Container parent, String value) {
        for (Component c : parent.getComponents()) {
            if (c instanceof JTextField field && field.getText().equals(value)) return field;
            if (c instanceof Container container) { JTextField field = textField(container, value); if (field != null) return field; }
        }
        return null;
    }
    static JComboBox<?> layoutBox(Container parent) {
        for (Component c : parent.getComponents()) {
            if (c instanceof JComboBox<?> box && box.getItemCount() == 3 && "M1".equals(box.getItemAt(0))) return box;
            if (c instanceof Container container) { JComboBox<?> box = layoutBox(container); if (box != null) return box; }
        }
        return null;
    }
    static JComboBox<?> combo(Container parent, String firstItem) {
        for (Component c : parent.getComponents()) {
            if (c instanceof JComboBox<?> box && box.getItemCount() > 0 && firstItem.equals(box.getItemAt(0))) return box;
            if (c instanceof Container container) { JComboBox<?> box = combo(container, firstItem); if (box != null) return box; }
        }
        return null;
    }
    static void layout(Container c) { c.doLayout(); for (Component child : c.getComponents()) if (child instanceof Container next) layout(next); }
    static BufferedImage render(Container component, Path output) throws Exception {
        layout(component);
        BufferedImage image = new BufferedImage(component.getWidth(), component.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        component.printAll(graphics);
        graphics.dispose();
        ImageIO.write(image, "png", output.toFile());
        return image;
    }
    static void checkProfileMenuClicks(ProfileSidebar sidebar) {
        JList<?> profiles = find(sidebar, JList.class);
        profiles.setSize(320, 500);
        for (int row = 0; row < profiles.getModel().getSize(); row++) {
            Rectangle cell = profiles.getCellBounds(row, row);
            int x = cell.x + cell.width - 20, y = cell.y + cell.height / 2;
            for (int id : new int[] {java.awt.event.MouseEvent.MOUSE_PRESSED,
                    java.awt.event.MouseEvent.MOUSE_RELEASED, java.awt.event.MouseEvent.MOUSE_CLICKED}) {
                var event = new java.awt.event.MouseEvent(profiles, id, 0, 0, x, y, 1, false,
                        java.awt.event.MouseEvent.BUTTON1);
                int target = sidebar.profileMenuIndex(event);
                ProfileImportTest.check(target == (id == java.awt.event.MouseEvent.MOUSE_CLICKED ? row : -1),
                        "three-dot menu must open after the completed click, not on press or release");
            }
            for (int id : new int[] {java.awt.event.MouseEvent.MOUSE_PRESSED, java.awt.event.MouseEvent.MOUSE_RELEASED}) {
                var event = new java.awt.event.MouseEvent(profiles, id, 0, 0, 60, y, 1, true,
                        java.awt.event.MouseEvent.BUTTON3);
                ProfileImportTest.check(sidebar.profileMenuIndex(event) == row, "right-click menu trigger failed");
            }
            sidebar.profileMenuIndex(new java.awt.event.MouseEvent(profiles, java.awt.event.MouseEvent.MOUSE_PRESSED,
                    0, 0, 60, y, 1, false, java.awt.event.MouseEvent.BUTTON1));
            ProfileImportTest.check(sidebar.profileMenuIndex(new java.awt.event.MouseEvent(profiles,
                    java.awt.event.MouseEvent.MOUSE_CLICKED, 0, 0, x, y, 1, false,
                    java.awt.event.MouseEvent.BUTTON1)) == -1, "dragging onto menu activated it");
        }
    }

    static void checkControlsFit(Container container) {
        for (Component child : container.getComponents()) {
            if (!child.isVisible()) continue;
            if (child instanceof AbstractButton || child instanceof JTextField || child instanceof JComboBox<?>) {
                ProfileImportTest.check(child.getX() >= 0 && child.getWidth() > 0
                        && child.getX() + child.getWidth() <= container.getWidth(),
                        "sidebar control exceeds its container: " + child.getClass().getSimpleName());
            }
            if (child instanceof Container next && !(child instanceof JViewport)) checkControlsFit(next);
        }
    }

    static void checkSidebarResize(G13 gui) {
        gui.setSize(1920, 1080);
        layout(gui);
        ProfileSidebar profiles = find(gui, ProfileSidebar.class);
        Container editor = find(gui, KeybindPanel.class).getParent();
        JSplitPane leftSplit = (JSplitPane) profiles.getParent();
        JSplitPane rightSplit = (JSplitPane) editor.getParent();
        ImageMap map = find(gui, ImageMap.class);
        leftSplit.setDividerLocation(430);
        layout(gui);
        rightSplit.setDividerLocation(rightSplit.getWidth() - 470 - rightSplit.getDividerSize());
        layout(gui);
        int leftWidth = profiles.getWidth(), rightWidth = editor.getWidth(), mapWidth = map.getWidth();
        ProfileImportTest.check(leftWidth == 430 && rightWidth == 470, "sidebars did not follow divider locations");
        toggle(gui, "Theatre").doClick();
        layout(gui);
        ProfileImportTest.check(leftSplit.getDividerSize() == 0 && rightSplit.getDividerSize() == 0,
                "hidden sidebars left visible drag dividers");
        toggle(gui, "Profiles").doClick();
        layout(gui);
        toggle(gui, "Editor").doClick();
        layout(gui);
        ProfileImportTest.check(profiles.getWidth() == profiles.getMinimumSize().width
                && editor.getWidth() == editor.getMinimumSize().width,
                "chevrons did not reopen sidebars at their minimum usable widths");
        leftWidth = profiles.getWidth();
        rightWidth = editor.getWidth();
        mapWidth = map.getWidth();
        gui.setSize(1600, 900);
        layout(gui);
        ProfileImportTest.check(map.getWidth() < mapWidth && profiles.getWidth() == leftWidth
                && editor.getWidth() == rightWidth, "window resizing did not allocate space to the preview");
        ProfileImportTest.check(leftSplit.getMinimumDividerLocation() >= profiles.getMinimumSize().width,
                "profile divider permits an unusably narrow sidebar");
        ProfileImportTest.check(rightSplit.getWidth() - rightSplit.getMaximumDividerLocation()
                - rightSplit.getDividerSize() >= editor.getMinimumSize().width,
                "editor divider permits an unusably narrow sidebar");
        gui.setSize(gui.getMinimumSize().width, 720);
        layout(gui);
        ProfileImportTest.check(profiles.getWidth() >= profiles.getMinimumSize().width
                && editor.getWidth() >= editor.getMinimumSize().width, "small window squeezed sidebar controls");
        for (Container sidebar : java.util.List.of(profiles, editor)) checkControlsFit(sidebar);
    }

    static int checkDropdownUis(Container parent) {
        int count = 0;
        for (Component child : parent.getComponents()) {
            if (child instanceof JComboBox<?> combo) {
                ProfileImportTest.check(combo.getUI() instanceof ClickComboBoxUI,
                        "a form dropdown still uses mouse-down popup opening");
                count++;
            }
            if (child instanceof Container container) count += checkDropdownUis(container);
        }
        return count;
    }

    static void checkDropdownClicks() {
        // Exercise the installed popup listener without creating a desktop popup or grabbing input.
        class ProbeCombo extends JComboBox<Properties> {
            boolean popup;
            @Override public void setPopupVisible(boolean visible) { popup = visible; }
            @Override public boolean isPopupVisible() { return popup; }
        }
        ProbeCombo combo = new ProbeCombo();
        combo.addItem(new Properties());
        Properties second = new Properties();
        second.setProperty("name", "Second macro");
        combo.addItem(second);
        combo.setSize(220, 40);
        combo.doLayout();
        for (boolean dark : new boolean[] {false, true}) {
            UiTheme.apply(dark);
            SwingUtilities.updateComponentTreeUI(combo);
            combo.doLayout();
            ProfileImportTest.check(combo.getUI() instanceof ClickComboBoxUI, "standard dropdown did not inherit shared click UI");
            JComboBox<JavaToLinuxKeymapping.KeyMapping> picker = new JComboBox<>(
                    JavaToLinuxKeymapping.mappings().toArray(JavaToLinuxKeymapping.KeyMapping[]::new));
            ProfileImportTest.check(picker.getUI() instanceof ClickComboBoxUI, "new key-picker dropdown did not inherit shared UI");
            ProfileImportTest.check(checkDropdownUis(new JFileChooser(Configs.getRootDir().toFile())) > 0,
                    "file dialog dropdown coverage is missing");
            Component arrow = find(combo, JButton.class);
            for (Component target : java.util.List.of(combo, arrow)) {
                Point point = new Point(target.getWidth() / 2, target.getHeight() / 2);
                combo.setPopupVisible(false);
                target.dispatchEvent(new java.awt.event.MouseEvent(target, java.awt.event.MouseEvent.MOUSE_PRESSED,
                        0, java.awt.event.InputEvent.BUTTON1_DOWN_MASK, point.x, point.y, 1, false,
                        java.awt.event.MouseEvent.BUTTON1));
                ProfileImportTest.check(!combo.isPopupVisible(), "dropdown opened before click completed");
                target.dispatchEvent(new java.awt.event.MouseEvent(target, java.awt.event.MouseEvent.MOUSE_RELEASED,
                        0, 0, point.x, point.y, 1, false, java.awt.event.MouseEvent.BUTTON1));
                ProfileImportTest.check(!combo.isPopupVisible(), "dropdown opened on release");
                previewClick(target, point, 1, java.awt.event.MouseEvent.BUTTON1);
                ProfileImportTest.check(combo.isPopupVisible(), "dropdown did not stay open after completed click");
                combo.setSelectedIndex(0);
                var popup = (javax.swing.plaf.basic.BasicComboPopup) combo.getUI().getAccessibleChild(combo, 0);
                JList<?> items = popup.getList();
                items.setSelectedIndex(1);
                var release = new java.awt.event.MouseEvent(items, java.awt.event.MouseEvent.MOUSE_RELEASED,
                        0, 0, 5, 5, 1, false, java.awt.event.MouseEvent.BUTTON1);
                for (var listener : items.getMouseListeners()) listener.mouseReleased(release);
                ProfileImportTest.check(combo.getSelectedItem() == second && !combo.isPopupVisible(),
                        "choosing a popup item did not select the macro and close the menu");
                combo.setEnabled(false);
                target.dispatchEvent(new java.awt.event.MouseEvent(target, java.awt.event.MouseEvent.MOUSE_PRESSED,
                        0, java.awt.event.InputEvent.BUTTON1_DOWN_MASK, point.x, point.y, 1, false,
                        java.awt.event.MouseEvent.BUTTON1));
                previewClick(target, point, 1, java.awt.event.MouseEvent.BUTTON1);
                ProfileImportTest.check(!combo.isPopupVisible(), "disabled dropdown opened");
                combo.setEnabled(true);
                combo.setPopupVisible(true);
                Action escape = combo.getActionMap().get("hidePopup");
                ProfileImportTest.check(escape != null && combo.getActionMap().get("selectNext") != null,
                        "standard keyboard dropdown actions were lost");
                escape.actionPerformed(new java.awt.event.ActionEvent(combo, 0, "hidePopup"));
                ProfileImportTest.check(!combo.isPopupVisible(), "Escape no longer dismisses dropdowns");
            }
        }
        UiTheme.apply(false);
    }

    static void checkCommandDrop(G13 gui, Properties command) throws Exception {
        ImageMap map = find(gui, ImageMap.class);
        KeybindPanel panel = find(gui, KeybindPanel.class);
        JList<?> list = find(panel, JList.class);
        JComboBox<?> layout = layoutBox(gui);
        map.setSize(890, 690);

        String id = command.getProperty("id");
        String reference = "q," + id;
        int index = -1;
        for (int i = 0; i < list.getModel().getSize(); i++) {
            if (id.equals(((Properties) list.getModel().getElementAt(i)).getProperty("id"))) index = i;
        }
        ProfileImportTest.check(index >= 0, "command missing from drag source list");
        list.setSelectedIndex(index);
        var drag = panel.commandTransfer();
        ProfileImportTest.check(drag != null && map.getTransferHandler() != null
                && list.getTransferHandler().getSourceActions(list) == TransferHandler.COPY,
                "command drag should be an installed copy-only transfer");
        Properties original = Configs.loadBindings(0);
        ProfileImportTest.check(original.getProperty("G0") != null && !reference.equals(original.getProperty("G0")),
                "drop test must start with a different assignment");
        Properties otherLayout = Configs.loadBindings(1);
        ProfileImportTest.check(!panel.dropCommand(map, new Point(-20, -20), drag)
                && original.equals(Configs.loadBindings(0)), "blank drop altered bindings");

        Key target = Key.getKeyFor(0);
        Rectangle center = target.getShape().getBounds();
        Point point = map.imagePointToComponent(center.getCenterX(), center.getCenterY());
        ProfileImportTest.check(!panel.dropCommand(map, point, new java.awt.datatransfer.StringSelection(id))
                && !map.getTransferHandler().importData(new TransferHandler.TransferSupport(map, drag)),
                "foreign or non-drop data was accepted");
        int commandCount = CommandStore.load(Configs.getConfigDir()).size();
        ProfileImportTest.check(panel.dropCommand(map, point, drag), "drop on resized preview failed");
        Properties updated = Configs.loadBindings(0);
        original.setProperty("G0", reference);
        ProfileImportTest.check(updated.equals(original) && otherLayout.equals(Configs.loadBindings(1))
                && CommandStore.load(Configs.getConfigDir()).size() == commandCount,
                "drop changed more than the target key in the active layout");
        ProfileImportTest.check(map.selectedKey() == target && panel.assignedCommand() != null
                && id.equals(panel.assignedCommand().getProperty("id"))
                && command.getProperty("name").equals(target.getMappedValue()),
                "drop did not update target selection and preview label");

        layout.setSelectedIndex(1);
        ProfileImportTest.check(!panel.dropCommand(map, point, drag)
                && otherLayout.equals(Configs.loadBindings(1)), "stale drag altered another layout");
        layout.setSelectedIndex(0);
        ProfileImportTest.check(!panel.dropCommand(map, point, drag), "stale drag survived switching back");
    }

    static void checkHardwareHighlights(ImageMap map, Path output) throws Exception {
        map.setSize(1100, 900);
        map.clearHardwareState();
        map.setHardwareState(Set.of(), Map.of(), 0);
        BufferedImage before = render(map, output);
        map.setHardwareState(Set.of(0, 3, 30, 35, 36), Map.of(0, 1L, 3, 1L), 10_000_000L);
        BufferedImage pressed = render(map, output);
        Point pixel = map.imagePointToComponent(82, 191);
        ProfileImportTest.check(before.getRGB(pixel.x, pixel.y) != pressed.getRGB(pixel.x, pixel.y),
                "physical press did not change the painted key");
        ProfileImportTest.check(map.hardwareHighlighted(0) && map.hardwareHighlighted(30)
                && map.hardwareHighlighted(35) && map.hardwareHighlighted(36) && !map.hardwareHighlighted(1),
                "hardware highlights did not match physical controls");
        map.setHardwareState(Set.of(), Map.of(0, 1L, 3, 1L), 20_000_000L);
        ProfileImportTest.check(map.hardwareHighlighted(0), "short tap disappeared before it could be seen");
        map.setHardwareState(Set.of(), Map.of(0, 1L, 3, 1L), 200_000_000L);
        ProfileImportTest.check(!map.hardwareHighlighted(0), "released key highlight did not expire");
        map.setHardwareState(Set.of(0), Map.of(0, 1L, 3, 1L), 500_000_000L);
        ProfileImportTest.check(map.hardwareHighlighted(0), "held key stopped highlighting");
        map.setHardwareState(Set.of(), Map.of(0, 1L, 3, 1L), 501_000_000L);
        ProfileImportTest.check(!map.hardwareHighlighted(0), "long hold did not clear on release");
        map.setHardwareState(Set.of(), Map.of(0, 2L, 3, 1L), 600_000_000L);
        ProfileImportTest.check(map.hardwareHighlighted(0), "tap entirely between polls was missed");
        map.clearHardwareState();
        map.setHardwareState(Set.of(), Map.of(0, 2L), 700_000_000L);
        ProfileImportTest.check(!map.hardwareHighlighted(0), "old press history flashed after reconnect");
        map.clearHardwareState();
    }

    static boolean hasLabel(Container parent, String text) {
        for (Component child : parent.getComponents()) {
            if (child instanceof JLabel label && label.getText() != null && label.getText().contains(text)) return true;
            if (child instanceof Container container && hasLabel(container, text)) return true;
        }
        return false;
    }

    static boolean visibleLabel(Container parent, String text) {
        for (Component child : parent.getComponents()) {
            if (!child.isVisible()) continue;
            if (child instanceof JLabel label && text.equals(label.getText())) return true;
            if (child instanceof Container container && visibleLabel(container, text)) return true;
        }
        return false;
    }

    @SuppressWarnings("unchecked")
    static void checkActiveRow(ProfileSidebar sidebar, String activeId) {
        JList<ProfileStore.Profile> profiles = (JList<ProfileStore.Profile>) find(sidebar, JList.class);
        for (int i = 0; i < profiles.getModel().getSize(); i++) {
            var profile = profiles.getModel().getElementAt(i);
            // Swing reuses the same renderer for active, editing, and ordinary rows.
            for (boolean selected : new boolean[] {true, false}) {
                Container cell = (Container) profiles.getCellRenderer().getListCellRendererComponent(
                        profiles, profile, i, selected, false);
                boolean active = profile.id().equals(activeId);
                if (active) {
                    JLabel badge = null;
                    for (Component c : ((Container) cell.getComponent(1)).getComponents())
                        if (c instanceof Container holder) for (Component nested : holder.getComponents())
                            if (nested instanceof JLabel label && "IN USE".equals(label.getText())) badge = label;
                    ProfileImportTest.check(badge != null && badge.getWidth() >= badge.getPreferredSize().width
                            && badge.getHeight() >= badge.getPreferredSize().height, "active badge has no usable painted area");
                }
                ProfileImportTest.check(visibleLabel(cell, "IN USE") == active,
                        "active badge disagrees with driver for " + profile.id());
                ProfileImportTest.check(!selected || cell.getBackground().equals(profiles.getSelectionBackground()),
                        "active highlight hid the editing selection");
                ProfileImportTest.check(!active || selected || !cell.getBackground().equals(profiles.getBackground()),
                        "active row has no background highlight");
            }
        }
    }

    static void checkActiveProfiles(G13 gui, ProfileStore store, ProfileStore.Profile profile) throws Exception {
        ProfileSidebar sidebar = find(gui, ProfileSidebar.class);
        String editing = sidebar.selected().id();
        for (boolean dark : new boolean[] {false, true}) {
            UiTheme.apply(dark);
            SwingUtilities.updateComponentTreeUI(gui);
            store.setPersistent(profile);
            gui.applyDriverState(new DriverState.Snapshot(profile.id(), 2, "active", Set.of(), Map.of(), 20000, true));
            checkActiveRow(sidebar, profile.id()); // Persistent
            store.clearPersistent();
            gui.applyDriverState(new DriverState.Snapshot(profile.id(), 2, "active", Set.of(), Map.of(), 21000, true));
            checkActiveRow(sidebar, profile.id()); // Automatic selection, no Persistent marker
            store.setDefault(store.find("default"));
            gui.applyDriverState(new DriverState.Snapshot("default", 2, "active", Set.of(), Map.of(), 22000, true));
            checkActiveRow(sidebar, "default"); // Default fallback while editing a different profile
            sidebar.refresh(profile);
            checkActiveRow(sidebar, "default"); // Refresh must preserve confirmed activity
            ProfileImportTest.check(sidebar.selected().id().equals(editing), "active feedback changed the editing profile");
            gui.applyDriverState(new DriverState.Snapshot(profile.id(), 2, "active", Set.of(), Map.of(), 23000, false));
            checkActiveRow(sidebar, null); // A failed request is not active
            gui.applyDriverState(new DriverState.Snapshot("default", 2, "active", Set.of(), Map.of(), 24000, true));
            gui.clearDriverState();
            checkActiveRow(sidebar, null); // Stale/disconnected feedback clears activity
        }
        UiTheme.apply(false);
        SwingUtilities.updateComponentTreeUI(gui);
        store.setDefault(profile);
        // Leave a confirmed profile different from the editing selection for the preview.
        gui.applyDriverState(new DriverState.Snapshot("default", 2, "active", Set.of(), Map.of(), 25000, true));
    }

    static void checkHardwareLayouts(G13 gui) throws Exception {
        ImageMap map = find(gui, ImageMap.class);
        KeybindPanel editor = find(gui, KeybindPanel.class);
        ProfileSidebar profiles = find(gui, ProfileSidebar.class);
        String profileId = profiles.selected().id();
        JComboBox<?> layouts = layoutBox(gui);
        gui.setSize(1920, 1080);
        layout(gui);
        byte[][] before = new byte[3][];
        for (int i = 0; i < 3; i++) before[i] = Files.readAllBytes(Configs.getConfigDir().resolve("bindings-" + i + ".properties"));
        previewClick(map, map.imagePointToComponent(80, 203), 1, java.awt.event.MouseEvent.BUTTON1);
        ProfileImportTest.check(!gui.isFocusOwner(), "test unexpectedly has focus");
        gui.applyDriverState(new DriverState.Snapshot(profileId, 1, "100"));
        ProfileImportTest.check(layouts.getSelectedIndex() == 1
                && Key.getKeyFor(0).getMappedValue().equals(JavaToLinuxKeymapping.cKeyCodeToString(32))
                && find(editor, JList.class).getModel().getSize() > 0,
                "background M2 change did not update preview and selected-key editor");
        layouts.setSelectedIndex(0);
        gui.applyDriverState(new DriverState.Snapshot(profileId, 1, "100"));
        ProfileImportTest.check(layouts.getSelectedIndex() == 0, "unchanged poll overwrote manual editing layout");
        gui.applyDriverState(new DriverState.Snapshot(profileId, 1, "101"));
        ProfileImportTest.check(layouts.getSelectedIndex() == 1, "reselecting the hardware layout did not synchronize");
        toggle(gui, "Theatre").doClick();
        gui.applyDriverState(new DriverState.Snapshot("default", 2, "102"));
        ProfileImportTest.check(layouts.getSelectedIndex() == 2 && toggle(gui, "Theatre").isSelected()
                && profiles.selected().id().equals(profileId)
                && Key.getKeyFor(0).getMappedValue().equals(JavaToLinuxKeymapping.cKeyCodeToString(18)),
                "hardware change did not update theatre or unexpectedly changed the editing profile");
        gui.applyDriverState(new DriverState.Snapshot(profileId, 0, ""));
        ProfileImportTest.check(layouts.getSelectedIndex() == 0, "legacy driver layout changes stopped working");
        for (int i = 0; i < 3; i++) ProfileImportTest.check(Arrays.equals(before[i],
                Files.readAllBytes(Configs.getConfigDir().resolve("bindings-" + i + ".properties"))),
                "hardware layout synchronization rewrote bindings");
        toggle(gui, "Profiles").doClick();
        toggle(gui, "Editor").doClick();
    }

    static void previewClick(Component target, Point point, int count, int button) {
        target.dispatchEvent(new java.awt.event.MouseEvent(target, java.awt.event.MouseEvent.MOUSE_CLICKED,
                System.currentTimeMillis(), 0, point.x, point.y, count, false, button));
    }

    static void captureEvent(KeypressCapture capture, int id, int code, int location) {
        var event = new java.awt.event.KeyEvent(capture, id, 0, 0, code, java.awt.event.KeyEvent.CHAR_UNDEFINED, location);
        capture.processKeyEvent(event);
        ProfileImportTest.check(event.isConsumed(), "capture leaked a key into dialog actions");
    }
    static void captureKey(KeypressCapture capture, int code, int location) {
        captureEvent(capture, java.awt.event.KeyEvent.KEY_PRESSED, code, location);
        captureEvent(capture, java.awt.event.KeyEvent.KEY_RELEASED, code, location);
    }
    static void checkChordEditing() throws Exception {
        for (String action : new String[]{"c,42,17", "c,100,97,17", "c,17,42,30", "c,125,126", "c,700,17", "p,k.700", "p,k.289", "p,k.272", "p,k.279", "p,k.164", "p,k.183", "p,k.194", "p,k.110", "p,k.89"}) {
            Properties original = new Properties(); original.setProperty("name", "Imported chord"); original.setProperty("action", action);
            var view = CommandEditor.build(original);
            ProfileImportTest.check(action.equals(view.commit().get().getProperty("action")), "viewing binding changed keys or press order: " + action);
        }
        Properties original = new Properties(); original.setProperty("name", "Sprint"); original.setProperty("action", "c,42,17");
        var view = CommandEditor.build(original);
        var capture = view.capture(); capture.start();
        int press = java.awt.event.KeyEvent.KEY_PRESSED, release = java.awt.event.KeyEvent.KEY_RELEASED;
        int standard = java.awt.event.KeyEvent.KEY_LOCATION_STANDARD, right = java.awt.event.KeyEvent.KEY_LOCATION_RIGHT;
        captureEvent(capture, press, java.awt.event.KeyEvent.VK_A, standard);
        captureEvent(capture, press, java.awt.event.KeyEvent.VK_SHIFT, right);
        captureEvent(capture, press, java.awt.event.KeyEvent.VK_A, standard); // auto-repeat
        boolean rejected = false;
        try { view.commit().get(); } catch (IllegalArgumentException expected) { rejected = true; }
        ProfileImportTest.check(rejected, "saved a chord while keys were held");
        captureEvent(capture, release, java.awt.event.KeyEvent.VK_A, standard);
        ProfileImportTest.check(capture.isCapturing(), "capture ended before modifier release");
        captureEvent(capture, release, java.awt.event.KeyEvent.VK_SHIFT, right);
        Properties edited = view.commit().get();
        ProfileImportTest.check("c,54,30".equals(edited.getProperty("action")), "chord lost right modifier, order or deduplication");
        ProfileImportTest.check("c,42,17".equals(original.getProperty("action")), "draft changed original chord");
        Path first = Files.createTempDirectory("g13-chord-first-"), second = Files.createTempDirectory("g13-chord-second-");
        try {
            edited.setProperty("id", "chord"); CommandStore.save(first, edited);
            Properties other = new Properties(); other.putAll(edited); other.setProperty("action", "c,97,17"); CommandStore.save(second, other);
            ProfileImportTest.check("c,54,30".equals(CommandStore.load(first).get(0).getProperty("action")), "profile switch changed edited chord");
            ProfileImportTest.check("c,97,17".equals(CommandStore.load(second).get(0).getProperty("action")), "chord leaked across profiles");
        } finally { try (var paths = Files.walk(first)) { for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path); }
            try (var paths = Files.walk(second)) { for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path); } }
        for (String invalid : new String[]{"c,42,42", "c,0,17", "c,768", "c,no", "c,"}) {
            var bad = new KeypressCapture(invalid);
            rejected = false; try { bad.action(); } catch (IllegalArgumentException expected) { rejected = true; }
            ProfileImportTest.check(rejected, "invalid chord accepted: " + invalid);
            bad.start(); captureKey(bad, java.awt.event.KeyEvent.VK_W, standard);
            ProfileImportTest.check("p,k.17".equals(bad.action()), "invalid chord could not be replaced by capture");
        }
        combo(view.panel(), "Keypress").setSelectedIndex(1);
        ProfileImportTest.check(view.commit().get().getProperty("action").equals("p,k.272"), "mouse replacement failed");
        var special = find(view.panel(), SpecialKeyPanel.class);
        combo(view.panel(), "Keypress").setSelectedIndex(2);
        special.category.setSelectedItem("Function keys (F1–F24)");
        for (int f = 13; f <= 24; f++) {
            var key = JavaToLinuxKeymapping.C_CODE_TO_DATA.get(f + 170);
            ProfileImportTest.check(key != null && key.name().equals("F" + f), "wrong extended function-key code");
            special.key.setSelectedItem(key);
            ProfileImportTest.check(("p,k." + (f + 170)).equals(view.commit().get().getProperty("action")), "special function key did not persist");
        }
        special.category.setSelectedItem("Navigation"); special.key.setSelectedItem(JavaToLinuxKeymapping.C_CODE_TO_DATA.get(110));
        ProfileImportTest.check("p,k.110".equals(view.commit().get().getProperty("action")), "Insert missing from Special Key");
        special.category.setSelectedItem("Media"); special.key.setSelectedItem(JavaToLinuxKeymapping.C_CODE_TO_DATA.get(164));
        ProfileImportTest.check("p,k.164".equals(view.commit().get().getProperty("action")), "media key selection failed");
        var invalidSpecial = new SpecialKeyPanel("p,k.768");
        rejected = false; try { invalidSpecial.action(); } catch (IllegalArgumentException expected) { rejected = true; }
        ProfileImportTest.check(rejected, "invalid special key silently changed to a valid default");
    }

    static void checkSimpleKeyCapture() {
        Properties original = new Properties(); original.setProperty("name", "Capture test"); original.setProperty("action", "p,k.17");
        var view = CommandEditor.build(original);
        var capture = view.capture();
        int[][] cases = {
            {java.awt.event.KeyEvent.VK_A, java.awt.event.KeyEvent.KEY_LOCATION_STANDARD, 30},
            {java.awt.event.KeyEvent.VK_TAB, java.awt.event.KeyEvent.KEY_LOCATION_STANDARD, 15},
            {java.awt.event.KeyEvent.VK_ENTER, java.awt.event.KeyEvent.KEY_LOCATION_STANDARD, 28},
            {java.awt.event.KeyEvent.VK_ESCAPE, java.awt.event.KeyEvent.KEY_LOCATION_STANDARD, 1},
            {java.awt.event.KeyEvent.VK_SPACE, java.awt.event.KeyEvent.KEY_LOCATION_STANDARD, 57},
            {java.awt.event.KeyEvent.VK_CONTROL, java.awt.event.KeyEvent.KEY_LOCATION_RIGHT, 97},
            {java.awt.event.KeyEvent.VK_ENTER, java.awt.event.KeyEvent.KEY_LOCATION_NUMPAD, 96},
            {java.awt.event.KeyEvent.VK_OPEN_BRACKET, java.awt.event.KeyEvent.KEY_LOCATION_STANDARD, 26},
            {java.awt.event.KeyEvent.VK_INSERT, java.awt.event.KeyEvent.KEY_LOCATION_STANDARD, 110},
            {java.awt.event.KeyEvent.VK_NUMPAD0, java.awt.event.KeyEvent.KEY_LOCATION_NUMPAD, 82},
            {java.awt.event.KeyEvent.VK_DECIMAL, java.awt.event.KeyEvent.KEY_LOCATION_NUMPAD, 83},
            {java.awt.event.KeyEvent.VK_END, java.awt.event.KeyEvent.KEY_LOCATION_NUMPAD, 79},
            {java.awt.event.KeyEvent.VK_ALT_GRAPH, java.awt.event.KeyEvent.KEY_LOCATION_RIGHT, 100},
            {java.awt.event.KeyEvent.VK_META, java.awt.event.KeyEvent.KEY_LOCATION_RIGHT, 126},
            {java.awt.event.KeyEvent.VK_MINUS, java.awt.event.KeyEvent.KEY_LOCATION_NUMPAD, 74}
        };
        for (int[] test : cases) {
            capture.start(); captureKey(capture, test[0], test[1]);
            ProfileImportTest.check(("p,k." + test[2]).equals(view.commit().get().getProperty("action")), "captured wrong keyboard key");
            ProfileImportTest.check(capture.getFocusTraversalKeysEnabled(), "capture did not restore Tab navigation");
        }
        capture.start(); capture.cancel();
        ProfileImportTest.check("p,k.74".equals(view.commit().get().getProperty("action")), "cancelling capture changed the key");
        ProfileImportTest.check("p,k.17".equals(original.getProperty("action")), "capturing modified original before Save");
        var quick = CommandEditor.build(new Properties(), true);
        Properties[] assigned = new Properties[1];
        CommandEditor.beginQuickAssignment(quick, () -> assigned[0] = quick.commit().get());
        ProfileImportTest.check(quick.capture().isCapturing(), "direct assignment needs an extra capture click");
        quick.capture().doClick();
        ProfileImportTest.check(quick.capture().isCapturing(), "clicking an already-listening capture stopped assignment");
        captureKey(quick.capture(), java.awt.event.KeyEvent.VK_W, java.awt.event.KeyEvent.KEY_LOCATION_STANDARD);
        ProfileImportTest.check(assigned[0] != null && "p,k.17".equals(assigned[0].getProperty("action"))
                && "W".equals(assigned[0].getProperty("name")), "direct assignment required Save or name entry");
        assigned[0] = null;
        CommandEditor.beginQuickAssignment(quick, () -> assigned[0] = quick.commit().get());
        int press = java.awt.event.KeyEvent.KEY_PRESSED, release = java.awt.event.KeyEvent.KEY_RELEASED;
        captureEvent(quick.capture(), press, java.awt.event.KeyEvent.VK_CONTROL, java.awt.event.KeyEvent.KEY_LOCATION_LEFT);
        captureEvent(quick.capture(), press, java.awt.event.KeyEvent.VK_W, java.awt.event.KeyEvent.KEY_LOCATION_STANDARD);
        captureEvent(quick.capture(), release, java.awt.event.KeyEvent.VK_W, java.awt.event.KeyEvent.KEY_LOCATION_STANDARD);
        ProfileImportTest.check(assigned[0] == null, "assigned chord before every key was released");
        captureEvent(quick.capture(), release, java.awt.event.KeyEvent.VK_CONTROL, java.awt.event.KeyEvent.KEY_LOCATION_LEFT);
        ProfileImportTest.check("c,29,17".equals(assigned[0].getProperty("action")), "quick chord assignment failed");
        assigned[0] = null; quick.capture().start();
        captureEvent(quick.capture(), press, java.awt.event.KeyEvent.VK_A, java.awt.event.KeyEvent.KEY_LOCATION_STANDARD);
        for (var listener : quick.capture().getFocusListeners()) listener.focusLost(new java.awt.event.FocusEvent(quick.capture(), java.awt.event.FocusEvent.FOCUS_LOST));
        ProfileImportTest.check(!quick.capture().isCapturing() && assigned[0] == null
                && "c,29,17".equals(quick.capture().action()), "focus loss applied an incomplete gesture");
        quick.capture().start();
        captureEvent(quick.capture(), press, java.awt.event.KeyEvent.VK_W, java.awt.event.KeyEvent.KEY_LOCATION_STANDARD);
        captureEvent(quick.capture(), press, java.awt.event.KeyEvent.VK_HELP, java.awt.event.KeyEvent.KEY_LOCATION_STANDARD);
        captureEvent(quick.capture(), release, java.awt.event.KeyEvent.VK_W, java.awt.event.KeyEvent.KEY_LOCATION_STANDARD);
        captureEvent(quick.capture(), release, java.awt.event.KeyEvent.VK_HELP, java.awt.event.KeyEvent.KEY_LOCATION_STANDARD);
        ProfileImportTest.check(assigned[0] == null && quick.capture().isCapturing(), "unknown key saved a partial combination");
        quick.capture().start(); combo(quick.panel(), "Keypress").setSelectedItem("Mouse");
        ProfileImportTest.check(!quick.capture().isCapturing() && assigned[0] == null, "changing command type left capture active");
    }

    static void checkCommandAssociationEditing() throws Exception {
        Properties saved = Configs.loadBindings(2);
        try {
            Properties bank = new Properties(); bank.putAll(saved); bank.remove("G0"); bank.remove("G1");
            KeybindPanel panel = new KeybindPanel(); panel.setBindings(2, bank);
            int count = CommandStore.load(Configs.getConfigDir()).size();
            panel.commandEditor = original -> null;
            panel.editKeyCommand(Key.getKeyFor(0));
            ProfileImportTest.check(!bank.containsKey("G0") && CommandStore.load(Configs.getConfigDir()).size() == count,
                    "cancelling a new command changed assignments or catalog");
            panel.commandEditor = original -> {
                var quick = CommandEditor.build(original, true);
                Properties[] assigned = new Properties[1];
                CommandEditor.beginQuickAssignment(quick, () -> assigned[0] = quick.commit().get());
                captureKey(quick.capture(), java.awt.event.KeyEvent.VK_W, java.awt.event.KeyEvent.KEY_LOCATION_STANDARD);
                return assigned[0];
            };
            panel.editKeyCommand(Key.getKeyFor(0));
            String reference = Configs.loadBindings(2).getProperty("G0");
            ProfileImportTest.check(reference != null && reference.startsWith("q,"), "new preview command was not assigned on Save");
            panel.setSelectedKey(Key.getKeyFor(1)); button(panel, "Assign to button").doClick();
            panel.commandEditor = original -> {
                ProfileImportTest.check(reference.equals("q," + original.getProperty("id")), "opened the wrong command");
                Properties edited = new Properties(); edited.putAll(original); edited.setProperty("name", "Renamed preview command"); return edited;
            };
            panel.editKeyCommand(Key.getKeyFor(0));
            ProfileImportTest.check(reference.equals(Configs.loadBindings(2).getProperty("G0")), "editing changed command identity");
            menuItem(panel.associationMenu(panel.assignedCommand()), "Remove command association").doClick();
            Properties result = Configs.loadBindings(2);
            ProfileImportTest.check(!result.containsKey("G0") && reference.equals(result.getProperty("G1")),
                    "removing one association changed another button");
            ProfileImportTest.check(CommandStore.load(Configs.getConfigDir()).stream().anyMatch(c ->
                    reference.equals("q," + c.getProperty("id")) && "Renamed preview command".equals(c.getProperty("name"))),
                    "removing association deleted the command");
        } finally { Configs.saveBindings(2, saved); }
    }

    static void checkPreviewDoubleClick(G13 gui) {
        gui.setSize(1920, 1080);
        layout(gui);
        ImageMap map = find(gui, ImageMap.class);
        ProfileSidebar profiles = find(gui, ProfileSidebar.class);
        KeybindPanel bindings = find(gui, KeybindPanel.class);
        Container editor = bindings.getParent();
        toggle(gui, "Theatre").doClick();
        layout(gui);
        Point blank = new Point(2, map.getHeight() / 2);
        previewClick(map, blank, 1, java.awt.event.MouseEvent.BUTTON1);
        previewClick(map, blank, 2, java.awt.event.MouseEvent.BUTTON3);
        ProfileImportTest.check(!editor.isVisible(), "single/right click opened the editor");
        previewClick(map, blank, 2, java.awt.event.MouseEvent.BUTTON1);
        layout(gui);
        ProfileImportTest.check(editor.isVisible() && !profiles.isVisible()
                && editor.getWidth() == editor.getMinimumSize().width, "blank preview double-click did not open only the editor");
        toggle(gui, "Editor").doClick();
        layout(gui);
        var originalEditor = bindings.commandEditor;
        Properties[] opened = new Properties[1];
        bindings.commandEditor = command -> { opened[0] = command; return null; };
        previewClick(map, map.imagePointToComponent(80, 203), 2, java.awt.event.MouseEvent.BUTTON1);
        ProfileImportTest.check(opened[0] != null && opened[0] == bindings.assignedCommand(),
                "key double-click did not open its associated command");
        bindings.commandEditor = originalEditor;
        layout(gui);
        ProfileImportTest.check(editor.isVisible() && button(bindings, "Assign to button").isEnabled(),
                "key double-click did not select a key and open its editor");
        JSplitPane split = (JSplitPane) editor.getParent();
        split.setDividerLocation(split.getWidth() - 470 - split.getDividerSize());
        layout(gui);
        previewClick(map, blank, 2, java.awt.event.MouseEvent.BUTTON1);
        layout(gui);
        ProfileImportTest.check(editor.getWidth() == 470, "double-click resized an already open editor");
        toggle(gui, "Editor").doClick();
        layout(gui);
        previewClick(map.getParent(), new Point(2, 2), 2, java.awt.event.MouseEvent.BUTTON1);
        layout(gui);
        ProfileImportTest.check(editor.isVisible(), "preview border double-click did not open the editor");
        toggle(gui, "Profiles").doClick();
    }

    static void checkTheatre(G13 gui, Path output) throws Exception {
        ImageMap map = find(gui, ImageMap.class);
        ProfileSidebar profiles = find(gui, ProfileSidebar.class);
        Container editor = find(gui, KeybindPanel.class).getParent();
        JToggleButton theatre = toggle(gui, "Theatre");
        JToggleButton left = toggle(gui, "Profiles");
        JToggleButton right = toggle(gui, "Editor");
        gui.setSize(1920, 1080);
        layout(gui);
        int normalWidth = map.getWidth();
        double normalKeyWidth = map.imagePointToComponent(100, 203).distance(map.imagePointToComponent(60, 203));
        theatre.doClick();
        layout(gui);
        ProfileImportTest.check(!profiles.isVisible() && !editor.isVisible() && theatre.isSelected(),
                "theatre did not hide both sidebars");
        ProfileImportTest.check(map.getWidth() > normalWidth
                && map.imagePointToComponent(100, 203).distance(map.imagePointToComponent(60, 203)) > normalKeyWidth,
                "theatre did not enlarge the keypad");
        for (Dimension size : java.util.List.of(new Dimension(1920, 1080), new Dimension(1100, 720), new Dimension(1200, 1600))) {
            gui.setSize(size);
            layout(gui);
            ProfileImportTest.check(!theatre.isVisible() && left.isVisible() && right.isVisible(),
                    "theatre button must hide while sidebar handles remain visible");
            Point leftHandle = SwingUtilities.convertPoint(left, 0, 0, gui);
            Point rightHandle = SwingUtilities.convertPoint(right, 0, 0, gui);
            Point imageOrigin = SwingUtilities.convertPoint(map, 0, 0, gui);
            ProfileImportTest.check(leftHandle.x < imageOrigin.x
                    && rightHandle.x >= imageOrigin.x + map.getWidth(), "sidebar handles are not docked to preview edges");
            ProfileImportTest.check(map.imagePointToComponent(0, 203).x >= 0
                    && map.imagePointToComponent(ImageMap.G13_KEYPAD.getIconWidth(), 203).x <= map.getWidth(),
                    "focused view clips the chassis width");
            for (Key key : Key.getAllMasks()) {
                Rectangle bounds = key.getShape().getBounds();
                Point topLeft = map.imagePointToComponent(bounds.x, bounds.y);
                Point bottomRight = map.imagePointToComponent(bounds.x + bounds.width, bounds.y + bounds.height);
                ProfileImportTest.check(topLeft.x >= 0 && topLeft.y >= 0
                        && bottomRight.x <= map.getWidth() && bottomRight.y <= map.getHeight(),
                        "focused view cropped an assignable control");
                Point center = map.imagePointToComponent(bounds.getCenterX(), bounds.getCenterY());
                ProfileImportTest.check(map.keyAtComponent(center) == key, "focused hit regions no longer track keys");
            }
        }
        gui.setSize(1920, 1080);
        render(gui, output);
        left.doClick();
        ProfileImportTest.check(profiles.isVisible() && !editor.isVisible() && theatre.isVisible(),
                "left chevron did not reopen profiles and restore the theatre button");
        ProfileImportTest.check("Hide profiles sidebar".equals(left.getToolTipText())
                && "Show editor sidebar".equals(right.getToolTipText()), "sidebar actions do not match visibility");
        right.doClick();
        ProfileImportTest.check(profiles.isVisible() && editor.isVisible(), "right chevron did not reopen editor");
        left.doClick();
        right.doClick();
        ProfileImportTest.check(theatre.isSelected() && !theatre.isVisible(), "hiding both sidebars did not enter theatre");
        right.doClick();
        ProfileImportTest.check(!profiles.isVisible() && editor.isVisible() && !theatre.isSelected(),
                "editor cannot be restored independently from theatre");
        left.doClick();

    }

    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            try {
                checkChordEditing();
                Properties chordPreview = new Properties(); chordPreview.setProperty("name", "Sprint"); chordPreview.setProperty("action", "c,42,17");
                var chordView = CommandEditor.build(chordPreview); chordView.panel().setSize(700, 660);
                chordView.panel().setSize(chordView.panel().getPreferredSize());
                render(chordView.panel(), Path.of(args[0]).resolveSibling("g13-chord-dialog.png"));
                var quickPreview = CommandEditor.build(new Properties(), true); quickPreview.capture().start();
                quickPreview.panel().setSize(quickPreview.panel().getPreferredSize());
                render(quickPreview.panel(), Path.of(args[0]).resolveSibling("g13-quick-keypress.png"));
                combo(quickPreview.panel(), "Keypress").setSelectedItem("Special Key");
                quickPreview.panel().setSize(quickPreview.panel().getPreferredSize());
                render(quickPreview.panel(), Path.of(args[0]).resolveSibling("g13-special-key.png"));
                checkDropdownClicks();
                UiTheme.apply(false);
                Properties validState = new Properties();
                validState.setProperty("profile", "default");
                validState.setProperty("layout", "2");
                ProfileImportTest.check(DriverState.parse(validState).orElseThrow().layout() == 2,
                        "valid driver layout state was not accepted");
                ProfileImportTest.check(!DriverState.fresh(DriverState.parse(validState).orElseThrow(), 10000),
                        "legacy state was treated as live activation confirmation");
                validState.setProperty("updated-at", "10000");
                validState.setProperty("bindings-loaded", "true");
                var liveState = DriverState.parse(validState).orElseThrow();
                ProfileImportTest.check(DriverState.fresh(liveState, 15000) && liveState.bindingsLoaded()
                        && !DriverState.fresh(liveState, 15001) && !DriverState.fresh(liveState, 9999),
                        "heartbeat expiry/future timestamp validation failed");
                Path stateFile = Files.createTempFile("g13-heartbeat-", ".properties");
                try {
                    try (var output = Files.newOutputStream(stateFile)) { validState.store(output, null); }
                    ProfileImportTest.check(DriverState.read(stateFile, 10001).isPresent()
                            && DriverState.read(stateFile, 15001).isEmpty(), "stale driver file was accepted");
                    Files.writeString(stateFile, "profile=" + (char) 92 + "uZZZZ\n");
                    ProfileImportTest.check(DriverState.read(stateFile, 10001).isEmpty(), "malformed driver properties were accepted");
                } finally { Files.deleteIfExists(stateFile); }
                validState.setProperty("layout-event", "12345");
                ProfileImportTest.check("12345".equals(DriverState.parse(validState).orElseThrow().layoutEvent()),
                        "driver layout event was not parsed");
                validState.setProperty("pressed", "0,29,39");
                validState.setProperty("press-events", "123," + "0,".repeat(38) + "456");
                var inputState = DriverState.parse(validState).orElseThrow();
                ProfileImportTest.check(inputState.pressedKeys().equals(Set.of(0, 29, 39))
                        && inputState.pressEvents().equals(Map.of(0, 123L, 39, 456L)), "hardware input state parsing failed");
                validState.setProperty("pressed", "40");
                ProfileImportTest.check(DriverState.parse(validState).isEmpty(), "invalid hardware key accepted");
                validState.remove("pressed");
                validState.remove("press-events");
                validState.setProperty("layout", "7");
                ProfileImportTest.check(DriverState.parse(validState).isEmpty(), "invalid driver layout state was accepted");
                // Initialize the legacy files as a real first launch would.
                new G13();
                byte[] legacy = Files.readAllBytes(Configs.getRootDir().resolve("bindings-0.properties"));
                Properties[] banks = new Properties[4];
                for (int i = 0; i < 4; i++) { banks[i] = new Properties(); banks[i].setProperty("color", "255,255,255"); }
                banks[0].setProperty("G0", "c,42,17");
                banks[0].setProperty("G1", "m,0,0");
                banks[1].setProperty("G0", "p,k.32");
                banks[2].setProperty("G0", "p,k.18");
                Properties textMacro = new Properties();
                textMacro.setProperty("id", "0");
                textMacro.setProperty("name", "Imported greeting");
                textMacro.setProperty("type", "text");
                textMacro.setProperty("text", "hello\n");
                textMacro.setProperty("characterDelay", "0");
                textMacro.setProperty("sequence", TextMacroCodec.sequence("hello\n", 0));
                var store = new ProfileStore(Configs.getRootDir());
                var saved = store.save(new LogitechProfileImporter.Result("Example game", "synthetic", java.util.List.of(), banks,
                    java.util.List.of(textMacro), java.util.List.of(), 1, java.util.List.of()));
                BufferedImage sourceIcon = new BufferedImage(300, 100, BufferedImage.TYPE_INT_RGB);
                Graphics2D sourceGraphics = sourceIcon.createGraphics();
                sourceGraphics.setColor(Color.MAGENTA);
                sourceGraphics.fillRect(0, 0, 300, 100);
                sourceGraphics.dispose();
                Path iconSource = Path.of(args[0]).resolveSibling("source-icon.png");
                ImageIO.write(sourceIcon, "png", iconSource.toFile());
                saved = store.update(saved, "/games/example-game", iconSource);
                ProfileImportTest.check(saved.icon() != null && ImageIO.read(saved.icon().toFile()).getWidth() == 128,
                        "icon was not normalized into profile storage");
                G13 gui = new G13();
                ProfileSidebar sidebar = find(gui, ProfileSidebar.class);
                JList<?> selector = find(sidebar, JList.class);
                selector.setSelectedValue(saved, true);
                ProfileImportTest.check(button(sidebar, "Choose running application…") != null,
                        "running application picker is missing");
                JTextField profileName = textField(sidebar, "Example game");
                profileName.setText("Renamed example");
                button(sidebar, "Save details").doClick();
                saved = store.find(saved.id());
                ProfileImportTest.check(saved.name().equals("Renamed example"), "profile name edit was not saved");
                ProfileImportTest.check(Configs.getConfigDir().equals(store.directory(saved)), "selection did not change editor storage");
                ProfileImportTest.check(store.defaultProfile().id().equals("default"), "editing selection changed default");
                ProfileImportTest.check(store.persistentProfile().isEmpty(), "editing selection enabled persistence");
                ProfileImportTest.check(saved.applications().equals(java.util.List.of("example-game")), "application basename was not saved");
                ProfileImportTest.check(find(gui, MacroEditorPanel.class) == null, "macro editor still occupies the command sidebar");
                Properties command = CommandStore.load(Configs.getConfigDir()).stream().filter(c -> "text".equals(c.getProperty("type"))).findFirst().orElseThrow();
                var dialog = CommandEditor.build(command);
                dialog.panel().setSize(700, 660);
                render(dialog.panel(), Path.of(args[0]).resolveSibling("g13-command-dialog.png"));
                ProfileImportTest.check(checkDropdownUis(dialog.panel()) >= 5, "command dialog dropdowns do not use themed behavior");
                textField(dialog.panel(), command.getProperty("name")).setText("Draft command name");
                combo(dialog.panel(), "Once").setSelectedIndex(2);
                Properties staged = dialog.commit().get();
                ProfileImportTest.check("Draft command name".equals(staged.getProperty("name")) && !staged.getProperty("name").equals(command.getProperty("name")), "dialog mutated the live command before Save");
                ProfileImportTest.check("toggle".equals(staged.getProperty("repeatmode")), "command dialog did not save toggle playback");
                Properties unsupported = new Properties(); unsupported.setProperty("id", "unsupported"); unsupported.setProperty("name", "DPI"); unsupported.setProperty("action", "unsupported"); unsupported.setProperty("unsupported", "mouse-specific DPI");
                var unsupportedDialog = CommandEditor.build(unsupported);
                ProfileImportTest.check("unsupported".equals(unsupportedDialog.commit().get().getProperty("action")) && unsupportedDialog.commit().get().containsKey("unsupported"), "renaming unsupported command silently changed its behavior");
                Properties draft = new Properties(); draft.putAll(command);
                MacroEditorPanel editor = new MacroEditorPanel(); editor.editDraft(draft);
                JComboBox<?> macroType = combo(editor, "Keystrokes");
                ProfileImportTest.check(macroType.getSelectedIndex() == 1, "imported text command did not open as text");
                JTextArea textEditor = find(editor, JTextArea.class);
                textEditor.setText("Updated!\n"); editor.commitDraft();
                ProfileImportTest.check("Updated!\n".equals(draft.getProperty("text")) && draft.getProperty("sequence").endsWith("kd.28,ku.28"), "text editor did not generate runnable output");
                ProfileImportTest.check(!CommandStore.load(Configs.getConfigDir()).stream().filter(c -> c.getProperty("id").equals(command.getProperty("id"))).findFirst().orElseThrow().getProperty("text").equals("Updated!\n"), "draft editor wrote before Save");
                draft.setProperty("name", "Edited imported command"); CommandStore.save(Configs.getConfigDir(), draft);
                checkSimpleKeyCapture();
                checkCommandAssociationEditing();
                KeybindPanel bindings = find(gui, KeybindPanel.class);
                combo(bindings, "Mapped keys").setSelectedIndex(1);
                ProfileImportTest.check("absolute".equals(Configs.loadBindings(0).getProperty("stick")),
                        "joystick mode editor did not save analog mode");
                bindings.setSelectedKey(Key.getKeyFor(0));
                ProfileImportTest.check("c,42,17".equals(ProfileImportTest.savedAction(Configs.getConfigDir(), 0, "G0")), "viewing chord changed binding");
                bindings.reloadCommands();
                JList<?> commandList = find(bindings, JList.class);
                for (int i = 0; i < commandList.getModel().getSize(); i++) if ("Edited imported command".equals(((Properties)commandList.getModel().getElementAt(i)).getProperty("name"))) commandList.setSelectedIndex(i);
                button(bindings, "Assign to button").doClick();
                ProfileImportTest.check("Edited imported command".equals(Key.getKeyFor(0).getMappedValue()), "assignment preview did not use the command name");
                bindings.setSelectedKey(Key.getKeyFor(2)); button(bindings, "Assign to button").doClick();
                ProfileImportTest.check(Configs.loadBindings(0).getProperty("G0").equals(Configs.loadBindings(0).getProperty("G2")), "assigning a reusable command duplicated it");
                draft.setProperty("name", "Renamed shared command"); CommandStore.save(Configs.getConfigDir(), draft);
                bindings.reloadCommands();
                button(bindings, "Assign to button").doClick();
                ProfileImportTest.check("Renamed shared command".equals(Key.getKeyFor(0).getMappedValue()) && "Renamed shared command".equals(Key.getKeyFor(2).getMappedValue()), "shared rename did not update both labels");
                ProfileImportTest.check(button(sidebar, "New…") != null && button(sidebar, "Import…") != null,
                        "new and import actions are not below the profile list");
                JCheckBox automatic = checkbox(sidebar, "Automatic profile selection");
                ProfileImportTest.check(automatic != null && automatic.isSelected(), "automatic selection control missing");
                automatic.doClick();
                sidebar.refresh(saved);
                ProfileImportTest.check(!automatic.isSelected() && !store.automaticSelectionEnabled(),
                        "automatic selection toggle did not persist across refresh");
                automatic.doClick();
                JCheckBox persistentDetails = checkbox(sidebar, "Persistent profile");
                ProfileImportTest.check(persistentDetails != null,
                        "persistent profile control is missing from profile details");
                JComboBox<?> editorLayout = layoutBox(gui);
                editorLayout.setSelectedIndex(2);
                checkProfileMenuClicks(sidebar);
                JPopupMenu profileMenu = sidebar.profileMenu(saved);
                ProfileImportTest.check(menuItem(profileMenu, "Copy…").isEnabled()
                        && menuItem(sidebar.profileMenu(store.find("default")), "Copy…").isEnabled(),
                        "named and existing-bindings profiles must be copyable");
                menuItem(profileMenu, "Set Default").doClick();
                ProfileImportTest.check(store.defaultProfile().id().equals(saved.id()), "default button failed");
                persistentDetails.doClick();
                ProfileImportTest.check(store.persistentProfile().orElseThrow().id().equals(saved.id()),
                        "persistent profile details control failed to enable persistence");
                ProfileImportTest.check(((JCheckBoxMenuItem) menuItem(sidebar.profileMenu(saved), "Set Persistent")).isSelected(),
                        "persistent menu did not reflect the details control");
                gui.applyDriverState(new DriverState.Snapshot("default", 2, "pending", Set.of(), Map.of(), 10000, true));
                ProfileImportTest.check(hasLabel(gui, "Pending: " + saved.name()), "request was shown as confirmed before driver activation");
                gui.applyDriverState(new DriverState.Snapshot(saved.id(), 2, "confirmed", Set.of(), Map.of(), 10000, true));
                ProfileImportTest.check(hasLabel(gui, "Active: " + saved.name()) && !hasLabel(gui, "Pending:"),
                        "driver-confirmed profile did not clear pending status");
                gui.applyDriverState(new DriverState.Snapshot(saved.id(), 2, "failed", Set.of(), Map.of(), 10000, false));
                ProfileImportTest.check(hasLabel(gui, "Profile load failed:") && hasLabel(gui, "Pending:"),
                        "failed binding load was presented as confirmed activation");
                persistentDetails.doClick();
                ProfileImportTest.check(store.persistentProfile().isEmpty(),
                        "persistent profile details control failed to disable persistence");
                JCheckBoxMenuItem persistence = (JCheckBoxMenuItem) menuItem(sidebar.profileMenu(saved), "Set Persistent");
                persistence.doClick();
                ProfileImportTest.check(store.persistentProfile().orElseThrow().id().equals(saved.id()), "persistent toggle failed");
                ProfileImportTest.check(persistentDetails.isSelected(),
                        "profile details did not reflect the persistent menu");
                persistence.doClick();
                ProfileImportTest.check(store.persistentProfile().isEmpty() && !persistentDetails.isSelected(),
                        "persistent menu failed to disable persistence or update profile details");
                ProfileImportTest.check(editorLayout.getSelectedIndex() == 2,
                        "persistent profile selection unexpectedly reset the editing layout");
                ProfileImportTest.check(menuItem(sidebar.profileMenu(store.find("default")), "Delete").isEnabled() == false,
                        "existing-bindings profile can be deleted");
                ProfileImportTest.check(menuItem(sidebar.profileMenu(saved), "Delete").isEnabled(),
                        "named profile delete action is disabled");
                selector.setSelectedValue(store.find("default"), true);
                ProfileImportTest.check(Arrays.equals(legacy, Files.readAllBytes(Configs.getRootDir().resolve("bindings-0.properties"))), "switching damaged legacy bindings");
                selector.setSelectedValue(saved, true);
                bindings.setSelectedKey(Key.getKeyFor(0));
                ImageMap imageMap = find(gui, ImageMap.class);
                for (Dimension size : java.util.List.of(new Dimension(491, 710), new Dimension(820, 500), new Dimension(360, 760))) {
                    imageMap.setSize(size);
                    Point keyCenter = imageMap.imagePointToComponent(80, 203);
                    ProfileImportTest.check(imageMap.keyAtComponent(keyCenter) == Key.getKeyFor(0),
                            "resized keypad hit region no longer tracks its image");
                }
                BufferedImage measure = new BufferedImage(100, 30, BufferedImage.TYPE_INT_RGB);
                Graphics2D mg = measure.createGraphics();
                mg.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 14));
                FontMetrics metrics = mg.getFontMetrics();
                for (String value : java.util.List.of("A very long macro name", "Long text block ".repeat(200), "😀".repeat(30))) {
                    for (int width : new int[] {0, 5, 20, 45, 90}) {
                        String fitted = ImageMap.elide(value, metrics, width);
                        ProfileImportTest.check(metrics.stringWidth(fitted) <= width, "label exceeds available width");
                        ProfileImportTest.check(fitted.isEmpty() || fitted.endsWith("…"), "long label lacks ellipsis");
                    }
                }
                mg.dispose();
                ProfileImportTest.check("G1".equals(ImageMap.keyName(Key.getKeyFor(0))), "physical label is off by one");
                ProfileImportTest.check("M1".equals(ImageMap.keyName(Key.getKeyFor(29))), "layout key label is incorrect");
                for (Key key : Key.getAllMasks()) {
                    Rectangle area = ImageMap.labelBounds(key.getShape(), 12);
                    ProfileImportTest.check(area.isEmpty() || key.getShape().contains(area), "label escapes a slanted key");
                }
                Key.getKeyFor(0).setMappedValue("Macro: A very long macro name with a text block\nsecond line");
                ProfileImportTest.check(!ImageMap.bindingLabel(Key.getKeyFor(0)).contains("\n"), "multiline label was not normalized");
                Key.getKeyFor(1).setMappedValue("W");
                Key.getKeyFor(2).setMappedValue("Chord: Shift + W");
                Key.getKeyFor(3).setMappedValue("Macro: /dancenord");
                Key.getKeyFor(4).setMappedValue("Space");
                Key.getKeyFor(5).setMappedValue("Macro: Heal");
                Key.getKeyFor(6).setMappedValue("Macro: Inventory");
                imageMap.setSize(1100, 1200);
                Path referencePath = Path.of(args[0]).resolveSibling("g13-keypad-reference.png");
                render(imageMap, referencePath);
                Point hover = imageMap.imagePointToComponent(80, 203);
                String tooltip = imageMap.getToolTipText(new java.awt.event.MouseEvent(imageMap,
                        java.awt.event.MouseEvent.MOUSE_MOVED, 0, 0, hover.x, hover.y, 0, false));
                ProfileImportTest.check(tooltip.contains("A very long macro name") && tooltip.contains("G1</b>"),
                        "hover description lost the full binding or physical key name");
                checkActiveProfiles(gui, store, saved);
                gui.setSize(gui.getPreferredSize());
                ProfileImportTest.check(checkDropdownUis(gui) == 2, "main form dropdown coverage changed");
                BufferedImage light = render(gui, Path.of(args[0]));
                checkbox(sidebar, "Dark mode").doClick();
                ProfileImportTest.check(UiTheme.isDark(), "dark-mode control did not apply the theme");
                ProfileImportTest.check(Files.readString(Configs.getRootDir().resolve("ui.properties")).contains("theme=dark"),
                        "dark-mode preference was not persisted");
                SwingUtilities.updateComponentTreeUI(gui);
                Path darkPath = Path.of(args[0]).resolveSibling("g13-ui-dark.png");
                ProfileImportTest.check(checkDropdownUis(gui) == 2, "theme switch lost form-wide dropdown handling");
                BufferedImage dark = render(gui, darkPath);
                ProfileImportTest.check(light.getRGB(1, 1) != dark.getRGB(1, 1), "dark mode did not change the application surface");
                checkHardwareHighlights(imageMap, Path.of(args[0]).resolveSibling("g13-hardware-pressed.png"));
                editorLayout.setSelectedIndex(0);
                checkCommandDrop(gui, CommandStore.load(Configs.getConfigDir()).stream()
                        .filter(p -> "c,42,17".equals(p.getProperty("action"))).findFirst().orElseThrow());
                checkHardwareLayouts(gui);
                checkPreviewDoubleClick(gui);
                checkSidebarResize(gui);
                checkTheatre(gui, Path.of(args[0]).resolveSibling("g13-theatre-dark.png"));
                UiTheme.apply(false);
                SwingUtilities.updateComponentTreeUI(gui);
                checkTheatre(gui, Path.of(args[0]).resolveSibling("g13-theatre-light.png"));
                System.out.println("Headless GUI profiles, themes, menus, theatre, spacing, and resize alignment tests passed.");
            } catch (Exception e) { throw new RuntimeException(e); }
        });
    }
}
