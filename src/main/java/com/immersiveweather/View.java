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
	final Terrain terrain;
	// The player's tile, which the weather falls around, and its height.
	final LocalPoint centre;
	final int ground;
	// A tile in the middle of the view. Objects are skipped when their tile is off screen, as the player's is when
	// zoomed in close, so what's drawn is attached here.
	final LocalPoint anchor;
	final int anchorPlane;
	// On a roofed tile: the floors above are hidden, so nothing falls over any roof.
	final boolean indoors;
	// Seconds since the last frame.
	final float dt;
	final float cameraEast;
	final float cameraDown;
	final float cameraNorth;
	// How far ahead of the camera the anchor can be.
	private static final float ANCHOR_REACH = 2000;

	// The way the camera looks, and the screen's sideways and upright directions.
	private final float lookEast;
	private final float lookDown;
	private final float lookNorth;
	private final float acrossEast;
	private final float acrossNorth;
	private final float upEast;
	private final float upDown;
	private final float upNorth;
	// How far the screen reaches to each side and up, for each unit ahead of the camera.
	private final float spreadAcross;
	private final float spreadUp;
	// Screen pixels across one local unit at one unit ahead of the camera; zooming changes this, not the distance.
	final float scale;
	// Drops are hidden while they're closer than this to the camera, so none fill the screen.
	private final int nearCamera;
	// How far past the edges of the screen things are still drawn, so none that are partly in view get cut off.
	private final float margin;

	View(Client client, WorldView wv, Climate climate, Terrain terrain, LocalPoint centre, boolean indoors,
		int nearCamera, float margin, float dt)
	{
		this.wv = wv;
		this.climate = climate;
		this.terrain = terrain;
		this.centre = centre;
		this.indoors = indoors;
		this.nearCamera = nearCamera;
		this.margin = margin;
		this.dt = dt;
		ground = terrain.height(centre.getX(), centre.getY());
		cameraEast = client.getCameraFpX();
		cameraNorth = client.getCameraFpY();
		cameraDown = client.getCameraFpZ();
		double yaw = client.getCameraFpYaw();
		double pitch = client.getCameraFpPitch();
		float sinYaw = (float) Math.sin(yaw);
		float cosYaw = (float) Math.cos(yaw);
		float sinPitch = (float) Math.sin(pitch);
		float cosPitch = (float) Math.cos(pitch);
		lookEast = -sinYaw * cosPitch;
		lookDown = sinPitch;
		lookNorth = cosYaw * cosPitch;
		acrossEast = cosYaw;
		acrossNorth = sinYaw;
		upEast = -sinYaw * sinPitch;
		upDown = -cosPitch;
		upNorth = cosYaw * sinPitch;
		// The same projection the game draws with.
		int scale = client.getScale();
		boolean known = scale > 0 && client.getViewportWidth() > 0 && client.getViewportHeight() > 0;
		spreadAcross = known ? client.getViewportWidth() / 2f / scale : Float.POSITIVE_INFINITY;
		spreadUp = known ? client.getViewportHeight() / 2f / scale : Float.POSITIVE_INFINITY;
		this.scale = known ? scale : Float.POSITIVE_INFINITY;

		// Where the middle of the view meets the ground.
		double across = pitch <= 0 ? ANCHOR_REACH : Math.max(0, Math.min(ANCHOR_REACH, (ground - cameraDown) / Math.tan(pitch)));
		int sceneX = (int) (cameraEast - sinYaw * across) >> Perspective.LOCAL_COORD_BITS;
		int sceneY = (int) (cameraNorth + cosYaw * across) >> Perspective.LOCAL_COORD_BITS;
		boolean onMap = sceneX >= 0 && sceneY >= 0 && sceneX < wv.getSizeX() && sceneY < wv.getSizeY()
			&& wv.getScene().getTiles()[0][sceneX][sceneY] != null;
		anchor = onMap ? LocalPoint.fromScene(sceneX, sceneY, wv) : centre;
		// The ground floor has a tile everywhere; upper floors may not.
		anchorPlane = onMap ? 0 : wv.getPlane();
	}

	// How far a place is from the camera, or -1 if it's off screen or too near to draw.
	float distance(float east, float down, float north)
	{
		float dx = east - cameraEast;
		float dy = down - cameraDown;
		float dz = north - cameraNorth;
		float ahead = dx * lookEast + dy * lookDown + dz * lookNorth;
		if (ahead < 0
			|| Math.abs(dx * acrossEast + dz * acrossNorth) > ahead * spreadAcross + margin
			|| Math.abs(dx * upEast + dy * upDown + dz * upNorth) > ahead * spreadUp + margin)
		{
			return -1;
		}
		float distance = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
		return distance < nearCamera ? -1 : distance;
	}
}
