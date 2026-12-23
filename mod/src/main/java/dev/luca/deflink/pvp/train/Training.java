package dev.luca.deflink.pvp.train;

import com.mojang.authlib.GameProfile;
import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.config.Config;
import dev.luca.deflink.pvp.Fights;
import dev.luca.deflink.team.Streaks;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.s2c.play.PlayerListS2CPacket;
import net.minecraft.network.packet.s2c.play.PlayerRemoveS2CPacket;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.resource.DataConfiguration;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameMode;
import net.minecraft.world.gen.GeneratorOptions;
import net.minecraft.world.gen.WorldPresets;
import net.minecraft.world.level.LevelInfo;
import net.minecraft.world.rule.GameRule;
import net.minecraft.world.rule.GameRules;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The training room: its own world with an arena, a bot, kits and rounds. Everything here runs only in that world. */
public final class Training {
	private Training() {}

	public static final String WORLD = "Deflink Training", BOT = "TrainingBot";
	private static final UUID BOT_ID = UUID.nameUUIDFromBytes("deflink:training-bot".getBytes(StandardCharsets.UTF_8));
	private static final int Y = -60, R = 22;
	public static final String[] LEVELS = {"New", "Easy", "Good", "Strong", "Brutal"}, ARMOR = {"Iron", "Diamond", "Netherite"};

	/** What the HUD shows. */
	public static volatile int won, lost, round, level = 2;
	private enum Stage { OFF, READY, FIGHT, OVER }
	private static volatile Stage stage = Stage.OFF;
	private static volatile int timer;
	private static volatile boolean restart, startIt;

	/** Server side. */
	private static Bot bot;
	private static final Map<String, Integer> LAYOUT = new HashMap<>();
	private static Style laidOut;

