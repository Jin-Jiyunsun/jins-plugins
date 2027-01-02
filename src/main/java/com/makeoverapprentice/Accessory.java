package com.makeoverapprentice;

/** Something worn on the face that comes from an NPC, with -1 where there's none. */
interface Accessory
{
	int getNpcId();

	/** Which of the NPC's models it is. */
	int getPiece();

	/** Which of the NPC's models in dialogue it is. */
	int getChatPiece();
}
