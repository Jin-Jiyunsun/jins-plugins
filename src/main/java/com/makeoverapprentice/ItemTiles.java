package com.makeoverapprentice;

import java.awt.Graphics;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import javax.annotation.Nullable;
import javax.swing.JComponent;
import javax.swing.JPopupMenu;
import javax.swing.SwingUtilities;
import javax.swing.ToolTipManager;
import net.runelite.client.ui.ColorScheme;

/** Tiles to click, drawn as one part, as there can be many hundreds. Only those in view are drawn. */
abstract class ItemTiles extends JComponent
{
	// The tile under the mouse, or -1.
	private int over = -1;

	ItemTiles()
	{
		ToolTipManager.sharedInstance().registerComponent(this);
		MouseAdapter mouse = new MouseAdapter()
		{
			@Override
			public void mouseMoved(MouseEvent event)
			{
				moveTo(at(event.getPoint()));
			}

			@Override
			public void mouseExited(MouseEvent event)
			{
				moveTo(-1);
			}

			@Override
			public void mousePressed(MouseEvent event)
			{
				int tile = at(event.getPoint());
				if (tile != -1 && SwingUtilities.isLeftMouseButton(event))
				{
					press(tile);
				}
			}

			@Override
			public void mouseReleased(MouseEvent event)
			{
				int tile = at(event.getPoint());
				JPopupMenu menu = tile != -1 && SwingUtilities.isRightMouseButton(event) ? menu(tile) : null;
				if (menu != null)
				{
					menu.show(ItemTiles.this, event.getX(), event.getY());
				}
			}
		};
		addMouseListener(mouse);
		addMouseMotionListener(mouse);
	}

	abstract int count();

	abstract Rectangle place(int tile);

	abstract boolean isChosen(int tile);

	abstract void press(int tile);

	abstract String tip(int tile);

	/** What a right click on a tile offers, or null for nothing. */
	@Nullable
	JPopupMenu menu(int tile)
	{
		return null;
	}

	abstract void paintInside(Graphics graphics, int tile, Rectangle place);

	private void moveTo(int tile)
	{
		if (tile != over)
		{
			over = tile;
			repaint();
		}
	}

	private int at(Point point)
	{
		for (int tile = 0; tile < count(); tile++)
		{
			if (place(tile).contains(point))
			{
				return tile;
			}
		}
		return -1;
	}

	@Override
	protected void paintComponent(Graphics graphics)
	{
		Rectangle shown = graphics.getClipBounds();
		for (int tile = 0; tile < count(); tile++)
		{
			Rectangle place = place(tile);
			if (shown != null && !shown.intersects(place))
			{
				continue;
			}
			boolean chosen = isChosen(tile);
			Rounded.fill(graphics, chosen ? MakeoverPanel.CHOSEN_BACK : tile == over ? ColorScheme.DARKER_GRAY_HOVER_COLOR : ColorScheme.DARKER_GRAY_COLOR,
				place.x, place.y, place.width, place.height, Rounded.CORNER);
			paintInside(graphics, tile, place);
			if (chosen)
			{
				MakeoverPanel.CHOSEN.paintBorder(this, graphics, place.x, place.y, place.width, place.height);
			}
		}
	}

	/** Draws a picture in the middle of a tile. */
	static void paintMiddle(Graphics graphics, @Nullable BufferedImage picture, Rectangle place)
	{
		if (picture != null)
		{
			graphics.drawImage(picture, place.x + (place.width - picture.getWidth()) / 2, place.y + (place.height - picture.getHeight()) / 2, null);
		}
	}

	@Override
	public String getToolTipText(MouseEvent event)
	{
		int tile = at(event.getPoint());
		return tile == -1 ? null : tip(tile);
	}

	@Override
	public Point getToolTipLocation(MouseEvent event)
	{
		return MakeoverPanel.tipPlace(event);
	}
}
