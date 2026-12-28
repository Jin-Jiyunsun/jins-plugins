package com.makeoverapprentice;

import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Model;
import net.runelite.api.Player;
import net.runelite.api.RuneLiteObject;
import net.runelite.api.WorldView;

/**
 * Puts glasses and a pipe on the player's own face in headgear that hides the hair, as an object of its own that
 * follows the face in their model. Nothing of the player changes.
 */
class FaceWear
{
	// How far off any point of the face can be, in world units, or they aren't the face's.
	private static final double MOST_OFF = 1;
	// How much nearer to the camera the front of the glasses goes.
	private static final double NEARER = 2.5;

	private final Client client;
	private final HeadBuilder headBuilder;
	// What it was last made for, and the result.
	private List<Object> made;
	private FaceExtras extras;
	private HeadFit fit;
	// The model's places and colours as made, and the player's face this frame.
	private float[][] rest;
	private int[][] shades;
	private float[][] face;
	// The front of the glasses before it's brought nearer, and the camera position it was last done for.
	private float[][] front;
	private double[] facedCamera;
	// A point that no shown face uses.
	private int spare;
	private RuneLiteObject object;
	private WorldView shownIn;

	@Inject
	FaceWear(Client client, HeadBuilder headBuilder)
	{
		this.client = client;
		this.headBuilder = headBuilder;
	}

	/** Shows them for this frame, those that go with this headgear. */
	void show(Player player, int headgear, boolean bodyB, Glasses glasses, int glassesColour, Pipe pipe, int pipeColour)
	{
		List<Object> wanted = Arrays.asList(headgear, bodyB, glasses, glassesColour, pipe, pipeColour);
		if (!wanted.equals(made))
		{
			hide();
			made = make(headgear, bodyB, glasses, glassesColour, pipe, pipeColour) ? wanted : null;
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
	}

	/** Makes the model, if any of it goes with the headgear. Returns false while models load. */
	private boolean make(int headgear, boolean bodyB, Glasses glasses, int glassesColour, Pipe pipe, int pipeColour)
	{
		object = null;
		extras = headBuilder.faceExtras(headgear, bodyB, glasses, glassesColour, pipe, pipeColour);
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
	 * Brings the front of the glasses nearer to the camera, so headgear right next to it doesn't cut into it. The game
	 * only moves the camera after BeforeRender, just before it asks for the object's model.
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
		Viewpoint.bringForward(model, points, camera, NEARER);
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
		for (int i = 0; i < corners.length; i++)
		{
			int at = corners[i] / fromCorners.length;
			if (at >= from.getFaceCount())
			{
				return false;
			}
			int point = fromCorners[corners[i] % fromCorners.length][at];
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
		copyLook(model, from, corners[0] / fromCorners.length);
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

	/** Gives them the tint and fade of the player's face. */
	private void copyLook(Model model, Model from, int skin)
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
		int fade = MakeoverApprenticePlugin.stack(fades == null ? 0 : fades[skin] & 0xFF, from.getTransparency() & 0xFF);
		Arrays.fill(model.getFaceTransparencies(), (byte) fade);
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
