package dev.luca.deflink.sound;

import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.MergeClientSoundEvent;

/**
 * Simple Voice Chat add-on (only loaded when SVC is installed): plays the soundboard into SVC, so people on SVC hear
 * it too. Works without holding talk and even while muted, so a clip always plays to its end.
 */
public class SvcSoundboard implements VoicechatPlugin {
	private final Soundboard.Tap tap = new Soundboard.Tap();

	@Override
	public String getPluginId() { return "deflink"; }

	@Override
	public void registerEvents(EventRegistration r) {
		r.registerEvent(MergeClientSoundEvent.class, e -> {
			try {
				short[] part = new short[960]; // 20 ms at 48 kHz, what SVC asks for each time
				if (tap.mix(part, part.length, Soundboard.RATE)) e.mergeAudio(part);
			} catch (Throwable ignored) {}
		});
	}
}
