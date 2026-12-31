package com.booker.g13;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Profile-local command definitions. Layouts refer to stable IDs, like LGS assignments. */
public final class CommandStore {
    private CommandStore() {}
    public static boolean validId(String id) { return id != null && id.matches("[a-zA-Z0-9-]{1,80}"); }
    public static List<Properties> load(Path directory) throws IOException {
        List<Properties> result = new ArrayList<>();
        Path commands = directory.resolve("commands");
        if (Files.isDirectory(commands)) try (var files = Files.list(commands)) {
            for (Path file : files.sorted().toList()) {
                String name = file.getFileName().toString();
                if (!name.endsWith(".properties")) continue;
                String id = name.substring(0, name.length() - 11);
                if (!validId(id)) continue;
                Properties command = read(file);
                command.setProperty("id", id);
                result.add(command);
            }
        }
        result.sort(Comparator.comparing(p -> p.getProperty("name", ""), String.CASE_INSENSITIVE_ORDER));
        return result;
    }
    static Properties read(Path path) throws IOException {
        Properties p = new Properties();
        if (Files.exists(path)) try (var in = Files.newInputStream(path)) { p.load(in); }
        return p;
    }

    record Assignment(int bank, int code) {
        String property() { return "G" + code; }

        // A newer assignment on this button must survive an older edit dialog.
        void removeFrom(Properties layout, String commandId) {
            layout.remove(property(), "q," + commandId);
        }
    }

    public static void save(Path directory, Properties command) throws IOException {
        save(directory, command, Set.of());
    }

