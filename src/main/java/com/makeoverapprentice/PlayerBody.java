package com.makeoverapprentice;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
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
import net.runelite.api.gameval.ItemID;
import net.runelite.api.kit.KitType;

/**
 * The player's own model and where their head is in it. It's only changed while a frame is drawn, and models are asked
 * for as little as possible, as the game takes a while to make them.
 */
@RequiredArgsConstructor(onConstructor_ = @Inject)
final class PlayerBody
{
	// The Demonic hoods.
	private static final Set<Integer> LEFT_ALONE = Set.of(ItemID.LEAGUE_6_RELIC_HUNTER_HOOD_T1,
		ItemID.LEAGUE_6_RELIC_HUNTER_HOOD_T2, ItemID.LEAGUE_6_RELIC_HUNTER_HOOD_T3);
	// In the standing pose, points of the head below this height (y points down) can belong to the neck.
	private static final int NECK_TOP = -174;
	// Stand-in hairstyles (kit ids) per body type, for an empty hair slot.
	private static final int STAND_IN_HAIR_A = 0;
	private static final int STAND_IN_HAIR_B = 45;
	private static final int MOST_KNOWN = 4;
	private static final KitType[] SLOTS = KitType.values();
	private static final KitType[] BARE_SLOTS = Arrays.stream(SLOTS).filter(slot -> slot != KitType.HEAD).toArray(KitType[]::new);
	// The lowest that hair reaches in the standing pose, with room to spare.
	private static final int LOWEST_HAIR = -130;

	/** One of the game's models of the player, and their own head in it. */
	@Getter
	@RequiredArgsConstructor
	static class Found
	{
		private final HeadFaces.Ranges ranges;
		private final HeadFit fit;
		/** The standing positions of the head's points, by axis and point of the model. */
		private final float[][] rest;
		/** The standing positions of the upper body's face corners, by axis. */
		private final float[][] body;
		// Those faces and their colours then.
		private final int[] bodyFaces;
		private final int[][] bodyColours;
		// The model's third face colours, a list that all its copies share.
		private final int[] colours;
		// The original colours of the faces hidden since the last start, and the hidden mark for all others.
		private int[] shown;
		// The last hidden face, or -1 for none, and all that should be.
		private int hidden = -1;
		private final BitSet hiding = new BitSet();
		// The model's corner lists.
		private int[][] corners;
		// The original corners while hidden faces are flat, else null.
		private int[][] round;
		// Changed corners and light in order: the model's list, and in pairs the place in it and the value before.
		private int[][] changedLists = new int[64][];
		private int[] changedFrom = new int[2 * changedLists.length];
		private int changes;

		/** Hides a face and remembers its colour. Other plugins can hide faces in the same list. */
		void hide(int face)
		{
			hiding.set(face);
			if (colours[face] != Meshes.HIDDEN)
			{
				shown[face] = colours[face];
				colours[face] = Meshes.HIDDEN;
			}
			hidden = shown[face] == Meshes.HIDDEN ? hidden : face;
		}

		/**
		 * The point of this frame's model at one of the upper body's corners, or -1 if unknown. Held items and headgear
		 * can move its face to another place in the model: where it and most others have the same colours.
		 */
		int bodyPoint(Model model, int corner)
		{
			int entry = corner / bodyColours.length;
			int[][] now = Meshes.colours(model);
			int best = -1;
			int least = bodyFaces.length;
			int farthest = Math.max(ranges.getFaceCount(), bodyFaces[entry]);
			for (int i = 0; i < 2 * farthest && least > 0; i++)
			{
				// The nearest places first, each only until too many faces differ.
				int moved = i % 2 == 0 ? i / 2 : -(i / 2 + 1);
				int different = isSame(now, entry, moved) ? 0 : least;
				for (int other = 0; other < bodyFaces.length && different < least; other++)
				{
					different += isSame(now, other, moved) ? 0 : 1;
				}
				if (different < least)
				{
					least = different;
					best = bodyFaces[entry] + moved;
				}
			}
			return best == -1 ? -1 : Meshes.corners(model)[corner % bodyColours.length][best];
		}

		/** Whether one of the upper body's faces has its colours this many places further on in the model. */
		private boolean isSame(int[][] now, int entry, int moved)
		{
			int face = bodyFaces[entry] + moved;
			boolean same = face >= 0 && face < ranges.getFaceCount() && !ranges.contains(face);
			for (int list = 0; list < now.length && same; list++)
			{
				same = now[list][face] == bodyColours[list][entry];
			}
			return same;
		}

