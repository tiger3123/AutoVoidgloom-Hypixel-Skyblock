package local.voidgloom.gui;

import com.mojang.blaze3d.platform.InputConstants;
import local.voidgloom.config.ModConfig;
import local.voidgloom.fabric.ObserverHud;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.Locale;

/** Interactive drag-and-resize editor for the autoVoidgloom Observer HUD. */
public final class HudEditScreen extends Screen {
    private static final Logger LOGGER = LoggerFactory.getLogger("autovoidgloom/hud-edit");
    private static final int DEFAULT_HUD_X = 6;
    private static final int DEFAULT_HUD_Y = 6;
    private static final double DEFAULT_HUD_SCALE = 0.65;
    private static final int SNAP_THRESHOLD_PX = 7;

    private final Screen parent;
    private final ModConfig cfg = ModConfig.getInstance();
    private boolean dragging;
    private boolean snappedX;
    private boolean snappedY;
    private double dragOffsetX;
    private double dragOffsetY;

    public HudEditScreen(Screen parent) {
        super(Component.literal("Edit Voidgloom HUD"));
        this.parent = parent;
        cfg.normalize();
    }

    public static int[] clampPosition(int x, int y, int boxWidth, int boxHeight, int viewportWidth, int viewportHeight) {
        int maxX = Math.max(0, viewportWidth - Math.max(1, boxWidth));
        int maxY = Math.max(0, viewportHeight - Math.max(1, boxHeight));
        return new int[] { Math.clamp(x, 0, maxX), Math.clamp(y, 0, maxY) };
    }

    public static double stepScale(double current, double delta) {
        double base = Double.isFinite(current) ? current : DEFAULT_HUD_SCALE;
        double stepped = Math.round((base + delta) * 20.0) / 20.0;
        return Math.clamp(stepped, 0.35, 1.50);
    }

