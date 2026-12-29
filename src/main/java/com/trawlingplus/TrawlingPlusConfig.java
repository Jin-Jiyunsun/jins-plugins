package com.trawlingplus;

import java.awt.Color;
import net.runelite.client.config.Alpha;
import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.ConfigSection;
import net.runelite.client.config.Notification;
import net.runelite.client.config.Range;
import net.runelite.client.config.Units;

@ConfigGroup(TrawlingPlusConfig.GROUP)
public interface TrawlingPlusConfig extends Config
{
	String GROUP = "trawling-plus";
	String SMOOTHING_KEY = "routeSmoothing";
	String TIMER_BAR_KEY = "showTimerBar";
	String HUD_ON_OTHER_BOATS_KEY = "hudOnOtherBoats";
	String BOOK_RESOURCE_PACKS_KEY = "bookResourcePacks";

	int MIN_ANIMATION_SECONDS = 3;
	int MAX_ANIMATION_SECONDS = 10;

	int MAX_STOPS_AHEAD = 5;

	int MIN_ARROW_SPACING = 3;
	int MAX_ARROW_SPACING = 15;

	int MIN_ARROW_SCALE = 50;
	int MAX_ARROW_SCALE = 150;

	// Longest warning before a shoal leaves its stop, in seconds. The shortest stop known is about 42.
	int MAX_LEAVING_SECONDS = 30;

	@ConfigSection(
		name = "Maps",
		description = "Routes and shoals on the minimap and world map,<br>and where the shoal you last trawled likely is",
		position = 6
	)
	String mapsSection = "maps";

	@ConfigSection(
		name = "Route line",
		description = "The line each shoal swims along",
		position = 8
	)
	String routeLineSection = "routeLine";

	@ConfigSection(
		name = "Direction arrows",
		description = "Arrows showing which way shoals swim",
		position = 12
	)
	String directionArrowsSection = "directionArrows";

	@ConfigSection(
		name = "Stops",
		description = "Where shoals stop along their routes",
		position = 18
	)
	String stopsSection = "stops";

	@ConfigSection(
		name = "Shoal heading arrow",
		description = "The arrow marking each shoal on its route",
		position = 24
	)
	String headingArrowSection = "headingArrow";

	@ConfigSection(
		name = "Fishable area",
		description = "The water a shoal can be fished from",
		position = 28
	)
	String areaSection = "fishableArea";

	@ConfigSection(
		name = "Heads up display",
		description = "What is shown on your own boat, at the helm",
		position = 35
	)
	String hudSection = "headsUpDisplay";

	@ConfigSection(
		name = "Depth colours",
		description = "Colours for each depth, used at the helm and on<br>the side panel",
		position = 60
	)
	String depthSection = "shoalDepth";

	@ConfigSection(
		name = "Fish",
		description = "Which fish's routes and shoals to show",
		position = 64
	)
	String fishSection = "fish";

	@ConfigSection(
		name = "Side panel",
		description = "Marks on the trawling nets in the sailing side panel",
		position = 51
	)
	String sidePanelSection = "sidePanel";

	@ConfigSection(
		name = "Net highlights",
		description = "Outlines on the trawling nets that need you",
		position = 54
	)
	String netHighlightSection = "netHighlights";

	@ConfigSection(
		name = "Notifications",
		description = "Alerts for the nets, the hold and the shoal",
		position = 55
	)
	String notificationsSection = "notifications";

	@ConfigSection(
		name = "Ocean encounters",
		description = "Outlines and alerts for what surfaces around<br>a moving boat",
		position = 58
	)
	String encountersSection = "oceanEncounters";

	@ConfigSection(
		name = "Info boxes",
		description = "Counts of fish shown as info boxes",
		position = 71
	)
	String infoBoxSection = "infoBoxes";

	@ConfigSection(
		name = "Trawling log",
		description = "The book of catches and statistics opened<br>from the cargo hold",
		position = 75
	)
	String trawlingLogSection = "trawlingLog";

	/**
	 * The lowest lost crate to outline and notify of, by the wood it is made of. In the order of the crates
	 * themselves.
	 */
	enum CrateTier
	{
		WOODEN("Wooden"),
		OAK("Oak"),
		TEAK("Teak"),
		MAHOGANY("Mahogany"),
		CAMPHOR("Camphor"),
		IRONWOOD("Ironwood");

		private final String name;

		CrateTier(String name)
		{
			this.name = name;
		}

		@Override
		public String toString()
		{
			return name;
		}
	}

	/**
	 * The lowest lost casket to outline and notify of, by the clue tier inside. In the order of the caskets
	 * themselves.
	 */
	enum CasketTier
	{
		BEGINNER("Beginner"),
		EASY("Easy"),
		MEDIUM("Medium"),
		HARD("Hard"),
		ELITE("Elite"),
		MASTER("Master");

