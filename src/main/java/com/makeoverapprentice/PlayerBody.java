package com.makeoverapprentice;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntPredicate;
import java.util.stream.IntStream;
import javax.annotation.Nullable;
import javax.inject.Inject;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import net.runelite.api.Client;
import net.runelite.api.ColorTextureOverride;
import net.runelite.api.Model;
import net.runelite.api.Player;
import net.runelite.api.PlayerComposition;
import net.runelite.api.gameval.AnimationID;
import net.runelite.api.kit.KitType;

/**
 * The player's own model, as the game makes it from what they have on, and where their own head is in it. Their
 * headgear comes off for each frame that's drawn and goes back on right after, so other plugins never find it
 * gone. Making a model takes the game a while, so it's asked for no more than needed: it keeps those it has made, by what
 * was on when it was last told of a change and by what an animation has them hold instead.
 */
final class PlayerBody
{
	// In the standing pose, points of the player's own head below this height (y points down) can belong to the neck,
	// which bends with the body.
	private static final int NECK_TOP = -174;
	// Stand-in hairstyles (kit ids) per body type, used when the hair slot is empty.
	private static final int STAND_IN_HAIR_A = 0;
	private static final int STAND_IN_HAIR_B = 45;
	private static final int MOST_KNOWN = 4;
	// How far down hair reaches at most in the standing pose, with room to spare.
	private static final int LOWEST_HAIR = -130;
	// The game's mark for a face that isn't drawn, in place of its last colour.
	private static final int HIDDEN = -2;

	/** One of the game's models of the player, and their own head in it. */
	@Getter
	@RequiredArgsConstructor
	static class Found
	{
		private final HeadFaces.Ranges ranges;
		private final HeadFit fit;
		/** Where the points of their own head are while standing, by point of the model. */
		private final float[] restX;
		private final float[] restY;
		private final float[] restZ;
		/** Where the corners of the upper body's faces are then, one face after the other, along each axis. */
		private final float[][] body;
		// The colours its faces are drawn in, which all copies of the model share.
		private final int[] colours;
		// What those were of the faces that have been hidden, and the mark for hidden ones for all others.
		private int[] shown;
		// The last face that has been hidden, or -1 if none are.
		private int hidden = -1;
		// Which faces have been given other corners, with the ones they had, and the model's lists of those.
		private final Map<Integer, int[]> turned = new HashMap<>();
		private int[][] corners;
		// The model's lists that light goes by: the shades of each corner of its faces, then which way its points face along each
		// axis; and what was in those where that has been changed, by place in the list and which list it is.
		private final Map<Integer, Integer> relit = new HashMap<>();
		private int[][] lights;

		/** Hides a face. Other plugins can hide some of their own in the same list, so only this one is remembered. */
		void hide(int face)
		{
			if (colours[face] == HIDDEN)
			{
				return;
			}
			if (hidden == -1)
			{
				shown = shown == null ? new int[colours.length] : shown;
				Arrays.fill(shown, HIDDEN);
			}
			hidden = face;
			shown[face] = colours[face];
			colours[face] = HIDDEN;
		}

		/** Whether the head is hidden, and no other plugin has put back how it was. */
		boolean isHidden()
		{
			return hidden != -1 && colours[hidden] == HIDDEN;
		}

		/** Gives a face other corners. */
		void turn(Model model, int face, int a, int b, int c)
		{
			corners = HeadBuilder.corners(model);
			if (corners[0][face] != a || corners[1][face] != b || corners[2][face] != c)
			{
				turned.putIfAbsent(face, new int[]{corners[0][face], corners[1][face], corners[2][face]});
				putCorners(face, new int[]{a, b, c});
			}
		}

		private void putCorners(int face, int[] points)
		{
			for (int i = 0; i < corners.length; i++)
			{
				corners[i][face] = points[i];
			}
		}

		/**
		 * Gives corners of its faces another light: for each the face, which corner of it, the shade, the point there and which
		 * way that faces, which 117 HD lights by.
		 */
		void relight(Model model, List<int[]> corners)
		{
			if (corners.isEmpty())
			{
				return;
			}
			int[][] shades = HeadBuilder.colours(model);
			int[][] facing = HeadBuilder.facing(model);
			lights = new int[][]{shades[0], shades[1], shades[2], facing[0], facing[1], facing[2]};
			for (int[] corner : corners)
			{
				relight(corner[1], corner[0], corner[2]);
				for (int axis = 0; axis < facing.length && facing[0] != null; axis++)
				{
					relight(shades.length + axis, corner[3], corner[4 + axis]);
				}
			}
		}

