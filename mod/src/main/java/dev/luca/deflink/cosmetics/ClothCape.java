package dev.luca.deflink.cosmetics;

import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.util.Identifier;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Deflink capes as real cloth: the cape is a grid that bends more towards the bottom, ripples in waves
 * across and down, lifts when you run and sways sideways when you turn (instead of Minecraft's flat board).
 */
public final class ClothCape {
	private ClothCape() {}

	/** Render state id -> cape texture, filled while the player state is built (see the player renderer mixin). */
	public static final Map<Integer, Identifier> CAPES = new ConcurrentHashMap<>();

	private static final int COLS = 6, ROWS = 10;
	private static final float W = 10, H = 16, T = 0.9f;

	public static void render(MatrixStack matrices, OrderedRenderCommandQueue queue, int light, PlayerEntityRenderState s, PlayerEntityModel body) {
		Identifier tex = CAPES.get(s.id);
		if (tex == null || s.invisible) return;
		if (!s.equippedChestStack.isEmpty() && s.equippedChestStack.contains(DataComponentTypes.GLIDER)) return;
		boolean armor = !s.equippedChestStack.isEmpty();
		float flap = s.field_53536, lean = s.field_53537, side = s.field_53538;
		float speed = Math.min(1f, lean / 60f);
		float age = s.age;
		// angle (degrees back from hanging straight down) and the sideways lean
		float base = 6 + lean / 2 + flap;
		if (s.isInSneakingPose) base += 25;
		// the cloth grid: front surface positions (pixels, body space) and normals
		float[][][] P = new float[ROWS + 1][COLS + 1][3];
		float[][][] N = new float[ROWS + 1][COLS + 1][3];
		float seg = H / ROWS;
		float y = 0, z = 0;
		for (int r = 0; r <= ROWS; r++) {
			float k = r / (float) ROWS;
			if (r > 0) {
				float th = base * (0.55f + 0.9f * k) + (float) Math.sin(age * 0.22f - r * 0.75f) * (1.2f + speed * 7f) * k;
				th = Math.max(0, Math.min(100, th));
				double a = Math.toRadians(th);
				y += (float) Math.cos(a) * seg;
				z += (float) Math.sin(a) * seg;
			}
			for (int c = 0; c <= COLS; c++) {
				float u = c / (float) COLS;
				float x = -W / 2 + W * u;
				// a travelling wave across the cape, stronger lower down and when moving
				float wave = (float) Math.sin(age * (0.18f + speed * 0.25f) + u * 3.6f - r * 0.55f) * k * (0.25f + speed * 0.9f);
				// it curls in a little at the sides
				float curl = (float) Math.pow(Math.abs(u - 0.5f) * 2, 2) * -0.35f * (0.4f + k);
				P[r][c][0] = x + side * 0.08f * k * k * 6;
				P[r][c][1] = y;
				P[r][c][2] = z + wave + curl;
			}
		}
		for (int r = 0; r <= ROWS; r++) {
			for (int c = 0; c <= COLS; c++) {
				float[] a = P[Math.max(0, r - 1)][c], b = P[Math.min(ROWS, r + 1)][c];
				float[] l = P[r][Math.max(0, c - 1)], rr = P[r][Math.min(COLS, c + 1)];
				float dx1 = b[0] - a[0], dy1 = b[1] - a[1], dz1 = b[2] - a[2];
				float dx2 = rr[0] - l[0], dy2 = rr[1] - l[1], dz2 = rr[2] - l[2];
				// outward = away from the player's back
				float nx = dy1 * dz2 - dz1 * dy2, ny = dz1 * dx2 - dx1 * dz2, nz = dx1 * dy2 - dy1 * dx2;
				if (nz < 0) { nx = -nx; ny = -ny; nz = -nz; }
				float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
				if (len < 1e-5f) len = 1;
				N[r][c][0] = nx / len; N[r][c][1] = ny / len; N[r][c][2] = nz / len;
			}
		}
		matrices.push();
		body.body.applyTransform(matrices);
		matrices.translate(0, 0, (armor ? 3.1f : 2.05f) / 16f);
		queue.submitCustom(matrices, RenderLayers.entityCutoutNoCull(tex), (e, vc) -> emit(e, vc, P, N, light));
		matrices.pop();
	}

	private static void v(VertexConsumer vc, MatrixStack.Entry e, float[] p, float dz, float u, float vv, int light, float[] n, float sign) {
		vc.vertex(e, p[0] / 16f, p[1] / 16f, (p[2] + dz) / 16f).color(0xFFFFFFFF).texture(u, vv).overlay(OverlayTexture.DEFAULT_UV).light(light)
				.normal(e, n[0] * sign, n[1] * sign, n[2] * sign);
	}

	private static void emit(MatrixStack.Entry e, VertexConsumer vc, float[][][] P, float[][][] N, int light) {
		// texture layout (as built by CapeTextures): outside 1..11 x 1..17, inside 12..22 x 1..17 (of 64 x 32)
		final float o0 = 1 / 64f, o1 = 11 / 64f, i0 = 12 / 64f, i1 = 22 / 64f, v0 = 1 / 32f, v1 = 17 / 32f;
		for (int r = 0; r < ROWS; r++) {
			float va = v0 + (v1 - v0) * r / ROWS, vb = v0 + (v1 - v0) * (r + 1) / ROWS;
			for (int c = 0; c < COLS; c++) {
				// outside (seen from behind): the picture the right way round
				float ua = o0 + (o1 - o0) * c / COLS, ub = o0 + (o1 - o0) * (c + 1) / COLS;
				v(vc, e, P[r][c], T, ua, va, light, N[r][c], 1);
				v(vc, e, P[r + 1][c], T, ua, vb, light, N[r + 1][c], 1);
				v(vc, e, P[r + 1][c + 1], T, ub, vb, light, N[r + 1][c + 1], 1);
				v(vc, e, P[r][c + 1], T, ub, va, light, N[r][c + 1], 1);
				// inside (towards the player)
				float ia = i1 - (i1 - i0) * c / COLS, ib = i1 - (i1 - i0) * (c + 1) / COLS;
				v(vc, e, P[r][c + 1], 0, ib, va, light, N[r][c + 1], -1);
				v(vc, e, P[r + 1][c + 1], 0, ib, vb, light, N[r + 1][c + 1], -1);
				v(vc, e, P[r + 1][c], 0, ia, vb, light, N[r + 1][c], -1);
				v(vc, e, P[r][c], 0, ia, va, light, N[r][c], -1);
			}
			// the two side edges
			for (int c : new int[]{0, COLS}) {
				float sx = c == 0 ? -1 : 1;
				float[] n = {sx, 0, 0};
				float ea = 0.2f / 64f, eb = 0.8f / 64f;
				v(vc, e, P[r][c], 0, ea, va, light, n, 1);
				v(vc, e, P[r + 1][c], 0, ea, vb, light, n, 1);
				v(vc, e, P[r + 1][c], T, eb, vb, light, n, 1);
				v(vc, e, P[r][c], T, eb, va, light, n, 1);
			}
		}
		// bottom hem
		for (int c = 0; c < COLS; c++) {
			float[] n = {0, 1, 0};
			float ua = 12 / 64f + 9f / 64f * c / COLS, ub = 12 / 64f + 9f / 64f * (c + 1) / COLS;
			v(vc, e, P[ROWS][c], 0, ua, 0.2f / 32f, light, n, 1);
			v(vc, e, P[ROWS][c + 1], 0, ub, 0.2f / 32f, light, n, 1);
			v(vc, e, P[ROWS][c + 1], T, ub, 0.8f / 32f, light, n, 1);
			v(vc, e, P[ROWS][c], T, ua, 0.8f / 32f, light, n, 1);
		}
	}
}
