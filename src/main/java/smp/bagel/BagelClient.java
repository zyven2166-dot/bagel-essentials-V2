package smp.bagel;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal;

public class BagelClient implements ClientModInitializer {
    public static boolean streamer;
    static boolean hud = true, sounds = true;
    private static final Path SAVE = FabricLoader.getInstance().getConfigDir().resolve("bagel.txt");
    private static final Pattern COORDS = Pattern.compile(
            "-?\\d{1,7}(?:\\s*,\\s*|\\s+)-?\\d{1,3}(?:\\s*,\\s*|\\s+)-?\\d{1,7}|\\b[xyz]\\s*[:=]\\s*-?\\d+", Pattern.CASE_INSENSITIVE);
    private static final Pattern PRIVATE = Pattern.compile("whispers to you|You whisper to|-> (?:you|me)\\b|^\\[?(?:you|me) ->", Pattern.CASE_INSENSITIVE);

    @Override
    public void onInitializeClient() {
        load();
        var menuKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "Open Bagel menu", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_CONTROL, KeyBinding.Category.MISC));
        var key = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "Toggle streamer mode", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_F8, KeyBinding.Category.MISC));

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (key.wasPressed()) toggleStreamer();
            while (menuKey.wasPressed()) if (mc.player != null) mc.setScreen(new Menu());
            if (mc.player != null) Auction.tick();
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> Auction.active = false);

        ClientReceiveMessageEvents.CHAT.register((message, signed, sender, params, time) -> {
            if (sender != null && signed != null) Auction.onMessage(sender.name(), signed.getSignedContent());
            else Auction.onGameLine(message.getString());
        });
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay) Auction.onGameLine(message.getString());
        });

        // Streamer mode: hide private messages, coords and your name
        ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) ->
                !streamer || !PRIVATE.matcher(message.getString()).find());
        ClientReceiveMessageEvents.MODIFY_GAME.register((message, overlay) -> {
            if (!streamer) return message;
            String raw = message.getString(), safe = censor(raw);
            return safe.equals(raw) ? message : Text.literal(safe);
        });
        ClientReceiveMessageEvents.ALLOW_CHAT.register((message, signed, sender, params, time) -> {
            if (!streamer) return true;
            String raw = message.getString();
            if (params.type().value() != null && PRIVATE.matcher(raw).find()) return false;
            String safe = censor(raw);
            if (safe.equals(raw)) return true;
            MinecraftClient.getInstance().inGameHud.getChatHud().addMessage(Text.literal(safe));
            return false;
        });
        ClientSendMessageEvents.ALLOW_CHAT.register(message -> {
            if (!streamer || !COORDS.matcher(message).find()) return true;
            Auction.info("Blocked: that message looks like it has coords.");
            return false;
        });

        HudElementRegistry.addLast(Identifier.of("bagelessentials", "hud"), (context, tick) -> {
            var mc = MinecraftClient.getInstance();
            if (!hud || mc.player == null || mc.options.hudHidden) return;
            var entry = mc.getNetworkHandler().getPlayerListEntry(mc.player.getUuid());
            String top = "FPS " + mc.getCurrentFps() + " | Ping " + (entry == null ? 0 : entry.getLatency()) + "ms";
            String pos = streamer ? "§dSTREAMER MODE" : "XYZ " + mc.player.getBlockPos().toShortString();
            int w = Math.max(mc.textRenderer.getWidth(top), mc.textRenderer.getWidth(pos)) + 10;
            context.fill(2, 2, 2 + w, 27, 0x90000000);
            context.fill(2, 2, 4, 27, 0xFFFFAA00);
            context.drawTextWithShadow(mc.textRenderer, top, 8, 6, 0xFFFFFFFF);
            context.drawTextWithShadow(mc.textRenderer, pos, 8, 17, 0xFFFFFFFF);
            if (!Auction.active) return;
            String bidLine = Auction.leader == null ? "Min " + Auction.fmt(Auction.min)
                    : Auction.fmt(Auction.best) + " by " + Auction.leader;
            int cw = Math.max(150, Math.max(mc.textRenderer.getWidth(Auction.item), mc.textRenderer.getWidth(bidLine)) + 34);
            int x = context.getScaledWindowWidth() - cw - 4;
            context.fill(x, 4, x + cw, 42, 0xB0000000);
            context.drawItem(Auction.icon, x + 6, 12);
            context.drawTextWithShadow(mc.textRenderer, Auction.item, x + 28, 9, 0xFFFFD700);
            context.drawTextWithShadow(mc.textRenderer, bidLine, x + 28, 20, 0xFF55FF55);
            context.drawTextWithShadow(mc.textRenderer, Auction.secondsLeft() + "s", x + 28, 30, 0xFFAAAAAA);
            context.fill(x, 40, x + (int) (cw * Auction.progress()), 42, 0xFFFFAA00);
        });

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registry) -> {
            dispatcher.register(literal("bauction")
                    .then(literal("start").then(argument("minBid", LongArgumentType.longArg(1))
                            .then(argument("seconds", IntegerArgumentType.integer(10, 600)).executes(c -> {
                                Auction.start(LongArgumentType.getLong(c, "minBid"), IntegerArgumentType.getInteger(c, "seconds"));
                                return 1;
                            }))))
                    .then(literal("cancel").executes(c -> { Auction.cancel(); return 1; })));
            dispatcher.register(literal("bbid").then(argument("amount", LongArgumentType.longArg(1)).executes(c -> {
                Auction.bid(LongArgumentType.getLong(c, "amount"));
                return 1;
            })));
            dispatcher.register(literal("bagel")
                    .then(literal("streamer").executes(c -> { toggleStreamer(); return 1; }))
                    .then(literal("hud").executes(c -> { hud = !hud; save(); return 1; })));
        });
    }

    private static String censor(String s) {
        String out = COORDS.matcher(s).replaceAll("[hidden]");
        String me = MinecraftClient.getInstance().getSession().getUsername();
        return out.replaceAll("(?i)" + Pattern.quote(me), "Me");
    }

    static void toggleStreamer() {
        streamer = !streamer;
        save();
        if (MinecraftClient.getInstance().player != null) Auction.info("Streamer mode " + (streamer ? "ON" : "OFF"));
    }

    static void save() {
        try { Files.writeString(SAVE, streamer + "," + hud); } catch (Exception ignored) {}
    }

    private static void load() {
        try {
            String[] v = Files.readString(SAVE).trim().split(",");
            streamer = Boolean.parseBoolean(v[0]);
            hud = Boolean.parseBoolean(v[1]);
        } catch (Exception ignored) {}
    }
}
