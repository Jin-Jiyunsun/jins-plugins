package com.immersiveweather;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public enum RainType
{
	// Drops, angle, fall speed, splashes, then 117 HD's fog depth, ground fog, sunlight and ambient light.
	CLEAR("Clear", new RainSettings(0, 5, 16, 100, 0, 0, 100, 100)),
	DRIZZLE("Drizzle", new RainSettings(400, 5, 16, 100, 10, 1, 30, 90)),
	RAIN("Rain", new RainSettings(1000, 17, 20, 100, 20, 5, 21, 80)),
	DOWNPOUR("Downpour", new RainSettings(1500, 8, 22, 100, 30, 6, 17, 80)),
	STORM("Storm", new RainSettings(2000, 40, 25, 100, 40, 8, 10, 80)),
	// Uses the player's own settings.
	CUSTOM("Custom", null);

	private final String name;
	final RainSettings settings;

	@Override
	public String toString()
	{
		return name;
	}
}
