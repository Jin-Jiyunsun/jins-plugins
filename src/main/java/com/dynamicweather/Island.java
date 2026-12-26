package com.dynamicweather;

import static com.dynamicweather.WeatherType.*;
import java.util.Arrays;

// Islands and stretches of sea with weather of their own instead of their region's: one type that's always there, and spells of stronger ones.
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
	WINTERTODT(LIGHT_SNOW, new int[]{1596, 3904, 1664, 4060}),
	// The island, its boats and 10 tiles of the water around it. Before the sea it's in, as the first one counts.
	TEMPOROSS_COVE(STORM, new int[]{3001, 2828, 3071, 2872}, new int[]{3007, 2818, 3065, 2882}, new int[]{3014, 2810, 3056, 2888}),
	// The last three reach over the docks and the shore of the Ruins of Unkah.
	STORM_TEMPOR(RAIN, new int[]{2947, 2792, 3128, 2886}, new int[]{2961, 2777, 3118, 2892}, new int[]{2976, 2768, 3105, 2924},
		new int[]{2994, 2760, 3095, 2930}, new int[]{3018, 2754, 3068, 2930}, new int[]{2972, 2893, 3124, 2906},
		new int[]{3129, 2806, 3158, 2866}, new int[]{3129, 2812, 3163, 2860}, new int[]{3129, 2819, 3166, 2853}),
	// The north of the Wilderness and the ground around its other lava. ClimateMapMaker works out where that is.
	LAVA_COUNTRY(LIGHT_ASH, WeatherClock.OFTEN, WeatherClock.ASH_OR_STORM);

	final WeatherType usual;
	final WeatherClock.Rhythm rhythm;
	// What a spell of each strength builds up through, or nothing if the weather never changes.
	final WeatherType[][] steps;
	// The west, south, east and north edges, in world coordinates.
	private final int[][] areas;

	Island(WeatherType usual, WeatherClock.Rhythm rhythm, WeatherType[][] steps, int[]... areas)
	{
		this.usual = usual;
		this.rhythm = rhythm;
		this.steps = steps;
		this.areas = areas;
	}

	// One whose weather never changes by itself.
	Island(WeatherType usual, int[]... areas)
	{
		this(usual, WeatherClock.SOMETIMES, new WeatherType[][]{{}}, areas);
	}

	// Whether it snows there; its ground and the sea around it are cold then.
	boolean isCold()
	{
		return usual.settings.snow.drops > 0;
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
