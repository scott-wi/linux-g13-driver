package com.booker.g13;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.event.HierarchyEvent;
import java.io.IOException;
import java.util.Properties;

import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.JFrame;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

/**
 * The main class for the G13 Configuration application.
 * It builds the main UI, orchestrates the different panels, and handles loading
 * and mapping of key bindings.
 */
public class G13 extends JPanel {

	private static final long serialVersionUID = 1L;

	/**
	 * The application version, retrieved from the JAR's manifest file. Defaults to "Development".
	 */
	public static final String VERSION = G13.class.getPackage().getImplementationVersion() != null
			? G13.class.getPackage().getImplementationVersion()
			: "Development";

	// UI Components
	private final ImageMap g13Label = new ImageMap(); // The interactive G13 keypad image.
	private final KeybindPanel keybindPanel = new KeybindPanel(); // Panel for editing key bindings.
	private final JComboBox<String> layoutSelector = new JComboBox<>(new String[]{"M1", "M2", "M3"});
	private final JLabel activeLayout = new JLabel("Device: checking…");
	private final Timer stateTimer = new Timer(50, event -> refreshDriverState());
	private boolean changingLayout;
    private DriverState.Snapshot lastDriverState;
    private final JPanel editorSidebar = new JPanel(new BorderLayout(0, 12));
    private final JToggleButton profilesVisible = new JToggleButton("Profiles", true);
    private final JToggleButton editorVisible = new JToggleButton("Editor", true);
    private final JToggleButton theatre = new JToggleButton("Theatre");
    private static final int DIVIDER_SIZE = 8;
    private JSplitPane profilesSplit;
    private JSplitPane editorSplit;



	private final ProfileStore profileStore = new ProfileStore(Configs.getRootDir());
    private ProfileSidebar profileSidebar;
    private ProfileStore.Profile editingProfile = ProfileStore.DEFAULT;

    // Data storage
	private final Properties[] keyBindings = new Properties[4]; // Holds the 4 binding profiles (M1, M2, M3, MR).

