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
    private final TwitchGiveaway mod;
    private EditBox channel;
    private EditBox seconds;

    public GiveawayScreen(TwitchGiveaway mod) {
        super(Component.literal("Twitch Giveaway"));
        this.mod = mod;
    }

    @Override
    protected void init() {
        int left = this.width / 2 - 100;

        channel = new EditBox(this.font, left, 34, 130, 20, Component.literal("Twitch channel"));
        channel.setMaxLength(25);
        channel.setValue(mod.channelText);
        channel.setResponder(text -> mod.channelText = text);
        addRenderableWidget(channel);
        button("Connect", left + 135, 34, 65, () -> mod.connect(channel.getValue()));

        seconds = new EditBox(this.font, left, 70, 60, 20, Component.literal("Seconds"));
        seconds.setMaxLength(5);
        seconds.setValue(mod.secondsText);
        seconds.setResponder(text -> mod.secondsText = text);
        addRenderableWidget(seconds);
        button("Create giveaway", left + 65, 70, 135, () -> mod.start(TwitchGiveaway.parseSeconds(seconds.getValue())));

        Button[] modeButton = new Button[1];
        modeButton[0] = Button.builder(modeLabel(), b -> {
            mod.mode = (mod.mode + 1) % GameScreen.MODES.length;
            modeButton[0].setMessage(modeLabel());
        }).bounds(left, 95, 200, 20).build();
        addRenderableWidget(modeButton[0]);

        button("End entries", left, 120, 98, mod::close);
        button("Draw / Play", left + 102, 120, 98, mod::draw);
    }

    private Component modeLabel() {
        return Component.literal("Game mode: " + GameScreen.MODES[mod.mode]);
    }

    private void button(String label, int x, int y, int w, Runnable action) {
        addRenderableWidget(Button.builder(Component.literal(label), b -> action.run()).bounds(x, y, w, 20).build());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        super.extractRenderState(graphics, mouseX, mouseY, delta);
        int left = this.width / 2 - 100;
        int white = 0xFFFFFFFF;

        graphics.text(this.font, "Twitch Giveaway", left, 8, white, true);
        graphics.text(this.font, "Channel name", left, 23, white, true);
        graphics.text(this.font, "Timer in seconds (0 = no limit)", left, 59, white, true);

        String status = !mod.open ? "Closed" : mod.secondsLeft() > 0 ? mod.secondsLeft() + "s left" : "Open";
        graphics.text(this.font, status + " - " + mod.entries.size() + " entered", left, 146, white, true);
        if (!mod.winnerText.isEmpty()) {
            graphics.text(this.font, "Winner: " + mod.winnerText, left, 158, 0xFFFFD700, true);
        }

        // Show the newest names that fit on the screen.
        List<String> names = new ArrayList<>(mod.entries);
        int room = Math.max(0, (this.height - 173) / 10) * 2;
        int first = Math.max(0, names.size() - room);
        for (int i = first; i < names.size(); i++) {
            int n = i - first;
            graphics.text(this.font, names.get(i), left + (n % 2) * 105, 172 + (n / 2) * 10, white, false);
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
        int shown = Math.min(names.size(), Math.max(1, (graphics.guiHeight() - 60) / 18));

        graphics.fill(x, 4, x + 126, 22 + shown * 18, 0x90000000);
        String time = mod.secondsLeft() > 0 ? mod.secondsLeft() + "s" : "open";
        graphics.text(font, "Giveaway " + time + " (" + names.size() + ")", x + 4, 9, 0xFFFFD700, true);
        for (int i = 0; i < shown; i++) {
            String name = names.get(i);
            int y = 21 + i * 18;
            Heads.draw(graphics, mod.skins.getOrDefault(name, name), x + 4, y, 1f);
            graphics.text(font, font.plainSubstrByWidth(name, 100), x + 23, y + 4, 0xFFFFFFFF, true);
        }
    }
}

class GameScreen extends Screen {
    static final String[] MODES = {"Instant draw", "Boat Race", "Horse Race", "TNT Run", "Sumo", "Lava Rise"};
    private static final int MAX = 8;
    private static final long LENGTH = 9000;

