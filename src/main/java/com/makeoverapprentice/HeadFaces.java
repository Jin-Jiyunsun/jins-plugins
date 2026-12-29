package com.makeoverapprentice;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import javax.annotation.Nullable;
import lombok.RequiredArgsConstructor;
import lombok.Value;
import net.runelite.api.Model;
import net.runelite.api.Player;
import net.runelite.api.PlayerComposition;
import net.runelite.api.kit.KitType;

/**
 * Finds the player's own hair and jaw in their model. The game adds hair, hands, feet and jaw last, so the head is
 * found by counting faces back from the end.
 */
final class HeadFaces
{
	private static final KitType[] LAST_SLOTS = {KitType.HAIR, KitType.HANDS, KitType.BOOTS, KitType.JAW};

	/** Face ranges [start, end) of the hair and jaw in the player's model. */
	@Value
	static class Ranges
	{
		int faceCount;
		int hairStart;
		int hairEnd;
		int jawStart;
		int jawEnd;

		boolean contains(int face)
		{
			return face >= hairStart && face < hairEnd || face >= jawStart && face < jawEnd;
		}

		/** The vertices at these faces' corners, three per face, in order. */
		int[] corners(Model model)
		{
			int[][] corners = Meshes.corners(model);
			return IntStream.range(0, faceCount).filter(this::contains).flatMap(face -> Meshes.points(corners, face)).toArray();
		}

		/** The hue and saturation of these faces. */
		private int[] colours(int[] lit)
		{
			return IntStream.range(0, faceCount).filter(this::contains).map(face -> lit[face] >> 7).toArray();
		}
	}

	/** Face counts of the hair, the hands and feet, the jaw and what's after it, and the head's colours. */
	@RequiredArgsConstructor
	private static class Sizes
	{
		private final int hair;
		private final int between;
		private final int jaw;
		private final int after;
		private final int[] colours;
	}

	// By body type, colours and what's in those slots.
	private final Map<List<Integer>, Sizes> known = new Recent<>(16);

	/** Where the head is in the player's model, or null if its sizes aren't known yet. */
	@Nullable
	Ranges known(PlayerComposition composition, Model model)
	{
		Sizes sizes = known.get(key(composition));
		int count = model.getFaceCount();
		if (sizes == null || count < sizes.hair + sizes.between + sizes.jaw + sizes.after)
		{
			return null;
		}
		int jawEnd = count - sizes.after;
		int jawStart = jawEnd - sizes.jaw;
		int hairEnd = jawStart - sizes.between;
		Ranges ranges = new Ranges(count, hairEnd - sizes.hair, hairEnd, jawStart, jawEnd);
		return Arrays.equals(sizes.colours, ranges.colours(model.getFaceColors1())) ? ranges : null;
	}

	/**
	 * Finds the sizes by having the game make the model with some slots emptied, which drops its stored one. Must run
	 * on the client thread. Returns null if there's no head.
	 *
	 * @param beard the most faces of the jaw slot that are the jaw, as team icons go there too
	 */
	@Nullable
	Ranges search(Player player, PlayerComposition composition, int beard)
	{
		Model model = player.getModel();
		if (model == null)
		{
			return null;
		}
		int count = model.getFaceCount();
		int[] lit = model.getFaceColors1();
		int hair = count - countWithout(player, composition, KitType.HAIR);
		int between = count - countWithout(player, composition, KitType.HANDS, KitType.BOOTS);
		int all = count - countWithout(player, composition, KitType.JAW);
		int hairStart = count - all - between - hair;
		// Before the start if a model wasn't there.
		if (hair <= 0 || between < 0 || all < 0 || hairStart < 0)
		{
			return null;
		}
		int jaw = Math.min(beard, all);
		Ranges ranges = new Ranges(count, hairStart, hairStart + hair, count - all, count - all + jaw);
		known.put(key(composition), new Sizes(hair, between, jaw, all - jaw, ranges.colours(lit)));
		return ranges;
	}

	private static List<Integer> key(PlayerComposition composition)
	{
		List<Integer> key = new ArrayList<>();
		key.add(composition.getGender());
		key.add(Arrays.hashCode(composition.getColors()));
		for (KitType slot : LAST_SLOTS)
		{
			key.add(composition.getEquipmentIds()[slot.getIndex()]);
			key.add(PlayerBody.hash(composition.getColorTextureOverride(slot)));
		}
		return key;
	}

	/** The number of faces of the player's model with these slots emptied, or -1 if there's no model. */
	private static int countWithout(Player player, PlayerComposition composition, KitType... slots)
	{
		int[] ids = composition.getEquipmentIds();
		int[] kept = ids.clone();
		for (KitType slot : slots)
		{
			ids[slot.getIndex()] = 0;
		}
		composition.setHash();
		Model model = player.getModel();
		int count = model == null ? -1 : model.getFaceCount();
		System.arraycopy(kept, 0, ids, 0, kept.length);
		composition.setHash();
		return count;
	}
}
