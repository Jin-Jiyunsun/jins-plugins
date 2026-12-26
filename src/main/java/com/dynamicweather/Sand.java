package com.dynamicweather;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import javax.inject.Inject;
import lombok.RequiredArgsConstructor;
import net.runelite.api.Client;
import net.runelite.api.Perspective;

// Fine sand blowing past in a sandstorm: tiny round specks, thickest near the ground, gathered into waves rolling with
// the wind. 117 HD's fog does the rest.
class Sand
{
	// Where it blows to, counted from east to north: south-west, the way 117 HD's desert plants lean.
	static final float WIND_DEGREES = 225;
	// How many tiles from the player it blows.
	static final float RADIUS = 32;
	// How high it reaches, in local units.
	static final float HEIGHT = 450;
	static final float SIZE = 2;
	static final Color COLOUR = new Color(0xE0B679);
	// About how many seconds sand lasts over water, with any docks and boats in it, and how many it then takes to shrink away, or to grow back over land.
	static final float WATER_SECONDS = 0.8f;
	private static final float WATER_FADE = 0.5f;
	// Sand in a building's shelter shrinks away over this much height below its top. The top is up to this much higher or
	// lower for each speck, so the sand comes back bit by bit where the shelter ends.
	private static final float SHELTER_FADE = 70;
	private static final float SHELTER_SPREAD = 60;
	// Sand in a gap between waves or too far off stays there for a while, so it's only looked at again after 4 to 7 frames.
	private static final int HIDDEN_FRAMES = 4;
	private static final int HIDDEN_SPREAD = 4;
	// Specks shrink away over this many tiles before they're too far from the player, but no more than this share of the way.
	private static final float EDGE_TILES = 3;
	private static final float EDGE_SHARE = 0.3f;
	// Where weathers overlap, each speck goes at its own point, shrinking away over this share of the overlap.
	private static final float BORDER_FADE = 0.35f;
	// Gusts carry sand no further than this in a frame, in seconds of their full speed.
	private static final float MOST_CARRIED = 0.5f;
	static final float HD_SATURATION = 0.4f;
	static final float HD_LIGHTNESS = 0.75f;
	static final float HD_SUN_LIGHTNESS = 0.56f;
	// Percent of it skimming over the dunes, and how high that reaches.
	static final float LOW_SHARE = 85;
	static final float LOW_HEIGHT = 60;
	// How far it swirls up and down, and from side to side.
	static final float BOB = 25;
	static final float WEAVE = 40;
	// How much speeds differ, in percent either way.
	static final float SPEED_VARIATION = 15;
	// How steeply it rises ahead of cliffs and sinks behind them, as a share of the distance across.
	static final float CLIMB = 0.6f;
	// How many tiles thick most of a wave's sand is from front to back, and how many tiles apart waves are on average.
	static final float WAVE_THICKNESS = 4.5f;
	// How much thinner a gust squeezes them than a lull, as a share. They spread out again as it passes.
	static final float WAVE_SQUEEZE = 0.45f;
	static final float WAVE_LENGTH = 18;
	// How far a passing wave lifts sand at the wind's average strength, and how fast waves and the sand in them go, as a
	// share of the wind's speed.
	static final float WAVE_HEIGHT = 50;
	static final float WAVE_SPEED = 1;
	// The share of the sand blowing along on its own instead of in waves.
	static final float WAVE_STRAYS = 0.1f;
	// Weather with less sand than this has looser waves.
	static final float WAVE_SAND = 7000;
	// How far sand travels for each radian of its swirling.
	private static final float SWIRL_TRAVEL = 150;
	private static final float LEAST_HEIGHT = 3;
	// Specks this far from the camera have their full size.
	private static final float FULL_SIZE_DISTANCE = 1000;
	// Further than these they have fewer sides.
	private static final float ROUND_DISTANCE = 1000;
	private static final float FAR_DISTANCE = 2000;
	// Sand blown in through a doorway stays below this height, in local units.
	private static final float DOOR_HEIGHT = 170;
	// Adding more than this in one frame spreads it through the air instead of letting it blow in.
	private static final int BURST = 50;

