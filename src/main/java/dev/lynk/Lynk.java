package dev.lynk;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;

@Mod(value = "lynk", dist = Dist.CLIENT)
public final class Lynk {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();
    private static final ModConfigSpec.ConfigValue<String> HOST =
            BUILDER.comment("bore server address").define("server", "bore.pub");
    static final ModConfigSpec.ConfigValue<Integer> AURA =
            BUILDER.comment("0 off, 1 halo, 2 sakura, 3 hearts, 4 soul fire").define("aura", 0);
    private static final ModConfigSpec SPEC = BUILDER.build();

    private Bore tunnel;
    private String address;
    private IntegratedServer hosted;

    public Lynk(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.CLIENT, SPEC);
        modBus.addListener((net.neoforged.neoforge.client.event.RegisterMenuScreensEvent e) -> e.register(UpgraderMod.MENU.get(), UpgradeScreen::new));
        NeoForge.EVENT_BUS.addListener(this::onTick);
        NeoForge.EVENT_BUS.addListener(this::onCommands);
        NeoForge.EVENT_BUS.addListener(Aura::onTick);
        NeoForge.EVENT_BUS.addListener(this::onScreen);
    }

    private void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        IntegratedServer server = mc.getSingleplayerServer();
        if (hosted != null && server != hosted) {
            stop();
            hosted = null;
        }
        // "hosted" is remembered so that /tunnel stop is not undone on the next tick
        if (hosted == null && mc.player != null && server != null && server.isPublished()) {
            hosted = server;
            open(server.getPort());
        }
    }

    private void onScreen(ScreenEvent.Init.Post event) {
        if (!(event.getScreen() instanceof PauseScreen pause) || !pause.showsPauseMenu()) return;
        event.addListener(Button.builder(Component.literal("✦ Lynk"),
                        b -> Minecraft.getInstance().setScreen(new TunnelScreen(pause, () -> address)))
                .bounds(8, 8, 100, 20).build());
    }

    private void open(int port) {
        stop();
        Minecraft mc = Minecraft.getInstance();
        Bore bore = new Bore(HOST.get(), 7835, port);
        tunnel = bore;
        say(Component.literal("Открываю туннель..."));
        bore.start(
                addr -> mc.execute(() -> {
                    if (tunnel != bore) return;
                    address = addr;
                    showAddress();
                }),
                error -> mc.execute(() -> {
                    if (tunnel != bore) return;
                    stop();
                    say(Component.literal("Туннель не работает: " + error + " (повторить: /tunnel start)")
                            .withStyle(ChatFormatting.RED));
                }));
    }

    private void stop() {
        if (tunnel != null) tunnel.close();
        tunnel = null;
        address = null;
    }

    private void showAddress() {
        if (address == null) {
            say(Component.literal("Туннель не открыт"));
            return;
        }
        String addr = address;
        say(Component.literal("Адрес для друзей: ").append(Component.literal(addr).withStyle(style -> style
                .withColor(ChatFormatting.GREEN)
                .withUnderlined(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, addr))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal("Скопировать"))))));
    }

    private static void say(Component text) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) mc.player.displayClientMessage(text, false);
    }

    private void onCommands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("tunnel")
                .executes(c -> { showAddress(); return 1; })
                .then(Commands.literal("stop").executes(c -> {
                    stop();
                    say(Component.literal("Туннель закрыт"));
                    return 1;
                }))
                .then(Commands.literal("start").executes(c -> {
                    if (hosted != null) open(hosted.getPort());
                    else say(Component.literal("Сначала открой мир для сети"));
                    return 1;
                })));
    }
}
