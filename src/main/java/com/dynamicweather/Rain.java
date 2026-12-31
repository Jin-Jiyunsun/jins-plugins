package com.dynamicweather;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Perspective;
import net.runelite.api.coords.LocalPoint;

// Straight streaks, some making a splash where they land, or a ripple on water.
class Rain extends Falling
{
	static final Color COLOUR = new Color(0x7A818D);
	static final int START_HEIGHT = 3000;
	static final float LENGTH = 60;
	// The speed, in tiles per second, at which a streak is its usual length; faster drops are longer.
	private static final float LENGTH_SPEED = 20;
	static final float WIDTH = 1.5f;
	static final float WIDEST_PIXELS = 1.5f;
	// Faces in each streak: one tapers from the drop to a point at its tail, two is an even strip.
	static final int FACES = 1;
	static final float LENGTH_VARIATION = 15;
	static final float SPEED_VARIATION = 10;
	static final float SPLASH_MILLIS = 260;
	// How much splashes differ in size and time, in percent either way.
	private static final float SPLASH_VARIATION = 25;
	// Drops falling off the edges of roofs: the percentage of spots with one every EAVE_SECONDS in a Storm, their size, how fast they speed up in units a second each second, how large their splash is in percent and how many
	// tiles from the player they're seen.
	static final float EAVE_SHARE = 25;
	static final float EAVE_SECONDS = 2;
	static final float EAVE_WIDTH = 1.25f;
	static final float EAVE_LENGTH = 4;
	// The bead hanging at the edge first, and how wide it may look on screen, in pixels.
	static final float EAVE_BEAD = 5;
	static final float EAVE_BEAD_WIDTH = 2;
	static final float EAVE_PIXELS = 3;
	// How long it swells and then sinks, give or take EAVE_TIME_VARIATION, how far it sinks before it breaks off, and how
	// quickly it then snaps into a droplet.
	static final float EAVE_FORM_SECONDS = 0.6f;
	static final float EAVE_PULL_SECONDS = 0.4f;
	static final float EAVE_PULL = 14;
	static final float EAVE_SNAP = 0.08f;
	private static final float EAVE_TIME_VARIATION = 30;
	// How much of the wind's speed they pick up in each second they fall, in percent.
	static final float EAVE_WIND = 18;
	// The furthest it carries them, and how far from a wall it leaves them.
	private static final float EAVE_FURTHEST = 110;
	private static final float EAVE_WALL_ROOM = 8;
	static final float EAVE_GRAVITY = 2500;
	static final float EAVE_SPLASH = 70;
	static final float EAVE_TILES = 30;
	// The percentage of spots for the leaves of trees.
	static final float LEAF_SHARE = 12;
	// How far drops from leaves are moved from there towards the middle of the tree, in percent.
	static final float LEAF_INSET = 35;
	// The percentage of raindrops which land on leaves in their way.
	static final float LEAF_HITS = 100;
	// How much the falling droplets stretch, in units for every 1000 units a second they fall, and the longest they get.
	static final float EAVE_STRETCH = 12;
	static final float EAVE_LONGEST = 14;
	// How much they differ in how fast they speed up, in percent.
	private static final float EAVE_VARIATION = 15;
	private static final int DRIP_TRIES = 6;
	private static final float EAVE_LEAST_FALL = 40;
	static final float DROPLET_WIDTH = 2.4f;
	// Splashes on walls: how long they last and their size in percent, both give or take SPLASH_VARIATION.
	static final float WALL_MILLIS = 260;
	static final float WALL_SIZE = 100;
	// How far the wind carries their droplets.
	private static final float WALL_BLOWN = 10;
	// How long droplets are, next to their shape's own lengths.
	static final float DROPLET_LENGTH = 0.8f;
	static final float RIPPLE_SIZE = 20;
	// The smallest and largest they get at random, in percent of that.
	static final float RIPPLE_SMALLEST = 90;
	static final float RIPPLE_LARGEST = 150;
	static final float RIPPLE_MILLIS = 330;
	// How much longer or shorter each one lasts at random, in percent.
	static final float RIPPLE_MILLIS_VARIATION = 30;
	// How many frames a ripple plays in, to look like the game's own animations, or 0 for smooth.
	static final int RIPPLE_FRAMES = 9;
	// How much ripples slow down as they spread: 1 is an even speed, higher starts faster and slows more.
	static final float RIPPLE_EASE = 2;
	static final float RIPPLE_WIDTH = 5;
	// How their rings thin out: 1 is evenly, higher thins sooner and leaves them fine for longer.
	static final float RIPPLE_THINNING = 1.5f;
	// How thick they stay while spreading, in percent of how they started, and the last part of their time, in percent, in
	// which that shrinks to nothing.
	static final float RIPPLE_KEEP = 20;
	static final float RIPPLE_END = 20;
	// How many spots each drop picks from, to leave fewer gaps.
	static final int TRIES = 8;
	// How many tiles from the player ripples are made. Open water shows any edge, so they go on until the rain has thinned out.
	static final float RIPPLE_TILES = 60;
	// How bright ripples are with 117 HD next to the rain, seen from above.
	static final float RIPPLE_BRIGHTNESS = 0.7f;
	static final float RIPPLE_NIGHT_BRIGHTNESS = 1;
	// With its day-night cycle off, its water reflects a fixed colour which stays bright in the rain.
	static final float RIPPLE_FIXED_BRIGHTNESS = 1;
	static final float RIPPLE_FIXED_GLOW = 2.2f;
	// With a low sun, when the sky it reflects is still light.
	static final float RIPPLE_LOW_SUN_BRIGHTNESS = 0.55f;
	static final float RIPPLE_LOW_SUN_GLOW = 1.25f;
	// The same at low angles, where its water reflects the sky: brighter by day, darker at night.
	static final float RIPPLE_GLOW = 1.6f;
	static final float RIPPLE_NIGHT_GLOW = 0.5f;
	private static final int RIPPLE_SHADES = 6;
	// With 117 HD, in dimmed and in full sun and at night: the colour's brightness, as a share, and its tint, as in HdColour.
	static final float HD_BRIGHTNESS = 0.78f;
	static final int HD_TINT = 1;
	static final float HD_SUN_BRIGHTNESS = 0.6f;
	static final int HD_SUN_TINT = 2;
	static final float HD_NIGHT_BRIGHTNESS = 0.78f;
	static final int HD_NIGHT_TINT = -1;
	// Marks a ripple among the splash shapes.
	private static final int RIPPLE = -1;
	// How far a ripple lies above the water.
	private static final float RIPPLE_HEIGHT = 1;
	// Ripples reaching fewer screen pixels from their middle than this have fewer sides, and fewer again under half.
	static final float RIPPLE_PIXELS = 6.5f;
	// A ring thinner than this can't be seen, so it isn't drawn.
	private static final float LEAST_WIDTH = 0.1f;

