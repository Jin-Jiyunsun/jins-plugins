package com.fallingtrees;

import java.util.function.IntFunction;
import net.runelite.api.Model;

/**
 * One leaf or twig shape's models, a model per frame, each lit the first time it is needed or ahead of time.
 */
final class Frames
{
	private final Model[] models;
	private final IntFunction<Model> build;
	// Whether its frames have been queued to be built ahead of time.
	boolean queued;

	Frames(int count, IntFunction<Model> build)
	{
		models = new Model[count];
		this.build = build;
	}

	Model get(int frame)
	{
		if (models[frame] == null)
		{
			models[frame] = TreeModels.hideCollapsed(build.apply(frame));
		}
		return models[frame];
	}

	int size()
	{
		return models.length;
	}
}
