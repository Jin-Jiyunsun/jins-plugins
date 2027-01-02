package com.makeoverapprentice;

import java.awt.AlphaComposite;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.LayoutManager;
import java.awt.Point;
import java.awt.RadialGradientPaint;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.TexturePaint;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntSupplier;
import java.util.function.IntUnaryOperator;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import javax.inject.Inject;
import javax.swing.BorderFactory;
import javax.swing.BoundedRangeModel;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.ScrollPaneConstants;
import javax.swing.Scrollable;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.ToolTipManager;
import javax.swing.border.AbstractBorder;
import javax.swing.border.Border;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import net.runelite.api.Constants;
import net.runelite.api.JagexColor;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.gameval.SpriteID;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.ui.components.colorpicker.ColorPickerManager;
import net.runelite.client.ui.components.colorpicker.RuneliteColorPicker;
import net.runelite.client.util.Text;

/**
 * The sidebar panel: a picture of the worn head, tabs with the saved looks and the styles of each part, and all the
 * colours. It only changes the plugin's settings, and follows them. All on the Swing thread.
 */
class MakeoverPanel extends PluginPanel
{
	private static final int GAP = 4;
	private static final int BORDER = 8;
	private static final int LOGGED_OUT_BORDER = 40;
	private static final int PICTURES_ACROSS = 3;
	// The larger pictures are 64 pixels.
	private static final String LARGE = "large/";
	private static final int TILE = 70;
	// How high a saved look is in the list.
	private static final int LIST_ROW = 60;
	// Around a picture in a tile.
	private static final int TILE_EDGE = 6;
	// The least height for the styles. In a lower window everything scrolls.
	private static final int LEAST = TILE * 3 / 2;
	private static final int COLOURS_ACROSS = 2;
	private static final int COLOUR_ROWS = 3;
	private static final int SCROLL = 16;
	// The least time between two changes while a slider is dragged, in milliseconds.
	private static final int PAUSE = 25;
	// Auburn, and its shade.
	private static final int PLAIN_HAIR = (3 << 10 | 6 << 7 | 38) << 16 | 3 << 10 | 5 << 7 | 46;
	// The lightness of the colours on the hue slider.
	private static final int LIGHTNESS_SHOWN = 64;
	private static final int SWATCH = 16;
	private static final int BUTTON = 30;
	// The space on each side of a tab's name.
	private static final int TAB_SIDE = 5;
	// The size of an item on a saved look, three quarters of its own, and of the buttons there.
	private static final int ITEM_WIDE = 27;
	private static final int ITEM_HIGH = 24;
	// The same in a row of the list, and how much larger than in the game it can get.
	private static final int LIST_ITEM = 42;
	private static final float ITEM_LARGER = 2;
	private static final int TOOL_ICON = 12;
	private static final int PLUS = 20;
	// The same on the largest pictures and in the list, and the room around them.
	private static final int LARGE_TOOL_ICON = 16;
	private static final int LIST_TOOL_ICON = 18;
	// On the smallest pictures.
	private static final int SMALL_TOOL_ICON = 9;
	// How many buttons are next to each other in the list, where all fit, and in the grid.
	private static final int LIST_TOOLS = 6;
	private static final int GRID_TOOLS = 3;
	// How often to look whether the mouse has left, in milliseconds.
	private static final int LEAVING = 100;
	// How much shows of a look that's off.
	private static final float OFF = 0.3f;
	private static final int TOOL_EDGE = 3;
	// The size of the tick on the look that's on the character, and of the eye on those that are off.
	private static final int MARK = 13;
	private static final Color TOOLS_BACK = new Color(14, 14, 14, 170);
	private static final int ROW = 36;
	private static final int COLOUR_GAP = 4;
	private static final int SWATCH_ABOVE = 9;
	private static final int SWATCH_BESIDE = 5;
	private static final int VIEWS_INSIDE = 3;
	private static final int UNDERLINE = 2;
	// How far a tooltip is below the mouse.
	private static final int TIP_BELOW = 36;
	private static final int RESET = 24;
	static final Color CHOSEN_BACK = new Color(50, 42, 30);