	// Only the debug plugin changes these.
	float windDegrees = WIND_DEGREES;
	Color colour = COLOUR;
	float radius = RADIUS;
	float height = HEIGHT;
	// Specks drawn this frame, for the debug plugin.
	int drawn;
	// Whether 117 HD is lighting the scene, whether it dims its sun in bad weather and whether it's night there.
	boolean lit;
	boolean dimmed;
	boolean night;
	// The shares of the colour's saturation and lightness to use there, and of its lightness in full sun.
	float hdSaturation = HD_SATURATION;
	float hdLightness = HD_LIGHTNESS;
	float hdSunLightness = HD_SUN_LIGHTNESS;
	float size = SIZE;
	float lowShare = LOW_SHARE;
	float lowHeight = LOW_HEIGHT;
	float bob = BOB;
	float weave = WEAVE;
	float speedVariation = SPEED_VARIATION;
	float climb = CLIMB;
	float waveThickness = WAVE_THICKNESS;
	float waveLength = WAVE_LENGTH;
	float waveSqueeze = WAVE_SQUEEZE;
	float waterSeconds = WATER_SECONDS;
	float waveHeight = WAVE_HEIGHT;
	float waveSpeed = WAVE_SPEED;
	float waveStrays = WAVE_STRAYS;
	final SandWaves front = new SandWaves();
	final Whirlwinds whirlwinds = new Whirlwinds();
	final DustDevils dustDevils = new DustDevils();

	private final Client client;
	private final DayNight models;
	// How low the wind reaches at each tile corner, and the floor and climb it was worked out for.
	private float[][] flow;
	private int flowPlane;
	private float flowClimb;
	// How much of its speed sand keeps at each tile corner, going up or down the flow with the wind it was worked out for.
	private float[][] slowing;
	private float slowingWind;
	// Where it gets into buildings, looked for once a tick, and the way it blew then.
	private final Doorways doorways = new Doorways();
	private int doorwaysTick = -1;
	final Shelter shelter = new Shelter();

	@Inject
	Sand(Client client)
	{
		this.client = client;
		models = new DayNight(client);
	}

	private static class Grain
	{
		// Where it is, in scene coordinates, and its height above the ground there.
		private float east;
		private float north;
		private float height;
		// Which of the sand it is, from 0 to 1. The first of it strays from the waves, and the last is left out first
		// where they thin out.
		private float order;
		// How many tiles into a building it gets.
		private float inside;
		// Its size and speed next to the others.
		private float size;
		private float pace;
		// Where in its swirling it is.
		private float phase;
		// Not replaced once it has blown past.
		private boolean last;
		// Let go when it was night in 117 HD.
		private boolean night;
		// It shows this far from the player, in local units, as with drops. It blows through a square just that big around
		// them, so sand that would never be seen isn't moved.
		private float within;
		// For how many more frames it's known not to show.
		private int hidden;
		// How far it is from being all there to having shrunk away over water, in seconds, or under 0 when it's new.
		private float wet;
		// How long it is since it was last looked at, in seconds, while it was hidden.
		private float unseen;
	}

	// One sky's sand.
	@RequiredArgsConstructor
	static class Layer
	{
		private final Sky sky;
		private final List<Grain> grains = new ArrayList<>();
		// How much of it is on its last way past.
		private int last;
		// How far its waves have rolled: whole waves, and the rest in local units. Then how much of its sand is in them.
		private int wavesRolled;
		private float rolled;
		private float gathered;
		// The spot the waves are measured from, which moves with the scene and with gusts.
		private float originEast;
		private float originNorth;
		// How far gusts had carried sand where the player was, along the wind and to its side, or none known yet.
		private float carried = Float.NaN;
		private float turned;

		boolean isEmpty()
		{
			return grains.isEmpty();
		}

		void clear()
		{
			grains.clear();
			last = 0;
		}

		int count()
		{
			return grains.size();
		}
	}

	// Readies the models in its colours, replacing any in others.
	void build()
	{
		short[] usual = HdColour.even(lit ? HdColour.soften(colour, hdSaturation, hdLightness) : colour);
		models.build(lit && !dimmed ? HdColour.even(HdColour.soften(colour, hdSaturation, hdSunLightness)) : usual, usual);
	}

	void begin(View view)
	{
		models.begin(view);
		drawn = 0;
	}

	void end()
	{
		models.end();
	}

