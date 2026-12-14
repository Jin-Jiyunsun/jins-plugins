package com.immersiveweather;

import com.google.inject.Provides;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import javax.inject.Inject;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.Constants;
import net.runelite.api.GameState;
import net.runelite.api.Model;
import net.runelite.api.Perspective;
import net.runelite.api.Player;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.BeforeRender;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;

@Slf4j
@PluginDescriptor(
	name = "Immersive Weather",
	description = "Regional weather that comes and goes, drawn in the game world",
	tags = {"weather", "rain", "immersion"}
)
public class ImmersiveWeatherPlugin extends Plugin
{
	private static final int RADIUS = 20 * Perspective.LOCAL_TILE_SIZE;
	private static final int START_HEIGHT = 3000;
	// Wind direction as a unit vector: x is east, y is north.
	private static final double WIND_DIR_X = 2 / Math.sqrt(5);
	private static final double WIND_DIR_Y = 1 / Math.sqrt(5);
	private static final int STREAK_LENGTH = 60;
	// Drops are hidden while they're closer than this to the camera, so none fill the screen.
	static final int NEAR_CAMERA = 200;
	// Roof heights aren't known, so a roof is taken to be about one storey above its top floor.
	private static final int ROOF_ABOVE_FLOOR = 300;
	// While you're indoors a drop looks this many times for an open spot.
	private static final int PLACE_TRIES = 5;
	private static final float SPLASH_FRAME_SECONDS = 0.05f;
	// Surface world map rows end below this y; higher rows are caves and dungeons.
	private static final int SURFACE_MAX_Y = 4160;
	// Temporary shower cycle on the real-time clock: ramp up, peak, ramp down, then dry.
	private static final long RAMP_MS = 30_000;
	private static final long PEAK_MS = 10_000;
	private static final long DRY_MS = 10_000;
	private static final long SHOWER_MS = RAMP_MS + PEAK_MS + RAMP_MS;
	// The share of the peak's drops in the opening drizzle, and the part of the ramp it sets in over.
	private static final float DRIZZLE = 0.18f;
	private static final float DRIZZLE_RAMP = 0.17f;
	// How long one rain type takes to blend into another.
	private static final float TYPE_BLEND_SECONDS = 10;
	private static final int MAX_ANGLE = 60;
	private static final float QUICK_FADE_SECONDS = 1;
	// Adding more drops than this in one frame spreads them through the air instead of starting them at the top.
	private static final int BURST = 50;

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private ImmersiveWeatherConfig config;

	@Inject
	private HdWeather hdWeather;

	private final List<RainDrop> drops = new ArrayList<>();
	// How many of the drops are on their last fall.
	private int lastDrops;
	private final List<Splash> splashes = new ArrayList<>();
	// A streak for each whole degree of lean.
	private Model[] streaks;
	private Model hiddenDrop;
	// The frames of each splash shape.
	private Model[][] splashShapes;
	// The shape every splash uses, or -1 for a random one; only the debug plugin changes it.
	int splashShape = -1;
	// Stops the cycle at the shower's peak; only the debug plugin changes it.
	boolean holdPeak;
	// Only the debug plugin changes it.
	int nearCamera = NEAR_CAMERA;
	private boolean raining;
	// On a roofed tile: the floors above are hidden, so no rain falls over any roof.
	private boolean indoors;
	// The rain now, on its way from one set of settings to another.
	private RainSettings rain;
	private RainSettings blendFrom;
	private RainSettings blendTo;
	private long blendStart;
	private float blendSeconds;
	private int targetDrops;
	private long lastFrame;

	@Override
	protected void startUp()
	{
		lastFrame = System.nanoTime();
		rain = blendFrom = blendTo = RainSettings.of(config);
		blendSeconds = 0;
		hdWeather.start();
	}

