package dev.lynk;

import net.minecraft.commands.Commands;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import java.util.*;

@Mod("lynk")
public final class UpgraderMod {
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, "lynk");
    static final DeferredHolder<MenuType<?>, MenuType<UpgradeMenu>> MENU =
            MENUS.register("upgrader", () -> new MenuType<>(UpgradeMenu::new, FeatureFlags.DEFAULT_FLAGS));

    private static final ModConfigSpec.Builder B = new ModConfigSpec.Builder();
    static final ModConfigSpec.DoubleValue GLOBAL = B.defineInRange("globalValueMultiplier", 1.0, 0.001, 1000.0);
    static final ModConfigSpec.ConfigValue<List<? extends String>> MULTIPLIERS = B
            .comment("example: \"minecraft:diamond=2.0\"").defineListAllowEmpty("valueMultipliers", List::of,
                    () -> "minecraft:diamond=1.0",
                    o -> o instanceof String s && s.matches("[a-z0-9_.:/-]+=\\d+(\\.\\d+)?"));
    private static final ModConfigSpec.IntValue COOLDOWN = B.defineInRange("cooldownSeconds", 0, 0, 86400);
    private static final ModConfigSpec.IntValue ATTEMPTS = B.comment("per Minecraft day, 0 = unlimited")
            .defineInRange("attemptsPerDay", 0, 0, 100000);
    private static final ModConfigSpec SPEC = B.build();

    private static final class Pending { ItemStack item; int count, ticks = 80; }
    private final Map<UUID, Pending> pending = new HashMap<>();

    public UpgraderMod(IEventBus bus, ModContainer container) {
        MENUS.register(bus);
        container.registerConfig(ModConfig.Type.COMMON, SPEC);
        bus.addListener(this::payloads);
        NeoForge.EVENT_BUS.addListener(this::commands);
        NeoForge.EVENT_BUS.addListener((PlayerTickEvent.Post e) -> {
            Pending p = pending.get(e.getEntity().getUUID());
            if (p != null && !e.getEntity().level().isClientSide && e.getEntity().isAlive() && --p.ticks <= 0)
                give(e.getEntity());
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> give(e.getEntity()));
    }

    private void give(Player player) {
        Pending p = pending.remove(player.getUUID());
        if (p == null || p.item == null) return;
        while (p.count > 0) {
            ItemStack s = p.item.copyWithCount(Math.min(p.count, p.item.getMaxStackSize()));
            p.count -= s.getCount();
            if (!player.getInventory().add(s)) player.drop(s, false);
        }
    }

    private void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("upgrade").executes(c -> {
            ServerPlayer player = c.getSource().getPlayerOrException();
            player.openMenu(new SimpleMenuProvider((id, inv, p) -> {
                UpgradeMenu menu = new UpgradeMenu(id, inv);
                menu.values = Values.compute(player.server);
                PacketDistributor.sendToPlayer(player, new Net.Values(menu.values));
                return menu;
            }, Component.literal("Апгрейдер")));
            return 1;
        }));
    }

    private void payloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1")
                .playToServer(Net.Spin.TYPE, Net.Spin.CODEC, this::spin)
                .playToClient(Net.Values.TYPE, Net.Values.CODEC, (p, c) -> Net.values = p.map())
                .playToClient(Net.Result.TYPE, Net.Result.CODEC, (p, c) -> Net.result = p);
    }

    /** Everything is validated and rolled on the server. */
    private void spin(Net.Spin msg, IPayloadContext ctx) {
        if (!(ctx.player() instanceof ServerPlayer player) || !(player.containerMenu instanceof UpgradeMenu menu)
                || pending.containsKey(player.getUUID()) || msg.count() < 1 || msg.count() > 64) return;
        ItemStack stake = menu.input.getItem(0);
        double mine = Values.of(stake, menu.values);
        Double unit = menu.values.get(msg.item());
        if (mine <= 0 || unit == null || unit <= 0) return;

        var data = player.getPersistentData();
        long now = player.serverLevel().getGameTime(), day = player.serverLevel().getDayTime() / 24000;
        if (data.getLong("upg_day") != day) { data.putLong("upg_day", day); data.putInt("upg_used", 0); }
        if (now < data.getLong("upg_next")
                || ATTEMPTS.get() > 0 && data.getInt("upg_used") >= ATTEMPTS.get()) {
            player.displayClientMessage(Component.literal("Подожди: перезарядка или лимит попыток"), false);
            return;
        }
        data.putLong("upg_next", now + COOLDOWN.get() * 20L);
        data.putInt("upg_used", data.getInt("upg_used") + 1);

        float chance = Values.chance(mine, unit * msg.count()), roll = player.getRandom().nextFloat();
        Pending p = new Pending();
        if (roll < chance) {
            Item item = BuiltInRegistries.ITEM.get(msg.item());
            p.item = new ItemStack(item);
            p.count = msg.count();
        }
        menu.input.setItem(0, ItemStack.EMPTY);
        pending.put(player.getUUID(), p);
        PacketDistributor.sendToPlayer(player, new Net.Result(chance, roll));
    }
}
