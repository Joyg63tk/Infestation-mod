package com.joyg63tk.jginfest.hive;

import com.joyg63tk.jginfest.Infestation;
import com.joyg63tk.jginfest.InfestationConfig;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.loot.LootTable;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Reads the mineral and loot table lists from the config. */
public final class HiveLoot {
    private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();

    private HiveLoot() {}

    /** A mineral stockpile entry: either a set of blocks (piled in heaps) or a set of items (packed in cocoons). */
    public record Mineral(List<Block> blocks, List<Item> items, int weight, int min, int max) {
        public boolean isBlock() {
            return !blocks.isEmpty();
        }
    }

    public record LootEntry(ResourceKey<LootTable> table, int weight) {}

    public static List<Mineral> minerals(int tier) {
        List<Mineral> out = new ArrayList<>();
        for (String raw : InfestationConfig.minerals(tier)) {
            Mineral m = parseMineral(raw);
            if (m != null) out.add(m);
        }
        return out;
    }

    public static List<LootEntry> lootTables(int tier) {
        List<LootEntry> out = new ArrayList<>();
        for (String raw : InfestationConfig.loot(tier)) {
            String[] parts = raw.split(",");
            ResourceLocation id = ResourceLocation.tryParse(parts[0].trim());
            if (id == null) {
                warn(raw, "not a valid loot table id");
                continue;
            }
            int weight = parts.length > 1 ? parseInt(parts[1], 1) : 1;
            if (weight > 0) out.add(new LootEntry(ResourceKey.create(Registries.LOOT_TABLE, id), weight));
        }
        return out;
    }

    @Nullable
    private static Mineral parseMineral(String raw) {
        String[] parts = raw.split(",");
        String idText = parts[0].trim();
        boolean tag = idText.startsWith("#");
        ResourceLocation id = ResourceLocation.tryParse(tag ? idText.substring(1) : idText);
        if (id == null) {
            warn(raw, "not a valid id");
            return null;
        }
        List<Block> blocks = new ArrayList<>();
        List<Item> items = new ArrayList<>();
        if (tag) {
            BuiltInRegistries.BLOCK.getTag(TagKey.create(Registries.BLOCK, id))
                    .ifPresent(set -> set.stream().map(Holder::value).forEach(blocks::add));
            if (blocks.isEmpty()) {
                BuiltInRegistries.ITEM.getTag(TagKey.create(Registries.ITEM, id))
                        .ifPresent(set -> set.stream().map(Holder::value).forEach(items::add));
            }
        } else {
            BuiltInRegistries.BLOCK.getOptional(id).filter(b -> b != Blocks.AIR).ifPresent(blocks::add);
            if (blocks.isEmpty()) BuiltInRegistries.ITEM.getOptional(id).filter(i -> i != Items.AIR).ifPresent(items::add);
        }
        if (blocks.isEmpty() && items.isEmpty()) {
            warn(raw, "no block, item or tag with that id is loaded");
            return null;
        }
        boolean isBlock = !blocks.isEmpty();
        int weight = parts.length > 1 ? parseInt(parts[1], 1) : 1;
        int min = parts.length > 2 ? parseInt(parts[2], 1) : (isBlock ? 4 : 2);
        int max = parts.length > 3 ? parseInt(parts[3], min) : (isBlock ? 8 : 6);
        if (weight <= 0) return null;
        return new Mineral(blocks, items, weight, Math.max(1, min), Math.max(Math.max(1, min), max));
    }

    private static int parseInt(String s, int fallback) {
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static void warn(String raw, String why) {
        if (WARNED.add(raw)) Infestation.LOGGER.warn("Hive config entry '{}' skipped: {}", raw, why);
    }

    @Nullable
    public static <T> T pickWeighted(List<T> entries, java.util.function.ToIntFunction<T> weight, Random rnd) {
        int total = 0;
        for (T e : entries) total += weight.applyAsInt(e);
        if (total <= 0) return null;
        int pick = rnd.nextInt(total);
        for (T e : entries) {
            pick -= weight.applyAsInt(e);
            if (pick < 0) return e;
        }
        return null;
    }

    /**
     * What a structure's heart drops: as many picks from the structure's config list as the hive's tier allows
     * (lootRollsPerTier).
     */
    public static List<ItemStack> infrastructureDrops(InfrastructureType type, int tier, Random rnd) {
        List<? extends Integer> rollsPerTier = InfestationConfig.INFRASTRUCTURE_LOOT_ROLLS.get();
        int rolls = rollsPerTier.isEmpty() ? 2 : rollsPerTier.get(Math.max(0, Math.min(tier, rollsPerTier.size()) - 1));
        return rollList(InfestationConfig.infrastructureLoot(type), rolls, rnd);
    }

    /** {@code rolls} weighted picks from an 'id,weight,min,max' config list. */
    public static List<ItemStack> rollList(List<? extends String> list, int rolls, Random rnd) {
        List<Mineral> entries = new ArrayList<>();
        for (String raw : list) {
            Mineral m = parseMineral(raw);
            if (m != null) entries.add(m);
        }
        List<ItemStack> out = new ArrayList<>();
        for (int i = 0; i < rolls; i++) {
            Mineral m = pickWeighted(entries, Mineral::weight, rnd);
            if (m == null) break;
            Item item = m.isBlock() ? m.blocks().get(rnd.nextInt(m.blocks().size())).asItem()
                    : m.items().get(rnd.nextInt(m.items().size()));
            if (item == Items.AIR) continue;
            int count = m.min() + rnd.nextInt(m.max() - m.min() + 1);
            out.add(new ItemStack(item, Math.min(count, item.getDefaultMaxStackSize())));
        }
        return out;
    }

    public static ItemStack stackOf(Mineral m, Random rnd) {
        Item item = m.items().get(rnd.nextInt(m.items().size()));
        int count = m.min() + rnd.nextInt(m.max() - m.min() + 1);
        return new ItemStack(item, Math.min(count, item.getDefaultMaxStackSize()));
    }
}
