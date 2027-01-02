package com.makeoverapprentice;

import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.Objects;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import javax.inject.Inject;
import lombok.RequiredArgsConstructor;
import net.runelite.api.AnimationController;
import net.runelite.api.Client;
import net.runelite.api.Model;
import net.runelite.api.Perspective;
import net.runelite.api.gameval.AnimationID;

/** Makes pictures of the worn head, as it is in dialogue or on the character. */
@RequiredArgsConstructor(onConstructor_ = @Inject)
class HeadPreview
{
	static final int WIDTH = 226;
	static final int HEIGHT = 220;
	/** The angle of heads in dialogue. */
	static final int TURN = 166;
	/** A full turn. */
	static final int FULL_TURN = 2048;
	private static final int TILT = 40;
	// Drawn larger than it's shown, for smooth edges.
	static final int LARGER = 2;
	private static final int DRAWN_WIDTH = WIDTH * LARGER;
	private static final int DRAWN_HEIGHT = HEIGHT * LARGER;

	// How far away the camera is, and its zoom: pixels for a slope of 1. Most hairstyles fit from the front.
	// Heads on the character are larger for their size, so theirs is less.
	private static final int AWAY = 400;
	private static final float ZOOM = 900;
	private static final float ZOOM_IN_GAME = 792;
	// How many frames to wait for an animation before going without.
	private static final int MOST_WAITED = 50;
	// Where the upper lip is in dialogue: how far to the sides, from and to how low, and how far forward.
	private static final int LIP_SIDE = 4;
	private static final int LIP_TOP = 9;
	private static final int LIP_BOTTOM = 17;
	private static final int LIP_FRONT = -36;
	// How thin the strip of skin above it is, and how far apart its points are to the sides and back.
	private static final int STRIP = 3;
	private static final float BESIDE = 0.5f;
	// Where the front of the face is on the character, without hats and hair: from and to how low, how far to the sides
	// and how far forward.
	private static final int FACE_TOP = -192;
	private static final int FACE_BOTTOM = -165;
	private static final int FACE_SIDE = 14;
	private static final int FACE_FRONT = -6;
	// The frame where standing turns the head furthest, which moves all of the face at least this far to the side.
	private static final int TURNED_FRAME = 6;
	private static final int TURNED = 1;
	// How much nearer a hat on the player's own hair counts as.
	private static final double OWN_HAT = 10;
	// How much nearer each priority counts as, and how much more from the front on the player's own head in dialogue.
	// Its hat is only known by those, and they're made for that side.
	private static final float LAYER = 3;
	private static final float OWN_LAYER = 40;

	private final Client client;
	private final HeadBuilder headBuilder;

	// The usual size of a saved look's picture, which has less around the head.
	static final int SMALL = 64;
	private static final float SMALL_SIZE = 0.32f;

	private HeadPainter painter;
	private int painterWidth;
	// The last head, to turn it without building it again, with its size.
	private Look built;
	private boolean builtInGame;
	private Model model;
	// Where its points are, by axis.
	private float[][] places;
	private HatInFront hat;
	private int size;
	// Talking in dialogue and standing on the character. They keep going when the look changes.
	private AnimationController talking;
	private AnimationController standing;
	// The one for the last head, and its frame in the last picture.
	private AnimationController animation;
	private int lastCycle;
	private int posedFrame;
	private Chathead chathead;
	// How the head on the character has moved since the animation's first frame.
	private HeadFit fit;
	// Each point of the skin above the lip, and the one on the lip below it.
	private int[][] lip = new int[0][];
	// How many frames it has waited for the animation.
	private int waited;

	/** Frees the memory for the pixels and the head. */
	void forget()
	{
		painter = null;
		built = null;
		model = null;
		places = null;
		waited = 0;
		hat = null;
		talking = null;
		standing = null;
		animation = null;
		chathead = null;
		fit = null;
	}

