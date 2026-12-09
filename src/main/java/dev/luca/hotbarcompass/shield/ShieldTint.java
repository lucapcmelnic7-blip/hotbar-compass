package dev.luca.hotbarcompass.shield;

import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.command.RenderCommandQueue;
import net.minecraft.client.render.model.BakedQuad;
import net.minecraft.client.texture.Sprite;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemDisplayContext;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Wraps the render queue used for your own first-person shield so every shield part
 * is drawn with a colour tint and (optionally) see-through.
 * Methods are matched by parameter types, never by name, so this works with any mappings.
 */
public final class ShieldTint {
	private ShieldTint() {}

	private static Method fullSubmitModelPart;

	public static OrderedRenderCommandQueue wrap(OrderedRenderCommandQueue queue, int argb) {
		return (OrderedRenderCommandQueue) proxy(queue, OrderedRenderCommandQueue.class, argb);
	}

	private static Object proxy(Object delegate, Class<?> iface, int argb) {
		return Proxy.newProxyInstance(iface.getClassLoader(), new Class<?>[]{iface}, (p, method, args) -> {
			Class<?>[] t = method.getParameterTypes();
			if (t.length >= 6 && t[0] == ModelPart.class && t[2] == RenderLayer.class && t[5] == Sprite.class) {
				return submitPart(delegate, t, args, argb);
			}
			// shields drawn as a normal item model (e.g. by a resource pack)
			if (t.length == 9 && t[0] == MatrixStack.class && t[1] == ItemDisplayContext.class
					&& t[5] == int[].class && t[6] == List.class && t[7] == RenderLayer.class) {
				Object[] a = args.clone();
				tintItem(a, argb);
				return call(method, delegate, a);
			}
			Object result = call(method, delegate, args);
			// keep tinting things submitted through a batching sub-queue
			if (result instanceof RenderCommandQueue rq && method.getReturnType() == RenderCommandQueue.class) {
				return proxy(rq, RenderCommandQueue.class, argb);
			}
			return result;
		});
	}

	private static Object submitPart(Object delegate, Class<?>[] t, Object[] args, int argb) throws Throwable {
		Method full = full();
		Sprite sprite = (Sprite) args[5];
		RenderLayer layer = (RenderLayer) args[2];
		if (sprite != null) layer = RenderLayers.entityTranslucent(sprite.getAtlasId());

		Object[] a = new Object[11];
		a[0] = args[0];
		a[1] = args[1];
		a[2] = layer;
		a[3] = args[3];
		a[4] = args[4];
		a[5] = sprite;
		if (t.length == 11) {
			a[6] = args[6];
			a[7] = args[7];
			a[8] = multiply((Integer) args[8], argb);
			a[9] = args[9];
			a[10] = args[10];
		} else if (t.length == 8 && t[6] == int.class) {       // (…, sprite, tint, crumbling)
			a[6] = false;
			a[7] = false;
			a[8] = multiply((Integer) args[6], argb);
			a[9] = args[7];
			a[10] = 0;
		} else if (t.length == 8) {                             // (…, sprite, sheeted, glint)
			a[6] = args[6];
			a[7] = args[7];
			a[8] = argb;
			a[9] = null;
			a[10] = 0;
		} else {                                                // (…, sprite)
			a[6] = false;
			a[7] = false;
			a[8] = argb;
			a[9] = null;
			a[10] = 0;
		}
		return call(full, delegate, a);
	}

	private static List<?> lastQuadsIn;
	private static int lastArgb;
	private static int lastTintCount;
	private static List<BakedQuad> lastQuadsOut;

	/** args: matrices, context, light, overlay, outline, int[] tints, List<BakedQuad> quads, RenderLayer, glint */
	@SuppressWarnings("unchecked")
	private static void tintItem(Object[] a, int argb) {
		int[] tints = a[5] != null ? (int[]) a[5] : new int[0];
		List<BakedQuad> quads = (List<BakedQuad>) a[6];
		if (quads == null || quads.isEmpty()) return;

		int ours = tints.length;
		int[] newTints = Arrays.copyOf(tints, ours + 1);
		for (int i = 0; i < ours; i++) newTints[i] = multiply(tints[i], argb);
		newTints[ours] = argb;

		List<BakedQuad> out;
		if (quads == lastQuadsIn && argb == lastArgb && ours == lastTintCount) {
			out = lastQuadsOut;
		} else {
			out = new ArrayList<>(quads.size());
			for (BakedQuad q : quads) {
				int tint = q.tintIndex() >= 0 ? q.tintIndex() : ours;
				out.add(new BakedQuad(q.position0(), q.position1(), q.position2(), q.position3(),
						q.packedUV0(), q.packedUV1(), q.packedUV2(), q.packedUV3(),
						tint, q.face(), q.sprite(), q.shade(), q.lightEmission()));
			}
			lastQuadsIn = quads;
			lastArgb = argb;
			lastTintCount = ours;
			lastQuadsOut = out;
		}
		a[5] = newTints;
		a[6] = out;
		Sprite sprite = quads.get(0).sprite();
		if (sprite != null) a[7] = RenderLayers.itemEntityTranslucentCull(sprite.getAtlasId());
	}

	private static Method full() {
		if (fullSubmitModelPart == null) {
			for (Method m : RenderCommandQueue.class.getMethods()) {
				Class<?>[] t = m.getParameterTypes();
				if (t.length == 11 && t[0] == ModelPart.class && t[2] == RenderLayer.class && t[6] == boolean.class && t[8] == int.class) {
					fullSubmitModelPart = m;
					break;
				}
			}
			if (fullSubmitModelPart == null) throw new IllegalStateException("submitModelPart not found");
		}
		return fullSubmitModelPart;
	}

	private static Object call(Method m, Object target, Object[] args) throws Throwable {
		try {
			return m.invoke(target, args);
		} catch (InvocationTargetException e) {
			throw e.getCause();
		}
	}

	/** Multiplies two ARGB colours channel by channel. */
	static int multiply(int c1, int c2) {
		int a = ((c1 >>> 24) * (c2 >>> 24)) / 255;
		int r = (((c1 >> 16) & 255) * ((c2 >> 16) & 255)) / 255;
		int g = (((c1 >> 8) & 255) * ((c2 >> 8) & 255)) / 255;
		int b = ((c1 & 255) * (c2 & 255)) / 255;
		return a << 24 | r << 16 | g << 8 | b;
	}
}
