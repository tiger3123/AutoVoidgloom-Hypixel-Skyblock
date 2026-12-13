package local.voidgloom.gui;

import local.voidgloom.config.ModConfig;
import local.voidgloom.fabric.ObserverHud;
import local.voidgloom.fabric.kinematics.HumanAimEngine;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;

/**
 * Tactical Obsidian Void activation capsule and auto-avoiding toast stack.
 * Every state transition includes a non-color symbol marker and >=4.5:1 text contrast.
 */
public final class ModNotificationHud {
    public enum Level {
        INFO("[i]", 0xFFBF91FF),
        SUCCESS("[+]", 0xFF00F5D4),
        WARNING("[!]", 0xFFFFD166),
        CRITICAL("[x]", 0xFFFF536F);

        private final String badge;
        private final int accentColor;

        Level(String badge, int accentColor) {
            this.badge = badge;
            this.accentColor = accentColor;
        }

        public String badge() {
            return badge;
        }

        public int accentColor() {
            return accentColor;
        }
    }

    public static final long BANNER_DURATION_MS = 2600L;
    public static final long TOAST_DURATION_MS = 3800L;
    public static final long DEDUP_WINDOW_MS = 2500L;
    public static final int MAX_TOASTS = 4;

    private static final int BACKDROP_RGB = 0x0B0E17;
    private static final int ELEVATED_RGB = 0x131826;
    private static final int BORDER_RGB = 0x2B3247;
    private static final int PRIMARY_TEXT_RGB = 0xF1F4FA;
    private static final int SECONDARY_TEXT_RGB = 0xC4CAD8;
    private static final int TRACK_RGB = 0x22283A;

    private static final Object LOCK = new Object();

    private record ActivationEvent(boolean active, boolean emergencyAbort, String detail, long triggeredAtMs) {
        String title() {
            if (emergencyAbort) return "▲ EMERGENCY ABORT";
            return active ? "◆ ENGINE ACTIVE" : "◇ ENGINE STANDBY";
        }

        int accentColor() {
            if (emergencyAbort) return 0xFFFF536F;
            return active ? 0xFF00F5D4 : 0xFF9BA4B8;
        }
    }

    private static final class ToastEntry {
        final Level level;
        final String title;
        final String detail;
        final long createdAtMs;
        long updatedAtMs;
        int repeatCount;

        ToastEntry(Level level, String title, String detail, long nowMs) {
            this.level = level;
            this.title = title;
            this.detail = detail;
            this.createdAtMs = nowMs;
            this.updatedAtMs = nowMs;
            this.repeatCount = 1;
        }

        boolean matches(Level otherLevel, String otherTitle, String otherDetail) {
            return level == otherLevel
                    && Objects.equals(title, otherTitle)
                    && Objects.equals(detail, otherDetail);
        }

        boolean isExpired(long nowMs) {
            return nowMs - updatedAtMs >= TOAST_DURATION_MS;
        }
    }

    private static ActivationEvent activation;
    private static final List<ToastEntry> TOASTS = new ArrayList<>();

    private ModNotificationHud() { }

    private static long monotonicMs() {
        return System.nanoTime() / 1_000_000L;
    }

    public static void clearForTest() {
        synchronized (LOCK) {
            activation = null;
            TOASTS.clear();
        }
    }

    public static void notifyActivation(boolean active, boolean emergencyAbort, String detail) {
        notifyActivation(active, emergencyAbort, detail, monotonicMs());
    }

    public static void notifyActivation(boolean active, boolean emergencyAbort, String detail, long nowMs) {
        String cleanDetail = cleanLine(detail);
        synchronized (LOCK) {
            activation = new ActivationEvent(active, emergencyAbort, cleanDetail, nowMs);
        }
    }

    public static void pushToast(Level level, String title, String detail) {
        pushToast(level, title, detail, monotonicMs());
    }

