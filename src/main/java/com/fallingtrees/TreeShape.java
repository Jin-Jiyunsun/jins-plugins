package com.fallingtrees;

/**
 * A tree's height and canopy reach in model units, and its leaf colour (packed HSL, -1 for no leaves).
 */
final class TreeShape
{
	final float height;
	final double reach;
	final int leafColour;

	TreeShape(float height, double reach, int leafColour)
	{
		this.height = height;
		this.reach = reach;
		this.leafColour = leafColour;
	}
}
