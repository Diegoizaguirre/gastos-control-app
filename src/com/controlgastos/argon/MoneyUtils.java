package com.controlgastos.argon;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/**
 * Exact decimal and minor-unit (long) monetary arithmetic.
 * Never uses binary floating-point (double/float) for financial calculations.
 */
public final class MoneyUtils {

    // Max major units allowed (~9.99 billion) to stay safely away from Long.MAX_VALUE even at scale 4
    public static final BigDecimal MAX_MAJOR_AMOUNT = new BigDecimal("9999999999.9999");
    public static final BigDecimal MAX_EXCHANGE_RATE = new BigDecimal("1000000000");
    public static final BigDecimal MIN_EXCHANGE_RATE = new BigDecimal("0.00000001");

    /**
     * Explicit decimal separator convention for user input forms (Phase 6 — P0).
     * Never used to reinterpret already-stored SQLite minor units or historical CSV exports.
     */
    public enum DecimalConvention {
        DOT_DECIMAL,   // e.g. 1,500.25 ('.' decimal, optional ',' 3-digit grouping)
        COMMA_DECIMAL  // e.g. 1.500,25 (',' decimal, optional '.' 3-digit grouping)
    }

    private MoneyUtils() {}

    public static DecimalConvention defaultConventionForLocale(Locale locale) {
        if (locale == null) return DecimalConvention.DOT_DECIMAL;
        DecimalFormatSymbols sym = DecimalFormatSymbols.getInstance(locale);
        return sym.getDecimalSeparator() == ',' ? DecimalConvention.COMMA_DECIMAL : DecimalConvention.DOT_DECIMAL;
    }

    public static DecimalConvention parseConventionSetting(String settingValue, Locale fallbackLocale) {
        if ("DOT".equalsIgnoreCase(settingValue) || "DOT_DECIMAL".equalsIgnoreCase(settingValue)) {
            return DecimalConvention.DOT_DECIMAL;
        }
        if ("COMMA".equalsIgnoreCase(settingValue) || "COMMA_DECIMAL".equalsIgnoreCase(settingValue)) {
            return DecimalConvention.COMMA_DECIMAL;
        }
        return defaultConventionForLocale(fallbackLocale);
    }

    public static String formatExampleForConvention(DecimalConvention conv, int scale) {
        int s = clampScale(scale);
        DecimalConvention eff = conv != null ? conv : DecimalConvention.DOT_DECIMAL;
        String thou = (eff == DecimalConvention.COMMA_DECIMAL) ? "." : ",";
        String dec = (eff == DecimalConvention.COMMA_DECIMAL) ? "," : ".";
        if (s == 0) {
            return "1" + thou + "500";
        }
        StringBuilder frac = new StringBuilder();
        for (int i = 0; i < s; i++) {
            frac.append(i == 0 ? '2' : (i == 1 ? '5' : '0'));
        }
        return "1" + thou + "500" + dec + frac.toString();
    }

    /**
     * Formats minor units for pre-filling editable form inputs using the user's explicit decimal convention
     * (without thousands grouping separators so editing is frictionless).
     */
    public static String formatMinorForFormInput(long minor, int scale, DecimalConvention conv) {
        String plain = formatMinorPlain(minor, scale);
        if (conv == DecimalConvention.COMMA_DECIMAL) {
            return plain.replace('.', ',');
        }
        return plain;
    }

    /**
     * Explicit-convention overload of {@link #parseDecimalStrict(String)} for user forms.
     */
    public static BigDecimal parseDecimalStrict(String raw, DecimalConvention convention) {
        return parseFormDecimalStrict(raw, convention);
    }

    public static int getDefaultScaleForCurrency(String code) {
        if (code == null) return 2;
        String upper = code.trim().toUpperCase(Locale.US);
        if ("CLP".equals(upper) || "JPY".equals(upper) || "PYG".equals(upper) || "KRW".equals(upper)) {
            return 0;
        }
        return 2;
    }

    public static int clampScale(int scale) {
        if (scale < 0) return 0;
        if (scale > 4) return 4;
        return scale;
    }

