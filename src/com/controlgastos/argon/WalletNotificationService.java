package com.controlgastos.argon;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class WalletNotificationService extends NotificationListenerService {

    public static final String ACTION_TRANSACTION_ADDED = "com.controlgastos.argon.TRANSACTION_ADDED";
    public static final String EXTRA_OPEN_ACTION = "extra_open_action";
    public static final String ACTION_TRANSPORT_EXPENSE = "ACTION_TRANSPORT_EXPENSE";
    public static final String EXTRA_PREFILL_APP = "extra_prefill_app";
    public static final String EXTRA_PREFILL_DESC = "extra_prefill_desc";
    public static final String EXTRA_PREFILL_CATEGORY = "extra_prefill_category";
    public static final String EXTRA_PREFILL_AMOUNT = "extra_prefill_amount";
    public static final String EXTRA_PREFILL_CURRENCY = "extra_prefill_currency";

    private static final String CHANNEL_WALLET = "argon_wallet_channel";
    private static final String CHANNEL_TRANSPORT = "argon_transport_prompt_channel";

    // Known Google Wallet packages
    private static final String[] WALLET_PACKAGES = {
            "com.google.android.apps.walletnfcrel",
            "com.google.commerce.tapandpay.android",
            "com.google.android.apps.wallet",
            "com.google.android.apps.nfcpay"
    };

    // Known Transport / Ride-hailing packages
    private static final String[] TRANSPORT_PACKAGES = {
            "com.ubercab",
            "com.ubercab.uberlite",
            "com.didiglobal.passenger",
            "com.cabify.rider",
            "sinet.startup.inDriver",
            "me.lyft.android",
            "ee.mtakso.client",
            "com.beat.passenger",
            "com.taxis99"
    };

    private static long lastProcessedTimestamp = 0;
    private static String lastProcessedKey = "";

    private static long lastTransportTimestamp = 0;
    private static String lastTransportApp = "";

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        if (sbn == null) return;

        String packageName = sbn.getPackageName();
        if (packageName == null || packageName.equals(getPackageName())) return;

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

        String lower = combined.toLowerCase(Locale.getDefault());

        // 1. Check if package matches Google Wallet or title/text contains wallet/google pay
        boolean isWallet = false;
        for (String pkg : WALLET_PACKAGES) {
            if (packageName.equalsIgnoreCase(pkg)) {
                isWallet = true;
                break;
            }
        }

        if (!isWallet) {
            if (lower.contains("google wallet") || lower.contains("google pay") || lower.contains("billetera de google")) {
                isWallet = true;
            }
        }

        if (isWallet) {
            processWalletNotification(this, title, text, combined);
            return;
        }

        // 2. Check if notification is from a transport / ride-hailing app (Uber, DiDi, Cabify, inDrive, Lyft, etc.)
        DatabaseHelper db = DatabaseHelper.getInstance(this);
        if (!"1".equals(db.getSetting("transport_notif_enabled", "1"))) {
            return;
        }

        // Ignore food delivery apps like Uber Eats so transport prompt stays accurate
        if (packageName.equalsIgnoreCase("com.ubercab.eats") || lower.contains("uber eats") || lower.contains("didi food")) {
            return;
        }

        String transportApp = detectTransportApp(packageName, lower);
        if (transportApp != null) {
            processTransportNotification(this, transportApp, title, text, combined, false);
        }
    }

    private static String detectTransportApp(String packageName, String lowerText) {
        if (packageName != null) {
            String lowerPkg = packageName.toLowerCase(Locale.getDefault());
            if (lowerPkg.contains("ubercab")) return "Uber";
            if (lowerPkg.contains("didi")) return "DiDi";
            if (lowerPkg.contains("cabify")) return "Cabify";
            if (lowerPkg.contains("indriver")) return "inDrive";
            if (lowerPkg.contains("lyft")) return "Lyft";
            if (lowerPkg.contains("mtakso") || lowerPkg.contains("bolt")) return "Bolt";
            if (lowerPkg.contains("beat")) return "Beat";
            if (lowerPkg.contains("taxis99")) return "99";

            for (String pkg : TRANSPORT_PACKAGES) {
                if (packageName.equalsIgnoreCase(pkg)) {
                    return "Transporte";
                }
            }
        }

        // Fallback keyword detection for ride/transport notifications
        boolean hasRideContext = lowerText.contains("viaje") || lowerText.contains("conductor")
                || lowerText.contains("destino") || lowerText.contains("tarifa")
                || lowerText.contains("trip") || lowerText.contains("ride")
                || lowerText.contains("driver") || lowerText.contains("llegaste");

        if (lowerText.contains("uber") && hasRideContext) return "Uber";
        if (lowerText.contains("didi") && hasRideContext) return "DiDi";
        if (lowerText.contains("cabify")) return "Cabify";
        if (lowerText.contains("indrive") || lowerText.contains("indriver")) return "inDrive";
        if (lowerText.contains("lyft") && hasRideContext) return "Lyft";
        if (lowerText.contains("gracias por viajar") || lowerText.contains("viaje finalizado") || lowerText.contains("recibo de tu viaje")) {
            return "Transporte";
        }

        return null;
    }

    public static boolean processTransportNotification(Context context, String appName, String title, String text, String fullContent, boolean isSimulation) {
        if (appName == null || appName.trim().isEmpty()) {
            appName = "Transporte";
        }

        // Cooldown of 3 minutes for real notifications from the same transport app so live trip updates don't spam
        long now = System.currentTimeMillis();
        if (!isSimulation && appName.equalsIgnoreCase(lastTransportApp) && (now - lastTransportTimestamp < 180000)) {
            return false;
        }
        if (!isSimulation) {
            lastTransportApp = appName;
            lastTransportTimestamp = now;
        }

        DatabaseHelper db = DatabaseHelper.getInstance(context);
        double detectedAmount = extractAmount(fullContent);
        CurrencyItem detectedCur = detectCurrencyInText(db, fullContent);

        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return false;

        BudgetManager.createNotificationChannelCompat(nm, CHANNEL_TRANSPORT, "Preguntas de Gasto en Transporte (Uber/DiDi)", 4);

        Intent openIntent = new Intent(context, MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
        openIntent.putExtra(EXTRA_OPEN_ACTION, ACTION_TRANSPORT_EXPENSE);
        openIntent.putExtra(EXTRA_PREFILL_APP, appName);
        openIntent.putExtra(EXTRA_PREFILL_DESC, "Viaje en " + appName);
        openIntent.putExtra(EXTRA_PREFILL_CATEGORY, "Transporte");
        if (detectedAmount > 0) {
            openIntent.putExtra(EXTRA_PREFILL_AMOUNT, detectedAmount);
        }
        if (detectedCur != null) {
            openIntent.putExtra(EXTRA_PREFILL_CURRENCY, detectedCur.code);
        }

        int reqCode = (int) (40000 + (now % 10000));
        PendingIntent pi = PendingIntent.getActivity(
                context,
                reqCode,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? 0x04000000 : 0)
        );

        Notification.Builder builder = BudgetManager.createBuilderCompat(context, CHANNEL_TRANSPORT);

        String notifTitle = "🚗 Viaje en " + appName + " detectado";
        String notifMsg;
        if (detectedAmount > 0 && detectedCur != null) {
            notifMsg = String.format(Locale.getDefault(),
                    "¿Cuánto gastaste en tu transporte? Detectamos %s%.2f %s. Toca para confirmar o editar.",
                    detectedCur.symbol, detectedAmount, detectedCur.code);
        } else {
            notifMsg = "¿Cuánto gastaste en tu viaje de " + appName + "? Toca aquí para añadir el gasto.";
        }

        builder.setContentTitle(notifTitle)
                .setContentText(notifMsg)
                .setSmallIcon(android.R.drawable.ic_menu_directions)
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

        nm.notify(4001, builder.build());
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

        // Broadcast to update UI immediately
        Intent broadcast = new Intent(ACTION_TRANSACTION_ADDED);
        context.sendBroadcast(broadcast);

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

        Pattern pattern = Pattern.compile("(?:[\\$€£]|MXN|USD|EUR|COP|GTQ|PEN|ARS)?\\s*([0-9]{1,3}(?:[.,][0-9]{3})*(?:[.,][0-9]{1,2}))\\s*(?:MXN|USD|EUR|COP|GTQ|PEN|ARS|pesos|dólares|dolares)?", Pattern.CASE_INSENSITIVE);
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
