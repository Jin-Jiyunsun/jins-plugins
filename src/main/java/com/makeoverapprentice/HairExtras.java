package com.makeoverapprentice;

import java.util.HashMap;
import java.util.Map;
import net.runelite.api.gameval.NpcID;

/** The colours of what's in the hair of the heads on offer, in the world and in dialogue, before the NPC's own swaps. */
final class HairExtras
{
	/** The groups, each with a colour setting: headbands, ties and clasps; feathers, leaves, flowers, beads and gems; dyed hair, for highlights. */
	static final int BANDS = 0;
	static final int DECORATIONS = 1;
	static final int DYED = 2;

	private static final short[] NONE = {};
	private static final Map<Integer, short[][]> COLOURS = new HashMap<>();

	static
	{
		// Body type A
		add(NpcID.KASTORI_CITIZEN_NORMAL_M_1, colours(5450, 6480), colours(-30035, 14263), NONE);
		add(NpcID.AUBURN_CITIZEN_NORMAL_M_1, colours(5450, 6480), colours(-30035, 14263), NONE);
		add(NpcID.KASTORI_CITIZEN_NORMAL_M_3, colours(14771, 14775, 14899), colours(2989, 6061, 8125), NONE);
		add(NpcID.AUBURN_CITIZEN_NORMAL_M_3, colours(14771, 14775, 14899), colours(2989, 6061, 8125), NONE);
		add(NpcID.HAIRDRESSER, colours(926), NONE, NONE);
		add(NpcID.TAL_TEKLAN_GENERAL_STORE, colours(5450, 6480), colours(2273, 2989), NONE);
		add(NpcID.SLAYER_MASTER_5_DURADEL, colours(926), NONE, NONE);
		// Body type B
		add(NpcID.TAL_TEKLAN_DYE_TRADER, colours(23853), colours(15289, 17069), colours(670, 2836));
		add(NpcID.PORT_TASK_MASTER_PRIFDDINAS, colours(24), NONE, NONE);
		add(NpcID.SAILING_BT_TRIAL_MASTER_3_1OP, colours(2328, 2339), colours(-29632, -29624), NONE);
		add(NpcID.SAILING_BT_TRIAL_MASTER_2_ASSISTANT_1OP, NONE, colours(-15185, -15171, -10013), NONE);
		add(NpcID.LEELA, colours(61), NONE, NONE);
		add(NpcID.POH_SERVANT_COOK_WOMAN, colours(926), NONE, NONE);
		add(NpcID.AUBURN_CITIZEN_NORMAL_F_3, colours(23853), colours(15289, 17069), NONE);
		add(NpcID.DOTI_XOCOTLA, colours(8008), NONE, NONE);
		add(NpcID.AUBURN_CITIZEN_RICH_F_1, colours(14775), colours(2989, 6073, 8125), NONE);
		add(NpcID.SAILING_CREW_FREMENNIK_WORLD, colours(2578), NONE, NONE);
		add(NpcID.AUBURN_CITIZEN_NORMAL_F_1, colours(5450, 6480, 8530),
			colours(-31059, -29011, -26963, 14003, 15023, 17063, 17067), NONE);
		add(NpcID.DOTI_NAIATLI, NONE, NONE, colours(6315));
		add(NpcID.BAS_REBECCA, colours(24), NONE, NONE);
		add(NpcID.TRR_RED_ROCK_RECEPTIONIST, colours(16), NONE, NONE);
		add(NpcID.AUBURN_TEOKI_RALOS, colours(5425, 15907), NONE, NONE);
		add(NpcID.SLAYER_MASTER_5_KURADAL, colours(39), colours(929), NONE);
		add(NpcID.WYRMSCRAIG_NOBLE_1, colours(8121), NONE, NONE);
		add(NpcID.SUNSET_COAST_HELMET_SHOP, colours(5173), NONE, NONE);
		add(NpcID.AUBURN_AXE_STORE, colours(12), NONE, NONE);
		add(NpcID.SAILING_CREW_MANAGER_1OP, colours(16), NONE, NONE);
	}

	private HairExtras()
	{
	}

	/** The colours of each group on an NPC's head, or null if it has none. */
	static short[][] of(int npcId)
	{
		return COLOURS.get(npcId);
	}

	private static void add(int npcId, short[] bands, short[] decorations, short[] dyed)
	{
		COLOURS.put(npcId, new short[][]{bands, decorations, dyed});
	}

	private static short[] colours(int... colours)
	{
		short[] list = new short[colours.length];
		for (int i = 0; i < colours.length; i++)
		{
			list[i] = (short) colours[i];
		}
		return list;
	}
}
