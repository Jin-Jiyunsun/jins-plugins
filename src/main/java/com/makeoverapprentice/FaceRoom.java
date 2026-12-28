package com.makeoverapprentice;

import net.runelite.api.ModelData;

/** Whether headgear leaves parts of the face in it bare, as seen from the front. */
final class FaceRoom
{
	// The areas that have to be bare for each body type, around the eyes for glasses and on its side of the mouth for a
	// pipe: from and to how far to the side, and from and to how far down.
	private static final float[] GLASSES_A = {-6, 6, -185, -181};
	private static final float[] GLASSES_B = {-4, 4, -182, -178};
	private static final float[] PIPE_A = {-4, 0, -175, -172};
	private static final float[] PIPE_B = {-4, 0, -172, -169};
	private static final float STEP = 0.5f;
	// Keeps places off the edges between faces, which are at whole units.
	private static final float OFF_EDGE = 0.01f;
	// How much of an area has to be bare.
	private static final float MOST = 0.6f;

	private final ModelData[] parts;
	private final boolean[][] bare;
	private final float down;

	/**
	 * @param parts the models of the headgear and jaw
	 * @param bare which of their faces are bare skin or eyes
	 * @param down how much further down the face is than in those models
	 */
	FaceRoom(ModelData[] parts, boolean[][] bare, float down)
	{
		this.parts = parts;
		this.bare = bare;
		this.down = down;
	}

	boolean hasGlasses(boolean bodyB)
	{
		return isBare(bodyB ? GLASSES_B : GLASSES_A);
	}

	boolean hasPipe(boolean bodyB)
	{
		return isBare(bodyB ? PIPE_B : PIPE_A);
	}

	private boolean isBare(float[] area)
	{
		int spots = 0;
		int free = 0;
		for (float x = area[0]; x <= area[1]; x += STEP)
		{
			for (float y = area[2]; y <= area[3]; y += STEP)
			{
				spots++;
				free += isBare(x + OFF_EDGE, y - down + OFF_EDGE) ? 1 : 0;
			}
		}
		return free >= spots * MOST;
	}

	/** Whether the foremost face at one place is a bare one. */
	private boolean isBare(float x, float y)
	{
		double foremost = 0;
		boolean found = false;
		for (int i = 0; i < parts.length; i++)
		{
			float[] px = parts[i].getVerticesX();
			float[] py = parts[i].getVerticesY();
			float[] pz = parts[i].getVerticesZ();
			for (int face = 0; face < parts[i].getFaceCount(); face++)
			{
				int a = parts[i].getFaceIndices1()[face];
				int b = parts[i].getFaceIndices2()[face];
				int c = parts[i].getFaceIndices3()[face];
				// The part of the face across from each corner.
				double first = (py[b] - y) * (px[c] - x) - (py[c] - y) * (px[b] - x);
				double second = (py[c] - y) * (px[a] - x) - (py[a] - y) * (px[c] - x);
				double third = (py[a] - y) * (px[b] - x) - (py[b] - y) * (px[a] - x);
				double all = first + second + third;
				if (all == 0 || first / all < 0 || second / all < 0 || third / all < 0)
				{
					continue;
				}
				double depth = (pz[a] * first + pz[b] * second + pz[c] * third) / all;
				if (depth < foremost)
				{
					foremost = depth;
					found = bare[i][face];
				}
			}
		}
		return found;
	}
}
