package com.dynamicweather;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import lombok.RequiredArgsConstructor;
import net.runelite.api.Client;
import net.runelite.api.Perspective;
import net.runelite.api.coords.LocalPoint;

// Drops falling around the player, and what they leave on the ground.
// Rain and snow differ in how they look, move and land.
abstract class Falling
{
	// Where the wind blows to, counted from east to north: south of east.
	static final float WIND_DEGREES = -25;
	// How many tiles from the player rain lands.
	static final float RADIUS = 72;
	// Counts in the weather types are for an area this many tiles from the player; wider areas get more, as dense.
	private static final float COUNT_RADIUS = 20;
	// Weather is at its full density out to this share of the radius, then thins out to nothing at the edge.
	static final float FADE_START = 0;
	// How steeply it thins out: 1 is an even ease, higher drops off sooner and leaves a long thin tail.
	static final float FADE_POWER = 3;
	// Splashes and resting flakes are only left within this many tiles of the player.
	static final float LANDED_TILES = 20;
	// They thin out from this share of that distance, so there's no hard edge.
	static final float LANDED_FADE_START = 0.5f;
	// Only the debug plugin changes these.
	static float windDegrees = WIND_DEGREES;
	static Fade fade = new Fade(FADE_START, FADE_POWER);
	static float landedTiles = LANDED_TILES;
	static float landedFadeStart = LANDED_FADE_START;
	Color colour;
	float radius = RADIUS;
	int startHeight;
	// Drops drawn this frame, for the debug plugin.
	int drawn;
	// Whether 117 HD is lighting the scene.
	boolean lit;
	// Whether it dims its sun in bad weather, as we ask through its API.
	boolean dimmed;
	// Whether it's night there; only drops starting now go by it, so the colour changes little by little.
	boolean night;
	// The light of a low sun, which the night colours are then made to balance.
	HdClock.Glow glow = HdClock.Glow.NONE;
	// The colour's brightness there, as a share, and its tint, as in HdColour: in dimmed and in full sun, and at night.
	float hdBrightness;
	int hdTint;
	float hdSunBrightness;
	int hdSunTint;
	float hdNightBrightness;
	int hdNightTint;
	int hdWarmth = HdColour.WARMTH;

	private static final int MAX_ANGLE = 60;
	// How far up walls are looked for, and how far drops are followed at a time, in local units.
	private static final int TALLEST_WALL = 1200;
	// How far roofs may rise above the walls around them.
	private static final int ROOF_ROOM = 350;
	// Something this little below a roof's surface has just come through it, in local units.
	private static final int ROOF_DEPTH = 8;
	// How far in under a roof drops are followed to find a wall.
	private static final int DEEPEST_PORCH = 230;
	private static final float WALL_STEP = 110;
	private static final float LEAF_STEP = 36;
	// Adding more drops than this in one frame spreads them through the air instead of starting them at the top.
	private static final int BURST = 50;

	private final DayNight models;
	// The same in other shades, in even steps, for what's landed.
	private final DayNight[] shades;
	private final List<Landed> landed = new ArrayList<>();
	// In tiles per second, for the drops being drawn.
	float speed;
	// How far drops starting now travel sideways, and in all, for each unit they fall.
	float driftEast;
	float driftNorth;
	float lean;
	// The wind and the speeds of the gusts and the fall in units a second, for the drops being moved.
	Gusts.Front wind;
	float gustSpeed;
	float fallSpeed;
	// How many spots each drop picks from, taking the one furthest from where others were just sent. With 1 it's fully random.
	int tries = 1;
	// The percentage of drops that land on leaves in their way.
	float leafHits;
	// Made once it's needed.
	private Spread spread;
	// Used to follow a drop's way down.
	private final Drop probe = new Drop();

	Falling(Client client, int startHeight, int shadeCount)
	{
		models = new DayNight(client);
		shades = new DayNight[shadeCount];
		Arrays.setAll(shades, i -> new DayNight(client));
		this.startHeight = startHeight;
	}

