package dev.defynex.worldsmith.fx;

import com.google.gson.reflect.TypeToken;
import dev.defynex.worldsmith.DimSettings;
import dev.defynex.worldsmith.Dims;
import dev.defynex.worldsmith.PlayerData;
import dev.defynex.worldsmith.Players;
import dev.defynex.worldsmith.Worldsmith;
import dev.defynex.worldsmith.net.Net;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LightningEntity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.network.packet.s2c.play.EntityVelocityUpdateS2CPacket;
import net.minecraft.network.packet.s2c.play.PlaySoundS2CPacket;
import net.minecraft.network.packet.s2c.play.SubtitleS2CPacket;
import net.minecraft.network.packet.s2c.play.TitleFadeS2CPacket;
import net.minecraft.network.packet.s2c.play.TitleS2CPacket;
import net.minecraft.particle.ParticleType;
import net.minecraft.particle.SimpleParticleType;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.*;

/**
 * The effect engine. Each dimension has a list of nodes. Triggers watch players and the world and send a signal on
 * their channel; logic nodes and actions listening on that channel react. Everything is saved per dimension.
 */
public final class Nodes {
	private Nodes() {}

	private static final Map<String, List<Node>> byDim = new HashMap<>();
	private static final Set<String> dirty = new HashSet<>();
	private static MinecraftServer server;
	private static final Random rnd = new Random();

	// live (not saved) per-player state
	private static final Map<String, Set<UUID>> inside = new HashMap<>();
	private static final Map<String, Long> lastFire = new HashMap<>();
	private static final Map<String, Integer> counters = new HashMap<>();
	private static final Map<String, Boolean> edges = new HashMap<>();
	private static final Map<UUID, Long> arrived = new HashMap<>();
	private static final Map<UUID, Set<String>> stayFired = new HashMap<>();
	private static final Map<String, Long> lastTimeOfDay = new HashMap<>();
	private static final Map<String, Long> bothA = new HashMap<>(), bothB = new HashMap<>();
	private static int budget;

	/** Running show/hide jobs: blocks placed or removed a few per tick. */
	private record Op(BlockPos pos, BlockState state) {}
	private static final class Job {
		ServerWorld world;
		List<Op> ops;
		int index, speed;
		boolean crumble;
	}
	private static final List<Job> jobs = new ArrayList<>();

	// ================================================================== storage

	private static Path dir() { return server.getSavePath(WorldSavePath.ROOT).resolve("worldsmith").resolve("nodes"); }

	public static void start(MinecraftServer s) {
		server = s;
		byDim.clear(); dirty.clear(); inside.clear(); lastFire.clear(); counters.clear(); edges.clear();
		arrived.clear(); stayFired.clear(); lastTimeOfDay.clear(); jobs.clear(); bothA.clear(); bothB.clear();
		for (DimSettings d : Dims.all()) load(d.id);
	}

	private static void load(String dim) {
		Path f = dir().resolve(dim + ".json");
		List<Node> list = new ArrayList<>();
		if (Files.exists(f)) {
			try {
				List<Node> read = DimSettings.GSON.fromJson(Files.readString(f), new TypeToken<List<Node>>() {}.getType());
				if (read != null) for (Node n : read) if (n != null) { n.sanitize(); list.add(n); }
			} catch (Exception e) {
				Worldsmith.LOGGER.error("Could not read effects for {}", dim, e);
				try { Files.copy(f, f.resolveSibling(dim + ".broken.json"), StandardCopyOption.REPLACE_EXISTING); } catch (Exception ignored) {}
			}
		}
		byDim.put(dim, list);
	}

	public static void saveAll() {
		if (server == null) return;
		for (String d : new ArrayList<>(dirty)) save(d);
	}

	private static void save(String dim) {
		dirty.remove(dim);
		List<Node> list = byDim.get(dim);
		if (list == null) return;
		try {
			Files.createDirectories(dir());
			Path tmp = dir().resolve(dim + ".json.tmp");
			Files.writeString(tmp, DimSettings.GSON.toJson(list));
			Files.move(tmp, dir().resolve(dim + ".json"), StandardCopyOption.REPLACE_EXISTING);
		} catch (Exception e) {
			Worldsmith.LOGGER.error("Could not save effects for {}", dim, e);
		}
	}

