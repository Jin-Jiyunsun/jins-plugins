package com.dynamicweather;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.function.Function;
import net.runelite.api.Client;
import net.runelite.api.WorldView;
import org.junit.BeforeClass;
import org.junit.Test;

public class ClimateMapTest
{
	private static ClimateMap map;

	@BeforeClass
	public static void load() throws Exception
	{
		map = ClimateMap.load();
	}

	// The shipped map reads back with the right places and water at a few well-known spots.
	@Test
	public void knownPlaces()
	{
		assertSame(Place.of(Region.MISTHALIN, false), place(3222, 3218));
		assertSame(Place.of(Region.DESERT, false), place(3293, 3174));
		assertSame(Place.of(Region.FROZEN_WASTES, true), place(2852, 3935));
		assertSame(Place.of(Region.ASGARNIA, true), place(3008, 3480));
		assertSame(Place.of(Island.LUNAR_ISLE), place(2104, 3912));
		assertEquals(true, water(3239, 3230));
		assertEquals(false, water(3222, 3218));
	}

	// The dock and the boat at the Ruins of Unkah aren't ground, but the shore there is, whichever part of the scene
	// they're in.
	@Test
	public void docksAreNoGround()
	{
		for (int[] corner : new int[][]{{3140 - 52, 2840 - 52}, {3140 - 8, 2840 - 52}, {3140 - 98, 2840 - 52}, {3140 - 52, 2840 - 2}})
		{
			Climate climate = new Climate(map, corner[0], corner[1], false);
			assertGround(climate, corner, 3140, 2840, false);
			assertGround(climate, corner, 3132, 2845, false);
			assertGround(climate, corner, 3160, 2845, true);
		}
		Climate one = new Climate(map, 3100, 2800, false);
		Climate other = new Climate(map, 3140, 2830, false);
		for (int x = 3140; x < 3204; x++)
		{
			for (int y = 2830; y < 2904; y++)
			{
				assertEquals(x + ", " + y, one.isGroundAt(x - 3100, y - 2800), other.isGroundAt(x - 3140, y - 2830));
			}
		}
	}

	private static void assertGround(Climate climate, int[] corner, int x, int y, boolean ground)
	{
		// Off the scene, everything counts as ground.
		boolean in = x >= corner[0] && y >= corner[1] && x < corner[0] + 104 && y < corner[1] + 104;
		assertEquals(ground || !in, climate.isGroundAt(x - corner[0], y - corner[1]));
	}

	// Ash in the Wilderness, always by the lava, and rain in its green south.
	@Test
	public void theWildernessHasThreeParts()
	{
		for (int[] tile : new int[][]{{3070, 3850}, {3250, 3850}, {3238, 3610}, {3037, 3670}, {3366, 3936}, {3000, 3800}})
		{
			assertSame(Place.of(Island.LAVA_COUNTRY), place(tile[0], tile[1]));
		}
		assertSame(Place.of(Region.WILDERNESS, false), place(3150, 3700));
		assertSame(Place.of(Region.WILDERNESS, false), place(3130, 3630));
		assertSame(Place.of(Region.MISTHALIN, false), place(3093, 3545));
		assertSame(Place.of(Region.ASGARNIA, false), place(3000, 3545));
		assertTrue(place(3150, 3700).isAshy());
		assertSame(WeatherType.LIGHT_ASH, place(3070, 3850).usual());
	}

	// Two places side by side, with a cave across the north: both are there in between, and neither far in the other's.
	@Test
	public void weathersOverlapAtBorders()
	{
		Place west = Place.of(Island.STORM_TEMPOR);
		Place east = Place.of(Region.DESERT, false);
		Place[][] places = new Place[104][104];
		for (int x = 0; x < 104; x++)
		{
			for (int y = 0; y < 104; y++)
			{
				places[x][y] = y >= 90 ? Place.NONE : x < 52 ? west : east;
			}
		}
		float[][] rain = Climate.sharesOf(places, west);
		float[][] sand = Climate.sharesOf(places, east);
		for (int y : new int[]{0, 50, 89})
		{
			assertEquals(1, rain[52 - Climate.OVERLAP][y], 0.001f);
			assertEquals(0, rain[52 + Climate.OVERLAP][y], 0.001f);
			assertEquals(1, sand[52 + Climate.OVERLAP][y], 0.001f);
			assertEquals(0, sand[51 - Climate.OVERLAP][y], 0.001f);
			for (int x = 50; x < 54; x++)
			{
				assertTrue(rain[x][y] > 0.5f && sand[x][y] > 0.5f);
			}
			for (int x = 1; x < 104; x++)
			{
				assertTrue(rain[x][y] <= rain[x - 1][y] + 1e-5f);
			}
		}
	}

