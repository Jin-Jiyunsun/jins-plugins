package com.dynamicweather;

import java.awt.Color;
import net.runelite.api.JagexColor;

// What to draw a colour in so that it looks right with 117 HD, which strengthens any tint, draws tinted colours no
// lighter than about half, and lights its nights in blue.
class HdColour
{
	// How warm the warm corners are, in the game's steps of saturation.
	static final int WARMTH = 2;
	private static final int WARM_HUE = 7;
	// Against the orange light around sunset, and the purple before sunrise.
	private static final int COOL_HUE = 34;
	private static final int TWILIGHT_HUE = 10;
	// The lightest it draws a slightly tinted colour, of 127.
	private static final int LIGHTEST_TINT = 61;

	// For greys: the packed colours of a triangle's corners, which 117 HD blends across it, so mixing them gives shades it
	// has none of. The tint is how many corners aren't plain: above 0 they have the colour's own tint, which 117 HD makes
	// strong, and below 0 they're warm, against its blue light.
	static short[] corners(Color colour, float brightness, int tint, int warmth)
	{
		int light = light(colour, brightness);
		short plain = JagexColor.packHSL(0, 0, light);
		short own = JagexColor.rgbToHSL(colour.getRGB(), 1);
		short tinted = tint > 0
			? JagexColor.packHSL(JagexColor.unpackHue(own), JagexColor.unpackSaturation(own), Math.min(LIGHTEST_TINT, light))
			: JagexColor.packHSL(WARM_HUE, warmth, Math.min(LIGHTEST_TINT, light));
		// The odd one out goes first, as shapes swap their other two corners when seen from behind.
		int count = Math.abs(tint);
		short most = count >= 2 ? tinted : plain;
		return new short[]{count == 1 || count == 3 ? tinted : plain, most, most};
	}

	// A grey that looks plain in the light of a low sun. 117 HD tints even colours without saturation slightly by their hue.
	static short[] against(HdClock.Glow glow, Color colour, float brightness)
	{
		int light = light(colour, brightness);
		int hue = glow == HdClock.Glow.TWILIGHT ? TWILIGHT_HUE : COOL_HUE;
		int saturation = glow == HdClock.Glow.RED && light <= LIGHTEST_TINT ? 1 : 0;
		short packed = JagexColor.packHSL(hue, saturation, light);
		return new short[]{packed, packed, packed};
	}

	private static int light(Color colour, float brightness)
	{
		return Math.min(127, Math.round((0.3f * colour.getRed() + 0.59f * colour.getGreen() + 0.11f * colour.getBlue()) * brightness / 2));
	}

	// The same colour in every corner.
	static short[] even(Color colour)
	{
		short packed = JagexColor.rgbToHSL(colour.getRGB(), 1);
		return new short[]{packed, packed, packed};
	}

	// For colours: these shares of its saturation and lightness.
	static Color soften(Color colour, float saturation, float lightness)
	{
		float[] hsb = Color.RGBtoHSB(colour.getRed(), colour.getGreen(), colour.getBlue(), null);
		float light = hsb[2] * (1 - hsb[1] / 2);
		float room = Math.min(light, 1 - light);
		return of(hsb[0], Math.min(1, (room == 0 ? 0 : (hsb[2] - light) / room) * saturation), Math.min(1, light * lightness));
	}

	private static Color of(float hue, float saturation, float light)
	{
		float brightest = light + saturation * Math.min(light, 1 - light);
		return Color.getHSBColor(hue, brightest == 0 ? 0 : 2 * (1 - light / brightest), brightest);
	}
}
