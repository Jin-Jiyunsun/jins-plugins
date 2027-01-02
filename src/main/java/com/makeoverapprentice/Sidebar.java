package com.makeoverapprentice;

import java.awt.image.BufferedImage;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.function.Supplier;
import javax.inject.Inject;
import javax.inject.Provider;
import javax.swing.SwingUtilities;
import lombok.RequiredArgsConstructor;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.PlayerComposition;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.util.ImageUtil;

/** The button in the sidebar, and keeping the picture in its panel up to date. */
@RequiredArgsConstructor(onConstructor_ = @Inject)
class Sidebar
{
	private static final String ICON = "sidebar.png";
	private static final int PRIORITY = 8;
	// How many frames a saved look's picture waits for its models before the next one's turn.
	private static final int MOST_TRIES = 50;

	private final Client client;
	private final ClientToolbar toolbar;
	private final MakeoverApprenticeConfig config;
	private final HeadPreview preview;
	// Draws the saved looks, so the head in the picture isn't built again after each.
	private final HeadPreview small;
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
	// The saved look whose picture is next, and how often it has been tried.
	private int nextLook;
	private int tries;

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
		small.forget();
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

	/** Draws the picture of one saved look if it's out of date, on the client thread. One a frame, so none takes long. */
	private void drawLook(MakeoverPanel to, Function<SavedLook, Look> lookOf)
	{
		List<SavedLook> looks = to.getShownLooks();
		if (looks.isEmpty())
		{
			return;
		}
		nextLook %= looks.size();
		SavedLook saved = looks.get(nextLook);
		Look look = lookOf.apply(saved);
		boolean unseen = look == null && saved.picture() == null;
		boolean changed = unseen != saved.unseen();
		saved.unseen(unseen);
		int size = to.getLookSize();
		if (look != null && (saved.picture() == null || saved.picture().getWidth() != size * HeadPreview.LARGER || !look.equals(saved.pictured())))
		{
			BufferedImage picture = small.drawSmall(look, size);
			if (picture == null && tries++ < MOST_TRIES)
			{
				return;
			}
			if (picture != null)
			{
				saved.pictured(look);
				saved.picture(picture);
				changed = true;
			}
		}
		if (changed)
		{
			SwingUtilities.invokeLater(to::repaint);
		}
		tries = 0;
		nextLook++;
	}

	/**
	 * Runs before each frame, on the client thread.
	 *
	 * @param worn gives the look for the picture
	 * @param lookOf gives a saved look as it would be on the player, or null
	 */
	void beforeRender(Supplier<Look> worn, Function<SavedLook, Look> lookOf)
	{
		MakeoverPanel to = panel;
		PlayerComposition player = PlayerBody.composition(client);
		boolean here = client.getGameState().getState() >= GameState.LOADING.getState() && player != null;
		if (to != null && here)
		{
			boolean nowB = player.getGender() == 1;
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
		to.load();
		if (to.isGearOpen())
		{
			return;
		}
		drawLook(to, lookOf);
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
