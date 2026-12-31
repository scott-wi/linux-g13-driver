package com.booker.g13;

import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;

/** Vertical profile browser and editor for icon, application, and selection rules. */
public final class ProfileSidebar extends JPanel {
    public interface Listener {
        void selected(ProfileStore.Profile profile);
        boolean profileChangeAllowed();
        void importRequested();
        void themeChanged(boolean dark);
        void error(Exception error);
    }

    private final ProfileStore store;
    private final Listener listener;
    private final DefaultListModel<ProfileStore.Profile> model = new DefaultListModel<>();
    private final JList<ProfileStore.Profile> list = new JList<>(model) {
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
    };
    private final JTextField profileName = new JTextField();
    private final JTextField application = new JTextField();
    private final JCheckBox automatic = new JCheckBox("Automatic profile selection");
    final JComboBox<String> selectionMode = new JComboBox<>(new String[]{"Running applications", "Foreground — KDE Plasma 6"});
    private final JButton foregroundSetup = new JButton("KDE foreground setup…");
    private final JLabel foregroundStatus = new JLabel("Foreground reporter: unavailable");
    private final JCheckBox persistent = new JCheckBox("Persistent profile");
    private final JCheckBox darkMode = new JCheckBox("Dark mode", UiTheme.isDark());
    private final Map<Path, ImageIcon> icons = new HashMap<>();
    private boolean refreshing;
    private String pressedMenuProfile;
    private String activeProfileId;
    private boolean savedForegroundMode;

