package dev.luca.deflink.team;

import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.config.Config;
import dev.luca.deflink.net.StandIn;
import dev.luca.deflink.net.TeamClient;
import dev.luca.deflink.net.Version;
import net.minecraft.client.MinecraftClient;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * One-click updates: the host has a newer Deflink, you say yes, and it comes straight from the host's PC.
 * The file has to be signed by the host you know (checked while downloading); nothing is ever installed without your click.
 */
public final class Updates {
	private Updates() {}

	/** "" = nothing going on, else what to show. */
	public static volatile String state = "";
	private static volatile boolean busy;
	private static Path ready;
	private static String readyVersion = "";
	private static boolean asked;

	public static boolean isReady() { return ready != null; }
	public static boolean busy() { return busy; }
	/** A newer version on the host's PC, or "". */
	public static String available() {
		String v = TeamClient.get().hostVersion();
		return v.isEmpty() || v.equals(Version.value) || Version.jar == null || !Version.newer(v, Version.value) ? "" : v;
	}

	/** The host turned us away because our version is different. */
	static void offer() {
		String v = TeamClient.get().hostVersion();
		TeamStore ts = TeamStore.get();
		if (available().isEmpty()) {
			ts.toast("Your Deflink is newer than the host's", "The host has to update (theirs: " + (v.isEmpty() ? "older" : v) + ")", "minecraft:barrier", 0xFFFFD24A, null);
			return;
		}
		if (asked) return;
		asked = true;
		ts.ask("Update Deflink to " + v + "?", "The host already has it. It's downloaded from the host's PC, checked, and put in place when you close Minecraft.",
				"minecraft:nether_star", "Update", "Not now", Updates::install, null);
	}

	public static void install() {
		if (busy || ready != null) return;
		busy = true;
		state = "Downloading the update from the host...";
		StandIn.background(() -> {
			String end;
			try {
				String[] ver = new String[1];
				byte[] jar = TeamClient.get().fetchUpdate(ver);
				if (!Version.newer(ver[0], Version.value)) throw new Exception("The host doesn't have a newer version");
				if (jar.length < 1000 || jar[0] != 'P' || jar[1] != 'K') throw new Exception("That isn't a mod file");
				Path dir = Config.dataDir().resolve("update");
				Files.createDirectories(dir);
				Path f = dir.resolve("deflink-" + ver[0].replaceAll("[^0-9A-Za-z.+-]", "") + ".jar");
				dev.luca.deflink.util.SafeFiles.write(f, jar);
				// must really be Deflink of that version
				try (var zip = new java.util.zip.ZipFile(f.toFile())) {
					var e = zip.getEntry("fabric.mod.json");
					if (e == null) throw new Exception("That isn't a mod file");
					var j = com.google.gson.JsonParser.parseString(new String(zip.getInputStream(e).readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
					if (!DeflinkClient.MOD_ID.equals(j.get("id").getAsString())) throw new Exception("That isn't Deflink");
				}
				readyVersion = ver[0];
				ready = f;
				end = "Deflink " + ver[0] + " is ready. Close Minecraft and start it again.";
			} catch (Exception e) {
				DeflinkClient.LOGGER.warn("Update failed", e);
				end = "Update failed: " + e.getMessage();
			}
			String msg = end;
			busy = false;
			state = msg;
			MinecraftClient.getInstance().execute(() -> TeamStore.get().toast(ready != null ? "Update ready" : "Update failed", msg, "minecraft:nether_star", ready != null ? 0xFF8FE388 : 0xFFFF7A6B, null));
		});
	}

	/**
	 * The game is closing: a tiny helper waits until it's gone (Windows keeps the running mod file locked), then swaps
	 * the old file for the new one.
	 */
	public static void onExit() {
		if (ready == null || Version.jar == null || !Files.isRegularFile(Version.jar)) return;
		try {
			Path helper = ready.resolveSibling("swap.jar");
			Files.copy(ready, helper, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
			String bin = System.getProperty("java.home") + java.io.File.separator + "bin" + java.io.File.separator;
			Path java = Path.of(bin + "javaw.exe");
			if (!Files.exists(java)) java = Path.of(bin + "java");
			if (!Files.exists(java)) java = Path.of(bin + "java.exe");
			// keeps the old file's name, so nothing is ever there twice
			new ProcessBuilder(java.toString(), "-cp", helper.toString(), "dev.luca.deflink.util.Swap",
					Long.toString(ProcessHandle.current().pid()), ready.toAbsolutePath().toString(), Version.jar.toAbsolutePath().toString())
					.redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
		} catch (Exception e) {
			DeflinkClient.LOGGER.warn("Could not start the update helper", e);
		}
	}
}
