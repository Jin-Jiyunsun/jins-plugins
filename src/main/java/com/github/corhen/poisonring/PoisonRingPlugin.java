package com.github.corhen.poisonring;

import com.google.inject.Provides;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Constants;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.VarbitChanged;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.OverlayManager;

@PluginDescriptor(
    name = "Poison Ring",
    description = "Adds a ring around the HP orb showing time until next poison/venom tick",
    tags = {"poison", "venom", "hp", "orb", "timer", "combat"}
)
public class PoisonRingPlugin extends Plugin {
    @Inject
    private Client client;

    @Inject
    private PoisonRingConfig config;

    @Inject
    private ConfigManager configManager;

    @Inject
    private OverlayManager overlayManager;

    @Inject
    private PoisonRingOverlay overlay;

    private int poisonValue = 0;
    private int ticksUntilDamage = 0;
    private boolean hitLanding = false;
    private long cycleStartNanos;

    private static final int POISON_TICK_RATE = 30; 
    private static final int VENOM_THRESHOLD = 1000000;
    private static final String MIGRATED_KEY = "oldDefaultsMigrated";

    @Provides
    PoisonRingConfig provideConfig(ConfigManager configManager) {
        return configManager.getConfig(PoisonRingConfig.class);
    }

    @Override
    protected void startUp() {
        migrateOldDefaults();
        overlayManager.add(overlay);
        checkPoisonState();
    }

    @Override
    protected void shutDown() {
        overlayManager.remove(overlay);
        poisonValue = 0;
        ticksUntilDamage = 0;
        hitLanding = false;
    }

    // The position defaults 1.0 saved into everyone's settings draw the ring off-centre now.
    // Runs once per profile, so the same values can still be chosen afterwards
    private void migrateOldDefaults() {
        if (configManager.getConfiguration(PoisonRingConfig.GROUP, MIGRATED_KEY) != null) {
            return;
        }

        if (config.shiftX() == 1 && config.shiftY() == 1 && config.diameter() == -1) {
            configManager.setConfiguration(PoisonRingConfig.GROUP, "shiftX", 0);
            configManager.setConfiguration(PoisonRingConfig.GROUP, "shiftY", 0);
            configManager.setConfiguration(PoisonRingConfig.GROUP, "diameter", 0);
        }
        configManager.setConfiguration(PoisonRingConfig.GROUP, MIGRATED_KEY, true);
    }

    @Subscribe
    public void onVarbitChanged(VarbitChanged event) {
        if (event.getVarpId() == VarPlayerID.POISON) {
            checkPoisonState();
        }
    }

    private void checkPoisonState() {
        int newValue = client.getVarpValue(VarPlayerID.POISON);

        if (newValue == 0) {
            ticksUntilDamage = 0;
            hitLanding = false;
        } else if (poisonValue == 0) {
            // The game only starts a new cycle from fully clean. The first hitsplat shows 31 ticks later,
            // and this tick's own countdown takes one off straight away
            ticksUntilDamage = POISON_TICK_RATE + 2;
            hitLanding = false;
            cycleStartNanos = System.nanoTime();
        } else if (isCycleStep(poisonValue, newValue)) {
            // The hitsplat shows one tick after the value steps
            ticksUntilDamage = 2;
            hitLanding = true;
            cycleStartNanos = System.nanoTime();
        }
        poisonValue = newValue;
    }

    // Each cycle moves the value by one: poison counts down, venom counts up,
    // and antipoison's immunity (negative) counts up to 0
    private static boolean isCycleStep(int oldValue, int newValue) {
        if (oldValue > 0 && oldValue < VENOM_THRESHOLD) {
            return newValue == oldValue - 1;
        }
        return newValue == oldValue + 1;
    }

    @Subscribe
    public void onGameTick(GameTick event) {
        if (poisonValue != 0) {
            // Also runs while immune to poison, as the game's cycle does
            if (ticksUntilDamage == 0) {
                ticksUntilDamage = POISON_TICK_RATE - 1;
                hitLanding = false;
            } else if (ticksUntilDamage > 1 || hitLanding) {
                // Waits on the last tick if the hit is late, so the ring only empties as it lands
                ticksUntilDamage--;
            }
            catchUpAfterLag();
        } else if (config.testMode()) {
            // Simulate a poison cycle: count down, then refill as if a poison hit just landed
            ticksUntilDamage = ticksUntilDamage > 0 ? ticksUntilDamage - 1 : POISON_TICK_RATE;
        }
    }

    // A lagging client misses game ticks while the server's cycle carries on, so skip ahead by real time
    private void catchUpAfterLag() {
        if (hitLanding) {
            return;
        }

        double elapsedTicks = (System.nanoTime() - cycleStartNanos) / 1e6 / Constants.GAME_TICK_LENGTH;
        int realTicksLeft = POISON_TICK_RATE + 1 - (int) Math.round(elapsedTicks);
        // A tick of difference is just normal jitter
        if (ticksUntilDamage - realTicksLeft >= 2) {
            ticksUntilDamage = Math.max(1, realTicksLeft);
        }
    }

    public int getTicksUntilDamage() { return ticksUntilDamage; }
    public boolean isPoisoned() { 
        return poisonValue > 0 || config.testMode(); 
    }
    public boolean isVenom() { return poisonValue >= VENOM_THRESHOLD; }
    public int getPoisonTickRate() { return POISON_TICK_RATE; }
}