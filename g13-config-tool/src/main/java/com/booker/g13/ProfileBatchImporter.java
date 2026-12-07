package com.booker.g13;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;

/** Read-only discovery/preview followed by independently atomic, cancellable saves. */
final class ProfileBatchImporter {
    enum Duplicates {
        COPY("Create independent copies"), SKIP("Skip repeated Windows profiles");
        private final String label;
        Duplicates(String label) { this.label = label; }
        @Override public String toString() { return label; }
    }
    record Entry(Path source, int index, String name, String guid, String fingerprint,
                 int assignments, int commands, List<String> warnings, String error) {
        Entry { warnings = List.copyOf(warnings); error = error == null ? "Unknown import error." : error; }
        boolean ready() { return error.isEmpty(); }
        String details() {
            return shortText(source.toString(), 512) + "\n" + shortText(name, 160) + "\n"
                    + (ready() ? assignments + " assignments; " + commands + " commands.\n\n"
                        + shortText(String.join("\n", warnings), 32768) : shortText(error, 2048));
        }
    }
    record Plan(List<Entry> entries, boolean cancelled) {}
    enum Status { IMPORTED, SKIPPED, FAILED }
    record Outcome(Entry entry, Status status, ProfileStore.Profile profile, String message) {}
    record Report(List<Outcome> outcomes, boolean cancelled) {}

    static Plan scan(Path input, BooleanSupplier cancelled) throws IOException {
        List<Path> files = new ArrayList<>();
        if (Files.isDirectory(input, LinkOption.NOFOLLOW_LINKS)) {
            try (var children = Files.newDirectoryStream(input)) {
                for (Path child : children) {
                    if (cancelled.getAsBoolean()) return new Plan(List.of(), true);
                    if (Files.isRegularFile(child, LinkOption.NOFOLLOW_LINKS)
                            && child.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".xml")) files.add(child);
                }
            }
            files.sort(Comparator.comparing(path -> path.getFileName().toString()));
        } else files.add(input);
        List<Entry> entries = new ArrayList<>();
        for (Path file : files) {
            if (cancelled.getAsBoolean()) return new Plan(List.copyOf(entries), true);
            try {
                var export = LogitechProfileImporter.readExport(file, cancelled);
                for (var profile : export.profiles()) {
                    var result = profile.result();
                    String error = profile.error();
                    if (result != null) try { ProfileStore.normalizeName(result.name()); }
                    catch (IllegalArgumentException invalid) { error = invalid.getMessage(); }
                    entries.add(new Entry(file, profile.index(), result == null ? profile.name() : result.name(),
                            result == null ? "" : result.sourceGuid(), export.fingerprint(),
                            result == null ? 0 : result.importedAssignments(), result == null ? 0 : result.commands().size(),
                            result == null ? List.of() : result.warnings(), error));
                }
            } catch (CancellationException stop) { return new Plan(List.copyOf(entries), true); }
            catch (IOException | IllegalArgumentException error) {
                entries.add(new Entry(file, -1, "", "", "", 0, 0, List.of(), error.getMessage()));
            }
        }
        return new Plan(List.copyOf(entries), false);
    }

    static Report save(Plan plan, ProfileStore store, Duplicates duplicates, BooleanSupplier cancelled) throws IOException {
        List<Outcome> outcomes = new ArrayList<>();
        if (plan.cancelled()) return new Report(List.of(), true);
        Set<String> imported = store.importedSourceGuids();
        Path lastFile = null;
        LogitechProfileImporter.Export export = null;
        String fileError = "";
        for (Entry entry : plan.entries()) {
            if (cancelled.getAsBoolean()) return new Report(List.copyOf(outcomes), true);
            if (!entry.ready()) { outcomes.add(new Outcome(entry, Status.FAILED, null, entry.error())); continue; }
            if (duplicates == Duplicates.SKIP && !entry.guid().isBlank() && imported.contains(entry.guid())) {
                outcomes.add(new Outcome(entry, Status.SKIPPED, null, "Source GUID already imported.")); continue;
            }
            if (!entry.source().equals(lastFile)) {
                lastFile = entry.source(); export = null; fileError = "";
                try { export = LogitechProfileImporter.readExport(lastFile, cancelled); }
                catch (CancellationException stop) { return new Report(List.copyOf(outcomes), true); }
                catch (IOException | IllegalArgumentException error) { fileError = error.getMessage(); }
            }
            try {
                if (export == null) throw new IOException(fileError);
                if (!export.fingerprint().equals(entry.fingerprint())) throw new IOException("Source changed after preview; review it again.");
                var profile = export.profiles().get(entry.index());
                if (profile.result() == null) throw new IOException(profile.error());
                if (cancelled.getAsBoolean()) return new Report(List.copyOf(outcomes), true);
                var saved = store.save(profile.result());
                if (!entry.guid().isBlank()) imported.add(entry.guid());
                outcomes.add(new Outcome(entry, Status.IMPORTED, saved, "Imported as " + saved.name()));
            } catch (IOException | IllegalArgumentException error) {
                outcomes.add(new Outcome(entry, Status.FAILED, null, error.getMessage()));
            }
        }
        return new Report(List.copyOf(outcomes), false);
    }

    static String shortText(String text, int limit) {
        if (text.length() <= limit) return text;
        String marker = "… [truncated]";
        int end = limit - marker.length();
        if (Character.isHighSurrogate(text.charAt(end - 1))) end--;
        return text.substring(0, end) + marker;
    }
}
