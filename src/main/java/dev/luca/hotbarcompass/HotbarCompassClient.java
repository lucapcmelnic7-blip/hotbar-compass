package dev.luca.hotbarcompass;

import dev.luca.hotbarcompass.config.ModConfig;
import dev.luca.hotbarcompass.hud.CompassHud;
import dev.luca.hotbarcompass.marks.MarkCommands;
import dev.luca.hotbarcompass.marks.MarkRenderer;
import dev.luca.hotbarcompass.screen.ConfigScreen;
import dev.luca.hotbarcompass.sound.CustomSounds;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class HotbarCompassClient implements ClientModInitializer {
	public static final String MOD_ID = "hotbarcompass";
	public static final Logger LOGGER = LoggerFactory.getLogger("Hotbar Compass");

	private static KeyBinding menuKey;

	@Override
	public void onInitializeClient() {
		ModConfig.load();

		CompassHud hud = new CompassHud();
		HudElementRegistry.attachElementAfter(VanillaHudElements.HOTBAR, Identifier.of(MOD_ID, "compass"), hud::render);

		menuKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
				"key.hotbarcompass.menu",
				InputUtil.Type.KEYSYM,
				GLFW.GLFW_KEY_K,
				KeyBinding.Category.create(Identifier.of(MOD_ID, "main"))
		));

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (menuKey.wasPressed()) {
				if (client.currentScreen == null) client.setScreen(new ConfigScreen(null));
			}
			CustomSounds.tick();
		});

		WorldRenderEvents.AFTER_ENTITIES.register(MarkRenderer::render);

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> MarkCommands.register(dispatcher));
	}
}
