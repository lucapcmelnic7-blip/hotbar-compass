package dev.luca.deflink.ui;

import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.net.TeamClient;
import dev.luca.deflink.team.Images;
import dev.luca.deflink.team.Stickers;
import dev.luca.deflink.team.TeamStore;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Make a sticker: a square out of any picture, with the background cut away if you like. */
class StickerScreen extends PanelScreen {
	private static final Identifier TEX = Identifier.of(DeflinkClient.MOD_ID, "sticker_new");
	private static final int N = Stickers.SIZE;

	private int[] src;
	private int sw, sh;
	/** The square, in picture pixels. */
	private double sx, sy, side;
	private float cut;
	private String name = "", status = "";
	private int[] out;
	private boolean changed, dragging;
	private NativeImageBackedTexture tex;
	private int bx, by, bs;

	StickerScreen(Screen parent, Path file) {
		super("New sticker", parent, 360, 214);
		if (file != null) load(file);
	}

	private void load(Path f) {
		status = "Loading...";
		Images.read(f, im -> {
			if (im == null) { status = "That's not a picture I can read"; return; }
			sw = im.getWidth(); sh = im.getHeight();
			src = im.getRGB(0, 0, sw, sh, null, 0, sw);
			side = Math.min(sw, sh);
			sx = (sw - side) / 2; sy = (sh - side) / 2;
			cut = 0;
			status = "";
			changed = true;
			if (name.isBlank()) {
				String n = f.getFileName().toString().replaceAll("\\.[^.]*$", "");
				// (pictures from the chat and screenshots have no real name)
				name = Stickers.free(n.matches("[0-9a-f-]{36}|[0-9_.-]+") ? "sticker" : n);
			}
			if (client != null && client.currentScreen == this) clearAndInit();
		});
	}

	@Override
	protected void init() {
		super.init();
		bs = Math.min(142, ph - 72);
		bx = px + 10; by = py + 36;
		int rx = bx + bs + 10, rw = px + pw - 10 - rx, y = py + 36;
		button(rx, y, rw, "Picture from my PC...", () -> FilePick.picture("Pick a picture", this::load));
		button(rx, y + 23, rw, "My last screenshot", this::lastShot);
		addDrawableChild(new DeflinkScreen.Slider(rx, y + 48, rw, 0, 1, cut, v -> v < 0.01 ? "Keep the background" : "Cut the background: " + Math.round(v * 100) + "%", v -> { cut = v < 0.01 ? 0 : (float) v; changed = true; }));
		TextFieldWidget f = new DField(textRenderer, rx, y + 84, rw, 18, Text.literal("Name"));
		f.setMaxLength(Stickers.MAX_NAME);
		f.setText(name);
		f.setPlaceholder(Text.literal("Name"));
		f.setChangedListener(t -> name = t);
		addDrawableChild(f);
		int hw = (pw - 24) / 2;
		button(px + 10, py + ph - 27, hw, "Cancel", this::close);
		button(px + 14 + hw, py + ph - 27, hw, "Add for the team", this::save).active = src != null;
	}

	private void lastShot() {
		Path d = client.runDirectory.toPath().resolve("screenshots");
		try (var l = Files.list(d)) {
			Path f = l.filter(p -> p.toString().endsWith(".png")).max(java.util.Comparator.comparingLong(p -> p.toFile().lastModified())).orElse(null);
			if (f != null) { load(f); return; }
		} catch (Exception ignored) {}
		status = "You have no screenshots yet (F2 makes one)";
	}

	private void save() {
		if (out == null) return;
		String n = Stickers.clean(name);
		if (n.isEmpty()) { status = "Give it a name (letters and numbers)"; return; }
		if (Stickers.byName(n) != null) { status = "There's a sticker called " + n + " already"; return; }
		if (!TeamClient.get().isOnline()) { status = "Not connected to your team"; return; }
		if (Stickers.add(n, out) == null) { status = "Couldn't make it"; return; }
		TeamStore.get().notice("Sticker added. Write :" + n + ": to use it in a message");
		close();
	}

	@Override
	public void onFilesDropped(List<Path> paths) { if (!paths.isEmpty()) load(paths.get(0)); }

