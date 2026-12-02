package com.controlgastos.argon;

import com.controlgastos.argon.domain.ContrastUtils;

import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Locale;

/**
 * Phase 7 Verification Suite — Argon Visual System WCAG 2.1 Contrast,
 * Argon Atomic Icon Assets, Dark Mode Tokens & Manifest Guardrails (v2.2.0).
 */
public class Phase7TestSuite {

    private static int passed = 0;
    private static int failed = 0;

    private static void assertTrue(String name, boolean cond) {
        if (cond) {
            passed++;
            System.out.println("  [PASS] " + name);
        } else {
            failed++;
            System.err.println("  [FAIL] " + name);
        }
    }

    private static void assertContrastAa(String name, String fg, String bg) {
        double ratio = ContrastUtils.contrastRatio(fg, bg);
        assertTrue(String.format(Locale.US, "%s (%s sobre %s = %.2f:1 >= 4.50)", name, fg, bg, ratio),
                ContrastUtils.meetsAaNormalText(fg, bg));
    }

    private static void assertContrastGraphic(String name, String fg, String bg) {
        double ratio = ContrastUtils.contrastRatio(fg, bg);
        assertTrue(String.format(Locale.US, "%s (%s sobre %s = %.2f:1 >= 3.00)", name, fg, bg, ratio),
                ContrastUtils.meetsAaLargeOrGraphic(fg, bg));
    }

