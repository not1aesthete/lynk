package dev.lynk;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.crafting.*;
import java.util.*;

/** Item prices derived from the loaded recipes, so other mods' items work automatically. */
final class Values {
    private static final Set<String> BANNED = Set.of("air", "bedrock", "barrier", "light", "command_block",
            "chain_command_block", "repeating_command_block", "command_block_minecart", "structure_block",
            "structure_void", "jigsaw", "debug_stick", "knowledge_book", "end_portal_frame", "spawner",
            "trial_spawner", "vault", "reinforced_deepslate", "enchanted_book", "written_book", "filled_map",
            "potion", "splash_potion", "lingering_potion", "tipped_arrow", "suspicious_stew", "firework_star");
    // Raw resources have no recipes, and vanilla rarity would price diamonds like dirt
    private static final Map<String, Double> RAW = Map.ofEntries(Map.entry("coal", 4.0),
            Map.entry("raw_copper", 3.0), Map.entry("raw_iron", 10.0), Map.entry("iron_ore", 10.0),
            Map.entry("deepslate_iron_ore", 10.0), Map.entry("raw_gold", 20.0), Map.entry("gold_ore", 20.0),
            Map.entry("deepslate_gold_ore", 20.0), Map.entry("redstone", 4.0), Map.entry("lapis_lazuli", 6.0),
            Map.entry("quartz", 6.0), Map.entry("emerald", 50.0), Map.entry("diamond", 100.0),
            Map.entry("ancient_debris", 250.0), Map.entry("ender_pearl", 30.0), Map.entry("blaze_rod", 30.0),
            Map.entry("netherite_upgrade_smithing_template", 200.0));

    private record Rule(Item out, int count, List<List<Item>> in) {}

    static boolean banned(Item item) {
        return item instanceof SpawnEggItem || BANNED.contains(BuiltInRegistries.ITEM.getKey(item).getPath());
    }

    static Map<ResourceLocation, Double> compute(MinecraftServer server) {
        List<Rule> rules = new ArrayList<>();
        for (RecipeHolder<?> holder : server.getRecipeManager().getRecipes()) {
            Recipe<?> r = holder.value();
            RecipeType<?> t = r.getType();
            if (r instanceof SmithingTrimRecipe || !(t == RecipeType.CRAFTING || t == RecipeType.SMELTING
                    || t == RecipeType.BLASTING || t == RecipeType.SMOKING || t == RecipeType.CAMPFIRE_COOKING
                    || t == RecipeType.STONECUTTING || t == RecipeType.SMITHING)) continue;
            ItemStack out = r.getResultItem(server.registryAccess());
            if (out.isEmpty()) continue;
            List<List<Item>> in = new ArrayList<>();
            if (r instanceof SmithingRecipe s) {
                in.add(BuiltInRegistries.ITEM.stream().filter(i -> s.isBaseIngredient(new ItemStack(i))).toList());
                in.add(BuiltInRegistries.ITEM.stream().filter(i -> s.isAdditionIngredient(new ItemStack(i))).toList());
            } else {
                for (Ingredient ing : r.getIngredients())
                    if (!ing.isEmpty()) in.add(Arrays.stream(ing.getItems()).map(ItemStack::getItem).toList());
            }
            if (!in.isEmpty()) rules.add(new Rule(out.getItem(), out.getCount(), in));
        }
        Set<Item> craftable = new HashSet<>();
        rules.forEach(r -> craftable.add(r.out));
        Map<Item, Double> v = new HashMap<>();
        Set<Item> pinned = new HashSet<>();
        for (Item item : BuiltInRegistries.ITEM) {
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
            Double raw = id.getNamespace().equals("minecraft") ? RAW.get(id.getPath()) : null;
            if (raw != null) { v.put(item, raw); pinned.add(item); }
            else if (!craftable.contains(item)) v.put(item, rarity(item));
        }
        relax(rules, v, pinned);
        BuiltInRegistries.ITEM.forEach(i -> v.putIfAbsent(i, rarity(i))); // pure recipe cycles
        relax(rules, v, pinned);

        Map<String, Double> per = new HashMap<>();
        for (String line : UpgraderMod.MULTIPLIERS.get()) {
            String[] kv = line.split("=");
            per.put(kv[0].trim(), Double.parseDouble(kv[1].trim()));
        }
        Map<ResourceLocation, Double> result = new HashMap<>();
        v.forEach((item, value) -> {
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
            if (!banned(item)) result.put(id, value * UpgraderMod.GLOBAL.get() * per.getOrDefault(id.toString(), 1.0));
        });
        return result;
    }

    private static void relax(List<Rule> rules, Map<Item, Double> v, Set<Item> pinned) {
        boolean changed = true;
        for (int pass = 0; changed && pass < 30; pass++) {
            changed = false;
            for (Rule r : rules) {
                if (pinned.contains(r.out)) continue;
                double sum = 0;
                for (List<Item> options : r.in)
                    sum += options.stream().filter(v::containsKey).mapToDouble(v::get).min().orElse(Double.NaN);
                double price = sum / r.count;
                if (price < v.getOrDefault(r.out, Double.MAX_VALUE) - 1e-6) { v.put(r.out, price); changed = true; }
            }
        }
    }

    private static double rarity(Item item) {
        return switch (new ItemStack(item).getRarity()) {
            case COMMON -> 1; case UNCOMMON -> 16; case RARE -> 64; default -> 256;
        };
    }

    /** Price of the staked stack; 0 means it cannot be staked. */
    static double of(ItemStack s, Map<ResourceLocation, Double> map) {
        if (s.isEmpty() || s.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY)
                .nonEmptyStream().findAny().isPresent()
                || !s.getOrDefault(DataComponents.BUNDLE_CONTENTS, BundleContents.EMPTY).isEmpty()) return 0;
        double unit = map.getOrDefault(BuiltInRegistries.ITEM.getKey(s.getItem()), 0.0);
        double left = s.isDamageableItem() ? 1.0 - (double) s.getDamageValue() / s.getMaxDamage() : 1;
        return unit * s.getCount() * left;
    }

    static float chance(double stake, double price) {
        return (float) Math.max(0.001, Math.min(0.9, 0.9 * stake / price));
    }
}
