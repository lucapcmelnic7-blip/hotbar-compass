package dev.luca.deflink.hud;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** Turns a point in the world into a point on the HUD (scaled GUI pixels). */
public final class Project {
	private Project() {}

	/** Returns {x, y, distance} or null when the point is behind us. */
	public static double[] toScreen(Vec3d world, int guiW, int guiH) {
		MinecraftClient mc = MinecraftClient.getInstance();
		Camera cam = mc.gameRenderer.getCamera();
		Vec3d rel = world.subtract(cam.getCameraPos());
		Quaternionf inv = new Quaternionf(cam.getRotation()).conjugate();
		Vector3f v = new Vector3f((float) rel.x, (float) rel.y, (float) rel.z).rotate(inv);
		if (v.z >= -0.05f) return null;
		float fov = mc.options.getFov().getValue().floatValue();
		Matrix4f proj = mc.gameRenderer.getBasicProjectionMatrix(fov);
		Vector4f clip = new Vector4f(v.x, v.y, v.z, 1f).mul(proj);
		if (clip.w <= 0) return null;
		double nx = clip.x / clip.w, ny = clip.y / clip.w;
		return new double[]{(nx + 1) / 2 * guiW, (1 - ny) / 2 * guiH, rel.length()};
	}

	/**
	 * Like {@link #toScreen}, but never null: points off screen (or behind us) are pinned to the
	 * screen edge in their direction, like CS2's off-screen ping arrows.
	 * Returns {x, y, distance, onScreen (1/0), arrow angle in radians}.
	 */
	public static double[] toScreenOrEdge(Vec3d world, int guiW, int guiH, int margin) {
		MinecraftClient mc = MinecraftClient.getInstance();
		Camera cam = mc.gameRenderer.getCamera();
		Vec3d rel = world.subtract(cam.getCameraPos());
		double dist = rel.length();
		double[] s = toScreen(world, guiW, guiH);
		if (s != null && s[0] >= margin && s[0] <= guiW - margin && s[1] >= margin && s[1] <= guiH - margin) {
			return new double[]{s[0], s[1], dist, 1, 0};
		}
		Quaternionf inv = new Quaternionf(cam.getRotation()).conjugate();
		Vector3f v = new Vector3f((float) rel.x, (float) rel.y, (float) rel.z).rotate(inv);
		// direction on the screen plane (x right, y down); behind us flips the sign
		double dx = v.x, dy = -v.y;
		if (v.z > 0) { dx = -dx; dy = -dy; }
		if (s != null) { dx = s[0] - guiW / 2.0; dy = s[1] - guiH / 2.0; }
		if (Math.abs(dx) < 1e-6 && Math.abs(dy) < 1e-6) dy = 1;
		double cx = guiW / 2.0, cy = guiH / 2.0;
		double hw = cx - margin, hh = cy - margin;
		double k = Math.min(hw / Math.max(1e-6, Math.abs(dx)), hh / Math.max(1e-6, Math.abs(dy)));
		return new double[]{cx + dx * k, cy + dy * k, dist, 0, Math.atan2(dy, dx)};
	}

	/** Bearing (0 = north, 90 = east) from us to a point. */
	public static float bearing(Vec3d from, Vec3d to) {
		double dx = to.x - from.x, dz = to.z - from.z;
		double deg = Math.toDegrees(Math.atan2(dx, -dz));
		return (float) ((deg + 360) % 360);
	}

	public static String dir8(float bearing) {
		String[] d = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
		return d[Math.round(bearing / 45f) & 7];
	}
}
