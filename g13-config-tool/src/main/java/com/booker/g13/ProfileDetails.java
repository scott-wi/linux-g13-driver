package com.booker.g13;

import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;

/** Stage profile edits and search results until Save details. */
final class ProfileDetails extends JPanel {
    private final ProfileStore store;
    private final ProfileStore.Profile profile;
    private final Consumer<ProfileStore.Profile> saved;
    private final JTextField name = new JTextField(24);
    private final JTextField application = new JTextField(20);
    private final JCheckBox persistent = new JCheckBox("Persistent profile");
    private final JCheckBox automatic = new JCheckBox("Find missing icons on update (all profiles)");
    private final JLabel preview = new JLabel("No icon", SwingConstants.CENTER);
    private final JButton clear = new JButton("Clear icon");
    private final JButton local = new JButton("Find installed icons");
    private final JButton online = new JButton("Search online");
    private final JTextField query = new JTextField(18);
    private final JLabel status = new JLabel(" ");
    private final DefaultListModel<IconSearch.Match> results = new DefaultListModel<>();
    private final JList<IconSearch.Match> choices = new JList<>(results);
    private final JButton save = new JButton("Save details");
    private final boolean wasPersistent;
    private final boolean wasAutomatic;
    private final boolean needsIcon;
    private BufferedImage replacement;
    private boolean cleared;
    private String attemptedApplication;
    private SwingWorker<Void, IconSearch.Match> worker;

