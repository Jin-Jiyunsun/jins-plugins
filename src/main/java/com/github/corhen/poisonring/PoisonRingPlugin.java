package com.github.corhen.poisonring;

import com.google.inject.Provides;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.HitsplatID;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.HitsplatApplied;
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
    private OverlayManager overlayManager;

    @Inject
    private PoisonRingOverlay overlay;

    private int poisonValue = 0;
    private int ticksUntilDamage = 0;
    private boolean isVenom = false;
    private boolean hitLanding = false;

    private static final int POISON_TICK_RATE = 30; 
    private static final int VENOM_THRESHOLD = 1000000;

    @Provides
    PoisonRingConfig provideConfig(ConfigManager configManager) {
        return configManager.getConfig(PoisonRingConfig.class);
    }

    @Override
    protected void startUp() {
        overlayManager.add(overlay);
        checkPoisonState();
    }

    @Override
    protected void shutDown() {
        overlayManager.remove(overlay);
        poisonValue = 0;
        ticksUntilDamage = 0;
        isVenom = false;
        hitLanding = false;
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
            // The game only starts a new cycle from fully clean. The first hit shows a tick after the cycle ends
            ticksUntilDamage = POISON_TICK_RATE + 1;
            hitLanding = false;
        } else if (isCycleStep(poisonValue, newValue)) {
            // The value steps one tick before the hitsplat shows
            ticksUntilDamage = 1;
            hitLanding = true;
        }
        poisonValue = newValue;
        isVenom = newValue >= VENOM_THRESHOLD;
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
    public void onHitsplatApplied(HitsplatApplied event) {
        if (event.getActor() == client.getLocalPlayer()) {
            int hitsplatType = event.getHitsplat().getHitsplatType();
            boolean poisonHit = hitsplatType == HitsplatID.POISON || hitsplatType == HitsplatID.VENOM;
            // Backup for a hit that didn't change the value; ignored mid-cycle
            if (poisonHit && poisonValue > 0 && ticksUntilDamage == 0) {
                hitLanding = true;
            }
        }
    }

    @Subscribe
    public void onGameTick(GameTick event) {
        if (poisonValue != 0) {
            // Also runs while immune to poison, as the game's cycle does. Stays empty until the hit lands
            if (ticksUntilDamage > 0) {
                ticksUntilDamage--;
            } else if (hitLanding) {
                ticksUntilDamage = POISON_TICK_RATE - 1;
                hitLanding = false;
            }
        } else if (config.testMode()) {
            // Simulate a poison cycle: count down, then refill as if a poison hit just landed
            ticksUntilDamage = ticksUntilDamage > 0 ? ticksUntilDamage - 1 : POISON_TICK_RATE;
        }
    }

    public int getTicksUntilDamage() { return ticksUntilDamage; }
    public boolean isPoisoned() { 
        return poisonValue > 0 || config.testMode(); 
    }
    public boolean isVenom() { return isVenom; }
    public int getPoisonTickRate() { return POISON_TICK_RATE; }
}