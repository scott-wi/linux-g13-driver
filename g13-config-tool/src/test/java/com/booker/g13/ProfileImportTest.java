package com.booker.g13;

import java.nio.file.*;
import java.io.IOException;
import java.util.*;

/** Dependency-free integration tests; run through make test. */
public class ProfileImportTest {
    static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
    static Properties readProperties(Path path) throws IOException {
        Properties result = new Properties();
        try (var input = Files.newInputStream(path)) { result.load(input); }
        return result;
    }
    static void checkCopy(ProfileStore store, ProfileStore.Profile source, byte[] legacy) throws IOException {
        Path original = store.directory(source);
        Files.write(original.resolve("profile-icon.png"), new byte[] {1, 2, 3});
        Properties textMacro = new Properties();
        textMacro.setProperty("type", "text");
        textMacro.setProperty("text", "Hello\n");
        textMacro.setProperty("characterDelay", "25");
        textMacro.setProperty("sequence", TextMacroCodec.sequence("Hello\n", 25));
        ProfileStore.write(original.resolve("macro-199.properties"), textMacro);
        var copied = store.copy(source, "  My   copy  ");
        Path target = store.directory(copied);
        check(copied.name().equals("My copy") && !copied.id().equals(source.id()), "copy name or identity is incorrect");
        check(copied.applications().equals(source.applications()) && copied.icon() != null, "copy lost details or icon");
        for (int i = 0; i < 4; i++)
            check(Files.mismatch(original.resolve("bindings-" + i + ".properties"),
                    target.resolve("bindings-" + i + ".properties")) == -1, "copy changed layout " + i);
        for (int i = 0; i < 200; i++) if (Files.exists(original.resolve("macro-" + i + ".properties")))
            check(Files.mismatch(original.resolve("macro-" + i + ".properties"),
                    target.resolve("macro-" + i + ".properties")) == -1, "copy changed legacy macro " + i);
        check(CommandStore.load(original).equals(CommandStore.load(target)), "copy changed command definitions");
        check(Files.mismatch(original.resolve("profile-icon.png"), target.resolve("profile-icon.png")) == -1,
                "copy changed icon");
        Properties expected = readProperties(original.resolve("profile.properties"));
        expected.setProperty("name", "My copy");
        check(expected.equals(readProperties(target.resolve("profile.properties"))), "copy lost metadata");
        check(store.defaultProfile().id().equals(source.id())
                && store.persistentProfile().orElseThrow().id().equals(source.id()), "copy changed selection rules");
        var duplicate = store.copy(source, "my copy");
        check(duplicate.name().equals("my copy (2)"), "copy did not resolve a name collision");
        Files.writeString(target.resolve("macro-199.properties"), "name=Changed\n");
        store.update(copied, "Independent", "other-game", null);
        store.delete(copied);
        check(readProperties(original.resolve("macro-199.properties")).equals(textMacro)
                && store.find(source.id()).name().equals(source.name()), "editing or deleting copy changed source");

        Path root = store.directory(ProfileStore.DEFAULT);
        Files.writeString(root.resolve("driver-state"), "runtime data");
        var legacyCopy = store.copy(ProfileStore.DEFAULT, "Legacy copy");
        Path legacyTarget = store.directory(legacyCopy);
        check(Arrays.equals(legacy, Files.readAllBytes(legacyTarget.resolve("bindings-0.properties.pre-commands"))),
                "copy changed existing legacy bindings");
        check(Files.isRegularFile(legacyTarget.resolve("bindings-3.properties"))
                && !CommandStore.load(legacyTarget).isEmpty(), "sparse legacy copy is incomplete");
        check(!Files.exists(root.resolve("bindings-3.properties")) && !Files.exists(root.resolve("macro-199.properties")),
                "copy filled in source legacy files");
        check(!Files.exists(legacyTarget.resolve("profiles")) && !Files.exists(legacyTarget.resolve("driver-state"))
                && !Files.exists(legacyTarget.resolve("default-profile"))
                && !Files.exists(legacyTarget.resolve("persistent-profile")), "copy included non-profile data");
        int count = store.list().size();
        try { store.copy(source, " "); throw new AssertionError("blank copy name accepted"); }
        catch (IllegalArgumentException expectedError) { }
        Path missing = original.resolve("bindings-3.properties");
        byte[] bank = Files.readAllBytes(missing);
        Files.delete(missing);
        try { store.copy(source, "Broken copy"); throw new AssertionError("incomplete profile copied"); }
        catch (IOException expectedError) { }
        Files.write(missing, bank);
        check(store.list().size() == count, "failed copy exposed a partial profile");
        try (var files = Files.list(root.resolve("profiles"))) {
            check(files.noneMatch(file -> file.getFileName().toString().startsWith(".copy-")), "copy left staging files");
        }
    }

