package com.booker.g13;

import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;

/** Named profile storage and selection policy shared with the native driver. */
public final class ProfileStore {
    private static final String UUID_PATTERN = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";
    private static final String APPLICATION = "[A-Za-z0-9._+ -]{1,128}";
    public record Profile(String id, String name, Path icon, List<String> applications) {
        public Profile { applications = List.copyOf(applications); }
        @Override public String toString() { return name; }
    }
    public static final Profile DEFAULT = new Profile("default", "Default (existing bindings)", null, List.of());
    private final Path root;

    public ProfileStore(Path root) { this.root = root; }

    public Path directory(Profile profile) {
        if (profile.id().equals("default")) return root;
        if (!profile.id().matches(UUID_PATTERN)) throw new IllegalArgumentException("Invalid profile identifier");
        return root.resolve("profiles").resolve(profile.id());
    }

    public List<Profile> list() throws IOException {
        List<Profile> result = new ArrayList<>();
        result.add(readProfile("default", root, DEFAULT.name()));
        Path profiles = root.resolve("profiles");
        if (Files.isDirectory(profiles)) try (var entries = Files.list(profiles)) {
            for (Path entry : entries.toList()) {
                String id = entry.getFileName().toString();
                if (id.matches(UUID_PATTERN) && complete(entry) && Files.isRegularFile(entry.resolve("profile.properties")))
                    result.add(readProfile(id, entry, id));
            }
        }
        result.subList(1, result.size()).sort(Comparator.comparing(Profile::name, String.CASE_INSENSITIVE_ORDER));
        return List.copyOf(result);
    }

    private Profile readProfile(String id, Path directory, String fallbackName) throws IOException {
        Properties metadata = readMetadata(directory);
        List<String> applications = new ArrayList<>();
        for (int i = 0; ; i++) {
            String value = metadata.getProperty("application." + i);
            if (value == null) break;
            if (value.matches(APPLICATION)) applications.add(value);
        }
        Path icon = directory.resolve("profile-icon.png");
        return new Profile(id, metadata.getProperty("name", fallbackName),
                Files.isRegularFile(icon) ? icon : null, applications);
    }

    private static Properties readMetadata(Path directory) throws IOException {
        Properties result = new Properties();
        Path metadata = directory.resolve("profile.properties");
        if (Files.isRegularFile(metadata)) try (var in = Files.newInputStream(metadata)) { result.load(in); }
        return result;
    }

    private static boolean complete(Path directory) {
        for (int i = 0; i < 4; i++)
            if (!Files.isRegularFile(directory.resolve("bindings-" + i + ".properties"))) return false;
        return true;
    }

    public Profile find(String id) throws IOException {
        return list().stream().filter(profile -> profile.id().equals(id)).findFirst().orElse(DEFAULT);
    }

    private Optional<Profile> exact(String id) throws IOException {
        return list().stream().filter(profile -> profile.id().equals(id)).findFirst();
    }

    public Profile defaultProfile() throws IOException {
        return exact(readMarker("default-profile")).orElse(DEFAULT);
    }
    public Optional<Profile> persistentProfile() throws IOException {
        String id = readMarker("persistent-profile");
        return id.isBlank() ? Optional.empty() : exact(id);
    }

    private String readMarker(String name) throws IOException {
        Path marker = root.resolve(name);
        if (!Files.isRegularFile(marker)) return name.equals("default-profile") ? "default" : "";
        String id = Files.readString(marker).strip();
        return id.equals("default") || id.matches(UUID_PATTERN) ? id : name.equals("default-profile") ? "default" : "";
    }

    public void setDefault(Profile profile) throws IOException { writeMarker("default-profile", profile.id()); }
    public void setPersistent(Profile profile) throws IOException { writeMarker("persistent-profile", profile.id()); }
    public void clearPersistent() throws IOException { Files.deleteIfExists(root.resolve("persistent-profile")); }

    /** Missing setting preserves the existing running-process selection behavior. */
    public boolean automaticSelectionEnabled() throws IOException {
        Path setting = root.resolve("automatic-selection");
        if (!Files.exists(setting)) return true;
        try (var reader = Files.newBufferedReader(setting)) {
            return !"disabled".equals(reader.readLine());
        }
    }