	public static void stop() {
		for (String d : byDim.keySet()) dirty.add(d);
		saveAll();
		server = null;
	}

	public static List<Node> list(String dim) { return byDim.computeIfAbsent(dim, k -> new ArrayList<>()); }

	public static Node find(String dim, int id) {
		for (Node n : list(dim)) if (n.id == id) return n;
		return null;
	}

	/** Adds or replaces a node (id 0 = new). Settings come from the editor; saved state is kept. */
	public static Node put(String dim, Node in) {
		in.sanitize();
		List<Node> list = list(dim);
		Node old = in.id == 0 ? null : find(dim, in.id);
		if (old == null) {
			int max = 0;
			for (Node n : list) max = Math.max(max, n.id);
			in.id = max + 1;
			in.fired = new HashSet<>();
			in.snapshot = new ArrayList<>();
			list.add(in);
		} else {
			in.done = old.done; in.fired = old.fired; in.counter = old.counter; in.flip = old.flip; in.hidden = old.hidden;
			boolean sameBox = old.minX() == in.minX() && old.minY() == in.minY() && old.minZ() == in.minZ()
					&& old.maxX() == in.maxX() && old.maxY() == in.maxY() && old.maxZ() == in.maxZ();
			in.snapshot = sameBox ? old.snapshot : new ArrayList<>();
			if (!sameBox) in.hidden = false;
			list.set(list.indexOf(old), in);
		}
		dirty.add(dim);
		save(dim);
		return in;
	}

	public static void remove(String dim, int id) {
		list(dim).removeIf(n -> n.id == id);
		dirty.add(dim);
		save(dim);
	}

	public static void resetState(String dim, int id) {
		Node n = find(dim, id);
		if (n == null) return;
		n.done = false; n.fired.clear(); n.counter = 0; n.flip = false;
		dirty.add(dim);
	}

	/** When a dimension is deleted or cloned. */
	public static void dimDeleted(String dim) {
		byDim.remove(dim);
		try { Files.deleteIfExists(dir().resolve(dim + ".json")); } catch (Exception ignored) {}
	}

	public static void dimCloned(String from, String to) {
		List<Node> copy = DimSettings.GSON.fromJson(DimSettings.GSON.toJson(list(from)), new TypeToken<List<Node>>() {}.getType());
		byDim.put(to, copy == null ? new ArrayList<>() : copy);
		dirty.add(to);
		save(to);
	}

	// ================================================================== signals

	private static String key(String dim, Node n) { return dim + "#" + n.id; }

	/** A trigger fires: checks its repeat rule and cooldown, then signals its channel. */
	static void fire(String dim, Node n, ServerPlayerEntity p) {
		if (!n.enabled) return;
		String rep = n.kind.params.contains(Kind.Param.REPEAT) ? n.get(Kind.Param.REPEAT) : "EVERY_TIME";
		long now = server.getTicks();
		if (rep.equals("ONCE_EVER")) {
			if (n.done) return;
			n.done = true;
			dirty.add(dim);
		} else if (rep.equals("ONCE_PER_PLAYER") && p != null) {
			if (!n.fired.add(p.getUuidAsString())) return;
			dirty.add(dim);
		}
		if (n.kind.params.contains(Kind.Param.COOLDOWN)) {
			String k = key(dim, n) + (p == null ? "" : p.getUuidAsString());
			Long last = lastFire.get(k);
			if (last != null && now - last < n.num(Kind.Param.COOLDOWN) * 20) return;
			lastFire.put(k, now);
		}
		signal(dim, n.channel, p, 0);
	}

