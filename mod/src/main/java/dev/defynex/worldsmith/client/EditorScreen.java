package dev.defynex.worldsmith.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import dev.defynex.worldsmith.DimSettings;
import dev.defynex.worldsmith.net.Net;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;
import org.lwjgl.glfw.GLFW;

import java.util.*;
import java.util.function.*;

/** The Worldsmith editor: your dimensions on the left, their settings on the right. Every change applies live. */
public class EditorScreen extends Screen {
	public enum Tab { GENERAL, SKY, TIME, PHYSICS, RULES, SOUND }
	private enum ColorTarget { SKY, FOG, WATER_FOG, CLOUDS }

	private static final int BG = 0xFF1C1C1F, WELL = 0xFF141416, ACC = 0xFFE89868, TXT = 0xFFEBECF0, MUT = 0xFF96989F, DIM = 0xFF64666E;

	// kept between openings
	private static List<DimSettings> dims = new ArrayList<>();
	private static List<String> sounds = new ArrayList<>();
	private static String selected = "", here = "";
	private static Tab tab = Tab.GENERAL;
	private static ColorTarget colorTarget = ColorTarget.SKY;
	/** Offline preview data used by the screenshot test. */
	public static boolean offline = false;

	private DimSettings edit;
	private int dirty = 0;
	private int px, py, pw, ph, listTop, scroll = 0;
	private boolean creating = false;
	private String newName = "";
	private DimSettings.Template newTemplate = DimSettings.Template.VOID;
	private long deleteArmed = 0;
	private int svX, svY, svW, svH, hueY;
	private int dragging = 0; // 1 = saturation/value square, 2 = hue bar
	private float hue, sat, val;

	private final Screen parent;

	public EditorScreen() { this(null); }

	public EditorScreen(Screen parent) {
		super(Text.literal("Worldsmith"));
		this.parent = parent;
	}

	public static void receive(String dimsJson, String current, String soundsJson, boolean open) {
		List<DimSettings> list = new ArrayList<>();
		try {
			JsonArray a = JsonParser.parseString(dimsJson).getAsJsonArray();
			for (JsonElement e : a) list.add(DimSettings.fromJson(e.toString()));
		} catch (Exception ignored) {}
		List<String> snd = new ArrayList<>();
		try {
			for (JsonElement e : JsonParser.parseString(soundsJson).getAsJsonArray()) snd.add(e.getAsJsonObject().get("name").getAsString());
		} catch (Exception ignored) {}
		var mc = net.minecraft.client.MinecraftClient.getInstance();
		if (mc.currentScreen instanceof EditorScreen s) {
			if (s.dirty > 0 && !open) return; // don't overwrite what you are typing
			if (selected.isEmpty() || find(selected) == null) {
				dims = list;
				selected = !current.isEmpty() ? current : list.isEmpty() ? "" : list.get(0).id;
			}
			dims = list;
			sounds = snd;
			here = current;
			s.reload();
		} else if (open) {
			dims = list;
			sounds = snd;
			here = current;
			if (selected.isEmpty() || find(selected) == null) selected = !current.isEmpty() ? current : list.isEmpty() ? "" : list.get(0).id;
			mc.setScreen(new EditorScreen());
		}
	}

	public static void preview(List<DimSettings> fake, List<String> fakeSounds, Tab t) {
		dims = fake;
		sounds = fakeSounds;
		selected = fake.isEmpty() ? "" : fake.get(0).id;
		here = selected;
		tab = t;
		offline = true;
	}

	private static DimSettings find(String id) {
		for (DimSettings d : dims) if (d.id.equals(id)) return d;
		return null;
	}

	private void reload() {
		DimSettings d = find(selected);
		edit = d == null ? null : d.copy();
		readColor();
		clearAndInit();
	}

	@Override
	public boolean shouldPause() { return false; }

	// ================================================================== layout