    public void setAutomaticSelectionEnabled(boolean enabled) throws IOException {
        Files.createDirectories(root);
        Path temp = Files.createTempFile(root, ".automatic-", ".tmp");
        try {
            Files.writeString(temp, enabled ? "enabled\n" : "disabled\n");
            moveAtomically(temp, root.resolve("automatic-selection"));
        } finally { Files.deleteIfExists(temp); }
    }

    public boolean foregroundSelection() throws IOException {
        Path setting = root.resolve("selection-mode");
        if (!Files.exists(setting)) return false;
        try (var reader = Files.newBufferedReader(setting)) { return "foreground".equals(reader.readLine()); }
    }

    public void setForegroundSelection(boolean foreground) throws IOException {
        Files.createDirectories(root);
        Path temp = Files.createTempFile(root, ".selection-mode-", ".tmp");
        try {
            Files.writeString(temp, foreground ? "foreground\n" : "running\n");
            moveAtomically(temp, root.resolve("selection-mode"));
        } finally { Files.deleteIfExists(temp); }
    }

    public Profile create(String requestedName) throws IOException {
        String name = uniqueName(normalizeName(requestedName));
        Profile profile = new Profile(UUID.randomUUID().toString(), name, null, List.of());
        Files.createDirectories(root.resolve("profiles"));
        Path pending = Files.createTempDirectory(root.resolve("profiles"), ".new-");
        try {
            writeDefaults(pending);
            Properties metadata = new Properties();
            metadata.setProperty("name", name);
            write(pending.resolve("profile.properties"), metadata);
            CommandStore.migrate(pending);
            moveAtomically(pending, directory(profile));
            return find(profile.id());
        } finally { deleteTree(pending); }
    }

    /** Copy only profile data, never runtime files or global selection markers. */
    public Profile copy(Profile source, String requestedName) throws IOException {
        String name = uniqueName(normalizeName(requestedName));
        if (exact(source.id()).isEmpty()) throw new IOException("Profile is incomplete or missing.");
        Path sourceDirectory = directory(source);
        Profile profile = new Profile(UUID.randomUUID().toString(), name, null, List.of());
        Files.createDirectories(root.resolve("profiles"));
        Path pending = Files.createTempDirectory(root.resolve("profiles"), ".copy-");
        try {
            // Legacy profiles may omit files; materialize their GUI defaults in the copy only.
            writeDefaults(pending);
            for (int i = 0; i < 4; i++)
                copyIfPresent(sourceDirectory, pending, "bindings-" + i + ".properties");
            for (int i = 0; i < 200; i++)
                copyIfPresent(sourceDirectory, pending, "macro-" + i + ".properties");
            Path sourceCommands = sourceDirectory.resolve("commands");
            if (Files.isDirectory(sourceCommands)) {
                // A complete modern profile brings its own catalog, including unassigned commands.
                if ("3".equals(CommandStore.read(sourceDirectory.resolve("bindings-0.properties")).getProperty("format")))
                    deleteTree(pending.resolve("commands"));
                Files.createDirectories(pending.resolve("commands"));
                try (var files = Files.list(sourceCommands)) {
                    for (Path file : files.toList()) if (Files.isRegularFile(file))
                        Files.copy(file, pending.resolve("commands").resolve(file.getFileName()), StandardCopyOption.REPLACE_EXISTING);
                }
            }
            copyIfPresent(sourceDirectory, pending, "profile-icon.png");
            Properties metadata = readMetadata(sourceDirectory);
            metadata.setProperty("name", name);
            write(pending.resolve("profile.properties"), metadata);
            CommandStore.migrate(pending);
            moveAtomically(pending, directory(profile));
            return find(profile.id());
        } finally { deleteTree(pending); }
    }

    private static void copyIfPresent(Path source, Path destination, String file) throws IOException {
        Path from = source.resolve(file);
        if (Files.exists(from)) Files.copy(from, destination.resolve(file), StandardCopyOption.REPLACE_EXISTING);
    }

