package com.dynamicweather;

import java.util.ArrayList;
import java.util.List;

// The parts of the surface which have their own weather. Each is marked by places in world coordinates, and anywhere
// on the map belongs to the nearest of them, at sea too.
enum Region
{
	MISTHALIN(new int[][]{
		// Varrock, Lumbridge, its swamp, Draynor, the Wizards' Tower, Barbarian Village, Edgeville
		{3212, 3424}, {3222, 3235}, {3205, 3165}, {3100, 3250}, {3109, 3160}, {3085, 3420}, {3093, 3493},
		// North and east of Varrock, the Digsite, the farms north of Lumbridge
		{3160, 3493}, {3230, 3493}, {3300, 3493}, {3360, 3430}, {3300, 3380}, {3180, 3320}, {3235, 3320},
		{3377, 3493}, {3320, 3350}, {3245, 3180},
		// Tutorial Island
		{3105, 3090}, {3090, 3040},
		// Along its borders
		{3052, 3472}, {3084, 3336}, {3056, 3500}, {3080, 3304}, {3368, 3524},
		// The green south of the Wilderness, which has rain instead of ash
		{3093, 3551}, {3160, 3551}, {3230, 3551}, {3300, 3551}, {3365, 3551},
	}),
	ASGARNIA(new int[][]{
		// Falador, Port Sarim, Rimmington, Taverley, Burthorpe, Goblin Village, the Crafting Guild, Entrana
		{2965, 3378}, {3030, 3230}, {2955, 3215}, {2895, 3440}, {2900, 3390}, {2900, 3340}, {2899, 3546}, {2957, 3510}, {2930, 3285}, {2830, 3345},
		// The Dwarven Mine, the Monastery, Mudskipper Point, east of Falador
		{3020, 3440}, {3052, 3488}, {2995, 3140}, {3035, 3350}, {3030, 3290}, {2905, 3490},
		// Ice Mountain, White Wolf Mountain
		{3008, 3480},
		{2847, 3500}, {2825, 3520}, {2866, 3500}, {2868, 3524}, {2862, 3460},
		// Along its borders
		{2804, 3500}, {3064, 3324}, {3064, 3284},
		// The green south of the Wilderness, which has rain instead of ash
		{2970, 3551}, {3040, 3551},
	}),
	KANDARIN(new int[][]{
		// Ardougne, Yanille, Seers' Village, Catherby, the Fishing Guild, the Gnome Stronghold, the Barbarian Outpost
		{2600, 3300}, {2590, 3095}, {2715, 3480}, {2805, 3440}, {2605, 3410}, {2450, 3430}, {2540, 3560},
		// The Observatory, Tree Gnome Village, Castle Wars, Witchaven, Piscatoris, West Ardougne, the Legends' Guild
		{2440, 3170}, {2530, 3170}, {2440, 3090}, {2720, 3285}, {2340, 3620}, {2515, 3300}, {2730, 3360},
		// Port Khazard, Eagles' Peak, the Baxtorian Falls, the Sinclair Mansion, north of Ardougne, south of Rellekka
		{2650, 3160}, {2330, 3520}, {2515, 3490}, {2740, 3555}, {2460, 3350}, {2660, 3535}, {2440, 3260}, {2390, 3440},
		// Along its borders
		{2384, 3132}, {2356, 3056}, {2368, 3392}, {2456, 3300}, {2476, 3232}, {2800, 3488}, {2524, 3076}, {2328, 3460},
		{2388, 3360}, {2444, 3060}, {2556, 3064},
	}),
	MORYTANIA(new int[][]{
		// Canifis, the Slayer Tower, Port Phasmatys, Barrows, Mort'ton, Burgh de Rott, Mort Myre, Darkmeyer
		{3495, 3490}, {3432, 3550}, {3670, 3480}, {3565, 3290}, {3490, 3285}, {3490, 3205}, {3500, 3390}, {3620, 3360},
		// Meiyerditch, Slepe, Fenkenstrain's Castle, the River Salve
		{3620, 3250}, {3730, 3330}, {3550, 3550}, {3445, 3455}, {3440, 3340}, {3450, 3250},
		// Along its borders
		{3396, 3580},
	}),
	WILDERNESS(new int[][]{
		{2970, 3599}, {3040, 3599}, {3093, 3599}, {3160, 3599}, {3230, 3599}, {3300, 3599}, {3360, 3599},
		{3000, 3650}, {3120, 3650}, {3240, 3650}, {3350, 3680}, {3000, 3760}, {3120, 3760}, {3240, 3760}, {3350, 3780},
		{3010, 3850}, {3120, 3860}, {3240, 3860}, {3350, 3880}, {3060, 3940}, {3160, 3940}, {3270, 3940},
		// Along its borders
		{3000, 3916}, {2952, 3744}, {2968, 3612}, {2964, 3696}, {2968, 3832},
	}),
	FREMENNIK(new int[][]{
		// Rellekka, the Golden Apple Tree, south of Rellekka, Miscellania, Etceteria, Lunar Isle, Pirates' Cove
		{2660, 3660}, {2760, 3625}, {2660, 3622}, {2600, 3630}, {2710, 3625}, {2545, 3870}, {2610, 3875}, {2110, 3910}, {2210, 3800},
		// Waterbirth Island, Neitiznot, Jatizso and the isles north of them, the Iceberg, Ungael
		{2520, 3755}, {2335, 3810}, {2405, 3810}, {2360, 3885}, {2655, 4035}, {2272, 4055},
		// Along its borders
		{2720, 3700}, {2784, 3600},
	}),
	TROLL_COUNTRY(new int[][]{
		// The Mountain Camp, Trollheim, Death Plateau
		{2780, 3675}, {2890, 3665}, {2865, 3590},
		// Along its borders
		{2804, 3588}, {2940, 3612}, {2936, 3696}, {2828, 3716}, {2860, 3712}, {2828, 3548}, {2744, 3696}, {2792, 3632},
	}),
	FROZEN_WASTES(new int[][]{
		// The God Wars Dungeon, Trollweiss Mountain, Weiss, the plateau beside the Wilderness, the northern hunter area
		{2915, 3750}, {2840, 3770}, {2840, 3860}, {2870, 3935}, {2790, 3740}, {2965, 3920}, {2725, 3795}, {2735, 3725},
		// The arch-shaped island north-west of Weiss
		{2755, 3975}, {2750, 4015}, {2800, 4010},
		// Along its borders
		{2844, 3728}, {2936, 3744}, {2948, 3844}, {2876, 3728},
	}),
	KARAMJA(new int[][]{
		// Brimhaven, Musa Point, Shilo Village, Tai Bwo Wannai, the Kharazi Jungle, the Shipyard, Crandor
		{2760, 3180}, {2915, 3160}, {2850, 2970}, {2790, 3065}, {2850, 2915}, {2965, 3035}, {2840, 3260}, {2838, 3290}, {2840, 3120},
		// Ape Atoll, Crash Island
		{2760, 2780}, {2910, 2725},
		// Along its borders
		{2840, 3196},
	}),
	FELDIP(new int[][]{
		// The Feldip Hills, Gu'Tanoth, Corsair Cove, the Myths' Guild, the Void Knights' Outpost
		{2560, 2970}, {2510, 3035}, {2570, 2860}, {2455, 2850}, {2655, 2650}, {2620, 2990},
		// Along its borders
		{2532, 3056}, {2456, 3052},
	}),
	TIRANNWN(new int[][]{
		// Lletya, Zul-Andra, Isafdar, Prifddinas, Arandar, the Tyras Camp
		{2340, 3170}, {2200, 3056}, {2260, 3220}, {2240, 3328}, {2360, 3300}, {2180, 3150}, {2180, 3260}, {2240, 3400},
		// Along its borders
		{2416, 3248}, {2432, 3292}, {2332, 3420}, {2408, 3180}, {2344, 3112}, {2360, 3360}, {2440, 3256}, {2308, 3448},
		{2292, 3060}, {2404, 3336}, {2436, 3268},
	}),
	KOUREND(new int[][]{
		// Kourend Castle, Hosidius, Shayzien, Lovakengj, Arceuus, Port Piscarilius, the Woodcutting Guild, Land's End
		{1610, 3670}, {1760, 3600}, {1500, 3600}, {1500, 3790}, {1690, 3770}, {1800, 3740}, {1590, 3500}, {1500, 3430},
		// The Kebos Lowlands, Mount Karuulm, the Farming Guild, Mount Quidamortem, the Forthos Ruins
		{1290, 3640}, {1310, 3810}, {1250, 3730}, {1250, 3560}, {1680, 3570}, {1380, 3560}, {1400, 3720},
		// The Wintertodt Camp and the mountains beside it
		{1630, 3945}, {1510, 3925}, {1425, 3910},
	}),
	VARLAMORE(new int[][]{
		// Civitas illa Fortis, the Colosseum, the Hunter Guild, Aldarin, Auburnvale, Tal Teklan, the Sunset Coast
		{1690, 3140}, {1800, 3100}, {1560, 3040}, {1390, 2930}, {1390, 3350}, {1220, 3100}, {1510, 2990},
		{1720, 3000}, {1660, 3240}, {1250, 3250}, {1530, 3140}, {1495, 3235}, {1570, 3190}, {1580, 3340}, {1365, 3240}, {1365, 3150}, {1200, 3400}, {1350, 3050}, {1640, 2930},
		// The mountains around Ralos' Rise
		{1435, 3120}, {1440, 3155}, {1440, 3190}, {1440, 3225}, {1440, 3262},
		// And east of it
		{1520, 3305}, {1550, 3268}, {1590, 3255},
	}),
	ISLE_OF_SOULS(new int[][]{
		{2200, 2860}, {2270, 2920}, {2140, 2900}, {2290, 2850}, {2180, 2960},
	}),
	FOSSIL_ISLAND(new int[][]{
		{3725, 3840}, {3790, 3780},
	}),
	EASTERN_SEA(new int[][]{
		// Mos Le'Harmless, Harmony Island and its neighbours
		{3690, 2990}, {3800, 2860}, {3820, 3050},
	}),
	// The Kharidian Desert, with sandstorms instead of rain.
	DESERT(new int[][]{
		// Al Kharid, its mine, the Emir's Arena, the Shantay Pass, Pollnivneach, Nardah, Sophanem, Menaphos
		{3300, 3190}, {3300, 3290}, {3360, 3235}, {3304, 3110}, {3358, 2970}, {3430, 2900}, {3290, 2780}, {3220, 2780},
		// The Bandit and Bedabin camps, Uzer, the Necropolis, the Citharede Abbey, the eastern dunes
		{3170, 2985}, {3180, 3045}, {3480, 3090}, {3350, 2720}, {3400, 3165}, {3470, 3000}, {3250, 2900},
		// Along its borders
		{3380, 3304}, {3224, 3112}, {3268, 3168}, {3412, 3244},
	});

