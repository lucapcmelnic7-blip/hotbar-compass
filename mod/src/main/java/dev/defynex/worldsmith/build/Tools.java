package dev.defynex.worldsmith.build;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.defynex.worldsmith.DimSettings;
import dev.defynex.worldsmith.Dims;
import dev.defynex.worldsmith.Worldsmith;
import dev.defynex.worldsmith.fx.Blocks2;
import dev.defynex.worldsmith.fx.Wand;
import dev.defynex.worldsmith.net.Net;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.FluidBlock;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtSizeTracker;
import net.minecraft.registry.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.structure.StructurePlacementData;
import net.minecraft.structure.StructureTemplate;
import net.minecraft.structure.processor.BlockIgnoreStructureProcessor;
import net.minecraft.text.Text;
import net.minecraft.util.BlockMirror;
import net.minecraft.util.BlockRotation;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3i;
import net.minecraft.util.math.random.Random;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * The build tools: fill / replace / walls / shapes / brushes / sculpting / copy-paste, all with undo.
 * Big edits are spread over several ticks so the server never freezes.
 */
public final class Tools {
	private Tools() {}

	public static final long MAX_VOLUME = 2_000_000, MAX_MOVE = 600_000, MAX_CLIP = 1_000_000;
	static final int SET_BUDGET = 30_000, VISIT_BUDGET = 120_000, HISTORY = 30;
	static final long HISTORY_BLOCKS = 6_000_000;
	static final int FLAGS = Block.NOTIFY_LISTENERS | Block.FORCE_STATE | Block.SKIP_DROPS;

	private static MinecraftServer server;
	private static final Map<UUID, ToolSettings> settings = new HashMap<>();
	private static final Map<UUID, Deque<Edit>> undo = new HashMap<>(), redo = new HashMap<>();
	private static final Map<UUID, Clip> clips = new HashMap<>();
	private static final Map<UUID, Long> lastStroke = new HashMap<>();
	private static final ArrayDeque<Job> jobs = new ArrayDeque<>();
	private static final java.util.Random rnd = new java.util.Random();

	// ================================================================== data

	/** One undoable change: every position touched with its old and new state. */
	static final class Edit {
		final String dim, label;
		final LongArrayList pos = new LongArrayList();
		final List<BlockState> before = new ArrayList<>(), after = new ArrayList<>();
		long time = System.currentTimeMillis();

		Edit(String dim, String label) { this.dim = dim; this.label = label; }

		void add(long p, BlockState b, BlockState a) { pos.add(p); before.add(b); after.add(a); }

		int size() { return pos.size(); }
	}

	record Clip(StructureTemplate template, BlockPos offset) {}

	interface Gen { boolean next(BlockPos.Mutable m); }

	interface Fn { BlockState apply(BlockPos pos, BlockState old); }

	static final class Job {
		final ServerWorld world;
		final UUID owner;
		final String dim, label;
		final Gen gen;
		final Fn fn;
		final Edit edit;
		final long total;
		final int kind; // 0 normal, 1 undo, 2 redo
		Runnable onDone;
		long visited = 0, lastChunk = Long.MIN_VALUE;
		boolean merge = false;
		Edit source;

		Job(ServerWorld world, UUID owner, String dim, String label, Gen gen, Fn fn, long total, int kind) {
			this.world = world; this.owner = owner; this.dim = dim; this.label = label; this.gen = gen; this.fn = fn; this.total = total; this.kind = kind;
			this.edit = new Edit(dim, label);
		}
	}

	static Gen box(BlockBox b) {
		return new Gen() {
			int x = b.getMinX(), y = b.getMinY(), z = b.getMinZ();
			boolean done = false;

			@Override
			public boolean next(BlockPos.Mutable m) {
				if (done) return false;
				m.set(x, y, z);
				if (++x > b.getMaxX()) { x = b.getMinX(); if (++z > b.getMaxZ()) { z = b.getMinZ(); if (++y > b.getMaxY()) done = true; } }
				return true;
			}
		};
	}

	static Gen list(LongArrayList l, boolean reverse) {
		return new Gen() {
			int i = reverse ? l.size() - 1 : 0;

			@Override
			public boolean next(BlockPos.Mutable m) {
				if (reverse ? i < 0 : i >= l.size()) return false;
				m.set(BlockPos.fromLong(l.getLong(i)));
				i += reverse ? -1 : 1;
				return true;
			}
		};
	}

	/** Lays the ground in every chunk of a box before reading or changing it. */
	static void ensure(ServerWorld w, BlockBox b) {
		for (int x = b.getMinX() >> 4; x <= b.getMaxX() >> 4; x++)
			for (int z = b.getMinZ() >> 4; z <= b.getMaxZ() >> 4; z++) Dims.ensureFilled(w, x, z);
	}

	static long volume(BlockBox b) { return (long) b.getBlockCountX() * b.getBlockCountY() * b.getBlockCountZ(); }

	// ================================================================== patterns and masks

	/** Weighted random block choice. */
	public static final class Pattern {
		final BlockState[] states;
		final int[] cum;
		final int total;

