package com.booker.g13;

import java.awt.Point;
import java.awt.event.MouseEvent;
import java.nio.file.Path;
import java.util.Properties;
import javax.swing.SwingUtilities;

/** Renders the real Swing panels using isolated, synthetic profile data. */
public final class CaptureScreenshots {
    public static void main(String[] args) throws Exception {
        Path output = Path.of(args[0]);
        SwingUtilities.invokeAndWait(() -> {
            try {
                UiTheme.initialize();
                ProfileStore store = new ProfileStore(Configs.getRootDir());
                var profile = store.create("Example game");
                profile = store.update(profile, "example-game", null);
                store.setDefault(profile);
                Configs.selectProfile(store.directory(profile));
                Properties binding = Configs.loadBindings(0);
                String[] buttons = {"G7", "G14", "G15", "G16"};
                String[] names = {"Move forward", "Move left", "Move backward", "Move right"};
                int[] codes = {17, 30, 31, 32};
                for (int i = 0; i < buttons.length; i++) {
                    Properties command = new Properties();
                    command.setProperty("id", "movement-" + i); command.setProperty("name", names[i]);
                    command.setProperty("action", "p,k." + codes[i]);
                    CommandStore.save(Configs.getConfigDir(), command);
                    binding.setProperty(buttons[i], "q,movement-" + i);
                }
                Properties macro = new Properties();
                macro.setProperty("id", "greeting");
                macro.setProperty("name", "Greeting");
                macro.setProperty("action", "s");
                macro.setProperty("repeatmode", "none");
                macro.setProperty("type", "text");
                macro.setProperty("text", "Hello, team!\n");
                macro.setProperty("characterDelay", "25");
                macro.setProperty("sequence", TextMacroCodec.sequence("Hello, team!\n", 25));
                CommandStore.save(Configs.getConfigDir(), macro);
                binding.setProperty("G0", "q,greeting");
                Configs.saveBindings(0, binding);

                G13 gui = new G13();
                gui.setSize(1600, 1000);
                gui.addNotify();
                gui.removeNotify();
                ProfileGuiTest.layout(gui);
                ImageMap map = ProfileGuiTest.find(gui, ImageMap.class);
                Point point = map.imagePointToComponent(80, 203);
                map.dispatchEvent(new MouseEvent(map, MouseEvent.MOUSE_CLICKED, 0, 0,
                        point.x, point.y, 1, false, MouseEvent.BUTTON1));
                ProfileGuiTest.render(gui, output.resolve("ConfigTool.png"));
                var editor = CommandEditor.build(macro);
                editor.panel().setSize(720, 660);
                ProfileGuiTest.render(editor.panel(), output.resolve("CommandEditor.png"));

                UiTheme.apply(true);
                SwingUtilities.updateComponentTreeUI(gui);
                ProfileGuiTest.checkbox(gui, "Dark mode").setSelected(true);
                ProfileGuiTest.render(gui, output.resolve("ConfigTool-dark.png"));
                ProfileGuiTest.toggle(gui, "Theatre").doClick();
                ProfileGuiTest.render(gui, output.resolve("ConfigTool-theatre.png"));
            } catch (Exception error) {
                throw new RuntimeException(error);
            }
        });
    }
}
