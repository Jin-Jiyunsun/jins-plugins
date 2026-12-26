package com.dynamicweather;

import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class BatchesTest
{
	// Up is negative.
	@Test
	public void trianglesAreMadeFacingUp()
	{
		float[] x = new float[3];
		float[] y = new float[3];
		float[] z = new float[3];
		for (int i = 0; i < 512; i++)
		{
			Batches.spread(i, x, y, z);
			float down = (z[1] - z[0]) * (x[2] - x[0]) - (x[1] - x[0]) * (z[2] - z[0]);
			assertTrue(down < 0);
			assertTrue(y[0] == y[1] && y[1] == y[2]);
		}
	}
}
