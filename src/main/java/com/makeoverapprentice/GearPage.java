package com.makeoverapprentice;

import java.awt.AlphaComposite;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import net.runelite.api.EquipmentInventorySlot;
import net.runelite.api.gameval.SpriteID;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.util.Text;

/** The page to pick the gear that a saved look shows with. All on the Swing thread. */
class GearPage extends JPanel
{
	private static final int GAP = 4;
	private static final int BORDER = 8;
	private static final int ROW = 36;
	private static final int ACROSS = 5;
	private static final int TILE_HIGH = 38;
	private static final int MOST_NAMED = 8;
	private static final float FADED = 0.45f;

	static final EquipmentInventorySlot[] SLOTS = {
		EquipmentInventorySlot.HEAD, EquipmentInventorySlot.CAPE, EquipmentInventorySlot.AMULET, EquipmentInventorySlot.AMMO,
		EquipmentInventorySlot.WEAPON, EquipmentInventorySlot.BODY, EquipmentInventorySlot.SHIELD, EquipmentInventorySlot.LEGS,
		EquipmentInventorySlot.GLOVES, EquipmentInventorySlot.BOOTS, EquipmentInventorySlot.RING
	};
	// The game's icon for each.
	private static final int[] SLOT_ICONS = {
		SpriteID.Wornicons.HEAD, SpriteID.Wornicons.CAPE, SpriteID.Wornicons.NECK, SpriteID.Wornicons.AMMUNITION,
		SpriteID.Wornicons.WEAPON, SpriteID.Wornicons.TORSO, SpriteID.Wornicons.SHIELD, SpriteID.Wornicons.LEGS,
		SpriteID.Wornicons.HANDS, SpriteID.Wornicons.FEET, SpriteID.Wornicons.RING
	};
	private static final int SIDE = 36;
	private static final int SLOTS_WIDE = 148;
	private static final int LINE = 2;
	// Where each slot is.
	private static final int[][] SLOT_PLACES = {
		{56, 0}, {15, 39}, {56, 39}, {97, 39}, {0, 78}, {56, 78}, {112, 78}, {56, 117}, {0, 156}, {56, 156}, {112, 156}
	};
	// The lines behind them, each from one slot to another.
	private static final int[][] SLOT_LINES = {{0, 9}, {1, 3}, {4, 6}, {4, 8}, {6, 10}};

	private final SavedLooks looks;
	private final GearItems items;
	private final GearLooks gearLooks;
	private final Runnable changed;

	private final JLabel title = MakeoverPanel.title("");
	private final Slots slots = new Slots();
	private final Search search = new Search();
	// Switches for any item in the slot and for none.
	private final JPanel general = MakeoverPanel.column();
	private final JLabel line = MakeoverPanel.title("");
	private final Found found = new Found();
	private final JScrollPane scroll;
	private final List<Runnable> updates = new ArrayList<>();

	private SavedLook look;
	// The slot to pick gear for, or null for all.
	private EquipmentInventorySlot slot;

	/**
	 * @param addSet the button that adds a set of gear
	 * @param close runs to go back
	 * @param changed runs when a look's gear was changed
	 */
	GearPage(SavedLooks looks, GearItems items, GearLooks gearLooks, JButton addSet, Runnable close, Runnable changed)
	{
		super(new BorderLayout());
		this.looks = looks;
		this.items = items;
		this.gearLooks = gearLooks;
		this.changed = changed;
		setBackground(ColorScheme.DARK_GRAY_COLOR);

		JPanel top = MakeoverPanel.column();
		top.setBorder(new EmptyBorder(BORDER, BORDER, BORDER, BORDER));
		top.add(MakeoverPanel.button("Back to your looks", null, () -> false, close, updates));
		top.add(title);
		// In the corner, where no slot is.
		addSet.setPreferredSize(new Dimension(SIDE, SIDE));
		JPanel corner = new JPanel(new BorderLayout());
		corner.setOpaque(false);
		corner.add(addSet, BorderLayout.NORTH);
		slots.setLayout(new BorderLayout());
		slots.add(corner, BorderLayout.WEST);
		top.add(slots);
		JPanel needed = MakeoverPanel.views();
		needed.add(MakeoverPanel.view("Any slot", "Shows when you wear something from any of the slots",
			() -> !look.everySlot(), () -> change(() -> look.everySlot(false)), updates));
		needed.add(MakeoverPanel.view("Every slot", "Shows when you wear something from each slot with gear",
			() -> look.everySlot(), () -> change(() -> look.everySlot(true)), updates));
		top.add(needed);
		JPanel box = new Rounded.Box(new BorderLayout(), ColorScheme.DARKER_GRAY_COLOR);
		box.setPreferredSize(new Dimension(0, ROW));
		box.setBorder(new EmptyBorder(0, BORDER, 0, BORDER));
		box.add(search);
		top.add(box);
		add(top, BorderLayout.NORTH);

		general.add(MakeoverPanel.switchRow("Any item", () -> look.any().contains(slot),
			on -> change(() -> look.general(slot, false, on)), null, updates));
		general.add(MakeoverPanel.switchRow("Empty", () -> look.empty().contains(slot),
			on -> change(() -> look.general(slot, true, on)), null, updates));
		JPanel list = MakeoverPanel.column();
		list.add(general);
		list.add(line);
		list.add(found);
		JPanel holder = new JPanel(new BorderLayout());
		holder.setBackground(ColorScheme.DARK_GRAY_COLOR);
		holder.setBorder(new EmptyBorder(0, BORDER, BORDER, BORDER));
		holder.add(list, BorderLayout.NORTH);
		scroll = MakeoverPanel.scroll(holder);
		add(scroll, BorderLayout.CENTER);
	}

