package com.livelyfishingspots;

import java.lang.ref.SoftReference;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import net.runelite.api.Client;
import net.runelite.api.ItemComposition;
import net.runelite.api.Model;
import net.runelite.api.ModelData;
import net.runelite.api.gameval.ItemID;

/**
 * Fish looks and their models, built from item models, cached while a fish of the kind is in sight.
 */
final class FishModels
{
	// 1 or -1: which way up an item model, lying on its side, is stood.
	private static final int UPRIGHT = 1;
	// Tip step in degrees; a model is made per step, since placed models only turn about upright.
	static final double PITCH_STEP = 5;
	// Lobsters and dark crabs, tilting and rolling with 117 HD's bed, come in coarser steps, so fewer models are made;
	// dark crabs (big models) coarser still.
	private static final double BED_PITCH_STEP = 7.5;
	private static final double CRAB_PITCH_STEP = 10;

	// Slices used to straighten a model.
	private static final int STRAIGHTEN_SLICES = 20;
	// Most queued models made per client tick.
	private static final int MAKE_PER_TICK = 2;

	// Kinds whose models are reshaped by their look.
	static final Set<Integer> RESHAPED = Set.of(ItemID.RAW_SWORDFISH, ItemID.TBWT_RAW_KARAMBWAN,
		ItemID.RAW_SHARK, ItemID.RAW_MARLIN);
	// Wiggle frames made for swept arms, and waves along an arm.
	static final int WIGGLE_FRAMES = 4;
	private static final double WIGGLE_WAVES = 1.2;
	// Kinds whose item model is a relief facing one way, given a mirrored back.
	private static final Set<Integer> ONE_SIDED = Set.of(ItemID.HUNTING_RAW_FISH_SPECIAL, ItemID.BRUT_SPAWNING_TROUT,
		ItemID.BRUT_SPAWNING_SALMON, ItemID.BRUT_STURGEON, ItemID.RAW_LOBSTER, ItemID.TBWT_RAW_KARAMBWANJI);
	// Their depth from the back, percent, by kind; 50 if none (the debug plugin may tune it).
	static final Map<Integer, Integer> ONE_SIDED_DEPTH = new HashMap<>(Map.of(ItemID.BRUT_SPAWNING_TROUT, 100,
		ItemID.BRUT_SPAWNING_SALMON, 100, ItemID.RAW_LOBSTER, 40));
	// Kinds squashed side to side, percent of their width (the debug plugin may tune it).
	static final Map<Integer, Integer> THICKNESS = new HashMap<>(Map.of(ItemID.RAW_SHARK, 55, ItemID.BURNT_GIANT_KRILL, 70,
		ItemID.RAW_HADDOCK, 70, ItemID.RAW_YELLOWFIN, 70, ItemID.RAW_HALIBUT, 70, ItemID.RAW_BLUEFIN, 70, ItemID.RAW_MARLIN, 70));
	// Kinds that keep their untipped height when tipped, so a long nose doesn't lift out.
	private static final Set<Integer> KEEP_HEIGHT = Set.of(ItemID.RAW_SWORDFISH);
	// Hue range (of 64) and least saturation (of 8) counted as green, never lightened.
	private static final int[] GREEN_HUES = {14, 30};
	private static final int GREEN_SATURATION = 2;

	// Share of the length either side of a joint the bend eases over.
	private static final double JOINT_EASE = 0.08;
	// Kinds folded into a V at their joint, bending about the fold.
	private static final Set<Integer> FOLDED = Set.of(ItemID.RAW_SHARK, ItemID.RAW_MARLIN);
	// Sailing shoal kinds drawn arched, bent straight in turn: joint (percent along), bend (degrees), joint 2, bend 2,
	// joint 3, bend 3.
	static final Map<Integer, int[]> SHOAL_BENDS = new HashMap<>(Map.of(ItemID.RAW_MARLIN,
		new int[]{62, 37, 48, 28, 34, 41}));
	// And the tail fin's lower lobe swung back about the tail's root, then the fin squashed towards the centreline:
	// root (percent along), swing (degrees), fin height (percent).
	static final Map<Integer, int[]> SHOAL_LOBES = new HashMap<>(Map.of(ItemID.RAW_MARLIN, new int[]{64, 6, 86}));
	// Where a tail bend (wag and turns) starts, percent of the length from the head; others 50.
	static final Map<Integer, Integer> WAG_FROM = new HashMap<>(Map.of(ItemID.RAW_MARLIN, 35, ItemID.RAW_SHARK, 35,
		ItemID.RAW_SWORDFISH, 30));

	/**
	 * How one kind looks and moves. Angles in degrees, distances in local units, shares in percent.
	 * <ul>
	 * <li>roll, tilt: rolled up off its side (90 upright), then tilted head up</li>
	 * <li>size, sizeSpread: percent of the item's size, and how much smaller a fish may be</li>
	 * <li>sink, rise: depth below the water, and bob height</li>
	 * <li>pivot: how far ahead of its middle it wags about</li>
	 * <li>turn, spin: turn to face its way; spin in degrees a second (0 none)</li>
	 * <li>room, roomRange, roomEase: room kept from nearby fish, from how far, and spring strength</li>
	 * <li>dipEvery, dipDepth, dipMillis: seconds between dips on average, extra depth, duration</li>
	 * <li>lightest: least face lightness, of 127</li>
	 * <li>straighten, stretch: straightening of a bent model, and length</li>
	 * <li>joint, bend, joint2, bend2, tailSize: two joints along the length, their bends, and the size
	 * past the second</li>
	 * <li>tipPivot: how far ahead of its middle it tips about</li>
	 * <li>tipPivotUp: how far above its middle it tips about (optional, 0 if left out)</li>
	 * <li>pace, surge: share of its lane's speed and surge</li>
	 * <li>sweep, sweepBody, wiggle, wiggleRate: arms swept back, body share left alone, arm wave and
	 * frames a second</li>
	 * <li>uncurl, curlCentre, finSize: unrolling a curled model, its centre shift (less 50), loose
	 * piece size</li>
	 * <li>depthRange: most extra depth per fish</li>
	 * <li>wag, tip: percent of WAG, and of BOB_PITCH and DIP_PITCH</li>
	 * </ul>
	 */
	static final class Look
	{
		final int roll;
		final int tilt;
		final int size;
		final int sizeSpread;
		final int sink;
		final int rise;
		final int pivot;
		final int turn;
		final int spin;
		final int room;
		final int roomRange;
		final int roomEase;
		final int dipEvery;
		final int dipDepth;
		final int dipMillis;
		final int lightest;
		final int wag;
		final int tip;
		final int straighten;
		final int stretch;
		final int joint;
		final int bend;
		final int tipPivot;
		final int tipPivotUp;
		final int pace;
		final int surge;
		final int sweep;
		final int sweepBody;
		final int wiggle;
		final int wiggleRate;
		final int depthRange;
		final int uncurl;
		final int curlCentre;
		final int finSize;
		final int joint2;
		final int bend2;
		final int tailSize;

		// Its values in the order above, for tuning one of them.
		private final int[] values;

		private Look(int[] values)
		{
			this.values = values.clone();
			roll = values[0];
			tilt = values[1];
			size = values[2];
			sizeSpread = values[3];
			sink = values[4];
			rise = values[5];
			pivot = values[6];
			turn = values[7];
			spin = values[8];
			room = values[9];
			roomRange = values[10];
			roomEase = values[11];
			dipEvery = values[12];
			dipDepth = values[13];
			dipMillis = values[14];
			lightest = values[15];
			wag = values[16];
			tip = values[17];
			straighten = values[18];
			stretch = values[19];
			joint = values[20];
			bend = values[21];
			tipPivot = values[22];
			tipPivotUp = values.length > 36 ? values[36] : 0;
			pace = values[23];
			surge = values[24];
			sweep = values[25];
			sweepBody = values[26];
			wiggle = values[27];
			wiggleRate = values[28];
			depthRange = values[29];
			uncurl = values[30];
			curlCentre = values[31];
			finSize = values[32];
			joint2 = values[33];
			bend2 = values[34];
			tailSize = values[35];
		}
	}

