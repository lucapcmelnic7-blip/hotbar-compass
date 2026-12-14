package dev.luca.purgatory;

import com.mojang.brigadier.arguments.StringArgumentType;
import dev.luca.purgatory.gen.LakeGen;
import dev.luca.purgatory.gen.RidgeGen;
import dev.luca.purgatory.gen.SpreadGen;
import dev.luca.purgatory.gen.WoodGen;
import dev.luca.purgatory.net.MusicPayload;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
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
		PayloadTypeRegistry.playS2C().register(MusicPayload.ID, MusicPayload.CODEC);

		ServerLifecycleEvents.SERVER_STARTED.register(s -> {
			server = s;
			State.load(s);
			for (Sector sec : Sector.values()) {
				if (s.getWorld(sec.key) == null) LOGGER.error("Missing dimension {}", sec.key.getValue());
			}
			Ferry.ensureLake(s);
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
		UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
			if (world.isClient() || !Ferry.isFerryman(entity) || !(player instanceof ServerPlayerEntity p)) return ActionResult.PASS;
			Ferry.talk(p);
			return ActionResult.SUCCESS;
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
				.then(CommandManager.literal("board").executes(c -> {
					ServerPlayerEntity p = c.getSource().getPlayer();
					if (p != null) Ferry.board(p);
					return 1;
				}))
				.then(CommandManager.literal("status").requires(Purgatory::admin).executes(c -> {
					State st = State.get();
					c.getSource().sendFeedback(() -> Text.literal("Purgatory: " + (st.closed ? "closed" : "open")
							+ (st.winner.isEmpty() ? "" : ", won by " + st.winnerName)
							+ (st.lakeBuilt ? ", lake at " + st.lakeX + " " + st.lakeY + " " + st.lakeZ : ", no lake")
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
				.then(CommandManager.literal("movelake").requires(Purgatory::admin).executes(c -> {
					ServerPlayerEntity p = c.getSource().getPlayerOrThrow();
					Ferry.build(p.getEntityWorld().getServer().getOverworld(), p.getBlockX(), p.getBlockY(), p.getBlockZ() + 30);
					c.getSource().sendFeedback(() -> Text.literal("Lake built here (skull to the north)."), true);
					return 1;
				}))
				.then(CommandManager.literal("tolake").requires(Purgatory::admin).executes(c -> {
					ServerPlayerEntity p = c.getSource().getPlayerOrThrow();
					State st = State.get();
					p.teleport(p.getEntityWorld().getServer().getOverworld(), st.lakeX + 0.5, st.lakeY + 2, st.lakeZ + 22.5, java.util.Set.of(), 180f, 0f, true);
					return 1;
				}))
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
