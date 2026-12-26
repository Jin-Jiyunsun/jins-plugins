package com.dynamicweather;

// The waves sand gathers into, rolling with the wind. Each is a row of separate stretches across the wind, and the gaps
// between waves are very uneven. Places along the wind are counted in average gaps, and places across it in tiles.
class SandWaves
{
	// How uneven the gaps are, from 0 to 1. At 1 the closest waves are a fifth of the average apart and the furthest
	// about three times it.
	static final float SPREAD = 0.75f;
	// How far fronts curve, as a share of the average gap. Waves near each other curve much alike, so they never cross.
	static final float CURVE = 0.35f;
	// How much each wave wanders on its own on top, as a share of the gaps beside it, and over how many tiles both go.
	static final float BEND = 0.45f;
	static final float BEND_LENGTH = 9;
	// Over how many average gaps the curves change into others.
	private static final int CURVE_GAPS = 4;
	// About how many tiles long each stretch is, and the share of them left out.
	static final float STRETCH = 9;
	static final float BREAK = 0.25f;
	// Each stretch tapers off to a point over this share of it at both ends, where it's this thin next to its middle.
	private static final float TAPER = 0.4f;
	private static final float POINT = 0.3f;
	// Gaps are shared out within groups of this many waves, so a wave's place can be found without the ones before it.
	private static final int GROUP = 4;
	private static final float CLOSEST = 0.15f;

	// Only the debug plugin changes these.
	float spread = SPREAD;
	float curve = CURVE;
	float bend = BEND;
	float bendLength = BEND_LENGTH;
	float stretch = STRETCH;
	float missing = BREAK;

	// The waves near the player, in order: which each one is, where it is, how far it can wander, and the length and
	// start of its stretches.
	private int count;
	private int firstWave;
	private float[] places = new float[0];
	// Which curves each is between, and how far from the first to the second.
	private int[] curves = new int[0];
	private float[] blends = new float[0];
	private float[] wander = new float[0];
	private float[] stretches = new float[0];
	private float[] starts = new float[0];
	private final float[] gaps = new float[GROUP];
	// How far ahead of its place each wave is at the steps along its front near the player, wave by wave, as every speck
	// asks for a few of them. None are kept when there are no steps.
	private float[] offsets = new float[0];
	private int firstStep;
	private int steps;

	// Sand that falls behind a wave moves this many times as fast towards the next when it starts to shrink, and when it's
	// gone. Shown all the way, it would shoot backwards.
	private static final float SHRINKS = 1.5f;
	private static final float VANISHES = 3.5f;

	// How much of a wave there is where the last sand was moved to, and how near its crest that is, from 0 to 1. Shown is
	// its size, down to 0 while it slips from one wave to another.
	float whole;
	float crest;
	float shown;

	// Works out the waves within this far of a place, given how many have rolled past.
	void ready(float around, float reach, int rolled)
	{
		int first = Math.floorDiv((int) Math.floor(around - reach) - rolled, GROUP) - 1;
		int last = Math.floorDiv((int) Math.floor(around + reach) - rolled, GROUP) + 1;
		count = (last - first + 1) * GROUP;
		steps = 0;
		firstWave = first * GROUP;
		if (places.length < count)
		{
			places = new float[count];
			curves = new int[count];
			blends = new float[count];
			wander = new float[count];
			stretches = new float[count];
			starts = new float[count];
		}
		float before = 1;
		for (int i = 0; i < count; i++)
		{
			int wave = firstWave + i;
			if (i % GROUP == 0)
			{
				shareGaps(wave);
				places[i] = wave + rolled;
			}
			else
			{
				places[i] = places[i - 1] + gaps[i % GROUP - 1];
			}
			float still = (places[i] - rolled) / CURVE_GAPS;
			curves[i] = (int) Math.floor(still);
			blends[i] = Quick.ease(still - curves[i]);
			float after = gaps[i % GROUP];
			wander[i] = bend * Math.min(before, after);
			before = after;
			stretches[i] = stretch * (0.5f + Quick.random(wave, 1));
			starts[i] = Quick.random(wave, 2);
		}
	}

	private void shareGaps(int firstInGroup)
	{
		float sum = 0;
		for (int i = 0; i < GROUP; i++)
		{
			float r = Quick.random(firstInGroup + i, 3);
			gaps[i] = CLOSEST + 2.5f * r * r * r;
			sum += gaps[i];
		}
		for (int i = 0; i < GROUP; i++)
		{
			gaps[i] = 1 + spread * (gaps[i] * GROUP / sum - 1);
		}
	}

