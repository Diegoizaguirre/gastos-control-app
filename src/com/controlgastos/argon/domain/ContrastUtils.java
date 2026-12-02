package com.controlgastos.argon.domain;

/**
 * Exact WCAG 2.1 relative luminance and contrast ratio calculator (Phase 7 — v2.2.0).
 * Pure Java (no Android dependency) so all Light and Dark palette pairs are verified
 * programmatically during JVM unit testing.
 */
public final class ContrastUtils {

    public static final double WCAG_AA_NORMAL_TEXT = 4.5;
    public static final double WCAG_AA_LARGE_OR_GRAPHIC = 3.0;
    public static final double WCAG_AAA_NORMAL_TEXT = 7.0;

    private ContrastUtils() {}

    /**
     * Parses a #RRGGBB or #AARRGGBB hex color string into 24-bit RGB int (0xRRGGBB).
     */
    public static int parseHexRgb(String hex) {
        if (hex == null) {
            throw new IllegalArgumentException("Color hex nulo.");
        }
        String clean = hex.trim();
        if (clean.startsWith("#")) {
            clean = clean.substring(1);
        }
        if (clean.length() == 8) {
            clean = clean.substring(2); // strip alpha channel
        }
        if (clean.length() != 6) {
            throw new IllegalArgumentException("Color hex inválido: " + hex);
        }
        return Integer.parseInt(clean, 16);
    }

    /**
     * Computes WCAG 2.1 relative luminance L in [0.0, 1.0].
     */
    public static double relativeLuminance(int rgb) {
        double r = linearizeChannel(((rgb >> 16) & 0xFF) / 255.0);
        double g = linearizeChannel(((rgb >> 8) & 0xFF) / 255.0);
        double b = linearizeChannel((rgb & 0xFF) / 255.0);
        return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    }

    private static double linearizeChannel(double c) {
        if (c <= 0.03928) {
            return c / 12.92;
        }
        return Math.pow((c + 0.055) / 1.055, 2.4);
    }

    /**
     * Computes WCAG 2.1 contrast ratio in [1.0, 21.0].
     */
    public static double contrastRatio(String foregroundHex, String backgroundHex) {
        double l1 = relativeLuminance(parseHexRgb(foregroundHex));
        double l2 = relativeLuminance(parseHexRgb(backgroundHex));
        double lighter = Math.max(l1, l2);
        double darker = Math.min(l1, l2);
        return (lighter + 0.05) / (darker + 0.05);
    }

    public static boolean meetsAaNormalText(String foregroundHex, String backgroundHex) {
        return contrastRatio(foregroundHex, backgroundHex) >= WCAG_AA_NORMAL_TEXT;
    }

    public static boolean meetsAaLargeOrGraphic(String foregroundHex, String backgroundHex) {
        return contrastRatio(foregroundHex, backgroundHex) >= WCAG_AA_LARGE_OR_GRAPHIC;
    }

    public static boolean meetsAaaNormalText(String foregroundHex, String backgroundHex) {
        return contrastRatio(foregroundHex, backgroundHex) >= WCAG_AAA_NORMAL_TEXT;
    }
}
