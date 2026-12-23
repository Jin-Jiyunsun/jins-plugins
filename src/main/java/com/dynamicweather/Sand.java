package com.dynamicweather;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import javax.inject.Inject;
import lombok.RequiredArgsConstructor;
import net.runelite.api.Client;
import net.runelite.api.Model;
import net.runelite.api.Perspective;

// Fine sand blowing past in a sandstorm: tiny round specks, thickest near the ground. 117 HD's fog does the rest.
class Sand
{
	// Where it blows to, counted from east to north: south-west, the way 117 HD's desert plants lean.
	static final float WIND_DEGREES = 225;
	// How many tiles from the player it blows.
	static final float RADIUS = 32;
	// How high it reaches, in local units.
	static final float HEIGHT = 450;
	static final float SIZE = 2;
	// Percent of it skimming over the dunes, and how high that reaches.
	static final float LOW_SHARE = 45;
	static final float LOW_HEIGHT = 60;
	// How far it swirls up and down, and from side to side.
	static final float BOB = 25;
	static final float WEAVE = 40;
	// How much speeds differ, in percent either way.
	static final float SPEED_VARIATION = 35;
	// How steeply it rises ahead of cliffs and sinks behind them, as a share of the distance across.
	static final float CLIMB = 0.6f;
	// How far sand travels for each radian of its swirling.
	private static final float SWIRL_TRAVEL = 150;
	private static final float LEAST_HEIGHT = 3;
	// Specks this far from the camera have their full size.
	private static final float FULL_SIZE_DISTANCE = 1000;
	// Further than these they have fewer sides.
	private static final float ROUND_DISTANCE = 1000;
	private static final float FAR_DISTANCE = 2000;
	// Adding more than this in one frame spreads it through the air instead of letting it blow in.
	private static final int BURST = 50;

	// Only the debug plugin changes these.
	float windDegrees = WIND_DEGREES;
	float radius = RADIUS;
	float height = HEIGHT;
	// Specks drawn this frame, for the debug plugin.
	int drawn;
	float size = SIZE;
	float lowShare = LOW_SHARE;
	float lowHeight = LOW_HEIGHT;
	float bob = BOB;
	float weave = WEAVE;
	float speedVariation = SPEED_VARIATION;
	float climb = CLIMB;

	private final Client client;
	private Batches batches;
	// How low the wind reaches at each tile corner, and the floor and climb it was worked out for.
	private float[][] flow;
	private int flowPlane;
	private float flowClimb;
	// How much of its speed sand keeps at each tile corner, going up or down the flow with the wind it was worked out for.
	private float[][] slowing;
	private float slowingWind;

	@Inject
	Sand(Client client)
	{
		this.client = client;
	}

	private static class Grain
	{
		// Where it is, in scene coordinates, and its height above the ground there.
		private float east;
		private float north;
		private float height;
		// Its size and speed next to the others.
		private float size;
		private float pace;
		// Where in its swirling it is.
		private float phase;
		// Not replaced once it has blown past.
		private boolean last;
		// It shows this far from the player, squared, in local units, as with drops.
		private float within;
		// The same with room for its swirling: further out, there's no need to work out where that takes it.
		private float nearly;
	}

	// One sky's sand.
	@RequiredArgsConstructor
	static class Layer
	{
		private final Sky sky;
		private final List<Grain> grains = new ArrayList<>();
		// How much of it is on its last way past.
		private int last;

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

	// Readies the models in the given colour, replacing any in another.
	void build(Color colour, Consumer<Model[]> onBuild)
	{
		if (batches != null && batches.isFor(colour))
		{
			return;
		}
		if (batches != null)
		{
			batches.clear();
		}
		batches = new Batches(client, colour, onBuild);
	}

	void begin(View view)
	{
		batches.begin(view);
		drawn = 0;
	}

	void end()
	{
		batches.end();
	}

	// Takes the objects out of a scene that's being loaded; everything is put back on the next frame drawn.
	// The ground the sand flows over is worked out again for the new scene.
	void leaveScene()
	{
		flow = null;
		if (batches != null)
		{
			batches.clear();
		}
	}

	// Moves one sky's sand by the given local units, as the scene's corner moved the other way.
	static void shift(Layer layer, int east, int north)
	{
		for (Grain grain : layer.grains)
		{
			grain.east += east;
			grain.north += north;
		}
	}

	// Spreads one sky's sand around the player again, at its heights, after a jump such as a teleport.
	void scatter(View view, Layer layer)
	{
		ThreadLocalRandom r = ThreadLocalRandom.current();
		float reach = radius * Perspective.LOCAL_TILE_SIZE;
		for (Grain grain : layer.grains)
		{
			grain.east = view.centre.getX() + (r.nextFloat() * 2 - 1) * reach;
			grain.north = view.centre.getY() + (r.nextFloat() * 2 - 1) * reach;
		}
	}

	// Takes it all out of the scene and lets go of the models.
	void discard()
	{
		leaveScene();
		batches = null;
	}