	@Override
	protected void shutDown()
	{
		clientThread.invoke(() ->
		{
			stopRain();
			dropModels();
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
			// End drops already over a roof; they're placed again next frame, without a splash.
			for (RainDrop drop : drops)
			{
				if (drop.stopHeight > 0)
				{
					// Scattered, as a whole roof's worth would otherwise fall together from now on.
					drop.height = drop.stopHeight - ThreadLocalRandom.current().nextInt(START_HEIGHT);
				}
			}
		}

		boolean shouldRain = isOutdoors();
		if (shouldRain && !raining)
		{
			startRain();
		}
		else if (!shouldRain && raining)
		{
			stopRain();
		}

		// 117 HD's fog and dimmed light fade over what's left of the shower's ramp up or down.
		// Outside the ramps, such as after a settings change, they fade quickly.
		long t = cycleMillis();
		boolean building = t < RAMP_MS + PEAK_MS;
		float fade = Math.max(Math.max(QUICK_FADE_SECONDS, blendLeft()), ((building ? RAMP_MS : SHOWER_MS) - t) / 1000f);
		if (!shouldRain)
		{
			hdWeather.clearFog(QUICK_FADE_SECONDS);
			hdWeather.clearLight(QUICK_FADE_SECONDS);
		}
		else if (building)
		{
			hdWeather.setFog(Math.round(blendTo.fogDepth), config.fogColour(), Math.round(blendTo.groundFog), fade);
			hdWeather.setLight(Math.round(blendTo.sunlight), Math.round(blendTo.ambientLight), fade);
		}
		else
		{
			hdWeather.clearFog(fade);
			hdWeather.clearLight(fade);
		}
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		// A scene load (loading lines, renderer switches) stops drawing the drops; rebuild on the next tick.
		if (event.getGameState() == GameState.LOADING)
		{
			stopRain();
			dropModels();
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
			if (event.getKey().equals("rainColour"))
			{
				// Rebuilt in the new colour on the next tick.
				stopRain();
				dropModels();
			}
			else
			{
				blend(event.getKey().equals("rainType") ? TYPE_BLEND_SECONDS : QUICK_FADE_SECONDS);
			}
		});
	}

	// Starts moving from the rain as it is now to the settings.
	private void blend(float seconds)
	{
		blendSeconds = Math.max(seconds, blendLeft());
		blendFrom = rain;
		blendTo = RainSettings.of(config);
		// Rain that clears up keeps falling the way it did, and new rain starts out falling its own way.
		if (blendTo.drops == 0)
		{
			blendTo = blendTo.fallingLike(blendFrom);
		}
		else if (blendFrom.drops == 0)
		{
			blendFrom = blendFrom.fallingLike(blendTo);
		}
		blendStart = System.nanoTime();
	}

	private float blendLeft()
	{
		return Math.max(0, blendSeconds - (System.nanoTime() - blendStart) / 1e9f);
	}

	@Subscribe
	public void onBeforeRender(BeforeRender event)
	{
		long now = System.nanoTime();
		float dt = Math.min((now - lastFrame) / 1e9f, 0.1f);
		lastFrame = now;
		float left = blendLeft();
		rain = left > 0 ? RainSettings.mix(blendFrom, blendTo, 1 - left / blendSeconds) : blendTo;
		if (!raining)
		{
			return;
		}

		Player player = client.getLocalPlayer();
		if (player == null)
		{
			return;
		}
		WorldView wv = client.getTopLevelWorldView();
		LocalPoint centre = LocalPoint.fromWorld(wv, player.getWorldLocation());
		if (centre == null)
		{
			return;
		}

		updateSplashes(dt);

		// Drops are added as the shower builds, and removed as they land while it eases off.
		int target = Math.round(rain.drops * showerStrength());
		targetDrops = target;
		matchDropCount(target, wv, centre);

		float camX = client.getCameraFpX();
		float camY = client.getCameraFpY();
		float camZ = client.getCameraFpZ();
		ThreadLocalRandom r = ThreadLocalRandom.current();
		Iterator<RainDrop> it = drops.iterator();
		while (it.hasNext())
		{
			RainDrop drop = it.next();
			drop.height -= rain.fallSpeed * Perspective.LOCAL_TILE_SIZE * dt;
			if (drop.height <= drop.stopHeight)
			{
				if (drop.stopHeight == 0 && r.nextFloat() * 100 < rain.splashes)
				{
					splash(drop, wv);
				}
				if (drop.last)
				{
					client.removeRuneLiteObject(drop);
					it.remove();
					lastDrops--;
					continue;
				}
				// Carries on from how far past the ground it got, so drops landing in the same frame stay apart.
				place(drop, wv, centre, START_HEIGHT + drop.height - drop.stopHeight);
			}
			move(drop);
			// Measured from the streak's middle.
			float dx = drop.getX() - camX;
			float dy = drop.getY() - camY;
			float dz = drop.getZ() - STREAK_LENGTH / 2f - camZ;
			boolean near = dx * dx + dy * dy + dz * dz < nearCamera * nearCamera;
			drop.setModel(near ? hiddenDrop : streaks[drop.angle]);
		}
	}