	// One sky's drops.
	@RequiredArgsConstructor
	static class Layer
	{
		private final Sky sky;
		private final List<Drop> drops = new ArrayList<>();
		// How many of them are on their last fall.
		private int last;
		// The player's tile when they were last kept near it.
		private LocalPoint centre;
		// How many drops off roofs are due, and when the next one goes.
		float due;
		float next = 1;

		boolean isEmpty()
		{
			return drops.isEmpty();
		}

		void clear()
		{
			drops.clear();
			last = 0;
		}

		int count()
		{
			return drops.size();
		}
	}

	// Readies a drop which was just given a new place to fall.
	abstract void dress(Drop drop);

	// How far any part of a drop can be from its place, in local units.
	abstract float reach();

	// Draws a drop that may be on screen, given how far it is from the camera, and returns whether it was.
	abstract boolean draw(Drop drop, float distance, View view, Batches batches);

	// What a drop leaves behind where it lands, on the ground or a roof, or null.
	abstract Landed land(Drop drop, View view);

	// How long something landed lasts, in seconds.
	abstract float lifetime(Landed l);

	// How far any part of something landed can be from its place, in local units.
	abstract float landedReach();

	// Draws something landed, given how many screen pixels one local unit spans where it is.
	abstract void draw(Landed l, float pixels, Batches batches);

	// Readies the models in its colours, replacing any in others.
	void build()
	{
		build(models, 1, 1);
		for (int i = 0; i < shades.length; i++)
		{
			float light = i / (shades.length - 1f);
			build(shades[i], shade(light, false), shade(light, true));
		}
	}

	private void build(DayNight models, float shade, float nightShade)
	{
		short[] same = HdColour.even(colour);
		// 117 HD can't draw a tint this light.
		boolean plain = shade > 1;
		boolean nightPlain = nightShade > 1;
		models.build(
			!lit ? same : dimmed ? HdColour.corners(colour, hdBrightness * shade, plain ? 0 : hdTint, hdWarmth) : HdColour.corners(colour, hdSunBrightness * shade, plain ? 0 : hdSunTint, hdWarmth),
			!lit ? same : glow != HdClock.Glow.NONE ? HdColour.against(glow, colour, hdNightBrightness * nightShade)
				: HdColour.corners(colour, hdNightBrightness * nightShade, nightPlain ? 0 : hdNightTint, hdWarmth));
	}

	// How bright a shade is next to the drops' own, from 0 for the first to 1 for the last.
	float shade(float light, boolean night)
	{
		return 1;
	}

	// Which shade something landed is drawn in, on the same scale, or under 0 for the drops' own.
	float lightness(Landed l, View view, float distance)
	{
		return -1;
	}

	// Starts a frame, with what's on the ground.
	void begin(View view)
	{
		models.begin(view);
		for (DayNight shade : shades)
		{
			shade.begin(view);
		}
		drawn = 0;
		if (spread != null)
		{
			spread.advance(view.dt);
		}
		updateLanded(view);
	}

	void end()
	{
		models.end();
		for (DayNight shade : shades)
		{
			shade.end();
		}
	}

