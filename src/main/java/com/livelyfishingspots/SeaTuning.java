package com.livelyfishingspots;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.gameval.ItemID;

/**
 * How the fish flocking round the sea spots look and swim, from sea-tuning.txt: lines of "kind name value", where
 * kind "sea" sets every kind and a kind's own lines override it. The debug plugin loads changed copies while playing.
 */
@Slf4j
final class SeaTuning
{
	/**
	 * One kind's values.
	 */
	static final class Tune
	{
		// How many its spot has.
		final double count;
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
		// Its circle (share of the spot's radius), the pull along it, each fish's own size spread, its wander and how
		// fast its steering eases; a ring above 0 circles alone that share of the spot's radius out instead.
		final double shape;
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
		// Lean into turns, tail bend into turns (share), wag swing (degrees), beats a second at its slowest and
		// fastest, the speed it wags fastest at, and poses a beat.
		final double lean;
		final double bend;
		final double wag;
		final double beats;
		final double fastBeats;
		final double wagTop;
		final int poses;
		// With 117 HD: depth spread and drift below the surface, and extra depth (local units); or at its kind's sink
		// all the same, as without (a shark's fin out of the water), diving under that way now and then (seconds
		// apart on average, 0 never) for a while (seconds on average).
		final double depthSpread;
		final double drift;
		final double depth;
		final boolean surface;
		final double dives;
		final double diveTime;

		private Tune(Map<String, Double> values)
		{
			count = values.getOrDefault("count", 0.0);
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
			shape = values.getOrDefault("shape", 0.0);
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
			lean = values.getOrDefault("lean", 0.0);
			bend = values.getOrDefault("bend", 0.0);
			wag = values.getOrDefault("wag", 0.0);
			beats = values.getOrDefault("beats", 0.0);
			fastBeats = values.getOrDefault("fastbeats", 0.0);
			wagTop = values.getOrDefault("wagtop", 0.0);
			poses = (int) Math.max(1, Math.round(values.getOrDefault("poses", 1.0)));
			depthSpread = values.getOrDefault("depthspread", 0.0);
			drift = values.getOrDefault("drift", 0.0);
			depth = values.getOrDefault("depth", 0.0);
			surface = values.getOrDefault("surface", 0.0) != 0;
			dives = values.getOrDefault("dives", 0.0);
			diveTime = values.getOrDefault("divetime", 0.0);
		}
	}

	// Kinds by their names in the file.
	private static final Map<String, Integer> KINDS = Map.ofEntries(Map.entry("shrimp", ItemID.RAW_SHRIMP),
		Map.entry("anchovies", ItemID.RAW_ANCHOVIES), Map.entry("sardine", ItemID.RAW_SARDINE),
		Map.entry("herring", ItemID.RAW_HERRING), Map.entry("mackerel", ItemID.RAW_MACKEREL),
		Map.entry("cod", ItemID.RAW_COD), Map.entry("bass", ItemID.RAW_BASS), Map.entry("shark", ItemID.RAW_SHARK),
		Map.entry("lobster", ItemID.RAW_LOBSTER), Map.entry("tuna", ItemID.RAW_TUNA),
		Map.entry("swordfish", ItemID.RAW_SWORDFISH), Map.entry("karambwan", ItemID.TBWT_RAW_KARAMBWAN),
		Map.entry("anglerfish", ItemID.RAW_ANGLERFISH), Map.entry("monkfish", ItemID.RAW_MONKFISH));

	// The plugin's own sea-tuning.txt.
	static String shipped = "";
	// Whether sea spots' fish flock (else the old lanes), and the share of each kind's count shown (hunters all).
	static boolean flock = true;
	static double amount = 1;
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
		flock = wide.getOrDefault("flock", 1.0) != 0;
		amount = wide.getOrDefault("amount", 1.0);
		sea = new Tune(wide);
		Map<Integer, Tune> made = new HashMap<>();
		for (int item : KINDS.values())
		{
			Map<String, Double> values = new HashMap<>(wide);
			values.putAll(own.getOrDefault(item, Map.of()));
			made.put(item, new Tune(values));
		}
		tunes = made;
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
		StringBuilder text = new StringBuilder(flock + " " + amount);
		for (int item : KINDS.values())
		{
			text.append(' ').append(tune(item).count);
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
