package com.capephysics;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A cloth simulation of the cape. Each particle is one vertex of the real cape in the player's
 * model. Particles live in world space, so running and turning leave the cloth behind; the top rows
 * are pinned to the real cape's animated pose, and every particle is pulled softly towards it.
 */
final class CapeCloth
{
	// Longest simulation step, in seconds; each frame is split into equal steps no longer than this.
	private static final float STEP = 1f / 120;
	private static final int MAX_STEPS = 12;
	// A move further than this in one frame is a teleport: the cloth starts again from the pose.
	private static final float TELEPORT = 512;
	// How far in model units from the body's back a point may be and still count as collar.
	private static final float COLLAR = 3;
	// How many nearest cape body points each free tassel point is linked to.
	private static final int TASSEL_LINKS = 8;
	// Share of the cape's height below the pinned top over which the pin fades out.
	private static final float PIN_FADE = 0.12f;

	/** Where the player's model is drawn: position on the scene, height, and facing. */
	static final class Frame
	{
		float x;
		float y;
		float h;
		float angle;
		float cos;
		float sin;
		int plane;
		// How much of the angle is an emote turning the body rather than the player's facing, in radians.
		float emoteTurn;

		void set(float x, float y, float h, int orientation, int plane)
		{
			this.x = x;
			this.y = y;
			this.h = h;
			this.angle = (float) (orientation * 2 * Math.PI / 2048);
			this.cos = (float) Math.cos(angle);
			this.sin = (float) Math.sin(angle);
			this.plane = plane;
		}
	}

	/** Tuning values, read from the config each frame. */
	static final class Settings
	{
		float gravity;
		// Air drag per model unit: slowing per second is drag times speed squared.
		float drag;
		float stiffness;
		float pinned;
		int iterations;
		float slack;
		// 0 to 1: how firmly the cloth resists folding.
		float bend;
		// Seconds the pose the spring pulls towards is smoothed over.
		float poseSmoothing;
		// Seconds of real time between changes to the drawn cloth's shape; 0 changes it every frame.
		float frameTime;
		// Seconds the cloth takes to catch up with the player's speed when speeding up, and when slowing down.
		float smoothing;
		float stopSmoothing;
		// Wind speed in model units per second, blowing out from the body through the cape, and 0 to 1:
		// how much it ripples down the cloth and sways it side to side.
		float wind;
		float ripple;
		// Per second: how quickly the cloth's own motion, apart from the real cape's, dies away.
		float damping;
		// 0 to 1: how much of each turn the cloth is carried round by, the rest being left to swing.
		float turnFollow;
		// 0 to 1: the same for a body turned by an emote (a spin is far faster than turning on foot).
		float emoteTurnFollow;
		// Seconds the pinned top takes to follow the body; 0 keeps it exactly on the body, more smooths
		// out the jumps of animation frames.
		float pinFollow;
		// Model units pieces laid over the cloth (symbols, outer layers) are moved further out from it.
		float gap;
	}

	// Player model vertex for each particle, and each drawn vertex's particle.
	private final int[] vertex;
	private final int[] drawnToParticle;
	// 0 at the shoulders, 1 at the hem, from the unanimated cape.
	private final float[] depth;
	// Collar points: in the upper half and level with or in front of the body's back (wrapping round
	// the shoulders), always pinned however low they hang.
	private final boolean[] collar;
	// Each particle's target this step, for the gradual pin just below the pinned top.
	private final float[] stepX;
	private final float[] stepY;
	private final float[] stepH;
	// Each particle's share of the damping (most at the shoulders, least at the hem, so the hem keeps
	// swinging) and of the air drag (varied across the cloth, so parts billow and fold apart).
	private final float[] dampShare;
	private final float[] dragShare;
	// Where each particle sits across the cape, so ripples run at a slant rather than in flat rows.
	private final float[] across;
	private final int[] edgeA;
	private final int[] edgeB;
	private final float[] edgeLength;
	// Pairs across each edge shared by two faces, kept apart so the cloth doesn't fold flat there.
	private final int[] bendA;
	private final int[] bendB;
	private final float[] bendLength;
	// Pieces not joined to the main cloth (a god cape's symbol in front of it) ride on its surface. Each of
	// their particles is tied to a main-cloth triangle under it: a spot on the triangle, and its offset
	// from there in the cloth's own directions at that spot (along, across, out). Worked out on the pose.
	private final boolean[] rider;
	// How many free tassel points were linked to the cape body, for the log.
	private int tasselled;
	// Which side of the cloth each riding particle's piece sits on as a whole: the way the gap moves it.
	private final float[] rideSide;
	// The last tying of loose pieces, for the log, and whether it's been reported.
	private String bindReport;
	// Which loose piece each particle belongs to (its root), so pieces further out can be set further apart.
	private final int[] pieceOf;
	private final int[] rideA;
	private final int[] rideB;
	private final int[] rideC;
	private final float[] rideAt;
	private final float[] rideOffset;
	private boolean bound;
	// The main cloth's faces, and the cloth's smooth facing at each particle.
	private final int[] mainA;
	private final int[] mainB;
	private final int[] mainC;
	private final float[] normalX;
	private final float[] normalY;
	private final float[] normalH;
	// Pairs across the cape's thickness (its outer side and the side against the back), held at their
	// rest distance so the two sides can't squash together or pass through each other.
	private final int[] thickA;
	private final int[] thickB;
	private final float[] thickLength;
	// Sizes of the cloth's pieces, for the log.
	private String pieces;
	// +1 if the cape hangs on the +z side of the body in model space, else -1.
	private final float side;