		Pattern(BlockState[] s, int[] c, int t) { states = s; cum = c; total = t; }

		public BlockState pick() {
			if (states.length == 1) return states[0];
			int r = rnd.nextInt(total);
			for (int i = 0; i < cum.length; i++) if (r < cum[i]) return states[i];
			return states[states.length - 1];
		}
	}

	/** Builds a pattern, or returns null and puts the reason in err[0]. */
	public static Pattern pattern(List<ToolSettings.Entry> entries, String[] err) {
		List<BlockState> s = new ArrayList<>();
		List<Integer> c = new ArrayList<>();
		int t = 0;
		for (ToolSettings.Entry e : entries) {
			String id = e.block.contains("[") ? e.block.substring(0, e.block.indexOf('[')) : e.block;
			Identifier ident = Identifier.tryParse(id.trim());
			if (ident == null || !Registries.BLOCK.containsId(ident)) { err[0] = "Unknown block: " + e.block; return null; }
			s.add(Blocks2.read(e.block));
			t += Math.max(1, e.weight);
			c.add(t);
		}
		if (s.isEmpty()) { err[0] = "Choose at least one block."; return null; }
		int[] cum = new int[c.size()];
		for (int i = 0; i < cum.length; i++) cum[i] = c.get(i);
		return new Pattern(s.toArray(new BlockState[0]), cum, t);
	}

	public static final class Mask {
		final ToolSettings.MaskMode mode;
		final Set<Block> blocks = new HashSet<>();

		Mask(ToolSettings t) {
			mode = t.mask;
			for (String id : t.maskBlocks) {
				Identifier ident = Identifier.tryParse(id.contains("[") ? id.substring(0, id.indexOf('[')) : id);
				if (ident != null && Registries.BLOCK.containsId(ident)) blocks.add(Registries.BLOCK.get(ident));
			}
		}

		/** For "replace": ANY means everything that isn't air. */
		boolean replaceable(BlockState s) {
			return switch (mode) {
				case ANY -> !s.isAir();
				case ONLY -> blocks.contains(s.getBlock());
				case EXCEPT -> !s.isAir() && !blocks.contains(s.getBlock());
				case AIR -> s.isAir();
				case SOLID -> solid(s);
			};
		}

		/** For shapes and brushes with the mask switched on: ANY means everywhere. */
		boolean allows(BlockState s) { return mode == ToolSettings.MaskMode.ANY || replaceable(s); }
	}

	static boolean solid(BlockState s) {
		return !s.isAir() && s.getFluidState().isEmpty() && !s.isReplaceable() && !(s.getBlock() instanceof FluidBlock);
	}

	// ================================================================== lifecycle

	public static void start(MinecraftServer s) {
		server = s;
		settings.clear(); undo.clear(); redo.clear(); clips.clear(); jobs.clear(); lastStroke.clear();
	}

	public static void stop() {
		// finish whatever is still running so nothing is left half-built
		int guard = 0;
		while (!jobs.isEmpty() && guard++ < 10_000) runJobs(Integer.MAX_VALUE);
		for (UUID u : new ArrayList<>(settings.keySet())) saveSettings(u);
		jobs.clear();
		server = null;
	}

	public static void forget(UUID u) {
		saveSettings(u);
		settings.remove(u);
		lastStroke.remove(u);
	}

	private static Path dir() { return server.getSavePath(WorldSavePath.ROOT).resolve("worldsmith"); }

	public static ToolSettings settings(UUID u) {
		return settings.computeIfAbsent(u, k -> {
			try {
				Path f = dir().resolve("tools").resolve(u + ".json");
				if (Files.exists(f)) return ToolSettings.fromJson(Files.readString(f));
			} catch (Exception ignored) {}
			return new ToolSettings();
		});
	}

	public static void setSettings(UUID u, String json) {
		ToolSettings t = ToolSettings.fromJson(json);
		settings.put(u, t);
	}

	private static void saveSettings(UUID u) {
		ToolSettings t = settings.get(u);
		if (t == null || server == null) return;
		try {
			Path f = dir().resolve("tools").resolve(u + ".json");
			Files.createDirectories(f.getParent());
			Files.writeString(f, t.toJson());
		} catch (Exception e) { Worldsmith.LOGGER.warn("Could not save tool settings", e); }
	}

	public static boolean busy(UUID u) {
		for (Job j : jobs) if (j.owner.equals(u)) return true;
		return false;
	}

	// ================================================================== running

	public static void tick(MinecraftServer s) {
		if (!jobs.isEmpty()) runJobs(SET_BUDGET);
		if (s.getTicks() % 4 == 0) for (ServerPlayerEntity p : s.getPlayerManager().getPlayerList()) BrushPreview.draw(p);
	}