	/** Moves the head along, or puts both back to their first frame while paused. Gives whether it needs a new picture. */
	boolean tick(boolean paused)
	{
		if (animation == null || built == null)
		{
			return false;
		}
		int cycle = client.getGameCycle();
		if (paused)
		{
			Stream.of(talking, standing).filter(Objects::nonNull).forEach(AnimationController::reset);
		}
		else
		{
			animation.tick(cycle - lastCycle);
		}
		lastCycle = cycle;
		return animation.getFrame() != posedFrame && (builtInGame ? poseWorn() : pose());
	}

	/**
	 * A picture of the head, or null while its models are loading.
	 *
	 * @param turn the way it faces, up to FULL_TURN
	 * @param closer how much closer than usual it is
	 * @param inGame whether it's the head on the character, not the one in dialogue
	 */
	@Nullable
	BufferedImage draw(Look look, int turn, float closer, boolean inGame)
	{
		return draw(look, turn, (inGame ? ZOOM_IN_GAME : ZOOM) * closer, inGame, DRAWN_WIDTH, DRAWN_HEIGHT);
	}

	/** A picture of the head in dialogue for a saved look, or null while its models are loading. */
	@Nullable
	BufferedImage drawSmall(Look look, int size)
	{
		return draw(look, TURN, ZOOM * SMALL_SIZE * size / SMALL, false, size * LARGER, size * LARGER);
	}

	@Nullable
	private BufferedImage draw(Look look, int turn, float zoom, boolean inGame, int width, int height)
	{
		if ((!look.equals(built) || inGame != builtInGame) && !build(look, inGame))
		{
			return null;
		}
		if (painter == null || width != painterWidth)
		{
			painterWidth = width;
			painter = new HeadPainter(width, height);
		}
		float[][] at = seen(turn);
		for (int point = 0; point < at[0].length; point++)
		{
			at[0][point] = width / 2f + at[0][point] * zoom / at[2][point];
			at[1][point] = height / 2f + at[1][point] * zoom / at[2][point];
		}
		if (hat != null)
		{
			for (int point : hat.getPoints())
			{
				at[2][point] -= hat.getNearer() * HeadBuilder.CHATHEAD_SIZE;
			}
		}
		float front = inGame || !(look.getHead() instanceof OwnHead) ? 0 : Math.max(0, Perspective.COSINEF[turn]);
		return painter.paint(model, at, inGame ? HeadBuilder.HEAD_PRIORITY : HeadBuilder.CHATHEAD_PRIORITY,
			LAYER + front * OWN_LAYER, client.getTextureProvider());
	}

	/** Builds the head, or gives false while its models are loading. */
	private boolean build(Look look, boolean inGame)
	{
		if (!(inGame ? buildWorn(look) : buildChathead(look)))
		{
			return false;
		}
		built = look;
		builtInGame = inGame;
		waited = 0;
		size = inGame ? HeadBuilder.CHATHEAD_SIZE : 1;
		return true;
	}

	private boolean buildWorn(Look look)
	{
		WornHead worn = headBuilder.build(look);
		if (worn == null)
		{
			return false;
		}
		MakeoverApprenticePlugin.putScarf(worn, look);
		if (standing == null)
		{
			standing = start(AnimationID.HUMAN_READY);
		}
		animation = standing;
		chathead = null;
		model = worn.getModel();
		places = Meshes.copy(Meshes.places(model), model.getVerticesCount());
		// Each posed model is the same one again.
		float[][] first = Meshes.copy(Meshes.places(
			client.applyTransformations(model, animation.getAnimation(), 0, null, 0)), model.getVerticesCount());
		float[] turned = client.applyTransformations(model, animation.getAnimation(), TURNED_FRAME, null, 0).getVerticesX();
		fit = HeadFit.of(Meshes.usedPoints(model).stream()
			.filter(point -> places[1][point] > FACE_TOP && places[1][point] < FACE_BOTTOM
				&& Math.abs(places[0][point]) < FACE_SIDE && places[2][point] < FACE_FRONT
				&& Math.abs(turned[point] - first[0][point]) > TURNED).toArray(), first);
		if (!poseWorn() && waited++ < MOST_WAITED)
		{
			return false;
		}
		hat = worn.getLayers() == null ? worn.getHat() : new HatInFront(worn.getLayers().inFront(), OWN_HAT);
		return true;
	}

