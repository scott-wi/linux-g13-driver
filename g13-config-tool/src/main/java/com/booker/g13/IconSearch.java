package com.booker.g13;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;

/** Resolve launcher icons without ever executing desktop entry commands. */
final class IconSearch {
    record Match(String title, String source, BufferedImage image) {}

    private static final Pattern COMMAND = Pattern.compile("\"([^\"]+)\"|([^\\s\"]+)");
    private static final List<String> SIZES = List.of("128x128", "256x256", "96x96", "64x64",
            "48x48", "512x512", "scalable", "32x32", "24x24", "16x16");
    private final SteamArtwork steamArtwork;
    private final List<Path> applications = new ArrayList<>();
    private final List<Path> icons = new ArrayList<>();

    static IconSearch installed() {
        Path home = Path.of(System.getProperty("user.home"));
        String data = System.getenv("XDG_DATA_HOME");
        String dirs = System.getenv("XDG_DATA_DIRS");
        List<Path> roots = new ArrayList<>();
        roots.add(data == null || data.isBlank() ? home.resolve(".local/share") : Path.of(data));
        for (String dir : (dirs == null || dirs.isBlank() ? "/usr/local/share:/usr/share" : dirs).split(":"))
            if (dir.startsWith("/")) roots.add(Path.of(dir));
        return new IconSearch(roots, home.resolve(".icons"));
    }

    IconSearch(List<Path> dataRoots, Path userIcons) {
        steamArtwork = new SteamArtwork(dataRoots.get(0).resolve("Steam/appcache"));
        icons.add(userIcons);
        for (Path root : dataRoots) {
            applications.add(root.resolve("applications"));
            icons.add(root.resolve("icons"));
            icons.add(root.resolve("pixmaps"));
        }
    }

    List<Match> local(String source, String title) {
        String executable = ProfileStore.normalizeApplication(source);
        Set<Path> paths = new LinkedHashSet<>();
        List<Match> matches = new ArrayList<>();
        String stem = executable.replaceFirst("(?i)\\.exe$", "");
        String gamePath = ProfileStore.executablePath(source);
        if (gamePath.isEmpty() && !executable.isBlank()) gamePath = runningPath(executable);
        if (!gamePath.isEmpty()) {
            Path selected = Path.of(gamePath);
            nearby(selected, matches, paths);
            steamIcon(selected, matches, paths);
        }
        for (Path directory : applications) {
            if (!Files.isDirectory(directory)) continue;
            try (var entries = Files.find(directory, 4, (path, attrs) ->
                    path.toString().endsWith(".desktop") && Files.isRegularFile(path))) {
                for (var iterator = entries.iterator(); iterator.hasNext();) {
                    if (Thread.currentThread().isInterrupted()) return List.of();
                    Path file = iterator.next();
                    try {
                        Map<String, String> entry = desktopEntry(file);
                        String name = entry.getOrDefault("Name", "");
                        String command = entry.getOrDefault("Exec", "");
                        String id = file.getFileName().toString().replaceFirst("\\.desktop$", "");
                        boolean steam = command.contains("steam://") || command.contains("-applaunch ");
                        if (!matchesExecutable(command, executable) && !id.equalsIgnoreCase(stem)
                                && !name.equalsIgnoreCase(stem) && !name.equalsIgnoreCase(title)
                                && !(steam && SteamArtwork.matches(name, title, stem))) continue;
                        add(matches, paths, name.isBlank() ? id : name, steam ? "Steam" : "Applications",
                                entry.getOrDefault("Icon", id));
                    } catch (IOException | IllegalArgumentException ignored) {
                        // One broken launcher must not hide the other matches.
                    }
                }
            } catch (IOException | UncheckedIOException ignored) {
                // A missing or unreadable XDG directory is optional.
            }
        }
        if (!stem.isBlank()) add(matches, paths, stem, "Installed icons", stem);
        if (matches.isEmpty()) {
            steamArtwork.games(title, stem).forEach((appId, game) -> {
                int count = matches.size();
                add(matches, paths, game, "Steam", "steam_icon_" + appId);
                if (matches.size() == count)
                    steamArtwork.icon(appId).ifPresent(file -> load(matches, paths, game, "Steam cache", file));
            });
        }
        return matches;
    }

    /** Steam installs a steam_icon_ID even when the game has no menu shortcut. */
    private void steamIcon(Path executable, List<Match> matches, Set<Path> seen) {
        for (Path parent = executable.getParent(); parent != null; parent = parent.getParent()) {
            if (!parent.endsWith("steamapps/common")) continue;
            String game = parent.relativize(executable).getName(0).toString();
            Path library = parent.getParent();
            try (var manifests = Files.newDirectoryStream(library, "appmanifest_*.acf")) {
                for (Path file : manifests) {
                    if (Thread.currentThread().isInterrupted()) return;
                    String filename = file.getFileName().toString();
                    if (!filename.matches("appmanifest_[0-9]+\\.acf") || !Files.isRegularFile(file)) continue;
                    try (var reader = Files.newBufferedReader(file)) {
                        for (String line; (line = reader.readLine()) != null;) {
                            String[] fields = line.strip().split("\\s+", 2);
                            if (!fields[0].equalsIgnoreCase("\"installdir\"")) continue;
                            if (fields.length == 2 && fields[1].equals("\"" + game + "\"")) {
                                String id = filename.substring("appmanifest_".length(), filename.length() - 4);
                                add(matches, seen, game, "Steam", "steam_icon_" + id);
                                return;
                            }
                            break;
                        }
                    } catch (IOException ignored) { continue; }
                }
            } catch (IOException | DirectoryIteratorException ignored) {
                // Shortcuts can still provide an icon for an unavailable library.
            }
            return;
        }
    }