    public static void pushToast(Level level, String title, String detail, long nowMs) {
        Level safeLevel = level == null ? Level.INFO : level;
        String safeTitle = cleanLine(title);
        if (safeTitle.isEmpty()) safeTitle = "Notification";
        String safeDetail = cleanLine(detail);
        synchronized (LOCK) {
            pruneLocked(nowMs);
            for (ToastEntry entry : TOASTS) {
                if (entry.matches(safeLevel, safeTitle, safeDetail)
                        && (nowMs - entry.updatedAtMs) <= DEDUP_WINDOW_MS) {
                    entry.updatedAtMs = nowMs;
                    entry.repeatCount = Math.min(99, entry.repeatCount + 1);
                    return;
                }
            }
            TOASTS.addFirst(new ToastEntry(safeLevel, safeTitle, safeDetail, nowMs));
            while (TOASTS.size() > MAX_TOASTS) {
                TOASTS.removeLast();
            }
        }
    }

    public static boolean isActivationVisible(long nowMs) {
        synchronized (LOCK) {
            return activation != null && (nowMs - activation.triggeredAtMs()) < BANNER_DURATION_MS && nowMs >= activation.triggeredAtMs();
        }
    }

    public static String lastActivationTitle(long nowMs) {
        synchronized (LOCK) {
            if (activation == null || nowMs < activation.triggeredAtMs()
                    || (nowMs - activation.triggeredAtMs()) >= BANNER_DURATION_MS) {
                return null;
            }
            return activation.title();
        }
    }

    public static int activeToastCount(long nowMs) {
        synchronized (LOCK) {
            pruneLocked(nowMs);
            return TOASTS.size();
        }
    }

    public static int computeToastAnchorX(int screenW, int toastW, int hudX, int hudW) {
        int safeToastW = Math.max(1, Math.min(toastW, Math.max(1, screenW - 24)));
        int rightX = Math.max(12, screenW - safeToastW - 12);
        int leftX = 12;
        if (hudW <= 0) {
            return rightX;
        }
        int hudLeft = hudX - 8;
        int hudRight = hudX + hudW + 8;
        boolean rightOverlaps = rightX < hudRight && (rightX + safeToastW) > hudLeft;
        boolean leftOverlaps = leftX < hudRight && (leftX + safeToastW) > hudLeft;
        if (rightOverlaps && !leftOverlaps) {
            return leftX;
        }
        if (rightOverlaps && (hudX + hudW / 2) > (screenW / 2)) {
            return leftX;
        }
        return rightX;
    }

    public static void draw(GuiGraphicsExtractor graphics, Font font) {
        drawAt(graphics, font, monotonicMs());
    }

    public static void drawAt(GuiGraphicsExtractor graphics, Font font, long nowMs) {
        if (graphics == null || font == null) return;
        int screenW = graphics.guiWidth();
        int screenH = graphics.guiHeight();
        if (screenW < 80 || screenH < 60) return;

        ActivationEvent currentActivation;
        List<ToastEntry> visibleToasts;
        synchronized (LOCK) {
            currentActivation = activation;
            if (currentActivation != null && (nowMs - currentActivation.triggeredAtMs() >= BANNER_DURATION_MS
                    || nowMs < currentActivation.triggeredAtMs())) {
                currentActivation = null;
                activation = null;
            }
            pruneLocked(nowMs);
            visibleToasts = TOASTS.isEmpty() ? List.of() : copyToastsLocked();
        }

        boolean bannerDrawn = false;
        if (currentActivation != null) {
            bannerDrawn = drawActivationCapsule(graphics, font, screenW, screenH, currentActivation, nowMs);
        }
        if (!visibleToasts.isEmpty()) {
            drawToastStack(graphics, font, screenW, screenH, bannerDrawn, visibleToasts, nowMs);
        }
    }

