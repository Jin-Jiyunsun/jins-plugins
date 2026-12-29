package com.makeoverapprentice;

import java.util.Arrays;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Model;
import net.runelite.api.Player;
import net.runelite.api.RuneLiteObject;
import net.runelite.client.ui.overlay.outline.ModelOutlineRenderer;

/** Draws an outline around the player. A worn head is an object of its own, so the body and that are outlined as one. */
class WornOutline
{
	private final Client client;
	private final HeadBuilder headBuilder;
	private final ModelOutlineRenderer renderer;
	private final MakeoverApprenticeConfig config;

	// The body and the worn head in one model, which has room to spare. It's never in the scene.
	private RuneLiteObject joined;
	// How many of its points are the body's, which come first.
	private int bodyPoints;
	// Whether the player shows this frame, and the worn head or null.
	private boolean shown;
	private RuneLiteObject head;

	@Inject
	WornOutline(Client client, HeadBuilder headBuilder, ModelOutlineRenderer renderer, MakeoverApprenticeConfig config)
	{
		this.client = client;
		this.headBuilder = headBuilder;
		this.renderer = renderer;
		this.config = config;
	}

	/** Starts a frame, without a worn head until follow. */
	void start(boolean shown)
	{
		this.shown = shown;
		head = null;
	}

	/** Takes this frame's shapes of the body and the worn head. */
	void follow(Model body, RuneLiteObject head)
	{
		if (!config.outline())
		{
			forget();
		}
		else if (join(body, head.getModel()))
		{
			this.head = head;
		}
	}

	/** Lets go of the worn head and the model. */
	void forget()
	{
		head = null;
		joined = null;
	}

	/** Runs once the scene is drawn. */
	void draw()
	{
		Player player = client.getLocalPlayer();
		if (!shown || player == null || !config.outline())
		{
			return;
		}
		if (head == null)
		{
			renderer.drawOutline(player, config.outlineWidth(), config.outlineColour(), config.outlineFeather());
			return;
		}
		// The head's points again, as its hat is moved for the camera while it's drawn.
		Model worn = head.getModel();
		Meshes.copy(Meshes.places(worn), Meshes.places(joined.getModel()), bodyPoints, worn.getVerticesCount());
		joined.setLocation(head.getLocation(), head.getLevel());
		joined.setZ(head.getZ());
		joined.setOrientation(head.getOrientation());
		renderer.drawOutline(joined, config.outlineWidth(), config.outlineColour(), config.outlineFeather());
	}

	/** Copies the shown parts of both into one model, or returns false if that isn't loaded yet. */
	private boolean join(Model body, Model head)
	{
		bodyPoints = body.getVerticesCount();
		int points = bodyPoints + head.getVerticesCount();
		int faces = body.getFaceCount() + head.getFaceCount();
		Model model = joined == null ? null : joined.getModel();
		if (model == null || model.getVerticesCount() < points || model.getFaceCount() < faces)
		{
			model = headBuilder.room(points, faces);
			if (model == null)
			{
				return false;
			}
			// Hidden faces wouldn't count.
			Arrays.fill(model.getFaceColors3(), 0);
			joined = client.createRuneLiteObject();
			joined.setModel(model);
		}
		float[][] places = Meshes.places(model);
		Meshes.copy(Meshes.places(body), places, 0, bodyPoints);
		for (float[] axis : places)
		{
			Arrays.fill(axis, bodyPoints, model.getVerticesCount(), axis[0]);
		}
		int[][] corners = Meshes.corners(model);
		int count = copyFaces(head, bodyPoints, corners, copyFaces(body, 0, corners, 0));
		for (int[] corner : corners)
		{
			// Faces without a size aren't drawn.
			Arrays.fill(corner, count, model.getFaceCount(), 0);
		}
		return true;
	}

	/**
	 * Copies the corners of a model's shown faces.
	 *
	 * @param shift what to add to its point numbers
	 * @param at    where to put the first face
	 * @return where the next face goes
	 */
	private static int copyFaces(Model model, int shift, int[][] to, int at)
	{
		int[][] corners = Meshes.corners(model);
		for (int face = 0; face < model.getFaceCount(); face++)
		{
			if (Meshes.isSeen(model, face))
			{
				for (int i = 0; i < corners.length; i++)
				{
					to[i][at] = corners[i][face] + shift;
				}
				at++;
			}
		}
		return at;
	}
}
