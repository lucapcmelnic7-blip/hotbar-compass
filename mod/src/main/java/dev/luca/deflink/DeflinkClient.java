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
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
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

	public static KeyBinding openKey, wheelKey, pingKey, talkKey, panicKey, shotKey;

	@Override
	public void onInitializeClient() {
		Config.load();
		KeyBinding.Category cat = KeyBinding.Category.create(Identifier.of(MOD_ID, "main"));
		openKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.deflink.open", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_J, cat));
		wheelKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.deflink.wheel", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_V, cat));
		pingKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.deflink.ping", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_G, cat));
		talkKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.deflink.talk", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_B, cat));
		panicKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.deflink.panic", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_F8, cat));
		shotKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.deflink.screenshot", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, cat));

		CompassHud compass = new CompassHud();
		HudElementRegistry.attachElementAfter(VanillaHudElements.HOTBAR, Identifier.of(MOD_ID, "compass"), compass::render);
		HudElementRegistry.attachElementAfter(VanillaHudElements.HOTBAR, Identifier.of(MOD_ID, "team"), TeamHud::render);
		WorldRenderEvents.AFTER_ENTITIES.register(MarkRenderer::render);
		WorldRenderEvents.AFTER_ENTITIES.register(WorldFx::render);

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> MarkCommands.register(dispatcher));
		ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
			if (!overlay) StateSender.onGameMessage(message);
		});

		ClientLifecycleEvents.CLIENT_STARTED.register(client -> {
			Config cfg = Config.get();
			if (cfg.hostOnStart) {
				TeamStore ts = TeamStore.get();
				HostServer.start(false, ts.myUuid(), ts.myName());
			}
			if (HostServer.isRunning() || !cfg.teamAddress.isBlank()) TeamClient.get().start();
		});
		ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
			Voice.stop();
			HostServer.stop();
		});

		ClientTickEvents.END_CLIENT_TICK.register(DeflinkClient::tick);
	}

	private static void tick(MinecraftClient mc) {
		TeamClient.get().drain();
		TeamStore.get().tick();
		CustomSounds.tick();
		StateSender.tick();
		Voice.tick();
		Images.tick();

		while (openKey.wasPressed()) {
			if (mc.currentScreen == null) mc.setScreen(new DeflinkScreen());
		}
		while (panicKey.wasPressed()) {
			Config cfg = Config.get();
			cfg.panicHidden = !cfg.panicHidden;
			TeamStore.get().notice(cfg.panicHidden ? "Deflink hidden (F8 to show)" : "Deflink visible");
			Config.save();
		}
		while (pingKey.wasPressed()) {
			if (mc.currentScreen == null) Events.ping(mc.player != null && mc.player.isSneaking());
		}
		while (shotKey.wasPressed()) Images.sendScreenshot("team");
		if (wheelKey.isPressed() && mc.currentScreen == null && mc.player != null) {
			mc.setScreen(new ChatWheelScreen());
		}
		// answer item requests with R / dismiss with X while a request popup is showing
		if (mc.currentScreen == null && mc.getWindow() != null) {
			long win = mc.getWindow().getHandle();
			boolean r = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_R) == GLFW.GLFW_PRESS;
			boolean x = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_X) == GLFW.GLFW_PRESS;
			for (TeamStore.Toast t : TeamStore.get().toasts) {
				if (t.request == null || t.request.dismissed) continue;
				if (r) Events.onMyWay(t.request);
				else if (x) t.request.dismissed = true;
				break;
			}
		}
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
