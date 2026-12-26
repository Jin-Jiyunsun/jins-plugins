package com.dynamicweather;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class SandTest
{
	@Test
	public void wavesMeetWithoutAJump()
	{
		for (float tightness : new float[]{0, 0.5f, 0.95f})
		{
			assertEquals(-0.5f, SandWaves.gather(-0.5f, tightness), 1e-4);
			assertEquals(0, SandWaves.gather(0, tightness), 1e-6);
			assertEquals(0.5f, SandWaves.gather(0.5f, tightness), 1e-4);
		}
	}

	@Test
	public void sandKeepsItsOrderAndGathersAtTheCrest()
	{
		float last = -1;
		for (float place = -0.49f; place < 0.5f; place += 0.01f)
		{
			float gathered = SandWaves.gather(place, 0.9f);
			assertTrue(gathered > last);
			assertTrue(Math.abs(gathered) <= Math.abs(place) + 1e-6);
			last = gathered;
		}
		assertTrue(SandWaves.gather(0.25f, 0.9f) < 0.05f);
	}

	@Test
	public void theQuickSumsAreCloseEnough()
	{
		for (float tightness = 0; tightness < 1; tightness += 0.05f)
		{
			for (float place = -0.5f; place <= 0.5f; place += 0.001f)
			{
				double exact = Math.atan2((1 - tightness) * Math.sin(Math.PI * place), Math.cos(Math.PI * place)) / Math.PI;
				assertEquals(exact, SandWaves.gather(place, tightness), 0.002);
			}
		}
	}

	private static SandWaves waves(float around, int rolled)
	{
		SandWaves waves = new SandWaves();
		waves.ready(around, 60, rolled);
		return waves;
	}

	@Test
	public void gapsBetweenWavesDifferALotButNeverClose()
	{
		SandWaves waves = waves(0, 0);
		int close = 0;
		int wide = 0;
		for (int i = 0; i < waves.count() - 1; i++)
		{
			float total = 0;
			for (float across = -20; across < 20; across += 0.7f)
			{
				float gap = waves.placeAt(i + 1, across) - waves.placeAt(i, across);
				assertTrue("Gap " + gap, gap > 0.05f);
				total += gap;
			}
			float average = total / 58;
			close += average < 0.5f ? 1 : 0;
			wide += average > 1.8f ? 1 : 0;
		}
		assertTrue("Close " + close + ", wide " + wide, close > waves.count() / 8 && wide > waves.count() / 20);
	}

	// A shore with a dock and a boat 7 tiles wide off it: only the shore counts, up to the water's edge.
	@Test
	public void docksAndBoatsAreNoGround()
	{
		boolean[][] water = new boolean[104][104];
		for (int x = 0; x < 50; x++)
		{
			for (int y = 0; y < 104; y++)
			{
				boolean dock = x >= 20 && y >= 50 && y < 53;
				boolean boat = x >= 12 && x < 19 && y >= 40 && y < 62;
				water[x][y] = !dock && !boat;
			}
		}
		boolean[][] ground = Climate.wideParts(water, 9);
		for (int x = 0; x < 104; x++)
		{
			for (int y = 0; y < 104; y++)
			{
				assertEquals(x + ", " + y, x >= 50, ground[x][y]);
			}
		}
	}

	// The quick way of finding ground agrees with trying every square, on scattered ponds.
	@Test
	public void groundIsWhereASquareFits()
	{
		java.util.Random r = new java.util.Random(5);
		boolean[][] water = new boolean[60][60];
		for (int i = 0; i < 45; i++)
		{
			water[r.nextInt(60)][r.nextInt(60)] = true;
		}
		boolean[][] tried = new boolean[60][60];
		for (int x = 0; x + 9 <= 60; x++)
		{
			for (int y = 0; y + 9 <= 60; y++)
			{
				boolean fits = true;
				for (int i = 0; i < 81; i++)
				{
					fits &= !water[x + i / 9][y + i % 9];
				}
				for (int i = 0; fits && i < 81; i++)
				{
					tried[x + i / 9][y + i % 9] = true;
				}
			}
		}
		assertTrue(java.util.Arrays.deepEquals(tried, Climate.wideParts(water, 9)));
	}

	@Test
	public void sandOnlyLastsAMomentOverWater()
	{
		// New sand is dry over land, and gone from the start over water.
		assertEquals(0, Sand.wet(-1, false, 1.3f, 0.02f), 0);
		assertEquals(1.3f, Sand.wet(-1, true, 1.3f, 0.02f), 0);
		float wet = 0;
		for (int i = 0; i < 100; i++)
		{
			float next = Sand.wet(wet, true, 1.3f, 0.02f);
			assertTrue(next - wet <= 0.021f);
			wet = next;
		}
		assertEquals(1.3f, wet, 0);
		for (int i = 0; i < 100; i++)
		{
			wet = Sand.wet(wet, false, 1.3f, 0.02f);
		}
		assertEquals(0, wet, 0);
	}

	// Working out the bends ahead of time changes nothing, inside or outside what was worked out.
	@Test
	public void bendsKnownAheadAreTheSame()
	{
		SandWaves waves = new SandWaves();
		SandWaves ahead = new SandWaves();
		waves.ready(3, 3, 7);
		ahead.ready(3, 3, 7);
		ahead.bend(12, 50);
		for (int i = 0; i < waves.count(); i++)
		{
			for (float across = -80; across < 100; across += 0.37f)
			{
				assertEquals(waves.placeAt(i, across), ahead.placeAt(i, across), 0);
			}
		}
	}

	// Over a stretch's length, a front should bend by a few tiles, however close the next wave is.
	@Test
	public void frontsAreCurved()
	{
		SandWaves waves = new SandWaves();
		waves.ready(0, 40, 0);
		float bends = 0;
		int fronts = 0;
		for (int i = 0; i < waves.count(); i++)
		{
			for (float across = -100; across < 100; across += SandWaves.STRETCH)
			{
				float least = Float.MAX_VALUE;
				float most = -Float.MAX_VALUE;
				for (float t = 0; t <= SandWaves.STRETCH; t += 0.5f)
				{
					float at = waves.placeAt(i, across + t) * Sand.WAVE_LENGTH;
					least = Math.min(least, at);
					most = Math.max(most, at);
				}
				bends += most - least;
				fronts++;
			}
		}
		assertTrue("bend " + bends / fronts, bends / fronts > 2.5f);
	}

	@Test
	public void wavesKeepTheirPlacesAsTheyRoll()
	{
		SandWaves before = waves(0, 3);
		SandWaves after = waves(1, 4);
		for (float along = -20; along < 20; along += 0.37f)
		{
			assertEquals(before.move(along, 3.3f, 0.05f), after.move(along + 1, 3.3f, 0.05f), 1e-3);
		}
	}

	@Test
	public void sandNeverJumpsAcrossOrAlongAWave()
	{
		SandWaves waves = waves(0, 0);
		for (float across = -30; across < 30; across += 1.7f)
		{
			float last = Float.NaN;
			for (float along = -30; along < 30; along += 0.0005f)
			{
				float now = along + waves.move(along, across, 0.05f);
				assertTrue("At " + along, !(Math.abs(now - last) > 0.15f));
				assertTrue("Passed at " + along, !(now < last - 0.01f));
				last = now;
			}
		}
		for (float along = -10; along < 10; along += 0.61f)
		{
			float last = Float.NaN;
			for (float across = -30; across < 30; across += 0.0005f)
			{
				float now = waves.move(along, across, 0.05f);
				assertTrue("At " + across, !(Math.abs(now - last) > 0.2f));
				last = now;
			}
		}
	}

	@Test
	public void wavesAreBrokenUp()
	{
		SandWaves waves = waves(0, 0);
		int loose = 0;
		int tight = 0;
		int all = 0;
		for (int i = 0; i < waves.count(); i++)
		{
			for (float across = -40; across < 40; across += 0.5f)
			{
				float whole = waves.wholeAt(i, across);
				loose += whole < 0.1f ? 1 : 0;
				tight += whole > 0.7f ? 1 : 0;
				all++;
			}
		}
		assertEquals(0.32, loose / (double) all, 0.12);
		assertTrue(tight > all / 5);
	}

	// Nine tenths of the sand in a wave has to be packed closely, and more so towards its ends.
	@Test
	public void wavesAreThin()
	{
		SandWaves waves = waves(0, 0);
		double middle = 0;
		int middles = 0;
		double end = 0;
		int ends = 0;
		for (int i = 5; i < waves.count() - 5; i++)
		{
			for (float across = -40; across < 40; across += 0.5f)
			{
				float whole = waves.wholeAt(i, across);
				float crest = waves.placeAt(i, across);
				float half = (waves.placeAt(i + 1, across) - crest) / 2;
				float along = crest + half * 0.9f;
				float thick = along + waves.move(along, across, 0.025f) - crest;
				if (whole > 0.95f)
				{
					middle += thick;
					middles++;
				}
				else if (whole > 0 && whole < 0.2f)
				{
					end += thick;
					ends++;
				}
			}
		}
		// In average gaps.
		assertTrue("Middle " + middle / middles, middle / middles < 0.07);
		assertTrue("End " + end / ends, end / ends < middle / middles * 0.6);
	}

	@Test
	public void thicknessIsWhatItSays()
	{
		// Four fifths of the sand is within two fifths of a gap either way.
		float edge = SandWaves.gather(0.4f, 1 - SandWaves.looseness(0.05f));
		assertEquals(0.025, edge, 0.002);
	}

	@Test
	public void looseSandStaysPut()
	{
		assertEquals(0.3f, SandWaves.gather(0.3f, 0), 0.002);
	}
}
