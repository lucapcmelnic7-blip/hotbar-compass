package dev.defynex.purgatory;

import com.mojang.brigadier.arguments.StringArgumentType;
import dev.defynex.purgatory.gen.LakeGen;
import dev.defynex.purgatory.gen.RidgeGen;
import dev.defynex.purgatory.gen.SpreadGen;
import dev.defynex.purgatory.gen.WoodGen;
import dev.defynex.purgatory.entity.Entities;
import dev.defynex.purgatory.net.Net;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.block.Blocks;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

public class Purgatory implements ModInitializer {
	public static final String MOD_ID = "purgatory";
	public static final Logger LOGGER = LoggerFactory.getLogger("Purgatory");

	private record Task(long at, Runnable run) {}

	private static final List<Task> tasks = new ArrayList<>();
	private static MinecraftServer server;

	public static void later(int ticks, Runnable r) {
		if (server == null) return;
		tasks.add(new Task(server.getTicks() + ticks, r));
	}

	@Override
	public void onInitialize() {
		Registry.register(Registries.FEATURE, Identifier.of(MOD_ID, "still_water"), new LakeGen());
		Registry.register(Registries.FEATURE, Identifier.of(MOD_ID, "ridge"), new RidgeGen());
		Registry.register(Registries.FEATURE, Identifier.of(MOD_ID, "hollow_wood"), new WoodGen());
		Registry.register(Registries.FEATURE, Identifier.of(MOD_ID, "spread"), new SpreadGen());
		Entities.init();
		Net.register();
		ServerPlayNetworking.registerGlobalReceiver(Net.Answer.ID, (payload, ctx) -> Ferry.answer(ctx.player(), payload.id(), payload.choice()));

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
			Ferry.tick(s);
			Run.tick(s);
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, s) -> {
			ServerPlayerEntity p = handler.getPlayer();
			later(5, () -> {
				if (p.isDisconnected()) return;
				Sector sec = Sector.of(p.getEntityWorld().getRegistryKey());
				if (sec == null && State.get().held.containsKey(p.getUuid())) Run.throwOut(p, null);
				else if (sec != null) Run.music(p, sec.music);
			});
		});
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
			if (!(entity instanceof ServerPlayerEntity p) || !Run.inside(p)) return true;
			p.setHealth(p.getMaxHealth());
			later(1, () -> Run.throwOut(p, "Not worthy."));
			return false;
		});
		UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
			if (world.isClient() || !(player instanceof ServerPlayerEntity p)) return ActionResult.PASS;
			if (Sector.of(world.getRegistryKey()) != Sector.SPREAD) return ActionResult.PASS;
			BlockPos pos = hit.getBlockPos();
			if (!world.getBlockState(pos).isOf(Blocks.BARREL)) return ActionResult.PASS;
			double[] e = Sector.SPREAD.exit(((net.minecraft.server.world.ServerWorld) world).getSeed());
			if (Math.hypot(pos.getX() + 0.5 - e[0], pos.getZ() + 0.5 - e[1]) > 3) return ActionResult.PASS;
			Run.win(p);
			return ActionResult.SUCCESS;
		});
		CommandRegistrationCallback.EVENT.register((dispatcher, access, env) -> dispatcher.register(CommandManager.literal("purgatory")
				.then(CommandManager.literal("status").requires(Purgatory::admin).executes(c -> {
					State st = State.get();
					c.getSource().sendFeedback(() -> Text.literal("Purgatory: " + (st.closed ? "closed" : "open")
							+ (st.winner.isEmpty() ? "" : ", won by " + st.winnerName)
							+ (st.restSet ? ", ferry at " + (int) st.restX + " " + (int) st.restY + " " + (int) st.restZ + " with " + st.route.size() + " route points" : ", ferry not placed (use /purgatory ferry here)")
							+ ", " + st.held.size() + " inside"), false);
					return 1;
				}))
				.then(CommandManager.literal("open").requires(Purgatory::admin).executes(c -> {
					State st = State.get();
					st.closed = false;
					st.winner = "";
					st.winnerName = "";
					st.weaponGiven = false;
					State.save(c.getSource().getServer());
					c.getSource().sendFeedback(() -> Text.literal("Purgatory is open. The Ferryman returns at night."), true);
					return 1;
				}))
				.then(CommandManager.literal("close").requires(Purgatory::admin).executes(c -> {
					State.get().closed = true;
					State.save(c.getSource().getServer());
					Run.closeAll(c.getSource().getServer(), "Purgatory closes.");
					c.getSource().sendFeedback(() -> Text.literal("Purgatory is closed."), true);
					return 1;
				}))
				.then(CommandManager.literal("setweapon").requires(Purgatory::admin).executes(c -> {
					ServerPlayerEntity p = c.getSource().getPlayerOrThrow();
					var stack = p.getMainHandStack();
					if (stack.isEmpty()) { c.getSource().sendError(Text.literal("Hold the weapon in your main hand.")); return 0; }
					State.get().weapon = State.encode(c.getSource().getServer(), stack.copy());
					State.save(c.getSource().getServer());
					c.getSource().sendFeedback(() -> Text.literal("The barrel now holds: ").append(stack.getName()), true);
					return 1;
				}))
				.then(CommandManager.literal("ferry").requires(Purgatory::admin)
						.then(CommandManager.literal("here").executes(c -> {
							Ferry.moveHere(c.getSource().getPlayerOrThrow());
							c.getSource().sendFeedback(() -> Text.literal("The ferry will wait here, facing where you look. Now row the route: stand on each turn and run /purgatory ferry point, ending inside the cave."), false);
							return 1;
						}))
						.then(CommandManager.literal("point").executes(c -> {
							ServerPlayerEntity p = c.getSource().getPlayerOrThrow();
							State st = State.get();
							st.route.add(new double[]{p.getX(), Ferry.waterLine(p.getEntityWorld(), p.getX(), p.getY(), p.getZ()), p.getZ()});
							State.save(c.getSource().getServer());
							c.getSource().sendFeedback(() -> Text.literal("Route point " + st.route.size() + " added. The last point is where the screen goes black."), false);
							return 1;
						}))
						.then(CommandManager.literal("undo").executes(c -> {
							State st = State.get();
							if (!st.route.isEmpty()) st.route.remove(st.route.size() - 1);
							State.save(c.getSource().getServer());
							c.getSource().sendFeedback(() -> Text.literal("Route now has " + st.route.size() + " points."), false);
							return 1;
						}))
						.then(CommandManager.literal("go").executes(c -> {
							ServerPlayerEntity p = c.getSource().getPlayerOrThrow();
							Ferry.board(p);
							return 1;
						})))
				.then(CommandManager.literal("goto").requires(Purgatory::admin)
						.then(CommandManager.argument("sector", StringArgumentType.word()).executes(c -> {
							ServerPlayerEntity p = c.getSource().getPlayerOrThrow();
							Sector s = Sector.byId(StringArgumentType.getString(c, "sector"));
							if (s == null) { c.getSource().sendError(Text.literal("Sectors: still_water, ridge, hollow_wood, spread")); return 0; }
							State.get().hold(p);
							p.changeGameMode(net.minecraft.world.GameMode.ADVENTURE);
							Run.goTo(p, s);
							return 1;
						})))
				.then(CommandManager.literal("exit").requires(Purgatory::admin).executes(c -> {
					ServerPlayerEntity p = c.getSource().getPlayerOrThrow();
					if (Run.inside(p)) Run.throwOut(p, null);
					return 1;
				}))
		));
	}

	private static boolean admin(ServerCommandSource src) {
		return CommandManager.<ServerCommandSource>requirePermissionLevel(CommandManager.GAMEMASTERS_CHECK).test(src);
	}
}
