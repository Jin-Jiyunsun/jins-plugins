package com.makeoverapprentice;

import java.util.Arrays;
import java.util.stream.IntStream;
import javax.annotation.Nullable;
import lombok.Value;

/** The parts of a hat or cat ears that are drawn over a head. */
@Value
class HatInFront
{
	int[] points;
	/** How much nearer to the camera they go for graphics plugins, which draw by depth. */
	double nearer;

	/** Both as one, as near as the nearest. */
	static HatInFront join(@Nullable HatInFront one, HatInFront other)
	{
		return one == null ? other : new HatInFront(
			IntStream.concat(Arrays.stream(one.points), Arrays.stream(other.points)).toArray(), Math.max(one.nearer, other.nearer));
	}
}
