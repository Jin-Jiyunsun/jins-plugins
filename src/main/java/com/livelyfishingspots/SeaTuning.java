package com.livelyfishingspots;

import java.util.HashMap;
import java.util.Map;
import net.runelite.api.gameval.ItemID;

/**
 * How each kind swims and looks: flocking round the sea spots or in their lanes, at lakes and shores with lakebend and
 * in rivers with riverbend, and the shapes of Sailing shoal marlin. The sea's values hold for every kind, each kind's
 * own over them.
 */
final class SeaTuning
{
	/**
	 * One kind's values.
	 */
	static final class Tune
	{
		// Whether it flocks; a spot with any kind that doesn't swims in lanes. In those, whether it wags its tail
		// and leans by these values (no turn bend) instead of swinging and tipping; and at lakes and shores, whether it
		// wags and leans by them (no turn or head bend) instead of swinging, bobbing, dipping and tipping.
		final boolean flock;
		final boolean laneBend;
		final boolean lakeBend;
		// In rivers, likewise (tipped only on sloping water and through leaps, then without wag or lean).
		final boolean riverBend;
		// At lakes and shores, how fast it turns while roaming (radians per client tick; 0 as usual).
		final double lakeTurn;
		// At lakes, shores and rivers, how far its head bends into the sharpest turn (degrees; 0 none); and with 117
		// HD, above 0, its depth a share of the water under it, counted at most this deep (local units; 0: its own
		// depth).
		final double inlandHead;
		final double bedDeepest;
		// There, tuned, at least so many tail beats a second and so much of its tail's swing (share) however slow.
		final double inlandBeats;
		final double inlandWag;
		// How many its spot has, varying up to countSpread of that either way each time the spot starts (not
		// hunters).
		final double count;
		final double countSpread;
		// Flocking: away from fish within space (body lengths); along and towards its own kind within view, if it
		// schools; back to the spot (gently within radius, local units); how many of its lengths others keep from it;
		// and whether it swims right through other kinds, kept apart only from its own.
		final double separate;
		final double align;
		final double cohere;
		final double seek;
		final double space;
		final double view;
		final double radius;
		final boolean schools;
		final double room;
		final boolean through;
		// Share of its room it keeps side to side (1 all of it, as front to back).
		final double side;
		// How much depth counts in keeping apart (1 as distance across, more counts it more, 0 kept apart across the
		// water whatever their depths).
		final double depthWeight;
		// Its circle's size (share of the spot's radius) and path (0 circle, 1 figure 8, 2 Lissajous), the pull along
		// it, each fish's own size spread, its wander and how fast its steering eases; a ring above 0 circles alone
		// that share of the spot's radius out instead. Now and then (seconds apart on average, 0 never) the kind's
		// fish at a spot all take another path for a while (seconds).
		final double shape;
		final int path;
		final int altPath;
		final double altEvery;
		final double altFor;
		final double orbit;
		final double circleSpread;
		final double wander;
		final double steer;
		final double ring;
		// Speeds (local units per client tick), swell share, turn rate (radians per client tick) and tightest turn
		// (body lengths across).
		final double speed;
		final double slowest;
		final double swell;
		final double turn;
		final double arc;
		// Now and then (seconds apart on average, 0 never) a dash at so many times its cruise for about so long
		// (seconds).
		final double dashEvery;
		final double dash;
		final double dashFor;
		// How much of the way to a slower speed it eases a client tick (0: as to a faster one).
		final double slowEase;
		// Lean into turns, tail bend into turns (share), wag swing (degrees), beats a second at its slowest and
		// fastest, the speed it wags fastest at, and poses a beat.
		final double lean;
		// Its lean in steps of at least this many degrees (its kind's model steps the finest).
		final double leanStep;
		final double bend;
		// How far its head bends into the sharpest turn (degrees), less for gentler ones.
		final double headBend;
		final double wag;
		final double beats;
		final double fastBeats;
		final double wagTop;
		// Each fish's wag up to this share faster or slower than its kind's.
		final double wagSpread;
		final int poses;
		// Its body rippling in a wave instead of its tail bending (sizes at the tail, share of its length; 0 none),
		// waves along the body, and its share of that at the head; in poses a beat.
		final double wave;
		final double waveCount;
		final double waveHead;
		// Its body's thickness side to side (percent; 0 leaves the kind's own) and least lightness (0 to 127, 0 none;
		// below 0 its look's own), the same model wherever it swims.
		final double thickness;
		final double lightest;
		// Where its tail bend starts (percent of its length from the head; 0 leaves the kind's own).
		final double wagFrom;
		// Whether it's lit as NPCs are, mostly from above, rather than as items.
		final boolean npcLight;
		// With 117 HD: depth spread and drift below the surface, and extra depth (local units); or at its kind's sink
		// all the same, as without (a shark's fin out of the water), diving under that way now and then (seconds
		// apart on average, 0 never) for a while (seconds on average).
		final double depthSpread;
		// Its depths in layers this many of its heights apart (0 any depth).
		final double layer;
		final double drift;
		final double depth;
		final boolean surface;
		final double dives;
		final double diveTime;

