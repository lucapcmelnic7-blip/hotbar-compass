package dev.luca.deflink.cosmetics;

import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;

import java.util.HashMap;
import java.util.Map;

/**
 * Emotes as smooth keyframe animations. Each emote is a list of poses over time (degrees for head,
 * body, both arms and both legs); in between, poses are blended with smooth curves. Every emote eases
 * in from the normal pose and eases back out at the end, so nothing ever snaps.
 */
public final class Emotes {
	private Emotes() {}

	/** One pose: angles (pitch, yaw, roll in degrees) per part; null = leave that part alone. */
	record Pose(float t, float[] head, float[] body, float[] rArm, float[] lArm, float[] rLeg, float[] lLeg) {}

	/** An emote: its poses (t from 0 to 1 over ms), and whether it loops until you move. */
	record Anim(int ms, boolean loop, Pose... poses) {}

	private static float[] a(float p, float y, float r) { return new float[]{p, y, r}; }

	private static Pose p(float t, float[] head, float[] body, float[] ra, float[] la, float[] rl, float[] ll) {
		return new Pose(t, head, body, ra, la, rl, ll);
	}

	static final Map<String, Anim> ANIMS = new HashMap<>();

	static {
		float[] z = a(0, 0, 0);
		ANIMS.put("wave", new Anim(2200, false,
				p(0, null, null, a(-160, 0, 15), null, null, null),
				p(0.15f, a(-5, 0, 0), null, a(-165, 0, 40), null, null, null),
				p(0.3f, a(-5, 0, 5), null, a(-165, 0, 5), null, null, null),
				p(0.45f, a(-5, 0, 0), null, a(-165, 0, 40), null, null, null),
				p(0.6f, a(-5, 0, 5), null, a(-165, 0, 5), null, null, null),
				p(0.75f, a(-5, 0, 0), null, a(-165, 0, 40), null, null, null),
				p(1, null, null, a(-160, 0, 20), null, null, null)));
		ANIMS.put("clap", new Anim(2000, false,
				p(0, null, null, a(-75, -20, 0), a(-75, 20, 0), null, null),
				p(0.12f, a(-6, 0, 0), null, a(-75, 18, 0), a(-75, -18, 0), null, null),
				p(0.25f, null, null, a(-75, -22, 0), a(-75, 22, 0), null, null),
				p(0.37f, a(-6, 0, 0), null, a(-75, 18, 0), a(-75, -18, 0), null, null),
				p(0.5f, null, null, a(-75, -22, 0), a(-75, 22, 0), null, null),
				p(0.62f, a(-6, 0, 0), null, a(-75, 18, 0), a(-75, -18, 0), null, null),
				p(0.75f, null, null, a(-75, -22, 0), a(-75, 22, 0), null, null),
				p(0.87f, a(-6, 0, 0), null, a(-75, 18, 0), a(-75, -18, 0), null, null),
				p(1, null, null, a(-70, -20, 0), a(-70, 20, 0), null, null)));
		ANIMS.put("cheer", new Anim(2400, false,
				p(0, a(-15, 0, 0), null, a(-170, 0, 20), a(-170, 0, -20), null, null),
				p(0.25f, a(-25, 0, 0), null, a(-175, 0, 30), a(-175, 0, -30), null, null),
				p(0.5f, a(-15, 0, 0), null, a(-165, 0, 12), a(-165, 0, -12), null, null),
				p(0.75f, a(-25, 0, 0), null, a(-175, 0, 30), a(-175, 0, -30), null, null),
				p(1, a(-15, 0, 0), null, a(-170, 0, 20), a(-170, 0, -20), null, null)));
		ANIMS.put("dance", new Anim(1600, true,
				p(0, a(0, 0, -8), a(0, -12, 0), a(-110, 0, 40), a(-30, 0, -10), a(-20, 0, 0), a(15, 0, 0)),
				p(0.25f, a(-8, 0, 0), a(0, 0, 0), a(-140, 0, 20), a(-60, 0, -30), a(0, 0, 0), a(0, 0, 0)),
				p(0.5f, a(0, 0, 8), a(0, 12, 0), a(-30, 0, 10), a(-110, 0, -40), a(15, 0, 0), a(-20, 0, 0)),
				p(0.75f, a(-8, 0, 0), a(0, 0, 0), a(-60, 0, 30), a(-140, 0, -20), a(0, 0, 0), a(0, 0, 0)),
				p(1, a(0, 0, -8), a(0, -12, 0), a(-110, 0, 40), a(-30, 0, -10), a(-20, 0, 0), a(15, 0, 0))));
		ANIMS.put("disco", new Anim(1400, true,
				p(0, a(-10, 20, 0), a(0, 10, 0), a(-170, 0, 25), a(20, 0, -8), a(0, 0, 5), a(0, 0, -5)),
				p(0.5f, a(10, -20, 0), a(0, -10, 0), a(30, 0, 50), a(10, 0, -8), a(-25, 0, 5), a(10, 0, -5)),
				p(1, a(-10, 20, 0), a(0, 10, 0), a(-170, 0, 25), a(20, 0, -8), a(0, 0, 5), a(0, 0, -5))));
		ANIMS.put("point", new Anim(2000, false,
				p(0, null, null, a(-90, -5, 0), null, null, null),
				p(0.5f, a(0, 0, 0), null, a(-92, 0, 0), null, null, null),
				p(1, null, null, a(-90, -5, 0), null, null, null)));
		ANIMS.put("salute", new Anim(2000, false,
				p(0, a(-5, 0, 0), null, a(-135, -30, 55), null, null, null),
				p(1, a(-5, 0, 0), null, a(-135, -30, 55), null, null, null)));
		ANIMS.put("facepalm", new Anim(2400, false,
				p(0, a(25, 0, 0), null, a(-120, -38, 18), null, null, null),
				p(0.5f, a(32, 6, 0), null, a(-128, -38, 18), null, null, null),
				p(1, a(28, -4, 0), null, a(-122, -38, 18), null, null, null)));
		ANIMS.put("think", new Anim(3000, false,
				p(0, a(-12, 0, 8), null, a(-110, -40, 10), a(-30, 30, 0), null, null),
				p(0.5f, a(-16, 8, 10), null, a(-112, -40, 10), a(-30, 30, 0), null, null),
				p(1, a(-12, 0, 8), null, a(-110, -40, 10), a(-30, 30, 0), null, null)));
		ANIMS.put("shrug", new Anim(1600, false,
				p(0, a(0, 0, 0), null, a(-20, 0, 25), a(-20, 0, -25), null, null),
				p(0.3f, a(-5, 0, 10), null, a(-25, 0, 55), a(-25, 0, -55), null, null),
				p(0.7f, a(-5, 0, 10), null, a(-25, 0, 55), a(-25, 0, -55), null, null),
				p(1, a(0, 0, 0), null, a(-15, 0, 20), a(-15, 0, -20), null, null)));
		ANIMS.put("bow", new Anim(2200, false,
				p(0, a(20, 0, 0), a(25, 0, 0), a(-10, 0, 10), a(-10, 0, -10), null, null),
				p(0.35f, a(45, 0, 0), a(45, 0, 0), a(-20, 0, 5), a(-20, 0, -5), null, null),
				p(0.7f, a(45, 0, 0), a(45, 0, 0), a(-20, 0, 5), a(-20, 0, -5), null, null),
				p(1, a(10, 0, 0), a(10, 0, 0), a(-5, 0, 5), a(-5, 0, -5), null, null)));
		ANIMS.put("yes", new Anim(1500, false,
				p(0, a(-10, 0, 0), null, null, null, null, null), p(0.2f, a(25, 0, 0), null, null, null, null, null),
				p(0.4f, a(-10, 0, 0), null, null, null, null, null), p(0.6f, a(25, 0, 0), null, null, null, null, null),
				p(0.8f, a(-10, 0, 0), null, null, null, null, null), p(1, a(10, 0, 0), null, null, null, null, null)));
		ANIMS.put("no", new Anim(1500, false,
				p(0, a(0, -30, 0), null, null, null, null, null), p(0.2f, a(0, 30, 0), null, null, null, null, null),
				p(0.4f, a(0, -30, 0), null, null, null, null, null), p(0.6f, a(0, 30, 0), null, null, null, null, null),
				p(0.8f, a(0, -30, 0), null, null, null, null, null), p(1, a(0, 0, 0), null, null, null, null, null)));
		ANIMS.put("headbang", new Anim(800, true,
				p(0, a(-25, 0, 0), a(-5, 0, 0), a(-40, 0, 10), a(-40, 0, -10), null, null),
				p(0.5f, a(40, 0, 0), a(10, 0, 0), a(-60, 0, 10), a(-60, 0, -10), null, null),
				p(1, a(-25, 0, 0), a(-5, 0, 0), a(-40, 0, 10), a(-40, 0, -10), null, null)));
		ANIMS.put("flex", new Anim(2200, false,
				p(0, a(-5, 0, 0), null, a(-90, 0, 80), a(-90, 0, -80), null, null),
				p(0.3f, a(-10, 0, 0), null, a(-170, 0, 70), a(-170, 0, -70), null, null),
				p(0.7f, a(-10, 0, 0), null, a(-170, 0, 70), a(-170, 0, -70), null, null),
				p(1, a(-5, 0, 0), null, a(-90, 0, 80), a(-90, 0, -80), null, null)));
		ANIMS.put("zombie", new Anim(1600, true,
				p(0, a(5, 0, -8), null, a(-90, 5, 0), a(-90, -5, 0), null, null),
				p(0.5f, a(5, 0, 8), null, a(-85, 5, 0), a(-95, -5, 0), null, null),
				p(1, a(5, 0, -8), null, a(-90, 5, 0), a(-90, -5, 0), null, null)));
		ANIMS.put("tpose", new Anim(3000, false,
				p(0, z, z, a(0, 0, 90), a(0, 0, -90), z, z), p(1, z, z, a(0, 0, 90), a(0, 0, -90), z, z)));
	}