	/** Sends a signal to every logic node and action listening on a channel in a dimension. */
	public static void signal(String dim, String channel, ServerPlayerEntity p, int depth) {
		if (channel == null || channel.isEmpty() || depth > 24 || budget <= 0) return;
		budget--;
		for (Node n : new ArrayList<>(list(dim))) {
			if (!n.enabled || n.kind.cat == Kind.Cat.TRIGGER) continue;
			boolean a = channel.equals(n.channel), b = n.kind == Kind.BOTH && channel.equals(Node.clean(n.get(Kind.Param.INPUT2)));
			if (!a && !b) continue;
			try {
				if (n.kind.cat == Kind.Cat.LOGIC) logic(dim, n, p, depth, a);
				else act(dim, n, p);
			} catch (Exception e) {
				Worldsmith.LOGGER.warn("Effect {} in {} failed", n.kind, dim, e);
			}
		}
	}

	private static void out(String dim, String channel, ServerPlayerEntity p, int depth) {
		signal(dim, channel, p, depth + 1);
	}

	private static void logic(String dim, Node n, ServerPlayerEntity p, int depth, boolean onMainInput) {
		long now = server.getTicks();
		switch (n.kind) {
			case ONCE -> { if (!n.done) { n.done = true; dirty.add(dim); out(dim, n.output, p, depth); } }
			case ONCE_PER_PLAYER -> {
				String who = p == null ? "*" : p.getUuidAsString();
				if (n.fired.add(who)) { dirty.add(dim); out(dim, n.output, p, depth); }
			}
			case COUNTER -> {
				n.counter++;
				dirty.add(dim);
				int c = (int) n.num(Kind.Param.COUNT);
				if (n.counter == c) out(dim, n.output, p, depth);
				if (n.counter >= c && n.bool(Kind.Param.RESET)) n.counter = 0;
			}
			case DELAY -> Worldsmith.later(Math.max(1, (int) Math.round(n.num(Kind.Param.SECONDS) * 20)), () -> {
				budget = Math.max(budget, 50);
				out(dim, n.output, p != null && !p.isDisconnected() ? p : null, depth);
			});
			case COOLDOWN -> {
				String k = key(dim, n);
				Long last = lastFire.get(k);
				if (last == null || now - last >= n.num(Kind.Param.SECONDS) * 20) { lastFire.put(k, now); out(dim, n.output, p, depth); }
			}
			case CHANCE -> { if (rnd.nextDouble() * 100 < n.num(Kind.Param.CHANCE)) out(dim, n.output, p, depth); }
			case TOGGLE -> {
				n.flip = !n.flip;
				dirty.add(dim);
				out(dim, n.flip ? n.output : Node.clean(n.get(Kind.Param.OUTPUT2)), p, depth);
			}
			case RANDOM_PICK -> {
				List<String> outs = new ArrayList<>();
				for (String o : new String[]{n.output, Node.clean(n.get(Kind.Param.OUTPUT2)), Node.clean(n.get(Kind.Param.OUTPUT3))}) if (!o.isEmpty()) outs.add(o);
				if (!outs.isEmpty()) out(dim, outs.get(rnd.nextInt(outs.size())), p, depth);
			}
			case BOTH -> {
				String k = key(dim, n);
				(onMainInput ? bothA : bothB).put(k, now);
				Long other = (onMainInput ? bothB : bothA).get(k);
				if (other != null && now - other <= n.num(Kind.Param.WINDOW) * 20) {
					bothA.remove(k);
					bothB.remove(k);
					out(dim, n.output, p, depth);
				}
			}
			case RELAY -> out(dim, n.output, p, depth);
			default -> {}
		}
	}

	// ================================================================== actions

	private static List<ServerPlayerEntity> who(ServerWorld w, Node n, ServerPlayerEntity p) {
		String mode = n.kind.params.contains(Kind.Param.WHO) ? n.get(Kind.Param.WHO) : "TRIGGERER";
		if (mode.equals("EVERYONE_INSIDE") || (mode.equals("TRIGGERER") && p == null)) return new ArrayList<>(w.getPlayers());
		if (mode.equals("NEAREST")) {
			ServerPlayerEntity best = null;
			double bd = Double.MAX_VALUE;
			for (ServerPlayerEntity o : w.getPlayers()) {
				double d = o.squaredDistanceTo(n.x + 0.5, n.y + 0.5, n.z + 0.5);
				if (d < bd) { bd = d; best = o; }
			}
			return best == null ? List.of() : List.of(best);
		}
		return p.getEntityWorld() == w ? List.of(p) : List.of();
	}

