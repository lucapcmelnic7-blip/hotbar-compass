package dev.luca.hotbarcompass.screen;

import dev.luca.hotbarcompass.config.ModConfig;
import dev.luca.hotbarcompass.marks.MarkStyle;
import dev.luca.hotbarcompass.sound.CustomSounds;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import net.minecraft.util.Util;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;
import java.util.function.Function;
import java.util.function.Supplier;

/** The settings menu (default key: K). */
public class ConfigScreen extends Screen {
	public enum Tab { COMPASS, COUNTERS, MARKS, SHIELD, SOUNDS }

	private static final int[] SWATCHES = {
			0xC83232, 0xE6822A, 0xF0D23C, 0x46AA50, 0x3C96DC,
			0x4650C8, 0x9646C8, 0xE66EAA, 0xF0F0F0, 0x3C3C3C
	};

	private final @Nullable Screen parent;
	private final Tab tab;
	private static String status = "";

	private final List<ButtonWidget> swatchButtons = new ArrayList<>();
	private final List<int[]> markRows = new ArrayList<>(); // y positions of mark list rows
	private final List<String> markRowNames = new ArrayList<>();

	public ConfigScreen(@Nullable Screen parent) {
		this(parent, Tab.COMPASS);
	}

	public ConfigScreen(@Nullable Screen parent, Tab tab) {
		super(Text.literal("Hotbar Compass - Settings"));
		this.parent = parent;
		this.tab = tab;
	}

	private ModConfig cfg() {
		return ModConfig.get();
	}

	private int col1() { return width / 2 - 155; }
	private int col2() { return width / 2 + 5; }
	private int row(int i) { return 46 + i * 24; }

	@Override
	protected void init() {
		swatchButtons.clear();
		markRows.clear();
		markRowNames.clear();

		// tabs
		Tab[] tabs = Tab.values();
		int tw = 62, gap = 3;
		int tx = width / 2 - (tabs.length * tw + (tabs.length - 1) * gap) / 2;
		for (Tab t : tabs) {
			String label = switch (t) {
				case COMPASS -> "Compass";
				case COUNTERS -> "Counters";
				case MARKS -> "Marks";
				case SHIELD -> "Shield";
				case SOUNDS -> "Sounds";
			};
			ButtonWidget b = addDrawableChild(ButtonWidget.builder(Text.literal(label),
					btn -> client.setScreen(new ConfigScreen(parent, t))).dimensions(tx, 20, tw, 18).build());
			b.active = t != tab;
			tx += tw + gap;
		}

		switch (tab) {
			case COMPASS -> initCompass();
			case COUNTERS -> initCounters();
			case MARKS -> initMarks();
			case SHIELD -> initShield();
			case SOUNDS -> initSounds();
		}

		addDrawableChild(ButtonWidget.builder(Text.literal("Done"), b -> close())
				.dimensions(width / 2 - 100, height - 28, 200, 20).build());
	}

	// ------------------------------------------------------------------ tabs

	private void initCompass() {
		ModConfig c = cfg();
		toggle(col1(), row(0), "Show compass", () -> c.compassEnabled, v -> c.compassEnabled = v);
		cycle(col2(), row(0), "Position", ModConfig.Position.values(), () -> c.position, v -> c.position = v, ConfigScreen::pretty);
		slider(col1(), row(1), 0.5, 2.0, c.compassScale, v -> "Size: " + Math.round(v * 100) + "%", v -> c.compassScale = (float) v);
		slider(col2(), row(1), 0.2, 1.0, c.compassOpacity, v -> "Opacity: " + Math.round(v * 100) + "%", v -> c.compassOpacity = (float) v);
		toggle(col1(), row(2), "Show direction (NE)", () -> c.showDirection, v -> c.showDirection = v);
		toggle(col2(), row(2), "Show degrees", () -> c.showDegrees, v -> c.showDegrees = v);
		toggle(col1(), row(3), "Show X/Z hint", () -> c.showAxisHint, v -> c.showAxisHint = v);
		cycle(col2(), row(3), "Needle swing", ModConfig.Swing.values(), () -> c.swing, v -> c.swing = v, ConfigScreen::pretty);
		toggle(col1(), row(4), "Hide when F3 is open", () -> c.hideWithF3, v -> c.hideWithF3 = v);
	}

