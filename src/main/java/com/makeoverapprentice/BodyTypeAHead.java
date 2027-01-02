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
	KASTORI_CITIZEN_M_2("Fern crown", NpcID.KASTORI_CITIZEN_NORMAL_M_3, new int[]{4}),

	// The game's own, by the numbers of their models

	BALD("Bald", 0),
	TONSURE("Tonsure", 4),
	CROPPED("Cropped", 6),
	SHORT("Short", 5),
	MEDIUM("Medium", 3),
	QUIFF("Quiff", 130),
	TOUSLED("Tousled", 144),
	SIDE_WEDGE("Side wedge", 145),
	FRONT_WEDGE("Front wedge", 146),
	FRONT_SPLIT("Front split", 151),
	CURTAINS("Curtains", 133),
	UNDERCUT("Undercut", 202),
	POMPADOUR("Pompadour", 203, 239),
	SHORT_LOCS("Short locs", 205),
	AFRO("Afro", 204, 234),
	MOHAWK("Mohawk", 9),
	FROHAWK("Frohawk", 148),
	SPIKY_MOHAWK("Spiky mohawk", 206, 238),
	SLICKED_MOHAWK("Slicked mohawk", 207, 247),
	FRONT_SPIKES("Front spikes", 147),
	SPIKES("Spikes", 8),
	WILD_SPIKES("Wild spikes", 7),
	HALF_SHAVED("Half-shaved", 212),
	FREMENNIK("Fremennik", 213),
	QUEUE("Queue", 150),
	REAR_SKIRT("Rear skirt", 149),
	PRINCELY("Princely", 132),
	BOB("Bob", 229),
	LAYERED("Layered", 230),
	SHORT_CHOPPY("Short choppy", 209),
	PUNK("Punk", 211),
	CURLS("Curls", 225),
	DREADLOCKS("Dreadlocks", 1),
	MEDIUM_COILS("Medium coils", 215),
	SIDE_AFRO("Side afro", 210, 235),
	MULLET("Mullet", 201),
	LONG("Long", 2),
	LONG_QUIFF("Long quiff", 208),
	STRAIGHT("Straight", 231),
	STRAIGHT_BRAIDS("Straight braids", 232),
	ELVEN("Elven", 214),
	LONG_CURTAINS("Long curtains", 134, 241),
	WIND_BRAIDS("Wind braids", 129),
	PONYTAIL("Ponytail", 226),
	HIGH_PONYTAIL("High pony", 218, 237),
	SIDE_PONY("Side pony", 224, 243),
	SAMURAI("Samurai", 131),
	TWO_BACK("Two-back", 233),
	BUNCHES("Bunches", 228, 244),
	HIGH_BUNCHES("High bunches", 220, 236),
	PIGTAILS("Pigtails", 222, 242),
	PLAITS("Plaits", 219),
	BRAIDS("Braids", 227),
	LOW_BUN("Low bun", 216, 245),
	MESSY_BUN("Messy low bun", 217, 246),
	BUN("Bun", 221, 240),
	EARMUFFS("Earmuffs", 223);

	private final String name;
	private final int npcId;
	private final int[] pieces;
	private final int kit;
	private final int kitUnderHats;

	BodyTypeAHead(String name, int npcId, int[] pieces)
	{
		this(name, npcId, pieces, -1, -1);
	}

	BodyTypeAHead(String name, int kit)
	{
		this(name, kit, kit);
	}

	BodyTypeAHead(String name, int kit, int kitUnderHats)
	{
		this(name, VANILLA, new int[0], kit, kitUnderHats);
	}

	/** The name shown in the settings. */
	@Override
	public String toString()
	{
		return IconText.of("hair_a", this, name);
	}
}