	// Moves and draws one sky's drops. The target is how many there should be, speed is in tiles per second,
	// the angle, in degrees from vertical, is for drops starting now, and gust is how much faster the strongest gusts
	// push them sideways, in tiles per second.
	void update(View view, Layer layer, int target, float speed, float angle, float gust, Gusts gusts)
	{
		Gusts.Front front = gusts.front(windDegrees, view.wv.getBaseX(), view.wv.getBaseY());
		wind = front;
		fallSpeed = speed * Perspective.LOCAL_TILE_SIZE;
		gustSpeed = gust * Perspective.LOCAL_TILE_SIZE;
		this.speed = speed;
		double drift = Math.tan(Math.toRadians(Math.min(MAX_ANGLE, angle)));
		driftEast = (float) drift * front.east;
		driftNorth = (float) drift * front.north;
		// The most any of them lean, in the strongest gust.
		double most = drift + (speed > 0 ? 1.5 * gust * gusts.strength / speed : 0);
		lean = (float) Math.sqrt(1 + most * most);
		matchDropCount(view, layer, forArea(target, radius));

		boolean walked = !view.centre.equals(layer.centre);
		layer.centre = view.centre;
		float fall = fallSpeed * view.dt;
		float reach = reach();
		Iterator<Drop> it = layer.drops.iterator();
		while (it.hasNext())
		{
			Drop drop = it.next();
			drop.height -= fall * drop.pace;
			if (drop.height <= drop.stopHeight)
			{
				Landed l = leavesMark(drop, view) ? land(drop, view) : null;
				if (l != null)
				{
					l.wall = drop.wall;
					l.night = drop.night;
					l.leanEast = drop.leanEast;
					l.leanNorth = drop.leanNorth;
					if (!drop.onWater && !drop.onLeaves && drop.wall == Walls.NONE)
					{
						view.terrain.tilt(l, drop.landEast, drop.landNorth, drop.onRoof);
					}
					l.roofTile = drop.onRoof || drop.wall != Walls.NONE ? drop.roofTile : 0;
					landed.add(l);
				}
				if (drop.last)
				{
					it.remove();
					layer.last--;
					continue;
				}
				// Carries on from how far past the ground it got, so drops landing in the same frame stay apart.
				place(drop, view, layer, startHeight + drop.height - drop.stopHeight);
			}
			else if (walked)
			{
				keepNear(drop, view, layer);
			}
			move(drop, front, gustSpeed, fallSpeed, 0);
			// Most drops are off screen, so that's checked first.
			float distance = view.distance(drop.east, drop.down, drop.north, reach);
			if (distance < 0 || drop.absent || !shows(drop, drop.east, drop.north, view))
			{
				continue;
			}
			// Over a roof that's hidden, it would show falling into the building.
			if (drop.stopHeight > 0 && view.isRoofHidden(drop.roofTile) || view.isOverRoom(drop.east, drop.down, drop.north))
			{
				continue;
			}
			if (draw(drop, distance, view, models.of(drop.night)))
			{
				drawn++;
			}
		}
	}

	// Whether a place is close enough to the player for a drop to show there.
	private static boolean shows(Drop drop, float east, float north, View view)
	{
		float dx = east - view.centre.getX();
		float dy = north - view.centre.getY();
		return dx * dx + dy * dy < drop.within;
	}

	// Whether a drop that has come down leaves something behind.
	private boolean leavesMark(Drop drop, View view)
	{
		if (drop.absent || !shows(drop, drop.landEast, drop.landNorth, view) || !nearPlayer(view, drop, landedTiles(drop)))
		{
			return false;
		}
		return drop.stopHeight == 0
			|| (drop.onRoof || drop.wall != Walls.NONE) && !view.isRoofHidden(drop.roofTile);
	}

	// Puts a drop where it is on its way to its spot, given the speeds of the gusts and of its fall in units a second, or
	// where it will be when it's at its height some seconds from now.
	static void move(Drop drop, Gusts.Front wind, float gust, float fall, float later)
	{
		float left = drop.left();
		drop.east = drop.landEast - drop.driftEast * left;
		drop.north = drop.landNorth - drop.driftNorth * left;
		drop.down = drop.ground - drop.height;
		drop.leanEast = drop.driftEast;
		drop.leanNorth = drop.driftNorth;
		drop.force = 0;
		if (gust <= 0 || fall <= 0)
		{
			return;
		}
		// How far gusts will carry it before it lands is known already, so it starts that much the other way.
		double now = wind.timeAt(drop.landEast, drop.landNorth) + later;
		float pace = fall * drop.pace;
		double landing = now + left / pace;
		float along = (wind.carried(landing) - wind.carried(now)) * gust;
		float aside = (wind.turned(landing) - wind.turned(now)) * gust;
		drop.east -= wind.east * along - wind.north * aside;
		drop.north -= wind.north * along + wind.east * aside;
		// Which way it's going right now.
		drop.force = wind.force(now);
		float pushed = drop.force * gust / pace;
		float turned = wind.turn(now) * gust / pace;
		drop.leanEast += wind.east * pushed - wind.north * turned;
		drop.leanNorth += wind.north * pushed + wind.east * turned;
	}

