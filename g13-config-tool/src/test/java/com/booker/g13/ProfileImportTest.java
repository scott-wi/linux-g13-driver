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
        for (int i = 0; i < 200; i++)
            check(Files.mismatch(original.resolve("macro-" + i + ".properties"),
                    target.resolve("macro-" + i + ".properties")) == -1, "copy changed macro " + i);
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
        check(Arrays.equals(legacy, Files.readAllBytes(legacyTarget.resolve("bindings-0.properties"))),
                "copy changed existing legacy bindings");
        check(Files.isRegularFile(legacyTarget.resolve("bindings-3.properties"))
                && Files.isRegularFile(legacyTarget.resolve("macro-199.properties")), "sparse legacy copy is incomplete");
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
    public static void main(String[] args) throws Exception {
        Path temp = Path.of(args[0]);
        fixture = temp.resolve("fixture.xml");
        String key = "<macro guid='key' name='Forward'><keystroke><key value='W'/></keystroke></macro>";
        String chord = "<macro guid='chord' name='Sprint'><keystroke><modifier value='LSHIFT'/><key value='W'/></keystroke></macro>";
        String macro = "<macro guid='macro' name='Repeat' repeatmode='pressed' repeatdelay='50'><multikey><key value='E' direction='down'/><delay milliseconds='10'/><key value='E' direction='up'/></multikey></macro>";
        String unsupported = "<macro guid='unsupported'><command/></macro>";
        var result = read(export(key + chord + macro + unsupported,
            assignment("G1", 1, "key", false) + assignment("G1", 1, "unsupported", true)
            + assignment("G23", 2, "chord", false) + assignment("G26", 3, "macro", false)
            + assignment("G2", 1, "unsupported", false) + assignment("G3", 1, "missing", false)));
        check(result.importedAssignments() == 3, "assignment count / backup filtering");
        check("p,k.17".equals(result.banks()[0].getProperty("G0")), "key mapping");
        check("c,42,17".equals(result.banks()[1].getProperty("G33")), "held chord and thumb mapping");
        check("m,0,1".equals(result.banks()[2].getProperty("G36")), "bank/macro mapping");
        check("kd.18,d.10,ku.18,d.50".equals(result.macros().get(0).getProperty("sequence")), "macro timing");
        check("18,52,171".equals(result.banks()[1].getProperty("color")), "bank color");
        check(result.banks()[0].getProperty("G1") == null && result.banks()[3].size() == 5, "unsupported stays unassigned");
        check("2".equals(result.banks()[0].getProperty("format"))
                && "b,0".equals(result.banks()[0].getProperty("G29"))
                && "b,2".equals(result.banks()[0].getProperty("G31")), "default layout switches missing");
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
        check(toggle.importedAssignments() == 0 && toggle.warnings().get(0).contains("toggle"), "toggle silently changed");
        String text = "<macro guid='text' name='Wave'><textblock><text delay='15' playback='normal' hasdelay='true'>/wave&#10;</text></textblock></macro>";
        String function = "<macro guid='layout'><function><do task='M2'/></function></macro>";
        String joystick = "<macro guid='joystick'><joystick/></macro>";
        var features = read(export(text + function + joystick,
                assignment("G2", 1, "text", false) + assignment("G1", 1, "layout", false)
                + assignment("G25", 3, "joystick", false) + assignment("G26", 3, "joystick", false)));
        check(features.importedAssignments() == 4 && features.warnings().stream().noneMatch(w -> w.contains("unsupported action")),
                "Windows text, function, or joystick action was rejected");
        check("b,1".equals(features.banks()[0].getProperty("G0")), "Windows layout function not converted");
        check("absolute".equals(features.banks()[2].getProperty("stick"))
                && "p,k.289".equals(features.banks()[2].getProperty("G35")), "Windows joystick not converted");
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
        check("2".equals(readProperties(store.directory(created).resolve("bindings-0.properties")).getProperty("format"))
                && "b,1".equals(readProperties(store.directory(created).resolve("bindings-2.properties")).getProperty("G30")),
                "new profile defaults are incomplete");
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
        store.setDefault(saved);
        check(store.defaultProfile().id().equals(saved.id()), "default selection round trip");
        store.setPersistent(saved);
        check(store.persistentProfile().orElseThrow().id().equals(saved.id()), "persistent selection round trip");
        checkCopy(store, saved, previous);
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
                            check(r.importedAssignments() == 56 && r.macros().size() == 26,
                                    "ESO profile did not import every active assignment and text macro");
                            check("b,1".equals(r.banks()[0].getProperty("G0"))
                                    && "b,0".equals(r.banks()[1].getProperty("G0")), "ESO layout functions were lost");
                            check("absolute".equals(r.banks()[2].getProperty("stick"))
                                    && "p,k.289".equals(r.banks()[2].getProperty("G35")), "ESO joystick mode was lost");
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
