package com.makeoverapprentice;

import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import javax.annotation.Nullable;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Model;
import net.runelite.api.Player;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;

/**
 * Shows the worn head on the player in the equipment stats and the bank, or what's worn on the face in headgear. The game
 * draws the player there without what's hidden, and this draws the rest over it, except where the player is nearer.
 */
class ViewerHead extends Overlay
{
	private static final int[] VIEWERS = {InterfaceID.Equipment.CONTENTS_MODEL2, InterfaceID.Bankmain.WORNITEMS_CONTAINER_MODEL0};

	private final Client client;
	private final WidgetPainter painter;

	// What's worn, in the player's pose, until it's drawn. Each gives its model for a camera position.
	private List<Function<double[], Model>> worn = List.of();

	@Inject
	ViewerHead(Client client, WidgetPainter painter)
	{
		this.client = client;
		this.painter = painter;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.MANUAL);
		// The first slots, which come right after the player. The others go over the head, as over the player.
		drawAfterLayer(InterfaceID.Equipment.SLOT0);
		drawAfterLayer(InterfaceID.Bankmain.WORNSLOT0);
	}

	boolean isOpen()
	{
		return viewer() != null;
	}

	/** Drops what wasn't drawn in this frame, and the painter's memory once the interface is closed. */
	void endFrame()
	{
		worn = List.of();
		if (!isOpen())
		{
			forget();
		}
	}

	void forget()
	{
		painter.forget();
	}

	/** Sets what to draw in this frame. */
	void show(List<Function<double[], Model>> worn)
	{
		this.worn = worn;
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		Widget viewer = worn.isEmpty() ? null : viewer();
		Player player = client.getLocalPlayer();
		Model body = viewer == null || player == null ? null : player.getModel();
		if (body != null)
		{
			double[] camera = WidgetPainter.camera(viewer);
			// Those drawn so far.
			List<Model> others = new ArrayList<>(List.of(body));
			for (Function<double[], Model> each : worn)
			{
				Model model = each.apply(camera);
				WidgetPainter.snap(model);
				Rectangle region = painter.draw(model, viewer, viewer.getParent().getBounds());
				if (region != null)
				{
					painter.putInFront(others, model, viewer, region);
				}
				others.add(model);
			}
			worn = List.of();
		}
		return null;
	}

	/** The widget that shows the player, or null if none is open. */
	@Nullable
	private Widget viewer()
	{
		for (int id : VIEWERS)
		{
			Widget widget = client.getWidget(id);
			if (widget != null && !widget.isHidden())
			{
				return widget;
			}
		}
		return null;
	}
}
