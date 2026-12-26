package com.dynamicweather;

import java.util.EnumMap;
import java.util.Map;

// Dev-only, for ClimateMapMaker: outdoor places which the game keeps north of the surface, among its caves, and the
// region whose weather each has. They're what 117 HD counts as extensions of the mainland, by its outlines, except the
// classroom random event: that's a room with no roof to keep the rain out.
final class Extensions
{
	// Each as its west, south, east and north edges, in world coordinates.
	private static final Map<Region, int[][]> AREAS = new EnumMap<>(Region.class);

	static
	{
		AREAS.put(Region.MISTHALIN, new int[][]{
			// Misthalin Mystery
			{1600, 4780, 1682, 4863},
			// The clan hall
			{1730, 5442, 1789, 5501},
			// Tutorial Island's copy
			{1600, 6016, 1791, 6207},
			// Lumbridge Castle's copy
			{3400, 4808, 3447, 4847},
			// Varrock under attack
			{3840, 4864, 4031, 5055},
			// The Ratcatchers' mansion
			{2816, 5056, 2879, 5119},
			// The Water Altar
			{2688, 4800, 2750, 4862},
			// Canoe trips
			{1792, 4480, 1855, 4543},
			// Two cutscenes near Varrock
			{3392, 4800, 3399, 4807}, {1792, 5696, 1855, 5759},
			// Random events, which are nowhere in particular: Evil Bob, the Beekeeper
			{2496, 4748, 2559, 4801}, {1920, 5033, 1940, 5055},
			// The Drill Demon, the Freaky Forester, the Gravedigger
			{3136, 4800, 3199, 4863}, {2576, 4745, 2623, 4799}, {1920, 4992, 1935, 5007},
			// Nor are Puro-Puro, the Enchanted Valley, the Easter church, the Christmas event's village
			{2560, 4288, 2623, 4351}, {3010, 4480, 3071, 4540}, {3840, 6080, 3903, 6143}, {2176, 6208, 2239, 6271},
		});
		AREAS.put(Region.ASGARNIA, new int[][]{
			// Player-owned houses, by Rimmington, without the row of dungeon rooms
			{1856, 7040, 2111, 7063}, {1856, 7072, 2111, 7167},
			// Falador Park's copy
			{3456, 4736, 3527, 4783},
			// Goblin Village's copy
			{2432, 5376, 2495, 5439},
			// Glod's clouds
			{2112, 5504, 2175, 5567},
			// The Air Altar
			{2817, 4802, 2865, 4862},
			// Ships at sea
			{1792, 4736, 1855, 4799}, {1792, 4800, 1855, 4863}, {1856, 4864, 1919, 4927}, {1984, 4864, 2047, 4927},
			{1600, 5504, 1727, 5759},
			// The Pandemonium's quest
			{1472, 4480, 1535, 4543},
			// Enlightened Journey's crash
			{1792, 4864, 1855, 4927},
		});
		AREAS.put(Region.KANDARIN, new int[][]{
			// The Fishing Trawler
			{1856, 4800, 1919, 4862}, {1984, 4800, 2047, 4862}, {1920, 4800, 1983, 4862},
			// The Fisher King's realm
			{2624, 4624, 2815, 4799}, {2576, 4655, 2623, 4744},
			// Yu'biusk
			{3840, 4352, 3903, 4415},
			// Copies of Ardougne, Yanille, the Gnome Stronghold, Keep Le Faye
			{3328, 5888, 3391, 5951}, {2880, 4672, 2943, 4735}, {1920, 5504, 2047, 5631}, {1670, 4230, 1721, 4280},
			// The battle in The Eyes of Glouphrie
			{2112, 4928, 2165, 4991},
		});
		AREAS.put(Region.FREMENNIK, new int[][]{
			// The Lighthouse's copy
			{2432, 4544, 2494, 4624}, {2415, 4608, 2431, 4624},
		});
		AREAS.put(Region.MORYTANIA, new int[][]{
			// Vampyrium, with its forest and the Maggot King
			{2368, 7680, 2815, 8063}, {2944, 7808, 2975, 7839}, {2944, 7840, 2983, 7871}, {2976, 7808, 3007, 7839},
			{2816, 7616, 2879, 7679}, {2880, 7808, 2943, 7871}, {2880, 7872, 3071, 7935}, {2880, 7552, 3071, 7807},
			{2880, 8000, 2943, 8063},
			// The True Blood Altar
			{3202, 4800, 3263, 4863},
			// Ver Sinhaza's copy
			{2064, 4880, 2087, 4903},
		});
		AREAS.put(Region.WILDERNESS, new int[][]{
			// Clan Wars, which is by Ferox Enclave
			{3392, 4864, 3455, 5055}, {3384, 5096, 3391, 5112},
			// Last Man Standing
			{3392, 5760, 3519, 5951}, {3456, 6016, 3647, 6207},
		});
		AREAS.put(Region.KARAMJA, new int[][]{
			// Its copies
			{2496, 4544, 2559, 4607}, {2560, 4544, 2642, 4607},
			// The Nature Altar
			{2372, 4804, 2426, 4863},
		});
		AREAS.put(Region.TIRANNWN, new int[][]{
			// Prifddinas, and copies of other parts
			{2880, 6144, 2943, 6207}, {2688, 6016, 2879, 6207}, {3136, 5952, 3391, 6207},
			// Tyras Camp's copy
			{2304, 4544, 2367, 4607},
		});
		AREAS.put(Region.KOUREND, new int[][]{
			// The protest
			{2048, 6144, 2111, 6207},
		});
		AREAS.put(Region.ISLE_OF_SOULS, new int[][]{
			// Its copy
			{1856, 5824, 2175, 6079},
		});
		AREAS.put(Region.EASTERN_SEA, new int[][]{
			// Braindeath Island
			{2176, 5120, 2239, 5183}, {2112, 5042, 2175, 5183},
			// Mos Le'Harmless's copy
			{1952, 5312, 1983, 5344},
		});
		AREAS.put(Region.DESERT, new int[][]{
			// The top of the Agility Pyramid
			{3008, 4672, 3071, 4735},
			// The Sorceress's Garden
			{2880, 5440, 2943, 5503},
			// The Emir's Arena
			{3328, 4608, 3391, 4671},
		});
	}

	private Extensions()
	{
	}

	// The region whose weather a place in world coordinates has, or null if it isn't in any of them.
	static Region at(int x, int y)
	{
		for (Map.Entry<Region, int[][]> region : AREAS.entrySet())
		{
			for (int[] area : region.getValue())
			{
				if (x >= area[0] && y >= area[1] && x <= area[2] && y <= area[3])
				{
					return region.getKey();
				}
			}
		}
		return null;
	}
}
