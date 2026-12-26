package com.dynamicweather;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.util.List;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.client.ui.overlay.OverlayPanel;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.components.LineComponent;
import net.runelite.client.ui.overlay.components.TitleComponent;
import org.apache.commons.text.WordUtils;

// Debug panel: the weather now, what it turns into and when, and how much is being drawn.
class WeatherOverlay extends OverlayPanel
{
	// Of one spell; a stormy day has dozens.
	private static final int MOST_CHANGES = 6;
	private static final Color TITLE = new Color(0xFFB83F);
	private static final Color NOW = new Color(0x7FD6FF);
	private static final Color PEAK = new Color(0xFF9F7F);

	@Inject
	private Client client;

	DynamicWeatherPlugin weather;
	// The main plugin's time each frame, in nanoseconds.
	private double took;

	@Inject
	WeatherOverlay()
	{
		setPosition(OverlayPosition.TOP_LEFT);
		panelComponent.setPreferredSize(new Dimension(220, 0));
	}

	// Averaged over about a second.
	void frameTook(long nanos)
	{
		took += (nanos - took) / 60;
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		if (weather == null)
		{
			return null;
		}
		title("Dynamic Weather");
		List<Sky> skies = weather.skies();
		Place place = weather.place();
		if (skies.isEmpty() || place == null)
		{
			line("No weather here", "");
		}
		else if (skies.stream().anyMatch(sky -> sky.place == null && !sky.leaving))
		{
			line("Always", skies.stream().filter(sky -> sky.place == null).findFirst().get().type().toString());
		}
		else
		{
			showClock(place, skies);
		}

		line("Wind now", String.format("%+.0f%%", weather.gustNow() * 100));
		title("Drawn");
		// Drawn this frame, then how many are moving, including those faded out or off screen.
		line("Rain drops", weather.rain.drawn + " / " + skies.stream().mapToInt(sky -> sky.rain.count()).sum());
		line("Splashes", String.valueOf(weather.rain.landedCount()));
		line("Snowflakes", weather.snow.drawn + " / " + skies.stream().mapToInt(sky -> sky.snow.count()).sum());
		line("Resting flakes", String.valueOf(weather.snow.landedCount()));
		line("Ash", weather.ash.drawn + " / " + skies.stream().mapToInt(sky -> sky.ash.count()).sum());
		line("Resting ash", String.valueOf(weather.ash.landedCount()));
		line("Embers", weather.embers.drawn + " / " + weather.embers.count());
		line("Sand", weather.sand.drawn + " / " + skies.stream().mapToInt(sky -> sky.sand.count()).sum());
		line("Objects / faces", weather.rain.objects() + weather.snow.objects() + weather.ash.objects() + weather.embers.objects() + weather.sand.objects()
			+ " / " + (weather.rain.faces() + weather.snow.faces() + weather.ash.faces() + weather.embers.faces() + weather.sand.faces()));
		line("Our time / FPS", String.format("%.2f ms / %d", took / 1e6, client.getFPS()));
		return super.render(graphics);
	}

	// What's falling now where the player is, when it turns into what, and what's falling nearby.
	private void showClock(Place place, List<Sky> skies)
	{
		line("You're in", name(place));
		long now = weather.clock.now();
		WeatherClock.Moment moment = weather.moment(place);
		line("Now", moment.progress == 1 ? moment.to.toString() : moment.from + " to " + moment.to, NOW);
		for (Sky sky : skies)
		{
			if (sky.place != place && !sky.leaving)
			{
				line("Nearby, " + name(sky.place), sky.type().toString());
			}
		}

		WeatherClock.Spell spell = WeatherClock.spell(place, now);
		if (spell.steps(place).length == 0)
		{
			if (place.island == Island.WINTERTODT)
			{
				line("Wintertodt round", weather.isWintertodtUp() ? "on" : "off", weather.isWintertodtUp() ? PEAK : Color.WHITE);
			}
			else
			{
				line("Never changes here", "");
			}
			return;
		}
		if (now >= spell.start)
		{
			showChanges("Coming up", place, spell, now);
			spell = WeatherClock.spell(place, spell.end);
		}
		showChanges("Next weather", place, spell, now);
	}

	// What's still to come of a spell, and when, if anything is.
	private void showChanges(String title, Place place, WeatherClock.Spell spell, long now)
	{
		int shown = 0;
		WeatherType peak = spell.peak(place);
		for (WeatherClock.Change change : WeatherClock.changes(place, spell))
		{
			if (change.start > now && shown < MOST_CHANGES)
			{
				if (shown++ == 0)
				{
					title(spell.strength == WeatherClock.STORMY_DAY ? title + " (stormy day)" : title);
				}
				long left = (change.start - now) / 1000;
				line(change.to == WeatherType.CLEAR ? "Clears up" : change.to.toString(), String.format("in %d:%02d", left / 60, left % 60),
					change.to == peak && peak != WeatherType.CLEAR ? PEAK : Color.WHITE);
			}
		}
	}

	// Such as "Fossil Island (snow)", or just "Ungael" for one with its own weather.
	private static String name(Place place)
	{
		String name = (place.island != null ? place.island.name() : place.region.name()).replace('_', ' ').toLowerCase();
		return WordUtils.capitalize(name) + (place.winter ? " (winter)" : place.island == null && place.cold ? " (snow)" : "");
	}

	private void title(String text)
	{
		panelComponent.getChildren().add(TitleComponent.builder().text(text).color(TITLE).build());
	}

	private void line(String left, String right, Color colour)
	{
		panelComponent.getChildren().add(LineComponent.builder().left(left).right(right).rightColor(colour).build());
	}

	private void line(String left, String right)
	{
		panelComponent.getChildren().add(LineComponent.builder().left(left).right(right).build());
	}
}
