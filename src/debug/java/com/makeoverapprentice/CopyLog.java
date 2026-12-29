package com.makeoverapprentice;

import javax.inject.Inject;
import net.runelite.api.Actor;
import net.runelite.api.Client;
import net.runelite.api.GameObject;
import net.runelite.api.Model;
import net.runelite.api.Renderable;
import net.runelite.api.Scene;
import net.runelite.api.TileObject;
import net.runelite.client.callback.RenderCallback;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Logs each time a copy of the player by another plugin is or isn't in the scene, and whether it has the player's faces. */
class CopyLog implements RenderCallback
{
	private static final Logger log = LoggerFactory.getLogger(CopyLog.class);

	private final Client client;
	private Renderable copy;
	private String now = "none";
	private String last = "";

	@Inject
	CopyLog(Client client)
	{
		this.client = client;
	}

	@Override
	public boolean addEntity(Renderable renderable, boolean ui)
	{
		if (!ui && copy == null && !(renderable instanceof Actor) && !(renderable instanceof Model) && client.getLocalPlayer() != null)
		{
			Model model = renderable.getModel();
			int faces = model == null ? 0 : model.getFaceCount();
			int[][] corners = faces == 0 ? null : Meshes.copy(Meshes.corners(model));
			Model player = faces == 0 ? null : client.getLocalPlayer().getModel();
			if (player != null && faces >= player.getFaceCount())
			{
				copy = renderable;
				now = "added, " + faces + " faces, player " + player.getFaceCount() + ", first different face " + different(corners, player);
			}
		}
		return true;
	}

	@Override
	public boolean drawObject(Scene scene, TileObject object)
	{
		if (copy != null && object instanceof GameObject && ((GameObject) object).getRenderable() == copy && !now.endsWith("drawn"))
		{
			now += ", drawn";
		}
		return true;
	}

	private static int different(int[][] corners, Model player)
	{
		int[][] own = Meshes.corners(player);
		for (int face = 0; face < player.getFaceCount(); face++)
		{
			for (int i = 0; i < own.length; i++)
			{
				if (corners[i][face] != own[i][face])
				{
					return face;
				}
			}
		}
		return -1;
	}

	/** Runs once the scene is drawn. */
	void endScene()
	{
		if (!now.equals(last))
		{
			last = now;
			log.debug("[Makeover Apprentice debug] copy of the player: {}", now);
		}
		now = "none";
		copy = null;
	}
}
