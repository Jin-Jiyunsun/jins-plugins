package com.dynamicweather;

import com.google.inject.Provides;
import java.awt.Color;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import javax.inject.Inject;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.GameObject;
import net.runelite.api.GameState;
import net.runelite.api.Perspective;
import net.runelite.api.Player;
import net.runelite.api.Tile;
import net.runelite.api.WorldEntity;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldArea;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.BeforeRender;
import net.runelite.api.events.GameObjectDespawned;
import net.runelite.api.events.GameObjectSpawned;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.WallObjectDespawned;
import net.runelite.api.events.WallObjectSpawned;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.util.ColorUtil;

@Slf4j
@PluginDescriptor(
	name = "Dynamic Weather",
	description = "Regional weather that comes and goes, drawn in the game world",
	tags = {"weather", "rain", "snow", "ash", "sandstorm", "immersion"}
)
public class DynamicWeatherPlugin extends Plugin
{
	// Drops are hidden while they're closer than this to the camera, so none fill the screen.
	static final int NEAR_CAMERA = 200;
	// How far past the edges of the screen weather is still drawn, in local units, besides its own size.
	static final float VIEW_MARGIN = 10;
	// How long the weather takes to change when the player picks another type or crosses into another region.
	private static final float TYPE_BLEND_SECONDS = 10;
	private static final float QUICK_FADE_SECONDS = 1;
	// How long Wintertodt's blizzard takes to build up or die down, in milliseconds.
	private static final long WINTERTODT_CHANGE = 15_000;
	// Moving further than this many tiles in one frame is a jump, such as a teleport, not walking or sailing.
	private static final int JUMP_TILES = 10;
	// How long each frame may spend reading roofs after a scene load, in nanoseconds.
	private static final long ROOF_READ_NANOS = 300_000;

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private DynamicWeatherConfig config;

	@Inject
	HdWeather hdWeather;

	@Inject
	SkyTint skyTint;

	final WeatherClock clock = new WeatherClock();
	final Gusts gusts = new Gusts();

	@Inject
	Rain rain;

	@Inject
	Snow snow;

	@Inject
	Ash ash;

	@Inject
	Embers embers;

	@Inject
	Sand sand;

	// What 117 HD's fog turns by day, through its API.
	private static final Color RAIN_FOG = new Color(0x8A9099);
	private static final Color SNOW_FOG = new Color(0xB8C5DB);
	private static final Color ASH_FOG = new Color(0x57504A);
	// Where 117 HD has dark fog of its own, in three shades from south to north, in world tiles.
	private static final WorldArea WILDERNESS = new WorldArea(2937, 3522, 456, 453, 0);
	// How long 117 HD takes to change from one area's fog to another's.
	private static final float AREA_BLEND_SECONDS = 3;
	private static final Color SAND_FOG = new Color(0xCDAF7A);
	// The deep blue of 117 HD's usual night sky, made brighter so that it can be scaled to any cloud.
	private static final Color NIGHT_SKY = new Color(0x1D222F);

	// Only the debug plugin changes these.
	int nearCamera = NEAR_CAMERA;
	float viewMargin = VIEW_MARGIN;
	// What each type looks like; only the debug plugin changes it.
	Function<WeatherType, WeatherSettings> looks = type -> type.settings;
	private boolean built;
	private boolean active;
	private long lastFrame;
	private View lastView;
	// The weather over each place near the player, and the one they're in; none until they're outdoors.
	private final List<Sky> skies = new ArrayList<>();
	private Sky home;
	private Climate climate;
	// Whether the loaded scene is the Tempoross fight's copy of the cove, or null until it's looked at.
	private Boolean coveCopy;
	// Every surface tile's region, cold and water, read when the plugin starts; null if it couldn't be.
	private volatile ClimateMap climateMap;
	// Until the next scene load, and only read while there's weather to draw.
	private Terrain terrain;
	// Whether the loaded scene has lava, which embers rise from in any weather, or null until it's looked for.
	private Boolean lava;
	// The scene's roofs, read over a few frames.
	private Roofs roofs;
	private Walls walls;
	// The scene's corner when the weather was last moved, in world coordinates.
	private int sceneBaseX;
	private int sceneBaseY;
	// The player's last tile in the world, to notice jumps.
	private int lastTileX = Integer.MIN_VALUE;
	private int lastTileY;
	private Color fog;
	private boolean ownFog;
	private Color nightFog;
	// How much of what the fog is for is sand.
	private float sandInFog;
	// How much more ground fog it takes to look the same with 117 HD's day-night cycle off, which shows less of it on dark
	// ground.
	static final float FIXED_SKY_GROUND_FOG = 3.5f;
	static float fixedSkyGroundFog = FIXED_SKY_GROUND_FOG;
	// Whether a Wintertodt round is on, and when that last changed on the weather clock.
	private boolean wintertodtUp;
	private long wintertodtChanged;
	private Region region;
	private Place place;
	private boolean wasNatural;
	// Whether 117 HD shows its winter theme; it mostly snows where that turns the ground white.
	private boolean winter;

