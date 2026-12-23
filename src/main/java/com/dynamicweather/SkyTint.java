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
	static final Color RAIN = new Color(0x5A5D60);
	static final Color SNOW = new Color(0xE4E8ED);
	// How much of the sky the weather's colour takes at most.
	static final float MOST = 0.85f;
	// The fog depth at which the tint is strongest in rain and snow, and in sand, on 117 HD's scale that the weather
	// types use.
	static final float FULL_DEPTH = 30;
	static final float SAND_FULL_DEPTH = 60;
	// How long the tint takes to go from none to all, so it never jumps as the weather changes or on going indoors.
	private static final float FADE_SECONDS = 2;

	@Inject
	private Client client;

	// Only the debug plugin changes these.
	Color rain = RAIN;
	Color snow = SNOW;
	float most = MOST;
	float fullDepth = FULL_DEPTH;
	float sandFullDepth = SAND_FULL_DEPTH;

	private float strength;
	// How much of the tint is for snow rather than rain, and for sand rather than either.
	private float snowShare;
	private float sandShare;
	private int base;
	// The colour last written, or -1 when the sky is the base again.
	private int written = -1;

	// Called every frame, after the Skybox plugin. The sky clears when there's no weather, given as null.
	void update(WeatherSettings weather, Color sand, float dt)
	{
		float step = dt / FADE_SECONDS;
		float falling = weather == null ? 0 : weather.rain.drops + weather.snow.drops;
		float total = weather == null ? 0 : falling + weather.sand;
		// Clearing up, it fades away in the colour it had.
		if (total > 0)
		{
			// With no tint showing yet, it starts in the right colour.
			float shift = strength == 0 ? 1 : step;
			snowShare = towards(snowShare, falling == 0 ? 0 : weather.snow.drops / falling, shift);
			sandShare = towards(sandShare, weather.sand / total, shift);
		}
		float full = fullDepth + (sandFullDepth - fullDepth) * sandShare;
		strength = towards(strength, weather == null ? 0 : Math.min(1, Math.max(0, weather.fogDepth / full)), step);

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
		Color colour = ColorUtil.colorLerp(ColorUtil.colorLerp(rain, snow, snowShare), sand, sandShare);
		int tinted = ColorUtil.colorLerp(new Color(base), colour, strength * most).getRGB() & 0xFFFFFF;
		// -1 is kept to mean nothing written, and no 24-bit colour is -1.
		client.setSkyboxColor(tinted);
		written = tinted;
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
