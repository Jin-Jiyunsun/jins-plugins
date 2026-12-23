package com.jinjiyunsun.immersivecooking;

import com.google.inject.Provides;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntUnaryOperator;
import java.util.regex.Pattern;
import javax.inject.Inject;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Actor;
import net.runelite.api.AnimationController;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.GameObject;
import net.runelite.api.GameState;
import net.runelite.api.GroundObject;
import net.runelite.api.ItemComposition;
import net.runelite.api.ItemContainer;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.Model;
import net.runelite.api.ModelData;
import net.runelite.api.ObjectComposition;
import net.runelite.api.Perspective;
import net.runelite.api.Point;
import net.runelite.api.Renderable;
import net.runelite.api.RuneLiteObject;
import net.runelite.api.Tile;
import net.runelite.api.TileObject;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.events.AnimationChanged;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.ClientTick;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.gameval.AnimationID;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.gameval.ObjectID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.input.KeyListener;
import net.runelite.client.input.KeyManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.util.Text;

@Slf4j
@PluginDescriptor(
	name = "Animated Cooking",
	description = "Shows the food you are cooking on the range or fire."
)
public class ImmersiveCookingPlugin extends Plugin
{
	// When the clicked object can't be found: this far up, and east of the clicked tile.
	private static final int HOVER_HEIGHT = 120;
	private static final int EAST_OFFSET = 25;
	// Above a bare hob. One with a pan or pot uses its top instead (RANGE's pan handle puts the fish at 120).
	private static final int BARE_HOB_CLEARANCE = 4;
	// Above the top flat surface of something without a hob, like a fire's logs.
	private static final int SURFACE_CLEARANCE = 8;
	// Smaller than this, the top "surface" is only slivers (flame tips); a normal fire's logs are about 4400.
	private static final float MIN_SURFACE_AREA = 1000;
	// Used then instead: about where food sits on a normal fire (logs at 12, plus the clearance).
	private static final int NO_SURFACE_HEIGHT = 20;
	// A face counts as facing up if its normal is within about 25 degrees of straight up.
	private static final float UP_FACING = 0.9f;

	// An oven's floor is at least this big, with at least this much room above it (a pie is about 30 high).
	private static final float MIN_OVEN_AREA = 1500;
	private static final int MIN_OVEN_ROOM = 36;
	// How far above the floor to look for the oven's walls.
	private static final int OVEN_WALL_HEIGHT = 12;
	// Just above the floor, so the two don't flicker.
	private static final int OVEN_CLEARANCE = 1;

	// 128 is 100%.
	private static final int MODEL_SCALE = 96;
	// The shared raw/cooked/burnt meat model is small next to the others, so it's drawn this much bigger.
	private static final int MEAT_SCALE_PERCENT = 150;
	private static final Set<Integer> MEAT_MODEL_ITEMS = Set.of(ItemID.RAW_BEEF, ItemID.RAW_RAT_MEAT,
		ItemID.RAW_BEAR_MEAT, ItemID.RAW_UGTHANKI_MEAT, ItemID.YAK_MEAT_RAW, ItemID.RAW_BOAR_MEAT,
		ItemID.RAW_IMPALER_MEAT, ItemID.COOKED_MEAT, ItemID.BURNT_MEAT, ItemID.RAW_BEEF_UNDEAD, ItemID.COOKED_MEAT_UNDEAD);

	private static final int RESULT_DISPLAY_TICKS = 2;
	private static final int GAP_TICKS = 1;

	// How close counts as "at the range", in local units (128 per tile).
	private static final int NEAR_RANGE_DISTANCE = 3 * 128;

	private static final int SPACE_SLOT = -2;

	private static final int FADE_DURATION_MS = 150;
	// Shrinks to nearly nothing rather than a zero-size mesh.
	private static final int MIN_SCALE_PERCENT = 4;

	static final Map<Integer, Integer> COOKED_BY_RAW = Map.ofEntries(
		Map.entry(ItemID.RAW_SHRIMP, ItemID.SHRIMP), Map.entry(ItemID.RAW_ANCHOVIES, ItemID.ANCHOVIES),
		Map.entry(ItemID.RAW_SARDINE, ItemID.SARDINE), Map.entry(ItemID.RAW_SALMON, ItemID.SALMON),
		Map.entry(ItemID.RAW_TROUT, ItemID.TROUT), Map.entry(ItemID.RAW_GIANT_CARP, ItemID.GIANT_CARP),
		Map.entry(ItemID.RAW_COD, ItemID.COD), Map.entry(ItemID.RAW_HERRING, ItemID.HERRING),
		Map.entry(ItemID.RAW_PIKE, ItemID.PIKE), Map.entry(ItemID.RAW_MACKEREL, ItemID.MACKEREL),
		Map.entry(ItemID.RAW_TUNA, ItemID.TUNA), Map.entry(ItemID.RAW_BASS, ItemID.BASS),
		Map.entry(ItemID.RAW_SWORDFISH, ItemID.SWORDFISH), Map.entry(ItemID.RAW_LOBSTER, ItemID.LOBSTER),
		Map.entry(ItemID.RAW_SHARK, ItemID.SHARK), Map.entry(ItemID.RAW_MANTARAY, ItemID.MANTARAY),
		Map.entry(ItemID.RAW_SEATURTLE, ItemID.SEATURTLE), Map.entry(ItemID.RAW_LAVA_EEL, ItemID.LAVA_EEL),
		Map.entry(ItemID.RAW_CAVE_EEL, ItemID.CAVE_EEL), Map.entry(ItemID.RAW_MONKFISH, ItemID.MONKFISH),
		Map.entry(ItemID.RAW_DARK_CRAB, ItemID.DARK_CRAB), Map.entry(ItemID.RAW_ANGLERFISH, ItemID.ANGLERFISH),
		Map.entry(ItemID.RAW_GUPPY, ItemID.GUPPY), Map.entry(ItemID.RAW_CAVEFISH, ItemID.CAVEFISH),
		Map.entry(ItemID.RAW_TETRA, ItemID.TETRA), Map.entry(ItemID.RAW_CATFISH, ItemID.CATFISH),
		Map.entry(ItemID.RAW_SWORDTIP_SQUID, ItemID.SWORDTIP_SQUID), Map.entry(ItemID.RAW_JUMBO_SQUID, ItemID.JUMBO_SQUID),
		Map.entry(ItemID.RAW_GIANT_KRILL, ItemID.GIANT_KRILL), Map.entry(ItemID.RAW_HADDOCK, ItemID.HADDOCK),
		Map.entry(ItemID.RAW_YELLOWFIN, ItemID.YELLOWFIN), Map.entry(ItemID.RAW_HALIBUT, ItemID.HALIBUT),
		Map.entry(ItemID.RAW_BLUEFIN, ItemID.BLUEFIN), Map.entry(ItemID.RAW_MARLIN, ItemID.MARLIN),
		Map.entry(ItemID.TBWT_RAW_KARAMBWAN, ItemID.TBWT_COOKED_KARAMBWAN),
		Map.entry(ItemID.HUNTING_RAW_FISH_SPECIAL, ItemID.HUNTING_FISH_SPECIAL),
		Map.entry(ItemID.TEMPOROSS_RAW_HARPOONFISH, ItemID.TEMPOROSS_HARPOONFISH),
		Map.entry(ItemID.GAUNTLET_RAW_FOOD, ItemID.GAUNTLET_FOOD),
		Map.entry(ItemID.TBWT_RAW_KARAMBWANJI, ItemID.TBWT_QUEST_COOKED_KARAMBWANJI),
		// Meats.
		Map.entry(ItemID.RAW_BEEF, ItemID.COOKED_MEAT), Map.entry(ItemID.RAW_RAT_MEAT, ItemID.COOKED_MEAT),
		Map.entry(ItemID.RAW_BEAR_MEAT, ItemID.COOKED_MEAT), Map.entry(ItemID.RAW_CHICKEN, ItemID.COOKED_CHICKEN),
		Map.entry(ItemID.RAW_RABBIT, ItemID.COOKED_RABBIT), Map.entry(ItemID.RAW_UGTHANKI_MEAT, ItemID.COOKED_UGTHANKI_MEAT),
		Map.entry(ItemID.RAW_TBONE_STEAK, ItemID.TBONE_STEAK), Map.entry(ItemID.RAW_MYSTERY_MEAT, ItemID.COOKED_MYSTERY_MEAT),
		Map.entry(ItemID.RAW_LIZARD, ItemID.COOKED_LIZARD), Map.entry(ItemID.YAK_MEAT_RAW, ItemID.COOKED_MEAT),
		Map.entry(ItemID.RAW_BOAR_MEAT, ItemID.COOKED_MEAT), Map.entry(ItemID.RAW_IMPALER_MEAT, ItemID.COOKED_MEAT),
		Map.entry(ItemID._100_JUBBLY_MEAT_RAW, ItemID._100_JUBBLY_MEAT_COOKED),
		Map.entry(ItemID.MORT_SLIMEY_EEL, ItemID.MORT_SLIMEY_EEL_COOKED), Map.entry(ItemID.BREAM_FISH_RAW, ItemID.BREAM_FISH_COOKED),
		Map.entry(ItemID.RAW_RED_CRAB_MEAT, ItemID.RED_CRAB_MEAT), Map.entry(ItemID.RAW_BLUE_CRAB_MEAT, ItemID.BLUE_CRAB_MEAT),
		Map.entry(ItemID.RAW_RAINBOW_CRAB_MEAT, ItemID.RAINBOW_CRAB_MEAT),
		Map.entry(ItemID.RAW_BEEF_UNDEAD, ItemID.COOKED_MEAT_UNDEAD), Map.entry(ItemID.RAW_CHICKEN_UNDEAD, ItemID.COOKED_CHICKEN_UNDEAD),
		Map.entry(ItemID.HUNDRED_PIRATE_GIANT_CRAB_MEAT, ItemID.HUNDRED_PIRATE_GIANT_CRAB_MEAT_5),
		Map.entry(ItemID.HUNDRED_PIRATE_RAW_FISHCAKE, ItemID.HUNDRED_PIRATE_FISHCAKE),
		Map.entry(ItemID.SNAIL_CORPSE1, ItemID.SNAIL_CORPSE_COOKED1), Map.entry(ItemID.SNAIL_CORPSE2, ItemID.SNAIL_CORPSE_COOKED2),
		Map.entry(ItemID.SNAIL_CORPSE3, ItemID.SNAIL_CORPSE_COOKED3), Map.entry(ItemID.WRAPPED_OOMLIE, ItemID.COOKED_OOMLIE),
		Map.entry(ItemID.TBW_SPIDER_ON_STICK_RAW, ItemID.TBW_SPIDER_ON_STICK_COOKED),
		Map.entry(ItemID.TBW_SPIDER_ON_SHAFT_RAW, ItemID.TBW_SPIDER_ON_SHAFT_COOKED),
		// Varlamore hunter meats.
		Map.entry(ItemID.HUNTINGBEAST_WILD_MEAT, ItemID.WILDKEBBIT_COOKED), Map.entry(ItemID.HUNTINGBEAST_BARBED_MEAT, ItemID.BARBKEBBIT_COOKED),
		Map.entry(ItemID.HUNTINGBEAST_SPEEDY2_MEAT, ItemID.DASHINGKEBBIT_COOKED), Map.entry(ItemID.HUNTING_FENNECFOX_MEAT, ItemID.FENNECFOX_COOKED),
		Map.entry(ItemID.HUNTING_ANTELOPESUN_MEAT, ItemID.ANTELOPESUN_COOKED), Map.entry(ItemID.HUNTING_ANTELOPEMOON_MEAT, ItemID.ANTELOPEMOON_COOKED),
		Map.entry(ItemID.HUNTING_GRAAHK_MEAT, ItemID.GRAAHK_COOKED), Map.entry(ItemID.HUNTING_LARUPIA_MEAT, ItemID.LARUPIA_COOKED),
		Map.entry(ItemID.HUNTING_KYATT_MEAT, ItemID.KYATT_COOKED),
		// Pies.
		Map.entry(ItemID.UNCOOKED_REDBERRY_PIE, ItemID.REDBERRY_PIE), Map.entry(ItemID.UNCOOKED_MEAT_PIE, ItemID.MEAT_PIE),
		Map.entry(ItemID.UNCOOKED_MUD_PIE, ItemID.MUD_PIE), Map.entry(ItemID.UNCOOKED_APPLE_PIE, ItemID.APPLE_PIE),
		Map.entry(ItemID.UNCOOKED_GARDEN_PIE, ItemID.GARDEN_PIE), Map.entry(ItemID.UNCOOKED_FISH_PIE, ItemID.FISH_PIE),
		Map.entry(ItemID.UNCOOKED_BOTANICAL_PIE, ItemID.BOTANICAL_PIE), Map.entry(ItemID.UNCOOKED_MUSHROOM_PIE, ItemID.MUSHROOM_PIE),
		Map.entry(ItemID.UNCOOKED_ADMIRAL_PIE, ItemID.ADMIRAL_PIE), Map.entry(ItemID.UNCOOKED_DRAGONFRUIT_PIE, ItemID.DRAGONFRUIT_PIE),
		Map.entry(ItemID.UNCOOKED_WILD_PIE, ItemID.WILD_PIE), Map.entry(ItemID.UNCOOKED_SUMMER_PIE, ItemID.SUMMER_PIE),
		Map.entry(ItemID.SWEETCORN, ItemID.SWEETCORN_COOKED),
		// In bowls.
		Map.entry(ItemID.UNCOOKED_STEW, ItemID.STEW), Map.entry(ItemID.UNCOOKED_CURRY, ItemID.CURRY),
		Map.entry(ItemID.BOWL_EGG_RAW, ItemID.BOWL_EGG_SCRAMBLED), Map.entry(ItemID.BOWL_ONION, ItemID.BOWL_ONION_FRIED),
		Map.entry(ItemID.BOWL_MUSHROOM_RAW, ItemID.BOWL_MUSHROOM_FRIED),
		// Not food.
		Map.entry(ItemID.SEAWEED, ItemID.SODA_ASH), Map.entry(ItemID.GIANT_SEAWEED, ItemID.SODA_ASH),
		Map.entry(ItemID.EDIBLE_SEAWEED, ItemID.SODA_ASH), Map.entry(ItemID.DORGESH_SWAMP_WEED, ItemID.SODA_ASH),
		Map.entry(ItemID.RAWSWAMPPASTE, ItemID.SWAMPPASTE),
		// Other baking.
		Map.entry(ItemID.BREAD_DOUGH, ItemID.BREAD), Map.entry(ItemID.UNCOOKED_PITTA_BREAD, ItemID.PITTA_BREAD),
		Map.entry(ItemID.UNCOOKED_CAKE, ItemID.CAKE), Map.entry(ItemID.UNCOOKED_PIZZA, ItemID.PLAIN_PIZZA),
		Map.entry(ItemID._100GUIDE_GUIDECAKE_UNCOOKED, ItemID._100GUIDE_GUIDECAKE),
		Map.entry(ItemID.POTATO, ItemID.POTATO_BAKED)
	);

