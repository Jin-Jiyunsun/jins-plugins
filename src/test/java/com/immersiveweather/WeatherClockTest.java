package com.immersiveweather;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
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
				assertTrue("length " + length, length >= 5 * MINUTE && length <= 15 * MINUTE);
				assertTrue("gap " + gap, gap >= 40 * MINUTE && gap <= 80 * MINUTE);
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
		assertEquals("1765000228747 1765000589051 1", spell.start + " " + spell.end + " " + spell.strength);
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
		assertSame(Region.WILDERNESS, Region.at(3093, 3530));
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
			long gap = next.start - last.end;
			assertTrue("gap " + gap, gap >= 12 * MINUTE && gap <= 38 * MINUTE);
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
		assertEquals("1765000820368 1765001269679 0", spell.start + " " + spell.end + " " + spell.strength);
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
		assertEquals("Snow 93% Blizzard 7% ", shares(Island.WATERBIRTH));
		assertEquals("Snow 100% ", shares(Island.UNGAEL));
		assertEquals("Snow 100% ", shares(Island.FREMENNIK_ISLES));
		assertEquals("Blizzard 100% ", shares(Island.FREMENNIK_ISLES_NORTH));
		assertEquals("Light snow 100% ", shares(Island.WINTERTODT));
		assertTrue(shares(Island.LUNAR_ISLE).matches("Light snow 8\\d% Snow \\d+% Blizzard \\d% "));
		assertSame(Island.GRIMSTONE, Island.at(2913, 4070, Island.values()));
		assertSame(Island.THE_GRAVEYARD, Island.at(2786, 3996, Island.values()));
		assertSame(Island.ICEBERG, Island.at(2652, 4032, Island.values()));
		assertSame(Island.LUNAR_ISLE, Island.at(2212, 3810, Island.values()));
		assertSame(Island.WINTERTODT, Island.at(1630, 3945, Island.values()));
		assertSame(Island.WINTERTODT, Island.at(1630, 4007, Island.values()));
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
		assertSame(Region.WILDERNESS, Region.at(3093, 3524));
		assertSame(Region.MISTHALIN, Region.near(3093, 3524, Region.MISTHALIN));
		assertSame(Region.WILDERNESS, Region.near(3093, 3535, Region.MISTHALIN));
	}
}