    ProfileDetails(ProfileStore store, ProfileStore.Profile profile, Consumer<ProfileStore.Profile> saved)
            throws IOException {
        super(new BorderLayout(0, 12));
        this.store = store;
        this.profile = profile;
        this.saved = saved;
        wasPersistent = store.persistentProfile().map(p -> p.id().equals(profile.id())).orElse(false);
        wasAutomatic = store.findIconsOnUpdate();
        needsIcon = store.needsIcon(profile);
        persistent.setSelected(wasPersistent);
        automatic.setSelected(wasAutomatic);
        name.setText(profile.name());
        application.setText(store.executableSource(profile));
        application.setToolTipText("Linux name or Windows .exe/path (Wine/Proton)");
        setBorder(BorderFactory.createEmptyBorder(16, 16, 12, 16));

        JPanel fields = new JPanel(new GridLayout(0, 1, 0, 5));
        fields.add(new JLabel("Profile name"));
        fields.add(name);
        fields.add(new JLabel("Application executable"));
        JPanel executable = new JPanel(new BorderLayout(8, 0));
        executable.add(application);
        JButton browseApp = new JButton("Browse…");
        browseApp.addActionListener(event -> {
            JFileChooser picker = new JFileChooser();
            picker.setDialogTitle("Choose application executable");
            if (picker.showOpenDialog(this) == JFileChooser.APPROVE_OPTION)
                application.setText(picker.getSelectedFile().getAbsolutePath());
        });
        JPanel pickers = new JPanel(new BorderLayout(6, 0));
        pickers.add(browseApp, BorderLayout.WEST);
        JButton running = new JButton("Choose running application…");
        running.addActionListener(event -> ApplicationPicker.show(this, application::setText));
        pickers.add(running, BorderLayout.EAST);
        executable.add(pickers, BorderLayout.EAST);
        fields.add(executable);
        fields.add(persistent);
        add(fields, BorderLayout.NORTH);

        JPanel icons = new JPanel(new BorderLayout(12, 10));
        icons.setBorder(UiTheme.sectionBorder("Profile icon"));
        preview.setPreferredSize(new Dimension(96, 96));
        clear.setEnabled(profile.icon() != null);
        if (profile.icon() != null) {
            try { showIcon(ProfileStore.readIcon(profile.icon())); }
            catch (IOException error) { preview.setText("Unreadable"); }
        }
        JButton browse = new JButton("Choose icon…");
        browse.addActionListener(event -> chooseFile());
        clear.addActionListener(event -> {
            stopSearch();
            choices.clearSelection();
            setIcon(null);
        });
        JPanel current = new JPanel(new BorderLayout(0, 8));
        current.add(preview, BorderLayout.NORTH);
        JPanel actions = new JPanel(new GridLayout(0, 1, 0, 6));
        actions.add(browse);
        actions.add(clear);
        current.add(actions, BorderLayout.CENTER);
        icons.add(current, BorderLayout.WEST);

        JPanel search = new JPanel(new BorderLayout(0, 6));
        query.setText(profile.name());
        JPanel tools = new JPanel(new BorderLayout(6, 6));
        tools.add(local, BorderLayout.NORTH);
        tools.add(query);
        tools.add(online, BorderLayout.EAST);
        tools.add(new JLabel("Search online sends this query to Wikimedia Commons."), BorderLayout.SOUTH);
        search.add(tools, BorderLayout.NORTH);
        choices.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        choices.setVisibleRowCount(3);
        choices.setFixedCellHeight(48);
        choices.setCellRenderer(new DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                                    boolean selected, boolean focus) {
                var match = (IconSearch.Match) value;
                putClientProperty("html.disable", true);
                super.getListCellRendererComponent(list, match.title() + " · " + match.source(), index, selected, focus);
                setIcon(scaled(match.image(), 40));
                setIconTextGap(8);
                return this;
            }
        });
        choices.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting() && choices.getSelectedValue() != null)
                setIcon(choices.getSelectedValue().image());
        });
        JScrollPane scroll = new JScrollPane(choices);
        scroll.setPreferredSize(new Dimension(390, 150));
        search.add(scroll, BorderLayout.CENTER);
        icons.add(search, BorderLayout.CENTER);
        JPanel options = new JPanel(new GridLayout(0, 1, 0, 4));
        status.setPreferredSize(new Dimension(400, status.getPreferredSize().height));
        options.add(status);
        options.add(automatic);
        automatic.setToolTipText("Check local icons on startup and save for profiles with an executable and no icon.");
        icons.add(options, BorderLayout.SOUTH);
        add(icons, BorderLayout.CENTER);

        if (profile.icon() == null && profile.applications().isEmpty())
            status.setText("Find installed icons can search by profile name alone.");
        local.addActionListener(event -> search(false, false));
        online.addActionListener(event -> search(true, false));
        query.addActionListener(event -> online.doClick());
        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        JButton cancel = new JButton("Cancel");
        cancel.addActionListener(event -> close());
        save.addActionListener(event -> save());
        footer.add(cancel);
        footer.add(save);
        add(footer, BorderLayout.SOUTH);
    }

    void showDialog(Component owner) {
        JDialog dialog = new JDialog(SwingUtilities.getWindowAncestor(owner), "Profile details",
                Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        dialog.addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent event) { stopSearch(); }
        });
        dialog.setContentPane(this);
        dialog.pack();
        dialog.setSize(Math.max(610, dialog.getWidth()), dialog.getHeight());
        dialog.setLocationRelativeTo(owner);
        dialog.setVisible(true);
    }

    private void close() {
        stopSearch();
        Window dialog = SwingUtilities.getWindowAncestor(this);
        if (dialog != null) dialog.dispose();
    }

    private static ImageIcon scaled(BufferedImage image, int size) {
        return new ImageIcon(image.getScaledInstance(size, size, Image.SCALE_SMOOTH));
    }

    private void showIcon(BufferedImage image) {
        preview.setText(image == null ? "No icon" : "");
        preview.setIcon(image == null ? null : scaled(image, 96));
        clear.setEnabled(image != null);
    }

    private void setIcon(BufferedImage image) {
        replacement = image;
        cleared = image == null;
        showIcon(image);
    }

    private void chooseFile() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Choose profile icon");
        chooser.setFileFilter(new FileNameExtensionFilter("Images", "png", "jpg", "jpeg", "gif", "bmp"));
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        try {
            var image = ProfileStore.readIcon(chooser.getSelectedFile().toPath());
            stopSearch();
            choices.clearSelection();
            setIcon(image);
        } catch (IOException error) { status.setText(error.getMessage()); }
    }

    private void stopSearch() {
        var previous = worker;
        worker = null;
        if (previous != null) previous.cancel(true);
        status.setText(" ");
        save.setEnabled(true);
        local.setEnabled(true);
        online.setEnabled(true);
        automatic.setEnabled(true);
    }

    private void search(boolean internet, boolean onSave) {
        String term = query.getText().strip();
        if (internet && term.isEmpty()) {
            status.setText("Enter an application or game name.");
            return;
        }
        String source = application.getText();
        String title = name.getText().strip();
        stopSearch();
        results.clear();
        status.setText(internet ? "Searching Wikimedia Commons…" : "Checking executables, applications and Steam…");
        if (onSave) {
            save.setEnabled(false);
            local.setEnabled(false);
            online.setEnabled(false);
            automatic.setEnabled(false);
        }
        worker = new SwingWorker<>() {
            @Override protected Void doInBackground() throws IOException {
                if (internet) CommonsIcons.search(term, CommonsIcons::download, this::publish);
                else {
                    var matches = IconSearch.installed().local(source, title);
                    if (!isCancelled()) publish(matches.toArray(IconSearch.Match[]::new));
                }
                return null;
            }

            @Override protected void process(List<IconSearch.Match> matches) {
                if (worker == this) results.addAll(matches);
            }

            @Override protected void done() {
                if (worker != this) return;
                stopSearch();
                if (onSave && (!source.equals(application.getText()) || !title.equals(name.getText().strip()))) {
                    results.clear();
                    status.setText("Details changed. Save again to check the new application.");
                    return;
                }
                try {
                    get();
                    if (!internet) attemptedApplication = source;
                    if (onSave && results.size() == 1) {
                        setIcon(results.firstElement().image());
                        save();
                    } else if (results.isEmpty()) {
                        status.setText("No matches. Try another search or save as is.");
                    } else {
                        status.setText("Select an icon to preview it, then save details.");
                    }
                } catch (InterruptedException | ExecutionException error) {
                    if (onSave) attemptedApplication = source;
                    status.setText(internet ? "Online search failed. Check your connection or choose a file."
                            : "Local lookup failed. Choose a file or save as is.");
                }
            }
        };
        worker.execute();
    }

    private void save() {
        try {
            String title = ProfileStore.normalizeName(name.getText());
            String executable = ProfileStore.normalizeApplication(application.getText());
            if (automatic.isSelected() && profile.icon() == null && replacement == null && !cleared
                    && (needsIcon || !profile.applications().contains(executable))
                    && !executable.isBlank() && !application.getText().equals(attemptedApplication)) {
                search(false, true);
                return;
            }
            var updated = store.saveDetails(profile, title, application.getText(), replacement, cleared);
            if (persistent.isSelected() != wasPersistent) {
                if (persistent.isSelected()) store.setPersistent(updated);
                else store.clearPersistent();
            }
            if (automatic.isSelected() != wasAutomatic) store.setFindIconsOnUpdate(automatic.isSelected());
            close();
            saved.accept(updated);
        } catch (IOException | IllegalArgumentException error) {
            JOptionPane.showMessageDialog(this, error.getMessage(), "Profile error", JOptionPane.ERROR_MESSAGE);
        }
    }
}
