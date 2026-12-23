package com.jinjiyunsun.immersivecooking;

import net.runelite.api.gameval.ItemID;
import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;

@ConfigGroup(ImmersiveCookingDebugConfig.GROUP)
public interface ImmersiveCookingDebugConfig extends Config
{
	String GROUP = "immersive-cooking-debug";

	enum Food
	{
		OFF(-1),
		SHRIMP(ItemID.RAW_SHRIMP),
		ANCHOVIES(ItemID.RAW_ANCHOVIES),
		SARDINE(ItemID.RAW_SARDINE),
		HERRING(ItemID.RAW_HERRING),
		MACKEREL(ItemID.RAW_MACKEREL),
		TROUT(ItemID.RAW_TROUT),
		COD(ItemID.RAW_COD),
		PIKE(ItemID.RAW_PIKE),
		SALMON(ItemID.RAW_SALMON),
		SLIMY_EEL(ItemID.MORT_SLIMEY_EEL),
		TUNA(ItemID.RAW_TUNA),
		RAINBOW_FISH(ItemID.HUNTING_RAW_FISH_SPECIAL),
		CAVE_EEL(ItemID.RAW_CAVE_EEL),
		LOBSTER(ItemID.RAW_LOBSTER),
		BASS(ItemID.RAW_BASS),
		SWORDFISH(ItemID.RAW_SWORDFISH),
		LAVA_EEL(ItemID.RAW_LAVA_EEL),
		MONKFISH(ItemID.RAW_MONKFISH),
		KARAMBWAN(ItemID.TBWT_RAW_KARAMBWAN),
		SHARK(ItemID.RAW_SHARK),
		SEA_TURTLE(ItemID.RAW_SEATURTLE),
		ANGLERFISH(ItemID.RAW_ANGLERFISH),
		DARK_CRAB(ItemID.RAW_DARK_CRAB),
		MANTA_RAY(ItemID.RAW_MANTARAY),
		SWORDTIP_SQUID(ItemID.RAW_SWORDTIP_SQUID),
		JUMBO_SQUID(ItemID.RAW_JUMBO_SQUID),
		GIANT_KRILL(ItemID.RAW_GIANT_KRILL),
		HADDOCK(ItemID.RAW_HADDOCK),
		YELLOWFIN(ItemID.RAW_YELLOWFIN),
		HALIBUT(ItemID.RAW_HALIBUT),
		BLUEFIN(ItemID.RAW_BLUEFIN),
		MARLIN(ItemID.RAW_MARLIN),
		GIANT_CARP(ItemID.RAW_GIANT_CARP),
		BREAM(ItemID.BREAM_FISH_RAW),
		RED_CRAB_MEAT(ItemID.RAW_RED_CRAB_MEAT),
		BLUE_CRAB_MEAT(ItemID.RAW_BLUE_CRAB_MEAT),
		RAINBOW_CRAB_MEAT(ItemID.RAW_RAINBOW_CRAB_MEAT),
		BEEF(ItemID.RAW_BEEF),
		RAT_MEAT(ItemID.RAW_RAT_MEAT),
		BEAR_MEAT(ItemID.RAW_BEAR_MEAT),
		BOAR_MEAT(ItemID.RAW_BOAR_MEAT),
		YAK_MEAT(ItemID.YAK_MEAT_RAW),
		UGTHANKI_MEAT(ItemID.RAW_UGTHANKI_MEAT),
		IMPALER_MEAT(ItemID.RAW_IMPALER_MEAT),
		CHICKEN(ItemID.RAW_CHICKEN),
		RABBIT(ItemID.RAW_RABBIT),
		T_BONE_STEAK(ItemID.RAW_TBONE_STEAK),
		MYSTERY_MEAT(ItemID.RAW_MYSTERY_MEAT),
		LIZARD(ItemID.RAW_LIZARD),
		WILD_KEBBIT(ItemID.HUNTINGBEAST_WILD_MEAT),
		BARB_TAILED_KEBBIT(ItemID.HUNTINGBEAST_BARBED_MEAT),
		DASHING_KEBBIT(ItemID.HUNTINGBEAST_SPEEDY2_MEAT),
		PYRE_FOX(ItemID.HUNTING_FENNECFOX_MEAT),
		SUNLIGHT_ANTELOPE(ItemID.HUNTING_ANTELOPESUN_MEAT),
		MOONLIGHT_ANTELOPE(ItemID.HUNTING_ANTELOPEMOON_MEAT),
		GRAAHK(ItemID.HUNTING_GRAAHK_MEAT),
		LARUPIA(ItemID.HUNTING_LARUPIA_MEAT),
		KYATT(ItemID.HUNTING_KYATT_MEAT);

		final int rawItemId;

		Food(int rawItemId)
		{
			this.rawItemId = rawItemId;
		}
	}

	enum Stage
	{
		AS_COOKED,
		RAW,
		COOKED,
		BURNT
	}

	@ConfigItem(
		keyName = "food",
		name = "Show this food",
		description = "Drawn in place of whatever you cook.<br>Changes straight away, even mid-cook.",
		position = 0
	)
	default Food food()
	{
		return Food.OFF;
	}

	@ConfigItem(
		keyName = "stage",
		name = "Stage",
		description = "As Cooked follows the real food.<br>The others hold it at that stage.<br>Foods that can't burn show cooked instead.",
		position = 1
	)
	default Stage stage()
	{
		return Stage.AS_COOKED;
	}
}
