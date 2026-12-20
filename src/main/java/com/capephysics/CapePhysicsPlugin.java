package com.capephysics;

import com.google.inject.Provides;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.stream.IntStream;
import javax.inject.Inject;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.ItemComposition;
import net.runelite.api.Model;
import net.runelite.api.ModelData;
import net.runelite.api.Perspective;
import net.runelite.api.Player;
import net.runelite.api.PlayerComposition;
import net.runelite.api.Renderable;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.events.BeforeRender;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.kit.KitType;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.callback.RenderCallback;
import net.runelite.client.callback.RenderCallbackManager;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;

@Slf4j
@PluginDescriptor(
	name = "Cape Physics",
	description = "Capes that sway and flow as you move",
	tags = {"cape", "cloth", "cosmetic"}
)
public class CapePhysicsPlugin extends Plugin
{
	// Lighting the game uses for players and NPCs.
	private static final int AMBIENT = 64;
	private static final int CONTRAST = 850;
	private static final int LIGHT_X = -30;
	private static final int LIGHT_Y = -50;
	private static final int LIGHT_Z = -30;
	// A change in the cape's size beyond this share shows the real cape instead (teleports shrink the player).
	private static final float SIZE_CHANGE = 0.1f;
	// Spare vertices for texture anchors come from copies of the cape moved this far away, so merging can't weld them.
	private static final float SPARE_AWAY = 100000;

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private CapePhysicsConfig config;

	@Inject
	private RenderCallbackManager renderCallbackManager;

	private final CapeObject cape = new CapeObject();
	private final CapePose pose = new CapePose();
	private final CapeModels capeModels = new CapeModels();

	// The drawn cape: its lit model, the ModelData it was lit from, and its rest pose.
	// The worn cape the drawn one was built for: item id * 2 + body type, or -1.
	private int loadedCape = -1;
	private ModelData work;
	private Model drawn;
	private float[] baseX;
	private float[] baseY;
	private float[] baseZ;
	// How many faces are the cape's own (the rest are hidden spares), and its texture anchors, if textured.
	private int ownFaces;
	// The cape's tassel faces (hanging over it), by face index in the drawn model.
	private int[] tasselFaces = new int[0];
	// The real cape's vertices and where they are at rest seen from above, to tell how far an emote turns the body.
	private int[] capeVertices;
	private float[] restCapeX;
	private float[] restCapeZ;
	// How far the current action animation has turned the body this frame, in radians.
	private float bodyYaw;
	// The real cape's size at rest, to tell when an animation shrinks or grows the player.
	private float restSize;
	// Whether the cloth was built with its tassels pinned, to rebuild it when the setting changes.
	private boolean builtPinTassels;
	private CapeTexture texture;

	// The cloth, where the player is drawn, and the tuning values, reused each frame.
	private CapeCloth cloth;
	// The last cloth built and the match it was built for, kept through failed rebuild attempts.
	private CapeCloth keptCloth;
	private int[] keptMapping;
	private final CapeCloth.Frame frame = new CapeCloth.Frame();
	private final CapeCloth.Settings settings = new CapeCloth.Settings();
	private long lastFrameNanos;
	// Seconds since the drawn cloth last changed shape, and whether this frame changes it.
	private float sinceClothFrame;
	private boolean clothFrame;
	// The player's facing last frame, to tell when they're turning.
	private int lastFacing = -1;
	private float sinceTurn;

	// For each drawn vertex, the player model vertex of the real cape it copies.
	private int[] mapping;
	private int faceCount;
	// The real cape's face corners in the player's model, to check a model still has it in the same place.
	private int[] capeCorners;
	private int capeStart;
	private int capeEnd;
	private int appearance;
	private int failedTick = -1;

	// The player model's face colours while the real cape is hidden in them, and their originals.
	private int[] hiddenColours;
	private int[] savedColours;