	private static void act(String dim, Node n, ServerPlayerEntity p) {
		ServerWorld w = Dims.world(dim);
		if (w == null) return;
		Vec3d at = new Vec3d(n.x + 0.5, n.y + 0.5, n.z + 0.5);
		switch (n.kind) {
			case SHOW_BLOCKS -> blocks(dim, w, n, p, false);
			case HIDE_BLOCKS -> blocks(dim, w, n, p, true);
			case TOGGLE_BLOCKS -> blocks(dim, w, n, p, !n.hidden);
			case SET_BLOCKS -> {
				if (n.volume() > 65536) return;
				BlockState st = Blocks2.read(n.get(Kind.Param.BLOCK));
				for (BlockPos bp : BlockPos.iterate(n.minX(), n.minY(), n.minZ(), n.maxX(), n.maxY(), n.maxZ())) w.setBlockState(bp, st);
			}
			case TELEPORT -> {
				String dest = n.get(Kind.Param.DESTINATION).trim();
				ServerWorld tw = dest.isEmpty() ? w : resolveWorld(dest);
				if (tw == null) return;
				double x = n.num(Kind.Param.TX), y = n.num(Kind.Param.TY), z = n.num(Kind.Param.TZ);
				for (ServerPlayerEntity t : who(w, n, p)) {
					Runnable go = () -> {
						if (t.isDisconnected()) return;
						DimSettings td = Dims.of(tw);
						if (td != null) Dims.prepare(td.id, x, z, 1);
						t.stopRiding();
						t.teleport(tw, x, y, z, Set.of(), t.getYaw(), t.getPitch(), true);
						t.fallDistance = 0;
					};
					if (n.bool(Kind.Param.FADE)) {
						Net.send(t, new Net.Fade(10, 20, 25));
						Worldsmith.later(11, go);
					} else go.run();
				}
			}
			case SEND_BACK -> { for (ServerPlayerEntity t : who(w, n, p)) Players.sendBack(t, null); }
			case CHECKPOINT -> {
				for (ServerPlayerEntity t : who(w, n, p)) {
					PlayerData pd = PlayerData.of(t);
					pd.checkpoints.put(dim, new double[]{n.x + 0.5, n.y + 1, n.z + 0.5, t.getYaw()});
					pd.save(t);
					t.sendMessage(Text.literal("Checkpoint").formatted(net.minecraft.util.Formatting.GRAY), true);
				}
			}
			case KILL -> { for (ServerPlayerEntity t : who(w, n, p)) t.kill(w); }
			case DAMAGE -> { for (ServerPlayerEntity t : who(w, n, p)) t.damage(w, w.getDamageSources().magic(), (float) n.num(Kind.Param.AMOUNT)); }
			case HEAL -> { for (ServerPlayerEntity t : who(w, n, p)) t.heal((float) n.num(Kind.Param.AMOUNT)); }
			case PUSH -> {
				for (ServerPlayerEntity t : who(w, n, p)) {
					t.setVelocity(t.getVelocity().add(n.num(Kind.Param.VX), n.num(Kind.Param.VY), n.num(Kind.Param.VZ)));
					t.networkHandler.sendPacket(new EntityVelocityUpdateS2CPacket(t));
					t.fallDistance = 0;
				}
			}
			case EFFECT -> {
				Identifier id = Identifier.tryParse(n.get(Kind.Param.EFFECT));
				var e = id == null ? Optional.<RegistryEntry.Reference<net.minecraft.entity.effect.StatusEffect>>empty() : Registries.STATUS_EFFECT.getEntry(id);
				if (e.isEmpty()) return;
				int ticks = (int) Math.round(n.num(Kind.Param.SECONDS) * 20), lvl = (int) n.num(Kind.Param.LEVEL) - 1;
				for (ServerPlayerEntity t : who(w, n, p)) t.addStatusEffect(new StatusEffectInstance(e.get(), Math.max(1, ticks), lvl));
			}
			case CLEAR_EFFECTS -> { for (ServerPlayerEntity t : who(w, n, p)) t.clearStatusEffects(); }
			case SOUND -> {
				Identifier id = Identifier.tryParse(n.get(Kind.Param.SOUND));
				if (id == null) return;
				RegistryEntry<SoundEvent> snd = Registries.SOUND_EVENT.getEntry(id).<RegistryEntry<SoundEvent>>map(r -> r).orElse(RegistryEntry.of(SoundEvent.of(id)));
				float vol = (float) n.num(Kind.Param.VOLUME), pitch = (float) n.num(Kind.Param.PITCH);
				for (ServerPlayerEntity t : who(w, n, p)) {
					Vec3d pos = n.bool(Kind.Param.AT_BLOCK) ? at : new Vec3d(t.getX(), t.getEyeY(), t.getZ());
					t.networkHandler.sendPacket(new PlaySoundS2CPacket(snd, SoundCategory.AMBIENT, pos.x, pos.y, pos.z, vol, pitch, rnd.nextLong()));
				}
			}
			case MUSIC -> { for (ServerPlayerEntity t : who(w, n, p)) Net.send(t, new Net.Fx("music", n.get(Kind.Param.MUSIC))); }
			case TITLE -> {
				for (ServerPlayerEntity t : who(w, n, p)) {
					t.networkHandler.sendPacket(new TitleFadeS2CPacket(10, 60, 20));
					t.networkHandler.sendPacket(new SubtitleS2CPacket(Text.literal(fill(n.get(Kind.Param.SUBTEXT), t))));
					t.networkHandler.sendPacket(new TitleS2CPacket(Text.literal(fill(n.get(Kind.Param.TEXT), t))));
				}
			}
			case MESSAGE -> { for (ServerPlayerEntity t : who(w, n, p)) t.sendMessage(Text.literal(fill(n.get(Kind.Param.TEXT), t)), n.bool(Kind.Param.ACTIONBAR)); }
			case FADE -> { for (ServerPlayerEntity t : who(w, n, p)) Net.send(t, new Net.Fade(12, (int) Math.round(n.num(Kind.Param.SECONDS) * 20), 25)); }
			case SHAKE -> { for (ServerPlayerEntity t : who(w, n, p)) Net.send(t, new Net.Fx("shake", n.num(Kind.Param.STRENGTH) + "," + n.num(Kind.Param.SECONDS))); }
			case TINT -> { for (ServerPlayerEntity t : who(w, n, p)) Net.send(t, new Net.Fx("tint", n.get(Kind.Param.COLOR) + "," + n.num(Kind.Param.STRENGTH) + "," + n.num(Kind.Param.SECONDS))); }
			case PARTICLES -> {
				Identifier id = Identifier.tryParse(n.get(Kind.Param.PARTICLE));
				ParticleType<?> t = id == null ? null : Registries.PARTICLE_TYPE.get(id);
				if (!(t instanceof SimpleParticleType sp)) return;
				double s = n.num(Kind.Param.SPREAD);
				w.spawnParticles(sp, at.x, at.y, at.z, (int) n.num(Kind.Param.AMOUNT), s, s, s, 0.02);
			}
			case LIGHTNING -> {
				LightningEntity bolt = EntityType.LIGHTNING_BOLT.create(w, SpawnReason.TRIGGERED);
				if (bolt == null) return;
				bolt.setCosmetic(true);
				bolt.refreshPositionAfterTeleport(at.x, n.y, at.z);
				w.spawnEntity(bolt);
			}
			case GIVE_ITEM -> {
				Item item = item(n.get(Kind.Param.ITEM));
				if (item == null) return;
				for (ServerPlayerEntity t : who(w, n, p)) {
					ItemStack st = new ItemStack(item, (int) Math.max(1, n.num(Kind.Param.COUNT)));
					if (!t.getInventory().insertStack(st)) t.dropItem(st, false);
				}
			}
			case TAKE_ITEM -> {
				Item item = item(n.get(Kind.Param.ITEM));
				if (item == null) return;
				for (ServerPlayerEntity t : who(w, n, p)) {
					int left = (int) Math.max(1, n.num(Kind.Param.COUNT));
					var inv = t.getInventory();
					for (int i = 0; i < inv.size() && left > 0; i++) {
						ItemStack st = inv.getStack(i);
						if (!st.isOf(item)) continue;
						int take = Math.min(left, st.getCount());
						st.decrement(take);
						left -= take;
					}
				}
			}
			case COMMAND -> {
				String cmd = n.get(Kind.Param.COMMAND).trim();
				if (cmd.startsWith("/")) cmd = cmd.substring(1);
				if (cmd.isEmpty()) return;
				cmd = cmd.replace("{x}", String.valueOf(n.x)).replace("{y}", String.valueOf(n.y)).replace("{z}", String.valueOf(n.z));
				var src = server.getCommandSource().withWorld(w).withPosition(at).withSilent();
				List<ServerPlayerEntity> targets = cmd.contains("@p") ? who(w, n, p) : List.of();
				if (targets.isEmpty()) server.getCommandManager().parseAndExecute(src, cmd.replace("@p", "@a[limit=0]"));
				else for (ServerPlayerEntity t : targets) server.getCommandManager().parseAndExecute(src, cmd.replace("@p", t.getGameProfile().name()));
			}
			default -> {}
		}
	}

