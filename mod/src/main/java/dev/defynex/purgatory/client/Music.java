package dev.defynex.purgatory.client;

import dev.defynex.purgatory.Purgatory;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.AbstractSoundInstance;
import net.minecraft.client.sound.SoundInstance;
import net.minecraft.sound.SoundCategory;
import net.minecraft.util.Identifier;

/** Plays a sector's intro once, then its loop with no gap (the loop is cut to repeat seamlessly). */
public final class Music {
	private Music() {}

	private static String track = "";
	private static Track intro, loop;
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
		intro = new Track(name + "_intro", false);
		MinecraftClient.getInstance().getSoundManager().play(intro);
	}

	private static void stop() {
		var sm = MinecraftClient.getInstance().getSoundManager();
		if (intro != null) sm.stop(intro);
		if (loop != null) sm.stop(loop);
		intro = null;
		loop = null;
		track = "";
	}

	public static void tick(MinecraftClient mc) {
		if (track.isEmpty()) return;
		mc.getMusicTracker().stop();
		var sm = mc.getSoundManager();
		age++;
		if (intro != null && loop == null && age > 40 && !sm.isPlaying(intro)) {
			loop = new Track(track + "_loop", true);
			sm.play(loop);
		}
	}
}