	// Whether the cape is set up this frame, so the draw hook may move it.
	private boolean tracking;
	private final RenderCallback drawCallback = new RenderCallback()
	{
		@Override
		public boolean addEntity(Renderable renderable, boolean ui)
		{
			Player player = client.getLocalPlayer();
			if (!ui && tracking && renderable == player)
			{
				Model model = player.getModel();
				if (capeMatches(model))
				{
					track(player);
				}
			}
			return true;
		}
	};

	@Override
	protected void startUp()
	{
		renderCallbackManager.register(drawCallback);
	}

	@Override
	protected void shutDown()
	{
		renderCallbackManager.unregister(drawCallback);
		clientThread.invoke(() ->
		{
			tracking = false;
			removeObject();
			showOwnCape();
			loadedCape = -1;
			work = null;
			drawn = null;
			texture = null;
			mapping = null;
			cloth = null;
			keptCloth = null;
			keptMapping = null;
			appearance = 0;
		});
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		if (event.getGameState() == GameState.LOADING)
		{
			// Scene loads drop objects added to the old scene; it's added again once the new one is up.
			removeObject();
			if (cloth != null)
			{
				cloth.reset();
			}
		}
	}

	@Subscribe
	public void onBeforeRender(BeforeRender event)
	{
		long start = System.nanoTime();
		frameWork();
		timeFrame(System.nanoTime() - start);
	}

	// Timing for the log: per-frame work over the last few seconds.
	private long timedNanos;
	private long worstNanos;
	private int timedFrames;
	private long timingSince;

	private void timeFrame(long nanos)
	{
		timedNanos += nanos;
		worstNanos = Math.max(worstNanos, nanos);
		timedFrames++;
		long now = System.nanoTime();
		if (timingSince == 0)
		{
			timingSince = now;
		}
		else if (now - timingSince > 5_000_000_000L)
		{
			log.debug("Frame work over {} frames: average {} ms, worst {} ms", timedFrames,
				String.format("%.3f", timedNanos / 1e6 / timedFrames), String.format("%.3f", worstNanos / 1e6));
			timedNanos = 0;
			worstNanos = 0;
			timedFrames = 0;
			timingSince = now;
		}
	}

