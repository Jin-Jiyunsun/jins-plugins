package com.dynamicweather;

// The weather over one place, or everywhere when the player picked the type.
// Several can be near the player at once, and each drop belongs to one of them.
class Sky
{
	// Null when it's everywhere.
	final Place place;
	final Falling.Layer rain = new Falling.Layer(this);
	final Falling.Layer snow = new Falling.Layer(this);
	final Sand.Layer sand = new Sand.Layer(this);
	// Clearing up, to be forgotten once its last drop has landed or blown past.
	boolean leaving;

	// The type it's changing to or settled on, and the looks it's changing between.
	private WeatherType type = WeatherType.CLEAR;
	private WeatherSettings from;
	private WeatherSettings to;
	private long start;
	private float seconds;

	Sky(Place place, WeatherSettings weather)
	{
		this.place = place;
		from = to = weather;
	}

	// Whether it has the say at a place.
	boolean covers(Place other)
	{
		return place == null || place == other;
	}

	// Starts changing to another type or look, from how it is now.
	void change(WeatherType type, WeatherSettings look, float seconds)
	{
		WeatherSettings now = now();
		this.type = type;
		this.seconds = Math.max(seconds, left());
		to = look.calmBeside(now);
		from = now.calmBeside(look);
		start = System.nanoTime();
	}

	// Seconds until it has finished changing.
	float left()
	{
		return Math.max(0, seconds - (System.nanoTime() - start) / 1e9f);
	}

	// How it looks at this moment.
	WeatherSettings now()
	{
		float left = left();
		return left > 0 ? WeatherSettings.mix(from, to, 1 - left / seconds) : to;
	}

	WeatherSettings goal()
	{
		return to;
	}

	WeatherType type()
	{
		return type;
	}

	// Nothing in it now, nor on its way.
	boolean isClear()
	{
		return rain.isEmpty() && snow.isEmpty() && sand.isEmpty() && to.isClear() && (from.isClear() || left() == 0);
	}

	boolean isGone()
	{
		return leaving && left() == 0 && isClear();
	}
}
