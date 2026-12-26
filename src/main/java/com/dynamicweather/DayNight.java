package com.dynamicweather;

import lombok.RequiredArgsConstructor;
import net.runelite.api.Client;

// The models for something drawn in one colour by day and another at night.
@RequiredArgsConstructor
class DayNight
{
	private final Client client;
	private Batches day;
	private Batches night;

	// Readies the models in the given corner colours, replacing any in others.
	void build(short[] day, short[] night)
	{
		this.day = build(this.day, day);
		this.night = build(this.night, night);
	}

	private Batches build(Batches old, short[] colours)
	{
		if (old != null && old.isFor(colours))
		{
			return old;
		}
		if (old != null)
		{
			old.clear();
		}
		return new Batches(client, colours);
	}

	Batches of(boolean night)
	{
		return night ? this.night : day;
	}

	void begin(View view)
	{
		day.begin(view);
		night.begin(view);
	}

	void end()
	{
		day.end();
		night.end();
	}

	// Takes the objects out of the scene, keeping the models.
	void clear()
	{
		if (day != null)
		{
			day.clear();
			night.clear();
		}
	}

	void discard()
	{
		clear();
		day = null;
		night = null;
	}

	int objects()
	{
		return day == null ? 0 : day.objects() + night.objects();
	}

	int faces()
	{
		return day == null ? 0 : day.faces() + night.faces();
	}
}
