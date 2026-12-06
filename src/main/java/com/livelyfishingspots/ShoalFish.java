package com.livelyfishingspots;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.GameObject;
import net.runelite.api.Model;
import net.runelite.api.NPC;
import net.runelite.api.Perspective;
import net.runelite.api.RuneLiteObject;
import net.runelite.api.Tile;
import net.runelite.api.WorldEntity;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.AnimationID;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.gameval.NpcID;
import net.runelite.api.gameval.ObjectID;

/**
 * Fish flocking with the Sailing shoals: streaming round a shoal at its stops and following it as it swims, each
 * turning only so fast, leaning and bending into its turns. Kinds from its clickbox, depth from its ripples. Sea
 * spots' fish flock round their spot in a circle, each by its kind's SeaTuning.
 */
class ShoalFish
{
	// Each shoal kind's fish and their odds (percent), by clickbox. Special shoals give a mix.
	private static final Map<Integer, int[][]> KINDS = Map.of(
		ObjectID.SAILING_SHOAL_CLICKBOX_GIANT_KRILL, new int[][]{{FishModels.SHOAL_KRILL}, {100}},
		ObjectID.SAILING_SHOAL_CLICKBOX_HADDOCK, new int[][]{{ItemID.RAW_HADDOCK}, {100}},
		ObjectID.SAILING_SHOAL_CLICKBOX_YELLOWFIN, new int[][]{{ItemID.RAW_YELLOWFIN}, {100}},
		ObjectID.SAILING_SHOAL_CLICKBOX_HALIBUT, new int[][]{{ItemID.RAW_HALIBUT}, {100}},
		ObjectID.SAILING_SHOAL_CLICKBOX_BLUEFIN, new int[][]{{ItemID.RAW_BLUEFIN}, {100}},
		ObjectID.SAILING_SHOAL_CLICKBOX_MARLIN, new int[][]{{ItemID.RAW_MARLIN}, {100}},
		ObjectID.SAILING_SHOAL_CLICKBOX_SHIMMERING, new int[][]{
			{FishModels.SHOAL_KRILL, ItemID.RAW_HADDOCK, ItemID.RAW_YELLOWFIN, ItemID.RAW_HALIBUT}, {45, 40, 10, 5}},
		ObjectID.SAILING_SHOAL_CLICKBOX_GLISTENING, new int[][]{
			{ItemID.RAW_YELLOWFIN, ItemID.RAW_HALIBUT, ItemID.RAW_BLUEFIN, ItemID.RAW_MARLIN}, {45, 40, 10, 5}},
		ObjectID.SAILING_SHOAL_CLICKBOX_VIBRANT, new int[][]{
			{ItemID.RAW_BLUEFIN, ItemID.RAW_MARLIN}, {50, 50}});
	// Fish in a shoal, by its first kind (special shoals by theirs), scaled by amount (player setting).
	private static final Map<Integer, Integer> COUNTS = Map.of(FishModels.SHOAL_KRILL, 120, ItemID.RAW_HADDOCK, 96,
		ItemID.RAW_YELLOWFIN, 78, ItemID.RAW_HALIBUT, 66, ItemID.RAW_BLUEFIN, 66, ItemID.RAW_MARLIN, 54);
	// For the debug plugin: every shoal's fish this kind instead (0 for their own).
	static int FORCED = 0;

	// Flocking weights at a stop (tuning spinners): away from fish nearer than SPACE body lengths, along those within
	// VIEW, to their middle (krill KRILL_COHERE times), to the shoal (gently within RADIUS), its way while it swims.
	static double SEPARATE = 1;
	static double ALIGN = 0.75;
	static double COHERE = 0.6;
	static double KRILL_COHERE = 2;
	static double SEEK = 7;
	static double FOLLOW = 1;
	static double SPACE = 1.2;
	static double VIEW = 3;
	static int RADIUS = 200;
	// Separation grows with crowding, each neighbour adding up to 1 the closer it is, to at most this many times; the
	// pull towards the shoal within RADIUS, and the most beyond it (shares of SEEK).
	private static final double SEPARATE_MOST = 4;
	private static final double SEEK_LEAST = 0.15;
	private static final double SEEK_MOST = 3;
	// The same while the shoal swims, eased between with its being at a stop (tuning spinners); TRAVEL_RADIUS also
	// sizes the teardrop of spots round it.
	static double TRAVEL_SEPARATE = 1.5;
	static double TRAVEL_ALIGN = 1.5;
	static double TRAVEL_COHERE = 0.3;
	static double TRAVEL_SEEK = 2;
	static int TRAVEL_RADIUS = 384;
	// While the shoal swims, each fish heads for its own spot in a teardrop round it, SPOT of TRAVEL_RADIUS ahead and
	// TAIL times as far behind, pulled TRAVEL_SPOT hard, full by SPOT_NEAR; spots drift SPOT_DRIFT a client tick.
	private static final double SPOT = 0.8;
	static double TAIL = 3.5;
	static double TRAVEL_SPOT = 2;
	private static final double SPOT_NEAR = 128;
	// While the shoal swims, the pull back starts this far (local units) from a fish's spot (tuning spinner).
	static double TRAVEL_LEASH = 128;
	private static final double SPOT_DRIFT = 0.04;
	// At a stop, streaming round the shoal along the stop's shape (below), sized by ORBIT_RADIUS (local units), each
	// fish's own copy of it up to ORBIT_SPREAD bigger or smaller and wobbling, all the same way (tuning spinners).
	static double ORBIT = 1;
	static int ORBIT_RADIUS = 350;
	static double ORBIT_SPREAD = 0.4;
	// Stop shapes, picked at each stop and turned any way: a circle, or a figure 8 or 3:2 Lissajous these shares of
	// the time and times as wide; fish steer ORBIT_LEAD on from their nearest point, searched ORBIT_LOOK steps back.
	static double FIGURE_EIGHT_SHARE = 0.5;
	static double FIGURE_EIGHT_SIZE = 1;
	static double LISSAJOUS_SHARE = 0.25;
	static double LISSAJOUS_SIZE = 1;
	private static final int CIRCLE = 0;
	private static final int FIGURE_EIGHT = 1;
	private static final int LISSAJOUS = 2;
	// Fish hold a crossing shape (figure 8, Lissajous) this many times harder (tuning spinner), with this share of the
	// usual spread and wander.
	static double SHAPE_HOLD = 2;
	private static final double SHAPE_CALM = 0.5;
	private static final double ORBIT_LEAD = 128;
	// While stopped, a new shape every this many client ticks too (0 for only on depth changes; tuning spinner).
	static int SHAPE_EVERY = 0;
	private static final int ORBIT_LOOK = 4;
	private static final double ORBIT_STEP = 0.06;
	// One, two and three ORBIT_STEPs' cos and sin, for stepping along a shape without trig at each point.
	private static final double STEP_COS = Math.cos(ORBIT_STEP);
	private static final double STEP_SIN = Math.sin(ORBIT_STEP);
	private static final double STEP2_COS = Math.cos(2 * ORBIT_STEP);
	private static final double STEP2_SIN = Math.sin(2 * ORBIT_STEP);
	private static final double STEP3_COS = Math.cos(3 * ORBIT_STEP);
	private static final double STEP3_SIN = Math.sin(3 * ORBIT_STEP);
	// Each fish's own whim, a way to steer that wanders this much (radians) a client tick, and its weight at a stop
	// and while the shoal swims (tuning spinners).
	static double WHIM = 0.5;
	static double TRAVEL_WHIM = 1;
	private static final double WHIM_TURN = 0.08;
	// Neighbours are looked at every this many client ticks.
	private static final int NEIGHBOUR_EVERY = 2;
	// How fast a fish's wanted way eases to its steering, a share a client tick (tuning spinner); how fast its turn
	// rate for lean and bend eases; and the share of its sharpest turn under which they stay straight.
	static double STEER_EASE = 0.06;
	private static final double TURN_EASE = 0.08;
	private static final double TURN_DEAD = 0.1;

	// Speed (local units per client tick): CRUISE at a stop; while swimming, the shoal's, more with it ahead and less
	// behind, more beyond RADIUS; at most TOP times the faster (tuning spinners for CRUISE and SLOWEST).
	static double CRUISE = 5;
	private static final double AHEAD = 1;
	private static final double CATCH_UP = 0.01;
	private static final double TOP = 2;
	static double SLOWEST = 5;
	// Each fish's own speed spread (percent), its swell (share; while the shoal swims, TRAVEL_SWELL of it around the
	// shoal's speed), and how fast speed eases (share per client tick).
	private static final int SPEED_SPREAD = 10;
	static double SWELL = 0.7;
	private static final double TRAVEL_SWELL = 0.5;
	private static final double SPEED_EASE = 0.05;

	// Most turn (radians per client tick), and no tighter than ARC body lengths across (radius), whatever its speed;
	// a still fish still turns this little (tuning spinners).
	static double TURN = Math.toRadians(2);
	static double ARC = 1.5;
	private static final double TURN_LEAST = 0.004;
	// Leaning into turns: degrees per unit of speed times turn (local units and radians per client tick), at most
	// this much, eased at this share per client tick (tuning spinner for the first; negative leans out).
	static double LEAN = 85;
	private static final double LEAN_MOST = 20;
	private static final double LEAN_EASE = 0.1;
	// Tail bend at the tip (degrees): BEND_FULL times BEND at the sharpest turn, less for gentler ones, plus a wag of
	// up to TAIL_WAG at full pace (tuning spinners); in FishModels.tailStep() steps, at most TAIL_MOST_DEGREES.
	static double BEND = 1;
	private static final double BEND_FULL = 20;
	static double TAIL_WAG = 25;
	private static final int TAIL_MOST_DEGREES = 35;
	// Tail wag: beats a second at SLOWEST, rising to WAG_FAST at WAG_TOP (local units per client tick) and no faster;
	// the speed at full swing; and WAG_FRAMES poses a beat for an old-school, stepped look (tuning spinners).
	static double WAG_SLOW = 2;
	static double WAG_FAST = 4;
	// Marlin wag at most this share of WAG_FAST (tuning spinner).
	static double MARLIN_WAG_FAST = 0.85;
	static double WAG_TOP = 8;
	private static final double REFERENCE_SPEED = 3.2;
	static int WAG_FRAMES = 8;

