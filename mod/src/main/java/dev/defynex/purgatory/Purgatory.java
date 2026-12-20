package dev.defynex.purgatory;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.defynex.purgatory.gen.Exits;
import dev.defynex.purgatory.gen.SectorGenerator;
import dev.defynex.purgatory.net.Net;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.block.Blocks;
import net.minecraft.command.argument.BlockPosArgumentType;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

public class Purgatory implements ModInitializer {
	public static final String MOD_ID = "purgatory";
	public static final Logger LOGGER = LoggerFactory.getLogger("Purgatory");

	private record Task(long at, Runnable run) {}

	private static final List<Task> tasks = new ArrayList<>();
	private static MinecraftServer server;
	private static BlockPos pos1;

	public static void later(int ticks, Runnable r) {
		if (server == null) return;
		tasks.add(new Task(server.getTicks() + ticks, r));
	}

	@Override
	public void onInitialize() {
		Registry.register(Registries.CHUNK_GENERATOR, Identifier.of(MOD_ID, "sector"), SectorGenerator.CODEC);
		Blocks2.init();
		Net.register();
		// the book of Null: the prize at the end of Purgatory, with its wormholes, menu and commands

		ServerLifecycleEvents.SERVER_STARTED.register(s -> {
			server = s;
			State.load(s);
			for (Sector sec : Sector.values()) {
				if (s.getWorld(sec.key) == null) LOGGER.error("Missing dimension {}", sec.key.getValue());
			}
			if (System.getProperty("purgatory.smoketest") != null) Smoke.run(s);
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(s -> {
			State.save(s);
			tasks.clear();
			server = null;
		});
		ServerTickEvents.END_SERVER_TICK.register(s -> {
			if (!tasks.isEmpty()) {
				long now = s.getTicks();
				List<Task> due = new ArrayList<>();
				tasks.removeIf(t -> { if (t.at <= now) { due.add(t); return true; } return false; });
				for (Task t : due) {
					try { t.run.run(); } catch (Exception e) { LOGGER.error("Task failed", e); }
				}
			}
			for (Storms st : new Storms[]{Storms.FOREST, Storms.ASH}) {
				ServerWorld w = s.getWorld(st == Storms.FOREST ? Sector.FOREST.key : Sector.ASH.key);
				if (w == null) continue;
				st.tick(w);
				if (s.getTicks() % 10 == 0) {
					Net.Storm msg = new Net.Storm(st.strength(w), (float) st.dx, (float) st.dz);
					for (ServerPlayerEntity p : w.getPlayers()) Net.send(p, msg);
				}
			}
			try { Run.tick(s); } catch (Exception e) { LOGGER.error("Purgatory tick failed", e); }
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, s) -> {
			ServerPlayerEntity p = handler.getPlayer();
			later(5, () -> {
				if (p.isDisconnected()) return;
				Net.send(p, State.get().shrinePacket());
				Sector sec = Sector.of(p.getEntityWorld().getRegistryKey());
				if (sec == null && State.get().held.containsKey(p.getUuid())) Run.throwOut(p, null);
				else if (sec != null) Run.music(p, sec.music);
			});
		});
		// nothing in Purgatory, and nothing of the skull, can be broken: only an admin in Creative can
		net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, be) ->
				!guarded(world, pos) || mayEdit(player));
		net.fabricmc.fabric.api.event.player.AttackBlockCallback.EVENT.register((player, world, hand, pos, dir) ->
				guarded(world, pos) && !mayEdit(player) ? ActionResult.FAIL : ActionResult.PASS);
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
			if (!(entity instanceof ServerPlayerEntity p) || !Run.inside(p)) return true;
			p.setHealth(p.getMaxHealth());
			later(1, () -> Run.throwOut(p, "Not worthy."));
			return false;
		});
		// the altar at the end of the Spread
		UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
			if (world.isClient() || !(player instanceof ServerPlayerEntity p)) return ActionResult.PASS;
			if (Sector.of(world.getRegistryKey()) == null) return ActionResult.PASS;
			BlockPos pos = hit.getBlockPos();
			if (world.getBlockState(pos).isOf(Blocks.LECTERN)) return Run.readNote(p, pos) ? ActionResult.SUCCESS : ActionResult.PASS;
			if (Sector.of(world.getRegistryKey()) != Sector.LAVA) return ActionResult.PASS;
			if (!world.getBlockState(pos).isOf(Blocks.CHISELED_POLISHED_BLACKSTONE)) return ActionResult.PASS;
			double[] e = Exits.near(Run.seed((ServerWorld) world), pos.getX() + 0.5, pos.getZ() + 0.5);
			if (e == null || Math.hypot(pos.getX() + 0.5 - e[0], pos.getZ() + 0.5 - e[1]) > 2) return ActionResult.PASS;
			Run.altar(p);
			return ActionResult.SUCCESS;
		});
		CommandRegistrationCallback.EVENT.register((dispatcher, access, env) -> dispatcher.register(CommandManager.literal("purgatory")
				.requires(Purgatory::admin)
				.then(CommandManager.literal("status").executes(c -> {
					State st = State.get();
					String opens = st.opensAt == 0 ? "now" : DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").format(
							LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(st.opensAt), ZoneId.systemDefault()));
					c.getSource().sendFeedback(() -> Text.literal("Purgatory: " + (st.closed ? "closed" : st.isOpen() ? "open" : "waiting")
							+ ", opens " + opens
							+ (st.entrance == null ? ", NO ENTRANCE SET (/purgatory entrance pos1/pos2)" : ", entrance set in " + st.entranceWorld)
							+ (st.winner.isEmpty() ? "" : ", won by " + st.winnerName)
							+ ", weapon " + (st.weapon == null ? "not set" : "set")
							+ ", " + st.held.size() + " inside"), false);
					return 1;
				}))
				.then(CommandManager.literal("entrance")
						.then(CommandManager.literal("pos1").then(CommandManager.argument("pos", BlockPosArgumentType.blockPos()).executes(c -> {
							pos1 = BlockPosArgumentType.getBlockPos(c, "pos");
							c.getSource().sendFeedback(() -> Text.literal("Corner 1 set. Now /purgatory entrance pos2 <the opposite corner of the cave mouth>."), false);
							return 1;
						})))
						.then(CommandManager.literal("pos2").then(CommandManager.argument("pos", BlockPosArgumentType.blockPos()).executes(c -> {
							if (pos1 == null) { c.getSource().sendError(Text.literal("Set pos1 first.")); return 0; }
							BlockPos b = BlockPosArgumentType.getBlockPos(c, "pos");
							State st = State.get();
							st.entrance = new int[]{Math.min(pos1.getX(), b.getX()), Math.min(pos1.getY(), b.getY()), Math.min(pos1.getZ(), b.getZ()),
									Math.max(pos1.getX(), b.getX()), Math.max(pos1.getY(), b.getY()), Math.max(pos1.getZ(), b.getZ())};
							st.entranceWorld = c.getSource().getWorld().getRegistryKey().getValue().toString();
							State.save(c.getSource().getServer());
							c.getSource().sendFeedback(() -> Text.literal("The skull cave is set. Walking into that box takes players in once Purgatory opens."), true);
							return 1;
						}))))
				.then(CommandManager.literal("opens")
						.then(CommandManager.literal("now").executes(c -> {
							State.get().opensAt = 0;
							State.save(c.getSource().getServer());
							c.getSource().sendFeedback(() -> Text.literal("Purgatory opens as soon as it isn't closed."), true);
							return 1;
						}))
						.then(CommandManager.argument("date", StringArgumentType.word())
								.then(CommandManager.argument("hour", IntegerArgumentType.integer(0, 23)).executes(c -> {
									try {
										LocalDateTime t = java.time.LocalDate.parse(StringArgumentType.getString(c, "date")).atTime(IntegerArgumentType.getInteger(c, "hour"), 0);
										State.get().opensAt = t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
										State.save(c.getSource().getServer());
										c.getSource().sendFeedback(() -> Text.literal("Purgatory opens " + t + " (server time)."), true);
										return 1;
									} catch (Exception e) {
										c.getSource().sendError(Text.literal("Use /purgatory opens 2027-01-01 18"));
										return 0;
									}
								}))))
				.then(CommandManager.literal("open").executes(c -> {
					State st = State.get();
					st.closed = false;
					st.winner = "";
					st.winnerName = "";
					st.weaponGiven = false;
					State.save(c.getSource().getServer());
					c.getSource().sendFeedback(() -> Text.literal("Purgatory is open (reset: no winner)."), true);
					return 1;
				}))
				.then(CommandManager.literal("close").executes(c -> {
					State.get().closed = true;
					State.save(c.getSource().getServer());
					for (ServerPlayerEntity p : new ArrayList<>(c.getSource().getServer().getPlayerManager().getPlayerList()))
						if (Run.inside(p)) Run.throwOut(p, "Purgatory closes.");
					c.getSource().sendFeedback(() -> Text.literal("Purgatory is closed."), true);
					return 1;
				}))
				.then(CommandManager.literal("setweapon").executes(c -> {
					ServerPlayerEntity p = c.getSource().getPlayerOrThrow();
					var stack = p.getMainHandStack();
					if (stack.isEmpty()) { c.getSource().sendError(Text.literal("Hold the weapon in your main hand.")); return 0; }
					State.get().weapon = State.encode(c.getSource().getServer(), stack.copy());
					State.save(c.getSource().getServer());
					c.getSource().sendFeedback(() -> Text.literal("The altar now holds: ").append(stack.getName()), true);
					return 1;
				}))
				.then(CommandManager.literal("buildentrance").executes(c -> {
					// the horned skull cave, built around where you stand, its face turned the way you look
					ServerPlayerEntity p = c.getSource().getPlayerOrThrow();
					var w = p.getEntityWorld();
					if (!(w instanceof net.minecraft.server.world.ServerWorld sw) || Sector.of(sw.getRegistryKey()) != null) {
						c.getSource().sendError(Text.literal("Stand in the overworld where the cave should be.")); return 0;
					}
					var t = sw.getStructureTemplateManager().getTemplate(net.minecraft.util.Identifier.of(MOD_ID, "entry/demons_maw"));
					if (t.isEmpty()) { c.getSource().sendError(Text.literal("The entrance build is missing from the mod.")); return 0; }
					var size = t.get().getSize();
					// the skull's face (its open jaw) is on the build's +z side: turn it to face the way you look
					var rot = switch (p.getHorizontalFacing()) {
						case SOUTH -> net.minecraft.util.BlockRotation.NONE;
						case WEST -> net.minecraft.util.BlockRotation.CLOCKWISE_90;
						case NORTH -> net.minecraft.util.BlockRotation.CLOCKWISE_180;
						default -> net.minecraft.util.BlockRotation.COUNTERCLOCKWISE_90;
					};
					var pivot = new net.minecraft.util.math.BlockPos(size.getX() / 2, 0, size.getZ() / 2);
					var at = p.getBlockPos().add(-pivot.getX(), 0, -pivot.getZ());
					var data = new net.minecraft.structure.StructurePlacementData().setRotation(rot).setPosition(pivot).setIgnoreEntities(true)
							.addProcessor(net.minecraft.structure.processor.BlockIgnoreStructureProcessor.IGNORE_STRUCTURE_BLOCKS);
					var box = t.get().calculateBoundingBox(data, at);
					// the land eased to meet it, the pond before its mouth, then the skull itself
					var guard = Shrine.shape(sw, box, p.getHorizontalFacing());
					t.get().place(sw, at, pivot, data, sw.getRandom(), 2);
					State st = State.get();
					st.shrineWorld = sw.getRegistryKey().getValue().toString();
					st.shrine = new int[]{guard.getMinX(), guard.getMinY(), guard.getMinZ(), guard.getMaxX(), guard.getMaxY(), guard.getMaxZ()};
					st.shrineCentre = new int[]{box.getCenter().getX(), box.getMinY(), box.getCenter().getZ()};
					State.save(sw.getServer());
					for (ServerPlayerEntity o : sw.getServer().getPlayerManager().getPlayerList()) Net.send(o, st.shrinePacket());
					c.getSource().sendFeedback(() -> Text.literal("The skull is built (" + box.getMinX() + " " + box.getMinY() + " " + box.getMinZ() + " to "
							+ box.getMaxX() + " " + box.getMaxY() + " " + box.getMaxZ() + "). Now mark its mouth with /purgatory entrance pos1 and pos2."), true);
					return 1;
				}))
				.then(CommandManager.literal("goto")
						.then(CommandManager.argument("sector", StringArgumentType.word()).suggests((c, b) -> {
							for (Sector s : Sector.values()) b.suggest(s.id);
							return b.buildFuture();
						}).executes(c -> {
							ServerPlayerEntity p = c.getSource().getPlayerOrThrow();
							Sector s = Sector.byId(StringArgumentType.getString(c, "sector"));
							if (s == null) { c.getSource().sendError(Text.literal("Unknown sector.")); return 0; }
							State.get().hold(p);
							p.changeGameMode(net.minecraft.world.GameMode.ADVENTURE);
							Run.goTo(p, s);
							return 1;
						})))
				.then(CommandManager.literal("nearest").executes(c -> {
					ServerPlayerEntity p = c.getSource().getPlayerOrThrow();
					if (!Run.inside(p)) { c.getSource().sendError(Text.literal("Only inside Purgatory.")); return 0; }
					double[] e = Exits.nearest(Run.seed(p.getEntityWorld()), p.getX(), p.getZ());
					c.getSource().sendFeedback(() -> Text.literal("Nearest exit: " + (int) e[0] + " " + (int) e[1]
							+ " (" + (int) Math.hypot(e[0] - p.getX(), e[1] - p.getZ()) + " blocks)"), false);
					return 1;
				}))
				.then(CommandManager.literal("note").executes(c -> {
					ServerPlayerEntity p = c.getSource().getPlayerOrThrow();
					Sector s = Sector.of(p.getEntityWorld().getRegistryKey());
					if (s == null) { c.getSource().sendError(Text.literal("Only inside Purgatory.")); return 0; }
					int[] n = Notes.pos(s, Run.seed(p.getEntityWorld()));
					c.getSource().sendFeedback(() -> Text.literal("This sector's note is at " + n[0] + " " + n[1]), false);
					return 1;
				}))
				.then(CommandManager.literal("storm").executes(c -> {
					ServerPlayerEntity p = c.getSource().getPlayerOrThrow();
					Storms st = Storms.of(Sector.of(p.getEntityWorld().getRegistryKey()));
					if (st == null) { c.getSource().sendError(Text.literal("No storms here.")); return 0; }
					st.forceStart(p.getEntityWorld());
					return 1;
				}))
				.then(CommandManager.literal("exit").executes(c -> {
					ServerPlayerEntity p = c.getSource().getPlayerOrThrow();
					if (Run.inside(p)) Run.throwOut(p, null);
					return 1;
				}))
		));
	}

	/** Inside Purgatory, or within the skull's ground. */
	public static boolean guarded(net.minecraft.world.World world, BlockPos pos) {
		if (Sector.of(world.getRegistryKey()) != null) return true;
		return State.get().inShrine(world.getRegistryKey().getValue().toString(), pos);
	}

	public static boolean mayEdit(net.minecraft.entity.player.PlayerEntity p) {
		return p.isCreative() && p instanceof ServerPlayerEntity sp && sp.getEntityWorld().getServer().getPlayerManager().isOperator(sp.getPlayerConfigEntry());
	}

	private static boolean admin(ServerCommandSource src) {
		return CommandManager.<ServerCommandSource>requirePermissionLevel(CommandManager.GAMEMASTERS_CHECK).test(src);
	}
}
