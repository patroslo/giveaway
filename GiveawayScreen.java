package giveaway;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ResolvableProfile;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.ArrayList;
import java.util.List;

public class GiveawayScreen extends Screen {
    private static final String[] TABS = {"Host", "Games", "Players", "Twitch"};
    private static final int SIDE = 88;
    private static final int LEFT = SIDE + 12;
    private static final int TEAL = 0xFF2EE6C5;
    private final TwitchGiveaway mod;
    private Button mainButton;

    public GiveawayScreen(TwitchGiveaway mod) {
        super(Component.literal("Twitch Giveaway"));
        this.mod = mod;
    }

    private int wide() { return Math.min(width - LEFT - 10, 360); }

    @Override
    protected void init() {
        mainButton = null;
        for (int i = 0; i < TABS.length; i++) {
            int tab = i;
            button(TABS[i], 8, 36 + i * 24, SIDE - 16, () -> {
                mod.tab = tab;
                rebuildWidgets();
            });
        }
        button("Done", 8, height - 28, SIDE - 16, this::onClose);

        int w = wide();
        if (mod.tab == 0) {
            field(LEFT, 102, w, 40, mod.prizeText, "Prize", text -> mod.prizeText = text);
            EditBox seconds = field(LEFT, 140, 60, 5, mod.secondsText, "Seconds", text -> mod.secondsText = text);
            button("30s", LEFT + 66, 140, 46, () -> seconds.setValue("30"));
            button("1 min", LEFT + 116, 140, 46, () -> seconds.setValue("60"));
            button("2 min", LEFT + 166, 140, 46, () -> seconds.setValue("120"));
            mainButton = Button.builder(mainLabel(), b -> {
                if (mod.open || !mod.entries.isEmpty()) mod.draw();
                else mod.startGiveaway(TwitchGiveaway.parseSeconds(seconds.getValue()));
            }).bounds(LEFT, 170, w - 76, 28).build();
            addRenderableWidget(mainButton);
            addRenderableWidget(Button.builder(Component.literal("Cancel"), b -> mod.cancel())
                    .bounds(LEFT + w - 70, 170, 70, 28).build());
        } else if (mod.tab == 1) {
            int half = (w - 6) / 2;
            for (int i = 0; i < GameScreen.MODES.length; i++) {
                int mode = i;
                String name = GameScreen.MODES[i];
                button(mod.mode == i ? "> " + name + " <" : name,
                        LEFT + (i % 2) * (half + 6), 48 + (i / 2) * 40, half, () -> {
                            mod.mode = mode;
                            rebuildWidgets();
                        });
            }
        } else if (mod.tab == 2) {
            button("Clear all entries", LEFT, height - 28, 130, mod::cancel);
        } else {
            field(LEFT, 58, w, 25, mod.channelText, "Twitch channel", text -> mod.channelText = text);
            button("Connect", LEFT, 86, 100, () -> mod.connect(mod.channelText));
            button("Disconnect", LEFT + 106, 86, 100, mod::disconnect);
        }
    }

    private EditBox field(int x, int y, int w, int most, String value, String name,
                          java.util.function.Consumer<String> save) {
        EditBox box = new EditBox(font, x, y, w, 20, Component.literal(name));
        box.setMaxLength(most);
        box.setValue(value);
        box.setResponder(save);
        addRenderableWidget(box);
        return box;
    }

    private void button(String label, int x, int y, int w, Runnable action) {
        addRenderableWidget(Button.builder(Component.literal(label), b -> action.run()).bounds(x, y, w, 20).build());
    }

