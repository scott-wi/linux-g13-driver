package com.booker.g13;

import java.nio.file.Path;
import java.util.*;

/** Verified mouse-function tasks, wheel codec persistence and editable playback. */
final class ProfileMouseImportTest {
    static void run(Path root) throws Exception {
        Map<String, String> mappings = new LinkedHashMap<>();
        mappings.put("scrollup", "wv.1"); mappings.put("scrolldown", "wv.-1");
        mappings.put("scrollleft", "wh.-1"); mappings.put("scrollright", "wh.1");
        mappings.put("doubleclick", "kd.272,ku.272,d.50,kd.272,ku.272");
        ProfileStore store = new ProfileStore(root);
        for (var mapping : mappings.entrySet()) for (String mode : List.of("none", "pressed", "toggle")) {
            String command = "<macro guid='mouse' name='Mouse task' repeatmode='" + mode + "' repeatdelay='75'>"
                    + "<mousefunction><do task='" + mapping.getKey() + "'/></mousefunction></macro>";
            var result = ProfileImportTest.read(ProfileImportTest.export(command, ProfileImportTest.assignment("G1", 1, "mouse", false)));
            ProfileImportTest.check(result.importedAssignments() == 1 && result.macros().size() == 1, "mouse task rejected: " + mapping.getKey());
            Properties converted = result.commands().get(0);
            ProfileImportTest.check("s".equals(converted.getProperty("action")) && mode.equals(converted.getProperty("repeatmode"))
                    && "75".equals(converted.getProperty("repeatdelay")) && mapping.getValue().equals(converted.getProperty("sequence")),
                    "mouse task changed sequence/repeat: " + mapping.getKey());
            CommandEditor.validateSequence(converted.getProperty("sequence"));
            var saved = store.save(result);
            var loaded = CommandStore.load(store.directory(saved)).stream().filter(c -> "mouse".equals(c.getProperty("source.guid"))).findFirst().orElseThrow();
            ProfileImportTest.check(mapping.getValue().equals(loaded.getProperty("sequence")), "stored wheel/click sequence changed");
            javax.swing.SwingUtilities.invokeAndWait(() -> {
                var view = CommandEditor.build(loaded);
                var committed = view.commit().get();
                ProfileImportTest.check(mapping.getValue().equals(committed.getProperty("sequence"))
                        && mode.equals(committed.getProperty("repeatmode")), "editing wheel/click command lost playback");
            });
        }
        for (String invalid : List.of("wv.0", "wv.2", "wh.-2", "wv.1.0", "wheel.1")) {
            boolean rejected = false;
            try { CommandEditor.validateSequence(invalid); } catch (IllegalArgumentException expected) { rejected = true; }
            ProfileImportTest.check(rejected, "invalid wheel event accepted: " + invalid);
        }
        for (String task : List.of("dpiup", "dpidown", "defaultdpi", "modeswitch", "dpishift", "dpicycling", "unverified")) {
            var result = ProfileImportTest.read(ProfileImportTest.export("<macro guid='mouse'><mousefunction><do task='" + task
                    + "'/></mousefunction></macro>", ProfileImportTest.assignment("G1", 1, "mouse", false)));
            ProfileImportTest.check(result.importedAssignments() == 0 && result.warnings().get(0).contains("unsupported mousefunction: " + task)
                    && result.commands().get(0).containsKey("source.xml"), "unsupported mouse function lost precise warning");
        }
        System.out.println("Wheel/double-click import, storage, editor and repeat tests passed.");
    }
}