		private final String name;

		CasketTier(String name)
		{
			this.name = name;
		}

		@Override
		public String toString()
		{
			return name;
		}
	}

	enum LineThickness
	{
		THIN("Thin", 1),
		MEDIUM("Medium", 2),
		THICK("Thick", 3);

		private final String name;
		private final int pixels;

		LineThickness(String name, int pixels)
		{
			this.name = name;
			this.pixels = pixels;
		}

		/**
		 * How wide a line this is drawn, in pixels.
		 */
		int pixels()
		{
			return pixels;
		}

		@Override
		public String toString()
		{
			return name;
		}
	}

	enum Smoothing
	{
		NONE("None"),
		LIGHT("Light"),
		HEAVY("Heavy");

		private final String name;

		Smoothing(String name)
		{
			this.name = name;
		}

		@Override
		public String toString()
		{
			return name;
		}
	}

	enum ShowOnMaps
	{
		OFF("Off"),
		MINIMAP("Minimap"),
		WORLD_MAP("World"),
		BOTH("Both");

		private final String name;

		ShowOnMaps(String name)
		{
			this.name = name;
		}

		@Override
		public String toString()
		{
			return name;
		}
	}

	enum ShowDanger
	{
		OFF("Off"),
		ROUTE("Route"),
		MAPS("Maps"),
		BOTH("Both");

		private final String name;

		ShowDanger(String name)
		{
			this.name = name;
		}

		boolean onRoute()
		{
			return this == ROUTE || this == BOTH;
		}

		boolean onMaps()
		{
			return this == MAPS || this == BOTH;
		}

		@Override
		public String toString()
		{
			return name;
		}
	}

	enum ShowGuides
	{
		ALWAYS("Always"),
		WITH_NETS("Nets only");

		private final String name;

		ShowGuides(String name)
		{
			this.name = name;
		}

		@Override
		public String toString()
		{
			return name;
		}
	}

	enum RouteDisplay
	{
		WHOLE_ROUTE("Whole route"),
		NEXT_STOP("Next stops");

		private final String name;

		RouteDisplay(String name)
		{
			this.name = name;
		}

		@Override
		public String toString()
		{
			return name;
		}
	}

	enum HudPosition
	{
		HELM("Helm"),
		BOW("Bow"),
		SAILS("Sails"),
		SHOAL("Shoal");

		private final String name;

		HudPosition(String name)
		{
			this.name = name;
		}

		@Override
		public String toString()
		{
			return name;
		}
	}

	enum ArrowStyle
	{
		FLAT("Flat"),
		STANDING("Standing"),
		FACING("Facing camera");

		private final String name;

		ArrowStyle(String name)
		{
			this.name = name;
		}

		@Override
		public String toString()
		{
			return name;
		}
	}

	enum FishableShape
	{
		SQUARE("Square"),
		CIRCLE("Circle");

		private final String name;

		FishableShape(String name)
		{
			this.name = name;
		}

		@Override
		public String toString()
		{
			return name;
		}
	}

	@ConfigItem(
		keyName = "showGuides",
		name = "Show guides",
		description = "When to show routes, the heads up display and<br>side panel marks.<br><b>Always</b>: shows whether or not the boat has nets.<br><b>Nets only</b>: only shows if the boat has nets fitted.",
		position = 0
	)
	default ShowGuides showGuides()
	{
		return ShowGuides.WITH_NETS;
	}

	@ConfigItem(
		keyName = "showOnMaps",
		name = "Show on maps",
		description = "Which maps to show routes and shoals on.",
		position = 89,
		section = mapsSection
	)
	default ShowOnMaps showOnMaps()
	{
		return ShowOnMaps.WORLD_MAP;
	}

	@ConfigItem(
		keyName = "showDanger",
		name = "Show danger",
		description = "Where to draw stretches of route near sea<br>creatures that attack boats in red.<br><b>Route</b>: on the route line in the water.<br><b>Maps</b>: on the maps shown, with skulls on<br>the world map.",
		position = 90,
		section = mapsSection
	)
	default ShowDanger showDanger()
	{
		return ShowDanger.BOTH;
	}

	@ConfigItem(
		keyName = "routeDisplay",
		name = "Route display",
		description = "How much of the route to show.<br><b>Whole route</b>: the entire route nearest your boat.<br><b>Next stops</b>: from the shoal to its next few stops.",
		position = 1
	)
	default RouteDisplay routeDisplay()
	{
		return RouteDisplay.WHOLE_ROUTE;
	}

	@Range(
		min = 1,
		max = MAX_STOPS_AHEAD
	)
	@ConfigItem(
		keyName = "stopsAhead",
		name = "Stops ahead",
		description = "How many stops ahead of the shoal to show<br>with Next stops.",
		position = 2
	)
	default int stopsAhead()
	{
		return 1;
	}

