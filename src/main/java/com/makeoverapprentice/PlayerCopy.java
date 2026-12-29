package com.makeoverapprentice;

import java.util.Arrays;
import java.util.stream.IntStream;
import javax.annotation.Nullable;
import lombok.Value;
import net.runelite.api.Actor;
import net.runelite.api.DynamicObject;
import net.runelite.api.GameObject;
import net.runelite.api.GraphicsObject;
import net.runelite.api.Model;
import net.runelite.api.Projectile;
import net.runelite.api.Renderable;
import net.runelite.api.TileItem;
import net.runelite.api.TileObject;

/**
 * The copy of the player that True Tile Movement draws in their place, on the tile the server has them on. The game
 * tells its shape while it's added to the scene, but where it is only once it's drawn.
 */
class PlayerCopy
{
	static final String PLUGIN = "True Tile Movement";

	/** Where something stands and how it's turned. */
	@Value
	static class Spot
	{
		int x;
		int y;
		int z;
		int turn;
	}

	// Whether that plugin is on.
	private boolean expected;
	// The corners of the player's faces, which the copy has too, and how many faces they have.
	private int[][] corners;
	private int faces;
	// The copy in this frame's scene. Scenes also load on another thread, which asks about their objects.
	private volatile Renderable found;
	// Where it's drawn this frame, and where it was the frame before.
	private Spot spot;
	private Spot last;

	void expect(boolean expected)
	{
		this.expected = expected;
	}

	boolean isExpected()
	{
		return expected;
	}

	/** Starts a frame. */
	void start()
	{
		last = spot;
		spot = null;
		found = null;
		corners = null;
	}

	/** Takes the player's model of this frame, to know the copy by. */
	void know(Model player)
	{
		if (expected)
		{
			corners = Meshes.corners(player);
			faces = player.getFaceCount();
		}
	}

	/** Looks at something that's added to the scene. Returns its model if it's the copy, or null. */
	@Nullable
	Model add(Renderable renderable)
	{
		if (corners == null || found != null || renderable instanceof Actor || renderable instanceof Model
			|| renderable instanceof DynamicObject || renderable instanceof GraphicsObject || renderable instanceof Projectile || renderable instanceof TileItem)
		{
			return null;
		}
		Model model = renderable.getModel();
		// It can have more faces, without a size.
		if (model == null || model.getFaceCount() < faces || !IntStream.range(0, corners.length)
			.allMatch(i -> Arrays.equals(Meshes.corners(model)[i], 0, faces, corners[i], 0, faces)))
		{
			return null;
		}
		found = renderable;
		return model;
	}

	/** Looks at something that's about to be drawn. */
	void draw(TileObject object)
	{
		if (found != null && object instanceof GameObject && ((GameObject) object).getRenderable() == found)
		{
			GameObject copy = (GameObject) object;
			spot = new Spot(copy.getX(), copy.getY(), copy.getZ(), copy.getModelOrientation());
		}
	}

	/** Where it was drawn in the last frame, or null. */
	@Nullable
	Spot getLast()
	{
		return last;
	}

	/** Where it is, as far as that's known yet, or null if there's none in this frame. */
	@Nullable
	Spot getSpot()
	{
		return spot != null ? spot : found != null ? last : null;
	}
}
