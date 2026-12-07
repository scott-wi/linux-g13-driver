package com.booker.g13;

import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Batch recovery, duplicate policy, cancellation, provenance, and headless preview. */
final class ProfileBatchImportTest {
    private static String profile(String name, String guid, String assignments) {
        return "<profile name='" + name + "' guid='" + guid + "'><macros><macro guid='key'>"
                + "<keystroke><key value='W'/></keystroke></macro></macros>"
                + "<assignments devicecategory='Logitech.Gaming.LeftHandedController'>" + assignments + "</assignments></profile>";
    }
    private static String document(String profiles) {
        return "<profiles xmlns='http://www.logitech.com/Cassandra/2010.7/Profile'>" + profiles + "</profiles>";
    }
    private static long count(ProfileBatchImporter.Report report, ProfileBatchImporter.Status status) {
        return report.outcomes().stream().filter(outcome -> outcome.status() == status).count();
    }
    private static void check(boolean value, String message) { ProfileImportTest.check(value, message); }

    static void run(Path temp) throws Exception {
        Path source = Files.createDirectories(temp.resolve("source"));
        String assignment = ProfileImportTest.assignment("G1", 1, "key", false);
        String first = profile("First", "same", assignment);
        String nonG13 = "<profile name='Mouse only' guid='mouse'><assignments devicecategory='Logitech.Gaming.Mouse'/></profile>";
        Files.writeString(source.resolve("a.xml"), document(first + nonG13 + profile("Second", "same", assignment)));
        Files.writeString(source.resolve("b.XML"), document(profile("First", "third", assignment)));
        Files.writeString(source.resolve("c.xml"), "<malformed");
        Files.writeString(source.resolve("d.xml"), "<profiles><profile/></profiles>");
        Files.writeString(source.resolve("e.xml"), document(profile("Bad assignment", "bad", assignment + assignment)));
        Files.writeString(source.resolve("ignored.txt"), "not an export");
        Files.createDirectories(source.resolve("nested"));
        Files.writeString(source.resolve("nested/ignored.xml"), document(first));
        Files.createSymbolicLink(source.resolve("linked.xml"), source.resolve("b.XML"));
        Map<Path, byte[]> originals = new HashMap<>();
        try (var files = Files.list(source)) {
            for (Path file : files.filter(path -> Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)).toList())
                originals.put(file, Files.readAllBytes(file));
        }
        var plan = ProfileBatchImporter.scan(source, () -> false);
        check(plan.entries().size() == 7 && plan.entries().stream().filter(ProfileBatchImporter.Entry::ready).count() == 3,
                "mixed-folder discovery/profile recovery failed");
        check(plan.entries().get(0).name().equals("First") && plan.entries().get(2).name().equals("Second"),
                "multi-profile order was lost");
        try { LogitechProfileImporter.read(source.resolve("a.xml")); throw new AssertionError("legacy single-reader accepted multiple profiles"); }
        catch (java.io.IOException expected) {}
        check(ProfileBatchImporter.scan(source.resolve("b.XML"), () -> false).entries().size() == 1,
                "single-file flow was lost");
        check(ProfileBatchImporter.scan(Files.createDirectory(temp.resolve("empty")), () -> false).entries().isEmpty(),
                "empty folder discovery failed");

