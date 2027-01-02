package dev.frontline.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

public final class TacUi {
    // Gunmetal / olive military command palette
    public static final int BG_DEEP     = 0xEB0D1310;
    public static final int BG_PANEL    = 0xE6131B17;
    public static final int BG_CARD     = 0xCC18231D;
    public static final int BG_HEADER   = 0xF2101713;
    public static final int BORDER_DIM  = 0xFF2B3B31;
    public static final int BORDER_MID  = 0xFF3E5648;
    public static final int TEXT_MAIN   = 0xFFE6EFE9;
    public static final int TEXT_MUTED  = 0xFF8FA397;
    public static final int ACCENT_OK   = 0xFF10B981;
    public static final int ACCENT_WARN = 0xFFF59E0B;
    public static final int ACCENT_BAD  = 0xFFEF4444;
    public static final int ACCENT_BLUE = 0xFF3B82F6;

    private TacUi() {}

    public static int factionAccent(String factionId) {
        if (factionId == null) return ACCENT_WARN;
        return switch (factionId.toLowerCase()) {
            case "zk" -> ACCENT_BLUE;
            case "vf" -> ACCENT_BAD;
            case "sd" -> ACCENT_OK;
            default -> ACCENT_WARN;
        };
    }

    public static int withAlpha(int argb, float alpha01) {
        int a = Math.max(0, Math.min(255, Math.round(((argb >>> 24) & 0xFF) * alpha01)));
        return (a << 24) | (argb & 0x00FFFFFF);
    }

    public static float openEase(long openedAtMs) {
        float t = Math.min(1.0f, Math.max(0.0f, (System.currentTimeMillis() - openedAtMs) / 180.0f));
        return 1.0f - (1.0f - t) * (1.0f - t) * (1.0f - t);
    }

    public static void drawBackdrop(GuiGraphics g, int w, int h, float ease) {
        int bgA = Math.round(0x88 * ease);
        g.fill(0, 0, w, h, (bgA << 24) | 0x050806);
    }

    public static void drawFrame(GuiGraphics g, int x, int y, int w, int h, int accent, float ease) {
        // Outer drop shadow
        g.fill(x - 2, y - 2, x + w + 2, y + h + 2, withAlpha(0x70000000, ease));
        // Main body
        g.fill(x, y, x + w, y + h, withAlpha(BG_PANEL, ease));
        // Subtle tactical grid lines
        int gridCol = withAlpha(0x14A7F3D0, ease);
        for (int gx = x + 20; gx < x + w; gx += 20) g.fill(gx, y + 1, gx + 1, y + h - 1, gridCol);
        for (int gy = y + 20; gy < y + h; gy += 20) g.fill(x + 1, gy, x + w - 1, gy + 1, gridCol);

        // Moving CRT scanline sweep
        long now = System.currentTimeMillis();
        int scanY = y + (int) ((now / 14L) % Math.max(1, h));
        g.fill(x + 1, scanY, x + w - 1, Math.min(y + h - 1, scanY + 2), withAlpha(0x12FFFFFF, ease));
        if (scanY + 4 < y + h) {
            g.fill(x + 1, scanY + 2, x + w - 1, scanY + 4, withAlpha(0x08FFFFFF, ease));
        }

        // Thin structural border
        drawBorder(g, x, y, w, h, withAlpha(BORDER_DIM, ease));
        // Top accent rail
        g.fill(x, y, x + w, y + 2, withAlpha(accent, ease));

        // Machined tactical corner brackets
        int br = 9;
        int bc = withAlpha(accent, ease);
        g.fill(x - 1, y - 1, x + br, y + 1, bc);
        g.fill(x - 1, y - 1, x + 1, y + br, bc);
        g.fill(x + w - br, y - 1, x + w + 1, y + 1, bc);
        g.fill(x + w - 1, y - 1, x + w + 1, y + br, bc);
        g.fill(x - 1, y + h - 1, x + br, y + h + 1, bc);
        g.fill(x - 1, y + h - br, x + 1, y + h + 1, bc);
        g.fill(x + w - br, y + h - 1, x + w + 1, y + h + 1, bc);
        g.fill(x + w - 1, y + h - br, x + w + 1, y + h + 1, bc);
    }

