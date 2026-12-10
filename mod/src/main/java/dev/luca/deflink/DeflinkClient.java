package dev.luca.deflink;

import dev.luca.deflink.config.DeflinkConfig;
import dev.luca.deflink.data.Store;
import dev.luca.deflink.net.RelayConnection;
import dev.luca.deflink.ui.DeflinkScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Objects;

public class DeflinkClient implements ClientModInitializer {
	public static final String MOD_ID = "deflink";
	public static final Logger LOGGER = LoggerFactory.getLogger("Deflink");

	private static KeyBinding openKey;
	/** What we last told friends about where we are. */
	private static String sentServer;
	private static boolean presenceDirty = true;
	private static boolean wasOnline;

	@Override
	public void onInitializeClient() {
		DeflinkConfig.load();

		openKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
				"key.deflink.open",
				InputUtil.Type.KEYSYM,
				GLFW.GLFW_KEY_J,
				KeyBinding.Category.create(Identifier.of(MOD_ID, "main"))
		));

		ClientLifecycleEvents.CLIENT_STARTED.register(client -> RelayConnection.get().connect());

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			RelayConnection.get().drain(Store.get()::handle);

			boolean online = RelayConnection.get().isOnline();
			if (online && !wasOnline) presenceDirty = true; // just (re)connected
			wasOnline = online;

			String server = currentServer(client);
			if (online && (presenceDirty || !Objects.equals(server, sentServer))) {
				Store.get().sendPresence(server);
				sentServer = server;
				presenceDirty = false;
			}

			while (openKey.wasPressed()) {
				if (client.currentScreen == null) {
					client.setScreen(new DeflinkScreen());
				}
			}
		});
	}

	/** Server address, "singleplayer", or null in menus. */
	private static String currentServer(MinecraftClient client) {
		if (client.world == null) return null;
		if (client.isInSingleplayer()) return "singleplayer";
		var entry = client.getCurrentServerEntry();
		return entry != null ? entry.address : null;
	}

	/** True if this key press is the "Open Deflink" key, so the menu can close with it too. */
	public static boolean isOpenKey(net.minecraft.client.input.KeyInput key) {
		return openKey.matchesKey(key);
	}

	public static void resendPresence() {
		presenceDirty = true;
	}
}
