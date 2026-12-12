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

	private static final java.util.List<net.minecraft.util.math.BlockPos> snow = new java.util.ArrayList<>();
	private static long lastScan;

	/** Red outlines on powder snow near you, so you never walk into it by accident. */
	private static void powderSnow(WorldRenderContext context, MinecraftClient mc) {
		long now = System.currentTimeMillis();
		if (now - lastScan > 500) {
			lastScan = now;
			snow.clear();
			net.minecraft.util.math.BlockPos me = mc.player.getBlockPos();
			net.minecraft.util.math.BlockPos.Mutable p = new net.minecraft.util.math.BlockPos.Mutable();
			int r = 16;
			for (int dy = -8; dy <= 8; dy++)
				for (int dz = -r; dz <= r; dz++)
					for (int dx = -r; dx <= r; dx++) {
						p.set(me.getX() + dx, me.getY() + dy, me.getZ() + dz);
						if (mc.world.getBlockState(p).isOf(net.minecraft.block.Blocks.POWDER_SNOW)) {
							snow.add(p.toImmutable());
							if (snow.size() > 400) break;
						}
					}
		}
		if (snow.isEmpty()) return;
		MatrixStack matrices = context.matrices();
		VertexConsumerProvider consumers = context.consumers();
		if (matrices == null || consumers == null) return;
		Vec3d cp = mc.gameRenderer.getCamera().getCameraPos();
		VertexConsumer vc = consumers.getBuffer(RenderLayers.lines());
		net.minecraft.util.shape.VoxelShape cube = net.minecraft.util.shape.VoxelShapes.fullCube();
		for (net.minecraft.util.math.BlockPos b : snow) {
			// only the outer edges of a patch would be nicer; every block is clear enough
			net.minecraft.client.render.VertexRendering.drawOutline(matrices, vc, cube, b.getX() - cp.x, b.getY() - cp.y, b.getZ() - cp.z, 0xFFFF3030, 2.5f);
		}
	}

	public static void render(WorldRenderContext context) {
		MinecraftClient mc = MinecraftClient.getInstance();
		Config cfg = Config.get();
		if (mc.world != null && mc.player != null && cfg.powderSnowOutline && !cfg.panicHidden) powderSnow(context, mc);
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
			if (!TeamHud.sameWorldAs(d.name, d.dim, d.server, myDim, mySrv)) continue;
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
