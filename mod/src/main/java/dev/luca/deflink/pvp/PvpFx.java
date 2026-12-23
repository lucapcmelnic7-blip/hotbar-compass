package dev.luca.deflink.pvp;

import dev.luca.deflink.config.Config;
import dev.luca.deflink.sound.CustomSounds;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;

import java.util.List;

/** What you feel in a fight: a combo counter, your own sounds for hits, and music that starts with the fight. */
public final class PvpFx {
	private PvpFx() {}

	/** What can have its own sound. */
	public static final String[][] EVENTS = {{"hit", "Your hit", "minecraft:iron_sword"}, {"crit", "Your crit", "minecraft:diamond_sword"}, {"pop", "Their totem pops", "minecraft:totem_of_undying"}, {"kill", "You win the fight", "minecraft:nether_star"}, {"hurt", "You get hit", "minecraft:redstone"}};
	/** Ready-made sets, in the order of the events. */
	public static final Object[][] PACKS = {
			{"Off", "", "", "", "", ""},
			{"Soft", "minecraft:entity.experience_orb.pickup", "minecraft:block.amethyst_block.chime", "minecraft:block.bell.use", "minecraft:entity.player.levelup", ""},
			{"Arcade", "minecraft:block.note_block.bit", "minecraft:block.note_block.pling", "minecraft:block.note_block.chime", "minecraft:ui.toast.challenge_complete", ""},
			{"Bones", "minecraft:block.bone_block.break", "minecraft:entity.skeleton.hurt", "minecraft:block.glass.break", "minecraft:entity.wither.break_block", ""},
			{"Heavy", "minecraft:block.netherite_block.hit", "minecraft:block.anvil.land", "minecraft:entity.generic.explode", "minecraft:entity.lightning_bolt.thunder", ""},
			{"Bubbles", "minecraft:block.bubble_column.bubble_pop", "minecraft:entity.item.pickup", "minecraft:entity.puffer_fish.blow_out", "minecraft:entity.axolotl.splash", ""}};

	public static String pack() {
		var m = Config.get().hitSounds;
		for (Object[] p : PACKS) { boolean same = true; for (int i = 0; i < EVENTS.length; i++) same &= m.getOrDefault(EVENTS[i][0], "").equals(p[i + 1]); if (same) return (String) p[0]; }
		return "Your own";
	}
	public static void usePack(Object[] p) { for (int i = 0; i < EVENTS.length; i++) Config.get().hitSounds.put(EVENTS[i][0], (String) p[i + 1]); Config.save(); }

	/** A sound of the game, or "file:name" from the Deflink folder. */
	public static void play(String event, float pitch) {
		Config c = Config.get();
		String s = c.hitSounds.getOrDefault(event, "");
		if (s.isEmpty()) return;
		MinecraftClient mc = MinecraftClient.getInstance();
		if (s.startsWith("file:")) { CustomSounds.playFile(s.substring(5), c.hitVolume * mc.options.getSoundVolume(SoundCategory.MASTER), pitch); return; }
		Identifier id = Identifier.tryParse(s);
		if (id != null) mc.getSoundManager().play(PositionedSoundInstance.master(SoundEvent.of(id), Math.max(0.5f, Math.min(2, pitch)), c.hitVolume));
	}

	// ------------------------------------------------------------------ what happens

	private static int combo, best, shown;
	private static long lastHit, changedAt, brokenAt;
	/** A hit waits a tick for the little stars that say it was a crit. */
	private static int pending, victim;
	private static boolean crit;

	static void mine(int victimId) { pending = 2; crit = false; victim = victimId; }
	static void crit(int id) { if (pending > 0 && id == victim) crit = true; }

	/** Another player hit me. */
	static void hurt() {
		play("hurt", 1);
		if (combo >= 3) brokenAt = System.currentTimeMillis();
		combo = 0;
	}

	static void pop(boolean byMe) { if (byMe) play("pop", 1); }
	public static void kill() { play("kill", 1); }