	// How many tiles nearer another region has to be before it takes over from the last one.
	private static final int BORDER = 8;
	private static final Region[] ALL = values();

	private final int[][] marks;

	Region(int[][] marks)
	{
		this.marks = marks;
	}

	// Whether 117 HD's winter theme turns the ground white this far north, in world coordinates. The warm parts of the
	// south never do. It matches about 95% of its ground.
	boolean turnsWhite(int y)
	{
		switch (this)
		{
			case DESERT:
			case KARAMJA:
			case EASTERN_SEA:
				return false;
			case VARLAMORE:
				return y >= 3192;
			case FELDIP:
				return y >= 2951;
			case ISLE_OF_SOULS:
				return y >= 2744;
			default:
				return true;
		}
	}

	// The region a place in world coordinates is in.
	static Region at(int x, int y)
	{
		return at(x, y, ALL);
	}

	// The same, from the regions that could be nearest, in their usual order.
	static Region at(int x, int y, Region[] regions)
	{
		Region nearest = null;
		long distance = Long.MAX_VALUE;
		for (Region region : regions)
		{
			long d = region.distance(x, y);
			if (d < distance)
			{
				distance = d;
				nearest = region;
			}
		}
		return nearest;
	}

	// The marks that could be the nearest anywhere in an area, given by its west, south, east and north edges in
	// world coordinates, for looking up many places there. Every place there is at most some distance from one mark;
	// a mark further than that from the whole area can't be nearest, nor tie with the nearest.
	static Nearby nearby(int west, int south, int east, int north)
	{
		long reach = Long.MAX_VALUE;
		for (Region region : ALL)
		{
			for (int[] mark : region.marks)
			{
				long dx = Math.max(Math.abs(mark[0] - west), Math.abs(mark[0] - east));
				long dy = Math.max(Math.abs(mark[1] - south), Math.abs(mark[1] - north));
				reach = Math.min(reach, dx * dx + dy * dy);
			}
		}
		List<Region> owners = new ArrayList<>();
		List<int[]> near = new ArrayList<>();
		for (Region region : ALL)
		{
			for (int[] mark : region.marks)
			{
				long dx = Math.max(0, Math.max(west - mark[0], mark[0] - east));
				long dy = Math.max(0, Math.max(south - mark[1], mark[1] - north));
				if (dx * dx + dy * dy <= reach)
				{
					owners.add(region);
					near.add(mark);
				}
			}
		}
		return new Nearby(owners.toArray(new Region[0]), near.toArray(new int[0][]));
	}

