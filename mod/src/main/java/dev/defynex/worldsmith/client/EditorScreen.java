package dev.defynex.worldsmith.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import dev.defynex.worldsmith.DimSettings;
import dev.defynex.worldsmith.net.Net;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.input.KeyInput;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;
import org.lwjgl.glfw.GLFW;

import java.util.*;
import java.util.function.*;

/** The Worldsmith editor: dimension cards on the left, icon tabs and live settings on the right. */
public class EditorScreen extends Screen {
	public enum Tab {
		MAIN("Main", Items.FILLED_MAP), SKY("Sky", Items.ELYTRA), FOG("Fog", Items.COBWEB), PARTICLES("Particles", Items.BLAZE_POWDER),
		TIME("Time & weather", Items.CLOCK), WORLD("World", Items.GRASS_BLOCK), PHYSICS("Physics", Items.FEATHER),
		RULES("Rules", Items.WRITABLE_BOOK), SOUND("Sound", Items.JUKEBOX);
		final String title;
		final ItemStack icon;
		Tab(String title, net.minecraft.item.Item icon) { this.title = title; this.icon = new ItemStack(icon); }
	}

	// palette
	static final int BG = 0xFF1C1C1F, SIDE = 0xFF161618, CARD = 0xFF222227, LINE = 0xFF2C2C33, ACC = 0xFFE89868, ACC_DIM = 0xFF8C5A3E,
			TXT = 0xFFEBECF0, MUT = 0xFF96989F, DIM = 0xFF64666E, TRACK = 0xFF3A3A42, RED = 0xFFE06060;

	private static List<DimSettings> dims = new ArrayList<>();
	private static List<String> sounds = new ArrayList<>();
	private static String selected = "", here = "";
	private static Tab tab = Tab.MAIN;
	public static boolean offline = false;
	/** Used by the screenshot test to open the picker. */
	public static String testPicker = null;

	private final Screen parent;
	private DimSettings edit;
	private int dirty = 0;
	private int px, py, pw, ph, listX, listW, cx, cy, cw, ch;
	private int listScroll = 0, scroll = 0, contentHeight = 0;
	private final List<Row> rows = new ArrayList<>();
	private Row dragRow;
	private long deleteArmed = 0;
	private TextFieldWidget nameField, layersField, searchField, newField;
	private Picker picker;
	private boolean creating;
	private String newName = "";
	private DimSettings.Template newTemplate = DimSettings.Template.FLAT;

	public EditorScreen() { this(null); }

	public EditorScreen(Screen parent) {
		super(Text.literal("Worldsmith"));
		this.parent = parent;
	}

	// ================================================================== data in

