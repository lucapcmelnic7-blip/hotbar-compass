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
import net.minecraft.text.Text;
import net.minecraft.util.Util;
import net.minecraft.util.math.Vec3d;

/**
 * Draws a mark above a marked player's name tag.
 * Uses depth-tested render layers, so walls and blocks hide it (no seeing through walls).
 */
public final class MarkRenderer {
	private MarkRenderer() {}

	private static final float BASE_SIZE = 0.22f;

	public static void render(EntityRenderState state, MatrixStack matrices, OrderedRenderCommandQueue queue, CameraRenderState camera) {
		if (!(state instanceof PlayerEntityRenderState ps)) return;
		ModConfig cfg = ModConfig.get();
		if (!cfg.marksEnabled || cfg.marks.isEmpty() || ps.playerName == null) return;

		ModConfig.Mark mark = cfg.marks.get(ModConfig.key(ps.playerName.getString()));
		if (mark == null) return;

		double dist = Math.sqrt(state.squaredDistanceToCamera);
		if (dist > cfg.markMaxDistance) return;

		float size = BASE_SIZE * Math.max(0.3f, Math.min(3f, cfg.markSize));
		float time = (Util.getMeasuringTimeMs() % 600_000L) / 1000f;
		boolean bob = cfg.markAnimation == ModConfig.MarkAnimation.BOB || cfg.markAnimation == ModConfig.MarkAnimation.BOB_AND_SPIN;
		boolean spin = cfg.markAnimation == ModConfig.MarkAnimation.SPIN || cfg.markAnimation == ModConfig.MarkAnimation.BOB_AND_SPIN;

		Vec3d label = state.nameLabelPos;
		double baseX = label != null ? label.x : 0.0;
		double baseZ = label != null ? label.z : 0.0;
		// name tag text sits ~0.5 above nameLabelPos; put the mark just above it
		double baseY = (label != null ? label.y : state.height) + 0.5 + 0.3 + size;
		if (bob) baseY += Math.sin(time * 2.6) * 0.06;

		int light = LightmapTextureManager.MAX_LIGHT_COORDINATE;

		matrices.push();
		matrices.translate(baseX, baseY, baseZ);
		matrices.multiply(camera.orientation);

		if (cfg.showMarkDistance) {
			MinecraftClient mc = MinecraftClient.getInstance();
			TextRenderer tr = mc.textRenderer;
			String txt = Math.round(dist) + "m";
			matrices.push();
			matrices.translate(0.0f, size + 0.03f, 0.0f);
			matrices.scale(0.02f, -0.02f, 0.02f);
			float w = tr.getWidth(txt);
			queue.submitText(matrices, -w / 2f, -8f, Text.literal(txt).asOrderedText(), false,
					TextRenderer.TextLayerType.NORMAL, light, 0xFFFFFFFF, 0x40000000, 0);
			matrices.pop();
		}

		if (spin) matrices.scale((float) Math.cos(time * 2.2), 1f, 1f);

		final float s = size;
		queue.submitCustom(matrices, RenderLayers.entityCutoutNoCull(mark.style.texture()), (entry, vc) -> {
			vc.vertex(entry, -s, -s, 0f).color(0xFFFFFFFF).texture(0f, 1f).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, 0f, 0f, 1f);
			vc.vertex(entry, s, -s, 0f).color(0xFFFFFFFF).texture(1f, 1f).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, 0f, 0f, 1f);
			vc.vertex(entry, s, s, 0f).color(0xFFFFFFFF).texture(1f, 0f).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, 0f, 0f, 1f);
			vc.vertex(entry, -s, s, 0f).color(0xFFFFFFFF).texture(0f, 0f).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, 0f, 0f, 1f);
		});
		matrices.pop();
	}
}
