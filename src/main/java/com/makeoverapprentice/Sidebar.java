package com.makeoverapprentice;

import java.awt.image.BufferedImage;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import javax.inject.Inject;
import javax.inject.Provider;
import javax.swing.SwingUtilities;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Player;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.util.ImageUtil;

/** The button in the sidebar, and keeping the picture in its panel up to date. */
class Sidebar
{
	private static final String ICON = "sidebar.png";
	private static final int PRIORITY = 8;

	private final Client client;
	private final ClientToolbar toolbar;
	private final MakeoverApprenticeConfig config;
	private final HeadPreview preview;
	private final Provider<MakeoverPanel> panels;

	// Null while there's no button.
	private volatile MakeoverPanel panel;
	private NavigationButton button;
	private boolean running;

	// The look in the last frame and the one in the picture, and whether the panel has been told what to show.
	private Look last;
	private Look shown;
	private int shownTurn;
	private float shownCloser;
	private boolean shownInGame;
	private int shownOpening;
	private boolean told;
	private final AtomicBoolean updating = new AtomicBoolean();
	// The panel that was told the player is logged in, and their body type.
	private MakeoverPanel loggedIn;
	private boolean bodyB;

	@Inject
	Sidebar(Client client, ClientToolbar toolbar, MakeoverApprenticeConfig config, HeadPreview preview, Provider<MakeoverPanel> panels)
	{
		this.client = client;
		this.toolbar = toolbar;
		this.config = config;
		this.preview = preview;
		this.panels = panels;
	}

	void start()
	{
		SwingUtilities.invokeLater(() ->
		{
			running = true;
			showButton();
		});
	}

	void stop()
	{
		SwingUtilities.invokeLater(() ->
		{
			running = false;
			showButton();
		});
	}

	/** Runs when any setting has changed. */
	void update()
	{
		// One change can set several settings.
		if (updating.getAndSet(true))
		{
			return;
		}
		SwingUtilities.invokeLater(() ->
		{
			updating.set(false);
			showButton();
			if (panel != null)
			{
				panel.refresh();
			}
		});
	}

	/** Adds or removes the button, by the setting. */
	private void showButton()
	{
		boolean wanted = running && config.sidebarPanel();
		if (wanted && button == null)
		{
			panel = panels.get();
			button = NavigationButton.builder()
				.tooltip("Makeover Apprentice")
				.icon(ImageUtil.loadImageResource(MakeoverApprenticePlugin.class, ICON))
				.priority(PRIORITY)
				.panel(panel)
				.build();
			toolbar.addNavigation(button);
		}
		else if (!wanted && button != null)
		{
			toolbar.removeNavigation(button);
			panel.save();
			button = null;
			panel = null;
		}
	}

	/** Frees the memory for the heads and the last panel, on the client thread. */
	void forget()
	{
		told = false;
		shown = null;
		last = null;
		loggedIn = null;
		preview.forget();
	}

	/** Runs at the login screen, on the client thread. */
	void logOut()
	{
		MakeoverPanel to = panel;
		loggedIn = null;
		told = false;
		if (to != null)
		{
			SwingUtilities.invokeLater(to::logOut);
		}
	}

	/** Runs before each frame, on the client thread. */
	void beforeRender(Supplier<Look> worn)
	{
		MakeoverPanel to = panel;
		Player player = client.getLocalPlayer();
		boolean here = client.getGameState().getState() >= GameState.LOADING.getState() && player != null && player.getPlayerComposition() != null;
		if (to != null && here)
		{
			boolean nowB = player.getPlayerComposition().getGender() == 1;
			if (loggedIn != to || nowB != bodyB)
			{
				loggedIn = to;
				bodyB = nowB;
				SwingUtilities.invokeLater(() -> to.logIn(nowB));
			}
		}
		if (to == null || !to.isOpen())
		{
			if (told)
			{
				forget();
			}
			return;
		}
		if (!here)
		{
			// The panel stays as it is while hopping.
			return;
		}
		Look look = worn.get();
		if (!Objects.equals(look, last))
		{
			// The worn head was made in this frame, so the picture waits for the next.
			last = look;
			return;
		}
		int turn = to.getTurn();
		float closer = to.getCloser();
		boolean inGame = to.isInGame();
		int opening = to.getOpening();
		boolean moved = preview.tick(to.isPaused());
		if (told && !moved && turn == shownTurn && closer == shownCloser && inGame == shownInGame && opening == shownOpening && Objects.equals(look, shown))
		{
			return;
		}
		BufferedImage picture = look == null ? null : preview.draw(look, turn, closer, inGame);
		if (look != null && picture == null)
		{
			// Tried again next frame.
			return;
		}
		shown = look;
		shownTurn = turn;
		shownCloser = closer;
		shownInGame = inGame;
		shownOpening = opening;
		told = true;
		SwingUtilities.invokeLater(() -> to.show(picture, look));
	}
}