    private static void writeDefaults(Path directory) throws IOException {
        List<Properties> macros = new ArrayList<>();
        for (int i = 0; i < Configs.DEFAULT_MACROS_COUNT; i++) {
            Properties macro = new Properties();
            macro.setProperty("name", Configs.defaultMacros[i][0]);
            macro.setProperty("sequence", Configs.defaultMacros[i][1]);
            macros.add(macro);
            CommandStore.migratedCommand(directory, "m," + i + ",0", macros, Configs.defaultMacros[i][0]);
        }
        for (int i = 0; i < 4; i++) {
            Properties bindings = new Properties();
            bindings.setProperty("color", "255,255,255");
            bindings.setProperty("format", "3");
            for (String[] binding : Configs.defaultBindings) {
                String action = "p,k." + binding[1];
                bindings.setProperty(binding[0], "q," + CommandStore.migratedCommand(directory, action, macros, CommandStore.bindingName(action)));
            }
            for (int m = 0; m < 3; m++) {
                String action = "b," + m;
                bindings.setProperty("G" + (29 + m), "q," + CommandStore.migratedCommand(directory, action, macros, CommandStore.bindingName(action)));
            }
            write(directory.resolve("bindings-" + i + ".properties"), bindings);
        }
    }

    public void delete(Profile profile) throws IOException {
        if (profile == null || profile.id().equals("default"))
            throw new IllegalArgumentException("The existing-bindings profile cannot be deleted.");
        Path directory = directory(profile);
        if (!Files.isDirectory(directory)) throw new IOException("Profile is missing.");
        Path discarded = directory.resolveSibling(".delete-" + profile.id());
        moveAtomically(directory, discarded);
        if (readMarker("default-profile").equals(profile.id())) setDefault(DEFAULT);
        if (readMarker("persistent-profile").equals(profile.id())) clearPersistent();
        deleteTree(discarded);
    }

    private void writeMarker(String name, String value) throws IOException {
        if (exact(value).isEmpty()) throw new IOException("Profile is incomplete or missing.");
        Files.createDirectories(root);
        Path temp = Files.createTempFile(root, ".selection-", ".tmp");
        try {
            Files.writeString(temp, value + "\n");
            moveAtomically(temp, root.resolve(name));
        } finally { Files.deleteIfExists(temp); }
    }

    public Profile update(Profile profile, String name, String application, Path iconSource) throws IOException {
        name = normalizeName(name);
        for (Profile candidate : list())
            if (!candidate.id().equals(profile.id()) && candidate.name().equalsIgnoreCase(name))
                throw new IllegalArgumentException("Another profile already uses that name.");
        application = normalizeApplication(application);
        Path directory = directory(profile);
        Properties metadata = readMetadata(directory);
        metadata.setProperty("name", name);
        metadata.stringPropertyNames().stream().filter(key -> key.startsWith("application."))
                .toList().forEach(metadata::remove);
        if (!application.isBlank()) metadata.setProperty("application.0", application);
        writeMetadata(directory, metadata);
        if (iconSource != null) writeIcon(directory.resolve("profile-icon.png"), iconSource);
        return find(profile.id());
    }

    public Profile update(Profile profile, String application, Path iconSource) throws IOException {
        return update(profile, profile.name(), application, iconSource);
    }

