package dev.defynex.worldsmith;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import dev.defynex.worldsmith.net.Net;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.command.CommandSource;
import net.minecraft.item.BlockItem;
import net.minecraft.item.BucketItem;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;

public class Worldsmith implements ModInitializer {
	public static final String MOD_ID = "worldsmith";
	public static final Logger LOGGER = LoggerFactory.getLogger("Worldsmith");

	private record Task(long at, Runnable run) {}

	private static final List<Task> tasks = new ArrayList<>();
	private static MinecraftServer server;
	private static final Map<String, Long> deleteConfirm = new HashMap<>();

	public static void later(int ticks, Runnable r) {
		if (server != null) tasks.add(new Task(server.getTicks() + ticks, r));
	}

	@Override
	public void onInitialize() {
		Net.register();
		dev.defynex.worldsmith.fx.Content.register();

		ServerLifecycleEvents.SERVER_STARTED.register(s -> {
			server = s;
			Dims.start(s);
			dev.defynex.worldsmith.fx.Nodes.start(s);
			dev.defynex.worldsmith.build.Tools.start(s);
			Sounds.scan(s);
			String smoke = System.getenv("WORLDSMITH_SMOKE");
			if (smoke != null) Smoke.run(s, smoke);
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(s -> {
			for (ServerPlayerEntity p : s.getPlayerManager().getPlayerList()) PlayerData.of(p).save(p);
			dev.defynex.worldsmith.build.Tools.stop();
			dev.defynex.worldsmith.fx.Nodes.stop();
			Dims.stop();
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
			Dims.tick(s);
			Players.tick(s);
			dev.defynex.worldsmith.fx.Nodes.tick(s);
			dev.defynex.worldsmith.fx.Wand.tick(s);
			dev.defynex.worldsmith.build.Tools.tick(s);
			Sounds.tick(s);
		});
		ServerChunkEvents.CHUNK_LOAD.register(Dims::onChunkLoad);
		ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register((p, from, to) -> {
			Players.refresh(p);
			dev.defynex.worldsmith.fx.Nodes.onArrive(p);
		});
		ServerPlayerEvents.AFTER_RESPAWN.register((oldP, newP, alive) -> later(1, () -> { if (!newP.isDisconnected()) Players.refresh(newP); }));
		ServerPlayConnectionEvents.JOIN.register((handler, sender, s) -> {
			ServerPlayerEntity p = handler.getPlayer();
			later(2, () -> {
				if (p.isDisconnected()) return;
				Players.refresh(p);
				Sounds.announce(p);
				dev.defynex.worldsmith.fx.Nodes.onArrive(p);
			});
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, s) -> {
			ServerPlayerEntity p = handler.getPlayer();
			PlayerData.of(p).save(p);
			PlayerData.forget(p.getUuid());
			Sounds.forget(p.getUuid());
			dev.defynex.worldsmith.fx.Nodes.forget(p.getUuid());
			dev.defynex.worldsmith.fx.Wand.forget(p.getUuid());
			dev.defynex.worldsmith.build.Tools.forget(p.getUuid());
		});
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) ->
				!(entity instanceof ServerPlayerEntity p) || Players.allowDeath(p));
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (!(entity instanceof ServerPlayerEntity victim) || !(source.getAttacker() instanceof ServerPlayerEntity)) return true;
			DimSettings d = Dims.of(victim.getEntityWorld());
			return d == null || d.pvp;
		});
		PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, be) -> {
			if (!(player instanceof ServerPlayerEntity p)) return true;
			DimSettings d = Dims.of(world);
			return d == null || !d.protect || !Players.rulesApply(p);
		});
		// the brush: right-click paints where you look (far away too), sneak + right-click opens its settings
		UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
			if (!player.getStackInHand(hand).isOf(dev.defynex.worldsmith.fx.Content.BRUSH)) return ActionResult.PASS;
			if (!world.isClient() && player instanceof ServerPlayerEntity p) useBrush(p);
			return ActionResult.SUCCESS;
		});
		net.fabricmc.fabric.api.event.player.UseItemCallback.EVENT.register((player, world, hand) -> {
			if (!player.getStackInHand(hand).isOf(dev.defynex.worldsmith.fx.Content.BRUSH)) return ActionResult.PASS;
			if (!world.isClient() && player instanceof ServerPlayerEntity p) useBrush(p);
			return ActionResult.SUCCESS;
		});
		net.fabricmc.fabric.api.event.player.AttackBlockCallback.EVENT.register((player, world, hand, pos, dir) ->
				player.getStackInHand(hand).isOf(dev.defynex.worldsmith.fx.Content.BRUSH) ? ActionResult.SUCCESS : ActionResult.PASS);
		// the wand: left-click = corner 1, right-click = corner 2, sneak + right-click = effects on this block
		net.fabricmc.fabric.api.event.player.AttackBlockCallback.EVENT.register((player, world, hand, pos, dir) -> {
			if (!player.getStackInHand(hand).isOf(dev.defynex.worldsmith.fx.Content.WAND)) return ActionResult.PASS;
			if (!world.isClient() && player instanceof ServerPlayerEntity p && Players.isBuilder(p)) dev.defynex.worldsmith.fx.Wand.corner(p, pos, true);
			return ActionResult.SUCCESS;
		});
		UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
			if (!player.getStackInHand(hand).isOf(dev.defynex.worldsmith.fx.Content.WAND)) return ActionResult.PASS;
			if (!world.isClient() && player instanceof ServerPlayerEntity p && Players.isBuilder(p)) {
				if (p.isSneaking()) dev.defynex.worldsmith.fx.Wand.open(p, "block", hit.getBlockPos());
				else dev.defynex.worldsmith.fx.Wand.corner(p, hit.getBlockPos(), false);
			}
			return ActionResult.SUCCESS;
		});
		net.fabricmc.fabric.api.event.player.UseItemCallback.EVENT.register((player, world, hand) -> {
			if (!player.getStackInHand(hand).isOf(dev.defynex.worldsmith.fx.Content.WAND)) return ActionResult.PASS;
			if (!world.isClient() && player instanceof ServerPlayerEntity p && Players.isBuilder(p)) {
				if (p.isSneaking()) dev.defynex.worldsmith.build.ToolNet.sendState(p, true);
				else dev.defynex.worldsmith.fx.Wand.open(p, "zone", null);
			}
			return ActionResult.SUCCESS;
		});
		UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
			if (!world.isClient() && player instanceof ServerPlayerEntity p && hand == net.minecraft.util.Hand.MAIN_HAND)
				dev.defynex.worldsmith.fx.Nodes.onClick(p.getEntityWorld(), p, hit.getBlockPos());
			return ActionResult.PASS;
		});
		UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
			if (world.isClient() || !(player instanceof ServerPlayerEntity p)) return ActionResult.PASS;
			DimSettings d = Dims.of(world);
			if (d == null || !d.protect || !Players.rulesApply(p)) return ActionResult.PASS;
			var item = p.getStackInHand(hand).getItem();
			return item instanceof BlockItem || item instanceof BucketItem ? ActionResult.FAIL : ActionResult.PASS;
		});

		ServerPlayNetworking.registerGlobalReceiver(Net.Update.ID, (payload, ctx) -> {
			ServerPlayerEntity p = ctx.player();
			if (!Players.isBuilder(p)) return;
			try {
				String err = Dims.update(payload.id(), DimSettings.fromJson(payload.json()));
				if (err != null) p.sendMessage(Text.literal(err).formatted(Formatting.RED), false);
			} catch (Exception e) {
				p.sendMessage(Text.literal("Could not apply those settings: " + e.getMessage()).formatted(Formatting.RED), false);
			}
		});
		ServerPlayNetworking.registerGlobalReceiver(Net.Action.ID, (payload, ctx) -> action(ctx.player(), payload.action(), payload.id(), payload.arg()));
		ServerPlayNetworking.registerGlobalReceiver(Net.ToolCmd.ID, (payload, ctx) -> dev.defynex.worldsmith.build.ToolNet.receive(ctx.player(), payload.op(), payload.settings(), payload.arg()));
		ServerPlayNetworking.registerGlobalReceiver(Net.NodeSave.ID, (payload, ctx) -> dev.defynex.worldsmith.fx.Wand.save(ctx.player(), payload.dim(), payload.json()));
		ServerPlayNetworking.registerGlobalReceiver(Net.NodeCmd.ID, (payload, ctx) -> dev.defynex.worldsmith.fx.Wand.command(ctx.player(), payload.dim(), payload.id(), payload.cmd()));
		ServerPlayNetworking.registerGlobalReceiver(Net.SoundRequest.ID, (payload, ctx) -> Sounds.request(ctx.player(), payload.hash()));

		CommandRegistrationCallback.EVENT.register((dispatcher, access, env) -> {
			var root = CommandManager.literal("ws").requires(Worldsmith::builder);
			SuggestionProvider<ServerCommandSource> ids = (c, b) -> CommandSource.suggestMatching(Dims.all().stream().map(d -> d.id), b);
			SuggestionProvider<ServerCommandSource> templates = (c, b) -> CommandSource.suggestMatching(
					Arrays.stream(DimSettings.Template.values()).map(t -> t.name().toLowerCase(Locale.ROOT)), b);
			root.then(CommandManager.literal("list").executes(c -> { list(c.getSource()); return 1; }));
			root.then(CommandManager.literal("edit").executes(c -> { openEditor(c.getSource().getPlayerOrThrow(), true); return 1; }));
			root.then(CommandManager.literal("brush").executes(c -> {
				c.getSource().getPlayerOrThrow().getInventory().insertStack(new net.minecraft.item.ItemStack(dev.defynex.worldsmith.fx.Content.BRUSH));
				return 1;
			}));
			root.then(CommandManager.literal("tools").executes(c -> { dev.defynex.worldsmith.build.ToolNet.sendState(c.getSource().getPlayerOrThrow(), true); return 1; }));
			for (String op : new String[]{"undo", "redo", "clear", "copy", "cut", "paste", "smooth", "overlay", "stack", "move"})
				root.then(CommandManager.literal(op).executes(c -> tool(c.getSource().getPlayerOrThrow(), op, null, "")));
			for (String op : new String[]{"fill", "walls", "outline"})
				root.then(CommandManager.literal(op).then(CommandManager.argument("blocks", com.mojang.brigadier.arguments.StringArgumentType.greedyString())
						.executes(c -> tool(c.getSource().getPlayerOrThrow(), op, com.mojang.brigadier.arguments.StringArgumentType.getString(c, "blocks"), ""))));
			root.then(CommandManager.literal("replace").then(CommandManager.argument("from", com.mojang.brigadier.arguments.StringArgumentType.string())
					.then(CommandManager.argument("to", com.mojang.brigadier.arguments.StringArgumentType.greedyString()).executes(c -> {
						var p = c.getSource().getPlayerOrThrow();
						var t = dev.defynex.worldsmith.build.Tools.settings(p.getUuid());
						t.mask = dev.defynex.worldsmith.build.ToolSettings.MaskMode.ONLY;
						t.maskBlocks = new java.util.ArrayList<>();
						for (var e : dev.defynex.worldsmith.build.ToolSettings.parsePattern(com.mojang.brigadier.arguments.StringArgumentType.getString(c, "from"))) t.maskBlocks.add(e.block);
						return tool(p, "replace", com.mojang.brigadier.arguments.StringArgumentType.getString(c, "to"), "");
					}))));
			for (String shape : new String[]{"sphere", "dome", "cube", "cylinder", "cone", "pyramid", "torus"})
				root.then(CommandManager.literal(shape).then(CommandManager.argument("radius", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 64))
						.then(CommandManager.argument("blocks", com.mojang.brigadier.arguments.StringArgumentType.greedyString()).executes(c -> {
							var p = c.getSource().getPlayerOrThrow();
							var t = dev.defynex.worldsmith.build.Tools.settings(p.getUuid());
							t.shape = dev.defynex.worldsmith.build.ToolSettings.Shape.valueOf(shape.toUpperCase(java.util.Locale.ROOT));
							t.radius = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "radius");
							t.sanitize();
							return tool(p, "shape", com.mojang.brigadier.arguments.StringArgumentType.getString(c, "blocks"), "");
						}))));
			root.then(CommandManager.literal("rotate").executes(c -> tool(c.getSource().getPlayerOrThrow(), "rotate", null, "right")));
			root.then(CommandManager.literal("schematic")
					.then(CommandManager.literal("save").then(CommandManager.argument("name", com.mojang.brigadier.arguments.StringArgumentType.word())
							.executes(c -> tool(c.getSource().getPlayerOrThrow(), "save_schematic", null, com.mojang.brigadier.arguments.StringArgumentType.getString(c, "name")))))
					.then(CommandManager.literal("load").then(CommandManager.argument("name", com.mojang.brigadier.arguments.StringArgumentType.word())
							.executes(c -> tool(c.getSource().getPlayerOrThrow(), "load_schematic", null, com.mojang.brigadier.arguments.StringArgumentType.getString(c, "name"))))));
			root.then(CommandManager.literal("wand").executes(c -> {
				var p = c.getSource().getPlayerOrThrow();
				p.getInventory().insertStack(new net.minecraft.item.ItemStack(dev.defynex.worldsmith.fx.Content.WAND));
				return 1;
			}));
			root.then(CommandManager.literal("effects").executes(c -> { dev.defynex.worldsmith.fx.Wand.open(c.getSource().getPlayerOrThrow(), "all", null); return 1; }));
			root.then(CommandManager.literal("test").executes(c -> { Players.toggleTest(c.getSource().getPlayerOrThrow()); return 1; }));
			root.then(CommandManager.literal("setspawn").executes(c -> { action(c.getSource().getPlayerOrThrow(), "setspawn", "", ""); return 1; }));
			root.then(CommandManager.literal("leave").executes(c -> { Players.sendBack(c.getSource().getPlayerOrThrow(), null); return 1; }));
			root.then(CommandManager.literal("sounds").executes(c -> {
				Sounds.scan(c.getSource().getServer());
				for (ServerPlayerEntity p : c.getSource().getServer().getPlayerManager().getPlayerList()) Sounds.announce(p);
				c.getSource().sendFeedback(() -> Text.literal(Sounds.all().size() + " sounds in " + Sounds.dir(c.getSource().getServer())), false);
				return 1;
			}));
			root.then(CommandManager.literal("create")
					.then(CommandManager.argument("id", StringArgumentType.word())
							.executes(c -> create(c, "void"))
							.then(CommandManager.argument("template", StringArgumentType.word()).suggests(templates)
									.executes(c -> create(c, StringArgumentType.getString(c, "template"))))));
			root.then(CommandManager.literal("clone")
					.then(CommandManager.argument("from", StringArgumentType.word()).suggests(ids)
							.then(CommandManager.argument("to", StringArgumentType.word()).executes(c -> reply(c.getSource(),
									Dims.cloneDim(StringArgumentType.getString(c, "from"), StringArgumentType.getString(c, "to")), "Cloned.")))));
			root.then(CommandManager.literal("delete")
					.then(CommandManager.argument("id", StringArgumentType.word()).suggests(ids).executes(c -> {
						String id = StringArgumentType.getString(c, "id");
						Long at = deleteConfirm.get(id);
						long now = c.getSource().getServer().getTicks();
						if (at == null || now - at > 200) {
							deleteConfirm.put(id, now);
							c.getSource().sendFeedback(() -> Text.literal("This deletes " + id + " and everything built in it. Run the same command again within 10 seconds to confirm.").formatted(Formatting.GOLD), false);
							return 0;
						}
						deleteConfirm.remove(id);
						return reply(c.getSource(), Dims.delete(id), "Deleted " + id + ".");
					})));
			root.then(CommandManager.literal("tp")
					.then(CommandManager.argument("id", StringArgumentType.word()).suggests(ids).executes(c -> {
						DimSettings d = Dims.get(StringArgumentType.getString(c, "id"));
						if (d == null) { c.getSource().sendError(Text.literal("No such dimension")); return 0; }
						Players.toSpawn(c.getSource().getPlayerOrThrow(), d);
						return 1;
					})));
			root.then(CommandManager.literal("info")
					.then(CommandManager.argument("id", StringArgumentType.word()).suggests(ids).executes(c -> {
						DimSettings d = Dims.get(StringArgumentType.getString(c, "id"));
						if (d == null) { c.getSource().sendError(Text.literal("No such dimension")); return 0; }
						c.getSource().sendFeedback(() -> Text.literal(d.toJson()), false);
						return 1;
					})));
			root.then(CommandManager.literal("set")
					.then(CommandManager.argument("id", StringArgumentType.word()).suggests(ids)
							.then(CommandManager.argument("key", StringArgumentType.word()).suggests((c, b) -> {
										JsonObject o = JsonParser.parseString(new DimSettings().toJson()).getAsJsonObject();
										return CommandSource.suggestMatching(o.keySet(), b);
									})
									.then(CommandManager.argument("value", StringArgumentType.greedyString()).executes(Worldsmith::set)))));
			dispatcher.register(root);
			dispatcher.register(CommandManager.literal("worldsmith").requires(Worldsmith::builder).redirect(dispatcher.getRoot().getChild("ws")));
		});
	}

	static boolean builder(ServerCommandSource src) {
		return CommandManager.GAMEMASTERS_CHECK.allows(src.getPermissions());
	}

	private static int reply(ServerCommandSource src, String err, String ok) {
		if (err != null) { src.sendError(Text.literal(err)); return 0; }
		src.sendFeedback(() -> Text.literal(ok).formatted(Formatting.GREEN), true);
		refreshEditors(src.getServer());
		return 1;
	}

	private static int create(CommandContext<ServerCommandSource> c, String template) {
		DimSettings.Template t;
		try { t = DimSettings.Template.valueOf(template.toUpperCase(Locale.ROOT)); }
		catch (IllegalArgumentException e) { c.getSource().sendError(Text.literal("Templates: " + Arrays.toString(DimSettings.Template.values()).toLowerCase(Locale.ROOT))); return 0; }
		String id = StringArgumentType.getString(c, "id");
		return reply(c.getSource(), Dims.create(id, t), "Created " + DimSettings.cleanId(id) + ". Go there with /ws tp " + DimSettings.cleanId(id));
	}

	private static int set(CommandContext<ServerCommandSource> c) {
		String id = StringArgumentType.getString(c, "id"), key = StringArgumentType.getString(c, "key"), value = StringArgumentType.getString(c, "value");
		DimSettings d = Dims.get(id);
		if (d == null) { c.getSource().sendError(Text.literal("No such dimension")); return 0; }
		JsonObject o = JsonParser.parseString(d.toJson()).getAsJsonObject();
		if (!o.has(key)) { c.getSource().sendError(Text.literal("Unknown setting " + key)); return 0; }
		JsonElement cur = o.get(key);
		try {
			if (cur.isJsonPrimitive() && cur.getAsJsonPrimitive().isNumber()) {
				String v = value.startsWith("#") ? String.valueOf(Integer.parseInt(value.substring(1), 16)) : value;
				o.addProperty(key, Double.parseDouble(v));
			} else if (cur.isJsonPrimitive() && cur.getAsJsonPrimitive().isBoolean()) o.addProperty(key, Boolean.parseBoolean(value));
			else {
				String old = cur.getAsString();
				boolean isEnum = !old.isEmpty() && old.equals(old.toUpperCase(Locale.ROOT)) && !old.contains(":");
				o.addProperty(key, isEnum ? value.toUpperCase(Locale.ROOT) : value);
			}
			DimSettings n = DimSettings.fromJson(o.toString());
			return reply(c.getSource(), Dims.update(id, n), key + " = " + JsonParser.parseString(n.toJson()).getAsJsonObject().get(key));
		} catch (Exception e) {
			c.getSource().sendError(Text.literal("Bad value for " + key + ": " + value));
			return 0;
		}
	}

	private static void list(ServerCommandSource src) {
		if (Dims.all().isEmpty()) { src.sendFeedback(() -> Text.literal("No dimensions yet. /ws create <name> [template]"), false); return; }
		for (DimSettings d : Dims.all()) {
			int n = Dims.world(d.id) == null ? 0 : Dims.world(d.id).getPlayers().size();
			src.sendFeedback(() -> Text.literal(" " + d.id + "  ").formatted(Formatting.GOLD).append(Text.literal(d.name + " (" + d.template.name().toLowerCase(Locale.ROOT) + ", " + n + " inside)").formatted(Formatting.GRAY)), false);
		}
	}

	// ------------------------------------------------------------------ editor

	public static void openEditor(ServerPlayerEntity p, boolean open) {
		JsonArray a = new JsonArray();
		for (DimSettings d : Dims.all()) a.add(JsonParser.parseString(d.toJson()));
		DimSettings cur = Dims.of(p.getEntityWorld());
		Net.send(p, new Net.Editor(a.toString(), cur == null ? "" : cur.id, Sounds.json(), open));
	}

	static void refreshEditors(MinecraftServer s) {
		for (ServerPlayerEntity p : s.getPlayerManager().getPlayerList()) if (Players.isBuilder(p)) openEditor(p, false);
	}

	private static void action(ServerPlayerEntity p, String action, String id, String arg) {
		if (!Players.isBuilder(p)) {
			p.sendMessage(Text.literal("Worldsmith tools are for operators. Turn on cheats in singleplayer, or /op yourself on a server.").formatted(Formatting.RED), false);
			return;
		}
		MinecraftServer s = p.getEntityWorld().getServer();
		String err = null;
		switch (action) {
			case "edit" -> { openEditor(p, true); return; }
			case "test" -> { Players.toggleTest(p); return; }
			case "create" -> {
				DimSettings.Template t;
				try { t = DimSettings.Template.valueOf(arg); } catch (Exception e) { t = DimSettings.Template.VOID; }
				err = Dims.create(id, t);
			}
			case "clone" -> err = Dims.cloneDim(id, arg);
			case "delete" -> err = Dims.delete(id);
			case "tp" -> {
				DimSettings d = Dims.get(id);
				if (d != null) Players.toSpawn(p, d);
			}
			case "leave" -> Players.sendBack(p, null);
			case "setspawn" -> {
				DimSettings d = Dims.of(p.getEntityWorld());
				if (d == null) { err = "Stand inside the dimension to set its spawn."; break; }
				DimSettings n = d.copy();
				n.spawnX = p.getX(); n.spawnY = p.getY(); n.spawnZ = p.getZ(); n.spawnYaw = p.getYaw(); n.spawnPitch = p.getPitch();
				err = Dims.update(d.id, n);
				if (err == null) p.sendMessage(Text.literal("Spawn set.").formatted(Formatting.GREEN), true);
			}
			case "rescan" -> {
				Sounds.scan(s);
				for (ServerPlayerEntity o : s.getPlayerManager().getPlayerList()) Sounds.announce(o);
			}
			default -> { return; }
		}
		if (err != null) p.sendMessage(Text.literal(err).formatted(Formatting.RED), false);
		refreshEditors(s);
	}

	private static void useBrush(ServerPlayerEntity p) {
		if (!Players.isBuilder(p)) { p.sendMessage(Text.literal("The brush is for operators.").formatted(Formatting.RED), true); return; }
		if (p.isSneaking()) { dev.defynex.worldsmith.build.ToolNet.sendState(p, true); return; }
		String err = dev.defynex.worldsmith.build.Tools.brush(p, null);
		if (err != null) p.sendMessage(Text.literal(err).formatted(Formatting.RED), true);
	}

	private static int tool(ServerPlayerEntity p, String op, String blocks, String arg) {
		var t = dev.defynex.worldsmith.build.Tools.settings(p.getUuid());
		if (blocks != null) {
			var pat = dev.defynex.worldsmith.build.ToolSettings.parsePattern(blocks);
			if (!pat.isEmpty()) t.pattern = new java.util.ArrayList<>(pat);
			t.sanitize();
		}
		String err = dev.defynex.worldsmith.build.Tools.run(p, op, arg);
		if (err != null) { p.sendMessage(Text.literal(err).formatted(Formatting.RED), false); return 0; }
		return 1;
	}
}
