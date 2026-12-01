package com.controlgastos.argon;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure logic for persistent notification idempotency, ambiguity detection,
 * and separation of provenance (source) from financial category.
 */
public final class NotificationIdempotencyUtils {

    public static final class ParsedNotificationAmount {
        public final boolean found;
        public final boolean ambiguous;
        public final BigDecimal amountMajor;
        public final String detectedCurrencyCode;
        public final String ambiguityReason;

        public ParsedNotificationAmount(boolean found, boolean ambiguous, BigDecimal amountMajor,
                                        String detectedCurrencyCode, String ambiguityReason) {
            this.found = found;
            this.ambiguous = ambiguous;
            this.amountMajor = amountMajor;
            this.detectedCurrencyCode = detectedCurrencyCode;
            this.ambiguityReason = ambiguityReason;
        }
    }

    private static final Pattern EXPLICIT_PAYMENT_AMOUNT = Pattern.compile(
            "(?:pagaste|compra\\s+(?:por|de)|total(?:\\s+pagado)?|cargo\\s+(?:por|de)|cobro\\s+(?:por|de)|paid|charged)\\s*:?\\s*"
                    + "(US\\$|CLP\\$|R\\$|[\\$€£Q]|MXN|GTQ|USD|EUR|BRL|CLP|COP|PEN|ARS)?\\s*"
                    + "([0-9]{1,3}(?:[.,][0-9]{3})*(?:[.,][0-9]{1,2})|[0-9]+(?:[.,][0-9]{1,2})?)\\s*"
                    + "(MXN|GTQ|USD|EUR|BRL|CLP|COP|PEN|ARS)?",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern CURRENCY_TAGGED_AMOUNT = Pattern.compile(
            "(?:(US\\$|CLP\\$|R\\$|[\\$€£Q]|MXN|GTQ|USD|EUR|BRL|CLP|COP|PEN|ARS)\\s*"
                    + "([0-9]{1,3}(?:[.,][0-9]{3})*(?:[.,][0-9]{1,2})|[0-9]+(?:[.,][0-9]{1,2})?))"
                    + "|(?:([0-9]{1,3}(?:[.,][0-9]{3})*(?:[.,][0-9]{1,2})|[0-9]+(?:[.,][0-9]{1,2})?)\\s*"
                    + "(MXN|GTQ|USD|EUR|BRL|CLP|COP|PEN|ARS|pesos|quetzales|dólares|dolares|euros))",
            Pattern.CASE_INSENSITIVE
    );

    private NotificationIdempotencyUtils() {}

    /**
     * Computes a deterministic SHA-256 fingerprint for a posted notification event.
     * Combines packageName + notification key/id + 15-second postTime bucket + normalized summary hash.
     * - Re-emissions / updates of the same notification collapse to the same fingerprint (even after reboot/process restart).
     * - Two distinct purchases of the exact same amount at the exact same store at different times produce DIFFERENT fingerprints.
     */
    public static String computeEventFingerprint(String packageName, String notifKey, long postTimeMillis, String summaryText) {
        String pkg = packageName != null ? packageName.trim().toLowerCase(Locale.US) : "unknown";
        String key = notifKey != null ? notifKey.trim() : "nokey";
        long timeBucket = postTimeMillis > 0 ? (postTimeMillis / 15000L) : 0L;
        String normText = normalizeSummary(summaryText);
        String raw = pkg + "|" + key + "|" + timeBucket + "|" + normText;
        return sha256Hex(raw);
    }

    public static String normalizeSummary(String text) {
        if (text == null) return "";
        String collapsed = text.trim().toLowerCase(Locale.US).replaceAll("\\s+", " ");
        if (collapsed.length() > 160) {
            collapsed = collapsed.substring(0, 160);
        }
        return collapsed;
    }

    public static String sanitizeMerchantHint(String merchant) {
        if (merchant == null) return "";
        String clean = merchant.replaceAll("[\\r\\n\\t]+", " ").trim();
        if (clean.length() > 80) {
            clean = clean.substring(0, 80);
        }
        return clean;
    }

    public static String sha256Hex(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(String.format(Locale.US, "%02x", b & 0xFF));
            }
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(input.hashCode());
        }
    }

    /**
     * Parses monetary amounts from notification text and flags ambiguity when
     * no clear amount exists or multiple conflicting amounts/currencies appear.
     */
    public static ParsedNotificationAmount parseNotificationAmount(String text, List<String> knownCurrencyCodes) {
        if (text == null || text.trim().isEmpty()) {
            return new ParsedNotificationAmount(false, true, BigDecimal.ZERO, null, "Notificación vacía");
        }

        // 1. First check explicit payment phrases ("Pagaste $150.00", "Total: Q75.50", etc.)
        List<BigDecimal> explicitVals = new ArrayList<>();
        String explicitCurrency = null;
        Matcher expMatcher = EXPLICIT_PAYMENT_AMOUNT.matcher(text);
        while (expMatcher.find()) {
            try {
                BigDecimal val = MoneyUtils.parseDecimalStrict(expMatcher.group(2));
                if (val.compareTo(BigDecimal.ZERO) > 0) {
                    if (!containsAmount(explicitVals, val)) {
                        explicitVals.add(val);
                    }
                    String curToken = expMatcher.group(3) != null ? expMatcher.group(3) : expMatcher.group(1);
                    String mapped = mapTokenToCurrencyCode(curToken, knownCurrencyCodes);
                    if (mapped != null) explicitCurrency = mapped;
                }
            } catch (Exception ignored) {}
        }

        if (explicitVals.size() == 1) {
            boolean ambigSymbol = hasAmbiguousCurrencySymbol(text, explicitCurrency);
            return new ParsedNotificationAmount(
                    true,
                    ambigSymbol,
                    explicitVals.get(0),
                    explicitCurrency,
                    ambigSymbol ? "Símbolo de moneda ambiguo" : null
            );
        } else if (explicitVals.size() > 1) {
            return new ParsedNotificationAmount(
                    true,
                    true,
                    explicitVals.get(0),
                    explicitCurrency,
                    "Varios importes de pago detectados en la notificación"
            );
        }

        // 2. Fallback: scan currency-tagged amounts ($150.00, Q50.00, 25.00 USD, etc.)
        List<BigDecimal> taggedVals = new ArrayList<>();
        String taggedCurrency = null;
        Matcher tagMatcher = CURRENCY_TAGGED_AMOUNT.matcher(text);
        while (tagMatcher.find()) {
            String numPart = tagMatcher.group(2) != null ? tagMatcher.group(2) : tagMatcher.group(3);
            String curPart = tagMatcher.group(1) != null ? tagMatcher.group(1) : tagMatcher.group(4);
            try {
                BigDecimal val = MoneyUtils.parseDecimalStrict(numPart);
                if (val.compareTo(BigDecimal.ZERO) > 0) {
                    if (!containsAmount(taggedVals, val)) {
                        taggedVals.add(val);
                    }
                    String mapped = mapTokenToCurrencyCode(curPart, knownCurrencyCodes);
                    if (mapped != null) taggedCurrency = mapped;
                }
            } catch (Exception ignored) {}
        }

        if (taggedVals.isEmpty()) {
            return new ParsedNotificationAmount(false, true, BigDecimal.ZERO, null, "No se detectó un importe monetario claro");
        }
        if (taggedVals.size() > 1) {
            return new ParsedNotificationAmount(
                    true,
                    true,
                    taggedVals.get(0),
                    taggedCurrency,
                    "Múltiples importes en la notificación (" + taggedVals.size() + " valores)"
            );
        }

        boolean ambigCur = hasAmbiguousCurrencySymbol(text, taggedCurrency);
        return new ParsedNotificationAmount(
                true,
                ambigCur,
                taggedVals.get(0),
                taggedCurrency,
                ambigCur ? "Moneda no reconocida o ambigua" : null
        );
    }

    private static boolean containsAmount(List<BigDecimal> list, BigDecimal target) {
        for (BigDecimal item : list) {
            if (item.compareTo(target) == 0) return true;
        }
        return false;
    }

    private static boolean hasAmbiguousCurrencySymbol(String text, String resolvedCode) {
        // Flag if an exotic currency code appears that wasn't resolved
        Matcher isoMatcher = Pattern.compile("\\b(GBP|CHF|CAD|AUD|JPY|CNY|KRW)\\b").matcher(text);
        if (isoMatcher.find()) {
            String found = isoMatcher.group(1);
            return resolvedCode == null || !resolvedCode.equalsIgnoreCase(found);
        }
        return false;
    }

    public static String mapTokenToCurrencyCode(String token, List<String> knownCodes) {
        if (token == null || token.trim().isEmpty()) return null;
        String t = token.trim().toUpperCase(Locale.US);
        if ("US$".equals(t) || "DÓLARES".equals(t) || "DOLARES".equals(t) || "USD".equals(t)) return "USD";
        if ("€".equals(t) || "EUROS".equals(t) || "EUR".equals(t)) return "EUR";
        if ("Q".equals(t) || "QUETZALES".equals(t) || "GTQ".equals(t)) return "GTQ";
        if ("R$".equals(t) || "BRL".equals(t)) return "BRL";
        if ("CLP$".equals(t) || "CLP".equals(t)) return "CLP";
        if ("MXN".equals(t) || "COP".equals(t) || "PEN".equals(t) || "ARS".equals(t)) return t;

        if (knownCodes != null) {
            for (String kc : knownCodes) {
                if (kc != null && kc.equalsIgnoreCase(t)) {
                    return kc.toUpperCase(Locale.US);
                }
            }
        }
        return null; // Generic '$' defaults to user's base currency cleanly
    }

    /**
     * Infers a real financial category from merchant/concept so 'Google Wallet' stays strictly in `source`
     * rather than polluting financial categories.
     */
    public static String inferFinancialCategory(String merchant, String defaultCategory) {
        if (merchant == null || merchant.trim().isEmpty()) {
            return defaultCategory != null ? defaultCategory : "Compras";
        }
        String m = merchant.toLowerCase(Locale.getDefault());

        if (m.contains("oxxo") || m.contains("walmart") || m.contains("soriana") || m.contains("chedraui")
                || m.contains("costco") || m.contains("sam's") || m.contains("sams") || m.contains("super")
                || m.contains("paiz") || m.contains("la torre") || m.contains("despensa") || m.contains("carrefour")
                || m.contains("tienda") || m.contains("abarrotes") || m.contains("7-eleven") || m.contains("seven")) {
            return "Supermercado";
        }
        if (m.contains("starbucks") || m.contains("mcdonald") || m.contains("burger") || m.contains("domino")
                || m.contains("kfc") || m.contains("restaurante") || m.contains("cafe") || m.contains("café")
                || m.contains("pizza") || m.contains("taco") || m.contains("pollo") || m.contains("campero")) {
            return "Alimentación";
        }
        if (m.contains("pedidosya") || m.contains("rappi") || m.contains("uber eats") || m.contains("didi food")
                || m.contains("glovo") || m.contains("ifood")) {
            return "Comida / Delivery";
        }
        if (m.contains("uber") || m.contains("didi") || m.contains("cabify") || m.contains("indrive")
                || m.contains("lyft") || m.contains("gasolin") || m.contains("pemex") || m.contains("shell")
                || m.contains("texaco") || m.contains("puma") || m.contains("estacionamiento") || m.contains("peaje")) {
            return "Transporte";
        }
        if (m.contains("farmacia") || m.contains("similares") || m.contains("guadalajara") || m.contains("ahorro")
                || m.contains("galeno") || m.contains("cruz verde") || m.contains("hospital") || m.contains("clinica")
                || m.contains("clínica") || m.contains("doctor")) {
            return "Salud";
        }
        if (m.contains("netflix") || m.contains("spotify") || m.contains("youtube") || m.contains("disney")
                || m.contains("hbo") || m.contains("max") || m.contains("prime") || m.contains("apple.com")
                || m.contains("google *")) {
            return "Suscripciones";
        }
        if (m.contains("cfe") || m.contains("telmex") || m.contains("telcel") || m.contains("claro")
                || m.contains("tigo") || m.contains("movistar") || m.contains("agua") || m.contains("internet")) {
            return "Servicios";
        }

        return defaultCategory != null && !defaultCategory.isEmpty() ? defaultCategory : "Compras";
    }
}