	// Each kind's look, values in Look's order. Untuned kinds use the anglerfish's.
	private static final Look ANGLERFISH = new Look(new int[]{90, 46, 50, 17, 30, 8, 16, 0, 0, 40, 60, 30, 10, 10, 1500,
		0, 100, 0, 0, 100, 50, 0, 0, 100, 100, 0, 35, 0, 6, 200, 0, 50, 100, 0, 0, 100});
	private static final Look SHRIMP = new Look(new int[]{0, 5, 35, 17, 50, 20, 16, 126, 300, 40, 60, 30, 1, 10, 1500,
		0, 0, 100, 0, 100, 50, 0, 0, 100, 100, 0, 35, 0, 6, 0, 0, 50, 100, 0, 0, 100});
	// Shore shrimps and anchovies: one shrimp from the shrimp model, anchovies tinted blue. Giant krill item ids, as
	// stand-ins, keep their looks and models apart from the sea's.
	static final int SHORE_SHRIMP = ItemID.RAW_GIANT_KRILL;
	static final int SHORE_ANCHOVIES = ItemID.GIANT_KRILL;
	// Sailing shoal giant krill: the raw giant krill model, under the burnt one's id.
	static final int SHOAL_KRILL = ItemID.BURNT_GIANT_KRILL;
	// The Sailing fish models lie flat at a slant: turned about the vertical first (degrees), head along -x like
	// the cod's.
	static final Map<Integer, Integer> PRE_TURN = new HashMap<>(Map.of(SHOAL_KRILL, -45, ItemID.RAW_HADDOCK, -45,
		ItemID.RAW_YELLOWFIN, -50, ItemID.RAW_HALIBUT, -50, ItemID.RAW_BLUEFIN, -50, ItemID.RAW_MARLIN, 24));
	// Sailing shoal fish: leaning in coarser steps, and their tails bent sideways (wagging and through turns) in steps
	// of TAIL_STEP degrees at the tip, the step held in a model's frame (0 to 7 one way, 8 to 15 for -8 to -1).
	static final Set<Integer> SHOAL_KINDS = PRE_TURN.keySet();
	static final int TAIL_STEP = 5;
	// Giant krill, small and many, bend theirs in coarser steps and never lean, to keep their models few.
	private static final int KRILL_TAIL_STEP = 10;
	// Sharks and swordfish bend their tails like the shoal fish, never tipped: wag up to BENDER_WAG degrees at full
	// pace in BENDER_POSES poses a beat, plus their turn bend, in TAIL_STEPs up to BENDER_MOST (tuning spinners).
	static final Set<Integer> TAIL_BENDERS = Set.of(ItemID.RAW_SHARK, ItemID.RAW_SWORDFISH);
	// Kinds whose bodies ripple in a wave instead (sea spot tuning), by item: see setWaves. Their poses are model
	// frames from WAVE_FRAME on.
	static final int WAVE_FRAME = 16;
	// A sea spot fish's head bends into its turn: HEAD_STEP-degree steps up to HEAD_MOST, held in a frame's bits from
	// HEAD_SHIFT (as tail steps are), its front HEAD_FROM of its length bending.
	private static final int HEAD_SHIFT = 5;
	private static final int HEAD_STEP = 5;
	private static final int HEAD_MOST = 7;
	private static final double HEAD_FROM = 0.5;
	private static volatile Map<Integer, double[]> waves = Map.of();
	// Least lightness by kind (sea spot tuning), over its look's.
	private static final Map<Integer, Integer> LIGHTEST = new HashMap<>();
	// Kinds lit as NPCs and players are (mostly from above) rather than as items (sea spot tuning): ambient,
	// contrast and the light's way.
	private static final Set<Integer> NPC_LIT = new HashSet<>();
	private static final int NPC_AMBIENT = 64;
	private static final int NPC_CONTRAST = 850;
	private static final int[] NPC_LIGHT = {-30, -50, -30};
	static double BENDER_WAG = 20;
	static double BENDER_TURN = 20;
	private static final int BENDER_POSES = 8;
	static final int BENDER_MOST = 7;
	// Their lean into turns: degrees per speed times turn (per client tick, left turns positive), at most
	// BENDER_LEAN_MOST, eased BENDER_LEAN_EASE a client tick, in pitchStep() steps (tuning spinner for the first).
	static double BENDER_LEAN = 85;
	private static final double BENDER_LEAN_MOST = 20;
	private static final double BENDER_LEAN_EASE = 0.1;
	// Giant krill (shore shrimps and anchovies).
	private static final Look KRILL = new Look(new int[]{90, -75, 25, 17, 50, 0, 16, 90, 0, 40, 60, 30, 7, 0, 1500,
		0, 0, 100, 0, 100, 50, 0, 0, 100, 100, 0, 35, 0, 6, 0, 0, 50, 100, 0, 0, 100});
	private static final Look SARDINE =new Look(new int[]{90, 0, 30, 17, 5, 4, 16, -90, 0, 40, 60, 30, 10, 10, 1500,
		30, 100, 100, 0, 100, 50, 0, 0, 100, 100, 0, 35, 0, 6, 0, 0, 50, 100, 0, 0, 100});
	private static final Look HERRING = new Look(new int[]{-90, 0, 45, 17, 10, 3, 16, -90, 0, 40, 60, 30, 3, 15, 1500,
		35, 100, 100, 0, 100, 50, 0, 0, 100, 100, 0, 35, 0, 6, 0, 0, 50, 100, 0, 0, 100});
	private static final Look BASS = new Look(new int[]{-90, 0, 45, 17, 17, 3, 30, -90, 0, 40, 60, 30, 8, 15, 2500,
		30, 100, 100, 0, 100, 50, 0, 0, 80, 80, 0, 35, 0, 6, 0, 0, 50, 100, 0, 0, 100});
	private static final int[] COD_VALUES = {-90, 0, 35, 17, 12, 6, 16, -90, 0, 40, 60, 30, 10, 7, 1500,
		50, 100, 100, 0, 100, 50, 0, 0, 100, 100, 0, 35, 0, 6, 0, 0, 50, 100, 0, 0, 100};
	private static final Look COD = new Look(COD_VALUES);
	// Trout, salmon and pike: the cod's, smaller and shallower.
	private static final int[] RIVER_VALUES = {-90, 0, 30, 17, 8, 3, 16, -90, 0, 40, 60, 30, 20, 7, 1500,
		50, 100, 100, 0, 100, 50, 0, 0, 100, 100, 0, 35, 0, 6, 0, 0, 50, 100, 0, 0, 100};
	private static final Look TROUT = riverLook(26, 8);
	private static final Look SALMON = riverLook(28, 8);
	private static final Look PIKE = riverLook(30, 9);
	// Leaping fish: the river look, tilted level (their models leap); trout and salmon face the other way.
	private static final Look LEAPING_TROUT = riverLook(45, 11, -39, 180, 100);
	private static final Look LEAPING_SALMON = riverLook(39, 15, -40, 180, 100);
	// The sturgeon slower too.
	private static final Look STURGEON = riverLook(60, 15, -52, -90, 70);
	// Rainbow fish: smaller, nearer the surface, stretched longer.
	private static final Look RAINBOW = new Look(new int[]{-90, 0, 17, 17, 6, 3, 16, -90, 0, 40, 60, 30, 3, 7, 1500,
		7, 100, 100, 0, 150, 50, 0, 0, 100, 100, 0, 35, 0, 6, 0, 0, 50, 100, 0, 0, 100});
	// Looks from the debug plugin's tuning spinners, by item, overriding LOOKS; none in the plugin itself.
	private static final Map<Integer, Look> TUNED = new HashMap<>();
	private static final Map<Integer, Look> LOOKS = Map.ofEntries(
		Map.entry(ItemID.RAW_ANGLERFISH, ANGLERFISH),
		Map.entry(ItemID.RAW_MONKFISH, new Look(new int[]{0, 0, 55, 17, 15, 6, 16, -42, 0, 40, 60, 30, 10, 10, 1500,
			0, 100, 0, 0, 100, 50, 0, 0, 100, 100, 0, 35, 0, 6, 250, 0, 50, 100, 0, 0, 100})),
		Map.entry(ItemID.TBWT_RAW_KARAMBWAN, new Look(new int[]{0, 12, 70, 17, 9, 0, 16, -90, 0, 40, 60, 30, 10, 0,
			1500, 0, 100, 100, 0, 110, 13, 37, -13, 50, 25, 100, 33, 17, 6, 250, 0, 50, 100, 0, 0, 100})),
		Map.entry(ItemID.RAW_SHRIMP, SHRIMP),
		Map.entry(ItemID.RAW_ANCHOVIES, SHRIMP),
		Map.entry(SHORE_SHRIMP, KRILL),
		Map.entry(SHORE_ANCHOVIES, KRILL),
		Map.entry(ItemID.RAW_SARDINE, SARDINE),
		// Karambwanji: the item model is one side of a fish lying flat (given a back), belly fins on its +z side.
		Map.entry(ItemID.TBWT_RAW_KARAMBWANJI, new Look(new int[]{-90, 15, 18, 17, 5, 4, 16, -90, 0, 40, 60, 30, 10, 10, 1500,
			30, 100, 100, 0, 100, 50, 0, 0, 100, 100, 0, 35, 0, 6, 0, 0, 50, 100, 0, 0, 100})),
		Map.entry(ItemID.RAW_HERRING, HERRING),
		Map.entry(ItemID.RAW_MACKEREL, new Look(new int[]{-90, 0, 30, 17, 10, 6, 16, -90, 0, 40, 60, 30, 10, 12, 1500,
			25, 100, 100, 0, 100, 50, 0, 0, 90, 105, 0, 35, 0, 6, 0, 0, 50, 100, 0, 0, 100})),
		Map.entry(ItemID.RAW_COD, COD),
		Map.entry(ItemID.RAW_TROUT, TROUT),
		Map.entry(ItemID.RAW_SALMON, SALMON),
		Map.entry(ItemID.RAW_PIKE, PIKE),
		Map.entry(ItemID.HUNTING_RAW_FISH_SPECIAL, RAINBOW),
		Map.entry(ItemID.BRUT_SPAWNING_TROUT, LEAPING_TROUT),
		Map.entry(ItemID.BRUT_SPAWNING_SALMON, LEAPING_SALMON),
		Map.entry(ItemID.BRUT_STURGEON, STURGEON),
		Map.entry(ItemID.RAW_LOBSTER, new Look(new int[]{0, 0, 45, 17, 30, 3, 0, -90, 0, 40, 60, 30, 30, 0, 1500,
			35, 0, 100, 0, 100, 50, 0, 0, 50, 50, 0, 35, 0, 6, 0, 0, 50, 100, 0, 0, 100})),
		Map.entry(ItemID.RAW_DARK_CRAB, new Look(new int[]{0, 0, 40, 17, 30, 3, 0, -90, 0, 40, 60, 30, 30, 0, 1500,
			35, 0, 100, 0, 100, 50, 0, 0, 50, 50, 0, 35, 0, 6, 0, 0, 50, 100, 0, 0, 100})),
		Map.entry(ItemID.RAW_TUNA, BASS),
		Map.entry(ItemID.RAW_SWORDFISH, new Look(new int[]{-90, 22, 45, 17, 16, 2, 25, -90, 0, 40, 60, 30, 10, 10, 1500,
			35, 100, 100, 0, 120, 66, 80, -10, 100, 100, 0, 35, 0, 6, 0, 0, 50, 100, 0, 0, 100})),
		Map.entry(ItemID.RAW_BASS, BASS),
		// Sailing shoal fish, from the cod's look: turned head along -x first (PRE_TURN).
		Map.entry(SHOAL_KRILL, shoalLook(-90, 26, 8, 25)),
		Map.entry(ItemID.RAW_HADDOCK, shoalLook(-90, 35, 10, 25)),
		Map.entry(ItemID.RAW_YELLOWFIN, shoalLook(-90, 45, 14, 20)),
		Map.entry(ItemID.RAW_HALIBUT, shoalLook(0, 45, 12, 20)),
		Map.entry(ItemID.RAW_BLUEFIN, shoalLook(-90, 55, 16, 30)),
		Map.entry(ItemID.RAW_MARLIN, shoalLook(ItemID.RAW_MARLIN, -90, -25, 60, 16, 25)),
		Map.entry(ItemID.RAW_SHARK, new Look(new int[]{-90, 37, 67, 30, 29, 3, 45, -90, 0, 40, 60, 30, 3, 17, 2500,
			10, 60, 0, 5, 85, 54, 98, 0, 40, 75, 0, 0, 0, 6, 0, 15, 81, 55, 80, 36, 200})));