		private Tune(Map<String, Double> values)
		{
			flock = values.getOrDefault("flock", 1.0) != 0;
			laneBend = values.getOrDefault("lanebend", 0.0) != 0;
			lakeBend = values.getOrDefault("lakebend", 0.0) != 0;
			riverBend = values.getOrDefault("riverbend", 0.0) != 0;
			lakeTurn = Math.toRadians(values.getOrDefault("laketurn", 0.0));
			inlandHead = values.getOrDefault("inlandhead", 0.0);
			bedDeepest = values.getOrDefault("beddeepest", 0.0);
			inlandBeats = values.getOrDefault("inlandbeats", 0.0);
			inlandWag = values.getOrDefault("inlandwag", 0.0);
			count = values.getOrDefault("count", 0.0);
			countSpread = Math.max(0, Math.min(1, values.getOrDefault("countspread", 0.0)));
			separate = values.getOrDefault("separate", 0.0);
			align = values.getOrDefault("align", 0.0);
			cohere = values.getOrDefault("cohere", 0.0);
			seek = values.getOrDefault("seek", 0.0);
			space = values.getOrDefault("space", 0.0);
			view = values.getOrDefault("view", 0.0);
			radius = Math.max(1, values.getOrDefault("radius", 1.0));
			schools = values.getOrDefault("schools", 0.0) != 0;
			room = values.getOrDefault("room", 0.0);
			through = values.getOrDefault("through", 0.0) != 0;
			side = Math.max(0.1, Math.min(1, values.getOrDefault("side", 1.0)));
			depthWeight = Math.max(0, Math.min(5, values.getOrDefault("depthweight", 1.0)));
			shape = values.getOrDefault("shape", 0.0);
			path = (int) Math.max(0, Math.min(2, Math.round(values.getOrDefault("path", 0.0))));
			altPath = (int) Math.max(0, Math.min(2, Math.round(values.getOrDefault("altpath", 0.0))));
			altEvery = values.getOrDefault("altevery", 0.0);
			altFor = values.getOrDefault("altfor", 0.0);
			orbit = values.getOrDefault("orbit", 0.0);
			circleSpread = values.getOrDefault("circlespread", 0.0);
			wander = values.getOrDefault("wander", 0.0);
			steer = values.getOrDefault("steer", 0.0);
			ring = values.getOrDefault("ring", 0.0);
			speed = values.getOrDefault("speed", 0.0);
			slowest = values.getOrDefault("slowest", 0.0);
			swell = values.getOrDefault("swell", 0.0);
			turn = Math.toRadians(values.getOrDefault("turn", 0.0));
			arc = Math.max(0.1, values.getOrDefault("arc", 1.0));
			dashEvery = values.getOrDefault("dashevery", 0.0);
			dash = values.getOrDefault("dash", 1.0);
			dashFor = values.getOrDefault("dashfor", 0.0);
			slowEase = Math.max(0, Math.min(1, values.getOrDefault("slowease", 0.0)));
			lean = values.getOrDefault("lean", 0.0);
			leanStep = values.getOrDefault("leanstep", 10.0);
			bend = values.getOrDefault("bend", 0.0);
			headBend = values.getOrDefault("headbend", 0.0);
			wag = values.getOrDefault("wag", 0.0);
			beats = values.getOrDefault("beats", 0.0);
			fastBeats = values.getOrDefault("fastbeats", 0.0);
			wagTop = values.getOrDefault("wagtop", 0.0);
			wagSpread = Math.max(0, Math.min(0.9, values.getOrDefault("wagspread", 0.0)));
			poses = (int) Math.max(1, Math.min(16, Math.round(values.getOrDefault("poses", 1.0))));
			wave = values.getOrDefault("wave", 0.0);
			waveCount = values.getOrDefault("wavecount", 1.0);
			waveHead = values.getOrDefault("wavehead", 0.0);
			thickness = values.getOrDefault("thickness", 0.0);
			wagFrom = values.getOrDefault("wagfrom", 0.0);
			lightest = values.getOrDefault("lightest", -1.0);
			npcLight = values.getOrDefault("npclight", 0.0) != 0;
			depthSpread = values.getOrDefault("depthspread", 0.0);
			layer = values.getOrDefault("layer", 0.0);
			drift = values.getOrDefault("drift", 0.0);
			depth = values.getOrDefault("depth", 0.0);
			surface = values.getOrDefault("surface", 0.0) != 0;
			dives = values.getOrDefault("dives", 0.0);
			diveTime = values.getOrDefault("divetime", 0.0);
		}

