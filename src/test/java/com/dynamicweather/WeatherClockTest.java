package com.dynamicweather;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;

public class WeatherClockTest
{
	private static final long MINUTE = 60_000;
	private static final long START = 1_765_000_000_000L;
	private static final long YEAR = 365L * 24 * 60 * MINUTE;

	@Test
	public void spellsKeepToTheirLengthsGapsAndChances()
	{
		int[] strengths = new int[4];
		int spells = 0;
		for (Region region : Region.values())
		{
			if (region == Region.DESERT)
			{
				continue;
			}
			WeatherClock.Spell last = WeatherClock.spell(Place.of(region, false), START);
			while (last.end < START + YEAR)
			{
				WeatherClock.Spell next = WeatherClock.spell(Place.of(region, false), last.end);
				long length = next.end - next.start;
				long gap = next.start - last.end;
				if (next.strength == WeatherClock.STORMY_DAY || last.strength == WeatherClock.STORMY_DAY)
				{
					last = next;
					continue;
				}
				long shortest = new int[]{15, 20, 30, 50}[next.strength] * MINUTE;
				assertTrue("length " + length, length >= shortest && length <= shortest + 20 * MINUTE);
				assertTrue("gap " + gap, gap >= 34 * MINUTE && gap <= 169 * MINUTE);
				strengths[next.strength]++;
				spells++;
				last = next;
			}
		}
		assertEquals(20, 100.0 * strengths[0] / spells, 1);
		assertEquals(45, 100.0 * strengths[1] / spells, 1);
		assertEquals(25, 100.0 * strengths[2] / spells, 1);
		assertEquals(10, 100.0 * strengths[3] / spells, 1);
	}

	@Test
	public void theClockKeepsRealTime()
	{
		long now = new WeatherClock().now();
		assertEquals(System.currentTimeMillis(), now, 1000);
	}

	@Test
	public void theSpellIsTheSameWheneverItsAskedFor()
	{
		WeatherClock.Spell next = WeatherClock.spell(Place.of(Region.MISTHALIN, false), START);
		for (long t = START; t < next.end; t += MINUTE / 4)
		{
			WeatherClock.Spell spell = WeatherClock.spell(Place.of(Region.MISTHALIN, false), t);
			assertEquals(next.start, spell.start);
			assertEquals(next.end, spell.end);
			assertEquals(next.strength, spell.strength);
		}
	}

	@Test
	public void regionsHaveTheirOwnWeather()
	{
		assertNotEquals(WeatherClock.spell(Place.of(Region.MISTHALIN, false), START).start, WeatherClock.spell(Place.of(Region.KANDARIN, false), START).start);
	}

	// Every player's plugin has to agree, so this must never change without meaning to.
	@Test
	public void theWeatherIsTheSameForEveryone()
	{
		WeatherClock.Spell spell = WeatherClock.spell(Place.of(Region.MISTHALIN, false), START);
		assertEquals("1765001038076 1765002842308 1", spell.start + " " + spell.end + " " + spell.strength);
	}

	@Test
	public void weatherChangesWithoutJumps()
	{
		for (Place spot : new Place[]{Place.of(Region.MISTHALIN, false), Place.of(Region.FREMENNIK, true), Place.of(Region.DESERT, false), Place.of(Island.LUNAR_ISLE)})
		{
			WeatherClock.Moment last = WeatherClock.at(spot, START);
			for (long t = START; t < START + YEAR / 12; t += 500)
			{
				WeatherClock.Moment now = WeatherClock.at(spot, t);
				assertTrue(now.progress >= 0 && now.progress <= 1);
				assertTrue(now.left <= MINUTE);
				if (now.to != last.to)
				{
					// A change starts from what it was settled on.
					assertSame(last.to, now.from);
					assertSame(last.from, last.to);
					assertTrue(now.progress < 0.05);
				}
				last = now;
			}
		}
	}

	@Test
	public void heavySpellsBuildUpAndEaseOff()
	{
		Place spot = Place.of(Region.MISTHALIN, false);
		WeatherClock.Spell spell = WeatherClock.spell(spot, START);
		while (spell.strength != 3)
		{
			spell = WeatherClock.spell(spot, spell.end);
		}
		StringBuilder seen = new StringBuilder();
		WeatherType last = null;
		for (long t = spell.start - 1000; t <= spell.end + 1000; t += 500)
		{
			WeatherType to = WeatherClock.at(spot, t).to;
			if (to != last)
			{
				seen.append(to).append(' ');
				last = to;
			}
		}
		assertEquals("Clear Drizzle Rain Storm Rain Drizzle Clear ", seen.toString());
	}

	@Test
	public void theStrongestWeatherLasts()
	{
		assertPeaks(Place.of(Region.MISTHALIN, false), WeatherType.STORM, 33, 90);
		assertPeaks(Place.of(Region.MISTHALIN, true), WeatherType.BLIZZARD, 33, 90);
		assertPeaks(Place.inWinter(Region.MISTHALIN), WeatherType.BLIZZARD, 35, 90);
		assertPeaks(Place.of(Island.WATERBIRTH), WeatherType.BLIZZARD, 44, 64);
	}

