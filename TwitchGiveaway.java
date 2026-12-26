package giveaway;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import java.io.*;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.*;

public class TwitchGiveaway implements ClientModInitializer {
    // These two are only touched on the game thread.
    final Set<String> entries = new LinkedHashSet<>();
    boolean open;
    private long endsAt; // 0 means no time limit
    private long lastShown;
    String channelText = "";
    String secondsText = "60";
    String winnerText = "";
    final Map<String, String> skins = new HashMap<>(); // Twitch name -> Minecraft name
    private final Set<String> joined = new HashSet<>();               // Twitch users already in
    private final Map<String, String> twitchNames = new HashMap<>();  // shown name -> Twitch user
    int mode = 2; // index into GameScreen.MODES, starts on Horse Race
    volatile boolean connected;
    String prizeText = "";
    int tab; // menu page
    final Auction auction = new Auction();
    final Layout layout = new Layout();
    final TikTok tiktok = new TikTok(this::onChat);
    String auctionSeconds = "60";
    String minimumBid = "";
    private GameScreen pending;

    private final Random random = new Random();
    private volatile Socket current;
    private volatile int session;

    @Override
    public void onInitializeClient() {
        // Players can change this key in Options > Controls > Key Binds.
        KeyMapping.Category category = KeyMapping.Category.register(
                Identifier.fromNamespaceAndPath("twitchgiveaway", "main"));
        KeyMapping menuKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.twitchgiveaway.menu", InputConstants.Type.KEYSYM, org.lwjgl.glfw.GLFW.GLFW_KEY_G, category));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (menuKey.consumeClick()) {
                client.setScreen(new GiveawayScreen(this));
            }
            tickTimer();
            auction.tick();
            if (pending != null) {
                client.setScreen(pending);
                pending = null;
            }
        });

        // Messages starting with .gw are handled here and never sent to the server.
        layout.load();

        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("twitchgiveaway", "joins"),
                (graphics, delta) -> {
                    Hud.drawAll(graphics, this);
                });

        // Only server messages count, such as "markslo paid you $100M."
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay) auction.read(message.getString());
        });

        ClientSendMessageEvents.ALLOW_CHAT.register(message -> {
            String[] p = message.trim().split("\\s+");
            if (!p[0].equalsIgnoreCase(".gw")) return true;
            command(p.length > 1 ? p[1].toLowerCase(Locale.ROOT) : "", p.length > 2 ? p[2] : "");
            return false;
        });
    }

    private void command(String action, String arg) {
        switch (action) {
            case "connect" -> connect(arg);
            case "open" -> start(parseSeconds(arg));
            case "close" -> close();
            case "draw" -> draw();
            case "testpay" -> auction.read((arg.isEmpty() ? "markslo" : arg) + " paid you $100M.");
            case "list" -> say(entries.size() + " entries: " + String.join(", ", entries), ChatFormatting.AQUA);
            case "disconnect" -> {
                disconnect();
                say("Disconnected.", ChatFormatting.GRAY);
            }
            default -> say("Commands: .gw connect <channel>, open [seconds], close, draw, list, disconnect", ChatFormatting.GRAY);
        }
    }

    void connect(String name) {
        String channel = name.trim().toLowerCase(Locale.ROOT).replace("#", "");
        if (!channel.matches("[a-z0-9_]{1,25}")) {
            say("Enter your Twitch channel name.", ChatFormatting.RED);
            return;
        }
        channelText = channel;
        disconnect();
        int mine = session;
        Thread t = new Thread(() -> listen(channel, mine), "twitch-chat");
        t.setDaemon(true);
        t.start();
        say("Connecting to " + channel + "...", ChatFormatting.GRAY);
    }

    static int parseSeconds(String text) {
        try {
            return Math.max(0, Integer.parseInt(text.trim()));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    void start(int seconds) {
        entries.clear();
        skins.clear();
        joined.clear();
        twitchNames.clear();
        winnerText = "";
        open = true;
        endsAt = seconds > 0 ? System.currentTimeMillis() + seconds * 1000L : 0;
        String time = seconds > 0 ? " for " + seconds + " seconds" : "";
        say("Giveaway OPEN" + time + "! Viewers type !join", ChatFormatting.GREEN);
    }

    void close() {
        if (!open) return;
        open = false;
        say("Giveaway closed. Entries: " + entries.size(), ChatFormatting.YELLOW);
        overlay("Giveaway closed");
    }

    long secondsLeft() {
        return open && endsAt > 0 ? Math.max(0, (endsAt - System.currentTimeMillis() + 999) / 1000) : 0;
    }

    private void tickTimer() {
        if (!open || endsAt == 0) return;
        long left = secondsLeft();
        if (left == 0) {
            close();
        } else if (left != lastShown) {
            lastShown = left;
            overlay("Giveaway: " + left + "s left, " + entries.size() + " entered");
        }
    }

    void startGiveaway(int seconds) {
        start(seconds);
        pending = new GameScreen(this);
    }

    // Opens the game screen. If entries are closed, the game begins at once.
    void draw() {
        if (!open && entries.isEmpty()) {
            say("Nobody to draw from.", ChatFormatting.RED);
            return;
        }
        pending = new GameScreen(this);
    }

    void cancel() {
        open = false;
        entries.clear();
    }

    // Picks the winner at random and ends this giveaway.
    String pickWinner() {
        open = false;
        List<String> players = new ArrayList<>(entries);
        String winner = players.get(random.nextInt(players.size()));
        entries.clear(); // everyone has to !join again next time
        winnerText = "";
        return winner;
    }

    void announce(String winner) {
        winnerText = winner;
        String user = twitchNames.getOrDefault(winner, winner);
        String who = user.equalsIgnoreCase(winner) ? winner : winner + " (chat: " + user + ")";
        say("*** WINNER: " + who + " ***", ChatFormatting.GOLD);
        copyButton(winner);
        overlay("WINNER: " + winner);
    }

    // A chat line that copies the name when clicked. Only you can see it.
    static void copyButton(String name) {
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        player.displayClientMessage(Component.literal("[Click to copy username: " + name + "]")
                .withStyle(style -> style
                        .withColor(ChatFormatting.GREEN)
                        .withUnderlined(true)
                        .withClickEvent(new ClickEvent.CopyToClipboard(name))), false);
    }

    void onChat(String user, String text) {
        if (endsAt > 0 && System.currentTimeMillis() >= endsAt) close();
        String[] p = text.trim().split("\\s+");
        if (!open || p.length < 2 || !p[0].equalsIgnoreCase("!join")) return;
        if (joined.contains(user)) return; // one entry per Twitch user

        // Viewers must type "!join SomeName". A plain "!join" does not count.
        String last = p[p.length - 1].replace("@", "");
        // A leading dot is how many servers mark Bedrock players.
        if (!last.matches("[.]?[A-Za-z0-9_]{1,16}")) return;
        String name = last;
        if (entries.stream().anyMatch(name::equalsIgnoreCase)) return; // name already taken

        joined.add(user);
        entries.add(name);
        twitchNames.put(name, user);
        overlay(name + " joined the giveaway");
    }

    void disconnect() {
        session++;
        connected = false;
        Socket s = current;
        if (s != null) {
            try { s.close(); } catch (IOException ignored) { }
        }
    }

    // Reads Twitch chat anonymously, so no password or token is needed.
    private void listen(String channel, int mine) {
        while (mine == session) {
            try (SSLSocket s = (SSLSocket) SSLSocketFactory.getDefault().createSocket("irc.chat.twitch.tv", 6697)) {
                SSLParameters params = s.getSSLParameters();
                params.setEndpointIdentificationAlgorithm("HTTPS");
                s.setSSLParameters(params);
                s.setSoTimeout(420_000);
                current = s;
                if (mine != session) return;

                BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
                Writer out = new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8);
                send(out, "NICK justinfan" + (10000 + random.nextInt(80000)));
                send(out, "JOIN #" + channel);

                String line;
                while (mine == session && (line = in.readLine()) != null) {
                    if (line.startsWith("PING")) {
                        send(out, "PONG" + line.substring(4));
                    } else if (line.contains(" 366 ")) {
                        connected = true;
                        game(mine, () -> say("Connected to Twitch chat!", ChatFormatting.GREEN));
                    } else if (line.startsWith(":") && line.contains(" PRIVMSG #")) {
                        int bang = line.indexOf('!');
                        int colon = line.indexOf(" :");
                        if (bang < 0 || colon < 0) continue;
                        String user = line.substring(1, bang);
                        String text = line.substring(colon + 2);
                        game(mine, () -> onChat(user, text));
                    }
                }
            } catch (IOException e) {
                // Fall through and retry.
            }
            if (mine != session) return;
            connected = false;
            game(mine, () -> say("Twitch connection lost, retrying...", ChatFormatting.RED));
            try { Thread.sleep(5000); } catch (InterruptedException e) { return; }
        }
    }

    private static void send(Writer out, String line) throws IOException {
        out.write(line + "\r\n");
        out.flush();
    }

    private void game(int mine, Runnable r) {
        Minecraft.getInstance().execute(() -> {
            if (mine == session) r.run();
        });
    }

    private static void say(String text, ChatFormatting color) {
        var player = Minecraft.getInstance().player;
        if (player != null) player.displayClientMessage(Component.literal("[Giveaway] " + text).withStyle(color), false);
    }

    private static void overlay(String text) {
        var player = Minecraft.getInstance().player;
        if (player != null) player.displayClientMessage(Component.literal(text), true);
    }
}

