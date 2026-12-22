package dev.luca.deflink.browser;

import dev.luca.deflink.DeflinkClient;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.Click;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.util.Identifier;

/**
 * The in-game browser, safe to call whether or not MCEF Modern is installed: without it everything here
 * just says "not available" (none of MCEF's classes are touched unless the mod is there).
 */
public final class Web {
	private Web() {}

	public static final int W = 1280, H = 720;
	public static final Identifier TEX = Identifier.of(DeflinkClient.MOD_ID, "browser/main");
	public static final String MCEF_PAGE = "https://modrinth.com/mod/mcef-modern";

	public static boolean installed() { return FabricLoader.getInstance().isModLoaded("mcef-modern"); }

	private static boolean failed;

	private static boolean ok() { return installed() && !failed; }

	private static void fail(Throwable t) {
		failed = true;
		DeflinkClient.LOGGER.warn("Browser failed", t);
	}

	/** Start the browser (downloads Chromium the first time). */
	public static void start() {
		if (!ok()) return;
		try { WebImpl.start(); } catch (Throwable t) { fail(t); }
	}

	/** "Ready", or what it's doing (downloading 40%...), or why it can't. */
	public static String status() {
		if (!installed()) return "Needs the MCEF Modern mod";
		if (failed) return "The browser couldn't start (see the log)";
		try { return WebImpl.status(); } catch (Throwable t) { fail(t); return "The browser couldn't start"; }
	}

	public static boolean ready() {
		if (!ok()) return false;
		try { return WebImpl.ready(); } catch (Throwable t) { fail(t); return false; }
	}

	/** Has a picture to show. */
	public static boolean hasFrame() {
		if (!ok()) return false;
		try { return WebImpl.hasFrame(); } catch (Throwable t) { fail(t); return false; }
	}

	public static void open(String url) {
		if (!ok()) return;
		try { WebImpl.open(fixUrl(url)); } catch (Throwable t) { fail(t); }
	}

	public static String url() {
		if (!ok()) return "";
		try { return WebImpl.url(); } catch (Throwable t) { fail(t); return ""; }
	}

	public static void back() { if (ok()) try { WebImpl.back(); } catch (Throwable t) { fail(t); } }
	public static void forward() { if (ok()) try { WebImpl.forward(); } catch (Throwable t) { fail(t); } }
	public static void reload() { if (ok()) try { WebImpl.reload(); } catch (Throwable t) { fail(t); } }
	public static void stop() { if (ok()) try { WebImpl.close(); } catch (Throwable t) { fail(t); } }
	public static void focus(boolean f) { if (ok()) try { WebImpl.focus(f); } catch (Throwable t) { fail(t); } }
	public static void videoOnly(boolean on) { if (ok()) try { WebImpl.videoOnly(on); } catch (Throwable t) { fail(t); } }

	/** Mouse / keys, in browser pixels (0..W, 0..H). */
	public static void click(Click c, double bx, double by, boolean doubled) { if (ok()) try { WebImpl.click(new Click(bx, by, c.buttonInfo()), doubled); } catch (Throwable t) { fail(t); } }
	public static void release(Click c, double bx, double by) { if (ok()) try { WebImpl.release(new Click(bx, by, c.buttonInfo())); } catch (Throwable t) { fail(t); } }
	public static void move(double bx, double by) { if (ok()) try { WebImpl.move((int) bx, (int) by); } catch (Throwable t) { fail(t); } }
	public static void scroll(double bx, double by, double amount) { if (ok()) try { WebImpl.scroll((int) bx, (int) by, amount); } catch (Throwable t) { fail(t); } }
	public static void key(KeyInput k, boolean down) { if (ok()) try { WebImpl.key(k, down); } catch (Throwable t) { fail(t); } }
	public static void chr(CharInput c) { if (ok()) try { WebImpl.chr(c); } catch (Throwable t) { fail(t); } }

	/** Called every frame before drawing: keeps the texture pointing at the browser's latest picture. */
	public static void frame() {
		if (!ok()) return;
		try { WebImpl.frame(); } catch (Throwable t) { fail(t); }
	}

	/** The browser's picture on the graphics card, or null. */
	public static com.mojang.blaze3d.textures.GpuTextureView view() {
		if (!ok()) return null;
		try { return WebImpl.view(); } catch (Throwable t) { fail(t); return null; }
	}

	/** Typed text to a web address (or a search). */
	public static String fixUrl(String s) {
		s = s.trim();
		if (s.isEmpty()) return "about:blank";
		if (s.matches("(?i)^(https?|file|about|data):.*")) return s;
		if (!s.contains(" ") && s.contains(".") && !s.endsWith(".")) return "https://" + s;
		return "https://www.google.com/search?q=" + java.net.URLEncoder.encode(s, java.nio.charset.StandardCharsets.UTF_8);
	}
}