	/** Runs queued jobs until the budget is used. Public for the tests. */
	public static void runJobs(int budget) {
		int sets = 0, visits = 0;
		BlockPos.Mutable m = new BlockPos.Mutable();
		while (!jobs.isEmpty() && sets < budget && visits < (budget == Integer.MAX_VALUE ? Integer.MAX_VALUE : VISIT_BUDGET)) {
			Job j = jobs.peek();
			boolean more = true;
			while (sets < budget && visits < (budget == Integer.MAX_VALUE ? Integer.MAX_VALUE : VISIT_BUDGET)) {
				if (!j.gen.next(m)) { more = false; break; }
				visits++;
				j.visited++;
				if (j.world.isOutOfHeightLimit(m)) continue;
				long ck = net.minecraft.util.math.ChunkPos.toLong(m.getX() >> 4, m.getZ() >> 4);
				if (ck != j.lastChunk) { j.lastChunk = ck; Dims.ensureFilled(j.world, m.getX() >> 4, m.getZ() >> 4); }
				BlockState old = j.world.getBlockState(m);
				BlockState now = j.fn.apply(m, old);
				if (now == null || now == old) continue;
				j.world.setBlockState(m, now, FLAGS);
				j.edit.add(m.asLong(), old, now);
				sets++;
			}
			if (!more) {
				jobs.poll();
				finish(j);
			} else if (j.total > 200_000 && server != null && server.getTicks() % 20 == 0) {
				ServerPlayerEntity p = server.getPlayerManager().getPlayer(j.owner);
				if (p != null) p.sendMessage(Text.literal(j.label + "... " + Math.min(99, j.visited * 100 / Math.max(1, j.total)) + "%").formatted(Formatting.GRAY), true);
			}
		}
	}

	private static void finish(Job j) {
		Deque<Edit> u = undo.computeIfAbsent(j.owner, k -> new ArrayDeque<>()), r = redo.computeIfAbsent(j.owner, k -> new ArrayDeque<>());
		if (j.kind == 0) {
			if (j.edit.size() > 0) {
				Edit top = u.peekLast();
				if (j.merge && top != null && top.label.equals(j.label) && top.dim.equals(j.dim) && System.currentTimeMillis() - top.time < 1500) {
					for (int i = 0; i < j.edit.size(); i++) top.add(j.edit.pos.getLong(i), j.edit.before.get(i), j.edit.after.get(i));
					top.time = System.currentTimeMillis();
				} else push(u, j.edit);
				r.clear();
			}
		} else if (j.kind == 1) push(r, j.source);
		else push(u, j.source);
		if (j.onDone != null) j.onDone.run();
		ServerPlayerEntity p = server == null ? null : server.getPlayerManager().getPlayer(j.owner);
		if (p != null && !j.merge) {
			String what = j.kind == 1 ? "Undid " + j.label.toLowerCase(Locale.ROOT) : j.kind == 2 ? "Redid " + j.label.toLowerCase(Locale.ROOT) : j.label;
			p.sendMessage(Text.literal(what + ": " + String.format(Locale.ROOT, "%,d", j.edit.size()) + " blocks").formatted(Formatting.GOLD), true);
			ToolNet.sendState(p, false);
		}
	}

	private static void push(Deque<Edit> d, Edit e) {
		if (e.size() == 0) return;
		d.addLast(e);
		long total = 0;
		for (Edit x : d) total += x.size();
		while (d.size() > HISTORY || (total > HISTORY_BLOCKS && d.size() > 1)) total -= d.pollFirst().size();
	}

	private static Job queue(ServerPlayerEntity p, String label, Gen gen, Fn fn, long total) {
		ServerWorld w = p.getEntityWorld();
		DimSettings d = Dims.of(w);
		Job j = new Job(w, p.getUuid(), d == null ? "" : d.id, label, gen, fn, total, 0);
		jobs.add(j);
		return j;
	}

	/** Runs a precomputed plan (position -> state). */
	private static Job queuePlan(ServerPlayerEntity p, String label, LinkedHashMap<Long, BlockState> plan) {
		LongArrayList l = new LongArrayList(plan.keySet());
		return queue(p, label, list(l, false), (pos, old) -> plan.get(pos.asLong()), l.size());
	}

	// ================================================================== checks

	/** Null when the player may build here; otherwise why not. */
	static String where(ServerPlayerEntity p) {
		if (Dims.of(p.getEntityWorld()) == null) return "Build tools work inside Worldsmith dimensions.";
		return null;
	}

	static BlockBox selection(ServerPlayerEntity p, String[] err) {
		BlockBox b = Wand.box(p);
		if (b == null) err[0] = "Select a zone first: hold the wand, left-click one corner, right-click the other.";
		return b;
	}

	// ================================================================== selection operations

