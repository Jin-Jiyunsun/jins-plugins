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
 * The player's own model and where their head is in it. Headgear is taken off only while a frame is drawn, and models
 * are asked for as little as possible, as the game takes a while to make them.
 */
final class PlayerBody
{
	// In the standing pose, points of the head below this height (y points down) can belong to the neck.
	private static final int NECK_TOP = -174;
	// Stand-in hairstyles (kit ids) per body type, for an empty hair slot.
	private static final int STAND_IN_HAIR_A = 0;
	private static final int STAND_IN_HAIR_B = 45;
	private static final int MOST_KNOWN = 4;
	// The lowest that hair reaches in the standing pose, with room to spare.
	private static final int LOWEST_HAIR = -130;
	// The game's mark for a face that isn't drawn, in place of its third colour.
	private static final int HIDDEN = -2;

	/** One of the game's models of the player, and their own head in it. */
	@Getter
	@RequiredArgsConstructor
	static class Found
	{
		private final HeadFaces.Ranges ranges;
		private final HeadFit fit;
		/** The standing positions of the head's points, by point of the model. */
		private final float[] restX;
		private final float[] restY;
		private final float[] restZ;
		/** The standing positions of the upper body's face corners, by axis. */
		private final float[][] body;
		// The model's third face colours, a list that all its copies share.
		private final int[] colours;
		// The original colours of hidden faces, and the hidden mark for all others.
		private int[] shown;
		// The last hidden face, or -1 for none.
		private int hidden = -1;
		// The original corners of turned faces, and the model's corner lists.
		private final Map<Integer, int[]> turned = new HashMap<>();
		private int[][] corners;
		// The original values of changed light, by place and list, and the model's lists: three of corner shades, then
		// three of point normals.
		private final Map<Integer, Integer> relit = new HashMap<>();
		private int[][] lights;

		/** Hides a face and remembers its colour. Other plugins can hide faces in the same list. */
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

		/** Whether the head is still hidden, as other plugins can undo it. */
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
		 * Changes the light of face corners. Each entry is the face, the corner, the shade, the point and its normal.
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

		/** The third colour of a face before it was hidden. */
		int original(int face)
		{
			return colours[face] == HIDDEN && hidden != -1 ? shown[face] : colours[face];
		}

		/** Undoes all hiding, turning and lighting done here. */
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

	// The game's list of the player's equipment while it's changed for a frame, and its real contents.
	private int[] changedLook;
	private int[] realLook;
	// The number in the headgear's slot meanwhile, for which the game shows nothing. A new number makes the game build
	// all models again.
	private int takenOff = 1;
	// Whether the game has been told of the changed look.
	private boolean told;

	// Hashes of the player's real look and of the look without headgear, and their animation, when the model was last
	// checked.
	private int look;
	private int bare;
	private int animation;
	// The game tick on which the head couldn't be found, to try again on the next one.
	private int failedTick = -1;

	// The known models of this look, by their colour list, and prints of those known to be without headgear.
	private final Map<int[], Found> known = new IdentityHashMap<>();
	private final Set<Integer> right = new HashSet<>();
	// The standing positions of the head's corners, then the upper body's, by axis and equipment.
	private final Map<List<Integer>, float[][]> standing = new Recent<>(6);