	// Burnt models. Foods missing here (e.g. moss lizard, bream, pitta bread, harpoonfish, guide cake) can't burn, or leave nothing behind (karambwanji, swamp paste).
	static final Map<Integer, Integer> BURNT_BY_RAW = Map.ofEntries(
		Map.entry(ItemID.RAW_SWORDFISH, ItemID.BURNT_SWORDFISH), Map.entry(ItemID.RAW_LOBSTER, ItemID.BURNT_LOBSTER),
		Map.entry(ItemID.RAW_SHARK, ItemID.BURNT_SHARK), Map.entry(ItemID.RAW_MANTARAY, ItemID.BURNT_MANTARAY),
		Map.entry(ItemID.RAW_SEATURTLE, ItemID.BURNT_SEATURTLE), Map.entry(ItemID.RAW_CAVE_EEL, ItemID.BURNT_CAVE_EEL),
		Map.entry(ItemID.RAW_MONKFISH, ItemID.BURNT_MONKFISH), Map.entry(ItemID.RAW_SHRIMP, ItemID.BURNT_SHRIMP),
		Map.entry(ItemID.RAW_DARK_CRAB, ItemID.BURNT_DARK_CRAB), Map.entry(ItemID.RAW_ANGLERFISH, ItemID.BURNT_ANGLERFISH),
		Map.entry(ItemID.RAW_SWORDTIP_SQUID, ItemID.BURNT_SWORDTIP_SQUID), Map.entry(ItemID.RAW_JUMBO_SQUID, ItemID.BURNT_JUMBO_SQUID),
		Map.entry(ItemID.RAW_GIANT_KRILL, ItemID.BURNT_GIANT_KRILL), Map.entry(ItemID.RAW_HADDOCK, ItemID.BURNT_HADDOCK),
		Map.entry(ItemID.RAW_YELLOWFIN, ItemID.BURNT_YELLOWFIN), Map.entry(ItemID.RAW_HALIBUT, ItemID.BURNT_HALIBUT),
		Map.entry(ItemID.RAW_BLUEFIN, ItemID.BURNT_BLUEFIN), Map.entry(ItemID.RAW_MARLIN, ItemID.BURNT_MARLIN),
		Map.entry(ItemID.TBWT_RAW_KARAMBWAN, ItemID.TBWT_BURNT_KARAMBWAN),
		Map.entry(ItemID.HUNTING_RAW_FISH_SPECIAL, ItemID.HUNTING_RAW_FISH_SPECIAL_BURNT),
		Map.entry(ItemID.RAW_BEEF, ItemID.BURNT_MEAT), Map.entry(ItemID.RAW_RAT_MEAT, ItemID.BURNT_MEAT),
		Map.entry(ItemID.RAW_BEAR_MEAT, ItemID.BURNT_MEAT), Map.entry(ItemID.RAW_CHICKEN, ItemID.BURNT_CHICKEN),
		Map.entry(ItemID.RAW_TBONE_STEAK, ItemID.TBONE_STEAK_BURNED),
		Map.entry(ItemID.RAW_BEEF_UNDEAD, ItemID.BURNT_MEAT), Map.entry(ItemID.RAW_CHICKEN_UNDEAD, ItemID.BURNT_CHICKEN),
		Map.entry(ItemID.SWEETCORN, ItemID.SWEETCORN_BURNT),
		Map.entry(ItemID.UNCOOKED_STEW, ItemID.BURNT_STEW), Map.entry(ItemID.UNCOOKED_CURRY, ItemID.BURNT_CURRY),
		Map.entry(ItemID.BOWL_EGG_RAW, ItemID.BOWL_EGG_BURNT), Map.entry(ItemID.BOWL_ONION, ItemID.BOWL_ONION_BURNT),
		Map.entry(ItemID.BOWL_MUSHROOM_RAW, ItemID.BOWL_MUSHROOM_BURNT),
		Map.entry(ItemID.GAUNTLET_RAW_FOOD, ItemID.GAUNTLET_BURNT_FOOD),
		Map.entry(ItemID.HUNDRED_PIRATE_GIANT_CRAB_MEAT, ItemID.HUNDRED_PIRATE_BURNED_GIANT_CRAB_MEAT),
		Map.entry(ItemID.HUNDRED_PIRATE_RAW_FISHCAKE, ItemID.HUNDRED_PIRATE_BURNED_FISHCAKE),
		Map.entry(ItemID.SNAIL_CORPSE1, ItemID.BURNT_SNAIL), Map.entry(ItemID.SNAIL_CORPSE2, ItemID.BURNT_SNAIL),
		Map.entry(ItemID.SNAIL_CORPSE3, ItemID.BURNT_SNAIL), Map.entry(ItemID.WRAPPED_OOMLIE, ItemID.BURNT_OOMLIE),
		Map.entry(ItemID.TBW_SPIDER_ON_STICK_RAW, ItemID.TBW_SPIDER_ON_STICK_BURNT),
		Map.entry(ItemID.TBW_SPIDER_ON_SHAFT_RAW, ItemID.TBW_SPIDER_ON_SHAFT_BURNT),
		// Officially the burnt skewered rabbit, but it's the right look.
		Map.entry(ItemID.RAW_RABBIT, ItemID.SPIT_BURNED_RABBIT_MEAT),
		Map.entry(ItemID.RAW_UGTHANKI_MEAT, ItemID.BURNT_MEAT), Map.entry(ItemID.YAK_MEAT_RAW, ItemID.BURNT_MEAT),
		Map.entry(ItemID.RAW_BOAR_MEAT, ItemID.BURNT_MEAT), Map.entry(ItemID.RAW_IMPALER_MEAT, ItemID.BURNT_MEAT),
		// The "Burnt fish" items, one per group of fish.
		Map.entry(ItemID.RAW_ANCHOVIES, ItemID.BURNTFISH1), Map.entry(ItemID.RAW_SARDINE, ItemID.BURNTFISH5),
		Map.entry(ItemID.RAW_HERRING, ItemID.BURNTFISH3), Map.entry(ItemID.RAW_MACKEREL, ItemID.BURNTFISH3),
		Map.entry(ItemID.RAW_TROUT, ItemID.BURNTFISH2), Map.entry(ItemID.RAW_SALMON, ItemID.BURNTFISH2),
		Map.entry(ItemID.RAW_PIKE, ItemID.BURNTFISH2), Map.entry(ItemID.RAW_COD, ItemID.BURNTFISH2),
		Map.entry(ItemID.RAW_GIANT_CARP, ItemID.BURNTFISH2), Map.entry(ItemID.RAW_TUNA, ItemID.BURNTFISH4),
		Map.entry(ItemID.RAW_BASS, ItemID.BURNTFISH4),
		Map.entry(ItemID._100_JUBBLY_MEAT_RAW, ItemID._100_JUBBLY_MEAT_BURNED), Map.entry(ItemID.MORT_SLIMEY_EEL, ItemID.BURNT_EEL),
		Map.entry(ItemID.RAW_RED_CRAB_MEAT, ItemID.BURNT_CRAB_MEAT), Map.entry(ItemID.RAW_BLUE_CRAB_MEAT, ItemID.BURNT_CRAB_MEAT),
		Map.entry(ItemID.RAW_RAINBOW_CRAB_MEAT, ItemID.BURNT_RAINBOW_CRAB_MEAT),
		Map.entry(ItemID.HUNTINGBEAST_WILD_MEAT, ItemID.BURNT_KEBBIT), Map.entry(ItemID.HUNTINGBEAST_BARBED_MEAT, ItemID.BURNT_KEBBIT),
		Map.entry(ItemID.HUNTINGBEAST_SPEEDY2_MEAT, ItemID.BURNT_KEBBIT), Map.entry(ItemID.HUNTING_FENNECFOX_MEAT, ItemID.BURNT_FOXMEAT),
		Map.entry(ItemID.HUNTING_ANTELOPESUN_MEAT, ItemID.BURNT_ANTELOPE), Map.entry(ItemID.HUNTING_ANTELOPEMOON_MEAT, ItemID.BURNT_ANTELOPE),
		Map.entry(ItemID.HUNTING_GRAAHK_MEAT, ItemID.BURNT_LARGEBEAST), Map.entry(ItemID.HUNTING_LARUPIA_MEAT, ItemID.BURNT_LARGEBEAST),
		Map.entry(ItemID.HUNTING_KYATT_MEAT, ItemID.BURNT_LARGEBEAST),
		Map.entry(ItemID.UNCOOKED_REDBERRY_PIE, ItemID.BURNT_PIE), Map.entry(ItemID.UNCOOKED_MEAT_PIE, ItemID.BURNT_PIE),
		Map.entry(ItemID.UNCOOKED_MUD_PIE, ItemID.BURNT_PIE), Map.entry(ItemID.UNCOOKED_APPLE_PIE, ItemID.BURNT_PIE),
		Map.entry(ItemID.UNCOOKED_GARDEN_PIE, ItemID.BURNT_PIE), Map.entry(ItemID.UNCOOKED_FISH_PIE, ItemID.BURNT_PIE),
		Map.entry(ItemID.UNCOOKED_BOTANICAL_PIE, ItemID.BURNT_PIE), Map.entry(ItemID.UNCOOKED_MUSHROOM_PIE, ItemID.BURNT_PIE),
		Map.entry(ItemID.UNCOOKED_ADMIRAL_PIE, ItemID.BURNT_PIE), Map.entry(ItemID.UNCOOKED_DRAGONFRUIT_PIE, ItemID.BURNT_PIE),
		Map.entry(ItemID.UNCOOKED_WILD_PIE, ItemID.BURNT_PIE), Map.entry(ItemID.UNCOOKED_SUMMER_PIE, ItemID.BURNT_PIE),
		Map.entry(ItemID.BREAD_DOUGH, ItemID.BURNT_BREAD), Map.entry(ItemID.UNCOOKED_CAKE, ItemID.BURNT_CAKE),
		Map.entry(ItemID.UNCOOKED_PIZZA, ItemID.BURNT_PIZZA), Map.entry(ItemID.POTATO, ItemID.POTATO_BURNT)
	);