	@Override
	protected void startUp()
	{
		lastFrame = System.nanoTime();
		region = null;
		try
		{
			climateMap = ClimateMap.load();
		}
		catch (IOException e)
		{
			log.warn("Could not read the climate map, so it will only rain", e);
		}
		hdWeather.start();
	}

	@Override
	protected void shutDown()
	{
		clientThread.invoke(() ->
		{
			stopWeather();
			skyTint.reset();
			rain.discard();
			rain.forgetEaves();
			snow.discard();
			ash.discard();
			embers.discard();
			sand.discard();
			built = false;
			terrain = null;
			roofs = null;
			walls = null;
			lava = null;
			lastView = null;
			skies.clear();
			home = null;
		});
		hdWeather.stop();
	}

	@Subscribe
	public void onGameTick(GameTick tick)
	{
		// Loading more of the map, nothing changes until it's there.
		if (client.getGameState() == GameState.LOADING)
		{
			return;
		}
		if (rain.lit != hdWeather.isActive() || rain.dimmed != hdWeather.isDimming() || rain.fixedSky != hdWeather.isSkyFixed()
			|| rain.glow != hdWeather.glow())
		{
			rain.lit = snow.lit = ash.lit = sand.lit = hdWeather.isActive();
			rain.fixedSky = hdWeather.isSkyFixed();
			rain.glow = snow.glow = ash.glow = hdWeather.glow();
			rain.dimmed = snow.dimmed = ash.dimmed = sand.dimmed = hdWeather.isDimming();
			rebuild();
		}
		rain.night = snow.night = ash.night = sand.night = hdWeather.isNight();
		updateWeather();
	}

	// Goes by where the player is now.
	private void updateWeather()
	{
		boolean outdoors = isOutdoors();
		if (outdoors && !active)
		{
			startWeather();
		}
		else if (!outdoors && active)
		{
			stopWeather();
		}

		if (!outdoors)
		{
			skies.clear();
			home = null;
			hdWeather.clearFog(0);
			hdWeather.clearLight(0);
			skyTint.jump();
			return;
		}
		forgetAfterJump();
		Sky last = home;
		updateSkies();
		if (last == null)
		{
			// After a teleport, coming out of a cave or logging in, everything is there at once, as it is at this moment.
			showInHd(WeatherSettings.mix(home.before(), home.goal(), home.skyProgress()), 0);
			skyTint.jump();
			return;
		}
		// 117 HD's fog and dimmed light are for the whole view, so they follow the sky the player is under.
		if (home.isSkyWaiting())
		{
			return;
		}
		WeatherSettings look = home.goal();
		boolean ownFog = keepsOwnFog(look);
		float least = home != last ? TYPE_BLEND_SECONDS : ownFog != this.ownFog ? AREA_BLEND_SECONDS : QUICK_FADE_SECONDS;
		showInHd(look, Math.max(least, home.skyLeft()));
	}

	// Asks 117 HD for the fog and light of some weather, to be there after this many seconds.
	private void showInHd(WeatherSettings look, float fade)
	{
		Color colour = fogColour(look);
		ownFog = keepsOwnFog(look);
		hdWeather.setFog(Math.round(look.fogDepth), ownFog ? null : colour, ownFog ? null : nightFog, groundFog(look), Math.round(look.clouds), fade);
		hdWeather.setLight(Math.round(look.sunlight), Math.round(look.ambientLight), fade);
	}