		/**
		 * Its model frame for a wag phase (radians) and pace (0 to 1), its head bent so far (degrees): a wave pose if
		 * its body ripples, else its tail's step.
		 */
		int frame(double wag, double pace, double headBend)
		{
			int tail;
			if (wave > 0)
			{
				tail = FishModels.WAVE_FRAME + (int) (wag / (2 * Math.PI) * poses) % poses;
			}
			else
			{
				double pose = (Math.floor(wag / (2 * Math.PI) * poses) + 0.5) * 2 * Math.PI / poses;
				tail = (int) Math.max(-FishModels.TAIL_MOST, Math.min(FishModels.TAIL_MOST,
					Math.round(this.wag * pace * Math.sin(pose) / FishModels.TAIL_STEP))) & 15;
			}
			return tail | FishModels.headFrame(headBend);
		}

		/**
		 * Its bank step for a lean (degrees), in whole lean steps.
		 */
		int bank(int item, double lean)
		{
			double step = FishModels.pitchStep(item);
			int every = Math.max(1, (int) Math.round(leanStep / step));
			return (int) Math.round(lean / (step * every)) * every;
		}
	}

	// The sea's values, for every kind.
	private static final Map<String, Double> SEA = values(
		"flock", 1, "lanebend", 0, "lakebend", 0, "laketurn", 0, "riverbend", 0, "inlandhead", 0, "beddeepest", 300,
		"inlandbeats", 0, "inlandwag", 0, "countspread", 0.1, "separate", 1, "align", 0.75, "cohere", 0.6, "seek", 7,
		"space", 1.2, "view", 3, "radius", 200, "schools", 1, "room", 0, "through", 0, "side", 1, "depthweight", 1,
		"shape", 0.7, "path", 0, "altpath", 0, "altevery", 0, "altfor", 0, "orbit", 1, "circlespread", 0.4,
		"wander", 0.5, "steer", 0.06, "ring", 0, "speed", 3.5, "slowest", 3.5, "swell", 0.7, "turn", 2, "arc", 1.5,
		"dashevery", 0, "dash", 1, "dashfor", 0, "slowease", 0, "lean", 85, "leanstep", 10, "bend", 0, "headbend", 25,
		"wag", 25, "beats", 1.4, "fastbeats", 4, "wagtop", 8, "wagspread", 0.15, "poses", 8, "wave", 0, "wavecount", 1,
		"wavehead", 0.15, "thickness", 0, "lightest", -1, "wagfrom", 0, "npclight", 0, "depthspread", 40, "layer", 0,
		"drift", 15, "depth", 0, "surface", 0, "dives", 0, "divetime", 0);
	// Each kind's own values over the sea's, by item (shrimps and anchovies are the shore's single-fish models).
	private static final Map<Integer, Map<String, Double>> OWN = Map.ofEntries(
		Map.entry(FishModels.SHORE_SHRIMP, values(
			"count", 60, "depth", 80, "shape", 0.3, "circlespread", 0.25, "space", 0.6, "orbit", 2, "wander", 0.3,
			"speed", 2.5, "slowest", 2.5, "beats", 1, "wag", 0, "bend", 0, "lean", 0, "headbend", 0)),
		Map.entry(FishModels.SHORE_ANCHOVIES, values(
			"count", 8, "depth", 80, "shape", 0.3, "circlespread", 0.25, "speed", 2.5, "slowest", 2.5, "beats", 1,
			"wag", 0, "bend", 0, "lean", 0, "headbend", 0)),
		Map.entry(ItemID.RAW_SARDINE, values(
			"lakebend", 1, "count", 22)),
		Map.entry(ItemID.RAW_HERRING, values(
			"lakebend", 1, "count", 22, "depth", 20)),
		Map.entry(ItemID.RAW_MACKEREL, values(
			"lakebend", 1, "count", 20)),
		Map.entry(ItemID.RAW_COD, values(
			"lakebend", 1, "count", 20, "depth", 40)),
		Map.entry(ItemID.RAW_BASS, values(
			"lakebend", 1, "count", 20, "depth", 80, "altpath", 1, "altevery", 60, "altfor", 15)),
		Map.entry(ItemID.RAW_SHARK, values(
			"lakebend", 1, "laketurn", 1.6, "count", 3, "speed", 1.925, "slowest", 1.925, "beats", 0.77, "wag", 22,
			"ring", 1.21, "room", 2.5, "space", 1.75, "side", 0.5, "swell", 0.3, "schools", 0, "through", 1,
			"surface", 1, "dives", 25, "divetime", 6, "depthspread", 0, "drift", 0)),
		Map.entry(ItemID.RAW_LOBSTER, values(
			"count", 11, "speed", 1.4, "slowest", 1.4, "beats", 0.56, "lean", 531, "space", 3, "schools", 0,
			"depth", 120, "depthspread", 80, "path", 1, "headbend", 0, "lightest", 7)),
		Map.entry(ItemID.RAW_TUNA, values(
			"lakebend", 1, "count", 33, "lightest", 0, "npclight", 1)),
		Map.entry(ItemID.RAW_SWORDFISH, values(
			"lakebend", 1, "laketurn", 1.6, "count", 6, "wag", 12, "wave", 0.04, "thickness", 70, "ring", 1.1,
			"room", 2.5, "schools", 0, "through", 1, "depthweight", 3, "depthspread", 120, "dashevery", 6, "dash", 3,
			"dashfor", 1, "slowease", 0.008)),
		Map.entry(ItemID.TBWT_RAW_KARAMBWAN, values(
			"flock", 0)),
		Map.entry(ItemID.RAW_ANGLERFISH, values(
			"lakebend", 1, "count", 17, "flock", 0, "lanebend", 1, "shape", 1, "radius", 420, "space", 2, "cohere", 0,
			"depthweight", 0, "depthspread", 220, "lean", 340, "leanstep", 5, "layer", 1)),
		Map.entry(ItemID.RAW_MONKFISH, values(
			"lakebend", 1, "count", 66, "flock", 0, "lanebend", 1, "lean", 150, "leanstep", 5, "depth", 9)),
		Map.entry(ItemID.RAW_TROUT, values(
			"lakebend", 1, "inlandbeats", 1.6, "inlandwag", 0.7, "riverbend", 1)),
		Map.entry(ItemID.RAW_SALMON, values(
			"lakebend", 1, "inlandbeats", 1.6, "inlandwag", 0.7, "riverbend", 1, "wagfrom", 40)),
		Map.entry(ItemID.RAW_PIKE, values(
			"lakebend", 1, "riverbend", 1)),
		Map.entry(ItemID.HUNTING_RAW_FISH_SPECIAL, values(
			"lakebend", 1, "riverbend", 1)),
		Map.entry(ItemID.BRUT_SPAWNING_TROUT, values(
			"lakebend", 1, "inlandbeats", 1.6, "inlandwag", 0.7, "leanstep", 20, "riverbend", 1)),
		Map.entry(ItemID.BRUT_SPAWNING_SALMON, values(
			"lakebend", 1, "inlandbeats", 1.6, "inlandwag", 0.7, "leanstep", 20, "riverbend", 1, "wagfrom", 40)),
		Map.entry(ItemID.BRUT_STURGEON, values(
			"lakebend", 1, "inlandhead", 25, "wave", 0.02, "poses", 6, "leanstep", 20, "riverbend", 1)),
		Map.entry(ItemID.TBWT_RAW_KARAMBWANJI, values(
			"lakebend", 1, "lean", 0, "inlandbeats", 2, "inlandwag", 0.7, "wagfrom", 45)),
		Map.entry(ItemID.RAW_MARLIN, values(
			"wave", 0.04, "leanstep", 5)));
	private static final Tune SEA_TUNE = new Tune(SEA);
	private static final Map<Integer, Tune> TUNES = new HashMap<>();