	private static final float BLEND_IN = 0.18f, BLEND_OUT = 0.25f;

	public static void apply(BipedEntityModel<?> m, PlayerEntityRenderState s) {
		Object[] em = Cosmetics.emoteOfEntity(s.id);
		if (em == null) return;
		Anim an = ANIMS.get((String) em[0]);
		if (an == null) return;
		float t = ((Long) em[1]) / 1000f, dur = an.ms / 1000f;
		// how much of the emote shows: eases in at the start and (one-shots) out at the end
		float w = smooth(Math.min(1f, t / BLEND_IN));
		if (!an.loop) w *= smooth(Math.min(1f, Math.max(0f, (dur - t) / BLEND_OUT)));
		float f = an.loop ? (t % dur) / dur : Math.min(1f, t / dur);
		pose(m.head, an, f, 0, w);
		pose(m.body, an, f, 1, w);
		pose(m.rightArm, an, f, 2, w);
		pose(m.leftArm, an, f, 3, w);
		pose(m.rightLeg, an, f, 4, w);
		pose(m.leftLeg, an, f, 5, w);
	}

	private static float[] part(Pose p, int i) {
		return switch (i) { case 0 -> p.head; case 1 -> p.body; case 2 -> p.rArm; case 3 -> p.lArm; case 4 -> p.rLeg; default -> p.lLeg; };
	}

