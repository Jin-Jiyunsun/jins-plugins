package com.makeoverapprentice;

import java.util.Set;
import javax.annotation.Nullable;
import lombok.Value;
import net.runelite.api.PlayerComposition;
import net.runelite.api.gameval.ItemID;

/** The player's own headgear, or cat ears, over the head's hair. */
@Value
class Hat
{
	// These have the two colours that replace the plain ones' black and white.
	private static final int CAT_EARS = PlayerComposition.ITEM_OFFSET + ItemID.OSB7_REWARD_HELLCAT_EARS;
	private static final short[] BLACK_AND_WHITE = {0, 121};
	// Cat ears would only just stick out of these.
	private static final Set<Integer> FLOWER_CROWNS = Set.of(ItemID.PRIDE22_FLOWER_CROWN, ItemID.PRIDE22_FLOWER_CROWN_BISEXUAL,
		ItemID.PRIDE22_FLOWER_CROWN_ASEXUAL, ItemID.PRIDE22_FLOWER_CROWN_TRANSGENDER, ItemID.PRIDE22_FLOWER_CROWN_PANSEXUAL,
		ItemID.PRIDE22_FLOWER_CROWN_NONBINARY, ItemID.PRIDE22_FLOWER_CROWN_GENDERQUEER, ItemID.PRIDE22_FLOWER_CROWN_LESBIAN,
		ItemID.PRIDE22_FLOWER_CROWN_GAY);
	// How much lighter the inside is than the hair's second shade, to stand out from the main colour.
	private static final int LIGHTER = 8;
	private static final int LIGHTNESS = 127;

	int equipmentId;
	/** Colours in place of the item's own, or null. */
	@Nullable
	short[] colours;

	boolean isFlowerCrown()
	{
		return FLOWER_CROWNS.contains(equipmentId - PlayerComposition.ITEM_OFFSET);
	}

	/** Cat ears in the hair's main colour, with its shade a bit lighter inside, or in the plain ones' colours if it's -1. */
	static Hat catEars(int hair)
	{
		int inside = Math.min(LIGHTNESS, (hair & LIGHTNESS) + LIGHTER);
		return new Hat(CAT_EARS, hair == -1 ? BLACK_AND_WHITE : new short[]{(short) (hair >>> 16), (short) (hair & ~LIGHTNESS | inside)});
	}
}