	public static boolean inside() {
		MinecraftClient mc = MinecraftClient.getInstance();
		return mc.getServer() != null && ours(mc.getServer());
	}
	private static boolean ours(MinecraftServer s) { return s.getSaveProperties().getLevelName().equals(WORLD); }

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(s -> { if (bfLeft > 0) { bots(s.getOverworld()); return; } if (stage != Stage.OFF || startIt) try { tick(s); } catch (Exception e) { DeflinkClient.LOGGER.error("Training room", e); stage = Stage.OFF; } });
		ServerLifecycleEvents.SERVER_STOPPING.register(s -> { stage = Stage.OFF; bot = null; });
		ServerLivingEntityEvents.ALLOW_DEATH.register((e, src, amount) -> {
			if (stage == Stage.OFF || !(e instanceof ServerPlayerEntity p) || e == bot || !ours(p.getEntityWorld().getServer())) return true;
			// no death screen here: the round is over and the next one starts
			p.setHealth(p.getMaxHealth());
			if (stage == Stage.FIGHT) { over(false); MinecraftClient.getInstance().execute(Fights::died); }
			return false;
		});
	}

	// ------------------------------------------------------------------ getting there

	/** Test: leave and come back even when already there. */
	public static boolean comeBack;

	/** Opens the training world, making it the first time. */
	public static void open(Screen back) {
		MinecraftClient mc = MinecraftClient.getInstance();
		startIt = true;
		won = lost = round = 0;
		if (inside() && !comeBack) { restart = true; mc.setScreen(null); return; }
		if (mc.world != null) {
			// the world I'm in has to be saved and closed completely first
			closing = mc.getServer();
			pending = true;
			mc.disconnect(net.minecraft.client.world.ClientWorld.QUITTING_MULTIPLAYER_TEXT);
			return;
		}
		start(mc);
	}

	private static MinecraftServer closing;
	private static boolean pending;

	private static void start(MinecraftClient mc) {
		var loader = mc.createIntegratedServerLoader();
		if (mc.getLevelStorage().levelExists(WORLD)) { loader.start(WORLD, () -> mc.setScreen(new TitleScreen())); return; }
		GameRules rules = new GameRules(DataConfiguration.SAFE_MODE.enabledFeatures());
		for (GameRule<Boolean> g : List.of(GameRules.ADVANCE_TIME, GameRules.ADVANCE_WEATHER, GameRules.DO_MOB_SPAWNING, GameRules.ANNOUNCE_ADVANCEMENTS, GameRules.SHOW_DEATH_MESSAGES, GameRules.LOCATOR_BAR, GameRules.DO_TILE_DROPS, GameRules.ENTITY_DROPS)) rules.setValue(g, false, null);
		rules.setValue(GameRules.KEEP_INVENTORY, true, null);
		rules.setValue(GameRules.DO_IMMEDIATE_RESPAWN, true, null);
		rules.setValue(GameRules.FIRE_SPREAD_RADIUS_AROUND_PLAYER, 0, null);
		loader.createAndStart(WORLD, new LevelInfo(WORLD, GameMode.SURVIVAL, false, Difficulty.NORMAL, true, rules, DataConfiguration.SAFE_MODE), new GeneratorOptions(7, false, false), WorldPresets::createTestOptions, new TitleScreen());
	}

	/** Start over with the current settings. */
	public static void again() { won = lost = round = 0; restart = true; startIt = true; }

	public static void stop() { stage = Stage.OFF; startIt = false; }

	// ------------------------------------------------------------------ rounds

	private static void tick(MinecraftServer s) {
		if (!ours(s)) { startIt = false; stage = Stage.OFF; return; }
		if (s.getPlayerManager().getPlayerList().isEmpty()) return;
		ServerPlayerEntity p = s.getPlayerManager().getPlayerList().get(0);
		ServerWorld w = s.getOverworld();
		if (startIt || restart) {
			startIt = false;
			restart = false;
			if (p.age < 5) { startIt = true; return; }
			arena(w, true);
			next(w, p);
			return;
		}
		timer--;
		switch (stage) {
			case READY -> {
				if (timer > 0) return;
				stage = Stage.FIGHT;
				if (bot != null) bot.fighting = true;
				p.setInvulnerable(false);
			}
			case FIGHT -> {
				if (bot == null || bot.isRemoved() || !bot.isAlive()) { over(true); return; }
				// nobody leaves the arena
				for (ServerPlayerEntity q : new ServerPlayerEntity[]{p, bot}) if (q.getY() < Y - 12 || Math.abs(q.getX()) > R + 3 || Math.abs(q.getZ()) > R + 3) q.requestTeleport(q == p ? 0.5 : 1.5, Y + 0.5, q == p ? -6 : 6);
			}
			case OVER -> { if (timer <= 0) next(w, p); }
			default -> {}
		}
	}

	private static void over(boolean iWon) {
		if (stage != Stage.FIGHT) return;
		stage = Stage.OVER;
		timer = 60;
		if (iWon) won++; else lost++;
		if (bot != null) bot.fighting = false;
		Config c = Config.get();
		// "Auto" keeps it close: up after a win, down after a loss
		if (c.trainLevel == 0) level = Math.max(1, Math.min(5, level + (iWon ? 1 : -1)));
		String key = c.trainStyle + "|" + (c.trainLevel == 0 ? "auto" : c.trainLevel);
		int[] best = {won, lost};
		MinecraftClient.getInstance().execute(() -> {
			Streaks.show(iWon ? "ROUND WON" : "ROUND LOST", best[0] + " : " + best[1], iWon ? 0xFF6FE08A : 0xFFFF6B5E, false);
			int[] r = c.trainScore.computeIfAbsent(key, k -> new int[2]);
			r[iWon ? 0 : 1]++;
			Config.save();
		});
	}

	private static void next(ServerWorld w, ServerPlayerEntity p) {
		Config c = Config.get();
		Style st = Style.values()[Math.max(0, Math.min(Style.values().length - 1, c.trainStyle))];
		if (c.trainLevel > 0) level = c.trainLevel;
		remember(p, st);
		remove(w);
		for (Entity e : w.getOtherEntities(p, new Box(-R - 8, Y - 20, -R - 8, R + 8, Y + 60, R + 8))) if (!(e instanceof ServerPlayerEntity)) e.discard();
		if (round > 0 && (st == Style.CRYSTALS || st == Style.CARTS || st == Style.MACE)) arena(w, false);
		round++;
		p.changeGameMode(GameMode.SURVIVAL);
		fresh(p);
		kit(p, st, c.trainArmor, false);
		p.requestTeleport(0.5, Y, -8.5);
		p.networkHandler.requestTeleport(0.5, Y, -8.5, 0, 0);
		p.setInvulnerable(true);
		Bot b = new Bot(w, new GameProfile(BOT_ID, BOT), st, level);
		b.refreshPositionAndAngles(0.5, Y, 9.5, 180, 0);
		b.setHeadYaw(180);
		b.interactionManager.changeGameMode(GameMode.SURVIVAL);
		fresh(b);
		kit(b, st, c.trainArmor, true);
		b.against(p);
		w.getServer().getPlayerManager().sendToAll(PlayerListS2CPacket.entryFromPlayer(List.of(b)));
		w.onPlayerConnected(b);
		bot = b;
		stage = Stage.READY;
		timer = 60;
	}

	private static void fresh(ServerPlayerEntity p) {
		p.clearStatusEffects();
		p.setHealth(p.getMaxHealth());
		p.setAbsorptionAmount(0);
		p.getHungerManager().setFoodLevel(20);
		p.getHungerManager().setSaturationLevel(10);
		p.extinguish();
		p.fallDistance = 0;
		p.getItemCooldownManager().update();
	}

	private static void remove(ServerWorld w) {
		Bot b = bot;
		bot = null;
		if (b == null) return;
		w.getServer().getPlayerManager().sendToAll(new PlayerRemoveS2CPacket(List.of(b.getUuid())));
		w.removePlayer(b, Entity.RemovalReason.DISCARDED);
	}

	// ------------------------------------------------------------------ bots against each other (for testing how strong they are)

	private static Bot one, two;
	private static int bfSum, bf1, bf2, bfLeft, bfTicks, bfRound, l1, l2;
	private static Style bfStyle;

	public static boolean botFight(Style st, int a, int b, int rounds) { stage = Stage.OFF; bfStyle = st; l1 = a; l2 = b; bf1 = bf2 = bfSum = bfTicks = bfRound = 0; bfLeft = rounds; startIt = false; return true; }
	public static boolean botFightOn() { return bfLeft > 0; }
	public static int[] botFightScore() { return new int[]{bf1, bf2, bfSum}; }

	private static Bot duelist(ServerWorld w, String n, int lv, double z) {
		Bot b = new Bot(w, new GameProfile(UUID.nameUUIDFromBytes(n.getBytes(StandardCharsets.UTF_8)), n), bfStyle, lv);
		b.refreshPositionAndAngles(0.5 + (bfLeft & 1), Y, z, z < 0 ? 0 : 180, 0);
		b.interactionManager.changeGameMode(GameMode.SURVIVAL);
		fresh(b);
		kit(b, bfStyle, 0, true);
		w.getServer().getPlayerManager().sendToAll(PlayerListS2CPacket.entryFromPlayer(List.of(b)));
		w.onPlayerConnected(b);
		b.fighting = true;
		return b;
	}

	private static void bots(ServerWorld w) {
		if (one == null) {
			arena(w, false);
			for (ServerPlayerEntity p : w.getServer().getPlayerManager().getPlayerList()) { p.setInvulnerable(true); p.requestTeleport(0.5, Y + 12, -18); }
			one = duelist(w, "BotOne", l1, -6.5);
			two = duelist(w, "BotTwo", l2, 7.5);
			one.against(two);
			two.against(one);
			bfRound = 0;
			return;
		}
		bfTicks++;
		// swords and axes need nothing from the world: many ticks at once
		if (bfStyle == Style.SWORD || bfStyle == Style.AXE) for (int i = 0; i < 60 && one.isAlive() && two.isAlive(); i++) {
			bfRound++;
			for (Bot q : new Bot[]{one, two}) { q.resetPosition(); q.age++; q.tick(); }
		}
		boolean a = !one.isAlive() || one.isRemoved(), b = !two.isAlive() || two.isRemoved();
		if (!a && !b && ++bfRound < 6000) return;
		bfSum += bfRound;
		if (a && !b) bf2++;
		if (b && !a) bf1++;
		w.getServer().getPlayerManager().sendToAll(new PlayerRemoveS2CPacket(List.of(one.getUuid(), two.getUuid())));
		w.removePlayer(one, Entity.RemovalReason.DISCARDED);
		w.removePlayer(two, Entity.RemovalReason.DISCARDED);
		one = two = null;
		bfLeft--;
	}

	// ------------------------------------------------------------------ kits

	private static ItemStack item(ServerWorld w, Item i, int n, Object... ench) {
		ItemStack s = new ItemStack(i, n);
		var reg = w.getRegistryManager().getOrThrow(RegistryKeys.ENCHANTMENT);
		for (int k = 0; k < ench.length; k += 2) {
			@SuppressWarnings("unchecked") RegistryKey<Enchantment> e = (RegistryKey<Enchantment>) ench[k];
			s.addEnchantment(reg.getOrThrow(e), (Integer) ench[k + 1]);
		}
		return s;
	}

	private static void kit(ServerPlayerEntity p, Style st, int armor, boolean isBot) {
		ServerWorld w = p.getEntityWorld();
		p.getInventory().clear();
		Item[][] a = {{Items.IRON_HELMET, Items.IRON_CHESTPLATE, Items.IRON_LEGGINGS, Items.IRON_BOOTS}, {Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE, Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS}, {Items.NETHERITE_HELMET, Items.NETHERITE_CHESTPLATE, Items.NETHERITE_LEGGINGS, Items.NETHERITE_BOOTS}};
		EquipmentSlot[] es = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
		int t = Math.max(0, Math.min(2, armor));
		boolean boom = st == Style.CRYSTALS || st == Style.CARTS;
		for (int i = 0; i < 4; i++) {
			ItemStack s = boom && i == 2 ? item(w, a[t][i], 1, Enchantments.BLAST_PROTECTION, 4, Enchantments.UNBREAKING, 3) : t == 0 && !boom ? item(w, a[t][i], 1) : item(w, a[t][i], 1, Enchantments.PROTECTION, t == 1 ? 2 : 4, Enchantments.UNBREAKING, 3);
			if (i == 3 && st == Style.MACE) s.addEnchantment(w.getRegistryManager().getOrThrow(RegistryKeys.ENCHANTMENT).getOrThrow(Enchantments.FEATHER_FALLING), 4);
			p.equipStack(es[i], s);
		}
		Item[] sw = {Items.IRON_SWORD, Items.DIAMOND_SWORD, Items.NETHERITE_SWORD}, ax = {Items.IRON_AXE, Items.DIAMOND_AXE, Items.NETHERITE_AXE};
		ItemStack sword = t == 0 ? item(w, sw[t], 1) : item(w, sw[t], 1, Enchantments.SHARPNESS, t == 1 ? 3 : 5, Enchantments.UNBREAKING, 3);
		ItemStack tot = new ItemStack(Items.TOTEM_OF_UNDYING);
		int n = 0;
		ItemStack[] bar = switch (st) {
			case SWORD -> new ItemStack[]{sword, new ItemStack(Items.GOLDEN_APPLE, 6), new ItemStack(Items.COOKED_BEEF, 32)};
			case AXE -> new ItemStack[]{sword, t == 0 ? item(w, ax[t], 1) : item(w, ax[t], 1, Enchantments.SHARPNESS, t == 1 ? 2 : 4), new ItemStack(Items.GOLDEN_APPLE, 6), new ItemStack(Items.COOKED_BEEF, 32)};
			case MACE -> new ItemStack[]{item(w, Items.MACE, 1, Enchantments.DENSITY, 3, Enchantments.UNBREAKING, 3), sword, new ItemStack(Items.WIND_CHARGE, 64), new ItemStack(Items.ENDER_PEARL, 16), new ItemStack(Items.GOLDEN_APPLE, 16), new ItemStack(Items.COOKED_BEEF, 32), tot.copy(), tot.copy(), tot.copy()};
			case CRYSTALS -> new ItemStack[]{sword, new ItemStack(Items.END_CRYSTAL, 64), new ItemStack(Items.OBSIDIAN, 64), new ItemStack(Items.ENDER_PEARL, 16), new ItemStack(Items.GOLDEN_APPLE, 32), item(w, Items.NETHERITE_PICKAXE, 1, Enchantments.EFFICIENCY, 5), new ItemStack(Items.RESPAWN_ANCHOR, 16), new ItemStack(Items.GLOWSTONE, 64), tot.copy(), tot.copy(), tot.copy(), tot.copy(), tot.copy(), new ItemStack(Items.END_CRYSTAL, 64), new ItemStack(Items.OBSIDIAN, 64)};
			case CARTS -> isBot ? new ItemStack[]{sword, new ItemStack(Items.GOLDEN_APPLE, 16), new ItemStack(Items.ENDER_PEARL, 16), tot.copy(), tot.copy(), tot.copy(), tot.copy()}
					: new ItemStack[]{sword, new ItemStack(Items.RAIL, 64), new ItemStack(Items.TNT_MINECART), item(w, Items.BOW, 1, Enchantments.FLAME, 1, Enchantments.POWER, 1), item(w, Items.CROSSBOW, 1, Enchantments.QUICK_CHARGE, 3), new ItemStack(Items.FLINT_AND_STEEL), new ItemStack(Items.GOLDEN_APPLE, 16), new ItemStack(Items.ENDER_PEARL, 16), tot.copy(), tot.copy(), tot.copy(), new ItemStack(Items.ARROW, 64),
						new ItemStack(Items.TNT_MINECART), new ItemStack(Items.TNT_MINECART), new ItemStack(Items.TNT_MINECART), new ItemStack(Items.TNT_MINECART), new ItemStack(Items.TNT_MINECART), new ItemStack(Items.TNT_MINECART), new ItemStack(Items.TNT_MINECART), new ItemStack(Items.TNT_MINECART), new ItemStack(Items.TNT_MINECART)};
		};
		if (st == Style.AXE) p.equipStack(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
		else if (st != Style.SWORD) p.equipStack(EquipmentSlot.OFFHAND, tot.copy());
		boolean[] used = new boolean[36];
		// your own order from the last round first
		Map<String, Integer> seen = new HashMap<>();
		List<ItemStack> rest = new java.util.ArrayList<>();
		for (ItemStack s : bar) {
			String k = Registries.ITEM.getId(s.getItem()) + "#" + seen.merge(Registries.ITEM.getId(s.getItem()).toString(), 1, Integer::sum);
			Integer at = isBot ? null : LAYOUT.get(k);
			if (at != null && at < 36 && !used[at]) { used[at] = true; p.getInventory().setStack(at, s); } else rest.add(s);
		}
		for (ItemStack s : rest) { while (n < 36 && used[n]) n++; if (n < 36) { used[n] = true; p.getInventory().setStack(n, s); } }
		p.playerScreenHandler.sendContentUpdates();
	}

	/** Where you like your things: kept for the next round. */
	private static void remember(ServerPlayerEntity p, Style st) {
		if (laidOut != st) { LAYOUT.clear(); laidOut = st; return; }
		Map<String, Integer> seen = new HashMap<>();
		for (int i = 0; i < 36; i++) {
			ItemStack s = p.getInventory().getStack(i);
			if (!s.isEmpty()) LAYOUT.put(Registries.ITEM.getId(s.getItem()) + "#" + seen.merge(Registries.ITEM.getId(s.getItem()).toString(), 1, Integer::sum), i);
		}
	}

	// ------------------------------------------------------------------ the arena

	/** Floor, a wall with lamps, pillars. walls false = only the ground and what was built on it. */
	private static void arena(ServerWorld w, boolean walls) {
		BlockPos.Mutable p = new BlockPos.Mutable();
		int f = 2 | 16; // tell the client, don't let neighbours react
		for (int x = -R - 1; x <= R + 1; x++) for (int z = -R - 1; z <= R + 1; z++) {
			boolean edge = Math.abs(x) == R + 1 || Math.abs(z) == R + 1;
			if (edge && !walls) continue;
			for (int y = Y - 4; y < Y; y++) {
				BlockState s;
				double d = Math.hypot(x, z);
				if (y < Y - 1) s = y == Y - 4 ? Blocks.BEDROCK.getDefaultState() : Blocks.DEEPSLATE.getDefaultState();
				else if (Math.abs(d - 6) < 0.5 || Math.abs(d - 15) < 0.5) s = Blocks.POLISHED_DEEPSLATE.getDefaultState();
				else if (d < 1.2) s = Blocks.CHISELED_DEEPSLATE.getDefaultState();
				else s = (Math.floorMod(x, 6) == 0 || Math.floorMod(z, 6) == 0 ? Blocks.SMOOTH_STONE : Blocks.STONE_BRICKS).getDefaultState();
				set(w, p.set(x, y, z), s, f);
			}
			for (int y = Y; y < Y + (walls ? 14 : 9); y++) {
				BlockState s = Blocks.AIR.getDefaultState();
				if (edge) {
					int k = Math.floorMod(Math.abs(x) == R + 1 ? z : x, 6), h = y - Y;
					s = h > 5 ? Blocks.BARRIER.getDefaultState() : k == 0 ? (h == 3 ? Blocks.SEA_LANTERN : Blocks.POLISHED_DEEPSLATE).getDefaultState() : h == 5 ? Blocks.DEEPSLATE_TILES.getDefaultState() : h == 0 ? Blocks.DEEPSLATE_TILES.getDefaultState() : Blocks.DEEPSLATE_BRICKS.getDefaultState();
				}
				set(w, p.set(x, y, z), s, f);
			}
		}
		if (walls) w.setTimeOfDay(6000);
	}

	private static void set(ServerWorld w, BlockPos p, BlockState s, int f) { if (w.getBlockState(p) != s) w.setBlockState(p, s, f); }

	// ------------------------------------------------------------------ on the screen

	/** Recipes and advancements have no place here. */
	public static void tickClient(MinecraftClient mc) {
		if (pending && mc.world == null && (closing == null || !closing.getThread().isAlive())) { pending = false; closing = null; start(mc); return; }
	 if (stage != Stage.OFF && mc.world != null && inside()) mc.getToastManager().clear(); }

	public static void render(net.minecraft.client.gui.DrawContext ctx) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (stage == Stage.OFF || mc.player == null || mc.options.hudHidden || !inside()) return;
		int w = ctx.getScaledWindowWidth(), cx = w / 2;
		var tr = mc.textRenderer;
		Style st = Style.values()[Math.max(0, Math.min(Style.values().length - 1, Config.get().trainStyle))];
		String t = "You " + won + "  :  " + lost + " Bot", sub = st.name + "  ·  " + LEVELS[level - 1] + (Config.get().trainLevel == 0 ? " (auto)" : "") + "  ·  round " + round;
		int bw = Math.max(tr.getWidth(t), tr.getWidth(sub)) + 16;
		ctx.fill(cx - bw / 2, 4, cx + bw / 2, 29, 0xA0101014);
		ctx.fill(cx - bw / 2, 28, cx + bw / 2, 29, dev.luca.deflink.ui.Theme.ACC | 0xFF000000);
		ctx.drawText(tr, t, cx - tr.getWidth(t) / 2, 7, 0xFFFFFFFF, true);
		ctx.drawText(tr, sub, cx - tr.getWidth(sub) / 2, 18, 0xFFB4B6BE, false);
		if (stage == Stage.READY && timer > 0) {
			String n = String.valueOf((timer + 19) / 20);
			float s = 4 + (timer % 20) / 20f;
			var m = ctx.getMatrices();
			m.pushMatrix();
			m.translate(cx, ctx.getScaledWindowHeight() * 0.32f);
			m.scale(s, s);
			ctx.drawText(tr, n, -tr.getWidth(n) / 2, -4, 0xFFFFFFFF, true);
			m.popMatrix();
		}
	}
}
