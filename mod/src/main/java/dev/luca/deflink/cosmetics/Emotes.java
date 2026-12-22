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

	/*
	 * Arms are placed by where the hand goes, seen from the shoulder: out (away from the body; negative = across it), up, forward.
	 * f = swings to the front, s = lifts to the side. Lifting an arm with plain angles sends it through the head.
	 */
	private static float[] f(boolean right, float out, float up, float fwd) {
		float l = (float) Math.sqrt(out * out + up * up + fwd * fwd);
		float pitch = -(float) Math.toDegrees(Math.acos(-up / l)), yaw = (float) Math.toDegrees(Math.atan2(out, fwd));
		return a(pitch, right ? yaw : -yaw, 0);
	}

	private static float[] s(boolean right, float out, float up, float fwd) {
		float l = (float) Math.sqrt(out * out + up * up + fwd * fwd);
		float pitch = -(float) Math.toDegrees(Math.asin(fwd / l)), roll = (float) Math.toDegrees(Math.atan2(out, -up));
		return a(pitch, 0, right ? roll : -roll);
	}

	private static float[] rf(float o, float u, float z) { return f(true, o, u, z); }
	private static float[] lf(float o, float u, float z) { return f(false, o, u, z); }
	private static float[] rs(float o, float u, float z) { return s(true, o, u, z); }
	private static float[] ls(float o, float u, float z) { return s(false, o, u, z); }
	private static float[] h(float pitch, float yaw, float roll) { return a(pitch, yaw, roll); }
	/** A leg: forward (+) or back, out to the side. */
	private static float[] rl(float fwd, float out) { return a(-fwd, 0, out); }
	private static float[] ll(float fwd, float out) { return a(-fwd, 0, -out); }

	static final Map<String, Anim> ANIMS = new HashMap<>();

	/**
	 * Whole-body movement: keyframes of {t, up (blocks), flip (whole body, degrees), turn (degrees),
	 * bend (at the hips, legs stay planted), roll (side lean)}. Positive flip/bend tips backwards.
	 */
	static final Map<String, float[][]> ROOT = new HashMap<>();

	private static float[] k(float t, float up, float flip, float turn, float bend, float roll) { return new float[]{t, up, flip, turn, bend, roll}; }

	private static void one(String id, int ms, Pose... poses) { ANIMS.put(id, new Anim(ms, false, poses)); }
	private static void loop(String id, int ms, Pose... poses) { ANIMS.put(id, new Anim(ms, true, poses)); }
	private static void root(String id, float[]... kf) { ROOT.put(id, kf); }

	static {
		float[] z = a(0, 0, 0), downR = rs(0.12f, -1, 0), downL = ls(0.12f, -1, 0), hipR = rs(0.55f, -0.8f, 0.1f), hipL = ls(0.55f, -0.8f, 0.1f);

		// ---- talking with your hands
		one("wave", 2400,
				p(0, null, null, rs(0.5f, 0.6f, 0), downL, null, null),
				p(0.14f, h(-4, 0, 6), null, rs(0.85f, 0.9f, 0.1f), downL, null, null),
				p(0.28f, h(-4, 0, -4), null, rs(0.12f, 1, 0.1f), downL, null, null),
				p(0.42f, h(-4, 0, 6), null, rs(0.85f, 0.9f, 0.1f), downL, null, null),
				p(0.56f, h(-4, 0, -4), null, rs(0.12f, 1, 0.1f), downL, null, null),
				p(0.70f, h(-4, 0, 6), null, rs(0.85f, 0.9f, 0.1f), downL, null, null),
				p(0.84f, h(-4, 0, 0), null, rs(0.2f, 1, 0.1f), downL, null, null),
				p(1, null, null, rs(0.6f, 0.2f, 0), downL, null, null));
		root("wave", k(0, 0, 0, 0, 0, 0), k(0.14f, 0, 0, 0, 0, -4), k(0.28f, 0.02f, 0, 0, 0, 2), k(0.42f, 0, 0, 0, 0, -4), k(0.56f, 0.02f, 0, 0, 0, 2), k(0.7f, 0, 0, 0, 0, -4), k(1, 0, 0, 0, 0, 0));
		float[] openR = rf(0.75f, 0.05f, 0.8f), openL = lf(0.75f, 0.05f, 0.8f), shutR = rf(-0.42f, 0.05f, 0.9f), shutL = lf(-0.42f, 0.05f, 0.9f);
		one("clap", 2000,
				p(0, null, null, openR, openL, null, null), p(0.1f, h(6, 0, 0), null, shutR, shutL, null, null), p(0.22f, h(0, 0, 3), null, openR, openL, null, null),
				p(0.32f, h(6, 0, 0), null, shutR, shutL, null, null), p(0.44f, h(0, 0, -3), null, openR, openL, null, null), p(0.54f, h(6, 0, 0), null, shutR, shutL, null, null),
				p(0.66f, h(0, 0, 3), null, openR, openL, null, null), p(0.76f, h(6, 0, 0), null, shutR, shutL, null, null), p(0.88f, null, null, openR, openL, null, null), p(1, null, null, rf(0.4f, -0.8f, 0.5f), lf(0.4f, -0.8f, 0.5f), null, null));
		root("clap", k(0, 0, 0, 0, 0, 0), k(0.1f, 0.03f, 0, 0, -4, 0), k(0.22f, 0, 0, 0, 0, 0), k(0.32f, 0.03f, 0, 0, -4, 0), k(0.44f, 0, 0, 0, 0, 0), k(0.54f, 0.03f, 0, 0, -4, 0), k(0.66f, 0, 0, 0, 0, 0), k(0.76f, 0.03f, 0, 0, -4, 0), k(1, 0, 0, 0, 0, 0));
		one("point", 2000,
				p(0, null, null, rf(0.1f, -0.6f, -0.6f), hipL, null, null), p(0.18f, h(2, 0, 0), null, rf(0, 0.06f, 1), hipL, rl(18, 2), ll(-10, 2)),
				p(0.3f, h(0, 0, 4), null, rf(0, 0, 1), hipL, rl(16, 2), ll(-10, 2)), p(0.85f, h(0, 0, 4), null, rf(0, 0.02f, 1), hipL, rl(16, 2), ll(-10, 2)), p(1, null, null, rf(0.1f, -0.8f, 0.4f), hipL, z, z));
		root("point", k(0, 0, 0, 10, 4, 0), k(0.18f, -0.03f, 0, -12, -9, 0), k(0.85f, -0.03f, 0, -10, -7, 0), k(1, 0, 0, 0, 0, 0));
		one("salute", 2200,
				p(0, null, null, rs(0.9f, -0.2f, 0.3f), downL, null, null), p(0.16f, h(-6, 0, 0), null, rs(0.06f, 0.86f, 0.55f), ls(0.03f, -1, 0), rl(0, 0), ll(0, 0)),
				p(0.8f, h(-6, 0, 0), null, rs(0.06f, 0.86f, 0.55f), ls(0.03f, -1, 0), rl(0, 0), ll(0, 0)), p(0.92f, h(2, 0, 0), null, rs(0.7f, 0.1f, 0.6f), downL, null, null), p(1, null, null, downR, downL, null, null));
		root("salute", k(0, 0, 0, 0, 0, 0), k(0.1f, 0.04f, 0, 0, 0, 0), k(0.18f, 0, 0, 0, 3, 0), k(0.8f, 0, 0, 0, 3, 0), k(1, 0, 0, 0, 0, 0));
		one("bow", 2400,
				p(0, z, null, rs(0.5f, -0.8f, 0), ls(0.5f, -0.8f, 0), null, null), p(0.14f, h(-10, 0, 0), null, rs(1, 0.1f, 0.1f), ls(0.8f, -0.4f, 0), rl(-8, 0), ll(6, 0)),
				p(0.4f, h(24, 0, 0), null, rf(-0.75f, -0.35f, 0.6f), ls(0.75f, -0.1f, -0.6f), rl(-14, 0), ll(10, 0)), p(0.68f, h(24, 0, 0), null, rf(-0.75f, -0.35f, 0.6f), ls(0.75f, -0.1f, -0.6f), rl(-14, 0), ll(10, 0)), p(1, z, null, downR, downL, z, z));
		root("bow", k(0, 0, 0, 0, 0, 0), k(0.14f, 0.02f, 0, 0, 7, 0), k(0.4f, -0.05f, 0, 0, -52, 0), k(0.68f, -0.05f, 0, 0, -52, 0), k(1, 0, 0, 0, 0, 0));
		float[] faceR = rf(-0.58f, 0.62f, 0.6f);
		one("facepalm", 2600,
				p(0, h(-8, 0, 0), null, rf(0.4f, -0.2f, 0.8f), downL, null, null), p(0.16f, h(26, 4, 0), null, faceR, downL, null, null), p(0.34f, h(30, -10, 0), null, faceR, downL, null, null),
				p(0.5f, h(30, 10, 0), null, faceR, downL, null, null), p(0.66f, h(30, -10, 0), null, faceR, downL, null, null), p(0.85f, h(30, 0, 0), null, faceR, downL, null, null), p(1, h(10, 0, 0), null, rf(0.1f, -0.7f, 0.6f), downL, null, null));
		root("facepalm", k(0, 0, 0, 0, 3, 0), k(0.16f, -0.02f, 0, 0, -12, 0), k(0.85f, -0.03f, 0, 0, -15, 2), k(1, 0, 0, 0, 0, 0));
		float[] chinR = rf(-0.45f, 0.22f, 0.8f), foldL = lf(-0.75f, -0.35f, 0.6f);
		one("think", 3400,
				p(0, null, null, rf(0, -0.7f, 0.7f), lf(0, -0.8f, 0.6f), null, null), p(0.14f, h(-14, 14, 6), null, chinR, foldL, rl(4, 2), z), p(0.45f, h(-18, -16, -5), null, rf(-0.42f, 0.26f, 0.8f), foldL, rl(4, 2), z),
				p(0.75f, h(-14, 12, 7), null, chinR, foldL, rl(4, 2), z), p(0.86f, h(-20, 0, 0), null, rs(0.25f, 1, 0.3f), foldL, z, z), p(1, h(-4, 0, 0), null, rs(0.5f, -0.4f, 0.3f), downL, z, z));
		root("think", k(0, 0, 0, 0, 0, 0), k(0.14f, 0, 0, 8, 4, 3), k(0.45f, 0, 0, -8, 4, -3), k(0.8f, 0, 0, 6, 4, 2), k(0.86f, 0.08f, 0, 0, 0, 0), k(1, 0, 0, 0, 0, 0));
		one("shrug", 1800,
				p(0, null, null, downR, downL, null, null), p(0.22f, h(-6, 0, 16), null, rs(0.95f, -0.1f, 0.5f), ls(0.95f, -0.1f, 0.5f), null, null), p(0.34f, h(-4, 0, 14), null, rs(0.95f, -0.25f, 0.45f), ls(0.95f, -0.25f, 0.45f), null, null),
				p(0.72f, h(-4, 0, 14), null, rs(0.95f, -0.25f, 0.45f), ls(0.95f, -0.25f, 0.45f), null, null), p(1, null, null, downR, downL, null, null));
		root("shrug", k(0, 0, 0, 0, 0, 0), k(0.22f, 0.06f, 0, 0, 5, 3), k(0.34f, 0.03f, 0, 0, 4, 3), k(0.72f, 0.03f, 0, 0, 4, 3), k(1, 0, 0, 0, 0, 0));
		one("yes", 1600, p(0, h(-12, 0, 0), null, null, null, null, null), p(0.2f, h(26, 0, 0), null, null, null, null, null), p(0.38f, h(-12, 0, 0), null, null, null, null, null), p(0.56f, h(26, 0, 0), null, null, null, null, null),
				p(0.74f, h(-10, 0, 0), null, null, null, null, null), p(0.88f, h(18, 0, 0), null, null, null, null, null), p(1, z, null, null, null, null, null));
		root("yes", k(0, 0, 0, 0, 0, 0), k(0.2f, -0.02f, 0, 0, -5, 0), k(0.38f, 0, 0, 0, 2, 0), k(0.56f, -0.02f, 0, 0, -5, 0), k(1, 0, 0, 0, 0, 0));
		float[] wagR = rf(0.35f, 0.35f, 0.85f), wagR2 = rf(-0.15f, 0.35f, 0.9f);
		one("no", 1700, p(0, h(0, -28, 0), null, rf(0.1f, -0.4f, 0.8f), null, null, null), p(0.2f, h(0, 28, 0), null, wagR, null, null, null), p(0.38f, h(0, -28, 0), null, wagR2, null, null, null), p(0.56f, h(0, 28, 0), null, wagR, null, null, null),
				p(0.74f, h(0, -26, 0), null, wagR2, null, null, null), p(0.88f, h(0, 14, 0), null, wagR, null, null, null), p(1, z, null, rf(0.1f, -0.8f, 0.4f), null, null, null));
		float[] mouthR = rf(-0.52f, 0.45f, 0.7f);
		one("blowkiss", 2200,
				p(0, null, null, rf(0, -0.7f, 0.6f), downL, null, null), p(0.2f, h(10, 0, 8), null, mouthR, downL, null, null), p(0.38f, h(12, 0, 8), null, mouthR, downL, null, null),
				p(0.55f, h(-12, 0, -4), null, rf(0.2f, 0.25f, 1), ls(0.4f, -0.8f, -0.3f), rl(0, 0), ll(-22, 0)), p(0.8f, h(-10, 0, -4), null, rf(0.3f, 0.3f, 1), ls(0.4f, -0.8f, -0.3f), rl(0, 0), ll(-22, 0)), p(1, z, null, downR, downL, z, z));
		root("blowkiss", k(0, 0, 0, 0, 0, 0), k(0.2f, 0, 0, 0, 3, 2), k(0.38f, 0, 0, 0, 5, 2), k(0.55f, 0, 0, 0, -14, -2), k(0.8f, 0, 0, 0, -10, -2), k(1, 0, 0, 0, 0, 0));

		// ---- happy
		one("cheer", 2400,
				p(0, h(10, 0, 0), null, rs(0.5f, -0.8f, -0.3f), ls(0.5f, -0.8f, -0.3f), rl(14, 2), ll(14, 2)), p(0.14f, h(-22, 0, 0), null, rs(0.42f, 1, 0.1f), ls(0.42f, 1, 0.1f), rl(-12, 8), ll(8, 8)),
				p(0.3f, h(-10, 0, 5), null, rs(0.8f, 0.6f, 0.1f), ls(0.8f, 0.6f, 0.1f), rl(8, 3), ll(8, 3)), p(0.46f, h(-22, 0, 0), null, rs(0.42f, 1, 0.1f), ls(0.42f, 1, 0.1f), rl(8, 8), ll(-12, 8)),
				p(0.62f, h(-10, 0, -5), null, rs(0.8f, 0.6f, 0.1f), ls(0.8f, 0.6f, 0.1f), rl(8, 3), ll(8, 3)), p(0.78f, h(-22, 0, 0), null, rs(0.42f, 1, 0.1f), ls(0.42f, 1, 0.1f), rl(-12, 8), ll(8, 8)), p(1, z, null, downR, downL, z, z));
		root("cheer", k(0, -0.1f, 0, 0, -8, 0), k(0.14f, 0.45f, 0, 0, 7, 0), k(0.3f, -0.04f, 0, 0, -3, 0), k(0.46f, 0.45f, 0, 0, 7, 0), k(0.62f, -0.04f, 0, 0, -3, 0), k(0.78f, 0.45f, 0, 0, 7, 0), k(0.92f, -0.04f, 0, 0, -3, 0), k(1, 0, 0, 0, 0, 0));
		one("victory", 2600,
				p(0, h(12, 0, 0), null, rf(0.1f, -0.8f, -0.5f), hipL, rl(20, 2), ll(16, 2)), p(0.16f, h(-20, 0, 0), null, rs(0.2f, 1, 0.12f), hipL, rl(-10, 4), ll(30, 4)), p(0.34f, h(-6, 0, 6), null, rs(0.35f, 0.7f, 0.4f), hipL, rl(6, 6), ll(6, 6)),
				p(0.46f, h(-18, 0, 0), null, rs(0.2f, 1, 0.12f), hipL, rl(6, 6), ll(6, 6)), p(0.58f, h(-6, 0, 6), null, rs(0.35f, 0.7f, 0.4f), hipL, rl(6, 6), ll(6, 6)), p(0.7f, h(-18, 0, 0), null, rs(0.2f, 1, 0.12f), hipL, rl(6, 6), ll(6, 6)),
				p(0.9f, h(-14, 0, 0), null, rs(0.2f, 1, 0.12f), hipL, rl(6, 6), ll(6, 6)), p(1, z, null, downR, downL, z, z));
		root("victory", k(0, -0.14f, 0, 0, -12, 0), k(0.16f, 0.62f, 0, 0, 10, 0), k(0.34f, -0.05f, 0, 0, -5, 0), k(0.46f, 0.03f, 0, 0, 5, 0), k(0.58f, -0.03f, 0, 0, -2, 0), k(0.7f, 0.03f, 0, 0, 6, 0), k(0.9f, 0, 0, 0, 5, 0), k(1, 0, 0, 0, 0, 0));
		float[] tumR = rf(-0.62f, -0.55f, 0.6f), tumL = lf(-0.62f, -0.55f, 0.6f);
		one("laugh", 2600,
				p(0, h(-10, 0, 0), null, downR, downL, null, null), p(0.14f, h(-32, 0, 0), null, tumR, tumL, null, null), p(0.24f, h(-24, 0, 5), null, tumR, tumL, null, null), p(0.34f, h(-34, 0, 0), null, tumR, tumL, null, null), p(0.44f, h(-24, 0, -5), null, tumR, tumL, null, null),
				p(0.56f, h(26, 0, 0), null, rf(0.15f, -0.95f, 0.35f), tumL, rl(6, 0), ll(6, 0)), p(0.66f, h(18, 0, 0), null, rf(0.15f, -0.8f, 0.6f), tumL, rl(6, 0), ll(6, 0)), p(0.74f, h(26, 0, 0), null, rf(0.15f, -0.95f, 0.35f), tumL, rl(6, 0), ll(6, 0)), p(0.82f, h(18, 0, 0), null, rf(0.15f, -0.8f, 0.6f), tumL, rl(6, 0), ll(6, 0)), p(1, z, null, downR, downL, z, z));
		root("laugh", k(0, 0, 0, 0, 0, 0), k(0.14f, 0.02f, 0, 0, 16, 0), k(0.24f, 0, 0, 0, 10, 0), k(0.34f, 0.02f, 0, 0, 17, 0), k(0.44f, 0, 0, 0, 10, 0), k(0.56f, -0.06f, 0, 0, -40, 0), k(0.66f, -0.04f, 0, 0, -34, 0), k(0.74f, -0.06f, 0, 0, -40, 0), k(0.82f, -0.04f, 0, 0, -34, 0), k(1, 0, 0, 0, 0, 0));
		one("flex", 2800,
				p(0, null, null, downR, downL, null, null), p(0.16f, h(-6, 0, 0), null, rs(0.55f, 0.85f, 0.05f), ls(0.55f, 0.85f, 0.05f), rl(0, 9), ll(0, 9)), p(0.28f, h(-2, 24, 0), null, rs(0.42f, 0.9f, 0.05f), ls(0.42f, 0.9f, 0.05f), rl(0, 9), ll(0, 9)),
				p(0.42f, h(-2, -24, 0), null, rs(0.42f, 0.9f, 0.05f), ls(0.42f, 0.9f, 0.05f), rl(0, 9), ll(0, 9)), p(0.58f, h(8, 0, 0), null, rf(-0.55f, -0.55f, 0.65f), lf(-0.55f, -0.55f, 0.65f), rl(12, 4), ll(-14, 4)), p(0.84f, h(6, 0, 0), null, rf(-0.5f, -0.6f, 0.65f), lf(-0.5f, -0.6f, 0.65f), rl(12, 4), ll(-14, 4)), p(1, z, null, downR, downL, z, z));
		root("flex", k(0, 0, 0, 0, 0, 0), k(0.16f, 0.04f, 0, 0, 6, 0), k(0.28f, 0, 0, 14, 5, 0), k(0.42f, 0, 0, -14, 5, 0), k(0.58f, -0.04f, 0, 28, -12, 0), k(0.84f, -0.04f, 0, 28, -10, 0), k(1, 0, 0, 0, 0, 0));
		one("dab", 1500,
				p(0, null, null, downR, downL, null, null), p(0.2f, h(-6, 0, 0), null, rf(0.3f, -0.2f, 0.7f), ls(0.6f, -0.4f, 0.4f), rl(6, 4), ll(6, 4)), p(0.36f, h(34, 28, 0), null, rf(-0.62f, 0.55f, 0.6f), ls(0.8f, 0.62f, 0.05f), rl(16, 6), ll(-4, 10)),
				p(0.78f, h(36, 28, 0), null, rf(-0.62f, 0.55f, 0.6f), ls(0.8f, 0.62f, 0.05f), rl(16, 6), ll(-4, 10)), p(1, z, null, downR, downL, z, z));
		root("dab", k(0, 0, 0, 0, 0, 0), k(0.2f, 0.05f, 0, 0, 5, 0), k(0.36f, -0.06f, 0, 10, -14, -9), k(0.78f, -0.06f, 0, 10, -14, -10), k(1, 0, 0, 0, 0, 0));

		// ---- dances
		loop("dance", 1600,
				p(0, h(4, 14, -8), null, rf(0.5f, 0.1f, 0.8f), ls(0.7f, -0.6f, -0.2f), rl(16, 4), ll(-10, 4)), p(0.25f, h(-6, 0, 0), null, rs(0.7f, 0.5f, 0.4f), ls(0.7f, 0.2f, 0.3f), rl(2, 4), ll(2, 4)),
				p(0.5f, h(4, -14, 8), null, rs(0.7f, -0.6f, -0.2f), lf(0.5f, 0.1f, 0.8f), rl(-10, 4), ll(16, 4)), p(0.75f, h(-6, 0, 0), null, rs(0.7f, 0.2f, 0.3f), ls(0.7f, 0.5f, 0.4f), rl(2, 4), ll(2, 4)),
				p(1, h(4, 14, -8), null, rf(0.5f, 0.1f, 0.8f), ls(0.7f, -0.6f, -0.2f), rl(16, 4), ll(-10, 4)));
		root("dance", k(0, -0.05f, 0, -18, -3, -7), k(0.25f, 0.07f, 0, 0, 3, 0), k(0.5f, -0.05f, 0, 18, -3, 7), k(0.75f, 0.07f, 0, 0, 3, 0), k(1, -0.05f, 0, -18, -3, -7));
		loop("disco", 1300,
				p(0, h(-14, -22, 0), null, rs(0.62f, 0.95f, 0.12f), hipL, rl(4, 12), ll(4, 3)), p(0.25f, h(0, 0, 0), null, rf(0.1f, 0.1f, 0.9f), hipL, rl(4, 6), ll(4, 6)), p(0.5f, h(12, 24, 0), null, rf(-0.7f, -0.65f, 0.4f), hipL, rl(4, 3), ll(4, 12)),
				p(0.75f, h(0, 0, 0), null, rf(0.1f, 0.1f, 0.9f), hipL, rl(4, 6), ll(4, 6)), p(1, h(-14, -22, 0), null, rs(0.62f, 0.95f, 0.12f), hipL, rl(4, 12), ll(4, 3)));
		root("disco", k(0, 0, 0, 18, 6, 9), k(0.25f, -0.05f, 0, 0, 0, 0), k(0.5f, 0, 0, -18, -6, -9), k(0.75f, -0.05f, 0, 0, 0, 0), k(1, 0, 0, 18, 6, 9));
		loop("floss", 1100,
				p(0, z, null, rs(0.75f, -0.75f, 0.25f), lf(-0.8f, -0.8f, 0.35f), rl(0, 6), ll(0, 6)), p(0.25f, z, null, rf(-0.85f, -0.8f, 0.45f), ls(0.75f, -0.75f, -0.25f), rl(0, 9), ll(0, 3)),
				p(0.5f, z, null, rs(0.75f, -0.75f, -0.25f), lf(-0.85f, -0.8f, 0.45f), rl(0, 6), ll(0, 6)), p(0.75f, z, null, rf(-0.8f, -0.8f, 0.35f), ls(0.75f, -0.75f, 0.25f), rl(0, 3), ll(0, 9)), p(1, z, null, rs(0.75f, -0.75f, 0.25f), lf(-0.8f, -0.8f, 0.35f), rl(0, 6), ll(0, 6)));
		root("floss", k(0, 0, 0, 7, 0, 7), k(0.25f, -0.03f, 0, -7, 0, -7), k(0.5f, 0, 0, 7, 0, 7), k(0.75f, -0.03f, 0, -7, 0, -7), k(1, 0, 0, 7, 0, 7));
		loop("robot", 2800,
				p(0, h(0, 0, 0), null, rf(0.1f, 0, 1), ls(0.1f, -1, 0), z, z), p(0.12f, h(0, 40, 0), null, rf(0.1f, 0, 1), ls(0.1f, -1, 0), z, z), p(0.25f, h(0, 40, 0), null, rs(1, 0, 0), lf(0.1f, 0, 1), z, z), p(0.37f, h(0, -40, 0), null, rs(1, 0, 0), lf(0.1f, 0, 1), z, z),
				p(0.5f, h(20, -40, 0), null, rs(0.1f, -1, 0), ls(1, 0, 0), rl(14, 0), ll(-6, 0)), p(0.62f, h(20, 0, 0), null, rs(0.1f, -1, 0), ls(1, 0.8f, 0), rl(14, 0), ll(-6, 0)), p(0.75f, h(-10, 0, 18), null, rs(1, 0.8f, 0), ls(1, -0.8f, 0), z, z), p(0.87f, h(-10, 0, -18), null, rs(1, -0.8f, 0), ls(1, 0.8f, 0), z, z), p(1, h(0, 0, 0), null, rf(0.1f, 0, 1), ls(0.1f, -1, 0), z, z));
		root("robot", k(0, 0, 0, 0, 0, 0), k(0.12f, 0, 0, 0, 0, 0), k(0.25f, 0, 0, 22, 0, 0), k(0.37f, 0, 0, 22, 0, 0), k(0.5f, -0.05f, 0, -22, -18, 0), k(0.62f, -0.05f, 0, -22, -18, 0), k(0.75f, 0, 0, 0, 0, 9), k(0.87f, 0, 0, 0, 0, -9), k(1, 0, 0, 0, 0, 0));
		loop("chicken", 1500,
				p(0, h(0, 0, 0), null, rs(0.75f, -0.35f, 0.15f), ls(0.75f, -0.35f, 0.15f), rl(10, 6), ll(10, 6)), p(0.12f, h(16, 0, 0), null, rs(0.95f, 0.1f, 0.15f), ls(0.95f, 0.1f, 0.15f), rl(10, 6), ll(10, 6)), p(0.25f, h(-4, 0, 0), null, rs(0.75f, -0.45f, 0.15f), ls(0.75f, -0.45f, 0.15f), rl(10, 6), ll(10, 6)),
				p(0.37f, h(16, 0, 0), null, rs(0.95f, 0.1f, 0.15f), ls(0.95f, 0.1f, 0.15f), rl(10, 6), ll(10, 6)), p(0.5f, h(-4, 24, 0), null, rs(0.75f, -0.45f, 0.15f), ls(0.75f, -0.45f, 0.15f), rl(38, 6), ll(4, 6)), p(0.75f, h(-4, -24, 0), null, rs(0.95f, 0.05f, 0.15f), ls(0.95f, 0.05f, 0.15f), rl(4, 6), ll(38, 6)), p(1, h(0, 0, 0), null, rs(0.75f, -0.35f, 0.15f), ls(0.75f, -0.35f, 0.15f), rl(10, 6), ll(10, 6)));
		root("chicken", k(0, -0.05f, 0, 0, -14, 0), k(0.12f, -0.1f, 0, 0, -20, 0), k(0.25f, -0.05f, 0, 0, -14, 0), k(0.37f, -0.1f, 0, 0, -20, 0), k(0.5f, 0.05f, 0, 10, -10, 6), k(0.75f, 0.05f, 0, -10, -10, -6), k(1, -0.05f, 0, 0, -14, 0));
		loop("headbang", 760,
				p(0, h(-24, 0, 0), null, rf(0.3f, -0.55f, 0.75f), lf(0.3f, -0.55f, 0.75f), rl(8, 5), ll(-12, 5)), p(0.45f, h(44, 0, 0), null, rf(0.3f, -0.8f, 0.6f), lf(0.3f, -0.8f, 0.6f), rl(12, 5), ll(-8, 5)), p(1, h(-24, 0, 0), null, rf(0.3f, -0.55f, 0.75f), lf(0.3f, -0.55f, 0.75f), rl(8, 5), ll(-12, 5)));
		root("headbang", k(0, 0, 0, 0, 5, 0), k(0.45f, -0.06f, 0, 0, -26, 0), k(1, 0, 0, 0, 5, 0));
		float[] neckL = ls(0.92f, 0.16f, 0.42f), strumUp = rf(-0.45f, -0.55f, 0.7f), strumDn = rf(-0.3f, -0.85f, 0.45f);
		loop("airguitar", 1200,
				p(0, h(18, 18, 0), null, strumUp, neckL, rl(10, 8), ll(-6, 10)), p(0.17f, h(22, 14, 0), null, strumDn, neckL, rl(10, 8), ll(-6, 10)), p(0.33f, h(14, 18, 5), null, strumUp, ls(0.96f, 0.05f, 0.4f), rl(10, 8), ll(-6, 10)), p(0.5f, h(-20, 10, 0), null, strumDn, ls(0.88f, 0.42f, 0.4f), rl(20, 6), ll(-14, 8)),
				p(0.67f, h(-24, 6, -4), null, strumUp, ls(0.88f, 0.42f, 0.4f), rl(20, 6), ll(-14, 8)), p(0.83f, h(12, 14, 0), null, strumDn, neckL, rl(10, 8), ll(-6, 10)), p(1, h(18, 18, 0), null, strumUp, neckL, rl(10, 8), ll(-6, 10)));
		root("airguitar", k(0, 0, 0, 14, -9, 0), k(0.17f, -0.04f, 0, 14, -13, 0), k(0.33f, 0, 0, 14, -6, 3), k(0.5f, 0.02f, 0, 14, 15, 0), k(0.67f, 0, 0, 14, 17, -3), k(0.83f, -0.04f, 0, 14, -9, 0), k(1, 0, 0, 14, -9, 0));
		float[] hitR = rf(0.12f, -0.4f, 0.9f), hitL = lf(0.12f, -0.4f, 0.9f), upR = rf(0.35f, 0.5f, 0.75f), upL = lf(0.35f, 0.5f, 0.75f);
		loop("drums", 1000,
				p(0, h(8, 8, 0), null, hitR, upL, rl(84, 12), ll(84, 12)), p(0.25f, h(2, -8, 0), null, upR, hitL, rl(84, 12), ll(84, 12)), p(0.5f, h(8, 8, 0), null, hitR, upL, rl(84, 12), ll(84, 12)), p(0.62f, h(-14, 26, 0), null, rs(0.9f, 0.55f, 0.35f), hitL, rl(84, 12), ll(84, 12)), p(0.76f, h(10, 26, 0), null, rs(0.95f, -0.05f, 0.45f), upL, rl(84, 12), ll(84, 12)), p(1, h(8, 8, 0), null, hitR, upL, rl(84, 12), ll(84, 12)));
		root("drums", k(0, -0.46f, 0, 0, -4, 2), k(0.25f, -0.45f, 0, 0, -2, -2), k(0.5f, -0.46f, 0, 0, -4, 2), k(0.62f, -0.44f, 0, 0, 4, -3), k(0.76f, -0.46f, 0, 0, -4, -4), k(1, -0.46f, 0, 0, -4, 2));
		loop("spin", 900,
				p(0, h(-10, 0, 0), null, rs(0.95f, 0.35f, 0), ls(0.95f, 0.35f, 0), rl(0, 0), ll(-4, 0)), p(0.5f, h(-14, 0, 0), null, rs(0.95f, 0.5f, 0), ls(0.95f, 0.5f, 0), rl(24, 0), ll(-4, 0)), p(1, h(-10, 0, 0), null, rs(0.95f, 0.35f, 0), ls(0.95f, 0.35f, 0), rl(0, 0), ll(-4, 0)));
		root("spin", k(0, 0, 0, 0, 0, 0), k(1, 0.02f, 0, 360, 0, 0));

		// ---- moves
		one("backflip", 1200,
				p(0, z, null, downR, downL, z, z), p(0.16f, h(14, 0, 0), null, rf(0.1f, -0.7f, -0.7f), lf(0.1f, -0.7f, -0.7f), rl(34, 2), ll(34, 2)), p(0.3f, h(-26, 0, 0), null, rf(0.1f, 1, 0.3f), lf(0.1f, 1, 0.3f), rl(-10, 2), ll(-10, 2)),
				p(0.55f, h(18, 0, 0), null, rf(0, -0.4f, 0.9f), lf(0, -0.4f, 0.9f), rl(108, 4), ll(108, 4)), p(0.82f, h(0, 0, 0), null, rs(0.8f, 0, 0.5f), ls(0.8f, 0, 0.5f), rl(26, 5), ll(26, 5)), p(0.92f, h(12, 0, 0), null, rs(0.7f, -0.5f, 0.5f), ls(0.7f, -0.5f, 0.5f), rl(30, 5), ll(30, 5)), p(1, z, null, downR, downL, z, z));
		root("backflip", k(0, 0, 0, 0, 0, 0), k(0.16f, -0.18f, 0, 0, -22, 0), k(0.3f, 0.6f, 50, 0, 0, 0), k(0.55f, 1.3f, 200, 0, 0, 0), k(0.82f, 0.2f, 350, 0, 0, 0), k(0.92f, -0.16f, 360, 0, -16, 0), k(1, 0, 360, 0, 0, 0));
		one("cartwheel", 1300,
				p(0, z, null, rs(0.7f, 0.8f, 0), ls(0.7f, 0.8f, 0), z, z), p(0.14f, z, null, rs(0.25f, 1, 0), ls(0.25f, 1, 0), rl(0, 4), ll(0, 24)), p(0.5f, h(-12, 0, 0), null, rs(0.2f, 1, 0), ls(0.2f, 1, 0), rl(0, 38), ll(0, 38)),
				p(0.84f, z, null, rs(0.4f, 1, 0), ls(0.4f, 1, 0), rl(0, 16), ll(0, 6)), p(1, z, null, downR, downL, z, z));
		root("cartwheel", k(0, 0, 0, 0, 0, 0), k(0.14f, 0, 0, 0, 0, 14), k(0.5f, 0.25f, 0, 0, 0, 180), k(0.84f, 0, 0, 0, 0, 346), k(1, 0, 0, 0, 0, 360));
		loop("jumpingjacks", 760,
				p(0, z, null, rs(0.12f, -1, 0), ls(0.12f, -1, 0), rl(0, 1), ll(0, 1)), p(0.5f, h(-8, 0, 0), null, rs(0.28f, 1, 0), ls(0.28f, 1, 0), rl(0, 22), ll(0, 22)), p(1, z, null, rs(0.12f, -1, 0), ls(0.12f, -1, 0), rl(0, 1), ll(0, 1)));
		root("jumpingjacks", k(0, 0, 0, 0, 0, 0), k(0.25f, 0.28f, 0, 0, 0, 0), k(0.5f, -0.05f, 0, 0, 0, 0), k(0.75f, 0.28f, 0, 0, 0, 0), k(1, 0, 0, 0, 0, 0));
		loop("pushups", 1300,
				p(0, h(-50, 0, 0), null, rf(0.25f, 0, 1), lf(0.25f, 0, 1), rl(0, 0), ll(0, 0)), p(0.5f, h(-40, 0, 0), null, rs(0.9f, -0.2f, 0.42f), ls(0.9f, -0.2f, 0.42f), rl(0, 0), ll(0, 0)), p(1, h(-50, 0, 0), null, rf(0.25f, 0, 1), lf(0.25f, 0, 1), rl(0, 0), ll(0, 0)));
		root("pushups", k(0, -0.36f, -72, 0, 0, 0), k(0.5f, -0.66f, -86, 0, 0, 0), k(1, -0.36f, -72, 0, 0, 0));
		one("stretch", 3000,
				p(0, z, null, downR, downL, null, null), p(0.18f, h(-22, 0, 0), null, rs(0.12f, 1, 0), ls(0.12f, 1, 0), null, null), p(0.36f, h(-10, 0, 16), null, rs(0.2f, 1, 0), hipL, rl(0, 8), ll(0, 8)), p(0.5f, h(-10, 0, 16), null, rs(0.2f, 1, 0), hipL, rl(0, 8), ll(0, 8)),
				p(0.66f, h(-10, 0, -16), null, hipR, ls(0.2f, 1, 0), rl(0, 8), ll(0, 8)), p(0.8f, h(-10, 0, -16), null, hipR, ls(0.2f, 1, 0), rl(0, 8), ll(0, 8)), p(1, z, null, downR, downL, z, z));
		root("stretch", k(0, 0, 0, 0, 0, 0), k(0.18f, 0.05f, 0, 0, 12, 0), k(0.36f, 0, 0, 0, 0, 22), k(0.5f, 0, 0, 0, 0, 25), k(0.66f, 0, 0, 0, 0, -22), k(0.8f, 0, 0, 0, 0, -25), k(1, 0, 0, 0, 0, 0));
		loop("swim", 1700,
				p(0, h(-55, 0, 0), null, rs(0.15f, 1, 0.1f), ls(0.15f, 1, 0.1f), rl(10, 2), ll(-10, 2)), p(0.25f, h(-60, 14, 0), null, rs(0.95f, 0.3f, 0.3f), ls(0.15f, 1, 0.1f), rl(-10, 2), ll(10, 2)), p(0.5f, h(-55, 0, 0), null, rs(0.3f, -0.95f, 0.1f), ls(0.5f, 0.9f, 0.1f), rl(10, 2), ll(-10, 2)),
				p(0.75f, h(-60, -14, 0), null, rs(0.5f, 0.9f, -0.1f), ls(0.95f, -0.3f, 0.3f), rl(-10, 2), ll(10, 2)), p(1, h(-55, 0, 0), null, rs(0.15f, 1, 0.1f), ls(0.15f, 1, 0.1f), rl(10, 2), ll(-10, 2)));
		root("swim", k(0, 0.12f, -82, 0, 0, 0), k(0.25f, 0.18f, -80, 5, 0, 0), k(0.5f, 0.12f, -82, 0, 0, 0), k(0.75f, 0.18f, -80, -5, 0, 0), k(1, 0.12f, -82, 0, 0, 0));
		one("tpose", 3000, p(0, z, null, rs(1, 0, 0), ls(1, 0, 0), z, z), p(1, z, null, rs(1, 0, 0), ls(1, 0, 0), z, z));
		root("tpose", k(0, 0, 0, 0, 0, 0), k(0.2f, 0.25f, 0, 0, 0, 0), k(0.5f, 0.32f, 0, 360, 0, 0), k(0.8f, 0.25f, 0, 360, 0, 0), k(1, 0, 0, 360, 0, 0));

		// ---- moods
		one("cry", 3200,
				p(0, h(14, 0, 0), null, rf(0, -0.5f, 0.8f), lf(0, -0.5f, 0.8f), null, null), p(0.14f, h(30, 0, 4), null, rf(-0.42f, 0.62f, 0.62f), lf(-0.42f, 0.62f, 0.62f), null, null), p(0.3f, h(36, 0, -4), null, rf(-0.36f, 0.58f, 0.66f), lf(-0.46f, 0.64f, 0.6f), null, null),
				p(0.46f, h(30, 0, 4), null, rf(-0.46f, 0.64f, 0.6f), lf(-0.36f, 0.58f, 0.66f), null, null), p(0.62f, h(36, 0, -4), null, rf(-0.36f, 0.58f, 0.66f), lf(-0.46f, 0.64f, 0.6f), null, null), p(0.78f, h(30, 0, 4), null, rf(-0.46f, 0.64f, 0.6f), lf(-0.36f, 0.58f, 0.66f), null, null), p(1, h(10, 0, 0), null, rf(0, -0.7f, 0.5f), lf(0, -0.7f, 0.5f), null, null));
		root("cry", k(0, 0, 0, 0, -6, 0), k(0.14f, -0.02f, 0, 0, -16, 2), k(0.3f, -0.05f, 0, 0, -20, -2), k(0.46f, -0.02f, 0, 0, -16, 2), k(0.62f, -0.05f, 0, 0, -20, -2), k(0.78f, -0.02f, 0, 0, -16, 2), k(1, 0, 0, 0, 0, 0));
		one("rage", 2400,
				p(0, h(6, 0, 0), null, rf(0.35f, -0.7f, 0.55f), lf(0.35f, -0.7f, 0.55f), null, null), p(0.14f, h(-14, 0, 6), null, rs(0.5f, 0.85f, 0.2f), ls(0.5f, 0.85f, 0.2f), rl(60, 4), ll(0, 4)), p(0.26f, h(16, 0, 0), null, rf(0.35f, -0.65f, 0.65f), lf(0.35f, -0.65f, 0.65f), rl(0, 4), ll(0, 4)),
				p(0.4f, h(-14, 0, -6), null, rs(0.5f, 0.85f, 0.2f), ls(0.5f, 0.85f, 0.2f), rl(0, 4), ll(60, 4)), p(0.52f, h(16, 0, 0), null, rf(0.35f, -0.65f, 0.65f), lf(0.35f, -0.65f, 0.65f), rl(0, 4), ll(0, 4)), p(0.68f, h(-32, 0, 0), null, rs(0.75f, -0.35f, 0.5f), ls(0.75f, -0.35f, 0.5f), rl(6, 10), ll(6, 10)),
				p(0.88f, h(-30, 0, 0), null, rs(0.75f, -0.35f, 0.5f), ls(0.75f, -0.35f, 0.5f), rl(6, 10), ll(6, 10)), p(1, z, null, downR, downL, z, z));
		root("rage", k(0, 0, 0, 0, -8, 0), k(0.14f, 0.08f, 0, 0, 7, -4), k(0.26f, -0.06f, 0, 0, -16, 0), k(0.4f, 0.08f, 0, 0, 7, 4), k(0.52f, -0.06f, 0, 0, -16, 0), k(0.68f, -0.03f, 0, 0, 15, 0), k(0.88f, -0.03f, 0, 0, 14, 0), k(1, 0, 0, 0, 0, 0));
		loop("popcorn", 1800,
				p(0, h(-6, 8, 0), null, rf(-0.3f, -0.6f, 0.75f), lf(-0.45f, -0.35f, 0.8f), z, z), p(0.3f, h(6, 8, 0), null, rf(-0.5f, 0.45f, 0.72f), lf(-0.45f, -0.35f, 0.8f), z, z), p(0.4f, h(0, 8, 0), null, rf(-0.5f, 0.42f, 0.72f), lf(-0.45f, -0.35f, 0.8f), z, z), p(0.5f, h(6, 8, 0), null, rf(-0.45f, 0.1f, 0.85f), lf(-0.45f, -0.35f, 0.8f), z, z),
				p(0.7f, h(-6, -6, 0), null, rf(-0.3f, -0.6f, 0.75f), lf(-0.45f, -0.35f, 0.8f), z, z), p(1, h(-6, 8, 0), null, rf(-0.3f, -0.6f, 0.75f), lf(-0.45f, -0.35f, 0.8f), z, z));
		root("popcorn", k(0, 0, 0, 0, 5, 0), k(0.5f, 0, 0, 0, 7, 2), k(1, 0, 0, 0, 5, 0));
		loop("worship", 2600,
				p(0, h(-24, 0, 0), null, rs(0.25f, 1, 0.2f), ls(0.25f, 1, 0.2f), rl(-88, 3), ll(-88, 3)), p(0.4f, h(10, 0, 0), null, rs(0.2f, 1, 0.35f), ls(0.2f, 1, 0.35f), rl(-88, 3), ll(-88, 3)), p(0.6f, h(10, 0, 0), null, rs(0.2f, 1, 0.35f), ls(0.2f, 1, 0.35f), rl(-88, 3), ll(-88, 3)), p(1, h(-24, 0, 0), null, rs(0.25f, 1, 0.2f), ls(0.25f, 1, 0.2f), rl(-88, 3), ll(-88, 3)));
		root("worship", k(0, -0.62f, 0, 0, 8, 0), k(0.4f, -0.62f, 0, 0, -74, 0), k(0.6f, -0.62f, 0, 0, -74, 0), k(1, -0.62f, 0, 0, 8, 0));
		loop("zombie", 1800,
				p(0, h(6, 0, -12), null, rf(0.08f, 0.08f, 1), lf(0.08f, -0.14f, 1), rl(20, 0), ll(-14, 0)), p(0.5f, h(6, 0, 12), null, rf(0.08f, -0.14f, 1), lf(0.08f, 0.08f, 1), rl(-14, 0), ll(20, 0)), p(1, h(6, 0, -12), null, rf(0.08f, 0.08f, 1), lf(0.08f, -0.14f, 1), rl(20, 0), ll(-14, 0)));
		root("zombie", k(0, 0, 0, -9, -6, -7), k(0.25f, -0.04f, 0, 0, -9, 0), k(0.5f, 0, 0, 9, -6, 7), k(0.75f, -0.04f, 0, 0, -9, 0), k(1, 0, 0, -9, -6, -7));

		// ---- resting
		loop("sit", 4000,
				p(0, z, null, rf(0.4f, -0.9f, -0.35f), lf(0.4f, -0.9f, -0.35f), rl(88, 9), ll(88, 9)), p(0.5f, h(4, 10, 0), null, rf(0.4f, -0.9f, -0.38f), lf(0.4f, -0.9f, -0.38f), rl(86, 9), ll(90, 9)), p(1, z, null, rf(0.4f, -0.9f, -0.35f), lf(0.4f, -0.9f, -0.35f), rl(88, 9), ll(88, 9)));
		root("sit", k(0, -0.6f, 0, 0, 7, 0), k(0.5f, -0.6f, 0, 0, 10, 0), k(1, -0.6f, 0, 0, 7, 0));
		loop("meditate", 4200,
				p(0, h(4, 0, 0), null, rf(0.3f, -0.65f, 0.7f), lf(0.3f, -0.65f, 0.7f), a(-84, -36, 0), a(-76, 36, 0)), p(0.5f, h(-2, 0, 0), null, rf(0.34f, -0.6f, 0.72f), lf(0.34f, -0.6f, 0.72f), a(-84, -36, 0), a(-76, 36, 0)), p(1, h(4, 0, 0), null, rf(0.3f, -0.65f, 0.7f), lf(0.3f, -0.65f, 0.7f), a(-84, -36, 0), a(-76, 36, 0)));
		root("meditate", k(0, -0.18f, 0, 0, 0, 0), k(0.5f, 0.02f, 0, 0, 0, 0), k(1, -0.18f, 0, 0, 0, 0));
		loop("lay", 4000,
				p(0, h(-6, 0, 0), null, rs(0.55f, 0.85f, -0.05f), ls(0.55f, 0.85f, -0.05f), rl(0, 8), ll(0, 8)), p(0.5f, h(-6, 16, 0), null, rs(0.5f, 0.88f, -0.05f), ls(0.55f, 0.85f, -0.05f), rl(26, 6), ll(0, 8)), p(1, h(-6, 0, 0), null, rs(0.55f, 0.85f, -0.05f), ls(0.55f, 0.85f, -0.05f), rl(0, 8), ll(0, 8)));
		root("lay", k(0, -0.76f, 90, 0, 0, 0), k(1, -0.76f, 90, 0, 0, 0));
		loop("sleep", 3800,
				p(0, h(0, 0, 14), null, rf(-0.6f, -0.6f, 0.42f), ls(0.5f, -0.8f, 0), rl(0, 6), ll(0, 6)), p(0.5f, h(-5, 0, 16), null, rf(-0.6f, -0.55f, 0.48f), ls(0.52f, -0.8f, 0), rl(0, 6), ll(0, 6)), p(1, h(0, 0, 14), null, rf(-0.6f, -0.6f, 0.42f), ls(0.5f, -0.8f, 0), rl(0, 6), ll(0, 6)));
		root("sleep", k(0, -0.76f, 90, 0, 0, 0), k(0.5f, -0.74f, 90, 0, 0, 0), k(1, -0.76f, 90, 0, 0, 0));
		one("kneel", 3200,
				p(0, z, null, downR, downL, z, z), p(0.16f, h(22, 0, 0), null, rf(-0.65f, -0.35f, 0.6f), ls(0.4f, -0.9f, -0.1f), rl(82, 2), ll(-46, 2)), p(0.5f, h(28, 0, 0), null, rf(-0.65f, -0.35f, 0.6f), ls(0.4f, -0.9f, -0.1f), rl(82, 2), ll(-46, 2)), p(0.85f, h(22, 0, 0), null, rf(-0.65f, -0.35f, 0.6f), ls(0.4f, -0.9f, -0.1f), rl(82, 2), ll(-46, 2)), p(1, z, null, downR, downL, z, z));
		root("kneel", k(0, 0, 0, 0, 0, 0), k(0.16f, -0.36f, 0, 0, -8, 0), k(0.5f, -0.37f, 0, 0, -12, 0), k(0.85f, -0.36f, 0, 0, -8, 0), k(1, 0, 0, 0, 0, 0));
		float[] hugR = rf(-0.45f, 0.02f, 0.85f), hugL = lf(-0.45f, -0.12f, 0.85f), wideR = rf(0.85f, 0.1f, 0.6f), wideL = lf(0.85f, 0.1f, 0.6f);
		one("hug", 2600,
				p(0, z, null, wideR, wideL, null, null), p(0.16f, h(-6, 0, 0), null, wideR, wideL, null, null), p(0.34f, h(8, 0, 14), null, hugR, hugL, null, null), p(0.55f, h(8, 0, 16), null, hugR, hugL, null, null), p(0.78f, h(8, 0, 14), null, hugR, hugL, null, null), p(1, z, null, rf(0.5f, -0.7f, 0.4f), lf(0.5f, -0.7f, 0.4f), null, null));
		root("hug", k(0, 0, 0, 0, 4, 0), k(0.16f, 0.02f, 0, 0, 6, 0), k(0.34f, 0, 0, 0, -9, 0), k(0.5f, 0, 0, 0, -9, 5), k(0.66f, 0, 0, 0, -9, -5), k(0.78f, 0, 0, 0, -9, 3), k(1, 0, 0, 0, 0, 0));

		// ---- for two (both do the same, facing each other)
		one("duo_highfive", 1600,
				p(0, null, null, rf(0.2f, -0.7f, -0.5f), downL, null, null), p(0.28f, h(-10, 0, 0), null, rf(0.15f, 1, -0.15f), downL, rl(-10, 0), ll(8, 0)), p(0.44f, h(-4, 0, 0), null, rf(-0.02f, 0.62f, 0.8f), downL, rl(-6, 0), ll(14, 0)), p(0.58f, h(-6, 0, 0), null, rf(0.25f, 0.95f, 0.35f), downL, null, null), p(1, null, null, rf(0.1f, -0.8f, 0.4f), downL, z, z));
		root("duo_highfive", k(0, 0, 0, 0, 0, 0), k(0.28f, 0.1f, 0, 12, 7, 0), k(0.44f, 0.16f, 0, -8, -9, 0), k(0.58f, 0.03f, 0, 0, 3, 0), k(1, 0, 0, 0, 0, 0));
		one("duo_hug", 2600,
				p(0, null, null, wideR, wideL, null, null), p(0.16f, h(-6, 0, 0), null, wideR, wideL, null, null), p(0.34f, h(8, 0, 14), null, hugR, hugL, null, null), p(0.55f, h(8, 0, 16), null, hugR, hugL, null, null), p(0.8f, h(8, 0, 14), null, hugR, hugL, null, null), p(1, null, null, rf(0.5f, -0.7f, 0.4f), lf(0.5f, -0.7f, 0.4f), null, null));
		root("duo_hug", k(0, 0, 0, 0, 4, 0), k(0.34f, 0, 0, 0, -10, 0), k(0.5f, 0, 0, 0, -10, 5), k(0.66f, 0, 0, 0, -10, -5), k(0.8f, 0, 0, 0, -10, 0), k(1, 0, 0, 0, 0, 0));
		float[] shR = rf(-0.12f, -0.1f, 1), shR2 = rf(-0.12f, -0.38f, 0.95f);
		one("duo_handshake", 2000,
				p(0, null, null, rf(0.1f, -0.7f, 0.5f), downL, null, null), p(0.2f, h(4, 0, 0), null, shR, downL, null, null), p(0.33f, h(8, 0, 0), null, shR2, downL, null, null), p(0.46f, h(2, 0, 0), null, shR, downL, null, null), p(0.59f, h(8, 0, 0), null, shR2, downL, null, null), p(0.72f, h(2, 0, 0), null, shR, downL, null, null), p(1, null, null, downR, downL, null, null));
		root("duo_handshake", k(0, 0, 0, 0, 0, 0), k(0.2f, 0, 0, -6, -7, 0), k(0.72f, 0, 0, -6, -7, 0), k(1, 0, 0, 0, 0, 0));
		one("duo_fistbump", 1500,
				p(0, null, null, rf(0.1f, -0.6f, -0.4f), downL, null, null), p(0.3f, h(4, 0, 0), null, rf(0.3f, -0.45f, 0.1f), downL, null, null), p(0.46f, h(0, 0, 0), null, rf(-0.05f, 0, 1), downL, rl(12, 0), ll(-8, 0)), p(0.58f, h(0, 0, 0), null, rf(-0.05f, 0, 1), downL, rl(12, 0), ll(-8, 0)),
				p(0.78f, h(-10, 0, 0), null, rs(0.7f, 0.7f, 0.35f), downL, null, null), p(1, null, null, downR, downL, z, z));
		root("duo_fistbump", k(0, 0, 0, 0, 0, 0), k(0.3f, 0, 0, 16, 2, 0), k(0.46f, 0, 0, -12, -7, 0), k(0.58f, 0, 0, -12, -7, 0), k(0.78f, 0.05f, 0, 8, 7, 0), k(1, 0, 0, 0, 0, 0));
		loop("duo_dance", 1600,
				p(0, h(0, 0, -8), null, rs(0.65f, 0.8f, 0.2f), ls(0.65f, 0.4f, 0.2f), rl(18, 4), ll(-10, 4)), p(0.25f, h(-8, 0, 0), null, rs(0.75f, 0.5f, 0.3f), ls(0.75f, 0.5f, 0.3f), rl(2, 4), ll(2, 4)), p(0.5f, h(0, 0, 8), null, rs(0.65f, 0.4f, 0.2f), ls(0.65f, 0.8f, 0.2f), rl(-10, 4), ll(18, 4)),
				p(0.75f, h(-8, 0, 0), null, rs(0.75f, 0.5f, 0.3f), ls(0.75f, 0.5f, 0.3f), rl(2, 4), ll(2, 4)), p(1, h(0, 0, -8), null, rs(0.65f, 0.8f, 0.2f), ls(0.65f, 0.4f, 0.2f), rl(18, 4), ll(-10, 4)));
		root("duo_dance", k(0, 0, 0, 14, 0, 6), k(0.25f, 0.09f, 0, 0, 3, 0), k(0.5f, 0, 0, -14, 0, -6), k(0.75f, 0.09f, 0, 0, 3, 0), k(1, 0, 0, 14, 0, 6));
		ANIMS.put("duo_bow", ANIMS.get("bow"));
		root("duo_bow", ROOT.get("bow"));
	}

	/** Weight of the emote right now: eases in, and one-shots ease out at the end. */
	private static float weight(String id, Anim an, float t) {
		float dur = an.ms / 1000f;
		float w = smooth(Math.min(1f, t / BLEND_IN));
		if (!an.loop) w *= smooth(Math.min(1f, Math.max(0f, (dur - t) / BLEND_OUT)));
		return w;
	}

	/** Whole-body move for an emote, applied by the renderer: {up, flip, turn, bend, roll}, or null. */
	public static float[] root(int entityId) {
		Object[] em = Cosmetics.emoteOfEntity(entityId);
		if (em == null) return null;
		String id = (String) em[0];
		float[][] kf = ROOT.get(id);
		Anim an = ANIMS.get(id);
		if (kf == null || an == null) return null;
		float t = ((Long) em[1]) / 1000f, dur = an.ms / 1000f;
		float f = an.loop ? (t % dur) / dur : Math.min(1f, t / dur);
		int i = 0;
		while (i < kf.length - 2 && f > kf[i + 1][0]) i++;
		float[] a0 = kf[i], a1 = kf[Math.min(kf.length - 1, i + 1)];
		float u = a1[0] > a0[0] ? smooth(Math.max(0, Math.min(1, (f - a0[0]) / (a1[0] - a0[0])))) : 0;
		float w = weight(id, an, t);
		float[] out = new float[5];
		for (int c = 0; c < 5; c++) out[c] = (a0[c + 1] + (a1[c + 1] - a0[c + 1]) * u) * w;
		// spins and flips finish their full turn instead of unwinding
		if (id.equals("cartwheel")) out[4] = a0[5] + (a1[5] - a0[5]) * u;
		if (id.equals("backflip") || id.equals("tpose")) { out[1] = a0[2] + (a1[2] - a0[2]) * u; out[2] = a0[3] + (a1[3] - a0[3]) * u; }
		return out;
	}

	private static final float BLEND_IN = 0.12f, BLEND_OUT = 0.2f;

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
		float[] r = root(s.id);
		if (r != null && r[3] != 0) {
			// the hips bend, the legs stay where they were
			float b = (float) Math.toRadians(r[3]);
			m.rightLeg.pitch += b;
			m.leftLeg.pitch += b;
		}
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
		float span = Math.max(1e-4f, b.t - a.t);
		float u = Math.max(0, Math.min(1, (f - a.t) / span));
		// eased straight moves between key poses (crisp, like hand-made Minecraft animations; no floaty overshoot)
		float e = ease(u, an.loop);
		float pitch = (float) Math.toRadians(pa[0] + (pb[0] - pa[0]) * e);
		float yaw = (float) Math.toRadians(pa[1] + (pb[1] - pa[1]) * e);
		float roll = (float) Math.toRadians(pa[2] + (pb[2] - pa[2]) * e);
		mp.pitch += (pitch - mp.pitch) * w;
		mp.yaw += (yaw - mp.yaw) * w;
		mp.roll += (roll - mp.roll) * w;
	}

	/** Ease in and out; loops use a gentler sine so dances keep a steady beat. */
	private static float ease(float u, boolean loop) {
		if (loop) return (float) (0.5 - 0.5 * Math.cos(Math.PI * u));
		return u < 0.5f ? 4 * u * u * u : 1 - (float) Math.pow(-2 * u + 2, 3) / 2;
	}

	private static float cr(float p0, float p1, float p2, float p3, float t) {
		float t2 = t * t, t3 = t2 * t;
		return 0.5f * ((2 * p1) + (-p0 + p2) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t2 + (-p0 + 3 * p1 - 3 * p2 + p3) * t3);
	}

	private static float smooth(float x) { return x * x * (3 - 2 * x); }
}