	private void frameWork()
	{
		tracking = false;
		Player player = client.getLocalPlayer();
		PlayerComposition composition = player == null ? null : player.getPlayerComposition();
		if (client.getGameState() != GameState.LOGGED_IN || composition == null)
		{
			removeObject();
			return;
		}

		int worn = composition.getEquipmentIds()[KitType.CAPE.getIndex()];
		int itemId = worn >= PlayerComposition.ITEM_OFFSET ? worn - PlayerComposition.ITEM_OFFSET : -1;
		int bodyType = composition.getGender();
		CapeModels.Worn models = itemId < 0 ? null : capeModels.get(itemId, bodyType);
		if (models == null)
		{
			showOwnCape();
			removeObject();
			mapping = null;
			appearance = 0;
			return;
		}

		if (itemId * 2 + bodyType != loadedCape && !loadCape(itemId, bodyType, models))
		{
			removeObject();
			return;
		}

		int now = Arrays.hashCode(composition.getEquipmentIds()) * 31 + Arrays.hashCode(composition.getColors());
		if (cloth != null && builtPinTassels != config.pinTassels())
		{
			// The tassel setting changed: build the cloth again.
			appearance = 0;
		}
		Model model = player.getModel();
		if (model == null)
		{
			return;
		}
		boolean retry = mapping == null && failedTick != client.getTickCount();
		if (now != appearance || retry || hiddenColours != null && model.getFaceColors3() != hiddenColours)
		{
			// New look, the game rebuilt the model, or the last try failed: find the cape again.
			log.debug("Finding the cape again: {}, animation {}, pose {}, model faces {}",
				now != appearance ? "new look" : retry ? "retry" : "model rebuilt",
				player.getAnimation(), player.getPoseAnimation(), model.getFaceCount());
			showOwnCape();
			appearance = now;
			long followStart = System.nanoTime();
			model = follow(player) ? player.getModel() : null;
			log.debug("Finding the cape took {} ms", String.format("%.2f", (System.nanoTime() - followStart) / 1e6));
			if (!capeMatches(model))
			{
				log.debug("Couldn't follow the cape: {}", model == null ? "no match" : "cape moved in a model of " + model.getFaceCount() + " faces");
				mapping = null;
				failedTick = client.getTickCount();
				removeObject();
				return;
			}
		}
		if (mapping == null || player.getWorldView() == null || player.getLocalLocation() == null)
		{
			removeObject();
			return;
		}

		// Some animations shrink or grow the player (teleports). The cloth can't follow that, so the real cape
		// is shown instead, and the game shrinks and fades it, until the size is back.
		float scale = restSize > 0 ? size(model.getVerticesX(), model.getVerticesY(), model.getVerticesZ(), capeVertices) / restSize : 1;
		if (Math.abs(scale - 1) > SIZE_CHANGE)
		{
			showOwnCape();
			removeObject();
			if (cloth != null)
			{
				cloth.reset();
			}
			return;
		}

		if (!config.hideRealCape())
		{
			showOwnCape();
		}
		else if (hiddenColours == null)
		{
			hideOwnCape(model);
		}

		long nanos = System.nanoTime();
		float dt = lastFrameNanos == 0 ? 0 : (nanos - lastFrameNanos) / 1e9f;
		lastFrameNanos = nanos;
		readSettings();
		sinceClothFrame += dt;
		// While the player turns, and for a moment after as the cape swings round, the cloth changes shape
		// every frame: held still against a turning body, it twitches back and forth.
		int facing = player.getCurrentOrientation();
		sinceTurn = facing != lastFacing ? 0 : sinceTurn + dt;
		lastFacing = facing;
		boolean turning = sinceTurn < config.smoothAfterTurn() / 1000f;
		// With RuneLite's Animation Smoothing on (it sets an interpolation filter) the player moves smoothly
		// between animation frames, so the cape does too: no frame stepping and no blending of its own.
		boolean smoothed = client.getAnimationInterpolationFilter() != null;
		float frameTime = smoothed ? 0 : turning ? config.turningFrameTime() / 1000f : settings.frameTime;
		clothFrame = frameTime <= 0 || sinceClothFrame >= frameTime;
		if (clothFrame)
		{
			sinceClothFrame = frameTime <= 0 ? 0 : sinceClothFrame % frameTime;
		}
		pose.update(client, player, model, config.blendFrames() && !smoothed);
		// An action (an emote) can turn the body without changing the facing, as the spin emote does. The cloth
		// then works as if the facing had turned (pose turned back to match), so it swings round as on a real turn.
		bodyYaw = player.getAnimation() != -1 ? bodyYaw(pose.rawX, pose.rawZ) : 0;
		if (bodyYaw != 0)
		{
			turn(pose.rawX, pose.rawZ, -bodyYaw);
			turn(pose.x, pose.z, -bodyYaw);
		}
		if (!config.physics())
		{
			cloth.reset();
		}
		else if (setFrame(player))
		{
			cloth.simulate(pose.rawX, pose.rawY, pose.rawZ, pose.x, pose.y, pose.z, frame, dt, settings);
			String bound = cloth.takeBindReport();
			if (bound != null)
			{
				log.debug("Loose pieces: {}", bound);
			}
		}

		track(player);
		if (!client.isRuneLiteObjectRegistered(cape))
		{
			client.registerRuneLiteObject(cape);
		}
		tracking = true;
	}