	// The marks near an area and whose they are, in the regions' usual order, so the first nearest wins as with at.
	static final class Nearby
	{
		private final Region[] owners;
		private final int[] xs;
		private final int[] ys;
		// The region when all the marks are its own.
		private final Region only;

		private Nearby(Region[] owners, int[][] marks)
		{
			this.owners = owners;
			xs = new int[marks.length];
			ys = new int[marks.length];
			Region only = owners[0];
			for (int i = 0; i < marks.length; i++)
			{
				xs[i] = marks[i][0];
				ys[i] = marks[i][1];
				only = owners[i] == only ? only : null;
			}
			this.only = only;
		}

		Region at(int x, int y)
		{
			if (only != null)
			{
				return only;
			}
			Region nearest = null;
			long distance = Long.MAX_VALUE;
			for (int i = 0; i < xs.length; i++)
			{
				long dx = x - xs[i];
				long dy = y - ys[i];
				long d = dx * dx + dy * dy;
				if (d < distance)
				{
					distance = d;
					nearest = owners[i];
				}
			}
			return nearest;
		}
	}

	// The same for the player, with some slack at borders so it doesn't keep changing for someone walking along one.
	static Region near(int x, int y, Region last)
	{
		Region region = at(x, y);
		return last != null && Math.sqrt(last.distance(x, y)) < Math.sqrt(region.distance(x, y)) + BORDER ? last : region;
	}

	// Squared, to the nearest of its marks.
	private long distance(int x, int y)
	{
		long distance = Long.MAX_VALUE;
		for (int[] mark : marks)
		{
			long dx = x - mark[0];
			long dy = y - mark[1];
			distance = Math.min(distance, dx * dx + dy * dy);
		}
		return distance;
	}
}
