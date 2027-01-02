package com.makeoverapprentice;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import net.runelite.api.gameval.NpcID;

/** Heads for body type B. Pieces are indexes into the NPC's model list, without hats, glasses and separate jaws. */
@Getter
@RequiredArgsConstructor
public enum BodyTypeBHead implements Head
{
	NONE("Your own", -1, new int[0]),

	// Half up and ponytails

	// Kuradal
	KURADAL("Slayer's beads", NpcID.SLAYER_MASTER_5_KURADAL, new int[]{0}),
	// Gwyna
	GWYNA("Elven high tail", NpcID.SAILING_BT_TRIAL_MASTER_3_1OP, new int[]{0}),
	// Bosun Zarah
	BOSUN_ZARAH("Long half-up", NpcID.SAILING_CREW_FREMENNIK_WORLD, new int[]{0}),
	// Port master (Prifddinas)
	PORT_MASTER_PRIFDDINAS("Elven half-up", NpcID.PORT_TASK_MASTER_PRIFDDINAS, new int[]{0}),
	// Cook (servant)
	COOK("High ponytail", NpcID.POH_SERVANT_COOK_WOMAN, new int[]{0, 1}),

	// Feathers, leaves and flowers

	// Ros
	ROS("Flower curls", NpcID.SAILING_BT_TRIAL_MASTER_2_ASSISTANT_1OP, new int[]{0}),
	// Auburn citizen (woman 1)
	AUBURN_CITIZEN_F_1("Long plumed", NpcID.AUBURN_CITIZEN_NORMAL_F_1, new int[]{4}),
	// Auburn citizen (rich woman)
	AUBURN_CITIZEN_RICH_F("Long feathered", NpcID.AUBURN_CITIZEN_RICH_F_1, new int[]{0}),
	// Xochitl
	XOCHITL("Dip-dyed", NpcID.TAL_TEKLAN_DYE_TRADER, new int[]{0}),
	// Auburn citizen (woman 3)
	AUBURN_CITIZEN_F_3("Leaf buns", NpcID.AUBURN_CITIZEN_NORMAL_F_3, new int[]{4}),

	// Buns

	// Litlihui, Teoki of Ralos
	LITLIHUI("Scarf & spikes", NpcID.AUBURN_TEOKI_RALOS, new int[]{0}),
	// Aub
	AUB("Low spiky tail", NpcID.FARMING_GARDENER_TREE_7, new int[]{0}),
	// Varlamore worker (woman 1)
	VARLAMORE_WORKER_F_1("Bob & bun", NpcID.VARLAMORE_WORKER_F_1, new int[]{0}),
	// Worker (Avium Savannah, woman 1)
	AVIUM_SAVANNAH_WORKER_F_1("Pinned bun", NpcID.AVIUM_SAVANNAH_WORKER_F_1, new int[]{2}),
	// Receptionist (Red Rock)
	RED_ROCK_RECEPTIONIST("Messy bun", NpcID.TRR_RED_ROCK_RECEPTIONIST, new int[]{0}),
	// Sailor (Red Rock, woman 1)
	RED_ROCK_SAILOR_F_1("Top knot", NpcID.RED_ROCK_SAILOR_F_1, new int[]{0}),
	// Crew Registrar
	CREW_REGISTRAR("Top bun", NpcID.SAILING_CREW_MANAGER_1OP, new int[]{0}),
	// Worker (Red Rock, woman 1)
	RED_ROCK_WORKER_F_1("Strands & buns", NpcID.RED_ROCK_WORKER_F_1, new int[]{0}),
	// Rebecca
	REBECCA("Low twin buns", NpcID.BAS_REBECCA, new int[]{0}),
	// Varlamore citizen (woman 4)
	VARLAMORE_CITIZEN_NORMAL_F_5("Side buns", NpcID.VARLAMORE_CITIZEN_NORMAL_F_5, new int[]{0}),

	// Long and wavy

	// Catriona
	CATRIONA("Streaked waves", NpcID.WYRMSCRAIG_NOBLE_1, new int[]{0}),
	// Captain Maclean
	CAPTAIN_MACLEAN("Long wavy", NpcID.RED_ROCK_CAPTAIN, new int[]{0}),
	// Shipwright Sasha
	SHIPWRIGHT_SASHA("Long flicked", NpcID.SAILING_SHIPWRIGHT_LANDS_END, new int[]{0}),

	// Long and straight

	// Mercenary (Port Roberts)
	MERCENARY("Side swept", NpcID.PORT_ROBERTS_BAR_PATRON, new int[]{0}),
	// Guildmaster Apatura
	GUILDMASTER_APATURA("Long messy", NpcID.HG_APATURA, new int[]{1}),
	// Naiatli
	NAIATLI("Long streaked", NpcID.DOTI_NAIATLI, new int[]{0}),
	// Marla
	MARLA("Long choppy", NpcID.PORT_ROBERTS_VEG_TRADER, new int[]{0}),
	// Rian
	RIAN("Long curtain", NpcID.WYRMSCRAIG_VILLAGER_3, new int[]{0}),
	// Banker
	BANKER("Centre parting", NpcID.TFA_LOBBY_BANKER, new int[]{0}),
	// Xocotla
	XOCOTLA("Long banded", NpcID.DOTI_XOCOTLA, new int[]{1}),
	// Eleanor
	ELEANOR("Curtain fringe", NpcID.PORT_ROBERTS_GEM_TRADER, new int[]{0}),
	// Varlamore citizen (rich woman 2)
	VARLAMORE_CITIZEN_RICH_F_3("Side strands", NpcID.VARLAMORE_CITIZEN_RICH_F_3, new int[]{0}),
	// Varlamore citizen (rich woman 1)
	VARLAMORE_CITIZEN_RICH_F_1("Full fringe", NpcID.VARLAMORE_CITIZEN_RICH_F_1, new int[]{0}),