	// How many minutes a type goes on, from when it starts building up to when it starts easing off.
	private static void assertPeaks(Place place, WeatherType type, int shortest, int longest)
	{
		WeatherClock.Spell spell = WeatherClock.spell(place, START);
		for (int i = 0; i < 3000; i++)
		{
			List<WeatherClock.Change> changes = WeatherClock.changes(place, spell);
			for (int c = 0; c + 1 < changes.size(); c++)
			{
				if (changes.get(c).to == type)
				{
					long length = changes.get(c + 1).start - changes.get(c).start;
					assertTrue("length " + length, length >= shortest * MINUTE && length <= longest * MINUTE);
				}
			}
			spell = WeatherClock.spell(place, spell.end);
		}
	}

	@Test
	public void eachRegionHasAStormyDayAboutOnceAMonth()
	{
		int days = 0;
		for (Region region : Region.values())
		{
			Place place = Place.of(region, false);
			for (WeatherClock.Spell spell = WeatherClock.spell(place, START); spell.start < START + 10 * YEAR; spell = WeatherClock.spell(place, spell.end))
			{
				if (spell.strength != WeatherClock.STORMY_DAY)
				{
					continue;
				}
				days++;
				long length = spell.end - spell.start;
				assertTrue(length > 23 * 60 * MINUTE && length <= 24 * 60 * MINUTE);
				WeatherClock.Spell cold = WeatherClock.spell(Place.inWinter(region), spell.start);
				assertEquals(spell.start, cold.start);
				assertEquals(spell.end, cold.end);
			}
		}
		assertEquals(30, 3650.0 * Region.values().length / days, 3);
	}

	@Test
	public void stormsComeAndGoOnAStormyDay()
	{
		Place place = Place.of(Region.MISTHALIN, false);
		WeatherClock.Spell day = WeatherClock.spell(place, START);
		while (day.strength != WeatherClock.STORMY_DAY)
		{
			day = WeatherClock.spell(place, day.end);
		}
		int storms = 0;
		long stormy = 0;
		List<WeatherClock.Change> changes = WeatherClock.changes(place, day);
		for (int i = 0; i + 1 < changes.size(); i++)
		{
			WeatherClock.Change change = changes.get(i);
			assertTrue(changes.get(i + 1).start >= change.end);
			assertNotEquals(WeatherType.CLEAR, change.to);
			if (change.to == WeatherType.STORM)
			{
				storms++;
				stormy += changes.get(i + 1).start - change.start;
			}
		}
		assertSame(WeatherType.CLEAR, changes.get(changes.size() - 1).to);
		assertEquals(day.end, changes.get(changes.size() - 1).end);
		assertTrue("storms " + storms, storms >= 6);
		assertTrue("stormy " + stormy, stormy > 5 * 60 * MINUTE && stormy < 14 * 60 * MINUTE);
	}

	@Test
	public void townsAreInTheirRegions()
	{
		assertSame(Region.MISTHALIN, Region.at(3222, 3218));
		assertSame(Region.ASGARNIA, Region.at(2965, 3380));
		assertSame(Region.KANDARIN, Region.at(2813, 3447));
		assertSame(Region.ASGARNIA, Region.at(2847, 3498));
		assertSame(Region.TROLL_COUNTRY, Region.at(2890, 3675));
		assertSame(Region.FROZEN_WASTES, Region.at(2870, 3935));
		assertSame(Region.MISTHALIN, Region.at(3098, 3107));
		assertSame(Region.ISLE_OF_SOULS, Region.at(2210, 2857));
		assertSame(Region.FREMENNIK, Region.at(2335, 3807));
		assertSame(Region.KOUREND, Region.at(1630, 3945));
		assertSame(Region.MISTHALIN, Region.at(3093, 3530));
		assertSame(Region.WILDERNESS, Region.at(3093, 3590));
		assertSame(Region.DESERT, Region.at(3293, 3174));
	}

	@Test
	public void theDesertIsOftenDustyAndRarelyStormy()
	{
		int[] strengths = new int[3];
		int spells = 0;
		WeatherClock.Spell last = WeatherClock.spell(Place.of(Region.DESERT, false), START);
		while (last.end < START + 10 * YEAR)
		{
			WeatherClock.Spell next = WeatherClock.spell(Place.of(Region.DESERT, false), last.end);
			if (next.strength == WeatherClock.STORMY_DAY || last.strength == WeatherClock.STORMY_DAY)
			{
				last = next;
				continue;
			}
			long gap = next.start - last.end;
			assertTrue("gap " + gap, gap >= 5 * MINUTE && gap <= 95 * MINUTE);
			strengths[next.strength]++;
			spells++;
			last = next;
		}
		assertEquals(85, 100.0 * strengths[0] / spells, 1);
		assertEquals(11, 100.0 * strengths[1] / spells, 1);
		assertEquals(4, 100.0 * strengths[2] / spells, 1);
		long during = last.start + MINUTE / 2;
		assertSame(WeatherType.DUSTY_WIND, WeatherClock.at(Place.of(Region.DESERT, false), during).to);
	}

