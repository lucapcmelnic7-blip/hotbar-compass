package dev.luca.deflink.test;

import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.config.Config;
import dev.luca.deflink.net.HostServer;
import dev.luca.deflink.net.TeamClient;
import dev.luca.deflink.team.Docs;
import dev.luca.deflink.team.Projects;
import dev.luca.deflink.team.TeamActions;
import dev.luca.deflink.team.TeamStore;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

import java.util.List;

/** Creates a team, uses it, creates another one: nothing of the first may be left, and closing really closes. */
public class TeamFlowTest implements FabricClientGameTest {
	private static void say(String what, boolean ok) { DeflinkClient.LOGGER.info("TEAMFLOW {} {}", ok ? "passed" : "FAILED", what); }

	@Override
	public void runTest(ClientGameTestContext context) {
		context.runOnClient(mc -> { mc.options.getViewDistance().setValue(3); mc.options.getSimulationDistance().setValue(5); });
		try (TestSingleplayerContext sp = context.worldBuilder().create()) {
			context.waitTicks(20);
			context.runOnClient(mc -> TeamActions.create());
			for (int i = 0; i < 400 && !TeamClient.get().isOnline(); i++) context.waitTicks(1);
			context.waitTicks(10);
			say("first team is up and I'm in it (" + TeamClient.get().status() + ", " + TeamClient.get().detail() + ")", TeamClient.get().isOnline());
			String[] first = new String[2];
			context.runOnClient(mc -> {
				first[0] = TeamStore.get().teamId;
				first[1] = Config.get().inviteCode;
				TeamStore.get().sendChat("team", "text", "hello", null);
				List<Projects.Goal> g = Projects.parse("164 iron blocks, 3 beacons and 2 stacks of oak planks");
				say("project text understood: " + g, g.size() == 3 && g.get(0).want() == 164 && g.get(2).want() == 128);
				Projects.create("Test", g);
			});
			context.waitTicks(40);
			context.runOnClient(mc -> {
				say("chat arrives", TeamStore.get().chats.getOrDefault("team", List.of()).size() == 1);
				say("project arrives", Docs.of("project").size() == 1);
				TeamActions.create();
			});
			context.waitTicks(20);
			for (int i = 0; i < 400 && !(TeamClient.get().isOnline() && !TeamStore.get().teamId.isEmpty()); i++) context.waitTicks(1);
			context.waitTicks(20);
			context.runOnClient(mc -> {
				TeamStore ts = TeamStore.get();
				say("second team is a new one", TeamClient.get().isOnline() && !ts.teamId.equals(first[0]) && !Config.get().inviteCode.equals(first[1]) && !ts.teamId.isEmpty());
				say("nothing of the old one is left", ts.chats.getOrDefault("team", List.of()).isEmpty() && Docs.of("project").isEmpty() && ts.members.size() == 1);
				TeamActions.disband();
			});
			context.waitTicks(100);
			context.runOnClient(mc -> say("closed for good", !HostServer.isRunning() && !HostServer.hasSaved() && !TeamActions.inTeam() && TeamClient.get().status() == TeamClient.Status.OFF));
		}
	}
}