    static String action(LogitechProfileImporter.Result result, int bank, String key) {
        String binding = result.banks()[bank].getProperty(key);
        if (binding == null || !binding.startsWith("q,")) return binding;
        Properties command = result.commands().stream().filter(c -> binding.substring(2).equals(c.getProperty("id"))).findFirst().orElseThrow();
        if (!"s".equals(command.getProperty("action"))) return command.getProperty("action");
        int index = -1;
        for (int i = 0; i < result.macros().size(); i++) if (result.macros().get(i).getProperty("sequence").equals(command.getProperty("sequence"))) { index = i; break; }
        return "m," + index + "," + ("pressed".equals(command.getProperty("repeatmode")) ? 1 : "toggle".equals(command.getProperty("repeatmode")) ? -1 : 0);
    }
    static String savedAction(Path directory, int bank, String key) throws IOException {
        String reference = readProperties(directory.resolve("bindings-" + bank + ".properties")).getProperty(key);
        if (reference == null || !reference.startsWith("q,")) return reference;
        return readProperties(directory.resolve("commands").resolve(reference.substring(2) + ".properties")).getProperty("action");
    }
    static void checkCommands(Path directory) throws Exception {
        Files.createDirectories(directory);
        Files.writeString(directory.resolve("bindings-0.properties"), "format=2\nG0=m,0,0\nG1=m,0,1\nG2=p,k.17\nG3=m,999,1\n");
        Files.writeString(directory.resolve("bindings-1.properties"), "format=2\nG0=p,k.17\nG29=p,k.272\n");
        Files.writeString(directory.resolve("macro-0.properties"), "name=Shared macro\nsequence=kd.17,d.10,ku.17\n");
        Files.writeString(directory.resolve("macro-199.properties"), "name=Unassigned text\ntype=text\ntext=hello\nsequence=kd.35,ku.35\n");
        CommandStore.migrate(directory);
        var bank0 = readProperties(directory.resolve("bindings-0.properties"));
        var bank1 = readProperties(directory.resolve("bindings-1.properties"));
        check(!bank0.getProperty("G0").equals(bank0.getProperty("G1")), "migration merged different repeat modes");
        check(bank0.getProperty("G2").equals(bank1.getProperty("G0")), "migration did not reuse the same command across layouts");
        check("p,k.272".equals(savedAction(directory, 1, "G29")), "migration reset explicit M-button assignment");
        var commands = CommandStore.load(directory);
        check(commands.stream().anyMatch(c -> "m,999,1".equals(c.getProperty("legacy.binding")) && c.containsKey("unsupported")), "invalid legacy reference crashed or was lost");
        check(commands.stream().anyMatch(c -> "Unassigned text".equals(c.getProperty("name"))), "migration lost unassigned macro");
        byte[] migrated = Files.readAllBytes(directory.resolve("bindings-0.properties"));
        CommandStore.migrate(directory);
        check(Arrays.equals(migrated, Files.readAllBytes(directory.resolve("bindings-0.properties"))) && CommandStore.load(directory).size() == commands.size(), "migration is not idempotent");
        // Simulate a crash after publishing definitions but before replacing a bank.
        Files.copy(directory.resolve("bindings-0.properties.pre-commands"), directory.resolve("bindings-0.properties"), StandardCopyOption.REPLACE_EXISTING);
        CommandStore.migrate(directory);
        check(readProperties(directory.resolve("bindings-0.properties")).equals(bank0) && CommandStore.load(directory).size() == commands.size(), "migration did not resume safely");
        check(Files.readString(directory.resolve("macro-0.properties")).contains("Shared macro"), "legacy macro backup changed");
        CommandEditor.validateSequence("kd.17,d.10,ku.17");
        try { CommandEditor.validateSequence("kd.17"); throw new AssertionError("unbalanced editor macro accepted"); } catch (IllegalArgumentException expected) {}
    }
    static Path fixture;
    static String export(String macros, String assignments) {
        return "<profiles xmlns='http://www.logitech.com/Cassandra/2010.7/Profile'><profile name='Test game' guid='source-id'>"
            + "<target path='C:\\Games\\game.exe'/><macros>" + macros + "</macros>"
            + "<assignments devicecategory='Logitech.Gaming.LeftHandedController'>" + assignments + "</assignments>"
            + "<backlight devicemodel='Logitech.Gaming.LeftHandedController.G13'><mode shiftstate='2' color='#1234ab'/></backlight>"
            + "</profile></profiles>";
    }
    static String assignment(String button, int bank, String guid, boolean backup) {
        return "<assignment contextid='" + button + "' shiftstate='" + bank + "' macroguid='" + guid + "' backup='" + backup + "'/>";
    }
    static LogitechProfileImporter.Result read(String xml) throws IOException {
        Files.writeString(fixture, xml);
        return LogitechProfileImporter.read(fixture);
    }
    static void fails(String xml, String reason) throws IOException {
        try { read(xml); throw new AssertionError(reason); } catch (IOException expected) { }
    }
    static void checkRunningApplications(Path proc) throws Exception {
        Files.createDirectories(proc.resolve("123"));
        Files.createSymbolicLink(proc.resolve("123/exe"), Path.of("/usr/bin/wine64-preloader"));
        Files.writeString(proc.resolve("123/cmdline"),
                "wine64\0\"C:\\Program Files\\Example\\GAME.EXE\"\0--option\0");
        Files.createDirectories(proc.resolve("124"));
        Files.writeString(proc.resolve("124/cmdline"), "/steam/compatdata/pfx/drive_c/Game/game.exe\0");
        Files.createDirectories(proc.resolve("125"));
        Files.createSymbolicLink(proc.resolve("125/exe"), Path.of("/games/native-game"));
        Files.writeString(proc.resolve("125/cmdline"), "/games/native-game\0--argument\0");
        Files.createDirectories(proc.resolve("126")); // exited/unreadable process
        Files.createDirectories(proc.resolve("not-a-pid"));
        Files.writeString(proc.resolve("not-a-pid/cmdline"), "ignore.exe\0");
        var apps = RunningApplications.scan(proc);
        check(apps.size() == 2 && apps.get(0).windows()
                && apps.get(0).executable().equalsIgnoreCase("game.exe")
                && apps.get(1).executable().equals("native-game"),
                "picker must deduplicate Windows names, hide loaders/arguments, and retain Linux programs");
        check(ProfileStore.normalizeApplication(" \"C:\\Program Files\\Game\\Game.EXE\" ").equals("Game.EXE"),
                "quoted Windows paths must normalize to an executable basename");
    }

