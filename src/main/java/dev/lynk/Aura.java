package dev.lynk;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Local cosmetic particles around your own player, visible in third person. */
final class Aura {
    static final String[] NAMES = {"выключена", "нимб", "сакура", "сердечки", "огонь душ"};
    private static int age;

    static int current() {
        return Math.floorMod(Lynk.AURA.get(), NAMES.length);
    }

    static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.isPaused() || p.isInvisible() || p.isSpectator()
                || mc.options.getCameraType().isFirstPerson()) return;
        age++;
        double a = age * 0.3, x = Math.cos(a), z = Math.sin(a);
        switch (current()) {
            case 1 -> add(ParticleTypes.END_ROD, p, x * 0.35, p.getBbHeight() + 0.3, z * 0.35);
            case 2 -> { if (age % 3 == 0) add(ParticleTypes.CHERRY_LEAVES, p, x * 0.7, 2.2, z * 0.7); }
            case 3 -> { if (age % 8 == 0) add(ParticleTypes.HEART, p, x * 0.6, 1.4, z * 0.6); }
            case 4 -> add(ParticleTypes.SOUL_FIRE_FLAME, p, x * 0.6, 0.1, z * 0.6);
            default -> { }
        }
    }

    private static void add(SimpleParticleType type, LocalPlayer p, double dx, double dy, double dz) {
        p.clientLevel.addParticle(type, p.getX() + dx, p.getY() + dy, p.getZ() + dz, 0, 0, 0);
    }
}
