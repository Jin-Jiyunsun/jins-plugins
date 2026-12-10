package com.fallingtrees;

/**
 * A tree's height and canopy reach in model units, its leaf colour (packed HSL, -1 for no leaves) and its trunk's
 * colour (packed HSL).
 */
final class TreeShape
{
	final float height;
	final double reach;
	final int leafColour;
	final int barkColour;

	TreeShape(float height, double reach, int leafColour, int barkColour)
	{
		this.height = height;
		this.reach = reach;
		this.leafColour = leafColour;
		this.barkColour = barkColour;
	}
}
