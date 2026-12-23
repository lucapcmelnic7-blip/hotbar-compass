package dev.luca.deflink.test;

import com.mojang.authlib.GameProfile;
import dev.luca.deflink.Shots;
import dev.luca.deflink.cosmetics.Cosmetics;
import dev.luca.deflink.cosmetics.JoinIn;
import dev.luca.deflink.cosmetics.Reactions;
import dev.luca.deflink.net.HostServer;
import dev.luca.deflink.net.TeamClient;
import dev.luca.deflink.net.Wire;
import dev.luca.deflink.team.Deaths;
import dev.luca.deflink.team.Docs;
import dev.luca.deflink.team.GroupPhoto;
import dev.luca.deflink.team.Status;
import dev.luca.deflink.team.TeamActions;
import dev.luca.deflink.team.TeamStore;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.network.OtherClientPlayerEntity;
import net.minecraft.client.option.Perspective;

import java.util.UUID;

/** Group photo, death counter, status and dancing along, with a real team host. */
public class TogetherTest implements FabricClientGameTest {
	private static void say(String what, boolean ok) {
		dev.luca.deflink.DeflinkClient.LOGGER.info("TOGETHER {} {}", ok ? "passed" : "FAILED", what);
		if (!ok) throw new AssertionError(what);
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		if (System.getenv("DEFLINK_ONLY") != null && !"together".equals(System.getenv("DEFLINK_ONLY"))) return;
		TestSpeed.set(context);
		try (TestSingleplayerContext sp = context.worldBuilder().create()) {
			sp.getServer().runCommand("time set 6000");
			sp.getServer().runCommand("gamerule minecraft:immediate_respawn true");
			sp.getServer().runCommand("fill -16 200 -16 16 200 40 grass_block");
			sp.getServer().runCommand("tp @p 0.5 201 0.5 0 0");
			context.waitTicks(30);
			context.runOnClient(mc -> TeamActions.create());
			for (int i = 0; i < 400 && !TeamClient.get().isOnline(); i++) context.waitTicks(1);
			context.waitTicks(10);
			UUID mira = UUID.fromString("11111111-2222-4333-8444-555555555555"), bo = UUID.fromString("21111111-2222-4333-8444-555555555555");
			context.runOnClient(mc -> {
				say("team is up", TeamClient.get().isOnline());
				int n = 0;
				for (UUID u : new UUID[]{mira, bo}) {
					OtherClientPlayerEntity o = new OtherClientPlayerEntity(mc.world, new GameProfile(u, n == 0 ? "Mira" : "Bo"));
					o.setId(90001 + n);
					o.refreshPositionAndAngles(n == 0 ? 2.2 : -1.4, 201, 2.8, 180, 0);
					o.setHeadYaw(180); o.setBodyYaw(180);
					mc.world.addEntity(o);
					n++;
				}
				Cosmetics.testOther(mira, "dance");
			});
			context.waitTicks(30);
			context.runOnClient(mc -> say("I can join Mira", JoinIn.who() != null && JoinIn.who().getUuid().equals(mira)));
			context.takeScreenshot("tog_join_hint");
			context.runOnClient(mc -> {
				Cosmetics.join(JoinIn.who());
				Object[] a = Cosmetics.emoteOf(mc.player.getUuid()), b = Cosmetics.emoteOf(mira);
				say("same emote in step", a[0].equals(b[0]) && Math.abs((Long) a[1] - (Long) b[1]) < 30);
				say("nobody left to join", JoinIn.who() == null);
				Cosmetics.playEmote("");
				Cosmetics.playEmote("");
				Reactions.show(Cosmetics.id(mira), "laugh");
				Reactions.show(Cosmetics.id(bo), "heart");
				Reactions.show(Cosmetics.id(mc.player.getUuid()), "gg");
				mc.options.setPerspective(Perspective.FIRST_PERSON);
			});
			context.waitTicks(12);
			context.takeScreenshot("tog_reactions");
			context.runOnClient(mc -> { mc.setScreen(null); GroupPhoto.start(); });
			context.waitTicks(3);
			context.takeScreenshot("tog_photo_count");
			for (int i = 0; i < 600 && Docs.of("photo").isEmpty(); i++) context.waitTicks(1);
			context.waitTicks(20);
			context.runOnClient(mc -> {
				say("group photo is in the album", Docs.of("photo").size() == 1 && Wire.bool(Docs.of("photo").get(0).d(), "group"));
				say("HUD and view are back", !mc.options.hudHidden && mc.options.getPerspective() == Perspective.FIRST_PERSON);
				Docs.file(Docs.of("photo").get(0).id(), d -> { try { java.nio.file.Files.write(mc.runDirectory.toPath().resolve("screenshots").resolve("tog_group.jpg"), d); } catch (Exception e) { throw new RuntimeException(e); } });
			});
			context.waitTicks(20);
			// three deaths in lava: counted by the host, with the title
			for (int i = 1; i <= 3; i++) {
				int want = i;
				sp.getServer().runCommand("damage @p 1000 minecraft:lava");
				for (int k = 0; k < 400 && context.computeOnClient(mc -> Deaths.count(TeamStore.get().myUuid())) < want; k++) context.waitTicks(1);
				context.waitTicks(90);
				context.runOnClient(mc -> say("death " + want + " counted once", Deaths.count(TeamStore.get().myUuid()) == want));
			}
			context.runOnClient(mc -> {
				var st = TeamStore.get().stats.get(TeamStore.get().myUuid());
				say("title " + Deaths.title(st) + ", " + Deaths.mostly(st), Deaths.title(st).equals("Lava Expert"));
				Status.set("  Building\n§c a  castle, a really really long one ");
				say("status is one short line: " + Status.shown(), Status.shown().length() <= Status.MAX && !Status.shown().contains("§") && !Status.shown().contains("\n"));
				Status.set(Status.DND);
				int n = TeamStore.get().toasts.size();
				TeamStore.get().toast("x", null, null, 0, null);
				say("do not disturb", TeamStore.get().toasts.size() == n);
				Status.set("");
				TeamActions.disband();
			});
			context.waitTicks(60);
			context.runOnClient(mc -> say("closed", !HostServer.isRunning()));
		}
	}
}
