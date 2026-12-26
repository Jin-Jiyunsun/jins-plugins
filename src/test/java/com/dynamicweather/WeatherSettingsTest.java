package com.dynamicweather;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class WeatherSettingsTest
{
	private static WeatherSettings between(WeatherType from, WeatherType to, float t)
	{
		return WeatherSettings.mix(from.settings.calmBeside(to.settings), to.settings.calmBeside(from.settings), t);
	}

	@Test
	public void rainCalmsDownAsItClears()
	{
		WeatherSettings.Fall half = between(WeatherType.STORM, WeatherType.CLEAR, 0.5f).rain;
		assertEquals(1000, half.drops, 0.01);
		assertEquals(22.5, half.angle, 0.01);
		assertEquals(20.5, half.speed, 0.01);
		assertEquals(5, between(WeatherType.STORM, WeatherType.CLEAR, 1).rain.angle, 0.01);
	}

	@Test
	public void rainBuildsUpAsItStarts()
	{
		WeatherSettings.Fall start = between(WeatherType.CLEAR, WeatherType.STORM, 0).rain;
		assertEquals(5, start.angle, 0.01);
		assertEquals(16, start.speed, 0.01);
	}

	@Test
	public void drizzleOnlyThinsOut()
	{
		WeatherSettings.Fall half = between(WeatherType.DRIZZLE, WeatherType.CLEAR, 0.5f).rain;
		assertEquals(5, half.angle, 0.01);
		assertEquals(16, half.speed, 0.01);
	}

	@Test
	public void snowAndSandCalmDownToo()
	{
		assertEquals(1.3, between(WeatherType.BLIZZARD, WeatherType.CLEAR, 1).snow.speed, 0.01);
		assertEquals(WeatherType.DUSTY_WIND.settings.sandSpeed, between(WeatherType.HEAVY_SANDSTORM, WeatherType.CLEAR, 1).sandSpeed, 0.01);
	}

	@Test
	public void customWeatherIsLitLikeWhatItsMadeOf()
	{
		WeatherSettings custom = WeatherSettings.custom(new DynamicWeatherConfig()
		{
			@Override
			public int rainDrops()
			{
				return 0;
			}

			@Override
			public int snowflakes()
			{
				return 1000;
			}

			@Override
			public int skyTintStrength()
			{
				return 100;
			}
		});
		assertEquals(WeatherType.SNOW.settings.sunlight, custom.sunlight, 0.01f);
		assertEquals(SkyTint.FULL_DEPTH, custom.fogDepth, 0.01f);
	}

	@Test
	public void slowSnowTakesLongerToComeDownThanRain()
	{
		WeatherSettings clear = WeatherType.CLEAR.settings;
		WeatherSettings light = WeatherType.LIGHT_SNOW.settings;
		WeatherSettings storm = WeatherType.STORM.settings;
		assertEquals(12, WeatherSettings.fallSeconds(clear.calmBeside(light), light.calmBeside(clear)), 0.1f);
		float rain = WeatherSettings.fallSeconds(clear.calmBeside(storm), storm.calmBeside(clear));
		assertTrue(rain > 0.9f && rain < 1.6f);
		assertEquals(0, WeatherSettings.fallSeconds(clear, clear), 0);
	}
}
