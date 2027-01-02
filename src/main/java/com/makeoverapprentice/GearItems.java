package com.makeoverapprentice;

import java.awt.Color;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedDeque;
import javax.annotation.Nullable;
import javax.inject.Inject;
import javax.inject.Singleton;
import javax.swing.SwingUtilities;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import net.runelite.api.Client;
import net.runelite.api.EquipmentInventorySlot;
import net.runelite.api.ItemComposition;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.ItemStats;
import net.runelite.client.game.SpriteManager;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.util.AsyncBufferedImage;

/** Everything in the game that can be worn, and its pictures. Both are read a little each frame, so none takes long. */
@Singleton
@RequiredArgsConstructor(onConstructor_ = @Inject)
class GearItems
{
	// How long to read items in one frame, in nanoseconds, and how many between looking at the time.
	private static final long TIME = 1_500_000;
	private static final int AT_ONCE = 20;
	private static final int PICTURES_AT_ONCE = 3;
	private static final int MOST_PICTURES = 300;

	private final Client client;
	private final ItemManager itemManager;
	private final SpriteManager spriteManager;

	// Whether the list is needed.
	@Setter
	private volatile boolean wanted;
	/** The list, by id, or null while it isn't there yet. For any thread. */
	@Getter
	@Nullable
	private volatile List<GearItem> all;
	// The list while it's being read, and where that is.
	private List<GearItem> reading;
	private Set<List<Object>> known;
	private int next;

	// Pictures by item id, or by sprite id below 0, and those asked for. On the Swing thread.
	private final Recent<Integer, BufferedImage> pictures = new Recent<>(MOST_PICTURES);
	private final Set<Integer> asked = new HashSet<>();
	// Those to load, the newest first.
	private final ConcurrentLinkedDeque<Integer> missing = new ConcurrentLinkedDeque<>();

	/** A picture, or null while it loads. On the Swing thread. */
	@Nullable
	BufferedImage picture(int key)
	{
		BufferedImage picture = pictures.get(key);
		if (picture == null && asked.add(key))
		{
			missing.push(key);
		}
		return picture;
	}

	/** Frees the memory for it all, on the Swing thread. */
	void forget()
	{
		wanted = false;
		all = null;
		missing.clear();
		asked.clear();
		pictures.clear();
	}

	/** Gives the keyboard back to the game. */
	void leaveKeyboard()
	{
		client.getCanvas().requestFocusInWindow();
	}

	/**
	 * Runs before each frame while the panel is open, on the client thread.
	 *
	 * @param changed runs on the Swing thread when there's something new
	 */
	void load(Runnable changed)
	{
		for (int i = 0; i < PICTURES_AT_ONCE; i++)
		{
			Integer key = missing.poll();
			if (key == null)
			{
				break;
			}
			loadPicture(key, changed);
		}
		if (!wanted)
		{
			reading = null;
			known = null;
		}
		else if (all == null)
		{
			readItems(changed);
		}
	}

	private void loadPicture(int key, Runnable changed)
	{
		if (key >= 0)
		{
			AsyncBufferedImage picture = itemManager.getImage(key);
			picture.onLoaded(() -> SwingUtilities.invokeLater(() -> add(key, picture, changed)));
			return;
		}
		BufferedImage icon = spriteManager.getSprite(-key, 0);
		if (icon == null)
		{
			// Tried again next frame.
			missing.addLast(key);
			return;
		}
		// The panel's text colour, as the game's are too dark for it.
		BufferedImage light = inColour(icon, ColorScheme.LIGHT_GRAY_COLOR);
		SwingUtilities.invokeLater(() -> add(key, light, changed));
	}

	private void add(int key, BufferedImage picture, Runnable changed)
	{
		// Not if the panel was closed meanwhile.
		if (asked.remove(key))
		{
			pictures.put(key, trimmed(picture));
			changed.run();
		}
	}

	/** A picture without the empty space around it. */
	private static BufferedImage trimmed(BufferedImage picture)
	{
		Rectangle used = new Rectangle(-1, -1);
		for (int y = 0; y < picture.getHeight(); y++)
		{
			for (int x = 0; x < picture.getWidth(); x++)
			{
				if (picture.getRGB(x, y) >>> 24 != 0)
				{
					used.add(new Rectangle(x, y, 1, 1));
				}
			}
		}
		return used.isEmpty() ? picture : picture.getSubimage(used.x, used.y, used.width, used.height);
	}

	/** An icon in one colour. */
	static BufferedImage inColour(BufferedImage icon, Color colour)
	{
		BufferedImage inColour = new BufferedImage(icon.getWidth(), icon.getHeight(), BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < icon.getHeight(); y++)
		{
			for (int x = 0; x < icon.getWidth(); x++)
			{
				if (new Color(icon.getRGB(x, y), true).getAlpha() != 0)
				{
					inColour.setRGB(x, y, colour.getRGB());
				}
			}
		}
		return inColour;
	}

	private void readItems(Runnable changed)
	{
		if (reading == null)
		{
			reading = new ArrayList<>();
			known = new HashSet<>();
			next = 0;
		}
		long end = System.nanoTime() + TIME;
		int count = client.getItemCount();
		for (int done = 1; next < count; done++)
		{
			GearItem item = read(next++, null);
			if (item != null && known.add(item.key()))
			{
				reading.add(item);
			}
			if (done % AT_ONCE == 0 && System.nanoTime() > end)
			{
				return;
			}
		}
		List<GearItem> read = reading;
		reading = null;
		known = null;
		SwingUtilities.invokeLater(() ->
		{
			if (wanted)
			{
				all = read;
				changed.run();
			}
		});
	}

	/**
	 * Looks up an item, on the client thread. Null if it can't be worn.
	 *
	 * @param index the slot to have it in, or null for its own
	 */
	@Nullable
	GearItem read(int id, @Nullable Integer index)
	{
		ItemStats stats = index == null ? itemManager.getItemStats(id) : null;
		if (index == null && (stats == null || stats.getEquipment() == null))
		{
			return null;
		}
		EquipmentInventorySlot slot = slot(index == null ? stats.getEquipment().getSlot() : index);
		if (slot == null)
		{
			return null;
		}
		ItemComposition composition = itemManager.getItemComposition(id);
		return composition.getPlaceholderTemplateId() == -1 ? GearItem.of(id, composition.getMembersName(), slot) : null;
	}

	@Nullable
	private static EquipmentInventorySlot slot(int index)
	{
		return Arrays.stream(GearPage.SLOTS).filter(slot -> slot.getSlotIdx() == index).findFirst().orElse(null);
	}
}
