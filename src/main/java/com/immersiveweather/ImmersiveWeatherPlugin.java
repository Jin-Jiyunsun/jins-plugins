package com.immersiveweather;

import com.google.inject.Provides;
import java.awt.Color;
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
	name = "Immersive Weather",
	description = "Regional weather that comes and goes, drawn in the game world",
	tags = {"weather", "rain", "snow", "sandstorm", "immersion"}
)
public class ImmersiveWeatherPlugin extends Plugin
{
	// Drops are hidden while they're closer than this to the camera, so none fill the screen.
	static final int NEAR_CAMERA = 200;
	// Surface world map rows end below this y; higher rows are caves and dungeons.
	private static final int SURFACE_MAX_Y = 4160;
	// How long the weather takes to change when the player picks another type or crosses into another region.
	private static final float TYPE_BLEND_SECONDS = 10;
	private static final float QUICK_FADE_SECONDS = 1;
	// How long Wintertodt's blizzard takes to build up or die down, in milliseconds.
	private static final long WINTERTODT_CHANGE = 15_000;
	// How many tiles from the player other skies are looked for, which is as far as drops land.
	private static final int REACH = 20;

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private ImmersiveWeatherConfig config;

	@Inject
	private HdWeather hdWeather;

	final WeatherClock clock = new WeatherClock();

	@Inject
	Rain rain;

	@Inject
	Snow snow;

	@Inject
	Sand sand;

	// Only the debug plugin changes it.
	int nearCamera = NEAR_CAMERA;
	// What each type looks like; only the debug plugin changes it.
	Function<WeatherType, WeatherSettings> looks = type -> type.settings;
	private boolean built;
	private boolean active;
	private boolean indoors;
	private long lastFrame;
	// The weather over each place near the player, and the one they're in; none until they're outdoors.
	private final List<Sky> skies = new ArrayList<>();
	private Sky home;
	private Climate climate;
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
		hdWeather.start();
	}

	@Override
	protected void shutDown()
	{
		clientThread.invoke(() ->
		{
			reset();
			skies.clear();
			home = null;
		});
		hdWeather.stop();
	}

	@Subscribe
	public void onGameTick(GameTick tick)
	{
		boolean wasIndoors = indoors;
		indoors = isIndoors();
		if (indoors && !wasIndoors)
		{
			for (Sky sky : skies)
			{
				rain.leaveRoofs(sky.rain);
				snow.leaveRoofs(sky.snow);
			}
		}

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
		if (climate == null || !climate.isFor(wv))
		{
			climate = new Climate(wv);
		}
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
		for (int dx = -REACH; natural && dx <= REACH; dx += 2)
		{
			for (int dy = -REACH; dy <= REACH; dy += 2)
			{
				near.add(climate.at(sceneX + dx, sceneY + dy));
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
		// A scene load (loading lines, renderer switches) stops drawing our models; rebuild on the next tick.
		if (event.getGameState() == GameState.LOADING)
		{
			reset();
		}
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (!ImmersiveWeatherConfig.GROUP.equals(event.getGroup()))
		{
			return;
		}
		clientThread.invoke(() ->
		{
			// Changes of type are picked up on the next tick.
			if (event.getKey().equals("rainColour") || event.getKey().equals("snowColour") || event.getKey().equals("sandTint"))
			{
				// Rebuilt in the new colour on the next tick.
				reset();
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

	@Subscribe
	public void onBeforeRender(BeforeRender event)
	{
		long now = System.nanoTime();
		float dt = Math.min((now - lastFrame) / 1e9f, 0.1f);
		lastFrame = now;
		if (!active)
		{
			return;
		}

		WorldView wv = client.getTopLevelWorldView();
		LocalPoint centre = playerPoint();
		if (centre == null || climate == null)
		{
			return;
		}

		View view = new View(client, wv, climate, centre, indoors, nearCamera, dt);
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
		WorldView wv = client.getTopLevelWorldView();
		LocalPoint lp = playerPoint();
		return lp != null && Falling.roofHeight(wv, lp, wv.getPlane(), Perspective.getTileHeight(client, lp, wv.getPlane())) > 0;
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
			rain.build(config.rainColour(), hdWeather::setUnlit);
			snow.build(config.snowColour(), hdWeather::setUnlit);
			sand.build(config.sandTint(), hdWeather::setUnlit);
			built = true;
		}
		active = true;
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
		sand.clear();
		active = false;
	}

	// Stops the weather and lets go of the models. While the plugin runs, both come back on the next tick.
	private void reset()
	{
		stopWeather();
		built = false;
		hdWeather.forgetModels();
	}

	@Provides
	ImmersiveWeatherConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(ImmersiveWeatherConfig.class);
	}
}
