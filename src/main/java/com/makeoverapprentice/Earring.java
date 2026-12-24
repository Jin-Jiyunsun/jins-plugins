package com.makeoverapprentice;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import net.runelite.api.gameval.NpcID;

/**
 * Earrings that can be added to any head. They're part of their NPC's head model, so each names
 * that model piece, the chathead model with it (-1 if the NPC's chathead goes without) and the colours
 * only the earring's faces use; the rest of the piece is hidden.
 * Any head built from that model is worn without the earring, so this setting alone decides whether
 * there is one. A pair already has one on each ear; a single one is on the right and mirrored for the left.
 */
@Getter
@RequiredArgsConstructor
public enum Earring
{
	NONE("None", -1, -1, -1, new short[0], false, false, 1),
	// Gwyna's.
	FISH("Fish", NpcID.SAILING_BT_TRIAL_MASTER_3_1OP, 0, 0, new short[]{-28476, -28460, -28452, -28018, -28010, -27766}, false, true, 1),
	// Eleanor's, a pair.
	GEM("Gem", NpcID.PORT_ROBERTS_GEM_TRADER, 0, 0, new short[]{23853}, true, true, 1),
	// Aris's, a pair.
	LOOP("Loop", NpcID.ARIS, 1, 1, new short[]{8002}, true, true, 0.75f),
	// Adventurer Ada's.
	STUD("Stud", NpcID.SAILING_CREW_GENERIC_2_WORLD, 0, -1, new short[]{8125}, false, false, 1);

	private final String name;
	private final int npcId;
	private final int piece;
	private final int chatPiece;
	private final short[] colours;
	private final boolean pair;
	/** Whether it hangs from the earlobe, rather than being on the ear. */
	private final boolean hanging;
	/** How large a hanging one is, as a part of the size it's modelled in. */
	private final float size;

	/** How it's shown in the settings. */
	@Override
	public String toString()
	{
		return IconText.of("earring", this, name);
	}
}
