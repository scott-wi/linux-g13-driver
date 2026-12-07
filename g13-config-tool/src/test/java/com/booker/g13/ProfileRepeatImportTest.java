package com.booker.g13;

import java.nio.file.Path;
import java.util.*;

/** Repeat modes and delays survive conversion, storage, and command editing. */
final class ProfileRepeatImportTest {
    static void run(Path root) throws Exception {
        Map<String, String> bodies = new LinkedHashMap<>();
        bodies.put("key", "<keystroke><key value='W'/></keystroke>");
        bodies.put("chord", "<keystroke><modifier value='RCTRL'/><modifier value='LSHIFT'/><key value='W'/></keystroke>");
        bodies.put("sequence", "<multikey><key value='W' direction='down'/><delay milliseconds='7'/><key value='W' direction='up'/></multikey>");
        bodies.put("text", "<textblock><text hasdelay='true' delay='7'>A!</text></textblock>");
        Map<String, String> sequences = Map.of("key", "kd.17,ku.17", "chord", "kd.97,kd.42,kd.17,ku.17,ku.42,ku.97",
                "sequence", "kd.17,d.7,ku.17", "text", "kd.42,kd.30,ku.30,ku.42,d.7,kd.42,kd.2,ku.2,ku.42");
        ProfileStore store = new ProfileStore(root);
        for (var body : bodies.entrySet()) for (String mode : List.of("none", "pressed", "toggle")) for (int delay : new int[]{0, 60000}) {
            var result = ProfileImportTest.read(ProfileImportTest.export("<macro guid='repeat' name='Repeat matrix' repeatmode='"
                    + mode + "' repeatdelay='" + delay + "'>" + body.getValue() + "</macro>",
                    ProfileImportTest.assignment("G1", 1, "repeat", false)));
            ProfileImportTest.check(result.importedAssignments() == 1, "repeat conversion rejected: " + body.getKey() + "/" + mode);
            var command = result.commands().get(0);
            if (mode.equals("none") && (body.getKey().equals("key") || body.getKey().equals("chord"))) {
                ProfileImportTest.check((body.getKey().equals("key") ? "p,k.17" : "c,97,42,17").equals(command.getProperty("action")),
                        "non-repeating held-key/chord lifetime changed");
                continue;
            }
            ProfileImportTest.check("s".equals(command.getProperty("action")) && mode.equals(command.getProperty("repeatmode"))
                    && Integer.toString(delay).equals(command.getProperty("repeatdelay"))
                    && sequences.get(body.getKey()).equals(command.getProperty("sequence")), "repeat settings or sequence lost");
            var saved = store.save(result);
            var loaded = CommandStore.load(store.directory(saved)).stream().filter(c -> "repeat".equals(c.getProperty("source.guid"))).findFirst().orElseThrow();
            javax.swing.SwingUtilities.invokeAndWait(() -> {
                var edited = CommandEditor.build(loaded).commit().get();
                ProfileImportTest.check(mode.equals(edited.getProperty("repeatmode"))
                        && Integer.toString(delay).equals(edited.getProperty("repeatdelay"))
                        && sequences.get(body.getKey()).equals(edited.getProperty("sequence")), "repeat editor/storage round trip changed settings");
            });
        }
        System.out.println("Key/chord/sequence/text repeat-mode and delay round-trip matrix passed.");
    }
}
