package dev.octocraft.client.gun;

import com.mojang.blaze3d.platform.InputConstants;
import dev.octocraft.Octocraft;
import dev.octocraft.network.OctoNetwork;
import dev.octocraft.registry.ModItems;
import dev.octocraft.registry.ModSounds;
import dev.octocraft.war.GunFire;
import dev.octocraft.war.GunItem;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/**
 * The player's side of the hand-held weapons: left mouse fires (held for automatic fire, a fresh press per round
 * for a bolt-action), right mouse aims down the sights (the view narrows, the crosshair goes, the gun comes up to
 * the eye), R reloads. Recoil kicks the view; the bolt and magazine animate (see GunRenderer). The server decides
 * what is hit and keeps the magazine count; the client predicts the count so automatic fire is smooth.
 */
@EventBusSubscriber(modid = Octocraft.MOD_ID, value = Dist.CLIENT)
public final class GunClient {
    public static final KeyMapping RELOAD = new KeyMapping("key.octocraft.reload", InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_R, "key.categories.octocraft");

    public static final KeyMapping BAYONET = new KeyMapping("key.octocraft.bayonet", InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_X, "key.categories.octocraft");

    private static float aim, prevAim, kick, prevKick;
    private static int tick, nextFire, boltAt = -100, reloadAt = -1000, reloadLen = 1, thrustAt = -100, fixAt = -100;
    private static int lastSynced = -1, firedSince;
    private static boolean wasDown, magInPlayed = true;
    private static GunItem.Spec boltSpec = GunItem.Spec.RIFLE;
    /** devtest: hold the aim / the trigger / ask for a reload without the mouse */
    public static boolean devAim, devTrigger, devReload;

    /** the gun in the local player's main hand, or null */
    public static GunItem held() {
        var p = Minecraft.getInstance().player;
        return p != null && p.getMainHandItem().getItem() instanceof GunItem g ? g : null;
    }

    public static float aim(float pt) { return prevAim + (aim - prevAim) * pt; }

    public static float kick(float pt) { return prevKick + (kick - prevKick) * pt; }

    /** how far back the bolt is, 0-1: a bolt-action is worked by hand after the shot, the others blow back */
    public static float bolt(float pt) {
        float t = tick - boltAt + pt;
        if (boltSpec == GunItem.Spec.RIFLE || boltSpec == GunItem.Spec.MAGAZINE || boltSpec == GunItem.Spec.MARKSMAN) {
            if (t < 5 || t > 19) return 0;
            float u = (t - 5) / 14f;
            return (float) Math.sin(u * Math.PI);
        }
        return t < 0 || t > 2 ? 0 : 1 - Math.abs(t - 1);
    }

    /** the gun driven forward in a thrust, 0-1 */
    public static float thrust(float pt) {
        float t = (tick - thrustAt + pt) / 10f;
        return t < 0 || t > 1 ? 0 : t < 0.3f ? t / 0.3f : 1 - (t - 0.3f) / 0.7f;
    }

    /** the gun tipped while the bayonet goes on or off, 0-1 */
    public static float fixing(float pt) {
        float t = (tick - fixAt + pt) / 16f;
        return t < 0 || t > 1 ? 0 : (float) Math.sin(t * Math.PI);
    }

    /** is the trigger finger's click a thrust: the bayonet is on and someone is in reach, or he runs, or the gun is empty; with no bayonet only a blow at someone close */
    private static boolean handToHand(Minecraft mc, ItemStack stack) {
        boolean near = mc.hitResult instanceof net.minecraft.world.phys.EntityHitResult h && h.getEntity() instanceof net.minecraft.world.entity.LivingEntity;
        boolean empty = predictedRounds(stack) <= 0;
        return GunItem.bayonet(stack) ? near || empty || mc.player.isSprinting() : near && empty;
    }

    /** the reload so far, 0-1 (1 or more: none under way) */
    public static float reload(float pt) {
        return Math.min(1f, (tick - reloadAt + pt) / reloadLen);
    }

    /** how far the magazine is out, 0 (seated) to 1 (gone) */
    public static float magazine(float pt) {
        float r = reload(pt);
        if (r >= 1) return 0;
        if (r < 0.2f) return r / 0.2f;
        if (r < 0.55f) return 1;
        if (r < 0.75f) return 1 - (r - 0.55f) / 0.2f;
        return 0;
    }