	// Kinds whose every face takes this hue (0 to 63).
	private static final Map<Integer, Integer> HUES = Map.of(SHORE_ANCHOVIES, 42);

	// Made models, by item, size, tip and frame. Held softly: when memory runs low the JVM drops those no fish is
	// wearing before it would run out, and they're made again when next wanted.
	private final Map<Long, Held> models = new HashMap<>();
	// The last models made, held firmly so a fish waiting for one always gets it before the JVM can drop it.
	private static final int RECENT_HELD = 32;
	private final Map<Long, Model> recent = new LinkedHashMap<>()
	{
		@Override
		protected boolean removeEldestEntry(Map.Entry<Long, Model> eldest)
		{
			return size() > RECENT_HELD;
		}
	};

	// Models no fish has asked for in MODEL_IDLE client ticks (30 s) are dropped, checked every MODEL_SWEEP.
	private static final int MODEL_IDLE = 1500;
	private static final int MODEL_SWEEP = 250;
	private int tick;

	/**
	 * A made model, held softly, with the client tick it was last asked for.
	 */
	private static final class Held extends SoftReference<Model>
	{
		private int used;

		Held(Model model, int used)
		{
			super(model);
			this.used = used;
		}
	}

	/**
	 * How many models are made and still held, for the debug panel.
	 */
	int count()
	{
		return made().size();
	}

	/**
	 * How many made models each item has still held, for the debug plugin.
	 */
	Map<Integer, Integer> countsByItem()
	{
		Map<Integer, Integer> counts = new HashMap<>();
		models.forEach((key, ref) ->
		{
			if (ref.get() != null)
			{
				counts.merge(itemOf(key), 1, Integer::sum);
			}
		});
		return counts;
	}

	/**
	 * The made models still held, for the debug panel.
	 */
	Collection<Model> made()
	{
		Collection<Model> held = new ArrayList<>();
		for (Held ref : models.values())
		{
			Model model = ref.get();
			if (model != null)
			{
				held.add(model);
			}
		}
		return held;
	}

	/**
	 * A cached model, or null if never made or dropped by the JVM (its entry then removed).
	 */
	private Model cached(long key)
	{
		Held ref = models.get(key);
		Model model = ref == null ? null : ref.get();
		if (ref != null && model == null)
		{
			models.remove(key);
		}
		else if (model != null)
		{
			ref.used = tick;
		}
		return model;
	}

	// Models waiting to be made, and their keys, so none is queued twice.
	private final Deque<int[]> toMake = new ArrayDeque<>();
	private final Set<Long> queued = new HashSet<>();
	// Keys of models that couldn't be made, not tried again until dropped.
	private final Set<Long> failed = new HashSet<>();
	private final Client client;

	FishModels(Client client)
	{
		this.client = client;
	}

	/**
	 * A recoloured copy of a kind's item model.
	 */
	private ModelData loadItem(int item)
	{
		boolean oneShrimp = item == SHORE_SHRIMP || item == SHORE_ANCHOVIES;
		ItemComposition fish = client.getItemDefinition(oneShrimp ? ItemID.RAW_SHRIMP
			: item == SHOAL_KRILL ? ItemID.RAW_GIANT_KRILL : item);
		ModelData model = client.loadModelData(fish.getInventoryModel());
		if (model != null && ONE_SIDED.contains(item))
		{
			model = bothSides(model, ONE_SIDED_DEPTH.getOrDefault(item, 50));
		}
		if (model == null)
		{
			return null;
		}
		model = recolor(model.cloneVertices().cloneColors(), fish.getColorToReplace(), fish.getColorToReplaceWith());
		if (oneShrimp)
		{
			onePiece(model);
		}
		Integer turn = PRE_TURN.get(item);
		if (turn != null)
		{
			turn(model, turn);
		}
		Integer thickness = THICKNESS.get(item);
		if (thickness != null && thickness != 100)
		{
			thinner(model, thickness);
		}
		Integer hue = HUES.get(item);
		short[] colours = model.getFaceColors();
		for (int i = 0; hue != null && colours != null && i < colours.length; i++)
		{
			// 6 bits hue, 3 saturation, 7 lightness: only the hue changes.
			colours[i] = (short) (hue << 10 | colours[i] & 0x3ff);
		}
		return model;
	}

	/**
	 * Keeps only the largest piece (faces joined by shared corners) of a model made of several, like the shrimp model's
	 * shrimps: moved to the middle, the other pieces' corners pulled onto it so their faces vanish.
	 */
	private static void onePiece(ModelData model)
	{
		int vertices = model.getVerticesCount();
		int[] a = model.getFaceIndices1();
		int[] b = model.getFaceIndices2();
		int[] c = model.getFaceIndices3();
		int[] root = new int[vertices];
		for (int v = 0; v < vertices; v++)
		{
			root[v] = v;
		}
		for (int f = 0; f < model.getFaceCount(); f++)
		{
			root[piece(root, b[f])] = piece(root, a[f]);
			root[piece(root, c[f])] = piece(root, a[f]);
		}
		// The piece with the most faces.
		int[] faces = new int[vertices];
		int best = 0;
		for (int f = 0; f < model.getFaceCount(); f++)
		{
			int r = piece(root, a[f]);
			best = ++faces[r] > faces[best] ? r : best;
		}
		float[] x = model.getVerticesX();
		float[] y = model.getVerticesY();
		float[] z = model.getVerticesZ();
		float lowX = Float.MAX_VALUE;
		float highX = -Float.MAX_VALUE;
		float lowZ = Float.MAX_VALUE;
		float highZ = -Float.MAX_VALUE;
		float midY = 0;
		int kept = 0;
		for (int v = 0; v < vertices; v++)
		{
			if (piece(root, v) == best)
			{
				lowX = Math.min(lowX, x[v]);
				highX = Math.max(highX, x[v]);
				lowZ = Math.min(lowZ, z[v]);
				highZ = Math.max(highZ, z[v]);
				midY += y[v];
				kept++;
			}
		}
		float midX = (lowX + highX) / 2;
		float midZ = (lowZ + highZ) / 2;
		midY /= Math.max(1, kept);
		for (int v = 0; v < vertices; v++)
		{
			boolean keep = piece(root, v) == best;
			x[v] = keep ? x[v] - midX : 0;
			y[v] = keep ? y[v] : midY;
			z[v] = keep ? z[v] - midZ : 0;
		}
	}

	/**
	 * Bends a model sideways behind a point (share of its length from the head), the tail tip turned by degrees, the
	 * head end left straight; its head is towards (headX, headZ).
	 */
	private static void bendTail(ModelData model, int degrees, double headX, double headZ, double from)
	{
		int count = model.getVerticesCount();
		float[] x = model.getVerticesX();
		float[] z = model.getVerticesZ();
		boolean longX = spread(x, count) >= spread(z, count);
		float[] length = longX ? x : z;
		float[] across = longX ? z : x;
		// Distance behind the start point grows towards the tail.
		double back = (longX ? headX : headZ) < 0 ? 1 : -1;
		double whole = Math.max(1, spread(length, count));
		double start = back > 0 ? min(length, count) + whole * from : max(length, count) - whole * from;
		double span = Math.max(1, whole * (1 - from));
		double slope = Math.tan(Math.toRadians(degrees)) / (2 * span);
		for (int i = 0; i < count; i++)
		{
			double behind = Math.max(0, (length[i] - start) * back);
			across[i] += (float) (behind * behind * slope);
		}
	}

	/**
	 * Bends a model's front HEAD_FROM sideways, the head tip turned by degrees (the same side as a tail bend of the same
	 * sign, so the two make a curve), the rest left straight; its head is towards (headX, headZ).
	 */
	private static void bendHead(ModelData model, int degrees, double headX, double headZ)
	{
		int count = model.getVerticesCount();
		float[] x = model.getVerticesX();
		float[] z = model.getVerticesZ();
		boolean longX = spread(x, count) >= spread(z, count);
		float[] length = longX ? x : z;
		float[] across = longX ? z : x;
		double back = (longX ? headX : headZ) < 0 ? 1 : -1;
		double whole = Math.max(1, spread(length, count));
		double front = back > 0 ? min(length, count) : max(length, count);
		double span = Math.max(1, whole * HEAD_FROM);
		double slope = Math.tan(Math.toRadians(degrees)) / (2 * span);
		for (int i = 0; i < count; i++)
		{
			double ahead = Math.max(0, span - (length[i] - front) * back);
			across[i] += (float) (ahead * ahead * slope);
		}
	}

