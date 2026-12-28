package dev.lynk;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;

final class UpgradeScreen extends AbstractContainerScreen<UpgradeMenu> {
    private static final int ROWS = 9;
    private EditBox search;
    private Button spin;
    private ResourceLocation target;
    private int count = 1, scroll;
    private long started;

    UpgradeScreen(UpgradeMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        imageWidth = 316;
        imageHeight = 220;
        Net.result = null;
    }

    @Override
    protected void init() {
        super.init();
        search = addRenderableWidget(new EditBox(font, leftPos + 182, topPos + 8, 126, 14, Component.literal("Поиск")));
        search.setResponder(s -> scroll = 0);
        button("-", 20, 108, 20, () -> count = Math.max(1, count - (hasShiftDown() ? 10 : 1)));
        button("+", 66, 108, 20, () -> count = Math.min(64, count + (hasShiftDown() ? 10 : 1)));
        spin = button("Крутить!", 96, 108, 70, () -> {
            Net.result = null;
            started = 0;
            PacketDistributor.sendToServer(new Net.Spin(target, count));
        });
    }

    private Button button(String text, int x, int y, int w, Runnable action) {
        return addRenderableWidget(Button.builder(Component.literal(text), b -> action.run())
                .bounds(leftPos + x, topPos + y, w, 18).build());
    }

    private static ItemStack stack(ResourceLocation id) {
        return new ItemStack(BuiltInRegistries.ITEM.get(id));
    }

    private List<ResourceLocation> matches() {
        String q = search.getValue().toLowerCase(Locale.ROOT);
        return Net.values.keySet().stream()
                .filter(id -> id.toString().contains(q)
                        || stack(id).getHoverName().getString().toLowerCase(Locale.ROOT).contains(q))
                .sorted(Comparator.comparing((ResourceLocation id) -> Net.values.get(id)).thenComparing(Object::toString))
                .toList();
    }

    private float chance() {
        double mine = Values.of(menu.input.getItem(0), Net.values);
        return target == null || mine <= 0 ? 0 : Values.chance(mine, Net.values.get(target) * count);
    }

    @Override
    protected void renderBg(GuiGraphics g, float partial, int mx, int my) {
        int x = leftPos, y = topPos;
        g.fillGradient(x, y, x + imageWidth, y + imageHeight, 0xF0241B45, 0xF00E1428);
        g.renderOutline(x, y, imageWidth, imageHeight, 0xFFB57BFF);
        for (var slot : menu.slots)
            g.fill(x + slot.x - 1, y + slot.y - 1, x + slot.x + 17, y + slot.y + 17, 0x60FFFFFF);

        boolean rolled = Net.result != null;
        if (rolled && started == 0) started = System.currentTimeMillis();
        float t = rolled ? Math.min(1, (System.currentTimeMillis() - started) / 4000f) : 0;
        float chance = rolled ? Net.result.chance() : chance();
        int cx = x + 100, cy = y + 60;
        for (int i = 0; i < 180; i++) dot(g, cx, cy, i / 180f, i / 180f < chance ? 0xFFFFC83D : 0xFF4A4368, 2);
        float eased = 1 - (float) Math.pow(1 - t, 3);
        if (rolled) dot(g, cx, cy, eased * (5 + Net.result.roll()), 0xFFFFFFFF, 4);
        String label = t >= 1 ? (Net.result.roll() < chance ? "Победа!" : "Мимо")
                : String.format(Locale.ROOT, "%.1f%%", chance * 100);
        g.drawCenteredString(font, label, cx, cy - 4, 0xFFFFFF);
        spin.active = chance() > 0 && (!rolled || t >= 1);

        g.drawString(font, "x" + count, x + 45, y + 113, 0xFFFFFF);
        if (target != null) g.renderItem(stack(target), x + 164, y + 24);

        List<ResourceLocation> list = matches();
        for (int i = 0; i < ROWS && scroll + i < list.size(); i++) {
            ResourceLocation id = list.get(scroll + i);
            int ry = y + 28 + i * 20;
            if (id.equals(target)) g.fill(x + 182, ry - 1, x + 308, ry + 18, 0x80B57BFF);
            g.renderItem(stack(id), x + 184, ry);
            g.drawString(font, font.plainSubstrByWidth(stack(id).getHoverName().getString(), 100), x + 204, ry + 4, 0xDDDDDD);
        }
    }

    private static void dot(GuiGraphics g, int cx, int cy, float turn, int color, int size) {
        float a = turn * Mth.TWO_PI - Mth.HALF_PI;
        int px = cx + Math.round(Mth.cos(a) * 40), py = cy + Math.round(Mth.sin(a) * 40);
        g.fill(px - size, py - size, px + size, py + size, color);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mx, int my) {}

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        super.render(g, mx, my, partial);
        renderTooltip(g, mx, my);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int row = (int) Math.floor((my - topPos - 27) / 20);
        List<ResourceLocation> list = matches();
        if (mx >= leftPos + 182 && mx < leftPos + 308 && row >= 0 && row < ROWS && scroll + row < list.size()) {
            target = list.get(scroll + row);
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        scroll = Mth.clamp(scroll - (int) Math.signum(sy) * 3, 0, Math.max(0, matches().size() - ROWS));
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (search.isFocused() && key != 256) return search.keyPressed(key, scan, mods) || true;
        return super.keyPressed(key, scan, mods);
    }
}
