package com.dynamicweather;

import static com.dynamicweather.WeatherType.*;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;

// Decides the weather from nothing but the time and the place, so every player sees the same without a server.
// Each region's time is cut into equal stretches with one spell of weather in each, at a random point near the start.
class WeatherClock
{
	private static final long MINUTE = 60_000;
	private static final long DAY = 24 * 60 * MINUTE;
	// How much longer than its shortest a spell can be.
	private static final long SPREAD = 20 * MINUTE;
	// Stronger spells last longer, and storms hold their peak for at least half an hour. There's weather about a quarter
	// of the time, with 34 minutes to almost 3 hours in between.
	private static final Rhythm USUAL = new Rhythm(144, 40, new int[]{20, 45, 25, 10}, new int[]{15, 20, 30, 50});
	// In the desert it comes more often, but most of it is just a dusty wind.
	private static final Rhythm DESERT = new Rhythm(90, 15, new int[]{85, 11, 4}, new int[]{10, 15, 50});
	// For islands: a spell about every 2 and a half hours, mostly light, or one about every 6 hours.
	static final Rhythm OFTEN = new Rhythm(144, 40, new int[]{70, 30}, new int[]{20, 50});
	static final Rhythm SOMETIMES = new Rhythm(360, 240, new int[]{100}, new int[]{45});
	// What a spell of each strength builds up through; it eases off the same way back.
	static final WeatherType[][] JUST_BLIZZARD = {{BLIZZARD}};
	static final WeatherType[][] SNOW_OR_BLIZZARD = {{SNOW}, {SNOW, BLIZZARD}};
	private static final WeatherType[][] RAIN_STEPS = {
		{DRIZZLE}, {DRIZZLE, RAIN}, {DRIZZLE, RAIN, DOWNPOUR}, {DRIZZLE, RAIN, STORM},
	};
	private static final WeatherType[][] SNOW_STEPS = {
		{LIGHT_SNOW}, {LIGHT_SNOW, SNOW}, {LIGHT_SNOW, SNOW, HEAVY_SNOW}, {LIGHT_SNOW, SNOW, BLIZZARD},
	};
	// In winter it's light snow between spells, which come at the same times, except for a clear one in each stretch.
	private static final WeatherType[][] WINTER_STEPS = {
		{LIGHT_SNOW}, {SNOW}, {SNOW, HEAVY_SNOW}, {SNOW, BLIZZARD}, {CLEAR},
	};
	private static final int CLEAR_SPELL = WINTER_STEPS.length - 1;
	// Clear spells start this far into the stretch, or a while after a long spell, and end before the next stretch.
	private static final long CLEAR_START = 70 * MINUTE;
	private static final long LATEST_CLEAR_START = 20 * MINUTE;
	private static final long CLEAR_WAIT = 10 * MINUTE;
	private static final long SHORTEST_CLEAR = 30 * MINUTE;
	private static final long LONGEST_CLEAR = 50 * MINUTE;
	private static final WeatherType[][] SAND_STEPS = {
		{DUSTY_WIND}, {DUSTY_WIND, SANDSTORM}, {DUSTY_WIND, SANDSTORM, HEAVY_SANDSTORM},
	};
	static final WeatherType[][] ASH_OR_STORM = {{ASHFALL}, {ASHFALL, ASH_STORM}};
	// Away from the lava it only storms on stormy days.
	private static final WeatherType[][] ASH_STEPS = {
		{LIGHT_ASH}, {LIGHT_ASH, ASHFALL}, {LIGHT_ASH, ASHFALL}, {LIGHT_ASH, ASHFALL},
	};
	// One day in this many is stormy in each region: storms come and go all day, with lighter weather in between.
	private static final int STORMY_DAYS = 30;
	static final int STORMY_DAY = -1;
	private static final WeatherType[] STORMY_RAIN = {DRIZZLE, RAIN, DOWNPOUR, STORM};
	private static final WeatherType[] STORMY_SNOW = {LIGHT_SNOW, SNOW, HEAVY_SNOW, BLIZZARD};
	private static final WeatherType[] STORMY_SAND = {DUSTY_WIND, SANDSTORM, SANDSTORM, HEAVY_SANDSTORM};
	private static final WeatherType[] STORMY_ASH = {LIGHT_ASH, ASHFALL, ASHFALL, ASH_STORM};
	// The longest a change from one step to the next takes.
	private static final long LONGEST_CHANGE = MINUTE;
	// The longest a step on the way to the peak is held; the peak gets the rest of the spell.
	private static final long LONGEST_STEP = 3 * MINUTE;

	// How often spells come, and how strong they get.
	static class Rhythm
	{
		// How long each stretch of time is, and the latest a spell starts in it. Whole stretches make up a day.
		private final long stretch;
		private final long latestStart;
		// Percent of spells that reach each strength, from the lightest.
		private final int[] chances;
		// The shortest a spell of each strength is, in minutes.
		private final int[] shortest;

		private Rhythm(int stretch, int latestStart, int[] chances, int[] shortest)
		{
			this.stretch = stretch * MINUTE;
			this.latestStart = latestStart * MINUTE;
			this.chances = chances;
			this.shortest = shortest;
		}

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

