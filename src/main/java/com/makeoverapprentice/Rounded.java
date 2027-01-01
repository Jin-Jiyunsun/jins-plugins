package com.makeoverapprentice;

import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.LayoutManager;
import java.awt.Paint;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import javax.annotation.Nullable;
import javax.swing.JPanel;
import javax.swing.border.AbstractBorder;

/** Draws the panel's parts with round corners. */
final class Rounded
{
	static final int CORNER = 8;

	private Rounded()
	{
	}

	/** A copy of the graphics that draws smooth edges. To be disposed of. */
	static Graphics2D smooth(Graphics graphics)
	{
		Graphics2D copy = (Graphics2D) graphics.create();
		copy.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		copy.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
		return copy;
	}

	static void fill(Graphics graphics, Paint paint, int x, int y, int width, int height, int corner)
	{
		Graphics2D copy = smooth(graphics);
		copy.setPaint(paint);
		copy.fillRoundRect(x, y, width, height, corner, corner);
		copy.dispose();
	}

	/** A panel filled with its background, up to its round corners. */
	static class Box extends JPanel
	{
		Box(LayoutManager layout, Color background)
		{
			super(layout);
			setOpaque(false);
			setBackground(background);
		}

		@Override
		protected void paintComponent(Graphics graphics)
		{
			fill(graphics, getBackground(), 0, 0, getWidth(), getHeight(), CORNER);
		}
	}

	/** An outline, or only the space for one. */
	static class Outline extends AbstractBorder
	{
		@Nullable
		private final Color colour;

		Outline(@Nullable Color colour)
		{
			this.colour = colour;
		}

		@Override
		public void paintBorder(Component on, Graphics graphics, int x, int y, int width, int height)
		{
			if (colour != null)
			{
				Graphics2D copy = smooth(graphics);
				copy.setColor(colour);
				copy.draw(new RoundRectangle2D.Float(x + 0.5f, y + 0.5f, width - 1, height - 1, CORNER, CORNER));
				copy.dispose();
			}
		}

		@Override
		public Insets getBorderInsets(Component on, Insets insets)
		{
			insets.set(1, 1, 1, 1);
			return insets;
		}
	}
}