    static void checkFunctionTasks() throws Exception {
        // Synthetic fixtures use the exported LGS task spellings, never personal profiles.
        String[][] mappings = {
            {"function", "M1", "b,0"}, {"function", "M2", "b,1"}, {"function", "M3", "b,2"},
            {"function", "email", "p,k.155"}, {"function", "web", "p,k.150"},
            {"function", "mediaplayer", "p,k.226"}, {"function", "calculator", "p,k.140"},
            {"function", "mycomputer", "p,k.157"},
            {"hotkeys", "copy", "c,29,46"}, {"hotkeys", "paste", "c,29,47"},
            {"hotkeys", "cut", "c,29,45"}, {"hotkeys", "undo", "c,29,44"},
            {"hotkeys", "redo", "c,29,42,44"}, {"hotkeys", "closewindow", "c,56,62"},
            {"hotkeys", "zoomin", "c,29,13"}, {"hotkeys", "zoomout", "c,29,12"},
            {"hotkeys", "defaultzoom", "c,29,11"},
            {"media", "nexttrack", "p,k.163"}, {"media", "previoustrack", "p,k.165"},
            {"media", "playpause", "p,k.164"}, {"media", "stop", "p,k.166"},
            {"media", "mute", "p,k.113"}, {"media", "volumeup", "p,k.115"}, {"media", "volumedown", "p,k.114"},
            {"mousefunction", "leftclick", "p,k.272"}, {"mousefunction", "rightclick", "p,k.273"},
            {"mousefunction", "middleclick", "p,k.274"}, {"mousefunction", "back", "p,k.275"},
            {"mousefunction", "forward", "p,k.276"}
        };
        ProfileStore store = new ProfileStore(fixture.getParent().resolve("task-storage"));
        for (String[] mapping : mappings) {
            String type = mapping[0], task = mapping[1], expected = mapping[2];
            String body = "<" + type + " xmlns='http://www.logitech.com/Cassandra/2010.1/Macros/"
                    + Character.toUpperCase(type.charAt(0)) + type.substring(1) + "'><do task='" + task + "'/></" + type + ">";
            String command = "<macro guid='task' name='Task'>" + body + "</macro>";
            var result = read(export(command, assignment("G1", 1, "task", false)
                    + assignment("G2", 2, "task", false) + assignment("G3", 3, "task", false)));
            check(result.importedAssignments() == 3 && result.commands().size() == 4, "lost task " + task);
            for (int bank = 0; bank < 3; bank++)
                check(expected.equals(action(result, bank, "G" + bank)), "incorrect conversion " + type + "/" + task);
            var saved = store.save(result);
            check(expected.equals(savedAction(store.directory(saved), 0, "G0")), "task persistence " + task);
            for (String mode : List.of("pressed", "toggle")) {
                var repeated = read(export(command.replace("name='Task'", "name='Task' repeatmode='" + mode + "' repeatdelay='25'"),
                        assignment("G1", 1, "task", false)));
                if (type.equals("function")) {
                    check(repeated.importedAssignments() == 0 && action(repeated, 0, "G0") == null,
                            "repeating function accepted: " + task);
                } else {
                    check(repeated.importedAssignments() == 1, "repeat rejected: " + task);
                    String codes = expected.startsWith("p,k.") ? expected.substring(4) : expected.substring(2);
                    List<String> events = new ArrayList<>();
                    String[] keys = codes.split(",");
                    for (String code : keys) events.add("kd." + code);
                    for (int i = keys.length - 1; i >= 0; i--) events.add("ku." + keys[i]);
                    var macro = repeated.macros().get(0);
                    check(String.join(",", events).equals(macro.getProperty("sequence"))
                            && "25".equals(macro.getProperty("repeatdelay"))
                            && ("m,0," + (mode.equals("pressed") ? 1 : -1)).equals(action(repeated, 0, "G0")),
                            "repeat lost keys/order/delay: " + task);
                }
            }
        }
        for (String body : List.of("<hotkeys><do task='maxwindow'/></hotkeys>",
                "<hotkeys><do task='minwindow'/></hotkeys>", "<hotkeys><do task='showdesktop'/></hotkeys>",
                "<function><do task='cycle_brightness'/></function>", "<function><do task='unknown'/></function>",
                "<function><do task='calc.exe &amp; echo unsafe'/></function>",
                "<function><do task='M1'/><do task='M2'/></function>",
                "<function><do task='email'/><command>unsafe</command></function>",
                "<function><do task='email'><command>unsafe</command></do></function>",
                "<media><do task='copy'/></media>", "<hotkeys><do task='email'/></hotkeys>")) {
            var result = read(export("<macro guid='bad' name='Original action'>" + body + "</macro>",
                    assignment("G1", 1, "bad", false)));
            Properties command = result.commands().get(0);
            check(result.importedAssignments() == 0 && action(result, 0, "G0") == null
                    && "unsupported".equals(command.getProperty("action")), "unsupported task assigned: " + body);
            String xml = command.getProperty("source.xml");
            check(command.containsKey("unsupported") && xml.contains("task=")
                    && result.warnings().get(0).contains(xml) && result.warnings().get(0).contains("Original action"),
                    "preview lost original action: " + body);
            var saved = store.save(result);
            check(CommandStore.load(store.directory(saved)).stream().anyMatch(c -> xml.equals(c.getProperty("source.xml"))
                    && "unsupported".equals(c.getProperty("action"))), "storage lost unsupported original action");
        }
    }