    private static boolean drawActivationCapsule(
            GuiGraphicsExtractor graphics,
            Font font,
            int screenW,
            int screenH,
            ActivationEvent event,
            long nowMs) {
        long elapsed = nowMs - event.triggeredAtMs();
        if (elapsed < 0 || elapsed >= BANNER_DURATION_MS) return false;

        double slideIn = elapsed < 260L ? HumanAimEngine.minimumJerk(elapsed / 260.0) : 1.0;
        double fadeOut = elapsed > BANNER_DURATION_MS - 360L
                ? 1.0 - HumanAimEngine.minimumJerk((elapsed - (BANNER_DURATION_MS - 360L)) / 360.0)
                : 1.0;
        double visibility = Math.clamp(slideIn * fadeOut, 0.0, 1.0);
        int bgAlpha = (int) Math.round(238.0 * visibility);
        int textAlpha = (int) Math.round(255.0 * visibility);
        if (textAlpha < 12) return false;

        String title = event.title();
        String detail = event.detail();
        boolean hasDetail = detail != null && !detail.isBlank();
        int maxAllowedW = Math.max(120, screenW - 20);
        int contentW = Math.max(font.width(title), hasDetail ? font.width(detail) : 0);
        int boxW = Math.clamp(contentW + 28, 176, Math.min(280, maxAllowedW));
        int boxH = hasDetail ? 36 : 24;
        int targetY = Math.min(12, Math.max(4, screenH - boxH - 10));
        int x = Math.clamp((screenW - boxW) / 2, 10, Math.max(10, screenW - boxW - 10));
        int y = (int) Math.round(-boxH + (targetY + boxH) * slideIn);
        if (y + boxH <= 0) return false;

        int accent = withAlpha(event.accentColor(), textAlpha);
        int bgColor = withAlpha(BACKDROP_RGB, bgAlpha);
        int headerBg = withAlpha(ELEVATED_RGB, bgAlpha);
        int borderColor = withAlpha(BORDER_RGB, bgAlpha);
        int trackColor = withAlpha(TRACK_RGB, bgAlpha);

        graphics.fill(x, y, x + boxW, y + boxH, bgColor);
        graphics.fill(x + 1, y + 1, x + boxW - 1, y + 14, headerBg);
        graphics.outline(x, y, boxW, boxH, borderColor);
        graphics.fill(x, y, x + 3, y + boxH, accent);
        graphics.fill(x + 3, y, x + boxW, y + 1, withAlpha(event.accentColor(), (int) Math.round(textAlpha * 0.65)));

        String clippedTitle = font.plainSubstrByWidth(title, Math.max(20, boxW - 16));
        int titleX = x + 3 + Math.max(6, (boxW - 3 - font.width(clippedTitle)) / 2);
        graphics.text(font, clippedTitle, titleX, y + (hasDetail ? 6 : 8), accent, false);

        if (hasDetail) {
            String clippedDetail = font.plainSubstrByWidth(detail, Math.max(20, boxW - 18));
            int detailX = x + 3 + Math.max(6, (boxW - 3 - font.width(clippedDetail)) / 2);
            graphics.text(font, clippedDetail, detailX, y + 19, withAlpha(SECONDARY_TEXT_RGB, textAlpha), false);
        }

        double remaining = Math.clamp(1.0 - (elapsed / (double) BANNER_DURATION_MS), 0.0, 1.0);
        int progressW = (int) Math.round((boxW - 6) * remaining);
        graphics.fill(x + 3, y + boxH - 2, x + boxW - 1, y + boxH - 1, trackColor);
        if (progressW > 0) {
            graphics.fill(x + 3, y + boxH - 2, x + 3 + progressW, y + boxH - 1, accent);
        }
        return true;
    }