	/**
	 * A frame's head step bits for a head bend (degrees).
	 */
	static int headFrame(double degrees)
	{
		return ((int) Math.max(-HEAD_MOST, Math.min(HEAD_MOST, Math.round(degrees / HEAD_STEP))) & 15) << HEAD_SHIFT;
	}

	/**
	 * Ripples a model sideways in a wave running from head to tail: amplitude a share of its length at the tail and
	 * head share of that at the head, so many waves along it, at a phase (radians); its head is towards (headX,
	 * headZ).
	 */
	private static void wave(ModelData model, double amplitude, double count, double head, double phase, double headX,
		double headZ)
	{
		int vertices = model.getVerticesCount();
		float[] x = model.getVerticesX();
		float[] z = model.getVerticesZ();
		boolean longX = spread(x, vertices) >= spread(z, vertices);
		float[] length = longX ? x : z;
		float[] across = longX ? z : x;
		double back = (longX ? headX : headZ) < 0 ? 1 : -1;
		double whole = Math.max(1, spread(length, vertices));
		double front = back > 0 ? min(length, vertices) : max(length, vertices);
		for (int i = 0; i < vertices; i++)
		{
			double along = Math.max(0, Math.min(1, (length[i] - front) * back / whole));
			double size = head + (1 - head) * along * along;
			across[i] += (float) (whole * amplitude * size * Math.sin(2 * Math.PI * count * along - phase));
		}
	}

	/**
	 * Turns a model about the vertical, degrees.
	 */
	private static void turn(ModelData model, int degrees)
	{
		double cos = Math.cos(Math.toRadians(degrees));
		double sin = Math.sin(Math.toRadians(degrees));
		float[] x = model.getVerticesX();
		float[] z = model.getVerticesZ();
		for (int i = 0; i < model.getVerticesCount(); i++)
		{
			float x0 = x[i];
			x[i] = (float) (x0 * cos - z[i] * sin);
			z[i] = (float) (x0 * sin + z[i] * cos);
		}
	}

	/**
	 * Squashes a model along its thinnest way (side to side for a fish lying on its side) about its middle, by percent.
	 */
	private static void thinner(ModelData model, int percent)
	{
		int count = model.getVerticesCount();
		float[] values = axis(model, thinnest(model));
		double middle = (min(values, count) + max(values, count)) / 2.0;
		for (int i = 0; i < count; i++)
		{
			values[i] = (float) (middle + (values[i] - middle) * percent / 100.0);
		}
	}

	/**
	 * The piece a corner is in (onePiece), its root.
	 */
	private static int piece(int[] root, int v)
	{
		while (root[v] != v)
		{
			root[v] = root[root[v]];
			v = root[v];
		}
		return v;
	}

	/**
	 * The model with a copy mirrored across its back, so a one-way relief shows from both sides.
	 */
	private ModelData bothSides(ModelData model, int depth)
	{
		int vertices = model.getVerticesCount();
		int faces = model.getFaceCount();
		float[][] ways = {model.getVerticesX(), model.getVerticesY(), model.getVerticesZ()};
		int thin = thinnest(model);
		// Which way the faces look along the thin axis; the back is the other side.
		int[] first = model.getFaceIndices1();
		int[] second = model.getFaceIndices2();
		int[] third = model.getFaceIndices3();
		int next = (thin + 1) % 3;
		int last = (thin + 2) % 3;
		double facing = 0;
		for (int face = 0; face < faces; face++)
		{
			int a = first[face];
			int b = second[face];
			int c = third[face];
			facing += (ways[next][b] - ways[next][a]) * (ways[last][c] - ways[last][a])
				- (ways[last][b] - ways[last][a]) * (ways[next][c] - ways[next][a]);
		}
		double back = facing < 0 ? max(ways[thin], vertices) : min(ways[thin], vertices);
		ModelData front = model.shallowCopy().cloneVertices();
		ModelData copy = model.shallowCopy().cloneVertices();
		float[] squashed = axis(front, thin);
		float[] mirrored = axis(copy, thin);
		for (int vertex = 0; vertex < vertices; vertex++)
		{
			squashed[vertex] = (float) (back + (squashed[vertex] - back) * depth / 100.0);
			mirrored[vertex] = (float) (2 * back - squashed[vertex]);
		}
		ModelData both = client.mergeModels(front, copy);
		// Mirroring turns the copy's faces inside out; swap two corners to turn them back.
		int[] bothSecond = both.getFaceIndices2();
		int[] bothThird = both.getFaceIndices3();
		for (int face = faces; face < both.getFaceCount(); face++)
		{
			int swap = bothSecond[face];
			bothSecond[face] = bothThird[face];
			bothThird[face] = swap;
		}
		return both;
	}

	/**
	 * The way a model is thinnest along (0 x, 1 y, 2 z).
	 */
	private static int thinnest(ModelData model)
	{
		int count = model.getVerticesCount();
		int thin = 0;
		for (int way = 1; way < 3; way++)
		{
			thin = spread(axis(model, way), count) < spread(axis(model, thin), count) ? way : thin;
		}
		return thin;
	}

	/**
	 * A model's vertex axes, widest spread first.
	 */
	private static float[][] bySpread(ModelData model)
	{
		int count = model.getVerticesCount();
		float[][] ways = {model.getVerticesX(), model.getVerticesY(), model.getVerticesZ()};
		Arrays.sort(ways, (a, b) -> Float.compare(spread(b, count), spread(a, count)));
		return ways;
	}

	private static float[] axis(ModelData model, int way)
	{
		return way == 0 ? model.getVerticesX() : way == 1 ? model.getVerticesY() : model.getVerticesZ();
	}

	/**
	 * Straightens a model bent along its length by a share, keeping its length.
	 */
	private static void straighten(ModelData model, double share)
	{
		int count = model.getVerticesCount();
		float[][] ways = {model.getVerticesX(), model.getVerticesY(), model.getVerticesZ()};
		int longest = 0;
		for (int i = 1; i < 3; i++)
		{
			longest = spread(ways[i], count) > spread(ways[longest], count) ? i : longest;
		}
		float[] along = ways[longest];
		float min = min(along, count);
		float max = max(along, count);
		double length = Math.max(1, max - min);
		int[] others = longest == 0 ? new int[]{1, 2} : longest == 1 ? new int[]{0, 2} : new int[]{0, 1};
		// Each slice's middle across both other axes, and the whole model's.
		double[][] middle = new double[2][];
		double[] whole = new double[2];
		for (int o = 0; o < 2; o++)
		{
			float[] across = ways[others[o]];
			double[] low = new double[STRAIGHTEN_SLICES];
			double[] high = new double[STRAIGHTEN_SLICES];
			Arrays.fill(low, Double.MAX_VALUE);
			Arrays.fill(high, -Double.MAX_VALUE);
			for (int i = 0; i < count; i++)
			{
				int slice = slice(along[i], min, length);
				low[slice] = Math.min(low[slice], across[i]);
				high[slice] = Math.max(high[slice], across[i]);
			}
			middle[o] = new double[STRAIGHTEN_SLICES];
			for (int slice = 0; slice < STRAIGHTEN_SLICES; slice++)
			{
				middle[o][slice] = low[slice] <= high[slice] ? (low[slice] + high[slice]) / 2 : Double.NaN;
			}
			// Empty slices take their nearest neighbour's.
			double[] found = middle[o].clone();
			for (int slice = 0; slice < STRAIGHTEN_SLICES; slice++)
			{
				for (int reach = 1; Double.isNaN(middle[o][slice]) && reach < STRAIGHTEN_SLICES; reach++)
				{
					if (slice - reach >= 0 && !Double.isNaN(found[slice - reach]))
					{
						middle[o][slice] = found[slice - reach];
					}
					else if (slice + reach < STRAIGHTEN_SLICES && !Double.isNaN(found[slice + reach]))
					{
						middle[o][slice] = found[slice + reach];
					}
				}
			}
			double lowest = Double.MAX_VALUE;
			double highest = -Double.MAX_VALUE;
			for (int i = 0; i < count; i++)
			{
				lowest = Math.min(lowest, across[i]);
				highest = Math.max(highest, across[i]);
			}
			whole[o] = (lowest + highest) / 2;
		}
		// Arc length from the first slice to each.
		double step = length / STRAIGHTEN_SLICES;
		double[] round = new double[STRAIGHTEN_SLICES];
		for (int slice = 1; slice < STRAIGHTEN_SLICES; slice++)
		{
			double a = middle[0][slice] - middle[0][slice - 1];
			double b = middle[1][slice] - middle[1][slice - 1];
			round[slice] = round[slice - 1] + Math.sqrt(step * step + a * a + b * b);
		}
		double stretch = round[STRAIGHTEN_SLICES - 1] / Math.max(1, step * (STRAIGHTEN_SLICES - 1));
		for (int i = 0; i < count; i++)
		{
			// Interpolate between the two nearest slices.
			double at = (along[i] - min) / length * STRAIGHTEN_SLICES - 0.5;
			int below = Math.max(0, Math.min(STRAIGHTEN_SLICES - 1, (int) Math.floor(at)));
			int above = Math.min(STRAIGHTEN_SLICES - 1, below + 1);
			double through = Math.max(0, Math.min(1, at - below));
			for (int o = 0; o < 2; o++)
			{
				double bend = middle[o][below] + (middle[o][above] - middle[o][below]) * through - whole[o];
				ways[others[o]][i] = (float) (ways[others[o]][i] - bend * share);
			}
			// Spread along by arc length.
			double middleAlong = (min + max) / 2.0;
			double straightened = middleAlong + (along[i] - middleAlong) * stretch;
			along[i] = (float) (along[i] + (straightened - along[i]) * share);
		}
	}

