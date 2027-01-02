package com.makeoverapprentice;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.Rectangle;
import java.awt.geom.Area;
import java.awt.geom.QuadCurve2D;
import java.awt.geom.RoundRectangle2D;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import javax.swing.Icon;
import javax.swing.JButton;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import net.runelite.client.ui.ColorScheme;

/** The small icons on the panel's buttons, drawn with smooth edges. They're lighter under the mouse. */
@Getter
@RequiredArgsConstructor
final class Icons implements Icon
{
	// What a saved look's icons are drawn on, to show at any size.
	private static final double TOOL = 12;

	private final int iconWidth;
	private final int iconHeight;
	// Draws it from its own corner, for the button it's on, or null if it's on none.
	private final BiConsumer<JButton, Graphics2D> painter;

	@Override
	public void paintIcon(Component on, Graphics graphics, int x, int y)
	{
		Graphics2D copy = Rounded.smooth(graphics);
		copy.translate(x, y);
		JButton button = on instanceof JButton ? (JButton) on : null;
		copy.setColor(button != null && button.getModel().isRollover() ? Color.WHITE : ColorScheme.LIGHT_GRAY_COLOR);
		painter.accept(button, copy);
		copy.dispose();
	}

	private static Icon tool(int size, Consumer<Graphics2D> painter)
	{
		return new Icons(size, size, (button, graphics) ->
		{
			graphics.scale(size / TOOL, size / TOOL);
			painter.accept(graphics);
		});
	}

	/** Draws lines this thick from now on, with round or straight ends. */
	private static void line(Graphics2D graphics, float thick, boolean round)
	{
		graphics.setStroke(new BasicStroke(thick, round ? BasicStroke.CAP_ROUND : BasicStroke.CAP_BUTT,
			round ? BasicStroke.JOIN_ROUND : BasicStroke.JOIN_MITER));
	}

	/** Fills the triangle between three places. */
	private static void triangle(Graphics2D graphics, int x1, int y1, int x2, int y2, int x3, int y3)
	{
		graphics.fillPolygon(new int[]{x1, x2, x3}, new int[]{y1, y2, y3}, 3);
	}

	/** A box with a tick while its button is selected. */
	static Icon box()
	{
		return new Icons(14, 14, (box, graphics) ->
		{
			graphics.setColor(box.isSelected() ? ColorScheme.BRAND_ORANGE : ColorScheme.MEDIUM_GRAY_COLOR);
			graphics.fillRoundRect(0, 0, 14, 14, 4, 4);
			if (box.isSelected())
			{
				graphics.setColor(Color.WHITE);
				line(graphics, 2, true);
				graphics.drawPolyline(new int[]{3, 6, 11}, new int[]{7, 10, 4}, 3);
			}
			else
			{
				graphics.setColor(ColorScheme.DARKER_GRAY_COLOR);
				graphics.fillRoundRect(1, 1, 12, 12, 4, 4);
			}
		});
	}

	/** A switch, to the right and coloured while its button is selected. */
	static Icon toggle()
	{
		return new Icons(32, 18, (button, graphics) ->
		{
			boolean on = button.isSelected();
			graphics.setColor(on ? ColorScheme.BRAND_ORANGE : ColorScheme.MEDIUM_GRAY_COLOR);
			graphics.fillRoundRect(0, 0, 32, 18, 18, 18);
			graphics.setColor(on || button.getModel().isRollover() ? Color.WHITE : ColorScheme.LIGHT_GRAY_COLOR);
			graphics.fillOval(on ? 16 : 2, 2, 14, 14);
		});
	}

	/** Two bars, or a triangle while its button is selected. */
	static Icon pause()
	{
		return new Icons(12, 12, (button, graphics) ->
		{
			if (button.isSelected())
			{
				triangle(graphics, 1, 0, 12, 6, 1, 12);
				return;
			}
			graphics.fillRect(0, 0, 4, 12);
			graphics.fillRect(8, 0, 4, 12);
		});
	}

	/** An arrow that goes back round in a circle. */
	static Icon reset()
	{
		return new Icons(14, 14, (button, graphics) ->
		{
			line(graphics, 2, false);
			graphics.translate(7, 7);
			graphics.drawArc(-5, -5, 10, 10, 225, 270);
			// The point, where the arc ends.
			graphics.rotate(-Math.toRadians(495));
			triangle(graphics, 1, 0, 9, 0, 5, -5);
		});
	}