    public static void drawBorder(GuiGraphics g, int x, int y, int w, int h, int col) {
        g.fill(x, y, x + w, y + 1, col);
        g.fill(x, y + h - 1, x + w, y + h, col);
        g.fill(x, y, x + 1, y + h, col);
        g.fill(x + w - 1, y, x + w, y + h, col);
    }

    public static void drawSignalDot(GuiGraphics g, int cx, int cy, boolean active) {
        double pulse = (Math.sin(System.currentTimeMillis() / (active ? 280.0 : 140.0)) + 1.0) * 0.5;
        int base = active ? ACCENT_OK : ACCENT_BAD;
        int haloAlpha = Math.round((active ? 70 : 110) * (float) pulse);
        int halo = (haloAlpha << 24) | (base & 0x00FFFFFF);
        g.fill(cx - 4, cy - 4, cx + 5, cy + 5, halo);
        g.fill(cx - 2, cy - 2, cx + 3, cy + 3, base);
    }

    public static void drawRadar(GuiGraphics g, int cx, int cy, int r, int accent, boolean active) {
        g.fill(cx - r, cy - r, cx + r + 1, cy + r + 1, 0xCC0A110D);
        drawBorder(g, cx - r, cy - r, r * 2 + 1, r * 2 + 1, BORDER_MID);
        // Crosshair
        g.fill(cx - r + 1, cy, cx + r, cy + 1, 0x3310B981);
        g.fill(cx, cy - r + 1, cx + 1, cy + r, 0x3310B981);
        if (!active) {
            // Static jammed X
            for (int i = -r + 3; i <= r - 3; i += 2) {
                g.fill(cx + i, cy + i, cx + i + 2, cy + i + 2, 0x99EF4444);
                g.fill(cx + i, cy - i, cx + i + 2, cy - i + 2, 0x99EF4444);
            }
            return;
        }
        // Rotating sweep ray
        double ang = (System.currentTimeMillis() % 2400L) / 2400.0 * Math.PI * 2.0;
        for (int s = 1; s <= r - 2; s++) {
            int px = cx + (int) Math.round(Math.cos(ang) * s);
            int py = cy + (int) Math.round(Math.sin(ang) * s);
            g.fill(px, py, px + 1, py + 1, accent);
            // Trailing dim pixel
            double trail = ang - 0.25;
            int tx = cx + (int) Math.round(Math.cos(trail) * s);
            int ty = cy + (int) Math.round(Math.sin(trail) * s);
            g.fill(tx, ty, tx + 1, ty + 1, withAlpha(accent, 0.35f));
        }
        // Center dot + simulated blips
        g.fill(cx - 1, cy - 1, cx + 2, cy + 2, ACCENT_OK);
        double blipPulse = (Math.sin(System.currentTimeMillis() / 360.0) + 1.0) * 0.5;
        g.fill(cx + 6, cy - 5, cx + 8, cy - 3, withAlpha(ACCENT_WARN, 0.4f + 0.6f * (float) blipPulse));
        g.fill(cx - 7, cy + 4, cx - 5, cy + 6, withAlpha(accent, 0.5f + 0.5f * (float) blipPulse));
    }

    public static void drawPips(GuiGraphics g, int x, int y, int cur, int max, int filledCol) {
        for (int i = 0; i < max; i++) {
            int px = x + i * 10;
            g.fill(px, y, px + 8, y + 4, i < cur ? filledCol : 0xFF233029);
            if (i < cur) g.fill(px, y, px + 8, y + 1, 0x44FFFFFF);
        }
    }

    public static int tierColor(int tier) {
        return switch (tier) {
            case 1 -> 0xFF9CA3AF;
            case 2 -> 0xFF38BDF8;
            case 3 -> 0xFFF59E0B;
            default -> 0xFFEF4444;
        };
    }