	// How far ahead sand at a place is moved towards the nearer crest. The looseness is how thick waves are, from 0 for a
	// line to 1 for no waves at all.
	float move(float along, float across, float looseness)
	{
		// Two waves before the group it's in is always behind, however they curve.
		int i = Math.max(0, Math.min(count - 2, (int) Math.floor((along - places[0]) / GROUP) * GROUP - 2));
		// Waves that are behind even at their furthest ahead needn't be looked at closely.
		while (i < count - 2 && places[i + 1] + (curve + wander[i + 1]) / 2 <= along)
		{
			i++;
		}
		float behind = placeAt(i, across);
		float next = placeAt(i + 1, across);
		while (next <= along && i < count - 2)
		{
			i++;
			behind = next;
			next = placeAt(i + 1, across);
		}
		float gap = next - behind;
		float place = (along - behind) / gap;
		if (place >= 0.5f)
		{
			place -= 1;
			i++;
		}
		whole = wholeAt(i, across);
		// Waves with more sand to gather, after a wide gap, are only a little thicker than the others.
		float thin = 1 - (1 - looseness) * (1 - POINT) * (1 - whole);
		float loose = Math.min(1, looseness * thin / (float) Math.sqrt(Math.max(1, gap)));
		float gathered = gather(place, 1 - loose);
		// How fast it moves here, next to the wave's own sand far from its crest.
		float sin = Quick.sin(Quick.PI * gathered);
		float speed = loose * (1 - sin * sin) + sin * sin / loose;
		shown = 1 - Quick.ease((speed - SHRINKS) / (VANISHES - SHRINKS));
		crest = 1 - 4 * gathered * gathered;
		return (gathered - place) * gap;
	}

	// How loose waves are when four fifths of the sand in one is within this thickness, in average gaps.
	static float looseness(float thickness)
	{
		return Math.min(1, thickness / 2 * Quick.PI / 3.08f);
	}

	// Where a wave's crest is at a place along its front.
	float placeAt(int i, float across)
	{
		float x = across / bendLength;
		int step = (int) Math.floor(x);
		float from = offset(i, step);
		return places[i] + from + (offset(i, step + 1) - from) * Quick.ease(x - step);
	}

	// Works out how the waves bend within this far of a place along their fronts, both in tiles.
	void bend(float around, float reach)
	{
		firstStep = (int) Math.floor((around - reach) / bendLength);
		int count = (int) Math.floor((around + reach) / bendLength) + 2 - firstStep;
		steps = 0;
		if (offsets.length < this.count * count)
		{
			offsets = new float[this.count * count];
		}
		for (int i = 0; i < this.count; i++)
		{
			for (int step = 0; step < count; step++)
			{
				offsets[i * count + step] = offset(i, firstStep + step);
			}
		}
		steps = count;
	}

	// How far ahead of its place a wave is at one of the steps along its front.
	private float offset(int i, int step)
	{
		int known = step - firstStep;
		if (known >= 0 && known < steps)
		{
			return offsets[i * steps + known];
		}
		float first = Quick.random(curves[i] - 5000, step);
		float second = Quick.random(curves[i] - 4999, step);
		return curve * (first + (second - first) * blends[i] - 0.5f) + wander[i] * (Quick.random(firstWave + i, step + 1000) - 0.5f);
	}

	// How whole a wave is at a place along its front, from 0 in between its stretches to 1 in the middle of a strong one.
	float wholeAt(int i, float across)
	{
		float x = across / stretches[i] + starts[i];
		int which = (int) Math.floor(x);
		float strength = Quick.random(firstWave + i, which - 1000);
		if (strength < missing)
		{
			return 0;
		}
		float in = x - which;
		return (0.75f + 0.25f * strength) * Quick.ease(Math.min(in, 1 - in) / TAPER);
	}

	int count()
	{
		return count;
	}

	// Moves a place in a wave, from halfway to the crest behind to halfway to the next, nearer to the crest. The ends
	// stay put and everything between moves smoothly, so sand slipping from one wave to the next never jumps.
	static float gather(float place, float tightness)
	{
		// The angle whose tangent is the place's, made smaller.
		float up = (1 - tightness) * Quick.sin(Quick.PI * place);
		float across = Quick.sin(Quick.PI * (place + 0.5f));
		float size = Math.abs(up);
		if (size <= across)
		{
			return angle(up / across);
		}
		float left = 0.5f - angle(across / size);
		return up < 0 ? -left : left;
	}

	// The angle with a tangent from -1 to 1, as a share of half a turn.
	private static float angle(float tangent)
	{
		return tangent * (0.25f + 0.0869f * (1 - Math.abs(tangent)));
	}
}
