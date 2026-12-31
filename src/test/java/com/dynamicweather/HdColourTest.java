package com.dynamicweather;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import java.awt.Color;
import net.runelite.api.JagexColor;
import org.junit.Test;

public class HdColourTest
{
	// 117 HD only draws colours without any saturation as light as they are.
	@Test
	public void plainCornersHaveNoSaturation()
	{
		for (short corner : HdColour.corners(Snow.COLOUR, 0.78f, 0, 2))
		{
			assertEquals(0, JagexColor.unpackSaturation(corner));
			assertEquals(92, JagexColor.unpackLuminance(corner), 1);
		}
	}

	@Test
	public void warmCornersCountDownFromNone()
	{
		for (int tint = 0; tint >= -3; tint--)
		{
			short[] corners = HdColour.corners(Snow.COLOUR, 0.85f, tint, 2);
			int warm = 0;
			for (short corner : corners)
			{
				if (JagexColor.unpackSaturation(corner) == 2)
				{
					assertEquals(7, JagexColor.unpackHue(corner));
					assertTrue(JagexColor.unpackLuminance(corner) <= 61);
					warm++;
				}
			}
			assertEquals(-tint, warm);
			// Shapes seen from behind swap these.
			assertEquals(corners[1], corners[2]);
		}
	}

	@Test
	public void tintedCornersHaveTheColoursOwnTint()
	{
		short[] corners = HdColour.corners(Rain.COLOUR, 0.78f, 1, 2);
		assertEquals(JagexColor.unpackHue(packed(Rain.COLOUR)), JagexColor.unpackHue(corners[0]));
		assertTrue(JagexColor.unpackSaturation(corners[0]) > 0);
		assertEquals(0, JagexColor.unpackSaturation(corners[1]));
	}

	@Test
	public void softeningKeepsTheHue()
	{
		Color sand = new Color(0xE0B679);
		assertEquals(sand, HdColour.soften(sand, 1, 1));
		Color soft = HdColour.soften(sand, 0.5f, 0.6f);
		assertEquals(hue(sand), hue(soft), 0.01f);
		assertEquals(3, JagexColor.unpackSaturation(packed(soft)), 1);
	}

	// 117 HD's light at sunset in a storm, worked out from its sums, turns plain grey red.
	@Test
	public void rainIsGreyAtSunset()
	{
		short corner = HdColour.against(HdClock.Glow.RED, Rain.COLOUR, 0.78f)[0];
		float[] sunset = {0.479f, 0.285f, 0.347f};
		float[] seen = new float[3];
		float saturation = JagexColor.unpackSaturation(corner) / 8f + 0.0625f;
		float light = JagexColor.unpackLuminance(corner) / 128f;
		float brightest = light + saturation * Math.min(light, 1 - light);
		int rgb = Color.HSBtoRGB(JagexColor.unpackHue(corner) / 64f + 0.0078125f, 2 * (1 - light / brightest), brightest);
		for (int i = 0; i < 3; i++)
		{
			seen[i] = (float) Math.pow(Math.pow((rgb >> 16 - 8 * i & 0xFF) / 255f, 2.2) * sunset[i], 1 / 2.2) * 255;
		}
		assertEquals(seen[1], seen[0], 9);
		assertTrue("Not red", seen[0] <= seen[2]);
	}

	private static float hue(Color colour)
	{
		return Color.RGBtoHSB(colour.getRed(), colour.getGreen(), colour.getBlue(), null)[0];
	}

	private static short packed(Color colour)
	{
		return JagexColor.rgbToHSL(colour.getRGB(), 1);
	}

	@Test
	public void nightCloudsTakeOnTheSkysBlue()
	{
		Color fog = new Color(0x8A9099);
		assertEquals(new Color(0x23, 0x24, 0x25), DynamicWeatherPlugin.night(fog, 0.25f, 0));
		Color blue = DynamicWeatherPlugin.night(fog, 0.25f, 1);
		assertEquals(new Color(0x1F, 0x24, 0x32), blue);
		Color some = DynamicWeatherPlugin.night(fog, 0.25f, 0.6f);
		assertTrue(some.getBlue() > 0x25 && some.getBlue() < blue.getBlue());
	}

	@Test
	public void theHeaviestWeatherHasTheDarkestNights()
	{
		assertTrue(night(WeatherType.STORM) < night(WeatherType.DOWNPOUR));
		assertTrue(night(WeatherType.DOWNPOUR) < night(WeatherType.RAIN));
		assertTrue(night(WeatherType.BLIZZARD) < night(WeatherType.HEAVY_SNOW));
		assertTrue(night(WeatherType.HEAVY_SNOW) < night(WeatherType.SNOW));
	}

	@Test
	public void cloudsKeepTheirNightColourAsTheyClear()
	{
		WeatherSettings storm = WeatherType.STORM.settings;
		WeatherSettings clear = WeatherType.CLEAR.settings;
		assertEquals(storm.night, clear.calmBeside(storm).night, 0);
		assertEquals(storm.nightBlue, clear.calmBeside(storm).nightBlue, 0);
		assertEquals(storm.night, WeatherSettings.mix(storm.calmBeside(clear), clear.calmBeside(storm), 0.5f).night, 0);
	}

	private static float night(WeatherType type)
	{
		return type.settings.night;
	}
}
