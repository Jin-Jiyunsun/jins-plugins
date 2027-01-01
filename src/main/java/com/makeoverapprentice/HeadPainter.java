package com.makeoverapprentice;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.Arrays;
import net.runelite.api.Model;
import net.runelite.api.TextureProvider;

/**
 * Draws a lit model by how near each pixel is, so it's right from every side. The game goes by set priorities, which
 * paint a hat over the hair in front of it. They only count here for what's about as near.
 */
class HeadPainter
{
	private static final int FLAT = -1;
	private static final int LIGHTNESS = 127;
	private static final int OPAQUE = 255;
	// How many priorities count.
	private static final int LAYERS = 5;

	private final int width;
	private final int height;
	// Those of the picture being drawn.
	private int[] pixels;
	// One over the distance of each pixel.
	private final float[] near;
	// The game's colours as RGB by hue and saturation, then lightness, filled in as they're needed.
	private final int[][] palette = new int[1 << 9][];
	private double brightness;

	HeadPainter(int width, int height)
	{
		this.width = width;
		this.height = height;
		near = new float[width * height];
	}

	/**
	 * @param at each point's place in the picture, and its distance
	 * @param priority the one that most of the head has
	 * @param nearer how much nearer each priority above that counts as
	 */
	BufferedImage paint(Model model, float[][] at, int priority, float nearer, TextureProvider textures)
	{
		if (textures.getBrightness() != brightness)
		{
			brightness = textures.getBrightness();
			Arrays.fill(palette, null);
		}
		BufferedImage picture = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB_PRE);
		pixels = ((DataBufferInt) picture.getRaster().getDataBuffer()).getData();
		Arrays.fill(near, 0);
		int[][] corners = Meshes.corners(model);
		int[][] colours = Meshes.colours(model);
		byte[] priorities = model.getFaceRenderPriorities();
		byte[] alphas = model.getFaceTransparencies();
		short[] textured = model.getFaceTextures();
		float[][] triangle = new float[3][3];
		float[] shades = new float[3];
		// See-through faces go over the rest.
		for (boolean clear : new boolean[]{false, true})
		{
			for (int face = 0; face < model.getFaceCount(); face++)
			{
				int alpha = alphas == null ? 0 : alphas[face] & OPAQUE;
				if (colours[2][face] == Meshes.HIDDEN || alpha > 0 != clear)
				{
					continue;
				}
				int layer = priorities == null ? 0 : Math.max(-LAYERS, Math.min(LAYERS, priorities[face] - priority));
				for (int corner = 0; corner < 3; corner++)
				{
					int point = corners[corner][face];
					triangle[0][corner] = at[0][point];
					triangle[1][corner] = at[1][point];
					triangle[2][corner] = 1 / (at[2][point] - layer * nearer);
					shades[corner] = colours[colours[2][face] == FLAT ? 0 : corner][face] & LIGHTNESS;
				}
				// Textured faces only have a lightness.
				int colour = textured == null || textured[face] == -1 ? colours[0][face] : textures.getDefaultColor(textured[face]);
				fill(triangle, shades, colour & 0xFF80, OPAQUE - alpha);
			}
		}
		return picture;
	}

	/** Fills a triangle that faces the camera, except where something is nearer. */
	private void fill(float[][] triangle, float[] shades, int colour, int alpha)
	{
		float[] x = triangle[0];
		float[] y = triangle[1];
		float[] z = triangle[2];
		float area = (x[0] - x[1]) * (y[2] - y[1]) - (y[0] - y[1]) * (x[2] - x[1]);
		if (area <= 0)
		{
			return;
		}
		// How the nearness and shade change to the side and down.
		float nearSide = side(z, y, area);
		float nearDown = -side(z, x, area);
		float shadeSide = side(shades, y, area);
		float shadeDown = -side(shades, x, area);
		float[] ends = new float[2];
		int last = Math.min(height, (int) Math.ceil(Math.max(y[0], Math.max(y[1], y[2]))));
		for (int row = Math.max(0, (int) Math.floor(Math.min(y[0], Math.min(y[1], y[2])))); row < last; row++)
		{
			Meshes.cross(x, y, row + 0.5f, ends);
			// The pixels with their middle inside.
			int from = (int) Math.max(0, Math.ceil(ends[0] - 0.5f));
			int to = (int) Math.min(width, Math.ceil(ends[1] - 0.5f));
			for (int column = from; column < to; column++)
			{
				float right = column + 0.5f - x[0];
				float down = row + 0.5f - y[0];
				float nearness = z[0] + right * nearSide + down * nearDown;
				int pixel = row * width + column;
				if (nearness < near[pixel])
				{
					continue;
				}
				int shade = Math.max(0, Math.min(LIGHTNESS, (int) (shades[0] + right * shadeSide + down * shadeDown)));
				int rgb = rgb(colour | shade);
				if (alpha == OPAQUE)
				{
					near[pixel] = nearness;
					pixels[pixel] = rgb;
				}
				else
				{
					pixels[pixel] = mix(rgb, pixels[pixel], alpha);
				}
			}
		}
	}

	/** How much a value at a triangle's corners changes along one axis, by their places along the other. */
	private static float side(float[] value, float[] other, float area)
	{
		return ((value[0] - value[1]) * (other[2] - other[1]) - (other[0] - other[1]) * (value[2] - value[1])) / area;
	}

	/** A game colour as the game draws it, by the brightness in its settings. */
	static int rgb(int colour, double brightness)
	{
		float[] parts = ColourSettings.shown(colour).getRGBColorComponents(null);
		for (int i = 0; i < parts.length; i++)
		{
			parts[i] = (float) Math.pow(parts[i], brightness);
		}
		return new Color(parts[0], parts[1], parts[2]).getRGB();
	}

	private static int mix(int over, int under, int alpha)
	{
		int mixed = 0;
		for (int shift = 0; shift < Integer.SIZE; shift += 8)
		{
			mixed |= ((over >> shift & 0xFF) * alpha + (under >> shift & 0xFF) * (OPAQUE - alpha)) / OPAQUE << shift;
		}
		return mixed;
	}

	private int rgb(int colour)
	{
		int[] shades = palette[colour >> 7];
		if (shades == null)
		{
			shades = new int[LIGHTNESS + 1];
			palette[colour >> 7] = shades;
		}
		int shade = colour & LIGHTNESS;
		if (shades[shade] == 0)
		{
			shades[shade] = rgb(colour, brightness);
		}
		return shades[shade];
	}
}