	/** Runs a named operation. Returns null on success or the reason it can't run. */
	public static String run(ServerPlayerEntity p, String op, String arg) {
		if (server == null) return "Not ready.";
		switch (op) {
			case "undo" -> { return undo(p); }
			case "redo" -> { return redo(p); }
			case "rotate" -> {
				ToolSettings t = settings(p.getUuid());
				t.rotation = (t.rotation + (arg.equals("left") ? 270 : 90)) % 360;
				return null;
			}
			case "flip_x" -> { settings(p.getUuid()).flipX ^= true; return null; }
			case "flip_z" -> { settings(p.getUuid()).flipZ ^= true; return null; }
			case "delete_schematic" -> { return deleteSchematic(arg); }
			case "give_wand", "give_brush" -> {
				var item = op.equals("give_wand") ? dev.defynex.worldsmith.fx.Content.WAND : dev.defynex.worldsmith.fx.Content.BRUSH;
				if (p.getInventory().contains(new net.minecraft.item.ItemStack(item))) return null;
				p.getInventory().insertStack(new net.minecraft.item.ItemStack(item));
				return null;
			}
			default -> {}
		}
		String why = where(p);
		if (why != null) return why;
		if (busy(p.getUuid()) && !op.equals("brush")) return "Still working on your last edit.";
		ToolSettings t = settings(p.getUuid());
		String[] err = new String[1];
		return switch (op) {
			case "fill", "replace", "walls", "outline", "overlay" -> {
				BlockBox b = selection(p, err);
				if (b == null) yield err[0];
				if (volume(b) > MAX_VOLUME) yield "That zone is too big (max " + String.format(Locale.ROOT, "%,d", MAX_VOLUME) + " blocks).";
				Pattern pat = pattern(t.pattern, err);
				if (pat == null) yield err[0];
				Mask mask = new Mask(t);
				switch (op) {
					case "fill" -> queue(p, "Fill", box(b), (pos, old) -> pat.pick(), volume(b));
					case "replace" -> queue(p, "Replace", box(b), (pos, old) -> mask.replaceable(old) ? pat.pick() : null, volume(b));
					case "walls" -> queue(p, "Walls", box(b), (pos, old) ->
							pos.getX() == b.getMinX() || pos.getX() == b.getMaxX() || pos.getZ() == b.getMinZ() || pos.getZ() == b.getMaxZ() ? pat.pick() : null, volume(b));
					case "outline" -> queue(p, "Outline", box(b), (pos, old) ->
							pos.getX() == b.getMinX() || pos.getX() == b.getMaxX() || pos.getZ() == b.getMinZ() || pos.getZ() == b.getMaxZ()
									|| pos.getY() == b.getMinY() || pos.getY() == b.getMaxY() ? pat.pick() : null, volume(b));
					default -> {
						LinkedHashMap<Long, BlockState> plan = new LinkedHashMap<>();
						ServerWorld w = p.getEntityWorld();
						ensure(w, b);
						BlockPos.Mutable m = new BlockPos.Mutable();
						for (int x = b.getMinX(); x <= b.getMaxX(); x++)
							for (int z = b.getMinZ(); z <= b.getMaxZ(); z++) {
								int top = top(w, x, z, b.getMinY(), b.getMaxY() - 1);
								if (top < b.getMinY()) continue;
								m.set(x, top + 1, z);
								if (w.getBlockState(m).isAir() || w.getBlockState(m).isReplaceable()) plan.put(m.asLong(), pat.pick());
							}
						queuePlan(p, "Overlay", plan);
					}
				}
				yield null;
			}
			case "clear" -> {
				BlockBox b = selection(p, err);
				if (b == null) yield err[0];
				if (volume(b) > MAX_VOLUME) yield "That zone is too big.";
				BlockState air = Blocks.AIR.getDefaultState();
				queue(p, "Clear", box(b), (pos, old) -> old.isAir() ? null : air, volume(b));
				yield null;
			}
			case "smooth" -> {
				BlockBox b = selection(p, err);
				if (b == null) yield err[0];
				if ((long) b.getBlockCountX() * b.getBlockCountZ() > 250_000) yield "That zone is too wide to smooth (max 500 x 500).";
				int iterations = t.passes;
				ensure(p.getEntityWorld(), b);
				queuePlan(p, "Smooth", Sculpt.smooth(p.getEntityWorld(), b.getMinX(), b.getMinZ(), b.getMaxX(), b.getMaxZ(), b.getMinY(), b.getMaxY(), iterations, null));
				yield null;
			}
			case "stack", "move" -> {
				BlockBox b = selection(p, err);
				if (b == null) yield err[0];
				Direction dir = lookDir(p);
				boolean stack = op.equals("stack");
				long vol = volume(b) * (stack ? t.stackCount : 2);
				if (vol > MAX_MOVE) yield "That's too many blocks to " + op + " (max " + String.format(Locale.ROOT, "%,d", MAX_MOVE) + ").";
				ServerWorld w = p.getEntityWorld();
				ensure(w, b);
				int step = stack ? (dir.getAxis() == Direction.Axis.X ? b.getBlockCountX() : dir.getAxis() == Direction.Axis.Y ? b.getBlockCountY() : b.getBlockCountZ()) : t.moveBy;
				LinkedHashMap<Long, BlockState> plan = new LinkedHashMap<>();
				BlockState air = Blocks.AIR.getDefaultState();
				List<long[]> src = new ArrayList<>();
				for (BlockPos bp : BlockPos.iterate(b.getMinX(), b.getMinY(), b.getMinZ(), b.getMaxX(), b.getMaxY(), b.getMaxZ())) {
					BlockState s = w.getBlockState(bp);
					src.add(new long[]{bp.asLong(), Block.getRawIdFromState(s)});
				}
				if (!stack) for (long[] e : src) plan.put(e[0], air);
				int copies = stack ? t.stackCount : 1;
				for (int k = 1; k <= copies; k++) {
					for (long[] e : src) {
						BlockState s = Block.getStateFromRawId((int) e[1]);
						if (!t.pasteAir && s.isAir()) continue;
						BlockPos to = BlockPos.fromLong(e[0]).offset(dir, step * k);
						plan.remove(to.asLong());
						plan.put(to.asLong(), s);
					}
				}
				Job j = queuePlan(p, stack ? "Stack" : "Move", plan);
				if (!stack) j.onDone = () -> Wand.shift(p, dir.getOffsetX() * step, dir.getOffsetY() * step, dir.getOffsetZ() * step);
				yield null;
			}
			case "shape" -> shape(p, t);
			case "brush" -> brush(p, null);
			case "copy", "cut" -> copy(p, op.equals("cut"));
			case "paste" -> paste(p);
			case "save_schematic" -> saveSchematic(p, arg.isEmpty() ? t.schematic : arg);
			case "load_schematic" -> loadSchematic(p, arg.isEmpty() ? t.schematic : arg);
			default -> "Unknown tool: " + op;
		};
	}

