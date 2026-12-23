package com.dynamicweather;

import static org.junit.Assert.assertEquals;
import java.util.Random;
import org.junit.Test;

public class FadeTest
{
	private static final float START = 0.2f;
	private static final float POWER = 2;
	private static final int COUNT = 400_000;
	private static final int BANDS = 10;

	private final Fade fade = new Fade(START, POWER);

	// How dense the weather should be at a squared share of the radius.
	private static double density(double squared)
	{
		double t = Math.min(1, (1 - Math.sqrt(squared)) / (1 - START));
		return Math.pow(t * t * (3 - 2 * t), POWER);
	}

	private static double average(double from, double to)
	{
		double total = 0;
		for (int i = 0; i < 1000; i++)
		{
			total += density(from + (to - from) * (i + 0.5) / 1000);
		}
		return total / 1000;
	}

	@Test
	public void dropsLandAsDenselyAsTheFade()
	{
		Random r = new Random(1);
		int[] landed = new int[BANDS];
		for (int i = 0; i < COUNT; i++)
		{
			landed[(int) (fade.forDrop() * r.nextFloat() * BANDS)]++;
		}
		for (int i = 0; i < BANDS; i++)
		{
			double expected = average(i / (double) BANDS, (i + 1) / (double) BANDS) / average(0, 1) / BANDS;
			assertEquals(expected, landed[i] / (double) COUNT, 0.005);
		}
	}

	@Test
	public void specksShowAsDenselyAsTheFade()
	{
		int[] showing = new int[BANDS];
		for (int i = 0; i < COUNT; i++)
		{
			float within = fade.forSpeck();
			for (int band = 0; band < BANDS; band++)
			{
				showing[band] += within > band / (float) BANDS ? 1 : 0;
			}
		}
		for (int band = 0; band < BANDS; band++)
		{
			assertEquals(density(band / (double) BANDS), showing[band] / (double) COUNT, 0.005);
		}
	}

	@Test
	public void theShareIsTheAverageOverTheSquare()
	{
		assertEquals(Math.PI / 4 * average(0, 1), fade.share, 0.001);
	}
}
