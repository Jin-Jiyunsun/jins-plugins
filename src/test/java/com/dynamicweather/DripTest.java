package com.dynamicweather;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class DripTest
{
	private static final float FRAME = 1 / 60f;

	@Test
	public void stretchesBreaksOffAndSnapsIntoADroplet()
	{
		Rain rain = new Rain(null);
		Drip drip = new Drip();
		drip.form = Rain.EAVE_FORM_SECONDS;
		drip.pull = Rain.EAVE_PULL_SECONDS;
		drip.pace = 1;
		float bottom = 0;
		float length = 0;
		float step = 0;
		float longest = 0;
		float hanging = drip.form + drip.pull;
		for (drip.age = FRAME; drip.age < hanging + 0.3f; drip.age += FRAME)
		{
			drip.shape(rain);
			if (drip.age <= hanging)
			{
				assertEquals("Its tip stays at the edge", drip.bottom, drip.length, 0.01f);
				assertTrue("It only gets longer", drip.length >= length);
			}
			else
			{
				assertTrue("Its tip leaves the edge", drip.length < drip.bottom);
			}
			if (drip.age > drip.form)
			{
				assertTrue("It never slows down", drip.bottom - bottom >= step - 0.1f);
				step = drip.bottom - bottom;
			}
			longest = Math.max(longest, drip.length);
			bottom = drip.bottom;
			length = drip.length;
			if (drip.age > hanging + Rain.EAVE_SNAP)
			{
				assertTrue("It snaps small", drip.age > hanging + Rain.EAVE_SNAP + 2 * FRAME || drip.length < longest * 0.6f);
				assertTrue("It only stretches so far as it falls", drip.length <= Rain.EAVE_LONGEST);
			}
		}
		assertTrue(longest > 0.9f * (Rain.EAVE_BEAD + Rain.EAVE_PULL));
	}

	@Test
	public void landsWhereTheWindTakesIt()
	{
		Rain rain = new Rain(null);
		Drip drip = new Drip();
		drip.form = Rain.EAVE_FORM_SECONDS;
		drip.pull = Rain.EAVE_PULL_SECONDS;
		drip.pace = 1;
		drip.fall = 300;
		drip.pushEast = 500;
		float seconds = drip.fallSeconds(rain);
		drip.age = drip.form + drip.pull;
		drip.shape(rain);
		assertEquals("It hangs still", 0, drip.blownEast, 0);
		drip.age += seconds;
		drip.shape(rain);
		assertEquals(drip.fall, drip.bottom, 0.1f);
		assertEquals(drip.pushEast * seconds * seconds / 2, drip.blownEast, 0.1f);
		assertTrue("It leans a little", drip.leanEast > 0.1f && drip.leanEast < 0.25f);
	}
}
