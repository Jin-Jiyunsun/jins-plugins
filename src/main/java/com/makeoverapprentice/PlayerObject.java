package com.makeoverapprentice;

import com.makeoverapprentice.PlayerCopy.Spot;
import net.runelite.api.Client;
import net.runelite.api.Constants;
import net.runelite.api.Model;
import net.runelite.api.Perspective;
import net.runelite.api.Player;
import net.runelite.api.RuneLiteObject;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;

/** An object that's drawn where the player is, such as the worn head. */
class PlayerObject extends RuneLiteObject
{
	// How much nearer to the camera the game is told it is.
	private static final int NEARER = 100;
	// How far a copy can be from the player.
	private static final int REACH = 8 * Perspective.LOCAL_TILE_SIZE;

	private final Client client;
	private final Runnable faceCamera;
	private final PlayerCopy copy;
	// The world it's shown in, the main one or a boat's own, or null while it isn't.
	private WorldView shownIn;
	// Where the player is.
	private Spot player;
	// Where the game is told it is, while a copy of the player can still turn up elsewhere, or null.
	private Spot told;
	// Its points before they were moved from there to where it should be, or null.
	private float[][] unmoved;

	/**
	 * @param faceCamera puts the model in place for the camera, which moves just before the game asks for it
	 * @param copy       the copy of the player to stand at instead, if there's one
	 */
	PlayerObject(Client client, Model model, Runnable faceCamera, PlayerCopy copy)
	{
		super(client);
		this.client = client;
		this.faceCamera = faceCamera;
		this.copy = copy;
		setModel(model);
	}

	@Override
	public void setModel(Model model)
	{
		moveBack();
		super.setModel(model);
	}

	@Override
	public Model getModel()
	{
		if (shownIn != null)
		{
			moveBack();
			if (told == null)
			{
				faceCamera.run();
			}
			else
			{
				Spot spot = spot();
				put(spot);
				faceCamera.run();
				put(told);
				move(spot);
			}
		}
		return super.getModel();
	}

	/** Shows it where the player is, which has to be known. */
	void show(Player player)
	{
		settle();
		if (shownIn != player.getWorldView())
		{
			// It can still be in another world.
			hide();
			shownIn = player.getWorldView();
		}
		place(player);
		if (copy.isExpected() && client.isGpu())
		{
			told = nearer(guess());
			put(told);
		}
		if (!client.isRuneLiteObjectRegistered(this))
		{
			client.registerRuneLiteObject(this);
		}
	}

	void hide()
	{
		settle();
		if (client.isRuneLiteObjectRegistered(this))
		{
			client.removeRuneLiteObject(this);
		}
		shownIn = null;
	}

	/** Puts it where the player is now, if it's shown, as they can still move during a frame. */
	void place(Player player)
	{
		WorldView view = player.getWorldView();
		LocalPoint location = player.getLocalLocation();
		if (shownIn == null || view == null || location == null)
		{
			// Removed at the start of the next frame, as the scene may be drawing now.
			return;
		}
		// Actors stand at their footprint's height plus any animation offset.
		this.player = new Spot(location.getX(), location.getY(),
			footprintHeight(view, location, player.getFootprintSize()) - player.getAnimationHeightOffset(), player.getCurrentOrientation());
		if (told == null)
		{
			setLocation(location, view.getPlane());
			put(this.player);
		}
	}

	/** Puts it where it was drawn, once the scene is. */
	void settle()
	{
		moveBack();
		if (told != null)
		{
			put(spot());
			told = null;
		}
	}

	/** Undoes move, which has to be done before changing the model. */
	void moveBack()
	{
		if (unmoved != null)
		{
			Model model = super.getModel();
			Meshes.copy(unmoved, Meshes.places(model), 0, model.getVerticesCount());
			Meshes.measure(model);
			unmoved = null;
		}
	}