	@ConfigItem(
		keyName = "revealNextSection",
		name = "Animate next section",
		description = "Animate the shoal's route to its next stop.",
		position = 3
	)
	default boolean revealNextSection()
	{
		return true;
	}

	@Range(
		min = MIN_ANIMATION_SECONDS,
		max = MAX_ANIMATION_SECONDS
	)
	@Units(Units.SECONDS)
	@ConfigItem(
		keyName = "animationDuration",
		name = "Animation duration",
		description = "How long the animation takes.",
		position = 4
	)
	default int animationDuration()
	{
		return 6;
	}

	@ConfigItem(
		keyName = "clearAroundBoat",
		name = "Clear around boat",
		description = "Hide the route line, direction arrows and stops<br>under your boat.",
		position = 5
	)
	default boolean clearAroundBoat()
	{
		return true;
	}

	@ConfigItem(
		keyName = "showRouteLine",
		name = "Show",
		description = "Show the route as a line on the water.",
		position = 8,
		section = routeLineSection
	)
	default boolean showRouteLine()
	{
		return true;
	}

	@Alpha
	@ConfigItem(
		keyName = "routeColour",
		name = "Colour",
		description = "Colour of the route line.",
		position = 9,
		section = routeLineSection
	)
	default Color routeColour()
	{
		return new Color(0, 200, 255, 200);
	}

	@ConfigItem(
		keyName = "dangerColour",
		name = "Danger",
		description = "Colour of stretches of route near sea<br>creatures that attack boats, where Show<br>danger draws them. As see-through as Colour.",
		position = 10,
		section = routeLineSection
	)
	default Color dangerColour()
	{
		return new Color(230, 40, 40);
	}

	@ConfigItem(
		keyName = "routeLineThickness",
		name = "Thickness",
		description = "Thickness of the route line.",
		position = 11,
		section = routeLineSection
	)
	default LineThickness routeLineThickness()
	{
		return LineThickness.MEDIUM;
	}

	@ConfigItem(
		keyName = SMOOTHING_KEY,
		name = "Smoothing",
		description = "How much to round off the route's corners.<br><b>None</b>: straight lines between points.<br><b>Light</b>: gently rounded corners.<br><b>Heavy</b>: the smoothest curves.",
		position = 12,
		section = routeLineSection
	)
	default Smoothing routeSmoothing()
	{
		return Smoothing.LIGHT;
	}

	@ConfigItem(
		keyName = "showDirectionArrows",
		name = "Show",
		description = "Show arrows along the route. They point the way<br>the shoals swim.",
		position = 13,
		section = directionArrowsSection
	)
	default boolean showDirectionArrows()
	{
		return true;
	}

	@ConfigItem(
		keyName = "arrowStyle",
		name = "Style",
		description = "How the arrows on the water are drawn.<br><b>Flat</b>: lying on the water.<br><b>Standing</b>: standing up along the route.<br><b>Facing camera</b>: standing up, turned to face you.",
		position = 14,
		section = directionArrowsSection
	)
	default ArrowStyle arrowStyle()
	{
		return ArrowStyle.FACING;
	}

	@Range(
		min = MIN_ARROW_SPACING,
		max = MAX_ARROW_SPACING
	)
	@Units(" tiles")
	@ConfigItem(
		keyName = "directionArrowSpacing",
		name = "Spacing",
		description = "Distance between direction arrows.",
		position = 15,
		section = directionArrowsSection
	)
	default int directionArrowSpacing()
	{
		return 15;
	}

	@Range(
		min = MIN_ARROW_SCALE,
		max = MAX_ARROW_SCALE
	)
	@Units(Units.PERCENT)
	@ConfigItem(
		keyName = "directionArrowScale",
		name = "Scaling",
		description = "Size of the direction arrows.",
		position = 16,
		section = directionArrowsSection
	)
	default int directionArrowScale()
	{
		return 100;
	}

	@Alpha
	@ConfigItem(
		keyName = "directionArrowColour",
		name = "Colour",
		description = "Colour of the direction arrows.",
		position = 17,
		section = directionArrowsSection
	)
	default Color directionArrowColour()
	{
		return new Color(0, 200, 255);
	}

	@ConfigItem(
		keyName = "showShoalHeadingArrow",
		name = "Show",
		description = "Show which way the shoal is heading, as an arrow.",
		position = 25,
		section = headingArrowSection
	)
	default boolean showShoalHeadingArrow()
	{
		return true;
	}

	@Range(
		min = MIN_ARROW_SCALE,
		max = MAX_ARROW_SCALE
	)
	@Units(Units.PERCENT)
	@ConfigItem(
		keyName = "shoalHeadingArrowScale",
		name = "Scaling",
		description = "Size of the shoal heading arrow.",
		position = 26,
		section = headingArrowSection
	)
	default int shoalHeadingArrowScale()
	{
		return 100;
	}

