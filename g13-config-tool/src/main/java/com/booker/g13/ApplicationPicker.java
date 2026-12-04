package com.booker.g13;

import java.awt.*;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

/** A fresh, searchable process snapshot; selection only edits the unsaved details field. */
final class ApplicationPicker {
    static void show(Component owner, Consumer<String> selected) {
        JDialog dialog = new JDialog(SwingUtilities.getWindowAncestor(owner), "Choose running application",
                Dialog.ModalityType.APPLICATION_MODAL);
        JPanel content = new JPanel(new BorderLayout(8, 8));
        content.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        JTextField search = new JTextField();
        search.setToolTipText("Filter by executable name or path");
        JPanel heading = new JPanel(new BorderLayout(0, 8));
        heading.add(new JLabel("Start your program first. Windows executables appear first."), BorderLayout.NORTH);
        heading.add(search, BorderLayout.CENTER);
        content.add(heading, BorderLayout.NORTH);
        DefaultListModel<RunningApplications.Application> model = new DefaultListModel<>();
        JList<RunningApplications.Application> list = new JList<>(model);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        content.add(new JScrollPane(list), BorderLayout.CENTER);
        JLabel status = new JLabel("Reading running applications…");
        JButton refresh = new JButton("Refresh");
        JButton choose = new JButton("Use executable");
        JButton cancel = new JButton("Cancel");
        choose.setEnabled(false);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        actions.add(refresh);
        actions.add(cancel);
        actions.add(choose);
        JPanel footer = new JPanel(new BorderLayout());
        footer.add(status, BorderLayout.NORTH);
        footer.add(actions, BorderLayout.SOUTH);
        content.add(footer, BorderLayout.SOUTH);
        class Snapshot {
            List<RunningApplications.Application> apps = List.of();
            void filter() {
                String query = search.getText().toLowerCase(Locale.ROOT);
                model.clear();
                apps.stream().filter(app -> app.toString().toLowerCase(Locale.ROOT).contains(query))
                        .forEach(model::addElement);
                if (!model.isEmpty()) list.setSelectedIndex(0);
                status.setText(model.isEmpty() ? "No matches. Start the program and Refresh, or enter its path manually."
                        : model.size() + " executable(s). Save details after choosing.");
            }
            void load() {
                refresh.setEnabled(false);
                new SwingWorker<List<RunningApplications.Application>, Void>() {
                    @Override protected List<RunningApplications.Application> doInBackground() throws Exception {
                        return RunningApplications.scan(Path.of("/proc"));
                    }
                    @Override protected void done() {
                        if (!dialog.isDisplayable()) return;
                        refresh.setEnabled(true);
                        try { apps = get(); filter(); }
                        catch (Exception error) { status.setText("Cannot read running applications. Enter the executable manually."); }
                    }
                }.execute();
            }
        }
        Snapshot snapshot = new Snapshot();
        search.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { snapshot.filter(); }
            public void removeUpdate(DocumentEvent e) { snapshot.filter(); }
            public void changedUpdate(DocumentEvent e) { snapshot.filter(); }
        });
        list.addListSelectionListener(event -> choose.setEnabled(list.getSelectedValue() != null));
        refresh.addActionListener(event -> snapshot.load());
        choose.addActionListener(event -> {
            if (list.getSelectedValue() != null) selected.accept(list.getSelectedValue().executable());
            dialog.dispose();
        });
        cancel.addActionListener(event -> dialog.dispose());
        dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        dialog.setContentPane(content);
        dialog.setSize(760, 440);
        dialog.setLocationRelativeTo(owner);
        dialog.getRootPane().setDefaultButton(choose);
        snapshot.load();
        dialog.setVisible(true);
    }
}
