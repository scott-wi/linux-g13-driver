package com.booker.g13;

import java.awt.Component;
import java.io.IOException;
import java.nio.file.*;
import java.util.zip.*;
import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;

/** Export the bundled optional reporter; installation/activation stays explicit. */
final class ForegroundSetup {
    static void show(Component owner) {
        String instructions = "KDE Plasma 6 foreground matching needs the G13 Foreground Reporter.\n\n"
                + "1. Export the reporter archive.\n2. In System Settings → Window Management → KWin Scripts,\n"
                + "   choose Install from File, select the archive, and enable the reporter.\n"
                + "3. Select Foreground — KDE Plasma 6 in the G13 app.\n\n"
                + "It reports only the active application PID and lock state.\n"
                + "Unavailable, stale, or locked detection uses Default; Persistent still overrides.\n"
                + "Disable/remove the reporter in KWin Scripts to stop reporting.";
        if (JOptionPane.showConfirmDialog(owner, instructions, "KDE foreground setup",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) return;
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Export G13 foreground reporter");
        chooser.setFileFilter(new FileNameExtensionFilter("KWin script", "kwinscript"));
        chooser.setSelectedFile(new java.io.File("g13-foreground.kwinscript"));
        if (chooser.showSaveDialog(owner) != JFileChooser.APPROVE_OPTION) return;
        Path file = chooser.getSelectedFile().toPath();
        if (Files.exists(file) && JOptionPane.showConfirmDialog(owner, "Replace the existing archive?", "Export reporter",
                JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
        try { exportArchive(file); }
        catch (IOException error) { JOptionPane.showMessageDialog(owner, error.getMessage(), "Export failed", JOptionPane.ERROR_MESSAGE); }
    }

    static void exportArchive(Path destination) throws IOException {
        Path parent = destination.toAbsolutePath().getParent();
        Path pending = Files.createTempFile(parent, ".g13-foreground-", ".tmp");
        try {
            try (var zip = new ZipOutputStream(Files.newOutputStream(pending))) {
                for (String file : new String[]{"metadata.json", "main.js"}) {
                    try (var source = ForegroundSetup.class.getResourceAsStream("/com/booker/g13/kwin/" + file)) {
                        if (source == null) throw new IOException("Reporter resource missing: " + file);
                        zip.putNextEntry(new ZipEntry(file.equals("main.js") ? "contents/code/main.js" : file));
                        source.transferTo(zip); zip.closeEntry();
                    }
                }
            }
            try { Files.move(pending, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
            catch (AtomicMoveNotSupportedException unsupported) { Files.move(pending, destination, StandardCopyOption.REPLACE_EXISTING); }
        } finally { Files.deleteIfExists(pending); }
    }
}
