package com.dynamicweather;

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
	// The same right now, with gusts, and how strong the wind is, up to about 1 and under 0 in a lull.
	float leanEast;
	float leanNorth;
	float force;
	// Started falling when it was night in 117 HD.
	boolean night;
	// Height above the ground where the drop ends: 0, or a roof's height over the ground.
	int stopHeight;
	// Ends on a roof model or a higher floor, not a guessed roof.
	boolean onRoof;
	// The same for the leaves of a tree.
	boolean onLeaves;
	// The tile that roof belongs to, packed as in Roofs.
	int roofTile;
	// Which way the wall it ends on faces, or none.
	int wall;
	// Lands on water, or on lava.
	boolean onWater;
	boolean onLava;
	// Not drawn this time, as it lands where there's none or less of its sky's weather.
	boolean absent;
	// Not replaced once it lands.
	boolean last;
	// It shows this far from the player, squared, in local units. The weather's fade comes from how far that is for each.
	float within;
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

	// How much further it has to fall.
	float left()
	{
		return height - stopHeight;
	}
}