	// Takes the objects out of a scene that's being loaded; everything is put back on the next frame drawn.
	// The ground the sand flows over is worked out again for the new scene.
	void leaveScene()
	{
		drawn = 0;
		flow = null;
		shelter.forget();
		models.clear();
	}

	// Moves one sky's sand by the given local units, as the scene's corner moved the other way.
	static void shift(Layer layer, int east, int north)
	{
		layer.originEast += east;
		layer.originNorth += north;
		for (Grain grain : layer.grains)
		{
			grain.east += east;
			grain.north += north;
		}
	}

	// Takes it all out of the scene and lets go of the models.
	void discard()
	{
		leaveScene();
		models.discard();
	}

	// Moves and draws one sky's sand. The target is how much there should be, speed is in tiles per second, and gust is
	// how much is added to that by the strongest gusts.
	void update(View view, Layer layer, int target, float speed, float gust, Gusts gusts)
	{
		if (target == 0 && layer.isEmpty())
		{
			return;
		}
		Gusts.Front wind = gusts.front(windDegrees, view.wv.getBaseX(), view.wv.getBaseY());
		float windEast = wind.east;
		float windNorth = wind.north;
		matchCount(view, layer, inSquares(target), windEast, windNorth);
		if (flow == null || flowPlane != view.wv.getPlane() || flowClimb != climb)
		{
			flowPlane = view.wv.getPlane();
			flowClimb = climb;
			flow = flowOver(view.terrain.corners(), climb * Perspective.LOCAL_TILE_SIZE);
			slowing = null;
		}
		if (slowing == null || slowingWind != windDegrees)
		{
			slowingWind = windDegrees;
			slowing = slowingOver(flow, windEast, windNorth);
		}

		float length = waveLength * Perspective.LOCAL_TILE_SIZE;
		float share = Math.min(1, target / WAVE_SAND);
		layer.gathered = share;
		// Sand keeps up with its waves, or it would race through the gaps between them.
		float step = speed * (1 + (waveSpeed - 1) * share) * Perspective.LOCAL_TILE_SIZE * view.dt;
		layer.rolled += step;
		int whole = (int) Math.floor(layer.rolled / length);
		layer.wavesRolled += whole;
		layer.rolled -= whole * length;

		// Gusts carry all of it along as they do where the player is. The difference elsewhere is added when it's drawn,
		// so it's only ever small.
		gust *= Perspective.LOCAL_TILE_SIZE;
		double here = wind.timeAt(view.centre.getX(), view.centre.getY());
		float carried = wind.carried(here);
		float turned = wind.turned(here);
		float gustEast = 0;
		float gustNorth = 0;
		// Unless the gusts skipped to another time, which would move all of it at once.
		if (Math.abs(carried - layer.carried) < MOST_CARRIED)
		{
			float along = (carried - layer.carried) * gust;
			float aside = (turned - layer.turned) * gust;
			gustEast = windEast * along - windNorth * aside;
			gustNorth = windNorth * along + windEast * aside;
			layer.originEast += gustEast;
			layer.originNorth += gustNorth;
		}
		layer.carried = carried;
		layer.turned = turned;

		if (layer.gathered > 0)
		{
			float middle = (view.centre.getX() - layer.originEast) * windEast + (view.centre.getY() - layer.originNorth) * windNorth;
			// Room for the corners of the square.
			front.ready((middle - layer.rolled) / length, radius * 1.5f / waveLength, layer.wavesRolled);
			float across = (view.centre.getY() - layer.originNorth) * windEast - (view.centre.getX() - layer.originEast) * windNorth;
			front.bend(across / Perspective.LOCAL_TILE_SIZE, radius * 1.5f + 2);
		}
		if (doorwaysTick != client.getTickCount())
		{
			doorwaysTick = client.getTickCount();
			doorways.find(view.wv, view.terrain, view.centre, Math.round(radius), windEast, windNorth);
		}
		shelter.find(view.terrain, view.wv.getSizeX(), view.wv.getSizeY(), windEast, windNorth);
		whirlwinds.ready(view.wv.getBaseX(), view.wv.getBaseY(), view.wv.getSizeX(), System.currentTimeMillis());
		Iterator<Grain> it = layer.grains.iterator();
		while (it.hasNext())
		{
			Grain grain = it.next();
			grain.east += gustEast;
			grain.north += gustNorth;
			float dx = grain.east - view.centre.getX();
			float dy = grain.north - view.centre.getY();
			// Going up or down takes up some of its speed, so it doesn't race over slopes.
			float travel = step * grain.pace * sample(slowing, grain.east, grain.north);
			grain.east += windEast * travel;
			grain.north += windNorth * travel;
			grain.phase += travel / SWIRL_TRAVEL;
			dx += windEast * travel;
			dy += windNorth * travel;
			if (Math.max(Math.abs(dx), Math.abs(dy)) > grain.within)
			{
				if (grain.last)
				{
					it.remove();
					layer.last--;
					continue;
				}
				// Comes back in on the other side as something new.
				grain.east = view.centre.getX() + wrap(dx, grain.within);
				grain.north = view.centre.getY() + wrap(dy, grain.within);
				dress(grain);
			}
			else if (grain.hidden > 0)
			{
				grain.hidden--;
				grain.unseen += view.dt;
			}
			else
			{
				draw(grain, view, layer, wind, gust);
			}
		}
		// Light sand has thinner ones.
		dustDevils.draw(view.wv.getBaseX(), view.wv.getBaseY(), view.centre.getX(), view.centre.getY(), radius,
			(float) Math.sqrt(share), windEast, windNorth, System.currentTimeMillis(),
			(east, north) -> view.climate.isGroundAt((int) east >> Perspective.LOCAL_COORD_BITS, (int) north >> Perspective.LOCAL_COORD_BITS),
			(east, north, up, size) -> drawSpeck(view, layer, east, north, up, size));
	}

