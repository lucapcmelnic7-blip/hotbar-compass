package dev.defynex.worldsmith;

import com.google.gson.reflect.TypeToken;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraft.world.chunk.WorldChunk;
import xyz.nucleoid.fantasy.Fantasy;
import xyz.nucleoid.fantasy.RuntimeWorldConfig;
import xyz.nucleoid.fantasy.RuntimeWorldHandle;
import xyz.nucleoid.fantasy.util.VoidChunkGenerator;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.*;
import java.util.stream.Stream;

/** All Worldsmith dimensions: created at runtime through Fantasy, saved, and reopened on every start. */
public final class Dims {
	private Dims() {}

	public static final String NS = "worldsmith";
	private static final Map<String, DimSettings> settings = new LinkedHashMap<>();
	private static final Map<String, RuntimeWorldHandle> handles = new HashMap<>();
	private static final Map<String, LongOpenHashSet> filled = new HashMap<>();
	private static final Map<String, List<DimSettings.Layer>> layerCache = new HashMap<>();
	private static final Deque<Object[]> fillQueue = new ArrayDeque<>();
	private static final Set<Long> queuedKeys = new HashSet<>();
	private static MinecraftServer server;

	// ------------------------------------------------------------------ lookups

	public static Collection<DimSettings> all() { return settings.values(); }

	public static DimSettings get(String id) { return settings.get(id); }

	public static RegistryKey<World> key(String id) {
		return RegistryKey.of(RegistryKeys.WORLD, Identifier.of(NS, id));
	}

	/** Settings of the Worldsmith dimension a world belongs to, or null. */
	public static DimSettings of(World w) {
		if (w == null) return null;
		Identifier id = w.getRegistryKey().getValue();
		if (!id.getNamespace().equals(NS)) return null;
		return settings.get(id.getPath());
	}

	public static ServerWorld world(String id) {
		RuntimeWorldHandle h = handles.get(id);
		return h == null ? null : h.asWorld();
	}

	private static Path dir() {
		return server.getSavePath(WorldSavePath.ROOT).resolve("worldsmith");
	}

	// ------------------------------------------------------------------ lifecycle

	public static void start(MinecraftServer s) {
		server = s;
		settings.clear();
		handles.clear();
		filled.clear();
		layerCache.clear();
		fillQueue.clear();
		queuedKeys.clear();
		Path f = dir().resolve("dimensions.json");
		if (Files.exists(f)) {
			try {
				List<DimSettings> list = DimSettings.GSON.fromJson(Files.readString(f), new TypeToken<List<DimSettings>>() {}.getType());
				if (list != null) for (DimSettings d : list) {
					if (d == null) continue;
					d.sanitize();
					if (!d.id.isEmpty()) settings.put(d.id, d);
				}
			} catch (Exception e) {
				Worldsmith.LOGGER.error("Could not read worldsmith/dimensions.json; keeping a backup copy", e);
				try { Files.copy(f, f.resolveSibling("dimensions.broken.json"), StandardCopyOption.REPLACE_EXISTING); } catch (Exception ignored) {}
			}
		}
		for (DimSettings d : new ArrayList<>(settings.values())) {
			try {
				open(d);
			} catch (Exception e) {
				Worldsmith.LOGGER.error("Could not open dimension {}", d.id, e);
			}
		}
		Worldsmith.LOGGER.info("Worldsmith: {} dimensions open", handles.size());
	}

	public static void stop() {
		saveAll();
		server = null;
	}

