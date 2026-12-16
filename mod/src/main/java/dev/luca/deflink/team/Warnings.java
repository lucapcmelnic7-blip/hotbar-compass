package dev.luca.deflink.team;

import dev.luca.deflink.config.Config;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.registry.Registries;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;

/** Sound warnings about teammates (low health, totem popped, out of totems, armor, death). */
public final class Warnings {
	private Warnings() {}

	private static float prevHp;
	private static int prevTotems;
	private static long prevPopAt;
	private static int prevArmor;
	private static boolean prevDead;
	private static boolean known;

	static void before(MateState ms) {
		known = ms.receivedAt > 0;
		prevHp = ms.hp;
		prevTotems = ms.totems;
		prevPopAt = ms.popAt;
		prevArmor = ms.lowestArmorPercent();
		prevDead = ms.dead;
	}

	static void after(MateState ms) {
		if (!known) return;
		Config c = Config.get();
		if (ms.dead && !prevDead) {
			died(ms.uuid);
			return;
		}
		if (c.alertLowHp.on && ms.hp <= c.alertLowHp.threshold && prevHp > c.alertLowHp.threshold && !ms.dead) play(c.alertLowHp);
		// a pop is only a pop when their game says so (dropping or storing totems also lowers the count)
		boolean popped = ms.popAt >= 0 ? ms.popAt > prevPopAt && prevPopAt >= 0
				: prevTotems > 0 && ms.totems >= 0 && ms.totems < prevTotems; // older Deflink: best guess
		boolean ranOut = prevTotems > 0 && ms.totems == 0;
		if (ranOut) play(c.alertNoTotems);
		else if (popped) play(c.alertTotemPop);
		int armor = ms.lowestArmorPercent();
		int thr = Math.round(c.alertArmor.threshold * 100);
		if (armor <= thr && prevArmor > thr) play(c.alertArmor);
	}

	private static final java.util.Map<String, Long> DIED_AT = new java.util.HashMap<>();

	/** A teammate died (from their death message or their state): one alert per death. */
	static void died(String uuid) {
		long now = System.currentTimeMillis();
		Long last = DIED_AT.put(uuid, now);
		if (last != null && now - last < 5000) return;
		play(Config.get().alertDied);
	}

	public static void play(Config.Alert a) {
		if (a == null || !a.on || a.sound == null) return;
		playId(a.sound);
	}

	public static void playId(String id) {
		Identifier ident = Identifier.tryParse(id);
		if (ident == null || !Registries.SOUND_EVENT.containsId(ident)) return;
		SoundEvent ev = Registries.SOUND_EVENT.get(ident);
		float vol = Math.max(0.05f, Config.get().alertVolume);
		MinecraftClient.getInstance().getSoundManager().play(PositionedSoundInstance.master(ev, 1.0f, vol));
	}

	/** Sounds offered in the Alerts tab. */
	public static final String[][] SOUNDS = {
			{"Bell", "minecraft:block.bell.use"},
			{"Totem", "minecraft:item.totem.use"},
			{"Bass", "minecraft:block.note_block.bass"},
			{"Pling", "minecraft:block.note_block.pling"},
			{"Chime", "minecraft:block.note_block.chime"},
			{"Hat", "minecraft:block.note_block.hat"},
			{"Anvil", "minecraft:block.anvil.land"},
			{"Wither", "minecraft:entity.wither.death"},
			{"XP", "minecraft:entity.experience_orb.pickup"},
			{"Level up", "minecraft:entity.player.levelup"},
			{"Horn", "minecraft:item.goat_horn.sound.0"},
			{"Glass", "minecraft:block.glass.break"},
	};

	public static String soundName(String id) {
		for (String[] s : SOUNDS) if (s[1].equals(id)) return s[0];
		if (id == null) return "None";
		String n = id.substring(id.lastIndexOf('.') + 1).replace('_', ' ');
		return n.isEmpty() ? id : Character.toUpperCase(n.charAt(0)) + n.substring(1);
	}

	public static String nextSound(String id) {
		for (int i = 0; i < SOUNDS.length; i++) if (SOUNDS[i][1].equals(id)) return SOUNDS[(i + 1) % SOUNDS.length][1];
		return SOUNDS[0][1];
	}
}