	// How fast the shoal's velocity eases, and how fast its being at a stop eases in and out (shares per client tick).
	private static final double VELOCITY_EASE = 0.1;
	private static final double MOVING_EASE = 0.03;
	// A shoal moving further than JUMP (local units) in a client tick jumped rather than swam; a step after a stall
	// counts as no more than SHOAL_TOP.
	private static final double JUMP = 64;
	private static final double SHOAL_TOP = 24;
	// Extra depth with see-through water (117 HD) at each of the shoal's depths, and how fast it eases there (tuning
	// spinners for the depths).
	static int MODERATE_DEPTH = 60;
	static int DEEP_DEPTH = 140;
	private static final double DEPTH_EASE = 0.01;
	// Most extra depth per fish and its drift down and back, both below the shoal's depth (tuning spinners), and the
	// least water over a fish's top (local units).
	static double DEPTH_SPREAD = 40;
	static double WANDER_DEPTH = 15;
	private static final int UNDER_CLEAR = 4;
	// Wave periods (client ticks), at random between these.
	private static final int WAVE_LEAST = 150;
	private static final int WAVE_MOST = 600;
	// When a shoal changes kind, fish change over at random within this many client ticks.
	private static final int CHANGE_CYCLES = 150;
	// Sea spot hunters' rings: each fish's up to RING_SPREAD in or out, pulled back from RING_FREE times as far out.
	private static final double RING_SPREAD = 0.1;
	private static final double RING_FREE = 1.15;
	// How fast a sea spot fish kept at the surface goes under and back (share per client tick).
	private static final double DIVE_EASE = 0.02;

	private static final class Pack
	{
		private WorldEntity entity;
		private int clickbox;
		private final List<Fish> fish = new ArrayList<>();
		// Middle, its velocity (local units per client tick), and how moving it is (0 to 1).
		private double x = Double.NaN;
		private double y;
		private double vx;
		private double vy;
		private double moving;
		// The scene's corner in the world when last placed, to follow map loads.
		private int baseX;
		private int baseY;
		// Extra depth now, eased towards the shoal's.
		private double depth;
		// Its fish's average length (local units), for spacing and sight, and the way they stream round it at a stop
		// (1 anticlockwise, -1 clockwise).
		private double length = 64;
		private final int way;
		// At a stop: whether it was last tick, and the shape streamed round (CIRCLE, FIGURE_EIGHT or LISSAJOUS) and its
		// turn's cos and sin; a point on it, worked out by pathAt (local units from the middle).
		private boolean stopped;
		// Its ripples' depth animation last seen, and the client tick the shape was last picked.
		private int depthAnimation = -1;
		private int shapedAt;
		private int shape;
		private double shapeCos = 1;
		private double shapeSin;
		private double pathX;
		private double pathY;
		// The gentle zone of the pull back this tick (local units from the middle).
		private double free;
		// At a sea spot: its NPC, where it stands and its radius (local units); null for a Sailing shoal.
		private NPC spot;
		private WorldPoint spotAt;
		private double spotRadius;
		// At a sea spot: each kind's client tick its other path ends, 0 while on its own.
		private final Map<Integer, Integer> alts = new HashMap<>();

		private Pack(WorldEntity entity, ThreadLocalRandom random)
		{
			this.entity = entity;
			way = random.nextBoolean() ? 1 : -1;
		}
	}

	private static final class Fish
	{
		private final RuneLiteObject object;
		private int item;
		private FishModels.Look look;
		// Kind it changes to, and when, or -1.
		private int changeTo = -1;
		private int changeAt;
		// Its own speed share and depth (share of DEPTH_SPREAD), its own orbit (-1 to 1, times ORBIT_SPREAD), and its
		// waves' periods and phases (speed, depth, orbit).
		private final double speed;
		private final double deeper;
		private final double orbit;
		private final int[] periods = new int[3];
		private final int[] phases = new int[3];
		// The way its own whim takes it (radians), wandering.
		private double whim;
		// Where it is, its speed (local units per client tick), heading (radians) and wag phase.
		private double x;
		private double y;
		private double swim;
		private double facing;
		private double wag;
		// The way it wants to go, eased; and its turn rate, eased, for its lean and bend.
		private double wantX;
		private double wantY;
		private double turning;
		// Its own spot round a swimming shoal, in the shoal's frame (ahead, left), as shares of TRAVEL_RADIUS.
		private double spotAhead;
		private double spotLeft;
		// How far along the stop's shape it is (radians), and where it was last heading for there or at its spot, for the
		// debug drawing (NaN if neither).
		private double along;
		private double aimX = Double.NaN;
		private double aimY;
		// Its neighbours, as last looked at: away from those too close, their ways and their middle, and how many.
		private double awayX;
		private double awayY;
		private double wayX;
		private double wayY;
		private double middleX;
		private double middleY;
		private int seen;
		// Its heading's cos and sin when its neighbours were last looked at.
		private double headCos;
		private double headSin;
		// Body length and height (local units), lean and curve now (degrees) and the model's leaning step and frame
		// (tail step or wave pose) shown.
		private double length;
		private double height;
		private double lean;
		private double curve;
		private int bank;
		private int tail;
		// At a sea spot, its kind's tuning, and for one kept at the surface whether it's diving and how far under (0
		// to 1).
		private SeaTuning.Tune tune;
		private boolean diving;
		private double dive;
		// At a sea spot, how far below the water it was last placed (local units), for keeping apart in depth too;
		// and whether it's on its kind's other path.
		private double below;
		private boolean alt;
		// At a sea spot, its own share faster or slower than its kind's wag (-1 to 1, times the kind's wagspread), and
		// how far its head is bent into its turn (degrees), eased.
		private double wagRate;
		private double headBend;
		// Its body's wave poses a beat if it ripples, 0 if its tail bends, and its lean steps (degrees, at least its
		// kind's model step), from its kind's sea tuning.
		private int wavePoses;
		private double leanStep;
		// At a sea spot, the client tick its dash ends (past while not dashing).
		private int dashUntil;

		private Fish(RuneLiteObject object, ThreadLocalRandom random)
		{
			this.object = object;
			speed = (100 + random.nextInt(-SPEED_SPREAD, SPEED_SPREAD + 1)) / 100.0;
			deeper = random.nextDouble();
			orbit = random.nextDouble(-1, 1);
			whim = random.nextDouble(2 * Math.PI);
			for (int k = 0; k < periods.length; k++)
			{
				periods[k] = random.nextInt(WAVE_LEAST, WAVE_MOST + 1);
				phases[k] = random.nextInt(periods[k]);
			}
			wag = random.nextDouble(2 * Math.PI);
		}
	}

	private final Client client;
	private final FishModels models;
	// Share of each shoal's usual count shown (player setting).
	private double amount = 1;
	// Every world entity in sight by its world view, and the clickbox found in it, if any; the shoals with fish.
	private final Map<Integer, WorldEntity> entities = new HashMap<>();
	private final Map<Integer, Integer> clickboxes = new HashMap<>();
	private final Map<Integer, Pack> packs = new HashMap<>();
	// The sea spots' fish, by spot.
	private final Map<NPC, Pack> spots = new HashMap<>();
	private boolean seeThrough;
	private boolean shown = true;

	ShoalFish(Client client, FishModels models)
	{
		this.client = client;
		this.models = models;
	}

	static boolean isClickbox(int id)
	{
		return KINDS.containsKey(id);
	}

	/**
	 * A world entity came into sight: a shoal if a clickbox is found in it, now or when one spawns.
	 */
	void entitySpawned(WorldEntity entity)
	{
		WorldView view = entity.getWorldView();
		if (view == null)
		{
			return;
		}
		entities.put(view.getId(), entity);
		// Spawned again by a map load: its fish carry on.
		Pack pack = packs.get(view.getId());
		if (pack != null)
		{
			pack.entity = entity;
		}
		int clickbox = findClickbox(view);
		if (clickbox != 0)
		{
			clickboxes.put(view.getId(), clickbox);
		}
	}

	void entityDespawned(WorldEntity entity)
	{
		WorldView view = entity.getWorldView();
		if (view != null)
		{
			entities.remove(view.getId());
			// A map load despawns it only to spawn it again; reload() then keeps its fish.
			if (client.getGameState() != GameState.LOADING)
			{
				clickboxes.remove(view.getId());
				removePack(view.getId());
			}
		}
	}

	/**
	 * A game object spawned: a shoal's clickbox gives (or changes) its kind.
	 */
	void objectSpawned(GameObject object)
	{
		if (!isClickbox(object.getId()))
		{
			return;
		}
		WorldView view = object.getWorldView();
		if (view != null)
		{
			clickboxes.put(view.getId(), object.getId());
		}
	}

	/**
	 * Looks for every world entity in sight, as after starting or a map load.
	 */
	void findAll()
	{
		WorldView top = client.getTopLevelWorldView();
		if (top == null)
		{
			return;
		}
		for (WorldEntity entity : top.worldEntities())
		{
			entitySpawned(entity);
		}
	}

	/**
	 * After a map load: finds the world entities again and moves each shoal's fish with the scene; shoals gone lose
	 * theirs.
	 */
	void reload()
	{
		findAll();
		WorldView top = client.getTopLevelWorldView();
		for (Integer view : new ArrayList<>(packs.keySet()))
		{
			Pack pack = packs.get(view);
			if (top == null || !entities.containsKey(view))
			{
				removePack(view);
				clickboxes.remove(view);
				continue;
			}
			rebase(pack, top);
		}
	}

