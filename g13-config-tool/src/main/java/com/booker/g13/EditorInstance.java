package com.booker.g13;

import java.awt.Frame;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchService;
import java.nio.file.attribute.FileTime;
import java.util.function.Supplier;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;

/** A second launcher touches the locked file to raise the editor owning this configuration. */
final class EditorInstance {
    private JFrame frame;

    void run(boolean background, Supplier<JFrame> open, Runnable afterLaunch)
            throws InterruptedException, InvocationTargetException {
        Path directory = Configs.getRootDir();
        Path file = directory.resolve("editor.lock");
        try {
            Files.createDirectories(directory);
            try (WatchService watcher = directory.getFileSystem().newWatchService();
                 FileChannel channel = FileChannel.open(file, StandardOpenOption.CREATE, StandardOpenOption.WRITE)) {
                // Register before acquiring the lock so clicks during startup are queued.
                directory.register(watcher, StandardWatchEventKinds.ENTRY_MODIFY);
                try (FileLock lock = channel.tryLock()) {
                    if (lock == null) {
                        if (!background) Files.setLastModifiedTime(file, FileTime.fromMillis(System.currentTimeMillis()));
                        afterLaunch.run();
                        return;
                    }
                    SwingUtilities.invokeAndWait(() -> frame = open.get());
                    afterLaunch.run();
                    listen(watcher, file);
                }
            }
        } catch (IOException error) {
            System.err.println("Cannot coordinate editor windows: " + error.getMessage());
            if (frame == null && !background) {
                SwingUtilities.invokeAndWait(() -> frame = open.get());
                afterLaunch.run();
            }
        }
    }

    private void listen(WatchService watcher, Path file) throws InterruptedException {
        while (true) {
            var key = watcher.take();
            if (key.pollEvents().stream().anyMatch(event -> file.getFileName().equals(event.context()))) {
                SwingUtilities.invokeLater(() -> {
                    frame.setExtendedState(frame.getExtendedState() & ~Frame.ICONIFIED);
                    frame.setVisible(true);
                    frame.toFront();
                    frame.requestFocus();
                });
            }
            if (!key.reset()) return;
        }
    }
}
