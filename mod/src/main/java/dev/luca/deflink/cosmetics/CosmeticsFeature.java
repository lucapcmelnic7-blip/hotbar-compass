package dev.luca.deflink.cosmetics;

import dev.luca.deflink.DeflinkClient;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import net.minecraft.client.render.entity.feature.FeatureRendererContext;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Identifier;
import org.joml.Quaternionf;

/** Draws wings, back items, hats, halo and face items on players. */
public class CosmeticsFeature extends FeatureRenderer<PlayerEntityRenderState, PlayerEntityModel> {
	private static Identifier tex(String n) { return Identifier.of(DeflinkClient.MOD_ID, "textures/cosmetics/" + n + ".png"); }

	private static final Identifier GRAIN = tex("grain"), HALO = tex("halo"), GLASSES = tex("glasses"), MASK = tex("mask");
	private static final int FULL = LightmapTextureManager.MAX_LIGHT_COORDINATE;

	public CosmeticsFeature(FeatureRendererContext<PlayerEntityRenderState, PlayerEntityModel> ctx) {
		super(ctx);
	}

	@Override
	public void render(MatrixStack matrices, OrderedRenderCommandQueue queue, int light, PlayerEntityRenderState state, float limbAngle, float limbDistance) {
		if (state.invisible) return;
		Profile p = Cosmetics.ofEntity(state.id);
		if (p == null || !p.any()) return;
		PlayerEntityModel model = getContextModel();
		float age = state.age;
		RenderLayer grain = RenderLayers.entityCutoutNoCull(GRAIN);

		// ---- on the back (moves with the body)
		String wings = p.get(Catalog.Slot.WINGS), back = p.get(Catalog.Slot.BACK);
		if (!wings.isEmpty() || !back.isEmpty()) {
			matrices.push();
			model.body.applyTransform(matrices);
			if (!back.isEmpty()) back(matrices, queue, grain, back, light);
			if (!wings.isEmpty()) wings(matrices, queue, wings, light, age, flying(state), !back.isEmpty());
			matrices.pop();
		}

		// ---- on the head (moves with the head)
		String head = p.get(Catalog.Slot.HEAD), halo = p.get(Catalog.Slot.HALO), face = p.get(Catalog.Slot.FACE);
		if (!head.isEmpty() || !halo.isEmpty() || !face.isEmpty()) {
			matrices.push();
			model.head.applyTransform(matrices);
			if (!head.isEmpty()) queue.submitCustom(matrices, grain, (e, vc) -> hat(e, vc, head, light));
			if (!face.isEmpty()) face(matrices, queue, face, light);
			if (!halo.isEmpty()) {
				float bob = (float) Math.sin(age * 0.08) * 0.5f;
				float y = (head.isEmpty() ? -11.5f : head.equals("top_hat") ? -17.5f : head.equals("witch_hat") ? -18.5f : -15f) + bob;
				matrices.push();
				matrices.multiply(new Quaternionf().rotationY(age * 0.01f));
				queue.submitCustom(matrices, RenderLayers.entityTranslucentEmissive(HALO), (e, vc) -> Geo.planeXZ(e, vc, -4.5f, -4.5f, 4.5f, 4.5f, y, 0xFFFFFFFF, FULL));
				matrices.pop();
			}
			matrices.pop();
		}
	}

