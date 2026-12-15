package dev.defynex.worldsmith.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.defynex.worldsmith.build.ToolSettings;
import dev.defynex.worldsmith.build.ToolSettings.BrushMode;
import dev.defynex.worldsmith.build.ToolSettings.Entry;
import dev.defynex.worldsmith.build.ToolSettings.MaskMode;
import dev.defynex.worldsmith.build.ToolSettings.Shape;
import dev.defynex.worldsmith.net.Net;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.block.Block;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.input.KeyInput;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import org.lwjgl.glfw.GLFW;

import java.util.*;
import java.util.function.*;

/** Build tools: selection operations, shapes, the brush and the clipboard, with the blocks to use. */
public class BuildScreen extends UiScreen {
	public enum Tab {
		SELECTION("Selection", Items.BRICKS), SHAPES("Shapes", Items.SNOWBALL), BRUSH("Brush & sculpt", Items.BRUSH), CLIPBOARD("Copy & paste", Items.PAPER);
		final String title;
		final ItemStack icon;
		Tab(String title, net.minecraft.item.Item icon) { this.title = title; this.icon = new ItemStack(icon); }
	}

	private static ToolSettings settings = new ToolSettings();
	private static JsonObject info = new JsonObject();
	private static Tab tab = Tab.SELECTION;
	private static boolean offline = false;

	private int listX, listW, dirty = 0;
	private final List<TextFieldWidget> fields = new ArrayList<>();
	private String schemName = "";
	private long deleteArmed = 0;
	private String deleteWhich = "";

	public BuildScreen() { super(Text.literal("Worldsmith build tools")); }

	// ================================================================== data in

	public static void receive(String json, boolean open) {
		JsonObject o;
		try { o = JsonParser.parseString(json).getAsJsonObject(); } catch (Exception e) { return; }
		MinecraftClient mc = MinecraftClient.getInstance();
		ToolSettings fresh = ToolSettings.fromJson(o.has("settings") ? o.get("settings").getAsString() : "{}");
		info = o;
		offline = false;
		if (mc.currentScreen instanceof BuildScreen s) {
			if (s.dirty == 0 && !fresh.toJson().equals(settings.toJson())) { settings = fresh; s.rebuild(); }
		} else if (open) {
			settings = fresh;
			mc.setScreen(new BuildScreen());
		}
	}

	public static void preview(Tab t) {
		settings = new ToolSettings();
		settings.pattern = new ArrayList<>(List.of(new Entry("minecraft:stone", 6), new Entry("minecraft:andesite", 3), new Entry("minecraft:mossy_cobblestone", 1)));
		settings.mask = MaskMode.ONLY;
		settings.maskBlocks = new ArrayList<>(List.of("minecraft:grass_block", "minecraft:dirt"));
		settings.brushMode = BrushMode.SMOOTH;
		settings.hollow = true;
		settings.shape = Shape.CYLINDER;
		info = JsonParser.parseString("{\"dim\":\"Still Water\",\"sx\":24,\"sy\":6,\"sz\":18,\"cx\":9,\"cy\":12,\"cz\":9,\"undo\":4,\"undoLabel\":\"Smooth\",\"redo\":1,"
				+ "\"schematics\":[\"ferry_dock\",\"lamp_post\",\"ruined_arch\"]}").getAsJsonObject();
		tab = t;
		offline = true;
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
		searchField = textField(picker == null ? "" : picker.query, 40, s -> { if (picker != null) { picker.query = s; picker.scroll = 0; } });
		buildRows();
	}

	private TextFieldWidget field(String value, int max, Consumer<String> set) {
		TextFieldWidget f = textField(value, max, set);
		fields.add(f);
		return f;
	}

	@Override
	void rebuild() { buildRows(); }

