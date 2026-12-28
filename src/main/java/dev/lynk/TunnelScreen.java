package dev.lynk;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.function.Supplier;

final class TunnelScreen extends Screen {
    private final Screen parent;
    private final Supplier<String> address;
    private Button copy;

    TunnelScreen(Screen parent, Supplier<String> address) {
        super(Component.literal("Lynk"));
        this.parent = parent;
        this.address = address;
    }

    @Override
    protected void init() {
        int x = width / 2 - 90, y = height / 2 - 20;
        copy = addRenderableWidget(Button.builder(Component.literal("Скопировать адрес"), b -> {
            if (address.get() != null) minecraft.keyboardHandler.setClipboard(address.get());
        }).bounds(x, y, 180, 20).build());
        addRenderableWidget(Button.builder(auraLabel(), b -> {
            Lynk.AURA.set((Aura.current() + 1) % Aura.NAMES.length);
            Lynk.AURA.save();
            b.setMessage(auraLabel());
        }).bounds(x, y + 24, 180, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Назад"), b -> onClose())
                .bounds(x, y + 48, 180, 20).build());
    }

    private static Component auraLabel() {
        return Component.literal("Аура: " + Aura.NAMES[Aura.current()]);
    }

    @Override
    public void tick() {
        copy.active = address.get() != null;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partial) {
        super.renderBackground(g, mouseX, mouseY, partial);
        int x = width / 2 - 110, y = height / 2 - 70;
        g.fillGradient(x, y, x + 220, y + 148, 0xE0241B45, 0xE00E1428);
        g.fillGradient(x, y, x + 220, y + 2, 0xFFB57BFF, 0xFF6FE3FF);
        g.renderOutline(x, y, 220, 148, 0x80B57BFF);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        super.render(g, mouseX, mouseY, partial);
        String a = address.get();
        g.drawCenteredString(font, "✦ Lynk ✦", width / 2, height / 2 - 60, 0xC9A2FF);
        g.drawCenteredString(font, a != null ? "● " + a : "○ туннель не открыт",
                width / 2, height / 2 - 40, a != null ? 0x7CFFB0 : 0xAAAAAA);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }
}
