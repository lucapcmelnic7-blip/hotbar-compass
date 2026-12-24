package dev.luca.deflink;

import dev.luca.deflink.compass.CompassHud;
import dev.luca.deflink.config.Config;
import dev.luca.deflink.hud.TeamHud;
import dev.luca.deflink.hud.WorldFx;
import dev.luca.deflink.marks.MarkCommands;
import dev.luca.deflink.marks.MarkRenderer;
import dev.luca.deflink.net.HostServer;
import dev.luca.deflink.net.TeamClient;
import dev.luca.deflink.sound.CustomSounds;
import dev.luca.deflink.team.Images;
import dev.luca.deflink.team.StateSender;
import dev.luca.deflink.team.TeamStore;
import dev.luca.deflink.team.Voice;
import dev.luca.deflink.team.Events;
import dev.luca.deflink.ui.ChatWheelScreen;
import dev.luca.deflink.ui.DeflinkScreen;
import dev.luca.deflink.ui.PingWheelScreen;
import dev.luca.deflink.ui.WizardScreen;
import dev.luca.deflink.team.JoinLinks;
import dev.luca.deflink.util.Safe;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class DeflinkClient implements ClientModInitializer {
	public static final String MOD_ID = "deflink";
	public static final Logger LOGGER = LoggerFactory.getLogger("Deflink");

	public static KeyBinding openKey, wheelKey, pingKey, talkKey, panicKey, shotKey, muteKey, deafenKey, noteKey, photoKey;

	@Override
	public void onInitializeClient() {
		Config.load();
		net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer(MOD_ID).ifPresent(mod -> {
			dev.luca.deflink.net.Version.value = mod.getMetadata().getVersion().getFriendlyString();
			var channel = mod.getMetadata().getCustomValue("deflink:channel");
			dev.luca.deflink.net.Version.hostUpdates = channel != null && "friends".equals(channel.getAsString());
			mod.getMetadata().getContact().get("homepage").ifPresent(p -> dev.luca.deflink.net.Version.page = p);
			try { dev.luca.deflink.net.Version.jar = mod.getOrigin().getPaths().get(0); } catch (Exception ignored) {} // a dev build has no jar
		});
		dev.luca.deflink.net.StandIn.init();
		dev.luca.deflink.stream.Lines.init();
		KeyBinding.Category cat = KeyBinding.Category.create(Identifier.of(MOD_ID, "main"));
		openKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.deflink.open", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_J, cat));
		// only 3 keys by default: J menu, G ping (hold = wheel), B talk. The rest can be bound in Controls.
		wheelKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.deflink.wheel", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, cat));
		pingKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.deflink.ping", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_G, cat));
		talkKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.deflink.talk", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_B, cat));
		muteKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.deflink.mute", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, cat));
		deafenKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.deflink.deafen", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, cat));
		panicKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.deflink.panic", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, cat));
		shotKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.deflink.screenshot", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, cat));
		noteKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.deflink.note", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_X, cat));
		photoKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.deflink.photo", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_I, cat));
		chestKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.deflink.chests", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_K, cat));
		rulerKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.deflink.ruler", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_U, cat));
		fightKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.deflink.fight", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, cat));
		KeyBinding.Category visualsCat = KeyBinding.Category.create(Identifier.of(MOD_ID, "visuals"));
		emoteKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.deflink.emotes", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_Y, visualsCat));
		reactKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.deflink.react", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_H, visualsCat));
		wardrobeKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.deflink.wardrobe", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, visualsCat));

		CompassHud compass = new CompassHud();
		// every part is wrapped so a Deflink bug can never crash the game
		HudElementRegistry.addLast(Identifier.of(MOD_ID, "browser"), (ctx, tc) -> Safe.run("browser window", () -> dev.luca.deflink.browser.BrowserHud.renderHud(ctx)));
		HudElementRegistry.addLast(Identifier.of(MOD_ID, "streaks"), (ctx, tc) -> Safe.run("streaks", () -> dev.luca.deflink.team.Streaks.render(ctx)));
		HudElementRegistry.attachElementAfter(VanillaHudElements.HOTBAR, Identifier.of(MOD_ID, "compass"),
				(ctx, tc) -> Safe.run("compass", () -> compass.render(ctx, tc)));
		HudElementRegistry.attachElementAfter(VanillaHudElements.HOTBAR, Identifier.of(MOD_ID, "team"),
				(ctx, tc) -> {
					Safe.run("team HUD", () -> TeamHud.render(ctx, tc));
				});
		HudElementRegistry.addLast(Identifier.of(MOD_ID, "together"), (ctx, tc) -> Safe.run("together", () -> {
			dev.luca.deflink.worlds.Windows.renderHud(ctx);
			dev.luca.deflink.ui.PinScreen.hud(ctx);
			dev.luca.deflink.team.Ruler.renderHud(ctx);
			dev.luca.deflink.team.ChestFinder.renderHud(ctx);
			dev.luca.deflink.cosmetics.JoinIn.render(ctx);
			dev.luca.deflink.cosmetics.Reactions.render(ctx);
			dev.luca.deflink.hud.Pings.render(ctx);
			dev.luca.deflink.pvp.train.Training.render(ctx);
			dev.luca.deflink.pvp.PvpFx.render(ctx);
			dev.luca.deflink.team.GroupPhoto.render(ctx, MinecraftClient.getInstance().textRenderer, ctx.getScaledWindowWidth(), ctx.getScaledWindowHeight());
		}));
		dev.luca.deflink.ui.PauseCard.register();
		dev.luca.deflink.pvp.train.Training.init();
		net.fabricmc.fabric.api.client.rendering.v1.SpecialGuiElementRegistry.register(c -> new dev.luca.deflink.pvp.Stage3D.Renderer(c.vertexConsumers()));
		WorldRenderEvents.BEFORE_ENTITIES.register(ctx -> Safe.run("pets", () -> dev.luca.deflink.cosmetics.Pets.render(ctx)));
		WorldRenderEvents.AFTER_ENTITIES.register(ctx -> Safe.run("windows", () -> { dev.luca.deflink.worlds.Windows.renderWorld(ctx); dev.luca.deflink.worlds.Spirit.renderWorld(ctx); }));
		WorldRenderEvents.AFTER_ENTITIES.register(ctx -> Safe.run("marks", () -> MarkRenderer.render(ctx)));
		WorldRenderEvents.AFTER_ENTITIES.register(ctx -> Safe.run("ruler", () -> { dev.luca.deflink.team.Ruler.renderWorld(ctx); dev.luca.deflink.team.ChestFinder.renderWorld(ctx); }));
		WorldRenderEvents.AFTER_ENTITIES.register(ctx -> Safe.run("world effects", () -> WorldFx.render(ctx)));
		WorldRenderEvents.AFTER_ENTITIES.register(ctx -> Safe.run("cosmetic fx", () -> dev.luca.deflink.cosmetics.FxRender.render(ctx)));
		WorldRenderEvents.AFTER_ENTITIES.register(ctx -> Safe.run("browser screen", () -> dev.luca.deflink.browser.BrowserHud.renderWorld(ctx)));

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> MarkCommands.register(dispatcher));
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> JoinLinks.register(dispatcher));
		// team codes posted in chat become clickable
		ClientReceiveMessageEvents.ALLOW_CHAT.register((message, signed, sender, params, time) -> {
			try {
				if (!JoinLinks.hasCode(message)) return true;
				MinecraftClient.getInstance().inGameHud.getChatHud().addMessage(JoinLinks.decorate(message, ""));
				return false;
			} catch (Exception e) {
				return true;
			}
		});
		ClientReceiveMessageEvents.MODIFY_GAME.register((message, overlay) -> {
			if (overlay) return message;
			try { return JoinLinks.decorate(message, ""); } catch (Exception e) { return message; }
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> Safe.run("leave", () -> {
			dev.luca.deflink.team.LitematicaShare.clear();
			dev.luca.deflink.cosmetics.Cosmetics.clearOthers();
		}));
		net.fabricmc.fabric.api.event.player.AttackEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
			if (world.isClient()) {
				dev.luca.deflink.cosmetics.Cosmetics.combat();
				dev.luca.deflink.cosmetics.KillEffects.onAttack(entity);
				Safe.run("fight recap", () -> dev.luca.deflink.pvp.Fights.onAttack(entity));
			}
			return net.minecraft.util.ActionResult.PASS;
		});
		net.fabricmc.fabric.api.event.client.player.ClientPreAttackCallback.EVENT.register((client, player, clicks) -> {
			if (dev.luca.deflink.worlds.Windows.placing()) { if (clicks > 0) Safe.run("windows", dev.luca.deflink.worlds.Windows::place); return true; }
			if (clicks > 0) Safe.run("fight recap", dev.luca.deflink.pvp.Fights::onSwing);
			return false;
		});
		net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents.ENTITY_LOAD.register((e, w) -> Safe.run("fight recap", () -> dev.luca.deflink.pvp.Fights.onSpawn(e)));
		// weekly awards: blocks placed and mined
		net.fabricmc.fabric.api.event.client.player.ClientPlayerBlockBreakEvents.AFTER.register((world, player, pos, state) -> dev.luca.deflink.team.Docs.count("mined", 1));
		// cosmetics on players
		net.fabricmc.fabric.api.client.rendering.v1.LivingEntityFeatureRendererRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
			if (renderer instanceof net.minecraft.client.render.entity.PlayerEntityRenderer pr) {
				@SuppressWarnings("unchecked")
				var ctx = (net.minecraft.client.render.entity.feature.FeatureRendererContext<net.minecraft.client.render.entity.state.PlayerEntityRenderState, net.minecraft.client.render.entity.model.PlayerEntityModel>) (Object) pr;
				helper.register(new dev.luca.deflink.cosmetics.CosmeticsFeature(ctx));
			}
		});
		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> Safe.run("join", () -> {
			TeamClient.get().retryNow(); // a world join often means the network is back
			Config cfg = Config.get();
			if (!cfg.wizardDone && !setUpAlready()) {
				TeamStore.get().toast("Press J to set up Deflink", "Takes 20 seconds", "minecraft:spyglass", dev.luca.deflink.ui.Theme.ACC, null);
			}
		}));
		ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
			if (!overlay) Safe.run("chat watcher", () -> StateSender.onGameMessage(message));
		});

		ClientLifecycleEvents.CLIENT_STARTED.register(client -> Safe.run("startup", () -> {
			Config cfg = Config.get();
			if (cfg.hostOnStart) {
				TeamStore ts = TeamStore.get();
				String err = HostServer.start(false, ts.myUuid(), ts.myName());
				if (err != null) ts.notice("Your team couldn't be opened: " + err);
			}
			if (HostServer.isRunning() || !cfg.teamAddress.isBlank() || dev.luca.deflink.net.Link.isTeamCode(cfg.inviteCode)) TeamClient.get().start();
		}));
		ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
			Safe.run("player notes", dev.luca.deflink.pvp.Enemies::flush);
			Safe.run("own chests", dev.luca.deflink.team.StashTracker::flush);
			Safe.run("update", dev.luca.deflink.team.Updates::onExit);
			Safe.run("voice stop", Voice::stop);
			Safe.run("lines stop", dev.luca.deflink.stream.Lines::stop);
			Safe.run("team stop", () -> TeamClient.get().stop());
			Safe.run("host stop", HostServer::stop);
		});

		ClientTickEvents.END_CLIENT_TICK.register(DeflinkClient::tick);
		ClientTickEvents.START_CLIENT_TICK.register(mc -> { if (dev.luca.deflink.worlds.Windows.placing()) Safe.run("windows", () -> dev.luca.deflink.worlds.Windows.keys(mc)); });
		ClientTickEvents.START_CLIENT_TICK.register(mc -> dev.luca.deflink.util.Safe.run("browser crosshair", () -> dev.luca.deflink.browser.BrowserHud.crosshairTick(mc)));
		if (Boolean.getBoolean("deflink.shots")) ClientTickEvents.END_CLIENT_TICK.register(Shots::tick);
	}

	/** Every frame, when the whole picture is drawn. */
	public static void frameEnd() {
		Safe.run("screen share", dev.luca.deflink.team.ScreenShare::tick);
		Safe.run("browser share", dev.luca.deflink.browser.SharedScreens::frameEnd);
		Safe.run("photos", dev.luca.deflink.team.Photos::frameEnd);
		Safe.run("remote control", () -> dev.luca.deflink.team.RemoteControl.tick(MinecraftClient.getInstance()));
	}

	private static void tick(MinecraftClient mc) {
		Safe.run("team messages", () -> TeamClient.get().drain(TeamStore.get()::handle));
		Safe.run("team", () -> TeamStore.get().tick());
		Safe.run("stand-in", dev.luca.deflink.net.StandIn::tick);
		Safe.run("sounds", CustomSounds::tick);
		Safe.run("sharing", StateSender::tick);
		Safe.run("voice", Voice::tick);
		Safe.run("screenshots", Images::tick);
		Safe.run("stash", () -> dev.luca.deflink.team.StashTracker.tick(mc));
		Safe.run("litematica", () -> dev.luca.deflink.team.LitematicaShare.tick(mc));
		Safe.run("cosmetics", () -> dev.luca.deflink.cosmetics.Cosmetics.tick(mc));
		Safe.run("kill fx", () -> { dev.luca.deflink.cosmetics.KillEffects.tick(mc); dev.luca.deflink.cosmetics.KillEffects.tickRuns(mc); dev.luca.deflink.team.Streaks.tick(mc); });
		Safe.run("emote fx", () -> dev.luca.deflink.cosmetics.EmoteFx.tick(mc));
		Safe.run("browser", () -> dev.luca.deflink.browser.BrowserHud.tick(mc));
		Safe.run("voice notes", () -> dev.luca.deflink.team.VoiceNotes.tick(mc));
		Safe.run("awards", () -> dev.luca.deflink.team.Awards.tick(mc));
		Safe.run("death markers", () -> Events.tick(mc));
		Safe.run("team list", dev.luca.deflink.net.TeamDirectory::tick);
		Safe.run("status", () -> dev.luca.deflink.team.Status.tick(mc));
		Safe.run("death counter", dev.luca.deflink.team.Deaths::tick);
		Safe.run("group photo", () -> dev.luca.deflink.team.GroupPhoto.tick(mc));
		Safe.run("fight recap", () -> dev.luca.deflink.pvp.Fights.tick(mc));
		Safe.run("fight sounds", () -> dev.luca.deflink.pvp.PvpFx.tick(mc));
		Safe.run("training room", () -> dev.luca.deflink.pvp.train.Training.tickClient(mc));
		Safe.run("player notes", () -> dev.luca.deflink.pvp.Enemies.tick(mc));
		Safe.run("ruler", () -> dev.luca.deflink.team.Ruler.tick(mc));
		Safe.run("windows", () -> { dev.luca.deflink.worlds.Windows.tick(mc); dev.luca.deflink.worlds.Spirit.tick(mc); });
		Safe.run("chest search", dev.luca.deflink.team.ChestFinder::tick);
		Safe.run("duo emotes", () -> dev.luca.deflink.team.DuoEmotes.tick(mc));
		if (mc.world != null && mc.world.getTime() % 1200 == 0) Safe.run("keys", dev.luca.deflink.net.Ident::savePins);
		Safe.run("keys", () -> keys(mc));
	}


	private static long lastPingPress;

	private static void keys(MinecraftClient mc) {
		if (pendingScreen != null) {
			net.minecraft.client.gui.screen.Screen s = pendingScreen;
			pendingScreen = null;
			mc.setScreen(s);
		}
		while (emoteKey.wasPressed()) if (mc.currentScreen == null && mc.player != null) mc.setScreen(new dev.luca.deflink.ui.EmoteWheelScreen());
		while (reactKey.wasPressed()) if (mc.currentScreen == null && mc.player != null) mc.setScreen(new dev.luca.deflink.ui.ReactionWheelScreen());
		while (chestKey.wasPressed()) if (mc.currentScreen == null && mc.player != null) mc.setScreen(new dev.luca.deflink.ui.StashScreen(null));
		while (fightKey.wasPressed()) if (mc.currentScreen == null) dev.luca.deflink.ui.FightsView.openLast();
		while (wardrobeKey.wasPressed()) if (mc.currentScreen == null) mc.setScreen(DeflinkScreen.open(true, DeflinkScreen.Tab.WARDROBE));
		while (openKey.wasPressed()) {
			if (mc.currentScreen != null) continue;
			Config cfg = Config.get();
			if (!cfg.wizardDone && setUpAlready()) {
				cfg.wizardDone = true; // people who set up before the wizard existed
				Config.save();
			}
			mc.setScreen(cfg.wizardDone ? new DeflinkScreen() : new WizardScreen(null));
		}
		while (panicKey.wasPressed()) {
			Config cfg = Config.get();
			cfg.panicHidden = !cfg.panicHidden;
			TeamStore.get().notice(cfg.panicHidden ? "Deflink hidden (Settings or your hide key to show)" : "Deflink visible");
			Config.save();
		}
		while (pingKey.wasPressed()) {} // handled below by watching the key itself
		pingKey(mc);
		while (photoKey.wasPressed()) {} // handled below: tap or hold
		photoKey(mc);
		while (noteKey.wasPressed()) {} // VoiceNotes watches the key itself
		dev.luca.deflink.team.ClipShot.tick(mc);
		while (shotKey.wasPressed()) Images.sendScreenshot("team");
		if (wheelKey.isPressed() && mc.currentScreen == null && mc.player != null) {
			mc.setScreen(new ChatWheelScreen());
		}
		// questions from teammates (watch, control, invites, chess, item requests) pop up with buttons
		dev.luca.deflink.ui.AskScreen.openNext(mc);
	}

	public static KeyBinding emoteKey, wardrobeKey, reactKey, fightKey, chestKey, rulerKey;

	/** Every Deflink key, for the key editor in the menu. */
	public static KeyBinding[] allKeys() {
		return new KeyBinding[]{openKey, pingKey, talkKey, noteKey, photoKey, chestKey, rulerKey, fightKey, muteKey, deafenKey, emoteKey, reactKey, wheelKey, shotKey, wardrobeKey, panicKey};
	}

	private static net.minecraft.client.gui.screen.Screen pendingScreen;

	/** Open a screen on the next tick (used by commands, so the chat box closing doesn't undo it). */
	public static void openSoon(net.minecraft.client.gui.screen.Screen s) {
		pendingScreen = s;
	}

	private static boolean setUpAlready() {
		Config c = Config.get();
		return c.hostOnStart || !c.teamAddress.isBlank() || dev.luca.deflink.net.Link.isTeamCode(c.inviteCode);
	}

	private static long photoDownAt;

	/** Tap = photo for the album, hold = group photo with everyone near you. */
	private static void photoKey(MinecraftClient mc) {
		boolean down = mc.player != null && mc.currentScreen == null && held(photoKey);
		long now = System.currentTimeMillis();
		if (down && photoDownAt == 0) photoDownAt = now;
		else if (down && photoDownAt > 0 && now - photoDownAt >= 450) { photoDownAt = -1; dev.luca.deflink.team.GroupPhoto.start(); }
		else if (!down && photoDownAt != 0) {
			boolean tap = photoDownAt > 0 && mc.currentScreen == null && mc.player != null;
			photoDownAt = 0;
			if (tap) dev.luca.deflink.team.Photos.take("");
		}
	}

	private static boolean pingDown, wheelOpened;
	private static long pingDownAt;

	/** Like CS2: tap = ping ("go here", on a player = enemy), double tap = danger, sneak = loot, hold = ping wheel. */
	private static void pingKey(MinecraftClient mc) {
		boolean down = mc.player != null && held(pingKey) && (mc.currentScreen == null || mc.currentScreen instanceof PingWheelScreen);
		long now = System.currentTimeMillis();
		if (down && !pingDown) {
			if (mc.currentScreen != null) return; // still the old wheel closing
			pingDownAt = now;
			wheelOpened = false;
		} else if (down && !wheelOpened && now - pingDownAt >= 220 && mc.currentScreen == null) {
			wheelOpened = true;
			mc.setScreen(new PingWheelScreen());
		} else if (!down && pingDown && !wheelOpened && mc.currentScreen == null && mc.player != null) {
			boolean doubleTap = now - lastPingPress < 350;
			lastPingPress = doubleTap ? 0 : now;
			Events.ping(doubleTap ? "danger" : mc.player.isSneaking() ? "loot" : null);
		}
		pingDown = down;
	}

	/** True if a key/mouse binding is physically held (works while a screen is open). */
	public static boolean held(KeyBinding kb) {
		MinecraftClient mc = MinecraftClient.getInstance();
		InputUtil.Key key = KeyBindingHelper.getBoundKeyOf(kb);
		long win = mc.getWindow().getHandle();
		if (key.getCategory() == InputUtil.Type.MOUSE) return GLFW.glfwGetMouseButton(win, key.getCode()) == GLFW.GLFW_PRESS;
		return key.getCode() > 0 && GLFW.glfwGetKey(win, key.getCode()) == GLFW.GLFW_PRESS;
	}
}
