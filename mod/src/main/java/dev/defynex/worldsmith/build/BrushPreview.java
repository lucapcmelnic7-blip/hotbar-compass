package dev.defynex.worldsmith.build;

import dev.defynex.worldsmith.Players;
import dev.defynex.worldsmith.fx.Content;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;

/** While a builder holds the brush, a ring shows where and how big it will paint. */
final class BrushPreview {
	private BrushPreview() {}

	private static final DustParticleEffect DUST = new DustParticleEffect(0xE89868, 0.9f);

	static void draw(ServerPlayerEntity p) {
		if (!p.getMainHandStack().isOf(Content.BRUSH) || !Players.isBuilder(p) || Tools.where(p) != null) return;
		BlockHitResult hit = Tools.aim(p, 192);
		if (hit == null) return;
		BlockPos c = hit.getBlockPos();
		double r = Tools.settings(p.getUuid()).brushSize + 0.5;
		int n = (int) Math.min(64, 10 + r * 5);
		for (int i = 0; i < n; i++) {
			double a = Math.PI * 2 * i / n;
			double x = c.getX() + 0.5 + Math.cos(a) * r, z = c.getZ() + 0.5 + Math.sin(a) * r;
			int top = Tools.top(p.getEntityWorld(), (int) Math.floor(x), (int) Math.floor(z), c.getY() - (int) r - 3, c.getY() + (int) r + 3);
			double y = top >= c.getY() - (int) r - 3 ? top + 1.1 : c.getY() + 1.1;
			p.getEntityWorld().spawnParticles(p, DUST, true, false, x, y, z, 1, 0, 0, 0, 0);
		}
		p.getEntityWorld().spawnParticles(p, DUST, true, false, c.getX() + 0.5, c.getY() + 1.2, c.getZ() + 0.5, 1, 0, 0, 0, 0);
	}
}
