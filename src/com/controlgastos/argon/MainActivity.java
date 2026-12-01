package com.controlgastos.argon;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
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
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.TimePicker;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {

    private static final int REQ_EXPORT_BACKUP_FILE = 5001;
    private static final int REQ_IMPORT_BACKUP_FILE = 5002;
    private static final int REQ_POST_NOTIFICATIONS = 7001;

    private DatabaseHelper db;

    // Navigation Tabs
    private Button tabDashboard, tabHistory, tabCategories, tabRecurring, tabBackup, tabSettings;
    private View viewTabDashboard, viewTabHistory, viewTabCategories, viewTabRecurring, viewTabBackup, viewTabSettings;

    // Dashboard Views
    private TextView tvBalanceLabel, tvTotalBalance, tvMonthIncome, tvMonthExpense;
    private ProgressBar pbBudgetProgress;
    private TextView tvBudgetStatus, tvWalletStatusBadge, tvEmptyRecent;
    private LinearLayout llRecentTransactions;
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
    private TextView tvBackupSummaryStats, tvBackupStatus;
    private Button btnExportBackupFile, btnShareBackupFile, btnImportBackupFile, btnRestoreFromText;
    private CheckBox cbReplaceOnRestore;

    // Settings Views
    private Button btnSettingsOpenAccess, btnSettingsSimulateTest, btnSettingsSimulateTransport, btnSettingsSetLimit;
    private CheckBox cbTransportNotifEnabled, cbShoppingNotifEnabled, cbDailyCheckinEnabled;
    private TextView tvDailyCheckinTimeStatus;
    private Button btnPickDailyCheckinTime, btnTestDailyCheckin, btnAddCurrency;
    private LinearLayout llCurrenciesList;
    private boolean suppressSettingsCheckboxCallbacks = false;

    // Sequential registration queue for Daily Check-in
    private final List<String> pendingDailyBatchTypes = new ArrayList<>();
    private int dailyBatchTotal = 0;

    // Safe in-process listener for live wallet transactions
    private final WalletNotificationService.OnTransactionAddedListener walletTransactionListener =
            new WalletNotificationService.OnTransactionAddedListener() {
                @Override
                public void onTransactionAdded() {
                    refreshAllData();
                }
            };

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

        // Request POST_NOTIFICATIONS permission on Android 13+
        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, REQ_POST_NOTIFICATIONS);
            }
        }

        // Process any recurring fixed transactions for this month automatically
        int applied = FixedTransactionsManager.processMonthlyFixed(this);
        if (applied > 0) {
            Toast.makeText(this, "Se aplicaron " + applied + " movimientos fijos de este mes.", Toast.LENGTH_SHORT).show();
        }

        // Reschedule reminders & daily check-in
        ReminderManager.rescheduleAll(this);

        // Register in-process listener (no global broadcast)
        WalletNotificationService.setOnTransactionAddedListener(walletTransactionListener);

        refreshAllData();
        refreshSettingsView();

        // Handle actions coming from notifications (Uber/PedidosYa/Shopping prompt or Daily Check-in)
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

        // Clear extra so it doesn't re-trigger on resume
        intent.removeExtra(WalletNotificationService.EXTRA_OPEN_ACTION);

        if (WalletNotificationService.ACTION_APP_EXPENSE_PROMPT.equals(action)) {
            String appName = intent.getStringExtra(WalletNotificationService.EXTRA_PREFILL_APP);
            String desc = intent.getStringExtra(WalletNotificationService.EXTRA_PREFILL_DESC);
            String cat = intent.getStringExtra(WalletNotificationService.EXTRA_PREFILL_CATEGORY);
            String kind = intent.getStringExtra(WalletNotificationService.EXTRA_PREFILL_KIND);
            double amt = intent.getDoubleExtra(WalletNotificationService.EXTRA_PREFILL_AMOUNT, 0);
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
                    "Se detectó una notificación de " + appName + ". Confirma o ingresa el monto y elige la moneda.",
                    desc,
                    cat,
                    amt,
                    curCode,
                    sourceTag,
                    false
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
        // Tabs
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
        tvMonthIncome = (TextView) findViewById(R.id.tvMonthIncome);
        tvMonthExpense = (TextView) findViewById(R.id.tvMonthExpense);
        pbBudgetProgress = (ProgressBar) findViewById(R.id.pbBudgetProgress);
        tvBudgetStatus = (TextView) findViewById(R.id.tvBudgetStatus);
        tvWalletStatusBadge = (TextView) findViewById(R.id.tvWalletStatusBadge);
        tvEmptyRecent = (TextView) findViewById(R.id.tvEmptyRecent);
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
        btnExportBackupFile = (Button) findViewById(R.id.btnExportBackupFile);
        btnShareBackupFile = (Button) findViewById(R.id.btnShareBackupFile);
        btnImportBackupFile = (Button) findViewById(R.id.btnImportBackupFile);
        btnRestoreFromText = (Button) findViewById(R.id.btnRestoreFromText);
        cbReplaceOnRestore = (CheckBox) findViewById(R.id.cbReplaceOnRestore);

        // Settings
        btnSettingsOpenAccess = (Button) findViewById(R.id.btnSettingsOpenAccess);
        btnSettingsSimulateTest = (Button) findViewById(R.id.btnSettingsSimulateTest);
        btnSettingsSimulateTransport = (Button) findViewById(R.id.btnSettingsSimulateTransport);
        btnSettingsSetLimit = (Button) findViewById(R.id.btnSettingsSetLimit);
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
        tabDashboard.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                switchTab(0);
            }
        });
        tabHistory.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                switchTab(1);
            }
        });
        tabCategories.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                switchTab(2);
            }
        });
        tabRecurring.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                switchTab(3);
            }
        });
        tabBackup.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                switchTab(4);
            }
        });
        tabSettings.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                switchTab(5);
            }
        });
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

        if (index == 1) refreshHistoryView();
        if (index == 2) refreshCategoriesView();
        if (index == 3) refreshRecurringView();
        if (index == 4) refreshBackupView();
        if (index == 5) refreshSettingsView();
    }

    private void setupActions() {
        // Add expense / income
        btnQuickExpense.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showAddTransactionDialog(Transaction.TYPE_EXPENSE);
            }
        });
        btnQuickIncome.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showAddTransactionDialog(Transaction.TYPE_INCOME);
            }
        });

        // Config limit
        View.OnClickListener limitClickListener = new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showSetLimitDialog();
            }
        };
        btnConfigLimit.setOnClickListener(limitClickListener);
        btnSettingsSetLimit.setOnClickListener(limitClickListener);

        // Wallet permissions & simulator
        View.OnClickListener walletPermListener = new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openNotificationSettings();
            }
        };
        btnEnableWalletPermission.setOnClickListener(walletPermListener);
        btnSettingsOpenAccess.setOnClickListener(walletPermListener);

        View.OnClickListener simulateListener = new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showSimulateWalletDialog();
            }
        };
        btnSimulateWallet.setOnClickListener(simulateListener);
        btnSettingsSimulateTest.setOnClickListener(simulateListener);

        // History month navigation
        btnPrevMonth.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                currentSelectedCal.add(Calendar.MONTH, -1);
                refreshHistoryView();
            }
        });
        btnNextMonth.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                currentSelectedCal.add(Calendar.MONTH, 1);
                refreshHistoryView();
            }
        });

        // History filters
        btnFilterAll.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setHistoryFilter("ALL");
            }
        });
        btnFilterExpense.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setHistoryFilter("EXPENSE");
            }
        });
        btnFilterIncome.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setHistoryFilter("INCOME");
            }
        });
        btnFilterWallet.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setHistoryFilter("GOOGLE_WALLET");
            }
        });

        // Categories actions
        btnCatPeriodMonth.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                catFilterByMonth = true;
                refreshCategoriesView();
            }
        });
        btnCatPeriodAll.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                catFilterByMonth = false;
                refreshCategoriesView();
            }
        });
        btnCatPrevMonth.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                catSelectedCal.add(Calendar.MONTH, -1);
                refreshCategoriesView();
            }
        });
        btnCatNextMonth.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                catSelectedCal.add(Calendar.MONTH, 1);
                refreshCategoriesView();
            }
        });
        btnCatTypeExpense.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                catCurrentType = Transaction.TYPE_EXPENSE;
                refreshCategoriesView();
            }
        });
        btnCatTypeIncome.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                catCurrentType = Transaction.TYPE_INCOME;
                refreshCategoriesView();
            }
        });

        // Add fixed & reminders
        btnAddFixed.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showAddFixedDialog();
            }
        });
        btnAddReminder.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showAddReminderDialog();
            }
        });

        // Backup & Restore actions
        btnExportBackupFile.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startExportBackupFile();
            }
        });
        btnShareBackupFile.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                shareOrCopyBackup();
            }
        });
        btnImportBackupFile.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startImportBackupFile();
            }
        });
        btnRestoreFromText.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showRestoreFromTextDialog();
            }
        });

        // Transport & Shopping/Delivery settings & simulator
        cbTransportNotifEnabled.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                if (suppressSettingsCheckboxCallbacks) return;
                db.setSetting("transport_notif_enabled", isChecked ? "1" : "0");
                Toast.makeText(MainActivity.this,
                        isChecked ? "Detección de Uber/transporte activada" : "Detección de Uber/transporte desactivada",
                        Toast.LENGTH_SHORT).show();
            }
        });

        cbShoppingNotifEnabled.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                if (suppressSettingsCheckboxCallbacks) return;
                db.setSetting("shopping_notif_enabled", isChecked ? "1" : "0");
                Toast.makeText(MainActivity.this,
                        isChecked ? "Detección de PedidosYa/compras activada" : "Detección de PedidosYa/compras desactivada",
                        Toast.LENGTH_SHORT).show();
            }
        });

        btnSettingsSimulateTransport.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showSimulateTransportDialog();
            }
        });

        // Daily check-in notification controls
        cbDailyCheckinEnabled.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                if (suppressSettingsCheckboxCallbacks) return;
                db.setSetting("daily_checkin_enabled", isChecked ? "1" : "0");
                if (isChecked) {
                    ReminderManager.scheduleDailyCheckin(MainActivity.this);
                    Toast.makeText(MainActivity.this, "Notificación diaria activada", Toast.LENGTH_SHORT).show();
                } else {
                    ReminderManager.cancelDailyCheckin(MainActivity.this);
                    Toast.makeText(MainActivity.this, "Notificación diaria desactivada", Toast.LENGTH_SHORT).show();
                }
                refreshDailyCheckinUI();
            }
        });

        View.OnClickListener pickDailyTimeListener = new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showPickDailyCheckinTimeDialog();
            }
        };
        btnPickDailyCheckinTime.setOnClickListener(pickDailyTimeListener);
        btnRecurringConfigDaily.setOnClickListener(pickDailyTimeListener);

        btnTestDailyCheckin.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ReminderReceiver.showDailyCheckinNotification(MainActivity.this);
                Toast.makeText(MainActivity.this, "¡Notificación diaria enviada! Tócala en la barra superior.", Toast.LENGTH_LONG).show();
            }
        });

        btnRecurringOpenDailyNow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showDailyCheckinDialog();
            }
        });

        // Currencies add button
        btnAddCurrency.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showAddEditCurrencyDialog(null, null);
            }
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

    private void refreshAllData() {
        String currentMonth = DatabaseHelper.getCurrentMonthYear();
        CurrencyItem defCur = db.getDefaultCurrency();
        if (tvBalanceLabel != null) {
            tvBalanceLabel.setText("BALANCE DISPONIBLE (" + defCur.code + ")");
        }

        // 1. Balance
        double totalBalance = db.getTotalBalance();
        tvTotalBalance.setText(String.format(Locale.getDefault(), "%s%.2f %s", defCur.symbol, totalBalance, defCur.code));
        if (totalBalance < 0) {
            tvTotalBalance.setTextColor(Color.parseColor("#F5365C"));
        } else {
            tvTotalBalance.setTextColor(Color.parseColor("#5E72E4"));
        }

        // 2. Month Income & Expense
        double mIncome = db.getMonthIncome(currentMonth);
        double mExpense = db.getMonthExpense(currentMonth);
        tvMonthIncome.setText(String.format(Locale.getDefault(), "%s%.2f", defCur.symbol, mIncome));
        tvMonthExpense.setText(String.format(Locale.getDefault(), "%s%.2f", defCur.symbol, mExpense));

        // 3. Budget Limit
        String limitStr = db.getSetting("monthly_expense_limit", "0");
        double limit = 0;
        try {
            limit = Double.parseDouble(limitStr);
        } catch (Exception ignored) {}

        if (limit > 0) {
            int progress = (int) Math.min(100, Math.round((mExpense / limit) * 100));
            pbBudgetProgress.setProgress(progress);

            if (mExpense >= limit) {
                tvBudgetStatus.setText(String.format(Locale.getDefault(), "⚠️ ¡Límite alcanzado! Gastado: %s%.2f / %s%.2f (100%%)", defCur.symbol, mExpense, defCur.symbol, limit));
                tvBudgetStatus.setTextColor(Color.parseColor("#F5365C"));
            } else {
                tvBudgetStatus.setText(String.format(Locale.getDefault(), "Gastado: %s%.2f de %s%.2f (%d%% consumido)", defCur.symbol, mExpense, defCur.symbol, limit, progress));
                tvBudgetStatus.setTextColor(Color.parseColor("#525F7F"));
            }
        } else {
            pbBudgetProgress.setProgress(0);
            tvBudgetStatus.setText("Límite mensual no configurado.");
            tvBudgetStatus.setTextColor(Color.parseColor("#8898AA"));
        }

        // 4. Recent Transactions
        refreshRecentList();

        // 5. Update Wallet status badge
        updateWalletPermissionBadge();

        // 6. Refresh secondary views if visible
        if (viewTabHistory.getVisibility() == View.VISIBLE) {
            refreshHistoryView();
        }
        if (viewTabCategories.getVisibility() == View.VISIBLE) {
            refreshCategoriesView();
        }
        if (viewTabRecurring.getVisibility() == View.VISIBLE) {
            refreshRecurringView();
        }
        if (viewTabBackup.getVisibility() == View.VISIBLE) {
            refreshBackupView();
        }
        if (viewTabSettings.getVisibility() == View.VISIBLE) {
            refreshSettingsView();
        }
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
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM", Locale.getDefault());
        SimpleDateFormat displaySdf = new SimpleDateFormat("MMMM yyyy", new Locale("es", "ES"));

        String monthKey = sdf.format(currentSelectedCal.getTime());
        String displayMonth = displaySdf.format(currentSelectedCal.getTime());
        tvSelectedMonth.setText(displayMonth.substring(0, 1).toUpperCase(Locale.getDefault()) + displayMonth.substring(1));

        double mIncome = db.getMonthIncome(monthKey);
        double mExpense = db.getMonthExpense(monthKey);
        double mNet = mIncome - mExpense;

        CurrencyItem defCur = db.getDefaultCurrency();
        tvHistoryMonthIncome.setText(String.format(Locale.getDefault(), "%s%.2f", defCur.symbol, mIncome));
        tvHistoryMonthExpense.setText(String.format(Locale.getDefault(), "%s%.2f", defCur.symbol, mExpense));
        tvHistoryMonthNet.setText(String.format(Locale.getDefault(), "%s%.2f", defCur.symbol, mNet));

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
        // Update period buttons
        btnCatPeriodMonth.setBackgroundResource(catFilterByMonth ? R.drawable.bg_button_primary : R.drawable.bg_card);
        btnCatPeriodMonth.setTextColor(catFilterByMonth ? Color.WHITE : Color.parseColor("#525F7F"));

        btnCatPeriodAll.setBackgroundResource(!catFilterByMonth ? R.drawable.bg_button_primary : R.drawable.bg_card);
        btnCatPeriodAll.setTextColor(!catFilterByMonth ? Color.WHITE : Color.parseColor("#525F7F"));

        llCatMonthSelector.setVisibility(catFilterByMonth ? View.VISIBLE : View.GONE);

        // Update type buttons
        boolean isExpense = Transaction.TYPE_EXPENSE.equals(catCurrentType);
        btnCatTypeExpense.setBackgroundResource(isExpense ? R.drawable.bg_button_expense : R.drawable.bg_card);
        btnCatTypeExpense.setTextColor(isExpense ? Color.WHITE : Color.parseColor("#525F7F"));

        btnCatTypeIncome.setBackgroundResource(!isExpense ? R.drawable.bg_button_income : R.drawable.bg_card);
        btnCatTypeIncome.setTextColor(!isExpense ? Color.WHITE : Color.parseColor("#525F7F"));

        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM", Locale.getDefault());
        SimpleDateFormat displaySdf = new SimpleDateFormat("MMMM yyyy", new Locale("es", "ES"));
        final String monthKey = catFilterByMonth ? sdf.format(catSelectedCal.getTime()) : null;

        if (catFilterByMonth) {
            String displayMonth = displaySdf.format(catSelectedCal.getTime());
            tvCatSelectedMonth.setText(displayMonth.substring(0, 1).toUpperCase(Locale.getDefault()) + displayMonth.substring(1));
        }

        List<CategorySummary> summaries = db.getCategorySummaries(monthKey, catCurrentType);
        double grandTotal = 0;
        int totalItems = 0;
        for (CategorySummary cs : summaries) {
            grandTotal += cs.totalAmount;
            totalItems += cs.count;
        }

        CurrencyItem defCur = db.getDefaultCurrency();
        tvCatBannerLabel.setText(isExpense ? "TOTAL DE GASTOS POR CATEGORÍA (" + defCur.code + ")" : "TOTAL DE INGRESOS POR CATEGORÍA (" + defCur.code + ")");
        tvCatBannerSub.setText(summaries.size() + " categorías • " + totalItems + " movimientos agrupados");
        tvCatGrandTotal.setText(String.format(Locale.getDefault(), "%s%s%.2f", isExpense ? "-" : "+", defCur.symbol, grandTotal));
        tvCatGrandTotal.setTextColor(Color.parseColor(isExpense ? "#F5365C" : "#2DCE89"));

        llCategoriesList.removeAllViews();

        if (summaries.isEmpty()) {
            TextView emptyTv = new TextView(this);
            emptyTv.setText(isExpense
                    ? "No hay gastos registrados en este periodo para agrupar por categoría."
                    : "No hay ingresos registrados en este periodo para agrupar por categoría.");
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
                    ? cs.category.substring(0, 1).toUpperCase(Locale.getDefault())
                    : "#";
            tvBadge.setText(catInitial);
            tvBadge.setBackgroundResource(isExpense ? R.drawable.bg_button_expense : R.drawable.bg_button_income);

            tvName.setText(cs.category);
            tvCount.setText(cs.count + (cs.count == 1 ? " movimiento" : " movimientos") + " • Toca para desglosar");

            tvTotal.setText(String.format(Locale.getDefault(), "%s%s%.2f", isExpense ? "-" : "+", defCur.symbol, cs.totalAmount));
            tvTotal.setTextColor(Color.parseColor(isExpense ? "#F5365C" : "#2DCE89"));

            double pct = grandTotal > 0 ? (cs.totalAmount / grandTotal) * 100.0 : 0;
            tvPct.setText(String.format(Locale.getDefault(), "%.1f%% del total", pct));
            pbShare.setProgress((int) Math.round(pct));

            itemView.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    showCategoryDetailDialog(cs.category, monthKey, catCurrentType, cs.totalAmount);
                }
            });

            llCategoriesList.addView(itemView);
        }
    }

    private void showCategoryDetailDialog(String category, String monthKey, String type, double categoryTotal) {
        List<Transaction> items = db.getTransactionsByCategory(category, monthKey, type);
        boolean isExpense = Transaction.TYPE_EXPENSE.equals(type);
        CurrencyItem defCur = db.getDefaultCurrency();
        String sign = isExpense ? "-" : "+";

        StringBuilder sb = new StringBuilder();
        sb.append(String.format(Locale.getDefault(), "Total de la categoría: %s%s%.2f %s\n", sign, defCur.symbol, categoryTotal, defCur.code));
        sb.append("Movimientos incluidos (" + items.size() + "):\n\n");

        for (Transaction t : items) {
            String txCur = (t.currencyCode != null && !t.currencyCode.isEmpty()) ? t.currencyCode : defCur.code;
            String txSym = db.getCurrencySymbol(txCur);
            double orig = t.originalAmount > 0 ? t.originalAmount : t.amount;

            sb.append("• ").append(t.description != null && !t.description.isEmpty() ? t.description : "Sin concepto")
              .append(" — ")
              .append(String.format(Locale.getDefault(), "%s%s%.2f %s", sign, txSym, orig, txCur));
            if (!defCur.code.equalsIgnoreCase(txCur)) {
                sb.append(String.format(Locale.getDefault(), " (≈ %s%s%.2f %s)", sign, defCur.symbol, t.amount, defCur.code));
            }
            sb.append("\n   Fecha: ").append(t.date)
              .append("\n\n");
        }

        new AlertDialog.Builder(this)
                .setTitle("Categoría: " + category)
                .setMessage(sb.toString().trim())
                .setPositiveButton("Cerrar", null)
                .show();
    }

    // -------------------- BACKUP & RESTORE TAB --------------------

    private void refreshBackupView() {
        int txCount = db.getTransactions(null, null, 0).size();
        int fixedCount = db.getAllFixed().size();
        int remCount = db.getAllReminders().size();
        int curCount = db.getAllCurrencies().size();

        tvBackupSummaryStats.setText("Datos actuales listos para respaldar: " +
                txCount + " movimientos, " +
                fixedCount + " fijos, " +
                remCount + " recordatorios y " +
                curCount + " monedas.");
    }

    private void startExportBackupFile() {
        try {
            SimpleDateFormat sdf = new SimpleDateFormat("yyyyMMdd_HHmm", Locale.getDefault());
            String fileName = "respaldo_control_gastos_" + sdf.format(new Date()) + ".json";

            Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("application/json");
            intent.putExtra(Intent.EXTRA_TITLE, fileName);
            startActivityForResult(intent, REQ_EXPORT_BACKUP_FILE);
        } catch (Exception e) {
            // Fallback to share/copy if device lacks document provider
            shareOrCopyBackup();
        }
    }

    private void shareOrCopyBackup() {
        try {
            String json = BackupManager.createBackupJson(this);

            // Copy to clipboard automatically
            ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard != null) {
                ClipData clip = ClipData.newPlainText("Respaldo Control de gastos", json);
                clipboard.setPrimaryClip(clip);
            }

            // Launch share intent so user can send to Google Drive, WhatsApp, email, etc.
            Intent shareIntent = new Intent(Intent.ACTION_SEND);
            shareIntent.setType("text/plain");
            shareIntent.putExtra(Intent.EXTRA_SUBJECT, "Respaldo Control de gastos (.json)");
            shareIntent.putExtra(Intent.EXTRA_TEXT, json);
            startActivity(Intent.createChooser(shareIntent, "Guardar o enviar respaldo"));

            tvBackupStatus.setText("✅ Respaldo copiado al portapapeles y listo para compartir (" + DatabaseHelper.getCurrentDateTime() + ")");
            Toast.makeText(this, "Respaldo copiado al portapapeles", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Error al generar respaldo: " + e.getMessage(), Toast.LENGTH_LONG).show();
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
        input.setHint("Pega aquí el contenido JSON de tu archivo de respaldo...");
        input.setMinLines(5);
        input.setMaxLines(10);

        // Pre-fill from clipboard if available
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null && clipboard.hasPrimaryClip() && clipboard.getPrimaryClip().getItemCount() > 0) {
            CharSequence clipText = clipboard.getPrimaryClip().getItemAt(0).getText();
            if (clipText != null && clipText.toString().trim().startsWith("{")) {
                input.setText(clipText.toString());
            }
        }

        layout.addView(input);

        new AlertDialog.Builder(this)
                .setTitle("Restaurar Respaldo")
                .setView(layout)
                .setPositiveButton("Restaurar", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String content = input.getText().toString();
                        performRestoreFromJson(content);
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void performRestoreFromJson(String jsonContent) {
        try {
            boolean replace = cbReplaceOnRestore.isChecked();
            String resultMsg = BackupManager.restoreFromBackupJson(this, jsonContent, replace);
            refreshAllData();
            refreshBackupView();
            tvBackupStatus.setText("✅ Restauración exitosa: " + resultMsg);
            Toast.makeText(this, "¡Respaldo restaurado! " + resultMsg, Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            tvBackupStatus.setText("❌ Error al restaurar: " + e.getMessage());
            Toast.makeText(this, "Archivo de respaldo inválido: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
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
                String json = BackupManager.createBackupJson(this);
                OutputStream os = getContentResolver().openOutputStream(uri);
                if (os != null) {
                    os.write(json.getBytes("UTF-8"));
                    os.flush();
                    os.close();
                }
                tvBackupStatus.setText("✅ Archivo de respaldo guardado correctamente (" + DatabaseHelper.getCurrentDateTime() + ")");
                Toast.makeText(this, "¡Archivo de respaldo guardado con éxito!", Toast.LENGTH_LONG).show();
            } catch (Exception e) {
                tvBackupStatus.setText("❌ Error al guardar archivo: " + e.getMessage());
                Toast.makeText(this, "Error al guardar el archivo: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        } else if (requestCode == REQ_IMPORT_BACKUP_FILE) {
            try {
                InputStream is = getContentResolver().openInputStream(uri);
                if (is != null) {
                    BufferedReader reader = new BufferedReader(new InputStreamReader(is, "UTF-8"));
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = reader.readLine()) != null) {
                        sb.append(line).append("\n");
                    }
                    reader.close();
                    is.close();
                    performRestoreFromJson(sb.toString());
                }
            } catch (Exception e) {
                tvBackupStatus.setText("❌ Error al leer archivo: " + e.getMessage());
                Toast.makeText(this, "No se pudo leer el archivo seleccionado: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        }
    }

    private void bindTransactionView(View view, final Transaction t) {
        TextView tvIcon = (TextView) view.findViewById(R.id.tvItemIcon);
        TextView tvTitle = (TextView) view.findViewById(R.id.tvItemTitle);
        TextView tvCategory = (TextView) view.findViewById(R.id.tvItemCategory);
        TextView tvDate = (TextView) view.findViewById(R.id.tvItemDate);
        TextView tvAmount = (TextView) view.findViewById(R.id.tvItemAmount);
        TextView tvConverted = (TextView) view.findViewById(R.id.tvItemConverted);
        Button btnDelete = (Button) view.findViewById(R.id.btnDeleteItem);

        boolean isExpense = Transaction.TYPE_EXPENSE.equals(t.type);
        CurrencyItem defCur = db.getDefaultCurrency();
        String txCurCode = (t.currencyCode != null && !t.currencyCode.isEmpty()) ? t.currencyCode : defCur.code;
        String txSymbol = db.getCurrencySymbol(txCurCode);
        double displayAmt = t.originalAmount > 0 ? t.originalAmount : t.amount;
        String sign = isExpense ? "-" : "+";

        tvTitle.setText(t.description != null && !t.description.isEmpty() ? t.description : "Sin concepto");
        tvCategory.setText(t.category != null ? t.category : "General");
        tvDate.setText(t.date != null ? t.date : "");

        tvAmount.setText(String.format(Locale.getDefault(), "%s%s%.2f %s", sign, txSymbol, displayAmt, txCurCode));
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
            if (!defCur.code.equalsIgnoreCase(txCurCode)) {
                tvConverted.setVisibility(View.VISIBLE);
                tvConverted.setText(String.format(Locale.getDefault(), "≈ %s%s%.2f %s", sign, defCur.symbol, t.amount, defCur.code));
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
                        .setMessage("¿Deseas eliminar este registro?")
                        .setPositiveButton("Eliminar", new android.content.DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(android.content.DialogInterface dialog, int which) {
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

    private void refreshRecurringView() {
        // 1. Fixed Transactions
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
            for (final FixedTransaction ft : fixedList) {
                View itemView = inflater.inflate(R.layout.item_fixed, llFixedList, false);
                TextView tvTitle = (TextView) itemView.findViewById(R.id.tvFixedTitle);
                TextView tvSubtext = (TextView) itemView.findViewById(R.id.tvFixedSubtext);
                TextView tvAmount = (TextView) itemView.findViewById(R.id.tvFixedAmount);
                Button btnAdvance = (Button) itemView.findViewById(R.id.btnAdvanceFixed);
                Button btnDelete = (Button) itemView.findViewById(R.id.btnDeleteFixed);

                tvTitle.setText(ft.title);

                String currentMonth = DatabaseHelper.getCurrentMonthYear();
                final String targetPeriod = FixedTransactionsManager.getTargetAdvanceMonth(ft);
                boolean currentMonthPending = targetPeriod.equals(currentMonth);

                String statusText;
                if (currentMonthPending) {
                    statusText = "Día " + ft.dayOfMonth + " de cada mes • Pendiente este mes";
                    btnAdvance.setText("Adelantar");
                } else {
                    statusText = "Día " + ft.dayOfMonth + " • Cubierto hasta " + ft.lastAppliedMonth;
                    btnAdvance.setText("Adelantar sig.");
                }
                tvSubtext.setText(statusText);

                final boolean isExpense = Transaction.TYPE_EXPENSE.equals(ft.type);
                final String ftCurCode = (ft.currencyCode != null && !ft.currencyCode.isEmpty())
                        ? ft.currencyCode : db.getDefaultCurrency().code;
                final String ftSymbol = db.getCurrencySymbol(ftCurCode);

                if (isExpense) {
                    tvAmount.setText(String.format(Locale.getDefault(), "-%s%.2f %s", ftSymbol, ft.amount, ftCurCode));
                    tvAmount.setTextColor(Color.parseColor("#F5365C"));
                    btnAdvance.setBackgroundResource(R.drawable.bg_button_expense);
                } else {
                    tvAmount.setText(String.format(Locale.getDefault(), "+%s%.2f %s", ftSymbol, ft.amount, ftCurCode));
                    tvAmount.setTextColor(Color.parseColor("#2DCE89"));
                    btnAdvance.setBackgroundResource(R.drawable.bg_button_income);
                }

                btnAdvance.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        String tipoStr = isExpense ? "gasto fijo" : "ingreso fijo";
                        new AlertDialog.Builder(MainActivity.this)
                                .setTitle("Adelantar " + (isExpense ? "Gasto Fijo" : "Ingreso Fijo"))
                                .setMessage(String.format(Locale.getDefault(),
                                        "¿Deseas registrar por adelantado el %s \"%s\" por %s%.2f %s correspondiente al periodo %s?",
                                        tipoStr, ft.title, ftSymbol, ft.amount, ftCurCode, targetPeriod))
                                .setPositiveButton("Registrar adelanto", new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface dialog, int which) {
                                        String appliedPeriod = FixedTransactionsManager.applyFixedNowOrAdvance(MainActivity.this, ft);
                                        refreshAllData();
                                        refreshRecurringView();
                                        Toast.makeText(MainActivity.this,
                                                "¡" + (isExpense ? "Gasto" : "Ingreso") + " fijo adelantado y registrado (" + appliedPeriod + ")!",
                                                Toast.LENGTH_LONG).show();
                                    }
                                })
                                .setNegativeButton("Cancelar", null)
                                .show();
                    }
                });

                btnDelete.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        db.deleteFixed(ft.id);
                        refreshRecurringView();
                        Toast.makeText(MainActivity.this, "Fijo eliminado", Toast.LENGTH_SHORT).show();
                    }
                });

                llFixedList.addView(itemView);
            }
        }

        // 2. Reminders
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

                CurrencyItem defCurForRem = db.getDefaultCurrency();
                tvTitle.setText(r.title);
                tvDate.setText("Vence: " + r.dueDate + " a las " + r.dueTime);
                tvAmount.setText(String.format(Locale.getDefault(), "%s%.2f %s", defCurForRem.symbol, r.amount, defCurForRem.code));

                if (r.isPaid == 1) {
                    btnPaid.setText("Pagado ✓");
                    btnPaid.setEnabled(false);
                    btnPaid.setBackgroundColor(Color.parseColor("#E9ECEF"));
                    btnPaid.setTextColor(Color.parseColor("#8898AA"));
                } else {
                    btnPaid.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            // Mark as paid and convert to expense
                            db.markReminderPaid(r.id);
                            ReminderManager.cancelReminder(MainActivity.this, r.id);

                            CurrencyItem defCur = db.getDefaultCurrency();
                            Transaction t = new Transaction(
                                    Transaction.TYPE_EXPENSE,
                                    r.amount,
                                    "Recordatorios",
                                    r.title + " (Pagado)",
                                    DatabaseHelper.getCurrentDateTime(),
                                    DatabaseHelper.getCurrentMonthYear(),
                                    0,
                                    "REMINDER",
                                    defCur.code,
                                    r.amount,
                                    1.0
                            );
                            db.insertTransaction(t);
                            BudgetManager.checkBudgetAndNotify(MainActivity.this, r.amount);

                            refreshAllData();
                            refreshRecurringView();
                            Toast.makeText(MainActivity.this, "¡Marcado como pagado y descontado como gasto!", Toast.LENGTH_SHORT).show();
                        }
                    });
                }

                btnDelete.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        ReminderManager.cancelReminder(MainActivity.this, r.id);
                        db.deleteReminder(r.id);
                        refreshRecurringView();
                        Toast.makeText(MainActivity.this, "Recordatorio eliminado", Toast.LENGTH_SHORT).show();
                    }
                });

                llRemindersList.addView(itemView);
            }
        }

        // 3. Refresh Daily Check-in summary status on Recurring tab
        refreshDailyCheckinUI();
    }

    private void updateWalletPermissionBadge() {
        boolean hasAccess = isNotificationServiceEnabled();
        if (hasAccess) {
            tvWalletStatusBadge.setText("Servicio Activo ✓");
            tvWalletStatusBadge.setBackgroundColor(Color.parseColor("#2DCE89"));
            btnEnableWalletPermission.setText("Permiso Activo");
            btnEnableWalletPermission.setEnabled(false);
        } else {
            tvWalletStatusBadge.setText("Requiere Permiso");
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
                if (cn != null) {
                    if (TextUtils.equals(pkgName, cn.getPackageName())) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private void openNotificationSettings() {
        try {
            Intent intent = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
            startActivity(intent);
            Toast.makeText(this, "Busca 'Control de gastos' y activa el permiso de acceso.", Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "Abre Ajustes > Aplicaciones > Acceso especial > Acceso a notificaciones.", Toast.LENGTH_LONG).show();
        }
    }

    // -------------------- DIALOGS --------------------

    private void showAddTransactionDialog(final String defaultType) {
        showAddTransactionDialog(defaultType, null, null, null, null, 0, null, "MANUAL", false);
    }

    private void showAddTransactionDialog(
            final String defaultType,
            final String customTitle,
            final String customSubtitle,
            final String prefillDesc,
            final String prefillCategory,
            final double prefillAmount,
            final String prefillCurrencyCode,
            final String sourceTag,
            final boolean isDailyBatchStep) {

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

        if (customTitle != null && !customTitle.isEmpty()) {
            tvDialogTitle.setText(customTitle);
        }
        if (customSubtitle != null && !customSubtitle.isEmpty()) {
            tvDialogSubtitle.setText(customSubtitle);
            tvDialogSubtitle.setVisibility(View.VISIBLE);
        }
        if (Transaction.TYPE_INCOME.equals(defaultType)) {
            rbIncome.setChecked(true);
        } else {
            rbExpense.setChecked(true);
        }
        if (prefillDesc != null && !prefillDesc.isEmpty()) {
            etDescription.setText(prefillDesc);
        }
        if (prefillCategory != null && !prefillCategory.isEmpty()) {
            etCategory.setText(prefillCategory);
        }
        if (prefillAmount > 0) {
            etAmount.setText(String.format(Locale.US, "%.2f", prefillAmount));
        }

        final List<CurrencyItem> currencyList = new ArrayList<>();
        final ArrayAdapter<CurrencyItem> currencyAdapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_item, currencyList);
        currencyAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spCurrency.setAdapter(currencyAdapter);

        final Runnable updateConversionPreview = new Runnable() {
            @Override
            public void run() {
                if (currencyList.isEmpty()) return;
                int pos = spCurrency.getSelectedItemPosition();
                if (pos < 0 || pos >= currencyList.size()) pos = 0;
                CurrencyItem sel = currencyList.get(pos);
                CurrencyItem defCur = db.getDefaultCurrency();
                tvAmountLabel.setText("MONTO (" + sel.code + " " + sel.symbol + ")");

                String amtStr = etAmount.getText().toString().trim();
                if (!defCur.code.equalsIgnoreCase(sel.code)) {
                    double val = 0;
                    try {
                        if (!amtStr.isEmpty()) val = Double.parseDouble(amtStr);
                    } catch (Exception ignored) {}
                    if (val > 0) {
                        double converted = val * sel.exchangeRate;
                        tvConversionHint.setText(String.format(Locale.getDefault(),
                                "≈ %s%.2f %s (1 %s = %.2f %s)",
                                defCur.symbol, converted, defCur.code, sel.code, sel.exchangeRate, defCur.code));
                    } else {
                        tvConversionHint.setText(String.format(Locale.getDefault(),
                                "Tipo de cambio: 1 %s = %.2f %s", sel.code, sel.exchangeRate, defCur.code));
                    }
                    tvConversionHint.setVisibility(View.VISIBLE);
                } else {
                    tvConversionHint.setVisibility(View.GONE);
                }
            }
        };

        final Runnable reloadCurrencySpinner = new Runnable() {
            @Override
            public void run() {
                currencyList.clear();
                currencyList.addAll(db.getAllCurrencies());
                currencyAdapter.notifyDataSetChanged();
                int targetIndex = 0;
                String wantedCode = (prefillCurrencyCode != null && !prefillCurrencyCode.isEmpty())
                        ? prefillCurrencyCode : db.getDefaultCurrency().code;
                for (int i = 0; i < currencyList.size(); i++) {
                    if (currencyList.get(i).code.equalsIgnoreCase(wantedCode)) {
                        targetIndex = i;
                        break;
                    }
                }
                if (!currencyList.isEmpty()) {
                    spCurrency.setSelection(targetIndex);
                }
                updateConversionPreview.run();
            }
        };
        reloadCurrencySpinner.run();

        spCurrency.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                updateConversionPreview.run();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });

        etAmount.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                updateConversionPreview.run();
            }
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
                String amountStr = etAmount.getText().toString().trim();
                if (amountStr.isEmpty()) {
                    etAmount.setError("Ingresa un monto");
                    return;
                }

                double originalAmount;
                try {
                    originalAmount = Double.parseDouble(amountStr);
                } catch (Exception e) {
                    etAmount.setError("Monto inválido");
                    return;
                }
                if (originalAmount <= 0) {
                    etAmount.setError("El monto debe ser mayor a 0");
                    return;
                }

                CurrencyItem selCur = db.getDefaultCurrency();
                int selPos = spCurrency.getSelectedItemPosition();
                if (selPos >= 0 && selPos < currencyList.size()) {
                    selCur = currencyList.get(selPos);
                }
                double rate = selCur.exchangeRate > 0 ? selCur.exchangeRate : 1.0;
                double convertedAmount = originalAmount * rate;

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

                Transaction t = new Transaction(
                        type,
                        convertedAmount,
                        cat,
                        desc,
                        currentDateTime,
                        currentMonth,
                        isFixed ? 1 : 0,
                        sourceTag != null ? sourceTag : "MANUAL",
                        selCur.code,
                        originalAmount,
                        rate
                );

                db.insertTransaction(t);

                if (isFixed) {
                    FixedTransaction ft = new FixedTransaction(desc, type, originalAmount, cat, 1, selCur.code);
                    ft.lastAppliedMonth = currentMonth;
                    db.insertFixed(ft);
                }

                if (Transaction.TYPE_EXPENSE.equals(type)) {
                    BudgetManager.checkBudgetAndNotify(MainActivity.this, convertedAmount);
                }

                refreshAllData();
                dialog.dismiss();
                Toast.makeText(MainActivity.this,
                        String.format(Locale.getDefault(), "¡Guardado: %s%.2f %s!", selCur.symbol, originalAmount, selCur.code),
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

        String currentLimit = db.getSetting("monthly_expense_limit", "0");
        if (!"0".equals(currentLimit)) {
            etLimit.setText(currentLimit);
        }

        btnCancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });

        btnSave.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String limitStr = etLimit.getText().toString().trim();
                double limit = 0;
                if (!limitStr.isEmpty()) {
                    try {
                        limit = Double.parseDouble(limitStr);
                    } catch (Exception ignored) {}
                }

                db.setSetting("monthly_expense_limit", String.valueOf(limit));
                BudgetManager.checkBudgetAndNotify(MainActivity.this, 0);
                refreshAllData();
                dialog.dismiss();
                Toast.makeText(MainActivity.this, "Límite establecido en $" + limit, Toast.LENGTH_SHORT).show();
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
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });

        btnTrigger.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String merchant = etMerchant.getText().toString().trim();
                String amountStr = etAmount.getText().toString().trim();
                if (merchant.isEmpty()) merchant = "OXXO";
                if (amountStr.isEmpty()) amountStr = "150.00";

                // Simulated Google Wallet notification text
                String fullNotification = "Google Wallet: Pagaste $" + amountStr + " en " + merchant + " con tu tarjeta terminada en 4242";

                boolean processed = WalletNotificationService.processWalletNotification(
                        MainActivity.this,
                        "Google Wallet",
                        fullNotification,
                        fullNotification
                );

                if (processed) {
                    refreshAllData();
                    dialog.dismiss();
                    Toast.makeText(MainActivity.this, "¡Gasto simulado de Google Wallet detectado y descontado!", Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(MainActivity.this, "Error en la simulación", Toast.LENGTH_SHORT).show();
                }
            }
        });

        dialog.show();
    }

    private void showAddFixedDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_add_fixed, null);
        builder.setView(dialogView);
        final AlertDialog dialog = builder.create();

        final RadioButton rbFixedExpense = (RadioButton) dialogView.findViewById(R.id.rbFixedExpense);
        final EditText etTitle = (EditText) dialogView.findViewById(R.id.etFixedTitle);
        final Spinner spFixedCurrency = (Spinner) dialogView.findViewById(R.id.spFixedCurrency);
        final EditText etAmount = (EditText) dialogView.findViewById(R.id.etFixedAmount);
        final EditText etDay = (EditText) dialogView.findViewById(R.id.etFixedDay);
        Button btnCancel = (Button) dialogView.findViewById(R.id.btnCancelFixed);
        Button btnSave = (Button) dialogView.findViewById(R.id.btnSaveFixed);

        final List<CurrencyItem> currencyList = db.getAllCurrencies();
        ArrayAdapter<CurrencyItem> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, currencyList);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spFixedCurrency.setAdapter(adapter);
        CurrencyItem defCur = db.getDefaultCurrency();
        for (int i = 0; i < currencyList.size(); i++) {
            if (currencyList.get(i).code.equalsIgnoreCase(defCur.code)) {
                spFixedCurrency.setSelection(i);
                break;
            }
        }

        btnCancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });

        btnSave.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String title = etTitle.getText().toString().trim();
                String amountStr = etAmount.getText().toString().trim();
                String dayStr = etDay.getText().toString().trim();

                if (title.isEmpty()) {
                    etTitle.setError("Ingresa un nombre");
                    return;
                }
                if (amountStr.isEmpty()) {
                    etAmount.setError("Ingresa un monto");
                    return;
                }

                double amount;
                try {
                    amount = Double.parseDouble(amountStr);
                } catch (Exception e) {
                    etAmount.setError("Monto inválido");
                    return;
                }

                int day = 1;
                try {
                    day = Integer.parseInt(dayStr);
                    if (day < 1) day = 1;
                    if (day > 31) day = 31;
                } catch (Exception ignored) {}

                String type = rbFixedExpense.isChecked() ? Transaction.TYPE_EXPENSE : Transaction.TYPE_INCOME;
                String curCode = db.getDefaultCurrency().code;
                int selPos = spFixedCurrency.getSelectedItemPosition();
                if (selPos >= 0 && selPos < currencyList.size()) {
                    curCode = currencyList.get(selPos).code;
                }

                FixedTransaction ft = new FixedTransaction(title, type, amount, "Fijo Mensual", day, curCode);
                db.insertFixed(ft);

                // Run check to apply if current month day has been reached
                FixedTransactionsManager.processMonthlyFixed(MainActivity.this);

                refreshAllData();
                refreshRecurringView();
                dialog.dismiss();
                Toast.makeText(MainActivity.this, "¡Fijo mensual configurado!", Toast.LENGTH_SHORT).show();
            }
        });

        dialog.show();
    }

    private void showAddReminderDialog() {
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

        // Pre-fill tomorrow's date
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault());
        Calendar cal = Calendar.getInstance();
        cal.add(Calendar.DAY_OF_YEAR, 1);
        etDate.setText(sdf.format(cal.getTime()));

        btnCancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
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
                if (dateStr.isEmpty()) {
                    etDate.setError("Ingresa una fecha");
                    return;
                }

                double amount = 0;
                if (!amountStr.isEmpty()) {
                    try {
                        amount = Double.parseDouble(amountStr);
                    } catch (Exception ignored) {}
                }

                if (timeStr.isEmpty()) timeStr = "09:00";

                ReminderItem item = new ReminderItem(title, amount, dateStr, timeStr, cbMonthly.isChecked() ? 1 : 0);
                long id = db.insertReminder(item);
                item.id = id;

                ReminderManager.scheduleReminder(MainActivity.this, item);

                refreshRecurringView();
                dialog.dismiss();
                Toast.makeText(MainActivity.this, "¡Recordatorio y alarma programados!", Toast.LENGTH_SHORT).show();
            }
        });

        dialog.show();
    }

    // -------------------- SETTINGS, CURRENCIES, DAILY CHECK-IN & UBER/TRANSPORT --------------------

    private void refreshSettingsView() {
        suppressSettingsCheckboxCallbacks = true;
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

        String timeStr = String.format(Locale.getDefault(), "%02d:%02d", hour, minute);

        suppressSettingsCheckboxCallbacks = true;
        if (cbDailyCheckinEnabled != null) {
            cbDailyCheckinEnabled.setChecked(enabled);
        }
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

                String formatted = String.format(Locale.getDefault(), "%02d:%02d", hourOfDay, minuteOfHour);
                Toast.makeText(MainActivity.this,
                        "⏰ Pregunta diaria programada todos los días a las " + formatted,
                        Toast.LENGTH_LONG).show();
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
        double todayIncAmt = db.getTodayTotalByType(Transaction.TYPE_INCOME);
        double todayExpAmt = db.getTodayTotalByType(Transaction.TYPE_EXPENSE);

        tvSummary.setText(String.format(Locale.getDefault(),
                "Hoy llevas:\n• %d ingresos (%s)\n• %d egresos (%s)",
                todayInc, db.formatBaseMoney(todayIncAmt),
                todayExp, db.formatBaseMoney(todayExpAmt)));

        btnStartBatch.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int expN = 0;
                int incN = 0;
                try {
                    String s = etExpCount.getText().toString().trim();
                    if (!s.isEmpty()) expN = Integer.parseInt(s);
                } catch (Exception ignored) {}
                try {
                    String s = etIncCount.getText().toString().trim();
                    if (!s.isEmpty()) incN = Integer.parseInt(s);
                } catch (Exception ignored) {}

                if (expN < 0) expN = 0;
                if (incN < 0) incN = 0;
                if (expN > 20) expN = 20;
                if (incN > 20) incN = 20;

                if (expN == 0 && incN == 0) {
                    dialog.dismiss();
                    Toast.makeText(MainActivity.this, "¡Perfecto! Día al corriente.", Toast.LENGTH_SHORT).show();
                    return;
                }

                pendingDailyBatchTypes.clear();
                for (int i = 0; i < expN; i++) {
                    pendingDailyBatchTypes.add(Transaction.TYPE_EXPENSE);
                }
                for (int i = 0; i < incN; i++) {
                    pendingDailyBatchTypes.add(Transaction.TYPE_INCOME);
                }
                dailyBatchTotal = pendingDailyBatchTypes.size();
                dialog.dismiss();
                openNextDailyBatchItem();
            }
        });

        btnQuickExp.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
                showAddTransactionDialog(Transaction.TYPE_EXPENSE, "▼ Registrar Egreso del Día", null, null, "General", 0, null, "DAILY_CHECKIN", false);
            }
        });

        btnQuickInc.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
                showAddTransactionDialog(Transaction.TYPE_INCOME, "▲ Registrar Ingreso del Día", null, null, "General", 0, null, "DAILY_CHECKIN", false);
            }
        });

        btnClose.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });

        dialog.show();
    }

    private void openNextDailyBatchItem() {
        if (pendingDailyBatchTypes.isEmpty()) return;
        String nextType = pendingDailyBatchTypes.remove(0);
        int currentStep = dailyBatchTotal - pendingDailyBatchTypes.size();
        boolean isExpense = Transaction.TYPE_EXPENSE.equals(nextType);

        String title = (isExpense ? "▼ Egreso del Día" : "▲ Ingreso del Día")
                + " (" + currentStep + " de " + dailyBatchTotal + ")";
        String subtitle = "Registro diario: paso " + currentStep + " de " + dailyBatchTotal
                + ". Elige la moneda e ingresa el monto.";

        showAddTransactionDialog(
                nextType,
                title,
                subtitle,
                null,
                "General",
                0,
                null,
                "DAILY_CHECKIN",
                true
        );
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
            tvTitle.setText(cur.name + " (" + cur.symbol + ")");

            if (cur.isDefault == 1) {
                tvRate.setText("★ Moneda principal (1.00)");
                btnDelete.setVisibility(View.INVISIBLE);
            } else {
                tvRate.setText(String.format(Locale.getDefault(),
                        "1 %s = %.2f %s", cur.code, cur.exchangeRate, defCur.code));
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
                        Toast.makeText(MainActivity.this, "No se puede eliminar la moneda principal", Toast.LENGTH_SHORT).show();
                    }
                }
            });

            llCurrenciesList.addView(itemView);
        }
    }

    private interface CurrencySavedListener {
        void onCurrencySaved(String savedCode);
    }

    private void showAddEditCurrencyDialog(final CurrencyItem existing, final CurrencySavedListener onSavedCallback) {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_add_currency, null);
        builder.setView(dialogView);
        final AlertDialog dialog = builder.create();

        TextView tvTitle = (TextView) dialogView.findViewById(R.id.tvCurrencyDialogTitle);
        final EditText etCode = (EditText) dialogView.findViewById(R.id.etCurrencyCode);
        final EditText etSymbol = (EditText) dialogView.findViewById(R.id.etCurrencySymbol);
        final EditText etName = (EditText) dialogView.findViewById(R.id.etCurrencyName);
        TextView tvRateLabel = (TextView) dialogView.findViewById(R.id.tvCurrencyRateLabel);
        final EditText etRate = (EditText) dialogView.findViewById(R.id.etCurrencyRate);
        final CheckBox cbDefault = (CheckBox) dialogView.findViewById(R.id.cbCurrencyDefault);
        Button btnCancel = (Button) dialogView.findViewById(R.id.btnCancelCurrency);
        Button btnSave = (Button) dialogView.findViewById(R.id.btnSaveCurrency);

        CurrencyItem defCur = db.getDefaultCurrency();
        tvRateLabel.setText("TIPO DE CAMBIO (1 unidad = ¿cuánto en " + defCur.code + "?)");

        if (existing != null) {
            tvTitle.setText("💱 Editar Moneda: " + existing.code);
            etCode.setText(existing.code);
            etCode.setEnabled(false);
            etSymbol.setText(existing.symbol);
            etName.setText(existing.name);
            etRate.setText(String.valueOf(existing.exchangeRate));
            cbDefault.setChecked(existing.isDefault == 1);
        }

        btnCancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });

        btnSave.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String code = etCode.getText().toString().trim().toUpperCase(Locale.getDefault());
                String symbol = etSymbol.getText().toString().trim();
                String name = etName.getText().toString().trim();
                String rateStr = etRate.getText().toString().trim();

                if (code.isEmpty()) {
                    etCode.setError("Ingresa el código (ej. USD)");
                    return;
                }
                if (symbol.isEmpty()) symbol = "$";
                if (name.isEmpty()) name = code;

                double rate = 1.0;
                if (!rateStr.isEmpty()) {
                    try {
                        rate = Double.parseDouble(rateStr);
                    } catch (Exception e) {
                        etRate.setError("Valor inválido");
                        return;
                    }
                }
                if (rate <= 0) {
                    etRate.setError("Debe ser mayor a 0");
                    return;
                }

                boolean makeDefault = cbDefault.isChecked();
                CurrencyItem item = new CurrencyItem(code, symbol, name, makeDefault ? 1.0 : rate, makeDefault ? 1 : 0);
                db.insertOrUpdateCurrency(item);

                refreshCurrenciesList();
                refreshAllData();
                if (onSavedCallback != null) {
                    onSavedCallback.onCurrencySaved(code);
                }
                dialog.dismiss();
                Toast.makeText(MainActivity.this, "Moneda " + code + " guardada", Toast.LENGTH_SHORT).show();
            }
        });

        dialog.show();
    }

    private void showSimulateTransportDialog() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(40, 24, 40, 12);

        TextView tvInfo = new TextView(this);
        tvInfo.setText("Simula una notificación de transporte, delivery o compras (PedidosYa, Uber, Rappi, Mercado Libre, Amazon...) para probar la alerta:");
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
        etAmountOpt.setHint("Monto opcional en la notificación (deja vacío para preguntar)");
        etAmountOpt.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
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
                        if (idx == 1) {
                            app = "Uber";
                            kind = WalletNotificationService.KIND_TRANSPORT;
                        } else if (idx == 2) {
                            app = "Rappi";
                            kind = WalletNotificationService.KIND_DELIVERY;
                        } else if (idx == 3) {
                            app = "Mercado Libre";
                            kind = WalletNotificationService.KIND_SHOPPING;
                        } else if (idx == 4) {
                            app = "Amazon";
                            kind = WalletNotificationService.KIND_SHOPPING;
                        } else if (idx == 5) {
                            app = "SHEIN";
                            kind = WalletNotificationService.KIND_SHOPPING;
                        }

                        String amt = etAmountOpt.getText().toString().trim();
                        String msg;
                        if (WalletNotificationService.KIND_TRANSPORT.equals(kind)) {
                            msg = amt.isEmpty()
                                    ? app + ": ¡Gracias por viajar con nosotros! Llegaste a tu destino."
                                    : app + ": Tu viaje ha finalizado. Total: $" + amt;
                        } else if (WalletNotificationService.KIND_DELIVERY.equals(kind)) {
                            msg = amt.isEmpty()
                                    ? app + ": ¡Pedido confirmado! El restaurante está preparando tu pedido."
                                    : app + ": Pedido confirmado. Total pagado: $" + amt;
                        } else {
                            msg = amt.isEmpty()
                                    ? app + ": ¡Compra aprobada! Estamos preparando tu envío."
                                    : app + ": Compra confirmada por $" + amt;
                        }

                        WalletNotificationService.processAppExpensePrompt(
                                MainActivity.this,
                                app,
                                kind,
                                app,
                                msg,
                                msg,
                                true
                        );
                        Toast.makeText(MainActivity.this,
                                "🔔 ¡Notificación de " + app + " enviada! Tócala en la barra para registrar el gasto.",
                                Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }
}