	// The frames of each splash shape.
	private final float[][][] splashShapes = RainShapes.splashes();
	private final float[][][] wallSplashes = RainShapes.wallSplashes();
	// Percent of drops landing on open ground.
	float splashes;
	// The shape every splash uses, or -1 for a random one; only the debug plugin changes it.
	int splashShape = -1;
	// The size of a streak in local units, and how much the drops' lengths and speeds differ, in percent either way.
	// Only the debug plugin changes these.
	float length = LENGTH;
	float width = WIDTH;
	float widestPixels = WIDEST_PIXELS;
	int faces = FACES;
	float lengthVariation = LENGTH_VARIATION;
	float speedVariation = SPEED_VARIATION;
	// Splash size in percent, how long one lasts and how wide its droplets are.
	float splashSize = 100;
	float splashMillis = SPLASH_MILLIS;
	float dropletWidth = DROPLET_WIDTH;
	float wallMillis = WALL_MILLIS;
	float wallSize = WALL_SIZE;
	// Where drops fall off roofs and leaves, the ones falling, and where they last did.
	private Eaves eaves;
	private final List<Drip> drips = new ArrayList<>();
	private final Spread dripSpread = new Spread();
	// The spots near the player and all their shares together, and what they were found for.
	private int[] nearSpots = new int[0];
	private int near;
	private float nearShares;
	private Eaves nearOf;
	private int nearCount;
	private LocalPoint nearCentre;
	private float nearAge;
	float eaveShare = EAVE_SHARE;
	float leafShare = LEAF_SHARE;
	float leafInset = LEAF_INSET;
	float eaveSeconds = EAVE_SECONDS;
	float eaveWidth = EAVE_WIDTH;
	float eaveLength = EAVE_LENGTH;
	float eaveBead = EAVE_BEAD;
	float eaveBeadWidth = EAVE_BEAD_WIDTH;
	float eavePixels = EAVE_PIXELS;
	float eaveFormSeconds = EAVE_FORM_SECONDS;
	float eavePullSeconds = EAVE_PULL_SECONDS;
	float eavePull = EAVE_PULL;
	float eaveSnap = EAVE_SNAP;
	float eaveWind = EAVE_WIND;
	float eaveGravity = EAVE_GRAVITY;
	float eaveStretch = EAVE_STRETCH;
	float eaveLongest = EAVE_LONGEST;
	float eaveSplash = EAVE_SPLASH;
	float eaveTiles = EAVE_TILES;
	float dropletLength = DROPLET_LENGTH;
	// How far ripples spread, how long they last and how thick they start.
	float rippleSize = RIPPLE_SIZE;
	float rippleSmallest = RIPPLE_SMALLEST;
	float rippleLargest = RIPPLE_LARGEST;
	float rippleMillis = RIPPLE_MILLIS;
	int rippleFrames = RIPPLE_FRAMES;
	float rippleMillisVariation = RIPPLE_MILLIS_VARIATION;
	float rippleWidth = RIPPLE_WIDTH;
	float rippleThinning = RIPPLE_THINNING;
	float rippleKeep = RIPPLE_KEEP;
	float rippleEnd = RIPPLE_END;
	float rippleEase = RIPPLE_EASE;
	float ripplePixels = RIPPLE_PIXELS;
	float rippleBrightness = RIPPLE_BRIGHTNESS;
	float rippleNightBrightness = RIPPLE_NIGHT_BRIGHTNESS;
	float rippleGlow = RIPPLE_GLOW;
	float rippleFixedBrightness = RIPPLE_FIXED_BRIGHTNESS;
	float rippleFixedGlow = RIPPLE_FIXED_GLOW;
	float rippleLowSunBrightness = RIPPLE_LOW_SUN_BRIGHTNESS;
	float rippleLowSunGlow = RIPPLE_LOW_SUN_GLOW;
	// Whether 117 HD's day-night cycle is off.
	boolean fixedSky;
	float rippleNightGlow = RIPPLE_NIGHT_GLOW;
	float rippleTiles = RIPPLE_TILES;
	// The rings being drawn, with 14, 10 and 6 sides.
	private final float[] nearRing = new float[14 * 12];
	private final float[] farRing = new float[10 * 12];
	private final float[] smallRing = new float[6 * 12];

