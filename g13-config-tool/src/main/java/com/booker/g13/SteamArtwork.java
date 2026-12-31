package com.booker.g13;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;

/** Local Steam library artwork for games without an installed shortcut. */
final class SteamArtwork {
    private final Path cache;
    private final Map<String, String> titles = new LinkedHashMap<>();
    private boolean indexed;

    SteamArtwork(Path cache) { this.cache = cache; }

    private static String key(String title) {
        return title.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
    }

    static boolean matches(String game, String title, String stem) {
        String name = key(game);
        if (name.isBlank()) return false;
        String requested = key(title);
        if (name.equals(requested) || name.equals("the" + requested)) return true;
        // A launcher may use the original title while the profile includes the release year.
        return title.matches(".*\\s+(19|20)[0-9]{2}") && name.length() >= 3
                && key(title.substring(0, title.length() - 4)).equals(name) && key(stem).startsWith(name);
    }

    Map<String, String> games(String title, String stem) {
        if (!indexed) {
            indexed = true;
            Path directory = cache.resolve("appinfo");
            if (Files.isDirectory(directory)) try (var files = Files.newDirectoryStream(directory, "appinfo_*.vdf")) {
                for (Path file : files) {
                    if (Thread.currentThread().isInterrupted()) return Map.of();
                    try { index(file); }
                    catch (IOException ignored) { /* Other shards can still contain the game. */ }
                }
            } catch (IOException | DirectoryIteratorException ignored) {
                // Steam's app cache is optional.
            }
        }
        Map<String, String> games = new LinkedHashMap<>();
        titles.forEach((id, name) -> {
            if (matches(name, title, stem)) games.put(id, name);
        });
        // Only a manual, title-only search may suggest other editions of a game.
        int separator = title.lastIndexOf(':');
        if (games.isEmpty() && stem.isBlank() && separator >= 0) {
            String subtitle = key(title.substring(separator + 1));
            if (subtitle.length() < 5) return games;
            titles.forEach((id, name) -> {
                int colon = name.lastIndexOf(':');
                if (colon >= 0 && key(name.substring(colon + 1)).startsWith(subtitle))
                    games.put(id, name);
            });
        }
        return games;
    }

    // Steam's 0x2a split appinfo format uses a 32-byte header and an 80-byte
    // index per app. Only consume the appid/common/name prefix of each record.
    private void index(Path file) throws IOException {
        if (!Files.isRegularFile(file) || Files.size(file) > 8 * 1024 * 1024) return;
        byte[] bytes;
        try (var in = Files.newInputStream(file)) { bytes = in.readNBytes(8 * 1024 * 1024); }
        var data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        if (bytes.length < 32 || data.getInt(0) != 0x0756442a) return;
        int count = data.getInt(16);
        int indexBytes = data.getInt(20);
        int keys = data.getInt(28);
        if (count < 1 || count > (bytes.length - 32) / 80 || indexBytes != count * 80 || keys < 0) return;
        long start = 32L + indexBytes + keys;
        for (int i = 0; i < count; i++) {
            int entry = 32 + 80 * i;
            int id = data.getInt(entry + 12);
            long offset = start + Integer.toUnsignedLong(data.getInt(entry + 16));
            int size = data.getInt(entry + 20);
            if (id <= 0 || size <= 56 || offset + size > bytes.length) continue;
            int record = (int) offset + 32;
            if (data.get(record) != 0 || data.get(record + 5) != 2 || data.getInt(record + 10) != id
                    || data.get(record + 14) != 0 || data.get(record + 19) != 1) continue;
            int name = record + 24;
            int end = name;
            while (end < Math.min(offset + size, name + 512) && bytes[end] != 0) end++;
            if (end >= offset + size || end == name + 512 || bytes[end] != 0) continue;
            String title = new String(bytes, name, end - name, StandardCharsets.UTF_8);
            titles.put(Integer.toString(id), title);
        }
    }

    private static final Pattern ICON = Pattern.compile("(?i)[0-9a-f]{40}\\.(jpg|png)");

    Optional<Path> icon(String id) {
        Path folder = cache.resolve("librarycache").resolve(id);
        if (!Files.isDirectory(folder)) return Optional.empty();
        try (var entries = Files.newDirectoryStream(folder)) {
            for (Path entry : entries)
                if (ICON.matcher(entry.getFileName().toString()).matches() && Files.isRegularFile(entry))
                    return Optional.of(entry);
        } catch (IOException | DirectoryIteratorException ignored) { }
        return Optional.empty();
    }
}