	@Alpha
	@ConfigItem(
		keyName = "shoalHeadingArrowColour",
		name = "Colour",
		description = "Colour of the shoal heading arrow, and of shoals<br>on the maps and the predicted arrow.",
		position = 27,
		section = headingArrowSection
	)
	default Color shoalHeadingArrowColour()
	{
		return new Color(255, 221, 0);
	}

	@ConfigItem(
		keyName = "showStops",
		name = "Show",
		description = "Show where the shoals stop. The next stop<br>is highlighted.",
		position = 19,
		section = stopsSection
	)
	default boolean showStops()
	{
		return true;
	}

	@ConfigItem(
		keyName = "stopShape",
		name = "Shape",
		description = "The shape the stops are displayed as.",
		position = 20,
		section = stopsSection
	)
	default FishableShape stopShape()
	{
		return FishableShape.SQUARE;
	}

	@Alpha
	@ConfigItem(
		keyName = "stopColour",
		name = "Colour",
		description = "Colour of the stops.",
		position = 21,
		section = stopsSection
	)
	default Color stopColour()
	{
		return new Color(255, 255, 255, 225);
	}

	@Alpha
	@ConfigItem(
		keyName = "nextStopColour",
		name = "Next stop colour",
		description = "Colour of the next stop.",
		position = 22,
		section = stopsSection
	)
	default Color nextStopColour()
	{
		return new Color(255, 221, 0, 225);
	}

	@ConfigItem(
		keyName = "stopThickness",
		name = "Thickness",
		description = "Thickness of the stop outlines.",
		position = 23,
		section = stopsSection
	)
	default LineThickness stopThickness()
	{
		return LineThickness.MEDIUM;
	}

	@ConfigItem(
		keyName = "showHeadsUpDisplay",
		name = "Show",
		description = "Show the heads up display on the boat.",
		position = 36,
		section = hudSection
	)
	default boolean showHeadsUpDisplay()
	{
		return true;
	}

	@ConfigItem(
		keyName = HUD_ON_OTHER_BOATS_KEY,
		name = "Other boats",
		description = "Show the display on other players' boats too,<br>all but the hold full warning, as their hold<br>isn't yours to count. Show turns it off<br>everywhere.",
		position = 37,
		section = hudSection
	)
	default boolean hudOnOtherBoats()
	{
		return true;
	}

	@ConfigItem(
		keyName = "animatedHud",
		name = "Animated",
		description = "Fade the display's lines in and out, and grow<br>and shrink it to fit. Off to show every<br>change at once.",
		position = 38,
		section = hudSection
	)
	default boolean animatedHud()
	{
		return true;
	}

	@ConfigItem(
		keyName = "hudPosition",
		name = "Position",
		description = "Where on the boat the display sits.<br><b>Helm</b>: above the helm.<br><b>Bow</b>: above the front of the boat.<br><b>Sails</b>: above the sails.<br><b>Shoal</b>: above the nearest shoal, or the<br>helm with none in sight.",
		position = 39,
		section = hudSection
	)
	default HudPosition hudPosition()
	{
		return HudPosition.HELM;
	}

	@ConfigItem(
		keyName = "smoothHud",
		name = "Smooth position",
		description = "Ease the display smoothly after the boat<br>as it moves, instead of following it exactly.",
		position = 40,
		section = hudSection
	)
	default boolean smoothHud()
	{
		return true;
	}

	@ConfigItem(
		keyName = "showShoalDepth",
		name = "Depth",
		description = "Show the nearest shoal's depth. Coloured by the<br>Depth colours section.",
		position = 41,
		section = hudSection
	)
	default boolean showShoalDepth()
	{
		return true;
	}

	@ConfigItem(
		keyName = "showDepthTick",
		name = "Tick on correct depth",
		description = "Show a tick beside the display's depth when<br>it's correct.",
		position = 42,
		section = hudSection
	)
	default boolean showDepthTick()
	{
		return true;
	}

	@ConfigItem(
		keyName = "showTimeAtStop",
		name = "Time left at stop",
		description = "Show how long until the shoal swims on.",
		position = 43,
		section = hudSection
	)
	default boolean showTimeAtStop()
	{
		return false;
	}

	@ConfigItem(
		keyName = "timeLeftColour",
		name = "Time left colour",
		description = "Colour of the time left at stop.",
		position = 44,
		section = hudSection
	)
	default Color timeLeftColour()
	{
		return Color.WHITE;
	}

	@ConfigItem(
		keyName = TIMER_BAR_KEY,
		name = "Timer bar",
		description = "Show the game's bar for the time left at a stop<br>at the bottom of the display, in place of the<br>one over the shoal.",
		position = 45,
		section = hudSection
	)
	default boolean showTimerBar()
	{
		return true;
	}