	@Inject
	Rain(Client client)
	{
		super(client, START_HEIGHT, RIPPLE_SHADES);
		colour = COLOUR;
		tries = TRIES;
		leafHits = LEAF_HITS;
		hdBrightness = HD_BRIGHTNESS;
		hdNightBrightness = HD_NIGHT_BRIGHTNESS;
		hdTint = HD_TINT;
		hdNightTint = HD_NIGHT_TINT;
		hdSunBrightness = HD_SUN_BRIGHTNESS;
		hdSunTint = HD_SUN_TINT;
	}

	@Override
	void dress(Drop drop)
	{
		drop.size = vary(lengthVariation);
		drop.pace = vary(speedVariation);
	}

	// Goes by the edges found, or keeps the last ones until there are any.
	void useEaves(Eaves found, View view)
	{
		if (found != null)
		{
			eaves = found;
		}
		dripSpread.advance(view.dt);
		nearAge += view.dt;
		if (eaves != null && (eaves != nearOf || eaves.count != nearCount || !view.centre.equals(nearCentre) || nearAge > 0.5f))
		{
			findNear(view.centre);
		}
	}

	// Lists the spots near enough to the player to drip, and how often they do, less with distance.
	private void findNear(LocalPoint centre)
	{
		nearOf = eaves;
		nearCount = eaves.count;
		nearCentre = centre;
		nearAge = 0;
		nearShares = 0;
		near = 0;
		if (nearSpots.length < eaves.count)
		{
			nearSpots = new int[eaves.east.length];
		}
		for (int i = 0; i < eaves.count; i++)
		{
			float share = shareOf(i, centre);
			if (share > 0)
			{
				nearSpots[near++] = i;
				nearShares += share;
			}
		}
	}

	private float shareOf(int spot, LocalPoint centre)
	{
		float reach = eaveTiles * Perspective.LOCAL_TILE_SIZE;
		float dx = eaves.east[spot] - centre.getX();
		float dy = eaves.north[spot] - centre.getY();
		return Math.max(0, 1 - (dx * dx + dy * dy) / (reach * reach)) * (eaves.leafy[spot] ? leafShare : eaveShare) / 100;
	}

