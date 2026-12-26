package com.dynamicweather;

import java.awt.Color;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.Client;
import net.runelite.client.util.ColorUtil;

// Tints RuneLite's sky colour, which the GPU plugin clears the screen to and fades its fog into. The Skybox plugin, if
// it's on, sets that colour every frame first; otherwise it keeps whatever was set last. So the colour found there is
// the base to tint, unless it's the one written here, and it's put back when the weather clears.
@Singleton
class SkyTint
{
	// How much of the sky the weather's colour takes at most.
	static final float MOST = 0.85f;
	// The fog depth at which the tint is strongest in rain and snow, and in sand, on 117 HD's scale that the weather
	// types use.
	static final float FULL_DEPTH = 30;
	static final float SAND_FULL_DEPTH = 60;
	// How long the tint takes to go from none to all, so it never jumps as the weather changes.
	private static final float FADE_SECONDS = 2;

	@Inject
	private Client client;

	// Only the debug plugin changes these.
	float most = MOST;
	float fullDepth = FULL_DEPTH;
	float sandFullDepth = SAND_FULL_DEPTH;

	private float strength;
	// Whether it changes all at once in the next frame.
	private boolean sudden;
	// How much of the tint is for snow rather than rain, for ash rather than those, and for sand rather than either.
	private float snowShare;
	private float ashShare;
	private float sandShare;
	private int base;
	// The colour last written, or -1 when the sky is the base again.
	private int written = -1;

	// Makes the next change happen at once, for when the player is suddenly somewhere else.
	void jump()
	{
		sudden = true;
	}

	// Called every frame, after the Skybox plugin, with the weather overhead. It clears when there's none, given as null.
	void update(Sky sky, Color rain, Color snow, Color ash, Color sand, float dt)
	{
		float step = sudden ? 1 : dt / FADE_SECONDS;
		sudden = false;
		float target = 0;
		if (sky != null)
		{
			float progress = sky.skyProgress();
			WeatherSettings weather = WeatherSettings.mix(sky.before(), sky.goal(), progress);
			float wet = weather.rain.drops + weather.snow.drops;
			float falling = wet + weather.ash.drops;
			float total = falling + weather.sand;
			// Clearing up, it fades away in the colour it had.
			if (total > 0)
			{
				// With no tint showing yet, it starts in the right colour.
				float shift = strength == 0 ? 1 : step;
				snowShare = towards(snowShare, wet == 0 ? 0 : weather.snow.drops / wet, shift);
				ashShare = towards(ashShare, falling == 0 ? 0 : weather.ash.drops / falling, shift);
				sandShare = towards(sandShare, weather.sand / total, shift);
			}
			// Between the strengths before and after, as deep fog would otherwise reach the strongest tint early on.
			float before = strength(sky.before());
			target = before + (strength(sky.goal()) - before) * progress;
		}
		strength = towards(strength, target, step);

		int now = client.getSkyboxColor();
		if (written == -1 || now != written)
		{
			// Someone else set it, or this is the first change: that's the base.
			base = now;
		}
		if (strength <= 0)
		{
			reset();
			return;
		}
		Color colour = ColorUtil.colorLerp(ColorUtil.colorLerp(ColorUtil.colorLerp(rain, snow, snowShare), ash, ashShare), sand, sandShare);
		int tinted = ColorUtil.colorLerp(new Color(base), colour, strength * most).getRGB() & 0xFFFFFF;
		// -1 is kept to mean nothing written, and no 24-bit colour is -1.
		client.setSkyboxColor(tinted);
		written = tinted;
	}

	private float strength(WeatherSettings weather)
	{
		return Math.min(1, Math.max(0, weather.fogDepth / (fullDepth + (sandFullDepth - fullDepth) * sandShare)));
	}

	private static float towards(float from, float to, float step)
	{
		return to > from ? Math.min(to, from + step) : Math.max(to, from - step);
	}

	// Puts the base back, unless someone else has set the colour since.
	void reset()
	{
		strength = 0;
		if (written != -1 && client.getSkyboxColor() == written)
		{
			client.setSkyboxColor(base);
		}
		written = -1;
	}
}
