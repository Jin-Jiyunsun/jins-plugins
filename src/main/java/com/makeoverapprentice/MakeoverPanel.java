package com.makeoverapprentice;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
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
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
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
import javax.annotation.Nullable;
import javax.inject.Inject;
import javax.swing.BorderFactory;
import javax.swing.BoundedRangeModel;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.ScrollPaneConstants;
import javax.swing.Scrollable;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.ToolTipManager;
import javax.swing.border.AbstractBorder;
import javax.swing.border.Border;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import net.runelite.api.JagexColor;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.DynamicGridLayout;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.util.Text;

/**
 * The sidebar panel: a picture of the worn head, tabs with the styles of each part, and all the colours. It only changes the
 * plugin's settings, and follows them. All on the Swing thread.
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
	private static final int TAB_SIDE = 8;
	private static final int ROW = 36;
	private static final int COLOUR_GAP = 4;
	private static final int SWATCH_ABOVE = 9;
	private static final int SWATCH_BESIDE = 5;
	private static final int VIEWS_INSIDE = 3;
	private static final int UNDERLINE = 2;
	private static final int RESET = 24;
	private static final Color CHOSEN_BACK = new Color(50, 42, 30);

	// Shared, as a new border draws its button again even if it looks the same.
	private static final Border PLAIN = new Rounded.Outline(null);
	private static final Border CHOSEN = new Rounded.Outline(ColorScheme.BRAND_ORANGE);
	private static final Border PLAIN_TAB = new Underline(null);
	private static final Border CHOSEN_TAB = new Underline(ColorScheme.BRAND_ORANGE);
	// A line above a section.
	private static final Border DIVIDER = BorderFactory.createCompoundBorder(BorderFactory.createEmptyBorder(GAP, 0, 0, 0),
		BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, ColorScheme.MEDIUM_GRAY_COLOR),
			BorderFactory.createEmptyBorder(GAP, 0, 0, 0)));
	private static final Border ROW_INSIDE = BorderFactory.createEmptyBorder(GAP, BORDER, GAP, GAP);
	private static final Border PLAIN_ROW = BorderFactory.createCompoundBorder(PLAIN, ROW_INSIDE);
	private static final Border COLOUR_INSIDE = BorderFactory.createEmptyBorder(SWATCH_ABOVE, SWATCH_BESIDE, SWATCH_ABOVE, SWATCH_BESIDE);
	private static final Border SWATCH_EDGE = new Rounded.Outline(ColorScheme.MEDIUM_GRAY_COLOR);
	private static final Border PLAIN_COLOUR = BorderFactory.createCompoundBorder(PLAIN, COLOUR_INSIDE);
	private static final Border CHOSEN_COLOUR = BorderFactory.createCompoundBorder(CHOSEN, COLOUR_INSIDE);

	private enum Tab
	{
		HAIR(ColourSetting.HAIR, ColourSetting.DECORATIONS),
		BEARD(ColourSetting.HAIR, ColourSetting.DECORATIONS),
		EYES(ColourSetting.EYES, ColourSetting.WORLD_LEFT_EYE),
		ACCESSORIES(ColourSetting.GLASSES, ColourSetting.FACE_PAINT);

		private final Set<ColourSetting> colours;

		Tab(ColourSetting first, ColourSetting last)
		{
			colours = EnumSet.range(first, last);
		}
	}

	private final MakeoverApprenticeConfig config;
	private final ConfigManager configManager;
	private final ColourSettings colours;

	private final Picture picture = new Picture();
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
	// The colour that the sliders change, and what they're at.
	private ColourSetting selected = ColourSetting.HAIR;
	private final Map<ColourSetting, JPanel> colourRows = new EnumMap<>(ColourSetting.class);
	// Those of the open tab.
	private final JPanel shownColours = column();
	private int coloursHeight;
	private int colour;
	private boolean unsaved;
	// The skin and hair in the pictures, which are the character's once they're known.
	private int skin = HeadBuilder.BASE_SKIN;
	private int hair = PLAIN_HAIR;
	private PictureColours pictureColours;
	private Integer copied;

	@Inject
	MakeoverPanel(MakeoverApprenticeConfig config, ConfigManager configManager, ColourSettings colours)
	{
		super(false);
		this.config = config;
		this.configManager = configManager;
		this.colours = colours;
		change.setRepeats(false);
		setLayout(new BorderLayout());
		setBackground(ColorScheme.DARK_GRAY_COLOR);

		JPanel top = column();
		top.setBorder(BorderFactory.createEmptyBorder(BORDER, BORDER, BORDER, BORDER));
		JPanel heads = new Rounded.Box(new GridLayout(1, 0, VIEWS_INSIDE, 0), ColorScheme.DARKER_GRAY_COLOR);
		heads.setBorder(BorderFactory.createEmptyBorder(VIEWS_INSIDE, VIEWS_INSIDE, VIEWS_INSIDE, VIEWS_INSIDE));
		for (boolean each : new boolean[]{false, true})
		{
			TipButton view = button(each ? "In game" : "Dialogue", null, () -> inGame == each, () ->
			{
				inGame = each;
				refresh();
			}, updates);
			view.setBorders(PLAIN, PLAIN);
			view.chosenBack = ColorScheme.MEDIUM_GRAY_COLOR;
			heads.add(view);
		}
		top.add(heads);
		top.add(picture);
		JPanel tabs = panel(new GridBagLayout());
		for (Tab each : Tab.values())
		{
			TipButton open = button(Text.titleCase(each), null, () -> tab == each, () -> openTab(each), updates);
			open.setBorders(PLAIN_TAB, CHOSEN_TAB);
			open.filled = false;
			// As wide as its name.
			open.setBorder(PLAIN_TAB);
			open.setPreferredSize(null);
			open.setPreferredSize(new Dimension(open.getPreferredSize().width, BUTTON));
			tabs.add(open);
			// Beards are for body type A.
			updates.add(() -> open.setVisible(each != Tab.BEARD || !bodyB));
		}
		// The line goes on to the edge.
		JPanel rest = panel(null);
		rest.setBorder(PLAIN_TAB);
		GridBagConstraints wide = new GridBagConstraints();
		wide.weightx = 1;
		wide.fill = GridBagConstraints.BOTH;
		tabs.add(rest, wide);
		top.add(tabs);
		JPanel holder = new JPanel(new BorderLayout());
		holder.setBackground(ColorScheme.DARK_GRAY_COLOR);
		holder.setBorder(BorderFactory.createEmptyBorder(0, BORDER, 0, BORDER));
		// Keeps the rows at the top.
		holder.add(content, BorderLayout.NORTH);
		styles = scroll(holder);
		styles.setPreferredSize(new Dimension(0, LEAST));

		Whole whole = new Whole();
		whole.add(top, BorderLayout.NORTH);
		whole.add(styles, BorderLayout.CENTER);
		whole.add(colours(), BorderLayout.SOUTH);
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
		loggedOut.setBorder(BorderFactory.createEmptyBorder(LOGGED_OUT_BORDER, BORDER, LOGGED_OUT_BORDER, BORDER));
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
		open = false;
		picture.forget();
		pictures.forEach(StylePicture::forget);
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
			openTab(bodyB && tab == Tab.BEARD ? Tab.HAIR : tab);
		}
		showAll(true);
	}

	/** Leaves only a line that says to log in. */
	void logOut()
	{
		save();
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

	/** Shows the settings as they are now. */
	void refresh()
	{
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
		content.removeAll();
		tabUpdates.clear();
		pictures.clear();
		shownColours.removeAll();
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
			case HAIR:
				if (bodyB)
				{
					addPictures("hair_b", "headBodyTypeB", BodyTypeBHead.values(), BodyTypeBHead::getName, config::headBodyTypeB);
				}
				else
				{
					addPictures("hair_a", "headBodyTypeA", BodyTypeAHead.values(), BodyTypeAHead::getName, config::headBodyTypeA);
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
				addSwitch("Same as dialogue", config::matchEyes, on -> turn(ColourSetting.WORLD_EYES, !on));
				addEyes(ColourSetting.WORLD_EYES);
				break;
			default:
				content.add(heading("Glasses", "Reset the glasses", () -> reset("glasses", "glassesWithHelms")));
				addPictures("glasses", "glasses", Glasses.values(), Glasses::getName, config::glasses);
				addSwitch("Keep glasses with helms", config::glassesWithHelms, on -> set("glassesWithHelms", on));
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
		addSwitch(more, "Heterochromia", () -> left.isOn(config), to -> turn(left, to));
		more.add(pair);
		content.add(more);
		tabUpdates.add(() ->
		{
			more.setVisible(isUsed(eyes));
			if (isUsed(left) != (pair.getComponentCount() > 1))
			{
				if (isUsed(left))
				{
					pair.add(colourRows.get(left));
				}
				else
				{
					pair.remove(colourRows.get(left));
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
			tile.setPreferredSize(new Dimension(TILE, TILE));
			tiles.add(tile);
		}
		content.add(tiles);
	}

	private void addSides()
	{
		JPanel sides = grid(EarringSide.values().length);
		for (EarringSide side : EarringSide.values())
		{
			sides.add(button(Text.titleCase(side), null, () -> config.earringSide() == side, () -> set("earringSide", side), tabUpdates));
		}
		content.add(sides);
	}

	private void addSwitch(String name, ColourSetting setting)
	{
		addSwitch(name, () -> setting.isOn(config), to -> turn(setting, to));
	}

	private void addSwitch(String name, BooleanSupplier on, Consumer<Boolean> action)
	{
		addSwitch(content, name, on, action);
	}

	private void addSwitch(JPanel to, String name, BooleanSupplier on, Consumer<Boolean> action)
	{
		JPanel row = new Rounded.Box(new BorderLayout(BORDER, 0), ColorScheme.DARKER_GRAY_COLOR);
		// The layout shares out the width by the preferred ones, so it can't be 0.
		row.setPreferredSize(new Dimension(HeadPreview.WIDTH, ROW));
		row.setBorder(PLAIN_ROW);
		row.add(label(name), BorderLayout.CENTER);
		JButton toggle = bare(new SwitchIcon());
		toggle.addActionListener(event -> action.accept(!on.getAsBoolean()));
		tabUpdates.add(() -> toggle.setSelected(on.getAsBoolean()));
		row.add(toggle, BorderLayout.EAST);
		onPress(row, () -> toggle.doClick(0));
		to.add(row);
	}

	/** The colours of the open tab's parts, and the sliders and buttons that change the chosen one. */
	private JPanel colours()
	{
		JPanel section = column();
		section.setBorder(BorderFactory.createEmptyBorder(GAP, BORDER, BORDER, BORDER));
		shownColours.setBorder(DIVIDER);
		for (ColourSetting setting : ColourSetting.values())
		{
			colourRows.put(setting, colour(setting));
		}
		section.add(shownColours);
		section.add(slider("Hue", JagexColor.HUE_MAX, this::hue,
			this::hueShown, step -> lightness() == 0 ? hueShown(step) : pack(step, saturation(), lightness())));
		section.add(slider("Saturation", JagexColor.SATURATION_MAX, this::saturation,
			step -> pack(hue(), step, lightness()), step -> pack(hue(), step, lightness())));
		section.add(slider("Lightness", JagexColor.LUMINANCE_MAX, this::lightness,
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

	/** A colour to choose, with a box to turn it on. */
	private JPanel colour(ColourSetting setting)
	{
		JLabel name = label(setting.getName());
		JPanel row = new Rounded.Box(new BorderLayout(COLOUR_GAP, 0), ColorScheme.DARKER_GRAY_COLOR);
		// It gets its share of the width, but 0 would have none.
		row.setPreferredSize(new Dimension(1, ROW));
		JPanel swatch = new Rounded.Box(null, null);
		swatch.setBorder(SWATCH_EDGE);
		swatch.setPreferredSize(new Dimension(SWATCH, 0));
		row.add(swatch, BorderLayout.WEST);
		row.add(name, BorderLayout.CENTER);
		// The eyes have switches above them.
		if (!Tab.EYES.colours.contains(setting))
		{
			row.add(box(setting), BorderLayout.EAST);
		}
		onPress(row, () -> choose(setting));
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
	 * @param shown the colour to show for each step
	 * @param picked the colour that each step picks
	 */
	private JPanel slider(String name, int most, IntSupplier value, IntUnaryOperator shown, IntUnaryOperator picked)
	{
		JLabel number = label("");
		StepBar bar = new StepBar(most + 1, step -> bright(shown.applyAsInt(step)), step -> pick(picked.applyAsInt(step)));
		JPanel slider = new JPanel(new BorderLayout());
		slider.setOpaque(false);
		slider.add(label(name), BorderLayout.WEST);
		slider.add(number, BorderLayout.EAST);
		slider.add(bar, BorderLayout.SOUTH);
		updates.add(() ->
		{
			number.setText(String.valueOf(value.getAsInt()));
			bar.setValue(value.getAsInt());
		});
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
		JButton box = bare(new BoxIcon());
		box.addActionListener(event -> turn(setting, !setting.isOn(config)));
		if (setting == ColourSetting.HAIR)
		{
			box.setToolTipText("Off is your own hair colour");
		}
		updates.add(() -> box.setSelected(setting.isOn(config)));
		return box;
	}

	/** A button that's only a picture. */
	private static JButton bare(Icon icon)
	{
		JButton button = new TipButton(null, icon);
		button.setBorder(null);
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
			if (setting == selected)
			{
				unsaved = false;
			}
			colours.reset(setting);
			if (!Tab.ACCESSORIES.colours.contains(setting))
			{
				reset(setting.getSwitchKey());
			}
		}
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
	}

	private void set(String key, Object value)
	{
		configManager.setConfiguration(MakeoverApprenticeConfig.GROUP, key, value);
	}

	private static JPanel column()
	{
		return panel(new DynamicGridLayout(0, 1, 0, GAP));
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

	private static JScrollPane scroll(JComponent inside)
	{
		JScrollPane scroll = new JScrollPane(inside, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED, ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
		scroll.setBorder(BorderFactory.createEmptyBorder());
		scroll.getViewport().setBackground(ColorScheme.DARK_GRAY_COLOR);
		scroll.getVerticalScrollBar().setUnitIncrement(SCROLL);
		return scroll;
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

	/** The name of a section, with a button that resets what's in it. */
	private static JPanel heading(String text, String tip, Runnable reset)
	{
		JLabel label = label(text);
		label.setFont(FontManager.getRunescapeBoldFont());
		label.setForeground(Color.WHITE);
		JButton button = bare(new ResetIcon());
		button.setToolTipText(tip);
		button.setPreferredSize(new Dimension(RESET, 0));
		button.addActionListener(event -> reset.run());
		JPanel heading = panel(new BorderLayout());
		heading.add(label, BorderLayout.CENTER);
		heading.add(button, BorderLayout.EAST);
		return heading;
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
	private static TipButton button(@Nullable String text, @Nullable Icon icon, BooleanSupplier chosen, Runnable action, List<Runnable> updates)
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
	 * the button in the corner puts both back. The one beside it stops and starts its animation.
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
		private final JButton pause = bare(new PauseIcon());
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

			JButton back = bare(new ResetIcon());
			back.setToolTipText("Reset the angle and zoom");
			back.setPreferredSize(new Dimension(BUTTON, BUTTON));
			back.addActionListener(event -> reset());
			pause.setToolTipText("Play");
			pause.setSelected(true);
			pause.setPreferredSize(new Dimension(BUTTON, BUTTON));
			pause.addActionListener(event ->
			{
				paused = !paused;
				pause.setSelected(paused);
				pause.setToolTipText(paused ? "Play" : "Pause");
			});
			setLayout(new BorderLayout());
			JPanel bottom = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
			bottom.setOpaque(false);
			bottom.add(pause);
			bottom.add(back);
			add(bottom, BorderLayout.SOUTH);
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

	/** A button whose tooltip goes away when the mouse moves, so it isn't in the way of a click on the next button. */
	private static class TipButton extends JButton
	{
		// How far the tooltip is below the mouse.
		private static final int TIP_BELOW = 36;

		// How much of its text a button that can't be used shows.
		private static final float FADED = 0.4f;

		private boolean filled;
		private boolean chosen;
		private Color chosenBack = CHOSEN_BACK;
		private Border plainBorder = PLAIN;
		private Border chosenBorder = CHOSEN;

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
			return new Point(event.getX(), event.getY() + TIP_BELOW);
		}

		/** Hides the tooltip as a click does. It shows again once the mouse is still. */
		private static void hideTip(MouseEvent event)
		{
			ToolTipManager.sharedInstance().mousePressed(event);
		}
	}

	/** A box with a tick while its button is selected. */
	private static class BoxIcon extends SmoothIcon
	{
		private static final int SIZE = 14;
		private static final int[] TICK_X = {3, 6, 11};
		private static final int[] TICK_Y = {7, 10, 4};

		private BoxIcon()
		{
			super(SIZE, SIZE);
		}

		@Override
		void paint(JButton box, Graphics2D graphics)
		{
			graphics.setColor(box.isSelected() ? ColorScheme.BRAND_ORANGE : ColorScheme.MEDIUM_GRAY_COLOR);
			graphics.fillRoundRect(0, 0, SIZE, SIZE, Rounded.CORNER / 2, Rounded.CORNER / 2);
			if (box.isSelected())
			{
				graphics.setColor(Color.WHITE);
				graphics.setStroke(new BasicStroke(2, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
				graphics.drawPolyline(TICK_X, TICK_Y, TICK_X.length);
			}
			else
			{
				graphics.setColor(ColorScheme.DARKER_GRAY_COLOR);
				graphics.fillRoundRect(1, 1, SIZE - 2, SIZE - 2, Rounded.CORNER / 2, Rounded.CORNER / 2);
			}
		}
	}

	/** A switch, to the right and coloured while its button is selected. */
	private static class SwitchIcon extends SmoothIcon
	{
		private static final int WIDE = 32;
		private static final int HIGH = 18;
		private static final int EDGE = 2;

		private SwitchIcon()
		{
			super(WIDE, HIGH);
		}

		@Override
		void paint(JButton button, Graphics2D graphics)
		{
			boolean on = button.isSelected();
			graphics.setColor(on ? ColorScheme.BRAND_ORANGE : ColorScheme.MEDIUM_GRAY_COLOR);
			graphics.fillRoundRect(0, 0, WIDE, HIGH, HIGH, HIGH);
			graphics.setColor(on || button.getModel().isRollover() ? Color.WHITE : ColorScheme.LIGHT_GRAY_COLOR);
			int knob = HIGH - 2 * EDGE;
			graphics.fillOval(on ? WIDE - EDGE - knob : EDGE, EDGE, knob, knob);
		}
	}

	/** An icon drawn with smooth edges from its own corner. */
	@RequiredArgsConstructor
	@Getter
	private abstract static class SmoothIcon implements Icon
	{
		private final int iconWidth;
		private final int iconHeight;

		/** Draws it, in a lighter colour under the mouse unless it sets its own. */
		abstract void paint(JButton button, Graphics2D graphics);

		@Override
		public void paintIcon(Component on, Graphics graphics, int x, int y)
		{
			Graphics2D copy = Rounded.smooth(graphics);
			copy.translate(x, y);
			JButton button = (JButton) on;
			copy.setColor(button.getModel().isRollover() ? Color.WHITE : ColorScheme.LIGHT_GRAY_COLOR);
			paint(button, copy);
			copy.dispose();
		}
	}

	/** Two bars, or a triangle while its button is selected, lighter under the mouse. */
	private static class PauseIcon extends SmoothIcon
	{
		private static final int SIZE = 12;
		private static final int BAR = 4;

		private PauseIcon()
		{
			super(SIZE, SIZE);
		}

		@Override
		void paint(JButton button, Graphics2D graphics)
		{
			if (button.isSelected())
			{
				graphics.fillPolygon(new int[]{1, SIZE, 1}, new int[]{0, SIZE / 2, SIZE}, 3);
				return;
			}
			graphics.fillRect(0, 0, BAR, SIZE);
			graphics.fillRect(SIZE - BAR, 0, BAR, SIZE);
		}
	}

	/** An arrow that goes back round in a circle, lighter under the mouse. */
	private static class ResetIcon extends SmoothIcon
	{
		private static final int SIZE = 14;
		// Where the arrow starts and how far it goes round, in degrees, and the size of its point.
		private static final int START = 225;
		private static final int ROUND = 270;
		private static final int POINT = 4;

		private ResetIcon()
		{
			super(SIZE, SIZE);
		}

		@Override
		void paint(JButton button, Graphics2D graphics)
		{
			graphics.setStroke(new BasicStroke(2, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER));
			graphics.translate(SIZE / 2, SIZE / 2);
			int radius = SIZE / 2 - 2;
			graphics.drawArc(-radius, -radius, radius * 2, radius * 2, START, ROUND);
			graphics.rotate(-Math.toRadians(START + ROUND));
			graphics.fillPolygon(new int[]{radius - POINT, radius + POINT, radius}, new int[]{0, 0, -POINT - 1}, 3);
		}
	}
}
