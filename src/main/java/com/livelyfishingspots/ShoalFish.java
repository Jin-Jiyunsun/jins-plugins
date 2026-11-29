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
import net.runelite.api.gameval.AnimationID;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.gameval.NpcID;
import net.runelite.api.gameval.ObjectID;

/**
 * Fish swimming with the Sailing shoals, flocking: each fish steers away from fish too close, the way its neighbours
 * swim and towards their middle, and back towards the shoal the further it strays; at a stop streaming round it,
 * while it swims heading its way, each for its own spot in a teardrop round it; turning only so fast, leaning and
 * bending its tail into its turns. A shoal is a world entity; its kind comes from its clickbox object, its depth from
 * its ripples.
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
	// Fish in a shoal, by its first kind (special shoals by theirs), scaled by AMOUNT (tuning spinner).
	private static final Map<Integer, Integer> COUNTS = Map.of(FishModels.SHOAL_KRILL, 80, ItemID.RAW_HADDOCK, 64,
		ItemID.RAW_YELLOWFIN, 52, ItemID.RAW_HALIBUT, 44, ItemID.RAW_BLUEFIN, 44, ItemID.RAW_MARLIN, 36);
	static double AMOUNT = 1;
	// For the debug plugin: every shoal's fish this kind instead (0 for their own).
	static int FORCED = 0;

	// Flocking, each a weight on a way to steer, at a stop (tuning spinners): away from fish nearer than SPACE body
	// lengths, the way of fish within VIEW body lengths, and towards their middle (krill KRILL_COHERE times more);
	// towards the shoal, gently within RADIUS (local units) and harder the further out; and the shoal's way while it
	// swims.
	static double SEPARATE = 1;
	static double ALIGN = 0.75;
	static double COHERE = 0.6;
	static double KRILL_COHERE = 2;
	static double SEEK = 4;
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
	static double TRAVEL_SEEK = 1.5;
	static int TRAVEL_RADIUS = 384;
	// While the shoal swims, each fish heads for its own spot in a teardrop round it: a half circle SPOT of
	// TRAVEL_RADIUS ahead and to the sides, narrowing to a point TAIL times as far behind (tuning spinner); as hard as
	// TRAVEL_SPOT (tuning spinner), full once SPOT_NEAR (local units) from it. Spots drift this much (share) a client
	// tick.
	private static final double SPOT = 0.8;
	static double TAIL = 2.5;
	static double TRAVEL_SPOT = 2;
	private static final double SPOT_NEAR = 128;
	private static final double SPOT_DRIFT = 0.04;
	// At a stop, streaming round the shoal: along a circle ORBIT_RADIUS (local units) out, each fish's own up to
	// ORBIT_SPREAD further in or out and wobbling, all the same way, pulled back onto it the further off (tuning
	// spinners).
	static double ORBIT = 1;
	static int ORBIT_RADIUS = 350;
	static double ORBIT_SPREAD = 0.4;
	// Each fish's own whim, a way to steer that wanders this much (radians) a client tick, and its weight at a stop
	// and while the shoal swims (tuning spinners).
	static double WHIM = 0.5;
	static double TRAVEL_WHIM = 1;
	private static final double WHIM_TURN = 0.08;
	// Neighbours are looked at every this many client ticks.
	private static final int NEIGHBOUR_EVERY = 2;
	// How fast a fish's wanted way eases to the latest steering, so it holds a course rather than correcting every tick
	// (share per client tick, tuning spinner); and how fast the turn rate its lean and bend follow eases, below what
	// share of its sharpest turn they stay straight.
	static double STEER_EASE = 0.06;
	private static final double TURN_EASE = 0.08;
	private static final double TURN_DEAD = 0.1;

	// Speed (local units per client tick): cruising at a stop; while the shoal swims, its speed, a little faster with
	// the shoal ahead and slower with it behind (share per RADIUS), and faster still beyond RADIUS; never more than
	// TOP times the faster of the two (tuning spinners for the cruise and SLOWEST).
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
	// The tail bends (its tip, degrees): through turns, by BEND_FULL at its sharpest turn and as much less for gentler
	// ones, times BEND; and wagging, at most TAIL_WAG at full pace (tuning spinners). Whole steps of
	// FishModels.TAIL_STEP, at most this many either way.
	static double BEND = 1;
	private static final double BEND_FULL = 20;
	static double TAIL_WAG = 25;
	private static final int TAIL_MOST = 7;
	// Tail wag: local units swum per beat, never faster than at WAG_TOP (local units per client tick), the speed at
	// full swing, and WAG_FRAMES poses a beat for an old-school, stepped look (tuning spinners).
	private static final double WAG_DISTANCE = 72;
	static double WAG_TOP = 3.5;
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
		// Its neighbours, as last looked at: away from those too close, their ways and their middle, and how many.
		private double awayX;
		private double awayY;
		private double wayX;
		private double wayY;
		private double middleX;
		private double middleY;
		private int seen;
		// Body length and height (local units), lean and curve now (degrees) and the model's leaning and tail steps
		// shown.
		private double length;
		private double height;
		private double lean;
		private double curve;
		private int bank;
		private int tail;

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
	// Every world entity in sight by its world view, and the clickbox found in it, if any; the shoals with fish.
	private final Map<Integer, WorldEntity> entities = new HashMap<>();
	private final Map<Integer, Integer> clickboxes = new HashMap<>();
	private final Map<Integer, Pack> packs = new HashMap<>();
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
		WorldView view = object.getWorldView();
		if (view != null && isClickbox(object.getId()))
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
		if (!shown || top == null || client.getGameState() != GameState.LOGGED_IN)
		{
			return;
		}
		int cycle = client.getGameCycle();
		ThreadLocalRandom random = ThreadLocalRandom.current();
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
		int count = (int) Math.round(COUNTS.getOrDefault(kinds[0][0], 24) * AMOUNT);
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
		// Its wag shapes, made ahead.
		for (int step = -TAIL_MOST; step <= TAIL_MOST; step++)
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
		double moved = Math.hypot(mx, my);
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
		double shoalSpeed = Math.hypot(pack.vx, pack.vy);
		// At a stop while its ripples show the stop bar.
		NPC ripples = ripples(pack.entity.getWorldView());
		boolean swimming = ripples == null || !atStop(ripples);
		pack.moving += ((swimming ? 1 : 0) - pack.moving) * MOVING_EASE;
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
			double apart = Math.max(1, Math.hypot(toX, toY));
			// At a stop the gentle zone reaches past the orbit, and while it swims past the teardrop's tail, so the pull
			// back doesn't drag fish off them.
			double free = radius
				+ Math.max(0, ORBIT_RADIUS * 1.5 - radius) * (1 - pack.moving) * Math.min(1, ORBIT)
				+ SPOT * TAIL * TRAVEL_RADIUS * pack.moving;
			double seek = seekWeight * Math.min(SEEK_MOST, SEEK_LEAST + Math.max(0, apart - free) / radius);
			// The way to steer: flocking, the shoal, and the shoal's way while it swims.
			double steerX = toX / apart * seek + shoalWayX * FOLLOW * pack.moving;
			double steerY = toY / apart * seek + shoalWayY * FOLLOW * pack.moving;
			// While it swims, firmly towards the fish's own spot in the teardrop round it, so the school takes its shape.
			driftSpot(fish, random);
			double spotX = pack.x + (fish.spotAhead * shoalWayX - fish.spotLeft * shoalWayY) * TRAVEL_RADIUS - fish.x;
			double spotY = pack.y + (fish.spotAhead * shoalWayY + fish.spotLeft * shoalWayX) * TRAVEL_RADIUS - fish.y;
			double fromSpot = Math.max(1, Math.hypot(spotX, spotY));
			double spot = TRAVEL_SPOT * pack.moving * Math.min(1, fromSpot / SPOT_NEAR);
			steerX += spotX / fromSpot * spot;
			steerY += spotY / fromSpot * spot;
			// At a stop, streaming round the shoal: along its own circle, wobbling in and out, and back onto it.
			double orbit = ORBIT * (1 - pack.moving);
			if (orbit > 0)
			{
				double circle = ORBIT_RADIUS * (1 + ORBIT_SPREAD * (0.6 * fish.orbit + 0.4 * wave(fish, 2, cycle)));
				double off = Math.max(-1, Math.min(1, 2 * (apart - circle) / Math.max(1, circle)));
				steerX += (-toY / apart * pack.way + toX / apart * off) * orbit;
				steerY += (toX / apart * pack.way + toY / apart * off) * orbit;
			}
			// Its own whim, wandering.
			fish.whim += random.nextDouble(-WHIM_TURN, WHIM_TURN);
			double whim = WHIM + (TRAVEL_WHIM - WHIM) * pack.moving;
			steerX += Math.cos(fish.whim) * whim;
			steerY += Math.sin(fish.whim) * whim;
			if (fish.seen > 0)
			{
				// Krill keep together more.
				double together = cohere * (fish.item == FishModels.SHOAL_KRILL ? KRILL_COHERE : 1);
				// Pushed apart the harder the more crowded.
				double crowded = Math.min(SEPARATE_MOST, Math.hypot(fish.awayX, fish.awayY));
				steerX += unit(fish.awayX, fish.awayY, true) * separate * crowded
					+ unit(fish.wayX, fish.wayY, true) * align
					+ unit(fish.middleX - fish.x, fish.middleY - fish.y, true) * together;
				steerY += unit(fish.awayX, fish.awayY, false) * separate * crowded
					+ unit(fish.wayX, fish.wayY, false) * align
					+ unit(fish.middleX - fish.x, fish.middleY - fish.y, false) * together;
			}
			// The way it wants to go eases to that, so it holds a course; it turns that way, only so fast, and no tighter
			// than its body allows.
			double steer = Math.hypot(steerX, steerY);
			if (steer > 0.01)
			{
				fish.wantX += (steerX / steer - fish.wantX) * STEER_EASE;
				fish.wantY += (steerY / steer - fish.wantY) * STEER_EASE;
			}
			double most = turning(fish, fish.swim);
			double turned = 0;
			if (Math.hypot(fish.wantX, fish.wantY) > 0.01)
			{
				double turn = Math.IEEEremainder(Math.atan2(fish.wantY, fish.wantX) - fish.facing, 2 * Math.PI);
				turned = Math.max(-most, Math.min(most, turn));
				fish.facing += turned;
			}
			// Lean and bend follow its turning, eased, and stay straight through the smallest turns.
			fish.turning += (turned - fish.turning) * TURN_EASE;
			double share = fish.turning / most;
			share = Math.abs(share) < TURN_DEAD ? 0 : share - Math.signum(share) * TURN_DEAD;
			// Speed: cruising at a stop; while the shoal swims, its speed, more with it ahead and less with it behind;
			// faster still beyond radius.
			double cruise = CRUISE * fish.speed * (1 + SWELL * wave(fish, 0, cycle));
			double ahead = (spotX * shoalWayX + spotY * shoalWayY) / radius;
			double keep = shoalSpeed * (1 + AHEAD * Math.max(-1, Math.min(1, ahead))
				+ TRAVEL_SWELL * SWELL * wave(fish, 0, cycle));
			double want = cruise * (1 - pack.moving) + Math.max(keep, SLOWEST) * pack.moving
				+ Math.max(0, apart - radius) * CATCH_UP;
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
			fish.wag = (fish.wag + 2 * Math.PI * effort / WAG_DISTANCE) % (2 * Math.PI);
			double pace = Math.min(1, Math.max(effort, SLOWEST) / REFERENCE_SPEED);
			double pose = (Math.floor(fish.wag / (2 * Math.PI) * WAG_FRAMES) + 0.5) * 2 * Math.PI / WAG_FRAMES;
			place(fish, water + pack.depth + WANDER_DEPTH * (1 + wave(fish, 1, cycle)) / 2);
			lean(fish, fish.curve + TAIL_WAG * pace * Math.sin(pose));
		}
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
		double space = SPACE * pack.length;
		double view = VIEW * pack.length;
		double spaceSquared = space * space;
		double viewSquared = view * view;
		for (Fish fish : pack.fish)
		{
			fish.awayX = 0;
			fish.awayY = 0;
			fish.wayX = 0;
			fish.wayY = 0;
			fish.middleX = 0;
			fish.middleY = 0;
			fish.seen = 0;
		}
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
				one.wayX += Math.cos(other.facing);
				one.wayY += Math.sin(other.facing);
				other.wayX += Math.cos(one.facing);
				other.wayY += Math.sin(one.facing);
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
		for (Fish fish : all)
		{
			if (fish.seen > 0)
			{
				fish.middleX /= fish.seen;
				fish.middleY /= fish.seen;
			}
		}
	}

	/**
	 * One part of a way made a unit long (0 if it has none): x if wantX, else y.
	 */
	private static double unit(double x, double y, boolean wantX)
	{
		double length = Math.hypot(x, y);
		return length < 1e-9 ? 0 : (wantX ? x : y) / length;
	}

	/**
	 * The most a fish may turn this client tick at a speed: TURN, and no tighter than ARC body lengths.
	 */
	private static double turning(Fish fish, double speed)
	{
		return Math.min(TURN, Math.max(TURN_LEAST, speed / (ARC * Math.max(1, fish.length))));
	}

	/**
	 * Shows the model nearest its lean and a tail bend (degrees), once made; queues it meanwhile.
	 */
	private void lean(Fish fish, double tailBend)
	{
		int bank = (int) Math.round(fish.lean / FishModels.pitchStep(fish.item));
		int tail = (int) Math.max(-TAIL_MOST, Math.min(TAIL_MOST, Math.round(tailBend / FishModels.TAIL_STEP)));
		if (bank == fish.bank && tail == fish.tail)
		{
			return;
		}
		// The tail's step goes in the model's frame.
		int frame = tail & 15;
		Model model = models.made(fish.item, fish.look.size, 0, bank, frame);
		if (model != null)
		{
			fish.object.setModel(model);
			fish.bank = bank;
			fish.tail = tail;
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
		FishModels.Look look = fish.look;
		// Game orientation (0 south, 512 west, 1024 north) turns the other way from facing, a quarter turn behind.
		int heading = (int) Math.round(-fish.facing * 1024 / Math.PI) - 512 & 2047;
		fish.object.setOrientation(heading + look.turn * 2048 / 360 & 2047);
		fish.object.setX((int) Math.round(fish.x));
		fish.object.setY((int) Math.round(fish.y));
		// With 117 HD's see-through water, always all under it: its whole height and a little more below the surface.
		double under = seeThrough ? fish.height + UNDER_CLEAR : look.sink;
		fish.object.setZ((int) Math.round(water + under + DEPTH_SPREAD * fish.deeper));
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
	 * For the debug plugin: puts a kind's fish in its look again, after it was tuned.
	 */
	void retune(int item)
	{
		for (Pack pack : packs.values())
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
		for (Pack pack : packs.values())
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
