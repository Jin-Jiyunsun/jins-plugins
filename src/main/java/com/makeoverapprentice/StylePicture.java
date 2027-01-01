package com.makeoverapprentice;

import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.TexturePaint;
import java.awt.image.BufferedImage;
import java.util.function.Supplier;
import javax.swing.Icon;
import net.runelite.client.util.ImageUtil;

/**
 * A style's picture in the panel, in the player's colours. Its file has a layer for each part, below each other: how
 * much of a pixel is that part, as its opacity, and the light on it. What always looks the same has its colour instead,
 * and so do parts that can keep the style's own. The first row of pixels says which layer is which.
 */
class StylePicture implements Icon
{
	private static final int SIZE = 64;
	private static final int PIXELS = SIZE * SIZE;
	private static final int PARTS = PictureColours.Part.values().length;
	// The layers' numbers: what never changes, what's drawn over all others, the light on each part and its own colours.
	private static final int OVER = 1;
	private static final int LIGHT = 2;
	private static final int OWN = LIGHT + PARTS;
	private static final int OPAQUE = 255;
	// Its colours are being dragged if it's drawn again within this many milliseconds, this many times.
	private static final int SOON = 1000;
	private static final int DRAGGED = 2;

	private final String file;
	private final Supplier<PictureColours> wanted;
	// The file's pixels, only kept while its colours are being dragged.
	private int[] layers;
	private long drawnAt;
	private int soon;
	private PictureColours drawn;
	private BufferedImage image;

	StylePicture(String file, Supplier<PictureColours> wanted)
	{
		this.file = file;
		this.wanted = wanted;
	}

	/** Frees its memory until it's drawn again. */
	void forget()
	{
		layers = null;
		drawn = null;
		image = null;
	}

	@Override
	public void paintIcon(Component on, Graphics graphics, int x, int y)
	{
		PictureColours colours = wanted.get();
		if (drawn != colours)
		{
			drawn = colours;
			draw(colours);
			long now = System.currentTimeMillis();
			soon = now - drawnAt < SOON ? soon + 1 : 0;
			drawnAt = now;
			layers = soon < DRAGGED ? null : layers;
		}
		graphics.drawImage(image, x, y, null);
	}

	private void draw(PictureColours colours)
	{
		if (layers == null)
		{
			BufferedImage read = ImageUtil.loadImageResource(StylePicture.class, file);
			layers = read.getRGB(0, 0, SIZE, read.getHeight(), null, 0, SIZE);
		}
		// How much of each pixel is filled, and its red, green and blue times that.
		int[] filled = new int[PIXELS];
		int[] red = new int[PIXELS];
		int[] green = new int[PIXELS];
		int[] blue = new int[PIXELS];
		int over = -1;
		for (int layer = 0; SIZE + layer * PIXELS < layers.length; layer++)
		{
			int number = layers[layer] & OPAQUE;
			int from = SIZE + layer * PIXELS;
			if (number == OVER)
			{
				over = from;
				continue;
			}
			boolean light = number >= LIGHT && number < OWN;
			int[] shades = number < LIGHT ? null : colours.of((number - LIGHT) % PARTS);
			if (number >= LIGHT && light == (shades == null))
			{
				continue;
			}
			for (int pixel = 0; pixel < PIXELS; pixel++)
			{
				int value = layers[from + pixel];
				int much = value >>> 24;
				if (much > 0)
				{
					int rgb = light ? shades[value & OPAQUE] : value;
					filled[pixel] += much;
					red[pixel] += much * (rgb >> 16 & OPAQUE);
					green[pixel] += much * (rgb >> 8 & OPAQUE);
					blue[pixel] += much * (rgb & OPAQUE);
				}
			}
		}
		int[] pixels = new int[PIXELS];
		for (int pixel = 0; pixel < PIXELS; pixel++)
		{
			int top = over == -1 ? 0 : layers[over + pixel];
			int much = top >>> 24;
			int left = OPAQUE - much;
			int all = much * OPAQUE + filled[pixel] * left;
			if (all > 0)
			{
				pixels[pixel] = Math.min(OPAQUE, all / OPAQUE) << 24
					| (red[pixel] * left + (top >> 16 & OPAQUE) * much * OPAQUE) / all << 16
					| (green[pixel] * left + (top >> 8 & OPAQUE) * much * OPAQUE) / all << 8
					| (blue[pixel] * left + (top & OPAQUE) * much * OPAQUE) / all;
			}
		}
		BufferedImage square = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
		square.setRGB(0, 0, SIZE, SIZE, pixels, 0, SIZE);
		image = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
		Graphics2D graphics = image.createGraphics();
		Rounded.fill(graphics, new TexturePaint(square, new Rectangle(SIZE, SIZE)), 0, 0, SIZE, SIZE, Rounded.CORNER);
		graphics.dispose();
	}

	@Override
	public int getIconWidth()
	{
		return SIZE;
	}

	@Override
	public int getIconHeight()
	{
		return SIZE;
	}
}