	@ConfigItem(
		keyName = "showFishInNets",
		name = "Fish in nets",
		description = "Show how many fish are in the nets, and a<br>warning when the hold is full. Hides once the<br>nets are raised and have been empty for a<br>minute. Shows ? when unsure, until the nets are<br>emptied or opened.",
		position = 46,
		section = hudSection
	)
	default boolean showFishInNets()
	{
		return true;
	}

	@ConfigItem(
		keyName = "fishInNetsColour",
		name = "Fish in nets colour",
		description = "Colour of the fish in nets count.",
		position = 47,
		section = hudSection
	)
	default Color fishInNetsColour()
	{
		return new Color(140, 200, 255);
	}

	@ConfigItem(
		keyName = "showBaited",
		name = "Baited",
		description = "Show if the shoal is baited, and how much bait<br>is left. Shows ? until the hold is opened to<br>count the bait in it.",
		position = 48,
		section = hudSection
	)
	default boolean showBaited()
	{
		return true;
	}

	@ConfigItem(
		keyName = "baitedColour",
		name = "Baited colour",
		description = "Colour of the baited status.",
		position = 49,
		section = hudSection
	)
	default Color baitedColour()
	{
		return new Color(242, 180, 210);
	}

	@ConfigItem(
		keyName = "showCargoHold",
		name = "Cargo hold",
		description = "Show how full the hold is and the fish in it<br>while sea spot fishing.",
		position = 50,
		section = hudSection
	)
	default boolean showCargoHold()
	{
		return true;
	}

	@ConfigItem(
		keyName = "showSpotArrow",
		name = "Fishing spot arrow",
		description = "While sea spot fishing, point an arrow from<br>the boat towards the spot you're fishing.",
		position = 51,
		section = hudSection
	)
	default boolean showSpotArrow()
	{
		return true;
	}

	@Alpha
	@ConfigItem(
		keyName = "spotArrowColour",
		name = "Fishing spot arrow colour",
		description = "Colour of the fishing spot arrow.",
		position = 52,
		section = hudSection
	)
	default Color spotArrowColour()
	{
		return new Color(255, 221, 0);
	}

	@ConfigItem(
		keyName = "highlightCargoHold",
		name = "Cargo hold highlight",
		description = "While sea spot fishing, outline the cargo hold<br>when your inventory is full.",
		position = 53,
		section = hudSection
	)
	default boolean highlightCargoHold()
	{
		return true;
	}

	@Alpha
	@ConfigItem(
		keyName = "cargoHoldHighlightColour",
		name = "Cargo hold highlight colour",
		description = "Colour of the cargo hold's outline.",
		position = 54,
		section = hudSection
	)
	default Color cargoHoldHighlightColour()
	{
		return new Color(255, 221, 0);
	}

	@ConfigItem(
		keyName = "showHoldBook",
		name = "Show",
		description = "Show a button beside the cargo hold's close button<br>that opens the trawling log.",
		position = 76,
		section = trawlingLogSection
	)
	default boolean showHoldBook()
	{
		return true;
	}

	@ConfigItem(
		keyName = "showLifetimeStars",
		name = "Lifetime stars",
		description = "Show stars beside each fish on the Lifetime page,<br>bronze, silver then gold as more are caught.",
		position = 77,
		section = trawlingLogSection
	)
	default boolean showLifetimeStars()
	{
		return true;
	}

	@ConfigItem(
		keyName = BOOK_RESOURCE_PACKS_KEY,
		name = "Resource packs",
		description = "Draw the book with a resource pack's sprites<br>where it replaces the game's own.",
		position = 78,
		section = trawlingLogSection
	)
	default boolean bookResourcePacks()
	{
		return false;
	}

	@ConfigItem(
		keyName = "animatedBook",
		name = "Animated",
		description = "Swing the cover open and shut, and turn<br>the pages, with an animation. Off to<br>open, close and turn pages at once.",
		position = 79,
		section = trawlingLogSection
	)
	default boolean animatedBook()
	{
		return true;
	}

	@ConfigItem(
		keyName = "holdMenuOpensBook",
		name = "Open from hold",
		description = "Add Open Trawling Log to the cargo hold's<br>right-click menu, to read the book anywhere<br>on the boat.",
		position = 80,
		section = trawlingLogSection
	)
	default boolean holdMenuOpensBook()
	{
		return true;
	}

	@ConfigItem(
		keyName = "sectionRibbons",
		name = "Section ribbons",
		description = "Hang a ribbon under the book for each section,<br>to jump straight to it. Off for a cleaner<br>look.",
		position = 81,
		section = trawlingLogSection
	)
	default boolean sectionRibbons()
	{
		return true;
	}

