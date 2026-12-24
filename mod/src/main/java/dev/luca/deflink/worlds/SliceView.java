package dev.luca.deflink.worlds;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.ProjectionType;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTextureView;
import dev.luca.deflink.DeflinkClient;
import net.minecraft.block.BlockEntityProvider;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.color.world.BiomeColors;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.render.BlockRenderLayers;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BuiltBuffer;
import net.minecraft.client.render.DiffuseLighting;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RawProjectionMatrix;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.model.BlockModelPart;
import net.minecraft.client.render.state.CameraRenderState;
import net.minecraft.client.texture.SpriteAtlasTexture;
import net.minecraft.client.util.BufferAllocator;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.fluid.FluidState;
import net.minecraft.item.ItemDisplayContext;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.BlockRenderView;
import net.minecraft.world.LightType;
import net.minecraft.world.biome.ColorResolver;
import net.minecraft.world.chunk.light.LightingProvider;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Shows a {@link Slice} of another world: the blocks sit ready on the graphics card and are only built again where
 * something changed (away from the game thread), so looking at it costs next to nothing.
 */
public final class SliceView {
	private static final int SOLID = 0, CUTOUT = 1, CLEAR = 2;
	private static final ExecutorService BUILDER = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "Deflink window builder"); t.setDaemon(true); t.setPriority(Thread.MIN_PRIORITY + 1); return t; });

	public final Slice s;
	public final Ghosts ghosts = new Ghosts();
	private final int colsX, colsZ;
	/** Per column and layer. */
	private final GpuBuffer[][] mesh;
	private final int[][] count;
	private final boolean[] dirty, building;
	private final List<long[]> specials = new ArrayList<>();
	private boolean specialsOld = true, closed;
	private float builtDay;
	private int pending;

	public SliceView(Slice s) {
		this.s = s;
		colsX = (s.w + 15) / 16;
		colsZ = (s.d + 15) / 16;
		mesh = new GpuBuffer[colsX * colsZ][3];
		count = new int[colsX * colsZ][3];
		dirty = new boolean[colsX * colsZ];
		building = new boolean[colsX * colsZ];
		Arrays.fill(dirty, true);
		builtDay = s.day;
	}

	/** One block changed. */
	public void set(int cell, int v) {
		if (cell < 0 || cell >= s.cells.length || v < 0 || v >= s.states.size() || s.cells[cell] == v) return;
		s.cells[cell] = (short) v;
		specialsOld = true;
		int x = cell % s.w, z = cell / s.w % s.d;
		for (int a = -1; a < 2; a++) for (int b = -1; b < 2; b++) if (x + a >= 0 && z + b >= 0 && x + a < s.w && z + b < s.d) dirty[(z + b >> 4) * colsX + (x + a >> 4)] = true;
	}

	/** The sky there changed. */
	public void sky(int sky, int fog, float day) {
		s.sky = sky; s.fog = fog; s.day = Slice.unit(day);
		if (Math.abs(s.day - builtDay) > 0.09f || s.day != builtDay && (s.day == 0 || s.day == 1)) { builtDay = s.day; Arrays.fill(dirty, true); }
	}

	/** Get it ready without showing it. */
	void prepare() { rebuild(); }

	/** Everything has been built at least once. */
	public boolean ready() {
		for (int i = 0; i < dirty.length; i++) if (dirty[i] || building[i]) return false;
		return true;
	}

	public void close() {
		closed = true;
		for (GpuBuffer[] m : mesh) for (int i = 0; i < 3; i++) if (m[i] != null) { m[i].close(); m[i] = null; }
	}

	// ------------------------------------------------------------------ building

	private final class World implements BlockRenderView {
		private final short[] cells;
		private final BlockState[] states;
		World() { cells = s.cells.clone(); states = s.states.toArray(new BlockState[0]); }
		// (around the box everything counts as solid, so its outside isn't drawn)
		@Override public BlockState getBlockState(BlockPos p) {
			int i = s.index(p.getX(), p.getY(), p.getZ());
			return i < 0 ? p.getY() >= s.y + s.h ? Blocks.AIR.getDefaultState() : Blocks.STONE.getDefaultState() : states[cells[i]];
		}
		@Override public FluidState getFluidState(BlockPos p) { return getBlockState(p).getFluidState(); }
		@Override public BlockEntity getBlockEntity(BlockPos p) { return null; }
		@Override public int getHeight() { return 4064; }
		@Override public int getBottomY() { return -2032; }
		@Override public float getBrightness(Direction d, boolean shaded) { return !shaded ? 1 : switch (d) { case DOWN -> 0.5f; case UP -> 1; case NORTH, SOUTH -> 0.8f; default -> 0.6f; }; }
		@Override public LightingProvider getLightingProvider() { return LightingProvider.DEFAULT; }
		private int light(BlockPos p) { int i = s.index(p.getX(), p.getY(), p.getZ()); return i < 0 ? p.getY() >= s.y + s.h ? 0xF0 : 0 : s.light[i]; }
		@Override public int getLightLevel(LightType t, BlockPos p) { int l = light(p); return t == LightType.SKY ? l >> 4 & 15 : Math.max(l & 15, getBlockState(p).getLuminance()); }
		@Override public int getBaseLightLevel(BlockPos p, int dark) { return Math.max(getLightLevel(LightType.SKY, p) - dark, getLightLevel(LightType.BLOCK, p)); }
		@Override public int getColor(BlockPos p, ColorResolver r) { return r == BiomeColors.WATER_COLOR ? s.water : r == BiomeColors.FOLIAGE_COLOR ? s.leaf : s.grass; }
	}

	/** Collects corners, lit as it is over there (their time of day, not mine). */
	private final class Corners implements VertexConsumer {
		float[] v = new float[4096];
		int[] c = new int[1024];
		int n = -1;
		float ox, oy, oz;
		@Override public VertexConsumer vertex(float x, float y, float z) {
			n++;
			if ((n + 1) * 8 > v.length) { v = Arrays.copyOf(v, v.length * 2); c = Arrays.copyOf(c, c.length * 2); }
			int i = n * 8;
			v[i] = x + ox; v[i + 1] = y + oy; v[i + 2] = z + oz; v[i + 5] = 0; v[i + 6] = 1; v[i + 7] = 0;
			c[n] = -1;
			return this;
		}
		@Override public VertexConsumer color(int r, int g, int b, int a) { c[n] = a << 24 | r << 16 | g << 8 | b; return this; }
		@Override public VertexConsumer color(int k) { c[n] = k; return this; }
		@Override public VertexConsumer texture(float a, float b) { v[n * 8 + 3] = a; v[n * 8 + 4] = b; return this; }
		@Override public VertexConsumer overlay(int a, int b) { return this; }
		@Override public VertexConsumer light(int block, int sky) { c[n] = lit(c[n], block / 16f, sky / 16f); return this; }
		@Override public VertexConsumer normal(float a, float b, float d) { v[n * 8 + 5] = a; v[n * 8 + 6] = b; v[n * 8 + 7] = d; return this; }
		@Override public VertexConsumer lineWidth(float w) { return this; }
	}

	private static float curve(float l) { float f = Math.max(0, Math.min(1, l / 15f)); return f / (4 - 3 * f); }

	/** How bright a spot is: {red, green, blue}. */
	private float[] bright(float block, float sky) {
		float b = curve(block), k = curve(sky) * (0.05f + 0.95f * s.day);
		float r = Math.max(b, k), g = Math.max(b * (0.6f + 0.4f * b), k), bl = Math.max(b * (0.35f + 0.65f * b * b), k);
		float[] o = {r, g, bl};
		for (int i = 0; i < 3; i++) { float f = s.dim + (1 - s.dim) * o[i]; float x = 1 - f; o[i] = Math.min(1, 0.03f + 0.97f * (f * 0.5f + (1 - x * x * x * x) * 0.5f)); }
		return o;
	}

	private int lit(int c, float block, float sky) {
		float[] b = bright(block, sky);
		return c & 0xFF000000 | (int) ((c >> 16 & 255) * b[0]) << 16 | (int) ((c >> 8 & 255) * b[1]) << 8 | (int) ((c & 255) * b[2]);
	}

	private static int kind(RenderLayer l) {
		return l == RenderLayers.solid() ? SOLID : l == RenderLayers.translucentMovingBlock() || l == RenderLayers.tripwire() ? CLEAR : CUTOUT;
	}

	private static RenderPipeline pipe(int k) { return k == SOLID ? RenderPipelines.SOLID_BLOCK : k == CUTOUT ? RenderPipelines.CUTOUT_BLOCK : RenderPipelines.TRIPWIRE_BLOCK; }

	private Corners[] build(int col, World world) {
		Corners[] out = {new Corners(), new Corners(), new Corners()};
		var mgr = MinecraftClient.getInstance().getBlockRenderManager();
		int x0 = col % colsX * 16, z0 = col / colsX * 16;
		BlockPos.Mutable p = new BlockPos.Mutable();
		MatrixStack ms = new MatrixStack();
		List<BlockModelPart> parts = new ArrayList<>();
		Random r = Random.create();
		for (int y = 0; y < s.h; y++) for (int z = z0; z < Math.min(s.d, z0 + 16); z++) for (int x = x0; x < Math.min(s.w, x0 + 16); x++) {
			int c = world.cells[(y * s.d + z) * s.w + x];
			if (c == 0) continue;
			BlockState b = world.states[c];
			if (b.isAir()) continue;
			p.set(s.x + x, s.y + y, s.z + z);
			try {
				FluidState fl = b.getFluidState();
				if (!fl.isEmpty()) {
					Corners q = out[fl.isIn(net.minecraft.registry.tag.FluidTags.WATER) ? CLEAR : SOLID];
					q.ox = x - (p.getX() & 15); q.oy = y - (p.getY() & 15); q.oz = z - (p.getZ() & 15);
					mgr.renderFluid(p, world, q, b, fl);
					q.ox = q.oy = q.oz = 0;
				}
				if (b.getRenderType() != net.minecraft.block.BlockRenderType.MODEL) continue;
				Corners q = out[kind(BlockRenderLayers.getMovingBlockLayer(b))];
				ms.push();
				ms.translate(x, y, z);
				parts.clear();
				r.setSeed(b.getRenderingSeed(p));
				mgr.getModel(b).addParts(r, parts);
				mgr.renderBlock(b, p, world, ms, q, true, parts);
				ms.pop();
			} catch (Exception e) {
				ms = new MatrixStack(); // this one can't be drawn here (a modded block, say)
			}
		}
		return out;
	}

	/** Game thread, before drawing: hand over what's new to the builder. */
	private void rebuild() {
		if (pending >= 3) return;
		World w = null;
		for (int i = 0; i < dirty.length && pending < 3; i++) {
			if (!dirty[i] || building[i]) continue;
			dirty[i] = false;
			building[i] = true;
			pending++;
			if (w == null) w = new World();
			World world = w;
			int col = i;
			BUILDER.execute(() -> {
				BuiltBuffer[] ready = new BuiltBuffer[3];
				BufferAllocator[] mem = new BufferAllocator[3];
				try {
					Corners[] c = closed ? null : build(col, world);
					if (c != null) for (int k = 0; k < 3; k++) {
						if (c[k].n < 0) continue;
						Corners q = c[k];
						mem[k] = new BufferAllocator((q.n + 1) * 40 + 64);
						BufferBuilder b = new BufferBuilder(mem[k], pipe(k).getVertexFormatMode(), pipe(k).getVertexFormat());
						for (int j = 0; j <= q.n; j++) { int a = j * 8; b.vertex(q.v[a], q.v[a + 1], q.v[a + 2]).color(q.c[j]).texture(q.v[a + 3], q.v[a + 4]).light(0xF000F0).normal(q.v[a + 5], q.v[a + 6], q.v[a + 7]); }
						ready[k] = b.endNullable();
					}
				} catch (Throwable e) {
					DeflinkClient.LOGGER.warn("Window: can't build a part", e);
				}
				MinecraftClient.getInstance().execute(() -> {
					building[col] = false;
					pending--;
					for (int k = 0; k < 3; k++) {
						if (!closed) {
							if (mesh[col][k] != null) { mesh[col][k].close(); mesh[col][k] = null; count[col][k] = 0; }
							if (ready[k] != null) {
								mesh[col][k] = RenderSystem.getDevice().createBuffer(() -> "deflink window", GpuBuffer.USAGE_VERTEX, ready[k].getBuffer());
								count[col][k] = ready[k].getDrawParameters().indexCount();
							}
						}
						if (ready[k] != null) ready[k].close();
						if (mem[k] != null) mem[k].close();
					}
				});
			});
		}
	}

	// ------------------------------------------------------------------ drawing

	private static RawProjectionMatrix projectionBuffer;
	private static GpuBuffer fogBuffer;

	private void layer(int k, GpuBufferSlice transform, GpuTextureView color, GpuTextureView depth) {
		var mc = MinecraftClient.getInstance();
		int max = 0;
		for (int[] c : count) max = Math.max(max, c[k]);
		if (max == 0) return;
		var seq = RenderSystem.getSequentialBuffer(pipe(k).getVertexFormatMode());
		GpuBuffer index = seq.getIndexBuffer(max);
		var atlas = mc.getTextureManager().getTexture(SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE);
		try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "deflink window blocks", color, OptionalInt.empty(), depth, OptionalDouble.empty())) {
			pass.setPipeline(pipe(k));
			RenderSystem.bindDefaultUniforms(pass);
			pass.setUniform("DynamicTransforms", transform);
			pass.bindTexture("Sampler0", atlas.getGlTextureView(), RenderLayers.BLOCK_SAMPLER.get());
			pass.bindTexture("Sampler2", mc.gameRenderer.getLightmapTextureManager().getGlTextureView(), RenderSystem.getSamplerCache().get(com.mojang.blaze3d.textures.FilterMode.LINEAR));
			pass.setIndexBuffer(index, seq.getIndexType());
			for (int i = 0; i < mesh.length; i++) {
				if (count[i][k] == 0 || mesh[i][k] == null) continue;
				pass.setVertexBuffer(0, mesh[i][k]);
				pass.drawIndexed(0, 0, count[i][k], 1);
			}
		}
	}

	/**
	 * Draw it. projection and view (only turned, not moved) as in any 3D picture; the eye is a place in the other world.
	 * far: where it all fades into the sky.
	 */
	public void draw(GpuTextureView color, GpuTextureView depth, Matrix4f projection, Matrix4f view, double ex, double ey, double ez, float yaw, float pitch, float far, float tick) {
		MinecraftClient mc = MinecraftClient.getInstance();
		rebuild();
		if (projectionBuffer == null) projectionBuffer = new RawProjectionMatrix("deflink window");
		VertexConsumerProvider.Immediate out = mc.getBufferBuilders().getEntityVertexConsumers();
		out.draw(); // whatever was waiting belongs to the other picture
		RenderSystem.backupProjectionMatrix();
		GpuBufferSlice fogWas = RenderSystem.getShaderFog();
		var mv = RenderSystem.getModelViewStack();
		mv.pushMatrix();
		mv.identity();
		var cc = RenderSystem.outputColorTextureOverride;
		var cd = RenderSystem.outputDepthTextureOverride;
		try {
			RenderSystem.outputColorTextureOverride = color;
			RenderSystem.outputDepthTextureOverride = depth;
			RenderSystem.setProjectionMatrix(projectionBuffer.set(projection), ProjectionType.PERSPECTIVE);
			RenderSystem.setShaderFog(fog(100_000));
			mc.gameRenderer.getDiffuseLighting().setShaderLights(DiffuseLighting.Type.LEVEL);
			sky(out, view);
			out.draw();
			RenderSystem.setShaderFog(fog(far));
			// (moved by the offset, not the matrix: the fog is measured from there)
			GpuBufferSlice tr = RenderSystem.getDynamicUniforms().write(view, new Vector4f(1, 1, 1, 1), new Vector3f((float) (s.x - ex), (float) (s.y - ey), (float) (s.z - ez)), new Matrix4f());
			layer(SOLID, tr, color, depth);
			layer(CUTOUT, tr, color, depth);
			things(out, view, ex, ey, ez, yaw, pitch, far, tick);
			layer(CLEAR, tr, color, depth);
		} finally {
			RenderSystem.outputColorTextureOverride = cc;
			RenderSystem.outputDepthTextureOverride = cd;
			mv.popMatrix();
			RenderSystem.setShaderFog(fogWas);
			RenderSystem.restoreProjectionMatrix();
		}
	}

	private GpuBufferSlice fog(float far) {
		var dev = RenderSystem.getDevice();
		if (fogBuffer == null) fogBuffer = dev.createBuffer(() -> "deflink window fog", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, 48);
		ByteBuffer b = ByteBuffer.allocateDirect(48).order(java.nio.ByteOrder.nativeOrder());
		Std140Builder.intoBuffer(b).putVec4(new Vector4f((s.fog >> 16 & 255) / 255f, (s.fog >> 8 & 255) / 255f, (s.fog & 255) / 255f, 1))
				.putFloat(far * 0.7f).putFloat(far).putFloat(far * 0.7f).putFloat(far).putFloat(far * 2).putFloat(far * 2);
		b.position(0).limit(48);
		dev.createCommandEncoder().writeToBuffer(fogBuffer.slice(), b);
		return fogBuffer.slice();
	}

	/** From the horizon's colour to the sky's. */
	private void sky(VertexConsumerProvider.Immediate out, Matrix4f view) {
		VertexConsumer vc = out.getBuffer(RenderLayers.debugQuads());
		float r = 75;
		int h = 0xFF000000 | s.fog, t = 0xFF000000 | s.sky;
		int n = 16;
		float[] el = {-1.2f, 0f, 0.22f, 0.6f, 1.5707f};
		int[] col = {h, h, mix(h, t, 0.45f), mix(h, t, 0.9f), t};
		for (int j = 0; j < 4; j++) for (int i = 0; i < n; i++) {
			double a = Math.PI * 2 * i / n, b = Math.PI * 2 * (i + 1) / n;
			corner(vc, view, a, el[j], r, col[j]); corner(vc, view, b, el[j], r, col[j]);
			corner(vc, view, b, el[j + 1], r, col[j + 1]); corner(vc, view, a, el[j + 1], r, col[j + 1]);
		}
	}

	private static void corner(VertexConsumer vc, Matrix4f m, double a, double e, float r, int c) { vc.vertex(m, (float) (Math.cos(a) * Math.cos(e)) * r, (float) Math.sin(e) * r, (float) (Math.sin(a) * Math.cos(e)) * r).color(c); }

	private static int mix(int a, int b, float t) {
		int r = 0;
		for (int i = 0; i < 24; i += 8) r |= (int) ((a >> i & 255) + ((b >> i & 255) - (a >> i & 255)) * t) << i;
		return 0xFF000000 | r;
	}

	/** Chests, beds, heads and so on; then people and animals. */
	private void things(VertexConsumerProvider.Immediate out, Matrix4f view, double ex, double ey, double ez, float yaw, float pitch, float far, float tick) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (specialsOld) {
			specialsOld = false;
			specials.clear();
			for (int i = 0; i < s.cells.length && specials.size() < 400; i++) if (s.cells[i] != 0 && s.states.get(s.cells[i]).getBlock() instanceof BlockEntityProvider) specials.add(new long[]{i});
		}
		var disp = mc.gameRenderer.getEntityRenderDispatcher();
		var queue = disp.getQueue();
		MatrixStack ms = new MatrixStack();
		ms.multiplyPositionMatrix(view);
		ms.peek().getNormalMatrix().identity();
		var models = mc.getBakedModelManager().getBlockEntityModelsSupplier();
		int drawn = 0;
		for (long[] q : specials) {
			int i = (int) q[0], x = s.x + i % s.w, y = s.y + i / s.w / s.d, z = s.z + i / s.w % s.d;
			double dx = x + 0.5 - ex, dy = y + 0.5 - ey, dz = z + 0.5 - ez;
			if (dx * dx + dy * dy + dz * dz > far * far * 0.6 || ++drawn > 120) continue;
			BlockState b = s.states.get(s.cells[i]);
			if (b.contains(Properties.BED_PART) && b.get(Properties.BED_PART) != net.minecraft.block.enums.BedPart.HEAD) continue; // the head draws the whole bed
			float turn = b.contains(Properties.HORIZONTAL_FACING) ? -b.get(Properties.HORIZONTAL_FACING).getPositiveHorizontalDegrees() : b.contains(Properties.ROTATION) ? -b.get(Properties.ROTATION) * 22.5f : 0;
			ms.push();
			ms.translate(x + 0.5 - ex, y - ey, z + 0.5 - ez);
			ms.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(turn));
			ms.translate(-0.5, 0, -0.5);
			models.render(b.getBlock(), ItemDisplayContext.NONE, ms, queue, 0xF000F0, OverlayTexture.DEFAULT_UV, 0);
			ms.pop();
		}
		if (mc.world != null) {
			CameraRenderState cam = new CameraRenderState();
			cam.orientation = new Quaternionf().rotationYXZ((float) Math.toRadians(-yaw), (float) Math.toRadians(pitch), 0);
			ghosts.draw(cam, ms, queue, ex, ey, ez, far, tick);
		}
		disp.render();
		out.draw();
	}
}
