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

	// Short

	// Varlamore citizen (woman 3)
	VARLAMORE_CITIZEN_NORMAL_F_4("Short crop", NpcID.VARLAMORE_CITIZEN_NORMAL_F_4, new int[]{0}),
	// Leela
	LEELA("Headband crop", NpcID.LEELA, new int[]{0, 6}),
	// Lunami
	LUNAMI("Tied undercut", NpcID.AUBURN_AXE_STORE, new int[]{0}),
	// Ava
	AVA("Swept spikes", NpcID.ANMA_ASSISTANT, new int[]{0}),
	// Thurid
	THURID("Tied back curly", NpcID.SUNSET_COAST_HELMET_SHOP, new int[]{2}),

	// Bobs

	// Varlamore citizen (woman 2)
	VARLAMORE_CITIZEN_NORMAL_F_3("Blunt bob", NpcID.VARLAMORE_CITIZEN_NORMAL_F_3, new int[]{0}),
	// Auburn citizen (woman 2)
	AUBURN_CITIZEN_F_2("Flared ends", NpcID.AUBURN_CITIZEN_NORMAL_F_2, new int[]{4}),

	// Long and straight

	// Varlamore citizen (rich woman 1)
	VARLAMORE_CITIZEN_RICH_F_1("Full fringe", NpcID.VARLAMORE_CITIZEN_RICH_F_1, new int[]{0}),
	// Varlamore citizen (rich woman 2)
	VARLAMORE_CITIZEN_RICH_F_3("Side strands", NpcID.VARLAMORE_CITIZEN_RICH_F_3, new int[]{0}),
	// Eleanor
	ELEANOR("Curtain fringe", NpcID.PORT_ROBERTS_GEM_TRADER, new int[]{0}),
	// Xocotla
	XOCOTLA("Long banded", NpcID.DOTI_XOCOTLA, new int[]{1}),
	// Banker
	BANKER("Centre parting", NpcID.TFA_LOBBY_BANKER, new int[]{0}),
	// Rian
	RIAN("Long curtain", NpcID.WYRMSCRAIG_VILLAGER_3, new int[]{0}),
	// Marla
	MARLA("Long choppy", NpcID.PORT_ROBERTS_VEG_TRADER, new int[]{0}),
	// Naiatli
	NAIATLI("Long streaked", NpcID.DOTI_NAIATLI, new int[]{0}),
	// Guildmaster Apatura
	GUILDMASTER_APATURA("Long messy", NpcID.HG_APATURA, new int[]{1}),
	// Mercenary (Port Roberts)
	MERCENARY("Side swept", NpcID.PORT_ROBERTS_BAR_PATRON, new int[]{0}),

	// Long and wavy

	// Shipwright Sasha
	SHIPWRIGHT_SASHA("Long flicked", NpcID.SAILING_SHIPWRIGHT_LANDS_END, new int[]{0}),
	// Captain Maclean
	CAPTAIN_MACLEAN("Long wavy", NpcID.RED_ROCK_CAPTAIN, new int[]{0}),
	// Catriona
	CATRIONA("Streaked waves", NpcID.WYRMSCRAIG_NOBLE_1, new int[]{0}),

	// Half up and ponytails

	// Port master (Prifddinas)
	PORT_MASTER_PRIFDDINAS("Elven half-up", NpcID.PORT_TASK_MASTER_PRIFDDINAS, new int[]{0}),
	// Bosun Zarah
	BOSUN_ZARAH("Long half-up", NpcID.SAILING_CREW_FREMENNIK_WORLD, new int[]{0}),
	// Gwyna
	GWYNA("Elven high tail", NpcID.SAILING_BT_TRIAL_MASTER_3_1OP, new int[]{0}),
	// Kuradal
	KURADAL("Slayer's beads", NpcID.SLAYER_MASTER_5_KURADAL, new int[]{0}),
	// Cook (servant)
	COOK("High ponytail", NpcID.POH_SERVANT_COOK_WOMAN, new int[]{0, 1}),
	// Aub
	AUB("Low spiky tail", NpcID.FARMING_GARDENER_TREE_7, new int[]{0}),

	// Buns

	// Varlamore citizen (woman 4)
	VARLAMORE_CITIZEN_NORMAL_F_5("Side buns", NpcID.VARLAMORE_CITIZEN_NORMAL_F_5, new int[]{0}),
	// Rebecca
	REBECCA("Low twin buns", NpcID.BAS_REBECCA, new int[]{0}),
	// Worker (Red Rock, woman 1)
	RED_ROCK_WORKER_F_1("Strands & buns", NpcID.RED_ROCK_WORKER_F_1, new int[]{0}),
	// Crew Registrar
	CREW_REGISTRAR("Top bun", NpcID.SAILING_CREW_MANAGER_1OP, new int[]{0}),
	// Sailor (Red Rock, woman 1)
	RED_ROCK_SAILOR_F_1("Top knot", NpcID.RED_ROCK_SAILOR_F_1, new int[]{0}),
	// Receptionist (Red Rock)
	RED_ROCK_RECEPTIONIST("Messy bun", NpcID.TRR_RED_ROCK_RECEPTIONIST, new int[]{0}),
	// Worker (Avium Savannah, woman 1)
	AVIUM_SAVANNAH_WORKER_F_1("Pinned bun", NpcID.AVIUM_SAVANNAH_WORKER_F_1, new int[]{2}),
	// Varlamore worker (woman 1)
	VARLAMORE_WORKER_F_1("Bob & bun", NpcID.VARLAMORE_WORKER_F_1, new int[]{0}),
	// Litlihui, Teoki of Ralos
	LITLIHUI("Scarf & spikes", NpcID.AUBURN_TEOKI_RALOS, new int[]{0}),

	// Feathers, leaves and flowers

	// Auburn citizen (woman 3)
	AUBURN_CITIZEN_F_3("Leaf buns", NpcID.AUBURN_CITIZEN_NORMAL_F_3, new int[]{4}),
	// Ros
	ROS("Flower curls", NpcID.SAILING_BT_TRIAL_MASTER_2_ASSISTANT_1OP, new int[]{0}),
	// Xochitl
	XOCHITL("Dip-dyed", NpcID.TAL_TEKLAN_DYE_TRADER, new int[]{0}),
	// Auburn citizen (rich woman)
	AUBURN_CITIZEN_RICH_F("Long feathered", NpcID.AUBURN_CITIZEN_RICH_F_1, new int[]{0}),
	// Auburn citizen (woman 1)
	AUBURN_CITIZEN_F_1("Long plumed", NpcID.AUBURN_CITIZEN_NORMAL_F_1, new int[]{4});

	private final String name;
	private final int npcId;
	private final int[] pieces;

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
