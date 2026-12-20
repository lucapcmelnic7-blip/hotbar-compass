package dev.defynex.purgatory.gen;

import dev.defynex.purgatory.Notes;
import dev.defynex.purgatory.Purgatory;
import dev.defynex.purgatory.Sector;
import dev.defynex.purgatory.gen.terrain.HollowTerrain;
import dev.defynex.purgatory.gen.terrain.LakeTerrain;
import dev.defynex.purgatory.gen.terrain.LavaTerrain;
import dev.defynex.purgatory.gen.terrain.SkyTerrain;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.state.property.Properties;
import net.minecraft.structure.StructurePlacementData;
import net.minecraft.structure.StructureTemplate;
import net.minecraft.structure.StructureTemplateManager;
import net.minecraft.structure.processor.BlockIgnoreStructureProcessor;
import net.minecraft.util.BlockMirror;
import net.minecraft.util.BlockRotation;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3i;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.Heightmap;
import net.minecraft.world.StructureWorldAccess;
import net.minecraft.world.chunk.Chunk;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The hand-made builds (data/purgatory/structure) scattered over each sector: each sector has layers of
 * sites on a grid, every site picks a build, a turn and a mirror from the seed, so the same world always
 * gets the same builds in the same places. A build is placed one chunk at a time, clipped to that chunk.
 */
public final class Builds {
	private Builds() {}

	/** How a build sits: on the ground, on the cave floor, on the water, hanging from the land above, rising from the lava. */
	enum Seat { GROUND, CAVE, WATER, HANG, LAVA }

	record Piece(String id, int weight, int sink) {}

	record Layer(int cell, double chance, Seat seat, List<Piece> pieces) {
		Layer(int cell, double chance, Seat seat, Piece... p) { this(cell, chance, seat, List.of(p)); }
	}

	private static Piece p(String id, int weight, int sink) { return new Piece(id, weight, sink); }

	private static List<Piece> figures() {
		List<Piece> l = new ArrayList<>();
		for (int i = 0; i < 36; i++) l.add(p(String.format("ash/figure_%02d", i), 1, 1));
		return l;
	}

	private static final Map<Sector, List<Layer>> LAYERS = Map.of(
			Sector.LAKE, List.of(
					new Layer(260, 0.4, Seat.WATER, p("lake/wreck_0", 2, 4), p("lake/wreck_1", 3, 5), p("lake/wreck_2", 3, 6), p("lake/pier0", 2, 8), p("lake/pier1", 2, 8)),
					new Layer(560, 0.6, Seat.WATER, p("lake/ferryman0", 2, 7), p("lake/ferryman1", 2, 7), p("lake/ferryman2", 2, 7),
							p("lake/drowned_tower0", 2, 6), p("lake/drowned_tower1", 2, 6), p("lake/drowned_tower2", 2, 6))),
			Sector.MOUNTAIN, List.of(new Layer(300, 0.55, Seat.GROUND, p("ridge/outpost", 2, 12), p("ridge/outpost_ruin", 2, 12),
					p("ridge/monastery0", 2, 10), p("ridge/monastery1", 2, 10), p("ridge/monastery2", 2, 10),
					p("ridge/giant_sword0", 2, 14), p("ridge/giant_sword1", 2, 14), p("ridge/giant_sword2", 1, 6))),
			Sector.FOREST, List.of(
					new Layer(230, 0.45, Seat.GROUND, p("forest/frozen_fountain", 2, 1), p("forest/frozen_fountain_ruin", 2, 1),
							p("forest/ice_portal", 2, 1), p("forest/dark_house", 2, 1), p("forest/dark_house_ruin", 2, 1),
							p("forest/grimspire_gate", 2, 1), p("forest/chapel0", 2, 1), p("forest/chapel1", 2, 1)),
					new Layer(560, 0.6, Seat.GROUND, p("forest/iceologer_spire", 2, 2), p("forest/magic_towers", 1, 16),
							p("forest/cathedral0", 2, 1), p("forest/cathedral1", 2, 1), p("forest/cathedral2", 2, 1))),
			Sector.HOLLOW, List.of(new Layer(170, 0.45, Seat.CAVE, p("hollow/rib_gate", 2, 2), p("hollow/giant_hand", 2, 2),
					p("hollow/chained_head", 1, 4), p("hollow/monolith_ring", 2, 1))),
			Sector.CAVES, List.of(
					new Layer(150, 0.45, Seat.CAVE, p("caves/miner_camp0", 2, 1), p("caves/miner_camp1", 2, 1), p("caves/miner_camp2", 2, 1),
							p("caves/mine_gallery0", 2, 1), p("caves/mine_gallery1", 2, 1)),
					new Layer(420, 0.55, Seat.CAVE, p("caves/monolith_ring", 2, 1), p("caves/chained_head", 1, 4))),
			Sector.ASH, List.of(
					new Layer(90, 0.3, Seat.GROUND, figures()),
					new Layer(250, 0.5, Seat.GROUND, List.of(p("ash/archway_large", 2, 2), p("ash/archway_large_ruin", 2, 2),
							p("ash/archway_medium", 2, 2), p("ash/archway_medium_ruin", 2, 2), p("ash/archway_small", 2, 2),
							p("ash/archway_small_ruin", 2, 2), p("ash/buried_skull", 2, 3), p("ash/giant_hand", 2, 2), p("ash/rib_gate", 2, 2),
							p("ash/obelisk0", 2, 1), p("ash/obelisk1", 2, 1), p("ash/obelisk2", 2, 1), p("ash/obelisk_broken0", 2, 1), p("ash/obelisk_broken1", 2, 1),
							p("ash/giant_sword0", 1, 12), p("ash/giant_sword1", 1, 12), p("ash/giant_sword2", 1, 5))),
					new Layer(620, 0.65, Seat.GROUND, p("ash/dragon_skeleton", 2, 4), p("ash/bone_colossus", 2, 5), p("ash/veiled_watcher", 2, 1), p("ash/ziggurat", 2, 7))),
			Sector.SKY, List.of(new Layer(250, 0.45, Seat.HANG, p("sky/house_hanging", 2, 1), p("sky/gate_hanging", 2, 1),
					p("sky/chapel_hanging0", 2, 1), p("sky/chapel_hanging1", 2, 1), p("sky/monastery_hanging0", 2, 12), p("sky/monastery_hanging1", 2, 12))),
			Sector.LAVA, List.of(new Layer(LavaTerrain.POOL_CELL, 1.0, Seat.LAVA, p("lava/bone_dragon", 2, 6), p("lava/rib_gate", 2, 8), p("lava/great_gate", 3, 6), p("lava/throne", 3, 4)))
	);