	@ConfigItem(
		keyName = "shallowDepthColour",
		name = "Shallow",
		description = "Colour of shallow depth.",
		position = 61,
		section = depthSection
	)
	default Color shallowDepthColour()
	{
		return new Color(0, 220, 80);
	}

	@ConfigItem(
		keyName = "moderateDepthColour",
		name = "Moderate",
		description = "Colour of moderate depth.",
		position = 62,
		section = depthSection
	)
	default Color moderateDepthColour()
	{
		return new Color(255, 165, 0);
	}

	@ConfigItem(
		keyName = "deepDepthColour",
		name = "Deep",
		description = "Colour of deep depth.",
		position = 63,
		section = depthSection
	)
	default Color deepDepthColour()
	{
		return new Color(255, 70, 70);
	}

	@ConfigItem(
		keyName = "showNetDepths",
		name = "Net depths",
		description = "Show each net's depth as a letter.<br><b>R</b>: raised, <b>S</b>: shallow, <b>M</b>: moderate, <b>D</b>: deep.<br>Coloured by the Depth colours section.",
		position = 52,
		section = sidePanelSection
	)
	default boolean showNetDepths()
	{
		return true;
	}

	@ConfigItem(
		keyName = "showNetButton",
		name = "Depth guide",
		description = "Highlight the raise or lower button needed to<br>reach the target depth.",
		position = 53,
		section = sidePanelSection
	)
	default boolean showNetButton()
	{
		return true;
	}

	@ConfigItem(
		keyName = "showNetCorrect",
		name = "Tick on correct depth",
		description = "Show a tick on the side panel's net when its<br>depth is correct.",
		position = 54,
		section = sidePanelSection
	)
	default boolean showNetCorrect()
	{
		return true;
	}

	@ConfigItem(
		keyName = "highlightNets",
		name = "Show",
		description = "Outline a net that is lowered with nobody<br>operating it, or full.",
		position = 54,
		section = netHighlightSection
	)
	default boolean highlightNets()
	{
		return true;
	}

	@Alpha
	@ConfigItem(
		keyName = "idleNetColour",
		name = "Unattended",
		description = "Colour of a lowered net with nobody<br>operating it.",
		position = 55,
		section = netHighlightSection
	)
	default Color idleNetColour()
	{
		return new Color(230, 40, 40);
	}

	@Alpha
	@ConfigItem(
		keyName = "fullNetColour",
		name = "Full",
		description = "Colour of the lowered nets while they are full.",
		position = 56,
		section = netHighlightSection
	)
	default Color fullNetColour()
	{
		return new Color(255, 215, 0);
	}

	@ConfigItem(
		keyName = "notifyDepthChange",
		name = "Depth change",
		description = "Notify when the nearest shoal changes depth<br>and the nets are not set to its new depth.",
		position = 58,
		section = notificationsSection
	)
	default Notification notifyDepthChange()
	{
		return Notification.OFF;
	}

	@ConfigItem(
		keyName = "notifySpecialShoal",
		name = "Special shoal",
		description = "Notify when a shoal turns shimmering,<br>glistening or vibrant.",
		position = 59,
		section = notificationsSection
	)
	default Notification notifySpecialShoal()
	{
		return Notification.OFF;
	}

	@ConfigItem(
		keyName = "notifyNetsFull",
		name = "Nets full",
		description = "Notify when the nets are full.",
		position = 60,
		section = notificationsSection
	)
	default Notification notifyNetsFull()
	{
		return Notification.OFF;
	}

	@ConfigItem(
		keyName = "notifyStoppedOperating",
		name = "Stopped operating",
		description = "Notify when your hands grow numb and you<br>stop operating the net.",
		position = 61,
		section = notificationsSection
	)
	default Notification notifyStoppedOperating()
	{
		return Notification.OFF;
	}

	@ConfigItem(
		keyName = "notifyHoldFull",
		name = "Hold full",
		description = "Notify when emptying the nets finds the<br>cargo hold full.",
		position = 62,
		section = notificationsSection
	)
	default Notification notifyHoldFull()
	{
		return Notification.OFF;
	}

	@ConfigItem(
		keyName = "plainNotifications",
		name = "Plain messages",
		description = "Use short, to the point notification messages<br>instead of flavour text.",
		position = 63,
		section = notificationsSection
	)
	default boolean plainNotifications()
	{
		return false;
	}

	@ConfigItem(
		keyName = "notifyShoalLeaving",
		name = "Shoal leaving",
		description = "Notify when the nearest shoal is about to<br>leave its stop.",
		position = 56,
		section = notificationsSection
	)
	default Notification notifyShoalLeaving()
	{
		return Notification.OFF;
	}

