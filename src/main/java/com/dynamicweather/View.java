package com.dynamicweather;

import net.runelite.api.Client;
import net.runelite.api.Constants;
import net.runelite.api.Scene;
import net.runelite.api.Tile;
import net.runelite.api.Perspective;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.gameval.VarbitID;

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
	// The game hides every floor above the player's, as it does indoors or with its option to hide roofs.
	private final boolean upperHidden;
	// The roof removal plugin's roof at each tile on each floor, and the ones it's hiding now.
	private final int[][][] roofIds;
	private int[] hiddenRoofs;
	private int hidden;
	// The roof map covers more than the scene, which sits this many tiles in from its edges.
	private int roofOffset;
	private static final int MAX_HIDDEN = 64;
	// Whether the roof over the player is hidden, so the room below shows.
	private final boolean indoors;
	// Rooms further from the player than this don't have the rain in front of them cleared.
	private static final float ROOM_REACH = 16 * Perspective.LOCAL_TILE_SIZE;
	// About how high a room's walls are, and each floor above the one below.
	private static final int ROOM_HEIGHT = 240;
	// Seconds since the last frame.
	final float dt;
	final float cameraEast;
	final float cameraDown;
	final float cameraNorth;
	// How far ahead of the camera the anchor can be.
	private static final float ANCHOR_REACH = 2000;
	// Room for the camera to start turning before the frame is drawn, in radians.
	private static final float LEAST_TURN = 0.005f;

	// The way the camera looks, and the screen's sideways and upright directions.
	private final double yaw;
	private final double pitch;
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
	// How far past the edges of the screen things are still drawn, besides their own size.
	private final float margin;

	// The centre is the player's tile, and the player is where they're drawn.
	// The view of the last frame, if there was one, shows how fast the camera is moving.
	View(Client client, WorldView wv, Climate climate, Terrain terrain, LocalPoint centre, LocalPoint player,
		int nearCamera, float margin, float dt, View last)
	{
		this.wv = wv;
		this.climate = climate;
		this.terrain = terrain;
		this.centre = centre;
		this.nearCamera = nearCamera;
		this.dt = dt;
		ground = terrain.height(centre.getX(), centre.getY());
		cameraEast = client.getCameraFpX();
		cameraNorth = client.getCameraFpY();
		cameraDown = client.getCameraFpZ();
		yaw = client.getCameraFpYaw();
		pitch = client.getCameraFpPitch();
		// The camera moves on before the frame is drawn. What's on screen is worked out from halfway to where it's
		// heading, with room for it to stay put or get there.
		double turn = last == null ? 0 : Math.IEEEremainder(yaw - last.yaw, 2 * Math.PI) / 2;
		double tilt = last == null ? 0 : (pitch - last.pitch) / 2;
		float sinYaw = (float) Math.sin(yaw + turn);
		float cosYaw = (float) Math.cos(yaw + turn);
		float sinPitch = (float) Math.sin(pitch + tilt);
		float cosPitch = (float) Math.cos(pitch + tilt);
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
		this.scale = known ? scale : Float.POSITIVE_INFINITY;
		double room = LEAST_TURN + Math.max(Math.abs(turn), Math.abs(tilt));
		spreadAcross = known ? spread(client.getViewportWidth() / 2f / scale, room) : Float.POSITIVE_INFINITY;
		spreadUp = known ? spread(client.getViewportHeight() / 2f / scale, room) : Float.POSITIVE_INFINITY;
		this.margin = last == null ? margin : margin + (float) Math.hypot(cameraDown - last.cameraDown,
			Math.hypot(cameraEast - last.cameraEast, cameraNorth - last.cameraNorth));

		// Where the middle of the view meets the ground.
		double across = pitch <= 0 ? ANCHOR_REACH : Math.max(0, Math.min(ANCHOR_REACH, (ground - cameraDown) / Math.tan(pitch)));
		int sceneX = (int) (cameraEast - sinYaw * across) >> Perspective.LOCAL_COORD_BITS;
		int sceneY = (int) (cameraNorth + cosYaw * across) >> Perspective.LOCAL_COORD_BITS;
		boolean onMap = sceneX >= 0 && sceneY >= 0 && sceneX < wv.getSizeX() && sceneY < wv.getSizeY()
			&& wv.getScene().getTiles()[0][sceneX][sceneY] != null;
		anchor = onMap ? LocalPoint.fromScene(sceneX, sceneY, wv) : centre;
		// The ground floor has a tile everywhere; upper floors may not.
		anchorPlane = onMap ? 0 : wv.getPlane();

		Scene scene = wv.getScene();
		int mode = scene == null ? 0 : scene.getRoofRemovalMode();
		// A roof removal plugin turns the game's option on, then hides only some roofs, such as the one over the player.
		upperHidden = mode == 0 && (Terrain.isRoofed(wv, player.getSceneX(), player.getSceneY())
			|| client.getVarbitValue(VarbitID.OPTION_HIDE_ROOFTOPS) != 0);
		roofIds = mode == 0 ? null : scene.getRoofs();
		if (roofIds != null)
		{
			roofOffset = (roofIds[0].length - wv.getSizeX()) / 2;
			findHiddenRoofs(client, wv, player, mode);
		}
		indoors = isOpenRoom(player.getX(), player.getY());
	}

	// Whether the roof over a place is hidden, with nothing left over it such as the top of a large tree.
	private boolean isOpenRoom(int x, int y)
	{
		if (!isRoofHidden(terrain.roofTile(x, y)))
		{
			return false;
		}
		int tree = terrain.leaves().treeAt(x, y);
		return tree >> 16 <= wv.getPlane() || isRoofHidden(tree);
	}

	// Whether something in the air is above an open room or in front of one, while the player is indoors.
	boolean isOverRoom(float east, float down, float north)
	{
		if (!indoors)
		{
			return false;
		}
		float floor = ground - wv.getPlane() * ROOM_HEIGHT;
		return isRoomAt(east, north) || isRoomBehind(east, down, north, floor) || isRoomBehind(east, down, north, floor - ROOM_HEIGHT);
	}

	// Follows the line of sight past a place on to the given height, and looks for a room there.
	private boolean isRoomBehind(float east, float down, float north, float height)
	{
		if (down <= cameraDown || height < down)
		{
			return false;
		}
		float share = (height - cameraDown) / (down - cameraDown);
		return isRoomAt(cameraEast + (east - cameraEast) * share, cameraNorth + (north - cameraNorth) * share);
	}

	private boolean isRoomAt(float east, float north)
	{
		return Math.abs(east - centre.getX()) < ROOM_REACH && Math.abs(north - centre.getY()) < ROOM_REACH
			&& isOpenRoom((int) east, (int) north);
	}

	// How far the screen reaches for each unit ahead, once the camera may have turned by the given angle.
	private static float spread(float spread, double turn)
	{
		return spread + (float) turn * (1 + spread * spread);
	}

	// Works out which roofs the roof removal plugin is hiding, the way the game does from the tiles it names: the
	// player's, the hovered one, the walk destination's, and those between the camera and the player.
	private void findHiddenRoofs(Client client, WorldView wv, LocalPoint player, int mode)
	{
		hiddenRoofs = new int[MAX_HIDDEN];
		if ((mode & Constants.ROOF_FLAG_POSITION) != 0)
		{
			hideRoofsAt(player.getX(), player.getY());
		}
		if ((mode & Constants.ROOF_FLAG_HOVERED) != 0)
		{
			Tile tile = wv.getSelectedSceneTile();
			if (tile != null)
			{
				hideRoofsAt(tile.getLocalLocation().getX(), tile.getLocalLocation().getY());
			}
		}
		if ((mode & Constants.ROOF_FLAG_DESTINATION) != 0)
		{
			LocalPoint destination = client.getLocalDestinationLocation();
			if (destination != null)
			{
				hideRoofsAt(destination.getX(), destination.getY());
			}
		}
		if ((mode & Constants.ROOF_FLAG_BETWEEN) != 0)
		{
			float dx = player.getX() - cameraEast;
			float dy = player.getY() - cameraNorth;
			int steps = Math.min(64, (int) (Math.sqrt(dx * dx + dy * dy) / (Perspective.LOCAL_TILE_SIZE / 2f)));
			for (int i = 0; i < steps; i++)
			{
				hideRoofsAt((int) (cameraEast + dx * i / steps), (int) (cameraNorth + dy * i / steps));
			}
		}
	}

	private void hideRoofsAt(int x, int y)
	{
		int sx = (x >> Perspective.LOCAL_COORD_BITS) + roofOffset;
		int sy = (y >> Perspective.LOCAL_COORD_BITS) + roofOffset;
		for (int[][] floor : roofIds)
		{
			if (sx < 0 || sy < 0 || sx >= floor.length || sy >= floor[sx].length)
			{
				return;
			}
			int id = floor[sx][sy];
			if (id > 0 && !isHidden(id) && hidden < MAX_HIDDEN)
			{
				hiddenRoofs[hidden++] = id;
			}
		}
	}

	private boolean isHidden(int id)
	{
		for (int i = 0; i < hidden; i++)
		{
			if (hiddenRoofs[i] == id)
			{
				return true;
			}
		}
		return false;
	}

	// Whether a roof is hidden now, given the tile it belongs to. Ones no higher than the player's floor never are.
	boolean isRoofHidden(int tile)
	{
		if (tile >> 16 <= wv.getPlane())
		{
			return false;
		}
		if (upperHidden || hidden == 0)
		{
			return upperHidden;
		}
		int x = tile >> 8 & 0xFF;
		int y = tile & 0xFF;
		byte[][][] marks = wv.getTileSettings();
		// The renderers go by the roof the floor below it is under, counting from the real floor where there's a bridge.
		int floor = (tile >> 16) + ((marks[1][x][y] & Constants.TILE_FLAG_BRIDGE) != 0 ? 1 : 0);
		int sx = x + roofOffset;
		int sy = y + roofOffset;
		if (floor > roofIds.length || sx >= roofIds[floor - 1].length || sy >= roofIds[floor - 1][sx].length
			|| floor < marks.length && (marks[floor][x][y] & Constants.TILE_FLAG_VIS_BELOW) != 0)
		{
			return false;
		}
		int id = roofIds[floor - 1][sx][sy];
		return id > 0 && isHidden(id);
	}

	// How far a place is from the camera, or -1 if it's too near to draw or nothing within the given reach of it is on
	// screen.
	float distance(float east, float down, float north, float reach)
	{
		float dx = east - cameraEast;
		float dy = down - cameraDown;
		float dz = north - cameraNorth;
		float ahead = dx * lookEast + dy * lookDown + dz * lookNorth;
		float past = margin + reach;
		// How far inside the edges it is, sideways and upwards.
		float across = ahead * spreadAcross + past - Math.abs(dx * acrossEast + dz * acrossNorth);
		float up = ahead * spreadUp + past - Math.abs(dx * upEast + dy * upDown + dz * upNorth);
		if (ahead < 0 || across < 0 || up < 0)
		{
			return -1;
		}
		float distance = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
		return distance < nearCamera ? -1 : distance;
	}

	// Whether there's water at a spot, by the shore itself rather than whole tiles.
	boolean isWaterAt(int x, int y)
	{
		return climate.isWaterAt(x >> Perspective.LOCAL_COORD_BITS, y >> Perspective.LOCAL_COORD_BITS) && !terrain.isUpstairs(x, y)
			&& terrain.isPaintedAt(x, y);
	}
}
