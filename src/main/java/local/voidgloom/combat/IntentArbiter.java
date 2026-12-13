package local.voidgloom.combat;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * 1-Tick Action Ownership & Intent Arbiter (Gate G6, G11 / R06).
 * Enforces single-plan commitment per client tick:
 * Snapshot -> Reconcile -> Generate Candidate Intents -> Arbiter -> Commit Single Action.
 */
public final class IntentArbiter {
    public enum Priority {
        EMERGENCY_RESCUE(1),
        HAZARD_PROTECTION(2),
        SURVIVAL_HEAL(3),
        MECHANIC_INTERACTION(4),
        COMBAT_OFFENSE(5),
        UTILITY_MAINTENANCE(6),
        LIFECYCLE_QUEST_LOOT(7);

        private final int rank;
        Priority(int rank) { this.rank = rank; }
        public int rank() { return rank; }
    }

    public record Intent(Priority priority, String owner, Runnable action) {
        public static Intent of(Priority priority, String owner, Runnable action) {
            return new Intent(priority, owner, action);
        }
    }

    private Intent currentCommitted;

    public Optional<Intent> arbitrate(List<Intent> candidates) {
        if (candidates == null || candidates.isEmpty()) {
            currentCommitted = null;
            return Optional.empty();
        }
        Optional<Intent> best = candidates.stream()
                .min(Comparator.comparingInt(intent -> intent.priority().rank()));
        currentCommitted = best.orElse(null);
        return best;
    }

    public void commit(List<Intent> candidates) {
        arbitrate(candidates).ifPresent(intent -> {
            if (intent.action() != null) {
                intent.action().run();
            }
        });
    }

    public Intent currentCommitted() {
        return currentCommitted;
    }
}