	private static int slice(float along, float min, double length)
	{
		return Math.max(0, Math.min(STRAIGHTEN_SLICES - 1, (int) ((along - min) / length * STRAIGHTEN_SLICES)));
	}

	/**
	 * Bends the shorter side past a joint by some degrees in the model's flat plane, scaling it about the
	 * joint; eased over JOINT_EASE so it doesn't tear.
	 */
	private static void bendTail(ModelData model, double joint, int degrees, boolean atFold, double scale)
	{
		int count = model.getVerticesCount();
		float[][] ways = bySpread(model);
		float[] along = ways[0];
		float[] across = ways[1];
		float[] thick = ways[2];
		double thickMiddle = (min(thick, count) + max(thick, count)) / 2.0;
		float min = Float.MAX_VALUE;
		float max = -Float.MAX_VALUE;
		float acrossMin = Float.MAX_VALUE;
		float acrossMax = -Float.MAX_VALUE;
		for (int i = 0; i < count; i++)
		{
			min = Math.min(min, along[i]);
			max = Math.max(max, along[i]);
			acrossMin = Math.min(acrossMin, across[i]);
			acrossMax = Math.max(acrossMax, across[i]);
		}
		double length = Math.max(1, max - min);
		double at = min + length * joint;
		double middle = (acrossMin + acrossMax) / 2.0;
		// The shorter side swings.
		int side = joint >= 0.5 ? 1 : -1;
		double ease = length * JOINT_EASE;
		// A V-folded model bends about the fold, not its overall middle.
		if (atFold)
		{
			float low = Float.MAX_VALUE;
			float high = -Float.MAX_VALUE;
			for (int i = 0; i < count; i++)
			{
				if (Math.abs(along[i] - at) <= ease)
				{
					low = Math.min(low, across[i]);
					high = Math.max(high, across[i]);
				}
			}
			if (low <= high)
			{
				middle = (low + high) / 2.0;
			}
		}
		for (int i = 0; i < count; i++)
		{
			double beyond = (along[i] - at) * side;
			if (beyond <= -ease)
			{
				continue;
			}
			double share = Math.min(1, (beyond + ease) / (2 * ease));
			double turn = Math.toRadians(degrees) * share * side;
			// Scale eased in with the turn.
			double size = 1 + (scale - 1) * share;
			double a = (along[i] - at) * size;
			double b = (across[i] - middle) * size;
			along[i] = (float) (at + a * Math.cos(turn) - b * Math.sin(turn));
			across[i] = (float) (middle + a * Math.sin(turn) + b * Math.cos(turn));
			thick[i] = (float) (thickMiddle + (thick[i] - thickMiddle) * size);
		}
	}

	/**
	 * Swings the points past a root (share of the length) and below the centreline there about the root by some
	 * degrees in the model's flat plane, eased in from the centreline so the fin's base doesn't tear; then squashes
	 * everything past the root towards the centreline to a height share, eased in just past the root.
	 */
	private static void tailFin(ModelData model, double root, int degrees, double height)
	{
		int count = model.getVerticesCount();
		float[][] ways = bySpread(model);
		float[] along = ways[0];
		float[] across = ways[1];
		float min = min(along, count);
		double length = Math.max(1, max(along, count) - min);
		double at = min + length * root;
		double near = length * JOINT_EASE / 2;
		float low = Float.MAX_VALUE;
		float high = -Float.MAX_VALUE;
		for (int i = 0; i < count; i++)
		{
			if (Math.abs(along[i] - at) <= near)
			{
				low = Math.min(low, across[i]);
				high = Math.max(high, across[i]);
			}
		}
		if (low > high)
		{
			return;
		}
		double middle = (low + high) / 2.0;
		double depth = Math.max(1, middle - low);
		for (int i = 0; i < count; i++)
		{
			if (along[i] < at - length * 0.01 || across[i] >= middle)
			{
				continue;
			}
			double turn = Math.toRadians(degrees) * Math.min(1, (middle - across[i]) / depth);
			double a = along[i] - at;
			double b = across[i] - middle;
			along[i] = (float) (at + a * Math.cos(turn) - b * Math.sin(turn));
			across[i] = (float) (middle + a * Math.sin(turn) + b * Math.cos(turn));
		}
		double ease = length * JOINT_EASE / 2;
		for (int i = 0; i < count; i++)
		{
			double past = Math.max(0, Math.min(1, (along[i] - at) / ease));
			across[i] = (float) (middle + (across[i] - middle) * (1 - past * (1 - height)));
		}
	}

	/**
	 * Sweeps outreaching arms back behind the model (towards +x), more towards the tips, then waves them
	 * for a wiggle frame.
	 */
	private static void sweep(ModelData model, double share, double body, double wiggle, int frame)
	{
		int count = model.getVerticesCount();
		float[] x = model.getVerticesX();
		float[] y = model.getVerticesY();
		float[] z = model.getVerticesZ();
		double[] middle = {(min(x, count) + max(x, count)) / 2.0, (min(y, count) + max(y, count)) / 2.0,
			(min(z, count) + max(z, count)) / 2.0};
		double reach = 0;
		for (int i = 0; i < count; i++)
		{
			reach = Math.max(reach, Math.hypot(Math.hypot(x[i] - middle[0], y[i] - middle[1]), z[i] - middle[2]));
		}
		double inner = reach * body;
		for (int i = 0; i < count; i++)
		{
			double dx = x[i] - middle[0];
			double dy = y[i] - middle[1];
			double dz = z[i] - middle[2];
			double out = Math.hypot(Math.hypot(dx, dy), dz);
			if (out <= inner || reach <= inner)
			{
				continue;
			}
			// Angle from straight behind, and the axis to turn about.
			double angle = Math.acos(Math.max(-1, Math.min(1, dx / out)));
			double ax = 0;
			double ay = dz;
			double az = -dy;
			double across = Math.hypot(ay, az);
			if (across < 1e-6)
			{
				// Pointing straight along x: turn about the up axis.
				ay = 1;
				az = 0;
				across = 1;
			}
			ay /= across;
			az /= across;
			double turn = angle * share * (out - inner) / (reach - inner);
			// Rodrigues' rotation about (0, ay, az).
			double cos = Math.cos(turn);
			double sin = Math.sin(turn);
			double dot = ay * dy + az * dz;
			double cx = ay * dz - az * dy;
			double cy = az * dx;
			double cz = -ay * dx;
			x[i] = (float) (middle[0] + dx * cos + cx * sin + ax * dot * (1 - cos));
			y[i] = (float) (middle[1] + dy * cos + cy * sin + ay * dot * (1 - cos));
			z[i] = (float) (middle[2] + dz * cos + cz * sin + az * dot * (1 - cos));
			// Wave up and down, phase-shifted per arm.
			double along = (out - inner) / (reach - inner);
			double arm = Math.atan2(dz, dy) * 2;
			y[i] += (float) (wiggle * reach * along
				* Math.sin(2 * Math.PI * (WIGGLE_WAVES * along - (double) frame / WIGGLE_FRAMES) + arm));
		}
	}

	static float min(float[] values, int count)
	{
		float min = Float.MAX_VALUE;
		for (int i = 0; i < count; i++)
		{
			min = Math.min(min, values[i]);
		}
		return min;
	}

	static float max(float[] values, int count)
	{
		float max = -Float.MAX_VALUE;
		for (int i = 0; i < count; i++)
		{
			max = Math.max(max, values[i]);
		}
		return max;
	}