	// Shared, as a new border draws its button again even if it looks the same.
	private static final Border PLAIN = new Rounded.Outline(null);
	static final Border CHOSEN = new Rounded.Outline(ColorScheme.BRAND_ORANGE);
	// Around the look that another one shows over, for the worn gear.
	private static final Border UNDER = new Rounded.Outline(ColorScheme.MEDIUM_GRAY_COLOR);
	private static final Border PLAIN_TAB = new Underline(null);
	private static final Border CHOSEN_TAB = new Underline(ColorScheme.BRAND_ORANGE);
	// A line above a section.
	private static final Border DIVIDER = new CompoundBorder(new EmptyBorder(GAP, 0, 0, 0),
		new CompoundBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, ColorScheme.MEDIUM_GRAY_COLOR),
			new EmptyBorder(GAP, 0, 0, 0)));
	private static final Border ROW_INSIDE = new EmptyBorder(GAP, BORDER, GAP, GAP);
	private static final Border PLAIN_ROW = new CompoundBorder(PLAIN, ROW_INSIDE);
	private static final Border COLOUR_INSIDE = new EmptyBorder(SWATCH_ABOVE, SWATCH_BESIDE, SWATCH_ABOVE, SWATCH_BESIDE);
	private static final Border SWATCH_EDGE = new Rounded.Outline(ColorScheme.MEDIUM_GRAY_COLOR);
	private static final Border PLAIN_COLOUR = new CompoundBorder(PLAIN, COLOUR_INSIDE);
	private static final Border CHOSEN_COLOUR = new CompoundBorder(CHOSEN, COLOUR_INSIDE);

	// How many saved looks are next to each other, where one is a list with names and the default, and the setting for it.
	private static final int LIST = 1;
	private static final int LARGEST = 2;
	private static final int SMALLEST = 4;
	// The main look and the one that isn't saved, which can't be dragged, and how far the mouse goes before others are.
	private static final int FIXED_LOOKS = 2;
	private static final int DRAG = 5;
	private static final String LOOKS_ACROSS = "looksAcross";

	// As far as the outline's settings go.
	private static final int MOST_OUTLINE = 50;
	private static final int MOST_FEATHER = 4;

	// What can be done with a saved look.
	private static final String GEAR = "Choose gear...";
	private static final String TURN_OFF = "Disable";
	private static final String TURN_ON = "Enable";
	private static final String LOCK = "Lock (always show)";
	private static final String UNLOCK = "Unlock";
	private static final String IMPORT = "Add Gear Replacer set...";
	private static final String RENAME = "Rename...";
	private static final String REPLACE = "Overwrite with current look";
	private static final String DELETE = "Delete...";
	private static final String COPY = "Copy look to clipboard";
	private static final String PASTE = "Import look from clipboard";

	private enum Tab
	{
		// Its colours don't show.
		LOOKS(ColourSetting.HAIR, ColourSetting.DECORATIONS),
		HAIR(ColourSetting.HAIR, ColourSetting.DECORATIONS),
		BEARD(ColourSetting.HAIR, ColourSetting.DECORATIONS),
		EYES(ColourSetting.EYES, ColourSetting.WORLD_LEFT_EYE),
		EXTRAS(ColourSetting.GLASSES, ColourSetting.FACE_PAINT);

		private final Set<ColourSetting> colours;

		Tab(ColourSetting first, ColourSetting last)
		{
			colours = EnumSet.range(first, last);
		}
	}

	private final MakeoverApprenticeConfig config;
	private final ConfigManager configManager;
	private final ColourSettings colours;
	private final SavedLooks looks;
	private final GearItems gearItems;
	private final GearLooks gearLooks;
	private final GearSets gearSets;
	// On the gear page, while there are any sets.
	private final JButton addSet;
	private final ColorPickerManager colourPickers;

	private final Picture picture;
	// Says which look shows for the worn gear, while there's one.
	private final JLabel gearPicture = new JLabel();
	private final JLabel gearText = label("");
	private final JPanel gearLine = row(BORDER, gearText, PLAIN_ROW);
	// Takes the place of everything else while it's open.
	private final GearPage gearPage;
	private volatile boolean gearOpen;
	// On the client thread.
	private int toldGear;
	// The styles of the open tab.
	private final JPanel content = column();
	private final JScrollPane styles;
	// Everything, and the line in its place while logged out.
	private final JScrollPane all;
	private final JLabel loggedOut = label("Log in to change your look");
	private final Timer change = new Timer(PAUSE, event -> save());
	// What brings the open tab's styles and the rest of the panel up to date with the settings.
	private final List<Runnable> tabUpdates = new ArrayList<>();
	private final List<StylePicture> pictures = new ArrayList<>();
	private final List<Runnable> updates = new ArrayList<>();

	private volatile boolean open;
	// How many times it has been opened. It starts without a picture each time.
	private volatile int opening;
	private volatile boolean inGame;
	private boolean bodyB;
	private Tab tab = Tab.HAIR;
	// What the hair's tab has open: the hair or the beard.
	private Tab hairTab = Tab.HAIR;
	// The colour that the sliders change, and what they're at.
	private ColourSetting selected = ColourSetting.HAIR;
	private final Map<ColourSetting, JPanel> colourRows = new EnumMap<>(ColourSetting.class);
	// Those of the open tab.
	private final JPanel shownColours = column();
	// Those and the sliders.
	private final JPanel colourSection;
	private int coloursHeight;
	private int colour;
	private boolean unsaved;
	// The skin and hair in the pictures, which are the character's once they're known.
	private int skin = HeadBuilder.BASE_SKIN;
	private int hair = PLAIN_HAIR;
	private PictureColours pictureColours;
	private Integer copied;
	// The saved looks in the open tab, which version of them, and the look in the settings.
	private volatile List<SavedLook> shownLooks = Collections.emptyList();
	private int shownVersion;
	// How many are next to each other.
	private volatile int looksAcross = LIST;
	private SavedLook worn;
	// The one that isn't saved, or null.
	private SavedLook unsavedLook;
	// The saved one that's the same, and the one on the character, which can be another for the gear.
	private SavedLook picked;
	private SavedLook showing;
	// The buttons on the saved look under the mouse, or null.
	private JPanel shownTools;
	// Those of every look, in order.
	private final List<JPanel> lookTools = new ArrayList<>();
	// Hides them once the mouse has left, as it doesn't tell a look that was made under it.
	private final Timer leaving = new Timer(LEAVING, event -> checkMouse());

	@Inject
	MakeoverPanel(MakeoverApprenticeConfig config, ConfigManager configManager, ColourSettings colours, SavedLooks looks,
		GearItems gearItems, GearLooks gearLooks, GearSets gearSets, ColorPickerManager colourPickers)
	{
		super(false);
		this.config = config;
		this.configManager = configManager;
		this.colours = colours;
		this.looks = looks;
		this.gearItems = gearItems;
		this.gearLooks = gearLooks;
		this.gearSets = gearSets;
		this.colourPickers = colourPickers;
		// The same item as on that plugin's own button in the sidebar.
		addSet = button(null, new GearIcon(() -> null, ITEM_WIDE, ITEM_HIGH)
		{
			@Override
			int key(SavedLook of)
			{
				return ItemID.DRAGON_MACE;
			}
		}, () -> false, () -> pickSet(getGearLook(), gearSets.get()), updates);
		addSet.setToolTipText(IMPORT);
		gearPage = new GearPage(looks, gearItems, gearLooks, addSet, this::closeGear, this::refresh);
		gearPicture.setPreferredSize(new Dimension(ITEM_WIDE, ITEM_HIGH));
		gearPicture.setHorizontalAlignment(JLabel.CENTER);
		gearLine.add(gearPicture, BorderLayout.WEST);
		gearText.setForeground(Color.WHITE);
		change.setRepeats(false);
		setLayout(new BorderLayout());
		setBackground(ColorScheme.DARK_GRAY_COLOR);

		JPanel top = column();
		top.setBorder(new EmptyBorder(BORDER, BORDER, BORDER, BORDER));
		JPanel heads = views();
		for (boolean each : new boolean[]{false, true})
		{
			heads.add(view(each ? "In game" : "Dialogue", null, () -> inGame == each, () ->
			{
				inGame = each;
				refresh();
			}, updates));
		}
		top.add(heads);
		picture = new Picture();
		top.add(picture);
		top.add(gearLine);
		updates.add(this::showGearLine);
		JPanel tabs = panel(new GridBagLayout());
		for (Tab each : Tab.values())
		{
			if (each == Tab.BEARD)
			{
				// Shares the hair's tab.
				continue;
			}
			boolean isHair = each == Tab.HAIR;
			TipButton open = button(Text.titleCase(isHair ? Tab.BEARD : each), null, () -> tab == each || isHair && tab == Tab.BEARD,
				() -> openTab(isHair ? hairTab : each), updates);
			open.setBorders(PLAIN_TAB, CHOSEN_TAB);
			open.filled = false;
			// As wide as its name.
			open.setBorder(PLAIN_TAB);
			open.setPreferredSize(null);
			open.setPreferredSize(new Dimension(open.getPreferredSize().width, BUTTON));
			open.setMinimumSize(open.getPreferredSize());
			tabs.add(open);
			if (isHair)
			{
				// Wide enough for either name, so the other tabs stay in place.
				updates.add(() -> open.setText(Text.titleCase(hairTab)));
			}
		}
		// The line goes on to the edge.
		JPanel rest = panel(null);
		rest.setBorder(PLAIN_TAB);
		GridBagConstraints wide = new GridBagConstraints();
		wide.weightx = 1;
		wide.fill = GridBagConstraints.BOTH;
		tabs.add(rest, wide);
		top.add(tabs);
		// Beards are for body type A.
		JPanel hairOrBeard = views();
		for (Tab each : new Tab[]{Tab.HAIR, Tab.BEARD})
		{
			hairOrBeard.add(view(Text.titleCase(each), null, () -> tab == each, () -> openTab(each), updates));
		}
		updates.add(() -> hairOrBeard.setVisible(!bodyB && tab == hairTab));
		top.add(hairOrBeard);
		JPanel holder = new JPanel(new BorderLayout());
		holder.setBackground(ColorScheme.DARK_GRAY_COLOR);
		holder.setBorder(new EmptyBorder(0, BORDER, 0, BORDER));
		// Keeps the rows at the top.
		holder.add(content, BorderLayout.NORTH);
		addMenu(holder, () -> tab == Tab.LOOKS ? otherMenu(null) : null);
		styles = scroll(holder);
		styles.setPreferredSize(new Dimension(0, LEAST));

		Whole whole = new Whole();
		whole.add(top, BorderLayout.NORTH);
		whole.add(styles, BorderLayout.CENTER);
		colourSection = colours();
		whole.add(colourSection, BorderLayout.SOUTH);
		all = scroll(whole);
		styles.addMouseWheelListener(event ->
		{
			// At either end, the wheel moves the whole panel.
			BoundedRangeModel bar = styles.getVerticalScrollBar().getModel();
			if (event.getWheelRotation() < 0 ? bar.getValue() == 0 : bar.getValue() + bar.getExtent() == bar.getMaximum())
			{
				JScrollBar outer = all.getVerticalScrollBar();
				outer.setValue(outer.getValue() + event.getUnitsToScroll() * outer.getUnitIncrement());
			}
		});
		loggedOut.setHorizontalAlignment(JLabel.CENTER);
		loggedOut.setBorder(new EmptyBorder(LOGGED_OUT_BORDER, BORDER, LOGGED_OUT_BORDER, BORDER));
		add(loggedOut, BorderLayout.NORTH);
		add(all, BorderLayout.CENTER);
		all.setVisible(false);
		openTab(tab);
	}

	/** Whether it's the panel showing in the sidebar. For any thread. */
	boolean isOpen()
	{
		return open;
	}

	@Override
	public void onActivate()
	{
		refresh();
		opening++;
		open = true;
	}

	@Override
	public void onDeactivate()
	{
		save();
		closeGear();
		open = false;
		picture.forget();
		gearItems.forget();
		pictures.forEach(StylePicture::forget);
		looks.forgetPictures();
	}

	/** The saved looks whose pictures show. For any thread. */
	List<SavedLook> getShownLooks()
	{
		return shownLooks;
	}

	/** Changes each time it's opened. For any thread. */
	int getOpening()
	{
		return opening;
	}

	/** The way the head should face, as it was dragged. For any thread. */
	int getTurn()
	{
		return picture.turn;
	}

	/** How much closer than usual the head should be, by the mouse wheel. For any thread. */
	float getCloser()
	{
		return picture.closer;
	}

	/** Whether the head should stay still. For any thread. */
	boolean isPaused()
	{
		return picture.paused;
	}

	/** Whether to show the head on the character, not the one in dialogue. For any thread. */
	boolean isInGame()
	{
		return inGame;
	}

	/** Shows the panel once the player is there, with the hairstyles for their body type. */
	void logIn(boolean bodyB)
	{
		if (this.bodyB != bodyB)
		{
			this.bodyB = bodyB;
			closeGear();
			hairTab = bodyB ? Tab.HAIR : hairTab;
			openTab(bodyB && tab == Tab.BEARD ? Tab.HAIR : tab);
		}
		showAll(true);
	}

	/** Leaves only a line that says to log in. */
	void logOut()
	{
		save();
		closeGear();
		picture.forget();
		showAll(false);
	}

	private void showAll(boolean shown)
	{
		all.setVisible(shown);
		loggedOut.setVisible(!shown);
		revalidate();
		repaint();
	}

	/** Shows a picture, or a line in its place. */
	void show(@Nullable BufferedImage image, @Nullable Look look)
	{
		if (!open)
		{
			return;
		}
		if (look != null)
		{
			skin = look.getSkin() == -1 ? skin : look.getSkin();
			hair = look.getHair() == -1 ? hair : look.getHair();
			colourPictures();
		}
		picture.image = image;
		picture.reason = "Your own hair doesn't show right now";
		picture.repaint();
	}

	/** Runs before each frame while it's open, on the client thread. */
	void load()
	{
		gearItems.load(this::showLoaded);
		int version = gearLooks.getVersion();
		if (version != toldGear)
		{
			toldGear = version;
			SwingUtilities.invokeLater(this::refresh);
		}
	}

	/** Whether the page to pick gear is open, which hides the picture. For any thread. */
	boolean isGearOpen()
	{
		return gearOpen;
	}

	private void showLoaded()
	{
		if (gearOpen)
		{
			gearPage.refresh();
		}
		repaint();
	}

	private void openGear(SavedLook look)
	{
		gearOpen = true;
		showTools(null);
		remove(all);
		addSet.setVisible(!gearSets.get().isEmpty());
		gearPage.open(look);
		add(gearPage, BorderLayout.CENTER);
		revalidate();
		repaint();
	}

	private void closeGear()
	{
		if (gearOpen)
		{
			gearOpen = false;
			gearPage.close();
			remove(gearPage);
			add(all, BorderLayout.CENTER);
			refresh();
			revalidate();
			repaint();
		}
	}

	/** Says which look the player wears. It's always there, so what's below stays in place. */
	private void showGearLine()
	{
		SavedLook shown = gearLooks.getLook();
		if (shown == null)
		{
			SavedLook now = looks.getPicked(bodyB);
			gearText.setText("Showing " + (now == null ? "an unsaved look" : now.name()));
			gearPicture.setIcon(Icons.tick(LARGE_TOOL_ICON));
			return;
		}
		gearText.setText(shown.locked() ? shown.name() + " is locked" : "Showing " + shown.name() + " for your gear");
		gearPicture.setIcon(shown.locked() ? Icons.lock(LARGE_TOOL_ICON, true) : new GearIcon(gearLooks::getLook, ITEM_WIDE, ITEM_HIGH));
	}

	/** Shows the settings as they are now. */
	void refresh()
	{
		if (gearOpen)
		{
			// It closes if the look is gone, as on another profile.
			if (looks.get(bodyB).stream().anyMatch(look -> look == gearPage.getLook()))
			{
				gearPage.refresh();
			}
			else
			{
				closeGear();
			}
			return;
		}
		if (tab == Tab.LOOKS && (looks.getVersion() != shownVersion || readAcross() != looksAcross))
		{
			int down = styles.getVerticalScrollBar().getValue();
			int hovered = lookTools.indexOf(shownTools);
			// This also refreshes.
			openTab(tab);
			// The mouse is still on the same place.
			showTools(hovered >= 0 && hovered < lookTools.size() ? lookTools.get(hovered) : null);
			if (shownTools != null)
			{
				leaving.start();
			}
			SwingUtilities.invokeLater(() -> styles.getVerticalScrollBar().setValue(down));
			return;
		}
		if (!isUsed(selected))
		{
			unsaved = false;
			selected = tab.colours.iterator().next();
		}
		if (!unsaved)
		{
			colour = colours.get(selected);
		}
		colourPictures();
		tabUpdates.forEach(Runnable::run);
		updates.forEach(Runnable::run);
	}

	private void openTab(Tab to)
	{
		tab = to;
		hairTab = to == Tab.HAIR || to == Tab.BEARD ? to : hairTab;
		content.removeAll();
		tabUpdates.clear();
		pictures.clear();
		shownLooks = Collections.emptyList();
		shownColours.removeAll();
		colourSection.setVisible(to != Tab.LOOKS);
		// The eyes' colours are in their sections. The sliders stay in place.
		shownColours.setVisible(to != Tab.EYES);
		styles.setPreferredSize(new Dimension(0, to == Tab.EYES ? LEAST + coloursHeight + GAP : LEAST));
		if (to != Tab.EYES)
		{
			showColours(to);
		}
		if (!to.colours.contains(selected))
		{
			save();
			selected = to.colours.iterator().next();
		}
		switch (to)
		{
			case LOOKS:
				addLooks();
				break;
			case HAIR:
				if (bodyB)
				{
					addHair("hair_b", "headBodyTypeB", BodyTypeBHead.values(), BodyTypeBHead::getName, config::headBodyTypeB);
				}
				else
				{
					addHair("hair_a", "headBodyTypeA", BodyTypeAHead.values(), BodyTypeAHead::getName, config::headBodyTypeA);
				}
				break;
			case BEARD:
				addPictures("beard", "beardBodyTypeA", Beard.values(), Beard::getName, config::beardBodyTypeA);
				break;
			case EYES:
				content.add(heading("In dialogue", "Reset the eyes in dialogue", () -> reset(ColourSetting.EYES, ColourSetting.LEFT_EYE)));
				addSwitch("Recolour eyes", ColourSetting.EYES);
				addEyes(ColourSetting.EYES);
				addSection("In game", "Reset the eyes in game", () -> reset(ColourSetting.WORLD_EYES, ColourSetting.WORLD_LEFT_EYE));
				addSwitch("Same as dialogue", "matchEyes", config::matchEyes, on -> turn(ColourSetting.WORLD_EYES, !on));
				addEyes(ColourSetting.WORLD_EYES);
				break;
			default:
				content.add(heading("Glasses", "Reset the glasses", () -> reset("glasses", "glassesWithHelms")));
				addPictures("glasses", "glasses", Glasses.values(), Glasses::getName, config::glasses);
				addSwitch("Keep glasses with helms", "glassesWithHelms", config::glassesWithHelms, on -> set("glassesWithHelms", on));
				addSection("Earrings", "Reset the earrings", () -> reset("earring", "earringSide"));
				addPictures("earring", "earring", Earring.values(), Earring::getName, config::earring);
				addSides();
				addSection("Pipes", "Reset the pipe", () -> reset("pipe"));
				addPictures("pipe", "pipe", Pipe.values(), Pipe::getName, config::pipe);
				addSection("Ears", "Reset the ears", () -> reset("ears"));
				addPictures("ears", "ears", Ears.values(), Ears::getName, config::ears);
				addSection("Other", "Take off the scarf and face paint", () -> reset(ColourSetting.SCARF.getSwitchKey(), ColourSetting.FACE_PAINT.getSwitchKey()));
				addSwitch("Wear a scarf", ColourSetting.SCARF);
				addSwitch("Wear face paint", ColourSetting.FACE_PAINT);
				addOutline();
		}
		refresh();
		styles.getVerticalScrollBar().setValue(0);
		content.revalidate();
		content.repaint();
	}

	/** Puts a tab's colours above the sliders. */
	private void showColours(Tab of)
	{
		shownColours.add(heading("Colours", "Reset these colours", () -> reset(of.colours.toArray(new ColourSetting[0]))));
		JPanel pairs = grid(COLOURS_ACROSS);
		// As many rows on every tab, so the rest stays in place. The last ones have the full width.
		int paired = (of.colours.size() - COLOUR_ROWS) * COLOURS_ACROSS;
		shownColours.add(pairs);
		of.colours.forEach(setting -> (pairs.getComponentCount() == paired ? shownColours : pairs).add(colourRows.get(setting)));
		shownColours.revalidate();
		shownColours.repaint();
		coloursHeight = shownColours.getPreferredSize().height;
	}

	/** Adds the colours of the eyes in one place while they can be picked: of both, or of the right and the left one. */
	private void addEyes(ColourSetting eyes)
	{
		ColourSetting left = eyes.getLeftEye();
		JPanel more = column();
		JPanel pair = panel(new GridLayout(1, 0, GAP, GAP));
		pair.add(colourRows.get(eyes));
		more.add(switchRow("Heterochromia", () -> left.isOn(config), to -> turn(left, to), () -> reset(left.getSwitchKey()), tabUpdates));
		more.add(pair);
		content.add(more);
		tabUpdates.add(() ->
		{
			more.setVisible(isUsed(eyes));
			if (isUsed(left) != (pair.getComponentCount() > 1))
			{
				pair.removeAll();
				pair.add(colourRows.get(eyes));
				if (isUsed(left))
				{
					pair.add(colourRows.get(left));
				}
				pair.revalidate();
				pair.repaint();
			}
		});
	}

	/** Gives the pictures the colours in the settings, and the character's skin and hair. */
	private void colourPictures()
	{
		int[] wanted = {
			skin, HeadBuilder.stubble((short) skin, (short) (hair >>> 16)) & 0xFFFF, hair >>> 16, hair & 0xFFFF,
			ifOn(ColourSetting.BANDS), ifOn(ColourSetting.DECORATIONS), ifOn(ColourSetting.HIGHLIGHTS),
			colours.get(ColourSetting.GLASSES), colours.get(ColourSetting.EARRING), colours.get(ColourSetting.PIPE),
			colours.getEyes()
		};
		if (pictureColours == null || !pictureColours.isFor(wanted))
		{
			pictureColours = new PictureColours(wanted);
			content.repaint();
		}
	}

	private int ifOn(ColourSetting setting)
	{
		return setting.isOn(config) ? colours.get(setting) : -1;
	}

	/** Adds the hairstyles, with the game's own in a section below the others. */
	private <T extends Enum<T> & Head> void addHair(String folder, String key, T[] values, Function<T, String> name, Supplier<T> current)
	{
		int vanilla = (int) Stream.of(values).filter(head -> !head.isVanilla()).count();
		addPictures(folder, key, Arrays.copyOf(values, vanilla), name, current);
		addSection("Vanilla", "Reset the hairstyle", () -> reset(key));
		addPictures(folder, key, Arrays.copyOfRange(values, vanilla, values.length), name, current);
	}

	/** Adds a grid of pictures to pick a setting's value from. */
	private <T extends Enum<T>> void addPictures(String folder, String key, T[] values, Function<T, String> name, Supplier<T> current)
	{
		JPanel tiles = grid(PICTURES_ACROSS);
		for (T value : values)
		{
			String text = "<html><center>" + name.apply(value).replace(" ", "<br>") + "</center></html>";
			StylePicture style = null;
			if (IconText.picture(LARGE + folder, value) != null)
			{
				style = new StylePicture(IconText.file(LARGE + folder, value), () -> pictureColours);
				pictures.add(style);
			}
			JButton tile = button(style == null ? text : null, style, () -> current.get() == value, () -> set(key, value), tabUpdates);
			tile.setToolTipText(name.apply(value));
			addReset(tile, () -> reset(key));
			tile.setPreferredSize(new Dimension(TILE, TILE));
			tiles.add(tile);
		}
		content.add(tiles);
	}

	/** Adds the saved looks, after the main one and the one that isn't saved. */
	private void addLooks()
	{
		shownVersion = looks.getVersion();
		List<SavedLook> saved = looks.get(bodyB);
		looksAcross = readAcross();
		JPanel sizes = panel(new FlowLayout(FlowLayout.RIGHT, GAP * 2, 0));
		sizes.add(bare(Icons.clipboard(), PASTE, this::paste));
		sizes.add(sizeButton(true));
		sizes.add(sizeButton(false));
		JPanel heading = panel(new BorderLayout());
		heading.add(title("Your looks"), BorderLayout.CENTER);
		heading.add(sizes, BorderLayout.EAST);
		content.add(heading);
		lookTools.clear();
		JPanel tiles = grid(looksAcross);
		int size = lookHigh();
		SavedLook main = looks.getMain(bodyB);
		List<SavedLook> all = new ArrayList<>(saved);
		all.add(main);
		tabUpdates.add(() ->
		{
			worn = looks.worn(bodyB);
			unsavedLook = looks.getUnsaved(bodyB);
			List<SavedLook> shown = new ArrayList<>(all);
			if (unsavedLook != null)
			{
				shown.add(unsavedLook);
			}
			shownLooks = shown;
			picked = worn.equals(unsavedLook) ? unsavedLook : looks.getPicked(bodyB);
			SavedLook forGear = gearLooks.getLook();
			// That one is a copy.
			showing = forGear == null ? picked : shownLooks.stream().filter(look -> forGear.locked() ? look.locked() : look.hasGear() && !look.off()
				&& look.name().equals(forGear.name()) && look.equals(forGear)).findFirst().orElse(null);
		});
		tiles.add(lookTile(main, size));
		tiles.add(unsavedTile(size));
		saved.forEach(look ->
		{
			JButton tile = lookTile(look, size);
			addDrag(tile, look);
			tiles.add(tile);
		});
		content.add(tiles);
	}

	/** The look that isn't saved, with a button to do so, or only a plus while there's none, which can copy the main look. */
	private JButton unsavedTile(int size)
	{
		boolean isList = looksAcross == LIST;
		Icon plus = Icons.plus(PLUS);
		Icon icon = new LookIcon(() -> unsavedLook);
		JButton tile = button(null, plus, () -> unsavedLook != null && unsavedLook == showing, () ->
		{
			if (unsavedLook != null)
			{
				putOn(unsavedLook);
			}
			else
			{
				looks.add(looks.worn(bodyB));
			}
		}, tabUpdates);
		tile.setPreferredSize(new Dimension(size, size));
		JButton add = bare(isList ? plus : Icons.plus(looksAcross == SMALLEST ? TOOL_ICON : LARGE_TOOL_ICON), null, () -> looks.add(unsavedLook));
		add.addMouseListener(new MouseAdapter()
		{
			// The look stays lit under its button.
			@Override
			public void mouseEntered(MouseEvent event)
			{
				tile.getModel().setRollover(true);
			}

			@Override
			public void mouseExited(MouseEvent event)
			{
				tile.getModel().setRollover(false);
			}
		});
		addMenu(tile, () -> otherMenu(unsavedLook));
		addMenu(add, () -> otherMenu(unsavedLook));
		JPanel over = new JPanel(new BorderLayout());
		over.setOpaque(false);
		tile.setLayout(new BorderLayout(BORDER, 0));
		if (isList)
		{
			JLabel name = label("Unsaved look");
			name.setForeground(Color.WHITE);
			name.setVerticalAlignment(JLabel.TOP);
			name.setBorder(new EmptyBorder(BORDER, 0, 0, 0));
			add.setPreferredSize(new Dimension(LIST_ITEM + BORDER, 0));
			over.add(new JLabel(icon), BorderLayout.WEST);
			over.add(name, BorderLayout.CENTER);
			over.add(add, BorderLayout.EAST);
			((BorderLayout) over.getLayout()).setHgap(BORDER);
			tile.add(over, BorderLayout.CENTER);
		}
		else
		{
			add.setBorder(new EmptyBorder(TOOL_EDGE, TOOL_EDGE, TOOL_EDGE, TOOL_EDGE));
			over.add(add, BorderLayout.EAST);
			((TipButton) tile).pill = add;
			tile.add(over, BorderLayout.NORTH);
		}
		tabUpdates.add(() ->
		{
			boolean there = unsavedLook != null;
			boolean full = looks.isFull(bodyB);
			boolean isCopy = !there && looks.get(bodyB).contains(worn);
			String save = full ? "You can save up to " + SavedLooks.MOST + " looks" : "Save your look";
			over.setVisible(there);
			tile.setEnabled(there || !isCopy && !full);
			tile.setIcon(!there ? plus : isList ? null : icon);
			add.setEnabled(!full);
			add.setToolTipText(save);
			showPicked(tile, unsavedLook, there ? "Unsaved look" : isCopy ? "This look is saved" : save);
		});
		return tile;
	}

	private void putOn(SavedLook look)
	{
		looks.putOn(look);
		refresh();
	}

	/** Gives a look its tooltip, and an outline if another one shows over it. */
	private void showPicked(JButton tile, @Nullable SavedLook look, String tip)
	{
		boolean under = look != null && look == picked && look != showing;
		tile.setToolTipText(!under ? tip : look.name() + (showing != null && showing.locked() ? ": back when you unlock " + showing.name()
			: ": back when you change your gear"));
		if (under)
		{
			tile.setBorder(UNDER);
		}
	}

	private JButton lookTile(SavedLook look, int size)
	{
		boolean isList = looksAcross == LIST;
		JButton tile = button(null, isList ? null : new LookIcon(() -> look), () -> look == showing, () -> putOn(look), tabUpdates);
		String tip = look.main() ? "Main look: what you wear without another look" : look.off() ? look.name() + " (disabled)" : look.name();
		tabUpdates.add(() -> showPicked(tile, look, tip));
		tile.setPreferredSize(new Dimension(size, size));
		addMenu(tile, () -> menu(look));
		JLabel item = new JLabel(look.hasGear() ? new GearIcon(() -> look, LIST_ITEM, LIST_ITEM) : null);
		JPanel tools = tools(tile, look, item);
		if (isList)
		{
			fillRow(tile, look, item, tools);
		}
		else
		{
			tile.setLayout(new BorderLayout());
			tile.add(tools, BorderLayout.SOUTH);
		}
		return tile;
	}

	/** Lets the mouse drag a saved look to another place. The main and the unsaved one stay first. */
	private void addDrag(JButton tile, SavedLook look)
	{
		tile.setAutoscrolls(true);
		MouseAdapter drag = new MouseAdapter()
		{
			private Point start;
			private int from;
			private boolean dragging;

			@Override
			public void mousePressed(MouseEvent event)
			{
				start = SwingUtilities.isLeftMouseButton(event) ? event.getPoint() : null;
				from = tile.getParent().getComponentZOrder(tile);
				dragging = false;
			}

			@Override
			public void mouseDragged(MouseEvent event)
			{
				if (start == null || !dragging && start.distance(event.getPoint()) < DRAG)
				{
					return;
				}
				dragging = true;
				showTools(null);
				// Lit, but letting go isn't a click.
				tile.getModel().setArmed(false);
				tile.getModel().setPressed(false);
				tile.getModel().setRollover(true);
				Container tiles = tile.getParent();
				Point at = SwingUtilities.convertPoint(tile, event.getPoint(), tiles);
				int to = tiles.getComponentZOrder(tiles.getComponentAt(at));
				if (to >= 0)
				{
					tiles.setComponentZOrder(tile, Math.max(FIXED_LOOKS, to));
					tiles.doLayout();
					tiles.repaint();
				}
				((JComponent) tiles).scrollRectToVisible(new Rectangle(at.x, at.y, 1, 1));
			}

			@Override
			public void mouseReleased(MouseEvent event)
			{
				int to = tile.getParent().getComponentZOrder(tile);
				if (dragging && to != from)
				{
					looks.move(look, to - FIXED_LOOKS);
				}
				dragging = false;
			}
		};
		tile.addMouseListener(drag);
		tile.addMouseMotionListener(drag);
	}

	private JButton sizeButton(boolean larger)
	{
		String tip = larger ? looksAcross > LARGEST ? "Larger pictures" : "Show as a list"
			: looksAcross == LIST ? "Show as a grid" : "Smaller pictures";
		JButton button = bare(Icons.size(larger), tip, () -> set(LOOKS_ACROSS, looksAcross + (larger ? -1 : 1)));
		button.setEnabled(looksAcross != (larger ? LIST : SMALLEST));
		return button;
	}

	private int readAcross()
	{
		Integer across = configManager.getConfiguration(MakeoverApprenticeConfig.GROUP, LOOKS_ACROSS, Integer.class);
		return across == null ? LIST : Math.max(LIST, Math.min(SMALLEST, across));
	}

	/** How high a saved look's tile is: as wide as it is, or a row of the list. */
	private int lookHigh()
	{
		return looksAcross == LIST ? LIST_ROW : ((TILE + GAP) * PICTURES_ACROSS - GAP * looksAcross) / looksAcross;
	}

	/** The size of the picture in it. For any thread. */
	int getLookSize()
	{
		return lookHigh() - TILE_EDGE;
	}

	/** What a right click on a saved look offers. */
	private JPopupMenu menu(SavedLook look)
	{
		JPopupMenu menu = new JPopupMenu();
		menu.add(look.locked() ? UNLOCK : LOCK).addActionListener(event -> looks.lock(look, !look.locked()));
		if (look.main())
		{
			addReplace(menu, look);
			addCopy(menu, look);
			addImport(menu);
			return menu;
		}
		menu.add(GEAR).addActionListener(event -> openGear(look));
		List<GearSets.GearSet> sets = gearSets.get();
		if (!sets.isEmpty())
		{
			menu.add(IMPORT).addActionListener(event -> pickSet(look, sets));
		}
		menu.add(look.off() ? TURN_ON : TURN_OFF).addActionListener(event -> looks.turn(look, look.off()));
		menu.add(RENAME).addActionListener(event -> rename(look));
		addReplace(menu, look);
		addCopy(menu, look);
		menu.add(DELETE).addActionListener(event -> delete(look));
		addImport(menu);
		return menu;
	}

	/** What a right click on the unsaved look, the plus or the space around the looks offers. */
	private JPopupMenu otherMenu(@Nullable SavedLook look)
	{
		JPopupMenu menu = new JPopupMenu();
		if (look != null)
		{
			addCopy(menu, look);
		}
		addImport(menu);
		return menu;
	}

	/** What doesn't go by the look that was clicked. */
	private void addImport(JPopupMenu menu)
	{
		if (menu.getComponentCount() > 0)
		{
			menu.addSeparator();
		}
		menu.add(PASTE).addActionListener(event -> paste());
		menu.add("Copy all looks to clipboard").addActionListener(event -> copy(looks.copyAll()));
	}

	private void addCopy(JPopupMenu menu, SavedLook look)
	{
		menu.add(COPY).addActionListener(event -> copy(looks.copy(look)));
	}

	private void copy(String text)
	{
		try
		{
			getToolkit().getSystemClipboard().setContents(new StringSelection(text), null);
		}
		catch (IllegalStateException e)
		{
			tell("Another program is using your clipboard. Try again.");
		}
	}

	private void paste()
	{
		String text;
		try
		{
			text = (String) getToolkit().getSystemClipboard().getData(DataFlavor.stringFlavor);
		}
		catch (UnsupportedFlavorException | IOException | IllegalStateException e)
		{
			// There's no text, which is told like any other that isn't a look.
			text = "";
		}
		String told = looks.paste(text, bodyB);
		if (looks.getVersion() != shownVersion)
		{
			refresh();
			// They're at the top.
			SwingUtilities.invokeLater(() -> styles.getVerticalScrollBar().setValue(0));
		}
		if (told != null)
		{
			tell(told);
		}
	}

	private void tell(String text)
	{
		JOptionPane.showMessageDialog(this, text, "Saved looks", JOptionPane.PLAIN_MESSAGE);
	}

	private void addReplace(JPopupMenu menu, SavedLook look)
	{
		JMenuItem replace = menu.add(REPLACE);
		replace.setEnabled(!look.equals(worn));
		replace.addActionListener(event -> replace(look));
	}

	/** Puts a saved look's picture, name and gear in its row of the list. */
	private void fillRow(JButton tile, SavedLook look, JLabel item, JPanel tools)
	{
		JLabel name = label(look.name());
		name.setForeground(look.off() ? ColorScheme.MEDIUM_GRAY_COLOR.brighter() : Color.WHITE);
		item.setBorder(new EmptyBorder(0, 0, 0, BORDER));
		// The buttons go under the name, which is high enough to stay in place when they show.
		name.setVerticalAlignment(JLabel.TOP);
		name.setBorder(new EmptyBorder(BORDER, 0, 0, 0));
		JPanel rest = new JPanel(new BorderLayout());
		rest.setOpaque(false);
		rest.add(name, BorderLayout.CENTER);
		rest.add(item, BorderLayout.EAST);
		rest.add(tools, BorderLayout.SOUTH);
		tile.setLayout(new BorderLayout(BORDER, 0));
		tile.add(new JLabel(new LookIcon(() -> look)), BorderLayout.WEST);
		tile.add(rest, BorderLayout.CENTER);
	}

	/**
	 * Buttons for the same, which show while the mouse is on a saved look.
	 *
	 * @param item makes way for them, in the same frame
	 */
	private JPanel tools(JButton tile, SavedLook look, JLabel item)
	{
		int across = looksAcross == LIST ? LIST_TOOLS : GRID_TOOLS;
		JPanel tools = new JPanel(new GridLayout(0, across))
		{
			@Override
			public void setVisible(boolean visible)
			{
				item.setVisible(!visible);
				super.setVisible(visible);
			}
		};
		int size = looksAcross == LIST ? LIST_TOOL_ICON : looksAcross == LARGEST ? LARGE_TOOL_ICON
			: looksAcross == SMALLEST ? SMALL_TOOL_ICON : TOOL_ICON;
		tools.setOpaque(false);
		tools.setVisible(false);
		((TipButton) tile).pill = tools;
		tools.add(bare(Icons.lock(size, look.locked()), look.locked() ? UNLOCK : LOCK, () -> looks.lock(look, !look.locked())));
		if (!look.main())
		{
			tools.add(bare(new GearIcon(() -> null, size, size), GEAR, () -> openGear(look)));
			tools.add(bare(Icons.eye(size, look.off()), look.off() ? TURN_ON : TURN_OFF, () -> looks.turn(look, look.off())));
			tools.add(bare(Icons.rename(size), RENAME, () -> rename(look)));
		}
		JButton replace = bare(Icons.replace(size), REPLACE, () -> replace(look));
		tabUpdates.add(() ->
		{
			boolean matches = look.equals(worn);
			replace.setEnabled(!matches);
			replace.setToolTipText(matches ? "Already matches your current look" : REPLACE);
		});
		tools.add(replace);
		if (!look.main())
		{
			tools.add(bare(Icons.delete(size), DELETE, () -> delete(look)));
		}
		int rows = (tools.getComponentCount() + across - 1) / across;
		tools.setPreferredSize(new Dimension(0, rows * (size + TOOL_EDGE * 2)));
		MouseAdapter hover = new MouseAdapter()
		{
			@Override
			public void mouseEntered(MouseEvent event)
			{
				show(event);
			}

			@Override
			public void mouseExited(MouseEvent event)
			{
				show(event);
			}

			private void show(MouseEvent event)
			{
				// Going from the picture to a button leaves one of them, but not the look.
				boolean on = tile.contains(SwingUtilities.convertPoint(event.getComponent(), event.getPoint(), tile));
				if (on || shownTools == tools)
				{
					showTools(on ? tools : null);
				}
			}
		};
		lookTools.add(tools);
		tile.addMouseListener(hover);
		for (Component tool : tools.getComponents())
		{
			tool.addMouseListener(hover);
		}
		return tools;
	}

	/** Shows the buttons of only this look, or of none. */
	private void showTools(@Nullable JPanel tools)
	{
		leaving.stop();
		if (shownTools != null && shownTools != tools)
		{
			setShown(shownTools, false);
		}
		shownTools = tools;
		if (tools != null)
		{
			setShown(tools, true);
		}
	}

	/** The look stays lit while the mouse is on one of its buttons. */
	private static void setShown(JPanel tools, boolean shown)
	{
		tools.setVisible(shown);
		tileOf(tools).getModel().setRollover(shown);
		tileOf(tools).repaint();
	}

	private static JButton tileOf(JPanel tools)
	{
		return (JButton) SwingUtilities.getAncestorOfClass(JButton.class, tools);
	}

	private void checkMouse()
	{
		leaving.stop();
		if (tileOf(shownTools).getMousePosition(true) != null)
		{
			leaving.start();
		}
		else
		{
			showTools(null);
		}
	}

	private SavedLook getGearLook()
	{
		return gearPage.getLook();
	}

	private void pickSet(SavedLook look, List<GearSets.GearSet> sets)
	{
		if (sets.isEmpty())
		{
			return;
		}
		Object set = JOptionPane.showInputDialog(this, "Show " + look.name() + " with this set:", "Add Gear Replacer set",
			JOptionPane.PLAIN_MESSAGE, null, sets.toArray(), sets.get(0));
		if (set != null)
		{
			importSet(look, (GearSets.GearSet) set);
		}
	}

	/** Adds a set's items to a look's gear, and shows that. */
	private void importSet(SavedLook look, GearSets.GearSet set)
	{
		gearSets.read(set, items ->
		{
			// The look or the panel may be gone by now.
			if (!open || looks.get(bodyB).stream().noneMatch(each -> each == look))
			{
				return;
			}
			looks.changeGear(() ->
			{
				// All of it, so a piece that other sets share isn't enough. Not if it never all shows at once.
				look.everySlot(look.hasGear() ? look.everySlot() : !set.isPartial());
				items.stream().filter(item -> !look.hasItem(item)).limit(Math.max(0, SavedLooks.MOST_GEAR - look.gearCount()))
					.collect(Collectors.toList()).forEach(look::toggle);
			});
			openGear(look);
		});
	}

	private void rename(SavedLook look)
	{
		Object name = JOptionPane.showInputDialog(this, "New name:", "Rename " + look.name(), JOptionPane.PLAIN_MESSAGE, null, null, look.name());
		String text = name == null ? "" : name.toString().trim();
		if (!text.isEmpty())
		{
			looks.rename(look, text.substring(0, Math.min(SavedLooks.LONGEST_NAME, text.length())));
		}
	}

	private void replace(SavedLook look)
	{
		if (isSure("Overwrite " + look.name() + " with your current look?"))
		{
			looks.replace(look, looks.worn(bodyB));
		}
	}

	private void delete(SavedLook look)
	{
		if (isSure("Delete " + look.name() + "?"))
		{
			looks.delete(look);
		}
	}

	private boolean isSure(String question)
	{
		return JOptionPane.showConfirmDialog(this, question, "Saved looks", JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION;
	}

	private void addSides()
	{
		JPanel sides = grid(EarringSide.values().length);
		for (EarringSide side : EarringSide.values())
		{
			JButton button = button(Text.titleCase(side), null, () -> config.earringSide() == side, () -> set("earringSide", side), tabUpdates);
			addReset(button, () -> reset("earringSide"));
			sides.add(button);
		}
		content.add(sides);
	}

	private void addSwitch(String name, ColourSetting setting)
	{
		addSwitch(name, setting.getSwitchKey(), () -> setting.isOn(config), to -> turn(setting, to));
	}

	private void addSwitch(String name, String key, BooleanSupplier on, Consumer<Boolean> action)
	{
		content.add(switchRow(name, on, action, () -> reset(key), tabUpdates));
	}

	/** A row with a switch, and a menu to reset it if it can be. */
	static JPanel switchRow(String name, BooleanSupplier on, Consumer<Boolean> action, @Nullable Runnable reset, List<Runnable> updates)
	{
		JPanel row = row(BORDER, label(name), PLAIN_ROW);
		JButton toggle = bare(Icons.toggle(), null, () -> action.accept(!on.getAsBoolean()));
		updates.add(() -> toggle.setSelected(on.getAsBoolean()));
		row.add(toggle, BorderLayout.EAST);
		onPress(row, () -> toggle.doClick(0));
		if (reset != null)
		{
			addReset(row, reset);
			addReset(toggle, reset);
		}
		return row;
	}

	/** The colours of the open tab's parts, and the sliders and buttons that change the chosen one. */
	private JPanel colours()
	{
		JPanel section = column();
		section.setBorder(new EmptyBorder(GAP, BORDER, BORDER, BORDER));
		shownColours.setBorder(DIVIDER);
		for (ColourSetting setting : ColourSetting.values())
		{
			colourRows.put(setting, colour(setting));
		}
		section.add(shownColours);
		section.add(slider("Hue", JagexColor.HUE_MAX, JagexColor::unpackHue,
			this::hueShown, step -> lightness() == 0 ? hueShown(step) : pack(step, saturation(), lightness())));
		section.add(slider("Saturation", JagexColor.SATURATION_MAX, JagexColor::unpackSaturation,
			step -> pack(hue(), step, lightness()), step -> pack(hue(), step, lightness())));
		section.add(slider("Lightness", JagexColor.LUMINANCE_MAX, JagexColor::unpackLuminance,
			step -> pack(hue(), saturation(), step), step -> pack(hue(), saturation(), step)));

		JPanel buttons = grid(3);
		buttons.add(button("Copy", null, () -> false, () ->
		{
			copied = colour;
			refresh();
		}, updates));
		JButton paste = button("Paste", null, () -> false, () -> pick(copied), updates);
		updates.add(() -> paste.setEnabled(copied != null));
		buttons.add(paste);
		buttons.add(button("Reset", null, () -> false, () ->
		{
			unsaved = false;
			colours.reset(selected);
		}, updates));
		section.add(buttons);
		return section;
	}

	/** A row with a colour in front of its name. */
	private static JPanel colourRow(JPanel swatch, JLabel name)
	{
		swatch.setBorder(SWATCH_EDGE);
		swatch.setPreferredSize(new Dimension(SWATCH, 0));
		JPanel row = row(COLOUR_GAP, name, PLAIN_COLOUR);
		row.add(swatch, BorderLayout.WEST);
		return row;
	}

	/** A row with something in the middle. */
	private static JPanel row(int gap, JLabel middle, Border border)
	{
		JPanel row = new Rounded.Box(new BorderLayout(gap, 0), ColorScheme.DARKER_GRAY_COLOR);
		// It gets its share of the width, but 0 would have none.
		row.setPreferredSize(new Dimension(1, ROW));
		row.setBorder(border);
		row.add(middle, BorderLayout.CENTER);
		return row;
	}

	/** A colour to choose, with a box to turn it on. */
	private JPanel colour(ColourSetting setting)
	{
		JLabel name = label(setting.getName());
		JPanel swatch = new Rounded.Box(null, null);
		JPanel row = colourRow(swatch, name);
		// The eyes have switches above them.
		boolean isEyes = Tab.EYES.colours.contains(setting);
		Runnable reset = isEyes ? () -> resetColour(setting) : () -> reset(setting);
		if (!isEyes)
		{
			JButton box = box(setting);
			addReset(box, reset);
			row.add(box, BorderLayout.EAST);
		}
		onPress(row, () -> choose(setting));
		addReset(row, reset);
		updates.add(() ->
		{
			boolean chosen = selected == setting;
			row.setBorder(chosen ? CHOSEN_COLOUR : PLAIN_COLOUR);
			row.setBackground(chosen ? CHOSEN_BACK : ColorScheme.DARKER_GRAY_COLOR);
			// Only the right eye while the left has its own.
			name.setText(setting.getLeftEye() != null && isUsed(setting.getLeftEye()) ? "Right eye" : setting.getName());
			name.setForeground(chosen ? Color.WHITE : ColorScheme.LIGHT_GRAY_COLOR);
			swatch.setBackground(bright(chosen ? colour : colours.get(setting)));
		});
		return row;
	}

	/**
	 * A slider for one part of the colour.
	 *
	 * @param part gives this part of a colour
	 * @param shown the colour to show for each step
	 * @param picked the colour that each step picks
	 */
	private JPanel slider(String name, int most, ToIntFunction<Short> part, IntUnaryOperator shown, IntUnaryOperator picked)
	{
		StepBar bar = new StepBar(most + 1, step -> bright(shown.applyAsInt(step)), step -> pick(picked.applyAsInt(step)));
		return slider(name, bar, () -> part.applyAsInt((short) colour), 0,
			() -> pick(picked.applyAsInt(part.applyAsInt((short) ColourSettings.getDefault(selected)))), updates);
	}

	/** Puts a name and the number above a slider, which starts at the least. */
	private static JPanel slider(String name, StepBar bar, IntSupplier value, int least, Runnable reset, List<Runnable> updates)
	{
		JLabel number = label("");
		JPanel slider = new JPanel(new BorderLayout());
		slider.setOpaque(false);
		slider.add(label(name), BorderLayout.WEST);
		slider.add(number, BorderLayout.EAST);
		slider.add(bar, BorderLayout.SOUTH);
		updates.add(() ->
		{
			number.setText(String.valueOf(value.getAsInt()));
			bar.setValue(value.getAsInt() - least);
		});
		addReset(slider, reset);
		addReset(bar, reset);
		return slider;
	}

	/** Puts the sliders on a colour. */
	private void choose(ColourSetting setting)
	{
		save();
		selected = setting;
		if (tab == Tab.EYES)
		{
			// Shows the head whose eyes change.
			inGame = setting == ColourSetting.WORLD_EYES || setting == ColourSetting.WORLD_LEFT_EYE;
		}
		refresh();
	}

	/** Turns a colour on or off. Turning it on also chooses it. */
	private void turn(ColourSetting setting, boolean to)
	{
		save();
		if (to && (setting == ColourSetting.LEFT_EYE || setting == ColourSetting.WORLD_LEFT_EYE))
		{
			colours.startLeftEye(setting);
		}
		set(setting.getSwitchKey(), setting.switched(to));
		if (to)
		{
			choose(setting);
		}
	}

	/** A box that turns a colour on or off. */
	private JButton box(ColourSetting setting)
	{
		JButton box = bare(Icons.box(), setting == ColourSetting.HAIR ? "Off is your own hair colour" : null,
			() -> turn(setting, !setting.isOn(config)));
		updates.add(() -> box.setSelected(setting.isOn(config)));
		return box;
	}

	/** A button that's only a picture. */
	private static JButton bare(Icon icon, @Nullable String tip, Runnable action)
	{
		JButton button = new TipButton(null, icon);
		button.setBorder(null);
		button.setToolTipText(tip);
		button.addActionListener(event -> action.run());
		return button;
	}

	/** Whether a colour can be picked. Eyes only have their own while they don't match the others. */
	private boolean isUsed(ColourSetting setting)
	{
		if (setting == ColourSetting.WORLD_LEFT_EYE && config.matchEyes())
		{
			return false;
		}
		return setting.compareTo(ColourSetting.EYES) <= 0 || setting.isOn(config);
	}

	private int hue()
	{
		return JagexColor.unpackHue((short) colour);
	}

	private int saturation()
	{
		return JagexColor.unpackSaturation((short) colour);
	}

	private int lightness()
	{
		return JagexColor.unpackLuminance((short) colour);
	}

	/** A hue as its slider shows it. Black gets this colour, as it would stay black in any other hue. */
	private int hueShown(int hue)
	{
		return pack(hue, Math.max(JagexColor.SATURATION_MAX / 2, saturation()), LIGHTNESS_SHOWN);
	}

	private static int pack(int hue, int saturation, int lightness)
	{
		return JagexColor.packHSL(hue, saturation, lightness) & 0xFFFF;
	}

	/** Changes the colour, saved a moment later so that dragging doesn't build a head for every step. */
	private void pick(int to)
	{
		colour = to;
		unsaved = true;
		if (!change.isRunning())
		{
			change.start();
		}
		refresh();
	}

	/** Saves a picked colour, and turns it on. */
	void save()
	{
		if (!unsaved)
		{
			return;
		}
		unsaved = false;
		ColourSetting setting = selected;
		colours.set(setting, colour);
		if (setting == ColourSetting.LEFT_EYE)
		{
			set(ColourSetting.EYES.getSwitchKey(), true);
		}
		if (!setting.isOn(config))
		{
			set(setting.getSwitchKey(), setting.switched(true));
		}
	}

	/** Puts colours back to their defaults, and turns them off. Accessories stay on. */
	private void reset(ColourSetting... settings)
	{
		for (ColourSetting setting : settings)
		{
			resetColour(setting);
			if (!Tab.EXTRAS.colours.contains(setting))
			{
				reset(setting.getSwitchKey());
			}
		}
	}

	private void resetColour(ColourSetting setting)
	{
		if (setting == selected)
		{
			unsaved = false;
		}
		colours.reset(setting);
	}

	/** Puts settings back to their defaults. */
	private void reset(String... keys)
	{
		// Saving a picked colour later would turn it on again.
		save();
		for (String key : keys)
		{
			configManager.unsetConfiguration(MakeoverApprenticeConfig.GROUP, key);
		}
		// RuneLite's settings page can't show one without a value.
		configManager.setDefaultConfiguration(config, false);
	}

	private void set(String key, Object value)
	{
		configManager.setConfiguration(MakeoverApprenticeConfig.GROUP, key, value);
	}

	static JPanel column()
	{
		return panel(new Column());
	}

	/** Rows below each other, without any space for hidden ones. */
	private static class Column extends GridLayout
	{
		private Column()
		{
			super(0, 1, 0, GAP);
		}

		@Override
		public Dimension preferredLayoutSize(Container of)
		{
			Insets edge = of.getInsets();
			int width = 0;
			int height = 0;
			for (Component row : of.getComponents())
			{
				if (row.isVisible())
				{
					Dimension size = row.getPreferredSize();
					width = Math.max(width, size.width);
					height += size.height + (height == 0 ? 0 : GAP);
				}
			}
			return new Dimension(width + edge.left + edge.right, height + edge.top + edge.bottom);
		}

		@Override
		public Dimension minimumLayoutSize(Container of)
		{
			return preferredLayoutSize(of);
		}

		@Override
		public void layoutContainer(Container of)
		{
			Insets edge = of.getInsets();
			int y = edge.top;
			for (Component row : of.getComponents())
			{
				if (row.isVisible())
				{
					int height = row.getPreferredSize().height;
					row.setBounds(edge.left, y, of.getWidth() - edge.left - edge.right, height);
					y += height + GAP;
				}
			}
		}
	}

	private static JPanel grid(int across)
	{
		return panel(new GridLayout(0, across, GAP, GAP));
	}

	private static JPanel panel(LayoutManager layout)
	{
		JPanel panel = new JPanel(layout);
		panel.setBackground(ColorScheme.DARK_GRAY_COLOR);
		return panel;
	}

	static JScrollPane scroll(JComponent inside)
	{
		JScrollPane scroll = new JScrollPane(inside, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED, ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
		scroll.setBorder(new EmptyBorder(0, 0, 0, 0));
		scroll.getViewport().setBackground(ColorScheme.DARK_GRAY_COLOR);
		scroll.getVerticalScrollBar().setUnitIncrement(SCROLL);
		return scroll;
	}

	/** The outline around the player. The rest of it shows while it's on. */
	private void addOutline()
	{
		addSection("Outline", "Reset the outline", () -> reset("outline", "outlineColour", "outlineWidth", "outlineFeather"));
		JPanel toggle = switchRow("Draw an outline", config::outline, on -> set("outline", on), () -> reset("outline"), tabUpdates);
		toggle.setToolTipText("<html>Turn off the Player Outline plugin<br>if you use this</html>");
		content.add(toggle);
		JPanel more = column();
		more.add(outlineColour());
		more.add(numberSlider("Width", "outlineWidth", 1, MOST_OUTLINE, config::outlineWidth));
		more.add(numberSlider("Feather", "outlineFeather", 0, MOST_FEATHER, config::outlineFeather));
		tabUpdates.add(() -> more.setVisible(config.outline()));
		content.add(more);
	}

	/** A row that opens RuneLite's colour picker, as this colour can be see-through. */
	private JPanel outlineColour()
	{
		JPanel swatch = new Rounded.Box(null, null);
		JPanel row = colourRow(swatch, label("Colour"));
		tabUpdates.add(() -> swatch.setBackground(config.outlineColour()));
		onPress(row, () ->
		{
			RuneliteColorPicker picker = colourPickers.create(this, config.outlineColour(), "Outline colour", false);
			picker.setLocationRelativeTo(row);
			picker.setOnColorChange(colour -> set("outlineColour", colour));
			picker.setVisible(true);
		});
		addReset(row, () -> reset("outlineColour"));
		return row;
	}

	/** A slider for a setting that's a number. */
	private JPanel numberSlider(String name, String key, int least, int most, IntSupplier value)
	{
		StepBar bar = new StepBar(most - least + 1, step -> ColorScheme.BRAND_ORANGE, step -> set(key, least + step))
		{
			@Override
			void paintBar(Graphics graphics, int top, int high, int middle)
			{
				Rounded.fill(graphics, ColorScheme.MEDIUM_GRAY_COLOR, 0, top, getWidth(), high, high);
				Rounded.fill(graphics, ColorScheme.BRAND_ORANGE, 0, top, middle, high, high);
			}
		};
		return slider(name, bar, value, least, () -> reset(key), tabUpdates);
	}

	/** The name of a section of the open tab, with a line above it. */
	private void addSection(String name, String tip, Runnable reset)
	{
		JPanel heading = heading(name, tip, reset);
		heading.setBorder(DIVIDER);
		content.add(heading);
	}

	/** A colour as it looks in the pictures. */
	private static Color bright(int colour)
	{
		return new Color(HeadPainter.rgb(colour, PictureColours.BRIGHTNESS));
	}

	private static JLabel label(String text)
	{
		JLabel label = new JLabel(text);
		label.setFont(FontManager.getRunescapeFont());
		label.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		return label;
	}

	static JLabel title(String text)
	{
		JLabel title = label(text);
		title.setFont(FontManager.getRunescapeBoldFont());
		title.setForeground(Color.WHITE);
		return title;
	}

	/** The name of a section, with a button that resets what's in it. */
	private static JPanel heading(String text, String tip, Runnable reset)
	{
		JButton button = bare(Icons.reset(), tip, reset);
		button.setPreferredSize(new Dimension(RESET, 0));
		JPanel heading = panel(new BorderLayout());
		heading.add(title(text), BorderLayout.CENTER);
		heading.add(button, BorderLayout.EAST);
		return heading;
	}

	/** Buttons side by side of which one is chosen. */
	static JPanel views()
	{
		JPanel views = new Rounded.Box(new GridLayout(1, 0, VIEWS_INSIDE, 0), ColorScheme.DARKER_GRAY_COLOR);
		views.setBorder(new EmptyBorder(VIEWS_INSIDE, VIEWS_INSIDE, VIEWS_INSIDE, VIEWS_INSIDE));
		return views;
	}

	/** One of those. */
	static JButton view(String text, @Nullable String tip, BooleanSupplier chosen, Runnable action, List<Runnable> updates)
	{
		TipButton view = button(text, null, chosen, action, updates);
		view.setToolTipText(tip);
		view.setBorders(PLAIN, PLAIN);
		view.chosenBack = ColorScheme.MEDIUM_GRAY_COLOR;
		return view;
	}

	/** Gives a part a menu for the right mouse button. */
	private static void addMenu(JComponent to, Supplier<JPopupMenu> menu)
	{
		to.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mouseReleased(MouseEvent event)
			{
				JPopupMenu shown = SwingUtilities.isRightMouseButton(event) ? menu.get() : null;
				if (shown != null)
				{
					shown.show(to, event.getX(), event.getY());
				}
			}
		});
	}

	private static void addReset(JComponent to, Runnable reset)
	{
		addMenu(to, () ->
		{
			JPopupMenu menu = new JPopupMenu();
			menu.add("Reset").addActionListener(event -> reset.run());
			return menu;
		});
	}

	/** Runs something when a row is clicked. */
	private static void onPress(JPanel row, Runnable action)
	{
		row.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mousePressed(MouseEvent event)
			{
				if (SwingUtilities.isLeftMouseButton(event))
				{
					action.run();
				}
			}
		});
	}

	/** A button that looks different while it's the one chosen, by an outline unless it gets other borders. */
	static TipButton button(@Nullable String text, @Nullable Icon icon, BooleanSupplier chosen, Runnable action, List<Runnable> updates)
	{
		TipButton button = new TipButton(text, icon);
		button.filled = true;
		button.setFont(FontManager.getRunescapeFont());
		button.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		button.setPreferredSize(new Dimension(0, BUTTON));
		button.addActionListener(event -> action.run());
		updates.add(() ->
		{
			// These draw the button again only when they change.
			button.chosen = chosen.getAsBoolean();
			button.setBorder(button.chosen ? button.chosenBorder : button.plainBorder);
			button.setForeground(button.chosen ? Color.WHITE : ColorScheme.LIGHT_GRAY_COLOR);
		});
		return button;
	}

	/** Everything in the panel, as high as the window unless that's too low. */
	private static class Whole extends JPanel implements Scrollable
	{
		private Whole()
		{
			super(new BorderLayout());
			setBackground(ColorScheme.DARK_GRAY_COLOR);
		}

		@Override
		public Dimension getPreferredScrollableViewportSize()
		{
			return getPreferredSize();
		}

		@Override
		public int getScrollableUnitIncrement(Rectangle shown, int orientation, int direction)
		{
			return SCROLL;
		}

		@Override
		public int getScrollableBlockIncrement(Rectangle shown, int orientation, int direction)
		{
			return shown.height;
		}

		@Override
		public boolean getScrollableTracksViewportWidth()
		{
			return true;
		}

		@Override
		public boolean getScrollableTracksViewportHeight()
		{
			return getParent().getHeight() > getPreferredSize().height;
		}
	}

	/**
	 * The picture of the head, or why there's none. Dragging turns it, the mouse wheel zooms, and a double click or
	 * the button in the corner puts both back. The one beside it stops and starts its animation, and the one in the other
	 * corner goes back a look.
	 */
	private static class Picture extends JComponent
	{
		private static final float FURTHEST = 0.4f;
		private static final float CLOSEST = 3;
		// For each notch of the wheel.
		private static final double ZOOM_STEP = 1.1;
		private static final int BUTTON = 26;
		// The light behind the head: how far down its middle is, how wide, and its colours from there out.
		private static final float LIGHT_DOWN = 0.45f;
		private static final float LIGHT_WIDE = 0.7f;
		private static final float[] LIGHT = {0, 1};
		private static final Color[] LIGHT_COLOURS = {new Color(72, 70, 66), new Color(26, 26, 26)};

		// That light, drawn once.
		private BufferedImage behind;
		private BufferedImage image;
		private String reason = "";
		private volatile int turn = HeadPreview.TURN;
		private volatile float closer = 1;
		private volatile boolean paused = true;
		private final JButton pause = bare(Icons.pause(), "Play", this::pause);
		// Where the mouse was.
		private int mouseX;

		private Picture()
		{
			setPreferredSize(new Dimension(HeadPreview.WIDTH, HeadPreview.HEIGHT));
			setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			MouseAdapter mouse = new MouseAdapter()
			{
				@Override
				public void mousePressed(MouseEvent event)
				{
					mouseX = event.getX();
					if (event.getClickCount() == 2)
					{
						reset();
					}
				}

				@Override
				public void mouseDragged(MouseEvent event)
				{
					// Half a turn from one side to the other.
					turn = Math.floorMod(turn - (event.getX() - mouseX) * HeadPreview.FULL_TURN / 2 / getWidth(), HeadPreview.FULL_TURN);
					mouseX = event.getX();
				}

				@Override
				public void mouseWheelMoved(MouseWheelEvent event)
				{
					closer = (float) Math.max(FURTHEST, Math.min(CLOSEST, closer * Math.pow(ZOOM_STEP, -event.getPreciseWheelRotation())));
				}
			};
			addMouseListener(mouse);
			addMouseMotionListener(mouse);
			addMouseWheelListener(mouse);

			JButton back = bare(Icons.reset(), "Reset the angle and zoom", this::reset);
			for (JButton button : new JButton[]{back, pause})
			{
				button.setPreferredSize(new Dimension(BUTTON, BUTTON));
			}
			pause.setSelected(true);
			setLayout(new BorderLayout());
			JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
			right.setOpaque(false);
			right.add(pause);
			right.add(back);
			add(right, BorderLayout.SOUTH);
		}

		/** Frees the memory for its pictures. */
		private void forget()
		{
			image = null;
			reason = "";
			behind = null;
		}

		private void reset()
		{
			turn = HeadPreview.TURN;
			closer = 1;
		}

		private void pause()
		{
			paused = !paused;
			pause.setSelected(paused);
			pause.setToolTipText(paused ? "Play" : "Pause");
		}

		/** The light behind the head. */
		private static BufferedImage light(int width, int height)
		{
			BufferedImage light = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
			Graphics2D graphics = light.createGraphics();
			graphics.setPaint(new RadialGradientPaint(width / 2f, height * LIGHT_DOWN, width * LIGHT_WIDE, LIGHT, LIGHT_COLOURS));
			graphics.fillRect(0, 0, width, height);
			graphics.dispose();
			return light;
		}

		@Override
		protected void paintComponent(Graphics graphics)
		{
			((Graphics2D) graphics).setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
			if (behind == null || behind.getWidth() != getWidth() || behind.getHeight() != getHeight())
			{
				behind = light(getWidth(), getHeight());
			}
			Rounded.fill(graphics, new TexturePaint(behind, new Rectangle(getWidth(), getHeight())), 0, 0, getWidth(), getHeight(), 2 * Rounded.CORNER);
			if (image != null)
			{
				graphics.drawImage(image, (getWidth() - HeadPreview.WIDTH) / 2, 0, HeadPreview.WIDTH, HeadPreview.HEIGHT, null);
				return;
			}
			graphics.setFont(FontManager.getRunescapeFont());
			graphics.setColor(ColorScheme.LIGHT_GRAY_COLOR);
			graphics.drawString(reason, (getWidth() - graphics.getFontMetrics().stringWidth(reason)) / 2, getHeight() / 2);
		}
	}

	/** The line under a tab, coloured while it's the open one. */
	@RequiredArgsConstructor
	private static class Underline extends AbstractBorder
	{
		@Nullable
		private final Color chosen;

		@Override
		public void paintBorder(Component on, Graphics graphics, int x, int y, int width, int height)
		{
			boolean hovered = on instanceof JButton && ((JButton) on).getModel().isRollover();
			graphics.setColor(chosen != null ? chosen : hovered ? ColorScheme.MEDIUM_GRAY_COLOR : ColorScheme.DARKER_GRAY_COLOR);
			graphics.fillRect(x, y + height - UNDERLINE, width, UNDERLINE);
		}

		@Override
		public Insets getBorderInsets(Component on, Insets insets)
		{
			insets.set(0, TAB_SIDE, UNDERLINE, TAB_SIDE);
			return insets;
		}
	}

	/** Where tooltips go: below the mouse, so they don't cover what it's on. */
	static Point tipPlace(MouseEvent event)
	{
		return new Point(event.getX(), event.getY() + TIP_BELOW);
	}

	/** A button whose tooltip goes away when the mouse moves, so it isn't in the way of a click on the next button. */
	static class TipButton extends JButton
	{
		// How much of its text a button that can't be used shows.
		private static final float FADED = 0.4f;

		private boolean filled;
		private boolean chosen;
		private Color chosenBack = CHOSEN_BACK;
		private Border plainBorder = PLAIN;
		private Border chosenBorder = CHOSEN;
		// What's in it that gets a dark background, up to this button's own edge.
		private JComponent pill;

		private TipButton(@Nullable String text, @Nullable Icon icon)
		{
			super(text, icon);
			setContentAreaFilled(false);
			// The keyboard stays with the game.
			setFocusable(false);
		}

		private void setBorders(Border plain, Border chosen)
		{
			plainBorder = plain;
			chosenBorder = chosen;
		}

		@Override
		protected void paintComponent(Graphics graphics)
		{
			if (filled)
			{
				Color back = chosen ? chosenBack : getModel().isRollover() && isEnabled() ? ColorScheme.DARKER_GRAY_HOVER_COLOR : getBackground();
				Rounded.fill(graphics, back, 0, 0, getWidth(), getHeight(), Rounded.CORNER);
			}
			Graphics2D copy = (Graphics2D) graphics.create();
			if (!isEnabled())
			{
				copy.setComposite(AlphaComposite.SrcOver.derive(FADED));
			}
			super.paintComponent(copy);
			copy.dispose();
			if (pill != null && pill.isVisible() && pill.getParent().isVisible())
			{
				Rectangle back = SwingUtilities.convertRectangle(pill.getParent(), pill.getBounds(), this);
				back.grow(getInsets().right, getInsets().bottom);
				Rounded.fill(graphics, TOOLS_BACK, back.x, back.y, back.width, back.height, Rounded.CORNER);
			}
		}

		@Override
		protected void processMouseMotionEvent(MouseEvent event)
		{
			hideTip(event);
			super.processMouseMotionEvent(event);
		}

		@Override
		protected void processMouseEvent(MouseEvent event)
		{
			if (event.getID() == MouseEvent.MOUSE_EXITED)
			{
				hideTip(event);
			}
			super.processMouseEvent(event);
		}

		@Override
		public Point getToolTipLocation(MouseEvent event)
		{
			return tipPlace(event);
		}

		/** Hides the tooltip as a click does. It shows again once the mouse is still. */
		private static void hideTip(MouseEvent event)
		{
			ToolTipManager.sharedInstance().mousePressed(event);
		}
	}

	/** The first item of a saved look's gear, or the icon of the head slot if it has none. */
	@RequiredArgsConstructor
	private class GearIcon implements Icon
	{
		private final Supplier<SavedLook> look;
		@Getter
		private final int iconWidth;
		@Getter
		private final int iconHeight;

		/** The picture, by item id or by sprite id below 0. */
		int key(@Nullable SavedLook of)
		{
			return of == null || !of.hasGear() ? -SpriteID.Wornicons.HEAD
				: of.gear().isEmpty() ? -GearPage.icon(of.slots().iterator().next())
				: of.gear().values().iterator().next().values().iterator().next();
		}

		@Override
		public void paintIcon(Component on, Graphics graphics, int x, int y)
		{
			SavedLook of = look.get();
			int key = key(of);
			BufferedImage picture = gearItems.picture(key);
			if (picture == null)
			{
				return;
			}
			if (of == null && key < 0 && on instanceof JButton && ((JButton) on).getModel().isRollover())
			{
				picture = GearItems.inColour(picture, Color.WHITE);
			}
			Graphics2D copy = (Graphics2D) graphics.create();
			copy.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
			if (of != null && of.off())
			{
				copy.setComposite(AlphaComposite.SrcOver.derive(OFF));
			}
			float scale = Math.min(ITEM_LARGER, Math.min((float) iconWidth / picture.getWidth(), (float) iconHeight / picture.getHeight()));
			int width = Math.round(picture.getWidth() * scale);
			int height = Math.round(picture.getHeight() * scale);
			copy.drawImage(picture, x + (iconWidth - width) / 2, y + (iconHeight - height) / 2, width, height, null);
			copy.dispose();
		}
	}

	/** A saved look's picture, or its name while it can't be drawn. */
	@RequiredArgsConstructor
	private class LookIcon implements Icon
	{
		private final Supplier<SavedLook> shown;

		@Override
		public void paintIcon(Component on, Graphics graphics, int x, int y)
		{
			SavedLook look = shown.get();
			if (look == null)
			{
				return;
			}
			BufferedImage picture = look.picture();
			if (picture != null)
			{
				Graphics2D copy = (Graphics2D) graphics.create();
				if (look.off())
				{
					copy.setComposite(AlphaComposite.SrcOver.derive(OFF));
				}
				copy.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
				Rounded.fill(copy, new TexturePaint(picture, new Rectangle(x, y, getIconWidth(), getIconHeight())),
					x, y, getIconWidth(), getIconHeight(), Rounded.CORNER);
				copy.dispose();
			}
			if (look == showing || look.off())
			{
				(look.off() ? Icons.eye(MARK, true) : look.locked() ? Icons.lock(MARK, true) : Icons.tick(MARK)).paintIcon(null, graphics, x + TOOL_EDGE, y + TOOL_EDGE);
			}
			if (looksAcross == LIST)
			{
				// The name and gear are next to it.
				return;
			}
			if (picture == null && look.unseen())
			{
				graphics.setFont(FontManager.getRunescapeSmallFont());
				graphics.setColor(ColorScheme.LIGHT_GRAY_COLOR);
				int wide = graphics.getFontMetrics().stringWidth(look.name());
				graphics.drawString(look.name(), x + Math.max(0, (getIconWidth() - wide) / 2), y + getIconHeight() / 2);
			}
			if (look.hasGear())
			{
				// Up to the item's own size.
				int wide = Math.min(Constants.ITEM_SPRITE_WIDTH, getIconWidth() * ITEM_WIDE / HeadPreview.SMALL);
				new GearIcon(() -> look, wide, wide * ITEM_HIGH / ITEM_WIDE).paintIcon(on, graphics, x + getIconWidth() - wide, y);
			}
		}

		@Override
		public int getIconWidth()
		{
			return getLookSize();
		}

		@Override
		public int getIconHeight()
		{
			return getLookSize();
		}
	}
}
