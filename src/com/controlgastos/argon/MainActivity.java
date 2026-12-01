package com.controlgastos.argon;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.TimePicker;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public class MainActivity extends Activity {

    private static final int REQ_EXPORT_BACKUP_FILE = 5001;
    private static final int REQ_IMPORT_BACKUP_FILE = 5002;
    private static final int REQ_POST_NOTIFICATIONS = 7001;

    private DatabaseHelper db;

    // Navigation Tabs
    private Button tabDashboard, tabHistory, tabCategories, tabRecurring, tabBackup, tabSettings;
    private View viewTabDashboard, viewTabHistory, viewTabCategories, viewTabRecurring, viewTabBackup, viewTabSettings;

    // Dashboard Views
    private TextView tvBalanceLabel, tvTotalBalance, tvOtherBaseBalancesBanner, tvMonthIncome, tvMonthExpense;
    private ProgressBar pbBudgetProgress;
    private TextView tvBudgetStatus, tvWalletStatusBadge, tvEmptyRecent;
    private LinearLayout llReviewTrayCard, llReviewTrayList, llRecentTransactions;
    private Button btnConfigLimit, btnEnableWalletPermission, btnSimulateWallet, btnQuickExpense, btnQuickIncome;

    // History Views
    private TextView tvSelectedMonth, tvHistoryMonthIncome, tvHistoryMonthExpense, tvHistoryMonthNet;
    private Button btnPrevMonth, btnNextMonth, btnFilterAll, btnFilterExpense, btnFilterIncome, btnFilterWallet;
    private LinearLayout llHistoryTransactions;
    private Calendar currentSelectedCal;
    private String currentFilterType = "ALL";

    // Categories Views
    private Button btnCatPeriodMonth, btnCatPeriodAll, btnCatPrevMonth, btnCatNextMonth;
    private Button btnCatTypeExpense, btnCatTypeIncome;
    private LinearLayout llCatMonthSelector, llCategoriesList;
    private TextView tvCatSelectedMonth, tvCatBannerLabel, tvCatBannerSub, tvCatGrandTotal;
    private Calendar catSelectedCal;
    private boolean catFilterByMonth = true;
    private String catCurrentType = Transaction.TYPE_EXPENSE;

    // Recurring & Reminders Views
    private Button btnAddFixed, btnAddReminder, btnRecurringConfigDaily, btnRecurringOpenDailyNow;
    private TextView tvRecurringDailyStatus;
    private LinearLayout llFixedList, llRemindersList;

    // Backup & Restore Views
    private TextView tvBackupSummaryStats, tvBackupStatus, tvBackupPrivacyNotice;
    private CheckBox cbEncryptBackup;
    private EditText etBackupPassword;
    private RadioButton rbRestoreMerge, rbRestoreReplace;
    private Button btnExportBackupFile, btnShareBackupFile, btnImportBackupFile, btnRestoreFromText, btnRevertLastRestore;

    // Settings Views
    private Button btnSettingsOpenAccess, btnSettingsSimulateTest, btnSettingsSimulateTransport, btnSettingsSetLimit;
    private CheckBox cbWalletAutoSave, cbTransportNotifEnabled, cbShoppingNotifEnabled, cbDailyCheckinEnabled;
    private TextView tvDailyCheckinTimeStatus;
    private Button btnPickDailyCheckinTime, btnTestDailyCheckin, btnAddCurrency;
    private LinearLayout llCurrenciesList;
    private boolean suppressSettingsCheckboxCallbacks = false;

    // Sequential registration queue for Daily Check-in
    private final List<String> pendingDailyBatchTypes = new ArrayList<>();
    private int dailyBatchTotal = 0;

    // Safe in-process listener for live wallet/notification updates
    private final WalletNotificationService.OnTransactionAddedListener walletTransactionListener =
            new WalletNotificationService.OnTransactionAddedListener() {
                @Override
                public void onTransactionAdded() {
                    refreshAllData();
                }
            };

    private interface CurrencySavedListener {
        void onCurrencySaved(String savedCode);
    }

    private interface TransactionSavedListener {
        void onTransactionSaved(String txUuid);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        db = DatabaseHelper.getInstance(this);
        currentSelectedCal = Calendar.getInstance();
        catSelectedCal = Calendar.getInstance();

        initViews();
        setupNavigation();
        setupActions();

        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, REQ_POST_NOTIFICATIONS);
            }
        }

        // Evaluate monthly recurring transactions safely
        FixedTransactionsManager.ProcessResult recRes = FixedTransactionsManager.evaluateAndProcessMonthlyFixed(this);
        if (recRes.autoAppliedCount > 0) {
            Toast.makeText(this, "Se aplicaron " + recRes.autoAppliedCount + " movimientos fijos programados.", Toast.LENGTH_SHORT).show();
        }
        if (recRes.pendingMultiPeriodPreview != null && !recRes.pendingMultiPeriodPreview.isEmpty()) {
            showOverdueRecurringPreviewDialog(recRes.pendingMultiPeriodPreview);
        }

        // Reconcile reminders & daily check-in
        ReminderManager.rescheduleAll(this);

        WalletNotificationService.setOnTransactionAddedListener(walletTransactionListener);

        refreshAllData();
        refreshSettingsView();

        // First-run initial currency prompt ONLY for brand-new installations (existing upgraded users keep their setup)
        if ("0".equals(db.getSetting("initial_currency_configured", "1"))) {
            showInitialCurrencySetupDialog();
        }

        handleIncomingIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIncomingIntent(intent);
    }

    private void handleIncomingIntent(Intent intent) {
        if (intent == null) return;
        String action = intent.getStringExtra(WalletNotificationService.EXTRA_OPEN_ACTION);
        if (action == null || action.isEmpty()) return;

        intent.removeExtra(WalletNotificationService.EXTRA_OPEN_ACTION);

        if (WalletNotificationService.ACTION_OPEN_REVIEW_TRAY.equals(action)) {
            switchTab(0);
            refreshAllData();
        } else if (WalletNotificationService.ACTION_APP_EXPENSE_PROMPT.equals(action)) {
            String appName = intent.getStringExtra(WalletNotificationService.EXTRA_PREFILL_APP);
            String desc = intent.getStringExtra(WalletNotificationService.EXTRA_PREFILL_DESC);
            String cat = intent.getStringExtra(WalletNotificationService.EXTRA_PREFILL_CATEGORY);
            String kind = intent.getStringExtra(WalletNotificationService.EXTRA_PREFILL_KIND);
            long amtMinor = intent.getLongExtra(WalletNotificationService.EXTRA_PREFILL_AMOUNT_MINOR, 0L);
            String curCode = intent.getStringExtra(WalletNotificationService.EXTRA_PREFILL_CURRENCY);
            if (appName == null || appName.isEmpty()) appName = "Compra";
            if (desc == null || desc.isEmpty()) desc = "Gasto en " + appName;
            if (cat == null || cat.isEmpty()) cat = "Compras";

            String iconPrefix = "🛍️";
            String sourceTag = "SHOPPING_NOTIF";
            if (WalletNotificationService.KIND_TRANSPORT.equals(kind)) {
                iconPrefix = "🚗";
                sourceTag = "TRANSPORT_NOTIF";
            } else if (WalletNotificationService.KIND_DELIVERY.equals(kind)) {
                iconPrefix = "🍔";
                sourceTag = "DELIVERY_NOTIF";
            }

            showAddTransactionDialog(
                    Transaction.TYPE_EXPENSE,
                    iconPrefix + " ¿Cuánto gastaste en " + appName + "?",
                    "Se detectó una notificación de " + appName + ". Confirma o ingresa el monto y selecciona la moneda.",
                    desc,
                    cat,
                    amtMinor,
                    curCode,
                    sourceTag,
                    false,
                    null
            );
        } else if (ReminderReceiver.ACTION_DAILY_CHECKIN.equals(action)) {
            showDailyCheckinDialog();
        } else if (ReminderReceiver.ACTION_QUICK_EXPENSE.equals(action)) {
            showAddTransactionDialog(Transaction.TYPE_EXPENSE);
        } else if (ReminderReceiver.ACTION_QUICK_INCOME.equals(action)) {
            showAddTransactionDialog(Transaction.TYPE_INCOME);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateWalletPermissionBadge();
        refreshAllData();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        WalletNotificationService.setOnTransactionAddedListener(null);
    }

    private void initViews() {
        tabDashboard = (Button) findViewById(R.id.tabDashboard);
        tabHistory = (Button) findViewById(R.id.tabHistory);
        tabCategories = (Button) findViewById(R.id.tabCategories);
        tabRecurring = (Button) findViewById(R.id.tabRecurring);
        tabBackup = (Button) findViewById(R.id.tabBackup);
        tabSettings = (Button) findViewById(R.id.tabSettings);

        viewTabDashboard = findViewById(R.id.viewTabDashboard);
        viewTabHistory = findViewById(R.id.viewTabHistory);
        viewTabCategories = findViewById(R.id.viewTabCategories);
        viewTabRecurring = findViewById(R.id.viewTabRecurring);
        viewTabBackup = findViewById(R.id.viewTabBackup);
        viewTabSettings = findViewById(R.id.viewTabSettings);

        // Dashboard
        tvBalanceLabel = (TextView) findViewById(R.id.tvBalanceLabel);
        tvTotalBalance = (TextView) findViewById(R.id.tvTotalBalance);
        tvOtherBaseBalancesBanner = (TextView) findViewById(R.id.tvOtherBaseBalancesBanner);
        tvMonthIncome = (TextView) findViewById(R.id.tvMonthIncome);
        tvMonthExpense = (TextView) findViewById(R.id.tvMonthExpense);
        pbBudgetProgress = (ProgressBar) findViewById(R.id.pbBudgetProgress);
        tvBudgetStatus = (TextView) findViewById(R.id.tvBudgetStatus);
        tvWalletStatusBadge = (TextView) findViewById(R.id.tvWalletStatusBadge);
        tvEmptyRecent = (TextView) findViewById(R.id.tvEmptyRecent);
        llReviewTrayCard = (LinearLayout) findViewById(R.id.llReviewTrayCard);
        llReviewTrayList = (LinearLayout) findViewById(R.id.llReviewTrayList);
        llRecentTransactions = (LinearLayout) findViewById(R.id.llRecentTransactions);
        btnConfigLimit = (Button) findViewById(R.id.btnConfigLimit);
        btnEnableWalletPermission = (Button) findViewById(R.id.btnEnableWalletPermission);
        btnSimulateWallet = (Button) findViewById(R.id.btnSimulateWallet);
        btnQuickExpense = (Button) findViewById(R.id.btnQuickExpense);
        btnQuickIncome = (Button) findViewById(R.id.btnQuickIncome);

        // History
        tvSelectedMonth = (TextView) findViewById(R.id.tvSelectedMonth);
        tvHistoryMonthIncome = (TextView) findViewById(R.id.tvHistoryMonthIncome);
        tvHistoryMonthExpense = (TextView) findViewById(R.id.tvHistoryMonthExpense);
        tvHistoryMonthNet = (TextView) findViewById(R.id.tvHistoryMonthNet);
        btnPrevMonth = (Button) findViewById(R.id.btnPrevMonth);
        btnNextMonth = (Button) findViewById(R.id.btnNextMonth);
        btnFilterAll = (Button) findViewById(R.id.btnFilterAll);
        btnFilterExpense = (Button) findViewById(R.id.btnFilterExpense);
        btnFilterIncome = (Button) findViewById(R.id.btnFilterIncome);
        btnFilterWallet = (Button) findViewById(R.id.btnFilterWallet);
        llHistoryTransactions = (LinearLayout) findViewById(R.id.llHistoryTransactions);

        // Categories
        btnCatPeriodMonth = (Button) findViewById(R.id.btnCatPeriodMonth);
        btnCatPeriodAll = (Button) findViewById(R.id.btnCatPeriodAll);
        btnCatPrevMonth = (Button) findViewById(R.id.btnCatPrevMonth);
        btnCatNextMonth = (Button) findViewById(R.id.btnCatNextMonth);
        btnCatTypeExpense = (Button) findViewById(R.id.btnCatTypeExpense);
        btnCatTypeIncome = (Button) findViewById(R.id.btnCatTypeIncome);
        llCatMonthSelector = (LinearLayout) findViewById(R.id.llCatMonthSelector);
        llCategoriesList = (LinearLayout) findViewById(R.id.llCategoriesList);
        tvCatSelectedMonth = (TextView) findViewById(R.id.tvCatSelectedMonth);
        tvCatBannerLabel = (TextView) findViewById(R.id.tvCatBannerLabel);
        tvCatBannerSub = (TextView) findViewById(R.id.tvCatBannerSub);
        tvCatGrandTotal = (TextView) findViewById(R.id.tvCatGrandTotal);

        // Recurring & Reminders
        btnAddFixed = (Button) findViewById(R.id.btnAddFixed);
        btnAddReminder = (Button) findViewById(R.id.btnAddReminder);
        llFixedList = (LinearLayout) findViewById(R.id.llFixedList);
        llRemindersList = (LinearLayout) findViewById(R.id.llRemindersList);
        tvRecurringDailyStatus = (TextView) findViewById(R.id.tvRecurringDailyStatus);
        btnRecurringConfigDaily = (Button) findViewById(R.id.btnRecurringConfigDaily);
        btnRecurringOpenDailyNow = (Button) findViewById(R.id.btnRecurringOpenDailyNow);

        // Backup & Restore
        tvBackupSummaryStats = (TextView) findViewById(R.id.tvBackupSummaryStats);
        tvBackupStatus = (TextView) findViewById(R.id.tvBackupStatus);
        tvBackupPrivacyNotice = (TextView) findViewById(R.id.tvBackupPrivacyNotice);
        cbEncryptBackup = (CheckBox) findViewById(R.id.cbEncryptBackup);
        etBackupPassword = (EditText) findViewById(R.id.etBackupPassword);
        rbRestoreMerge = (RadioButton) findViewById(R.id.rbRestoreMerge);
        rbRestoreReplace = (RadioButton) findViewById(R.id.rbRestoreReplace);
        btnExportBackupFile = (Button) findViewById(R.id.btnExportBackupFile);
        btnShareBackupFile = (Button) findViewById(R.id.btnShareBackupFile);
        btnImportBackupFile = (Button) findViewById(R.id.btnImportBackupFile);
        btnRestoreFromText = (Button) findViewById(R.id.btnRestoreFromText);
        btnRevertLastRestore = (Button) findViewById(R.id.btnRevertLastRestore);

        // Settings
        btnSettingsOpenAccess = (Button) findViewById(R.id.btnSettingsOpenAccess);
        btnSettingsSimulateTest = (Button) findViewById(R.id.btnSettingsSimulateTest);
        btnSettingsSimulateTransport = (Button) findViewById(R.id.btnSettingsSimulateTransport);
        btnSettingsSetLimit = (Button) findViewById(R.id.btnSettingsSetLimit);
        cbWalletAutoSave = (CheckBox) findViewById(R.id.cbWalletAutoSave);
        cbTransportNotifEnabled = (CheckBox) findViewById(R.id.cbTransportNotifEnabled);
        cbShoppingNotifEnabled = (CheckBox) findViewById(R.id.cbShoppingNotifEnabled);
        cbDailyCheckinEnabled = (CheckBox) findViewById(R.id.cbDailyCheckinEnabled);
        tvDailyCheckinTimeStatus = (TextView) findViewById(R.id.tvDailyCheckinTimeStatus);
        btnPickDailyCheckinTime = (Button) findViewById(R.id.btnPickDailyCheckinTime);
        btnTestDailyCheckin = (Button) findViewById(R.id.btnTestDailyCheckin);
        btnAddCurrency = (Button) findViewById(R.id.btnAddCurrency);
        llCurrenciesList = (LinearLayout) findViewById(R.id.llCurrenciesList);
    }

    private void setupNavigation() {
        tabDashboard.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { switchTab(0); } });
        tabHistory.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { switchTab(1); } });
        tabCategories.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { switchTab(2); } });
        tabRecurring.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { switchTab(3); } });
        tabBackup.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { switchTab(4); } });
        tabSettings.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { switchTab(5); } });
    }

    private void switchTab(int index) {
        int activeBg = R.drawable.bg_button_primary;
        int inactiveBg = R.drawable.bg_card;
        int activeText = Color.WHITE;
        int inactiveText = Color.parseColor("#5E72E4");

        tabDashboard.setBackgroundResource(index == 0 ? activeBg : inactiveBg);
        tabDashboard.setTextColor(index == 0 ? activeText : inactiveText);
        tabHistory.setBackgroundResource(index == 1 ? activeBg : inactiveBg);
        tabHistory.setTextColor(index == 1 ? activeText : inactiveText);
        tabCategories.setBackgroundResource(index == 2 ? activeBg : inactiveBg);
        tabCategories.setTextColor(index == 2 ? activeText : inactiveText);
        tabRecurring.setBackgroundResource(index == 3 ? activeBg : inactiveBg);
        tabRecurring.setTextColor(index == 3 ? activeText : inactiveText);
        tabBackup.setBackgroundResource(index == 4 ? activeBg : inactiveBg);
        tabBackup.setTextColor(index == 4 ? activeText : inactiveText);
        tabSettings.setBackgroundResource(index == 5 ? activeBg : inactiveBg);
        tabSettings.setTextColor(index == 5 ? activeText : inactiveText);

        viewTabDashboard.setVisibility(index == 0 ? View.VISIBLE : View.GONE);
        viewTabHistory.setVisibility(index == 1 ? View.VISIBLE : View.GONE);
        viewTabCategories.setVisibility(index == 2 ? View.VISIBLE : View.GONE);
        viewTabRecurring.setVisibility(index == 3 ? View.VISIBLE : View.GONE);
        viewTabBackup.setVisibility(index == 4 ? View.VISIBLE : View.GONE);
        viewTabSettings.setVisibility(index == 5 ? View.VISIBLE : View.GONE);

        if (index == 0) refreshAllData();
        if (index == 1) refreshHistoryView();
        if (index == 2) refreshCategoriesView();
        if (index == 3) refreshRecurringView();
        if (index == 4) refreshBackupView();
        if (index == 5) refreshSettingsView();
    }

    private void setupActions() {
        btnQuickExpense.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showAddTransactionDialog(Transaction.TYPE_EXPENSE); }
        });
        btnQuickIncome.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showAddTransactionDialog(Transaction.TYPE_INCOME); }
        });

        View.OnClickListener limitClickListener = new View.OnClickListener() {
            @Override public void onClick(View v) { showSetLimitDialog(); }
        };
        btnConfigLimit.setOnClickListener(limitClickListener);
        btnSettingsSetLimit.setOnClickListener(limitClickListener);

        View.OnClickListener walletPermListener = new View.OnClickListener() {
            @Override public void onClick(View v) { openNotificationSettings(); }
        };
        btnEnableWalletPermission.setOnClickListener(walletPermListener);
        btnSettingsOpenAccess.setOnClickListener(walletPermListener);

        View.OnClickListener simulateListener = new View.OnClickListener() {
            @Override public void onClick(View v) { showSimulateWalletDialog(); }
        };
        btnSimulateWallet.setOnClickListener(simulateListener);
        btnSettingsSimulateTest.setOnClickListener(simulateListener);

        // History
        btnPrevMonth.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { currentSelectedCal.add(Calendar.MONTH, -1); refreshHistoryView(); }
        });
        btnNextMonth.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { currentSelectedCal.add(Calendar.MONTH, 1); refreshHistoryView(); }
        });
        btnFilterAll.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { setHistoryFilter("ALL"); } });
        btnFilterExpense.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { setHistoryFilter("EXPENSE"); } });
        btnFilterIncome.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { setHistoryFilter("INCOME"); } });
        btnFilterWallet.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { setHistoryFilter("GOOGLE_WALLET"); } });

        // Categories
        btnCatPeriodMonth.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { catFilterByMonth = true; refreshCategoriesView(); }
        });
        btnCatPeriodAll.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { catFilterByMonth = false; refreshCategoriesView(); }
        });
        btnCatPrevMonth.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { catSelectedCal.add(Calendar.MONTH, -1); refreshCategoriesView(); }
        });
        btnCatNextMonth.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { catSelectedCal.add(Calendar.MONTH, 1); refreshCategoriesView(); }
        });
        btnCatTypeExpense.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { catCurrentType = Transaction.TYPE_EXPENSE; refreshCategoriesView(); }
        });
        btnCatTypeIncome.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { catCurrentType = Transaction.TYPE_INCOME; refreshCategoriesView(); }
        });

        // Recurring & Reminders
        btnAddFixed.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showAddOrEditFixedDialog(null); }
        });
        btnAddReminder.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showAddOrEditReminderDialog(null); }
        });

        // Backup & Restore
        cbEncryptBackup.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                etBackupPassword.setVisibility(isChecked ? View.VISIBLE : View.GONE);
                tvBackupPrivacyNotice.setText(isChecked
                        ? "🔐 Cifrado autenticado AES-256-GCM activo (PBKDF2 100k iteraciones + sal/nonce aleatorios). Tu contraseña nunca se almacena; recuérdala para poder restaurar."
                        : "⚠️ Aviso: Un respaldo .json sin cifrar contiene información financiera privada en texto legible. Activa el cifrado con contraseña antes de enviarlo por internet.");
            }
        });

        btnExportBackupFile.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { startExportBackupFile(); }
        });
        btnShareBackupFile.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { shareBackupSafely(); }
        });
        btnImportBackupFile.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { startImportBackupFile(); }
        });
        btnRestoreFromText.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showRestoreFromTextDialog(); }
        });
        btnRevertLastRestore.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { confirmRevertLastRestore(); }
        });

        // Settings checkboxes
        cbWalletAutoSave.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                if (suppressSettingsCheckboxCallbacks) return;
                db.setSetting("wallet_auto_save", isChecked ? "1" : "0");
            }
        });

        cbTransportNotifEnabled.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                if (suppressSettingsCheckboxCallbacks) return;
                db.setSetting("transport_notif_enabled", isChecked ? "1" : "0");
            }
        });

        cbShoppingNotifEnabled.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                if (suppressSettingsCheckboxCallbacks) return;
                db.setSetting("shopping_notif_enabled", isChecked ? "1" : "0");
            }
        });

        btnSettingsSimulateTransport.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showSimulateTransportDialog(); }
        });

        cbDailyCheckinEnabled.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                if (suppressSettingsCheckboxCallbacks) return;
                db.setSetting("daily_checkin_enabled", isChecked ? "1" : "0");
                if (isChecked) {
                    ReminderManager.scheduleDailyCheckin(MainActivity.this);
                } else {
                    ReminderManager.cancelDailyCheckin(MainActivity.this);
                }
                refreshDailyCheckinUI();
            }
        });

        View.OnClickListener pickDailyTimeListener = new View.OnClickListener() {
            @Override public void onClick(View v) { showPickDailyCheckinTimeDialog(); }
        };
        btnPickDailyCheckinTime.setOnClickListener(pickDailyTimeListener);
        btnRecurringConfigDaily.setOnClickListener(pickDailyTimeListener);

        btnTestDailyCheckin.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ReminderReceiver.showDailyCheckinNotification(MainActivity.this);
                Toast.makeText(MainActivity.this, "Notificación diaria enviada. Tócala en la barra superior.", Toast.LENGTH_LONG).show();
            }
        });

        btnRecurringOpenDailyNow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showDailyCheckinDialog(); }
        });

        btnAddCurrency.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showAddEditCurrencyDialog(null, null); }
        });
    }

    private void setHistoryFilter(String filter) {
        currentFilterType = filter;
        btnFilterAll.setBackgroundResource("ALL".equals(filter) ? R.drawable.bg_button_primary : R.drawable.bg_card);
        btnFilterAll.setTextColor("ALL".equals(filter) ? Color.WHITE : Color.parseColor("#525F7F"));
        btnFilterExpense.setBackgroundResource("EXPENSE".equals(filter) ? R.drawable.bg_button_expense : R.drawable.bg_card);
        btnFilterExpense.setTextColor("EXPENSE".equals(filter) ? Color.WHITE : Color.parseColor("#525F7F"));
        btnFilterIncome.setBackgroundResource("INCOME".equals(filter) ? R.drawable.bg_button_income : R.drawable.bg_card);
        btnFilterIncome.setTextColor("INCOME".equals(filter) ? Color.WHITE : Color.parseColor("#525F7F"));
        btnFilterWallet.setBackgroundResource("GOOGLE_WALLET".equals(filter) ? R.drawable.bg_button_primary : R.drawable.bg_card);
        btnFilterWallet.setTextColor("GOOGLE_WALLET".equals(filter) ? Color.WHITE : Color.parseColor("#525F7F"));
        refreshHistoryView();
    }

    // -------------------- DASHBOARD & DATA REFRESH --------------------

    private void refreshAllData() {
        String currentMonth = DatabaseHelper.getCurrentMonthYear();
        CurrencyItem defCur = db.getDefaultCurrency();
        if (tvBalanceLabel != null) {
            tvBalanceLabel.setText("BALANCE DISPONIBLE (" + defCur.code + ")");
        }

        // 1. Exact integer minor-unit balance in active base currency
        long totalBalanceMinor = db.getTotalBalanceMinor();
        tvTotalBalance.setText(MoneyUtils.formatMoneyWithCode(totalBalanceMinor, defCur.scale, defCur.symbol, defCur.code));
        tvTotalBalance.setTextColor(Color.parseColor(totalBalanceMinor < 0 ? "#F5365C" : "#5E72E4"));

        // Show separate non-mixed historical base balances if any exist
        Map<String, Long> otherBases = db.getOtherBaseCurrencyBalancesMinor();
        if (tvOtherBaseBalancesBanner != null) {
            if (!otherBases.isEmpty()) {
                StringBuilder sb = new StringBuilder("Saldos históricos sin mezclar en otra moneda base: ");
                boolean first = true;
                for (Map.Entry<String, Long> entry : otherBases.entrySet()) {
                    if (!first) sb.append(" • ");
                    int sc = db.getCurrencyScale(entry.getKey());
                    String sym = db.getCurrencySymbol(entry.getKey());
                    sb.append(MoneyUtils.formatMoneyWithCode(entry.getValue(), sc, sym, entry.getKey()));
                    first = false;
                }
                tvOtherBaseBalancesBanner.setText(sb.toString());
                tvOtherBaseBalancesBanner.setVisibility(View.VISIBLE);
            } else {
                tvOtherBaseBalancesBanner.setVisibility(View.GONE);
            }
        }

        // 2. Month Income & Expense
        long mIncomeMinor = db.getMonthIncomeMinor(currentMonth);
        long mExpenseMinor = db.getMonthExpenseMinor(currentMonth);
        tvMonthIncome.setText(MoneyUtils.formatMoney(mIncomeMinor, defCur.scale, defCur.symbol));
        tvMonthExpense.setText(MoneyUtils.formatMoney(mExpenseMinor, defCur.scale, defCur.symbol));

        // 3. Budget Limit (exact BigDecimal ratio)
        long limitMinor = db.getMonthlyExpenseLimitMinor();
        if (limitMinor > 0) {
            BigDecimal pctBd = BigDecimal.valueOf(mExpenseMinor)
                    .multiply(new BigDecimal("100"))
                    .divide(BigDecimal.valueOf(limitMinor), 0, RoundingMode.HALF_UP);
            int progress = Math.min(100, Math.max(0, pctBd.intValue()));
            pbBudgetProgress.setProgress(progress);

            String spentFmt = MoneyUtils.formatMoney(mExpenseMinor, defCur.scale, defCur.symbol);
            String limitFmt = MoneyUtils.formatMoney(limitMinor, defCur.scale, defCur.symbol);
            if (mExpenseMinor >= limitMinor) {
                tvBudgetStatus.setText("⚠️ ¡Límite alcanzado! Gastado: " + spentFmt + " / " + limitFmt + " (" + pctBd.toPlainString() + "%)");
                tvBudgetStatus.setTextColor(Color.parseColor("#F5365C"));
            } else {
                tvBudgetStatus.setText("Gastado: " + spentFmt + " de " + limitFmt + " (" + progress + "% consumido)");
                tvBudgetStatus.setTextColor(Color.parseColor("#525F7F"));
            }
        } else {
            pbBudgetProgress.setProgress(0);
            tvBudgetStatus.setText("Límite mensual no configurado.");
            tvBudgetStatus.setTextColor(Color.parseColor("#8898AA"));
        }

        // 4. Review Tray & Recent List
        refreshReviewTray();
        refreshRecentList();
        updateWalletPermissionBadge();

        if (viewTabHistory.getVisibility() == View.VISIBLE) refreshHistoryView();
        if (viewTabCategories.getVisibility() == View.VISIBLE) refreshCategoriesView();
        if (viewTabRecurring.getVisibility() == View.VISIBLE) refreshRecurringView();
        if (viewTabBackup.getVisibility() == View.VISIBLE) refreshBackupView();
        if (viewTabSettings.getVisibility() == View.VISIBLE) refreshSettingsView();
    }

    private void refreshReviewTray() {
        if (llReviewTrayCard == null || llReviewTrayList == null) return;
        llReviewTrayList.removeAllViews();

        List<PendingNotificationItem> items = db.getReviewTrayItems(8);
        if (items.isEmpty()) {
            llReviewTrayCard.setVisibility(View.GONE);
            return;
        }

        llReviewTrayCard.setVisibility(View.VISIBLE);
        LayoutInflater inflater = LayoutInflater.from(this);

        for (final PendingNotificationItem item : items) {
            View v = inflater.inflate(R.layout.item_pending_notification, llReviewTrayList, false);
            TextView tvTitle = (TextView) v.findViewById(R.id.tvPendingTitle);
            TextView tvAmt = (TextView) v.findViewById(R.id.tvPendingAmount);
            TextView tvReason = (TextView) v.findViewById(R.id.tvPendingReason);
            Button btnAccept = (Button) v.findViewById(R.id.btnPendingAccept);
            Button btnEdit = (Button) v.findViewById(R.id.btnPendingEdit);
            Button btnUndoOrDismiss = (Button) v.findViewById(R.id.btnPendingUndoOrDismiss);

            final boolean isAutoSaved = PendingNotificationItem.STATUS_AUTO_SAVED.equals(item.status);
            String sym = db.getCurrencySymbol(item.detectedCurrencyCode);

            tvTitle.setText((item.merchantHint != null && !item.merchantHint.isEmpty() ? item.merchantHint : item.appName)
                    + " • " + item.suggestedCategory);
            if (item.detectedAmountMinor > 0) {
                tvAmt.setText("-" + MoneyUtils.formatMoneyWithCode(
                        item.detectedAmountMinor, item.detectedCurrencyScale, sym, item.detectedCurrencyCode));
            } else {
                tvAmt.setText("Monto por definir");
            }
            tvReason.setText(item.ambiguityReason != null ? item.ambiguityReason : item.createdAt);

            if (isAutoSaved) {
                // Already auto-recorded: allow confirming (hiding from tray), editing, or UNDOING!
                btnAccept.setText("✓ OK");
                btnUndoOrDismiss.setText("↶ Deshacer");

                btnAccept.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        db.updatePendingNotificationStatus(item.id, PendingNotificationItem.STATUS_ACCEPTED, item.linkedTransactionUuid);
                        refreshAllData();
                    }
                });

                btnEdit.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        // Delete auto-saved copy upon saving edited replacement
                        showAddTransactionDialog(
                                Transaction.TYPE_EXPENSE,
                                "✎ Editar Captura Automática",
                                "Al guardar se actualizará el movimiento capturado.",
                                item.merchantHint,
                                item.suggestedCategory,
                                item.detectedAmountMinor,
                                item.detectedCurrencyCode,
                                item.sourceType,
                                false,
                                new TransactionSavedListener() {
                                    @Override
                                    public void onTransactionSaved(String newTxUuid) {
                                        if (item.linkedTransactionUuid != null) {
                                            db.deleteTransactionByUuid(item.linkedTransactionUuid);
                                        }
                                        db.updatePendingNotificationStatus(item.id, PendingNotificationItem.STATUS_ACCEPTED, newTxUuid);
                                        refreshAllData();
                                    }
                                }
                        );
                    }
                });

                btnUndoOrDismiss.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        if (item.linkedTransactionUuid != null) {
                            db.deleteTransactionByUuid(item.linkedTransactionUuid);
                        }
                        db.updatePendingNotificationStatus(item.id, PendingNotificationItem.STATUS_UNDONE, null);
                        refreshAllData();
                        Toast.makeText(MainActivity.this, "↶ Captura automática deshecha.", Toast.LENGTH_SHORT).show();
                    }
                });
            } else {
                // PENDING review item
                if (item.detectedAmountMinor > 0) {
                    btnAccept.setVisibility(View.VISIBLE);
                    btnAccept.setText("✓ Aceptar");
                    btnAccept.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View view) {
                            acceptPendingNotificationDirectly(item);
                        }
                    });
                } else {
                    btnAccept.setVisibility(View.GONE);
                }

                btnEdit.setText(item.detectedAmountMinor > 0 ? "✎ Editar" : "➕ Completar");
                btnEdit.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        showAddTransactionDialog(
                                Transaction.TYPE_EXPENSE,
                                "🔎 Revisar y Registrar Gasto",
                                item.ambiguityReason,
                                item.merchantHint,
                                item.suggestedCategory,
                                item.detectedAmountMinor,
                                item.detectedCurrencyCode,
                                item.sourceType,
                                false,
                                new TransactionSavedListener() {
                                    @Override
                                    public void onTransactionSaved(String newTxUuid) {
                                        db.updatePendingNotificationStatus(item.id, PendingNotificationItem.STATUS_ACCEPTED, newTxUuid);
                                        refreshAllData();
                                    }
                                }
                        );
                    }
                });

                btnUndoOrDismiss.setText("✕ Descartar");
                btnUndoOrDismiss.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        db.updatePendingNotificationStatus(item.id, PendingNotificationItem.STATUS_DISMISSED, null);
                        refreshAllData();
                    }
                });
            }

            llReviewTrayList.addView(v);
        }
    }

    private void acceptPendingNotificationDirectly(PendingNotificationItem item) {
        CurrencyItem origCur = db.getCurrencyByCode(item.detectedCurrencyCode);
        if (origCur == null) origCur = db.getDefaultCurrency();
        CurrencyItem baseCur = db.getDefaultCurrency();
        BigDecimal rate = baseCur.code.equalsIgnoreCase(origCur.code) ? BigDecimal.ONE : origCur.getRateBigDecimal();
        long baseMinor = MoneyUtils.convertMinor(item.detectedAmountMinor, origCur.scale, rate, baseCur.scale);

        String txUuid = UUID.randomUUID().toString();
        Transaction t = new Transaction(
                txUuid,
                Transaction.TYPE_EXPENSE,
                item.detectedAmountMinor,
                origCur.code,
                origCur.scale,
                baseMinor,
                baseCur.code,
                baseCur.scale,
                MoneyUtils.normalizeRateString(rate),
                item.suggestedCategory != null ? item.suggestedCategory : "Compras",
                item.merchantHint != null && !item.merchantHint.isEmpty() ? item.merchantHint : item.appName,
                DatabaseHelper.getCurrentDateTime(),
                DatabaseHelper.getCurrentMonthYear(),
                0,
                item.sourceType != null ? item.sourceType : "GOOGLE_WALLET",
                null
        );
        db.insertTransaction(t);
        db.updatePendingNotificationStatus(item.id, PendingNotificationItem.STATUS_ACCEPTED, txUuid);
        BudgetManager.checkBudgetAndNotify(this);
        refreshAllData();
        Toast.makeText(this, "Movimiento confirmado y registrado.", Toast.LENGTH_SHORT).show();
    }

    private void refreshRecentList() {
        llRecentTransactions.removeAllViews();
        List<Transaction> recentList = db.getTransactions(null, null, 5);
        if (recentList.isEmpty()) {
            tvEmptyRecent.setVisibility(View.VISIBLE);
        } else {
            tvEmptyRecent.setVisibility(View.GONE);
            LayoutInflater inflater = LayoutInflater.from(this);
            for (final Transaction t : recentList) {
                View itemView = inflater.inflate(R.layout.item_transaction, llRecentTransactions, false);
                bindTransactionView(itemView, t);
                llRecentTransactions.addView(itemView);
            }
        }
    }

    private void refreshHistoryView() {
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM", Locale.US);
        SimpleDateFormat displaySdf = new SimpleDateFormat("MMMM yyyy", new Locale("es", "ES"));

        String monthKey = sdf.format(currentSelectedCal.getTime());
        String displayMonth = displaySdf.format(currentSelectedCal.getTime());
        tvSelectedMonth.setText(displayMonth.substring(0, 1).toUpperCase(Locale.getDefault()) + displayMonth.substring(1));

        CurrencyItem defCur = db.getDefaultCurrency();
        long mIncomeMinor = db.getMonthIncomeMinor(monthKey);
        long mExpenseMinor = db.getMonthExpenseMinor(monthKey);
        long mNetMinor = MoneyUtils.safeSubtract(mIncomeMinor, mExpenseMinor);

        tvHistoryMonthIncome.setText(MoneyUtils.formatMoney(mIncomeMinor, defCur.scale, defCur.symbol));
        tvHistoryMonthExpense.setText(MoneyUtils.formatMoney(mExpenseMinor, defCur.scale, defCur.symbol));
        tvHistoryMonthNet.setText(MoneyUtils.formatMoney(mNetMinor, defCur.scale, defCur.symbol));

        llHistoryTransactions.removeAllViews();
        List<Transaction> list = db.getTransactions(monthKey, "ALL".equals(currentFilterType) ? null : currentFilterType, 0);

        if (list.isEmpty()) {
            TextView emptyTv = new TextView(this);
            emptyTv.setText("No hay movimientos registrados para este mes.");
            emptyTv.setPadding(30, 40, 30, 40);
            emptyTv.setTextColor(Color.parseColor("#8898AA"));
            emptyTv.setGravity(android.view.Gravity.CENTER);
            llHistoryTransactions.addView(emptyTv);
        } else {
            LayoutInflater inflater = LayoutInflater.from(this);
            for (final Transaction t : list) {
                View itemView = inflater.inflate(R.layout.item_transaction, llHistoryTransactions, false);
                bindTransactionView(itemView, t);
                llHistoryTransactions.addView(itemView);
            }
        }
    }

    // -------------------- CATEGORIES TAB --------------------

    private void refreshCategoriesView() {
        btnCatPeriodMonth.setBackgroundResource(catFilterByMonth ? R.drawable.bg_button_primary : R.drawable.bg_card);
        btnCatPeriodMonth.setTextColor(catFilterByMonth ? Color.WHITE : Color.parseColor("#525F7F"));
        btnCatPeriodAll.setBackgroundResource(!catFilterByMonth ? R.drawable.bg_button_primary : R.drawable.bg_card);
        btnCatPeriodAll.setTextColor(!catFilterByMonth ? Color.WHITE : Color.parseColor("#525F7F"));
        llCatMonthSelector.setVisibility(catFilterByMonth ? View.VISIBLE : View.GONE);

        boolean isExpense = Transaction.TYPE_EXPENSE.equals(catCurrentType);
        btnCatTypeExpense.setBackgroundResource(isExpense ? R.drawable.bg_button_expense : R.drawable.bg_card);
        btnCatTypeExpense.setTextColor(isExpense ? Color.WHITE : Color.parseColor("#525F7F"));
        btnCatTypeIncome.setBackgroundResource(!isExpense ? R.drawable.bg_button_income : R.drawable.bg_card);
        btnCatTypeIncome.setTextColor(!isExpense ? Color.WHITE : Color.parseColor("#525F7F"));

        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM", Locale.US);
        SimpleDateFormat displaySdf = new SimpleDateFormat("MMMM yyyy", new Locale("es", "ES"));
        final String monthKey = catFilterByMonth ? sdf.format(catSelectedCal.getTime()) : null;

        if (catFilterByMonth) {
            String displayMonth = displaySdf.format(catSelectedCal.getTime());
            tvCatSelectedMonth.setText(displayMonth.substring(0, 1).toUpperCase(Locale.getDefault()) + displayMonth.substring(1));
        }

        CurrencyItem defCur = db.getDefaultCurrency();
        List<CategorySummary> summaries = db.getCategorySummaries(monthKey, catCurrentType);
        long grandTotalMinor = 0L;
        int totalItems = 0;
        for (CategorySummary cs : summaries) {
            grandTotalMinor = MoneyUtils.safeAdd(grandTotalMinor, cs.totalAmountMinor);
            totalItems += cs.count;
        }

        tvCatBannerLabel.setText(isExpense
                ? "TOTAL DE GASTOS POR CATEGORÍA (" + defCur.code + ")"
                : "TOTAL DE INGRESOS POR CATEGORÍA (" + defCur.code + ")");
        tvCatBannerSub.setText(summaries.size() + " categorías • " + totalItems + " movimientos agrupados");
        tvCatGrandTotal.setText((isExpense ? "-" : "+") + MoneyUtils.formatMoney(grandTotalMinor, defCur.scale, defCur.symbol));
        tvCatGrandTotal.setTextColor(Color.parseColor(isExpense ? "#F5365C" : "#2DCE89"));

        llCategoriesList.removeAllViews();
        if (summaries.isEmpty()) {
            TextView emptyTv = new TextView(this);
            emptyTv.setText(isExpense
                    ? "No hay gastos registrados en este periodo."
                    : "No hay ingresos registrados en este periodo.");
            emptyTv.setPadding(30, 40, 30, 40);
            emptyTv.setTextColor(Color.parseColor("#8898AA"));
            emptyTv.setGravity(android.view.Gravity.CENTER);
            llCategoriesList.addView(emptyTv);
            return;
        }

        LayoutInflater inflater = LayoutInflater.from(this);
        for (final CategorySummary cs : summaries) {
            View itemView = inflater.inflate(R.layout.item_category, llCategoriesList, false);

            TextView tvBadge = (TextView) itemView.findViewById(R.id.tvCategoryBadge);
            TextView tvName = (TextView) itemView.findViewById(R.id.tvCategoryName);
            TextView tvCount = (TextView) itemView.findViewById(R.id.tvCategoryCount);
            TextView tvTotal = (TextView) itemView.findViewById(R.id.tvCategoryTotal);
            TextView tvPct = (TextView) itemView.findViewById(R.id.tvCategoryPercentage);
            ProgressBar pbShare = (ProgressBar) itemView.findViewById(R.id.pbCategoryShare);

            String catInitial = cs.category != null && !cs.category.isEmpty()
                    ? cs.category.substring(0, 1).toUpperCase(Locale.getDefault()) : "#";
            tvBadge.setText(catInitial);
            tvBadge.setBackgroundResource(isExpense ? R.drawable.bg_button_expense : R.drawable.bg_button_income);

            tvName.setText(cs.category);
            tvCount.setText(cs.count + (cs.count == 1 ? " movimiento" : " movimientos") + " • Toca para desglosar");
            tvTotal.setText((isExpense ? "-" : "+") + MoneyUtils.formatMoney(cs.totalAmountMinor, defCur.scale, defCur.symbol));
            tvTotal.setTextColor(Color.parseColor(isExpense ? "#F5365C" : "#2DCE89"));

            BigDecimal pct = grandTotalMinor > 0
                    ? BigDecimal.valueOf(cs.totalAmountMinor).multiply(new BigDecimal("100"))
                            .divide(BigDecimal.valueOf(grandTotalMinor), 1, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO;
            tvPct.setText(pct.toPlainString() + "% del total");
            pbShare.setProgress(pct.setScale(0, RoundingMode.HALF_UP).intValue());

            itemView.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    showCategoryDetailDialog(cs.category, monthKey, catCurrentType, cs.totalAmountMinor);
                }
            });

            llCategoriesList.addView(itemView);
        }
    }

    private void showCategoryDetailDialog(String category, String monthKey, String type, long categoryTotalMinor) {
        List<Transaction> items = db.getTransactionsByCategory(category, monthKey, type);
        boolean isExpense = Transaction.TYPE_EXPENSE.equals(type);
        CurrencyItem defCur = db.getDefaultCurrency();

        StringBuilder sb = new StringBuilder();
        sb.append("Total en ").append(defCur.code).append(": ")
          .append(MoneyUtils.formatSignedMoneyWithCode(categoryTotalMinor, defCur.scale, defCur.symbol, defCur.code, isExpense))
          .append("\nMovimientos incluidos (").append(items.size()).append("):\n\n");

        for (Transaction t : items) {
            String txSym = db.getCurrencySymbol(t.currencyCode);
            sb.append("• ").append(t.description != null && !t.description.isEmpty() ? t.description : "Sin concepto")
              .append(" — ")
              .append(MoneyUtils.formatSignedMoneyWithCode(t.originalAmountMinor, t.currencyScale, txSym, t.currencyCode, isExpense));
            if (!t.baseCurrencyCode.equalsIgnoreCase(t.currencyCode)) {
                String bSym = db.getCurrencySymbol(t.baseCurrencyCode);
                sb.append(" (base histórica: ")
                  .append(MoneyUtils.formatSignedMoneyWithCode(t.baseAmountMinor, t.baseCurrencyScale, bSym, t.baseCurrencyCode, isExpense))
                  .append(" @ ").append(t.exchangeRateDecimal).append(")");
            }
            sb.append("\n   Fecha: ").append(t.date).append("\n\n");
        }

        new AlertDialog.Builder(this)
                .setTitle("Categoría: " + category)
                .setMessage(sb.toString().trim())
                .setPositiveButton("Cerrar", null)
                .show();
    }

    // -------------------- BACKUP & RESTORE TAB (ATOMIC + VALIDATED + AES-GCM) --------------------

    private void refreshBackupView() {
        int txCount = db.getTransactions(null, null, 0).size();
        int fixedCount = db.getAllFixed().size();
        int remCount = db.getAllReminders().size();
        int curCount = db.getAllCurrencies().size();

        tvBackupSummaryStats.setText("Datos actuales listos para respaldar: " +
                txCount + " movimientos, " +
                fixedCount + " fijos, " +
                remCount + " recordatorios y " +
                curCount + " monedas (esquema v" + BackupManager.CURRENT_SCHEMA_VERSION + ").");

        if (btnRevertLastRestore != null) {
            btnRevertLastRestore.setVisibility(BackupManager.hasPreRestoreSnapshot(this) ? View.VISIBLE : View.GONE);
        }
    }

    private char[] getOptionalExportPasswordOrValidate() {
        if (!cbEncryptBackup.isChecked()) {
            return null;
        }
        String pwd = etBackupPassword.getText().toString();
        if (pwd.length() < 4) {
            etBackupPassword.setError("Usa al menos 4 caracteres para cifrar el respaldo");
            return new char[0]; // Sentinel indicating validation error
        }
        return pwd.toCharArray();
    }

    private void startExportBackupFile() {
        char[] pwd = getOptionalExportPasswordOrValidate();
        if (pwd != null && pwd.length == 0) return;

        try {
            SimpleDateFormat sdf = new SimpleDateFormat("yyyyMMdd_HHmm", Locale.US);
            String suffix = (pwd != null) ? "_cifrado.json" : ".json";
            String fileName = "respaldo_control_gastos_" + sdf.format(new Date()) + suffix;

            Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("application/json");
            intent.putExtra(Intent.EXTRA_TITLE, fileName);
            startActivityForResult(intent, REQ_EXPORT_BACKUP_FILE);
        } catch (Exception e) {
            shareBackupSafely();
        }
    }

    private void shareBackupSafely() {
        final char[] pwd = getOptionalExportPasswordOrValidate();
        if (pwd != null && pwd.length == 0) return;

        if (pwd == null) {
            new AlertDialog.Builder(this)
                    .setTitle("⚠️ Respaldo sin cifrar")
                    .setMessage("Estás por compartir un archivo JSON sin cifrar que contiene tus datos financieros en texto legible. (No se copiará al portapapeles).\n\n¿Deseas continuar o prefieres activar primero el cifrado con contraseña?")
                    .setPositiveButton("Compartir sin cifrar", new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface dialog, int which) {
                            executeShareIntent(null);
                        }
                    })
                    .setNegativeButton("Cancelar y cifrar", new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface dialog, int which) {
                            cbEncryptBackup.setChecked(true);
                            etBackupPassword.requestFocus();
                        }
                    })
                    .show();
        } else {
            executeShareIntent(pwd);
        }
    }

    private void executeShareIntent(char[] pwd) {
        try {
            String json = BackupManager.createBackupJson(this, pwd);
            Intent shareIntent = new Intent(Intent.ACTION_SEND);
            shareIntent.setType("application/json");
            shareIntent.putExtra(Intent.EXTRA_SUBJECT, pwd != null
                    ? "Respaldo Cifrado Control de gastos (.json)"
                    : "Respaldo Control de gastos (.json)");
            shareIntent.putExtra(Intent.EXTRA_TEXT, json);
            startActivity(Intent.createChooser(shareIntent, "Enviar respaldo"));

            tvBackupStatus.setText("✅ Respaldo generado (" + (pwd != null ? "cifrado AES-256-GCM" : "sin cifrar")
                    + ") sin exponer en el portapapeles.");
        } catch (Exception e) {
            Toast.makeText(this, "Error al preparar respaldo: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void startImportBackupFile() {
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            startActivityForResult(intent, REQ_IMPORT_BACKUP_FILE);
        } catch (Exception e) {
            showRestoreFromTextDialog();
        }
    }

    private void showRestoreFromTextDialog() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(40, 20, 40, 10);

        final EditText input = new EditText(this);
        input.setHint("Pega aquí el contenido JSON (normal o cifrado)...");
        input.setMinLines(5);
        input.setMaxLines(10);
        layout.addView(input);

        new AlertDialog.Builder(this)
                .setTitle("Importar desde texto JSON")
                .setView(layout)
                .setPositiveButton("Validar y Ver Vista Previa", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        handleRawBackupInputForPreview(input.getText().toString());
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void handleRawBackupInputForPreview(final String rawContent) {
        if (rawContent == null || rawContent.trim().isEmpty()) {
            tvBackupStatus.setText("❌ El contenido seleccionado está vacío. Tus datos no fueron modificados.");
            Toast.makeText(this, "El archivo o texto está vacío.", Toast.LENGTH_LONG).show();
            return;
        }

        if (BackupManager.isEncryptedBackup(rawContent)) {
            promptPasswordAndValidateBackup(rawContent);
        } else {
            validateAndShowPreviewDialog(rawContent, null);
        }
    }

    private void promptPasswordAndValidateBackup(final String rawEncryptedJson) {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(40, 24, 40, 10);

        TextView tv = new TextView(this);
        tv.setText("🔐 Este respaldo está cifrado con AES-256-GCM. Ingresa su contraseña:");
        tv.setTextSize(13);
        layout.addView(tv);

        final EditText etPwd = new EditText(this);
        etPwd.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        etPwd.setHint("Contraseña del respaldo");
        layout.addView(etPwd);

        new AlertDialog.Builder(this)
                .setTitle("Descifrar Respaldo")
                .setView(layout)
                .setPositiveButton("Descifrar y Validar", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        char[] pwd = etPwd.getText().toString().toCharArray();
                        validateAndShowPreviewDialog(rawEncryptedJson, pwd);
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void validateAndShowPreviewDialog(String rawContent, char[] password) {
        try {
            String decrypted = BackupManager.decryptBackupIfNeeded(rawContent, password);
            final BackupManager.ValidatedBackupPlan plan = BackupManager.validateAndPreparePlan(this, decrypted);
            final int selectedMode = rbRestoreReplace.isChecked() ? BackupManager.MODE_REPLACE : BackupManager.MODE_MERGE;

            showBackupPreviewConfirmationDialog(plan, selectedMode);
        } catch (Exception e) {
            tvBackupStatus.setText("❌ Validación rechazada (ningún dato fue modificado): " + e.getMessage());
            Toast.makeText(this, "Respaldo rechazado: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void showBackupPreviewConfirmationDialog(final BackupManager.ValidatedBackupPlan plan, final int mode) {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(40, 24, 40, 12);

        StringBuilder summary = new StringBuilder();
        summary.append("Esquema validado: v").append(plan.schemaVersion).append("\n");
        if (plan.exportedAt != null && !plan.exportedAt.isEmpty()) {
            summary.append("Exportado: ").append(plan.exportedAt).append("\n");
        }
        summary.append("\nContenido verificado:\n")
               .append("• Movimientos: ").append(plan.transactions.size()).append("\n")
               .append("• Reglas fijas: ").append(plan.fixedTransactions.size()).append("\n")
               .append("• Recordatorios: ").append(plan.reminders.size()).append("\n")
               .append("• Monedas: ").append(plan.currencies.size()).append("\n")
               .append("• Ajustes: ").append(plan.settings.size()).append("\n");

        if (mode == BackupManager.MODE_MERGE) {
            summary.append("\nModo seleccionado: COMBINAR (no borra tus datos actuales).");
            if (plan.exactUuidDuplicatesCount > 0) {
                summary.append("\n• Se omitirán automáticamente ").append(plan.exactUuidDuplicatesCount)
                       .append(" movimientos con el mismo UUID exacto.");
            }
        } else {
            summary.append("\n⚠️ Modo seleccionado: REEMPLAZAR TODOS TUS DATOS ACTUALES.")
                   .append("\n(Se guardará una copia previa automática por si deseas revertir).");
        }

        if (plan.isEmptyBackup && mode == BackupManager.MODE_REPLACE) {
            summary.append("\n\n🚨 ATENCIÓN: ¡Este respaldo tiene 0 movimientos, 0 fijos y 0 recordatorios! Si continúas se vaciará tu historial.");
        }

        TextView tvSummary = new TextView(this);
        tvSummary.setText(summary.toString());
        tvSummary.setTextSize(12);
        layout.addView(tvSummary);

        final CheckBox cbSkipLegacyMatches = new CheckBox(this);
        if (mode == BackupManager.MODE_MERGE && plan.possibleLegacyMatchesCount > 0) {
            cbSkipLegacyMatches.setText("Se detectaron " + plan.possibleLegacyMatchesCount
                    + " movimientos de formato antiguo con misma fecha/monto/concepto. Marca esta casilla para omitirlos (desmarca si fueron pagos legítimos idénticos).");
            cbSkipLegacyMatches.setChecked(true);
            cbSkipLegacyMatches.setTextSize(11);
            layout.addView(cbSkipLegacyMatches);
        }

        final CheckBox cbConfirmEmptyReplace = new CheckBox(this);
        if (plan.isEmptyBackup && mode == BackupManager.MODE_REPLACE) {
            cbConfirmEmptyReplace.setText("Confirmo explícitamente que deseo restaurar un respaldo vacío.");
            cbConfirmEmptyReplace.setChecked(false);
            cbConfirmEmptyReplace.setTextColor(Color.parseColor("#F5365C"));
            cbConfirmEmptyReplace.setTextSize(12);
            layout.addView(cbConfirmEmptyReplace);
        }

        new AlertDialog.Builder(this)
                .setTitle("📋 Vista Previa de Importación")
                .setView(layout)
                .setPositiveButton(mode == BackupManager.MODE_REPLACE ? "Reemplazar Datos" : "Combinar Datos",
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                if (plan.isEmptyBackup && mode == BackupManager.MODE_REPLACE && !cbConfirmEmptyReplace.isChecked()) {
                                    Toast.makeText(MainActivity.this,
                                            "Operación cancelada: debes confirmar explícitamente la restauración vacía.",
                                            Toast.LENGTH_LONG).show();
                                    return;
                                }
                                try {
                                    boolean skipLegacy = mode == BackupManager.MODE_MERGE
                                            && plan.possibleLegacyMatchesCount > 0
                                            && cbSkipLegacyMatches.isChecked();
                                    String msg = BackupManager.executeValidatedPlanAtomic(
                                            MainActivity.this, plan, mode, skipLegacy, true);
                                    refreshAllData();
                                    refreshBackupView();
                                    tvBackupStatus.setText("✅ " + msg);
                                    Toast.makeText(MainActivity.this, msg, Toast.LENGTH_LONG).show();
                                } catch (Exception e) {
                                    tvBackupStatus.setText("❌ Fallo revertido atómicamente: " + e.getMessage());
                                    Toast.makeText(MainActivity.this, "Error revertido sin daños: " + e.getMessage(), Toast.LENGTH_LONG).show();
                                }
                            }
                        })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void confirmRevertLastRestore() {
        new AlertDialog.Builder(this)
                .setTitle("⏪ Revertir última restauración")
                .setMessage("¿Deseas restaurar la copia automática guardada justo antes de tu última importación/reemplazo?")
                .setPositiveButton("Sí, revertir", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        try {
                            String res = BackupManager.revertLastRestore(MainActivity.this);
                            refreshAllData();
                            refreshBackupView();
                            tvBackupStatus.setText("⏪ Estado previo recuperado: " + res);
                            Toast.makeText(MainActivity.this, "Estado previo recuperado con éxito.", Toast.LENGTH_LONG).show();
                        } catch (Exception e) {
                            Toast.makeText(MainActivity.this, "No se pudo revertir: " + e.getMessage(), Toast.LENGTH_LONG).show();
                        }
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != Activity.RESULT_OK || data == null || data.getData() == null) {
            return;
        }

        Uri uri = data.getData();

        if (requestCode == REQ_EXPORT_BACKUP_FILE) {
            try {
                char[] pwd = cbEncryptBackup.isChecked() ? etBackupPassword.getText().toString().toCharArray() : null;
                String json = BackupManager.createBackupJson(this, pwd);
                OutputStream os = getContentResolver().openOutputStream(uri);
                if (os != null) {
                    try {
                        os.write(json.getBytes(StandardCharsets.UTF_8));
                        os.flush();
                    } finally {
                        os.close();
                    }
                }
                etBackupPassword.setText("");
                tvBackupStatus.setText("✅ Respaldo guardado (" + (pwd != null ? "Cifrado AES-256-GCM" : "JSON sin cifrar")
                        + " • " + DatabaseHelper.getCurrentDateTime() + ")");
                Toast.makeText(this, "¡Archivo de respaldo guardado con éxito!", Toast.LENGTH_LONG).show();
            } catch (Exception e) {
                tvBackupStatus.setText("❌ Error al guardar archivo: " + e.getMessage());
                Toast.makeText(this, "Error al guardar el archivo: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        } else if (requestCode == REQ_IMPORT_BACKUP_FILE) {
            try {
                InputStream is = getContentResolver().openInputStream(uri);
                if (is != null) {
                    ByteArrayOutputStream baos = new ByteArrayOutputStream();
                    try {
                        byte[] buf = new byte[8192];
                        int n;
                        int total = 0;
                        while ((n = is.read(buf)) != -1) {
                            total += n;
                            if (total > BackupManager.MAX_BACKUP_BYTES) {
                                throw new IllegalArgumentException("El archivo supera el límite de seguridad de 15 MB.");
                            }
                            baos.write(buf, 0, n);
                        }
                    } finally {
                        is.close();
                    }
                    String content = new String(baos.toByteArray(), StandardCharsets.UTF_8);
                    handleRawBackupInputForPreview(content);
                }
            } catch (Exception e) {
                tvBackupStatus.setText("❌ Error al leer archivo (datos intactos): " + e.getMessage());
                Toast.makeText(this, "No se pudo importar: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        }
    }

    // -------------------- TRANSACTION ITEM BINDING --------------------

    private void bindTransactionView(View view, final Transaction t) {
        TextView tvIcon = (TextView) view.findViewById(R.id.tvItemIcon);
        TextView tvTitle = (TextView) view.findViewById(R.id.tvItemTitle);
        TextView tvCategory = (TextView) view.findViewById(R.id.tvItemCategory);
        TextView tvDate = (TextView) view.findViewById(R.id.tvItemDate);
        TextView tvAmount = (TextView) view.findViewById(R.id.tvItemAmount);
        TextView tvConverted = (TextView) view.findViewById(R.id.tvItemConverted);
        Button btnDelete = (Button) view.findViewById(R.id.btnDeleteItem);

        boolean isExpense = Transaction.TYPE_EXPENSE.equals(t.type);
        String txSym = db.getCurrencySymbol(t.currencyCode);

        tvTitle.setText(t.description != null && !t.description.isEmpty() ? t.description : "Sin concepto");
        tvCategory.setText(t.category != null ? t.category : "General");
        tvDate.setText(t.date != null ? t.date : "");

        tvAmount.setText(MoneyUtils.formatSignedMoneyWithCode(
                t.originalAmountMinor, t.currencyScale, txSym, t.currencyCode, isExpense));

        if (isExpense) {
            tvIcon.setText("▼");
            tvIcon.setBackgroundResource(R.drawable.bg_button_expense);
            tvAmount.setTextColor(Color.parseColor("#F5365C"));
        } else {
            tvIcon.setText("▲");
            tvIcon.setBackgroundResource(R.drawable.bg_button_income);
            tvAmount.setTextColor(Color.parseColor("#2DCE89"));
        }

        if (tvConverted != null) {
            if (!t.baseCurrencyCode.equalsIgnoreCase(t.currencyCode)) {
                String baseSym = db.getCurrencySymbol(t.baseCurrencyCode);
                tvConverted.setVisibility(View.VISIBLE);
                tvConverted.setText("≈ " + MoneyUtils.formatSignedMoneyWithCode(
                        t.baseAmountMinor, t.baseCurrencyScale, baseSym, t.baseCurrencyCode, isExpense));
            } else {
                tvConverted.setVisibility(View.GONE);
            }
        }

        if ("GOOGLE_WALLET".equals(t.source)) {
            tvIcon.setText("💳");
            tvIcon.setBackgroundResource(R.drawable.bg_button_primary);
        } else if ("TRANSPORT_NOTIF".equals(t.source)) {
            tvIcon.setText("🚗");
            tvIcon.setBackgroundResource(R.drawable.bg_button_expense);
        } else if ("DELIVERY_NOTIF".equals(t.source)) {
            tvIcon.setText("🍔");
            tvIcon.setBackgroundResource(R.drawable.bg_button_expense);
        } else if ("SHOPPING_NOTIF".equals(t.source)) {
            tvIcon.setText("🛍️");
            tvIcon.setBackgroundResource(R.drawable.bg_button_expense);
        }

        btnDelete.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle("Eliminar Movimiento")
                        .setMessage("¿Deseas eliminar \"" + t.description + "\"?")
                        .setPositiveButton("Eliminar", new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                db.deleteTransaction(t.id);
                                refreshAllData();
                                refreshHistoryView();
                                Toast.makeText(MainActivity.this, "Movimiento eliminado", Toast.LENGTH_SHORT).show();
                            }
                        })
                        .setNegativeButton("Cancelar", null)
                        .show();
            }
        });
    }

    // -------------------- RECURRING & REMINDERS TAB --------------------

    private void refreshRecurringView() {
        llFixedList.removeAllViews();
        List<FixedTransaction> fixedList = db.getAllFixed();
        LayoutInflater inflater = LayoutInflater.from(this);

        if (fixedList.isEmpty()) {
            TextView emptyTv = new TextView(this);
            emptyTv.setText("No tienes gastos o ingresos fijos configurados.");
            emptyTv.setPadding(20, 20, 20, 20);
            emptyTv.setTextColor(Color.parseColor("#8898AA"));
            llFixedList.addView(emptyTv);
        } else {
            String currentMonth = DatabaseHelper.getCurrentMonthYear();
            for (final FixedTransaction ft : fixedList) {
                View itemView = inflater.inflate(R.layout.item_fixed, llFixedList, false);
                TextView tvTitle = (TextView) itemView.findViewById(R.id.tvFixedTitle);
                TextView tvSubtext = (TextView) itemView.findViewById(R.id.tvFixedSubtext);
                TextView tvAmount = (TextView) itemView.findViewById(R.id.tvFixedAmount);
                Button btnAdvance = (Button) itemView.findViewById(R.id.btnAdvanceFixed);
                Button btnPause = (Button) itemView.findViewById(R.id.btnPauseFixed);
                Button btnEdit = (Button) itemView.findViewById(R.id.btnEditFixed);
                Button btnDelete = (Button) itemView.findViewById(R.id.btnDeleteFixed);

                tvTitle.setText(ft.title + " • " + (ft.category != null ? ft.category : "Fijo"));

                final String targetPeriod = FixedTransactionsManager.getTargetAdvanceMonth(db, ft);
                final String nextSchedDate = FixedTransactionsManager.getNextScheduledDateDisplay(db, ft);
                boolean currentMonthPending = targetPeriod.equals(currentMonth);
                final boolean isPaused = ft.isActive == FixedTransaction.STATE_PAUSED;

                if (isPaused) {
                    tvSubtext.setText("⏸️ Pausado • Día " + ft.dayOfMonth + " de cada mes");
                    btnPause.setText("Reanudar");
                    btnAdvance.setEnabled(false);
                } else {
                    btnPause.setText("Pausar");
                    btnAdvance.setEnabled(true);
                    if (currentMonthPending) {
                        tvSubtext.setText("Próxima fecha: " + nextSchedDate + " • Pendiente este mes");
                        btnAdvance.setText("Adelantar");
                    } else {
                        tvSubtext.setText("Cubierto hasta " + ft.lastAppliedMonth + " • Próximo: " + nextSchedDate);
                        btnAdvance.setText("Adelantar sig.");
                    }
                }

                final boolean isExpense = Transaction.TYPE_EXPENSE.equals(ft.type);
                final String ftSym = db.getCurrencySymbol(ft.currencyCode);
                tvAmount.setText(MoneyUtils.formatSignedMoneyWithCode(
                        ft.amountMinor, ft.currencyScale, ftSym, ft.currencyCode, isExpense));
                tvAmount.setTextColor(Color.parseColor(isExpense ? "#F5365C" : "#2DCE89"));
                btnAdvance.setBackgroundResource(isExpense ? R.drawable.bg_button_expense : R.drawable.bg_button_income);

                btnAdvance.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        String amtFormatted = MoneyUtils.formatMoneyWithCode(ft.amountMinor, ft.currencyScale, ftSym, ft.currencyCode);
                        new AlertDialog.Builder(MainActivity.this)
                                .setTitle("Adelantar " + (isExpense ? "Gasto Fijo" : "Ingreso Fijo"))
                                .setMessage("¿Deseas registrar por adelantado \"" + ft.title + "\" por " + amtFormatted
                                        + " correspondiente al período " + targetPeriod + " (fecha prevista " + nextSchedDate + ")?\n\n"
                                        + "Quedará bloqueado ese período para no duplicarse cuando llegue su fecha.")
                                .setPositiveButton("Registrar adelanto", new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface dialog, int which) {
                                        String appliedPeriod = FixedTransactionsManager.applyFixedNowOrAdvance(MainActivity.this, ft);
                                        refreshAllData();
                                        refreshRecurringView();
                                        Toast.makeText(MainActivity.this,
                                                "¡Cuota adelantada y protegida contra duplicados (" + appliedPeriod + ")!",
                                                Toast.LENGTH_LONG).show();
                                    }
                                })
                                .setNegativeButton("Cancelar", null)
                                .show();
                    }
                });

                btnPause.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        ft.isActive = isPaused ? FixedTransaction.STATE_ACTIVE : FixedTransaction.STATE_PAUSED;
                        db.updateFixed(ft);
                        refreshRecurringView();
                        Toast.makeText(MainActivity.this,
                                ft.isActive == FixedTransaction.STATE_ACTIVE ? "Fijo reanudado" : "Fijo en pausa",
                                Toast.LENGTH_SHORT).show();
                    }
                });

                btnEdit.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        showAddOrEditFixedDialog(ft);
                    }
                });

                btnDelete.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        new AlertDialog.Builder(MainActivity.this)
                                .setTitle("Eliminar regla fija")
                                .setMessage("¿Eliminar la recurrencia \"" + ft.title + "\"? (Los movimientos pasados ya registrados en tu historial se conservarán).")
                                .setPositiveButton("Eliminar", new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface dialog, int which) {
                                        db.deleteFixed(ft.id);
                                        refreshRecurringView();
                                        Toast.makeText(MainActivity.this, "Regla fija eliminada", Toast.LENGTH_SHORT).show();
                                    }
                                })
                                .setNegativeButton("Cancelar", null)
                                .show();
                    }
                });

                llFixedList.addView(itemView);
            }
        }

        // Reminders list
        llRemindersList.removeAllViews();
        List<ReminderItem> reminderList = db.getAllReminders();
        if (reminderList.isEmpty()) {
            TextView emptyTv = new TextView(this);
            emptyTv.setText("No tienes recordatorios activos.");
            emptyTv.setPadding(20, 20, 20, 20);
            emptyTv.setTextColor(Color.parseColor("#8898AA"));
            llRemindersList.addView(emptyTv);
        } else {
            for (final ReminderItem r : reminderList) {
                View itemView = inflater.inflate(R.layout.item_reminder, llRemindersList, false);
                TextView tvTitle = (TextView) itemView.findViewById(R.id.tvReminderTitle);
                TextView tvDate = (TextView) itemView.findViewById(R.id.tvReminderDate);
                TextView tvAmount = (TextView) itemView.findViewById(R.id.tvReminderAmount);
                Button btnPaid = (Button) itemView.findViewById(R.id.btnMarkPaid);
                Button btnDelete = (Button) itemView.findViewById(R.id.btnDeleteReminder);

                String rSym = db.getCurrencySymbol(r.currencyCode);
                tvTitle.setText(r.title);
                tvDate.setText("Vence: " + r.dueDate + " a las " + r.dueTime + (r.isPaid == 0 ? " • Toca para editar" : ""));
                tvAmount.setText(MoneyUtils.formatMoneyWithCode(r.amountMinor, r.currencyScale, rSym, r.currencyCode));

                itemView.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (r.isPaid == 0) {
                            showAddOrEditReminderDialog(r);
                        }
                    }
                });

                if (r.isPaid == 1) {
                    btnPaid.setText("Pagado ✓");
                    btnPaid.setEnabled(false);
                    btnPaid.setBackgroundColor(Color.parseColor("#E9ECEF"));
                    btnPaid.setTextColor(Color.parseColor("#8898AA"));
                } else {
                    btnPaid.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            db.markReminderPaid(r.id);
                            ReminderManager.cancelReminder(MainActivity.this, r.id);

                            if (r.amountMinor > 0) {
                                CurrencyItem rCur = db.getCurrencyByCode(r.currencyCode);
                                if (rCur == null) rCur = db.getDefaultCurrency();
                                CurrencyItem baseCur = db.getDefaultCurrency();
                                BigDecimal rate = baseCur.code.equalsIgnoreCase(rCur.code) ? BigDecimal.ONE : rCur.getRateBigDecimal();
                                long baseMinor = MoneyUtils.convertMinor(r.amountMinor, rCur.scale, rate, baseCur.scale);

                                Transaction t = new Transaction(
                                        UUID.randomUUID().toString(),
                                        Transaction.TYPE_EXPENSE,
                                        r.amountMinor,
                                        rCur.code,
                                        rCur.scale,
                                        baseMinor,
                                        baseCur.code,
                                        baseCur.scale,
                                        MoneyUtils.normalizeRateString(rate),
                                        "Recordatorios",
                                        r.title + " (Pagado)",
                                        DatabaseHelper.getCurrentDateTime(),
                                        DatabaseHelper.getCurrentMonthYear(),
                                        0,
                                        "REMINDER",
                                        null
                                );
                                db.insertTransaction(t);
                                BudgetManager.checkBudgetAndNotify(MainActivity.this);
                            }

                            refreshAllData();
                            refreshRecurringView();
                            Toast.makeText(MainActivity.this, "¡Marcado como pagado!", Toast.LENGTH_SHORT).show();
                        }
                    });
                }

                btnDelete.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        ReminderManager.cancelReminder(MainActivity.this, r.id);
                        db.deleteReminder(r.id);
                        refreshRecurringView();
                        Toast.makeText(MainActivity.this, "Recordatorio y alarma cancelados", Toast.LENGTH_SHORT).show();
                    }
                });

                llRemindersList.addView(itemView);
            }
        }

        refreshDailyCheckinUI();
    }

    private void showOverdueRecurringPreviewDialog(final List<FixedTransactionsManager.PendingDueOccurrence> pendingList) {
        StringBuilder sb = new StringBuilder();
        sb.append("Se detectaron ").append(pendingList.size()).append(" cuotas periódicas vencidas pendientes:\n\n");
        for (FixedTransactionsManager.PendingDueOccurrence item : pendingList) {
            String sym = db.getCurrencySymbol(item.rule.currencyCode);
            sb.append("• ").append(item.rule.title).append(" (").append(item.periodKey)
              .append(", vencía ").append(item.scheduledDate).append("): ")
              .append(MoneyUtils.formatMoneyWithCode(item.rule.amountMinor, item.rule.currencyScale, sym, item.rule.currencyCode))
              .append("\n");
        }
        sb.append("\n¿Deseas aplicar todas estas cuotas pendientes ahora?");

        new AlertDialog.Builder(this)
                .setTitle("📅 Vista Previa de Fijos Vencidos")
                .setMessage(sb.toString())
                .setPositiveButton("Aplicar cuotas", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        int applied = FixedTransactionsManager.applyConfirmedOverdueList(MainActivity.this, pendingList);
                        refreshAllData();
                        Toast.makeText(MainActivity.this, "Se aplicaron " + applied + " cuotas vencidas.", Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton("Posponer / Revisar en Fijos", null)
                .show();
    }

    // -------------------- PERMISSIONS --------------------

    private void updateWalletPermissionBadge() {
        boolean hasAccess = isNotificationServiceEnabled();
        if (hasAccess) {
            tvWalletStatusBadge.setText("Servicio Activo ✓");
            tvWalletStatusBadge.setBackgroundColor(Color.parseColor("#2DCE89"));
            btnEnableWalletPermission.setText("Permiso Activo");
            btnEnableWalletPermission.setEnabled(false);
        } else {
            tvWalletStatusBadge.setText("Opcional / Desactivado");
            tvWalletStatusBadge.setBackgroundColor(Color.parseColor("#FB6340"));
            btnEnableWalletPermission.setText("Activar Permiso");
            btnEnableWalletPermission.setEnabled(true);
        }
    }

    private boolean isNotificationServiceEnabled() {
        String pkgName = getPackageName();
        final String flat = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        if (!TextUtils.isEmpty(flat)) {
            final String[] names = flat.split(":");
            for (String name : names) {
                final ComponentName cn = ComponentName.unflattenFromString(name);
                if (cn != null && TextUtils.equals(pkgName, cn.getPackageName())) {
                    return true;
                }
            }
        }
        return false;
    }

    private void openNotificationSettings() {
        try {
            Intent intent = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
            startActivity(intent);
            Toast.makeText(this, "Permiso voluntario y revocable: activa o desactiva 'Control de gastos' cuando quieras.", Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "Abre Ajustes > Aplicaciones > Acceso especial > Acceso a notificaciones.", Toast.LENGTH_LONG).show();
        }
    }

    // -------------------- DIALOGS --------------------

    private void showInitialCurrencySetupDialog() {
        final List<CurrencyItem> all = db.getAllCurrencies();
        String[] labels = new String[all.size()];
        int gtqIndex = 0;
        for (int i = 0; i < all.size(); i++) {
            CurrencyItem c = all.get(i);
            labels[i] = c.code + " (" + c.symbol + ") — " + c.name
                    + ("GTQ".equalsIgnoreCase(c.code) ? " [Sugerida]" : "");
            if ("GTQ".equalsIgnoreCase(c.code)) gtqIndex = i;
        }
        final int[] chosen = new int[]{gtqIndex};

        new AlertDialog.Builder(this)
                .setTitle("💱 Elige tu Moneda Principal")
                .setSingleChoiceItems(labels, gtqIndex, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        chosen[0] = which;
                    }
                })
                .setPositiveButton("Confirmar Moneda", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        CurrencyItem sel = all.get(chosen[0]);
                        db.setDefaultCurrencyOnly(sel.code);
                        db.setSetting("initial_currency_configured", "1");
                        refreshAllData();
                        refreshSettingsView();
                        Toast.makeText(MainActivity.this,
                                "Moneda base configurada en " + sel.code + " (" + sel.symbol + "). Puedes ajustar tasas manuales en Ajustes.",
                                Toast.LENGTH_LONG).show();
                    }
                })
                .setCancelable(false)
                .show();
    }

    private void showAddTransactionDialog(final String defaultType) {
        showAddTransactionDialog(defaultType, null, null, null, null, 0L, null, "MANUAL", false, null);
    }

    private void showAddTransactionDialog(
            final String defaultType,
            final String customTitle,
            final String customSubtitle,
            final String prefillDesc,
            final String prefillCategory,
            final long prefillAmountMinor,
            final String prefillCurrencyCode,
            final String sourceTag,
            final boolean isDailyBatchStep,
            final TransactionSavedListener savedListener) {

        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_add_transaction, null);
        builder.setView(dialogView);
        final AlertDialog dialog = builder.create();

        final TextView tvDialogTitle = (TextView) dialogView.findViewById(R.id.tvDialogTitle);
        final TextView tvDialogSubtitle = (TextView) dialogView.findViewById(R.id.tvDialogSubtitle);
        final RadioButton rbExpense = (RadioButton) dialogView.findViewById(R.id.rbExpense);
        final RadioButton rbIncome = (RadioButton) dialogView.findViewById(R.id.rbIncome);
        final Spinner spCurrency = (Spinner) dialogView.findViewById(R.id.spTransactionCurrency);
        final Button btnQuickAddCurrency = (Button) dialogView.findViewById(R.id.btnQuickAddCurrency);
        final TextView tvAmountLabel = (TextView) dialogView.findViewById(R.id.tvAmountLabel);
        final EditText etAmount = (EditText) dialogView.findViewById(R.id.etAmount);
        final TextView tvConversionHint = (TextView) dialogView.findViewById(R.id.tvCurrencyConversionHint);
        final EditText etDescription = (EditText) dialogView.findViewById(R.id.etDescription);
        final EditText etCategory = (EditText) dialogView.findViewById(R.id.etCategory);
        final CheckBox cbIsFixed = (CheckBox) dialogView.findViewById(R.id.cbIsFixed);
        Button btnCancel = (Button) dialogView.findViewById(R.id.btnCancelTransaction);
        Button btnSave = (Button) dialogView.findViewById(R.id.btnSaveTransaction);

        if (customTitle != null && !customTitle.isEmpty()) tvDialogTitle.setText(customTitle);
        if (customSubtitle != null && !customSubtitle.isEmpty()) {
            tvDialogSubtitle.setText(customSubtitle);
            tvDialogSubtitle.setVisibility(View.VISIBLE);
        }
        if (Transaction.TYPE_INCOME.equals(defaultType)) rbIncome.setChecked(true);
        else rbExpense.setChecked(true);

        if (prefillDesc != null && !prefillDesc.isEmpty()) etDescription.setText(prefillDesc);
        if (prefillCategory != null && !prefillCategory.isEmpty()) etCategory.setText(prefillCategory);

        final List<CurrencyItem> currencyList = new ArrayList<>();
        final ArrayAdapter<CurrencyItem> currencyAdapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_item, currencyList);
        currencyAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spCurrency.setAdapter(currencyAdapter);

        final Runnable updateConversionPreview = new Runnable() {
            @Override
            public void run() {
                if (currencyList.isEmpty()) return;
                int pos = Math.max(0, Math.min(spCurrency.getSelectedItemPosition(), currencyList.size() - 1));
                CurrencyItem sel = currencyList.get(pos);
                CurrencyItem defCur = db.getDefaultCurrency();
                tvAmountLabel.setText("MONTO (" + sel.code + " " + sel.symbol + ")");

                String amtStr = etAmount.getText().toString().trim();
                if (!defCur.code.equalsIgnoreCase(sel.code)) {
                    BigDecimal rate = sel.getRateBigDecimal();
                    try {
                        long origMinor = MoneyUtils.parsePositiveMajorToMinor(amtStr, sel.scale);
                        long baseMinor = MoneyUtils.convertMinor(origMinor, sel.scale, rate, defCur.scale);
                        tvConversionHint.setText("Equivalente histórico base: ≈ "
                                + MoneyUtils.formatMoneyWithCode(baseMinor, defCur.scale, defCur.symbol, defCur.code)
                                + " (tasa manual: 1 " + sel.code + " = " + sel.rateDecimal + " " + defCur.code + ")");
                    } catch (Exception e) {
                        tvConversionHint.setText("Tasa manual vigente: 1 " + sel.code + " = " + sel.rateDecimal + " " + defCur.code);
                    }
                    tvConversionHint.setVisibility(View.VISIBLE);
                } else {
                    tvConversionHint.setVisibility(View.GONE);
                }
            }
        };

        currencyList.addAll(db.getAllCurrencies());
        currencyAdapter.notifyDataSetChanged();
        String wantedCode = (prefillCurrencyCode != null && !prefillCurrencyCode.isEmpty())
                ? prefillCurrencyCode : db.getDefaultCurrency().code;
        int initScale = 2;
        for (int i = 0; i < currencyList.size(); i++) {
            if (currencyList.get(i).code.equalsIgnoreCase(wantedCode)) {
                spCurrency.setSelection(i);
                initScale = currencyList.get(i).scale;
                break;
            }
        }
        if (prefillAmountMinor > 0) {
            etAmount.setText(MoneyUtils.formatMinorPlain(prefillAmountMinor, initScale));
        }
        updateConversionPreview.run();

        spCurrency.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) { updateConversionPreview.run(); }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });

        etAmount.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { updateConversionPreview.run(); }
            @Override public void afterTextChanged(Editable s) {}
        });

        btnQuickAddCurrency.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showAddEditCurrencyDialog(null, new CurrencySavedListener() {
                    @Override
                    public void onCurrencySaved(String savedCode) {
                        currencyList.clear();
                        currencyList.addAll(db.getAllCurrencies());
                        currencyAdapter.notifyDataSetChanged();
                        for (int i = 0; i < currencyList.size(); i++) {
                            if (currencyList.get(i).code.equalsIgnoreCase(savedCode)) {
                                spCurrency.setSelection(i);
                                break;
                            }
                        }
                        updateConversionPreview.run();
                    }
                });
            }
        });

        btnCancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (isDailyBatchStep) {
                    pendingDailyBatchTypes.clear();
                    dailyBatchTotal = 0;
                }
                dialog.dismiss();
            }
        });

        btnSave.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                CurrencyItem selCur = db.getDefaultCurrency();
                int selPos = spCurrency.getSelectedItemPosition();
                if (selPos >= 0 && selPos < currencyList.size()) {
                    selCur = currencyList.get(selPos);
                }

                long origMinor;
                try {
                    origMinor = MoneyUtils.parsePositiveMajorToMinor(etAmount.getText().toString(), selCur.scale);
                } catch (Exception e) {
                    etAmount.setError(e.getMessage());
                    return;
                }

                CurrencyItem baseCur = db.getDefaultCurrency();
                BigDecimal rate = baseCur.code.equalsIgnoreCase(selCur.code) ? BigDecimal.ONE : selCur.getRateBigDecimal();
                long baseMinor = MoneyUtils.convertMinor(origMinor, selCur.scale, rate, baseCur.scale);

                String type = rbIncome.isChecked() ? Transaction.TYPE_INCOME : Transaction.TYPE_EXPENSE;
                String desc = etDescription.getText().toString().trim();
                if (desc.isEmpty()) {
                    desc = type.equals(Transaction.TYPE_EXPENSE) ? "Gasto General" : "Ingreso General";
                }
                String cat = etCategory.getText().toString().trim();
                if (cat.isEmpty()) cat = "General";

                boolean isFixed = cbIsFixed.isChecked();
                String currentMonth = DatabaseHelper.getCurrentMonthYear();
                String currentDateTime = DatabaseHelper.getCurrentDateTime();
                String txUuid = UUID.randomUUID().toString();

                Transaction t = new Transaction(
                        txUuid,
                        type,
                        origMinor,
                        selCur.code,
                        selCur.scale,
                        baseMinor,
                        baseCur.code,
                        baseCur.scale,
                        MoneyUtils.normalizeRateString(rate),
                        cat,
                        desc,
                        currentDateTime,
                        currentMonth,
                        isFixed ? 1 : 0,
                        sourceTag != null ? sourceTag : "MANUAL",
                        null
                );
                db.insertTransaction(t);

                if (isFixed) {
                    int todayDay = Calendar.getInstance().get(Calendar.DAY_OF_MONTH);
                    FixedTransaction ft = new FixedTransaction(
                            desc, type, origMinor, selCur.code, selCur.scale, cat, todayDay, DatabaseHelper.getTodayDatePrefix());
                    ft.lastAppliedMonth = currentMonth;
                    long fid = db.insertFixed(ft);
                    // Record occurrence for currentMonth so it won't re-apply this month!
                    android.content.ContentValues ocv = new android.content.ContentValues();
                    ocv.put("recurring_id", fid);
                    ocv.put("period_key", currentMonth);
                    ocv.put("scheduled_date", RecurrenceCalendarUtils.formatScheduledDate(currentMonth, todayDay));
                    ocv.put("effective_date", DatabaseHelper.getTodayDatePrefix());
                    ocv.put("created_at", currentDateTime);
                    ocv.put("transaction_uuid", txUuid);
                    ocv.put("status", "APPLIED");
                    db.getWritableDatabase().insertWithOnConflict(
                            DatabaseHelper.TABLE_OCCURRENCES, null, ocv, android.database.sqlite.SQLiteDatabase.CONFLICT_IGNORE);
                }

                if (Transaction.TYPE_EXPENSE.equals(type)) {
                    BudgetManager.checkBudgetAndNotify(MainActivity.this);
                }

                if (savedListener != null) {
                    savedListener.onTransactionSaved(txUuid);
                }
                refreshAllData();
                dialog.dismiss();
                Toast.makeText(MainActivity.this,
                        "Guardado: " + MoneyUtils.formatMoneyWithCode(origMinor, selCur.scale, selCur.symbol, selCur.code),
                        Toast.LENGTH_SHORT).show();

                if (isDailyBatchStep && !pendingDailyBatchTypes.isEmpty()) {
                    openNextDailyBatchItem();
                }
            }
        });

        dialog.show();
    }

    private void showSetLimitDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_set_limit, null);
        builder.setView(dialogView);
        final AlertDialog dialog = builder.create();

        final EditText etLimit = (EditText) dialogView.findViewById(R.id.etBudgetLimit);
        Button btnCancel = (Button) dialogView.findViewById(R.id.btnCancelLimit);
        Button btnSave = (Button) dialogView.findViewById(R.id.btnSaveLimit);

        final CurrencyItem defCur = db.getDefaultCurrency();
        long currentLimitMinor = db.getMonthlyExpenseLimitMinor();
        if (currentLimitMinor > 0) {
            etLimit.setText(MoneyUtils.formatMinorPlain(currentLimitMinor, defCur.scale));
        }

        btnCancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dialog.dismiss(); }
        });

        btnSave.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String limitStr = etLimit.getText().toString().trim();
                long limitMinor = 0L;
                if (!limitStr.isEmpty() && !"0".equals(limitStr)) {
                    try {
                        limitMinor = MoneyUtils.parseNonNegativeMajorToMinor(limitStr, defCur.scale);
                    } catch (Exception e) {
                        etLimit.setError(e.getMessage());
                        return;
                    }
                }

                db.setMonthlyExpenseLimitMinor(limitMinor);
                BudgetManager.checkBudgetAndNotify(MainActivity.this);
                refreshAllData();
                dialog.dismiss();
                Toast.makeText(MainActivity.this,
                        limitMinor > 0
                                ? "Límite establecido en " + MoneyUtils.formatMoneyWithCode(limitMinor, defCur.scale, defCur.symbol, defCur.code)
                                : "Límite mensual desactivado.",
                        Toast.LENGTH_SHORT).show();
            }
        });

        dialog.show();
    }

    private void showSimulateWalletDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_simulate_wallet, null);
        builder.setView(dialogView);
        final AlertDialog dialog = builder.create();

        final EditText etMerchant = (EditText) dialogView.findViewById(R.id.etSimulateMerchant);
        final EditText etAmount = (EditText) dialogView.findViewById(R.id.etSimulateAmount);
        Button btnCancel = (Button) dialogView.findViewById(R.id.btnCancelSimulate);
        Button btnTrigger = (Button) dialogView.findViewById(R.id.btnTriggerSimulate);

        btnCancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dialog.dismiss(); }
        });

        btnTrigger.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String merchant = etMerchant.getText().toString().trim();
                String amountStr = etAmount.getText().toString().trim();
                if (merchant.isEmpty()) merchant = "Supermercado La Torre";
                if (amountStr.isEmpty()) amountStr = "150.00";

                CurrencyItem def = db.getDefaultCurrency();
                String fullNotification = "Google Wallet: Pagaste " + def.symbol + amountStr + " " + def.code
                        + " en " + merchant + " con tu tarjeta";

                boolean processed = WalletNotificationService.processWalletNotification(
                        MainActivity.this, merchant, fullNotification, fullNotification);

                if (processed) {
                    refreshAllData();
                    dialog.dismiss();
                    Toast.makeText(MainActivity.this, "Notificación de Google Wallet procesada.", Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(MainActivity.this, "Evento ignorado por idempotencia.", Toast.LENGTH_SHORT).show();
                }
            }
        });

        dialog.show();
    }

    private void showAddOrEditFixedDialog(final FixedTransaction existing) {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_add_fixed, null);
        builder.setView(dialogView);
        final AlertDialog dialog = builder.create();

        TextView tvDialogTitle = (TextView) dialogView.findViewById(R.id.tvFixedDialogTitle);
        final RadioButton rbFixedExpense = (RadioButton) dialogView.findViewById(R.id.rbFixedExpense);
        final RadioButton rbFixedIncome = (RadioButton) dialogView.findViewById(R.id.rbFixedIncome);
        final EditText etTitle = (EditText) dialogView.findViewById(R.id.etFixedTitle);
        final EditText etCategory = (EditText) dialogView.findViewById(R.id.etFixedCategory);
        final Spinner spFixedCurrency = (Spinner) dialogView.findViewById(R.id.spFixedCurrency);
        final EditText etAmount = (EditText) dialogView.findViewById(R.id.etFixedAmount);
        final EditText etDay = (EditText) dialogView.findViewById(R.id.etFixedDay);
        Button btnCancel = (Button) dialogView.findViewById(R.id.btnCancelFixed);
        Button btnSave = (Button) dialogView.findViewById(R.id.btnSaveFixed);

        final List<CurrencyItem> currencyList = db.getAllCurrencies();
        ArrayAdapter<CurrencyItem> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, currencyList);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spFixedCurrency.setAdapter(adapter);

        String targetCurCode = existing != null ? existing.currencyCode : db.getDefaultCurrency().code;
        for (int i = 0; i < currencyList.size(); i++) {
            if (currencyList.get(i).code.equalsIgnoreCase(targetCurCode)) {
                spFixedCurrency.setSelection(i);
                break;
            }
        }

        if (existing != null) {
            tvDialogTitle.setText("Editar Movimiento Fijo");
            if (Transaction.TYPE_INCOME.equals(existing.type)) rbFixedIncome.setChecked(true);
            else rbFixedExpense.setChecked(true);
            etTitle.setText(existing.title);
            etCategory.setText(existing.category != null ? existing.category : "Fijo Mensual");
            etAmount.setText(MoneyUtils.formatMinorPlain(existing.amountMinor, existing.currencyScale));
            etDay.setText(String.valueOf(existing.dayOfMonth));
        }

        btnCancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dialog.dismiss(); }
        });

        btnSave.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String title = etTitle.getText().toString().trim();
                String cat = etCategory.getText().toString().trim();
                String dayStr = etDay.getText().toString().trim();

                if (title.isEmpty()) {
                    etTitle.setError("Ingresa un nombre");
                    return;
                }
                if (cat.isEmpty()) cat = "Fijo Mensual";

                CurrencyItem selCur = db.getDefaultCurrency();
                int selPos = spFixedCurrency.getSelectedItemPosition();
                if (selPos >= 0 && selPos < currencyList.size()) {
                    selCur = currencyList.get(selPos);
                }

                long amtMinor;
                try {
                    amtMinor = MoneyUtils.parsePositiveMajorToMinor(etAmount.getText().toString(), selCur.scale);
                } catch (Exception e) {
                    etAmount.setError(e.getMessage());
                    return;
                }

                int day = 1;
                try {
                    day = RecurrenceCalendarUtils.clampDesiredDay(Integer.parseInt(dayStr));
                } catch (Exception ignored) {}

                String type = rbFixedExpense.isChecked() ? Transaction.TYPE_EXPENSE : Transaction.TYPE_INCOME;

                if (existing != null) {
                    existing.title = title;
                    existing.category = cat;
                    existing.type = type;
                    existing.amountMinor = amtMinor;
                    existing.currencyCode = selCur.code;
                    existing.currencyScale = selCur.scale;
                    existing.dayOfMonth = day;
                    db.updateFixed(existing);
                } else {
                    FixedTransaction ft = new FixedTransaction(
                            title, type, amtMinor, selCur.code, selCur.scale, cat, day, DatabaseHelper.getTodayDatePrefix());
                    db.insertFixed(ft);
                }

                FixedTransactionsManager.evaluateAndProcessMonthlyFixed(MainActivity.this);
                refreshAllData();
                refreshRecurringView();
                dialog.dismiss();
                Toast.makeText(MainActivity.this, existing != null ? "Fijo actualizado" : "¡Fijo mensual configurado!", Toast.LENGTH_SHORT).show();
            }
        });

        dialog.show();
    }

    private void showAddOrEditReminderDialog(final ReminderItem existing) {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_add_reminder, null);
        builder.setView(dialogView);
        final AlertDialog dialog = builder.create();

        final EditText etTitle = (EditText) dialogView.findViewById(R.id.etReminderTitle);
        final EditText etAmount = (EditText) dialogView.findViewById(R.id.etReminderAmount);
        final EditText etDate = (EditText) dialogView.findViewById(R.id.etReminderDate);
        final EditText etTime = (EditText) dialogView.findViewById(R.id.etReminderTime);
        final CheckBox cbMonthly = (CheckBox) dialogView.findViewById(R.id.cbReminderMonthly);
        Button btnCancel = (Button) dialogView.findViewById(R.id.btnCancelReminder);
        Button btnSave = (Button) dialogView.findViewById(R.id.btnSaveReminder);

        final CurrencyItem defCur = db.getDefaultCurrency();

        if (existing != null) {
            etTitle.setText(existing.title);
            if (existing.amountMinor > 0) {
                etAmount.setText(MoneyUtils.formatMinorPlain(existing.amountMinor, existing.currencyScale));
            }
            etDate.setText(existing.dueDate);
            etTime.setText(existing.dueTime);
            cbMonthly.setChecked(existing.recurringMonthly == 1);
        } else {
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            Calendar cal = Calendar.getInstance();
            cal.add(Calendar.DAY_OF_YEAR, 1);
            etDate.setText(sdf.format(cal.getTime()));
        }

        btnCancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dialog.dismiss(); }
        });

        btnSave.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String title = etTitle.getText().toString().trim();
                String amountStr = etAmount.getText().toString().trim();
                String dateStr = etDate.getText().toString().trim();
                String timeStr = etTime.getText().toString().trim();

                if (title.isEmpty()) {
                    etTitle.setError("Ingresa un concepto");
                    return;
                }
                try {
                    RecurrenceCalendarUtils.parseYearMonthDay(dateStr);
                } catch (Exception e) {
                    etDate.setError("Usa formato válido YYYY-MM-DD");
                    return;
                }

                long amtMinor = 0L;
                if (!amountStr.isEmpty()) {
                    try {
                        amtMinor = MoneyUtils.parseNonNegativeMajorToMinor(amountStr, defCur.scale);
                    } catch (Exception e) {
                        etAmount.setError(e.getMessage());
                        return;
                    }
                }

                if (timeStr.isEmpty()) timeStr = "09:00";
                if (!timeStr.matches("^([01]?[0-9]|2[0-3]):[0-5][0-9]$")) {
                    etTime.setError("Usa formato HH:MM (ej. 09:00)");
                    return;
                }

                if (existing != null) {
                    ReminderManager.cancelReminder(MainActivity.this, existing.id);
                    existing.title = title;
                    existing.amountMinor = amtMinor;
                    existing.dueDate = dateStr;
                    existing.dueTime = timeStr;
                    existing.recurringMonthly = cbMonthly.isChecked() ? 1 : 0;
                    db.updateReminder(existing);
                    ReminderManager.scheduleReminder(MainActivity.this, existing);
                } else {
                    ReminderItem item = new ReminderItem(
                            title, amtMinor, defCur.code, defCur.scale, dateStr, timeStr, cbMonthly.isChecked() ? 1 : 0);
                    long id = db.insertReminder(item);
                    item.id = id;
                    ReminderManager.scheduleReminder(MainActivity.this, item);
                }

                refreshRecurringView();
                dialog.dismiss();
                Toast.makeText(MainActivity.this, existing != null ? "Recordatorio actualizado" : "¡Recordatorio programado!", Toast.LENGTH_SHORT).show();
            }
        });

        dialog.show();
    }

    // -------------------- SETTINGS, CURRENCIES, DAILY CHECK-IN & SIMULATORS --------------------

    private void refreshSettingsView() {
        suppressSettingsCheckboxCallbacks = true;
        if (cbWalletAutoSave != null) {
            cbWalletAutoSave.setChecked("1".equals(db.getSetting("wallet_auto_save", "1")));
        }
        if (cbTransportNotifEnabled != null) {
            cbTransportNotifEnabled.setChecked("1".equals(db.getSetting("transport_notif_enabled", "1")));
        }
        if (cbShoppingNotifEnabled != null) {
            cbShoppingNotifEnabled.setChecked("1".equals(db.getSetting("shopping_notif_enabled", "1")));
        }
        suppressSettingsCheckboxCallbacks = false;

        refreshDailyCheckinUI();
        refreshCurrenciesList();
    }

    private void refreshDailyCheckinUI() {
        boolean enabled = "1".equals(db.getSetting("daily_checkin_enabled", "0"));
        int hour = 21;
        int minute = 0;
        try {
            hour = Integer.parseInt(db.getSetting("daily_checkin_hour", "21"));
            minute = Integer.parseInt(db.getSetting("daily_checkin_minute", "0"));
        } catch (Exception ignored) {}

        String timeStr = String.format(Locale.US, "%02d:%02d", hour, minute);

        suppressSettingsCheckboxCallbacks = true;
        if (cbDailyCheckinEnabled != null) cbDailyCheckinEnabled.setChecked(enabled);
        suppressSettingsCheckboxCallbacks = false;

        if (tvDailyCheckinTimeStatus != null) {
            tvDailyCheckinTimeStatus.setText(enabled
                    ? "✅ Activa todos los días a las " + timeStr
                    : "⏸️ Desactivada • Hora configurada: " + timeStr);
        }
        if (tvRecurringDailyStatus != null) {
            tvRecurringDailyStatus.setText(enabled
                    ? "✅ Te preguntaremos cada día a las " + timeStr + " cuántos ingresos o egresos tuviste."
                    : "⏸️ Desactivada • Toca 'Elegir Hora' para activar la pregunta diaria.");
        }
    }

    private void showPickDailyCheckinTimeDialog() {
        int hour = 21;
        int minute = 0;
        try {
            hour = Integer.parseInt(db.getSetting("daily_checkin_hour", "21"));
            minute = Integer.parseInt(db.getSetting("daily_checkin_minute", "0"));
        } catch (Exception ignored) {}

        TimePickerDialog tpd = new TimePickerDialog(this, new TimePickerDialog.OnTimeSetListener() {
            @Override
            public void onTimeSet(TimePicker view, int hourOfDay, int minuteOfHour) {
                db.setSetting("daily_checkin_hour", String.valueOf(hourOfDay));
                db.setSetting("daily_checkin_minute", String.valueOf(minuteOfHour));
                db.setSetting("daily_checkin_enabled", "1");
                ReminderManager.scheduleDailyCheckin(MainActivity.this);
                refreshDailyCheckinUI();

                String formatted = String.format(Locale.US, "%02d:%02d", hourOfDay, minuteOfHour);
                Toast.makeText(MainActivity.this,
                        "⏰ Pregunta diaria programada a las " + formatted, Toast.LENGTH_LONG).show();
            }
        }, hour, minute, true);
        tpd.setTitle("Hora de la pregunta diaria");
        tpd.show();
    }

    private void showDailyCheckinDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_daily_checkin, null);
        builder.setView(dialogView);
        final AlertDialog dialog = builder.create();

        TextView tvSummary = (TextView) dialogView.findViewById(R.id.tvDailyCheckinSummary);
        final EditText etExpCount = (EditText) dialogView.findViewById(R.id.etDailyExpenseCount);
        final EditText etIncCount = (EditText) dialogView.findViewById(R.id.etDailyIncomeCount);
        Button btnStartBatch = (Button) dialogView.findViewById(R.id.btnStartDailyBatch);
        Button btnQuickExp = (Button) dialogView.findViewById(R.id.btnDailyQuickExpense);
        Button btnQuickInc = (Button) dialogView.findViewById(R.id.btnDailyQuickIncome);
        Button btnClose = (Button) dialogView.findViewById(R.id.btnCloseDailyCheckin);

        int todayInc = db.getTodayCountByType(Transaction.TYPE_INCOME);
        int todayExp = db.getTodayCountByType(Transaction.TYPE_EXPENSE);
        long todayIncMinor = db.getTodayTotalMinorByType(Transaction.TYPE_INCOME);
        long todayExpMinor = db.getTodayTotalMinorByType(Transaction.TYPE_EXPENSE);

        tvSummary.setText("Hoy llevas:\n• " + todayInc + " ingresos (" + db.formatBaseMoneyMinorWithCode(todayIncMinor) + ")\n"
                + "• " + todayExp + " egresos (" + db.formatBaseMoneyMinorWithCode(todayExpMinor) + ")");

        btnStartBatch.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int expN = 0;
                int incN = 0;
                try { String s = etExpCount.getText().toString().trim(); if (!s.isEmpty()) expN = Integer.parseInt(s); } catch (Exception ignored) {}
                try { String s = etIncCount.getText().toString().trim(); if (!s.isEmpty()) incN = Integer.parseInt(s); } catch (Exception ignored) {}

                expN = Math.max(0, Math.min(20, expN));
                incN = Math.max(0, Math.min(20, incN));

                if (expN == 0 && incN == 0) {
                    dialog.dismiss();
                    Toast.makeText(MainActivity.this, "¡Perfecto! Día al corriente.", Toast.LENGTH_SHORT).show();
                    return;
                }

                pendingDailyBatchTypes.clear();
                for (int i = 0; i < expN; i++) pendingDailyBatchTypes.add(Transaction.TYPE_EXPENSE);
                for (int i = 0; i < incN; i++) pendingDailyBatchTypes.add(Transaction.TYPE_INCOME);
                dailyBatchTotal = pendingDailyBatchTypes.size();
                dialog.dismiss();
                openNextDailyBatchItem();
            }
        });

        btnQuickExp.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
                showAddTransactionDialog(Transaction.TYPE_EXPENSE, "▼ Registrar Egreso del Día", null, null, "General", 0L, null, "DAILY_CHECKIN", false, null);
            }
        });

        btnQuickInc.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
                showAddTransactionDialog(Transaction.TYPE_INCOME, "▲ Registrar Ingreso del Día", null, null, "General", 0L, null, "DAILY_CHECKIN", false, null);
            }
        });

        btnClose.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dialog.dismiss(); }
        });

        dialog.show();
    }

    private void openNextDailyBatchItem() {
        if (pendingDailyBatchTypes.isEmpty()) return;
        String nextType = pendingDailyBatchTypes.remove(0);
        int currentStep = dailyBatchTotal - pendingDailyBatchTypes.size();
        boolean isExpense = Transaction.TYPE_EXPENSE.equals(nextType);

        String title = (isExpense ? "▼ Egreso del Día" : "▲ Ingreso del Día") + " (" + currentStep + " de " + dailyBatchTotal + ")";
        String subtitle = "Registro diario: paso " + currentStep + " de " + dailyBatchTotal + ". Elige moneda e ingresa el monto.";

        showAddTransactionDialog(nextType, title, subtitle, null, "General", 0L, null, "DAILY_CHECKIN", true, null);
    }

    private void refreshCurrenciesList() {
        if (llCurrenciesList == null) return;
        llCurrenciesList.removeAllViews();

        List<CurrencyItem> list = db.getAllCurrencies();
        CurrencyItem defCur = db.getDefaultCurrency();
        LayoutInflater inflater = LayoutInflater.from(this);

        for (final CurrencyItem cur : list) {
            View itemView = inflater.inflate(R.layout.item_currency, llCurrenciesList, false);
            TextView tvBadge = (TextView) itemView.findViewById(R.id.tvCurrencyBadge);
            TextView tvTitle = (TextView) itemView.findViewById(R.id.tvCurrencyItemTitle);
            TextView tvRate = (TextView) itemView.findViewById(R.id.tvCurrencyItemRate);
            Button btnEdit = (Button) itemView.findViewById(R.id.btnEditCurrency);
            Button btnDelete = (Button) itemView.findViewById(R.id.btnDeleteCurrency);

            tvBadge.setText(cur.code);
            tvBadge.setBackgroundResource(cur.isDefault == 1 ? R.drawable.bg_button_income : R.drawable.bg_button_primary);
            tvTitle.setText(cur.name + " (" + cur.symbol + ") • " + cur.scale + " dec.");

            if (cur.isDefault == 1) {
                tvRate.setText("★ Moneda base principal (1 = 1)");
                btnDelete.setVisibility(View.INVISIBLE);
            } else {
                String vig = (cur.updatedAt != null && !cur.updatedAt.isEmpty()) ? (" • " + cur.updatedAt) : "";
                tvRate.setText("Tasa manual: 1 " + cur.code + " = " + cur.rateDecimal + " " + defCur.code + vig);
                btnDelete.setVisibility(View.VISIBLE);
            }

            btnEdit.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    showAddEditCurrencyDialog(cur, null);
                }
            });

            btnDelete.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (db.deleteCurrency(cur.id)) {
                        refreshCurrenciesList();
                        Toast.makeText(MainActivity.this, "Moneda " + cur.code + " eliminada", Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(MainActivity.this, "No se puede eliminar la moneda base principal", Toast.LENGTH_SHORT).show();
                    }
                }
            });

            llCurrenciesList.addView(itemView);
        }
    }

    private void showAddEditCurrencyDialog(final CurrencyItem existing, final CurrencySavedListener onSavedCallback) {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_add_currency, null);
        builder.setView(dialogView);
        final AlertDialog dialog = builder.create();

        TextView tvTitle = (TextView) dialogView.findViewById(R.id.tvCurrencyDialogTitle);
        final EditText etCode = (EditText) dialogView.findViewById(R.id.etCurrencyCode);
        final EditText etSymbol = (EditText) dialogView.findViewById(R.id.etCurrencySymbol);
        final EditText etScale = (EditText) dialogView.findViewById(R.id.etCurrencyScale);
        final EditText etName = (EditText) dialogView.findViewById(R.id.etCurrencyName);
        TextView tvRateLabel = (TextView) dialogView.findViewById(R.id.tvCurrencyRateLabel);
        final EditText etRate = (EditText) dialogView.findViewById(R.id.etCurrencyRate);
        final TextView tvInverse = (TextView) dialogView.findViewById(R.id.tvCurrencyInversePreview);
        final CheckBox cbDefault = (CheckBox) dialogView.findViewById(R.id.cbCurrencyDefault);
        Button btnCancel = (Button) dialogView.findViewById(R.id.btnCancelCurrency);
        Button btnSave = (Button) dialogView.findViewById(R.id.btnSaveCurrency);

        final CurrencyItem currentBase = db.getDefaultCurrency();
        tvRateLabel.setText("TASA MANUAL (1 unidad = ¿cuánto en " + currentBase.code + "?)");

        if (existing != null) {
            tvTitle.setText("💱 Editar Moneda: " + existing.code);
            etCode.setText(existing.code);
            etCode.setEnabled(false);
            etSymbol.setText(existing.symbol);
            etScale.setText(String.valueOf(existing.scale));
            etName.setText(existing.name);
            etRate.setText(existing.rateDecimal);
            cbDefault.setChecked(existing.isDefault == 1);
            if (existing.isDefault == 1) {
                cbDefault.setEnabled(false);
                etRate.setEnabled(false);
            }
        }

        final Runnable updateInverseText = new Runnable() {
            @Override
            public void run() {
                String code = etCode.getText().toString().trim().toUpperCase(Locale.US);
                if (code.isEmpty()) code = "MON";
                try {
                    BigDecimal r = MoneyUtils.parsePositiveRate(etRate.getText().toString());
                    BigDecimal inv = BigDecimal.ONE.divide(r, 6, RoundingMode.HALF_UP).stripTrailingZeros();
                    tvInverse.setText("Dirección: 1 " + code + " = " + MoneyUtils.normalizeRateString(r) + " " + currentBase.code
                            + "  •  Inversa: 1 " + currentBase.code + " ≈ " + inv.toPlainString() + " " + code);
                } catch (Exception e) {
                    tvInverse.setText("");
                }
            }
        };
        updateInverseText.run();

        etRate.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { updateInverseText.run(); }
            @Override public void afterTextChanged(Editable s) {}
        });

        etCode.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (existing == null) {
                    String c = s.toString().trim().toUpperCase(Locale.US);
                    if (!c.isEmpty()) {
                        etScale.setText(String.valueOf(MoneyUtils.getDefaultScaleForCurrency(c)));
                    }
                }
                updateInverseText.run();
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        btnCancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dialog.dismiss(); }
        });

        btnSave.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final String code = etCode.getText().toString().trim().toUpperCase(Locale.US);
                String symbol = etSymbol.getText().toString().trim();
                String name = etName.getText().toString().trim();
                String scaleStr = etScale.getText().toString().trim();
                String rateStr = etRate.getText().toString().trim();

                if (code.length() < 2) {
                    etCode.setError("Ingresa el código ISO (ej. GTQ, USD, BRL)");
                    return;
                }
                if (symbol.isEmpty()) symbol = "$";
                if (name.isEmpty()) name = code;

                int scale = 2;
                try {
                    scale = Integer.parseInt(scaleStr);
                    if (scale < 0 || scale > 4) {
                        etScale.setError("Escala válida: 0 a 4");
                        return;
                    }
                } catch (Exception e) {
                    etScale.setError("Escala inválida");
                    return;
                }

                BigDecimal rateBd = BigDecimal.ONE;
                if (existing == null || existing.isDefault == 0) {
                    try {
                        rateBd = MoneyUtils.parsePositiveRate(rateStr);
                    } catch (Exception e) {
                        etRate.setError(e.getMessage());
                        return;
                    }
                }

                final boolean wantsNewDefault = cbDefault.isChecked() && !currentBase.code.equalsIgnoreCase(code);
                final CurrencyItem savedItem = new CurrencyItem(
                        code, symbol, name, scale,
                        wantsNewDefault ? "1" : MoneyUtils.normalizeRateString(rateBd),
                        "Actualizada " + DatabaseHelper.getTodayDatePrefix(),
                        (existing != null && existing.isDefault == 1) ? 1 : 0
                );
                db.insertOrUpdateCurrency(savedItem);

                if (wantsNewDefault) {
                    dialog.dismiss();
                    promptHistoricalBaseConversionPolicy(currentBase, savedItem, rateBd, onSavedCallback);
                    return;
                }

                refreshCurrenciesList();
                refreshAllData();
                if (onSavedCallback != null) onSavedCallback.onCurrencySaved(code);
                dialog.dismiss();
                Toast.makeText(MainActivity.this,
                        "Moneda " + code + " guardada (tus movimientos históricos no fueron alterados).",
                        Toast.LENGTH_SHORT).show();
            }
        });

        dialog.show();
    }

    /**
     * Explicit policy dialog when switching base currency if historical transactions exist.
     * Never silently mixes or overwrites historical base amounts!
     */
    private void promptHistoricalBaseConversionPolicy(
            final CurrencyItem oldBase,
            final CurrencyItem newBase,
            final BigDecimal enteredRateNewInOld,
            final CurrencySavedListener onSavedCallback) {

        int histCount = db.countTransactionsInBaseCurrency(oldBase.code);
        if (histCount == 0) {
            db.setDefaultCurrencyOnly(newBase.code);
            refreshCurrenciesList();
            refreshAllData();
            if (onSavedCallback != null) onSavedCallback.onCurrencySaved(newBase.code);
            Toast.makeText(this, "Moneda base cambiada a " + newBase.code, Toast.LENGTH_SHORT).show();
            return;
        }

        // Default suggested factor: if 1 newBase = R oldBase, then 1 oldBase = (1/R) newBase
        BigDecimal suggestedOldToNew = BigDecimal.ONE;
        if (enteredRateNewInOld != null && enteredRateNewInOld.compareTo(BigDecimal.ZERO) > 0) {
            suggestedOldToNew = BigDecimal.ONE.divide(enteredRateNewInOld, 6, RoundingMode.HALF_UP).stripTrailingZeros();
        }

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(40, 24, 40, 12);

        TextView tv = new TextView(this);
        tv.setText("Tienes " + histCount + " movimientos registrados con moneda base " + oldBase.code + ".\n\n"
                + "Política de conversión histórica:\n"
                + "• Opción 1 (Convertir base histórica): convierte el equivalente base de esos " + histCount
                + " movimientos a " + newBase.code + " usando la tasa que confirmes abajo (conservando siempre su importe y moneda original intactos).\n"
                + "• Opción 2 (No convertir historial): cambia la moneda base solo para futuros registros y muestra el saldo histórico de "
                + oldBase.code + " por separado sin mezclarlos.");
        tv.setTextSize(12);
        layout.addView(tv);

        final EditText etFactor = new EditText(this);
        etFactor.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        etFactor.setText(suggestedOldToNew.toPlainString());
        etFactor.setHint("1 " + oldBase.code + " = ¿cuántos " + newBase.code + "?");
        layout.addView(etFactor);

        new AlertDialog.Builder(this)
                .setTitle("Cambiar Moneda Base: " + oldBase.code + " → " + newBase.code)
                .setView(layout)
                .setPositiveButton("Convertir base histórica", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        try {
                            BigDecimal factor = MoneyUtils.parsePositiveRate(etFactor.getText().toString());
                            int n = db.changeDefaultCurrencyAndConvertHistoryAtomic(newBase.code, factor);
                            refreshCurrenciesList();
                            refreshAllData();
                            if (onSavedCallback != null) onSavedCallback.onCurrencySaved(newBase.code);
                            Toast.makeText(MainActivity.this,
                                    "Base cambiada a " + newBase.code + " (" + n + " registros históricos convertidos atómicamente).",
                                    Toast.LENGTH_LONG).show();
                        } catch (Exception e) {
                            Toast.makeText(MainActivity.this, "Tasa inválida: " + e.getMessage(), Toast.LENGTH_LONG).show();
                        }
                    }
                })
                .setNeutralButton("Separar sin convertir", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        db.setDefaultCurrencyOnly(newBase.code);
                        refreshCurrenciesList();
                        refreshAllData();
                        if (onSavedCallback != null) onSavedCallback.onCurrencySaved(newBase.code);
                        Toast.makeText(MainActivity.this,
                                "Base cambiada a " + newBase.code + ". El saldo anterior en " + oldBase.code + " se muestra separado.",
                                Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void showSimulateTransportDialog() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(40, 24, 40, 12);

        TextView tvInfo = new TextView(this);
        tvInfo.setText("Simula una notificación de transporte, delivery o compras para probar la sugerencia y la Bandeja de Revisión:");
        tvInfo.setTextSize(12);
        layout.addView(tvInfo);

        final Spinner spKind = new Spinner(this);
        final String[] presets = new String[]{
                "🍔 PedidosYa (Comida / Delivery)",
                "🚗 Uber (Transporte)",
                "🍔 Rappi (Comida / Delivery)",
                "🛍️ Mercado Libre (Compras)",
                "🛍️ Amazon (Compras)",
                "🛍️ SHEIN (Compras)"
        };
        ArrayAdapter<String> presetAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, presets);
        presetAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spKind.setAdapter(presetAdapter);
        layout.addView(spKind);

        final EditText etAmountOpt = new EditText(this);
        etAmountOpt.setHint("Monto opcional (vacío para preguntar cuánto gastaste)");
        etAmountOpt.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        layout.addView(etAmountOpt);

        new AlertDialog.Builder(this)
                .setTitle("🍔 Simular Notificación de App")
                .setView(layout)
                .setPositiveButton("Enviar Notificación", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        int idx = spKind.getSelectedItemPosition();
                        String app = "PedidosYa";
                        String kind = WalletNotificationService.KIND_DELIVERY;
                        if (idx == 1) { app = "Uber"; kind = WalletNotificationService.KIND_TRANSPORT; }
                        else if (idx == 2) { app = "Rappi"; kind = WalletNotificationService.KIND_DELIVERY; }
                        else if (idx == 3) { app = "Mercado Libre"; kind = WalletNotificationService.KIND_SHOPPING; }
                        else if (idx == 4) { app = "Amazon"; kind = WalletNotificationService.KIND_SHOPPING; }
                        else if (idx == 5) { app = "SHEIN"; kind = WalletNotificationService.KIND_SHOPPING; }

                        String amt = etAmountOpt.getText().toString().trim();
                        CurrencyItem def = db.getDefaultCurrency();
                        String msg;
                        if (WalletNotificationService.KIND_TRANSPORT.equals(kind)) {
                            msg = amt.isEmpty()
                                    ? app + ": ¡Gracias por viajar con nosotros! Llegaste a tu destino."
                                    : app + ": Tu viaje ha finalizado. Total: " + def.symbol + amt + " " + def.code;
                        } else if (WalletNotificationService.KIND_DELIVERY.equals(kind)) {
                            msg = amt.isEmpty()
                                    ? app + ": ¡Pedido confirmado! El restaurante está preparando tu pedido."
                                    : app + ": Pedido confirmado. Total pagado: " + def.symbol + amt + " " + def.code;
                        } else {
                            msg = amt.isEmpty()
                                    ? app + ": ¡Compra aprobada! Estamos preparando tu envío."
                                    : app + ": Compra confirmada por " + def.symbol + amt + " " + def.code;
                        }

                        WalletNotificationService.processAppExpensePrompt(
                                MainActivity.this, app, kind, app, msg, msg, true);
                        refreshAllData();
                        Toast.makeText(MainActivity.this,
                                "🔔 Sugerencia de " + app + " enviada y añadida a tu Bandeja de Revisión.",
                                Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }
}
