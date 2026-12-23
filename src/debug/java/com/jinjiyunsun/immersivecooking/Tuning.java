package com.jinjiyunsun.immersivecooking;

import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.FileTime;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import javax.inject.Inject;
import net.runelite.client.callback.ClientThread;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// Reads food poses from a file in the project folder and applies them while the client runs. The file explains
// its own names; anything left out keeps its shipped value.
class Tuning
{
	private static final Logger log = LoggerFactory.getLogger(Tuning.class);
	private static final Path FILE = Paths.get("tuning.local.properties");

	@Inject
	private ScheduledExecutorService executor;

	@Inject
	private ClientThread clientThread;

	private ScheduledFuture<?> watcher;
	private FileTime read;

	void start(ImmersiveCookingPlugin cooking)
	{
		read = null;
		watcher = executor.scheduleWithFixedDelay(() -> check(cooking), 0, 500, TimeUnit.MILLISECONDS);
	}

	void stop()
	{
		if (watcher != null)
		{
			watcher.cancel(false);
			watcher = null;
		}
	}

	private void check(ImmersiveCookingPlugin cooking)
	{
		try
		{
			FileTime changed = Files.exists(FILE) ? Files.getLastModifiedTime(FILE) : FileTime.fromMillis(0);
			if (changed.equals(read))
			{
				return;
			}
			Properties properties = new Properties();
			if (Files.exists(FILE))
			{
				try (Reader reader = Files.newBufferedReader(FILE))
				{
					properties.load(reader);
				}
			}
			read = changed;
			Set<String> unused = new TreeSet<>();
			Map<Integer, FoodPose> poses = poses(properties, unused);
			log.debug("Tuning file read: {} values, not understood: {}", properties.size(), unused);
			clientThread.invoke(() ->
			{
				// Stopped in the meantime.
				if (watcher != null)
				{
					cooking.poses = poses;
					cooking.refreshFood();
				}
			});
		}
		catch (Exception e)
		{
			log.warn("Could not read the tuning file", e);
		}
	}

	// "shark.turn" sets every stage of the shark, except a cooked or burnt item it shares with other foods;
	// "shark.burnt.turn" sets just that stage, shared or not. Names it can't use are added to unused.
	static Map<Integer, FoodPose> poses(Properties properties, Set<String> unused)
	{
		Map<Integer, FoodPose> poses = new HashMap<>(FoodPose.POSES);
		unused.addAll(properties.stringPropertyNames());
		for (ImmersiveCookingDebugConfig.Food food : ImmersiveCookingDebugConfig.Food.values())
		{
			if (food == ImmersiveCookingDebugConfig.Food.OFF)
			{
				continue;
			}
			String name = food.name().toLowerCase();
			tune(poses, properties, unused, name, "raw", food.rawItemId, true);
			for (Map<Integer, Integer> results : List.of(ImmersiveCookingPlugin.COOKED_BY_RAW, ImmersiveCookingPlugin.BURNT_BY_RAW))
			{
				Integer itemId = results.get(food.rawItemId);
				if (itemId != null)
				{
					tune(poses, properties, unused, name, results == ImmersiveCookingPlugin.COOKED_BY_RAW ? "cooked" : "burnt",
						itemId, Collections.frequency(results.values(), itemId) == 1);
				}
			}
		}
		return poses;
	}

	private static void tune(Map<Integer, FoodPose> poses, Properties properties, Set<String> unused, String food,
		String stage, int itemId, boolean own)
	{
		FoodPose was = poses.getOrDefault(itemId, FoodPose.PLAIN);
		String[] names = {"turn", "tilt", "roll", "east", "north", "up", "size"};
		float[] values = {was.turn, was.tilt, was.roll, was.east, was.north, was.up, was.sizePercent};
		boolean changed = false;
		for (int i = 0; i < names.length; i++)
		{
			for (String key : new String[]{own ? food + "." + names[i] : null, food + "." + stage + "." + names[i]})
			{
				String text = key != null ? properties.getProperty(key) : null;
				if (text == null)
				{
					continue;
				}
				try
				{
					values[i] = Float.parseFloat(text.trim());
					changed = true;
					unused.remove(key);
				}
				catch (NumberFormatException e)
				{
					unused.add(key);
				}
			}
		}
		if (changed)
		{
			poses.put(itemId, new FoodPose(values[0], values[1], values[2], values[3], values[4], values[5], values[6]));
		}
	}
}
