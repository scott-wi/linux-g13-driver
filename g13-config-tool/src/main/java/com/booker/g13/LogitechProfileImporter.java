package com.booker.g13;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.*;
import org.xml.sax.SAXException;

/** Read-only conversion, independent of Swing and storage for future batch import. */
public final class LogitechProfileImporter {
    private static final String NS = "http://www.logitech.com/Cassandra/2010.7/Profile";
    private static final String DEVICE = "Logitech.Gaming.LeftHandedController";
    public record Result(String name, String sourceGuid, List<String> windowsTargets,
                         Properties[] banks, List<Properties> macros, List<String> warnings,
                         int importedAssignments, List<Properties> commands) {}

    public static Result read(Path source) throws IOException {
        if (Files.size(source) > 4 * 1024 * 1024) throw new IOException("Profile exceeds the 4 MiB limit.");
        try {
            var factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);
            var builder = factory.newDocumentBuilder();
            builder.setErrorHandler(new org.xml.sax.helpers.DefaultHandler() {
                @Override public void fatalError(org.xml.sax.SAXParseException e) throws SAXException { throw e; }
                @Override public void error(org.xml.sax.SAXParseException e) throws SAXException { throw e; }
            });
            Document doc;
            try (var input = Files.newInputStream(source)) { doc = builder.parse(input); }
            Element root = doc.getDocumentElement();
            if (!NS.equals(root.getNamespaceURI()) || !"profiles".equals(root.getLocalName()))
                throw new IOException("This is not a Logitech Gaming Software profile export.");
            var profiles = children(root, "profile");
            if (profiles.size() != 1) throw new IOException("Select an export containing exactly one profile.");
            return convert(profiles.get(0));
        } catch (javax.xml.parsers.ParserConfigurationException | SAXException | IllegalArgumentException e) {
            throw new IOException("Cannot read Logitech XML: " + e.getMessage(), e);
        }
    }

    private static Result convert(Element profile) throws IOException {
        Properties[] banks = new Properties[4];
        for (int i = 0; i < banks.length; i++) {
            banks[i] = new Properties();
            banks[i].setProperty("color", "255,255,255");
            banks[i].setProperty("format", "2");
            banks[i].setProperty("G29", "b,0");
            banks[i].setProperty("G30", "b,1");
            banks[i].setProperty("G31", "b,2");
        }
        ImportWarnings warnings = new ImportWarnings();
        Map<String, String> originalXml = new HashMap<>();
        List<String> targets = new ArrayList<>();
        for (Element target : children(profile, "target")) targets.add(target.getAttribute("path"));
        Map<String, Element> definitions = new LinkedHashMap<>();
        for (Element group : children(profile, "macros")) for (Element macro : children(group, "macro")) {
            if (definitions.put(macro.getAttribute("guid"), macro) != null)
                throw new IOException("Duplicate macro GUID in export.");
        }
        List<Properties> macros = new ArrayList<>();
        Map<String, String> converted = new HashMap<>();
        Set<String> seen = new HashSet<>();
        Map<String, String> accepted = new LinkedHashMap<>();
        int count = 0;
        boolean hasG13 = false;
        for (Element group : children(profile, "assignments")) {
            if (!DEVICE.equals(group.getAttribute("devicecategory"))) continue;
            hasG13 = true;
            for (Element assignment : children(group, "assignment")) {
                if ("true".equals(assignment.getAttribute("backup"))) continue;
                String context = assignment.getAttribute("contextid");
                String state = assignment.getAttribute("shiftstate");
                String label = "M" + state + " " + context;
                String guid = assignment.getAttribute("macroguid");
                Element macro = definitions.get(guid);
                try {
                    int bank = Integer.parseInt(state) - 1;
                    int key = contextKey(context);
                    if (bank < 0 || bank > 2 || key < 0) throw new IllegalArgumentException("unsupported button or bank");
                    if (!seen.add(bank + ":" + key)) throw new IOException("Duplicate active assignment: " + label);
                    if (macro == null) throw new IllegalArgumentException("missing action " + guid);
                    String binding = converted.get(guid);
                    if (binding == null) {
                        binding = convertAction(macro, macros);
                        converted.put(guid, binding);
                    }
                    if (binding.equals("joystick")) {
                        if (key == 35) banks[bank].setProperty("G35", "p,k.289");
                        else if (key >= 36 && key <= 39) banks[bank].setProperty("stick", "absolute");
                        else throw new IllegalArgumentException("joystick action requires the stick or its press button");
                    } else banks[bank].setProperty("G" + key, binding);
                    accepted.put(bank + ":" + key, guid);
                    count++;
                } catch (IllegalArgumentException e) {
                    warnings.add(label + ": " + e.getMessage() + "; left unassigned.",
                            macro == null ? null : () -> originalXml.computeIfAbsent(guid, ignored -> sourceXml(macro)));
                }
            }
        }
        if (!hasG13) throw new IOException("This export contains no G13 assignments.");
        for (Element light : children(profile, "backlight")) {
            if (!(DEVICE + ".G13").equals(light.getAttribute("devicemodel"))) continue;
            for (Element mode : children(light, "mode")) {
                try {
                    int bank = Integer.parseInt(mode.getAttribute("shiftstate")) - 1;
                    String color = mode.getAttribute("color");
                    if (bank < 0 || bank > 2 || !color.matches("#[0-9a-fA-F]{6}")) throw new IllegalArgumentException();
                    int rgb = Integer.parseInt(color.substring(1), 16);
                    banks[bank].setProperty("color", (rgb >> 16) + "," + ((rgb >> 8) & 255) + "," + (rgb & 255));
                } catch (IllegalArgumentException e) { warnings.add("Invalid bank backlight; using white."); }
            }
        }
        for (Element script : children(profile, "script")) if (!script.getTextContent().isBlank()) {
            warnings.add("Lua scripts are not imported or executed."); break;
        }
        warnings.add("Only explicit active G13 assignments are imported. Missing assignments remain unassigned; M1–M3 switch layouts by default.");
        if (!targets.isEmpty()) warnings.add("Windows executable paths are saved for reference; use Choose running application in the profile sidebar for Linux or Wine/Proton programs.");
        List<Properties> commands = new ArrayList<>();
        Map<String, String> commandIds = new HashMap<>();
        for (var definition : definitions.entrySet()) {
            String guid = definition.getKey();
            Element element = definition.getValue();
            String id = UUID.nameUUIDFromBytes(guid.getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
            String binding = converted.get(guid);
            String failure = "";
            if (binding == null) try { binding = convertAction(element, macros); }
            catch (IllegalArgumentException error) { binding = "unsupported"; failure = error.getMessage(); }
            Properties command = CommandStore.fromBinding(id, element.getAttribute("name"), binding, macros);
            command.setProperty("source.guid", guid);
            command.setProperty("source.xml", originalXml.computeIfAbsent(guid, ignored -> sourceXml(element)));
            for (int i = 0; i < element.getAttributes().getLength(); i++) {
                Node attribute = element.getAttributes().item(i);
                command.setProperty("source." + attribute.getNodeName(), attribute.getNodeValue());
            }
            if (!failure.isEmpty()) command.setProperty("unsupported", failure);
            commands.add(command);
            commandIds.put(guid, id);
        }
        for (var assignment : accepted.entrySet()) {
            String[] parts = assignment.getKey().split(":");
            banks[Integer.parseInt(parts[0])].setProperty("G" + parts[1], "q," + commandIds.get(assignment.getValue()));
        }
        for (int layout = 0; layout < 3; layout++) {
            String binding = "b," + layout;
            String id = "layout-" + layout;
            commands.add(CommandStore.fromBinding(id, "Switch to M" + (layout + 1), binding, macros));
            for (Properties bank : banks) {
                if (binding.equals(bank.getProperty("G" + (29 + layout)))) bank.setProperty("G" + (29 + layout), "q," + id);
            }
        }
        for (Properties bank : banks) bank.setProperty("format", "3");
        String name = profile.getAttribute("name").strip();
        return new Result(name.isEmpty() ? "Imported profile" : name, profile.getAttribute("guid"),
                List.copyOf(targets), banks, List.copyOf(macros), warnings.messages(), count, List.copyOf(commands));
    }

    // LGS G23/G24/G25 are thumb buttons/press; G26..29 run clockwise from up.
    static int contextKey(String context) {
        if (!context.matches("G(?:[1-9]|[12][0-9])")) return -1;
        int n = Integer.parseInt(context.substring(1));
        if (n <= 22) return n - 1;
        return switch (n) { case 23 -> 33; case 24 -> 34; case 25 -> 35;
            case 26 -> 36; case 27 -> 38; case 28 -> 39; case 29 -> 37; default -> -1; };
    }

    private static String convertAction(Element macro, List<Properties> macros) {
        List<Element> actions = children(macro, null);
        if (actions.size() != 1) throw new IllegalArgumentException("unsupported action structure");
        Element action = actions.get(0);
        String type = action.getLocalName();
        String repeat = macro.getAttribute("repeatmode");
        if (!repeat.isEmpty() && !repeat.equals("none") && !repeat.equals("pressed") && !repeat.equals("toggle"))
            throw new IllegalArgumentException("unsupported repeat mode: " + repeat);
        if (type.equals("keystroke")) {
            requireAttributes(action, Set.of());
            requireElementContent(action);
            for (Element child : children(action, null)) {
                if (!Set.of("key", "modifier").contains(child.getLocalName()))
                    throw new IllegalArgumentException("unsupported keystroke event: " + child.getLocalName());
                requireLeaf(child, Set.of("value"));
            }
            List<Element> keys = children(action, "key");
            if (keys.size() != 1) throw new IllegalArgumentException("invalid keystroke");
            List<Integer> codes = new ArrayList<>();
            for (Element modifier : children(action, "modifier")) {
                int code = keyCode(modifier.getAttribute("value"));
                if (!Set.of(29, 97, 42, 54, 56, 100, 125, 126).contains(code))
                    throw new IllegalArgumentException("invalid Windows modifier: " + modifier.getAttribute("value"));
                codes.add(code);
            }
            codes.add(keyCode(keys.get(0).getAttribute("value")));
            if (new HashSet<>(codes).size() != codes.size()) throw new IllegalArgumentException("duplicate keystroke key/modifier");
            if (repeat.equals("pressed") || repeat.equals("toggle")) {
                List<String> sequence = new ArrayList<>();
                for (int code : codes) sequence.add("kd." + code);
                for (int i = codes.size() - 1; i >= 0; i--) sequence.add("ku." + codes.get(i));
                return sequenceMacro(macro, macros, String.join(",", sequence));
            }
            if (codes.size() == 1) return "p,k." + codes.get(0);
            return "c," + String.join(",", codes.stream().map(String::valueOf).toList());
        }
        if (Set.of("mousefunction", "media", "hotkeys", "function").contains(type)) {
            List<Element> tasks = children(action, null);
            if (tasks.size() != 1 || !"do".equals(tasks.get(0).getLocalName())
                    || !children(tasks.get(0), null).isEmpty())
                throw new IllegalArgumentException("invalid " + type);
            String task = tasks.get(0).getAttribute("task").toLowerCase(Locale.ROOT);
            if (type.equals("mousefunction")) {
                String sequence = switch (task) {
                    case "scrollup" -> "wv.1"; case "scrolldown" -> "wv.-1";
                    case "scrollright" -> "wh.1"; case "scrollleft" -> "wh.-1";
                    case "doubleclick" -> "kd.272,ku.272,d.50,kd.272,ku.272";
                    default -> null;
                };
                if (sequence != null) return sequenceMacro(macro, macros, sequence);
            }
            String binding = taskBinding(type, task);
            if (type.equals("function") && (repeat.equals("pressed") || repeat.equals("toggle")))
                throw new IllegalArgumentException("function actions cannot repeat");
            if (repeat.equals("pressed") || repeat.equals("toggle")) {
                List<String> sequence = new ArrayList<>();
                String keys = binding.startsWith("p,k.") ? binding.substring(4) : binding.substring(2);
                String[] codes = keys.split(",");
                for (String code : codes) sequence.add("kd." + code);
                for (int i = codes.length - 1; i >= 0; i--) sequence.add("ku." + codes[i]);
                return sequenceMacro(macro, macros, String.join(",", sequence));
            }
            return binding;
        }
        if (type.equals("joystick")) {
            if (repeat.equals("pressed") || repeat.equals("toggle")) throw new IllegalArgumentException("joystick actions cannot repeat");
            return "joystick";
        }
        if (type.equals("textblock")) return convertText(action, macro, macros);
        if (!type.equals("multikey")) throw new IllegalArgumentException("unsupported action: " + type);
        requireAttributes(action, Set.of());
        requireElementContent(action);
        List<String> sequence = new ArrayList<>();
        Set<Integer> held = new HashSet<>();
        for (Element event : children(action, null)) {
            switch (event.getLocalName()) {
                case "key", "mousebutton" -> {
                    boolean keyboard = event.getLocalName().equals("key");
                    requireLeaf(event, keyboard ? Set.of("value", "direction") : Set.of("button", "direction"));
                    int code = keyboard ? keyCode(event.getAttribute("value")) : switch (event.getAttribute("button")) {
                        case "left" -> 272;
                        case "right" -> 273;
                        default -> throw new IllegalArgumentException("unsupported macro mouse button: " + event.getAttribute("button"));
                    };
                    String direction = event.getAttribute("direction");
                    if (direction.equals("down")) {
                        if (!held.add(code)) throw new IllegalArgumentException("duplicate macro input-down");
                        sequence.add("kd." + code);
                    } else if (direction.equals("up")) {
                        if (!held.remove(code)) throw new IllegalArgumentException("macro input-up without input-down");
                        sequence.add("ku." + code);
                    } else throw new IllegalArgumentException("unknown macro key direction");
                }
                case "delay" -> {
                    requireLeaf(event, Set.of("milliseconds"));
                    sequence.add("d." + delay(event.getAttribute("milliseconds")));
                }
                default -> throw new IllegalArgumentException("unsupported macro event: " + event.getLocalName());
            }
        }
        if (!held.isEmpty() || sequence.isEmpty()) throw new IllegalArgumentException("empty or unbalanced key macro");
        return sequenceMacro(macro, macros, String.join(",", sequence));
    }

    /** Explicit LGS task allowlist; never interpret task names or Windows command strings. */
    private static String taskBinding(String type, String task) {
        String binding = switch (type) {
            case "mousefunction" -> switch (task) {
                case "leftclick" -> "p,k.272"; case "rightclick" -> "p,k.273";
                case "middleclick" -> "p,k.274"; case "back" -> "p,k.275"; case "forward" -> "p,k.276";
                default -> null;
            };
            case "media" -> switch (task) {
                case "nexttrack" -> "p,k.163"; case "previoustrack" -> "p,k.165";
                case "playpause" -> "p,k.164"; case "stop" -> "p,k.166";
                case "mute" -> "p,k.113"; case "volumeup" -> "p,k.115"; case "volumedown" -> "p,k.114";
                default -> null;
            };
            case "hotkeys" -> switch (task) {
                case "copy" -> "c,29,46"; case "paste" -> "c,29,47"; case "cut" -> "c,29,45";
                case "undo" -> "c,29,44"; case "redo" -> "c,29,42,44";
                case "closewindow" -> "c,56,62";
                case "zoomin" -> "c,29,13"; case "zoomout" -> "c,29,12"; case "defaultzoom" -> "c,29,11";
                default -> null;
            };
            case "function" -> switch (task) {
                case "m1" -> "b,0"; case "m2" -> "b,1"; case "m3" -> "b,2";
                case "email" -> "p,k.155"; case "web" -> "p,k.150";
                case "mediaplayer" -> "p,k.226"; case "calculator" -> "p,k.140"; case "mycomputer" -> "p,k.157";
                default -> null;
            };
            default -> null;
        };
        if (binding == null) throw new IllegalArgumentException("unsupported " + type + ": " + task);
        return binding;
    }

    private static String sequenceMacro(Element macro, List<Properties> macros, String sequence) {
        String repeat = macro.getAttribute("repeatmode");
        int repeats = repeat.equals("toggle") ? -1 : repeat.equals("pressed") ? 1 : 0;
        int pause = delay(macro.getAttribute("repeatdelay").isEmpty() ? "0" : macro.getAttribute("repeatdelay"));
        int id = macros.size();
        Properties props = new Properties();
        props.setProperty("id", "" + id);
        props.setProperty("name", macro.getAttribute("name"));
        props.setProperty("sequence", sequence);
        props.setProperty("repeatdelay", "" + pause);
        macros.add(props);
        return "m," + id + "," + repeats;
    }

    private static String convertText(Element action, Element macro, List<Properties> macros) {
        List<Element> entries = children(action, "text");
        if (entries.size() != 1 || !children(entries.get(0), null).isEmpty())
            throw new IllegalArgumentException("invalid text block");
        Element entry = entries.get(0);
        if (!entry.getAttribute("playback").isEmpty() && !entry.getAttribute("playback").equals("normal"))
            throw new IllegalArgumentException("unsupported text playback mode");
        int delay = "true".equals(entry.getAttribute("hasdelay")) ? delay(entry.getAttribute("delay")) : 0;
        String text = entry.getTextContent();
        String sequence = TextMacroCodec.sequence(text, delay);
        if (sequence.isEmpty()) throw new IllegalArgumentException("empty text block");
        String binding = sequenceMacro(macro, macros, sequence);
        Properties props = macros.get(macros.size() - 1);
        props.setProperty("type", "text");
        props.setProperty("text", text);
        props.setProperty("characterDelay", Integer.toString(delay));
        return binding;
    }

    private static String sourceXml(Element element) {
        try {
            var transformer = javax.xml.transform.TransformerFactory.newInstance().newTransformer();
            transformer.setOutputProperty(javax.xml.transform.OutputKeys.OMIT_XML_DECLARATION, "yes");
            var output = new java.io.StringWriter();
            transformer.transform(new javax.xml.transform.dom.DOMSource(element), new javax.xml.transform.stream.StreamResult(output));
            return output.toString();
        } catch (javax.xml.transform.TransformerException error) { throw new IllegalArgumentException("Cannot preserve command XML", error); }
    }

    private static int delay(String value) {
        int delay = Integer.parseInt(value);
        if (delay < 0 || delay > 60000) throw new IllegalArgumentException("delay outside 0–60000 ms");
        return delay;
    }

    private static void requireLeaf(Element element, Set<String> attributes) {
        requireAttributes(element, attributes);
        if (!children(element, null).isEmpty() || !element.getTextContent().isBlank())
            throw new IllegalArgumentException("unsupported content in " + element.getLocalName());
    }

    private static void requireElementContent(Element element) {
        for (Node node = element.getFirstChild(); node != null; node = node.getNextSibling())
            if ((node.getNodeType() == Node.TEXT_NODE || node.getNodeType() == Node.CDATA_SECTION_NODE)
                    && !node.getTextContent().isBlank())
                throw new IllegalArgumentException("unsupported text content in " + element.getLocalName());
    }

    private static void requireAttributes(Element element, Set<String> allowed) {
        for (int i = 0; i < element.getAttributes().getLength(); i++) {
            Node attribute = element.getAttributes().item(i);
            if (!XMLConstants.XMLNS_ATTRIBUTE_NS_URI.equals(attribute.getNamespaceURI())
                    && !allowed.contains(attribute.getNodeName()))
                throw new IllegalArgumentException("unsupported " + element.getLocalName() + " attribute: " + attribute.getNodeName());
        }
    }

    private static List<Element> children(Element parent, String name) {
        List<Element> result = new ArrayList<>();
        for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling())
            if (n instanceof Element e && (name == null || name.equals(e.getLocalName()))) result.add(e);
        return result;
    }

    private static final Map<String, Integer> KEYS = new HashMap<>();
    static {
        String[] rows = {"Q W E R T Y U I O P", "A S D F G H J K L", "Z X C V B N M"};
        int[] starts = {16, 30, 44};
        for (int r = 0; r < rows.length; r++) {
            String[] row = rows[r].split(" ");
            for (int i = 0; i < row.length; i++) KEYS.put(row[i], starts[r] + i);
        }
        for (int i = 1; i <= 9; i++) KEYS.put("" + i, i + 1);
        KEYS.put("0", 11);
        for (int i = 1; i <= 10; i++) KEYS.put("F" + i, 58 + i);
        for (int i = 13; i <= 24; i++) KEYS.put("F" + i, 170 + i);
        String[] names = {"ESCAPE","MINUS","EQUAL","BACKSPACE","TAB","LBRACKET","RBRACKET","ENTER","LCTRL","SEMICOLON","QUOTE","TILDE","LSHIFT","BACKSLASH","COMMA","PERIOD","SLASH","RSHIFT","NUMMULTIPLY","LALT","SPACEBAR","CAPSLOCK","NUMLOCK","SCROLLLOCK","NUM7","NUM8","NUM9","NUMMINUS","NUM4","NUM5","NUM6","NUMPLUS","NUM1","NUM2","NUM3","NUM0","NUMPERIOD","F11","F12","NUMENTER","RCTRL","NUMDIVIDE","PRINTSCREEN","RALT","HOME","UP","PAGEUP","LEFT","RIGHT","END","DOWN","PAGEDOWN","INSERT","DELETE","PAUSE","LGUI","RGUI","APPLICATION"};
        int[] values = {1,12,13,14,15,26,27,28,29,39,40,41,42,43,51,52,53,54,55,56,57,58,69,70,71,72,73,74,75,76,77,78,79,80,81,82,83,87,88,96,97,98,99,100,102,103,104,105,106,107,108,109,110,111,119,125,126,127};
        for (int i = 0; i < names.length; i++) KEYS.put(names[i], values[i]);
        // Verified LGS export spellings; keep the earlier aliases for compatibility.
        KEYS.put("APPKEY", 127); KEYS.put("NUMSLASH", 98); KEYS.put("NUMSTAR", 55);
        KEYS.put("VOLUME_MUTE", 113);
        KEYS.put("MEDIA_NEXT_TRACK", 163); KEYS.put("MEDIA_PLAY_PAUSE", 164);
        KEYS.put("MEDIA_PREV_TRACK", 165); KEYS.put("MEDIA_STOP", 166);
    }
    private static int keyCode(String token) {
        Integer code = KEYS.get(token);
        if (code == null) throw new IllegalArgumentException("unknown Windows key: " + token);
        return code;
    }
}