	// Whether 117 HD's fog only gets thicker and keeps the area's colour, as it does for ash and rain in the Wilderness.
	private boolean keepsOwnFog(WeatherSettings look)
	{
		return look.snow.drops == 0 && look.sand == 0 && lastTileX >= WILDERNESS.getX() && lastTileX < WILDERNESS.getX() + WILDERNESS.getWidth()
			&& lastTileY >= WILDERNESS.getY() && lastTileY < WILDERNESS.getY() + WILDERNESS.getHeight();
	}

	// Forgets the weather there was when the player is suddenly somewhere else, such as after a teleport. Returns whether
	// they are.
	private boolean forgetAfterJump()
	{
		WorldView wv = client.getTopLevelWorldView();
		LocalPoint lp = playerPoint();
		if (lp == null)
		{
			return false;
		}
		int x = wv.getBaseX() + lp.getSceneX();
		int y = wv.getBaseY() + lp.getSceneY();
		boolean jumped = lastTileX != Integer.MIN_VALUE && Math.max(Math.abs(x - lastTileX), Math.abs(y - lastTileY)) > JUMP_TILES;
		lastTileX = x;
		lastTileY = y;
		if (jumped)
		{
			skies.clear();
			home = null;
			rain.forgetLanded();
			snow.forgetLanded();
			ash.forgetLanded();
			embers.forget();
		}
		return jumped;
	}


	// Finds out which skies are near the player, and what the weather should be in each.
	private void updateSkies()
	{
		boolean wasWinter = winter;
		winter = hdWeather.isWinter();
		WorldView wv = client.getTopLevelWorldView();
		LocalPoint lp = playerPoint();
		WorldPoint wp = WorldPoint.fromLocal(wv, lp.getX(), lp.getY(), wv.getPlane());
		Climate climate = climate(wv);
		int sceneX = wp.getX() - wv.getBaseX();
		int sceneY = wp.getY() - wv.getBaseY();
		place = climate.at(sceneX, sceneY);
		if (wv.isInstance() || wp.getY() >= Climate.SURFACE_MAX_Y)
		{
			region = place.region;
		}
		// The sea off a cold coast goes by the coast's region, whichever one it's in itself.
		else if (place.island == null)
		{
			boolean offCoast = place.region != Region.at(wp.getX(), wp.getY());
			region = offCoast ? place.region : Region.near(wp.getX(), wp.getY(), region);
			// Just across a border, it's still the season of the region it counts as.
			place = winter && region.turnsWhite(wp.getY()) ? Place.inWinter(region) : Place.of(region, place.cold && !place.winter);
		}
		watchWintertodt();
		WeatherType picked = config.weatherType();
		boolean natural = picked == WeatherType.NATURAL;
		// Logging in or coming outdoors, the weather is already there.
		boolean fresh = skies.isEmpty();
		boolean switched = !fresh && (natural != wasNatural || natural && winter != wasWinter);
		wasNatural = natural;

		Set<Place> near = new LinkedHashSet<>();
		near.add(natural ? place : null);
		// Other skies are looked for as far out as anything is drawn.
		int reach = Math.round(Math.max(rain.radius, Math.max(snow.radius, Math.max(ash.radius, sand.radius))));
		for (int dx = -reach; natural && dx <= reach; dx += 2)
		{
			for (int dy = -reach; dy <= reach; dy += 2)
			{
				if (dx * dx + dy * dy <= reach * reach)
				{
					near.add(climate.at(sceneX + dx, sceneY + dy));
				}
			}
		}

		for (Sky sky : skies)
		{
			if (!sky.leaving && !near.contains(sky.place))
			{
				sky.leaving = true;
				sky.change(WeatherType.CLEAR, look(WeatherType.CLEAR), switched ? TYPE_BLEND_SECONDS : QUICK_FADE_SECONDS);
			}
		}
		skies.removeIf(Sky::isGone);
		home = null;
		near.remove(Place.NONE);
		for (Place p : near)
		{
			Sky sky = skies.stream().filter(s -> s.place == p).findFirst().orElse(null);
			WeatherClock.Moment now = natural ? moment(p) : null;
			WeatherType next = natural ? now.to : picked;
			float left = natural ? now.left / 1000f / clock.speed() : 0;
			if (sky == null)
			{
				WeatherSettings to = look(next);
				WeatherSettings from = natural ? look(now.from) : to;
				sky = new Sky(p, switched ? look(WeatherType.CLEAR)
					: WeatherSettings.mix(from.calmBeside(to), to.calmBeside(from), natural ? now.progress : 1));
				sky.change(next, to, switched ? Math.max(left, TYPE_BLEND_SECONDS) : left);
				skies.add(sky);
			}
			else if (next != sky.type() || sky.leaving)
			{
				sky.change(next, look(next), natural && !sky.leaving ? left : Math.max(left, TYPE_BLEND_SECONDS));
			}
			sky.leaving = false;
			// The player's own place comes first.
			home = home == null ? sky : home;
		}
	}