    private Component mainLabel() {
        String label = mod.open ? "Open the lobby" : mod.entries.isEmpty() ? "Start giveaway" : "Draw the winner";
        return Component.literal(label);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        int theme = GameScreen.THEME[mod.mode];
        graphics.fill(0, 0, width, height, 0xF20D1117);
        graphics.fill(0, 0, SIDE, height, 0xFF151B24);
        graphics.fill(SIDE, 0, SIDE + 1, height, 0xFF2A3342);
        graphics.fill(SIDE, 26, width, 27, 0xFF2A3342);
        graphics.fill(2, 36 + mod.tab * 24, 5, 56 + mod.tab * 24, TEAL); // marks the open page

        if (mainButton != null) mainButton.setMessage(mainLabel());
        super.extractRenderState(graphics, mouseX, mouseY, delta);

        graphics.text(font, "GIVEAWAY", 8, 10, TEAL, true);
        graphics.text(font, "DECK", 8 + font.width("GIVEAWAY "), 10, 0xFFFFFFFF, true);
        graphics.text(font, TABS[mod.tab], LEFT, 10, 0xFFFFFFFF, true);
        String link = mod.connected ? "Twitch connected" : "Twitch not connected";
        graphics.text(font, link, width - 8 - font.width(link), 10, mod.connected ? TEAL : 0xFFFF6B6B, false);

        int w = wide();
        if (mod.tab == 0) {
            // Preview card: what this giveaway looks like.
            graphics.fill(LEFT, 32, LEFT + w, 86, 0xFF1A2230);
            graphics.fill(LEFT, 32, LEFT + 4, 86, theme);
            String prize = mod.prizeText.isEmpty() ? "Giveaway" : mod.prizeText;
            graphics.text(font, font.plainSubstrByWidth(prize, w - 20), LEFT + 12, 40, 0xFFFFD700, true);
            graphics.text(font, "Type !join YourName in chat", LEFT + 12, 54, 0xFFFFFFFF, false);
            String state = mod.open ? (mod.secondsLeft() > 0 ? mod.secondsLeft() + "s left" : "open") : "closed";
            String line = mod.entries.size() + " joined  |  " + state + "  |  " + GameScreen.MODES[mod.mode];
            graphics.text(font, line, LEFT + 12, 70, TEAL, false);
            graphics.text(font, "Prize", LEFT, 92, 0xFF8B97AA, false);
            graphics.text(font, "Entry time in seconds (0 = no limit)", LEFT, 128, 0xFF8B97AA, false);
            if (!mod.winnerText.isEmpty()) {
                graphics.text(font, "Last winner: " + mod.winnerText, LEFT, 206, 0xFFFFD700, true);
            }
        } else if (mod.tab == 1) {
            graphics.text(font, "Pick how the winner is revealed", LEFT, 34, 0xFF8B97AA, false);
            for (int i = 0; i < GameScreen.MODES.length; i++) {
                int x = LEFT + (i % 2) * ((w - 6) / 2 + 6);
                int y = 69 + (i / 2) * 40;
                graphics.fill(x, y, x + (w - 6) / 2, y + 2, GameScreen.THEME[i]);
                graphics.text(font, GameScreen.ABOUT[i], x + 2, y + 5, 0xFF8B97AA, false);
            }
        } else if (mod.tab == 2) {
            graphics.text(font, mod.entries.size() + " joined", LEFT, 34, TEAL, true);
            int rows = Math.max(1, (height - 80) / 18);
            int columns = Math.max(1, (width - LEFT) / 110);
            List<String> names = new ArrayList<>(mod.entries);
            int first = Math.max(0, names.size() - rows * columns);
            for (int i = first; i < names.size(); i++) {
                int n = i - first;
                int x = LEFT + (n / rows) * 110;
                int y = 46 + (n % rows) * 18;
                Heads.draw(graphics, names.get(i), x, y, 1f);
                graphics.text(font, font.plainSubstrByWidth(names.get(i), 86), x + 20, y + 4, 0xFFFFFFFF, true);
            }
        } else {
            graphics.text(font, "Your Twitch channel name", LEFT, 46, 0xFF8B97AA, false);
            graphics.text(font, "No password or token is needed.", LEFT, 116, 0xFF8B97AA, false);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

// Player heads: Minecraft downloads the skin for a name by itself.
class Heads {
    private static final Map<String, ItemStack> CACHE = new HashMap<>();

    static void draw(GuiGraphicsExtractor graphics, String skin, float x, float y, float scale) {
        ItemStack head = CACHE.computeIfAbsent(skin, name -> {
            ItemStack stack = new ItemStack(Items.PLAYER_HEAD);
            stack.set(DataComponents.PROFILE, ResolvableProfile.createUnresolved(name));
            return stack;
        });
        graphics.pose().pushMatrix();
        graphics.pose().translate(x, y);
        graphics.pose().scale(scale);
        graphics.item(head, 0, 0);
        graphics.pose().popMatrix();
    }
}

// Top-right countdown and the list of people who joined, newest first.
class Hud {
    static void draw(GuiGraphicsExtractor graphics, TwitchGiveaway mod) {
        if (!mod.open) return;
        var font = net.minecraft.client.Minecraft.getInstance().font;
        int x = graphics.guiWidth() - 130;
        List<String> names = new ArrayList<>(mod.entries);
        Collections.reverse(names);
        int shown = Math.min(names.size(), Math.max(1, (graphics.guiHeight() - 85) / 18));

        graphics.fill(x, 4, x + 126, 46 + shown * 18, 0x90000000);
        String head = mod.prizeText.isEmpty() ? "Giveaway" : font.plainSubstrByWidth(mod.prizeText, 70);
        String time = mod.secondsLeft() > 0 ? mod.secondsLeft() + "s" : "open";
        graphics.text(font, head + " " + time + " (" + names.size() + ")", x + 4, 9, 0xFFFFD700, true);
        graphics.text(font, "Type in Twitch chat:", x + 4, 21, 0xFFAAAAAA, true);
        graphics.text(font, "!join YourName", x + 4, 31, 0xFF55FF55, true);
        for (int i = 0; i < shown; i++) {
            String name = names.get(i);
            int y = 45 + i * 18;
            Heads.draw(graphics, name, x + 4, y, 1f);
            graphics.text(font, font.plainSubstrByWidth(name, 100), x + 23, y + 4, 0xFFFFFFFF, true);
        }
    }
}

// Lobby first (people appear as they join), then the game itself.
class GameScreen extends Screen {
    static final String[] MODES = {"Instant draw", "Boat Race", "Horse Race", "TNT Run", "Sumo", "Lava Rise"};
    static final String[] ABOUT = {"just a winner", "row to the flag", "gallop to the flag", "don't fall", "stay on the ring", "climb or burn"};
    static final int[] THEME = {0xFF9146FF, 0xFF1F7FD1, 0xFF3F8F35, 0xFFD83A2E, 0xFFC98A1B, 0xFFE2560F};
    private static final long COUNTDOWN = 3000;
    private static final long LENGTH = 14000;
    private static final int[] COATS = {0xFF8B5A2B, 0xFFD9D4C7, 0xFF33302E, 0xFFB5651D, 0xFFC9A26B, 0xFF7A7A86};
    private static final int[] SILKS = {0xFFFF4D4D, 0xFF4DB8FF, 0xFF53FC18, 0xFFFFD700, 0xFFFF66CC, 0xFF9146FF, 0xFFFF9933, 0xFF33E0D0};

    private final TwitchGiveaway mod;
    private final List<String> racers = new ArrayList<>();
    private float[] end;   // how far a racer gets
    private float[] out;   // when a player is knocked out
    private float[] phase;
    private String winner; // null while still in the lobby
    private int others;
    private long start;
    private boolean announced;

    GameScreen(TwitchGiveaway mod) {
        super(Component.literal("Giveaway"));
        this.mod = mod;
    }

    @Override
    protected void init() {
        if (winner != null) return; // no buttons while the game runs
        addRenderableWidget(Button.builder(Component.literal("GO! Start now"), b -> begin())
                .bounds(width / 2 - 105, height - 26, 130, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Back"), b -> onClose())
                .bounds(width / 2 + 30, height - 26, 75, 20).build());
    }

    // How many racers fit on this screen.
    private int room() {
        return Math.max(6, Math.min(16, (height - 62) / 13));
    }

    private void begin() {
        if (winner != null || mod.entries.isEmpty()) return;
        List<String> players = new ArrayList<>(mod.entries);
        winner = mod.pickWinner();
        players.remove(winner);
        Collections.shuffle(players);
        racers.addAll(players.subList(0, Math.min(room() - 1, players.size())));
        others = players.size() - racers.size();
        racers.add(winner);
        Collections.shuffle(racers);

        Random r = new Random();
        end = new float[racers.size()];
        out = new float[racers.size()];
        phase = new float[racers.size()];
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < racers.size(); i++) {
            boolean wins = racers.get(i).equals(winner);
            end[i] = wins ? 1f : 0.65f + r.nextFloat() * 0.28f;
            out[i] = 2f;
            phase[i] = r.nextFloat() * 6.28f;
            if (!wins) order.add(i);
        }
        Collections.shuffle(order);
        for (int k = 0; k < order.size(); k++) {
            out[order.get(k)] = 0.2f + 0.7f * (k + 1) / order.size();
        }
        start = System.currentTimeMillis();
        rebuildWidgets();
    }

    private String skin(String name) {
        return mod.skins.getOrDefault(name, name);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        if (winner == null && !mod.open && !mod.entries.isEmpty()) begin(); // timer ran out
        graphics.fill(0, 0, width, height, 0xFF1B2236);

        if (winner == null) {
            lobby(graphics);
            super.extractRenderState(graphics, mouseX, mouseY, delta);
            return;
        }
        super.extractRenderState(graphics, mouseX, mouseY, delta);

        long since = System.currentTimeMillis() - start;
        long time = Math.max(0, since - COUNTDOWN);
        float p = mod.mode == 0 ? (since >= COUNTDOWN ? 1f : 0f) : Math.min(1f, time / (float) LENGTH);

        if (mod.mode == 1 || mod.mode == 2) race(graphics, p, since);
        else if (mod.mode != 0) arena(graphics, p, time);

        String title = MODES[mod.mode] + (others > 0 ? "  (+" + others + " more in the draw)" : "");
        centered(graphics, title, width / 2, 4, 0xFFFFFFFF);

        if (since < COUNTDOWN) {
            String number = String.valueOf((COUNTDOWN - since) / 1000 + 1);
            graphics.pose().pushMatrix();
            graphics.pose().translate(width / 2f - font.width(number) * 3f, height / 2f - 24);
            graphics.pose().scale(6f);
            graphics.text(font, number, 0, 0, 0xFFFFD700, true);
            graphics.pose().popMatrix();
        }
        if (p >= 1f) celebrate(graphics, mod.mode == 0 ? time : time - LENGTH);
    }

    private void lobby(GuiGraphicsExtractor graphics) {
        long t = System.currentTimeMillis();
        scenery(graphics, t);
        graphics.fill(0, 36, width, height, 0x60000000);
        graphics.fill(0, 0, width, 36, THEME[mod.mode]);
        centered(graphics, MODES[mod.mode] + " LOBBY", width / 2, 6, 0xFFFFFFFF);
        String timer = !mod.open ? "closed" : mod.secondsLeft() > 0 ? "starts in " + mod.secondsLeft() + "s" : "press GO when ready";
        centered(graphics, mod.entries.size() + " joined - " + timer, width / 2, 21, 0xFFFFD700);
        centered(graphics, ABOUT[mod.mode] + " - type !join YourName", width / 2, 41, 0xFF53FC18);

        int columns = Math.max(1, (width - 16) / 70);
        int rows = Math.max(1, (height - 92) / 32);
        List<String> names = new ArrayList<>(mod.entries);
        int first = Math.max(0, names.size() - columns * rows); // newest stay visible
        for (int i = first; i < names.size(); i++) {
            int n = i - first;
            int x = (width - columns * 70) / 2 + (n % columns) * 70 + 35;
            int y = 54 + (n / columns) * 32;
            int hop = (int) (Math.abs(Math.sin(t / 250.0 + i)) * 3);
            Heads.draw(graphics, skin(names.get(i)), x - 8, y + 3 - hop, 1f);
            centered(graphics, font.plainSubstrByWidth(names.get(i), 68), x, y + 21, 0xFFFFFFFF);
        }
        if (names.isEmpty()) centered(graphics, "Waiting for players...", width / 2, height / 2, 0xFFAAAAAA);
    }

    private void race(GuiGraphicsExtractor graphics, float p, long t) {
        boolean boat = mod.mode == 1;
        int n = racers.size();
        int track = 34;
        int lane = Math.min(30, (height - track - 6) / n);
        int from = 24;
        int finish = width - 46;

        // Sky and moving clouds, then islands (boats) or a crowd (horses).
        graphics.fill(0, 0, width, track, 0xFF5EA9E8);
        for (int i = 0; i < 5; i++) {
            int cx = (int) ((i * 130 + t / 60) % (width + 60)) - 40;
            graphics.fill(cx, 14 + i % 2 * 5, cx + 30, 19 + i % 2 * 5, 0xC0FFFFFF);
        }
        if (boat) {
            for (int x = 20; x < width; x += 110) {
                graphics.fill(x, track - 6, x + 34, track, 0xFFE8D08A);
                graphics.fill(x + 15, track - 18, x + 18, track - 6, 0xFF7A4A24);
                graphics.fill(x + 8, track - 22, x + 26, track - 18, 0xFF2F9E44);
            }
        } else {
            for (int i = 0; i < width / 7; i++) {
                int jump = (int) (Math.abs(Math.sin(t / 160.0 + i * 1.7)) * 3);
                graphics.fill(i * 7 + 1, track - 7 - jump, i * 7 + 5, track - 3 - jump, SILKS[i % SILKS.length]);
            }
            graphics.fill(0, track - 3, width, track, 0xFFFFFFFF);
        }

        float best = -1;
        String leader = "";
        for (int i = 0; i < n; i++) {
            int top = track + i * lane;
            int ground = boat ? (i % 2 == 0 ? 0xFF2D6CC0 : 0xFF2A62AE) : (i % 2 == 0 ? 0xFFC58F55 : 0xFFB9834B);
            graphics.fill(0, top, width, top + lane, ground);
            if (boat) { // rolling waves
                for (int w = 0; w < width / 40 + 2; w++) {
                    int wx = w * 40 - (int) ((t / 20 + i * 13) % 40);
                    graphics.fill(wx, top + lane - 4, wx + 12, top + lane - 3, 0x60FFFFFF);
                }
            }
            graphics.text(font, String.valueOf(i + 1), 3, top + lane / 2 - 4, 0x90FFFFFF, false);

            // Wobble makes the lead change before everyone settles on their result.
            float at = end[i] * p + 0.13f * (float) (Math.sin(p * 17 + phase[i]) * Math.sin(p * Math.PI));
            at = Math.max(0f, Math.min(at, racers.get(i).equals(winner) ? 1f : 0.95f));
            if (at > best) {
                best = at;
                leader = racers.get(i);
            }
            int x = from + (int) (at * (finish - from));
            boolean moving = p > 0f && p < 1f;
            float size = Math.min(1.3f, lane / 17f);

            graphics.pose().pushMatrix();
            graphics.pose().translate(x, top + lane - 2);
            graphics.pose().scale(size);
            if (boat) boat(graphics, i, t, moving);
            else horse(graphics, i, t, moving);
            graphics.pose().popMatrix();

            // Name tag: above the rider when there is space, otherwise behind.
            String name = racers.get(i);
            int w = font.width(name);
            int tagX = lane >= 26 ? x - w / 2 : x - w - (int) (14 * size);
            int tagY = lane >= 26 ? top + 1 : top + lane / 2 - 4;
            if (tagX < 12) tagX = x + (int) (24 * size);
            graphics.fill(tagX - 2, tagY - 1, tagX + w + 2, tagY + 8, 0xA0000000);
            graphics.text(font, name, tagX, tagY, 0xFFFFFFFF, false);
        }
        for (int y = track; y < track + n * lane; y += 4) {
            int odd = (y / 4) % 2;
            graphics.fill(finish + 26, y, finish + 30, y + 4, odd == 0 ? 0xFFFFFFFF : 0xFF000000);
            graphics.fill(finish + 30, y, finish + 34, y + 4, odd == 0 ? 0xFF000000 : 0xFFFFFFFF);
        }
        if (p > 0f && p < 1f) centered(graphics, "Leading: " + leader, width / 2, 15, 0xFF000000);
    }

    // Drawn around (0, 0), which is the ground under the horse.
    private void horse(GuiGraphicsExtractor graphics, int i, long t, boolean moving) {
        int coat = COATS[i % COATS.length];
        int stride = moving ? (int) (Math.sin(t / 55.0 + phase[i]) * 3) : 0;
        int y = moving ? -Math.abs(stride) / 2 : 0;
        if (moving) {
            for (int d = 0; d < 4; d++) {
                int back = (int) ((t / 25 + d * 7 + i * 5) % 24);
                graphics.fill(-10 - back, -2 - d % 2 * 2, -8 - back, -d % 2 * 2, 0x80FFE8C0);
            }
        }
        graphics.fill(-7 + stride, y - 5, -5 + stride, 0, coat);            // legs
        graphics.fill(-3 - stride, y - 5, -1 - stride, 0, 0xFF2A1A10);
        graphics.fill(8 + stride, y - 5, 10 + stride, 0, 0xFF2A1A10);
        graphics.fill(12 - stride, y - 5, 14 - stride, 0, coat);
        graphics.fill(-8, y - 11, 15, y - 4, coat);                        // body
        graphics.fill(-12, y - 11 + stride / 2, -8, y - 7 + stride / 2, 0xFF2A1A10); // tail
        graphics.fill(12, y - 16, 17, y - 9, coat);                        // neck
        graphics.fill(14, y - 18, 22, y - 13, coat);                       // head
        graphics.fill(15, y - 20, 17, y - 18, coat);                       // ear
        graphics.fill(11, y - 17, 13, y - 10, 0xFF2A1A10);                 // mane
        graphics.fill(19, y - 17, 20, y - 16, 0xFF000000);                 // eye
        graphics.fill(-1, y - 13, 7, y - 10, SILKS[i % SILKS.length]);     // saddle
        Heads.draw(graphics, skin(racers.get(i)), -3, y - 23, 0.75f);
    }

    private void boat(GuiGraphicsExtractor graphics, int i, long t, boolean moving) {
        int bob = (int) (Math.sin(t / 150.0 + phase[i]) * 1.5);
        if (moving) {
            for (int w = 1; w <= 3; w++) {
                graphics.fill(-9 - w * 8, -3, -4 - w * 8, -2, 0x90FFFFFF);
            }
        }
        graphics.fill(-9, bob - 6, 19, bob - 2, 0xFF8B5A2B);
        graphics.fill(-6, bob - 2, 15, bob, 0xFF6B421D);
        graphics.fill(-9, bob - 7, 19, bob - 6, SILKS[i % SILKS.length]);
        Heads.draw(graphics, skin(racers.get(i)), -1, bob - 18, 0.75f);
    }

    private void scenery(GuiGraphicsExtractor graphics, long t) {
        int m = mod.mode;
        int[] sky = {0xFF241845, 0xFF5EA9E8, 0xFF7FC4F0, 0xFF1C1F4A, 0xFFE8875A, 0xFF2A1410};
        graphics.fill(0, 0, width, height, sky[m]);
        if (m == 1) { // sea
            graphics.fill(0, height * 2 / 3, width, height, 0xFF2D6CC0);
            for (int i = 0; i < 30; i++) {
                int x = (int) ((i * 67 + t / 25) % (width + 20)) - 10;
                int y = height * 2 / 3 + 6 + (i * 17) % Math.max(1, height / 3 - 8);
                graphics.fill(x, y, x + 12, y + 1, 0x80FFFFFF);
            }
        } else if (m == 2) { // meadow with a fence
            graphics.fill(0, height * 2 / 3, width, height, 0xFF4C9A3A);
            for (int x = 0; x < width; x += 24) {
                graphics.fill(x, height * 2 / 3 - 10, x + 3, height * 2 / 3 + 2, 0xFFFFFFFF);
            }
            graphics.fill(0, height * 2 / 3 - 6, width, height * 2 / 3 - 4, 0xFFFFFFFF);
        } else if (m == 4) { // sunset and mountains
            graphics.fill(width - 80, 45, width - 50, 75, 0xFFFFE08A);
            for (int i = 0; i <= width / 90; i++) {
                for (int h = 0; h < 50; h += 5) {
                    graphics.fill(i * 90 + h, height - 40 - h, i * 90 + 100 - h, height - 35 - h, 0xFF6B3A5B);
                }
            }
            graphics.fill(0, height - 40, width, height, 0xFF4A2A40);
        } else { // stars for TNT, rising embers for lava
            for (int i = 0; i < 60; i++) {
                int x = (i * 89) % Math.max(1, width);
                int y = (i * 47) % Math.max(1, height);
                if (m == 5) y = height - (int) ((t / (12 + i % 9) + i * 47) % Math.max(1, height));
                graphics.fill(x, y, x + 2, y + 2, m == 5 ? 0xFFFF8A1E : m == 3 ? 0xC0FFFFFF : 0x80B9A3FF);
            }
        }
    }

    private void arena(GuiGraphicsExtractor graphics, float p, long time) {
        scenery(graphics, System.currentTimeMillis());
        int mode = mod.mode;
        int n = racers.size();
        int columns = mode != 5 && n > 8 ? (n + 1) / 2 : n; // two rows when crowded
        int col = Math.min(60, (width - 20) / columns);
        int left = (width - col * columns) / 2;
        int floor = height * 2 / 3 + 14;
        int lava = height - 8 - (int) (p * (height * 0.55f));
        int alive = 0;
        float latest = -1;
        String fallen = "";

        if (mode == 4) {
            for (int row = 0; row <= (n - 1) / columns; row++) {
                int y = floor - row * 48;
                graphics.fill(left - 12, y, left + col * columns + 12, y + 4, 0xFFF2E2B0);
                graphics.fill(left - 6, y + 4, left + col * columns + 6, y + 10, 0xFFB98A4A);
            }
        }

        for (int i = 0; i < n; i++) {
            float gone = Math.max(0f, p - out[i]) * 9f; // seconds since knocked out
            if (gone == 0) alive++;
            else if (out[i] > latest) {
                latest = out[i];
                fallen = racers.get(i);
            }
            int x = left + (i % columns) * col + col / 2 - 6;
            int ground = floor - (i / columns) * 48 - (i % 2) * 12; // staggered name tags
            int y = ground - 18;
            int hop = p < 1f && gone == 0 ? (int) (Math.abs(Math.sin(time / 180.0 + phase[i])) * 6) : 0;

            if (mode == 3) { // TNT Run: the block under you disappears
                if (gone == 0) {
                    boolean flash = p > 0 && out[i] - p < 0.08f && time / 100 % 2 == 0;
                    graphics.fill(x - 4, ground, x + 16, ground + 11, flash ? 0xFFFFFFFF : 0xFFD83A2E);
                    graphics.fill(x - 4, ground + 3, x + 16, ground + 8, 0xFFF0F0F0);
                }
                y += (int) (gone * gone * 160) - hop;
            } else if (mode == 4) { // Sumo: knocked off the ring
                ground = floor - (i / columns) * 48;
                int side = x < width / 2 ? -1 : 1;
                x += (int) (Math.sin(time / 260.0 + phase[i]) * (gone == 0 && p < 1f ? 9 : 0));
                x += (int) (side * gone * 220);
                y = ground - 18 - (int) (gone * 90) + (int) (gone * gone * 190);
            } else { // Lava Rise: shortest pillars go under first
                float reach = out[i] > 1f ? 1.12f : out[i];
                int top = height - 8 - (int) (reach * (height * 0.55f));
                graphics.fill(x - 2, top, x + 14, height, 0xFF6E6258);
                graphics.fill(x - 2, top, x + 14, top + 3, 0xFF9A8C7E);
                y = top - 18 - (gone == 0 ? hop : 0);
                if (gone > 0) y += (int) (gone * 25);
            }

            boolean visible = mode == 5 ? gone < 0.6f : y < height;
            if (visible) {
                // A small body in the player's colour, with legs.
                int kick = gone > 0 || (p > 0 && p < 1f) ? (int) (time / 100 % 2) * 2 : 0;
                graphics.fill(x + 2, y + 11, x + 11, y + 16, SILKS[i % SILKS.length]);
                graphics.fill(x + 3 - kick / 2, y + 16, x + 5 - kick / 2, y + 18, 0xFF222222);
                graphics.fill(x + 8 + kick / 2, y + 16, x + 10 + kick / 2, y + 18, 0xFF222222);
                player(graphics, racers.get(i), x, y, Math.max(24, col - 2));
            }
        }
        if (mode == 5) {
            graphics.fill(0, lava, width, height, 0xD0FF6A00);
            for (int x = 0; x < width; x += 8) {
                int wave = (int) (Math.sin(time / 200.0 + x / 20.0) * 3);
                graphics.fill(x, lava + wave - 2, x + 8, lava + wave + 2, 0xFFFFD000);
            }
        }
        if (p > 0f && p < 1f) {
            centered(graphics, alive + " still standing", width / 2, 17, 0xFFFFD700);
            if (!fallen.isEmpty()) centered(graphics, fallen + " is out!", width / 2, 28, 0xFFFF6B6B);
        }
    }

    // A head with a name tag above it.
    private void player(GuiGraphicsExtractor graphics, String name, int x, int y, int most) {
        String tag = font.plainSubstrByWidth(name, most);
        int w = font.width(tag);
        graphics.fill(x + 6 - w / 2 - 1, y - 10, x + 6 + w / 2 + 1, y, 0x90000000);
        graphics.text(font, tag, x + 6 - w / 2, y - 9, 0xFFFFFFFF, false);
        Heads.draw(graphics, skin(name), x, y, 0.8f);
    }

    private void celebrate(GuiGraphicsExtractor graphics, long since) {
        reveal();
        for (int i = 0; i < 80; i++) {
            int x = (i * 97) % Math.max(1, width);
            int y = (int) ((since / (8 + i % 7) + i * 53) % Math.max(1, height));
            int[] colours = {0xFFFF4D4D, 0xFFFFD700, 0xFF4DFF88, 0xFF4DB8FF, 0xFFFF66CC};
            graphics.fill(x, y, x + 3, y + 3, colours[i % colours.length]);
        }
        int mid = width / 2;
        graphics.fill(mid - 90, height / 2 - 45, mid + 90, height / 2 + 45, 0xE0000000);
        centered(graphics, "WINNER!", mid, height / 2 - 39, 0xFFFFD700);
        Heads.draw(graphics, skin(winner), mid - 20, height / 2 - 28, 2.5f);
        centered(graphics, winner, mid, height / 2 + 18, 0xFFFFFFFF);
        centered(graphics, "Press Esc to close", mid, height / 2 + 31, 0xFFAAAAAA);
    }

    private void centered(GuiGraphicsExtractor graphics, String text, int x, int y, int colour) {
        graphics.text(font, text, x - font.width(text) / 2, y, colour, true);
    }

    private void reveal() {
        if (winner != null && !announced) {
            announced = true;
            mod.announce(winner);
        }
    }

    // Closing early still announces the winner.
    @Override
    public void removed() {
        reveal();
        super.removed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