	private final int n;
	// World positions now and one step ago (x, y on the scene, h height; h grows downwards).
	private final float[] px;
	private final float[] py;
	private final float[] ph;
	private final float[] qx;
	private final float[] qy;
	private final float[] qh;
	// The real cape's pose in world space at the last frame and this one, and in model space now.
	private final float[] fromX;
	private final float[] fromY;
	private final float[] fromH;
	private final float[] toX;
	private final float[] toY;
	private final float[] toH;
	private final float[] poseX;
	private final float[] poseY;
	private final float[] poseZ;
	// The pose smoothed over a short time, which the spring pulls towards: animations step from frame
	// to frame, and pulling at each step makes the cloth jiggle.
	private final float[] smoothX;
	private final float[] smoothY;
	private final float[] smoothZ;
	// The pinned top's place on the body, following the pose through a quick spring in the model, so it
	// moves and turns with the body exactly but softens the jumps between animation frames.
	private final float[] pinX;
	private final float[] pinY;
	private final float[] pinZ;
	// The cloth's shape around the player as last drawn (world directions, held between cloth frames).
	private final float[] heldX;
	private final float[] heldY;
	private final float[] heldZ;
	private boolean held;
	// The cloth is simulated around an eased copy of the player's position, which speeds up and
	// slows down smoothly where the player starts and stops at once.
	private final Frame frame = new Frame();
	private float easedX;
	private float easedY;
	// The eased body's velocity and how fast that velocity is changing.
	private float easedSpeedX;
	private float easedSpeedY;
	private float easedPushX;
	private float easedPushY;
	// How far the eased body moved this frame; the cloth is damped relative to this, not to the pose,
	// so swings from animations carry through.
	private float moveX;
	private float moveY;
	private float moveH;
	// The player's own position last frame, to spot teleports.
	private float lastX;
	private float lastY;
	private boolean started;
	// Seconds of wind so far, to vary it smoothly.
	private float windTime;
	// Length of the last step, to carry the motion over into a step of another length.
	private float lastStep;