	// The weather a place has now.
	WeatherClock.Moment moment(Place place)
	{
		if (place.island != Island.WINTERTODT)
		{
			return WeatherClock.at(place, clock.now());
		}
		WeatherType up = WeatherType.BLIZZARD;
		WeatherType calm = place.usual();
		long past = Math.max(0, Math.min(WINTERTODT_CHANGE, clock.now() - wintertodtChanged));
		return new WeatherClock.Moment(wintertodtUp ? calm : up, wintertodtUp ? up : calm,
			past / (float) WINTERTODT_CHANGE, WINTERTODT_CHANGE - past);
	}

	private void watchWintertodt()
	{
		// The status panel only shows in the arena, and the delay only runs between rounds.
		boolean panel = client.getWidget(InterfaceID.WintStatus.UNIVERSE) != null;
		int delay = client.getVarbitValue(VarbitID.WINT_TRANSMIT_RESPAWNDELAY);
		boolean up = panel && delay == 0;
		if (up != wintertodtUp)
		{
			log.debug("Wintertodt round {} (status panel {}, delay {})", up ? "started" : "over", panel ? "shown" : "gone", delay);
			wintertodtUp = up;
			wintertodtChanged = clock.now();
		}
	}

	private WeatherSettings look(WeatherType type)
	{
		return type == WeatherType.CUSTOM ? WeatherSettings.custom(config) : looks.apply(type);
	}

	// A fog colour after dark: this much of its brightness, half greyed, then drawn towards the night sky's blue.
	static Color night(Color colour, float brightness, float blue)
	{
		float grey = brightness(colour);
		float sky = grey / brightness(NIGHT_SKY);
		return new Color(
			night(colour.getRed(), grey, NIGHT_SKY.getRed() * sky, brightness, blue),
			night(colour.getGreen(), grey, NIGHT_SKY.getGreen() * sky, brightness, blue),
			night(colour.getBlue(), grey, NIGHT_SKY.getBlue() * sky, brightness, blue));
	}

	private static int night(int part, float grey, float sky, float brightness, float blue)
	{
		float dull = (part + grey) / 2;
		return Math.min(255, Math.round((dull + (sky - dull) * blue) * brightness));
	}

	private static float brightness(Color colour)
	{
		return 0.3f * colour.getRed() + 0.59f * colour.getGreen() + 0.11f * colour.getBlue();
	}

	// In percent. The desert's ground is light enough to show it either way.
	private int groundFog(WeatherSettings look)
	{
		float more = hdWeather.isSkyFixed() ? 1 + (fixedSkyGroundFog - 1) * (1 - sandInFog) : 1;
		return Math.min(100, Math.round(look.groundFog * more));
	}

	// The fog colour of whatever is falling or blowing, or a mix. Works out its night colour too.
	private Color fogColour(WeatherSettings look)
	{
		float wet = look.rain.drops + look.snow.drops;
		float falling = wet + look.ash.drops;
		float total = falling + look.sand;
		// Clearing up, it fades away in the colour it had.
		if (fog == null || total > 0 || look.fogDepth > 0)
		{
			float snow = wet == 0 ? 0 : look.snow.drops / wet;
			float ash = falling == 0 ? 0 : look.ash.drops / falling;
			float sand = total == 0 ? 0 : look.sand / total;
			sandInFog = sand;
			fog = ColorUtil.colorLerp(RAIN_FOG, SNOW_FOG, snow);
			fog = ColorUtil.colorLerp(fog, ASH_FOG, ash);
			fog = ColorUtil.colorLerp(fog, SAND_FOG, sand);
			nightFog = night(fog, look.night / 100, look.nightBlue / 100);
		}
		return fog;
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		// A scene load (loading lines, renderer switches) stops drawing our objects. The weather itself carries on,
		// and goes back into the new scene on the first frame drawn.
		if (event.getGameState() == GameState.LOADING)
		{
			rain.leaveScene();
			snow.leaveScene();
			ash.leaveScene();
			embers.leaveScene();
			sand.leaveScene();
			terrain = null;
			roofs = null;
			walls = null;
			lava = null;
			lastView = null;
			climate = null;
			coveCopy = null;
		}
	}