		private void relight(int list, int index, int value)
		{
			if (lights[list][index] != value)
			{
				relit.putIfAbsent(index * lights.length + list, lights[list][index]);
				lights[list][index] = value;
			}
		}

		/** What the last colour of a face was before it was hidden. */
		int original(int face)
		{
			return colours[face] == HIDDEN && hidden != -1 ? shown[face] : colours[face];
		}

		/** Puts the faces back that this has hidden or turned, and the light it has changed. */
		void restore()
		{
			relit.forEach((number, was) ->
			{
				int[] list = lights[number % lights.length];
				if (list != null)
				{
					list[number / lights.length] = was;
				}
			});
			relit.clear();
			turned.forEach(this::putCorners);
			turned.clear();
			for (int face = 0; face < colours.length && hidden != -1; face++)
			{
				colours[face] = shown[face] == HIDDEN ? colours[face] : shown[face];
			}
			hidden = -1;
		}
	}

	private final Client client;
	private final HeadBuilder headBuilder;
	private final HeadFaces faces = new HeadFaces();

	// The game's list of what the player has on while it's changed for a frame, and what's really in it.
	private int[] changedLook;
	private int[] realLook;
	// What's in the headgear's place then: a number below those of hairstyles and items, so the game shows nothing for it.
	// Another one has the game make all models again.
	private int takenOff = 1;
	// Whether the game has been told of that look, so it shows the player that way until it's told of another.
	private boolean told;

	// What the player really had on when their model was last looked at, what was left of that without headgear, and which
	// animation they were in.
	private int look;
	private int bare;
	private int animation;
	// The game tick on which their own head couldn't be found, to try again on the next one.
	private int failedTick = -1;

	// The models found out about for this look, by their colours, and prints of those known to be without the headgear.
	private final Map<int[], Found> known = new IdentityHashMap<>();
	private final Set<Integer> right = new HashSet<>();
	// Where the corners of their own head are in the standing pose, and then those of the upper body, by axis and by what they
	// have on.
	private final Map<List<Integer>, float[][]> standing = new Recent<>(6);

	// This frame's model, which is the game's shared one, so only good until any other is asked for.
	@Getter
	private Model model;
	private Found found;

	@Inject
	PlayerBody(Client client, HeadBuilder headBuilder)
	{
		this.client = client;
		this.headBuilder = headBuilder;
	}

	/**
	 * Gets the player ready for the frame that's about to be drawn, without headgear as the worn head comes with it, and
	 * finds their own head in the model for it.
	 *
	 * @return null if there's no head to follow, or not yet
	 */
	@Nullable
	Found dress(Player player, PlayerComposition composition)
	{
		putGearBack();
		if (!told)
		{
			// What's known is of models with the headgear on, if anything.
			clear();
		}
		int now = hash(composition);
		int playing = player.getAnimation();
		boolean same = now == look && playing == animation;
		if (same && found == null && failedTick == client.getTickCount())
		{
			takeOff(composition);
			return null;
		}
		boolean unknown = false;
		if (same && found != null)
		{
			// Before anything is taken off, as the game can make the model now and keep it.
			model = player.getModel();
			Found seen = model == null ? null : known.get(model.getFaceColors3());
			if (model == null || seen != null)
			{
				takeOff(composition);
				found = seen == null ? found : seen;
				return seen;
			}
			unknown = true;
		}
		look = now;
		animation = playing;
		takeOff(composition);
		boolean differs = shows(realLook[KitType.HEAD.getIndex()])
			|| realLook[KitType.HAIR.getIndex()] != changedLook[KitType.HAIR.getIndex()];
		int left = bareHash(composition);
		boolean anew = left != bare || found == null || unknown && differs;
		if (left != bare)
		{
			right.clear();
		}
		bare = left;
		tell(composition, anew);
		model = player.getModel();
		found = model == null ? null : known.get(model.getFaceColors3());
		if (model != null && found == null && differs && !anew && !right.contains(print(model)))
		{
			// Another plugin can have asked for it between two frames, while the headgear was on.
			tell(composition, true);
			model = player.getModel();
		}
		if (model != null && found == null)
		{
			right.add(print(model));
			found = find(player, composition);
		}
		return found;
	}