	void shiftEaves(int tilesEast, int tilesNorth, int sizeX, int sizeY)
	{
		if (eaves != null)
		{
			eaves.shift(tilesEast, tilesNorth, sizeX, sizeY);
			nearOf = null;
		}
		for (Drip drip : drips)
		{
			drip.east += tilesEast * Perspective.LOCAL_TILE_SIZE;
			drip.north += tilesNorth * Perspective.LOCAL_TILE_SIZE;
			drip.tile = 0;
		}
	}

	void forgetEaves()
	{
		eaves = null;
		nearOf = null;
		drips.clear();
	}

	// Lets drops fall from the edges of roofs and from leaves in one sky's rain. They let go one after another at a steady
	// pace: with every spot dripping at random, many would at once.
	void drip(View view, Place place, Layer layer, float drops)
	{
		float strength = Math.min(1, drops / WeatherType.STORM.settings.rain.drops);
		if (eaves == null || near == 0 || strength <= 0)
		{
			return;
		}
		float rate = strength * nearShares / Math.max(0.1f, eaveSeconds);
		layer.due += rate * view.dt;
		ThreadLocalRandom r = ThreadLocalRandom.current();
		while (layer.due >= layer.next)
		{
			layer.due -= layer.next;
			layer.next = 0.5f + r.nextFloat();
			startDrip(view, place, Math.min(view.dt, layer.due / rate));
		}
	}

	private void startDrip(View view, Place place, float age)
	{
		ThreadLocalRandom r = ThreadLocalRandom.current();
		float most = Math.max(leafShare, eaveShare) / 100;
		int spot = -1;
		long room = -1;
		int found = 0;
		// Picks a few by how often they drip, and takes the one furthest from the latest others.
		for (int i = 0; i < 100 && found < DRIP_TRIES; i++)
		{
			int other = nearSpots[r.nextInt(near)];
			if (r.nextFloat() * most >= shareOf(other, view.centre))
			{
				continue;
			}
			found++;
			long otherRoom = dripSpread.room((int) eaves.east[other], (int) eaves.north[other]);
			if (otherRoom > room)
			{
				room = otherRoom;
				spot = other;
			}
		}
		if (spot < 0)
		{
			return;
		}
		dripSpread.add((int) eaves.east[spot], (int) eaves.north[spot]);
		Drip drip = new Drip();
		drip.east = eaves.east[spot] + eaves.inEast[spot] * leafInset / 100;
		drip.north = eaves.north[spot] + eaves.inNorth[spot] * leafInset / 100;
		drip.down = eaves.down[spot];
		drip.tile = eaves.roofTile[spot];
		int x = Math.round(drip.east);
		int y = Math.round(drip.north);
		drip.ground = view.terrain.height(x, y);
		drip.fall = drip.ground - view.terrain.surfaceHeight(x, y, drip.ground) - drip.down;
		// Something else is over it, or right below it.
		if (drip.fall < EAVE_LEAST_FALL || r.nextFloat() >= view.climate.shareAt(place, drip.east, drip.north))
		{
			return;
		}
		drip.age = age;
		drip.form = eaveFormSeconds * vary(EAVE_TIME_VARIATION);
		drip.pull = eavePullSeconds * vary(EAVE_TIME_VARIATION);
		drip.pace = vary(EAVE_VARIATION);
		drip.windEast = driftEast * fallSpeed;
		drip.windNorth = driftNorth * fallSpeed;
		drip.gust = gustSpeed;
		drips.add(drip);
	}

	void moveDrips(View view)
	{
		drips.removeIf(drip -> !moveDrip(drip, view));
	}

	// Moves and draws one, and returns whether it's still falling.
	private boolean moveDrip(Drip drip, View view)
	{
		drip.age += view.dt;
		if (!drip.loose && drip.age >= drip.form + drip.pull)
		{
			drip.loose = true;
			blow(drip, view);
		}
		drip.shape(this);
		boolean hidden = drip.tile != 0 && view.isRoofHidden(drip.tile);
		if (drip.bottom >= drip.fall)
		{
			if (!hidden)
			{
				landOffEave(view, Math.round(drip.east + drip.blownEast), Math.round(drip.north + drip.blownNorth), drip.ground, Math.round(drip.down + drip.fall));
			}
			return false;
		}
		float bottom = drip.down + drip.bottom;
		float east = drip.east + drip.blownEast;
		float north = drip.north + drip.blownNorth;
		float distance = hidden || view.isOverRoom(east, bottom, north) ? -1 : view.distance(east, bottom, north, drip.length);
		if (distance >= 0)
		{
			float widest = Drip.mix(eavePixels, widestPixels, drip.snapped) * distance / view.scale;
			models().addLine(east, bottom, north,
				east - drip.leanEast * drip.length, bottom - drip.length, north - drip.leanNorth * drip.length, Math.min(drip.width, widest), true);
		}
		return true;
	}