	/** Builds the drawn cape as the game builds a worn item: its models merged, moved by its offset, recoloured. */
	private boolean loadCape(int itemId, int bodyType, CapeModels.Worn models)
	{
		ModelData data = client.loadModelData(models.model0);
		if (data == null)
		{
			return false;
		}
		if (models.model1 >= 0)
		{
			ModelData second = client.loadModelData(models.model1);
			if (second == null)
			{
				return false;
			}
			data = client.mergeModels(data, second);
		}
		work = data.shallowCopy().cloneVertices().cloneColors();
		// Untextured models have no texture array to copy.
		if (work.getFaceTextures() != null)
		{
			work = work.cloneTextures();
		}
		if (models.offset != 0)
		{
			float[] y = work.getVerticesY();
			for (int i = 0; i < work.getVerticesCount(); i++)
			{
				y[i] += models.offset;
			}
		}
		ItemComposition item = client.getItemDefinition(itemId);
		short[] colourFrom = item.getColorToReplace();
		short[] colourTo = item.getColorToReplaceWith();
		for (int i = 0; colourFrom != null && colourTo != null && i < Math.min(colourFrom.length, colourTo.length); i++)
		{
			work.recolor(colourFrom[i], colourTo[i]);
		}
		short[] textureFrom = item.getTextureToReplace();
		short[] textureTo = item.getTextureToReplaceWith();
		for (int i = 0; work.getFaceTextures() != null && textureFrom != null && textureTo != null
			&& i < Math.min(textureFrom.length, textureTo.length); i++)
		{
			work.retexture(textureFrom[i], textureTo[i]);
		}
		ownFaces = work.getFaceCount();
		tasselFaces = capeModels.tassels(models.model0);
		int textured = 0;
		short[] faceTextures = work.getFaceTextures();
		for (int f = 0; faceTextures != null && f < ownFaces; f++)
		{
			if (faceTextures[f] != -1)
			{
				textured++;
			}
		}
		if (textured > 0)
		{
			// Each textured face needs three spare vertices and a texture triangle of its own; copies bring
			// both. One more than needed, in case merging welds some of their vertices.
			int[] probe = data.light().getTexIndices1();
			int triangles = Math.max(1, probe == null ? 0 : probe.length);
			int copies = Math.max((textured * 3 + work.getVerticesCount() - 1) / work.getVerticesCount(),
				(textured + triangles - 1) / triangles) + 1;
			ModelData[] parts = new ModelData[copies + 1];
			parts[0] = work;
			for (int k = 1; k <= copies; k++)
			{
				ModelData copy = data.shallowCopy().cloneVertices();
				float[] x = copy.getVerticesX();
				for (int i = 0; i < copy.getVerticesCount(); i++)
				{
					x[i] += SPARE_AWAY * k;
				}
				parts[k] = copy;
			}
			work = client.mergeModels(parts);
		}

		baseX = work.getVerticesX().clone();
		baseY = work.getVerticesY().clone();
		baseZ = work.getVerticesZ().clone();
		// Spares sit at the centre until used as anchors, so they don't stretch the model's bounds.
		for (int v = 0; v < baseX.length; v++)
		{
			if (baseX[v] > SPARE_AWAY / 2)
			{
				work.getVerticesX()[v] = 0;
				work.getVerticesY()[v] = 0;
				work.getVerticesZ()[v] = 0;
			}
		}
		drawn = work.light(AMBIENT, CONTRAST, LIGHT_X, LIGHT_Y, LIGHT_Z);
		texture = null;
		if (textured > 0)
		{
			int[] spare = IntStream.range(0, baseX.length).filter(v -> baseX[v] > SPARE_AWAY / 2).toArray();
			texture = CapeTexture.of(drawn, ownFaces, spare);
			if (texture == null)
			{
				log.debug("Couldn't set up texture anchors: {}", CapeTexture.problem);
			}
			else
			{
				texture.apply(drawn);
				texture.place(drawn.getVerticesX(), drawn.getVerticesY(), drawn.getVerticesZ(),
					drawn.getFaceIndices1(), drawn.getFaceIndices2(), drawn.getFaceIndices3());
				log.debug("Texture anchors for {} faces", texture.faces());
			}
		}
		cape.setModel(drawn);
		loadedCape = itemId * 2 + bodyType;
		// The mapping is to this model's vertices, so it must be found again.
		mapping = null;
		keptCloth = null;
		keptMapping = null;
		appearance = 0;
		log.debug("Loaded cape {} ({}), models {} {}: {} vertices, {} faces, {} textured",
			item.getName(), itemId, models.model0, models.model1, work.getVerticesCount(), ownFaces, textured);
		return true;
	}

