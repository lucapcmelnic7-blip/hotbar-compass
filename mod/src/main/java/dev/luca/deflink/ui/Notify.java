package dev.luca.deflink.ui;

import dev.luca.deflink.config.DeflinkConfig;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.client.toast.SystemToast;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import org.jetbrains.annotations.Nullable;

/** Popups and sounds. */
public final class Notify {
	private Notify() {}

	public static boolean deflinkOpen() {
		return MinecraftClient.getInstance().currentScreen instanceof DeflinkScreen;
	}

	public static void toast(String title, @Nullable String description) {
		if (!DeflinkConfig.get().toasts) return;
		MinecraftClient mc = MinecraftClient.getInstance();
		SystemToast.add(mc.getToastManager(), SystemToast.Type.PERIODIC_NOTIFICATION,
				Text.literal(title), description == null ? null : Text.literal(description));
	}

	public static void message(String from, String text) {
		ping();
		if (deflinkOpen()) return;
		toast(from, text.length() > 60 ? text.substring(0, 57) + "..." : text);
	}

	public static void friendOnline(String name) {
		if (!deflinkOpen()) toast(name + " is online", null);
	}

	/** A quiet note-block "ding". */
	public static void ping() {
		if (!DeflinkConfig.get().toasts) return;
		MinecraftClient.getInstance().getSoundManager()
				.play(PositionedSoundInstance.master(SoundEvents.BLOCK_NOTE_BLOCK_BELL.value(), 1.8f, 0.5f));
	}
}