	/** Starts with a look, and what the player wears. */
	void open(SavedLook look)
	{
		this.look = look;
		items.setWanted(true);
		choose(null);
	}

	/** Gives the keyboard back to the game if it was in the search. */
	void close()
	{
		items.setWanted(false);
		if (search.isFocusOwner())
		{
			items.leaveKeyboard();
		}
	}

	SavedLook getLook()
	{
		return look;
	}

	private void choose(@Nullable EquipmentInventorySlot slot)
	{
		this.slot = slot;
		// This also refreshes if there was any.
		search.setText("");
		refresh();
		scroll.getVerticalScrollBar().setValue(0);
	}

	private void change(Runnable how)
	{
		looks.changeGear(how);
		changed.run();
	}

	private void toggle(GearItem item)
	{
		if (look.hasItem(item) || look.gearCount() < SavedLooks.MOST_GEAR)
		{
			change(() -> look.toggle(item));
		}
	}

	void refresh()
	{
		title.setText("Show " + look.name() + " with");
		updates.forEach(Runnable::run);
		general.setVisible(slot != null);
		String typed = search.getText().trim().toLowerCase(Locale.ROOT);
		List<GearItem> worn = new ArrayList<>(gearLooks.getWorn().values());
		List<GearItem> all = items.getAll();
		boolean onlyWorn = slot == null && typed.isEmpty();
		if (onlyWorn)
		{
			found.show(worn);
		}
		else
		{
			// What's picked and worn comes first.
			List<GearItem> list = new ArrayList<>();
			for (EquipmentInventorySlot each : SLOTS)
			{
				list.addAll(look.items(each));
			}
			list.addAll(worn);
			list.addAll(all == null ? Collections.emptyList() : all);
			Map<List<Object>, GearItem> shown = new LinkedHashMap<>();
			list.stream().filter(item -> (slot == null || item.getSlot() == slot) && item.getName().toLowerCase(Locale.ROOT).contains(typed))
				.forEach(item -> shown.putIfAbsent(item.key(), item));
			found.show(new ArrayList<>(shown.values()));
		}
		String text = onlyWorn ? worn.isEmpty() ? "You're not wearing anything" : "What you're wearing"
			: all == null ? "Loading..." : found.count() == 0 ? "Nothing found" : "";
		line.setText(text);
		line.setVisible(!text.isEmpty());
		search.repaint();
		slots.repaint();
	}

	/** The game's icon for a slot. */
	static int icon(EquipmentInventorySlot slot)
	{
		return SLOT_ICONS[Arrays.asList(SLOTS).indexOf(slot)];
	}

	private static String name(EquipmentInventorySlot slot)
	{
		return Text.titleCase(slot);
	}

	/** The slots where the game's equipment screen has them, with what's picked for each. */
	private class Slots extends ItemTiles
	{
		private Slots()
		{
			setPreferredSize(new Dimension(SLOTS_WIDE, SLOT_PLACES[SLOT_PLACES.length - 1][1] + SIDE));
		}

		@Override
		int count()
		{
			return SLOTS.length;
		}

		@Override
		Rectangle place(int tile)
		{
			return new Rectangle((getWidth() - SLOTS_WIDE) / 2 + SLOT_PLACES[tile][0], SLOT_PLACES[tile][1], SIDE, SIDE);
		}

		@Override
		boolean isChosen(int tile)
		{
			return SLOTS[tile] == slot;
		}

		@Override
		void press(int tile)
		{
			choose(SLOTS[tile] == slot ? null : SLOTS[tile]);
		}

		@Override
		JPopupMenu menu(int tile)
		{
			JPopupMenu menu = new JPopupMenu();
			JMenuItem reset = menu.add("Reset");
			reset.setEnabled(look.slots().contains(SLOTS[tile]));
			reset.addActionListener(event -> change(() -> look.clear(SLOTS[tile])));
			return menu;
		}

		@Override
		String tip(int tile)
		{
			List<String> names = look.items(SLOTS[tile]).stream().map(GearItem::getName).collect(Collectors.toList());
			if (isGeneral(tile))
			{
				names.add(name(SLOTS[tile]) + (look.any().contains(SLOTS[tile]) ? ": any item" : ": empty"));
			}
			if (names.size() > MOST_NAMED)
			{
				int more = names.size() - MOST_NAMED;
				names = new ArrayList<>(names.subList(0, MOST_NAMED));
				names.add("and " + more + " more");
			}
			return names.isEmpty() ? name(SLOTS[tile]) : "<html>" + String.join("<br>", names) + "</html>";
		}