	/**
	 * Finds the real cape's faces in the player's model and matches each drawn vertex to the
	 * nearest of its vertices, both unanimated, by briefly clearing the player's animations.
	 */
	private boolean follow(Player player)
	{
		mapping = null;
		cloth = null;
		int[] range = CapeFaces.find(player);
		if (range == null)
		{
			log.debug("Couldn't find the cape's faces");
			return false;
		}
		faceCount = range[0];
		capeStart = range[1];
		capeEnd = range[2];

		int animation = player.getAnimation();
		int animationFrame = player.getAnimationFrame();
		int pose = player.getPoseAnimation();
		int poseFrame = player.getPoseAnimationFrame();
		player.setAnimation(-1);
		player.setPoseAnimation(-1);
		Model rest = player.getModel();
		player.setAnimation(animation);
		player.setAnimationFrame(animationFrame);
		player.setPoseAnimation(pose);
		player.setPoseAnimationFrame(poseFrame);
		if (rest == null)
		{
			log.debug("No rest pose");
			return false;
		}
		// Copied now: the game may hand back the same model for the next call, posed again.
		int restCount = rest.getVerticesCount();
		float[] rx = Arrays.copyOf(rest.getVerticesX(), restCount);
		float[] ry = Arrays.copyOf(rest.getVerticesY(), restCount);
		float[] rz = Arrays.copyOf(rest.getVerticesZ(), restCount);
		int[] restCorners = corners(rest);
		Model animated = player.getModel();
		// Held items can come and go with the animation (emotes put weapons away), so only the cape's
		// own faces have to be the same in both.
		capeCorners = corners(animated);
		if (capeCorners == null || !Arrays.equals(capeCorners, restCorners))
		{
			log.debug("Rest pose has {} faces, the cape's differ from the animated model's", rest.getFaceCount());
			capeCorners = null;
			return false;
		}

		Set<Integer> vertices = new LinkedHashSet<>();
		int[] a = rest.getFaceIndices1();
		int[] b = rest.getFaceIndices2();
		int[] c = rest.getFaceIndices3();
		for (int face = capeStart; face < capeEnd; face++)
		{
			vertices.add(a[face]);
			vertices.add(b[face]);
			vertices.add(c[face]);
		}

		int count = Math.min(work.getVerticesCount(), drawn.getVerticesCount());

		// Only vertices the cape's own faces use are matched; texture anchors and spares are not.
		boolean[] used = new boolean[count];
		int[] fa = work.getFaceIndices1();
		int[] fb = work.getFaceIndices2();
		int[] fc = work.getFaceIndices3();
		for (int f = 0; f < ownFaces; f++)
		{
			for (int v : new int[]{fa[f], fb[f], fc[f]})
			{
				if (v < count)
				{
					used[v] = true;
				}
			}
		}
		// Line the two up by their centres first, in case the worn cape sits shifted on the body.
		float sx = 0, sy = 0, sz = 0;
		int usedCount = 0;
		for (int i = 0; i < count; i++)
		{
			if (used[i])
			{
				sx -= baseX[i];
				sy -= baseY[i];
				sz -= baseZ[i];
				usedCount++;
			}
		}
		sx /= Math.max(1, usedCount);
		sy /= Math.max(1, usedCount);
		sz /= Math.max(1, usedCount);
		for (int v : vertices)
		{
			sx += rx[v] / vertices.size();
			sy += ry[v] / vertices.size();
			sz += rz[v] / vertices.size();
		}

		int[] map = new int[count];
		Arrays.fill(map, -1);
		boolean byFaces = capeEnd - capeStart == ownFaces;
		if (byFaces)
		{
			// The worn model's faces are in the player's model in the same order: match corner by corner.
			for (int f = 0; f < ownFaces; f++)
			{
				int[] own = {fa[f], fb[f], fc[f]};
				int[] real = {a[capeStart + f], b[capeStart + f], c[capeStart + f]};
				for (int k = 0; k < 3; k++)
				{
					if (own[k] < count && map[own[k]] < 0)
					{
						map[own[k]] = real[k];
					}
				}
			}
		}
		float worst = 0;
		for (int i = 0; i < count; i++)
		{
			if (!used[i] || byFaces && map[i] >= 0)
			{
				if (map[i] >= 0)
				{
					float dx = rx[map[i]] - baseX[i] - sx;
					float dy = ry[map[i]] - baseY[i] - sy;
					float dz = rz[map[i]] - baseZ[i] - sz;
					worst = Math.max(worst, dx * dx + dy * dy + dz * dz);
				}
				continue;
			}
			float best = Float.MAX_VALUE;
			for (int v : vertices)
			{
				float dx = rx[v] - baseX[i] - sx;
				float dy = ry[v] - baseY[i] - sy;
				float dz = rz[v] - baseZ[i] - sz;
				float d = dx * dx + dy * dy + dz * dz;
				if (d < best)
				{
					best = d;
					map[i] = v;
				}
			}
			worst = Math.max(worst, best);
		}
		mapping = map;
		capeVertices = vertices.stream().mapToInt(Integer::intValue).toArray();
		restCapeX = new float[capeVertices.length];
		restCapeZ = new float[capeVertices.length];
		float[] restCapeY = new float[capeVertices.length];
		for (int i = 0; i < capeVertices.length; i++)
		{
			restCapeX[i] = rx[capeVertices[i]];
			restCapeY[i] = ry[capeVertices[i]];
			restCapeZ[i] = rz[capeVertices[i]];
		}
		restSize = size(restCapeX, restCapeY, restCapeZ, null);
		if (keptCloth != null && Arrays.equals(map, keptMapping) && builtPinTassels == config.pinTassels())
		{
			// The game only rebuilt the player's model: the cloth carries on.
			cloth = keptCloth;
			return true;
		}
		builtPinTassels = config.pinTassels();
		cloth = new CapeCloth(map, rx, ry, rz, fa, fb, fc, ownFaces, builtPinTassels ? tasselFaces : new int[0]);
		keptCloth = cloth;
		keptMapping = map;
		log.debug("Cape faces {}..{} of {}, matched {}, {} real cape vertices, {} drawn, shift {} {} {}, furthest match {}, cloth {} particles {} edges {} bends {} across {} riding {} tassel points linked (pieces {})",
			capeStart, capeEnd, faceCount, byFaces ? "by face order" : "by position", vertices.size(), usedCount, sx, sy, sz,
			Math.sqrt(worst), cloth.particles(), cloth.edges(), cloth.bends(), cloth.thickness(), cloth.riders(), cloth.tasselled(), cloth.pieces());
		return true;
	}

