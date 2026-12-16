package dev.octocraft.client;

import dev.octocraft.Octocraft;
import dev.octocraft.client.army.ClientArmy;
import dev.octocraft.registry.ModSounds;
import dev.octocraft.world.Relation;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.sounds.Music;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.event.SelectMusicEvent;
import net.neoforged.neoforge.client.event.sound.PlayStreamingSourceEvent;

/**
 * The music of the period in place of Minecraft's: one set for the main menu, one for the country at peace and a sterner
 * one while its army is fighting (assets/octocraft/sounds/music, recordings free to share: docs/MUSIC_CREDITS.md). The
 * music slider rules it as before. As a piece begins its name and composer stand in the corner for a few seconds.
 */
@EventBusSubscriber(modid = Octocraft.MOD_ID, value = Dist.CLIENT)
public final class PeriodMusic {
    private static final int SECOND = 20;
    private static final Music MENU = new Music(ModSounds.MUSIC_MENU, SECOND, 4 * SECOND, true),
            PEACE = new Music(ModSounds.MUSIC_PEACE, 40 * SECOND, 180 * SECOND, false),
            WAR = new Music(ModSounds.MUSIC_WAR, 10 * SECOND, 60 * SECOND, false);
    /** how long the piece's name stands there (ms) */
    private static final long SHOWN = 8000;
    private static String piece = "";
    private static long since;

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void select(SelectMusicEvent e) {
        Minecraft mc = Minecraft.getInstance();
        if (e.getMusic() == null) return;
        // (a menu piece plays on into the world, and the other way round the world's is cut off)
        e.setMusic(mc.player == null || mc.level == null ? MENU : atWar() ? WAR : PEACE);
    }

    /** one of my nation's divisions is in battle */
    private static boolean atWar() {
        var mine = ClientState.myNation();
        if (mine == null || ClientArmy.BATTLES.isEmpty()) return false;
        for (Object[] b : ClientArmy.BATTLES)
            for (int i = 0; i < 2; i++) {
                var u = ClientArmy.UNITS.get((java.util.UUID) b[i]);
                if (u != null && (u.nation.equals(mine.id) || ClientState.snapshot.relation(mine.id, u.nation) == Relation.ALLIANCE)) return true;
            }
        return false;
    }

    @SubscribeEvent
    static void starts(PlayStreamingSourceEvent e) {
        var sound = e.getSound();
        if (sound.getSource() != SoundSource.MUSIC || !sound.getSound().getLocation().getNamespace().equals(Octocraft.MOD_ID)) return;
        String path = sound.getSound().getLocation().getPath();
        piece = path.substring(path.lastIndexOf('/') + 1);
        since = Util.getMillis();
    }

    @SubscribeEvent
    static void overTheGame(RenderGuiEvent.Post e) {
        var mc = Minecraft.getInstance();
        if (mc.screen == null && !mc.options.hideGui) draw(e.getGuiGraphics());
    }

    @SubscribeEvent
    static void overTheMenu(ScreenEvent.Render.Post e) {
        if (e.getScreen() instanceof OctoTitleScreen) draw(e.getGuiGraphics());
    }

    private static void draw(GuiGraphics g) {
        long t = Util.getMillis() - since;
        if (piece.isEmpty() || t > SHOWN || Minecraft.getInstance().options.getSoundSourceVolume(SoundSource.MUSIC) <= 0) return;
        String key = "music.octocraft." + piece;
        if (!I18n.exists(key)) return;
        var font = Minecraft.getInstance().font;
        float a = Mth.clamp(Math.min(t / 500f, (SHOWN - t) / 900f), 0, 1);
        int alpha = (int) (a * 255);
        if (alpha < 8) return;
        String name = I18n.get(key), by = I18n.get(key + ".by");
        int w = Math.max(font.width(name), font.width(by)) + 22;
        int x = g.guiWidth() - w - 6 + (int) ((1 - a) * 20), y = 6;
        g.fill(x, y, x + w, y + 25, alpha * 0xD0 / 255 << 24 | 0x2A1F16);
        g.renderOutline(x, y, w, 25, alpha << 24 | 0x8A6A36);
        g.drawString(font, "♪", x + 6, y + 8, alpha << 24 | Theme.BRASS & 0xFFFFFF, false);
        g.drawString(font, name, x + 16, y + 4, alpha << 24 | Theme.PAPER & 0xFFFFFF, false);
        g.drawString(font, by, x + 16, y + 14, alpha << 24 | Theme.DIM & 0xFFFFFF, false);
    }

    /** the piece last begun (devtests) */
    static String piece() { return piece; }

    /** begins one of the three sets now: 0 menu, 1 peace, 2 war (devtests) */
    static void begin(int set) {
        piece = "";
        var m = Minecraft.getInstance().getMusicManager();
        m.stopPlaying();
        m.startPlaying(set == 0 ? MENU : set == 1 ? PEACE : WAR);
    }

    private PeriodMusic() {}
}
