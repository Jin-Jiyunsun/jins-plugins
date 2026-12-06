package com.livelyfishingspots;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.gameval.ItemID;

/**
 * How the fish flocking round the sea spots look and swim, from sea-tuning.txt: lines of "kind name value", where
 * kind "sea" sets every kind and a kind's own lines override it; "leap" lines set leaps. The debug plugin loads changed
 * copies while playing.
 */
@Slf4j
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

	// Kinds by their names in the file (shrimps and anchovies are the shore's single-fish models).
	private static final Map<String, Integer> KINDS = Map.ofEntries(Map.entry("shrimp", FishModels.SHORE_SHRIMP),
		Map.entry("anchovies", FishModels.SHORE_ANCHOVIES), Map.entry("sardine", ItemID.RAW_SARDINE),
		Map.entry("herring", ItemID.RAW_HERRING), Map.entry("mackerel", ItemID.RAW_MACKEREL),
		Map.entry("cod", ItemID.RAW_COD), Map.entry("bass", ItemID.RAW_BASS), Map.entry("shark", ItemID.RAW_SHARK),
		Map.entry("lobster", ItemID.RAW_LOBSTER), Map.entry("tuna", ItemID.RAW_TUNA),
		Map.entry("swordfish", ItemID.RAW_SWORDFISH), Map.entry("karambwan", ItemID.TBWT_RAW_KARAMBWAN),
		Map.entry("anglerfish", ItemID.RAW_ANGLERFISH), Map.entry("monkfish", ItemID.RAW_MONKFISH),
		Map.entry("trout", ItemID.RAW_TROUT), Map.entry("salmon", ItemID.RAW_SALMON),
		Map.entry("pike", ItemID.RAW_PIKE), Map.entry("rainbow", ItemID.HUNTING_RAW_FISH_SPECIAL),
		Map.entry("leapingtrout", ItemID.BRUT_SPAWNING_TROUT), Map.entry("leapingsalmon", ItemID.BRUT_SPAWNING_SALMON),
		Map.entry("sturgeon", ItemID.BRUT_STURGEON), Map.entry("karambwanji", ItemID.TBWT_RAW_KARAMBWANJI),
		Map.entry("marlin", ItemID.RAW_MARLIN));

	// The plugin's own sea-tuning.txt.
	static String shipped = "";
	// The share of each kind's count shown at flocking spots (hunters all).
	static double amount = 1;
	// Whether the last load changed any kind's wave, and which kinds' thickness or lightness it changed, so their
	// models must be made again.
	static boolean wavesChanged;
	static Set<Integer> reshaped = Set.of();
	// How many times it's loaded, so fish holding a kind's values know to look them up again.
	static int loads;
	private static Tune sea = new Tune(Map.of());
	private static Map<Integer, Tune> tunes = Map.of();

	private SeaTuning()
	{
	}

	/**
	 * Reads the plugin's own sea-tuning.txt and uses it.
	 */
	static void loadShipped()
	{
		try (InputStream in = SeaTuning.class.getResourceAsStream("sea-tuning.txt"))
		{
			shipped = in == null ? "" : new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
		catch (IOException e)
		{
			log.warn("Couldn't read sea-tuning.txt", e);
		}
		load(shipped);
	}

	/**
	 * Uses these texts' values, each over the ones before.
	 */
	static void load(String... texts)
	{
		Map<String, Double> wide = new HashMap<>();
		Map<String, Double> leaps = new HashMap<>();
		Map<Integer, Map<String, Double>> own = new HashMap<>();
		for (String text : texts)
		{
			for (String line : text.split("\n"))
			{
				String[] words = line.trim().split("\\s+");
				if (words.length != 3 || words[0].startsWith("#"))
				{
					continue;
				}
				double value;
				try
				{
					value = Double.parseDouble(words[2]);
				}
				catch (NumberFormatException e)
				{
					log.warn("Sea tuning: not a number in \"{}\"", line.trim());
					continue;
				}
				if ("sea".equals(words[0]))
				{
					wide.put(words[1], value);
				}
				else if ("leap".equals(words[0]))
				{
					leaps.put(words[1], value);
				}
				else if (KINDS.containsKey(words[0]))
				{
					own.computeIfAbsent(KINDS.get(words[0]), item -> new HashMap<>()).put(words[1], value);
				}
				else
				{
					log.warn("Sea tuning: no kind \"{}\"", words[0]);
				}
			}
		}
		amount = wide.getOrDefault("amount", 1.0);
		RiverSpotFish.setLeaps(leaps);
		sea = new Tune(wide);
		Map<Integer, Tune> made = new HashMap<>();
		for (int item : KINDS.values())
		{
			Map<String, Double> values = new HashMap<>(wide);
			values.putAll(own.getOrDefault(item, Map.of()));
			made.put(item, new Tune(values));
		}
		tunes = made;
		Map<Integer, double[]> waves = new HashMap<>();
		made.forEach((item, tune) ->
		{
			if (tune.wave > 0)
			{
				waves.put(item, new double[]{tune.wave, tune.waveCount, tune.waveHead, tune.poses});
			}
		});
		wavesChanged = FishModels.setWaves(waves);
		Set<Integer> changed = new HashSet<>();
		made.forEach((item, tune) ->
		{
			boolean thicker = tune.thickness > 0 && FishModels.setThickness(item, (int) Math.round(tune.thickness));
			boolean bent = tune.wagFrom > 0 && FishModels.setWagFrom(item, (int) Math.round(tune.wagFrom));
			boolean lighter = FishModels.setLightest(item,
				(int) Math.max(-1, Math.min(127, Math.round(tune.lightest))));
			boolean relit = FishModels.setNpcLit(item, tune.npcLight);
			if (thicker || bent || lighter || relit)
			{
				changed.add(item);
			}
		});
		reshaped = changed;
		loads++;
	}

	/**
	 * A kind's values; the sea-wide ones for a kind not in the file's list.
	 */
	static Tune tune(int item)
	{
		return tunes.getOrDefault(item, sea);
	}

	/**
	 * For the debug plugin: what the sea spots start from (flocking, amount and counts), to tell when they must
	 * start again.
	 */
	static String starts()
	{
		StringBuilder text = new StringBuilder(String.valueOf(amount));
		for (int item : KINDS.values())
		{
			text.append(' ').append(tune(item).flock).append(' ').append(tune(item).laneBend).append(' ')
				.append(tune(item).count);
		}
		return text.toString();
	}

	/**
	 * The sea-wide values.
	 */
	static Tune sea()
	{
		return sea;
	}
}
