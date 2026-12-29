package com.makeoverapprentice;

import java.util.Arrays;
import java.util.BitSet;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Model;
import net.runelite.api.Player;
import net.runelite.api.WorldView;

/**
 * Puts FaceExtras on the player's own face, as an object of its own that follows the face in their model. Only a beard
 * changes the player while the scene is drawn: it hides their own, hair on the headgear gets its colour, and bare ears on it
 * can become an elf's.
 */
class FaceWear
{
	// How far off any point of the face can be, in world units, or they aren't the face's.
	private static final double MOST_OFF = 1;
	// How much nearer to the camera the front of the glasses goes.
	static final double GLASSES_NEARER = 2.5;

	private final Client client;
	// What it was last made for, and the result.
	private List<Object> made;
	private FaceExtras extras;
	private HeadFit fit;
	// The model's places and colours as made, and the player's face this frame.
	private float[][] rest;
	private int[][] shades;
	private float[][] face;
	// The front before it's brought nearer, and the camera position it was last done for.
	private float[][] front;
	private double[] facedCamera;
	// A point that no shown face uses, one that's used, and whether there are any shown faces.
	private int spare;
	private int seen;
	private boolean shows;
	private PlayerObject object;
	// The face colours of the player's model while some are changed, by corner, which faces, and their colours before and now.
	private int[][] changedIn;
	private int[] changed;
	private int[][] before;
	private int[][] now;

	@Inject
	FaceWear(Client client)
	{
		this.client = client;
	}

	/**
	 * Shows them for this frame.
	 *
	 * @param wanted everything they depend on
	 * @param maker makes them, or gives null while models load
	 */
	void show(Player player, List<Object> wanted, Supplier<FaceExtras> maker)
	{
		showJaw();
		if (!wanted.equals(made))
		{
			hide();
			made = make(maker.get()) ? wanted : null;
		}
		Model from = made == null || object == null || player.getWorldView() == null || player.getLocalLocation() == null
			? null : player.getModel();
		if (from == null)
		{
			hide();
			return;
		}
		// Before the copies of headgear take their colours from there.
		changeFaces(from);
		if (!follow(from))
		{
			hide();
		}
		else if (shows)
		{
			// Else only the headgear's hair changes.
			object.show(player);
		}
	}

	/** Hides the player's own jaw if a beard takes its place, and colours hair on the headgear like that. */
	private void changeFaces(Model from)
	{
		int jaw = extras.getJawFaces();
		int start = from.getFaceCount() - extras.getJawStart();
		int[] hair = extras.getHair();
		if (jaw + hair.length == 0 || start < hair.length)
		{
			return;
		}
		changedIn = Meshes.colours(from);
		changed = IntStream.concat(IntStream.range(start, start + jaw), Arrays.stream(hair)).toArray();
		before = new int[changedIn.length][changed.length];
		now = new int[changedIn.length][changed.length];
		for (int i = 0; i < changedIn.length; i++)
		{
			for (int at = 0; at < changed.length; at++)
			{
				before[i][at] = changedIn[i][changed[at]];
				now[i][at] = at >= jaw ? extras.getHairShades()[i][at - jaw] : i == 2 ? Meshes.HIDDEN : before[i][at];
				changedIn[i][changed[at]] = now[i][at];
			}
		}
	}

	/** Shows the player's own jaw and headgear again, as interfaces and other plugins use the same model. */
	void showJaw()
	{
		for (int i = 0; changedIn != null && i < changedIn.length; i++)
		{
			for (int at = 0; at < changed.length; at++)
			{
				if (changedIn[i][changed[at]] == now[i][at])
				{
					changedIn[i][changed[at]] = before[i][at];
				}
			}
		}
		changedIn = null;
	}

	/** Takes over what was made and prepares its model, if there's any. Returns false while models load. */
	private boolean make(FaceExtras found)
	{
		object = null;
		extras = found;
		if (extras == null || extras.getModel() == null)
		{
			return extras != null;
		}
		Model model = extras.getModel();
		int count = extras.getCorners().length;
		fit = HeadFit.of(IntStream.range(0, count).toArray(), extras.getPlaces());
		BitSet used = Meshes.usedPoints(model);
		// Only pinned points can do without the face.
		if (fit == null && used.stream().anyMatch(point -> Arrays.stream(extras.getPinned()).noneMatch(pinned -> pinned == point)))
		{
			return true;
		}
		rest = Meshes.copy(Meshes.places(model), model.getVerticesCount());
		shades = Meshes.copy(Meshes.colours(model));
		face = new float[rest.length][count];
		front = new float[rest.length][extras.getFront().length];
		shows = !used.isEmpty();
		seen = Math.max(0, used.nextSetBit(0));
		spare = used.previousClearBit(model.getVerticesCount() - 1);
		object = new PlayerObject(client, model, this::faceCamera);
		return true;
	}

