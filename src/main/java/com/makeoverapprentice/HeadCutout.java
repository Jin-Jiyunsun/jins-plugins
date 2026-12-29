package com.makeoverapprentice;

import java.util.Arrays;
import javax.annotation.Nullable;
import javax.inject.Inject;
import net.runelite.api.BufferProvider;
import net.runelite.api.Client;
import net.runelite.api.Model;
import net.runelite.api.Perspective;
import net.runelite.api.RuneLiteObject;
import net.runelite.api.WorldView;

/**
 * Keeps tiles from being drawn over the worn head. The Improved Tile Indicators plugin clears overlays in the shape of
 * the player, but by their own hidden head, so this does the same for the worn one right after.
 */
class HeadCutout
{
	// Just before and after Improved Tile Indicators, which has 0.6.
	static final float BEFORE_TILES = 0.59f;
	static final float AFTER_TILES = 0.61f;

	private final Client client;
	// Where the head's points are on the screen.
	private int[] screenX = new int[0];
	private int[] screenY = new int[0];
	// The current face's corners there.
	private final int[] cornersX = new int[3];
	private final int[] cornersY = new int[3];

	@Inject
	HeadCutout(Client client)
	{
		this.client = client;
	}

	/** Clears overlays where the worn head is, if there's one. */
	void clear(@Nullable RuneLiteObject head)
	{
		// Without a graphics plugin the scene itself would be cleared.
		WorldView view = head == null || !client.isGpu() ? null : client.getWorldView(head.getWorldView());
		// On boats that plugin doesn't find the player.
		if (view == null || !view.isTopLevel())
		{
			return;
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

		// Written straight into the pixels, as that's far faster than drawing faces.
		BufferProvider overlays = client.getBufferProvider();
		int left = client.getViewportXOffset();
		int top = client.getViewportYOffset();
		int right = Math.min(overlays.getWidth(), left + client.getViewportWidth());
		int bottom = Math.min(overlays.getHeight(), top + client.getViewportHeight());
		int[][] corners = Meshes.corners(model);
		for (int face = 0; face < model.getFaceCount(); face++)
		{
			boolean inView = Meshes.isSeen(model, face);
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
					float x = cornersX[side] + (y + 0.5f - cornersY[side]) * (cornersX[last] - cornersX[side]) / (cornersY[last] - cornersY[side]);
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