	/**
	 * Constructor for the main G13 panel.
	 * Initializes layout, loads configuration, and sets up UI components and listeners.
	 */
	public G13() {
		setLayout(new BorderLayout(12, 12));
		setBorder(BorderFactory.createEmptyBorder(0, 6, 12, 12));

		try {
            for (var profile : profileStore.list()) CommandStore.migrate(profileStore.directory(profile));
            editingProfile = profileStore.persistentProfile().orElse(profileStore.defaultProfile());
            Configs.selectProfile(profileStore.directory(editingProfile));
        } catch (IOException | IllegalArgumentException e) { showProfileError(e); }
        // Load all configurations and initialize the UI.
		if (!loadConfiguration()) throw new IllegalStateException("Cannot load G13 configuration");

		// Set the initial bindings to the first profile (M1).
		keybindPanel.setBindings(0, keyBindings);

		g13Label.addListener(new ImageMapListener() {
			@Override
			public void selected(Key key) {
				if (key == null) {
					keybindPanel.setSelectedKey(null);
					return;
				}

				keybindPanel.setSelectedKey(key);
			}

			@Override
			public void mouseover(Key key) {
				// Currently unused, but preserved for future functionality.
			}
		});

        keybindPanel.enableCommandDrag(g13Label);
        keybindPanel.addPropertyChangeListener("bindingsSaved", event -> refreshBindingLabels());
        profileSidebar = new ProfileSidebar(profileStore, new ProfileSidebar.Listener() {
            @Override public void selected(ProfileStore.Profile profile) {
                if (!profileChangeAllowed()) profileSidebar.refresh(editingProfile);
                else selectProfile(profile);
            }
            @Override public boolean profileChangeAllowed() {
                return true; // Command editing is modal and owns an isolated draft.
            }
            @Override public void importRequested() { importProfile(); }
            @Override public void themeChanged(boolean dark) {
                UiTheme.setDark(dark, SwingUtilities.getWindowAncestor(G13.this));
                repaint();
            }
            @Override public void error(Exception error) { showProfileError(error); }
        });
        setUsableSidebarSize(profileSidebar);
        // --- UI Assembly ---
		final JPanel p = new JPanel(new BorderLayout());
		p.setBorder(UiTheme.sectionBorder("G13 Keypad"));
        JPanel layoutBar = new JPanel(new BorderLayout(8, 0));
        JPanel layoutControls = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        layoutControls.add(new JLabel("Editing layout"));
        layoutControls.add(layoutSelector);
        layoutBar.add(layoutControls, BorderLayout.WEST);
        activeLayout.setMinimumSize(new Dimension(0, activeLayout.getPreferredSize().height));
        activeLayout.setToolTipText("The profile and M layout reported by the physical G13");
        layoutBar.add(activeLayout, BorderLayout.CENTER);
		layoutSelector.addActionListener(event -> {
			if (!changingLayout) mapBindings(layoutSelector.getSelectedIndex());
		});
        JPanel viewBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        configureSidebarButton(profilesVisible, "Profiles");
        configureSidebarButton(editorVisible, "Editor");
        updateSidebarButtons(true, true);
        p.add(sidebarHandle(profilesVisible), BorderLayout.WEST);
        p.add(sidebarHandle(editorVisible), BorderLayout.EAST);
        theatre.setName("Theatre");
        theatre.setText(null);
        theatre.setIcon(new TheatreIcon());
        theatre.setMargin(new java.awt.Insets(7, 8, 7, 8));
        theatre.getAccessibleContext().setAccessibleName("Theatre mode");
        theatre.setToolTipText("Theatre mode — hide both sidebars and focus the keypad");
        viewBar.add(theatre);
        profilesVisible.addActionListener(event -> setSidebarVisibility(profilesVisible.isSelected(), editorVisible.isSelected()));
        editorVisible.addActionListener(event -> setSidebarVisibility(profilesVisible.isSelected(), editorVisible.isSelected()));
        theatre.addActionListener(event -> setSidebarVisibility(false, false));
        JPanel toolbar = new JPanel(new BorderLayout(0, 4));
        toolbar.add(layoutBar, BorderLayout.NORTH);
        toolbar.add(viewBar, BorderLayout.SOUTH);
        p.add(toolbar, BorderLayout.NORTH);
		p.add(g13Label, BorderLayout.CENTER);
        p.setMinimumSize(new Dimension(Math.max(330, p.getLayout().minimumLayoutSize(p).width), 300));
        installPreviewDoubleClick(p, new java.awt.event.MouseAdapter() {
            @Override public void mouseClicked(java.awt.event.MouseEvent event) {
                if (SwingUtilities.isLeftMouseButton(event) && event.getClickCount() == 2) {
                    Key key = event.getComponent() == g13Label ? g13Label.keyAtComponent(event.getPoint()) : null;
                    setSidebarVisibility(profileSidebar.isVisible(), true);
                    if (key != null) keybindPanel.editKeyCommand(key);
                }
            }
            private void popup(java.awt.event.MouseEvent event) {
                if (!event.isPopupTrigger() || event.getComponent() != g13Label) return;
                Key key = g13Label.keyAtComponent(event.getPoint());
                if (key == null) return;
                keybindPanel.setSelectedKey(key);
                keybindPanel.associationMenu(keybindPanel.assignedCommand()).show(g13Label, event.getX(), event.getY());
            }
            @Override public void mousePressed(java.awt.event.MouseEvent event) { popup(event); }
            @Override public void mouseReleased(java.awt.event.MouseEvent event) { popup(event); }
        });

		editorSidebar.setPreferredSize(new Dimension(390, 720));
		editorSidebar.add(keybindPanel, BorderLayout.CENTER);

        setUsableSidebarSize(editorSidebar);
        editorSplit = sidebarSplit(p, editorSidebar, 1.0);
        editorSplit.setName("Editor divider");
        profilesSplit = sidebarSplit(profileSidebar, editorSplit, 0.0);
        profilesSplit.setName("Profiles divider");
        add(profilesSplit, BorderLayout.CENTER);

        addHierarchyListener(event -> {
            if ((event.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) == 0) return;
            if (isShowing()) {
                refreshDriverState();
                stateTimer.start();
            } else {
                stateTimer.stop();
            }
        });
		profileSidebar.refresh(editingProfile);
	}