// Every payment received while the auction runs adds 5 seconds.
class Auction {
    static final String[] ITEMS = {"dragon_head", "netherite_block", "elytra"};
    static final String[] NAMES = {"Dragon Head", "Netherite Block", "Elytra"};
    // The whole line has to match, so chat that only mentions a payment is ignored.
    private static final java.util.regex.Pattern PAID = java.util.regex.Pattern.compile(
            "\\s*(?:\\[[^\\]>:]{1,16}\\] )*([.]?[A-Za-z0-9_]{1,16}) (?:has )?paid you \\$?([0-9][0-9.,]*) ?([kKmMbBtT]?)[.!]?\\s*");

    int item;
    boolean running;
    long endsAt;
    final Map<String, Double> paid = new HashMap<>();
    String result = "";
    double minimum;
    String winner; // set when the auction ends, for the animation
    double winningSum;
    long wonAt;

    // Reads "500k", "100m", "1.5b" or a plain number. Anything else is 0.
    static double amount(String text) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\$?([0-9][0-9.]*)([kmbt]?)")
                .matcher(text.trim().replace(",", "").toLowerCase(Locale.ROOT));
        if (!m.matches()) return 0;
        try {
            int power = m.group(2).isEmpty() ? 0 : "kmbt".indexOf(m.group(2)) + 1;
            return Double.parseDouble(m.group(1)) * Math.pow(1000, power);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    void start(int seconds) {
        winner = null;
        paid.clear();
        result = "";
        running = true;
        endsAt = System.currentTimeMillis() + Math.max(5, seconds) * 1000L;
    }

    void stop() {
        running = false;
        paid.clear();
    }

    long secondsLeft() {
        return running ? Math.max(0, (endsAt - System.currentTimeMillis() + 999) / 1000) : 0;
    }

    void read(String line) {
        java.util.regex.Matcher m = PAID.matcher(line);
        if (!m.matches()) return;
        ding = 1; // every payment makes a sound, with or without an auction
        if (!running || System.currentTimeMillis() >= endsAt) return;
        double amount;
        try {
            amount = Double.parseDouble(m.group(2).replace(",", ""));
        } catch (NumberFormatException e) {
            return;
        }
        String unit = m.group(3).toLowerCase(Locale.ROOT);
        if (unit.equals("k")) amount *= 1e3;
        if (unit.equals("m")) amount *= 1e6;
        if (unit.equals("b")) amount *= 1e9;
        if (unit.equals("t")) amount *= 1e12;
        paid.merge(m.group(1), amount, Double::sum);
        // Only bidders who have reached the minimum add time.
        if (paid.get(m.group(1)) >= minimum) endsAt += 5000;
    }

    // Highest total first.
    List<Map.Entry<String, Double>> top() {
        List<Map.Entry<String, Double>> list = new ArrayList<>(paid.entrySet());
        list.removeIf(entry -> entry.getValue() < minimum);
        list.sort((a, b) -> Double.compare(b.getValue(), a.getValue()));
        return list;
    }

    static String money(double v) {
        String[] units = {"", "K", "M", "B", "T"};
        int u = 0;
        while (v >= 1000 && u < 4) {
            v /= 1000;
            u++;
        }
        String n = String.format(Locale.ROOT, "%.2f", v).replaceAll("\\.?0+$", "");
        return "$" + n + units[u];
    }

    private int ding; // counts ticks through the cha-ching

    void tick() {
        var me = Minecraft.getInstance().player;
        if (ding > 0 && me != null) {
            if (ding == 1) me.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1f, 1.3f);
            if (ding == 4) me.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1f, 1.9f);
            ding = ding >= 4 ? 0 : ding + 1;
        }
        if (!running || System.currentTimeMillis() < endsAt) return;
        running = false;
        List<Map.Entry<String, Double>> list = top();
        if (!list.isEmpty()) {
            winner = list.get(0).getKey();
            winningSum = list.get(0).getValue();
            wonAt = System.currentTimeMillis();
        }
        result = list.isEmpty() ? "No valid bids for the " + NAMES[item]
                : list.get(0).getKey() + " won the " + NAMES[item] + " with " + money(list.get(0).getValue());
        var player = Minecraft.getInstance().player;
        if (player != null) {
            player.displayClientMessage(Component.literal("[Auction] " + result).withStyle(ChatFormatting.GOLD), false);
            if (winner != null) TwitchGiveaway.copyButton(winner);
        }
    }
}