	static Icon plus(int size)
	{
		return new Icons(size, size, (button, graphics) ->
		{
			graphics.scale(size / 20.0, size / 20.0);
			line(graphics, 3, true);
			graphics.drawLine(10, 3, 10, 17);
			graphics.drawLine(3, 10, 17, 10);
		});
	}

	/** A clipboard with a few lines of text. */
	static Icon clipboard()
	{
		return new Icons(12, 14, (button, graphics) ->
		{
			Area board = new Area(new RoundRectangle2D.Float(0, 2, 12, 12, 3, 3));
			board.subtract(new Area(new Rectangle(2, 5, 8, 7)));
			for (int row = 6; row < 12; row += 2)
			{
				board.add(new Area(new Rectangle(3, row, 6, 1)));
			}
			graphics.fill(board);
			graphics.fillRoundRect(3, 0, 6, 5, 2, 2);
		});
	}

	/** Four squares and an arrow up or down, for larger or smaller pictures. */
	static Icon size(boolean up)
	{
		return new Icons(23, 14, (button, graphics) ->
		{
			for (int square = 0; square < 4; square++)
			{
				graphics.fillRoundRect(square % 2 * 7, 1 + square / 2 * 7, 5, 5, 2, 2);
			}
			if (!up)
			{
				graphics.translate(0, 14);
				graphics.scale(1, -1);
			}
			graphics.fillRect(18, 4, 2, 9);
			triangle(graphics, 15, 6, 23, 6, 19, 1);
		});
	}

	/** An eye, red and crossed out if it's off. */
	static Icon eye(int size, boolean off)
	{
		return tool(size, graphics ->
		{
			// White under the mouse, like the others.
			if (off && !Color.WHITE.equals(graphics.getColor()))
			{
				graphics.setColor(ColorScheme.PROGRESS_ERROR_COLOR);
			}
			line(graphics, 1.3f, true);
			// The lids, from corner to corner.
			graphics.draw(new QuadCurve2D.Float(0.7f, 6, 6, -1, 11.3f, 6));
			graphics.draw(new QuadCurve2D.Float(0.7f, 6, 6, 13, 11.3f, 6));
			graphics.fillOval(4, 4, 4, 4);
			if (off)
			{
				graphics.drawLine(2, 11, 10, 1);
			}
		});
	}

	/** A padlock, green if it's locked and open if not. */
	static Icon lock(int size, boolean locked)
	{
		return tool(size, graphics ->
		{
			// White under the mouse, like the others.
			if (locked && !Color.WHITE.equals(graphics.getColor()))
			{
				graphics.setColor(ColorScheme.PROGRESS_COMPLETE_COLOR);
			}
			graphics.fillRoundRect(1, 5, 10, 7, 2, 2);
			line(graphics, 1.6f, false);
			graphics.drawArc(3, 1, 6, 6, locked ? 0 : 40, locked ? 180 : 140);
			graphics.drawLine(3, 4, 3, 6);
			if (locked)
			{
				graphics.drawLine(9, 4, 9, 6);
			}
		});
	}

	/** A tick in a circle. */
	static Icon tick(int size)
	{
		return tool(size, graphics ->
		{
			graphics.setColor(ColorScheme.PROGRESS_COMPLETE_COLOR);
			graphics.fillOval(0, 0, 12, 12);
			graphics.setColor(Color.BLACK);
			line(graphics, 1.8f, true);
			graphics.drawPolyline(new int[]{3, 5, 9}, new int[]{6, 8, 4}, 3);
		});
	}

	/** A pencil. */
	static Icon rename(int size)
	{
		return tool(size, graphics ->
		{
			line(graphics, 3, false);
			graphics.drawLine(4, 8, 10, 2);
			triangle(graphics, 1, 11, 2, 7, 5, 10);
		});
	}

	/** A floppy disk. */
	static Icon replace(int size)
	{
		return tool(size, graphics ->
		{
			Area disk = new Area(new Polygon(new int[]{0, 9, 12, 12, 0}, new int[]{0, 0, 3, 12, 12}, 5));
			// The slider at the top, with its opening, and the label.
			disk.subtract(new Area(new Rectangle(3, 1, 5, 3)));
			disk.add(new Area(new Rectangle(6, 1, 1, 3)));
			disk.subtract(new Area(new Rectangle(2, 6, 8, 5)));
			graphics.fill(disk);
		});
	}


	/** A cross. */
	static Icon delete(int size)
	{
		return tool(size, graphics ->
		{
			line(graphics, 2, true);
			graphics.drawLine(2, 2, 10, 10);
			graphics.drawLine(10, 2, 2, 10);
		});
	}
}
