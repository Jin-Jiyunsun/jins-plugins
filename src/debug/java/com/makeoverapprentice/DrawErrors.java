package com.makeoverapprentice;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.IThrowableProxy;
import ch.qos.logback.classic.spi.StackTraceElementProxy;
import ch.qos.logback.core.AppenderBase;
import java.util.Locale;
import javax.inject.Inject;
import net.runelite.api.Actor;
import net.runelite.api.Client;
import net.runelite.api.GameObject;
import net.runelite.api.GraphicsObject;
import net.runelite.api.Model;
import net.runelite.api.NPC;
import net.runelite.api.Player;
import net.runelite.api.Projectile;
import net.runelite.api.Renderable;
import net.runelite.api.Scene;
import net.runelite.api.TileObject;
import net.runelite.client.callback.RenderCallback;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginManager;
import org.slf4j.LoggerFactory;

/**
 * Logs what was being drawn when a graphics plugin fails on an object, and whether it's this plugin's. The error's own
 * stack trace only names the graphics plugin.
 */
class DrawErrors extends AppenderBase<ILoggingEvent> implements RenderCallback
{
	private static final org.slf4j.Logger log = LoggerFactory.getLogger(DrawErrors.class);

	private final Client client;
	private final PluginManager pluginManager;
	// The last object handed to the graphics plugin, and the thread it was on.
	private GameObject last;
	private Thread drawing;

	@Inject
	DrawErrors(Client client, PluginManager pluginManager)
	{
		this.client = client;
		this.pluginManager = pluginManager;
	}

	void listen()
	{
		start();
		root().addAppender(this);
	}

	void stopListening()
	{
		root().detachAppender(this);
		stop();
		last = null;
		drawing = null;
	}

	private static Logger root()
	{
		return (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
	}

	@Override
	public boolean drawObject(Scene scene, TileObject object)
	{
		// Other threads ask about the scenery while it loads.
		if (object instanceof GameObject && client.isClientThread())
		{
			last = (GameObject) object;
			drawing = Thread.currentThread();
		}
		return true;
	}

	/** Runs on the thread that logged the error, so the game is still as it was. */
	@Override
	protected void append(ILoggingEvent event)
	{
		if (last == null || Thread.currentThread() != drawing || !isDrawing(event.getThrowableProxy()))
		{
			return;
		}
		String what;
		try
		{
			what = describe(last);
		}
		catch (Exception | AssertionError ex)
		{
			what = "UNKNOWN, as describing it failed too: " + ex;
		}
		last = null;
		log.error("[Makeover Apprentice debug] The error above came while drawing {}", what);
	}

	/** Whether an error came from drawing a player, an NPC, a plugin's object or the like. */
	private static boolean isDrawing(IThrowableProxy error)
	{
		for (; error != null; error = error.getCause())
		{
			for (StackTraceElementProxy line : error.getStackTraceElementProxyArray())
			{
				if (line.getStackTraceElement().getMethodName().equals("drawTemp"))
				{
					return true;
				}
			}
		}
		return false;
	}

	private String describe(GameObject object)
	{
		Renderable drawn = object.getRenderable();
		Model model = drawn instanceof Model ? (Model) drawn : drawn.getModel();
		return String.format(Locale.ROOT, "%s. At %d, %d, height %d, turned %d. Camera tilt %d, turn %d, at %d, %d, height %d. %s",
			name(drawn, model), object.getX(), object.getY(), object.getZ(), object.getModelOrientation(),
			client.getCameraPitch(), client.getCameraYaw(), client.getCameraX(), client.getCameraY(), client.getCameraZ(), size(model));
	}

	private String name(Renderable drawn, Model model)
	{
		if (model != null && isHead(model))
		{
			return "MAKEOVER APPRENTICE'S HEAD";
		}
		if (drawn == client.getLocalPlayer())
		{
			return "YOUR OWN PLAYER, which Makeover Apprentice hides the head of";
		}
		if (drawn instanceof NPC)
		{
			return "not ours: NPC " + ((Actor) drawn).getName() + " (" + ((NPC) drawn).getId() + ")";
		}
		if (drawn instanceof Player)
		{
			return "not ours: another player";
		}
		if (drawn instanceof Projectile)
		{
			return "not ours: projectile " + ((Projectile) drawn).getId();
		}
		if (drawn instanceof GraphicsObject)
		{
			return "not ours: graphic " + ((GraphicsObject) drawn).getId();
		}
		return "not ours: probably another plugin's object (" + drawn.getClass().getName() + ")";
	}

	private boolean isHead(Model model)
	{
		for (Plugin plugin : pluginManager.getPlugins())
		{
			if (plugin instanceof MakeoverApprenticePlugin)
			{
				return ((MakeoverApprenticePlugin) plugin).isHead(model);
			}
		}
		return false;
	}

	/** The size the model was measured as, and its real one. They differ if it was moved without being measured again. */
	private static String size(Model model)
	{
		if (model == null)
		{
			return "No model.";
		}
		float[] x = model.getVerticesX();
		float[] y = model.getVerticesY();
		float[] z = model.getVerticesZ();
		double out = 0;
		double up = 0;
		double down = 0;
		int broken = 0;
		for (int point = 0; point < model.getVerticesCount(); point++)
		{
			if (!Float.isFinite(x[point]) || !Float.isFinite(y[point]) || !Float.isFinite(z[point]))
			{
				broken++;
				continue;
			}
			out = Math.max(out, Math.hypot(x[point], z[point]));
			up = Math.max(up, -y[point]);
			down = Math.max(down, y[point]);
		}
		double radius = Math.hypot(out, up);
		return String.format(Locale.ROOT, "%d faces, %d points (%d broken). Measured radius %d, diameter %d; really %.1f and %.1f.",
			model.getFaceCount(), model.getVerticesCount(), broken, model.getRadius(), model.getDiameter(),
			radius, radius + Math.hypot(out, down));
	}
}