	/** The biggest build is about 260 long: sites this far from a chunk can still reach into it. */
	private static final int REACH = 270;

	/** One build in the world. */
	record Site(Identifier id, BlockPos pos, BlockPos pivot, BlockRotation rot, BlockMirror mirror, BlockBox box, int base, boolean temple, boolean landmark) {}

	private static final Map<Long, Optional<Site>> SITES = new ConcurrentHashMap<>();
	private static final Map<Identifier, Optional<StructureTemplate>> TEMPLATES = new ConcurrentHashMap<>();

	private static Optional<StructureTemplate> template(StructureTemplateManager m, Identifier id) {
		return TEMPLATES.computeIfAbsent(id, k -> {
			Optional<StructureTemplate> t = m.getTemplate(k);
			if (t.isEmpty()) Purgatory.LOGGER.warn("Purgatory: missing build {}", k);
			return t;
		});
	}

	/** Called after the vanilla features: places every build that reaches into this chunk. */
	public static void place(StructureWorldAccess world, Chunk chunk, SectorGenerator gen) {
		var lists = LAYERS.get(gen.sector);
		StructureTemplateManager m = world.toServerWorld().getStructureTemplateManager();
		ChunkPos cp = chunk.getPos();
		BlockBox cbox = new BlockBox(cp.getStartX(), 0, cp.getStartZ(), cp.getEndX(), 255, cp.getEndZ());
		List<Site> here = new ArrayList<>();
		if (lists != null) for (int li = 0; li < lists.size(); li++) {
			Layer layer = lists.get(li);
			int c0x = Math.floorDiv(cp.getStartX() - REACH, layer.cell), c1x = Math.floorDiv(cp.getEndX() + REACH, layer.cell);
			int c0z = Math.floorDiv(cp.getStartZ() - REACH, layer.cell), c1z = Math.floorDiv(cp.getEndZ() + REACH, layer.cell);
			for (int cx = c0x; cx <= c1x; cx++) for (int cz = c0z; cz <= c1z; cz++) {
				long key = ((long) gen.sector.ordinal() << 60) ^ ((long) li << 56) ^ (((long) cx & 0xFFFFFFFL) << 28) ^ ((long) cz & 0xFFFFFFFL);
				final int fli = li, fcx = cx, fcz = cz;
				Optional<Site> s = SITES.computeIfAbsent(key, k -> Optional.ofNullable(site(m, gen, layer, fli, fcx, fcz)));
				if (s.isPresent() && s.get().box.intersects(cbox)) here.add(s.get());
			}
		}
		{
			Optional<Site> lm = SITES.computeIfAbsent((14L << 60) | gen.sector.ordinal(), k -> Optional.ofNullable(landmark(m, gen)));
			if (lm.isPresent() && lm.get().box.intersects(cbox)) here.add(lm.get());
		}
		if (gen.sector == Sector.LAVA) {
			for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
				int cx = Math.floorDiv(cp.getStartX(), Exits.CELL) + dx, cz = Math.floorDiv(cp.getStartZ(), Exits.CELL) + dz;
				long key = (15L << 60) ^ (((long) cx & 0xFFFFFFFL) << 28) ^ ((long) cz & 0xFFFFFFFL);
				final int fcx = cx, fcz = cz;
				Optional<Site> s = SITES.computeIfAbsent(key, k -> Optional.ofNullable(temple(m, gen, fcx, fcz)));
				if (s.isPresent() && s.get().box.intersects(cbox)) here.add(s.get());
			}
		}
		if (SITES.size() > 50_000) SITES.clear();
		for (Site s : here) {
			Optional<StructureTemplate> t = template(m, s.id);
			if (t.isEmpty()) continue;
			StructurePlacementData data = new StructurePlacementData().setRotation(s.rot).setMirror(s.mirror).setPosition(s.pivot)
					.setBoundingBox(cbox).setIgnoreEntities(true).addProcessor(BlockIgnoreStructureProcessor.IGNORE_STRUCTURE_BLOCKS);
			t.get().place(world, s.pos, s.pivot, data, Random.create(s.pos.asLong()), 2);
			after(world, gen, s, cbox);
		}
	}

	private static long mix(long seed, int a, int b, int c) {
		long h = seed * 0x9E3779B97F4A7C15L + a * 0xBF58476D1CE4E5B9L + b * 0x94D049BB133111EBL + c * 0x2545F4914F6CDD1DL;
		h ^= h >>> 31; h *= 0x7FB5D329728EA185L; h ^= h >>> 27; h *= 0x81DADEF4BC2DD44DL; h ^= h >>> 33;
		return h;
	}

	private static Site site(StructureTemplateManager m, SectorGenerator gen, Layer layer, int li, int cx, int cz) {
		long h = mix(gen.seed, cx, cz, 31 + li * 7 + gen.sector.ordinal() * 101);
		java.util.Random r = new java.util.Random(h);
		if (r.nextDouble() > layer.chance) return null;
		int total = layer.pieces.stream().mapToInt(Piece::weight).sum();
		int pick = r.nextInt(total);
		Piece piece = layer.pieces.get(0);
		for (Piece pc : layer.pieces) { if ((pick -= pc.weight) < 0) { piece = pc; break; } }
		Identifier id = Identifier.of(Purgatory.MOD_ID, piece.id);
		Optional<StructureTemplate> t = template(m, id);
		if (t.isEmpty()) return null;
		Vec3i size = t.get().getSize();
		BlockRotation rot = BlockRotation.values()[r.nextInt(4)];
		BlockMirror mir = r.nextBoolean() ? BlockMirror.NONE : BlockMirror.FRONT_BACK;
		BlockPos pivot = new BlockPos(size.getX() / 2, 0, size.getZ() / 2);
		int margin = Math.min(layer.cell / 2 - 1, 6);
		int x = cx * layer.cell + margin + r.nextInt(Math.max(1, layer.cell - 2 * margin));
		int z = cz * layer.cell + margin + r.nextInt(Math.max(1, layer.cell - 2 * margin));
		double radius = Math.hypot(size.getX(), size.getZ()) / 2;
		if (layer.seat == Seat.LAVA) {
			// the Spread's builds rise from the open pools kept free of rock
			double[] pool = LavaTerrain.pool(gen.seed, cx, cz);
			if (pool == null) return null;
			x = (int) pool[0]; z = (int) pool[1];
		}
		if (!clear(gen, x, z, radius)) return null;
		Integer base = base(gen, layer.seat, piece, x, z, size, radius);
		if (base == null) return null;
		int top = layer.seat == Seat.HANG ? base : base + size.getY();
		if (top > 254 || base < 2) return null;
		int y = layer.seat == Seat.HANG ? base - size.getY() + 1 : base;
		BlockPos pos = new BlockPos(x - pivot.getX(), y, z - pivot.getZ());
		StructurePlacementData d = new StructurePlacementData().setRotation(rot).setMirror(mir).setPosition(pivot);
		BlockBox box = t.get().calculateBoundingBox(d, pos);
		if (layer.seat == Seat.LAVA && rockIn(gen.seed, box)) return null;
		return new Site(id, pos, pivot, rot, mir, box, y, false, false);
	}

	/** Builds keep away from the way in, every way out and the Author's note. */
	private static boolean clear(SectorGenerator gen, int x, int z, double radius) {
		if (Terrain.dist(x, z, Exits.ARRIVE_X, Exits.ARRIVE_Z) < radius + 30) return false;
		double[] e = Exits.nearest(gen.seed, x, z);
		double keep = gen.sector == Sector.LAVA ? LavaTerrain.SHRINE + 14 : 26;
		if (e != null && Terrain.dist(x, z, e[0], e[1]) < radius + keep) return false;
		int[] n = Notes.pos(gen.sector, gen.seed);
		return Terrain.dist(x, z, n[0], n[1]) >= radius + 12;
	}

	/** The y the build's bottom goes at, or null if this spot can't hold it. */
	private static Integer base(SectorGenerator gen, Seat seat, Piece piece, int x, int z, Vec3i size, double radius) {
		int rr = (int) Math.max(2, radius * 0.62);
		int[][] pts = {{0, 0}, {rr, 0}, {-rr, 0}, {0, rr}, {0, -rr}, {rr, rr}, {-rr, -rr}, {rr, -rr}, {-rr, rr}};
		switch (seat) {
			case GROUND -> {
				int lo = 999, hi = -1;
				for (int[] q : pts) {
					int g = gen.ground(x + q[0], z + q[1]);
					if (g <= 1) return null; // the Ridge's abyss
					lo = Math.min(lo, g); hi = Math.max(hi, g);
				}
				if (gen.sector == Sector.MOUNTAIN) {
					// the Ridge is all crests: the outpost brings its own crag, set on the middle and carried down to the slopes
					if (hi - lo > 34) return null;
					return gen.ground(x, z) - piece.sink;
				}
				if (hi - lo > Math.max(7, radius * 0.22) + piece.sink) return null;
				return lo - piece.sink;
			}
			case CAVE -> {
				int f = gen.caveFloor(x, z);
				if (f < 0) return null;
				for (int[] q : pts) if (gen.caveFloor(x + q[0] / 2, z + q[1] / 2) < 0) return null;
				return f - piece.sink;
			}
			case WATER -> {
				int f = LakeTerrain.floor(gen.seed, x, z);
				return Math.max(f, LakeTerrain.WATER - piece.sink);
			}
			case HANG -> {
				int u = gen.underside(x, z);
				if (u < 0) return null;
				for (int[] q : pts) {
					int qx = x + q[0] / 2, qz = z + q[1] / 2;
					if (SkyTerrain.hole(gen.seed, qx, qz) || SkyTerrain.spike(gen.seed, qx, qz) > 3) return null;
				}
				return u + piece.sink;
			}
			case LAVA -> { return LavaTerrain.LAVA - piece.sink; }
		}
		return null;
	}

	private static boolean rockIn(long seed, BlockBox b) {
		for (int x = b.getMinX(); x <= b.getMaxX(); x += 2)
			for (int z = b.getMinZ(); z <= b.getMaxZ(); z += 2)
				if (LavaTerrain.rockAt(seed, x, z) != LavaTerrain.NONE || LavaTerrain.inShrine(seed, x, z)) return true;
		return false;
	}

	// ------------------------------------------------------------------ the Spread's temple around the altar

	/** Where the altar sits inside the temple file (on its raised dais of glowing glass). */
	private static final BlockPos TEMPLE_ALTAR = new BlockPos(16, 4, 10);

	private static Site temple(StructureTemplateManager m, SectorGenerator gen, int cx, int cz) {
		double[] e = Exits.inCell(gen.seed, cx, cz);
		if (e == null) return null;
		Identifier id = Identifier.of(Purgatory.MOD_ID, "lava/temple");
		Optional<StructureTemplate> t = template(m, id);
		if (t.isEmpty()) return null;
		int ex = (int) Math.floor(e[0]), ez = (int) Math.floor(e[1]);
		BlockRotation rot = BlockRotation.values()[(int) Math.floorMod(mix(gen.seed, cx, cz, 9), 4)];
		BlockPos pivot = new BlockPos(TEMPLE_ALTAR.getX(), 0, TEMPLE_ALTAR.getZ());
		BlockPos pos = new BlockPos(ex - pivot.getX(), LavaTerrain.ALTAR_Y - TEMPLE_ALTAR.getY(), ez - pivot.getZ());
		StructurePlacementData d = new StructurePlacementData().setRotation(rot).setPosition(pivot);
		return new Site(id, pos, pivot, rot, BlockMirror.NONE, t.get().calculateBoundingBox(d, pos), pos.getY(), true, false);
	}

	// ------------------------------------------------------------------ after a build is placed

	private static void after(StructureWorldAccess w, SectorGenerator gen, Site s, BlockBox cbox) {
		int x0 = Math.max(s.box.getMinX(), cbox.getMinX()), x1 = Math.min(s.box.getMaxX(), cbox.getMaxX());
		int z0 = Math.max(s.box.getMinZ(), cbox.getMinZ()), z1 = Math.min(s.box.getMaxZ(), cbox.getMaxZ());
		BlockPos.Mutable p = new BlockPos.Mutable();
		BlockState water = Blocks.WATER.getDefaultState();
		for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
			switch (gen.sector) {
				// a wreck lies in the lake: whatever is open inside it below the surface is flooded
				case LAKE -> {
					for (int y = s.box.getMinY(); y <= Math.min(LakeTerrain.WATER, s.box.getMaxY()); y++)
						if (w.getBlockState(p.set(x, y, z)).isAir()) w.setBlockState(p, water, 2);
				}
				// builds on uneven ground: their bottom row is carried down to the ground, so nothing floats
				case ASH, FOREST, MOUNTAIN, HOLLOW, CAVES -> foundation(w, gen, s, x, z, p);
				default -> {}
			}
		}
		if (s.temple) templeAltar(w, gen, s, cbox);
		if (s.landmark && gen.sector == Sector.FOREST) clearing(w, s, cbox);
	}

	/** The trees round the Wood's landmark are cleared, so it stands in the open and can be seen from the arrival. */
	private static void clearing(StructureWorldAccess w, Site s, BlockBox cbox) {
		BlockBox inner = s.box.expand(-16);
		BlockPos.Mutable p = new BlockPos.Mutable();
		for (int x = Math.max(s.box.getMinX(), cbox.getMinX()); x <= Math.min(s.box.getMaxX(), cbox.getMaxX()); x++)
			for (int z = Math.max(s.box.getMinZ(), cbox.getMinZ()); z <= Math.min(s.box.getMaxZ(), cbox.getMaxZ()); z++) {
				// a soft edge: the clearing's rim is ragged
				int dx = Math.max(0, Math.max(inner.getMinX() - x, x - inner.getMaxX())), dz = Math.max(0, Math.max(inner.getMinZ() - z, z - inner.getMaxZ()));
				double d = Math.hypot(dx, dz);
				if (d > 9 + Math.floorMod(x * 31 + z * 17, 7)) continue;
				for (int y = 255; y > 40; y--) {
					BlockState st = w.getBlockState(p.set(x, y, z));
					if (st.isIn(net.minecraft.registry.tag.BlockTags.LOGS) || st.isIn(net.minecraft.registry.tag.BlockTags.LEAVES)
							|| (st.isOf(Blocks.SNOW) && (w.getBlockState(p.down()).isIn(net.minecraft.registry.tag.BlockTags.LEAVES) || w.getBlockState(p.down()).isIn(net.minecraft.registry.tag.BlockTags.LOGS))))
						if (!(inner.contains(p) && st.isIn(net.minecraft.registry.tag.BlockTags.LOGS) && false)) w.setBlockState(p, Blocks.AIR.getDefaultState(), 2);
				}
			}
	}

	private static void foundation(StructureWorldAccess w, SectorGenerator gen, Site s, int x, int z, BlockPos.Mutable p) {
		int g = gen.sector == Sector.HOLLOW || gen.sector == Sector.CAVES ? s.base - 8 : w.getTopY(Heightmap.Type.OCEAN_FLOOR_WG, x, z) - 1;
		int yb = -1;
		BlockState bottom = null;
		for (int y = s.base; y <= s.base + 3; y++) {
			BlockState st = w.getBlockState(p.set(x, y, z));
			if (!st.isAir() && st.isFullCube(w, p)) { yb = y; bottom = st; break; }
		}
		if (bottom == null) return;
		if (bottom.hasBlockEntity()) return;
		for (int y = yb - 1; y > g && y > yb - (gen.sector == Sector.MOUNTAIN ? 40 : 24); y--) {
			BlockState st = w.getBlockState(p.set(x, y, z));
			if (!st.isAir() && !st.isReplaceable() && st.getFluidState().isEmpty()) break;
			w.setBlockState(p, bottom, 2);
		}
	}

	/** The altar on the dais, a light over it, candles round it, and a hole in the roof so the ray comes down. */
	private static void templeAltar(StructureWorldAccess w, SectorGenerator gen, Site s, BlockBox cbox) {
		int ax = s.pos.getX() + s.pivot.getX(), az = s.pos.getZ() + s.pivot.getZ();
		int ay = LavaTerrain.ALTAR_Y;
		BlockPos.Mutable p = new BlockPos.Mutable();
		for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
			int x = ax + dx, z = az + dz;
			if (!cbox.contains(p.set(x, ay, z))) continue;
			if (dx == 0 && dz == 0) {
				w.setBlockState(p.set(x, ay, z), Blocks.CHISELED_POLISHED_BLACKSTONE.getDefaultState(), 2);
				w.setBlockState(p.set(x, ay + 1, z), Blocks.AIR.getDefaultState(), 2);
				w.setBlockState(p.set(x, ay + 2, z), Blocks.AIR.getDefaultState(), 2);
				w.setBlockState(p.set(x, ay + 3, z), Blocks.LIGHT.getDefaultState().with(Properties.LEVEL_15, 11), 2);
			} else if (Math.abs(dx) == 1 && Math.abs(dz) == 1) {
				w.setBlockState(p.set(x, ay, z), Blocks.BLACK_CANDLE.getDefaultState()
						.with(net.minecraft.block.CandleBlock.CANDLES, 1 + Math.floorMod(x * 7 + z * 3, 3)).with(net.minecraft.block.CandleBlock.LIT, true), 2);
			}
			// the oculus: open the roof above the altar
			if (Math.abs(dx) + Math.abs(dz) <= 3)
				for (int y = ay + 9; y <= s.box.getMaxY(); y++) w.setBlockState(p.set(x, y, z), Blocks.AIR.getDefaultState(), 2);
		}
	}

	// ------------------------------------------------------------------ the first thing you see

	/** One great build within sight of each sector's arrival, its face turned toward you: {build, sink, distance}. */
	private static final Map<Sector, Object[]> LANDMARK = Map.of(
			Sector.LAKE, new Object[]{"lake/ferryman0", 7, 40},
			Sector.MOUNTAIN, new Object[]{"ridge/monastery0", 10, 46},
			Sector.FOREST, new Object[]{"forest/cathedral1", 1, 48},
			Sector.HOLLOW, new Object[]{"hollow/chained_head", 4, 34},
			Sector.CAVES, new Object[]{"caves/monolith_ring", 1, 36},
			Sector.ASH, new Object[]{"ash/veiled_watcher", 1, 80},
			Sector.SKY, new Object[]{"sky/chapel_hanging0", 1, 42},
			Sector.LAVA, new Object[]{"lava/great_gate", 6, 46});

	private static final Map<Sector, Seat> SEAT = Map.of(Sector.LAKE, Seat.WATER, Sector.MOUNTAIN, Seat.GROUND, Sector.FOREST, Seat.GROUND,
			Sector.HOLLOW, Seat.CAVE, Sector.CAVES, Seat.CAVE, Sector.ASH, Seat.GROUND, Sector.SKY, Seat.HANG, Sector.LAVA, Seat.LAVA);

	private static Site landmark(StructureTemplateManager m, SectorGenerator gen) {
		Object[] spec = LANDMARK.get(gen.sector);
		if (spec == null) return null;
		Identifier id = Identifier.of(Purgatory.MOD_ID, (String) spec[0]);
		Optional<StructureTemplate> t = template(m, id);
		if (t.isEmpty()) return null;
		Vec3i size = t.get().getSize();
		Piece piece = new Piece((String) spec[0], 1, (Integer) spec[1]);
		double radius = Math.hypot(size.getX(), size.getZ()) / 2;
		int dist = (Integer) spec[2];
		double start = Math.floorMod(gen.seed, 360) * Math.PI / 180;
		for (int tries = 0; tries < 72; tries++) {
			double a = start + tries * Math.PI / 6 + (tries / 12) * 0.26;
			double d = dist + (tries / 12) * 14;
			int x = (int) Math.round(Exits.ARRIVE_X + 0.5 + Math.cos(a) * d), z = (int) Math.round(Exits.ARRIVE_Z + 0.5 + Math.sin(a) * d);
			if (gen.sector == Sector.LAVA) { x = LavaTerrain.GATE_X; z = LavaTerrain.GATE_Z; }
			// on the Ridge only a high spot can be seen from the arrival's shoulder
			if (gen.sector == Sector.MOUNTAIN && gen.ground(x, z) < 186) continue;
			double[] e = Exits.nearest(gen.seed, x, z);
			if (e != null && Terrain.dist(x, z, e[0], e[1]) < radius + 40) continue;
			int[] n = Notes.pos(gen.sector, gen.seed);
			if (Terrain.dist(x, z, n[0], n[1]) < radius + 10) continue;
			Seat seat = SEAT.get(gen.sector);
			Integer base = base(gen, seat, piece, x, z, size, radius);
			if (base == null) continue;
			int y = seat == Seat.HANG ? base - size.getY() + 1 : base;
			if (y < 2 || y + size.getY() > 254) continue;
			// the build's front is its -z side: turn it to face the arrival
			double fx = Exits.ARRIVE_X - x, fz = Exits.ARRIVE_Z - z;
			BlockRotation rot = Math.abs(fx) > Math.abs(fz) ? (fx > 0 ? BlockRotation.CLOCKWISE_90 : BlockRotation.COUNTERCLOCKWISE_90)
					: (fz > 0 ? BlockRotation.CLOCKWISE_180 : BlockRotation.NONE);
			if (gen.sector == Sector.ASH) rot = rot.rotate(BlockRotation.CLOCKWISE_180); // the watcher's face is on its +z side
			BlockPos pivot = new BlockPos(size.getX() / 2, 0, size.getZ() / 2);
			BlockPos pos = new BlockPos(x - pivot.getX(), y, z - pivot.getZ());
			StructurePlacementData pd = new StructurePlacementData().setRotation(rot).setPosition(pivot);
			BlockBox box = t.get().calculateBoundingBox(pd, pos);
			if (Terrain.dist(Exits.ARRIVE_X, Exits.ARRIVE_Z, box.getCenter().getX(), box.getCenter().getZ()) < radius + 8) continue;
			if ((gen.sector == Sector.MOUNTAIN || gen.sector == Sector.ASH || gen.sector == Sector.LAKE) && !seen(gen, x, z, y + size.getY() * 0.45)) continue;
			if (gen.sector == Sector.FOREST) box = box.expand(16);
			return new Site(id, pos, pivot, rot, BlockMirror.NONE, box, y, false, true);
		}
		return null;
	}

	/** Can you see this point from the arrival, over the ground in between? */
	private static boolean seen(SectorGenerator gen, int x, int z, double ty) {
		double ey = gen.sector == Sector.LAKE ? LakeTerrain.WATER + 2 : gen.ground(Exits.ARRIVE_X, Exits.ARRIVE_Z) + 1.6;
		for (int i = 2; i < 60; i++) {
			double t = i / 60.0;
			int px = (int) Math.round(Exits.ARRIVE_X + (x - Exits.ARRIVE_X) * t), pz = (int) Math.round(Exits.ARRIVE_Z + (z - Exits.ARRIVE_Z) * t);
			if (gen.ground(px, pz) > ey + (ty - ey) * t + 1) return false;
		}
		return true;
	}

	/** For the tour: in the temple's doorway, looking at the altar under its ray of light. */
	public static double[] templeDoor(net.minecraft.server.world.ServerWorld w) {
		if (!(w.getChunkManager().getChunkGenerator() instanceof SectorGenerator gen)) return null;
		double[] e = Exits.nearest(gen.seed, Exits.ARRIVE_X, Exits.ARRIVE_Z);
		Site s = temple(w.getStructureTemplateManager(), gen, Math.floorDiv((int) e[0], Exits.CELL), Math.floorDiv((int) e[1], Exits.CELL));
		if (s == null) return null;
		BlockPos a = s.pos.add(s.pivot.getX(), 0, s.pivot.getZ());
		BlockPos door = StructureTemplate.transformAround(new BlockPos(16, 0, 21), BlockMirror.NONE, s.rot, s.pivot).add(s.pos.getX(), 0, s.pos.getZ());
		return look(door.getX() + 0.5, LavaTerrain.ALTAR_Y + 2.5, door.getZ() + 0.5, a.getX() + 0.5, LavaTerrain.ALTAR_Y + 1, a.getZ() + 0.5);
	}

	/** For the tour: a camera at the arrival looking at the landmark. */
	public static double[] landmarkCamera(net.minecraft.server.world.ServerWorld w) {
		if (!(w.getChunkManager().getChunkGenerator() instanceof SectorGenerator gen)) return null;
		Site s = landmark(w.getStructureTemplateManager(), gen);
		if (s == null) return null;
		BlockPos c = s.box.getCenter();
		double y = w.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, Exits.ARRIVE_X, Exits.ARRIVE_Z) + 2.6;
		if (gen.sector == Sector.HOLLOW) y = gen.caveFloor(Exits.ARRIVE_X, Exits.ARRIVE_Z) + 1.6;
		if (gen.sector == Sector.SKY) y = SkyTerrain.CLOUD + 2.6;
		if (gen.sector == Sector.LAKE) y = LakeTerrain.WATER + 2.2;
		if (gen.sector == Sector.LAVA) y = LavaTerrain.TOP + 2.6;
		return look(Exits.ARRIVE_X + 0.5, y, Exits.ARRIVE_Z + 0.5, c.getX(), s.box.getMinY() + s.box.getBlockCountY() * 0.55, c.getZ());
	}

	// ------------------------------------------------------------------ for the screenshot tour

	/** Cameras {x, y, z, yaw, pitch, name} looking at the builds nearest the arrival. */
	public static List<double[]> cameras(net.minecraft.server.world.ServerWorld w, int n) {
		if (!(w.getChunkManager().getChunkGenerator() instanceof SectorGenerator gen)) return List.of();
		StructureTemplateManager m = w.getStructureTemplateManager();
		List<Site> all = new ArrayList<>();
		var lists = LAYERS.get(gen.sector);
		if (lists != null) for (int li = 0; li < lists.size(); li++) {
			Layer layer = lists.get(li);
			int r = 1400 / layer.cell + 1;
			int ac = Math.floorDiv(Exits.ARRIVE_X, layer.cell);
			for (int cx = ac - r; cx <= ac + r; cx++) for (int cz = ac - r; cz <= ac + r; cz++) {
				Site s = site(m, gen, layer, li, cx, cz);
				if (s != null) all.add(s);
			}
		}
		all.sort(java.util.Comparator.comparingDouble(s -> Terrain.dist(s.box.getCenter().getX(), s.box.getCenter().getZ(), Exits.ARRIVE_X, Exits.ARRIVE_Z)));
		// one of each build first, so the shots show different things
		List<Site> pick = new ArrayList<>();
		for (Site s : all) if (pick.stream().noneMatch(q -> q.id.equals(s.id))) pick.add(s);
		// the biggest builds first: those are the ones worth a look
		pick.sort(java.util.Comparator.comparingLong((Site s) -> -(long) s.box.getBlockCountX() * s.box.getBlockCountY() * s.box.getBlockCountZ()));
		if (pick.size() > n) pick = new ArrayList<>(pick.subList(0, n));
		if (gen.sector == Sector.LAVA) {
			double[] e = Exits.nearest(gen.seed, Exits.ARRIVE_X, Exits.ARRIVE_Z);
			Site t = temple(m, gen, Math.floorDiv((int) e[0], Exits.CELL), Math.floorDiv((int) e[1], Exits.CELL));
			if (t != null) pick.add(0, t);
		}
		List<double[]> out = new ArrayList<>();
		for (Site s : pick) if (s.temple) {
			// from the doorway toward the altar, and from outside above the lava
			BlockPos a = s.pos.add(s.pivot.getX(), 0, s.pivot.getZ());
			BlockPos door = StructureTemplate.transformAround(new BlockPos(16, 0, 21), BlockMirror.NONE, s.rot, s.pivot).add(s.pos.getX(), 0, s.pos.getZ());
			double dx = door.getX() - a.getX(), dz = door.getZ() - a.getZ(), l = Math.hypot(dx, dz);
			out.add(look(door.getX() + 0.5, LavaTerrain.ALTAR_Y + 2.5, door.getZ() + 0.5, a.getX() + 0.5, LavaTerrain.ALTAR_Y + 1, a.getZ() + 0.5));
			out.add(look(a.getX() + dx / l * 46, LavaTerrain.ALTAR_Y + 16, a.getZ() + dz / l * 46, a.getX(), LavaTerrain.ALTAR_Y + 4, a.getZ()));
		}
		pick.removeIf(Site::temple);
		for (Site s : pick) {
			BlockPos c = s.box.getCenter();
			double span = Math.max(s.box.getBlockCountX(), s.box.getBlockCountZ());
			double d = s.temple ? 9 : Math.min(90, span * 0.85 + 8);
			double ang = Math.floorMod(s.pos.asLong(), 360) * Math.PI / 180;
			double x = c.getX() + Math.cos(ang) * d, z = c.getZ() + Math.sin(ang) * d;
			if (gen.sector == Sector.HOLLOW) d = Math.min(d, span * 0.55 + 5);
			double y = s.temple ? LavaTerrain.ALTAR_Y + 3 : gen.sector == Sector.SKY ? s.box.getMinY() - 2 - d * 0.15
					: gen.sector == Sector.HOLLOW ? s.base + 5
					: s.box.getMinY() + s.box.getBlockCountY() * 0.45 + d * 0.3;
			if (gen.sector == Sector.LAKE) y = Math.max(y, LakeTerrain.WATER + 4);
			double ty = s.temple ? LavaTerrain.ALTAR_Y + 1 : s.box.getMinY() + s.box.getBlockCountY() * 0.4;
			double yaw = Math.toDegrees(Math.atan2(-(c.getX() - x), c.getZ() - z));
			double pitch = -Math.toDegrees(Math.atan2(ty - y, Math.hypot(c.getX() - x, c.getZ() - z)));
			out.add(new double[]{x, y, z, yaw, pitch});
		}
		return out;
	}

	private static double[] look(double x, double y, double z, double tx, double ty, double tz) {
		double yaw = Math.toDegrees(Math.atan2(-(tx - x), tz - z));
		double pitch = -Math.toDegrees(Math.atan2(ty - y, Math.hypot(tx - x, tz - z)));
		return new double[]{x, y, z, yaw, pitch};
	}
}
