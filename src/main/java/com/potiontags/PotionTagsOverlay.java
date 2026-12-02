package com.potiontags;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import javax.inject.Inject;
import net.runelite.api.widgets.WidgetItem;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.overlay.WidgetItemOverlay;

class PotionTagsOverlay extends WidgetItemOverlay
{
	private final PotionTagsPlugin plugin;
	private final ItemManager itemManager;

	@Inject
	PotionTagsOverlay(PotionTagsPlugin plugin, ItemManager itemManager)
	{
		this.plugin = plugin;
		this.itemManager = itemManager;
		showOnInventory();
	}

	@Override
	public void renderItemOverlay(Graphics2D graphics, int itemId, WidgetItem widgetItem)
	{
		if (!plugin.isShowing())
		{
			return;
		}

		Color color = plugin.tagColor(itemId);
		if (color == null)
		{
			return;
		}

		Rectangle bounds = widgetItem.getCanvasBounds();
		graphics.drawImage(itemManager.getItemOutline(itemId, widgetItem.getQuantity(), color), bounds.x, bounds.y, null);
	}
}
