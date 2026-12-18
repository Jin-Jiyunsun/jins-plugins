package com.immersiveweather;

import static com.immersiveweather.WeatherType.*;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;

// Decides the weather from nothing but the time and the place, so every player sees the same without a server.
// Each region's time is cut into equal stretches with one spell of weather in each, at a random point near the start.
class WeatherClock
{
	private static final long MINUTE = 60_000;
	private static final long SHORTEST = 5 * MINUTE;
	private static final long LONGEST = 15 * MINUTE;
	// These leave 40 to 80 clear minutes between spells.
	private static final Rhythm USUAL = new Rhythm(70 * MINUTE, 15 * MINUTE, new int[]{20, 45, 25, 10});
	// And 12 to 38 in the desert, where most are just a dusty wind.
	private static final Rhythm DESERT = new Rhythm(35 * MINUTE, 8 * MINUTE, new int[]{85, 11, 4});
	// What a spell of each strength builds up through; it eases off the same way back.
	// For islands: a spell about every 70 minutes, mostly light, or one about every two hours.
	static final Rhythm OFTEN = new Rhythm(70 * MINUTE, 15 * MINUTE, new int[]{70, 30});
	static final Rhythm SOMETIMES = new Rhythm(120 * MINUTE, 60 * MINUTE, new int[]{100});
	static final WeatherType[][] JUST_BLIZZARD = {{BLIZZARD}};
	static final WeatherType[][] SNOW_OR_BLIZZARD = {{SNOW}, {SNOW, BLIZZARD}};
	private static final WeatherType[][] RAIN_STEPS = {
		{DRIZZLE}, {DRIZZLE, RAIN}, {DRIZZLE, RAIN, DOWNPOUR}, {DRIZZLE, RAIN, STORM},
	};
	private static final WeatherType[][] SNOW_STEPS = {
		{LIGHT_SNOW}, {LIGHT_SNOW, SNOW}, {LIGHT_SNOW, SNOW, HEAVY_SNOW}, {LIGHT_SNOW, SNOW, BLIZZARD},
	};
	private static final WeatherType[][] SAND_STEPS = {
		{DUSTY_WIND}, {DUSTY_WIND, SANDSTORM}, {DUSTY_WIND, SANDSTORM, HEAVY_SANDSTORM},
	};
	// The longest a change from one step to the next takes.
	private static final long LONGEST_CHANGE = MINUTE;

	// How often spells come, and how strong they get.
	@RequiredArgsConstructor
	static class Rhythm
	{
		// How long each stretch of time is, and the latest a spell starts in it.
		private final long stretch;
		private final long latestStart;
		// Percent of spells that reach each strength, from the lightest.
		private final int[] chances;

		private static Rhythm of(Place place)
		{
			return place.island != null ? place.island.rhythm : place.isDesert() ? DESERT : USUAL;
		}
	}

	// One spell of weather in a place.
	@RequiredArgsConstructor
	static class Spell
	{
		final long start;
		final long end;
		final int strength;

		WeatherType[] steps(Place place)
		{
			return (place.island != null ? place.island.steps : place.isDesert() ? SAND_STEPS : place.cold ? SNOW_STEPS : RAIN_STEPS)[strength];
		}

		WeatherType peak(Place place)
		{
			WeatherType[] steps = steps(place);
			return steps.length == 0 ? place.usual() : steps[steps.length - 1];
		}
	}

	// The weather turning into another type.
	@RequiredArgsConstructor
	static class Change
	{
		final WeatherType to;
		final long start;
		final long end;
	}

	// The weather at one moment: changing from one type to another, or settled on one.
	@RequiredArgsConstructor
	static class Moment
	{
		final WeatherType from;
		final WeatherType to;
		// How far the change is, from 0 to 1, and how many milliseconds are left of it.
		final float progress;
		final long left;

		private static Moment settled(WeatherType type)
		{
			return new Moment(type, type, 1, 0);
		}
	}

	// The spell going on in a place, or else its next one. A region's cold parts share its timing.
	static Spell spell(Place place, long time)
	{
		// They don't all start their stretches together.
		long length = Rhythm.of(place).stretch;
		long shift = Math.floorMod(random(seed(place)), length);
		long stretch = Math.floorDiv(time + shift, length);
		Spell spell = spell(place, stretch, shift);
		return time < spell.end ? spell : spell(place, stretch + 1, shift);
	}

	private static int seed(Place place)
	{
		return (place.island != null ? place.island.name() : place.region.name()).hashCode();
	}

	private static Spell spell(Place place, long stretch, long shift)
	{
		Rhythm rhythm = Rhythm.of(place);
		long seed = random(seed(place) ^ random(stretch));
		long start = stretch * rhythm.stretch - shift + Math.floorMod(seed, rhythm.latestStart);
		seed = random(seed);
		long length = SHORTEST + Math.floorMod(seed, LONGEST - SHORTEST);
		seed = random(seed);
		int roll = (int) Math.floorMod(seed, 100);
		int strength = 0;
		while (roll >= rhythm.chances[strength])
		{
			roll -= rhythm.chances[strength];
			strength++;
		}
		return new Spell(start, start + length, strength);
	}

	// The changes a spell goes through in a place, in order: up through the steps, back down and back to the usual.
	static List<Change> changes(Place place, Spell spell)
	{
		List<Change> changes = new ArrayList<>();
		WeatherType[] steps = spell.steps(place);
		if (steps.length == 0)
		{
			return changes;
		}
		// The peak is held twice as long as the rest.
		int held = steps.length * 2 - 1;
		int count = held + 1;
		long length = spell.end - spell.start;
		long change = Math.min(LONGEST_CHANGE, length / (count * 2));
		long hold = (length - change * count) / (held + 1);
		long t = spell.start;
		for (int i = 0; i < count; i++)
		{
			changes.add(new Change(i == held ? place.usual() : steps[Math.min(i, held - 1 - i)], t, t + change));
			t += change + (i == steps.length - 1 ? hold * 2 : hold);
		}
		return changes;
	}

	static Moment at(Place place, long time)
	{
		WeatherType from = place.usual();
		for (Change change : changes(place, spell(place, time)))
		{
			if (time < change.start)
			{
				break;
			}
			if (time < change.end)
			{
				return new Moment(from, change.to, (time - change.start) / (float) (change.end - change.start), change.end - time);
			}
			from = change.to;
		}
		return Moment.settled(from);
	}

	// Scrambles a number into an unrelated one, always the same way (SplitMix64).
	private static long random(long seed)
	{
		seed += 0x9E3779B97F4A7C15L;
		seed = (seed ^ seed >>> 30) * 0xBF58476D1CE4E5B9L;
		seed = (seed ^ seed >>> 27) * 0x94D049BB133111EBL;
		return seed ^ seed >>> 31;
	}

	// The clock can be run faster and moved ahead, which only the debug plugin does.
	private float speed = 1;
	private long realBase;
	private long base;

	long now()
	{
		// In doubles: until the clock is first moved this counts from 1970, and a float only changes every 2 minutes there.
		return base + (long) ((System.currentTimeMillis() - realBase) * (double) speed);
	}

	float speed()
	{
		return speed;
	}

	void setSpeed(float speed)
	{
		move(now());
		this.speed = speed;
	}

	void move(long time)
	{
		base = time;
		realBase = System.currentTimeMillis();
	}

	void reset()
	{
		speed = 1;
		base = 0;
		realBase = 0;
	}
}