// TikTok LIVE chat, passed on by the TikFinity desktop app running on this PC.
class TikTok implements java.net.http.WebSocket.Listener {
    private final java.util.function.BiConsumer<String, String> chat;
    private final StringBuilder buffer = new StringBuilder();
    private java.net.http.WebSocket socket;
    volatile boolean connected;

    TikTok(java.util.function.BiConsumer<String, String> chat) {
        this.chat = chat;
    }

    void connect() {
        disconnect();
        java.net.http.HttpClient.newHttpClient().newWebSocketBuilder()
                .buildAsync(java.net.URI.create("ws://127.0.0.1:21213/"), this)
                .whenComplete((opened, error) -> Minecraft.getInstance().execute(() -> {
                    if (error != null) {
                        say("Could not reach TikFinity. Is the desktop app open?");
                    } else {
                        socket = opened;
                        connected = true;
                        say("Connected to TikFinity!");
                    }
                }));
    }

    void disconnect() {
        if (socket != null) socket.abort();
        socket = null;
        connected = false;
    }

    @Override
    public java.util.concurrent.CompletionStage<?> onText(java.net.http.WebSocket ws, CharSequence data, boolean last) {
        buffer.append(data);
        if (last) {
            String message = buffer.toString();
            buffer.setLength(0);
            read(message);
        }
        ws.request(1);
        return null;
    }

    private void read(String message) {
        try {
            var json = com.google.gson.JsonParser.parseString(message).getAsJsonObject();
            if (!json.get("event").getAsString().equals("chat")) return;
            var data = json.getAsJsonObject("data");
            String user = data.get("uniqueId").getAsString() + " on TikTok";
            String text = data.get("comment").getAsString();
            Minecraft.getInstance().execute(() -> chat.accept(user, text));
        } catch (RuntimeException ignored) {
            // Not a chat message.
        }
    }

    @Override
    public java.util.concurrent.CompletionStage<?> onClose(java.net.http.WebSocket ws, int code, String reason) {
        lost(ws);
        return null;
    }

    @Override
    public void onError(java.net.http.WebSocket ws, Throwable error) {
        lost(ws);
    }

    private void lost(java.net.http.WebSocket ws) {
        Minecraft.getInstance().execute(() -> {
            if (ws != socket) return;
            connected = false;
            say("TikTok connection lost. Press Connect TikTok again.");
        });
    }

    private static void say(String text) {
        var player = Minecraft.getInstance().player;
        if (player != null) player.displayClientMessage(Component.literal("[Giveaway] " + text), false);
    }
}
