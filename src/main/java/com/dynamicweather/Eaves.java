package com.dynamicweather;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import net.runelite.api.Perspective;

// The spots water drips from: along the lower edges of the scene's roofs, off the sides of its raised decks, and under
// the leaves of its trees.
// Places are in local coordinates; heights count downwards, as the game's do.
class Eaves
{
	// How far apart the spots are.
	private static final int SPACING = 16;
	// Edges running down more than this, for each unit along, aren't level: the water runs on along them.
	private static final float LEVEL = 0.25f;
	private static final float SHORTEST = 6;
	// Roof this little below where an edge's slope would carry on is still the same roof.
	private static final int CARRIES_ON = 30;
	// Roof this far above an edge keeps it dry.
	private static final int COVERED = 40;
	// How far out, in and along from a spot the roof is looked at.
	private static final int LOOK = 40;
	private static final int LOOK_ALONG = 18;
	private static final int CANDIDATE = 7;
	// How far off its side a deck's spots are, to fall clear of it.
	private static final int OFF_DECK = 3;
	// Stands in for the slope of a deck's side.
	private static final float DECK = Float.NaN;

	// Spots that may be on an edge until they're checked: place, height, slope, the way out and the tile of the roof.
	private float[] candidates = new float[CANDIDATE * 256];
	private int candidateCount;
	private int checked;
	private final Set<Long> taken = new HashSet<>();

	int count;
	float[] east = new float[256];
	float[] north = new float[256];
	float[] down = new float[256];
	int[] roofTile = new int[256];
	boolean[] leafy = new boolean[256];
	// How far it is from there to the middle of the tree, or 0 for roofs.
	float[] inEast = new float[256];
	float[] inNorth = new float[256];
	private final int baseX;
	private final int baseY;

	Eaves(int baseX, int baseY)
	{
		this.baseX = baseX;
		this.baseY = baseY;
	}

	// Notes the lower edges of one face of a roof.
	void addFace(float x1, float y1, float d1, float x2, float y2, float d2, float x3, float y3, float d3, int tile)
	{
		addEdge(x1, y1, d1, x2, y2, d2, x3, y3, d3, tile);
		addEdge(x2, y2, d2, x3, y3, d3, x1, y1, d1, tile);
		addEdge(x3, y3, d3, x1, y1, d1, x2, y2, d2, tile);
	}

	private void addEdge(float x1, float y1, float d1, float x2, float y2, float d2, float x3, float y3, float d3, int tile)
	{
		// The same way round for both sides of a roof, so they give the same spots.
		if (x1 > x2 || x1 == x2 && y1 > y2)
		{
			addEdge(x2, y2, d2, x1, y1, d1, x3, y3, d3, tile);
			return;
		}
		float length = (float) Math.hypot(x2 - x1, y2 - y1);
		if (length < SHORTEST || Math.abs(d2 - d1) > LEVEL * length)
		{
			return;
		}
		float alongX = (x2 - x1) / length;
		float alongY = (y2 - y1) / length;
		float outX = alongY;
		float outY = -alongX;
		float in = (x1 - x3) * outX + (y1 - y3) * outY;
		if (in < 0)
		{
			outX = -outX;
			outY = -outY;
			in = -in;
		}
		float across = (x3 - x1) * alongX + (y3 - y1) * alongY;
		float slope = (d1 + (d2 - d1) * across / length - d3) / in;
		// Water runs away from this edge.
		if (slope < -0.02f)
		{
			return;
		}
		// Short edges get a spot as often as their length makes up for.
		int start = Math.floorMod(hash(Math.round(x1) + baseX * Perspective.LOCAL_TILE_SIZE, Math.round(y1) + baseY * Perspective.LOCAL_TILE_SIZE), SPACING);
		for (float at = start; at < length; at += SPACING)
		{
			addCandidate(x1 + alongX * at, y1 + alongY * at, d1 + (d2 - d1) * at / length, slope, outX, outY, tile);
		}
	}

	private void addCandidate(float x, float y, float d, float slope, float outX, float outY, int tile)
	{
		if (candidateCount * CANDIDATE == candidates.length)
		{
			candidates = Arrays.copyOf(candidates, candidates.length * 2);
		}
		int i = candidateCount++ * CANDIDATE;
		candidates[i] = x;
		candidates[i + 1] = y;
		candidates[i + 2] = d;
		candidates[i + 3] = slope;
		candidates[i + 4] = outX;
		candidates[i + 5] = outY;
		candidates[i + 6] = tile;
	}

	// Notes the underside of a deck along one side of a tile where it ends, given the corners there and the way out.
	void addDeckSide(int x1, int y1, float d1, int x2, int y2, float d2, int outX, int outY, int tile)
	{
		for (int at = SPACING / 2; at < Perspective.LOCAL_TILE_SIZE; at += SPACING)
		{
			float share = (float) at / Perspective.LOCAL_TILE_SIZE;
			addCandidate(x1 + (x2 - x1) * share + outX * OFF_DECK, y1 + (y2 - y1) * share + outY * OFF_DECK, d1 + (d2 - d1) * share, DECK, outX, outY, tile);
		}
	}

