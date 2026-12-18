package com.immersiveweather;

import static com.immersiveweather.WeatherType.*;
import java.util.Arrays;

// Islands with weather of their own instead of their region's: one type that's always there, and spells of stronger ones.
enum Island
{
	WATERBIRTH(SNOW, WeatherClock.SOMETIMES, WeatherClock.JUST_BLIZZARD, new int[]{2494, 3706, 2564, 3777}),
	// With Pirates' Cove, as they're next to each other.
	LUNAR_ISLE(LIGHT_SNOW, WeatherClock.OFTEN, WeatherClock.SNOW_OR_BLIZZARD, new int[]{2046, 3836, 2180, 3972}, new int[]{2168, 3774, 2246, 3846}),
	UNGAEL(SNOW, new int[]{2235, 4028, 2305, 4100}),
	GRIMSTONE(SNOW, WeatherClock.SOMETIMES, WeatherClock.JUST_BLIZZARD, new int[]{2876, 4028, 2947, 4104}),
	THE_GRAVEYARD(LIGHT_SNOW, WeatherClock.OFTEN, WeatherClock.SNOW_OR_BLIZZARD, new int[]{2738, 3961, 2826, 4043}),
	ICEBERG(LIGHT_SNOW, WeatherClock.OFTEN, WeatherClock.SNOW_OR_BLIZZARD, new int[]{2612, 3964, 2692, 4108}),
	// The snowy ones north of Neitiznot and Jatizso, and the long narrow one furthest north.
	FREMENNIK_ISLES(SNOW, new int[]{2300, 3843, 2430, 3878}),
	FREMENNIK_ISLES_NORTH(BLIZZARD, new int[]{2300, 3879, 2430, 3909}),
	// The arena and the camp. The plugin makes it a blizzard during a round.
	WINTERTODT(LIGHT_SNOW, new int[]{1596, 3904, 1664, 4060});

	final WeatherType usual;
	final WeatherClock.Rhythm rhythm;
	// What a spell of each strength builds up through, or nothing if the weather never changes.
	final WeatherType[][] steps;
	// The west, south, east and north edges, in world coordinates. It's cold all over.
	private final int[][] areas;

	Island(WeatherType usual, WeatherClock.Rhythm rhythm, WeatherType[][] steps, int[]... areas)
	{
		this.usual = usual;
		this.rhythm = rhythm;
		this.steps = steps;
		this.areas = areas;
	}

	// One whose weather never changes by itself.
	Island(WeatherType usual, int[] area)
	{
		this(usual, WeatherClock.SOMETIMES, new WeatherType[][]{{}}, area);
	}

	// The island a place in world coordinates is on, or null, from the given ones.
	static Island at(int x, int y, Island[] islands)
	{
		for (Island island : islands)
		{
			for (int[] area : island.areas)
			{
				if (x >= area[0] && y >= area[1] && x <= area[2] && y <= area[3])
				{
					return island;
				}
			}
		}
		return null;
	}

	// The islands with any part in an area, given by its west, south, east and north edges in world coordinates.
	static Island[] within(int west, int south, int east, int north)
	{
		return Arrays.stream(values())
			.filter(island -> Arrays.stream(island.areas).anyMatch(area ->
				area[0] <= east && area[2] >= west && area[1] <= north && area[3] >= south))
			.toArray(Island[]::new);
	}
}