	private void buildRows() {
		for (TextFieldWidget f : fields) remove(f);
		fields.clear();
		rows.clear();
		ToolSettings t = settings;
		switch (tab) {
			case SELECTION -> {
				rows.add(new HeaderRow("Blocks"));
				patternRows();
				rows.add(new HeaderRow("Fill the selection"));
				rows.add(new ActionRow(new String[]{"Fill", "Walls", "Outline"}, new String[]{"fill", "walls", "outline"}));
				rows.add(new ActionRow(new String[]{"Overlay top", "Clear"}, new String[]{"overlay", "clear"}));
				rows.add(new NoteRow("Walls: the four sides. Outline: all six sides. Overlay: one layer on top of the ground."));
				rows.add(new HeaderRow("Replace"));
				maskRows("Replace");
				rows.add(new ActionRow(new String[]{"Replace with the blocks above"}, new String[]{"replace"}));
				rows.add(new HeaderRow("Smooth terrain"));
				rows.add(new SliderRow("Strength", 1, 8, 1, () -> t.passes, v -> t.passes = (int) v, v -> (int) v + ""));
				rows.add(new ActionRow(new String[]{"Smooth the selection"}, new String[]{"smooth"}));
				rows.add(new HeaderRow("Stack & move"));
				rows.add(new NoteRow("Goes the way you are looking: north, south, east, west, or up and down when you look steeply."));
				rows.add(new SliderRow("Copies", 1, 32, 1, () -> t.stackCount, v -> t.stackCount = (int) v, v -> (int) v + ""));
				rows.add(new SliderRow("Move by", 1, 64, 1, () -> t.moveBy, v -> t.moveBy = (int) v, v -> (int) v + (v == 1 ? " block" : " blocks")));
				rows.add(new SwitchRow("Carry air too", () -> t.pasteAir, b -> t.pasteAir = b));
				rows.add(new ActionRow(new String[]{"Stack", "Move"}, new String[]{"stack", "move"}));
			}
			case SHAPES -> {
				rows.add(new HeaderRow("Shape"));
				rows.add(new ShapeRow());
				rows.add(new SliderRow(t.shape == Shape.TORUS ? "Ring radius" : "Radius", 1, 64, 1, () -> t.radius, v -> t.radius = (int) v, v -> (int) v + ""));
				if (t.shape == Shape.CYLINDER || t.shape == Shape.CONE || t.shape == Shape.PYRAMID)
					rows.add(new SliderRow("Height", 1, 128, 1, () -> t.height, v -> t.height = (int) v, v -> (int) v + ""));
				if (t.shape != Shape.TORUS) rows.add(new SwitchRow("Hollow", () -> t.hollow, b -> t.hollow = b));
				if (t.hollow || t.shape == Shape.TORUS)
					rows.add(new SliderRow(t.shape == Shape.TORUS ? "Tube size" : "Wall thickness", 1, 16, 1, () -> t.thickness, v -> t.thickness = (int) v, v -> (int) v + ""));
				rows.add(new SwitchRow("At my feet (else where I look)", () -> t.atFeet, b -> t.atFeet = b));
				rows.add(new HeaderRow("Blocks"));
				patternRows();
				rows.add(new HeaderRow("Only place into"));
				maskRows("Place into");
				rows.add(new ActionRow(new String[]{"Place " + t.shape.name().toLowerCase(Locale.ROOT)}, new String[]{"shape"}));
			}
			case BRUSH -> {
				rows.add(new HeaderRow("Brush", "Get brush", () -> op("give_brush", "")));
				rows.add(new TextChoiceRow("Mode", names(BrushMode.values()), () -> t.brushMode.name(), v -> t.brushMode = BrushMode.valueOf(v), BuildScreen::modeName));
				rows.add(new NoteRow(modeHelp(t.brushMode)));
				rows.add(new TextChoiceRow("Shape", names(ToolSettings.BrushShape.values()), () -> t.brushShape.name(), v -> t.brushShape = ToolSettings.BrushShape.valueOf(v)));
				rows.add(new SliderRow("Size", 1, 16, 1, () -> t.brushSize, v -> t.brushSize = (int) v, v -> (int) v + ""));
				if (t.brushMode == BrushMode.SCATTER) rows.add(new SliderRow("Density", 1, 100, 1, () -> t.density, v -> t.density = (int) v, v -> (int) v + "%"));
				boolean sculpt = t.brushMode == BrushMode.SMOOTH || t.brushMode == BrushMode.RAISE || t.brushMode == BrushMode.LOWER || t.brushMode == BrushMode.FLATTEN;
				if (!sculpt && t.brushMode != BrushMode.ERASE) {
					rows.add(new HeaderRow("Blocks"));
					patternRows();
				}
				if (!sculpt) {
					rows.add(new HeaderRow(t.brushMode == BrushMode.REPLACE ? "Replace" : "Only paint on"));
					if (t.brushMode != BrushMode.REPLACE) rows.add(new SwitchRow("Use this filter", () -> t.brushMask, b -> t.brushMask = b));
					if (t.brushMask || t.brushMode == BrushMode.REPLACE) maskRows(t.brushMode == BrushMode.REPLACE ? "Replace" : "Paint on");
				}
				rows.add(new NoteRow("Right-click to use it, hold to keep going, reach is 190 blocks. Sneak + right-click opens this screen. A ring shows where it lands. Each stroke can be undone."));
			}
			case CLIPBOARD -> {
				rows.add(new HeaderRow("Clipboard"));
				rows.add(new NoteRow(info.has("cx") ? "Holding " + info.get("cx").getAsInt() + " × " + info.get("cy").getAsInt() + " × " + info.get("cz").getAsInt()
						+ ". It is placed relative to where you stand, just like when you copied it." : "Empty. Select a zone with the wand, stand somewhere and press Copy."));
				rows.add(new ActionRow(new String[]{"Copy", "Cut", "Paste"}, new String[]{"copy", "cut", "paste"}));
				rows.add(new HeaderRow("When pasting"));
				rows.add(new RotateRow());
				rows.add(new SwitchRow("Mirror east-west", () -> t.flipX, b -> t.flipX = b));
				rows.add(new SwitchRow("Mirror north-south", () -> t.flipZ, b -> t.flipZ = b));
				rows.add(new SwitchRow("Paste air too", () -> t.pasteAir, b -> t.pasteAir = b));
				rows.add(new HeaderRow("Saved builds"));
				rows.add(new FieldRow("Name", field(schemName, 40, s -> schemName = s)));
				rows.add(new ButtonsRow(new String[]{"Save clipboard as this name"}, new Runnable[]{() -> {
					String n = ToolSettings.cleanName(schemName);
					if (!n.isEmpty()) op("save_schematic", n);
				}}));
				List<String> saved = new ArrayList<>();
				if (info.has("schematics")) for (JsonElement e : info.getAsJsonArray("schematics")) saved.add(e.getAsString());
				if (saved.isEmpty()) rows.add(new NoteRow("Nothing saved yet. Saved builds work in every dimension, and vanilla structure .nbt files dropped into world/worldsmith/schematics show up here too."));
				for (String s : saved) rows.add(new SchemRow(s));
			}
		}
	}