	private static String fill(String text, ServerPlayerEntity p) {
		return text.replace("@p", p.getGameProfile().name()).replace("&", "§");
	}

	private static Item item(String id) {
		Identifier i = Identifier.tryParse(id);
		return i == null || !Registries.ITEM.containsId(i) ? null : Registries.ITEM.get(i);
	}

	private static ServerWorld resolveWorld(String dest) {
		ServerWorld w = Dims.world(DimSettings.cleanId(dest));
		if (w != null) return w;
		Identifier id = Identifier.tryParse(dest);
		return id == null ? null : server.getWorld(RegistryKey.of(RegistryKeys.WORLD, id));
	}

	// ---------------------------------------------------------------- show / hide

	/** Remembers what is in a zone right now, so it can be hidden and shown again. */
	public static int capture(String dim, Node n) {
		ServerWorld w = Dims.world(dim);
		if (w == null || n.volume() > 65536) return -1;
		n.snapshot.clear();
		for (BlockPos bp : BlockPos.iterate(n.minX(), n.minY(), n.minZ(), n.maxX(), n.maxY(), n.maxZ())) {
			BlockState s = w.getBlockState(bp);
			if (s.isAir()) continue;
			n.snapshot.add((bp.getX() - n.minX()) + "," + (bp.getY() - n.minY()) + "," + (bp.getZ() - n.minZ()) + "|" + Blocks2.write(s));
		}
		n.hidden = false;
		dirty.add(dim);
		save(dim);
		return n.snapshot.size();
	}