	/**
	 * Moves a pack's fish with the scene after a map load and shows them again there.
	 */
	private static void rebase(Pack pack, WorldView top)
	{
		shift(pack, (pack.baseX - top.getBaseX()) * Perspective.LOCAL_TILE_SIZE,
			(pack.baseY - top.getBaseY()) * Perspective.LOCAL_TILE_SIZE);
		pack.baseX = top.getBaseX();
		pack.baseY = top.getBaseY();
		for (Fish fish : pack.fish)
		{
			fish.object.setActive(false);
			fish.object.setLocation(new LocalPoint((int) fish.x, (int) fish.y, top.getId()), top.getPlane());
			fish.object.setActive(true);
		}
	}

	/**
	 * Starts fish flocking round a sea spot: one fish of each item, round a circle in the spot's radius (local
	 * units).
	 */
	void addSpot(NPC spot, int[] items, double radius)
	{
		WorldView top = client.getTopLevelWorldView();
		LocalPoint at = spot.getLocalLocation();
		if (top == null || at == null || spots.containsKey(spot))
		{
			return;
		}
		ThreadLocalRandom random = ThreadLocalRandom.current();
		Pack pack = new Pack(null, random);
		pack.spot = spot;
		pack.spotAt = spot.getWorldLocation();
		pack.spotRadius = radius;
		pack.x = at.getX();
		pack.y = at.getY();
		pack.baseX = top.getBaseX();
		pack.baseY = top.getBaseY();
		pack.shape = CIRCLE;
		pack.stopped = true;
		// Every kind's shape turned the same way.
		double turn = random.nextDouble(2 * Math.PI);
		pack.shapeCos = Math.cos(turn);
		pack.shapeSin = Math.sin(turn);
		double lengths = 0;
		for (int item : items)
		{
			Fish fish = new Fish(client.createRuneLiteObject(), random);
			if (!wear(fish, item))
			{
				continue;
			}
			SeaTuning.Tune tune = SeaTuning.tune(item);
			fish.tune = tune;
			fish.wag = random.nextDouble(2 * Math.PI);
			fish.wagRate = random.nextDouble(-1, 1);
			// Anywhere within its circle (a hunter on its ring), heading round the spot its way.
			double out = radius * (tune.ring > 0 ? tune.ring : tune.shape * Math.sqrt(random.nextDouble()));
			double angle = random.nextDouble(2 * Math.PI);
			fish.along = angle;
			fish.x = pack.x + out * Math.cos(angle);
			fish.y = pack.y + out * Math.sin(angle);
			fish.facing = angle + pack.way * Math.PI / 2;
			fish.wantX = Math.cos(fish.facing);
			fish.wantY = Math.sin(fish.facing);
			fish.swim = tune.speed * fish.speed;
			fish.object.setLocation(new LocalPoint((int) fish.x, (int) fish.y, top.getId()), top.getPlane());
			fish.object.setActive(true);
			lengths += fish.length;
			pack.fish.add(fish);
		}
		pack.length = pack.fish.isEmpty() ? 64 : lengths / pack.fish.size();
		pack.fish.forEach(fish -> findAlong(pack, fish));
		for (int item : items)
		{
			pack.alts.put(item, 0);
		}
		spots.put(spot, pack);
	}

	/**
	 * A sea spot fish's path now: its kind's, or its other one for a while.
	 */
	private static int pathOf(Fish fish)
	{
		return fish.alt ? fish.tune.altPath : fish.tune.path;
	}

	/**
	 * Where a sea spot fish is along its kind's path, looked for all the way round.
	 */
	private static void findAlong(Pack pack, Fish fish)
	{
		pack.shape = pathOf(fish);
		fish.along = nearest(pack, fish, 0, fish.tune.shape, 0, (int) Math.ceil(2 * Math.PI / ORBIT_STEP));
	}

	boolean hasSpot(NPC spot)
	{
		return spots.containsKey(spot);
	}

	/**
	 * Removes a sea spot's fish; false if it had none.
	 */
	boolean removeSpot(NPC spot)
	{
		Pack pack = spots.remove(spot);
		if (pack == null)
		{
			return false;
		}
		pack.fish.forEach(fish -> fish.object.setActive(false));
		return true;
	}

	/**
	 * Removes every sea spot's fish.
	 */
	void removeSpots()
	{
		for (Pack pack : spots.values())
		{
			pack.fish.forEach(fish -> fish.object.setActive(false));
		}
		spots.clear();
	}

	/**
	 * Gives every sea spot fish its kind's tuning again, after it changed.
	 */
	void retuneSpots()
	{
		for (Pack pack : spots.values())
		{
			for (Fish fish : pack.fish)
			{
				int path = pathOf(fish);
				fish.tune = SeaTuning.tune(fish.item);
				// A new path: found on it afresh.
				if (pathOf(fish) != path)
				{
					findAlong(pack, fish);
				}
			}
		}
	}

	/**
	 * Gives every fish its kind's wave poses and lean steps again, after the sea tuning changed.
	 */
	void retuneModels()
	{
		for (Pack pack : packs.values())
		{
			pack.fish.forEach(ShoalFish::retuneModel);
		}
		for (Pack pack : spots.values())
		{
			pack.fish.forEach(ShoalFish::retuneModel);
		}
	}

	private static void retuneModel(Fish fish)
	{
		fish.wavePoses = FishModels.wavePoses(fish.item);
		fish.leanStep = SeaTuning.tune(fish.item).leanStep;
	}

	/**
	 * After a map load: each sea spot's fish go with the spot now at the same place (matched by world location and
	 * id), moved with the scene; spots no longer in sight lose theirs.
	 */
	void reloadSpots(Iterable<? extends NPC> npcs)
	{
		WorldView top = client.getTopLevelWorldView();
		Map<NPC, Pack> kept = new HashMap<>();
		for (NPC npc : npcs)
		{
			for (Pack pack : spots.values())
			{
				if (pack.spot.getId() == npc.getId() && pack.spotAt.equals(npc.getWorldLocation())
					&& !kept.containsValue(pack))
				{
					pack.spot = npc;
					kept.put(npc, pack);
					break;
				}
			}
		}
		for (Pack pack : spots.values())
		{
			if (top == null || !kept.containsValue(pack))
			{
				pack.fish.forEach(fish -> fish.object.setActive(false));
			}
		}
		spots.clear();
		if (top != null)
		{
			kept.values().forEach(pack -> rebase(pack, top));
			spots.putAll(kept);
		}
	}

	/**
	 * How many fish there are at the sea spots, for the debug panel.
	 */
	int spotFishCount()
	{
		int count = 0;
		for (Pack pack : spots.values())
		{
			count += pack.fish.size();
		}
		return count;
	}

	/**
	 * Moves a shoal's middle and fish by so much (local units), as when the scene shifts under them.
	 */
	private static void shift(Pack pack, double dx, double dy)
	{
		pack.x += dx;
		pack.y += dy;
		for (Fish fish : pack.fish)
		{
			fish.x += dx;
			fish.y += dy;
		}
	}

	/**
	 * The shoal clickbox in a world view, or 0.
	 */
	private static int findClickbox(WorldView view)
	{
		if (view.getScene() == null)
		{
			return 0;
		}
		for (Tile[][] plane : view.getScene().getTiles())
		{
			for (Tile[] row : plane)
			{
				for (Tile tile : row)
				{
					for (GameObject object : tile == null ? new GameObject[0] : tile.getGameObjects())
					{
						if (object != null && isClickbox(object.getId()))
						{
							return object.getId();
						}
					}
				}
			}
		}
		return 0;
	}

	/**
	 * Moves every shoal's fish, each client tick; starts fish at shoals that have a kind and are in the scene.
	 */
	void swim()
	{
		WorldView top = client.getTopLevelWorldView();
		if (top == null || client.getGameState() != GameState.LOGGED_IN)
		{
			return;
		}
		int cycle = client.getGameCycle();
		ThreadLocalRandom random = ThreadLocalRandom.current();
		for (Pack pack : spots.values())
		{
			LocalPoint at = pack.spot.getLocalLocation();
			if (at != null)
			{
				moveSpot(pack, at, top, cycle);
			}
		}
		if (!shown)
		{
			return;
		}
		for (Map.Entry<Integer, Integer> entry : clickboxes.entrySet())
		{
			WorldEntity entity = entities.get(entry.getKey());
			LocalPoint at = entity == null ? null : entity.getLocalLocation();
			Pack pack = packs.get(entry.getKey());
			if (at == null || at.getWorldView() != top.getId() || !inScene(top, at))
			{
				if (pack != null)
				{
					removePack(entry.getKey());
				}
				continue;
			}
			if (pack == null)
			{
				pack = start(entity, entry.getValue(), at, top, random);
				packs.put(entry.getKey(), pack);
			}
			else if (pack.clickbox != entry.getValue())
			{
				changeKind(pack, entry.getValue(), cycle, random);
			}
			move(pack, at, top, cycle);
		}
	}

	private static boolean inScene(WorldView view, LocalPoint at)
	{
		return at.getX() >= 0 && at.getY() >= 0 && at.getX() < view.getSizeX() * Perspective.LOCAL_TILE_SIZE
			&& at.getY() < view.getSizeY() * Perspective.LOCAL_TILE_SIZE;
	}

