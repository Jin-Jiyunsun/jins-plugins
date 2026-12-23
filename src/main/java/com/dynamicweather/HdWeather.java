package com.dynamicweather;

import java.awt.Color;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Model;
import net.runelite.api.events.GameTick;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.PluginMessage;
import net.runelite.client.plugins.PluginManager;

// Asks 117 HD for fog, dimmed light and unlit drops through its plugin API. Without 117 HD nothing answers, and nothing happens.
@Slf4j
@Singleton
class HdWeather
{
	private static final String API = "117hd:v1.0";
	private static final String SENDER = API + ":dynamic-weather";
	private static final String FROM_HD = API + ":117hd:";
	private static final String HD_NAME = "117 HD";

	@Inject
	private EventBus eventBus;

	@Inject
	private ClientThread clientThread;

	@Inject
	private PluginManager pluginManager;

	// Whether 117 HD was running at the last tick.
	private boolean active;

	// What 117 HD was last asked for; -1 means nothing.
	private int fogDepth = -1;
	private Color fogColour;
	private int groundFog;
	private int sunlight = -1;
	private int ambientLight;
	// Kept to send again if 117 HD restarts. Held weakly, so the ones the plugin has let go of are forgotten.
	private final List<WeakReference<Model>> unlitModels = new ArrayList<>();

	void start()
	{
		forget();
		eventBus.register(this);
	}

	void stop()
	{
		eventBus.unregister(this);
		post("command:reset", Map.of());
		forget();
	}

	// The set and clear methods are called each tick, and only send when something changed. Changes fade over fadeSeconds.
	void setFog(int depth, Color colour, int groundFog, float fadeSeconds)
	{
		if (depth <= 0)
		{
			clearFog(fadeSeconds);
			return;
		}
		if (depth == fogDepth && colour.equals(fogColour) && groundFog == this.groundFog)
		{
			return;
		}
		fogDepth = depth;
		fogColour = colour;
		this.groundFog = groundFog;
		post("command:setFog", Map.of("depth", depth, "color", colour, "groundFog", groundFog / 100f, "fade", fadeSeconds));
	}

	void clearFog(float fadeSeconds)
	{
		if (fogDepth == -1)
		{
			return;
		}
		fogDepth = -1;
		post("command:setFog", Map.of("depth", -1, "fade", fadeSeconds));
	}

	// Sunlight and ambient light in percent of their usual strength.
	void setLight(int sunlight, int ambientLight, float fadeSeconds)
	{
		if (sunlight == this.sunlight && ambientLight == this.ambientLight)
		{
			return;
		}
		this.sunlight = sunlight;
		this.ambientLight = ambientLight;
		post("command:setLight", Map.of("directional", sunlight / 100f, "ambient", ambientLight / 100f, "fade", fadeSeconds));
	}

	void clearLight(float fadeSeconds)
	{
		if (sunlight == -1)
		{
			return;
		}
		sunlight = -1;
		post("command:setLight", Map.of("fade", fadeSeconds));
	}

	// Draws the models in exactly their own colour, without 117 HD's lighting or shadows.
	void setUnlit(Model[] models)
	{
		unlitModels.removeIf(model -> model.get() == null);
		for (Model model : models)
		{
			unlitModels.add(new WeakReference<>(model));
		}
		sendUnlit(models);
	}

	private void sendUnlit(Model[] models)
	{
		post("command:setUnlit", Map.of("models", models, "unlit", true));
	}

	// Whether 117 HD was running at the last tick.
	boolean isActive()
	{
		return active;
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		// Looked for each time, as the Plugin Hub can load it, update it or take it away at any point.
		active = pluginManager.getPlugins().stream()
			.anyMatch(p -> HD_NAME.equals(p.getName()) && pluginManager.isPluginActive(p));
	}

	@Subscribe
	public void onPluginMessage(PluginMessage message)
	{
		if (!message.getNamespace().startsWith(FROM_HD))
		{
			return;
		}
		if (message.getName().equals("event:startup"))
		{
			// 117 HD (re)started without our requests; fog and light are sent again on the next tick.
			clientThread.invoke(() ->
			{
				forget();
				Model[] models = unlitModels.stream().map(WeakReference::get).filter(Objects::nonNull).toArray(Model[]::new);
				if (models.length > 0)
				{
					sendUnlit(models);
				}
			});
		}
		else if (message.getName().startsWith("error:") && message.getNamespace().equals(FROM_HD + "dynamic-weather"))
		{
			log.debug("117 HD refused a request: {}", message.getData().get("message"));
		}
	}

	private void forget()
	{
		fogDepth = -1;
		sunlight = -1;
	}

	private void post(String name, Map<String, Object> data)
	{
		eventBus.post(new PluginMessage(SENDER, name, data));
	}
}
