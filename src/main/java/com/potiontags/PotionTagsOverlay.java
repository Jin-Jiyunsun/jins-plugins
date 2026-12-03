package com.potiontags;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.Rectangle;
import java.util.HashMap;
import java.util.Map;
import javax.inject.Inject;
import net.runelite.api.widgets.WidgetItem;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.game.ItemManager;
import net.runelite.client.plugins.inventorytags.InventoryTagsConfig;
import net.runelite.client.ui.overlay.WidgetItemOverlay;
import net.runelite.client.util.ColorUtil;
import net.runelite.client.util.ImageUtil;

/** Draws tags in the styles picked in Inventory Tags: outline, fill and underline. */
class PotionTagsOverlay extends WidgetItemOverlay
{
	private final PotionTagsPlugin plugin;
	private final ItemManager itemManager;
	private final InventoryTagsConfig style;

	/** Fill images per item; colours and opacity only change on reload, which clears this. */
	private final Map<Integer, Image> fills = new HashMap<>();

	@Inject
	PotionTagsOverlay(PotionTagsPlugin plugin, ItemManager itemManager, ConfigManager configManager)
	{
		this.plugin = plugin;
		this.itemManager = itemManager;
		style = configManager.getConfig(InventoryTagsConfig.class);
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
		if (style.showTagOutline())
		{
			graphics.drawImage(itemManager.getItemOutline(itemId, widgetItem.getQuantity(), color), bounds.x, bounds.y, null);
		}
		if (style.showTagFill())
		{
			Image fill = fills.computeIfAbsent(itemId, id ->
				ImageUtil.fillImage(itemManager.getImage(id), ColorUtil.colorWithAlpha(color, style.fillOpacity())));
			graphics.drawImage(fill, bounds.x, bounds.y, null);
		}
		if (style.showTagUnderline())
		{
			int y = bounds.y + bounds.height + 2;
			graphics.setColor(color);
			graphics.drawLine(bounds.x, y, bounds.x + bounds.width, y);
		}
	}

	void clearFills()
	{
		fills.clear();
	}
}