	/**
	 * The same with the headgear left on, for while an interface shows the player as well. That's drawn after the scene, from
	 * the same model.
	 */
	@Nullable
	Found dressFully(Player player, PlayerComposition composition)
	{
		if (worn(composition, KitType.HAIR) == 0 || headgear(composition) == 0)
		{
			// That needs the stand-in, or there's nothing to leave on. The number in its place also keeps the model from being
			// shared with anyone who looks the same.
			return dress(player, composition);
		}
		if (told)
		{
			clear();
		}
		int now = hash(composition);
		int playing = player.getAnimation();
		if (now != look || playing != animation)
		{
			look = now;
			animation = playing;
			failedTick = -1;
		}
		model = player.getModel();
		found = model == null ? null : known.get(model.getFaceColors3());
		if (model != null && found == null && failedTick != client.getTickCount())
		{
			found = find(player, composition);
		}
		return found;
	}

	/** Tells the game that the look has changed. */
	private void tell(PlayerComposition composition, boolean anew)
	{
		if (anew)
		{
			forget();
			takenOff = takenOff % (PlayerComposition.KIT_OFFSET - 1) + 1;
			changedLook[KitType.HEAD.getIndex()] = takenOff;
		}
		// Not on every frame: the server can send a look for which the game then drops its model each time.
		composition.setHash();
		told = true;
	}

	/**
	 * Takes headgear off. If a transmog plugin has hidden a helmet, the hair slot can still be empty, so then a stand-in
	 * hairstyle goes on to give the chosen head something to follow; it's hidden with the rest of the player's own head.
	 */
	private void takeOff(PlayerComposition composition)
	{
		changedLook = composition.getEquipmentIds();
		realLook = changedLook.clone();
		if (worn(composition, KitType.HAIR) == 0)
		{
			changedLook[KitType.HAIR.getIndex()] = PlayerComposition.KIT_OFFSET
				+ (composition.getGender() == 0 ? STAND_IN_HAIR_A : STAND_IN_HAIR_B);
		}
		changedLook[KitType.HEAD.getIndex()] = takenOff;
	}

	/** Puts back what the player really has on, so other plugins never find it changed. */
	void putGearBack()
	{
		// Unless one has already put something else there.
		if (changedLook != null && changedLook[KitType.HEAD.getIndex()] == takenOff)
		{
			System.arraycopy(realLook, 0, changedLook, 0, realLook.length);
		}
		changedLook = null;
	}

	/** Shows the player's own head again in all of the game's models of them. */
	void showHead()
	{
		known.values().forEach(Found::restore);
	}

	private void forget()
	{
		showHead();
		known.clear();
		found = null;
	}

	/** Has the game show the player as they really are again. */
	void clear()
	{
		putGearBack();
		forget();
		right.clear();
		look = 0;
		bare = 0;
		failedTick = -1;
		Player player = client.getLocalPlayer();
		PlayerComposition composition = player == null ? null : player.getPlayerComposition();
		if (told && composition != null)
		{
			composition.setHash();
		}
		told = false;
	}

