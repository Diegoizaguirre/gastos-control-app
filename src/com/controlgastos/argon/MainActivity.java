package com.controlgastos.argon;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {

    private static final int REQ_EXPORT_BACKUP_FILE = 5001;
    private static final int REQ_IMPORT_BACKUP_FILE = 5002;

    private DatabaseHelper db;

    // Navigation Tabs
    private Button tabDashboard, tabHistory, tabCategories, tabRecurring, tabBackup, tabSettings;
    private View viewTabDashboard, viewTabHistory, viewTabCategories, viewTabRecurring, viewTabBackup, viewTabSettings;

    // Dashboard Views
    private TextView tvTotalBalance, tvMonthIncome, tvMonthExpense;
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
    private Button btnAddFixed, btnAddReminder;
    private LinearLayout llFixedList, llRemindersList;

    // Backup & Restore Views
    private TextView tvBackupSummaryStats, tvBackupStatus;
    private Button btnExportBackupFile, btnShareBackupFile, btnImportBackupFile, btnRestoreFromText;
    private CheckBox cbReplaceOnRestore;

    // Settings Views
    private Button btnSettingsOpenAccess, btnSettingsSimulateTest, btnSettingsSetLimit;

    // Broadcast receiver for live wallet transactions
    private final BroadcastReceiver updateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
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

        // Process any recurring fixed transactions for this month automatically
        int applied = FixedTransactionsManager.processMonthlyFixed(this);
        if (applied > 0) {
            Toast.makeText(this, "Se aplicaron " + applied + " movimientos fijos de este mes.", Toast.LENGTH_SHORT).show();
        }

        // Reschedule reminders
        ReminderManager.rescheduleAll(this);

        // Register update receiver
        IntentFilter filter = new IntentFilter(WalletNotificationService.ACTION_TRANSACTION_ADDED);
        registerReceiver(updateReceiver, filter);

        refreshAllData();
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
        try {
            unregisterReceiver(updateReceiver);
        } catch (Exception ignored) {}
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
        btnSettingsSetLimit = (Button) findViewById(R.id.btnSettingsSetLimit);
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

        // 1. Balance
        double totalBalance = db.getTotalBalance();
        tvTotalBalance.setText(String.format(Locale.getDefault(), "$%.2f", totalBalance));
        if (totalBalance < 0) {
            tvTotalBalance.setTextColor(Color.parseColor("#F5365C"));
        } else {
            tvTotalBalance.setTextColor(Color.parseColor("#5E72E4"));
        }

        // 2. Month Income & Expense
        double mIncome = db.getMonthIncome(currentMonth);
        double mExpense = db.getMonthExpense(currentMonth);
        tvMonthIncome.setText(String.format(Locale.getDefault(), "$%.2f", mIncome));
        tvMonthExpense.setText(String.format(Locale.getDefault(), "$%.2f", mExpense));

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
                tvBudgetStatus.setText(String.format(Locale.getDefault(), "⚠️ ¡Límite alcanzado! Gastado: $%.2f / $%.2f (100%%)", mExpense, limit));
                tvBudgetStatus.setTextColor(Color.parseColor("#F5365C"));
            } else {
                tvBudgetStatus.setText(String.format(Locale.getDefault(), "Gastado: $%.2f de $%.2f (%d%% consumido)", mExpense, limit, progress));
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
        if (viewTabCategories.getVisibility() == View.VISIBLE) {
            refreshCategoriesView();
        }
        if (viewTabBackup.getVisibility() == View.VISIBLE) {
            refreshBackupView();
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

        tvHistoryMonthIncome.setText(String.format(Locale.getDefault(), "$%.2f", mIncome));
        tvHistoryMonthExpense.setText(String.format(Locale.getDefault(), "$%.2f", mExpense));
        tvHistoryMonthNet.setText(String.format(Locale.getDefault(), "$%.2f", mNet));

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

        tvCatBannerLabel.setText(isExpense ? "TOTAL DE GASTOS POR CATEGORÍA" : "TOTAL DE INGRESOS POR CATEGORÍA");
        tvCatBannerSub.setText(summaries.size() + " categorías • " + totalItems + " movimientos agrupados");
        tvCatGrandTotal.setText(String.format(Locale.getDefault(), "%s$%.2f", isExpense ? "-" : "+", grandTotal));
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

            tvTotal.setText(String.format(Locale.getDefault(), "%s$%.2f", isExpense ? "-" : "+", cs.totalAmount));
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

        StringBuilder sb = new StringBuilder();
        sb.append(String.format(Locale.getDefault(), "Total de la categoría: %s$%.2f\n", isExpense ? "-" : "+", categoryTotal));
        sb.append("Movimientos incluidos (" + items.size() + "):\n\n");

        for (Transaction t : items) {
            sb.append("• ").append(t.description != null && !t.description.isEmpty() ? t.description : "Sin concepto")
              .append(" — ")
              .append(String.format(Locale.getDefault(), "%s$%.2f", isExpense ? "-" : "+", t.amount))
              .append("\n   Fecha: ").append(t.date)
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

        tvBackupSummaryStats.setText("Datos actuales listos para respaldar: " +
                txCount + " movimientos, " +
                fixedCount + " fijos, " +
                remCount + " recordatorios.");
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
        Button btnDelete = (Button) view.findViewById(R.id.btnDeleteItem);

        boolean isExpense = Transaction.TYPE_EXPENSE.equals(t.type);

        tvTitle.setText(t.description != null && !t.description.isEmpty() ? t.description : "Sin concepto");
        tvCategory.setText(t.category != null ? t.category : "General");
        tvDate.setText(t.date != null ? t.date : "");

        if (isExpense) {
            tvIcon.setText("▼");
            tvIcon.setBackgroundResource(R.drawable.bg_button_expense);
            tvAmount.setText(String.format(Locale.getDefault(), "-$%.2f", t.amount));
            tvAmount.setTextColor(Color.parseColor("#F5365C"));
        } else {
            tvIcon.setText("▲");
            tvIcon.setBackgroundResource(R.drawable.bg_button_income);
            tvAmount.setText(String.format(Locale.getDefault(), "+$%.2f", t.amount));
            tvAmount.setTextColor(Color.parseColor("#2DCE89"));
        }

        if ("GOOGLE_WALLET".equals(t.source)) {
            tvIcon.setText("💳");
            tvIcon.setBackgroundResource(R.drawable.bg_button_primary);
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
                if (isExpense) {
                    tvAmount.setText(String.format(Locale.getDefault(), "-$%.2f", ft.amount));
                    tvAmount.setTextColor(Color.parseColor("#F5365C"));
                    btnAdvance.setBackgroundResource(R.drawable.bg_button_expense);
                } else {
                    tvAmount.setText(String.format(Locale.getDefault(), "+$%.2f", ft.amount));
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
                                        "¿Deseas registrar por adelantado el %s \"%s\" por $%.2f correspondiente al periodo %s?",
                                        tipoStr, ft.title, ft.amount, targetPeriod))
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

                tvTitle.setText(r.title);
                tvDate.setText("Vence: " + r.dueDate + " a las " + r.dueTime);
                tvAmount.setText(String.format(Locale.getDefault(), "$%.2f", r.amount));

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

                            Transaction t = new Transaction(
                                    Transaction.TYPE_EXPENSE,
                                    r.amount,
                                    "Recordatorios",
                                    r.title + " (Pagado)",
                                    DatabaseHelper.getCurrentDateTime(),
                                    DatabaseHelper.getCurrentMonthYear(),
                                    0,
                                    "REMINDER"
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
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_add_transaction, null);
        builder.setView(dialogView);
        final AlertDialog dialog = builder.create();

        final RadioButton rbExpense = (RadioButton) dialogView.findViewById(R.id.rbExpense);
        final RadioButton rbIncome = (RadioButton) dialogView.findViewById(R.id.rbIncome);
        final EditText etAmount = (EditText) dialogView.findViewById(R.id.etAmount);
        final EditText etDescription = (EditText) dialogView.findViewById(R.id.etDescription);
        final EditText etCategory = (EditText) dialogView.findViewById(R.id.etCategory);
        final CheckBox cbIsFixed = (CheckBox) dialogView.findViewById(R.id.cbIsFixed);
        Button btnCancel = (Button) dialogView.findViewById(R.id.btnCancelTransaction);
        Button btnSave = (Button) dialogView.findViewById(R.id.btnSaveTransaction);

        if (Transaction.TYPE_INCOME.equals(defaultType)) {
            rbIncome.setChecked(true);
        } else {
            rbExpense.setChecked(true);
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
                String amountStr = etAmount.getText().toString().trim();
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
                        amount,
                        cat,
                        desc,
                        currentDateTime,
                        currentMonth,
                        isFixed ? 1 : 0,
                        "MANUAL"
                );

                db.insertTransaction(t);

                if (isFixed) {
                    FixedTransaction ft = new FixedTransaction(desc, type, amount, cat, 1);
                    ft.lastAppliedMonth = currentMonth;
                    db.insertFixed(ft);
                }

                if (Transaction.TYPE_EXPENSE.equals(type)) {
                    BudgetManager.checkBudgetAndNotify(MainActivity.this, amount);
                }

                refreshAllData();
                dialog.dismiss();
                Toast.makeText(MainActivity.this, "¡Movimiento guardado con éxito!", Toast.LENGTH_SHORT).show();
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
        final EditText etAmount = (EditText) dialogView.findViewById(R.id.etFixedAmount);
        final EditText etDay = (EditText) dialogView.findViewById(R.id.etFixedDay);
        Button btnCancel = (Button) dialogView.findViewById(R.id.btnCancelFixed);
        Button btnSave = (Button) dialogView.findViewById(R.id.btnSaveFixed);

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
                } catch (Exception ignored) {}

                String type = rbFixedExpense.isChecked() ? Transaction.TYPE_EXPENSE : Transaction.TYPE_INCOME;

                FixedTransaction ft = new FixedTransaction(title, type, amount, "Fijo Mensual", day);
                db.insertFixed(ft);

                // Run check to apply if current month hasn't had it yet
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
}