	// Moves and draws one sky's sand. The target is how much there should be, and speed is in tiles per second.
	void update(View view, Layer layer, int target, float speed)
	{
		if (target == 0 && layer.isEmpty())
		{
			return;
		}
		double wind = Math.toRadians(windDegrees);
		float windEast = (float) Math.cos(wind);
		float windNorth = (float) Math.sin(wind);
		matchCount(view, layer, Falling.forSquare(target, radius), windEast, windNorth);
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

		float reach = radius * Perspective.LOCAL_TILE_SIZE;
		float step = speed * Perspective.LOCAL_TILE_SIZE * view.dt;
		Iterator<Grain> it = layer.grains.iterator();
		while (it.hasNext())
		{
			Grain grain = it.next();
			float dx = grain.east - view.centre.getX();
			float dy = grain.north - view.centre.getY();
			boolean near = dx * dx + dy * dy < grain.nearly;
			float travel = step * grain.pace;
			if (near)
			{
				// Going up or down takes up some of its speed, so it doesn't race over slopes.
				travel *= sample(slowing, grain.east, grain.north);
			}
			grain.east += windEast * travel;
			grain.north += windNorth * travel;
			grain.phase += travel / SWIRL_TRAVEL;
			dx += windEast * travel;
			dy += windNorth * travel;
			if (Math.max(Math.abs(dx), Math.abs(dy)) > reach)
			{
				if (grain.last)
				{
					it.remove();
					layer.last--;
					continue;
				}
				// Comes back in on the other side as something new.
				grain.east = view.centre.getX() + wrap(dx, reach);
				grain.north = view.centre.getY() + wrap(dy, reach);
				dress(grain);
			}
			else if (near)
			{
				draw(grain, view, layer, windEast, windNorth);
			}
		}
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
	private static float sample(float[][] corners, float east, float north)
	{
		float x = Math.max(0, Math.min(corners.length - 1.001f, east / Perspective.LOCAL_TILE_SIZE));
		float y = Math.max(0, Math.min(corners.length - 1.001f, north / Perspective.LOCAL_TILE_SIZE));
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

	private void draw(Grain grain, View view, Layer layer, float windEast, float windNorth)
	{
		float side = weave * (float) Math.sin(grain.phase * 0.7f);
		float east = grain.east - windNorth * side;
		float north = grain.north + windEast * side;
		float dx = east - view.centre.getX();
		float dy = north - view.centre.getY();
		if (dx * dx + dy * dy >= grain.within)
		{
			return;
		}
		int sceneX = (int) east >> Perspective.LOCAL_COORD_BITS;
		int sceneY = (int) north >> Perspective.LOCAL_COORD_BITS;
		if (sceneX < 0 || sceneY < 0 || sceneX >= view.wv.getSizeX() || sceneY >= view.wv.getSizeY()
			|| !layer.sky.covers(view.climate.at(sceneX, sceneY)))
		{
			return;
		}

		int ground = view.terrain.height((int) east, (int) north);
		// Above the wind's lowest reach, measured from the ground.
		float up = Math.max(LEAST_HEIGHT, ground - flowAt(east, north) + grain.height + bob * (float) Math.sin(grain.phase));
		float distance = view.distance(east, ground - up, north, size * grain.size);
		if (distance < 0)
		{
			return;
		}
		// None inside buildings, nor over them while their roof is hidden.
		int roof = view.terrain.roofHeight((int) east, (int) north, ground);
		if (roof > 0 && (up < roof || view.isRoofHidden(view.terrain.roofTile((int) east, (int) north))))
		{
			return;
		}
		// Specks near the camera shrink, so they look no bigger than the ones further off.
		float r = size * grain.size * Math.min(1, distance / FULL_SIZE_DISTANCE);
		batches.addBall(east, ground - up, north, r, distance < ROUND_DISTANCE ? 8 : distance < FAR_DISTANCE ? 6 : 4);
		drawn++;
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
		float reach = radius * Perspective.LOCAL_TILE_SIZE;
		while (grains.size() - layer.last < target)
		{
			Grain grain = new Grain();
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

	private void dress(Grain grain)
	{
		ThreadLocalRandom r = ThreadLocalRandom.current();
		grain.height = r.nextFloat() * 100 < lowShare ? lowHeight * r.nextFloat() : height * (float) Math.pow(r.nextFloat(), 1.5);
		grain.size = 0.6f + r.nextFloat() * 0.8f;
		grain.pace = 1 + (r.nextFloat() * 2 - 1) * speedVariation / 100;
		grain.phase = r.nextFloat() * (float) (4 * Math.PI);
		float reach = radius * Perspective.LOCAL_TILE_SIZE;
		float within = (float) Math.sqrt(Falling.fade.forSpeck()) * reach;
		grain.within = within * within;
		grain.nearly = (within + weave) * (within + weave);
	}

	// For the debug plugin.
	int objects()
	{
		return batches == null ? 0 : batches.objects();
	}

	int faces()
	{
		return batches == null ? 0 : batches.faces();
	}
}
