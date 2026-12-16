package dev.octocraft.war;

import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** a hand grenade: right click to pull the pin and throw it (it bursts about four seconds later) */
public class GrenadeItem extends Item {
    public GrenadeItem(Properties props) { super(props); }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player p, InteractionHand hand) {
        ItemStack stack = p.getItemInHand(hand);
        level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.SNOWBALL_THROW, SoundSource.PLAYERS, 0.6f, 0.6f);
        if (!level.isClientSide) {
            GrenadeEntity g = new GrenadeEntity(level, p);
            g.setItem(stack.copyWithCount(1));
            g.shootFromRotation(p, p.getXRot(), p.getYRot(), 0, 1.1f, 1.5f);
            level.addFreshEntity(g);
        }
        p.getCooldowns().addCooldown(this, 20);
        stack.consume(1, p);
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }
}