	// Draws a speck of a dust devil, unless it would be in a building or where another sky has the say.
	private void drawSpeck(View view, Layer layer, float east, float north, float up, float size)
	{
		int sceneX = (int) east >> Perspective.LOCAL_COORD_BITS;
		int sceneY = (int) north >> Perspective.LOCAL_COORD_BITS;
		if (sceneX < 0 || sceneY < 0 || sceneX >= view.wv.getSizeX() || sceneY >= view.wv.getSizeY())
		{
			return;
		}
		size *= view.climate.shareAt(layer.sky.place, east, north);
		if (size < 0.05f)
		{
			return;
		}
		int ground = view.terrain.height((int) east, (int) north);
		float height = Math.max(LEAST_HEIGHT, up);
		float distance = view.distance(east, ground - height, north, this.size * size);
		if (distance < 0 || view.terrain.roofHeight((int) east, (int) north, ground) > 0)
		{
			return;
		}
		addSpeck(east, ground - height, north, size, distance, night);
	}

	// Specks near the camera shrink, so they look no bigger than the ones further off.
	private void addSpeck(float east, float down, float north, float size, float distance, boolean night)
	{
		float r = this.size * size * Math.min(1, distance / FULL_SIZE_DISTANCE);
		models.of(night).addBall(east, down, north, r, distance < ROUND_DISTANCE ? 8 : distance < FAR_DISTANCE ? 6 : 4);
		drawn++;
	}

	// A smooth surface lying over the ground like the wind does: it starts to rise well before a cliff, never more
	// than the given climb for each tile, and stays above the ground. Heights count downwards, as the game's do.
	private static float[][] flowOver(int[][] ground, float climb)
	{
		int size = ground.length;
		// The highest ground within two tiles, so smoothing it twice by one tile can't sink it into the ground.
		// Found along one way, then along the other.
		int[][] along = new int[size][size];
		for (int x = 0; x < size; x++)
		{
			for (int y = 0; y < size; y++)
			{
				int highest = ground[x][y];
				for (int ny = Math.max(0, y - 2); ny <= Math.min(size - 1, y + 2); ny++)
				{
					highest = Math.min(highest, ground[x][ny]);
				}
				along[x][y] = highest;
			}
		}
		float[][] flow = new float[size][size];
		for (int x = 0; x < size; x++)
		{
			for (int y = 0; y < size; y++)
			{
				int highest = along[x][y];
				for (int nx = Math.max(0, x - 2); nx <= Math.min(size - 1, x + 2); nx++)
				{
					highest = Math.min(highest, along[nx][y]);
				}
				flow[x][y] = highest;
			}
		}
		// Each corner is raised to what its neighbours allow, sweeping once from each end.
		float across = climb * 1.414f;
		for (int step = 1; step >= -1; step -= 2)
		{
			for (int i = 0; i < size * size; i++)
			{
				int tile = step > 0 ? i : size * size - 1 - i;
				int x = tile / size;
				int y = tile % size;
				float height = Math.min(flow[x][y], at(flow, x, y - step) + climb);
				height = Math.min(height, at(flow, x - step, y) + climb);
				height = Math.min(height, at(flow, x - step, y - step) + across);
				flow[x][y] = Math.min(height, at(flow, x - step, y + step) + across);
			}
		}
		return smooth(smooth(flow));
	}

