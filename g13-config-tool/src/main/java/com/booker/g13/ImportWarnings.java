package com.booker.g13;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** Bounded preview diagnostics; full source XML belongs in the command catalog. */
final class ImportWarnings {
    static final int MAX_EXCERPT_CHARS = 1024;
    static final int MAX_WARNING_CHARS = 2048;
    static final int MAX_TOTAL_CHARS = 32768;
    private static final int SUMMARY_RESERVE = 80;
    private static final String TRUNCATED = "… [truncated]";
    private static final String ORIGINAL_PREFIX = "\nOriginal command: ";
    private final List<String> messages = new ArrayList<>();
    private int characters;
    private int omitted;

    void add(String message) { add(message, null); }

    void add(String message, Supplier<String> originalXml) {
        // Do not serialize XML or build more diagnostics once the preview is full.
        if (omitted > 0) { omitted++; return; }
        String warning = originalXml == null ? truncate(message, MAX_WARNING_CHARS)
                : truncate(message, MAX_WARNING_CHARS - MAX_EXCERPT_CHARS - ORIGINAL_PREFIX.length())
                    + ORIGINAL_PREFIX + truncate(originalXml.get(), MAX_EXCERPT_CHARS);
        if (characters + warning.length() + 1 > MAX_TOTAL_CHARS - SUMMARY_RESERVE) {
            omitted++;
            return;
        }
        messages.add(warning);
        characters += warning.length() + 1; // includes the preview's newline separator
    }

    List<String> messages() {
        List<String> result = new ArrayList<>(messages);
        if (omitted > 0) result.add(omitted + " additional warnings omitted from preview.");
        return List.copyOf(result);
    }

    private static String truncate(String text, int limit) {
        if (text.length() <= limit) return text;
        int end = limit - TRUNCATED.length();
        if (Character.isHighSurrogate(text.charAt(end - 1))) end--;
        return text.substring(0, end) + TRUNCATED;
    }
}