	/** Moves the points to where they'd be if it stood somewhere else than the game was told. */
	private void move(Spot spot)
	{
		Model model = super.getModel();
		float[][] places = Meshes.places(model);
		int count = model.getVerticesCount();
		unmoved = Meshes.copy(places, count);
		int turn = spot.getTurn() - told.getTurn() & 2047;
		float sin = Perspective.SINEF[turn];
		float cos = Perspective.COSINEF[turn];
		float backSin = Perspective.SINEF[told.getTurn()];
		float backCos = Perspective.COSINEF[told.getTurn()];
		int wayX = spot.getX() - told.getX();
		int wayY = spot.getY() - told.getY();
		float x = wayX * backCos - wayY * backSin;
		float y = wayY * backCos + wayX * backSin;
		for (int i = 0; i < count; i++)
		{
			float oldX = places[0][i];
			float oldY = places[2][i];
			Meshes.put(places, i, oldX * cos + oldY * sin + x, places[1][i] + spot.getZ() - told.getZ(), oldY * cos - oldX * sin + y);
		}
		Meshes.measure(model);
	}

	private void put(Spot spot)
	{
		setX(spot.getX());
		setY(spot.getY());
		setZ(spot.getZ());
		setOrientation(spot.getTurn());
	}

	private Spot spot()
	{
		Spot spot = copy.getSpot();
		return spot == null ? player : spot;
	}

	/** Where it will likely be this frame: about where the copy was last, unless the player is far from there now. */
	private Spot guess()
	{
		Spot last = copy.getLast();
		return last == null || Math.max(Math.abs(last.getX() - player.getX()), Math.abs(last.getY() - player.getY())) > REACH ? player : last;
	}

	/** A place nearer to the camera, as the nearest objects are drawn last, once it's known where the copy is. */
	private Spot nearer(Spot spot)
	{
		double[] camera = Viewpoint.camera(client, shownIn, this);
		double part = Math.min(0.5, NEARER / Math.sqrt(camera[0] * camera[0] + camera[1] * camera[1] + camera[2] * camera[2]));
		double sin = Perspective.SINEF[getOrientation()];
		double cos = Perspective.COSINEF[getOrientation()];
		return new Spot((int) (spot.getX() + (camera[0] * cos + camera[2] * sin) * part),
			(int) (spot.getY() + (camera[2] * cos - camera[0] * sin) * part), (int) (spot.getZ() + camera[1] * part), spot.getTurn());
	}

	/**
	 * The highest ground under an actor's footprint, moving up a level only at points on a bridge tile, unlike
	 * Perspective.getFootprintTileHeight.
	 */
	private static int footprintHeight(WorldView view, LocalPoint location, int size)
	{
		int x = location.getX();
		int y = location.getY();
		int height = groundHeight(view, x, y);
		if (size == 0)
		{
			return height;
		}
		int half = size / 2;
		for (int tileX = (x - half >> Perspective.LOCAL_COORD_BITS) + 1; tileX <= x + half >> Perspective.LOCAL_COORD_BITS; tileX++)
		{
			for (int tileY = (y - half >> Perspective.LOCAL_COORD_BITS) + 1; tileY <= y + half >> Perspective.LOCAL_COORD_BITS; tileY++)
			{
				height = Math.min(height, groundHeight(view, tileX << Perspective.LOCAL_COORD_BITS, tileY << Perspective.LOCAL_COORD_BITS));
			}
		}
		for (int side : new int[]{-half, half})
		{
			height = Math.min(height, Math.min(groundHeight(view, x + side, y - half), groundHeight(view, x + side, y + half)));
		}
		return height;
	}

	/** The ground height at one point. A bridge's surface is stored one level above the level it's walked on. */
	private static int groundHeight(WorldView view, int x, int y)
	{
		int plane = view.getPlane();
		int tileX = x >> Perspective.LOCAL_COORD_BITS;
		int tileY = y >> Perspective.LOCAL_COORD_BITS;
		boolean inScene = tileX >= 0 && tileY >= 0 && tileX < view.getSizeX() && tileY < view.getSizeY();
		boolean bridge = inScene && plane < Constants.MAX_Z - 1 && (view.getTileSettings()[1][tileX][tileY] & Constants.TILE_FLAG_BRIDGE) != 0;
		return view.getTileHeight(x, y, bridge ? plane + 1 : plane);
	}
}
