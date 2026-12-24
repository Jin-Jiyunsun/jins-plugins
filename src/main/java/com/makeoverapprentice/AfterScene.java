package com.makeoverapprentice;

import java.awt.Dimension;
import java.awt.Graphics2D;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;

/** Does something each time the scene has been drawn, for which there's no event. It draws nothing itself. */
class AfterScene extends Overlay
{
	private final Runnable action;

	AfterScene(Runnable action)
	{
		this.action = action;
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
