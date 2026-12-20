package dev.defynex.purgatory.client;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.defynex.purgatory.Purgatory;
import dev.defynex.purgatory.mixin.client.PostEffectPassAccess;
import dev.defynex.purgatory.mixin.client.PostEffectProcessorAccess;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.PostEffectProcessor;
import net.minecraft.client.render.DefaultFramebufferSet;
import net.minecraft.client.util.ObjectAllocator;
import net.minecraft.util.Identifier;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryStack;

import java.nio.ByteBuffer;

/** Draws {@link ThickFog} over the world, right after the world and before your hand. */
public final class FogPass {
	private FogPass() {}

	private static final Identifier ID = Identifier.of(Purgatory.MOD_ID, "fog");
	private static PostEffectProcessor bound;
	private static GpuBuffer buffer;
	private static boolean failed;

	public static void render(Matrix4f projection) {
		if (failed) return;
		ThickFog.Look f = ThickFog.get();
		if (f == null) return;
		MinecraftClient mc = MinecraftClient.getInstance();
		try {
			PostEffectProcessor pp = mc.getShaderLoader().loadPostEffect(ID, DefaultFramebufferSet.MAIN_ONLY);
			if (pp == null) return;
			var device = RenderSystem.getDevice();
			if (pp != bound || buffer == null || buffer.isClosed()) {
				// swap the pass's fixed uniform block for one we can write every frame
				var pass = ((PostEffectProcessorAccess) pp).purgatory$passes().get(0);
				var map = ((PostEffectPassAccess) pass).purgatory$uniforms();
				GpuBuffer old = map.get("PurgFog");
				buffer = device.createBuffer(() -> "purgatory fog", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, 80);
				map.put("PurgFog", buffer);
				if (old != null) old.close();
				bound = pp;
			}
			var cam = mc.gameRenderer.getCamera();
			var pos = cam.getCameraPos();
			float t = (mc.world.getTime() % 100000L + mc.getRenderTickCounter().getTickProgress(true)) / 20f;
			try (MemoryStack stack = MemoryStack.stackPush()) {
				ByteBuffer data = Std140Builder.onStack(stack, 80)
						.putVec4(f.r(), f.g(), f.b(), f.skyCover())
						.putVec4(f.start(), f.end(), f.strength(), f.wisps())
						.putVec4(1f / projection.m00(), 1f / projection.m11(), (float) Math.toRadians(cam.getPitch()), (float) Math.toRadians(cam.getYaw()))
						.putVec4((float) pos.y, f.topY(), f.fade(), t)
						.putVec4((float) (pos.x % 4096.0), (float) (pos.z % 4096.0), f.ground(), 0f)
						.get();
				device.createCommandEncoder().writeToBuffer(buffer.slice(), data);
			}
			pp.render(mc.getFramebuffer(), ObjectAllocator.TRIVIAL);
		} catch (Throwable e) {
			failed = true;
			Purgatory.LOGGER.error("Purgatory's fog could not be drawn; carrying on without it", e);
		}
	}
}
