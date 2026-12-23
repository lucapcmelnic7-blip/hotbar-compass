package dev.luca.deflink.pvp.train;

import com.mojang.authlib.GameProfile;
import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.config.Config;
import dev.luca.deflink.pvp.Fights;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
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
import net.minecraft.world.World;
import net.minecraft.world.gen.GeneratorOptions;
import net.minecraft.world.gen.WorldPresets;
import net.minecraft.world.level.LevelInfo;
import net.minecraft.world.rule.GameRule;
import net.minecraft.world.rule.GameRules;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** The training room: its own world with five arenas, the bots, kits and rounds. Everything here runs only in that world. */
public final class Training {
	private Training() {}

	public static final String WORLD = "Deflink Training";
	public static final String[] LEVELS = {"New", "Easy", "Good", "Strong", "Brutal"}, GEAR = {"The kit's", "Iron", "Diamond", "Netherite"};

	/** What the HUD shows. */
	public static volatile int won, lost, round, level = 2;
	public static volatile Cast cast = Cast.EMBER;
	public static volatile Play play = Play.RUSHER;
	private enum Stage { OFF, BUILD, READY, FIGHT, OVER }
	private static volatile Stage stage = Stage.OFF;
	private static volatile int timer;
	private static volatile float built;
	private static volatile boolean restart, startIt, go;

	/** The last round, for the screen after it. */
	public record Result(boolean won, int ticks, int myHits, int botHits, int botSwings, int botCrits, float left) {}
	public static volatile Result result;

	/** Server side. */
	private static Bot bot;
	private static int fought;
	private static final Map<String, Integer> LAYOUT = new HashMap<>();
	private static Style laidOut;
	private static final Random RND = new Random();
	private static Memory memory = new Memory();