	// Doors opening and closing change the walls. Ones from a scene load are read along with the rest.
	@Subscribe
	public void onWallObjectSpawned(WallObjectSpawned event)
	{
		Tile tile = event.getTile();
		if (walls != null && walls.isRead() && event.getWallObject().getWorldView().isTopLevel())
		{
			walls.add(event.getWallObject(), tile.getPlane(), tile.getSceneLocation().getX(), tile.getSceneLocation().getY());
		}
	}

	@Subscribe
	public void onGameObjectSpawned(GameObjectSpawned event)
	{
		treeChanged(event.getGameObject(), event.getTile(), false);
	}

	@Subscribe
	public void onGameObjectDespawned(GameObjectDespawned event)
	{
		treeChanged(event.getGameObject(), event.getTile(), true);
	}

	private void treeChanged(GameObject object, Tile tile, boolean gone)
	{
		if (roofs != null && client.getGameState() == GameState.LOGGED_IN && object.getWorldView().isTopLevel())
		{
			roofs.change(object, tile.getPlane(), gone);
		}
	}

	@Subscribe
	public void onWallObjectDespawned(WallObjectDespawned event)
	{
		Tile tile = event.getTile();
		if (walls != null && walls.isRead() && event.getWallObject().getWorldView().isTopLevel())
		{
			walls.remove(tile.getPlane(), tile.getSceneLocation().getX(), tile.getSceneLocation().getY());
		}
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (!DynamicWeatherConfig.GROUP.equals(event.getGroup()))
		{
			return;
		}
		// Changes of type are picked up on the next tick.
		clientThread.invoke(this::refresh);
	}

	// Moves to the looks of the current types again, after they may have changed.
	void refresh()
	{
		for (Sky sky : skies)
		{
			sky.change(sky.type(), look(sky.type()), QUICK_FADE_SECONDS);
		}
	}

	// After the Skybox plugin, which sets the sky colour every frame at the default priority, so it can be tinted.
	@Subscribe(priority = -1)
	public void onBeforeRender(BeforeRender event)
	{
		long now = System.nanoTime();
		float dt = Math.min((now - lastFrame) / 1e9f, 0.1f);
		lastFrame = now;
		// The first frame after a teleport already has the weather of the new place.
		if (client.getGameState() == GameState.LOGGED_IN && forgetAfterJump())
		{
			updateWeather();
		}
		// The sky follows the weather the player is under and clears indoors. In 117 HD it only shows when its sky follows
		// RuneLite's, and with its API the fog has its colour already.
		if (!config.skyTint() || hdWeather.isActive() && (hdWeather.isDimming() || !hdWeather.followsSkybox()))
		{
			skyTint.reset();
		}
		else
		{
			skyTint.update(home, config.rainSkyColour(), config.snowSkyColour(), config.ashSkyColour(), config.sandSkyColour(), dt);
		}
		// Nothing moves while a scene loads, as the game stands still too.
		if (!active || client.getGameState() == GameState.LOADING)
		{
			return;
		}
		// The software renderer can't keep up with this many faces, so nothing is drawn without a GPU renderer.
		if (!client.isGpu() || isClear() && !hasLava())
		{
			rain.leaveScene();
			snow.leaveScene();
			ash.leaveScene();
			embers.leaveScene();
			sand.leaveScene();
			return;
		}

		WorldView wv = client.getTopLevelWorldView();
		LocalPoint centre = playerPoint();
		if (centre == null)
		{
			return;
		}
		followScene(wv);

		Terrain ground = terrain();
		// Walls wait for the roofs, so a frame never spends longer than this on both.
		if (roofs.isRead())
		{
			walls.read(ROOF_READ_NANOS);
		}
		roofs.read(ROOF_READ_NANOS);
		View view = new View(client, wv, climate(wv), ground, centre, shownPoint(centre), nearCamera, viewMargin, dt, lastView);
		lastView = view;
		gusts.advance(dt, System.currentTimeMillis());
		rain.useEaves(roofs.eaves(), view);
		rain.begin(view);
		snow.begin(view);
		ash.begin(view);
		sand.begin(view);
		// Never fewer embers than usual.
		float ashThere = 1;
		for (Sky sky : skies)
		{
			WeatherSettings weather = sky.now();
			rain.splashes = weather.splashes;
			rain.update(view, sky.rain, Math.round(weather.rain.drops), weather.rain.speed, weather.rain.angle, weather.rain.gust, gusts);
			rain.drip(view, sky.place, sky.rain, weather.rain.drops);
			snow.sway = weather.sway;
			snow.update(view, sky.snow, Math.round(weather.snow.drops), weather.snow.speed, weather.snow.angle, weather.snow.gust, gusts);
			ash.sway = weather.ashSway;
			ash.update(view, sky.ash, Math.round(weather.ash.drops), weather.ash.speed, weather.ash.angle, weather.ash.gust, gusts);
			ashThere = Math.max(ashThere, weather.ash.drops / WeatherType.LIGHT_ASH.settings.ash.drops);
			sand.update(view, sky.sand, Math.round(weather.sand), weather.sandSpeed, weather.sandGust, gusts);
		}
		rain.moveDrips(view);
		rain.end();
		snow.end();
		ash.end();
		embers.update(view, ashThere, gusts);
		sand.end();
	}

