package com.immersiveweather;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

// Somewhere with weather of its own: a region, the cold parts of one, or an island. There's one of each, so they can
// be compared with ==.
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
class Place
{
	private static final Place[][] ALL = new Place[Region.values().length][];
	private static final Place[] ISLANDS = new Place[Island.values().length];

	static
	{
		for (Region region : Region.values())
		{
			ALL[region.ordinal()] = new Place[]{new Place(region, null, false), new Place(region, null, true)};
		}
		for (Island island : Island.values())
		{
			ISLANDS[island.ordinal()] = new Place(null, island, true);
		}
	}

	// One of these is null.
	final Region region;
	final Island island;
	final boolean cold;

	static Place of(Region region, boolean cold)
	{
		return ALL[region.ordinal()][cold ? 1 : 0];
	}

	static Place of(Island island)
	{
		return ISLANDS[island.ordinal()];
	}

	boolean isDesert()
	{
		return region == Region.DESERT;
	}

	// The weather it has between spells.
	WeatherType usual()
	{
		return island == null ? WeatherType.CLEAR : island.usual;
	}

	@Override
	public String toString()
	{
		return island != null ? island.toString() : region + (cold ? " (cold)" : "");
	}
}
