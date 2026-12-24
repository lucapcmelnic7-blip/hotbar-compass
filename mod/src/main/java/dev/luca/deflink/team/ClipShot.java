package dev.luca.deflink.team;

import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import dev.luca.deflink.DeflinkClient;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.util.Util;
import org.lwjgl.glfw.GLFW;

/** Ctrl + F2: the picture goes straight to the clipboard, ready to paste into Discord or anywhere. */
public final class ClipShot {
	private ClipShot() {}

	private static boolean was;

	public static void tick(MinecraftClient mc) {
		long w = mc.getWindow().getHandle();
		boolean down = GLFW.glfwGetKey(w, GLFW.GLFW_KEY_F2) == GLFW.GLFW_PRESS && (GLFW.glfwGetKey(w, GLFW.GLFW_KEY_LEFT_CONTROL) == GLFW.GLFW_PRESS || GLFW.glfwGetKey(w, GLFW.GLFW_KEY_RIGHT_CONTROL) == GLFW.GLFW_PRESS);
		if (down && !was && mc.isWindowFocused()) take(mc);
		was = down;
	}

	private static void take(MinecraftClient mc) {
		if (Util.getOperatingSystem() != Util.OperatingSystem.WINDOWS) { TeamStore.get().notice("Copying pictures only works on Windows"); return; }
		ScreenshotRecorder.takeScreenshot(mc.getFramebuffer(), img -> {
			int[] px = img.copyPixelsArgb();
			int iw = img.getWidth(), ih = img.getHeight();
			img.close();
			dev.luca.deflink.net.StandIn.background(() -> {
				boolean ok = false;
				try { ok = copy(dib(px, iw, ih)); } catch (Throwable e) { DeflinkClient.LOGGER.warn("Can't copy the screenshot", e); }
				boolean done = ok;
				mc.execute(() -> TeamStore.get().notice(done ? "Screenshot copied" : "The clipboard is busy, try again"));
			});
		});
	}

	/** The picture the way Windows keeps it: a small header, then rows from the bottom up, blue-green-red. */
	static byte[] dib(int[] px, int w, int h) {
		int row = (w * 3 + 3) / 4 * 4;
		java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(40 + row * h).order(java.nio.ByteOrder.LITTLE_ENDIAN);
		b.putInt(40).putInt(w).putInt(h).putShort((short) 1).putShort((short) 24).putInt(0).putInt(row * h).putInt(2835).putInt(2835).putInt(0).putInt(0);
		byte[] a = b.array();
		for (int y = 0; y < h; y++) {
			int o = 40 + (h - 1 - y) * row;
			for (int x = 0; x < w; x++) { int c = px[y * w + x]; a[o++] = (byte) c; a[o++] = (byte) (c >> 8); a[o++] = (byte) (c >> 16); }
		}
		return a;
	}

	private interface User extends Library {
		boolean OpenClipboard(Pointer w);
		boolean EmptyClipboard();
		Pointer SetClipboardData(int format, Pointer mem);
		boolean CloseClipboard();
	}
	private interface Kernel extends Library {
		Pointer GlobalLock(Pointer mem);
		boolean GlobalUnlock(Pointer mem);
		Pointer GlobalFree(Pointer mem);
	}

	private static boolean copy(byte[] d) throws Exception {
		User u = Native.load("user32", User.class);
		Kernel k = Native.load("kernel32", Kernel.class);
		Pointer m = kAlloc(d.length);
		if (m == null) return false;
		Pointer p = k.GlobalLock(m);
		if (p == null) { k.GlobalFree(m); return false; }
		p.write(0, d, 0, d.length);
		k.GlobalUnlock(m);
		for (int i = 0; i < 10; i++) {
			if (u.OpenClipboard(null)) {
				u.EmptyClipboard();
				boolean ok = u.SetClipboardData(8, m) != null; // (from now on the memory belongs to Windows)
				u.CloseClipboard();
				if (!ok) k.GlobalFree(m);
				return ok;
			}
			Thread.sleep(40); // somebody else has it open
		}
		k.GlobalFree(m);
		return false;
	}

	/** Memory other programs may read. The size is as wide as an address, which JNA only knows as a Pointer here. */
	private static Pointer kAlloc(int size) {
		return com.sun.jna.Function.getFunction("kernel32", "GlobalAlloc").invokePointer(new Object[]{2, Pointer.createConstant((long) size)});
	}
}