	public static boolean inside() {
		MinecraftClient mc = MinecraftClient.getInstance();
		return mc.getServer() != null && ours(mc.getServer());
	}
	private static boolean ours(MinecraftServer s) { return s.getSaveProperties().getLevelName().equals(WORLD); }
	public static boolean fighting() { return stage == Stage.FIGHT; }
	public static boolean over() { return stage == Stage.OVER; }
	public static Style style() { return Style.values()[Math.max(0, Math.min(Style.values().length - 1, Config.get().trainStyle))]; }

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(s -> {
			if (bfLeft > 0) { bots(s.getOverworld()); return; }
			if (stage != Stage.OFF || startIt) try { tick(s); } catch (Exception e) { DeflinkClient.LOGGER.error("Training room", e); stage = Stage.OFF; }
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(s -> { stage = Stage.OFF; bot = null; one = two = null; canvas = null; ready = null; drawing = null; CHANGED.clear(); });
		ServerLivingEntityEvents.ALLOW_DEATH.register((e, src, amount) -> {
			if (stage == Stage.OFF || !(e instanceof ServerPlayerEntity p) || e == bot || !ours(p.getEntityWorld().getServer())) return true;
			// no death screen here: the round is over
			p.setHealth(p.getMaxHealth());
			if (stage == Stage.FIGHT) { over(p, false); MinecraftClient.getInstance().execute(Fights::died); }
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
		memory = new Memory();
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
		rules.setValue(GameRules.RANDOM_TICK_SPEED, 0, null);
		loader.createAndStart(WORLD, new LevelInfo(WORLD, GameMode.SURVIVAL, false, Difficulty.NORMAL, true, rules, DataConfiguration.SAFE_MODE), new GeneratorOptions(7, false, false), WorldPresets::createTestOptions, new TitleScreen());
	}

	/** Start over with the current settings. */
	public static void again() { won = lost = round = 0; memory = new Memory(); restart = true; startIt = true; }
	/** The next round, after you've seen how the last one went. */
	public static void nextRound() { go = true; }

	public static void stop() { stage = Stage.OFF; startIt = false; }

	// ------------------------------------------------------------------ the arena

	private static Canvas canvas;
	private static Style standing, ready;
	private static CompletableFuture<Canvas> drawing;
	private static final LongOpenHashSet CHANGED = new LongOpenHashSet();
	private static boolean healing;
	private static long t0Build;

	/** Every block that changes in the arena, to be put back after the round. */
	public static void changed(World w, BlockPos p) { if (!healing && canvas != null && (stage == Stage.FIGHT || stage == Stage.OVER || bfLeft > 0) && w instanceof ServerWorld) CHANGED.add(p.asLong()); }

	private static final double[] NOWHERE = {0, 0, 40};
	private static double[] mid = NOWHERE;
	/** {x, z, radius} of the ground you fight on. */
	static double[] middle() { return mid; }
	private static int floor() { return canvas == null ? -60 : canvas.oy; }

	/** Draws the map (beside the game) and writes it into the world, a bit every tick. True when it stands. */
	private static boolean build(ServerWorld w, Style st) {
		if (ready == st) return true;
		if (canvas == null || standing != st) {
			if (drawing == null) { standing = st; canvas = null; CHANGED.clear(); t0Build = System.currentTimeMillis(); drawing = CompletableFuture.supplyAsync(() -> Maps.draw(st)); built = 0; }
			if (standing != st) { drawing = null; return false; }
			if (!drawing.isDone()) return false;
			canvas = drawing.join();
			drawing = null;
			Maps.Info i = Maps.INFO[st.ordinal()];
			canvas.ox = 1024 * (st.ordinal() + 1);
			canvas.oz = 0;
			canvas.oy = i.ground() > 0 ? i.ground() : -64 - i.low();
			mid = new double[]{canvas.ox + 0.5, canvas.oz + 0.5, i.radius()};
			force(w, true);
		}
		healing = true;
		long t0 = System.nanoTime();
		boolean done = false;
		while (!done && System.nanoTime() - t0 < 42_000_000) done = canvas.write(w, 9000);
		healing = false;
		built = canvas.progress();
		if (!done) return false;
		force(w, false);
		ready = st;
		DeflinkClient.LOGGER.info("Arena {} stands after {} ms", st, System.currentTimeMillis() - t0Build);
		return true;
	}

	private static void force(ServerWorld w, boolean on) {
		for (int x = canvas.ox - canvas.r >> 4; x <= canvas.ox + canvas.r >> 4; x++) for (int z = canvas.oz - canvas.r >> 4; z <= canvas.oz + canvas.r >> 4; z++) w.setChunkForced(x, z, on);
	}

	private static void heal(ServerWorld w) {
		healing = true;
		BlockPos.Mutable p = new BlockPos.Mutable();
		for (int again = 0; again < 2; again++) for (long l : CHANGED.toLongArray()) canvas.heal(w, p.set(l));
		CHANGED.clear();
		healing = false;
	}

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
			w.getGameRules().setValue(GameRules.RANDOM_TICK_SPEED, 0, s);
			speed(s, 100);
			stage = Stage.BUILD;
			built = 0;
		}
		timer--;
		switch (stage) {
			case BUILD -> {
				// out of the way while it goes up
				if (bot != null) remove(w);
				p.setInvulnerable(true);
				p.changeGameMode(GameMode.ADVENTURE);
				if (ready != style() && (Math.abs(p.getX()) > 40 || Math.abs(p.getZ()) > 40 || p.getY() > -50)) tp(p, 0.5, -60, 0.5, 0);
				if (build(w, style())) next(w, p);
			}
			case READY -> {
				if (timer > 0) return;
				stage = Stage.FIGHT;
				fought = 0;
				myHits = 0;
				if (bot != null) bot.fighting = true;
				p.setInvulnerable(false);
				speed(s, Config.get().trainSpeed);
			}
			case FIGHT -> {
				fought++;
				if (bot == null || bot.isRemoved() || !bot.isAlive()) { over(p, true); return; }
				// nobody leaves the arena
				for (ServerPlayerEntity q : new ServerPlayerEntity[]{p, bot}) if (q.getY() < canvas.oy + canvas.low - 4 || Math.hypot(q.getX() - mid[0], q.getZ() - mid[1]) > mid[2] + 2.6) back(q, q == p);
			}
			case OVER -> {
				if (bot != null && bot.isAlive() && timer > -40) bot.setSneaking((timer / 4 & 1) == 0 && timer < 40 && timer > 8);
				if (go || Config.get().trainAuto && timer <= 0) next(w, p);
			}
			default -> {}
		}
	}

	private static void speed(MinecraftServer s, int percent) { float f = 20f * percent / 100; if (Math.abs(s.getTickManager().getTickRate() - f) > 0.01f) s.getTickManager().setTickRate(f); }

	private static double ground(double x, double z) { int y = canvas.top2((int) Math.floor(x) - canvas.ox, (int) Math.floor(z) - canvas.oz, 12); return canvas.oy + Math.max(y, -1) + 1; }
	private static void tp(ServerPlayerEntity p, double x, double y, double z, float yaw) {
		p.setVelocity(net.minecraft.util.math.Vec3d.ZERO);
		if (p instanceof Bot) { p.refreshPositionAndAngles(x, y, z, yaw, 0); p.setHeadYaw(yaw); return; }
		p.networkHandler.requestTeleport(x, y, z, yaw, 0);
	}
	private static void back(ServerPlayerEntity p, boolean me) { double z = mid[1] + (me ? -9 : 9); p.fallDistance = 0; tp(p, mid[0], ground(mid[0], z), z, me ? 0 : 180); }

	private static int myHits;

	/** Test: I hit the bot so hard that it's over. */
	public static void finishIt() {
		MinecraftServer s = MinecraftClient.getInstance().getServer();
		s.execute(() -> { ServerPlayerEntity p = s.getPlayerManager().getPlayerList().get(0); bot.timeUntilRegen = 0; bot.damage(s.getOverworld(), s.getOverworld().getDamageSources().playerAttack(p), 5000); });
	}

	/** For pictures: puts me somewhere in the arena, floating. */
	public static void camera(double x, double y, double z, float yaw, float pitch) {
		MinecraftServer s = MinecraftClient.getInstance().getServer();
		s.execute(() -> { ServerPlayerEntity p = s.getPlayerManager().getPlayerList().get(0); stage = Stage.OFF; if (bot != null) remove(s.getOverworld()); p.changeGameMode(GameMode.SPECTATOR); p.networkHandler.requestTeleport(mid[0] + x, canvas.oy + y, mid[1] + z, yaw, pitch); });
	}

	private static void over(ServerPlayerEntity p, boolean iWon) {
		if (stage != Stage.FIGHT) return;
		stage = Stage.OVER;
		go = false;
		timer = 60;
		speed(p.getEntityWorld().getServer(), 100);
		p.setInvulnerable(true);
		p.extinguish();
		if (iWon) won++; else lost++;
		Config c = Config.get();
		if (bot != null) {
			bot.fighting = false;
			result = new Result(iWon, fought, 0, bot.hits, bot.swings, bot.crits, iWon ? p.getHealth() + p.getAbsorptionAmount() : bot.health());
			if (iWon) result = new Result(true, fought, 0, bot.hits, bot.swings, bot.crits, p.getHealth() + p.getAbsorptionAmount());
		}
		// "Auto" keeps it close: up after a win, down after a loss
		if (c.trainLevel == 0) level = Math.max(1, Math.min(5, level + (iWon ? 1 : -1)));
		String key = c.trainStyle + "|" + (c.trainLevel == 0 ? "auto" : c.trainLevel);
		MinecraftClient.getInstance().execute(() -> {
			Fights.end();
			overAt = System.currentTimeMillis();
			int[] r = c.trainScore.computeIfAbsent(key, k -> new int[2]);
			r[iWon ? 0 : 1]++;
			Config.save();
		});
	}
	/** Client: when the round ended, until the screen about it opens. */
	private static long overAt;

	/** Rounds ahead (+) or behind for this bot. */
	static int lead(Bot b) { return b == bot ? Math.max(-3, Math.min(3, lost - won)) : 0; }

	private static void next(ServerWorld w, ServerPlayerEntity p) {
		Config c = Config.get();
		Style st = style();
		if (ready != st) { stage = Stage.BUILD; return; }
		go = false;
		if (c.trainLevel > 0) level = c.trainLevel;
		remember(p, st);
		remove(w);
		clear(w, p);
		heal(w);
		w.setTimeOfDay(Maps.INFO[st.ordinal()].time());
		round++;
		p.changeGameMode(GameMode.SURVIVAL);
		fresh(p);
		kit(p, st, c.trainGear, false);
		back(p, true);
		p.setInvulnerable(true);
		// who comes in: the one you picked, or somebody else than last time
		Cast who;
		if (c.trainBot > 0) who = Cast.values()[Math.min(Cast.values().length, c.trainBot) - 1];
		else do who = Cast.values()[RND.nextInt(Cast.values().length)]; while (who == cast || c.trainPlay > 0 && who.play != Play.values()[Math.min(5, c.trainPlay) - 1]);
		play = c.trainPlay > 0 ? Play.values()[Math.min(5, c.trainPlay) - 1] : who.play;
		cast = who;
		Bot b = new Bot(w, new GameProfile(who.id, who.name), st, play, level - 1);
		b.only = only(st);
		b.dummy = c.trainDummy;
		b.ping = Math.round(c.trainPing / 50f);
		b.mem = memory;
		for (String l : who.likes) memory.first(l);
		enter(w, b);
		back(b, false);
		kit(b, st, c.trainGear, true);
		b.against(p);
		bot = b;
		stage = Stage.READY;
		timer = 60;
	}

	private static Tech only(Style st) { Tech t = Tech.named(Config.get().trainTech); return t == null || t.style != st ? null : t; }

	private static void enter(ServerWorld w, Bot b) {
		b.refreshPositionAndAngles(mid[0], floor(), mid[1], 180, 0);
		b.interactionManager.changeGameMode(GameMode.SURVIVAL);
		b.dressed();
		fresh(b);
		w.getServer().getPlayerManager().sendToAll(PlayerListS2CPacket.entryFromPlayer(List.of(b)));
		w.onPlayerConnected(b);
	}

	private static void clear(ServerWorld w, Entity but) {
		if (canvas == null) return;
		for (Entity e : w.getOtherEntities(but, new Box(canvas.ox - canvas.r, canvas.oy + canvas.low - 40, canvas.oz - canvas.r, canvas.ox + canvas.r, canvas.oy + canvas.high + 60, canvas.oz + canvas.r))) if (!(e instanceof ServerPlayerEntity)) e.discard();
	}

	private static void fresh(ServerPlayerEntity p) {
		p.clearStatusEffects();
		p.setHealth(p.getMaxHealth());
		p.setAbsorptionAmount(0);
		p.getHungerManager().setFoodLevel(20);
		p.getHungerManager().setSaturationLevel(10);
		p.extinguish();
		p.fallDistance = 0;
		p.setSneaking(false);
		if (p.isGliding()) p.stopGliding();
		for (Item i : new Item[]{Items.SHIELD, Items.ENDER_PEARL, Items.WIND_CHARGE}) { ItemStack s = i.getDefaultStack(); p.getItemCooldownManager().remove(p.getItemCooldownManager().getGroup(s)); }
	}

	private static void remove(ServerWorld w) {
		Bot b = bot;
		bot = null;
		if (b != null) leave(w, b);
	}
	private static void leave(ServerWorld w, Bot b) {
		w.getServer().getPlayerManager().sendToAll(new PlayerRemoveS2CPacket(List.of(b.getUuid())));
		w.removePlayer(b, Entity.RemovalReason.DISCARDED);
	}

	// ------------------------------------------------------------------ bots against each other (for testing how strong they are)

	private static Bot one, two;
	private static int bfSum, bf1, bf2, bfRound, bfAll;
	private static volatile int bfLeft;
	private static float l1, l2;
	private static Style bfStyle;
	private static Tech bfOnly;
	private static final int[][] bfHits = new int[2][3];
	private static final Map<Tech, Integer> bfDid = new java.util.EnumMap<>(Tech.class);

	public static void botFight(Style st, float a, float b, int rounds, Tech only) {
		stage = Stage.OFF; startIt = false;
		bfStyle = st; l1 = a; l2 = b; bfOnly = only;
		bf1 = bf2 = bfSum = bfRound = 0;
		for (int[] h : bfHits) java.util.Arrays.fill(h, 0);
		bfDid.clear();
		bfAll = rounds;
		bfLeft = rounds;
	}
	public static boolean botFightOn() { return bfLeft > 0; }
	public static String botFightScore() {
		StringBuilder s = new StringBuilder(bf1 + " to " + bf2 + ", " + bfSum / 20 / Math.max(1, bfAll) + " s a round");
		for (int[] h : bfHits) s.append(", hits ").append(h[0]).append('/').append(h[1]).append(" (").append(100 * h[0] / Math.max(1, h[1])).append("%, crits ").append(100 * h[2] / Math.max(1, h[0])).append("%)");
		return s + " " + bfDid;
	}
	public static int[] botFightWins() { return new int[]{bf1, bf2}; }
	public static Map<Tech, Integer> botFightDid() { return bfDid; }

	private static Bot duelist(ServerWorld w, String n, float lv, double z) {
		Bot b = new Bot(w, new GameProfile(UUID.nameUUIDFromBytes(n.getBytes(StandardCharsets.UTF_8)), n), bfStyle, Play.values()[(bfLeft + (z < 0 ? 0 : 2 + bfLeft / 5)) % 5], lv);
		enter(w, b);
		b.refreshPositionAndAngles(mid[0] + (bfLeft & 1), ground(mid[0], mid[1] + z), mid[1] + z, z < 0 ? 0 : 180, 0);
		kit(b, bfStyle, 0, true);
		b.fighting = true;
		return b;
	}

	private static void bots(ServerWorld w) {
		ServerPlayerEntity me = w.getServer().getPlayerManager().getPlayerList().isEmpty() ? null : w.getServer().getPlayerManager().getPlayerList().get(0);
		if (ready != bfStyle) { if (bot != null) remove(w); if (build(w, bfStyle) && me != null) { me.changeGameMode(GameMode.SPECTATOR); tp(me, mid[0], floor() + 14, mid[1] - 20, 0); } return; }
		if (one == null) {
			clear(w, me);
			heal(w);
			one = duelist(w, "BotOne", l1, -6.5);
			two = duelist(w, "BotTwo", l2, 7.5);
			if (bfOnly != null) one.only = bfOnly;
			one.against(two);
			two.against(one);
			bfRound = 0;
			return;
		}
		// many ticks at once, with everything that flies around
		long t0 = System.nanoTime();
		for (int i = 0; i < 40 && one.isAlive() && two.isAlive() && System.nanoTime() - t0 < 60_000_000; i++) {
			bfRound++;
			if (i > 0) {
				for (Entity e : w.getOtherEntities(me, new Box(canvas.ox - canvas.r, canvas.oy + canvas.low - 40, canvas.oz - canvas.r, canvas.ox + canvas.r, canvas.oy + canvas.high + 60, canvas.oz + canvas.r), x -> !(x instanceof ServerPlayerEntity) && !(x instanceof net.minecraft.entity.ItemEntity))) { e.resetPosition(); e.age++; e.tick(); }
				for (Bot q : new Bot[]{one, two}) { q.resetPosition(); q.age++; q.tick(); }
			}
			for (Bot q : new Bot[]{one, two}) if (q.getY() < canvas.oy + canvas.low - 4 || Math.hypot(q.getX() - mid[0], q.getZ() - mid[1]) > mid[2] + 2.6) back(q, q == one);
		}
		boolean a = !one.isAlive() || one.isRemoved(), b = !two.isAlive() || two.isRemoved();
		if (!a && !b && bfRound < 4800) return;
		bfSum += bfRound;
		if (a && !b) bf2++;
		if (b && !a) bf1++;
		for (int i = 0; i < 2; i++) { Bot q = i == 0 ? one : two; bfHits[i][0] += q.hits; bfHits[i][1] += q.swings; bfHits[i][2] += q.crits; if (bfOnly == null || i == 0) q.did.forEach((t, n) -> bfDid.merge(t, n, Integer::sum)); }
		leave(w, one);
		leave(w, two);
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

	private static final Item[][] SUITS = {{Items.IRON_HELMET, Items.IRON_CHESTPLATE, Items.IRON_LEGGINGS, Items.IRON_BOOTS}, {Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE, Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS}, {Items.NETHERITE_HELMET, Items.NETHERITE_CHESTPLATE, Items.NETHERITE_LEGGINGS, Items.NETHERITE_BOOTS}};

	private static void kit(ServerPlayerEntity p, Style st, int gear, boolean isBot) {
		ServerWorld w = p.getEntityWorld();
		p.getInventory().clear();
		EquipmentSlot[] es = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
		int t = gear > 0 ? Math.min(2, gear - 1) : st == Style.MACE || st == Style.CRYSTALS ? 2 : 1;
		boolean boom = st == Style.CRYSTALS || st == Style.CARTS;
		for (int i = 0; i < 4; i++) {
			ItemStack s = switch (st) {
				case AXE -> item(w, SUITS[t][i], 1);
				case SWORD -> item(w, SUITS[t][i], 1, Enchantments.PROTECTION, 3, Enchantments.UNBREAKING, 3);
				default -> boom && i == 2 ? item(w, SUITS[t][i], 1, Enchantments.BLAST_PROTECTION, 4, Enchantments.UNBREAKING, 3) : item(w, SUITS[t][i], 1, Enchantments.PROTECTION, 4, Enchantments.UNBREAKING, 3);
			};
			if (i == 3 && (st == Style.MACE || boom)) s.addEnchantment(w.getRegistryManager().getOrThrow(RegistryKeys.ENCHANTMENT).getOrThrow(Enchantments.FEATHER_FALLING), 4);
			p.equipStack(es[i], s);
		}
		ItemStack tot = new ItemStack(Items.TOTEM_OF_UNDYING), apple = new ItemStack(Items.GOLDEN_APPLE, 16), pearls = new ItemStack(Items.ENDER_PEARL, 16);
		List<ItemStack> bar = new ArrayList<>();
		switch (st) {
			case SWORD -> bar.add(item(w, Items.DIAMOND_SWORD, 1, Enchantments.SHARPNESS, 5, Enchantments.UNBREAKING, 3));
			case AXE -> {
				bar.addAll(List.of(new ItemStack(Items.DIAMOND_AXE), new ItemStack(Items.DIAMOND_SWORD), new ItemStack(Items.CROSSBOW), new ItemStack(Items.BOW), new ItemStack(Items.ARROW, 6)));
				p.equipStack(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
			}
			case MACE -> {
				bar.addAll(List.of(item(w, Items.NETHERITE_SWORD, 1, Enchantments.SHARPNESS, 5, Enchantments.UNBREAKING, 3), item(w, Items.MACE, 1, Enchantments.DENSITY, 5, Enchantments.UNBREAKING, 3), item(w, Items.MACE, 1, Enchantments.BREACH, 4, Enchantments.UNBREAKING, 3), item(w, Items.MACE, 1, Enchantments.DENSITY, 2, Enchantments.WIND_BURST, 1, Enchantments.UNBREAKING, 3),
					new ItemStack(Items.WIND_CHARGE, 64), pearls, item(w, Items.NETHERITE_AXE, 1, Enchantments.SHARPNESS, 5), item(w, Items.SHIELD, 1, Enchantments.UNBREAKING, 3), apple,
					item(w, Items.ELYTRA, 1, Enchantments.UNBREAKING, 3), new ItemStack(Items.FIREWORK_ROCKET, 32), new ItemStack(Items.WIND_CHARGE, 64)));
				for (int i = 0; i < 4; i++) bar.add(tot.copy());
			}
			case CRYSTALS -> {
				bar.addAll(List.of(item(w, Items.NETHERITE_SWORD, 1, Enchantments.SHARPNESS, 5, Enchantments.KNOCKBACK, 1), new ItemStack(Items.OBSIDIAN, 64), new ItemStack(Items.END_CRYSTAL, 64), new ItemStack(Items.RESPAWN_ANCHOR, 64), new ItemStack(Items.GLOWSTONE, 64), pearls, apple, tot.copy(), item(w, Items.NETHERITE_PICKAXE, 1, Enchantments.EFFICIENCY, 5),
					new ItemStack(Items.OBSIDIAN, 64), new ItemStack(Items.END_CRYSTAL, 64), new ItemStack(Items.END_CRYSTAL, 64), new ItemStack(Items.GLOWSTONE, 64), item(w, Items.SHIELD, 1)));
				for (int i = 0; i < 8; i++) bar.add(tot.copy());
			}
			case CARTS -> {
				bar.addAll(List.of(item(w, Items.DIAMOND_SWORD, 1, Enchantments.SHARPNESS, 5), item(w, Items.BOW, 1, Enchantments.POWER, 5, Enchantments.FLAME, 1), new ItemStack(Items.RAIL, 64), new ItemStack(Items.TNT_MINECART), item(w, Items.CROSSBOW, 1, Enchantments.QUICK_CHARGE, 1), new ItemStack(Items.FLINT_AND_STEEL), pearls, apple, new ItemStack(Items.TNT_MINECART),
					new ItemStack(Items.ARROW, 64), item(w, Items.SHIELD, 1), item(w, Items.DIAMOND_AXE, 1)));
				for (int i = 0; i < 6; i++) bar.add(tot.copy());
				for (int i = 0; i < 18; i++) bar.add(new ItemStack(Items.TNT_MINECART));
			}
		}
		if (st != Style.SWORD && st != Style.AXE) p.equipStack(EquipmentSlot.OFFHAND, tot.copy());
		boolean[] used = new boolean[36];
		int n = 0;
		// your own order from the last round first
		Map<String, Integer> seen = new HashMap<>();
		List<ItemStack> rest = new ArrayList<>();
		for (ItemStack s : bar) {
			String k = key(s, seen);
			Integer at = isBot ? null : LAYOUT.get(k);
			if (at != null && at < 36 && !used[at]) { used[at] = true; p.getInventory().setStack(at, s); } else rest.add(s);
		}
		for (ItemStack s : rest) { while (n < 36 && used[n]) n++; if (n < 36) { used[n] = true; p.getInventory().setStack(n, s); } }
		p.getInventory().setSelectedSlot(0);
		p.playerScreenHandler.sendContentUpdates();
	}

	private static String key(ItemStack s, Map<String, Integer> seen) {
		String k = Registries.ITEM.getId(s.getItem()).toString();
		if (s.isOf(Items.MACE)) for (var e : s.getEnchantments().getEnchantments()) k += "/" + e.getIdAsString(); // three maces, three places
		return k + "#" + seen.merge(k, 1, Integer::sum);
	}

	/** Where you like your things: kept for the next round. */
	private static void remember(ServerPlayerEntity p, Style st) {
		if (laidOut != st) { LAYOUT.clear(); laidOut = st; return; }
		Map<String, Integer> seen = new HashMap<>();
		for (int i = 0; i < 36; i++) { ItemStack s = p.getInventory().getStack(i); if (!s.isEmpty()) LAYOUT.put(key(s, seen), i); }
	}

	// ------------------------------------------------------------------ on the screen

	private static boolean begun;
	private static int idle;
	private static float veil;
	private static long veilAt;

	/** Recipes and advancements have no place here; after a round comes the result. */
	public static void tickClient(MinecraftClient mc) {
		if (pending && mc.world == null && (closing == null || !closing.getThread().isAlive())) { pending = false; closing = null; start(mc); return; }
		if (stage == Stage.OFF || mc.world == null || !inside()) { overAt = 0; return; }
		mc.getToastManager().clear();
		if (stage != Stage.FIGHT) begun = false;
		else if (!begun && mc.world.getEntity(cast.id) instanceof net.minecraft.entity.player.PlayerEntity e) { begun = true; Fights.begin(e); }
		if (overAt > 0 && System.currentTimeMillis() - overAt > 900 && stage == Stage.OVER) { overAt = 0; if (mc.currentScreen == null && !Config.get().trainAuto) mc.setScreen(new dev.luca.deflink.ui.RoundScreen()); }
		if (stage != Stage.OVER) overAt = 0;
		// the result was closed (or the settings after it): on with it
		if (stage == Stage.OVER && overAt == 0 && mc.currentScreen == null && !Config.get().trainAuto && !go) { if (++idle > 12) { idle = 0; nextRound(); } } else idle = 0;
	}

	public static void render(net.minecraft.client.gui.DrawContext ctx) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (stage == Stage.OFF || mc.player == null || !inside()) return;
		int w = ctx.getScaledWindowWidth(), h = ctx.getScaledWindowHeight(), cx = w / 2;
		var tr = mc.textRenderer;
		Style st = style();
		Maps.Info map = Maps.INFO[st.ordinal()];
		long now = System.currentTimeMillis();
		// a curtain while the arena goes up and its chunks arrive
		boolean wait = stage == Stage.BUILD || stage == Stage.READY && timer > 40 && !mc.worldRenderer.isRenderingReady(mc.player.getBlockPos());
		veil = Math.max(0, Math.min(1, veil + (wait ? 1 : -1) * Math.min(100, now - veilAt) / (wait ? 1f : 350f)));
		veilAt = now;
		if (veil > 0) {
			int a = Math.round(veil * 255) << 24;
			ctx.fill(0, 0, w, h, a | 0x0E0F14);
			if (veil > 0.3f) {
				var m = ctx.getMatrices();
				m.pushMatrix();
				m.translate(cx, h * 0.42f);
				m.scale(2, 2);
				ctx.drawText(tr, map.name(), -tr.getWidth(map.name()) / 2, -4, a | 0xFFFFFF, true);
				m.popMatrix();
				int bw = 160, bx = cx - bw / 2, by = (int) (h * 0.42f) + 20;
				ctx.fill(bx, by, bx + bw, by + 3, a | 0x2A2C36);
				ctx.fill(bx, by, bx + Math.round(bw * (stage == Stage.BUILD ? built : 1)), by + 3, a | dev.luca.deflink.ui.Theme.ACC & 0xFFFFFF);
				String s = "Building the arena";
				ctx.drawText(tr, s, cx - tr.getWidth(s) / 2, by + 9, a | 0x9A9DA8, false);
			}
		}
		if (mc.options.hudHidden || stage == Stage.BUILD) return;
		Config c = Config.get();
		Tech only = only(st);
		String t = "You " + won + "  :  " + lost + " " + cast.name;
		String sub = play.name + "  ·  " + LEVELS[level - 1] + (c.trainLevel == 0 ? " (auto)" : "") + (c.trainDummy ? "  ·  dummy" : only != null ? "  ·  only " + only.name : "") + (c.trainSpeed < 100 ? "  ·  " + c.trainSpeed + "% speed" : "") + (c.trainPing > 0 ? "  ·  " + c.trainPing + " ms" : "");
		int bw = Math.max(tr.getWidth(t), tr.getWidth(sub)) + 16;
		ctx.fill(cx - bw / 2, 4, cx + bw / 2, 29, 0xA0101014);
		ctx.fill(cx - bw / 2, 28, cx + bw / 2, 29, cast.color);
		ctx.drawText(tr, t, cx - tr.getWidth(t) / 2, 7, 0xFFFFFFFF, true);
		ctx.drawText(tr, sub, cx - tr.getWidth(sub) / 2, 18, 0xFFB4B6BE, false);
		if (stage == Stage.READY && timer > 0 && veil < 0.5f) {
			String n = String.valueOf((timer + 19) / 20);
			var m = ctx.getMatrices();
			m.pushMatrix();
			m.translate(cx, h * 0.3f);
			m.scale(4, 4);
			ctx.drawText(tr, n, -tr.getWidth(n) / 2, -4, 0xFFFFFFFF, true);
			m.popMatrix();
			ctx.drawText(tr, cast.about, cx - tr.getWidth(cast.about) / 2, (int) (h * 0.3f) + 28, 0xFFD6D8E0, true);
		}
	}
}