	private static String[] names(Enum<?>[] v) {
		String[] out = new String[v.length];
		for (int i = 0; i < v.length; i++) out[i] = v[i].name();
		return out;
	}

	static String modeName(String m) {
		return switch (m) {
			case "PLACE" -> "Place blocks";
			case "ERASE" -> "Erase";
			case "PAINT" -> "Paint the surface";
			case "OVERLAY" -> "Add a layer on top";
			case "SCATTER" -> "Scatter on the ground";
			case "REPLACE" -> "Replace";
			case "SMOOTH" -> "Smooth terrain";
			case "RAISE" -> "Raise terrain";
			case "LOWER" -> "Lower terrain";
			case "FLATTEN" -> "Flatten terrain";
			default -> pretty(m.toLowerCase(Locale.ROOT));
		};
	}

	static String modeHelp(BrushMode m) {
		return switch (m) {
			case PLACE -> "Fills a ball of the chosen blocks.";
			case ERASE -> "Removes everything inside the brush.";
			case PAINT -> "Changes only the blocks you can see (the ones touching air). Great for texturing cliffs.";
			case OVERLAY -> "Puts one layer on top of the ground: snow, moss, gravel paths.";
			case SCATTER -> "Sprinkles blocks on the ground: flowers, mushrooms, rocks, bones.";
			case REPLACE -> "Swaps only the blocks chosen below.";
			case SMOOTH -> "Softens bumps and holes. Grass stays on top.";
			case RAISE -> "Lifts the ground; strongest in the middle.";
			case LOWER -> "Digs the ground down; strongest in the middle.";
			case FLATTEN -> "Levels the ground to the height of the block you aim at.";
		};
	}

	static String maskName(String m) {
		return switch (m) {
			case "ANY" -> "Anything";
			case "ONLY" -> "Only these blocks";
			case "EXCEPT" -> "Everything except";
			case "AIR" -> "Only air";
			case "SOLID" -> "Only solid blocks";
			default -> m;
		};
	}