	// Local coordinates count from the scene's corner, which a scene load can move. Everything is moved back by as
	// much, so it stays where it was in the world.
	private void followScene(WorldView wv)
	{
		int east = (sceneBaseX - wv.getBaseX()) * Perspective.LOCAL_TILE_SIZE;
		int north = (sceneBaseY - wv.getBaseY()) * Perspective.LOCAL_TILE_SIZE;
		sceneBaseX = wv.getBaseX();
		sceneBaseY = wv.getBaseY();
		if (east == 0 && north == 0)
		{
			return;
		}
		for (Sky sky : skies)
		{
			Falling.shift(sky.rain, east, north);
			Falling.shift(sky.snow, east, north);
			Falling.shift(sky.ash, east, north);
			Sand.shift(sky.sand, east, north);
		}
		rain.shift(east, north);
		rain.shiftEaves(east / Perspective.LOCAL_TILE_SIZE, north / Perspective.LOCAL_TILE_SIZE, wv.getSizeX(), wv.getSizeY());
		snow.shift(east, north);
		ash.shift(east, north);
		embers.shift(east, north);
	}

	// Which region each tile of the loaded scene is in, read from the map for each new scene.
	private Climate climate(WorldView wv)
	{
		if (climate == null || !climate.isFor(wv, winter))
		{
			climate = wv.isInstance() ? new Climate(climateMap, client, wv, placeInCopy(), winter) : new Climate(climateMap, wv.getBaseX(), wv.getBaseY(), winter);
		}
		return climate;
	}

	// For the debug plugin.
	Place place()
	{
		return place;
	}

	// How much stronger or weaker than average the wind is where the player is.
	float gustNow()
	{
		LocalPoint lp = playerPoint();
		WorldView wv = client.getTopLevelWorldView();
		if (lp == null)
		{
			return 0;
		}
		Gusts.Front wind = gusts.front(home != null && home.now().sand > 0 ? sand.windDegrees : Falling.windDegrees, wv.getBaseX(), wv.getBaseY());
		return wind.force(wind.timeAt(lp.getX(), lp.getY()));
	}

	boolean isWintertodtUp()
	{
		return wintertodtUp;
	}

	List<Sky> skies()
	{
		return skies;
	}

	// Nothing is falling, blowing or left on the ground, nor about to be.
	private boolean isClear()
	{
		for (Sky sky : skies)
		{
			if (!sky.isClear())
			{
				return false;
			}
		}
		return rain.landedCount() == 0 && snow.landedCount() == 0 && ash.landedCount() == 0;
	}

