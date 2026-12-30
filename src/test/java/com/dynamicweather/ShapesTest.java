package com.dynamicweather;

import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class ShapesTest
{
	// Batches works out which way a whole shape faces, so one triangle going round the other way would be invisible.
	private static void assertGoesRound(float[] shape)
	{
		for (int i = 0; i < shape.length; i += 6)
		{
			float turn = (shape[i + 2] - shape[i]) * (shape[i + 5] - shape[i + 1])
				- (shape[i + 3] - shape[i + 1]) * (shape[i + 4] - shape[i]);
			assertTrue("Triangle " + i / 6, turn > 0);
		}
	}

	@Test
	public void flakesGoRoundTheSameWay()
	{
		for (float[] shape : SnowShapes.SHAPES)
		{
			assertGoesRound(shape);
		}
	}

	@Test
	public void ashGoesRoundTheSameWay()
	{
		for (float[] shape : AshShapes.SHAPES)
		{
			assertGoesRound(shape);
		}
	}

	@Test
	public void ripplesGoRoundTheSameWay()
	{
		for (int sides : new int[]{6, 10, 14})
		{
			float[] ring = new float[sides * 12];
			RainShapes.ring(ring, 20, 6);
			assertGoesRound(ring);
		}
	}

	@Test
	public void splashesOnWallsAlwaysFall()
	{
		for (float[][] frames : RainShapes.wallSplashes())
		{
			for (int i = 0; i < frames[0].length; i += 5)
			{
				float last = 0;
				for (float[] droplets : frames)
				{
					if (droplets[i + 4] == 0)
					{
						continue;
					}
					assertTrue("Falls", droplets[i + 2] > last);
					assertTrue("In front of the wall", droplets[i + 1] > 0);
					last = droplets[i + 2];
					double reach = Math.hypot(Math.hypot(droplets[i], droplets[i + 1]), droplets[i + 2]) + Rain.DROPLET_WIDTH / 2;
					assertTrue("Reaches " + reach, reach <= RainShapes.WALL_REACH && droplets[i + 3] <= RainShapes.WALL_REACH);
				}
			}
		}
	}

	@Test
	public void dropletsStayWithinTheSplashReach()
	{
		for (float[][] frames : RainShapes.splashes())
		{
			for (float[] droplets : frames)
			{
				for (int i = 0; i < droplets.length; i += 5)
				{
					double top = droplets[i + 1] - droplets[i + 3];
					double reach = Math.hypot(Math.hypot(droplets[i], droplets[i + 2]), top) + Rain.DROPLET_WIDTH / 2;
					assertTrue("Reaches " + reach, reach <= RainShapes.SPLASH_REACH);
				}
			}
		}
	}
}
