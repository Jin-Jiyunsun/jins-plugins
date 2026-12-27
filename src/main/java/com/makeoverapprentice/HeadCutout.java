package com.makeoverapprentice;

import java.awt.Dimension;
import java.awt.Graphics2D;
import java.util.Arrays;
import java.util.function.Supplier;
import net.runelite.api.BufferProvider;
import net.runelite.api.Client;
import net.runelite.api.Model;
import net.runelite.api.Perspective;
import net.runelite.api.RuneLiteObject;
import net.runelite.api.WorldView;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;

/**
 * Keeps tiles from being drawn over the worn head. The Improved Tile Indicators plugin clears overlays in the shape of
 * the player, but by their own hidden head, so this does the same for the worn one right after.
 */
class HeadCutout extends Overlay
{
	// Just before and after Improved Tile Indicators, which has 0.6.
	static final float BEFORE_TILES = 0.59f;
	private static final float AFTER_TILES = 0.61f;
	// Faces at least this see-through don't count, as in that plugin.
	private static final int SEE_THROUGH = 254;

	private final Client client;
	private final Supplier<RuneLiteObject> worn;
	// Where the head's points are on the screen.
	private int[] screenX = new int[0];
	private int[] screenY = new int[0];
	// The current face's corners there, and how far each side goes to the right per row.
	private final int[] cornersX = new int[3];
	private final int[] cornersY = new int[3];
	private final float[] slopes = new float[3];

	/** @param worn gives the worn head, or null while there's nothing to clear. Asked for each time. */
	HeadCutout(Client client, Supplier<RuneLiteObject> worn)
	{
		this.client = client;
		this.worn = worn;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_SCENE);
		setPriority(AFTER_TILES);
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		RuneLiteObject head = worn.get();
		// Without a graphics plugin the scene itself would be cleared.
		WorldView view = head == null || !client.isGpu() ? null : client.getWorldView(head.getWorldView());
		// On boats that plugin doesn't find the player.
		if (view == null || !view.isTopLevel())
		{
			return null;
		}
		Model model = head.getModel();
		int count = model.getVerticesCount();
		if (screenX.length < count)
		{
			screenX = new int[count];
			screenY = new int[count];
		}
		Perspective.modelToCanvas(client, view, count, head.getX(), head.getY(), head.getZ(), head.getOrientation(),
			model.getVerticesX(), model.getVerticesZ(), model.getVerticesY(), screenX, screenY);

		clear(model);
		return null;
	}

	/** Clears the overlays where the model is, straight in the pixels, as that's far faster than drawing its faces. */
	private void clear(Model model)
	{
		BufferProvider overlays = client.getBufferProvider();
		int left = client.getViewportXOffset();
		int top = client.getViewportYOffset();
		int right = Math.min(overlays.getWidth(), left + client.getViewportWidth());
		int bottom = Math.min(overlays.getHeight(), top + client.getViewportHeight());
		int[][] corners = HeadBuilder.corners(model);
		int[] shown = model.getFaceColors3();
		byte[] transparencies = model.getFaceTransparencies();
		for (int face = 0; face < model.getFaceCount(); face++)
		{
			if (shown[face] == -2 || transparencies != null && (transparencies[face] & 0xFF) >= SEE_THROUGH)
			{
				continue;
			}
			boolean inView = true;
			for (int corner = 0; corner < 3; corner++)
			{
				int point = corners[corner][face];
				cornersX[corner] = screenX[point];
				cornersY[corner] = screenY[point];
				// Points behind the camera have no place on the screen.
				inView &= screenY[point] != Integer.MIN_VALUE;
			}
			if (inView && facesCamera())
			{
				clearFace(overlays.getPixels(), overlays.getWidth(), left, top, right, bottom);
			}
		}
	}

	/** Clears the pixels whose middle is in the current face, within these bounds. */
	private void clearFace(int[] pixels, int width, int left, int top, int right, int bottom)
	{
		for (int side = 0, last = 2; side < 3; last = side++)
		{
			slopes[side] = (float) (cornersX[last] - cornersX[side]) / (cornersY[last] - cornersY[side]);
		}
		int first = Math.max(top, Math.min(cornersY[0], Math.min(cornersY[1], cornersY[2])));
		int end = Math.min(bottom, Math.max(cornersY[0], Math.max(cornersY[1], cornersY[2])));
		for (int y = first; y < end; y++)
		{
			float from = right;
			float to = left;
			for (int side = 0, last = 2; side < 3; last = side++)
			{
				// Each row crosses two of the sides.
				if (cornersY[side] <= y != cornersY[last] <= y)
				{
					float x = cornersX[side] + (y + 0.5f - cornersY[side]) * slopes[side];
					from = Math.min(from, x);
					to = Math.max(to, x);
				}
			}
			int start = Math.max(left, Math.round(from));
			int stop = Math.min(right, Math.round(to));
			if (start < stop)
			{
				Arrays.fill(pixels, y * width + start, y * width + stop, 0);
			}
		}
	}

	private boolean facesCamera()
	{
		return (cornersX[1] - cornersX[0]) * (cornersY[2] - cornersY[0])
			< (cornersY[1] - cornersY[0]) * (cornersX[2] - cornersX[0]);
	}
}