	private static final Set<Integer> RAW_FOOD_ITEM_IDS = COOKED_BY_RAW.keySet();

	// Meats a range can also dry into sinew.
	private static final Set<Integer> SINEW_MEATS = Set.of(ItemID.RAW_BEEF, ItemID.RAW_BEAR_MEAT, ItemID.RAW_BOAR_MEAT,
		ItemID.RAW_IMPALER_MEAT);

	// These only bake on a range, not on a fire, and go in its oven if it has an open one.
	private static final Set<Integer> BAKED_ITEM_IDS = Set.of(
		ItemID.UNCOOKED_REDBERRY_PIE, ItemID.UNCOOKED_MEAT_PIE, ItemID.UNCOOKED_MUD_PIE, ItemID.UNCOOKED_APPLE_PIE,
		ItemID.UNCOOKED_GARDEN_PIE, ItemID.UNCOOKED_FISH_PIE, ItemID.UNCOOKED_BOTANICAL_PIE, ItemID.UNCOOKED_MUSHROOM_PIE,
		ItemID.UNCOOKED_ADMIRAL_PIE, ItemID.UNCOOKED_DRAGONFRUIT_PIE, ItemID.UNCOOKED_WILD_PIE, ItemID.UNCOOKED_SUMMER_PIE,
		ItemID.BREAD_DOUGH, ItemID.UNCOOKED_PITTA_BREAD, ItemID.UNCOOKED_CAKE, ItemID.UNCOOKED_PIZZA,
		ItemID._100GUIDE_GUIDECAKE_UNCOOKED,
		ItemID.POTATO);

	// These also go in an open oven, but cook on anything.
	private static final Set<Integer> ROAST_ITEM_IDS = Set.of(ItemID.RAW_CHICKEN, ItemID.RAW_CHICKEN_UNDEAD, ItemID.RAW_RABBIT,
		ItemID.HUNTINGBEAST_WILD_MEAT, ItemID.HUNTINGBEAST_BARBED_MEAT, ItemID.HUNTINGBEAST_SPEEDY2_MEAT);

	// Whether an item is one of these raw foods, or what it cooks or burns into.
	private static boolean isAnyStageOf(Set<Integer> rawItemIds, int itemId)
	{
		return rawItemIds.stream().anyMatch(raw -> raw == itemId || COOKED_BY_RAW.get(raw) == itemId
			|| BURNT_BY_RAW.getOrDefault(raw, -1) == itemId);
	}

	// Things food can be used on that have neither a "Cook" option nor "fire" in their name.
	// POH_STOVE_6 is the POH steel range. The fancy range has a "Cook" option; the ovens aren't supported.
	private static final Set<Integer> OTHER_COOKING_OBJECTS = Set.of(ObjectID.TZHAAR_SULPHAR_VENT,
		ObjectID.POH_STOVE_6, ObjectID.POH_STOVE_6_POT, ObjectID.POH_STOVE_6_KETTLE);

	// POH firepits, which "fire" in their name would otherwise match.
	private static final Set<Integer> UNSUPPORTED_COOKING_OBJECTS = Set.of(ObjectID.POH_STOVE_1,
		ObjectID.POH_STOVE_2, ObjectID.POH_STOVE_2_KETTLE, ObjectID.POH_STOVE_3, ObjectID.POH_STOVE_3_KETTLE);

	// The POH steel and fancy ranges with a kettle on: the food goes beside it, not on its handle.
	private static final Set<Integer> KETTLE_RANGES = Set.of(ObjectID.POH_STOVE_6_KETTLE, ObjectID.POH_STOVE_7_KETTLE);
	// Grid size, in local units, for finding the free part of the hob.
	private static final int FREE_HOB_CELL = 4;
	// How far past the hob's edge the food may hang.
	private static final int FREE_HOB_EDGE_SLACK = 8;

	// The Tempoross shrine only cooks harpoonfish, on the fire in its front: the flat stone this high up.
	private static final int SHRINE = ObjectID.TEMPOROSS_SHRINE_FIRE;
	private static final int SHRINE_FIRE_HEIGHT = 72;

	// The Gauntlet's ranges: a cauldron with a grill across the middle, this high up.
	private static final Set<Integer> GAUNTLET_RANGES = Set.of(ObjectID.GAUNTLET_RANGE, ObjectID.GAUNTLET_RANGE_HM);
	private static final int GAUNTLET_GRILL_HEIGHT = 131;

	private static final Set<MenuAction> GAME_OBJECT_OPTIONS = EnumSet.of(
		MenuAction.GAME_OBJECT_FIRST_OPTION, MenuAction.GAME_OBJECT_SECOND_OPTION, MenuAction.GAME_OBJECT_THIRD_OPTION,
		MenuAction.GAME_OBJECT_FOURTH_OPTION, MenuAction.GAME_OBJECT_FIFTH_OPTION
	);

	// The dialog's food buttons, in hotkey order (1 = A).
	private static final int[] DIALOG_SLOTS = {
		InterfaceID.Skillmulti.A, InterfaceID.Skillmulti.B, InterfaceID.Skillmulti.C, InterfaceID.Skillmulti.D,
		InterfaceID.Skillmulti.E, InterfaceID.Skillmulti.F, InterfaceID.Skillmulti.G, InterfaceID.Skillmulti.H,
		InterfaceID.Skillmulti.I, InterfaceID.Skillmulti.J, InterfaceID.Skillmulti.K, InterfaceID.Skillmulti.L,
		InterfaceID.Skillmulti.M, InterfaceID.Skillmulti.N, InterfaceID.Skillmulti.O, InterfaceID.Skillmulti.P,
		InterfaceID.Skillmulti.Q, InterfaceID.Skillmulti.R
	};

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private KeyManager keyManager;

	@Inject
	private ImmersiveCookingConfig config;

	// Which item is drawn for a food; only the dev-only debug plugin changes it.
	IntUnaryOperator shownItem = IntUnaryOperator.identity();
	// How each item lies, by id; the debug plugin changes these while tuning.
	Map<Integer, FoodPose> poses = FoodPose.POSES;

	private RuneLiteObject foodObject;

	// The raw food being cooked, and the range it's on. Location can be set before the food is known.
	private int pendingCookItemId = -1;
	private LocalPoint pendingCookLocation;
	// Kept after a batch ends, as a fallback if a cook message arrives with no session.
	private LocalPoint lastCookLocation;
	// How high the food floats at the cook location; kept with lastCookLocation.
	private int cookHoverHeight = HOVER_HEIGHT;
	// Where baked food goes instead, on a range with an open oven; otherwise null.
	private LocalPoint ovenLocation;
	private int ovenHeight;
	// The middle of the range or fire, and half its size to the east and north.
	private LocalPoint cookObjectMiddle;
	private int cookObjectHalfEast;
	private int cookObjectHalfNorth;
	// The turn for something food only sits at the front of, like the shrine; otherwise null.
	private Integer cookFrontTurn;
	// Degrees the food is turned to look the same from whichever side the player cooks.
	private int sideTurn;
	// Food was used on the range from a distance; it shows once the player gets there.
	private boolean waitingForArrival = false;