	public static void receive(String dimsJson, String current, String soundsJson, boolean open) {
		List<DimSettings> list = new ArrayList<>();
		try {
			for (JsonElement e : JsonParser.parseString(dimsJson).getAsJsonArray()) list.add(DimSettings.fromJson(e.toString()));
		} catch (Exception ignored) {}
		List<String> snd = new ArrayList<>();
		try {
			for (JsonElement e : JsonParser.parseString(soundsJson).getAsJsonArray()) snd.add(e.getAsJsonObject().get("name").getAsString());
		} catch (Exception ignored) {}
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.currentScreen instanceof EditorScreen s) {
			if (s.dirty > 0 && !open) return;
			dims = list;
			sounds = snd;
			here = current;
			if (selected.isEmpty() || find(selected) == null) selected = !current.isEmpty() ? current : list.isEmpty() ? "" : list.get(0).id;
			s.edit = null;
			s.clearAndInit();
		} else if (open) {
			dims = list;
			sounds = snd;
			here = current;
			if (selected.isEmpty() || find(selected) == null) selected = !current.isEmpty() ? current : list.isEmpty() ? "" : list.get(0).id;
			mc.setScreen(new EditorScreen());
		}
	}

	public static void preview(List<DimSettings> fake, List<String> fakeSounds, Tab t) {
		dims = new ArrayList<>(fake);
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

	@Override
	public boolean shouldPause() { return false; }

	// ================================================================== layout

	@Override
	protected void init() {
		pw = Math.min(width - 12, 640);
		ph = Math.min(height - 12, 360);
		px = (width - pw) / 2;
		py = (height - ph) / 2;
		listX = px + 8;
		listW = Math.max(110, Math.min(150, pw / 4));
		cx = listX + listW + 14;
		cw = px + pw - 10 - cx;
		cy = py + 66;
		ch = py + ph - 8 - cy;
		if (edit == null || !edit.id.equals(selected)) {
			DimSettings d = find(selected);
			edit = d == null ? null : d.copy();
			scroll = 0;
		}
		nameField = textField(edit == null ? "" : edit.name, 40, s -> { if (edit != null) { edit.name = s; changed(); } });
		layersField = textField(edit == null ? "" : edit.layers, 600, s -> { if (edit != null) { edit.layers = s; changed(); } });
		searchField = textField(picker == null ? "" : picker.query, 40, s -> { if (picker != null) { picker.query = s; picker.scroll = 0; } });
		newField = textField(newName, 32, s -> newName = s);
		buildRows();
		if (testPicker != null && edit != null) {
			String which = testPicker;
			testPicker = null;
			if (which.equals("particles")) openPicker("Choose a particle", Particles.available(), v -> {});
		}
	}

	private TextFieldWidget textField(String value, int max, Consumer<String> onChange) {
		TextFieldWidget f = new TextFieldWidget(textRenderer, 0, 0, 100, 16, Text.empty());
		f.setMaxLength(max);
		f.setText(value == null ? "" : value);
		f.setChangedListener(onChange);
		f.visible = false;
		addDrawableChild(f);
		return f;
	}

	// ================================================================== rows per tab

	private void buildRows() {
		rows.clear();
		if (edit == null) return;
		DimSettings e = edit;
		switch (tab) {
			case MAIN -> {
				rows.add(new FieldRow("Name", nameField));
				rows.add(new FieldRow("Ground layers", layersField));
				rows.add(new NoteRow("Bottom to top, used for new chunks: minecraft:stone*40,minecraft:grass_block*1"));
				rows.add(new ButtonsRow(new String[]{"Teleport there", "Set spawn here"}, new Runnable[]{
						() -> send(new Net.Action("tp", e.id, "")), () -> send(new Net.Action("setspawn", e.id, ""))}));
				rows.add(new ButtonsRow(new String[]{"Test as player (Y)", "Leave"}, new Runnable[]{
						() -> { send(new Net.Action("test", e.id, "")); close(); }, () -> send(new Net.Action("leave", e.id, ""))}));
				rows.add(new NoteRow(String.format(Locale.ROOT, "Spawn %.1f, %.1f, %.1f. Builders (ops) keep creative here; press Y inside to play it as a normal player.", e.spawnX, e.spawnY, e.spawnZ)));
			}
			case SKY -> {
				rows.add(new SwitchRow("Custom sky colours", () -> e.customSky, v -> e.customSky = v));
				rows.add(new ColorRow("Sky", () -> e.skyColor, v -> e.skyColor = v));
				rows.add(new ColorRow("Fog", () -> e.fogColor, v -> e.fogColor = v));
				rows.add(new ColorRow("Underwater", () -> e.waterFogColor, v -> e.waterFogColor = v));
				rows.add(new SwitchRow("Clouds", () -> e.clouds, v -> e.clouds = v));
				rows.add(new ColorRow("Cloud colour", () -> e.cloudColor, v -> e.cloudColor = v));
				rows.add(new SliderRow("Cloud height", -64, 400, 1, () -> e.cloudHeight, v -> e.cloudHeight = (float) v, v -> String.valueOf(Math.round(v))));
				rows.add(new SliderRow("Stars", 0, 1, 0.01, () -> e.stars, v -> e.stars = (float) v, EditorScreen::pct));
				rows.add(new SliderRow("Sky light", 0, 1, 0.01, () -> e.skyLight, v -> e.skyLight = (float) v, EditorScreen::pct));
				rows.add(new HeaderRow("Sun, moon and stars"));
				rows.add(new SwitchRow("Place them myself", () -> e.customCelestial, v -> e.customCelestial = v));
				if (e.customCelestial) {
					rows.add(new SliderRow("Sun angle", 0, 359, 1, () -> e.sunAngle, v -> e.sunAngle = (float) v, v -> Math.round(v) + "°"));
					rows.add(new SliderRow("Moon angle", 0, 359, 1, () -> e.moonAngle, v -> e.moonAngle = (float) v, v -> Math.round(v) + "°"));
					rows.add(new SliderRow("Stars angle", 0, 359, 1, () -> e.starAngle, v -> e.starAngle = (float) v, v -> Math.round(v) + "°"));
					rows.add(new SliderRow("Moon phase", 0, 7, 1, () -> e.moonPhase, v -> e.moonPhase = (int) Math.round(v), v -> MOON[(int) Math.round(v)]));
					rows.add(new ColorRow("Sunset glow", () -> e.sunsetColor, v -> e.sunsetColor = v));
				}
				rows.add(new SwitchRow("Tint the sky light", () -> e.customSkyLightColor, v -> e.customSkyLightColor = v));
				if (e.customSkyLightColor) rows.add(new ColorRow("Sky light colour", () -> e.skyLightColor, v -> e.skyLightColor = v));
			}
			case FOG -> {
				rows.add(new ChoiceRow<>("Fog type", DimSettings.FogType.values(), () -> e.fogType, v -> e.fogType = v, true));
				rows.add(new NoteRow(FOG_HELP.get(e.fogType)));
				if (e.fogType != DimSettings.FogType.NONE) {
					rows.add(new SliderRow("Fog starts", 0, 512, 1, () -> e.fogStart, v -> e.fogStart = (float) v, v -> Math.round(v) + " blocks"));
					rows.add(new SliderRow("Fog ends", 4, 1024, 1, () -> e.fogEnd, v -> e.fogEnd = (float) v, v -> Math.round(v) + " blocks"));
				}
				if (e.fogType == DimSettings.FogType.HEIGHT) rows.add(new SliderRow("Thick below y", -64, 320, 1, () -> e.fogHeight, v -> e.fogHeight = (int) Math.round(v), v -> String.valueOf(Math.round(v))));
				if (e.fogType == DimSettings.FogType.PULSE || e.fogType == DimSettings.FogType.STORM)
					rows.add(new SliderRow("Speed", 0.1, 5, 0.05, () -> e.fogSpeed, v -> e.fogSpeed = (float) v, v -> String.format(Locale.ROOT, "%.2fx", v)));
				rows.add(new ColorRow("Fog colour", () -> e.fogColor, v -> e.fogColor = v));
			}
			case PARTICLES -> {
				for (int i = 0; i < e.particleLayers.size(); i++) {
					DimSettings.ParticleLayer l = e.particleLayers.get(i);
					int idx = i;
					rows.add(new HeaderRow("Layer " + (i + 1), "Remove", () -> { e.particleLayers.remove(idx); changed(); rebuild(); }));
					rows.add(new PickRow("Particle", () -> pretty(l.type), () -> openPicker("Choose a particle", Particles.available(), v -> { l.type = v; changed(); rebuild(); })));
					rows.add(new ChoiceRow<>("Movement", DimSettings.Pattern.values(), () -> l.pattern, v -> l.pattern = v, false));
					rows.add(new SliderRow("Amount", 0, 1, 0.01, () -> l.density, v -> l.density = (float) v, EditorScreen::pct));
					rows.add(new SliderRow("Speed", 0, 4, 0.05, () -> l.speed, v -> l.speed = (float) v, v -> String.format(Locale.ROOT, "%.2fx", v)));
					rows.add(new SliderRow("Spread", 4, 48, 1, () -> l.radius, v -> l.radius = (int) Math.round(v), v -> Math.round(v) + " blocks"));
				}
				if (e.particleLayers.size() < 6) rows.add(new ButtonsRow(new String[]{"+ Add particle layer"}, new Runnable[]{() -> {
					e.particleLayers.add(new DimSettings.ParticleLayer());
					changed();
					rebuild();
				}}));
				rows.add(new NoteRow("Up to 6 layers. Every vanilla particle works: ash, embers, end rods, souls, glow, dripping, sparks and more."));
			}
			case TIME -> {
				rows.add(new SwitchRow("Frozen time", () -> e.time >= 0, v -> e.time = v ? 6000 : -1));
				if (e.time >= 0) rows.add(new SliderRow("Time of day", 0, 23999, 100, () -> e.time, v -> e.time = Math.round(v), v -> clock(Math.round(v))));
				else rows.add(new SliderRow("Day speed", 0, 20, 0.1, () -> e.daySpeed, v -> e.daySpeed = (float) v, v -> String.format(Locale.ROOT, "%.1fx", v)));
				rows.add(new ChoiceRow<>("Weather", DimSettings.Weather.values(), () -> e.weather, v -> e.weather = v, false));
			}
			case WORLD -> {
				rows.add(new HeaderRow("World border"));
				rows.add(new SliderRow("Size", 0, 10000, 16, () -> e.borderSize, v -> e.borderSize = (int) Math.round(v), v -> v < 1 ? "off" : Math.round(v) + " blocks"));
				rows.add(new ButtonsRow(new String[]{"Centre it where I stand"}, new Runnable[]{() -> {
					var p = MinecraftClient.getInstance().player;
					if (p != null) { e.borderX = Math.floor(p.getX()) + 0.5; e.borderZ = Math.floor(p.getZ()) + 0.5; changed(); rebuild(); }
				}}));
				rows.add(new NoteRow(String.format(Locale.ROOT, "Centre %.0f, %.0f", e.borderX, e.borderZ)));
				rows.add(new HeaderRow("Effects everyone inside has"));
				for (int i = 0; i < e.effects.size(); i++) {
					DimSettings.Effect ef = e.effects.get(i);
					int idx = i;
					rows.add(new PickRow("Effect", () -> pretty(ef.id), () -> openPicker("Choose an effect", effectIds(), v -> { ef.id = v; changed(); rebuild(); })));
					rows.add(new SliderRow("Level", 0, 9, 1, () -> ef.level, v -> ef.level = (int) Math.round(v), v -> String.valueOf(Math.round(v) + 1)));
					rows.add(new ButtonsRow(new String[]{"Remove effect"}, new Runnable[]{() -> { e.effects.remove(idx); changed(); rebuild(); }}));
				}
				if (e.effects.size() < 6) rows.add(new ButtonsRow(new String[]{"+ Add effect"}, new Runnable[]{() -> { e.effects.add(new DimSettings.Effect()); changed(); rebuild(); }}));
				rows.add(new HeaderRow("Falling"));
				rows.add(new SwitchRow("Below a height", () -> e.deathY > -999, v -> e.deathY = v ? 0 : -999));
				if (e.deathY > -999) {
					rows.add(new SliderRow("Height", -64, 320, 1, () -> e.deathY, v -> e.deathY = (int) Math.round(v), v -> "y " + Math.round(v)));
					rows.add(new ChoiceRow<>("Then", DimSettings.VoidAction.values(), () -> e.voidAction, v -> e.voidAction = v, false));
					rows.add(new NoteRow(e.voidAction == DimSettings.VoidAction.LOOP_TO_TOP ? "Players fall out of the bottom and come back in from the sky, forever." : "Uses the 'On death' rule from the Rules tab."));
				}
			}
			case PHYSICS -> {
				rows.add(new SliderRow("Gravity", 0.05, 4, 0.05, () -> e.gravity, v -> e.gravity = (float) v, v -> String.format(Locale.ROOT, "%.2fx", v)));
				rows.add(new SliderRow("Jump", 0, 5, 0.05, () -> e.jump, v -> e.jump = (float) v, v -> String.format(Locale.ROOT, "%.2fx", v)));
				rows.add(new SliderRow("Walk speed", 0.1, 5, 0.05, () -> e.speed, v -> e.speed = (float) v, v -> String.format(Locale.ROOT, "%.2fx", v)));
				rows.add(new SwitchRow("Fall damage", () -> e.fallDamage, v -> e.fallDamage = v));
				rows.add(new NoteRow("Physics apply to everyone inside, builders too."));
			}
			case RULES -> {
				rows.add(new ChoiceRow<>("Game mode", DimSettings.Mode.values(), () -> e.mode, v -> e.mode = v, false));
				rows.add(new ChoiceRow<>("On death", DimSettings.DeathAction.values(), () -> e.deathAction, v -> e.deathAction = v, false));
				rows.add(new SwitchRow("Hunger", () -> e.hunger, v -> e.hunger = v));
				rows.add(new SwitchRow("PvP", () -> e.pvp, v -> e.pvp = v));
				rows.add(new SwitchRow("Protect blocks", () -> e.protect, v -> e.protect = v));
				rows.add(new SwitchRow("Separate inventory", () -> e.separateInventory, v -> e.separateInventory = v));
				rows.add(new NoteRow("Rules apply to players. Builders are free unless they are testing (Y)."));
			}
			case SOUND -> {
				List<String> opts = new ArrayList<>();
				opts.add("(none)");
				opts.addAll(sounds);
				rows.add(new PickRow("Music", () -> e.music.isEmpty() ? "none" : e.music, () -> openPicker("Choose music", opts, v -> { e.music = v.equals("(none)") ? "" : v; changed(); rebuild(); })));
				rows.add(new SliderRow("Volume", 0, 1, 0.01, () -> e.musicVolume, v -> e.musicVolume = (float) v, EditorScreen::pct));
				rows.add(new ButtonsRow(new String[]{"Rescan sounds folder"}, new Runnable[]{() -> send(new Net.Action("rescan", "", ""))}));
				rows.add(new NoteRow("Put .ogg files in world/worldsmith/sounds on the server, then rescan. Players download them once; music loops with no gap. " + sounds.size() + " sounds available."));
			}
		}
	}

	private static final String[] MOON = {"Full", "Waning gibbous", "Last quarter", "Waning crescent", "New", "Waxing crescent", "First quarter", "Waxing gibbous"};
	private static final Map<DimSettings.FogType, String> FOG_HELP = Map.of(
			DimSettings.FogType.NORMAL, "Fog from 'starts' to 'ends', like vanilla.",
			DimSettings.FogType.NONE, "No fog at all: you see as far as your render distance.",
			DimSettings.FogType.THICK, "A quarter of the distance: close, heavy fog.",
			DimSettings.FogType.WALL, "Clear, then a solid wall of fog at 'ends'.",
			DimSettings.FogType.HEIGHT, "Thick fog below a height, clear above it. Great for valleys and lakes.",
			DimSettings.FogType.PULSE, "The fog slowly breathes in and out.",
			DimSettings.FogType.STORM, "The fog surges and thins at random, like a storm.");

	private void rebuild() {
		buildRows();
	}

	private static List<String> effectIds() {
		List<String> out = new ArrayList<>();
		for (var id : Registries.STATUS_EFFECT.getIds()) out.add(id.toString());
		Collections.sort(out);
		return out;
	}

	static String pct(double v) { return Math.round(v * 100) + "%"; }

	static String pretty(String id) {
		String s = id.startsWith("minecraft:") ? id.substring(10) : id;
		s = s.replace('_', ' ');
		return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
	}

	static String pretty(Enum<?> e) { return pretty(e.name().toLowerCase(Locale.ROOT)); }

	private static String clock(long t) {
		long h = (t / 1000 + 6) % 24, m = (t % 1000) * 60 / 1000;
		String w = t < 1000 ? "dawn" : t < 11500 ? "day" : t < 13000 ? "dusk" : t < 23000 ? "night" : "dawn";
		return String.format(Locale.ROOT, "%02d:%02d %s", h, m, w);
	}

	// ================================================================== picker overlay

	private void openPicker(String title, List<String> options, Consumer<String> done) {
		picker = new Picker(title, options, done);
		searchField.setText("");
		setFocused(searchField);
		searchField.setFocused(true);
	}

	private class Picker {
		final String title;
		final List<String> options;
		final Consumer<String> done;
		String query = "";
		int scroll = 0;

		Picker(String title, List<String> options, Consumer<String> done) {
			this.title = title;
			this.options = options;
			this.done = done;
		}

		List<String> filtered() {
			String q = query.toLowerCase(Locale.ROOT).trim();
			if (q.isEmpty()) return options;
			List<String> out = new ArrayList<>();
			for (String o : options) if (o.toLowerCase(Locale.ROOT).contains(q) || pretty(o).toLowerCase(Locale.ROOT).contains(q)) out.add(o);
			return out;
		}
	}

	private int[] pickerBox() {
		int w = Math.min(300, pw - 40), h = Math.min(260, ph - 30);
		return new int[]{(width - w) / 2, (height - h) / 2, w, h};
	}

	// ================================================================== input

	@Override
	public boolean mouseClicked(Click click, boolean doubled) {
		double mx = click.x(), my = click.y();
		if (click.button() != 0) return super.mouseClicked(click, doubled);
		if (picker != null) {
			int[] b = pickerBox();
			if (searchField.isMouseOver(mx, my)) return super.mouseClicked(click, doubled);
			List<String> f = picker.filtered();
			int ly = b[1] + 46;
			for (int i = 0; i < 18 && i + picker.scroll < f.size(); i++) {
				int y = ly + i * 12;
				if (y + 12 > b[1] + b[3] - 6) break;
				if (mx >= b[0] + 8 && mx < b[0] + b[2] - 8 && my >= y && my < y + 12) {
					Consumer<String> d = picker.done;
					String v = f.get(i + picker.scroll);
					picker = null;
					d.accept(v);
					return true;
				}
			}
			if (mx < b[0] || mx > b[0] + b[2] || my < b[1] || my > b[1] + b[3]) picker = null;
			return true;
		}
		if (creating) {
			int[] b = newBox();
			if (newField.isMouseOver(mx, my)) return super.mouseClicked(click, doubled);
			int ty = b[1] + 56;
			if (my >= ty && my < ty + 16 && mx >= b[0] + 10 && mx < b[0] + b[2] - 10) {
				DimSettings.Template[] all = DimSettings.Template.values();
				newTemplate = all[(newTemplate.ordinal() + (mx < b[0] + b[2] / 2.0 ? all.length - 1 : 1)) % all.length];
				return true;
			}
			int by = b[1] + b[3] - 26;
			if (my >= by && my < by + 18) {
				if (mx >= b[0] + 10 && mx < b[0] + b[2] / 2 - 4) {
					String id = DimSettings.cleanId(newName);
					if (!id.isEmpty()) {
						send(new Net.Action("create", id, newTemplate.name()));
						selected = id;
						creating = false;
						newField.visible = false;
					}
				} else if (mx >= b[0] + b[2] / 2 + 4 && mx < b[0] + b[2] - 10) {
					creating = false;
					newField.visible = false;
				}
				return true;
			}
			if (mx < b[0] || mx > b[0] + b[2] || my < b[1] || my > b[1] + b[3]) { creating = false; newField.visible = false; }
			return true;
		}
		if (super.mouseClicked(click, doubled)) return true;
		// dimension cards
		int cardsN = cardsVisible();
		for (int i = 0; i < cardsN && i + listScroll < dims.size(); i++) {
			int y = py + 30 + i * 30;
			if (mx >= listX && mx < listX + listW && my >= y && my < y + 28) {
				flush();
				selected = dims.get(i + listScroll).id;
				edit = null;
				clearAndInit();
				return true;
			}
		}
		// bottom buttons: "+ New dimension" on top, "Clone | Delete" below
		int by = py + ph - 26, bw = (listW - 2) / 2;
		if (my >= by - 20 && my < by - 2 && mx >= listX && mx < listX + listW) { creating = true; newName = ""; newField.setText(""); setFocused(newField); return true; }
		if (my >= by && my < by + 18) {
			if (mx >= listX && mx < listX + bw && edit != null) {
				String to = uniqueName(edit.id + "_copy");
				send(new Net.Action("clone", edit.id, to));
				selected = to;
				return true;
			}
			if (mx >= listX + bw + 2 && mx < listX + listW && edit != null) {
				if (System.currentTimeMillis() - deleteArmed < 4000) {
					send(new Net.Action("delete", edit.id, ""));
					deleteArmed = 0;
					selected = "";
				} else deleteArmed = System.currentTimeMillis();
				return true;
			}
		}
		// tabs
		int tx = cx, ty = py + 36;
		for (Tab t : Tab.values()) {
			if (mx >= tx && mx < tx + 22 && my >= ty && my < ty + 22) {
				flush();
				tab = t;
				scroll = 0;
				buildRows();
				return true;
			}
			tx += 24;
		}
		// header buttons
		if (edit != null && my >= py + 10 && my < py + 26) {
			int bx = px + pw - 10;
			if (mx >= bx - 60 && mx < bx) { send(new Net.Action("tp", edit.id, "")); return true; }
			if (mx >= bx - 124 && mx < bx - 64) { send(new Net.Action("test", edit.id, "")); close(); return true; }
		}
		// rows
		if (mx >= cx && mx < cx + cw && my >= cy && my < cy + ch) {
			for (Row r : rows) {
				if (my >= r.y && my < r.y + r.h && r.click(mx, my)) {
					dragRow = r;
					return true;
				}
			}
		}
		return false;
	}

	@Override
	public boolean mouseDragged(Click click, double dx, double dy) {
		if (dragRow != null && dragRow.drag(click.x(), click.y())) return true;
		return super.mouseDragged(click, dx, dy);
	}

	@Override
	public boolean mouseReleased(Click click) {
		if (dragRow != null) { dragRow.release(); dragRow = null; }
		return super.mouseReleased(click);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double h, double v) {
		if (picker != null) {
			picker.scroll = MathHelper.clamp(picker.scroll - (int) Math.signum(v) * 3, 0, Math.max(0, picker.filtered().size() - 10));
			return true;
		}
		if (mx < cx) {
			listScroll = MathHelper.clamp(listScroll - (int) Math.signum(v), 0, Math.max(0, dims.size() - cardsVisible()));
			return true;
		}
		scroll = MathHelper.clamp(scroll - (int) (v * 18), 0, Math.max(0, contentHeight - ch));
		return true;
	}

	@Override
	public boolean keyPressed(KeyInput key) {
		if (key.key() == GLFW.GLFW_KEY_ESCAPE) {
			if (picker != null) { picker = null; return true; }
			if (creating) { creating = false; newField.visible = false; return true; }
			close();
			return true;
		}
		if (creating && (key.key() == GLFW.GLFW_KEY_ENTER || key.key() == GLFW.GLFW_KEY_KP_ENTER)) {
			String id = DimSettings.cleanId(newName);
			if (!id.isEmpty()) {
				send(new Net.Action("create", id, newTemplate.name()));
				selected = id;
				creating = false;
				newField.visible = false;
			}
			return true;
		}
		if (picker != null && (key.key() == GLFW.GLFW_KEY_ENTER || key.key() == GLFW.GLFW_KEY_KP_ENTER)) {
			List<String> f = picker.filtered();
			if (!f.isEmpty()) { Consumer<String> d = picker.done; picker = null; d.accept(f.get(0)); }
			return true;
		}
		return super.keyPressed(key);
	}

	private int cardsVisible() { return Math.max(1, (ph - 30 - 54) / 30); }

	private String uniqueName(String base) {
		String n = DimSettings.cleanId(base);
		int i = 2;
		while (find(n) != null) n = DimSettings.cleanId(base) + i++;
		return n;
	}

	private int[] newBox() {
		int w = 240, h = 120;
		return new int[]{(width - w) / 2, (height - h) / 2, w, h};
	}

	// ================================================================== sending

	void changed() {
		if (edit != null) dirty = 4;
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
		send(new Net.Update(edit.id, edit.toJson()));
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
		ctx.fill(0, 0, width, height, 0xA0000000);
	}

	@Override
	public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
		renderBackground(ctx, mouseX, mouseY, delta);
		boolean modal = picker != null || creating;
		int mx = modal ? -1 : mouseX, my = modal ? -1 : mouseY;
		// frame
		ctx.fill(px - 1, py - 1, px + pw + 1, py + ph + 1, 0xFF000000);
		ctx.fill(px, py, px + pw, py + ph, BG);
		ctx.fill(px, py, listX + listW + 6, py + ph, SIDE);
		ctx.fill(listX + listW + 6, py, listX + listW + 7, py + ph, LINE);
		// brand
		ctx.drawText(textRenderer, "WORLDSMITH", listX + 2, py + 11, ACC, false);
		ctx.drawText(textRenderer, dims.size() + "", listX + listW - textRenderer.getWidth(dims.size() + "") - 2, py + 11, DIM, false);
		// cards
		int rowsN = cardsVisible();
		if (dims.isEmpty()) {
			ctx.drawText(textRenderer, "No dimensions yet.", listX + 4, py + 36, MUT, false);
			ctx.drawText(textRenderer, "Press + New.", listX + 4, py + 48, DIM, false);
		}
		for (int i = 0; i < rowsN && i + listScroll < dims.size(); i++) {
			DimSettings d = dims.get(i + listScroll);
			int y = py + 30 + i * 30;
			boolean sel = d.id.equals(selected), hov = mx >= listX && mx < listX + listW && my >= y && my < y + 28;
			ctx.fill(listX, y, listX + listW, y + 28, sel ? 0xFF2A2420 : hov ? CARD : SIDE);
			if (sel) ctx.fill(listX, y, listX + 2, y + 28, ACC);
			// a little window onto its sky: sky fading into fog, with the ground below
			int sx = listX + 6, sy = y + 4;
			ctx.fill(sx - 1, sy - 1, sx + 21, sy + 21, 0xFF000000);
			ctx.fillGradient(sx, sy, sx + 20, sy + 14, 0xFF000000 | d.skyColor, 0xFF000000 | d.fogColor);
			ctx.fill(sx, sy + 14, sx + 20, sy + 20, groundColor(d));
			ctx.drawText(textRenderer, textRenderer.trimToWidth(d.name, listW - 36), listX + 32, y + 5, sel ? TXT : 0xFFCFD1D6, false);
			String sub = d.id.equals(here) ? "you are here" : d.template.name().toLowerCase(Locale.ROOT);
			ctx.drawText(textRenderer, textRenderer.trimToWidth(sub, listW - 36), listX + 32, y + 16, d.id.equals(here) ? ACC : DIM, false);
		}
		// bottom buttons
		int by = py + ph - 26, bw = (listW - 2) / 2;
		boolean armed = System.currentTimeMillis() - deleteArmed < 4000;
		flatButton(ctx, listX, by - 20, listW, 18, "+ New dimension", true, mx, my, false);
		flatButton(ctx, listX, by, bw, 18, "Clone", edit != null, mx, my, false);
		flatButton(ctx, listX + bw + 2, by, listW - bw - 2, 18, armed ? "Sure?" : "Delete", edit != null, mx, my, armed);

		if (edit == null) {
			ctx.drawCenteredTextWithShadow(textRenderer, "Make your first dimension with + New dimension", cx + cw / 2, py + ph / 2, MUT);
		} else {
			// header: name, quick facts, buttons
			var m = ctx.getMatrices();
			m.pushMatrix();
			m.translate(cx, py + 10);
			m.scale(1.4f, 1.4f);
			ctx.drawText(textRenderer, textRenderer.trimToWidth(edit.name, (int) ((cw - 140) / 1.4f)), 0, 0, TXT, false);
			m.popMatrix();
			int bx = px + pw - 10;
			flatButton(ctx, bx - 60, py + 10, 60, 16, "Teleport", true, mx, my, false);
			flatButton(ctx, bx - 124, py + 10, 60, 16, "Test (Y)", true, mx, my, false);
			// tabs
			int tx = cx, ty = py + 36;
			for (Tab t : Tab.values()) {
				boolean on = t == tab, hov = mx >= tx && mx < tx + 22 && my >= ty && my < ty + 22;
				ctx.fill(tx, ty, tx + 22, ty + 22, on ? 0xFF2A2420 : hov ? CARD : BG);
				if (on) ctx.fill(tx, ty + 20, tx + 22, ty + 22, ACC);
				ctx.drawItem(t.icon, tx + 3, ty + 2);
				if (hov && !on) drawTooltip(ctx, t.title, mx, my);
				tx += 24;
			}
			ctx.drawText(textRenderer, tab.title, tx + 6, ty + 7, MUT, false);
			ctx.fill(cx, ty + 24, cx + cw, ty + 25, LINE);
			// rows, scrolled and clipped
			ctx.enableScissor(cx, cy, cx + cw, cy + ch);
			int y = cy + 2 - scroll;
			for (Row r : rows) {
				r.y = y;
				r.layout(y);
				r.draw(ctx, mx, my);
				y += r.h + 4;
			}
			contentHeight = y + scroll - cy;
			ctx.disableScissor();
			if (contentHeight > ch) {
				int barH = Math.max(16, ch * ch / contentHeight), barY = cy + (int) ((ch - barH) * (scroll / (float) Math.max(1, contentHeight - ch)));
				ctx.fill(cx + cw - 2, barY, cx + cw, barY + barH, 0xFF4A4A52);
			}
			// text fields only show on the main tab, inside the view
			for (TextFieldWidget f : new TextFieldWidget[]{nameField, layersField}) {
				boolean show = tab == Tab.MAIN && !modal && f.getY() >= cy && f.getY() + f.getHeight() <= cy + ch;
				f.visible = show;
			}
		}
		searchField.visible = picker != null;
		newField.visible = creating;
		super.render(ctx, mouseX, mouseY, delta);

		if (picker != null) drawPicker(ctx, mouseX, mouseY);
		if (creating) drawNew(ctx, mouseX, mouseY);
	}

	private static int groundColor(DimSettings d) {
		var layers = DimSettings.parseLayers(d.layers);
		if (layers.isEmpty()) return 0xFF0E0E10;
		String top = layers.get(layers.size() - 1).block();
		if (top.contains("water")) return 0xFF2A4C8A;
		if (top.contains("lava")) return 0xFFD0601C;
		if (top.contains("grass")) return 0xFF5C8A3A;
		if (top.contains("sand")) return 0xFFD8C890;
		if (top.contains("snow")) return 0xFFEAF0F4;
		return 0xFF6E6E74;
	}

	private void drawPicker(DrawContext ctx, int mx, int my) {
		int[] b = pickerBox();
		ctx.fill(0, 0, width, height, 0x80000000);
		ctx.fill(b[0] - 1, b[1] - 1, b[0] + b[2] + 1, b[1] + b[3] + 1, 0xFF000000);
		ctx.fill(b[0], b[1], b[0] + b[2], b[1] + b[3], BG);
		ctx.fill(b[0], b[1], b[0] + b[2], b[1] + 1, ACC);
		ctx.drawText(textRenderer, picker.title, b[0] + 8, b[1] + 8, TXT, false);
		searchField.setX(b[0] + 8);
		searchField.setY(b[1] + 22);
		searchField.setWidth(b[2] - 16);
		searchField.render(ctx, mx, my, 0);
		if (searchField.getText().isEmpty()) ctx.drawText(textRenderer, "Search...", b[0] + 12, b[1] + 26, DIM, false);
		List<String> f = picker.filtered();
		int ly = b[1] + 46;
		for (int i = 0; i < 18 && i + picker.scroll < f.size(); i++) {
			int y = ly + i * 12;
			if (y + 12 > b[1] + b[3] - 6) break;
			String o = f.get(i + picker.scroll);
			boolean hov = mx >= b[0] + 8 && mx < b[0] + b[2] - 8 && my >= y && my < y + 12;
			if (hov) ctx.fill(b[0] + 6, y, b[0] + b[2] - 6, y + 12, 0xFF2A2420);
			ctx.drawText(textRenderer, pretty(o), b[0] + 12, y + 2, hov ? ACC : TXT, false);
			String ns = o.contains(":") && !o.startsWith("minecraft:") ? o.substring(0, o.indexOf(':')) : "";
			if (!ns.isEmpty()) ctx.drawText(textRenderer, ns, b[0] + b[2] - 12 - textRenderer.getWidth(ns), y + 2, DIM, false);
		}
		ctx.drawText(textRenderer, f.size() + " found", b[0] + b[2] - 10 - textRenderer.getWidth(f.size() + " found"), b[1] + 8, DIM, false);
	}

	private void drawNew(DrawContext ctx, int mx, int my) {
		int[] b = newBox();
		ctx.fill(0, 0, width, height, 0x80000000);
		ctx.fill(b[0] - 1, b[1] - 1, b[0] + b[2] + 1, b[1] + b[3] + 1, 0xFF000000);
		ctx.fill(b[0], b[1], b[0] + b[2], b[1] + b[3], BG);
		ctx.fill(b[0], b[1], b[0] + b[2], b[1] + 1, ACC);
		ctx.drawText(textRenderer, "New dimension", b[0] + 10, b[1] + 8, TXT, false);
		newField.setX(b[0] + 10);
		newField.setY(b[1] + 22);
		newField.setWidth(b[2] - 20);
		newField.render(ctx, mx, my, 0);
		if (newField.getText().isEmpty()) ctx.drawText(textRenderer, "name_like_this", b[0] + 14, b[1] + 26, DIM, false);
		int ty = b[1] + 56;
		ctx.drawText(textRenderer, "Template", b[0] + 10, ty - 10, MUT, false);
		selector(ctx, b[0] + 10, ty, b[2] - 20, pretty(newTemplate), mx, my);
		int by = b[1] + b[3] - 26;
		flatButton(ctx, b[0] + 10, by, b[2] / 2 - 14, 18, "Create", !DimSettings.cleanId(newName).isEmpty(), mx, my, false);
		flatButton(ctx, b[0] + b[2] / 2 + 4, by, b[2] / 2 - 14, 18, "Cancel", true, mx, my, false);
	}

	// ================================================================== drawing helpers

	void flatButton(DrawContext ctx, int x, int y, int w, int h, String label, boolean enabled, int mx, int my, boolean danger) {
		boolean hov = enabled && mx >= x && mx < x + w && my >= y && my < y + h;
		ctx.fill(x, y, x + w, y + h, danger ? 0xFF4A2222 : hov ? 0xFF33333A : 0xFF2A2A30);
		ctx.fill(x, y + h - 1, x + w, y + h, hov ? ACC : 0xFF1A1A1E);
		int c = !enabled ? DIM : danger ? 0xFFFFB0B0 : hov ? TXT : 0xFFCFD1D6;
		String t = textRenderer.trimToWidth(label, w - 6);
		ctx.drawText(textRenderer, t, x + (w - textRenderer.getWidth(t)) / 2, y + (h - 8) / 2, c, false);
	}

	void selector(DrawContext ctx, int x, int y, int w, String value, int mx, int my) {
		boolean hov = mx >= x && mx < x + w && my >= y && my < y + 16;
		ctx.fill(x, y, x + w, y + 16, hov ? 0xFF2E2E35 : 0xFF26262B);
		ctx.drawText(textRenderer, "◀", x + 5, y + 4, hov && mx < x + w / 2 ? ACC : MUT, false);
		ctx.drawText(textRenderer, "▶", x + w - 11, y + 4, hov && mx >= x + w / 2 ? ACC : MUT, false);
		String t = textRenderer.trimToWidth(value, w - 32);
		ctx.drawText(textRenderer, t, x + (w - textRenderer.getWidth(t)) / 2, y + 4, TXT, false);
	}

	private void drawTooltip(DrawContext ctx, String text, int mx, int my) {
		int w = textRenderer.getWidth(text) + 8;
		int x = mx + 8, y = my + 12;
		ctx.fill(x, y, x + w, y + 14, 0xF0101012);
		ctx.drawText(textRenderer, text, x + 4, y + 3, TXT, false);
	}

	private int labelW() { return Math.min(130, cw * 2 / 5); }

	// ================================================================== rows

	private abstract class Row {
		int y, h = 18;

		void layout(int y) {}

		abstract void draw(DrawContext ctx, int mx, int my);

		boolean click(double mx, double my) { return false; }

		boolean drag(double mx, double my) { return false; }

		void release() {}

		void label(DrawContext ctx, String text) {
			ctx.drawText(textRenderer, textRenderer.trimToWidth(text, labelW() - 6), cx + 2, y + 5, 0xFFB8BAC0, false);
		}

		int ctrlX() { return cx + labelW(); }

		int ctrlW() { return cw - labelW() - 8; }
	}

	private class HeaderRow extends Row {
		final String text, action;
		final Runnable run;

		HeaderRow(String text) { this(text, null, null); }

		HeaderRow(String text, String action, Runnable run) {
			this.text = text;
			this.action = action;
			this.run = run;
			h = 20;
		}

		@Override
		void draw(DrawContext ctx, int mx, int my) {
			ctx.drawText(textRenderer, text.toUpperCase(Locale.ROOT), cx + 2, y + 8, ACC, false);
			ctx.fill(cx + 4 + textRenderer.getWidth(text.toUpperCase(Locale.ROOT)) + 4, y + 12, cx + cw - (action == null ? 8 : 70), y + 13, LINE);
			if (action != null) flatButton(ctx, cx + cw - 66, y + 3, 58, 15, action, true, mx, my, false);
		}

		@Override
		boolean click(double mx, double my) {
			if (action != null && mx >= cx + cw - 66 && mx < cx + cw - 8) { run.run(); return true; }
			return false;
		}
	}

	private class NoteRow extends Row {
		final String text;

		NoteRow(String text) { this.text = text; }

		@Override
		void layout(int y) { h = Math.max(10, textRenderer.wrapLines(Text.literal(text), cw - 12).size() * 10); }

		@Override
		void draw(DrawContext ctx, int mx, int my) {
			int yy = y;
			for (var l : textRenderer.wrapLines(Text.literal(text), cw - 12)) {
				ctx.drawText(textRenderer, l, cx + 2, yy, DIM, false);
				yy += 10;
			}
		}
	}

	private class SwitchRow extends Row {
		final String text;
		final BooleanSupplier get;
		final Consumer<Boolean> set;

		SwitchRow(String text, BooleanSupplier get, Consumer<Boolean> set) { this.text = text; this.get = get; this.set = set; }

		@Override
		void draw(DrawContext ctx, int mx, int my) {
			label(ctx, text);
			boolean on = get.getAsBoolean();
			int x = ctrlX(), sy = y + 3;
			boolean hov = mx >= x && mx < x + 26 && my >= sy && my < sy + 12;
			ctx.fill(x, sy, x + 26, sy + 12, on ? (hov ? 0xFFF0A878 : ACC) : (hov ? 0xFF46464F : TRACK));
			int kx = on ? x + 15 : x + 1;
			ctx.fill(kx, sy + 1, kx + 10, sy + 11, 0xFFF4F4F6);
			ctx.drawText(textRenderer, on ? "On" : "Off", x + 32, y + 5, on ? TXT : DIM, false);
		}

		@Override
		boolean click(double mx, double my) {
			if (mx >= ctrlX() && mx < ctrlX() + 60) {
				set.accept(!get.getAsBoolean());
				changed();
				rebuild();
				return true;
			}
			return false;
		}
	}

	private class SliderRow extends Row {
		final String text;
		final double min, max, step;
		final DoubleSupplier get;
		final DoubleConsumer set;
		final DoubleFunction<String> fmt;

		SliderRow(String text, double min, double max, double step, DoubleSupplier get, DoubleConsumer set, DoubleFunction<String> fmt) {
			this.text = text; this.min = min; this.max = max; this.step = step; this.get = get; this.set = set; this.fmt = fmt;
		}

		int trackW() { return ctrlW() - 70; }

		@Override
		void draw(DrawContext ctx, int mx, int my) {
			label(ctx, text);
			double v = MathHelper.clamp(get.getAsDouble(), min, max), k = (v - min) / (max - min);
			int x = ctrlX(), w = trackW(), ty = y + 8;
			boolean hov = mx >= x - 4 && mx < x + w + 4 && my >= y && my < y + h;
			ctx.fill(x, ty, x + w, ty + 3, TRACK);
			ctx.fill(x, ty, x + (int) (w * k), ty + 3, hov || dragRow == this ? 0xFFF0A878 : ACC);
			int kx = x + (int) (w * k);
			ctx.fill(kx - 3, ty - 4, kx + 3, ty + 7, 0xFF000000);
			ctx.fill(kx - 2, ty - 3, kx + 2, ty + 6, 0xFFF4F4F6);
			ctx.drawText(textRenderer, fmt.apply(v), x + w + 10, y + 5, TXT, false);
		}

		@Override
		boolean click(double mx, double my) {
			if (mx >= ctrlX() - 4 && mx < ctrlX() + trackW() + 4) { drag(mx, my); return true; }
			return false;
		}

		@Override
		boolean drag(double mx, double my) {
			double k = MathHelper.clamp((mx - ctrlX()) / trackW(), 0, 1);
			double v = min + k * (max - min);
			v = Math.round(v / step) * step;
			set.accept(MathHelper.clamp(v, min, max));
			changed();
			return true;
		}
	}

	private class ChoiceRow<E extends Enum<E>> extends Row {
		final String text;
		final E[] values;
		final Supplier<E> get;
		final Consumer<E> set;
		final boolean rebuildOnChange;

		ChoiceRow(String text, E[] values, Supplier<E> get, Consumer<E> set, boolean rebuildOnChange) {
			this.text = text; this.values = values; this.get = get; this.set = set; this.rebuildOnChange = rebuildOnChange;
		}

		@Override
		void draw(DrawContext ctx, int mx, int my) {
			label(ctx, text);
			selector(ctx, ctrlX(), y + 1, Math.min(ctrlW(), 180), pretty(get.get()), mx, my);
		}

		@Override
		boolean click(double mx, double my) {
			int x = ctrlX(), w = Math.min(ctrlW(), 180);
			if (mx < x || mx >= x + w) return false;
			int dir = mx < x + w / 2.0 ? values.length - 1 : 1;
			set.accept(values[(get.get().ordinal() + dir) % values.length]);
			changed();
			rebuild();
			return true;
		}
	}

	private class PickRow extends Row {
		final String text;
		final Supplier<String> value;
		final Runnable open;

		PickRow(String text, Supplier<String> value, Runnable open) { this.text = text; this.value = value; this.open = open; }

		@Override
		void draw(DrawContext ctx, int mx, int my) {
			label(ctx, text);
			int x = ctrlX(), w = Math.min(ctrlW(), 180);
			boolean hov = mx >= x && mx < x + w && my >= y && my < y + 17;
			ctx.fill(x, y + 1, x + w, y + 17, hov ? 0xFF2E2E35 : 0xFF26262B);
			ctx.drawText(textRenderer, textRenderer.trimToWidth(value.get(), w - 50), x + 6, y + 5, TXT, false);
			ctx.drawText(textRenderer, "Change", x + w - 6 - textRenderer.getWidth("Change"), y + 5, hov ? ACC : MUT, false);
		}

		@Override
		boolean click(double mx, double my) {
			if (mx >= ctrlX() && mx < ctrlX() + Math.min(ctrlW(), 180)) { open.run(); return true; }
			return false;
		}
	}

	private class ButtonsRow extends Row {
		final String[] labels;
		final Runnable[] actions;

		ButtonsRow(String[] labels, Runnable[] actions) { this.labels = labels; this.actions = actions; }

		@Override
		void draw(DrawContext ctx, int mx, int my) {
			int w = (cw - 8 - (labels.length - 1) * 4) / labels.length;
			for (int i = 0; i < labels.length; i++) flatButton(ctx, cx + 2 + i * (w + 4), y, w, 18, labels[i], true, mx, my, false);
		}

		@Override
		boolean click(double mx, double my) {
			int w = (cw - 8 - (labels.length - 1) * 4) / labels.length;
			for (int i = 0; i < labels.length; i++) {
				int x = cx + 2 + i * (w + 4);
				if (mx >= x && mx < x + w) { actions[i].run(); return true; }
			}
			return false;
		}
	}

	private class FieldRow extends Row {
		final String text;
		final TextFieldWidget field;

		FieldRow(String text, TextFieldWidget field) { this.text = text; this.field = field; }

		@Override
		void layout(int y) {
			field.setX(ctrlX());
			field.setY(y + 1);
			field.setWidth(ctrlW());
		}

		@Override
		void draw(DrawContext ctx, int mx, int my) { label(ctx, text); }
	}

	private class ColorRow extends Row {
		final String text;
		final IntSupplier get;
		final IntConsumer set;
		boolean open;
		float hue, sat, val;
		int mode; // 1 square, 2 hue

		ColorRow(String text, IntSupplier get, IntConsumer set) { this.text = text; this.get = get; this.set = set; }

		@Override
		void layout(int y) { h = open ? 96 : 18; }

		void read() {
			int c = get.getAsInt();
			float r = (c >> 16 & 255) / 255f, g = (c >> 8 & 255) / 255f, b = (c & 255) / 255f;
			float mx = Math.max(r, Math.max(g, b)), mn = Math.min(r, Math.min(g, b)), d = mx - mn;
			val = mx;
			sat = mx == 0 ? 0 : d / mx;
			if (d == 0) hue = 0;
			else if (mx == r) hue = ((g - b) / d % 6 + 6) % 6 / 6f;
			else if (mx == g) hue = ((b - r) / d + 2) / 6f;
			else hue = ((r - g) / d + 4) / 6f;
		}

		int sqX() { return ctrlX(); }
		int sqW() { return Math.min(ctrlW(), 180); }

		@Override
		void draw(DrawContext ctx, int mx, int my) {
			label(ctx, text);
			int c = get.getAsInt(), x = ctrlX();
			ctx.fill(x, y + 2, x + 30, y + 16, 0xFF000000);
			ctx.fill(x + 1, y + 3, x + 29, y + 15, 0xFF000000 | c);
			ctx.drawText(textRenderer, String.format(Locale.ROOT, "#%06X", c), x + 36, y + 5, TXT, false);
			ctx.drawText(textRenderer, open ? "Done" : "Edit", x + 36 + textRenderer.getWidth("#000000") + 10, y + 5,
					mx >= x && mx < x + 120 && my >= y && my < y + 18 ? ACC : MUT, false);
			if (!open) return;
			int sx = sqX(), sw = sqW(), sy = y + 22, sh = 56;
			int cell = 4;
			for (int i = 0; i < sw; i += cell)
				for (int j = 0; j < sh; j += cell)
					ctx.fill(sx + i, sy + j, Math.min(sx + sw, sx + i + cell), Math.min(sy + sh, sy + j + cell), 0xFF000000 | hsv(hue, (i + 2f) / sw, 1 - (j + 2f) / sh));
			for (int i = 0; i < sw; i += 2) ctx.fill(sx + i, sy + sh + 6, Math.min(sx + sw, sx + i + 2), sy + sh + 14, 0xFF000000 | hsv((float) i / sw, 1, 1));
			int kx = sx + (int) (sat * (sw - 1)), ky = sy + (int) ((1 - val) * (sh - 1));
			ctx.fill(kx - 2, ky - 2, kx + 3, ky + 3, 0xFF000000);
			ctx.fill(kx - 1, ky - 1, kx + 2, ky + 2, 0xFFFFFFFF);
			int hx = sx + (int) (hue * (sw - 1));
			ctx.fill(hx - 1, sy + sh + 4, hx + 2, sy + sh + 16, 0xFFFFFFFF);
		}

		@Override
		boolean click(double mx, double my) {
			int x = ctrlX();
			if (my < y + 18) {
				if (mx >= x && mx < x + 120) { open = !open; read(); return true; }
				return false;
			}
			if (!open) return false;
			int sx = sqX(), sw = sqW(), sy = y + 22, sh = 56;
			if (mx >= sx && mx < sx + sw && my >= sy && my < sy + sh) { mode = 1; return drag(mx, my); }
			if (mx >= sx && mx < sx + sw && my >= sy + sh + 4 && my < sy + sh + 16) { mode = 2; return drag(mx, my); }
			return false;
		}

		@Override
		boolean drag(double mx, double my) {
			int sx = sqX(), sw = sqW(), sy = y + 22, sh = 56;
			if (mode == 1) {
				sat = (float) MathHelper.clamp((mx - sx) / sw, 0, 1);
				val = (float) MathHelper.clamp(1 - (my - sy) / sh, 0, 1);
			} else if (mode == 2) {
				hue = (float) MathHelper.clamp((mx - sx) / sw, 0, 0.9999);
			} else return false;
			set.accept(hsv(hue, sat, val));
			changed();
			return true;
		}

		@Override
		void release() { mode = 0; }
	}

	static int hsv(float h, float s, float v) {
		return MathHelper.hsvToRgb(MathHelper.clamp(h, 0f, 0.9999f), MathHelper.clamp(s, 0f, 1f), MathHelper.clamp(v, 0f, 1f)) & 0xFFFFFF;
	}
}
