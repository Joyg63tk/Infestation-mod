package com.joyg63tk.jginfest.block.entity;

import com.joyg63tk.jginfest.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Contents of a resin cocoon: fixed items (mineral stockpiles) and/or a loot table rolled when it breaks
 * (scavenger stashes, larders).
 */
public class ResinCocoonBlockEntity extends BlockEntity {
    public static final int SIZE = 27;
    private final NonNullList<ItemStack> items = NonNullList.withSize(SIZE, ItemStack.EMPTY);
    @Nullable
    private ResourceKey<LootTable> lootTable;
    private long lootSeed;

    public ResinCocoonBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.RESIN_COCOON.get(), pos, state);
    }

    public void setLootTable(ResourceKey<LootTable> table, long seed) {
        this.lootTable = table;
        this.lootSeed = seed;
        setChanged();
    }

    /** Adds a stack to the first free slot. Extra stacks past the cocoon's size are dropped. */
    public void addItem(ItemStack stack) {
        for (int i = 0; i < SIZE; i++) {
            if (items.get(i).isEmpty()) {
                items.set(i, stack);
                setChanged();
                return;
            }
        }
    }

    /** Empties the cocoon, rolling its loot table if it has one. */
    public List<ItemStack> takeContents(ServerLevel level) {
        List<ItemStack> out = new ArrayList<>();
        if (lootTable != null) {
            LootTable table = level.getServer().reloadableRegistries().getLootTable(lootTable);
            LootParams params = new LootParams.Builder(level)
                    .withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(worldPosition))
                    .create(LootContextParamSets.CHEST);
            out.addAll(table.getRandomItems(params, lootSeed));
            lootTable = null;
        }
        for (int i = 0; i < SIZE; i++) {
            if (!items.get(i).isEmpty()) out.add(items.get(i));
            items.set(i, ItemStack.EMPTY);
        }
        setChanged();
        return out;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ContainerHelper.saveAllItems(tag, items, registries);
        if (lootTable != null) {
            tag.putString("LootTable", lootTable.location().toString());
            tag.putLong("LootTableSeed", lootSeed);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        ContainerHelper.loadAllItems(tag, items, registries);
        if (tag.contains("LootTable")) {
            ResourceLocation id = ResourceLocation.tryParse(tag.getString("LootTable"));
            lootTable = id == null ? null : ResourceKey.create(Registries.LOOT_TABLE, id);
            lootSeed = tag.getLong("LootTableSeed");
        }
    }
}
