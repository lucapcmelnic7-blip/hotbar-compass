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
}