        ProfileStore copyStore = new ProfileStore(temp.resolve("copies"));
        copyStore.save(LogitechProfileImporter.read(source.resolve("b.XML")));
        javax.swing.SwingUtilities.invokeAndWait(() -> {
            var panel = new ImportPreviewPanel(plan, Set.of("third"));
            check(panel.table.getRowCount() == 7 && panel.policy() == ProfileBatchImporter.Duplicates.COPY,
                    "preview rows/default copy policy incorrect");
            check(panel.table.getValueAt(2, 2).equals("Repeated Windows profile")
                    && panel.table.getValueAt(3, 2).equals("Repeated Windows profile"), "duplicate GUIDs not previewed");
            panel.table.setRowSelectionInterval(1, 1);
            check(panel.details.getText().contains("no G13 assignments"), "per-profile conversion error missing");
            panel.duplicates.setSelectedItem(ProfileBatchImporter.Duplicates.SKIP);
            check(panel.policy() == ProfileBatchImporter.Duplicates.SKIP, "preview policy selection failed");
        });
        var copies = ProfileBatchImporter.save(plan, copyStore, ProfileBatchImporter.Duplicates.COPY, () -> false);
        check(count(copies, ProfileBatchImporter.Status.IMPORTED) == 3 && count(copies, ProfileBatchImporter.Status.FAILED) == 4,
                "bad exports stopped unrelated saves");
        check(copyStore.list().size() == 5 && copyStore.list().stream().anyMatch(p -> p.name().equals("First (3)")),
                "duplicate names overwrote existing profiles");
        for (var outcome : copies.outcomes()) if (outcome.profile() != null) {
            Path directory = copyStore.directory(outcome.profile());
            for (int bank = 0; bank < 4; bank++) check(Files.isRegularFile(directory.resolve("bindings-" + bank + ".properties")),
                    "incomplete profile was published");
            check("p,k.17".equals(ProfileImportTest.savedAction(directory, 0, "G0")), "saved mapping differs from preview");
        }
        ProfileStore skipStore = new ProfileStore(temp.resolve("skip"));
        skipStore.save(LogitechProfileImporter.read(source.resolve("b.XML")));
        var skipped = ProfileBatchImporter.save(plan, skipStore, ProfileBatchImporter.Duplicates.SKIP, () -> false);
        check(count(skipped, ProfileBatchImporter.Status.IMPORTED) == 1 && count(skipped, ProfileBatchImporter.Status.SKIPPED) == 2,
                "existing/within-batch duplicate source policy failed");
        check(count(ProfileBatchImporter.save(plan, skipStore, ProfileBatchImporter.Duplicates.SKIP, () -> false),
                ProfileBatchImporter.Status.IMPORTED) == 0, "reimport skip was not persistent");

        ProfileStore cancelledStore = new ProfileStore(temp.resolve("cancelled"));
        var cancelledPlan = ProfileBatchImporter.scan(source, () -> true);
        check(cancelledPlan.cancelled() && ProfileBatchImporter.save(cancelledPlan, cancelledStore,
                ProfileBatchImporter.Duplicates.COPY, () -> false).outcomes().isEmpty(), "cancelled scan saved profiles");
        var stopped = ProfileBatchImporter.save(plan, cancelledStore, ProfileBatchImporter.Duplicates.COPY, () -> {
            try { return cancelledStore.list().size() > 1; }
            catch (java.io.IOException error) { throw new java.io.UncheckedIOException(error); }
        });
        check(stopped.cancelled() && count(stopped, ProfileBatchImporter.Status.IMPORTED) == 1 && cancelledStore.list().size() == 2,
                "save cancellation failed to preserve exactly the completed profile");
        try (var profiles = Files.list(temp.resolve("cancelled/profiles"))) {
            check(profiles.noneMatch(path -> path.getFileName().toString().startsWith(".import-")), "cancel left staged data behind");
        }
        AtomicInteger checks = new AtomicInteger();
        check(ProfileBatchImporter.scan(source.resolve("a.xml"), () -> checks.incrementAndGet() > 2).cancelled(),
                "conversion did not observe cancellation between profiles");
        for (var original : originals.entrySet())
            check(Arrays.equals(original.getValue(), Files.readAllBytes(original.getKey())), "import changed source exports");

        Files.writeString(source.resolve("a.xml"), document(first + nonG13 + profile("Second", "same", assignment)) + "<!-- changed -->");
        var changed = ProfileBatchImporter.save(plan, new ProfileStore(temp.resolve("changed")), ProfileBatchImporter.Duplicates.COPY, () -> false);
        check(count(changed, ProfileBatchImporter.Status.IMPORTED) == 1
                && changed.outcomes().stream().filter(outcome -> outcome.message().contains("changed after preview")).count() == 2,
                "source changes were silently imported or stopped unrelated files");
        Files.writeString(source.resolve("dtd.xml"), "<!DOCTYPE profiles [<!ENTITY x SYSTEM 'file:///etc/passwd'>]>" + document(first));
        check(!ProfileBatchImporter.scan(source.resolve("dtd.xml"), () -> false).entries().get(0).ready(),
                "batch path bypassed XML security");
        javax.swing.SwingUtilities.invokeAndWait(() -> {
            var results = new ImportPreviewPanel(changed);
            check(results.table.getRowCount() == 7, "per-entry final results were lost");
        });
        System.out.println("Folder import preview, multi-profile recovery, duplicate policy, cancellation and provenance tests passed.");
    }
}