	/**
	 * Starts a shoal's fish round it, mostly heading one way.
	 */
	private Pack start(WorldEntity entity, int clickbox, LocalPoint at, WorldView top, ThreadLocalRandom random)
	{
		Pack pack = new Pack(entity, random);
		pack.clickbox = clickbox;
		pack.x = at.getX();
		pack.y = at.getY();
		pack.baseX = top.getBaseX();
		pack.baseY = top.getBaseY();
		int[][] kinds = kinds(clickbox);
		int count = (int) Math.round(COUNTS.getOrDefault(kinds[0][0], 24) * amount);
		double way = random.nextDouble(2 * Math.PI);
		double lengths = 0;
		for (int n = 0; n < count; n++)
		{
			Fish fish = new Fish(client.createRuneLiteObject(), random);
			if (!wear(fish, pick(kinds, random)))
			{
				continue;
			}
			double out = RADIUS * 0.6 * Math.sqrt(random.nextDouble());
			double angle = random.nextDouble(2 * Math.PI);
			fish.x = pack.x + out * Math.cos(angle);
			fish.y = pack.y + out * Math.sin(angle);
			fish.facing = way + random.nextDouble(-0.4, 0.4);
			fish.wantX = Math.cos(fish.facing);
			fish.wantY = Math.sin(fish.facing);
			// A spot in the teardrop, picked evenly.
			do
			{
				fish.spotAhead = random.nextDouble(-SPOT * TAIL, SPOT);
				fish.spotLeft = random.nextDouble(-SPOT, SPOT);
			}
			while (!inDrop(fish.spotAhead, fish.spotLeft));
			fish.swim = CRUISE * fish.speed;
			fish.object.setLocation(new LocalPoint((int) fish.x, (int) fish.y, top.getId()), top.getPlane());
			fish.object.setActive(true);
			lengths += fish.length;
			pack.fish.add(fish);
		}
		pack.length = pack.fish.isEmpty() ? 64 : lengths / pack.fish.size();
		return pack;
	}

	/**
	 * One of a fish's waves now, -1 to 1.
	 */
	private static double wave(Fish fish, int k, int cycle)
	{
		return Math.sin(2 * Math.PI * ((cycle + fish.phases[k]) % fish.periods[k]) / fish.periods[k]);
	}

	/**
	 * Gives a fish a kind's model; false if it can't be made.
	 */
	private boolean wear(Fish fish, int item)
	{
		FishModels.Look look = FishModels.look(item);
		Model model = models.model(item, look.size, 0, 0);
		if (model == null)
		{
			return false;
		}
		fish.item = item;
		fish.look = look;
		fish.bank = 0;
		fish.tail = 0;
		// Its wave poses or wag shapes, made ahead.
		fish.wavePoses = FishModels.wavePoses(item);
		fish.leanStep = SeaTuning.tune(item).leanStep;
		for (int pose = 0; pose < fish.wavePoses; pose++)
		{
			models.queue(item, look.size, 0, 0, FishModels.WAVE_FRAME + pose, false);
		}
		int most = fish.wavePoses > 0 ? -1 : tailMost(item);
		for (int step = -most; step <= most; step++)
		{
			models.queue(item, look.size, 0, 0, step & 15, false);
		}
		int points = model.getVerticesCount();
		fish.length = Math.max(FishModels.spread(model.getVerticesX(), points),
			FishModels.spread(model.getVerticesZ(), points));
		fish.height = FishModels.spread(model.getVerticesY(), points);
		fish.object.setModel(model);
		return true;
	}

	/**
	 * A shoal's kinds and odds by its clickbox, or FORCED's alone.
	 */
	private static int[][] kinds(int clickbox)
	{
		return FORCED != 0 ? new int[][]{{FORCED}, {100}} : KINDS.get(clickbox);
	}

	/**
	 * A kind by its odds.
	 */
	private static int pick(int[][] kinds, ThreadLocalRandom random)
	{
		int roll = random.nextInt(100);
		for (int k = 0; k < kinds[0].length; k++)
		{
			roll -= kinds[1][k];
			if (roll < 0)
			{
				return kinds[0][k];
			}
		}
		return kinds[0][kinds[0].length - 1];
	}

	/**
	 * A shoal turned special or back: its fish change over to the new mix at random times.
	 */
	private static void changeKind(Pack pack, int clickbox, int cycle, ThreadLocalRandom random)
	{
		pack.clickbox = clickbox;
		int[][] kinds = kinds(clickbox);
		for (Fish fish : pack.fish)
		{
			fish.changeTo = pick(kinds, random);
			fish.changeAt = cycle + random.nextInt(CHANGE_CYCLES);
		}
	}

