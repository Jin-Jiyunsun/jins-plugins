package com.livelyfishingspots;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.Objects;
import net.runelite.api.Client;
import net.runelite.api.Model;
import net.runelite.api.ModelData;
import net.runelite.api.Perspective;
import net.runelite.api.Player;
import net.runelite.api.RuneLiteObject;
import net.runelite.api.WorldEntity;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.gameval.AnimationID;

/**
 * Splashes where the player's harpoon, lobster pot, net, cast line or karambwan vessel meets the water, and a
 * bobber floating where a rod's line is in the water.
 */
class ActionSplashes
{
	/**
	 * A splash on some animations' frame: where (local units ahead of the player and to its side), how big (128
	 * full) and which (0 the leaping fish's leaving spray, 1 its landing splash). Shown once each time the animation
	 * reaches the frame (or the one after, if a client tick skips it), so many client ticks later, risen this far
	 * above the water. Its look, without and with 117 HD: every face recoloured to a hue (0 to 63, -1 keeps its own
	 * colours), saturation (0 to 7) and lightness (0 to 127, -1 its own), and faded each frame on top of its
	 * animation's own fading (0 none to 255 clear).
	 */
	static final class Strike
	{
		final String name;
		final Set<Integer> animations;
		int frame;
		int ahead;
		int side;
		int size;
		int delay;
		int rise = 1;
		int kind = 1;
		final int[] hue = {32, 32};
		final int[] saturation = {0, 0};
		final int[] lightness = {75, 52};
		final int[] alpha = {100, 100};
		// Its model, and what it was made from.
		Model model;
		int madeFrom;

		Strike(String name, Set<Integer> animations, int frame, int ahead, int side, int size)
		{
			this.name = name;
			this.animations = animations;
			this.frame = frame;
			this.ahead = ahead;
			this.side = side;
			this.size = size;
		}
	}

	// Every harpoon animation; all share one swing.
	private static final Set<Integer> HARPOONS = Set.of(AnimationID.HUMAN_HARPOON, AnimationID.HUMAN_HARPOON_BARBED,
		AnimationID.HUMAN_HARPOON_DRAGON, AnimationID.HUMAN_HARPOON_INFERNAL, AnimationID.HUMAN_HARPOON_CRYSTAL,
		AnimationID.HUMAN_HARPOON_GAUNTLET_HM, AnimationID.HUMAN_HARPOON_TRAILBLAZER,
		AnimationID.HUMAN_HARPOON_TRAILBLAZER_NO_INFERNAL, AnimationID.HUMAN_HARPOON_LEAGUE_TRAILBLAZER,
		AnimationID.HUMAN_HARPOON_TRAILBLAZER_RELOADED, AnimationID.HUMAN_HARPOON_TRAILBLAZER_RELOADED_NO_INFERNAL);
	private static final Set<Integer> POTS = Set.of(AnimationID.HUMAN_LOBSTER);
	// The looping big net is the same, but sways with the net in the water instead of lifting it out.
	private static final Set<Integer> BIG_NETS = Set.of(AnimationID.HUMAN_LARGENET, AnimationID.HUMAN_LARGENET_LOOPING);
	private static final Set<Integer> SMALL_NETS = Set.of(AnimationID.HUMAN_SMALLNET);
	// The karambwan vessel's dip (the octopus pot's).
	private static final Set<Integer> VESSELS = Set.of(AnimationID.HUMAN_OCTOPUS_POT);
	// Every rod cast (fly, lure, barbarian, and with the pearl rods); bait fishing only holds the rod.
	private static final Set<Integer> CASTS = Set.of(AnimationID.HUMAN_FISHING_CASTING,
		AnimationID.HUMAN_FISHING_CASTING_PEARL, AnimationID.HUMAN_FISHING_CASTING_PEARL_FLY,
		AnimationID.HUMAN_FISHING_CASTING_PEARL_BRUT, AnimationID.HUMAN_FISHING_CASTING_PEARL_OILY,
		AnimationID.HUMAN_FISHING_CASTING_BRUT);
	// Every rod held out on the water without casting (bait fishing).
	private static final Set<Integer> HOLDS = Set.of(AnimationID.HUMAN_FISH_ONSPOT,
		AnimationID.HUMAN_FISH_ONSPOT_PEARL, AnimationID.HUMAN_FISH_ONSPOT_PEARL_FLY,
		AnimationID.HUMAN_FISH_ONSPOT_PEARL_BRUT, AnimationID.HUMAN_FISH_ONSPOT_PEARL_OILY,
		AnimationID.HUMAN_FISHING_ONSPOT_BRUT);
	// Each goes in and comes out of the water: the harpoon's tip goes in at frame 8 (the game's splash sound plays at
	// 7); the pot and nets go in near frame 4 (with the game's sound) and come out near 38; a cast line lands at
	// frame 5 (with the game's splash sound), out under the rod's tip; the karambwan vessel goes in at frame 6 and
	// comes out at 37.
	static final Strike ROD = new Strike("rod", CASTS, 5, 220, 0, 48);
	static final Strike[] STRIKES = {
		new Strike("harpoon", HARPOONS, 8, 104, -14, 95),
		new Strike("potin", POTS, 5, 105, 0, 105),
		new Strike("potout", POTS, 37, 92, 0, 70),
		new Strike("bignetin", BIG_NETS, 4, 130, 0, 120),
		new Strike("bignetout", BIG_NETS, 39, 130, 0, 90),
		new Strike("smallnetin", SMALL_NETS, 5, 120, 0, 95),
		new Strike("smallnetout", SMALL_NETS, 37, 120, 0, 70),
		ROD,
		new Strike("vesselin", VESSELS, 6, 105, 0, 105),
		new Strike("vesselout", VESSELS, 37, 92, 0, 70),
	};