	/** The corners of the cape's faces in a model, or null if the model is too small to hold them. */
	private int[] corners(Model model)
	{
		if (model == null || model.getFaceCount() < capeEnd)
		{
			return null;
		}
		int[] a = model.getFaceIndices1();
		int[] b = model.getFaceIndices2();
		int[] c = model.getFaceIndices3();
		int[] corners = new int[(capeEnd - capeStart) * 3];
		for (int f = capeStart; f < capeEnd; f++)
		{
			int i = (f - capeStart) * 3;
			corners[i] = a[f];
			corners[i + 1] = b[f];
			corners[i + 2] = c[f];
		}
		return corners;
	}

	/** Whether the model has the real cape's faces where they were found. */
	private boolean capeMatches(Model model)
	{
		if (model == null || capeCorners == null || model.getFaceCount() < capeEnd)
		{
			return false;
		}
		int[] a = model.getFaceIndices1();
		int[] b = model.getFaceIndices2();
		int[] c = model.getFaceIndices3();
		for (int f = capeStart; f < capeEnd; f++)
		{
			int i = (f - capeStart) * 3;
			if (a[f] != capeCorners[i] || b[f] != capeCorners[i + 1] || c[f] != capeCorners[i + 2])
			{
				return false;
			}
		}
		return true;
	}