    private final TwitchGiveaway mod;
    private final String winner;
    private final int mode;
    private final int others;
    private final List<String> racers = new ArrayList<>();
    private final Map<String, String> skins;
    private final float[] end = new float[MAX];   // how far a racer gets
    private final float[] out = new float[MAX];   // when a player is knocked out
    private final float[] phase = new float[MAX];
    private final long start = System.currentTimeMillis();
    private boolean announced;

    GameScreen(TwitchGiveaway mod, List<String> players, String winner, int mode) {
        super(Component.literal(MODES[mode]));
        this.mod = mod;
        this.winner = winner;
        this.mode = mode;
        this.skins = new HashMap<>(mod.skins);

        List<String> rest = new ArrayList<>(players);
        rest.remove(winner);
        Collections.shuffle(rest);
        racers.addAll(rest.subList(0, Math.min(MAX - 1, rest.size())));
        racers.add(winner);
        Collections.shuffle(racers);
        others = players.size() - racers.size();

        Random r = new Random();
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < racers.size(); i++) {
            boolean wins = racers.get(i).equals(winner);
            end[i] = wins ? 1f : 0.65f + r.nextFloat() * 0.27f;
            out[i] = 2f;
            phase[i] = r.nextFloat() * 6.28f;
            if (!wins) order.add(i);
        }
        Collections.shuffle(order);
        for (int k = 0; k < order.size(); k++) {
            out[order.get(k)] = 0.2f + 0.7f * (k + 1) / order.size();
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        super.extractRenderState(graphics, mouseX, mouseY, delta);
        long time = System.currentTimeMillis() - start;
        float p = Math.min(1f, time / (float) LENGTH);

        graphics.fill(0, 0, width, height, 0xFF1B2236);
        if (mode == 1 || mode == 2) race(graphics, p, time);
        else arena(graphics, p, time);

        centered(graphics, MODES[mode] + (others > 0 ? "  (+" + others + " more in the draw)" : ""), width / 2, 6, 0xFFFFFFFF);
        if (p >= 1f) celebrate(graphics, time - LENGTH);
    }

    private void race(GuiGraphicsExtractor graphics, float p, long time) {
        boolean boat = mode == 1;
        int lane = (height - 30) / MAX;
        int from = 20;
        int finish = width - 50;
        for (int i = 0; i < racers.size(); i++) {
            int top = 20 + i * lane;
            int ground = boat ? (i % 2 == 0 ? 0xFF2D6CC0 : 0xFF2A62AE) : (i % 2 == 0 ? 0xFF4C9A3A : 0xFF448A34);
            graphics.fill(0, top, width, top + lane, ground);

            // Wobble makes the lead change before everyone settles on their result.
            float at = end[i] * p + 0.12f * (float) (Math.sin(p * 14 + phase[i]) * Math.sin(p * Math.PI));
            at = Math.max(0f, Math.min(at, racers.get(i).equals(winner) ? 1f : 0.95f));
            int x = from + (int) (at * (finish - from));
            int bob = p < 1f ? (int) (Math.sin(time / (boat ? 150.0 : 70.0) + phase[i]) * 1.5) : 0;
            int base = top + lane - 3 + bob;

            if (boat) {
                for (int w = 1; w <= 3; w++) {
                    graphics.fill(x - 8 - w * 7, base - 2, x - 4 - w * 7, base - 1, 0x80FFFFFF);
                }
                graphics.fill(x - 7, base - 4, x + 19, base, 0xFF8B5A2B);
                graphics.fill(x - 4, base, x + 16, base + 2, 0xFF6B421D);
            } else {
                int step = p < 1f ? (int) (time / 90 % 2) * 2 : 0;
                graphics.fill(x - 4, base - 7, x + 16, base - 2, 0xFF7A4A24);
                graphics.fill(x + 14, base - 12, x + 20, base - 6, 0xFF7A4A24);
                graphics.fill(x - 3 + step, base - 2, x - 1 + step, base + 2, 0xFF3D2412);
                graphics.fill(x + 12 - step, base - 2, x + 14 - step, base + 2, 0xFF3D2412);
            }
            player(graphics, racers.get(i), x, base - (boat ? 15 : 18));
        }
        for (int y = 20; y < height - 10; y += 5) {
            int colour = (y / 5) % 2 == 0 ? 0xFFFFFFFF : 0xFF000000;
            graphics.fill(finish + 20, y, finish + 25, y + 5, colour);
        }
    }

