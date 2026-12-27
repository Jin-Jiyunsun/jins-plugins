package com.makeoverapprentice;

import java.awt.Dimension;
import java.awt.Graphics2D;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;

/** Runs something each time the scene has been drawn. Draws nothing itself. */
class AfterScene extends Overlay
{
	private final Runnable action;

	/** @param priority overlays with a higher one are drawn later */
	AfterScene(Runnable action, float priority)
	{
		this.action = action;
		setPriority(priority);
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_SCENE);
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		action.run();
		return null;
	}
}