    public static final class TacButton extends Button {
        private final Font font;
        private final int accent;
        private final String badge;
        private final int badgeColor;
        private final String rightText;
        private float hoverLerp = 0.0f;

        public TacButton(Font font, int x, int y, int w, int h, String label, int accent,
                         String badge, int badgeColor, String rightText, OnPress onPress) {
            super(x, y, w, h, Component.literal(label), onPress, DEFAULT_NARRATION);
            this.font = font;
            this.accent = accent;
            this.badge = badge;
            this.badgeColor = badgeColor;
            this.rightText = rightText;
        }

        @Override
        public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            boolean hovered = isHovered() && active;
            hoverLerp += ((hovered ? 1.0f : 0.0f) - hoverLerp) * 0.25f;

            int bx = getX();
            int by = getY() + (hovered ? 0 : 0);
            int bw = getWidth();
            int bh = getHeight();

            int bg = !active
                    ? 0xAA101512
                    : blend(0xD81A2620, 0xF023362C, hoverLerp);
            int border = !active
                    ? 0xFF222D27
                    : blend(BORDER_MID, accent, hoverLerp * 0.85f);

            g.fill(bx, by, bx + bw, by + bh, bg);
            drawBorder(g, bx, by, bw, bh, border);

            // Left tactical indicator stripe
            int stripeCol = !active ? 0xFF374151 : (hovered ? accent : withAlpha(accent, 0.72f));
            g.fill(bx, by, bx + 3, by + bh, stripeCol);

            int textX = bx + 8;
            if (badge != null && !badge.isEmpty()) {
                int bwTag = font.width(badge) + 6;
                int tagY = by + (bh - 11) / 2;
                g.fill(textX, tagY, textX + bwTag, tagY + 11, withAlpha(badgeColor, active ? 0.28f : 0.14f));
                drawBorder(g, textX, tagY, bwTag, 11, withAlpha(badgeColor, active ? 0.85f : 0.35f));
                g.drawString(font, badge, textX + 3, tagY + 2, active ? badgeColor : 0xFF6B7280, false);
                textX += bwTag + 5;
            }

            int textCol = !active ? 0xFF64746B : (hovered ? 0xFFFFFFFF : TEXT_MAIN);
            int textY = by + (bh - 8) / 2;
            if (bh >= 24 && badge == null && rightText != null && !rightText.isEmpty()
                    && font.width(getMessage()) + font.width(rightText) > bw - 18) {
                g.drawString(font, font.plainSubstrByWidth(getMessage().getString(), bw - 15), textX, by + 3, textCol, false);
                g.drawString(font, font.plainSubstrByWidth(rightText, bw - 15), textX, by + 14,
                        active ? ACCENT_WARN : TEXT_MUTED, false);
                return;
            }
            g.drawString(font, getMessage(), textX, textY, textCol, false);

            if (rightText != null && !rightText.isEmpty()) {
                int rw = font.width(rightText);
                int rCol = !active ? 0xFF5A655F : (hovered ? 0xFFFDE68A : ACCENT_WARN);
                g.drawString(font, rightText, bx + bw - rw - 7, textY, rCol, false);
            }
        }

        private static int blend(int a, int b, float t) {
            int aa = (a >>> 24) & 0xFF, ar = (a >>> 16) & 0xFF, ag = (a >>> 8) & 0xFF, ab = a & 0xFF;
            int ba = (b >>> 24) & 0xFF, br = (b >>> 16) & 0xFF, bg = (b >>> 8) & 0xFF, bb = b & 0xFF;
            return ((Math.round(aa + (ba - aa) * t)) << 24)
                    | ((Math.round(ar + (br - ar) * t)) << 16)
                    | ((Math.round(ag + (bg - ag) * t)) << 8)
                    | (Math.round(ab + (bb - ab) * t));
        }
    }
}