	// Works out how the wind there takes one that breaks off now, and where that lands it.
	private void blow(Drip drip, View view)
	{
		double now = wind.timeAt(drip.east, drip.north);
		// A lull can't blow it back against the wind.
		float along = Math.max(wind.force(now) * drip.gust, -(drip.windEast * wind.east + drip.windNorth * wind.north));
		float aside = wind.turn(now) * drip.gust;
		float pushEast = (drip.windEast + wind.east * along - wind.north * aside) * eaveWind / 100;
		float pushNorth = (drip.windNorth + wind.north * along + wind.east * aside) * eaveWind / 100;
		float seconds = drip.fallSeconds(this);
		float half = seconds * seconds / 2;
		float far = (float) Math.sqrt(pushEast * pushEast + pushNorth * pushNorth) * half;
		if (far < 1)
		{
			return;
		}
		float share = Math.min(1, EAVE_FURTHEST / far);
		// Blown towards the house, it comes down along the wall instead of going through.
		if (view.terrain.walls.hit(drip.east, drip.down, drip.north,
			drip.east + pushEast * half * share, drip.down + drip.fall, drip.north + pushNorth * half * share) != Walls.NONE)
		{
			share *= Math.max(0, view.terrain.walls.hitShare - EAVE_WALL_ROOM / (far * share));
		}
		drip.pushEast = pushEast * share;
		drip.pushNorth = pushNorth * share;
		int x = Math.round(drip.east + drip.pushEast * half);
		int y = Math.round(drip.north + drip.pushNorth * half);
		int ground = view.terrain.height(x, y);
		// Blown in under the deck the player is on, it goes on down to the ground beside it.
		if (ground - drip.down < EAVE_LEAST_FALL)
		{
			return;
		}
		drip.ground = ground;
		float fall = ground - view.terrain.surfaceHeight(x, y, ground) - drip.down;
		// Under the eaves, the roof over it is no place to land.
		drip.fall = fall < EAVE_LEAST_FALL ? ground - drip.down : fall;
	}

	private void landOffEave(View view, int x, int y, int ground, int stop)
	{
		boolean onRoof = stop < ground;
		Drop drop = new Drop();
		drop.landEast = x;
		drop.landNorth = y;
		drop.ground = ground;
		drop.stopHeight = ground - stop;
		drop.onRoof = onRoof;
		drop.onWater = !onRoof && view.isWaterAt(x, y);
		if (!nearPlayer(view, drop, landedTiles))
		{
			return;
		}
		ThreadLocalRandom r = ThreadLocalRandom.current();
		double turn = r.nextDouble(2 * Math.PI);
		boolean ripple = drop.onWater && hasRoom(drop, view, rippleSize);
		Landed l = new Landed(x, stop, y, ripple ? RIPPLE : r.nextInt(splashShapes.length), ripple ? 1 : splashSize * eaveSplash / 10000,
			(float) Math.sin(turn), (float) Math.cos(turn));
		l.roofTile = onRoof ? view.terrain.roofTile(x, y) : 0;
		leave(l, drop, view);
	}

	// A random factor within this many percent of 1.
	private static float vary(float percent)
	{
		return 1 + (ThreadLocalRandom.current().nextFloat() * 2 - 1) * percent / 100;
	}

	// The longest a streak gets.
	@Override
	float reach()
	{
		return length * (1 + lengthVariation / 100) * (1 + speedVariation / 100) * speed / LENGTH_SPEED * lean;
	}

	@Override
	boolean draw(Drop drop, float distance, View view, Batches batches)
	{
		float l = length * drop.size * drop.pace * speed / LENGTH_SPEED;
		// Never wider on screen than widestPixels, so streaks stay thin up close and zoomed in.
		float w = Math.min(width, widestPixels * distance / view.scale);
		// The top trails the bottom, against the direction of travel.
		batches.addLine(drop.east, drop.down, drop.north,
			drop.east - drop.leanEast * l, drop.down - l, drop.north - drop.leanNorth * l, w, faces == 1);
		return true;
	}