	/**
	 * Unrolls a model curled in an arc by a share, about the best-fit circle through its body (fins
	 * excluded), shifted by shift towards the arch.
	 */
	private static void uncurl(ModelData model, double share, double shift, double finSize)
	{
		int count = model.getVerticesCount();
		float[][] ways = bySpread(model);
		float[] u = ways[0];
		float[] v = ways[1];
		float[] side = ways[2];
		double sideMiddle = (min(side, count) + max(side, count)) / 2.0;
		double sideHalf = (max(side, count) - min(side, count)) / 2.0;
		// Least-squares circle: x^2 + y^2 + D x + E y + F = 0.
		double[][] m = new double[3][4];
		for (int i = 0; i < count; i++)
		{
			if (Math.abs(side[i] - sideMiddle) < sideHalf / 2)
			{
				continue;
			}
			double[] row = {u[i], v[i], 1};
			double rhs = -(u[i] * (double) u[i] + v[i] * (double) v[i]);
			for (int r = 0; r < 3; r++)
			{
				for (int c = 0; c < 3; c++)
				{
					m[r][c] += row[r] * row[c];
				}
				m[r][3] += row[r] * rhs;
			}
		}
		double[] solved = solve(m);
		if (solved == null)
		{
			return;
		}
		double centreU = -solved[0] / 2;
		double centreV = -solved[1] / 2;
		double radius = Math.sqrt(Math.max(1, centreU * centreU + centreV * centreV - solved[2]));
		// Which way the arch bulges: the mean direction of the body's points from the centre.
		double bulgeU = 0;
		double bulgeV = 0;
		for (int i = 0; i < count; i++)
		{
			double out = Math.hypot(u[i] - centreU, v[i] - centreV);
			if (Math.abs(side[i] - sideMiddle) >= sideHalf / 2 && out > 0)
			{
				bulgeU += (u[i] - centreU) / out;
				bulgeV += (v[i] - centreV) / out;
			}
		}
		// Snap to the nearest axis, as the item is drawn arch up.
		boolean alongU = Math.abs(bulgeU) >= Math.abs(bulgeV);
		bulgeU = alongU ? Math.signum(bulgeU) : 0;
		bulgeV = alongU ? 0 : Math.signum(bulgeV);
		centreU += bulgeU * shift;
		centreV += bulgeV * shift;
		// Loose pieces (fins) move rigidly with the nearest body point instead of stretching.
		int[] piece = pieces(model);
		int body = largest(piece);
		Map<Integer, Integer> nearest = new HashMap<>();
		Map<Integer, Double> nearestFar = new HashMap<>();
		for (int i = 0; i < count; i++)
		{
			if (piece[i] == body)
			{
				continue;
			}
			for (int j = 0; j < count; j++)
			{
				if (piece[j] != body)
				{
					continue;
				}
				double du = u[i] - u[j];
				double dv = v[i] - v[j];
				double dside = side[i] - side[j];
				double far = du * du + dv * dv + dside * dside;
				if (far < nearestFar.getOrDefault(piece[i], Double.MAX_VALUE))
				{
					nearestFar.put(piece[i], far);
					nearest.put(piece[i], j);
				}
			}
		}
		Map<Integer, double[]> moves = new HashMap<>();
		for (Map.Entry<Integer, Integer> entry : nearest.entrySet())
		{
			int j = entry.getValue();
			double[] unrolled = unroll(u[j] - centreU, v[j] - centreV, bulgeU, bulgeV, radius);
			moves.put(entry.getKey(), new double[]{u[j], v[j], unrolled[0], unrolled[1], unrolled[2], side[j]});
		}
		for (int i = 0; i < count; i++)
		{
			double a = u[i] - centreU;
			double b = v[i] - centreV;
			double[] move = moves.get(piece[i]);
			if (move == null)
			{
				double[] unrolled = unroll(a, b, bulgeU, bulgeV, radius);
				u[i] = (float) (u[i] + (centreU + unrolled[0] - u[i]) * share);
				v[i] = (float) (v[i] + (centreV + unrolled[1] - v[i]) * share);
				continue;
			}
			// Move with its body point and turn by the body's turn there.
			double offU = (u[i] - move[0]) * finSize;
			double offV = (v[i] - move[1]) * finSize;
			double out = offU * bulgeU + offV * bulgeV;
			double across = offU * bulgeV - offV * bulgeU;
			double turn = -move[4] * share;
			double turnedOut = out * Math.cos(turn) - across * Math.sin(turn);
			double turnedAcross = out * Math.sin(turn) + across * Math.cos(turn);
			double middleU = move[0] + (centreU + move[2] - move[0]) * share;
			double middleV = move[1] + (centreV + move[3] - move[1]) * share;
			u[i] = (float) (middleU + bulgeU * turnedOut + bulgeV * turnedAcross);
			v[i] = (float) (middleV + bulgeV * turnedOut - bulgeU * turnedAcross);
			side[i] = (float) (move[5] + (side[i] - move[5]) * finSize);
		}
	}

	/**
	 * A point's position once unrolled, relative to the curl's centre: angle becomes length along the
	 * fish, distance from the centre stays.
	 */
	private static double[] unroll(double a, double b, double bulgeU, double bulgeV, double radius)
	{
		double angle = Math.atan2(a * bulgeV - b * bulgeU, a * bulgeU + b * bulgeV);
		double distance = Math.hypot(a, b);
		double alongFish = radius * angle;
		return new double[]{bulgeU * distance + bulgeV * alongFish, bulgeV * distance - bulgeU * alongFish, angle};
	}

	/**
	 * Connected pieces of a model, labelled by each piece's lowest point.
	 */
	private static int[] pieces(ModelData model)
	{
		int[] piece = new int[model.getVerticesCount()];
		for (int i = 0; i < piece.length; i++)
		{
			piece[i] = i;
		}
		int[][] corners = {model.getFaceIndices1(), model.getFaceIndices2(), model.getFaceIndices3()};
		for (int f = 0; f < model.getFaceCount(); f++)
		{
			join(piece, corners[0][f], corners[1][f]);
			join(piece, corners[1][f], corners[2][f]);
		}
		for (int i = 0; i < piece.length; i++)
		{
			piece[i] = root(piece, i);
		}
		return piece;
	}

	private static void join(int[] piece, int a, int b)
	{
		int rootA = root(piece, a);
		int rootB = root(piece, b);
		piece[Math.max(rootA, rootB)] = Math.min(rootA, rootB);
	}

	private static int root(int[] piece, int i)
	{
		while (piece[i] != i)
		{
			piece[i] = piece[piece[i]];
			i = piece[i];
		}
		return i;
	}

	/**
	 * The piece with the most points.
	 */
	private static int largest(int[] piece)
	{
		Map<Integer, Integer> sizes = new HashMap<>();
		for (int p : piece)
		{
			sizes.merge(p, 1, Integer::sum);
		}
		return Collections.max(sizes.entrySet(), Map.Entry.comparingByValue()).getKey();
	}

	/**
	 * Solves a 3x3 linear system given as rows of three weights and a total; null if singular.
	 */
	private static double[] solve(double[][] m)
	{
		for (int i = 0; i < 3; i++)
		{
			int pivot = i;
			for (int r = i + 1; r < 3; r++)
			{
				pivot = Math.abs(m[r][i]) > Math.abs(m[pivot][i]) ? r : pivot;
			}
			double[] swap = m[i];
			m[i] = m[pivot];
			m[pivot] = swap;
			if (Math.abs(m[i][i]) < 1e-9)
			{
				return null;
			}
			for (int r = 0; r < 3; r++)
			{
				if (r != i)
				{
					double f = m[r][i] / m[i][i];
					for (int c = i; c < 4; c++)
					{
						m[r][c] -= f * m[i][c];
					}
				}
			}
		}
		return new double[]{m[0][3] / m[0][0], m[1][3] / m[1][1], m[2][3] / m[2][2]};
	}

	/**
	 * Scales a model along its longest axis about its middle.
	 */
	private static void stretch(ModelData model, double share)
	{
		int count = model.getVerticesCount();
		float[][] ways = {model.getVerticesX(), model.getVerticesY(), model.getVerticesZ()};
		float[] along = ways[0];
		for (float[] way : ways)
		{
			along = spread(way, count) > spread(along, count) ? way : along;
		}
		float min = min(along, count);
		float max = max(along, count);
		double middle = (min + max) / 2.0;
		for (int i = 0; i < count; i++)
		{
			along[i] = (float) (middle + (along[i] - middle) * share);
		}
	}

	private static ModelData recolor(ModelData model, short[] from, short[] to)
	{
		for (int i = 0; from != null && to != null && i < from.length; i++)
		{
			model.recolor(from[i], to[i]);
		}
		return model;
	}

	/**
	 * A model, made and cached on first use.
	 */
	Model model(int item, int size, int pitch, int frame)
	{
		return model(item, size, pitch, 0, frame);
	}

	/**
	 * A tail-bending kind's tail step in degrees.
	 */
	static int tailStep(int item)
	{
		return item == SHOAL_KRILL ? KRILL_TAIL_STEP : TAIL_STEP;
	}

	/**
	 * A shark's or swordfish's model frame for its tail: wag phase (radians), pace (0 to 1) and turn bend (degrees);
	 * or its wave pose, if its body ripples.
	 */
	static int benderFrame(int item, double wag, double pace, double curve)
	{
		int wave = waveFrame(item, wag);
		if (wave >= 0)
		{
			return wave;
		}
		double pose = (Math.floor(wag / (2 * Math.PI) * BENDER_POSES) + 0.5) * 2 * Math.PI / BENDER_POSES;
		double bend = curve + BENDER_WAG * pace * Math.sin(pose);
		return (int) Math.max(-BENDER_MOST, Math.min(BENDER_MOST, Math.round(bend / TAIL_STEP))) & 15;
	}

	/**
	 * A shark's or swordfish's lean (degrees, right side down) eased on from where it was, for its speed and turn
	 * (local units and radians per client tick, left turns positive).
	 */
	static double benderLean(double was, double speed, double turning)
	{
		return lean(was, speed, turning, BENDER_LEAN);
	}

	/**
	 * A lean as benderLean's, leaning so many degrees per unit of speed times turn.
	 */
	static double lean(double was, double speed, double turning, double weight)
	{
		double lean = Math.max(-BENDER_LEAN_MOST, Math.min(BENDER_LEAN_MOST, -weight * speed * turning));
		return was + (lean - was) * BENDER_LEAN_EASE;
	}

	/**
	 * Whether a kind leans into turns (all Sailing shoal fish but giant krill).
	 */
	static boolean leans(int item)
	{
		return item != SHOAL_KRILL;
	}

	/**
	 * A kind's tip and bank step in degrees: CRAB_PITCH_STEP for dark crabs, BED_PITCH_STEP for lobsters, else
	 * PITCH_STEP.
	 */
	static double pitchStep(int item)
	{
		return item == ItemID.RAW_DARK_CRAB || SHOAL_KINDS.contains(item) || TAIL_BENDERS.contains(item) ? CRAB_PITCH_STEP
			: ShoreFish.isLobster(item) ? BED_PITCH_STEP : PITCH_STEP;
	}

