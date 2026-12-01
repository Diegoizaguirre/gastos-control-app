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

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class WalletNotificationService extends NotificationListenerService {

    public static final String EXTRA_OPEN_ACTION = "extra_open_action";
    public static final String ACTION_APP_EXPENSE_PROMPT = "ACTION_APP_EXPENSE_PROMPT";
    public static final String EXTRA_PREFILL_APP = "extra_prefill_app";
    public static final String EXTRA_PREFILL_DESC = "extra_prefill_desc";
    public static final String EXTRA_PREFILL_CATEGORY = "extra_prefill_category";
    public static final String EXTRA_PREFILL_AMOUNT = "extra_prefill_amount";
    public static final String EXTRA_PREFILL_CURRENCY = "extra_prefill_currency";
    public static final String EXTRA_PREFILL_KIND = "extra_prefill_kind"; // TRANSPORT, DELIVERY, SHOPPING

    public static final String KIND_TRANSPORT = "TRANSPORT";
    public static final String KIND_DELIVERY = "DELIVERY";
    public static final String KIND_SHOPPING = "SHOPPING";

    private static final String CHANNEL_WALLET = "argon_wallet_channel";
    private static final String CHANNEL_APP_PROMPT = "argon_app_expense_prompt_channel";

    // In-process listener to avoid global system broadcasts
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

    // Strict Package Allowlist: Only notifications from these known apps are inspected.
    // Personal messages, SMS, email, and unlisted apps are NEVER read.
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
        // Transporte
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

        // Comida y Delivery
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

        // Compras, Supermercados y E-commerce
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

    private static long lastProcessedTimestamp = 0;
    private static String lastProcessedKey = "";
    private static final Map<String, Long> lastAppPromptTimestamps = new HashMap<>();

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        if (sbn == null) return;

        String packageName = sbn.getPackageName();
        if (packageName == null || packageName.equals(getPackageName())) return;

        // 1. Check strict allowlist BEFORE ever reading notification extras (privacy-first)
        boolean isWalletPkg = isWalletPackage(packageName);
        String transportApp = TRANSPORT_PACKAGES.get(packageName);
        String deliveryApp = DELIVERY_PACKAGES.get(packageName);
        String shoppingApp = SHOPPING_PACKAGES.get(packageName);

        if (!isWalletPkg && transportApp == null && deliveryApp == null && shoppingApp == null) {
            return; // Ignore all other apps completely (SMS, WhatsApp, Email, OTPs, etc.)
        }

        Notification notification = sbn.getNotification();
        if (notification == null) return;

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

        // 2. Google Wallet auto-capture
        if (isWalletPkg) {
            processWalletNotification(this, title, text, combined);
            return;
        }

        DatabaseHelper db = DatabaseHelper.getInstance(this);
        String lower = combined.toLowerCase(Locale.getDefault());

        // 3. Transport apps (Uber, DiDi, Cabify, inDrive, Lyft...)
        if (transportApp != null) {
            if (!"1".equals(db.getSetting("transport_notif_enabled", "1"))) return;
            if (looksLikeRealTrip(lower, combined)) {
                processAppExpensePrompt(this, transportApp, KIND_TRANSPORT, title, text, combined, false);
            }
            return;
        }

        // 4. Delivery & Shopping apps (PedidosYa, Rappi, Uber Eats, Mercado Libre, Amazon, SHEIN...)
        if (!"1".equals(db.getSetting("shopping_notif_enabled", "1"))) return;

        if (deliveryApp != null) {
            if (looksLikeRealDeliveryOrder(lower, combined)) {
                processAppExpensePrompt(this, deliveryApp, KIND_DELIVERY, title, text, combined, false);
            }
            return;
        }

        if (shoppingApp != null) {
            if (looksLikeRealPurchase(lower, combined)) {
                processAppExpensePrompt(this, shoppingApp, KIND_SHOPPING, title, text, combined, false);
            }
        }
    }

    private static boolean isWalletPackage(String packageName) {
        for (String pkg : WALLET_PACKAGES) {
            if (pkg.equalsIgnoreCase(packageName)) return true;
        }
        return false;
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
                || lower.contains("trip") || lower.contains("ride")
                || extractAmount(original) > 0;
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
                || lower.contains("compra") || lower.contains("cobro")
                || extractAmount(original) > 0;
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
                || lower.contains("pedido") || lower.contains("cobro")
                || extractAmount(original) > 0;
    }

    public static boolean processAppExpensePrompt(
            Context context,
            String appName,
            String kind,
            String title,
            String text,
            String fullContent,
            boolean isSimulation) {

        if (appName == null || appName.trim().isEmpty()) {
            appName = "Compra";
        }
        if (kind == null || kind.trim().isEmpty()) {
            kind = KIND_SHOPPING;
        }

        // Per-app cooldown of 3 minutes for real notifications so live order/trip status updates don't spam
        long now = System.currentTimeMillis();
        String cooldownKey = kind + ":" + appName.toLowerCase(Locale.getDefault());
        if (!isSimulation) {
            Long lastTime = lastAppPromptTimestamps.get(cooldownKey);
            if (lastTime != null && (now - lastTime < 180000)) {
                return false;
            }
            lastAppPromptTimestamps.put(cooldownKey, now);
        }

        DatabaseHelper db = DatabaseHelper.getInstance(context);
        double detectedAmount = extractAmount(fullContent);
        CurrencyItem detectedCur = detectCurrencyInText(db, fullContent);

        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return false;

        BudgetManager.createNotificationChannelCompat(nm, CHANNEL_APP_PROMPT, "Preguntas de Gastos (Uber, PedidosYa, Compras)", 4);

        String category;
        String defaultDesc;
        String notifTitle;
        String questionSubject;
        int iconRes;

        if (KIND_TRANSPORT.equals(kind)) {
            category = "Transporte";
            defaultDesc = "Viaje en " + appName;
            notifTitle = "🚗 Viaje en " + appName + " detectado";
            questionSubject = "tu viaje en " + appName;
            iconRes = android.R.drawable.ic_menu_directions;
        } else if (KIND_DELIVERY.equals(kind)) {
            category = "Comida / Delivery";
            defaultDesc = "Pedido en " + appName;
            notifTitle = "🍔 Pedido en " + appName + " detectado";
            questionSubject = "tu pedido de " + appName;
            iconRes = android.R.drawable.ic_menu_agenda;
        } else {
            category = "Compras";
            defaultDesc = "Compra en " + appName;
            notifTitle = "🛍️ Compra en " + appName + " detectada";
            questionSubject = "tu compra en " + appName;
            iconRes = android.R.drawable.ic_menu_add;
        }

        Intent openIntent = new Intent(context, MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
        openIntent.putExtra(EXTRA_OPEN_ACTION, ACTION_APP_EXPENSE_PROMPT);
        openIntent.putExtra(EXTRA_PREFILL_APP, appName);
        openIntent.putExtra(EXTRA_PREFILL_DESC, defaultDesc);
        openIntent.putExtra(EXTRA_PREFILL_CATEGORY, category);
        openIntent.putExtra(EXTRA_PREFILL_KIND, kind);
        if (detectedAmount > 0) {
            openIntent.putExtra(EXTRA_PREFILL_AMOUNT, detectedAmount);
        }
        if (detectedCur != null) {
            openIntent.putExtra(EXTRA_PREFILL_CURRENCY, detectedCur.code);
        }

        int reqCode = (int) (40000 + Math.abs(cooldownKey.hashCode() % 10000));
        PendingIntent pi = PendingIntent.getActivity(
                context,
                reqCode,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? 0x04000000 : 0)
        );

        String notifMsg;
        if (detectedAmount > 0 && detectedCur != null) {
            notifMsg = String.format(Locale.getDefault(),
                    "¿Cuánto gastaste en %s? Detectamos %s%.2f %s. Toca para confirmar o editar.",
                    questionSubject, detectedCur.symbol, detectedAmount, detectedCur.code);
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
            Notification.Action action = new Notification.Action.Builder(
                    android.R.drawable.ic_input_add,
                    "Registrar gasto",
                    pi
            ).build();
            builder.addAction(action);
        }

        int notifId = 4100 + Math.abs(cooldownKey.hashCode() % 500);
        nm.notify(notifId, builder.build());
        return true;
    }

    public static boolean processWalletNotification(Context context, String title, String text, String fullContent) {
        double originalAmount = extractAmount(fullContent);
        if (originalAmount <= 0) {
            return false;
        }

        // Duplicate prevention within 5 seconds
        String currentKey = title + ":" + originalAmount;
        long now = System.currentTimeMillis();
        if (currentKey.equals(lastProcessedKey) && (now - lastProcessedTimestamp < 5000)) {
            return false;
        }

        lastProcessedKey = currentKey;
        lastProcessedTimestamp = now;

        // Extract merchant/concept
        String merchant = extractMerchant(title, text);
        if (merchant.isEmpty()) {
            merchant = "Compra Google Wallet";
        }

        DatabaseHelper db = DatabaseHelper.getInstance(context);
        CurrencyItem cur = detectCurrencyInText(db, fullContent);
        if (cur == null) cur = db.getDefaultCurrency();
        double rate = cur.exchangeRate > 0 ? cur.exchangeRate : 1.0;
        double convertedAmount = originalAmount * rate;

        String currentDateTime = DatabaseHelper.getCurrentDateTime();
        String currentMonth = DatabaseHelper.getCurrentMonthYear();

        Transaction t = new Transaction(
                Transaction.TYPE_EXPENSE,
                convertedAmount,
                "Google Wallet",
                merchant,
                currentDateTime,
                currentMonth,
                0, // not fixed
                "GOOGLE_WALLET",
                cur.code,
                originalAmount,
                rate
        );

        db.insertTransaction(t);

        // Notify user about intercepted expense
        showWalletSuccessNotification(context, merchant, originalAmount, cur);

        // Check if budget limit reached
        BudgetManager.checkBudgetAndNotify(context, convertedAmount);

        // Update UI in-process without global broadcast
        notifyTransactionAddedUI();

        return true;
    }

    public static CurrencyItem detectCurrencyInText(DatabaseHelper db, String text) {
        if (text == null || text.isEmpty()) return db.getDefaultCurrency();
        String upper = text.toUpperCase(Locale.getDefault());
        List<CurrencyItem> all = db.getAllCurrencies();
        for (CurrencyItem c : all) {
            if (c.code != null && !c.code.isEmpty() && upper.contains(c.code.toUpperCase(Locale.getDefault()))) {
                return c;
            }
        }
        if (text.contains("€")) {
            CurrencyItem eur = db.getCurrencyByCode("EUR");
            if (eur != null) return eur;
        }
        if (upper.contains("US$")) {
            CurrencyItem usd = db.getCurrencyByCode("USD");
            if (usd != null) return usd;
        }
        return db.getDefaultCurrency();
    }

    public static double extractAmount(String text) {
        if (text == null || text.isEmpty()) return 0;

        Pattern pattern = Pattern.compile("(?:[\\$€£]|MXN|USD|EUR|COP|GTQ|PEN|ARS|UYU|CLP)?\\s*([0-9]{1,3}(?:[.,][0-9]{3})*(?:[.,][0-9]{1,2}))\\s*(?:MXN|USD|EUR|COP|GTQ|PEN|ARS|UYU|CLP|pesos|dólares|dolares)?", Pattern.CASE_INSENSITIVE);
        Matcher matcher = pattern.matcher(text);

        double foundAmount = 0;
        while (matcher.find()) {
            try {
                String match = matcher.group(1);
                if (match != null) {
                    if (match.contains(",") && match.contains(".")) {
                        match = match.replace(",", "");
                    } else if (match.contains(",")) {
                        match = match.replace(",", ".");
                    }
                    double val = Double.parseDouble(match);
                    if (val > 0) {
                        foundAmount = val;
                    }
                }
            } catch (Exception ignored) {}
        }

        return foundAmount;
    }

    private static String extractMerchant(String title, String text) {
        if (title != null && !title.isEmpty() && !title.equalsIgnoreCase("Google Wallet") && !title.equalsIgnoreCase("Google Pay")) {
            return title.trim();
        }

        if (text != null && !text.isEmpty()) {
            Pattern pattern = Pattern.compile("(?:en|a|para)\\s+([^.,\\n]+)", Pattern.CASE_INSENSITIVE);
            Matcher matcher = pattern.matcher(text);
            if (matcher.find()) {
                String m = matcher.group(1);
                if (m != null) return m.trim();
            }
        }
        return "Comercio Google Wallet";
    }

    private static void showWalletSuccessNotification(Context context, String merchant, double amount, CurrencyItem cur) {
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        BudgetManager.createNotificationChannelCompat(nm, CHANNEL_WALLET, "Detección Google Wallet", 3);
        Notification.Builder builder = BudgetManager.createBuilderCompat(context, CHANNEL_WALLET);

        String sym = cur != null ? cur.symbol : "$";
        String code = cur != null ? cur.code : "MXN";
        String msg = String.format(Locale.getDefault(), "Gasto de %s%.2f %s en %s descontado automáticamente.", sym, amount, code, merchant);

        builder.setContentTitle("💳 Compra Wallet Registrada")
                .setContentText(msg)
                .setSmallIcon(android.R.drawable.stat_notify_more)
                .setAutoCancel(true)
                .setPriority(Notification.PRIORITY_DEFAULT);

        nm.notify((int) System.currentTimeMillis(), builder.build());
    }
}
