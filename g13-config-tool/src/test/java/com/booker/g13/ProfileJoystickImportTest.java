package com.booker.g13;

import java.util.List;

final class ProfileJoystickImportTest {
    static void run() throws Exception {
        String joystick = "<macro guid='stick'><joystick xmlns='http://www.logitech.com/Cassandra/2010.1/Macros/Joystick'/></macro>";
        String thumb = "<macro guid='thumb'><keystroke><key value='W'/></keystroke></macro>";
        var result = ProfileImportTest.read(ProfileImportTest.export(joystick + thumb,
                ProfileImportTest.assignment("G26", 1, "stick", false) + ProfileImportTest.assignment("G27", 1, "stick", false)
                + ProfileImportTest.assignment("G28", 1, "stick", false) + ProfileImportTest.assignment("G29", 1, "stick", false)
                + ProfileImportTest.assignment("G25", 1, "stick", false) + ProfileImportTest.assignment("G23", 1, "thumb", false)
                + ProfileImportTest.assignment("G24", 2, "thumb", false)));
        ProfileImportTest.check(result.importedAssignments() == 7 && "absolute".equals(result.banks()[0].getProperty("stick"))
                && result.banks()[1].getProperty("stick") == null, "joystick mode leaked between banks");
        ProfileImportTest.check("joystick".equals(ProfileImportTest.action(result, 0, "G35"))
                && "p,k.17".equals(ProfileImportTest.action(result, 0, "G33"))
                && "p,k.17".equals(ProfileImportTest.action(result, 1, "G34")), "joystick import overwrote thumb controls");
        for (String action : List.of("<joystick deadzone='10'/>", "<joystick mode='relative'/>",
                "<joystick><calibration/></joystick>", "<joystick>unverified</joystick>")) {
            var bad = ProfileImportTest.read(ProfileImportTest.export("<macro guid='stick'>" + action + "</macro>",
                    ProfileImportTest.assignment("G26", 1, "stick", false)));
            ProfileImportTest.check(bad.importedAssignments() == 0 && bad.banks()[0].getProperty("stick") == null
                    && bad.warnings().get(0).contains("unsupported joystick")
                    && bad.commands().get(0).getProperty("source.xml").contains("joystick"), "joystick settings were silently discarded");
        }
        var wrongControl = ProfileImportTest.read(ProfileImportTest.export(joystick, ProfileImportTest.assignment("G1", 1, "stick", false)));
        ProfileImportTest.check(wrongControl.importedAssignments() == 0 && wrongControl.warnings().get(0).contains("requires the stick"),
                "joystick accepted on an unrelated button");
        System.out.println("Joystick per-bank import, thumb preservation and unsupported-setting warning tests passed.");
    }
}