    /**
     * Explicit, non-ambiguous parser for USER FORM inputs (Phase 6 — P0).
     * Rejects ambiguous separators (such as "0,500" under DOT_DECIMAL or "0.500" under COMMA_DECIMAL,
     * mixed wrong-order separators, internal spaces, or invalid grouping) with a helpful format example.
     */
    public static BigDecimal parseFormDecimalStrict(String raw, DecimalConvention convention) {
        DecimalConvention conv = convention != null ? convention : DecimalConvention.DOT_DECIMAL;
        String example = formatExampleForConvention(conv, 2);

        if (raw == null) {
            throw new IllegalArgumentException("El monto no puede estar vacío (ej. " + example + ").");
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException("El monto no puede estar vacío (ej. " + example + ").");
        }
        // Reject internal whitespace (e.g. "1 500.25" or "12 . 5") to avoid silent ambiguity
        for (int i = 0; i < trimmed.length(); i++) {
            if (Character.isWhitespace(trimmed.charAt(i))) {
                throw new IllegalArgumentException("No uses espacios dentro del número (ej. " + example + ").");
            }
        }

        // Optional leading sign
        String sign = "";
        String body = trimmed;
        if (body.startsWith("+") || body.startsWith("-")) {
            sign = body.substring(0, 1);
            body = body.substring(1);
        }
        if (body.isEmpty()) {
            throw new IllegalArgumentException("Formato numérico inválido (ej. " + example + ").");
        }

        // Only digits, '.' and ',' allowed
        for (int i = 0; i < body.length(); i++) {
            char c = body.charAt(i);
            if (!((c >= '0' && c <= '9') || c == '.' || c == ',')) {
                throw new IllegalArgumentException("Carácter inválido '" + c + "' en el monto (ej. " + example + ").");
            }
        }

        char decSep = (conv == DecimalConvention.COMMA_DECIMAL) ? ',' : '.';
        char grpSep = (conv == DecimalConvention.COMMA_DECIMAL) ? '.' : ',';

        int decIdx = body.indexOf(decSep);
        if (decIdx >= 0 && body.indexOf(decSep, decIdx + 1) >= 0) {
            throw new IllegalArgumentException("Separador decimal repetido (ej. " + example + ").");
        }

        String intPart = (decIdx >= 0) ? body.substring(0, decIdx) : body;
        String fracPart = (decIdx >= 0) ? body.substring(decIdx + 1) : null;

        if (intPart.isEmpty()) {
            throw new IllegalArgumentException("Incluye dígitos antes del separador decimal (ej. 0" + decSep + "50).");
        }
        if (fracPart != null && fracPart.isEmpty()) {
            throw new IllegalArgumentException("Faltan dígitos decimales después de '" + decSep + "' (ej. " + example + ").");
        }
        if (fracPart != null && fracPart.indexOf(grpSep) >= 0) {
            throw new IllegalArgumentException("Separador de miles inválido después del decimal (usa " + example + ").");
        }

        // Validate integer part grouping strictly when grouping separator is present
        String normalizedInt;
        if (intPart.indexOf(grpSep) >= 0) {
            // Strict 3-digit thousands grouping: e.g. 1,500 or 12,345,678 (cannot start with 0,xxx!)
            String grpRegex = (grpSep == '.')
                    ? "^[1-9]\\d{0,2}(\\.\\d{3})+$"
                    : "^[1-9]\\d{0,2}(,\\d{3})+$";
            if (!intPart.matches(grpRegex)) {
                throw new IllegalArgumentException("Formato ambiguo o separador incorrecto '" + raw
                        + "'. Usa el formato configurado (ej. " + example + ").");
            }
            normalizedInt = intPart.replace(String.valueOf(grpSep), "");
        } else {
            if (!intPart.matches("^\\d+$")) {
                throw new IllegalArgumentException("Formato numérico inválido (ej. " + example + ").");
            }
            normalizedInt = intPart;
        }

        if (fracPart != null && !fracPart.matches("^\\d+$")) {
            throw new IllegalArgumentException("Decimales inválidos (ej. " + example + ").");
        }

        String canonical = sign + normalizedInt + (fracPart != null ? ("." + fracPart) : "");
        try {
            return new BigDecimal(canonical);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Formato numérico inválido: " + raw);
        }
    }