	private void patternRows() {
		int total = 0;
		for (Entry e : settings.pattern) total += e.weight;
		for (Entry e : settings.pattern) rows.add(new BlockRow(e, total));
		List<String> labels = new ArrayList<>();
		List<Runnable> acts = new ArrayList<>();
		if (settings.pattern.size() < ToolSettings.MAX_PATTERN) {
			labels.add("+ Add block");
			acts.add(() -> openPicker("Add a block", blockIds(), v -> { settings.pattern.add(new Entry(v, 1)); changed(); rebuild(); }));
			labels.add("+ Held block");
			acts.add(() -> { String h = held(); if (h != null) { settings.pattern.add(new Entry(h, 1)); changed(); rebuild(); } });
		}
		if (!labels.isEmpty()) rows.add(new ButtonsRow(labels.toArray(new String[0]), acts.toArray(new Runnable[0])));
	}

	private void maskRows(String verb) {
		ToolSettings t = settings;
		rows.add(new TextChoiceRow(verb, names(MaskMode.values()), () -> t.mask.name(), v -> t.mask = MaskMode.valueOf(v), BuildScreen::maskName));
		if (t.mask == MaskMode.ONLY || t.mask == MaskMode.EXCEPT) {
			for (String b : new ArrayList<>(t.maskBlocks)) rows.add(new MaskBlockRow(b));
			if (t.maskBlocks.size() < ToolSettings.MAX_MASK)
				rows.add(new ButtonsRow(new String[]{"+ Add block", "+ Held block"}, new Runnable[]{
						() -> openPicker("Choose a block", blockIds(), v -> { if (!t.maskBlocks.contains(v)) t.maskBlocks.add(v); changed(); rebuild(); }),
						() -> { String h = held(); if (h != null && !t.maskBlocks.contains(h)) { t.maskBlocks.add(h); changed(); rebuild(); } }}));
			if (t.maskBlocks.isEmpty()) rows.add(new NoteRow("Add the blocks this should touch."));
		}
	}

	private static List<String> blockIds() {
		List<String> out = new ArrayList<>();
		for (Identifier id : Registries.BLOCK.getIds()) out.add(id.toString());
		Collections.sort(out);
		return out;
	}

	private static String held() {
		var p = MinecraftClient.getInstance().player;
		if (p == null) return null;
		if (p.getMainHandStack().getItem() instanceof BlockItem bi) return Registries.BLOCK.getId(bi.getBlock()).toString();
		if (p.getOffHandStack().getItem() instanceof BlockItem bi) return Registries.BLOCK.getId(bi.getBlock()).toString();
		p.sendMessage(Text.literal("Hold a block in your hand first."), true);
		return null;
	}

	static ItemStack iconOf(String id) {
		try {
			Identifier ident = Identifier.tryParse(id.contains("[") ? id.substring(0, id.indexOf('[')) : id);
			if (ident == null || !Registries.BLOCK.containsId(ident)) return ItemStack.EMPTY;
			Block b = Registries.BLOCK.get(ident);
			if (b == net.minecraft.block.Blocks.WATER) return new ItemStack(Items.WATER_BUCKET);
			if (b == net.minecraft.block.Blocks.LAVA) return new ItemStack(Items.LAVA_BUCKET);
			return new ItemStack(b.asItem());
		} catch (Exception e) {
			return ItemStack.EMPTY;
		}
	}

	// ================================================================== rows

	/** One block of the pattern: icon, name, share, weight slider, remove. */
	class BlockRow extends Row {
		final Entry e;
		final int total;

		BlockRow(Entry e, int total) { this.e = e; this.total = total; h = 20; }

		int sliderX() { return cx + cw - 150; }

		@Override
		void draw(DrawContext ctx, int mx, int my) {
			ctx.fill(cx + 2, y, cx + cw - 6, y + 20, 0xFF222227);
			ItemStack icon = iconOf(e.block);
			if (icon.isEmpty()) {
				ctx.fill(cx + 5, y + 2, cx + 21, y + 18, 0xFF3A3A42);
				ctx.drawText(textRenderer, "?", cx + 11, y + 6, MUT, false);
			} else ctx.drawItem(icon, cx + 5, y + 2);
			ctx.drawText(textRenderer, textRenderer.trimToWidth(pretty(e.block), sliderX() - cx - 70), cx + 26, y + 6, TXT, false);
			String pct = Math.round(e.weight * 100.0 / Math.max(1, total)) + "%";
			ctx.drawText(textRenderer, pct, sliderX() - 10 - textRenderer.getWidth(pct), y + 6, ACC, false);
			int sx = sliderX(), sw = 100;
			double k = (e.weight - 1) / 9.0;
			ctx.fill(sx, y + 9, sx + sw, y + 12, TRACK);
			ctx.fill(sx, y + 9, sx + (int) (sw * Math.min(1, k)), y + 12, ACC);
			int kx = sx + (int) (sw * Math.min(1, k));
			ctx.fill(kx - 2, y + 5, kx + 2, y + 16, 0xFFF4F4F6);
			boolean hx = mx >= cx + cw - 26 && mx < cx + cw - 8 && my >= y && my < y + 20;
			ctx.drawText(textRenderer, "×", cx + cw - 20, y + 6, settings.pattern.size() > 1 ? (hx ? RED : MUT) : DIM, false);
		}