	private static float at(float[][] heights, int x, int y)
	{
		return x < 0 || y < 0 || x >= heights.length || y >= heights.length ? Float.POSITIVE_INFINITY : heights[x][y];
	}

	// Averages each corner with the ones around it.
	private static float[][] smooth(float[][] heights)
	{
		int size = heights.length;
		float[][] smooth = new float[size][size];
		for (int x = 0; x < size; x++)
		{
			for (int y = 0; y < size; y++)
			{
				float total = 0;
				int count = 0;
				for (int nx = Math.max(0, x - 1); nx <= Math.min(size - 1, x + 1); nx++)
				{
					for (int ny = Math.max(0, y - 1); ny <= Math.min(size - 1, y + 1); ny++)
					{
						total += heights[nx][ny];
						count++;
					}
				}
				smooth[x][y] = total / count;
			}
		}
		return smooth;
	}

	// The share of its speed sand keeps at each corner: the flow's slope along the wind, from the corners either side,
	// turns travel along the ground into travel across the map.
	private static float[][] slowingOver(float[][] flow, float windEast, float windNorth)
	{
		int size = flow.length;
		float[][] slowing = new float[size][size];
		for (int x = 0; x < size; x++)
		{
			int west = Math.max(0, x - 1);
			int east = Math.min(size - 1, x + 1);
			for (int y = 0; y < size; y++)
			{
				int south = Math.max(0, y - 1);
				int north = Math.min(size - 1, y + 1);
				float slopeEast = (flow[east][y] - flow[west][y]) / Math.max(1, east - west);
				float slopeNorth = (flow[x][north] - flow[x][south]) / Math.max(1, north - south);
				float rise = (slopeEast * windEast + slopeNorth * windNorth) / Perspective.LOCAL_TILE_SIZE;
				slowing[x][y] = 1 / (float) Math.sqrt(1 + rise * rise);
			}
		}
		return slowing;
	}

	private float flowAt(float east, float north)
	{
		return sample(flow, east, north);
	}

	// A value between the tile corners around a spot.
	static float sample(float[][] corners, float east, float north)
	{
		float x = Math.max(0, Math.min(corners.length - 1.001f, east / Perspective.LOCAL_TILE_SIZE));
		float y = Math.max(0, Math.min(corners[0].length - 1.001f, north / Perspective.LOCAL_TILE_SIZE));
		int tileX = (int) x;
		int tileY = (int) y;
		float dx = x - tileX;
		float dy = y - tileY;
		return (corners[tileX][tileY] * (1 - dx) + corners[tileX + 1][tileY] * dx) * (1 - dy)
			+ (corners[tileX][tileY + 1] * (1 - dx) + corners[tileX + 1][tileY + 1] * dx) * dy;
	}

	private static float wrap(float from, float reach)
	{
		float size = 2 * reach;
		return from - size * (float) Math.floor((from + reach) / size);
	}

	// How big a speck is where there's this share of its weather, so that together they thin out evenly.
	static float atBorder(float share, float order)
	{
		if (share >= 1 || share <= 0)
		{
			return share;
		}
		// Not in the same order as in the waves, or only strays would be left.
		float own = order * 97 % 1;
		return Quick.ease((share * (1 + BORDER_FADE) - own) / BORDER_FADE);
	}

	// How long sand has been over water by the next frame, up to the most that matters. It dries at the same pace, and new
	// sand over water has been there all along.
	static float wet(float before, boolean water, float most, float dt)
	{
		if (before < 0)
		{
			return water ? most : 0;
		}
		return water ? Math.min(most, before + dt) : Math.max(0, before - dt);
	}