	// All drops take the same time to fall, so any that bunch up stay bunched up. Drops are therefore let go
	// at random, and new ones start at random heights.
	private void matchDropCount(int target, WorldView wv, LocalPoint centre)
	{
		ThreadLocalRandom r = ThreadLocalRandom.current();
		while (drops.size() - lastDrops > target)
		{
			RainDrop drop = drops.get(r.nextInt(drops.size()));
			if (!drop.last)
			{
				drop.last = true;
				lastDrops++;
			}
		}
		// A few new drops start out of sight above the others; a lot at once fill the air right away.
		int above = target - (drops.size() - lastDrops) > BURST ? 0 : START_HEIGHT;
		while (drops.size() - lastDrops < target)
		{
			addDrop(wv, centre, above + r.nextInt(START_HEIGHT));
		}
	}

	// Sideways travel along one axis for each unit fallen.
	private static float drift(int angle, double windDir)
	{
		return (float) (Math.tan(Math.toRadians(angle)) * windDir);
	}

	private void move(RainDrop drop)
	{
		drop.setX(drop.landX - (int) (drop.driftX * drop.height));
		drop.setY(drop.landY - (int) (drop.driftY * drop.height));
		drop.setZ(drop.ground - (int) drop.height);
	}

	private void splash(RainDrop drop, WorldView wv)
	{
		ThreadLocalRandom r = ThreadLocalRandom.current();
		int shape = splashShape >= 0 ? splashShape : r.nextInt(splashShapes.length);
		Splash splash = new Splash(splashShapes[shape]);
		splash.setLocation(new LocalPoint(drop.landX, drop.landY, wv), drop.getLevel());
		splash.setZ(drop.ground);
		// Slanted rain splashes onwards, give or take 15 degrees; otherwise any way round will do.
		boolean downwind = shape == RainModels.SIDEWAYS && (drop.driftX != 0 || drop.driftY != 0);
		splash.setOrientation(downwind ? r.nextInt(-85, 86) & 2047 : r.nextInt(2048));
		splashes.add(splash);
		client.registerRuneLiteObject(splash);
	}

	private void updateSplashes(float dt)
	{
		Iterator<Splash> it = splashes.iterator();
		while (it.hasNext())
		{
			Splash splash = it.next();
			splash.age += dt;
			int frame = (int) (splash.age / SPLASH_FRAME_SECONDS);
			if (frame >= splash.frameCount())
			{
				client.removeRuneLiteObject(splash);
				it.remove();
			}
			else
			{
				splash.frame = frame;
			}
		}
	}

	private void place(RainDrop drop, WorldView wv, LocalPoint centre, float height)
	{
		ThreadLocalRandom r = ThreadLocalRandom.current();
		int plane = wv.getPlane();
		int x;
		int y;
		LocalPoint lp;
		int ground;
		int stop;
		int tries = 0;
		do
		{
			x = centre.getX() + r.nextInt(-RADIUS, RADIUS + 1);
			y = centre.getY() + r.nextInt(-RADIUS, RADIUS + 1);
			lp = new LocalPoint(x, y, wv);
			ground = Perspective.getTileHeight(client, lp, plane);
			stop = roofHeight(wv, lp, plane, ground);
		}
		while (indoors && stop > 0 && ++tries < PLACE_TRIES);
		drop.setLocation(lp, plane);
		drop.ground = ground;
		drop.landX = x;
		drop.landY = y;
		drop.stopHeight = stop;
		// Kept for the whole fall, so a streak always points the way it moves.
		int angle = currentAngle();
		drop.angle = angle;
		drop.setModel(streaks[angle]);
		drop.driftX = drift(angle, WIND_DIR_X);
		drop.driftY = drift(angle, WIND_DIR_Y);
		drop.height = height;
	}

	// For the debug plugin.
	int dropCount()
	{
		return drops.size();
	}

	int targetDrops()
	{
		return targetDrops;
	}

	int peakDrops()
	{
		return Math.round(rain.drops);
	}

	int splashCount()
	{
		return splashes.size();
	}

	// How far into the shower cycle it is.
	long cycleMillis()
	{
		return holdPeak ? RAMP_MS : System.currentTimeMillis() % (SHOWER_MS + DRY_MS);
	}

	// 0 to 1: the share of the peak's drops falling at this moment of the cycle.
	// A drizzle sets in, holds for a while, then builds ever faster to the peak.
	float showerStrength()
	{
		float ramp = showerRamp();
		float start = Math.min(1, ramp / DRIZZLE_RAMP);
		// Eased at both ends, so the first drops don't arrive all at once.
		float drizzle = start * start * (3 - 2 * start);
		return (float) (DRIZZLE * drizzle + (1 - DRIZZLE) * Math.pow(ramp, 2.2));
	}