	public static void saveAll() {
		if (server == null) return;
		try {
			Files.createDirectories(dir());
			Path tmp = dir().resolve("dimensions.json.tmp");
			Files.writeString(tmp, DimSettings.GSON.toJson(new ArrayList<>(settings.values())));
			Files.move(tmp, dir().resolve("dimensions.json"), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (Exception e) {
			Worldsmith.LOGGER.error("Could not save worldsmith/dimensions.json", e);
		}
		for (String id : filled.keySet()) saveFilled(id);
	}

	private static RuntimeWorldHandle open(DimSettings d) {
		RuntimeWorldConfig cfg = new RuntimeWorldConfig()
				.setDimensionType(RegistryKey.of(RegistryKeys.DIMENSION_TYPE, Identifier.of(NS, "blank")))
				.setGenerator(new VoidChunkGenerator(server, Identifier.of(NS, "blank")))
				.setSeed(server.getOverworld().getSeed() ^ d.id.hashCode())
				.setShouldTickTime(d.time < 0)
				.setTimeOfDay(d.time < 0 ? 6000 : d.time)
				.setMirrorOverworldGameRules(true)
				.setMirrorOverworldDifficulty(true);
		RuntimeWorldHandle h = Fantasy.get(server).getOrOpenPersistentWorld(Identifier.of(NS, d.id), cfg);
		handles.put(d.id, h);
		layerCache.put(d.id, DimSettings.parseLayers(d.layers));
		filled.put(d.id, loadFilled(d.id));
		applyWorld(d);
		return h;
	}

	// ------------------------------------------------------------------ create / clone / delete

	public static String create(String rawId, DimSettings.Template t) {
		String id = DimSettings.cleanId(rawId);
		if (id.isEmpty()) return "Name must use letters, numbers or _";
		if (settings.containsKey(id)) return "A dimension called " + id + " already exists";
		DimSettings d = DimSettings.fromTemplate(id, t);
		settings.put(id, d);
		try {
			open(d);
		} catch (Exception e) {
			settings.remove(id);
			Worldsmith.LOGGER.error("Could not create {}", id, e);
			return "Could not create " + id + ": " + e.getMessage();
		}
		saveAll();
		return null;
	}

	public static String cloneDim(String from, String rawTo) {
		DimSettings src = settings.get(from);
		String to = DimSettings.cleanId(rawTo);
		if (src == null) return "No dimension called " + from;
		if (to.isEmpty()) return "Name must use letters, numbers or _";
		if (settings.containsKey(to)) return "A dimension called " + to + " already exists";
		ServerWorld sw = world(from);
		if (sw == null) return from + " is not open";
		try {
			sw.save(null, true, false);
			Path srcDir = worldDir(from), dstDir = worldDir(to);
			if (Files.exists(srcDir)) copyTree(srcDir, dstDir);
			Path srcFilled = dir().resolve("filled").resolve(from + ".bin");
			if (Files.exists(srcFilled)) {
				Files.createDirectories(dir().resolve("filled"));
				Files.copy(srcFilled, dir().resolve("filled").resolve(to + ".bin"), StandardCopyOption.REPLACE_EXISTING);
			}
		} catch (Exception e) {
			Worldsmith.LOGGER.error("Could not copy {} to {}", from, to, e);
			return "Could not copy the world files: " + e.getMessage();
		}
		dev.defynex.worldsmith.fx.Nodes.dimCloned(from, to);
		DimSettings d = src.copy();
		d.id = to;
		d.name = src.name + " copy";
		d.sanitize();
		settings.put(to, d);
		try {
			open(d);
		} catch (Exception e) {
			settings.remove(to);
			return "Copied, but could not open " + to + ": " + e.getMessage();
		}
		saveAll();
		return null;
	}

	public static String delete(String id) {
		RuntimeWorldHandle h = handles.get(id);
		if (h == null || !settings.containsKey(id)) return "No dimension called " + id;
		for (ServerPlayerEntity p : new ArrayList<>(h.asWorld().getPlayers())) Players.sendBack(p, "This dimension was deleted.");
		handles.remove(id);
		settings.remove(id);
		dev.defynex.worldsmith.fx.Nodes.dimDeleted(id);
		filled.remove(id);
		layerCache.remove(id);
		try {
			h.delete();
			Files.deleteIfExists(dir().resolve("filled").resolve(id + ".bin"));
		} catch (Exception e) {
			Worldsmith.LOGGER.error("Problem deleting {}", id, e);
		}
		saveAll();
		return null;
	}

	private static Path worldDir(String id) {
		return server.getSavePath(WorldSavePath.ROOT).resolve("dimensions").resolve(NS).resolve(id);
	}

	private static void copyTree(Path from, Path to) throws Exception {
		try (Stream<Path> walk = Files.walk(from)) {
			for (Path p : (Iterable<Path>) walk::iterator) {
				Path t = to.resolve(from.relativize(p).toString());
				if (Files.isDirectory(p)) Files.createDirectories(t);
				else if (!p.getFileName().toString().equals("session.lock")) Files.copy(p, t, StandardCopyOption.REPLACE_EXISTING);
			}
		}
	}

	// ------------------------------------------------------------------ settings

	/** Replaces a dimension's settings (from the editor or a command) and applies them live. */
	public static String update(String id, DimSettings incoming) {
		DimSettings old = settings.get(id);
		if (old == null) return "No dimension called " + id;
		incoming.id = id;
		incoming.sanitize();
		settings.put(id, incoming);
		layerCache.put(id, DimSettings.parseLayers(incoming.layers));
		applyWorld(incoming);
		ServerWorld w = world(id);
		if (w != null) for (ServerPlayerEntity p : w.getPlayers()) Players.refresh(p);
		saveAll();
		return null;
	}

	private static final Map<String, Double> timeCarry = new HashMap<>();

	/** World-level settings: time, weather and border. */
	static void applyWorld(DimSettings d) {
		ServerWorld w = world(d.id);
		if (w == null) return;
		var border = w.getWorldBorder();
		if (d.borderSize > 0) {
			border.setCenter(d.borderX, d.borderZ);
			border.setSize(d.borderSize);
		} else {
			border.setCenter(0, 0);
			border.setSize(5.9999968E7);
		}
		for (ServerPlayerEntity p : w.getPlayers()) Players.sendBorder(p, w);
		if (d.time >= 0) w.setTimeOfDay(d.time);
		switch (d.weather) {
			case CLEAR -> w.setWeather(1_000_000, 0, false, false);
			case RAIN -> w.setWeather(0, 1_000_000, true, false);
			case THUNDER -> w.setWeather(0, 1_000_000, true, true);
		}
	}

	public static void tick(MinecraftServer s) {
		// faster or slower days
		for (DimSettings d : settings.values()) {
			if (d.time >= 0 || Math.abs(d.daySpeed - 1f) < 0.001f) continue;
			ServerWorld w = world(d.id);
			if (w == null) continue;
			double carry = timeCarry.getOrDefault(d.id, 0.0) + (d.daySpeed - 1f);
			long whole = (long) Math.floor(carry);
			timeCarry.put(d.id, carry - whole);
			if (whole != 0) w.setTimeOfDay(Math.max(0, w.getTimeOfDay() + whole));
		}
		// keep fixed times fixed (a sleeping player or /time could move them)
		if (s.getTicks() % 20 == 0) {
			for (DimSettings d : settings.values()) {
				ServerWorld w = world(d.id);
				if (w == null) continue;
				if (d.time >= 0 && Math.floorMod(w.getTimeOfDay(), 24000L) != d.time) w.setTimeOfDay(d.time);
				boolean rain = d.weather != DimSettings.Weather.CLEAR, thunder = d.weather == DimSettings.Weather.THUNDER;
				if (w.isRaining() != rain || w.isThundering() != thunder) applyWorld(d);
			}
		}
		// fill base layers into new chunks, a few milliseconds per tick
		long start = System.nanoTime();
		while (!fillQueue.isEmpty() && System.nanoTime() - start < 20_000_000L) {
			Object[] job = fillQueue.poll();
			String id = (String) job[0];
			ChunkPos cp = (ChunkPos) job[1];
			queuedKeys.remove(qkey(id, cp));
			ServerWorld w = world(id);
			if (w == null || !w.isChunkLoaded(cp.x, cp.z)) continue;
			fill(id, w, cp);
		}
	}

	// ------------------------------------------------------------------ base layers

	private static long qkey(String id, ChunkPos cp) {
		return cp.toLong() * 31 + id.hashCode();
	}

	public static void onChunkLoad(ServerWorld w, WorldChunk chunk) {
		DimSettings d = of(w);
		if (d == null) return;
		List<DimSettings.Layer> layers = layerCache.get(d.id);
		if (layers == null || layers.isEmpty()) return;
		ChunkPos cp = chunk.getPos();
		LongOpenHashSet done = filled.get(d.id);
		if (done != null && done.contains(cp.toLong())) return;
		if (queuedKeys.add(qkey(d.id, cp))) fillQueue.add(new Object[]{d.id, cp});
	}

	/** Lays the template's layers into one chunk (only once, ever). */
	public static void fill(String id, ServerWorld w, ChunkPos cp) {
		LongOpenHashSet done = filled.computeIfAbsent(id, k -> new LongOpenHashSet());
		if (done.contains(cp.toLong())) return;
		done.add(cp.toLong());
		List<DimSettings.Layer> layers = layerCache.getOrDefault(id, List.of());
		int y = w.getBottomY();
		BlockPos.Mutable p = new BlockPos.Mutable();
		for (DimSettings.Layer l : layers) {
			BlockState st = Registries.BLOCK.getOptionalValue(Identifier.tryParse(l.block())).map(Block::getDefaultState).orElse(Blocks.STONE.getDefaultState());
			for (int i = 0; i < l.count(); i++, y++) {
				if (y >= w.getTopYInclusive()) return;
				for (int dx = 0; dx < 16; dx++)
					for (int dz = 0; dz < 16; dz++) {
						p.set(cp.getStartX() + dx, y, cp.getStartZ() + dz);
						if (w.getBlockState(p).isAir()) w.setBlockState(p, st, Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
					}
			}
		}
	}

	/** Lays the base layers in a chunk now if they haven't been yet (so tools never edit "under" ground that arrives later). */
	public static void ensureFilled(ServerWorld w, int chunkX, int chunkZ) {
		DimSettings d = of(w);
		if (d == null || layerCache.getOrDefault(d.id, List.of()).isEmpty()) return;
		LongOpenHashSet done = filled.get(d.id);
		if (done != null && done.contains(ChunkPos.toLong(chunkX, chunkZ))) return;
		w.getChunk(chunkX, chunkZ);
		fill(d.id, w, new ChunkPos(chunkX, chunkZ));
	}

	/** Makes sure the chunks around a point have their layers before a player lands there. */
	public static void prepare(String id, double x, double z, int r) {
		ServerWorld w = world(id);
		if (w == null) return;
		int cx = (int) Math.floor(x) >> 4, cz = (int) Math.floor(z) >> 4;
		for (int dx = -r; dx <= r; dx++)
			for (int dz = -r; dz <= r; dz++) {
				w.getChunk(cx + dx, cz + dz);
				if (!layerCache.getOrDefault(id, List.of()).isEmpty()) fill(id, w, new ChunkPos(cx + dx, cz + dz));
			}
	}

	private static LongOpenHashSet loadFilled(String id) {
		LongOpenHashSet set = new LongOpenHashSet();
		Path f = dir().resolve("filled").resolve(id + ".bin");
		if (!Files.exists(f)) return set;
		try (DataInputStream in = new DataInputStream(Files.newInputStream(f))) {
			int n = in.readInt();
			for (int i = 0; i < n; i++) set.add(in.readLong());
		} catch (Exception e) {
			Worldsmith.LOGGER.warn("Could not read filled chunks for {}", id, e);
		}
		return set;
	}

	private static void saveFilled(String id) {
		LongOpenHashSet set = filled.get(id);
		if (set == null) return;
		try {
			Files.createDirectories(dir().resolve("filled"));
			Path tmp = dir().resolve("filled").resolve(id + ".bin.tmp");
			try (DataOutputStream out = new DataOutputStream(Files.newOutputStream(tmp))) {
				out.writeInt(set.size());
				for (long l : set) out.writeLong(l);
			}
			Files.move(tmp, dir().resolve("filled").resolve(id + ".bin"), StandardCopyOption.REPLACE_EXISTING);
		} catch (Exception e) {
			Worldsmith.LOGGER.warn("Could not save filled chunks for {}", id, e);
		}
	}
}