		@Override
		boolean click(double mx, double my) {
			if (mx >= cx + cw - 26 && mx < cx + cw - 8) {
				if (settings.pattern.size() > 1) { settings.pattern.remove(e); changed(); rebuild(); }
				return true;
			}
			if (mx >= sliderX() - 4 && mx < sliderX() + 104) return drag(mx, my);
			if (mx < sliderX() - 40) {
				openPicker("Change block", blockIds(), v -> { e.block = v; changed(); rebuild(); });
				return true;
			}
			return false;
		}

		@Override
		boolean drag(double mx, double my) {
			int w = (int) Math.round(MathHelper.clamp((mx - sliderX()) / 100.0, 0, 1) * 9) + 1;
			if (w != e.weight) { e.weight = w; changed(); }
			return true;
		}

		@Override
		void release() { rebuild(); }
	}

	class MaskBlockRow extends Row {
		final String id;

		MaskBlockRow(String id) { this.id = id; h = 18; }

		@Override
		void draw(DrawContext ctx, int mx, int my) {
			int x = ctrlX();
			ctx.fill(x, y, cx + cw - 6, y + 18, 0xFF222227);
			ItemStack icon = iconOf(id);
			if (!icon.isEmpty()) ctx.drawItem(icon, x + 2, y + 1);
			ctx.drawText(textRenderer, textRenderer.trimToWidth(pretty(id), cx + cw - x - 50), x + 22, y + 5, TXT, false);
			boolean hx = mx >= cx + cw - 26 && mx < cx + cw - 8 && my >= y && my < y + 18;
			ctx.drawText(textRenderer, "×", cx + cw - 20, y + 5, hx ? RED : MUT, false);
		}

		@Override
		boolean click(double mx, double my) {
			if (mx >= cx + cw - 26 && mx < cx + cw - 8) { settings.maskBlocks.remove(id); changed(); rebuild(); return true; }
			return false;
		}
	}

	/** Shape picker drawn as icons. */
	class ShapeRow extends Row {
		ShapeRow() { h = 42; }

		@Override
		void draw(DrawContext ctx, int mx, int my) {
			Shape[] all = Shape.values();
			int w = Math.min(56, (cw - 8) / all.length - 3);
			for (int i = 0; i < all.length; i++) {
				int x = cx + 2 + i * (w + 3);
				boolean on = settings.shape == all[i], hov = mx >= x && mx < x + w && my >= y && my < y + 40;
				ctx.fill(x, y, x + w, y + 40, on ? 0xFF2A2420 : hov ? 0xFF2E2E35 : 0xFF26262B);
				if (on) ctx.fill(x, y + 38, x + w, y + 40, ACC);
				drawShapeIcon(ctx, all[i], x + w / 2, y + 15, on ? ACC : hov ? TXT : MUT);
				String n = pretty(all[i].name().toLowerCase(Locale.ROOT));
				float sc = Math.min(1f, (w - 4) / (float) textRenderer.getWidth(n));
				var mtx = ctx.getMatrices();
				mtx.pushMatrix();
				mtx.translate(x + w / 2f, y + 29);
				mtx.scale(sc, sc);
				ctx.drawText(textRenderer, n, -textRenderer.getWidth(n) / 2, 0, on ? TXT : MUT, false);
				mtx.popMatrix();
			}
		}

		@Override
		boolean click(double mx, double my) {
			Shape[] all = Shape.values();
			int w = Math.min(56, (cw - 8) / all.length - 3);
			for (int i = 0; i < all.length; i++) {
				int x = cx + 2 + i * (w + 3);
				if (mx >= x && mx < x + w) { settings.shape = all[i]; changed(); rebuild(); return true; }
			}
			return false;
		}
	}