	private static void blocks(String dim, ServerWorld w, Node n, ServerPlayerEntity p, boolean hide) {
		if (n.snapshot.isEmpty() && capture(dim, n) <= 0) return;
		if (n.hidden == hide) return;
		n.hidden = hide;
		dirty.add(dim);
		List<Op> ops = new ArrayList<>();
		for (String s : n.snapshot) {
			int bar = s.indexOf('|');
			String[] c = s.substring(0, bar).split(",");
			BlockPos bp = new BlockPos(n.minX() + Integer.parseInt(c[0]), n.minY() + Integer.parseInt(c[1]), n.minZ() + Integer.parseInt(c[2]));
			ops.add(new Op(bp, hide ? Blocks.AIR.getDefaultState() : Blocks2.read(s.substring(bar + 1))));
		}
		String style = n.get(Kind.Param.STYLE);
		Job job = new Job();
		job.world = w;
		job.crumble = style.equals("CRUMBLE") && hide;
		job.speed = style.equals("INSTANT") ? Integer.MAX_VALUE : (int) n.num(Kind.Param.SPEED);
		if (style.equals("CRUMBLE")) Collections.shuffle(ops, rnd);
		else {
			// grow out from (or collapse toward) whoever set it off
			Vec3d from = p != null && p.getEntityWorld() == w ? new Vec3d(p.getX(), p.getY(), p.getZ()) : new Vec3d(n.minX(), n.minY(), n.minZ());
			ops.sort(Comparator.comparingDouble(o -> o.pos.getSquaredDistance(from)));
		}
		job.ops = ops;
		jobs.add(job);
	}

