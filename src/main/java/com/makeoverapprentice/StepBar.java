package com.makeoverapprentice;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import javax.swing.JComponent;

/** A slider over the colours it picks from, one for each step. */
class StepBar extends JComponent
{
	private static final int HEIGHT = 22;
	// How far the colours stay from the top and bottom, and half the knob's width.
	private static final int INSET = 4;
	private static final int KNOB = 4;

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
		for (int step = 0; step < steps; step++)
		{
			graphics.setColor(colours.apply(step));
			graphics.fillRect(left(step), INSET, left(step + 1) - left(step), getHeight() - 2 * INSET);
		}
		int middle = held == -1 ? (left(value) + left(value + 1)) / 2 : held;
		graphics.setColor(Color.BLACK);
		graphics.fillRect(middle - KNOB, 0, 2 * KNOB, getHeight());
		graphics.setColor(Color.WHITE);
		graphics.fillRect(middle - KNOB + 1, 1, 2 * KNOB - 2, getHeight() - 2);
	}
}