	@Test
	public void sandstormsAreTheSameForEveryone()
	{
		WeatherClock.Spell spell = WeatherClock.spell(Place.of(Region.DESERT, false), START);
		assertEquals("1764999039560 1765000349980 0", spell.start + " " + spell.end + " " + spell.strength);
	}

	@Test
	public void coldPlacesShareTheirRegionsTiming()
	{
		long during = WeatherClock.spell(Place.of(Region.KANDARIN, false), START).start + MINUTE / 2;
		assertSame(WeatherType.DRIZZLE, WeatherClock.at(Place.of(Region.KANDARIN, false), during).to);
		assertSame(WeatherType.LIGHT_SNOW, WeatherClock.at(Place.of(Region.KANDARIN, true), during).to);
	}

	@Test
	public void islandsHaveTheirOwnWeather()
	{
		assertEquals("Snow 85% Blizzard 15% ", shares(Island.WATERBIRTH));
		assertEquals("Snow 100% ", shares(Island.UNGAEL));
		assertEquals("Snow 100% ", shares(Island.FREMENNIK_ISLES));
		assertEquals("Blizzard 100% ", shares(Island.FREMENNIK_ISLES_NORTH));
		assertEquals("Light snow 100% ", shares(Island.WINTERTODT));
		assertTrue(shares(Island.LUNAR_ISLE).matches("Light snow 7\\d% Snow \\d+% Blizzard 1\\d% "));
		assertSame(Island.GRIMSTONE, Island.at(2913, 4070, Island.values()));
		assertSame(Island.THE_GRAVEYARD, Island.at(2786, 3996, Island.values()));
		assertSame(Island.ICEBERG, Island.at(2652, 4032, Island.values()));
		assertSame(Island.LUNAR_ISLE, Island.at(2212, 3810, Island.values()));
		assertSame(Island.WINTERTODT, Island.at(1630, 3945, Island.values()));
		assertSame(Island.WINTERTODT, Island.at(1630, 4007, Island.values()));
		assertEquals("Storm 100% ", shares(Island.TEMPOROSS_COVE));
		assertEquals("Rain 100% ", shares(Island.STORM_TEMPOR));
		assertTrue(shares(Island.LAVA_COUNTRY), shares(Island.LAVA_COUNTRY).startsWith("Light ash "));
		assertSame(Island.TEMPOROSS_COVE, Island.at(3030, 2850, Island.values()));
		assertSame(Island.TEMPOROSS_COVE, Island.at(3005, 2850, Island.values()));
		assertSame(Island.STORM_TEMPOR, Island.at(2996, 2850, Island.values()));
		assertSame(Island.STORM_TEMPOR, Island.at(3040, 2925, Island.values()));
	}

	// How much of a year each type is the one settled on or changed to.
	private static String shares(Island island)
	{
		int[] counts = new int[WeatherType.values().length];
		int total = 0;
		for (long t = START; t < START + YEAR; t += MINUTE)
		{
			counts[WeatherClock.at(Place.of(island), t).to.ordinal()]++;
			total++;
		}
		StringBuilder shares = new StringBuilder();
		for (WeatherType type : WeatherType.values())
		{
			if (counts[type.ordinal()] > 0)
			{
				shares.append(type).append(' ').append(Math.round(100.0 * counts[type.ordinal()] / total)).append("% ");
			}
		}
		return shares.toString();
	}

	@Test
	public void walkingAlongABorderDoesntFlicker()
	{
		assertSame(Region.WILDERNESS, Region.at(3093, 3578));
		assertSame(Region.MISTHALIN, Region.near(3093, 3578, Region.MISTHALIN));
		assertSame(Region.WILDERNESS, Region.near(3093, 3585, Region.MISTHALIN));
	}

	@Test
	public void winterIsMostlyLightSnowWithClearBreaks()
	{
		int total = 365 * 24 * 12;
		for (Region region : Region.values())
		{
			if (region == Region.DESERT)
			{
				continue;
			}
			Map<WeatherType, Integer> minutes = new EnumMap<>(WeatherType.class);
			for (int minute = 0; minute < total; minute++)
			{
				minutes.merge(WeatherClock.at(Place.inWinter(region), START + minute * 5 * MINUTE).to, 1, Integer::sum);
			}
			int light = minutes.get(WeatherType.LIGHT_SNOW);
			int clear = minutes.get(WeatherType.CLEAR);
			assertTrue(light > total * 0.45 && light < total * 0.6);
			assertTrue(clear > total * 0.2 && clear < total * 0.35);
			assertFalse(minutes.containsKey(WeatherType.RAIN));
		}
	}

	@Test
	public void winterSpellsNeverOverlap()
	{
		Place place = Place.inWinter(Region.MISTHALIN);
		WeatherClock.Spell last = WeatherClock.spell(place, START);
		for (int i = 0; i < 2000; i++)
		{
			WeatherClock.Spell next = WeatherClock.spell(place, last.end);
			assertTrue(next.start >= last.end);
			assertTrue(next.start - last.end < 100 * MINUTE);
			last = next;
		}
	}
}
