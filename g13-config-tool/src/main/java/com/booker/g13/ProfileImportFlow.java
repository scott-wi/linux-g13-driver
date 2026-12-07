package com.booker.g13;

import java.awt.*;
import java.awt.event.*;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;

/** Modal review with background conversion/save and cooperative cancellation. */
final class ProfileImportFlow {
    static void show(Component owner, ProfileStore store, Consumer<ProfileStore.Profile> selected) {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Import a Logitech XML file or folder");
        chooser.setFileSelectionMode(JFileChooser.FILES_AND_DIRECTORIES);
        chooser.setFileFilter(new FileNameExtensionFilter("Logitech XML profiles", "xml"));
        if (chooser.showOpenDialog(owner) != JFileChooser.APPROVE_OPTION) return;
        run(owner, "Reading profiles…", stop -> ProfileBatchImporter.scan(chooser.getSelectedFile().toPath(), stop), plan -> {
            if (plan.cancelled()) return;
            if (plan.entries().isEmpty()) {
                JOptionPane.showMessageDialog(owner, "No XML files were found in this folder. Subfolders are not scanned."); return;
            }
            try {
                var preview = new ImportPreviewPanel(plan, store.importedSourceGuids());
                if (JOptionPane.showConfirmDialog(owner, preview, "Review import — " + plan.entries().size() + " entries",
                        JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) return;
                var policy = preview.policy();
                run(owner, "Saving profiles…", stop -> ProfileBatchImporter.save(plan, store, policy, stop), report -> {
                    var saved = report.outcomes().stream().filter(outcome -> outcome.profile() != null).toList();
                    if (!saved.isEmpty()) selected.accept(saved.get(saved.size() - 1).profile());
                    int remaining = plan.entries().size() - report.outcomes().size();
                    String title = (report.cancelled() ? "Cancelled — " : "Import finished — ") + saved.size() + " profiles saved";
                    JPanel results = new JPanel(new BorderLayout(8, 8));
                    results.add(new JLabel(remaining > 0 ? remaining + " entries were not processed. Completed imports are kept."
                            : "Select a row for details. Choose a running application afterward for automatic selection."), BorderLayout.NORTH);
                    results.add(new ImportPreviewPanel(report), BorderLayout.CENTER);
                    JOptionPane.showMessageDialog(owner, results, title, JOptionPane.PLAIN_MESSAGE);
                });
            } catch (IOException error) { error(owner, error); }
        });
    }

    private interface Task<T> { T run(BooleanSupplier cancelled) throws IOException; }

    private static <T> void run(Component owner, String title, Task<T> task, Consumer<T> finished) {
        AtomicBoolean cancelled = new AtomicBoolean();
        JDialog dialog = new JDialog(SwingUtilities.getWindowAncestor(owner), title, Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        JLabel label = new JLabel(title);
        JProgressBar progress = new JProgressBar(); progress.setIndeterminate(true);
        JButton cancel = new JButton("Cancel");
        Runnable stop = () -> { cancelled.set(true); cancel.setEnabled(false); label.setText("Cancelling after the current profile…"); };
        cancel.addActionListener(event -> stop.run());
        dialog.addWindowListener(new WindowAdapter() { @Override public void windowClosing(WindowEvent event) { stop.run(); } });
        JPanel content = new JPanel(new BorderLayout(12, 12));
        content.setBorder(BorderFactory.createEmptyBorder(16, 16, 16, 16));
        content.add(label, BorderLayout.NORTH); content.add(progress, BorderLayout.CENTER); content.add(cancel, BorderLayout.SOUTH);
        dialog.setContentPane(content); dialog.pack(); dialog.setLocationRelativeTo(owner);
        new SwingWorker<T, Void>() {
            @Override protected T doInBackground() throws IOException { return task.run(cancelled::get); }
            @Override protected void done() {
                dialog.dispose();
                try { finished.accept(get()); }
                catch (Exception failure) { error(owner, failure.getCause() == null ? failure : failure.getCause()); }
            }
        }.execute();
        dialog.setVisible(true);
    }

    private static void error(Component owner, Throwable error) {
        JOptionPane.showMessageDialog(owner, ProfileBatchImporter.shortText(String.valueOf(error.getMessage()), 2048),
                "Import failed", JOptionPane.ERROR_MESSAGE);
    }
}