    /**
     * Parses a strict positive monetary amount from a user form:
     * - Enforces explicit DecimalConvention (no silent guessing of ambiguous input)
     * - Rejects excessive decimal precision beyond currency scale
     * - Rejects zero, negative, overflow, and tiny positive values that convert to 0 minor units.
     */
    public static long parseFormPositiveMajorToMinor(String raw, int scale, DecimalConvention convention) {
        int safeScale = clampScale(scale);
        BigDecimal bd = parseFormDecimalStrict(raw, convention);
        if (bd.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("El monto debe ser mayor que cero.");
        }
        if (bd.compareTo(MAX_MAJOR_AMOUNT) > 0) {
            throw new IllegalArgumentException("El monto excede el límite máximo permitido.");
        }
        BigDecimal stripped = bd.stripTrailingZeros();
        if (stripped.scale() > safeScale) {
            throw new IllegalArgumentException("Precisión excesiva: esta moneda admite máximo " + safeScale + " decimal(es).");
        }
        long minor = majorToMinor(bd, safeScale);
        if (minor <= 0L) {
            throw new IllegalArgumentException("El monto positivo es demasiado pequeño y se convierte en cero.");
        }
        return minor;
    }

    /**
     * Parses a strict non-negative (>= 0) monetary amount from a user form (e.g., initial balance, fees, limits).
     * Rejects positive values that round to zero and precision beyond the currency's scale.
     */
    public static long parseFormNonNegativeMajorToMinor(String raw, int scale, DecimalConvention convention) {
        int safeScale = clampScale(scale);
        BigDecimal bd = parseFormDecimalStrict(raw, convention);
        if (bd.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("El monto no puede ser negativo.");
        }
        if (bd.compareTo(MAX_MAJOR_AMOUNT) > 0) {
            throw new IllegalArgumentException("El monto excede el límite máximo permitido.");
        }
        BigDecimal stripped = bd.stripTrailingZeros();
        if (stripped.scale() > safeScale) {
            throw new IllegalArgumentException("Precisión excesiva: esta moneda admite máximo " + safeScale + " decimal(es).");
        }
        long minor = majorToMinor(bd, safeScale);
        if (bd.compareTo(BigDecimal.ZERO) > 0 && minor <= 0L) {
            throw new IllegalArgumentException("El monto positivo es demasiado pequeño y se convierte en cero.");
        }
        return minor;
    }

    /**
     * Parses a signed (positive, zero, or negative) monetary amount from a user form (e.g. initial asset balance).
     */
    public static long parseFormSignedMajorToMinor(String raw, int scale, DecimalConvention convention) {
        int safeScale = clampScale(scale);
        BigDecimal bd = parseFormDecimalStrict(raw, convention);
        if (bd.abs().compareTo(MAX_MAJOR_AMOUNT) > 0) {
            throw new IllegalArgumentException("El monto excede el límite máximo permitido.");
        }
        BigDecimal stripped = bd.stripTrailingZeros();
        if (stripped.scale() > safeScale) {
            throw new IllegalArgumentException("Precisión excesiva: esta moneda admite máximo " + safeScale + " decimal(es).");
        }
        long minor = majorToMinor(bd, safeScale);
        if (bd.compareTo(BigDecimal.ZERO) != 0 && minor == 0L) {
            throw new IllegalArgumentException("El importe es demasiado pequeño y se convierte en cero.");
        }
        return minor;
    }

    /**
     * Parses a positive exchange rate from a user form using explicit decimal convention.
     */
    public static BigDecimal parseFormPositiveRate(String rateStr, DecimalConvention convention) {
        BigDecimal rate = parseFormDecimalStrict(rateStr, convention);
        if (rate.compareTo(MIN_EXCHANGE_RATE) < 0 || rate.compareTo(MAX_EXCHANGE_RATE) > 0) {
            throw new IllegalArgumentException("La tasa de cambio debe ser positiva y estar dentro de un rango válido.");
        }
        return rate.stripTrailingZeros();
    }

