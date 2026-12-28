package com.makeoverapprentice;

import lombok.Value;

/** The parts of a hat that are drawn over a chosen head. */
@Value
class HatInFront
{
	int[] points;
	/** How much nearer to the camera they go for graphics plugins, which draw by depth. */
	double nearer;
}
