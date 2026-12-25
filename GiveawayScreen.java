package giveaway;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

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

        button("End entries", left, 95, 98, mod::close);
        button("Draw winner", left + 102, 95, 98, mod::draw);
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
        graphics.text(this.font, status + " - " + mod.entries.size() + " entered", left, 121, white, true);
        if (!mod.winnerText.isEmpty()) {
            graphics.text(this.font, "Winner: " + mod.winnerText, left, 133, 0xFFFFD700, true);
        }

        // Show the newest names that fit on the screen.
        List<String> names = new ArrayList<>(mod.entries);
        int room = Math.max(0, (this.height - 148) / 10) * 2;
        int first = Math.max(0, names.size() - room);
        for (int i = first; i < names.size(); i++) {
            int n = i - first;
            graphics.text(this.font, names.get(i), left + (n % 2) * 105, 147 + (n / 2) * 10, white, false);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
