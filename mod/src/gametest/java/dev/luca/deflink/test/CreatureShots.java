package dev.luca.deflink.test;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.state.*;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.passive.AxolotlEntity;
import net.minecraft.entity.passive.ParrotEntity;
import net.minecraft.text.Text;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

/** Not a test: photographs Minecraft's own creatures, frame by frame, for the menu's themes. Runs when DEFLINK_CREATURES is set. */
public class CreatureShots implements FabricClientGameTest {
	/** t goes 0..1 over one loop. */
	record Job(String name, EntityType<?> type, int frames, float scale, float yaw, float tilt, BiConsumer<LivingEntityRenderState, Float> pose) {}

	static final float TAU = (float) (Math.PI * 2);

	private static Job axo(String n, AxolotlEntity.Variant v) {
		return new Job("axolotl_" + n, EntityType.AXOLOTL, 12, 190, 75, 12, (s, t) -> {
			AxolotlEntityRenderState a = (AxolotlEntityRenderState) s;
			a.variant = v; a.inWaterValue = 1; a.isMovingValue = 1; a.onGroundValue = 0; a.playingDeadValue = 0; a.age = t * TAU / 0.33f; a.touchingWater = true;
		});
	}

	private static Job fish(String n, net.minecraft.entity.passive.TropicalFishEntity.Pattern p, int a, int b) {
		return new Job("fish_" + n, EntityType.TROPICAL_FISH, 8, 230, 90, 6, (s, t) -> {
			TropicalFishEntityRenderState f = (TropicalFishEntityRenderState) s;
			f.variety = p; f.baseColor = 0xFF000000 | a; f.patternColor = 0xFF000000 | b; f.touchingWater = true; f.age = t * TAU / 0.6f;
		});
	}

	static List<Job> jobs() {
		List<Job> l = new ArrayList<>();
		l.add(axo("pink", AxolotlEntity.Variant.LUCY));
		l.add(axo("gold", AxolotlEntity.Variant.GOLD));
		l.add(axo("cyan", AxolotlEntity.Variant.CYAN));
		l.add(axo("blue", AxolotlEntity.Variant.BLUE));
		l.add(axo("wild", AxolotlEntity.Variant.WILD));
		l.add(fish("clown", net.minecraft.entity.passive.TropicalFishEntity.Pattern.KOB, 0xF9801D, 0xF9FFFE));
		l.add(fish("tang", net.minecraft.entity.passive.TropicalFishEntity.Pattern.FLOPPER, 0x3C44AA, 0xFED83D));
		l.add(new Job("dolphin", EntityType.DOLPHIN, 12, 100, 80, 10, (s, t) -> { ((DolphinEntityRenderState) s).moving = true; s.age = t * TAU / 0.3f; }));
		l.add(new Job("bee", EntityType.BEE, 8, 180, 60, 12, (s, t) -> { BeeEntityRenderState b = (BeeEntityRenderState) s; b.stoppedOnGround = false; b.angry = false; b.hasNectar = true; s.age = t * 360f / 120.32113f; }));
		l.add(new Job("parrot", EntityType.PARROT, 10, 200, 65, 10, (s, t) -> { ParrotEntityRenderState b = (ParrotEntityRenderState) s; b.variant = ParrotEntity.Variant.RED_BLUE; b.parrotPose = net.minecraft.client.render.entity.model.ParrotEntityModel.Pose.FLYING; b.flapAngle = (float) (Math.sin(t * TAU) + 1); }));
		l.add(new Job("parrot_blue", EntityType.PARROT, 10, 200, 65, 10, (s, t) -> { ParrotEntityRenderState b = (ParrotEntityRenderState) s; b.variant = ParrotEntity.Variant.YELLOW_BLUE; b.parrotPose = net.minecraft.client.render.entity.model.ParrotEntityModel.Pose.FLYING; b.flapAngle = (float) (Math.sin(t * TAU) + 1); }));
		l.add(new Job("chicken", EntityType.CHICKEN, 8, 170, 60, 10, (s, t) -> { ChickenEntityRenderState b = (ChickenEntityRenderState) s; b.maxWingDeviation = 1; b.flapProgress = t * TAU; }));
		l.add(new Job("phantom", EntityType.PHANTOM, 16, 100, 60, 28, (s, t) -> ((PhantomEntityRenderState) s).wingFlapProgress = t * 360f / 7.448451f));
		l.add(new Job("ghast", EntityType.GHAST, 12, 33, 40, 6, (s, t) -> s.age = t * TAU / 0.3f));
		l.add(new Job("happy_ghast", EntityType.HAPPY_GHAST, 12, 33, 40, 6, (s, t) -> s.age = t * TAU / 0.3f));
		l.add(new Job("strider", EntityType.STRIDER, 12, 95, 70, 8, (s, t) -> { s.limbSwingAmplitude = 0.25f; s.limbSwingAnimationProgress = t * TAU / 0.75f; s.age = 0; }));
		l.add(new Job("allay", EntityType.ALLAY, 12, 200, 50, 8, (s, t) -> s.age = t * 18));
		l.add(new Job("bat", EntityType.BAT, 10, 200, 50, 8, (s, t) -> { BatEntityRenderState b = (BatEntityRenderState) s; b.roosting = false; b.roostingAnimationState.stop(); b.flyingAnimationState.start(0); s.age = t * 10; }));
		l.add(new Job("fox_snow", EntityType.FOX, 12, 130, 80, 8, (s, t) -> { ((FoxEntityRenderState) s).type = net.minecraft.entity.passive.FoxEntity.Variant.SNOW; s.limbSwingAmplitude = 0.5f; s.limbSwingAnimationProgress = t * TAU / 0.6662f; }));
		l.add(new Job("goat", EntityType.GOAT, 12, 110, 80, 8, (s, t) -> { s.limbSwingAmplitude = 0.4f; s.limbSwingAnimationProgress = t * TAU / 0.6662f; }));
		l.add(new Job("enderman", EntityType.ENDERMAN, 12, 62, 65, 6, (s, t) -> { s.limbSwingAmplitude = 0.4f; s.limbSwingAnimationProgress = t * TAU / 0.6662f; }));
		return l;
	}

