package dev.luca.deflink.chunk;

import dev.luca.deflink.DeflinkClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import dev.luca.deflink.ui.DButton;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

/** Look at a teammate's chunk in 3D: drag to turn, scroll to zoom. */
public class ChunkViewScreen extends Screen {
	private static final Identifier TEX = Identifier.of(DeflinkClient.MOD_ID, "chunkview/main");
	private final Screen parent;
	private final ChunkView view;
	private final String title;
	private float yaw = 35, pitch = -32, zoom = 1f;
	private boolean dirty = true, dragging;
	private NativeImageBackedTexture texture;
	private int texW, texH;

	public ChunkViewScreen(Screen parent, ChunkShare.Grid grid, String title) {
		super(Text.literal("Chunk"));
		this.parent = parent;
		this.view = new ChunkView(grid);
		this.title = title;
	}

	@Override public boolean shouldPause() { return false; }

	@Override
	protected void init() {
		addDrawableChild(DButton.make(Text.literal("Close"), b -> close()).dimensions(width - 64, 6, 58, 18).build());
		addDrawableChild(DButton.make(Text.literal("Top"), b -> { pitch = -89; dirty = true; }).dimensions(width - 128, 6, 60, 18).build());
		addDrawableChild(DButton.make(Text.literal("Reset"), b -> { yaw = 35; pitch = -32; zoom = 1; dirty = true; }).dimensions(width - 192, 6, 60, 18).build());
		dirty = true;
	}

	@Override
	public void close() {
		if (client != null) client.setScreen(parent);
	}

	@Override
	public void removed() {
		if (client != null) client.getTextureManager().destroyTexture(TEX);
		texture = null;
	}

	@Override
	public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
		ctx.fill(0, 0, width, height, 0xFF101114);
	}

	@Override
	public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
		super.render(ctx, mouseX, mouseY, delta);
		int top = 30, w = width - 16, h = height - top - 22;
		double gs = client.getWindow().getScaleFactor();
		int pw = (int) (w * gs), ph = (int) (h * gs);
		if (dirty || texture == null || pw != texW || ph != texH) {
			dirty = false;
			int[] px = view.render(pw, ph, yaw, pitch, zoom, 0xFF1A1C22);
			NativeImage img = new NativeImage(pw, ph, false);
			for (int y = 0; y < ph; y++) for (int x = 0; x < pw; x++) img.setColorArgb(x, y, px[y * pw + x]);
			if (texture == null || pw != texW || ph != texH) {
				texture = new NativeImageBackedTexture(() -> "deflink chunk view", img);
				client.getTextureManager().registerTexture(TEX, texture);
				texW = pw;
				texH = ph;
			} else {
				NativeImage old = texture.getImage();
				texture.setImage(img);
				texture.upload();
				if (old != null && old != img) old.close();
			}
		}
		var m = ctx.getMatrices();
		m.pushMatrix();
		m.translate(8, top);
		m.scale((float) (1 / gs), (float) (1 / gs));
		ctx.drawTexture(RenderPipelines.GUI_TEXTURED, TEX, 0, 0, 0f, 0f, texW, texH, texW, texH);
		m.popMatrix();
		ctx.drawText(textRenderer, title, 8, 11, dev.luca.deflink.ui.Theme.ACC, true);
		ctx.drawCenteredTextWithShadow(textRenderer, "Drag to turn  ·  scroll to zoom  ·  orange = where they stood", width / 2, height - 14, 0xFF8A8C92);
	}

	@Override
	public boolean mouseClicked(Click click, boolean doubled) {
		if (super.mouseClicked(click, doubled)) return true;
		dragging = click.y() > 28;
		return dragging;
	}

	@Override
	public boolean mouseDragged(Click click, double dx, double dy) {
		if (!dragging) return super.mouseDragged(click, dx, dy);
		yaw += (float) dx * 0.8f;
		pitch = Math.max(-89, Math.min(10, pitch - (float) dy * 0.8f));
		dirty = true;
		return true;
	}

	@Override
	public boolean mouseReleased(Click click) {
		dragging = false;
		return super.mouseReleased(click);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double h, double v) {
		zoom = Math.max(0.4f, Math.min(5f, zoom * (v > 0 ? 1.15f : 1 / 1.15f)));
		dirty = true;
		return true;
	}
}
