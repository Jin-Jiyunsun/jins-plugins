package com.dynamicweather;

import java.time.Month;

// Works out the time of day and the season in 117 HD from its settings, as it doesn't tell.
class HdClock
{
	// Its default cycle runs over New York, a day each hour.
	private static final float[] DEFAULT_PLACE = {40.7f, -74};
	private static final int DEFAULT_SPEED = 24;
	private static final double DAY_MILLIS = 86_400_000;
	private static final double YEAR_DAYS = 365.25;
	// The sun gives so little light under this many degrees that it counts as night.
	private static final int LOW_SUN = 10;

	// Its cycle mode, and the place its real-time cycle runs over, as degrees north and east. Its custom cycle keeps a
	// clock of its own, so that always counts as day.
	static boolean isNight(String mode, float[] place, long millis)
	{
		switch (mode == null ? "" : mode)
		{
			case "NIGHT":
			case "DUSK":
			case "DAWN":
			case "SUNRISE":
			case "SUNSET":
				return true;
			case "DEFAULT":
				return sunHeight(DEFAULT_PLACE, millis * DEFAULT_SPEED) < LOW_SUN;
			case "REAL_TIME":
				return sunHeight(place, millis) < LOW_SUN;
			default:
				return false;
		}
	}

	// The light of the sky while the sun is near the horizon.
	enum Glow
	{
		NONE, TWILIGHT, RED, ORANGE
	}

	static Glow glow(String mode, float[] place, long millis)
	{
		switch (mode == null ? "" : mode)
		{
			case "DAWN":
			case "DUSK":
				return Glow.TWILIGHT;
			case "SUNRISE":
				return Glow.ORANGE;
			case "SUNSET":
				return Glow.RED;
			case "DEFAULT":
				return glow(sunHeight(DEFAULT_PLACE, millis * DEFAULT_SPEED));
			case "REAL_TIME":
				return glow(sunHeight(place, millis));
			default:
				return Glow.NONE;
		}
	}

	private static Glow glow(double height)
	{
		if (height < -4 || height >= LOW_SUN)
		{
			return Glow.NONE;
		}
		return height < -1 ? Glow.TWILIGHT : height < 6 ? Glow.RED : Glow.ORANGE;
	}

	// Its theme and hemisphere settings, and the month in UTC, which its automatic theme goes by.
	static boolean isWinter(String theme, String hemisphere, Month month)
	{
		if (!"AUTOMATIC".equals(theme))
		{
			return "WINTER".equals(theme);
		}
		return "SOUTHERN".equals(hemisphere)
			? month == Month.JUNE || month == Month.JULY || month == Month.AUGUST
			: month == Month.DECEMBER || month == Month.JANUARY || month == Month.FEBRUARY;
	}

	// Degrees above the horizon, to within a few.
	static double sunHeight(float[] place, long millis)
	{
		double days = millis / DAY_MILLIS;
		double tilt = Math.toRadians(-23.44) * Math.cos(2 * Math.PI * (days + 10) / YEAR_DAYS);
		double turn = 2 * Math.PI * (days % 1 - 0.5) + Math.toRadians(place[1]);
		double north = Math.toRadians(place[0]);
		return Math.toDegrees(Math.asin(Math.sin(north) * Math.sin(tilt) + Math.cos(north) * Math.cos(tilt) * Math.cos(turn)));
	}

	// Its exact coordinates, such as "57.5,-2.9", if it has any, or else the whole degrees.
	static float[] place(String exact, String north, String east)
	{
		try
		{
			String[] parts = exact == null ? new String[0] : exact.split(",");
			return parts.length == 2
				? new float[]{Float.parseFloat(parts[0].trim()), Float.parseFloat(parts[1].trim())}
				: new float[]{Float.parseFloat(north), Float.parseFloat(east)};
		}
		catch (NumberFormatException | NullPointerException e)
		{
			return DEFAULT_PLACE;
		}
	}
}
