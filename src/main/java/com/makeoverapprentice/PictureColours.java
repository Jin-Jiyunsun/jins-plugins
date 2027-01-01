package com.makeoverapprentice;

import java.util.Arrays;
import net.runelite.api.JagexColor;

/** The colours for the panel's pictures, as what each part looks like in every light. */
class PictureColours
{
	/** What can have another colour, in the order of the numbers in the pictures' files. */
	enum Part
	{
		SKIN, STUBBLE, HAIR, HAIR_SHADE, BANDS, DECORATIONS, DYED, GLASSES, EARRING, PIPE, EYES
	}

	/** The steps of light in the files, and the one that shows a colour as it is. */
	private static final int LIGHTS = 256;
	private static final int FULL_LIGHT = 128;
	// The lightness the game keeps shaded colours within.
	private static final int DARKEST = 2;
	private static final int LIGHTEST = 126;
	// The game's brightness setting that the pictures are made in.
	static final double BRIGHTNESS = 0.7;

	private final int[] colours;
	private final int[][] shades;

	/** @param colours the game's colour for each part, or -1 for the style's own */
	PictureColours(int[] colours)
	{
		this.colours = colours;
		shades = Arrays.stream(colours).mapToObj(PictureColours::shades).toArray(int[][]::new);
	}

	boolean isFor(int[] others)
	{
		return Arrays.equals(colours, others);
	}

	/** The RGB of a part by its light, or null for the style's own. */
	int[] of(int part)
	{
		return shades[part];
	}

	private static int[] shades(int colour)
	{
		if (colour == -1)
		{
			return null;
		}
		short packed = (short) colour;
		int[] shades = new int[LIGHTS];
		for (int light = 0; light < LIGHTS; light++)
		{
			int lightness = Math.max(DARKEST, Math.min(LIGHTEST, JagexColor.unpackLuminance(packed) * light / FULL_LIGHT));
			shades[light] = HeadPainter.rgb(JagexColor.packHSL(JagexColor.unpackHue(packed), JagexColor.unpackSaturation(packed), lightness) & 0xFFFF,
				BRIGHTNESS);
		}
		return shades;
	}
}