	/** Finds the player's own head in this frame's model and how it's moved since the standing pose. */
	@Nullable
	private Found find(Player player, PlayerComposition composition)
	{
		HeadFaces.Ranges ranges = locate(player, composition);
		int[] corners = ranges == null ? null : ranges.corners(model);
		if (corners == null)
		{
			failedTick = client.getTickCount();
			return null;
		}
		List<Integer> key = standingKey(composition);
		float[][] places = standing.get(key);
		if (places == null || places[0].length != corners.length)
		{
			if (!standingLoaded())
			{
				// Tried again next frame.
				failedTick = -1;
				return null;
			}
			places = stand(player, composition);
			// That was in the same model.
			model = player.getModel();
			if (places == null || places[0].length != corners.length || model == null)
			{
				failedTick = client.getTickCount();
				return null;
			}
			standing.put(key, places);
		}

		// The head itself is the same in both, so its corners pair up in order.
		int vertices = model.getVerticesCount();
		float[] restX = new float[vertices];
		float[] restY = new float[vertices];
		float[] restZ = new float[vertices];
		for (int i = 0; i < corners.length; i++)
		{
			restX[corners[i]] = places[0][i];
			restY[corners[i]] = places[1][i];
			restZ[corners[i]] = places[2][i];
		}
		// Only what's above the neck tells how the head itself moves.
		HeadFit fit = HeadFit.of(Arrays.stream(corners).distinct().filter(point -> restY[point] < NECK_TOP).toArray(), restX, restY, restZ);
		if (fit == null)
		{
			failedTick = client.getTickCount();
			return null;
		}
		if (known.size() >= MOST_KNOWN)
		{
			showHead();
			known.clear();
		}
		Found found = new Found(ranges, fit, restX, restY, restZ, Arrays.copyOfRange(places, 3, places.length), model.getFaceColors3());
		known.put(found.colours, found);
		return found;
	}

	/** Where the player's own head is in this frame's model, or null if it can't be told. */
	@Nullable
	private HeadFaces.Ranges locate(Player player, PlayerComposition composition)
	{
		HeadFaces.Ranges ranges = faces.known(composition, model);
		if (ranges == null)
		{
			int beard = headBuilder.beardFaces(worn(composition, KitType.JAW), composition.getGender() == 1);
			if (beard == -1)
			{
				return null;
			}
			ranges = faces.search(player, composition, beard);
			// That had the game drop it.
			model = player.getModel();
		}
		return ranges == null || model == null || model.getFaceCount() != ranges.getFaceCount() ? null : ranges;
	}

	/**
	 * Whether the game has loaded the standing pose; asking makes it load. Until then it quietly poses the player in their
	 * weapon's stance instead.
	 */
	private boolean standingLoaded()
	{
		return standingLoaded(client, model);
	}

	static boolean standingLoaded(Client client, Model model)
	{
		int count = model.getVerticesCount();
		float[] before = Arrays.copyOf(model.getVerticesY(), count);
		Model posed = client.applyTransformations(model, client.loadAnimation(AnimationID.HUMAN_READY), 0, null, 0);
		return !Arrays.equals(before, 0, count, posed.getVerticesY(), 0, count);
	}

	/** Takes where the corners of the player's own head and upper body are in the standing pose, by briefly putting them in it. */
	@Nullable
	private float[][] stand(Player player, PlayerComposition composition)
	{
		int animation = player.getAnimation();
		int animationFrame = player.getAnimationFrame();
		int pose = player.getPoseAnimation();
		int poseFrame = player.getPoseAnimationFrame();
		IntPredicate smoothing = client.getAnimationInterpolationFilter();
		try
		{
			// Not the weapon's own stance, as some hold the head to one side.
			player.setAnimation(-1);
			player.setPoseAnimation(AnimationID.HUMAN_READY);
			player.setPoseAnimationFrame(0);
			// Animation smoothing would mix in some of the next frame.
			client.setAnimationInterpolationFilter(null);
			model = player.getModel();
			// Many animations take held items out of the model or show others, which moves the head's faces to another
			// place in it.
			HeadFaces.Ranges ranges = model == null ? null : locate(player, composition);
			if (ranges == null)
			{
				return null;
			}
			int[] head = ranges.corners(model);
			int[] body = bodyCorners(ranges, headBuilder.hatFaces(headgear(composition), composition.getGender() == 1));
			float[][] axes = {model.getVerticesX(), model.getVerticesY(), model.getVerticesZ()};
			float[][] places = new float[2 * axes.length][];
			for (int axis = 0; axis < axes.length; axis++)
			{
				places[axis] = places(axes[axis], head);
				places[axes.length + axis] = places(axes[axis], body);
			}
			return places;
		}
		finally
		{
			client.setAnimationInterpolationFilter(smoothing);
			player.setAnimation(animation);
			player.setAnimationFrame(animationFrame);
			player.setPoseAnimation(pose);
			player.setPoseAnimationFrame(poseFrame);
		}
	}

	/** Whether the player wears headgear that hides their hair: the game then sends their look with the hair slot empty. */
	static boolean hidesHair(PlayerComposition composition)
	{
		return headgear(composition) != 0 && worn(composition, KitType.HAIR) == 0;
	}