	@Range(
		min = 0,
		max = MAX_LEAVING_SECONDS
	)
	@Units(Units.SECONDS)
	@ConfigItem(
		keyName = "shoalLeavingSeconds",
		name = "Leaving warning",
		description = "How long before the shoal leaves to notify.<br><b>0</b>: as it sets off.<br><b>Above 0</b>: needs the stop's timer running.",
		position = 57,
		section = notificationsSection
	)
	default int shoalLeavingSeconds()
	{
		return 0;
	}

	@ConfigItem(
		keyName = "showFishableArea",
		name = "Show",
		description = "Show an estimate of the fishable area<br>around the shoal.",
		position = 29,
		section = areaSection
	)
	default boolean showFishableArea()
	{
		return true;
	}

	@ConfigItem(
		keyName = "fishableAreaShape",
		name = "Shape",
		description = "The shape the fishable area is displayed as.<br><b>Square</b>: mostly accurate to the area.<br><b>Circle</b>: less accurate, but looks nicer.",
		position = 30,
		section = areaSection
	)
	default FishableShape fishableAreaShape()
	{
		return FishableShape.SQUARE;
	}

	@ConfigItem(
		keyName = "showFishingPoint",
		name = "Fishing point",
		description = "Show a dot near the bow of the boat. This is<br>the point that must be inside the fishable area<br>to catch fish.",
		position = 31,
		section = areaSection
	)
	default boolean showFishingPoint()
	{
		return true;
	}

	@Alpha
	@ConfigItem(
		keyName = "fishableAreaColour",
		name = "Colour",
		description = "Colour of the fishable area and the fishing point.",
		position = 32,
		section = areaSection
	)
	default Color fishableAreaColour()
	{
		return new Color(80, 200, 255, 180);
	}

	@Alpha
	@ConfigItem(
		keyName = "fishableAreaFillColour",
		name = "Fill colour",
		description = "Colour of the fishable area's fill.",
		position = 33,
		section = areaSection
	)
	default Color fishableAreaFillColour()
	{
		return new Color(80, 200, 255, 0);
	}

	@ConfigItem(
		keyName = "fishableAreaThickness",
		name = "Thickness",
		description = "Thickness of the fishable area outline.",
		position = 34,
		section = areaSection
	)
	default LineThickness fishableAreaThickness()
	{
		return LineThickness.MEDIUM;
	}

	@Alpha
	@ConfigItem(
		keyName = "specialAreaColour",
		name = "Special colour",
		description = "Colour of the fishable area and the fishing<br>point while the shoal is shimmering,<br>glistening or vibrant.",
		position = 35,
		section = areaSection
	)
	default Color specialAreaColour()
	{
		return new Color(255, 215, 0, 180);
	}

	@Alpha
	@ConfigItem(
		keyName = "specialAreaFillColour",
		name = "Special fill colour",
		description = "Colour of the fishable area's fill while<br>the shoal is special.",
		position = 36,
		section = areaSection
	)
	default Color specialAreaFillColour()
	{
		return new Color(255, 215, 0, 0);
	}

	@ConfigItem(
		keyName = "showFishCaughtInfoBoxes",
		name = "Fish caught",
		description = "Show an info box for each fish the nets<br>have caught, the crew's catches included.<br>"
			+ "Shift right-click any catch box to reset the session.",
		position = 72,
		section = infoBoxSection
	)
	default boolean showFishCaughtInfoBoxes()
	{
		return true;
	}

	@ConfigItem(
		keyName = "showTotalCaughtInfoBox",
		name = "Total caught",
		description = "Show an info box for every fish the nets<br>have caught together. Right-click it to<br>reset the session.",
		position = 73,
		section = infoBoxSection
	)
	default boolean showTotalCaughtInfoBox()
	{
		return true;
	}

	@ConfigItem(
		keyName = "catchInfoBoxTimeout",
		name = "Hide after",
		description = "Hide the fish caught and total info boxes<br>this long after the last catch, keeping<br>"
			+ "the counts. 0 never hides them.",
		position = 74,
		section = infoBoxSection
	)
	@Units(Units.MINUTES)
	default int catchInfoBoxTimeout()
	{
		return 30;
	}

	@ConfigItem(
		keyName = "showFishInNetsInfoBox",
		name = "Fish in nets",
		description = "Show an info box for the fish in your nets.<br>On another player's boat, your own net only.",
		position = 75,
		section = infoBoxSection
	)
	default boolean showFishInNetsInfoBox()
	{
		return false;
	}

	@ConfigItem(
		keyName = "showBluefin",
		name = "Bluefin",
		description = "Show bluefin routes and shoals.",
		position = 65,
		section = fishSection
	)
	default boolean showBluefin()
	{
		return true;
	}

	@ConfigItem(
		keyName = "showGiantKrill",
		name = "Giant krill",
		description = "Show giant krill routes and shoals.",
		position = 66,
		section = fishSection
	)
	default boolean showGiantKrill()
	{
		return true;
	}

