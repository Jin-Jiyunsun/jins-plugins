package com.dynamicweather;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class DustDevilsTest
{
	private static final long TIME = 1_765_000_000_000L;

	@Test
	public void theyAreTheSameInEveryScene()
	{
		List<float[]> one = specks(3200, 2900, 6656, 6656, TIME);
		List<float[]> other = specks(3240, 2860, 6656 - 40 * 128, 6656 + 40 * 128, TIME);
		assertTrue(one.size() > 100);
		assertEquals(one.size(), other.size());
		for (int i = 0; i < one.size(); i++)
		{
			assertEquals(one.get(i)[0], other.get(i)[0] + 40 * 128, 2);
			assertEquals(one.get(i)[1], other.get(i)[1] - 40 * 128, 2);
		}
	}

	// Between two frames, specks only go as far as they spin and wander, and new ones start out tiny.
	@Test
	public void specksMoveSmoothly()
	{
		int strays = 0;
		int seen = 0;
		List<float[]> last = specks(3200, 2900, 6656, 6656, TIME);
		for (long time = TIME + 16; time < TIME + 20_000; time += 16)
		{
			List<float[]> now = specks(3200, 2900, 6656, 6656, time);
			for (float[] b : now)
			{
				// There was one close by just before, unless it's new. Looking at some of them is enough.
				if (seen++ % 7 != 0)
				{
					continue;
				}
				boolean smooth = b[3] <= 0.1f;
				for (int i = 0; i < last.size() && !smooth; i++)
				{
					float[] a = last.get(i);
					smooth = Math.hypot(b[0] - a[0], b[1] - a[1]) < 40 && Math.abs(b[2] - a[2]) < 10 && Math.abs(b[3] - a[3]) < 0.15f;
				}
				strays += smooth ? 0 : 1;
			}
			last = now;
		}
		assertEquals(0, strays);
		assertTrue(seen > 10_000);
	}

	@Test
	public void theyComeAndGo()
	{
		int with = 0;
		int changes = 0;
		boolean last = false;
		for (int second = 0; second < 7200; second++)
		{
			DustDevils devils = new DustDevils();
			int[] specks = new int[1];
			devils.draw(3200, 2900, 6656, 6656, 12, 1, 1, 0, TIME + second * 1000L, (e, n) -> true, (e, n, up, size) -> specks[0]++);
			with += specks[0] > 0 ? 1 : 0;
			changes += specks[0] > 0 != last ? 1 : 0;
			last = specks[0] > 0;
		}
		assertTrue("with " + with, with > 7200 * 0.1 && with < 7200 * 0.6);
		assertTrue("changes " + changes, changes > 100);
	}

	// With water on one side, nothing spins over it, however far it wanders. Loose sand may blow over the edge.
	@Test
	public void noneFormOnWater()
	{
		int seen = 0;
		for (int minute = 0; minute < 60; minute++)
		{
			DustDevils devils = new DustDevils();
			devils.share = 1;
			List<float[]> specks = new ArrayList<>();
			devils.draw(3200, 2900, 6656, 6656, 32, 1, 1, 0, TIME + minute * 60_000L, (e, n) -> e < 6656, (e, n, up, size) -> specks.add(new float[]{e, up, size}));
			for (float[] speck : specks)
			{
				seen++;
				assertTrue(speck[0] < 6656 || speck[1] < 128 || speck[2] < 0.9f);
			}
		}
		assertTrue(seen > 1000);
	}

	private static List<float[]> specks(int baseX, int baseY, float east, float north, long time)
	{
		DustDevils devils = new DustDevils();
		devils.share = 1;
		List<float[]> specks = new ArrayList<>();
		devils.draw(baseX, baseY, east, north, 32, 1, 1, 0, time, (e, n) -> true, (e, n, up, size) -> specks.add(new float[]{e, n, up, size}));
		return specks;
	}
}