		@Override
		protected void paintComponent(Graphics graphics)
		{
			graphics.setColor(ColorScheme.MEDIUM_GRAY_COLOR);
			for (int[] line : SLOT_LINES)
			{
				Rectangle from = place(line[0]);
				Rectangle to = place(line[1]);
				graphics.fillRect((int) from.getCenterX() - 1, (int) from.getCenterY() - 1, to.x - from.x + LINE, to.y - from.y + LINE);
			}
			super.paintComponent(graphics);
		}

		@Override
		void paintInside(Graphics graphics, int tile, Rectangle place)
		{
			List<GearItem> picked = look.items(SLOTS[tile]);
			if (!picked.isEmpty())
			{
				paintMiddle(graphics, items.picture(picked.get(0).getId()), place);
				if (picked.size() > 1)
				{
					paintCorner(graphics, String.valueOf(picked.size()), place);
				}
				return;
			}
			boolean general = isGeneral(tile);
			Graphics2D copy = (Graphics2D) graphics.create();
			copy.setComposite(AlphaComposite.SrcOver.derive(general || SLOTS[tile] == slot ? 1 : FADED));
			paintMiddle(copy, items.picture(-SLOT_ICONS[tile]), place);
			copy.dispose();
			if (general)
			{
				paintCorner(graphics, look.any().contains(SLOTS[tile]) ? "any" : "empty", place);
			}
		}

		private boolean isGeneral(int tile)
		{
			return look.any().contains(SLOTS[tile]) || look.empty().contains(SLOTS[tile]);
		}

		private void paintCorner(Graphics graphics, String text, Rectangle place)
		{
			graphics.setFont(FontManager.getRunescapeSmallFont());
			int x = place.x + place.width - graphics.getFontMetrics().stringWidth(text) - LINE;
			int y = place.y + place.height - LINE - 1;
			graphics.setColor(Color.BLACK);
			graphics.drawString(text, x + 1, y + 1);
			graphics.setColor(Color.WHITE);
			graphics.drawString(text, x, y);
		}
	}

	/** The gear to pick from. */
	private class Found extends ItemTiles
	{
		private List<GearItem> list = Collections.emptyList();

		private void show(List<GearItem> list)
		{
			this.list = list;
			int rows = (list.size() + ACROSS - 1) / ACROSS;
			// The width is shared out by the layout, but 0 would have none.
			setPreferredSize(new Dimension(1, rows * (TILE_HIGH + GAP)));
			revalidate();
			repaint();
		}

		@Override
		int count()
		{
			return list.size();
		}

		@Override
		Rectangle place(int tile)
		{
			int left = tile % ACROSS * (getWidth() + GAP) / ACROSS;
			int right = (tile % ACROSS + 1) * (getWidth() + GAP) / ACROSS - GAP;
			return new Rectangle(left, tile / ACROSS * (TILE_HIGH + GAP), right - left, TILE_HIGH);
		}

		@Override
		boolean isChosen(int tile)
		{
			return look.hasItem(list.get(tile));
		}

		@Override
		void press(int tile)
		{
			toggle(list.get(tile));
		}

		@Override
		String tip(int tile)
		{
			GearItem item = list.get(tile);
			boolean full = !look.hasItem(item) && look.gearCount() >= SavedLooks.MOST_GEAR;
			return full ? "A look can have up to " + SavedLooks.MOST_GEAR + " items" : item.getName();
		}

		@Override
		void paintInside(Graphics graphics, int tile, Rectangle place)
		{
			paintMiddle(graphics, items.picture(list.get(tile).getId()), place);
		}
	}

	/** The box to type a name in, with a hint while it's empty. */
	private class Search extends JTextField
	{
		private Search()
		{
			setBorder(new EmptyBorder(0, 0, 0, 0));
			setOpaque(false);
			setFont(FontManager.getRunescapeFont());
			setForeground(Color.WHITE);
			setCaretColor(Color.WHITE);
			getDocument().addDocumentListener(new DocumentListener()
			{
				@Override
				public void insertUpdate(DocumentEvent event)
				{
					search();
				}

				@Override
				public void removeUpdate(DocumentEvent event)
				{
					search();
				}

				@Override
				public void changedUpdate(DocumentEvent event)
				{
				}
			});
		}

		private void search()
		{
			refresh();
			scroll.getVerticalScrollBar().setValue(0);
		}

		@Override
		protected void paintComponent(Graphics graphics)
		{
			super.paintComponent(graphics);
			if (getText().isEmpty())
			{
				graphics.setFont(getFont());
				graphics.setColor(ColorScheme.MEDIUM_GRAY_COLOR.brighter());
				int down = (getHeight() + graphics.getFontMetrics().getAscent() - graphics.getFontMetrics().getDescent()) / 2;
				graphics.drawString("Search " + (slot == null ? "all gear" : slot == EquipmentInventorySlot.HEAD ? "headgear" : name(slot).toLowerCase(Locale.ROOT)), 0, down);
			}
		}
	}
}