	private boolean hasLava()
	{
		if (lava == null)
		{
			lava = Terrain.hasLava(client.getTopLevelWorldView().getScene());
		}
		return lava;
	}

	// The ground and roofs on the player's floor.
	private Terrain terrain()
	{
		WorldView wv = client.getTopLevelWorldView();
		if (roofs == null)
		{
			roofs = new Roofs(wv);
			walls = new Walls(wv);
		}
		if (terrain == null || terrain.plane != wv.getPlane())
		{
			terrain = new Terrain(wv, roofs, walls);
		}
		return terrain;
	}

	// The fight has the cove's weather. It's the same all the way through, and has nothing to do with what happens in it.
	private boolean isAtTempoross()
	{
		WorldView wv = client.getTopLevelWorldView();
		if (coveCopy == null)
		{
			coveCopy = wv.isInstance() && Climate.isCoveCopy(wv.getInstanceTemplateChunks());
		}
		return coveCopy;
	}

	// The place the player is in by where their part of the copy they're in is from. Copies of the surface have no weather,
	// apart from the Tempoross fight's.
	private Place placeInCopy()
	{
		if (isAtTempoross())
		{
			return Place.of(Island.TEMPOROSS_COVE);
		}
		WorldPoint from = WorldPoint.fromLocalInstance(client, playerPoint());
		return climateMap == null || from.getY() < Climate.SURFACE_MAX_Y ? Place.NONE
			: Climate.placeOf(climateMap.at(from.getX(), from.getY()), from.getY(), winter);
	}

	private boolean isOutdoors()
	{
		if (client.getGameState() != GameState.LOGGED_IN)
		{
			return false;
		}
		LocalPoint lp = playerPoint();
		if (lp == null)
		{
			return false;
		}
		WorldView wv = client.getTopLevelWorldView();
		if (wv.isInstance())
		{
			return placeInCopy() != Place.NONE;
		}
		int y = wv.getBaseY() + lp.getSceneY();
		return y < Climate.SURFACE_MAX_Y || climateMap != null && climateMap.at(wv.getBaseX() + lp.getSceneX(), y) != 0;
	}

	// The middle of the player's tile in the main world, or null if that isn't known. A boat is a small world of its
	// own, so on board it's the spot at sea under the player.
	private LocalPoint playerPoint()
	{
		Player player = client.getLocalPlayer();
		WorldView wv = client.getTopLevelWorldView();
		if (player == null || wv == null)
		{
			return null;
		}
		WorldView own = player.getWorldView();
		if (own == null || own.isTopLevel())
		{
			return LocalPoint.fromWorld(wv, player.getWorldLocation());
		}
		WorldEntity boat = wv.worldEntities().byIndex(own.getId());
		LocalPoint lp = boat == null ? null : boat.transformToMainWorld(player.getLocalLocation());
		return lp == null ? null : LocalPoint.fromScene(lp.getSceneX(), lp.getSceneY(), wv);
	}

	// Where the player is drawn, which trails behind their tile as they walk. The game hides roofs by this.
	private LocalPoint shownPoint(LocalPoint centre)
	{
		Player player = client.getLocalPlayer();
		WorldView own = player.getWorldView();
		return own == null || own.isTopLevel() ? player.getLocalLocation() : centre;
	}

	private void startWeather()
	{
		if (!built)
		{
			if (!Batches.ready(client))
			{
				log.debug("The weather's base model did not load");
				return;
			}
			buildModels();
			built = true;
		}
		active = true;
	}

	// Changes the models' colours, if there are any yet.
	void rebuild()
	{
		if (built)
		{
			buildModels();
		}
	}

	// Readies the models in the chosen colours; only ones whose colour changed are made again.
	private void buildModels()
	{
		rain.build();
		snow.build();
		ash.build();
		embers.build();
		sand.build();
	}

	private void stopWeather()
	{
		for (Sky sky : skies)
		{
			sky.rain.clear();
			sky.snow.clear();
			sky.ash.clear();
			sky.sand.clear();
		}
		rain.clear();
		snow.clear();
		ash.clear();
		embers.forget();
		embers.leaveScene();
		sand.leaveScene();
		active = false;
	}

	@Provides
	DynamicWeatherConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(DynamicWeatherConfig.class);
	}
}