	/** Blend this part toward the emote's pose at time f (Catmull-Rom between keyframes). */
	private static void pose(ModelPart mp, Anim an, float f, int i, float w) {
		Pose[] ps = an.poses;
		int k = 0;
		while (k < ps.length - 2 && f > ps[k + 1].t) k++;
		Pose a = ps[k], b = ps[Math.min(ps.length - 1, k + 1)];
		float[] pa = part(a, i), pb = part(b, i);
		if (pa == null && pb == null) return;
		if (pa == null) pa = pb;
		if (pb == null) pb = pa;
		float[] p0 = k > 0 && part(ps[k - 1], i) != null ? part(ps[k - 1], i) : pa;
		float[] p3 = k + 2 < ps.length && part(ps[k + 2], i) != null ? part(ps[k + 2], i) : pb;
		float span = Math.max(1e-4f, b.t - a.t);
		float u = Math.max(0, Math.min(1, (f - a.t) / span));
		float pitch = (float) Math.toRadians(cr(p0[0], pa[0], pb[0], p3[0], u));
		float yaw = (float) Math.toRadians(cr(p0[1], pa[1], pb[1], p3[1], u));
		float roll = (float) Math.toRadians(cr(p0[2], pa[2], pb[2], p3[2], u));
		mp.pitch += (pitch - mp.pitch) * w;
		mp.yaw += (yaw - mp.yaw) * w;
		mp.roll += (roll - mp.roll) * w;
	}

	private static float cr(float p0, float p1, float p2, float p3, float t) {
		float t2 = t * t, t3 = t2 * t;
		return 0.5f * ((2 * p1) + (-p0 + p2) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t2 + (-p0 + 3 * p1 - 3 * p2 + p3) * t3);
	}

	private static float smooth(float x) { return x * x * (3 - 2 * x); }
}