	// Item shown on foodObject, or -1 if nothing (or it's shrinking away).
	private int displayedItemId = -1;

	private int hideAtTick = -1;
	private int showAtTick = -1;
	private int pendingShowItemId = -1;
	// A result reveal gets its own hide timer; a raw reveal stays until the next result.
	private boolean pendingShowIsResult = false;

	private int hoverPreviewItemId = -1;
	// Food to grow in once the current shrink-out finishes.
	private int pendingHoverSwapItemId = -1;

	// Catches the quantity dialog being closed with Escape before cooking starts.
	private boolean dialogSeenOpen = false;
	private boolean cookingAnimationSeen = false;
	private int dialogCloseCheckTick = -1;

	// Animation can blip off for a frame mid-batch, so a stop is confirmed a tick later.
	private int clearCheckTick = -1;

	// Lowercase raw, unprefixed and cooked names -> raw item id.
	private Map<String, List<Integer>> rawFoodByName;

	// The same chat line can arrive twice on one tick.
	private String lastChatMessage = "";
	private int lastChatMessageTick = -1;

	// SpotanimID.FORESTRY_CAMPFIRE_SMOKE_01's model and animation; model ids have no gamevals.
	private static final int SMOKE_MODEL = 49898;
	private static final int SMOKE_AMBIENT = 20;
	private static final int SMOKE_CONTRAST = 20;
	// The smoke's own grey; its embers (any more saturated face) are recoloured to it.
	private static final int SMOKE_GREY_HUE = 5;
	private static final int SMOKE_GREY_SATURATION = 1;

	private RuneLiteObject smokeObject;
	// Whether a deferred result reveal is a burn, for the smoke.
	private boolean pendingShowIsBurnt = false;

	private enum FadeState { NONE, IN, OUT }
	private FadeState fadeState = FadeState.NONE;
	private long fadeStartMs;
	private int fadeItemId = -1;

	// Only watches key presses; never consumes or sends input.
	private final KeyListener dialogHotkeyListener = new KeyListener()
	{
		@Override
		public void keyTyped(KeyEvent e)
		{
		}

		@Override
		public void keyPressed(KeyEvent e)
		{
			int slot = slotForKey(e.getKeyCode());
			if (slot != -1)
			{
				clientThread.invoke(() -> onDialogHotkey(slot));
			}
		}

		@Override
		public void keyReleased(KeyEvent e)
		{
		}
	};