	// Takes the objects out of a scene that's being loaded; everything is put back on the next frame drawn.
	void leaveScene()
	{
		drawn = 0;
		models.clear();
		for (DayNight shade : shades)
		{
			shade.clear();
		}
	}

	// Moves what's landed by the given local units, as the scene's corner moved the other way.
	void shift(int east, int north)
	{
		for (Landed l : landed)
		{
			l.east += east;
			l.north += north;
		}
	}

	// The same for one sky's drops. Where they are now is worked out from where they land.
	static void shift(Layer layer, int east, int north)
	{
		for (Drop drop : layer.drops)
		{
			drop.landEast += east;
			drop.landNorth += north;
		}
	}

	// Takes it all out of the scene and forgets what's landed, keeping the models to use again.
	void clear()
	{
		landed.clear();
		leaveScene();
	}

	// The same, letting go of the models.
	void discard()
	{
		clear();
		models.discard();
		for (DayNight shade : shades)
		{
			shade.discard();
		}
	}

	private void updateLanded(View view)
	{
		// In one pass, as the ones that are done are usually at the front.
		landed.removeIf(l ->
		{
			l.age += view.dt;
			return l.age >= lifetime(l);
		});
		float reach = landedReach();
		for (Landed l : landed)
		{
			// On a slope, its edges reach further up and down.
			float distance = view.distance(l.east, l.down, l.north, reach * (1 + Math.abs(l.slopeEast) + Math.abs(l.slopeNorth)));
			if (distance >= 0 && !view.isRoofHidden(l.roofTile))
			{
				float light = shades.length == 0 || !lit ? -1 : lightness(l, view, distance);
				draw(l, view.scale / distance, (light < 0 ? models : shades[Math.round(light * (shades.length - 1))]).of(l.night));
			}
		}
	}

	// Adds something landed which didn't come from the sky.
	void leave(Landed l, Drop drop, View view)
	{
		l.night = night;
		if (!drop.onWater)
		{
			view.terrain.tilt(l, drop.landEast, drop.landNorth, drop.onRoof);
		}
		landed.add(l);
	}

	// The triangles for drops starting now.
	Batches models()
	{
		return models.of(night);
	}

	// How many tiles from the player a drop can leave something.
	float landedTiles(Drop drop)
	{
		return landedTiles;
	}

	// Whether a drop lands close enough to the player to leave something: always near them, then less and less often out
	// to this many tiles.
	static boolean nearPlayer(View view, Drop drop, float tiles)
	{
		float dx = drop.landEast - view.centre.getX();
		float dy = drop.landNorth - view.centre.getY();
		float reach = tiles * Perspective.LOCAL_TILE_SIZE;
		float out = (float) Math.sqrt(dx * dx + dy * dy) / reach;
		if (out >= 1)
		{
			return false;
		}
		if (out <= landedFadeStart)
		{
			return true;
		}
		float t = (out - landedFadeStart) / (1 - landedFadeStart);
		return ThreadLocalRandom.current().nextFloat() >= t * t * (3 - 2 * t);
	}

	// A count given for the usual area, for a square this many tiles from the player at full density.
	static int forSquare(int count, float radius)
	{
		float scale = radius / COUNT_RADIUS;
		return Math.round(count * scale * scale);
	}

	// The same for an area this many tiles from the player that thins out with the fade.
	static int forArea(int count, float radius)
	{
		return Math.round(forSquare(count, radius) * fade.share);
	}

	// Rain drops all take the same time to fall, so any that bunch up stay bunched up.
	// Drops are therefore let go at random, and new ones start at random heights.
	private void matchDropCount(View view, Layer layer, int target)
	{
		ThreadLocalRandom r = ThreadLocalRandom.current();
		List<Drop> drops = layer.drops;
		while (drops.size() - layer.last > target)
		{
			Drop drop = drops.get(r.nextInt(drops.size()));
			if (!drop.last)
			{
				drop.last = true;
				layer.last++;
			}
		}
		// A few new drops start out of sight above the others; a lot at once fill the air right away.
		int above = target - (drops.size() - layer.last) > BURST ? 0 : startHeight;
		while (drops.size() - layer.last < target)
		{
			Drop drop = new Drop();
			place(drop, view, layer, above + r.nextInt(startHeight));
			drops.add(drop);
		}
	}