    private static String runningPath(String executable) {
        try {
            for (var app : RunningApplications.scan(Path.of("/proc"))) {
                if (app.executable().equalsIgnoreCase(executable)) {
                    String path = ProfileStore.executablePath(app.source());
                    if (!path.isBlank()) return path;
                }
            }
        } catch (IOException ignored) {
            // A stored basename can still match launchers without access to /proc.
        }
        return "";
    }

    private static final Pattern GAME_FOLDER = Pattern.compile(
            "(?i)bin(aries)?|win(32|64)|x(86|64)|x86_64|amd64|release|shipping");

    private static void nearby(Path executable, List<Match> matches, Set<Path> seen) {
        Path folder = executable.getParent();
        if (folder == null || !Files.isDirectory(folder)) return;
        loadExecutable(executable, matches);
        if (folder.getParent() == null || folder.equals(Path.of("/usr/bin")) || folder.equals(Path.of("/bin"))
                || folder.equals(Path.of("/usr/local/bin"))) return;
        // Bound the scan to siblings and common bin/architecture folders under the game.
        Path root = folder;
        for (int i = 0; i < 3 && root.getParent() != null && root.getNameCount() > 2
                && GAME_FOLDER.matcher(root.getFileName().toString()).matches(); i++)
            root = root.getParent();
        Set<Path> folders = new LinkedHashSet<>(List.of(folder, root));
        Set<Path> visited = new HashSet<>();
        int inspected = 0;
        for (int depth = 0; depth <= 3 && !folders.isEmpty(); depth++) {
            Set<Path> next = new LinkedHashSet<>();
            for (Path dir : folders) {
                if (!visited.add(dir)) continue;
                try (var entries = Files.newDirectoryStream(dir)) {
                    for (Path entry : entries) {
                        if (++inspected > 1500 || matches.size() >= 8 || Thread.currentThread().isInterrupted()) return;
                        if (Files.isSymbolicLink(entry)) continue;
                        String filename = entry.getFileName().toString().toLowerCase(Locale.ROOT);
                        if (GAME_FOLDER.matcher(filename).matches() && Files.isDirectory(entry))
                            next.add(entry);
                        else if (!entry.equals(executable) && filename.endsWith(".exe"))
                            loadExecutable(entry, matches);
                        else if (filename.matches(".*(icon|logo|app|game).*\\.(png|jpg|jpeg|bmp)"))
                            load(matches, seen, entry.getFileName().toString(), "Game folder", entry);
                    }
                } catch (IOException | DirectoryIteratorException ignored) {
                    // Fall back to launchers when a game directory is inaccessible.
                }
            }
            folders = next;
        }
    }

    private static void loadExecutable(Path path, List<Match> matches) {
        if (!Files.isRegularFile(path)) return;
        try {
            var image = ExecutableIcon.read(path);
            if (image != null) matches.add(new Match(path.getFileName().toString(),
                    path.getParent().getFileName() + " · Executable", image));
        } catch (IOException | IllegalArgumentException ignored) {
            // No readable resource in this executable.
        }
    }

    private static Map<String, String> desktopEntry(Path file) throws IOException {
        Map<String, String> fields = new HashMap<>();
        try (var reader = Files.newBufferedReader(file)) {
            boolean main = false;
            for (String line; (line = reader.readLine()) != null;) {
                if (line.startsWith("[")) {
                    if (main) break;
                    main = line.equals("[Desktop Entry]");
                }
                int split = line.indexOf('=');
                if (main && split > 0) fields.put(line.substring(0, split), line.substring(split + 1).strip());
            }
        }
        return fields;
    }

    private static boolean matchesExecutable(String command, String executable) {
        if (executable.isBlank()) return false;
        var tokens = COMMAND.matcher(command.replace('\\', '/'));
        while (tokens.find()) {
            String token = tokens.group(1) == null ? tokens.group(2) : tokens.group(1);
            String base = token.substring(token.lastIndexOf('/') + 1);
            if (base.equalsIgnoreCase(executable)) return true;
        }
        return false;
    }

    private void add(List<Match> matches, Set<Path> seen, String title, String source, String icon) {
        if (icon.isBlank() || matches.size() >= 12) return;
        Path file = Path.of(icon);
        if (file.isAbsolute()) {
            load(matches, seen, title, source, file);
            return;
        }
        if (icon.contains("/") || icon.equals(".") || icon.equals("..")) return;
        String png = icon.endsWith(".png") ? icon : icon + ".png";
        for (Path root : icons) {
            if (load(matches, seen, title, source, root.resolve(png))) return;
            for (String size : SIZES)
                if (load(matches, seen, title, source, root.resolve("hicolor").resolve(size).resolve("apps").resolve(png)))
                    return;
        }
    }

    private static boolean load(List<Match> matches, Set<Path> seen, String title, String source, Path file) {
        if (!Files.isRegularFile(file)) return false;
        if (!seen.add(file)) return true;
        try {
            matches.add(new Match(title, source, ProfileStore.readIcon(file)));
            return true;
        } catch (IOException | RuntimeException invalid) { return false; }
    }
}
