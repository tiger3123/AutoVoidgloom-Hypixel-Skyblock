package local.voidgloom.core;

import java.util.Comparator;

import local.voidgloom.core.FightTracker.Observation;
import local.voidgloom.core.FightTracker.Glyph;
import local.voidgloom.core.FightTracker.GlyphStage;
import local.voidgloom.core.FightTracker.HeadStage;
import local.voidgloom.core.FightTracker.Radiation;
import local.voidgloom.core.FightTracker.Shield;
import local.voidgloom.core.FightTracker.Status;
import local.voidgloom.core.Frame.Position;

public record SlayerDecision(Action action, Position position) {
    public enum Action { WAIT, FARM, RADIATION, GLYPH, HEAD, HITSHIELD, DAMAGE }

    public static SlayerDecision from(Observation observation) {
        if (observation == null || observation.pendingBoss() || observation.view().status() == Status.LOST) {
            return new SlayerDecision(Action.WAIT, null);
        }
        var view = observation.view();
        if (view.status() != Status.TRACKING) return new SlayerDecision(Action.FARM, null);

        Radiation radiation = view.radiation();
        if (radiation == Radiation.PREPARING || radiation == Radiation.ESTIMATED_ACTIVE || radiation == Radiation.ACTIVE) {
            // Without beam geometry, leave concurrent glyph movement to the player.
            return new SlayerDecision(Action.RADIATION, null);
        }
        var glyph = view.glyphs().stream()
                .filter(value -> value.stage() == GlyphStage.LANDED && view.tick() < value.deadline())
                .min(Comparator.comparing(Glyph::deadline)).orElse(null);
        if (glyph != null) return new SlayerDecision(Action.GLYPH, glyph.position());

        var head = view.heads().stream().filter(value -> value.stage() == HeadStage.PRESENT && value.position() != null)
                .findFirst().orElse(null);
        if (head != null) return new SlayerDecision(Action.HEAD, head.position());

        return new SlayerDecision(view.shield() == Shield.ACTIVE ? Action.HITSHIELD : Action.DAMAGE, null);
    }
}