		/** Hides the same faces as before restore. */
		void hideAgain()
		{
			for (int face = hiding.nextSetBit(0); face != -1; face = hiding.nextSetBit(face + 1))
			{
				hide(face);
			}
		}

		/** Undoes everything, to choose anew what to hide. */
		void start()
		{
			restore();
			hiding.clear();
			shown = shown == null ? new int[colours.length] : shown;
			Arrays.fill(shown, Meshes.HIDDEN);
		}

		/** Whether this is what's known about a model. */
		boolean isOf(Model model)
		{
			return model.getFaceColors3() == colours;
		}

		/** Whether the head is still hidden, as other plugins can undo it. */
		boolean isHidden()
		{
			return hidden != -1 && colours[hidden] == Meshes.HIDDEN;
		}

		/** Gives a face other corners. Needs this frame's corner lists, see follow. */
		void turn(int face, int a, int b, int c)
		{
			change(corners[0], face, a);
			change(corners[1], face, b);
			change(corners[2], face, c);
		}

		/** Changes a value in one of the model's lists until restore. */
		private void change(int[] list, int index, int value)
		{
			if (list[index] == value)
			{
				return;
			}
			if (changes == changedLists.length)
			{
				changedLists = Arrays.copyOf(changedLists, 2 * changes);
				changedFrom = Arrays.copyOf(changedFrom, 4 * changes);
			}
			changedLists[changes] = list;
			changedFrom[2 * changes] = index;
			changedFrom[2 * changes + 1] = list[index];
			changes++;
			list[index] = value;
		}

		/** Takes this frame's corner lists, which all of the model's copies share. */
		void follow(Model model)
		{
			corners = Meshes.corners(model);
		}

		/** Makes hidden faces so flat that other plugins skip them, until unflatten. */
		void flatten()
		{
			if (round == null && corners != null)
			{
				round = Meshes.copy(corners);
				hiding.stream().forEach(face -> corners[2][face] = corners[1][face] = corners[0][face]);
			}
		}

		void unflatten()
		{
			if (round != null)
			{
				Meshes.copy(round, corners, 0, colours.length);
				round = null;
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
			int[][] shades = Meshes.colours(model);
			int[][] facing = Meshes.facing(model);
			for (int[] corner : corners)
			{
				change(shades[corner[1]], corner[0], corner[2]);
				for (int axis = 0; axis < facing.length && facing[0] != null && corner.length > 3; axis++)
				{
					change(facing[axis], corner[3], corner[4 + axis]);
				}
			}
		}

		/** The third colour of a face before it was hidden. */
		int original(int face)
		{
			return colours[face] == Meshes.HIDDEN && shown != null ? shown[face] : colours[face];
		}

		/** Undoes all hiding, turning and lighting done here. */
		void restore()
		{
			unflatten();
			// The last first, as a value can have changed twice.
			while (changes > 0)
			{
				changes--;
				changedLists[changes][changedFrom[2 * changes]] = changedFrom[2 * changes + 1];
				changedLists[changes] = null;
			}
			// Also if nothing is hidden, as another plugin can have put back a list from when the head was.
			for (int face = 0; shown != null && face < colours.length; face++)
			{
				colours[face] = colours[face] == Meshes.HIDDEN ? shown[face] : colours[face];
			}
			hidden = -1;
		}
	}

	/** What the player's model is like in the standing pose. */
	@RequiredArgsConstructor
	private static class Standing
	{
		/** The positions of the head's face corners, by axis. */
		private final float[][] head;
		/** The same for the upper body, and its faces with their colours. */
		private final float[][] body;
		private final int[] faces;
		private final int[][] colours;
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
	private final Map<List<Integer>, Standing> standing = new Recent<>(6);

	// This frame's model. It's shared by the game, so only valid until another is asked for.
	@Getter
	private Model model;
	private Found found;