	private void initCounters() {
		ModConfig c = cfg();
		toggle(col1(), row(0), "Show counters", () -> c.countersEnabled, v -> c.countersEnabled = v);
		toggle(col1(), row(1), "Totems of Undying", () -> c.countTotems, v -> c.countTotems = v);
		toggle(col2(), row(1), "TNT minecarts", () -> c.countCarts, v -> c.countCarts = v);
	}

	private void initMarks() {
		ModConfig c = cfg();
		toggle(col1(), row(0), "Show marks", () -> c.marksEnabled, v -> c.marksEnabled = v);
		cycle(col2(), row(0), "Default style", MarkStyle.values(), () -> c.defaultMarkStyle, v -> c.defaultMarkStyle = v, MarkStyle::displayName);
		slider(col1(), row(1), 0.5, 2.5, c.markSize, v -> "Mark size: " + Math.round(v * 100) + "%", v -> c.markSize = (float) v);
		cycle(col2(), row(1), "Animation", ModConfig.MarkAnimation.values(), () -> c.markAnimation, v -> c.markAnimation = v, ConfigScreen::pretty);
		toggle(col1(), row(2), "Show distance", () -> c.showMarkDistance, v -> c.showMarkDistance = v);
		slider(col2(), row(2), 16, 512, c.markMaxDistance <= 0 ? 512 : c.markMaxDistance,
				v -> v >= 512 ? "Max distance: Infinite" : "Max distance: " + Math.round(v) + " blocks",
				v -> c.markMaxDistance = v >= 512 ? 0 : (int) Math.round(v));

		toggle(col1(), row(3), "Show through walls", () -> c.markThroughWalls, v -> c.markThroughWalls = v);

		int y = row(4) + 16;
		int maxRows = Math.max(1, (height - 40 - y) / 22);
		int i = 0;
		for (ModConfig.Mark m : new ArrayList<>(c.marks.values())) {
			if (i >= maxRows) break;
			int ry = y + i * 22;
			markRows.add(new int[]{ry});
			markRowNames.add(m.name);
			cycle(width / 2 + 5, ry, "Style", MarkStyle.values(), () -> m.style, v -> m.style = v, MarkStyle::displayName, 90);
			addDrawableChild(ButtonWidget.builder(Text.literal("Remove"), b -> {
				c.marks.remove(ModConfig.key(m.name));
				ModConfig.save();
				client.setScreen(new ConfigScreen(parent, Tab.MARKS));
			}).dimensions(width / 2 + 99, ry, 56, 20).build());
			i++;
		}
	}

