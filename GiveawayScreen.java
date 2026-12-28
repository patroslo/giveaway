package giveaway;

import net.minecraft.client.gui.GuiGraphics;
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
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.MouseButtonEvent;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.ArrayList;
import java.util.List;

public class GiveawayScreen extends Screen {
    private static final String[] TABS = {"Host", "Games", "Auction", "Players", "Chat", "Text"};
    private static final int SIDE = 84;
    private static final int TEAL = 0xFF2EE6C5;
    private static final int GREY = 0xFF8B97AA;
    private final TwitchGiveaway mod;
    private Button mainButton;
    private final List<int[]> glows = new ArrayList<>(); // button outlines
    private final long opened = System.currentTimeMillis();
    private float mark = -1; // sliding sidebar highlight

    public GiveawayScreen(TwitchGiveaway mod) {
        super(Component.literal("Twitch Giveaway"));
        this.mod = mod;
    }

    private int px() { return 0; }
    private int py() { return 0; }
    private int left() { return px() + SIDE + 8; }
    private int wide() { return width - SIDE - 16; }
    private int column() { return wide() / 3; }
    private int rowHeight() { return (height - 46) / 3; }
    // How much the game pictures can grow and still fit.
    private float zoom() { return Math.min((column() - 6) / 80f, (rowHeight() - 28) / 44f); }

    @Override
    protected void init() {
        mainButton = null;
        glows.clear();
        int x = left();
        int y = py();
        int w = wide();
        for (int i = 0; i < TABS.length; i++) {
            int tab = i;
            button(TABS[i], px() + 6, y + 30 + i * 24, SIDE - 12, () -> {
                mod.tab = tab;
                rebuildWidgets();
            });
        }
        button("Done", px() + 6, height - 26, SIDE - 12, this::onClose);

        if (mod.tab == 0) {
            field(x, y + 100, w, 40, mod.prizeText, text -> mod.prizeText = text);
            EditBox seconds = field(x, y + 138, 60, 5, mod.secondsText, text -> mod.secondsText = text);
            button("30s", x + 66, y + 138, 44, () -> seconds.setValue("30"));
            button("1 min", x + 114, y + 138, 44, () -> seconds.setValue("60"));
            button("2 min", x + 162, y + 138, 44, () -> seconds.setValue("120"));
            mainButton = Button.builder(mainLabel(), b -> {
                if (mod.open || !mod.entries.isEmpty()) mod.draw();
                else mod.startGiveaway(TwitchGiveaway.parseSeconds(seconds.getValue()));
            }).bounds(x, y + 166, w - 66, 24).build();
            addRenderableWidget(mainButton);
            glows.add(new int[] {x, y + 166, w - 66, 24});
            glows.add(new int[] {x + w - 60, y + 166, 60, 24});
            addRenderableWidget(Button.builder(Component.literal("Cancel"), b -> mod.cancel())
                    .bounds(x + w - 60, y + 166, 60, 24).build());
        } else if (mod.tab == 1) {
            for (int i = 0; i < GameScreen.MODES.length; i++) {
                int mode = i;
                String name = GameScreen.MODES[i];
                button(mod.mode == i ? "> " + name + " <" : name,
                        x + (i % 3) * column(), 40 + (i / 3) * rowHeight() + (int) (44 * zoom()), column() - 6, () -> {
                            mod.mode = mode;
                            rebuildWidgets();
                        });
            }
        } else if (mod.tab == 2) {
            for (int i = 0; i < Auction.ITEMS.length; i++) {
                int item = i;
                button(mod.auction.item == i ? "> Picked <" : "Pick", x + i * column(), y + 76, column() - 6, () -> {
                    if (mod.auction.running) return;
                    mod.auction.item = item;
                    rebuildWidgets();
                });
            }
            EditBox seconds = field(x, y + 110, 90, 5, mod.auctionSeconds, text -> mod.auctionSeconds = text);
            field(x + 100, y + 110, 110, 15, mod.minimumBid, text -> mod.minimumBid = text);
            button("Start auction", x, y + 134, 120, () -> {
                if (mod.auction.running) return;
                mod.auction.minimum = Auction.amount(mod.minimumBid);
                mod.auction.start(TwitchGiveaway.parseSeconds(seconds.getValue()));
            });
            button("Stop", x + 126, y + 134, 60, mod.auction::stop);
        } else if (mod.tab == 3) {
            button("Clear all entries", x, height - 26, 120, mod::cancel);
        } else if (mod.tab == 5) {
            Layout layout = mod.layout;
            button("+ New text", x, y + 26, 90, () -> {
                if (layout.texts.size() < textRows()) {
                    layout.texts.add(new Layout.Text(layout.texts.size()));
                    rebuildWidgets();
                }
            });
            button("Move HUDs", x + 96, y + 26, 90, () -> Minecraft.getInstance().setScreen(new MoveScreen(mod)));
            for (int i = 0; i < Math.min(layout.texts.size(), textRows()); i++) {
                Layout.Text text = layout.texts.get(i);
                int row = y + 52 + i * 24;
                field(x, row, w - 100, 60, text.value, value -> text.value = value);
                button(Layout.COLOUR_NAMES[text.colour], x + w - 96, row, 70, () -> {
                    text.colour = (text.colour + 1) % Layout.COLOURS.length;
                    rebuildWidgets();
                });
                button("X", x + w - 22, row, 22, () -> {
                    layout.texts.remove(text);
                    rebuildWidgets();
                });
            }
        } else {
            field(x, y + 52, w, 25, mod.channelText, text -> mod.channelText = text);
            button("Connect", x, y + 80, 90, () -> mod.connect(mod.channelText));
            button("Disconnect", x + 96, y + 80, 90, mod::disconnect);
            button("Connect TikTok", x, y + 140, 120, mod.tiktok::connect);
            button("Disconnect TikTok", x + 126, y + 140, 120, mod.tiktok::disconnect);
        }
    }

    private int textRows() { return Math.max(1, Math.min(8, (height - 56) / 24)); }

    @Override
    public void removed() {
        mod.layout.save();
        super.removed();
    }

    private EditBox field(int x, int y, int w, int most, String value, java.util.function.Consumer<String> save) {
        EditBox box = new EditBox(font, x, y, w, 20, Component.literal("Text"));
        box.setMaxLength(most);
        box.setValue(value);
        box.setResponder(save);
        addRenderableWidget(box);
        return box;
    }

    private void button(String label, int x, int y, int w, Runnable action) {
        glows.add(new int[] {x, y, w, 20});
        addRenderableWidget(Button.builder(Component.literal(label), b -> action.run()).bounds(x, y, w, 20).build());
    }

