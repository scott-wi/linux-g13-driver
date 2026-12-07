package com.booker.g13;

import java.util.*;

/** Verified Windows tokens and rejection of partially representable event streams. */
final class ProfileKeyCoverageTest {
    private static LogitechProfileImporter.Result read(String body) throws Exception {
        return ProfileImportTest.read(ProfileImportTest.export("<macro guid='key' name='Coverage'>" + body + "</macro>",
                ProfileImportTest.assignment("G1", 1, "key", false)));
    }
    private static void check(boolean value, String message) { ProfileImportTest.check(value, message); }
    static void run() throws Exception {
        Map<String, Integer> tokens = new LinkedHashMap<>();
        tokens.put("APPKEY", 127); tokens.put("APPLICATION", 127);
        tokens.put("NUMSLASH", 98); tokens.put("NUMDIVIDE", 98); tokens.put("NUMSTAR", 55); tokens.put("NUMMULTIPLY", 55);
        tokens.put("VOLUME_MUTE", 113); tokens.put("MEDIA_NEXT_TRACK", 163); tokens.put("MEDIA_PLAY_PAUSE", 164);
        tokens.put("MEDIA_PREV_TRACK", 165); tokens.put("MEDIA_STOP", 166);
        tokens.put("LCTRL", 29); tokens.put("RCTRL", 97); tokens.put("LSHIFT", 42); tokens.put("RSHIFT", 54);
        tokens.put("LALT", 56); tokens.put("RALT", 100); tokens.put("LGUI", 125); tokens.put("RGUI", 126);
        tokens.put("ENTER", 28); tokens.put("NUMENTER", 96); tokens.put("SLASH", 53); tokens.put("NUM5", 76);
        for (int f = 13; f <= 24; f++) tokens.put("F" + f, f + 170);
        for (var token : tokens.entrySet()) {
            var key = read("<keystroke><key value='" + token.getKey() + "'/></keystroke>");
            check(key.importedAssignments() == 1 && ("p,k." + token.getValue()).equals(ProfileImportTest.action(key, 0, "G0")),
                    "wrong token/location: " + token.getKey());
            var macro = read("<multikey><key value='" + token.getKey() + "' direction='down'/><delay milliseconds='60000'/>"
                    + "<key value='" + token.getKey() + "' direction='up'/></multikey>");
            check(macro.importedAssignments() == 1 && ("kd." + token.getValue() + ",d.60000,ku." + token.getValue())
                    .equals(macro.macros().get(0).getProperty("sequence")), "macro token or timing lost: " + token.getKey());
        }
        String valid = "<key value='W' direction='down'/><key value='W' direction='up'/>";
        for (String body : List.of(
                "<keystroke><key value='W'/><unknown/></keystroke>",
                "<keystroke><key value='W'/>unknown</keystroke>",
                "<keystroke><key value='W'><unknown/></key></keystroke>",
                "<keystroke><key value='W' direction='up'/></keystroke>",
                "<keystroke><modifier value='W'/><key value='E'/></keystroke>",
                "<keystroke><modifier value='LCTRL'/><modifier value='LCTRL'/><key value='W'/></keystroke>",
                "<keystroke><modifier value='RCTRL'/><key value='RCTRL'/></keystroke>",
                "<multikey>" + valid + "<mousebutton button='left' direction='down'/></multikey>",
                "<multikey><mousebutton button='right' direction='up'/></multikey>",
                "<multikey>" + valid + "<mousebutton button='unverified' direction='down'/></multikey>",
                "<multikey>" + valid + "<mousemove relative='true' x='1' y='2'/></multikey>",
                "<multikey>" + valid + "<delay milliseconds='60001'/></multikey>",
                "<multikey>" + valid + "<key value='UNVERIFIED_KEY' direction='down'/></multikey>",
                "<multikey><key value='W' direction='down'/></multikey>",
                "<multikey><key value='W' direction='up'/></multikey>",
                "<multikey><key value='W' direction='down'/><key value='W' direction='down'/></multikey>",
                "<multikey><key value='W' direction='down' location='unknown'/><key value='W' direction='up'/></multikey>",
                "<multikey><key value='W' direction='down'><unknown/></key><key value='W' direction='up'/></multikey>",
                "<multikey>" + valid + "<delay milliseconds='1'>unknown</delay></multikey>",
                "<multikey mode='unknown'>" + valid + "</multikey>",
                "<multikey>" + valid + "<![CDATA[unknown]]></multikey>")) {
            var result = read(body);
            check(result.importedAssignments() == 0 && result.macros().isEmpty() && ProfileImportTest.action(result, 0, "G0") == null,
                    "partially imported unrepresentable events: " + body);
            var command = result.commands().get(0);
            check("unsupported".equals(command.getProperty("action")) && command.containsKey("unsupported")
                    && command.getProperty("source.xml").contains("Coverage") && result.warnings().get(0).contains("left unassigned"),
                    "rejection lost source/warning: " + body);
        }
        String chord = "<keystroke><modifier value='RCTRL'/><modifier value='LSHIFT'/><key value='F24'/></keystroke>";
        var ordered = read(chord);
        check("c,97,42,194".equals(ProfileImportTest.action(ordered, 0, "G0")), "modifier order/location changed");
        for (String mode : List.of("pressed", "toggle")) {
            var result = ProfileImportTest.read(ProfileImportTest.export("<macro guid='key' repeatmode='" + mode
                    + "' repeatdelay='60000'>" + chord + "</macro>", ProfileImportTest.assignment("G1", 1, "key", false)));
            var command = result.commands().get(0);
            check(mode.equals(command.getProperty("repeatmode")) && "60000".equals(command.getProperty("repeatdelay"))
                    && "kd.97,kd.42,kd.194,ku.194,ku.42,ku.97".equals(command.getProperty("sequence")),
                    "extended repeating chord lost settings/order");
        }
        var mixed = read("<multikey><key value='RCTRL' direction='down'/><mousebutton button='left' direction='down'/>"
                + "<delay milliseconds='80'/><mousebutton button='right' direction='down'/><mousebutton button='left' direction='up'/>"
                + "<key value='RCTRL' direction='up'/><mousebutton button='right' direction='up'/></multikey>");
        check(mixed.importedAssignments() == 1 && "kd.97,kd.272,d.80,kd.273,ku.272,ku.97,ku.273"
                .equals(mixed.macros().get(0).getProperty("sequence")), "mixed keyboard/mouse events or timing were changed");
        CommandEditor.validateSequence(mixed.macros().get(0).getProperty("sequence"));
        System.out.println("Extended key/location coverage and faithful macro rejection tests passed.");
    }
}
