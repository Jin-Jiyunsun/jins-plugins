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
 * Shows the worn head in the player's dialogue: takes the game's own head out of the widget and draws the worn one in
 * its place, with the same angle, animation and edges, behind the words.
 */
class DialogueHead extends Overlay
{
	// The furthest a head reaches to either side of its middle, in pixels.
	private static final int REACH = 176;
	// The widgets with the dialogue's words.
	private static final int[] WORDS = {InterfaceID.ChatRight.NAME, InterfaceID.ChatRight.TEXT, InterfaceID.ChatRight.CONTINUE};

	// How long a look has to last before its head is made ahead of a dialogue, in client cycles of 20 ms.
	private static final int SETTLED = 25;

	private final Client client;
	private final HeadBuilder headBuilder;

	// The look shown and its head, or null for the player's own.
	private Look look;
	private Chathead head;
	// The last look asked for, and since when.
	private Look next;
	private int since;

	// The widget the game's own head was taken out of, and that head's id.
	private Widget emptied;
	private int ownHead;

	// Plays the widget's animation from its start.
	private final AnimationController animation;
	private int animationId = -1;
	private boolean restart;
	private int lastCycle;

	// The pixels under the drawn head, row by row.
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

	/** Sets the look to show, or null for the player's own head. Runs before each frame. */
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
			// Made again while its models are loading, and on each new dialogue if the mouth is missing.
			make(wanted, widget != null);
		}
		if (emptied != null && (emptied != widget || emptied.getModelType() != WidgetModelType.NULL))
		{
			// The dialogue closed, or the widget has something else in it.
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

	/** Makes the head for a look: right away in an open dialogue, else once the look has lasted a while. */
	private void make(Look wanted, boolean open)
	{
		if (!wanted.equals(next))
		{
			next = wanted;
			since = client.getGameCycle();
			// Starts loading its models.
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

	/** Starts the animation over, as the game does when a dialogue opens. */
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

	/** The head in its current pose. It's a shared model, so draw it before asking for another. */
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
		if (head.getPaint() != null && posed != model)
		{
			head.getPaint().follow(posed);
		}
		return posed;
	}

	/** Draws a model like the game does in a widget, inside the given edges. */
	private void draw(Model model, Widget widget, Rectangle edges)
	{
		Rectangle box = widget.getBounds();
		int x = box.x + box.width / 2;
		int y = box.y + box.height / 2;
		// Models are drawn around the middle of the region, which has to be the widget's middle. So the region reaches
		// past the nearer edges, and what's covered there is put back.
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

		// The width of each row left of the edges, and where the part right of them starts.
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

	/** Puts words back on top of the head: every covered pixel in their colour. */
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