	/**
	 * Finds the player's own head in the model for the frame about to be drawn. Headgear stays on, to be hidden with
	 * it, as interfaces and other plugins use the same model after the scene.
	 *
	 * @return null if there's no head to follow (yet)
	 */
	@Nullable
	Found dress(Player player, PlayerComposition composition)
	{
		if (worn(composition, KitType.HAIR) == 0
			|| headBuilder.hatFaces(headgear(composition), composition.getGender() == 1) == 0)
		{
			// An empty hair slot needs the stand-in, and headgear that isn't loaded can't be hidden. Without headgear
			// the number in the head slot keeps the model from being shared with other players.
			return dressBare(player, composition);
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
		found = ask(player);
		if (model != null && found == null && failedTick != client.getTickCount())
		{
			found = find(player, composition);
		}
		return found;
	}

	/** The same with headgear taken off, for as long as the frame is drawn. */
	@Nullable
	private Found dressBare(Player player, PlayerComposition composition)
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
			Found seen = ask(player);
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
		int left = key(composition, BARE_SLOTS).hashCode();
		boolean anew = left != bare || found == null || unknown && differs;
		if (left != bare)
		{
			right.clear();
		}
		bare = left;
		tell(composition, anew);
		found = ask(player);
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

	/** Asks for this frame's model. Returns what's known about it, or null. */
	@Nullable
	private Found ask(Player player)
	{
		model = player.getModel();
		return model == null ? null : known.get(model.getFaceColors3());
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
		PlayerComposition composition = composition(client);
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
		List<Integer> key = key(composition, BARE_SLOTS);
		Standing places = standing.get(key);
		if (places == null || places.head[0].length != corners.length)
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
			if (places == null || places.head[0].length != corners.length || model == null)
			{
				failedTick = client.getTickCount();
				return null;
			}
			standing.put(key, places);
		}

		// The head's corners are in the same order in both models.
		float[][] rest = new float[3][model.getVerticesCount()];
		for (int i = 0; i < corners.length; i++)
		{
			Meshes.put(rest, corners[i], places.head, i);
		}
		// Without the neck, which bends with the body.
		HeadFit fit = HeadFit.of(Arrays.stream(corners).distinct().filter(point -> rest[1][point] < NECK_TOP).toArray(), rest);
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
		Found found = new Found(ranges, fit, rest, places.body, places.faces, places.colours, model.getFaceColors3());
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
	private Standing stand(Player player, PlayerComposition composition)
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
			int[] faces = bodyFaces(ranges, headBuilder.hatFaces(headgear(composition), composition.getGender() == 1));
			int[][] corners = Meshes.corners(model);
			int[] body = Arrays.stream(faces).flatMap(face -> Meshes.points(corners, face)).toArray();
			return new Standing(places(head), places(body), faces, Meshes.some(Meshes.colours(model), faces));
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

	/** What the player looks like, or null if they aren't there. */
	@Nullable
	static PlayerComposition composition(Client client)
	{
		Player player = client.getLocalPlayer();
		return player == null ? null : player.getPlayerComposition();
	}

	/** Whether the player wears headgear that hides their hair, which leaves the hair slot empty. */
	static boolean hidesHair(PlayerComposition composition)
	{
		return headgear(composition) != 0 && worn(composition, KitType.HAIR) == 0;
	}

	/** Whether the player's headgear always stays as the game shows it. */
	static boolean isLeftAlone(PlayerComposition composition)
	{
		return LEFT_ALONE.contains(headgear(composition) - PlayerComposition.ITEM_OFFSET);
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
		for (KitType slot : SLOTS)
		{
			hash = hash * 31 + hash(composition.getColorTextureOverride(slot));
		}
		return hash;
	}

	/** A hash of a slot's replaced colours. */
	static int hash(@Nullable ColorTextureOverride override)
	{
		return override == null ? 0 : Arrays.hashCode(override.getColorToReplaceWith()) + Arrays.hashCode(override.getTextureToReplaceWith());
	}

	/** The smooth body faces that hair can reach, without the head and the hat, which comes first. */
	private int[] bodyFaces(HeadFaces.Ranges ranges, int hat)
	{
		int[] shown = model.getFaceColors3();
		int[][] corners = Meshes.corners(model);
		float[] y = model.getVerticesY();
		// Only smooth faces share their light.
		return IntStream.range(hat, model.getFaceCount()).filter(face -> shown[face] >= 0 && !ranges.contains(face)
			&& Meshes.least(y, corners, face) < LOWEST_HAIR).toArray();
	}

	/** The positions of points of the model, by axis. */
	private float[][] places(int[] points)
	{
		return Meshes.places(Meshes.places(model), points);
	}

	/**
	 * A key for the player's body type, colours and what's in some slots. The standing pose of the head depends on all but
	 * the headgear.
	 */
	static List<Integer> key(PlayerComposition composition, KitType[] slots)
	{
		List<Integer> key = new ArrayList<>();
		key.add(composition.getGender());
		key.add(Arrays.hashCode(composition.getColors()));
		for (KitType slot : slots)
		{
			key.add(composition.getEquipmentIds()[slot.getIndex()]);
			key.add(hash(composition.getColorTextureOverride(slot)));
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