	// Moves a drop the player has left behind to the other side of them, still at the same height.
	// Snow falls so slowly that a boat would otherwise sail out of it.
	private void keepNear(Drop drop, View view, Layer layer)
	{
		int reach = Math.round(radius * Perspective.LOCAL_TILE_SIZE);
		int dx = drop.landEast - view.centre.getX();
		int dy = drop.landNorth - view.centre.getY();
		if (Math.max(Math.abs(dx), Math.abs(dy)) > reach + Perspective.LOCAL_TILE_SIZE)
		{
			setSpot(drop, view, layer,
				view.centre.getX() + Math.floorMod(dx + reach, 2 * reach) - reach,
				view.centre.getY() + Math.floorMod(dy + reach, 2 * reach) - reach);
			findWall(drop, view);
			findLeaves(drop, view);
		}
	}

	private static void setSpot(Drop drop, View view, Layer layer, int x, int y)
	{
		drop.landEast = x;
		drop.landNorth = y;
		drop.wall = Walls.NONE;
		drop.onLeaves = false;
		drop.ground = view.terrain.height(x, y);
		int surface = view.terrain.surfaceHeight(x, y, drop.ground);
		drop.onRoof = surface > 0;
		drop.stopHeight = drop.onRoof ? surface : view.terrain.guessedRoofHeight(x, y, drop.ground);
		drop.roofTile = drop.stopHeight > 0 ? view.terrain.roofTile(x, y) : 0;
		drop.onWater = drop.stopHeight == 0 && view.isWaterAt(x, y);
		drop.onLava = drop.stopHeight == 0 && view.terrain.isLavaAt(x, y);
		drop.absent = ThreadLocalRandom.current().nextFloat() >= view.climate.shareAt(layer.sky.place, x, y);
	}

	private void place(Drop drop, View view, Layer layer, float height)
	{
		pickSpot(drop, view, layer);
		drop.height = height;
		// Kept for the whole fall, so a streak always points the way it moves.
		drop.driftEast = driftEast;
		drop.driftNorth = driftNorth;
		drop.night = night;
		dress(drop);
		findWall(drop, view);
		findLeaves(drop, view);
	}

	// Follows a drop down to where it ends, and ends it on the first leaves in its way instead.
	private void findLeaves(Drop drop, View view)
	{
		float reach = landedTiles * 1.5f * Perspective.LOCAL_TILE_SIZE;
		if (Math.abs(drop.landEast - view.centre.getX()) > reach || Math.abs(drop.landNorth - view.centre.getY()) > reach
			|| ThreadLocalRandom.current().nextFloat() * 100 >= leafHits)
		{
			return;
		}
		Leaves leaves = view.terrain.leaves();
		int top = leaves.topNear(drop.landEast, drop.landNorth);
		float height = Math.min(drop.height, drop.ground - top);
		if (top == Roofs.NONE || height <= drop.stopHeight)
		{
			return;
		}
		probe.landEast = drop.landEast;
		probe.landNorth = drop.landNorth;
		probe.ground = drop.ground;
		probe.stopHeight = drop.stopHeight;
		probe.driftEast = drop.driftEast;
		probe.driftNorth = drop.driftNorth;
		probe.pace = drop.pace;
		float step = LEAF_STEP / Math.max(1, lean / drop.pace);
		while (height > drop.stopHeight)
		{
			float lower = Math.max(drop.stopHeight, height - step);
			probe.height = (height + lower) / 2;
			follow(drop);
			int down = leaves.hit(probe.east, probe.north, drop.ground - height, drop.ground - lower);
			if (down != Roofs.NONE)
			{
				int tree = leaves.treeAt(probe.east, probe.north);
				end(drop, Math.round(probe.east), Math.round(probe.north), Math.min(down, drop.ground - 1));
				drop.onRoof = true;
				drop.onLeaves = true;
				drop.roofTile = tree;
				return;
			}
			height = lower;
		}
	}