	// This frame's model. It's shared by the game, so only valid until another is asked for.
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
	 * Takes headgear off for the frame about to be drawn, and finds the player's own head in the model.
	 *
	 * @return null if there's no head to follow (yet)
	 */
	@Nullable
	Found dress(Player player, PlayerComposition composition)
	{
		putGearBack();
		if (!told)
		{
			// Known models have the headgear on.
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
			// Asked for before anything is taken off, so the game stores it under the current look.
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
			// Another plugin may have asked for this model while the headgear was on.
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

	/** The same with headgear left on, for when an interface shows the player's model after the scene. */
	@Nullable
	Found dressFully(Player player, PlayerComposition composition)
	{
		if (worn(composition, KitType.HAIR) == 0 || headgear(composition) == 0)
		{
			// An empty hair slot needs the stand-in, and without headgear there's nothing to leave on. The number in
			// the head slot also keeps the model from being shared with other players.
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
		// Only on changes, as this can make the game drop its stored model.
		composition.setHash();
		told = true;
	}

	/** Takes headgear off, and puts a stand-in hairstyle in an empty hair slot so there's a head to follow. */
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

	/** Puts back what the player really has on. */
	void putGearBack()
	{
		// Unless another plugin has changed it since.
		if (changedLook != null && changedLook[KitType.HEAD.getIndex()] == takenOff)
		{
			System.arraycopy(realLook, 0, changedLook, 0, realLook.length);
		}
		changedLook = null;
	}

	/** Shows the player's own head again in all known models. */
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

	/** Shows the player as they really are and forgets all models. */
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

	/** Finds the player's own head in this frame's model and how it has moved since the standing pose. */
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
				// Tries again next frame.
				failedTick = -1;
				return null;
			}
			places = stand(player, composition);
			// Finding it posed the same shared model.
			model = player.getModel();
			if (places == null || places[0].length != corners.length || model == null)
			{
				failedTick = client.getTickCount();
				return null;
			}
			standing.put(key, places);
		}

		// The head's corners are in the same order in both models.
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
		// Without the neck, which bends with the body.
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

	/** Where the player's own head is in this frame's model, or null if unknown. */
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
			// Finding it dropped the stored model.
			model = player.getModel();
		}
		return ranges == null || model == null || model.getFaceCount() != ranges.getFaceCount() ? null : ranges;
	}

	/**
	 * Whether the standing pose is loaded, which this also starts. Until then the game uses the weapon's stance
	 * instead.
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

	/** Takes the standing positions of the head's and upper body's corners, by briefly posing the player. */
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
			// The standing pose replaces the weapon's stance, which can tilt the head.
			player.setAnimation(-1);
			player.setPoseAnimation(AnimationID.HUMAN_READY);
			player.setPoseAnimationFrame(0);
			// Animation smoothing would mix in the next frame.
			client.setAnimationInterpolationFilter(null);
			model = player.getModel();
			// Animations can add or remove held items, which moves the head's faces to another place in the model.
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

	/** Whether the player wears headgear that hides their hair, which leaves the hair slot empty. */
	static boolean hidesHair(PlayerComposition composition)
	{
		return headgear(composition) != 0 && worn(composition, KitType.HAIR) == 0;
	}

	/** Whether the player is sent without hair, top and legs. */
	static boolean isInvisible(PlayerComposition composition)
	{
		return worn(composition, KitType.HAIR) == 0 && worn(composition, KitType.TORSO) == 0 && worn(composition, KitType.LEGS) == 0;
	}

	/** The equipment id of the player's headgear, or 0 for none. */
	static int headgear(PlayerComposition composition)
	{
		int id = worn(composition, KitType.HEAD);
		return id > PlayerComposition.ITEM_OFFSET ? id : 0;
	}

	/** The equipment id in a slot, or 0 for none. Transmog plugins can use item 0 for an empty slot. */
	static int worn(PlayerComposition composition, KitType slot)
	{
		int id = composition.getEquipmentIds()[slot.getIndex()];
		return id == PlayerComposition.ITEM_OFFSET ? 0 : id;
	}

	/** Whether an equipment id shows anything. */
	private static boolean shows(int id)
	{
		return id >= PlayerComposition.KIT_OFFSET && id != PlayerComposition.ITEM_OFFSET;
	}

	/** A hash of everything the player's model is made from, including which equipment list it is. */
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

	/** The same without headgear, for any equipment list. */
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

	/** A hash of a slot's replaced colours. */
	static int hash(@Nullable ColorTextureOverride override)
	{
		return override == null ? 0 : Arrays.hashCode(override.getColorToReplaceWith()) + Arrays.hashCode(override.getTextureToReplaceWith());
	}

	/** The corners of the smooth body faces that hair can reach, without the head and the hat, which comes first. */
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

	/** A key for what the standing pose of the head depends on. */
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

	/** A hash of a model's face colours without shades, to tell models with other equipment apart. */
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