	/**
	 * @param mapping each drawn vertex's vertex in the player's model
	 * @param restX the player's unanimated model, to measure the cloth at rest
	 * @param faceA the drawn model's faces, to join particles with edges
	 */
	CapeCloth(int[] mapping, float[] restX, float[] restY, float[] restZ, int[] faceA, int[] faceB, int[] faceC, int faceCount, int[] tassels)
	{
		Map<Integer, Integer> particles = new LinkedHashMap<>();
		drawnToParticle = new int[mapping.length];
		for (int i = 0; i < mapping.length; i++)
		{
			// -1: a vertex no face of the cape uses, left alone.
			drawnToParticle[i] = mapping[i] < 0 ? -1 : particles.computeIfAbsent(mapping[i], v -> particles.size());
		}
		n = particles.size();
		vertex = new int[n];
		particles.forEach((v, p) -> vertex[p] = v);

		float top = Float.MAX_VALUE;
		float bottom = -Float.MAX_VALUE;
		float zSum = 0;
		for (int v : vertex)
		{
			top = Math.min(top, restY[v]);
			bottom = Math.max(bottom, restY[v]);
			zSum += restZ[v];
		}
		side = zSum >= 0 ? 1 : -1;
		float height = Math.max(1, bottom - top);
		depth = new float[n];
		for (int p = 0; p < n; p++)
		{
			depth[p] = (restY[vertex[p]] - top) / height;
		}
		collar = new boolean[n];
		for (int p = 0; p < n; p++)
		{
			collar[p] = depth[p] < 0.5f && restZ[vertex[p]] * side < COLLAR;
		}
		stepX = new float[n];
		stepY = new float[n];
		stepH = new float[n];
		dampShare = new float[n];
		dragShare = new float[n];
		across = new float[n];
		for (int p = 0; p < n; p++)
		{
			dampShare[p] = 1.4f - 0.8f * depth[p];
			across[p] = restX[vertex[p]];
			dragShare[p] = 1 + 0.35f * (float) Math.sin(restX[vertex[p]] * 0.09f + depth[p] * 5)
				* (float) Math.cos(restX[vertex[p]] * 0.05f - depth[p] * 3);
		}

		Set<Long> seen = new HashSet<>();
		int[] a = new int[faceCount * 3];
		int[] b = new int[faceCount * 3];
		int edges = 0;
		for (int f = 0; f < faceCount; f++)
		{
			int[] corners = {faceA[f], faceB[f], faceC[f]};
			for (int k = 0; k < 3; k++)
			{
				int i = corners[k];
				int j = corners[(k + 1) % 3];
				if (i >= mapping.length || j >= mapping.length)
				{
					continue;
				}
				int p = drawnToParticle[i];
				int q = drawnToParticle[j];
				if (p >= 0 && q >= 0 && p != q && seen.add((long) Math.min(p, q) << 32 | Math.max(p, q)))
				{
					a[edges] = p;
					b[edges] = q;
					edges++;
				}
			}
		}
		edgeA = new int[edges];
		edgeB = new int[edges];
		edgeLength = new float[edges];
		for (int e = 0; e < edges; e++)
		{
			edgeA[e] = a[e];
			edgeB[e] = b[e];
			int u = vertex[a[e]];
			int v = vertex[b[e]];
			float dx = restX[u] - restX[v];
			float dy = restY[u] - restY[v];
			float dz = restZ[u] - restZ[v];
			edgeLength[e] = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
		}

		Map<Long, Integer> opposite = new HashMap<>();
		Set<Long> bent = new HashSet<>();
		int[] ba = new int[faceCount * 3];
		int[] bb = new int[faceCount * 3];
		int bends = 0;
		for (int f = 0; f < faceCount; f++)
		{
			if (faceA[f] >= mapping.length || faceB[f] >= mapping.length || faceC[f] >= mapping.length)
			{
				continue;
			}
			int[] corners = {drawnToParticle[faceA[f]], drawnToParticle[faceB[f]], drawnToParticle[faceC[f]]};
			if (corners[0] < 0 || corners[1] < 0 || corners[2] < 0 || corners[0] == corners[1] || corners[1] == corners[2] || corners[0] == corners[2])
			{
				continue;
			}
			for (int k = 0; k < 3; k++)
			{
				int p = corners[k];
				int q = corners[(k + 1) % 3];
				int o = corners[(k + 2) % 3];
				long edge = (long) Math.min(p, q) << 32 | Math.max(p, q);
				Integer other = opposite.putIfAbsent(edge, o);
				if (other != null && other != o)
				{
					long pair = (long) Math.min(other, o) << 32 | Math.max(other, o);
					if (!seen.contains(pair) && bent.add(pair))
					{
						ba[bends] = other;
						bb[bends] = o;
						bends++;
					}
				}
			}
		}
		bendA = Arrays.copyOf(ba, bends);
		bendB = Arrays.copyOf(bb, bends);
		bendLength = new float[bends];
		for (int e = 0; e < bends; e++)
		{
			bendLength[e] = distance(restX, restY, restZ, vertex[bendA[e]], vertex[bendB[e]]);
		}

		// Pieces of the cloth joined by edges; the biggest is the main cloth, the rest ride on it.
		int[] piece = new int[n];
		for (int p = 0; p < n; p++)
		{
			piece[p] = p;
		}
		for (int e = 0; e < edgeA.length; e++)
		{
			int ra = root(piece, edgeA[e]);
			int rb = root(piece, edgeB[e]);
			piece[ra] = rb;
		}
		int[] size = new int[n];
		int biggest = -1;
		for (int p = 0; p < n; p++)
		{
			int r = root(piece, p);
			size[r]++;
			if (biggest < 0 || size[r] > size[biggest])
			{
				biggest = r;
			}
		}
		StringBuilder sizes = new StringBuilder();
		for (int p = 0; p < n; p++)
		{
			if (size[p] > 0)
			{
				sizes.append(sizes.length() == 0 ? "" : " ").append(size[p]);
			}
		}
		pieces = sizes.toString();
		pieceOf = new int[n];
		for (int p = 0; p < n; p++)
		{
			pieceOf[p] = root(piece, p);
		}
		boolean[] main = new boolean[n];
		for (int p = 0; p < n; p++)
		{
			main[p] = root(piece, p) == biggest;
		}
		// Tassels hanging over the cape ride on it too, pinned to the cloth beneath instead of hanging loose.
		// Only their points that belong to no other face: points shared with the cape body stay cloth, so the
		// cloth under the tassels stays whole.
		boolean[] tasselFace = new boolean[faceCount];
		for (int f : tassels)
		{
			if (f < faceCount)
			{
				tasselFace[f] = true;
			}
		}
		boolean[] onBody = new boolean[n];
		for (int f = 0; f < faceCount; f++)
		{
			if (tasselFace[f])
			{
				continue;
			}
			for (int corner : new int[]{faceA[f], faceB[f], faceC[f]})
			{
				if (corner < mapping.length && drawnToParticle[corner] >= 0)
				{
					onBody[drawnToParticle[corner]] = true;
				}
			}
		}
		boolean[] freeTassel = new boolean[n];
		for (int f = 0; f < faceCount; f++)
		{
			if (!tasselFace[f])
			{
				continue;
			}
			for (int corner : new int[]{faceA[f], faceB[f], faceC[f]})
			{
				if (corner < mapping.length && drawnToParticle[corner] >= 0 && !onBody[drawnToParticle[corner]])
				{
					freeTassel[drawnToParticle[corner]] = true;
				}
			}
		}
		// Each free tassel point is linked to the nearest points of the cape body at their rest distance, so
		// it stays with the cloth instead of swinging into it. It's still simulated as part of the cloth.
		List<int[]> tasselLinks = new ArrayList<>();
		List<Float> tasselLengths = new ArrayList<>();
		for (int p = 0; p < n; p++)
		{
			if (!freeTassel[p])
			{
				continue;
			}
			float[] best = new float[TASSEL_LINKS];
			int[] bestQ = new int[TASSEL_LINKS];
			Arrays.fill(best, Float.MAX_VALUE);
			Arrays.fill(bestQ, -1);
			for (int q = 0; q < n; q++)
			{
				if (freeTassel[q] || !onBody[q])
				{
					continue;
				}
				float d = distance(restX, restY, restZ, vertex[p], vertex[q]);
				for (int k = 0; k < TASSEL_LINKS; k++)
				{
					if (d < best[k])
					{
						for (int m = TASSEL_LINKS - 1; m > k; m--)
						{
							best[m] = best[m - 1];
							bestQ[m] = bestQ[m - 1];
						}
						best[k] = d;
						bestQ[k] = q;
						break;
					}
				}
			}
			for (int k = 0; k < TASSEL_LINKS; k++)
			{
				if (bestQ[k] >= 0)
				{
					tasselLinks.add(new int[]{p, bestQ[k]});
					tasselLengths.add(best[k]);
				}
			}
			tasselled++;
		}
		List<int[]> mainFaces = new ArrayList<>();
		for (int f = 0; f < faceCount; f++)
		{
			if (faceA[f] >= mapping.length || faceB[f] >= mapping.length || faceC[f] >= mapping.length)
			{
				continue;
			}
			int a1 = drawnToParticle[faceA[f]];
			int b1 = drawnToParticle[faceB[f]];
			int c1 = drawnToParticle[faceC[f]];
			if (a1 >= 0 && b1 >= 0 && c1 >= 0 && a1 != b1 && b1 != c1 && a1 != c1 && main[a1] && main[b1] && main[c1])
			{
				mainFaces.add(new int[]{a1, b1, c1});
			}
		}
		mainA = new int[mainFaces.size()];
		mainB = new int[mainFaces.size()];
		mainC = new int[mainFaces.size()];
		for (int i = 0; i < mainA.length; i++)
		{
			mainA[i] = mainFaces.get(i)[0];
			mainB[i] = mainFaces.get(i)[1];
			mainC[i] = mainFaces.get(i)[2];
		}
		normalX = new float[n];
		normalY = new float[n];
		normalH = new float[n];
		rider = new boolean[n];
		for (int p = 0; p < n; p++)
		{
			rider[p] = !main[p] && mainA.length > 0;
		}
		rideA = new int[n];
		rideB = new int[n];
		rideC = new int[n];
		rideAt = new float[n * 2];
		rideOffset = new float[n * 3];
		rideSide = new float[n];

		// Across the thickness: each main-cloth particle with up to three nearest others it has no edge or
		// bend pair with, closer than most edges are long.
		float[] lengths = edgeLength.clone();
		Arrays.sort(lengths);
		float reach = lengths.length == 0 ? 0 : lengths[lengths.length / 2] * 0.75f;
		Set<Long> paired = new HashSet<>(seen);
		paired.addAll(bent);
		List<int[]> thick = new ArrayList<>();
		List<Float> thickLengths = new ArrayList<>();
		for (int p = 0; p < n && reach > 0; p++)
		{
			if (!main[p])
			{
				continue;
			}
			float[] best = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE};
			int[] bestQ = {-1, -1, -1};
			for (int q = 0; q < n; q++)
			{
				if (q == p || !main[q] || paired.contains((long) Math.min(p, q) << 32 | Math.max(p, q)))
				{
					continue;
				}
				float d = distance(restX, restY, restZ, vertex[p], vertex[q]);
				if (d >= reach)
				{
					continue;
				}
				for (int k = 0; k < 3; k++)
				{
					if (d < best[k])
					{
						for (int m = 2; m > k; m--)
						{
							best[m] = best[m - 1];
							bestQ[m] = bestQ[m - 1];
						}
						best[k] = d;
						bestQ[k] = q;
						break;
					}
				}
			}
			for (int k = 0; k < 3; k++)
			{
				int q = bestQ[k];
				if (q >= 0 && paired.add((long) Math.min(p, q) << 32 | Math.max(p, q)))
				{
					thick.add(new int[]{p, q});
					thickLengths.add(best[k]);
				}
			}
		}

