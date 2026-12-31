package com.booker.g13;

import java.awt.*;
import java.awt.event.KeyEvent;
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
            if (c instanceof JButton b && (label.equals(b.getText()) || label.equals(b.getAccessibleContext().getAccessibleName()))) return b;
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

    static void checkScreen(ImageMap map, Color expected) {
        Point center = map.imagePointToComponent(244, 55);
        ProfileImportTest.check(map.contains(center), "keypad preview cropped the LCD");
        BufferedImage image = new BufferedImage(map.getWidth(), map.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        map.paint(graphics);
        graphics.dispose();
        ProfileImportTest.check(image.getRGB(center.x, center.y) == expected.getRGB(),
                "LCD preview did not show " + expected);
    }

    // The preview center is pixel (80,21), bit 5 of the third 160-byte strip.
    static String centerFrame() {
        byte[] frame = new byte[160 * 6];
        for (int x = 77; x <= 83; ++x) frame[320 + x] = 0x7c;
        return java.util.HexFormat.of().formatHex(frame);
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
        checkScreen(map, editor.layoutColor());
        Properties feedback = new Properties();
        feedback.setProperty("profile", profileId);
        feedback.setProperty("layout", "1");
        feedback.setProperty("layout-event", "100");
        feedback.setProperty("bindings-loaded", "true");
        feedback.setProperty("screen-color", "255,0,0");
        gui.applyDriverState(DriverState.parse(feedback).orElseThrow());
        checkScreen(map, Color.RED);
        feedback.setProperty("screen-color", "0,255,0");
        gui.applyDriverState(DriverState.parse(feedback).orElseThrow());
        checkScreen(map, Color.GREEN);
        feedback.setProperty("lcd-frame", centerFrame());
        gui.applyDriverState(DriverState.parse(feedback).orElseThrow());
        checkScreen(map, Color.BLACK);
        feedback.setProperty("screen-color", "0,0,204");
        gui.applyDriverState(DriverState.parse(feedback).orElseThrow());
        checkScreen(map, Color.WHITE);
        feedback.setProperty("screen-color", "0,255,0");
        for (String invalid : new String[]{"00", "zz".repeat(960), ""}) {
            feedback.setProperty("lcd-frame", invalid);
            gui.applyDriverState(DriverState.parse(feedback).orElseThrow());
            checkScreen(map, Color.GREEN);
        }
        feedback.setProperty("screen-color", "999,0,0");
        gui.applyDriverState(DriverState.parse(feedback).orElseThrow());
        checkScreen(map, editor.layoutColor());
        ProfileImportTest.check(layouts.getSelectedIndex() == 0, "unchanged poll overwrote manual editing layout");
        gui.applyDriverState(new DriverState.Snapshot(profileId, 1, "101"));
        ProfileImportTest.check(layouts.getSelectedIndex() == 1, "reselecting the hardware layout did not synchronize");
        toggle(gui, "Theatre").doClick();
        layout(gui);
        gui.applyDriverState(new DriverState.Snapshot("default", 2, "102", Set.of(), Map.of(), 20000, true, Color.BLUE, ""));
        checkScreen(map, Color.BLUE);
        gui.applyDriverState(new DriverState.Snapshot("default", 2, "102", Set.of(), Map.of(), 20000, true, Color.BLUE, centerFrame()));
        checkScreen(map, Color.WHITE);
        ProfileImportTest.check(layouts.getSelectedIndex() == 2 && toggle(gui, "Theatre").isSelected()
                && profiles.selected().id().equals(profileId)
                && Key.getKeyFor(0).getMappedValue().equals(JavaToLinuxKeymapping.cKeyCodeToString(18)),
                "hardware change did not update theatre or unexpectedly changed the editing profile");
        gui.clearDriverState();
        checkScreen(map, editor.layoutColor());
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
    static void checkWindowRestore() throws Exception {
        Dimension preferred = new Dimension(1300, 850), minimum = new Dimension(1100, 720);
        Rectangle primary = new Rectangle(0, 32, 1920, 1048);
        Rectangle left = new Rectangle(-1920, 0, 1920, 1080);
        Rectangle saved = new Rectangle(-1700, 110, 1500, 860);
        ProfileImportTest.check(WindowState.fit(saved, preferred, minimum, java.util.List.of(primary, left)).equals(saved),
                "valid position on the left display was lost");
        Rectangle fallback = WindowState.fit(saved, preferred, minimum, java.util.List.of(primary));
        ProfileImportTest.check(primary.contains(fallback) && fallback.getCenterX() == primary.getCenterX(),
                "removed monitor left the window offscreen");
        Rectangle portrait = new Rectangle(-900, 32, 900, 1568);
        Rectangle rotated = WindowState.fit(saved, preferred, minimum, java.util.List.of(primary, portrait));
        ProfileImportTest.check(portrait.contains(rotated) && rotated.width == 900, "rotated display clips the window");
        Rectangle edge = WindowState.fit(new Rectangle(1200, 0, 1250, 900), preferred, minimum, java.util.List.of(primary));
        ProfileImportTest.check(primary.contains(edge) && edge.y == 32 && edge.x == 670, "window overlaps desktop insets");
        Path file = Configs.getRootDir().resolve("window.properties");
        ProfileImportTest.check(!new WindowState(file).shouldRestore(), "first launch should stay tray-only");
        Properties session = new Properties();
        session.setProperty("open", "true");
        CommandStore.atomic(file, session);
        ProfileImportTest.check(new WindowState(file).shouldRestore(), "interrupted editor did not reopen");
        ProcessHandle self = ProcessHandle.current();
        session.setProperty("pid", Long.toString(self.pid()));
        session.setProperty("started", self.info().startInstant().orElseThrow().toString());
        CommandStore.atomic(file, session);
        ProfileImportTest.check(!new WindowState(file).shouldRestore(), "driver restart would duplicate an open editor");
        session.setProperty("open", "false");
        session.remove("pid");
        CommandStore.atomic(file, session);
        ProfileImportTest.check(!new WindowState(file).shouldRestore(), "closed editor would reopen");
    }

    static void checkMacroEvents() throws Exception {
        Properties original = new Properties();
        original.setProperty("name", "Mixed input");
        original.setProperty("action", "s");
        original.setProperty("sequence", "kd.42,ku.42");
        var view = CommandEditor.build(original);
        var editor = view.macro();
        var list = find(editor, JList.class);
        list.setSelectedIndex(0);
        var picker = new MacroEventPanel();
        picker.type.setSelectedItem("Mouse button");
        picker.key.setSelectedItem(JavaToLinuxKeymapping.C_CODE_TO_DATA.get(272));
        picker.action.setSelectedItem("Double-click");
        editor.insertSteps(picker.steps());
        ProfileImportTest.check(list.getSelectedIndex() == 5, "insertion did not select the end of the double-click");

        picker.type.setSelectedItem("Mouse wheel");
        for (int i = 0; i < 4; i++) {
            picker.action.setSelectedIndex(i);
            editor.insertSteps(picker.steps());
        }
        list.clearSelection();
        picker.type.setSelectedItem("Keyboard");
        picker.key.setSelectedItem(JavaToLinuxKeymapping.C_CODE_TO_DATA.get(30));
        picker.action.setSelectedItem("Press only");
        editor.insertSteps(picker.steps());
        boolean rejected = false;
        try { view.commit().get(); } catch (IllegalArgumentException expected) { rejected = true; }
        ProfileImportTest.check(rejected, "accepted a manual press without a release");
        editor.insertSteps(java.util.List.of("d.100"));
        picker.action.setSelectedItem("Release only");
        editor.insertSteps(picker.steps());
        picker.type.setSelectedItem("Media");
        picker.key.setSelectedItem(JavaToLinuxKeymapping.C_CODE_TO_DATA.get(164));
        editor.insertSteps(picker.steps());
        picker.type.setSelectedItem("Function keys (F1–F24)");
        picker.key.setSelectedItem(JavaToLinuxKeymapping.C_CODE_TO_DATA.get(194));
        editor.insertSteps(picker.steps());
        picker.type.setSelectedItem("Key combination");
        picker.capture.start();
        captureEvent(picker.capture, KeyEvent.KEY_PRESSED, KeyEvent.VK_CONTROL, KeyEvent.KEY_LOCATION_LEFT);
        captureKey(picker.capture, KeyEvent.VK_W, KeyEvent.KEY_LOCATION_STANDARD);
        captureEvent(picker.capture, KeyEvent.KEY_RELEASED, KeyEvent.VK_CONTROL, KeyEvent.KEY_LOCATION_LEFT);
        editor.insertSteps(picker.steps());
        String sequence = "kd.42,kd.272,ku.272,d.50,kd.272,ku.272,wv.1,wv.-1,wh.-1,wh.1,ku.42,"
                + "kd.30,d.100,ku.30,kd.164,ku.164,kd.194,ku.194,kd.29,kd.17,ku.17,ku.29";
        Properties edited = view.commit().get();
        ProfileImportTest.check(sequence.equals(edited.getProperty("sequence")), "manual steps lost order or key codes");
        ProfileImportTest.check("kd.42,ku.42".equals(original.getProperty("sequence")), "manual events changed original before save");
        Path folder = Files.createTempDirectory("g13-events-");
        try {
            edited.setProperty("id", "mixed");
            CommandStore.save(folder, edited);
            var reopened = CommandEditor.build(CommandStore.load(folder).get(0));
            ProfileImportTest.check(sequence.equals(reopened.commit().get().getProperty("sequence")), "manual events changed on reopen");
        } finally {
            try (var paths = Files.walk(folder)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
    }

    static void checkStepReordering() {
        Properties command = new Properties();
        command.setProperty("action", "s");
        String original = "kd.17,d.52,ku.17,kd.18,d.75,ku.18";
        command.setProperty("sequence", original);
        var view = CommandEditor.build(command);
        var editor = view.macro();
        var list = find(editor, JList.class);
        ProfileImportTest.check(list.getDropMode() == DropMode.INSERT && !editor.moveSteps(0),
                "macro list needs an insertion target and a selection");
        list.setSelectionInterval(0, 2);
        ProfileImportTest.check(!editor.moveSteps(1) && !editor.moveSteps(3) && !editor.moveSteps(-1)
                && !editor.moveSteps(7), "invalid or unchanged drop modified sequence");
        ProfileImportTest.check(editor.moveSteps(6) && Arrays.equals(list.getSelectedIndices(), new int[]{3, 4, 5})
                && "kd.18,d.75,ku.18,kd.17,d.52,ku.17".equals(view.commit().get().getProperty("sequence")),
                "moving a block down changed its order, selection, or destination");
        ProfileImportTest.check(original.equals(command.getProperty("sequence")), "drag changed live sequence before Save");
        ProfileImportTest.check(editor.moveSteps(0) && original.equals(view.commit().get().getProperty("sequence")),
                "moving to the first row failed");
        list.setSelectedIndices(new int[]{1, 4});
        ProfileImportTest.check(editor.moveSteps(2) && Arrays.equals(list.getSelectedIndices(), new int[]{1, 2})
                && "kd.17,d.52,d.75,ku.17,kd.18,ku.18".equals(view.commit().get().getProperty("sequence")),
                "disjoint steps lost relative order");
        list.setSelectedIndex(1);
        editor.edit();
        var value = find(list, JTextField.class);
        value.setText("-10");
        ProfileImportTest.check(!editor.moveSteps(6), "drag accepted an invalid pending delay");
        value.setText("95");
        ProfileImportTest.check(editor.moveSteps(6) && "kd.17,d.75,ku.17,kd.18,ku.18,d.95".equals(view.commit().get().getProperty("sequence")),
                "drag lost a pending delay");
        list.setSelectedIndex(0);
        editor.moveSteps(6);
        boolean rejected = false;
        try { view.commit().get(); } catch (IllegalArgumentException invalid) { rejected = true; }
        ProfileImportTest.check(rejected, "saving accepted a release before its press");
        editor.startStopRecording();
        ProfileImportTest.check(list.getTransferHandler().getSourceActions(list) == TransferHandler.NONE,
                "recording allowed drag");
        editor.startStopRecording();
        combo(view.panel(), "Keystrokes").setSelectedIndex(1);
        ProfileImportTest.check(list.getTransferHandler().getSourceActions(list) == TransferHandler.NONE,
                "text mode allowed drag");
    }

    static void checkInlineDelay() {
        Properties original = new Properties();
        original.setProperty("action", "s");
        original.setProperty("sequence", "kd.18,d.52,ku.18");
        var view = CommandEditor.build(original);
        var editor = view.macro();
        var list = find(editor, JList.class);
        var value = find(list, JTextField.class);
        view.panel().setSize(view.panel().getPreferredSize());
        layout(view.panel());
        list.setSelectedIndex(1);
        button(editor, "Edit delay").doClick(0);
        ProfileImportTest.check(value.getParent().isVisible() && "52".equals(value.getSelectedText())
                && list.getCellBounds(1, 1).contains(value.getParent().getBounds()), "delay not editable in the selected row");
        for (String invalid : new String[]{"", "-1", "60001", "bad"}) {
            value.setText(invalid);
            value.postActionEvent();
            ProfileImportTest.check(value.getParent().isVisible() && "d.52".equals(list.getModel().getElementAt(1)),
                    "invalid delay changed the macro");
        }
        value.setText("250");
        value.postActionEvent();
        ProfileImportTest.check(!value.getParent().isVisible() && "d.250".equals(list.getModel().getElementAt(1)),
                "Enter did not apply delay");
        editor.edit();
        value.setText("300");
        var escape = KeyStroke.getKeyStroke("ESCAPE");
        value.getActionMap().get(value.getInputMap().get(escape)).actionPerformed(new java.awt.event.ActionEvent(value, 0, "cancel"));
        ProfileImportTest.check("d.250".equals(list.getModel().getElementAt(1)), "Escape changed existing delay");
        editor.addDelay();
        ProfileImportTest.check("100".equals(value.getSelectedText()), "new delay did not open inline");
        value.getActionMap().get(value.getInputMap().get(escape)).actionPerformed(new java.awt.event.ActionEvent(value, 0, "cancel"));
        ProfileImportTest.check(list.getModel().getSize() == 3 && list.getSelectedIndex() == 1,
                "cancelling delay insertion changed sequence or position");
        editor.addDelay();
        value.setText("60000");
        ProfileImportTest.check("kd.18,d.250,d.60000,ku.18".equals(view.commit().get().getProperty("sequence")),
                "saving with an active edit lost or misplaced delay");
        ProfileImportTest.check("kd.18,d.52,ku.18".equals(original.getProperty("sequence")), "editing changed live command");
    }

    static void checkColorPicker() {
        for (boolean dark : new boolean[]{false, true}) {
            UiTheme.apply(dark);
            Color initial = new Color(12, 80, 255);
            var picker = new ScreenColorPicker(initial);
            picker.setSize(picker.getPreferredSize());
            layout(picker);
            JTextField hex = textField(picker, "#0C50FF");
            JTextField rgb = textField(picker, "12,80,255");
            var slider = find(picker, JSlider.class);
            BufferedImage image = new BufferedImage(picker.getWidth(), picker.getHeight(), BufferedImage.TYPE_INT_RGB);
            Graphics2D graphics = image.createGraphics();
            picker.printAll(graphics);
            graphics.dispose();
            Point corner = SwingUtilities.convertPoint(slider, 2, 2, picker);
            ProfileImportTest.check(slider.getBackground().equals(picker.getBackground())
                    && image.getRGB(corner.x, corner.y) == picker.getBackground().getRGB(),
                    "brightness slider background does not match the picker theme");
            hex.setText("ff0080");
            ProfileImportTest.check("255,0,128".equals(rgb.getText()), "hex did not update RGB");
            rgb.setText("300,0,0");
            ProfileImportTest.check(picker.selection() == null, "invalid color could be applied");
            rgb.setText("0, 128, 0");
            ProfileImportTest.check("#008000".equals(hex.getText()) && slider.getValue() == 128,
                    "RGB edit did not update brightness and hex");
            slider.setValue(0);
            ProfileImportTest.check(Color.BLACK.equals(picker.selection()), "zero brightness must produce black");
            slider.setValue(255);
            ProfileImportTest.check(Color.GREEN.equals(picker.selection()), "brightness lost the chosen hue at black");
            var wheel = (JComponent) picker.getComponent(0);
            int x = wheel.getWidth() / 2, y = wheel.getHeight() / 2;
            wheel.dispatchEvent(new java.awt.event.MouseEvent(wheel, java.awt.event.MouseEvent.MOUSE_PRESSED,
                    0, 0, x, y, 1, false, java.awt.event.MouseEvent.BUTTON1));
            ProfileImportTest.check(Color.WHITE.equals(picker.selection()), "center of color wheel is not white");
            wheel.dispatchEvent(new java.awt.event.MouseEvent(wheel, java.awt.event.MouseEvent.MOUSE_DRAGGED,
                    0, java.awt.event.InputEvent.BUTTON1_DOWN_MASK, x * 2, y, 0, false));
            ProfileImportTest.check(Color.RED.equals(picker.selection()), "dragging beyond wheel edge failed to clamp saturation");
            var arrow = new KeyEvent(wheel, KeyEvent.KEY_PRESSED, 0, 0, KeyEvent.VK_RIGHT, KeyEvent.CHAR_UNDEFINED);
            for (var listener : wheel.getKeyListeners()) listener.keyPressed(arrow);
            ProfileImportTest.check(picker.selection().getGreen() > 0, "right arrow did not change hue");
            picker.reset();
            ProfileImportTest.check(initial.equals(picker.selection()), "reset lost original LCD color");

            KeybindPanel panel = new KeybindPanel();
            Properties[] layouts = {new Properties(), new Properties(), new Properties()};
            layouts[0].setProperty("color", "12,80,255");
            panel.setBindings(0, layouts);
            JButton screen = button(panel, "Screen color…");
            ProfileImportTest.check(((ScreenColorPicker.Swatch)screen.getIcon()).color().equals(initial),
                    "layout swatch missed saved color");
            panel.setBindings(1, layouts);
            ProfileImportTest.check(((ScreenColorPicker.Swatch)screen.getIcon()).color().equals(Color.WHITE),
                    "layout swatch retained previous layout color");
        }
        UiTheme.apply(false);
    }

    static void checkMacroLayout() {
        Properties command = new Properties();
        command.setProperty("action", "s");
        command.setProperty("id", "macro-layout");
        command.setProperty("sequence", "kd.17,d.120,ku.17");
        Properties[] layouts = {new Properties(), new Properties(), new Properties()};
        layouts[0].setProperty("G0", "q,macro-layout");
        for (boolean dark : new boolean[]{false, true}) {
            UiTheme.apply(dark);
            var view = CommandEditor.build(command, false, new CommandEditor.Assignments(layouts, "macro-layout"));
            var pane = view.panel();
            pane.setSize(pane.getPreferredSize());
            var list = find(view.macro(), JList.class);
            var playback = combo(pane, "Once");
            var color = find(pane, CommandEditor.MacroColor.class);
            ProfileImportTest.check(!button(color, "Clear color").isEnabled(), "new macro has a color");
            color.select(new Color(0, 128, 255));
            ProfileImportTest.check(!command.containsKey("color"), "color selection changed live command");
            var row = playback.getParent();
            JSpinner delay = find(row, JSpinner.class);
            JSpinner count = (JSpinner) row.getComponent(row.getComponentCount() - 1);
            for (int mode : new int[]{0, 3, 1, 2, 0, 3}) {
                playback.setSelectedIndex(mode);
                layout(pane);
                ProfileImportTest.check(delay.isVisible() == (mode != 0) && count.isVisible() == (mode == 3),
                        "wrong repeat controls for " + playback.getSelectedItem());
                if (mode == 3) {
                    ProfileImportTest.check(count.getY() == playback.getY() && count.getX() + count.getWidth() <= row.getWidth(),
                            "fixed-count playback wrapped or clipped");
                    delay.setValue(250);
                    count.setValue(8);
                }
                ProfileImportTest.check(list.getParent().getHeight() >= 10 * list.getFixedCellHeight(),
                        "macro list has fewer than ten visible steps");
            }
            var saved = view.commit().get();
            ProfileImportTest.check("0,128,255".equals(saved.getProperty("color")), "macro color missing from draft");
            var reopened = CommandEditor.build(saved);
            var restored = find(reopened.panel(), CommandEditor.MacroColor.class);
            ProfileImportTest.check(button(restored, "#0080FF…").getIcon() != null, "missing saved color swatch");
            button(restored, "Clear color").doClick();
            ProfileImportTest.check(!reopened.commit().get().containsKey("color") && saved.containsKey("color"),
                    "clearing the macro color must only affect the draft");
            ProfileImportTest.check("250".equals(saved.getProperty("repeatdelay")) && "8".equals(saved.getProperty("repeatcount")),
                    "changing playback modes lost draft settings");
            JButton edit = button(pane, "Edit delay"), delete = button(pane, "Delete step");
            ProfileImportTest.check(!edit.isEnabled() && !delete.isEnabled(), "step actions enabled with no selection");
            list.setSelectedIndex(1);
            ProfileImportTest.check(edit.isEnabled() && delete.isEnabled() && edit.getIcon() != null && edit.getToolTipText() != null,
                    "selected delay missing accessible edit tool");
            list.setSelectedIndex(0);
            ProfileImportTest.check(!edit.isEnabled() && delete.isEnabled(), "keypress selection enabled delay editing");
            list.getActionMap().get(list.getInputMap().get(KeyStroke.getKeyStroke("DELETE")))
                    .actionPerformed(new java.awt.event.ActionEvent(list, 0, "delete"));
            ProfileImportTest.check(list.getModel().getSize() == 2, "Delete shortcut did not remove selected step");
        }
        UiTheme.apply(false);
    }

    static void checkMacroRecording() {
        Properties original = new Properties();
        original.setProperty("action", "s");
        original.setProperty("sequence", "kd.17,ku.17");
        var view = CommandEditor.build(original);
        MacroEditorPanel editor = view.macro();
        JButton record = button(editor, "Clear and record");
        record.doClick();
        ProfileImportTest.check(editor.isRecording() && record.isEnabled() && "Stop recording".equals(record.getText()),
                "starting recording disabled the Stop button");
        ProfileImportTest.check(!record.getFocusTraversalKeysEnabled(), "Tab would leave the recorder");
        ProfileImportTest.check(!button(editor, "Add delay").isEnabled() && !button(editor, "Add event…").isEnabled(), "editing enabled during capture");
        for (int code : new int[]{KeyEvent.VK_A, KeyEvent.VK_SPACE}) {
            for (int id : new int[]{KeyEvent.KEY_PRESSED, KeyEvent.KEY_RELEASED}) {
                var event = new KeyEvent(record, id, 100, 0, code, KeyEvent.CHAR_UNDEFINED);
                KeyboardFocusManager.getCurrentKeyboardFocusManager().redispatchEvent(record, event);
                ProfileImportTest.check(event.isConsumed() && editor.isRecording(), "macro key triggered a dialog action");
            }
        }
        record.doClick();
        ProfileImportTest.check(!editor.isRecording() && button(editor, "Add delay").isEnabled()
                && record.getFocusTraversalKeysEnabled(), "Stop did not restore editing and navigation");
        ProfileImportTest.check("kd.30,d.0,ku.30,d.0,kd.57,d.0,ku.57".equals(view.commit().get().getProperty("sequence")),
                "recording did not replace the draft with A and Space");
        ProfileImportTest.check("kd.17,ku.17".equals(original.getProperty("sequence")), "recording changed the original command");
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

    static void dragCommand(JList<?> list) {
        var press = new java.awt.event.MouseEvent(list, java.awt.event.MouseEvent.MOUSE_PRESSED, 0,
                java.awt.event.MouseEvent.BUTTON1_DOWN_MASK, 5, 5, 1, false, java.awt.event.MouseEvent.BUTTON1);
        list.getTransferHandler().exportAsDrag(list, press, TransferHandler.COPY);
    }

    static void moveCommand(JList<?> list, ImageMap map, Point point, int type) {
        Point local = SwingUtilities.convertPoint(map, point, list);
        java.awt.event.MouseEvent event = new java.awt.event.MouseEvent(list, type, 0, java.awt.event.MouseEvent.BUTTON1_DOWN_MASK,
                local.x, local.y, 0, false, java.awt.event.MouseEvent.BUTTON1);
        // Skip BasicListUI's native shortcut lookup in the headless toolkit.
        event.consume();
        list.dispatchEvent(event);
    }

    static boolean showsDropBadge(ImageMap map, Point point) {
        BufferedImage image = new BufferedImage(map.getWidth(), map.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        map.paint(g);
        g.dispose();
        return image.getRGB(point.x + 17, point.y + 17) == new Color(42, 217, 154).getRGB();
    }

    static void checkCommandChips() {
        String title = "Shared <macro> & " + "long command name ".repeat(8);
        Properties command = new Properties();
        command.setProperty("name", title);
        command.setProperty("action", "s");
        CommandListRenderer renderer = new CommandListRenderer();
        for (boolean dark : new boolean[]{true, false}) {
            UiTheme.apply(dark);
            JList<Properties> list = new JList<>();
            list.setSize(320, 100);
            command.setProperty("color", "255,0,128");
            renderer.getListCellRendererComponent(list, command, 0, false, false);
            JLabel name = (JLabel) renderer.getComponent(0);
            ProfileImportTest.check(name.getIcon() != null && renderer.getToolTipText().contains("#FF0080"),
                    "command list omitted saved macro color");
            command.remove("color");
            for (boolean selected : new boolean[]{true, false}) {
                var row = renderer.getListCellRendererComponent(list, command, 0, selected, selected);
                ProfileImportTest.check(name.getIcon() == null, "reused row retained a previous command's color");
                ProfileImportTest.check(hasLabel(renderer, title) && hasLabel(renderer, "Macro")
                        && renderer.getToolTipText().contains(title)
                        && renderer.getAccessibleContext().getAccessibleName().contains("Macro"),
                        "command chip lost its name, action, tooltip or accessible description");
                JLabel chip = (JLabel) renderer.getComponent(1);
                Color fill = new Color(dark ? 0xE0ADFF : 0x7436A8);
                ProfileImportTest.check(chip.getBackground().equals(fill)
                        && chip.getForeground().equals(dark ? new Color(0x101827) : Color.WHITE)
                        && chip.getWidth() >= chip.getPreferredSize().width && chip.getX() + chip.getWidth() <= list.getWidth(),
                        "long command name clipped the chip or changed its theme colors");
                BufferedImage image = new BufferedImage(row.getWidth(), row.getHeight(), BufferedImage.TYPE_INT_RGB);
                Graphics2D graphics = image.createGraphics();
                row.paint(graphics);
                graphics.dispose();
                ProfileImportTest.check(image.getRGB(chip.getX() + 6, chip.getY() + chip.getHeight() / 2) == fill.getRGB()
                        && image.getRGB(chip.getX(), chip.getY()) == row.getBackground().getRGB(),
                        "command chip did not render with rounded corners over the row background");
            }
            command.setProperty("unsupported", "Unavailable on this device");
            renderer.getListCellRendererComponent(list, command, 0, false, false);
            ProfileImportTest.check(hasLabel(renderer, "Unsupported") && "Unavailable on this device".equals(renderer.getToolTipText()),
                    "reused renderer lost unsupported status or explanation");
            command.remove("unsupported");
        }
    }

    static BufferedImage renderKeyLabel(ImageMap map, Key key) {
        BufferedImage image = new BufferedImage(162, 26, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setColor(Color.WHITE);
            CommandChip chip = map.previewChip(key);
            ImageMap.drawLabel(g, chip == null ? ImageMap.bindingLabel(key) : chip.text(),
                    new Font(Font.SANS_SERIF, Font.BOLD, 14), new Rectangle(6, 2, 150, 22), 8, chip);
        } finally { g.dispose(); }
        return image;
    }

    static void previewShift(ImageMap map, Component source, int type, int location) {
        KeyEvent event = new KeyEvent(source, type, 0, 0, KeyEvent.VK_SHIFT, KeyEvent.CHAR_UNDEFINED, location);
        ProfileImportTest.check(!map.handleShift(event) && !event.isConsumed(), "preview intercepted keyboard input");
    }

    static void checkKeypadChips() {
        ImageMap map = new ImageMap();
        JTextField source = new JTextField();
        CommandChip macro = CommandChip.forAction("s");
        Key key = Key.getKeyFor(0);
        int left = KeyEvent.KEY_LOCATION_LEFT, right = KeyEvent.KEY_LOCATION_RIGHT;
        int press = KeyEvent.KEY_PRESSED, release = KeyEvent.KEY_RELEASED;
        for (boolean dark : new boolean[]{true, false}) {
            UiTheme.apply(dark);
            key.setMappedValue("Heal", macro);
            BufferedImage normal = renderKeyLabel(map, key);
            ProfileImportTest.check(map.previewChip(key) == null && normal.getRGB(81, 6) != macro.background().getRGB(),
                    "ordinary preview should show just the name");
            previewShift(map, source, press, left);
            previewShift(map, source, press, left);
            previewShift(map, source, press, right);
            previewShift(map, source, release, left);
            BufferedImage shifted = renderKeyLabel(map, key);
            key.setMappedValue("A much longer name", macro);
            BufferedImage renamed = renderKeyLabel(map, key);
            ProfileImportTest.check(map.previewChip(key) == macro && shifted.getRGB(81, 6) == macro.background().getRGB(),
                    "holding either Shift should display the action chip");
            for (int y = 0; y < shifted.getHeight(); y++) for (int x = 0; x < shifted.getWidth(); x++)
                ProfileImportTest.check(shifted.getRGB(x, y) == renamed.getRGB(x, y), "Shift view still displayed the name");
            previewShift(map, source, release, right);
            ProfileImportTest.check(map.previewChip(key) == null, "releasing Shift did not restore command names");
            key.setMappedValue("Long assignment ".repeat(12));
            BufferedImage longText = renderKeyLabel(map, key);
            ProfileImportTest.check(longText.getRGB(159, 12) == Color.BLACK.getRGB(), "text escaped the button");
        }
        key.setMappedValue("SPACE");
        ProfileImportTest.check("␣".equals(ImageMap.bindingLabel(key)) && "␣".equals(CommandChip.forAction("p,k.57").text()),
                "space should display the open-box glyph");
        for (int i = 0; i < 3; i++) {
            key.setMappedValue("Switch to M" + (i + 1));
            String shortName = "M" + (i + 1);
            ProfileImportTest.check(shortName.equals(ImageMap.bindingLabel(key))
                    && shortName.equals(CommandChip.forAction("b," + i).text()), "layout label was not compact");
        }
        key.setMappedValue("Unassigned");
    }

    static void checkTextCarets() {
        var fields = java.util.List.of(new JTextField("Tab"), new JTextArea(), new JFormattedTextField());
        for (boolean dark : new boolean[]{true, false}) {
            UiTheme.apply(dark);
            for (var field : fields) {
                SwingUtilities.updateComponentTreeUI(field);
                ProfileImportTest.check(field.getCaretColor().equals(field.getForeground()),
                        field.getUIClassID() + " caret did not follow the text color on theme switch");
            }
            ProfileImportTest.check(new JTextField().getCaretColor().equals(fields.get(0).getCaretColor()),
                    "new text fields use a different caret color");
        }
    }

    static void checkCommandDrops(G13 gui) throws Exception {
        KeybindPanel panel = find(gui, KeybindPanel.class);
        ImageMap map = find(gui, ImageMap.class);
        map.setSize(720, 850);
        Key target = Key.getKeyFor(2);
        Rectangle bounds = target.getShape().getBounds();
        Point center = map.imagePointToComponent(bounds.getCenterX(), bounds.getCenterY());
        Properties before = Configs.loadBindings(0);
        JList<?> list = find(panel, JList.class);
        Properties command = (Properties) list.getSelectedValue();
        int move = java.awt.event.MouseEvent.MOUSE_DRAGGED;
        int release = java.awt.event.MouseEvent.MOUSE_RELEASED;
        dragCommand(list);
        moveCommand(list, map, center, move);
        ProfileImportTest.check(showsDropBadge(map, center) && before.equals(Configs.loadBindings(0)),
                "hover on a compatible button must show a plus and wait for release");
        moveCommand(list, map, new Point(0, 0), move);
        ProfileImportTest.check(!showsDropBadge(map, center), "plus remained visible over blank space");
        moveCommand(list, map, center, move);
        moveCommand(list, map, center, release);
        ProfileImportTest.check(!showsDropBadge(map, center) && map.selectedKey() == target
                && panel.assignedCommand() == command && command.getProperty("name").equals(target.getMappedValue()),
                "drop did not clear the badge and update the preview, selection and assigned command");
        before.setProperty("G2", before.getProperty("G0"));
        ProfileImportTest.check(before.equals(Configs.loadBindings(0)), "drop changed other keys or lost the command reference");
        // Change only the in-memory fixture. Reload below restores the saved definition.
        String action = command.getProperty("action");
        command.setProperty("action", "joystick");
        Rectangle direction = Key.getKeyFor(36).getShape().getBounds();
        Point stick = map.imagePointToComponent(direction.getCenterX(), direction.getCenterY());
        dragCommand(list);
        moveCommand(list, map, center, move);
        ProfileImportTest.check(!showsDropBadge(map, center), "regular key offered to accept a joystick command");
        moveCommand(list, map, stick, move);
        ProfileImportTest.check(showsDropBadge(map, stick), "joystick direction lacked the valid drop badge");
        moveCommand(list, map, center, release);
        command.setProperty("unsupported", "unsupported action");
        dragCommand(list);
        moveCommand(list, map, stick, move);
        moveCommand(list, map, stick, release);
        ProfileImportTest.check(!showsDropBadge(map, stick) && before.equals(Configs.loadBindings(0)),
                "incompatible or unsupported drag changed the layout");
        command.remove("unsupported");
        command.setProperty("action", action);
        dragCommand(list);
        panel.reloadCommands();
        moveCommand(list, map, stick, release);
        ProfileImportTest.check(before.equals(Configs.loadBindings(0)), "stale drag survived command reload");
    }

    static JButton removeAssignment(Container parent, String label) {
        for (Component child : parent.getComponents()) {
            if (child instanceof JButton b
                    && ("Remove " + label).equals(b.getAccessibleContext().getAccessibleName())) return b;
            if (child instanceof Container nested) {
                JButton found = removeAssignment(nested, label);
                if (found != null) return found;
            }
        }
        return null;
    }

    static void checkAssignedCommandType() {
        for (String[] example : new String[][]{
            {"p,k.273", "Mouse"}, {"p,k.164", "Special Key"}, {"p,k.194", "Special Key"},
            {"s", "Macro"}, {"b,2", "Switch layout"}, {"joystick", "Joystick"},
            {"", "Unsupported Windows command"}, {"p,k.17", "Keypress"}, {"c,29,17", "Keypress"}
        }) {
            Properties command = new Properties();
            command.setProperty("name", "Test binding");
            command.setProperty("action", example[0]);
            if (example[0].isEmpty()) command.setProperty("unsupported", "Imported action");
            if (example[0].equals("s")) {
                command.setProperty("sequence", "kd.272,ku.272");
                command.setProperty("repeatmode", "count");
                command.setProperty("repeatcount", "7");
            }
            for (boolean quick : new boolean[]{true, false}) {
                var view = CommandEditor.build(command, quick);
                if (quick) CommandEditor.beginQuickAssignment(view, () -> { throw new AssertionError("opening a command saved it"); });
                var type = combo(view.panel(), "Keypress");
                ProfileImportTest.check(example[1].equals(type.getSelectedItem()), "wrong editor for " + example[0]);
                ProfileImportTest.check(view.capture().isCapturing() == (quick && example[1].equals("Keypress")),
                        "unexpected key capture for " + example[0]);
                ProfileImportTest.check(view.macro().getParent().isVisible() == example[1].equals("Macro"),
                        "macro editor visibility disagrees with type");
                var saved = view.commit().get();
                for (String property : command.stringPropertyNames())
                    ProfileImportTest.check(command.getProperty(property).equals(saved.getProperty(property)),
                            "opening " + example[1] + " changed " + property);
            }
        }
    }

    static void checkQuickRemoval() {
        Properties command = new Properties();
        command.setProperty("id", "jump");
        command.setProperty("name", "Change layout");
        command.setProperty("action", "b,1");
        Properties[] banks = {new Properties(), new Properties(), new Properties(), new Properties()};
        banks[0].setProperty("G35", "q,jump");
        banks[3].setProperty("G0", "q,jump");
        var assignments = new CommandEditor.Assignments(banks, "jump");
        var view = CommandEditor.build(command, true, assignments);
        ProfileImportTest.check(removeAssignment(view.panel(), "M4 · G1") == null
                && assignments.removed.isEmpty(), "editor exposed the compatibility bank");
        CommandEditor.beginQuickAssignment(view, () -> { throw new AssertionError("removal auto-saved"); });
        removeAssignment(view.panel(), "M1 · Stick").doClick();
        ProfileImportTest.check(view.commit().get().getProperty("action").equals("b,1")
                && "q,jump".equals(banks[0].getProperty("G35")), "quick removal replaced an action before Save");
        banks[0].setProperty("G35", "q,other");
        assignments.removed.iterator().next().removeFrom(banks[0], "jump");
        ProfileImportTest.check("q,other".equals(banks[0].getProperty("G35")), "removal erased a newer assignment");
    }

    static void checkCommandAssociationEditing() throws Exception {
        Properties[] saved = {Configs.loadBindings(0), Configs.loadBindings(1), Configs.loadBindings(2)};
        Properties[] layouts = { (Properties) saved[0].clone(), (Properties) saved[1].clone(), (Properties) saved[2].clone() };
        try {
            Properties bank = layouts[2]; bank.remove("G0"); bank.remove("G1");
            KeybindPanel panel = new KeybindPanel(); panel.setBindings(2, layouts);
            int count = CommandStore.load(Configs.getConfigDir()).size();
            panel.commandEditor = (original, assignments) -> null;
            panel.editKeyCommand(Key.getKeyFor(0));
            ProfileImportTest.check(!bank.containsKey("G0") && CommandStore.load(Configs.getConfigDir()).size() == count,
                    "cancelling a new command changed assignments or catalog");
            panel.commandEditor = (original, assignments) -> {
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
            panel.commandEditor = (original, assignments) -> {
                ProfileImportTest.check(reference.equals("q," + original.getProperty("id")), "opened the wrong command");
                Properties edited = new Properties(); edited.putAll(original); edited.setProperty("name", "Renamed preview command"); return edited;
            };
            panel.editKeyCommand(Key.getKeyFor(0));
            ProfileImportTest.check(reference.equals(Configs.loadBindings(2).getProperty("G0")), "editing changed command identity");
            // The same physical key in a different layout is a distinct assignment.
            layouts[0].setProperty("G0", reference);
            layouts[1].setProperty("G21", reference);
            Configs.saveBindings(0, layouts[0]);
            Configs.saveBindings(1, layouts[1]);
            panel.commandEditor = (original, assignments) -> {
                var view = CommandEditor.build(original, false, assignments);
                ProfileImportTest.check(removeAssignment(view.panel(), "M1 · G1") != null
                        && removeAssignment(view.panel(), "M2 · G22") != null
                        && removeAssignment(view.panel(), "M3 · G1") != null
                        && removeAssignment(view.panel(), "M3 · G2") != null
                        && removeAssignment(view.panel(), "M1 · G2") == null,
                        "editor did not list this command's button assignments by layout and physical key");
                removeAssignment(view.panel(), "M1 · G1").doClick();
                ProfileImportTest.check(removeAssignment(view.panel(), "M1 · G1") == null,
                        "removed assignment remained visible");
                return null;
            };
            panel.editKeyCommand(Key.getKeyFor(0));
            ProfileImportTest.check(reference.equals(layouts[0].getProperty("G0"))
                    && reference.equals(Configs.loadBindings(0).getProperty("G0")), "Cancel removed a binding");
            panel.commandEditor = (original, assignments) -> {
                var view = CommandEditor.build(original, true, assignments);
                removeAssignment(view.panel(), "M1 · G1").doClick();
                removeAssignment(view.panel(), "M2 · G22").doClick();
                return view.commit().get();
            };
            panel.editKeyCommand(Key.getKeyFor(0));
            ProfileImportTest.check(!layouts[0].containsKey("G0") && !layouts[1].containsKey("G21")
                    && !Configs.loadBindings(0).containsKey("G0") && !Configs.loadBindings(1).containsKey("G21")
                    && reference.equals(bank.getProperty("G0")) && reference.equals(bank.getProperty("G1")),
                    "saving removals lost another assignment or left a stale layout");
            menuItem(panel.associationMenu(panel.assignedCommand()), "Remove command association").doClick();
            Properties result = Configs.loadBindings(2);
            ProfileImportTest.check(!result.containsKey("G0") && reference.equals(result.getProperty("G1")),
                    "removing one association changed another button");
            ProfileImportTest.check(CommandStore.load(Configs.getConfigDir()).stream().anyMatch(c ->
                    reference.equals("q," + c.getProperty("id")) && "Renamed preview command".equals(c.getProperty("name"))),
                    "removing association deleted the command");
            panel.commandEditor = (original, assignments) -> {
                var view = CommandEditor.build(original, false, assignments);
                removeAssignment(view.panel(), "M3 · G2").doClick();
                ProfileImportTest.check(hasLabel(assignments, "No buttons assigned"), "last removal lacked empty state");
                return view.commit().get();
            };
            panel.editKeyCommand(Key.getKeyFor(1));
            ProfileImportTest.check(panel.assignedCommand() == null && !Configs.loadBindings(2).containsKey("G1")
                    && CommandStore.load(Configs.getConfigDir()).size() == count + 1, "last removal deleted the reusable command");
        } finally {
            for (int bank = 0; bank < 3; bank++) Configs.saveBindings(bank, saved[bank]);
        }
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
        bindings.commandEditor = (command, assignments) -> { opened[0] = command; return null; };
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
                checkCommandChips();
                checkKeypadChips();
                checkTextCarets();
                checkWindowRestore();
                checkStepReordering();
                checkInlineDelay();
                checkColorPicker();
                checkMacroLayout();
                checkMacroRecording();
                checkMacroEvents();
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
                ProfileImportTest.check(button(sidebar, "Profile details…") != null
                        && button(sidebar, "Choose running application…") == null
                        && menuItem(sidebar.profileMenu(saved), "Profile details…") != null,
                        "details must open separately from the profile list");
                ProfileDetails details = sidebar.details(saved);
                ProfileImportTest.check(button(details, "Choose running application…") != null,
                        "running application picker is missing");
                JTextField profileName = textField(details, "Example game");
                profileName.setText("Renamed example");
                button(details, "Save details").doClick();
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
                find(dialog.panel(), CommandEditor.MacroColor.class).select(new Color(250, 40, 0));
                Properties staged = dialog.commit().get();
                CommandStore.save(Configs.getConfigDir(), staged);
                Properties stored = CommandStore.load(Configs.getConfigDir()).stream()
                        .filter(c -> c.getProperty("id").equals(command.getProperty("id"))).findFirst().orElseThrow();
                ProfileImportTest.check("250,40,0".equals(stored.getProperty("color")) && !command.containsKey("color"),
                        "text macro color did not round-trip through command storage");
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
                checkAssignedCommandType();
                checkQuickRemoval();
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
                ProfileImportTest.check(CommandChip.forCommand((Properties) commandList.getSelectedValue()).equals(Key.getKeyFor(0).chip()),
                        "keypad chip did not follow the assigned command");
                checkCommandDrops(gui);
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
                ProfileDetails rules = sidebar.details(saved);
                JCheckBox persistentDetails = checkbox(rules, "Persistent profile");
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
                button(rules, "Save details").doClick();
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
                rules = sidebar.details(saved);
                checkbox(rules, "Persistent profile").doClick();
                button(rules, "Save details").doClick();
                ProfileImportTest.check(store.persistentProfile().isEmpty(),
                        "persistent profile details control failed to disable persistence");
                JCheckBoxMenuItem persistence = (JCheckBoxMenuItem) menuItem(sidebar.profileMenu(saved), "Set Persistent");
                persistence.doClick();
                ProfileImportTest.check(store.persistentProfile().orElseThrow().id().equals(saved.id()), "persistent toggle failed");
                ProfileImportTest.check(checkbox(sidebar.details(saved), "Persistent profile").isSelected(),
                        "profile details did not reflect the persistent menu");
                persistence.doClick();
                ProfileImportTest.check(store.persistentProfile().isEmpty() && !checkbox(sidebar.details(saved), "Persistent profile").isSelected(),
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
                Font original = mg.getFont();
                ProfileImportTest.check(ImageMap.fitFont(mg, original, "W", 40, 8) == original,
                        "short binding shrank unnecessarily");
                Font fitted = ImageMap.fitFont(mg, original, "Space", 38, 8);
                ProfileImportTest.check(fitted.getSize2D() < 14 && fitted.getSize2D() > 8
                        && mg.getFontMetrics(fitted).stringWidth("Space") <= 38, "binding did not scale to fit");
                ProfileImportTest.check(ImageMap.fitFont(mg, original, "Long text ".repeat(200), 40, 8).getSize2D() == 8,
                        "long binding shrank below the minimum");
                Key thumb = Key.getKeyFor(33);
                Shape vertical = ImageMap.labelShape(thumb);
                ProfileImportTest.check(ImageMap.labelBounds(vertical, 10).width
                        > ImageMap.labelBounds(thumb.getShape(), 10).width * 2, "Thumb 1 label should use its long axis");
                ProfileImportTest.check(ImageMap.labelShape(Key.getKeyFor(34)).getBounds().equals(Key.getKeyFor(34).getShape().getBounds()),
                        "Thumb 2 label rotated");
                mg.dispose();
                ProfileImportTest.check("G1".equals(ImageMap.keyName(Key.getKeyFor(0))), "physical label is off by one");
                ProfileImportTest.check("M1".equals(ImageMap.keyName(Key.getKeyFor(29))), "layout key label is incorrect");
                for (Key key : Key.getAllMasks()) {
                    Rectangle area = ImageMap.labelBounds(key.getShape(), 12);
                    ProfileImportTest.check(area.isEmpty() || key.getShape().contains(area), "label escapes a slanted key");
                }
                Key.getKeyFor(0).setMappedValue("Macro: A very long macro name with a text block\nsecond line", CommandChip.forAction("s"));
                ProfileImportTest.check(!ImageMap.bindingLabel(Key.getKeyFor(0)).contains("\n"), "multiline label was not normalized");
                Key.getKeyFor(1).setMappedValue("W");
                Key.getKeyFor(2).setMappedValue("Chord: Shift + W");
                Key.getKeyFor(3).setMappedValue("Macro: /dancenord", CommandChip.forAction("s"));
                Key.getKeyFor(4).setMappedValue("Space");
                Key.getKeyFor(5).setMappedValue("Macro: Heal", CommandChip.forAction("s"));
                Key.getKeyFor(6).setMappedValue("Macro: Inventory", CommandChip.forAction("s"));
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