	/** Writes the cloth, or the real cape's pose, into the drawn cape, and places it. */
	private void track(Player player)
	{
		if (!setFrame(player))
		{
			return;
		}
		boolean relight = config.relight();
		float[] x = relight ? work.getVerticesX() : drawn.getVerticesX();
		float[] y = relight ? work.getVerticesY() : drawn.getVerticesY();
		float[] z = relight ? work.getVerticesZ() : drawn.getVerticesZ();
		cloth.write(pose.rawX, pose.rawY, pose.rawZ, frame, settings, clothFrame, x, y, z);
		if (bodyYaw != 0)
		{
			// Back from the turned frame the cloth was worked out in to the player's own.
			float c = (float) Math.cos(bodyYaw);
			float sn = (float) Math.sin(bodyYaw);
			for (int i = 0; i < mapping.length; i++)
			{
				if (mapping[i] >= 0)
				{
					float vx = x[i];
					x[i] = vx * c + z[i] * sn;
					z[i] = z[i] * c - vx * sn;
				}
			}
		}
		if (texture != null)
		{
			texture.place(x, y, z, work.getFaceIndices1(), work.getFaceIndices2(), work.getFaceIndices3());
		}

		if (relight)
		{
			drawn = work.light(AMBIENT, CONTRAST, LIGHT_X, LIGHT_Y, LIGHT_Z);
			if (texture != null)
			{
				texture.apply(drawn);
			}
			cape.setModel(drawn);
		}
		drawn.calculateBoundsCylinder();
		place(player);
	}

	/**
	 * How far the animation has turned the cape about the body's upright axis from rest, in the same sense
	 * as the player's facing.
	 */
	private float bodyYaw(float[] x, float[] z)
	{
		if (capeVertices == null)
		{
			return 0;
		}
		float cross = 0;
		float dot = 0;
		for (int i = 0; i < capeVertices.length; i++)
		{
			int v = capeVertices[i];
			if (v >= x.length)
			{
				continue;
			}
			cross += restCapeX[i] * z[v] - restCapeZ[i] * x[v];
			dot += restCapeX[i] * x[v] + restCapeZ[i] * z[v];
		}
		return cross == 0 && dot == 0 ? 0 : (float) Math.atan2(-cross, dot);
	}

