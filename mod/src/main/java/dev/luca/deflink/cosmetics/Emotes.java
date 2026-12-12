package dev.luca.deflink.cosmetics;

import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;

/** Moves the player model for emotes (after Minecraft has posed it). Angles in radians. */
public final class Emotes {
	private Emotes() {}

	private static final float PI = (float) Math.PI;

	public static void apply(BipedEntityModel<?> m, PlayerEntityRenderState s) {
		Object[] em = Cosmetics.emoteOfEntity(s.id);
		if (em == null) return;
		String id = (String) em[0];
		float t = ((Long) em[1]) / 1000f;
		// ease in over the first 0.15s so it doesn't snap
		float in = Math.min(1f, t / 0.15f);
		ModelPart ra = m.rightArm, la = m.leftArm, h = m.head, rl = m.rightLeg, ll = m.leftLeg, b = m.body;
		switch (id) {
			case "wave" -> {
				set(ra, -PI * 0.85f, 0, (float) Math.sin(t * 12) * 0.35f + 0.25f, in);
			}
			case "clap" -> {
				float c = (float) Math.abs(Math.sin(t * 9)) * 0.45f;
				set(ra, -PI * 0.42f, -0.35f + c, 0, in);
				set(la, -PI * 0.42f, 0.35f - c, 0, in);
			}
			case "cheer" -> {
				float j = (float) Math.sin(t * 10) * 0.15f;
				set(ra, -PI * 0.92f, 0, 0.35f + j, in);
				set(la, -PI * 0.92f, 0, -0.35f - j, in);
			}
			case "point" -> {
				set(ra, -PI * 0.5f + h.pitch, h.yaw, 0, in);
			}
			case "salute" -> {
				set(ra, -PI * 0.75f, -0.45f, 0.9f, in);
			}
			case "facepalm" -> {
				set(ra, -PI * 0.62f, -0.55f, 0.3f, in);
				h.pitch = mix(h.pitch, 0.45f, in);
			}
			case "think" -> {
				set(ra, -PI * 0.6f, -0.6f, 0.2f, in);
				h.pitch = mix(h.pitch, -0.2f, in);
				h.roll = mix(h.roll, 0.15f, in);
			}
			case "dance" -> {
				float beat = t * 6.5f;
				float sw = (float) Math.sin(beat);
				set(ra, -PI * 0.65f + sw * 0.5f, 0, 0.5f + sw * 0.3f, 1);
				set(la, -PI * 0.65f - sw * 0.5f, 0, -0.5f + sw * 0.3f, 1);
				rl.pitch = sw * 0.4f;
				ll.pitch = -sw * 0.4f;
				b.yaw = sw * 0.25f;
				h.roll = sw * 0.12f;
			}
			default -> {}
		}
	}

	private static float mix(float a, float b, float t) { return a + (b - a) * t; }

	private static void set(ModelPart p, float pitch, float yaw, float roll, float in) {
		p.pitch = mix(p.pitch, pitch, in);
		p.yaw = mix(p.yaw, yaw, in);
		p.roll = mix(p.roll, roll, in);
	}
}
