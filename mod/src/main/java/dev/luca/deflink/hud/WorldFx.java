package dev.luca.deflink.hud;

import dev.luca.deflink.config.Config;
import dev.luca.deflink.team.StateSender;
import dev.luca.deflink.team.TeamStore;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;

/** Beams of light where teammates died, seen from far away. */
public final class WorldFx {
	private WorldFx() {}

	private static final Identifier BEAM = Identifier.ofVanilla("textures/entity/beacon_beam.png");

	public static void render(WorldRenderContext context) {
		MinecraftClient mc = MinecraftClient.getInstance();
		Config cfg = Config.get();
		if (mc.world == null || cfg.panicHidden || !cfg.deathBeacon) return;
		TeamStore ts = TeamStore.get();
		if (ts.deaths.isEmpty()) return;
		MatrixStack matrices = context.matrices();
		VertexConsumerProvider consumers = context.consumers();
		if (matrices == null || consumers == null) return;
		Camera cam = mc.gameRenderer.getCamera();
		Vec3d cp = cam.getCameraPos();
		String myDim = mc.world.getRegistryKey().getValue().toString();
		String mySrv = StateSender.currentServer(mc);
		long now = System.currentTimeMillis();
		for (TeamStore.Death d : ts.deaths) {
			if (!TeamHud.sameWorld(d.dim, d.server, myDim, mySrv)) continue;
			Vec3d rel = d.pos.subtract(cp);
			double dist = Math.sqrt(rel.x * rel.x + rel.z * rel.z);
			double shrink = dist > 96 ? 96 / dist : 1;
			Vec3d at = new Vec3d(rel.x * shrink, rel.y * shrink, rel.z * shrink);
			float w = (float) (0.25 * Math.max(1, dist / 24) * shrink);
			float hgt = (float) (220 * shrink);
			float fade = 1f - Math.min(1f, (now - d.time) / (cfg.deathBeaconSeconds * 1000f));
			int alpha = (int) (60 + 140 * fade);
			int color = (alpha << 24) | 0xE8F2FF;
			matrices.push();
			matrices.translate(at.x, at.y, at.z);
			// face the camera around the vertical axis
			float yaw = (float) Math.atan2(rel.x, rel.z);
			matrices.multiply(new org.joml.Quaternionf().rotationY(yaw));
			MatrixStack.Entry e = matrices.peek();
			VertexConsumer vc = consumers.getBuffer(RenderLayers.textSeeThrough(BEAM));
			int light = LightmapTextureManager.MAX_LIGHT_COORDINATE;
			float v = (now % 4000L) / 4000f;
			vc.vertex(e, -w, 0, 0).color(color).texture(0, v + 8).light(light);
			vc.vertex(e, w, 0, 0).color(color).texture(1, v + 8).light(light);
			vc.vertex(e, w, hgt, 0).color(color).texture(1, v).light(light);
			vc.vertex(e, -w, hgt, 0).color(color).texture(0, v).light(light);
			matrices.pop();
		}
	}
}
