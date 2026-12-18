package com.immersiveweather;

// One falling rain drop or snowflake.
class Drop
{
	// Where it is now, in scene coordinates.
	float east;
	float down;
	float north;
	// Height above the ground under the drop, in local units.
	float height;
	int ground;
	// Where the drop lands; it starts upwind of here.
	int landEast;
	int landNorth;
	// Sideways travel for each unit fallen.
	float driftEast;
	float driftNorth;
	// Height above the ground where the drop ends: 0, or a guessed roof height over a roofed tile.
	int stopHeight;
	// Lands on water.
	boolean onWater;
	// Not drawn this time, as it lands where another sky has the say.
	boolean absent;
	// Not replaced once it lands.
	boolean last;
	// How dense the weather was where it was placed, from 0 to 1. Drops are placed as often as it's dense there; as the
	// player moves away it's drawn only while the density there now is above keep times that, so it thins out.
	float placed = 1;
	float keep;
	// Its size, and how fast it falls next to the others.
	float size = 1;
	float pace = 1;
	// For snow: the flake's shape, where in its sway it is and that one's sine and cosine, and the sine and cosine of
	// which way it's turned.
	int shape;
	float phase;
	float phaseSin;
	float phaseCos;
	float sin;
	float cos;
}
