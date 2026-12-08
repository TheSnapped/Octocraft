package dev.octocraft.vehicle;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.entity.PartEntity;

/** One hitbox along a long vehicle: hits and clicks go to the vehicle. */
public class VehiclePart extends PartEntity<VehicleEntity> {
    private EntityDimensions size = EntityDimensions.scalable(1, 1);

    public VehiclePart(VehicleEntity parent) {
        super(parent);
        refreshDimensions();
    }

    void resize(float width, float height) {
        size = EntityDimensions.scalable(width, height);
        refreshDimensions();
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) { return size; }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}

    @Override
    public boolean isPickable() { return true; }

    /** solid like the vehicle itself (a ship's deck, a parked truck), so people can stand on it */
    @Override
    public boolean canBeCollidedWith() { return getParent().solid(); }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return !isInvulnerableTo(source) && getParent().hurt(source, amount);
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) { return getParent().interact(player, hand); }

    @Override
    public boolean is(Entity entity) { return this == entity || getParent() == entity; }

    @Override
    public ItemStack getPickResult() { return ItemStack.EMPTY; }

    @Override
    public boolean shouldBeSaved() { return false; }
}
