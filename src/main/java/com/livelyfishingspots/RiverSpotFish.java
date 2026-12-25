package com.livelyfishingspots;

import com.livelyfishingspots.FishModels.Look;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.IntPredicate;
import java.util.stream.IntStream;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Actor;
import net.runelite.api.AnimationController;
import net.runelite.api.Client;
import net.runelite.api.ItemContainer;
import net.runelite.api.Model;
import net.runelite.api.ModelData;
import net.runelite.api.NPC;
import net.runelite.api.Perspective;
import net.runelite.api.Player;
import net.runelite.api.RuneLiteObject;
import net.runelite.api.SceneTileModel;
import net.runelite.api.SceneTilePaint;
import net.runelite.api.Tile;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.AnimationID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.gameval.NpcID;
import net.runelite.client.util.Text;

/**
 * Fish swimming down rivers along hand-picked routes, in small groups that keep apart, line up and stay
 * together (Couzin's zones). One fixed shoal per route; fish grow in at the start and shrink away at the
 * end. While the player fishes a spot, passing fish circle it.
 */
@Slf4j
final class RiverSpotFish
{
	// Rainbow fish: the odd group (never solo), drawn to a circle only by lure with stripy feathers.
	private static final int RAINBOW = ItemID.HUNTING_RAW_FISH_SPECIAL;
	// Share of groups that are rainbow fish, and the other kinds' weights against each other (tuning spinners).
	static double RAINBOW_SHARE = 0.07;
	static final Map<Integer, Integer> WEIGHTS = new HashMap<>();
	// Lure/bait spots: trout, salmon, pike and the odd rainbow fish.
	private static final int[] LURE_FISH = {ItemID.RAW_TROUT, ItemID.RAW_SALMON, ItemID.RAW_PIKE, RAINBOW};
	// Barbarian spots: leaping trout, salmon and sturgeon.
	private static final int[] LEAPING_FISH = {ItemID.BRUT_SPAWNING_TROUT, ItemID.BRUT_SPAWNING_SALMON, ItemID.BRUT_STURGEON};
	// Sturgeon: always alone, never in a school; and with see-through water, as deep as fish go.
	private static final int STURGEON = ItemID.BRUT_STURGEON;
	// Loners circling a spot: at most this many of each at once.
	static final Map<Integer, Integer> RING_MOST = Map.of(STURGEON, 2, ItemID.RAW_SHARK, 2, ItemID.RAW_SWORDFISH, 3);
	// With see-through water, these kinds' depths as shares of the deepest: leaping trout shallowest, salmon deeper,
	// sturgeon deepest; shore shrimps and anchovies shallow. Other kinds anywhere.
	private static final Map<Integer, double[]> DEPTHS = Map.of(ItemID.BRUT_SPAWNING_TROUT, new double[]{0, 0.4},
		ItemID.BRUT_SPAWNING_SALMON, new double[]{0.3, 0.7}, STURGEON, new double[]{1, 1},
		FishModels.SHORE_SHRIMP, new double[]{0, 0.3}, FishModels.SHORE_ANCHOVIES, new double[]{0, 0.3});
	// Leaping trout on a lake head for one of its hiding spots (marks near reeds and lilies) this share of the times
	// they, or a school they're in, pick somewhere new; a school's trout break off to go.
	private static final double LAKE_HIDE_CHANCE = 0.5;
	// Trout pausing at a hiding spot pause this many times longer.
	private static final double LAKE_HIDE_PAUSE = 3;
	private static final double[] ANY_DEPTH = {0, 1};
	// With see-through water, roaming karambwan swim at least KARAMBWAN_DEEPER under; fish kept all under sit their
	// model's height past their sink plus ALL_UNDER_CLEAR, a spot's own karambwan up to HOME_KARAMBWAN_DEEPEST more.
	private static final int KARAMBWAN_DEEPER = 50;
	private static final int ALL_UNDER_CLEAR = 3;
	private static final int HOME_KARAMBWAN_DEEPEST = 25;
	// Lakes with sturgeon keep about this share of their fish sturgeon: a lone arrival is one half the time while
	// there are fewer.
	static double LAKE_STURGEON_SHARE = 0.15;
	// Splashes as a leaping fish leaves the water (0) and lands (1): models, animations and sizes (128 to 1).
	// Leaving, a spray impact (spotanim 3076); landing, the small water splash, with its ripples (spotanim 2451).
	static final int[] SPLASH_MODEL = {55576, 49226};
	static final int[] SPLASH_ANIMATION = {AnimationID.STRIKE_IMPACT, AnimationID.VFX_WATER_SPLASH_01};
	static final int[] SPLASH_SIZE = {30, 70};
	// The landing splash this far on ahead of the fish's lowest point, towards its head (local units).
	static int SPLASH_AHEAD = 15;
	// Its colour, if recoloured, without and with 117 HD (its water shows splashes differently): hue (0 to 63) and
	// saturation (0 to 7) for every face, and lightness added; or a hue under 0 to leave it.
	static final int[] SPLASH_HUE = {39, 39};
	static final int[] SPLASH_SATURATION = {1, 1};
	static final int[] SPLASH_LIGHTER = {13, 25};
	// Each kind of river or lake's fish, by its bake's "kind" line (lure if none).
	private static final Map<String, int[]> KIND_FISH = Map.of("lure", LURE_FISH, "barbarian", LEAPING_FISH,
		"sea", ShoreFish.FISH);
	// River and lake spots with fish, by NPC id: the kind of river or lake they're on (shore spots: see spotKind).
	private static final Map<Integer, String> SPOT_KINDS = Map.ofEntries(
		Map.entry(NpcID._0_39_54_BRUT_FISHING_SPOT, "barbarian"),
		Map.entry(NpcID._0_19_55_BRUT_FISHING_SPOT, "barbarian"),
		Map.entry(NpcID._0_26_57_FRESHFISH, "lure"),
		Map.entry(NpcID._0_37_53_FRESHFISH, "lure"),
		Map.entry(NpcID._0_38_49_FRESHFISH, "lure"),
		Map.entry(NpcID._0_39_53_FRESHFISH, "lure"),
		Map.entry(NpcID._0_40_52_FRESHFISH, "lure"),
		Map.entry(NpcID._0_41_73_FRESHFISH, "lure"),
		Map.entry(NpcID._0_42_55_FRESHFISH, "lure"),
		Map.entry(NpcID._0_44_46_FRESHFISH, "lure"),
		Map.entry(NpcID._0_44_52_FRESHFISH, "lure"),
		Map.entry(NpcID._0_48_53_FRESHFISH, "lure"),
		Map.entry(NpcID._0_50_50_FRESHFISH, "lure"),
		Map.entry(NpcID._0_52_149_FRESHFISH, "lure"),
		Map.entry(NpcID._0_34_50_FRESHFISH, "lure"),
		Map.entry(NpcID._0_35_50_FRESHFISH, "lure"),
		Map.entry(NpcID._0_24_55_FRESHFISH, "lure"),
		Map.entry(NpcID._0_25_55_FRESHFISH, "lure"),
		Map.entry(NpcID._0_26_56_FRESHFISH, "lure"),
		Map.entry(NpcID._0_19_57_FRESHFISH, "lure"),
		Map.entry(NpcID._0_24_49_FRESHFISH, "lure"),
		Map.entry(NpcID._0_25_50_FRESHFISH, "lure"),
		Map.entry(NpcID._0_19_48_FRESHFISH, "lure"),
		Map.entry(NpcID._0_20_152_FRESHFISH, "lure"),
		Map.entry(NpcID._0_19_53_FRESHFISH, "lure"),
		Map.entry(NpcID._0_20_52_FRESHFISH, "lure"),
		Map.entry(NpcID._0_21_51_FRESHFISH, "lure"),
		Map.entry(NpcID._0_22_52_FRESHFISH, "lure"),
		Map.entry(NpcID._0_50_37_FRESHFISH, "lure"),
		Map.entry(NpcID._0_49_38_FRESHFISH, "lure"));
	// Fish each menu option draws to the circle; other options draw all.
	private static final Map<String, int[]> OPTION_FISH = Map.of(
		"lure", new int[]{ItemID.RAW_TROUT, ItemID.RAW_SALMON},
		"bait", new int[]{ItemID.RAW_PIKE});
	private static final int[] STRIPY_FISH = {RAINBOW};
	// Fishing XP per catch, to tell catches apart; within CATCH_XP_SPREAD counts (outfit bonuses).
	private static final Map<Integer, Integer> CATCH_XP = Map.of(
		ItemID.RAW_TROUT, 50, ItemID.RAW_PIKE, 60, ItemID.RAW_SALMON, 70, RAINBOW, 80,
		ItemID.BRUT_SPAWNING_TROUT, 50, ItemID.BRUT_SPAWNING_SALMON, 70, ItemID.BRUT_STURGEON, 80);
	private static final double CATCH_XP_SPREAD = 0.15;
	// Rivers and lakes, from their bake files: each river's route (upstream start, waypoints, downstream end; spots
	// near none get no fish) and each lake's spawn points; and each one's name, its file's, by its first point.
	final List<WorldPoint[]> routes = new ArrayList<>();
	// The splash model, made when first wanted, and which model and size it was made from.
	private final Model[] splashModels = new Model[2];
	private final int[] splashMadeFrom = {-1, -1};
	final List<WorldPoint[]> lakes = new ArrayList<>();
	static final Map<WorldPoint, String> NAMES = new HashMap<>();
	// A lake is the connected water within LAKE_RADIUS tiles of its spawn points, mapped LAKE_MARGIN tiles past
	// them; a spot uses it within LAKE_REACH tiles of one, and a pick adds to it within LAKE_PICK_REACH of the first.
	static final int LAKE_RADIUS = 6;
	private static final int LAKE_MARGIN = 7;
	private static final int LAKE_REACH = 36;
	// Fish only come to a fished spot's ring once the player is within this many tiles of it, not while walking there.
	static final int FISHING_NEAR = 2;
	static final int LAKE_PICK_REACH = 48;
	// Lake water per fish at full amount, square local units (about 2.2 tiles).
	private static final double LAKE_ROOM = 512 * 70;
	// Lake goals: least room round one and on the way, how near counts as there, least distance to the next (local
	// units); of LAKE_GOAL_CHOICES places, the one with fewest fish per water cell, counting where fish are heading.
	private static final double LAKE_GOAL_ROOM = 96;
	private static final double LAKE_SIGHT_ROOM = 48;
	private static final double LAKE_GOAL_REACHED = 128;
	private static final double LAKE_GOAL_LEAST = 384;
	private static final int LAKE_GOAL_CHOICES = 6;
	// Sharks and swordfish, never pausing, try this many new legs for one within AHEAD_MOST degrees of their heading.
	private static final int AHEAD_TRIES = 6;
	private static final double AHEAD_COS = Math.cos(Math.toRadians(60));
	// A lake with a current ("current" line): this share of goals lie further round its middle (its spawn points'
	// average) the current's way, between these many degrees on (tuning spinners).
	static double CURRENT_SHARE = 0.8;
	static double CURRENT_LEAST = Math.toRadians(20);
	static double CURRENT_MOST = Math.toRadians(100);
	// On a lake with a current, fish keep their way this far from its middle where they can (local units, tuning
	// spinner).
	static double CURRENT_MIDDLE_CLEAR = 320;
	// Goals following a current lie in a band this far from the banks (local units), so fish go round near the
	// edges without hugging them (tuning spinners).
	static double CURRENT_EDGE_LEAST = 160;
	static double CURRENT_EDGE_MOST = 384;
	// These kinds (always alone) pick the farthest from every other fish (where each is, or is heading) of this many
	// such places, so they spread over the water rather than gathering.
	private static final Set<Integer> SPREAD_GOALS = Set.of(ItemID.TBWT_RAW_KARAMBWAN, ItemID.RAW_ANGLERFISH);
	private static final int SPREAD_GOAL_CHOICES = 12;
	private static final double LAKE_CROWD_RANGE = 384;
	// How near a lake fish comes to a circle before deciding whether to join (local units), how far a solo
	// fish wanders either side of its way, and the share of new arrivals that are solo when schooled.
	private static final double LAKE_JOIN_RANGE = 512;
	private static final double LAKE_WANDER = 128;
	private static final double LAKE_SOLO_SHARE = 1 / 3.0;
	// Karambwanji, in big schools, come alone this often, so about a quarter swim alone.
	private static final double KARAMBWANJI_SOLO_SHARE = 0.8;
	// While a lake circle being fished has room, the chance a school or solo fish picking its next goal heads for
	// the circle's edge instead, so it passes close enough to decide whether to join.
	private static final double LAKE_LURE_CHANCE = 0.3;
	// Lake join chance, percent (tuning spinner); fewer lake fish pass a spot than river fish.
	static int LAKE_JOIN_CHANCE = 70;
	// A fish that hasn't moved STUCK_MOVE (local units) in STUCK_TICKS client ticks, pauses aside, is stuck and
	// shrinks away (tuning spinner).
	static int STUCK_TICKS = 1500;
	private static final double STUCK_MOVE = 16;
	// Lake fish swim a leg, then hover (LAKE_HOVER of their speed) and pause, longer for pike, now and then stopping
	// partway; then set off front fish first, the rest a little later, each with a burst.
	private static final int LAKE_PAUSE_LEAST = 100;
	private static final int LAKE_PAUSE_MOST = 400;
	private static final double LAKE_PIKE_PAUSE = 2.5;
	private static final double LAKE_STOP_CHANCE = 1 / 1500.0;
	private static final double LAKE_HOVER = 0.08;
	// Karambwanji are restless: short pauses (client ticks), still swimming at this share of travelling speed (tuning
	// spinners).
	static int KARAMBWANJI_PAUSE_LEAST = 25;
	static int KARAMBWANJI_PAUSE_MOST = 75;
	static double KARAMBWANJI_HOVER = 0.35;
	private static final int LAKE_DOMINO_TICKS = 6;
	private static final int LAKE_SET_OFF_BURST = 25;
	// Share per client tick a lake fish eases its speed while slowing to a pause; gentler than elsewhere.
	private static final double LAKE_STOP_EASE = 0.012;
	// Lake cruising speed, a share of river travelling speed (tuning spinner).
	static double LAKE_SPEED = 0.65;
	// Pausing lake fish calm down (easing this share per client tick): their tuning's least tail beats and swing
	// fall to these shares.
	static double PAUSE_CALM_EASE = 0.02;
	static double PAUSE_BEATS = 0.4;
	static double PAUSE_WAG = 0.3;
	// Lake fish turn away from banks: nearer than this to one (local units), their aim is pushed out towards open
	// water, this much per unit nearer; the push builds and fades at this share per client tick.
	private static final double LAKE_BANK_ROOM = 160;
	// With 117 HD's bed followed, fish rise with it near banks, so they may come this near (tuning spinner).
	static int BED_BANK_ROOM = 96;
	private static final double LAKE_BANK_PUSH = 3;
	private static final double LAKE_BANK_EASE = 0.05;
	// Scattered lake fish regroup: after this many client ticks alone (at random), each joins a school with room, or
	// another scattered fish, within this range (local units).
	private static final int REGROUP_LEAST = 250;
	private static final int REGROUP_MOST = 500;
	private static final double REGROUP_RANGE = 192;
	// Karambwanji, any of them alone, look for a school sooner and further (tuning spinners).
	static int KARAMBWANJI_REGROUP_LEAST = 200;
	static int KARAMBWANJI_REGROUP_MOST = 375;
	static double KARAMBWANJI_REGROUP_RANGE = 256;
	// Every LAKE_TRIM_EVERY client ticks (100 game ticks, a minute), a lake over its count lets up to LAKE_TRIM_MOST
	// free fish shrink away: of the kind most over its share, the one furthest from the player.
	private static final int LAKE_TRIM_EVERY = 3000;
	private static final int LAKE_TRIM_MOST = 2;
	// Client ticks between new arrivals while a lake is short of fish, at random.
	private static final int LAKE_SPAWN_LEAST = 100;
	private static final int LAKE_SPAWN_MOST = 400;
	// Tiles a spot may be from a route's line to use it; tiles of water mapped past its ends.
	private static final int ROUTE_REACH = 8;
	static final int ROUTE_MARGIN = 4;
	// Tiles of water round a route: recorded round its line when baking (then kept to near its path), and looked for
	// round its points when mapped (the box then shrunk to the water found).
	static final int WATER_REACH = 16;
	// Fish range, tiles (tuning spinner): rivers keep fish within this far along the path either side of the player;
	// rivers and lakes start within this plus ACTIVE_MORE and go LINGER ticks after leaving this plus LEAVE_MORE.
	static int FISH_RANGE = 35;
	// Tiles past the fish range rivers keep fish (tuning spinner): those swim on unseen and undrawn, so fish come into
	// sight already swimming, and spawn, fill in and shrink away out of sight.
	static int LOAD_MORE = 10;
	private static final int ACTIVE_MORE = 4;
	// Only at my spot: tiles along a river either side of the player that are mapped and keep fish, as fish only come
	// to the spot being fished, right by the player.
	private static final int SPOT_ONLY_RANGE = 8;
	private static final int LEAVE_MORE = 16;
	private static final int LINGER = 500;
	// The window is worked out every WINDOW_EVERY client ticks: fish grow in at its upstream edge, shrink at the
	// downstream one or past WINDOW_SLACK upstream, and empty stretches in it are filled.
	private static final int WINDOW_EVERY = 30;
	// Fish decide (where to aim, steering round each other, which circles to join, the water's height) every this many
	// client ticks, all a shoal's on the same tick; they move every tick.
	static int DECIDE_EVERY = 5;
	// A new river or lake fills one school (or solo fish) a client tick, nearest the player first, not all in one frame.
	// Mapping steps: box, baked water, bank distances, baked path (lakes: roomy water and spawn points).
	private static final int MAP_STEPS = 4;
	private static final double WINDOW_SLACK = 256;
	// Rivers are mapped only within the fish range plus MAP_MORE tiles of the player, and mapped again round them,
	// keeping the fish, once the window comes within REMAP_EDGE tiles of a cut end and they've moved REMAP_MOVE tiles.
	static final int MAP_MORE = 4;
	private static final int REMAP_EDGE = 2;
	private static final int REMAP_MOVE = 3;
	// Spacings between fish along a river that count as an empty stretch to fill: more than a school and its room.
	private static final double EMPTY_GAP = 8;

	// Water grid cell size, local units.
	static final int CELL = 32;
	// Grid cells along a tile.
	static final int PER_TILE = 128 / CELL;
	// Path point spacing, local units.
	private static final double PATH_STEP = 16;
	// Gap fish keep from the bank, local units.
	static final double BANK_GAP = 20;

	// Speeds in local units per client tick, before the look's speed; per-fish spread (percent); surge
	// (share of speed) and its period in client ticks.
	private static final double TRAVEL_SPEED = 2.8;
	private static final double CIRCLE_SPEED = 2.0;
	private static final int SPEED_SPREAD = 30;
	private static final double SURGE = 0.25;
	private static final int SURGE_CYCLES = 300;
	// How early or late each fish spawns, as a share of the gap.
	private static final double SPAWN_STRAY = 0.25;
	// Steering: look-ahead along the path (local units) and turn rate (radians per client tick).
	private static final double LOOK_AHEAD = 48;
	private static final double TURN_RATE = 0.08;
	// Ring filler fish grow in up to this many tiles outside a ring's outer lane, then swim in to their lane (tuning
	// spinner).
	static int RING_COME_IN = 2;
	private static final int RING_COME_IN_TRIES = 8;
	// Client ticks a fish leaving a ring it grew in on swims off before it starts shrinking away.
	private static final int SWIM_OFF_SHRINK = 30;
	// Lobsters swim off longer, client ticks (tuning spinner).
	static int LOBSTER_SWIM_OFF_SHRINK = 100;
	// Average gap between fish down the river, local units.
	static double TRAVEL_SPACING = 150;
	// Fish all rivers together aim to keep (tuning spinner): spacing grows CROWDING_STEP a game tick over it and eases
	// back under it, up to CROWDING_MOST, held while the last CROWDING_LOOK game ticks already head for it.
	static int RIVER_FISH_TARGET = 150;
	private static final double CROWDING_STEP = 0.02;
	private static final double CROWDING_MOST = 3;
	private static final int CROWDING_LOOK = 10;
	// Over the target, this many river fish a game tick shrink away, the furthest along from the player out of sight,
	// so the count drops at once rather than waiting for fish to swim out.
	private static final int RIVER_TRIM_MOST = 2;
	// Lane spread and wander, as shares of the room either side; wander glides between random points
	// over this many client ticks.
	static double SPREAD = 0.4;
	static double WANDER = 0.25;
	private static final int MIN_WANDER_CYCLES = 100;
	private static final int MAX_WANDER_CYCLES = 300;
	// Groups: fewest and most fish in one, the radius of the round group they hold places in (local units), and
	// how much of each member's own speed variation it keeps.
	private static final int GROUP_LEAST = 2;
	private static final int GROUP_MOST = 6;
	private static final double GROUP_RADIUS = 32;
	private static final double GROUP_LENGTH = 2 * GROUP_RADIUS;
	// Chance a group is flat, spread across the river and short along it; the rest are round, give or take.
	private static final double FLAT_CHANCE = 0.2;
	private static final int FLAT_MOST = 3;
	// Karambwanji come in big schools, never flat, this many fish, spread over a wider round to fit them.
	private static final int KARAMBWANJI_SCHOOL_LEAST = 8;
	private static final int KARAMBWANJI_SCHOOL_MOST = 16;
	private static final double KARAMBWANJI_SCHOOL_WIDER = Math.sqrt(KARAMBWANJI_SCHOOL_MOST / (double) GROUP_MOST);
	private static final double OWN_SPEED = 0.15;
	// Single fish on their own come on top of the groups, one per this many fish's spacing.
	private static final double SOLO_EVERY = 2;
	// Couzin's zones: away from fish within REPEL_RANGE, in line with groupmates within ALIGN_RANGE, back to the
	// group's middle beyond COHESION_RANGE; weights are against the path's pull of 1, as is repulsion between groups.
	private static final double REPEL_RANGE = 26;
	// Groupmates keep their spacing more firmly, from further.
	private static final double GROUP_REPEL_RANGE = 28;
	// How far along the river either side a fish looks for others to keep from: the widest repel range, plus room
	// for bends, where fish can be nearer than their distance along the path.
	private static final double REPEL_WINDOW = Math.max(REPEL_RANGE, GROUP_REPEL_RANGE) + 32;
	private static final double GROUP_REPEL = 1.2;
	// Share per client tick each repulsion eases towards what it should be: slower between groups, so they
	// steer round each other smoothly, quicker within one, so it keeps its spacing.
	private static final double REPEL_EASE = 0.08;
	private static final double GROUP_REPEL_EASE = 0.12;
	// With see-through water, river fish swim deeper by a random amount each (local units, tuning spinners), rising
	// to circle a spot; DIVE_DEPTH under divers; and how fast they ease up or down (share a client tick).
	static int DEEP_LEAST = 12;
	static int DEEP_MOST = 150;
	// Fish divers: how deep fish not swimming deep go (local units), and how fast, share a client tick (tuning spinners).
	static int DIVE_DEPTH = 25;
	static double DIVE_EASE = 0.01;
	private static final double DEPTH_EASE = 0.03;
	// Fish surfacers: how fast a deep fish on one comes up, share a client tick.
	private static final double SURFACE_EASE = 0.12;
	// Deep fish keep above 117 HD's sloping bed (worked out as it does), at most this share of its depth, and lobsters
	// sit on it (tuning spinner).
	static double BED_SHARE = 0.6;
	// Swordfish (long, with their sword) keep higher, at most this share (tuning spinner).
	static double SWORDFISH_BED_SHARE = 0.4;
	// Anglerfish go deeper, for a wider spread of depths: sink and depth together at most this share (tuning spinner).
	static double ANGLERFISH_BED_SHARE = 0.85;
	// Shore shrimps and anchovies, circling or not, keep above this share of the bed's depth.
	static double KRILL_BED_SHARE = 0.45;
	// Lobsters read the bed this far ahead and behind for their tilt, and sit this much into it (local units; sink a
	// tuning spinner).
	static double BED_LOOK = 32;
	static int LOBSTER_BED_SINK = 2;
	// Dark crabs sit this much into it (local units).
	static int CRAB_BED_SINK = 6;
	// Lobsters roll this share of the bed's slope across their heading (tuning spinner; negative flips it).
	static double LOBSTER_ROLL = 1;
	// Lobsters swim back down to their usual depth, off a bed falling away, at most this far a client tick (tuning
	// spinner).
	static double LOBSTER_DIVE_SPEED = 1;
	// Lobsters tip this share of the way they swim up or down (other fish DEPTH_TILT; tuning spinner).
	static double LOBSTER_DIVE_TILT = 0.5;
	// Share a client tick a lobster's tip eases towards it (other fish DEPTH_TIP_EASE; tuning spinner).
	static double LOBSTER_TIP_EASE = 0.04;
	// Lobsters only tilt and roll to the bed within this of it (local units), fully when on it.
	static double BED_CLOSE = 16;
	// Deep fish in a school keep this share of their own depth's difference from the school's average (tuning
	// spinner).
	static double SCHOOL_DEPTH_SPREAD = 0.5;
	// 117 HD's bed depth by level (a tile corner's rings of water round it), used at 0.55 of these as it does.
	static final int[] BED_LEVELS = {150, 300, 470, 610, 700, 750, 820, 920, 1080, 1300, 1350, 1380};
	// Lake fish may swim this many times deeper than DEEP_MOST.
	private static final double LAKE_DEEPER = 1.15;
	// Groups at least this big may scatter: chance per client tick, the burst's speed (as a share) and length
	// (client ticks), and the push outwards from the group's middle.
	private static final int SCATTER_LEAST = 4;
	static double SCATTER_RATE = 1.0 / 3300;
	// Karambwanji schools break up more often; this share of the time they split into 2-3 smaller schools instead,
	// each at least SPLIT_LEAST fish, which may merge again after a while (client ticks) (tuning spinners).
	static double KARAMBWANJI_SCATTER_RATE = 1.0 / 500;
	static double KARAMBWANJI_SPLIT_SHARE = 0.75;
	static int KARAMBWANJI_MERGE_WAIT = 500;
	private static final int SPLIT_LEAST = 3;
	// Schools scatter less with little room: fully only with this much room to the banks round them (local units).
	private static final double SCATTER_ROOM = 384;
	// Karambwanji, being small, need less.
	private static final double KARAMBWANJI_SCATTER_ROOM = 192;
	// Scattered fish don't leap for this many client ticks after.
	private static final int SCATTER_LEAP_WAIT = 250;
	private static final double BURST_SPEED = 1.8;
	private static final int BURST_CYCLES = 40;
	private static final double SCATTER_PUSH = 2;
	// Pushes fade at this share of the speed they build up at, so a pushed fish drifts back, not springs back.
	private static final double REPEL_FADE = 0.5;
	// Share per client tick a fish's intended heading eases towards where it wants to go, so shoves and recoveries
	// curve smoothly.
	private static final double STEER_EASE = 0.12;
	// The same, slower, for a fish swimming in to join a circle, so it peels off the river in a curve.
	private static final double JOIN_STEER_EASE = 0.02;
	// And its turn rate when furthest, as a share of TURN_RATE, tightening to the full rate as it nears its lane.
	private static final double JOIN_TURN = 0.4;
	// A fish swimming in slows from river to circling speed over this far from its lane, local units.
	private static final double APPROACH_RANGE = 256;
	private static final double ALIGN_RANGE = 96;
	private static final double ALIGN = 0.6;
	private static final double COHESION_RANGE = 40;
	private static final double COHESION = 0.5;
	// Speed-up or slow-down, as a share, to keep level with the group's middle, reached this far (local units)
	// ahead or behind it.
	private static final double CATCH_UP = 0.3;
	private static final double CATCH_UP_RANGE = 96;
	// Client ticks to grow in or shrink away, and how many sizes that takes.
	private static final int GROW_CYCLES = 50;
	private static final int GROW_STEPS = 6;
	// Sharks, being big, grow and shrink in finer steps.
	private static final int SHARK_GROW_STEPS = 16;

	// Circle: outer lane radius, lanes, lane spacing (local units), most fish.
	static double CIRCLE_SIZE = 58;
	static int CIRCLE_LANES = 2;
	static double CIRCLE_LANE_SPACING = 16;
	static int CIRCLE_MOST = 7;
	// Innermost lane speed as a share of the outermost's.
	static double INNER_LANE_SPEED = 0.4;
	// Within LANE_ARRIVED of its lane a fish is in it; it eases to lane speed over LANE_ARRIVING.
	private static final double LANE_ARRIVED = 16;
	private static final double LANE_ARRIVING = 32;
	// Fish round a ring fished with a rod flock, as at the sea spots, by their kinds' sea tuning (kinds that swim in
	// lanes at sea keep to them here): each about its lane, drifting up to RING_SPREAD in and out of it, counted as
	// there within RING_BAND more; the pull round the ring and shares of the kind's separate, space, align, cohere and
	// wander; their pace against an outer lane's; and with 117 HD, up to how much deeper some swim, within a share of
	// the bed (local units; tuned live by the debug plugin).
	static boolean RING_FLOCK = true;
	private static final Set<String> ROD_OPTIONS = Set.of("lure", "bait");
	static double RING_SPREAD = 12;
	static double RING_BAND = 14;
	static double RING_ORBIT = 1.8;
	static double RING_SEPARATE = 1.8;
	static double RING_SPACE = 1;
	static double RING_ALIGN = 1;
	static double RING_COHERE = 0.3;
	static double RING_WANDER = 0.8;
	static double RING_PACE = 0.8;
	static double RING_DEPTH = 25;
	private static final double RING_BED_SHARE = 0.5;
	// Fish in a ring's lanes lean into it about this much (degrees), from RING_LEAN_LEAST of it to that and
	// RING_LEAN_SPREAD more, each its own: by their usual tuning, slow small circles hardly show it.
	static double RING_LEAN = 7;
	private static final double RING_LEAN_LEAST = 0.6;
	private static final double RING_LEAN_SPREAD = 0.9;
	private static final double RING_WHIM_TURN = 0.18;
	private static final double RING_PUSH_MOST = 4;
	// Circle centre offset from the spot away from the nearest bank, and how far round the spot the water is
	// sampled to find which way that is (local units).
	static int CIRCLE_OFFSET = 28;
	// A fixed ring offset for every ring, east and north (local units), set by the debug plugin's spinners.
	static boolean RING_MANUAL;
	static int RING_EAST;
	static int RING_NORTH;
	private static final double OFFSET_LOOK = 192;
	// Making rings round: step and most steps (local units), and how far from where it started a ring may move.
	private static final double ROUND_STEP = 8;
	private static final int ROUND_STEPS = 48;
	private static final double ROUND_MOST = 384;
	// The fished ring glides out to the rod's bobber, and back once its spot isn't fished: the share of the way left it
	// goes a client tick, at most so far (local units; tuned live by the debug plugin).
	static double GLIDE_EASE = 0.04;
	static double GLIDE_MOST = 1.2;
	// Cos and sin of the 16 directions looked in for open water.
	private static final double[][] LOOK_WAYS = ways(16);
	// Angles round a circle its lanes' shapes are kept at, and their cos and sin.
	// Gap passing fish keep outside a circle, and how much further off they start steering.
	static double CIRCLE_CLEARANCE = 11;
	private static final double CLEAR_AHEAD = 48;
	// Circling: look-ahead round the lane (local units) and spacing adjustment limits.
	private static final double CIRCLE_LEAD = 40;
	private static final double SPACING_MOST = 0.5;
	private static final double SPACING_PULL = 0.6;
	// Join chance (percent), how far before the spot fish decide (local units), and average client
	// ticks a circling fish stays once the player stops.
	static int JOIN_CHANCE = 60;
	// Fish coming in to a circle swim this many times their usual speed while far off.
	static double JOIN_SPEED = 1.6;
	static final double JOIN_BEFORE = 256;
	private static final double LEAVE_AFTER = 100;
	// A fished circle not full and joined by no passing fish for this many client ticks gets filler fish, grown in
	// this far upstream (local units) every so many client ticks at random, until one joins or it's full.
	static int REFILL_AFTER = 500;
	private static final double REFILL_BEHIND = 768;
	static int REFILL_GAP_LEAST = 100;
	static int REFILL_GAP_MOST = 300;
	// Only at my spot, with no passing fish to help: fillers come quicker, every 1 to 4 s.
	private static final int SPOT_ONLY_GAP_LEAST = 50;
	private static final int SPOT_ONLY_GAP_MOST = 200;
	// Only at my spot: client ticks a lake fish that's left its circle swims on before shrinking away (5 s).
	private static final int SPOT_ONLY_LAKE_LINGER = 250;
	// Client ticks away from a circle after which fishing it again starts its wait afresh.
	private static final int REFILL_BREAK = 50;

	// Dead bodies drift down a river now and then, every BODY_EVERY client ticks on average (tuning spinner), sunk,
	// bobbing and turning slowly; BODY_MODEL is object SAILING_CHARTING_GENERIC_CORPSE_LUMBRIDGE_BASIN's model.
	private static final int BODY_MODEL = 57609;
	static double BODY_EVERY = 180 * 60 * 50;
	// Testing, set by the debug plugin: a body 10 s (in client ticks) after the last one goes.
	static boolean BODY_TEST;
	private static final int BODY_TEST_GAP = 10 * 50;
	private static final double BODY_SPEED = 0.45;
	private static final int BODY_SINK = 22;
	private static final int BODY_BOB = 4;
	private static final int BODY_BOB_CYCLES = 200;
	private static final double BODY_TURN = 0.8;
	// A body lines up feet first and speeds up where the water is BODY_NARROW wide or less, spins freely at BODY_WIDE
	// or more, a mix between; how fast it lines up, and its model's turn to lie along the river (tuning spinner).
	private static final double BODY_NARROW = 128;
	private static final double BODY_WIDE = 640;
	private static final double BODY_NARROW_SPEED = 0.4;
	private static final double BODY_ALIGN = 0.01;
	// How narrow (0 to 1, as above) a river must be before a body lines up at all.
	static final double BODY_LINE_UP = 0.5;
	static int BODY_FEET = 145 * 2048 / 360;
	private static final double BODY_WANDER = 0.3;
	// Share of the way to its place on the path a body moves each client tick, smoothing the path's corners.
	private static final double BODY_EASE = 0.05;

	// Wag, bob and tip, as at sea.
	private static final int WAG = 20;
	private static final double WAG_DISTANCE = 72;
	private static final double REFERENCE_SPEED = 3.2;
	// Wiggling arms (karambwan) go this many times their sea rate at their own pace (tuning spinner), and keep at
	// least this share of it when slow or stopped.
	static double WIGGLE_SPEED = 2;
	private static final double WIGGLE_LEAST = 0.25;
	static int BOB_CYCLES = 60;
	static int BOB_REST_CYCLES = 30;
	private static final double BOB_PITCH = 8;
	// Waterfalls: fish point down (or up) the water's slope along their heading, read this far ahead and behind (local
	// units); slopes under SLOPE_MIN degrees are left flat (banks' heights), and at most SLOPE_MOST; eased each tick.
	private static final int SLOPE_LOOK = 32;
	private static final double SLOPE_MIN = 8;
	private static final double SLOPE_MOST = 50;
	private static final double SLOPE_EASE = 0.2;
	// Rising or sinking through the water, fish point along their way, by this share of its angle, at most DEPTH_TIP_MOST
	// degrees, eased by DEPTH_TIP_EASE a client tick.
	static double DEPTH_TILT = 1;
	private static final double DEPTH_TIP_MOST = 35;
	private static final double DEPTH_TIP_EASE = 0.15;
	// Climbing, fish point up more than the slope, by this share, up to CLIMB_MOST degrees.
	static double CLIMB_TILT = 1.5;
	private static final double CLIMB_MOST = 80;
	// Climbing, tails wag this much faster, fully by CLIMB_WAG_SLOPE degrees nose up.
	static double CLIMB_WAG = 1.5;
	private static final double CLIMB_WAG_SLOPE = 30;
	// Tuned kinds' heads bend and lean into turns, straight through the gentlest TURN_DEAD of their sharpest, eased at
	// TURN_EASE a client tick.
	private static final double TURN_DEAD = 0.1;
	private static final double TURN_EASE = 0.08;
	// Leaps: leaping fish on their way jump clear now and then (every LEAP_EVERY s each on average): a run-up, time in
	// the air up to LEAP_HEIGHT high, then carried on and eased back to speed, pointing along their way (LEAP_PITCH).
	private static final double LEAP_EVERY = 20;
	private static final int LEAP_RUN_TICKS = 25;
	private static final int LEAP_TICKS = 28;
	private static final int LEAP_SETTLE_TICKS = 75;
	private static final int LEAP_HEIGHT = 70;
	// Each leap that much higher or lower, at random, up to this (local units).
	private static final int LEAP_HEIGHT_SPREAD = 5;
	private static final double LEAP_SPEED = 2;
	// In the air it goes at least this far along, however slow it swam (local units), so it never leaps straight up,
	// and at most this far, however fast.
	private static final double LEAP_LEAST_REACH = 160;
	private static final double LEAP_MOST_REACH = 190;
	// It only leaps if it'd come down at least this far from the bank (local units), over water at the top.
	private static final double LEAP_SHORE = 96;
	// A school, as a whole, leaps together this share as often as one fish leaps on its own, its fish each within so
	// many client ticks of the first.
	private static final double SCHOOL_LEAP_CHANCE = 0.15;
	// Ordinary trout and salmon (lure and bait spots) leap this share as often as leaping ones.
	private static final double LURE_LEAP_SHARE = 0.05;
	private static final int SCHOOL_LEAP_SPREAD = 20;
	private static final double LEAP_LANDING = 0.6;
	private static final double LEAP_PITCH = 80;
	// In the air: this share of the time falling, picking up speed as the fall's share to this power (2 as thrown).
	private static final double LEAP_FALL_SHARE = 0.5;
	private static final double LEAP_FALL_POWER = 2;
	// Rising, it slows to the top as the rise's share to this power (2 as thrown; lower, less time near the top).
	private static final double LEAP_RISE_POWER = 2;
	// Landed, it keeps its leaping speed for this share of the settle before slowing.
	private static final double LEAP_CARRY = 0;
	// Its pointing eased this much each client tick, so it turns smoothly.
	private static final double LEAP_TIP_EASE = 0.25;
	// Coming down, it points this much steeper than its way.
	private static final double LEAP_DIVE_TILT = 1.3;

	/**
	 * A river or lake's water, saved from the scene once, in world cells; and a river's path, in world local units.
	 */
	static final class Baked
	{
		// Its water as runs along each row of cells from y0: start, end (exclusive), start, end, ...
		final int y0;
		final int[][] rows;
		final double[] pathX;
		final double[] pathY;
		// Its river's route, or lake's spawn points, and which it is.
		WorldPoint[] route;
		boolean lake;
		// Its share of the fish its size would give, percent ("fish N" line; 100 if none).
		int fishShare = 100;
		// Its kind of fish ("kind" line; lure if none), a key of KIND_FISH.
		String kind = "lure";
		// Whether fish grow in on its rings rather than joining them ("rings grow" line), and whether lobsters roam it
		// as other fish do rather than only growing in on rings ("lobsters roam" line).
		boolean ringsGrow;
		boolean lobstersRoam;
		// Each cage spot's own lobsters, at least and at most ("home lobsters N N"; -1 if none, then
		// ShoreFish.SPOT_LOBSTERS each); and sharks' share of the mix, percent ("sharks N").
		int homeLeast = -1;
		int homeMost = -1;
		int sharkShare = 100;
		// Whether a shore's roaming mix comes only from its own spots, those with rings on it ("own spots" line),
		// rather than every shore spot near it.
		boolean ownSpots;
		// A lake's current: 1 clockwise, -1 anticlockwise ("current clockwise" or "current anticlockwise" line), or 0.
		int current;
		// Its marks by kind (MARK_WORDS order), on tiles, halves or quarters: blockers are land, allowers water,
		// surfacers bring deep fish (117 HD) up, divers take other fish down under logs.
		final List<Map<WorldPoint, String>> marks;
		// Side channels: each one's picked tiles (world x, y, x, y, ...; first and last on the river), and its laid
		// path's points (world local x, y, x, y, ...), empty until laid.
		final List<int[]> branchStops = new ArrayList<>();
		final List<int[]> branchPaths = new ArrayList<>();
		// Each side channel's share of the fish reaching it, percent, or -1 to go by its width.
		final List<Integer> branchShares = new ArrayList<>();

		private Baked(int y0, int[][] rows, double[] pathX, double[] pathY, List<Map<WorldPoint, String>> marks)
		{
			this.y0 = y0;
			this.rows = rows;
			this.pathX = pathX;
			this.pathY = pathY;
			this.marks = marks;
		}

		/**
		 * Its marks of a kind (MARK_WORDS order).
		 */
		Map<WorldPoint, String> marks(int kind)
		{
			return marks.get(kind);
		}
	}

	/**
	 * A river or lake's water grid, and a river's path down its middle.
	 */
	static final class River
	{
		// South-west corner (local units, moved by a map load) and size in cells, across and up.
		int x0;
		int y0;
		final int width;
		final int height;
		// Which cells are water, while mapping; dropped after, as a water cell is any with room.
		boolean[] water;
		// Distance from each cell to the bank, local units; 0 off the water.
		final short[] clearance;
		// 117 HD's bed depth at each tile corner (local units), tiles across + 1 by tiles up + 1.
		short[] bed;
		// Shores, while mapping: tile corners 117 HD counts as land, read from the scene as it does, tiles across + 1
		// by tiles up + 1; null if not read (the baked water is used).
		boolean[] landCorners;
		// Cells where deep fish come up (fish surfacers), or go down (fish divers), or null if none.
		boolean[] surface;
		boolean[] dive;
		// Path points, distance along, and room either side (to the nearest bank, less BANK_GAP).
		double[] pathX;
		double[] pathY;
		double[] along;
		double[] room;
		double length;
		// Bank cells' middles, and the room edge's (BANK_GAP in), x then y, for debug drawing; worked out when first
		// drawn.
		int[] banks;
		double[] roomEdge;
		// Whether its route's start and end were cut, to the loaded scene or the player's reach, so more may be mapped.
		private boolean cutStart;
		private boolean cutEnd;
		// Lakes only (no path): water cells, those roomy enough to head for, and running totals of water cells per
		// tile (a summed-area table) for counting the water round a place.
		private int waterCells;
		private int[] open;
		private int[] tileWater;

		// Side channels mapped with it.
		final List<Branch> branches = new ArrayList<>();

		// A side channel's path over another river's grid.
		private River(River grid)
		{
			x0 = grid.x0;
			y0 = grid.y0;
			width = grid.width;
			height = grid.height;
			clearance = grid.clearance;
			bed = grid.bed;
		}

		River(int x0, int y0, int width, int height)
		{
			this.x0 = x0;
			this.y0 = y0;
			this.width = width;
			this.height = height;
			water = new boolean[width * height];
			clearance = new short[width * height];
		}

		/**
		 * The cell a place is in, or -1 off the map.
		 */
		private int cellAt(double x, double y)
		{
			int i = (int) Math.floor((x - x0) / CELL);
			int j = (int) Math.floor((y - y0) / CELL);
			return i >= 0 && j >= 0 && i < width && j < height ? j * width + i : -1;
		}

		/**
		 * Whether a place is on one of some marked cells (surface or dive).
		 */
		private boolean marked(boolean[] cells, double x, double y)
		{
			int c = cellAt(x, y);
			return cells != null && c >= 0 && cells[c];
		}

		/**
		 * Distance to the bank, local units; 0 off the water.
		 */
		double clearanceAt(double x, double y)
		{
			int c = cellAt(x, y);
			return c >= 0 ? clearance[c] : 0;
		}

		/**
		 * Lakes: water cells in the tiles reaching a range either side of a place.
		 */
		private int waterNear(double x, double y, double range)
		{
			int tilesX = width / PER_TILE;
			int tilesY = height / PER_TILE;
			int i0 = Math.max(0, (int) Math.floor((x - range - x0) / 128));
			int j0 = Math.max(0, (int) Math.floor((y - range - y0) / 128));
			int i1 = Math.min(tilesX, (int) Math.floor((x + range - x0) / 128) + 1);
			int j1 = Math.min(tilesY, (int) Math.floor((y + range - y0) / 128) + 1);
			if (i0 >= i1 || j0 >= j1)
			{
				return 0;
			}
			int row = tilesX + 1;
			return tileWater[j1 * row + i1] - tileWater[j0 * row + i1] - tileWater[j1 * row + i0]
				+ tileWater[j0 * row + i0];
		}

		/**
		 * Distance to the bank, blended between cells so it changes smoothly.
		 */
		private double smoothClearance(double x, double y)
		{
			double fx = (x - x0) / CELL - 0.5;
			double fy = (y - y0) / CELL - 0.5;
			int i = (int) Math.floor(fx);
			int j = (int) Math.floor(fy);
			double tx = fx - i;
			double ty = fy - j;
			return (cell(i, j) * (1 - tx) + cell(i + 1, j) * tx) * (1 - ty)
				+ (cell(i, j + 1) * (1 - tx) + cell(i + 1, j + 1) * tx) * ty;
		}

		/**
		 * 117 HD's bed depth, across each tile's two triangles as it draws them (split from its south-east corner to
		 * its north-west one); 0 off the grid.
		 */
		private double bedAt(double x, double y)
		{
			int tilesX = width / PER_TILE;
			double fx = (x - x0) / 128;
			double fy = (y - y0) / 128;
			int i = (int) Math.floor(fx);
			int j = (int) Math.floor(fy);
			if (bed == null || i < 0 || j < 0 || i >= tilesX || j >= height / PER_TILE)
			{
				return 0;
			}
			double tx = fx - i;
			double ty = fy - j;
			int c = j * (tilesX + 1) + i;
			int up = tilesX + 1;
			int ne = c + up + 1;
			return tx + ty <= 1 ? bed[c] + (bed[c + 1] - bed[c]) * tx + (bed[c + up] - bed[c]) * ty
				: bed[ne] + (bed[c + up] - bed[ne]) * (1 - tx) + (bed[c + 1] - bed[ne]) * (1 - ty);
		}

		private double cell(int i, int j)
		{
			return i >= 0 && j >= 0 && i < width && j < height ? clearance[j * width + i] : 0;
		}

		private boolean isWater(double x, double y)
		{
			return clearanceAt(x, y) > 0;
		}

		/**
		 * Fills x, y, direction x, direction y and the room either side at a distance along the path.
		 */
		void at(double s, double[] into)
		{
			s = Math.max(0, Math.min(length, s));
			int k = Arrays.binarySearch(along, s);
			k = k >= 0 ? k : Math.max(0, -k - 2);
			k = Math.min(k, along.length - 2);
			// The segment's length, from the distances along.
			double d = Math.max(1e-6, along[k + 1] - along[k]);
			double t = (s - along[k]) / d;
			double dx = pathX[k + 1] - pathX[k];
			double dy = pathY[k + 1] - pathY[k];
			into[0] = pathX[k] + dx * t;
			into[1] = pathY[k] + dy * t;
			into[2] = dx / d;
			into[3] = dy / d;
			into[4] = room[k] + (room[k + 1] - room[k]) * t;
		}

		/**
		 * Distance along the path of its nearest point.
		 */
		private double nearest(double x, double y)
		{
			return nearest(x, y, 0, length);
		}

		/**
		 * As nearest, searching only between two distances along.
		 */
		private double nearest(double x, double y, double from, double to)
		{
			double best = Double.MAX_VALUE;
			double s = from;
			// Points are evenly spaced, so the range maps straight to indices.
			double step = length / Math.max(1, pathX.length - 1);
			int first = Math.max(0, (int) (from / step) - 1);
			int last = Math.min(pathX.length - 1, (int) Math.ceil(to / step) + 1);
			for (int k = first; k <= last; k++)
			{
				double d = (pathX[k] - x) * (pathX[k] - x) + (pathY[k] - y) * (pathY[k] - y);
				if (d < best)
				{
					best = d;
					s = along[k];
				}
			}
			return s;
		}
	}

	/**
	 * A side channel round an island: its own path, leaving the river's at fromS and joining it again at toS, and the
	 * share of fish reaching the fork that take it.
	 */
	static final class Branch
	{
		final River line;
		private final double fromS;
		private final double toS;
		private final double share;

		private Branch(River line, double fromS, double toS, double share)
		{
			this.line = line;
			this.fromS = fromS;
			this.toS = toS;
			this.share = share;
		}

		// A place along the branch as the matching place along the river, and back.
		private double toMain(double along)
		{
			return fromS + along / Math.max(1, line.length) * (toS - fromS);
		}

		private double toBranch(double s)
		{
			return (s - fromS) / Math.max(1, toS - fromS) * line.length;
		}
	}

	/**
	 * One route's river, circles and fish.
	 */
	static final class Shoal
	{
		final WorldPoint[] route;
		final int plane;
		final int worldView;
		// Its map, and how many fish it keeps; both change when a map load maps it again.
		River river;
		private final int[] kinds;
		int travelling;
		final Map<NPC, Circle> circles = new LinkedHashMap<>();
		final List<Swimmer> fish = new ArrayList<>();
		// Its fish in order down the river, rebuilt each tick, so each looks only at those near it along it.
		private final List<Swimmer> byAlong = new ArrayList<>();
		private int nextSpawn;
		private int nextSolo;
		private int movedAt;
		// Client tick the player went out of reach, or -1.
		private int farSince = -1;
		// Rivers: where the player was when it was last mapped; and a map being made round them as they walk, a step a
		// client tick, swapped in when done (null if none).
		private WorldPoint mappedAround;
		private Mapping remapping;
		// River schools and single fish still to fill (place along, how many), nearest the player first; and whether a
		// lake is still filling.
		private final Deque<double[]> toFill = new ArrayDeque<>();
		private boolean lakeFilling;
		// Whether its fish decide this tick, and the client tick they next do.
		private boolean deciding = true;
		private int nextDecision;
		// Rivers: the gap between fish along the path; the stretch with fish (distances along) round the player's
		// place along it; and the client tick it's next worked out.
		private double spacing;
		double windowFrom;
		double windowTo;
		double playerAt;
		private int nextWindow;
		// The bodies drifting down (one at most, more while testing), and when the next may come.
		final List<Body> bodies = new ArrayList<>();
		// Splashes showing, gone once played.
		final List<RuneLiteObject> splashes = new ArrayList<>();
		private int nextBody;
		// Lakes: the client tick of the next check for too many fish.
		private int nextTrim;
		// The loaded scene's south-west corner (world tiles) its coordinates are for.
		private int baseX;
		private int baseY;
		// Whether its fish are shrinking away, the shoal going once they have.
		private boolean leaving;
		// Whether every kind's smallest model is made, so fish may come; none come before.
		private boolean ready;

		// A lake (no path), and its spawn points.
		final boolean lake;
		double[][] spawns;
		// A shore, whether fish grow in on its rings rather than joining them, and whether lobsters roam it (its bake's
		// "rings grow" and "lobsters roam").
		final boolean shore;
		boolean ringsGrow;
		boolean lobstersRoam;
		// Its bake, for a shore's home lobsters and share of sharks; null if none.
		Baked saved;
		// Each cage spot's own lobster count, picked once between its bake's "home lobsters" least and most.
		final Map<NPC, Integer> homeLobsters = new LinkedHashMap<>();

		private Shoal(WorldPoint[] route, int plane, int worldView, River river, int[] kinds, int cycle, int travelling,
			double[][] spawns)
		{
			this.route = route;
			this.plane = plane;
			this.worldView = worldView;
			this.river = river;
			this.kinds = kinds;
			shore = kinds == ShoreFish.FISH;
			this.travelling = travelling;
			lake = spawns != null;
			this.spawns = spawns;
			movedAt = cycle;
		}
	}

	/**
	 * A glide between random points from -1 to 1, each taking a random time.
	 */
	static final class Glide
	{
		private double from;
		private double to;
		private int since;
		private int takes = 1;

		private Glide(FishRandom random)
		{
			to = random.nextDouble(-1, 1);
		}

		double at(int cycle)
		{
			double through = (cycle - since) / (double) takes;
			if (through >= 1)
			{
				FishRandom random = FishRandom.SHARED;
				from = to;
				to = random.nextDouble(-1, 1);
				since = cycle;
				takes = random.nextInt(MIN_WANDER_CYCLES, MAX_WANDER_CYCLES + 1);
				through = 0;
			}
			double eased = through * through * (3 - 2 * through);
			return from + (to - from) * eased;
		}
	}

	/**
	 * Fish swimming down the river together: their shared lane, wander, speed and surge.
	 */
	static final class Group
	{
		private final double across;
		private final double speed;
		private final int surgePhase;
		private final Glide wander;
		final List<Swimmer> members = new ArrayList<>();
		// Its middle, along the path and in the scene, worked out once a tick.
		private double middleS;
		private double middleX;
		private double middleY;
		// Its deep fish's average depth (0 if none), worked out with its middle.
		private double deep;
		private int middleAt = -1;
		// The last fork it came to, and whether it took the side channel there.
		private Branch fork;
		private boolean forkTaken;
		// Lakes: where it's heading, and the client tick it last decided.
		private double goalX = Double.NaN;
		private double goalY;
		private int decidedAt = -1;
		// The client ticks it last rolled to scatter, and to leap together.
		private int rolledAt = -1;
		private int leapRolledAt = -1;
		// Karambwanji: the client tick from which it may merge with another school.
		private int mergeFrom = -1;

		private Group(FishRandom random)
		{
			across = random.nextDouble(-1, 1) * SPREAD;
			speed = (100 + random.nextInt(-SPEED_SPREAD, SPEED_SPREAD + 1)) / 100.0;
			surgePhase = random.nextInt(SURGE_CYCLES);
			wander = new Glide(random);
		}
	}

	/**
	 * The circle at one spot.
	 */
	static final class Circle
	{
		final NPC npc;
		private final WorldPoint spot;
		// Centre (moved by a map load), outer radius, distance along the path, direction (1 or -1), lane radii.
		double x;
		double y;
		final double radius;
		final double along;
		private final int way;
		// Each lane's radius: always round, never fitted to the banks (fitted lanes dented or shrank, and looked broken).
		final double[] lanes;
		// Whether lane 0 is for shrimps and anchovies only.
		private final boolean krillLane;
		// Centre's offset across the path (left positive) and the room either side there.
		private double across;
		private double room;
		// How far its middle is from its own place by its spot, and how far it's to be: out at the bobber while its spot
		// is fished with a rod; and the bobber that was worked out for, or null.
		private double outX;
		private double outY;
		private double wantX;
		private double wantY;
		private LocalPoint bobber;
		// Whether it was last fished with a rod, so its fish flock.
		private boolean rod;
		// Client tick it started waiting for a passing fish while fished and not full, or -1; the next filler
		// fish's client tick once it's waited too long, or -1; and the client tick it was last fished.
		private int waitingSince = -1;
		private int nextFill = -1;
		// Shore rings: the client tick the next fish of each kind may grow in.
		private final Map<Integer, Integer> nextOf = new HashMap<>();
		// Shrimps and anchovies streaming in when fishing starts: the way they come from, and the client tick the
		// stream ends.
		private double krillWay;
		private int krillUntil = -1;
		private int fishedAt = -1;

		private Circle(NPC npc, River river, double x, double y, int way)
		{
			this.npc = npc;
			spot = npc.getWorldLocation();
			this.x = x;
			this.y = y;
			this.way = way;
			radius = CIRCLE_SIZE;
			// Spots with shrimps and anchovies have one more lane inside the others, for them only (lane 0).
			int[][] shore = ShoreFish.SPOTS.get(npc.getId());
			krillLane = shore != null && Arrays.stream(shore[0]).anyMatch(ShoreFish::isKrill);
			int count = CIRCLE_LANES + (krillLane ? 1 : 0);
			lanes = new double[count];
			for (int lane = 0; lane < count; lane++)
			{
				lanes[lane] = Math.max(8, radius - (count - 1 - lane) * CIRCLE_LANE_SPACING);
			}
			if (river.pathX == null)
			{
				along = 0;
				across = 0;
				room = Double.MAX_VALUE;
				return;
			}
			along = river.nearest(x, y);
			place(river, along);
		}

		/**
		 * Works out where its middle is across the path, at a distance along it.
		 */
		private void place(River river, double s)
		{
			double[] at = new double[5];
			river.at(s, at);
			across = (x - at[0]) * -at[3] + (y - at[1]) * at[2];
			room = at[4];
		}
	}

	static final class Body
	{
		private final RuneLiteObject object;
		// Distance along the path, place across it (a share of the room), heading (game angle units) and its turn per
		// client tick.
		private double s;
		private final double across;
		private double facing;
		private final double turn;
		private final int bobPhase;
		// Where it is, easing towards its place on the path; NaN until placed.
		double x = Double.NaN;
		double y;
		// How narrow the river is where it is: 0 wide (spins), 1 narrow (lines up).
		double narrow;
		// How far down it is on fish divers, local units.
		private double depth;
		int growingSince;
		int shrinkingSince = -1;
		private int step = 1;

		private Body(RuneLiteObject object, double s, int cycle, FishRandom random)
		{
			this.object = object;
			this.s = s;
			across = random.nextDouble(-BODY_WANDER, BODY_WANDER);
			facing = random.nextDouble(2048);
			turn = random.nextDouble(-BODY_TURN, BODY_TURN);
			bobPhase = random.nextInt(BODY_BOB_CYCLES);
			growingSince = cycle;
		}
	}

	static final class Swimmer
	{
		final RuneLiteObject fish;
		private final int item;
		final Look look;
		// Position, heading (radians), distance along the path; and the heading's cos and sin, kept with it.
		double x;
		double y;
		private double facing;
		private double s;
		double headX = 1;
		double headY;
		// The side channel it's swimming down, or null, and how far along it; and the last fork it came to.
		private Branch branch;
		private double branchS;
		private Branch fork;
		// Last steering target, for debug drawing.
		double targetX;
		double targetY;
		// Circle and lane, or null; circles already decided about.
		Circle circle;
		private int circleLane;
		// Shrimps and anchovies circling: how far up between their ring height and the surface, 0 to 1.
		private final double height = FishRandom.SHARED.nextDouble();
		// Least depth past its sink it ever swims at (a spot's own karambwan with see-through water: all under it).
		private int keepUnder;
		private final Set<Circle> decided = new LinkedHashSet<>();
		// A filler fish's circle, joined when it gets there, or null.
		private Circle bound;
		// Lobsters kept at a cage spot: the spot, and where it was when they came.
		private NPC home;
		private int homeX;
		private int homeY;
		// Lobsters with 117 HD's bed: how deep they are, and their nose tip from swimming up or down to it.
		private double lobsterUnder = Double.NaN;
		private double lobsterTip;
		// Lakes, on its own: where it's heading; the client tick it sets off from a pause, or -1; and the client
		// tick a scattered (or any lone karambwanji) fish starts looking for a school, or -1.
		private double goalX = Double.NaN;
		private double goalY;
		int setOffAt = -1;
		private int regroupAt = -1;
		// Circle being passed and side (1 left, -1 right), or null and 0.
		private Circle passing;
		private int passSide;
		// Own speed share, lane across the river, surge phase.
		private double speed;
		private double across;
		// Client tick a scatter burst ends, or -1.
		private int burstUntil = -1;
		// Where it last moved from, and since when (client tick), to tell when it's stuck.
		private double stillX;
		private double stillY;
		private int stillSince = -1;
		// Only at my spot, on a lake: the client tick it was last neither circling nor on its way to a circle, or -1.
		private int freeSince = -1;
		private final int surgePhase;
		// Own wander, used when not in a group.
		private final Glide wander;
		// Its group, or null, and its place across the group, local units.
		Group group;
		private double slot;
		// And its place along the group, ahead when more than 0, local units.
		private double slotAlong;
		// Its size against a trout's, scaling the room it keeps.
		private double scale = 1;
		// Its place in the shoal's byAlong this tick.
		private int order;
		// Repulsion from nearby fish, eased: from other fish, and from groupmates.
		private double repelX;
		private double repelY;
		private double groupRepelX;
		private double groupRepelY;
		// Lakes: the push away from banks, eased.
		private double bankX;
		private double bankY;
		// Extra depth while swimming down the river (0 without see-through water), and how deep it is now.
		private int deep;
		private double depthNow;
		// How far nose up it points rising (less than 0 sinking), eased.
		private double depthTip;
		// On a fish surfacer: up quickly, and no new bobs.
		private boolean surfacing;
		// Intended heading, eased; NaN until first set.
		private double steer = Double.NaN;
		// The heading it last decided to aim for, and the water's height under it then (or MIN_VALUE to read again);
		// circling, how much faster or slower it goes to even out the gaps in its lane, decided then too.
		private double aim = Double.NaN;
		private double evening = 1;
		double surface = Integer.MIN_VALUE;
		// The water's height change per local unit along its heading, as last read, and where it was then placed, so
		// between reads it's carried along the slope.
		private double surfaceSlope;
		private double placedX;
		private double placedY;
		private double swimming;
		// Current offset across the path, local units, left positive.
		private double lateral;
		// Grow/shrink start ticks (-1 if not), size steps, tip in PITCH_STEPs.
		int growingSince = -1;
		int shrinkingSince = -1;
		private int step;
		private int wantStep;
		// Its size steps from nothing to full size.
		private final int steps;
		private int pitch;
		// Lobsters on the bed: banked to its slope across their heading, in tilt steps.
		private int bank;
		// Kinds whose arms wiggle at sea (karambwan) wiggle here too, at full size: frame shown, and how far through
		// the frames (0 to WIGGLE_FRAMES).
		private final boolean wiggles;
		private double wiggle;
		private int frame;
		// Its turn rate (radians per client tick), eased, and its lean into turns, degrees, right side down.
		private double turning;
		private double lean;
		// Its kind's tuning; whether it wags and leans by it instead (lakebend at a lake or shore, riverbend in a
		// river): never bobbing, and tipped only with the water's slope and through leaps; and its head's
		// bend into turns (degrees), eased.
		private final SeaTuning.Tune tune;
		private boolean tuned;
		private double headBend;
		// Nose up along the water's slope, degrees: as last read, and eased towards it.
		private double slopeWant;
		private double slope;
		// Climbing: the share of its speed that goes along the ground (the rest goes up), so it swims up the water
		// at its usual speed rather than seeming to rush up it.
		private double along = 1;
		// The client tick its leap started (-1 if not), its eased nose-up from the leap, and when it may next leap (a
		// while after being made or scattering).
		int leapingSince = -1;
		private int leapsFrom;
		// This leap's height.
		private double leapHeight;
		// The client tick it leaps with its school, following one that has, or -1.
		private int leapsWithSchool = -1;
		private double leapTip;
		// Caught: shrinks away once in its lane.
		private boolean caught;
		// Whether it's drawn, and how far it's grown into sight (0 to 1): fish grow in coming within the fish range
		// along the river and shrink going out of it, then swim on unseen; apart from growing in and shrinking away.
		boolean shown;
		double inSight;
		// Flocking round a ring: its whim's way, and as last decided, its push from fish too near, its school's way and
		// the way to its middle (each 0 for none).
		private double whim;
		private double awayX;
		private double awayY;
		private double wayX;
		private double wayY;
		private double inX;
		private double inY;
		// Which way it circles: 1 with its ring, -1 against it (a few shrimps and anchovies).
		int ringWay = 1;
		private double wag;
		// How calm it is from pausing on a lake, 0 to 1.
		private double calm;
		// Bob timer.
		private int bobClock;

		private Swimmer(RuneLiteObject fish, int item, FishRandom random)
		{
			this.fish = fish;
			this.item = item;
			look = FishModels.look(item);
			speed = (100 + random.nextInt(-SPEED_SPREAD, SPEED_SPREAD + 1)) / 100.0;
			across = random.nextDouble(-1, 1) * SPREAD;
			wander = new Glide(random);
			surgePhase = random.nextInt(SURGE_CYCLES);
			wag = random.nextDouble(2 * Math.PI);
			bobClock = random.nextInt(BOB_CYCLES + BOB_REST_CYCLES);
			wiggles = FishModels.wiggles(item);
			tune = SeaTuning.tune(item);
			steps = growSteps(item);
			wiggle = random.nextDouble(FishModels.WIGGLE_FRAMES);
		}
	}

	final Client client;
	private final FishModels models;
	final List<Shoal> shoals = new ArrayList<>();
	// Spot whose menu option the player last chose, and the fish that option draws (null for all).
	private NPC chosenSpot;
	private int[] chosenFish;
	// Whether that option fishes with a rod.
	private boolean chosenRod;
	// Stretches mapped while the plugin starts, to warm the mapping code up: a fixed total shared out among the
	// rivers, so more bakes don't make starting slower.
	private static final int WARM_STRETCHES = 80;
	// Lakes mapped while the plugin starts, likewise a fixed total shared out among them.
	private static final int WARM_LAKES = 20;
	// Baked water and paths, by each river or lake's first point.
	final Map<WorldPoint, Baked> baked = new HashMap<>();
	// The warm-up's time at plugin start, ms, for the debug plugin.
	double warmUpMs;
	// Where the debug plugin, when it's loaded, times things; else nothing.
	static Probe probe = Probe.NONE;
	// Kept between gap checks, for the fish's places along the river.
	private double[] gapsAlong = new double[0];
	// Kept between game ticks, for every river and lake to check.
	private final List<WorldPoint[]> everyRoute = new ArrayList<>();
	// Rivers and lakes being mapped, a step a client tick; and spots waiting on one now open, given rings a tick apart.
	private final List<Opening> openings = new ArrayList<>();
	private final Deque<NPC> toAttach = new ArrayDeque<>();
	// River and lake spots in the scene; with fish only at the spot being fished, a river or lake opens only once one
	// of its spots is near the player.
	private final Set<NPC> riverSpots = new LinkedHashSet<>();
	// Kept between game ticks: each river or lake's nearest spot to the player, tiles.
	private final Map<WorldPoint[], Double> spotApart = new LinkedHashMap<>();
	// Where each spot tile's ring goes, from the spot (east, north, local units), worked out the first time.
	final Map<WorldPoint, double[]> ringPlaces = new HashMap<>();
	// Rivers and lakes that couldn't be mapped since the last map load.
	final Set<WorldPoint[]> unmappable = new LinkedHashSet<>();
	// Rivers and lakes (by first point) logged as out of sight, so it's logged once until they're next mapped.
	private final Set<WorldPoint> saidOutOfSight = new HashSet<>();
	// Whether fish swim in groups (schooled) or each on its own (random); and whether only fish coming to the spot
	// being fished swim (none down the rivers or round the lakes).
	private boolean schooled = true;
	private boolean onlyAtSpot;
	// Fish spacing times this, from the player's River amount.
	private double spacingScale = 1;
	// The same for lakes and shores, from the player's Free roam amount.
	private double lakeSpacingScale = 1;
	// River spacing times this too: grows while all rivers together have more fish than RIVER_FISH_TARGET (times the
	// River amount).
	double crowding = 1;
	int riverFish;
	private int nextCrowding;
	// Set when a river or lake goes, so the plugin frees models no longer needed.
	boolean shoalGone;
	// The river fish CROWDING_LOOK game ticks ago, and game ticks since.
	private int lookedFish;
	private int lookedAgo;
	// While a shoal comes into sight: start each fish growing up to GROW_STAGGER client ticks late.
	private boolean stagger;
	private static final int GROW_STAGGER = 25;
	// Whether the water is see-through (117 HD), so fish can swim deep.
	private boolean seeThrough;
	// Whether river fish, and lake and shore fish, are shown (player settings).
	private boolean riversShown = true;
	private boolean freeRoamShown = true;
	// Reused each tick: spots that moved, and fish circling each circle.
	private final List<NPC> moved = new ArrayList<>();
	private final Map<Circle, Integer> circling = new LinkedHashMap<>();
	// What the local player is interacting with this tick.
	private Actor fishingNow;
	// Where the player's bobber floats, or null while it's not out.
	LocalPoint bobber;
	// Kinds' lengths, as measured.
	private final Map<Integer, Double> lengths = new HashMap<>();
	// The body model at each grow step, made when first needed.
	private final Model[] bodyModels = new Model[GROW_STEPS + 1];
	// Scratch for River.at.
	private final double[] point = new double[5];
	// A circling fish's lane point ahead, worked out every tick.
	private final double[] circlePoint = new double[2];

	RiverSpotFish(Client client, FishModels models)
	{
		this.client = client;
		this.models = models;
		// The plugin's bakes, listed in baked/index.txt.
		Map<String, String> texts = new LinkedHashMap<>();
		for (String name : readLines(RiverSpotFish.class.getResourceAsStream("baked/index.txt")))
		{
			if (!name.isBlank())
			{
				texts.put(name.trim(), String.join("\n",
					readLines(RiverSpotFish.class.getResourceAsStream("baked/" + name.trim() + ".txt"))));
			}
		}
		texts.forEach(this::addBaked);
	}

	/**
	 * Maps stretches of each baked river a few times, keeping nothing, so Java has compiled the mapping code before
	 * the first real map. Runs at plugin start, before any game events.
	 */
	void warmUp()
	{
		long started = System.nanoTime();
		int reach = range() + MAP_MORE;
		// Starting a river's fish too, on a throwaway shoal: models queued on a spare list never made.
		FishModels spare = new FishModels(client);
		FishRandom random = FishRandom.SHARED;
		List<Baked> rivers = new ArrayList<>();
		List<Baked> lakes = new ArrayList<>();
		for (Baked saved : baked.values())
		{
			if (saved.lake)
			{
				lakes.add(saved);
			}
			else if (saved.pathX != null)
			{
				rivers.add(saved);
			}
		}
		// Each river in turn, a stretch at a time, further along it each time round.
		int rounds = rivers.isEmpty() ? 0 : (WARM_STRETCHES + rivers.size() - 1) / rivers.size();
		for (int k = 0; k < WARM_STRETCHES && !rivers.isEmpty(); k++)
		{
			Baked saved = rivers.get(k % rivers.size());
			int points = saved.pathX.length;
			// A stretch round a place along the river, in world coordinates (a scene based at 0).
			int middle = points * (k / rivers.size() + 1) / (rounds + 1);
			int from = Math.max(0, middle - 2 * reach);
			int to = Math.min(points - 1, middle + 2 * reach);
			int tileX = (int) saved.pathX[middle] / 128;
			int tileY = (int) saved.pathY[middle] / 128;
			River river = new River((tileX - reach) * 128, (tileY - reach) * 128, (2 * reach + 1) * PER_TILE,
				(2 * reach + 1) * PER_TILE);
			bakedWet(saved, 0, 0, river);
			clearances(river);
			int[] ends = {(int) saved.pathX[from], (int) saved.pathY[from], (int) saved.pathX[to], (int) saved.pathY[to]};
			if (bakedPath(river, saved, 0, 0, ends))
			{
				bakedBranches(river, saved, 0, 0);
				river.at(river.nearest(river.pathX[0], river.pathY[0]), point);
				double[] away = awayFromBank(river, point[0], point[1]);
				roundRing(river, point[0] + away[0] * CIRCLE_OFFSET, point[1] + away[1] * CIRCLE_OFFSET);
				Shoal shoal = new Shoal(saved.route, 0, 0, river, KIND_FISH.get(bakedKind(saved.route[0])), 0,
					fishCount(saved.route, river, false), null);
				queueModels(spare, shoal.kinds, false);
				shoal.spacing = riverSpacing(saved.route);
				updateWindow(shoal);
				fillStretch(shoal, shoal.windowFrom, shoal.windowTo, random);
			}
		}
		// Each lake in turn, whole, as it's mapped.
		for (int k = 0; k < WARM_LAKES && !lakes.isEmpty(); k++)
		{
			Baked lake = lakes.get(k % lakes.size());
			int[] bounds = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
			for (WorldPoint spawn : lake.route)
			{
				include(bounds, spawn.getX(), spawn.getY());
			}
			River river = new River((bounds[0] - LAKE_MARGIN) * 128, (bounds[1] - LAKE_MARGIN) * 128,
				(bounds[2] - bounds[0] + 2 * LAKE_MARGIN + 1) * PER_TILE, (bounds[3] - bounds[1] + 2 * LAKE_MARGIN + 1) * PER_TILE);
			bakedWet(lake, 0, 0, river);
			clearances(river);
			lakeRoom(river);
		}
		warmUpMs = (System.nanoTime() - started) / 1e6;
		log.debug("River mapping warmed up in {} ms", Math.round(warmUpMs * 10) / 10.0);
	}

	/**
	 * The lines of a text resource, none if it isn't there.
	 */
	private static List<String> readLines(InputStream in)
	{
		if (in == null)
		{
			return List.of();
		}
		try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8)))
		{
			List<String> lines = new ArrayList<>();
			for (String line = reader.readLine(); line != null; line = reader.readLine())
			{
				lines.add(line);
			}
			return lines;
		}
		catch (IOException e)
		{
			log.warn("Couldn't read a bake", e);
			return List.of();
		}
	}

	/**
	 * Takes each river, lake and shore from a bake file's text (each starts at its "route", "lake" or "shore" line),
	 * under the file's name. Returns their first points.
	 */
	List<WorldPoint> addBaked(String name, String text)
	{
		List<WorldPoint> firsts = new ArrayList<>();
		StringBuilder part = new StringBuilder();
		for (String line : (text + "\nroute").split("\n"))
		{
			if ((line.startsWith("route") || line.startsWith("lake") || line.startsWith("shore")) && part.length() > 0)
			{
				WorldPoint first = addOneBaked(name, part.toString());
				if (first != null)
				{
					firsts.add(first);
				}
				part.setLength(0);
			}
			part.append(line).append('\n');
		}
		return firsts;
	}

	/**
	 * Takes one river or lake from its text: its route or spawn points, water, path and the rest, under its file's
	 * name; replacing the one of the same first point. Returns its first point, or null if it has no route.
	 */
	private WorldPoint addOneBaked(String name, String text)
	{
		Baked saved = readBaked(name, new BufferedReader(new StringReader(text)));
		if (saved == null || saved.route == null)
		{
			log.debug("Bake {} has no route or lake line", name);
			return null;
		}
		WorldPoint first = saved.route[0];
		List<WorldPoint[]> list = saved.lake ? lakes : routes;
		WorldPoint[] old = null;
		for (WorldPoint[] route : routesAndLakes())
		{
			old = route[0].equals(first) ? route : old;
		}
		if (old != null && Arrays.equals(old, saved.route) && list.contains(old))
		{
			// The same route: keep it, as the rivers in sight go by it.
			saved.route = old;
		}
		else
		{
			routes.remove(old);
			lakes.remove(old);
			list.add(saved.route);
		}
		baked.put(first, saved);
		NAMES.put(first, name);
		return first;
	}

	// Each kind of mark's word in a baked file: fish blockers, allowers, surfacers, divers and hiding spots. Kinds 0
	// and 1 replace each other on a tile, as do 2 and 3.
	static final String[] MARK_WORDS = {"block", "allow", "surface", "dive", "hide"};

	static Baked readBaked(String name, BufferedReader reader)
	{
		List<int[]> runs = new ArrayList<>();
		double[] path = new double[0];
		int pathCount = 0;
		List<Map<WorldPoint, String>> marks = new ArrayList<>();
		for (String word : MARK_WORDS)
		{
			marks.add(new HashMap<>());
		}
		List<int[]> branchStops = new ArrayList<>();
		List<int[]> branchPaths = new ArrayList<>();
		List<Integer> branchShares = new ArrayList<>();
		WorldPoint[] route = null;
		boolean lake = false;
		int fishShare = 100;
		String kind = "lure";
		boolean ringsGrow = false;
		boolean lobstersRoam = false;
		int homeLeast = -1;
		int homeMost = -1;
		int sharkShare = 100;
		boolean ownSpots = false;
		int current = 0;
		try
		{
			int x0 = 0;
			int y = 0;
			int pathX = 0;
			int pathY = 0;
			for (String line = reader.readLine(); line != null; line = reader.readLine())
			{
				String[] parts = line.trim().split(" ");
				if (parts[0].isEmpty())
				{
					continue;
				}
				if (parts[0].equals("water"))
				{
					x0 = Integer.parseInt(parts[1]);
					y = Integer.parseInt(parts[2]);
				}
				else if (parts[0].equals("fish"))
				{
					fishShare = Integer.parseInt(parts[1]);
				}
				else if (parts[0].equals("kind") && KIND_FISH.containsKey(parts[1]))
				{
					kind = parts[1];
				}
				else if (parts[0].equals("rings") && parts.length > 1 && parts[1].equals("grow"))
				{
					ringsGrow = true;
				}
				else if (parts[0].equals("lobsters") && parts.length > 1 && parts[1].equals("roam"))
				{
					lobstersRoam = true;
				}
				else if (parts[0].equals("home") && parts.length > 3 && parts[1].equals("lobsters"))
				{
					homeLeast = Integer.parseInt(parts[2]);
					homeMost = Math.max(homeLeast, Integer.parseInt(parts[3]));
				}
				else if (parts[0].equals("sharks") && parts.length > 1)
				{
					sharkShare = Integer.parseInt(parts[1]);
				}
				else if (parts[0].equals("own") && parts.length > 1 && parts[1].equals("spots"))
				{
					ownSpots = true;
				}
				else if (parts[0].equals("current") && parts.length > 1)
				{
					current = parts[1].equals("clockwise") ? 1 : parts[1].equals("anticlockwise") ? -1 : 0;
				}
				else if (parts[0].equals("route") || parts[0].equals("lake") || parts[0].equals("shore"))
				{
					// A shore is a lake of shore fish (its water along a coast).
					lake = !parts[0].equals("route");
					kind = parts[0].equals("shore") ? "sea" : kind;
					int plane = Integer.parseInt(parts[1]);
					route = new WorldPoint[(parts.length - 2) / 2];
					for (int k = 0; k < route.length; k++)
					{
						route[k] = new WorldPoint(Integer.parseInt(parts[2 + 2 * k]), Integer.parseInt(parts[3 + 2 * k]), plane);
					}
				}
				else if (parts[0].equals("branch"))
				{
					int[] stops = new int[parts.length - 1];
					for (int k = 1; k < parts.length; k++)
					{
						stops[k - 1] = Integer.parseInt(parts[k]);
					}
					branchStops.add(stops);
					branchPaths.add(new int[0]);
					branchShares.add(-1);
				}
				else if (parts[0].equals("bshare") && !branchShares.isEmpty())
				{
					branchShares.set(branchShares.size() - 1, Integer.parseInt(parts[1]));
				}
				else if ((parts[0].equals("bpath") || parts[0].equals("bstep")) && !branchPaths.isEmpty())
				{
					// Points on from the branch's last, or from nothing for its first.
					int[] points = branchPaths.get(branchPaths.size() - 1);
					int at = points.length;
					points = Arrays.copyOf(points, at + parts.length - 1);
					for (int k = 1; k + 1 < parts.length; k += 2)
					{
						points[at + k - 1] = (at + k - 1 >= 2 ? points[at + k - 3] : 0) + Integer.parseInt(parts[k]);
						points[at + k] = (at + k - 1 >= 2 ? points[at + k - 2] : 0) + Integer.parseInt(parts[k + 1]);
					}
					branchPaths.set(branchPaths.size() - 1, points);
				}
				else if (Arrays.asList(MARK_WORDS).contains(parts[0]))
				{
					marks.get(Arrays.asList(MARK_WORDS).indexOf(parts[0])).put(new WorldPoint(Integer.parseInt(parts[1]),
						Integer.parseInt(parts[2]), Integer.parseInt(parts[3])), parts[4]);
				}
				else if (parts[0].equals("path") || parts[0].equals("step"))
				{
					boolean start = parts[0].equals("path");
					path = Arrays.copyOf(path, pathCount + parts.length - 1);
					for (int k = 1; k + 1 < parts.length; k += 2)
					{
						pathX = (start ? 0 : pathX) + Integer.parseInt(parts[k]);
						pathY = (start ? 0 : pathY) + Integer.parseInt(parts[k + 1]);
						path[pathCount++] = pathX;
						path[pathCount++] = pathY;
					}
				}
				else
				{
					// Rows of water, each maybe repeated.
					for (String piece : line.split(","))
					{
						String[] row = piece.trim().split(" ");
						int skip = 0;
						int repeats = 1;
						if (row[0].endsWith("*"))
						{
							repeats = Integer.parseInt(row[0].substring(0, row[0].length() - 1));
							skip = 1;
						}
						for (int r = 0; r < repeats; r++, y++)
						{
							int x = x0;
							for (int k = skip; k + 1 < row.length; k += 2)
							{
								int from = x + Integer.parseInt(row[k]);
								x = from + Integer.parseInt(row[k + 1]);
								runs.add(new int[]{y, from, x});
							}
						}
					}
				}
			}
		}
		catch (IOException | RuntimeException e)
		{
			log.warn("Couldn't read the bake {}", name, e);
			return null;
		}
		if (runs.isEmpty())
		{
			// Not baked yet: only its route.
			runs.add(new int[]{0, 0, 0});
		}
		int minY = Integer.MAX_VALUE;
		int maxY = Integer.MIN_VALUE;
		for (int[] run : runs)
		{
			minY = Math.min(minY, run[0]);
			maxY = Math.max(maxY, run[0]);
		}
		int[] perRow = new int[maxY - minY + 1];
		for (int[] run : runs)
		{
			perRow[run[0] - minY]++;
		}
		int[][] rows = new int[perRow.length][];
		for (int j = 0; j < rows.length; j++)
		{
			rows[j] = new int[perRow[j] * 2];
			perRow[j] = 0;
		}
		for (int[] run : runs)
		{
			int[] row = rows[run[0] - minY];
			row[perRow[run[0] - minY]++ * 2] = run[1];
			row[perRow[run[0] - minY] * 2 - 1] = run[2];
		}
		double[] pathX = null;
		double[] pathY = null;
		if (pathCount >= 4)
		{
			pathX = new double[pathCount / 2];
			pathY = new double[pathCount / 2];
			for (int k = 0; k < pathX.length; k++)
			{
				pathX[k] = path[2 * k];
				pathY[k] = path[2 * k + 1];
			}
		}
		Baked saved = new Baked(minY, rows, pathX, pathY, marks);
		saved.route = route;
		saved.lake = lake;
		saved.fishShare = fishShare;
		saved.kind = kind;
		saved.ringsGrow = ringsGrow;
		saved.lobstersRoam = lobstersRoam;
		saved.homeLeast = homeLeast;
		saved.homeMost = homeMost;
		saved.sharkShare = sharkShare;
		saved.ownSpots = ownSpots;
		saved.current = current;
		saved.branchStops.addAll(branchStops);
		saved.branchPaths.addAll(branchPaths);
		saved.branchShares.addAll(branchShares);
		return saved;
	}

	/**
	 * Adds a river spot's circle to its route's shoal, starting the shoal if needed.
	 */
	void add(NPC spot)
	{
		if (spotKind(spot.getId()) == null)
		{
			return;
		}
		riverSpots.add(spot);
		if (shoalOf(spot) != null || onlyAtSpot && !nearPlayer(spot))
		{
			return;
		}
		LocalPoint at = tileOf(spot);
		WorldView view = client.getTopLevelWorldView();
		WorldPoint[] route = routeFor(spot);
		if (at == null || view == null || route == null)
		{
			return;
		}
		Shoal shoal = shoalFor(route);
		if (shoal == null)
		{
			// Waits for it to be mapped.
			open(view, route, spot.getWorldLocation().getPlane(), spot);
			return;
		}
		// A lake spot must be on its water.
		if (!shoal.lake || onWater(shoal.river, at))
		{
			attach(shoal, spot, at);
		}
		else
		{
			log.debug("{}: spot {} at {} isn't on its water, no ring", label(route), spot.getId(), spot.getWorldLocation());
		}
	}

	private Opening openingFor(WorldPoint[] route)
	{
		for (Opening opening : openings)
		{
			if (opening.mapping.route == route)
			{
				return opening;
			}
		}
		return null;
	}

	private Shoal shoalFor(WorldPoint[] route)
	{
		for (Shoal shoal : shoals)
		{
			if (shoal.route == route)
			{
				return shoal;
			}
		}
		return null;
	}

	/**
	 * Whether a place is on the water or within a tile of it.
	 */
	private static boolean onWater(River river, LocalPoint at)
	{
		for (int dx = -128; dx <= 128; dx += 128)
		{
			for (int dy = -128; dy <= 128; dy += 128)
			{
				if (river.isWater(at.getX() + dx, at.getY() + dy))
				{
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * Opens rivers within their load range and lakes within FISH_RANGE, plus ACTIVE_MORE tiles, and starts closing
	 * those beyond plus LEAVE_MORE (only at my spot: measured to spots). Unmappable routes wait for a map load.
	 */
	void activate()
	{
		Player player = client.getLocalPlayer();
		WorldView view = client.getTopLevelWorldView();
		if (player == null || view == null)
		{
			return;
		}
		WorldPoint me = player.getWorldLocation();
		int cycle = client.getGameCycle();
		List<WorldPoint[]> all = everyRoute;
		all.clear();
		all.addAll(routes);
		all.addAll(lakes);
		// Each spot's river or lake worked out once: how near its nearest spot is, and spots near enough opened.
		spotApart.clear();
		for (NPC spot : onlyAtSpot ? riverSpots : Set.<NPC>of())
		{
			WorldPoint at = spot.getWorldLocation();
			WorldPoint[] route = at.getPlane() == me.getPlane() ? routeFor(spot) : null;
			if (route == null)
			{
				continue;
			}
			double apart = at.distanceTo2D(me);
			spotApart.merge(route, apart, Math::min);
			if (apart <= range() + ACTIVE_MORE && !unmappable.contains(route) && shoalOf(spot) == null)
			{
				add(spot);
			}
		}
		for (WorldPoint[] route : all)
		{
			double apart = onlyAtSpot ? spotApart.getOrDefault(route, Double.MAX_VALUE) : reachTo(route, me);
			int range = isLake(route) && !onlyAtSpot ? FISH_RANGE : range();
			Shoal shoal = shoalFor(route);
			if (shoal == null)
			{
				if (!onlyAtSpot && apart <= range + ACTIVE_MORE && !unmappable.contains(route))
				{
					open(view, route, me.getPlane(), null);
				}
			}
			else if (apart > range + LEAVE_MORE)
			{
				shoal.farSince = shoal.farSince >= 0 ? shoal.farSince : cycle;
			}
			else
			{
				shoal.farSince = -1;
			}
		}
	}

	/**
	 * Whether a spot is within the range (plus ACTIVE_MORE) of the player.
	 */
	private boolean nearPlayer(NPC spot)
	{
		Player player = client.getLocalPlayer();
		WorldPoint me = player == null ? null : player.getWorldLocation();
		WorldPoint at = spot.getWorldLocation();
		return me != null && at.getPlane() == me.getPlane() && at.distanceTo2D(me) <= range() + ACTIVE_MORE;
	}

	/**
	 * Tiles from a place to a route's line through its waypoints, or to a lake's water round its spawn points;
	 * endless on another plane.
	 */
	private double reachTo(WorldPoint[] route, WorldPoint me)
	{
		if (route[0].getPlane() != me.getPlane())
		{
			return Double.MAX_VALUE;
		}
		return isLake(route) ? Math.max(0, toSpawns(route, me.getX(), me.getY()) - LAKE_RADIUS)
			: toLine(route, me.getX(), me.getY());
	}

	/**
	 * Tiles from a tile to a route's line through its points.
	 */
	static double toLine(WorldPoint[] route, int x, int y)
	{
		double nearest = Double.MAX_VALUE;
		for (int k = 0; k + 1 < route.length; k++)
		{
			double ax = route[k].getX();
			double ay = route[k].getY();
			double bx = route[k + 1].getX() - ax;
			double by = route[k + 1].getY() - ay;
			double t = Math.max(0, Math.min(1, ((x - ax) * bx + (y - ay) * by) / Math.max(1, bx * bx + by * by)));
			nearest = Math.min(nearest, hypot(x - ax - bx * t, y - ay - by * t));
		}
		return nearest;
	}

	/**
	 * Tiles from a tile to a lake's nearest spawn point.
	 */
	static double toSpawns(WorldPoint[] lake, int x, int y)
	{
		double nearest = Double.MAX_VALUE;
		for (WorldPoint spawn : lake)
		{
			nearest = Math.min(nearest, hypot(spawn.getX() - x, spawn.getY() - y));
		}
		return nearest;
	}

	/**
	 * Starts mapping a river or lake, unless it's already being mapped; a spot, if any, waits for it.
	 */
	private void open(WorldView view, WorldPoint[] route, int plane, NPC spot)
	{
		// Only baked rivers and lakes have fish, and only the kinds switched on (player settings).
		Baked saved = baked.get(route[0]);
		if (saved == null || !(saved.lake ? freeRoamShown : riversShown))
		{
			return;
		}
		Opening opening = openingFor(route);
		if (opening == null)
		{
			opening = new Opening(new Mapping(view, route, plane));
			openings.add(opening);
		}
		if (spot != null && !opening.spots.contains(spot))
		{
			opening.spots.add(spot);
		}
	}

	/**
	 * Takes each river and lake being mapped a step on, once a client tick; one done is filled with fish and given its
	 * waiting spots' circles.
	 */
	private void advanceOpenings()
	{
		// One waiting spot a tick gets its ring.
		NPC waiting = toAttach.poll();
		if (waiting != null)
		{
			add(waiting);
		}
		for (Iterator<Opening> all = openings.iterator(); all.hasNext(); )
		{
			Opening opening = all.next();
			Mapping mapping = opening.mapping;
			long started = System.nanoTime();
			if (!opening.mapped)
			{
				if (!mapping.step())
				{
					note(opening, started, mapping.step - 1);
					continue;
				}
				if (mapping.river == null)
				{
					all.remove();
					unmappable.add(mapping.route);
					continue;
				}
				// Filled with fish next tick.
				opening.mapped = true;
				note(opening, started, mapping.step - 1);
				continue;
			}
			all.remove();
			startShoal(mapping);
			toAttach.addAll(opening.spots);
			note(opening, started, MAP_STEPS);
			double total = Arrays.stream(opening.steps).sum();
			probe.mapped(label(mapping.route) + " start", total, opening.steps);
			log.debug("{} started over {} client ticks, {} ms in all", label(mapping.route), MAP_STEPS + 1,
				Math.round(total * 10) / 10.0);
		}
		// Rivers mapped again as they're walked, a step a tick; the fish swim on the old map until the new one's done.
		for (Shoal shoal : shoals)
		{
			Mapping mapping = shoal.remapping;
			if (mapping == null)
			{
				continue;
			}
			long started = System.nanoTime();
			if (mapping.step())
			{
				shoal.remapping = null;
				if (mapping.river != null)
				{
					swapIn(shoal, mapping);
				}
			}
			probe.mapped(label(shoal.route) + " remap step " + mapping.step, msSince(started), null);
		}
	}

	/**
	 * Notes how long a mapping step took, for the debug plugin.
	 */
	private static void note(Opening opening, long started, int step)
	{
		opening.steps[step] += (System.nanoTime() - started) / 1e6;
	}

	/**
	 * Fills a newly mapped river or lake with fish.
	 */
	/**
	 * Every size queued, to be made a couple a tick rather than all in one frame: the growing ones first, the
	 * smallest at the very front, as new fish start at it and none come until it's made; then the tipped
	 * full-size ones.
	 */
	private static void queueModels(FishModels models, int[] kinds, boolean lake)
	{
		for (int item : kinds)
		{
			for (int step = growSteps(item); step >= 1; step--)
			{
				models.queue(item, size(item, step), 0, 0, true);
			}
			Look look = FishModels.look(item);
			double most = look.rise > 0 ? look.tip / 100.0 * BOB_PITCH : 0;
			int steps = (int) Math.ceil(most / FishModels.pitchStep(item));
			// Tuned kinds are never tipped: their full-size tail poses instead, or wave poses if their bodies ripple;
			// tuned leapers, their leap's tips too, level-tailed.
			boolean tuned = lake ? SeaTuning.tune(item).lakeBend : SeaTuning.tune(item).riverBend;
			if (tuned)
			{
				int leapSteps = kinds == LEAPING_FISH ? (int) Math.ceil(LEAP_PITCH / FishModels.pitchStep(item)) : 0;
				for (int pitch = -leapSteps; pitch <= leapSteps; pitch++)
				{
					models.queue(item, size(item, growSteps(item)), pitch, 0, false);
				}
				int poses = FishModels.wavePoses(item);
				for (int pose = 0; pose < poses; pose++)
				{
					models.queue(item, size(item, growSteps(item)), 0, FishModels.WAVE_FRAME + pose, false);
				}
				for (int tail = -FishModels.TAIL_MOST; poses == 0 && tail <= FishModels.TAIL_MOST; tail++)
				{
					models.queue(item, size(item, growSteps(item)), 0, tail & 15, false);
				}
				continue;
			}
			int frames = FishModels.wiggles(item) ? FishModels.WIGGLE_FRAMES : 1;
			for (int pitch = -steps; pitch <= steps; pitch++)
			{
				for (int frame = 0; frame < frames; frame++)
				{
					models.queue(item, size(item, growSteps(item)), pitch, frame, false);
				}
			}
		}
		for (int item : kinds)
		{
			models.queue(item, size(item, 1), 0, 0, true);
		}
	}

	private Shoal startShoal(Mapping mapping)
	{
		WorldView view = mapping.view;
		WorldPoint[] route = mapping.route;
		saidOutOfSight.remove(route[0]);
		int plane = mapping.plane;
		boolean lake = mapping.lake;
		River river = mapping.river;
		List<double[]> spawns = mapping.spawns;
		int[] kinds = KIND_FISH.get(bakedKind(route[0]));
		queueModels(models, kinds, lake);
		int cycle = client.getGameCycle();
		Shoal shoal = new Shoal(route, plane, view.getId(), river, kinds, cycle, fishCount(route, river, lake),
			lake ? spawns.toArray(new double[0][]) : null);
		shoal.mappedAround = playerTile();
		shoal.ringsGrow = lake && bakedRingsGrow(route[0]);
		shoal.lobstersRoam = lake && bakedLobstersRoam(route[0]);
		shoal.saved = baked.get(route[0]);
		shoal.baseX = view.getBaseX();
		shoal.baseY = view.getBaseY();
		if (lake)
		{
			log.debug("{}: {} water cells, {} fish, rings grow {}", label(route), river.waterCells, shoal.travelling,
				shoal.ringsGrow);
		}
		else
		{
			log.debug("River route {} to {}: path {} long, {} fish", route[0], route[route.length - 1], (int) river.length,
				shoal.travelling);
		}
		shoals.add(shoal);
		FishRandom random = FishRandom.SHARED;
		if (lake)
		{
			// Filled with schools spread across it over the next few ticks.
			shoal.lakeFilling = true;
			shoal.nextSpawn = cycle;
			return shoal;
		}
		// Fish spread evenly along the stretch round the player, a school a tick, nearest first.
		shoal.spacing = riverSpacing(shoal.route);
		updateWindow(shoal);
		fillStretch(shoal, shoal.windowFrom, shoal.windowTo, random);
		shoal.nextSpawn = cycle + spawnGap(random);
		shoal.nextSolo = cycle + (int) (spawnGap(random) * SOLO_EVERY);
		shoal.nextBody = cycle + bodyGap(random);
		return shoal;
	}

	/**
	 * Queues a stretch of river's fill: groups spread evenly along it, and single fish between them when schooled,
	 * nearest the player first, each its place along and how many (0 for a single fish). None with fish only at the
	 * spot being fished; every river fill comes through here.
	 */
	private void fillStretch(Shoal shoal, double from, double to, FishRandom random)
	{
		if (onlyAtSpot)
		{
			return;
		}
		River river = shoal.river;
		double gap = shoal.spacing;
		List<double[]> arrivals = new ArrayList<>();
		for (double along = from + gap * random.nextDouble(); along < Math.min(to, river.length - GROUP_LENGTH); )
		{
			int count = schooled ? random.nextInt(GROUP_LEAST, GROUP_MOST + 1) : 1;
			arrivals.add(new double[]{along, count});
			along += gap * count * (1 + random.nextDouble(-SPAWN_STRAY, SPAWN_STRAY));
		}
		for (double along = from + gap * SOLO_EVERY * random.nextDouble(); schooled && along < to; )
		{
			arrivals.add(new double[]{along, 0});
			along += gap * SOLO_EVERY * (1 + random.nextDouble(-SPAWN_STRAY, SPAWN_STRAY));
		}
		double playerAt = shoal.playerAt;
		arrivals.sort((a, b) -> Double.compare(Math.abs(a[0] - playerAt), Math.abs(b[0] - playerAt)));
		shoal.toFill.addAll(arrivals);
	}

	/**
	 * Whether every kind a shoal shows has its smallest model made.
	 */
	private boolean smallestMade(Shoal shoal)
	{
		for (int item : shoal.kinds)
		{
			if (models.made(item, size(item, 1), 0, 0) == null)
			{
				return false;
			}
		}
		return true;
	}

	/**
	 * Fills a little more of a new river or lake: one school or single fish a client tick, growing in a little out of
	 * step.
	 */
	private void fillSome(Shoal shoal, int cycle, FishRandom random)
	{
		if (shoal.leaving)
		{
			shoal.toFill.clear();
			shoal.lakeFilling = false;
			return;
		}
		double[] arrival = shoal.toFill.poll();
		stagger = true;
		if (arrival != null && arrival[1] == 0)
		{
			spawn(shoal, arrival[0], null, true, cycle, random, kind(shoal.kinds, random, false), null, 0);
		}
		else if (arrival != null)
		{
			spawnGroup(shoal, shoal.kinds, arrival[0], null, true, cycle, random, (int) arrival[1]);
		}
		if (shoal.lakeFilling)
		{
			// Until nothing more comes: full, or no fish to fill with (top-ups carry on from there). A shore waits
			// for its spots to load, as its fish come from them.
			int came = topUp(shoal, openPlace(shoal.river, random), cycle, random);
			shoal.lakeFilling = came > 0 || shoal.shore && shoreWants(shoal).isEmpty();
		}
		stagger = false;
	}

	/**
	 * Fills the empty stretches of a river's window, as newly loaded or newly taken in: wherever fish are more than
	 * EMPTY_GAP spacings apart (more than a school and the room round it), growing in; not once it has its fish.
	 */
	private void fillGaps(Shoal shoal, FishRandom random)
	{
		double gap = shoal.spacing;
		if (gapsAlong.length < shoal.fish.size() + 1)
		{
			gapsAlong = new double[shoal.fish.size() * 2 + 1];
		}
		double[] along = gapsAlong;
		int count = 0;
		for (Swimmer swimmer : shoal.fish)
		{
			if (swimmer.shrinkingSince < 0 && swimmer.circle == null && swimmer.s >= shoal.windowFrom
				&& swimmer.s <= shoal.windowTo)
			{
				along[count++] = swimmer.s;
			}
		}
		// Not when well over what it keeps (groups, and single fish half as many again): the cap the upstream stream
		// has, so bunched fish elsewhere in it don't stop an empty stretch filling.
		if (count >= 2 * windowFish(shoal))
		{
			return;
		}
		along[count++] = shoal.windowTo;
		Arrays.sort(along, 0, count);
		double last = shoal.windowFrom;
		for (int k = 0; k < count; k++)
		{
			double s = along[k];
			if (s - last > EMPTY_GAP * gap)
			{
				fillStretch(shoal, last + gap * 2, s - gap * 2, random);
			}
			last = s;
		}
	}

	private WorldPoint playerTile()
	{
		Player player = client.getLocalPlayer();
		return player == null ? null : player.getWorldLocation();
	}

	/**
	 * Rivers: whether the window's come near a cut end of what's mapped and the player has moved on since, so it
	 * should be mapped again round them.
	 */
	private boolean outgrown(Shoal shoal)
	{
		River river = shoal.river;
		WorldPoint me = playerTile();
		boolean nearEnd = river.cutStart && shoal.playerAt - (range() + REMAP_EDGE) * 128.0 < 0
			|| river.cutEnd && shoal.playerAt + (range() + REMAP_EDGE) * 128.0 > river.length;
		return nearEnd && me != null && (shoal.mappedAround == null || me.distanceTo2D(shoal.mappedAround) >= REMAP_MOVE);
	}

	/**
	 * Tiles along a river either side of the player that keep fish, seen or not.
	 */
	static int loadRange()
	{
		return FISH_RANGE + LOAD_MORE;
	}

	/**
	 * The load range, or a smaller one with fish only at the spot being fished.
	 */
	int range()
	{
		return onlyAtSpot ? SPOT_ONLY_RANGE : loadRange();
	}

	/**
	 * Rivers: centres the stretch with fish on the player's nearest place along the path.
	 */
	private void updateWindow(Shoal shoal)
	{
		Player player = client.getLocalPlayer();
		LocalPoint me = player == null ? null : player.getLocalLocation();
		River river = shoal.river;
		if (me != null)
		{
			shoal.playerAt = river.nearest(me.getX(), me.getY());
		}
		shoal.windowFrom = Math.max(0, shoal.playerAt - range() * 128.0);
		shoal.windowTo = Math.min(river.length, shoal.playerAt + range() * 128.0);
	}

	/**
	 * Rivers: fish kept along the window at their spacing.
	 */
	static int windowFish(Shoal shoal)
	{
		return Math.max(1, (int) Math.round((shoal.windowTo - shoal.windowFrom) / shoal.spacing));
	}

	/**
	 * Rivers: the gap between fish along the path, wider for a river with a smaller share of fish.
	 */
	private double riverSpacing(WorldPoint[] route)
	{
		return TRAVEL_SPACING * spacingScale * crowding * 100 / Math.max(1, bakedFishShare(route[0]));
	}

	/**
	 * Every game tick: counts the river fish (not lakes, not shrinking) and widens or eases back the spacing.
	 */
	private void crowd(int cycle)
	{
		if (cycle < nextCrowding)
		{
			return;
		}
		nextCrowding = cycle + WINDOW_EVERY;
		int count = 0;
		for (Shoal shoal : shoals)
		{
			for (Swimmer swimmer : shoal.lake ? List.<Swimmer>of() : shoal.fish)
			{
				count += swimmer.shrinkingSince < 0 ? 1 : 0;
			}
		}
		riverFish = count;
		boolean falling = count < lookedFish;
		boolean rising = count > lookedFish;
		if (++lookedAgo >= CROWDING_LOOK)
		{
			lookedFish = count;
			lookedAgo = 0;
		}
		int target = riverTarget();
		for (int n = 0; n < Math.min(RIVER_TRIM_MOST, count - target); n++)
		{
			trimRiver(cycle);
		}
		if (count > target && !falling)
		{
			crowding = Math.min(CROWDING_MOST, crowding * (1 + CROWDING_STEP));
		}
		else if (count < target && !rising)
		{
			crowding = Math.max(1, crowding * (1 - CROWDING_STEP));
		}
	}

	/**
	 * How many river fish all rivers together aim for: RIVER_FISH_TARGET times the River amount setting.
	 */
	int riverTarget()
	{
		return (int) Math.round(RIVER_FISH_TARGET / spacingScale);
	}

	/**
	 * Shrinks away the free river fish furthest along from the player, if out of sight.
	 */
	private void trimRiver(int cycle)
	{
		Swimmer furthest = null;
		double furthestApart = FISH_RANGE * 128.0;
		for (Shoal shoal : shoals)
		{
			for (Swimmer swimmer : shoal.lake ? List.<Swimmer>of() : shoal.fish)
			{
				double apart = Math.abs(swimmer.s - shoal.playerAt);
				if (apart > furthestApart && swimmer.circle == null && swimmer.bound == null
					&& swimmer.shrinkingSince < 0)
				{
					furthestApart = apart;
					furthest = swimmer;
				}
			}
		}
		if (furthest != null)
		{
			ungroup(furthest);
			furthest.shrinkingSince = cycle;
		}
	}

	/**
	 * How many fish a river (from its path's length) or lake (from its water) keeps.
	 */
	private int fishCount(WorldPoint[] route, River river, boolean lake)
	{
		if (onlyAtSpot)
		{
			return 0;
		}
		Baked saved = baked.get(route[0]);
		double share = saved == null ? 1 : saved.fishShare / 100.0;
		return Math.max(1, (int) Math.round(share * (lake
			? river.waterCells * CELL * CELL / (LAKE_ROOM * lakeSpacingScale)
			: river.length / (TRAVEL_SPACING * spacingScale))));
	}

	/**
	 * A river or lake's share of fish, percent, 100 if it has no bake.
	 */
	int bakedFishShare(WorldPoint first)
	{
		Baked saved = baked.get(first);
		return saved == null ? 100 : saved.fishShare;
	}

	/**
	 * Whether fish grow in on a lake's rings rather than joining them; false if it has no bake.
	 */
	boolean bakedRingsGrow(WorldPoint first)
	{
		Baked saved = baked.get(first);
		return saved != null && saved.ringsGrow;
	}

	/**
	 * Whether lobsters roam a shore; false if it has no bake.
	 */
	boolean bakedLobstersRoam(WorldPoint first)
	{
		Baked saved = baked.get(first);
		return saved != null && saved.lobstersRoam;
	}

	/**
	 * A river or lake's kind of fish, lure if it has no bake.
	 */
	String bakedKind(WorldPoint first)
	{
		Baked saved = baked.get(first);
		return saved == null ? "lure" : saved.kind;
	}

	/**
	 * Where a spot is, on its tile: a spot that's moved is already on its new tile, though it's still drawn on its way
	 * there a few client ticks.
	 */
	private static LocalPoint tileOf(NPC spot)
	{
		WorldView view = spot.getWorldView();
		return view == null ? null : LocalPoint.fromWorld(view, spot.getWorldLocation());
	}

	/**
	 * The shoal a spot is on, or null.
	 */
	private Shoal shoalOf(NPC spot)
	{
		for (Shoal shoal : shoals)
		{
			if (shoal.circles.containsKey(spot))
			{
				return shoal;
			}
		}
		return null;
	}

	/**
	 * The nearest route of the spot's kind within ROUTE_REACH tiles of it; null for none.
	 */
	private WorldPoint[] routeFor(NPC npc)
	{
		WorldPoint spot = npc.getWorldLocation();
		String kind = spotKind(npc.getId());
		WorldPoint[] best = null;
		double nearest = ROUTE_REACH;
		for (WorldPoint[] route : routes)
		{
			if (route[0].getPlane() != spot.getPlane() || !bakedKind(route[0]).equals(kind))
			{
				continue;
			}
			double d = toLine(route, spot.getX(), spot.getY());
			if (d <= nearest)
			{
				nearest = d;
				best = route;
			}
		}
		if (best != null)
		{
			return best;
		}
		// Or the lake with the spawn point nearest it (lakes side by side, like Catherby's, each take their own spots).
		WorldPoint[] nearestLake = null;
		int nearestSpawn = LAKE_REACH + 1;
		for (WorldPoint[] lake : lakes)
		{
			for (WorldPoint spawn : lake)
			{
				int apart = spot.distanceTo2D(spawn);
				if (spawn.getPlane() == spot.getPlane() && apart < nearestSpawn && bakedKind(lake[0]).equals(kind))
				{
					nearestSpawn = apart;
					nearestLake = lake;
				}
			}
		}
		return nearestLake;
	}

	/**
	 * A river's side channels' picked tiles (world x, y, x, y, ...), empty if it has no bake.
	 */
	List<int[]> bakedBranches(WorldPoint first)
	{
		Baked saved = baked.get(first);
		return saved == null ? List.of() : saved.branchStops;
	}

	/**
	 * Every river and lake.
	 */
	List<WorldPoint[]> routesAndLakes()
	{
		List<WorldPoint[]> all = new ArrayList<>(routes);
		all.addAll(lakes);
		return all;
	}

	boolean isLake(WorldPoint[] route)
	{
		return lakes.contains(route);
	}

	/**
	 * Gives a spot its circle.
	 */
	private void attach(Shoal shoal, NPC spot, LocalPoint at)
	{
		// The tuning spinners' fixed offset, else away from the nearest bank.
		double x;
		double y;
		if (RING_MANUAL)
		{
			x = at.getX() + RING_EAST;
			y = at.getY() + RING_NORTH;
		}
		else
		{
			// Worked out once per spot tile, as the water doesn't change: where the ring's middle is from the spot. Kept
			// only when the spot is on the mapped water; one off the map is placed again once mapped round.
			double[] offset = ringPlaces.get(spot.getWorldLocation());
			if (offset == null)
			{
				double[] away = awayFromBank(shoal.river, at.getX(), at.getY());
				double[] round = roundRing(shoal.river, at.getX() + away[0] * CIRCLE_OFFSET,
					at.getY() + away[1] * CIRCLE_OFFSET);
				offset = new double[]{round[0] - at.getX(), round[1] - at.getY()};
				if (shoal.river.clearanceAt(at.getX(), at.getY()) > 0)
				{
					ringPlaces.put(spot.getWorldLocation(), offset);
				}
			}
			x = at.getX() + offset[0];
			y = at.getY() + offset[1];
		}
		Circle circle = new Circle(spot, shoal.river, x, y, FishRandom.SHARED.nextBoolean() ? 1 : -1);
		log.debug("{}: ring for spot {} at {}, its middle {},{} local units off", label(shoal.route), spot.getId(),
			spot.getWorldLocation(), Math.round(x - at.getX()), Math.round(y - at.getY()));
		shoal.circles.put(spot, circle);
		shoal.leaving = false;
		// Fish already past the decision point skip it.
		for (Swimmer swimmer : shoal.fish)
		{
			if (!shoal.lake && swimmer.s > circle.along - JOIN_BEFORE)
			{
				swimmer.decided.add(circle);
			}
		}
	}

	/**
	 * Glides the fished ring's middle to the bobber, or as near it as the banks let a whole ring, and stays there
	 * between casts; back to its own place once its spot isn't fished.
	 */
	private void glide(Shoal shoal, Circle circle, boolean fished, int ticks)
	{
		River river = shoal.river;
		if (!fished)
		{
			circle.bobber = null;
			circle.wantX = 0;
			circle.wantY = 0;
		}
		else if (bobber != null && !bobber.equals(circle.bobber))
		{
			circle.bobber = bobber;
			double ownX = circle.x - circle.outX;
			double ownY = circle.y - circle.outY;
			double[] round = roundRing(river, bobber.getX(), bobber.getY());
			// Never nearer the banks than its own place, unless a whole ring fits.
			boolean fits = river.clearanceAt(round[0], round[1])
				>= Math.min(CIRCLE_SIZE, river.clearanceAt(ownX, ownY));
			circle.wantX = fits ? round[0] - ownX : 0;
			circle.wantY = fits ? round[1] - ownY : 0;
		}
		double dx = circle.wantX - circle.outX;
		double dy = circle.wantY - circle.outY;
		double left = hypot(dx, dy);
		if (left == 0)
		{
			return;
		}
		double share = left < 0.5 ? 1 : Math.min(1, Math.min(GLIDE_EASE, GLIDE_MOST / left) * ticks);
		circle.x += dx * share;
		circle.y += dy * share;
		circle.outX = share == 1 ? circle.wantX : circle.outX + dx * share;
		circle.outY = share == 1 ? circle.wantY : circle.outY + dy * share;
		// Rivers' passing fish keep clear of it where it is now.
		if (river.pathX != null && (shoal.deciding || share == 1))
		{
			circle.place(river, river.nearest(circle.x, circle.y));
		}
	}

	/**
	 * Moves a ring's middle away from the banks a step at a time, up the slope of the bank distances, until it's far
	 * enough from them all for its outer lane to keep clear of them (so it isn't pulled out of shape), or it's as far
	 * from them as it gets there, the middle of the water; within ROUND_MOST of where it started.
	 */
	private static double[] roundRing(River river, double startX, double startY)
	{
		double need = CIRCLE_SIZE + BANK_GAP;
		double x = startX;
		double y = startY;
		double room = river.clearanceAt(x, y);
		for (int step = 0; step < ROUND_STEPS && room < need; step++)
		{
			double slopeX = river.clearanceAt(x + CELL, y) - river.clearanceAt(x - CELL, y);
			double slopeY = river.clearanceAt(x, y + CELL) - river.clearanceAt(x, y - CELL);
			double slope = hypot(slopeX, slopeY);
			if (slope < 1)
			{
				break;
			}
			double nextX = x + slopeX / slope * ROUND_STEP;
			double nextY = y + slopeY / slope * ROUND_STEP;
			double nextRoom = river.clearanceAt(nextX, nextY);
			// Never back down the slope, past the middle.
			if (nextRoom < room || hypot(nextX - startX, nextY - startY) > ROUND_MOST)
			{
				break;
			}
			x = nextX;
			y = nextY;
			room = nextRoom;
		}
		return new double[]{x, y};
	}

	/**
	 * Cos and sin of some directions evenly round a circle.
	 */
	static double[][] ways(int count)
	{
		double[][] ways = new double[count][];
		for (int a = 0; a < count; a++)
		{
			double angle = 2 * Math.PI * a / count;
			ways[a] = new double[]{Math.cos(angle), Math.sin(angle)};
		}
		return ways;
	}

	/**
	 * Which way open water lies from a place, as a unit direction: towards the roomiest water round it.
	 */
	private static double[] awayFromBank(River river, double x, double y)
	{
		double dx = 0;
		double dy = 0;
		for (double[] way : LOOK_WAYS)
		{
			double room = river.clearanceAt(x + OFFSET_LOOK * way[0], y + OFFSET_LOOK * way[1]);
			dx += room * way[0];
			dy += room * way[1];
		}
		double length = hypot(dx, dy);
		return length > 0 ? new double[]{dx / length, dy / length} : new double[]{0, 0};
	}

	/**
	 * Maps a baked river or lake a step at a time: a new one, or one walked along, a step a client tick, so no one
	 * frame takes it all; after a map load or a bake, all at once. It maps the scene it was made for; a map load starts
	 * it again.
	 */
	private final class Mapping
	{
		private final WorldView view;
		final WorldPoint[] route;
		final int plane;
		final boolean lake;
		private final Baked saved;
		// Lakes: where new fish come in, on the water; filled on the last step.
		final List<double[]> spawns = new ArrayList<>();
		// Steps done, and the map, null if it can't be mapped.
		private int step;
		River river;
		// Between steps: lakes' spawn points in the scene; rivers' ends in the scene (local units) and whether they
		// were cut.
		private LocalPoint[] points;
		private int[] ends;
		private boolean[] cut;

		private Mapping(WorldView view, WorldPoint[] route, int plane)
		{
			this.view = view;
			this.route = route;
			this.plane = plane;
			lake = isLake(route);
			saved = baked.get(route[0]);
		}

		/**
		 * Does the next step. Returns true once done, with the map, or null if it can't be mapped.
		 */
		private boolean step()
		{
			boolean ok = saved != null && (lake ? lakeStep(step) : routeStep(step));
			step++;
			if (!ok)
			{
				river = null;
				return true;
			}
			if (step == MAP_STEPS)
			{
				river.water = null;
				return true;
			}
			return false;
		}

		/**
		 * Does every step at once. Returns the map, or null if it can't be mapped.
		 */
		private River all()
		{
			while (!step())
			{
				// Next step.
			}
			return river;
		}

		/**
		 * A river's steps: its box, its water, its bank distances, its path. Returns false (logged) if it can't be
		 * mapped. A long route is cut off at the edge of what's loaded, and mapped again when more loads.
		 */
		private boolean routeStep(int n)
		{
			WorldPoint last = route[route.length - 1];
			switch (n)
			{
				case 0:
				{
					// The route cut to the scene round the player, and the box round what's left.
					List<int[]> stops = new ArrayList<>();
					cut = new boolean[2];
					Player player = client.getLocalPlayer();
					LocalPoint me = player == null ? null : player.getLocalLocation();
					if (view.getScene() == null || !clip(view, route, me, range(), stops, cut) || stops.size() < 2)
					{
						if (saidOutOfSight.add(route[0]))
						{
							log.debug("River route {} to {}: not in sight", route[0], last);
						}
						return false;
					}
					int minX = Integer.MAX_VALUE;
					int minY = Integer.MAX_VALUE;
					int maxX = Integer.MIN_VALUE;
					int maxY = Integer.MIN_VALUE;
					for (int[] stop : stops)
					{
						minX = Math.min(minX, stop[0]);
						minY = Math.min(minY, stop[1]);
						maxX = Math.max(maxX, stop[0]);
						maxY = Math.max(maxY, stop[1]);
					}
					// Side channels with either end in the box (and all of them in the scene), so it takes them in too.
					int boxMinX = minX;
					int boxMinY = minY;
					int boxMaxX = maxX;
					int boxMaxY = maxY;
					for (int[] branch : saved.branchStops)
					{
						boolean anEnd = false;
						boolean inScene = true;
						for (int k = 0; k + 1 < branch.length; k += 2)
						{
							int x = branch[k] - view.getBaseX();
							int y = branch[k + 1] - view.getBaseY();
							boolean end = k == 0 || k == branch.length - 2;
							anEnd |= end && x >= boxMinX && x <= boxMaxX && y >= boxMinY && y <= boxMaxY;
							inScene &= x >= ROUTE_MARGIN + WATER_REACH && y >= ROUTE_MARGIN + WATER_REACH
								&& x < view.getSizeX() - ROUTE_MARGIN - WATER_REACH && y < view.getSizeY() - ROUTE_MARGIN - WATER_REACH;
						}
						if (!anEnd || !inScene)
						{
							continue;
						}
						for (int k = 0; k + 1 < branch.length; k += 2)
						{
							minX = Math.min(minX, branch[k] - view.getBaseX());
							minY = Math.min(minY, branch[k + 1] - view.getBaseY());
							maxX = Math.max(maxX, branch[k] - view.getBaseX());
							maxY = Math.max(maxY, branch[k + 1] - view.getBaseY());
						}
					}
					int[] first = stops.get(0);
					int[] end = stops.get(stops.size() - 1);
					ends = new int[]{first[0] * 128 + 64, first[1] * 128 + 64, end[0] * 128 + 64, end[1] * 128 + 64};
					// Only as far as the baked water within WATER_REACH goes, with a tile of land round it for the banks.
					int[] wet = {minX, minY, maxX, maxY};
					waterBounds(saved, view.getBaseX(), view.getBaseY(), new int[]{minX - WATER_REACH, minY - WATER_REACH,
						maxX + WATER_REACH, maxY + WATER_REACH}, wet);
					river = new River((wet[0] - 1) * 128, (wet[1] - 1) * 128,
						(wet[2] - wet[0] + 3) * PER_TILE, (wet[3] - wet[1] + 3) * PER_TILE);
					return true;
				}
				case 1:
					bakedWet(saved, view.getBaseX(), view.getBaseY(), river);
					return true;
				case 2:
					clearances(river);
					return true;
				default:
					if (saved.pathX == null || !bakedPath(river, saved, view.getBaseX(), view.getBaseY(), ends))
					{
						log.debug("River route {} to {}: no baked path here", route[0], last);
						return false;
					}
					river.cutStart = cut[0];
					river.cutEnd = cut[1];
					bakedBranches(river, saved, view.getBaseX(), view.getBaseY());
					return true;
			}
		}

		/**
		 * A lake's steps: its box, its water, its bank distances, its roomy water and spawn points snapped onto the
		 * water. Returns false (logged) if it can't be mapped.
		 */
		private boolean lakeStep(int n)
		{
			switch (n)
			{
				case 0:
				{
					points = new LocalPoint[route.length];
					int minX = Integer.MAX_VALUE;
					int minY = Integer.MAX_VALUE;
					int maxX = Integer.MIN_VALUE;
					int maxY = Integer.MIN_VALUE;
					for (int k = 0; k < route.length; k++)
					{
						points[k] = LocalPoint.fromWorld(view, route[k]);
						if (view.getScene() == null || points[k] == null)
						{
							if (saidOutOfSight.add(route[0]))
							{
								log.debug("Lake {}: not all in sight", route[0]);
							}
							return false;
						}
						minX = Math.min(minX, points[k].getSceneX());
						minY = Math.min(minY, points[k].getSceneY());
						maxX = Math.max(maxX, points[k].getSceneX());
						maxY = Math.max(maxY, points[k].getSceneY());
					}
					river = new River((minX - LAKE_MARGIN) * 128, (minY - LAKE_MARGIN) * 128,
						(maxX - minX + 2 * LAKE_MARGIN + 1) * PER_TILE, (maxY - minY + 2 * LAKE_MARGIN + 1) * PER_TILE);
					return true;
				}
				case 1:
					bakedWet(saved, view.getBaseX(), view.getBaseY(), river);
					return true;
				case 2:
					if ("sea".equals(saved.kind))
					{
						landCorners(view, plane, river);
					}
					clearances(river);
					return true;
				default:
				{
					lakeRoom(river);
					for (LocalPoint point : points)
					{
						int cell = nearestWater(river, point, river.water);
						if (cell < 0)
						{
							log.debug("Lake {}: spawn point {} isn't on its water", route[0], point);
							continue;
						}
						spawns.add(new double[]{cellX(river, cell), cellY(river, cell)});
					}
					if (river.open.length == 0 || spawns.isEmpty())
					{
						log.debug("Lake {}: no room to swim", route[0]);
						return false;
					}
					return true;
				}
			}
		}
	}

	/**
	 * A river or lake being mapped a step a client tick, and the spots waiting for it.
	 */
	static final class Opening
	{
		private Mapping mapping;
		private final List<NPC> spots = new ArrayList<>();
		// Whether it's mapped, to be filled with fish next tick.
		private boolean mapped;
		// Each step's time (ms, the last its filling with fish), for the debug plugin.
		private final double[] steps = new double[MAP_STEPS + 1];

		private Opening(Mapping mapping)
		{
			this.mapping = mapping;
		}
	}

	/**
	 * A lake's water count, its roomy cells to head for, and its water per tile (a summed-area table).
	 */
	private static void lakeRoom(River river)
	{
		int cells = river.width * river.height;
		int roomy = 0;
		river.waterCells = 0;
		for (int c = 0; c < cells; c++)
		{
			river.waterCells += river.water[c] ? 1 : 0;
			roomy += river.water[c] && river.clearance[c] >= LAKE_GOAL_ROOM ? 1 : 0;
		}
		river.open = new int[roomy];
		roomy = 0;
		for (int c = 0; c < cells; c++)
		{
			if (river.water[c] && river.clearance[c] >= LAKE_GOAL_ROOM)
			{
				river.open[roomy++] = c;
			}
		}
		int tilesX = river.width / PER_TILE;
		int tilesY = river.height / PER_TILE;
		int row = tilesX + 1;
		river.tileWater = new int[row * (tilesY + 1)];
		for (int tj = 0; tj < tilesY; tj++)
		{
			for (int ti = 0; ti < tilesX; ti++)
			{
				int count = 0;
				for (int j = tj * PER_TILE; j < (tj + 1) * PER_TILE; j++)
				{
					for (int i = ti * PER_TILE; i < (ti + 1) * PER_TILE; i++)
					{
						count += river.water[j * river.width + i] ? 1 : 0;
					}
				}
				river.tileWater[(tj + 1) * row + ti + 1] = count + river.tileWater[tj * row + ti + 1]
					+ river.tileWater[(tj + 1) * row + ti] - river.tileWater[tj * row + ti];
			}
		}
	}

	private static double cellX(River river, int cell)
	{
		return river.x0 + (cell % river.width + 0.5) * CELL;
	}

	private static double cellY(River river, int cell)
	{
		return river.y0 + (cell / river.width + 0.5) * CELL;
	}

	/**
	 * A random roomy place on a lake.
	 */
	private static double[] openPlace(River river, FishRandom random)
	{
		int cell = river.open[random.nextInt(river.open.length)];
		return new double[]{cellX(river, cell), cellY(river, cell)};
	}

	/**
	 * Whether a straight swim between two places stays in roomy water, past the first bit, which may be by a bank.
	 */
	static boolean inSight(River river, double fromX, double fromY, double toX, double toY)
	{
		double apart = hypot(toX - fromX, toY - fromY);
		for (double d = CELL * 2; d < apart; d += CELL)
		{
			double t = d / apart;
			if (river.clearanceAt(fromX + (toX - fromX) * t, fromY + (toY - fromY) * t) < LAKE_SIGHT_ROOM)
			{
				return false;
			}
		}
		return true;
	}

	/**
	 * A new place to head for on a lake, not too near: the emptiest of a few anywhere on it, by way of a waypoint
	 * when it's out of sight; or null.
	 */
	private static double[] lakeGoal(Shoal shoal, double fromX, double fromY, FishRandom random)
	{
		// With a current, most goals lie further round the lake's middle its way, near the edges; the rest up to
		// halfway round; then anywhere not across the middle; then anywhere.
		int current = shoal.saved == null || shoal.spawns == null ? 0 : shoal.saved.current;
		double[] goal = current != 0 && random.nextDouble() < CURRENT_SHARE
			? lakeGoal(shoal, fromX, fromY, random, current, true, false) : null;
		goal = goal == null && current != 0 ? lakeGoal(shoal, fromX, fromY, random, current, true, true) : goal;
		goal = goal == null && current != 0 ? lakeGoal(shoal, fromX, fromY, random, 0, true, false) : goal;
		return goal != null ? goal : lakeGoal(shoal, fromX, fromY, random, 0, false, false);
	}

	/**
	 * As lakeGoal, the current's way round if any (1 clockwise, -1 anticlockwise, 0 none): CURRENT_LEAST to
	 * CURRENT_MOST on and in the band from the banks, or if loose, anywhere up to halfway round; and if clear, only
	 * straight ways that keep CURRENT_MIDDLE_CLEAR from the lake's middle.
	 */
	private static double[] lakeGoal(Shoal shoal, double fromX, double fromY, FishRandom random, int current,
		boolean clear, boolean loose)
	{
		double middleX = 0;
		double middleY = 0;
		for (int n = 0; (current != 0 || clear) && n < shoal.spawns.length; n++)
		{
			middleX += shoal.spawns[n][0] / shoal.spawns.length;
			middleY += shoal.spawns[n][1] / shoal.spawns.length;
		}
		double fromAngle = Math.atan2(fromY - middleY, fromX - middleX);
		double[] best = null;
		double fewest = Double.MAX_VALUE;
		int found = 0;
		for (int tries = 0; tries < (current != 0 ? 96 : 24) && found < LAKE_GOAL_CHOICES; tries++)
		{
			double[] goal = openPlace(shoal.river, random);
			if (hypot(goal[0] - fromX, goal[1] - fromY) < LAKE_GOAL_LEAST)
			{
				continue;
			}
			if (current != 0)
			{
				// Clockwise (north up) is the angle going down.
				double on = Math.IEEEremainder(current * (fromAngle - Math.atan2(goal[1] - middleY, goal[0] - middleX)),
					2 * Math.PI);
				if (loose ? on <= 0 : on < CURRENT_LEAST || on > CURRENT_MOST)
				{
					continue;
				}
				double room = loose ? 0 : shoal.river.clearanceAt(goal[0], goal[1]);
				if (!loose && (room < CURRENT_EDGE_LEAST || room > CURRENT_EDGE_MOST))
				{
					continue;
				}
			}
			if (clear && apartFromWay(middleX, middleY, fromX, fromY, goal[0], goal[1]) < CURRENT_MIDDLE_CLEAR)
			{
				continue;
			}
			found++;
			double near = crowd(shoal, goal[0], goal[1]);
			if (near < fewest)
			{
				fewest = near;
				best = goal;
			}
		}
		return best == null ? null : waypoint(shoal.river, fromX, fromY, best[0], best[1], random);
	}

	/**
	 * A new place on a lake, as lakeGoal, for a fish that never pauses: one within AHEAD_COS of its heading if any of
	 * AHEAD_TRIES is, so it doesn't turn sharply; else the first found, or null.
	 */
	private static double[] aheadGoal(Shoal shoal, Swimmer swimmer, double fromX, double fromY,
		FishRandom random)
	{
		double[] any = null;
		for (int tries = 0; tries < AHEAD_TRIES; tries++)
		{
			double[] goal = lakeGoal(shoal, fromX, fromY, random);
			if (goal == null)
			{
				continue;
			}
			any = any == null ? goal : any;
			double dx = goal[0] - fromX;
			double dy = goal[1] - fromY;
			double length = hypot(dx, dy);
			if (length > 0 && (dx * swimmer.headX + dy * swimmer.headY) / length >= AHEAD_COS)
			{
				return goal;
			}
		}
		return any;
	}

	/**
	 * How far a point is from the straight way between two others.
	 */
	private static double apartFromWay(double x, double y, double fromX, double fromY, double toX, double toY)
	{
		double dx = toX - fromX;
		double dy = toY - fromY;
		double length = dx * dx + dy * dy;
		double share = length == 0 ? 0 : Math.max(0, Math.min(1, ((x - fromX) * dx + (y - fromY) * dy) / length));
		return hypot(x - fromX - share * dx, y - fromY - share * dy);
	}

	/**
	 * A lone fish's new place on a lake, as lakeGoal but the farthest of SPREAD_GOAL_CHOICES from every other fish
	 * (where it is, or where it's heading); or null.
	 */
	private static double[] spreadGoal(Shoal shoal, Swimmer self, double fromX, double fromY, FishRandom random)
	{
		double[] best = null;
		double farthest = -1;
		int found = 0;
		for (int tries = 0; tries < 48 && found < SPREAD_GOAL_CHOICES; tries++)
		{
			double[] goal = openPlace(shoal.river, random);
			if (hypot(goal[0] - fromX, goal[1] - fromY) < LAKE_GOAL_LEAST)
			{
				continue;
			}
			found++;
			double nearest = Double.MAX_VALUE;
			for (Swimmer swimmer : shoal.fish)
			{
				if (swimmer == self)
				{
					continue;
				}
				boolean heading = swimmer.circle == null && !Double.isNaN(swimmer.goalX);
				double x = swimmer.circle != null ? swimmer.circle.x : heading ? swimmer.goalX : swimmer.x;
				double y = swimmer.circle != null ? swimmer.circle.y : heading ? swimmer.goalY : swimmer.y;
				nearest = Math.min(nearest, hypot(x - goal[0], y - goal[1]));
			}
			if (nearest > farthest)
			{
				farthest = nearest;
				best = goal;
			}
		}
		return best == null ? null : waypoint(shoal.river, fromX, fromY, best[0], best[1], random);
	}

	/**
	 * Keeps each shore cage spot's own lobsters (and each karambwan spot's karambwan), growing in one a tick near it;
	 * they join a nearby ring fished for lobsters, go home after, and shrink away when their spot goes.
	 */
	private void crowdLobsters(Shoal shoal, int cycle, FishRandom random)
	{
		Player player = client.getLocalPlayer();
		Actor fishing = player == null ? null : player.getInteracting();
		Circle fished = fishing == null ? null : shoal.circles.get(fishing);
		// Room on the fished ring for more lobsters, up to its lobster target.
		int room = 0;
		int fishedKind = fished == null ? -1 : ShoreFish.homeKindAt(fished.npc.getId());
		if (fishedKind >= 0 && drawn(fished, fishedKind))
		{
			room = ShoreFish.ringTargets(fished.npc.getId(), item -> drawn(fished, item))
				.getOrDefault(fishedKind, 0) - ringCounts(shoal, fished).getOrDefault(fishedKind, 0);
		}
		Map<NPC, Integer> kept = new LinkedHashMap<>();
		for (Swimmer swimmer : shoal.fish)
		{
			if (swimmer.home == null || swimmer.shrinkingSince >= 0)
			{
				continue;
			}
			Circle circle = shoal.circles.get(swimmer.home);
			LocalPoint at = circle != null ? tileOf(swimmer.home) : null;
			if (at == null || at.getX() != swimmer.homeX || at.getY() != swimmer.homeY)
			{
				swimmer.shrinkingSince = cycle;
				continue;
			}
			kept.merge(swimmer.home, 1, Integer::sum);
			if (swimmer.circle == null && room > 0 && swimmer.item == fishedKind
				&& hypot(swimmer.x - fished.x, swimmer.y - fished.y) <= ShoreFish.SPOT_LOBSTER_JOIN
				&& random.nextInt(Math.max(1, ShoreFish.SPOT_LOBSTER_JOIN_AFTER)) == 0)
			{
				swimmer.circle = fished;
				swimmer.circleLane = roomiestLane(shoal, fished, swimmer.item);
				room--;
			}
		}
		if (onlyAtSpot)
		{
			return;
		}
		for (NPC spot : shoal.circles.keySet())
		{
			int kind = ShoreFish.homeKindAt(spot.getId());
			LocalPoint at = tileOf(spot);
			if (kind < 0 || at == null || !shoreShown(kind)
				|| kept.getOrDefault(spot, 0) >= homeLobsters(shoal, spot, random))
			{
				continue;
			}
			// A karambwan waits for its full-size model, to know how deep keeps it all under.
			int keepUnder = 0;
			if (kind == ItemID.TBWT_RAW_KARAMBWAN && seeThrough)
			{
				keepUnder = allUnder(kind);
				if (keepUnder < 0)
				{
					continue;
				}
			}
			double[] place = nearHome(shoal.river, at.getX(), at.getY(), ShoreFish.homeRange(kind), random);
			Swimmer swimmer = place == null ? null
				: spawn(shoal, 0, place, true, cycle, random, kind, null, 0);
			if (swimmer != null)
			{
				swimmer.home = spot;
				swimmer.homeX = at.getX();
				swimmer.homeY = at.getY();
				// A spot's own karambwan swim near the surface, all under it; roaming ones deep.
				swimmer.keepUnder = keepUnder;
				swimmer.deep = kind != ItemID.TBWT_RAW_KARAMBWAN ? swimmer.deep
					: keepUnder > 0 ? keepUnder + random.nextInt(HOME_KARAMBWAN_DEEPEST + 1) : 0;
				swimmer.depthNow = swimmer.deep;
				return;
			}
		}
	}

	/**
	 * How far past its sink a kind swims to be all under the water: its full-size upright model's height past its sink,
	 * plus ALL_UNDER_CLEAR; -1 (with the model queued) until that model is made.
	 */
	private int allUnder(int item)
	{
		Model full = models.made(item, size(item, growSteps(item)), 0, 0, 0);
		if (full == null)
		{
			models.queue(item, size(item, growSteps(item)), 0, 0, true);
			return -1;
		}
		return Math.max(0, (int) Math.ceil(FishModels.spread(full.getVerticesY(), full.getVerticesCount())
			- FishModels.look(item).sink)) + ALL_UNDER_CLEAR;
	}

	/**
	 * How many lobsters of its own a cage spot keeps: ShoreFish.SPOT_LOBSTERS, or picked once between its shore's
	 * baked "home lobsters" least and most.
	 */
	private static int homeLobsters(Shoal shoal, NPC spot, FishRandom random)
	{
		Baked saved = shoal.saved;
		if (saved == null || saved.homeLeast < 0)
		{
			return ShoreFish.SPOT_LOBSTERS;
		}
		return shoal.homeLobsters.computeIfAbsent(spot, s -> random.nextInt(saved.homeLeast, saved.homeMost + 1));
	}

	/**
	 * Spot lobsters within SPOT_LOBSTER_JOIN of a ring, not on one yet, that may still join it.
	 */
	private static int homeLobstersNear(Shoal shoal, Circle circle)
	{
		int near = 0;
		for (Swimmer swimmer : shoal.fish)
		{
			near += swimmer.home != null && swimmer.circle == null && swimmer.shrinkingSince < 0
				&& hypot(swimmer.x - circle.x, swimmer.y - circle.y) <= ShoreFish.SPOT_LOBSTER_JOIN ? 1 : 0;
		}
		return near;
	}

	/**
	 * A home fish's next goal: a short step any way from where it is, on water within its home range of its
	 * spot, so it heads every way rather than mostly out to the deeper side; null if none was found.
	 */
	private static double[] homeStep(River river, Swimmer swimmer, double fromX, double fromY, FishRandom random)
	{
		for (int tries = 0; tries < 8; tries++)
		{
			double angle = random.nextDouble(2 * Math.PI);
			int range = ShoreFish.homeRange(swimmer.item);
			double step = random.nextDouble(0.3, 1) * range;
			double x = fromX + step * Math.cos(angle);
			double y = fromY + step * Math.sin(angle);
			if (river.isWater(x, y) && hypot(x - swimmer.homeX, y - swimmer.homeY) <= range)
			{
				return new double[]{x, y};
			}
		}
		return null;
	}

	/**
	 * A place on the water within range of a spot, or null if none was found.
	 */
	private static double[] nearHome(River river, int homeX, int homeY, int range, FishRandom random)
	{
		return placeNear(river, homeX, homeY, range, 1, random);
	}

	/**
	 * A lobster's or dark crab's goal near the nearest spot of its kind (within LOBSTER_HOME_RADIUS of it, clear of the
	 * banks as other goals are), by way of a waypoint; null if no such spot is loaded or no water was found.
	 */
	private double[] homeGoal(Shoal shoal, int item, double fromX, double fromY, FishRandom random)
	{
		LocalPoint home = null;
		double nearest = Double.MAX_VALUE;
		for (NPC spot : riverSpots)
		{
			LocalPoint at = tileOf(spot);
			if (at == null || ShoreFish.lobsterAt(spot.getId()) != item)
			{
				continue;
			}
			double apart = hypot(at.getX() - fromX, at.getY() - fromY);
			if (apart < nearest)
			{
				nearest = apart;
				home = at;
			}
		}
		double[] place = home == null ? null : placeNear(shoal.river, home.getX(), home.getY(),
			ShoreFish.LOBSTER_HOME_RADIUS, Math.min(LAKE_SIGHT_ROOM, ShoreFish.LOBSTER_BANK_ROOM), random);
		return place == null ? null : waypoint(shoal.river, fromX, fromY, place[0], place[1], random);
	}

	/**
	 * A place within a radius of a point, at least so far from a bank (1 for any water), or null if 8 tries found none.
	 */
	private static double[] placeNear(River river, double x, double y, double radius, double room,
		FishRandom random)
	{
		for (int tries = 0; tries < 8; tries++)
		{
			double angle = random.nextDouble(2 * Math.PI);
			double out = radius * Math.sqrt(random.nextDouble());
			double atX = x + out * Math.cos(angle);
			double atY = y + out * Math.sin(angle);
			if (river.clearanceAt(atX, atY) >= room)
			{
				return new double[]{atX, atY};
			}
		}
		return null;
	}

	/**
	 * Whether a lake fish is a leaping trout, or in a school with any.
	 */
	private static boolean hasTrout(Swimmer swimmer, Group group)
	{
		if (group == null || group.members.size() < 2)
		{
			return swimmer.item == ItemID.BRUT_SPAWNING_TROUT;
		}
		return group.members.stream().anyMatch(member -> member.item == ItemID.BRUT_SPAWNING_TROUT);
	}

	/**
	 * Whether a lake fish, or any of its school, is a kind the circle draws.
	 */
	private boolean anyDrawn(Circle circle, Swimmer swimmer, Group group)
	{
		return (group != null ? group.members : List.of(swimmer)).stream().anyMatch(member -> drawn(circle, member.item));
	}

	/**
	 * Sends a school's trout off to a goal: true if they're all trout (the school goes, the caller sets its goal);
	 * otherwise they break off into their own school (or one alone) heading there, and false.
	 */
	private static boolean breakOffTrout(Group group, double[] goal, FishRandom random)
	{
		List<Swimmer> trout = new ArrayList<>();
		for (Swimmer member : group.members)
		{
			if (member.item == ItemID.BRUT_SPAWNING_TROUT)
			{
				trout.add(member);
			}
		}
		if (trout.size() == group.members.size())
		{
			return true;
		}
		Group off = trout.size() > 1 ? new Group(random) : null;
		for (Swimmer member : trout)
		{
			ungroup(member);
			member.goalX = goal[0];
			member.goalY = goal[1];
			if (off != null)
			{
				join(off, member, random);
			}
		}
		if (off != null)
		{
			off.goalX = goal[0];
			off.goalY = goal[1];
		}
		return false;
	}

	/**
	 * Whether a place on a lake (local units) is at one of its hiding spots.
	 */
	private boolean atHidingSpot(Shoal shoal, double x, double y)
	{
		for (WorldPoint hide : hidingSpots(shoal))
		{
			double dx = middleX(shoal, hide) - x;
			double dy = middleY(shoal, hide) - y;
			if (dx * dx + dy * dy < 4 * LAKE_GOAL_REACHED * LAKE_GOAL_REACHED)
			{
				return true;
			}
		}
		return false;
	}

	/**
	 * One of a lake's hiding spots at random, by way of a waypoint when it's out of sight; or null if it has none.
	 */
	private double[] hidingSpot(Shoal shoal, double fromX, double fromY, FishRandom random)
	{
		Set<WorldPoint> hides = hidingSpots(shoal);
		int pick = hides.isEmpty() ? -1 : random.nextInt(hides.size());
		for (WorldPoint hide : hides)
		{
			if (pick-- == 0)
			{
				return waypoint(shoal.river, fromX, fromY, middleX(shoal, hide), middleY(shoal, hide), random);
			}
		}
		return null;
	}

	/**
	 * A lake's hiding spots (marks), empty if none.
	 */
	private Set<WorldPoint> hidingSpots(Shoal shoal)
	{
		Baked saved = baked.get(shoal.route[0]);
		return saved == null ? Set.of() : saved.marks(4).keySet();
	}

	/**
	 * A world tile's middle in the shoal's scene (local units), across and up.
	 */
	private static double middleX(Shoal shoal, WorldPoint tile)
	{
		return (tile.getX() - shoal.baseX) * 128 + 64.0;
	}

	private static double middleY(Shoal shoal, WorldPoint tile)
	{
		return (tile.getY() - shoal.baseY) * 128 + 64.0;
	}

	/**
	 * Fish per water cell round a place, each fish counted where it's heading: its school's goal, its own, or the
	 * circle it's in.
	 */
	private static double crowd(Shoal shoal, double x, double y)
	{
		int near = 0;
		for (Swimmer swimmer : shoal.fish)
		{
			double toX = swimmer.x;
			double toY = swimmer.y;
			Group group = swimmer.group;
			if (swimmer.circle != null)
			{
				toX = swimmer.circle.x;
				toY = swimmer.circle.y;
			}
			else if (group != null && group.members.size() > 1 && !Double.isNaN(group.goalX))
			{
				toX = group.goalX;
				toY = group.goalY;
			}
			else if (group == null && !Double.isNaN(swimmer.goalX))
			{
				toX = swimmer.goalX;
				toY = swimmer.goalY;
			}
			near += Math.abs(toX - x) < LAKE_CROWD_RANGE && Math.abs(toY - y) < LAKE_CROWD_RANGE ? 1 : 0;
		}
		return near / (double) Math.max(1, shoal.river.waterNear(x, y, LAKE_CROWD_RANGE));
	}

	/**
	 * The lake spawn point with the fewest fish round it.
	 */
	private static double[] emptiestSpawn(Shoal shoal)
	{
		double[] best = shoal.spawns[0];
		double fewest = Double.MAX_VALUE;
		for (double[] spawn : shoal.spawns)
		{
			double near = crowd(shoal, spawn[0], spawn[1]);
			if (near < fewest)
			{
				fewest = near;
				best = spawn;
			}
		}
		return best;
	}

	/**
	 * The lake spawn point nearest a place.
	 */
	private static double[] nearestSpawn(Shoal shoal, double x, double y)
	{
		double[] best = shoal.spawns[0];
		for (double[] spawn : shoal.spawns)
		{
			if (hypot(spawn[0] - x, spawn[1] - y) < hypot(best[0] - x, best[1] - y))
			{
				best = spawn;
			}
		}
		return best;
	}

	/**
	 * The way towards a place on a lake: the place itself when in sight, else a roomy place in sight of both.
	 */
	private static double[] waypoint(River river, double fromX, double fromY, double toX, double toY,
		FishRandom random)
	{
		if (inSight(river, fromX, fromY, toX, toY))
		{
			return new double[]{toX, toY};
		}
		double[] best = null;
		double bestLeft = Double.MAX_VALUE;
		for (int tries = 0; tries < 20; tries++)
		{
			double[] via = openPlace(river, random);
			if (!inSight(river, fromX, fromY, via[0], via[1]))
			{
				continue;
			}
			if (inSight(river, via[0], via[1], toX, toY))
			{
				return via;
			}
			double left = hypot(toX - via[0], toY - via[1]);
			if (left < bestLeft)
			{
				bestLeft = left;
				best = via;
			}
		}
		return best != null ? best : new double[]{toX, toY};
	}

	/**
	 * Where a lake fish not circling steers for: its school's way (or its own) to the goal, keeping its place in
	 * the school, and outside circles it isn't joining. Picks a new goal on arriving, or leaves at a spawn point.
	 */
	private void lakeTarget(Shoal shoal, Swimmer swimmer, Group group, double middleX, double middleY, int cycle,
		double[] into)
	{
		River river = shoal.river;
		FishRandom random = FishRandom.SHARED;
		boolean grouped = group != null && group.members.size() > 1;
		// Paused: hover on its heading; set off with a burst when its turn comes.
		if (swimmer.setOffAt >= 0)
		{
			if (cycle < swimmer.setOffAt)
			{
				hover(river, swimmer, into);
				return;
			}
			swimmer.setOffAt = -1;
			// Lobsters crawl off without one.
			swimmer.burstUntil = ShoreFish.isLobster(swimmer.item) ? -1 : cycle + LAKE_SET_OFF_BURST;
		}
		double fromX = grouped ? middleX : swimmer.x;
		double fromY = grouped ? middleY : swimmer.y;
		double goalX = grouped ? group.goalX : swimmer.goalX;
		double goalY = grouped ? group.goalY : swimmer.goalY;
		boolean reached = !Double.isNaN(goalX)
			&& (goalX - fromX) * (goalX - fromX) + (goalY - fromY) * (goalY - fromY) < LAKE_GOAL_REACHED * LAKE_GOAL_REACHED;
		// A school decides once a tick, whichever member comes first.
		boolean deciding = !grouped || group.decidedAt != cycle;
		if (grouped)
		{
			group.decidedAt = cycle;
		}
		boolean stopping = !reached && !Double.isNaN(goalX) && swimmer.bound == null
			&& random.nextDouble() < LAKE_STOP_CHANCE;
		if (deciding && (Double.isNaN(goalX) || reached || stopping))
		{
			boolean hadGoal = !Double.isNaN(goalX);
			Circle lure = luring(shoal);
			double[] goal;
			if (swimmer.home != null)
			{
				// A short step any way near home; back from another spot's ring by way of a waypoint, round any land.
				goal = homeStep(river, swimmer, fromX, fromY, random);
				if (goal == null)
				{
					int range = ShoreFish.homeRange(swimmer.item);
					goal = nearHome(river, swimmer.homeX, swimmer.homeY, range, random);
					goal = goal == null || hypot(goal[0] - fromX, goal[1] - fromY) <= 2 * range
						? goal : waypoint(river, fromX, fromY, goal[0], goal[1], random);
				}
			}
			else if (swimmer.bound != null && !grouped)
			{
				goal = waypoint(river, fromX, fromY, swimmer.bound.x, swimmer.bound.y, random);
			}
			else if (lure != null && !shoal.ringsGrow
				&& random.nextDouble() < LAKE_LURE_CHANCE
				&& anyDrawn(lure, swimmer, group))
			{
				// Towards the edge of the circle being fished, on this side.
				double apart = Math.max(1, hypot(fromX - lure.x, fromY - lure.y));
				double out = lure.radius + CIRCLE_CLEARANCE + LAKE_GOAL_REACHED;
				goal = waypoint(river, fromX, fromY, lure.x + (fromX - lure.x) / apart * out,
					lure.y + (fromY - lure.y) / apart * out, random);
			}
			else
			{
				// Trout, now and then, to a hiding spot: a school's trout break off together to go, the rest carrying
				// on anywhere.
				goal = random.nextDouble() < LAKE_HIDE_CHANCE && hasTrout(swimmer, group)
					? hidingSpot(shoal, fromX, fromY, random) : null;
				if (goal != null && grouped && !breakOffTrout(group, goal, random))
				{
					goal = null;
				}
				// Lobsters keep near a cage spot (roaming dark crabs go anywhere).
				goal = goal == null && swimmer.item == ItemID.RAW_LOBSTER
					&& random.nextDouble() < ShoreFish.LOBSTER_HOME_CHANCE
					? homeGoal(shoal, swimmer.item, fromX, fromY, random) : goal;
				goal = goal != null ? goal : SPREAD_GOALS.contains(swimmer.item)
					? spreadGoal(shoal, swimmer, fromX, fromY, random)
					: ShoreFish.isBig(swimmer.item) ? aheadGoal(shoal, swimmer, fromX, fromY, random)
					: lakeGoal(shoal, fromX, fromY, random);
			}
			if (goal != null)
			{
				goalX = goal[0];
				goalY = goal[1];
				if (grouped)
				{
					group.goalX = goalX;
					group.goalY = goalY;
				}
				else
				{
					swimmer.goalX = goalX;
					swimmer.goalY = goalY;
				}
			}
			// Pause before the new leg, unless heading for a circle or just arrived; trout at a hiding spot longer; sharks
			// and swordfish never (always on the move).
			if (hadGoal && swimmer.bound == null && !ShoreFish.isBig(swimmer.item))
			{
				boolean hiding = reached && hasTrout(swimmer, group) && atHidingSpot(shoal, fromX, fromY);
				double longer = hiding ? LAKE_HIDE_PAUSE : 1;
				pause(swimmer, grouped ? group : null, fromX, fromY, goalX, goalY, cycle, random, longer);
				hover(river, swimmer, into);
				return;
			}
		}
		double ux = swimmer.headX;
		double uy = swimmer.headY;
		double apart = Double.isNaN(goalX) ? 0 : hypot(goalX - fromX, goalY - fromY);
		if (apart > 1)
		{
			ux = (goalX - fromX) / apart;
			uy = (goalY - fromY) / apart;
		}
		double ahead;
		double side;
		if (grouped)
		{
			ahead = LOOK_AHEAD + swimmer.slotAlong;
			side = swimmer.slot;
		}
		else
		{
			ahead = LOOK_AHEAD;
			side = LAKE_WANDER * WANDER * swimmer.wander.at(cycle);
		}
		double x = fromX + ux * ahead - uy * side;
		double y = fromY + uy * ahead + ux * side;
		// Keep outside circles it isn't joining.
		for (Circle circle : shoal.circles.values())
		{
			if (circle == swimmer.bound)
			{
				continue;
			}
			double clear = circle.radius + CIRCLE_CLEARANCE;
			double dx = x - circle.x;
			double dy = y - circle.y;
			double outSquared = dx * dx + dy * dy;
			if (outSquared < clear * clear && outSquared > 1)
			{
				double out = Math.sqrt(outSquared);
				x = circle.x + dx * clear / out;
				y = circle.y + dy * clear / out;
			}
		}
		into[0] = x;
		into[1] = y;
		offBanks(river, swimmer, into);
	}

	/**
	 * Aims a paused lake fish just ahead on its heading, kept off banks.
	 */
	private void hover(River river, Swimmer swimmer, double[] into)
	{
		into[0] = swimmer.x + swimmer.headX * LOOK_AHEAD;
		into[1] = swimmer.y + swimmer.headY * LOOK_AHEAD;
		offBanks(river, swimmer, into);
	}

	/**
	 * Pushes a lake fish's aim away from banks, harder the nearer, easing the push in and out so it turns smoothly.
	 */
	private void offBanks(River river, Swimmer swimmer, double[] into)
	{
		double room = river.smoothClearance(swimmer.x, swimmer.y);
		boolean lobster = ShoreFish.isLobster(swimmer.item);
		double keep = lobster ? ShoreFish.LOBSTER_BANK_ROOM : seeThrough ? BED_BANK_ROOM : LAKE_BANK_ROOM;
		double wantX = 0;
		double wantY = 0;
		if (room < keep)
		{
			double[] away = awayFromBank(river, swimmer.x, swimmer.y);
			double push = (keep - room) * (lobster ? ShoreFish.LOBSTER_BANK_PUSH : LAKE_BANK_PUSH);
			wantX = away[0] * push;
			wantY = away[1] * push;
		}
		swimmer.bankX = ease(swimmer.bankX, wantX, LAKE_BANK_EASE * DECIDE_EVERY);
		swimmer.bankY = ease(swimmer.bankY, wantY, LAKE_BANK_EASE * DECIDE_EVERY);
		into[0] += swimmer.bankX;
		into[1] += swimmer.bankY;
	}

	/**
	 * The lake circle being fished, while it has room, or null.
	 */
	private Circle luring(Shoal shoal)
	{
		for (Circle circle : shoal.circles.values())
		{
			if (circle.npc == fishingNow && circling.getOrDefault(circle, 0) < CIRCLE_MOST)
			{
				return circle;
			}
		}
		return null;
	}

	/**
	 * Starts a lake fish, or its school, pausing: longer with pike, and so many times longer hiding; setting off front
	 * first towards the new goal.
	 */
	private static void pause(Swimmer swimmer, Group group, double fromX, double fromY, double goalX, double goalY,
		int cycle, FishRandom random, double hiding)
	{
		List<Swimmer> members = group != null ? group.members : List.of(swimmer);
		int pike = 0;
		for (Swimmer member : members)
		{
			pike += member.item == ItemID.RAW_PIKE ? 1 : 0;
		}
		double longer = hiding * (group != null ? 1 + pike / (double) members.size() : pike > 0 ? LAKE_PIKE_PAUSE : 1);
		int until = cycle + (int) ((swimmer.item == ItemID.TBWT_RAW_KARAMBWANJI
			? random.nextInt(KARAMBWANJI_PAUSE_LEAST, KARAMBWANJI_PAUSE_MOST + 1)
			: random.nextInt(LAKE_PAUSE_LEAST, LAKE_PAUSE_MOST + 1)) * longer);
		double ux = swimmer.headX;
		double uy = swimmer.headY;
		double apart = Double.isNaN(goalX) ? 0 : hypot(goalX - fromX, goalY - fromY);
		if (apart > 1)
		{
			ux = (goalX - fromX) / apart;
			uy = (goalY - fromY) / apart;
		}
		double front = Double.NEGATIVE_INFINITY;
		for (Swimmer member : members)
		{
			front = Math.max(front, (member.x - fromX) * ux + (member.y - fromY) * uy);
		}
		for (Swimmer member : members)
		{
			double behind = front - ((member.x - fromX) * ux + (member.y - fromY) * uy);
			member.setOffAt = until + (int) (behind / 16 * LAKE_DOMINO_TICKS);
		}
	}

	/**
	 * A route's points in scene tiles, cut back to the loaded scene and to the load range round the player: its start
	 * (or where it comes in), waypoints inside and end; fills stops and cut. False if no part is inside.
	 */
	private static boolean clip(WorldView view, WorldPoint[] route, LocalPoint around, int range, List<int[]> stops,
		boolean[] cut)
	{
		double[] low = {ROUTE_MARGIN, ROUTE_MARGIN};
		double[] high = {view.getSizeX() - 1 - ROUTE_MARGIN, view.getSizeY() - 1 - ROUTE_MARGIN};
		if (around != null)
		{
			int reach = range + MAP_MORE + (int) Math.ceil(toLine(route, view.getBaseX() + around.getSceneX(),
				view.getBaseY() + around.getSceneY()));
			low = new double[]{Math.max(low[0], around.getSceneX() - reach), Math.max(low[1], around.getSceneY() - reach)};
			high = new double[]{Math.min(high[0], around.getSceneX() + reach), Math.min(high[1], around.getSceneY() + reach)};
		}
		int lastLeg = -1;
		double lastLeave = 0;
		for (int k = 0; k + 1 < route.length; k++)
		{
			double[] from = {route[k].getX() - view.getBaseX(), route[k].getY() - view.getBaseY()};
			double[] way = {route[k + 1].getX() - route[k].getX(), route[k + 1].getY() - route[k].getY()};
			// Liang-Barsky: the share of the way along this leg it enters and leaves the scene.
			double enter = 0;
			double leave = 1;
			boolean outside = false;
			for (int axis = 0; axis < 2 && !outside; axis++)
			{
				for (int side = 0; side < 2; side++)
				{
					double p = side == 0 ? -way[axis] : way[axis];
					double q = side == 0 ? from[axis] - low[axis] : high[axis] - from[axis];
					if (p == 0)
					{
						outside |= q < 0;
						continue;
					}
					double t = q / p;
					if (p < 0)
					{
						enter = Math.max(enter, t);
					}
					else
					{
						leave = Math.min(leave, t);
					}
				}
			}
			if (outside || enter > leave)
			{
				continue;
			}
			if (stops.isEmpty())
			{
				cut[0] = k > 0 || enter > 0;
			}
			// The leg's start: the route's, or where it comes back into the scene.
			if (stops.isEmpty() || enter > 0)
			{
				stops.add(new int[]{(int) Math.round(from[0] + way[0] * enter),
					(int) Math.round(from[1] + way[1] * enter)});
			}
			stops.add(new int[]{(int) Math.round(from[0] + way[0] * leave),
				(int) Math.round(from[1] + way[1] * leave)});
			lastLeg = k;
			lastLeave = leave;
		}
		cut[1] = lastLeg < route.length - 2 || lastLeave < 1;
		return lastLeg >= 0;
	}

	/**
	 * The nearest marked cell within a tile of a place, or -1.
	 */
	private static int nearestWater(River river, LocalPoint at, boolean[] marked)
	{
		int nearestCell = -1;
		double nearest = Double.MAX_VALUE;
		int reach = PER_TILE + 1;
		int ci = (int) Math.floor((at.getX() - river.x0) / (double) CELL);
		int cj = (int) Math.floor((at.getY() - river.y0) / (double) CELL);
		for (int j = Math.max(0, cj - reach); j <= Math.min(river.height - 1, cj + reach); j++)
		{
			for (int i = Math.max(0, ci - reach); i <= Math.min(river.width - 1, ci + reach); i++)
			{
				if (!marked[j * river.width + i])
				{
					continue;
				}
				double d = hypot(river.x0 + (i + 0.5) * CELL - at.getX(), river.y0 + (j + 0.5) * CELL - at.getY());
				if (d <= 128 && d < nearest)
				{
					nearest = d;
					nearestCell = j * river.width + i;
				}
			}
		}
		return nearestCell;
	}

	/**
	 * Grows bounds (scene tiles: west, south, east, north) to take in a bake's water inside a box of scene tiles.
	 */
	private static void waterBounds(Baked saved, int baseX, int baseY, int[] within, int[] bounds)
	{
		for (int j = 0; j < saved.rows.length; j++)
		{
			int y = Math.floorDiv(saved.y0 + j, PER_TILE) - baseY;
			if (y < within[1] || y > within[3])
			{
				continue;
			}
			int[] runs = saved.rows[j];
			for (int k = 0; k + 1 < runs.length; k += 2)
			{
				int from = Math.max(within[0], Math.floorDiv(runs[k], PER_TILE) - baseX);
				int to = Math.min(within[2], Math.floorDiv(runs[k + 1] - 1, PER_TILE) - baseX);
				if (from <= to)
				{
					include(bounds, from, y);
					include(bounds, to, y);
				}
			}
		}
	}

	/**
	 * Grows bounds (west, south, east, north) to take in a place.
	 */
	static void include(int[] bounds, int x, int y)
	{
		bounds[0] = Math.min(bounds[0], x);
		bounds[1] = Math.min(bounds[1], y);
		bounds[2] = Math.max(bounds[2], x);
		bounds[3] = Math.max(bounds[3], y);
	}

	/**
	 * Marks a map's water from a baked river or lake, a run of water at a time.
	 */
	private static void bakedWet(Baked saved, int baseX, int baseY, River river)
	{
		int width = river.width;
		boolean[] water = river.water;
		int cellX0 = baseX * PER_TILE + Math.floorDiv(river.x0, CELL);
		int cellY0 = baseY * PER_TILE + Math.floorDiv(river.y0, CELL);
		for (int j = 0; j < river.height; j++)
		{
			int row = cellY0 + j - saved.y0;
			if (row < 0 || row >= saved.rows.length)
			{
				continue;
			}
			int[] runs = saved.rows[row];
			for (int k = 0; k + 1 < runs.length; k += 2)
			{
				int from = Math.max(0, runs[k] - cellX0);
				int to = Math.min(width, runs[k + 1] - cellX0);
				if (from < to)
				{
					Arrays.fill(water, j * width + from, j * width + to, true);
				}
			}
		}
		// Fish blockers: the cells of their tiles they cover are land; then fish allowers: theirs are water; then fish
		// surfacers' and divers': theirs bring deep fish up, or take them down.
		river.surface = saved.marks(2).isEmpty() ? null : new boolean[width * river.height];
		river.dive = saved.marks(3).isEmpty() ? null : new boolean[width * river.height];
		// Hiding spots (kind 4) aren't cells: they're places to head for.
		for (int kind = 0; kind < 4; kind++)
		{
			boolean[] cellsOf = kind == 2 ? river.surface : kind == 3 ? river.dive : water;
			for (Map.Entry<WorldPoint, String> mark : saved.marks(kind).entrySet())
			{
				int[] cells = blockedCells(mark.getValue());
				int i0 = mark.getKey().getX() * PER_TILE - cellX0;
				int j0 = mark.getKey().getY() * PER_TILE - cellY0;
				for (int j = Math.max(0, j0 + cells[2]); j < Math.min(river.height, j0 + cells[3]); j++)
				{
					for (int i = Math.max(0, i0 + cells[0]); i < Math.min(width, i0 + cells[1]); i++)
					{
						cellsOf[j * width + i] = kind != 0;
					}
				}
			}
		}
	}

	/**
	 * The cells of its tile a fish blocker or allower covers (WHOLE, a half such as WEST, or a quarter such as
	 * NORTHEAST): from and to column, west to east, and from and to row, south to north.
	 */
	static int[] blockedCells(String half)
	{
		return new int[]{half.contains("EAST") ? PER_TILE / 2 : 0, half.contains("WEST") ? PER_TILE / 2 : PER_TILE,
			half.contains("NORTH") ? PER_TILE / 2 : 0, half.contains("SOUTH") ? PER_TILE / 2 : PER_TILE};
	}

	/**
	 * Lays a river's path along its baked one, between the points in its box nearest its two ends (scene local units:
	 * start x, y, end x, y); false if they're the wrong way round or too close.
	 */
	private static boolean bakedPath(River river, Baked saved, int baseX, int baseY, int[] ends)
	{
		double offsetX = baseX * 128.0;
		double offsetY = baseY * 128.0;
		int from = nearestPoint(saved, river, ends[0] + offsetX, ends[1] + offsetY, offsetX, offsetY);
		int to = nearestPoint(saved, river, ends[2] + offsetX, ends[3] + offsetY, offsetX, offsetY);
		if (from < 0 || to - from < 2)
		{
			return false;
		}
		double[][] curved = curveThrough(saved.pathX, saved.pathY, from, to, offsetX, offsetY);
		finishPath(river, curved[0], curved[1], curved[0].length);
		return true;
	}

	/**
	 * Baked points are a tile apart: a curve through them (Catmull-Rom) from one to another, CURVE_STEPS points a
	 * tile, so a path turns smoothly instead of at each point; moved into the scene by the offset.
	 */
	private static double[][] curveThrough(double[] px, double[] py, int from, int to, double offsetX, double offsetY)
	{
		int segments = to - from;
		int count = segments * CURVE_STEPS + 1;
		double[] xs = new double[count];
		double[] ys = new double[count];
		for (int k = 0; k < count; k++)
		{
			int at = Math.min(k / CURVE_STEPS, segments - 1);
			double t = (k - at * CURVE_STEPS) / (double) CURVE_STEPS;
			int a = from + Math.max(at - 1, 0);
			int b = from + at;
			int c = from + at + 1;
			int d = from + Math.min(at + 2, segments);
			xs[k] = curve(px[a], px[b], px[c], px[d], t) - offsetX;
			ys[k] = curve(py[a], py[b], py[c], py[d], t) - offsetY;
		}
		return new double[][]{xs, ys};
	}

	/**
	 * Lays a river's side channels from their baked paths, those wholly in its box, each leaving and joining its path
	 * a way apart; fish take one by its share of the width at the fork.
	 */
	private static void bakedBranches(River river, Baked saved, int baseX, int baseY)
	{
		double offsetX = baseX * 128.0;
		double offsetY = baseY * 128.0;
		for (int b = 0; b < saved.branchPaths.size(); b++)
		{
			int[] points = saved.branchPaths.get(b);
			int set = b < saved.branchShares.size() ? saved.branchShares.get(b) : -1;
			int count = points.length / 2;
			if (count < 3)
			{
				continue;
			}
			double[] px = new double[count];
			double[] py = new double[count];
			boolean inside = true;
			for (int k = 0; k < count; k++)
			{
				px[k] = points[2 * k];
				py[k] = points[2 * k + 1];
				double x = px[k] - offsetX;
				double y = py[k] - offsetY;
				inside &= x >= river.x0 && y >= river.y0 && x < river.x0 + river.width * CELL
					&& y < river.y0 + river.height * CELL;
			}
			if (!inside)
			{
				continue;
			}
			River line = new River(river);
			double[][] curved = curveThrough(px, py, 0, count - 1, offsetX, offsetY);
			finishPath(line, curved[0], curved[1], curved[0].length);
			double fromS = river.nearest(line.pathX[0], line.pathY[0]);
			double toS = river.nearest(line.pathX[line.pathX.length - 1], line.pathY[line.pathY.length - 1]);
			if (toS - fromS < 256)
			{
				continue;
			}
			// Its share: its room against the river's own over the same stretch.
			double branchRoom = 0;
			for (double room : line.room)
			{
				branchRoom += room / line.room.length;
			}
			double mainRoom = 0;
			int mainPoints = 0;
			for (int k = 0; k < river.along.length; k++)
			{
				if (river.along[k] >= fromS && river.along[k] <= toS)
				{
					mainRoom += river.room[k];
					mainPoints++;
				}
			}
			mainRoom /= Math.max(1, mainPoints);
			double share = set >= 0 ? set / 100.0 : branchRoom / Math.max(1, branchRoom + mainRoom);
			river.branches.add(new Branch(line, fromS, toS, share));
		}
	}

	// Points a tile along the curve through the baked path's points.
	private static final int CURVE_STEPS = 8;

	/**
	 * A Catmull-Rom curve between b and c, t of the way, steered by the points either side.
	 */
	private static double curve(double a, double b, double c, double d, double t)
	{
		return b + 0.5 * t * (c - a + t * (2 * a - 5 * b + 4 * c - d + t * (3 * (b - c) + d - a)));
	}

	/**
	 * The baked path point inside a river's box nearest a place (world local units), or -1.
	 */
	private static int nearestPoint(Baked saved, River river, double x, double y, double offsetX, double offsetY)
	{
		double west = river.x0 + offsetX;
		double south = river.y0 + offsetY;
		double east = west + river.width * CELL;
		double north = south + river.height * CELL;
		int best = -1;
		double nearest = Double.MAX_VALUE;
		for (int k = 0; k < saved.pathX.length; k++)
		{
			double px = saved.pathX[k];
			double py = saved.pathY[k];
			if (px < west || px >= east || py < south || py >= north)
			{
				continue;
			}
			double d = (px - x) * (px - x) + (py - y) * (py - y);
			if (d < nearest)
			{
				nearest = d;
				best = k;
			}
		}
		return best;
	}

	// Working array for clearances, kept from one map to the next.
	private static int[] distances = new int[0];

	/**
	 * Distance from each water cell to the bank, by a two-pass chamfer transform.
	 */
	static void clearances(River river)
	{
		int width = river.width;
		int height = river.height;
		int cells = width * height;
		distances = distances.length < cells ? new int[cells] : distances;
		int[] d = distances;
		int diagonal = (int) Math.round(CELL * Math.sqrt(2));
		for (int c = 0; c < cells; c++)
		{
			d[c] = river.water[c] ? Integer.MAX_VALUE / 4 : 0;
		}
		for (int j = 0; j < height; j++)
		{
			for (int i = 0; i < width; i++)
			{
				int c = j * width + i;
				// Land stays 0.
				if (d[c] == 0)
				{
					continue;
				}
				if (i > 0)
				{
					d[c] = Math.min(d[c], d[c - 1] + CELL);
				}
				if (j > 0)
				{
					d[c] = Math.min(d[c], d[c - width] + CELL);
					if (i > 0)
					{
						d[c] = Math.min(d[c], d[c - width - 1] + diagonal);
					}
					if (i < width - 1)
					{
						d[c] = Math.min(d[c], d[c - width + 1] + diagonal);
					}
				}
			}
		}
		for (int j = height - 1; j >= 0; j--)
		{
			for (int i = width - 1; i >= 0; i--)
			{
				int c = j * width + i;
				if (d[c] == 0)
				{
					continue;
				}
				if (i < width - 1)
				{
					d[c] = Math.min(d[c], d[c + 1] + CELL);
				}
				if (j < height - 1)
				{
					d[c] = Math.min(d[c], d[c + width] + CELL);
					if (i < width - 1)
					{
						d[c] = Math.min(d[c], d[c + width + 1] + diagonal);
					}
					if (i > 0)
					{
						d[c] = Math.min(d[c], d[c + width - 1] + diagonal);
					}
				}
			}
		}
		// Measured to the cell edge, not its centre; kept in whole local units.
		for (int c = 0; c < cells; c++)
		{
			if (river.water[c])
			{
				river.clearance[c] = (short) Math.min(Short.MAX_VALUE, d[c] - CELL / 2);
			}
		}
		beds(river);
	}

	/**
	 * A circling shrimp or anchovy's depth past its sink: its own between KRILL_TOP and KRILL_CIRCLE_RISE, deeper on
	 * inner lanes and by its own spread.
	 */
	private double krillCircleDepth(River river, Swimmer swimmer, double x, double y)
	{
		int lanes = swimmer.circle.lanes.length;
		double inner = lanes > 1 ? (lanes - 1 - swimmer.circleLane) / (double) (lanes - 1) : 0;
		double depth = -ShoreFish.KRILL_CIRCLE_RISE
			- swimmer.height * (swimmer.look.sink - ShoreFish.KRILL_CIRCLE_RISE - ShoreFish.KRILL_TOP)
			+ inner * ShoreFish.KRILL_INNER_DEEPER + swimmer.height * ShoreFish.KRILL_DEPTH_SPREAD;
		return depth;
	}

	/**
	 * A shrimp's or anchovy's depth past its sink, raised to keep above KRILL_BED_SHARE of 117 HD's bed.
	 */
	private double krillOffBed(River river, Swimmer swimmer, double x, double y, double depth)
	{
		return seeThrough
			? Math.min(depth, river.bedAt(x, y) * KRILL_BED_SHARE - swimmer.look.sink) : depth;
	}

	/**
	 * The deepest a deep fish swims of its own (117 HD), lake fish a little deeper.
	 */
	private static int deepest(Shoal shoal)
	{
		return Math.max(DEEP_LEAST, shoal.lake ? (int) (DEEP_MOST * LAKE_DEEPER) : DEEP_MOST);
	}

	/**
	 * A deep fish's depth over 117 HD's bed, within its kind's share of the bed's depth (anglerfish counting their
	 * sink): that share of the water under it (counted at most bedDeepest deep) times its own depth against the
	 * deepest, so it rises and sinks with the bed.
	 */
	private static double bedDepth(River river, Swimmer swimmer, double x, double y, double bedDeepest, int deepest)
	{
		boolean angler = swimmer.item == ItemID.RAW_ANGLERFISH;
		double share = angler ? ANGLERFISH_BED_SHARE
			: swimmer.item == ItemID.RAW_SWORDFISH ? SWORDFISH_BED_SHARE : BED_SHARE;
		double room = Math.max(0,
			Math.min(river.bedAt(x, y), bedDeepest) * share - (angler ? swimmer.look.sink : 0));
		return room * Math.min(1, schoolDeep(swimmer) / deepest);
	}

	/**
	 * How deep a deep fish swims: its own depth, drawn towards its school's average.
	 */
	private static double schoolDeep(Swimmer swimmer)
	{
		Group group = swimmer.group;
		return group == null || group.deep <= 0 || group.members.size() < 2 ? swimmer.deep
			: group.deep + (swimmer.deep - group.deep) * SCHOOL_DEPTH_SPREAD;
	}

	/**
	 * 117 HD's bed depth at each tile corner, worked out as it does: corners touching land at 0, the rest a level
	 * deeper each pass while no neighbour is shallower.
	 */
	private static void beds(River river)
	{
		int tilesX = river.width / PER_TILE;
		int tilesY = river.height / PER_TILE;
		int across = tilesX + 1;
		byte[] level = new byte[across * (tilesY + 1)];
		for (int j = 0; j <= tilesY; j++)
		{
			for (int i = 0; i <= tilesX; i++)
			{
				// Water if the 4 cells touching the corner are (off the grid counts as water).
				boolean wet = true;
				for (int k = 0; k < 4 && wet; k++)
				{
					int ci = i * PER_TILE - 1 + (k & 1);
					int cj = j * PER_TILE - 1 + (k >> 1);
					wet = ci < 0 || cj < 0 || ci >= river.width || cj >= river.height || river.water[cj * river.width + ci];
				}
				wet = river.landCorners != null ? !river.landCorners[j * across + i] : wet;
				level[j * across + i] = (byte) (wet ? 1 : 0);
			}
		}
		// In 117 HD's order (across, then up), deepening in place.
		for (int pass = 1; pass < BED_LEVELS.length; pass++)
		{
			for (int i = 0; i <= tilesX; i++)
			{
				for (int j = 0; j <= tilesY; j++)
				{
					int c = j * across + i;
					int own = level[c];
					if (own > 0 && (i == 0 || level[c - 1] >= own) && (i == tilesX || level[c + 1] >= own)
						&& (j == 0 || level[c - across] >= own) && (j == tilesY || level[c + across] >= own))
					{
						level[c]++;
					}
				}
			}
		}
		river.bed = new short[level.length];
		for (int c = 0; c < level.length; c++)
		{
			river.bed[c] = (short) (level[c] == 0 ? 0 : (int) (BED_LEVELS[level[c] - 1] * 0.55f));
		}
		river.landCorners = null;
	}

	/**
	 * A shore's tile corners that 117 HD counts as land, worked out from the scene as it does: every corner of a tile
	 * with no floor or a non-water painted floor, and the corners of a shaped tile's non-water faces. Water is 117 HD's
	 * default water textures (1, 24, 25, 130 to 189, 208); its area overrides aren't known here.
	 */
	static void landCorners(WorldView view, int plane, River river)
	{
		Tile[][] tiles = view.getScene().getTiles()[plane];
		int tilesX = river.width / PER_TILE;
		int tilesY = river.height / PER_TILE;
		int across = tilesX + 1;
		int tileX0 = Math.floorDiv(river.x0, 128);
		int tileY0 = Math.floorDiv(river.y0, 128);
		boolean[] land = new boolean[across * (tilesY + 1)];
		for (int ty = 0; ty < tilesY; ty++)
		{
			for (int tx = 0; tx < tilesX; tx++)
			{
				int sx = tileX0 + tx;
				int sy = tileY0 + ty;
				Tile tile = sx < 0 || sy < 0 || sx >= tiles.length || sy >= tiles[sx].length ? null : tiles[sx][sy];
				tile = tile != null && tile.getBridge() != null ? tile.getBridge() : tile;
				SceneTilePaint paint = tile == null ? null : tile.getSceneTilePaint();
				SceneTileModel model = tile == null || paint != null ? null : tile.getSceneTileModel();
				if (model == null && (paint == null || !hdWater(paint.getTexture())))
				{
					int c = ty * across + tx;
					land[c] = land[c + 1] = land[c + across] = land[c + across + 1] = true;
				}
				else if (model != null)
				{
					int[] textures = model.getTriangleTextureId();
					int[][] faces = {model.getFaceX(), model.getFaceY(), model.getFaceZ()};
					for (int face = 0; face < faces[0].length; face++)
					{
						if (hdWater(textures == null ? -1 : textures[face]))
						{
							continue;
						}
						for (int[] corner : faces)
						{
							int x = model.getVertexX()[corner[face]];
							int y = model.getVertexZ()[corner[face]];
							int ci = x / 128 - tileX0;
							int cj = y / 128 - tileY0;
							if (x % 128 == 0 && y % 128 == 0 && ci >= 0 && cj >= 0 && ci <= tilesX && cj <= tilesY)
							{
								land[cj * across + ci] = true;
							}
						}
					}
				}
			}
		}
		river.landCorners = land;
	}

	/**
	 * Whether 117 HD counts a floor texture as water by default.
	 */
	static boolean hdWater(int texture)
	{
		return texture == 1 || texture == 24 || texture == 25 || texture >= 130 && texture <= 189 || texture == 208;
	}

	/**
	 * Sets a river's path from points along it, spaced evenly, with the room either side.
	 */
	private static void finishPath(River river, double[] xs, double[] ys, int count)
	{
		double[][] path = even(xs, ys, count);
		double[] pathX = path[0];
		double[] pathY = path[1];
		int points = pathX.length;
		river.pathX = pathX;
		river.pathY = pathY;
		river.along = new double[points];
		river.room = new double[points];
		double[] bank = new double[points];
		double walked = 0;
		for (int p = 0; p < points; p++)
		{
			walked += p == 0 ? 0 : hypot(pathX[p] - pathX[p - 1], pathY[p] - pathY[p - 1]);
			river.along[p] = walked;
			// The room either side: the distance to the nearest bank, which changes smoothly, can't run on through a
			// gap, and can't fold back on a bend, as the path keeps to the middle.
			bank[p] = Math.max(0, river.smoothClearance(pathX[p], pathY[p]) - BANK_GAP);
		}
		river.length = walked;
		// Smoothed along the river, over ROOM_SMOOTH points either side, so it doesn't step from cell to cell; rising at
		// most ROOM_SLACK past the bank distance, so it can't reach a rock.
		double sum = 0;
		int in = 0;
		for (int p = 0; p < Math.min(ROOM_SMOOTH, points); p++)
		{
			sum += bank[p];
			in++;
		}
		for (int p = 0; p < points; p++)
		{
			if (p + ROOM_SMOOTH < points)
			{
				sum += bank[p + ROOM_SMOOTH];
				in++;
			}
			if (p - ROOM_SMOOTH - 1 >= 0)
			{
				sum -= bank[p - ROOM_SMOOTH - 1];
				in--;
			}
			river.room[p] = Math.min(sum / in, bank[p] + ROOM_SLACK);
		}
	}

	// Room smoothing: path points averaged either side (16 local units apart), and the most it may rise past the bank
	// distance, local units.
	private static final int ROOM_SMOOTH = 4;
	private static final double ROOM_SLACK = 32;

	/**
	 * Respaces points evenly, PATH_STEP apart; returns their x and y.
	 */
	static double[][] even(double[] xs, double[] ys, int count)
	{
		double[] lengths = new double[count];
		double total = 0;
		for (int k = 0; k + 1 < count; k++)
		{
			lengths[k] = hypot(xs[k + 1] - xs[k], ys[k + 1] - ys[k]);
			total += lengths[k];
		}
		int points = Math.max(2, (int) Math.ceil(total / PATH_STEP) + 1);
		double[] evenX = new double[points];
		double[] evenY = new double[points];
		int k = 0;
		double walked = 0;
		for (int p = 0; p < points; p++)
		{
			double want = p * total / (points - 1);
			while (k < count - 2 && walked + lengths[k] < want)
			{
				walked += lengths[k];
				k++;
			}
			int next = Math.min(k + 1, count - 1);
			double t = Math.max(0, Math.min(1, (want - walked) / Math.max(1e-6, lengths[k])));
			evenX[p] = xs[k] + (xs[next] - xs[k]) * t;
			evenY[p] = ys[k] + (ys[next] - ys[k]) * t;
		}
		return new double[][]{evenX, evenY};
	}

	/**
	 * A kind's size, in percent, at a growing step.
	 */
	private static int size(int item, int step)
	{
		return Math.max(1, FishModels.look(item).size * step / growSteps(item));
	}

	/**
	 * A way's length; Math.hypot guards against overflow scene distances never come near, at many times the cost.
	 */
	private static double hypot(double x, double y)
	{
		return Math.sqrt(x * x + y * y);
	}

	/**
	 * A kind's size steps from nothing to full size.
	 */
	private static int growSteps(int item)
	{
		return item == ItemID.RAW_SHARK ? SHARK_GROW_STEPS : GROW_STEPS;
	}

	/**
	 * Client ticks until the next spawn.
	 */
	private int spawnGap(FishRandom random)
	{
		return (int) Math.max(1, TRAVEL_SPACING * spacingScale * crowding / TRAVEL_SPEED
			* (1 + random.nextDouble(-SPAWN_STRAY, SPAWN_STRAY)));
	}

	/**
	 * Adds a group of fish (at most so many) from a distance along the path, or round a place on a lake, growing in or
	 * full size. Returns how many.
	 */
	private int spawnGroup(Shoal shoal, int[] kinds, double s, double[] place, boolean grow, int cycle,
		FishRandom random, int most)
	{
		if (!schooled)
		{
			spawn(shoal, s, place, grow, cycle, random, kind(kinds, random, rainbow(kinds, random)), null, 0);
			return 1;
		}
		Group group = new Group(random);
		// Kinds that never school (ShoreFish.alone) and sturgeon: one picked comes alone.
		int lead = shoal.shore ? neediest(shoal, kinds) : kind(kinds, random, false);
		if (ShoreFish.alone(lead) || lead == STURGEON)
		{
			spawn(shoal, s, place, grow, cycle, random, lead, null, 0);
			return 1;
		}
		// The rest are of the lead's school sort (shore fish keep to their own: ShoreFish.schoolSort).
		int sort = ShoreFish.schoolSort(lead);
		kinds = Arrays.stream(kinds).filter(item -> !ShoreFish.alone(item) && ShoreFish.schoolSort(item) == sort)
			.toArray();
		// A rainbow fish group is all rainbow fish, and tighter, being smaller.
		boolean rainbow = rainbow(kinds, random);
		boolean big = lead == ItemID.TBWT_RAW_KARAMBWANJI;
		double radius = GROUP_RADIUS * scale(kind(kinds, random, rainbow)) * (big ? KARAMBWANJI_SCHOOL_WIDER : 1);
		// Mostly round, a little oval either way; sometimes flat, and then small.
		boolean flat = !big && random.nextDouble() < FLAT_CHANCE;
		int count = Math.min(most, big ? random.nextInt(KARAMBWANJI_SCHOOL_LEAST, KARAMBWANJI_SCHOOL_MOST + 1)
			: random.nextInt(GROUP_LEAST, (flat ? FLAT_MOST : GROUP_MOST) + 1));
		double wide = flat ? 1.6 : random.nextDouble(0.85, 1.2);
		double deep = flat ? 0.35 : random.nextDouble(0.85, 1.2);
		// On a lake, the school starts heading for a goal, its fish placed round the place facing it.
		double ux = 1;
		double uy = 0;
		if (shoal.lake)
		{
			double[] goal = lakeGoal(shoal, place[0], place[1], random);
			if (goal != null)
			{
				group.goalX = goal[0];
				group.goalY = goal[1];
				double apart = Math.max(1, hypot(goal[0] - place[0], goal[1] - place[1]));
				ux = (goal[0] - place[0]) / apart;
				uy = (goal[1] - place[1]) / apart;
			}
		}
		for (int n = 0; n < count; n++)
		{
			// A random place in the group's oval.
			double angle = random.nextDouble(2 * Math.PI);
			double out = radius * Math.sqrt(random.nextDouble());
			double ahead = out * Math.sin(angle) * deep;
			double across = out * Math.cos(angle) * wide;
			double along = shoal.lake ? 0 : Math.max(0, Math.min(shoal.river.length, s + radius + ahead));
			double[] at = null;
			if (shoal.lake)
			{
				at = new double[]{place[0] + ux * ahead - uy * across, place[1] + uy * ahead + ux * across};
				at = shoal.river.isWater(at[0], at[1]) ? at : place;
			}
			// The first is the kind picked to lead (one a shore is short of), the rest any.
			int item = n == 0 && !rainbow ? lead : notSturgeon(kinds, random, rainbow);
			Swimmer added = spawn(shoal, along, at, grow, cycle, random, item, group,
				across);
			if (added != null)
			{
				added.slotAlong = ahead;
			}
		}
		return count;
	}

	/**
	 * A kind's size against a trout's, 0.3 to 1, for how close it keeps to others.
	 */
	private static double scale(int item)
	{
		return Math.max(0.3, Math.min(1, FishModels.look(item).size / (double) FishModels.look(ItemID.RAW_TROUT).size));
	}

	/**
	 * Whether a new group (or fish, swimming randomly) is rainbow fish, now and then.
	 */
	private static boolean rainbow(int[] kinds, FishRandom random)
	{
		return has(kinds, RAINBOW) && random.nextDouble() < RAINBOW_SHARE;
	}

	/**
	 * Adds a lake school or solo fish at a place if the lake is short of fish, or a shore has none of a kind its spots
	 * bring. Returns how many came.
	 */
	private int topUp(Shoal shoal, double[] place, int cycle, FishRandom random)
	{
		// Fish grown in on a ring aren't the lake's own.
		Map<Integer, Integer> counts = new HashMap<>();
		int all = 0;
		for (Swimmer swimmer : shoal.fish)
		{
			if (ownFish(shoal, swimmer))
			{
				counts.merge(swimmer.item, 1, Integer::sum);
				all++;
			}
		}
		int missing = shoal.travelling - all;
		// A shore short of a kind's least (ShoreFish.least) gets one more, unless only at my spot.
		if (shoal.shore && !onlyAtSpot && shoreWants(shoal).keySet().stream()
			.anyMatch(item -> counts.getOrDefault(item, 0) < ShoreFish.least(item)))
		{
			missing = Math.max(missing, 1);
		}
		return missing > 0 ? lakeArrival(shoal, place, missing, cycle, random) : 0;
	}

	/**
	 * Adds a lake school, or a solo fish, at a place, with at most so many fish. Returns how many.
	 */
	private int lakeArrival(Shoal shoal, double[] place, int most, int cycle, FishRandom random)
	{
		int[] kinds = !shoal.shore ? shoal.kinds : shoreWants(shoal).entrySet().stream()
			.flatMapToInt(want -> IntStream.generate(want::getKey).limit(want.getValue())).toArray();
		if (kinds.length == 0)
		{
			return 0;
		}
		if (most < GROUP_LEAST || schooled && random.nextDouble()
			< (has(kinds, ItemID.TBWT_RAW_KARAMBWANJI) ? KARAMBWANJI_SOLO_SHARE : LAKE_SOLO_SHARE))
		{
			boolean hasSturgeon = has(kinds, STURGEON);
			int sturgeon = 0;
			for (Swimmer swimmer : hasSturgeon ? shoal.fish : List.<Swimmer>of())
			{
				sturgeon += swimmer.item == STURGEON ? 1 : 0;
			}
			boolean few = hasSturgeon && sturgeon < LAKE_STURGEON_SHARE * (shoal.fish.size() + 1);
			int item = few && random.nextBoolean() ? STURGEON
				: shoal.shore ? neediest(shoal, kinds) : notSturgeon(kinds, random, false);
			spawn(shoal, 0, place, true, cycle, random, item, null, 0);
			return 1;
		}
		return spawnGroup(shoal, kinds, 0, place, true, cycle, random, most);
	}

	/**
	 * A shore's expected mix: each kind's odds summed over shore spots within LAKE_REACH of its spawn points (with
	 * "own spots", its rings' spots), less kinds that only grow in on rings, and sharks under SHARK_ROOM.
	 */
	private Map<Integer, Integer> shoreWants(Shoal shoal)
	{
		Map<Integer, Integer> wants = new HashMap<>();
		boolean own = shoal.saved != null && shoal.saved.ownSpots;
		for (NPC spot : own ? shoal.circles.keySet() : riverSpots)
		{
			int[][] shore = ShoreFish.SPOTS.get(spot.getId());
			WorldPoint at = spot.getWorldLocation();
			if (shore == null || Arrays.stream(shoal.route).noneMatch(spawn -> spawn.getPlane() == at.getPlane()
				&& spawn.distanceTo2D(at) <= LAKE_REACH))
			{
				continue;
			}
			for (int k = 0; k < shore[0].length; k++)
			{
				int item = shore[0][k];
				if (shoreShown(item) && !ringOnly(shoal, item)
					&& (item != ItemID.RAW_SHARK || shoal.river.waterCells >= ShoreFish.SHARK_ROOM))
				{
					// Sharks scaled by the shore's baked "sharks" share.
					int odds = item == ItemID.RAW_SHARK && shoal.saved != null
						? shore[1][k] * shoal.saved.sharkShare / 100 : shore[1][k];
					wants.merge(item, odds, Integer::sum);
				}
			}
		}
		return wants;
	}

	/**
	 * Of the kinds an arrival may be (repeated by their odds: the shore's expected mix), one the shore has none of,
	 * else the one furthest below its share, so a shore keeps every kind its spots have.
	 */
	private static int neediest(Shoal shoal, int[] kinds)
	{
		Map<Integer, Integer> wants = new HashMap<>();
		for (int item : kinds)
		{
			wants.merge(item, 1, Integer::sum);
		}
		Map<Integer, Integer> counts = new HashMap<>();
		int total = 0;
		for (Swimmer swimmer : shoal.fish)
		{
			if (wants.containsKey(swimmer.item) && ownFish(shoal, swimmer))
			{
				counts.merge(swimmer.item, 1, Integer::sum);
				total++;
			}
		}
		// A kind with fewer than its least comes first, so rare ones (sharks, swordfish) are always there.
		List<Integer> none = new ArrayList<>(wants.keySet());
		none.removeIf(item -> counts.getOrDefault(item, 0) >= ShoreFish.least(item));
		if (!none.isEmpty())
		{
			return none.get(FishRandom.SHARED.nextInt(none.size()));
		}
		int best = kinds[0];
		double most = Double.NEGATIVE_INFINITY;
		for (int item : wants.keySet())
		{
			// Its share of the mix, of the fish there once this one has come, less those there.
			double need = wants.get(item) / (double) kinds.length * (total + 1) - counts.getOrDefault(item, 0);
			if (need > most)
			{
				most = need;
				best = item;
			}
		}
		return best;
	}

	/**
	 * Whether a shore fish shows: those under the water only with see-through water.
	 */
	private boolean shoreShown(int item)
	{
		return !ShoreFish.UNDER_WATER.contains(item) || seeThrough;
	}

	/**
	 * A random kind as kind() picks, but never a sturgeon (for schools, and lakes with sturgeon enough).
	 */
	private static int notSturgeon(int[] kinds, FishRandom random, boolean rainbow)
	{
		int item;
		do
		{
			item = kind(kinds, random, rainbow);
		}
		while (item == STURGEON);
		return item;
	}

	/**
	 * A rainbow fish, or a random other kind.
	 */
	private static int kind(int[] kinds, FishRandom random, boolean rainbow)
	{
		if (rainbow)
		{
			return RAINBOW;
		}
		int total = 0;
		for (int kind : kinds)
		{
			total += weight(kind);
		}
		if (total <= 0)
		{
			// All weights 0: evenly.
			int item;
			do
			{
				item = kinds[random.nextInt(kinds.length)];
			}
			while (item == RAINBOW);
			return item;
		}
		int pick = random.nextInt(total);
		for (int kind : kinds)
		{
			pick -= weight(kind);
			if (pick < 0)
			{
				return kind;
			}
		}
		return kinds[0];
	}

	private static int weight(int kind)
	{
		return kind == RAINBOW ? 0 : WEIGHTS.getOrDefault(kind, 1);
	}

	private static boolean has(int[] kinds, int item)
	{
		for (int kind : kinds)
		{
			if (kind == item)
			{
				return true;
			}
		}
		return false;
	}

	/**
	 * Adds a fish at a distance along the path, growing in or full size, in a group (or null) at a place across it.
	 * Returns it, or null if its model isn't made yet.
	 */
	private Swimmer spawn(Shoal shoal, double s, double[] place, boolean grow, int cycle, FishRandom random,
		int item, Group group, double slot)
	{
		int step = grow ? 1 : growSteps(item);
		Model model = models.model(item, size(item, step), 0, 0);
		if (model == null)
		{
			return null;
		}
		RuneLiteObject fish = client.createRuneLiteObject();
		fish.setModel(model);
		Swimmer swimmer = new Swimmer(fish, item, random);
		swimmer.step = step;
		swimmer.wantStep = step;
		swimmer.s = s;
		swimmer.growingSince = grow ? cycle + (stagger ? random.nextInt(GROW_STAGGER + 1) : 0) : -1;
		swimmer.leapsFrom = cycle + random.nextInt((int) (LEAP_EVERY * 50) + 1);
		// Skip circles it's already past.
		for (Circle circle : shoal.circles.values())
		{
			if (!shoal.lake && s > circle.along - JOIN_BEFORE)
			{
				swimmer.decided.add(circle);
			}
		}
		swimmer.group = group;
		swimmer.slot = slot;
		swimmer.scale = scale(item);
		int deepest = deepest(shoal);
		double[] band = DEPTHS.getOrDefault(item, ANY_DEPTH);
		// Shrimps and anchovies spread up to KRILL_TOP under the surface (above their sink).
		int least = ShoreFish.isKrill(item) ? ShoreFish.KRILL_TOP - FishModels.look(item).sink
			: DEEP_LEAST + (int) ((deepest - DEEP_LEAST) * band[0]);
		int most = DEEP_LEAST + (int) ((deepest - DEEP_LEAST) * band[1]);
		boolean karambwan = item == ItemID.TBWT_RAW_KARAMBWAN;
		least = karambwan ? Math.min(most, Math.max(least, KARAMBWAN_DEEPER)) : least;
		// Sharks keep to their own sink.
		swimmer.deep = seeThrough && item != ItemID.RAW_SHARK ? random.nextInt(least, most + 1) : 0;
		swimmer.depthNow = swimmer.deep;
		if (group != null)
		{
			group.members.add(swimmer);
		}
		if (shoal.lake)
		{
			swimmer.x = place[0];
			swimmer.y = place[1];
			swimmer.s = swimmer.x;
			swimmer.facing = group != null && !Double.isNaN(group.goalX)
				? Math.atan2(group.goalY - place[1], group.goalX - place[0]) : random.nextDouble(2 * Math.PI);
		}
		else
		{
			shoal.river.at(s, point);
			double offset = group != null ? group.across * point[4] + slot : swimmer.across * point[4];
			swimmer.x = point[0] - point[3] * offset;
			swimmer.y = point[1] + point[2] * offset;
			swimmer.facing = Math.atan2(point[3], point[2]);
		}
		swimmer.headX = Math.cos(swimmer.facing);
		swimmer.headY = Math.sin(swimmer.facing);
		swimmer.swimming = TRAVEL_SPEED * swimmer.speed;
		fish.setLocation(new LocalPoint((int) swimmer.x, (int) swimmer.y, shoal.worldView), shoal.plane);
		// One spawned in sight grows in as new fish do; one out of sight grows in once it comes into sight.
		swimmer.inSight = inSight(shoal, swimmer) ? 1 : 0;
		show(shoal, swimmer, 0, cycle);
		shoal.fish.add(swimmer);
		return swimmer;
	}

	/**
	 * Removes a spot's circle; its fish swim on. Returns whether it was a spot here.
	 */
	boolean remove(NPC spot)
	{
		riverSpots.remove(spot);
		if (toAttach.remove(spot))
		{
			return true;
		}
		for (Opening opening : openings)
		{
			if (opening.spots.remove(spot))
			{
				return true;
			}
		}
		Shoal shoal = shoalOf(spot);
		if (shoal == null)
		{
			return false;
		}
		Circle circle = shoal.circles.remove(spot);
		log.debug("{}: ring for spot {} at {} gone", label(shoal.route), spot.getId(), spot.getWorldLocation());
		for (Swimmer swimmer : shoal.fish)
		{
			if (swimmer.circle == circle && grows(shoal, swimmer.item))
			{
				// Grown in on the ring: swims off and shrinks away.
				if (swimmer.shrinkingSince < 0)
				{
					swimOff(shoal, swimmer, circle, client.getGameCycle(), FishRandom.SHARED);
				}
			}
			else if (swimmer.circle == circle)
			{
				leave(shoal, swimmer);
			}
			// Filler fish on their way swim on as ordinary fish; nobody keeps the gone circle.
			if (swimmer.bound == circle)
			{
				swimmer.bound = null;
				swimmer.goalX = Double.NaN;
			}
			swimmer.decided.remove(circle);
		}
		return true;
	}

	/**
	 * Now and then breaks up a big group: each fish darts outwards from its middle at a burst of speed, then swims on
	 * alone in a lane of its own.
	 */
	private static void scatter(Shoal shoal, int ticks, int cycle, FishRandom random)
	{
		// Each big group rolls once, the first time one of its fish comes up.
		for (int n = 0; n < shoal.fish.size(); n++)
		{
			Group group = shoal.fish.get(n).group;
			if (group == null || group.members.size() < SCATTER_LEAST || group.rolledAt == cycle)
			{
				continue;
			}
			group.rolledAt = cycle;
			boolean karambwanji = group.members.get(0).item == ItemID.TBWT_RAW_KARAMBWANJI;
			if (random.nextDouble() >= ticks * (karambwanji ? KARAMBWANJI_SCATTER_RATE : SCATTER_RATE)
				|| climbing(group))
			{
				continue;
			}
			double middleX = 0;
			double middleY = 0;
			for (Swimmer member : group.members)
			{
				middleX += member.x / group.members.size();
				middleY += member.y / group.members.size();
			}
			// Less likely with little room round it: as likely as its room to the banks against SCATTER_ROOM.
			if (random.nextDouble() * (karambwanji ? KARAMBWANJI_SCATTER_ROOM : SCATTER_ROOM)
				> shoal.river.clearanceAt(middleX, middleY))
			{
				continue;
			}
			if (karambwanji && shoal.lake && group.members.size() >= 2 * SPLIT_LEAST
				&& random.nextDouble() < KARAMBWANJI_SPLIT_SHARE)
			{
				split(group, middleX, middleY, cycle, random);
				continue;
			}
			for (Swimmer member : new ArrayList<>(group.members))
			{
				ungroup(member);
				member.across = random.nextDouble(-1, 1) * SPREAD;
				member.burstUntil = cycle + BURST_CYCLES;
				// No leaping for a while after scattering.
				member.leapsFrom = Math.max(member.leapsFrom, cycle + SCATTER_LEAP_WAIT);
				if (shoal.lake)
				{
					member.goalX = Double.NaN;
					member.regroupAt = cycle + regroupWait(member, random);
				}
				double dx = member.x - middleX;
				double dy = member.y - middleY;
				double apart = hypot(dx, dy);
				double angle = apart > 1 ? Math.atan2(dy, dx) : random.nextDouble(2 * Math.PI);
				member.repelX += SCATTER_PUSH * Math.cos(angle);
				member.repelY += SCATTER_PUSH * Math.sin(angle);
			}
		}
	}

	/**
	 * Splits a karambwanji school into 2-3 smaller ones, by side of its middle, each darting off its own way.
	 */
	private static void split(Group group, double middleX, double middleY, int cycle, FishRandom random)
	{
		int parts = group.members.size() >= 3 * SPLIT_LEAST ? random.nextInt(2, 4) : 2;
		double base = random.nextDouble(2 * Math.PI);
		double sector = 2 * Math.PI / parts;
		List<List<Swimmer>> sides = new ArrayList<>();
		for (int n = 0; n < parts; n++)
		{
			sides.add(new ArrayList<>());
		}
		for (Swimmer member : group.members)
		{
			double angle = Math.atan2(member.y - middleY, member.x - middleX) - base;
			angle = ((angle % (2 * Math.PI)) + 2 * Math.PI) % (2 * Math.PI);
			sides.get(Math.min(parts - 1, (int) (angle / sector))).add(member);
		}
		for (int n = 0; n < parts; n++)
		{
			List<Swimmer> side = sides.get(n);
			Group part = side.size() > 1 ? new Group(random) : null;
			if (part != null)
			{
				part.mergeFrom = cycle + KARAMBWANJI_MERGE_WAIT;
			}
			double angle = base + (n + 0.5) * sector;
			for (Swimmer member : side)
			{
				ungroup(member);
				member.goalX = Double.NaN;
				member.burstUntil = cycle + BURST_CYCLES;
				member.leapsFrom = Math.max(member.leapsFrom, cycle + SCATTER_LEAP_WAIT);
				member.repelX += SCATTER_PUSH * Math.cos(angle);
				member.repelY += SCATTER_PUSH * Math.sin(angle);
				if (part != null)
				{
					join(part, member, random);
				}
				else
				{
					member.across = random.nextDouble(-1, 1) * SPREAD;
					member.regroupAt = cycle + regroupWait(member, random);
				}
			}
		}
	}

	/**
	 * Client ticks a fish left alone waits before looking for a school.
	 */
	private static int regroupWait(Swimmer swimmer, FishRandom random)
	{
		return swimmer.item == ItemID.TBWT_RAW_KARAMBWANJI
			? random.nextInt(KARAMBWANJI_REGROUP_LEAST, KARAMBWANJI_REGROUP_MOST + 1)
			: random.nextInt(REGROUP_LEAST, REGROUP_MOST + 1);
	}

	/**
	 * Whether any of a group is climbing.
	 */
	private static boolean climbing(Group group)
	{
		for (Swimmer member : group.members)
		{
			if (member.slope > 1)
			{
				return true;
			}
		}
		return false;
	}

	/**
	 * Lakes: scattered fish, once alone a while, join a nearby school with room, or pair up with another scattered
	 * fish into a new one. Rainbow fish school only with rainbow fish, shore fish only with their school sort
	 * (ShoreFish.schoolSort). Any lone karambwanji looks for one, and small karambwanji schools merge.
	 */
	private static void regroup(Shoal shoal, int cycle, FishRandom random)
	{
		boolean karambwanji = false;
		for (Swimmer swimmer : shoal.fish)
		{
			boolean small = swimmer.item == ItemID.TBWT_RAW_KARAMBWANJI;
			karambwanji |= small;
			if (small && swimmer.regroupAt < 0 && alone(swimmer))
			{
				swimmer.regroupAt = cycle + regroupWait(swimmer, random);
			}
			if (swimmer.regroupAt < 0 || cycle < swimmer.regroupAt || !alone(swimmer))
			{
				continue;
			}
			double range = small ? KARAMBWANJI_REGROUP_RANGE : REGROUP_RANGE;
			Swimmer nearest = null;
			double nearestApart = range * range;
			for (Swimmer other : shoal.fish)
			{
				if (other == swimmer || (other.item == RAINBOW) != (swimmer.item == RAINBOW)
					|| ShoreFish.schoolSort(other.item) != ShoreFish.schoolSort(swimmer.item))
				{
					continue;
				}
				boolean school = other.group != null && other.group.members.size() < (other.item == ItemID.TBWT_RAW_KARAMBWANJI
					? KARAMBWANJI_SCHOOL_MOST : GROUP_MOST) && other.circle == null
					&& other.shrinkingSince < 0;
				boolean ready = other.regroupAt >= 0 && cycle >= other.regroupAt && alone(other);
				double dx = other.x - swimmer.x;
				double dy = other.y - swimmer.y;
				double apart = dx * dx + dy * dy;
				if ((school || ready) && apart < nearestApart)
				{
					nearest = other;
					nearestApart = apart;
				}
			}
			if (nearest == null)
			{
				continue;
			}
			Group group = nearest.group;
			if (group == null)
			{
				group = new Group(random);
				group.goalX = nearest.goalX;
				group.goalY = nearest.goalY;
				join(group, nearest, random);
			}
			join(group, swimmer, random);
		}
		if (karambwanji)
		{
			merge(shoal, cycle, random);
		}
	}

	/**
	 * Karambwanji schools with room for each other, near enough and free to merge, join up: the smaller into the
	 * bigger.
	 */
	private static void merge(Shoal shoal, int cycle, FishRandom random)
	{
		double range = KARAMBWANJI_REGROUP_RANGE * KARAMBWANJI_REGROUP_RANGE;
		for (Swimmer swimmer : shoal.fish)
		{
			Group group = swimmer.group;
			if (!mergeable(swimmer, cycle))
			{
				continue;
			}
			Group nearest = null;
			double nearestApart = range;
			for (Swimmer other : shoal.fish)
			{
				Group with = other.group;
				if (with == group || !mergeable(other, cycle)
					|| group.members.size() + with.members.size() > KARAMBWANJI_SCHOOL_MOST)
				{
					continue;
				}
				double dx = with.middleX - group.middleX;
				double dy = with.middleY - group.middleY;
				double apart = dx * dx + dy * dy;
				if (apart < nearestApart)
				{
					nearest = with;
					nearestApart = apart;
				}
			}
			if (nearest != null)
			{
				Group into = nearest.members.size() >= group.members.size() ? nearest : group;
				Group from = into == group ? nearest : group;
				for (Swimmer member : new ArrayList<>(from.members))
				{
					ungroup(member);
					join(into, member, random);
				}
			}
		}
	}

	/**
	 * Whether a fish leads (comes first in) a karambwanji school that may merge now, its middle worked out.
	 */
	private static boolean mergeable(Swimmer swimmer, int cycle)
	{
		Group group = swimmer.group;
		return swimmer.item == ItemID.TBWT_RAW_KARAMBWANJI && group != null && group.members.size() > 1
			&& group.members.get(0) == swimmer && group.middleAt >= 0 && cycle >= group.mergeFrom
			&& swimmer.circle == null && swimmer.shrinkingSince < 0;
	}

	private static boolean alone(Swimmer swimmer)
	{
		return swimmer.group == null && swimmer.circle == null && swimmer.bound == null && swimmer.home == null
			&& swimmer.shrinkingSince < 0;
	}

	/**
	 * Puts a fish into a school at a random place in it.
	 */
	private static void join(Group group, Swimmer swimmer, FishRandom random)
	{
		double angle = random.nextDouble(2 * Math.PI);
		double out = GROUP_RADIUS * swimmer.scale * Math.sqrt(random.nextDouble())
			* (swimmer.item == ItemID.TBWT_RAW_KARAMBWANJI ? KARAMBWANJI_SCHOOL_WIDER : 1);
		swimmer.slot = out * Math.cos(angle);
		swimmer.slotAlong = out * Math.sin(angle);
		swimmer.regroupAt = -1;
		swimmer.setOffAt = -1;
		swimmer.group = group;
		group.members.add(swimmer);
	}

	/**
	 * Takes a fish out of its group, if any.
	 */
	private static void ungroup(Swimmer swimmer)
	{
		if (swimmer.group != null)
		{
			// Keep the speed it had in the group.
			swimmer.speed = swimmer.group.speed * (1 + (swimmer.speed - 1) * OWN_SPEED);
			swimmer.group.members.remove(swimmer);
			swimmer.group = null;
		}
	}

	/**
	 * Sends a circling fish back down the river, or off round the lake.
	 */
	private static void leave(Shoal shoal, Swimmer swimmer)
	{
		swimmer.circle = null;
		if (shoal.lake)
		{
			swimmer.goalX = Double.NaN;
			return;
		}
		swimmer.s = Math.max(swimmer.s, shoal.river.nearest(swimmer.x, swimmer.y));
	}

	/**
	 * Adds the kinds of every river and lake in sight, so their models are kept.
	 */
	void addKinds(Set<Integer> swimming)
	{
		// Every kind a river or lake may show, not only those swimming now, so a rare kind's models aren't dropped
		// and made again.
		for (Shoal shoal : shoals)
		{
			for (int kind : shoal.kinds)
			{
				swimming.add(kind);
			}
		}
	}

	/**
	 * Moves every fish, each client tick.
	 */
	void swim()
	{
		long opened = System.nanoTime();
		advanceOpenings();
		probe.add(Probe.MAPPING, opened);
		if (shoals.isEmpty())
		{
			return;
		}
		int cycle = client.getGameCycle();
		crowd(cycle);
		FishRandom random = FishRandom.SHARED;
		Player player = client.getLocalPlayer();
		Actor fishing = player == null ? null : player.getInteracting();
		fishingNow = fishing;
		boolean fishingNear = fishing != null
			&& player.getWorldLocation().distanceTo2D(fishing.getWorldLocation()) <= FISHING_NEAR;
		List<NPC> moved = this.moved;
		moved.clear();
		for (Iterator<Shoal> all = shoals.iterator(); all.hasNext(); )
		{
			Shoal shoal = all.next();
			// Rivers and lakes the player's been far from a while shrink their fish away, then go.
			if (shoal.farSince >= 0 && cycle - shoal.farSince > LINGER && !shoal.leaving)
			{
				shoal.leaving = true;
				for (Swimmer swimmer : shoal.fish)
				{
					swimmer.shrinkingSince = swimmer.shrinkingSince >= 0 ? swimmer.shrinkingSince : cycle;
				}
			}
			if (shoal.leaving && shoal.fish.isEmpty())
			{
				hide(shoal);
				all.remove();
				shoalGone = true;
				continue;
			}
			// Re-add spots that moved.
			for (Circle circle : shoal.circles.values())
			{
				if (!circle.npc.getWorldLocation().equals(circle.spot))
				{
					log.debug("Spot {} moved from {} to {}", circle.npc.getId(), circle.spot, circle.npc.getWorldLocation());
					moved.add(circle.npc);
				}
			}
			int ticks = Math.min(10, cycle - shoal.movedAt);
			shoal.movedAt = cycle;
			if (ticks <= 0)
			{
				continue;
			}
			for (Circle circle : shoal.circles.values())
			{
				glide(shoal, circle, circle.npc == fishing, ticks);
				circle.rod = circle.npc == fishing && circle.npc == chosenSpot ? chosenRod : circle.rod;
			}
			long started = System.nanoTime();
			shoal.ready = shoal.ready || smallestMade(shoal);
			if (shoal.ready)
			{
				fillSome(shoal, cycle, random);
			}
			if (shoal.ready && shoal.shore && !shoal.leaving)
			{
				crowdLobsters(shoal, cycle, random);
			}
			started = probe.add(Probe.FILLING, started);
			shoal.deciding = cycle >= shoal.nextDecision;
			if (shoal.deciding)
			{
				shoal.nextDecision = cycle + DECIDE_EVERY;
			}
			int travelling = 0;
			Map<Circle, Integer> circling = this.circling;
			circling.clear();
			for (Swimmer swimmer : shoal.fish)
			{
				// Circling, or a filler fish on its way (holding its place); lane fish only: shrimps and anchovies
				// grow in to targets of their own.
				if (swimmer.shrinkingSince >= 0)
				{
					continue;
				}
				Circle at = swimmer.circle != null ? swimmer.circle : swimmer.bound;
				if (at != null)
				{
					circling.merge(at, ShoreFish.isKrill(swimmer.item) ? 0 : 1, Integer::sum);
				}
				else
				{
					travelling++;
				}
			}
			// Lakes keep their fish for good, topping up to the cap from the emptiest spawn point.
			if (shoal.lake && shoal.ready && !shoal.leaving && cycle >= shoal.nextSpawn)
			{
				topUp(shoal, emptiestSpawn(shoal), cycle, random);
				shoal.nextSpawn = cycle + random.nextInt(LAKE_SPAWN_LEAST, LAKE_SPAWN_MOST + 1);
			}
			if (shoal.lake && cycle >= shoal.nextTrim)
			{
				trimLake(shoal, cycle);
				shoal.nextTrim = cycle + LAKE_TRIM_EVERY;
			}
			started = probe.add(Probe.SPAWNING, started);
			// Rivers keep fish round the player, filling empty stretches.
			if (!shoal.lake && !shoal.leaving && cycle >= shoal.nextWindow)
			{
				shoal.spacing = riverSpacing(shoal.route);
				updateWindow(shoal);
				// Walked towards the end of what's mapped: map again round the player, a step a tick, keeping the fish.
				WorldView view = client.getTopLevelWorldView();
				if (shoal.remapping == null && outgrown(shoal) && view != null)
				{
					shoal.remapping = new Mapping(view, shoal.route, shoal.plane);
				}
				if (shoal.toFill.isEmpty())
				{
					fillGaps(shoal, random);
				}
				shoal.nextWindow = cycle + WINDOW_EVERY;
			}
			started = probe.add(Probe.WINDOW, started);
			// Rivers spawn at the window's upstream edge on a steady timer so no gaps open, capped at twice the target.
			boolean flowing = !shoal.lake && shoal.ready && !shoal.leaving && !onlyAtSpot;
			if (flowing && cycle >= shoal.nextSpawn)
			{
				int count = travelling < 2 * windowFish(shoal)
					? spawnGroup(shoal, shoal.kinds, shoal.windowFrom, null, true, cycle, random, Integer.MAX_VALUE) : 1;
				shoal.nextSpawn = Math.max(shoal.nextSpawn + spawnGap(random) * count, cycle);
			}
			if (flowing && schooled && cycle >= shoal.nextSolo)
			{
				if (travelling < 2 * windowFish(shoal))
				{
					spawn(shoal, shoal.windowFrom, null, true, cycle, random, kind(shoal.kinds, random, false), null, 0);
				}
				shoal.nextSolo = Math.max(shoal.nextSolo + (int) (spawnGap(random) * SOLO_EVERY), cycle);
			}
			// Splashes go once played.
			shoal.splashes.removeIf(splash -> !splash.isActive());
			// Leaping fish swim up their rivers, so nothing drifts down them.
			if (!shoal.lake && !onlyAtSpot && shoal.kinds != LEAPING_FISH)
			{
				drift(shoal, ticks, cycle, random);
			}
			if (!shoal.leaving && fishingNear)
			{
				refill(shoal, fishing, cycle, random);
			}
			started = probe.add(Probe.SPAWNING, started);
			if (schooled)
			{
				if (shoal.deciding)
				{
					scatter(shoal, ticks * DECIDE_EVERY, cycle, random);
					if (shoal.lake)
					{
						regroup(shoal, cycle, random);
					}
				}
				// Order the fish down the river for deciding; they barely change order, so this is quick.
				if (shoal.deciding)
				{
					shoal.byAlong.clear();
					shoal.byAlong.addAll(shoal.fish);
					shoal.byAlong.sort((a, b) -> Double.compare(a.s, b.s));
					for (int n = 0; n < shoal.byAlong.size(); n++)
					{
						shoal.byAlong.get(n).order = n;
					}
				}
			}
			started = probe.add(Probe.SCHOOLS, started);
			for (Iterator<Swimmer> it = shoal.fish.iterator(); it.hasNext(); )
			{
				Swimmer swimmer = it.next();
				if (swimmer.circle == null)
				{
					// Not mid-leap: it'd join at its leaping speed, unable to turn, and then swerve in.
					boolean deciding = shoal.deciding && swimmer.leapingSince < 0;
					for (Circle circle : deciding && !shoal.ringsGrow && swimmer.home == null ? shoal.circles.values()
						: List.<Circle>of())
					{
						// Lake fish may decide again once they've swum well away.
						double dx = swimmer.x - circle.x;
						double dy = swimmer.y - circle.y;
						double apartSquared = dx * dx + dy * dy;
						if (shoal.lake && apartSquared > 4 * LAKE_JOIN_RANGE * LAKE_JOIN_RANGE)
						{
							swimmer.decided.remove(circle);
						}
						if (swimmer.circle == null && !swimmer.decided.contains(circle)
							&& (shoal.lake ? apartSquared <= LAKE_JOIN_RANGE * LAKE_JOIN_RANGE
							: swimmer.s >= circle.along - JOIN_BEFORE))
						{
							// Lake fish decide once they could join (fished, their kind, room,
							// clear water), so ones held back can join later; river fish decide once, as they pass.
							boolean could = swimmer.shrinkingSince < 0 && fishing == circle.npc && drawn(circle, swimmer.item)
								&& fewest(shoal, circle, swimmer.item) && hasRoom(shoal, circle, swimmer.item)
								&& (!shoal.lake || inSight(shoal.river, swimmer.x, swimmer.y, circle.x, circle.y));
							if (!shoal.lake || could || swimmer.bound == circle)
							{
								swimmer.decided.add(circle);
							}
							if (swimmer.bound == circle)
							{
								swimmer.bound = null;
								if (fishing == circle.npc && drawn(circle, swimmer.item))
								{
									swimmer.circle = circle;
									swimmer.circleLane = roomiestLane(shoal, circle, swimmer.item);
								}
							}
							else if (could && random.nextInt(100) < (shoal.lake ? LAKE_JOIN_CHANCE : JOIN_CHANCE))
							{
								swimmer.circle = circle;
								swimmer.circleLane = roomiestLane(shoal, circle, swimmer.item);
								ungroup(swimmer);
								circling.merge(circle, 1, Integer::sum);
								circle.waitingSince = cycle;
								circle.nextFill = -1;
							}
						}
					}
				}
				else if (swimmer.shrinkingSince < 0 && (fishing != swimmer.circle.npc || !drawn(swimmer.circle, swimmer.item))
					&& random.nextDouble() < ticks / LEAVE_AFTER)
				{
					// A spot's own lobster goes back to wandering near it.
					if (swimmer.home != null)
					{
						swimmer.circle = null;
						swimmer.goalX = Double.NaN;
					}
					// Grown in on a ring: swims off and shrinks away.
					else if (grows(shoal, swimmer.item))
					{
						swimOff(shoal, swimmer, swimmer.circle, cycle, random);
					}
					else
					{
						leave(shoal, swimmer);
					}
				}
				// Only at my spot, a lake fish that's left its circle shrinks away after a few seconds, as no others roam.
				if (onlyAtSpot && shoal.lake)
				{
					boolean free = swimmer.circle == null && swimmer.bound == null && swimmer.shrinkingSince < 0;
					swimmer.freeSince = !free ? -1 : swimmer.freeSince < 0 ? cycle : swimmer.freeSince;
					if (free && cycle - swimmer.freeSince >= SPOT_ONLY_LAKE_LINGER)
					{
						ungroup(swimmer);
						swimmer.shrinkingSince = cycle;
					}
				}
				// On a fish surfacer, bobs wait at rest.
				boolean resting = swimmer.bobClock % (BOB_CYCLES + BOB_REST_CYCLES) >= BOB_CYCLES;
				if (!(swimmer.surfacing && resting))
				{
					swimmer.bobClock += ticks;
				}
				if (swimmer.leapingSince >= 0
					&& cycle - swimmer.leapingSince >= LEAP_RUN_TICKS + LEAP_TICKS + LEAP_SETTLE_TICKS)
				{
					swimmer.leapingSince = -1;
				}
				else if (swimmer.leapingSince < 0 && swimmer.leapsWithSchool >= 0 && cycle >= swimmer.leapsWithSchool)
				{
					// Following its school's leap, if it still may.
					swimmer.leapsWithSchool = -1;
					if (mayLeap(shoal, swimmer, cycle) && leapsClear(shoal.river, swimmer))
					{
						startLeap(swimmer, cycle);
					}
				}
				else if (swimmer.leapingSince < 0 && mayLeap(shoal, swimmer, cycle)
					&& random.nextDouble() < ticks / (LEAP_EVERY * 50) * leapRate(swimmer.item)
					&& leapsClear(shoal.river, swimmer))
				{
					startLeap(swimmer, cycle);
				}
				// A school, as a whole, now and then leaps together, its fish each a little apart; rolled once a tick by
				// whichever of its fish comes first.
				Group school = swimmer.group;
				if (school != null && school.members.size() > 1 && school.leapRolledAt != cycle)
				{
					school.leapRolledAt = cycle;
					double rate = SCHOOL_LEAP_CHANCE * leapRate(swimmer.item);
					if (random.nextDouble() < ticks / (LEAP_EVERY * 50) * rate)
					{
						for (Swimmer member : school.members)
						{
							member.leapsWithSchool = member.leapingSince >= 0 ? -1
								: cycle + random.nextInt(SCHOOL_LEAP_SPREAD + 1);
						}
					}
				}
				if (!move(shoal, swimmer, ticks, cycle))
				{
					ungroup(swimmer);
					swimmer.fish.setActive(false);
					it.remove();
					continue;
				}
				// Splashes where it leaves the water and lands, under its lowest point, moved back along its way by
				// however far past it went this step.
				int leapAge = swimmer.leapingSince < 0 ? -1 : cycle - swimmer.leapingSince;
				int left = over(leapAge, ticks, LEAP_RUN_TICKS);
				int past = Math.max(left, over(leapAge, ticks, LEAP_RUN_TICKS + LEAP_TICKS));
				if (past >= 0 && swimmer.shown)
				{
					double back = past * leapAir(swimmer.swimming) * swimmer.along - (left >= 0 ? 0 : SPLASH_AHEAD);
					double[] at = lowestPoint(swimmer.fish);
					splash(shoal, left >= 0 ? 0 : 1, at[0] - swimmer.headX * back, at[1] - swimmer.headY * back,
						(int) Math.round(swimmer.surface));
				}
			}
			probe.add(Probe.MOVING, started);
		}
		for (NPC npc : moved)
		{
			remove(npc);
			add(npc);
		}
	}

	/**
	 * Whether a fish in the air would come down on water, carrying on as it's heading for the rest of its leap.
	 */
	private static boolean landsOnWater(River river, Swimmer swimmer, int leapAge)
	{
		double rest = (LEAP_RUN_TICKS + LEAP_TICKS - leapAge) * leapAir(swimmer.swimming) * swimmer.along;
		return river.isWater(swimmer.x + swimmer.headX * rest, swimmer.y + swimmer.headY * rest);
	}

	/**
	 * Whether a leap starting now, carrying on as the fish is heading, would be over water at its top and come down at
	 * least LEAP_SHORE from the bank.
	 */
	private static boolean leapsClear(River river, Swimmer swimmer)
	{
		double air = leapAir(swimmer.swimming);
		double run = LEAP_RUN_TICKS * (swimmer.swimming + air) / 2;
		double top = run + air * LEAP_TICKS * (1 - LEAP_FALL_SHARE);
		double down = run + air * LEAP_TICKS;
		return river.isWater(swimmer.x + swimmer.headX * top, swimmer.y + swimmer.headY * top)
			&& river.clearanceAt(swimmer.x + swimmer.headX * down, swimmer.y + swimmer.headY * down) >= LEAP_SHORE;
	}

	/**
	 * Starts a fish leaping, with every tilt the leap goes through made ahead, as it goes through them too fast to
	 * wait for each.
	 */
	private void startLeap(Swimmer swimmer, int cycle)
	{
		swimmer.leapingSince = cycle;
		swimmer.leapHeight = LEAP_HEIGHT + FishRandom.SHARED.nextInt(-LEAP_HEIGHT_SPREAD, LEAP_HEIGHT_SPREAD + 1);
		swimmer.leapsWithSchool = -1;
		int steps = (int) Math.ceil(LEAP_PITCH / FishModels.PITCH_STEP);
		for (int pitch = -steps; pitch <= steps; pitch++)
		{
			models.queue(swimmer.item, size(swimmer.item, swimmer.steps), pitch, 0, false);
		}
	}

	/**
	 * A leaping fish's depth under the surface (less than 0 over it) so many client ticks into its leap, given how
	 * deep it swims: curving up to the surface faster and faster; up and back down in the air; then carried on down
	 * past where it swims by the speed it fell in at, and back, easing to a stop.
	 */
	private static double leapDepth(int age, double under, double height)
	{
		if (age < LEAP_RUN_TICKS)
		{
			double u = age / (double) LEAP_RUN_TICKS;
			return under * (1 - u * u);
		}
		age -= LEAP_RUN_TICKS;
		if (age < LEAP_TICKS)
		{
			// Up slowing to the top, then down faster and faster.
			double fall = LEAP_TICKS * LEAP_FALL_SHARE;
			double rise = LEAP_TICKS - fall;
			if (age < rise)
			{
				double u = 1 - age / rise;
				return -height * (1 - Math.pow(u, LEAP_RISE_POWER));
			}
			return -height * (1 - Math.pow((age - rise) / fall, LEAP_FALL_POWER));
		}
		double s = Math.min(1, (age - LEAP_TICKS) / (double) LEAP_SETTLE_TICKS);
		// Down to where it swims, easing in, plus a bowl (deepest a third of the way through) starting it down at
		// LEAP_LANDING of the speed it fell in at (both per settle).
		double fellIn = height * LEAP_FALL_POWER / (LEAP_TICKS * LEAP_FALL_SHARE) * LEAP_SETTLE_TICKS;
		double bowl = Math.max(0, LEAP_LANDING * fellIn - 2 * under);
		return under * (1 - (1 - s) * (1 - s)) + bowl * s * (1 - s) * (1 - s);
	}

	/**
	 * Where an object's model's lowest point is, in the scene (local units): turned as the object is.
	 */
	private static double[] lowestPoint(RuneLiteObject object)
	{
		Model model = object.getModel();
		double[] at = {object.getX(), object.getY()};
		if (model == null)
		{
			return at;
		}
		float[] xs = model.getVerticesX();
		float[] ys = model.getVerticesY();
		float[] zs = model.getVerticesZ();
		int lowest = 0;
		for (int v = 1; v < model.getVerticesCount(); v++)
		{
			// Heights grow downwards.
			lowest = ys[v] > ys[lowest] ? v : lowest;
		}
		int turn = object.getOrientation() & 2047;
		double sin = Perspective.SINE[turn] / 65536.0;
		double cos = Perspective.COSINE[turn] / 65536.0;
		at[0] += xs[lowest] * cos + zs[lowest] * sin;
		at[1] += zs[lowest] * cos - xs[lowest] * sin;
		return at;
	}

	/**
	 * A leaping fish's speed in the air (local units a client tick), from its own: LEAP_SPEED times it, but going at
	 * least LEAP_LEAST_REACH and at most LEAP_MOST_REACH over the time in the air.
	 */
	private static double leapAir(double own)
	{
		return Math.min(LEAP_MOST_REACH, Math.max(LEAP_SPEED * own * LEAP_TICKS, LEAP_LEAST_REACH)) / LEAP_TICKS;
	}

	/**
	 * A leaping fish's speed (local units a client tick) so many client ticks into its leap, from its own: speeding
	 * up to its speed in the air in the run-up, at it in the air, then easing back down.
	 */
	private static double leapSpeed(double own, int age)
	{
		double air = leapAir(own);
		if (age < LEAP_RUN_TICKS)
		{
			return own + (air - own) * age / LEAP_RUN_TICKS;
		}
		age -= LEAP_RUN_TICKS + LEAP_TICKS;
		double settled = age < 0 ? 0 : Math.min(1, age / (double) LEAP_SETTLE_TICKS);
		// Carried on at speed a while, then slowing fast at first, as the water drags, and gently into its own speed.
		double s = Math.max(0, (settled - LEAP_CARRY) / (1 - LEAP_CARRY));
		return own + (air - own) * (1 - s) * (1 - s);
	}

	/**
	 * How many client ticks past so many into its leap a fish is, if it got there in this step of so many; else -1.
	 */
	private static int over(int age, int ticks, int at)
	{
		return age >= at && age - ticks < at ? age - at : -1;
	}

	/**
	 * Shows a splash on the water, leaving (0) or landing (1), at a place (local units) and height.
	 */
	private void splash(Shoal shoal, int kind, double x, double y, int height)
	{
		RuneLiteObject splash = splash(kind, SPLASH_SIZE[kind], shoal.worldView, shoal.plane, x, y, height);
		if (splash != null)
		{
			shoal.splashes.add(splash);
		}
	}

	/**
	 * Shows a splash on the water, leaving (0) or landing (1), at a size (128 full), place (local units in a world
	 * view) and height, or none if its model is missing. Played once, then gone.
	 */
	private RuneLiteObject splash(int kind, int size, int worldView, int plane, double x, double y, int height)
	{
		int hd = seeThrough ? 1 : 0;
		int hue = SPLASH_HUE[hd];
		int madeFrom = Objects.hash(SPLASH_MODEL[kind], hue, SPLASH_SATURATION[hd], SPLASH_LIGHTER[hd]);
		if (splashModels[kind] == null || splashMadeFrom[kind] != madeFrom)
		{
			splashMadeFrom[kind] = madeFrom;
			ModelData data = client.loadModelData(SPLASH_MODEL[kind]);
			if (data == null)
			{
				return null;
			}
			data = data.cloneVertices().cloneColors();
			short[] colours = data.getFaceColors();
			if (hue >= 0)
			{
				for (int f = 0; f < colours.length; f++)
				{
					int light = Math.min(127, (colours[f] & 127) + SPLASH_LIGHTER[hd]);
					colours[f] = (short) (hue << 10 | SPLASH_SATURATION[hd] << 7 | light);
				}
			}
			splashModels[kind] = lightSplash(data);
		}
		return playSplash(splashModels[kind], SPLASH_ANIMATION[kind], size, 0, worldView, plane, x, y, height);
	}

	/**
	 * Lights a splash model as if every face pointed straight up, so each face keeps the lightness of its colour.
	 */
	static Model lightSplash(ModelData data)
	{
		// One even light that keeps each face's lightness as it is (the huge contrast leaves no light from the side),
		// so brightness is the recolour's.
		Model lit = data.light(128, 100000, 0, -66, 0);
		// 117 HD lights from the normals itself, so those point up too.
		int[] normalsX = lit.getVertexNormalsX();
		int[] normalsY = lit.getVertexNormalsY();
		int[] normalsZ = lit.getVertexNormalsZ();
		if (normalsX != null && normalsY != null && normalsZ != null)
		{
			Arrays.fill(normalsX, 0);
			Arrays.fill(normalsY, -256);
			Arrays.fill(normalsZ, 0);
		}
		// Flat-shaded faces (third colour -1) get their normal from their own slope in 117 HD, so they're made
		// smooth-shaded with the same colour at each corner, which looks the same otherwise.
		int[] colours1 = lit.getFaceColors1();
		int[] colours2 = lit.getFaceColors2();
		int[] colours3 = lit.getFaceColors3();
		for (int f = 0; f < colours3.length; f++)
		{
			if (colours3[f] == -1)
			{
				colours2[f] = colours1[f];
				colours3[f] = colours1[f];
			}
		}
		return lit;
	}

	/**
	 * Plays a splash model's animation once at a size (128 full), place (local units in a world view) and height,
	 * then takes it away. Each posed frame is faded by fade (0 as posed to 255 clear) on top of the animation's own
	 * fading, so faces it fades out still go only when it says.
	 */
	RuneLiteObject playSplash(Model model, int animation, int size, int fade, int worldView, int plane, double x,
		double y, int height)
	{
		RuneLiteObject splash = client.createRuneLiteObject();
		splash.setModel(model);
		// Sized after each frame is posed, as the game sizes spot animations: sizing the model first leaves the
		// animation's moves full size, which spreads and shifts the splash.
		AnimationController played = new AnimationController(client, animation)
		{
			@Override
			public Model animate(Model model, AnimationController pose)
			{
				Model posed = super.animate(model, pose);
				if (posed == model)
				{
					return posed;
				}
				posed = posed.scale(size, size, size);
				// Only a posed copy's own transparencies, never the model's shared ones.
				byte[] alphas = posed.getFaceTransparencies();
				if (fade > 0 && alphas != null && alphas != model.getFaceTransparencies())
				{
					for (int f = 0; f < alphas.length; f++)
					{
						int own = alphas[f] & 255;
						alphas[f] = (byte) (own + (255 - own) * fade / 255);
					}
				}
				return posed;
			}
		};
		played.setOnFinished(done -> splash.setActive(false));
		splash.setAnimationController(played);
		splash.setLocation(new LocalPoint((int) x, (int) y, worldView), plane);
		splash.setZ(height);
		splash.setActive(true);
		return splash;
	}

	/**
	 * Whether the water is see-through (117 HD).
	 */
	boolean seeThrough()
	{
		return seeThrough;
	}

	/**
	 * Whether a river fish would still be in sight, and short of where fish shrink away at the stretch's end, after a
	 * whole leap's way at its leaping speed, so it doesn't fade or shrink mid-leap.
	 */
	private static boolean leapStaysShown(Shoal shoal, Swimmer swimmer)
	{
		double after = swimmer.s
			+ (LEAP_RUN_TICKS + LEAP_TICKS + LEAP_SETTLE_TICKS) * leapAir(swimmer.swimming);
		return after < shrinksFrom(shoal, swimmer) && Math.abs(after - shoal.playerAt) <= FISH_RANGE * 128.0;
	}

	/**
	 * How far along a river a fish starts shrinking away, near the window's downstream end: in time to be gone there.
	 */
	private static double shrinksFrom(Shoal shoal, Swimmer swimmer)
	{
		return shoal.windowTo - swimmer.swimming * GROW_CYCLES;
	}

	/**
	 * How often a kind leaps, against LEAP_EVERY: leaping trout and salmon fully, ordinary trout and salmon now and then
	 * (LURE_LEAP_SHARE), others never.
	 */
	private static double leapRate(int item)
	{
		return item == ItemID.BRUT_SPAWNING_TROUT || item == ItemID.BRUT_SPAWNING_SALMON ? 1
			: item == ItemID.RAW_TROUT || item == ItemID.RAW_SALMON ? LURE_LEAP_SHARE : 0;
	}

	/**
	 * Whether a fish may start a leap: a trout or salmon (sturgeon are too long to look right leaping) at full
	 * size and fully in sight (not growing or shrinking in or out) on its way (not circling or heading for a circle),
	 * not climbing, on a fish surfacer, (on a lake) slowing down for or in a pause, or newly made.
	 */
	private static boolean mayLeap(Shoal shoal, Swimmer swimmer, int cycle)
	{
		return leapRate(swimmer.item) > 0 && swimmer.circle == null && swimmer.bound == null
			&& swimmer.growingSince < 0 && swimmer.shrinkingSince < 0 && swimmer.inSight >= 1
			&& swimmer.step == swimmer.steps && (shoal.lake || leapStaysShown(shoal, swimmer))
			&& !swimmer.surfacing && swimmer.slope <= 1 && swimmer.setOffAt < 0
			&& cycle >= swimmer.leapsFrom;
	}

	/**
	 * Notes the menu option chosen on a river spot (read only).
	 */
	void chose(NPC spot, String option)
	{
		if (spot != null && spotKind(spot.getId()) != null)
		{
			// Plain text, lower case; the small net is "Net".
			String picked = option == null ? null : Text.removeTags(option).toLowerCase().replace("small net", "net");
			int[] fish = picked == null ? null : ShoreFish.options(spot.getId(), OPTION_FISH).get(picked);
			// Barbarian fishing: every fish there.
			if ("use-rod".equals(picked))
			{
				chosenSpot = spot;
				chosenFish = null;
				chosenRod = true;
				return;
			}
			// Other options (Examine) leave the choice as it was, so they don't widen what a fished ring draws.
			if (fish == null)
			{
				return;
			}
			chosenSpot = spot;
			chosenFish = fish;
			chosenRod = ROD_OPTIONS.contains(picked);
			if ("lure".equals(picked))
			{
				ItemContainer inventory = client.getItemContainer(InventoryID.INV);
				if (inventory != null && inventory.contains(ItemID.HUNTING_STRIPY_BIRD_FEATHER))
				{
					chosenFish = STRIPY_FISH;
				}
			}
		}
	}

	/**
	 * Whether a kind is drawn to a circle, given the option chosen there.
	 */
	private boolean drawn(Circle circle, int item)
	{
		// Shore spots only draw their own fish.
		int[][] shore = ShoreFish.SPOTS.get(circle.npc.getId());
		if (shore != null && (!has(shore[0], item) || !shoreShown(item)))
		{
			return false;
		}
		if (circle.npc != chosenSpot || chosenFish == null)
		{
			return item != RAINBOW;
		}
		return has(chosenFish, item);
	}

	/**
	 * Removes a fish of the caught kind from the circle being fished, picked from its Fishing XP.
	 */
	void caught(int xp)
	{
		Player player = client.getLocalPlayer();
		Actor fishing = player == null ? null : player.getInteracting();
		log.debug("River catch: {} xp, fishing {}", xp, fishing == null ? null : fishing.getName());
		if (fishing == null)
		{
			return;
		}
		// Prefer one already in its lane; otherwise mark one still coming in. Only the option's fish can be the
		// catch (shore fish share XP across options).
		for (Shoal shoal : shoals)
		{
			Integer item = caughtKind(xp, fishing == chosenSpot && chosenFish != null ? chosenFish : shoal.kinds);
			if (item == null)
			{
				continue;
			}
			List<Swimmer> inLane = new ArrayList<>();
			List<Swimmer> comingIn = new ArrayList<>();
			for (Swimmer swimmer : shoal.fish)
			{
				if (swimmer.circle != null && swimmer.circle.npc == fishing && swimmer.item == item && !swimmer.caught
					&& swimmer.shrinkingSince < 0)
				{
					(inLane(swimmer) ? inLane : comingIn).add(swimmer);
				}
			}
			List<Swimmer> from = inLane.isEmpty() ? comingIn : inLane;
			log.debug("River catch: {} in their lane, {} coming in", inLane.size(), comingIn.size());
			if (!from.isEmpty())
			{
				from.get(FishRandom.SHARED.nextInt(from.size())).caught = true;
				return;
			}
		}
	}

	/**
	 * A kind's Fishing XP per catch (river and lake kinds here, shore ones in ShoreFish).
	 */
	private static int catchXp(int item)
	{
		return CATCH_XP.getOrDefault(item, ShoreFish.CATCH_XP.getOrDefault(item, 0));
	}

	/**
	 * The kind of river, lake or shore a spot is on (a key of KIND_FISH), or null if it's no river, lake or shore
	 * spot.
	 */
	private static String spotKind(int npc)
	{
		return ShoreFish.SPOTS.containsKey(npc) ? "sea" : SPOT_KINDS.get(npc);
	}

	/**
	 * The kind among these a catch of so much Fishing XP was, or null.
	 */
	private static Integer caughtKind(int xp, int[] kinds)
	{
		Integer item = null;
		for (int kind : kinds)
		{
			int kindXp = catchXp(kind);
			if (Math.abs(xp - kindXp) <= kindXp * CATCH_XP_SPREAD
				&& (item == null || Math.abs(xp - kindXp) < Math.abs(xp - catchXp(item))))
			{
				item = kind;
			}
		}
		return item;
	}

	/**
	 * Whether a circling fish has reached its lane.
	 */
	private static boolean inLane(Swimmer swimmer)
	{
		return offLane(swimmer) <= LANE_ARRIVED;
	}

	/**
	 * Whether a circling fish flocks round its ring, rather than keeping to its lane.
	 */
	private static boolean flocks(Swimmer swimmer)
	{
		return RING_FLOCK && swimmer.circle.rod && swimmer.tune.flock;
	}

	/**
	 * How far a circling fish is from its lane; flocking, from the band about it.
	 */
	private static double offLane(Swimmer swimmer)
	{
		Circle circle = swimmer.circle;
		double off = Math.abs(hypot(swimmer.x - circle.x, swimmer.y - circle.y) - circle.lanes[swimmer.circleLane]);
		return flocks(swimmer) ? Math.max(0, off - RING_BAND) : off;
	}

	/**
	 * Client ticks until the next body, at random around BODY_EVERY.
	 */
	private static int bodyGap(FishRandom random)
	{
		return BODY_TEST ? BODY_TEST_GAP : (int) Math.min(Integer.MAX_VALUE / 2, -BODY_EVERY * Math.log(1 - random.nextDouble()));
	}

	/**
	 * Starts a body drifting down now and then, and moves it.
	 */
	private void drift(Shoal shoal, int ticks, int cycle, FishRandom random)
	{
		if (BODY_TEST)
		{
			shoal.nextBody = Math.min(shoal.nextBody, cycle + BODY_TEST_GAP);
		}
		Model model = (shoal.bodies.isEmpty() || BODY_TEST) && !shoal.leaving && cycle >= shoal.nextBody ? bodyModel(1)
			: null;
		if (model != null)
		{
			RuneLiteObject object = client.createRuneLiteObject();
			object.setModel(model);
			shoal.bodies.add(new Body(object, shoal.windowFrom, cycle, random));
			shoal.nextBody = cycle + bodyGap(random);
		}
		for (Iterator<Body> each = shoal.bodies.iterator(); each.hasNext(); )
		{
			Body body = each.next();
			if (!moveBody(shoal, body, ticks, cycle))
			{
				body.object.setActive(false);
				each.remove();
				shoal.nextBody = cycle + bodyGap(random);
			}
		}
	}

	/**
	 * Moves a body: growing in at the start, shrinking away at the end. Returns false once it has gone.
	 */
	private boolean moveBody(Shoal shoal, Body body, int ticks, int cycle)
	{
		double speed = TRAVEL_SPEED * BODY_SPEED;
		// Its place on the path, and how narrow the river is there: 0 wide, 1 narrow.
		shoal.river.at(body.s, point);
		double narrow = Math.max(0, Math.min(1, (BODY_WIDE - 2 * point[4]) / (BODY_WIDE - BODY_NARROW)));
		body.narrow = narrow;
		body.s += speed * (1 + BODY_NARROW_SPEED * narrow) * ticks;
		// Spins freely unless at least half narrow; then lines up with the river, whichever end is already more
		// downstream first (the turn wrapped to half a circle), easing in from nothing there to fully at 1.
		double align = Math.max(0, (narrow - BODY_LINE_UP) / (1 - BODY_LINE_UP));
		double off = -Math.atan2(point[3], point[2]) * 1024 / Math.PI - 512 + BODY_FEET - body.facing;
		off -= 1024 * Math.round(off / 1024);
		body.facing += (body.turn * (1 - align) + off * BODY_ALIGN * align) * ticks;
		if (body.shrinkingSince < 0 && (shoal.leaving || body.s >= shoal.windowTo - speed * GROW_CYCLES
			|| body.s < shoal.windowFrom - WINDOW_SLACK))
		{
			body.shrinkingSince = cycle;
		}
		int step = growStep(body.growingSince, body.shrinkingSince, cycle, GROW_STEPS);
		if (step == 0)
		{
			return false;
		}
		if (step != body.step)
		{
			Model model = bodyModel(step);
			if (model != null)
			{
				body.object.setModel(model);
				body.step = step;
			}
		}
		double offset = body.across * point[4];
		double toX = point[0] - point[3] * offset;
		double toY = point[1] + point[2] * offset;
		if (Double.isNaN(body.x))
		{
			body.x = toX;
			body.y = toY;
		}
		else
		{
			double ease = 1 - Math.pow(1 - BODY_EASE, ticks);
			body.x += (toX - body.x) * ease;
			body.y += (toY - body.y) * ease;
		}
		int x = (int) Math.round(body.x);
		int y = (int) Math.round(body.y);
		body.object.setLocation(new LocalPoint(x, y, shoal.worldView), shoal.plane);
		// Down on fish divers like fish not swimming deep, under logs across the water.
		double depth = shoal.river.marked(shoal.river.dive, body.x, body.y) ? DIVE_DEPTH : 0;
		body.depth += (depth - body.depth) * Math.min(1, DIVE_EASE * ticks);
		int bob = BODY_BOB * Perspective.SINE[(cycle + body.bobPhase) % BODY_BOB_CYCLES * 2048 / BODY_BOB_CYCLES] >> 16;
		body.object.setZ(waterHeight(x, y, shoal.plane) + BODY_SINK + (int) Math.round(body.depth) + bob);
		body.object.setOrientation((int) Math.round(body.facing) & 2047);
		if (!body.object.isActive())
		{
			body.object.setActive(true);
		}
		return true;
	}

	/**
	 * A fish or body's grow step: growing in since a client tick, or shrinking away since another (0 once gone), else
	 * full size.
	 */
	private static int growStep(int growingSince, int shrinkingSince, int cycle, int steps)
	{
		if (shrinkingSince >= 0)
		{
			// Full size until it starts (one swimming off shrinks a little later).
			double through = Math.max(0, (cycle - shrinkingSince) / (double) GROW_CYCLES);
			return through >= 1 ? 0 : Math.max(1, (int) Math.ceil(steps * (1 - through)));
		}
		if (growingSince >= 0)
		{
			double through = (cycle - growingSince) / (double) GROW_CYCLES;
			return Math.max(1, Math.min(steps, (int) Math.ceil(steps * through)));
		}
		return steps;
	}

	/**
	 * The body model at a grow step, lit as its object is.
	 */
	private Model bodyModel(int step)
	{
		if (bodyModels[step] == null)
		{
			ModelData data = client.loadModelData(BODY_MODEL);
			if (data == null)
			{
				return null;
			}
			int scale = 128 * step / GROW_STEPS;
			bodyModels[step] = data.shallowCopy().cloneVertices().scale(scale, scale, scale)
				.light(ModelData.DEFAULT_AMBIENT + 15, ModelData.DEFAULT_CONTRAST + 625, ModelData.DEFAULT_X,
					ModelData.DEFAULT_Y, ModelData.DEFAULT_Z);
		}
		return bodyModels[step];
	}

	/**
	 * Keeps the fished circle supplied: grows fish in on shore rings (growRing), and, as a failsafe elsewhere, sends a
	 * filler fish from upstream once it's waited too long for a passing one.
	 */
	private void refill(Shoal shoal, Actor fishing, int cycle, FishRandom random)
	{
		for (Circle circle : shoal.circles.values())
		{
			if (fishing != circle.npc)
			{
				continue;
			}
			// Fished again after a break, or full: start waiting afresh. Rings that grow their own fish only fill.
			boolean back = cycle - circle.fishedAt > REFILL_BREAK;
			if (back)
			{
				circle.nextOf.clear();
			}
			growRing(shoal, circle, cycle, random);
			boolean full = circling.getOrDefault(circle, 0) >= CIRCLE_MOST;
			circle.fishedAt = cycle;
			if (shoal.ringsGrow)
			{
				continue;
			}
			if (back || full)
			{
				circle.waitingSince = -1;
				circle.nextFill = -1;
			}
			if (full)
			{
				continue;
			}
			if (circle.waitingSince < 0)
			{
				circle.waitingSince = cycle;
			}
			int after = onlyAtSpot ? 0 : REFILL_AFTER;
			if (cycle - circle.waitingSince < after || cycle < circle.nextFill)
			{
				continue;
			}
			circle.nextFill = cycle + (onlyAtSpot ? random.nextInt(SPOT_ONLY_GAP_LEAST, SPOT_ONLY_GAP_MOST + 1)
				: random.nextInt(REFILL_GAP_LEAST, REFILL_GAP_MOST + 1));
			// Any kind it draws.
			List<Integer> wanted = new ArrayList<>();
			for (int kind : shoal.kinds)
			{
				if (!ringOnly(shoal, kind) && drawn(circle, kind) && fewest(shoal, circle, kind)
					&& hasRoom(shoal, circle, kind))
				{
					wanted.add(kind);
				}
			}
			if (wanted.isEmpty())
			{
				continue;
			}
			int item = wanted.get(random.nextInt(wanted.size()));
			// New fish even on a full lake; trimLake() evens the count out later.
			double s = shoal.lake ? 0 : Math.max(0, circle.along - REFILL_BEHIND);
			double[] place = !shoal.lake ? null : onlyAtSpot ? nearestSpawn(shoal, circle.x, circle.y) : emptiestSpawn(shoal);
			Swimmer swimmer = spawn(shoal, s, place, true, cycle, random, item, null, 0);
			if (swimmer != null)
			{
				swimmer.bound = circle;
				circling.merge(circle, 1, Integer::sum);
			}
		}
	}

	/**
	 * Grows fish in on a fished shore ring, each kind to its target on its own timer: every kind on rings that grow
	 * their own, and shrimps, anchovies and lobsters on any shore; streaming kinds all come at once from one way.
	 */
	private void growRing(Shoal shoal, Circle circle, int cycle, FishRandom random)
	{
		if (!ShoreFish.SPOTS.containsKey(circle.npc.getId()))
		{
			return;
		}
		Map<Integer, Integer> targets = ShoreFish.ringTargets(circle.npc.getId(), item -> drawn(circle, item));
		Map<Integer, Integer> there = null;
		for (Map.Entry<Integer, Integer> target : targets.entrySet())
		{
			int item = target.getKey();
			if (!shoal.ringsGrow && !ringOnly(shoal, item))
			{
				continue;
			}
			Integer next = circle.nextOf.get(item);
			if (next == null || cycle >= next)
			{
				circle.nextOf.put(item, cycle + (next == null ? random.nextInt(ShoreFish.ringGap(item, random) + 1)
					: ShoreFish.ringGap(item, random)));
			}
			if (ShoreFish.streamsIn(item) && (next == null || cycle < circle.krillUntil))
			{
				// One way for the whole ring, on the open water side (away from the spot), kept for the stream.
				if (next == null && cycle >= circle.krillUntil)
				{
					LocalPoint spot = tileOf(circle.npc);
					double ax = spot == null ? 0 : circle.x - spot.getX();
					double ay = spot == null ? 0 : circle.y - spot.getY();
					circle.krillWay = hypot(ax, ay) > 1
						? Math.atan2(ay, ax) + random.nextDouble(-Math.PI / 3, Math.PI / 3) : random.nextDouble(2 * Math.PI);
					circle.krillUntil = cycle + ShoreFish.KRILL_STREAM;
				}
				// Evenly over the stream: the ones still missing, shared over the client ticks left (a share of one as a
				// chance, so they don't come one a tick at least).
				there = there != null ? there : ringCounts(shoal, circle);
				int missing = target.getValue() - there.getOrDefault(item, 0);
				double share = Math.max(0, missing) / (double) Math.max(1, circle.krillUntil - cycle);
				int now = (int) share + (random.nextDouble() < share - (int) share ? 1 : 0);
				for (int n = 0; n < now; n++)
				{
					double spread = Math.toRadians(ShoreFish.KRILL_COME_SPREAD);
					growIn(shoal, circle, item, roomiestLane(shoal, circle, item),
						circle.krillWay + (spread > 0 ? random.nextDouble(-spread, spread) : 0), cycle, random);
				}
				there = null;
				continue;
			}
			there = there != null ? there : ringCounts(shoal, circle);
			// Spot lobsters nearby still to join count as there.
			int coming = ShoreFish.isLobster(item) ? homeLobstersNear(shoal, circle) : 0;
			if (next == null || cycle < next || there.getOrDefault(item, 0) + coming >= target.getValue()
				|| !ShoreFish.streamsIn(item) && !hasRoom(shoal, circle, item))
			{
				continue;
			}
			int lane = roomiestLane(shoal, circle, item);
			double angle = ShoreFish.isKrill(item) ? random.nextDouble(2 * Math.PI) : widestGap(shoal, circle, lane, random);
			growIn(shoal, circle, item, lane, angle, cycle, random);
		}
	}

	/**
	 * A fish growing in a little outside a ring, about an angle round it (from its middle), then swimming in to its
	 * lane; none this time if no water was found there or its model isn't made yet.
	 */
	private void growIn(Shoal shoal, Circle circle, int item, int lane, double angle, int cycle,
		FishRandom random)
	{
		double[] outside = comeInPlace(shoal, circle, angle, random);
		Swimmer grown = outside == null ? null : spawn(shoal, 0, outside, true, cycle, random, item, null, 0);
		if (grown == null)
		{
			return;
		}
		grown.circle = circle;
		grown.circleLane = lane;
		grown.ringWay = ShoreFish.isKrill(item) && random.nextDouble() < ShoreFish.KRILL_BACKWARDS ? -1 : 1;
		grown.facing = Math.atan2(circle.y - outside[1], circle.x - outside[0]);
		circling.merge(circle, ShoreFish.isKrill(item) ? 0 : 1, Integer::sum);
	}

	/**
	 * A place up to RING_COME_IN tiles outside a ring's outer lane, on the open water side of its spot (in front of
	 * the spot, the way the ring is set out from it, away from the bank): first about an angle round it, clear of the
	 * banks; failing that, anywhere on that side on water (tight places). Null if none was found.
	 */
	private static double[] comeInPlace(Shoal shoal, Circle circle, double angle, FishRandom random)
	{
		// The way out from the spot to the ring's middle (none if the ring's on the spot).
		LocalPoint spot = tileOf(circle.npc);
		double ax = spot == null ? 0 : circle.x - spot.getX();
		double ay = spot == null ? 0 : circle.y - spot.getY();
		double out = hypot(ax, ay);
		double away = Math.atan2(ay, ax);
		double outer = circle.lanes[circle.lanes.length - 1];
		for (int tries = 0; tries < 2 * RING_COME_IN_TRIES; tries++)
		{
			boolean near = tries < RING_COME_IN_TRIES;
			double from = outer + random.nextDouble(0.3, 1) * RING_COME_IN * 128;
			double a = near ? angle + random.nextDouble(-0.4, 0.4)
				: out > 1 ? away + random.nextDouble(-Math.PI / 2, Math.PI / 2) : random.nextDouble(2 * Math.PI);
			double x = circle.x + from * Math.cos(a);
			double y = circle.y + from * Math.sin(a);
			boolean front = out <= 1 || (x - spot.getX()) * ax + (y - spot.getY()) * ay >= 0;
			if (front && (near ? shoal.river.clearanceAt(x, y) >= BANK_GAP : shoal.river.isWater(x, y)))
			{
				return new double[]{x, y};
			}
		}
		return null;
	}

	/**
	 * A fish grown in on a ring leaves it as it came: off its ring, swimming quickly out to a place just outside it
	 * (away from its middle), shrinking away on the way, SWIM_OFF_SHRINK client ticks after setting off; never one of
	 * the shore's own fish. Where no water was found, it shrinks away where it is.
	 */
	private static void swimOff(Shoal shoal, Swimmer swimmer, Circle circle, int cycle, FishRandom random)
	{
		double angle = Math.atan2(swimmer.y - circle.y, swimmer.x - circle.x);
		// Lobsters head out to sea: away from the spot, within 60 degrees.
		LocalPoint spot = tileOf(circle.npc);
		if (ShoreFish.isLobster(swimmer.item) && spot != null
			&& hypot(circle.x - spot.getX(), circle.y - spot.getY()) > 1)
		{
			angle = Math.atan2(circle.y - spot.getY(), circle.x - spot.getX()) + random.nextDouble(-Math.PI / 3, Math.PI / 3);
		}
		double[] to = comeInPlace(shoal, circle, angle, random);
		swimmer.shrinkingSince = cycle + (to == null ? 0
			: ShoreFish.isLobster(swimmer.item) ? LOBSTER_SWIM_OFF_SHRINK : SWIM_OFF_SHRINK);
		if (to != null)
		{
			swimmer.circle = null;
			swimmer.goalX = to[0];
			swimmer.goalY = to[1];
			swimmer.burstUntil = cycle + BURST_CYCLES;
		}
	}

	/**
	 * Whether a fish is a lake's or shore's own: not shrinking away, nor grown in on a ring.
	 */
	private static boolean ownFish(Shoal shoal, Swimmer swimmer)
	{
		return swimmer.shrinkingSince < 0 && swimmer.home == null && !(swimmer.circle != null && grows(shoal, swimmer.item));
	}

	/**
	 * Whether a kind grows in on a shore's rings rather than joining them: every kind on one baked "rings grow",
	 * shrimps, anchovies and lobsters everywhere (lobsters not on one baked "lobsters roam").
	 */
	private static boolean grows(Shoal shoal, int item)
	{
		return shoal.ringsGrow || ringOnly(shoal, item);
	}

	/**
	 * Whether a kind never roams a shore, only growing in on its rings (ShoreFish.RING_ONLY, but lobsters roam a shore
	 * baked "lobsters roam").
	 */
	private static boolean ringOnly(Shoal shoal, int item)
	{
		return ShoreFish.RING_ONLY.contains(item) && !(shoal.lobstersRoam && ShoreFish.isLobster(item));
	}

	/**
	 * The angle round a ring (from its middle) halfway along the widest gap between the fish in a lane, shrimps and
	 * anchovies aside; at random if the lane is empty.
	 */
	private static double widestGap(Shoal shoal, Circle circle, int lane, FishRandom random)
	{
		List<Double> angles = new ArrayList<>();
		for (Swimmer swimmer : shoal.fish)
		{
			if (swimmer.circle == circle && swimmer.circleLane == lane && swimmer.shrinkingSince < 0
				&& !ShoreFish.isKrill(swimmer.item))
			{
				angles.add(Math.atan2(swimmer.y - circle.y, swimmer.x - circle.x));
			}
		}
		if (angles.isEmpty())
		{
			return random.nextDouble(2 * Math.PI);
		}
		Collections.sort(angles);
		double best = angles.get(0);
		double widest = -1;
		for (int k = 0; k < angles.size(); k++)
		{
			double from = angles.get(k);
			double to = k + 1 < angles.size() ? angles.get(k + 1) : angles.get(0) + 2 * Math.PI;
			if (to - from > widest)
			{
				widest = to - from;
				best = from + widest / 2;
			}
		}
		return best;
	}

	/**
	 * Whether a lane fish of a kind has room in a circle: fewer than CIRCLE_MOST there, keeping SWORDFISH_ROOM places
	 * free for swordfish (always on the outer lane) where the circle draws them, less those there already.
	 */
	private boolean hasRoom(Shoal shoal, Circle circle, int item)
	{
		int keep = item != ItemID.RAW_SWORDFISH && drawn(circle, ItemID.RAW_SWORDFISH)
			? Math.max(0, ShoreFish.SWORDFISH_ROOM - ringCounts(shoal, circle).getOrDefault(ItemID.RAW_SWORDFISH, 0)) : 0;
		return circling.getOrDefault(circle, 0) + keep < CIRCLE_MOST;
	}

	/**
	 * How many of each kind are in, or on their way to, a ring.
	 */
	private static Map<Integer, Integer> ringCounts(Shoal shoal, Circle circle)
	{
		Map<Integer, Integer> counts = new HashMap<>();
		for (Swimmer swimmer : shoal.fish)
		{
			if ((swimmer.circle == circle || swimmer.bound == circle) && swimmer.shrinkingSince < 0)
			{
				counts.merge(swimmer.item, 1, Integer::sum);
			}
		}
		return counts;
	}

	/**
	 * Lets a few free fish of a lake over its count shrink away: each of the kind most over its share (from the share
	 * spinners), the one furthest from the player. Fish in or bound for a circle stay.
	 */
	private void trimLake(Shoal shoal, int cycle)
	{
		Player player = client.getLocalPlayer();
		LocalPoint me = player == null ? null : player.getLocalLocation();
		int all = 0;
		Map<Integer, Integer> free = new HashMap<>();
		Map<Integer, Integer> live = new HashMap<>();
		for (Swimmer swimmer : shoal.fish)
		{
			if (!ownFish(shoal, swimmer))
			{
				continue;
			}
			all++;
			live.merge(swimmer.item, 1, Integer::sum);
			if (swimmer.circle == null && swimmer.bound == null)
			{
				free.merge(swimmer.item, 1, Integer::sum);
			}
		}
		int excess = Math.min(LAKE_TRIM_MOST, all - shoal.travelling);
		if (excess <= 0)
		{
			return;
		}
		// Shores: each kind's share of the expected mix.
		Map<Integer, Integer> wants = shoal.shore ? shoreWants(shoal) : Map.of();
		int wanted = wants.values().stream().mapToInt(Integer::intValue).sum();
		boolean rainbows = has(shoal.kinds, RAINBOW);
		int weights = 0;
		int others = 0;
		boolean sturgeon = has(shoal.kinds, STURGEON);
		for (int kind : shoal.kinds)
		{
			weights += kind == STURGEON ? 0 : weight(kind);
			others += kind == RAINBOW || kind == STURGEON ? 0 : 1;
		}
		double rest = 1 - (rainbows ? RAINBOW_SHARE : 0) - (sturgeon ? LAKE_STURGEON_SHARE : 0);
		for (int n = 0; n < excess; n++)
		{
			int worst = -1;
			double most = Double.NEGATIVE_INFINITY;
			for (int kind : shoal.kinds)
			{
				int count = free.getOrDefault(kind, 0);
				// Never below a kind's least on a shore.
				if (count == 0 || shoal.shore && live.getOrDefault(kind, 0) <= ShoreFish.least(kind))
				{
					continue;
				}
				double share = shoal.shore
					? wants.getOrDefault(kind, 0) / (double) Math.max(1, wanted)
					: kind == RAINBOW ? RAINBOW_SHARE
					: kind == STURGEON ? LAKE_STURGEON_SHARE
					: rest * (weights > 0 ? weight(kind) / (double) weights : 1.0 / Math.max(1, others));
				double over = count - share * all;
				if (over > most)
				{
					most = over;
					worst = kind;
				}
			}
			int kind = worst;
			Swimmer furthest = furthestFree(shoal, me, item -> item == kind);
			if (furthest == null)
			{
				return;
			}
			ungroup(furthest);
			furthest.shrinkingSince = cycle;
			free.merge(worst, -1, Integer::sum);
			all--;
		}
	}

	/**
	 * The free fish (not shrinking, nor in or bound for a circle) of the kinds wanted furthest from the player, or null.
	 */
	private static Swimmer furthestFree(Shoal shoal, LocalPoint me, IntPredicate wanted)
	{
		Swimmer furthest = null;
		double furthestApart = -1;
		for (Swimmer swimmer : shoal.fish)
		{
			if (!wanted.test(swimmer.item) || swimmer.circle != null || swimmer.bound != null || swimmer.home != null
				|| swimmer.shrinkingSince >= 0)
			{
				continue;
			}
			double apart = me == null ? 0 : hypot(swimmer.x - me.getX(), swimmer.y - me.getY());
			if (apart > furthestApart)
			{
				furthestApart = apart;
				furthest = swimmer;
			}
		}
		return furthest;
	}

	/**
	 * Whether a kind is among the fewest circling, to keep the kinds even. Sturgeon, sharks and swordfish (loners)
	 * aren't counted, so the others don't wait for one; they join whenever they come, while fewer than RING_MOST are
	 * there.
	 */
	private boolean fewest(Shoal shoal, Circle circle, int item)
	{
		Map<Integer, Integer> there = ringCounts(shoal, circle);
		int count = there.getOrDefault(item, 0);
		Integer cap = RING_MOST.get(item);
		if (cap != null)
		{
			return count < cap;
		}
		for (int kind : shoal.kinds)
		{
			if (!RING_MOST.containsKey(kind) && drawn(circle, kind) && there.getOrDefault(kind, 0) < count)
			{
				return false;
			}
		}
		return true;
	}

	/**
	 * Picks the nearest circle a fish is passing and which side to pass on, kept for the pass.
	 */
	private static void pass(Shoal shoal, Swimmer swimmer)
	{
		Circle nearest = null;
		double nearestApart = Double.MAX_VALUE;
		if (swimmer.circle == null)
		{
			for (Circle circle : shoal.circles.values())
			{
				double dx = swimmer.x - circle.x;
				double dy = swimmer.y - circle.y;
				double apartSquared = dx * dx + dy * dy;
				double reach = circle.radius + CIRCLE_CLEARANCE + CLEAR_AHEAD;
				if (apartSquared < reach * reach && apartSquared < nearestApart)
				{
					nearest = circle;
					nearestApart = apartSquared;
				}
			}
		}
		if (nearest != swimmer.passing)
		{
			swimmer.passing = nearest;
			swimmer.passSide = 0;
		}
		if (nearest == null || swimmer.passSide != 0)
		{
			return;
		}
		double clear = nearest.radius + CIRCLE_CLEARANCE;
		double own = swimmer.lateral - nearest.across;
		int roomier = nearest.across <= 0 ? 1 : -1;
		int first = Math.abs(own) > 1 ? (int) Math.signum(own) : roomier;
		for (int way : new int[]{first, -first})
		{
			if (way * nearest.across + clear <= nearest.room)
			{
				swimmer.passSide = way;
				return;
			}
		}
		swimmer.passSide = roomier;
	}

	/**
	 * The circle lane with the fewest fish for its length; sharks and swordfish always the outer one; shrimps and
	 * anchovies any at random (the krill lane too), and the others never the krill lane.
	 */
	private static int roomiestLane(Shoal shoal, Circle circle, int item)
	{
		if (ShoreFish.isKrill(item))
		{
			return krillLane(shoal, circle);
		}
		int[] in = new int[circle.lanes.length];
		for (Swimmer swimmer : shoal.fish)
		{
			if (swimmer.circle == circle && !ShoreFish.isKrill(swimmer.item))
			{
				in[swimmer.circleLane]++;
			}
		}
		int best = circle.lanes.length - 1;
		if (ShoreFish.isBig(item))
		{
			return best;
		}
		int least = circle.krillLane ? 1 : 0;
		for (int lane = best - 1; lane >= least; lane--)
		{
			if (in[lane] / circle.lanes[lane] < in[best] / circle.lanes[best])
			{
				best = lane;
			}
		}
		return best;
	}

	/**
	 * A lane for a shrimp or anchovy: any at random still under its share of RING_SPAWN_KRILL_MOST, shared by lane
	 * length so inner lanes hold fewer; once all are, the one least full for its share.
	 */
	private static int krillLane(Shoal shoal, Circle circle)
	{
		int lanes = circle.lanes.length;
		int[] in = new int[lanes];
		for (Swimmer swimmer : shoal.fish)
		{
			if (swimmer.circle == circle && swimmer.shrinkingSince < 0 && ShoreFish.isKrill(swimmer.item))
			{
				in[swimmer.circleLane]++;
			}
		}
		double length = Arrays.stream(circle.lanes).sum();
		List<Integer> open = new ArrayList<>();
		int least = 0;
		for (int lane = 0; lane < lanes; lane++)
		{
			double share = ShoreFish.RING_SPAWN_KRILL_MOST * circle.lanes[lane] / length;
			if (in[lane] < share)
			{
				open.add(lane);
			}
			if (in[lane] / circle.lanes[lane] < in[least] / circle.lanes[least])
			{
				least = lane;
			}
		}
		return open.isEmpty() ? least : open.get(FishRandom.SHARED.nextInt(open.size()));
	}

	/**
	 * A lane's speed against the outermost's: INNER_LANE_SPEED for the innermost, rising evenly outwards.
	 */
	private static double laneSpeed(Circle circle, int lane)
	{
		int lanes = circle.lanes.length;
		return lanes > 1 ? INNER_LANE_SPEED + (1 - INNER_LANE_SPEED) * lane / (lanes - 1) : 1;
	}

	/**
	 * Speed factor that evens out a circling fish's gaps to its neighbours in its lane.
	 */
	private static double spacing(Shoal shoal, Swimmer swimmer)
	{
		Circle circle = swimmer.circle;
		double own = Math.atan2(swimmer.y - circle.y, swimmer.x - circle.x);
		double ahead = 2 * Math.PI;
		double behind = 2 * Math.PI;
		int count = 1;
		for (Swimmer other : shoal.fish)
		{
			if (other == swimmer || other.circle != circle || other.circleLane != swimmer.circleLane
				|| ShoreFish.isKrill(other.item))
			{
				continue;
			}
			count++;
			double turn = (Math.atan2(other.y - circle.y, other.x - circle.x) - own) * circle.way * swimmer.ringWay;
			turn -= 2 * Math.PI * Math.floor(turn / (2 * Math.PI));
			ahead = Math.min(ahead, turn);
			behind = Math.min(behind, 2 * Math.PI - turn);
		}
		if (count < 2)
		{
			return 1;
		}
		double even = 2 * Math.PI / count;
		return 1 + Math.max(-SPACING_MOST, Math.min(SPACING_MOST, SPACING_PULL * (ahead - behind) / even));
	}

	/**
	 * Moves a fish on by some client ticks. Returns false once it has shrunk away.
	 */
	private boolean move(Shoal shoal, Swimmer swimmer, int ticks, int cycle)
	{
		River river = shoal.river;
		Look look = swimmer.look;
		// Stuck (not paused, not moved for STUCK_TICKS): shrinks away.
		if (swimmer.stillSince < 0 || swimmer.setOffAt >= 0
			|| Math.abs(swimmer.x - swimmer.stillX) + Math.abs(swimmer.y - swimmer.stillY) > STUCK_MOVE)
		{
			swimmer.stillX = swimmer.x;
			swimmer.stillY = swimmer.y;
			swimmer.stillSince = cycle;
		}
		else if (swimmer.shrinkingSince < 0 && cycle - swimmer.stillSince > STUCK_TICKS)
		{
			log.debug("Stuck {} at {}, {}: shrinking away", swimmer.item, (int) swimmer.x, (int) swimmer.y);
			swimmer.shrinkingSince = cycle;
		}
		Group group = swimmer.circle == null ? swimmer.group : null;
		int surgePhase = group != null ? group.surgePhase : swimmer.surgePhase;
		double surging = Perspective.SINE[(cycle + surgePhase) % SURGE_CYCLES * 2048 / SURGE_CYCLES] / 65536.0;
		// In a group, mostly the group's speed, a little its own.
		double own = group != null ? group.speed * (1 + (swimmer.speed - 1) * OWN_SPEED) : swimmer.speed;
		// How far into its lane a circling fish is, 0 while still swimming in, 1 once there; and how near it has
		// got, 0 at APPROACH_RANGE or further, 1 at its lane: it slows to circling speed as it nears.
		double in = 0;
		double near = 0;
		// Worked out once a tick: how far a circling fish is from its lane.
		double off = Double.MAX_VALUE;
		if (swimmer.circle != null)
		{
			off = offLane(swimmer);
			in = Math.max(0, Math.min(1, 1 - (off - LANE_ARRIVED) / LANE_ARRIVING));
			near = Math.max(0, Math.min(1, 1 - (off - LANE_ARRIVED) / APPROACH_RANGE));
		}
		// Lake fish cruise slower than river fish.
		double travel = shoal.lake ? TRAVEL_SPEED * LAKE_SPEED : TRAVEL_SPEED;
		// Coming in to a circle: hurrying while far, easing to circling speed over APPROACH_RANGE as it nears its lane.
		// Lobsters crawl in slower.
		double hurry = travel * JOIN_SPEED * (ShoreFish.isLobster(swimmer.item) ? ShoreFish.LOBSTER_COME_IN : 1);
		double base = swimmer.circle != null ? hurry + (CIRCLE_SPEED - hurry) * near : travel;
		// Slow kinds (sturgeon) come in to a circle at full speed, slowing to their own pace once in their lane.
		// Sharks and lobsters keep their own pace.
		double pace = swimmer.circle != null && look.pace < 100 && swimmer.item != ItemID.RAW_SHARK
			&& !ShoreFish.isLobster(swimmer.item)
			? 100 + (look.pace - 100) * in : look.pace;
		double want = base * own * pace / 100.0 * (1 + SURGE * look.surge / 100.0 * surging);
		if (cycle < swimmer.burstUntil)
		{
			want *= BURST_SPEED;
		}
		// Keep to its place along the group: speed up behind it, ease off ahead.
		double middleX = 0;
		double middleY = 0;
		double middleS = Double.NaN;
		if (group != null && group.members.size() > 1)
		{
			// Once a tick for the whole group.
			if (group.middleAt != cycle)
			{
				group.middleAt = cycle;
				group.middleS = 0;
				group.middleX = 0;
				group.middleY = 0;
				group.deep = 0;
				int deeps = 0;
				for (Swimmer member : group.members)
				{
					group.middleS += member.s;
					group.middleX += member.x;
					group.middleY += member.y;
					group.deep += Math.max(0, member.deep);
					deeps += member.deep > 0 ? 1 : 0;
				}
				group.deep = deeps > 0 ? group.deep / deeps : 0;
				group.middleS /= group.members.size();
				group.middleX /= group.members.size();
				group.middleY /= group.members.size();
			}
			middleS = group.middleS;
			middleX = group.middleX;
			middleY = group.middleY;
			double behind = middleS + swimmer.slotAlong - swimmer.s;
			if (shoal.lake)
			{
				// Along the school's way to its goal.
				double apart = Double.isNaN(group.goalX) ? 0 : hypot(group.goalX - middleX, group.goalY - middleY);
				behind = apart > 1 ? ((middleX - swimmer.x) * (group.goalX - middleX) + (middleY - swimmer.y)
					* (group.goalY - middleY)) / apart + swimmer.slotAlong : 0;
			}
			want *= 1 + CATCH_UP * Math.max(-1, Math.min(1, behind / CATCH_UP_RANGE));
		}
		if (swimmer.circle != null)
		{
			// Inner lanes are slower, and gaps are evened out, but only once the fish has reached its lane.
			Circle circle = swimmer.circle;
			boolean flocking = flocks(swimmer);
			double lane = flocking ? RING_PACE : laneSpeed(circle, swimmer.circleLane);
			if (shoal.deciding)
			{
				// Flocking fish, and shrimps and anchovies, don't even out their gaps.
				swimmer.evening = flocking || ShoreFish.isKrill(swimmer.item) ? 1 : spacing(shoal, swimmer);
				if (flocking)
				{
					ringNeighbours(shoal, swimmer);
				}
			}
			want *= (1 - in * (1 - lane)) * (1 + in * (swimmer.evening - 1));
		}
		// Paused lake fish hover, easing to a stop; circling fish change speed more gently once in their lane.
		// Not mid-leap: it slows once landed.
		boolean pausing = shoal.lake && swimmer.circle == null && cycle < swimmer.setOffAt && swimmer.leapingSince < 0;
		if (pausing)
		{
			want = travel * (swimmer.item == ItemID.TBWT_RAW_KARAMBWANJI ? KARAMBWANJI_HOVER : LAKE_HOVER) * own;
		}
		double ease = pausing ? LAKE_STOP_EASE : in >= 1 ? 0.02 : 0.05;
		swimmer.swimming += (want - swimmer.swimming) * Math.min(1, ease * ticks);
		swimmer.calm += ((pausing ? 1 : 0) - swimmer.calm) * Math.min(1, PAUSE_CALM_EASE * ticks);
		// Leaping, faster; up steep water, only some of it goes along the ground.
		int leapAge = swimmer.leapingSince < 0 ? -1 : cycle - swimmer.leapingSince;
		double moved = (leapAge < 0 ? swimmer.swimming : leapSpeed(swimmer.swimming, leapAge)) * ticks * swimmer.along;
		double toward = swimmer.aim;
		if (shoal.deciding || Double.isNaN(toward))
		{
			toward = aim(shoal, swimmer, group, middleX, middleY, middleS, moved * DECIDE_EVERY, cycle);
			swimmer.aim = toward;
		}
		if (schooled && swimmer.circle == null)
		{
			// Ease the intended heading, so being shoved and coming back both curve smoothly.
			swimmer.steer = Double.isNaN(swimmer.steer) ? toward
				: wrap(swimmer.steer + wrap(toward - swimmer.steer) * Math.min(1, STEER_EASE * ticks));
			toward = swimmer.steer;
		}
		else if (swimmer.circle != null)
		{
			// Circling: aims at the lane just ahead every tick, curving in to it, then following it, eased.
			// Shrimps and anchovies in their lane move to a neighbouring one now and then.
			if (shoal.deciding && off <= LANE_ARRIVED && ShoreFish.isKrill(swimmer.item) && swimmer.circle.lanes.length > 1
				&& FishRandom.SHARED.nextInt(ShoreFish.KRILL_LANE_EVERY) < DECIDE_EVERY)
			{
				int lane = swimmer.circleLane + (FishRandom.SHARED.nextBoolean() ? 1 : -1);
				swimmer.circleLane = lane < 0 || lane >= swimmer.circle.lanes.length ? swimmer.circleLane * 2 - lane : lane;
			}
			toward = flocks(swimmer) ? ringAim(swimmer, in, cycle) : circleAim(swimmer);
			// Filler fish grown in near a ring swim in as circling fish do, over land too (lanes can cross it).
			boolean filler = grows(shoal, swimmer.item);
			if (shoal.lake && off > LANE_ARRIVED && !filler)
			{
				// Swimming in to a lake's circle: kept off the banks, as roaming lake fish are.
				offBanks(river, swimmer, circlePoint);
				toward = Math.atan2(circlePoint[1] - swimmer.y, circlePoint[0] - swimmer.x);
			}
			double from = Double.isNaN(swimmer.steer) ? swimmer.facing : swimmer.steer;
			double steering = off <= LANE_ARRIVED ? STEER_EASE : JOIN_STEER_EASE + (STEER_EASE - JOIN_STEER_EASE) * near;
			swimmer.steer = wrap(from + wrap(toward - from) * Math.min(1, steering * ticks));
			toward = swimmer.steer;
		}
		double turn = wrap(toward - swimmer.facing);
		// Swimming in, it turns gently while far, tighter nearer; in the air it holds its heading unless it would land
		// off the water.
		boolean air = leapAge >= LEAP_RUN_TICKS && leapAge < LEAP_RUN_TICKS + LEAP_TICKS;
		boolean holding = air && landsOnWater(river, swimmer, leapAge);
		// Tuned kinds turn as their tuning says while roaming; not joining or round a circle (they'd swing wide, over
		// land).
		SeaTuning.Tune kindTune = swimmer.tune;
		swimmer.tuned = shoal.lake ? kindTune.lakeBend : kindTune.riverBend;
		boolean roaming = swimmer.circle == null && swimmer.bound == null;
		double lakeTurn = swimmer.tuned && shoal.lake ? kindTune.lakeTurn : 0;
		double turnRate = roaming && lakeTurn > 0 ? lakeTurn : TURN_RATE;
		double most = holding ? 0 : turnRate * ticks * (swimmer.circle != null ? JOIN_TURN + (1 - JOIN_TURN) * near : 1);
		double turned = Math.max(-most, Math.min(most, turn));
		swimmer.facing = wrap(swimmer.facing + turned);
		if (swimmer.tuned)
		{
			// The head (if its tuning says) and lean follow the turn, as much as the turn is of its sharpest.
			double turnEase = Math.min(1, TURN_EASE * ticks);
			swimmer.turning += (turned / Math.max(1, ticks) - swimmer.turning) * turnEase;
			double share = Math.max(-1, Math.min(1, swimmer.turning / turnRate));
			share = Math.abs(share) < TURN_DEAD ? 0 : (share - Math.signum(share) * TURN_DEAD) / (1 - TURN_DEAD);
			swimmer.headBend += (-kindTune.inlandHead * share - swimmer.headBend) * turnEase;
			// Sharks stay level round a ring.
			double lean = swimmer.circle != null && swimmer.item == ItemID.RAW_SHARK ? 0 : kindTune.lean;
			if (in > 0 && lean > 0 && !flocks(swimmer))
			{
				// What leans it so far at its speed round its lane.
				double leaning = RING_LEAN * (RING_LEAN_LEAST + RING_LEAN_SPREAD * swimmer.height);
				lean += in * (leaning * swimmer.circle.lanes[swimmer.circleLane]
					/ Math.max(0.2, swimmer.swimming * swimmer.swimming) - lean);
			}
			swimmer.lean = FishModels.lean(swimmer.lean, swimmer.swimming, swimmer.turning, lean);
		}
		swimmer.headX = Math.cos(swimmer.facing);
		swimmer.headY = Math.sin(swimmer.facing);
		double x = swimmer.x + swimmer.headX * moved;
		double y = swimmer.y + swimmer.headY * moved;
		// Circling fish keep round their circle whatever's under it (rings are nudged off the banks when placed); lake
		// fish swimming in to one still keep off land, unless filler fish grown in near it.
		boolean keepOff = swimmer.circle == null || shoal.lake && off > LANE_ARRIVED && !grows(shoal, swimmer.item);
		if (keepOff && !river.isWater(x, y))
		{
			// Heading onto land: step straight for the target instead, still turning smoothly.
			x = swimmer.x + Math.cos(toward) * moved;
			y = swimmer.y + Math.sin(toward) * moved;
		}
		if (keepOff && (air || shoal.lake) && !river.isWater(x, y))
		{
			// Never onto a lake's bank, nor landing on one: turn on the spot, or carry on in the air, instead.
			x = swimmer.x;
			y = swimmer.y;
		}
		if (keepOff && ShoreFish.isLobster(swimmer.item))
		{
			// Lobsters never step nearer a bank than LOBSTER_BANK_FLOOR, unless it takes them further off.
			double room = river.clearanceAt(x, y);
			if (room < ShoreFish.LOBSTER_BANK_FLOOR && room < river.clearanceAt(swimmer.x, swimmer.y))
			{
				x = swimmer.x;
				y = swimmer.y;
			}
		}
		swimmer.x = x;
		swimmer.y = y;
		if (shoal.lake)
		{
			// Lakes have no path; ordering by x still finds near fish.
			swimmer.s = x;
		}
		// Wagging faster climbing.
		double wagFaster = 1 + (CLIMB_WAG - 1) * Math.min(1, Math.max(0, swimmer.slope) / CLIMB_WAG_SLOPE);
		// Slow kinds (sturgeon, sharks) wag as often at their own pace as others at theirs; tuned kinds at least their
		// tuning's beats a second.
		double beat = swimmer.swimming / Math.max(0.1, pace / 100) / WAG_DISTANCE;
		double leastBeat = kindTune.inlandBeats / 50 * (1 - swimmer.calm * (1 - PAUSE_BEATS));
		beat = swimmer.tuned ? Math.max(beat, leastBeat) : beat;
		swimmer.wag += 2 * Math.PI * beat * ticks * wagFaster;
		while (swimmer.wag >= 2 * Math.PI)
		{
			swimmer.wag -= 2 * Math.PI;
		}
		// Arms wiggle at the kind's rate at its own pace, faster or slower with its speed, never slower than
		// WIGGLE_LEAST of it.
		if (swimmer.wiggles)
		{
			double speed = Math.max(WIGGLE_LEAST, swimmer.swimming / (REFERENCE_SPEED * ownPace(look)));
			swimmer.wiggle = (swimmer.wiggle + FishModels.WIGGLE_RATE / 50.0 * WIGGLE_SPEED * speed * ticks)
				% FishModels.WIGGLE_FRAMES;
		}
		// Deep fish (117 HD) swim deep above the bed, shallower near banks, up quickly on surfacers; others stay at the
		// surface but dive DIVE_DEPTH on divers. All rise to circle, lobsters and krill a little above their sink.
		swimmer.surfacing = river.marked(river.surface, x, y);
		boolean diving = swimmer.deep == 0 && river.marked(river.dive, x, y);
		// Shrimps and anchovies keep their own height above their sink; circling, spread between KRILL_TOP and
		// KRILL_CIRCLE_RISE above their sink, inner lanes deeper, off 117 HD's bed.
		boolean krill = ShoreFish.isKrill(swimmer.item);
		double depth = swimmer.circle != null ? (krill
			? krillCircleDepth(river, swimmer, x, y)
			: ShoreFish.isLobster(swimmer.item)
				? swimmer.height * ShoreFish.LOBSTER_CIRCLE_SPREAD - ShoreFish.CIRCLE_RISE
			: seeThrough && swimmer.tuned && !kindTune.surface
				? Math.max(0, Math.min(RING_DEPTH * swimmer.height, river.bedAt(x, y) * RING_BED_SHARE - look.sink))
			: 0)
			: diving ? DIVE_DEPTH
			: swimmer.deep == 0 || swimmer.surfacing ? 0
			: krill && swimmer.deep < 0 ? swimmer.deep
			: bedDepth(river, swimmer, x, y, kindTune.bedDeepest, deepest(shoal));
		// Shrimps and anchovies, whichever way their depth came, keep off 117 HD's bed.
		depth = krill ? krillOffBed(river, swimmer, x, y, depth) : depth;
		// Karambwanji (117 HD only) stay all under the water, circling too, once their full-size model is made.
		if (swimmer.item == ItemID.TBWT_RAW_KARAMBWANJI && swimmer.keepUnder == 0)
		{
			swimmer.keepUnder = Math.max(0, allUnder(swimmer.item));
		}
		// Karambwan and karambwanji never above their least depth, even circling or over a shallow bed (others have
		// none, and may rise above their sink).
		depth = swimmer.keepUnder > 0 ? Math.max(depth, swimmer.keepUnder) : depth;
		// Divers' own pace both ways, for fish not swimming deep.
		double depthEase = swimmer.deep == 0 ? DIVE_EASE : swimmer.surfacing ? SURFACE_EASE : DEPTH_EASE;
		double wasDepth = swimmer.depthNow;
		swimmer.depthNow += (depth - swimmer.depthNow) * Math.min(1, depthEase * ticks);
		// Settled within half a unit: there (easing never quite arrives).
		swimmer.depthNow = Math.abs(depth - swimmer.depthNow) < 0.5 ? depth : swimmer.depthNow;
		// Pointing up rising and down sinking, by how fast against how fast it swims (not while leaping, which has its
		// own way).
		double rise = ticks > 0 ? (wasDepth - swimmer.depthNow) / ticks : 0;
		// Most fish hold their depth: no angle to work out then. Shrimps and anchovies never tip (tiny; fewer models).
		double wantTip = rise == 0 || krill || swimmer.leapingSince >= 0 ? 0
			: Math.toDegrees(Math.atan2(rise, Math.max(1, swimmer.swimming))) * DEPTH_TILT;
		wantTip = Math.max(-DEPTH_TIP_MOST, Math.min(DEPTH_TIP_MOST, wantTip));
		swimmer.depthTip += (wantTip - swimmer.depthTip) * Math.min(1, DEPTH_TIP_EASE * ticks);
		// Caught fish shrink once in their lane.
		if (swimmer.caught && swimmer.shrinkingSince < 0 && swimmer.circle != null && off <= LANE_ARRIVED)
		{
			swimmer.shrinkingSince = cycle;
		}
		// Shrink near the window's downstream end, or when left behind upstream of it.
		if (!shoal.lake && swimmer.circle == null && swimmer.bound == null && swimmer.shrinkingSince < 0
			&& (swimmer.s >= shrinksFrom(shoal, swimmer) || swimmer.s < shoal.windowFrom - WINDOW_SLACK))
		{
			swimmer.shrinkingSince = cycle;
		}
		int step = growStep(swimmer.growingSince, swimmer.shrinkingSince, cycle, swimmer.steps);
		if (step == 0)
		{
			return false;
		}
		swimmer.growingSince = swimmer.growingSince >= 0 && cycle - swimmer.growingSince >= GROW_CYCLES ? -1
			: swimmer.growingSince;
		swimmer.wantStep = step;
		show(shoal, swimmer, ticks, cycle);
		return true;
	}

	/**
	 * An angle brought into -PI to PI.
	 */
	private static double wrap(double angle)
	{
		return angle - 2 * Math.PI * Math.floor((angle + Math.PI) / (2 * Math.PI));
	}

	/**
	 * Whether a fish is within sight: within the fish range along the river, or on a lake, or circling.
	 */
	static boolean inSight(Shoal shoal, Swimmer swimmer)
	{
		return shoal.lake || swimmer.circle != null || Math.abs(swimmer.s - shoal.playerAt) <= FISH_RANGE * 128.0;
	}

	/**
	 * Draws a fish while it's in sight, growing it in as it comes into sight and shrinking it as it goes, placing it;
	 * one out of sight isn't drawn, and skips the placing (heading, wag, bob, height, model).
	 */
	private void show(Shoal shoal, Swimmer swimmer, int ticks, int cycle)
	{
		double change = ticks / (double) GROW_CYCLES;
		swimmer.inSight = Math.max(0, Math.min(1, swimmer.inSight + (inSight(shoal, swimmer) ? change : -change)));
		boolean drawn = swimmer.inSight > 0;
		if (drawn && !swimmer.shown)
		{
			// Its water height worked out afresh.
			swimmer.surface = Integer.MIN_VALUE;
		}
		if (drawn)
		{
			// No bigger than it's grown into sight.
			swimmer.wantStep = Math.min(swimmer.wantStep, Math.max(1, (int) Math.ceil(swimmer.steps * swimmer.inSight)));
			place(shoal, swimmer, cycle);
		}
		swimmer.shown = drawn;
		if (swimmer.fish.isActive() != drawn)
		{
			swimmer.fish.setActive(drawn);
		}
	}

	/**
	 * Whether a fish is swimming down a side channel, for aiming along it. Coming up to a fork, it takes the channel
	 * by its share (a group all the same way); along it, its place on the river is kept matching, and at its end it
	 * carries on down the river.
	 */
	private static boolean onBranch(River river, Swimmer swimmer, Group group, double moved)
	{
		if (swimmer.branch != null && !river.branches.contains(swimmer.branch))
		{
			swimmer.branch = null;
		}
		if (swimmer.branch == null)
		{
			for (Branch branch : river.branches)
			{
				if (swimmer.fork == branch || swimmer.s < branch.fromS - FORK_AHEAD || swimmer.s >= branch.fromS)
				{
					continue;
				}
				swimmer.fork = branch;
				boolean take;
				if (group != null)
				{
					if (group.fork != branch)
					{
						group.fork = branch;
						group.forkTaken = FishRandom.SHARED.nextDouble() < branch.share;
					}
					take = group.forkTaken;
				}
				else
				{
					take = FishRandom.SHARED.nextDouble() < branch.share;
				}
				if (take)
				{
					swimmer.branch = branch;
					swimmer.branchS = 0;
				}
			}
			if (swimmer.branch == null)
			{
				return false;
			}
		}
		Branch branch = swimmer.branch;
		swimmer.branchS = Math.max(swimmer.branchS, branch.line.nearest(swimmer.x, swimmer.y,
			swimmer.branchS - LOOK_AHEAD, swimmer.branchS + moved + LOOK_AHEAD));
		swimmer.s = Math.max(swimmer.s, branch.toMain(swimmer.branchS));
		if (swimmer.branchS >= branch.line.length - LOOK_AHEAD)
		{
			swimmer.branch = null;
			swimmer.s = Math.max(swimmer.s, branch.toS);
			return false;
		}
		return true;
	}

	// How far before a fork, along the river, a fish decides which way to go.
	private static final double FORK_AHEAD = 128;

	/**
	 * Where a fish aims, as a heading: round its circle, to its place in its school or along its way down the river or
	 * round the lake, steered round others when schooled. Worked out when its shoal decides; moved is how far it goes
	 * before the next time.
	 */
	private double aim(Shoal shoal, Swimmer swimmer, Group group, double middleX, double middleY, double middleS,
		double moved, int cycle)
	{
		River river = shoal.river;
		double targetX;
		double targetY;
		if (swimmer.circle != null)
		{
			circleAim(swimmer);
			targetX = circlePoint[0];
			targetY = circlePoint[1];
		}
		else if (shoal.lake)
		{
			lakeTarget(shoal, swimmer, group, middleX, middleY, cycle, point);
			targetX = point[0];
			targetY = point[1];
		}
		else
		{
			// In a group, steer for its own place along it, so the group keeps its shape.
			River way = river;
			double aim;
			if (onBranch(river, swimmer, group, moved))
			{
				// Down a side channel: along it, keeping its place in its group by the matching place on the river.
				way = swimmer.branch.line;
				double main = Double.isNaN(middleS) ? swimmer.s : Math.max(swimmer.s - LOOK_AHEAD, middleS + swimmer.slotAlong);
				aim = Math.max(swimmer.branchS - LOOK_AHEAD, swimmer.branch.toBranch(main));
			}
			else
			{
				// Track progress from the real position, so bends don't make it turn back.
				swimmer.s = Math.max(swimmer.s, river.nearest(swimmer.x, swimmer.y, swimmer.s - LOOK_AHEAD,
					swimmer.s + moved + LOOK_AHEAD));
				aim = Double.isNaN(middleS) ? swimmer.s : Math.max(swimmer.s - LOOK_AHEAD, middleS + swimmer.slotAlong);
			}
			double wander = WANDER * (group != null ? group.wander : swimmer.wander).at(cycle);
			way.at(aim + LOOK_AHEAD, point);
			double across = group != null ? group.across : swimmer.across;
			double offset = Math.max(-1, Math.min(1, across + wander)) * point[4] + (group != null ? swimmer.slot : 0);
			// Keep outside any circle being passed.
			pass(shoal, swimmer);
			if (swimmer.passing != null)
			{
				double edge = swimmer.passing.across + swimmer.passSide * (swimmer.passing.radius + CIRCLE_CLEARANCE);
				offset = swimmer.passSide > 0 ? Math.max(offset, edge) : Math.min(offset, edge);
			}
			// Stay within the room.
			offset = Math.max(-point[4], Math.min(point[4], offset));
			swimmer.lateral = offset;
			targetX = point[0] - point[3] * offset;
			targetY = point[1] + point[2] * offset;
		}
		swimmer.targetX = targetX;
		swimmer.targetY = targetY;
		double dx = targetX - swimmer.x;
		double dy = targetY - swimmer.y;
		if (!schooled || swimmer.circle != null)
		{
			return Math.atan2(dy, dx);
		}
		double apart = Math.sqrt(dx * dx + dy * dy);
		return apart > 1e-9 ? flock(shoal, swimmer, group, dx / apart, dy / apart, middleX, middleY)
			: flock(shoal, swimmer, group, 1, 0, middleX, middleY);
	}

	/**
	 * A kind's own pace, against the usual (1).
	 */
	private static double ownPace(Look look)
	{
		return Math.max(0.1, look.pace / 100.0);
	}

	/**
	 * The heading to a circling fish's lane point CIRCLE_LEAD ahead round its circle (left in circlePoint).
	 */
	private double circleAim(Swimmer swimmer)
	{
		return circleAim(swimmer, swimmer.circle.lanes[swimmer.circleLane]);
	}

	/**
	 * The same, for a circle so far out from the ring's middle.
	 */
	private double circleAim(Swimmer swimmer, double out)
	{
		Circle circle = swimmer.circle;
		double angle = Math.atan2(swimmer.y - circle.y, swimmer.x - circle.x)
			+ circle.way * swimmer.ringWay * CIRCLE_LEAD / out;
		circlePoint[0] = circle.x + out * Math.cos(angle);
		circlePoint[1] = circle.y + out * Math.sin(angle);
		return Math.atan2(circlePoint[1] - swimmer.y, circlePoint[0] - swimmer.x);
	}

	/**
	 * The heading of a fish flocking round its ring: on round it, drifting in and out about its lane, and as much as
	 * it's got there (in, 0 to 1), off fish too near, along with and towards its school, and by its own whim (a point
	 * that way left in circlePoint).
	 */
	private double ringAim(Swimmer swimmer, double in, int cycle)
	{
		SeaTuning.Tune tune = swimmer.tune;
		// Its own size of circle, slowly changing, each fish at its own rate.
		double drift = 0.5 * (2 * swimmer.height - 1)
			+ 0.5 * Math.sin(2 * Math.PI * (cycle + swimmer.surgePhase) / (300 + 300 * swimmer.height));
		double round = circleAim(swimmer, Math.max(8, swimmer.circle.lanes[swimmer.circleLane] + RING_SPREAD * drift));
		double x = Math.cos(round) * RING_ORBIT;
		double y = Math.sin(round) * RING_ORBIT;
		double wander = tune.wander * RING_WANDER;
		x += in * (swimmer.awayX * tune.separate * RING_SEPARATE + swimmer.wayX * tune.align * RING_ALIGN
			+ swimmer.inX * tune.cohere * RING_COHERE + Math.cos(swimmer.whim) * wander);
		y += in * (swimmer.awayY * tune.separate * RING_SEPARATE + swimmer.wayY * tune.align * RING_ALIGN
			+ swimmer.inY * tune.cohere * RING_COHERE + Math.sin(swimmer.whim) * wander);
		double length = Math.max(1e-6, hypot(x, y));
		circlePoint[0] = swimmer.x + x / length * CIRCLE_LEAD;
		circlePoint[1] = swimmer.y + y / length * CIRCLE_LEAD;
		return Math.atan2(y, x);
	}

	/**
	 * What the fish round a ring near a flocking one do to it: pushed off any too near, and the way and middle of its
	 * own kind near it, if they school. Each time its shoal decides.
	 */
	private void ringNeighbours(Shoal shoal, Swimmer swimmer)
	{
		SeaTuning.Tune tune = swimmer.tune;
		double own = bodyLength(swimmer.item);
		double view = tune.view * own;
		double awayX = 0;
		double awayY = 0;
		double wayX = 0;
		double wayY = 0;
		double middleX = 0;
		double middleY = 0;
		int seen = 0;
		for (Swimmer other : shoal.fish)
		{
			if (other == swimmer || other.circle != swimmer.circle)
			{
				continue;
			}
			double dx = other.x - swimmer.x;
			double dy = other.y - swimmer.y;
			double dz = other.depthNow - swimmer.depthNow;
			double squared = Math.max(1, dx * dx + dy * dy + dz * dz);
			if (tune.schools && other.item == swimmer.item && squared < view * view)
			{
				wayX += other.headX;
				wayY += other.headY;
				middleX += dx;
				middleY += dy;
				seen++;
			}
			double space = (tune.space + other.tune.space) / 2 * RING_SPACE * (own + bodyLength(other.item)) / 2;
			if (squared < space * space)
			{
				double distance = Math.sqrt(squared);
				double push = (1 - distance / space) / distance;
				awayX -= dx * push;
				awayY -= dy * push;
			}
		}
		double away = hypot(awayX, awayY);
		double most = away > RING_PUSH_MOST ? RING_PUSH_MOST / away : 1;
		swimmer.awayX = awayX * most;
		swimmer.awayY = awayY * most;
		double way = seen > 0 ? Math.max(1e-6, hypot(wayX, wayY)) : 1;
		swimmer.wayX = wayX / way;
		swimmer.wayY = wayY / way;
		double middle = seen > 0 ? Math.max(1e-6, hypot(middleX, middleY)) : 1;
		swimmer.inX = middleX / middle;
		swimmer.inY = middleY / middle;
		swimmer.whim += FishRandom.SHARED.nextDouble(-RING_WHIM_TURN, RING_WHIM_TURN);
	}

	/**
	 * A kind's full-size length (local units), measured once its model's made; a guess until then.
	 */
	private double bodyLength(int item)
	{
		Double length = lengths.get(item);
		if (length == null)
		{
			Model full = models.made(item, size(item, growSteps(item)), 0, 0, 0);
			if (full == null)
			{
				return 40;
			}
			int points = full.getVerticesCount();
			length = (double) Math.max(FishModels.spread(full.getVerticesX(), points),
				FishModels.spread(full.getVerticesZ(), points));
			lengths.put(item, length);
		}
		return length;
	}

	/**
	 * Eases a push towards what it should be: at the given share per call while growing, slower while fading.
	 */
	private static double ease(double now, double wanted, double share)
	{
		boolean fading = Math.abs(wanted) < Math.abs(now);
		return now + (wanted - now) * (fading ? share * REPEL_FADE : share);
	}

	/**
	 * Couzin's zones on top of the pull towards the path: away from any fish too close, lined up with groupmates
	 * near enough, and back towards the group's middle when strayed; from the way to its target (a unit direction).
	 * Returns the heading to steer for.
	 */
	private static double flock(Shoal shoal, Swimmer swimmer, Group group, double towardX, double towardY,
		double middleX, double middleY)
	{
		double x = towardX;
		double y = towardY;
		double repelX = 0;
		double repelY = 0;
		double groupRepelX = 0;
		double groupRepelY = 0;
		// Only fish near it along the river: walk out both ways from its place in the order.
		List<Swimmer> byAlong = shoal.byAlong;
		int at = swimmer.order < byAlong.size() && byAlong.get(swimmer.order) == swimmer ? swimmer.order : -1;
		int first = at;
		int last = at;
		while (at >= 0 && first > 0 && swimmer.s - byAlong.get(first - 1).s <= REPEL_WINDOW)
		{
			first--;
		}
		while (at >= 0 && last < byAlong.size() - 1 && byAlong.get(last + 1).s - swimmer.s <= REPEL_WINDOW)
		{
			last++;
		}
		for (int n = first; at >= 0 && n <= last; n++)
		{
			Swimmer other = byAlong.get(n);
			boolean mate = group != null && other.group == group;
			double range = (mate ? GROUP_REPEL_RANGE : REPEL_RANGE) * (swimmer.scale + other.scale) / 2;
			double dx = swimmer.x - other.x;
			double dy = swimmer.y - other.y;
			double apartSquared = dx * dx + dy * dy;
			if (other == swimmer || other.circle != null || apartSquared >= range * range || apartSquared < 0.01)
			{
				continue;
			}
			double apart = Math.sqrt(apartSquared);
			double push = 1 - apart / range;
			if (mate)
			{
				groupRepelX += dx / apart * push;
				groupRepelY += dy / apart * push;
			}
			else
			{
				repelX += dx / apart * push;
				repelY += dy / apart * push;
			}
		}
		// Eased per decision, every DECIDE_EVERY ticks.
		swimmer.repelX = ease(swimmer.repelX, repelX, REPEL_EASE * DECIDE_EVERY);
		swimmer.repelY = ease(swimmer.repelY, repelY, REPEL_EASE * DECIDE_EVERY);
		swimmer.groupRepelX = ease(swimmer.groupRepelX, groupRepelX, GROUP_REPEL_EASE * DECIDE_EVERY);
		swimmer.groupRepelY = ease(swimmer.groupRepelY, groupRepelY, GROUP_REPEL_EASE * DECIDE_EVERY);
		x += swimmer.repelX + GROUP_REPEL * swimmer.groupRepelX;
		y += swimmer.repelY + GROUP_REPEL * swimmer.groupRepelY;
		if (group != null && group.members.size() > 1)
		{
			double alignX = 0;
			double alignY = 0;
			for (Swimmer member : group.members)
			{
				double dx = member.x - swimmer.x;
				double dy = member.y - swimmer.y;
				if (member != swimmer && dx * dx + dy * dy < ALIGN_RANGE * ALIGN_RANGE)
				{
					alignX += member.headX;
					alignY += member.headY;
				}
			}
			double align = Math.sqrt(alignX * alignX + alignY * alignY);
			if (align > 0)
			{
				x += ALIGN * alignX / align;
				y += ALIGN * alignY / align;
			}
			double dx = middleX - swimmer.x;
			double dy = middleY - swimmer.y;
			double range = COHESION_RANGE * swimmer.scale;
			double apartSquared = dx * dx + dy * dy;
			if (apartSquared > range * range)
			{
				double apart = Math.sqrt(apartSquared);
				x += COHESION * dx / apart;
				y += COHESION * dy / apart;
			}
		}
		return Math.atan2(y, x);
	}

	/**
	 * Places a fish: heading, wag, bob and tip.
	 */
	private void place(Shoal shoal, Swimmer swimmer, int cycle)
	{
		Look look = swimmer.look;
		// Game orientation (0 south, 512 west, 1024 north) turns the other way from facing, a quarter turn behind.
		int heading = (int) Math.round(-swimmer.facing * 1024 / Math.PI) - 512 & 2047;
		// Wagging as hard at its own pace as others at theirs, so slow kinds don't look limp.
		double pace = Math.min(1, swimmer.swimming / (REFERENCE_SPEED * ownPace(look)));
		double wag = Perspective.SINE[(int) (swimmer.wag * 1024 / Math.PI) & 2047] / 65536.0;
		// Full-size tuned kinds wag their tails instead (below).
		int swung = swimmer.tuned && swimmer.step == swimmer.steps ? heading
			: heading + (int) Math.round(WAG * look.wag / 100.0 * pace * pace * wag) & 2047;
		swimmer.fish.setOrientation(swung + look.turn * 2048 / 360 & 2047);
		int x = (int) Math.round(swimmer.x) + (look.pivot * (Perspective.SINE[swung] - Perspective.SINE[heading]) >> 16);
		int y = (int) Math.round(swimmer.y)
			+ (look.pivot * (Perspective.COSINE[swung] - Perspective.COSINE[heading]) >> 16);
		swimmer.fish.setX(x);
		swimmer.fish.setY(y);
		// River bobs go down from rest and back.
		int bobbing = swimmer.bobClock % (BOB_CYCLES + BOB_REST_CYCLES);
		int bobAt = bobbing < BOB_CYCLES ? bobbing * 2048 / BOB_CYCLES : -1;
		int bobbed = bobAt < 0 ? 0 : look.rise * (65536 - Perspective.COSINE[bobAt]) >> 17;
		// Dark crabs on 117 HD's bed read the ground every client tick, across its triangles as drawn.
		boolean crabOnBed = seeThrough && swimmer.item == ItemID.RAW_DARK_CRAB;
		if (crabOnBed)
		{
			swimmer.surface = groundHeight(x, y, shoal.plane);
		}
		if (shoal.deciding || swimmer.surface == Integer.MIN_VALUE)
		{
			swimmer.surface = crabOnBed ? swimmer.surface : waterHeight(x, y, shoal.plane);
			// The drop along its heading (heights grow downwards): nose down going down.
			int dx = (int) Math.round(SLOPE_LOOK * swimmer.headX);
			int dy = (int) Math.round(SLOPE_LOOK * swimmer.headY);
			int ahead = waterHeight(x + dx, y + dy, shoal.plane);
			int drop = ahead - waterHeight(x - dx, y - dy, shoal.plane);
			swimmer.surfaceSlope = drop / (2.0 * SLOPE_LOOK);
			double angle = Math.toDegrees(Math.atan2(drop, 2 * SLOPE_LOOK));
			swimmer.slopeWant = -Math.signum(angle) * Math.min(SLOPE_MOST, Math.max(0, Math.abs(angle) - SLOPE_MIN));
			swimmer.along = 1;
			// Climbing: tilted up, but no steeper than the water just ahead, so it levels out near the top; only part
			// of its speed goes along the ground.
			if (angle < 0)
			{
				double up = Math.toDegrees(Math.atan2(swimmer.surface - ahead, SLOPE_LOOK));
				double steepest = Math.max(0, up - SLOPE_MIN);
				swimmer.slopeWant = Math.min(CLIMB_MOST, Math.min(swimmer.slopeWant, steepest) * CLIMB_TILT);
				swimmer.along = Math.cos(Math.toRadians(Math.max(0, Math.min(-angle, up))));
			}
		}
		else
		{
			// Between reads, up or down the slope as read by how far it's come along its heading, so it climbs and
			// drops smoothly rather than a read at a time.
			swimmer.surface += swimmer.surfaceSlope
				* ((swimmer.x - swimmer.placedX) * swimmer.headX + (swimmer.y - swimmer.placedY) * swimmer.headY);
		}
		swimmer.placedX = swimmer.x;
		swimmer.placedY = swimmer.y;
		swimmer.slope += (swimmer.slopeWant - swimmer.slope) * SLOPE_EASE;
		// Leaping: its depth under the surface from the leap, and nose up or down along its way.
		int leapAge = swimmer.leapingSince < 0 ? -1 : cycle - swimmer.leapingSince;
		double under = look.sink + (swimmer.tuned ? 0 : bobbed) + swimmer.depthNow;
		// Lobsters (117 HD) swim at their usual depth, but where 117 HD's bed comes up to it, along the bed, tipped to its
		// slope along their heading; off it again, they swim back down nose first. Dark crabs always keep to the bed.
		boolean onBed = seeThrough && ShoreFish.isLobster(swimmer.item);
		double bedTip = 0;
		double bedBank = 0;
		double close = 0;
		if (onBed)
		{
			double bed = shoal.river.bedAt(swimmer.x, swimmer.y);
			boolean crab = swimmer.item == ItemID.RAW_DARK_CRAB;
			double onIt = bed + (crab ? CRAB_BED_SINK : LOBSTER_BED_SINK);
			double want = crab ? onIt : Math.min(under, onIt);
			// Swims there at most LOBSTER_DIVE_SPEED a client tick, never into the bed; dark crabs stay right on it.
			double was = Double.isNaN(swimmer.lobsterUnder) ? want : swimmer.lobsterUnder;
			double now = crab ? onIt
				: Math.min(onIt, was + Math.max(-LOBSTER_DIVE_SPEED, Math.min(LOBSTER_DIVE_SPEED, want - was)));
			swimmer.lobsterUnder = now;
			double wantTip = Math.toDegrees(Math.atan2(was - now, Math.max(1, swimmer.swimming))) * LOBSTER_DIVE_TILT;
			wantTip = Math.max(-DEPTH_TIP_MOST, Math.min(DEPTH_TIP_MOST, wantTip));
			swimmer.lobsterTip += (wantTip - swimmer.lobsterTip) * LOBSTER_TIP_EASE;
			under = now;
			// How close to the bed, 1 on it, 0 BED_CLOSE or more off it.
			close = Math.max(0, 1 - Math.abs(onIt - under) / BED_CLOSE);
			double ahead = shoal.river.bedAt(swimmer.x + swimmer.headX * BED_LOOK, swimmer.y + swimmer.headY * BED_LOOK);
			double behind = shoal.river.bedAt(swimmer.x - swimmer.headX * BED_LOOK, swimmer.y - swimmer.headY * BED_LOOK);
			bedTip = Math.toDegrees(Math.atan2(behind - ahead, 2 * BED_LOOK)) * close;
			// Right side down where the bed is deeper on the right.
			double right = shoal.river.bedAt(swimmer.x + swimmer.headY * BED_LOOK, swimmer.y - swimmer.headX * BED_LOOK);
			double left = shoal.river.bedAt(swimmer.x - swimmer.headY * BED_LOOK, swimmer.y + swimmer.headX * BED_LOOK);
			bedBank = Math.toDegrees(Math.atan2(right - left, 2 * BED_LOOK)) * LOBSTER_ROLL * close;
		}
		double height = swimmer.leapHeight;
		double below = leapAge < 0 ? under : leapDepth(leapAge, under, height);
		swimmer.fish.setZ((int) Math.round(swimmer.surface + below));
		double leapTip = 0;
		if (leapAge >= 0)
		{
			// Along its way: how far it rises next client tick against how far it goes along.
			double rises = below - leapDepth(leapAge + 1, under, height);
			double along = Math.max(1, leapSpeed(swimmer.swimming, leapAge));
			double way = Math.toDegrees(Math.atan2(rises, along));
			// Coming down, steeper.
			leapTip = way >= 0 ? Math.min(LEAP_PITCH, way) : Math.max(-LEAP_PITCH, way * LEAP_DIVE_TILT);
		}
		swimmer.leapTip += (leapTip - swimmer.leapTip) * LEAP_TIP_EASE;
		leapTip = swimmer.leapTip;
		// Tip with the water's slope and bob; only at full size.
		double tip = swimmer.slope + leapTip + swimmer.depthTip
			- (look.rise > 0 && bobAt >= 0 ? look.tip / 100.0 * BOB_PITCH * Perspective.SINE[bobAt] / 65536 : 0);
		// Lobsters near the bed take its slope instead, blended in as they near it.
		tip = onBed ? bedTip + (1 - close) * (tip + swimmer.lobsterTip) : tip;
		// Only at full size, so growing and shrinking fish make no tilted models; rolled at most 75 degrees.
		double step = FishModels.pitchStep(swimmer.item);
		boolean tilts = swimmer.wantStep == swimmer.steps;
		int pitch = tilts && !swimmer.tuned ? (int) Math.round(tip / step) : 0;
		int most = (int) (75 / step);
		// A tuned kind tips only with the water's slope and through a leap, and then neither wags nor leans.
		SeaTuning.Tune tune = swimmer.tuned ? swimmer.tune : null;
		int tipped = (int) Math.round((swimmer.slope + leapTip) / step);
		if (tilts && tune != null && (swimmer.leapingSince >= 0 || tipped != 0))
		{
			pitch = tipped;
			tune = null;
		}
		int bank = onBed && tilts ? Math.max(-most, Math.min(most, (int) Math.round(bedBank / step)))
			: tilts && tune != null ? tune.bank(swimmer.item, swimmer.lean) : 0;
		// Wiggle frame, as at sea; or for full-size tuned kinds, their tail's pose.
		int frame = tilts && swimmer.wiggles ? (int) swimmer.wiggle
			: tilts && tune != null ? tune.frame(swimmer.wag,
			Math.max(pace, tune.inlandWag * (1 - swimmer.calm * (1 - PAUSE_WAG))), swimmer.headBend) : 0;
		if (pitch != swimmer.pitch || bank != swimmer.bank || frame != swimmer.frame || swimmer.wantStep != swimmer.step)
		{
			// Use only made models; queue a missing one and keep the current model meanwhile.
			int size = size(swimmer.item, swimmer.wantStep);
			Model model = models.made(swimmer.item, size, pitch, bank, frame);
			if (model != null)
			{
				swimmer.fish.setModel(model);
				swimmer.pitch = pitch;
				swimmer.bank = bank;
				swimmer.frame = frame;
				swimmer.step = swimmer.wantStep;
			}
			else
			{
				models.queue(swimmer.item, size, pitch, bank, frame, true);
			}
		}
	}

	/**
	 * Takes a shoal's fish and dead body out of the world.
	 */
	private static void hide(Shoal shoal)
	{
		shoal.fish.forEach(swimmer -> swimmer.fish.setActive(false));
		shoal.bodies.forEach(body -> body.object.setActive(false));
		shoal.splashes.forEach(splash -> splash.setActive(false));
	}

	/**
	 * Water height at a place, ignoring bridges above it.
	 */
	int waterHeight(int x, int y, int plane)
	{
		WorldView view = client.getTopLevelWorldView();
		int[][][] heights = view == null ? null : view.getTileHeights();
		int tileX = x >> 7;
		int tileY = y >> 7;
		if (heights == null || tileX < 0 || tileY < 0 || tileX + 1 >= heights[plane].length
			|| tileY + 1 >= heights[plane][tileX].length)
		{
			return 0;
		}
		int[][] h = heights[plane];
		int inX = x & 127;
		int inY = y & 127;
		int south = inX * h[tileX + 1][tileY] + (128 - inX) * h[tileX][tileY] >> 7;
		int north = inX * h[tileX + 1][tileY + 1] + (128 - inX) * h[tileX][tileY + 1] >> 7;
		return (128 - inY) * south + inY * north >> 7;
	}

	/**
	 * Ground height at a place across the tile's two triangles as drawn (split from its south-east corner to its
	 * north-west one), ignoring bridges above it.
	 */
	private int groundHeight(int x, int y, int plane)
	{
		WorldView view = client.getTopLevelWorldView();
		int[][][] heights = view == null ? null : view.getTileHeights();
		int tileX = x >> 7;
		int tileY = y >> 7;
		if (heights == null || tileX < 0 || tileY < 0 || tileX + 1 >= heights[plane].length
			|| tileY + 1 >= heights[plane][tileX].length)
		{
			return 0;
		}
		int[][] h = heights[plane];
		double tx = (x & 127) / 128.0;
		double ty = (y & 127) / 128.0;
		int sw = h[tileX][tileY];
		int se = h[tileX + 1][tileY];
		int nw = h[tileX][tileY + 1];
		int ne = h[tileX + 1][tileY + 1];
		double height = tx + ty <= 1 ? sw + (se - sw) * tx + (nw - sw) * ty
			: ne + (nw - ne) * (1 - tx) + (se - ne) * (1 - ty);
		return (int) Math.round(height);
	}

	/**
	 * Sets whether the water is see-through (117 HD), for fish made from now on.
	 */
	void setSeeThrough(boolean seeThrough)
	{
		this.seeThrough = seeThrough;
	}

	/**
	 * Sets whether river fish, and lake and shore fish, are shown, for rivers and lakes mapped from now on.
	 */
	void setShown(boolean rivers, boolean freeRoam)
	{
		riversShown = rivers;
		freeRoamShown = freeRoam;
	}

	/**
	 * Sets how fish swim, for shoals made from now on: in groups, each on its own, or only at the spot being fished.
	 */
	void setSwimming(RiverSwimming swimming)
	{
		schooled = swimming != RiverSwimming.RANDOM;
		onlyAtSpot = swimming == RiverSwimming.ONLY_AT_SPOT;
	}

	/**
	 * Sets how many river fish there are, 25-125%: 50% gives twice the spacing, so half the fish.
	 */
	void setAmount(int percent)
	{
		spacingScale = 100.0 / percent;
	}

	/**
	 * Sets how many lake fish there are, 25-125%: 50% gives half the fish.
	 */
	void setLakeAmount(int percent)
	{
		lakeSpacingScale = 100.0 / percent;
	}

	/**
	 * After a map load: keeps each river and lake, and its fish, moving them to the new scene coordinates; one whose
	 * map no longer fits in the loaded scene is mapped again for what's loaded, keeping the fish still on it.
	 */
	void reload(WorldView view)
	{
		long started = System.nanoTime();
		reloadTimed(view);
		probe.mapped("Map load, moving rivers", msSince(started), null);
	}

	private void reloadTimed(WorldView view)
	{
		int cycle = client.getGameCycle();
		unmappable.clear();
		// Rivers and lakes being mapped start again, in the new scene's coordinates.
		for (Opening opening : openings)
		{
			opening.mapping = new Mapping(view, opening.mapping.route, opening.mapping.plane);
			opening.mapped = false;
		}
		for (Iterator<Shoal> all = shoals.iterator(); all.hasNext(); )
		{
			Shoal shoal = all.next();
			River river = shoal.river;
			shoal.remapping = null;
			int dx = (shoal.baseX - view.getBaseX()) * 128;
			int dy = (shoal.baseY - view.getBaseY()) * 128;
			int across = river.width * CELL;
			int up = river.height * CELL;
			shift(shoal, dx, dy);
			shoal.baseX = view.getBaseX();
			shoal.baseY = view.getBaseY();
			// A map that no longer fits the loaded scene is mapped again for what's loaded now; one that fits is only
			// moved, and walking maps more of it as needed.
			if ((river.x0 < 0 || river.y0 < 0 || river.x0 + across > view.getSizeX() * 128
				|| river.y0 + up > view.getSizeY() * 128) && !remap(view, shoal))
			{
				hide(shoal);
				all.remove();
				shoalGone = true;
				continue;
			}
			for (Swimmer swimmer : shoal.fish)
			{
				swimmer.fish.setActive(false);
				swimmer.fish.setLocation(new LocalPoint((int) swimmer.x, (int) swimmer.y, shoal.worldView), shoal.plane);
				if (swimmer.shown)
				{
					place(shoal, swimmer, cycle);
					swimmer.fish.setActive(true);
				}
			}
			// Placed again on their next move.
			shoal.bodies.forEach(body -> body.object.setActive(false));
		}
	}

	/**
	 * Maps a shoal again for the loaded scene, its fish carrying on where they are: those off the new map go, the
	 * rest pick up their place along the new path, and the circles are placed again. Returns false if it can't.
	 */
	boolean remap(WorldView view, Shoal shoal)
	{
		long started = System.nanoTime();
		boolean mapped = remapTimed(view, shoal);
		probe.mapped(label(shoal.route) + " remap", msSince(started), null);
		return mapped;
	}

	private boolean remapTimed(WorldView view, Shoal shoal)
	{
		// Replaces any being made a step a tick.
		shoal.remapping = null;
		Mapping mapping = new Mapping(view, shoal.route, shoal.plane);
		if (mapping.all() == null)
		{
			return false;
		}
		swapIn(shoal, mapping);
		return true;
	}

	/**
	 * Puts a shoal on its new map, its fish carrying on where they are: those off it go, the rest pick up their place
	 * along the new path, and the circles are placed again.
	 */
	private void swapIn(Shoal shoal, Mapping mapping)
	{
		River river = mapping.river;
		List<double[]> spawns = mapping.spawns;
		// Where each body is now, on the old path.
		List<double[]> bodiesAt = new ArrayList<>();
		for (Body body : shoal.bodies)
		{
			shoal.river.at(body.s, point);
			bodiesAt.add(new double[]{point[0], point[1]});
		}
		List<Branch> oldBranches = shoal.river.branches;
		shoal.river = river;
		shoal.travelling = fishCount(shoal.route, river, shoal.lake);
		shoal.mappedAround = playerTile();
		if (shoal.lake)
		{
			shoal.spawns = spawns.toArray(new double[0][]);
		}
		// Bodies still on the water keep their place on the new path; the rest go.
		for (int k = shoal.bodies.size() - 1; k >= 0; k--)
		{
			Body body = shoal.bodies.get(k);
			double[] at = bodiesAt.get(k);
			if (!shoal.lake && river.isWater(at[0], at[1]))
			{
				body.s = river.nearest(at[0], at[1]);
			}
			else
			{
				body.object.setActive(false);
				shoal.bodies.remove(k);
			}
		}
		// Circles placed again on the new map, by their spots.
		Map<Circle, Circle> moved = new LinkedHashMap<>();
		List<NPC> spots = new ArrayList<>(shoal.circles.keySet());
		Map<NPC, Circle> old = new LinkedHashMap<>(shoal.circles);
		shoal.circles.clear();
		for (NPC spot : spots)
		{
			LocalPoint at = tileOf(spot);
			if (at != null)
			{
				attach(shoal, spot, at);
				moved.put(old.get(spot), shoal.circles.get(spot));
			}
		}
		for (Iterator<Swimmer> it = shoal.fish.iterator(); it.hasNext(); )
		{
			Swimmer swimmer = it.next();
			if (!river.isWater(swimmer.x, swimmer.y))
			{
				ungroup(swimmer);
				swimmer.fish.setActive(false);
				it.remove();
				continue;
			}
			if (!shoal.lake)
			{
				swimmer.s = river.nearest(swimmer.x, swimmer.y);
				// On a side channel: the same one, mapped again, if it's still in.
				int index = swimmer.branch == null ? -1 : oldBranches.indexOf(swimmer.branch);
				swimmer.branch = index >= 0 && index < river.branches.size() ? river.branches.get(index) : null;
				if (swimmer.branch != null)
				{
					swimmer.branchS = swimmer.branch.line.nearest(swimmer.x, swimmer.y);
					swimmer.s = swimmer.branch.toMain(swimmer.branchS);
				}
			}
			swimmer.passing = null;
			swimmer.circle = swimmer.circle == null ? null : moved.get(swimmer.circle);
			swimmer.bound = swimmer.bound == null ? null : moved.get(swimmer.bound);
			swimmer.decided.clear();
			for (Circle circle : shoal.circles.values())
			{
				if (!shoal.lake && swimmer.s > circle.along - JOIN_BEFORE && swimmer.circle != circle)
				{
					swimmer.decided.add(circle);
				}
			}
		}
		// Newly loaded stretches get their fish now, not only as fish swim down to them.
		if (!shoal.lake)
		{
			shoal.spacing = riverSpacing(shoal.route);
			updateWindow(shoal);
			// Queued places are along the old path.
			shoal.toFill.clear();
			fillGaps(shoal, FishRandom.SHARED);
		}
	}

	/**
	 * Moves everything a shoal keeps in scene coordinates by some local units.
	 */
	private static void shift(Shoal shoal, int dx, int dy)
	{
		if (dx == 0 && dy == 0)
		{
			return;
		}
		// Splashes are brief: just gone.
		shoal.splashes.forEach(splash -> splash.setActive(false));
		shoal.splashes.clear();
		River river = shoal.river;
		List<River> ways = new ArrayList<>();
		ways.add(river);
		river.branches.forEach(branch -> ways.add(branch.line));
		for (River way : ways)
		{
			way.x0 += dx;
			way.y0 += dy;
			for (int k = 0; way.pathX != null && k < way.pathX.length; k++)
			{
				way.pathX[k] += dx;
				way.pathY[k] += dy;
			}
		}
		// Worked out again when next drawn.
		river.banks = null;
		river.roomEdge = null;
		for (int k = 0; shoal.spawns != null && k < shoal.spawns.length; k++)
		{
			shoal.spawns[k][0] += dx;
			shoal.spawns[k][1] += dy;
		}
		for (Circle circle : shoal.circles.values())
		{
			circle.x += dx;
			circle.y += dy;
		}
		Set<Group> groups = new LinkedHashSet<>();
		for (Swimmer swimmer : shoal.fish)
		{
			swimmer.surface = Integer.MIN_VALUE;
			swimmer.x += dx;
			swimmer.y += dy;
			swimmer.targetX += dx;
			swimmer.targetY += dy;
			swimmer.goalX += dx;
			swimmer.goalY += dy;
			if (shoal.lake)
			{
				swimmer.s += dx;
			}
			if (swimmer.group != null && groups.add(swimmer.group))
			{
				swimmer.group.goalX += dx;
				swimmer.group.goalY += dy;
				swimmer.group.middleAt = -1;
			}
		}
		for (Body body : shoal.bodies)
		{
			body.x += dx;
			body.y += dy;
		}
	}

	/**
	 * A river or lake's name, for the log and the debug panel, from its baked file's name if it has one.
	 */
	String label(WorldPoint[] route)
	{
		String name = NAMES.get(route[0]);
		if (name == null)
		{
			return (!isLake(route) ? "River " : bakedKind(route[0]).equals("sea") ? "Shore " : "Lake ") + route[0].getX()
				+ "," + route[0].getY();
		}
		name = name.replace('-', ' ')
			+ (isLake(route) && !name.startsWith("lake") && !name.startsWith("shore") ? " lake" : "");
		return Character.toUpperCase(name.charAt(0)) + name.substring(1);
	}

	/**
	 * Milliseconds since a System.nanoTime().
	 */
	private static double msSince(long started)
	{
		return (System.nanoTime() - started) / 1e6;
	}

	/**
	 * Removes every fish.
	 */
	void clear()
	{
		riverSpots.clear();
		unmappable.clear();
		openings.clear();
		toAttach.clear();
		// Ring settings may have changed.
		ringPlaces.clear();
		shoals.forEach(RiverSpotFish::hide);
		shoals.clear();
	}

}