	private static void runJobs() {
		for (Iterator<Job> it = jobs.iterator(); it.hasNext(); ) {
			Job j = it.next();
			int end = (int) Math.min((long) j.index + j.speed, j.ops.size());
			for (; j.index < end; j.index++) {
				Op o = j.ops.get(j.index);
				BlockState was = j.world.getBlockState(o.pos);
				if (j.crumble && !was.isAir()) j.world.syncWorldEvent(2001, o.pos, Block.getRawIdFromState(was));
				j.world.setBlockState(o.pos, o.state, Block.NOTIFY_ALL);
			}
			if (j.speed != Integer.MAX_VALUE && end > 0 && !j.ops.isEmpty()) {
				Op last = j.ops.get(end - 1);
				if (j.index % (j.speed * 4) < j.speed) {
					SoundEvent s = last.state.isAir() ? SoundEvents.BLOCK_STONE_BREAK : SoundEvents.BLOCK_STONE_PLACE;
					j.world.playSound(null, last.pos, s, SoundCategory.BLOCKS, 0.5f, 0.8f + rnd.nextFloat() * 0.3f);
				}
			}
			if (j.index >= j.ops.size()) it.remove();
		}
	}

	// ================================================================== watching for triggers

	public static void onArrive(ServerPlayerEntity p) {
		DimSettings d = Dims.of(p.getEntityWorld());
		arrived.put(p.getUuid(), server == null ? 0 : (long) server.getTicks());
		stayFired.remove(p.getUuid());
		if (d == null) return;
		for (Node n : new ArrayList<>(list(d.id))) if (n.kind == Kind.ENTER_DIMENSION) fire(d.id, n, p);
	}

	public static void onClick(ServerWorld w, ServerPlayerEntity p, BlockPos pos) {
		DimSettings d = Dims.of(w);
		if (d == null) return;
		for (Node n : new ArrayList<>(list(d.id)))
			if (n.kind == Kind.CLICK && n.x == pos.getX() && n.y == pos.getY() && n.z == pos.getZ()) fire(d.id, n, p);
	}