	// The bobber: a ball, red below and white above, floating where the line is (local units ahead of the player and to
	// its side), so wide, its bottom this far under the water, bobbing so high every so many client ticks; it goes when
	// no rod has been out for so many client ticks, or the player moves.
	private static final int BALL_MODEL = 43052;
	// It's lit this many times larger, then shrunk back, as lighting rounds points to whole units.
	private static final int BALL_LIT_LARGER = 16;
	static int BOBBER_AHEAD = 220;
	static int BOBBER_SIDE = 0;
	static double BOBBER_WIDTH = 7.8;
	static double BOBBER_SINK = 4.4;
	static double BOBBER_BOB = 1;
	static int BOBBER_PERIOD = 100;
	// It moves only every so many client ticks, stepping as the game's own animations do.
	static int BOBBER_STEP = 8;
	static int BOBBER_GRACE = 25;
	// Where its colours meet, as a share of its height from the bottom (percent), and each half's hue (0 to 63),
	// saturation (0 to 7) and lightness (0 to 127), without and with 117 HD.
	static int BOBBER_SPLIT = 50;
	static final int[] BOBBER_TOP_HUE = {0, 0};
	static final int[] BOBBER_TOP_SATURATION = {0, 0};
	static final int[] BOBBER_TOP_LIGHTNESS = {120, 120};
	static final int[] BOBBER_BOTTOM_HUE = {0, 0};
	static final int[] BOBBER_BOTTOM_SATURATION = {7, 7};
	static final int[] BOBBER_BOTTOM_LIGHTNESS = {55, 55};

	private final Client client;
	private final RiverSpotFish riverSpotFish;
	private final List<RuneLiteObject> splashes = new ArrayList<>();
	private boolean shown = true;
	// Whether each strike was on its frames last client tick, and client ticks left until its splash shows, or -1.
	private final boolean[] wasOn = new boolean[STRIKES.length];
	private final int[] waiting = new int[STRIKES.length];
	// The bobber, its model and what that was made from; whether it's out, where the player stood when it went out,
	// where it floats (null while it's not out), when a rod was last out, and the client ticks counted.
	private RuneLiteObject bobber;
	private Model bobberModel;
	private int bobberMadeFrom;
	// How far down its model's points are moved: objects only go to whole heights, too coarse for its bobbing.
	private float bobberDown;
	private boolean bobberOut;
	private LocalPoint bobberFrom;
	private LocalPoint bobberAt;
	private int rodSeen;
	private int ticks;

	ActionSplashes(Client client, RiverSpotFish riverSpotFish)
	{
		this.client = client;
		this.riverSpotFish = riverSpotFish;
		Arrays.fill(waiting, -1);
	}

	void setShown(boolean shown)
	{
		this.shown = shown;
	}

