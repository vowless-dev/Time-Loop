package com.vltno.timeloop.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/** Displays the state received from the server and executes "/loop" commands. */
public class LoopScreen extends Screen {
    private enum Tab { LOOP, SETTINGS, PLAYERS }

    private static final int GAP = 4, HEIGHT = 20, ROW = HEIGHT + 2, TOP = 36;
    private static final int REFRESH_TICKS = 10, RESPONSE_TIMEOUT_TICKS = 60;
    private static final String[] LOOP_TYPES = {"duration", "time_of_day", "sleep", "death", "manual"};
    private static final String[] PLAY_DISTANCES = {"everywhere", "near_players"};
    private static final String[] MAX_LOOPS_TYPES = {"disabled", "stop_loop", "keep_newest", "keep_newest_delete"};
    private static final String[] REWIND_TYPES = {"none", "start_position", "join_position", "spawn_position", "checkpoint"};
    private static final String[] SKIN_TYPES = {"skin_from_name", "skin_from_mineskin", "skin_from_file"};

    private static final Map<String, String> NAMES = Map.ofEntries(
            Map.entry("duration", "After a time"), Map.entry("time_of_day", "At a time of day"), Map.entry("sleep", "After sleeping"), Map.entry("death", "After dying"), Map.entry("manual", "Only with skip"),
            Map.entry("disabled", "No limit"), Map.entry("stop_loop", "Stop after"), Map.entry("keep_newest", "Keep newest"), Map.entry("keep_newest_delete", "Keep newest, delete old"),
            Map.entry("none", "Nowhere"), Map.entry("start_position", "Loop start"), Map.entry("join_position", "Join position"), Map.entry("spawn_position", "World spawn"), Map.entry("checkpoint", "Checkpoint"),
            Map.entry("skin_from_name", "Player"), Map.entry("skin_from_mineskin", "MineSkin URL"), Map.entry("skin_from_file", "File"),
            Map.entry("trackItems", "Loop items"), Map.entry("trackInventory", "Reset inventory"), Map.entry("trackTimeOfDay", "Reset time of day"), Map.entry("trackChat", "Loop chat"),
            Map.entry("hurtLoopedPlayers", "Hurt looped players"), Map.entry("showLoopInfo", "Show loop bar"), Map.entry("displayTimeInTicks", "Time in ticks"),
            Map.entry("trackBlocks", "Loop blocks"), Map.entry("waitForAllDeaths", "Wait for all deaths"), Map.entry("showLoopNumbers", "Show loop numbers"),
            Map.entry("trackVoice", "Loop voice"), Map.entry("togglePlayerVoiceIcon", "Voice icon"), Map.entry("voiceInteraction", "Sculk hears voices"),
            Map.entry("killsDropLoot", "Kills drop loot"), Map.entry("everywhere", "Everywhere"), Map.entry("near_players", "Near players"));

    /** Returns false if the server doesn't support it. */
    public static BooleanSupplier stateRequester = () -> false;

    // static, so they are the same after opening the menu again
    private static Tab tab = Tab.LOOP;
    private static @Nullable JsonObject state = null;
    private static @Nullable String selectedPlayer = null;

    private final Map<String, String> fieldValues = new HashMap<>(), choices = new HashMap<>();
    private @Nullable StringWidget statusLabel = null, messageLabel = null;
    private @Nullable Object builtFor = null;
    private Component message = Component.empty();
    private int ticks = 0, page = 0;

    public LoopScreen() {
        super(Component.literal("Time Loop"));
        state = null;
    }

    public static void onState(String json) {
        state = new JsonParser().parse(json).getAsJsonObject();
        // the server asks after "/loop reset" was typed
        if (state.has("askReset") && state.remove("askReset").getAsBoolean()) Minecraft.getInstance().gui.setScreen(new ResetScreen(Minecraft.getInstance().gui.screen()));
        if (Minecraft.getInstance().gui.screen() instanceof LoopScreen screen) screen.onStateReceived();
    }

