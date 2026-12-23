package dev.luca.deflink.pvp;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.systems.ProjectionType;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.luca.deflink.team.MateState;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.ScreenRect;
import net.minecraft.client.gui.render.SpecialGuiElementRenderer;
import net.minecraft.client.gui.render.state.special.SpecialGuiElementRenderState;
import net.minecraft.client.render.BlockRenderLayers;
import net.minecraft.client.render.DiffuseLighting;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RawProjectionMatrix;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.render.item.ItemRenderState;
import net.minecraft.client.render.model.BlockModelPart;
import net.minecraft.client.render.state.CameraRenderState;
import net.minecraft.client.util.DefaultSkinHelper;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.EntityPose;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.player.SkinTextures;
import net.minecraft.fluid.FluidState;
import net.minecraft.item.ItemDisplayContext;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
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
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Draws a recorded fight in 3D inside a menu: the blocks as they were at that moment, the fighters, and what flew around. */
public final class Stage3D {
	/** One picture of the stage for the menu to draw. */
	public record Element(Stage3D stage, int x1, int y1, int x2, int y2, ScreenRect scissorArea, ScreenRect bounds) implements SpecialGuiElementRenderState {
		@Override public float scale() { return 1; }
	}

	public static final class Renderer extends SpecialGuiElementRenderer<Element> {
		private RawProjectionMatrix projection;
		public Renderer(VertexConsumerProvider.Immediate c) { super(c); }
		@Override public Class<Element> getElementClass() { return Element.class; }
		@Override protected String getName() { return "deflink fight"; }
		@Override protected void render(Element e, MatrixStack ignored) {
			if (projection == null) projection = new RawProjectionMatrix("deflink fight");
			RenderSystem.setProjectionMatrix(projection.set(e.stage.projection), ProjectionType.PERSPECTIVE);
			try { e.stage.draw(vertexConsumers); } catch (Exception x) { if (!failed) { failed = true; dev.luca.deflink.DeflinkClient.LOGGER.error("3D replay", x); } }
		}
		private static boolean failed;
	}

	public final Fight f;
	/** The camera and the moment. */
	public double cx, cy, cz;
	public float yaw, pitch, fov = 70;
	public int time;
	/** The same, between two milliseconds. */
	public float exact;
	/** Whose eyes it is (not drawn), or -1. */
	public int eyes = -1;
	Matrix4f projection = new Matrix4f();
	private Matrix4f view = new Matrix4f();

	private final BlockState[] palette;
	private final short[] cells;
	private int applied;
	private final View world = new View();
	/** Ready quads per 16x16 column, for each kind of layer. */
	private final Map<Integer, Map<RenderLayer, Quads>> mesh = new HashMap<>();
	private final boolean[] dirty;
	private final int colsX, colsZ;
	private final float[][] walked;
	private final Map<String, SkinTextures> skins = new HashMap<>();
	private final Map<Integer, ItemStack> stacks = new HashMap<>();
	private final PlayerEntityRenderState[] states;

	public Stage3D(Fight f) {
		this.f = f;
		Fight.Scene s = f.scene;
		palette = new BlockState[s.palette.size() + 2];
		palette[0] = Blocks.STONE.getDefaultState();
		palette[1] = Blocks.AIR.getDefaultState();
		for (int i = 0; i < s.palette.size(); i++) palette[i + 2] = Scenes.read(s.palette.get(i));
		cells = s.cells.clone();
		colsX = (s.w + 15) / 16;
		colsZ = (s.d + 15) / 16;
		dirty = new boolean[colsX * colsZ];
		Arrays.fill(dirty, true);
		// how far everybody walked, for the legs
		walked = new float[f.who.size()][f.frames.size()];
		for (int k = 0; k < f.who.size(); k++) for (int i = 1; i < f.frames.size(); i++) {
			int[] a = f.frames.get(i - 1), b = f.frames.get(i);
			int o = 1 + k * f.stride;
			float d = 0;
			if (o + 3 < a.length && o + 3 < b.length && a[o + 2] != Integer.MIN_VALUE && b[o + 2] != Integer.MIN_VALUE) d = (float) Math.hypot(b[o + 1] - a[o + 1], b[o + 3] - a[o + 3]) / f.unit();
			walked[k][i] = walked[k][i - 1] + (d > 4 ? 0 : d);
		}
		states = new PlayerEntityRenderState[f.who.size()];
		for (Fight.Fighter w : f.who) skin(w);
	}

	// ------------------------------------------------------------------ people

