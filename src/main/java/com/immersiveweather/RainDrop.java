package com.immersiveweather;

import lombok.Getter;
import lombok.Setter;
import net.runelite.api.Model;
import net.runelite.api.RuneLiteObjectController;

// One falling streak, placed straight into the scene.
class RainDrop extends RuneLiteObjectController
{
	@Getter
	@Setter
	private Model model;

	// Height above the ground under the drop, in local units.
	float height;
	int ground;
	// Where the drop lands; it starts upwind of here.
	int landX;
	int landY;
	// Degrees from vertical.
	int angle;
	// Sideways travel for each unit fallen, east and north.
	float driftX;
	float driftY;
	// Height above the ground where the drop ends: 0, or a guessed roof height over a roofed tile.
	int stopHeight;
	// Not replaced once it lands.
	boolean last;
}
