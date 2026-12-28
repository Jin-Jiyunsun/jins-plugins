package com.makeoverapprentice;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import net.runelite.api.gameval.NpcID;

/**
 * Beards for body type A heads, and the player's own: the NPC with it, its model piece and its chathead model. In the
 * world the jaw is part of the piece.
 */
@Getter
@RequiredArgsConstructor
public enum Beard
{
	OWN("Your own", -1, -1, -1),
	NONE("None", -1, -1, -1),
	// Antos's
	CHIN_TUFT("Chin tuft", NpcID.SOC_ANTOS, 1, 1),
	// Captain Campbell's
	BUSHY("Full beard", NpcID.PORT_ROBERTS_CAMPBELL, 2, 3),
	// Angus's
	HANDLEBAR("Handlebar", NpcID.WYRMSCRAIG_VILLAGER_2, 1, 1),
	// Redbeard Frank's
	PIRATE("Jagged", NpcID.REDBEARD_FRANK, 3, 1),
	// Cormac's
	LONG_TIED("Long tied", NpcID.CORMAC, 1, 1),
	// Baldwin's
	MOUSTACHE("Moustache", NpcID.WYRMSCRAIG_NOBLE_2, 1, 1),
	// General Montoya's
	MUTTON_CHOPS("Mutton chops", NpcID.GENERAL_MONTOYA, 6, 1),
	// Worker's (Port Roberts, man)
	TRIMMED("Trimmed", NpcID.PORT_ROBERTS_WORKER_M1, 1, 1),
	// Oisin's
	BRAIDED("Twin braids", NpcID.WYRMSCRAIG_SMITH, 1, 1),
	// Record Keeper's
	WINDSWEPT("Windswept", NpcID.TFA_RECORD_KEEPER, 2, 2);

	private final String name;
	private final int npcId;
	private final int piece;
	private final int chatPiece;

	/** The name shown in the settings. */
	@Override
	public String toString()
	{
		return IconText.of("beard", this, name);
	}
}
