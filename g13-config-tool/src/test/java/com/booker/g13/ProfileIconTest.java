package com.booker.g13;

import static com.booker.g13.ProfileImportTest.check;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;
import javax.swing.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

final class ProfileIconTest {
    static void run(Path root) throws Exception {
        var image = new BufferedImage(12, 12, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(6, 6, 0xff00ff00);
        var png = new ByteArrayOutputStream();
        ImageIO.write(image, "png", png);
        Path data = Files.createDirectories(root.resolve("data"));
        Path apps = Files.createDirectories(data.resolve("applications"));
        Path icons = Files.createDirectories(data.resolve("icons/hicolor/128x128/apps"));
        Files.write(icons.resolve("steam_icon_12.png"), png.toByteArray());
        Files.writeString(apps.resolve("steam.desktop"), """
                [Desktop Entry]
                Name=Example Game
                Exec=steam steam://rungameid/12
                Icon=steam_icon_12
                """);
        Path absolute = Files.write(root.resolve("another.png"), png.toByteArray());
        Files.writeString(apps.resolve("other.desktop"), """
                [Desktop Entry]
                Name=Another game
                Exec=wine "/games/Some Game/Example.exe" %%U
                Icon=%s
                [Desktop Action Extra]
                Icon=invalid
                """.formatted(absolute));
        Path cache = Files.createDirectories(data.resolve("Steam/appcache"));
        Path thumb = Files.createDirectories(cache.resolve("librarycache/987"));
        Files.write(thumb.resolve("a".repeat(40) + ".jpg"), png.toByteArray());
        Path shard = Files.createDirectories(cache.resolve("appinfo")).resolve("appinfo_00.vdf");
        var info = ByteBuffer.allocate(256).order(ByteOrder.LITTLE_ENDIAN);
        info.putInt(0, 0x0756442a).putInt(16, 1).putInt(20, 80);
        info.putInt(44, 987).putInt(52, 144);
        info.put(149, (byte) 2).putInt(154, 987).put(163, (byte) 1);
        info.position(168).put("Space: Test".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        Files.write(shard, info.array());
        var search = new IconSearch(List.of(data), root.resolve(".icons"));
        check(search.local("", "S: Test").isEmpty(), "a short subtitle was too broad");
        var cached = search.local("GenericClient.exe", "Space Test");
        check(cached.size() == 1 && cached.get(0).source().equals("Steam cache"), "missing cached library icon");
        check(SteamArtwork.matches("Example", "Example 2016", "Example64")
                && !SteamArtwork.matches("Example", "Example 2016", "OtherGame"), "release year matching");
        var local = search.local("/absent/example.EXE", "Example Game");
        check(local.size() == 2 && local.stream().anyMatch(match -> match.source().equals("Steam")),
                "launcher and Steam alternatives were not both offered");
        check(search.local("/absent/unknown.exe", "Unknown").isEmpty(), "unrelated launcher matched");

        Path game = Files.createDirectories(root.resolve("Steam Game/Binaries/Win64"));
        Path library = Files.createDirectories(root.resolve("steamapps/common/Test folder"));
        Files.writeString(root.resolve("steamapps/appmanifest_12.acf"), "\"installdir\"   \"Test folder\"\n");
        var steam = search.local(library.resolve("binary.exe").toString(), "Unrelated title");
        check(steam.size() == 1 && steam.get(0).source().equals("Steam"), "library did not resolve installed Steam icon");
        Path launcher = Files.writeString(game.getParent().getParent().resolve("Launcher.exe"), "invalid");
        Path selected = game.resolve("Game64.exe");
        Files.write(selected, executable(png.toByteArray()));
        var bitmap = ByteBuffer.allocate(48).order(ByteOrder.LITTLE_ENDIAN);
        bitmap.putInt(40).putInt(1).putInt(2).putShort((short) 1).putShort((short) 32);
        bitmap.putInt(40, 0xffff0000);
        Path sibling = Files.createDirectories(game.getParent().resolve("Win32")).resolve("Game32.EXE");
        Files.write(sibling, executable(bitmap.array()));
        var variants = search.local(selected.toString(), "Game");
        check(variants.size() == 2 && variants.get(0).title().equals("Game64.exe")
                && variants.get(1).image().getRGB(64, 64) == 0xffff0000,
                "embedded PNG and 32-bit DIB icons missing from architecture choices");
        check(search.local(launcher.toString(), "Game").size() == 2, "launcher did not find adjacent builds");
        byte[] broken = executable(bitmap.array());
        ByteBuffer.wrap(broken).order(ByteOrder.LITTLE_ENDIAN).putInt(512 + 84, Integer.MAX_VALUE);
        Files.write(sibling, broken);
        check(search.local(launcher.toString(), "Game").size() == 1, "invalid icon size hid the other match");

        var store = new ProfileStore(root.resolve("config"));
        store.setFindIconsOnUpdate(false);
        check(!store.findIconsOnUpdate(), "explicit opt-out was ignored");
        store.setFindIconsOnUpdate(true);
        check(new ProfileStore(root.resolve("config")).findIconsOnUpdate(), "icon setting was lost");
        checkExistingProfiles(root.resolve("existing"), launcher, search, icons, apps, png.toByteArray());
        checkDialog(store, launcher, sibling, bitmap.array());
        var profile = store.create("Local game");
        profile = store.update(profile, selected.toString(), null);
        check(profile.applications().equals(List.of("Game64.exe")) && store.executableSource(profile).equals(selected.toString()),
                "icon path must survive independently of basename matching");
        check(ProfileStore.executablePath("\"Z:\\games\\game.exe\"").equals("/games/game.exe"), "Wine path conversion");
        profile = store.saveDetails(profile, profile.name(), selected.toString(), variants.get(0).image(), false);
        check(profile.icon() != null, "missing normalized candidate");
        var old = Files.readAllBytes(profile.icon());
        profile = store.update(profile, "changed", null);
        check(java.util.Arrays.equals(old, Files.readAllBytes(profile.icon()))
                && store.executableSource(profile).equals("changed"), "existing icon or executable path was stale");
        profile = store.saveDetails(profile, profile.name(), "changed", variants.get(1).image(), false);
        check(ImageIO.read(profile.icon().toFile()).getRGB(64, 64) == 0xffff0000, "replacement not stored");
        profile = store.saveDetails(profile, profile.name(), "changed", null, true);
        check(profile.icon() == null && !Files.exists(store.directory(profile).resolve("profile-icon.png")), "clear failed");

        var web = new ArrayList<IconSearch.Match>();
        CommonsIcons.search("Game & logo", (uri, limit) -> {
            if (uri.getHost().equals("commons.wikimedia.org")) {
                check(uri.getRawQuery().contains("Game+%26+logo"), "query escaping");
                return """
                        <api><query><pages>
                        <page title="File:First"><imageinfo><ii thumburl="https://upload.wikimedia.org/first"/></imageinfo></page>
                        <page title="File:Skip"><imageinfo><ii thumburl="http://localhost/ignored"/></imageinfo></page>
                        <page title="File:Broken"><imageinfo><ii thumburl="https://upload.wikimedia.org/broken"/></imageinfo></page>
                        <page title="File:Second"><imageinfo><ii thumburl="https://upload.wikimedia.org/second"/></imageinfo></page>
                        </pages></query></api>
                        """.getBytes(java.nio.charset.StandardCharsets.UTF_8);
            }
            check(uri.getHost().equals("upload.wikimedia.org"), "unexpected thumbnail destination");
            return uri.getPath().equals("/broken") ? new byte[0] : png.toByteArray();
        }, web::add);
        check(web.size() == 2 && web.get(1).title().equals("Second"), "online choices missing");
        try {
            ProfileStore.readIcon(new byte[ProfileStore.MAX_ICON_BYTES + 1]);
            throw new AssertionError("oversized icon accepted");
        } catch (IOException expected) { }
        System.out.println("Profile icon discovery and persistence tests passed.");
    }

    private static void checkExistingProfiles(Path root, Path launcher, IconSearch search, Path icons,
                                              Path apps, byte[] png) throws Exception {
        var store = new ProfileStore(root);
        var game = store.update(store.create("Missing fixture"), launcher.toString(), null);
        var empty = store.create("No executable");
        check(store.findIconsOnUpdate(), "existing profiles skipped by default");
        SwingUtilities.invokeAndWait(() -> {
            var sidebar = new ProfileSidebar(store, new ProfileSidebar.Listener() {
                public void selected(ProfileStore.Profile profile) { }
                public boolean profileChangeAllowed() { return true; }
                public void importRequested() { }
                public void themeChanged(boolean dark) { }
                public void error(Exception error) { throw new AssertionError(error); }
            });
            sidebar.refresh(empty);
        });
        for (int i = 0; i < 100 && store.find(game.id()).icon() == null; i++) Thread.sleep(50);
        check(store.find(game.id()).icon() != null, "opening another profile skipped the existing game");
        check(store.find(empty.id()).icon() == null, "automatic lookup ran without an executable");
        var cleared = store.saveDetails(game, game.name(), launcher.toString(), null, true);
        check(!store.needsIcon(cleared), "clear did not survive a reload");
        check(store.fillMissingIcon(game, ProfileStore.readIcon(png)).icon() == null, "late result overwrote clear");
        var other = store.update(store.create("Selected fixture"), launcher.toString(), null);
        var chosen = store.saveDetails(other, other.name(), launcher.toString(), ProfileStore.readIcon(png), false);
        byte[] before = Files.readAllBytes(chosen.icon());
        store.fillMissingIcon(other, new BufferedImage(128, 128, BufferedImage.TYPE_INT_ARGB));
        check(java.util.Arrays.equals(before, Files.readAllBytes(chosen.icon())), "late search overwrote a chosen icon");
        Files.write(icons.resolve("steam_icon_15.png"), png);
        Files.writeString(apps.resolve("alternate.desktop"), """
                [Desktop Entry]
                Name=RuneScape: Dragonwilds
                Exec=steam steam://rungameid/15
                Icon=steam_icon_15
                """);
        check(search.local("RSDragonwilds-Win64-Shipping.exe", "Runescape Dragonwilds").size() == 1,
                "punctuation in a Steam title hid the launcher");
    }

    private static void checkDialog(ProfileStore store, Path launcher, Path sibling, byte[] bitmap) throws Exception {
        var game = store.update(store.create("Launcher fixture"), launcher.toString(), null);
        var committed = new CountDownLatch(1);
        SwingUtilities.invokeAndWait(() -> {
            try {
                var panel = new ProfileDetails(store, game, updated -> committed.countDown());
                ProfileGuiTest.button(panel, "Save details").doClick();
            } catch (IOException error) { throw new AssertionError(error); }
        });
        check(committed.await(10, TimeUnit.SECONDS), "single local icon did not auto-save");
        var current = store.find(game.id());
        check(current.icon() != null, "on-update lookup failed");
        Files.write(sibling, executable(bitmap));
        var ready = new CountDownLatch(1);
        ProfileDetails[] draft = new ProfileDetails[1];
        SwingUtilities.invokeAndWait(() -> {
            try {
                var panel = new ProfileDetails(store, current, updated -> { });
                draft[0] = panel;
                ProfileGuiTest.button(panel, "Find installed icons").doClick();
                var list = ProfileGuiTest.find(panel, JList.class);
                list.getModel().addListDataListener(new javax.swing.event.ListDataListener() {
                    public void intervalAdded(javax.swing.event.ListDataEvent event) { ready.countDown(); }
                    public void intervalRemoved(javax.swing.event.ListDataEvent event) { }
                    public void contentsChanged(javax.swing.event.ListDataEvent event) { }
                });
            } catch (IOException error) { throw new AssertionError(error); }
        });
        check(ready.await(10, TimeUnit.SECONDS), "manual search timed out");
        SwingUtilities.invokeAndWait(() -> {
            var choices = ProfileGuiTest.find(draft[0], JList.class);
            check(choices.getModel().getSize() == 2 && choices.isSelectionEmpty(), "ambiguous choices preselected");
            choices.setSelectedIndex(1);
            ProfileGuiTest.button(draft[0], "Cancel").doClick();
        });
        check(ImageIO.read(current.icon().toFile()).getRGB(64, 64) != 0xffff0000, "cancel overwrote profile icon");
        SwingUtilities.invokeAndWait(() -> {
            try {
                var panel = new ProfileDetails(store, current, updated -> { });
                ProfileGuiTest.button(panel, "Clear icon").doClick();
                ProfileGuiTest.button(panel, "Save details").doClick();
            } catch (IOException error) { throw new AssertionError(error); }
        });
        check(store.find(game.id()).icon() == null, "explicit clear was overridden by automatic search");
    }

    /** Synthetic PE32 with a single type/id/language resource tree. */
    private static byte[] executable(byte[] image) {
        var file = ByteBuffer.allocate(512 + 96 + image.length).order(ByteOrder.LITTLE_ENDIAN);
        file.putShort(0, (short) 0x5a4d).putInt(60, 64);
        file.putInt(64, 0x4550).putShort(70, (short) 1).putShort(84, (short) 224);
        file.putShort(88, (short) 0x10b).putInt(88 + 92, 16).putInt(88 + 112, 4096);
        int section = 88 + 224;
        file.putInt(section + 12, 4096).putInt(section + 16, 96 + image.length).putInt(section + 20, 512);
        for (int offset : List.of(512, 536, 560)) file.putShort(offset + 14, (short) 1);
        file.putInt(528, 3).putInt(532, 0x80000018);
        file.putInt(552, 1).putInt(556, 0x80000030);
        file.putInt(576, 1033).putInt(580, 80);
        file.putInt(592, 4096 + 96).putInt(596, image.length);
        file.position(608).put(image);
        return file.array();
    }
}
