package com.makeoverapprentice;

import javax.inject.Inject;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.ClientTick;
import net.runelite.client.callback.RenderCallbackManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayManager;

/** Dev only, never shipped: built with the dev client from src/debug. */
@PluginDescriptor(
	name = "Makeover Apprentice debug",
	description = "Shows the camera angle, and logs what's on the player's model and what was being drawn when drawing fails",
	developerPlugin = true
)
public class MakeoverApprenticeDebugPlugin extends Plugin
{
	@Inject
	private OverlayManager overlayManager;

	@Inject
	private CameraOverlay cameraOverlay;

	@Inject
	private RenderCallbackManager renderCallbackManager;

	@Inject
	private DrawErrors drawErrors;

	@Inject
	private ModelLog modelLog;

	private final Overlay duringScene = new AfterScene(() -> modelLog.duringScene(), Overlay.PRIORITY_LOW);

	@Override
	protected void startUp()
	{
		overlayManager.add(cameraOverlay);
		overlayManager.add(duringScene);
		renderCallbackManager.register(drawErrors);
		drawErrors.listen();
	}

	@Override
	protected void shutDown()
	{
		overlayManager.remove(cameraOverlay);
		overlayManager.remove(duringScene);
		renderCallbackManager.unregister(drawErrors);
		drawErrors.stopListening();
	}

	@Subscribe
	public void onClientTick(ClientTick event)
	{
		modelLog.betweenFrames();
	}

	@Subscribe
	public void onChatMessage(ChatMessage event)
	{
		if (event.getMessage().contains("player model has been updated"))
		{
			modelLog.uploaded();
		}
	}
}
