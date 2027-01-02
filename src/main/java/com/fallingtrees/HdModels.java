package com.fallingtrees;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import javax.annotation.Nullable;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Model;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.PluginMessage;

/**
 * Asks 117 HD, through its plugin API, to draw our models with a tree's own materials. A 117 HD without the API never
 * answers, and ignores the rest. Registered on the event bus while the plugin runs.
 */
@Slf4j
@Singleton
class HdModels
{
	private static final String NAMESPACE = "117hd:v1";
	private static final String SELF = "fallingtrees";
	private static final String HD = "117hd";

	@Inject
	private EventBus eventBus;

	// One message for every setObjectId, its data filled in for each: 117 HD is done with it before post returns.
	private final Map<String, Object> data = new HashMap<>();
	private final PluginMessage setObjectId = new PluginMessage(NAMESPACE, "command:setObjectId",
		Map.of("sender", SELF, "target", HD, "data", data));
	// The latest ping, and whether it was answered: the answer comes before post returns.
	private int ping;
	private boolean answered;

	/**
	 * Whether 117 HD with the plugin API is running. On the client thread.
	 */
	boolean available()
	{
		answered = false;
		ping++;
		eventBus.post(new PluginMessage(NAMESPACE, "command:ping", Map.of("sender", SELF, "target", HD, "id", ping)));
		return answered;
	}

	/**
	 * Draws a model as an object. The upright pose, with the same corners and faces, keeps the bark still on a tipped
	 * one; it's only held weakly, so keep it for as long as the model is shown. On the client thread.
	 */
	void drawAs(Model model, int objectId, @Nullable Model upright)
	{
		setObjectId(new Model[]{model}, objectId, upright);
	}

	/**
	 * Makes 117 HD forget models that are no longer shown. On the client thread.
	 */
	void forget(Collection<Model> models)
	{
		if (!models.isEmpty())
		{
			setObjectId(models.toArray(new Model[0]), -1, null);
		}
	}

	private void setObjectId(Model[] models, int objectId, @Nullable Model upright)
	{
		data.put("models", models);
		data.put("objectId", objectId);
		if (upright != null)
		{
			data.put("uvModel", upright);
		}
		try
		{
			eventBus.post(setObjectId);
		}
		finally
		{
			// Emptied so it doesn't keep old models.
			data.clear();
		}
	}

	@Subscribe
	public void onPluginMessage(PluginMessage message)
	{
		if (!NAMESPACE.equals(message.getNamespace()))
		{
			return;
		}
		Map<String, Object> envelope = message.getData();
		if (!HD.equals(envelope.get("sender")) || !SELF.equals(envelope.get("target")))
		{
			return;
		}
		if (message.getName().equals("result:ping"))
		{
			answered |= Integer.valueOf(ping).equals(envelope.get("id"));
		}
		else if (message.getName().startsWith("error:"))
		{
			log.debug("117 HD {}: {}", message.getName(), envelope.get("data"));
		}
	}
}