	// 0 to 1: how far the shower has built up, rising and falling evenly on the ramps.
	private float showerRamp()
	{
		long t = cycleMillis();
		if (t >= SHOWER_MS)
		{
			return 0;
		}
		return Math.min(1, Math.min(t, SHOWER_MS - t) / (float) RAMP_MS);
	}

	// Degrees from vertical for drops starting now: straight down as a shower starts, the full angle at its peak.
	int currentAngle()
	{
		return Math.min(MAX_ANGLE, Math.round(rain.angle * showerRamp()));
	}

	// Height above the ground where a drop meets the roof, or 0 if the tile is open.
	// Floors above are hidden while you're indoors, so the building's full height is used.
	private static int roofHeight(WorldView wv, LocalPoint lp, int plane, int ground)
	{
		int sx = lp.getSceneX();
		int sy = lp.getSceneY();
		if (sx < 0 || sy < 0 || sx >= wv.getSizeX() || sy >= wv.getSizeY())
		{
			return 0;
		}
		byte[][][] settings = wv.getTileSettings();
		int top = plane;
		while (top < settings.length && (settings[top][sx][sy] & Constants.TILE_FLAG_UNDER_ROOF) != 0)
		{
			top++;
		}
		if (top == plane)
		{
			return 0;
		}
		// The highest roofed floor is the one below where the flags stop.
		int topFloor = wv.getTileHeights()[top - 1][sx][sy];
		return ground - topFloor + ROOF_ABOVE_FLOOR;
	}

	private boolean isIndoors()
	{
		Player player = client.getLocalPlayer();
		if (player == null)
		{
			return false;
		}
		WorldView wv = client.getTopLevelWorldView();
		LocalPoint lp = LocalPoint.fromWorld(wv, player.getWorldLocation());
		return lp != null && roofHeight(wv, lp, wv.getPlane(), Perspective.getTileHeight(client, lp, wv.getPlane())) > 0;
	}

	private boolean isOutdoors()
	{
		if (client.getGameState() != GameState.LOGGED_IN || client.getTopLevelWorldView().isInstance())
		{
			return false;
		}
		Player player = client.getLocalPlayer();
		if (player == null)
		{
			return false;
		}
		WorldPoint wp = player.getWorldLocation();
		return wp.getY() < SURFACE_MAX_Y;
	}

	private void startRain()
	{
		if (streaks == null)
		{
			RainModels models = new RainModels(client, config.rainColour());
			streaks = new Model[MAX_ANGLE + 1];
			for (int angle = 0; angle <= MAX_ANGLE; angle++)
			{
				// The top trails the bottom, against the direction of travel.
				streaks[angle] = models.drop(STREAK_LENGTH, -drift(angle, WIND_DIR_X) * STREAK_LENGTH, -drift(angle, WIND_DIR_Y) * STREAK_LENGTH);
			}
			splashShapes = models.splashes(Math.toDegrees(Math.atan2(WIND_DIR_Y, WIND_DIR_X)));
			hiddenDrop = models.empty();
			if (streaks[0] == null || splashShapes == null || hiddenDrop == null)
			{
				log.debug("Rain models did not load");
				dropModels();
				return;
			}
			hdWeather.setUnlit(streaks);
			for (Model[] frames : splashShapes)
			{
				hdWeather.setUnlit(frames);
			}
		}
		raining = true;
	}

	private void addDrop(WorldView wv, LocalPoint centre, float height)
	{
		RainDrop drop = new RainDrop();
		// Unrotated, so every streak leans with the wind.
		drop.setOrientation(0);
		place(drop, wv, centre, height);
		move(drop);
		drops.add(drop);
		client.registerRuneLiteObject(drop);
	}

	private void stopRain()
	{
		for (RainDrop drop : drops)
		{
			client.removeRuneLiteObject(drop);
		}
		drops.clear();
		lastDrops = 0;
		for (Splash splash : splashes)
		{
			client.removeRuneLiteObject(splash);
		}
		splashes.clear();
		targetDrops = 0;
		raining = false;
	}

	private void dropModels()
	{
		streaks = null;
		hiddenDrop = null;
		splashShapes = null;
		hdWeather.forgetModels();
	}

	@Provides
	ImmersiveWeatherConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(ImmersiveWeatherConfig.class);
	}
}