	// Follows a drop down the way the wind will take it, near walls, and ends it at the first roof or wall it meets.
	// Slanted drops get in under the eaves, which just looking up from the ground would miss.
	private void findWall(Drop drop, View view)
	{
		Terrain terrain = view.terrain;
		Walls walls = terrain.walls;
		// Only where splashes and flakes are left; further off nobody can tell.
		float reach = landedTiles * 1.5f * Perspective.LOCAL_TILE_SIZE;
		if (Math.abs(drop.landEast - view.centre.getX()) > reach || Math.abs(drop.landNorth - view.centre.getY()) > reach)
		{
			return;
		}
		probe.landEast = drop.landEast;
		probe.landNorth = drop.landNorth;
		probe.ground = drop.ground;
		probe.stopHeight = 0;
		probe.driftEast = drop.driftEast;
		probe.driftNorth = drop.driftNorth;
		probe.pace = drop.pace;
		// Hard-blown snow crosses many tiles on the way, so both ends and the middle are checked for walls nearby.
		int from = Math.min(TALLEST_WALL, (int) drop.height);
		int top = walls.topNear(drop.landEast, drop.landNorth);
		for (int part = 1; part <= 2; part++)
		{
			probe.height = from * part / 2f;
			follow(drop);
			top = Math.min(top, walls.topNear(probe.east, probe.north));
		}
		if (top == Roofs.NONE)
		{
			return;
		}
		from = Math.min(from, drop.ground - top + ROOF_ROOM);
		if (from <= 0)
		{
			return;
		}
		// Short enough steps to stay under a tile sideways, however hard it's blown.
		float step = WALL_STEP / Math.max(1, lean / drop.pace);
		probe.height = from;
		follow(drop);
		float east = probe.east;
		float down = probe.down;
		float north = probe.north;
		boolean under = down > coverAt(terrain, east, north);
		// Starting under a roof, there's no telling how it got there.
		if (under)
		{
			return;
		}
		float height = probe.height;
		float inside = 0;
		while (height > 0)
		{
			float lower = Math.max(0, height - step);
			probe.height = lower;
			follow(drop);
			float toEast = probe.east;
			float toDown = probe.down;
			float toNorth = probe.north;
			int wall = walls.hit(east, down, north, toEast, toDown, toNorth);
			// Only the way up to the wall counts, if there's one.
			float reached = wall == Walls.NONE ? 1 : Math.max(0, walls.hitShare - 0.01f);
			boolean below = isUnder(terrain, east, down, north, toEast, toDown, toNorth, reached);
			if (below && !under)
			{
				// Finds where it got under. Going through a roof, it's right at its surface there; coming in below the
				// eaves, it's well under it.
				float above = 0;
				for (int i = 0; i < 5; i++)
				{
					float middle = (above + reached) / 2;
					if (isUnder(terrain, east, down, north, toEast, toDown, toNorth, middle))
					{
						reached = middle;
					}
					else
					{
						above = middle;
					}
				}
				float atEast = east + (toEast - east) * reached;
				float atDown = down + (toDown - down) * reached;
				float atNorth = north + (toNorth - north) * reached;
				if (atDown - coverAt(terrain, atEast, atNorth) < ROOF_DEPTH)
				{
					endOnRoof(drop, terrain, atEast, atNorth);
					return;
				}
			}
			if (wall != Walls.NONE)
			{
				end(drop, Math.round(walls.hitEast), Math.round(walls.hitNorth), walls.hitDown);
				drop.wall = wall;
				drop.roofTile = walls.hitTile;
				return;
			}
			under = below;
			boolean roofed = under && terrain.isRoofedTile((int) toEast >> Perspective.LOCAL_COORD_BITS, (int) toNorth >> Perspective.LOCAL_COORD_BITS);
			inside = roofed ? inside + Math.max(Math.abs(toEast - east), Math.abs(toNorth - north)) : 0;
			if (roofed && (lower == 0 || inside > DEEPEST_PORCH))
			{
				// In a porch, or indoors past something that isn't a wall it knows. It just ends there.
				end(drop, Math.round(toEast), Math.round(toNorth), Math.min(Math.round(toDown), drop.ground - 1));
				return;
			}
			east = toEast;
			down = toDown;
			north = toNorth;
			height = lower;
		}
		// Nothing in the way, so it reaches the ground, also when that's below an eave.
		end(drop, drop.landEast, drop.landNorth, drop.ground);
	}