	/**
	 * Follows a shoal's middle to where the game shows it, then moves each of its fish by flocking.
	 */
	private void move(Pack pack, LocalPoint at, WorldView top, int cycle)
	{
		ThreadLocalRandom random = ThreadLocalRandom.current();
		// The scene shifted under it (a map load): its fish move with it.
		if (top.getBaseX() != pack.baseX || top.getBaseY() != pack.baseY)
		{
			shift(pack, (pack.baseX - top.getBaseX()) * Perspective.LOCAL_TILE_SIZE,
				(pack.baseY - top.getBaseY()) * Perspective.LOCAL_TILE_SIZE);
			pack.baseX = top.getBaseX();
			pack.baseY = top.getBaseY();
		}
		// How the middle moved, eased; a jump no shoal could swim moves the fish with it, and a step after a stall
		// counts as no more than a shoal's top speed.
		double mx = at.getX() - pack.x;
		double my = at.getY() - pack.y;
		double moved = hypot(mx, my);
		if (moved > JUMP)
		{
			shift(pack, mx, my);
			mx = 0;
			my = 0;
		}
		else if (moved > SHOAL_TOP)
		{
			mx *= SHOAL_TOP / moved;
			my *= SHOAL_TOP / moved;
		}
		pack.x = at.getX();
		pack.y = at.getY();
		pack.vx += (mx - pack.vx) * VELOCITY_EASE;
		pack.vy += (my - pack.vy) * VELOCITY_EASE;
		double shoalSpeed = hypot(pack.vx, pack.vy);
		// At a stop while its ripples show the stop bar.
		NPC ripples = ripples(pack.entity.getWorldView());
		boolean swimming = ripples == null || !atStop(ripples);
		pack.moving += ((swimming ? 1 : 0) - pack.moving) * MOVING_EASE;
		// A new shape to stream round on arriving at a stop, when its depth changes during one, and every SHAPE_EVERY.
		int depthAnimation = ripples == null ? -1 : ripples.getAnimation();
		boolean deepened = depthAnimation != pack.depthAnimation && pack.depthAnimation != -1 && depthAnimation != -1;
		pack.depthAnimation = depthAnimation;
		if (!swimming && (!pack.stopped || deepened || SHAPE_EVERY > 0 && cycle - pack.shapedAt >= SHAPE_EVERY))
		{
			pickShape(pack, random, pack.stopped);
			pack.shapedAt = cycle;
		}
		pack.stopped = !swimming;
		// Depth, only seen through 117 HD's water.
		double wanted = seeThrough && ripples != null ? depth(ripples) : 0;
		pack.depth += (wanted - pack.depth) * DEPTH_EASE;
		int water = Perspective.getTileHeight(client, at, top.getPlane());
		if (cycle % NEIGHBOUR_EVERY == 0)
		{
			neighbours(pack);
		}
		double shoalWayX = shoalSpeed > 0.1 ? pack.vx / shoalSpeed : 0;
		double shoalWayY = shoalSpeed > 0.1 ? pack.vy / shoalSpeed : 0;
		double fastest = TOP * Math.max(CRUISE, shoalSpeed);
		// The flocking weights and radius, from the stop's to the travelling ones as the shoal swims.
		double m = pack.moving;
		double separate = SEPARATE + (TRAVEL_SEPARATE - SEPARATE) * m;
		double align = ALIGN + (TRAVEL_ALIGN - ALIGN) * m;
		double cohere = COHERE + (TRAVEL_COHERE - COHERE) * m;
		double seekWeight = SEEK + (TRAVEL_SEEK - SEEK) * m;
		double radius = RADIUS + (TRAVEL_RADIUS - RADIUS) * m;
		// The gentle zone of the pull back at a stop, round the middle: reaching past the shape streamed round, so the
		// pull doesn't drag fish off it.
		double shapeReach = ORBIT_RADIUS * shapeSize(pack) * (1 + ORBIT_SPREAD) * 1.1;
		pack.free = radius + Math.max(0, Math.max(ORBIT_RADIUS * 1.5, shapeReach) - radius) * Math.min(1, ORBIT);
		for (Fish fish : pack.fish)
		{
			if (fish.changeTo >= 0 && cycle >= fish.changeAt)
			{
				wear(fish, fish.changeTo);
				fish.changeTo = -1;
			}
			// Back towards the shoal, gently within the radius and harder the further out.
			double toX = pack.x - fish.x;
			double toY = pack.y - fish.y;
			double apart = Math.max(1, hypot(toX, toY));
			// While it swims, the fish's own spot in the teardrop round it.
			driftSpot(fish, random);
			double spotX = pack.x + (fish.spotAhead * shoalWayX - fish.spotLeft * shoalWayY) * TRAVEL_RADIUS - fish.x;
			double spotY = pack.y + (fish.spotAhead * shoalWayY + fish.spotLeft * shoalWayX) * TRAVEL_RADIUS - fish.y;
			double fromSpot = Math.max(1, hypot(spotX, spotY));
			// The pull back: at a stop towards the middle, gently within the free zone; while it swims towards its spot,
			// beyond TRAVEL_LEASH of it, so the leash has the teardrop's shape. Both harder the further out.
			double home = seekWeight * (1 - pack.moving)
				* Math.min(SEEK_MOST, SEEK_LEAST + Math.max(0, apart - pack.free) / radius);
			double leash = seekWeight * pack.moving * Math.min(SEEK_MOST, Math.max(0, fromSpot - TRAVEL_LEASH) / radius);
			// The way to steer: flocking, the shoal, and the shoal's way while it swims.
			double steerX = toX / apart * home + spotX / fromSpot * leash + shoalWayX * FOLLOW * pack.moving;
			double steerY = toY / apart * home + spotY / fromSpot * leash + shoalWayY * FOLLOW * pack.moving;
			// While it swims, firmly towards its spot, so the school takes its shape.
			double spot = TRAVEL_SPOT * pack.moving * Math.min(1, fromSpot / SPOT_NEAR);
			if (pack.moving > 0.5)
			{
				fish.aimX = fish.x + spotX;
				fish.aimY = fish.y + spotY;
			}
			steerX += spotX / fromSpot * spot;
			steerY += spotY / fromSpot * spot;
			// At a stop, streaming round its own copy of the stop's shape, wobbling in size, towards a spot just on
			// from its nearest point; crossing shapes held harder and tighter.
			boolean crossing = pack.shape != CIRCLE;
			double orbit = ORBIT * (1 - pack.moving) * (crossing ? SHAPE_HOLD : 1);
			if (orbit > 0)
			{
				double spread = ORBIT_SPREAD * (crossing ? SHAPE_CALM : 1);
				double scale = 1 + spread * (0.6 * fish.orbit + 0.4 * wave(fish, 2, cycle));
				fish.along = nearest(pack, fish, fish.along, scale, -ORBIT_LOOK, 2 * ORBIT_LOOK);
				pathAt(pack, fish.along, scale);
				double fromX = pack.pathX;
				double fromY = pack.pathY;
				pathAt(pack, fish.along + pack.way * ORBIT_STEP, scale);
				double step = Math.max(1, hypot(pack.pathX - fromX, pack.pathY - fromY));
				pathAt(pack, fish.along + pack.way * ORBIT_STEP * ORBIT_LEAD / step, scale);
				double aimX = pack.x + pack.pathX - fish.x;
				double aimY = pack.y + pack.pathY - fish.y;
				fish.aimX = pack.x + pack.pathX;
				fish.aimY = pack.y + pack.pathY;
				double aim = Math.max(1, hypot(aimX, aimY));
				steerX += aimX / aim * orbit;
				steerY += aimY / aim * orbit;
			}
			// Its own whim, wandering.
			fish.whim += random.nextDouble(-WHIM_TURN, WHIM_TURN);
			double whim = (WHIM + (TRAVEL_WHIM - WHIM) * pack.moving)
				* (crossing ? 1 - (1 - SHAPE_CALM) * (1 - pack.moving) : 1);
			steerX += Math.cos(fish.whim) * whim;
			steerY += Math.sin(fish.whim) * whim;
			if (fish.seen > 0)
			{
				// Krill keep together more.
				double together = cohere * (fish.item == FishModels.SHOAL_KRILL ? KRILL_COHERE : 1);
				// Pushed apart the harder the more crowded; each way made a unit long first (none if it has none).
				double awayLength = hypot(fish.awayX, fish.awayY);
				double away = awayLength < 1e-9 ? 0 : separate * Math.min(SEPARATE_MOST, awayLength) / awayLength;
				double wayLength = hypot(fish.wayX, fish.wayY);
				double alongside = wayLength < 1e-9 ? 0 : align / wayLength;
				double inX = fish.middleX - fish.x;
				double inY = fish.middleY - fish.y;
				double inLength = hypot(inX, inY);
				double inward = inLength < 1e-9 ? 0 : together / inLength;
				steerX += fish.awayX * away + fish.wayX * alongside + inX * inward;
				steerY += fish.awayY * away + fish.wayY * alongside + inY * inward;
			}
			// The way it wants to go eases to that, so it holds a course; it turns that way, only so fast, and no tighter
			// than its body allows.
			double steer = hypot(steerX, steerY);
			if (steer > 0.01)
			{
				fish.wantX += (steerX / steer - fish.wantX) * STEER_EASE;
				fish.wantY += (steerY / steer - fish.wantY) * STEER_EASE;
			}
			double most = turning(fish, fish.swim);
			double turned = 0;
			if (hypot(fish.wantX, fish.wantY) > 0.01)
			{
				double turn = Math.IEEEremainder(Math.atan2(fish.wantY, fish.wantX) - fish.facing, 2 * Math.PI);
				turned = Math.max(-most, Math.min(most, turn));
				fish.facing += turned;
			}
			// Lean and bend follow its turning, eased, and stay straight through the smallest turns.
			fish.turning += (turned - fish.turning) * TURN_EASE;
			double share = fish.turning / most;
			share = Math.abs(share) < TURN_DEAD ? 0 : share - Math.signum(share) * TURN_DEAD;
			// Speed: cruising at a stop; while the shoal swims, its speed, more with its spot ahead and less with it behind;
			// faster still beyond the radius from the middle at a stop, or from its spot while it swims.
			double swell = SWELL * wave(fish, 0, cycle);
			double cruise = CRUISE * fish.speed * (1 + swell);
			double ahead = (spotX * shoalWayX + spotY * shoalWayY) / radius;
			double keep = shoalSpeed * (1 + AHEAD * Math.max(-1, Math.min(1, ahead)) + TRAVEL_SWELL * swell);
			double want = cruise * (1 - pack.moving) + Math.max(keep, SLOWEST) * pack.moving
				+ Math.max(0, apart * (1 - pack.moving) + fromSpot * pack.moving - radius) * CATCH_UP;
			want = Math.max(SLOWEST, Math.min(fastest, want));
			fish.swim += (want - fish.swim) * SPEED_EASE;
			fish.x += fish.swim * Math.cos(fish.facing);
			fish.y += fish.swim * Math.sin(fish.facing);
			// Leaning into the turn, harder the faster and tighter; a left turn (turned above 0) leans left.
			double lean = Math.max(-LEAN_MOST, Math.min(LEAN_MOST, -LEAN * fish.swim * share * most));
			fish.lean += (lean - fish.lean) * LEAN_EASE;
			// The tail follows the turn, as much as the turn is of its sharpest.
			fish.curve += (-BEND * BEND_FULL * share - fish.curve) * LEAN_EASE;
			// The tail wags at its speed, capped, in stepped poses.
			double effort = Math.min(WAG_TOP, fish.swim);
			double quick = Math.max(0, Math.min(1, (effort - SLOWEST) / Math.max(0.1, WAG_TOP - SLOWEST)));
			double fast = fish.item == ItemID.RAW_MARLIN ? WAG_FAST * MARLIN_WAG_FAST : WAG_FAST;
			double beats = WAG_SLOW + (fast - WAG_SLOW) * quick;
			fish.wag = (fish.wag + 2 * Math.PI * beats / 50) % (2 * Math.PI);
			double pace = Math.min(1, Math.max(effort, SLOWEST) / REFERENCE_SPEED);
			double pose = (Math.floor(fish.wag / (2 * Math.PI) * WAG_FRAMES) + 0.5) * 2 * Math.PI / WAG_FRAMES;
			place(fish, water + pack.depth + WANDER_DEPTH * (1 + wave(fish, 1, cycle)) / 2);
			lean(fish, fish.curve + TAIL_WAG * pace * Math.sin(pose));
		}
	}