    static void save(Path directory, Properties command, Set<Assignment> removals) throws IOException {
        String id = command.getProperty("id");
        if (!validId(id)) throw new IOException("Invalid command ID");
        if (command.getProperty("name", "").isBlank()) throw new IOException("A command needs a name.");
        atomic(directory.resolve("commands").resolve(id + ".properties"), command);
        // Drivers monitor bank files; publish edits only after the definition is durable.
        for (int bank = 0; bank < 4; bank++) {
            Path file = directory.resolve("bindings-" + bank + ".properties");
            if (!Files.exists(file)) continue;
            Properties bindings = read(file);
            for (Assignment assignment : removals) {
                if (assignment.bank() == bank) assignment.removeFrom(bindings, id);
            }
            atomic(file, bindings);
        }
    }
    static void atomic(Path path, Properties p) throws IOException {
        Files.createDirectories(path.getParent());
        Path temp = Files.createTempFile(path.getParent(), ".command-", ".tmp");
        try {
            ProfileStore.write(temp, p);
            Files.move(temp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(temp); }
    }
    static Properties fromBinding(String id, String name, String binding, List<Properties> macros) {
        Properties command = new Properties();
        command.setProperty("id", id);
        command.setProperty("name", name.isBlank() ? "Command " + id : name);
        command.setProperty("action", binding);
        if (binding.startsWith("m,")) {
            String[] parts = binding.split(",");
            Properties macro = macros.get(Integer.parseInt(parts[1]));
            command.putAll(macro);
            command.setProperty("id", id);
            command.setProperty("name", name.isBlank() ? "Macro " + parts[1] : name);
            command.setProperty("action", "s");
            int repeat = Integer.parseInt(parts[2]);
            command.setProperty("repeatmode", repeat == -1 ? "toggle" : repeat == 1 ? "pressed" : repeat > 1 ? "count" : "none");
            command.setProperty("repeatcount", Integer.toString(repeat));
            command.putIfAbsent("repeatdelay", "0");
        }
        return command;
    }
    static String bindingName(String binding) {
        try {
            if (binding.startsWith("p,k.")) return JavaToLinuxKeymapping.cKeyCodeToString(Integer.parseInt(binding.substring(4)));
            if (binding.startsWith("b,")) return "Switch to M" + (Integer.parseInt(binding.substring(2)) + 1);
            if (binding.startsWith("c,")) return Arrays.stream(binding.substring(2).split(","))
                .map(Integer::parseInt).map(JavaToLinuxKeymapping::cKeyCodeToString).collect(java.util.stream.Collectors.joining(" + "));
        } catch (IllegalArgumentException ignored) {}
        return "Imported command";
    }
    /** Restart-safe: definitions precede references, deterministic IDs avoid duplicates after interruption.
     * Old banks are backed up once; macro files remain intact for rollback. */
    public static void migrate(Path directory) throws IOException {
        boolean needed = false;
        for (int i = 0; i < 4; i++) {
            Path bank = directory.resolve("bindings-" + i + ".properties");
            if (Files.exists(bank) && !"3".equals(read(bank).getProperty("format"))) needed = true;
        }
        if (!needed) return;
        List<Properties> macros = new ArrayList<>();
        for (int i = 0; i < 200; i++) {
            Path path = directory.resolve("macro-" + i + ".properties");
            Properties p = read(path);
            if (!Files.exists(path) && i < Configs.DEFAULT_MACROS_COUNT) {
                p.setProperty("name", Configs.defaultMacros[i][0]); p.setProperty("sequence", Configs.defaultMacros[i][1]);
            }
            macros.add(p);
            if (!p.getProperty("name", "").isBlank() || !p.getProperty("sequence", "").isBlank() || !p.getProperty("text", "").isBlank())
                migratedCommand(directory, "m," + i + ",0", macros, p.getProperty("name", "Macro " + i));
        }
        for (int i = 0; i < 4; i++) {
            Path bank = directory.resolve("bindings-" + i + ".properties");
            if (!Files.exists(bank)) continue;
            Properties p = read(bank);
            if ("3".equals(p.getProperty("format"))) continue;
            Path backup = directory.resolve("bindings-" + i + ".properties.pre-commands");
            if (!Files.exists(backup)) {
                Path temporaryBackup = Files.createTempFile(directory, ".bank-backup-", ".tmp");
                try {
                    Files.copy(bank, temporaryBackup, StandardCopyOption.REPLACE_EXISTING);
                    Files.move(temporaryBackup, backup, StandardCopyOption.ATOMIC_MOVE);
                } finally { Files.deleteIfExists(temporaryBackup); }
            }
            if (!"2".equals(p.getProperty("format"))) for (int m = 0; m < 3; m++) p.setProperty("G" + (29 + m), "b," + m);
            for (String key : p.stringPropertyNames().stream().sorted().toList()) {
                if (!key.matches("G[0-9]+")) continue;
                String binding = p.getProperty(key);
                if (binding.isBlank() || binding.startsWith("q,")) continue;
                String name = bindingName(binding);
                if (binding.startsWith("m,")) try { name = macros.get(Integer.parseInt(binding.split(",")[1])).getProperty("name", "Macro"); }
                catch (IllegalArgumentException | IndexOutOfBoundsException ignored) { name = "Invalid legacy macro"; }
                p.setProperty(key, "q," + migratedCommand(directory, binding, macros, name));
            }
            p.setProperty("format", "3");
            atomic(bank, p);
        }
    }
    static String migratedCommand(Path dir, String binding, List<Properties> macros, String name) throws IOException {
        String id = UUID.nameUUIDFromBytes(binding.getBytes(StandardCharsets.UTF_8)).toString();
        Path path = dir.resolve("commands").resolve(id + ".properties");
        if (!Files.exists(path)) {
            Properties command;
            try { command = fromBinding(id, name, binding, macros); }
            catch (IllegalArgumentException | IndexOutOfBoundsException error) {
                command = new Properties(); command.setProperty("id", id); command.setProperty("name", name);
                command.setProperty("action", "unsupported"); command.setProperty("legacy.binding", binding);
                command.setProperty("unsupported", "Invalid legacy macro reference");
            }
            atomic(path, command);
        }
        return id;
    }
}
