package com.controlgastos.argon;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class WalletNotificationService extends NotificationListenerService {

    public static final String ACTION_TRANSACTION_ADDED = "com.controlgastos.argon.TRANSACTION_ADDED";
    private static final String CHANNEL_WALLET = "argon_wallet_channel";

    // Known Google Wallet packages
    private static final String[] WALLET_PACKAGES = {
            "com.google.android.apps.walletnfcrel",
            "com.google.commerce.tapandpay.android",
            "com.google.android.apps.wallet",
            "com.google.android.apps.nfcpay"
    };

    private static long lastProcessedTimestamp = 0;
    private static String lastProcessedKey = "";

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        if (sbn == null) return;

        String packageName = sbn.getPackageName();
        if (packageName == null) return;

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

        // Check if package matches Google Wallet or title/text contains wallet/google pay
        boolean isWallet = false;
        for (String pkg : WALLET_PACKAGES) {
            if (packageName.equalsIgnoreCase(pkg)) {
                isWallet = true;
                break;
            }
        }

        if (!isWallet) {
            String lower = combined.toLowerCase(Locale.getDefault());
            if (lower.contains("google wallet") || lower.contains("google pay") || lower.contains("billetera de google")) {
                isWallet = true;
            }
        }

        if (isWallet) {
            processWalletNotification(this, title, text, combined);
        }
    }

    public static boolean processWalletNotification(Context context, String title, String text, String fullContent) {
        double amount = extractAmount(fullContent);
        if (amount <= 0) {
            return false;
        }

        // Duplicate prevention within 5 seconds
        String currentKey = title + ":" + amount;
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
        String currentDateTime = DatabaseHelper.getCurrentDateTime();
        String currentMonth = DatabaseHelper.getCurrentMonthYear();

        Transaction t = new Transaction(
                Transaction.TYPE_EXPENSE,
                amount,
                "Google Wallet",
                merchant,
                currentDateTime,
                currentMonth,
                0, // not fixed
                "GOOGLE_WALLET"
        );

        db.insertTransaction(t);

        // Notify user about intercepted expense
        showWalletSuccessNotification(context, merchant, amount);

        // Check if budget limit reached
        BudgetManager.checkBudgetAndNotify(context, amount);

        // Broadcast to update UI immediately
        Intent broadcast = new Intent(ACTION_TRANSACTION_ADDED);
        context.sendBroadcast(broadcast);

        return true;
    }

    public static double extractAmount(String text) {
        if (text == null || text.isEmpty()) return 0;

        Pattern pattern = Pattern.compile("(?:[\\$€£]|MXN|USD|EUR)?\\s*([0-9]{1,3}(?:[.,][0-9]{3})*(?:[.,][0-9]{1,2}))\\s*(?:MXN|USD|EUR|pesos)?", Pattern.CASE_INSENSITIVE);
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

    private static void showWalletSuccessNotification(Context context, String merchant, double amount) {
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        BudgetManager.createNotificationChannelCompat(nm, CHANNEL_WALLET, "Detección Google Wallet", 3);
        Notification.Builder builder = BudgetManager.createBuilderCompat(context, CHANNEL_WALLET);

        String msg = String.format(Locale.getDefault(), "Gasto de $%.2f en %s descontado automáticamente de tus ingresos.", amount, merchant);

        builder.setContentTitle("💳 Compra Wallet Registrada")
                .setContentText(msg)
                .setSmallIcon(android.R.drawable.stat_notify_more)
                .setAutoCancel(true)
                .setPriority(Notification.PRIORITY_DEFAULT);

        nm.notify((int) System.currentTimeMillis(), builder.build());
    }
}
