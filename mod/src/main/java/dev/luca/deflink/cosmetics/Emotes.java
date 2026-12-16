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
		// ---- emotes for two
		ANIMS.put("duo_highfive", new Anim(1600, false,
				p(0, null, null, a(-60, 0, 0), null, null, null),
				p(0.3f, a(-10, 0, 0), null, a(-170, 10, -10), null, null, null),
				p(0.45f, a(-5, 0, 0), null, a(-145, 10, -5), null, null, null),
				p(0.6f, a(-5, 0, 0), null, a(-160, 10, -10), null, null, null),
				p(1, null, null, a(-40, 0, 0), null, null, null)));
		ANIMS.put("duo_hug", new Anim(2400, false,
				p(0, null, null, a(-70, -35, 0), a(-70, 35, 0), null, null),
				p(0.3f, a(10, 0, 8), null, a(-85, 35, 0), a(-85, -35, 0), null, null),
				p(0.5f, a(10, 0, -8), null, a(-85, 40, 0), a(-85, -40, 0), null, null),
				p(0.75f, a(10, 0, 8), null, a(-85, 35, 0), a(-85, -35, 0), null, null),
				p(1, null, null, a(-30, 0, 0), a(-30, 0, 0), null, null)));
		ANIMS.put("duo_handshake", new Anim(1900, false,
				p(0, null, null, a(-50, 15, 0), null, null, null),
				p(0.25f, a(5, 0, 0), null, a(-70, 15, 0), null, null, null),
				p(0.4f, null, null, a(-50, 15, 0), null, null, null),
				p(0.55f, a(5, 0, 0), null, a(-70, 15, 0), null, null, null),
				p(0.7f, null, null, a(-50, 15, 0), null, null, null),
				p(1, null, null, a(-20, 0, 0), null, null, null)));
		ANIMS.put("duo_fistbump", new Anim(1400, false,
				p(0, null, null, a(-20, 0, 0), null, null, null),
				p(0.3f, null, a(0, -10, 0), a(-40, 0, 0), null, null, null),
				p(0.5f, a(-5, 0, 0), a(0, 5, 0), a(-90, 5, 0), null, null, null),
				p(0.7f, null, null, a(-85, 5, 0), null, null, null),
				p(1, null, null, a(-10, 0, 0), null, null, null)));
		ANIMS.put("duo_dance", new Anim(1600, true,
				p(0, a(0, 0, -8), null, a(-150, 0, 30), a(-150, 0, -30), a(-20, 0, 0), a(15, 0, 0)),
				p(0.25f, a(-8, 0, 0), null, a(-120, 0, 10), a(-120, 0, -10), a(0, 0, 0), a(0, 0, 0)),
				p(0.5f, a(0, 0, 8), null, a(-150, 0, 30), a(-150, 0, -30), a(15, 0, 0), a(-20, 0, 0)),
				p(0.75f, a(-8, 0, 0), null, a(-120, 0, 10), a(-120, 0, -10), a(0, 0, 0), a(0, 0, 0)),
				p(1, a(0, 0, -8), null, a(-150, 0, 30), a(-150, 0, -30), a(-20, 0, 0), a(15, 0, 0))));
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

	/**
	 * Whole-body movement: keyframes of {t, up (blocks), flip (whole body, degrees), turn (degrees),
	 * bend (at the hips, legs stay planted), roll (side lean)}. Positive flip/bend tips backwards.
	 */
	static final Map<String, float[][]> ROOT = new HashMap<>();

	private static float[] k(float t, float up, float flip, float turn, float bend, float roll) { return new float[]{t, up, flip, turn, bend, roll}; }

	static {
		float[] z = a(0, 0, 0);
		// ---- new whole-body emotes
		ANIMS.put("backflip", new Anim(1100, false,
				p(0, a(0, 0, 0), null, a(-20, 0, 20), a(-20, 0, -20), a(-10, 0, 0), a(-10, 0, 0)),
				p(0.15f, a(10, 0, 0), null, a(30, 0, 20), a(30, 0, -20), a(-30, 0, 0), a(-30, 0, 0)),
				p(0.3f, a(-30, 0, 0), null, a(-170, 0, 15), a(-170, 0, -15), a(-20, 0, 0), a(-20, 0, 0)),
				p(0.55f, a(-20, 0, 0), null, a(-60, 0, 25), a(-60, 0, -25), a(-100, 0, 0), a(-100, 0, 0)),
				p(0.85f, a(0, 0, 0), null, a(-40, 0, 40), a(-40, 0, -40), a(-20, 0, 0), a(-20, 0, 0)),
				p(1, z, null, a(0, 0, 10), a(0, 0, -10), z, z)));
		ROOT.put("backflip", new float[][]{k(0, 0, 0, 0, 0, 0), k(0.15f, -0.12f, 0, 0, -15, 0), k(0.3f, 0.6f, 60, 0, 0, 0),
				k(0.55f, 1.25f, 200, 0, 0, 0), k(0.85f, 0.25f, 340, 0, 0, 0), k(0.92f, -0.1f, 360, 0, -10, 0), k(1, 0, 360, 0, 0, 0)});
		ANIMS.put("sit", new Anim(4000, true,
				p(0, a(0, 0, 0), null, a(-20, 10, -5), a(-20, -10, 5), a(-90, 12, 0), a(-90, -12, 0)),
				p(0.5f, a(6, 8, 0), null, a(-22, 10, -5), a(-22, -10, 5), a(-88, 12, 0), a(-90, -12, 0)),
				p(1, a(0, 0, 0), null, a(-20, 10, -5), a(-20, -10, 5), a(-90, 12, 0), a(-90, -12, 0))));
		ROOT.put("sit", new float[][]{k(0, -0.56f, 0, 0, 0, 0), k(0.5f, -0.55f, 0, 0, -4, 0), k(1, -0.56f, 0, 0, 0, 0)});
		ANIMS.put("lay", new Anim(4000, true,
				p(0, a(-10, 0, 0), null, a(-170, 0, 20), a(-170, 0, -20), a(0, 0, 8), a(0, 0, -8)),
				p(0.5f, a(-10, 15, 0), null, a(-172, 0, 24), a(-172, 0, -24), a(-8, 0, 8), a(0, 0, -8)),
				p(1, a(-10, 0, 0), null, a(-170, 0, 20), a(-170, 0, -20), a(0, 0, 8), a(0, 0, -8))));
		ROOT.put("lay", new float[][]{k(0, -0.72f, 90, 0, 0, 0), k(1, -0.72f, 90, 0, 0, 0)});
		ANIMS.put("sleep", new Anim(3600, true,
				p(0, a(0, 0, 20), null, a(-10, 0, 10), a(-10, 0, -10), a(-15, 0, 0), a(0, 0, 0)),
				p(0.5f, a(4, 0, 22), null, a(-12, 0, 12), a(-12, 0, -12), a(-15, 0, 0), a(0, 0, 0)),
				p(1, a(0, 0, 20), null, a(-10, 0, 10), a(-10, 0, -10), a(-15, 0, 0), a(0, 0, 0))));
		ROOT.put("sleep", new float[][]{k(0, -0.72f, 90, 0, 0, 0), k(0.5f, -0.70f, 90, 0, 0, 0), k(1, -0.72f, 90, 0, 0, 0)});
		ANIMS.put("spin", new Anim(900, true,
				p(0, a(-10, 0, 0), null, a(0, 0, 85), a(0, 0, -85), a(0, 0, 4), a(0, 0, -4)),
				p(0.5f, a(-15, 0, 0), null, a(-10, 0, 95), a(-10, 0, -95), a(-10, 0, 4), a(0, 0, -4)),
				p(1, a(-10, 0, 0), null, a(0, 0, 85), a(0, 0, -85), a(0, 0, 4), a(0, 0, -4))));
		ROOT.put("spin", new float[][]{k(0, 0, 0, 0, 0, 0), k(0.5f, 0.08f, 0, 180, 0, 0), k(1, 0, 0, 360, 0, 0)});
		ANIMS.put("jumpingjacks", new Anim(700, true,
				p(0, z, null, a(0, 0, 10), a(0, 0, -10), a(0, 0, 3), a(0, 0, -3)),
				p(0.5f, a(-8, 0, 0), null, a(0, 0, 170), a(0, 0, -170), a(0, 0, 20), a(0, 0, -20)),
				p(1, z, null, a(0, 0, 10), a(0, 0, -10), a(0, 0, 3), a(0, 0, -3))));
		ROOT.put("jumpingjacks", new float[][]{k(0, 0, 0, 0, 0, 0), k(0.25f, 0.3f, 0, 0, 0, 0), k(0.5f, 0, 0, 0, 0, 0), k(0.75f, 0.3f, 0, 0, 0, 0), k(1, 0, 0, 0, 0, 0)});
		ANIMS.put("cry", new Anim(3000, false,
				p(0, a(30, 0, 0), null, a(-135, -28, 0), a(-135, 28, 0), null, null),
				p(0.25f, a(36, 0, 4), null, a(-140, -28, 0), a(-140, 28, 0), null, null),
				p(0.5f, a(30, 0, -4), null, a(-132, -28, 0), a(-132, 28, 0), null, null),
				p(0.75f, a(36, 0, 4), null, a(-140, -28, 0), a(-140, 28, 0), null, null),
				p(1, a(30, 0, 0), null, a(-135, -28, 0), a(-135, 28, 0), null, null)));
		ROOT.put("cry", new float[][]{k(0, 0, 0, 0, -12, 0), k(0.2f, -0.03f, 0, 0, -16, 2), k(0.4f, 0, 0, 0, -12, -2),
				k(0.6f, -0.03f, 0, 0, -16, 2), k(0.8f, 0, 0, 0, -12, -2), k(1, 0, 0, 0, -12, 0)});
		ANIMS.put("laugh", new Anim(2200, false,
				p(0, a(-25, 0, 0), null, a(-30, 0, 20), a(-30, 0, -20), null, null),
				p(0.2f, a(-35, 0, 0), null, a(-45, 0, 30), a(-45, 0, -30), null, null),
				p(0.4f, a(-20, 0, 0), null, a(-30, 0, 20), a(-30, 0, -20), null, null),
				p(0.6f, a(-35, 0, 0), null, a(-45, 0, 30), a(-45, 0, -30), null, null),
				p(0.8f, a(20, 0, 0), null, a(-70, -20, 0), a(-70, 20, 0), null, null),
				p(1, a(0, 0, 0), null, a(-20, 0, 10), a(-20, 0, -10), null, null)));
		ROOT.put("laugh", new float[][]{k(0, 0, 0, 0, 10, 0), k(0.2f, 0.04f, 0, 0, 16, 0), k(0.4f, 0, 0, 0, 8, 0),
				k(0.6f, 0.04f, 0, 0, 16, 0), k(0.8f, 0, 0, 0, -25, 0), k(1, 0, 0, 0, 0, 0)});
		ANIMS.put("hug", new Anim(2500, false,
				p(0, z, null, a(-80, -45, 0), a(-80, 45, 0), null, null),
				p(0.35f, a(10, 0, 0), null, a(-88, 35, 0), a(-88, -35, 0), null, null),
				p(0.7f, a(10, 10, 0), null, a(-88, 38, 0), a(-88, -38, 0), null, null),
				p(1, a(10, 0, 0), null, a(-88, 35, 0), a(-88, -35, 0), null, null)));
		ROOT.put("hug", new float[][]{k(0, 0, 0, 0, 0, 0), k(0.35f, 0, 0, 0, -10, 0), k(0.55f, 0, 0, 0, -10, 6), k(0.75f, 0, 0, 0, -10, -6), k(1, 0, 0, 0, -10, 0)});
		ANIMS.put("kneel", new Anim(3000, false,
				p(0, a(20, 0, 0), null, a(-15, 0, 5), a(-15, 0, -5), a(-70, 0, 0), a(75, 0, 0)),
				p(0.5f, a(28, 0, 0), null, a(-18, 0, 5), a(-18, 0, -5), a(-70, 0, 0), a(75, 0, 0)),
				p(1, a(20, 0, 0), null, a(-15, 0, 5), a(-15, 0, -5), a(-70, 0, 0), a(75, 0, 0))));
		ROOT.put("kneel", new float[][]{k(0, -0.38f, 0, 0, -8, 0), k(0.5f, -0.39f, 0, 0, -12, 0), k(1, -0.38f, 0, 0, -8, 0)});
		ANIMS.put("victory", new Anim(2400, false,
				p(0, a(-15, 0, 0), null, a(-170, 0, 10), a(-20, 0, -15), null, null),
				p(0.25f, a(-25, 0, 0), null, a(-175, 0, 25), a(-30, 0, -20), a(-30, 0, 0), a(10, 0, 0)),
				p(0.5f, a(-15, 0, 0), null, a(-165, 0, 10), a(-20, 0, -15), null, null),
				p(0.75f, a(-25, 0, 0), null, a(-175, 0, 25), a(-30, 0, -20), a(10, 0, 0), a(-30, 0, 0)),
				p(1, a(-15, 0, 0), null, a(-170, 0, 10), a(-20, 0, -15), null, null)));
		ROOT.put("victory", new float[][]{k(0, 0, 0, 0, 0, 0), k(0.25f, 0.4f, 0, 0, 5, 0), k(0.5f, 0, 0, 0, 0, 0), k(0.75f, 0.4f, 0, 0, 5, 0), k(1, 0, 0, 0, 0, 0)});

		// ---- movement for the older emotes, so they're not just arms
		ROOT.put("bow", new float[][]{k(0, 0, 0, 0, -10, 0), k(0.35f, 0, 0, 0, -50, 0), k(0.7f, 0, 0, 0, -50, 0), k(1, 0, 0, 0, -5, 0)});
		ROOT.put("dance", new float[][]{k(0, 0, 0, -15, 0, -4), k(0.25f, 0.08f, 0, 0, 0, 0), k(0.5f, 0, 0, 15, 0, 4), k(0.75f, 0.08f, 0, 0, 0, 0), k(1, 0, 0, -15, 0, -4)});
		ROOT.put("disco", new float[][]{k(0, 0, 0, 20, 0, 6), k(0.5f, -0.06f, 0, -20, 0, -6), k(1, 0, 0, 20, 0, 6)});
		ROOT.put("cheer", new float[][]{k(0, 0, 0, 0, 0, 0), k(0.25f, 0.35f, 0, 0, 6, 0), k(0.5f, 0, 0, 0, 0, 0), k(0.75f, 0.35f, 0, 0, 6, 0), k(1, 0, 0, 0, 0, 0)});
		ROOT.put("headbang", new float[][]{k(0, 0, 0, 0, 4, 0), k(0.5f, -0.04f, 0, 0, -18, 0), k(1, 0, 0, 0, 4, 0)});
		ROOT.put("flex", new float[][]{k(0, 0, 0, 0, 0, 0), k(0.3f, 0.06f, 0, 0, 8, 0), k(0.5f, 0.06f, 0, 20, 8, 0), k(0.7f, 0.06f, 0, -20, 8, 0), k(1, 0, 0, 0, 0, 0)});
		ROOT.put("zombie", new float[][]{k(0, 0, 0, -8, -6, -5), k(0.5f, -0.03f, 0, 8, -6, 5), k(1, 0, 0, -8, -6, -5)});
		ROOT.put("facepalm", new float[][]{k(0, 0, 0, 0, -8, 0), k(0.5f, -0.02f, 0, 0, -14, 3), k(1, 0, 0, 0, -10, 0)});
		ROOT.put("shrug", new float[][]{k(0, 0, 0, 0, 0, 0), k(0.3f, 0.06f, 0, 0, 4, 4), k(0.7f, 0.06f, 0, 0, 4, 4), k(1, 0, 0, 0, 0, 0)});
		ROOT.put("clap", new float[][]{k(0, 0, 0, 0, 0, 0), k(0.25f, 0.03f, 0, 0, -4, 0), k(0.5f, 0, 0, 0, 0, 0), k(0.75f, 0.03f, 0, 0, -4, 0), k(1, 0, 0, 0, 0, 0)});
		ROOT.put("wave", new float[][]{k(0, 0, 0, 0, 0, 0), k(0.3f, 0, 0, 0, 0, -5), k(0.6f, 0, 0, 0, 0, 3), k(1, 0, 0, 0, 0, 0)});
		ROOT.put("think", new float[][]{k(0, 0, 0, 0, 0, 0), k(0.5f, 0, 0, 10, 4, 4), k(1, 0, 0, 0, 0, 0)});
		ROOT.put("point", new float[][]{k(0, 0, 0, 0, -6, 0), k(1, 0, 0, 0, -6, 0)});
		ROOT.put("salute", new float[][]{k(0, 0, 0, 0, 3, 0), k(1, 0, 0, 0, 3, 0)});
		ROOT.put("tpose", new float[][]{k(0, 0, 0, 0, 0, 0), k(0.2f, 0.25f, 0, 0, 0, 0), k(0.5f, 0.25f, 0, 360, 0, 0), k(0.8f, 0.25f, 0, 360, 0, 0), k(1, 0, 0, 360, 0, 0)});

		// bow: the hips do the bending now (the body part alone would split from the arms)
		ANIMS.put("bow", new Anim(2200, false,
				p(0, a(10, 0, 0), null, a(-5, 0, 10), a(-5, 0, -10), null, null),
				p(0.35f, a(20, 0, 0), null, a(-10, 0, 5), a(-10, 0, -5), null, null),
				p(0.7f, a(20, 0, 0), null, a(-10, 0, 5), a(-10, 0, -5), null, null),
				p(1, a(5, 0, 0), null, a(-5, 0, 5), a(-5, 0, -5), null, null)));
		// same for dance: the root turns, not the torso
		ANIMS.put("dance", new Anim(1600, true,
				p(0, a(0, 0, -8), null, a(-110, 0, 40), a(-30, 0, -10), a(-20, 0, 0), a(15, 0, 0)),
				p(0.25f, a(-8, 0, 0), null, a(-140, 0, 20), a(-60, 0, -30), a(0, 0, 0), a(0, 0, 0)),
				p(0.5f, a(0, 0, 8), null, a(-30, 0, 10), a(-110, 0, -40), a(15, 0, 0), a(-20, 0, 0)),
				p(0.75f, a(-8, 0, 0), null, a(-60, 0, 30), a(-140, 0, -20), a(0, 0, 0), a(0, 0, 0)),
				p(1, a(0, 0, -8), null, a(-110, 0, 40), a(-30, 0, -10), a(-20, 0, 0), a(15, 0, 0))));
		ANIMS.put("disco", new Anim(1400, true,
				p(0, a(-10, 20, 0), null, a(-170, 0, 25), a(20, 0, -8), a(0, 0, 5), a(0, 0, -5)),
				p(0.5f, a(10, -20, 0), null, a(30, 0, 50), a(10, 0, -8), a(-25, 0, 5), a(10, 0, -5)),
				p(1, a(-10, 20, 0), null, a(-170, 0, 25), a(20, 0, -8), a(0, 0, 5), a(0, 0, -5))));
		ANIMS.put("duo_bow", ANIMS.get("bow"));
		ROOT.put("duo_bow", ROOT.get("bow"));
		ROOT.put("duo_dance", ROOT.get("dance"));
		ANIMS.put("headbang", new Anim(800, true,
				p(0, a(-25, 0, 0), null, a(-40, 0, 10), a(-40, 0, -10), null, null),
				p(0.5f, a(40, 0, 0), null, a(-60, 0, 10), a(-60, 0, -10), null, null),
				p(1, a(-25, 0, 0), null, a(-40, 0, 10), a(-40, 0, -10), null, null)));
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
