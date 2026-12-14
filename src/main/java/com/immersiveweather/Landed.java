package com.immersiveweather;

import lombok.RequiredArgsConstructor;

// What a drop leaves where it lands: a splash, a ripple or a resting flake.
@RequiredArgsConstructor
class Landed
{
	final float east;
	final float down;
	final float north;
	final int shape;
	final float size;
	// The sine and cosine of which way it's turned.
	final float sin;
	final float cos;
	// In seconds.
	float age;
}
