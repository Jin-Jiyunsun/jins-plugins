package com.dynamicweather;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

// Somewhere with weather of its own: a region, the cold parts of one, one in winter, or an island. There's one of each, so they can
// be compared with ==.
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
class Place
{
	// Caves and the like, which have no weather.
	static final Place NONE = new Place(null, null, false, false);
	private static final Place[][] ALL = new Place[Region.values().length][];
	private static final Place[] ISLANDS = new Place[Island.values().length];

	static
	{
		for (Region region : Region.values())
		{
			ALL[region.ordinal()] = new Place[]{
				new Place(region, null, false, false), new Place(region, null, true, false), new Place(region, null, true, true)};
		}
		for (Island island : Island.values())
		{
			ISLANDS[island.ordinal()] = new Place(null, island, island.isCold(), false);
		}
	}

	// One of these is null, or both for none.
	final Region region;
	final Island island;
	final boolean cold;
	// Where 117 HD's winter theme turned the ground white.
	final boolean winter;

	static Place of(Region region, boolean cold)
	{
		return ALL[region.ordinal()][cold ? 1 : 0];
	}

	static Place inWinter(Region region)
	{
		return ALL[region.ordinal()][2];
	}

	static Place of(Island island)
	{
		return ISLANDS[island.ordinal()];
	}

	boolean isDesert()
	{
		return region == Region.DESERT;
	}

	// Whether ash falls there instead of rain.
	boolean isAshy()
	{
		return region == Region.WILDERNESS && !cold;
	}

	// The weather it has between spells.
	WeatherType usual()
	{
		return island != null ? island.usual : winter ? WeatherType.LIGHT_SNOW : WeatherType.CLEAR;
	}

	@Override
	public String toString()
	{
		return this == NONE ? "none" : island != null ? island.toString() : region + (winter ? " (winter)" : cold ? " (cold)" : "");
	}
}
