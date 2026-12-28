package com.makeoverapprentice;

import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Model;
import net.runelite.api.Player;
import net.runelite.api.RuneLiteObject;
import net.runelite.api.WorldView;

/**
 * Puts glasses and a pipe, or a beard, on the player's own face in headgear that hides the hair, as an object of its own
 * that follows the face in their model. Only a beard changes the player: it hides their own while the scene is drawn.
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
	// A point that no shown face uses.
	private int spare;
	private RuneLiteObject object;
	private WorldView shownIn;
	// The third face colours of the player's model while their own jaw is hidden, where that starts and its colours.
	private int[] hiddenIn;
	private int hiddenAt;
	private int[] hiddenColours;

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
		WorldView view = player.getWorldView();
		Model from = made == null || object == null || view == null || player.getLocalLocation() == null ? null : player.getModel();
		if (from == null || !follow(from))
		{
			hide();
			return;
		}
		if (view != shownIn)
		{
			hide();
		}
		MakeoverApprenticePlugin.place(object, player);
		if (!client.isRuneLiteObjectRegistered(object))
		{
			client.registerRuneLiteObject(object);
			shownIn = view;
		}
		hideJaw(from);
	}

	/** Hides the player's own jaw if a beard takes its place. */
	private void hideJaw(Model from)
	{
		if (extras.getJawFaces() == 0)
		{
			return;
		}
		hiddenIn = from.getFaceColors3();
		hiddenAt = from.getFaceCount() - extras.getJawStart();
		hiddenColours = Arrays.copyOfRange(hiddenIn, hiddenAt, hiddenAt + extras.getJawFaces());
		Arrays.fill(hiddenIn, hiddenAt, hiddenAt + hiddenColours.length, PlayerBody.HIDDEN);
	}

	/** Shows the player's own jaw again, as interfaces and other plugins use the same model. */
	void showJaw()
	{
		for (int i = 0; hiddenIn != null && i < hiddenColours.length; i++)
		{
			if (hiddenIn[hiddenAt + i] == PlayerBody.HIDDEN)
			{
				hiddenIn[hiddenAt + i] = hiddenColours[i];
			}
		}
		hiddenIn = null;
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
		float[][] places = extras.getPlaces();
		int count = extras.getCorners().length;
		fit = HeadFit.of(IntStream.range(0, count).toArray(), places[0], places[1], places[2]);
		if (fit == null)
		{
			return true;
		}
		face = new float[places.length][count];
		rest = Arrays.stream(HeadBuilder.places(model)).map(float[]::clone).toArray(float[][]::new);
		shades = Arrays.stream(HeadBuilder.colours(model)).map(int[]::clone).toArray(int[][]::new);
		spare = HeadBuilder.usedPoints(model).previousClearBit(model.getVerticesCount() - 1);
		front = new float[places.length][extras.getFront().length];
		object = new RuneLiteObject(client)
		{
			@Override
			public Model getModel()
			{
				if (this == object)
				{
					faceCamera();
				}
				return super.getModel();
			}
		};
		object.setModel(model);
		return true;
	}

	/**
	 * Brings the front nearer to the camera, so headgear right next to glasses doesn't cut into them, and headgear covers
	 * a beard. The game only moves the camera after BeforeRender, just before it asks for the object's model.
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
		float[][] places = HeadBuilder.places(model);
		for (int axis = 0; axis < places.length; axis++)
		{
			for (int i = 0; i < points.length; i++)
			{
				places[axis][points[i]] = front[axis][i];
			}
		}
		Viewpoint.bringForward(model, points, camera, extras.getNearer());
		measure(model);
	}

	/** Works out the model's size again after it's moved. */
	private static void measure(Model model)
	{
		// Clears the measured bounds.
		model.translate(0, 0, 0);
		model.calculateBoundsCylinder();
	}

	/** Moves them along with the face. Returns false if it isn't where it should be in the player's model. */
	private boolean follow(Model from)
	{
		int[] corners = extras.getCorners();
		int[][] fromCorners = HeadBuilder.corners(from);
		float[][] fromPlaces = HeadBuilder.places(from);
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
			for (int axis = 0; axis < face.length; axis++)
			{
				face[axis][i] = fromPlaces[axis][point];
			}
		}
		fit.fit(face[0], face[1], face[2]);
		if (fit.furthestOff(face[0], face[1], face[2]) > MOST_OFF)
		{
			return false;
		}
		Model model = extras.getModel();
		float[][] places = HeadBuilder.places(model);
		fit.apply(rest[0], rest[1], rest[2], places[0], places[1], places[2], rest[0].length);
		if (spare != -1)
		{
			// As far below the feet as the face is above them, as the GPU plugin sorts by the model's size.
			places[1][spare] = -face[1][0];
		}
		for (int i = 0; i < extras.getPinned().length; i++)
		{
			int point = pointAt(from, fromCorners, extras.getPinnedTo()[i]);
			if (point == -1)
			{
				return false;
			}
			for (int axis = 0; axis < places.length; axis++)
			{
				places[axis][extras.getPinned()[i]] = fromPlaces[axis][point];
			}
		}
		copyLook(model, from, corners);
		for (int axis = 0; axis < places.length; axis++)
		{
			for (int i = 0; i < front[axis].length; i++)
			{
				front[axis][i] = places[axis][extras.getFront()[i]];
			}
		}
		facedCamera = null;
		measure(model);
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
		int[][] colours = HeadBuilder.colours(model);
		for (int i = 0; i < colours.length; i++)
		{
			for (int at = 0; at < colours[i].length; at++)
			{
				// Negative values are marks, such as for hidden faces.
				int shade = shades[i][at];
				colours[i][at] = shade < 0 ? shade : MakeoverApprenticePlugin.tinted(shade, from);
			}
		}
		byte[] fades = from.getFaceTransparencies();
		int least = fades == null ? 0 : Arrays.stream(corners)
			.map(corner -> fades[Math.floorMod(corner, colours.length * from.getFaceCount()) / colours.length] & 0xFF).min().orElse(0);
		int fade = MakeoverApprenticePlugin.stack(least, from.getTransparency() & 0xFF);
		Arrays.fill(model.getFaceTransparencies(), (byte) fade);
		int[][] fromColours = HeadBuilder.colours(from);
		for (int cover : extras.getCovers())
		{
			for (int i = 0; i < colours.length; i++)
			{
				int shade = fromColours[i][cover];
				colours[i][cover] = shade < 0 ? shade : MakeoverApprenticePlugin.tinted(shade, from);
			}
			model.getFaceTransparencies()[cover] = (byte) MakeoverApprenticePlugin.stack(
				fades == null ? 0 : fades[cover] & 0xFF, from.getTransparency() & 0xFF);
		}
	}

	/** Places them again, if they're shown. */
	void place(Player player)
	{
		if (shownIn != null)
		{
			MakeoverApprenticePlugin.place(object, player);
		}
	}

	void hide()
	{
		showJaw();
		if (object != null && client.isRuneLiteObjectRegistered(object))
		{
			client.removeRuneLiteObject(object);
		}
		shownIn = null;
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
