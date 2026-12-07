package com.booker.g13;

import java.nio.file.Path;
import java.util.*;

final class ProfileTextEdgeTest {
    private static LogitechProfileImporter.Result read(String body) throws Exception {
        return ProfileImportTest.read(ProfileImportTest.export("<macro guid='text' name='Text edge case'>" + body + "</macro>",
                ProfileImportTest.assignment("G1", 1, "text", false)));
    }
    private static void check(boolean value, String message) { ProfileImportTest.check(value, message); }
    static void run(Path root) throws Exception {
        String normalized = "kd.30,ku.30,d.5,kd.28,ku.28,d.5,kd.48,ku.48,d.5,kd.28,ku.28,d.5,kd.46,ku.46,d.5,kd.28,ku.28";
        check(normalized.equals(TextMacroCodec.sequence("a\r\nb\rc\n", 5)), "Windows line endings generated duplicate Enter/delay events");
        check("kd.57,ku.57,kd.15,ku.15,kd.57,ku.57".equals(TextMacroCodec.sequence(" \t ", 0)), "whitespace was trimmed or delayed");
        StringBuilder printable = new StringBuilder(); for (char c = 32; c <= 126; c++) printable.append(c);
        String all = TextMacroCodec.sequence(printable.toString(), 0);
        CommandEditor.validateSequence(all);
        check(Arrays.stream(all.split(",")).filter(token -> token.startsWith("kd.") && !token.equals("kd.42")).count() == 95,
                "printable US-keyboard character coverage incomplete");
        check(TextMacroCodec.sequence("a".repeat(4096), 0).split(",").length == 8192, "maximum text length changed");
        for (String invalid : List.of("a".repeat(4097), "\u2603", "\uD83D\uDE00", "\u0001", "\u007f")) {
            boolean rejected = false;
            try { TextMacroCodec.sequence(invalid, 0); } catch (IllegalArgumentException expected) {
                rejected = true;
                if (invalid.equals("\uD83D\uDE00")) check(expected.getMessage().contains("U+1F600"), "Unicode warning split a surrogate pair");
            }
            check(rejected, "unsupported text accepted");
        }
        for (int invalidDelay : new int[]{-1, 60001}) {
            boolean rejected = false;
            try { TextMacroCodec.sequence("a", invalidDelay); } catch (IllegalArgumentException expected) { rejected = true; }
            check(rejected, "invalid character delay accepted");
        }
        check("kd.30,ku.30,d.60000,kd.48,ku.48".equals(TextMacroCodec.sequence("ab", 60000)), "maximum delay/trailing-delay semantics changed");
        var result = read("<textblock><text playback='normal' hasdelay='true' delay='5'>a&#13;&#10;b&#13;c&#10;</text></textblock>");
        var command = result.commands().get(0);
        check(result.importedAssignments() == 1 && normalized.equals(command.getProperty("sequence"))
                && "a\r\nb\rc\n".equals(command.getProperty("text")), "text import lost original content or logical newlines");
        ProfileStore store = new ProfileStore(root); var saved = store.save(result);
        var loaded = CommandStore.load(store.directory(saved)).stream().filter(c -> "text".equals(c.getProperty("source.guid"))).findFirst().orElseThrow();
        check("a\r\nb\rc\n".equals(loaded.getProperty("text")) && normalized.equals(loaded.getProperty("sequence")), "text storage changed content");
        javax.swing.SwingUtilities.invokeAndWait(() -> {
            var edited = CommandEditor.build(loaded).commit().get();
            check(normalized.equals(edited.getProperty("sequence")), "text editor reintroduced doubled newlines");
        });
        for (String attributes : List.of("", "hasdelay='false' delay='not-used'")) {
            var noDelay = read("<textblock><text " + attributes + ">ab</text></textblock>");
            check(noDelay.importedAssignments() == 1 && "kd.30,ku.30,kd.48,ku.48".equals(noDelay.commands().get(0).getProperty("sequence")),
                    "absent/disabled delay incorrectly applied");
        }
        for (String body : List.of("<textblock><text playback='unsupported'>hello</text></textblock>",
                "<textblock><text hasdelay='maybe'>hello</text></textblock>",
                "<textblock><text hasdelay='true' delay='60001'>hello</text></textblock>",
                "<textblock><text hasdelay='true'>hello</text></textblock>",
                "<textblock><text>\uD83D\uDE00</text></textblock>", "<textblock><text/></textblock>",
                "<textblock><text>hello</text><unknown/></textblock>",
                "<textblock><text>hello<unknown/></text></textblock>",
                "<textblock><text speed='unverified'>hello</text></textblock>",
                "<textblock>unknown<text>hello</text></textblock>")) {
            var bad = read(body);
            check(bad.importedAssignments() == 0 && bad.macros().isEmpty() && bad.commands().get(0).containsKey("unsupported")
                    && bad.commands().get(0).getProperty("source.xml").contains("Text edge case")
                    && bad.warnings().get(0).contains("left unassigned"), "text was partially/silently converted: " + body);
        }
        System.out.println("Text line endings, whitespace, punctuation, Unicode, delay and editor round-trip tests passed.");
    }
}
