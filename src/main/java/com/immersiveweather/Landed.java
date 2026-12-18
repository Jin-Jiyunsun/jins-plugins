package com.immersiveweather;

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
	// In seconds.
	float age;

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
}
