package com.immersiveweather;

import java.awt.Dimension;
import java.awt.Graphics2D;
import javax.inject.Inject;
import net.runelite.client.ui.overlay.OverlayPanel;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.components.LineComponent;
import net.runelite.client.ui.overlay.components.TitleComponent;

// Debug panel: how much is falling and how much the shower wants, what's on the ground, and where the cycle is.
class WeatherOverlay extends OverlayPanel
{
	ImmersiveWeatherPlugin weather;

	@Inject
	WeatherOverlay()
	{
		setPosition(OverlayPosition.TOP_LEFT);
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		if (weather == null)
		{
			return null;
		}
		panelComponent.getChildren().add(TitleComponent.builder().text("Immersive Weather").build());
		line("Rain drops", weather.rain.count() + " / " + weather.rain.target());
		line("Snowflakes", weather.snow.count() + " / " + weather.snow.target());
		line("Shower", Math.round(weather.showerStrength() * 100) + "%");
		line("Angle", Math.round(weather.currentAngle()) + "°");
		line("Cycle", weather.holdPeak ? "Held at peak" : String.format("%.1f s", weather.cycleMillis() / 1000f));
		line("Splashes", String.valueOf(weather.rain.landedCount()));
		line("Resting flakes", String.valueOf(weather.snow.landedCount()));
		line("Objects", String.valueOf(weather.rain.objects() + weather.snow.objects()));
		line("Faces", String.valueOf(weather.rain.faces() + weather.snow.faces()));
		return super.render(graphics);
	}

	private void line(String left, String right)
	{
		panelComponent.getChildren().add(LineComponent.builder().left(left).right(right).build());
	}
}