	// Bobs

	// Auburn citizen (woman 2)
	AUBURN_CITIZEN_F_2("Flared ends", NpcID.AUBURN_CITIZEN_NORMAL_F_2, new int[]{4}),
	// Varlamore citizen (woman 2)
	VARLAMORE_CITIZEN_NORMAL_F_3("Blunt bob", NpcID.VARLAMORE_CITIZEN_NORMAL_F_3, new int[]{0}),

	// Short

	// Thurid
	THURID("Tied back curly", NpcID.SUNSET_COAST_HELMET_SHOP, new int[]{2}),
	// Ava
	AVA("Swept spikes", NpcID.ANMA_ASSISTANT, new int[]{0}),
	// Lunami
	LUNAMI("Tied undercut", NpcID.AUBURN_AXE_STORE, new int[]{0}),
	// Leela
	LEELA("Crop bangs", NpcID.LEELA, new int[]{0}),
	// Varlamore citizen (woman 3)
	VARLAMORE_CITIZEN_NORMAL_F_4("Short crop", NpcID.VARLAMORE_CITIZEN_NORMAL_F_4, new int[]{0}),

	// The game's own, by the numbers of their models

	BALD("Bald", 45),
	TONSURE("Tonsure", 174),
	CROPPED("Cropped", 52),
	SHORT("Short", 51),
	MEDIUM("Medium", 49),
	QUIFF("Quiff", 176),
	TOUSLED("Tousled", 180),
	SIDE_WEDGE("Side wedge", 181),
	FRONT_WEDGE("Front wedge", 182),
	FRONT_SPLIT("Front split", 152),
	CURTAINS("Curtains", 128),
	UNDERCUT("Undercut", 155),
	POMPADOUR("Pompadour", 156, 192),
	SHORT_LOCS("Short locs", 158),
	AFRO("Afro", 157, 187),
	MOHAWK("Mohawk", 175),
	FROHAWK("Frohawk", 184),
	SPIKY_MOHAWK("Spiky mohawk", 159, 191),
	SLICKED_MOHAWK("Slicked mohawk", 160, 200),
	FRONT_SPIKES("Front spikes", 183),
	SPIKES("Spikes", 54),
	WILD_SPIKES("Wild spikes", 53),
	HALF_SHAVED("Half-shaved", 165),
	FREMENNIK("Fremennik", 166),
	QUEUE("Queue", 186),
	REAR_SKIRT("Rear skirt", 185),
	PRINCELY("Princely", 178),
	BOB("Bob", 124),
	LAYERED("Layered", 125),
	SHORT_CHOPPY("Short choppy", 162),
	PUNK("Punk", 164),
	CURLS("Curls", 119),
	DREADLOCKS("Dreadlocks", 47),
	MEDIUM_COILS("Medium coils", 168),
	SIDE_AFRO("Side afro", 163, 188),
	MULLET("Mullet", 154),
	LONG("Long", 48),
	LONG_QUIFF("Long quiff", 161),
	STRAIGHT("Straight", 126),
	STRAIGHT_BRAIDS("Straight braids", 127),
	ELVEN("Elven", 167),
	LONG_CURTAINS("Long curtains", 179, 194),
	WIND_BRAIDS("Wind braids", 120),
	PONYTAIL("Ponytail", 121),
	HIGH_PONYTAIL("High pony", 171, 190),
	SIDE_PONY("Side pony", 118, 196),
	SAMURAI("Samurai", 177),
	TWO_BACK("Two-back", 143),
	BUNCHES("Bunches", 123, 197),
	HIGH_BUNCHES("High bunches", 173, 189),
	PIGTAILS("Pigtails", 50, 195),
	PLAITS("Plaits", 172),
	BRAIDS("Braids", 122),
	LOW_BUN("Low bun", 169, 198),
	MESSY_BUN("Messy low bun", 170, 199),
	BUN("Bun", 46, 193),
	EARMUFFS("Earmuffs", 55);

	private final String name;
	private final int npcId;
	private final int[] pieces;
	private final int kit;
	private final int kitUnderHats;

	BodyTypeBHead(String name, int npcId, int[] pieces)
	{
		this(name, npcId, pieces, -1, -1);
	}

	BodyTypeBHead(String name, int kit)
	{
		this(name, kit, kit);
	}

	BodyTypeBHead(String name, int kit, int kitUnderHats)
	{
		this(name, VANILLA, new int[0], kit, kitUnderHats);
	}

	@Override
	public boolean isBodyTypeB()
	{
		return true;
	}

	/** The name shown in the settings. */
	@Override
	public String toString()
	{
		return IconText.of("hair_b", this, name);
	}
}
