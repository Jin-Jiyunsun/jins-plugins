package com.makeoverapprentice;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.util.Locale;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.hooks.DrawCallbacks;
import net.runelite.client.ui.overlay.OverlayPanel;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.components.LineComponent;
import net.runelite.client.ui.overlay.components.TitleComponent;

/** A box with the camera's angle and the graphics plugin in use. */
class CameraOverlay extends OverlayPanel
{
	// The game's angles, in units to a full turn.
	private static final int TURN = 16384;
	// The lowest tilt the client allows with the expanded pitch limit, where a head has the least room to be sorted in,
	// and the most that still counts as there.
	private static final int LOWEST = 1;
	private static final int LOW_ENOUGH = 2;

	private final Client client;

	@Inject
	private CameraOverlay(Client client)
	{
		this.client = client;
		setPosition(OverlayPosition.TOP_LEFT);
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		int pitch = client.getCameraPitch();
		// Tilts above level wrap around to the top of the range.
		pitch = pitch > TURN / 2 ? pitch - TURN : pitch;
		boolean low = pitch <= LOW_ENOUGH;
		Color colour = low ? Color.GREEN : Color.WHITE;
		DrawCallbacks renderer = client.getDrawCallbacks();
		panelComponent.getChildren().add(TitleComponent.builder().text(low ? "Hold it here" : "Lower the camera").color(colour).build());
		line("Tilt", tilt(pitch), colour);
		line("Aim for", tilt(LOWEST), Color.WHITE);
		line("Turn", String.format(Locale.ROOT, "%.0f\u00b0", degrees(client.getCameraYaw())), Color.WHITE);
		line("Graphics", renderer == null ? "None" : renderer.getClass().getSimpleName(), Color.WHITE);
		return super.render(graphics);
	}

	private void line(String name, String value, Color colour)
	{
		panelComponent.getChildren().add(LineComponent.builder().left(name).right(value).rightColor(colour).build());
	}

	private static String tilt(int pitch)
	{
		return String.format(Locale.ROOT, "%.2f\u00b0 %s", degrees(Math.abs(pitch)), pitch < 0 ? "up" : "down");
	}

	private static double degrees(int angle)
	{
		return angle * 360.0 / TURN;
	}
}