	@Override
	float landedTiles(Drop drop)
	{
		return drop.onWater ? rippleTiles : super.landedTiles(drop);
	}

	@Override
	Landed land(Drop drop, View view)
	{
		ThreadLocalRandom r = ThreadLocalRandom.current();
		if (r.nextFloat() * 100 >= splashes)
		{
			return null;
		}
		if (drop.wall != Walls.NONE)
		{
			double turn = r.nextDouble(2 * Math.PI);
			Landed splash = new Landed(drop.landEast, drop.ground - drop.stopHeight, drop.landNorth,
				r.nextInt(wallSplashes.length), splashSize / 100 * wallSize / 100 * vary(SPLASH_VARIATION), (float) Math.sin(turn), (float) Math.cos(turn));
			splash.lasting = vary(SPLASH_VARIATION);
			return splash;
		}
		float size = (rippleSmallest + r.nextFloat() * (rippleLargest - rippleSmallest)) / 100;
		if (drop.onWater && hasRoom(drop, view, rippleSize * size))
		{
			double turn = r.nextDouble(2 * Math.PI);
			Landed ripple = new Landed(drop.landEast, drop.ground, drop.landNorth, RIPPLE, size,
				(float) Math.sin(turn), (float) Math.cos(turn));
			// Larger ones last longer too.
			ripple.lasting = size * vary(rippleMillisVariation);
			return ripple;
		}
		if (drop.onWater && !nearPlayer(view, drop, landedTiles))
		{
			return null;
		}
		int kind = splashShape >= 0 ? splashShape : r.nextInt(RainShapes.SPLASH_KINDS);
		// Slanted rain splashes onwards, give or take 15 degrees; otherwise any way round will do.
		boolean downwind = kind == RainShapes.SIDEWAYS && (drop.driftEast != 0 || drop.driftNorth != 0);
		double turn = Math.toRadians(downwind ? r.nextDouble(-15, 15) - windDegrees : r.nextDouble(360));
		Landed splash = new Landed(drop.landEast, drop.ground - drop.stopHeight, drop.landNorth,
			kind + RainShapes.SPLASH_KINDS * r.nextInt(RainShapes.SPLASH_VERSIONS), splashSize / 100 * vary(SPLASH_VARIATION), (float) Math.sin(turn), (float) Math.cos(turn));
		splash.lasting = vary(SPLASH_VARIATION);
		return splash;
	}

	// Whether a ripple stays on the water all round. By the shore there's a splash instead.
	private static boolean hasRoom(Drop drop, View view, float reach)
	{
		int straight = Math.round(reach);
		int slanted = Math.round(reach * 0.7f);
		int x = drop.landEast;
		int y = drop.landNorth;
		return view.isWaterAt(x - straight, y) && view.isWaterAt(x + straight, y) && view.isWaterAt(x, y - straight) && view.isWaterAt(x, y + straight)
			&& view.isWaterAt(x - slanted, y - slanted) && view.isWaterAt(x + slanted, y - slanted)
			&& view.isWaterAt(x - slanted, y + slanted) && view.isWaterAt(x + slanted, y + slanted);
	}

	@Override
	float lifetime(Landed l)
	{
		float millis = l.shape == RIPPLE ? rippleMillis : l.wall == Walls.NONE ? splashMillis : wallMillis;
		return millis * l.lasting / 1000;
	}

	@Override
	float shade(float light, boolean night)
	{
		float above = !night ? fixedSky ? rippleFixedBrightness : rippleBrightness : isSunUp() ? rippleLowSunBrightness : rippleNightBrightness;
		float low = !night ? fixedSky ? rippleFixedGlow : rippleGlow : isSunUp() ? rippleLowSunGlow : rippleNightGlow;
		return above + (low - above) * light;
	}

	// Whether the sun is low but still up.
	private boolean isSunUp()
	{
		return glow == HdClock.Glow.RED || glow == HdClock.Glow.ORANGE;
	}

	// As much as 117 HD's water reflects at the angle a ripple is seen from.
	@Override
	float lightness(Landed l, View view, float distance)
	{
		return l.shape == RIPPLE ? Math.min(1, 1.2f * (1 - Math.max(0, l.down - view.cameraDown) / distance)) : -1;
	}