	private void initShield() {
		ModConfig c = cfg();
		toggle(col1(), row(0), "Custom shield", () -> c.shieldEnabled, v -> c.shieldEnabled = v);
		slider(col1(), row(1), 0.0, 0.9, c.shieldTransparency, v -> "Transparency: " + Math.round(v * 100) + "%", v -> c.shieldTransparency = (float) v);
		slider(col1(), row(2), -1.0, 1.0, c.shieldOffsetX, v -> String.format(Locale.ROOT, "Offset X (left/right): %.2f", v), v -> c.shieldOffsetX = (float) v);
		slider(col1(), row(3), -1.0, 1.0, c.shieldOffsetY, v -> String.format(Locale.ROOT, "Offset Y (up/down): %.2f", v), v -> c.shieldOffsetY = (float) v);
		slider(col1(), row(4), -1.0, 1.0, c.shieldOffsetZ, v -> String.format(Locale.ROOT, "Offset Z (near/far): %.2f", v), v -> c.shieldOffsetZ = (float) v);
		slider(col1(), row(5), 0.3, 2.0, c.shieldScale, v -> "Size: " + Math.round(v * 100) + "%", v -> c.shieldScale = (float) v);

		int sx = col2();
		for (int i = 0; i < SWATCHES.length; i++) {
			int color = SWATCHES[i];
			ButtonWidget b = addDrawableChild(ButtonWidget.builder(Text.empty(), btn -> {
				c.shieldColor = color;
				c.shieldEnabled = true;
				client.setScreen(new ConfigScreen(parent, Tab.SHIELD));
			}).dimensions(sx + (i % 5) * 17, row(0) + 12 + (i / 5) * 17, 15, 15).build());
			swatchButtons.add(b);
		}
		TextFieldWidget hex = new TextFieldWidget(textRenderer, sx, row(2) + 10, 81, 16, Text.literal("Hex colour"));
		hex.setMaxLength(7);
		hex.setText(String.format(Locale.ROOT, "#%06X", c.shieldColor & 0xFFFFFF));
		hex.setChangedListener(s -> {
			String v = s.startsWith("#") ? s.substring(1) : s;
			if (v.length() == 6) {
				try {
					c.shieldColor = Integer.parseInt(v, 16);
				} catch (NumberFormatException ignored) {
				}
			}
		});
		addDrawableChild(hex);
		addDrawableChild(ButtonWidget.builder(Text.literal("Reset shield"), b -> {
			c.shieldColor = 0xFFFFFF;
			c.shieldTransparency = 0;
			c.shieldOffsetX = c.shieldOffsetY = c.shieldOffsetZ = 0;
			c.shieldScale = 1;
			ModConfig.save();
			client.setScreen(new ConfigScreen(parent, Tab.SHIELD));
		}).dimensions(sx, row(3) + 8, 81, 20).build());
	}

	private void initSounds() {
		ModConfig c = cfg();
		adoptLooseFiles(c);
		boolean picker = CustomSounds.filePickerAvailable();
		CustomSounds.Slot[] slots = CustomSounds.Slot.values();
		for (int i = 0; i < slots.length; i++) {
			CustomSounds.Slot slot = slots[i];
			int y = row(0) + 12 + i * 28;
			ButtonWidget play = addDrawableChild(ButtonWidget.builder(Text.literal("▶"), b -> {
				if (!CustomSounds.preview(slot)) status = "Upload a file first";
			}).dimensions(width / 2 + 10, y, 20, 20).build());
			play.active = slot.get(c) != null;
			addDrawableChild(ButtonWidget.builder(Text.literal("Upload file..."), b -> {
				if (picker) {
					status = "Choose a file in the window that opened...";
					CustomSounds.pickFile(slot, msg -> {
						if (msg != null) status = msg;
						else status = "";
						if (client.currentScreen instanceof ConfigScreen) client.setScreen(new ConfigScreen(parent, Tab.SOUNDS));
					});
				} else {
					openSoundsFolder();
					status = "Put your file in this folder as " + slot.fileKey + ".ogg (or .wav), then reopen this tab";
				}
			}).dimensions(width / 2 + 34, y, 76, 20).build());
			addDrawableChild(ButtonWidget.builder(Text.literal("Reset"), b -> {
				CustomSounds.reset(slot);
				status = slot.label + ": back to the normal sound";
				client.setScreen(new ConfigScreen(parent, Tab.SOUNDS));
			}).dimensions(width / 2 + 114, y, 41, 20).build());
		}
		int y = row(0) + 12 + slots.length * 28 + 4;
		slider(col1(), y, 0.0, 2.0, c.customSoundVolume, v -> "Custom sound volume: " + Math.round(v * 100) + "%", v -> c.customSoundVolume = (float) v);
		addDrawableChild(ButtonWidget.builder(Text.literal("Open sounds folder"), b -> openSoundsFolder())
				.dimensions(col2(), y, 150, 20).build());
	}

	/** If someone dropped totem.ogg etc. into the folder by hand, use it. */
	private static void adoptLooseFiles(ModConfig c) {
		boolean changed = false;
		for (CustomSounds.Slot slot : CustomSounds.Slot.values()) {
			if (slot.get(c) != null) continue;
			for (String ext : new String[]{".ogg", ".wav"}) {
				if (Files.isRegularFile(CustomSounds.soundsDir().resolve(slot.fileKey + ext))) {
					slot.set(c, slot.fileKey + ext);
					changed = true;
					break;
				}
			}
		}
		if (changed) ModConfig.save();
	}

