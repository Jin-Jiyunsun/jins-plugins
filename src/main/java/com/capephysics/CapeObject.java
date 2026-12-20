package com.capephysics;

import lombok.Setter;
import net.runelite.api.Model;
import net.runelite.api.Renderable;
import net.runelite.api.RuneLiteObjectController;

// Draws whatever cape model the plugin last built, at the position the plugin sets.
class CapeObject extends RuneLiteObjectController
{
	CapeObject()
	{
		// Faces drawn in their priority order, as the game draws characters, so decals such as a god
		// cape's symbol stay on top of the cloth they sit on.
		setRenderMode(Renderable.RENDERMODE_SORTED);
	}

	@Setter
	private Model model;

	@Override
	public Model getModel()
	{
		return model;
	}
}