	/** Tiny pixel drawings of each shape, made from its own test. */
	private static void drawShapeIcon(DrawContext ctx, Shape s, int x, int y, int color) {
		// side view: 11 x 11 cells of 2 px, using the same shape maths as the server
		for (int a = -5; a <= 5; a++)
			for (int b = -5; b <= 5; b++) {
				int dy = -b;
				boolean in = switch (s) {
					case SPHERE, CUBE -> dev.defynex.worldsmith.build.Tools.inShape(s, a, dy, 0, 5, 10, 1, false);
					case DOME -> dev.defynex.worldsmith.build.Tools.inShape(s, a, dy + 4, 0, 5, 10, 1, false);
					case CYLINDER, CONE, PYRAMID -> dev.defynex.worldsmith.build.Tools.inShape(s, a, dy + 5, 0, 5, 11, 1, false);
					case TORUS -> dev.defynex.worldsmith.build.Tools.inShape(s, a, 0, b, 3, 10, 1, false); // seen from above
				};
				if (in) ctx.fill(x + a * 2 - 1, y + b * 2 - 1, x + a * 2 + 1, y + b * 2 + 1, color);
			}
	}

	class RotateRow extends Row {
		@Override
		void draw(DrawContext ctx, int mx, int my) {
			label(ctx, "Turn");
			int x = ctrlX(), w = Math.min(ctrlW(), 200);
			flatButton(ctx, x, y + 1, 40, 16, "Left", true, mx, my, false);
			flatButton(ctx, x + w - 40, y + 1, 40, 16, "Right", true, mx, my, false);
			String v = settings.rotation == 0 ? "Not turned" : settings.rotation + "° clockwise";
			ctx.drawText(textRenderer, v, x + (w - textRenderer.getWidth(v)) / 2, y + 5, TXT, false);
		}

		@Override
		boolean click(double mx, double my) {
			int x = ctrlX(), w = Math.min(ctrlW(), 200);
			if (mx >= x && mx < x + 40) { settings.rotation = (settings.rotation + 270) % 360; changed(); return true; }
			if (mx >= x + w - 40 && mx < x + w) { settings.rotation = (settings.rotation + 90) % 360; changed(); return true; }
			return false;
		}
	}

	class SchemRow extends Row {
		final String name;

		SchemRow(String name) { this.name = name; h = 20; }

		@Override
		void draw(DrawContext ctx, int mx, int my) {
			ctx.fill(cx + 2, y, cx + cw - 6, y + 20, 0xFF222227);
			ctx.drawItem(new ItemStack(Items.STRUCTURE_BLOCK), cx + 5, y + 2);
			ctx.drawText(textRenderer, textRenderer.trimToWidth(name, cw - 170), cx + 26, y + 6, TXT, false);
			boolean armed = deleteWhich.equals(name) && System.currentTimeMillis() - deleteArmed < 4000;
			flatButton(ctx, cx + cw - 128, y + 2, 58, 16, "Load", true, mx, my, false);
			flatButton(ctx, cx + cw - 66, y + 2, 58, 16, armed ? "Sure?" : "Delete", true, mx, my, armed);
		}

		@Override
		boolean click(double mx, double my) {
			if (mx >= cx + cw - 128 && mx < cx + cw - 70) { op("load_schematic", name); return true; }
			if (mx >= cx + cw - 66 && mx < cx + cw - 8) {
				if (deleteWhich.equals(name) && System.currentTimeMillis() - deleteArmed < 4000) { op("delete_schematic", name); deleteWhich = ""; }
				else { deleteWhich = name; deleteArmed = System.currentTimeMillis(); }
				return true;
			}
			return false;
		}
	}

	/** Big accent buttons that run an operation. */
	class ActionRow extends Row {
		final String[] labels, ops;

		ActionRow(String[] labels, String[] ops) { this.labels = labels; this.ops = ops; h = 20; }

		@Override
		void draw(DrawContext ctx, int mx, int my) {
			int w = (cw - 8 - (labels.length - 1) * 4) / labels.length;
			boolean busy = info.has("busy") && info.get("busy").getAsBoolean();
			for (int i = 0; i < labels.length; i++) {
				int x = cx + 2 + i * (w + 4);
				boolean hov = !busy && mx >= x && mx < x + w && my >= y && my < y + 20;
				ctx.fill(x, y, x + w, y + 20, hov ? 0xFFF0A878 : busy ? 0xFF5A4334 : ACC);
				ctx.fill(x, y + 19, x + w, y + 20, 0xFF8C5A3E);
				String t = textRenderer.trimToWidth(labels[i], w - 6);
				ctx.drawText(textRenderer, t, x + (w - textRenderer.getWidth(t)) / 2, y + 6, 0xFF1C1C1F, false);
			}
		}