    static String normalizeName(String value) {
        value = value == null ? "" : value.strip().replaceAll("\\s+", " ");
        if (value.isEmpty() || value.length() > 80 || value.chars().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException("Profile name must contain 1–80 printable characters.");
        return value;
    }

    private String uniqueName(String requested) throws IOException {
        Set<String> names = new HashSet<>();
        for (Profile profile : list()) names.add(profile.name().toLowerCase(Locale.ROOT));
        if (!names.contains(requested.toLowerCase(Locale.ROOT))) return requested;
        for (int suffix = 2; ; suffix++) {
            String candidate = requested + " (" + suffix + ")";
            if (!names.contains(candidate.toLowerCase(Locale.ROOT))) return candidate;
        }
    }

    static String normalizeApplication(String value) {
        value = value == null ? "" : value.strip().replace('\\', '/');
        if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\""))
            value = value.substring(1, value.length() - 1);
        int slash = value.lastIndexOf('/');
        if (slash >= 0) value = value.substring(slash + 1);
        if (!value.isEmpty() && !value.matches(APPLICATION))
            throw new IllegalArgumentException("Application must be an executable name using letters, numbers, spaces, dot, underscore, plus, or hyphen.");
        return value;
    }

    private static void writeIcon(Path destination, Path source) throws IOException {
        if (!Files.isRegularFile(source) || Files.size(source) > 10 * 1024 * 1024)
            throw new IOException("Choose an image smaller than 10 MiB.");
        BufferedImage input = ImageIO.read(source.toFile());
        if (input == null || input.getWidth() < 1 || input.getHeight() < 1
                || (long) input.getWidth() * input.getHeight() > 16_000_000L)
            throw new IOException("The selected file is not a supported image or is too large.");
        int side = 128;
        double scale = Math.min((double) side / input.getWidth(), (double) side / input.getHeight());
        int width = Math.max(1, (int) Math.round(input.getWidth() * scale));
        int height = Math.max(1, (int) Math.round(input.getHeight() * scale));
        BufferedImage output = new BufferedImage(side, side, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = output.createGraphics();
        graphics.setComposite(AlphaComposite.Src);
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        graphics.drawImage(input, (side - width) / 2, (side - height) / 2, width, height, null);
        graphics.dispose();
        Files.createDirectories(destination.getParent());
        Path temp = Files.createTempFile(destination.getParent(), ".icon-", ".png");
        try {
            if (!ImageIO.write(output, "png", temp.toFile())) throw new IOException("PNG support is unavailable.");
            moveAtomically(temp, destination);
        } finally { Files.deleteIfExists(temp); }
    }

    public Profile save(LogitechProfileImporter.Result result) throws IOException {
        String name = uniqueName(normalizeName(result.name()));
        Profile profile = new Profile(UUID.randomUUID().toString(), name, null, List.of());
        Files.createDirectories(root.resolve("profiles"));
        Path pending = Files.createTempDirectory(root.resolve("profiles"), ".import-");
        try {
            for (int i = 0; i < 4; i++) write(pending.resolve("bindings-" + i + ".properties"), result.banks()[i]);
            // Compatibility for callers providing a legacy conversion; XML imports supply commands.
            if (result.commands().isEmpty()) for (int i = 0; i < result.macros().size(); i++)
                write(pending.resolve("macro-" + i + ".properties"), result.macros().get(i));
            Properties metadata = new Properties();
            metadata.setProperty("name", name);
            metadata.setProperty("source.guid", result.sourceGuid());
            for (int i = 0; i < result.windowsTargets().size(); i++) metadata.setProperty("windows.target." + i, result.windowsTargets().get(i));
            for (int i = 0; i < result.warnings().size(); i++) metadata.setProperty("import.warning." + i, result.warnings().get(i));
            write(pending.resolve("profile.properties"), metadata);
            for (Properties command : result.commands())
                CommandStore.atomic(pending.resolve("commands").resolve(command.getProperty("id") + ".properties"), command);
            CommandStore.migrate(pending);
            Files.move(pending, directory(profile), StandardCopyOption.ATOMIC_MOVE);
            return find(profile.id());
        } finally { deleteTree(pending); }
    }

    private static void deleteTree(Path directory) throws IOException {
        if (!Files.exists(directory)) return;
        try (var files = Files.walk(directory)) {
            for (Path file : files.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(file);
        }
    }

    private static void writeMetadata(Path directory, Properties metadata) throws IOException {
        Files.createDirectories(directory);
        Path temp = Files.createTempFile(directory, ".profile-", ".tmp");
        try {
            write(temp, metadata);
            moveAtomically(temp, directory.resolve("profile.properties"));
        } finally { Files.deleteIfExists(temp); }
    }

    private static void moveAtomically(Path source, Path destination) throws IOException {
        try { Files.move(source, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
        catch (AtomicMoveNotSupportedException e) { Files.move(source, destination, StandardCopyOption.REPLACE_EXISTING); }
    }

    static void write(Path path, Properties properties) throws IOException {
        try (var out = Files.newOutputStream(path)) { properties.store(out, "G13 profile"); }
    }
}