    private void arena(GuiGraphicsExtractor graphics, float p, long time) {
        int n = racers.size();
        int floor = height * 2 / 3;
        int span = Math.min(width - 40, n * 55);
        int left = (width - span) / 2;
        int lava = height - 12 - (int) (p * (height * 0.55f));

        if (mode == 4) graphics.fill(left - 10, floor, left + span + 10, floor + 10, 0xFFD9C08A);

        for (int i = 0; i < n; i++) {
            float gone = Math.max(0f, p - out[i]) * LENGTH / 1000f; // seconds since knocked out
            int x = left + i * span / n + span / n / 2 - 6;
            int raise = (i % 2) * 24; // staggered so name tags don't overlap
            int y = floor - 13 - raise;
            int hop = p < 1f && gone == 0 ? (int) (Math.abs(Math.sin(time / 180.0 + phase[i])) * 6) : 0;

            if (mode == 3) { // TNT Run: the block under you disappears
                if (gone == 0) {
                    boolean flash = out[i] - p < 0.08f && time / 100 % 2 == 0;
                    graphics.fill(x - 4, floor - raise, x + 16, floor - raise + 9, flash ? 0xFFFFFFFF : 0xFFD83A2E);
                }
                y += (int) (gone * gone * 160) - hop;
            } else if (mode == 4) { // Sumo: knocked off the platform
                int side = x < width / 2 ? -1 : 1;
                x += (int) (Math.sin(time / 260.0 + phase[i]) * (gone == 0 && p < 1f ? 9 : 0));
                x += (int) (side * gone * 220);
                y = floor - 13 - raise / 2 - (int) (gone * 90) + (int) (gone * gone * 190);
            } else { // Lava Rise: shortest pillars go under first
                float reach = Math.min(out[i], 1.15f);
                int top = height - 12 - (int) (reach * (height * 0.55f));
                if (out[i] > 1f) top = height - 12 - (int) (height * 0.62f);
                graphics.fill(x - 2, top, x + 14, height, 0xFF6E6E6E);
                y = top - 13 - (gone == 0 ? hop : 0);
                if (gone > 0) y += (int) (gone * 25);
            }
            boolean visible = mode == 5 ? gone < 0.6f : y < height;
            if (visible) player(graphics, racers.get(i), x, y);
        }
        if (mode == 5) {
            graphics.fill(0, lava, width, height, 0xD0FF6A00);
            graphics.fill(0, lava, width, lava + 3, 0xFFFFD000);
        }
    }

    // A head with a name tag above it.
    private void player(GuiGraphicsExtractor graphics, String name, int x, int y) {
        int w = font.width(name);
        graphics.fill(x + 6 - w / 2 - 2, y - 10, x + 6 + w / 2 + 2, y, 0x80000000);
        graphics.text(font, name, x + 6 - w / 2, y - 9, 0xFFFFFFFF, false);
        Heads.draw(graphics, skins.getOrDefault(name, name), x, y, 0.8f);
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
        Heads.draw(graphics, skins.getOrDefault(winner, winner), mid - 20, height / 2 - 28, 2.5f);
        centered(graphics, winner, mid, height / 2 + 18, 0xFFFFFFFF);
        centered(graphics, "Press Esc to close", mid, height / 2 + 31, 0xFFAAAAAA);
    }

    private void centered(GuiGraphicsExtractor graphics, String text, int x, int y, int colour) {
        graphics.text(font, text, x - font.width(text) / 2, y, colour, true);
    }

    private void reveal() {
        if (!announced) {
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
