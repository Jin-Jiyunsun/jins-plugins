package com.dynamicweather;

import java.awt.Color;
import javax.inject.Inject;
import net.runelite.api.Client;

// Ragged grey flakes that sink slower than snow and stay a little longer where they land.
class Ash extends Snow
{
	static final Color COLOUR = new Color(0x4A4744);
	static final int START_HEIGHT = 1500;
	static final float RADIUS = 72;
	// How far the flakes reach out from their middle, in local units.
	private static final float[] SIZES = {4, 5.2f, 7};
	static final int REST_MILLIS = 2500;

	// With 117 HD, as for snow.
	static final float HD_BRIGHTNESS = 0.75f;
	static final int HD_TINT = 0;
	static final float HD_SUN_BRIGHTNESS = 0.6f;
	static final int HD_SUN_TINT = 0;
	static final float HD_NIGHT_BRIGHTNESS = 0.8f;
	static final int HD_NIGHT_TINT = -2;
	static final int HD_WARMTH = 2;

	@Inject
	Ash(Client client)
	{
		super(client, START_HEIGHT);
		colour = COLOUR;
		radius = RADIUS;
		restMillis = REST_MILLIS;
		hdBrightness = HD_BRIGHTNESS;
		hdTint = HD_TINT;
		hdSunBrightness = HD_SUN_BRIGHTNESS;
		hdSunTint = HD_SUN_TINT;
		hdNightBrightness = HD_NIGHT_BRIGHTNESS;
		hdNightTint = HD_NIGHT_TINT;
		hdWarmth = HD_WARMTH;
		sizes = SIZES;
		shapes = AshShapes.SHAPES;
		middleShapes = AshShapes.MIDDLE;
		farShape = AshShapes.FAR;
	}

	@Override
	int randomShape()
	{
		return AshShapes.random();
	}
}
