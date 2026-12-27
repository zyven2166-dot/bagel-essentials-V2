package smp.bagel;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;

public class Menu extends Screen {
    private static final int W = 300, H = 210;
    private boolean settings;
    private int duration = 60, left, top;
    private String price = "500", state = "";
    private TextFieldWidget field;

    public Menu() { super(Text.literal("Bagel SMP")); }

    private String state() { return Auction.active + "/" + Auction.mine + "/" + Auction.best; }

    private ButtonWidget button(String label, int x, int y, int w, Runnable action) {
        return addDrawableChild(ButtonWidget.builder(Text.literal(label), b -> action.run())
                .dimensions(left + x, top + y, w, 20).build());
    }

    private void input(int x, int y) {
        field = new TextFieldWidget(textRenderer, left + x, top + y, 100, 20, Text.literal("Amount"));
        field.setText(price);
        field.setChangedListener(s -> price = s);
        addDrawableChild(field);
    }

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = (height - H) / 2;
        state = state();
        button((settings ? "" : "§6") + "Auction", 10, 22, 138, () -> { settings = false; clearAndInit(); });
        button((settings ? "§6" : "") + "Settings", 152, 22, 138, () -> { settings = true; clearAndInit(); });

        if (settings) {
            button("Streamer mode: " + onOff(BagelClient.streamer), 10, 50, 280, () -> { BagelClient.toggleStreamer(); clearAndInit(); });
            button("HUD: " + onOff(BagelClient.hud), 10, 74, 138, () -> { BagelClient.hud = !BagelClient.hud; BagelClient.save(); clearAndInit(); });
            button("Sounds: " + onOff(BagelClient.sounds), 152, 74, 138, () -> { BagelClient.sounds = !BagelClient.sounds; clearAndInit(); });
        } else if (!Auction.active) {
            input(80, 90);
            int[] times = {30, 60, 120};
            for (int i = 0; i < times.length; i++) {
                int t = times[i];
                button((duration == t ? "§a" : "") + t + "s", 80 + i * 70, 116, 66, () -> { duration = t; clearAndInit(); });
            }
            button("§aStart auction with held item", 10, 144, 280, () -> {
                long min = Auction.parse(price);
                if (min > 0) { Auction.start(min, duration); clearAndInit(); }
                else Auction.info("Type a minimum bid like 500 or 2k.");
            });
        } else if (Auction.mine) {
            button("§cCancel auction", 10, 180, 280, () -> { Auction.cancel(); clearAndInit(); });
        } else {
            price = String.valueOf(Auction.nextBid());
            input(10, 180);
            button("Bid", 114, 180, 60, () -> Auction.bid(Auction.parse(price)));
            button("§aQuick bid " + Auction.fmt(Auction.nextBid()), 178, 180, 112, () -> Auction.bid(Auction.nextBid()));
        }
    }

    private static String onOff(boolean b) { return b ? "§aON" : "§cOFF"; }

    @Override
    public void tick() {
        if (!state.equals(state())) clearAndInit();
    }

    @Override
    public boolean shouldPause() { return false; }

    @Override
    public void render(DrawContext c, int mouseX, int mouseY, float delta) {
        c.fill(left, top, left + W, top + H, 0xE0101018);
        c.fill(left, top, left + W, top + 2, 0xFFFFAA00);
        super.render(c, mouseX, mouseY, delta);
        c.drawCenteredTextWithShadow(textRenderer, "§6§lBagel SMP", width / 2, top + 8, 0xFFFFFFFF);
        if (settings) {
            line(c, "§eYour recent sales", 102);
            for (int i = 0; i < Math.min(7, Auction.sales.size()); i++) line(c, Auction.sales.get(i), 116 + i * 12);
        } else if (!Auction.active) {
            ItemStack held = client.player.getMainHandStack();
            c.drawItem(held, left + 10, top + 56);
            line(c, held.isEmpty() ? "§7Hold an item to sell" : held.getCount() + "x " + held.getName().getString(), 60, 32);
            line(c, "Min bid", 96);
            line(c, "Time", 122);
        } else {
            c.drawItem(Auction.icon, left + 10, top + 50);
            line(c, Auction.item, 50, 32);
            line(c, "§7Seller: " + Auction.seller, 61, 32);
            line(c, Auction.leader == null ? "Min bid: " + Auction.fmt(Auction.min)
                    : "§aTop: " + Auction.fmt(Auction.best) + " by " + Auction.leader, 78);
            c.fill(left + 10, top + 92, left + 290, top + 96, 0xFF333333);
            c.fill(left + 10, top + 92, left + 10 + (int) (280 * Auction.progress()), top + 96, 0xFFFFAA00);
            line(c, "§7" + Auction.secondsLeft() + "s left", 100);
            for (int i = 0; i < Math.min(5, Auction.bids.size()); i++) line(c, (i + 1) + ". " + Auction.bids.get(i), 114 + i * 12);
        }
    }

    private void line(DrawContext c, String s, int y) { line(c, s, y, 10); }

    private void line(DrawContext c, String s, int y, int x) {
        c.drawTextWithShadow(textRenderer, s, left + x, top + y, 0xFFFFFFFF);
    }
}
