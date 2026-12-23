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
import net.runelite.api.GameState;
import net.runelite.api.Perspective;
import net.runelite.api.Player;
import net.runelite.api.WorldEntity;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.BeforeRender;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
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
	tags = {"weather", "rain", "snow", "sandstorm", "immersion"}
)
public class DynamicWeatherPlugin extends Plugin
{
	// Drops are hidden while they're closer than this to the camera, so none fill the screen.
	static final int NEAR_CAMERA = 200;
	// How far past the edges of the screen weather is still drawn, in local units, besides its own size.
	static final float VIEW_MARGIN = 10;
	// Surface world map rows end below this y; higher rows are caves and dungeons.
	private static final int SURFACE_MAX_Y = 4160;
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
	private HdWeather hdWeather;

	@Inject
	SkyTint skyTint;

	final WeatherClock clock = new WeatherClock();

	@Inject
	Rain rain;

	@Inject
	Snow snow;

	@Inject
	Sand sand;

	// Only the debug plugin changes it.
	int nearCamera = NEAR_CAMERA;
	float viewMargin = VIEW_MARGIN;
	// What each type looks like; only the debug plugin changes it.
	Function<WeatherType, WeatherSettings> looks = type -> type.settings;
	private boolean built;
	private boolean active;
	private boolean indoors;
	private long lastFrame;
	private View lastView;
	// The weather over each place near the player, and the one they're in; none until they're outdoors.
	private final List<Sky> skies = new ArrayList<>();
	private Sky home;
	private Climate climate;
	// Every surface tile's region, cold and water, read when the plugin starts; null if it couldn't be.
	private volatile ClimateMap climateMap;
	// Until the next scene load, and only read while there's weather to draw.
	private Terrain terrain;
	// The scene's roofs, read over a few frames.
	private Roofs roofs;
	// The scene's corner when the weather was last moved, in world coordinates.
	private int sceneBaseX;
	private int sceneBaseY;
	// The player's last tile in the world, to notice jumps.
	private int lastTileX = Integer.MIN_VALUE;
	private int lastTileY;
	private Color fog;
	// Whether a Wintertodt round is on, and when that last changed on the weather clock.
	private boolean wintertodtUp;
	private long wintertodtChanged;
	private Region region;
	private Place place;
	private boolean wasNatural;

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
			snow.discard();
			sand.discard();
			built = false;
			terrain = null;
			roofs = null;
			lastView = null;
			skies.clear();
			home = null;
		});
		hdWeather.stop();
	}

	@Subscribe
	public void onGameTick(GameTick tick)
	{
		indoors = isIndoors();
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
			hdWeather.clearFog(QUICK_FADE_SECONDS);
			hdWeather.clearLight(QUICK_FADE_SECONDS);
			return;
		}
		Sky last = home;
		updateSkies();
		// 117 HD's fog and dimmed light are for the whole view, so they follow the sky the player is under.
		float fade = Math.max(home != last && last != null ? TYPE_BLEND_SECONDS : QUICK_FADE_SECONDS, home.left());
		WeatherSettings goal = home.goal();
		hdWeather.setFog(Math.round(goal.fogDepth), fogColour(goal), Math.round(goal.groundFog), fade);
		hdWeather.setLight(Math.round(goal.sunlight), Math.round(goal.ambientLight), fade);
	}

	// Finds out which skies are near the player, and what the weather should be in each.
	private void updateSkies()
	{
		WorldView wv = client.getTopLevelWorldView();
		LocalPoint lp = playerPoint();
		WorldPoint wp = WorldPoint.fromLocal(wv, lp.getX(), lp.getY(), wv.getPlane());
		Climate climate = climate(wv);
		int sceneX = wp.getX() - wv.getBaseX();
		int sceneY = wp.getY() - wv.getBaseY();
		place = climate.at(sceneX, sceneY);
		// The sea off a cold coast goes by the coast's region, whichever one it's in itself.
		if (place.island == null)
		{
			boolean offCoast = place.region != Region.at(wp.getX(), wp.getY());
			region = offCoast ? place.region : Region.near(wp.getX(), wp.getY(), region);
			place = Place.of(region, place.cold);
		}
		watchWintertodt();
		WeatherType picked = config.weatherType();
		boolean natural = picked == WeatherType.NATURAL;
		// Logging in or coming outdoors, the weather is already there.
		boolean fresh = skies.isEmpty();
		boolean switched = !fresh && natural != wasNatural;
		wasNatural = natural;

		Set<Place> near = new LinkedHashSet<>();
		near.add(natural ? place : null);
		// Other skies are looked for as far out as anything is drawn.
		int reach = Math.round(Math.max(rain.radius, Math.max(snow.radius, sand.radius)));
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

	// The fog colour of whatever is falling or blowing, or a mix.
	private Color fogColour(WeatherSettings look)
	{
		float falling = look.rain.drops + look.snow.drops;
		float total = falling + look.sand;
		// Clearing up, it fades away in the colour it had.
		if (fog == null || total > 0 || look.fogDepth > 0)
		{
			fog = ColorUtil.colorLerp(config.fogColour(), config.snowFog(), falling == 0 ? 0 : look.snow.drops / falling);
			fog = ColorUtil.colorLerp(fog, config.sandFogColour(), total == 0 ? 0 : look.sand / total);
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
			sand.leaveScene();
			terrain = null;
			roofs = null;
			lastView = null;
		}
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (!DynamicWeatherConfig.GROUP.equals(event.getGroup()))
		{
			return;
		}
		clientThread.invoke(() ->
		{
			// Changes of type are picked up on the next tick.
			if (event.getKey().equals("rainColour") || event.getKey().equals("snowColour") || event.getKey().equals("sandTint"))
			{
				if (built)
				{
					buildModels();
				}
			}
			else
			{
				refresh();
			}
		});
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
		// The sky follows the weather the player is under and clears indoors. 117 HD gets its fog colour through its
		// own API instead, and would show this on top when its sky follows RuneLite's.
		if (!config.skyTint() || hdWeather.isActive())
		{
			skyTint.reset();
		}
		else
		{
			skyTint.update(home == null ? null : home.now(), config.sandFogColour(), dt);
		}
		// Nothing moves while a scene loads, as the game stands still too.
		if (!active || client.getGameState() == GameState.LOADING)
		{
			return;
		}
		// The software renderer can't keep up with this many faces, so nothing is drawn without a GPU renderer.
		if (!client.isGpu() || isClear())
		{
			rain.leaveScene();
			snow.leaveScene();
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
		roofs.read(ROOF_READ_NANOS);
		View view = new View(client, wv, climate(wv), ground, centre, indoors, nearCamera, viewMargin, dt, lastView);
		lastView = view;
		followJump(wv, centre, view);
		rain.begin(view);
		snow.begin(view);
		sand.begin(view);
		for (Sky sky : skies)
		{
			WeatherSettings weather = sky.now();
			rain.splashes = weather.splashes;
			rain.update(view, sky.rain, Math.round(weather.rain.drops), weather.rain.speed, weather.rain.angle);
			snow.sway = weather.sway;
			snow.update(view, sky.snow, Math.round(weather.snow.drops), weather.snow.speed, weather.snow.angle);
			sand.update(view, sky.sand, Math.round(weather.sand), weather.sandSpeed);
		}
		rain.end();
		snow.end();
		sand.end();
	}

	// After a jump such as a teleport, the weather is spread around the player's new spot at once.
	private void followJump(WorldView wv, LocalPoint centre, View view)
	{
		int tileX = wv.getBaseX() + centre.getSceneX();
		int tileY = wv.getBaseY() + centre.getSceneY();
		boolean jumped = lastTileX != Integer.MIN_VALUE
			&& Math.max(Math.abs(tileX - lastTileX), Math.abs(tileY - lastTileY)) > JUMP_TILES;
		lastTileX = tileX;
		lastTileY = tileY;
		if (!jumped)
		{
			return;
		}
		for (Sky sky : skies)
		{
			rain.scatter(view, sky.rain);
			snow.scatter(view, sky.snow);
			sand.scatter(view, sky.sand);
		}
		rain.forgetLanded();
		snow.forgetLanded();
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
			Sand.shift(sky.sand, east, north);
		}
		rain.shift(east, north);
		snow.shift(east, north);
	}

	// Which region each tile of the loaded scene is in, read from the map for each new scene.
	private Climate climate(WorldView wv)
	{
		if (climate == null || !climate.isFor(wv))
		{
			climate = new Climate(climateMap, wv.getBaseX(), wv.getBaseY());
		}
		return climate;
	}

	// For the debug plugin.
	Place place()
	{
		return place;
	}

	boolean isWintertodtUp()
	{
		return wintertodtUp;
	}

	List<Sky> skies()
	{
		return skies;
	}

	private boolean isIndoors()
	{
		LocalPoint lp = playerPoint();
		return lp != null && Terrain.isRoofed(client.getTopLevelWorldView(), lp.getSceneX(), lp.getSceneY());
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
		return rain.landedCount() == 0 && snow.landedCount() == 0;
	}

	// The ground and roofs on the player's floor.
	private Terrain terrain()
	{
		WorldView wv = client.getTopLevelWorldView();
		if (roofs == null)
		{
			roofs = new Roofs(wv);
		}
		if (terrain == null || terrain.plane != wv.getPlane())
		{
			terrain = new Terrain(wv, roofs);
		}
		return terrain;
	}

	private boolean isOutdoors()
	{
		if (client.getGameState() != GameState.LOGGED_IN || client.getTopLevelWorldView().isInstance())
		{
			return false;
		}
		LocalPoint lp = playerPoint();
		return lp != null && client.getTopLevelWorldView().getBaseY() + lp.getSceneY() < SURFACE_MAX_Y;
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

	// Readies the models in the chosen colours; only ones whose colour changed are made again.
	private void buildModels()
	{
		rain.build(config.rainColour(), hdWeather::setUnlit);
		snow.build(config.snowColour(), hdWeather::setUnlit);
		sand.build(config.sandTint(), hdWeather::setUnlit);
	}

	private void stopWeather()
	{
		for (Sky sky : skies)
		{
			sky.rain.clear();
			sky.snow.clear();
			sky.sand.clear();
		}
		rain.clear();
		snow.clear();
		sand.leaveScene();
		active = false;
	}

	@Provides
	DynamicWeatherConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(DynamicWeatherConfig.class);
	}
}