	/**
	 * A model banked sideways (steps of pitchStep, right side down), made and cached on first use.
	 */
	Model model(int item, int size, int pitch, int bank, int frame)
	{
		long key = key(item, size, pitch, bank, frame);
		if (failed.contains(key))
		{
			return null;
		}
		Model model = cached(key);
		if (model == null)
		{
			model = load(item, size, pitch, bank, frame);
			if (model == null)
			{
				failed.add(key);
			}
			else
			{
				models.put(key, new Held(model, tick));
				recent.put(key, model);
			}
		}
		return model;
	}

	/**
	 * Cache key.
	 */
	private static long key(int item, int size, int pitch, int bank, int frame)
	{
		return (((item * 1000L + size) * 64 + pitch + 32) * 32 + bank + 16) * 512 + frame;
	}

	/**
	 * The item in a cache key.
	 */
	private static int itemOf(long key)
	{
		return (int) (key / 512 / 32 / 64 / 1000);
	}

	/**
	 * Queues a model unless made or queued; at the front if a fish is waiting for it.
	 */
	void queue(int item, int size, int pitch, int frame, boolean waiting)
	{
		queue(item, size, pitch, 0, frame, waiting);
	}

	void queue(int item, int size, int pitch, int bank, int frame, boolean waiting)
	{
		long key = key(item, size, pitch, bank, frame);
		if (cached(key) != null || failed.contains(key) || !queued.add(key))
		{
			return;
		}
		int[] wanted = {item, size, pitch, bank, frame};
		if (waiting)
		{
			toMake.addFirst(wanted);
		}
		else
		{
			toMake.addLast(wanted);
		}
	}

	/**
	 * Makes up to MAKE_PER_TICK queued models.
	 */
	void makeQueued()
	{
		if (++tick % MODEL_SWEEP == 0)
		{
			dropIdle();
		}
		for (int made = 0; made < MAKE_PER_TICK && !toMake.isEmpty(); )
		{
			int[] wanted = toMake.pollFirst();
			long key = key(wanted[0], wanted[1], wanted[2], wanted[3], wanted[4]);
			queued.remove(key);
			if (cached(key) == null)
			{
				model(wanted[0], wanted[1], wanted[2], wanted[3], wanted[4]);
				made++;
			}
		}
	}

	private Model load(int item, int size, int pitch, int bank, int frame)
	{
		// The head step above the tail step, wiggle or wave pose.
		int head = frame >> HEAD_SHIFT;
		frame &= (1 << HEAD_SHIFT) - 1;
		ModelData model = loadItem(item);
		Look look = look(item);
		if (model == null)
		{
			return null;
		}
		// Only some kinds are reshaped.
		boolean reshaped = RESHAPED.contains(item);
		if (reshaped && look.sweep > 0)
		{
			sweep(model, look.sweep / 100.0, look.sweepBody / 100.0, look.wiggle / 100.0, frame);
		}
		if (reshaped && look.uncurl > 0)
		{
			uncurl(model, look.uncurl / 100.0, look.curlCentre - 50, look.finSize / 100.0);
		}
		if (reshaped && look.straighten > 0)
		{
			straighten(model, look.straighten / 100.0);
		}
		if (reshaped && look.bend != 0)
		{
			bendTail(model, look.joint / 100.0, look.bend, FOLDED.contains(item), 1);
		}
		if (reshaped && (look.bend2 != 0 || look.tailSize != 100))
		{
			bendTail(model, look.joint2 / 100.0, look.bend2, FOLDED.contains(item),
				look.tailSize / 100.0);
		}
		// A Sailing shoal kind's third bend; its first two are in its look.
		int[] bends = SHOAL_BENDS.get(item);
		if (reshaped && bends != null && bends[5] != 0)
		{
			bendTail(model, bends[4] / 100.0, bends[5], FOLDED.contains(item), 1);
		}
		int[] lobe = SHOAL_LOBES.get(item);
		if (reshaped && lobe != null)
		{
			tailFin(model, lobe[0] / 100.0, lobe[1], lobe[2] / 100.0);
		}
		// Any kind may be stretched along its length.
		if (look.stretch != 100)
		{
			stretch(model, look.stretch / 100.0);
		}
		// Tip about tipPivot, scaled to its size; its head faces (sin, -cos) of its turn.
		double turn = Math.toRadians(look.turn);
		double step = pitchStep(item);
		standUp(model, look.roll, look.tilt, pitch * step, bank * step, look.tipPivot * 100.0 / size,
			look.tipPivotUp * 100.0 / size, Math.sin(turn), -Math.cos(turn), KEEP_HEIGHT.contains(item));
		// From WAVE_FRAME, a pose of a wave rippling down the body; any other frame a tail step, but for kinds whose arms
		// wiggle in it.
		double[] wave = frame >= WAVE_FRAME ? waves.get(item) : null;
		if (wave != null)
		{
			wave(model, wave[0], wave[1], wave[2], 2 * Math.PI * (frame - WAVE_FRAME) / Math.max(1, wave[3]),
				Math.sin(turn), -Math.cos(turn));
		}
		else if (frame != 0 && frame < WAVE_FRAME && !wiggles(item))
		{
			bendTail(model, (frame < 8 ? frame : frame - 16) * tailStep(item), Math.sin(turn), -Math.cos(turn),
				WAG_FROM.getOrDefault(item, 50) / 100.0);
		}
		if (head != 0)
		{
			bendHead(model, (head < 8 ? head : head - 16) * HEAD_STEP, Math.sin(turn), -Math.cos(turn));
		}
		int scale = size * 128 / 100;
		model.scale(scale, scale, scale);
		// Lit as any item, then lightened where its look asks.
		Model lit = NPC_LIT.contains(item)
			? model.light(NPC_AMBIENT, NPC_CONTRAST, NPC_LIGHT[0], NPC_LIGHT[1], NPC_LIGHT[2]) : model.light();
		int lightest = LIGHTEST.getOrDefault(item, look.lightest);
		if (lightest > 0 && lit != null)
		{
			lighten(lit, lightest);
		}
		return lit;
	}

	/**
	 * Raises each face to at least a lightness, keeping hue and saturation, in both the lit and unlit
	 * colours (117 HD's default shading starts from the lit ones; its None and Experimental modes use the unlit). Colours pack 6 bits hue, 3 saturation, 7 lightness.
	 */
	private static void lighten(Model model, int lightest)
	{
		for (int[] colours : new int[][]{model.getFaceColors1(), model.getFaceColors2(), model.getFaceColors3()})
		{
			for (int i = 0; colours != null && i < colours.length; i++)
			{
				// Below 0: flat-shaded or hidden face.
				if (colours[i] >= 0 && (colours[i] & 127) < lightest && !green(colours[i]))
				{
					colours[i] = colours[i] & ~127 | lightest;
				}
			}
		}
		short[] unlit = model.getUnlitFaceColors();
		for (int i = 0; unlit != null && i < unlit.length; i++)
		{
			int colour = unlit[i] & 0xffff;
			if ((colour & 127) < lightest && !green(colour))
			{
				unlit[i] = (short) (colour & ~127 | lightest);
			}
		}
	}

	/**
	 * Whether a packed colour is a clear green, like tuna and bass gills, so it's left dark.
	 */
	private static boolean green(int colour)
	{
		int hue = colour >> 10 & 63;
		int saturation = colour >> 7 & 7;
		return saturation >= GREEN_SATURATION && hue >= GREEN_HUES[0] && hue <= GREEN_HUES[1];
	}

	/**
	 * Whether a kind's arms wiggle (karambwan): shown in WIGGLE_FRAMES frames.
	 */
	static boolean wiggles(int item)
	{
		Look look = look(item);
		return RESHAPED.contains(item) && look.wiggle > 0 && look.sweep > 0;
	}

	/**
	 * A kind's look.
	 */
	static Look look(int item)
	{
		Look tuned = TUNED.get(item);
		return tuned != null ? tuned : LOOKS.getOrDefault(item, ANGLERFISH);
	}

	/**
	 * The cod's look with its own roll, size, sink and least lightness, for the Sailing shoal fish.
	 */
	private static Look shoalLook(int roll, int size, int sink, int lightest)
	{
		return shoalLook(0, roll, 0, size, sink, lightest);
	}

	/**
	 * The same with its own tilt and, for a kind in SHOAL_BENDS, its first two bends.
	 */
	private static Look shoalLook(int item, int roll, int tilt, int size, int sink, int lightest)
	{
		int[] values = COD_VALUES.clone();
		shoalBends(item, values);
		values[1] = tilt;
		values[0] = roll;
		values[2] = size;
		values[4] = sink;
		values[15] = lightest;
		return new Look(values);
	}

	/**
	 * Sets a Sailing shoal kind's bends (SHOAL_BENDS) in its look's values, if it has any.
	 */
	private static void shoalBends(int item, int[] values)
	{
		int[] bends = SHOAL_BENDS.get(item);
		if (bends != null)
		{
			values[20] = bends[0];
			values[21] = bends[1];
			values[33] = bends[2];
			values[34] = bends[3];
		}
	}

	/**
	 * For the debug plugin: sets a Sailing shoal kind's look (the cod's with these replaced), its pre-turn and thickness,
	 * dropping its models only if any changed. Whether any did.
	 */
	boolean tuneShoal(int item, int preTurn, int roll, int tilt, int turn, int size, int lightest, int thickness)
	{
		int[] values = COD_VALUES.clone();
		values[0] = roll;
		values[1] = tilt;
		values[2] = size;
		values[4] = LOOKS.getOrDefault(item, ANGLERFISH).sink;
		values[7] = turn;
		values[15] = lightest;
		shoalBends(item, values);
		Look was = look(item);
		boolean same = was.roll == roll && was.tilt == tilt && was.size == size && was.turn == turn
			&& was.lightest == lightest && was.joint == values[20] && was.bend == values[21]
			&& was.joint2 == values[33] && was.bend2 == values[34] && PRE_TURN.getOrDefault(item, 0) == preTurn
			&& THICKNESS.getOrDefault(item, 100) == thickness;
		if (same)
		{
			return false;
		}
		TUNED.put(item, new Look(values));
		PRE_TURN.put(item, preTurn);
		THICKNESS.put(item, thickness);
		remake(item);
		return true;
	}

