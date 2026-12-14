package com.immersiveweather;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

// Somewhere with weather of its own: a region, or the cold parts of one. There's one of each, so they can be
// compared with ==.
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
class Place
{
	private static final Place[][] ALL = new Place[Region.values().length][];

	static
	{
		for (Region region : Region.values())
		{
			ALL[region.ordinal()] = new Place[]{new Place(region, false), new Place(region, true)};
		}
	}

	final Region region;
	final boolean cold;

	static Place of(Region region, boolean cold)
	{
		return ALL[region.ordinal()][cold ? 1 : 0];
	}

	@Override
	public String toString()
	{
		return region + (cold ? " (cold)" : "");
	}
}