    /** Displays command output, as chat isn't readable behind the menu. */
    public void onMessage(Component component) {
        message = component;
        if (messageLabel != null) setText(messageLabel, message);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void added() {
        super.added();
        stateRequester.getAsBoolean();
    }

    @Override
    public void tick() {
        super.tick();
        if (++ticks % REFRESH_TICKS == 0) stateRequester.getAsBoolean();
        updateStatus();
    }

    private void onStateReceived() {
        if (!Objects.equals(builtFor, getLayoutKey())) rebuildWidgets();
        else updateStatus();
    }

    /** Widgets are only created again when it changes, because it interrupts typing. */
    private Object getLayoutKey() {
        if (state == null) return tab;
        JsonObject key = new JsonObject();
        state.entrySet().forEach(entry -> {
            if (!entry.getKey().equals("ticksLeft")) key.add(entry.getKey(), entry.getValue());
        });
        return List.of(tab, key);
    }

    private void command(String command) {
        if (minecraft.getConnection() == null) return;
        onMessage(Component.empty());
        minecraft.getConnection().sendCommand("loop " + command);
        ticks = REFRESH_TICKS - 3; // refresh soon
    }

    @Override
    protected void init() {
        builtFor = getLayoutKey();
        int left = left(), tabWidth = (panelWidth() - 2 * GAP) / 3;

        for (Tab t : Tab.values()) {
            String name = t.name().charAt(0) + t.name().substring(1).toLowerCase(Locale.ROOT);
            addButton(name, null, left + t.ordinal() * (tabWidth + GAP), 8, tabWidth, () -> {
                tab = t;
                message = Component.empty();
                rebuildWidgets();
            }).active = t != tab;
        }

        messageLabel = addLabel(left, height - 40, panelWidth());
        setText(messageLabel, message);
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> onClose()).bounds(width / 2 - 50, height - 26, 100, HEIGHT).build());

