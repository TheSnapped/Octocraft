package dev.octocraft.client;

import dev.octocraft.item.Drink;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

/** What drink does to the drinker's own screen: from merry on the sight sways and the feet wander (item.Drink). */
public final class DrunkClient {
    private DrunkClient() {}

    private static float strength;

    public static void camera(ViewportEvent.ComputeCameraAngles ev) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || ev.getCamera().getEntity() != mc.player) return;
        float want = Math.max(0, Drink.level(mc.player) - 1) * mc.options.screenEffectScale().get().floatValue();
        strength += (want - strength) * 0.01f;
        if (strength < 0.02f) return;
        double t = (mc.player.tickCount + ev.getPartialTick()) / 20.0;
        ev.setRoll(ev.getRoll() + (float) Math.sin(t * 1.1) * 2.2f * strength);
        ev.setYaw(ev.getYaw() + (float) Math.sin(t * 0.7 + 1) * 1.3f * strength);
        ev.setPitch(ev.getPitch() + (float) Math.sin(t * 0.9 + 2) * 0.8f * strength);
    }

    public static void feet(MovementInputUpdateEvent ev) {
        int lv = Drink.level(ev.getEntity());
        if (lv < 3 || ev.getEntity().getAbilities().flying || ev.getInput().forwardImpulse == 0 && ev.getInput().leftImpulse == 0) return;
        double t = ev.getEntity().tickCount / 20.0;
        ev.getInput().leftImpulse = Mth.clamp(ev.getInput().leftImpulse + (float) (Math.sin(t * 1.7) + 0.6 * Math.sin(t * 0.6 + 1)) * 0.22f * (lv - 2), -1, 1);
    }
}