	private boolean buildChathead(Look look)
	{
		Chathead head = headBuilder.buildChathead(look);
		if (head != null && head.getModel() == null)
		{
			// The game's own head would do, so this asks for one with the hair's shade a step off.
			head = headBuilder.buildChathead(look.withHair(look.getHair() ^ 1));
		}
		if (head == null || head.getModel() == null)
		{
			return false;
		}
		if (talking == null)
		{
			talking = start(AnimationID.CHAT_PLEASED);
		}
		animation = talking;
		chathead = head;
		lip = lip(head.getModel());
		if (!pose() && waited++ < MOST_WAITED)
		{
			return false;
		}
		model = head.getModel();
		hat = head.getHat();
		return true;
	}

	/** Starts an animation that's played again and again, all of it and not only the end as the game can do. */
	private AnimationController start(int id)
	{
		lastCycle = client.getGameCycle();
		return new AnimationController(client, id).setOnFinished(AnimationController::reset);
	}

	/** Puts the head on the character in its current pose, in one piece. Gives false while the animation is loading. */
	private boolean poseWorn()
	{
		Model posed = animation.animate(model);
		posedFrame = animation.getFrame();
		if (posed == model || fit == null)
		{
			return false;
		}
		fit.fit(Meshes.places(posed));
		fit.apply(Meshes.copy(Meshes.places(model), model.getVerticesCount()), places);
		return true;
	}

	/** Puts the head in dialogue in its current pose. Gives false while the animation is loading. */
	private boolean pose()
	{
		Model head = chathead.getModel();
		Model posed = animation.animate(head);
		if (posed != head && chathead.getPaint() != null)
		{
			chathead.getPaint().follow(posed);
		}
		posedFrame = animation.getFrame();
		// The posed model is the game's, which it uses again.
		places = Meshes.copy(Meshes.places(posed), head.getVerticesCount());
		for (int[] pair : lip)
		{
			// The smile pulls the skin down over the lip.
			if (places[1][pair[0]] > places[1][pair[1]])
			{
				Meshes.put(places, pair[0], places, pair[1]);
			}
		}
		return posed != head;
	}

	/** Finds the points of the skin right above the upper lip, each with the lip's point below it. */
	private static int[][] lip(Model head)
	{
		float[] x = head.getVerticesX();
		float[] y = head.getVerticesY();
		float[] z = head.getVerticesZ();
		int[] near = Meshes.usedPoints(head).stream().filter(point -> Math.abs(x[point]) < LIP_SIDE
			&& y[point] > LIP_TOP && y[point] < LIP_BOTTOM && z[point] < LIP_FRONT).toArray();
		return Arrays.stream(near).boxed()
			.flatMap(above -> Arrays.stream(near)
				.filter(below -> y[below] - y[above] > 1 && y[below] - y[above] < STRIP
					&& Math.abs(x[below] - x[above]) < BESIDE && Math.abs(z[below] - z[above]) < BESIDE)
				.mapToObj(below -> new int[]{above, below}))
			.toArray(int[][]::new);
	}

	/** Where the camera sees each point: to the side, down and away. */
	private float[][] seen(int turn)
	{
		float turnSin = Perspective.SINEF[turn];
		float turnCos = Perspective.COSINEF[turn];
		float tiltSin = Perspective.SINEF[TILT];
		float tiltCos = Perspective.COSINEF[TILT];
		// The middle of the face, so it's in the same place with every style.
		float middleY = HatFit.middleY(!builtInGame);
		float middleZ = HatFit.middleZ(!builtInGame);
		float[][] at = new float[3][model.getVerticesCount()];
		for (int point = 0; point < at[0].length; point++)
		{
			float x = places[0][point] * size;
			float y = (places[1][point] - middleY) * size;
			float z = (places[2][point] - middleZ) * size;
			float back = z * turnCos - x * turnSin;
			Meshes.put(at, point, z * turnSin + x * turnCos, y * tiltCos - back * tiltSin, AWAY + y * tiltSin + back * tiltCos);
		}
		return at;
	}
}