	/** Whether the player is sent without hair, top and legs, so there's nothing for a head to go on. */
	static boolean isInvisible(PlayerComposition composition)
	{
		return worn(composition, KitType.HAIR) == 0 && worn(composition, KitType.TORSO) == 0 && worn(composition, KitType.LEGS) == 0;
	}

	/** The equipment id of the headgear the player has on, or 0 for none. */
	static int headgear(PlayerComposition composition)
	{
		int id = worn(composition, KitType.HEAD);
		return id > PlayerComposition.ITEM_OFFSET ? id : 0;
	}

	/** The equipment id of what's in a slot, or 0 for nothing. Transmog plugins can leave item 0 there for that. */
	static int worn(PlayerComposition composition, KitType slot)
	{
		int id = composition.getEquipmentIds()[slot.getIndex()];
		return id == PlayerComposition.ITEM_OFFSET ? 0 : id;
	}

	/** Whether the game shows anything for an equipment id. */
	private static boolean shows(int id)
	{
		return id >= PlayerComposition.KIT_OFFSET && id != PlayerComposition.ITEM_OFFSET;
	}

	/** A number for all that the game makes the player's model from. Each look from the server comes in a list of its own. */
	private static int hash(PlayerComposition composition)
	{
		int[] ids = composition.getEquipmentIds();
		int hash = (System.identityHashCode(ids) * 31 + Arrays.hashCode(ids)) * 31 + Arrays.hashCode(composition.getColors());
		for (KitType slot : KitType.values())
		{
			hash = hash * 31 + hash(composition.getColorTextureOverride(slot));
		}
		return hash;
	}

	/** The same for what's left without headgear, in whichever list. */
	private static int bareHash(PlayerComposition composition)
	{
		int hash = composition.getGender() * 31 + Arrays.hashCode(composition.getColors());
		for (KitType slot : KitType.values())
		{
			hash = slot == KitType.HEAD ? hash : (hash * 31 + composition.getEquipmentIds()[slot.getIndex()]) * 31
				+ hash(composition.getColorTextureOverride(slot));
		}
		return hash;
	}

	/** A number for the colours another plugin or the server has given what's in a slot. */
	static int hash(@Nullable ColorTextureOverride override)
	{
		return override == null ? 0 : Arrays.hashCode(override.getColorToReplaceWith()) + Arrays.hashCode(override.getTextureToReplaceWith());
	}

	/** The corners of those faces of the model that hair can touch, but for the head's and those of a hat, which come first. */
	private int[] bodyCorners(HeadFaces.Ranges ranges, int hat)
	{
		int[] shown = model.getFaceColors3();
		int[][] corners = HeadBuilder.corners(model);
		float[] y = model.getVerticesY();
		// Only smooth faces share their light.
		return IntStream.range(hat, model.getFaceCount()).filter(face -> shown[face] >= 0 && !ranges.contains(face)
			&& Math.min(y[corners[0][face]], Math.min(y[corners[1][face]], y[corners[2][face]])) < LOWEST_HAIR)
			.flatMap(face -> Arrays.stream(corners).mapToInt(corner -> corner[face])).toArray();
	}

	private static float[] places(float[] axis, int[] points)
	{
		float[] places = new float[points.length];
		for (int i = 0; i < points.length; i++)
		{
			places[i] = axis[points[i]];
		}
		return places;
	}

	/** What the standing pose of the player's own head depends on. */
	private static List<Integer> standingKey(PlayerComposition composition)
	{
		List<Integer> key = new ArrayList<>();
		key.add(composition.getGender());
		for (KitType slot : KitType.values())
		{
			if (slot != KitType.HEAD)
			{
				key.add(composition.getEquipmentIds()[slot.getIndex()]);
				key.add(hash(composition.getColorTextureOverride(slot)));
			}
		}
		return key;
	}

	/** A number for the colours a model's faces are in, whatever their shades, which no model with other gear has. */
	private static int print(Model model)
	{
		int[] colours = model.getFaceColors1();
		int print = model.getFaceCount();
		for (int face = 0; face < model.getFaceCount(); face++)
		{
			print = print * 31 + (colours[face] >> 7);
		}
		return print;
	}
}
