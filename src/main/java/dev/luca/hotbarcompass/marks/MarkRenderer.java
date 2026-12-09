package dev.luca.hotbarcompass.marks;

import dev.luca.hotbarcompass.config.ModConfig;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Util;
import net.minecraft.util.math.Vec3d;

/**
 * Draws marks above marked players, for every player your game knows about.
 * It doesn't depend on the player being rendered, so Entity Culling or entity
 * render distance can't hide it. Optionally drawn through walls.
 */
public final class MarkRenderer {
	private MarkRenderer() {}

	private static final float BASE_SIZE = 0.25f;
	/** Beyond this distance the mark grows so it stays readable on screen (up to MAX_GROW times). */
	private static final float GROW_START = 10f;
	private static final float MAX_GROW = 4.5f;
	/** Far marks are drawn at this distance (scaled down to match) so they never hit the far clip plane. */
	private static final double DRAW_LIMIT = 96.0;

	public static void render(WorldRenderContext context) {
		ModConfig cfg = ModConfig.get();
		if (!cfg.marksEnabled || cfg.marks.isEmpty()) return;
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.world == null || mc.player == null) return;

		MatrixStack matrices = context.matrices();
		VertexConsumerProvider consumers = context.consumers();
		if (matrices == null || consumers == null) return;

		Camera camera = mc.gameRenderer.getCamera();
		Vec3d cam = camera.getCameraPos();
		float tickProgress = mc.getRenderTickCounter().getTickProgress(true);
		boolean firstPerson = mc.options.getPerspective().isFirstPerson();

		for (PlayerEntity p : mc.world.getPlayers()) {
			if (p == mc.player && firstPerson) continue;
			ModConfig.Mark mark = cfg.marks.get(ModConfig.key(p.getName().getString()));
			if (mark == null) continue;

			Vec3d pos = p.getLerpedPos(tickProgress).add(0, p.getHeight() + 0.75, 0);
			Vec3d rel = pos.subtract(cam);
			double dist = rel.length();
			if (cfg.markMaxDistance > 0 && dist > cfg.markMaxDistance) continue;
			draw(matrices, consumers, camera, mc.textRenderer, cfg, mark, rel, dist);
		}
	}

	private static void draw(MatrixStack matrices, VertexConsumerProvider consumers, Camera camera, TextRenderer tr,
			ModConfig cfg, ModConfig.Mark mark, Vec3d rel, double dist) {
		float time = (Util.getMeasuringTimeMs() % 600_000L) / 1000f;
		boolean bob = cfg.markAnimation == ModConfig.MarkAnimation.BOB || cfg.markAnimation == ModConfig.MarkAnimation.BOB_AND_SPIN;
		boolean spin = cfg.markAnimation == ModConfig.MarkAnimation.SPIN || cfg.markAnimation == ModConfig.MarkAnimation.BOB_AND_SPIN;
		boolean seeThrough = cfg.markThroughWalls;

		float grow = (float) Math.max(1.0, Math.min(MAX_GROW, dist / GROW_START));
		float size = BASE_SIZE * Math.max(0.3f, Math.min(3f, cfg.markSize)) * grow;
		double bobOffset = bob ? Math.sin(time * 2.6) * 0.06 * grow : 0.0;

		// lift the mark above the name tag
		Vec3d at = rel.add(0, size + bobOffset, 0);
		float shrink = 1f;
		if (dist > DRAW_LIMIT) {           // pull very far marks closer, keeping the same on-screen size
			shrink = (float) (DRAW_LIMIT / dist);
			at = at.multiply(shrink);
		}
		float s = size * shrink;
		int light = LightmapTextureManager.MAX_LIGHT_COORDINATE;

		matrices.push();
		matrices.translate(at.x, at.y, at.z);
		matrices.multiply(camera.getRotation());

		if (cfg.showMarkDistance) {
			String txt = Math.round(dist) + "m";
			float ts = 0.02f * grow * shrink;
			matrices.push();
			matrices.translate(0f, s + 0.03f * grow * shrink, 0f);
			matrices.scale(ts, -ts, ts);
			float w = tr.getWidth(txt);
			tr.draw(txt, -w / 2f, -8f, 0xFFFFFFFF, false, matrices.peek().getPositionMatrix(), consumers,
					seeThrough ? TextRenderer.TextLayerType.SEE_THROUGH : TextRenderer.TextLayerType.NORMAL,
					0x40000000, light);
			matrices.pop();
		}

		if (spin) matrices.scale((float) Math.cos(time * 2.2), 1f, 1f);
		MatrixStack.Entry entry = matrices.peek();
		if (seeThrough) {
			VertexConsumer vc = consumers.getBuffer(RenderLayers.textSeeThrough(mark.style.texture()));
			vc.vertex(entry, -s, -s, 0f).color(0xFFFFFFFF).texture(0f, 1f).light(light);
			vc.vertex(entry, s, -s, 0f).color(0xFFFFFFFF).texture(1f, 1f).light(light);
			vc.vertex(entry, s, s, 0f).color(0xFFFFFFFF).texture(1f, 0f).light(light);
			vc.vertex(entry, -s, s, 0f).color(0xFFFFFFFF).texture(0f, 0f).light(light);
		} else {
			VertexConsumer vc = consumers.getBuffer(RenderLayers.entityCutoutNoCull(mark.style.texture()));
			vc.vertex(entry, -s, -s, 0f).color(0xFFFFFFFF).texture(0f, 1f).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, 0f, 0f, 1f);
			vc.vertex(entry, s, -s, 0f).color(0xFFFFFFFF).texture(1f, 1f).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, 0f, 0f, 1f);
			vc.vertex(entry, s, s, 0f).color(0xFFFFFFFF).texture(1f, 0f).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, 0f, 0f, 1f);
			vc.vertex(entry, -s, s, 0f).color(0xFFFFFFFF).texture(0f, 0f).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, 0f, 0f, 1f);
		}
		matrices.pop();
	}
}
