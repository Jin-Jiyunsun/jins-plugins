package com.immersiveweather;

import net.runelite.api.Model;
import net.runelite.api.RuneLiteObjectController;

// A short splash where a drop landed, stepping through prebuilt frames.
class Splash extends RuneLiteObjectController
{
	private final Model[] frames;
	float age;
	int frame;

	Splash(Model[] frames)
	{
		this.frames = frames;
	}

	int frameCount()
	{
		return frames.length;
	}

	@Override
	public Model getModel()
	{
		return frames[frame];
	}
}
