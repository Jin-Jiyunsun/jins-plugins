package com.immersiveweather;

import java.awt.Dimension;
import java.awt.Graphics2D;
import javax.inject.Inject;
import net.runelite.client.ui.overlay.OverlayPanel;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.components.LineComponent;
import net.runelite.client.ui.overlay.components.TitleComponent;

// Debug panel: rain drops now, the count the shower wants, splashes, and where the cycle is.
class RainOverlay extends OverlayPanel
{
	ImmersiveWeatherPlugin weather;

	@Inject
	RainOverlay()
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
		line("Rain drops", weather.dropCount() + " / " + weather.targetDrops());
		line("Peak", String.valueOf(weather.peakDrops()));
		line("Shower", Math.round(weather.showerStrength() * 100) + "%");
		line("Angle", weather.currentAngle() + "°");
		line("Cycle", weather.holdPeak ? "Held at peak" : String.format("%.1f s", weather.cycleMillis() / 1000f));
		line("Splashes", String.valueOf(weather.splashCount()));
		return super.render(graphics);
	}

	private void line(String left, String right)
	{
		panelComponent.getChildren().add(LineComponent.builder().left(left).right(right).build());
	}
}
