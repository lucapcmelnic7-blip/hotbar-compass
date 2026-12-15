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
public class EditorScreen extends UiScreen {
	public enum Tab {
		MAIN("Main", Items.FILLED_MAP), SKY("Sky", Items.ELYTRA), FOG("Fog", Items.COBWEB), PARTICLES("Particles", Items.BLAZE_POWDER),
		TIME("Time & weather", Items.CLOCK), WORLD("World", Items.GRASS_BLOCK), PHYSICS("Physics", Items.FEATHER),
		RULES("Rules", Items.WRITABLE_BOOK), SOUND("Sound", Items.JUKEBOX);
		final String title;
		final ItemStack icon;
		Tab(String title, net.minecraft.item.Item icon) { this.title = title; this.icon = new ItemStack(icon); }
	}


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
	private int listX, listW;
	private int listScroll = 0;
	private long deleteArmed = 0;
	private TextFieldWidget nameField, layersField, newField;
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

	@Override
	void rebuild() {
		buildRows();
	}

	private static List<String> effectIds() {
		List<String> out = new ArrayList<>();
		for (var id : Registries.STATUS_EFFECT.getIds()) out.add(id.toString());
		Collections.sort(out);
		return out;
	}


	private static String clock(long t) {
		long h = (t / 1000 + 6) % 24, m = (t % 1000) * 60 / 1000;
		String w = t < 1000 ? "dawn" : t < 11500 ? "day" : t < 13000 ? "dusk" : t < 23000 ? "night" : "dawn";
		return String.format(Locale.ROOT, "%02d:%02d %s", h, m, w);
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

	@Override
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


}
