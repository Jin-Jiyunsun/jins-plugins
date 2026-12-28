package com.makeoverapprentice;

import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Model;
import net.runelite.api.Player;
import net.runelite.api.RuneLiteObject;
import net.runelite.api.WorldView;

/**
 * Closes the underside of the player's own nose in headgear that hides the hair, with one triangle between three points
 * of their model. Nothing of the player changes.
 */
class NoseCover
{
	// How much wider or narrower than usual the nose can be, or the points aren't the nose's.
	private static final float MOST_WIDER = 1.5f;

	private final Client client;
	private final HeadBuilder headBuilder;
	// The headgear and body type the corners are for.
	private int headgear;
	private boolean bodyB;
	private int[] corners;
	private RuneLiteObject object;
	private WorldView shownIn;

	@Inject
	NoseCover(Client client, HeadBuilder headBuilder)
	{
		this.client = client;
		this.headBuilder = headBuilder;
	}

	/** Shows it for this frame, if this headgear leaves an open nose. */
	void show(Player player, int headgear, boolean bodyB)
	{
		if (corners == null || headgear != this.headgear || bodyB != this.bodyB)
		{
			this.headgear = headgear;
			this.bodyB = bodyB;
			corners = headBuilder.noseCorners(headgear, bodyB);
		}
		WorldView view = player.getWorldView();
		Model from = corners == null || corners.length == 0 || view == null || player.getLocalLocation() == null ? null : player.getModel();
		if (from == null || object == null && !make() || !follow(from))
		{
			hide();
			return;
		}
		if (view != shownIn)
		{
			hide();
		}
		MakeoverApprenticePlugin.place(object, player);
		if (!client.isRuneLiteObjectRegistered(object))
		{
			client.registerRuneLiteObject(object);
			shownIn = view;
		}
	}

	private boolean make()
	{
		Model model = headBuilder.noseCover();
		if (model == null)
		{
			return false;
		}
		object = client.createRuneLiteObject();
		object.setModel(model);
		return true;
	}

	/** Copies the places and light of the nose's corners. Returns false if they aren't the nose's. */
	private boolean follow(Model from)
	{
		Model model = object.getModel();
		int[][] fromCorners = HeadBuilder.corners(from);
		int[][] fromColours = HeadBuilder.colours(from);
		float[][] fromPlaces = HeadBuilder.places(from);
		int[][] fromFacing = HeadBuilder.facing(from);
		int[][] colours = HeadBuilder.colours(model);
		float[][] places = HeadBuilder.places(model);
		int[][] facing = HeadBuilder.facing(model);
		int[][] ownCorners = HeadBuilder.corners(model);
		int alpha = 0;
		for (int i = 0; i < corners.length; i++)
		{
			int face = corners[i] / corners.length;
			if (face >= from.getFaceCount() || fromColours[2][face] == -2)
			{
				return false;
			}
			int corner = corners[i] % corners.length;
			int point = fromCorners[corner][face];
			int to = ownCorners[i][0];
			for (int axis = 0; axis < places.length; axis++)
			{
				places[axis][to] = fromPlaces[axis][point];
				if (facing[0] != null && fromFacing[0] != null)
				{
					facing[axis][to] = fromFacing[axis][point];
				}
			}
			// Flat faces have one shade, in the first list.
			int shade = fromColours[fromColours[2][face] == -1 ? 0 : corner][face];
			colours[i][0] = MakeoverApprenticePlugin.tinted(HeadBuilder.noseShade(shade), from);
			alpha = from.getFaceTransparencies() == null ? 0 : from.getFaceTransparencies()[face] & 0xFF;
		}
		model.getFaceTransparencies()[0] = (byte) MakeoverApprenticePlugin.stack(alpha, from.getTransparency() & 0xFF);
		double width = 0;
		for (float[] place : places)
		{
			width += Math.pow(place[ownCorners[0][0]] - place[ownCorners[2][0]], 2);
		}
		float usual = headBuilder.noseWidth(bodyB);
		if (width > Math.pow(usual * MOST_WIDER, 2) || width < Math.pow(usual / MOST_WIDER, 2))
		{
			return false;
		}
		balance(model, ownCorners);
		// Clears the measured bounds, so they're worked out again.
		model.translate(0, 0, 0);
		model.calculateBoundsCylinder();
		return true;
	}

	/** Puts the unused points as far below the feet as the nose is above them, as the GPU plugin sorts by the model's size. */
	private static void balance(Model model, int[][] corners)
	{
		for (int point = 0; point < model.getVerticesCount(); point++)
		{
			if (point != corners[0][0] && point != corners[1][0] && point != corners[2][0])
			{
				model.getVerticesX()[point] = model.getVerticesX()[corners[1][0]];
				model.getVerticesY()[point] = -model.getVerticesY()[corners[1][0]];
				model.getVerticesZ()[point] = model.getVerticesZ()[corners[1][0]];
			}
		}
	}

	/** Places it again, if it's shown. */
	void place(Player player)
	{
		if (shownIn != null)
		{
			MakeoverApprenticePlugin.place(object, player);
		}
	}

	void hide()
	{
		if (object != null && client.isRuneLiteObjectRegistered(object))
		{
			client.removeRuneLiteObject(object);
		}
		shownIn = null;
	}

	/** Hides it and drops the model, which another graphics plugin can't use. */
	void forget()
	{
		hide();
		object = null;
		corners = null;
	}
}
