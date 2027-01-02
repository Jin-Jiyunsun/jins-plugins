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
public enum Beard implements Accessory
{
	OWN("Your own", -1, -1, -1),
	NONE("None", -1, -1, -1),
	// Gunthor the Brave's
	BEADED("Beaded", NpcID.GUNTHOR_THE_BRAVE, 8, 1),
	// Antos's
	CHIN_TUFT("Chin tuft", NpcID.SOC_ANTOS, 1, 1),
	// Captain Campbell's
	BUSHY("Full beard", NpcID.PORT_ROBERTS_CAMPBELL, 2, 3),
	// Angus's
	HANDLEBAR("Handlebar", NpcID.WYRMSCRAIG_VILLAGER_2, 1, 1),
	// Redbeard Frank's
	PIRATE("Jagged", NpcID.REDBEARD_FRANK, 3, 1),
	// Curator Herminius's
	LONG_POINTED("Long pointed", NpcID.FORTIS_MUSEUM_CURATOR, 7, 1),
	// Cormac's
	LONG_TIED("Long tied", NpcID.CORMAC, 1, 1),
	// Baldwin's
	MOUSTACHE("Moustache", NpcID.WYRMSCRAIG_NOBLE_2, 1, 1),
	// General Montoya's
	MUTTON_CHOPS("Mutton chops", NpcID.GENERAL_MONTOYA, 6, 1),
	// Elite Dark Mage's
	RAGGED("Ragged", NpcID.ELITE_DARK_MAGE_1, 8, 1),
	// Culinaromancer's
	TASSEL("Tassel", NpcID.HUNDRED_CULINAROMANCER_BASE, 3, 3),
	// Wise Old Man's
	TIERED("Tiered", NpcID.WISE_OLD_MAN, 2, 1),
	// Worker's (Port Roberts, man)
	TRIMMED("Trimmed", NpcID.PORT_ROBERTS_WORKER_M1, 1, 1),
	// Oisin's
	BRAIDED("Twin braids", NpcID.WYRMSCRAIG_SMITH, 1, 1),
	// Odd Old Man's
	VERY_LONG("Very long", NpcID.RAG_ODD_OLD_MAN_VIS, 1, 0),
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