	public static void tick(MinecraftClient mc) {
		long now = System.currentTimeMillis();
		if (mc.world == null) { combo = 0; pending = 0; }
		if (pending > 0 && --pending == 0) {
			combo = now - lastHit > 3500 ? 1 : combo + 1;
			shown = combo;
			best = Math.max(best, combo);
			lastHit = changedAt = now;
			// climbs with the combo, a note at a time
			play(crit ? "crit" : "hit", (float) Math.pow(2, Math.min(12, combo - 1) / 12.0) * 0.85f);
		}
		if (combo > 0 && now - lastHit > 3500) { if (combo >= 3) brokenAt = now; combo = 0; }
		music(mc, now);
	}

	public static void render(DrawContext ctx) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (!Config.get().comboCounter || mc.options.hudHidden || Config.get().panicHidden || mc.player == null) return;
		long now = System.currentTimeMillis();
		boolean broken = combo < 2 && now - brokenAt < 700;
		if (combo < 2 && !broken) return;
		float t = Math.min(1, (now - changedAt) / 160f), size = 1.4f + Math.min(1.2f, shown * 0.08f) + (broken ? 0 : (1 - t) * 0.7f);
		int col = broken ? 0x9A9CA4 : shown >= 10 ? 0xE46BFF : shown >= 7 ? 0xFF5A4A : shown >= 5 ? 0xFF9A3C : shown >= 3 ? 0xFFD24A : 0xFFFFFF;
		int a = broken ? (int) (255 * (1 - (now - brokenAt) / 700f)) : 255;
		if (a < 10) return;
		int x = ctx.getScaledWindowWidth() / 2 + 14, y = ctx.getScaledWindowHeight() / 2 - 20;
		var m = ctx.getMatrices();
		m.pushMatrix();
		m.translate(x, y + (broken ? (now - brokenAt) / 60f : 0));
		m.scale(size, size);
		ctx.drawText(mc.textRenderer, shown + "x", 0, 0, a << 24 | col, true);
		m.popMatrix();
		// how long it still counts
		if (!broken) ctx.fill(x, y + (int) (10 * size), x + (int) (26 * Math.max(0, 1 - (now - lastHit) / 3500f)), y + (int) (10 * size) + 1, 0xC0000000 | col);
	}

	// ------------------------------------------------------------------ music

	private static int source;
	private static float gain;
	private static boolean loading, wanted;
	private static String playing = "";
	private static long testUntil;

	public static boolean testing() { return System.currentTimeMillis() < testUntil; }
	public static void test() { testUntil = testing() ? 0 : System.currentTimeMillis() + 12_000; }
	/** The song that's on, or "". */
	public static String playing() { return source == 0 ? "" : playing; }

	private static void music(MinecraftClient mc, long now) {
		Config c = Config.get();
		List<String> songs = c.fightSongs;
		wanted = !songs.isEmpty() && c.fightMusic && (testing() || mc.world != null && Fights.hot());
		if (wanted && source == 0 && !loading) {
			loading = true;
			String s = songs.get((int) (Math.random() * songs.size()));
			dev.luca.deflink.net.StandIn.background(() -> {
				int b = CustomSounds.song(s);
				mc.execute(() -> {
					loading = false;
					if (b == 0) { c.fightSongs.remove(s); Config.save(); dev.luca.deflink.team.TeamStore.get().notice("The song " + s + " couldn't be played"); return; }
					if (!wanted) { CustomSounds.free(0, b); return; }
					source = CustomSounds.loop(b, 0);
					playing = s;
					gain = 0;
				});
			});
		}
		if (source == 0) return;
		if (wanted) mc.getMusicTracker().stop(); // the game's own music makes room
		gain = Math.max(0, Math.min(1, gain + (wanted ? 0.04f : -0.02f)));
		if (gain <= 0 && !wanted || !CustomSounds.volume(source, gain * c.fightMusicVolume * mc.options.getSoundVolume(SoundCategory.MASTER))) { CustomSounds.free(source, -1); source = 0; }
	}
}