    /**
     * Parses a serialized or general decimal string into an exact BigDecimal.
     * Kept compatible for stored values, backup migration, and legacy tests;
     * rejects ambiguous "0,500" vs invalid mixed grouping cleanly.
     */
    public static BigDecimal parseDecimalStrict(String raw) {
        if (raw == null) {
            throw new IllegalArgumentException("El monto no puede estar vacío.");
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException("El monto no puede estar vacío.");
        }
        for (int i = 0; i < trimmed.length(); i++) {
            if (Character.isWhitespace(trimmed.charAt(i))) {
                throw new IllegalArgumentException("No uses espacios dentro del monto: " + raw);
            }
        }

        int lastComma = trimmed.lastIndexOf(',');
        int lastDot = trimmed.lastIndexOf('.');
        if (lastComma >= 0 && lastDot >= 0) {
            return (lastComma > lastDot)
                    ? parseFormDecimalStrict(trimmed, DecimalConvention.COMMA_DECIMAL)
                    : parseFormDecimalStrict(trimmed, DecimalConvention.DOT_DECIMAL);
        } else if (lastComma >= 0) {
            // Single comma with exactly 3 digits after and non-zero prefix (e.g. "1,500") is ambiguous
            // unless convention is explicit; for legacy calls allow strict grouping or comma decimal
            int firstComma = trimmed.indexOf(',');
            int digitsAfter = trimmed.length() - lastComma - 1;
            if (firstComma != lastComma) {
                return parseFormDecimalStrict(trimmed, DecimalConvention.DOT_DECIMAL);
            }
            if (digitsAfter == 3 && !trimmed.startsWith("0,") && !trimmed.startsWith("-0,")) {
                return parseFormDecimalStrict(trimmed, DecimalConvention.DOT_DECIMAL);
            }
            return parseFormDecimalStrict(trimmed, DecimalConvention.COMMA_DECIMAL);
        }

        return parseFormDecimalStrict(trimmed, DecimalConvention.DOT_DECIMAL);
    }

    /**
     * Parses a positive monetary amount (> 0) and converts it to minor units (long) for the given scale.
     * Rejects positive values that round to 0 minor units.
     */
    public static long parsePositiveMajorToMinor(String raw, int scale) {
        int safeScale = clampScale(scale);
        BigDecimal bd = parseDecimalStrict(raw);
        if (bd.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("El monto debe ser mayor que cero.");
        }
        if (bd.compareTo(MAX_MAJOR_AMOUNT) > 0) {
            throw new IllegalArgumentException("El monto excede el límite máximo permitido.");
        }
        long minor = majorToMinor(bd, safeScale);
        if (minor <= 0L) {
            throw new IllegalArgumentException("El monto positivo es demasiado pequeño y se convierte en cero.");
        }
        return minor;
    }

    public static long parseNonNegativeMajorToMinor(String raw, int scale) {
        int safeScale = clampScale(scale);
        BigDecimal bd = parseDecimalStrict(raw);
        if (bd.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("El monto no puede ser negativo.");
        }
        if (bd.compareTo(MAX_MAJOR_AMOUNT) > 0) {
            throw new IllegalArgumentException("El monto excede el límite máximo permitido.");
        }
        long minor = majorToMinor(bd, safeScale);
        if (bd.compareTo(BigDecimal.ZERO) > 0 && minor <= 0L) {
            throw new IllegalArgumentException("El monto positivo es demasiado pequeño y se convierte en cero.");
        }
        return minor;
    }

    public static long majorToMinor(BigDecimal major, int scale) {
        if (major == null) throw new IllegalArgumentException("Monto nulo.");
        int safeScale = clampScale(scale);
        if (major.abs().compareTo(MAX_MAJOR_AMOUNT) > 0) {
            throw new ArithmeticException("Desbordamiento monetario: " + major.toPlainString());
        }
        BigDecimal scaled = major.movePointRight(safeScale).setScale(0, RoundingMode.HALF_UP);
        return scaled.longValueExact();
    }

    public static BigDecimal minorToMajor(long minor, int scale) {
        return BigDecimal.valueOf(minor, clampScale(scale));
    }

    public static double minorToLegacyDouble(long minor, int scale) {
        return minorToMajor(minor, scale).doubleValue();
    }

    public static long parseStrictPositiveMinor(String raw, int scale) {
        return parsePositiveMajorToMinor(raw, scale);
    }

    public static BigDecimal parsePositiveRateOrOne(String rateStr) {
        if (rateStr == null || rateStr.trim().isEmpty()) return BigDecimal.ONE;
        try {
            return parsePositiveRate(rateStr);
        } catch (Exception e) {
            return BigDecimal.ONE;
        }
    }

    public static BigDecimal parsePositiveRate(String rateStr) {
        BigDecimal rate = parseDecimalStrict(rateStr);
        if (rate.compareTo(MIN_EXCHANGE_RATE) < 0 || rate.compareTo(MAX_EXCHANGE_RATE) > 0) {
            throw new IllegalArgumentException("La tasa de cambio debe ser positiva y estar dentro de un rango válido.");
        }
        return rate.stripTrailingZeros();
    }