		thick.addAll(tasselLinks);
		thickLengths.addAll(tasselLengths);
		thickA = new int[thick.size()];
		thickB = new int[thick.size()];
		thickLength = new float[thick.size()];
		for (int i = 0; i < thickA.length; i++)
		{
			thickA[i] = thick.get(i)[0];
			thickB[i] = thick.get(i)[1];
			thickLength[i] = thickLengths.get(i);
		}

		px = new float[n];
		py = new float[n];
		ph = new float[n];
		qx = new float[n];
		qy = new float[n];
		qh = new float[n];
		fromX = new float[n];
		fromY = new float[n];
		fromH = new float[n];
		toX = new float[n];
		toY = new float[n];
		toH = new float[n];
		pinX = new float[n];
		pinY = new float[n];
		pinZ = new float[n];
		smoothX = new float[n];
		smoothY = new float[n];
		smoothZ = new float[n];
		heldX = new float[n];
		heldY = new float[n];
		heldZ = new float[n];
		poseX = new float[n];
		poseY = new float[n];
		poseZ = new float[n];
	}

	int particles()
	{
		return n;
	}

	int edges()
	{
		return edgeLength.length;
	}

	int bends()
	{
		return bendLength.length;
	}

	String pieces()
	{
		return pieces;
	}

	int thickness()
	{
		return thickLength.length;
	}

	/** What the last tying of loose pieces found, once; null when there's nothing new. */
	String takeBindReport()
	{
		String report = bindReport;
		bindReport = null;
		return report;
	}

	int tasselled()
	{
		return tasselled;
	}

	int riders()
	{
		int count = 0;
		for (boolean r : rider)
		{
			count += r ? 1 : 0;
		}
		return count;
	}

	private static int root(int[] piece, int p)
	{
		while (piece[p] != p)
		{
			piece[p] = piece[piece[p]];
			p = piece[p];
		}
		return p;
	}

	/** Whether a particle is held to the body: in the pinned top, or part of the collar. */
	private boolean fixed(int p, float pinned)
	{
		return depth[p] <= pinned || collar[p];
	}

	// Just below the pinned top, draws each particle part of the way back to its place, less so further down.
	private void fadePin(float pinned)
	{
		for (int p = 0; p < n; p++)
		{
			if (fixed(p, pinned) || rider[p] || depth[p] >= pinned + PIN_FADE)
			{
				continue;
			}
			float w = 1 - (depth[p] - pinned) / PIN_FADE;
			float k = w * w * 0.3f;
			float dx = (stepX[p] - px[p]) * k;
			float dy = (stepY[p] - py[p]) * k;
			float dh = (stepH[p] - ph[p]) * k;
			px[p] += dx;
			py[p] += dy;
			ph[p] += dh;
			qx[p] += dx;
			qy[p] += dy;
			qh[p] += dh;
		}
	}

	/**
	 * Puts each riding particle on its triangle: the spot on it plus its offset in the cloth's directions
	 * there. Ties each rider to its triangle first, on the pose, the first time and after each restart.
	 */
	private void ride(float gap)
	{
		if (!any(rider))
		{
			return;
		}
		if (!bound)
		{
			bind();
			bound = true;
		}
		smoothFacing(px, py, ph);
		float[] axes = new float[9];
		for (int p = 0; p < n; p++)
		{
			if (!rider[p])
			{
				continue;
			}
			int a = rideA[p], b = rideB[p], c = rideC[p];
			float s1 = rideAt[p * 2], t1 = rideAt[p * 2 + 1];
			if (!axes(px, py, ph, a, b, c, s1, t1, axes))
			{
				continue;
			}
			float ox = rideOffset[p * 3], oy = rideOffset[p * 3 + 1], oz = rideOffset[p * 3 + 2];
			// Further out by the gap, all of a piece the same way (the side it sits on as a whole), so the cloth
			// bending between its points can't poke through it.
			oz += gap * rideSide[p];
			float x = px[a] + (px[b] - px[a]) * s1 + (px[c] - px[a]) * t1 + axes[0] * ox + axes[3] * oy + axes[6] * oz;
			float y = py[a] + (py[b] - py[a]) * s1 + (py[c] - py[a]) * t1 + axes[1] * ox + axes[4] * oy + axes[7] * oz;
			float h = ph[a] + (ph[b] - ph[a]) * s1 + (ph[c] - ph[a]) * t1 + axes[2] * ox + axes[5] * oy + axes[8] * oz;
			qx[p] += x - px[p];
			qy[p] += y - py[p];
			qh[p] += h - ph[p];
			px[p] = x;
			py[p] = y;
			ph[p] = h;
		}
	}

	// Ties each rider to the triangle beneath it on the pose (or the nearest spot on the nearest one).
	private void bind()
	{
		smoothFacing(stepX, stepY, stepH);
		float[] axes = new float[9];
		for (int p = 0; p < n; p++)
		{
			if (!rider[p])
			{
				continue;
			}
			float bestScore = Float.MAX_VALUE;
			for (int f = 0; f < mainA.length; f++)
			{
				int a = mainA[f], b = mainB[f], c = mainC[f];
				float[] st = closest(stepX, stepY, stepH, a, b, c, stepX[p], stepY[p], stepH[p]);
				if (st == null)
				{
					continue;
				}
				// Inside the triangle's outline, the nearest along its facing; otherwise much worse.
				float score = st[2] + (st[3] > 0 ? 1000 + st[3] : 0);
				if (score < bestScore)
				{
					bestScore = score;
					rideA[p] = a;
					rideB[p] = b;
					rideC[p] = c;
					rideAt[p * 2] = st[0];
					rideAt[p * 2 + 1] = st[1];
				}
			}
			int a = rideA[p], b = rideB[p], c = rideC[p];
			float s1 = rideAt[p * 2], t1 = rideAt[p * 2 + 1];
			if (bestScore == Float.MAX_VALUE || !axes(stepX, stepY, stepH, a, b, c, s1, t1, axes))
			{
				rider[p] = false;
				continue;
			}
			float dx = stepX[p] - (stepX[a] + (stepX[b] - stepX[a]) * s1 + (stepX[c] - stepX[a]) * t1);
			float dy = stepY[p] - (stepY[a] + (stepY[b] - stepY[a]) * s1 + (stepY[c] - stepY[a]) * t1);
			float dh = stepH[p] - (stepH[a] + (stepH[b] - stepH[a]) * s1 + (stepH[c] - stepH[a]) * t1);
			rideOffset[p * 3] = dx * axes[0] + dy * axes[1] + dh * axes[2];
			rideOffset[p * 3 + 1] = dx * axes[3] + dy * axes[4] + dh * axes[5];
			float out = dx * axes[6] + dy * axes[7] + dh * axes[8];
			rideOffset[p * 3 + 2] = out;
		}

		// Loose pieces' average distance out from the cloth, and which side of it they sit on as a whole.
		Map<Integer, float[]> outBy = new HashMap<>();
		for (int p = 0; p < n; p++)
		{
			if (rider[p])
			{
				float[] sum = outBy.computeIfAbsent(pieceOf[p], k -> new float[3]);
				sum[0] += Math.abs(rideOffset[p * 3 + 2]);
				sum[1]++;
				sum[2] += rideOffset[p * 3 + 2];
			}
		}
		for (int p = 0; p < n; p++)
		{
			if (rider[p])
			{
				rideSide[p] = outBy.get(pieceOf[p])[2] >= 0 ? 1 : -1;
			}
		}
		StringBuilder report = new StringBuilder();
		for (float[] out : outBy.values())
		{
			report.append(String.format("%s%d points %.1f out", report.length() == 0 ? "" : "; ", (int) out[1], out[0] / out[1]));
		}
		bindReport = report.toString();
	}

	/**
	 * The point's nearest spot on a triangle, as shares (s, t) of its two edges from the first corner, kept
	 * inside the triangle, with the distance off its plane and how far outside its outline the point lies.
	 */
	private static float[] closest(float[] x, float[] y, float[] h, int a, int b, int c, float vx, float vy, float vh)
	{
		float ex = x[b] - x[a], ey = y[b] - y[a], eh = h[b] - h[a];
		float gx = x[c] - x[a], gy = y[c] - y[a], gh = h[c] - h[a];
		float ee = ex * ex + ey * ey + eh * eh, eg = ex * gx + ey * gy + eh * gh, gg = gx * gx + gy * gy + gh * gh;
		float det = ee * gg - eg * eg;
		if (det < 1e-6f)
		{
			return null;
		}
		float dx = vx - x[a], dy = vy - y[a], dh = vh - h[a];
		float de = dx * ex + dy * ey + dh * eh, dg = dx * gx + dy * gy + dh * gh;
		float s = (de * gg - dg * eg) / det;
		float t = (dg * ee - de * eg) / det;
		float outside = Math.max(0, -s) + Math.max(0, -t) + Math.max(0, s + t - 1);
		// Kept inside, so a spot outside the triangle can't magnify its motion.
		s = Math.max(0, s);
		t = Math.max(0, t);
		if (s + t > 1)
		{
			float sum = s + t;
			s /= sum;
			t /= sum;
		}
		float px = x[a] + ex * s + gx * t - vx, py = y[a] + ey * s + gy * t - vy, ph = h[a] + eh * s + gh * t - vh;
		return new float[]{s, t, (float) Math.sqrt(px * px + py * py + ph * ph), outside};
	}

	// The cloth's smooth facing at each main particle: the sum of its faces' unit facings.
	private void smoothFacing(float[] x, float[] y, float[] h)
	{
		Arrays.fill(normalX, 0);
		Arrays.fill(normalY, 0);
		Arrays.fill(normalH, 0);
		for (int f = 0; f < mainA.length; f++)
		{
			int a = mainA[f], b = mainB[f], c = mainC[f];
			float ex = x[b] - x[a], ey = y[b] - y[a], eh = h[b] - h[a];
			float gx = x[c] - x[a], gy = y[c] - y[a], gh = h[c] - h[a];
			float nx = ey * gh - eh * gy, ny = eh * gx - ex * gh, nh = ex * gy - ey * gx;
			float length = (float) Math.sqrt(nx * nx + ny * ny + nh * nh);
			if (length < 1e-4f)
			{
				continue;
			}
			for (int v : new int[]{a, b, c})
			{
				normalX[v] += nx / length;
				normalY[v] += ny / length;
				normalH[v] += nh / length;
			}
		}
	}

	/**
	 * The cloth's own directions at a spot on a triangle: out along its smooth facing there, along the
	 * triangle's first edge with that facing taken out, and across. False if there's no clear facing.
	 */
	private boolean axes(float[] x, float[] y, float[] h, int a, int b, int c, float s, float t, float[] out)
	{
		float r = 1 - s - t;
		float nx = normalX[a] * r + normalX[b] * s + normalX[c] * t;
		float ny = normalY[a] * r + normalY[b] * s + normalY[c] * t;
		float nh = normalH[a] * r + normalH[b] * s + normalH[c] * t;
		float nl = (float) Math.sqrt(nx * nx + ny * ny + nh * nh);
		if (nl < 1e-3f)
		{
			return false;
		}
		nx /= nl;
		ny /= nl;
		nh /= nl;
		float ex = x[b] - x[a], ey = y[b] - y[a], eh = h[b] - h[a];
		float along = ex * nx + ey * ny + eh * nh;
		ex -= along * nx;
		ey -= along * ny;
		eh -= along * nh;
		float el = (float) Math.sqrt(ex * ex + ey * ey + eh * eh);
		if (el < 1e-4f)
		{
			return false;
		}
		ex /= el;
		ey /= el;
		eh /= el;
		out[0] = ex;
		out[1] = ey;
		out[2] = eh;
		out[3] = ny * eh - nh * ey;
		out[4] = nh * ex - nx * eh;
		out[5] = nx * ey - ny * ex;
		out[6] = nx;
		out[7] = ny;
		out[8] = nh;
		return true;
	}

	private static boolean any(boolean[] flags)
	{
		for (boolean flag : flags)
		{
			if (flag)
			{
				return true;
			}
		}
		return false;
	}

	private static float distance(float[] x, float[] y, float[] z, int u, int v)
	{
		float dx = x[u] - x[v];
		float dy = y[u] - y[v];
		float dz = z[u] - z[v];
		return (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
	}

	/** Forgets the cloth's motion; it starts again from the pose next frame. */
	void reset()
	{
		started = false;
		held = false;
	}

	/**
	 * Runs the simulation up to now, with the real cape's pose as drawn this frame (mx, my, mz) and
	 * blended towards the next animation frame (bx, by, bz), both in the player's model.
	 */
	void simulate(float[] mx, float[] my, float[] mz, float[] bx, float[] by, float[] bz, Frame now, float dt, Settings s)
	{
		boolean teleport = !started || now.plane != frame.plane
			|| Math.abs(now.x - lastX) + Math.abs(now.y - lastY) > TELEPORT;
		float rawX = dt > 0 ? (now.x - lastX) / dt : 0;
		float rawY = dt > 0 ? (now.y - lastY) / dt : 0;
		lastX = now.x;
		lastY = now.y;
		if (!teleport && s.turnFollow > 0)
		{
			// The facing's turn and an emote's turn are carried round by their own shares.
			float emote = wrap(now.emoteTurn - frame.emoteTurn);
			float facing = wrap(now.angle - frame.angle) - emote;
			carryRound(facing * s.turnFollow + emote * s.emoteTurnFollow);
		}
		if (!teleport && rawX == 0 && rawY == 0
			&& Math.abs(easedSpeedX) + Math.abs(easedSpeedY) < 1 && Math.abs(easedPushX) + Math.abs(easedPushY) < 1)
		{
			// Standing still and settled: bring the eased body back onto the player, cloth and all.
			shift(now.x - easedX, now.y - easedY);
			easedSpeedX = easedSpeedY = easedPushX = easedPushY = 0;
		}
		float startX = easedX;
		float startY = easedY;
		boolean slowing = rawX * rawX + rawY * rawY < easedSpeedX * easedSpeedX + easedSpeedY * easedSpeedY;
		float easing = slowing ? s.stopSmoothing : s.smoothing;
		if (teleport)
		{
			easedX = now.x;
			easedY = now.y;
			easedSpeedX = easedSpeedY = easedPushX = easedPushY = 0;
		}
		else if (easing <= 0)
		{
			easedSpeedX = rawX;
			easedSpeedY = rawY;
			easedPushX = easedPushY = 0;
			easedX += rawX * dt;
			easedY += rawY * dt;
		}
		else
		{
			// The eased body's speed follows the player's through a critically damped spring, so it
			// speeds up and slows down gently instead of all at once.
			float w = 2 / easing;
			float h = Math.min(dt, 0.1f);
			easedPushX += (w * w * (rawX - easedSpeedX) - 2 * w * easedPushX) * h;
			easedPushY += (w * w * (rawY - easedSpeedY) - 2 * w * easedPushY) * h;
			easedSpeedX += easedPushX * h;
			easedSpeedY += easedPushY * h;
			easedX += easedSpeedX * h;
			easedY += easedSpeedY * h;
		}
		moveX = easedX - startX;
		moveY = easedY - startY;
		moveH = now.h - frame.h;
		System.arraycopy(toX, 0, fromX, 0, n);
		System.arraycopy(toY, 0, fromY, 0, n);
		System.arraycopy(toH, 0, fromH, 0, n);
		copyFrame(now);
		frame.x = easedX;
		frame.y = easedY;
		float smooth = teleport || s.poseSmoothing <= 0 ? 1 : 1 - (float) Math.exp(-dt / s.poseSmoothing);
		float pinSmooth = teleport || !started || s.pinFollow <= 0 ? 1 : 1 - (float) Math.exp(-dt / s.pinFollow);
		for (int p = 0; p < n; p++)
		{
			int v = vertex[p];
			poseX[p] = mx[v];
			poseY[p] = my[v];
			poseZ[p] = mz[v];
			// The spring pulls towards the blended pose (bx, by, bz); pinned particles keep to the drawn one.
			smoothX[p] += (bx[v] - smoothX[p]) * smooth;
			smoothY[p] += (by[v] - smoothY[p]) * smooth;
			smoothZ[p] += (bz[v] - smoothZ[p]) * smooth;
			pinX[p] += (mx[v] - pinX[p]) * pinSmooth;
			pinY[p] += (my[v] - pinY[p]) * pinSmooth;
			pinZ[p] += (mz[v] - pinZ[p]) * pinSmooth;
			// Pinned particles keep to their place on the body; the rest are pulled towards the smoothed pose.
			boolean pinned = fixed(p, s.pinned);
			float x = pinned ? pinX[p] : smoothX[p];
			float y = pinned ? pinY[p] : smoothY[p];
			float z = pinned ? pinZ[p] : smoothZ[p];
			toX[p] = frame.x + x * frame.cos + z * frame.sin;
			toY[p] = frame.y + z * frame.cos - x * frame.sin;
			toH[p] = frame.h + y;
		}

		if (teleport)
		{
			for (int p = 0; p < n; p++)
			{
				px[p] = qx[p] = fromX[p] = toX[p];
				py[p] = qy[p] = fromY[p] = toY[p];
				ph[p] = qh[p] = fromH[p] = toH[p];
			}
			lastStep = 0;
			started = true;
			held = false;
			bound = false;
			return;
		}

		float time = Math.min(dt, STEP * MAX_STEPS);
		if (time <= 0)
		{
			return;
		}
		int steps = (int) Math.ceil(time / STEP);
		float h = time / steps;
		for (int k = 1; k <= steps; k++)
		{
			step((float) (k - 1) / steps, (float) k / steps, h, s);
		}
	}

	/** One step of length h, moving the real cape's pose from share {@code before} to {@code along} of this frame. */
	private void step(float before, float along, float h, Settings s)
	{
		float carry = lastStep > 0 ? h / lastStep : 1;
		lastStep = h;
		float fall = s.gravity * h * h;
		// The air's own motion over this step, in the player's own frame, so it blows the same whichever
		// way they face: out from the body through the cape, with a slow sway from side to side.
		windTime += h;
		float sway = s.ripple * 0.4f * (float) (Math.sin(windTime * 1.1) + Math.sin(windTime * 1.7 + 2)) / 2;
		for (int p = 0; p < n; p++)
		{
			float tx = fromX[p] + (toX[p] - fromX[p]) * along;
			float ty = fromY[p] + (toY[p] - fromY[p]) * along;
			float th = fromH[p] + (toH[p] - fromH[p]) * along;
			stepX[p] = tx;
			stepY[p] = ty;
			stepH[p] = th;
			if (fixed(p, s.pinned))
			{
				qx[p] = px[p] = tx;
				qy[p] = py[p] = ty;
				qh[p] = ph[p] = th;
				continue;
			}
			// Motion over the last step, scaled to this step's length.
			float mx = (px[p] - qx[p]) * carry;
			float my = (py[p] - qy[p]) * carry;
			float mh = (ph[p] - qh[p]) * carry;
			// Air drag grows with the square of speed through the air: little when walking, much more when
			// running. Each particle's air flutters a little apart from the rest, so the cloth ripples.
			// Ripples run down the cloth and across it at a slant, so it never hangs as one flat sheet.
			float wave = (float) Math.sin(depth[p] * 7 + across[p] * 0.06f - windTime * 4.5f);
			float out = side * s.wind * (1 + s.ripple * 0.8f * wave) * h;
			float sideways = s.wind * (sway + s.ripple * 0.25f * wave) * h;
			float ax = sideways * frame.cos + out * frame.sin;
			float ay = out * frame.cos - sideways * frame.sin;
			float rx = mx - ax;
			float ry = my - ay;
			float keep = 1 / (1 + s.drag * dragShare[p] * (float) Math.sqrt(rx * rx + ry * ry + mh * mh));
			mx = ax + rx * keep;
			my = ay + ry * keep;
			mh *= keep;
			// Damping of the cloth's motion apart from the body's, so swings settle.
			float damp = 1 - (float) Math.exp(-s.damping * dampShare[p] * h);
			mx -= (mx - moveX * (along - before)) * damp;
			my -= (my - moveY * (along - before)) * damp;
			mh -= (mh - moveH * (along - before)) * damp;
			// A spring back towards the real cape's shape, weaker towards the hem.
			float spring = s.stiffness * s.stiffness * (1 - depth[p]) * h * h;
			float vx = mx + (tx - px[p]) * spring;
			float vy = my + (ty - py[p]) * spring;
			float vh = mh + (th - ph[p]) * spring;
			qx[p] = px[p];
			qy[p] = py[p];
			qh[p] = ph[p];
			px[p] += vx;
			py[p] += vy;
			ph[p] += vh + fall;
		}

		for (int it = 0; it < s.iterations; it++)
		{
			hold(edgeA, edgeB, edgeLength, 1, s.pinned);
			hold(thickA, thickB, thickLength, 1, s.pinned);
			if (s.bend > 0)
			{
				hold(bendA, bendB, bendLength, s.bend, s.pinned);
			}
			keepOffBody(s.slack);
		}
		fadePin(s.pinned);
		ride(s.gap);
	}

	// Moves each pair of particles towards their rest distance, by the given share of the way.
	private void hold(int[] from, int[] to, float[] length, float strength, float pinned)
	{
		for (int e = 0; e < length.length; e++)
		{
			int a = from[e];
			int b = to[e];
			// Riders are placed on the cloth afterwards, so they don't pull on it here.
			boolean fixedA = fixed(a, pinned) || rider[a];
			boolean fixedB = fixed(b, pinned) || rider[b];
			if (fixedA && fixedB)
			{
				continue;
			}
			float dx = px[b] - px[a];
			float dy = py[b] - py[a];
			float dh = ph[b] - ph[a];
			float d = (float) Math.sqrt(dx * dx + dy * dy + dh * dh);
			if (d < 1e-3f)
			{
				continue;
			}
			float off = (d - length[e]) / d * strength;
			float wa = fixedA ? 0 : fixedB ? 1 : 0.5f;
			float wb = fixedB ? 0 : fixedA ? 1 : 0.5f;
			px[a] += dx * off * wa;
			py[a] += dy * off * wa;
			ph[a] += dh * off * wa;
			px[b] -= dx * off * wb;
			py[b] -= dy * off * wb;
			ph[b] -= dh * off * wb;
		}
	}

	// Stops particles going further into the body than the real cape's own pose.
	private void keepOffBody(float slack)
	{
		for (int p = 0; p < n; p++)
		{
			float dx = px[p] - frame.x;
			float dy = py[p] - frame.y;
			float z = dx * frame.sin + dy * frame.cos;
			float limit = poseZ[p] - side * slack;
			if (side * (z - limit) < 0)
			{
				float x = dx * frame.cos - dy * frame.sin;
				float nx = frame.x + x * frame.cos + limit * frame.sin;
				float ny = frame.y + limit * frame.cos - x * frame.sin;
				// Moved with its last position too, so being pushed out adds no speed.
				qx[p] += nx - px[p];
				qy[p] += ny - py[p];
				px[p] = nx;
				py[p] = ny;
			}
		}
	}

	/**
	 * Writes the cloth into the drawn model's vertices, in model space around the eased position,
	 * with the player's facing now. Pinned particles take the real cape's pose this frame directly.
	 */
	void write(float[] mx, float[] my, float[] mz, Frame now, Settings s, boolean refresh, float[] x, float[] y, float[] z)
	{
		if (refresh || !held)
		{
			// A new cloth frame: take the cloth's shape around the player now, in the world's directions, so it
			// moves with the player between cloth frames but doesn't turn with them.
			for (int p = 0; p < n; p++)
			{
				heldX[p] = px[p] - easedX;
				heldZ[p] = py[p] - easedY;
				heldY[p] = ph[p] - now.h;
			}
			held = true;
		}
		for (int i = 0; i < drawnToParticle.length; i++)
		{
			int p = drawnToParticle[i];
			if (p < 0)
			{
				continue;
			}
			if (!started || fixed(p, s.pinned))
			{
				// Pinned: on the body, its animation's jumps softened on the body itself.
				int v = vertex[p];
				boolean soft = started && s.pinFollow > 0;
				x[i] = soft ? pinX[p] : mx[v];
				y[i] = soft ? pinY[p] : my[v];
				z[i] = soft ? pinZ[p] : mz[v];
				continue;
			}
			// Into the player's frame with their facing now.
			x[i] = heldX[p] * now.cos - heldZ[p] * now.sin;
			z[i] = heldX[p] * now.sin + heldZ[p] * now.cos;
			y[i] = heldY[p];
		}
	}

	// Moves the whole cloth, its motion and the pose it last saw, by the same amount on the scene.
	private void shift(float dx, float dy)
	{
		if (dx == 0 && dy == 0)
		{
			return;
		}
		for (int p = 0; p < n; p++)
		{
			px[p] += dx;
			qx[p] += dx;
			toX[p] += dx;
			py[p] += dy;
			qy[p] += dy;
			toY[p] += dy;
		}
		easedX += dx;
		easedY += dy;
		frame.x += dx;
		frame.y += dy;
	}

	private static float wrap(float angle)
	{
		return angle - (float) (2 * Math.PI * Math.round(angle / (2 * Math.PI)));
	}

	// Turns the whole cloth, and its motion, about the eased centre as the player turns.
	private void carryRound(float turn)
	{
		float c0 = frame.cos;
		float s0 = frame.sin;
		float c1 = (float) Math.cos(frame.angle + turn);
		float s1 = (float) Math.sin(frame.angle + turn);
		for (int p = 0; p < n; p++)
		{
			float[] pos = turned(px[p] - frame.x, py[p] - frame.y, c0, s0, c1, s1);
			px[p] = frame.x + pos[0];
			py[p] = frame.y + pos[1];
			pos = turned(qx[p] - frame.x, qy[p] - frame.y, c0, s0, c1, s1);
			qx[p] = frame.x + pos[0];
			qy[p] = frame.y + pos[1];
		}
	}

	// A point around the player, kept in place in the model while the facing changes from 0 to 1.
	private static float[] turned(float dx, float dy, float c0, float s0, float c1, float s1)
	{
		float x = dx * c0 - dy * s0;
		float z = dx * s0 + dy * c0;
		return new float[]{x * c1 + z * s1, z * c1 - x * s1};
	}

	private void copyFrame(Frame now)
	{
		frame.x = now.x;
		frame.y = now.y;
		frame.h = now.h;
		frame.angle = now.angle;
		frame.emoteTurn = now.emoteTurn;
		frame.cos = now.cos;
		frame.sin = now.sin;
		frame.plane = now.plane;
	}
}