	@Provides
	ImmersiveCookingConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(ImmersiveCookingConfig.class);
	}

	@Override
	protected void startUp()
	{
		foodObject = client.createRuneLiteObject();
		smokeObject = client.createRuneLiteObject();
		keyManager.registerKeyListener(dialogHotkeyListener);
	}

	@Override
	protected void shutDown()
	{
		keyManager.unregisterKeyListener(dialogHotkeyListener);
		clearCooking();
		lastCookLocation = null;
		fadeState = FadeState.NONE;
		foodObject.setActive(false);
		foodObject = null;
		smokeObject.setActive(false);
		smokeObject = null;
	}

	private void setCookLocation(int sceneX, int sceneY, int objectId)
	{
		TileObject object = findTileObject(sceneX, sceneY, objectId);
		cookObjectMiddle = object != null ? object.getLocalLocation() : LocalPoint.fromScene(sceneX, sceneY, client.getTopLevelWorldView());
		cookObjectHalfEast = Perspective.LOCAL_HALF_TILE_SIZE;
		cookObjectHalfNorth = Perspective.LOCAL_HALF_TILE_SIZE;
		if (object instanceof GameObject)
		{
			Point min = ((GameObject) object).getSceneMinLocation();
			Point max = ((GameObject) object).getSceneMaxLocation();
			cookObjectHalfEast *= max.getX() - min.getX() + 1;
			cookObjectHalfNorth *= max.getY() - min.getY() + 1;
		}
		Model model = object != null ? modelOf(object) : null;
		boolean shrine = objectId == SHRINE;
		boolean gauntlet = GAUNTLET_RANGES.contains(objectId);
		float[] spot = model != null && !shrine && !gauntlet ? findHob(model, KETTLE_RANGES.contains(objectId)) : null;
		boolean hob = spot != null;
		if (model != null && shrine)
		{
			spot = surfaceMiddle(model, -SHRINE_FIRE_HEIGHT);
		}
		else if (model != null && gauntlet)
		{
			spot = new float[]{0, 0, GAUNTLET_GRILL_HEIGHT};
		}
		// Diagonal objects are drawn turned further than their model is.
		int drawnTurn = object instanceof GameObject ? ((GameObject) object).getModelOrientation() : 0;
		if (model != null && spot == null)
		{
			spot = findTopSurface(model);
		}
		if (spot != null)
		{
			spot = turnSpot(spot, drawnTurn);
			pendingCookLocation = object.getLocalLocation().dx(Math.round(spot[0])).dy(Math.round(spot[1]));
			cookHoverHeight = Math.round(spot[2]);
		}
		else
		{
			pendingCookLocation = LocalPoint.fromScene(sceneX, sceneY, client.getTopLevelWorldView()).dx(EAST_OFFSET);
			cookHoverHeight = HOVER_HEIGHT;
		}
		cookFrontTurn = shrine && spot != null ? frontTurn(spot[0], spot[1]) : null;
		float[] oven = model != null ? findOven(model) : null;
		if (oven != null)
		{
			oven = turnSpot(oven, drawnTurn);
		}
		ovenLocation = oven != null ? object.getLocalLocation().dx(Math.round(oven[0])).dy(Math.round(oven[1])) : null;
		ovenHeight = oven != null ? Math.round(oven[2]) : 0;
		log.debug("Cook spot: object={}, found={}, offset={}, location={}, height={}, drawnTurn={}, oven={}", objectId,
			spot == null ? "nothing" : shrine ? "shrine" : gauntlet ? "gauntlet" : hob ? "hob" : "surface",
			spot == null ? "-" : Math.round(spot[0]) + "," + Math.round(spot[1]), pendingCookLocation, cookHoverHeight, drawnTurn,
			oven == null ? "none" : Math.round(oven[0]) + "," + Math.round(oven[1]) + " height " + ovenHeight);
		lastCookLocation = pendingCookLocation;
	}

	// A game object, or a floor decoration (like a sulphur vent), on the clicked tile.
	private TileObject findTileObject(int sceneX, int sceneY, int objectId)
	{
		Tile[][][] tiles = client.getTopLevelWorldView().getScene().getTiles();
		int plane = client.getTopLevelWorldView().getPlane();
		if (sceneX < 0 || sceneY < 0 || sceneX >= tiles[plane].length || sceneY >= tiles[plane][sceneX].length)
		{
			return null;
		}
		Tile tile = tiles[plane][sceneX][sceneY];
		if (tile == null)
		{
			return null;
		}
		for (GameObject object : tile.getGameObjects())
		{
			if (object != null && object.getId() == objectId)
			{
				return object;
			}
		}
		GroundObject ground = tile.getGroundObject();
		return ground != null && ground.getId() == objectId ? ground : null;
	}

	// The model as drawn in the scene, already turned the way the object faces. Animated objects (fires)
	// give their current frame.
	// Turns an {east, north, height} spot clockwise about the object's middle; 2048 is a full turn.
	static float[] turnSpot(float[] spot, int turn)
	{
		double angle = turn * Math.PI / 1024;
		float sin = (float) Math.sin(angle), cos = (float) Math.cos(angle);
		return new float[]{spot[0] * cos + spot[1] * sin, spot[1] * cos - spot[0] * sin, spot[2]};
	}

	// Degrees clockwise from south to a spot east and north of an object's middle.
	static int frontTurn(float east, float north)
	{
		return Math.floorMod((int) Math.round(Math.toDegrees(Math.atan2(-east, -north))), 360);
	}

	private static Model modelOf(TileObject object)
	{
		Renderable renderable = object instanceof GameObject ? ((GameObject) object).getRenderable()
			: object instanceof GroundObject ? ((GroundObject) object).getRenderable() : null;
		return renderable instanceof Model ? (Model) renderable : renderable != null ? renderable.getModel() : null;
	}

	// A face's area if it faces up (y points down), otherwise 0.
	private static float upArea(Model model, int face)
	{
		float[] x = model.getVerticesX();
		float[] y = model.getVerticesY();
		float[] z = model.getVerticesZ();
		int a = model.getFaceIndices1()[face];
		int b = model.getFaceIndices2()[face];
		int c = model.getFaceIndices3()[face];
		float ux = x[b] - x[a], uy = y[b] - y[a], uz = z[b] - z[a];
		float vx = x[c] - x[a], vy = y[c] - y[a], vz = z[c] - z[a];
		float nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx;
		float length = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
		return length > 0 && -ny / length >= UP_FACING ? length / 2 : 0;
	}

	private static int heightBucket(Model model, int face)
	{
		float[] y = model.getVerticesY();
		return Math.round((y[model.getFaceIndices1()[face]] + y[model.getFaceIndices2()[face]] + y[model.getFaceIndices3()[face]]) / 3 / 4) * 4;
	}

	// Ranges share red, upward-facing hob faces. Returns where the food sits, relative to the object's
	// middle, and how high: {east, north, height}, or null without a hob. The food goes over anything on the
	// hob (a pan or pot), level with its top, or a little above a bare hob. With besideKettle, it goes on
	// the free part of the hob instead.
	private static float[] findHob(Model model, boolean besideKettle)
	{
		short[] unlit = model.getUnlitFaceColors();
		int[] lit = model.getFaceColors1();
		float[] x = model.getVerticesX();
		float[] y = model.getVerticesY();
		float[] z = model.getVerticesZ();
		int[] a = model.getFaceIndices1();
		int[] b = model.getFaceIndices2();
		int[] c = model.getFaceIndices3();
		int faces = model.getFaceCount();

		// The hob's height: the height with the most red upward area.
		float[] redArea = new float[faces];
		Map<Integer, Float> redAreaByHeight = new HashMap<>();
		for (int f = 0; f < faces; f++)
		{
			int colour = unlit != null ? unlit[f] & 0xffff : lit[f];
			int hue = colour >> 10 & 63;
			if (colour < 0 || !(hue <= 2 || hue >= 62) || (colour >> 7 & 7) < 4)
			{
				continue;
			}
			redArea[f] = upArea(model, f);
			if (redArea[f] > 0)
			{
				redAreaByHeight.merge(heightBucket(model, f), redArea[f], Float::sum);
			}
		}
		if (redAreaByHeight.isEmpty())
		{
			return null;
		}
		int hobBucket = Collections.max(redAreaByHeight.entrySet(), Map.Entry.comparingByValue()).getKey();

		// The hob's middle, height and extent, from the red faces at that height only.
		float total = 0, sumX = 0, sumZ = 0, hobY = 0;
		float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, minZ = Float.MAX_VALUE, maxZ = -Float.MAX_VALUE;
		for (int f = 0; f < faces; f++)
		{
			if (redArea[f] == 0 || Math.abs(heightBucket(model, f) - hobBucket) > 4)
			{
				continue;
			}
			total += redArea[f];
			for (int v : new int[]{a[f], b[f], c[f]})
			{
				sumX += redArea[f] * x[v] / 3;
				sumZ += redArea[f] * z[v] / 3;
				hobY += redArea[f] * y[v] / 3;
				minX = Math.min(minX, x[v]);
				maxX = Math.max(maxX, x[v]);
				minZ = Math.min(minZ, z[v]);
				maxZ = Math.max(maxZ, z[v]);
			}
		}
		hobY /= total;
		if (besideKettle)
		{
			return findFreeHobSpot(model, minX, maxX, minZ, maxZ, hobY);
		}

		// Anything resting on it. Its top: any face centred over the hob and above it (a grate's bars reach past
		// the coals, a pan handle counts). Its middle: the upward faces wholly within the hob's extent.
		float onTotal = 0, onX = 0, onZ = 0, onTop = hobY;
		for (int f = 0; f < faces; f++)
		{
			float faceTop = Math.min(y[a[f]], Math.min(y[b[f]], y[c[f]]));
			float centreX = (x[a[f]] + x[b[f]] + x[c[f]]) / 3;
			float centreZ = (z[a[f]] + z[b[f]] + z[c[f]]) / 3;
			if (faceTop < hobY - 2 && centreX >= minX && centreX <= maxX && centreZ >= minZ && centreZ <= maxZ)
			{
				onTop = Math.min(onTop, faceTop);
			}

			boolean onHob = true;
			for (int v : new int[]{a[f], b[f], c[f]})
			{
				onHob &= x[v] >= minX - 4 && x[v] <= maxX + 4 && z[v] >= minZ - 4 && z[v] <= maxZ + 4 && y[v] < hobY - 2;
			}
			if (!onHob)
			{
				continue;
			}
			float faceArea = upArea(model, f);
			onTotal += faceArea;
			onX += faceArea * (x[a[f]] + x[b[f]] + x[c[f]]) / 3;
			onZ += faceArea * (z[a[f]] + z[b[f]] + z[c[f]]) / 3;
		}
		float height = Math.max(-hobY + BARE_HOB_CLEARANCE, -onTop);
		return onTotal > 0
			? new float[]{onX / onTotal, onZ / onTotal, height}
			: new float[]{sumX / total, sumZ / total, height};
	}

	// The hob spot furthest from anything standing on it (a kettle), kept near the hob. Returns
	// {east, north, height}.
	private static float[] findFreeHobSpot(Model model, float minX, float maxX, float minZ, float maxZ, float hobY)
	{
		float[] x = model.getVerticesX();
		float[] y = model.getVerticesY();
		float[] z = model.getVerticesZ();
		int[] a = model.getFaceIndices1();
		int[] b = model.getFaceIndices2();
		int[] c = model.getFaceIndices3();
		int columns = (int) Math.ceil((maxX - minX) / FREE_HOB_CELL) + 1;
		int rows = (int) Math.ceil((maxZ - minZ) / FREE_HOB_CELL) + 1;

		// Cells under any face that stands well above the hob (low burner rings don't count).
		boolean[][] covered = new boolean[columns][rows];
		boolean anyCovered = false;
		for (int f = 0; f < model.getFaceCount(); f++)
		{
			if (Math.min(y[a[f]], Math.min(y[b[f]], y[c[f]])) >= hobY - 8)
			{
				continue;
			}
			int fromColumn = Math.max(0, (int) ((Math.min(x[a[f]], Math.min(x[b[f]], x[c[f]])) - minX) / FREE_HOB_CELL));
			int toColumn = Math.min(columns - 1, (int) ((Math.max(x[a[f]], Math.max(x[b[f]], x[c[f]])) - minX) / FREE_HOB_CELL));
			int fromRow = Math.max(0, (int) ((Math.min(z[a[f]], Math.min(z[b[f]], z[c[f]])) - minZ) / FREE_HOB_CELL));
			int toRow = Math.min(rows - 1, (int) ((Math.max(z[a[f]], Math.max(z[b[f]], z[c[f]])) - minZ) / FREE_HOB_CELL));
			for (int i = fromColumn; i <= toColumn; i++)
			{
				for (int j = fromRow; j <= toRow; j++)
				{
					covered[i][j] = true;
					anyCovered = true;
				}
			}
		}

		float height = -hobY + BARE_HOB_CLEARANCE;
		if (!anyCovered)
		{
			return new float[]{(minX + maxX) / 2, (minZ + maxZ) / 2, height};
		}

		// Each free cell scores its distance to the nearest covered cell, capped by its distance to the edge.
		float bestScore = -1, bestX = (minX + maxX) / 2, bestZ = (minZ + maxZ) / 2;
		for (int i = 0; i < columns; i++)
		{
			for (int j = 0; j < rows; j++)
			{
				if (covered[i][j])
				{
					continue;
				}
				float nearest = Float.MAX_VALUE;
				for (int p = 0; p < columns; p++)
				{
					for (int q = 0; q < rows; q++)
					{
						if (covered[p][q])
						{
							nearest = Math.min(nearest, (float) Math.hypot(p - i, q - j) * FREE_HOB_CELL);
						}
					}
				}
				float cellX = minX + i * FREE_HOB_CELL;
				float cellZ = minZ + j * FREE_HOB_CELL;
				float edge = Math.min(Math.min(cellX - minX, maxX - cellX), Math.min(cellZ - minZ, maxZ - cellZ));
				float score = Math.min(nearest, edge + FREE_HOB_EDGE_SLACK);
				if (score > bestScore)
				{
					bestScore = score;
					bestX = cellX;
					bestZ = cellZ;
				}
			}
		}
		return new float[]{bestX, bestZ, height};
	}

	private static float middle(float[] values, int count)
	{
		float low = Float.MAX_VALUE, high = -Float.MAX_VALUE;
		for (int i = 0; i < count; i++)
		{
			low = Math.min(low, values[i]);
			high = Math.max(high, values[i]);
		}
		return (low + high) / 2;
	}

	// Without a hob (fires, plain ranges): over the highest flat surface with at least a quarter of the
	// largest one's area, so a small chimney top can't win. Returns {east, north, height}, or null.
	private static float[] findTopSurface(Model model)
	{
		int faces = model.getFaceCount();
		float[] area = new float[faces];
		Map<Integer, Float> areaByHeight = new HashMap<>();
		for (int f = 0; f < faces; f++)
		{
			area[f] = upArea(model, f);
			if (area[f] > 0)
			{
				areaByHeight.merge(heightBucket(model, f), area[f], Float::sum);
			}
		}
		float largest = areaByHeight.isEmpty() ? 0 : Collections.max(areaByHeight.values());
		if (largest < MIN_SURFACE_AREA)
		{
			// Only slivers, like flame tips on a fire with no logs: centre it, at a normal fire's height.
			return new float[]{middle(model.getVerticesX(), model.getVerticesCount()),
				middle(model.getVerticesZ(), model.getVerticesCount()), NO_SURFACE_HEIGHT};
		}
		int top = Integer.MAX_VALUE;
		for (Map.Entry<Integer, Float> entry : areaByHeight.entrySet())
		{
			if (entry.getValue() >= largest / 4 && entry.getKey() < top)
			{
				top = entry.getKey();
			}
		}

		return surfaceMiddle(model, top);
	}

	// The middle of the upward faces at a height (a heightBucket), as {east, north, height}, or null if there are none.
	private static float[] surfaceMiddle(Model model, int height)
	{
		float[] x = model.getVerticesX();
		float[] z = model.getVerticesZ();
		int[] a = model.getFaceIndices1();
		int[] b = model.getFaceIndices2();
		int[] c = model.getFaceIndices3();
		float total = 0, sumX = 0, sumZ = 0;
		for (int f = 0; f < model.getFaceCount(); f++)
		{
			float area = upArea(model, f);
			if (area > 0 && heightBucket(model, f) == height)
			{
				total += area;
				sumX += area * (x[a[f]] + x[b[f]] + x[c[f]]) / 3;
				sumZ += area * (z[a[f]] + z[b[f]] + z[c[f]]) / 3;
			}
		}
		return total > 0 ? new float[]{sumX / total, sumZ / total, -height + SURFACE_CLEARANCE} : null;
	}

	// An open oven: a flat floor with room above it, walls on three sides and one side open. What's above counts
	// whichever way it faces, as some ovens have no ceiling, only the range's top. Returns the middle of the floor,
	// {east, north, height}, or null.
	private static float[] findOven(Model model)
	{
		float[] x = model.getVerticesX();
		float[] y = model.getVerticesY();
		float[] z = model.getVerticesZ();
		int[] a = model.getFaceIndices1();
		int[] b = model.getFaceIndices2();
		int[] c = model.getFaceIndices3();

		// By height: area, area times middle x and z, then the lowest and highest x and z.
		Map<Integer, float[]> floors = new HashMap<>();
		for (int f = 0; f < model.getFaceCount(); f++)
		{
			float area = upArea(model, f);
			float middleX = (x[a[f]] + x[b[f]] + x[c[f]]) / 3;
			float middleY = (y[a[f]] + y[b[f]] + y[c[f]]) / 3;
			float middleZ = (z[a[f]] + z[b[f]] + z[c[f]]) / 3;
			if (area == 0)
			{
				continue;
			}
			float room = distanceToFace(model, middleX, middleY, middleZ, 0, -1, 0);
			if (room < MIN_OVEN_ROOM || room == Float.MAX_VALUE)
			{
				continue;
			}
			float[] floor = floors.computeIfAbsent(heightBucket(model, f), height -> new float[]{0, 0, 0,
				Float.MAX_VALUE, -Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE});
			floor[0] += area;
			floor[1] += area * middleX;
			floor[2] += area * middleZ;
			for (int v : new int[]{a[f], b[f], c[f]})
			{
				floor[3] = Math.min(floor[3], x[v]);
				floor[4] = Math.max(floor[4], x[v]);
				floor[5] = Math.min(floor[5], z[v]);
				floor[6] = Math.max(floor[6], z[v]);
			}
		}

		float[] best = null;
		float bestArea = MIN_OVEN_AREA;
		for (Map.Entry<Integer, float[]> entry : floors.entrySet())
		{
			float[] floor = entry.getValue();
			if (floor[0] < bestArea)
			{
				continue;
			}
			float middleX = floor[1] / floor[0], middleZ = floor[2] / floor[0];
			if (openSides(model, middleX, entry.getKey() - OVEN_WALL_HEIGHT, middleZ, (floor[4] - floor[3]) / 4, (floor[6] - floor[5]) / 4) == 1)
			{
				bestArea = floor[0];
				best = new float[]{middleX, middleZ, -entry.getKey() + OVEN_CLEARANCE};
			}
		}
		return best;
	}

	// How many of the four sides have nothing in the way, by most of five points around the given one (so a stray
	// spark doesn't count as a wall).
	private static int openSides(Model model, float x, float y, float z, float spreadX, float spreadZ)
	{
		float[][] points = {{0, 0}, {spreadX, 0}, {-spreadX, 0}, {0, spreadZ}, {0, -spreadZ}};
		int open = 0;
		for (int[] side : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}})
		{
			int clear = 0;
			for (float[] point : points)
			{
				if (distanceToFace(model, x + point[0], y, z + point[1], side[0], 0, side[1]) == Float.MAX_VALUE)
				{
					clear++;
				}
			}
			if (clear > points.length / 2)
			{
				open++;
			}
		}
		return open;
	}

	// How far it is from a point to the nearest face in a direction, whichever way the face points, or MAX_VALUE.
	private static float distanceToFace(Model model, float fromX, float fromY, float fromZ, int dirX, int dirY, int dirZ)
	{
		float[] x = model.getVerticesX();
		float[] y = model.getVerticesY();
		float[] z = model.getVerticesZ();
		int[] a = model.getFaceIndices1();
		int[] b = model.getFaceIndices2();
		int[] c = model.getFaceIndices3();
		float nearest = Float.MAX_VALUE;
		for (int f = 0; f < model.getFaceCount(); f++)
		{
			float ux = x[b[f]] - x[a[f]], uy = y[b[f]] - y[a[f]], uz = z[b[f]] - z[a[f]];
			float vx = x[c[f]] - x[a[f]], vy = y[c[f]] - y[a[f]], vz = z[c[f]] - z[a[f]];
			float px = dirY * vz - dirZ * vy, py = dirZ * vx - dirX * vz, pz = dirX * vy - dirY * vx;
			float det = ux * px + uy * py + uz * pz;
			if (Math.abs(det) < 0.001f)
			{
				continue;
			}
			float sx = fromX - x[a[f]], sy = fromY - y[a[f]], sz = fromZ - z[a[f]];
			float u = (sx * px + sy * py + sz * pz) / det;
			float qx = sy * uz - sz * uy, qy = sz * ux - sx * uz, qz = sx * uy - sy * ux;
			float v = (dirX * qx + dirY * qy + dirZ * qz) / det;
			float distance = (vx * qx + vy * qy + vz * qz) / det;
			// Past 1, to skip the face the point is on.
			if (u >= 0 && v >= 0 && u + v <= 1 && distance > 1)
			{
				nearest = Math.min(nearest, distance);
			}
		}
		return nearest;
	}

	@Subscribe
	public void onMenuOptionClicked(MenuOptionClicked event)
	{
		MenuAction action = event.getMenuAction();

		// Raw food used on the range.
		if (action == MenuAction.WIDGET_TARGET_ON_GAME_OBJECT)
		{
			Widget selectedWidget = client.getSelectedWidget();
			int itemId = selectedWidget != null ? selectedWidget.getItemId() : -1;
			if (!RAW_FOOD_ITEM_IDS.contains(itemId) || !isCookingObject(event.getId(), itemId))
			{
				return;
			}
			startCooking(itemId, event);
			return;
		}

		// "Cook-at" on the shrine cooks harpoonfish straight away, with no dialog.
		if (event.getId() == SHRINE && GAME_OBJECT_OPTIONS.contains(action) && "Cook-at".equalsIgnoreCase(event.getMenuOption()))
		{
			startCookingIfCarried(ItemID.TEMPOROSS_RAW_HARPOONFISH, event);
			return;
		}

		// "Cook" on the Gauntlet's ranges does the same with paddlefish.
		if (GAUNTLET_RANGES.contains(event.getId()) && GAME_OBJECT_OPTIONS.contains(action) && "Cook".equalsIgnoreCase(event.getMenuOption()))
		{
			startCookingIfCarried(ItemID.GAUNTLET_RAW_FOOD, event);
			return;
		}

		// Walking or interacting elsewhere before reaching the range cancels the cook.
		if (waitingForArrival && event.getWidget() == null && action != MenuAction.CANCEL)
		{
			log.debug("Clearing: left before reaching the range");
			clearCooking();
		}

		// "Cook" on the range: location known, food picked in the dialog.
		if (GAME_OBJECT_OPTIONS.contains(action) && "Cook".equalsIgnoreCase(event.getMenuOption()))
		{
			// A new session: the old batch's clean-up must not wipe this location later.
			if (pendingCookItemId != -1)
			{
				clearCooking();
			}
			setCookLocation(event.getParam0(), event.getParam1(), event.getId());
			hoverPreviewItemId = -1;
			log.debug("Cook clicked on range");
			return;
		}

		if (pendingCookItemId != -1 || pendingCookLocation == null)
		{
			return;
		}

		// A click in the dialog. Read the click's own text; the hover poll may lag a fast click.
		// Quantity buttons carry no food name, so fall back to the hovered one.
		int clickedItemId = parseFoodFromMenuText(event.getMenuOption(), event.getMenuTarget(), event.getWidget());
		int confirmedItemId = clickedItemId != -1 ? clickedItemId : hoverPreviewItemId;
		if (confirmedItemId != -1)
		{
			pendingCookItemId = confirmedItemId;
			log.debug("Confirmed via dialog click, itemId={}, pictured={}", pendingCookItemId, picturedItem(event.getWidget()));
			showModel(pendingCookItemId);
		}
	}

	private void startCookingIfCarried(int itemId, MenuOptionClicked event)
	{
		ItemContainer inventory = client.getItemContainer(InventoryID.INV);
		if (inventory != null && inventory.count(itemId) > 0)
		{
			startCooking(itemId, event);
		}
	}

	// Cooking a known food on the clicked object, shown once the player gets there.
	private void startCooking(int itemId, MenuOptionClicked event)
	{
		// Mid-batch the game keeps cooking the first food; chat messages resync if not.
		if (pendingCookItemId != -1 && pendingCookItemId != itemId)
		{
			return;
		}
		pendingCookItemId = itemId;
		setCookLocation(event.getParam0(), event.getParam1(), event.getId());
		if (isPlayerNear(pendingCookLocation))
		{
			showModel(itemId);
		}
		else
		{
			waitingForArrival = true;
		}
	}

	// Ranges have a "Cook" option; fires have none, so they're matched by name. A few others are listed.
	private boolean isCookingObject(int objectId, int itemId)
	{
		if (objectId == SHRINE)
		{
			return itemId == ItemID.TEMPOROSS_RAW_HARPOONFISH;
		}
		// Raw swamp paste only cooks on fires.
		boolean fireOnly = itemId == ItemID.RAWSWAMPPASTE;
		if (!fireOnly && OTHER_COOKING_OBJECTS.contains(objectId))
		{
			return true;
		}
		if (UNSUPPORTED_COOKING_OBJECTS.contains(objectId))
		{
			return false;
		}
		ObjectComposition object = client.getObjectDefinition(objectId);
		if (object.getImpostorIds() != null && object.getImpostor() != null)
		{
			object = object.getImpostor();
		}

		String[] actions = object.getActions();
		if (actions != null && !fireOnly)
		{
			for (String action : actions)
			{
				if ("Cook".equalsIgnoreCase(action))
				{
					return true;
				}
			}
		}

		String name = object.getName();
		boolean isFire = name != null && name.toLowerCase().contains("fire");
		log.debug("Use-on object: id={}, name={}, isFire={}", objectId, name, isFire);
		return isFire && !BAKED_ITEM_IDS.contains(itemId);
	}

	@Subscribe
	public void onClientTick(ClientTick event)
	{
		updateFade();

		if (pendingCookLocation == null)
		{
			return;
		}

		if (pendingCookItemId != -1)
		{
			if (!cookingAnimationSeen)
			{
				trackDialogClose();
			}
			return;
		}

		updateHoverPreview();
	}

	private void trackDialogClose()
	{
		if (!isSkillmultiDialogClosed())
		{
			dialogSeenOpen = true;
			dialogCloseCheckTick = -1;
		}
		else if (dialogSeenOpen && dialogCloseCheckTick == -1)
		{
			// The widget can flicker for a frame, so confirm on the next tick.
			dialogCloseCheckTick = client.getTickCount() + 1;
		}
	}

	private void updateHoverPreview()
	{
		int hoveredItemId = findHoveredFood();
		if (hoveredItemId == hoverPreviewItemId)
		{
			return;
		}
		hoverPreviewItemId = hoveredItemId;

		if (hoveredItemId == -1)
		{
			pendingHoverSwapItemId = -1;
			hideModel();
		}
		else if (foodObject.isActive())
		{
			// Something is showing or still shrinking: shrink it fully, then grow this one in.
			pendingHoverSwapItemId = hoveredItemId;
			hideModel();
		}
		else
		{
			showModel(hoveredItemId);
		}
	}

	// 1-9 on the main row or numpad pick the Nth button; space picks the only one.
	private static int slotForKey(int keyCode)
	{
		if (keyCode >= KeyEvent.VK_1 && keyCode <= KeyEvent.VK_9)
		{
			return keyCode - KeyEvent.VK_1;
		}
		if (keyCode >= KeyEvent.VK_NUMPAD1 && keyCode <= KeyEvent.VK_NUMPAD9)
		{
			return keyCode - KeyEvent.VK_NUMPAD1;
		}
		return keyCode == KeyEvent.VK_SPACE ? SPACE_SLOT : -1;
	}

	private void onDialogHotkey(int slot)
	{
		if (pendingCookLocation == null || pendingCookItemId != -1 || isSkillmultiDialogClosed())
		{
			return;
		}

		List<Integer> slotItemIds = readDialogSlots();
		log.debug("Dialog hotkey: slot={}, slots={}", slot, slotItemIds);
		if (slot == SPACE_SLOT)
		{
			if (slotItemIds.size() != 1)
			{
				return;
			}
			slot = 0;
		}
		if (slot >= slotItemIds.size() || slotItemIds.get(slot) == -1)
		{
			return;
		}

		pendingCookItemId = slotItemIds.get(slot);
		showModel(pendingCookItemId);
	}

	// Each visible button's food, read from its name (the same text the "Cook <food>" menu shows).
	// Unknown buttons (e.g. poison karambwan) stay as -1 so the hotkey numbering lines up.
	private List<Integer> readDialogSlots()
	{
		List<Integer> slotItemIds = new ArrayList<>();
		for (int componentId : DIALOG_SLOTS)
		{
			Widget slot = client.getWidget(componentId);
			if (slot == null || slot.isHidden())
			{
				continue;
			}
			slotItemIds.add(slot.getName() != null ? foodForLabel(slot.getName(), slot) : -1);
		}
		return slotItemIds;
	}

	private boolean isSkillmultiDialogClosed()
	{
		Widget universe = client.getWidget(InterfaceID.Skillmulti.UNIVERSE);
		return universe == null || universe.isHidden();
	}

	// The hovered "Cook <food>" menu entry names the food.
	private int findHoveredFood()
	{
		MenuEntry[] entries = client.getMenu().getMenuEntries();
		if (entries.length == 0)
		{
			return -1;
		}
		MenuEntry top = entries[entries.length - 1];
		return parseFoodFromMenuText(top.getOption(), top.getTarget(), top.getWidget());
	}

	private int parseFoodFromMenuText(String option, String target, Widget button)
	{
		return "Cook".equalsIgnoreCase(option) ? foodForLabel(target, button) : -1;
	}

	// Foods sharing the button's name are told apart by its picture, of the raw or cooked item.
	private int foodForLabel(String label, Widget button)
	{
		List<Integer> named = rawFoodByName().get(Text.removeTags(label).toLowerCase());
		int pictured = named != null && named.size() > 1 ? picturedItem(button) : -1;
		if (pictured != -1)
		{
			List<Integer> matching = foodsPictured(named, pictured);
			if (!matching.isEmpty())
			{
				return pickRawFood(matching);
			}
		}
		return pickRawFood(named);
	}

	static List<Integer> foodsPictured(List<Integer> rawItemIds, int pictured)
	{
		List<Integer> matching = new ArrayList<>();
		for (int rawItemId : rawItemIds)
		{
			if (rawItemId == pictured || COOKED_BY_RAW.get(rawItemId) == pictured)
			{
				matching.add(rawItemId);
			}
		}
		return matching;
	}

	// The item drawn on a dialog button, or -1.
	private static int picturedItem(Widget button)
	{
		Widget[] children = button != null ? button.getDynamicChildren() : null;
		if (children != null)
		{
			for (Widget child : children)
			{
				if (child != null && child.getItemId() > 0)
				{
					return child.getItemId();
				}
			}
		}
		return -1;
	}

	// Several raw foods can share a name (beef, rat and bear meat are all "Cooked meat"): the one already
	// cooking, or else the one in the inventory.
	private int pickRawFood(List<Integer> candidates)
	{
		if (candidates == null)
		{
			return -1;
		}
		if (candidates.contains(pendingCookItemId))
		{
			return pendingCookItemId;
		}
		ItemContainer inventory = client.getItemContainer(InventoryID.INV);
		for (int rawItemId : candidates)
		{
			if (inventory != null && inventory.count(rawItemId) > 0)
			{
				return rawItemId;
			}
		}
		return candidates.get(0);
	}

	private Map<String, List<Integer>> rawFoodByName()
	{
		if (rawFoodByName == null)
		{
			rawFoodByName = new HashMap<>();
			for (int rawItemId : RAW_FOOD_ITEM_IDS)
			{
				// The dialog says "Shark", not "Raw shark".
				String name = client.getItemDefinition(rawItemId).getName().toLowerCase();
				addRawFoodName(name, rawItemId);
				if (name.startsWith("raw ") || name.startsWith("uncooked "))
				{
					addRawFoodName(name.substring(name.indexOf(' ') + 1), rawItemId);
				}
				// Some foods, like karambwan, are labelled by what they cook into.
				int cookedItemId = COOKED_BY_RAW.get(rawItemId);
				addRawFoodName(client.getItemDefinition(cookedItemId).getName().toLowerCase(), rawItemId);
				if (cookedItemId == ItemID.SODA_ASH)
				{
					addRawFoodName("seaweed", rawItemId);
				}
				if (SINEW_MEATS.contains(rawItemId))
				{
					addRawFoodName("sinew", rawItemId);
				}
			}
		}
		return rawFoodByName;
	}

	private void addRawFoodName(String name, int rawItemId)
	{
		List<Integer> ids = rawFoodByName.computeIfAbsent(name, key -> new ArrayList<>());
		if (!ids.contains(rawItemId))
		{
			ids.add(rawItemId);
		}
	}

	// Longest match wins, so a short name inside a longer one can't take over.
	private int resolveFoodFromMessage(String message)
	{
		List<Integer> best = null;
		int bestLength = -1;
		for (Map.Entry<String, List<Integer>> entry : rawFoodByName().entrySet())
		{
			String name = entry.getKey();
			if (name.length() > bestLength && Pattern.compile("\\b" + Pattern.quote(name) + "\\b").matcher(message).find())
			{
				best = entry.getValue();
				bestLength = name.length();
			}
		}
		return pickRawFood(best);
	}

	@Subscribe
	public void onAnimationChanged(AnimationChanged event)
	{
		Actor actor = event.getActor();
		if (actor != client.getLocalPlayer())
		{
			return;
		}

		if (isCookingAnimation(actor.getAnimation()))
		{
			cookingAnimationSeen = true;
			clearCheckTick = -1;
			// Food used from a distance can show before the player is at their final side.
			if (updateSideTurn())
			{
				refreshFood();
			}
		}
		else if (cookingAnimationSeen)
		{
			clearCheckTick = client.getTickCount() + 1;
		}
		else if (pendingCookItemId != -1)
		{
			log.debug("Not a cooking animation: {}", actor.getAnimation());
		}
	}

	private boolean isPlayerNear(LocalPoint location)
	{
		Actor localPlayer = client.getLocalPlayer();
		return location != null && localPlayer != null
			&& localPlayer.getLocalLocation().distanceTo(location) <= NEAR_RANGE_DISTANCE;
	}

	// Matches the food to the side the player is on now. Returns whether that changed it.
	private boolean updateSideTurn()
	{
		Actor localPlayer = client.getLocalPlayer();
		if (localPlayer == null || cookObjectMiddle == null)
		{
			return false;
		}
		LocalPoint player = localPlayer.getLocalLocation();
		int turn = cookFrontTurn != null ? cookFrontTurn : sideTurn(player.getX() - cookObjectMiddle.getX(), player.getY() - cookObjectMiddle.getY(),
			cookObjectHalfEast, cookObjectHalfNorth);
		boolean changed = turn != sideTurn;
		sideTurn = turn;
		return changed;
	}

	// Foods are posed for a player south of the range, facing north. From another side, they turn clockwise
	// by as much as the player has. Takes how far east and north of the range's middle the player is.
	static int sideTurn(int east, int north, int halfEast, int halfNorth)
	{
		if (Math.abs(east) - halfEast > Math.abs(north) - halfNorth)
		{
			return east < 0 ? 90 : 270;
		}
		return north > 0 ? 180 : 0;
	}

	// Local coordinates shift when a new region loads, so the stored range location goes stale.
	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		if (event.getGameState() == GameState.LOADING)
		{
			lastCookLocation = null;
		}
	}

	private static boolean isCookingAnimation(int animation)
	{
		// Fires use their own animation.
		return animation == AnimationID.HUMAN_COOKING || animation == AnimationID.HUMAN_COOKING_LOOP
			|| animation == AnimationID.HUMAN_FIRECOOKING || animation == AnimationID.HUMAN_COOKING_WALKMERGE_NORESTART;
	}

	@Subscribe
	public void onChatMessage(ChatMessage event)
	{
		// Results are SPAM, out-of-food is GAMEMESSAGE or MESBOX. Player chat is ignored.
		ChatMessageType type = event.getType();
		if (type != ChatMessageType.SPAM && type != ChatMessageType.GAMEMESSAGE && type != ChatMessageType.MESBOX)
		{
			return;
		}

		String message = event.getMessage().toLowerCase();
		int tick = client.getTickCount();
		if (message.equals(lastChatMessage) && tick == lastChatMessageTick)
		{
			return;
		}
		lastChatMessage = message;
		lastChatMessageTick = tick;

		if (message.contains("haven't got anything to cook") || message.contains("don't have any more")
			|| message.contains("don't feel that would be useful"))
		{
			if (pendingCookLocation == null)
			{
				return;
			}
			log.debug("Clearing: can't cook, message={}", message);
			clearCooking();
			return;
		}

		// Matched precisely: "You eat the shark.", "Are you sure you wish to cook..." and
		// "The fire burns out" would otherwise pass as results.
		boolean burnt = message.startsWith("you accidentally") || message.startsWith("you burn the mushroom");
		// Only while cooking seaweed: making glass mentions soda ash too.
		boolean makingSodaAsh = Integer.valueOf(ItemID.SODA_ASH).equals(COOKED_BY_RAW.get(pendingCookItemId));
		boolean sinew = message.startsWith("you dry a piece of meat");
		boolean cooked = sinew || message.startsWith("you successfully cook") || message.startsWith("you successfully bake")
			|| message.startsWith("you successfully scramble") || message.startsWith("you successfully fry")
			|| message.startsWith("you manage to cook") || message.startsWith("you cook ") || message.startsWith("you roast a")
			|| message.startsWith("you warm the paste") || makingSodaAsh && message.contains("soda ash")
			// Undead meat: "The undead beef is now cooked, but it may not be good to eat."
			|| message.startsWith("the undead") && message.contains("is now cooked");
		if (!burnt && !cooked)
		{
			if (pendingCookItemId != -1)
			{
				log.debug("Not a cook result: {}", message);
			}
			return;
		}
		log.debug("Cook result message: {}", message);

		// The message names the food the game actually cooked; trust it over our tracking.
		int resolvedItemId = resolveFoodFromMessage(message);

		// Cooking with no session (it was cleared, or the start was missed): pick the last range back up.
		if (pendingCookLocation == null)
		{
			if (resolvedItemId == -1 || !isPlayerNear(lastCookLocation))
			{
				return;
			}
			log.debug("Resuming at last range from chat");
			pendingCookLocation = lastCookLocation;
		}
		if (resolvedItemId != -1 && resolvedItemId != pendingCookItemId)
		{
			log.debug("Resyncing food from chat: was={}, now={}", pendingCookItemId, resolvedItemId);
			pendingCookItemId = resolvedItemId;
			cookingAnimationSeen = true;
		}

		if (pendingCookItemId == -1)
		{
			return;
		}

		Integer resultItemId = burnt ? BURNT_BY_RAW.get(pendingCookItemId)
			: sinew ? Integer.valueOf(ItemID.XBOWS_SINEW) : COOKED_BY_RAW.get(pendingCookItemId);
		if (resultItemId == null)
		{
			// No burnt model for this food.
			playSmoke(pendingCookItemId);
			hideModel();
			scheduleNextRaw();
		}
		else if (displayedItemId == pendingCookItemId)
		{
			showResult(resultItemId, burnt);
		}
		else
		{
			// The raw food isn't up yet (previous result still cycling, or we only just learned
			// the food). Show it for a beat first.
			showModel(pendingCookItemId);
			pendingShowItemId = resultItemId;
			pendingShowIsResult = true;
			pendingShowIsBurnt = burnt;
			showAtTick = tick + 1;
		}
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		int tick = client.getTickCount();

		// Large ranges can leave the player further than NEAR_RANGE_DISTANCE, so the dialog or animation also counts.
		if (waitingForArrival && (isPlayerNear(pendingCookLocation) || cookingAnimationSeen || !isSkillmultiDialogClosed()))
		{
			showModel(pendingCookItemId);
		}

		if (clearCheckTick != -1 && tick >= clearCheckTick)
		{
			clearCheckTick = -1;
			Actor localPlayer = client.getLocalPlayer();
			if (localPlayer == null || !isCookingAnimation(localPlayer.getAnimation()))
			{
				log.debug("Clearing: cook animation stopped, itemId={}", pendingCookItemId);
				clearCooking();
			}
		}

		if (dialogCloseCheckTick != -1 && tick >= dialogCloseCheckTick)
		{
			dialogCloseCheckTick = -1;
			if (!cookingAnimationSeen && isSkillmultiDialogClosed())
			{
				log.debug("Clearing: dialog closed before cooking, itemId={}", pendingCookItemId);
				clearCooking();
			}
		}

		if (showAtTick != -1 && tick >= showAtTick)
		{
			showAtTick = -1;
			if (pendingShowIsResult)
			{
				showResult(pendingShowItemId, pendingShowIsBurnt);
			}
			else if (hasRawFoodLeft())
			{
				showModel(pendingShowItemId);
			}
			else
			{
				// The animation keeps going after the last food, so the inventory decides.
				clearCooking();
			}
		}

		if (hideAtTick != -1 && tick >= hideAtTick)
		{
			hideAtTick = -1;
			hideModel();
			scheduleNextRaw();
		}
	}

	private void scheduleNextRaw()
	{
		pendingShowItemId = pendingCookItemId;
		pendingShowIsResult = false;
		showAtTick = client.getTickCount() + GAP_TICKS;
	}

	private boolean hasRawFoodLeft()
	{
		ItemContainer inventory = client.getItemContainer(InventoryID.INV);
		return inventory != null && inventory.count(pendingCookItemId) > 0;
	}

	private void clearCooking()
	{
		pendingHoverSwapItemId = -1;
		waitingForArrival = false;
		hideModel();
		pendingCookItemId = -1;
		pendingCookLocation = null;
		hoverPreviewItemId = -1;
		hideAtTick = -1;
		showAtTick = -1;
		pendingShowItemId = -1;
		pendingShowIsResult = false;
		dialogSeenOpen = false;
		cookingAnimationSeen = false;
		clearCheckTick = -1;
		dialogCloseCheckTick = -1;
	}

	private void showResult(int resultItemId, boolean burnt)
	{
		showModel(resultItemId);
		hideAtTick = client.getTickCount() + RESULT_DISPLAY_TICKS;
		if (burnt)
		{
			playSmoke(resultItemId);
		}
	}

	// The smoke's orange embers (any face more saturated than its grey) go its grey, keeping their lightness.
	private static ModelData greyEmbers(ModelData smoke)
	{
		ModelData result = smoke.cloneColors();
		short[] colors = result.getFaceColors();
		for (int face = 0; face < colors.length; face++)
		{
			if (((colors[face] >> 7) & 7) > SMOKE_GREY_SATURATION)
			{
				colors[face] = (short) (SMOKE_GREY_HUE << 10 | SMOKE_GREY_SATURATION << 7 | colors[face] & 127);
			}
		}
		return result;
	}

	private void playSmoke(int itemId)
	{
		if (needsOven(shownItem.applyAsInt(itemId)))
		{
			return;
		}
		ModelData modelData = client.loadModelData(SMOKE_MODEL);
		if (modelData == null)
		{
			return;
		}
		// Same lighting the client gives spot animations.
		smokeObject.setModel(greyEmbers(modelData).light(SMOKE_AMBIENT + 64, SMOKE_CONTRAST + 850, -30, -50, -30));
		RuneLiteObject smoke = smokeObject;
		smokeObject.setAnimationController(new AnimationController(client, AnimationID.FORESTRY_CAMPFIRE)
			.setOnFinished(controller -> smoke.setActive(false)));
		placeAtCookSpot(smokeObject, itemId);
		smokeObject.setActive(true);
	}

	// Baked food on a range without an open oven, when the setting hides it there.
	private boolean needsOven(int itemId)
	{
		return config.hideWithoutOven() && ovenLocation == null && isAnyStageOf(BAKED_ITEM_IDS, itemId);
	}

	private void placeAtCookSpot(RuneLiteObject object, int itemId)
	{
		int drawnItemId = shownItem.applyAsInt(itemId);
		boolean inOven = ovenLocation != null
			&& (isAnyStageOf(BAKED_ITEM_IDS, drawnItemId) || isAnyStageOf(ROAST_ITEM_IDS, drawnItemId));
		object.setLocation(inOven ? ovenLocation : pendingCookLocation, client.getTopLevelWorldView().getPlane());
		object.setZ(object.getZ() - (inOven ? ovenHeight : cookHoverHeight));
	}

	private void showModel(int itemId)
	{
		updateSideTurn();
		log.debug("showModel: itemId={}, sideTurn={}", itemId, sideTurn);
		waitingForArrival = false;
		hideAtTick = -1;
		showAtTick = -1;
		pendingHoverSwapItemId = -1;
		boolean wasAlreadyVisible = foodObject.isActive();
		displayedItemId = itemId;

		placeAtCookSpot(foodObject, itemId);

		// Swapping what's already on screen (raw -> result) is instant; a fresh appearance pops in.
		if (wasAlreadyVisible)
		{
			fadeState = FadeState.NONE;
			foodObject.setModel(buildItemModel(itemId, MODEL_SCALE));
		}
		else
		{
			foodObject.setModel(buildItemModel(itemId, MIN_SCALE_PERCENT));
			fadeItemId = itemId;
			fadeState = FadeState.IN;
			fadeStartMs = System.currentTimeMillis();
		}
		foodObject.setActive(true);
	}

	private void hideModel()
	{
		// Nothing showing, or already shrinking - restarting would freeze the shrink mid-way.
		if (displayedItemId == -1)
		{
			return;
		}

		long now = System.currentTimeMillis();
		// Mid grow-in, shrink from the current size: skip the part of the shrink that's bigger.
		long skippedMs = fadeState == FadeState.IN ? FADE_DURATION_MS - Math.min(FADE_DURATION_MS, now - fadeStartMs) : 0;

		fadeItemId = displayedItemId;
		displayedItemId = -1;
		fadeState = FadeState.OUT;
		fadeStartMs = now - skippedMs;
	}

	private void updateFade()
	{
		if (fadeState == FadeState.NONE)
		{
			return;
		}

		float progress = Math.min(1f, (System.currentTimeMillis() - fadeStartMs) / (float) FADE_DURATION_MS);
		float t = fadeState == FadeState.IN ? progress : (1f - progress);
		int scalePercent = Math.max(MIN_SCALE_PERCENT, (int) (t * MODEL_SCALE));
		foodObject.setModel(buildItemModel(fadeItemId, scalePercent));

		if (progress < 1f)
		{
			return;
		}

		FadeState finished = fadeState;
		fadeState = FadeState.NONE;
		if (finished == FadeState.OUT)
		{
			foodObject.setActive(false);
			if (pendingHoverSwapItemId != -1 && pendingCookLocation != null)
			{
				showModel(pendingHoverSwapItemId);
			}
			pendingHoverSwapItemId = -1;
		}
	}

	// Redraws the food on show, after shownItem or poses change. A fade redraws it anyway.
	void refreshFood()
	{
		if (displayedItemId != -1 && fadeState == FadeState.NONE)
		{
			placeAtCookSpot(foodObject, displayedItemId);
			foodObject.setModel(buildItemModel(displayedItemId, MODEL_SCALE));
		}
	}

	private Model buildItemModel(int foodItemId, int scalePercent)
	{
		int itemId = shownItem.applyAsInt(foodItemId);
		if (needsOven(itemId))
		{
			return null;
		}
		ItemComposition itemComposition = client.getItemDefinition(itemId);
		// loadModelData returns a shared instance, so clone before mutating. Colours/textures are only
		// cloned when replaced, since cloning a null array throws.
		ModelData loaded = client.loadModelData(itemComposition.getInventoryModel());
		// A model that fails to load shows nothing rather than throwing every frame.
		if (loaded == null)
		{
			return null;
		}
		ModelData modelData = loaded.cloneVertices();

		short[] colorToReplace = itemComposition.getColorToReplace();
		short[] colorToReplaceWith = itemComposition.getColorToReplaceWith();
		if (colorToReplace != null)
		{
			modelData = modelData.cloneColors();
			for (int i = 0; i < colorToReplace.length; i++)
			{
				modelData = modelData.recolor(colorToReplace[i], colorToReplaceWith[i]);
			}
		}

		short[] textureToReplace = itemComposition.getTextureToReplace();
		short[] textureToReplaceWith = itemComposition.getTextureToReplaceWith();
		if (textureToReplace != null)
		{
			modelData = modelData.cloneTextures();
			for (int i = 0; i < textureToReplace.length; i++)
			{
				modelData = modelData.retexture(textureToReplace[i], textureToReplaceWith[i]);
			}
		}

		int scale = MEAT_MODEL_ITEMS.contains(itemId) ? scalePercent * MEAT_SCALE_PERCENT / 100 : scalePercent;
		FoodPose pose = poses.getOrDefault(itemId, FoodPose.PLAIN);
		int posedScale = Math.max(1, Math.round(scale * pose.sizePercent / 100));
		modelData = modelData.scale(posedScale, posedScale, posedScale);
		pose.apply(modelData.getVerticesX(), modelData.getVerticesY(), modelData.getVerticesZ(), modelData.getVerticesCount(),
			scalePercent / (float) MODEL_SCALE, sideTurn);
		return modelData.light();
	}
}