	// Outside the map, nothing is known, so the plugin goes by the regions' marks.
	@Test
	public void outsideIsUnknown()
	{
		assertEquals(0, code(500, 3000));
		assertSame(Place.of(Region.at(500, 3000), false), new Climate(map, 500 - 52, 3000 - 52, false).at(52, 52));
	}

	private static Place place(int x, int y)
	{
		return ClimateMap.place(code(x, y) & ~ClimateMap.WATER);
	}

	private static boolean water(int x, int y)
	{
		return (code(x, y) & ClimateMap.WATER) != 0;
	}

	private static int code(int x, int y)
	{
		int[] codes = new int[1];
		map.column(x, y, codes);
		return codes[0];
	}

	@Test
	public void winterTurnsRainToSnowWhereTheGroundTurnsWhite()
	{
		// Varrock, Brimhaven, Al Kharid, and the south and north of Varlamore.
		assertCold(3212, 3424, true);
		assertCold(2790, 3180, false);
		assertCold(3300, 3180, false);
		assertCold(1690, 3140, false);
		assertCold(1390, 3350, true);
	}

	private static void assertCold(int x, int y, boolean winter)
	{
		assertFalse(new Climate(map, x - 52, y - 52, false).at(52, 52).cold);
		Place place = new Climate(map, x - 52, y - 52, true).at(52, 52);
		assertEquals(winter, place.cold);
		assertEquals(winter, place.winter);
		// Its spells come at the same times as the rain.
		WeatherClock.Spell rain = WeatherClock.spell(Place.of(place.region, false), 0);
		assertEquals(rain.start, WeatherClock.spell(place, rain.start).start);
		assertEquals(rain.end, WeatherClock.spell(place, rain.start).end);
	}

	// The cove storms on land and a little way out to sea, with rain around it, also in winter.
	@Test
	public void theStormTemporHasItsOwnWeather()
	{
		for (boolean winter : new boolean[]{false, true})
		{
			assertSame(Place.of(Island.TEMPOROSS_COVE), at(3020, 2865, winter));
			assertSame(Place.of(Island.TEMPOROSS_COVE), at(3004, 2850, winter));
			assertSame(Place.of(Island.STORM_TEMPOR), at(2990, 2850, winter));
			assertSame(Place.of(Island.STORM_TEMPOR), at(3100, 2800, winter));
			// The dock and the shore at the Ruins of Unkah, but not the rest of the town.
			assertSame(Place.of(Island.STORM_TEMPOR), at(3145, 2840, winter));
			assertSame(Place.of(Island.STORM_TEMPOR), at(3162, 2840, winter));
			assertSame(Place.of(Region.DESERT, false), at(3172, 2840, winter));
			assertSame(null, at(2930, 2850, winter).island);
		}
		assertFalse(Place.of(Island.TEMPOROSS_COVE).cold);
	}

	// Only a scene put together from pieces of the cove is the fight's.
	@Test
	public void theTemporossFightIsRecognised()
	{
		int[][][] copied = new int[4][13][13];
		for (int[] column : copied[0])
		{
			Arrays.fill(column, -1);
		}
		assertFalse(Climate.isCoveCopy(copied));
		// From near Lumbridge, then from the cove, turned round.
		copied[0][5][6] = 3222 / 8 << 14 | 3218 / 8 << 3;
		assertFalse(Climate.isCoveCopy(copied));
		copied[0][6][6] = 3030 / 8 << 14 | 2850 / 8 << 3 | 2 << 1;
		assertTrue(Climate.isCoveCopy(copied));
	}

