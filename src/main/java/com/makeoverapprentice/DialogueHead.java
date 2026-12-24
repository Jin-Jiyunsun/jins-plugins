package com.makeoverapprentice;

import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import javax.annotation.Nullable;
import javax.inject.Inject;
import net.runelite.api.AnimationController;
import net.runelite.api.Client;
import net.runelite.api.Model;
import net.runelite.api.Perspective;
import net.runelite.api.Rasterizer;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetModelType;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;

/**
 * Shows the worn head in the player's dialogue. The game makes the head in there itself and can't be handed another
 * one, so its own is taken out and the worn one is drawn in its place, just as the game would: seen from the same
 * side, playing the same animation, cut off at the same edges and behind the words.
 */
class DialogueHead extends Overlay
{
	// How far to either side of its middle a head can reach, in pixels; the widest mask comes to about 150.
	private static final int REACH = 176;
	// The dialogue's words, which the game draws after the head.
	private static final int[] WORDS = {InterfaceID.ChatRight.NAME, InterfaceID.ChatRight.TEXT, InterfaceID.ChatRight.CONTINUE};

	// How long a look has to last for its head to be made ahead of a dialogue, in client cycles of 20 ms. Until then it
	// may be one of many that are being tried on.
	private static final int SETTLED = 25;

	private final Client client;
	private final HeadBuilder headBuilder;

	// The look shown and its head, which is null to leave the player's own.
	private Look look;
	private Chathead head;
	// The last look a head was wanted for, and since when.
	private Look next;
	private int since;

	// The dialogue's head widget while the game's own head is out of it, and the id that head goes by.
	private Widget emptied;
	private int ownHead;

	// Follows the widget's animation, which the game still sets, from its start.
	private final AnimationController animation;
	private int animationId = -1;
	private boolean restart;
	private int lastCycle;

	// What was on screen before the head was drawn over it, row by row.
	private int[] covered = new int[0];

