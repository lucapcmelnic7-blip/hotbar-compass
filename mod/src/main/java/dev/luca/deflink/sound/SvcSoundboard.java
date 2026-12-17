package dev.luca.deflink.sound;

import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.events.ClientSoundEvent;
import de.maxhenkel.voicechat.api.events.EventRegistration;

/**
 * Simple Voice Chat add-on (only loaded when SVC is installed): mixes the soundboard into
 * your SVC microphone audio, so people on SVC hear it too. SVC only sends while your mic is
 * sending (push-to-talk held, or voice activation picking you up).
 */
public class SvcSoundboard implements VoicechatPlugin {
	private final Soundboard.Tap tap = new Soundboard.Tap();

	@Override
	public String getPluginId() { return "deflink"; }

	@Override
	public void registerEvents(EventRegistration r) {
		r.registerEvent(ClientSoundEvent.class, e -> {
			try {
				short[] a = e.getRawAudio();
				if (a == null) return;
				short[] mixed = a.clone();
				if (tap.mix(mixed, mixed.length, Soundboard.RATE)) e.setRawAudio(mixed);
			} catch (Throwable ignored) {}
		});
	}
}
