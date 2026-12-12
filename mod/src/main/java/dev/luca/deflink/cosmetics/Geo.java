package dev.luca.deflink.cosmetics;

import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;

/** Drawing helpers for cosmetics, in model pixels (16 = one block; y goes down like player models). */
final class Geo {
	private Geo() {}

	private static void v(VertexConsumer vc, MatrixStack.Entry e, float x, float y, float z, int argb, float u, float vv, int light, float nx, float ny, float nz) {
		vc.vertex(e, x / 16f, y / 16f, z / 16f).color(argb).texture(u, vv).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e, nx, ny, nz);
	}

	/**
	 * A box with a pixel-grain texture repeated once per 16 pixels, tinted argb.
	 * Faces are slightly darker underneath and on the sides, like Minecraft blocks.
	 */
	static void box(MatrixStack.Entry e, VertexConsumer vc, float x1, float y1, float z1, float x2, float y2, float z2, int argb, int light) {
		float w = (x2 - x1) / 16f, h = (y2 - y1) / 16f, d = (z2 - z1) / 16f;
		// top (y1, facing up = -y)
		v(vc, e, x1, y1, z1, argb, 0, 0, light, 0, -1, 0);
		v(vc, e, x1, y1, z2, argb, 0, d, light, 0, -1, 0);
		v(vc, e, x2, y1, z2, argb, w, d, light, 0, -1, 0);
		v(vc, e, x2, y1, z1, argb, w, 0, light, 0, -1, 0);
		// bottom
		v(vc, e, x1, y2, z1, argb, 0, 0, light, 0, 1, 0);
		v(vc, e, x2, y2, z1, argb, w, 0, light, 0, 1, 0);
		v(vc, e, x2, y2, z2, argb, w, d, light, 0, 1, 0);
		v(vc, e, x1, y2, z2, argb, 0, d, light, 0, 1, 0);
		// north (z1)
		v(vc, e, x1, y1, z1, argb, 0, 0, light, 0, 0, -1);
		v(vc, e, x2, y1, z1, argb, w, 0, light, 0, 0, -1);
		v(vc, e, x2, y2, z1, argb, w, h, light, 0, 0, -1);
		v(vc, e, x1, y2, z1, argb, 0, h, light, 0, 0, -1);
		// south (z2)
		v(vc, e, x1, y1, z2, argb, 0, 0, light, 0, 0, 1);
		v(vc, e, x1, y2, z2, argb, 0, h, light, 0, 0, 1);
		v(vc, e, x2, y2, z2, argb, w, h, light, 0, 0, 1);
		v(vc, e, x2, y1, z2, argb, w, 0, light, 0, 0, 1);
		// west (x1)
		v(vc, e, x1, y1, z1, argb, 0, 0, light, -1, 0, 0);
		v(vc, e, x1, y2, z1, argb, 0, h, light, -1, 0, 0);
		v(vc, e, x1, y2, z2, argb, d, h, light, -1, 0, 0);
		v(vc, e, x1, y1, z2, argb, d, 0, light, -1, 0, 0);
		// east (x2)
		v(vc, e, x2, y1, z1, argb, 0, 0, light, 1, 0, 0);
		v(vc, e, x2, y1, z2, argb, d, 0, light, 1, 0, 0);
		v(vc, e, x2, y2, z2, argb, d, h, light, 1, 0, 0);
		v(vc, e, x2, y2, z1, argb, 0, h, light, 1, 0, 0);
	}

	/** A flat picture in the X/Y plane at depth z, seen from both sides. uMirror flips it. */
	static void planeXY(MatrixStack.Entry e, VertexConsumer vc, float x1, float y1, float x2, float y2, float z, int argb, int light, boolean uMirror) {
		float u1 = uMirror ? 1 : 0, u2 = uMirror ? 0 : 1;
		v(vc, e, x1, y1, z, argb, u1, 0, light, 0, 0, -1);
		v(vc, e, x2, y1, z, argb, u2, 0, light, 0, 0, -1);
		v(vc, e, x2, y2, z, argb, u2, 1, light, 0, 0, -1);
		v(vc, e, x1, y2, z, argb, u1, 1, light, 0, 0, -1);
		v(vc, e, x1, y1, z, argb, u1, 0, light, 0, 0, 1);
		v(vc, e, x1, y2, z, argb, u1, 1, light, 0, 0, 1);
		v(vc, e, x2, y2, z, argb, u2, 1, light, 0, 0, 1);
		v(vc, e, x2, y1, z, argb, u2, 0, light, 0, 0, 1);
	}

	/** A flat picture lying in the X/Z plane (like a halo), both sides. */
	static void planeXZ(MatrixStack.Entry e, VertexConsumer vc, float x1, float z1, float x2, float z2, float y, int argb, int light) {
		v(vc, e, x1, y, z1, argb, 0, 0, light, 0, -1, 0);
		v(vc, e, x1, y, z2, argb, 0, 1, light, 0, -1, 0);
		v(vc, e, x2, y, z2, argb, 1, 1, light, 0, -1, 0);
		v(vc, e, x2, y, z1, argb, 1, 0, light, 0, -1, 0);
		v(vc, e, x1, y, z1, argb, 0, 0, light, 0, 1, 0);
		v(vc, e, x2, y, z1, argb, 1, 0, light, 0, 1, 0);
		v(vc, e, x2, y, z2, argb, 1, 1, light, 0, 1, 0);
		v(vc, e, x1, y, z2, argb, 0, 1, light, 0, 1, 0);
	}
}