	@Inject
	DialogueHead(Client client, HeadBuilder headBuilder)
	{
		this.client = client;
		this.headBuilder = headBuilder;
		animation = new AnimationController(client, null);
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.MANUAL);
		drawAfterLayer(InterfaceID.ChatRight.SAFEZONE);
	}

	/** Sets the look to show from this frame on, or null for the player's own head. Runs before each frame is drawn. */
	void show(@Nullable Look wanted)
	{
		Widget widget = client.getWidget(InterfaceID.ChatRight.HEAD);
		if (wanted == null)
		{
			look = null;
			head = null;
			next = null;
		}
		else if (!wanted.equals(look) || restart && head != null && head.getMouth() == null)
		{
			// Tried again while it's loading, and for each dialogue if it came without a mouth.
			make(wanted, widget != null);
		}
		if (emptied != null && (emptied != widget || emptied.getModelType() != WidgetModelType.NULL))
		{
			// The dialogue closed, or the game has put something else in it.
			emptied = null;
			covered = new int[0];
		}
		if (head == null)
		{
			restore();
		}
		else if (widget != null && widget.getModelType() == WidgetModelType.LOCAL_PLAYER_CHATHEAD)
		{
			ownHead = widget.getModelId();
			widget.setModelType(WidgetModelType.NULL);
			widget.setModelId(-1);
			emptied = widget;
		}
	}

	/** Makes the head for a look, right now for a dialogue that's open or else once it has lasted a while. */
	private void make(Look wanted, boolean open)
	{
		if (!wanted.equals(next))
		{
			next = wanted;
			since = client.getGameCycle();
			// Has the game load its models, so they're there by then.
			headBuilder.loadChathead(wanted);
		}
		if (open || client.getGameCycle() - since >= SETTLED)
		{
			Chathead made = headBuilder.buildChathead(wanted);
			look = made == null ? null : wanted;
			head = made == null || made.getModel() == null ? null : made;
		}
	}

	/** Puts the player's own head back in an open dialogue. */
	private void restore()
	{
		if (emptied != null)
		{
			emptied.setModelType(WidgetModelType.LOCAL_PLAYER_CHATHEAD);
			emptied.setModelId(ownHead);
			emptied = null;
		}
	}

	/** Starts the animation over, as the game does each time it opens a dialogue. */
	void restart()
	{
		restart = true;
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		Widget layer = emptied == null || emptied.isSelfHidden() ? null : emptied.getParent();
		if (layer != null && head != null)
		{
			draw(pose(), emptied, layer.getBounds());
		}
		return null;
	}

	/** The head as it is in the animation right now. It's a shared model, so it has to be drawn before anything else. */
	private Model pose()
	{
		int cycle = client.getGameCycle();
		if (restart || animationId != emptied.getAnimationId())
		{
			restart = false;
			animationId = emptied.getAnimationId();
			animation.setAnimation(animationId == -1 ? null : client.loadAnimation(animationId));
		}
		else
		{
			animation.tick(cycle - lastCycle);
		}
		lastCycle = cycle;

		Model model = head.getModel();
		if (animation.getAnimation() == null)
		{
			return model;
		}
		Model posed = animation.animate(model);
		if (head.getMouth() != null && posed != model)
		{
			head.getMouth().pose(posed, animation.getAnimation(), animation.getFrame());
		}
		return posed;
	}

	/** Draws a model as the game draws it in a widget, inside the given edges. */
	private void draw(Model model, Widget widget, Rectangle edges)
	{
		Rectangle box = widget.getBounds();
		int x = box.x + box.width / 2;
		int y = box.y + box.height / 2;
		// Models are drawn round the middle of the region that's set, but the widget isn't in the middle of the
		// edges. So the region reaches past the nearer ones, and what's covered there is put back afterwards.
		Rasterizer rasterizer = client.getRasterizer();
		int across = Math.min(REACH, Math.min(x, rasterizer.getWidth() - x));
		int up = Math.max(y - edges.y, edges.y + edges.height - y);
		up = Math.min(up, Math.min(y, rasterizer.getHeight() - y));
		if (across <= 0 || up <= 0)
		{
			return;
		}
		Rectangle region = new Rectangle(x - across, y - up, 2 * across, 2 * up);
		int[] pixels = rasterizer.getPixels();
		int width = rasterizer.getWidth();
		if (covered.length < region.width * region.height)
		{
			covered = new int[region.width * region.height];
		}
		for (int row = 0; row < region.height; row++)
		{
			System.arraycopy(pixels, (region.y + row) * width + region.x, covered, row * region.width, region.width);
		}

		rasterizer.setDrawRegion(region.x, region.y, region.x + region.width, region.y + region.height);
		rasterizer.resetRasterClipping();
		model.calculateBoundsCylinder();
		int tilt = widget.getRotationX();
		int zoom = widget.getModelZoom();
		model.drawFrustum(0, widget.getRotationZ(), widget.getRotationY(), tilt,
			0, zoom * Perspective.SINE[tilt] >> 16, zoom * Perspective.COSINE[tilt] >> 16);

		// How much of each row is to the left of the edges, and where the part to the right of them starts.
		int left = Math.max(0, Math.min(region.width, edges.x - region.x));
		int right = Math.max(left, Math.min(region.width, edges.x + edges.width - region.x));
		for (int row = 0; row < region.height; row++)
		{
			int from = row * region.width;
			int to = (region.y + row) * width + region.x;
			boolean inside = region.y + row >= edges.y && region.y + row < edges.y + edges.height;
			System.arraycopy(covered, from, pixels, to, inside ? left : region.width);
			if (inside)
			{
				System.arraycopy(covered, from + right, pixels, to + right, region.width - right);
			}
		}
		for (int id : WORDS)
		{
			Widget words = client.getWidget(id);
			if (words != null && !words.isSelfHidden())
			{
				uncover(words.getBounds().intersection(region), words.getTextColor(), region, pixels, width);
			}
		}
	}

	/** Puts words back on top of the head: every pixel in their colour that it covered. */
	private void uncover(Rectangle area, int colour, Rectangle region, int[] pixels, int width)
	{
		for (int y = area.y; y < area.y + area.height; y++)
		{
			for (int x = area.x; x < area.x + area.width; x++)
			{
				int before = covered[(y - region.y) * region.width + x - region.x];
				if ((before & 0xFFFFFF) == colour)
				{
					pixels[y * width + x] = before;
				}
			}
		}
	}
}