	/**
	 * Splashes as the harpoon, pot, net, line or vessel meets the water. Each client tick.
	 */
	void tick()
	{
		splashes.removeIf(splash -> !splash.isActive());
		Player player = client.getLocalPlayer();
		WorldView top = client.getTopLevelWorldView();
		if (player == null || top == null)
		{
			return;
		}
		ticks++;
		// Boxed once for the lookups; none while idle.
		Integer animation = player.getAnimation() == -1 ? null : player.getAnimation();
		int frame = player.getAnimationFrame();
		boolean casting = animation != null && CASTS.contains(animation);
		boolean holding = animation != null && HOLDS.contains(animation);
		if (casting || holding)
		{
			rodSeen = ticks;
		}
		// Bait fishing: the line is out from the start.
		if (holding && !bobberOut && shown)
		{
			bobberOut = true;
			bobberFrom = player.getLocalLocation();
		}
		for (int s = 0; s < STRIKES.length; s++)
		{
			Strike strike = STRIKES[s];
			boolean on = animation != null && frame >= strike.frame && frame <= strike.frame + 1
				&& strike.animations.contains(animation);
			if (on && !wasOn[s] && shown)
			{
				waiting[s] = strike.delay;
			}
			wasOn[s] = on;
			if (waiting[s] == 0)
			{
				splash(player, top, strike);
				// A cast line has landed: the bobber floats there.
				if (strike == ROD)
				{
					bobberOut = true;
					bobberFrom = player.getLocalLocation();
				}
			}
			waiting[s] = Math.max(-1, waiting[s] - 1);
		}
		floatBobber(player, top);
	}

	/**
	 * Where the bobber floats in the top-level world, or null while it's not out.
	 */
	LocalPoint bobber()
	{
		return bobberAt;
	}

	/**
	 * Floats the bobber where the line is, bobbing, while a rod is out; takes it away once none has been for
	 * BOBBER_GRACE client ticks, the player has moved, or splashes are off.
	 */
	private void floatBobber(Player player, WorldView top)
	{
		LocalPoint at = player.getLocalLocation();
		if (bobberOut && (!shown || ticks - rodSeen > BOBBER_GRACE || at == null || !at.equals(bobberFrom)))
		{
			bobberOut = false;
		}
		LocalPoint place = bobberOut ? place(player, top, BOBBER_AHEAD, BOBBER_SIDE) : null;
		bobberAt = place;
		Model model = place == null ? null : bobberModel();
		if (model == null)
		{
			if (bobber != null)
			{
				bobber.setActive(false);
			}
			return;
		}
		if (bobber == null)
		{
			bobber = client.createRuneLiteObject();
		}
		int plane = top.getPlane();
		double along = 2 * Math.PI * (ticks - ticks % BOBBER_STEP) / BOBBER_PERIOD;
		float down = (float) (BOBBER_SINK - BOBBER_BOB * Math.sin(along));
		float[] ys = model.getVerticesY();
		for (int i = 0; i < model.getVerticesCount(); i++)
		{
			ys[i] += down - bobberDown;
		}
		bobberDown = down;
		bobber.setModel(model);
		bobber.setLocation(place, plane);
		bobber.setZ(riverSpotFish.waterHeight(place.getX(), place.getY(), plane));
		bobber.setActive(true);
	}

	/**
	 * The bobber's model for the renderer, made again when its look changes; null if missing.
	 */
	private Model bobberModel()
	{
		int hd = riverSpotFish.seeThrough() ? 1 : 0;
		int top = BOBBER_TOP_HUE[hd] << 10 | BOBBER_TOP_SATURATION[hd] << 7 | BOBBER_TOP_LIGHTNESS[hd];
		int bottom = BOBBER_BOTTOM_HUE[hd] << 10 | BOBBER_BOTTOM_SATURATION[hd] << 7 | BOBBER_BOTTOM_LIGHTNESS[hd];
		int madeFrom = Objects.hash(top, bottom, BOBBER_SPLIT, BOBBER_WIDTH);
		if (bobberModel != null && bobberMadeFrom == madeFrom)
		{
			return bobberModel;
		}
		ModelData data = client.loadModelData(BALL_MODEL);
		if (data == null)
		{
			return null;
		}
		data = data.cloneVertices().cloneColors();
		// Its points moved onto a true ball, resting on 0 (heights grow downwards).
		float[] xs = data.getVerticesX();
		float[] ys = data.getVerticesY();
		float[] zs = data.getVerticesZ();
		float middleX = middle(xs);
		float middleY = middle(ys);
		float middleZ = middle(zs);
		double radius = BOBBER_WIDTH / 2 * BALL_LIT_LARGER;
		for (int i = 0; i < data.getVerticesCount(); i++)
		{
			double x = xs[i] - middleX;
			double y = ys[i] - middleY;
			double z = zs[i] - middleZ;
			double out = radius / Math.max(0.001, Math.sqrt(x * x + y * y + z * z));
			xs[i] = (float) (x * out);
			ys[i] = (float) (y * out - radius);
			zs[i] = (float) (z * out);
		}
		double split = -2 * radius * BOBBER_SPLIT / 100;
		short[] colours = data.getFaceColors();
		int[] a = data.getFaceIndices1();
		int[] b = data.getFaceIndices2();
		int[] c = data.getFaceIndices3();
		for (int f = 0; f < colours.length; f++)
		{
			colours[f] = (short) ((ys[a[f]] + ys[b[f]] + ys[c[f]]) / 3 < split ? top : bottom);
		}
		bobberModel = data.light();
		bobberModel.scale(128 / BALL_LIT_LARGER, 128 / BALL_LIT_LARGER, 128 / BALL_LIT_LARGER);
		bobberMadeFrom = madeFrom;
		bobberDown = 0;
		return bobberModel;
	}

