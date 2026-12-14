package com.immersiveweather;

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

	// Triangles placed this frame, and how many still show from the last one.
	private int used;
	private int shown;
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
		// Nothing shows until it's placed.
		shown = corner1.length;
	}

	void start()
	{
		used = 0;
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

	private void corner(int v, float east, float down, float north)
	{
		x[v] = east - getX();
		y[v] = down - getZ();
		z[v] = north - getY();
	}

	// Shrinks triangles left over from the last frame to a point.
	void finish()
	{
		for (int i = used; i < shown; i++)
		{
			collapse(corner1[i]);
			collapse(corner2[i]);
			collapse(corner3[i]);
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
