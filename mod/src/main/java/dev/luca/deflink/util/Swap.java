package dev.luca.deflink.util;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Runs by itself after the game has closed: puts the new mod file where the old one was. No Minecraft classes here. */
public final class Swap {
	private Swap() {}

	public static void main(String[] a) throws Exception {
		long pid = Long.parseLong(a[0]);
		Path from = Path.of(a[1]), to = Path.of(a[2]);
		ProcessHandle.of(pid).ifPresent(p -> { try { p.onExit().get(10, java.util.concurrent.TimeUnit.MINUTES); } catch (Exception ignored) {} });
		Path old = to.resolveSibling(to.getFileName() + ".old");
		for (int i = 0; i < 120; i++) {
			try {
				Files.move(to, old, StandardCopyOption.REPLACE_EXISTING);
				try { Files.copy(from, to, StandardCopyOption.REPLACE_EXISTING); } catch (Exception e) { Files.move(old, to, StandardCopyOption.REPLACE_EXISTING); throw e; }
				Files.deleteIfExists(old);
				Files.deleteIfExists(from);
				return;
			} catch (Exception e) {
				Thread.sleep(500); // still locked
			}
		}
	}

	/** Start the helper (from the game, as it closes). */
	public static void launch(Path fresh, Path old) throws java.io.IOException {
			Path helper = fresh.resolveSibling("swap.jar");
			Files.copy(fresh, helper, StandardCopyOption.REPLACE_EXISTING);
			String bin = System.getProperty("java.home") + java.io.File.separator + "bin" + java.io.File.separator;
			Path java = Path.of(bin + "javaw.exe");
			if (!Files.exists(java)) java = Path.of(bin + "java");
			if (!Files.exists(java)) java = Path.of(bin + "java.exe");
			// keeps the old file's name, so nothing is ever there twice
			new ProcessBuilder(java.toString(), "-cp", helper.toString(), "dev.luca.deflink.util.Swap",
					Long.toString(ProcessHandle.current().pid()), fresh.toAbsolutePath().toString(), old.toAbsolutePath().toString())
					.redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
	}
}