	private static void openSoundsFolder() {
		try {
			Files.createDirectories(CustomSounds.soundsDir());
			Util.getOperatingSystem().open(CustomSounds.soundsDir());
		} catch (Exception ignored) {
		}
	}

	// --------------------------------------------------------------- render

	@Override
	public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
		super.render(ctx, mouseX, mouseY, delta);
		ctx.drawCenteredTextWithShadow(textRenderer, title, width / 2, 6, 0xFFFFD36E);

		switch (tab) {
			case COUNTERS -> ctx.drawTextWithShadow(textRenderer,
					"Counters only appear while you have that item (off-hand included).", col1(), row(2) + 6, 0xFFAAAAAA);
			case MARKS -> renderMarks(ctx);
			case SHIELD -> renderShield(ctx);
			case SOUNDS -> renderSounds(ctx);
			default -> {}
		}
		if (!status.isEmpty()) ctx.drawCenteredTextWithShadow(textRenderer, status, width / 2, height - 42, 0xFFE0E0E0);
	}

	private void renderMarks(DrawContext ctx) {
		int y = row(4) + 4;
		ctx.drawTextWithShadow(textRenderer, "Marked players  (/mark <name> [style], /unmark <name>)", col1(), y, 0xFFC8C8C8);
		if (markRows.isEmpty()) {
			ctx.drawTextWithShadow(textRenderer, "Nobody yet. Type /mark <player> in chat.", col1(), y + 18, 0xFF888888);
		}
		for (int i = 0; i < markRows.size(); i++) {
			int ry = markRows.get(i)[0];
			ctx.fill(col1(), ry, width / 2 + 2, ry + 20, 0x80000000);
			ctx.drawTextWithShadow(textRenderer, markRowNames.get(i), col1() + 6, ry + 6, 0xFFFFFFFF);
		}
		int hidden = cfg().marks.size() - markRows.size();
		if (hidden > 0) {
			ctx.drawTextWithShadow(textRenderer, "+" + hidden + " more (see /marks)", col1(), height - 52, 0xFF888888);
		}
	}

	private void renderShield(DrawContext ctx) {
		ModConfig c = cfg();
		int sx = col2();
		ctx.drawTextWithShadow(textRenderer, "Colour", sx, row(0), 0xFFDDDDDD);
		for (int i = 0; i < swatchButtons.size(); i++) {
			ButtonWidget b = swatchButtons.get(i);
			int col = 0xFF000000 | SWATCHES[i];
			boolean selected = (c.shieldColor & 0xFFFFFF) == SWATCHES[i];
			if (selected) ctx.fill(b.getX() - 1, b.getY() - 1, b.getX() + 16, b.getY() + 16, 0xFFFFFFFF);
			ctx.fill(b.getX() + 1, b.getY() + 1, b.getX() + 14, b.getY() + 14, col);
		}
		ctx.drawTextWithShadow(textRenderer, "Custom hex:", sx, row(2), 0xFFDDDDDD);

		// live preview
		int px = sx + 90, py = row(0), pw = 60, ph = 140;
		ctx.fill(px, py, px + pw, py + ph, 0xFF000000);
		ctx.fill(px + 1, py + 1, px + pw - 1, py + ph - 1, 0xFF1E2026);
		for (int yy = py + 14; yy < py + ph - 2; yy += 6) {            // checkerboard shows transparency
			for (int xx = px + 2; xx < px + pw - 2; xx += 6) {
				if (((xx - px) / 6 + (yy - py) / 6) % 2 == 0) ctx.fill(xx, yy, Math.min(xx + 6, px + pw - 2), Math.min(yy + 6, py + ph - 2), 0xFF2C2F36);
			}
		}
		ctx.drawCenteredTextWithShadow(textRenderer, "Preview", px + pw / 2, py + 4, 0xFFCCCCCC);
		float alpha = c.shieldEnabled ? 1f - Math.max(0f, Math.min(0.9f, c.shieldTransparency)) : 1f;
		int tint = c.shieldEnabled ? c.shieldColor : 0xFFFFFF;
		ShieldPreview.draw(ctx, px + pw / 2, py + 78, tint, alpha);
		if (!c.shieldEnabled) ctx.drawCenteredTextWithShadow(textRenderer, "(off)", px + pw / 2, py + ph - 14, 0xFF888888);
	}

	private void renderSounds(DrawContext ctx) {
		ModConfig c = cfg();
		ctx.drawTextWithShadow(textRenderer, "Custom sounds replace the normal ones (also for players near you).", col1(), row(0) - 2, 0xFFBBBBBB);
		CustomSounds.Slot[] slots = CustomSounds.Slot.values();
		for (int i = 0; i < slots.length; i++) {
			int y = row(0) + 12 + i * 28;
			ctx.fill(col1(), y - 2, width / 2 + 157, y + 22, 0x80000000);
			ctx.drawTextWithShadow(textRenderer, slots[i].label, col1() + 6, y + 6, 0xFFFFFFFF);
			String file = slots[i].get(c);
			String shown = file == null ? "Default" : file;
			ctx.drawTextWithShadow(textRenderer, shown, col1() + 82, y + 6, file == null ? 0xFF999999 : 0xFF8CDC8C);
		}
		ctx.drawTextWithShadow(textRenderer, "Files: .ogg or .wav (16-bit)", col1(), row(0) + 12 + slots.length * 28 + 28, 0xFF888888);
	}

	@Override
	public void removed() {
		ModConfig.save();
		super.removed();
	}

	@Override
	public void close() {
		ModConfig.save();
		status = "";
		client.setScreen(parent);
	}

	// -------------------------------------------------------------- widgets

	private void toggle(int x, int y, String label, BooleanSupplier get, Consumer<Boolean> set) {
		Supplier<Text> msg = () -> Text.literal(label + ": " + (get.getAsBoolean() ? "ON" : "OFF"));
		addDrawableChild(ButtonWidget.builder(msg.get(), b -> {
			set.accept(!get.getAsBoolean());
			b.setMessage(msg.get());
			ModConfig.save();
		}).dimensions(x, y, 150, 20).build());
	}

	private <E> void cycle(int x, int y, String label, E[] values, Supplier<E> get, Consumer<E> set, Function<E, String> name) {
		cycle(x, y, label, values, get, set, name, 150);
	}

	private <E> void cycle(int x, int y, String label, E[] values, Supplier<E> get, Consumer<E> set, Function<E, String> name, int w) {
		Supplier<Text> msg = () -> Text.literal(label + ": " + name.apply(get.get()));
		addDrawableChild(ButtonWidget.builder(msg.get(), b -> {
			int i = 0;
			for (int k = 0; k < values.length; k++) if (values[k] == get.get()) i = k;
			set.accept(values[(i + 1) % values.length]);
			b.setMessage(msg.get());
			ModConfig.save();
		}).dimensions(x, y, w, 20).build());
	}

	private void slider(int x, int y, double min, double max, double current, DoubleFunction<String> label, DoubleConsumer set) {
		addDrawableChild(new Slider(x, y, 150, min, max, current, label, set));
	}

	private static String pretty(Enum<?> e) {
		String s = e.name().replace('_', ' ').toLowerCase(Locale.ROOT);
		return Character.toUpperCase(s.charAt(0)) + s.substring(1);
	}

	private static class Slider extends SliderWidget {
		private final double min, max;
		private final DoubleFunction<String> label;
		private final DoubleConsumer set;

		Slider(int x, int y, int w, double min, double max, double current, DoubleFunction<String> label, DoubleConsumer set) {
			super(x, y, w, 20, Text.empty(), (Math.max(min, Math.min(max, current)) - min) / (max - min));
			this.min = min;
			this.max = max;
			this.label = label;
			this.set = set;
			updateMessage();
		}

		private double real() {
			return min + (max - min) * value;
		}

		@Override
		protected void updateMessage() {
			if (label != null) setMessage(Text.literal(label.apply(real())));
		}

		@Override
		protected void applyValue() {
			set.accept(real());
		}
	}
}
