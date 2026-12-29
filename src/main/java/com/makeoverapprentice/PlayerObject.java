package com.makeoverapprentice;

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
	private final Client client;
	private final Runnable faceCamera;
	// The world it's shown in, the main one or a boat's own, or null while it isn't.
	private WorldView shownIn;

	/**
	 * @param faceCamera puts the model in place for the camera. The game only moves that after BeforeRender, just before it
	 * asks for the model
	 */
	PlayerObject(Client client, Model model, Runnable faceCamera)
	{
		super(client);
		this.client = client;
		this.faceCamera = faceCamera;
		setModel(model);
	}

	@Override
	public Model getModel()
	{
		if (shownIn != null)
		{
			faceCamera.run();
		}
		return super.getModel();
	}

	/** Shows it where the player is, which has to be known. */
	void show(Player player)
	{
		if (shownIn != player.getWorldView())
		{
			// It can still be in another world.
			hide();
			shownIn = player.getWorldView();
		}
		place(player);
		if (!client.isRuneLiteObjectRegistered(this))
		{
			client.registerRuneLiteObject(this);
		}
	}

	void hide()
	{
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
		setLocation(location, view.getPlane());
		// setLocation doesn't set the height. Actors stand at their footprint's height plus any animation offset.
		setZ(footprintHeight(view, location, player.getFootprintSize()) - player.getAnimationHeightOffset());
		setOrientation(player.getCurrentOrientation());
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
