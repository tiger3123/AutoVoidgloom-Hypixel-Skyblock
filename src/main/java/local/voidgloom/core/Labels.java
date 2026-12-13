package local.voidgloom.core;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class Labels {
    enum Mob { ENDERMAN, ZEALOT, ZEALOT_BRUISER, VOIDLING_FANATIC, VOIDLING_EXTREMIST, TIER_FOUR_MINIBOSS, SPECIAL_ZEALOT, OTHER }

    private static final int IGNORE_CASE = Pattern.CASE_INSENSITIVE;
    private static final Pattern OBFUSCATED = Pattern.compile("(?i)§k[^§\\s]{1,8}");
    private static final Pattern FORMATTING = Pattern.compile("(?i)§[0-9a-fk-orx]");
    private static final Pattern SERAPH = Pattern.compile(
            "^(?:\\[Lv\\s*\\d+]\\s*)?(?:[^\\p{L}\\p{N}]{0,12}\\s*)?Voidgloom\\s+Seraph(?:\\s+(IV|III|II|I))?(?=\\s|$)", IGNORE_CASE);
    private static final Pattern HEALTH = Pattern.compile(
            "^\\s*([0-9,.]+)([KM]?)\\s*(?:/\\s*[0-9,.]+[KM]?\\s*)?❤?\\s*$", IGNORE_CASE);
    private static final Pattern OWNER = Pattern.compile(
            "^(?:Spawned\\s+by:\\s*([A-Za-z0-9_]{1,16})|([A-Za-z0-9_]{1,16})['’]s\\s+SLAYER\\s+BOSS)$", IGNORE_CASE);
    private static final Pattern HITS = Pattern.compile(
            "^(?:[^\\p{L}\\p{N}]{0,6}\\s*)?([1-9][0-9]{0,2})\\s+Hits?(?:\\s*[❤!✦]*)?$", IGNORE_CASE);
    private static final Pattern INLINE_HITS = Pattern.compile(
            "(?:^|\\s|[^\\p{L}\\p{N}])([1-9][0-9]{0,2})\\s+Hits?(?=\\s|[^\\p{L}\\p{N}]|$)", IGNORE_CASE);
    private static final Pattern INLINE_HEALTH = Pattern.compile(
            "(?:^|\\s)([0-9,.]+)(?:([KM])(?:\\s*/\\s*[0-9,.]+[KM]?)?❤?|\\s*/\\s*[0-9,.]+[KM]?❤?|❤)(?=\\s|$)", IGNORE_CASE);
    private static final Pattern TIMER = Pattern.compile("^(\\d{1,2}):([0-5]\\d)$");
    private static final Pattern INLINE_TIMER = Pattern.compile("(?:^|\\s)(\\d{1,2}):([0-5]\\d)(?=\\s|$)");
    private static final Pattern OTHER_MOB = Pattern.compile(
            "^(?:\\[Lv\\s*\\d+]\\s*)?(?:[^\\p{L}\\p{N}]{0,12}\\s*)?(?:(?:Runic|Corrupted)\\s+)?(Voidling (?:Devotee|Radical|Fanatic|Extremist)|Voidcrazed Maniac|Special Zealot|Zealot(?: Bruiser)?|Enderman)(?=\\s|$)", IGNORE_CASE);

    private Labels() { }

    record Evidence(Set<String> tiers, Set<String> owners, Set<Long> health,
                    Set<Integer> hits, Set<Integer> seconds, Set<Mob> mobs) {
        boolean otherMob() { return !mobs.isEmpty(); }
        boolean matchesTier(int targetTier) {
            String token = switch (Math.clamp(targetTier, 1, 4)) {
                case 1 -> "I";
                case 2 -> "II";
                case 3 -> "III";
                default -> "IV";
            };
            if (otherMob()) return false;
            boolean hasExplicit = tiers.stream().anyMatch(t -> !"ANY".equals(t));
            if (hasExplicit) {
                return tiers.stream().filter(t -> !"ANY".equals(t)).allMatch(token::equals)
                        && tiers.stream().filter(t -> !"ANY".equals(t)).distinct().count() == 1;
            }
            return tiers.contains("ANY");
        }
        boolean contradictsTier(int targetTier) {
            if (otherMob()) return true;
            boolean hasExplicit = tiers.stream().anyMatch(t -> !"ANY".equals(t));
            return hasExplicit && !matchesTier(targetTier);
        }
        boolean tierFour() { return matchesTier(4); }
        boolean contradictsTierFour() { return contradictsTier(4); }
        boolean ownedBy(String name) { return owners.size() == 1 && owners.iterator().next().equalsIgnoreCase(name); }
        boolean contradictsOwner(String name) { return !owners.isEmpty() && !ownedBy(name); }
        Long hp() { return only(health); }
        Integer hitCount() { return only(hits); }
        Integer secondsLeft() { return only(seconds); }

        private static <T> T only(Set<T> values) {
            return values.size() == 1 ? values.iterator().next() : null;
        }
    }

    static Map<UUID, Evidence> associate(Frame frame) {
        record ParsedLabel(Frame.Label label, MutableEvidence parts, boolean pureOtherMob, boolean bossRelated) { }

        java.util.List<ParsedLabel> parsed = new java.util.ArrayList<>(frame.labels().size());
        Set<UUID> knownBossBodies = new HashSet<>();
        Set<UUID> knownOtherMobs = new HashSet<>();
        Set<UUID> foreignBossBodies = new HashSet<>();
        Map<UUID, MutableEvidence> matches = new HashMap<>();

        for (Frame.Label label : frame.labels()) {
            MutableEvidence parts = new MutableEvidence();
            for (String line : label.text().split("\\R")) {
                String noObf = OBFUSCATED.matcher(line).replaceAll("");
                String text = FORMATTING.matcher(noObf).replaceAll("").replace('\u00a0', ' ').strip();
                if (!text.isEmpty()) parts.read(text);
            }
            if (parts.isEmpty()) continue;
            boolean pureOtherMob = parts.tiers.isEmpty() && parts.owners.isEmpty()
                    && parts.hits.isEmpty() && !parts.mobs.isEmpty();
            boolean bossRelated = !parts.tiers.isEmpty() || !parts.owners.isEmpty() || !parts.hits.isEmpty();
            parsed.add(new ParsedLabel(label, parts, pureOtherMob, bossRelated));
        }

        // Partition owner armor stands so labels belonging to another player's Seraph cannot bleed into our boss.
        String viewer = frame.player() == null ? "" : frame.player().toLowerCase(Locale.ROOT);
        java.util.List<Frame.Label> ownOwnerLabels = new java.util.ArrayList<>();
        java.util.List<Frame.Label> foreignOwnerLabels = new java.util.ArrayList<>();
        for (ParsedLabel item : parsed) {
            if (item.parts().owners.isEmpty()) continue;
            boolean isOwn = !viewer.isEmpty() && item.parts().owners.size() == 1
                    && item.parts().owners.contains(viewer);
            if (isOwn) {
                ownOwnerLabels.add(item.label());
            } else {
                foreignOwnerLabels.add(item.label());
                UUID foreignBody = item.label().subject() != null
                        ? item.label().subject()
                        : closest(item.label(), frame, Set.of(), 2.4);
                if (foreignBody != null) {
                    foreignBossBodies.add(foreignBody);
                }
            }
        }
        for (ParsedLabel item : parsed) {
            if (item.parts().tiers.isEmpty()) continue;
            if (isStackedWithForeignOwner(item.label(), ownOwnerLabels, foreignOwnerLabels)
                    || (!ownOwnerLabels.isEmpty() && !isAlignedWithOwnOwner(item.label(), ownOwnerLabels, 1.35))) {
                UUID candBody = item.label().subject() != null
                        ? item.label().subject()
                        : closest(item.label(), frame, Set.of(), 1.15);
                if (candBody != null) {
                    foreignBossBodies.add(candBody);
                }
            }
        }
        Set<UUID> ownBossBodies = new HashSet<>();
        if (!ownOwnerLabels.isEmpty()) {
            for (Frame.Label own : ownOwnerLabels) {
                UUID ownBody = own.subject() != null
                        ? own.subject()
                        : closest(own, frame, foreignBossBodies, 2.4);
                if (ownBody != null && !foreignBossBodies.contains(ownBody)) {
                    ownBossBodies.add(ownBody);
                }
            }
        }
        Set<UUID> nonForeignBodies = new HashSet<>();
        if (!foreignBossBodies.isEmpty()) {
            for (Frame.Body body : frame.bodies()) {
                if (!foreignBossBodies.contains(body.id())) {
                    nonForeignBodies.add(body.id());
                }
            }
        }

        // Pass 0: mark bodies carrying an explicit Voidgloom Seraph nameplate (plus own owner-matched
        // bodies) so nearby non-boss mob stands cannot accidentally attach otherMob evidence onto the active boss.
        knownBossBodies.addAll(ownBossBodies);
        for (ParsedLabel item : parsed) {
            if (item.parts().tiers.isEmpty()) continue;
            if (isStackedWithForeignOwner(item.label(), ownOwnerLabels, foreignOwnerLabels)) continue;
            UUID subject = item.label().subject() != null
                    ? item.label().subject()
                    : closest(item.label(), frame, Set.of(), 2.2);
            if (subject != null) {
                knownBossBodies.add(subject);
            }
        }

        // Pass 1: associate known non-boss mobs first while skipping explicit Seraph boss bodies
        // so nearby Voidling Fanatics/Extremists neither hijack nor contradict boss nameplates.
        for (ParsedLabel item : parsed) {
            if (!item.pureOtherMob()) continue;
            UUID subject = item.label().subject() != null
                    ? item.label().subject()
                    : closest(item.label(), frame, knownBossBodies, 2.2);
            if (subject != null) {
                knownOtherMobs.add(subject);
                matches.computeIfAbsent(subject, ignored -> new MutableEvidence()).merge(item.parts());
            }
        }

        // Pass 2A: associate primary Seraph & Owner labels first (own-aligned & nearest first) so each boss claims
        // only its own single Seraph nameplate and foreign nameplates cannot merge onto it.
        Map<UUID, Double> bestSeraphGap = new HashMap<>();
        Map<UUID, Frame.Position> primarySeraphPos = new HashMap<>();
        Map<UUID, Boolean> primarySeraphExplicitHpOnly = new HashMap<>();
        Map<UUID, Frame.Position> bodyPositions = new HashMap<>(frame.bodies().size());
        for (Frame.Body body : frame.bodies()) {
            bodyPositions.put(body.id(), body.feet());
        }
        java.util.List<ParsedLabel> primaryLabels = new java.util.ArrayList<>();
        java.util.List<ParsedLabel> secondaryLabels = new java.util.ArrayList<>();
        for (ParsedLabel item : parsed) {
            if (item.pureOtherMob()) continue;
            if (!item.parts().tiers.isEmpty() || !item.parts().owners.isEmpty()) {
                primaryLabels.add(item);
            } else {
                secondaryLabels.add(item);
            }
        }
        primaryLabels.sort(java.util.Comparator
                .comparingInt((ParsedLabel item) -> {
                    if (!viewer.isEmpty() && item.parts().owners.contains(viewer)) return 0;
                    double alignRad = ownOwnerAlignRadius(item.label(), ownOwnerLabels, foreignOwnerLabels);
                    if (!ownOwnerLabels.isEmpty() && isAlignedWithOwnOwner(item.label(), ownOwnerLabels, alignRad)) return 1;
                    return 2;
                })
                .thenComparingDouble(item -> nearestHorizontalDist(item.label(), frame.bodies())));

        for (ParsedLabel item : primaryLabels) {
            boolean stackedForeign = item.parts().owners.isEmpty()
                    && isStackedWithForeignOwner(item.label(), ownOwnerLabels, foreignOwnerLabels);
            if (stackedForeign && foreignBossBodies.isEmpty()) continue;
            boolean explicitOwnOwner = !item.parts().owners.isEmpty() && !viewer.isEmpty()
                    && item.parts().owners.contains(viewer);
            Set<UUID> excluded;
            if (stackedForeign) {
                excluded = nonForeignBodies;
            } else if (explicitOwnOwner && !foreignBossBodies.isEmpty()) {
                excluded = new HashSet<>(knownOtherMobs);
                excluded.addAll(foreignBossBodies);
            } else {
                excluded = item.bossRelated() ? knownOtherMobs : Set.of();
            }
            double maxGap = !item.parts().owners.isEmpty() ? 2.4 : 2.8;
            UUID subject = item.label().subject() != null
                    ? item.label().subject()
                    : closest(item.label(), frame, excluded, maxGap);
            if (subject == null) continue;
            double alignRad = ownOwnerAlignRadius(item.label(), ownOwnerLabels, foreignOwnerLabels);
            if (ownBossBodies.contains(subject)) {
                if (stackedForeign) continue;
                if (item.parts().owners.isEmpty() && !ownOwnerLabels.isEmpty()
                        && !isAlignedWithOwnOwner(item.label(), ownOwnerLabels, alignRad)) {
                    continue;
                }
            }
            if (!item.parts().tiers.isEmpty()) {
                if (bestSeraphGap.containsKey(subject)) {
                    continue;
                }
                Frame.Position bodyPos = bodyPositions.get(subject);
                double gap = bodyPos == null ? 0.0 : item.label().position().horizontalDistance(bodyPos);
                bestSeraphGap.put(subject, gap);
                primarySeraphPos.put(subject, item.label().position());
                primarySeraphExplicitHpOnly.put(subject,
                        !item.parts().health.isEmpty() && item.parts().hits.isEmpty());
            }
            matches.computeIfAbsent(subject, ignored -> new MutableEvidence()).merge(item.parts());
        }

        // Pass 2B: associate standalone Hitphase / timer / HP stands with strict alignment to the
        // body's primary Seraph stack, rejecting stands belonging to another player's nearby boss.
        long seraphLabelCount = parsed.stream().filter(p -> !p.parts().tiers.isEmpty()).count();
        boolean soloBossFrame = foreignBossBodies.isEmpty() && foreignOwnerLabels.isEmpty() && seraphLabelCount <= 1;
        for (ParsedLabel item : secondaryLabels) {
            boolean hasHits = !item.parts().hits.isEmpty();
            boolean stackedForeign = isStackedWithForeignOwner(item.label(), ownOwnerLabels, foreignOwnerLabels);
            if (stackedForeign && foreignBossBodies.isEmpty()) continue;
            double alignRad = ownOwnerAlignRadius(item.label(), ownOwnerLabels, foreignOwnerLabels);
            boolean localSolo = soloBossFrame || alignRad >= 1.6;
            Set<UUID> excluded = stackedForeign ? nonForeignBodies
                    : (item.bossRelated() ? knownOtherMobs : Set.of());
            double maxGap = hasHits
                    ? (localSolo ? 2.4 : (alignRad > 1.0 ? 1.55 : 1.35))
                    : (item.bossRelated() ? 2.8 : 2.2);
            UUID subject = item.label().subject() != null
                    ? item.label().subject()
                    : closest(item.label(), frame, excluded, maxGap);
            if (subject == null) continue;
            if (hasHits) {
                if (ownBossBodies.contains(subject)) {
                    double ownerAlignRadius = localSolo ? 1.6 : alignRad;
                    if (stackedForeign || (!ownOwnerLabels.isEmpty()
                            && !isAlignedWithOwnOwner(item.label(), ownOwnerLabels, ownerAlignRadius))) {
                        continue;
                    }
                }
                if (!foreignBossBodies.contains(subject)) {
                    Frame.Position seraphPos = primarySeraphPos.get(subject);
                    if (seraphPos != null) {
                        double stackOffset = item.label().position().horizontalDistance(seraphPos);
                        double maxStackOffset = localSolo ? 1.6 : (alignRad > 1.0 ? 1.25 : 0.85);
                        if (stackOffset > maxStackOffset) continue;
                        if (Boolean.TRUE.equals(primarySeraphExplicitHpOnly.get(subject)) && stackOffset > 0.15) {
                            continue;
                        }
                    }
                }
            }
            matches.computeIfAbsent(subject, ignored -> new MutableEvidence()).merge(item.parts());
        }

        Map<UUID, Evidence> evidence = new HashMap<>();
        matches.forEach((id, match) -> evidence.put(id, match.snapshot()));
        return evidence;
    }

    private static boolean isStackedWithForeignOwner(Frame.Label label,
                                                     java.util.List<Frame.Label> ownOwnerLabels,
                                                     java.util.List<Frame.Label> foreignOwnerLabels) {
        if (foreignOwnerLabels.isEmpty()) return false;
        double minForeign = Double.POSITIVE_INFINITY;
        for (Frame.Label fo : foreignOwnerLabels) {
            if (Math.abs(label.position().y() - fo.position().y()) > 2.5) continue;
            minForeign = Math.min(minForeign, label.position().horizontalDistance(fo.position()));
        }
        if (minForeign > 1.45) return false;
        double minOwn = Double.POSITIVE_INFINITY;
        for (Frame.Label own : ownOwnerLabels) {
            if (Math.abs(label.position().y() - own.position().y()) > 2.5) continue;
            minOwn = Math.min(minOwn, label.position().horizontalDistance(own.position()));
        }
        return minForeign + 0.15 < minOwn;
    }

    private static double ownOwnerAlignRadius(Frame.Label label,
                                              java.util.List<Frame.Label> ownOwnerLabels,
                                              java.util.List<Frame.Label> foreignOwnerLabels) {
        if (foreignOwnerLabels.isEmpty()) return 1.65;
        double minForeign = Double.POSITIVE_INFINITY;
        for (Frame.Label fo : foreignOwnerLabels) {
            if (Math.abs(label.position().y() - fo.position().y()) > 2.5) continue;
            minForeign = Math.min(minForeign, label.position().horizontalDistance(fo.position()));
        }
        if (minForeign > 3.5) return 1.65;
        double minOwn = Double.POSITIVE_INFINITY;
        for (Frame.Label own : ownOwnerLabels) {
            if (Math.abs(label.position().y() - own.position().y()) > 2.5) continue;
            minOwn = Math.min(minOwn, label.position().horizontalDistance(own.position()));
        }
        return minOwn + 0.25 < minForeign ? 1.25 : 0.85;
    }

    private static boolean isAlignedWithOwnOwner(Frame.Label label,
                                                 java.util.List<Frame.Label> ownOwnerLabels,
                                                 double maxHoriz) {
        if (ownOwnerLabels.isEmpty()) return true;
        double maxDy = label.source() == Frame.LabelSource.ENTITY ? 5.5 : 2.5;
        for (Frame.Label own : ownOwnerLabels) {
            if (Math.abs(label.position().y() - own.position().y()) > maxDy) continue;
            if (label.position().horizontalDistance(own.position()) <= maxHoriz) return true;
        }
        return false;
    }

    private static double nearestHorizontalDist(Frame.Label label, java.util.List<Frame.Body> bodies) {
        if (label.subject() != null) {
            for (Frame.Body b : bodies) {
                if (label.subject().equals(b.id())) return label.position().horizontalDistance(b.feet());
            }
        }
        double best = Double.POSITIVE_INFINITY;
        for (Frame.Body b : bodies) {
            best = Math.min(best, label.position().horizontalDistance(b.feet()));
        }
        return best;
    }

    private static UUID closest(Frame.Label label, Frame frame, Set<UUID> excluded, double maxGap) {
        UUID closest = null;
        double best = Double.POSITIVE_INFINITY;
        double second = Double.POSITIVE_INFINITY;
        for (Frame.Body body : frame.bodies()) {
            if (excluded.contains(body.id())) continue;
            double rise = label.position().y() - body.feet().y();
            double gap = label.position().horizontalDistance(body.feet());
            if (gap > maxGap || rise < -0.2 || rise > 6.2) continue;
            double score = gap + Math.abs(rise - 3.0) * 0.08;
            if (score < best) {
                second = best;
                best = score;
                closest = body.id();
            } else {
                second = Math.min(second, score);
            }
        }
        double minMargin = best < 0.35 ? 0.08 : 0.20;
        return second - best < minMargin ? null : closest;
    }

    private static final class MutableEvidence {
        private final Set<String> tiers = new HashSet<>();
        private final Set<String> owners = new HashSet<>();
        private final Set<Long> health = new HashSet<>();
        private final Set<Integer> hits = new HashSet<>();
        private final Set<Integer> seconds = new HashSet<>();
        private final Set<Mob> mobs = new HashSet<>();

        private boolean isEmpty() {
            return tiers.isEmpty() && owners.isEmpty() && hits.isEmpty() && seconds.isEmpty() && mobs.isEmpty();
        }

        private MutableEvidence merge(MutableEvidence other) {
            tiers.addAll(other.tiers);
            owners.addAll(other.owners);
            health.addAll(other.health);
            hits.addAll(other.hits);
            seconds.addAll(other.seconds);
            mobs.addAll(other.mobs);
            return this;
        }

        private void read(String text) {
            Matcher seraph = SERAPH.matcher(text);
            if (seraph.find()) {
                String explicitTier = seraph.group(1);
                String tail = text.substring(seraph.end()).strip();
                boolean validTail = tail.isEmpty();
                String work = tail;
                if (!work.isEmpty()) {
                    Matcher inlineHits = INLINE_HITS.matcher(work);
                    if (inlineHits.find()) {
                        int val = parseHitCount(inlineHits.group(1));
                        if (val > 0) {
                            hits.add(val);
                            validTail = true;
                            work = (work.substring(0, inlineHits.start()) + " " + work.substring(inlineHits.end())).strip();
                        }
                    }
                    Matcher inlineTimer = INLINE_TIMER.matcher(work);
                    if (inlineTimer.find()) {
                        seconds.add(Integer.parseInt(inlineTimer.group(1)) * 60 + Integer.parseInt(inlineTimer.group(2)));
                        validTail = true;
                        work = (work.substring(0, inlineTimer.start()) + " " + work.substring(inlineTimer.end())).strip();
                    }
                    if (!work.isEmpty()) {
                        Matcher hp = HEALTH.matcher(work);
                        if (hp.matches()) {
                            addHealth(hp);
                            validTail = true;
                        } else {
                            Matcher inlineHp = INLINE_HEALTH.matcher(work);
                            if (inlineHp.find()) {
                                addHealth(inlineHp);
                                validTail = true;
                            }
                        }
                    }
                }
                if (explicitTier != null) {
                    tiers.add(explicitTier.toUpperCase(Locale.ROOT));
                } else if (validTail) {
                    tiers.add("ANY");
                }
            }
            Matcher owner = OWNER.matcher(text);
            if (owner.matches()) {
                String who = owner.group(1) != null ? owner.group(1) : owner.group(2);
                owners.add(who.toLowerCase(Locale.ROOT));
            }
            Matcher hitLabel = HITS.matcher(text);
            if (hitLabel.matches()) {
                int val = parseHitCount(hitLabel.group(1));
                if (val > 0) hits.add(val);
            }
            Matcher timer = TIMER.matcher(text);
            if (timer.matches()) seconds.add(Integer.parseInt(timer.group(1)) * 60 + Integer.parseInt(timer.group(2)));
            Matcher mob = OTHER_MOB.matcher(text);
            if (mob.find()) {
                mobs.add(switch (mob.group(1).toLowerCase(Locale.ROOT)) {
                    case "zealot" -> Mob.ZEALOT;
                    case "zealot bruiser" -> Mob.ZEALOT_BRUISER;
                    case "special zealot" -> Mob.SPECIAL_ZEALOT;
                    case "voidling devotee", "voidling radical", "voidcrazed maniac" -> Mob.TIER_FOUR_MINIBOSS;
                    case "voidling extremist" -> Mob.VOIDLING_EXTREMIST;
                    case "voidling fanatic" -> Mob.VOIDLING_FANATIC;
                    case "enderman" -> Mob.ENDERMAN;
                    default -> Mob.OTHER;
                });
            }
        }

        private static int parseHitCount(String raw) {
            try {
                int v = Integer.parseInt(raw);
                return (v >= 1 && v <= 200) ? v : -1;
            } catch (NumberFormatException ignored) {
                return -1;
            }
        }

        private void addHealth(Matcher hp) {
            try {
                String suffix = hp.group(2) == null ? "" : hp.group(2);
                int scale = switch (suffix.toUpperCase(Locale.ROOT)) {
                    case "K" -> 3;
                    case "M" -> 6;
                    default -> 0;
                };
                long value = new BigDecimal(hp.group(1).replace(",", "")).movePointRight(scale).longValueExact();
                if (value >= 0 && value <= FightTracker.MAX_HP) health.add(value);
            } catch (ArithmeticException | NumberFormatException ignored) { }
        }

        private Evidence snapshot() {
            Set<String> resolvedTiers = tiers;
            if (resolvedTiers.contains("ANY") && resolvedTiers.size() > 1) {
                resolvedTiers = new HashSet<>(resolvedTiers);
                resolvedTiers.remove("ANY");
            }
            return new Evidence(Set.copyOf(resolvedTiers), Set.copyOf(owners), Set.copyOf(health),
                    Set.copyOf(hits), Set.copyOf(seconds), Set.copyOf(mobs));
        }
    }
}
