package dev.luca.deflink.browser;

import dev.luca.deflink.config.Config;
import net.dimaskama.mcef.api.MCEFApi;
import net.dimaskama.mcef.api.MCEFBrowser;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;

/** Everything that touches MCEF. Only ever loaded when MCEF Modern is installed. */
final class WebImpl {
	private WebImpl() {}

	private static MCEFBrowser browser;
	private static boolean starting;
	private static BrowserTexture tex;
	private static String pendingUrl;

	static void start() {
		if (browser != null || starting) return;
		starting = true;
		MCEFApi.getInstanceFuture().thenAccept(api -> MinecraftClient.getInstance().execute(() -> {
			try {
				String url = pendingUrl != null ? pendingUrl : Config.get().browserUrl;
				browser = api.createBrowser(url, false);
				browser.resize(Web.W, Web.H);
			} finally {
				starting = false;
			}
		}));
	}

	static String status() {
		if (browser != null) return "Ready";
		MCEFApi.Initialization i = MCEFApi.initialize();
		return switch (i.getStage()) {
			case NOT_STARTED -> "Starting…";
			case DOWNLOADING -> "Downloading the browser " + Math.round(i.getPercentage() * 100) + "% (only the first time)";
			case EXTRACTING -> "Unpacking the browser " + Math.round(i.getPercentage() * 100) + "%";
			case INSTALL, INITIALIZING -> "Starting the browser…";
			case DONE -> starting ? "Opening…" : "Ready";
		};
	}

	static boolean ready() { return browser != null; }

	static boolean hasFrame() { return browser != null && tex != null && tex.ready(); }

	static void frame() {
		if (browser == null) return;
		if (tex == null) {
			tex = new BrowserTexture();
			MinecraftClient.getInstance().getTextureManager().registerTexture(Web.TEX, tex);
		}
		if (browser.getTextureView() != null) tex.set(browser.getTexture(), browser.getTextureView());
	}

	static com.mojang.blaze3d.textures.GpuTextureView view() { return browser == null ? null : browser.getTextureView(); }

	static void open(String url) {
		Config.get().browserUrl = url;
		if (browser == null) { pendingUrl = url; start(); return; }
		browser.getCefBrowser().loadURL(url);
	}

	static String url() {
		if (browser == null) return Config.get().browserUrl;
		String u = browser.getCefBrowser().getURL();
		return u == null ? "" : u;
	}

	static void back() { if (browser != null) browser.getCefBrowser().goBack(); }
	static void forward() { if (browser != null) browser.getCefBrowser().goForward(); }
	static void reload() { if (browser != null) browser.getCefBrowser().reload(); }
	static void focus(boolean f) { if (browser != null) browser.setFocus(f); }

	static void close() {
		if (browser != null) {
			Config.get().browserUrl = url();
			browser.close();
			browser = null;
		}
		if (tex != null) {
			MinecraftClient.getInstance().getTextureManager().destroyTexture(Web.TEX);
			tex = null;
		}
	}

	private static final String VIDEO_ON = "(function(){var v=[].slice.call(document.querySelectorAll('video')).sort(function(a,b){return b.clientWidth*b.clientHeight-a.clientWidth*a.clientHeight})[0];"
			+ "if(!v)return;window.__dlv=v;v.__dlOld=v.getAttribute('style')||'';v.setAttribute('style','position:fixed!important;left:0!important;top:0!important;width:100vw!important;height:100vh!important;"
			+ "max-width:none!important;max-height:none!important;z-index:2147483647!important;background:#000!important;object-fit:contain!important');"
			+ "document.documentElement.style.overflow='hidden';})()";
	private static final String VIDEO_OFF = "(function(){var v=window.__dlv;if(!v)return;v.setAttribute('style',v.__dlOld||'');document.documentElement.style.overflow='';})()";

	static void videoOnly(boolean on) {
		if (browser == null) return;
		String js = on ? VIDEO_ON : VIDEO_OFF;
		browser.getCefBrowser().executeJavaScript(js, browser.getCefBrowser().getURL(), 0);
	}

	static void click(Click c, boolean doubled) { if (browser != null) browser.onMouseClicked(c, doubled); }
	static void release(Click c) { if (browser != null) browser.onMouseReleased(c); }
	static void move(int x, int y) { if (browser != null) browser.onMouseMoved(x, y); }
	static void scroll(int x, int y, double a) { if (browser != null) browser.onMouseScrolled(x, y, a); }
	static void key(KeyInput k, boolean down) {
		if (browser == null) return;
		if (down && (k.modifiers() & (org.lwjgl.glfw.GLFW.GLFW_MOD_CONTROL | org.lwjgl.glfw.GLFW.GLFW_MOD_SUPER)) != 0) {
			// edit shortcuts go straight to the page's edit commands (the OS clipboard is used for copy / paste)
			org.cef.browser.CefFrame f = browser.getCefBrowser().getFocusedFrame();
			if (f == null) f = browser.getCefBrowser().getMainFrame();
			if (f != null) {
				switch (k.key()) {
					case org.lwjgl.glfw.GLFW.GLFW_KEY_C -> { f.copy(); return; }
					case org.lwjgl.glfw.GLFW.GLFW_KEY_V -> { f.paste(); return; }
					case org.lwjgl.glfw.GLFW.GLFW_KEY_X -> { f.cut(); return; }
					case org.lwjgl.glfw.GLFW.GLFW_KEY_A -> { f.selectAll(); return; }
					case org.lwjgl.glfw.GLFW.GLFW_KEY_Z -> { if ((k.modifiers() & org.lwjgl.glfw.GLFW.GLFW_MOD_SHIFT) != 0) f.redo(); else f.undo(); return; }
					case org.lwjgl.glfw.GLFW.GLFW_KEY_Y -> { f.redo(); return; }
					default -> {}
				}
			}
		}
		if (down) {
			browser.onKeyPressed(k);
			// Chromium deletes on the "character" of Backspace, which the key press alone doesn't send
			if (k.key() == org.lwjgl.glfw.GLFW.GLFW_KEY_BACKSPACE) browser.onCharTyped(new CharInput(8, k.modifiers()));
		} else browser.onKeyReleased(k);
	}
	static void chr(CharInput c) { if (browser != null) browser.onCharTyped(c); }
}
