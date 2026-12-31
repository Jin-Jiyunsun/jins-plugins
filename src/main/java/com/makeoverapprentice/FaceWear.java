package com.makeoverapprentice;

import java.util.Arrays;
import java.util.BitSet;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import javax.annotation.Nullable;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Model;
import net.runelite.api.Player;
import net.runelite.api.WorldView;

/**
 * Puts FaceExtras on the player's own face, as an object that follows it. A beard also changes the player while the
 * scene is drawn: it hides their own, and hair and bare ears on headgear change along.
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
	private PlayerCopy copy;
	// Whether they're on the player in this frame.
	private boolean worn;
	// How many faces the player has.
	private int faces;
	// The player's face colours by corner while some are changed, which faces, and their colours before and now.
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
	 * @param copy   the copy of the player to follow instead, if there's one
	 * @param wanted everything they depend on
	 * @param maker makes them, or gives null while models load
	 */
	void show(Player player, PlayerCopy copy, List<Object> wanted, Supplier<FaceExtras> maker)
	{
		showJaw();
		this.copy = copy;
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
		copy.know(from);
		faces = from.getFaceCount();
		if (!follow(from, from))
		{
			hide();
		}
		else
		{
			worn = true;
			if (shows)
			{
				// Else only the headgear's hair changes.
				object.show(player);
			}
		}
	}

	/**
	 * Puts them on the player for an interface, once the scene is drawn, until showJaw. Returns false if they aren't
	 * worn.
	 */
	boolean wearInViewer(Model player)
	{
		if (!worn)
		{
			return false;
		}
		showJaw();
		changeFaces(player);
		faces = player.getFaceCount();
		if (!follow(player, null))
		{
			showJaw();
			return false;
		}
		return true;
	}

	/** Their model, in place for a camera at this position from the player. */
	Model seenFrom(double[] camera)
	{
		faceCamera(camera);
		return extras.getModel();
	}

	/** Moves them along with the face of a copy of the player, if they're shown. */
	void followCopy(Model copy)
	{
		if (object != null && client.isRuneLiteObjectRegistered(object))
		{
			follow(copy, null);
		}
	}

	/** Puts them where they were drawn, once the scene is. */
	void settle()
	{
		if (object != null)
		{
			object.settle();
		}
	}

	/** Hides the player's own jaw under a beard, and recolours hair on the headgear. */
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
		// Only pinned points and the nose's fold can do without the face.
		if (fit == null && used.stream().filter(point -> point != extras.getFoldPoint()).anyMatch(point -> Arrays.stream(extras.getPinned()).noneMatch(pinned -> pinned == point)))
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
		object = new PlayerObject(client, model, this::faceCamera, copy);
		return true;
	}

	/**
	 * Brings the front nearer to the camera, so headgear right next to glasses doesn't cut into them, and headgear
	 * covers a beard.
	 */
	private void faceCamera()
	{
		WorldView view = client.getWorldView(object.getWorldView());
		if (extras.getFront().length > 0 && view != null)
		{
			faceCamera(Viewpoint.camera(client, view, object));
		}
	}

	private void faceCamera(double[] camera)
	{
		int[] points = extras.getFront();
		if (Arrays.equals(camera, facedCamera))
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

	/**
	 * Moves them along with the face. Returns false if it isn't where it should be in the model.
	 *
	 * @param from the player's model or a copy of it
	 * @param look the model to take the light, tint and fade from, or null to keep them
	 */
	private boolean follow(Model from, @Nullable Model look)
	{
		int[] corners = extras.getCorners();
		int[][] fromCorners = Meshes.corners(from);
		float[][] fromPlaces = Meshes.places(from);
		if (faces < extras.getJawStart())
		{
			return false;
		}
		for (int i = 0; i < corners.length; i++)
		{
			int point = pointAt(fromCorners, corners[i]);
			if (point == -1)
			{
				return false;
			}
			Meshes.put(face, i, fromPlaces, point);
		}
		object.moveBack();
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
			int point = pointAt(fromCorners, extras.getPinnedTo()[i]);
			if (point == -1)
			{
				return false;
			}
			Meshes.put(places, extras.getPinned()[i], fromPlaces, point);
		}
		if (extras.getNoseFold() != null)
		{
			float[][] nose = new float[extras.getNose().length][];
			for (int i = 0; i < nose.length; i++)
			{
				int point = extras.getPinned()[i];
				nose[i] = new float[]{places[0][point], places[1][point], places[2][point]};
			}
			Meshes.put(places, extras.getFoldPoint(), extras.foldPlace(nose));
		}
		if (spare != -1)
		{
			// As far below the feet as the face is above them, as the GPU plugin sorts by the model's size.
			places[1][spare] = -places[1][seen];
		}
		if (look != null)
		{
			copyLook(model, look, corners);
		}
		for (int i = 0; i < extras.getFront().length; i++)
		{
			Meshes.put(front, i, places, extras.getFront()[i]);
		}
		facedCamera = null;
		Meshes.measure(model);
		return true;
	}

	/** The point at a corner of the player's model, which can be counted from the end, or -1 if there's none. */
	private int pointAt(int[][] corners, int corner)
	{
		int at = corner < 0 ? corner + corners.length * faces : corner;
		return at < 0 || at >= corners.length * faces ? -1 : corners[at % corners.length][at / corners.length];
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
		copyNoseLight(model, from);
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

	/** Gives the underside of the nose the light of the nose's corners, and the tip's where it meets a moustache. */
	private void copyNoseLight(Model model, Model from)
	{
		int[] nose = extras.getNose();
		int[][] fromColours = Meshes.colours(from);
		int[][] colours = Meshes.colours(model);
		int[][] corners = Meshes.corners(model);
		boolean folded = extras.getNoseFold() != null;
		for (int i = 0; i < nose.length; i++)
		{
			int at = nose[i] / nose.length;
			int corner = nose[i] % nose.length;
			// Flat faces have one shade, in the first list.
			int shade = fromColours[fromColours[2][at] == -1 ? 0 : fromColours[2][at] == Meshes.HIDDEN ? 2 : corner][at];
			int tinted = MakeoverApprenticePlugin.tinted(shade < 0 ? shade : HeadBuilder.noseShade(shade), from);
			int point = Meshes.corners(from)[corner][at];
			copyFacing(from, point, model, extras.getPinned()[i]);
			if (folded && i == 1)
			{
				copyFacing(from, point, model, extras.getFoldPoint());
			}
			for (int j = 0; j < corners.length * (folded ? 2 : 1); j++)
			{
				int side = j % corners.length;
				int face = j / corners.length;
				if (corners[side][face] == extras.getPinned()[i] || folded && i == 1 && corners[side][face] == extras.getFoldPoint())
				{
					colours[side][face] = tinted;
				}
			}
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
		worn = false;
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
