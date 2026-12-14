package dev.defynex.worldsmith.client;

import dev.defynex.worldsmith.DimSettings;
import dev.defynex.worldsmith.Worldsmith;
import dev.defynex.worldsmith.net.Net;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public class WorldsmithClient implements ClientModInitializer {
	public static KeyBinding editorKey, testKey;

	@Override
	public void onInitializeClient() {
		KeyBinding.Category cat = KeyBinding.Category.create(Identifier.of(Worldsmith.MOD_ID, "main"));
		editorKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.worldsmith.editor", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_U, cat));
		testKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.worldsmith.test", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_Y, cat));

		ClientPlayNetworking.registerGlobalReceiver(Net.Env.ID, (p, ctx) -> ctx.client().execute(() -> ClientEnv.set(p.json())));
		ClientPlayNetworking.registerGlobalReceiver(Net.Editor.ID, (p, ctx) -> ctx.client().execute(() -> EditorScreen.receive(p.dims(), p.current(), p.sounds(), p.open())));
		ClientPlayNetworking.registerGlobalReceiver(Net.Toast.ID, (p, ctx) -> ctx.client().execute(() -> Toasts.show(p.title(), p.text())));
		ClientPlayNetworking.registerGlobalReceiver(Net.Fade.ID, (p, ctx) -> ctx.client().execute(() -> Fade.start(p)));
		ClientPlayNetworking.registerGlobalReceiver(Net.SoundList.ID, (p, ctx) -> ctx.client().execute(() -> SoundCache.list(p.json())));
		ClientPlayNetworking.registerGlobalReceiver(Net.SoundChunk.ID, (p, ctx) -> ctx.client().execute(() -> SoundCache.chunk(p)));

		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			Fade.tick();
			Toasts.tick();
			Audio.tick();
			Particles.tick(mc);
			if (mc.player != null && mc.currentScreen == null) {
				while (editorKey.wasPressed()) action("edit");
				while (testKey.wasPressed()) action("test");
			}
			if (System.getProperty("worldsmith.shots") != null) Shots.tick(mc);
		});
		HudElementRegistry.addLast(Identifier.of(Worldsmith.MOD_ID, "overlay"), (ctx, tick) -> {
			Toasts.render(ctx);
			Fade.render(ctx);
		});
		ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> mc.execute(() -> {
			ClientEnv.set("");
			Audio.stopAll();
			SoundCache.clearSession();
		}));
	}

	private static void action(String a) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (!ClientPlayNetworking.canSend(Net.Action.ID)) {
			if (mc.player != null) mc.player.sendMessage(net.minecraft.text.Text.literal("This server doesn't have Worldsmith installed.").formatted(net.minecraft.util.Formatting.RED), true);
			return;
		}
		ClientPlayNetworking.send(new Net.Action(a, "", ""));
	}

	/** Screenshot test (CI): opens the editor with sample data on the title screen and saves a picture of every tab and the picker. */
	static final class Shots {
		private static int t = -1, step = 0;

		private static List<DimSettings> sample() {
			DimSettings a = DimSettings.fromTemplate("sector_one", DimSettings.Template.WATER);
			a.name = "Still Water";
			a.fogType = DimSettings.FogType.HEIGHT;
			DimSettings.ParticleLayer l = new DimSettings.ParticleLayer();
			l.type = "minecraft:white_ash";
			a.particleLayers.add(l);
			DimSettings.ParticleLayer l2 = new DimSettings.ParticleLayer();
			l2.type = "minecraft:end_rod";
			l2.pattern = DimSettings.Pattern.SWIRL;
			a.particleLayers.add(l2);
			DimSettings.Effect e = new DimSettings.Effect();
			e.id = "minecraft:darkness";
			a.effects.add(e);
			a.borderSize = 2000;
			a.deathY = 10;
			a.voidAction = DimSettings.VoidAction.LOOP_TO_TOP;
			a.customCelestial = true;
			DimSettings b = DimSettings.fromTemplate("the_ridge", DimSettings.Template.CLOUDS);
			b.name = "The Ridge";
			DimSettings c = DimSettings.fromTemplate("lava", DimSettings.Template.LAVA_SEA);
			c.name = "The Spread";
			DimSettings d = DimSettings.fromTemplate("forest", DimSettings.Template.FLAT);
			d.name = "Hollow Wood";
			return List.of(a, b, c, d);
		}

		static void tick(MinecraftClient mc) {
			if (t < 0) {
				if (!(mc.currentScreen instanceof TitleScreen)) return;
				t = 0;
			}
			t++;
			EditorScreen.Tab[] tabs = EditorScreen.Tab.values();
			int total = tabs.length + 1; // + the picker
			if (step < total && t == 60 + step * 40) {
				EditorScreen.preview(sample(), List.of("dread_loop", "spread_loop"), step < tabs.length ? tabs[step] : EditorScreen.Tab.PARTICLES);
				if (step == tabs.length) EditorScreen.testPicker = "particles";
				mc.setScreen(new EditorScreen());
			}
			if (step < total && t == 80 + step * 40) {
				String name = step < tabs.length ? "editor_" + tabs[step].name().toLowerCase() : "editor_picker";
				ScreenshotRecorder.takeScreenshot(mc.getFramebuffer(), img -> {
					try (img) {
						Path dir = mc.runDirectory.toPath().resolve("worldsmith-shots");
						Files.createDirectories(dir);
						img.writeTo(dir.resolve(name + ".png"));
						Worldsmith.LOGGER.info("SHOT saved {}", name);
					} catch (Exception e) {
						Worldsmith.LOGGER.error("SHOT failed", e);
					}
				});
				step++;
			}
			if (step >= total && t > 80 + total * 40 + 20) {
				Worldsmith.LOGGER.info("SHOTS DONE");
				mc.scheduleStop();
			}
		}
	}
}
