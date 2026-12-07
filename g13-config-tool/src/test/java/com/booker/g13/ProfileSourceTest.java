package com.booker.g13;

import java.nio.file.*;
import javax.xml.parsers.DocumentBuilderFactory;

/** Synthetic source stays inert and independent from editable effective mappings. */
final class ProfileSourceTest {
    static void run(Path temp) throws Exception {
        Files.createDirectories(temp);
        Path input = temp.resolve("export.xml");
        String script = "function OnEvent(event, arg)\n  os.execute(\"touch /NEVER-EXECUTE\")\nend";
        String xml = """
                <profiles xmlns="http://www.logitech.com/Cassandra/2010.7/Profile">
                  <profile name="Source reference" guid="source-test" custom="retained">
                    <script language="Lua"><![CDATA[%s]]></script>
                    <macros><macro guid="key"><keystroke><key value="W"/></keystroke></macro></macros>
                    <assignments devicecategory="Logitech.Gaming.LeftHandedController">
                      <assignment contextid="G1" shiftstate="1" macroguid="key"/>
                      <assignment contextid="G2" shiftstate="2" macroguid="key" backup="true"/>
                      <assignment contextid="G3" shiftstate="3" macroguid="" original="true"/>
                    </assignments>
                    <unknown-setting value="retain me"/>
                  </profile>
                </profiles>
                """.formatted(script);
        Files.writeString(input, xml);
        var result = LogitechProfileImporter.read(input);
        var parser = DocumentBuilderFactory.newInstance(); parser.setNamespaceAware(true);
        var doc = parser.newDocumentBuilder().parse(new java.io.ByteArrayInputStream(
                result.sourceProfileXml().getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        var profile = doc.getDocumentElement();
        ProfileImportTest.check(profile.getLocalName().equals("profile")
                && profile.getAttribute("custom").equals("retained"), "profile source/attributes lost");
        ProfileImportTest.check(doc.getElementsByTagNameNS("*", "script").item(0).getTextContent().equals(script), "Lua source changed");
        ProfileImportTest.check(doc.getElementsByTagNameNS("*", "assignment").getLength() == 3
                && doc.getElementsByTagNameNS("*", "unknown-setting").getLength() == 1, "assignment/settings source lost");
        ProfileImportTest.check(result.importedAssignments() == 1 && !result.banks()[1].containsKey("G1")
                && !result.banks()[2].containsKey("G2"), "reference data became active");
        ProfileImportTest.check(result.warnings().stream().anyMatch(w -> w.contains("source-profile.xml") && w.contains("not executed")), "missing inert-source feedback");
        var store = new ProfileStore(temp.resolve("config"));
        var saved = store.save(result);
        Path retained = store.directory(saved).resolve("source-profile.xml");
        ProfileImportTest.check(Files.readString(retained).equals(result.sourceProfileXml()), "saved source changed");
        Files.delete(input);
        var copy = store.copy(saved, "Independent source copy");
        Path copied = store.directory(copy).resolve("source-profile.xml");
        ProfileImportTest.check(Files.mismatch(retained, copied) == -1, "copy lost original reference");
        Files.writeString(copied, "changed copy"); store.delete(copy);
        ProfileImportTest.check(Files.readString(retained).equals(result.sourceProfileXml()), "copy edit altered source");
        var legacy = new LogitechProfileImporter.Result(result.name(), result.sourceGuid(), result.windowsTargets(),
                result.banks(), result.macros(), result.warnings(), result.importedAssignments(), result.commands());
        ProfileImportTest.check(!Files.exists(store.directory(store.save(legacy)).resolve("source-profile.xml")), "legacy caller gained fabricated source");
        System.out.println("Inert profile source, Lua, backup/omission and copy preservation tests passed.");
    }
}
