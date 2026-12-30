package com.dynamicweather;

import static org.junit.Assert.assertEquals;
import org.junit.Test;

public class SpreadTest
{
	@Test
	public void findsTheNearestRecentSpot()
	{
		Spread spread = new Spread();
		assertEquals(Long.MAX_VALUE, spread.room(0, 0));
		spread.add(-100, 0);
		spread.add(150, 0);
		assertEquals(100 * 100, spread.room(0, 0));
		spread.advance(0.3f);
		spread.add(0, 200);
		spread.advance(0.1f);
		assertEquals(200 * 200, spread.room(0, 0));
		spread.advance(1);
		assertEquals(Long.MAX_VALUE, spread.room(0, 0));
	}
}