    static void checkWarningLimits() throws Exception {
        String payload = "unsupported reference data ".repeat(20000) + "END-OF-ORIGINAL-XML";
        String command = "<macro guid='large' name='Large unsupported command'><command>"
                + payload + "</command></macro>";
        StringBuilder assignments = new StringBuilder();
        for (int bank = 1; bank <= 3; bank++) for (int key = 1; key <= 29; key++)
            assignments.append(assignment("G" + key, bank, "large", false));
        var result = read(export(command, assignments.toString()));
        check(result.importedAssignments() == 0, "oversized unsupported actions were assigned");
        for (Properties bank : result.banks()) for (int key = 0; key <= 21; key++)
            check(!bank.containsKey("G" + key), "unsupported key acquired a binding");
        var warnings = result.warnings();
        String preview = String.join("\n", warnings);
        check(preview.length() <= ImportWarnings.MAX_TOTAL_CHARS, "combined warning preview exceeded its limit");
        String first = warnings.get(0);
        check(first.startsWith("M1 G1: unsupported action: command; left unassigned.")
                && first.contains("Original command:") && first.contains("[truncated]")
                && !first.contains("END-OF-ORIGINAL-XML"), "missing readable truncated XML warning");
        for (String warning : warnings.subList(0, warnings.size() - 1)) {
            check(warning.length() <= ImportWarnings.MAX_WARNING_CHARS, "individual warning exceeded its limit");
            int start = warning.indexOf("Original command: ") + "Original command: ".length();
            check(warning.length() - start <= ImportWarnings.MAX_EXCERPT_CHARS, "XML excerpt exceeded its limit");
        }
        String footer = warnings.get(warnings.size() - 1);
        int omitted = Integer.parseInt(footer.substring(0, footer.indexOf(' ')));
        // 87 assignment warnings plus the usual missing-defaults and Windows-target notices.
        check(footer.equals(omitted + " additional warnings omitted from preview.")
                && warnings.size() - 1 + omitted == 89, "incorrect omitted-warning count");
        javax.swing.SwingUtilities.invokeAndWait(() -> {
            var area = new javax.swing.JTextArea(preview);
            check(area.getDocument().getLength() <= ImportWarnings.MAX_TOTAL_CHARS,
                    "headless preview exceeded its warning budget");
        });
        Properties retained = result.commands().get(0);
        String fullXml = retained.getProperty("source.xml");
        check(fullXml.contains(payload) && !fullXml.contains("[truncated]")
                && "unsupported".equals(retained.getProperty("action")), "full original XML was not retained");
        ProfileStore store = new ProfileStore(fixture.getParent().resolve("large-warning-storage"));
        var saved = store.save(result);
        var stored = CommandStore.load(store.directory(saved)).stream()
                .filter(c -> "large".equals(c.getProperty("source.guid"))).findFirst().orElseThrow();
        check(fullXml.equals(stored.getProperty("source.xml")) && "unsupported".equals(stored.getProperty("action")),
                "saving a truncated preview damaged full command XML");
        var metadata = readProperties(store.directory(saved).resolve("profile.properties"));
        check(footer.equals(metadata.getProperty("import.warning." + (warnings.size() - 1))),
                "omitted warning count was not saved");

        // Large task names affect the reason as well as the XML excerpt.
        var longReason = read(export("<macro guid='bad'><function><do task='" + "unknown".repeat(2000)
                + "'/></function></macro>", assignment("G1", 1, "bad", false)));
        check(longReason.warnings().get(0).length() <= ImportWarnings.MAX_WARNING_CHARS
                && longReason.warnings().get(0).contains("Original command:"), "long reason hid or overflowed the excerpt");

        ImportWarnings many = new ImportWarnings();
        for (int i = 0; i < 10000; i++) many.add("Warning " + i);
        check(String.join("\n", many.messages()).length() <= ImportWarnings.MAX_TOTAL_CHARS,
                "warnings without XML bypassed the total limit");
        String last = many.messages().get(many.messages().size() - 1);
        check(Integer.parseInt(last.substring(0, last.indexOf(' '))) + many.messages().size() - 1 == 10000,
                "plain warning omissions counted incorrectly");
        many.add("Skipped", () -> { throw new AssertionError("XML serialized after preview filled"); });
    }

