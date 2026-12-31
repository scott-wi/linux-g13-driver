package com.booker.g13;

import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.Properties;
import java.util.zip.ZipFile;
import javax.swing.SwingUtilities;

final class ForegroundGuiTest {
    static void run(Path output) throws Exception {
        Path root = Files.createTempDirectory(output.toAbsolutePath().getParent(), "g13-foreground-gui-");
        ProfileStore store = new ProfileStore(root);
        ProfileImportTest.check(!store.foregroundSelection(), "missing mode changed running-process default");
        Files.writeString(root.resolve("selection-mode"), "unknown\n");
        ProfileImportTest.check(!store.foregroundSelection(), "unknown mode changed running-process default");
        ProfileSidebar sidebar = new ProfileSidebar(store, new ProfileSidebar.Listener() {
            public void selected(ProfileStore.Profile profile) {}
            public boolean profileChangeAllowed() { return true; }
            public void importRequested() {}
            public void themeChanged(boolean dark) {}
            public void error(Exception error) { throw new AssertionError(error); }
        });
        sidebar.refresh(ProfileStore.DEFAULT);
        sidebar.selectionMode.setSelectedIndex(1);
        ProfileImportTest.check(store.foregroundSelection(), "foreground mode was not persisted");
        var automatic = ProfileGuiTest.checkbox(sidebar, "Automatic profile selection");
        automatic.doClick();
        ProfileImportTest.check(!store.automaticSelectionEnabled() && !sidebar.selectionMode.isEnabled() && store.foregroundSelection(),
                "automatic disable lost selected mode or left selector enabled");
        automatic.doClick(); sidebar.refresh(ProfileStore.DEFAULT);
        ProfileImportTest.check(sidebar.selectionMode.getSelectedIndex() == 1, "refresh lost foreground mode");
        sidebar.setForegroundStatus("locked"); sidebar.setSize(350, 900);
        ProfileGuiTest.render(sidebar, output.resolveSibling("g13-foreground-sidebar-light.png"));
        UiTheme.apply(true); SwingUtilities.updateComponentTreeUI(sidebar);
        ProfileGuiTest.render(sidebar, output.resolveSibling("g13-foreground-sidebar-dark.png"));
        UiTheme.apply(false); sidebar.selectionMode.setSelectedIndex(0);
        ProfileImportTest.check(!store.foregroundSelection(), "running mode was not persisted");

        Path archive = root.resolve("g13-foreground.kwinscript"); ForegroundSetup.exportArchive(archive);
        try (var zip = new ZipFile(archive.toFile())) {
            ProfileImportTest.check(zip.size() == 2 && zip.getEntry("metadata.json") != null
                    && zip.getEntry("contents/code/main.js") != null, "reporter archive layout invalid");
            try (var input = zip.getInputStream(zip.getEntry("contents/code/main.js"));
                 var resource = ForegroundSetup.class.getResourceAsStream("/com/booker/g13/kwin/main.js")) {
                ProfileImportTest.check(java.util.Arrays.equals(input.readAllBytes(), resource.readAllBytes()), "archive did not contain bundled reporter");
            }
            String metadata = new String(zip.getInputStream(zip.getEntry("metadata.json")).readAllBytes(), StandardCharsets.UTF_8);
            ProfileImportTest.check(metadata.contains("g13-foreground") && metadata.contains("KWin/Script"), "reporter metadata missing identity");
        }
        Properties state = new Properties(); state.setProperty("profile", "default"); state.setProperty("layout", "0");
        state.setProperty("foreground", "locked");
        ProfileImportTest.check(DriverState.parse(state).orElseThrow().foregroundStatus().equals("locked"), "lock feedback lost");
        state.setProperty("foreground", "untrusted-status");
        ProfileImportTest.check(DriverState.parse(state).orElseThrow().foregroundStatus().equals("unavailable"), "unknown feedback was displayed");
        System.out.println("Foreground mode persistence, fallback feedback and reporter archive tests passed.");
    }
}