	private void skin(Fight.Fighter w) {
		MinecraftClient mc = MinecraftClient.getInstance();
		UUID id;
		try { id = UUID.fromString(w.uuid.replaceFirst("(.{8})(.{4})(.{4})(.{4})(.{12})", "$1-$2-$3-$4-$5")); } catch (Exception e) { id = UUID.nameUUIDFromBytes(w.name.getBytes()); }
		SkinTextures bot = BotSkins.of(id);
		skins.put(w.uuid, bot != null ? bot : DefaultSkinHelper.getSkinTextures(id));
		if (bot != null) return;
		var e = mc.getNetworkHandler() == null ? null : mc.getNetworkHandler().getPlayerListEntry(id);
		if (e != null) { skins.put(w.uuid, e.getSkinTextures()); return; }
		UUID q = id;
		if (q.version() != 4) return; // not a bought account: there is no skin to look up
		dev.luca.deflink.net.StandIn.background(() -> {
			try {
				var r = mc.getApiServices().sessionService().fetchProfile(q, false);
				if (r != null) mc.getSkinProvider().fetchSkinTextures(r.profile()).thenAccept(t -> t.ifPresent(x -> mc.execute(() -> skins.put(w.uuid, x))));
			} catch (Exception ignored) {}
		});
	}

	private ItemStack stack(int n) {
		if (n <= 0 || n > f.held.size()) return ItemStack.EMPTY;
		return stacks.computeIfAbsent(n, k -> {
			String t = f.held.get(k - 1);
			boolean g = t.endsWith("*");
			Identifier i = Identifier.tryParse(g ? t.substring(0, t.length() - 1) : t);
			if (i == null || !Registries.ITEM.containsId(i)) return ItemStack.EMPTY;
			ItemStack s = new ItemStack(Registries.ITEM.get(i));
			if (g) s.set(net.minecraft.component.DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
			return s;
		});
	}

	private int deathOf(int i) { int t = -1; for (Fight.Ev e : f.ev) if (e.k == 'd' && e.a == i && e.t <= time) t = e.t; return t; }

	private PlayerEntityRenderState person(int i) {
		double[] p = f.posAt(i, exact);
		float[] q = f.poseAt(i, exact), body = f.bodyAt(i, exact);
		if (p == null) return null;
		float hp = f.hpAt(i, time);
		int died = deathOf(i);
		boolean dead = died >= 0 && (hp == 0 || time - died < 300);
		if (dead && time - died > 1100) return null;
		if (q == null) q = new float[]{0, 0, Fight.GROUND, 0};
		MinecraftClient mc = MinecraftClient.getInstance();
		Fight.Fighter w = f.who.get(i);
		PlayerEntityRenderState s = states[i] == null ? states[i] = new PlayerEntityRenderState() : states[i];
		int fl = (int) q[2];
		float[] before = f.poseAt(i, Math.max(0, time - 250));
		float turn = before == null ? 0 : ((q[0] - before[0]) % 360 + 540) % 360 - 180;
		s.entityType = EntityType.PLAYER;
		s.skinTextures = skins.get(w.uuid);
		s.x = p[0]; s.y = p[1]; s.z = p[2];
		s.id = Integer.MIN_VALUE + i;
		s.age = exact / 50f;
		s.width = 0.6f; s.height = 1.8f; s.standingEyeHeight = 1.62f;
		s.relativeHeadYaw = Math.max(-45, Math.min(45, turn));
		s.bodyYaw = q[0] - s.relativeHeadYaw;
		if (body != null) { s.bodyYaw = body[0]; s.relativeHeadYaw = ((q[0] - body[0]) % 360 + 540) % 360 - 180; }
		s.pitch = q[1];
		s.isInSneakingPose = (fl & Fight.SNEAK) != 0;
		s.isGliding = (fl & Fight.GLIDE) != 0;
		s.isSwimming = (fl & Fight.SWIM) != 0;
		s.leaningPitch = s.isSwimming ? 1 : 0;
		s.glidingTicks = s.isGliding ? 20 : 0;
		s.pose = s.isGliding ? EntityPose.GLIDING : s.isSwimming ? EntityPose.SWIMMING : s.isInSneakingPose ? EntityPose.CROUCHING : EntityPose.STANDING;
		int k = f.frame(time), prev = Math.max(0, k - 2);
		float dt = Math.max(1, (f.frames.get(k)[0] - f.frames.get(prev)[0]) / 50f), sp = k == prev ? 0 : (walked[i][k] - walked[i][prev]) / dt;
		s.limbSwingAmplitude = Math.min(1, sp * 4);
		float next = k + 1 < f.frames.size() ? walked[i][k + 1] : walked[i][k], part = k + 1 < f.frames.size() ? Math.max(0, Math.min(1, (time - f.frames.get(k)[0]) / (float) Math.max(1, f.frames.get(k + 1)[0] - f.frames.get(k)[0]))) : 0;
		s.limbSwingAnimationProgress = (walked[i][k] + (next - walked[i][k]) * part) * 3.6f;
		if (body != null) { s.limbSwingAmplitude = body[2]; s.limbSwingAnimationProgress = body[3]; }
		s.limbAmplitudeInverse = 1;
		s.handSwingProgress = body != null ? body[1] : f.swingAt(i, exact);
		s.preferredArm = net.minecraft.util.Arm.RIGHT;
		s.deathTime = dead ? Math.min(20, (time - died) / 50f) : 0;
		s.hurt = dead;
		if (body != null) s.hurt |= body[4] > 0;
		else for (Fight.Ev e : f.ev) if (e.k == 'h' && e.b == i && time >= e.t && time - e.t < 400) s.hurt = true;
		s.capeVisible = true;
		int hands = (int) q[3];
		ItemStack main = stack(hands & 1023), off = stack(hands >> 10 & 1023);
		s.isUsingItem = (fl & Fight.USING) != 0;
		s.activeHand = (fl & Fight.OFFHAND) != 0 ? Hand.OFF_HAND : Hand.MAIN_HAND;
		s.itemUseTime = s.isUsingItem ? body != null ? body[5] : 12 : 0;
		boolean block = (fl & Fight.BLOCK) != 0, bow = s.isUsingItem && main.isOf(Items.BOW), xbow = main.isOf(Items.CROSSBOW);
		s.rightHandItem = main; s.leftHandItem = off;
		s.rightArmPose = block && !((fl & Fight.OFFHAND) != 0) ? BipedEntityModel.ArmPose.BLOCK : bow ? BipedEntityModel.ArmPose.BOW_AND_ARROW : xbow ? BipedEntityModel.ArmPose.CROSSBOW_HOLD : main.isEmpty() ? BipedEntityModel.ArmPose.EMPTY : BipedEntityModel.ArmPose.ITEM;
		s.leftArmPose = block && (fl & Fight.OFFHAND) != 0 ? BipedEntityModel.ArmPose.BLOCK : off.isEmpty() ? BipedEntityModel.ArmPose.EMPTY : BipedEntityModel.ArmPose.ITEM;
		mc.getItemModelManager().clearAndUpdate(s.rightHandItemState, main, ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, mc.world, null, i);
		mc.getItemModelManager().clearAndUpdate(s.leftHandItemState, off, ItemDisplayContext.THIRD_PERSON_LEFT_HAND, mc.world, null, i);
		if (w.gear.size() >= 4) {
			s.equippedHeadStack = MateState.stack(w.gear.get(0)); s.equippedChestStack = MateState.stack(w.gear.get(1));
			s.equippedLegsStack = MateState.stack(w.gear.get(2)); s.equippedFeetStack = MateState.stack(w.gear.get(3));
		}
		return s;
	}

	// ------------------------------------------------------------------ the camera

	/** Set the camera up for a picture of this size (call before drawing or projecting). */
	public void aim(int w, int h) {
		projection = new Matrix4f().perspective((float) Math.toRadians(fov), w / (float) Math.max(1, h), 0.05f, 400);
		view = new Matrix4f().rotateX((float) Math.toRadians(pitch)).rotateY((float) Math.toRadians(yaw + 180));
		seek();
	}

	/** How far one can look from a point before a wall is in the way. */
	public double clear(double x, double y, double z, double dx, double dy, double dz, double max) {
		for (double d = 0.4; d < max; d += 0.2) {
			int i = f.scene.index((int) Math.floor(x + dx * d), (int) Math.floor(y + dy * d), (int) Math.floor(z + dz * d));
			if (i >= 0 && cells[i] > 1 && palette[cells[i]].isOpaqueFullCube()) return Math.max(1.6, d - 0.5);
		}
		return max;
	}

	/** World to menu pixels: {x, y, distance}, or null when behind. */
	public double[] project(double x, double y, double z, int w, int h) {
		Vector4f v = new Vector4f((float) (x - cx), (float) (y - cy), (float) (z - cz), 1).mul(view);
		double dist = Math.sqrt(v.x * v.x + v.y * v.y + v.z * v.z);
		v.mul(projection);
		if (v.w <= 0.05f) return null;
		return new double[]{(v.x / v.w + 1) / 2 * w, (1 - v.y / v.w) / 2 * h, dist};
	}

	// ------------------------------------------------------------------ blocks

	/** Bring the blocks to the moment (also backwards). */
	private void seek() {
		List<int[]> c = f.scene.changes;
		while (applied < c.size() && c.get(applied)[0] <= time) { int[] q = c.get(applied++); set(q[1], q[3]); }
		while (applied > 0 && c.get(applied - 1)[0] > time) { int[] q = c.get(--applied); set(q[1], q[2]); }
	}

	private void set(int i, int v) {
		cells[i] = (short) v;
		int x = i % f.scene.w, z = i / f.scene.w % f.scene.d;
		for (int a = -1; a < 2; a++) for (int b = -1; b < 2; b++) { int p = (x + a) >> 4, q = (z + b) >> 4; if (x + a >= 0 && z + b >= 0 && p < colsX && q < colsZ) dirty[q * colsX + p] = true; }
	}

	private final class View implements BlockRenderView {
		private int cell(BlockPos p) { int i = f.scene.index(p.getX(), p.getY(), p.getZ()); return i < 0 ? p.getY() >= f.scene.y + f.scene.h ? 1 : 0 : cells[i]; }
		@Override public BlockState getBlockState(BlockPos p) { return palette[cell(p)]; }
		@Override public FluidState getFluidState(BlockPos p) { return getBlockState(p).getFluidState(); }
		@Override public BlockEntity getBlockEntity(BlockPos p) { return null; }
		@Override public int getHeight() { return 4064; }
		@Override public int getBottomY() { return -2032; }
		@Override public float getBrightness(Direction d, boolean shaded) { return !shaded ? 1 : switch (d) { case DOWN -> 0.5f; case UP -> 1; case NORTH, SOUTH -> 0.8f; default -> 0.6f; }; }
		@Override public LightingProvider getLightingProvider() { return LightingProvider.DEFAULT; }
		@Override public int getLightLevel(LightType t, BlockPos p) { return t == LightType.SKY ? 15 : getBlockState(p).getLuminance(); }
		@Override public int getBaseLightLevel(BlockPos p, int dark) { return 15; }
		@Override public int getColor(BlockPos p, ColorResolver r) { return r == net.minecraft.client.color.world.BiomeColors.WATER_COLOR ? 0x3F76E4 : r == net.minecraft.client.color.world.BiomeColors.FOLIAGE_COLOR ? 0x59AE30 : 0x79C05A; }
	}

	/** Keeps vertices, to be drawn again every frame. */
	private static final class Quads implements VertexConsumer {
		float[] v = new float[1024 * 8];
		int[] k = new int[1024 * 2];
		int n = -1;
		float ox, oy, oz;
		@Override public VertexConsumer vertex(float x, float y, float z) {
			n++;
			if ((n + 1) * 8 > v.length) { v = Arrays.copyOf(v, v.length * 2); k = Arrays.copyOf(k, k.length * 2); }
			v[n * 8] = x + ox; v[n * 8 + 1] = y + oy; v[n * 8 + 2] = z + oz; k[n * 2] = -1; k[n * 2 + 1] = 0xF000F0; v[n * 8 + 6] = 1;
			return this;
		}
		@Override public VertexConsumer color(int r, int g, int b, int a) { k[n * 2] = a << 24 | r << 16 | g << 8 | b; return this; }
		@Override public VertexConsumer color(int c) { k[n * 2] = c; return this; }
		@Override public VertexConsumer texture(float a, float b) { v[n * 8 + 3] = a; v[n * 8 + 4] = b; return this; }
		@Override public VertexConsumer overlay(int a, int b) { return this; }
		@Override public VertexConsumer light(int a, int b) { k[n * 2 + 1] = a & 0xFFFF | b << 16; return this; }
		@Override public VertexConsumer normal(float a, float b, float c) { v[n * 8 + 5] = a; v[n * 8 + 6] = b; v[n * 8 + 7] = c; return this; }
		@Override public VertexConsumer lineWidth(float w) { return this; }
		void draw(VertexConsumer to, MatrixStack.Entry e) {
			for (int i = 0; i <= n; i++) {
				int a = i * 8;
				to.vertex(e, v[a], v[a + 1], v[a + 2]).color(k[i * 2]).texture(v[a + 3], v[a + 4]).overlay(OverlayTexture.DEFAULT_UV).light(k[i * 2 + 1]).normal(e, v[a + 5], v[a + 6], v[a + 7]);
			}
		}
	}

	private void build(int col) {
		Map<RenderLayer, Quads> m = new HashMap<>();
		mesh.put(col, m);
		var mgr = MinecraftClient.getInstance().getBlockRenderManager();
		Fight.Scene s = f.scene;
		int x0 = col % colsX * 16, z0 = col / colsX * 16;
		BlockPos.Mutable p = new BlockPos.Mutable();
		MatrixStack ms = new MatrixStack();
		List<BlockModelPart> parts = new ArrayList<>();
		Random r = Random.create();
		for (int y = 0; y < s.h; y++) for (int z = z0; z < Math.min(s.d, z0 + 16); z++) for (int x = x0; x < Math.min(s.w, x0 + 16); x++) {
			int c = cells[(y * s.d + z) * s.w + x];
			if (c < 2) continue;
			BlockState b = palette[c];
			p.set(s.x + x, s.y + y, s.z + z);
			FluidState fl = b.getFluidState();
			try {
				if (!fl.isEmpty()) {
					Quads q = m.computeIfAbsent(RenderLayers.translucentMovingBlock(), k -> new Quads());
					q.ox = x - (p.getX() & 15); q.oy = y - (p.getY() & 15); q.oz = z - (p.getZ() & 15);
					mgr.renderFluid(p, world, q, b, fl);
					q.ox = q.oy = q.oz = 0;
				}
				if (b.getRenderType() != net.minecraft.block.BlockRenderType.MODEL) continue;
				Quads q = m.computeIfAbsent(BlockRenderLayers.getMovingBlockLayer(b), k -> new Quads());
				ms.push();
				ms.translate(x, y, z);
				parts.clear();
				r.setSeed(b.getRenderingSeed(p));
				mgr.getModel(b).addParts(r, parts);
				mgr.renderBlock(b, p, world, ms, q, true, parts);
				ms.pop();
			} catch (Exception e) { palette[c] = Blocks.STONE.getDefaultState(); return; } // a block that can't be drawn here
		}
	}

	// ------------------------------------------------------------------ the picture

	private void draw(VertexConsumerProvider.Immediate out) {
		MinecraftClient mc = MinecraftClient.getInstance();
		mc.gameRenderer.getDiffuseLighting().setShaderLights(DiffuseLighting.Type.LEVEL);
		int built = 0;
		for (int i = 0; i < dirty.length; i++) if (dirty[i] && built < 6) { dirty[i] = false; build(i); built++; }
		MatrixStack ms = new MatrixStack();
		ms.multiplyPositionMatrix(view);
		ms.peek().getNormalMatrix().identity();
		ms.push();
		ms.translate(f.scene.x - cx, f.scene.y - cy, f.scene.z - cz);
		for (int pass = 0; pass < 2; pass++) for (var m : mesh.values()) for (var q : m.entrySet()) {
			boolean clear = q.getKey() == RenderLayers.translucentMovingBlock();
			if (clear == (pass == 1) && q.getValue().n >= 0 && !clear) q.getValue().draw(out.getBuffer(q.getKey()), ms.peek());
		}
		ms.pop();
		out.draw();
		// people and things
		var disp = mc.gameRenderer.getEntityRenderDispatcher();
		OrderedRenderCommandQueue queue = disp.getQueue();
		CameraRenderState cam = new CameraRenderState();
		cam.orientation = new Quaternionf().rotationYXZ((float) Math.toRadians(180 - yaw - 180), (float) Math.toRadians(-pitch), 0);
		MatrixStack em = new MatrixStack();
		em.multiplyPositionMatrix(view);
		em.peek().getNormalMatrix().identity();
		for (int i = 0; i < f.who.size(); i++) {
			if (i == eyes) continue;
			PlayerEntityRenderState s = person(i);
			if (s != null) mc.getEntityRenderDispatcher().render(s, cam, s.x - cx, s.y - cy, s.z - cz, em, queue);
		}
		for (Fight.Thing t : f.things) thing(t, em, queue);
		disp.render();
		out.draw();
		ms.push();
		ms.translate(f.scene.x - cx, f.scene.y - cy, f.scene.z - cz);
		for (var m : mesh.values()) { Quads q = m.get(RenderLayers.translucentMovingBlock()); if (q != null && q.n >= 0) q.draw(out.getBuffer(RenderLayers.translucentMovingBlock()), ms.peek()); }
		ms.pop();
		out.draw();
	}

	private final ItemRenderState item = new ItemRenderState();

	private void thing(Fight.Thing t, MatrixStack ms, OrderedRenderCommandQueue queue) {
		int first = t.path.get(0)[0] - 60;
		if (time < first || time > t.end) return;
		int[] a = t.path.get(0), b = a;
		for (int[] p : t.path) { if (p[0] <= time) { a = p; b = p; } else { b = p; break; } }
		// standing still in between keeps no samples: only glide between close ones
		float k = b[0] - a[0] > 0 && b[0] - a[0] < 250 ? (exact - a[0]) / (b[0] - a[0]) : 0, u = f.unit();
		double x = (a[1] + (b[1] - a[1]) * k) / u, y = (a[2] + (b[2] - a[2]) * k) / u, z = (a[3] + (b[3] - a[3]) * k) / u;
		MinecraftClient game = MinecraftClient.getInstance();
		net.minecraft.client.render.entity.state.EntityRenderState es = null;
		if (t.type.equals("end_crystal")) {
			var c = new net.minecraft.client.render.entity.state.EndCrystalEntityRenderState();
			c.entityType = EntityType.END_CRYSTAL; c.baseVisible = false; c.width = c.height = 2;
			es = c;
		} else if (t.type.equals("tnt_minecart")) {
			var c = new net.minecraft.client.render.entity.state.MinecartEntityRenderState();
			c.entityType = EntityType.TNT_MINECART; c.containedBlock = Blocks.TNT.getDefaultState(); c.blockOffset = 6; c.width = 0.98f; c.height = 0.7f;
			es = c;
		}
		if (es != null) {
			es.x = x; es.y = y; es.z = z; es.age = exact / 50f;
			game.getEntityRenderDispatcher().render(es, new CameraRenderState(), x - cx, y - cy, z - cz, ms, queue);
			return;
		}
		ItemStack st = new ItemStack(switch (t.type) {
			case "end_crystal" -> Items.END_CRYSTAL; case "tnt" -> Items.TNT; case "tnt_minecart" -> Items.TNT_MINECART; case "wind_charge" -> Items.WIND_CHARGE; case "ender_pearl" -> Items.ENDER_PEARL;
			case "arrow" -> Items.ARROW; case "spectral_arrow" -> Items.SPECTRAL_ARROW; case "trident" -> Items.TRIDENT; case "firework_rocket" -> Items.FIREWORK_ROCKET; case "snowball" -> Items.SNOWBALL; case "fireball" -> Items.FIRE_CHARGE; default -> Items.SPLASH_POTION; });
		MinecraftClient mc = MinecraftClient.getInstance();
		boolean block = t.type.equals("tnt"), arrow = t.type.contains("arrow");
		mc.getItemModelManager().clearAndUpdate(item, st, block ? ItemDisplayContext.NONE : ItemDisplayContext.FIXED, mc.world, null, 0);
		ms.push();
		ms.translate(x - cx, y - cy, z - cz);
		float size = block ? 0.98f : t.type.equals("end_crystal") ? 1.5f : t.type.equals("tnt_minecart") ? 1.2f : 0.6f;
		ms.translate(0, block ? 0.49 : arrow ? 0.1 : size * 0.5, 0);
		if (arrow) {
			double dx = b[1] - a[1], dy = b[2] - a[2], dz = b[3] - a[3];
			if (dx == 0 && dz == 0 && t.path.size() > 1) { int[] p = t.path.get(t.path.size() - 2), q = t.path.get(t.path.size() - 1); dx = q[1] - p[1]; dy = q[2] - p[2]; dz = q[3] - p[3]; }
			ms.multiply(RotationAxis.POSITIVE_Y.rotation((float) Math.atan2(dx, dz) - (float) Math.PI / 2));
			ms.multiply(RotationAxis.POSITIVE_Z.rotation((float) Math.atan2(dy, Math.hypot(dx, dz)) + (float) Math.PI * 1.25f - (float) Math.PI));
		} else if (t.type.equals("end_crystal")) ms.multiply(RotationAxis.POSITIVE_Y.rotation(time / 400f));
		else if (!block) ms.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-yaw));
		ms.scale(size, size, size);
		item.render(ms, queue, 0xF000F0, OverlayTexture.DEFAULT_UV, 0);
		ms.pop();
	}
}