    public static void main(String[] args) throws Exception {
        checkRunningApplications(Path.of(args[0]).resolve("picker-proc"));
        Path temp = Path.of(args[0]);
        fixture = temp.resolve("fixture.xml");
        ProfileIconTest.run(temp.resolve("icons"));
        ProfileJoystickImportTest.run();
        ProfileRepeatImportTest.run(temp.resolve("repeat"));
        ProfileMouseImportTest.run(temp.resolve("mouse"));
        checkFunctionTasks();
        checkWarningLimits();
        String key = "<macro guid='key' name='Forward'><keystroke><key value='W'/></keystroke></macro>";
        String chord = "<macro guid='chord' name='Sprint'><keystroke><modifier value='LSHIFT'/><key value='W'/></keystroke></macro>";
        String macro = "<macro guid='macro' name='Repeat' repeatmode='pressed' repeatdelay='50'><multikey><key value='E' direction='down'/><delay milliseconds='10'/><key value='E' direction='up'/></multikey></macro>";
        String unsupported = "<macro guid='unsupported'><command/></macro>";
        var result = read(export(key + chord + macro + unsupported,
            assignment("G1", 1, "key", false) + assignment("G1", 1, "unsupported", true)
            + assignment("G23", 2, "chord", false) + assignment("G26", 3, "macro", false)
            + assignment("G2", 1, "unsupported", false) + assignment("G3", 1, "missing", false)));
        check(result.importedAssignments() == 3, "assignment count / backup filtering");
        check("p,k.17".equals(action(result, 0, "G0")), "key mapping");
        check("c,42,17".equals(action(result, 1, "G33")), "held chord and thumb mapping");
        check("m,0,1".equals(action(result, 2, "G36")), "bank/macro mapping");
        check("kd.18,d.10,ku.18".equals(result.macros().get(0).getProperty("sequence")), "macro timing");
        check("18,52,171".equals(result.banks()[1].getProperty("color")), "bank color");
        check(action(result, 0, "G1") == null && result.banks()[3].size() == 5, "unsupported stays unassigned");
        check("3".equals(result.banks()[0].getProperty("format"))
                && "b,0".equals(action(result, 0, "G29"))
                && "b,2".equals(action(result, 0, "G31")), "default layout switches missing");
        check(result.warnings().stream().anyMatch(w -> w.contains("command")), "unsupported warning");
        check(LogitechProfileImporter.contextKey("G27") == 38 && LogitechProfileImporter.contextKey("G28") == 39
            && LogitechProfileImporter.contextKey("G29") == 37, "stick clockwise mapping");
        fails("not xml", "malformed XML accepted");
        fails("<!DOCTYPE profiles [<!ENTITY attack SYSTEM 'file:///etc/passwd'>]>" + export(key, ""), "XXE accepted");
        fails("<profiles/>", "wrong namespace accepted");
        fails(export(key, "").replace("Logitech.Gaming.LeftHandedController'", "Logitech.Gaming.Mouse'"), "other device accepted");
        fails(export(key, assignment("G1", 1, "key", false).repeat(2)), "duplicate active assignment accepted");
        var bad = read(export("<macro guid='key'><multikey><key value='W' direction='down'/></multikey></macro>", assignment("G1", 1, "key", false)));
        check(bad.importedAssignments() == 0 && bad.warnings().get(0).contains("unbalanced"), "unbalanced macro accepted");
        var toggle = read(export(key.replace("guid='key'", "guid='key' repeatmode='toggle'"), assignment("G1", 1, "key", false)));
        check(toggle.importedAssignments() == 1 && "m,0,-1".equals(action(toggle, 0, "G0")), "toggle not preserved");
        check(toggle.commands().stream().anyMatch(c -> "toggle".equals(c.getProperty("repeatmode"))), "toggle command metadata missing");
        String text = "<macro guid='text' name='Wave'><textblock><text delay='15' playback='normal' hasdelay='true'>/wave&#10;</text></textblock></macro>";
        var reusable = read(export(key + text + "<macro guid='unused' name='Not assigned' hidden='true' color='123'><hotkeys><do task='copy'/></hotkeys></macro>"
                + "<macro guid='mouse' name='Middle'><mousefunction><do task='middleclick'/></mousefunction></macro>"
                + "<macro guid='media' name='Play'><media><do task='playpause'/></media></macro>",
                assignment("G1", 1, "key", false) + assignment("G2", 1, "key", false)
                + assignment("G3", 1, "mouse", false) + assignment("G4", 1, "media", false)));
        check(reusable.banks()[0].getProperty("G0").equals(reusable.banks()[0].getProperty("G1")), "import duplicated references to the same Windows command");
        check("p,k.274".equals(action(reusable, 0, "G2")) && "p,k.164".equals(action(reusable, 0, "G3")), "mouse/media commands not converted");
        Properties unused = reusable.commands().stream().filter(c -> "unused".equals(c.getProperty("source.guid"))).findFirst().orElseThrow();
        check("Not assigned".equals(unused.getProperty("name")) && "true".equals(unused.getProperty("source.hidden")) && unused.getProperty("source.xml").contains("copy") && "c,29,46".equals(unused.getProperty("action")), "unassigned command or Windows metadata was lost");
        var textToggle = read(export(text.replace("guid='text'", "guid='text' repeatmode='toggle' repeatdelay='25'"), assignment("G1", 1, "text", false)));
        check(textToggle.commands().stream().anyMatch(c -> "text".equals(c.getProperty("type")) && "toggle".equals(c.getProperty("repeatmode")) && "25".equals(c.getProperty("repeatdelay"))), "text playback settings were lost");
        String function = "<macro guid='layout'><function><do task='M2'/></function></macro>";
        String joystick = "<macro guid='joystick'><joystick/></macro>";
        var features = read(export(text + function + joystick,
                assignment("G2", 1, "text", false) + assignment("G1", 1, "layout", false)
                + assignment("G25", 3, "joystick", false) + assignment("G26", 3, "joystick", false)));
        check(features.importedAssignments() == 4 && features.warnings().stream().noneMatch(w -> w.contains("unsupported action")),
                "Windows text, function, or joystick action was rejected");
        check("b,1".equals(action(features, 0, "G0")), "Windows layout function not converted");
        check("absolute".equals(features.banks()[2].getProperty("stick"))
                && "joystick".equals(action(features, 2, "G35")), "Windows joystick not converted");
        check(features.macros().size() == 1 && "text".equals(features.macros().get(0).getProperty("type"))
                && "/wave\n".equals(features.macros().get(0).getProperty("text"))
                && features.macros().get(0).getProperty("sequence").endsWith("kd.28,ku.28"),
                "Windows text block not converted into an editable text macro");
        check("kd.42,kd.30,ku.30,ku.42,d.5,kd.42,kd.2,ku.2,ku.42,d.5,kd.28,ku.28"
                .equals(TextMacroCodec.sequence("A!\n", 5)), "text macro key conversion");
        try { TextMacroCodec.sequence("snowman \u2603", 0); throw new AssertionError("unsupported text character accepted"); }
        catch (IllegalArgumentException expected) { }
        ProfileStore store = new ProfileStore(temp.resolve("config"));
        Files.createDirectories(temp.resolve("config"));
        Path legacy = temp.resolve("config/bindings-0.properties");
        Files.writeString(legacy, "G0=p,k.1\n");
        byte[] previous = Files.readAllBytes(legacy);
        var saved = store.save(result);
        var duplicate = store.save(result);
        check(!saved.id().equals(duplicate.id()) && duplicate.name().equals("Test game (2)"), "duplicate overwrote profile");
        var created = store.create("Fresh profile");
        var createdDuplicate = store.create("fresh profile");
        check(createdDuplicate.name().equals("fresh profile (2)"), "new profile names are not made unique");
        check("3".equals(readProperties(store.directory(created).resolve("bindings-0.properties")).getProperty("format"))
                && "b,1".equals(savedAction(store.directory(created), 2, "G30")),
                "new profile defaults are incomplete");
        check(!Files.exists(store.directory(created).resolve("macro-0.properties")), "new profiles still allocate legacy macro slots");
        check(!Files.exists(store.directory(saved).resolve("macro-0.properties")), "imports still allocate legacy macro slots");
        store.setDefault(created);
        store.setPersistent(created);
        store.delete(created);
        check(store.list().stream().noneMatch(profile -> profile.id().equals(created.id())), "deleted profile is still listed");
        check(store.defaultProfile().id().equals("default") && store.persistentProfile().isEmpty(),
                "deleting a selected profile did not clear its selection markers");
        try { store.delete(ProfileStore.DEFAULT); throw new AssertionError("legacy default profile deleted"); }
        catch (IllegalArgumentException expected) { }
        store.delete(createdDuplicate);
        check(Arrays.equals(previous, Files.readAllBytes(legacy)), "legacy configuration overwritten");
        check(store.defaultProfile().id().equals("default"), "import changed default implicitly");
        check(store.persistentProfile().isEmpty(), "import enabled persistence implicitly");
        saved = store.update(saved, "Renamed game", "game", null);
        check(saved.name().equals("Renamed game"), "profile rename not saved");
        try { store.update(duplicate, "Renamed game", "", null); throw new AssertionError("duplicate profile name accepted"); }
        catch (IllegalArgumentException expected) { }
        check(store.automaticSelectionEnabled(), "automatic selection default changed");
        store.setAutomaticSelectionEnabled(false);
        check(!store.automaticSelectionEnabled(), "disabled automatic selection did not persist");
        store.setAutomaticSelectionEnabled(true);
        check(store.automaticSelectionEnabled(), "automatic selection did not resume");
        store.setDefault(saved);
        check(store.defaultProfile().id().equals(saved.id()), "default selection round trip");
        store.setPersistent(saved);
        check(store.persistentProfile().orElseThrow().id().equals(saved.id()), "persistent selection round trip");
        checkCopy(store, saved, previous);
        checkCommands(temp.resolve("migration"));
        Properties metadata = new Properties();
        try (var in = Files.newInputStream(store.directory(saved).resolve("profile.properties"))) { metadata.load(in); }
        check("C:\\Games\\game.exe".equals(metadata.getProperty("windows.target.0")), "lost Windows reference");
        try { store.directory(new ProfileStore.Profile("../escape", "bad", null, List.of())); throw new AssertionError("path traversal"); }
        catch (IllegalArgumentException expected) { }
        Files.delete(store.directory(duplicate).resolve("bindings-2.properties"));
        try { store.setPersistent(duplicate); throw new AssertionError("incomplete profile persisted"); } catch (IOException expected) { }
        check(store.persistentProfile().orElseThrow().id().equals(saved.id()), "failed persistence changed marker");
        Files.delete(store.directory(saved).resolve("bindings-3.properties"));
        check(store.persistentProfile().isEmpty(), "incomplete persistent profile did not fall back");
        check(store.defaultProfile().id().equals("default"), "incomplete default did not fall back");
        check("game.exe".equals(ProfileStore.normalizeApplication("C:\\Games\\game.exe")), "application basename normalization");
        check(JavaToLinuxKeymapping.cKeyCodeToString(272).equals("Mouse — Left button")
                && JavaToLinuxKeymapping.cKeyCodeToString(164).equals("Media — Play / pause"), "extended input catalog missing");
        try { ProfileStore.normalizeApplication("bad;command"); throw new AssertionError("unsafe application accepted"); }
        catch (IllegalArgumentException expected) { }
        System.out.println("Profile import, security, mapping and storage tests passed.");
        if (args.length > 1) {
            int imported = 0, rejected = 0;
            Map<String, Integer> reasons = new TreeMap<>();
            try (var files = Files.list(Path.of(args[1]))) {
                for (Path file : files.filter(p -> p.toString().endsWith(".xml")).toList()) {
                    try { var r = LogitechProfileImporter.read(file); imported++;
                        if (file.getFileName().toString().equals("{2E51506A-8F89-4720-A073-B545A88FD344}.xml")) {
                            check(r.importedAssignments() >= 56 && r.macros().size() >= 26,
                                    "ESO profile did not import every active assignment and text macro");
                            check("b,1".equals(action(r, 0, "G0"))
                                    && "b,0".equals(action(r, 1, "G0")), "ESO layout functions were lost");
                            check("absolute".equals(r.banks()[2].getProperty("stick"))
                                    && "joystick".equals(action(r, 2, "G35")), "ESO joystick mode was lost");
                            check(r.warnings().stream().noneMatch(w -> w.contains("unsupported action")),
                                    "ESO profile still contains unsupported assigned actions");
                        }
                        for (String w : r.warnings()) if (w.contains("left unassigned")) reasons.merge(w.substring(w.indexOf(":") + 1), 1, Integer::sum);
                    } catch (IOException e) { rejected++; System.out.println("Rejected " + file.getFileName() + ": " + e.getMessage()); }
                }
            }
            System.out.println("Example corpus: " + imported + " imported, " + rejected + " rejected. Warning counts: " + reasons);
        }
    }
}
