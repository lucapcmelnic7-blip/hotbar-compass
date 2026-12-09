package dev.luca.hotbarcompass.marks;

import dev.luca.hotbarcompass.config.ModConfig;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.state.EntityRenderState;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.render.state.CameraRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Util;
import net.minecraft.util.math.Vec3d;

/**
 * Draws a mark above a marked player's name tag.
 * Optionally drawn through walls (menu: Marks > Show through walls).
 */
public final class MarkRenderer {
	private MarkRenderer() {}

	/** Looks the player up by entity id (reliable), falling back to the render state's name. */
	private static String playerName(PlayerEntityRenderState ps) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.world != null) {
			Entity e = mc.world.getEntityById(ps.id);
			if (e instanceof PlayerEntity p) return p.getName().getString();
		}
		return ps.playerName != null ? ps.playerName.getString() : null;
	}

	private static final float BASE_SIZE = 0.25f;
	/** Beyond this distance the mark grows so it stays readable on screen (up to MAX_GROW times). */
	private static final float GROW_START = 10f;
	private static final float MAX_GROW = 4.5f;

	/** x/y/z = entity position relative to the camera (as passed to the entity render manager). */
	public static void render(EntityRenderState state, CameraRenderState camera, double x, double y, double z,
			MatrixStack matrices, OrderedRenderCommandQueue queue) {
		if (!(state instanceof PlayerEntityRenderState ps)) return;
		ModConfig cfg = ModConfig.get();
		if (!cfg.marksEnabled || cfg.marks.isEmpty()) return;

		String name = playerName(ps);
		if (name == null) return;
		ModConfig.Mark mark = cfg.marks.get(ModConfig.key(name));
		if (mark == null) return;

		double dist = Math.sqrt(state.squaredDistanceToCamera);
		if (dist > cfg.markMaxDistance) return;

		float grow = (float) Math.max(1.0, Math.min(MAX_GROW, dist / GROW_START));
		float size = BASE_SIZE * Math.max(0.3f, Math.min(3f, cfg.markSize)) * grow;
		boolean seeThrough = cfg.markThroughWalls;
		float time = (Util.getMeasuringTimeMs() % 600_000L) / 1000f;
		boolean bob = cfg.markAnimation == ModConfig.MarkAnimation.BOB || cfg.markAnimation == ModConfig.MarkAnimation.BOB_AND_SPIN;
		boolean spin = cfg.markAnimation == ModConfig.MarkAnimation.SPIN || cfg.markAnimation == ModConfig.MarkAnimation.BOB_AND_SPIN;

		Vec3d label = state.nameLabelPos;
		double baseX = label != null ? label.x : 0.0;
		double baseZ = label != null ? label.z : 0.0;
		// name tag text sits ~0.5 above nameLabelPos; put the mark just above it
		double baseY = (label != null ? label.y : state.height) + 0.5 + 0.25 + size;
		if (bob) baseY += Math.sin(time * 2.6) * 0.06;

		int light = LightmapTextureManager.MAX_LIGHT_COORDINATE;

		matrices.push();
		matrices.translate(x + baseX, y + baseY, z + baseZ);
		matrices.multiply(camera.orientation);

		if (cfg.showMarkDistance) {
			MinecraftClient mc = MinecraftClient.getInstance();
			TextRenderer tr = mc.textRenderer;
			String txt = Math.round(dist) + "m";
			matrices.push();
			float ts = 0.02f * grow;
			matrices.translate(0.0f, size + 0.03f * grow, 0.0f);
			matrices.scale(ts, -ts, ts);
			float w = tr.getWidth(txt);
			queue.submitText(matrices, -w / 2f, -8f, Text.literal(txt).asOrderedText(), false,
					seeThrough ? TextRenderer.TextLayerType.SEE_THROUGH : TextRenderer.TextLayerType.NORMAL, light, 0xFFFFFFFF, 0x40000000, 0);
			matrices.pop();
		}

		if (spin) matrices.scale((float) Math.cos(time * 2.2), 1f, 1f);

		final float s = size;
		if (seeThrough) {
			// text-style layer has no depth test: visible through walls
			queue.submitCustom(matrices, RenderLayers.textSeeThrough(mark.style.texture()), (entry, vc) -> {
				vc.vertex(entry, -s, -s, 0f).color(0xFFFFFFFF).texture(0f, 1f).light(light);
				vc.vertex(entry, s, -s, 0f).color(0xFFFFFFFF).texture(1f, 1f).light(light);
				vc.vertex(entry, s, s, 0f).color(0xFFFFFFFF).texture(1f, 0f).light(light);
				vc.vertex(entry, -s, s, 0f).color(0xFFFFFFFF).texture(0f, 0f).light(light);
			});
		} else {
			queue.submitCustom(matrices, RenderLayers.entityCutoutNoCull(mark.style.texture()), (entry, vc) -> {
				vc.vertex(entry, -s, -s, 0f).color(0xFFFFFFFF).texture(0f, 1f).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, 0f, 0f, 1f);
				vc.vertex(entry, s, -s, 0f).color(0xFFFFFFFF).texture(1f, 1f).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, 0f, 0f, 1f);
				vc.vertex(entry, s, s, 0f).color(0xFFFFFFFF).texture(1f, 0f).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, 0f, 0f, 1f);
				vc.vertex(entry, -s, s, 0f).color(0xFFFFFFFF).texture(0f, 0f).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, 0f, 0f, 1f);
			});
		}
		matrices.pop();
	}
}