    public static String normalizeRateString(BigDecimal rate) {
        if (rate == null || rate.compareTo(BigDecimal.ZERO) <= 0) return "1";
        BigDecimal stripped = rate.stripTrailingZeros();
        return stripped.scale() < 0 ? stripped.setScale(0, RoundingMode.UNNECESSARY).toPlainString() : stripped.toPlainString();
    }

    /**
     * Converts minor units from an original currency to minor units of a base currency
     * using an exact BigDecimal rate (1 unit of original = rateToBase units of base).
     */
    public static long convertMinor(long originalMinor, int originalScale, BigDecimal rateToBase, int baseScale) {
        if (rateToBase == null || rateToBase.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Tasa de cambio inválida.");
        }
        BigDecimal origMajor = minorToMajor(originalMinor, originalScale);
        BigDecimal baseMajor = origMajor.multiply(rateToBase);
        return majorToMinor(baseMajor, baseScale);
    }

    public static long safeAdd(long a, long b) {
        long r = a + b;
        if (((a ^ r) & (b ^ r)) < 0) {
            throw new ArithmeticException("Desbordamiento en suma monetaria.");
        }
        return r;
    }

    public static long safeSubtract(long a, long b) {
        long r = a - b;
        if (((a ^ b) & (a ^ r)) < 0) {
            throw new ArithmeticException("Desbordamiento en resta monetaria.");
        }
        return r;
    }

    /**
     * Converts legacy SQLite REAL/double major value to exact minor units during migration or v1/v2 backup import.
     * Uses String.format(Locale.US, "%.6f", legacyDouble) -> HALF_UP to avoid binary float artifacts like 19.990000000000002.
     */
    public static long legacyDoubleToMinor(double legacyMajor, int scale) {
        if (Double.isNaN(legacyMajor) || Double.isInfinite(legacyMajor)) {
            return 0L;
        }
        BigDecimal bd = new BigDecimal(String.format(Locale.US, "%.6f", legacyMajor));
        return majorToMinor(bd, clampScale(scale));
    }

    public static String formatMinorPlain(long minor, int scale) {
        int s = clampScale(scale);
        return minorToMajor(minor, s).setScale(s, RoundingMode.HALF_UP).toPlainString();
    }

    public static String formatMinorGrouped(long minor, int scale) {
        int s = clampScale(scale);
        boolean neg = minor < 0;
        BigDecimal absMajor = minorToMajor(Math.abs(minor), s).setScale(s, RoundingMode.HALF_UP);

        DecimalFormatSymbols symbols = new DecimalFormatSymbols(Locale.US);
        symbols.setGroupingSeparator(',');
        symbols.setDecimalSeparator('.');

        StringBuilder pattern = new StringBuilder("#,##0");
        if (s > 0) {
            pattern.append('.');
            for (int i = 0; i < s; i++) pattern.append('0');
        }
        DecimalFormat df = new DecimalFormat(pattern.toString(), symbols);
        String formatted = df.format(absMajor);
        return neg ? "-" + formatted : formatted;
    }

    public static String formatMoney(long minor, int scale, String symbol) {
        String sym = (symbol != null && !symbol.isEmpty()) ? symbol : "$";
        if (minor < 0) {
            return "-" + sym + formatMinorGrouped(Math.abs(minor), scale);
        }
        return sym + formatMinorGrouped(minor, scale);
    }

    public static String formatMoneyWithCode(long minor, int scale, String symbol, String code) {
        String base = formatMoney(minor, scale, symbol);
        if (code != null && !code.trim().isEmpty()) {
            return base + " " + code.trim().toUpperCase(Locale.US);
        }
        return base;
    }

    public static String formatSignedMoneyWithCode(long minorAbs, int scale, String symbol, String code, boolean isExpense) {
        String sym = (symbol != null && !symbol.isEmpty()) ? symbol : "$";
        String sign = isExpense ? "-" : "+";
        String amt = formatMinorGrouped(Math.abs(minorAbs), scale);
        if (code != null && !code.trim().isEmpty()) {
            return sign + sym + amt + " " + code.trim().toUpperCase(Locale.US);
        }
        return sign + sym + amt;
    }
}
