package com.booker.g13;

import java.awt.event.*;
import java.util.*;
import javax.swing.*;

/** One focused capture gesture, completed when every pressed key has been released. */
final class KeypressCapture extends JButton {
    private final Set<String> held = new LinkedHashSet<>();
    private final Set<Integer> gesture = new LinkedHashSet<>();
    private String action;
    private boolean capturing;
    private boolean invalidGesture;
    Runnable onCaptured = () -> {};

    KeypressCapture(String original) {
        action = original.startsWith("p,k.") || original.startsWith("c,") ? original : "";
        updateText();
        setToolTipText("Press a key or combination. Release all keys to finish. Click to restart; move focus to cancel.");
        addActionListener(e -> start());
        addFocusListener(new FocusAdapter() {
            @Override public void focusLost(FocusEvent e) { cancel(); }
        });
    }
    void start() {
        held.clear(); gesture.clear(); invalidGesture = false; capturing = true;
        setFocusTraversalKeysEnabled(false); setText("Press a key or key combo…"); requestFocusInWindow();
    }
    void cancel() {
        held.clear(); gesture.clear(); capturing = false; invalidGesture = false;
        setFocusTraversalKeysEnabled(true); updateText();
    }
    boolean isCapturing() { return capturing; }
    private void updateText() {
        setText(action.isEmpty() ? "Press a key or key combo…" : CommandStore.bindingName(action) + " — press to change");
    }
    String action() {
        codes();
        return action;
    }
    List<Integer> codes() {
        if (capturing && !held.isEmpty()) throw new IllegalArgumentException("Release all captured keys before saving.");
        if (action.isEmpty()) throw new IllegalArgumentException("Press the key or key combo you want first.");
        Set<Integer> seen = new LinkedHashSet<>();
        String[] codes = action.startsWith("c,") ? action.substring(2).split(",", -1) : new String[]{action.substring(4)};
        try {
            for (String token : codes) {
                int code = Integer.parseInt(token);
                if (code < 1 || code > 767 || !seen.add(code)) throw new IllegalArgumentException();
            }
        } catch (IllegalArgumentException error) { throw new IllegalArgumentException("This binding contains duplicate or invalid keys. Capture a replacement."); }
        return List.copyOf(seen);
    }
    static boolean isModifier(int code) {
        return code == 29 || code == 97 || code == 42 || code == 54 || code == 56 || code == 100 || code == 125 || code == 126;
    }
    @Override protected void processKeyEvent(KeyEvent event) {
        if (!capturing) { super.processKeyEvent(event); return; }
        event.consume();
        if (event.getID() == KeyEvent.KEY_TYPED) return;
        String physicalKey = event.getKeyCode() + ":" + event.getKeyLocation();
        int code = JavaToLinuxKeymapping.keyEventToCCode(event);
        if (event.getID() == KeyEvent.KEY_PRESSED) {
            held.add(physicalKey);
            if (code <= 0) { invalidGesture = true; setText("Key unavailable — release keys and try again"); return; }
            gesture.add(code); // ignore keyboard auto-repeat
            if (!invalidGesture) setText(gesture.stream().map(JavaToLinuxKeymapping::cKeyCodeToString)
                    .collect(java.util.stream.Collectors.joining(" + ")) + " — release to finish");
        } else if (event.getID() == KeyEvent.KEY_RELEASED) {
            held.remove(physicalKey);
            if (held.isEmpty() && (!gesture.isEmpty() || invalidGesture)) {
                if (invalidGesture) { start(); return; }
                // Modifiers must be pressed before primary keys for held shortcut semantics.
                var codes = gesture.stream().sorted(Comparator.comparingInt(k -> isModifier(k) ? 0 : 1)).toList();
                action = codes.size() == 1 ? "p,k." + codes.get(0) : "c," + codes.stream().map(String::valueOf)
                        .collect(java.util.stream.Collectors.joining(","));
                cancel(); onCaptured.run();
            }
        }
    }
}