    private static void installPreviewDoubleClick(java.awt.Component surface, java.awt.event.MouseAdapter listener) {
        // Include blank preview/toolbar space and labels; leave actual controls to their own actions.
        if (!(surface instanceof JPanel || surface instanceof JLabel || surface instanceof ImageMap)) return;
        surface.addMouseListener(listener);
        if (surface instanceof JPanel panel)
            for (java.awt.Component child : panel.getComponents()) installPreviewDoubleClick(child, listener);
    }

    private static void setUsableSidebarSize(JPanel sidebar) {
        int width = Math.max(sidebar.getPreferredSize().width,
                sidebar.getLayout().minimumLayoutSize(sidebar).width + 12);
        sidebar.setMinimumSize(new Dimension(width, 300));
        sidebar.setPreferredSize(new Dimension(width, 720));
    }

    private static JSplitPane sidebarSplit(java.awt.Component left, java.awt.Component right, double resizeWeight) {
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, true, left, right);
        split.setResizeWeight(resizeWeight);
        split.setDividerSize(DIVIDER_SIZE);
        split.setBorder(BorderFactory.createEmptyBorder());
        return split;
    }

    private static void configureSidebarButton(JToggleButton button, String name) {
        button.setName(name);
        button.setText(null);
        button.getAccessibleContext().setAccessibleName(name + " sidebar");
        button.setMargin(new java.awt.Insets(10, 5, 10, 5));
    }

    private static JPanel sidebarHandle(JToggleButton button) {
        JPanel rail = new JPanel(new java.awt.GridBagLayout());
        rail.setOpaque(false);
        rail.add(button);
        return rail;
    }

    private void updateSidebarButtons(boolean showProfiles, boolean showEditor) {
        profilesVisible.setIcon(chevron(!showProfiles));
        editorVisible.setIcon(chevron(showEditor));
        profilesVisible.setToolTipText((showProfiles ? "Hide" : "Show") + " profiles sidebar");
        editorVisible.setToolTipText((showEditor ? "Hide" : "Show") + " editor sidebar");
    }

    private static Icon chevron(boolean right) {
        return new Icon() {
            public int getIconWidth() { return 12; }
            public int getIconHeight() { return 18; }
            public void paintIcon(java.awt.Component component, java.awt.Graphics graphics, int x, int y) {
                java.awt.Graphics2D g = (java.awt.Graphics2D) graphics.create();
                try {
                    g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,
                            java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
                    g.setColor(component.getForeground());
                    g.setStroke(new java.awt.BasicStroke(2f, java.awt.BasicStroke.CAP_ROUND,
                            java.awt.BasicStroke.JOIN_ROUND));
                    int tip = right ? 9 : 3, tail = right ? 3 : 9;
                    g.drawPolyline(new int[] {x + tail, x + tip, x + tail},
                            new int[] {y + 3, y + 9, y + 15}, 3);
                } finally { g.dispose(); }
            }
        };
    }

    private void setSidebarVisibility(boolean showProfiles, boolean showEditor) {
        boolean focusKeys = !showProfiles && !showEditor;
        boolean profilesChanged = showProfiles != profileSidebar.isVisible();
        boolean editorChanged = showEditor != editorSidebar.isVisible();
        profileSidebar.setVisible(showProfiles);
        editorSidebar.setVisible(showEditor);
        profilesSplit.setDividerSize(showProfiles ? DIVIDER_SIZE : 0);
        editorSplit.setDividerSize(showEditor ? DIVIDER_SIZE : 0);
        if (profilesChanged) profilesSplit.setDividerLocation(showProfiles ? profileSidebar.getMinimumSize().width : 0);
        if (editorChanged) editorSplit.setDividerLocation(showEditor
                ? Math.max(0, editorSplit.getWidth() - editorSidebar.getMinimumSize().width - DIVIDER_SIZE) : editorSplit.getWidth());
        profilesVisible.setSelected(showProfiles);
        editorVisible.setSelected(showEditor);
        theatre.setSelected(focusKeys);
        theatre.setVisible(!focusKeys);
        theatre.getParent().setVisible(!focusKeys);
        updateSidebarButtons(showProfiles, showEditor);
        g13Label.setFocusKeys(focusKeys);
        revalidate();
        repaint();
    }

	private void refreshDriverState() {
		var state = DriverState.read();
		if (state.isEmpty()) {
            clearDriverState();
			return;
		}
        applyDriverState(state.get());
    }

    void clearDriverState() {
        activeLayout.setText("Device: unavailable or stale");
        activeLayout.setToolTipText("No fresh device heartbeat. Run the matching driver version to confirm activation.");
        lastDriverState = null;
        updateScreen();
        g13Label.clearHardwareState();
        profileSidebar.setActiveProfile(null);
    }

    // Driven by the background timer, independent of window or keyboard focus.
    void applyDriverState(DriverState.Snapshot snapshot) {
        profileSidebar.setActiveProfile(snapshot.bindingsLoaded() ? snapshot.profileId() : null);
        g13Label.setHardwareState(snapshot.pressedKeys(), snapshot.pressEvents(), System.nanoTime());
        boolean layoutChanged = lastDriverState == null || snapshot.layout() != lastDriverState.layout()
                || !snapshot.layoutEvent().equals(lastDriverState.layoutEvent());
        boolean statusChanged = layoutChanged || snapshot.updatedAt() != lastDriverState.updatedAt()
                || !snapshot.profileId().equals(lastDriverState.profileId())
                || snapshot.bindingsLoaded() != lastDriverState.bindingsLoaded();
        lastDriverState = snapshot;
        updateScreen();
        if (layoutChanged && layoutSelector.getSelectedIndex() != snapshot.layout()) {
            Key selected = g13Label.selectedKey();
            mapBindings(snapshot.layout());
            keybindPanel.setSelectedKey(selected);
        }
        // Profile metadata is unchanged between identical 50 ms input polls.
        // Re-read it on a new device heartbeat so selection requests are reflected too.
        if (!statusChanged) return;
        try {
            var active = profileStore.find(snapshot.profileId());
            String name = active.id().equals(snapshot.profileId()) ? active.name() : snapshot.profileId();
            String status = snapshot.bindingsLoaded() ? "Active: " + name : "Profile load failed: " + name;
            var requested = profileStore.persistentProfile();
            if (requested.isPresent() && (!snapshot.bindingsLoaded()
                    || !requested.get().id().equals(snapshot.profileId())))
                status += " · Pending: " + requested.get().name();
            activeLayout.setText("Device: M" + (snapshot.layout() + 1) + " · " + status);
            activeLayout.setToolTipText(activeLayout.getText() + ". Selecting a profile in the list only edits it.");
        } catch (IOException error) {
            activeLayout.setText("Device: profile status unavailable");
        }
	}

    private void selectProfile(ProfileStore.Profile profile) {
        var previous = editingProfile;
        int selectedLayout = layoutSelector.getSelectedIndex();
        Configs.selectProfile(profileStore.directory(profile));
        if (!loadConfiguration()) {
            Configs.selectProfile(profileStore.directory(previous));
            if (profileSidebar != null) profileSidebar.refresh(previous);
            return;
        }
        editingProfile = profile;
        mapBindings(selectedLayout < 0 ? 0 : selectedLayout);
        repaint();
    }

    private void importProfile() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Import a Logitech Gaming Software profile");
        chooser.setFileFilter(new FileNameExtensionFilter("Logitech XML profiles", "xml"));
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        try {
            var result = LogitechProfileImporter.read(chooser.getSelectedFile().toPath());
            String summary = result.name() + "\n" + result.importedAssignments()
                    + " assignments across M1–M3; " + result.commands().size() + " commands.\n\n"
                    + String.join("\n", result.warnings())
                    + "\n\nImport as a separate profile? Choose a running Linux or Wine/Proton application afterward for automatic selection.";
            JTextArea preview = new JTextArea(summary, 18, 65);
            preview.setEditable(false);
            preview.setLineWrap(true);
            preview.setWrapStyleWord(true);
            preview.setCaretPosition(0);
            if (JOptionPane.showConfirmDialog(this, new JScrollPane(preview), "Review import",
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) return;
            ProfileStore.Profile imported = profileStore.save(result);
            selectProfile(imported);
            profileSidebar.refresh(imported);
        } catch (IOException | IllegalArgumentException e) { showProfileError(e); }
    }

    private void showProfileError(Exception e) {
        JOptionPane.showMessageDialog(this, e.getMessage(), "Profile error", JOptionPane.ERROR_MESSAGE);
    }

	/**
	 * Loads and migrates the editing profile and its command references.
	 * In case of an error, it displays a dialog to the user.
	 */
	private boolean loadConfiguration() {
		try {
            Properties[] loadedBanks = new Properties[4];
			// Load the 4 binding profiles.
			for (int i = 0; i < keyBindings.length; i++) {
				loadedBanks[i] = Configs.loadBindings(i);
			}

            CommandStore.migrate(Configs.getConfigDir());
            for (int i = 0; i < loadedBanks.length; i++) loadedBanks[i] = Configs.loadBindings(i);
			System.arraycopy(loadedBanks, 0, keyBindings, 0, keyBindings.length);
            // Apply the first binding profile (M1) by default.
			mapBindings(0);
            return true;
		}
		catch (IOException e) {
			e.printStackTrace();
			JOptionPane.showMessageDialog(this, "Failed to load configuration:\n" + e.getMessage(), "Configuration Error", JOptionPane.ERROR_MESSAGE);
            return false;
		}
	}

	/**
	 * Applies a specific binding profile to the keypad UI.
	 * This method updates the visual representation of each key on the ImageMap
	 * to show what it is currently mapped to.
	 * @param bindingNum The index of the editable button layout to apply (0-2).
	 */
	private void mapBindings(int bindingNum) {
		if (bindingNum < 0 || bindingNum > 2) return;
		changingLayout = true;
		layoutSelector.setSelectedIndex(bindingNum);
		changingLayout = false;
		keybindPanel.setSelectedKey(null); // Deselect any key.
		keybindPanel.setBindings(bindingNum, keyBindings);

        refreshBindingLabels();
    }

    private void updateScreen() {
        Color live = lastDriverState == null ? null : lastDriverState.screenColor();
        g13Label.setScreen(live == null ? keybindPanel.layoutColor() : live,
                lastDriverState == null ? "" : lastDriverState.lcdFrame());
    }

    private void refreshBindingLabels() {
        int bindingNum = layoutSelector.getSelectedIndex();
        if (bindingNum < 0 || bindingNum > 2) return;
        updateScreen();
		// Iterate through all possible G-keys to update their display text.
		for (int i = 0; i < 40; i++) {
			final Key k = Key.getKeyFor(i);
			if (k == null) continue;

			String property = "G" + i;
			String val = keyBindings[bindingNum].getProperty(property);

			// Set default display values.
			k.setMappedValue("Unassigned");
			k.setRepeats("N/A");
			if (i >= 36 && i <= 39 && "absolute".equals(keyBindings[bindingNum].getProperty("stick"))) {
				k.setMappedValue("Analog joystick", CommandChip.forAction("joystick"));
				continue;
			}

			if (val != null && !val.isBlank()) {
				// The value string is parsed to determine the binding type and value.
				// Modern assignments are "q,command-ID"; inline forms remain readable during migration.
				String[] parts = val.split("[,.]");
				if (parts.length < 2) continue; // Ignore invalid format.

				final String type = parts[0];

				try {
					if ("q".equals(type)) {
                        Properties command = keybindPanel.commandById(parts[1]);
                        String name = command == null ? "Missing command" : command.getProperty("name", "Unnamed command");
                        k.setMappedValue(name, CommandChip.forCommand(command));
                    } else if ("p".equals(type)) { // Passthrough key
						if (parts.length >= 3) {
							int keycode = Integer.parseInt(parts[2]);
							k.setMappedValue(JavaToLinuxKeymapping.cKeyCodeToString(keycode), CommandChip.forAction(val));
						}
					} else if ("c".equals(type)) {
                        k.setMappedValue("Chord: " + java.util.Arrays.stream(parts).skip(1)
                            .map(Integer::parseInt).map(JavaToLinuxKeymapping::cKeyCodeToString)
                            .collect(java.util.stream.Collectors.joining(" + ")), CommandChip.forAction(val));
					} else if ("b".equals(type)) {
						int bank = Integer.parseInt(parts[1]);
						if (bank >= 0 && bank < 3) k.setMappedValue("M" + (bank + 1), CommandChip.forAction(val));
					}
				} catch (NumberFormatException e) {
					// Handle cases where the number in the property is malformed.
					System.err.println("Could not parse binding: " + val);
					k.setMappedValue("Parse Error");
				}
			}
		}
        g13Label.repaint();
	}

	/**
	 * The main entry point for the application.
	 * @param args The desktop menu passes --desktop. The driver passes --restore or --standby on startup.
	 */
	public static void main(String[] args) throws InterruptedException, java.lang.reflect.InvocationTargetException {
        WindowState window = new WindowState(Configs.getRootDir().resolve("window.properties"));
        boolean restore = args.length == 1 && "--restore".equals(args[0]);
        boolean standby = args.length == 1 && "--standby".equals(args[0]);
        boolean tray = restore || standby || (args.length == 1 && "--show".equals(args[0]));
        boolean visible = !standby && (!restore || window.shouldRestore());
        boolean desktop = args.length == 1 && "--desktop".equals(args[0]);
        // Show the editor before starting the driver so its startup restore sees the open window.
        new EditorInstance().run(restore || standby, () -> openEditor(window, tray, visible), () -> {
            if (desktop) startDriver();
        });
    }

    private static JFrame openEditor(WindowState window, boolean tray, boolean visible) {
        UiTheme.initialize();
        JFrame frame = new JFrame("G13 Configuration Tool, Version " + VERSION);
        frame.setIconImage(ImageMap.G13_KEYPAD.getImage());
        frame.setDefaultCloseOperation(tray ? JFrame.HIDE_ON_CLOSE : JFrame.EXIT_ON_CLOSE);
        final G13 g13 = new G13();
        frame.getContentPane().add(g13, BorderLayout.CENTER);
        frame.pack(); // Size the frame to fit its contents.
        frame.setMinimumSize(new Dimension(Math.max(1100, g13.getMinimumSize().width
                + frame.getInsets().left + frame.getInsets().right), 720));
        window.prepare(frame, visible);
        return frame;
    }

    private static void startDriver() {
        try {
            // Starting an already active systemd unit is a no-op.
            new ProcessBuilder("systemctl", "--user", "start", "g13.service").inheritIO().start()
                    .onExit().thenAccept(process -> {
                        if (process.exitValue() != 0) System.err.println("Could not start the G13 user service.");
                    });
        } catch (IOException error) {
            System.err.println("Cannot start the G13 user service: " + error.getMessage());
        }
    }
}