	public static void tick(MinecraftServer s) {
		budget = 4000;
		runJobs();
		long now = s.getTicks();
		for (DimSettings d : Dims.all()) {
			List<Node> nodes = byDim.get(d.id);
			if (nodes == null || nodes.isEmpty()) continue;
			ServerWorld w = Dims.world(d.id);
			if (w == null) continue;
			List<ServerPlayerEntity> players = w.getPlayers();
			long tod = Math.floorMod(w.getTimeOfDay(), 24000L);
			Long lastTod = lastTimeOfDay.put(d.id, tod);
			for (Node n : new ArrayList<>(nodes)) {
				if (!n.enabled || n.kind.cat != Kind.Cat.TRIGGER) continue;
				String k = key(d.id, n);
				switch (n.kind) {
					case ZONE_ENTER, ZONE_LEAVE, ZONE_INSIDE, SNEAK_IN_ZONE, HOLD_ITEM_IN_ZONE -> {
						Set<UUID> in = inside.computeIfAbsent(k, x -> new HashSet<>());
						Set<UUID> present = new HashSet<>();
						for (ServerPlayerEntity p : players) {
							if (p.isSpectator()) continue;
							boolean isIn = n.contains(p.getX(), p.getY() + 0.1, p.getZ());
							UUID u = p.getUuid();
							if (isIn) present.add(u);
							String ek = k + u;
							switch (n.kind) {
								case ZONE_ENTER -> { if (isIn && !in.contains(u)) fire(d.id, n, p); }
								case ZONE_LEAVE -> { if (!isIn && in.contains(u)) fire(d.id, n, p); }
								case ZONE_INSIDE -> {
									if (isIn) {
										int c = counters.merge(ek, 1, Integer::sum);
										if (c >= Math.max(2, n.num(Kind.Param.INTERVAL) * 20)) { counters.put(ek, 0); fire(d.id, n, p); }
									} else counters.remove(ek);
								}
								case SNEAK_IN_ZONE -> edge(d.id, n, p, ek, isIn && p.isSneaking());
								case HOLD_ITEM_IN_ZONE -> {
									Item it = item(n.get(Kind.Param.ITEM));
									edge(d.id, n, p, ek, isIn && it != null && (p.getMainHandStack().isOf(it) || p.getOffHandStack().isOf(it)));
								}
								default -> {}
							}
						}
						in.clear();
						in.addAll(present);
					}
					case STAND_ON -> {
						for (ServerPlayerEntity p : players) {
							BlockPos under = BlockPos.ofFloored(p.getX(), p.getY() - 0.2, p.getZ());
							edge(d.id, n, p, k + p.getUuid(), p.isOnGround() && under.getX() == n.x && under.getY() == n.y && under.getZ() == n.z);
						}
					}
					case LOOK_AT -> {
						if (now % 2 != 0) break;
						for (ServerPlayerEntity p : players) {
							String ek = k + p.getUuid();
							HitResult hit = p.raycast(n.num(Kind.Param.RANGE), 0f, false);
							boolean looking = hit instanceof BlockHitResult bh && hit.getType() == HitResult.Type.BLOCK
									&& bh.getBlockPos().getX() == n.x && bh.getBlockPos().getY() == n.y && bh.getBlockPos().getZ() == n.z;
							int c = looking ? counters.merge(ek, 2, Integer::sum) : 0;
							if (!looking) counters.remove(ek);
							edge(d.id, n, p, ek + "e", looking && c >= n.num(Kind.Param.LOOK_TIME) * 20);
						}
					}
					case REDSTONE -> {
						BlockPos bp = new BlockPos(n.x, n.y, n.z);
						if (!w.isChunkLoaded(bp)) break;
						edge(d.id, n, null, k, w.isReceivingRedstonePower(bp));
					}
					case TIMER -> {
						if (n.bool(Kind.Param.ONLY_WITH_PLAYERS) && players.isEmpty()) break;
						int c = counters.merge(k, 1, Integer::sum);
						if (c >= Math.max(2, n.num(Kind.Param.INTERVAL) * 20)) { counters.put(k, 0); fire(d.id, n, null); }
					}
					case RANDOM -> { if (now % 20 == 0 && rnd.nextDouble() * 100 < n.num(Kind.Param.CHANCE)) fire(d.id, n, players.isEmpty() ? null : players.get(rnd.nextInt(players.size()))); }
					case TIME_INSIDE -> {
						for (ServerPlayerEntity p : players) {
							Long since = arrived.get(p.getUuid());
							if (since == null || now - since < n.num(Kind.Param.SECONDS) * 20) continue;
							if (stayFired.computeIfAbsent(p.getUuid(), u -> new HashSet<>()).add(k)) fire(d.id, n, p);
						}
					}
					case TIME_OF_DAY -> {
						long t = (long) n.num(Kind.Param.TIME);
						if (lastTod != null && crossed(lastTod, tod, t)) fire(d.id, n, null);
					}
					default -> {}
				}
			}
		}
		if (now % 600 == 0) saveAll();
	}

	private static boolean crossed(long from, long to, long t) {
		if (from == to) return false;
		if (from < to) return t > from && t <= to;
		return t > from || t <= to;
	}

	/** Fires when a condition becomes true (not every tick while it stays true). */
	private static void edge(String dim, Node n, ServerPlayerEntity p, String k, boolean now) {
		Boolean was = edges.put(k, now);
		if (now && (was == null || !was)) fire(dim, n, p);
	}

	public static void forget(UUID u) {
		arrived.remove(u);
		stayFired.remove(u);
	}
}