    private static void drawToastStack(
            GuiGraphicsExtractor graphics,
            Font font,
            int screenW,
            int screenH,
            boolean bannerDrawn,
            List<ToastEntry> toasts,
            long nowMs) {
        ModConfig cfg = ModConfig.getInstance();
        int hudW = cfg.renderObserverHud ? Math.round(ObserverHud.WIDTH * (float) Math.clamp(cfg.hudScale, 0.35, 1.50)) : 0;
        int toastW = Math.min(232, Math.max(152, screenW - 24));
        int anchorX = computeToastAnchorX(screenW, toastW, cfg.hudX, hudW);
        int curY = (bannerDrawn && screenW < 640) ? 56 : 12;

        for (ToastEntry toast : toasts) {
            long age = nowMs - toast.updatedAtMs;
            if (age < 0 || age >= TOAST_DURATION_MS) continue;
            double slideIn = age < 220L ? HumanAimEngine.minimumJerk(age / 220.0) : 1.0;
            double fadeOut = age > TOAST_DURATION_MS - 320L
                    ? 1.0 - HumanAimEngine.minimumJerk((age - (TOAST_DURATION_MS - 320L)) / 320.0)
                    : 1.0;
            double visibility = Math.clamp(slideIn * fadeOut, 0.0, 1.0);
            int bgAlpha = (int) Math.round(234.0 * visibility);
            int textAlpha = (int) Math.round(255.0 * visibility);
            if (textAlpha < 12) continue;

            boolean hasDetail = toast.detail != null && !toast.detail.isBlank();
            int cardH = hasDetail ? 32 : 22;
            if (curY + cardH > screenH - 10) break;

            boolean onRight = anchorX >= screenW / 2;
            int slideOffset = (int) Math.round((1.0 - slideIn) * (onRight ? 18.0 : -18.0));
            int cardX = Math.clamp(anchorX + slideOffset, 8, Math.max(8, screenW - toastW - 8));

            int accent = withAlpha(toast.level.accentColor(), textAlpha);
            int bgColor = withAlpha(BACKDROP_RGB, bgAlpha);
            int borderColor = withAlpha(BORDER_RGB, bgAlpha);
            int titleColor = withAlpha(PRIMARY_TEXT_RGB, textAlpha);
            int detailColor = withAlpha(SECONDARY_TEXT_RGB, textAlpha);

            graphics.fill(cardX, curY, cardX + toastW, curY + cardH, bgColor);
            graphics.outline(cardX, curY, toastW, cardH, borderColor);
            graphics.fill(cardX, curY, cardX + 3, curY + cardH, accent);

            String badge = toast.level.badge();
            graphics.text(font, badge, cardX + 7, curY + 5, accent, false);
            int badgeW = font.width(badge) + 5;
            String titleStr = toast.repeatCount > 1 ? toast.title + " (x" + toast.repeatCount + ")" : toast.title;
            String clippedTitle = font.plainSubstrByWidth(titleStr, Math.max(20, toastW - 12 - badgeW));
            graphics.text(font, clippedTitle, cardX + 7 + badgeW, curY + 5, titleColor, false);

            if (hasDetail) {
                String clippedDetail = font.plainSubstrByWidth(toast.detail, Math.max(20, toastW - 14));
                graphics.text(font, clippedDetail, cardX + 7, curY + 17, detailColor, false);
            }

            double remaining = Math.clamp(1.0 - (age / (double) TOAST_DURATION_MS), 0.0, 1.0);
            int barW = (int) Math.round((toastW - 5) * remaining);
            graphics.fill(cardX + 3, curY + cardH - 2, cardX + toastW - 1, curY + cardH - 1, withAlpha(TRACK_RGB, bgAlpha));
            if (barW > 0) {
                graphics.fill(cardX + 3, curY + cardH - 2, cardX + 3 + barW, curY + cardH - 1, accent);
            }

            curY += cardH + 6;
        }
    }

    private static void pruneLocked(long nowMs) {
        Iterator<ToastEntry> it = TOASTS.iterator();
        while (it.hasNext()) {
            ToastEntry entry = it.next();
            if (entry.isExpired(nowMs) || nowMs < entry.updatedAtMs) {
                it.remove();
            }
        }
    }

    private static List<ToastEntry> copyToastsLocked() {
        List<ToastEntry> copy = new ArrayList<>(TOASTS.size());
        for (ToastEntry e : TOASTS) {
            ToastEntry c = new ToastEntry(e.level, e.title, e.detail, e.createdAtMs);
            c.updatedAtMs = e.updatedAtMs;
            c.repeatCount = e.repeatCount;
            copy.add(c);
        }
        return copy;
    }

    private static int withAlpha(int argb, int alpha) {
        int a = Math.clamp(alpha, 0, 255);
        return (a << 24) | (argb & 0x00FFFFFF);
    }

    private static String cleanLine(String raw) {
        if (raw == null) return "";
        String cleaned = raw.replace('\n', ' ').replace('\r', ' ').strip();
        if (cleaned.startsWith("autoVoidgloom:")) {
            cleaned = cleaned.substring("autoVoidgloom:".length()).strip();
        }
        return cleaned;
    }
}
