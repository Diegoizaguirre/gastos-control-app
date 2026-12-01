package com.controlgastos.argon;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class WalletNotificationService extends NotificationListenerService {

    public static final String EXTRA_OPEN_ACTION = "extra_open_action";
    public static final String ACTION_APP_EXPENSE_PROMPT = "ACTION_APP_EXPENSE_PROMPT";
    public static final String ACTION_OPEN_REVIEW_TRAY = "ACTION_OPEN_REVIEW_TRAY";
    public static final String EXTRA_PREFILL_APP = "extra_prefill_app";
    public static final String EXTRA_PREFILL_DESC = "extra_prefill_desc";
    public static final String EXTRA_PREFILL_CATEGORY = "extra_prefill_category";
    public static final String EXTRA_PREFILL_AMOUNT_MINOR = "extra_prefill_amount_minor";
    public static final String EXTRA_PREFILL_CURRENCY = "extra_prefill_currency";
    public static final String EXTRA_PREFILL_KIND = "extra_prefill_kind";
    public static final String EXTRA_PREFILL_ACCOUNT_ID = "extra_prefill_account_id";

    public static final String KIND_TRANSPORT = "TRANSPORT";
    public static final String KIND_DELIVERY = "DELIVERY";
    public static final String KIND_SHOPPING = "SHOPPING";

    private static final String CHANNEL_WALLET = "argon_wallet_channel";
    private static final String CHANNEL_APP_PROMPT = "argon_app_expense_prompt_channel";

    public interface OnTransactionAddedListener {
        void onTransactionAdded();
    }

    private static volatile OnTransactionAddedListener transactionListener;

    public static void setOnTransactionAddedListener(OnTransactionAddedListener listener) {
        transactionListener = listener;
    }

    private static void notifyTransactionAddedUI() {
        final OnTransactionAddedListener listener = transactionListener;
        if (listener != null) {
            new Handler(Looper.getMainLooper()).post(new Runnable() {
                @Override
                public void run() {
                    listener.onTransactionAdded();
                }
            });
        }
    }

    private static final String[] WALLET_PACKAGES = {
            "com.google.android.apps.walletnfcrel",
            "com.google.commerce.tapandpay.android",
            "com.google.android.apps.wallet",
            "com.google.android.apps.nfcpay"
    };

    private static final Map<String, String> TRANSPORT_PACKAGES = new HashMap<>();
    private static final Map<String, String> DELIVERY_PACKAGES = new HashMap<>();
    private static final Map<String, String> SHOPPING_PACKAGES = new HashMap<>();

    static {
        TRANSPORT_PACKAGES.put("com.ubercab", "Uber");
        TRANSPORT_PACKAGES.put("com.ubercab.uberlite", "Uber Lite");
        TRANSPORT_PACKAGES.put("com.didiglobal.passenger", "DiDi");
        TRANSPORT_PACKAGES.put("com.cabify.rider", "Cabify");
        TRANSPORT_PACKAGES.put("sinet.startup.inDriver", "inDrive");
        TRANSPORT_PACKAGES.put("me.lyft.android", "Lyft");
        TRANSPORT_PACKAGES.put("ee.mtakso.client", "Bolt");
        TRANSPORT_PACKAGES.put("com.beat.passenger", "Beat");
        TRANSPORT_PACKAGES.put("com.taxis99", "99");
        TRANSPORT_PACKAGES.put("com.yango.android", "Yango");

        DELIVERY_PACKAGES.put("com.pedidosya", "PedidosYa");
        DELIVERY_PACKAGES.put("com.ubercab.eats", "Uber Eats");
        DELIVERY_PACKAGES.put("com.grability.rappi", "Rappi");
        DELIVERY_PACKAGES.put("com.didi.food.passenger", "DiDi Food");
        DELIVERY_PACKAGES.put("com.didiglobal.food.passenger", "DiDi Food");
        DELIVERY_PACKAGES.put("com.glovo", "Glovo");
        DELIVERY_PACKAGES.put("com.dd.doordash", "DoorDash");
        DELIVERY_PACKAGES.put("com.brainbow.ifood", "iFood");
        DELIVERY_PACKAGES.put("br.com.brainweb.ifood", "iFood");
        DELIVERY_PACKAGES.put("com.justeat.app.es", "Just Eat");
        DELIVERY_PACKAGES.put("com.hugoapp.hugo", "Hugo");
        DELIVERY_PACKAGES.put("com.mcdonalds.mobileapp", "McDonald's");
        DELIVERY_PACKAGES.put("com.mcdonalds.app", "McDonald's");
        DELIVERY_PACKAGES.put("com.starbucks.mexico", "Starbucks");
        DELIVERY_PACKAGES.put("com.starbucks.mobilecard", "Starbucks");
        DELIVERY_PACKAGES.put("com.dominos", "Domino's");
        DELIVERY_PACKAGES.put("com.bk.mexico", "Burger King");
        DELIVERY_PACKAGES.put("com.yum.kfc", "KFC");

        SHOPPING_PACKAGES.put("com.mercadolibre", "Mercado Libre");
        SHOPPING_PACKAGES.put("com.mercadopago.wallet", "Mercado Pago");
        SHOPPING_PACKAGES.put("com.amazon.mShop.android.shopping", "Amazon");
        SHOPPING_PACKAGES.put("com.zzkko", "SHEIN");
        SHOPPING_PACKAGES.put("com.einnovation.temu", "Temu");
        SHOPPING_PACKAGES.put("com.alibaba.aliexpresshd", "AliExpress");
        SHOPPING_PACKAGES.put("com.shopee.mx", "Shopee");
        SHOPPING_PACKAGES.put("com.shopee.co", "Shopee");
        SHOPPING_PACKAGES.put("com.shopee.cl", "Shopee");
        SHOPPING_PACKAGES.put("com.shopee.ar", "Shopee");
        SHOPPING_PACKAGES.put("com.shopee.br", "Shopee");
        SHOPPING_PACKAGES.put("com.walmart.mg", "Walmart");
        SHOPPING_PACKAGES.put("com.walmart.android", "Walmart");
        SHOPPING_PACKAGES.put("com.paypal.android.p2pmobile", "PayPal");
        SHOPPING_PACKAGES.put("mx.com.liverpool", "Liverpool");
        SHOPPING_PACKAGES.put("com.coppel.coppelapp", "Coppel");
        SHOPPING_PACKAGES.put("com.inditex.zara", "Zara");
        SHOPPING_PACKAGES.put("com.ebay.mobile", "eBay");
        SHOPPING_PACKAGES.put("com.costco.app.android", "Costco");
        SHOPPING_PACKAGES.put("com.sams.android", "Sam's Club");
        SHOPPING_PACKAGES.put("com.soriana.app", "Soriana");
        SHOPPING_PACKAGES.put("com.chedraui.app", "Chedraui");
        SHOPPING_PACKAGES.put("com.oxxo.miapp", "OXXO");
        SHOPPING_PACKAGES.put("com.falabella.falabellaApp", "Falabella");
        SHOPPING_PACKAGES.put("com.linio.android", "Linio");
        SHOPPING_PACKAGES.put("com.cornershopapp.android", "Cornershop");
        SHOPPING_PACKAGES.put("com.instacart.client", "Instacart");
    }

    private static final Map<String, Long> lastAppPromptTimestamps = new HashMap<>();

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        if (sbn == null) return;

        String packageName = sbn.getPackageName();
        if (packageName == null || packageName.equals(getPackageName())) return;

        // 1. Strict allowlist check BEFORE touching notification extras
        boolean isWalletPkg = isWalletPackage(packageName);
        String transportApp = TRANSPORT_PACKAGES.get(packageName);
        String deliveryApp = DELIVERY_PACKAGES.get(packageName);
        String shoppingApp = SHOPPING_PACKAGES.get(packageName);

        if (!isWalletPkg && transportApp == null && deliveryApp == null && shoppingApp == null) {
            return;
        }

        Notification notification = sbn.getNotification();
        if (notification == null) return;
        // Ignore ongoing progress bars (e.g. "Driver is 4 mins away" persistent progress bar)
        if ((notification.flags & Notification.FLAG_ONGOING_EVENT) != 0 && !isWalletPkg) {
            return;
        }

        Bundle extras = notification.extras;
        if (extras == null) return;

        CharSequence titleCs = extras.getCharSequence(Notification.EXTRA_TITLE);
        CharSequence textCs = extras.getCharSequence(Notification.EXTRA_TEXT);
        CharSequence bigTextCs = extras.getCharSequence(Notification.EXTRA_BIG_TEXT);

        String title = titleCs != null ? titleCs.toString() : "";
        String text = textCs != null ? textCs.toString() : "";
        String bigText = bigTextCs != null ? bigTextCs.toString() : "";
        String combined = (title + " " + text + " " + bigText).trim();
        if (combined.isEmpty()) return;

        String sbnKey = Build.VERSION.SDK_INT >= 20 ? sbn.getKey() : String.valueOf(sbn.getId());
        long postTime = sbn.getPostTime();

        if (isWalletPkg) {
            processWalletNotification(this, packageName, sbnKey, postTime, title, text, combined);
            return;
        }

        DatabaseHelper db = DatabaseHelper.getInstance(this);
        String lower = combined.toLowerCase(Locale.getDefault());

        if (transportApp != null) {
            if (!"1".equals(db.getSetting("transport_notif_enabled", "1"))) return;
            if (looksLikeRealTrip(lower, combined)) {
                processAppExpensePrompt(this, packageName, sbnKey, postTime, transportApp, KIND_TRANSPORT, title, text, combined, false);
            }
            return;
        }

        if (!"1".equals(db.getSetting("shopping_notif_enabled", "1"))) return;

        if (deliveryApp != null) {
            if (looksLikeRealDeliveryOrder(lower, combined)) {
                processAppExpensePrompt(this, packageName, sbnKey, postTime, deliveryApp, KIND_DELIVERY, title, text, combined, false);
            }
            return;
        }

        if (shoppingApp != null) {
            if (looksLikeRealPurchase(lower, combined)) {
                processAppExpensePrompt(this, packageName, sbnKey, postTime, shoppingApp, KIND_SHOPPING, title, text, combined, false);
            }
        }
    }

    private static boolean isWalletPackage(String packageName) {
        for (String pkg : WALLET_PACKAGES) {
            if (pkg.equalsIgnoreCase(packageName)) return true;
        }
        return false;
    }

    private static List<String> getKnownCurrencyCodes(DatabaseHelper db) {
        List<String> codes = new ArrayList<>();
        for (CurrencyItem ci : db.getAllCurrencies()) {
            codes.add(ci.code);
        }
        return codes;
    }

    /**
     * Processes a Google Wallet notification with persistent SQLite idempotency,
     * ambiguity/probable-duplicate review tray routing, and separation of source from financial category.
     */
    public static boolean processWalletNotification(
            Context context,
            String packageName,
            String notifKey,
            long postTimeMillis,
            String title,
            String text,
            String fullContent) {

        DatabaseHelper db = DatabaseHelper.getInstance(context);
        String fingerprint = NotificationIdempotencyUtils.computeEventFingerprint(
                packageName, notifKey, postTimeMillis, fullContent);

        // 1. Persistent idempotency across process restarts / notification updates
        if (db.hasNotificationEvent(fingerprint)) {
            return false;
        }

        List<String> knownCodes = getKnownCurrencyCodes(db);
        NotificationIdempotencyUtils.ParsedNotificationAmount parsed =
                NotificationIdempotencyUtils.parseNotificationAmount(fullContent, knownCodes);

        String rawMerchant = extractMerchant(title, text);
        if (rawMerchant.isEmpty()) rawMerchant = "Comercio con Tarjeta";
        String merchant = NotificationIdempotencyUtils.sanitizeMerchantHint(rawMerchant);

        // Consult editable local merchant_rules first (learned offline from user corrections)
        MerchantRuleItem rule = db.findMatchingMerchantRule(merchant);
        String inferredCategory = (rule != null && rule.targetCategory != null && !rule.targetCategory.isEmpty())
                ? rule.targetCategory
                : NotificationIdempotencyUtils.inferFinancialCategory(merchant, "Compras");
        Long ruleAccountId = (rule != null) ? rule.targetAccountId : null;

        CurrencyItem cur = (parsed.detectedCurrencyCode != null)
                ? db.getCurrencyByCode(parsed.detectedCurrencyCode)
                : db.getDefaultCurrency();
        if (cur == null) cur = db.getDefaultCurrency();

        long origMinor = 0L;
        if (parsed.found && parsed.amountMajor.compareTo(BigDecimal.ZERO) > 0) {
            try {
                origMinor = MoneyUtils.majorToMinor(parsed.amountMajor, cur.scale);
            } catch (Exception e) {
                origMinor = 0L;
            }
        }

        // Check if another Wallet purchase with same merchant & amount occurred in last 3 minutes
        String threeMinAgoIso = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
                .format(new Date(System.currentTimeMillis() - 180000L));
        boolean recentSimilar = (origMinor > 0)
                && db.hasRecentSimilarWalletTransaction(merchant, origMinor, cur.code, threeMinAgoIso);

        boolean autoSaveEnabled = "1".equals(db.getSetting("wallet_auto_save", "1"));
        boolean needsReview = !parsed.found || origMinor <= 0 || parsed.ambiguous || recentSimilar || !autoSaveEnabled;

        if (needsReview) {
            String reason = parsed.ambiguityReason;
            if (reason == null || reason.isEmpty()) {
                if (recentSimilar) {
                    reason = "Posible compra repetida cercana (confirma si fueron 2 cargos legítimos)";
                } else if (!autoSaveEnabled) {
                    reason = "Revisión manual activada por el usuario";
                } else {
                    reason = "Importe o moneda requiere confirmación";
                }
            }

            PendingNotificationItem p = new PendingNotificationItem();
            p.eventFingerprint = fingerprint;
            p.sourceType = "GOOGLE_WALLET";
            p.appName = "Google Wallet";
            p.merchantHint = merchant;
            p.suggestedCategory = inferredCategory;
            p.suggestedAccountId = ruleAccountId;
            p.detectedAmountMinor = Math.max(0L, origMinor);
            p.detectedCurrencyCode = cur.code;
            p.detectedCurrencyScale = cur.scale;
            p.ambiguityReason = reason;
            p.status = PendingNotificationItem.STATUS_PENDING;
            p.createdAt = DatabaseHelper.getCurrentDateTime();

            db.insertPendingNotification(p);
            db.recordNotificationEvent(fingerprint, packageName, postTimeMillis, "QUEUED_REVIEW", null);

            showWalletReviewNotification(context, merchant, origMinor, cur, reason);
            notifyTransactionAddedUI();
            return true;
        }

        // Unambiguous & reliable: save transaction with financial category (NOT 'Google Wallet') + allow Undo in Review Tray
        CurrencyItem baseCur = db.getDefaultCurrency();
        BigDecimal rate = baseCur.code.equalsIgnoreCase(cur.code) ? BigDecimal.ONE : cur.getRateBigDecimal();
        long baseMinor = MoneyUtils.convertMinor(origMinor, cur.scale, rate, baseCur.scale);

        String txUuid = UUID.randomUUID().toString();
        String nowTs = DatabaseHelper.getCurrentDateTime();
        String currentMonth = DatabaseHelper.getCurrentMonthYear();

        Long targetAcctId = (ruleAccountId != null && ruleAccountId > 0)
                ? ruleAccountId : db.getDefaultAssetAccount().id;

        Transaction t = new Transaction(
                txUuid,
                Transaction.TYPE_EXPENSE,
                targetAcctId,
                null,
                null,
                origMinor,
                cur.code,
                cur.scale,
                baseMinor,
                baseCur.code,
                baseCur.scale,
                MoneyUtils.normalizeRateString(rate),
                inferredCategory,
                merchant,
                nowTs,
                currentMonth,
                0,
                "GOOGLE_WALLET",
                null
        );
        db.insertTransaction(t);
        db.recordNotificationEvent(fingerprint, packageName, postTimeMillis, "AUTO_SAVED", txUuid);

        // Also place in tray as AUTO_SAVED so user can Undo or Edit category/amount with 1 tap!
        PendingNotificationItem savedItem = new PendingNotificationItem();
        savedItem.eventFingerprint = fingerprint;
        savedItem.sourceType = "GOOGLE_WALLET";
        savedItem.appName = "Google Wallet";
        savedItem.merchantHint = merchant;
        savedItem.suggestedCategory = inferredCategory;
        savedItem.suggestedAccountId = targetAcctId;
        savedItem.detectedAmountMinor = origMinor;
        savedItem.detectedCurrencyCode = cur.code;
        savedItem.detectedCurrencyScale = cur.scale;
        savedItem.ambiguityReason = "Registrado automáticamente • Puedes editar o deshacer";
        savedItem.status = PendingNotificationItem.STATUS_AUTO_SAVED;
        savedItem.createdAt = nowTs;
        savedItem.linkedTransactionUuid = txUuid;
        db.insertPendingNotification(savedItem);

        showWalletSuccessNotification(context, merchant, origMinor, cur, inferredCategory);
        BudgetManager.checkBudgetAndNotify(context);
        BudgetManager.checkCreditCardAlerts(context, targetAcctId);
        notifyTransactionAddedUI();
        return true;
    }

    /**
     * Backwards-compatible simulation helper for UI test dialog.
     */
    public static boolean processWalletNotification(Context context, String title, String text, String fullContent) {
        long now = System.currentTimeMillis();
        return processWalletNotification(
                context,
                "com.google.android.apps.walletnfcrel",
                "sim-wallet-" + now,
                now,
                title,
                text,
                fullContent
        );
    }

    public static boolean processAppExpensePrompt(
            Context context,
            String packageName,
            String notifKey,
            long postTimeMillis,
            String appName,
            String kind,
            String title,
            String text,
            String fullContent,
            boolean isSimulation) {

        if (appName == null || appName.trim().isEmpty()) appName = "Compra";
        if (kind == null || kind.trim().isEmpty()) kind = KIND_SHOPPING;

        DatabaseHelper db = DatabaseHelper.getInstance(context);
        String fingerprint = NotificationIdempotencyUtils.computeEventFingerprint(
                packageName != null ? packageName : ("sim." + appName),
                notifKey != null ? notifKey : ("sim-" + postTimeMillis),
                postTimeMillis,
                fullContent);

        if (!isSimulation && db.hasNotificationEvent(fingerprint)) {
            return false;
        }

        long now = System.currentTimeMillis();
        String cooldownKey = kind + ":" + appName.toLowerCase(Locale.US);
        if (!isSimulation) {
            Long lastTime = lastAppPromptTimestamps.get(cooldownKey);
            if (lastTime != null && (now - lastTime < 180000L)) {
                return false;
            }
            lastAppPromptTimestamps.put(cooldownKey, now);
        }

        List<String> knownCodes = getKnownCurrencyCodes(db);
        NotificationIdempotencyUtils.ParsedNotificationAmount parsed =
                NotificationIdempotencyUtils.parseNotificationAmount(fullContent, knownCodes);

        CurrencyItem cur = (parsed.detectedCurrencyCode != null)
                ? db.getCurrencyByCode(parsed.detectedCurrencyCode)
                : db.getDefaultCurrency();
        if (cur == null) cur = db.getDefaultCurrency();

        long detectedMinor = 0L;
        if (parsed.found && !parsed.ambiguous && parsed.amountMajor.compareTo(BigDecimal.ZERO) > 0) {
            try {
                detectedMinor = MoneyUtils.majorToMinor(parsed.amountMajor, cur.scale);
            } catch (Exception ignored) {}
        }

        String category;
        String defaultDesc;
        String notifTitle;
        String questionSubject;
        String sourceTag;
        int iconRes;

        if (KIND_TRANSPORT.equals(kind)) {
            category = "Transporte";
            defaultDesc = "Viaje en " + appName;
            notifTitle = "🚗 Viaje en " + appName + " detectado";
            questionSubject = "tu viaje en " + appName;
            sourceTag = "TRANSPORT_NOTIF";
            iconRes = android.R.drawable.ic_menu_directions;
        } else if (KIND_DELIVERY.equals(kind)) {
            category = "Comida / Delivery";
            defaultDesc = "Pedido en " + appName;
            notifTitle = "🍔 Pedido en " + appName + " detectado";
            questionSubject = "tu pedido de " + appName;
            sourceTag = "DELIVERY_NOTIF";
            iconRes = android.R.drawable.ic_menu_agenda;
        } else {
            category = "Compras";
            defaultDesc = "Compra en " + appName;
            notifTitle = "🛍️ Compra en " + appName + " detectada";
            questionSubject = "tu compra en " + appName;
            sourceTag = "SHOPPING_NOTIF";
            iconRes = android.R.drawable.ic_menu_add;
        }

        MerchantRuleItem appRule = db.findMatchingMerchantRule(defaultDesc + " " + appName);
        if (appRule != null && appRule.targetCategory != null && !appRule.targetCategory.isEmpty()) {
            category = appRule.targetCategory;
        }
        Long suggestedAcctId = appRule != null ? appRule.targetAccountId : null;

        // Also save into Review Tray as PENDING so even if the user swipes away the Android notification,
        // they can review/accept/dismiss it inside the app!
        PendingNotificationItem pending = new PendingNotificationItem();
        pending.eventFingerprint = fingerprint;
        pending.sourceType = sourceTag;
        pending.appName = appName;
        pending.merchantHint = defaultDesc;
        pending.suggestedCategory = category;
        pending.suggestedAccountId = suggestedAcctId;
        pending.detectedAmountMinor = detectedMinor;
        pending.detectedCurrencyCode = cur.code;
        pending.detectedCurrencyScale = cur.scale;
        pending.ambiguityReason = detectedMinor > 0 ? "Sugerencia lista para confirmar" : "Ingresa cuánto gastaste";
        pending.status = PendingNotificationItem.STATUS_PENDING;
        pending.createdAt = DatabaseHelper.getCurrentDateTime();
        db.insertPendingNotification(pending);
        db.recordNotificationEvent(fingerprint, packageName != null ? packageName : appName, postTimeMillis, "PROMPTED", null);
        notifyTransactionAddedUI();

        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return true;

        BudgetManager.createNotificationChannelCompat(nm, CHANNEL_APP_PROMPT, "Sugerencias de Gastos (Uber, PedidosYa, Compras)", 4);

        Intent openIntent = new Intent(context, MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
        openIntent.putExtra(EXTRA_OPEN_ACTION, ACTION_APP_EXPENSE_PROMPT);
        openIntent.putExtra(EXTRA_PREFILL_APP, appName);
        openIntent.putExtra(EXTRA_PREFILL_DESC, defaultDesc);
        openIntent.putExtra(EXTRA_PREFILL_CATEGORY, category);
        openIntent.putExtra(EXTRA_PREFILL_KIND, kind);
        if (detectedMinor > 0) {
            openIntent.putExtra(EXTRA_PREFILL_AMOUNT_MINOR, detectedMinor);
        }
        if (suggestedAcctId != null && suggestedAcctId > 0) {
            openIntent.putExtra(EXTRA_PREFILL_ACCOUNT_ID, suggestedAcctId);
        }
        openIntent.putExtra(EXTRA_PREFILL_CURRENCY, cur.code);

        int reqCode = (int) (40000 + Math.abs(cooldownKey.hashCode() % 10000));
        PendingIntent pi = PendingIntent.getActivity(
                context,
                reqCode,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? 0x04000000 : 0)
        );

        String notifMsg;
        if (detectedMinor > 0) {
            notifMsg = "¿Cuánto gastaste en " + questionSubject + "? Detectamos "
                    + MoneyUtils.formatMoneyWithCode(detectedMinor, cur.scale, cur.symbol, cur.code)
                    + ". Toca para confirmar o editar.";
        } else {
            notifMsg = "¿Cuánto gastaste en " + questionSubject + "? Toca aquí para añadir el gasto.";
        }

        Notification.Builder builder = BudgetManager.createBuilderCompat(context, CHANNEL_APP_PROMPT);
        builder.setContentTitle(notifTitle)
                .setContentText(notifMsg)
                .setSmallIcon(iconRes)
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setPriority(Notification.PRIORITY_HIGH)
                .setDefaults(Notification.DEFAULT_ALL);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN) {
            builder.setStyle(new Notification.BigTextStyle().bigText(notifMsg));
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT_WATCH) {
            builder.addAction(new Notification.Action.Builder(
                    android.R.drawable.ic_input_add, "Registrar gasto", pi).build());
        }

        int notifId = 4100 + Math.abs(cooldownKey.hashCode() % 500);
        nm.notify(notifId, builder.build());
        return true;
    }

    public static boolean processAppExpensePrompt(
            Context context, String appName, String kind, String title, String text, String fullContent, boolean isSimulation) {
        long now = System.currentTimeMillis();
        return processAppExpensePrompt(context, "sim." + appName, "sim-" + now, now, appName, kind, title, text, fullContent, isSimulation);
    }

    private static boolean isLikelyPromo(String lower) {
        return lower.contains("% off") || lower.contains("descuento") || lower.contains("cupón")
                || lower.contains("cupon") || lower.contains("promo") || lower.contains("oferta")
                || lower.contains("rebaja") || lower.contains("aprovecha") || lower.contains("te extrañamos")
                || lower.contains("antojo") || lower.contains("baja de precio") || lower.contains("tu carrito")
                || lower.contains("gratis hoy") || lower.contains("envío gratis") || lower.contains("envio gratis")
                || lower.contains("invita a");
    }

    private static boolean looksLikeRealTrip(String lower, String original) {
        boolean strongReceipt = lower.contains("pagaste") || lower.contains("recibo")
                || lower.contains("tarifa") || lower.contains("viaje finalizado")
                || lower.contains("gracias por viajar") || lower.contains("llegaste a tu destino")
                || lower.contains("tu conductor") || lower.contains("en camino a tu destino")
                || lower.contains("trip receipt") || lower.contains("thanks for riding");
        if (strongReceipt) return true;
        if (isLikelyPromo(lower)) return false;
        return lower.contains("viaje") || lower.contains("conductor")
                || lower.contains("destino") || lower.contains("llegando")
                || lower.contains("trip") || lower.contains("ride");
    }

    private static boolean looksLikeRealDeliveryOrder(String lower, String original) {
        boolean strongOrder = lower.contains("pedido confirmado") || lower.contains("orden confirmada")
                || lower.contains("preparando tu pedido") || lower.contains("tu pedido")
                || lower.contains("repartidor") || lower.contains("en camino")
                || lower.contains("entregado") || lower.contains("pagaste")
                || lower.contains("recibo") || lower.contains("total:")
                || lower.contains("order confirmed") || lower.contains("delivered");
        if (strongOrder) return true;
        if (isLikelyPromo(lower)) return false;
        return lower.contains("pedido") || lower.contains("orden")
                || lower.contains("compra") || lower.contains("cobro");
    }

    private static boolean looksLikeRealPurchase(String lower, String original) {
        boolean strongPurchase = lower.contains("compra aprobada") || lower.contains("compra confirmada")
                || lower.contains("pago aprobado") || lower.contains("pago realizado")
                || lower.contains("pagaste") || lower.contains("cargo a tu")
                || lower.contains("pedido confirmado") || lower.contains("tu compra")
                || lower.contains("enviamos tu") || lower.contains("en camino")
                || lower.contains("entregado") || lower.contains("recibo")
                || lower.contains("factura") || lower.contains("order confirmed")
                || lower.contains("payment sent") || lower.contains("you paid")
                || lower.contains("shipped") || lower.contains("delivered");
        if (strongPurchase) return true;
        if (isLikelyPromo(lower)) return false;
        return lower.contains("compra") || lower.contains("pago")
                || lower.contains("pedido") || lower.contains("cobro");
    }

    private static String extractMerchant(String title, String text) {
        if (title != null && !title.isEmpty()
                && !title.equalsIgnoreCase("Google Wallet")
                && !title.equalsIgnoreCase("Google Pay")
                && !title.equalsIgnoreCase("Billetera de Google")) {
            return title.trim();
        }
        if (text != null && !text.isEmpty()) {
            Pattern pattern = Pattern.compile("(?:en|a|para)\\s+([^.,\\n]+)", Pattern.CASE_INSENSITIVE);
            Matcher matcher = pattern.matcher(text);
            if (matcher.find()) {
                String m = matcher.group(1);
                if (m != null) {
                    m = m.replaceAll("(?i)\\s+con\\s+tu\\s+tarjeta.*$", "").trim();
                    if (!m.isEmpty()) return m;
                }
            }
        }
        return "Comercio con Tarjeta";
    }

    private static void showWalletSuccessNotification(Context context, String merchant, long origMinor, CurrencyItem cur, String category) {
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        BudgetManager.createNotificationChannelCompat(nm, CHANNEL_WALLET, "Detección Google Wallet", 3);
        Notification.Builder builder = BudgetManager.createBuilderCompat(context, CHANNEL_WALLET);

        Intent openIntent = new Intent(context, MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(
                context, 42001, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? 0x04000000 : 0));

        String formatted = MoneyUtils.formatMoneyWithCode(origMinor, cur.scale, cur.symbol, cur.code);
        String msg = "Gasto de " + formatted + " en " + merchant + " (" + category + "). Toca para revisar o deshacer.";

        builder.setContentTitle("💳 Compra Wallet Registrada")
                .setContentText(msg)
                .setContentIntent(pi)
                .setSmallIcon(android.R.drawable.stat_notify_more)
                .setAutoCancel(true)
                .setPriority(Notification.PRIORITY_DEFAULT);

        nm.notify(4201, builder.build());
    }

    private static void showWalletReviewNotification(Context context, String merchant, long origMinor, CurrencyItem cur, String reason) {
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        BudgetManager.createNotificationChannelCompat(nm, CHANNEL_WALLET, "Detección Google Wallet", 4);
        Notification.Builder builder = BudgetManager.createBuilderCompat(context, CHANNEL_WALLET);

        Intent openIntent = new Intent(context, MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        openIntent.putExtra(EXTRA_OPEN_ACTION, ACTION_OPEN_REVIEW_TRAY);
        PendingIntent pi = PendingIntent.getActivity(
                context, 42002, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? 0x04000000 : 0));

        String amtPart = origMinor > 0
                ? (" (" + MoneyUtils.formatMoneyWithCode(origMinor, cur.scale, cur.symbol, cur.code) + ")")
                : "";
        String msg = merchant + amtPart + " — " + reason + ". Toca para confirmar, editar o descartar.";

        builder.setContentTitle("🔎 Movimiento pendiente de revisión")
                .setContentText(msg)
                .setContentIntent(pi)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setAutoCancel(true)
                .setPriority(Notification.PRIORITY_HIGH);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN) {
            builder.setStyle(new Notification.BigTextStyle().bigText(msg));
        }

        nm.notify(4202, builder.build());
    }
}
