package local.voidgloom.combat;

/** Survival abilities share the adapter's one-item-use-per-tick budget with combat abilities. */
public final class SurvivalController {
    public enum Item { KATANA, SUMMON, TELEPORT, WAND, FLORID, END_STONE, WITHER_CLOAK, POWER_ORB, MAGIC_FIND, TERMINATOR, FIRE_VEIL, SOUL_WHIP, RAGNAROCK, BAD_HEALTH, WEIRD_TUBA }
    public interface Actions { boolean use(Item item); }
    private long nextWand;
    private long nextFlorid;
    private long nextEndStone;
    private long nextCloakToggle;
    private long nextOrb;
    private boolean cloak;
    private double prevHealthRatio = Double.NaN;
    private long prevHealthTick = -1000L;

    public boolean cloakActive() { return cloak; }
    public long wandReadyAt() { return nextWand; }
    public long orbReadyAt() { return nextOrb; }
    public void invalidateOrb() { nextOrb = 0; }
    public void rescheduleWand(long readyAtTick) { nextWand = Math.max(0L, readyAtTick); }
    public void rescheduleFlorid(long readyAtTick) { nextFlorid = Math.max(0L, readyAtTick); }
    public void resetHealthHistory() { prevHealthRatio = Double.NaN; prevHealthTick = -1000L; }

    public boolean protect(long tick, boolean danger, Actions actions) {
        if (danger == cloak || !danger && tick < nextCloakToggle) return false;
        if (!actions.use(Item.WITHER_CLOAK)) return false;
        cloak = danger;
        nextCloakToggle = tick + 10;
        return true;
    }

    public boolean deployOrb(long tick, Actions actions) {
        if (tick >= nextOrb && actions.use(Item.POWER_ORB)) {
            nextOrb = tick + 1200; // 60s (1200 ticks) Power Orb deployment
            return true;
        }
        return false;
    }

    public boolean update(long tick, double healthRatio, boolean inCombat, boolean cloakDanger, Actions actions) {
        return update(tick, healthRatio, inCombat, cloakDanger, false, actions);
    }

    public boolean update(long tick, double healthRatio, boolean inCombat, boolean cloakDanger,
                          boolean crimsonMeleeMode, Actions actions) {
        if (protect(tick, cloakDanger, actions)) return true;
        if (!Double.isFinite(healthRatio)) return false;
        boolean rapidDrop = inCombat
                && Double.isFinite(prevHealthRatio)
                && tick >= prevHealthTick
                && tick - prevHealthTick <= 10
                && (prevHealthRatio - healthRatio) >= 0.18;
        if (!Double.isFinite(prevHealthRatio) || tick < prevHealthTick
                || tick - prevHealthTick >= 8 || healthRatio > prevHealthRatio) {
            prevHealthRatio = healthRatio;
            prevHealthTick = tick;
        }
        local.voidgloom.config.ModConfig config = local.voidgloom.config.ModConfig.getInstance();
        if (healthRatio < config.endStoneHpThreshold && tick >= nextEndStone && actions.use(Item.END_STONE)) {
            nextEndStone = tick + 100;
            return true;
        }
        if (crimsonMeleeMode) {
            double emergencyFloridThresh = 0.38;
            boolean emergencyFlorid = healthRatio < emergencyFloridThresh
                    || (rapidDrop && healthRatio < 0.48);
            if (emergencyFlorid && tick >= nextFlorid && actions.use(Item.FLORID)) {
                nextFlorid = tick + (healthRatio < 0.34 ? 6 : 16);
                return true;
            }
            if ((inCombat || healthRatio < config.wandHpThreshold) && tick >= nextWand && actions.use(Item.WAND)) {
                nextWand = tick + 120; // 6.0s (120 ticks) Hypixel Skyblock 0.26.1
                return true;
            }
            double proactiveFloridThresh = Math.min(config.floridHpThreshold, 0.46);
            boolean proactiveFlorid = healthRatio < proactiveFloridThresh
                    || (rapidDrop && healthRatio < Math.min(0.54, proactiveFloridThresh + 0.08));
            if (proactiveFlorid && tick >= nextFlorid && actions.use(Item.FLORID)) {
                nextFlorid = tick + 20;
                return true;
            }
            return false;
        }
        boolean triggerFlorid = healthRatio < config.floridHpThreshold
                || (rapidDrop && healthRatio < Math.min(0.64, config.floridHpThreshold + 0.14));
        if (triggerFlorid && tick >= nextFlorid && actions.use(Item.FLORID)) {
            nextFlorid = tick + (healthRatio < 0.38 ? 6 : 20);
            return true;
        }
        if ((inCombat || healthRatio < config.wandHpThreshold) && tick >= nextWand && actions.use(Item.WAND)) {
            nextWand = tick + 120; // 6.0s (120 ticks) Hypixel Skyblock 0.26.1
            return true;
        }
        return false;
    }
}