	/**
	 * Moves a sea spot's fish by flocking round its circle (hunters their ring), each by its kind's tuning.
	 */
	private void moveSpot(Pack pack, LocalPoint at, WorldView top, int cycle)
	{
		ThreadLocalRandom random = ThreadLocalRandom.current();
		// The scene shifted under it (a map load): its fish move with it.
		if (top.getBaseX() != pack.baseX || top.getBaseY() != pack.baseY)
		{
			shift(pack, (pack.baseX - top.getBaseX()) * Perspective.LOCAL_TILE_SIZE,
				(pack.baseY - top.getBaseY()) * Perspective.LOCAL_TILE_SIZE);
			pack.baseX = top.getBaseX();
			pack.baseY = top.getBaseY();
		}
		pack.x = at.getX();
		pack.y = at.getY();
		int water = Perspective.getTileHeight(client, at, top.getPlane());
		if (cycle % NEIGHBOUR_EVERY == 0)
		{
			neighbours(pack);
		}
		// Now and then a kind's fish all take its other path for a while, then go back.
		for (Map.Entry<Integer, Integer> entry : pack.alts.entrySet())
		{
			SeaTuning.Tune t = SeaTuning.tune(entry.getKey());
			boolean on = entry.getValue() > 0;
			if (on ? cycle >= entry.getValue() : t.altEvery > 0 && random.nextDouble() * t.altEvery * 50 < 1)
			{
				entry.setValue(on ? 0 : cycle + Math.max(1, (int) (t.altFor * 50)));
				for (Fish fish : pack.fish)
				{
					if (fish.item == entry.getKey())
					{
						fish.alt = !on;
						findAlong(pack, fish);
					}
				}
			}
		}
		for (Fish fish : pack.fish)
		{
			SeaTuning.Tune t = fish.tune;
			boolean ringed = t.ring > 0;
			double toX = pack.x - fish.x;
			double toY = pack.y - fish.y;
			double apart = Math.max(1, hypot(toX, toY));
			// The pull back to the spot: gentle within reach of its circle and harder beyond; a hunter's only beyond
			// its ring.
			double circle = pack.spotRadius * (ringed ? t.ring : t.shape);
			double free = ringed ? circle * RING_FREE
				: t.radius + Math.max(0, Math.max(circle * 1.5, circle * (1 + t.circleSpread) * 1.1) - t.radius)
				* Math.min(1, t.orbit);
			double home = t.seek * Math.min(SEEK_MOST, (ringed ? 0 : SEEK_LEAST) + Math.max(0, apart - free) / t.radius);
			double steerX = toX / apart * home;
			double steerY = toY / apart * home;
			// Round its circle, its own size wobbling, or its ring, towards a point just on from its nearest.
			if (t.orbit > 0)
			{
				if (ringed)
				{
					ringAim(pack, fish, circle);
				}
				else
				{
					// Its kind's path; a circle's lead straight from its radius, another's from a step along it.
					pack.shape = pathOf(fish);
					double scale = t.shape * (1 + t.circleSpread * (0.6 * fish.orbit + 0.4 * wave(fish, 2, cycle)));
					fish.along = nearest(pack, fish, fish.along, scale, -ORBIT_LOOK, 2 * ORBIT_LOOK);
					double lead = ORBIT_LEAD / Math.max(1, pack.spotRadius * scale);
					if (pack.shape != CIRCLE)
					{
						pathAt(pack, fish.along, scale);
						double fromX = pack.pathX;
						double fromY = pack.pathY;
						pathAt(pack, fish.along + pack.way * ORBIT_STEP, scale);
						lead = ORBIT_STEP * ORBIT_LEAD / Math.max(1, hypot(pack.pathX - fromX, pack.pathY - fromY));
					}
					pathAt(pack, fish.along + pack.way * lead, scale);
				}
				double aimX = pack.x + pack.pathX - fish.x;
				double aimY = pack.y + pack.pathY - fish.y;
				fish.aimX = pack.x + pack.pathX;
				fish.aimY = pack.y + pack.pathY;
				double aim = Math.max(1, hypot(aimX, aimY));
				steerX += aimX / aim * t.orbit;
				steerY += aimY / aim * t.orbit;
			}
			// Its own whim, wandering.
			fish.whim += random.nextDouble(-WHIM_TURN, WHIM_TURN);
			steerX += Math.cos(fish.whim) * t.wander;
			steerY += Math.sin(fish.whim) * t.wander;
			// Pushed apart from any too close, the harder the more crowded; along and towards its own kind near.
			double awayLength = hypot(fish.awayX, fish.awayY);
			if (awayLength > 1e-9)
			{
				double away = t.separate * Math.min(SEPARATE_MOST, awayLength) / awayLength;
				steerX += fish.awayX * away;
				steerY += fish.awayY * away;
			}
			if (fish.seen > 0)
			{
				double wayLength = hypot(fish.wayX, fish.wayY);
				double alongside = wayLength < 1e-9 ? 0 : t.align / wayLength;
				double inX = fish.middleX - fish.x;
				double inY = fish.middleY - fish.y;
				double inLength = hypot(inX, inY);
				double inward = inLength < 1e-9 ? 0 : t.cohere / inLength;
				steerX += fish.wayX * alongside + inX * inward;
				steerY += fish.wayY * alongside + inY * inward;
			}
			// Its way eases to that; it turns that way only so fast, and no tighter than its body allows.
			double steer = hypot(steerX, steerY);
			if (steer > 0.01)
			{
				fish.wantX += (steerX / steer - fish.wantX) * t.steer;
				fish.wantY += (steerY / steer - fish.wantY) * t.steer;
			}
			double most = Math.min(t.turn, Math.max(TURN_LEAST, fish.swim / (t.arc * Math.max(1, fish.length))));
			double turned = 0;
			if (hypot(fish.wantX, fish.wantY) > 0.01)
			{
				double turn = Math.IEEEremainder(Math.atan2(fish.wantY, fish.wantX) - fish.facing, 2 * Math.PI);
				turned = Math.max(-most, Math.min(most, turn));
				fish.facing += turned;
			}
			fish.turning += (turned - fish.turning) * TURN_EASE;
			double share = fish.turning / most;
			share = Math.abs(share) < TURN_DEAD ? 0 : share - Math.signum(share) * TURN_DEAD;
			// Speed: cruising with a swell, faster beyond its circle's reach (a hunter's ring); now and then a dash.
			if (t.dashEvery > 0 && cycle >= fish.dashUntil && random.nextDouble() * t.dashEvery * 50 < 1)
			{
				fish.dashUntil = cycle + (int) (t.dashFor * 50 * random.nextDouble(0.5, 1.5));
			}
			double swell = t.swell * wave(fish, 0, cycle);
			double want = cycle < fish.dashUntil ? t.dash * t.speed * fish.speed
				: t.speed * fish.speed * (1 + swell) + Math.max(0, apart - (ringed ? free : t.radius)) * CATCH_UP;
			want = Math.max(t.slowest, Math.min(Math.max(TOP, t.dash) * t.speed, want));
			fish.swim += (want - fish.swim) * (want < fish.swim && t.slowEase > 0 ? t.slowEase : SPEED_EASE);
			fish.x += fish.swim * Math.cos(fish.facing);
			fish.y += fish.swim * Math.sin(fish.facing);
			// Leaning and bending into the turn; the tail wags at its speed in stepped poses.
			double lean = Math.max(-LEAN_MOST, Math.min(LEAN_MOST, -t.lean * fish.swim * share * most));
			fish.lean += (lean - fish.lean) * LEAN_EASE;
			fish.curve += (-t.bend * BEND_FULL * share - fish.curve) * LEAN_EASE;
			fish.headBend += (-t.headBend * share - fish.headBend) * LEAN_EASE;
			double effort = Math.min(t.wagTop, fish.swim);
			double quick = Math.max(0, Math.min(1, (effort - t.slowest) / Math.max(0.1, t.wagTop - t.slowest)));
			double beats = (t.beats + (t.fastBeats - t.beats) * quick) * (1 + t.wagSpread * fish.wagRate);
			fish.wag = (fish.wag + 2 * Math.PI * beats / 50) % (2 * Math.PI);
			double pace = Math.min(1, Math.max(effort, t.slowest) / REFERENCE_SPEED);
			double pose = (Math.floor(fish.wag / (2 * Math.PI) * t.poses) + 0.5) * 2 * Math.PI / t.poses;
			// With 117 HD all under the water at its own depth, drifting; one kept at the surface (and any without 117
			// HD) at its kind's sink, though now and then going under for a while.
			show(fish);
			double spread = t.depthSpread * fish.deeper;
			if (t.layer > 0)
			{
				// In layers its kind's layer heights apart.
				double layer = Math.max(1, fish.height * t.layer);
				int layers = (int) (t.depthSpread / layer) + 1;
				spread = Math.min(layers - 1, (int) (fish.deeper * layers)) * layer;
			}
			double under = fish.height + UNDER_CLEAR + spread + t.drift * (1 + wave(fish, 1, cycle)) / 2 + t.depth;
			if (seeThrough && t.surface && t.dives > 0
				&& random.nextDouble() * 50 * Math.max(0.1, fish.diving ? t.diveTime : t.dives) < 1)
			{
				fish.diving = !fish.diving;
			}
			fish.dive += ((fish.diving ? 1 : 0) - fish.dive) * DIVE_EASE;
			double z = !seeThrough ? fish.look.sink
				: t.surface ? fish.look.sink + (under - fish.look.sink) * fish.dive : under;
			fish.below = z;
			fish.object.setZ((int) Math.round(water + z));
			lean(fish, fish.curve + t.wag * pace * Math.sin(pose));
		}
	}

	/**
	 * Where a sea spot hunter heads on its ring (local units from the spot), ORBIT_LEAD on round from it, into pathX
	 * and pathY.
	 */
	private static void ringAim(Pack pack, Fish fish, double ring)
	{
		double radius = ring * (1 + RING_SPREAD * fish.orbit);
		double on = Math.atan2(fish.y - pack.y, fish.x - pack.x) + pack.way * ORBIT_LEAD / radius;
		pack.pathX = radius * Math.cos(on);
		pack.pathY = radius * Math.sin(on);
	}

	/**
	 * A shoal arriving at a stop picks the shape its fish stream round, turned any way, and each fish finds where it is
	 * along it.
	 */
	private static void pickShape(Pack pack, ThreadLocalRandom random, boolean change)
	{
		// Changing mid stop, a different shape where the shares allow; shoals with marlin always circle.
		int was = pack.shape;
		boolean marlin = pack.fish.stream().anyMatch(fish -> fish.item == ItemID.RAW_MARLIN);
		for (int tries = 0; tries < (marlin ? 0 : change ? 8 : 1); tries++)
		{
			double roll = random.nextDouble();
			pack.shape = roll < FIGURE_EIGHT_SHARE ? FIGURE_EIGHT
				: roll < FIGURE_EIGHT_SHARE + LISSAJOUS_SHARE ? LISSAJOUS : CIRCLE;
			if (pack.shape != was)
			{
				break;
			}
		}
		pack.shape = marlin ? CIRCLE : pack.shape;
		double turn = random.nextDouble(2 * Math.PI);
		pack.shapeCos = Math.cos(turn);
		pack.shapeSin = Math.sin(turn);
		int all = (int) Math.ceil(2 * Math.PI / ORBIT_STEP);
		for (Fish fish : pack.fish)
		{
			fish.along = nearest(pack, fish, 0, 1, 0, all);
		}
	}

	/**
	 * How far along the stop's shape (scaled) the point nearest a fish is, looking from steps before a start to steps
	 * after it, each ORBIT_STEP the shoal's way.
	 */
	private static double nearest(Pack pack, Fish fish, double start, double scale, int from, int to)
	{
		double half = orbitRadius(pack) * shapeSize(pack) * scale;
		double first = start + pack.way * from * ORBIT_STEP;
		// The angle, twice it and three times it as cos and sin, each step turned on by the step's (the shoal's way).
		double cos1 = Math.cos(first);
		double sin1 = Math.sin(first);
		double cos2 = pack.shape == LISSAJOUS ? Math.cos(2 * first) : 0;
		double sin2 = pack.shape == LISSAJOUS ? Math.sin(2 * first) : 0;
		double cos3 = pack.shape == LISSAJOUS ? Math.cos(3 * first) : 0;
		double sin3 = pack.shape == LISSAJOUS ? Math.sin(3 * first) : 0;
		double best = start;
		double bestSquared = Double.MAX_VALUE;
		for (int k = from; k <= to; k++)
		{
			shapePoint(pack, half, cos1, sin1, sin2, cos3);
			double dx = pack.x + pack.pathX - fish.x;
			double dy = pack.y + pack.pathY - fish.y;
			double squared = dx * dx + dy * dy;
			if (squared < bestSquared)
			{
				bestSquared = squared;
				best = start + pack.way * k * ORBIT_STEP;
			}
			double next = cos1 * STEP_COS - pack.way * sin1 * STEP_SIN;
			sin1 = sin1 * STEP_COS + pack.way * cos1 * STEP_SIN;
			cos1 = next;
			if (pack.shape == LISSAJOUS)
			{
				next = cos2 * STEP2_COS - pack.way * sin2 * STEP2_SIN;
				sin2 = sin2 * STEP2_COS + pack.way * cos2 * STEP2_SIN;
				cos2 = next;
				next = cos3 * STEP3_COS - pack.way * sin3 * STEP3_SIN;
				sin3 = sin3 * STEP3_COS + pack.way * cos3 * STEP3_SIN;
				cos3 = next;
			}
		}
		return best % (2 * Math.PI);
	}