	static
	{
		OWN.forEach((item, own) ->
		{
			Map<String, Double> values = new HashMap<>(SEA);
			values.putAll(own);
			TUNES.put(item, new Tune(values));
		});
	}

	private SeaTuning()
	{
	}

	/**
	 * Gives the model maker each kind's body wave, thickness, least lightness, lighting and tail joint.
	 */
	static void apply()
	{
		Map<Integer, double[]> waves = new HashMap<>();
		TUNES.forEach((item, tune) ->
		{
			if (tune.wave > 0)
			{
				waves.put(item, new double[]{tune.wave, tune.waveCount, tune.waveHead, tune.poses});
			}
			if (tune.thickness > 0)
			{
				FishModels.setThickness(item, (int) Math.round(tune.thickness));
			}
			if (tune.wagFrom > 0)
			{
				FishModels.setWagFrom(item, (int) Math.round(tune.wagFrom));
			}
			FishModels.setLightest(item, (int) Math.max(-1, Math.min(127, Math.round(tune.lightest))));
			FishModels.setNpcLit(item, tune.npcLight);
		});
		FishModels.setWaves(waves);
	}

	/**
	 * A kind's values; the sea's for a kind with none of its own.
	 */
	static Tune tune(int item)
	{
		return TUNES.getOrDefault(item, SEA_TUNE);
	}

	/**
	 * The sea's values.
	 */
	static Tune sea()
	{
		return SEA_TUNE;
	}

	/**
	 * Values from names and numbers in turn.
	 */
	private static Map<String, Double> values(Object... pairs)
	{
		Map<String, Double> values = new HashMap<>();
		for (int i = 0; i < pairs.length; i += 2)
		{
			values.put((String) pairs[i], ((Number) pairs[i + 1]).doubleValue());
		}
		return values;
	}
}
