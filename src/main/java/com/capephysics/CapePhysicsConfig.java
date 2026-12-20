package com.capephysics;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.Range;
import net.runelite.client.config.Units;

@ConfigGroup("cape-physics")
public interface CapePhysicsConfig extends Config
{
	@ConfigItem(
		keyName = "hideRealCape",
		name = "Hide real cape",
		description = "Hides your worn cape's faces, so only<br>"
			+ "the drawn copy shows.",
		position = 0
	)
	default boolean hideRealCape()
	{
		return true;
	}

	@ConfigItem(
		keyName = "physics",
		name = "Physics",
		description = "Simulates the cape as cloth. Off, the drawn<br>"
			+ "cape copies the real one exactly.",
		position = 1
	)
	default boolean physics()
	{
		return true;
	}

	@ConfigItem(
		keyName = "relight",
		name = "Relight every frame",
		description = "Rebuilds and relights the model every frame<br>"
			+ "instead of moving the vertices of one model.",
		position = 2
	)
	default boolean relight()
	{
		return false;
	}

	@ConfigItem(
		keyName = "blendFrames",
		name = "Blend animation frames",
		description = "Moves the cape smoothly between your<br>"
			+ "animation's frames instead of jumping<br>"
			+ "from one to the next. Not needed (off)<br>"
			+ "while Animation Smoothing is on.",
		position = 2
	)
	default boolean blendFrames()
	{
		return true;
	}

	@ConfigItem(
		keyName = "pinTassels",
		name = "Link tassels",
		description = "Links tassels hanging over the cape (such as on<br>"
			+ "skillcapes) to the cloth, so they move with it<br>"
			+ "instead of swinging into it.",
		position = 2
	)
	default boolean pinTassels()
	{
		return true;
	}

	@Range(max = 20000)
	@ConfigItem(
		keyName = "gravity",
		name = "Gravity",
		description = "Downward pull, in model units per second<br>"
			+ "squared (128 units per tile).",
		position = 3
	)
	default int gravity()
	{
		return 5500;
	}

	@Range(max = 50)
	@ConfigItem(
		keyName = "drag",
		name = "Air drag",
		description = "How much the air holds the cloth back. It grows<br>"
			+ "with the square of speed, so running lifts<br>"
			+ "the cape far more than walking.",
		position = 4
	)
	default int drag()
	{
		return 21;
	}

	@Range(max = 100)
	@ConfigItem(
		keyName = "stiffness",
		name = "Stiffness",
		description = "How strongly the cloth is pulled back to the<br>"
			+ "real cape's shape, per second. Weaker towards<br>"
			+ "the hem.",
		position = 5
	)
	default int stiffness()
	{
		return 6;
	}

	@Units(Units.PERCENT)
	@Range(max = 100)
	@ConfigItem(
		keyName = "pinned",
		name = "Pinned top",
		description = "How much of the cape, from the shoulders down,<br>"
			+ "is fixed to the real cape.",
		position = 6
	)
	default int pinned()
	{
		return 15;
	}

	@Range(min = 1, max = 50)
	@ConfigItem(
		keyName = "iterations",
		name = "Iterations",
		description = "Passes per step keeping the cloth's edges<br>"
			+ "at their length. More is less stretchy.",
		position = 7
	)
	default int iterations()
	{
		return 4;
	}

	@Range(max = 50)
	@ConfigItem(
		keyName = "slack",
		name = "Body slack",
		description = "How far the cloth may move into the body past<br>"
			+ "the real cape, in model units.",
		position = 8
	)
	default int slack()
	{
		return 0;
	}

	@Units(Units.MILLISECONDS)
	@Range(max = 2000)
	@ConfigItem(
		keyName = "smoothing",
		name = "Start easing",
		description = "Time the cloth takes to catch up with your<br>"
			+ "speed when you start moving, softening<br>"
			+ "the jolt.",
		position = 9
	)
	default int smoothing()
	{
		return 500;
	}

	@Units(Units.MILLISECONDS)
	@Range(max = 2000)
	@ConfigItem(
		keyName = "stopSmoothing",
		name = "Stop easing",
		description = "Time the cloth takes to notice you've slowed<br>"
			+ "or stopped. Short drops the cape soon after<br>"
			+ "you stop.",
		position = 10
	)
	default int stopSmoothing()
	{
		return 250;
	}