	private static void hide(Grain grain)
	{
		// Not all for as long, or they'd all be looked at again in the same frame.
		grain.hidden = HIDDEN_FRAMES - 1 + ThreadLocalRandom.current().nextInt(HIDDEN_SPREAD);
	}

	private void draw(Grain grain, View view, Layer layer, Gusts.Front wind, float gust)
	{
		double time = wind.timeAt(grain.east, grain.north);
		// How much further gusts have carried it than the sand where the player is.
		float blown = (wind.carried(time) - layer.carried) * gust;
		float aside = (wind.turned(time) - layer.turned) * gust;
		float blownEast = wind.east * blown - wind.north * aside;
		float blownNorth = wind.north * blown + wind.east * aside;
		float length = waveLength * Perspective.LOCAL_TILE_SIZE;
		float side = weave * Quick.sin(grain.phase * 0.7f);
		float east = grain.east - wind.north * side;
		float north = grain.north + wind.east * side;
		float lift = 0;
		float shown = 1;
		if (layer.gathered > 0)
		{
			float along = (east - layer.originEast) * wind.east + (north - layer.originNorth) * wind.north;
			float across = (north - layer.originNorth) * wind.east - (east - layer.originEast) * wind.north;
			// Waves gather a little tighter and rise higher in a gust, and sink and spread out in a lull.
			float strength = gust == 0 ? 0.5f : wind.share(time);
			boolean stray = grain.order < waveStrays;
			float thickness = SandWaves.looseness(waveThickness / waveLength) * (1 + waveSqueeze * (0.5f - strength));
			float looseness = 1 - layer.gathered * Math.max(0, 1 - thickness);
			float moved = length * front.move((along - layer.rolled) / length, across / Perspective.LOCAL_TILE_SIZE, looseness);
			if (stray)
			{
				moved = 0;
			}
			else if (front.shown < 0.05f || grain.order > 1 - (1 - waveStrays) * (1 - looseness) * (1 - front.whole))
			{
				hide(grain);
				return;
			}
			east += wind.east * moved;
			north += wind.north * moved;
			if (!stray)
			{
				shown = front.shown;
				lift = waveHeight * layer.gathered * front.whole * front.crest * (0.5f + 1.5f * strength);
			}
		}
		east += blownEast;
		north += blownNorth;
		if (whirlwinds.carry(east, north, wind.east, wind.north, grain.order))
		{
			east = whirlwinds.movedEast;
			north = whirlwinds.movedNorth;
			lift += whirlwinds.lifted;
			shown *= whirlwinds.shown;
			if (shown < 0.05f)
			{
				return;
			}
		}
		float dx = east - view.centre.getX();
		float dy = north - view.centre.getY();
		float out = dx * dx + dy * dy;
		if (out >= grain.within * grain.within)
		{
			hide(grain);
			return;
		}
		float edge = Math.min(EDGE_TILES * Perspective.LOCAL_TILE_SIZE, EDGE_SHARE * grain.within);
		if (out > (grain.within - edge) * (grain.within - edge))
		{
			shown *= Quick.ease((grain.within - (float) Math.sqrt(out)) / edge);
		}
		int sceneX = (int) east >> Perspective.LOCAL_COORD_BITS;
		int sceneY = (int) north >> Perspective.LOCAL_COORD_BITS;
		if (sceneX < 0 || sceneY < 0 || sceneX >= view.wv.getSizeX() || sceneY >= view.wv.getSizeY())
		{
			return;
		}
		shown *= atBorder(view.climate.shareAt(layer.sky.place, east, north), grain.order);
		if (shown < 0.05f)
		{
			hide(grain);
			return;
		}

		// Each speck lasts a little longer or shorter than others.
		float dry = waterSeconds * (0.5f + grain.order);
		grain.wet = wet(grain.wet, !view.climate.isGroundAt(sceneX, sceneY), dry + WATER_FADE, view.dt + grain.unseen);
		grain.unseen = 0;
		shown *= 1 - Quick.ease((grain.wet - dry) / WATER_FADE);
		if (shown < 0.05f)
		{
			hide(grain);
			return;
		}

		int ground = view.terrain.height((int) east, (int) north);
		// Above the wind's lowest reach, measured from the ground.
		float up = Math.max(LEAST_HEIGHT, ground - flowAt(east, north) + grain.height + lift + bob * Quick.sin(grain.phase));
		int roof = view.terrain.roofHeight((int) east, (int) north, ground);
		if (roof > 0)
		{
			if (up >= roof)
			{
				// None over a roof that's hidden.
				if (view.isRoofHidden(view.terrain.roofTile((int) east, (int) north)))
				{
					return;
				}
			}
			else if (view.terrain.isRoofedTile(sceneX, sceneY))
			{
				// Low sand gets a little way in through doorways, less and less of it further in.
				int depth = doorways.depthAt(east, north);
				up = Math.max(LEAST_HEIGHT, grain.height + lift);
				if (depth == 0 || depth > grain.inside || up > DOOR_HEIGHT)
				{
					return;
				}
			}
		}
		if (roof == 0 || up < roof && !view.terrain.isRoofedTile(sceneX, sceneY))
		{
			// By how high it blows without its wave, or waves would roll right over the shelter of lower buildings.
			float under = shelter.heightAt(east, north) - grain.height + SHELTER_SPREAD * (2 * grain.order - 1);
			shown *= 1 - Quick.ease(under / SHELTER_FADE);
			if (shown < 0.05f)
			{
				if (under > 2 * SHELTER_FADE)
				{
					hide(grain);
				}
				return;
			}
		}
		float distance = view.distance(east, ground - up, north, size * grain.size);
		if (distance < 0)
		{
			return;
		}
		addSpeck(east, ground - up, north, grain.size * shown, distance, grain.night);
	}