	/**
	 * How wide the stop's shape is, of the circle.
	 */
	private static double shapeSize(Pack pack)
	{
		// A sea spot's kinds size theirs by their own tuning.
		return pack.spot != null ? 1
			: pack.shape == FIGURE_EIGHT ? FIGURE_EIGHT_SIZE : pack.shape == LISSAJOUS ? LISSAJOUS_SIZE : 1;
	}

	/**
	 * A point on the stop's shape, so far along (radians) and scaled, from the shoal's middle, into pathX and pathY: a
	 * circle of orbitRadius(), a figure 8, or a 3:2 Lissajous loop, each shapeSize times as wide; turned by its turn.
	 */
	private static void pathAt(Pack pack, double along, double scale)
	{
		double half = orbitRadius(pack) * shapeSize(pack) * scale;
		if (pack.shape == LISSAJOUS)
		{
			shapePoint(pack, half, 0, 0, Math.sin(2 * along), Math.cos(3 * along));
		}
		else
		{
			shapePoint(pack, half, Math.cos(along), Math.sin(along), 0, 0);
		}
	}

	/**
	 * The stop's shape's point, half its width, from its angle's cos and sin (circle, figure 8), or twice the angle's
	 * sin and three times its cos (3:2 Lissajous), into pathX and pathY.
	 */
	private static void shapePoint(Pack pack, double half, double cos1, double sin1, double sin2, double cos3)
	{
		double x;
		double y;
		if (pack.shape == FIGURE_EIGHT)
		{
			x = half * cos1;
			y = half * sin1 * cos1;
		}
		else if (pack.shape == LISSAJOUS)
		{
			x = half * cos3;
			y = half * sin2;
		}
		else
		{
			x = half * cos1;
			y = half * sin1;
		}
		pack.pathX = x * pack.shapeCos - y * pack.shapeSin;
		pack.pathY = x * pack.shapeSin + y * pack.shapeCos;
	}

	/**
	 * Lets a fish's spot round a swimming shoal drift about, staying within SPOT.
	 */
	private static void driftSpot(Fish fish, ThreadLocalRandom random)
	{
		double ahead = fish.spotAhead + random.nextDouble(-SPOT_DRIFT, SPOT_DRIFT);
		double left = fish.spotLeft + random.nextDouble(-SPOT_DRIFT, SPOT_DRIFT);
		if (inDrop(ahead, left))
		{
			fish.spotAhead = ahead;
			fish.spotLeft = left;
		}
		else
		{
			// Outside (as when the shape is tuned smaller): drawn back in towards the middle of the drop.
			fish.spotAhead += (-SPOT * TAIL / 3 - fish.spotAhead) * SPOT_DRIFT;
			fish.spotLeft -= fish.spotLeft * SPOT_DRIFT;
		}
	}

	/**
	 * Whether a spot (ahead, left, shares of TRAVEL_RADIUS) is in the teardrop round a swimming shoal: a half circle of
	 * SPOT ahead, narrowing to a point TAIL times as far behind.
	 */
	private static boolean inDrop(double ahead, double left)
	{
		if (ahead >= 0)
		{
			return ahead * ahead + left * left <= SPOT * SPOT;
		}
		return ahead >= -SPOT * TAIL && Math.abs(left) <= SPOT * (1 + ahead / (SPOT * TAIL));
	}

	/**
	 * Each fish's neighbours: away from those nearer than SPACE body lengths (fading to nothing at that distance), and
	 * the ways and middle of those within VIEW body lengths.
	 */
	private static void neighbours(Pack pack)
	{
		for (Fish fish : pack.fish)
		{
			fish.awayX = 0;
			fish.awayY = 0;
			fish.wayX = 0;
			fish.wayY = 0;
			fish.middleX = 0;
			fish.middleY = 0;
			fish.seen = 0;
			fish.headCos = Math.cos(fish.facing);
			fish.headSin = Math.sin(fish.facing);
		}
		if (pack.spot == null)
		{
			shoalPairs(pack);
		}
		else
		{
			spotPairs(pack);
		}
		for (Fish fish : pack.fish)
		{
			if (fish.seen > 0)
			{
				fish.middleX /= fish.seen;
				fish.middleY /= fish.seen;
			}
		}
	}

	/**
	 * A shoal's fish in pairs: any two within VIEW of the shoal's average length see each other.
	 */
	private static void shoalPairs(Pack pack)
	{
		double space = SPACE * pack.length;
		double view = VIEW * pack.length;
		double spaceSquared = space * space;
		double viewSquared = view * view;
		List<Fish> all = pack.fish;
		for (int i = 0; i < all.size(); i++)
		{
			Fish one = all.get(i);
			for (int j = i + 1; j < all.size(); j++)
			{
				Fish other = all.get(j);
				double dx = other.x - one.x;
				double dy = other.y - one.y;
				double squared = dx * dx + dy * dy;
				if (squared >= viewSquared)
				{
					continue;
				}
				one.wayX += other.headCos;
				one.wayY += other.headSin;
				other.wayX += one.headCos;
				other.wayY += one.headSin;
				one.middleX += other.x;
				one.middleY += other.y;
				other.middleX += one.x;
				other.middleY += one.y;
				one.seen++;
				other.seen++;
				if (squared <= 1)
				{
					// Right on top of each other: apart any way.
					double angle = (i * 7 + j * 13) % 360;
					one.awayX -= Math.cos(Math.toRadians(angle));
					one.awayY -= Math.sin(Math.toRadians(angle));
					other.awayX += Math.cos(Math.toRadians(angle));
					other.awayY += Math.sin(Math.toRadians(angle));
				}
				else if (squared < spaceSquared)
				{
					double distance = Math.sqrt(squared);
					double push = (1 - distance / space) / distance;
					one.awayX -= dx * push;
					one.awayY -= dy * push;
					other.awayX += dx * push;
					other.awayY += dy * push;
				}
			}
		}
	}

	/**
	 * A sea spot's fish in pairs, by distance in depth too: a kind that schools sees its own within its view; any two
	 * keep their spaces' average (body lengths) apart, less side to side for a kind keeping only a share there, and
	 * others a hunter's room; one that swims through other kinds isn't pushed by them.
	 */
	private static void spotPairs(Pack pack)
	{
		List<Fish> all = pack.fish;
		for (int i = 0; i < all.size(); i++)
		{
			Fish one = all.get(i);
			SeaTuning.Tune a = one.tune;
			for (int j = i + 1; j < all.size(); j++)
			{
				Fish other = all.get(j);
				SeaTuning.Tune b = other.tune;
				// Apart in depth too (as much as their kinds count it), so fish at different depths pass over and under
				// each other.
				double dx = other.x - one.x;
				double dy = other.y - one.y;
				double dz = (other.below - one.below) * (a.depthWeight + b.depthWeight) / 2;
				double squared = dx * dx + dy * dy + dz * dz;
				double view = a.view * one.length;
				if (one.item == other.item && a.schools && squared < view * view)
				{
					one.wayX += other.headCos;
					one.wayY += other.headSin;
					other.wayX += one.headCos;
					other.wayY += one.headSin;
					one.middleX += other.x;
					one.middleY += other.y;
					other.middleX += one.x;
					other.middleY += one.y;
					one.seen++;
					other.seen++;
				}
				if (squared <= 1)
				{
					// Right on top of each other: apart any way.
					double angle = Math.toRadians((i * 7 + j * 13) % 360);
					one.awayX -= Math.cos(angle);
					one.awayY -= Math.sin(angle);
					other.awayX += Math.cos(angle);
					other.awayY += Math.sin(angle);
					continue;
				}
				// Each kept apart by the other, unless it swims right through other kinds.
				boolean kin = one.item == other.item;
				double space = (a.space + b.space) / 2 * (one.length + other.length) / 2;
				double oneSpace = a.through && !kin ? 0 : a.room == 0 && b.room > 0 ? b.room * other.length : space;
				double otherSpace = b.through && !kin ? 0 : b.room == 0 && a.room > 0 ? a.room * one.length : space;
				double reach = Math.max(oneSpace, otherSpace);
				if (squared >= reach * reach)
				{
					continue;
				}
				double distance = Math.sqrt(squared);
				double oneApart = sideways(one, a.side, dx, dy, squared, distance);
				if (oneApart < oneSpace)
				{
					double push = (1 - oneApart / oneSpace) / distance;
					one.awayX -= dx * push;
					one.awayY -= dy * push;
				}
				double otherApart = sideways(other, b.side, -dx, -dy, squared, distance);
				if (otherApart < otherSpace)
				{
					double push = (1 - otherApart / otherSpace) / distance;
					other.awayX += dx * push;
					other.awayY += dy * push;
				}
			}
		}
	}

	/**
	 * How far another fish (dx, dy across the water; squared and distance in depth too) is from a sea spot fish that
	 * keeps only a share of its room side to side: as far again, the sideways part counted that many times over.
	 */
	private static double sideways(Fish fish, double side, double dx, double dy, double squared, double distance)
	{
		if (side >= 1)
		{
			return distance;
		}
		double ahead = dx * fish.headCos + dy * fish.headSin;
		double across = Math.max(0, dx * dx + dy * dy - ahead * ahead);
		return Math.sqrt(squared + across * (1 / (side * side) - 1));
	}

	/**
	 * A way's length; Math.hypot guards against overflow these never come near, at many times the cost.
	 */
	private static double hypot(double x, double y)
	{
		return Math.sqrt(x * x + y * y);
	}