	static final class Stage extends Screen {
		Job job; int frame; Entity entity;
		Stage() { super(Text.empty()); }
		@Override public boolean shouldPause() { return false; }
		@Override public void renderBackground(DrawContext ctx, int mx, int my, float d) {}
		@SuppressWarnings({"unchecked", "rawtypes"})
		@Override public void render(DrawContext ctx, int mx, int my, float d) {
			ctx.fill(0, 0, width, height, 0xFF00FF00);
			if (job == null) return;
			EntityRenderer r = MinecraftClient.getInstance().getEntityRenderDispatcher().getRenderer(entity);
			EntityRenderState st = r.getAndUpdateRenderState(entity, 1f);
			st.light = 15728880;
			st.shadowPieces.clear();
			st.outlineColor = 0;
			if (st instanceof LivingEntityRenderState s) {
				s.bodyYaw = 180 - job.yaw; s.relativeHeadYaw = 0; s.pitch = 0; s.baseScale = 1; s.displayName = null;
				job.pose.accept(s, frame / (float) job.frames);
			}
			float sc = (float) client.getWindow().getScaleFactor();
			ctx.addEntity(st, job.scale / sc, new Vector3f(0, st.height / 2f, 0), new Quaternionf().rotateZ((float) Math.PI).rotateX((float) Math.toRadians(-job.tilt)), null, 0, 0, width, height);
		}
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		String want = System.getenv("DEFLINK_CREATURES");
		if (want == null) return;
		TestSpeed.set(context);
		try (TestSingleplayerContext sp = context.worldBuilder().create()) {
			context.waitTicks(10);
			Stage stage = context.computeOnClient(mc -> { Stage s = new Stage(); mc.setScreen(s); return s; });
			for (Job j : jobs()) {
				if (!want.equals("all") && !List.of(want.split(",")).contains(j.name)) continue;
				try {
					for (int f = 0; f < j.frames; f++) {
						int ff = f;
						context.runOnClient(mc -> { if (ff == 0) stage.entity = j.type.create(mc.world, SpawnReason.COMMAND); stage.job = j; stage.frame = ff; });
						context.takeScreenshot(TestScreenshotOptions.of("cr_" + j.name + "_" + (f < 10 ? "0" : "") + f).withSize(640, 480).disableCounterPrefix());
					}
				} catch (Throwable t) { SceneShots.say(j.name + " failed: " + t); }
			}
			context.runOnClient(mc -> mc.setScreen(null));
		}
	}
}
