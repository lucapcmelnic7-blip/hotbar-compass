package dev.luca.deflink.ui;

import dev.luca.deflink.team.TeamStore;
import net.minecraft.client.MinecraftClient;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

import java.nio.file.Path;
import java.util.function.Consumer;

/** The computer's own "open file" window. */
final class FilePick {
	private FilePick() {}

	private static volatile boolean open;

	/** then() runs on the game thread, only if something was picked. */
	static void picture(String title, Consumer<Path> then) {
		if (open) return;
		open = true;
		Thread t = new Thread(() -> {
			MinecraftClient mc = MinecraftClient.getInstance();
			try (MemoryStack st = MemoryStack.stackPush()) {
				PointerBuffer f = st.mallocPointer(4);
				for (String e : new String[]{"*.png", "*.jpg", "*.jpeg", "*.gif"}) f.put(st.UTF8(e));
				f.flip();
				String p = TinyFileDialogs.tinyfd_openFileDialog(title, null, f, "Pictures (PNG, JPG, GIF)", false);
				if (p != null) mc.execute(() -> then.accept(Path.of(p)));
			} catch (Throwable e) {
				mc.execute(() -> TeamStore.get().notice("No file window here: drop the picture on this window instead"));
			} finally { open = false; }
		}, "Deflink file picker");
		t.setDaemon(true);
		t.start();
	}
}
