package com.immersiveweather;

import static org.junit.Assert.assertEquals;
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
		assertEquals(5, between(WeatherType.HEAVY_SANDSTORM, WeatherType.CLEAR, 1).sandSpeed, 0.01);
	}
}