    public static int predictedRounds(ItemStack stack) {
        return Math.max(0, GunItem.rounds(stack) - firedSince);
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        tick++;
        prevAim = aim;
        prevKick = kick;
        kick *= 0.6f;
        GunItem gun = held();
        if (gun == null || mc.player == null) {
            aim = Math.max(0, aim - 0.25f);
            wasDown = false;
            return;
        }
        ItemStack stack = mc.player.getMainHandItem();
        int synced = GunItem.rounds(stack);
        if (synced != lastSynced) {
            lastSynced = synced;
            firedSince = 0;
        }
        boolean free = mc.screen == null && (mc.mouseHandler.isMouseGrabbed() || devAim || devTrigger || devReload);
        boolean reloading = reload(0) < 1;
        boolean aiming = free && (mc.options.keyUse.isDown() || devAim) && !reloading && !mc.player.isSprinting();
        aim = aiming ? Math.min(1, aim + 0.2f) : Math.max(0, aim - 0.25f);
        if (aim > 0.5f) mc.player.setSprinting(false);
        if (!magInPlayed && reload(0) > 0.7f) {
            magInPlayed = true;
            mc.player.level().playLocalSound(mc.player.getX(), mc.player.getEyeY(), mc.player.getZ(), (mc.player.getMainHandItem().getItem() instanceof dev.octocraft.war.GunItem g && g.spec.muzzle()
                    ? ModSounds.RAMROD.get() : ModSounds.MAG_IN.get()), SoundSource.PLAYERS, 0.8f, 1f, false);
        }
        if (devReload) {
            devReload = false;
            if (!reloading) startReload(mc, gun, stack);
        }
        while (RELOAD.consumeClick()) {
            if (!reloading && free) startReload(mc, gun, stack);
        }
        while (BAYONET.consumeClick()) {
            if (!reloading && free && tick >= nextFire && gun.bayonetKind(stack) != null) {
                PacketDistributor.sendToServer(new OctoNetwork.GunAction(GunFire.BAYONET, 0));
                fixAt = tick;
                nextFire = tick + 16;
            }
        }
        boolean down = free && (mc.options.keyAttack.isDown() || devTrigger);
        GunItem.Spec s = gun.spec(stack);
        if (down && !reloading && tick >= nextFire && (s.auto || !wasDown)) {
            if (aim < 0.5f && handToHand(mc, stack)) {
                PacketDistributor.sendToServer(new OctoNetwork.GunAction(GunFire.THRUST, 0));
                thrustAt = tick;
                nextFire = tick + 14;
            } else if (predictedRounds(stack) > 0) {
                PacketDistributor.sendToServer(new OctoNetwork.GunAction(GunFire.FIRE, aim > 0.5f ? 1 : 0));
                firedSince++;
                nextFire = tick + s.interval;
                boltAt = tick;
                boltSpec = s;
                float r = s.recoil * (aim > 0.5f ? 0.55f : 1f) * (mc.player.isCrouching() ? 0.75f : 1f);
                mc.player.setXRot(mc.player.getXRot() - r);
                mc.player.setYRot(mc.player.getYRot() + (mc.player.getRandom().nextFloat() - 0.5f) * r * 0.5f);
                kick = 1;
            } else if (!wasDown) {
                PacketDistributor.sendToServer(new OctoNetwork.GunAction(GunFire.FIRE, 0));      // the click of an empty gun
                nextFire = tick + 6;
            }
        }
        wasDown = down;
    }

    private static void startReload(Minecraft mc, GunItem gun, ItemStack stack) {
        if (predictedRounds(stack) >= gun.spec.magazine) return;
        var ammo = ModItems.SMALL_ARMS_AMMO.get();
        if (!mc.player.isCreative() && !mc.player.getInventory().hasAnyMatching(st -> st.is(ammo))) {
            mc.player.displayClientMessage(Component.translatable("message.octocraft.gun.no_ammo", new ItemStack(ammo).getHoverName()), true);
            return;
        }
        PacketDistributor.sendToServer(new OctoNetwork.GunAction(GunFire.RELOAD, 0));
        reloadAt = tick;
        reloadLen = gun.spec(stack).reload;
        nextFire = tick + gun.spec(stack).reload;
        magInPlayed = false;
    }

    /** the mouse buttons are the trigger and the aim: no punching, breaking or placing with a gun in hand */
    @SubscribeEvent
    static void click(InputEvent.InteractionKeyMappingTriggered e) {
        if (held() == null || e.getHand() != net.minecraft.world.InteractionHand.MAIN_HAND) return;
        if (e.isAttack() || e.isUseItem()) {
            e.setCanceled(true);
            e.setSwingHand(false);
        }
    }