	// Whether something is under a roof or higher floor, this far along a line.
	private static boolean isUnder(Terrain terrain, float east, float down, float north, float toEast, float toDown, float toNorth, float share)
	{
		return down + (toDown - down) * share > coverAt(terrain, east + (toEast - east) * share, north + (toNorth - north) * share);
	}

	// The height of whatever's over a place, a roof or a higher floor, or Roofs.NONE in the open.
	private static int coverAt(Terrain terrain, float east, float north)
	{
		int ground = terrain.height((int) east, (int) north);
		int height = terrain.roofHeight((int) east, (int) north, ground);
		return height > 0 ? ground - height : Roofs.NONE;
	}

	private static void end(Drop drop, int east, int north, int down)
	{
		drop.landEast = east;
		drop.landNorth = north;
		drop.stopHeight = drop.ground - down;
		drop.wall = Walls.NONE;
		drop.onRoof = false;
		drop.roofTile = 0;
		drop.onWater &= drop.stopHeight == 0;
		drop.onLava &= drop.stopHeight == 0;
	}

	private static void endOnRoof(Drop drop, Terrain terrain, float east, float north)
	{
		int x = Math.round(east);
		int y = Math.round(north);
		int ground = terrain.height(x, y);
		int surface = terrain.surfaceHeight(x, y, ground);
		int height = surface > 0 ? surface : terrain.guessedRoofHeight(x, y, ground);
		end(drop, x, y, ground - height);
		drop.onRoof = surface > 0;
		drop.roofTile = terrain.roofTile(x, y);
	}

	// Moves the probe to where a drop will be once it's down to the probe's height. The wind will have changed by then.
	private void follow(Drop drop)
	{
		move(probe, wind, gustSpeed, fallSpeed, fallSpeed > 0 ? (drop.height - probe.height) / (fallSpeed * drop.pace) : 0);
	}

	// Forgets what's landed, as it was left where the player was.
	void forgetLanded()
	{
		landed.clear();
	}

	// Picks how far from the player a drop shows, and where within that it lands.
	private void pickSpot(Drop drop, View view, Layer layer)
	{
		ThreadLocalRandom r = ThreadLocalRandom.current();
		float reach = radius * Perspective.LOCAL_TILE_SIZE;
		drop.within = fade.forDrop() * reach * reach;
		double out = Math.sqrt(drop.within * r.nextDouble());
		if (tries > 1 && spread == null)
		{
			spread = new Spread();
		}
		int x = 0;
		int y = 0;
		long most = -1;
		// All as far from the player, so the fade stays the same. Picked from the whole area around them, so a sky over part
		// of it is as dense as one over all of it.
		for (int i = 0; i < Math.max(1, tries); i++)
		{
			double way = r.nextDouble(2 * Math.PI);
			int tryX = view.centre.getX() + (int) Math.round(out * Math.cos(way));
			int tryY = view.centre.getY() + (int) Math.round(out * Math.sin(way));
			long room = tries > 1 ? spread.room(tryX, tryY) : 0;
			if (room > most)
			{
				most = room;
				x = tryX;
				y = tryY;
			}
		}
		if (tries > 1)
		{
			spread.add(x, y);
		}
		setSpot(drop, view, layer, x, y);
	}

	// For the debug plugin.
	int landedCount()
	{
		return landed.size();
	}

	int objects()
	{
		int objects = models.objects();
		for (DayNight shade : shades)
		{
			objects += shade.objects();
		}
		return objects;
	}

	int faces()
	{
		int faces = models.faces();
		for (DayNight shade : shades)
		{
			faces += shade.faces();
		}
		return faces;
	}
}
