package com.capephysics;

import net.runelite.api.Model;
import net.runelite.api.Player;
import net.runelite.api.PlayerComposition;
import net.runelite.api.kit.KitType;

/**
 * Finds which faces of the player's model are their worn cape, by building the model
 * with and without the cape and seeing which faces go missing.
 */
final class CapeFaces
{
	private CapeFaces()
	{
	}

	/** Must run on the client thread. Returns {faceCount, start, end}, or null if there's no cape to find. */
	static int[] find(Player player)
	{
		PlayerComposition composition = player.getPlayerComposition();
		if (composition == null)
		{
			return null;
		}
		int[] ids = composition.getEquipmentIds();
		int slot = KitType.CAPE.getIndex();
		int kept = ids[slot];
		if (kept == 0)
		{
			return null;
		}

		int[] with = faceKeys(player.getModel());
		ids[slot] = 0;
		composition.setHash();
		int[] without = faceKeys(player.getModel());
		ids[slot] = kept;
		composition.setHash();
		if (with == null || without == null || with.length <= without.length)
		{
			return null;
		}
		int start = bestBlock(with, without);
		return new int[]{with.length, start, start + with.length - without.length};
	}

	/**
	 * Where a block of faces was cut out of {@code with} to give {@code without}. Faces near the cut
	 * can shade differently once it's gone, so this takes the spot where the fewest others disagree.
	 */
	private static int bestBlock(int[] with, int[] without)
	{
		int n = without.length;
		int cut = with.length - n;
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
	private static int[] faceKeys(Model model)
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