    @SubscribeEvent
    static void fov(ViewportEvent.ComputeFov e) {
        GunItem g = held();
        if (g == null || !e.usedConfiguredFov()) return;
        float a = aim((float) e.getPartialTick());
        float zoom = g.spec == GunItem.Spec.MARKSMAN ? (scoped((float) e.getPartialTick()) ? 0.75f : 0.3f)
                : g.spec == GunItem.Spec.RIFLE || g.spec == GunItem.Spec.MAGAZINE ? 0.3f : 0.15f;
        e.setFOV(e.getFOV() * (1 - a * zoom));
    }

    /** looking through a telescope: a marksman rifle aimed all the way in (the gun is hidden, the scope drawn) */
    public static boolean scoped(float pt) {
        GunItem g = held();
        return g != null && g.spec == GunItem.Spec.MARKSMAN && aim(pt) > 0.92f && Minecraft.getInstance().options.getCameraType().isFirstPerson();
    }

    /** the view through the scope: a round field, black round it, a post and crosshair reticle (German style posts) */
    @SubscribeEvent
    static void scopeView(net.neoforged.neoforge.client.event.RenderGuiEvent.Pre e) {
        if (!scoped(e.getPartialTick().getGameTimeDeltaPartialTick(false))) return;
        var g = e.getGuiGraphics();
        int w = g.guiWidth(), h = g.guiHeight(), cx = w / 2, cy = h / 2, r = (int) (h * 0.46);
        int black = 0xFF000000;
        g.fill(0, 0, w, cy - r, black);
        g.fill(0, cy + r, w, h, black);
        for (int y = cy - r; y < cy + r; y++) {                          // the round edge, a row at a time
            int half = (int) Math.sqrt(Math.max(0, (double) r * r - (double) (y - cy + 0.5) * (y - cy + 0.5)));
            g.fill(0, y, cx - half, y + 1, black);
            g.fill(cx + half, y, w, y + 1, black);
        }
        int ring = 0x66000000;                                           // the dark rim inside the tube
        for (int y = cy - r; y < cy + r; y++) {
            int half = (int) Math.sqrt(Math.max(0, (double) r * r - (double) (y - cy + 0.5) * (y - cy + 0.5)));
            int in = (int) Math.sqrt(Math.max(0, (double) (r - 6) * (r - 6) - (double) (y - cy + 0.5) * (y - cy + 0.5)));
            g.fill(cx - half, y, cx - in, y + 1, ring);
            g.fill(cx + in, y, cx + half, y + 1, ring);
        }
        g.fill(cx - r, cy, cx + r, cy + 1, black);                       // the hair across
        g.fill(cx - 2, cy + 1, cx + 2, cy + r, black);                   // the post up from below, pointed at the centre
        g.fill(cx - 1, cy - r, cx, cy - r / 3, black);                   // a thin wire down from the top
        g.fill(cx - r, cy - 1, cx - r / 2, cy + 2, black);               // thick side posts
        g.fill(cx + r / 2, cy - 1, cx + r, cy + 2, black);
    }

    @SubscribeEvent
    static void crosshair(RenderGuiLayerEvent.Pre e) {
        if (e.getName().equals(VanillaGuiLayers.CROSSHAIR) && held() != null && aim(0) > 0.3f) e.setCanceled(true);
    }

    /** rounds left in the magazine and spare ammunition, bottom right */
    @SubscribeEvent
    static void hud(RenderGuiEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        GunItem g = held();
        if (g == null || mc.options.hideGui || mc.screen != null) return;
        ItemStack stack = mc.player.getMainHandItem();
        var ammo = ModItems.SMALL_ARMS_AMMO.get();
        int spare = 0;
        var inv = mc.player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) if (inv.getItem(i).is(ammo)) spare += inv.getItem(i).getCount();
        var gg = e.getGuiGraphics();
        int w = gg.guiWidth(), h = gg.guiHeight();
        int n = predictedRounds(stack);
        String big = n + " / " + g.spec.magazine;
        String small = reload(0) < 1 ? Component.translatable("hud.octocraft.gun.reloading").getString()
                : Component.translatable("hud.octocraft.gun.spare", spare).getString();
        int x = w - 8;
        gg.pose().pushPose();
        gg.pose().translate(x, h - 34, 0);
        gg.pose().scale(1.5f, 1.5f, 1);
        gg.drawString(mc.font, big, -mc.font.width(big), 0, n == 0 ? 0xFFFF5050 : 0xFFFFFFFF, true);
        gg.pose().popPose();
        gg.drawString(mc.font, small, x - mc.font.width(small), h - 18, 0xFFC8C8C8, true);
        String name = dev.octocraft.war.EquipmentItem.clientModel.apply(
                net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(g).getPath());
        if (name != null) gg.drawString(mc.font, name, x - mc.font.width(name), h - 46, 0xFFE0C070, true);
    }

    private GunClient() {}
}