	private static boolean flying(PlayerEntityRenderState s) {
		if (s.isGliding) return true;
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.world == null) return false;
		Entity e = mc.world.getEntityById(s.id);
		if (!(e instanceof PlayerEntity pl)) return false;
		return pl.getAbilities().flying || (!pl.isOnGround() && pl.getVelocity().y < -0.6);
	}

	// ------------------------------------------------------------------ wings

	private static void wings(MatrixStack m, OrderedRenderCommandQueue q, String type, int light, float age, boolean flying, boolean backpack) {
		float w, h, top, speed, fold, amp, tilt;
		switch (type) {
			case "dragon" -> { w = 24; h = 24; top = -9; speed = 0.07f; fold = 40; amp = 10; tilt = 14; }
			case "demon" -> { w = 18; h = 18; top = -6; speed = 0.10f; fold = 38; amp = 9; tilt = 10; }
			case "butterfly" -> { w = 15; h = 15; top = -4; speed = 0.16f; fold = 30; amp = 18; tilt = 4; }
			default -> { w = 20; h = 20; top = -7; speed = 0.08f; fold = 36; amp = 8; tilt = 12; }
		}
		if (flying) { fold = 6; amp *= 2.4f; speed *= 2.2f; }
		float flap = (float) Math.sin(age * speed * 2 * Math.PI / 6.0) * amp;
		float yaw = (float) Math.toRadians(fold + flap);
		float roll = (float) Math.toRadians(tilt + flap * 0.3f);
		RenderLayer layer = type.equals("butterfly") ? RenderLayers.entityTranslucentEmissive(tex("wing_butterfly"))
				: RenderLayers.entityCutoutNoCull(tex("wing_" + type));
		int lt = type.equals("butterfly") ? FULL : light;
		float z = backpack ? 5.4f : 2.3f;
		for (int side = -1; side <= 1; side += 2) {
			m.push();
			m.translate(side * 1.2f / 16f, 2f / 16f, z / 16f);
			// right wing (side -1) spreads toward -x; both fold backward (+z) and lift a little
			m.multiply(new Quaternionf().rotationY(side < 0 ? yaw : -yaw));
			m.multiply(new Quaternionf().rotationZ(side < 0 ? roll : -roll));
			final float fw = w, fh = h, ft = top;
			final boolean right = side < 0;
			q.submitCustom(m, layer, (e, vc) -> {
				if (right) Geo.planeXY(e, vc, -fw, ft, 0, ft + fh, 0, 0xFFFFFFFF, lt, true);
				else Geo.planeXY(e, vc, 0, ft, fw, ft + fh, 0, 0xFFFFFFFF, lt, false);
			});
			m.pop();
		}
	}

	// ------------------------------------------------------------------ back

	private static void back(MatrixStack m, OrderedRenderCommandQueue q, RenderLayer grain, String type, int light) {
		if (type.equals("backpack")) {
			q.submitCustom(m, grain, (e, vc) -> {
				Geo.box(e, vc, -3.5f, 1, 2, 3.5f, 10, 5, 0xFF6B4A2E, light);          // bag
				Geo.box(e, vc, -3.7f, 0.8f, 1.9f, 3.7f, 4, 5.25f, 0xFF573B23, light); // flap
				Geo.box(e, vc, -0.6f, 3.4f, 5.2f, 0.6f, 4.6f, 5.45f, 0xFFD9B44A, light); // buckle
				Geo.box(e, vc, -2.5f, 5.5f, 5, 2.5f, 9, 6.2f, 0xFF7A5636, light);     // pocket
				for (float x : new float[]{-3f, 2f}) {
					Geo.box(e, vc, x, -0.3f, -2.25f, x + 1, 7, -2.0f, 0xFF3D2A1A, light); // straps in front
					Geo.box(e, vc, x, -0.35f, -2.25f, x + 1, 0.1f, 2.1f, 0xFF3D2A1A, light); // over the shoulders
				}
			});
		} else if (type.equals("quiver")) {
			m.push();
			m.translate(0, 5 / 16f, 2 / 16f);
			m.multiply(new Quaternionf().rotationZ((float) Math.toRadians(-28)));
			q.submitCustom(m, grain, (e, vc) -> {
				Geo.box(e, vc, -1.6f, -6, 0, 1.6f, 5.5f, 2.8f, 0xFF7A4E2A, light);
				Geo.box(e, vc, -1.75f, -4.5f, -0.1f, 1.75f, -3.5f, 2.9f, 0xFF4A2E18, light);
				Geo.box(e, vc, -1.75f, 3f, -0.1f, 1.75f, 4f, 2.9f, 0xFF4A2E18, light);
				for (float x : new float[]{-0.9f, 0, 0.9f}) {
					float dz = x * 0.4f;
					Geo.box(e, vc, x - 0.25f, -10, 1.1f + dz, x + 0.25f, -6, 1.6f + dz, 0xFF8B6A3E, light); // shaft
					Geo.box(e, vc, x - 0.55f, -10.8f, 1.0f + dz, x + 0.55f, -9.2f, 1.7f + dz, 0xFFEDEDED, light); // feathers
				}
			});
			m.pop();
		}
	}

	// ------------------------------------------------------------------ head

	private static void hat(net.minecraft.client.util.math.MatrixStack.Entry e, net.minecraft.client.render.VertexConsumer vc, String type, int light) {
		switch (type) {
			case "top_hat" -> {
				Geo.box(e, vc, -5.5f, -8.6f, -5.5f, 5.5f, -8, 5.5f, 0xFF1E1E22, light);
				Geo.box(e, vc, -3.6f, -15.5f, -3.6f, 3.6f, -8.6f, 3.6f, 0xFF27272C, light);
				Geo.box(e, vc, -3.75f, -10.1f, -3.75f, 3.75f, -8.6f, 3.75f, 0xFF8E1B22, light);
			}
			case "witch_hat" -> {
				Geo.box(e, vc, -6.5f, -8.6f, -6.5f, 6.5f, -8, 6.5f, 0xFF2A1640, light);
				Geo.box(e, vc, -4, -11, -4, 4, -8.6f, 4, 0xFF331A4F, light);
				Geo.box(e, vc, -4.15f, -9.8f, -4.15f, 4.15f, -8.6f, 4.15f, 0xFF6A4CA0, light);
				Geo.box(e, vc, -1, -10, -4.35f, 1, -8.4f, -4.15f, 0xFFE8C14A, light);
				Geo.box(e, vc, -3, -13, -2.6f, 3, -11, 3.4f, 0xFF351B52, light);
				Geo.box(e, vc, -2, -15, -1.2f, 2, -13, 2.8f, 0xFF381C56, light);
				Geo.box(e, vc, -1, -16.5f, 0.6f, 1, -15, 2.6f, 0xFF3B1E5A, light);
				Geo.box(e, vc, -0.6f, -17.3f, 2, 0.6f, -16.5f, 3.6f, 0xFF3E205E, light);
			}
			case "cowboy_hat" -> {
				Geo.box(e, vc, -7, -8.6f, -6.5f, 7, -8, 6.5f, 0xFF7A4B26, light);
				Geo.box(e, vc, -7, -9.8f, -6.5f, -6, -8.6f, 6.5f, 0xFF7A4B26, light);
				Geo.box(e, vc, 6, -9.8f, -6.5f, 7, -8.6f, 6.5f, 0xFF7A4B26, light);
				Geo.box(e, vc, -3.8f, -12.6f, -3.8f, 3.8f, -8.6f, 3.8f, 0xFF8A5530, light);
				Geo.box(e, vc, -3.8f, -13.2f, -3.8f, -1, -12.6f, 3.8f, 0xFF8A5530, light);
				Geo.box(e, vc, 1, -13.2f, -3.8f, 3.8f, -12.6f, 3.8f, 0xFF8A5530, light);
				Geo.box(e, vc, -3.95f, -9.9f, -3.95f, 3.95f, -8.6f, 3.95f, 0xFF3A2414, light);
			}
			case "beanie" -> {
				Geo.box(e, vc, -4.5f, -9.2f, -4.5f, 4.5f, -6, 4.5f, 0xFFB3262E, light);
				Geo.box(e, vc, -4.7f, -6.4f, -4.7f, 4.7f, -4.9f, 4.7f, 0xFF8E1D24, light);
				Geo.box(e, vc, -1.4f, -10.8f, -1.4f, 1.4f, -9.2f, 1.4f, 0xFFF2F2F2, light);
			}
			case "santa_hat" -> {
				Geo.box(e, vc, -4.7f, -8.8f, -4.7f, 4.7f, -7.1f, 4.7f, 0xFFF4F4F4, light);
				Geo.box(e, vc, -4.2f, -11, -4.2f, 4.2f, -8.8f, 4.2f, 0xFFC4202A, light);
				Geo.box(e, vc, -3.2f, -13, -2.5f, 3.2f, -11, 3.5f, 0xFFBE1E28, light);
				Geo.box(e, vc, -2, -14.5f, -0.5f, 2, -13, 3.5f, 0xFFB81C26, light);
				Geo.box(e, vc, -1.2f, -15, 2.5f, 1.2f, -13.4f, 5.6f, 0xFFB21A24, light);
				Geo.box(e, vc, -1.5f, -14.8f, 5.2f, 1.5f, -11.8f, 8.2f, 0xFFF4F4F4, light);
			}
			case "crown" -> {
				int gold = 0xFFF2C230, red = 0xFFD8263A, blue = 0xFF2F6FE0;
				Geo.box(e, vc, -4.5f, -9.8f, -4.5f, 4.5f, -8, -3.7f, gold, light);
				Geo.box(e, vc, -4.5f, -9.8f, 3.7f, 4.5f, -8, 4.5f, gold, light);
				Geo.box(e, vc, -4.5f, -9.8f, -3.7f, -3.7f, -8, 3.7f, gold, light);
				Geo.box(e, vc, 3.7f, -9.8f, -3.7f, 4.5f, -8, 3.7f, gold, light);
				for (float a : new float[]{-3.5f, -0.5f, 2.5f}) {
					Geo.box(e, vc, a, -11.6f, -4.5f, a + 1, -9.8f, -3.7f, gold, light);
					Geo.box(e, vc, a, -11.6f, 3.7f, a + 1, -9.8f, 4.5f, gold, light);
					Geo.box(e, vc, -4.5f, -11.6f, a, -3.7f, -9.8f, a + 1, gold, light);
					Geo.box(e, vc, 3.7f, -11.6f, a, 4.5f, -9.8f, a + 1, gold, light);
				}
				Geo.box(e, vc, -0.7f, -9.5f, -4.75f, 0.7f, -8.3f, -4.5f, red, light);
				Geo.box(e, vc, -4.75f, -9.5f, -0.7f, -4.5f, -8.3f, 0.7f, blue, light);
				Geo.box(e, vc, 4.5f, -9.5f, -0.7f, 4.75f, -8.3f, 0.7f, blue, light);
				Geo.box(e, vc, -0.7f, -9.5f, 4.5f, 0.7f, -8.3f, 4.75f, red, light);
			}
			default -> {}
		}
	}

	private static void face(MatrixStack m, OrderedRenderCommandQueue q, String type, int light) {
		if (type.equals("sunglasses")) {
			q.submitCustom(m, RenderLayers.entityCutoutNoCull(GLASSES), (e, vc) -> Geo.planeXY(e, vc, -4.05f, -5.75f, 4.05f, -1.75f, -4.08f, 0xFFFFFFFF, light, false));
			q.submitCustom(m, RenderLayers.entityCutoutNoCull(GRAIN), (e, vc) -> {
				Geo.box(e, vc, -4.3f, -4.35f, -4.1f, -4.02f, -3.95f, 0.5f, 0xFF141418, light);
				Geo.box(e, vc, 4.02f, -4.35f, -4.1f, 4.3f, -3.95f, 0.5f, 0xFF141418, light);
			});
		} else if (type.equals("mask")) {
			q.submitCustom(m, RenderLayers.entityCutoutNoCull(MASK), (e, vc) -> Geo.planeXY(e, vc, -4.1f, -5, 4.1f, 0.2f, -4.1f, 0xFFFFFFFF, light, false));
		}
	}
}
