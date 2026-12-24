package com.makeoverapprentice;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import net.runelite.api.gameval.NpcID;

/**
 * Heads made for body type A, mostly men. Pieces are indexes into the NPC's model list, picked from
 * the cache by their head bones. Hats with hair modelled underneath are left out, and so are glasses. The jaw and beard
 * are too, as those come from Beard.
 */
@Getter
@RequiredArgsConstructor
public enum BodyTypeAHead implements Head
{
	NONE("Your own", -1, new int[0]),
	// Father Aereck
	FATHER_AERECK("Balding", NpcID.FATHER_AERECK, new int[]{0}),
	// Worker (Port Roberts, man)
	PORT_ROBERTS_WORKER_M("Eyepatch", NpcID.PORT_ROBERTS_WORKER_M1, new int[]{0}),
	// Auburn citizen (man 1)
	AUBURN_CITIZEN_M_1("Feathered bob", NpcID.AUBURN_CITIZEN_NORMAL_M_1, new int[]{2}),
	// Kastori citizen (man 2)
	KASTORI_CITIZEN_M_2("Fern crown", NpcID.KASTORI_CITIZEN_NORMAL_M_3, new int[]{4}),
	// Kastori citizen (man 1)
	KASTORI_CITIZEN_M_1("Green feather", NpcID.KASTORI_CITIZEN_NORMAL_M_1, new int[]{2}),
	// Auburn citizen (man 3)
	AUBURN_CITIZEN_M_3("Leaf crown", NpcID.AUBURN_CITIZEN_NORMAL_M_3, new int[]{4}),
	// Auburn bartender
	AUBURN_BARTENDER("Long braids", NpcID.AUBURN_BARTENDER, new int[]{0}),
	// Theodore Paxton
	THEODORE_PAXTON("Long fringe", NpcID.TRR_THEODORE_PAXTON_VIS, new int[]{0}),
	// Tal Teklan shopkeeper
	TAL_TEKLAN_SHOPKEEPER("Plumed bob", NpcID.TAL_TEKLAN_GENERAL_STORE, new int[]{0}),
	// Prince Itzla Arkan
	PRINCE_ITZLA_ARKAN("Scarred sweep", NpcID.VMQ4_ITZLA_PRISONER_CS, new int[]{3}),
	// Record Keeper
	RECORD_KEEPER("Scholar", NpcID.TFA_RECORD_KEEPER, new int[]{0}),
	// General Montoya
	GENERAL_MONTOYA("Shaggy", NpcID.GENERAL_MONTOYA, new int[]{0}),
	// Auburn citizen (man 2)
	AUBURN_CITIZEN_M_2("Short quiff", NpcID.AUBURN_CITIZEN_NORMAL_M_2, new int[]{5}),
	// Antos
	ANTOS("Short swept", NpcID.SOC_ANTOS, new int[]{0}),
	// Hairdresser
	HAIRDRESSER("Short tail", NpcID.HAIRDRESSER, new int[]{0, 7}),
	// Angus
	ANGUS("Spiky", NpcID.WYRMSCRAIG_VILLAGER_2, new int[]{0}),
	// Captain Campbell
	CAPTAIN_CAMPBELL("Wild", NpcID.PORT_ROBERTS_CAMPBELL, new int[]{1});

	private final String name;
	private final int npcId;
	private final int[] pieces;

	/** How it's shown in the settings. */
	@Override
	public String toString()
	{
		return IconText.of("hair_a", this, name);
	}
}
