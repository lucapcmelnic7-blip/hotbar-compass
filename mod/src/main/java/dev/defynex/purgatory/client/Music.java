package dev.defynex.purgatory.client;

import dev.defynex.purgatory.Purgatory;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.AbstractSoundInstance;
import net.minecraft.client.sound.SoundInstance;
import net.minecraft.sound.SoundCategory;
import net.minecraft.util.Identifier;

/** Plays a sector's song in full, on repeat, for as long as you're in that sector. */
public final class Music {
	private Music() {}

	private static String track = "";
	private static Track loop;
	private static int age = 0;

	static final class Track extends AbstractSoundInstance {
		Track(String name, boolean repeat) {
			super(Identifier.of(Purgatory.MOD_ID, "music." + name), SoundCategory.MUSIC, SoundInstance.createRandom());
			this.repeat = repeat;
			this.repeatDelay = 0;
			this.relative = true;
			this.attenuationType = SoundInstance.AttenuationType.NONE;
			this.volume = 1f;
		}
	}

	public static void play(String name) {
		if (name.equals(track)) return;
		stop();
		track = name;
		if (name.isEmpty()) return;
		age = 0;
		// the whole song, start to finish, then again from the top
		loop = new Track(name, true);
		MinecraftClient.getInstance().getSoundManager().play(loop);
	}

	private static void stop() {
		var sm = MinecraftClient.getInstance().getSoundManager();
		if (loop != null) sm.stop(loop);
		loop = null;
		track = "";
	}

	public static void tick(MinecraftClient mc) {
		if (track.isEmpty()) return;
		mc.getMusicTracker().stop(); // vanilla music never plays over ours
		age++;
		// if the sound engine dropped it (e.g. after a reload), start it again
		if (loop != null && age % 100 == 0 && !mc.getSoundManager().isPlaying(loop)) {
			loop = new Track(track, true);
			mc.getSoundManager().play(loop);
		}
	}
}
