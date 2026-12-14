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
			if (region.isDesert())
			{
				continue;
			}
			WeatherClock.Spell last = WeatherClock.spell(region, START);
			while (last.end < START + YEAR)
			{
				WeatherClock.Spell next = WeatherClock.spell(region, last.end);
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
	public void theSpellIsTheSameWheneverItsAskedFor()
	{
		WeatherClock.Spell next = WeatherClock.spell(Region.MISTHALIN, START);
		for (long t = START; t < next.end; t += MINUTE / 4)
		{
			WeatherClock.Spell spell = WeatherClock.spell(Region.MISTHALIN, t);
			assertEquals(next.start, spell.start);
			assertEquals(next.end, spell.end);
			assertEquals(next.strength, spell.strength);
		}
	}

	@Test
	public void regionsHaveTheirOwnWeather()
	{
		assertNotEquals(WeatherClock.spell(Region.MISTHALIN, START).start, WeatherClock.spell(Region.KANDARIN, START).start);
	}

	// Every player's plugin has to agree, so this must never change without meaning to.
	@Test
	public void theWeatherIsTheSameForEveryone()
	{
		WeatherClock.Spell spell = WeatherClock.spell(Region.MISTHALIN, START);
		assertEquals("1765000228747 1765000589051 1", spell.start + " " + spell.end + " " + spell.strength);
	}

	@Test
	public void weatherChangesWithoutJumps()
	{
		for (Place spot : new Place[]{Place.of(Region.MISTHALIN, false), Place.of(Region.FREMENNIK, true), Place.of(Region.DESERT, false)})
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
		WeatherClock.Spell spell = WeatherClock.spell(spot.region, START);
		while (spell.strength != 3)
		{
			spell = WeatherClock.spell(spot.region, spell.end);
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
		WeatherClock.Spell last = WeatherClock.spell(Region.DESERT, START);
		while (last.end < START + 10 * YEAR)
		{
			WeatherClock.Spell next = WeatherClock.spell(Region.DESERT, last.end);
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
		WeatherClock.Spell spell = WeatherClock.spell(Region.DESERT, START);
		assertEquals("1765000820368 1765001269679 0", spell.start + " " + spell.end + " " + spell.strength);
	}

	@Test
	public void coldPlacesShareTheirRegionsTiming()
	{
		long during = WeatherClock.spell(Region.KANDARIN, START).start + MINUTE / 2;
		assertSame(WeatherType.DRIZZLE, WeatherClock.at(Place.of(Region.KANDARIN, false), during).to);
		assertSame(WeatherType.LIGHT_SNOW, WeatherClock.at(Place.of(Region.KANDARIN, true), during).to);
	}

	@Test
	public void walkingAlongABorderDoesntFlicker()
	{
		assertSame(Region.WILDERNESS, Region.at(3093, 3524));
		assertSame(Region.MISTHALIN, Region.near(3093, 3524, Region.MISTHALIN));
		assertSame(Region.WILDERNESS, Region.near(3093, 3535, Region.MISTHALIN));
	}
}