        statusLabel = state == null || tab == Tab.LOOP ? addLabel(left, TOP, panelWidth()) : null;
        if (state != null) {
            switch (tab) {
                case LOOP -> initLoopTab();
                case SETTINGS -> initSettingsTab();
                case PLAYERS -> initPlayersTab();
            }
        }
        updateStatus();
    }

    private void initLoopTab() {
        boolean looping = state.get("looping").getAsBoolean();
        int left = left(), third = (panelWidth() - 2 * GAP) / 3, y = TOP + 18;

        addButton(looping ? "Stop" : "Start", null, left, y, third, () -> command(looping ? "stop" : "start"));
        addButton("Skip", "Restarts the loop now", left + third + GAP, y, third, () -> command("skip")).active = looping;
        addButton("Reset", "Removes all looped players", left + 2 * (third + GAP), y, third, () -> minecraft.gui.setScreen(new ResetScreen(this)));

        y += ROW + 10;
        String type = choices.getOrDefault("loopType", state.get("loopType").getAsString());
        addChoice("Loop", "loopType", LOOP_TYPES, type, y);
        String current = type.equals("time_of_day") ? state.get("timeOfDay").getAsString() : formatDuration(state.get("loopLength").getAsInt());
        boolean hasValue = type.equals("duration") || type.equals("time_of_day");
        addValue("loopType." + type, type.equals("time_of_day") ? "0 to 24000" : "30s, 5m, 1h", hasValue ? current : null, y,
                value -> command("settings loopType " + type + (hasValue ? " " + value : "")));

        y += ROW;
        String maxType = choices.getOrDefault("maxLoops", state.get("maxLoopsType").getAsString());
        addChoice("Limit", "maxLoops", MAX_LOOPS_TYPES, maxType, y);
        boolean limited = !maxType.equals("disabled");
        int maxLoops = state.get("maxLoops").getAsInt();
        addValue("maxLoops", "Number of loops", limited ? String.valueOf(maxLoops > 0 ? maxLoops : 10) : null, y,
                value -> command("settings maxLoops " + maxType + (limited ? " " + value : "")));

        y += ROW;
        int distance = state.has("playDistance") ? state.get("playDistance").getAsInt() : 0;
        String where = choices.getOrDefault("playDistance", distance > 0 ? "near_players" : "everywhere");
        addChoice("Play loops", "playDistance", PLAY_DISTANCES, where, y);
        boolean near = where.equals("near_players");
        addValue("playDistance", "Blocks from a player", near ? String.valueOf(distance > 0 ? distance : 64) : null, y,
                value -> command("settings playDistance " + (near ? value : "0")));
    }

    private Button lastButton;

    private void initSettingsTab() {
        int half = (panelWidth() - GAP) / 2, i = 1;
        String rewind = state.get("rewindType").getAsString();
        addButton("Teleport to: " + name(rewind), "Where you go when the loop restarts", left(), TOP, half, () -> command("settings rewindType " + next(REWIND_TYPES, rewind)));

        for (String group : new String[] {"toggles", "voice"}) {
            for (Map.Entry<String, JsonElement> entry : state.getAsJsonObject(group).entrySet()) {
                boolean value = entry.getValue().getAsBoolean();
                addButton(name(entry.getKey()) + ": " + (value ? "ON" : "OFF"), null, left() + (i % 2) * (half + GAP), TOP + (i / 2) * ROW, half,
                        () -> command("settings " + group + " " + entry.getKey() + " " + !value));
                i++;
            }
        }
    }

    private void initPlayersTab() {
        List<JsonObject> players = new ArrayList<>();
        state.getAsJsonArray("players").forEach(player -> players.add(player.getAsJsonObject()));
        int left = left(), half = (panelWidth() - GAP) / 2, right = left + half + GAP;
        if (players.isEmpty()) return;

        int rows = Math.max(1, (height - 48 - TOP - ROW) / ROW), pages = (players.size() + rows - 1) / rows;
        page = Math.min(page, pages - 1);
        if (players.stream().noneMatch(player -> player.get("name").getAsString().equals(selectedPlayer))) selectedPlayer = players.get(0).get("name").getAsString();

        for (int i = 0; i < rows && page * rows + i < players.size(); i++) {
            String name = players.get(page * rows + i).get("name").getAsString();
            addButton(name, null, left, TOP + i * ROW, half, () -> {
                selectedPlayer = name;
                fieldValues.keySet().removeIf(key -> key.startsWith("player."));
                choices.remove("skinType");
                rebuildWidgets();
            }).active = !name.equals(selectedPlayer);
        }
        if (pages > 1) {
            addButton("Page " + (page + 1) + "/" + pages, null, left, TOP + rows * ROW, half, () -> {
                page = (page + 1) % pages;
                rebuildWidgets();
            });
        }

        JsonObject player = players.stream().filter(p -> p.get("name").getAsString().equals(selectedPlayer)).findFirst().orElseThrow();
        String skinType = choices.getOrDefault("skinType", player.get("skinType").getAsString());
        EditBox nameBox = addField("player.name", "Name", player.get("nickname").getAsString(), right, TOP, half);
        addButton("Skin: " + name(skinType), null, right, TOP + ROW, half, () -> {
            choices.put("skinType", next(SKIN_TYPES, skinType));
            rebuildWidgets();
        });
        String hint = switch (skinType) {
            case "skin_from_mineskin" -> "minesk.in/...";
            case "skin_from_file" -> "File name or list/name";
            default -> "Player name";
        };
        boolean sameType = skinType.equals(player.get("skinType").getAsString());
        EditBox skinBox = addField("player." + skinType, hint, sameType ? player.get("skin").getAsString() : "", right, TOP + 2 * ROW, half);
        addButton("Apply", null, right, TOP + 3 * ROW, half, () -> {
            String name = nameBox.getValue().trim(), skin = skinBox.getValue().trim();
            if (name.isEmpty()) {
                onMessage(Component.literal("Enter a name first"));
                return;
            }
            command("settings modifyPlayer \"" + selectedPlayer + "\" \"" + name.replace("\"", "") + "\"" + (skin.isEmpty() ? "" : " " + skinType + " " + skin));
        });
    }

    private int panelWidth() {
        return Math.min(width - 16, 320);
    }

    private int left() {
        return (width - panelWidth()) / 2;
    }

    private static String name(String id) {
        return NAMES.getOrDefault(id, id);
    }

    private static String next(String[] values, String current) {
        for (int i = 0; i < values.length; i++) {
            if (values[i].equals(current)) return values[(i + 1) % values.length];
        }
        return values[0];
    }

    private static String formatDuration(int ticks) {
        if (ticks % 1200 == 0) return ticks / 1200 + "m";
        return ticks % 20 == 0 ? ticks / 20 + "s" : ticks + "t";
    }

    private Button addButton(String text, @Nullable String tooltip, int x, int y, int width, Runnable action) {
        Button.Builder builder = Button.builder(Component.literal(text), button -> action.run()).bounds(x, y, width, HEIGHT);
        if (tooltip != null) builder.tooltip(Tooltip.create(Component.literal(tooltip)));
        lastButton = addRenderableWidget(builder.build());
        return lastButton;
    }

    private void addChoice(String label, String key, String[] values, String current, int y) {
        addButton(label + ": " + name(current), null, left(), y, panelWidth() / 2 + 20, () -> {
            choices.put(key, next(values, current));
            rebuildWidgets();
        });
    }

    /** Text field with a button, the field is hidden if there is no value. */
    private void addValue(String key, String hint, @Nullable String value, int y, java.util.function.Consumer<String> action) {
        int x = left() + panelWidth() / 2 + 20 + GAP, setWidth = 40, fieldWidth = left() + panelWidth() - x - setWidth - GAP;
        EditBox box = value != null ? addField(key, hint, value, x, y, fieldWidth) : null;
        addButton("Set", null, left() + panelWidth() - setWidth, y, setWidth, () -> action.accept(box != null ? box.getValue().trim() : ""));
    }

    private EditBox addField(String key, String hint, String value, int x, int y, int width) {
        EditBox box = new EditBox(font, x + 1, y + 1, width - 2, HEIGHT - 2, Component.literal(hint));
        box.setMaxLength(256);
        box.setHint(Component.literal(hint));
        box.setTooltip(Tooltip.create(Component.literal(hint)));
        box.setValue(fieldValues.getOrDefault(key, value));
        box.setResponder(text -> fieldValues.put(key, text));
        return addRenderableWidget(box);
    }

    private StringWidget addLabel(int x, int y, int width) {
        return addRenderableWidget(new StringWidget(x, y, width, 10, Component.empty(), font));
    }

    /** Centers the text, as it's not done by every Minecraft version. */
    private void setText(StringWidget label, Component text) {
        int textWidth = Math.min(font.width(text), panelWidth());
        label.setMessage(text);
        label.setWidth(textWidth);
        label.setX((width - textWidth) / 2);
    }

    private void updateStatus() {
        if (statusLabel == null) return;
        String text;
        if (state == null) {
            text = ticks > RESPONSE_TIMEOUT_TICKS ? "This server needs Time Loop 1.10.0 or newer" : "Loading...";
        } else if (!state.get("looping").getAsBoolean()) {
            text = "Not looping";
        } else {
            text = "Loop " + (state.get("iteration").getAsInt() + 1);
            if (state.get("loopType").getAsString().equals("duration")) text += ", " + Math.max(0, state.get("ticksLeft").getAsInt() / 20) + "s left";
        }
        setText(statusLabel, Component.literal(text));
    }
}
