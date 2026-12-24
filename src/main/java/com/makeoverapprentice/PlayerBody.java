package com.makeoverapprentice;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntPredicate;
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
 * The player's own model, as the game makes it from what they have on, and where their own head is in it. For a chosen
 * head their headgear comes off for each frame that's drawn and goes back on right after, so other plugins never find it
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

	/** One of the game's models of the player, and their own head in it. */
	@Getter
	@RequiredArgsConstructor
	static class Found
	{
		private final HeadFaces.Ranges ranges;
		private final HeadFit fit;
		/** How far out and how high the points of their own head are while standing, by point of the model. */
		private final float[] restX;
		private final float[] restY;
		/** The lowest of them. */
		private final float bottom;
		// The colours its faces are drawn in, which all copies of the model share.
		private final int[] colours;
		// What those were before some were hidden, or null if none are.
		private int[] shown;

		/** Remembers how it was, for faces to be hidden in it. */
		void change()
		{
			shown = shown == null ? colours.clone() : shown;
		}

		private void restore()
		{
			if (shown != null)
			{
				System.arraycopy(shown, 0, colours, 0, shown.length);
				shown = null;
			}
		}
	}

	private final Client client;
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
	// Where the corners of their own head are in the standing pose, by axis and by what they have on.
	private final Map<List<Integer>, float[][]> standing = new Recent<>(6);

	// This frame's model, which is the game's shared one, so only good until any other is asked for.
	@Getter
	private Model model;
	private Found found;

	@Inject
	PlayerBody(Client client)
	{
		this.client = client;
	}

	/**
	 * Gets the player ready for the frame that's about to be drawn, and finds their own head in the model for it.
	 *
	 * @param takeOff whether to take their headgear off, as a chosen head comes with it
	 * @return null if there's no head to follow, or not yet
	 */
	@Nullable
	Found dress(Player player, PlayerComposition composition, boolean takeOff)
	{
		putGearBack();
		int now = hash(composition);
		int playing = player.getAnimation();
		boolean same = now == look && playing == animation;
		if (same && found == null && failedTick == client.getTickCount())
		{
			if (takeOff)
			{
				takeOff(composition);
			}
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
				if (takeOff)
				{
					takeOff(composition);
				}
				found = seen == null ? found : seen;
				return seen;
			}
			unknown = true;
		}
		boolean another = now != look;
		look = now;
		animation = playing;
		boolean anew = false;
		boolean differs = false;
		if (takeOff)
		{
			takeOff(composition);
			differs = shows(realLook[KitType.HEAD.getIndex()])
				|| realLook[KitType.HAIR.getIndex()] != changedLook[KitType.HAIR.getIndex()];
			int left = bareHash(composition);
			anew = left != bare || found == null || unknown && differs;
			if (left != bare)
			{
				right.clear();
			}
			bare = left;
			tell(composition, anew);
		}
		else if (another)
		{
			forget();
		}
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
			found = find(player, composition, takeOff);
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
	private Found find(Player player, PlayerComposition composition, boolean takenOff)
	{
		HeadFaces.Ranges ranges = locate(player, composition);
		int[] corners = ranges == null ? null : ranges.corners(model);
		if (corners == null)
		{
			failedTick = client.getTickCount();
			return null;
		}
		List<Integer> key = standingKey(composition, takenOff);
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
		float bottom = -Float.MAX_VALUE;
		for (int i = 0; i < corners.length; i++)
		{
			restX[corners[i]] = places[0][i];
			restY[corners[i]] = places[1][i];
			restZ[corners[i]] = places[2][i];
			bottom = Math.max(bottom, places[1][i]);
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
		Found found = new Found(ranges, fit, restX, restY, bottom, model.getFaceColors3());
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
			ranges = faces.search(player, composition);
			// That had the game drop it.
			model = player.getModel();
		}
		return ranges == null || ranges.getHairEnd() == ranges.getHairStart()
			|| model == null || model.getFaceCount() != ranges.getFaceCount() ? null : ranges;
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

	/** Takes where the corners of the player's own head are in the standing pose, by briefly putting them in it. */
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
			int[] corners = ranges.corners(model);
			float[][] axes = {model.getVerticesX(), model.getVerticesY(), model.getVerticesZ()};
			float[][] places = new float[axes.length][corners.length];
			for (int axis = 0; axis < axes.length; axis++)
			{
				for (int i = 0; i < corners.length; i++)
				{
					places[axis][i] = axes[axis][corners[i]];
				}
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

	/** What the standing pose of the player's own head depends on. */
	private static List<Integer> standingKey(PlayerComposition composition, boolean takenOff)
	{
		List<Integer> key = new ArrayList<>();
		key.add(composition.getGender());
		for (KitType slot : KitType.values())
		{
			boolean none = takenOff && slot == KitType.HEAD;
			key.add(none ? 0 : composition.getEquipmentIds()[slot.getIndex()]);
			key.add(none ? 0 : hash(composition.getColorTextureOverride(slot)));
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
