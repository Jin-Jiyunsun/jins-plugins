package com.dynamicweather;

// What a drop leaves where it lands: a splash, a ripple or a resting flake.
class Landed
{
	// In scene coordinates, which move when the scene does.
	float east;
	final float down;
	float north;
	final int shape;
	final float size;
	// The sine and cosine of which way it's turned.
	final float sin;
	final float cos;
	// How steeply what it's on goes down towards the east and the north: 1 is 45 degrees.
	float slopeEast;
	float slopeNorth;
	// Which way the wall it's on faces, or none.
	int wall;
	// How far the drop went sideways for each unit it fell when it hit.
	float leanEast;
	float leanNorth;
	// The tile of the roof or wall it's on, packed as in Roofs, or 0 on the ground.
	int roofTile;
	// The drop started falling when it was night in 117 HD.
	boolean night;
	// In seconds.
	float age;
	// How long it lasts next to the others.
	float lasting = 1;

	Landed(float east, float down, float north, int shape, float size, float sin, float cos)
	{
		this.east = east;
		this.down = down;
		this.north = north;
		this.shape = shape;
		this.size = size;
		this.sin = sin;
		this.cos = cos;
	}

	// How much further down the slope is, this far from the middle.
	float drop(float east, float north)
	{
		return east * slopeEast + north * slopeNorth;
	}
}