	/**
	 * How big the cape is: the average distance of its vertices from their centre. With {@code vertices} the
	 * arrays are the whole model, read at those vertices; without, the arrays are the cape's vertices alone.
	 */
	private static float size(float[] x, float[] y, float[] z, int[] vertices)
	{
		int count = vertices == null ? x.length : vertices.length;
		if (count == 0)
		{
			return 0;
		}
		float cx = 0, cy = 0, cz = 0;
		for (int i = 0; i < count; i++)
		{
			int v = vertices == null ? i : vertices[i];
			if (v >= x.length)
			{
				return 0;
			}
			cx += x[v];
			cy += y[v];
			cz += z[v];
		}
		cx /= count;
		cy /= count;
		cz /= count;
		float total = 0;
		for (int i = 0; i < count; i++)
		{
			int v = vertices == null ? i : vertices[i];
			float dx = x[v] - cx, dy = y[v] - cy, dz = z[v] - cz;
			total += (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
		}
		return total / count;
	}

	// Turns points about the upright axis, in the same sense as the player's facing.
	private static void turn(float[] x, float[] z, float angle)
	{
		float c = (float) Math.cos(angle);
		float s = (float) Math.sin(angle);
		for (int v = 0; v < Math.min(x.length, z.length); v++)
		{
			float px = x[v];
			x[v] = px * c + z[v] * s;
			z[v] = z[v] * c - px * s;
		}
	}

	/** Where the player's model is drawn this moment. */
	private boolean setFrame(Player player)
	{
		WorldView view = player.getWorldView();
		LocalPoint location = player.getLocalLocation();
		if (view == null || location == null)
		{
			return false;
		}
		int height = footprintHeight(view, location, player.getFootprintSize()) - player.getAnimationHeightOffset();
		int yaw = Math.round((float) (bodyYaw * 2048 / (2 * Math.PI)));
		frame.set(location.getX(), location.getY(), height, player.getCurrentOrientation() + yaw, view.getPlane());
		frame.emoteTurn = bodyYaw;
		return true;
	}

	private void readSettings()
	{
		settings.gravity = config.gravity();
		settings.drag = config.drag() / 1000f;
		settings.stiffness = config.stiffness();
		settings.pinned = config.pinned() / 100f;
		settings.iterations = config.iterations();
		settings.slack = config.slack();
		settings.smoothing = config.smoothing() / 1000f;
		settings.stopSmoothing = config.stopSmoothing() / 1000f;
		settings.bend = config.bend() / 100f;
		settings.turnFollow = config.turnFollow() / 100f;
		settings.emoteTurnFollow = config.emoteTurnFollow() / 100f;
		settings.damping = config.damping();
		settings.wind = config.wind();
		settings.ripple = config.ripple() / 100f;
		settings.poseSmoothing = config.poseSmoothing() / 1000f;
		settings.frameTime = config.clothFrameTime() / 1000f;
		settings.pinFollow = config.pinFollow() / 1000f;
		settings.gap = (float) config.symbolGap();
	}

	private void place(Player player)
	{
		WorldView view = player.getWorldView();
		LocalPoint location = player.getLocalLocation();
		if (view == null || location == null)
		{
			return;
		}
		cape.setLocation(location, view.getPlane());
		// setLocation leaves the height alone. Actors stand at their footprint's height, lifted by any
		// animation height offset, as RuneLite's own model outlines place them.
		cape.setZ(footprintHeight(view, location, player.getFootprintSize()) - player.getAnimationHeightOffset());
		cape.setOrientation(player.getCurrentOrientation());
	}

	/**
	 * The highest ground under an actor's footprint, as Perspective.getFootprintTileHeight works it out,
	 * but without moving up a level for bridge tiles first: the view's own height lookup already does.
	 */
	private static int footprintHeight(WorldView view, LocalPoint location, int size)
	{
		int x = location.getX();
		int y = location.getY();
		int plane = view.getPlane();
		int height = view.getTileHeight(x, y, plane);
		if (size == 0)
		{
			return height;
		}
		int half = size / 2;
		int startX = (x - half >> Perspective.LOCAL_COORD_BITS) + 1;
		int startY = (y - half >> Perspective.LOCAL_COORD_BITS) + 1;
		int endX = x + half >> Perspective.LOCAL_COORD_BITS;
		int endY = y + half >> Perspective.LOCAL_COORD_BITS;
		for (int tileX = startX; tileX <= endX; tileX++)
		{
			for (int tileY = startY; tileY <= endY; tileY++)
			{
				height = Math.min(height, view.getTileHeight(tileX << Perspective.LOCAL_COORD_BITS, tileY << Perspective.LOCAL_COORD_BITS, plane));
			}
		}
		height = Math.min(height, view.getTileHeight(x - half, y - half, plane));
		height = Math.min(height, view.getTileHeight(x - half, y + half, plane));
		height = Math.min(height, view.getTileHeight(x + half, y - half, plane));
		height = Math.min(height, view.getTileHeight(x + half, y + half, plane));
		return height;
	}

	private void hideOwnCape(Model model)
	{
		// The face colours are shared with the game's stored model, so this holds until it's rebuilt.
		int[] colours = model.getFaceColors3();
		savedColours = colours.clone();
		hiddenColours = colours;
		for (int face = capeStart; face < capeEnd; face++)
		{
			// The game's mark for a face that isn't drawn.
			colours[face] = -2;
		}
	}

	private void showOwnCape()
	{
		if (hiddenColours != null && savedColours != null && hiddenColours.length == savedColours.length)
		{
			System.arraycopy(savedColours, 0, hiddenColours, 0, savedColours.length);
		}
		hiddenColours = null;
		savedColours = null;
	}

	private void removeObject()
	{
		if (client.isRuneLiteObjectRegistered(cape))
		{
			client.removeRuneLiteObject(cape);
		}
	}

	@Provides
	CapePhysicsConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(CapePhysicsConfig.class);
	}
}
