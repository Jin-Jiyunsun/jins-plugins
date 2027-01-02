package com.makeoverapprentice;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import net.runelite.api.gameval.NpcID;

/**
 * Glasses for any head: the NPC with them, their model piece and chathead model, the frame's colour, and how far to
 * move them down and back on each body type, in model units.
 */
@Getter
@RequiredArgsConstructor
public enum Glasses implements Accessory
{
	NONE("None", -1, -1, -1, 0, 0, 0, 0, 0),
	// Ros's, made for body type B
	ROUND("Round", NpcID.SAILING_BT_TRIAL_MASTER_2_ASSISTANT_1OP, 2, 1, 5404, -3, -5, 0, 0),
	// Reldo's, made for body type A
	SQUARE("Square", NpcID.RELDO_WITHBOOK, 7, 2, 5652, 0, 0, 3, 3),
	// The Crew Registrar's, on the right eye and made for body type B
	MONOCLE("Monocle", NpcID.SAILING_CREW_MANAGER_1OP, 5, 1, 30, -3, -5, 0, 0);

	private final String name;
	private final int npcId;
	private final int piece;
	private final int chatPiece;
	private final int frameColour;
	private final int downA;
	private final int backA;
	private final int downB;
	private final int backB;

	int getDown(boolean bodyB)
	{
		return bodyB ? downB : downA;
	}

	int getBack(boolean bodyB)
	{
		return bodyB ? backB : backA;
	}

	/** The name shown in the settings. */
	@Override
	public String toString()
	{
		return IconText.of("glasses", this, name);
	}
}
