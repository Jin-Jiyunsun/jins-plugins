package com.makeoverapprentice;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import net.runelite.api.gameval.NpcID;

/**
 * Beards that can go on any head made for body type A, and the player's own, which goes on all: the NPC who has it, and
 * which of its model pieces and chathead models it is. In the world the jaw comes with it.
 */
@Getter
@RequiredArgsConstructor
public enum Beard
{
	OWN("Your own", -1, -1, -1),
	NONE("None", -1, -1, -1),
	// Oisin's
	BRAIDED("Braided", NpcID.WYRMSCRAIG_SMITH, 1, 1),
	// Captain Campbell's
	BUSHY("Bushy", NpcID.PORT_ROBERTS_CAMPBELL, 2, 3),
	// Antos's
	CHIN_TUFT("Chin tuft", NpcID.SOC_ANTOS, 1, 1),
	// Angus's
	HANDLEBAR("Handlebar", NpcID.WYRMSCRAIG_VILLAGER_2, 1, 1),
	// General Montoya's
	MUTTON_CHOPS("Mutton chops", NpcID.GENERAL_MONTOYA, 6, 1),
	// Redbeard Frank's
	PIRATE("Pirate", NpcID.REDBEARD_FRANK, 3, 1),
	// Worker's (Port Roberts, man)
	TRIMMED("Trimmed", NpcID.PORT_ROBERTS_WORKER_M1, 1, 1),
	// Record Keeper's
	WINDSWEPT("Windswept", NpcID.TFA_RECORD_KEEPER, 2, 2);

	private final String name;
	private final int npcId;
	private final int piece;
	private final int chatPiece;

	/** How it's shown in the settings. */
	@Override
	public String toString()
	{
		return IconText.of("beard", this, name);
	}
}
