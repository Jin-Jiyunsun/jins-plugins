package com.dynamicweather;

// A drop hanging from or falling off a roof or leaves. A bead swells at the edge, stretches and thins as it sinks, breaks off
// and snaps into a small droplet. All of it is one triangle, with its tip at the edge until it breaks off.
class Drip
{
	float east;
	float north;
	float down;
	float fall;
	int ground;
	// The tile of the roof or tree, packed as in Roofs, or 0 once the scene has changed.
	int tile;
	float age;
	// How long it swells and then sinks, in seconds.
	float form;
	float pull;
	float pace;
	// The steady wind and the speed of the gusts there, in units a second.
	float windEast;
	float windNorth;
	float gust;
	// Set once it breaks off: how fast the wind speeds it up sideways, in units a second each second.
	boolean loose;
	float pushEast;
	float pushNorth;

	// How far its lowest point is below the edge, how far its tip is above that, and how wide it is.
	float bottom;
	float length;
	float width;
	// From 0 while it hangs to 1 as a droplet.
	float snapped;
	// How far the wind has carried it, and how far sideways it goes for each unit it falls.
	float blownEast;
	float blownNorth;
	float leanEast;
	float leanNorth;

	void shape(Rain rain)
	{
		float swelling = Math.min(1, age / Math.max(0.001f, form));
		// Water runs in evenly, so it's quick to show and slower to fill out.
		float size = (float) Math.sqrt(swelling);
		float pulled = Math.min(1, Math.max(0, age - form) / Math.max(0.001f, pull));
		float falling = Math.max(0, age - form - pull);
		snapped = Math.min(1, falling / Math.max(0.001f, rain.eaveSnap));
		// It sinks slowly, then faster and faster, and goes on falling at the speed it had when it broke off.
		float speed = falling > 0 ? startSpeed(rain) : 0;
		float gravity = gravity(rain);
		float sunk = rain.eavePull * pulled * pulled * pulled;
		bottom = rain.eaveBead * size + sunk + speed * falling + gravity * falling * falling / 2;
		speed += gravity * falling;
		blownEast = pushEast * falling * falling / 2;
		blownNorth = pushNorth * falling * falling / 2;
		leanEast = falling > 0 ? pushEast * falling / speed : 0;
		leanNorth = falling > 0 ? pushNorth * falling / speed : 0;

		float droplet = Math.min(Math.max(rain.eaveLongest, rain.eaveLength), rain.eaveLength + speed * rain.eaveStretch / 1000);
		float left = 1 - snapped;
		length = mix(rain.eaveBead * size, droplet, snapped) + sunk * left * left;
		width = mix(rain.eaveBeadWidth * size, rain.eaveWidth, pulled * pulled * pulled);
	}

	// How long it takes to land after it breaks off, in seconds.
	float fallSeconds(Rain rain)
	{
		float speed = startSpeed(rain);
		float gravity = gravity(rain);
		float left = Math.max(0, fall - rain.eaveBead - rain.eavePull);
		return ((float) Math.sqrt(speed * speed + 2 * gravity * left) - speed) / gravity;
	}

	private float startSpeed(Rain rain)
	{
		return 3 * rain.eavePull / Math.max(0.001f, pull);
	}

	private float gravity(Rain rain)
	{
		return Math.max(1, rain.eaveGravity * pace);
	}

	static float mix(float from, float to, float share)
	{
		return from + (to - from) * share;
	}
}