	/**
	 * The river look with its own size and sink.
	 */
	private static Look riverLook(int size, int sink)
	{
		return riverLook(size, sink, 0, -90, 100);
	}

	/**
	 * The river look with its own size, sink, tilt, turn and speed (percent).
	 */
	private static Look riverLook(int size, int sink, int tilt, int turn, int pace)
	{
		int[] values = RIVER_VALUES.clone();
		values[1] = tilt;
		values[2] = size;
		values[4] = sink;
		values[7] = turn;
		values[23] = pace;
		return new Look(values);
	}

	/**
	 * For the debug plugin: sets a kind's look from the river look with some values replaced, and drops its models.
	 */
	void tuneLook(int item, int[] places, int[] values)
	{
		int[] look = Arrays.copyOf(RIVER_VALUES, 37);
		for (int i = 0; i < places.length; i++)
		{
			look[places[i]] = values[i];
		}
		TUNED.put(item, new Look(look));
		remake(item);
	}

	/**
	 * For the debug plugin: sets a kind's tilt, dropping its models only if it changed.
	 */
	void tuneTilt(int item, int tilt)
	{
		Look was = look(item);
		if (was.tilt != tilt)
		{
			int[] values = was.values.clone();
			values[1] = tilt;
			TUNED.put(item, new Look(values));
			remake(item);
		}
	}

	/**
	 * Sets the kinds whose bodies ripple in a wave (sea spot tuning): by item, the wave's size at the tail (share of
	 * the body's length), waves along the body, its share of that at the head, and poses a beat. True if any changed.
	 */
	static boolean setWaves(Map<Integer, double[]> made)
	{
		boolean changed = made.size() != waves.size();
		for (Map.Entry<Integer, double[]> entry : made.entrySet())
		{
			changed |= !Arrays.equals(entry.getValue(), waves.get(entry.getKey()));
		}
		waves = made;
		return changed;
	}

	/**
	 * A rippling kind's wave pose frame at a wag phase (radians), or -1 if its body doesn't ripple.
	 */
	static int waveFrame(int item, double wag)
	{
		double[] wave = waves.get(item);
		if (wave == null)
		{
			return -1;
		}
		int poses = (int) wave[3];
		return WAVE_FRAME + (int) (wag / (2 * Math.PI) * poses) % poses;
	}

	/**
	 * How many wave poses a rippling kind has, 0 if its body doesn't ripple.
	 */
	static int wavePoses(int item)
	{
		double[] wave = waves.get(item);
		return wave == null ? 0 : (int) wave[3];
	}

	/**
	 * Sets whether a kind is lit as NPCs are (sea spot tuning). True if it changed.
	 */
	static boolean setNpcLit(int item, boolean npc)
	{
		return npc ? NPC_LIT.add(item) : NPC_LIT.remove(item);
	}

	/**
	 * Sets a kind's least lightness over its look's (sea spot tuning; 0 none, below 0 its look's own). True if it
	 * changed.
	 */
	static boolean setLightest(int item, int lightest)
	{
		Integer was = lightest >= 0 ? LIGHTEST.put(item, lightest) : LIGHTEST.remove(item);
		return was == null ? lightest >= 0 : was != lightest;
	}

	/**
	 * Sets where a kind's tail bend starts (percent of its length from the head; sea spot tuning). True if it changed.
	 */
	static boolean setWagFrom(int item, int percent)
	{
		if (WAG_FROM.getOrDefault(item, 50) == percent)
		{
			return false;
		}
		WAG_FROM.put(item, percent);
		return true;
	}

	/**
	 * Sets a kind's thickness side to side (percent; sea spot tuning). True if it changed.
	 */
	static boolean setThickness(int item, int percent)
	{
		if (THICKNESS.getOrDefault(item, 100) == percent)
		{
			return false;
		}
		THICKNESS.put(item, percent);
		return true;
	}

	/**
	 * Drops every wave pose model, so they're made again with new wave values.
	 */
	void remakeWaves()
	{
		models.keySet().removeIf(key -> key % 32 >= WAVE_FRAME);
		recent.keySet().removeIf(key -> key % 32 >= WAVE_FRAME);
		toMake.removeIf(wanted -> (wanted[4] & 31) >= WAVE_FRAME);
		queued.removeIf(key -> key % 32 >= WAVE_FRAME);
		failed.removeIf(key -> key % 32 >= WAVE_FRAME);
	}

	/**
	 * Drops a kind's models, so they're made again.
	 */
	void remake(int item)
	{
		models.keySet().removeIf(key -> itemOf(key) == item);
		recent.keySet().removeIf(key -> itemOf(key) == item);
		toMake.removeIf(wanted -> wanted[0] == item);
		queued.removeIf(key -> itemOf(key) == item);
		failed.removeIf(key -> itemOf(key) == item);
	}

	/**
	 * Rolls a side-lying model upright by roll, tilts it by tilt, tips it by tip about a pivot towards its
	 * head (headX, headZ) and pivotUp above its middle, banks it right side down by bank, then rests its lowest point
	 * on the water (its untipped one if keepHeight).
	 */
	private static void standUp(ModelData model, int roll, int tilt, double tip, double bank, double pivot,
		double pivotUp, double headX, double headZ, boolean keepHeight)
	{
		// Its right side, across its heading.
		double rightX = headZ;
		double rightZ = -headX;
		double bankCos = Math.cos(Math.toRadians(bank));
		double bankSin = Math.sin(Math.toRadians(bank));
		int count = model.getVerticesCount();
		float[] x = model.getVerticesX();
		float[] y = model.getVerticesY();
		float[] z = model.getVerticesZ();
		boolean longX = spread(x, count) >= spread(z, count);
		float[] across = longX ? z : x;
		float[] length = longX ? x : z;
		double rollCos = Math.cos(Math.toRadians(roll));
		double rollSin = Math.sin(Math.toRadians(roll)) * UPRIGHT;
		double cos = Math.cos(Math.toRadians(tilt));
		double sin = Math.sin(Math.toRadians(tilt));
		// Pivot on the head's side, and tip the head's way: nose up for more than 0 whichever end it's at.
		double head = longX ? headX : headZ;
		double tipCos = Math.cos(Math.toRadians(tip));
		double tipSin = Math.sin(Math.toRadians(tip)) * (head < 0 ? 1 : -1);
		double about = pivot * (head < 0 ? -1 : 1);
		float lowest = -Float.MAX_VALUE;
		float tipped = -Float.MAX_VALUE;
		for (int i = 0; i < count; i++)
		{
			float up = y[i];
			y[i] = (float) (up * rollCos + across[i] * rollSin);
			across[i] = (float) (across[i] * rollCos - up * rollSin);
			// Tilt.
			float along = length[i];
			length[i] = (float) (along * cos - y[i] * sin);
			y[i] = (float) (along * sin + y[i] * cos);
			lowest = Math.max(lowest, y[i]);
			// Tip about the pivot (y grows downwards).
			double from = length[i] - about;
			double height = y[i] + pivotUp;
			length[i] = (float) (about + from * tipCos - height * tipSin);
			y[i] = (float) (from * tipSin + height * tipCos - pivotUp);
			if (bank != 0)
			{
				double right = x[i] * rightX + z[i] * rightZ;
				double banked = right * bankCos - y[i] * bankSin;
				y[i] = (float) (y[i] * bankCos + right * bankSin);
				x[i] += (float) ((banked - right) * rightX);
				z[i] += (float) ((banked - right) * rightZ);
			}
			tipped = Math.max(tipped, y[i]);
		}
		// Lowest point is the largest y. keepHeight rests it as untipped, so the tail dips as the nose lifts.
		lowest = keepHeight ? lowest : tipped;
		for (int i = 0; i < count; i++)
		{
			y[i] -= lowest;
		}
	}

	static float spread(float[] values, int count)
	{
		return max(values, count) - min(values, count);
	}

	/**
	 * A model if already made, else null; never makes one.
	 */
	Model made(int item, int size, int pitch, int frame)
	{
		return made(item, size, pitch, 0, frame);
	}

	Model made(int item, int size, int pitch, int bank, int frame)
	{
		return cached(key(item, size, pitch, bank, frame));
	}

	/**
	 * Drops models no fish has asked for in MODEL_IDLE client ticks; a fish still wearing one keeps it.
	 */
	private void dropIdle()
	{
		models.entrySet().removeIf(held ->
		{
			if (tick - held.getValue().used < MODEL_IDLE)
			{
				return false;
			}
			recent.remove(held.getKey());
			return true;
		});
	}

	/**
	 * Drops the models of every kind not in the set.
	 */
	void keepOnly(Set<Integer> swimming)
	{
		models.keySet().removeIf(key -> !swimming.contains(itemOf(key)));
		recent.keySet().removeIf(key -> !swimming.contains(itemOf(key)));
		toMake.removeIf(wanted -> !swimming.contains(wanted[0]));
		queued.removeIf(key -> !swimming.contains(itemOf(key)));
		failed.removeIf(key -> !swimming.contains(itemOf(key)));
	}

	/**
	 * Drops every model.
	 */
	void clear()
	{
		models.clear();
		recent.clear();
		toMake.clear();
		queued.clear();
		failed.clear();
	}
}
