package com.booker.g13;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/** Read the same executable links and NUL-delimited arguments as the native matcher. */
final class RunningApplications {
    record Application(String executable, String source, boolean windows) {
        @Override public String toString() {
            return executable + (windows ? " (Wine/Proton)" : " (Linux)") + " — " + source;
        }
    }

    static List<Application> scan(Path proc) throws IOException {
        Map<String, Application> found = new TreeMap<>();
        try (var entries = Files.newDirectoryStream(proc)) {
            for (Path process : entries) {
                if (!process.getFileName().toString().matches("[0-9]+")) continue;
                List<Application> candidates = new ArrayList<>();
                try { add(candidates, Files.readSymbolicLink(process.resolve("exe")).toString()); }
                catch (IOException | SecurityException ignored) { } // Inaccessible or exited process.
                try {
                    String[] arguments = Files.readString(process.resolve("cmdline")).split("\u0000");
                    for (int i = 0; i < arguments.length; i++) {
                        List<Application> argument = new ArrayList<>();
                        add(argument, arguments[i]);
                        for (Application app : argument)
                            if (i == 0 || app.windows()) candidates.add(app);
                    }
                } catch (IOException | SecurityException ignored) { }
                // Offer the Windows program instead of its generic Wine loader when available.
                boolean windows = candidates.stream().anyMatch(Application::windows);
                for (Application app : candidates) {
                    if (windows && !app.windows()) continue;
                    String key = app.windows() ? app.executable().toLowerCase(Locale.ROOT) : app.executable();
                    found.putIfAbsent(key, app);
                }
            }
        }
        return found.values().stream().sorted(Comparator.comparing(Application::windows).reversed()
                .thenComparing(Application::executable, String.CASE_INSENSITIVE_ORDER)).toList();
    }

    private static void add(List<Application> result, String source) {
        try {
            String name = ProfileStore.normalizeApplication(source);
            if (!name.isEmpty()) result.add(new Application(name, source,
                    name.toLowerCase(Locale.ROOT).endsWith(".exe")));
        } catch (IllegalArgumentException ignored) { } // Not a supported executable basename.
    }
}
