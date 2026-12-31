package com.booker.g13;

import java.awt.Dimension;
import java.awt.Frame;
import java.awt.GraphicsConfiguration;
import java.awt.GraphicsEnvironment;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import javax.swing.JFrame;
import javax.swing.Timer;

/** Shared across profiles. Only an explicit window close clears the driver's reopen request. */
final class WindowState {
    private final Path file;
    private final Properties state;
    private volatile Rectangle bounds;
    private boolean closed = true;

    WindowState(Path file) {
        this.file = file;
        Properties saved;
        try {
            saved = CommandStore.read(file);
        } catch (IOException | IllegalArgumentException error) {
            System.err.println("Cannot read window state: " + error.getMessage());
            saved = new Properties();
        }
        state = saved;
        try {
            bounds = new Rectangle(Integer.parseInt(state.getProperty("x")), Integer.parseInt(state.getProperty("y")),
                    Integer.parseInt(state.getProperty("width")), Integer.parseInt(state.getProperty("height")));
            if (bounds.isEmpty()) bounds = null;
        } catch (NumberFormatException ignored) {
            bounds = null;
        }
    }

    // A desktop-launched editor can outlive a driver restart. Match both PID and start time
    // so a recycled PID after login cannot suppress a restore.
    boolean shouldRestore() {
        if (!Boolean.parseBoolean(state.getProperty("open"))) return false;
        long pid;
        try { pid = Long.parseLong(state.getProperty("pid", "0")); }
        catch (NumberFormatException ignored) { return true; }
        return pid <= 0 || ProcessHandle.of(pid).flatMap(process -> process.info().startInstant())
                .map(start -> !start.toString().equals(state.getProperty("started"))).orElse(true);
    }

    static Rectangle fit(Rectangle saved, Dimension preferred, Dimension minimum, List<Rectangle> screens) {
        Rectangle screen = screens.get(0);
        long largest = 0;
        if (saved != null) {
            for (Rectangle candidate : screens) {
                Rectangle overlap = candidate.intersection(saved);
                if (overlap.isEmpty()) continue;
                long area = (long) overlap.width * overlap.height;
                if (area > largest) {
                    screen = candidate;
                    largest = area;
                }
            }
        }
        Dimension size = saved == null ? preferred : saved.getSize();
        int width = Math.min(screen.width, Math.max(minimum.width, size.width));
        int height = Math.min(screen.height, Math.max(minimum.height, size.height));
        if (largest == 0) return new Rectangle(screen.x + (screen.width - width) / 2,
                screen.y + (screen.height - height) / 2, width, height);
        return new Rectangle(Math.max(screen.x, Math.min(saved.x, screen.x + screen.width - width)),
                Math.max(screen.y, Math.min(saved.y, screen.y + screen.height - height)), width, height);
    }

    void prepare(JFrame frame, boolean visible) {
        var environment = GraphicsEnvironment.getLocalGraphicsEnvironment();
        List<Rectangle> screens = new ArrayList<>();
        for (var device : environment.getScreenDevices()) {
            GraphicsConfiguration config = device.getDefaultConfiguration();
            Rectangle area = config.getBounds();
            Insets insets = Toolkit.getDefaultToolkit().getScreenInsets(config);
            area.setBounds(area.x + insets.left, area.y + insets.top, area.width - insets.left - insets.right,
                    area.height - insets.top - insets.bottom);
            if (area.isEmpty()) continue;
            if (device == environment.getDefaultScreenDevice()) screens.add(0, area);
            else screens.add(area);
        }
        if (screens.isEmpty()) screens.add(environment.getMaximumWindowBounds());
        Dimension minimum = frame.getMinimumSize();
        bounds = fit(bounds, frame.getSize(), minimum, screens);
        frame.setMinimumSize(new Dimension(Math.min(minimum.width, bounds.width), Math.min(minimum.height, bounds.height)));
        frame.setBounds(bounds);

        ProcessHandle process = ProcessHandle.current();
        state.setProperty("pid", Long.toString(process.pid()));
        process.info().startInstant().ifPresent(start -> state.setProperty("started", start.toString()));
        Timer save = new Timer(250, event -> save(true));
        save.setRepeats(false);
        frame.addComponentListener(new ComponentAdapter() {
            @Override public void componentShown(ComponentEvent event) {
                synchronized (WindowState.this) {
                    closed = false;
                    save(true);
                }
            }
            @Override public void componentMoved(ComponentEvent event) { remember(); }
            @Override public void componentResized(ComponentEvent event) { remember(); }
            private void remember() {
                if (!frame.isShowing() || frame.getExtendedState() != Frame.NORMAL) return;
                bounds = frame.getBounds();
                save.restart();
            }
        });
        frame.addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent event) {
                save.stop();
                save(false);
            }
        });
        if (visible) frame.setVisible(true);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> save(true), "save-window-position"));
    }

    private synchronized void save(boolean open) {
        if (closed) return;
        closed = !open;
        Rectangle current = bounds;
        state.setProperty("open", Boolean.toString(open));
        state.setProperty("x", Integer.toString(current.x));
        state.setProperty("y", Integer.toString(current.y));
        state.setProperty("width", Integer.toString(current.width));
        state.setProperty("height", Integer.toString(current.height));
        try {
            CommandStore.atomic(file, state);
        } catch (IOException error) {
            System.err.println("Cannot save window state: " + error.getMessage());
        }
    }
}
