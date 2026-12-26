package com.dynamicweather;

import com.dynamicweather.WeatherSettings.Fall;

public enum WeatherType
{
	// Follows the weather clock.
	NATURAL("Natural", null),
	CLEAR("Clear", new WeatherSettings(Fall.NONE, 100, Fall.NONE, 0, Fall.NONE, 0, 0, 0, 0, 0, 0, 0, 0, 0, 100, 100)),
	// Rain drops, angle, speed and how hard gusts blow, then for 117 HD: fog depth, ground fog, clouds,
	// how bright and how blue those are at night, sunlight and ambient light. Light weather lets the most of the night
	// sky through, and the heaviest is darkest.
	DRIZZLE("Drizzle", rain(400, 5, 16, 1.5f, 10, 1, 45, 20, 80, 30, 90)),
	RAIN("Rain", rain(1000, 17, 20, 4, 20, 5, 95, 25, 60, 21, 80)),
	DOWNPOUR("Downpour", rain(1500, 8, 22, 4, 30, 6, 98, 21, 50, 17, 80)),
	STORM("Storm", rain(2000, 40, 25, 10, 40, 8, 99, 17, 40, 10, 80)),
	// The same for snowflakes, with how far they sway after their speed.
	LIGHT_SNOW("Light snow", snow(800, 10, 1.3f, 0.8f, 30, 10, 2, 50, 34, 75, 70, 95)),
	SNOW("Snow", snow(2000, 15, 2, 1.8f, 30, 25, 5, 96, 42, 50, 50, 90)),
	HEAVY_SNOW("Heavy snow", snow(2500, 15, 2, 2.2f, 30, 40, 8, 98, 36, 45, 40, 88)),
	BLIZZARD("Blizzard", snow(2500, 50, 3.5f, 5, 45, 60, 10, 99, 30, 35, 30, 85)),
	// Sand, its speed and how hard gusts blow it, then the same for 117 HD, whose desert has a fog depth of up to 50 already.
	DUSTY_WIND("Dusty wind", sand(350, 4.2f, 2, 50, 4, 30, 28, 0, 80, 96)),
	SANDSTORM("Sandstorm", sand(7000, 4.4f, 2, 60, 10, 92, 28, 0, 40, 88)),
	HEAVY_SANDSTORM("Heavy sandstorm", sand(10500, 5, 3, 75, 18, 99, 28, 0, 20, 80)),
	// The same as for snow. 117 HD's Wilderness has a fog depth of 20 to 30 already, and players have to stay easy to see.
	LIGHT_ASH("Light ash", ash(1000, 20, 0.9f, 1.2f, 45, 14, 3, 55, 26, 30, 70, 94)),
	ASHFALL("Ashfall", ash(1500, 25, 1.1f, 2, 45, 32, 7, 95, 24, 25, 40, 88)),
	ASH_STORM("Ash storm", ash(1750, 36, 1.5f, 3.5f, 55, 42, 10, 99, 18, 20, 22, 82)),
	// Uses the player's own settings.
	CUSTOM("Custom", null);

	private final String name;
	final WeatherSettings settings;

	WeatherType(String name, WeatherSettings settings)
	{
		this.name = name;
		this.settings = settings;
	}

	private static WeatherSettings rain(int drops, int angle, int speed, float gust, int fogDepth, int groundFog, int clouds, int night, int nightBlue, int sunlight, int ambientLight)
	{
		return new WeatherSettings(new Fall(drops, angle, speed, gust), 100, Fall.NONE, 0, Fall.NONE, 0, 0, 0, 0, fogDepth, groundFog, clouds, night, nightBlue, sunlight, ambientLight);
	}

	private static WeatherSettings snow(int flakes, int angle, float speed, float gust, int sway, int fogDepth, int groundFog, int clouds, int night, int nightBlue, int sunlight, int ambientLight)
	{
		return new WeatherSettings(Fall.NONE, 100, new Fall(flakes, angle, speed, gust), sway, Fall.NONE, 0, 0, 0, 0, fogDepth, groundFog, clouds, night, nightBlue, sunlight, ambientLight);
	}

	private static WeatherSettings ash(int flakes, int angle, float speed, float gust, int sway, int fogDepth, int groundFog, int clouds, int night, int nightBlue, int sunlight, int ambientLight)
	{
		return new WeatherSettings(Fall.NONE, 100, Fall.NONE, 0, new Fall(flakes, angle, speed, gust), sway, 0, 0, 0, fogDepth, groundFog, clouds, night, nightBlue, sunlight, ambientLight);
	}

	private static WeatherSettings sand(int sand, float speed, float gust, int fogDepth, int groundFog, int clouds, int night, int nightBlue, int sunlight, int ambientLight)
	{
		return new WeatherSettings(Fall.NONE, 100, Fall.NONE, 0, Fall.NONE, 0, sand, speed, gust, fogDepth, groundFog, clouds, night, nightBlue, sunlight, ambientLight);
	}

	@Override
	public String toString()
	{
		return name;
	}
}