	// Outdoor places kept among the caves have the weather of the region they belong to, and the caves have none.
	@Test
	public void placesBeyondTheSurface()
	{
		assertSame(Place.of(Region.TIRANNWN, false), at(3264, 6080, false));
		assertSame(Place.of(Region.DESERT, false), at(3040, 4700, false));
		assertSame(Place.of(Region.MORYTANIA, false), at(2500, 7800, false));
		assertSame(Place.of(Region.MISTHALIN, true), at(2200, 6230, false));
		assertSame(Place.inWinter(Region.TIRANNWN), at(3264, 6080, true));
		assertSame(Place.of(Region.DESERT, false), at(3040, 4700, true));
		// The sorceress's winter garden is still in the desert.
		assertSame(Place.of(Region.DESERT, false), at(2895, 5475, false));
		// The classroom random event, the caves under Lumbridge and Taverley, and a house's dungeon.
		assertSame(Place.NONE, at(1886, 5025, false));
		assertSame(Place.NONE, at(3170, 9570, false));
		assertSame(Place.NONE, at(2884, 9800, false));
		assertSame(Place.NONE, at(1880, 7067, false));
		// Off the north edge of the surface, it goes on as far as it's seen.
		assertSame(at(2650, 4223, false), at(2650, 4235, false));
	}

	// A house is a copy: its garden has weather, its dungeon doesn't, and where there's nothing it's as where the player is.
	@Test
	public void aHouseGoesByWhereItsRoomsAreFrom()
	{
		int[][][] copied = new int[4][13][13];
		for (int[][] floor : copied)
		{
			for (int[] column : floor)
			{
				Arrays.fill(column, -1);
			}
		}
		int garden = 1864 / 8 << 14 | 7056 / 8 << 3;
		int dungeon = 1880 / 8 << 14 | 7064 / 8 << 3 | 1 << 1;
		copied[1][6][6] = garden;
		copied[0][6][6] = dungeon;
		copied[0][7][6] = dungeon;
		Place house = Place.of(Region.ASGARNIA, false);
		Climate above = copy(copied, 1, house);
		assertSame(house, above.at(52, 52));
		assertSame(Place.NONE, above.at(60, 52));
		assertSame(house, above.at(20, 20));
		assertSame(Place.NONE, copy(copied, 0, house).at(52, 52));
	}

	// A copy of the surface has no weather, apart from the Tempoross fight's.
	@Test
	public void copiesOfTheSurfaceHaveNone()
	{
		int[][][] copied = new int[4][13][13];
		for (int[][] floor : copied)
		{
			for (int[] column : floor)
			{
				Arrays.fill(column, 3222 / 8 << 14 | 3218 / 8 << 3);
			}
		}
		assertSame(Place.NONE, copy(copied, 0, Place.of(Region.ASGARNIA, false)).at(52, 52));
		assertSame(Place.of(Island.TEMPOROSS_COVE), copy(copied, 0, Place.of(Island.TEMPOROSS_COVE)).at(52, 52));
	}

	private static Climate copy(int[][][] copied, int plane, Place here)
	{
		WorldView[] wv = new WorldView[1];
		wv[0] = standIn(WorldView.class, name -> name.equals("getInstanceTemplateChunks") ? copied : name.equals("getPlane") ? plane
			: name.equals("isInstance") ? true : name.startsWith("getSize") ? 104 : name.equals("getScene") ? null : 0);
		Client client = standIn(Client.class, name -> name.equals("getWorldView") || name.equals("getTopLevelWorldView") ? wv[0] : null);
		return new Climate(map, client, wv[0], here, false);
	}

	@SuppressWarnings("unchecked")
	private static <T> T standIn(Class<T> type, Function<String, Object> answers)
	{
		return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class[]{type}, (proxy, method, args) -> answers.apply(method.getName()));
	}

	private static Place at(int x, int y, boolean winter)
	{
		return new Climate(map, x - 52, y - 52, winter).at(52, 52);
	}
}
