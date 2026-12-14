package com.immersiveweather;

import net.runelite.api.Client;
import net.runelite.api.Perspective;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;

// What falling weather needs to know about the current frame. Places are in scene coordinates: east, down and north.
class View
{
	final WorldView wv;
	final Climate climate;
	// The player's tile, which the weather falls around, and its height.
	final LocalPoint centre;
	final int ground;
	// On a roofed tile: the floors above are hidden, so nothing falls over any roof.
	final boolean indoors;
	// Seconds since the last frame.
	final float dt;
	final float cameraEast;
	final float cameraDown;
	final float cameraNorth;
	// The way the camera looks.
	private final float lookEast;
	private final float lookDown;
	private final float lookNorth;
	// Drops are hidden while they're closer than this to the camera, so none fill the screen.
	private final int nearCamera;

	View(Client client, WorldView wv, Climate climate, LocalPoint centre, boolean indoors, int nearCamera, float dt)
	{
		this.wv = wv;
		this.climate = climate;
		this.centre = centre;
		this.indoors = indoors;
		this.nearCamera = nearCamera;
		this.dt = dt;
		ground = Perspective.getTileHeight(client, centre, wv.getPlane());
		cameraEast = client.getCameraFpX();
		cameraNorth = client.getCameraFpY();
		cameraDown = client.getCameraFpZ();
		double yaw = client.getCameraFpYaw();
		double pitch = client.getCameraFpPitch();
		lookEast = (float) (-Math.sin(yaw) * Math.cos(pitch));
		lookDown = (float) Math.sin(pitch);
		lookNorth = (float) (Math.cos(yaw) * Math.cos(pitch));
	}

	// How far a place is from the camera, or -1 if it's behind it or too near to draw.
	float distance(float east, float down, float north)
	{
		float dx = east - cameraEast;
		float dy = down - cameraDown;
		float dz = north - cameraNorth;
		if (dx * lookEast + dy * lookDown + dz * lookNorth < 0)
		{
			return -1;
		}
		float distance = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
		return distance < nearCamera ? -1 : distance;
	}
}
