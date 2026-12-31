package com.dynamicweather;

import java.awt.Color;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.events.GameTick;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.PluginMessage;
import net.runelite.client.plugins.PluginManager;

// Asks 117 HD for fog and dimmed light through its plugin API. Without 117 HD nothing answers, and nothing happens.
@Slf4j
@Singleton
class HdWeather
{
	private static final String API = "117hd:v1.0";
	private static final String SENDER = API + ":dynamic-weather";
	private static final String FROM_HD = API + ":117hd:";
	private static final String HD_NAME = "117 HD";
	private static final String HD_CONFIG = "hd";

	@Inject
	private EventBus eventBus;

	@Inject
	private ClientThread clientThread;

	@Inject
	private PluginManager pluginManager;

	@Inject
	private ConfigManager configManager;

	// Whether 117 HD was running at the last tick.
	private boolean active;
	// Whether its API answered then.
	private boolean answering;
	// Whether anything is sent; only the debug plugin changes it.
	private boolean sending = true;

	// What 117 HD was last asked for; -1 means nothing.
	private int fogDepth = -1;
	private Color fogColour;
	private Color nightColour;
	private int groundFog;
	private int clouds;
	private int sunlight = -1;
	private int ambientLight;
	// When the last change will have faded in, by the system's timer.
	private long fadeEnd = System.nanoTime();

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

	// Off takes back everything 117 HD was asked for, and on asks again at the next tick.
	void setSending(boolean sending)
	{
		if (sending == this.sending)
		{
			return;
		}
		post("command:reset", Map.of());
		forget();
		this.sending = sending;
	}

	// The set and clear methods are called each tick, and only send when something changed. Changes fade over fadeSeconds,
	// and with 0 even one that's still fading in is there at once.
	// Without a colour, the fog keeps the area's own by day and night. The night colour is what it turns into after dark. Clouds are how much of the sky it covers, in percent, hiding the
	// stars and the moon.
	void setFog(int depth, Color colour, Color nightColour, int groundFog, int clouds, float fadeSeconds)
	{
		if (depth <= 0)
		{
			clearFog(fadeSeconds);
			return;
		}
		if (depth == fogDepth && Objects.equals(colour, fogColour) && Objects.equals(nightColour, this.nightColour) && groundFog == this.groundFog && clouds == this.clouds
			&& !cutsShort(fadeSeconds))
		{
			return;
		}
		fogDepth = depth;
		fogColour = colour;
		this.nightColour = nightColour;
		this.groundFog = groundFog;
		this.clouds = clouds;
		fades(fadeSeconds);
		Map<String, Object> fog = new HashMap<>(Map.of("depth", depth, "groundFog", groundFog / 100f, "skyCover", clouds / 100f, "fade", fadeSeconds));
		if (colour != null)
		{
			fog.put("color", colour);
			fog.put("nightColor", nightColour);
		}
		post("command:setFog", fog);
	}

	void clearFog(float fadeSeconds)
	{
		if (fogDepth == -1)
		{
			if (!cutsShort(fadeSeconds))
			{
				return;
			}
			// Clearing what's cleared already would do nothing.
			post("command:setFog", Map.of("depth", 0, "fade", fadeSeconds));
		}
		fogDepth = -1;
		fades(fadeSeconds);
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
		fades(fadeSeconds);
		post("command:setLight", Map.of("directional", sunlight / 100f, "ambient", ambientLight / 100f, "fade", fadeSeconds));
	}

	void clearLight(float fadeSeconds)
	{
		if (sunlight == -1)
		{
			return;
		}
		sunlight = -1;
		fades(fadeSeconds);
		post("command:setLight", Map.of("fade", fadeSeconds));
	}

	private boolean cutsShort(float fadeSeconds)
	{
		return fadeSeconds == 0 && fadeEnd - System.nanoTime() > 0;
	}

	private void fades(float seconds)
	{
		fadeEnd = System.nanoTime() + (long) (seconds * 1e9f);
	}

	// Whether 117 HD was running at the last tick.
	boolean isActive()
	{
		return active;
	}

	// Whether it dims its light when asked, which takes its API.
	boolean isDimming()
	{
		return active && answering;
	}

	// Whether its sky takes RuneLite's colour. At night, its day-night cycle uses its own instead.
	boolean followsSkybox()
	{
		return "RUNELITE".equals(setting("defaultSkyColor"));
	}

	// Whether it's night in 117 HD, as far as its settings tell.
	boolean isNight()
	{
		return active && HdClock.isNight(setting("daylightCycle"), place(), System.currentTimeMillis());
	}

	// The light of a low sun there.
	HdClock.Glow glow()
	{
		return active ? HdClock.glow(setting("daylightCycle"), place(), System.currentTimeMillis()) : HdClock.Glow.NONE;
	}

	private float[] place()
	{
		return HdClock.place(setting("preciseLatitudeLongitude"), setting("latitudeDegrees"), setting("longitudeDegrees"));
	}

	// Whether its day-night cycle is off, so its sky and water keep the area's own colours.
	boolean isSkyFixed()
	{
		return active && "OFF".equals(setting("daylightCycle"));
	}

	// Whether 117 HD shows its winter theme.
	boolean isWinter()
	{
		return active && HdClock.isWinter(setting("seasonalTheme"), setting("seasonalHemisphere"), LocalDate.now(ZoneOffset.UTC).getMonth());
	}

	private String setting(String key)
	{
		return configManager.getConfiguration(HD_CONFIG, key);
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		// Looked for each time, as the Plugin Hub can load it, update it or take it away at any point.
		active = pluginManager.getPlugins().stream()
			.anyMatch(p -> HD_NAME.equals(p.getName()) && pluginManager.isPluginActive(p));
		// The answer comes before this returns.
		answering = false;
		post("command:ping", Map.of());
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
			clientThread.invoke(this::forget);
		}
		else if (message.getNamespace().equals(FROM_HD + "dynamic-weather") && message.getName().equals("result:ping"))
		{
			answering = true;
		}
		else if (message.getNamespace().equals(FROM_HD + "dynamic-weather") && message.getName().startsWith("error:"))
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
		if (sending)
		{
			eventBus.post(new PluginMessage(SENDER, name, data));
		}
	}
}