		@Override
		boolean click(double mx, double my) {
			int w = (cw - 8 - (labels.length - 1) * 4) / labels.length;
			for (int i = 0; i < labels.length; i++) {
				int x = cx + 2 + i * (w + 4);
				if (mx >= x && mx < x + w) { op(ops[i], ""); return true; }
			}
			return false;
		}
	}

	// ================================================================== sending

	private void op(String op, String arg) {
		dirty = 0;
		settings.sanitize();
		if (offline || client == null || client.getNetworkHandler() == null || !ClientPlayNetworking.canSend(Net.ToolCmd.ID)) return;
		ClientPlayNetworking.send(new Net.ToolCmd(op, settings.toJson(), arg));
		if (op.equals("shape") || op.equals("paste")) close(); // you want to see it happen
	}


	@Override
	void changed() { dirty = 6; }

	@Override
	public void tick() { if (dirty > 0 && --dirty == 0) op("settings", ""); }

	@Override
	public void close() {
		if (dirty > 0) op("settings", "");
		if (client != null) client.setScreen(null);
	}

	// ================================================================== input

	@Override
	public boolean mouseClicked(Click click, boolean doubled) {
		double mx = click.x(), my = click.y();
		if (click.button() != 0) return super.mouseClicked(click, doubled);
		if (picker != null) { pickerClick(mx, my); return true; }
		if (super.mouseClicked(click, doubled)) return true;
		// sidebar buttons
		int by = py + ph - 26, bw = (listW - 2) / 2;
		if (my >= by && my < by + 18) {
			if (mx >= listX && mx < listX + bw) { op("undo", ""); return true; }
			if (mx >= listX + bw + 2 && mx < listX + listW) { op("redo", ""); return true; }
		}
		if (my >= by - 20 && my < by - 2) {
			if (mx >= listX && mx < listX + bw) { op("give_wand", ""); return true; }
			if (mx >= listX + bw + 2 && mx < listX + listW) { op("give_brush", ""); return true; }
		}
		int tx = cx, ty = py + 36;
		for (Tab t : Tab.values()) {
			if (mx >= tx && mx < tx + 22 && my >= ty && my < ty + 22) {
				tab = t;
				scroll = 0;
				buildRows();
				return true;
			}
			tx += 24;
		}
		return clickRows(mx, my);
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
		scroll = MathHelper.clamp(scroll - (int) (v * 18), 0, Math.max(0, contentHeight - ch));
		return true;
	}

	@Override
	public boolean keyPressed(KeyInput key) {
		if (key.key() == GLFW.GLFW_KEY_ESCAPE) {
			if (picker != null) { picker = null; return true; }
			close();
			return true;
		}
		if (picker != null && (key.key() == GLFW.GLFW_KEY_ENTER || key.key() == GLFW.GLFW_KEY_KP_ENTER)) {
			List<String> f = picker.filtered();
			if (!f.isEmpty()) { var d = picker.done; picker = null; d.accept(f.get(0)); }
			return true;
		}
		return super.keyPressed(key);
	}

	// ================================================================== drawing