	@Override
	float landedReach()
	{
		float onWall = (RainShapes.WALL_REACH + 2 * WALL_BLOWN) * wallSize / 100;
		float splash = Math.max(RainShapes.SPLASH_REACH, onWall) * splashSize / 100 * (1 + SPLASH_VARIATION / 100);
		return Math.max(splash, rippleSize * Math.max(rippleSmallest, rippleLargest) / 100);
	}

	@Override
	void draw(Landed l, float pixels, Batches batches)
	{
		if (l.shape == RIPPLE)
		{
			drawRipple(l, pixels, batches);
			return;
		}
		if (l.wall != Walls.NONE)
		{
			drawOffWall(l, batches);
			return;
		}
		int frame = Math.min((int) (l.age / lifetime(l) * RainShapes.SPLASH_FRAMES), RainShapes.SPLASH_FRAMES - 1);
		float[] droplets = splashShapes[l.shape][frame];
		for (int i = 0; i < droplets.length; i += 5)
		{
			if (droplets[i + 4] == 0)
			{
				continue;
			}
			float outEast = (droplets[i + 2] * l.sin + droplets[i] * l.cos) * l.size;
			float outNorth = (droplets[i + 2] * l.cos - droplets[i] * l.sin) * l.size;
			float east = l.east + outEast;
			// Thrown up from the slope it's on.
			float down = l.down + droplets[i + 1] * l.size + l.drop(outEast, outNorth);
			float north = l.north + outNorth;
			batches.addLine(east, down, north, east, down - droplets[i + 3] * dropletLength * l.size, north, dropletWidth * droplets[i + 4] * l.size, true);
		}
	}

	// Droplets thrown out from a wall and falling, keeping the slant of the drop that hit.
	private void drawOffWall(Landed l, Batches batches)
	{
		int outEast = Walls.outEast(l.wall);
		int outNorth = Walls.outNorth(l.wall);
		float done = Math.min(0.999f, l.age / lifetime(l));
		// Either way round, and carried along by the wind.
		int side = l.sin < 0 ? -1 : 1;
		float blown = (l.leanNorth * outEast - l.leanEast * outNorth) * WALL_BLOWN * done;
		float[] droplets = wallSplashes[l.shape][(int) (done * RainShapes.WALL_FRAMES)];
		float slant = dropletLength * l.size / (float) Math.sqrt(1 + l.leanEast * l.leanEast + l.leanNorth * l.leanNorth);
		for (int i = 0; i < droplets.length; i += 5)
		{
			if (droplets[i + 4] == 0)
			{
				continue;
			}
			float along = (droplets[i] * side + blown) * l.size;
			float out = droplets[i + 1] * l.size;
			float east = l.east - outNorth * along + outEast * out;
			float down = l.down + droplets[i + 2] * l.size;
			float north = l.north + outEast * along + outNorth * out;
			float length = droplets[i + 3] * slant;
			batches.addLine(east, down, north,
				east - l.leanEast * length, down - length, north - l.leanNorth * length, dropletWidth * droplets[i + 4] * l.size, true);
		}
	}

	// A flat ring which spreads quickly at first, thinning away to nothing.
	private void drawRipple(Landed l, float pixels, Batches batches)
	{
		float done = l.age / lifetime(l);
		if (rippleFrames > 0)
		{
			// Each frame shows how it looks halfway through it.
			done = ((int) (done * rippleFrames) + 0.5f) / rippleFrames;
		}
		float left = 1 - done;
		float reach = rippleSize * l.size * (1 - 0.8f * (float) Math.pow(left, rippleEase));
		float keep = rippleKeep / 100;
		float thickness = keep + (1 - keep) * (float) Math.pow(left, rippleThinning);
		if (left * 100 < rippleEnd)
		{
			thickness *= left * 100 / rippleEnd;
		}
		float width = Math.min(reach, rippleWidth * thickness);
		if (width < LEAST_WIDTH)
		{
			return;
		}
		float seen = reach * pixels;
		float[] ring = seen >= ripplePixels ? nearRing : seen >= ripplePixels / 2 ? farRing : smallRing;
		RainShapes.ring(ring, reach, width);
		batches.addFlat(ring, l.east, l.down - RIPPLE_HEIGHT, l.north, l.cos, 0, -l.sin, l.sin, 0, l.cos);
	}
}