    public ProfileSidebar(ProfileStore store, Listener listener) {
        this.store = store;
        this.listener = listener;
        setLayout(new BorderLayout(10, 10));
        setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 6));
        setPreferredSize(new Dimension(350, 720));

        JLabel title = new JLabel("Profiles");
        title.setFont(title.getFont().deriveFont(Font.BOLD, 20f));
        JPanel heading = new JPanel(new BorderLayout(8, 0));
        heading.add(title, BorderLayout.WEST);
        heading.add(darkMode, BorderLayout.EAST);
        JPanel header = new JPanel(new BorderLayout(0, 8));
        header.add(heading, BorderLayout.NORTH);
        automatic.setToolTipText("Use the selected matching mode; when disabled, use Default. Persistent overrides either mode.");
        JPanel selection = new JPanel(new GridLayout(0, 1, 0, 4));
        selection.add(automatic); selection.add(selectionMode); selection.add(foregroundSetup); selection.add(foregroundStatus);
        header.add(selection, BorderLayout.CENTER);
        selectionMode.setToolTipText("Foreground mode matches only the active application's process. Missing detection uses Default.");
        foregroundSetup.addActionListener(event -> ForegroundSetup.show(this));
        selectionMode.addActionListener(event -> {
            if (refreshing) return;
            try {
                store.setForegroundSelection(selectionMode.getSelectedIndex() == 1);
                savedForegroundMode = selectionMode.getSelectedIndex() == 1; updateForegroundControls();
            } catch (IOException error) {
                refreshing = true;
                try { selectionMode.setSelectedIndex(savedForegroundMode ? 1 : 0); updateForegroundControls(); }
                finally { refreshing = false; }
                listener.error(error);
            }
        });
        updateForegroundControls();
        add(header, BorderLayout.NORTH);
        automatic.addActionListener(event -> {
            try { store.setAutomaticSelectionEnabled(automatic.isSelected()); updateForegroundControls(); }
            catch (IOException error) {
                automatic.setSelected(!automatic.isSelected());
                listener.error(error);
            }
        });

        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setFixedCellHeight(72);
        list.setToolTipText("");
        list.setCellRenderer(new ProfileRenderer());
        list.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting() && !refreshing && list.getSelectedValue() != null) {
                showDetails(list.getSelectedValue());
                listener.selected(list.getSelectedValue());
            }
        });
        list.addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent event) { maybeShowProfileMenu(event); }
            @Override public void mouseReleased(MouseEvent event) { maybeShowProfileMenu(event); }
            @Override public void mouseClicked(MouseEvent event) { maybeShowProfileMenu(event); }
        });
        JPanel browser = new JPanel(new BorderLayout(0, 8));
        JScrollPane profileScroll = new JScrollPane(list);
        profileScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        browser.add(profileScroll, BorderLayout.CENTER);
        JPanel profileButtons = new JPanel(new GridLayout(1, 2, 8, 0));
        JButton newButton = new JButton("New…");
        JButton importButton = new JButton("Import…");
        profileButtons.add(newButton);
        profileButtons.add(importButton);
        browser.add(profileButtons, BorderLayout.SOUTH);
        add(browser, BorderLayout.CENTER);

        JPanel details = new JPanel(new GridBagLayout());
        details.setBorder(UiTheme.sectionBorder("Profile details"));
        GridBagConstraints row = new GridBagConstraints();
        row.gridx = 0;
        row.gridy = 0;
        row.weightx = 1;
        row.fill = GridBagConstraints.HORIZONTAL;
        row.anchor = GridBagConstraints.WEST;
        row.insets = new Insets(0, 0, 5, 0);
        details.add(new JLabel("Profile name"), row);
        row.gridy++;
        row.insets = new Insets(0, 0, 10, 0);
        details.add(profileName, row);
        row.gridy++;
        row.insets = new Insets(0, 0, 5, 0);
        details.add(new JLabel("Application executable"), row);
        application.setToolTipText("Linux name or Windows .exe/path (Wine/Proton); Windows names ignore letter case");
        row.gridy++;
        row.insets = new Insets(0, 0, 10, 0);
        details.add(application, row);

        JButton running = new JButton("Choose running application…");
        running.addActionListener(event -> ApplicationPicker.show(this, application::setText));
        row.gridy++;
        details.add(running, row);

        row.gridy++;
        row.insets = new Insets(0, 0, 10, 0);
        details.add(persistent, row);

        JPanel editButtons = new JPanel(new GridLayout(1, 2, 8, 0));
        JButton save = new JButton("Save details");
        JButton chooseIcon = new JButton("Choose icon…");
        editButtons.add(save);
        editButtons.add(chooseIcon);
        row.gridy++;
        details.add(editButtons, row);

        add(details, BorderLayout.SOUTH);

        save.addActionListener(event -> updateSelected(null));
        chooseIcon.addActionListener(event -> chooseIcon());
        persistent.addActionListener(event -> {
            ProfileStore.Profile selected = list.getSelectedValue();
            if (selected != null) setPersistent(selected, persistent.isSelected());
        });
        darkMode.addActionListener(event -> listener.themeChanged(darkMode.isSelected()));
        newButton.addActionListener(event -> createProfile());
        importButton.addActionListener(event -> listener.importRequested());
    }

    public void refresh(ProfileStore.Profile selection) {
        refreshing = true;
        try {
            automatic.setSelected(store.automaticSelectionEnabled());
            savedForegroundMode = store.foregroundSelection();
            selectionMode.setSelectedIndex(savedForegroundMode ? 1 : 0);
            updateForegroundControls();
            String selectedId = selection == null ? null : selection.id();
            model.clear();
            ProfileStore.Profile selected = null;
            for (ProfileStore.Profile profile : store.list()) {
                model.addElement(profile);
                if (profile.id().equals(selectedId)) selected = profile;
            }
            if (selected == null && !model.isEmpty()) selected = model.firstElement();
            list.setSelectedValue(selected, true);
            showDetails(selected);
        } catch (IOException error) {
            listener.error(error);
        } finally {
            refreshing = false;
        }
    }

    public ProfileStore.Profile selected() { return list.getSelectedValue(); }

    /** Driver-confirmed activity is independent of the profile selected for editing. */
    void setActiveProfile(String profileId) {
        if (java.util.Objects.equals(activeProfileId, profileId)) return;
        activeProfileId = profileId;
        list.repaint();
    }

    private void showDetails(ProfileStore.Profile profile) {
        if (profile == null) return;
        profileName.setText(profile.name());
        application.setText(profile.applications().isEmpty() ? "" : profile.applications().get(0));
        try {
            // Resolve selection metadata here so configuration errors are still surfaced promptly.
            store.defaultProfile();
            persistent.setSelected(store.persistentProfile()
                    .map(candidate -> candidate.id().equals(profile.id())).orElse(false));
        } catch (IOException error) { listener.error(error); }
    }

    private void updateSelected(Path icon) {
        try {
            ProfileStore.Profile updated = store.update(list.getSelectedValue(), profileName.getText(), application.getText(), icon);
            icons.clear();
            refresh(updated);
            listener.selected(updated);
        } catch (IOException | IllegalArgumentException error) {
            listener.error(error);
        }
    }

    private void chooseIcon() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Choose profile icon");
        chooser.setFileFilter(new FileNameExtensionFilter("Images", "png", "jpg", "jpeg", "gif", "bmp"));
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION)
            updateSelected(chooser.getSelectedFile().toPath());
    }

    private void updateForegroundControls() {
        selectionMode.setEnabled(automatic.isSelected());
        boolean foreground = selectionMode.getSelectedIndex() == 1;
        foregroundSetup.setVisible(foreground); foregroundStatus.setVisible(foreground);
        revalidate();
    }

    void setForegroundStatus(String status) {
        foregroundStatus.setText("Foreground reporter: " + switch (status) {
            case "available" -> "active";
            case "locked" -> "screen locked";
            case "no-window" -> "no active window";
            default -> "unavailable";
        });
    }

    private void setDefault(ProfileStore.Profile profile) {
        try {
            store.setDefault(profile);
            refresh(profile);
        } catch (IOException error) { listener.error(error); }
    }

    private void setPersistent(ProfileStore.Profile profile, boolean enabled) {
        try {
            if (enabled) store.setPersistent(profile);
            else store.clearPersistent();
            refresh(profile);
            if (enabled) listener.selected(profile);
        } catch (IOException error) { listener.error(error); }
    }

    private void createProfile() {
        if (!listener.profileChangeAllowed()) return;
        String name = JOptionPane.showInputDialog(this, "Profile name", "New profile", JOptionPane.PLAIN_MESSAGE);
        if (name == null) return;
        try {
            ProfileStore.Profile created = store.create(name);
            refresh(created);
            listener.selected(created);
        } catch (IOException | IllegalArgumentException error) { listener.error(error); }
    }

    private void copyProfile(ProfileStore.Profile source) {
        if (!listener.profileChangeAllowed()) return;
        String name = (String) JOptionPane.showInputDialog(this, "New profile name", "Copy profile",
                JOptionPane.PLAIN_MESSAGE, null, null, source.name() + " copy");
        if (name == null) return;
        try {
            ProfileStore.Profile copied = store.copy(source, name);
            refresh(copied);
            listener.selected(copied);
        } catch (IOException | IllegalArgumentException error) { listener.error(error); }
    }

    private void deleteProfile(ProfileStore.Profile profile) {
        if (!listener.profileChangeAllowed()) return;
        if (JOptionPane.showConfirmDialog(this, "Delete profile ‘" + profile.name() + "’?",
                "Delete profile", JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE) != JOptionPane.OK_OPTION) return;
        try {
            store.delete(profile);
            icons.clear();
            refresh(store.defaultProfile());
            listener.selected(list.getSelectedValue());
        } catch (IOException | IllegalArgumentException error) { listener.error(error); }
    }

    private void maybeShowProfileMenu(MouseEvent event) {
        int index = profileMenuIndex(event);
        if (index < 0) return;
        Rectangle bounds = list.getCellBounds(index, index);
        ProfileStore.Profile profile = model.get(index);
        list.setSelectedIndex(index);
        JPopupMenu menu = profileMenu(profile);
        menu.show(list, bounds.x + bounds.width - menu.getPreferredSize().width, bounds.y + bounds.height - 4);
        event.consume();
    }

    // Separate gesture recognition from popup display so it can be checked without a desktop.
    int profileMenuIndex(MouseEvent event) {
        String pressedProfile = pressedMenuProfile;
        if (event.getID() == MouseEvent.MOUSE_PRESSED || event.getID() == MouseEvent.MOUSE_CLICKED)
            pressedMenuProfile = null;
        int index = list.locationToIndex(event.getPoint());
        if (index < 0) return -1;
        Rectangle bounds = list.getCellBounds(index, index);
        if (bounds == null || !bounds.contains(event.getPoint())) return -1;
        ProfileStore.Profile profile = model.get(index);
        boolean overMenuButton = SwingUtilities.isLeftMouseButton(event)
                && event.getX() >= bounds.x + bounds.width - 42;
        if (overMenuButton && event.getID() == MouseEvent.MOUSE_PRESSED) {
            pressedMenuProfile = profile.id();
            return -1;
        }
        // Wait until the press/release sequence is complete before handing input to the popup.
        // A drag onto another row must not open that row's menu.
        boolean menuButton = overMenuButton && event.getID() == MouseEvent.MOUSE_CLICKED
                && profile.id().equals(pressedProfile);
        return menuButton || event.isPopupTrigger() ? index : -1;
    }

    JPopupMenu profileMenu(ProfileStore.Profile profile) {
        JPopupMenu menu = new JPopupMenu();
        JMenuItem makeDefault = new JMenuItem("Set Default");
        JCheckBoxMenuItem makePersistent = new JCheckBoxMenuItem("Set Persistent");
        JMenuItem copy = new JMenuItem("Copy…");
        JMenuItem delete = new JMenuItem("Delete");
        try {
            makeDefault.setEnabled(!store.defaultProfile().id().equals(profile.id()));
            makePersistent.setSelected(store.persistentProfile()
                    .map(candidate -> candidate.id().equals(profile.id())).orElse(false));
        } catch (IOException error) { listener.error(error); }
        makeDefault.addActionListener(action -> setDefault(profile));
        makePersistent.addActionListener(action -> setPersistent(profile, makePersistent.isSelected()));
        copy.addActionListener(action -> copyProfile(profile));
        delete.addActionListener(action -> deleteProfile(profile));
        delete.setEnabled(!profile.id().equals("default"));
        menu.add(makeDefault);
        menu.add(makePersistent);
        menu.addSeparator();
        menu.add(copy);
        menu.add(delete);
        return menu;
    }

    private final class ProfileRenderer extends JPanel implements ListCellRenderer<ProfileStore.Profile> {
        private final JLabel content = new JLabel();
        private final JLabel menu = new JLabel("⋮", SwingConstants.CENTER);
        private final JLabel activeBadge = new JLabel("IN USE");
        private final JPanel trailing = new JPanel(new BorderLayout(4, 0));
        private final JPanel badgeHolder = new JPanel(new GridBagLayout());

        ProfileRenderer() {
            super(new BorderLayout(8, 0));
            setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 4));
            menu.setFont(menu.getFont().deriveFont(Font.BOLD, 22f));
            menu.setPreferredSize(new Dimension(32, 48));
            menu.setToolTipText("Profile actions");
            add(content, BorderLayout.CENTER);
            activeBadge.setFont(activeBadge.getFont().deriveFont(Font.BOLD, 10f));
            activeBadge.setBorder(BorderFactory.createEmptyBorder(4, 5, 4, 5));
            activeBadge.setOpaque(true);
            trailing.setOpaque(false);
            badgeHolder.setOpaque(false);
            badgeHolder.add(activeBadge);
            trailing.add(badgeHolder, BorderLayout.WEST);
            trailing.add(menu, BorderLayout.EAST);
            add(trailing, BorderLayout.EAST);
        }

        @Override public Component getListCellRendererComponent(JList<? extends ProfileStore.Profile> owner,
                ProfileStore.Profile profile, int index, boolean selected, boolean focus) {
            String state;
            try {
                state = profile.id().equals(store.defaultProfile().id()) ? "Default" :
                        profile.applications().isEmpty() ? "No application" : profile.applications().get(0);
                if (store.persistentProfile().map(candidate -> candidate.id().equals(profile.id())).orElse(false)) state = "Persistent";
            } catch (IOException error) { state = "Configuration error"; }
            boolean active = profile.id().equals(activeProfileId);
            if (selected) state = "Editing · " + state;
            activeBadge.setVisible(active);
            activeBadge.setBackground(UiTheme.accent());
            activeBadge.setForeground(UiTheme.isDark() ? new Color(0x10243D) : Color.WHITE);
            setBorder(BorderFactory.createCompoundBorder(
                    active ? BorderFactory.createMatteBorder(0, 4, 0, 0, UiTheme.accent())
                            : BorderFactory.createEmptyBorder(0, 4, 0, 0),
                    BorderFactory.createEmptyBorder(8, 4, 8, 4)));
            // Keep both lines within the row even when the active badge takes space.
            int textWidth = Math.max(0, owner.getWidth() - 20 - 48 - 10 - 8 - trailing.getPreferredSize().width);
            String name = elide(profile.name(), content.getFontMetrics(content.getFont().deriveFont(Font.BOLD)), textWidth);
            String fittedState = elide(state, content.getFontMetrics(content.getFont()), textWidth);
            String detail = selected ? html(fittedState) : "<span style='color:" + UiTheme.mutedHex() + "'>" + html(fittedState) + "</span>";
            content.setText("<html><b>" + html(name) + "</b><br>" + detail + "</html>");
            setToolTipText(profile.name() + (active ? " · In use" : "") + " · " + state);
            content.setIcon(loadIcon(profile));
            content.setIconTextGap(10);
            Color background = selected ? owner.getSelectionBackground() : owner.getBackground();
            if (active && !selected) {
                Color accent = UiTheme.accent();
                background = new Color((background.getRed() * 9 + accent.getRed()) / 10,
                        (background.getGreen() * 9 + accent.getGreen()) / 10,
                        (background.getBlue() * 9 + accent.getBlue()) / 10);
            }
            Color foreground = selected ? owner.getSelectionForeground() : owner.getForeground();
            setBackground(background);
            content.setForeground(foreground);
            menu.setForeground(foreground);
            setOpaque(true);
            setSize(Math.max(1, owner.getWidth()), owner.getFixedCellHeight());
            doLayout();
            trailing.doLayout();
            badgeHolder.doLayout();
            return this;
        }

        private String html(String value) {
            return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        }

        private ImageIcon loadIcon(ProfileStore.Profile profile) {
            if (profile.icon() != null) return icons.computeIfAbsent(profile.icon(), path -> {
                try {
                    BufferedImage image = ImageIO.read(path.toFile());
                    return new ImageIcon(image.getScaledInstance(48, 48, Image.SCALE_SMOOTH));
                } catch (IOException error) { return fallback(profile); }
            });
            return fallback(profile);
        }

        private ImageIcon fallback(ProfileStore.Profile profile) {
            BufferedImage image = new BufferedImage(48, 48, BufferedImage.TYPE_INT_ARGB);
            Graphics2D graphics = image.createGraphics();
            graphics.setColor(UiTheme.accent());
            graphics.fillRoundRect(0, 0, 48, 48, 12, 12);
            graphics.setColor(Color.WHITE);
            graphics.setFont(UIManager.getFont("Label.font").deriveFont(Font.BOLD, 20f));
            String letter = profile.name().isBlank() ? "?" : profile.name().substring(0, 1).toUpperCase();
            FontMetrics metrics = graphics.getFontMetrics();
            graphics.drawString(letter, (48 - metrics.stringWidth(letter)) / 2, 31);
            graphics.dispose();
            return new ImageIcon(image);
        }
    }

    private static String elide(String text, FontMetrics metrics, int width) {
        if (metrics.stringWidth(text) <= width) return text;
        String ellipsis = "…";
        if (metrics.stringWidth(ellipsis) > width) return "";
        int end = text.length();
        while (end > 0 && metrics.stringWidth(text.substring(0, end) + ellipsis) > width)
            end = text.offsetByCodePoints(end, -1);
        return text.substring(0, end) + ellipsis;
    }

}