	// Sand is let go at random and blows in from upwind, so it stays evenly spread.
	private void matchCount(View view, Layer layer, int target, float windEast, float windNorth)
	{
		ThreadLocalRandom r = ThreadLocalRandom.current();
		List<Grain> grains = layer.grains;
		while (grains.size() - layer.last > target)
		{
			Grain grain = grains.get(r.nextInt(grains.size()));
			if (!grain.last)
			{
				grain.last = true;
				layer.last++;
			}
		}
		boolean burst = target - (grains.size() - layer.last) > BURST;
		while (grains.size() - layer.last < target)
		{
			Grain grain = new Grain();
			float reach = (float) Math.sqrt(Falling.fade.forDrop()) * radius * Perspective.LOCAL_TILE_SIZE;
			grain.within = reach;
			float dx = (r.nextFloat() * 2 - 1) * reach;
			float dy = (r.nextFloat() * 2 - 1) * reach;
			if (!burst)
			{
				// Each upwind side lets in as much as the wind blows through it.
				if (r.nextFloat() * (Math.abs(windEast) + Math.abs(windNorth)) < Math.abs(windEast))
				{
					dx = -Math.signum(windEast) * reach;
				}
				else
				{
					dy = -Math.signum(windNorth) * reach;
				}
			}
			grain.east = view.centre.getX() + dx;
			grain.north = view.centre.getY() + dy;
			dress(grain);
			grains.add(grain);
		}
	}

	// How much sand there is for a count given for the usual area. It's only seen in a circle, and there's as much
	// in the corners of its square.
	private int inSquares(int count)
	{
		return Math.round(Falling.forArea(count, radius) * 4 / (float) Math.PI);
	}

	private void dress(Grain grain)
	{
		ThreadLocalRandom r = ThreadLocalRandom.current();
		grain.night = night;
		grain.hidden = 0;
		grain.wet = -1;
		grain.unseen = 0;
		grain.height = r.nextFloat() * 100 < lowShare ? lowHeight * r.nextFloat() : height * (float) Math.pow(r.nextFloat(), 1.5);
		grain.size = 0.6f + r.nextFloat() * 0.8f;
		grain.pace = 1 + (r.nextFloat() * 2 - 1) * speedVariation / 100;
		grain.phase = r.nextFloat() * (float) (4 * Math.PI);
		grain.order = r.nextFloat();
		grain.inside = (Doorways.DEEPEST + 1) * r.nextFloat();
	}

	// For the debug plugin.
	int objects()
	{
		return models.objects();
	}

	int faces()
	{
		return models.faces();
	}
}