	/**
	 * The most a fish may turn this client tick at a speed: TURN, and no tighter than ARC body lengths.
	 */
	private static double turning(Fish fish, double speed)
	{
		return Math.min(TURN, Math.max(TURN_LEAST, speed / (ARC * Math.max(1, fish.length))));
	}

	/**
	 * Most tail steps either way for a kind.
	 */
	private static int tailMost(int item)
	{
		return TAIL_MOST_DEGREES / FishModels.tailStep(item);
	}

	/**
	 * Shows the model nearest its lean and a tail bend (degrees), once made; queues it meanwhile.
	 */
	private void lean(Fish fish, double tailBend)
	{
		// Banked in whole steps of the kind's, at least its lean step each.
		double step = FishModels.pitchStep(fish.item);
		int every = Math.max(1, (int) Math.round(fish.leanStep / step));
		int bank = FishModels.leans(fish.item) ? (int) Math.round(fish.lean / (step * every)) * every : 0;
		int most = tailMost(fish.item);
		// The model's frame: its body's wave pose, or its tail's step.
		int frame;
		if (fish.wavePoses > 0)
		{
			frame = FishModels.WAVE_FRAME + (int) (fish.wag / (2 * Math.PI) * fish.wavePoses) % fish.wavePoses;
		}
		else
		{
			frame = (int) Math.max(-most, Math.min(most, Math.round(tailBend / FishModels.tailStep(fish.item)))) & 15;
		}
		// A sea spot fish's head bent into its turn, in the frame's head step.
		if (fish.tune != null)
		{
			frame |= FishModels.headFrame(fish.headBend);
		}
		if (bank == fish.bank && frame == fish.tail)
		{
			return;
		}
		Model model = models.made(fish.item, fish.look.size, 0, bank, frame);
		if (model != null)
		{
			fish.object.setModel(model);
			fish.bank = bank;
			fish.tail = frame;
		}
		else
		{
			models.queue(fish.item, fish.look.size, 0, bank, frame, true);
		}
	}

	/**
	 * Shows a fish where it is, facing its way at its depth; its tail wags by bending (lean()).
	 */
	private void place(Fish fish, double water)
	{
		show(fish);
		// With 117 HD's see-through water, always all under it: its whole height and a little more below the surface.
		double under = seeThrough ? fish.height + UNDER_CLEAR : fish.look.sink;
		fish.object.setZ((int) Math.round(water + under + DEPTH_SPREAD * fish.deeper));
	}

	/**
	 * Shows a fish where it is, facing its way.
	 */
	private static void show(Fish fish)
	{
		// Game orientation (0 south, 512 west, 1024 north) turns the other way from facing, a quarter turn behind.
		int heading = (int) Math.round(-fish.facing * 1024 / Math.PI) - 512 & 2047;
		fish.object.setOrientation(heading + fish.look.turn * 2048 / 360 & 2047);
		fish.object.setX((int) Math.round(fish.x));
		fish.object.setY((int) Math.round(fish.y));
	}

	/**
	 * The stop shape's radius (local units) at scale 1: ORBIT_RADIUS for a shoal, a sea spot's radius.
	 */
	private static double orbitRadius(Pack pack)
	{
		return pack.spot == null ? ORBIT_RADIUS : pack.spotRadius;
	}

	/**
	 * A shoal's ripples NPC, or null before it loads.
	 */
	private static NPC ripples(WorldView view)
	{
		for (NPC npc : view == null ? List.<NPC>of() : view.npcs())
		{
			if (npc.getId() == NpcID.SAILING_SHOAL_RIPPLES)
			{
				return npc;
			}
		}
		return null;
	}

	/**
	 * Whether a shoal sits at a stop: its ripples show the stop bar only then.
	 */
	private static boolean atStop(NPC ripples)
	{
		return ripples.getHealthScale() > 0 && ripples.getHealthRatio() >= 0;
	}

	/**
	 * The shoal's extra depth from its ripples' animation: shallow, moderate or deep.
	 */
	private static double depth(NPC ripples)
	{
		int animation = ripples.getAnimation();
		return animation == AnimationID.DEEP_SEA_TRAWLING_SHOAL_DEEP ? DEEP_DEPTH
			: animation == AnimationID.DEEP_SEA_TRAWLING_SHOAL_MID ? MODERATE_DEPTH : 0;
	}

	private void removePack(int view)
	{
		Pack pack = packs.remove(view);
		if (pack != null)
		{
			pack.fish.forEach(fish -> fish.object.setActive(false));
		}
	}

	/**
	 * For the debug plugin's drawing: what each shoal and its fish are doing.
	 */
	interface Sketch
	{
		/**
		 * A shoal: its middle and plane; where its pull back starts (a circle round the middle at a stop, the teardrop
		 * grown by TRAVEL_LEASH while it swims); whether it's swimming; the stop's shape; and the teardrop of spots. All
		 * as x, y pairs, local units.
		 */
		void shoal(double x, double y, int plane, double[] leash, boolean swimming, double[] shape, double[] drop);

		/**
		 * A fish: where it is, its facing (radians), and where it's heading for (NaN if nowhere).
		 */
		void fish(double x, double y, double facing, double aimX, double aimY);
	}

	/**
	 * For the debug plugin: sketches every shoal and fish.
	 */
	void sketch(Sketch sketch)
	{
		WorldView top = client.getTopLevelWorldView();
		if (top == null)
		{
			return;
		}
		List<Pack> all = new ArrayList<>(packs.values());
		all.addAll(spots.values());
		for (Pack pack : all)
		{
			// A sea spot's circle and gentle zone by the sea-wide tuning.
			double scale = pack.spot == null ? 1 : SeaTuning.sea().shape;
			if (pack.spot != null)
			{
				pack.shape = SeaTuning.sea().path;
				pack.free = pack.spotRadius * scale * (1 + SeaTuning.sea().circleSpread) * 1.1;
			}
			double[] shape = new double[2 * 65];
			for (int n = 0; n <= 64; n++)
			{
				pathAt(pack, 2 * Math.PI * n / 64, scale);
				shape[2 * n] = pack.x + pack.pathX;
				shape[2 * n + 1] = pack.y + pack.pathY;
			}
			double speed = hypot(pack.vx, pack.vy);
			double wayX = speed > 0.1 ? pack.vx / speed : 1;
			double wayY = speed > 0.1 ? pack.vy / speed : 0;
			// A sea spot never swims, so it has no teardrop.
			double[] drop = pack.spot != null ? new double[0] : drop(pack, wayX, wayY, 0);
			double[] leash;
			if (pack.stopped)
			{
				leash = new double[2 * 65];
				for (int n = 0; n <= 64; n++)
				{
					leash[2 * n] = pack.x + pack.free * Math.cos(2 * Math.PI * n / 64);
					leash[2 * n + 1] = pack.y + pack.free * Math.sin(2 * Math.PI * n / 64);
				}
			}
			else
			{
				leash = drop(pack, wayX, wayY, TRAVEL_LEASH);
			}
			sketch.shoal(pack.x, pack.y, top.getPlane(), leash, !pack.stopped, shape, drop);
			for (Fish fish : pack.fish)
			{
				sketch.fish(fish.x, fish.y, fish.facing, fish.aimX, fish.aimY);
			}
		}
	}

	/**
	 * The teardrop of spots round a shoal heading (wayX, wayY), grown by so much (local units), as x, y pairs: its
	 * front half circle from one side round to the other, then its tail's tip, then back to the start.
	 */
	private static double[] drop(Pack pack, double wayX, double wayY, double grown)
	{
		double front = SPOT * TRAVEL_RADIUS + grown;
		double[] drop = new double[2 * 35];
		for (int n = 0; n <= 32; n++)
		{
			double angle = Math.PI * n / 32;
			double ahead = front * Math.sin(angle);
			double left = -front * Math.cos(angle);
			drop[2 * n] = pack.x + ahead * wayX - left * wayY;
			drop[2 * n + 1] = pack.y + ahead * wayY + left * wayX;
		}
		double tail = SPOT * TAIL * TRAVEL_RADIUS + grown;
		drop[66] = pack.x - tail * wayX;
		drop[67] = pack.y - tail * wayY;
		drop[68] = drop[0];
		drop[69] = drop[1];
		return drop;
	}

	/**
	 * For the debug plugin: puts a kind's fish in its look again, after it was tuned.
	 */
	void retune(int item)
	{
		List<Pack> all = new ArrayList<>(packs.values());
		all.addAll(spots.values());
		for (Pack pack : all)
		{
			for (Fish fish : pack.fish)
			{
				if (fish.item == item)
				{
					wear(fish, item);
				}
			}
		}
	}

	/**
	 * Adds the kinds in sight, so their models are kept.
	 */
	void addKinds(Set<Integer> swimming)
	{
		List<Pack> all = new ArrayList<>(packs.values());
		all.addAll(spots.values());
		for (Pack pack : all)
		{
			pack.fish.forEach(fish ->
			{
				swimming.add(fish.item);
				if (fish.changeTo >= 0)
				{
					swimming.add(fish.changeTo);
				}
			});
		}
	}

	void setSeeThrough(boolean seeThrough)
	{
		this.seeThrough = seeThrough;
	}

	/**
	 * Sets the share of each shoal's usual fish shown (the Shoal amount setting, percent), for shoals started from now
	 * on.
	 */
	void setAmount(int percent)
	{
		amount = percent / 100.0;
	}

	/**
	 * Shows or hides every shoal's fish (the Shoal fish setting).
	 */
	void setShown(boolean shown)
	{
		this.shown = shown;
		if (!shown)
		{
			removeFish();
		}
	}

	/**
	 * Removes every shoal's fish; they start again while shown.
	 */
	void removeFish()
	{
		for (Pack pack : packs.values())
		{
			pack.fish.forEach(fish -> fish.object.setActive(false));
		}
		packs.clear();
	}

	/**
	 * Forgets every shoal, as on logging out or a world hop.
	 */
	void clear()
	{
		removeFish();
		entities.clear();
		clickboxes.clear();
	}
}
