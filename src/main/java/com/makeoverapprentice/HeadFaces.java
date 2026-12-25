package com.makeoverapprentice;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import lombok.RequiredArgsConstructor;
import lombok.Value;
import net.runelite.api.Model;
import net.runelite.api.Player;
import net.runelite.api.PlayerComposition;
import net.runelite.api.kit.KitType;

/**
 * Finds which faces of the player's model are their own hair and jaw. The game puts a model together slot by slot, with
 * the hair, hands, feet and jaw last, so once it's known how many faces those have it only takes counting back from the
 * end. That's found out by having it make the model with and without hair and jaw and seeing which faces go missing.
 */
final class HeadFaces
{
	private static final KitType[] LAST_SLOTS = {KitType.HAIR, KitType.HANDS, KitType.BOOTS, KitType.JAW};

	/** Face ranges [start, end) of the hair and the jaw in the player's model. Only a team icon can come after those. */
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

		private int size()
		{
			return hairEnd - hairStart + jawEnd - jawStart;
		}

		/** The vertices at these faces' corners, three per face, in the model's order. */
		int[] corners(Model model)
		{
			int[] a = model.getFaceIndices1();
			int[] b = model.getFaceIndices2();
			int[] c = model.getFaceIndices3();
			int[] corners = new int[3 * size()];
			int next = 0;
			for (int face = 0; face < faceCount; face++)
			{
				if (contains(face))
				{
					corners[next++] = a[face];
					corners[next++] = b[face];
					corners[next++] = c[face];
				}
			}
			return corners;
		}

		/** The colours of these faces, whatever their shades, out of those of all. */
		private int[] colours(int[] lit)
		{
			int[] colours = new int[size()];
			int next = 0;
			for (int face = 0; face < faceCount; face++)
			{
				if (contains(face))
				{
					colours[next++] = lit[face] >> 7;
				}
			}
			return colours;
		}
	}

	/** How many faces the hair, the hands and feet, the jaw and what's after it have, and which colours those of the head are in. */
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

	/** Where the head is in the player's model, or null if that's to be found out first. */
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
	 * Finds that out. The game drops its model for the player along the way. Must run on the client thread. Returns null
	 * if the head can't be told apart.
	 *
	 * @param beard how many faces of what's in the jaw's place are the jaw at most, as team icons go there too
	 */
	@Nullable
	Ranges search(Player player, PlayerComposition composition, int beard)
	{
		int[] ids = composition.getEquipmentIds();
		Model model = player.getModel();
		int[] with = faceKeys(model);
		int[] lit = model == null ? null : model.getFaceColors1();
		int[] noHair = withSlotEmptied(player, composition, ids, KitType.HAIR.getIndex());
		int[] noJaw = withSlotEmptied(player, composition, ids, KitType.JAW.getIndex());
		if (with == null || noHair == null || noJaw == null)
		{
			return null;
		}

		int hair = with.length - noHair.length;
		int all = with.length - noJaw.length;
		if (hair <= 0 || all < 0)
		{
			return null;
		}
		int jaw = Math.min(beard, all);
		int hairStart = bestBlock(with, noHair);
		int between = noJaw.length - hairStart - hair;
		if (between < 0)
		{
			return null;
		}
		Ranges ranges = new Ranges(with.length, hairStart, hairStart + hair, noJaw.length, noJaw.length + jaw);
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

	private static int[] withSlotEmptied(Player player, PlayerComposition composition, int[] ids, int slot)
	{
		int kept = ids[slot];
		ids[slot] = 0;
		composition.setHash();
		int[] keys = faceKeys(player.getModel());
		ids[slot] = kept;
		composition.setHash();
		return keys;
	}

	/**
	 * Where a block of faces was cut out of {@code with} to give {@code without}. Faces near the cut
	 * can shade differently once it's gone, so this takes the spot where the fewest others disagree.
	 */
	private static int bestBlock(int[] with, int[] without)
	{
		int n = without.length;
		int cut = with.length - n;
		// before[x]: faces disagreeing in front of a block at x; after[x]: behind it.
		int[] before = new int[n + 1];
		for (int i = 0; i < n; i++)
		{
			before[i + 1] = before[i] + (with[i] != without[i] ? 1 : 0);
		}
		int[] after = new int[n + 1];
		for (int i = n - 1; i >= 0; i--)
		{
			after[i] = after[i + 1] + (with[i + cut] != without[i] ? 1 : 0);
		}
		int best = 0;
		for (int x = 1; x <= n; x++)
		{
			if (before[x] + after[x] < before[best] + after[best])
			{
				best = x;
			}
		}
		return best;
	}

	/** Each face's own colour, unlit if the model still has them, else lit. */
	private static int[] faceKeys(@Nullable Model model)
	{
		if (model == null)
		{
			return null;
		}
		int count = model.getFaceCount();
		int[] keys = new int[count];
		short[] unlit = model.getUnlitFaceColors();
		int[] lit = model.getFaceColors1();
		for (int i = 0; i < count; i++)
		{
			keys[i] = unlit != null ? unlit[i] : lit[i];
		}
		return keys;
	}
}