	@Units(Units.PERCENT)
	@Range(max = 100)
	@ConfigItem(
		keyName = "bend",
		name = "Bend stiffness",
		description = "How firmly the cloth resists folding over<br>"
			+ "on itself.",
		position = 11
	)
	default int bend()
	{
		return 50;
	}

	@Units(Units.PERCENT)
	@Range(max = 100)
	@ConfigItem(
		keyName = "turnFollow",
		name = "Turn follow",
		description = "How much the cloth is carried round when you<br>"
			+ "turn. The rest is left to swing round after.",
		position = 12
	)
	default int turnFollow()
	{
		return 0;
	}

	@Units(Units.PERCENT)
	@Range(max = 100)
	@ConfigItem(
		keyName = "emoteTurnFollow",
		name = "Emote turn follow",
		description = "Turn follow for emotes that turn your body, such<br>"
			+ "as the spin. Higher keeps the cape from wrapping<br>"
			+ "round you and tangling.",
		position = 11
	)
	default int emoteTurnFollow()
	{
		return 70;
	}

	@Range(max = 50)
	@ConfigItem(
		keyName = "damping",
		name = "Damping",
		description = "How quickly the cloth's swinging settles,<br>"
			+ "per second. Higher is calmer and slower.",
		position = 13
	)
	default int damping()
	{
		return 15;
	}

	@Range(max = 1000)
	@ConfigItem(
		keyName = "wind",
		name = "Wind",
		description = "Speed of a gentle breeze blowing out through<br>"
			+ "the cape, the same whichever way you face,<br>"
			+ "in model units per second. 0 is no wind.",
		position = 14
	)
	default int wind()
	{
		return 285;
	}

	@Units(Units.PERCENT)
	@Range(max = 100)
	@ConfigItem(
		keyName = "ripple",
		name = "Ripple",
		description = "How much the wind ripples down the cloth and<br>"
			+ "sways it from side to side.",
		position = 15
	)
	default int ripple()
	{
		return 35;
	}

	@Units(Units.MILLISECONDS)
	@Range(max = 500)
	@ConfigItem(
		keyName = "poseSmoothing",
		name = "Pose smoothing",
		description = "Smooths the animation pose the cloth is<br>"
			+ "pulled towards, so animation steps don't<br>"
			+ "make it jiggle.",
		position = 16
	)
	default int poseSmoothing()
	{
		return 500;
	}

	@Units(Units.MILLISECONDS)
	@Range(max = 200)
	@ConfigItem(
		keyName = "clothFrameTime",
		name = "Cloth frame time",
		description = "How often the drawn cloth changes shape, to<br>"
			+ "step like the game's animations. 0 is every<br>"
			+ "frame, perfectly smooth. Off (0) while<br>"
			+ "Animation Smoothing is on.",
		position = 17
	)
	default int clothFrameTime()
	{
		return 35;
	}

	@Units(Units.MILLISECONDS)
	@Range(max = 3000)
	@ConfigItem(
		keyName = "smoothAfterTurn",
		name = "Smooth after turning",
		description = "How long after you turn the cloth keeps using<br>"
			+ "Turning frame time instead of Cloth frame time,<br>"
			+ "so its swing round doesn't twitch.",
		position = 18
	)
	default int smoothAfterTurn()
	{
		return 100;
	}

	@Units(Units.MILLISECONDS)
	@Range(max = 200)
	@ConfigItem(
		keyName = "turningFrameTime",
		name = "Turning frame time",
		description = "Cloth frame time while turning (and for Smooth<br>"
			+ "after turning). 0 is every frame. Off (0) while<br>"
			+ "Animation Smoothing is on.",
		position = 18
	)
	default int turningFrameTime()
	{
		return 15;
	}

	@Units(Units.MILLISECONDS)
	@Range(max = 200)
	@ConfigItem(
		keyName = "pinFollow",
		name = "Shoulder follow",
		description = "Time the top of the cape takes to follow your<br>"
			+ "shoulders. Higher smooths out the jumps of the<br>"
			+ "run animation; 0 keeps it exactly on them.",
		position = 18
	)
	default int pinFollow()
	{
		return 10;
	}

	@ConfigItem(
		keyName = "symbolGap",
		name = "Layer gap",
		description = "Extra distance between the cape and pieces laid<br>"
			+ "over it (symbols, outer layers), in model units,<br>"
			+ "so the cape can't clip through them.",
		position = 19
	)
	default double symbolGap()
	{
		return 0.7;
	}
}