    @Override
    protected void init() {
        clearWidgets();
        int buttonY = Math.max(24, height - 30);
        int gap = 6;
        int smallW = 68;
        int doneW = 92;
        int totalW = smallW * 3 + doneW + gap * 3;
        int startX = (width - totalW) / 2;

        addRenderableWidget(Button.builder(Component.literal("Scale -"), btn -> adjustScale(-0.05))
                .bounds(startX, buttonY, smallW, 20)
                .build());
        addRenderableWidget(Button.builder(Component.literal("Scale +"), btn -> adjustScale(0.05))
                .bounds(startX + (smallW + gap), buttonY, smallW, 20)
                .build());
        addRenderableWidget(Button.builder(Component.literal("Reset"), btn -> {
                    cfg.hudX = DEFAULT_HUD_X;
                    cfg.hudY = DEFAULT_HUD_Y;
                    cfg.hudScale = DEFAULT_HUD_SCALE;
                    cfg.normalize();
                })
                .bounds(startX + (smallW + gap) * 2, buttonY, smallW, 20)
                .build());
        Button doneBtn = Button.builder(Component.literal("Done").withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD), btn -> saveAndClose())
                .bounds(startX + (smallW + gap) * 3, buttonY, doneW, 20)
                .build();
        addRenderableWidget(doneBtn);
        setInitialFocus(doneBtn);
    }

    private void adjustScale(double delta) {
        cfg.hudScale = stepScale(cfg.hudScale, delta);
        syncClampedPosition();
    }

    private void syncClampedPosition() {
        var placement = ObserverHud.previewPlacement(width, height, cfg.hudX, cfg.hudY, cfg.hudScale);
        cfg.hudX = placement.x();
        cfg.hudY = placement.y();
        cfg.normalize();
    }

    private ObserverHud.Placement currentPlacement() {
        return ObserverHud.previewPlacement(width, height, cfg.hudX, cfg.hudY, cfg.hudScale);
    }

    private boolean isShiftDown() {
        return minecraft != null && minecraft.getWindow() != null
                && (InputConstants.isKeyDown(minecraft.getWindow(), GLFW.GLFW_KEY_LEFT_SHIFT)
                        || InputConstants.isKeyDown(minecraft.getWindow(), GLFW.GLFW_KEY_RIGHT_SHIFT));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, width, height, 0x700B0E17);

        // Safe-area margin guide & viewport centerlines
        int inset = 12;
        if (width > inset * 4 && height > inset * 4) {
            graphics.outline(inset, inset, width - inset * 2, height - inset * 2, 0x3036405A);
        }
        int cx = width / 2;
        int cy = height / 2;
        graphics.fill(cx, 8, cx + 1, height - 8, (dragging && snappedX) ? 0xAA00F5D4 : 0x263A435E);
        graphics.fill(8, cy, width - 8, cy + 1, (dragging && snappedY) ? 0xAA00F5D4 : 0x263A435E);

        var placement = currentPlacement();
        int boxW = Math.max(24, Math.round(ObserverHud.WIDTH * placement.scale()));
        int boxH = Math.max(24, Math.round(ObserverHud.previewContentHeight() * placement.scale()));
        int x1 = placement.x();
        int y1 = placement.y();
        boolean hovered = mouseX >= x1 && mouseX <= x1 + boxW && mouseY >= y1 && mouseY <= y1 + boxH;

        ObserverHud.drawPreview(graphics, font, cfg.hudX, cfg.hudY, cfg.hudScale);

        int borderColor = (dragging || hovered) ? 0xFF00F5D4 : 0xCCBF91FF;
        graphics.outline(x1 - 1, y1 - 1, boxW + 2, boxH + 2, borderColor);
        drawHandle(graphics, x1 - 2, y1 - 2, borderColor);
        drawHandle(graphics, x1 + boxW - 2, y1 - 2, borderColor);
        drawHandle(graphics, x1 - 2, y1 + boxH - 2, borderColor);
        drawHandle(graphics, x1 + boxW - 2, y1 + boxH - 2, borderColor);

        String help = "Drag HUD to move  |  Wheel or -/+ resize  |  Arrows nudge  |  Shift disables snap";
        String snapTag = isShiftDown() ? "FREE" : "SNAP";
        String info = String.format(Locale.ROOT, "X:%d  Y:%d   Scale: %.2fx (%.2fx)   [%s]",
                cfg.hudX, cfg.hudY, cfg.hudScale, placement.scale(), snapTag);
        int bannerW = Math.min(width - 16, Math.max(font.width(help), font.width(info)) + 24);
        int bannerX = (width - bannerW) / 2;
        int bannerY = Math.max(6, height - 64);
        graphics.fill(bannerX, bannerY, bannerX + bannerW, bannerY + 28, 0xEB0B0E17);
        graphics.outline(bannerX, bannerY, bannerW, 28, 0xFF2B3247);
        graphics.fill(bannerX, bannerY, bannerX + 2, bannerY + 28, 0xFF00F5D4);
        graphics.centeredText(font, help, width / 2, bannerY + 4, 0xFFEAECEF);
        graphics.centeredText(font, info, width / 2, bannerY + 16, 0xFF00F5D4);

        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
    }

    private static void drawHandle(GuiGraphicsExtractor graphics, int x, int y, int color) {
        graphics.fill(x, y, x + 4, y + 4, color);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (super.mouseClicked(event, doubled)) {
            return true;
        }
        if (event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            var placement = currentPlacement();
            int boxW = Math.max(24, Math.round(ObserverHud.WIDTH * placement.scale()));
            int boxH = Math.max(24, Math.round(ObserverHud.previewContentHeight() * placement.scale()));
            if (event.x() >= placement.x() && event.x() <= placement.x() + boxW
                    && event.y() >= placement.y() && event.y() <= placement.y() + boxH) {
                dragging = true;
                snappedX = false;
                snappedY = false;
                dragOffsetX = event.x() - placement.x();
                dragOffsetY = event.y() - placement.y();
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (dragging && event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            var placement = currentPlacement();
            int boxW = Math.max(24, Math.round(ObserverHud.WIDTH * placement.scale()));
            int boxH = Math.max(24, Math.round(ObserverHud.previewContentHeight() * placement.scale()));
            int rawX = (int) Math.round(event.x() - dragOffsetX);
            int rawY = (int) Math.round(event.y() - dragOffsetY);
            snappedX = false;
            snappedY = false;
            if (!isShiftDown()) {
                int centerX = (width - boxW) / 2;
                int rightMarginX = Math.max(0, width - boxW - 12);
                if (Math.abs(rawX - 6) <= SNAP_THRESHOLD_PX) { rawX = 6; snappedX = true; }
                else if (Math.abs(rawX - 12) <= SNAP_THRESHOLD_PX) { rawX = 12; snappedX = true; }
                else if (Math.abs(rawX - centerX) <= SNAP_THRESHOLD_PX) { rawX = centerX; snappedX = true; }
                else if (Math.abs(rawX - rightMarginX) <= SNAP_THRESHOLD_PX) { rawX = rightMarginX; snappedX = true; }

                int centerY = (height - boxH) / 2;
                int bottomMarginY = Math.max(0, height - boxH - 12);
                if (Math.abs(rawY - 6) <= SNAP_THRESHOLD_PX) { rawY = 6; snappedY = true; }
                else if (Math.abs(rawY - 12) <= SNAP_THRESHOLD_PX) { rawY = 12; snappedY = true; }
                else if (Math.abs(rawY - centerY) <= SNAP_THRESHOLD_PX) { rawY = centerY; snappedY = true; }
                else if (Math.abs(rawY - bottomMarginY) <= SNAP_THRESHOLD_PX) { rawY = bottomMarginY; snappedY = true; }
            }
            int[] clamped = clampPosition(rawX, rawY, boxW, boxH, width, height);
            cfg.hudX = clamped[0];
            cfg.hudY = clamped[1];
            cfg.normalize();
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (dragging) {
            dragging = false;
            snappedX = false;
            snappedY = false;
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (Math.abs(verticalAmount) > 1e-6) {
            adjustScale(verticalAmount > 0 ? 0.05 : -0.05);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == GLFW.GLFW_KEY_ESCAPE) {
            saveAndClose();
            return true;
        }
        int step = (event.modifiers() & GLFW.GLFW_MOD_SHIFT) != 0 ? 10 : 2;
        int dx = 0;
        int dy = 0;
        switch (event.key()) {
            case GLFW.GLFW_KEY_LEFT -> dx = -step;
            case GLFW.GLFW_KEY_RIGHT -> dx = step;
            case GLFW.GLFW_KEY_UP -> dy = -step;
            case GLFW.GLFW_KEY_DOWN -> dy = step;
            default -> {
                return super.keyPressed(event);
            }
        }
        var placement = currentPlacement();
        int boxW = Math.max(24, Math.round(ObserverHud.WIDTH * placement.scale()));
        int boxH = Math.max(24, Math.round(ObserverHud.previewContentHeight() * placement.scale()));
        int[] clamped = clampPosition(placement.x() + dx, placement.y() + dy, boxW, boxH, width, height);
        cfg.hudX = clamped[0];
        cfg.hudY = clamped[1];
        cfg.normalize();
        return true;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private void saveAndClose() {
        cfg.normalize();
        try {
            cfg.save();
        } catch (IOException exception) {
            LOGGER.warn("Cannot save HUD position/scale", exception);
        }
        SkyblockerConfigBridge.syncFromLive(cfg);
        if (minecraft != null && minecraft.gui != null) {
            minecraft.gui.setScreen(parent);
        }
    }

    @Override
    public void onClose() {
        saveAndClose();
    }
}
