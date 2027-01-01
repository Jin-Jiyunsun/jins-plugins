package com.makeoverapprentice;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import net.runelite.api.gameval.NpcID;

/** Heads for body type A. Pieces are indexes into the NPC's model list, without hats, glasses, jaws and beards. */
@Getter
@RequiredArgsConstructor
public enum BodyTypeAHead implements Head
{
	NONE("Your own", -1, new int[0]),

	// Short and shaved

	// Father Aereck
	FATHER_AERECK("Balding", NpcID.FATHER_AERECK, new int[]{0}),
	// Record Keeper
	RECORD_KEEPER("Messy tonsure", NpcID.TFA_RECORD_KEEPER, new int[]{0}),
	// Baldwin
	BALDWIN("Slick undercut", NpcID.WYRMSCRAIG_NOBLE_2, new int[]{0}),
	// Auburn citizen (man 2)
	AUBURN_CITIZEN_M_2("Slick mohawk", NpcID.AUBURN_CITIZEN_NORMAL_M_2, new int[]{5}),
	// Antos
	ANTOS("Tied mohawk", NpcID.SOC_ANTOS, new int[]{0}),

	// Spiky and shaggy

	// Angus
	ANGUS("Spiky", NpcID.WYRMSCRAIG_VILLAGER_2, new int[]{0}),
	// Larry
	LARRY("Huge spikes", NpcID.PENG_LARRY_ZOO, new int[]{0}),
	// Franklin Caranos
	FRANKLIN_CARANOS("Jagged mane", NpcID.SWAN_FRANKLIN, new int[]{0}),
	// General Montoya
	GENERAL_MONTOYA("Shaggy", NpcID.GENERAL_MONTOYA, new int[]{0}),
	// Captain Campbell
	CAPTAIN_CAMPBELL("Wild", NpcID.PORT_ROBERTS_CAMPBELL, new int[]{1}),

	// Long

	// Worker (Port Roberts, man)
	PORT_ROBERTS_WORKER_M("Ragged mane", NpcID.PORT_ROBERTS_WORKER_M1, new int[]{0}),
	// Thaerisk
	THAERISK("Long swept", NpcID.WGS_THAERISK_CEMPHIER, new int[]{0}),
	// Varlamore citizen (rich man 5)
	VARLAMORE_CITIZEN_RICH_M_5("Long straight", NpcID.VARLAMORE_CITIZEN_RICH_M_5, new int[]{0}),
	// Theodore Paxton
	THEODORE_PAXTON("Long flowing", NpcID.TRR_THEODORE_PAXTON_VIS, new int[]{0}),

	// Tied back

	// Prince Itzla Arkan
	PRINCE_ITZLA_ARKAN("Side curls", NpcID.VMQ4_ITZLA_PRISONER_CS, new int[]{3}),
	// Varlamore citizen (rich man 2)
	VARLAMORE_CITIZEN_RICH_M_2("Low curly bun", NpcID.VARLAMORE_CITIZEN_RICH_M_2, new int[]{0}),
	// Hairdresser
	HAIRDRESSER("Low ponytail", NpcID.HAIRDRESSER, new int[]{0, 7}),
	// Duradel
	DURADEL("Slayer's tail", NpcID.SLAYER_MASTER_5_DURADEL, new int[]{0, 1}),

	// Bobs

	// Auburn bartender
	AUBURN_BARTENDER("Front braids", NpcID.AUBURN_BARTENDER, new int[]{0}),
	// Varlamore citizen (poor man 4)
	VARLAMORE_CITIZEN_POOR_M_4("Bob & spikes", NpcID.VARLAMORE_CITIZEN_POOR_M_4, new int[]{0}),
	// Builder (Cam Torum)
	CAM_TORUM_BUILDER("Bob & bun", NpcID.PMOON_BUILDER2_CHATHEAD_SPOOF, new int[]{0}),

	// Feathers and leaves

	// Tal Teklan shopkeeper
	TAL_TEKLAN_SHOPKEEPER("Plumed fringe", NpcID.TAL_TEKLAN_GENERAL_STORE, new int[]{0}),
	// Auburn citizen (man 1)
	AUBURN_CITIZEN_M_1("Feathered bob", NpcID.AUBURN_CITIZEN_NORMAL_M_1, new int[]{2}),
	// Kastori citizen (man 1)
	KASTORI_CITIZEN_M_1("Blue feathers", NpcID.KASTORI_CITIZEN_NORMAL_M_1, new int[]{2}),
	// Auburn citizen (man 3)
	AUBURN_CITIZEN_M_3("Leaf crown", NpcID.AUBURN_CITIZEN_NORMAL_M_3, new int[]{4}),
	// Kastori citizen (man 2)
	KASTORI_CITIZEN_M_2("Fern crown", NpcID.KASTORI_CITIZEN_NORMAL_M_3, new int[]{4});

	private final String name;
	private final int npcId;
	private final int[] pieces;

	/** The name shown in the settings. */
	@Override
	public String toString()
	{
		return IconText.of("hair_a", this, name);
	}
}
