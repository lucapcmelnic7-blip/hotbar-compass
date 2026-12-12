package dev.luca.deflink.cosmetics;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import net.minecraft.client.render.entity.feature.FeatureRendererContext;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;

/** Draws the detailed cosmetic models on players, with their animations. */
public class CosmeticsFeature extends FeatureRenderer<PlayerEntityRenderState, PlayerEntityModel> {
	public CosmeticsFeature(FeatureRendererContext<PlayerEntityRenderState, PlayerEntityModel> ctx) {
		super(ctx);
	}

	private static String model(Catalog.Slot slot, String id) {
		return switch (slot) {
			case WINGS -> id + "_wings";
			case BACK, HEAD, FACE, TAIL -> id;
			case HALO -> "halo";
			default -> null;
		};
	}

	@Override
	public void render(MatrixStack matrices, OrderedRenderCommandQueue queue, int light, PlayerEntityRenderState state, float limbAngle, float limbDistance) {
		if (state.invisible) return;
		Profile p = Cosmetics.ofEntity(state.id);
		if (p == null || !p.any()) return;
		PlayerEntityModel body = getContextModel();
		Motion mo = motion(state, limbDistance);
		CosmeticModel.Animator anim = (part, a) -> animate(part, a, mo);

		for (Catalog.Slot s : new Catalog.Slot[]{Catalog.Slot.BACK, Catalog.Slot.WINGS, Catalog.Slot.TAIL}) {
			String id = p.get(s);
			if (id.isEmpty()) continue;
			CosmeticModel m = CosmeticModel.get(model(s, id));
			if (m == null) continue;
			matrices.push();
			body.body.applyTransform(matrices);
			// wings sit on top of a backpack
			if (s == Catalog.Slot.WINGS && !p.get(Catalog.Slot.BACK).isEmpty()) matrices.translate(0, 0, 3.2f / 16f);
			m.render(matrices, queue, light, anim);
			matrices.pop();
		}
		String hat = p.get(Catalog.Slot.HEAD);
		for (Catalog.Slot s : new Catalog.Slot[]{Catalog.Slot.HEAD, Catalog.Slot.FACE, Catalog.Slot.HALO}) {
			String id = p.get(s);
			if (id.isEmpty()) continue;
			CosmeticModel m = CosmeticModel.get(model(s, id));
			if (m == null) continue;
			matrices.push();
			body.head.applyTransform(matrices);
			if (s == Catalog.Slot.HALO) {
				// float above the hat (if any), bobbing gently
				float lift = hat.isEmpty() ? 0 : switch (hat) {
					case "top_hat" -> 6.5f; case "witch_hat" -> 9f; case "santa_hat" -> 5f; case "cowboy_hat" -> 3.5f; default -> 3f;
				};
				matrices.translate(0, (-lift + (float) Math.sin(mo.age * 0.08) * 0.5f) / 16f, 0);
			}
			m.render(matrices, queue, light, anim);
			matrices.pop();
		}
	}

	/** How the player is moving, for the animations. */
	private record Motion(float age, boolean flying, float speed) {}

	private static Motion motion(PlayerEntityRenderState s, float limbDistance) {
		boolean flying = s.isGliding;
		MinecraftClient mc = MinecraftClient.getInstance();
		if (!flying && mc.world != null) {
			Entity e = mc.world.getEntityById(s.id);
			if (e instanceof PlayerEntity pl) flying = pl.getAbilities().flying || (!pl.isOnGround() && pl.getVelocity().y < -0.5);
		}
		return new Motion(s.age, flying, Math.min(1f, limbDistance));
	}

	private static float[] animate(String part, String anim, Motion m) {
		int side = part.endsWith("_r") ? -1 : 1; // the right wing is on -x
		float t = m.age;
		switch (anim) {
			case "wingShoulder": {
				// folded back while standing, spread and beating while flying or falling
				float fold = m.flying ? 6 : 36 - m.speed * 6;
				float flap = (float) Math.sin(t * (m.flying ? 0.45 : 0.12)) * (m.flying ? 22 : 5);
				float lift = (float) Math.sin(t * (m.flying ? 0.45 : 0.12) + 0.6) * (m.flying ? 10 : 2);
				return new float[]{0, side < 0 ? fold + flap : -(fold + flap), side < 0 ? lift : -lift};
			}
			case "wingElbow": {
				float bend = m.flying ? (float) Math.sin(t * 0.45 - 0.8) * 12 : 26;
				return new float[]{0, side < 0 ? bend : -bend, 0};
			}
			case "wingButterfly": {
				float flutter = (float) Math.sin(t * (m.flying ? 1.2 : 0.35)) * (m.flying ? 40 : 14) + (m.flying ? 10 : 28);
				return new float[]{0, side < 0 ? flutter : -flutter, 0};
			}
			case "halo":
				return new float[]{0, t * 1.5f, 0};
			case "sway": {
				float s = (float) Math.sin(t * 0.09) * 5 + m.speed * 10;
				return new float[]{-m.speed * 8, 0, s * 0.6f};
			}
			case "bounce":
				return new float[]{(float) Math.sin(t * 0.3) * m.speed * 12, 0, 0};
			case "spin":
				return new float[]{0, t * (m.speed > 0.1f || m.flying ? 40 : 12), 0};
			case "ear":
				return new float[]{0, 0, (float) (Math.max(0, Math.sin(t * 0.05)) > 0.97 ? Math.sin(t * 2) * 12 : 0) * side};
			case "flame": {
				float f = 0.85f + (float) Math.sin(t * 2.3) * 0.15f;
				return new float[]{(float) Math.sin(t * 1.7) * 6, 0, (float) Math.cos(t * 1.3) * 6 * f};
			}
			case "tail":
				return new float[]{-m.speed * 25, (float) Math.sin(t * 0.12) * 18, 0};
			case "tailSeg":
				return new float[]{(float) Math.sin(t * 0.15) * 4, (float) Math.sin(t * 0.12 - 0.5) * 6, 0};
			default:
				return null;
		}
	}
}