		// From the lightest to its peak.
		WeatherType[] steps(Place place)
		{
			if (strength == STORMY_DAY)
			{
				return place.isDesert() ? STORMY_SAND : place.isAshy() ? STORMY_ASH : place.cold ? STORMY_SNOW : STORMY_RAIN;
			}
			return (place.island != null ? place.island.steps : place.isDesert() ? SAND_STEPS
				: place.isAshy() ? ASH_STEPS : place.winter ? WINTER_STEPS : place.cold ? SNOW_STEPS : RAIN_STEPS)[strength];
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

	// The spell going on in a place, or else its next one. A region's cold parts share its timing, in winter too.
	static Spell spell(Place place, long time)
	{
		long length = Rhythm.of(place).stretch;
		long perDay = DAY / length;
		// They don't all start their stretches together.
		long shift = Math.floorMod(random(seed(place)), length);
		long stretch = Math.floorDiv(time + shift, length);
		while (true)
		{
			long day = Math.floorDiv(stretch, perDay);
			Spell spell;
			if (isStormy(place, day))
			{
				spell = stormyDay(place, day * perDay * length - shift);
				stretch = (day + 1) * perDay;
			}
			else
			{
				spell = spell(place, stretch, shift);
				if (time >= spell.end && place.winter)
				{
					spell = clearSpell(place, stretch, shift, spell.end);
				}
				stretch++;
			}
			if (time < spell.end)
			{
				return spell;
			}
		}
	}

	private static boolean isStormy(Place place, long day)
	{
		return place.island == null && Math.floorMod(random(seed(place) + random(~day)), STORMY_DAYS) == 0;
	}

	// The spell that lasts all of a stormy day, given when the day starts.
	private static Spell stormyDay(Place place, long from)
	{
		return new Spell(from + Math.floorMod(random(seed(place) ^ from), 60 * MINUTE), from + DAY, STORMY_DAY);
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
		long extra = Math.floorMod(seed, SPREAD);
		seed = random(seed);
		int roll = (int) Math.floorMod(seed, 100);
		int strength = 0;
		while (roll >= rhythm.chances[strength])
		{
			roll -= rhythm.chances[strength];
			strength++;
		}
		return new Spell(start, start + rhythm.shortest[strength] * MINUTE + extra, strength);
	}

	private static Spell clearSpell(Place place, long stretch, long shift, long after)
	{
		long seed = random(random(seed(place) ^ random(stretch)) + CLEAR_SPELL);
		long from = stretch * Rhythm.of(place).stretch - shift;
		long start = Math.max(from + CLEAR_START + Math.floorMod(seed, LATEST_CLEAR_START), after + CLEAR_WAIT);
		long end = start + SHORTEST_CLEAR + Math.floorMod(random(seed), LONGEST_CLEAR - SHORTEST_CLEAR);
		return new Spell(start, Math.min(end, from + Rhythm.of(place).stretch), CLEAR_SPELL);
	}

	// The changes a spell goes through in a place, in order: up through the steps, back down and back to the usual.
	static List<Change> changes(Place place, Spell spell)
	{
		List<Change> changes = new ArrayList<>();
		WeatherType[] steps = spell.steps(place);
		if (spell.strength == STORMY_DAY)
		{
			return stormyChanges(place, spell, steps);
		}
		if (steps.length == 0)
		{
			return changes;
		}
		// The peak is held at least twice as long as each of the rest.
		int held = steps.length * 2 - 1;
		int count = held + 1;
		long length = spell.end - spell.start;
		long change = Math.min(LONGEST_CHANGE, length / (count * 2));
		long hold = Math.min(LONGEST_STEP, (length - change * count) / (held + 1));
		long peak = length - change * count - hold * (held - 1);
		long t = spell.start;
		for (int i = 0; i < count; i++)
		{
			changes.add(new Change(i == held ? place.usual() : steps[Math.min(i, held - 1 - i)], t, t + change));
			t += change + (i == steps.length - 1 ? peak : hold);
		}
		return changes;
	}

	// Storms with lighter weather around them, over and over, for as long as another fits.
	private static List<Change> stormyChanges(Place place, Spell spell, WeatherType[] types)
	{
		List<Change> changes = new ArrayList<>();
		long seed = random(spell.start);
		long ending = spell.end - 15 * MINUTE;
		long t = step(changes, place, types[0], spell.start, minutes(seed, 10, 20));
		t = step(changes, place, types[1], t, minutes(seed = random(seed), 20, 40));
		while (true)
		{
			long building = minutes(seed = random(seed), 5, 15);
			long peak = minutes(seed = random(seed), 35, 90);
			long easing = minutes(seed = random(seed), 5, 15);
			long lull = minutes(seed = random(seed), 30, 90);
			if (t + building + peak + easing + lull > ending)
			{
				break;
			}
			t = step(changes, place, types[2], t, building);
			t = step(changes, place, types[3], t, peak);
			t = step(changes, place, types[2], t, easing);
			t = step(changes, place, types[1], t, lull);
		}
		step(changes, place, types[0], ending, 0);
		step(changes, place, place.usual(), spell.end - LONGEST_CHANGE, 0);
		return changes;
	}

	// Changes to a type, unless it's that already, and returns when it has lasted the given time.
	private static long step(List<Change> changes, Place place, WeatherType type, long start, long length)
	{
		if (type != (changes.isEmpty() ? place.usual() : changes.get(changes.size() - 1).to))
		{
			changes.add(new Change(type, start, start + LONGEST_CHANGE));
		}
		return start + length;
	}

	private static long minutes(long seed, int least, int most)
	{
		return least * MINUTE + Math.floorMod(seed, (most - least) * MINUTE);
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
