package com.joyg63tk.jginfest.entity.behemoth;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.entity.PartEntity;
import org.jetbrains.annotations.Nullable;

/** An extra hitbox of a {@link Behemoth}, like the ender dragon's parts. Hits on it hurt the Behemoth and wear the part. */
public class BehemothPart extends PartEntity<Behemoth> {
    private final Hitbox hitbox;
    private final int part;
    private final EntityDimensions size;

    BehemothPart(Behemoth parent, Hitbox hitbox, int part) {
        super(parent);
        this.hitbox = hitbox;
        this.part = part;
        this.size = EntityDimensions.scalable(hitbox.width(), hitbox.height());
        refreshDimensions();
    }

    public Hitbox hitbox() {
        return hitbox;
    }

    /** Index of the body part this belongs to. */
    public int part() {
        return part;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    public boolean isPickable() {
        return getParent().canHit(hitbox);
    }

    @Override
    @Nullable
    public ItemStack getPickResult() {
        return getParent().getPickResult();
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return getParent().canHit(hitbox) && !isInvulnerableTo(source) && getParent().hurtPart(this, source, amount);
    }

    /** Whoever it carries can fight back. */
    @Override
    public boolean canRiderInteract() {
        return true;
    }

    @Override
    public boolean is(Entity entity) {
        return this == entity || getParent() == entity;
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        return size;
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }
}