	static Direction lookDir(ServerPlayerEntity p) {
		if (p.getPitch() < -50) return Direction.UP;
		if (p.getPitch() > 50) return Direction.DOWN;
		return p.getHorizontalFacing();
	}

	/** Highest ground block in a column between yMin and yMax, or yMin - 1 if there is none. */
	static int top(ServerWorld w, int x, int z, int yMin, int yMax) {
		BlockPos.Mutable m = new BlockPos.Mutable(x, yMax, z);
		for (int y = yMax; y >= yMin; y--) {
			m.setY(y);
			if (solid(w.getBlockState(m))) return y;
		}
		return yMin - 1;
	}

	// ================================================================== shapes

	public static boolean inShape(ToolSettings.Shape s, int dx, int dy, int dz, int r, int h, int t, boolean hollow) {
		switch (s) {
			case SPHERE, DOME -> {
				if (s == ToolSettings.Shape.DOME && dy < 0) return false;
				double d = dx * dx + dy * dy + dz * dz, o = (r + 0.5) * (r + 0.5), i = Math.max(0, r + 0.5 - t);
				return d <= o && (!hollow || d > i * i);
			}
			case CUBE -> {
				int m = Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz)));
				return m <= r && (!hollow || m > r - t);
			}
			case CYLINDER -> {
				if (dy < 0 || dy >= h) return false;
				double d = dx * dx + dz * dz, o = (r + 0.5) * (r + 0.5), i = Math.max(0, r + 0.5 - t);
				return d <= o && (!hollow || d > i * i);
			}
			case CONE -> {
				if (dy < 0 || dy >= h) return false;
				double rr = (r + 0.5) * (1 - dy / (double) h), d = dx * dx + dz * dz, i = Math.max(0, rr - t);
				return d <= rr * rr && (!hollow || d > i * i);
			}
			case PYRAMID -> {
				if (dy < 0 || dy >= h) return false;
				int rr = (int) Math.round(r * (1 - dy / (double) h)), m = Math.max(Math.abs(dx), Math.abs(dz));
				return m <= rr && (!hollow || m > rr - t || dy == 0);
			}
			case TORUS -> {
				double q = Math.sqrt(dx * dx + dz * dz) - r, d = q * q + dy * dy, o = (t + 0.5) * (t + 0.5), i = Math.max(0, t - 0.5);
				return d <= o && (!hollow || d > i * i);
			}
		}
		return false;
	}

	/** The box a shape fills around its anchor. */
	public static BlockBox shapeBox(ToolSettings.Shape s, BlockPos a, int r, int h, int t) {
		return switch (s) {
			case SPHERE, CUBE -> new BlockBox(a.getX() - r, a.getY() - r, a.getZ() - r, a.getX() + r, a.getY() + r, a.getZ() + r);
			case DOME -> new BlockBox(a.getX() - r, a.getY(), a.getZ() - r, a.getX() + r, a.getY() + r, a.getZ() + r);
			case CYLINDER, CONE, PYRAMID -> new BlockBox(a.getX() - r, a.getY(), a.getZ() - r, a.getX() + r, a.getY() + h - 1, a.getZ() + r);
			case TORUS -> new BlockBox(a.getX() - r - t, a.getY() - t, a.getZ() - r - t, a.getX() + r + t, a.getY() + t, a.getZ() + r + t);
		};
	}

	static BlockHitResult aim(ServerPlayerEntity p, double range) {
		HitResult h = p.raycast(range, 0f, false);
		return h instanceof BlockHitResult b && h.getType() == HitResult.Type.BLOCK ? b : null;
	}

	private static String shape(ServerPlayerEntity p, ToolSettings t) {
		BlockPos anchor;
		if (t.atFeet) anchor = p.getBlockPos();
		else {
			BlockHitResult hit = aim(p, 192);
			if (hit == null) return "Look at a block (or switch on \"At my feet\").";
			anchor = hit.getBlockPos();
			if (t.shape == ToolSettings.Shape.CYLINDER || t.shape == ToolSettings.Shape.CONE || t.shape == ToolSettings.Shape.PYRAMID) anchor = anchor.up();
		}
		return placeShape(p, t, anchor);
	}

	/** Places the current shape with its anchor at a position. Public for the tests. */
	public static String placeShape(ServerPlayerEntity p, ToolSettings t, BlockPos anchor) {
		String[] err = new String[1];
		Pattern pat = pattern(t.pattern, err);
		if (pat == null) return err[0];
		Mask mask = new Mask(t);
		BlockBox b = shapeBox(t.shape, anchor, t.radius, t.height, t.thickness);
		if (volume(b) > MAX_VOLUME) return "That shape is too big.";
		ToolSettings.Shape s = t.shape;
		int r = t.radius, h = t.height, th = t.thickness, ax = anchor.getX(), ay = anchor.getY(), az = anchor.getZ();
		boolean hollow = t.hollow;
		queue(p, pretty(s.name()), box(b), (pos, old) ->
				inShape(s, pos.getX() - ax, pos.getY() - ay, pos.getZ() - az, r, h, th, hollow) && mask.allows(old) ? pat.pick() : null, volume(b));
		return null;
	}

	static String pretty(String n) { return n.charAt(0) + n.substring(1).toLowerCase(Locale.ROOT); }

	// ================================================================== brush

	/** Uses the brush where the player looks (or at a given block, for tests). */
	public static String brush(ServerPlayerEntity p, BlockPos at) {
		String why = where(p);
		if (why != null) return why;
		long now = server == null ? 0 : server.getTicks();
		Long last = lastStroke.get(p.getUuid());
		if (at == null && last != null && now - last < 3) return null;
		lastStroke.put(p.getUuid(), now);
		if (at == null) {
			BlockHitResult hit = aim(p, 192);
			if (hit == null) return null;
			at = hit.getBlockPos();
		}
		ToolSettings t = settings(p.getUuid());
		String[] err = new String[1];
		Pattern pat = pattern(t.pattern, err);
		if (pat == null) return err[0];
		Mask mask = new Mask(t);
		ServerWorld w = p.getEntityWorld();
		int r = t.brushSize;
		ensure(w, new BlockBox(at.getX() - r - 1, at.getY(), at.getZ() - r - 1, at.getX() + r + 1, at.getY(), at.getZ() + r + 1));
		ToolSettings.BrushMode mode = t.brushMode;
		Job j;
		switch (mode) {
			case SMOOTH, RAISE, LOWER, FLATTEN -> {
				LinkedHashMap<Long, BlockState> plan = Sculpt.brush(w, at, r, mode, t.brushShape);
				j = queuePlan(p, "Brush", plan);
			}
			default -> {
				BlockPos c = at;
				ToolSettings.BrushShape bs = t.brushShape;
				int disc = Math.max(0, r / 3);
				BlockBox b = bs == ToolSettings.BrushShape.CYLINDER
						? new BlockBox(c.getX() - r, c.getY() - disc, c.getZ() - r, c.getX() + r, c.getY() + disc, c.getZ() + r)
						: new BlockBox(c.getX() - r, c.getY() - r, c.getZ() - r, c.getX() + r, c.getY() + r, c.getZ() + r);
				boolean useMask = t.brushMask;
				int density = t.density;
				BlockState air = Blocks.AIR.getDefaultState();
				Fn fn = (pos, old) -> {
					int dx = pos.getX() - c.getX(), dy = pos.getY() - c.getY(), dz = pos.getZ() - c.getZ();
					boolean in = switch (bs) {
						case SPHERE -> dx * dx + dy * dy + dz * dz <= (r + 0.5) * (r + 0.5);
						case CUBE -> true;
						case CYLINDER -> dx * dx + dz * dz <= (r + 0.5) * (r + 0.5);
					};
					if (!in) return null;
					if (useMask && !mask.allows(old) && mode != ToolSettings.BrushMode.REPLACE) return null;
					return switch (mode) {
						case PLACE -> pat.pick();
						case ERASE -> old.isAir() ? null : air;
						case REPLACE -> mask.replaceable(old) ? pat.pick() : null;
						case PAINT -> solid(old) && exposed(w, pos) ? pat.pick() : null;
						case OVERLAY -> (old.isAir() || old.isReplaceable()) && solid(w.getBlockState(pos.down())) ? pat.pick() : null;
						case SCATTER -> (old.isAir() || old.isReplaceable()) && solid(w.getBlockState(pos.down())) && rnd.nextInt(100) < density ? pat.pick() : null;
						default -> null;
					};
				};
				j = queue(p, "Brush", box(b), fn, volume(b));
			}
		}
		j.merge = true;
		return null;
	}

	static boolean exposed(ServerWorld w, BlockPos pos) {
		for (Direction d : Direction.values()) {
			BlockState n = w.getBlockState(pos.offset(d));
			if (n.isAir() || n.isReplaceable() || !n.getFluidState().isEmpty()) return true;
		}
		return false;
	}

	// ================================================================== undo / redo

	public static String undo(ServerPlayerEntity p) {
		if (busy(p.getUuid())) return "Still working on your last edit.";
		Deque<Edit> u = undo.get(p.getUuid());
		if (u == null || u.isEmpty()) return "Nothing to undo.";
		Edit e = u.pollLast();
		return replay(p, e, 1);
	}

	public static String redo(ServerPlayerEntity p) {
		if (busy(p.getUuid())) return "Still working on your last edit.";
		Deque<Edit> r = redo.get(p.getUuid());
		if (r == null || r.isEmpty()) return "Nothing to redo.";
		Edit e = r.pollLast();
		return replay(p, e, 2);
	}

	private static String replay(ServerPlayerEntity p, Edit e, int kind) {
		ServerWorld w = Dims.world(e.dim);
		if (w == null) return "That dimension no longer exists.";
		boolean back = kind == 1;
		// the state each position should end up in: walking backwards, the earliest "before" wins
		LinkedHashMap<Long, BlockState> plan = new LinkedHashMap<>();
		if (back) for (int i = e.size() - 1; i >= 0; i--) plan.put(e.pos.getLong(i), e.before.get(i));
		else for (int i = 0; i < e.size(); i++) plan.put(e.pos.getLong(i), e.after.get(i));
		LongArrayList l = new LongArrayList(plan.keySet());
		Job j = new Job(w, p.getUuid(), e.dim, e.label, list(l, false), (pos, old) -> plan.get(pos.asLong()), l.size(), kind);
		j.source = e;
		jobs.add(j);
		return null;
	}

	public static int undoCount(UUID u) { Deque<Edit> d = undo.get(u); return d == null ? 0 : d.size(); }

	public static int redoCount(UUID u) { Deque<Edit> d = redo.get(u); return d == null ? 0 : d.size(); }

	public static String undoLabel(UUID u) { Deque<Edit> d = undo.get(u); return d == null || d.isEmpty() ? "" : d.peekLast().label; }

	// ================================================================== clipboard

	private static String copy(ServerPlayerEntity p, boolean cut) {
		String[] err = new String[1];
		BlockBox b = selection(p, err);
		if (b == null) return err[0];
		if (volume(b) > MAX_CLIP) return "That zone is too big to copy (max " + String.format(Locale.ROOT, "%,d", MAX_CLIP) + " blocks).";
		ServerWorld w = p.getEntityWorld();
		ensure(w, b);
		StructureTemplate tpl = new StructureTemplate();
		BlockPos min = new BlockPos(b.getMinX(), b.getMinY(), b.getMinZ());
		tpl.saveFromWorld(w, min, new Vec3i(b.getBlockCountX(), b.getBlockCountY(), b.getBlockCountZ()), false, List.of(Blocks.STRUCTURE_VOID));
		clips.put(p.getUuid(), new Clip(tpl, min.subtract(p.getBlockPos())));
		if (cut) {
			BlockState air = Blocks.AIR.getDefaultState();
			queue(p, "Cut", box(b), (pos, old) -> old.isAir() ? null : air, volume(b));
		} else p.sendMessage(Text.literal("Copied " + String.format(Locale.ROOT, "%,d", volume(b)) + " blocks. Stand where you want it and press Paste.").formatted(Formatting.GOLD), true);
		return null;
	}

	public static Vec3i clipSize(UUID u) {
		Clip c = clips.get(u);
		return c == null ? null : c.template().getSize();
	}

	private static String paste(ServerPlayerEntity p) {
		Clip c = clips.get(p.getUuid());
		if (c == null) return "Copy something first.";
		ToolSettings t = settings(p.getUuid());
		ServerWorld w = p.getEntityWorld();
		BlockRotation rot = switch (t.rotation) { case 90 -> BlockRotation.CLOCKWISE_90; case 180 -> BlockRotation.CLOCKWISE_180; case 270 -> BlockRotation.COUNTERCLOCKWISE_90; default -> BlockRotation.NONE; };
		BlockMirror mir = t.flipX && t.flipZ ? BlockMirror.NONE : t.flipX ? BlockMirror.FRONT_BACK : t.flipZ ? BlockMirror.LEFT_RIGHT : BlockMirror.NONE;
		if (t.flipX && t.flipZ) rot = rot.rotate(BlockRotation.CLOCKWISE_180);
		BlockPos pivot = BlockPos.ORIGIN.subtract(c.offset());
		BlockPos pos = p.getBlockPos().add(c.offset());
		StructurePlacementData pd = new StructurePlacementData().setRotation(rot).setMirror(mir).setIgnoreEntities(true).setPosition(pivot);
		if (!t.pasteAir) pd.addProcessor(BlockIgnoreStructureProcessor.IGNORE_AIR);
		BlockBox b = c.template().calculateBoundingBox(pd, pos);
		ensure(w, b);
		DimSettings d = Dims.of(w);
		Edit e = new Edit(d == null ? "" : d.id, "Paste");
		LongArrayList l = new LongArrayList();
		List<BlockState> before = new ArrayList<>();
		for (BlockPos bp : BlockPos.iterate(b.getMinX(), b.getMinY(), b.getMinZ(), b.getMaxX(), b.getMaxY(), b.getMaxZ())) {
			if (w.isOutOfHeightLimit(bp)) continue;
			l.add(bp.asLong());
			before.add(w.getBlockState(bp));
		}
		c.template().place(w, pos, pivot, pd, Random.create(), Block.NOTIFY_LISTENERS);
		BlockPos.Mutable m = new BlockPos.Mutable();
		for (int i = 0; i < l.size(); i++) {
			m.set(l.getLong(i));
			BlockState now = w.getBlockState(m);
			if (now != before.get(i)) e.add(l.getLong(i), before.get(i), now);
		}
		push(undo.computeIfAbsent(p.getUuid(), k -> new ArrayDeque<>()), e);
		redo.computeIfAbsent(p.getUuid(), k -> new ArrayDeque<>()).clear();
		p.sendMessage(Text.literal("Pasted: " + String.format(Locale.ROOT, "%,d", e.size()) + " blocks").formatted(Formatting.GOLD), true);
		return null;
	}

	// ================================================================== schematics

	static Path schemDir() { return dir().resolve("schematics"); }

	public static List<String> schematics() {
		List<String> out = new ArrayList<>();
		if (server == null) return out;
		try (var s = Files.list(schemDir())) {
			s.forEach(f -> { String n = f.getFileName().toString(); if (n.endsWith(".nbt")) out.add(n.substring(0, n.length() - 4)); });
		} catch (Exception ignored) {}
		Collections.sort(out);
		return out;
	}

	private static String saveSchematic(ServerPlayerEntity p, String name) {
		String n = ToolSettings.cleanName(name);
		if (n.isEmpty()) return "Give it a name first.";
		Clip c = clips.get(p.getUuid());
		if (c == null) return "Copy something first, then save it.";
		try {
			NbtCompound nbt = c.template().writeNbt(new NbtCompound());
			nbt.putInt("worldsmith_ox", c.offset().getX());
			nbt.putInt("worldsmith_oy", c.offset().getY());
			nbt.putInt("worldsmith_oz", c.offset().getZ());
			Files.createDirectories(schemDir());
			NbtIo.writeCompressed(nbt, schemDir().resolve(n + ".nbt"));
		} catch (Exception e) {
			Worldsmith.LOGGER.warn("Could not save schematic", e);
			return "Could not save: " + e.getMessage();
		}
		p.sendMessage(Text.literal("Saved \"" + n + "\"").formatted(Formatting.GOLD), true);
		return null;
	}

	private static String loadSchematic(ServerPlayerEntity p, String name) {
		String n = ToolSettings.cleanName(name);
		Path f = schemDir().resolve(n + ".nbt");
		if (n.isEmpty() || !Files.exists(f)) return "No saved build called \"" + n + "\".";
		try {
			NbtCompound nbt = NbtIo.readCompressed(f, NbtSizeTracker.ofUnlimitedBytes());
			StructureTemplate tpl = new StructureTemplate();
			tpl.readNbt(Registries.BLOCK, nbt);
			Vec3i size = tpl.getSize();
			BlockPos off = nbt.contains("worldsmith_ox")
					? new BlockPos(nbt.getInt("worldsmith_ox", 0), nbt.getInt("worldsmith_oy", 0), nbt.getInt("worldsmith_oz", 0))
					: new BlockPos(-size.getX() / 2, 0, -size.getZ() / 2);
			clips.put(p.getUuid(), new Clip(tpl, off));
		} catch (Exception e) {
			Worldsmith.LOGGER.warn("Could not load schematic", e);
			return "Could not load: " + e.getMessage();
		}
		p.sendMessage(Text.literal("Loaded \"" + n + "\" into your clipboard. Press Paste to place it.").formatted(Formatting.GOLD), true);
		return null;
	}

	private static String deleteSchematic(String name) {
		String n = ToolSettings.cleanName(name);
		try {
			if (!Files.deleteIfExists(schemDir().resolve(n + ".nbt"))) return "No saved build called \"" + n + "\".";
		} catch (Exception e) { return "Could not delete: " + e.getMessage(); }
		return null;
	}

	// ================================================================== state for the screen

	public static String state(ServerPlayerEntity p) {
		JsonObject o = new JsonObject();
		o.addProperty("settings", settings(p.getUuid()).toJson());
		DimSettings d = Dims.of(p.getEntityWorld());
		o.addProperty("dim", d == null ? "" : d.name);
		BlockBox b = Wand.box(p);
		if (b != null) {
			o.addProperty("sx", b.getBlockCountX()); o.addProperty("sy", b.getBlockCountY()); o.addProperty("sz", b.getBlockCountZ());
		}
		Vec3i c = clipSize(p.getUuid());
		if (c != null) { o.addProperty("cx", c.getX()); o.addProperty("cy", c.getY()); o.addProperty("cz", c.getZ()); }
		o.addProperty("undo", undoCount(p.getUuid()));
		o.addProperty("undoLabel", undoLabel(p.getUuid()));
		o.addProperty("redo", redoCount(p.getUuid()));
		o.addProperty("busy", busy(p.getUuid()));
		JsonArray a = new JsonArray();
		for (String s : schematics()) a.add(s);
		o.add("schematics", a);
		return o.toString();
	}
}
