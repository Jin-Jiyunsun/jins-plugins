package com.makeoverapprentice;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import javax.swing.JComponent;
import javax.swing.SwingUtilities;

/** A slider over the colours it picks from, one for each step. */
class StepBar extends JComponent
{
	private static final int HEIGHT = 22;
	// How far the colours stay from the top and bottom, and half the knob's width.
	private static final int INSET = 6;
	private static final int KNOB = 8;
	private static final int RING = 2;

	private static final Color SHADOW = new Color(0, 0, 0, 120);

	private final int steps;
	private final IntFunction<Color> colours;
	private int value;
	// Where the mouse holds the knob, or -1.
	private int held = -1;

	/**
	 * @param colours the colour of each step
	 * @param picked runs when the mouse picks another step
	 */
	StepBar(int steps, IntFunction<Color> colours, IntConsumer picked)
	{
		this.steps = steps;
		this.colours = colours;
		setPreferredSize(new Dimension(0, HEIGHT));
		MouseAdapter mouse = new MouseAdapter()
		{
			@Override
			public void mousePressed(MouseEvent event)
			{
				mouseDragged(event);
			}

			@Override
			public void mouseDragged(MouseEvent event)
			{
				if (!SwingUtilities.isLeftMouseButton(event))
				{
					return;
				}
				// The knob goes with the mouse, and to the middle of its step once it's let go.
				held = Math.max(KNOB, Math.min(getWidth() - KNOB, event.getX()));
				repaint();
				int step = Math.max(0, Math.min(steps - 1, (event.getX() - KNOB) * steps / Math.max(1, getWidth() - 2 * KNOB)));
				if (step != value)
				{
					picked.accept(step);
				}
			}

			@Override
			public void mouseReleased(MouseEvent event)
			{
				held = -1;
				repaint();
			}
		};
		addMouseListener(mouse);
		addMouseMotionListener(mouse);
	}

	void setValue(int value)
	{
		this.value = value;
		repaint();
	}

	/** Where a step starts. */
	private int left(int step)
	{
		return KNOB + step * (getWidth() - 2 * KNOB) / steps;
	}

	@Override
	protected void paintComponent(Graphics graphics)
	{
		int middle = held == -1 ? (left(value) + left(value + 1)) / 2 : held;
		paintBar(graphics, INSET, getHeight() - 2 * INSET, middle);
		int top = getHeight() / 2 - KNOB;
		Rounded.fill(graphics, SHADOW, middle - KNOB - 1, top - 1, 2 * KNOB + 2, 2 * KNOB + 2, 2 * KNOB + 2);
		Rounded.fill(graphics, Color.WHITE, middle - KNOB, top, 2 * KNOB, 2 * KNOB, 2 * KNOB);
		int inside = 2 * (KNOB - RING);
		Rounded.fill(graphics, colours.apply(value), middle - KNOB + RING, top + RING, inside, inside, inside);
	}

	/** Draws what's behind the knob, which has its middle there. */
	void paintBar(Graphics graphics, int top, int high, int middle)
	{
		// The round ends have the outermost colours.
		int half = getWidth() / 2;
		Rounded.fill(graphics, colours.apply(0), 0, top, half, high, high);
		Rounded.fill(graphics, colours.apply(steps - 1), half, top, getWidth() - half, high, high);
		for (int step = 0; step < steps; step++)
		{
			graphics.setColor(colours.apply(step));
			graphics.fillRect(left(step), top, left(step + 1) - left(step), high);
		}
	}
}