	@Override
	protected void init() {
		pw = Math.min(width - 16, 560);
		ph = Math.min(height - 16, 330);
		px = (width - pw) / 2;
		py = (height - ph) / 2;
		if (edit == null || !edit.id.equals(selected)) {
			DimSettings d = find(selected);
			edit = d == null ? null : d.copy();
			readColor();
		}
		// left column
		int lx = px + 8, lw = 132;
		listTop = py + 30;
		int by = py + ph - 26;
		if (creating) {
			TextFieldWidget name = field(lx, by - 44, lw, 18, newName, "name_like_this");
			name.setChangedListener(s -> newName = s);
			setInitialFocus(name);
			cycle(lx, by - 22, lw, "Template", DimSettings.Template.values(), () -> newTemplate, v -> newTemplate = v);
			button(lx, by, lw / 2 - 1, "Create", () -> {
				String id = DimSettings.cleanId(newName);
				if (id.isEmpty()) return;
				send(new Net.Action("create", id, newTemplate.name()));
				selected = id;
				creating = false;
				clearAndInit();
			});
			button(lx + lw / 2 + 1, by, lw / 2 - 1, "Cancel", () -> { creating = false; clearAndInit(); });
		} else {
			int bw = (lw - 4) / 3;
			button(lx, by, bw, "+ New", () -> { creating = true; newName = ""; clearAndInit(); });
			ButtonWidget clone = button(lx + bw + 2, by, bw, "Clone", () -> {
				if (edit == null) return;
				String to = uniqueName(edit.id + "_copy");
				send(new Net.Action("clone", edit.id, to));
				selected = to;
			});
			boolean armed = System.currentTimeMillis() - deleteArmed < 4000;
			ButtonWidget del = button(lx + 2 * bw + 4, by, bw, armed ? "Sure?" : "Delete", () -> {
				if (edit == null) return;
				if (System.currentTimeMillis() - deleteArmed < 4000) {
					send(new Net.Action("delete", edit.id, ""));
					deleteArmed = 0;
					selected = "";
				} else deleteArmed = System.currentTimeMillis();
				clearAndInit();
			});
			clone.active = del.active = edit != null;
		}

		// tabs
		int rx = px + lw + 18, rw = pw - lw - 26;
		String[] names = {"Main", "Sky", "Time", "Physics", "Rules", "Sound"};
		int tw = (rw - 10) / 6;
		for (int i = 0; i < names.length; i++) {
			Tab t = Tab.values()[i];
			ButtonWidget b = button(rx + i * (tw + 2), py + 8, tw, names[i], () -> { tab = t; clearAndInit(); });
			b.active = t != tab;
		}
		if (edit == null) return;
		int y = py + 36, x2 = rx + rw / 2 + 2, hw = rw / 2 - 2;
		DimSettings e = edit;
		switch (tab) {
			case GENERAL -> {
				TextFieldWidget name = field(rx, y + 10, hw, 18, e.name, "Display name");
				name.setChangedListener(s -> { e.name = s; changed(); });
				TextFieldWidget layers = field(rx, y + 44, rw, 18, e.layers, "minecraft:stone*10,minecraft:grass_block*1");
				layers.setMaxLength(600);
				layers.setChangedListener(s -> { e.layers = s; changed(); });
				y += 74;
				button(rx, y, hw, "Teleport there", () -> send(new Net.Action("tp", e.id, "")));
				button(x2, y, hw, "Set spawn here", () -> send(new Net.Action("setspawn", e.id, "")));
				y += 22;
				button(rx, y, hw, "Test (Y)", () -> { send(new Net.Action("test", e.id, "")); close(); });
				button(x2, y, hw, "Leave dimension", () -> send(new Net.Action("leave", e.id, "")));
			}
			case SKY -> {
				toggle(rx, y, hw, "Custom sky", () -> e.customSky, v -> e.customSky = v);
				cycle(x2, y, hw, "Colour", ColorTarget.values(), () -> colorTarget, v -> { colorTarget = v; readColor(); });
				y += 24;
				svX = rx; svY = y; svW = hw; svH = 64; hueY = y + 68;
				TextFieldWidget hex = field(x2, y, 70, 18, String.format(Locale.ROOT, "#%06X", colorValue()), "#RRGGBB");
				hex.setMaxLength(7);
				hex.setChangedListener(s -> {
					String v = s.startsWith("#") ? s.substring(1) : s;
					if (v.length() == 6) try { setColor(Integer.parseInt(v, 16)); readColor(); } catch (NumberFormatException ignored) {}
				});
				slider(x2, y + 22, hw, 0, 512, e.fogStart, v -> "Fog starts: " + Math.round(v), v -> e.fogStart = (float) v);
				slider(x2, y + 44, hw, 8, 1024, e.fogEnd, v -> "Fog ends: " + Math.round(v), v -> e.fogEnd = (float) v);
				y += 82;
				toggle(rx, y, hw, "Clouds", () -> e.clouds, v -> e.clouds = v);
				slider(x2, y, hw, -64, 400, e.cloudHeight, v -> "Cloud height: " + Math.round(v), v -> e.cloudHeight = (float) v);
				y += 22;
				slider(rx, y, hw, 0, 1, e.stars, v -> "Stars: " + Math.round(v * 100) + "%", v -> e.stars = (float) v);
				slider(x2, y, hw, 0, 1, e.skyLight, v -> "Sky light: " + Math.round(v * 100) + "%", v -> e.skyLight = (float) v);
			}
			case TIME -> {
				toggle(rx, y, hw, "Frozen time", () -> e.time >= 0, v -> e.time = v ? 6000 : -1);
				if (e.time >= 0) slider(x2, y, hw, 0, 23999, e.time, v -> "Time: " + clock(Math.round(v)), v -> e.time = Math.round(v));
				y += 24;
				cycle(rx, y, hw, "Weather", DimSettings.Weather.values(), () -> e.weather, v -> e.weather = v);
				y += 24;
				cycle(rx, y, hw, "Particles", DimSettings.Particles.values(), () -> e.particles, v -> e.particles = v);
				slider(x2, y, hw, 0, 1, e.particleDensity, v -> "Amount: " + Math.round(v * 100) + "%", v -> e.particleDensity = (float) v);
			}
			case PHYSICS -> {
				slider(rx, y, hw, 0.05, 4, e.gravity, v -> String.format(Locale.ROOT, "Gravity: %.2fx", v), v -> e.gravity = (float) v);
				slider(x2, y, hw, 0, 5, e.jump, v -> String.format(Locale.ROOT, "Jump: %.2fx", v), v -> e.jump = (float) v);
				y += 22;
				slider(rx, y, hw, 0.1, 5, e.speed, v -> String.format(Locale.ROOT, "Speed: %.2fx", v), v -> e.speed = (float) v);
				toggle(x2, y, hw, "Fall damage", () -> e.fallDamage, v -> e.fallDamage = v);
				y += 26;
				toggle(rx, y, hw, "Death height", () -> e.deathY > -999, v -> e.deathY = v ? 0 : -999);
				if (e.deathY > -999) slider(x2, y, hw, -64, 320, e.deathY, v -> "Below y " + Math.round(v), v -> e.deathY = (int) Math.round(v));
			}
			case RULES -> {
				cycle(rx, y, hw, "Game mode", DimSettings.Mode.values(), () -> e.mode, v -> e.mode = v);
				cycle(x2, y, hw, "On death", DimSettings.DeathAction.values(), () -> e.deathAction, v -> e.deathAction = v);
				y += 24;
				toggle(rx, y, hw, "Hunger", () -> e.hunger, v -> e.hunger = v);
				toggle(x2, y, hw, "PvP", () -> e.pvp, v -> e.pvp = v);
				y += 22;
				toggle(rx, y, hw, "Protect blocks", () -> e.protect, v -> e.protect = v);
				toggle(x2, y, hw, "Separate inventory", () -> e.separateInventory, v -> e.separateInventory = v);
			}
			case SOUND -> {
				List<String> opts = new ArrayList<>();
				opts.add("");
				opts.addAll(sounds);
				if (!e.music.isEmpty() && !opts.contains(e.music)) opts.add(e.music);
				button(rx, y, rw, "Music: " + (e.music.isEmpty() ? "none" : e.music), () -> {
					int i = opts.indexOf(e.music);
					e.music = opts.get((i + 1) % opts.size());
					changed();
					clearAndInit();
				});
				y += 22;
				slider(rx, y, hw, 0, 1, e.musicVolume, v -> "Volume: " + Math.round(v * 100) + "%", v -> e.musicVolume = (float) v);
				button(x2, y, hw, "Rescan folder", () -> send(new Net.Action("rescan", "", "")));
			}
		}
	}