    private static int rainbow(long t) {
        double a = t / 500.0;
        int r = (int) (160 + 95 * Math.sin(a));
        int g = (int) (160 + 95 * Math.sin(a + 2.09));
        int b = (int) (160 + 95 * Math.sin(a + 4.19));
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private static int mix(int a, int b, float amount) {
        int out = 0xFF000000;
        for (int shift = 0; shift <= 16; shift += 8) {
            int from = (a >> shift) & 255;
            int to = (b >> shift) & 255;
            out |= (int) (from + (to - from) * amount) << shift;
        }
        return out;
    }

    private static void outline(GuiGraphics g, int x, int y, int w, int h, int colour) {
        g.fill(x, y, x + w, y + 1, colour);
        g.fill(x, y + h - 1, x + w, y + h, colour);
        g.fill(x, y, x + 1, y + h, colour);
        g.fill(x + w - 1, y, x + w, y + h, colour);
    }

    private Component mainLabel() {
        String label = mod.open ? "Open the lobby" : mod.entries.isEmpty() ? "Start giveaway" : "Draw the winner";
        return Component.literal(label);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        int x = left();
        int y = py();
        int w = wide();
        long t = System.currentTimeMillis();
        int theme = GameScreen.THEME[mod.mode] & 0xFFFFFF;
        for (int i = 0; i < 24; i++) { // gradient that fades into the game colour
            int top = i * height / 24;
            graphics.fill(0, top, width, (i + 1) * height / 24, mix(0xFF0B0E17, 0xFF000000 | theme, i / 80f));
        }
        for (int gx = (int) (t / 60 % 24); gx < width; gx += 24) { // moving grid
            graphics.fill(gx, 0, gx + 1, height, 0x10FFFFFF);
        }
        for (int i = 0; i < 45; i++) { // floating sparks
            int sx = (int) ((i * 83 + Math.sin(t / 900.0 + i) * 20 + width) % Math.max(1, width));
            int sy = height - (int) ((t / (18 + i % 11) + i * 61) % Math.max(1, height));
            int size = 1 + i % 3 / 2;
            graphics.fill(sx, sy, sx + size, sy + size, 0x70000000 | (rainbow(t + i * 300L) & 0xFFFFFF));
        }
        graphics.fill(px(), y, px() + SIDE, height, 0xC0111622);
        float target = y + 30 + mod.tab * 24;
        mark = mark < 0 ? target : mark + (target - mark) * 0.25f;
        graphics.fill(3, (int) mark - 2, SIDE - 3, (int) mark + 22, 0x902EE6C5);
        graphics.fill(px() + SIDE, y + 20, width, y + 21, 0xFF2A3342);

        if (mainButton != null) mainButton.setMessage(mainLabel());
        super.render(graphics, mouseX, mouseY, delta);

        // Rainbow wave title.
        String logo = "GIVEAWAY";
        int lx = 8;
        for (int i = 0; i < logo.length(); i++) {
            String letter = logo.substring(i, i + 1);
            int wave = (int) Math.round(Math.sin(t / 180.0 - i * 0.7) * 2);
            graphics.drawString(font, letter, lx, y + 7 + wave, rainbow(t + i * 180L), true);
            lx += font.width(letter) + 1;
        }
        int shine = (int) (t / 4 % (width + 200)) - 100; // light sweeping across the top
        for (int i = 0; i < 20; i++) {
            graphics.fill(SIDE + shine + i * 2, y + 20, SIDE + shine + i * 2 + 2, y + 22, rainbow(t + i * 90L));
        }
        for (int[] b : glows) { // outlines that light up under the mouse
            boolean hover = mouseX >= b[0] && mouseX < b[0] + b[2] && mouseY >= b[1] && mouseY < b[1] + b[3];
            int colour = hover ? rainbow(t) : 0x602EE6C5;
            int grow = hover ? 1 : 0;
            outline(graphics, b[0] - grow, b[1] - grow, b[2] + grow * 2, b[3] + grow * 2, colour);
        }
        // Two lights chasing each other around the screen edge.
        outline(graphics, 0, 0, width, height, 0xFF000000 | theme);
        int round = 2 * (width + height);
        for (int i = 0; i < 60; i++) {
            for (int half = 0; half < 2; half++) {
                int d = (int) ((t / 3 + half * round / 2 - i * 3) % round + round) % round;
                int ex = d < width ? d : d < width + height ? width - 2 : d < 2 * width + height ? 2 * width + height - d : 0;
                int ey = d < width ? 0 : d < width + height ? d - width : d < 2 * width + height ? height - 2 : round - d;
                graphics.fill(ex, ey, ex + 3, ey + 2, ((255 - i * 4) << 24) | (rainbow(t + half * 1500L) & 0xFFFFFF));
            }
        }
        float fade = 1f - Math.min(1f, (t - opened) / 250f); // fade in when opened
        if (fade > 0) graphics.fill(0, 0, width, height, (int) (fade * 255) << 24);
        graphics.drawString(font, TABS[mod.tab], x, y + 7, 0xFFFFFFFF, true);
        String link = mod.connected ? "Twitch connected" : "Twitch off";
        graphics.drawString(font, link, width - 8 - font.width(link), y + 7, mod.connected ? TEAL : 0xFFFF6B6B, false);

        if (mod.tab == 0) {
            graphics.fill(x, y + 26, x + w, y + 86, 0xFF1A2230);
            Art.game(graphics, mod.mode, x + 6, y + 34);
            String prize = mod.prizeText.isEmpty() ? "Giveaway" : mod.prizeText;
            graphics.drawString(font, font.plainSubstrByWidth(prize, w - 100), x + 94, y + 33, 0xFFFFD700, true);
            graphics.drawString(font, "!join YourName", x + 94, y + 46, 0xFFFFFFFF, false);
            String state = mod.open ? (mod.secondsLeft() > 0 ? mod.secondsLeft() + "s left" : "open") : "closed";
            graphics.drawString(font, mod.entries.size() + " joined, " + state, x + 94, y + 59, TEAL, false);
            graphics.drawString(font, GameScreen.MODES[mod.mode], x + 94, y + 72, GREY, false);
            graphics.drawString(font, "Prize", x, y + 90, GREY, false);
            graphics.drawString(font, "Entry time in seconds (0 = no limit)", x, y + 127, GREY, false);
            if (!mod.winnerText.isEmpty()) {
                graphics.drawString(font, "Last winner: " + mod.winnerText, x, y + 198, 0xFFFFD700, true);
            }
        } else if (mod.tab == 1) {
            graphics.drawString(font, "Pick how the winner is revealed", x, y + 25, GREY, false);
            for (int i = 0; i < GameScreen.MODES.length; i++) {
                graphics.pose().pushMatrix();
                graphics.pose().translate(x + (i % 3) * column() + (column() - 6 - 80 * zoom()) / 2, 37 + (i / 3) * rowHeight());
                graphics.pose().scale(zoom());
                Art.game(graphics, i, 0, 0);
                graphics.pose().popMatrix();
            }
        } else if (mod.tab == 2) {
            for (int i = 0; i < Auction.ITEMS.length; i++) {
                int ix = x + i * column();
                graphics.fill(ix, y + 26, ix + column() - 6, y + 73, mod.auction.item == i ? 0xFF24503F : 0xFF1A2230);
                Art.item(graphics, Auction.ITEMS[i], ix + column() / 2 - 19, y + 28, 2f);
                graphics.drawString(font, Auction.NAMES[i], ix + column() / 2 - 3 - font.width(Auction.NAMES[i]) / 2, y + 62, 0xFFFFFFFF, false);
            }
            graphics.drawString(font, "Seconds", x, y + 99, GREY, false);
            graphics.drawString(font, "Minimum bid (like 100m)", x + 100, y + 99, GREY, false);
            graphics.drawString(font, "Each payment to you adds 5 seconds.", x, y + 160, TEAL, false);
            graphics.drawString(font, "The highest total paid wins.", x, y + 172, GREY, false);
            String state = mod.auction.running ? "Running: " + mod.auction.secondsLeft() + "s left" : mod.auction.result;
            graphics.drawString(font, font.plainSubstrByWidth(state, w), x, y + 188, 0xFFFFD700, true);
        } else if (mod.tab == 3) {
            graphics.drawString(font, mod.entries.size() + " joined", x, y + 26, TEAL, true);
            List<String> names = new ArrayList<>(mod.entries);
            int rows = Math.max(1, (height - 72) / 18);
            int columns = Math.max(1, wide() / 110);
            int first = Math.max(0, names.size() - rows * columns);
            for (int i = first; i < names.size(); i++) {
                int n = i - first;
                int nx = x + (n / rows) * 110;
                int ny = y + 40 + (n % rows) * 18;
                Heads.draw(graphics, names.get(i), nx, ny, 1f);
                graphics.drawString(font, font.plainSubstrByWidth(names.get(i), 86), nx + 20, ny + 4, 0xFFFFFFFF, true);
            }
        } else if (mod.tab == 5) {
            if (mod.layout.texts.isEmpty()) {
                graphics.drawString(font, "Press New text, type something, and it appears on screen.", x, y + 58, GREY, false);
            }
        } else {
            graphics.drawString(font, "Your Twitch channel name", x, y + 38, GREY, false);
            graphics.drawString(font, "No password or token is needed.", x, y + 108, GREY, false);
            graphics.drawString(font, mod.tiktok.connected ? "TikTok: connected" : "TikTok: not connected",
                    x, y + 128, mod.tiktok.connected ? TEAL : 0xFFFF6B6B, false);
            graphics.drawString(font, "Open TikFinity and connect your TikTok first.", x, y + 168, GREY, false);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

// Small pictures for the games and item icons.
class Art {
    private static final Map<String, ItemStack> ICONS = new HashMap<>();

    static void item(GuiGraphics g, String id, int x, int y, float scale) {
        ItemStack stack = ICONS.computeIfAbsent(id, key -> new ItemStack(
                BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(key))));
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale);
        g.renderItem(stack, 0, 0);
        g.pose().popMatrix();
    }

    private static void box(GuiGraphics g, int x, int y, int ax, int ay, int w, int h, int colour) {
        g.fill(x + ax, y + ay, x + ax + w, y + ay + h, colour);
    }

    // Each picture is 80 wide and 44 high.
    static void game(GuiGraphics g, int mode, int x, int y) {
        int[] sky = {0xFF3A2A6B, 0xFF5EA9E8, 0xFF7FC4F0, 0xFF1C1F4A, 0xFFE8875A, 0xFF2A1410, 0xFF232A55, 0xFF6FC3F7, 0xFF1A1033};
        box(g, x, y, 0, 0, 80, 44, sky[mode]);
        if (mode == 0) { // gift
            box(g, x, y, 26, 18, 28, 22, 0xFFE23D5B);
            box(g, x, y, 23, 13, 34, 7, 0xFFFF5C78);
            box(g, x, y, 37, 13, 6, 27, 0xFFFFD700);
            box(g, x, y, 31, 7, 8, 6, 0xFFFFD700);
            box(g, x, y, 41, 7, 8, 6, 0xFFFFD700);
        } else if (mode == 1) { // boat
            box(g, x, y, 0, 28, 80, 16, 0xFF2D6CC0);
            box(g, x, y, 22, 24, 40, 7, 0xFF8B5A2B);
            box(g, x, y, 28, 31, 28, 4, 0xFF6B421D);
            box(g, x, y, 36, 14, 10, 10, 0xFFE0AC7E);
            box(g, x, y, 4, 34, 14, 2, 0xFFFFFFFF);
        } else if (mode == 2) { // horse
            box(g, x, y, 0, 33, 80, 11, 0xFF4C9A3A);
            box(g, x, y, 22, 18, 30, 11, 0xFF8B5A2B);
            box(g, x, y, 48, 10, 8, 12, 0xFF8B5A2B);
            box(g, x, y, 52, 8, 12, 7, 0xFF8B5A2B);
            box(g, x, y, 24, 29, 4, 8, 0xFF3D2412);
            box(g, x, y, 46, 29, 4, 8, 0xFF3D2412);
            box(g, x, y, 16, 19, 6, 4, 0xFF2A1A10);
        } else if (mode == 3) { // TNT
            box(g, x, y, 26, 10, 28, 28, 0xFFD83A2E);
            box(g, x, y, 26, 19, 28, 10, 0xFFF0F0F0);
            box(g, x, y, 31, 22, 18, 4, 0xFF222222);
            box(g, x, y, 39, 4, 2, 6, 0xFFFFFFFF);
            box(g, x, y, 37, 2, 6, 3, 0xFFFFD000);
        } else if (mode == 4) { // sumo
            box(g, x, y, 10, 32, 60, 5, 0xFFF2E2B0);
            box(g, x, y, 14, 37, 52, 7, 0xFFB98A4A);
            box(g, x, y, 23, 16, 14, 16, 0xFFE0AC7E);
            box(g, x, y, 43, 16, 14, 16, 0xFFC98D62);
            box(g, x, y, 23, 25, 14, 4, 0xFF2D6CC0);
            box(g, x, y, 43, 25, 14, 4, 0xFFD83A2E);
        } else if (mode == 6) { // car
            box(g, x, y, 0, 33, 80, 11, 0xFF3A3A44);
            box(g, x, y, 18, 22, 44, 11, 0xFFE23D5B);
            box(g, x, y, 28, 14, 22, 9, 0xFFBFE6FF);
            box(g, x, y, 23, 30, 10, 9, 0xFF111111);
            box(g, x, y, 49, 30, 10, 9, 0xFF111111);
            box(g, x, y, 6, 25, 10, 4, 0xFFFF9933);
        } else if (mode == 7) { // balloon
            box(g, x, y, 28, 4, 24, 22, 0xFFFF4D7A);
            box(g, x, y, 32, 2, 16, 26, 0xFFFF4D7A);
            box(g, x, y, 33, 7, 5, 7, 0x90FFFFFF);
            box(g, x, y, 39, 28, 2, 8, 0xFFFFFFFF);
            box(g, x, y, 34, 34, 12, 9, 0xFF8B5A2B);
        } else if (mode == 8) { // meteor
            box(g, x, y, 0, 36, 80, 8, 0xFF5B4A6E);
            box(g, x, y, 42, 14, 16, 16, 0xFF8A4B2A);
            box(g, x, y, 52, 8, 10, 10, 0xFFFF8A1E);
            box(g, x, y, 60, 2, 8, 8, 0xFFFFD000);
            box(g, x, y, 14, 26, 10, 10, 0xFFE0AC7E);
        } else { // lava
            box(g, x, y, 0, 32, 80, 12, 0xFFFF6A00);
            box(g, x, y, 0, 31, 80, 2, 0xFFFFD000);
            box(g, x, y, 32, 20, 16, 24, 0xFF6E6258);
            box(g, x, y, 36, 8, 8, 8, 0xFFE0AC7E);
            box(g, x, y, 35, 16, 10, 4, 0xFF2EE6C5);
        }
    }
}

// Player heads: Minecraft downloads the skin for a name by itself.
class Heads {
    private static final Map<String, ItemStack> CACHE = new HashMap<>();

    static void draw(GuiGraphics graphics, String skin, float x, float y, float scale) {
        // Dot names are not Java accounts, so they get the default skin.
        ItemStack head = CACHE.computeIfAbsent(skin.startsWith(".") ? "Steve" : skin, name -> {
            ItemStack stack = new ItemStack(Items.PLAYER_HEAD);
            stack.set(DataComponents.PROFILE, ResolvableProfile.createUnresolved(name));
            return stack;
        });
        graphics.pose().pushMatrix();
        graphics.pose().translate(x, y);
        graphics.pose().scale(scale);
        graphics.renderItem(head, 0, 0);
        graphics.pose().popMatrix();
    }
}

// Top-right countdown and the list of people who joined, newest first.
class Hud {
    static void drawAll(GuiGraphics graphics, TwitchGiveaway mod) {
        Layout layout = mod.layout;
        var font = Minecraft.getInstance().font;
        int w = graphics.guiWidth();
        int h = graphics.guiHeight();

        // Each panel is moved to where it was dragged, resized, then drawn.
        float ls = layout.listScale;
        graphics.pose().pushMatrix();
        graphics.pose().translate(Layout.place(layout.listX, w, (int) (126 * ls)), Layout.place(layout.listY, h, (int) (64 * ls)));
        graphics.pose().scale(ls);
        graphics.pose().translate(-(w - 130), -4);
        draw(graphics, mod);
        graphics.pose().popMatrix();

        float as = layout.auctionScale;
        graphics.pose().pushMatrix();
        graphics.pose().translate(Layout.place(layout.auctionX, w, (int) (160 * as)), Layout.place(layout.auctionY, h, (int) (58 * as)));
        graphics.pose().scale(as);
        graphics.pose().translate(-(w / 2 - 80), -4);
        drawAuction(graphics, mod.auction);
        graphics.pose().popMatrix();

        drawWinner(graphics, mod.auction);

        for (Layout.Text text : layout.texts) {
            if (text.value.isEmpty()) continue;
            int x = Layout.place(text.x, w, font.width(text.value) + 4);
            int y = Layout.place(text.y, h, 12);
            x = Layout.place(text.x, w, (int) ((font.width(text.value) + 4) * text.scale));
            y = Layout.place(text.y, h, (int) (12 * text.scale));
            graphics.pose().pushMatrix();
            graphics.pose().translate(x, y);
            graphics.pose().scale(text.scale);
            graphics.drawString(font, text.value, 2, 2, Layout.COLOURS[text.colour], true);
            graphics.pose().popMatrix();
        }
    }

    // Shown over the game for 10 seconds, without taking away your controls.
    static void drawWinner(GuiGraphics graphics, Auction auction) {
        if (auction.winner == null) return;
        long t = System.currentTimeMillis() - auction.wonAt;
        if (t > 10000) return;
        var font = Minecraft.getInstance().font;
        int w = graphics.guiWidth();
        int h = graphics.guiHeight();
        int cx = w / 2;
        int cy = h / 2;

        for (int i = 0; i < 90; i++) { // falling confetti
            int x = (i * 97) % Math.max(1, w);
            int y = (int) ((t / (6 + i % 7) + i * 53) % Math.max(1, h));
            graphics.fill(x, y, x + 3, y + 5, Layout.COLOURS[1 + i % 6]);
        }

        // The card pops out with a little bounce.
        float k = Math.min(1f, t / 600f);
        float zoom = 1f + 2.70158f * (float) Math.pow(k - 1, 3) + 1.70158f * (float) Math.pow(k - 1, 2);
        graphics.pose().pushMatrix();
        graphics.pose().translate(cx, cy);
        graphics.pose().scale(Math.max(0.01f, zoom));
        int glow = t / 250 % 2 == 0 ? 0xFFFFD700 : 0xFF2EE6C5;
        graphics.fill(-102, -62, 102, 62, glow);
        graphics.fill(-99, -59, 99, 59, 0xF5101520);
        String title = "SOLD!";
        graphics.pose().pushMatrix();
        graphics.pose().translate(-font.width(title), -52);
        graphics.pose().scale(2f);
        graphics.drawString(font, title, 0, 0, 0xFFFFD700, true);
        graphics.pose().popMatrix();
        int bob = (int) (Math.sin(t / 200.0) * 3);
        Heads.draw(graphics, auction.winner, -48, -28 + bob, 2.5f);
        Art.item(graphics, Auction.ITEMS[auction.item], 8, -28 - bob, 2.5f);
        graphics.drawString(font, auction.winner, -font.width(auction.winner) / 2, 20, 0xFFFFFFFF, true);
        String line = Auction.NAMES[auction.item] + " for " + Auction.money(auction.winningSum);
        graphics.drawString(font, line, -font.width(line) / 2, 36, 0xFF55FF55, true);
        graphics.pose().popMatrix();
    }

    static void drawAuction(GuiGraphics graphics, Auction auction) {
        if (!auction.running) return;
        var font = net.minecraft.client.Minecraft.getInstance().font;
        var top = auction.top();
        int shown = Math.min(3, top.size());
        int x = graphics.guiWidth() / 2 - 80;

        graphics.fill(x, 4, x + 160, 40 + Math.max(1, shown) * 18, 0xB0000000);
        Art.item(graphics, Auction.ITEMS[auction.item], x + 5, 8, 1.5f);
        graphics.drawString(font, Auction.NAMES[auction.item] + " AUCTION", x + 34, 9, 0xFFFFD700, true);
        graphics.drawString(font, auction.secondsLeft() + "s left  (+5s per pay)", x + 34, 21, 0xFFFFFFFF, true);
        if (shown == 0) graphics.drawString(font, auction.minimum > 0 ? "Min bid " + Auction.money(auction.minimum) : "Pay me to bid!", x + 34, 40, 0xFF55FF55, true);
        for (int i = 0; i < shown; i++) {
            String name = top.get(i).getKey();
            int y = 36 + i * 18;
            Heads.draw(graphics, name, x + 5, y, 1f);
            graphics.drawString(font, name, x + 25, y + 4, i == 0 ? 0xFF55FF55 : 0xFFFFFFFF, true);
            String sum = Auction.money(top.get(i).getValue());
            graphics.drawString(font, sum, x + 155 - font.width(sum), y + 4, 0xFFFFD700, true);
        }
    }

    static void draw(GuiGraphics graphics, TwitchGiveaway mod) {
        if (!mod.open) return;
        var font = net.minecraft.client.Minecraft.getInstance().font;
        int x = graphics.guiWidth() - 130;
        List<String> names = new ArrayList<>(mod.entries);
        Collections.reverse(names);
        int shown = Math.min(names.size(), Math.max(1, (int) ((graphics.guiHeight() - Layout.place(mod.layout.listY, graphics.guiHeight(), (int) (64 * mod.layout.listScale))) / mod.layout.listScale - 45) / 18));

        graphics.fill(x, 4, x + 126, 46 + shown * 18, 0x90000000);
        String head = mod.prizeText.isEmpty() ? "Giveaway" : font.plainSubstrByWidth(mod.prizeText, 70);
        String time = mod.secondsLeft() > 0 ? mod.secondsLeft() + "s" : "open";
        graphics.drawString(font, head + " " + time + " (" + names.size() + ")", x + 4, 9, 0xFFFFD700, true);
        graphics.drawString(font, "Type in live chat:", x + 4, 21, 0xFFAAAAAA, true);
        graphics.drawString(font, "!join YourName", x + 4, 31, 0xFF55FF55, true);
        for (int i = 0; i < shown; i++) {
            String name = names.get(i);
            int y = 45 + i * 18;
            Heads.draw(graphics, name, x + 4, y, 1f);
            graphics.drawString(font, font.plainSubstrByWidth(name, 100), x + 23, y + 4, 0xFFFFFFFF, true);
        }
    }
}

// Lobby first (people appear as they join), then the game itself.
class GameScreen extends Screen {
    static final String[] MODES = {"Instant draw", "Boat Race", "Horse Race", "TNT Run", "Sumo", "Lava Rise", "Car Race", "Balloon Race", "Meteor Shower"};
    static final String[] ABOUT = {"just a winner", "row to the flag", "gallop to the flag", "don't fall", "stay on the ring", "climb or burn", "floor it", "float to the top", "dodge the rocks"};
    static final int[] THEME = {0xFF9146FF, 0xFF1F7FD1, 0xFF3F8F35, 0xFFD83A2E, 0xFFC98A1B, 0xFFE2560F, 0xFF4B5CD6, 0xFFE0559C, 0xFF7A3FB0};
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

    // How many racers are shown in one game.
    private int room() {
        return 48;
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
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        if (winner == null && !mod.open && !mod.entries.isEmpty()) begin(); // timer ran out
        graphics.fill(0, 0, width, height, 0xFF1B2236);

        if (winner == null) {
            lobby(graphics);
            super.render(graphics, mouseX, mouseY, delta);
            return;
        }
        super.render(graphics, mouseX, mouseY, delta);

        long since = System.currentTimeMillis() - start;
        long time = Math.max(0, since - COUNTDOWN);
        float p = mod.mode == 0 ? (since >= COUNTDOWN ? 1f : 0f) : Math.min(1f, time / (float) LENGTH);

        // With lots of players, draw on a bigger canvas and shrink it to fit.
        int n = racers.size();
        boolean racing = mod.mode == 1 || mod.mode == 2 || mod.mode == 6;
        int columns = mod.mode != 5 && mod.mode != 7 && n > 8 ? (n + 1) / 2 : n;
        float shrink = mod.mode == 0 ? 1f : racing
                ? Math.min(1f, height / (40f + n * 13f))
                : Math.min(1f, width / (columns * 34f + 20f));
        int realWidth = width;
        int realHeight = height;
        width = (int) (width / shrink);
        height = (int) (height / shrink);
        graphics.pose().pushMatrix();
        graphics.pose().scale(shrink);
        if (mod.mode == 1 || mod.mode == 2 || mod.mode == 6) race(graphics, p, since);
        else if (mod.mode == 7) climb(graphics, p, since);
        else if (mod.mode != 0) arena(graphics, p, time);
        graphics.pose().popMatrix();
        width = realWidth;
        height = realHeight;
        if (mod.mode != 0) commentary(graphics, p);
        countdownSound(since);

        String title = MODES[mod.mode] + (others > 0 ? "  (+" + others + " more in the draw)" : "");
        centered(graphics, title, width / 2, 4, 0xFFFFFFFF);

        if (since < COUNTDOWN) {
            String number = String.valueOf((COUNTDOWN - since) / 1000 + 1);
            graphics.pose().pushMatrix();
            graphics.pose().translate(width / 2f - font.width(number) * 3f, height / 2f - 24);
            graphics.pose().scale(6f);
            graphics.drawString(font, number, 0, 0, 0xFFFFD700, true);
            graphics.pose().popMatrix();
        }
        if (p >= 1f) celebrate(graphics, mod.mode == 0 ? time : time - LENGTH);
    }

    private void lobby(GuiGraphics graphics) {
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

    private void race(GuiGraphics graphics, float p, long t) {
        boolean boat = mod.mode == 1;
        boolean car = mod.mode == 6;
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
        if (car) {
            graphics.fill(0, 0, width, track, 0xFF232A55);
            for (int x = 0; x < width; x += 26) {
                int tall = 8 + (x * 7) % 20;
                graphics.fill(x, track - tall, x + 20, track, 0xFF121736);
                graphics.fill(x + 6, track - tall + 3, x + 10, track - tall + 6, 0xFFFFE08A);
            }
        } else if (boat) {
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
            int ground = car ? (i % 2 == 0 ? 0xFF3A3A44 : 0xFF33333D) : boat ? (i % 2 == 0 ? 0xFF2D6CC0 : 0xFF2A62AE) : (i % 2 == 0 ? 0xFFC58F55 : 0xFFB9834B);
            graphics.fill(0, top, width, top + lane, ground);
            if (boat) { // rolling waves
                for (int w = 0; w < width / 40 + 2; w++) {
                    int wx = w * 40 - (int) ((t / 20 + i * 13) % 40);
                    graphics.fill(wx, top + lane - 4, wx + 12, top + lane - 3, 0x60FFFFFF);
                }
            }
            if (car) { // road markings rush past
                for (int x = -(int) (p > 0 && p < 1 ? t / 4 % 36 : 0); x < width; x += 36) {
                    graphics.fill(x, top + lane - 1, x + 16, top + lane, 0x90FFFFFF);
                }
            }
            graphics.drawString(font, String.valueOf(i + 1), 3, top + lane / 2 - 4, 0x90FFFFFF, false);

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
            graphics.fill(-9, 0, 19, 2, 0x50000000); // shadow
            if (car) car(graphics, i, t, moving);
            else if (boat) boat(graphics, i, t, moving);
            else horse(graphics, i, t, moving);
            graphics.pose().popMatrix();

            // Name tag: above the rider when there is space, otherwise behind.
            String name = racers.get(i);
            int w = font.width(name);
            int tagX = lane >= 26 ? x - w / 2 : x - w - (int) (14 * size);
            int tagY = lane >= 26 ? top + 1 : top + lane / 2 - 4;
            if (tagX < 12) tagX = x + (int) (24 * size);
            graphics.fill(tagX - 2, tagY - 1, tagX + w + 2, tagY + 8, 0xA0000000);
            graphics.drawString(font, name, tagX, tagY, 0xFFFFFFFF, false);
        }
        for (int y = track; y < track + n * lane; y += 4) {
            int odd = (y / 4) % 2;
            graphics.fill(finish + 26, y, finish + 30, y + 4, odd == 0 ? 0xFFFFFFFF : 0xFF000000);
            graphics.fill(finish + 30, y, finish + 34, y + 4, odd == 0 ? 0xFF000000 : 0xFFFFFFFF);
        }
        lead(p, leader);
    }

    // Drawn around (0, 0), which is the ground under the horse.
    private void horse(GuiGraphics graphics, int i, long t, boolean moving) {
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

    private void boat(GuiGraphics graphics, int i, long t, boolean moving) {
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

    private void car(GuiGraphics graphics, int i, long t, boolean moving) {
        int paint = SILKS[i % SILKS.length];
        int shake = moving ? (int) (t / 60 % 2) : 0;
        if (moving) { // exhaust flames
            int flame = 4 + (int) ((t / 40 + i) % 6);
            graphics.fill(-11 - flame, -6, -11, -3, 0xFFFF9933);
            graphics.fill(-11 - flame / 2, -5, -11, -4, 0xFFFFE08A);
        }
        graphics.fill(-11, -9 - shake, 20, -3 - shake, paint);
        graphics.fill(-4, -14 - shake, 10, -9 - shake, 0xFFBFE6FF);
        graphics.fill(18, -8 - shake, 21, -6 - shake, 0xFFFFFFAA);
        graphics.fill(-8, -4, -2, 1, 0xFF111111);
        graphics.fill(10, -4, 16, 1, 0xFF111111);
        Heads.draw(graphics, skin(racers.get(i)), -3, -22 - shake, 0.75f);
    }

    // Balloons float upwards; the first to the top line wins.
    private void climb(GuiGraphics graphics, float p, long t) {
        scenery(graphics, t);
        int n = racers.size();
        int col = Math.min(70, (width - 16) / n);
        int left = (width - col * n) / 2;
        int bottom = height - 46;
        int goal = 58;
        for (int x = 0; x < width; x += 12) {
            graphics.fill(x, goal - 4, x + 6, goal - 2, 0xFFFFFFFF);
        }
        float best = -1;
        String leader = "";
        for (int i = 0; i < n; i++) {
            float at = end[i] * p + 0.13f * (float) (Math.sin(p * 15 + phase[i]) * Math.sin(p * Math.PI));
            at = Math.max(0f, Math.min(at, racers.get(i).equals(winner) ? 1f : 0.93f));
            if (at > best) {
                best = at;
                leader = racers.get(i);
            }
            int x = left + i * col + col / 2 + (int) (Math.sin(t / 500.0 + phase[i]) * 4);
            int y = bottom - (int) (at * (bottom - goal));
            int colour = SILKS[i % SILKS.length];
            graphics.fill(x - 8, y - 19, x + 8, y - 4, colour);
            graphics.fill(x - 5, y - 22, x + 5, y - 2, colour);
            graphics.fill(x - 5, y - 16, x - 2, y - 11, 0x90FFFFFF);
            graphics.fill(x, y - 2, x + 1, y + 4, 0xFFFFFFFF);
            Heads.draw(graphics, skin(racers.get(i)), x - 6, y + 3, 0.75f);
            String tag = font.plainSubstrByWidth(racers.get(i), Math.max(24, col - 2));
            int tagY = y + 17 + (i % 2) * 9; // staggered so neighbours don't overlap
            graphics.fill(x - font.width(tag) / 2 - 1, tagY - 1, x + font.width(tag) / 2 + 1, tagY + 8, 0x90000000);
            graphics.drawString(font, tag, x - font.width(tag) / 2, tagY, 0xFFFFFFFF, false);
        }
        lead(p, leader);
    }

    // Sounds and the commentator's lines.
    private String lastLeader = "";
    private String news = "";
    private long newsAt;
    private int lastBeep = -1;
    private int lastAlive = -1;

    private void sound(float volume, float pitch) {
        var me = Minecraft.getInstance().player;
        if (me != null) me.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, volume, pitch);
    }

    private void say(String text) {
        news = text;
        newsAt = System.currentTimeMillis();
    }

    private void lead(float p, String leader) {
        if (p <= 0.05f || p >= 1f || leader.equals(lastLeader)) return;
        if (System.currentTimeMillis() - newsAt < 900) return;
        lastLeader = leader;
        say(leader + " takes the lead!");
        sound(0.5f, 1.5f);
    }

    private void countdownSound(long since) {
        int beep = (int) Math.min(COUNTDOWN / 1000, since / 1000);
        if (beep == lastBeep) return;
        lastBeep = beep;
        sound(1f, beep == COUNTDOWN / 1000 ? 2f : 0.8f);
    }

    private void commentary(GuiGraphics graphics, float p) {
        if (p <= 0f || p >= 1f) return;
        graphics.fill(0, height - 3, (int) (width * p), height, 0xFFFFD700); // progress
        boolean last = p > 0.82f;
        String line = System.currentTimeMillis() - newsAt < 1800 ? news : "";
        if (last && System.currentTimeMillis() / 250 % 2 == 0) {
            centered(graphics, "FINAL STRETCH!", width / 2, 25, 0xFFFF5555);
        }
        if (!line.isEmpty()) {
            int w = font.width(line);
            graphics.fill(width / 2 - w / 2 - 4, 13, width / 2 + w / 2 + 4, 24, 0xC0000000);
            centered(graphics, line, width / 2, 15, 0xFFFFD700);
        }
    }

    private void scenery(GuiGraphics graphics, long t) {
        int m = mod.mode;
        int[] sky = {0xFF241845, 0xFF5EA9E8, 0xFF7FC4F0, 0xFF1C1F4A, 0xFFE8875A, 0xFF2A1410, 0xFF232A55, 0xFF6FC3F7, 0xFF1A1033};
        graphics.fill(0, 0, width, height, sky[m]);
        if (m == 6) { // city at night with a road
            for (int i = 0; i <= width / 34; i++) {
                int tall = 30 + (i * 37) % 60;
                graphics.fill(i * 34, height - 40 - tall, i * 34 + 28, height - 40, 0xFF121736);
                for (int f = 0; f < tall - 8; f += 9) {
                    graphics.fill(i * 34 + 6, height - 36 - tall + f, i * 34 + 10, height - 33 - tall + f, 0xFFFFE08A);
                }
            }
            graphics.fill(0, height - 40, width, height, 0xFF33333D);
            for (int x = -(int) (t / 8 % 40); x < width; x += 40) {
                graphics.fill(x, height - 21, x + 20, height - 19, 0xFFFFFFFF);
            }
        } else if (m == 7) { // drifting clouds
            for (int i = 0; i < 9; i++) {
                int x = (int) ((i * 97 + t / (30 + i * 4)) % (width + 70)) - 50;
                int y = 40 + (i * 53) % Math.max(1, height - 60);
                graphics.fill(x, y, x + 44, y + 9, 0x80FFFFFF);
                graphics.fill(x + 10, y - 6, x + 32, y, 0x80FFFFFF);
            }
        } else if (m == 1) { // sea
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

    private void arena(GuiGraphics graphics, float p, long time) {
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
            } else if (mode == 5) { // Lava Rise: shortest pillars go under first
                float reach = out[i] > 1f ? 1.12f : out[i];
                int top = height - 8 - (int) (reach * (height * 0.55f));
                graphics.fill(x - 2, top, x + 14, height, 0xFF6E6258);
                graphics.fill(x - 2, top, x + 14, top + 3, 0xFF9A8C7E);
                y = top - 18 - (gone == 0 ? hop : 0);
                if (gone > 0) y += (int) (gone * 25);
            } else { // Meteor Shower: run around until a rock finds you
                x += (int) (Math.sin(time / 220.0 + phase[i]) * (gone == 0 && p < 1f ? 8 : 0));
                y = ground - 18 - hop;
                graphics.fill(x - 4, ground, x + 16, ground + 4, 0xFF5B4A6E);
                float falling = out[i] <= 1f ? (p - (out[i] - 0.09f)) / 0.09f : -1f;
                if (falling > 0f && falling < 1f) {
                    int my = (int) (-20 + falling * (y + 20));
                    int mx = x + (int) ((1 - falling) * 60);
                    graphics.fill(mx + 8, my - 10, mx + 14, my - 4, 0xFFFFD000);
                    graphics.fill(mx + 4, my - 6, mx + 12, my + 2, 0xFFFF8A1E);
                    graphics.fill(mx - 2, my, mx + 10, my + 12, 0xFF8A4B2A);
                }
                if (gone > 0 && gone < 0.7f) { // explosion
                    int r = (int) (gone * 34);
                    for (int k = 0; k < 10; k++) {
                        int ex = x + 6 + (int) (Math.cos(k * 0.628) * r);
                        int ey = y + 10 + (int) (Math.sin(k * 0.628) * r);
                        graphics.fill(ex - 2, ey - 2, ex + 3, ey + 3, k % 2 == 0 ? 0xFFFFD000 : 0xFFFF6A00);
                    }
                }
            }

            boolean visible = mode == 5 ? gone < 0.6f : mode == 8 ? gone == 0 : y < height;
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
            centered(graphics, alive + " still standing", width / 2, 36, 0xFFFFFFFF);
            if (lastAlive > alive && !fallen.isEmpty()) {
                say(fallen + " is out!");
                sound(1f, 0.6f);
            }
            lastAlive = alive;
        }
    }

    // A head with a name tag above it.
    private void player(GuiGraphics graphics, String name, int x, int y, int most) {
        String tag = font.plainSubstrByWidth(name, most);
        int w = font.width(tag);
        graphics.fill(x + 6 - w / 2 - 1, y - 10, x + 6 + w / 2 + 1, y, 0x90000000);
        graphics.drawString(font, tag, x + 6 - w / 2, y - 9, 0xFFFFFFFF, false);
        Heads.draw(graphics, skin(name), x, y, 0.8f);
    }

    private void celebrate(GuiGraphics graphics, long since) {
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

    private void centered(GuiGraphics graphics, String text, int x, int y, int colour) {
        graphics.drawString(font, text, x - font.width(text) / 2, y, colour, true);
    }

    private void reveal() {
        if (winner != null && !announced) {
            announced = true;
            mod.announce(winner);
            sound(1f, 1.2f);
            sound(1f, 1.6f);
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

// Where everything sits on screen. Positions are fractions, so they survive resizing.
class Layout {
    static final int[] COLOURS = {0xFFFFFFFF, 0xFFFFD700, 0xFF55FF55, 0xFF55DDFF, 0xFFFF5555, 0xFFFF77DD, 0xFFB98CFF};
    static final String[] COLOUR_NAMES = {"White", "Gold", "Green", "Blue", "Red", "Pink", "Purple"};

    static class Text {
        String value = "";
        int colour;
        float x = 0.02f;
        float y;
        float scale = 1f;

        Text(int number) {
            y = 0.3f + number * 0.07f;
        }
    }

    float listX = 0.99f, listY = 0.02f, auctionX = 0.5f, auctionY = 0.02f;
    final List<Text> texts = new ArrayList<>();
    float listScale = 1f, auctionScale = 1f;

    static int place(float fraction, int screen, int size) {
        return Math.round(fraction * Math.max(0, screen - size));
    }

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("twitchgiveaway.properties");
    }

    void save() {
        Properties p = new Properties();
        p.setProperty("list", listX + "," + listY);
        p.setProperty("auction", auctionX + "," + auctionY);
        for (int i = 0; i < texts.size(); i++) {
            Text t = texts.get(i);
            p.setProperty("scale" + i, String.valueOf(t.scale));
            p.setProperty("text" + i, t.x + "," + t.y + "," + t.colour + "," + t.value);
        }
        p.setProperty("listScale", String.valueOf(listScale));
        p.setProperty("auctionScale", String.valueOf(auctionScale));
        try (Writer out = Files.newBufferedWriter(file(), StandardCharsets.UTF_8)) {
            p.store(out, "Twitch Giveaway layout");
        } catch (IOException ignored) {
        }
    }

    void load() {
        if (!Files.exists(file())) return;
        Properties p = new Properties();
        try (Reader in = Files.newBufferedReader(file(), StandardCharsets.UTF_8)) {
            p.load(in);
            String[] list = p.getProperty("list", "0.99,0.02").split(",");
            listX = Float.parseFloat(list[0]);
            listY = Float.parseFloat(list[1]);
            String[] auction = p.getProperty("auction", "0.5,0.02").split(",");
            auctionX = Float.parseFloat(auction[0]);
            auctionY = Float.parseFloat(auction[1]);
            listScale = Float.parseFloat(p.getProperty("listScale", "1"));
            auctionScale = Float.parseFloat(p.getProperty("auctionScale", "1"));
            for (int i = 0; p.getProperty("text" + i) != null; i++) {
                String[] part = p.getProperty("text" + i).split(",", 4);
                Text t = new Text(i);
                t.x = Float.parseFloat(part[0]);
                t.y = Float.parseFloat(part[1]);
                t.colour = Integer.parseInt(part[2]) % COLOURS.length;
                t.value = part[3];
                t.scale = Float.parseFloat(p.getProperty("scale" + i, "1"));
                texts.add(t);
            }
        } catch (IOException | RuntimeException ignored) {
            // A damaged file just means default positions.
        }
    }
}

// Drag the panels and texts with the mouse.
class MoveScreen extends Screen {
    private final TwitchGiveaway mod;
    private int held = -1; // 0 list, 1 auction, 2 and up texts
    private double grabX, grabY;

    MoveScreen(TwitchGiveaway mod) {
        super(Component.literal("Move HUDs"));
        this.mod = mod;
    }

    @Override
    protected void init() {
        addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose())
                .bounds(width / 2 - 105, height - 26, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Reset panels"), b -> {
            mod.layout.listX = 0.99f;
            mod.layout.listY = 0.02f;
            mod.layout.auctionX = 0.5f;
            mod.layout.auctionY = 0.02f;
            mod.layout.listScale = 1f;
            mod.layout.auctionScale = 1f;
        }).bounds(width / 2 + 5, height - 26, 100, 20).build());
    }

    // {x, y, width, height} of one draggable thing.
    private int[] box(int i) {
        Layout l = mod.layout;
        float fx = l.listX, fy = l.listY;
        int w = 126, h = 64;
        float size = l.listScale;
        if (i == 1) {
            fx = l.auctionX;
            fy = l.auctionY;
            w = 160;
            h = 58;
            size = l.auctionScale;
        } else if (i > 1) {
            Layout.Text t = l.texts.get(i - 2);
            fx = t.x;
            fy = t.y;
            w = font.width(t.value.isEmpty() ? "(empty text)" : t.value) + 4;
            h = 12;
            size = t.scale;
        }
        w = (int) (w * size);
        h = (int) (h * size);
        return new int[] {Layout.place(fx, width, w), Layout.place(fy, height, h), w, h};
    }

    private int under(double mx, double my) {
        for (int i = mod.layout.texts.size() + 1; i >= 0; i--) {
            int[] b = box(i);
            if (mx >= b[0] && mx < b[0] + b[2] && my >= b[1] && my < b[1] + b[3]) return i;
        }
        return -1;
    }

    // Scroll over something to make it bigger or smaller.
    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int i = under(mouseX, mouseY);
        if (i < 0 || scrollY == 0) return false;
        Layout l = mod.layout;
        float step = scrollY > 0 ? 0.1f : -0.1f;
        if (i == 0) l.listScale = resize(l.listScale, step);
        else if (i == 1) l.auctionScale = resize(l.auctionScale, step);
        else l.texts.get(i - 2).scale = resize(l.texts.get(i - 2).scale, step);
        return true;
    }

    private static float resize(float size, float step) {
        return Math.max(0.5f, Math.min(4f, size + step));
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        for (int i = mod.layout.texts.size() + 1; i >= 0; i--) {
            int[] b = box(i);
            if (event.x() >= b[0] && event.x() < b[0] + b[2] && event.y() >= b[1] && event.y() < b[1] + b[3]) {
                held = i;
                grabX = event.x() - b[0];
                grabY = event.y() - b[1];
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (held < 0) return super.mouseDragged(event, dragX, dragY);
        int[] b = box(held);
        float fx = (float) Math.max(0, Math.min(1, (event.x() - grabX) / Math.max(1, width - b[2])));
        float fy = (float) Math.max(0, Math.min(1, (event.y() - grabY) / Math.max(1, height - b[3])));
        Layout l = mod.layout;
        if (held == 0) {
            l.listX = fx;
            l.listY = fy;
        } else if (held == 1) {
            l.auctionX = fx;
            l.auctionY = fy;
        } else {
            l.texts.get(held - 2).x = fx;
            l.texts.get(held - 2).y = fy;
        }
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        held = -1;
        return super.mouseReleased(event);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        graphics.fill(0, 0, width, height, 0x50000000);
        super.render(graphics, mouseX, mouseY, delta);
        for (int i = 0; i < mod.layout.texts.size() + 2; i++) {
            int[] b = box(i);
            graphics.fill(b[0], b[1], b[0] + b[2], b[1] + b[3], i == held ? 0xA02EE6C5 : 0x80151B24);
            String label = i == 0 ? "Giveaway list" : i == 1 ? "Auction" : mod.layout.texts.get(i - 2).value;
            if (label.isEmpty()) label = "(empty text)";
            int colour = i > 1 ? Layout.COLOURS[mod.layout.texts.get(i - 2).colour] : 0xFFFFFFFF;
            float size = i == 0 ? mod.layout.listScale : i == 1 ? mod.layout.auctionScale : mod.layout.texts.get(i - 2).scale;
            graphics.pose().pushMatrix();
            graphics.pose().translate(b[0], b[1]);
            graphics.pose().scale(size);
            graphics.drawString(font, label, 2, 2, colour, true);
            graphics.pose().popMatrix();
        }
        String help = "Drag to move, scroll to resize";
        graphics.drawString(font, help, width / 2 - font.width(help) / 2, height - 40, 0xFF2EE6C5, true);
    }

    @Override
    public void onClose() {
        mod.layout.save();
        Minecraft.getInstance().setScreen(new GiveawayScreen(mod));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
