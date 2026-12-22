package dev.luca.deflink.test;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;

/**
 * Tests run client and server in step. On a machine without a graphics card the blurred loading screen takes longer than a
 * tick, the server is then always "behind" and never gets to loading chunks: the world wouldn't open at all.
 */
final class TestSpeed {
	private TestSpeed() {}

	static void set(ClientGameTestContext context) {
		context.runOnClient(mc -> {
			mc.options.getMenuBackgroundBlurriness().setValue(0);
			mc.options.getViewDistance().setValue(3);
			mc.options.getSimulationDistance().setValue(5);
		});
	}
}
