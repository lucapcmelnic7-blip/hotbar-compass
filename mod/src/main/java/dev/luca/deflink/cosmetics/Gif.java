package dev.luca.deflink.cosmetics;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.ImageInputStream;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Reads an animated GIF into full frames (GIFs store only the changed parts) and its speed. */
final class Gif {
	private Gif() {}

	/** Returns {List<BufferedImage> frames, Integer msPerFrame}. */
	static Object[] read(Path file, int maxFrames) throws Exception {
		List<BufferedImage> out = new ArrayList<>();
		int delay = 100;
		try (ImageInputStream in = ImageIO.createImageInputStream(file.toFile())) {
			ImageReader r = ImageIO.getImageReadersByFormatName("gif").next();
			r.setInput(in, false);
			int n = r.getNumImages(true);
			int W = r.getWidth(0), H = r.getHeight(0);
			// the GIF's own size, if it says
			try {
				IIOMetadataNode root = (IIOMetadataNode) r.getStreamMetadata().getAsTree("javax_imageio_gif_stream_1.0");
				IIOMetadataNode d = (IIOMetadataNode) root.getElementsByTagName("LogicalScreenDescriptor").item(0);
				if (d != null) { W = Integer.parseInt(d.getAttribute("logicalScreenWidth")); H = Integer.parseInt(d.getAttribute("logicalScreenHeight")); }
			} catch (Exception ignored) {}
			BufferedImage canvas = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
			// too many frames: take every k-th one (and slow down to match)
			int step = Math.max(1, (n + maxFrames - 1) / maxFrames);
			for (int i = 0; i < n; i++) {
				BufferedImage f = r.read(i);
				IIOMetadata meta = r.getImageMetadata(i);
				IIOMetadataNode root = (IIOMetadataNode) meta.getAsTree("javax_imageio_gif_image_1.0");
				int x = 0, y = 0;
				String disposal = "none";
				IIOMetadataNode desc = (IIOMetadataNode) root.getElementsByTagName("ImageDescriptor").item(0);
				if (desc != null) { x = Integer.parseInt(desc.getAttribute("imageLeftPosition")); y = Integer.parseInt(desc.getAttribute("imageTopPosition")); }
				IIOMetadataNode gce = (IIOMetadataNode) root.getElementsByTagName("GraphicControlExtension").item(0);
				if (gce != null) {
					disposal = gce.getAttribute("disposalMethod");
					if (i == 0) delay = Math.max(20, Integer.parseInt(gce.getAttribute("delayTime")) * 10);
				}
				BufferedImage before = disposal.equals("restoreToPrevious") ? copy(canvas) : null;
				Graphics2D g = canvas.createGraphics();
				g.drawImage(f, x, y, null);
				g.dispose();
				if (i % step == 0) out.add(copy(canvas));
				if (disposal.equals("restoreToBackgroundColor")) {
					Graphics2D c = canvas.createGraphics();
					c.setComposite(java.awt.AlphaComposite.Clear);
					c.fillRect(x, y, f.getWidth(), f.getHeight());
					c.dispose();
				} else if (before != null) canvas = before;
				if (out.size() >= maxFrames) break;
			}
			r.dispose();
			return new Object[]{out, delay * step};
		}
	}

	private static BufferedImage copy(BufferedImage b) {
		BufferedImage c = new BufferedImage(b.getWidth(), b.getHeight(), BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = c.createGraphics();
		g.drawImage(b, 0, 0, null);
		g.dispose();
		return c;
	}
}
