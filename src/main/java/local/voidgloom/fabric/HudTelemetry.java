package local.voidgloom.fabric;

import java.util.UUID;

import local.voidgloom.safety.FailsafeController.State;
import local.voidgloom.safety.WatchdogDetector.ThreatLevel;

/** Immutable client-thread observations. Null measurements mean unavailable, never zero. */
public record HudTelemetry(Engine engine, Gear gear, UUID gazeTarget, int gazeTicks, int gazeGoal,
                           Integer windupTicks, Double laserAngle, Double targetDistance) {
    public HudTelemetry(Engine engine, Gear gear, UUID gazeTarget, int gazeTicks, int gazeGoal,
                        Integer windupTicks, Double laserAngle) {
        this(engine, gear, gazeTarget, gazeTicks, gazeGoal, windupTicks, laserAngle, null);
    }

    public record Engine(boolean running, State safety, ThreatLevel threat, Double cps,
                         UUID selectedHead, int gazeGoal, int wandTicks, boolean cloakRequested) {
        public static Engine unavailable() {
            return new Engine(false, State.NORMAL, ThreatLevel.NONE, null, null, 16, 0, false);
        }
    }

    public record Gear(boolean wand, boolean florid, boolean cloak, Integer charges, Integer capacity,
                       Integer mana, Integer maxMana, Integer vitality, Integer maxVitality) {
        public Gear(boolean wand, boolean florid, boolean cloak, Integer charges, Integer capacity,
                    Integer mana, Integer maxMana) {
            this(wand, florid, cloak, charges, capacity, mana, maxMana, null, null);
        }
        public static Gear unavailable() { return new Gear(false, false, false, null, null, null, null, null, null); }
    }

    public static HudTelemetry unavailable(Integer windupTicks) {
        return new HudTelemetry(Engine.unavailable(), Gear.unavailable(), null, 0, 16, windupTicks, null, null);
    }
}