	/**
	 * Halfway between the least and most of a model's points along one axis.
	 */
	private static float middle(float[] points)
	{
		float least = Float.MAX_VALUE;
		float most = -Float.MAX_VALUE;
		for (float point : points)
		{
			least = Math.min(least, point);
			most = Math.max(most, point);
		}
		return (least + most) / 2;
	}

	/**
	 * Shows a strike's splash in front of the player, on the water.
	 */
	private void splash(Player player, WorldView top, Strike strike)
	{
		LocalPoint place = place(player, top, strike.ahead, strike.side);
		Model model = place == null ? null : model(strike);
		if (model == null)
		{
			return;
		}
		int plane = top.getPlane();
		int hd = riverSpotFish.seeThrough() ? 1 : 0;
		splashes.add(riverSpotFish.playSplash(model, RiverSpotFish.SPLASH_ANIMATION[strike.kind], strike.size,
			strike.alpha[hd], WorldView.TOPLEVEL, plane, place.getX(), place.getY(),
			riverSpotFish.waterHeight(place.getX(), place.getY(), plane) - strike.rise));
	}

	/**
	 * A place so far ahead of the player and to its side (local units), in the top-level world (a boat's place in the
	 * world around it), or null.
	 */
	private static LocalPoint place(Player player, WorldView top, int ahead, int side)
	{
		WorldView view = player.getWorldView();
		LocalPoint at = player.getLocalLocation();
		if (view == null || at == null)
		{
			return null;
		}
		int turn = player.getCurrentOrientation() & 2047;
		double sin = Perspective.SINE[turn] / 65536.0;
		double cos = Perspective.COSINE[turn] / 65536.0;
		LocalPoint place = new LocalPoint((int) Math.round(at.getX() + side * cos - ahead * sin),
			(int) Math.round(at.getY() - ahead * cos - side * sin), view.getId());
		if (view.isTopLevel())
		{
			return place;
		}
		WorldEntity boat = top.worldEntities().byIndex(view.getId());
		return boat == null ? null : boat.transformToMainWorld(place);
	}

	/**
	 * A strike's splash model in its look for the renderer, made again when the look changes; null if missing.
	 */
	private Model model(Strike strike)
	{
		int hd = riverSpotFish.seeThrough() ? 1 : 0;
		int modelId = RiverSpotFish.SPLASH_MODEL[strike.kind];
		int hue = strike.hue[hd];
		int light = strike.lightness[hd];
		int madeFrom = Objects.hash(modelId, hue, strike.saturation[hd], light);
		if (strike.model != null && strike.madeFrom == madeFrom)
		{
			return strike.model;
		}
		ModelData data = client.loadModelData(modelId);
		if (data == null)
		{
			return null;
		}
		data = data.cloneVertices().cloneColors();
		short[] colours = data.getFaceColors();
		for (int f = 0; hue >= 0 && f < colours.length; f++)
		{
			int own = light >= 0 ? light : colours[f] & 127;
			colours[f] = (short) (hue << 10 | strike.saturation[hd] << 7 | own);
		}
		strike.model = RiverSpotFish.lightSplash(data);
		strike.madeFrom = madeFrom;
		return strike.model;
	}

	/**
	 * Takes the splashes showing away, and lets go of their models (made again when next wanted).
	 */
	void clear()
	{
		splashes.forEach(splash -> splash.setActive(false));
		splashes.clear();
		for (Strike strike : STRIKES)
		{
			strike.model = null;
		}
		if (bobber != null)
		{
			bobber.setActive(false);
		}
		bobberOut = false;
		bobberAt = null;
		bobberModel = null;
	}
}
