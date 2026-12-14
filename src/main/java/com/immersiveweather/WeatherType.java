package com.immersiveweather;

import com.immersiveweather.WeatherSettings.Fall;

public enum WeatherType
{
	CLEAR("Clear", new WeatherSettings(Fall.NONE, 100, Fall.NONE, 0, 0, 0, 100, 100)),
	// Rain drops, angle and speed, then 117 HD's fog depth, ground fog, sunlight and ambient light.
	DRIZZLE("Drizzle", rain(400, 5, 16, 10, 1, 30, 90)),
	RAIN("Rain", rain(1000, 17, 20, 20, 5, 21, 80)),
	DOWNPOUR("Downpour", rain(1500, 8, 22, 30, 6, 17, 80)),
	STORM("Storm", rain(2000, 40, 25, 40, 8, 10, 80)),
	// The same for snowflakes, with how far they sway after their speed.
	LIGHT_SNOW("Light snow", snow(500, 10, 1.3f, 30, 10, 2, 70, 95)),
	SNOW("Snow", snow(1500, 15, 2, 30, 25, 5, 50, 90)),
	HEAVY_SNOW("Heavy snow", snow(2500, 15, 2, 30, 40, 8, 40, 88)),
	BLIZZARD("Blizzard", snow(2500, 50, 3.5f, 45, 60, 10, 30, 85)),
	// Uses the player's own settings.
	CUSTOM("Custom", null);

	private final String name;
	final WeatherSettings settings;

	WeatherType(String name, WeatherSettings settings)
	{
		this.name = name;
		this.settings = settings;
	}

	private static WeatherSettings rain(int drops, int angle, int speed, int fogDepth, int groundFog, int sunlight, int ambientLight)
	{
		return new WeatherSettings(new Fall(drops, angle, speed), 100, Fall.NONE, 0, fogDepth, groundFog, sunlight, ambientLight);
	}

	private static WeatherSettings snow(int flakes, int angle, float speed, int sway, int fogDepth, int groundFog, int sunlight, int ambientLight)
	{
		return new WeatherSettings(Fall.NONE, 100, new Fall(flakes, angle, speed), sway, fogDepth, groundFog, sunlight, ambientLight);
	}

	@Override
	public String toString()
	{
		return name;
	}
}
