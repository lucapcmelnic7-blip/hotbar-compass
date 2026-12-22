package dev.luca.deflink.cosmetics;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.luca.deflink.DeflinkClient;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A detailed cosmetic model (made by Deflink's model builder): parts with pivots and rotations, boxes with
 * their own painted faces, and flat pieces (feathers, wing skin). Parts can move (wings flap, tips sway).
 */
public final class CosmeticModel {
	/** Extra rotation (degrees: pitch, yaw, roll) for an animated part, or null. */
	public interface Animator {
		float[] rot(String part, String anim);
	}

	private static final class Box { float[] f, t; float[][] uv = new float[6][]; boolean glow; int tint; }
	private static final class Quad { float[][] p = new float[4][]; float[][] n; float[] uv; boolean glow; int tint; }
	private static final class Part {
		String name, anim;
		float[] pivot, rot;
		List<Box> boxes = new ArrayList<>();
		List<Quad> quads = new ArrayList<>();
		List<Part> children = new ArrayList<>();
	}

	private static final Map<String, CosmeticModel> CACHE = new HashMap<>();
	private static final String[] FACES = {"u", "d", "n", "s", "w", "e"};

	final Identifier texture;
	final float tw, th;
	final boolean translucentGlow, hasGlow;
	final String attach;
	/** Default main / accent colours (RGB) for the tinted parts; null when nothing can be recoloured. */
	public final int[] tints;
	private final List<Part> parts = new ArrayList<>();

	public static CosmeticModel get(String name) {
		if (CACHE.containsKey(name)) return CACHE.get(name);
		CosmeticModel m = null;
		try (InputStream in = CosmeticModel.class.getResourceAsStream("/assets/deflink/models/cosmetics/" + name + ".json")) {
			if (in != null) m = new CosmeticModel(JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject());
		} catch (Exception e) {
			DeflinkClient.LOGGER.warn("Cosmetic model " + name + " failed", e);
		}
		CACHE.put(name, m);
		return m;
	}

	private CosmeticModel(JsonObject j) {
		texture = Identifier.of(j.get("texture").getAsString());
		tw = j.get("tw").getAsFloat();
		th = j.get("th").getAsFloat();
		translucentGlow = j.has("translucentGlow") && j.get("translucentGlow").getAsBoolean();
		attach = j.has("attach") ? j.get("attach").getAsString() : "head";
		if (j.has("tints")) {
			JsonArray t = j.getAsJsonArray("tints");
			tints = new int[]{t.get(0).getAsInt(), t.size() > 1 ? t.get(1).getAsInt() : t.get(0).getAsInt()};
		} else tints = null;
		boolean[] glow = {false};
		for (JsonElement e : j.getAsJsonArray("parts")) parts.add(part(e.getAsJsonObject(), glow));
		hasGlow = glow[0];
	}

	private static float[] f3(JsonArray a) { return new float[]{a.get(0).getAsFloat(), a.get(1).getAsFloat(), a.get(2).getAsFloat()}; }

	private Part part(JsonObject o, boolean[] glow) {
		Part p = new Part();
		p.name = o.has("name") ? o.get("name").getAsString() : "";
		p.anim = o.has("anim") ? o.get("anim").getAsString() : null;
		p.pivot = f3(o.getAsJsonArray("pivot"));
		p.rot = f3(o.getAsJsonArray("rot"));
		for (JsonElement be : o.getAsJsonArray("boxes")) {
			JsonObject b = be.getAsJsonObject();
			Box box = new Box();
			box.f = f3(b.getAsJsonArray("f"));
			box.t = f3(b.getAsJsonArray("t"));
			box.glow = b.has("glow");
			box.tint = b.has("tint") ? b.get("tint").getAsInt() : 0;
			JsonObject uv = b.getAsJsonObject("uv");
			for (int i = 0; i < 6; i++) {
				JsonArray a = uv.getAsJsonArray(FACES[i]);
				box.uv[i] = new float[]{a.get(0).getAsFloat() / tw, a.get(1).getAsFloat() / th, a.get(2).getAsFloat() / tw, a.get(3).getAsFloat() / th};
			}
			if (box.glow) glow[0] = true;
			p.boxes.add(box);
		}
		for (JsonElement qe : o.getAsJsonArray("quads")) {
			JsonObject q = qe.getAsJsonObject();
			Quad quad = new Quad();
			JsonArray pts = q.getAsJsonArray("p");
			for (int i = 0; i < 4; i++) quad.p[i] = f3(pts.get(i).getAsJsonArray());
			JsonArray a = q.getAsJsonArray("uv");
			quad.uv = new float[]{a.get(0).getAsFloat() / tw, a.get(1).getAsFloat() / th, a.get(2).getAsFloat() / tw, a.get(3).getAsFloat() / th};
			quad.glow = q.has("glow");
			quad.tint = q.has("tint") ? q.get("tint").getAsInt() : 0;
			if (q.has("n")) {
				JsonArray ns = q.getAsJsonArray("n");
				quad.n = new float[4][];
				for (int i = 0; i < 4; i++) quad.n[i] = f3(ns.get(i).getAsJsonArray());
			}
			if (quad.glow) glow[0] = true;
			p.quads.add(quad);
		}
		for (JsonElement ce : o.getAsJsonArray("children")) p.children.add(part(ce.getAsJsonObject(), glow));
		return p;
	}

	/** Draws the model at the current matrix (head or body space). */
	public void render(MatrixStack matrices, OrderedRenderCommandQueue queue, int light, Animator anim) { render(matrices, queue, light, anim, null); }

	/** colors: the wearer's main and accent colour (RGB), or null for the defaults. */
	public void render(MatrixStack matrices, OrderedRenderCommandQueue queue, int light, Animator anim, int[] colors) {
		int[] c = colorsFor(colors);
		// every piece has all its sides, each with its own light: only the ones you look at are drawn
		queue.submitCustom(matrices, RenderLayers.entityCutout(texture), (e, vc) -> emit(e, vc, light, false, anim, c));
		if (hasGlow) {
			int full = LightmapTextureManager.MAX_LIGHT_COORDINATE;
			// after the solid pieces, which it lies right on top of
			queue.getBatchingQueue(1).submitCustom(matrices, RenderLayers.entityTranslucentEmissive(texture), (e, vc) -> emit(e, vc, full, true, anim, c));
		}
	}

	/** ARGB per tint index: 0 = untinted, 1 = main, 2 = accent. */
	private int[] colorsFor(int[] colors) {
		int[] d = tints == null ? new int[]{0xFFFFFF, 0xFFFFFF} : tints;
		int main = colors != null && colors.length > 0 && colors[0] >= 0 ? colors[0] : d[0];
		int acc = colors != null && colors.length > 1 && colors[1] >= 0 ? colors[1] : d[1];
		return new int[]{0xFFFFFFFF, 0xFF000000 | main, 0xFF000000 | acc};
	}

	/** Draws straight into a vertex consumer provider (world effects drawn outside entity rendering). */
	public void renderDirect(MatrixStack matrices, net.minecraft.client.render.VertexConsumerProvider vcp, int light) {
		MatrixStack.Entry e = matrices.peek();
		int[] c = colorsFor(null);
		emit(e, vcp.getBuffer(RenderLayers.entityCutout(texture)), light, false, null, c);
		if (hasGlow) emit(e, vcp.getBuffer(RenderLayers.entityTranslucentEmissive(texture)), LightmapTextureManager.MAX_LIGHT_COORDINATE, true, null, c);
	}

	private void emit(MatrixStack.Entry e, VertexConsumer vc, int light, boolean glowPass, Animator anim, int[] cols) {
		Matrix4f m = new Matrix4f();
		for (Part p : parts) emitPart(p, m, e, vc, light, glowPass, anim, cols);
	}

	private void emitPart(Part p, Matrix4f parent, MatrixStack.Entry e, VertexConsumer vc, int light, boolean glowPass, Animator anim, int[] cols) {
		float rx = p.rot[0], ry = p.rot[1], rz = p.rot[2];
		if (p.anim != null && anim != null) {
			float[] d = anim.rot(p.name, p.anim);
			if (d != null) { rx += d[0]; ry += d[1]; rz += d[2]; }
		}
		Matrix4f m = new Matrix4f(parent).translate(p.pivot[0] / 16f, p.pivot[1] / 16f, p.pivot[2] / 16f)
				.rotateZYX((float) Math.toRadians(rz), (float) Math.toRadians(ry), (float) Math.toRadians(rx));
		for (Box b : p.boxes) if (b.glow == glowPass) { COLOR = cols[Math.min(2, Math.max(0, b.tint))]; box(b, m, e, vc, light); }
		for (Quad q : p.quads) if (q.glow == glowPass) { COLOR = cols[Math.min(2, Math.max(0, q.tint))]; quad(q, m, e, vc, light); }
		for (Part c : p.children) emitPart(c, m, e, vc, light, glowPass, anim, cols);
	}

	private static final Vector3f TMP = new Vector3f(), NRM = new Vector3f();
	/** Colour of the piece being drawn (render thread only). */
	private static int COLOR = 0xFFFFFFFF;

	private static void vert(VertexConsumer vc, MatrixStack.Entry e, Matrix4f m, float x, float y, float z, float u, float v, int light, Vector3f n) {
		m.transformPosition(x / 16f, y / 16f, z / 16f, TMP);
		vc.vertex(e, TMP.x, TMP.y, TMP.z).color(COLOR).texture(u, v).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e, n.x, n.y, n.z);
	}

	private static void face(VertexConsumer vc, MatrixStack.Entry e, Matrix4f m, float[][] c, float[] uv, int light, float nx, float ny, float nz) {
		m.transformDirection(nx, ny, nz, NRM).normalize();
		Vector3f n = thin ? lit(NRM.x, NRM.y, NRM.z) : new Vector3f(NRM);
		vert(vc, e, m, c[0][0], c[0][1], c[0][2], uv[0], uv[1], light, n);
		vert(vc, e, m, c[1][0], c[1][1], c[1][2], uv[2], uv[1], light, n);
		vert(vc, e, m, c[2][0], c[2][1], c[2][2], uv[2], uv[3], light, n);
		vert(vc, e, m, c[3][0], c[3][1], c[3][2], uv[0], uv[3], light, n);
	}

	/** True while drawing a thin piece (a feather, a board): its light comes from above on both sides. */
	private static boolean thin;

	private static Vector3f lit(float x, float y, float z) { return new Vector3f(x, -Math.max(0.8f, Math.abs(y)), z).normalize(); }

	private static void box(Box b, Matrix4f m, MatrixStack.Entry e, VertexConsumer vc, int light) {
		thin = !b.glow && Math.min(b.t[0] - b.f[0], Math.min(b.t[1] - b.f[1], b.t[2] - b.f[2])) <= 0.6f;
		float x1 = b.f[0], y1 = b.f[1], z1 = b.f[2], x2 = b.t[0], y2 = b.t[1], z2 = b.t[2];
		face(vc, e, m, new float[][]{{x1, y1, z1}, {x2, y1, z1}, {x2, y1, z2}, {x1, y1, z2}}, b.uv[0], light, 0, -1, 0);
		face(vc, e, m, new float[][]{{x1, y2, z2}, {x2, y2, z2}, {x2, y2, z1}, {x1, y2, z1}}, b.uv[1], light, 0, 1, 0);
		face(vc, e, m, new float[][]{{x2, y1, z1}, {x1, y1, z1}, {x1, y2, z1}, {x2, y2, z1}}, b.uv[2], light, 0, 0, -1);
		face(vc, e, m, new float[][]{{x1, y1, z2}, {x2, y1, z2}, {x2, y2, z2}, {x1, y2, z2}}, b.uv[3], light, 0, 0, 1);
		face(vc, e, m, new float[][]{{x1, y1, z1}, {x1, y1, z2}, {x1, y2, z2}, {x1, y2, z1}}, b.uv[4], light, -1, 0, 0);
		face(vc, e, m, new float[][]{{x2, y1, z2}, {x2, y1, z1}, {x2, y2, z1}, {x2, y2, z2}}, b.uv[5], light, 1, 0, 0);
		thin = false;
	}

	private static void quad(Quad q, Matrix4f m, MatrixStack.Entry e, VertexConsumer vc, int light) {
		float[][] p = q.p;
		if (q.n != null) {
			// smooth shading: a normal for every corner (front side), flipped for the back side
			Vector3f[] n = new Vector3f[4], b = new Vector3f[4];
			for (int i = 0; i < 4; i++) {
				m.transformDirection(q.n[i][0], q.n[i][1], q.n[i][2], NRM).normalize();
				// thin things like wings get light from above on both sides (y points down here), so neither side looks dirty
				n[i] = q.glow ? new Vector3f(NRM) : lit(NRM.x, NRM.y, NRM.z);
				b[i] = q.glow ? new Vector3f(NRM).negate() : lit(-NRM.x, -NRM.y, -NRM.z);
			}
			float[] uv = q.uv;
			vert(vc, e, m, p[0][0], p[0][1], p[0][2], uv[0], uv[1], light, n[0]);
			vert(vc, e, m, p[1][0], p[1][1], p[1][2], uv[2], uv[1], light, n[1]);
			vert(vc, e, m, p[2][0], p[2][1], p[2][2], uv[2], uv[3], light, n[2]);
			vert(vc, e, m, p[3][0], p[3][1], p[3][2], uv[0], uv[3], light, n[3]);
			vert(vc, e, m, p[1][0], p[1][1], p[1][2], uv[2], uv[1], light, b[1]);
			vert(vc, e, m, p[0][0], p[0][1], p[0][2], uv[0], uv[1], light, b[0]);
			vert(vc, e, m, p[3][0], p[3][1], p[3][2], uv[0], uv[3], light, b[3]);
			vert(vc, e, m, p[2][0], p[2][1], p[2][2], uv[2], uv[3], light, b[2]);
			return;
		}
		// facing direction from the corners; drawn from both sides
		float ax = p[1][0] - p[0][0], ay = p[1][1] - p[0][1], az = p[1][2] - p[0][2];
		float bx = p[3][0] - p[0][0], by = p[3][1] - p[0][1], bz = p[3][2] - p[0][2];
		float nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx;
		face(vc, e, m, p, q.uv, light, nx, ny, nz);
		face(vc, e, m, new float[][]{p[1], p[0], p[3], p[2]}, new float[]{q.uv[2], q.uv[1], q.uv[0], q.uv[3]}, light, -nx, -ny, -nz);
	}
}
