package com.makeoverapprentice;

import java.awt.Dimension;
import java.awt.Graphics2D;
import java.util.Arrays;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Model;
import net.runelite.api.Player;
import net.runelite.api.RuneLiteObject;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.outline.ModelOutlineRenderer;

/** Draws an outline around the player. A worn head is an object of its own, so the body and that are outlined as one. */
class WornOutline extends Overlay
{
	// The game's mark for a face that isn't drawn, and how see-through a face has to be to not count.
	private static final int HIDDEN = -2;
	private static final int SEE_THROUGH = 254;

	private final Client client;
	private final HeadBuilder headBuilder;
	private final ModelOutlineRenderer renderer;
	private final MakeoverApprenticeConfig config;

	// The body and the worn head in one model, which has room to spare. It's never in the scene.
	private RuneLiteObject joined;
	private Model model;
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
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_SCENE);
		setPriority(PRIORITY_HIGH);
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
		model = null;
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		Player player = client.getLocalPlayer();
		if (!shown || player == null || !config.outline())
		{
			return null;
		}
		if (head == null)
		{
			renderer.drawOutline(player, config.outlineWidth(), config.outlineColour(), config.outlineFeather());
			return null;
		}
		placeHead();
		joined.setLocation(head.getLocation(), head.getLevel());
		joined.setZ(head.getZ());
		joined.setOrientation(head.getOrientation());
		renderer.drawOutline(joined, config.outlineWidth(), config.outlineColour(), config.outlineFeather());
		return null;
	}

	/** Copies where the head's points are, once it's drawn, as its hat is moved for the camera then. */
	private void placeHead()
	{
		Model worn = head.getModel();
		float[][] from = HeadBuilder.places(worn);
		float[][] to = HeadBuilder.places(model);
		for (int axis = 0; axis < to.length; axis++)
		{
			System.arraycopy(from[axis], 0, to[axis], bodyPoints, worn.getVerticesCount());
		}
	}

	/** Copies the shown parts of both into one model, or returns false if that isn't loaded yet. */
	private boolean join(Model body, Model head)
	{
		bodyPoints = body.getVerticesCount();
		int points = bodyPoints + head.getVerticesCount();
		int faces = body.getFaceCount() + head.getFaceCount();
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
		float[][] from = HeadBuilder.places(body);
		float[][] to = HeadBuilder.places(model);
		for (int axis = 0; axis < to.length; axis++)
		{
			System.arraycopy(from[axis], 0, to[axis], 0, bodyPoints);
			Arrays.fill(to[axis], points, model.getVerticesCount(), from[axis][0]);
		}
		int[][] corners = HeadBuilder.corners(model);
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
		int[][] corners = HeadBuilder.corners(model);
		int[] shown = model.getFaceColors3();
		byte[] transparencies = model.getFaceTransparencies();
		for (int face = 0; face < model.getFaceCount(); face++)
		{
			if (shown[face] == HIDDEN || transparencies != null && (transparencies[face] & 0xFF) >= SEE_THROUGH)
			{
				continue;
			}
			for (int i = 0; i < corners.length; i++)
			{
				to[i][at] = corners[i][face] + shift;
			}
			at++;
		}
		return at;
	}
}