	@Override
	public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
		ctx.fill(0, 0, width, height, 0xA0000000);
	}

	@Override
	public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
		renderBackground(ctx, mouseX, mouseY, delta);
		boolean modal = picker != null;
		int mx = modal ? -1 : mouseX, my = modal ? -1 : mouseY;
		ctx.fill(px - 1, py - 1, px + pw + 1, py + ph + 1, 0xFF000000);
		ctx.fill(px, py, px + pw, py + ph, BG);
		ctx.fill(px, py, listX + listW + 6, py + ph, SIDE);
		ctx.fill(listX + listW + 6, py, listX + listW + 7, py + ph, LINE);
		ctx.drawText(textRenderer, "BUILD TOOLS", listX + 2, py + 11, ACC, false);
		String dim = info.has("dim") ? info.get("dim").getAsString() : "";
		ctx.drawText(textRenderer, textRenderer.trimToWidth(dim.isEmpty() ? "Not in a Worldsmith dimension" : dim, listW - 4), listX + 2, py + 22, dim.isEmpty() ? RED : DIM, false);

		int y = py + 38;
		y = card(ctx, y, Items.BREEZE_ROD, "Selection", info.has("sx")
				? info.get("sx").getAsInt() + " × " + info.get("sy").getAsInt() + " × " + info.get("sz").getAsInt()
				: "None yet", info.has("sx") ? String.format(Locale.ROOT, "%,d blocks", (long) info.get("sx").getAsInt() * info.get("sy").getAsInt() * info.get("sz").getAsInt()) : "Use the wand");
		y = card(ctx, y, Items.PAPER, "Clipboard", info.has("cx")
				? info.get("cx").getAsInt() + " × " + info.get("cy").getAsInt() + " × " + info.get("cz").getAsInt() : "Empty",
				info.has("cx") && settings.rotation != 0 ? "turned " + settings.rotation + "°" : "");
		int undoN = info.has("undo") ? info.get("undo").getAsInt() : 0, redoN = info.has("redo") ? info.get("redo").getAsInt() : 0;
		String last = info.has("undoLabel") ? info.get("undoLabel").getAsString() : "";
		card(ctx, y, Items.CLOCK, "History", undoN == 0 ? "Nothing to undo" : "Last: " + last, undoN + " undo · " + redoN + " redo");

		int by = py + ph - 26, bw = (listW - 2) / 2;
		flatButton(ctx, listX, by - 20, bw, 18, "Wand", true, mx, my, false);
		flatButton(ctx, listX + bw + 2, by - 20, listW - bw - 2, 18, "Brush", true, mx, my, false);
		flatButton(ctx, listX, by, bw, 18, "↶ Undo", undoN > 0, mx, my, false);
		flatButton(ctx, listX + bw + 2, by, listW - bw - 2, 18, "Redo ↷", redoN > 0, mx, my, false);

		// header
		var m = ctx.getMatrices();
		m.pushMatrix();
		m.translate(cx, py + 10);
		m.scale(1.4f, 1.4f);
		ctx.drawText(textRenderer, tab.title, 0, 0, TXT, false);
		m.popMatrix();
		String hint = switch (tab) {
			case SELECTION -> "Works on the zone picked with the wand";
			case SHAPES -> "Placed where you look";
			case BRUSH -> "Paint and sculpt from far away";
			case CLIPBOARD -> "Copy, turn, mirror, save, paste";
		};
		ctx.drawText(textRenderer, hint, px + pw - 10 - textRenderer.getWidth(hint), py + 14, DIM, false);
		int tx = cx, ty = py + 36;
		for (Tab t : Tab.values()) {
			boolean on = t == tab, hov = mx >= tx && mx < tx + 22 && my >= ty && my < ty + 22;
			ctx.fill(tx, ty, tx + 22, ty + 22, on ? 0xFF2A2420 : hov ? CARD : BG);
			if (on) ctx.fill(tx, ty + 20, tx + 22, ty + 22, ACC);
			ctx.drawItem(t.icon, tx + 3, ty + 2);
			if (hov && !on) drawTooltip(ctx, t.title, mx, my);
			tx += 24;
		}
		ctx.fill(cx, ty + 24, cx + cw, ty + 25, LINE);
		drawRows(ctx, mx, my);
		for (TextFieldWidget f : fields) f.visible = !modal && f.getY() >= cy && f.getY() + f.getHeight() <= cy + ch;
		searchField.visible = picker != null;
		super.render(ctx, mouseX, mouseY, delta);
		if (picker != null) drawPicker(ctx, mouseX, mouseY);
	}

	private int card(DrawContext ctx, int y, net.minecraft.item.Item icon, String title, String line1, String line2) {
		ctx.fill(listX, y, listX + listW, y + 40, CARD);
		ctx.drawItem(new ItemStack(icon), listX + 4, y + 4);
		ctx.drawText(textRenderer, title.toUpperCase(Locale.ROOT), listX + 24, y + 8, MUT, false);
		ctx.drawText(textRenderer, textRenderer.trimToWidth(line1, listW - 10), listX + 6, y + 21, TXT, false);
		if (!line2.isEmpty()) ctx.drawText(textRenderer, textRenderer.trimToWidth(line2, listW - 10), listX + 6, y + 31, DIM, false);
		return y + 44;
	}
}