	/**
	 * Brings the front nearer to the camera, so headgear right next to glasses doesn't cut into them, and headgear covers
	 * a beard.
	 */
	private void faceCamera()
	{
		int[] points = extras.getFront();
		WorldView view = client.getWorldView(object.getWorldView());
		double[] camera = points.length == 0 || view == null ? null : Viewpoint.camera(client, view, object);
		if (camera == null || Arrays.equals(camera, facedCamera))
		{
			return;
		}
		facedCamera = camera;
		Model model = extras.getModel();
		float[][] places = Meshes.places(model);
		for (int i = 0; i < points.length; i++)
		{
			Meshes.put(places, points[i], front, i);
		}
		Viewpoint.bringForward(model, points, camera, extras.getNearer());
		Meshes.measure(model);
	}

	/** Moves them along with the face. Returns false if it isn't where it should be in the player's model. */
	private boolean follow(Model from)
	{
		int[] corners = extras.getCorners();
		int[][] fromCorners = Meshes.corners(from);
		float[][] fromPlaces = Meshes.places(from);
		if (from.getFaceCount() < extras.getJawStart())
		{
			return false;
		}
		for (int i = 0; i < corners.length; i++)
		{
			int point = pointAt(from, fromCorners, corners[i]);
			if (point == -1)
			{
				return false;
			}
			Meshes.put(face, i, fromPlaces, point);
		}
		Model model = extras.getModel();
		float[][] places = Meshes.places(model);
		if (fit != null)
		{
			fit.fit(face);
			if (fit.furthestOff(face) > MOST_OFF)
			{
				return false;
			}
			fit.apply(rest, places);
		}
		for (int i = 0; i < extras.getPinned().length; i++)
		{
			int point = pointAt(from, fromCorners, extras.getPinnedTo()[i]);
			if (point == -1)
			{
				return false;
			}
			Meshes.put(places, extras.getPinned()[i], fromPlaces, point);
		}
		if (spare != -1)
		{
			// As far below the feet as the face is above them, as the GPU plugin sorts by the model's size.
			places[1][spare] = -places[1][seen];
		}
		copyLook(model, from, corners);
		for (int i = 0; i < extras.getFront().length; i++)
		{
			Meshes.put(front, i, places, extras.getFront()[i]);
		}
		facedCamera = null;
		Meshes.measure(model);
		return true;
	}

	/** The point at a corner of the player's model, which can be counted from the end, or -1 if there's none. */
	private static int pointAt(Model from, int[][] corners, int corner)
	{
		int at = corner < 0 ? corner + corners.length * from.getFaceCount() : corner;
		return at < 0 || at >= corners.length * from.getFaceCount() ? -1 : corners[at % corners.length][at / corners.length];
	}

	/**
	 * Gives them the tint and fade of the player's face.
	 *
	 * @param corners the corners they follow, some of which can be on see-through headgear
	 */
	private void copyLook(Model model, Model from, int[] corners)
	{
		int[][] colours = Meshes.colours(model);
		for (int i = 0; i < colours.length; i++)
		{
			for (int at = 0; at < colours[i].length; at++)
			{
				colours[i][at] = MakeoverApprenticePlugin.tinted(shades[i][at], from);
			}
		}
		byte[] fades = from.getFaceTransparencies();
		int least = fades == null ? 0 : Arrays.stream(corners.length == 0 ? extras.getPinnedTo() : corners)
			.map(corner -> fades[Math.floorMod(corner, colours.length * from.getFaceCount()) / colours.length] & 0xFF).min().orElse(0);
		int fade = MakeoverApprenticePlugin.stack(least, from.getTransparency() & 0xFF);
		Arrays.fill(model.getFaceTransparencies(), (byte) fade);
		int[][] fromColours = Meshes.colours(from);
		int[] nose = extras.getNose();
		for (int i = 0; i < nose.length; i++)
		{
			int at = nose[i] / nose.length;
			int corner = nose[i] % nose.length;
			// Flat faces have one shade, in the first list.
			int shade = fromColours[fromColours[2][at] == -1 ? 0 : fromColours[2][at] == Meshes.HIDDEN ? 2 : corner][at];
			colours[i][0] = MakeoverApprenticePlugin.tinted(shade < 0 ? shade : HeadBuilder.noseShade(shade), from);
			copyFacing(from, Meshes.corners(from)[corner][at], model, Meshes.corners(model)[i][0]);
		}
		for (int cover : extras.getCovers())
		{
			for (int i = 0; i < colours.length; i++)
			{
				colours[i][cover] = MakeoverApprenticePlugin.tinted(fromColours[i][cover], from);
			}
			model.getFaceTransparencies()[cover] = (byte) MakeoverApprenticePlugin.stack(
				fades == null ? 0 : fades[cover] & 0xFF, from.getTransparency() & 0xFF);
		}
	}

	private static void copyFacing(Model from, int point, Model to, int other)
	{
		int[][] facing = Meshes.facing(from);
		int[][] others = Meshes.facing(to);
		for (int axis = 0; axis < facing.length && facing[0] != null && others[0] != null; axis++)
		{
			others[axis][other] = facing[axis][point];
		}
	}

	/** Places them again, if they're shown. */
	void place(Player player)
	{
		if (object != null)
		{
			object.place(player);
		}
	}

	void hide()
	{
		showJaw();
		if (object != null)
		{
			object.hide();
		}
	}

	/** Hides them and drops the model, which another graphics plugin can't use. */
	void forget()
	{
		hide();
		object = null;
		extras = null;
		made = null;
	}
}
