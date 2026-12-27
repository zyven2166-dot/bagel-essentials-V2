package smp.bagel;

import net.minecraft.client.MinecraftClient;
import net.minecraft.item.ItemStack;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Chat auctions: hosts your own and follows other players'. */
public class Auction {
    private static final Pattern AMOUNT = Pattern.compile("^(\\d{1,9}(?:\\.\\d{1,2})?)([kmb]?)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern BID = Pattern.compile("^!bid\\s+(\\S+)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern NEW = Pattern.compile("^\\[Auction\\] (.+) \\| min (\\d{1,15}) \\| (\\d{1,3})s \\| type !bid.*$");
    private static final Pattern LINE = Pattern.compile("^(?:\\[[^\\]]*\\]\\s*)*(\\w{3,16})\\s*[:»>]\\s*((?:!bid|\\[Auction\\]).*)$");

    static boolean active, mine;
    static String item, seller, leader;
    static long best, min, endsAt, total;
    static ItemStack icon = ItemStack.EMPTY;
    static final List<String> bids = new ArrayList<>(), sales = new ArrayList<>();

    /** Returns -1 if the text is not an amount. Accepts 500, 2k, 1.5m. */
    static long parse(String s) {
        Matcher m = AMOUNT.matcher(s.trim());
        if (!m.matches()) return -1;
        long mult = switch (m.group(2).toLowerCase(Locale.ROOT)) {
            case "k" -> 1_000L; case "m" -> 1_000_000L; case "b" -> 1_000_000_000L; default -> 1L;
        };
        return Math.round(Double.parseDouble(m.group(1)) * mult);
    }

    static String me() { return MinecraftClient.getInstance().getSession().getUsername(); }

    private static void open(String what, String who, long minBid, int seconds, boolean own) {
        item = what; seller = who; min = minBid; best = 0; leader = null; mine = own;
        total = seconds * 1000L;
        endsAt = System.currentTimeMillis() + total;
        bids.clear();
        active = true;
    }

    static void start(long minBid, int seconds) {
        var mc = MinecraftClient.getInstance();
        if (active) { info("An auction is already running."); return; }
        ItemStack stack = mc.player.getMainHandStack();
        if (stack.isEmpty()) { info("Hold the item you want to sell."); return; }
        icon = stack.copy();
        open(stack.getCount() + "x " + stack.getName().getString(), me(), minBid, seconds, true);
        say("[Auction] " + item + " | min " + min + " | " + seconds + "s | type !bid <amount>");
    }

    static void onGameLine(String line) {
        Matcher m = LINE.matcher(line);
        if (m.matches()) onMessage(m.group(1), m.group(2));
    }

    static void onMessage(String name, String message) {
        if (MinecraftClient.getInstance().player == null) return;
        String text = message.trim();
        Matcher n = NEW.matcher(text);
        if (n.matches()) {
            if (!active && !name.equalsIgnoreCase(me())) {
                icon = ItemStack.EMPTY;
                open(n.group(1), name, Long.parseLong(n.group(2)), Integer.parseInt(n.group(3)), false);
                sound(1.0f);
                info(name + " is auctioning " + item + ". Press your menu key to bid.");
            }
            return;
        }
        if (!active) return;
        if (!mine && name.equalsIgnoreCase(seller) && text.startsWith("[Auction]")
                && (text.contains("SOLD") || text.contains("cancelled") || text.contains("no bids"))) {
            active = false;
            return;
        }
        Matcher b = BID.matcher(text);
        if (!b.matches() || name.equalsIgnoreCase(seller)) return;
        long amount = parse(b.group(1));
        if (amount < min || amount <= best) return;
        best = amount; leader = name;
        bids.add(0, name + "  " + fmt(amount));
        endsAt = Math.max(endsAt, System.currentTimeMillis() + 10_000);
        sound(1.6f);
    }

    static void tick() {
        if (!active || System.currentTimeMillis() < endsAt) return;
        active = false;
        if (!mine) return;
        if (leader == null) {
            say("[Auction] " + item + " ended with no bids.");
        } else {
            say("[Auction] SOLD " + item + " to " + leader + " for " + best + "!");
            sales.add(0, item + " > " + leader + " (" + fmt(best) + ")");
            sound(0.8f);
        }
    }

    static void cancel() {
        if (!active || !mine) { info("You have no auction running."); return; }
        active = false;
        say("[Auction] " + item + " was cancelled.");
    }

    static void bid(long amount) {
        if (amount > 0) say("!bid " + amount);
        else info("Type an amount like 500 or 2k.");
    }

    /** Smallest sensible next bid: about 10% over the top one. */
    static long nextBid() { return best == 0 ? min : best + Math.max(1, best / 10); }

    static long secondsLeft() { return Math.max(0, (endsAt - System.currentTimeMillis()) / 1000); }

    static float progress() { return Math.max(0, Math.min(1, (endsAt - System.currentTimeMillis()) / (float) total)); }

    static String fmt(long n) { return String.format(Locale.US, "%,d", n); }

    private static void sound(float pitch) {
        var p = MinecraftClient.getInstance().player;
        if (BagelClient.sounds && p != null) p.playSound(SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, pitch);
    }

    static void say(String s) { MinecraftClient.getInstance().player.networkHandler.sendChatMessage(s); }

    static void info(String s) {
        MinecraftClient.getInstance().inGameHud.getChatHud().addMessage(Text.literal("§6[Bagel] §f" + s));
    }
}
