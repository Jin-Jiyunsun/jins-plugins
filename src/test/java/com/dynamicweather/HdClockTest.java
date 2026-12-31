package com.dynamicweather;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import java.time.Instant;
import java.time.Month;
import org.junit.Test;

public class HdClockTest
{
	private static final float[] LONDON = {51.5f, 0};

	@Test
	public void fixedTimesNeedNoClock()
	{
		for (String mode : new String[]{"NIGHT", "DUSK", "DAWN", "SUNRISE", "SUNSET"})
		{
			assertTrue(HdClock.isNight(mode, LONDON, 0));
		}
		for (String mode : new String[]{"OFF", "DAY", "CUSTOM", "SOMETHING_NEW", null})
		{
			assertFalse(HdClock.isNight(mode, LONDON, 0));
		}
	}

	@Test
	public void sunIsLowOnlyNearTheHorizon()
	{
		assertEquals(HdClock.Glow.RED, HdClock.glow("SUNSET", LONDON, 0));
		assertEquals(HdClock.Glow.NONE, HdClock.glow("NIGHT", LONDON, 0));
		assertEquals(HdClock.Glow.NONE, HdClock.glow("OFF", LONDON, 0));
		assertEquals(HdClock.Glow.NONE, HdClock.glow("REAL_TIME", LONDON, at("2026-12-21T12:00:00Z")));
		assertEquals(HdClock.Glow.RED, HdClock.glow("REAL_TIME", LONDON, at("2026-12-21T15:15:00Z")));
		assertEquals(HdClock.Glow.NONE, HdClock.glow("REAL_TIME", LONDON, at("2026-12-21T19:00:00Z")));
	}

	@Test
	public void realTimeFollowsTheSun()
	{
		assertFalse(HdClock.isNight("REAL_TIME", LONDON, at("2026-06-21T18:30:00Z")));
		assertTrue(HdClock.isNight("REAL_TIME", LONDON, at("2026-12-21T17:00:00Z")));
		assertFalse(HdClock.isNight("REAL_TIME", LONDON, at("2026-12-21T12:00:00Z")));
		assertEquals(62, HdClock.sunHeight(LONDON, at("2026-06-21T12:00:00Z")), 1);
		assertEquals(15, HdClock.sunHeight(LONDON, at("2026-12-21T12:00:00Z")), 1);
	}

	@Test
	public void defaultCycleHasADayEachHour()
	{
		long start = at("2026-12-26T19:00:00Z");
		int nights = 0;
		for (int minute = 0; minute < 60; minute++)
		{
			boolean night = HdClock.isNight("DEFAULT", LONDON, start + minute * 60_000L);
			assertEquals(night, HdClock.isNight("DEFAULT", LONDON, start + (minute + 60) * 60_000L));
			nights += night ? 1 : 0;
		}
		assertTrue(nights > 18 && nights < 42);
	}

	@Test
	public void readsThePlace()
	{
		assertArrayEquals(new float[]{57.5f, -2.9f}, HdClock.place("57.5, -2.9", "41", "-74"), 0);
		assertArrayEquals(new float[]{41, -74}, HdClock.place("", "41", "-74"), 0);
		assertArrayEquals(new float[]{41, -74}, HdClock.place(null, "41", "-74"), 0);
		assertEquals(2, HdClock.place("somewhere, else", null, null).length);
	}

	@Test
	public void winterGoesByTheThemeOrTheMonth()
	{
		assertTrue(HdClock.isWinter("WINTER", "NORTHERN", Month.JULY));
		assertFalse(HdClock.isWinter("AUTUMN", "NORTHERN", Month.JANUARY));
		assertFalse(HdClock.isWinter(null, null, Month.JANUARY));
		for (Month month : Month.values())
		{
			boolean north = month == Month.DECEMBER || month.getValue() <= 2;
			boolean south = month.getValue() >= 6 && month.getValue() <= 8;
			assertEquals(north, HdClock.isWinter("AUTOMATIC", "NORTHERN", month));
			assertEquals(south, HdClock.isWinter("AUTOMATIC", "SOUTHERN", month));
		}
	}

	private static long at(String time)
	{
		return Instant.parse(time).toEpochMilli();
	}
}