	@ConfigItem(
		keyName = "showHaddock",
		name = "Haddock",
		description = "Show haddock routes and shoals.",
		position = 67,
		section = fishSection
	)
	default boolean showHaddock()
	{
		return true;
	}

	@ConfigItem(
		keyName = "showYellowfin",
		name = "Yellowfin",
		description = "Show yellowfin routes and shoals.",
		position = 68,
		section = fishSection
	)
	default boolean showYellowfin()
	{
		return true;
	}

	@ConfigItem(
		keyName = "showHalibut",
		name = "Halibut",
		description = "Show halibut routes and shoals.",
		position = 69,
		section = fishSection
	)
	default boolean showHalibut()
	{
		return true;
	}

	@ConfigItem(
		keyName = "showMarlin",
		name = "Marlin",
		description = "Show marlin routes and shoals.",
		position = 70,
		section = fishSection
	)
	default boolean showMarlin()
	{
		return true;
	}

	@Alpha
	@ConfigItem(
		keyName = "encounterColour",
		name = "Highlight colour",
		description = "Colour of the outline on the encounters<br>picked below.",
		position = 82,
		section = encountersSection
	)
	default Color encounterColour()
	{
		return new Color(0, 255, 255);
	}

	@ConfigItem(
		keyName = "notifyGiantClam",
		name = "Giant clam",
		description = "Outline and notify when a giant clam surfaces<br>empty or offering a pearl.",
		position = 83,
		section = encountersSection
	)
	default Notification notifyGiantClam()
	{
		return Notification.OFF;
	}

	@ConfigItem(
		keyName = "notifyLostCrate",
		name = "Lost crate",
		description = "Outline and notify when a lost crate surfaces,<br>from the wood picked below.",
		position = 84,
		section = encountersSection
	)
	default Notification notifyLostCrate()
	{
		return Notification.OFF;
	}

	@ConfigItem(
		keyName = "crateTier",
		name = "Crates from",
		description = "The lowest lost crate to outline and notify of,<br>by its wood.",
		position = 85,
		section = encountersSection
	)
	default CrateTier crateTier()
	{
		return CrateTier.WOODEN;
	}

	@ConfigItem(
		keyName = "notifyLostCasket",
		name = "Lost casket",
		description = "Outline and notify when a lost casket surfaces,<br>from the clue tier picked below.",
		position = 86,
		section = encountersSection
	)
	default Notification notifyLostCasket()
	{
		return Notification.OFF;
	}

	@ConfigItem(
		keyName = "casketTier",
		name = "Caskets from",
		description = "The lowest lost casket to outline and notify of,<br>by its clue tier.",
		position = 87,
		section = encountersSection
	)
	default CasketTier casketTier()
	{
		return CasketTier.BEGINNER;
	}

	@ConfigItem(
		keyName = "notifyClueTurtle",
		name = "Clue turtle",
		description = "Outline and notify when a clue turtle surfaces.",
		position = 88,
		section = encountersSection
	)
	default Notification notifyClueTurtle()
	{
		return Notification.OFF;
	}

	@ConfigItem(
		keyName = "showPredictedArrow",
		name = "Predicted arrow",
		description = "While aboard, point an arrow from the boat<br>to where the shoal you last trawled likely is,<br>"
			+ "until it's back in sight. It goes after 10<br>minutes without a catch.",
		position = 94,
		section = mapsSection
	)
	default boolean showPredictedArrow()
	{
		return true;
	}

	@ConfigItem(
		keyName = "showRouteTooltips",
		name = "Route tooltips",
		description = "Hover a route on the world map to see its<br>stops, lap time and time at each stop.",
		position = 95,
		section = mapsSection
	)
	default boolean showRouteTooltips()
	{
		return true;
	}

	@ConfigItem(
		keyName = "showPredictedOnMap",
		name = "Predicted shoal",
		description = "Mark where the shoal you last trawled likely is<br>on the world map while it's out of sight, the<br>"
			+ "same way as a shoal in sight, until you trawl<br>another.",
		position = 91,
		section = mapsSection
	)
	default boolean showPredictedOnMap()
	{
		return true;
	}

	@ConfigItem(
		keyName = "predictedMapEdgeArrow",
		name = "Map edge arrow",
		description = "While aboard, point to the shoal you last<br>trawled from the world map's edge when it's<br>"
			+ "off the part of the map showing.",
		position = 92,
		section = mapsSection
	)
	default boolean predictedMapEdgeArrow()
	{
		return true;
	}

	@ConfigItem(
		keyName = "predictedMinimapEdgeArrow",
		name = "Minimap edge arrow",
		description = "While aboard, point to the shoal you last<br>trawled from the minimap's edge when it's<br>"
			+ "off the minimap.",
		position = 93,
		section = mapsSection
	)
	default boolean predictedMinimapEdgeArrow()
	{
		return true;
	}
}