	private String uniqueName(String base) {
		String n = DimSettings.cleanId(base);
		int i = 2;
		while (find(n) != null) n = DimSettings.cleanId(base) + i++;
		return n;
	}

	private static String clock(long t) {
		long h = (t / 1000 + 6) % 24, m = (t % 1000) * 60 / 1000;
		String word = t < 1000 ? "dawn" : t < 11000 ? "day" : t < 13000 ? "dusk" : t < 23000 ? "night" : "dawn";
		return String.format(Locale.ROOT, "%02d:%02d %s", h, m, word);
	}

	// ================================================================== colour picker

	private int colorValue() {
		if (edit == null) return 0;
		return switch (colorTarget) {
			case SKY -> edit.skyColor;
			case FOG -> edit.fogColor;
			case WATER_FOG -> edit.waterFogColor;
			case CLOUDS -> edit.cloudColor;
		};
	}

	private void setColor(int rgb) {
		if (edit == null) return;
		rgb &= 0xFFFFFF;
		switch (colorTarget) {
			case SKY -> edit.skyColor = rgb;
			case FOG -> edit.fogColor = rgb;
			case WATER_FOG -> edit.waterFogColor = rgb;
			case CLOUDS -> edit.cloudColor = rgb;
		}
		changed();
	}

	private void readColor() {
		int c = colorValue();
		float r = (c >> 16 & 255) / 255f, g = (c >> 8 & 255) / 255f, b = (c & 255) / 255f;
		float max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b)), d = max - min;
		val = max;
		sat = max == 0 ? 0 : d / max;
		if (d == 0) hue = 0;
		else if (max == r) hue = ((g - b) / d % 6 + 6) % 6 / 6f;
		else if (max == g) hue = ((b - r) / d + 2) / 6f;
		else hue = ((r - g) / d + 4) / 6f;
	}

	private static int hsv(float h, float s, float v) {
		return MathHelper.hsvToRgb(MathHelper.clamp(h, 0f, 0.9999f), MathHelper.clamp(s, 0f, 1f), MathHelper.clamp(v, 0f, 1f)) & 0xFFFFFF;
	}

	private boolean pickAt(double mx, double my) {
		if (dragging == 1 || (dragging == 0 && mx >= svX && mx < svX + svW && my >= svY && my < svY + svH)) {
			sat = (float) MathHelper.clamp((mx - svX) / svW, 0, 1);
			val = (float) MathHelper.clamp(1 - (my - svY) / svH, 0, 1);
			setColor(hsv(hue, sat, val));
			return true;
		}
		if (dragging == 2 || (dragging == 0 && mx >= svX && mx < svX + svW && my >= hueY && my < hueY + 8)) {
			hue = (float) MathHelper.clamp((mx - svX) / svW, 0, 0.9999);
			setColor(hsv(hue, sat, val));
			return true;
		}
		return false;
	}

	// ================================================================== input

	@Override
	public boolean mouseClicked(Click click, boolean doubled) {
		if (super.mouseClicked(click, doubled)) return true;
		if (click.button() != 0) return false;
		double mx = click.x(), my = click.y();
		if (tab == Tab.SKY && edit != null) {
			if (mx >= svX && mx < svX + svW && my >= svY && my < svY + svH) { dragging = 1; pickAt(mx, my); return true; }
			if (mx >= svX && mx < svX + svW && my >= hueY && my < hueY + 8) { dragging = 2; pickAt(mx, my); return true; }
		}
		int lx = px + 8, lw = 132;
		int rows = rowsVisible();
		for (int i = 0; i < rows && i + scroll < dims.size(); i++) {
			int ry = listTop + i * 22;
			if (mx >= lx && mx < lx + lw && my >= ry && my < ry + 20) {
				flush();
				selected = dims.get(i + scroll).id;
				edit = null;
				creating = false;
				clearAndInit();
				return true;
			}
		}
		return false;
	}

	@Override
	public boolean mouseDragged(Click click, double dx, double dy) {
		if (dragging != 0 && pickAt(click.x(), click.y())) return true;
		return super.mouseDragged(click, dx, dy);
	}

	@Override
	public boolean mouseReleased(Click click) {
		if (dragging != 0) {
			dragging = 0;
			clearAndInit(); // refresh the hex field
		}
		return super.mouseReleased(click);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double h, double v) {
		if (mx < px + 140) {
			scroll = MathHelper.clamp(scroll - (int) Math.signum(v), 0, Math.max(0, dims.size() - rowsVisible()));
			return true;
		}
		return super.mouseScrolled(mx, my, h, v);
	}

	@Override
	public boolean keyPressed(KeyInput key) {
		if (key.key() == GLFW.GLFW_KEY_ESCAPE) { close(); return true; }
		return super.keyPressed(key);
	}

	private int rowsVisible() { return Math.max(1, (ph - 30 - (creating ? 76 : 32)) / 22); }

	// ================================================================== sending

	private void changed() {
		if (edit == null) return;
		dirty = 5;
	}

	@Override
	public void tick() {
		if (dirty > 0 && --dirty == 0) flushNow();
	}

	private void flush() {
		if (dirty > 0) { dirty = 0; flushNow(); }
	}

	private void flushNow() {
		if (edit == null) return;
		edit.sanitize();
		DimSettings d = find(edit.id);
		if (d != null) dims.set(dims.indexOf(d), edit.copy());
		if (!offline) send(new Net.Update(edit.id, edit.toJson()));
	}

	private void send(net.minecraft.network.packet.CustomPayload p) {
		if (offline || client == null || client.getNetworkHandler() == null) return;
		if (ClientPlayNetworking.canSend(p.getId())) ClientPlayNetworking.send(p);
	}

	@Override
	public void close() {
		flush();
		if (client != null) client.setScreen(parent);
	}

	// ================================================================== drawing

	@Override
	public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
		ctx.fill(0, 0, width, height, 0x90000000);
	}

	@Override
	public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
		renderBackground(ctx, mouseX, mouseY, delta);
		ctx.fill(px, py, px + pw, py + ph, 0xFF000000);
		ctx.fill(px + 1, py + 1, px + pw - 1, py + ph - 1, BG);
		ctx.fill(px + 1, py + 1, px + pw - 1, py + 2, 0xFF3A3A40);
		int lx = px + 8, lw = 132;
		ctx.drawText(textRenderer, "Worldsmith", lx, py + 12, ACC, true);
		well(ctx, lx - 2, listTop - 2, lx + lw + 2, py + ph - 30 - (creating ? 46 : 0));
		int rows = rowsVisible();
		if (dims.isEmpty()) ctx.drawText(textRenderer, "No dimensions yet", lx + 4, listTop + 4, MUT, false);
		for (int i = 0; i < rows && i + scroll < dims.size(); i++) {
			DimSettings d = dims.get(i + scroll);
			int ry = listTop + i * 22;
			boolean sel = d.id.equals(selected);
			boolean hov = mouseX >= lx && mouseX < lx + lw && mouseY >= ry && mouseY < ry + 20;
			if (sel) { ctx.fill(lx, ry, lx + lw, ry + 20, 0x40E89868); ctx.fill(lx, ry, lx + 2, ry + 20, ACC); }
			else if (hov) ctx.fill(lx, ry, lx + lw, ry + 20, 0x18FFFFFF);
			ctx.fill(lx + 6, ry + 5, lx + 16, ry + 15, 0xFF000000);
			ctx.fill(lx + 7, ry + 6, lx + 15, ry + 14, 0xFF000000 | d.skyColor);
			ctx.drawText(textRenderer, textRenderer.trimToWidth(d.name, lw - 26), lx + 21, ry + 2, TXT, false);
			ctx.drawText(textRenderer, textRenderer.trimToWidth(d.id + (d.id.equals(here) ? "  (you)" : ""), lw - 26), lx + 21, ry + 11, d.id.equals(here) ? ACC : DIM, false);
		}
		if (creating) ctx.drawText(textRenderer, "New dimension", lx, py + ph - 82, MUT, false);

		int rx = px + lw + 18, rw = pw - lw - 26;
		if (edit == null) {
			ctx.drawCenteredTextWithShadow(textRenderer, "Create a dimension with + New", rx + rw / 2, py + ph / 2, MUT);
			super.render(ctx, mouseX, mouseY, delta);
			return;
		}
		int y = py + 36, x2 = rx + rw / 2 + 2;
		switch (tab) {
			case GENERAL -> {
				ctx.drawText(textRenderer, "Name", rx, y, MUT, false);
				ctx.drawText(textRenderer, textRenderer.trimToWidth(edit.id + " · " + edit.template.name().toLowerCase(Locale.ROOT), rw / 2 - 6), x2 + 4, y + 15, DIM, false);
				ctx.drawText(textRenderer, textRenderer.trimToWidth("Layers for new chunks (bottom to top, block*count)", rw), rx, y + 34, MUT, false);
				int iy = y + 122;
				ctx.drawText(textRenderer, String.format(Locale.ROOT, "Spawn: %.1f  %.1f  %.1f", edit.spawnX, edit.spawnY, edit.spawnZ), rx, iy, MUT, false);
				wrap(ctx, "Builders (ops) keep creative and their items here. Press Y inside to play it as a normal player.", rx, iy + 14, rw, DIM);
			}
			case SKY -> drawPicker(ctx);
			case TIME -> {
				wrap(ctx, "Weather and falling particles show for everyone inside.", rx, y + 74, rw, DIM);
			}
			case PHYSICS -> {
				wrap(ctx, "Physics apply to everyone, builders too.", rx, y + 74, rw, DIM);
			}
			case RULES -> {
				wrap(ctx, "Rules apply to players. Builders are free unless they are in test mode (Y).", rx, y + 74, rw, DIM);
			}
			case SOUND -> {
				int ny = wrap(ctx, "Put .ogg files in world/worldsmith/sounds on the server, then press Rescan. Players download them once.", rx, y + 52, rw, MUT);
				wrap(ctx, sounds.size() + " sounds available. Music loops without gaps.", rx, ny + 6, rw, DIM);
			}
		}
		super.render(ctx, mouseX, mouseY, delta);
	}

	private void drawPicker(DrawContext ctx) {
		// saturation (x) / brightness (y) square for the current hue, drawn in 4px cells
		int cell = 4;
		for (int i = 0; i < svW; i += cell)
			for (int j = 0; j < svH; j += cell) {
				int c = hsv(hue, (i + cell / 2f) / svW, 1 - (j + cell / 2f) / svH);
				ctx.fill(svX + i, svY + j, Math.min(svX + svW, svX + i + cell), Math.min(svY + svH, svY + j + cell), 0xFF000000 | c);
			}
		for (int i = 0; i < svW; i += 2) ctx.fill(svX + i, hueY, Math.min(svX + svW, svX + i + 2), hueY + 8, 0xFF000000 | hsv((float) i / svW, 1, 1));
		int cx = svX + (int) (sat * (svW - 1)), cy = svY + (int) ((1 - val) * (svH - 1));
		ctx.fill(cx - 2, cy - 2, cx + 3, cy + 3, 0xFF000000);
		ctx.fill(cx - 1, cy - 1, cx + 2, cy + 2, 0xFFFFFFFF);
		int hx = svX + (int) (hue * (svW - 1));
		ctx.fill(hx - 1, hueY - 2, hx + 2, hueY + 10, 0xFFFFFFFF);
		int sw = svX + svW + 4 + 76;
		ctx.fill(sw, svY, sw + 30, svY + 18, 0xFF000000);
		ctx.fill(sw + 1, svY + 1, sw + 29, svY + 17, 0xFF000000 | colorValue());
	}

	private int wrap(DrawContext ctx, String text, int x, int y, int w, int color) {
		for (var line : textRenderer.wrapLines(Text.literal(text), w)) {
			ctx.drawText(textRenderer, line, x, y, color, false);
			y += 10;
		}
		return y;
	}

	private void well(DrawContext ctx, int a, int b, int c, int d) {
		ctx.fill(a, b, c, d, WELL);
		ctx.fill(a, b, c, b + 1, 0xFF060608);
		ctx.fill(a, d - 1, c, d, 0xFF46464E);
	}

	// ================================================================== widget helpers

	private ButtonWidget button(int x, int y, int w, String label, Runnable action) {
		return addDrawableChild(ButtonWidget.builder(Text.literal(label), b -> action.run()).dimensions(x, y, w, 20).build());
	}

	private TextFieldWidget field(int x, int y, int w, int h, String value, String placeholder) {
		TextFieldWidget f = new TextFieldWidget(textRenderer, x, y, w, h, Text.literal(placeholder));
		f.setMaxLength(64);
		f.setText(value == null ? "" : value);
		f.setPlaceholder(Text.literal(placeholder));
		addDrawableChild(f);
		return f;
	}

	private void toggle(int x, int y, int w, String label, BooleanSupplier get, Consumer<Boolean> set) {
		Supplier<Text> msg = () -> Text.literal(label + ": " + (get.getAsBoolean() ? "ON" : "OFF"));
		addDrawableChild(ButtonWidget.builder(msg.get(), b -> {
			set.accept(!get.getAsBoolean());
			changed();
			clearAndInit();
		}).dimensions(x, y, w, 20).build());
	}

	private <E extends Enum<E>> void cycle(int x, int y, int w, String label, E[] values, Supplier<E> get, Consumer<E> set) {
		Supplier<Text> msg = () -> Text.literal(label + ": " + pretty(get.get()));
		addDrawableChild(ButtonWidget.builder(msg.get(), b -> {
			int i = get.get().ordinal();
			set.accept(values[(i + 1) % values.length]);
			if (values[0] instanceof DimSettings.Template) b.setMessage(msg.get());
			else { changed(); clearAndInit(); }
		}).dimensions(x, y, w, 20).build());
	}

	private static String pretty(Enum<?> e) {
		String s = e.name().replace('_', ' ').toLowerCase(Locale.ROOT);
		return Character.toUpperCase(s.charAt(0)) + s.substring(1);
	}

	private void slider(int x, int y, int w, double min, double max, double cur, DoubleFunction<String> label, DoubleConsumer set) {
		addDrawableChild(new Slider(x, y, w, min, max, cur, label, v -> { set.accept(v); changed(); }));
	}

	private static class Slider extends SliderWidget {
		private final double min, max;
		private final DoubleFunction<String> label;
		private final DoubleConsumer set;

		Slider(int x, int y, int w, double min, double max, double cur, DoubleFunction<String> label, DoubleConsumer set) {
			super(x, y, w, 20, Text.empty(), (MathHelper.clamp(cur, min, max) - min) / (max - min));
			this.min = min;
			this.max = max;
			this.label = label;
			this.set = set;
			updateMessage();
		}

		private double real() { return min + (max - min) * value; }

		@Override
		protected void updateMessage() { if (label != null) setMessage(Text.literal(label.apply(real()))); }

		@Override
		protected void applyValue() { set.accept(real()); }
	}
}