	// Checks a few more spots against the roofs, once those are all read, and returns whether that was the last.
	boolean check(Roofs roofs)
	{
		for (int n = 0; n < 32 && checked < candidateCount; n++)
		{
			check(roofs, checked++ * CANDIDATE);
		}
		if (checked < candidateCount)
		{
			return false;
		}
		candidates = new float[0];
		candidateCount = checked = 0;
		taken.clear();
		return true;
	}

	private void check(Roofs roofs, int i)
	{
		float x = candidates[i];
		float y = candidates[i + 1];
		float d = candidates[i + 2];
		float slope = candidates[i + 3];
		float outX = candidates[i + 4];
		float outY = candidates[i + 5];
		int fromX = (int) Math.ceil((x - LOOK - LOOK_ALONG) / Roofs.STEP);
		int toX = (int) Math.floor((x + LOOK + LOOK_ALONG) / Roofs.STEP);
		int fromY = (int) Math.ceil((y - LOOK - LOOK_ALONG) / Roofs.STEP);
		int toY = (int) Math.floor((y + LOOK + LOOK_ALONG) / Roofs.STEP);
		boolean sawOut = false;
		boolean sawIn = false;
		boolean roofIn = false;
		for (int gx = fromX; gx <= toX; gx++)
		{
			for (int gy = fromY; gy <= toY; gy++)
			{
				float px = gx * Roofs.STEP - x;
				float py = gy * Roofs.STEP - y;
				float out = px * outX + py * outY;
				if (Math.abs(out) > LOOK || Math.abs(px * outY - py * outX) > LOOK_ALONG)
				{
					continue;
				}
				short top = roofs.point(gx, gy);
				if (Float.isNaN(slope))
				{
					// Upstairs in a house.
					if (top != Roofs.NONE && top < d - COVERED)
					{
						return;
					}
					continue;
				}
				float expected = d + slope * out;
				sawOut |= out > 4;
				sawIn |= out < -4;
				roofIn |= out <= 4 && top != Roofs.NONE;
				if (top != Roofs.NONE && (out > 4 && top < expected + CARRIES_ON || top < expected - COVERED))
				{
					return;
				}
			}
		}
		// Too small to be a roof, or a seam in one which runs between all the points looked at.
		if (sawIn && !roofIn || !sawOut && roofs.topAt(Math.round(x + outX * 8), Math.round(y + outY * 8)) < d + CARRIES_ON)
		{
			return;
		}
		// Edges lying on top of each other count once.
		if (!taken.add((long) Math.floor(x / (SPACING - 2)) << 32 | (int) Math.floor(y / (SPACING - 2)) & 0xFFFFFFFFL))
		{
			return;
		}
		addSpot(x, y, d, (int) candidates[i + 6], false, 0, 0);
	}

	void addSpot(float x, float y, float d, int tile, boolean leaf, float toMiddleX, float toMiddleY)
	{
		if (count == east.length)
		{
			east = Arrays.copyOf(east, count * 2);
			north = Arrays.copyOf(north, count * 2);
			down = Arrays.copyOf(down, count * 2);
			roofTile = Arrays.copyOf(roofTile, count * 2);
			leafy = Arrays.copyOf(leafy, count * 2);
			inEast = Arrays.copyOf(inEast, count * 2);
			inNorth = Arrays.copyOf(inNorth, count * 2);
		}
		east[count] = x;
		north[count] = y;
		down[count] = d;
		roofTile[count] = tile;
		leafy[count] = leaf;
		inEast[count] = toMiddleX;
		inNorth[count] = toMiddleY;
		count++;
	}

	// Takes out those of a tree which was felled.
	void removeLeaves(int tile)
	{
		int kept = 0;
		for (int i = 0; i < count; i++)
		{
			if (!leafy[i] || roofTile[i] != tile)
			{
				copy(i, kept++);
			}
		}
		count = kept;
	}

	private void copy(int from, int to)
	{
		east[to] = east[from];
		north[to] = north[from];
		down[to] = down[from];
		roofTile[to] = roofTile[from];
		leafy[to] = leafy[from];
		inEast[to] = inEast[from];
		inNorth[to] = inNorth[from];
	}

	// Moves them along when the scene's corner has moved the other way. Until the new scene's roofs are read they still drip.
	void shift(int tilesEast, int tilesNorth, int sizeX, int sizeY)
	{
		int kept = 0;
		for (int i = 0; i < count; i++)
		{
			int x = (roofTile[i] >> 8 & 0xFF) + tilesEast;
			int y = (roofTile[i] & 0xFF) + tilesNorth;
			if (x < 0 || y < 0 || x >= sizeX || y >= sizeY)
			{
				continue;
			}
			copy(i, kept);
			east[kept] += tilesEast * Perspective.LOCAL_TILE_SIZE;
			north[kept] += tilesNorth * Perspective.LOCAL_TILE_SIZE;
			roofTile[kept] = Roofs.pack(roofTile[kept] >> 16, x, y);
			kept++;
		}
		count = kept;
	}

	private static int hash(int a, int b)
	{
		int h = a * 0x9E3779B1 ^ b * 0x85EBCA6B;
		h = (h ^ h >>> 15) * 0x2C1B3C6D;
		h = (h ^ h >>> 12) * 0x297A2D39;
		return h ^ h >>> 15;
	}
}
