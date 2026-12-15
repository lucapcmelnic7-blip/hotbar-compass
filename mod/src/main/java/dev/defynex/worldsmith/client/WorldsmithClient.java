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
		ClientPlayNetworking.registerGlobalReceiver(Net.ToolState.ID, (p, ctx) -> ctx.client().execute(() -> BuildScreen.receive(p.json(), p.open())));
		ClientPlayNetworking.registerGlobalReceiver(Net.Fx.ID, (p, ctx) -> ctx.client().execute(() -> Fx.receive(p.kind(), p.args())));
		ClientPlayNetworking.registerGlobalReceiver(Net.NodeEditor.ID, (p, ctx) -> ctx.client().execute(() -> NodeScreen.receive(p.dim(), p.nodes(), p.focus(), p.open())));
		ClientPlayNetworking.registerGlobalReceiver(Net.Toast.ID, (p, ctx) -> ctx.client().execute(() -> Toasts.show(p.title(), p.text())));
		ClientPlayNetworking.registerGlobalReceiver(Net.Fade.ID, (p, ctx) -> ctx.client().execute(() -> Fade.start(p)));
		ClientPlayNetworking.registerGlobalReceiver(Net.SoundList.ID, (p, ctx) -> ctx.client().execute(() -> SoundCache.list(p.json())));
		ClientPlayNetworking.registerGlobalReceiver(Net.SoundChunk.ID, (p, ctx) -> ctx.client().execute(() -> SoundCache.chunk(p)));

		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			Fade.tick();
			Toasts.tick();
			Audio.tick();
			Particles.tick(mc);
			Fx.tick(mc);
			if (mc.player != null && mc.currentScreen == null) {
				while (editorKey.wasPressed()) action("edit");
				while (testKey.wasPressed()) action("test");
			}
			if (System.getProperty("worldsmith.shots") != null) Shots.tick(mc);
		});
		HudElementRegistry.addLast(Identifier.of(Worldsmith.MOD_ID, "overlay"), (ctx, tick) -> {
			Fx.render(ctx);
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

		private static dev.defynex.worldsmith.fx.Node node(int id, dev.defynex.worldsmith.fx.Kind k, String label, String in, String out) {
			var n = new dev.defynex.worldsmith.fx.Node();
			n.id = id; n.kind = k; n.label = label; n.channel = in; n.output = out;
			n.x = 10; n.y = 64; n.z = 10; n.x2 = 14; n.y2 = 67; n.z2 = 18;
			return n;
		}

		private static List<dev.defynex.worldsmith.fx.Node> sampleNodes() {
			var a = node(1, dev.defynex.worldsmith.fx.Kind.ZONE_ENTER, "Steps onto the bridge", "bridge", "");
			var b = node(2, dev.defynex.worldsmith.fx.Kind.COUNTER, "", "bridge", "collapse");
			b.p.put("count", "3");
			b.counter = 1;
			var c = node(3, dev.defynex.worldsmith.fx.Kind.HIDE_BLOCKS, "Bridge falls", "collapse", "");
			c.p.put("style", "CRUMBLE");
			for (int i = 0; i < 40; i++) c.snapshot.add(i + ",0,0|minecraft:oak_planks");
			var d = node(4, dev.defynex.worldsmith.fx.Kind.SOUND, "", "collapse", "");
			var e = node(5, dev.defynex.worldsmith.fx.Kind.SHAKE, "", "collapse", "");
			var f = node(6, dev.defynex.worldsmith.fx.Kind.CLICK, "Old lever", "door", "");
			var g = node(7, dev.defynex.worldsmith.fx.Kind.TELEPORT, "Into the archive", "door", "");
			g.enabled = false;
			return List.of(a, f, b, c, d, e, g);
		}

		static void tick(MinecraftClient mc) {
			if (t < 0) {
				if (!(mc.currentScreen instanceof TitleScreen)) return;
				t = 0;
			}
			t++;
			EditorScreen.Tab[] tabs = EditorScreen.Tab.values();
			int total = tabs.length + 3 + BuildScreen.Tab.values().length; // + picker, two effect views, build tabs
			if (step < total && t == 60 + step * 40) {
				EditorScreen.preview(sample(), List.of("dread_loop", "spread_loop"), step < tabs.length ? tabs[step] : EditorScreen.Tab.PARTICLES);
				if (step == tabs.length) EditorScreen.testPicker = "particles";
				if (step >= tabs.length + 3) {
					BuildScreen.preview(BuildScreen.Tab.values()[step - tabs.length - 3]);
					mc.setScreen(new BuildScreen());
				} else if (step > tabs.length) {
					NodeScreen.preview(sampleNodes(), step == tabs.length + 1 ? 1 : 3);
					mc.setScreen(new NodeScreen());
				} else mc.setScreen(new EditorScreen());
			}
			if (step < total && t == 80 + step * 40) {
				String name = step < tabs.length ? "editor_" + tabs[step].name().toLowerCase() : step == tabs.length ? "editor_picker"
						: step == tabs.length + 1 ? "effects_trigger" : step == tabs.length + 2 ? "effects_action"
						: "build_" + BuildScreen.Tab.values()[step - tabs.length - 3].name().toLowerCase();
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
