package com.immersiveweather;

import lombok.AllArgsConstructor;

// How a shower looks at its peak.
@AllArgsConstructor
class RainSettings
{
	final float drops;
	// Degrees from straight down.
	final float angle;
	// Tiles per second.
	final float fallSpeed;
	// Percent of landing drops.
	final float splashes;
	// The rest is for 117 HD: its own fog depth scale, then percentages.
	final float fogDepth;
	final float groundFog;
	final float sunlight;
	final float ambientLight;

	static RainSettings of(ImmersiveWeatherConfig config)
	{
		RainSettings preset = config.rainType().settings;
		return preset != null ? preset : new RainSettings(config.rainDrops(), config.rainAngle(), config.fallSpeed(),
			config.splashChance(), config.fogDepth(), config.groundFog(), config.sunlight(), config.ambientLight());
	}

	// These settings, but with rain that falls like the other's.
	RainSettings fallingLike(RainSettings other)
	{
		return new RainSettings(drops, other.angle, other.fallSpeed, other.splashes, fogDepth, groundFog, sunlight, ambientLight);
	}

	static RainSettings mix(RainSettings from, RainSettings to, float t)
	{
		return new RainSettings(
			mix(from.drops, to.drops, t),
			mix(from.angle, to.angle, t),
			mix(from.fallSpeed, to.fallSpeed, t),
			mix(from.splashes, to.splashes, t),
			mix(from.fogDepth, to.fogDepth, t),
			mix(from.groundFog, to.groundFog, t),
			mix(from.sunlight, to.sunlight, t),
			mix(from.ambientLight, to.ambientLight, t));
	}

	private static float mix(float from, float to, float t)
	{
		return from + (to - from) * t;
	}
}
