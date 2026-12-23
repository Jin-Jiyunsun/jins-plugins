package com.dynamicweather;

import lombok.Getter;
import net.runelite.api.Model;
import net.runelite.api.RuneLiteObjectController;

// One scene object holding many loose triangles, which are put in new places every frame.
class Batch extends RuneLiteObjectController
{
	@Getter
	private final Model model;
	private final float[] x;
	private final float[] y;
	private final float[] z;
	private final int[] corner1;
	private final int[] corner2;
	private final int[] corner3;
	// The third colour of each triangle, and what it is when shown. Renderers skip a triangle whose third colour is
	// -2 before doing any work on it, so the unused ones cost them next to nothing.
	private final int[] colour3;
	private final int[] shownColour3;
	private static final int HIDDEN = -2;

	// Triangles placed this frame, and how many still show from the last one.
	private int used;
	private int shown;
	// Where the object is this frame, which the corners are measured from.
	private float east;
	private float down;
	private float north;
	boolean registered;

	Batch(Model model)
	{
		this.model = model;
		x = model.getVerticesX();
		y = model.getVerticesY();
		z = model.getVerticesZ();
		corner1 = model.getFaceIndices1();
		corner2 = model.getFaceIndices2();
		corner3 = model.getFaceIndices3();
		colour3 = model.getFaceColors3();
		shownColour3 = colour3.clone();
		// Nothing shows until it's placed.
		shown = corner1.length;
		finish();
	}

	// Starts a frame, with the object already in its place.
	void start()
	{
		used = 0;
		east = getX();
		down = getZ();
		north = getY();
	}

	boolean isFull()
	{
		return used == corner1.length;
	}

	int used()
	{
		return used;
	}

	// Corners are in scene coordinates: east, down and north.
	void add(float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz)
	{
		corner(corner1[used], ax, ay, az);
		corner(corner2[used], bx, by, bz);
		corner(corner3[used], cx, cy, cz);
		used++;
	}

	private void corner(int v, float cornerEast, float cornerDown, float cornerNorth)
	{
		x[v] = cornerEast - east;
		y[v] = cornerDown - down;
		z[v] = cornerNorth - north;
	}

	// Hides triangles left over from the last frame, shrunk to a point, and shows ones in use again.
	void finish()
	{
		for (int i = used; i < shown; i++)
		{
			collapse(corner1[i]);
			collapse(corner2[i]);
			collapse(corner3[i]);
			colour3[i] = HIDDEN;
		}
		for (int i = shown; i < used; i++)
		{
			colour3[i] = shownColour3[i];
		}
		shown = used;
	}

	private void collapse(int v)
	{
		x[v] = 0;
		y[v] = 0;
		z[v] = 0;
	}
}
