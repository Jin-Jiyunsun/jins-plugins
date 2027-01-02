package com.makeoverapprentice;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import net.runelite.api.gameval.NpcID;

/**
 * Earrings for any head: the NPC's model piece and chathead model they're part of (-1 for none), and the colours of
 * only the earring's faces. Single ones are on the right.
 */
@Getter
@RequiredArgsConstructor
public enum Earring implements Accessory
{
	NONE("None", -1, -1, -1, new short[0], false, false, 1),
	// Adventurer Ada's
	STUD("Stud", NpcID.SAILING_CREW_GENERIC_2_WORLD, 0, -1, new short[]{8125}, false, false, 1),
	// Eleanor's, a pair
	GEM("Gem", NpcID.PORT_ROBERTS_GEM_TRADER, 0, 0, new short[]{23853}, true, true, 1),
	// Aris's, a pair
	LOOP("Loop", NpcID.ARIS, 1, 1, new short[]{8002}, true, true, 0.75f),
	// Gwyna's
	FISH("Fish", NpcID.SAILING_BT_TRIAL_MASTER_3_1OP, 0, 0, new short[]{-28476, -28460, -28452, -28018, -28010, -27766}, false, true, 1);

	private final String name;
	private final int npcId;
	private final int piece;
	private final int chatPiece;
	private final short[] colours;
	private final boolean pair;
	/** Whether it hangs from the earlobe. */
	private final boolean hanging;
	/** The size of a hanging one, relative to its model. */
	private final float size;

	/** The name shown in the settings. */
	@Override
	public String toString()
	{
		return IconText.of("earring", this, name);
	}
}