    public static void main(String[] args) throws Exception {
        System.out.println("=== EJECUTANDO SUITE DE PRUEBAS UNITARIAS FASE 7 (v2.2.0) ===");

        testLightPaletteContrast();
        testDarkPaletteContrast();
        testArgonAtomicIconResources();
        testManifestAndOfflineSecurityGuardrails();

        System.out.println("=============================================================");
        System.out.println("RESULTADO FASE 7: " + passed + " pruebas exitosas, " + failed + " fallidas.");
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static void testLightPaletteContrast() {
        System.out.println("\n--- 7.1 Validación WCAG 2.1 — Paleta Clara Argon ---");
        assertContrastAa("Blanco sobre primario #7357E8", "#FFFFFF", "#7357E8");
        assertContrastAa("Blanco sobre primario profundo #5540B8", "#FFFFFF", "#5540B8");
        assertContrastAa("Primario profundo sobre superficie secundaria", "#5540B8", "#EDE9FE");
        assertContrastAa("Texto principal sobre superficie blanca", "#20243A", "#FFFFFF");
        assertContrastAa("Texto principal sobre fondo claro", "#20243A", "#F7F7FC");
        assertContrastAa("Texto principal sobre superficie secundaria", "#20243A", "#EDE9FE");
        assertContrastAa("Texto secundario sobre superficie blanca", "#62697D", "#FFFFFF");
        assertContrastAa("Texto secundario sobre fondo claro", "#62697D", "#F7F7FC");
        assertContrastAa("Texto secundario sobre superficie secundaria", "#62697D", "#EDE9FE");
        assertContrastAa("Ingreso sobre superficie blanca", "#16835D", "#FFFFFF");
        assertContrastAa("Blanco sobre botón de ingreso", "#FFFFFF", "#16835D");
        assertContrastAa("Gasto sobre superficie blanca", "#C53D52", "#FFFFFF");
        assertContrastAa("Blanco sobre botón de gasto", "#FFFFFF", "#C53D52");
        assertContrastAa("Texto oscuro sobre ámbar recompensa", "#20243A", "#F4B740");
        assertTrue("Contraste insuficiente detectado: blanco sobre ámbar #F4B740 (< 3.0:1)",
                !ContrastUtils.meetsAaLargeOrGraphic("#FFFFFF", "#F4B740"));
        assertContrastGraphic("Info gráfico #3975D5 sobre blanco (>= 3.0)", "#3975D5", "#FFFFFF");
        assertContrastAa("Info texto normal #2B5DB0 sobre blanco (>= 4.5)", "#2B5DB0", "#FFFFFF");
        assertContrastAa("Info texto normal #2B5DB0 sobre fondo claro", "#2B5DB0", "#F7F7FC");
    }

    private static void testDarkPaletteContrast() {
        System.out.println("\n--- 7.2 Validación WCAG 2.1 — Paleta Oscura Argon ---");
        assertContrastAa("Texto principal oscuro sobre fondo #10121C", "#F1F2FA", "#10121C");
        assertContrastAa("Texto principal oscuro sobre superficie #1C2030", "#F1F2FA", "#1C2030");
        assertContrastAa("Texto principal oscuro sobre superficie sec #282D40", "#F1F2FA", "#282D40");
        assertContrastAa("Texto secundario oscuro sobre fondo", "#AAB0C4", "#10121C");
        assertContrastAa("Texto secundario oscuro sobre superficie", "#AAB0C4", "#1C2030");
        assertContrastAa("Texto secundario oscuro sobre superficie sec", "#AAB0C4", "#282D40");
        assertContrastAa("Primario oscuro #A995FF sobre fondo", "#A995FF", "#10121C");
        assertContrastAa("Primario oscuro #A995FF sobre superficie", "#A995FF", "#1C2030");
        assertContrastAa("Ingreso oscuro #51D9A2 sobre superficie", "#51D9A2", "#1C2030");
        assertContrastAa("Gasto oscuro #FF8294 sobre superficie", "#FF8294", "#1C2030");
        assertContrastAa("Info oscuro #91B8FF sobre superficie", "#91B8FF", "#1C2030");
        assertContrastAa("Botón primario oscuro #6246D8 con texto blanco", "#FFFFFF", "#6246D8");
        assertContrastAa("Sombra/presionado primario oscuro #4630A8 con texto blanco", "#FFFFFF", "#4630A8");
        assertContrastAa("Cuerpo oscuro #D5D9EA sobre superficie #1C2030", "#D5D9EA", "#1C2030");
        assertContrastAa("Alerta oscuro #F4B740 sobre superficie #1C2030", "#F4B740", "#1C2030");
        assertContrastAa("Texto oscuro sobre recompensa ámbar en modo oscuro", "#20243A", "#F4B740");
    }

    private static void testArgonAtomicIconResources() throws Exception {
        System.out.println("\n--- 7.3 Verificación de Recursos de Icono Argon Atomic ---");
        checkPngDimensions("mipmap-mdpi (48x48)", "res/mipmap-mdpi/ic_launcher_argon.png", 48, 48);
        checkPngDimensions("mipmap-hdpi (72x72)", "res/mipmap-hdpi/ic_launcher_argon.png", 72, 72);
        checkPngDimensions("mipmap-xhdpi (96x96)", "res/mipmap-xhdpi/ic_launcher_argon.png", 96, 96);
        checkPngDimensions("mipmap-xxhdpi (144x144)", "res/mipmap-xxhdpi/ic_launcher_argon.png", 144, 144);
        checkPngDimensions("mipmap-xxxhdpi (192x192)", "res/mipmap-xxxhdpi/ic_launcher_argon.png", 192, 192);
        checkPngDimensions("Publicación 512x512", "assets/store/ic_launcher_argon_512.png", 512, 512);

        String fgXml = readText("res/drawable/ic_launcher_argon_foreground.xml");
        String bgXml = readText("res/drawable/ic_launcher_argon_background.xml");
        String monoXml = readText("res/drawable/ic_launcher_argon_monochrome.xml");

        assertTrue("Foreground vector usa lienzo 108dp", fgXml.contains("android:width=\"108dp\"") && fgXml.contains("android:viewportWidth=\"108\""));
        assertTrue("Background vector cubre todo el lienzo opaco 108x108", bgXml.contains("M0,0 H108 V108 H0 Z"));
        assertTrue("Monochrome vector presente para Android 13+", monoXml.contains("android:viewportWidth=\"108\""));
        assertTrue("Plantilla adaptive-icon v26 lista", new File("assets/adaptive_icon_v26/ic_launcher_argon.xml").isFile());
        assertTrue("Plantilla adaptive-icon v33 lista", new File("assets/adaptive_icon_v33/ic_launcher_argon.xml").isFile());
        assertTrue("Paleta values-night/colors.xml presente", new File("res/values-night/colors.xml").isFile());
    }

    private static void testManifestAndOfflineSecurityGuardrails() throws Exception {
        System.out.println("\n--- 7.4 Manifiesto, Icono Mipmap, Versión y Reglas Offline ---");
        String manifest = readText("AndroidManifest.xml");
        assertTrue("Manifiesto conserva paquete com.controlgastos.argon", manifest.contains("package=\"com.controlgastos.argon\""));
        int verCode = extractVersionCode(manifest);
        assertTrue("Manifiesto usa versionCode >= 12 (" + verCode + ")", verCode >= 12);
        assertTrue("Manifiesto usa versionName >= 2.2.0", manifest.contains("android:versionName=\"2.") || manifest.contains("android:versionName=\"3."));
        assertTrue("Manifiesto apunta a @mipmap/ic_launcher_argon", manifest.contains("android:icon=\"@mipmap/ic_launcher_argon\""));
        assertTrue("Manifiesto mantiene allowBackup=false", manifest.contains("android:allowBackup=\"false\""));
        assertTrue("Manifiesto conserva minSdkVersion=21", manifest.contains("android:minSdkVersion=\"21\""));
        assertTrue("Manifiesto NO solicita permiso INTERNET (100% offline)", !manifest.contains("android.permission.INTERNET"));
    }

    private static void checkPngDimensions(String label, String path, int expectedW, int expectedH) throws Exception {
        File f = new File(path);
        assertTrue(label + " existe", f.isFile() && f.length() > 100);
        if (!f.isFile()) return;
        DataInputStream dis = new DataInputStream(new FileInputStream(f));
        try {
            long sig = dis.readLong();
            assertTrue(label + " firma PNG válida", sig == 0x89504E470D0A1A0AL);
            dis.readInt(); // IHDR length
            int ihdr = dis.readInt();
            assertTrue(label + " bloque IHDR presente", ihdr == 0x49484452);
            int w = dis.readInt();
            int h = dis.readInt();
            assertTrue(label + " dimensiones exactas " + w + "x" + h, w == expectedW && h == expectedH);
        } finally {
            dis.close();
        }
    }

    private static String readText(String path) throws Exception {
        return new String(Files.readAllBytes(new File(path).toPath()), StandardCharsets.UTF_8);
    }

    private static int extractVersionCode(String manifest) {
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("android:versionCode=\"(\\d+)\"")
                .matcher(manifest);
        return m.find() ? Integer.parseInt(m.group(1)) : -1;
    }
}