	private boolean onBox(double x, double y) { return x >= bx && x < bx + bs && y >= by && y < by + bs; }

	@Override
	public boolean mouseClicked(Click c, boolean twice) {
		if (super.mouseClicked(c, twice)) return true;
		if (src != null && c.button() == 0 && onBox(c.x(), c.y())) { dragging = true; return true; }
		return false;
	}

	@Override
	public boolean mouseDragged(Click c, double dx, double dy) {
		if (!dragging) return super.mouseDragged(c, dx, dy);
		sx -= dx * side / bs; sy -= dy * side / bs;
		keep();
		return true;
	}

	@Override
	public boolean mouseReleased(Click c) { dragging = false; return super.mouseReleased(c); }

	@Override
	public boolean mouseScrolled(double mx, double my, double h, double v) {
		if (src == null || !onBox(mx, my)) return super.mouseScrolled(mx, my, h, v);
		double big = Math.max(sw, sh), n = Math.max(Math.min(16, big), Math.min(big, side * Math.pow(0.88, v)));
		// what's under the mouse stays there
		double fx = (mx - bx) / bs, fy = (my - by) / bs;
		sx += (side - n) * fx; sy += (side - n) * fy;
		side = n;
		keep();
		return true;
	}

	/** Not further out than the picture's middle. */
	private void keep() {
		sx = Math.max(Math.min(0, sw - side), Math.min(Math.max(0, sw - side), sx));
		sy = Math.max(Math.min(0, sh - side), Math.min(Math.max(0, sh - side), sy));
		changed = true;
	}

	private void rebuild() {
		changed = false;
		out = Stickers.cut(Stickers.crop(src, sw, sh, sx, sy, side), N, cut);
		if (tex == null) { tex = new NativeImageBackedTexture(() -> "deflink new sticker", new NativeImage(N, N, false)); client.getTextureManager().registerTexture(TEX, tex); }
		NativeImage im = tex.getImage();
		if (im == null) return;
		for (int i = 0; i < out.length; i++) im.setColorArgb(i % N, i / N, out[i]);
		tex.upload();
	}

	@Override
	public void removed() { if (tex != null) { client.getTextureManager().destroyTexture(TEX); tex = null; changed = src != null; } }

	@Override
	public void render(DrawContext ctx, int mx, int my, float d) {
		super.render(ctx, mx, my, d);
		if (changed && src != null) rebuild();
		ctx.fill(bx - 1, by - 1, bx + bs + 1, by + bs + 1, 0xFF000000);
		for (int j = 0; j * 10 < bs; j++) for (int i = 0; i * 10 < bs; i++) ctx.fill(bx + i * 10, by + j * 10, Math.min(bx + bs, bx + i * 10 + 10), Math.min(by + bs, by + j * 10 + 10), (i + j) % 2 == 0 ? 0xFF2A2C33 : 0xFF34363E);
		int rx = bx + bs + 10, rw = px + pw - 10 - rx;
		ctx.drawText(textRenderer, "Name (for :name: in a message)", rx + 1, py + 109, MUT, false);
		if (tex != null && src != null) {
			ctx.drawTexture(RenderPipelines.GUI_TEXTURED, TEX, bx, by, 0f, 0f, bs, bs, N, N, N, N);
			ctx.drawTexture(RenderPipelines.GUI_TEXTURED, TEX, rx, py + 145, 0f, 0f, 24, 24, N, N, N, N);
			ctx.drawTexture(RenderPipelines.GUI_TEXTURED, TEX, rx + 30, py + 159, 0f, 0f, 10, 10, N, N, N, N);
			if (status.isEmpty()) para(ctx, "Drag to move, scroll to zoom", rx + 46, py + 148, rw - 46, DIM);
		} else {
			ctx.drawCenteredTextWithShadow(textRenderer, "Drop a picture here", bx + bs / 2, by + bs / 2 - 4, MUT);
		}
		if (!status.isEmpty()) para(ctx, status, rx + (src != null ? 46 : 1), py + 146, rw - (src != null ? 46 : 0), WARN);
	}
}
