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
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.method.DigitsKeyListener;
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

import com.controlgastos.argon.backup.BackupCoordinator;
import com.controlgastos.argon.backup.CloudSafBackupPolicy;
import com.controlgastos.argon.data.FinanceRepository;
import com.controlgastos.argon.data.SqliteFinanceRepository;
import com.controlgastos.argon.domain.DashboardSnapshot;
import com.controlgastos.argon.domain.LocalIntelligenceEngine;
import com.controlgastos.argon.domain.TransactionsPageSnapshot;
import com.controlgastos.argon.presentation.AsyncTaskDispatcher;
import com.controlgastos.argon.presentation.DashboardController;
import com.controlgastos.argon.presentation.DomainInvalidationBus;
import com.controlgastos.argon.presentation.TransactionsController;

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
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;

public class MainActivity extends Activity {

    private static final int REQ_EXPORT_BACKUP_FILE = 5001;
    private static final int REQ_IMPORT_BACKUP_FILE = 5002;
    private static final int REQ_EXPORT_CSV_FILE = 5003;
    private static final int REQ_EXPORT_CLOUD_SAF_BACKUP = 5004;
    private static final int REQ_IMPORT_CSV_FILE = 5005;
    private static final int REQ_POST_NOTIFICATIONS = 7001;

    private final AppLockManager appLockManager = new AppLockManager();

    private DatabaseHelper db;
    private FinanceRepository repository;
    private AsyncTaskDispatcher taskDispatcher;
    private DomainInvalidationBus invalidationBus;
    private DashboardController dashboardController;
    private TransactionsController transactionsController;
    private BackupCoordinator backupCoordinator;
    private FinancialPet financialPet;

    private int activeTabIndex = 0;
    private int previousTabIndex = 0;
    private int historyPageLimit = TransactionsPageSnapshot.DEFAULT_PAGE_SIZE;
    private Runnable historySearchDebounceRunnable = null;

    // Navigation & Theme Views (Phase 3 + DESIGN_v2.md + Phase 7 5-destination navigation)
    private LinearLayout rootMainLayout, llBottomNavBar, llPetTabContent;
    private Button tabDashboard, tabAccounts, tabHistory, tabCategories, tabRecurring, tabBackup, tabSettings, tabPet, btnHeaderPetBadge;
    private Button btnProfileOpenAccounts, btnProfileOpenBackup;
    private View viewTabDashboard, viewTabAccounts, viewTabHistory, viewTabCategories, viewTabRecurring, viewTabBackup, viewTabSettings, viewTabPet;

    // Dashboard Views
    private TextView tvBalanceLabel, tvTotalBalance, tvLiquidVsDebtSummary, tvOtherBaseBalancesBanner, tvMonthIncome, tvMonthExpense;
    private TextView tvMonthSavingsRate, tvBudgetDailyAvailable, tvDashboardUpcomingPayments;
    private ProgressBar pbBudgetProgress;
    private TextView tvBudgetStatus, tvWalletStatusBadge, tvEmptyRecent;
    private LinearLayout llReviewTrayCard, llReviewTrayList, llRecentTransactions;
    private Button btnConfigLimit, btnEnableWalletPermission, btnSimulateWallet, btnQuickExpense, btnQuickIncome, btnQuickTransfer;

    // Accounts & Credit Cards Views
    private TextView tvAccountsNetWorth, tvAccountsLiquidTotal, tvAccountsCardDebtTotal;
    private Button btnAddAccount, btnNewTransfer;
    private CheckBox cbShowArchivedAccounts;
    private LinearLayout llAccountsList;

    // History Views
    private TextView tvSelectedMonth, tvHistoryMonthIncome, tvHistoryMonthExpense, tvHistoryMonthNet;
    private Button btnPrevMonth, btnNextMonth, btnFilterAll, btnFilterExpense, btnFilterIncome, btnFilterTransfers, btnFilterWallet;
    private EditText etHistorySearch;
    private Spinner spHistorySort, spHistoryAccount, spHistoryCurrency;
    private LinearLayout llUndoDeleteBanner;
    private TextView tvUndoDeleteText;
    private Button btnUndoDelete;
    private Transaction lastDeletedTransaction = null;
    private final List<Long> historyFilterAccountIds = new ArrayList<>();
    private final List<String> historyFilterCurrencyCodes = new ArrayList<>();
    private boolean suppressHistorySpinnerCallbacks = false;
    private LinearLayout llHistoryTransactions;
    private Calendar currentSelectedCal;
    private String currentFilterType = "ALL";

    // Categories & Analytics Views (Phase 3)
    private Button btnTrend3M, btnTrend6M, btnTrend12M, btnChartModeFlow, btnChartModeBalance;
    private AnalyticsChartView chartMonthlyTrend;
    private TextView tvTrendTextSummary, tvMonthComparisonSummary;
    // Phase 5: Local Financial Analytics Views
    private TextView tvDailyStatsMeta, tvDailyStatsSummary, tvNormalizedMonthComparison;
    private TextView tvIqrEvidenceSummary, tvExecutiveLocalSummary;
    private Button btnRestoreIgnoredSuggestions;
    private LinearLayout llLocalSuggestionsList;
    // Phase 10: Local Explainable Intelligence Views
    private LinearLayout llLocalIntelligenceCard, llDetectedSubscriptionsList;
    private TextView tvExplainableForecast, tvSmallExpensesSummary;
    private int analyticsMonthRange = 6;
    private int analyticsChartMode = AnalyticsChartView.MODE_INCOME_EXPENSE;
    private Button btnCatPeriodMonth, btnCatPeriodAll, btnCatPrevMonth, btnCatNextMonth;
    private Button btnCatTypeExpense, btnCatTypeIncome, btnAddCustomCategory, btnManageCategories;
    private LinearLayout llCatMonthSelector, llCategoriesList;
    private TextView tvCatSelectedMonth, tvCatBannerLabel, tvCatBannerSub, tvCatGrandTotal;
    private Calendar catSelectedCal;
    private boolean catFilterByMonth = true;
    private String catCurrentType = Transaction.TYPE_EXPENSE;

    // Recurring, Budgets, Phase 4 Goals/Calendar/Projections & Reminders Views
    private Button btnProj30, btnProj60, btnProj90, btnProjectionScenario, btnProjectionClearScenario, btnAddSavingsGoal;
    private TextView tvProjectionSummary, tvProjectionAssumptions, tvGoalsLiquidityStatus, tvFinancialCalendarSummary;
    private LinearLayout llSavingsGoalsList;
    private int projectionHorizonDays = 30;
    private FinancialPlanningUtils.ScenarioAdjustment activeScenario = null;
    private Button btnAddCategoryBudget;
    private TextView tvBudgetAllocationSummary;
    private LinearLayout llCategoryBudgetsList;
    private Button btnAddFixed, btnAddReminder, btnRecurringConfigDaily, btnRecurringOpenDailyNow;
    private TextView tvRecurringDailyStatus;
    private LinearLayout llFixedList, llRemindersList;

    // Backup, Restore & CSV Export Views (Phase 3 + Phase 6 snapshot controls + Phase 9 SAF Cloud)
    private TextView tvBackupSummaryStats, tvBackupStatus, tvBackupPrivacyNotice, tvLocalSnapshotsInfo, tvCloudSafLastBackup;
    private CheckBox cbEncryptBackup;
    private EditText etBackupPassword, etCloudSafPassword;
    private RadioButton rbRestoreMerge, rbRestoreReplace;
    private Button btnExportBackupFile, btnShareBackupFile, btnImportBackupFile, btnRestoreFromText, btnRevertLastRestore, btnClearLocalSnapshots;
    private Button btnCloudSafExport, btnCloudSafImport, btnCloudSafHistory;
    private Button btnExportCsvFile, btnShareCsvFile, btnImportCsvFile;
    private List<CloudSafBackupPolicy.CloudBackupRecord> cachedCloudSafHistory = new ArrayList<>();

    // Settings Views
    private Button btnSettingsOpenAccess, btnSettingsSimulateTest, btnSettingsSimulateTransport, btnSettingsSetLimit;
    private CheckBox cbWalletAutoSave, cbTransportNotifEnabled, cbShoppingNotifEnabled, cbDailyCheckinEnabled;
    private CheckBox cbGlobalBudgetAlert80, cbGlobalBudgetAlert100;
    private CheckBox cbRiskAlertsEnabled, cbHideAmountsLockscreen;
    private RadioGroup rgDecimalConvention;
    private RadioButton rbDecimalDot, rbDecimalComma;
    private android.widget.Switch swDarkMode, swPetEnabled, swLocalIntelligenceEnabled, swAppLockEnabled;
    private TextView tvDailyCheckinTimeStatus;
    private Button btnPickDailyCheckinTime, btnTestDailyCheckin, btnAddCurrency, btnAddMerchantRule;
    private LinearLayout llCurrenciesList, llMerchantRulesList;
    private boolean suppressSettingsCheckboxCallbacks = false;

    // Sequential registration queue for Daily Check-in
    private final List<String> pendingDailyBatchTypes = new ArrayList<>();
    private int dailyBatchTotal = 0;

    // Safe in-process listener for live wallet/notification updates
    private final WalletNotificationService.OnTransactionAddedListener walletTransactionListener =
            new WalletNotificationService.OnTransactionAddedListener() {
                @Override
                public void onTransactionAdded() {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (invalidationBus != null) {
                                invalidationBus.invalidateLedgerChange();
                            }
                        }
                    });
                }
            };

    private interface CurrencySavedListener {
        void onCurrencySaved(String savedCode);
    }

    private interface TransactionSavedListener {
        void onTransactionSaved(String txUuid);
    }

    private static final String UI_PREFS_NAME = "argon_ui_prefs";
    private static final String PREF_DARK_MODE = "dark_mode_enabled";
    private boolean activeDarkMode = false;
    private boolean recreatingForTheme = false;

    private static boolean readDarkModePref(Context ctx) {
        return ctx.getSharedPreferences(UI_PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(PREF_DARK_MODE, false);
    }

    private static void saveDarkModePref(Context ctx, boolean dark) {
        ctx.getSharedPreferences(UI_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(PREF_DARK_MODE, dark)
                .commit();
    }

    @SuppressWarnings("deprecation")
    private int getThemeColor(int resId) {
        return getResources().getColor(resId);
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(newBase);
        activeDarkMode = readDarkModePref(newBase);
        android.content.res.Configuration overrideCfg = new android.content.res.Configuration();
        overrideCfg.uiMode = activeDarkMode
                ? android.content.res.Configuration.UI_MODE_NIGHT_YES
                : android.content.res.Configuration.UI_MODE_NIGHT_NO;
        applyOverrideConfiguration(overrideCfg);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setTheme(activeDarkMode ? R.style.AppTheme_Dark : R.style.AppTheme_Light);
        super.onCreate(savedInstanceState);

        db = DatabaseHelper.getInstance(this);
        boolean dbDark = db.isDarkModeEnabled();
        if (dbDark != activeDarkMode) {
            saveDarkModePref(this, dbDark);
            recreatingForTheme = true;
            recreate();
            return;
        }

        setContentView(R.layout.activity_main);
        repository = new SqliteFinanceRepository(db);
        taskDispatcher = new AsyncTaskDispatcher();
        invalidationBus = new DomainInvalidationBus();
        dashboardController = new DashboardController(repository, taskDispatcher);
        transactionsController = new TransactionsController(repository, taskDispatcher);
        backupCoordinator = new BackupCoordinator(this, repository, taskDispatcher);

        invalidationBus.setListener(new DomainInvalidationBus.InvalidationListener() {
            @Override
            public void onDomainsInvalidated(Set<DomainInvalidationBus.Domain> invalidatedDomains) {
                refreshVisibleDomainIfInvalidated(invalidatedDomains);
            }
        });

        currentSelectedCal = Calendar.getInstance();
        catSelectedCal = Calendar.getInstance();

        initViews();
        financialPet = new FinancialPet(this, db, (LinearLayout) ((ScrollView) viewTabDashboard).getChildAt(0));
        financialPet.setOnStateChangedCallback(new Runnable() {
            @Override
            public void run() {
                if (btnHeaderPetBadge != null && financialPet != null) {
                    boolean petOn = financialPet.isPetEnabled();
                    btnHeaderPetBadge.setVisibility(petOn ? View.VISIBLE : View.GONE);
                    if (petOn) {
                        btnHeaderPetBadge.setText(financialPet.getHeaderBadgeText());
                    }
                }
            }
        });
        if (llPetTabContent != null) {
            financialPet.attachTabContainer(llPetTabContent);
        }
        setupNavigation();
        setupActions();
        applyThemeMode();

        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, REQ_POST_NOTIFICATIONS);
            }
        }

        // Evaluate recurring transactions & reconcile alarms off the UI thread (Phase 6 — P1)
        taskDispatcher.submitLatestRead("startup_reconcile", new Callable<FixedTransactionsManager.ProcessResult>() {
            @Override
            public FixedTransactionsManager.ProcessResult call() {
                FixedTransactionsManager.ProcessResult recRes =
                        FixedTransactionsManager.evaluateAndProcessMonthlyFixed(getApplicationContext());
                try {
                    ReminderManager.rescheduleAll(getApplicationContext());
                } catch (Exception ignored) {}
                try {
                    BudgetManager.checkAllUpcomingCardPaymentAlerts(getApplicationContext());
                    BudgetManager.checkCashFlowRiskAndNotify(getApplicationContext());
                } catch (Exception ignored) {}
                return recRes;
            }
        }, new AsyncTaskDispatcher.Callback<FixedTransactionsManager.ProcessResult>() {
            @Override
            public void onSuccess(FixedTransactionsManager.ProcessResult recRes) {
                if (isFinishing()) return;
                if (recRes != null && recRes.autoAppliedCount > 0) {
                    Toast.makeText(MainActivity.this,
                            "Se aplicaron " + recRes.autoAppliedCount + " movimientos fijos programados.",
                            Toast.LENGTH_SHORT).show();
                    invalidationBus.invalidateLedgerChange();
                }
                if (recRes != null && recRes.pendingMultiPeriodPreview != null
                        && !recRes.pendingMultiPeriodPreview.isEmpty()) {
                    showOverdueRecurringPreviewDialog(recRes.pendingMultiPeriodPreview);
                }
            }
            @Override
            public void onError(Exception error) {}
        });

        WalletNotificationService.setOnTransactionAddedListener(walletTransactionListener);

        invalidationBus.invalidateAll();

        // Phase 7: Restore UI navigation, filter, calendar, chart & pagination state across rotation/recreation
        if (savedInstanceState != null) {
            long histMillis = savedInstanceState.getLong("state_hist_cal", 0L);
            if (histMillis > 0L) currentSelectedCal.setTimeInMillis(histMillis);
            long catMillis = savedInstanceState.getLong("state_cat_cal", 0L);
            if (catMillis > 0L) catSelectedCal.setTimeInMillis(catMillis);
            currentFilterType = savedInstanceState.getString("state_hist_filter", "ALL");
            historyPageLimit = savedInstanceState.getInt("state_hist_page_limit", TransactionsPageSnapshot.DEFAULT_PAGE_SIZE);
            catFilterByMonth = savedInstanceState.getBoolean("state_cat_by_month", true);
            catCurrentType = savedInstanceState.getString("state_cat_type", Transaction.TYPE_EXPENSE);
            analyticsMonthRange = savedInstanceState.getInt("state_analytics_range", 6);
            analyticsChartMode = savedInstanceState.getInt("state_analytics_mode", AnalyticsChartView.MODE_INCOME_EXPENSE);
            projectionHorizonDays = savedInstanceState.getInt("state_proj_horizon", 30);
            previousTabIndex = savedInstanceState.getInt("state_prev_tab", 0);
            String savedSearch = savedInstanceState.getString("state_hist_search", "");
            if (etHistorySearch != null && savedSearch != null && !savedSearch.isEmpty()) {
                etHistorySearch.setText(savedSearch);
            }
            int restoredTab = savedInstanceState.getInt("state_active_tab", 0);
            if (restoredTab != 0) {
                switchTab(restoredTab);
            }
        }

        // First-run initial currency prompt ONLY for brand-new installations (existing upgraded users keep their setup)
        if ("0".equals(db.getSetting("initial_currency_configured", "1"))) {
            showInitialCurrencySetupDialog();
        }

        handleIncomingIntent(getIntent());
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt("state_active_tab", activeTabIndex);
        outState.putInt("state_prev_tab", previousTabIndex);
        if (currentSelectedCal != null) outState.putLong("state_hist_cal", currentSelectedCal.getTimeInMillis());
        if (catSelectedCal != null) outState.putLong("state_cat_cal", catSelectedCal.getTimeInMillis());
        outState.putString("state_hist_filter", currentFilterType);
        outState.putInt("state_hist_page_limit", historyPageLimit);
        outState.putBoolean("state_cat_by_month", catFilterByMonth);
        outState.putString("state_cat_type", catCurrentType);
        outState.putInt("state_analytics_range", analyticsMonthRange);
        outState.putInt("state_analytics_mode", analyticsChartMode);
        outState.putInt("state_proj_horizon", projectionHorizonDays);
        if (etHistorySearch != null) {
            outState.putString("state_hist_search", etHistorySearch.getText().toString());
        }
    }

    @Override
    public void onBackPressed() {
        // Coherent Phase 7 back navigation: sub-screens opened from Perfil return to Perfil; other tabs return to Inicio
        if ((activeTabIndex == 4 || activeTabIndex == 6 || activeTabIndex == 7) && previousTabIndex == 5) {
            switchTab(5);
            return;
        }
        if (activeTabIndex != 0) {
            switchTab(0);
            return;
        }
        super.onBackPressed();
    }

    private boolean isReducedMotionEnabled() {
        try {
            float scale = Settings.Global.getFloat(getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1.0f);
            return scale == 0.0f;
        } catch (Exception e) {
            return false;
        }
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
            long acctIdExtra = intent.getLongExtra(WalletNotificationService.EXTRA_PREFILL_ACCOUNT_ID, -1L);
            Long prefillAcctId = acctIdExtra > 0 ? acctIdExtra : null;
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
                    "Se detectó una notificación de " + appName + ". Confirma o ingresa el monto, cuenta y moneda.",
                    desc,
                    cat,
                    prefillAcctId,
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
        if (recreatingForTheme || db == null) return;
        if (appLockManager.shouldPromptUnlock(db)) {
            appLockManager.launchDeviceCredentialPrompt(this);
            return;
        }
        updateWalletPermissionBadge();
        if (invalidationBus != null) {
            invalidationBus.invalidate(DomainInvalidationBus.Domain.DASHBOARD, DomainInvalidationBus.Domain.PET);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (!recreatingForTheme) {
            appLockManager.markBackgrounded();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        WalletNotificationService.setOnTransactionAddedListener(null);
        if (invalidationBus != null) {
            invalidationBus.setListener(null);
        }
        if (taskDispatcher != null) {
            taskDispatcher.shutdown();
        }
    }

    private void initViews() {
        tabDashboard = (Button) findViewById(R.id.tabDashboard);
        tabAccounts = (Button) findViewById(R.id.tabAccounts);
        tabHistory = (Button) findViewById(R.id.tabHistory);
        tabCategories = (Button) findViewById(R.id.tabCategories);
        tabRecurring = (Button) findViewById(R.id.tabRecurring);
        tabBackup = (Button) findViewById(R.id.tabBackup);
        tabSettings = (Button) findViewById(R.id.tabSettings);

        viewTabDashboard = findViewById(R.id.viewTabDashboard);
        viewTabAccounts = findViewById(R.id.viewTabAccounts);
        viewTabHistory = findViewById(R.id.viewTabHistory);
        viewTabCategories = findViewById(R.id.viewTabCategories);
        viewTabRecurring = findViewById(R.id.viewTabRecurring);
        viewTabBackup = findViewById(R.id.viewTabBackup);
        viewTabSettings = findViewById(R.id.viewTabSettings);

        // Dashboard
        tvBalanceLabel = (TextView) findViewById(R.id.tvBalanceLabel);
        tvTotalBalance = (TextView) findViewById(R.id.tvTotalBalance);
        tvLiquidVsDebtSummary = (TextView) findViewById(R.id.tvLiquidVsDebtSummary);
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
        btnQuickTransfer = (Button) findViewById(R.id.btnQuickTransfer);

        // Accounts & Credit Cards
        tvAccountsNetWorth = (TextView) findViewById(R.id.tvAccountsNetWorth);
        tvAccountsLiquidTotal = (TextView) findViewById(R.id.tvAccountsLiquidTotal);
        tvAccountsCardDebtTotal = (TextView) findViewById(R.id.tvAccountsCardDebtTotal);
        btnAddAccount = (Button) findViewById(R.id.btnAddAccount);
        btnNewTransfer = (Button) findViewById(R.id.btnNewTransfer);
        cbShowArchivedAccounts = (CheckBox) findViewById(R.id.cbShowArchivedAccounts);
        llAccountsList = (LinearLayout) findViewById(R.id.llAccountsList);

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
        btnFilterTransfers = (Button) findViewById(R.id.btnFilterTransfers);
        btnFilterWallet = (Button) findViewById(R.id.btnFilterWallet);
        llHistoryTransactions = (LinearLayout) findViewById(R.id.llHistoryTransactions);

        // Categories
        btnCatPeriodMonth = (Button) findViewById(R.id.btnCatPeriodMonth);
        btnCatPeriodAll = (Button) findViewById(R.id.btnCatPeriodAll);
        btnCatPrevMonth = (Button) findViewById(R.id.btnCatPrevMonth);
        btnCatNextMonth = (Button) findViewById(R.id.btnCatNextMonth);
        btnCatTypeExpense = (Button) findViewById(R.id.btnCatTypeExpense);
        btnCatTypeIncome = (Button) findViewById(R.id.btnCatTypeIncome);
        btnAddCustomCategory = (Button) findViewById(R.id.btnAddCustomCategory);
        btnManageCategories = (Button) findViewById(R.id.btnManageCategories);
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
        tvLocalSnapshotsInfo = (TextView) findViewById(R.id.tvLocalSnapshotsInfo);
        btnClearLocalSnapshots = (Button) findViewById(R.id.btnClearLocalSnapshots);
        tvCloudSafLastBackup = (TextView) findViewById(R.id.tvCloudSafLastBackup);
        etCloudSafPassword = (EditText) findViewById(R.id.etCloudSafPassword);
        btnCloudSafExport = (Button) findViewById(R.id.btnCloudSafExport);
        btnCloudSafImport = (Button) findViewById(R.id.btnCloudSafImport);
        btnCloudSafHistory = (Button) findViewById(R.id.btnCloudSafHistory);
        btnExportCsvFile = (Button) findViewById(R.id.btnExportCsvFile);
        btnShareCsvFile = (Button) findViewById(R.id.btnShareCsvFile);
        btnImportCsvFile = (Button) findViewById(R.id.btnImportCsvFile);

        // Phase 3, Pet & Phase 4 Views
        rootMainLayout = (LinearLayout) findViewById(R.id.rootMainLayout);
        llBottomNavBar = (LinearLayout) findViewById(R.id.llBottomNavBar);
        tabPet = (Button) findViewById(R.id.tabPet);
        btnHeaderPetBadge = (Button) findViewById(R.id.btnHeaderPetBadge);
        btnProfileOpenAccounts = (Button) findViewById(R.id.btnProfileOpenAccounts);
        btnProfileOpenBackup = (Button) findViewById(R.id.btnProfileOpenBackup);
        viewTabPet = findViewById(R.id.viewTabPet);
        llPetTabContent = (LinearLayout) findViewById(R.id.llPetTabContent);

        btnProj30 = (Button) findViewById(R.id.btnProj30);
        btnProj60 = (Button) findViewById(R.id.btnProj60);
        btnProj90 = (Button) findViewById(R.id.btnProj90);
        btnProjectionScenario = (Button) findViewById(R.id.btnProjectionScenario);
        btnProjectionClearScenario = (Button) findViewById(R.id.btnProjectionClearScenario);
        tvProjectionSummary = (TextView) findViewById(R.id.tvProjectionSummary);
        tvProjectionAssumptions = (TextView) findViewById(R.id.tvProjectionAssumptions);
        tvGoalsLiquidityStatus = (TextView) findViewById(R.id.tvGoalsLiquidityStatus);
        btnAddSavingsGoal = (Button) findViewById(R.id.btnAddSavingsGoal);
        llSavingsGoalsList = (LinearLayout) findViewById(R.id.llSavingsGoalsList);
        tvFinancialCalendarSummary = (TextView) findViewById(R.id.tvFinancialCalendarSummary);

        tvMonthSavingsRate = (TextView) findViewById(R.id.tvMonthSavingsRate);
        tvBudgetDailyAvailable = (TextView) findViewById(R.id.tvBudgetDailyAvailable);
        tvDashboardUpcomingPayments = (TextView) findViewById(R.id.tvDashboardUpcomingPayments);

        etHistorySearch = (EditText) findViewById(R.id.etHistorySearch);
        spHistorySort = (Spinner) findViewById(R.id.spHistorySort);
        spHistoryAccount = (Spinner) findViewById(R.id.spHistoryAccount);
        spHistoryCurrency = (Spinner) findViewById(R.id.spHistoryCurrency);
        llUndoDeleteBanner = (LinearLayout) findViewById(R.id.llUndoDeleteBanner);
        tvUndoDeleteText = (TextView) findViewById(R.id.tvUndoDeleteText);
        btnUndoDelete = (Button) findViewById(R.id.btnUndoDelete);

        btnTrend3M = (Button) findViewById(R.id.btnTrend3M);
        btnTrend6M = (Button) findViewById(R.id.btnTrend6M);
        btnTrend12M = (Button) findViewById(R.id.btnTrend12M);
        btnChartModeFlow = (Button) findViewById(R.id.btnChartModeFlow);
        btnChartModeBalance = (Button) findViewById(R.id.btnChartModeBalance);
        chartMonthlyTrend = (AnalyticsChartView) findViewById(R.id.chartMonthlyTrend);
        tvTrendTextSummary = (TextView) findViewById(R.id.tvTrendTextSummary);
        tvMonthComparisonSummary = (TextView) findViewById(R.id.tvMonthComparisonSummary);
        tvDailyStatsMeta = (TextView) findViewById(R.id.tvDailyStatsMeta);
        tvDailyStatsSummary = (TextView) findViewById(R.id.tvDailyStatsSummary);
        tvNormalizedMonthComparison = (TextView) findViewById(R.id.tvNormalizedMonthComparison);
        tvIqrEvidenceSummary = (TextView) findViewById(R.id.tvIqrEvidenceSummary);
        tvExecutiveLocalSummary = (TextView) findViewById(R.id.tvExecutiveLocalSummary);
        btnRestoreIgnoredSuggestions = (Button) findViewById(R.id.btnRestoreIgnoredSuggestions);
        llLocalSuggestionsList = (LinearLayout) findViewById(R.id.llLocalSuggestionsList);
        llLocalIntelligenceCard = (LinearLayout) findViewById(R.id.llLocalIntelligenceCard);
        tvExplainableForecast = (TextView) findViewById(R.id.tvExplainableForecast);
        llDetectedSubscriptionsList = (LinearLayout) findViewById(R.id.llDetectedSubscriptionsList);
        tvSmallExpensesSummary = (TextView) findViewById(R.id.tvSmallExpensesSummary);

        btnAddCategoryBudget = (Button) findViewById(R.id.btnAddCategoryBudget);
        tvBudgetAllocationSummary = (TextView) findViewById(R.id.tvBudgetAllocationSummary);
        llCategoryBudgetsList = (LinearLayout) findViewById(R.id.llCategoryBudgetsList);

        // Settings
        btnSettingsOpenAccess = (Button) findViewById(R.id.btnSettingsOpenAccess);
        btnSettingsSimulateTest = (Button) findViewById(R.id.btnSettingsSimulateTest);
        btnSettingsSimulateTransport = (Button) findViewById(R.id.btnSettingsSimulateTransport);
        btnSettingsSetLimit = (Button) findViewById(R.id.btnSettingsSetLimit);
        cbWalletAutoSave = (CheckBox) findViewById(R.id.cbWalletAutoSave);
        cbTransportNotifEnabled = (CheckBox) findViewById(R.id.cbTransportNotifEnabled);
        cbShoppingNotifEnabled = (CheckBox) findViewById(R.id.cbShoppingNotifEnabled);
        cbDailyCheckinEnabled = (CheckBox) findViewById(R.id.cbDailyCheckinEnabled);
        cbGlobalBudgetAlert80 = (CheckBox) findViewById(R.id.cbGlobalBudgetAlert80);
        cbGlobalBudgetAlert100 = (CheckBox) findViewById(R.id.cbGlobalBudgetAlert100);
        cbRiskAlertsEnabled = (CheckBox) findViewById(R.id.cbRiskAlertsEnabled);
        cbHideAmountsLockscreen = (CheckBox) findViewById(R.id.cbHideAmountsLockscreen);
        rgDecimalConvention = (RadioGroup) findViewById(R.id.rgDecimalConvention);
        rbDecimalDot = (RadioButton) findViewById(R.id.rbDecimalDot);
        rbDecimalComma = (RadioButton) findViewById(R.id.rbDecimalComma);
        swDarkMode = (android.widget.Switch) findViewById(R.id.swDarkMode);
        swPetEnabled = (android.widget.Switch) findViewById(R.id.swPetEnabled);
        swLocalIntelligenceEnabled = (android.widget.Switch) findViewById(R.id.swLocalIntelligenceEnabled);
        swAppLockEnabled = (android.widget.Switch) findViewById(R.id.swAppLockEnabled);
        tvDailyCheckinTimeStatus = (TextView) findViewById(R.id.tvDailyCheckinTimeStatus);
        btnPickDailyCheckinTime = (Button) findViewById(R.id.btnPickDailyCheckinTime);
        btnTestDailyCheckin = (Button) findViewById(R.id.btnTestDailyCheckin);
        btnAddCurrency = (Button) findViewById(R.id.btnAddCurrency);
        llCurrenciesList = (LinearLayout) findViewById(R.id.llCurrenciesList);
        btnAddMerchantRule = (Button) findViewById(R.id.btnAddMerchantRule);
        llMerchantRulesList = (LinearLayout) findViewById(R.id.llMerchantRulesList);
    }

    private void setupNavigation() {
        tabDashboard.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { switchTab(0); } });
        tabAccounts.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { switchTab(6); } });
        tabHistory.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { switchTab(1); } });
        tabCategories.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { switchTab(2); } });
        tabRecurring.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { switchTab(3); } });
        tabBackup.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { switchTab(4); } });
        tabSettings.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { switchTab(5); } });
        if (tabPet != null) {
            tabPet.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { switchTab(7); } });
        }
        if (btnHeaderPetBadge != null) {
            btnHeaderPetBadge.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { switchTab(7); } });
        }
        if (btnProfileOpenAccounts != null) {
            btnProfileOpenAccounts.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { switchTab(6); } });
        }
        if (btnProfileOpenBackup != null) {
            btnProfileOpenBackup.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { switchTab(4); } });
        }
    }

    private DomainInvalidationBus.Domain domainForTab(int index) {
        switch (index) {
            case 0: return DomainInvalidationBus.Domain.DASHBOARD;
            case 1: return DomainInvalidationBus.Domain.TRANSACTIONS;
            case 2: return DomainInvalidationBus.Domain.ANALYTICS;
            case 3: return DomainInvalidationBus.Domain.PLANNING;
            case 4: return DomainInvalidationBus.Domain.BACKUP;
            case 5: return DomainInvalidationBus.Domain.SETTINGS;
            case 6: return DomainInvalidationBus.Domain.ACCOUNTS;
            case 7: return DomainInvalidationBus.Domain.PET;
            default: return DomainInvalidationBus.Domain.DASHBOARD;
        }
    }

    private void switchTab(int index) {
        // Cancel stale off-thread loads when leaving a screen (Phase 6 — P1)
        if (activeTabIndex != index) {
            previousTabIndex = activeTabIndex;
            if (activeTabIndex == 0 && dashboardController != null) dashboardController.cancelPendingLoads();
            if (activeTabIndex == 1 && transactionsController != null) transactionsController.cancelPendingLoads();
            if (activeTabIndex == 2 && taskDispatcher != null) taskDispatcher.cancelPending("analytics_trend");
        }
        activeTabIndex = index;

        int activeBg = R.drawable.bg_button_primary;
        int inactiveBg = R.drawable.bg_button_secondary;
        int activeText = Color.WHITE;
        int inactiveText = getThemeColor(R.color.primary_dark);

        tabDashboard.setBackgroundResource(index == 0 ? activeBg : inactiveBg);
        tabDashboard.setTextColor(index == 0 ? activeText : inactiveText);
        tabAccounts.setBackgroundResource(index == 6 ? activeBg : inactiveBg);
        tabAccounts.setTextColor(index == 6 ? activeText : inactiveText);
        tabHistory.setBackgroundResource(index == 1 ? activeBg : inactiveBg);
        tabHistory.setTextColor(index == 1 ? activeText : inactiveText);
        tabCategories.setBackgroundResource(index == 2 ? activeBg : inactiveBg);
        tabCategories.setTextColor(index == 2 ? activeText : inactiveText);
        tabRecurring.setBackgroundResource(index == 3 ? activeBg : inactiveBg);
        tabRecurring.setTextColor(index == 3 ? activeText : inactiveText);
        tabBackup.setBackgroundResource(index == 4 ? activeBg : inactiveBg);
        tabBackup.setTextColor(index == 4 ? activeText : inactiveText);
        // Highlight Perfil bottom-bar item for Perfil (5) as well as its sub-hubs (4, 6, 7)
        boolean isPerfilGroup = (index == 5 || index == 4 || index == 6 || index == 7);
        tabSettings.setBackgroundResource(isPerfilGroup ? activeBg : inactiveBg);
        tabSettings.setTextColor(isPerfilGroup ? activeText : inactiveText);

        viewTabDashboard.setVisibility(index == 0 ? View.VISIBLE : View.GONE);
        viewTabAccounts.setVisibility(index == 6 ? View.VISIBLE : View.GONE);
        viewTabHistory.setVisibility(index == 1 ? View.VISIBLE : View.GONE);
        viewTabCategories.setVisibility(index == 2 ? View.VISIBLE : View.GONE);
        viewTabRecurring.setVisibility(index == 3 ? View.VISIBLE : View.GONE);
        viewTabBackup.setVisibility(index == 4 ? View.VISIBLE : View.GONE);
        viewTabSettings.setVisibility(index == 5 ? View.VISIBLE : View.GONE);
        if (viewTabPet != null) viewTabPet.setVisibility(index == 7 ? View.VISIBLE : View.GONE);

        // Selective domain refresh: only rebuild the target screen if its domain was invalidated!
        DomainInvalidationBus.Domain targetDomain = domainForTab(index);
        if (invalidationBus == null || invalidationBus.consumeDirty(targetDomain)) {
            refreshTabContentNow(index);
        }
    }

    private void refreshVisibleDomainIfInvalidated(Set<DomainInvalidationBus.Domain> invalidated) {
        if (invalidated == null || invalidated.isEmpty()) return;
        DomainInvalidationBus.Domain currentDomain = domainForTab(activeTabIndex);
        if (invalidated.contains(currentDomain)) {
            invalidationBus.markClean(currentDomain);
            refreshTabContentNow(activeTabIndex);
        }
        if (invalidated.contains(DomainInvalidationBus.Domain.PET) && financialPet != null && activeTabIndex != 7) {
            financialPet.refresh();
        }
        if (invalidated.contains(DomainInvalidationBus.Domain.DASHBOARD)
                || invalidated.contains(DomainInvalidationBus.Domain.TRANSACTIONS)) {
            ArgonSummaryWidgetProvider.requestRefreshAll(this);
        }
    }

    private void refreshTabContentNow(int index) {
        if (index == 0) {
            refreshDashboardAsync();
            if (financialPet != null) financialPet.refresh();
        } else if (index == 6) {
            refreshAccountsView();
        } else if (index == 1) {
            refreshHistoryView();
        } else if (index == 2) {
            refreshCategoriesView();
        } else if (index == 3) {
            refreshRecurringView();
        } else if (index == 4) {
            refreshBackupView();
        } else if (index == 5) {
            refreshSettingsView();
        } else if (index == 7 && financialPet != null) {
            financialPet.refresh();
        }
    }

    private void setupActions() {
        btnQuickExpense.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showAddTransactionDialog(Transaction.TYPE_EXPENSE); }
        });
        btnQuickIncome.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showAddTransactionDialog(Transaction.TYPE_INCOME); }
        });
        btnQuickTransfer.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showTransferDialog(null, null); }
        });
        btnAddAccount.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showAddOrEditAccountDialog(null, null); }
        });
        btnNewTransfer.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showTransferDialog(null, null); }
        });
        cbShowArchivedAccounts.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) { refreshAccountsView(); }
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
            @Override public void onClick(View v) {
                currentSelectedCal.add(Calendar.MONTH, -1);
                historyPageLimit = TransactionsPageSnapshot.DEFAULT_PAGE_SIZE;
                refreshHistoryView();
            }
        });
        btnNextMonth.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                currentSelectedCal.add(Calendar.MONTH, 1);
                historyPageLimit = TransactionsPageSnapshot.DEFAULT_PAGE_SIZE;
                refreshHistoryView();
            }
        });
        btnFilterAll.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { setHistoryFilter("ALL"); } });
        btnFilterExpense.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { setHistoryFilter("EXPENSE"); } });
        btnFilterIncome.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { setHistoryFilter("INCOME"); } });
        btnFilterTransfers.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { setHistoryFilter("TRANSFER"); } });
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
        btnAddCustomCategory.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showAddCategoryDialog(catCurrentType, null); }
        });
        btnManageCategories.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showManageCategoriesDialog(); }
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
                        ? "🔐 Cifrado autenticado AES-256-GCM activo (PBKDF2-SHA256 v2, "
                            + BackupCrypto.PBKDF2_ITERATIONS_V2 + " iteraciones, mín. "
                            + BackupCrypto.MIN_NEW_PASSWORD_LENGTH
                            + " caracteres + sal/nonce aleatorios). Tu contraseña nunca se almacena."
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
        if (btnClearLocalSnapshots != null) {
            btnClearLocalSnapshots.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { confirmClearLocalSnapshots(); }
            });
        }
        if (btnCloudSafExport != null) {
            btnCloudSafExport.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { startExportCloudSafBackup(); }
            });
        }
        if (btnCloudSafImport != null) {
            btnCloudSafImport.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { startImportBackupFile(); }
            });
        }
        if (btnCloudSafHistory != null) {
            btnCloudSafHistory.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { showCloudSafHistoryDialog(); }
            });
        }

        // Phase 3 listeners: CSV Export, Category Budgets, Analytics Range/Mode, History Search/Filters/Undo, Dark Mode
        if (btnExportCsvFile != null) {
            btnExportCsvFile.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { startExportCsvFile(); }
            });
        }
        if (btnShareCsvFile != null) {
            btnShareCsvFile.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { shareCsvSafely(); }
            });
        }
        if (btnImportCsvFile != null) {
            btnImportCsvFile.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { startImportCsvFile(); }
            });
        }
        if (btnAddCategoryBudget != null) {
            btnAddCategoryBudget.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { showAddOrEditCategoryBudgetDialog(null); }
            });
        }
        if (btnTrend3M != null) {
            btnTrend3M.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { analyticsMonthRange = 3; refreshAnalyticsTrend(); }
            });
        }
        if (btnTrend6M != null) {
            btnTrend6M.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { analyticsMonthRange = 6; refreshAnalyticsTrend(); }
            });
        }
        if (btnTrend12M != null) {
            btnTrend12M.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { analyticsMonthRange = 12; refreshAnalyticsTrend(); }
            });
        }
        if (btnChartModeFlow != null) {
            btnChartModeFlow.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { analyticsChartMode = AnalyticsChartView.MODE_INCOME_EXPENSE; refreshAnalyticsTrend(); }
            });
        }
        if (btnChartModeBalance != null) {
            btnChartModeBalance.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { analyticsChartMode = AnalyticsChartView.MODE_BALANCE_LINE; refreshAnalyticsTrend(); }
            });
        }
        if (btnRestoreIgnoredSuggestions != null) {
            btnRestoreIgnoredSuggestions.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    db.clearIgnoredAnalyticsSuggestions();
                    refreshLocalAnalyticsPhase5();
                    Toast.makeText(MainActivity.this, "Sugerencias ignoradas restauradas.", Toast.LENGTH_SHORT).show();
                }
            });
        }
        if (etHistorySearch != null) {
            etHistorySearch.addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
                @Override public void afterTextChanged(android.text.Editable s) {
                    if (viewTabHistory.getVisibility() == View.VISIBLE) {
                        historyPageLimit = TransactionsPageSnapshot.DEFAULT_PAGE_SIZE;
                        if (historySearchDebounceRunnable != null && taskDispatcher != null) {
                            taskDispatcher.removeMainCallbacks(historySearchDebounceRunnable);
                        }
                        historySearchDebounceRunnable = new Runnable() {
                            @Override public void run() {
                                if (!isFinishing() && viewTabHistory.getVisibility() == View.VISIBLE) {
                                    refreshHistoryView();
                                }
                            }
                        };
                        if (taskDispatcher != null) {
                            taskDispatcher.postDelayedMain(historySearchDebounceRunnable, 180L);
                        } else {
                            refreshHistoryView();
                        }
                    }
                }
            });
        }
        if (spHistorySort != null) {
            ArrayAdapter<String> sortAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item,
                    new String[]{"Más recientes", "Más antiguos", "Mayor monto", "Menor monto"});
            sortAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            spHistorySort.setAdapter(sortAdapter);
            spHistorySort.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                @Override public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                    if (!suppressHistorySpinnerCallbacks && viewTabHistory.getVisibility() == View.VISIBLE) {
                        historyPageLimit = TransactionsPageSnapshot.DEFAULT_PAGE_SIZE;
                        refreshHistoryView();
                    }
                }
                @Override public void onNothingSelected(AdapterView<?> parent) {}
            });
        }
        AdapterView.OnItemSelectedListener historyFilterListener = new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                if (!suppressHistorySpinnerCallbacks && viewTabHistory.getVisibility() == View.VISIBLE) {
                    historyPageLimit = TransactionsPageSnapshot.DEFAULT_PAGE_SIZE;
                    refreshHistoryView();
                }
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        };
        if (spHistoryAccount != null) spHistoryAccount.setOnItemSelectedListener(historyFilterListener);
        if (spHistoryCurrency != null) spHistoryCurrency.setOnItemSelectedListener(historyFilterListener);

        if (btnUndoDelete != null) {
            btnUndoDelete.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (lastDeletedTransaction != null) {
                        db.restoreDeletedTransactionAtomic(lastDeletedTransaction);
                        lastDeletedTransaction = null;
                        if (llUndoDeleteBanner != null) llUndoDeleteBanner.setVisibility(View.GONE);
                        refreshAllData();
                        refreshHistoryView();
                        Toast.makeText(MainActivity.this, "Movimiento restaurado", Toast.LENGTH_SHORT).show();
                    }
                }
            });
        }

        if (cbGlobalBudgetAlert80 != null) {
            cbGlobalBudgetAlert80.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                @Override public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                    if (suppressSettingsCheckboxCallbacks) return;
                    db.setBudgetAlertEnabled(80, isChecked);
                }
            });
        }
        if (cbGlobalBudgetAlert100 != null) {
            cbGlobalBudgetAlert100.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                @Override public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                    if (suppressSettingsCheckboxCallbacks) return;
                    db.setBudgetAlertEnabled(100, isChecked);
                }
            });
        }
        if (swDarkMode != null) {
            swDarkMode.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                @Override public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                    if (suppressSettingsCheckboxCallbacks) return;
                    db.setDarkModeEnabled(isChecked);
                    saveDarkModePref(MainActivity.this, isChecked);
                    if (isChecked != activeDarkMode) {
                        recreatingForTheme = true;
                        recreate();
                    } else {
                        applyThemeMode();
                    }
                }
            });
        }
        if (swPetEnabled != null) {
            swPetEnabled.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                @Override public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                    if (suppressSettingsCheckboxCallbacks) return;
                    if (financialPet != null) {
                        financialPet.setPetEnabled(isChecked);
                    } else {
                        db.setPetEnabled(isChecked);
                    }
                    Toast.makeText(MainActivity.this,
                            isChecked ? "Mascota financiera activada." : "Mascota ocultada (tu progreso se conserva intacto).",
                            Toast.LENGTH_SHORT).show();
                }
            });
        }
        if (swLocalIntelligenceEnabled != null) {
            swLocalIntelligenceEnabled.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                @Override public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                    if (suppressSettingsCheckboxCallbacks) return;
                    db.setLocalIntelligenceEnabled(isChecked);
                    invalidationBus.invalidate(DomainInvalidationBus.Domain.ANALYTICS);
                    Toast.makeText(MainActivity.this,
                            isChecked ? "Inteligencia local explicable activada." : "Sugerencias de inteligencia local desactivadas.",
                            Toast.LENGTH_SHORT).show();
                }
            });
        }
        if (swAppLockEnabled != null) {
            swAppLockEnabled.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                @Override public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                    if (suppressSettingsCheckboxCallbacks) return;
                    if (isChecked && !AppLockManager.isDeviceSecurityConfigured(MainActivity.this)) {
                        suppressSettingsCheckboxCallbacks = true;
                        swAppLockEnabled.setChecked(false);
                        suppressSettingsCheckboxCallbacks = false;
                        Toast.makeText(MainActivity.this,
                                "Configura primero huella, rostro, PIN o patrón en los ajustes de seguridad de Android.",
                                Toast.LENGTH_LONG).show();
                        return;
                    }
                    db.setAppLockEnabled(isChecked);
                    if (isChecked) appLockManager.markUnlocked();
                    ArgonSummaryWidgetProvider.requestRefreshAll(MainActivity.this);
                    Toast.makeText(MainActivity.this,
                            isChecked ? "🔒 Bloqueo local activado." : "Bloqueo local desactivado.",
                            Toast.LENGTH_SHORT).show();
                }
            });
        }
        if (cbRiskAlertsEnabled != null) {
            cbRiskAlertsEnabled.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                @Override public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                    if (suppressSettingsCheckboxCallbacks) return;
                    db.setRiskAlertsEnabled(isChecked);
                }
            });
        }
        if (cbHideAmountsLockscreen != null) {
            cbHideAmountsLockscreen.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                @Override public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                    if (suppressSettingsCheckboxCallbacks) return;
                    db.setHideAmountsLockscreen(isChecked);
                }
            });
        }
        if (rgDecimalConvention != null) {
            rgDecimalConvention.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
                @Override
                public void onCheckedChanged(RadioGroup group, int checkedId) {
                    if (suppressSettingsCheckboxCallbacks) return;
                    MoneyUtils.DecimalConvention chosen = (checkedId == R.id.rbDecimalComma)
                            ? MoneyUtils.DecimalConvention.COMMA_DECIMAL
                            : MoneyUtils.DecimalConvention.DOT_DECIMAL;
                    repository.setDecimalConvention(chosen);
                    Toast.makeText(MainActivity.this,
                            "Formato de formularios: " + MoneyUtils.formatExampleForConvention(chosen, 2),
                            Toast.LENGTH_SHORT).show();
                }
            });
        }
        if (btnProj30 != null) {
            btnProj30.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { projectionHorizonDays = 30; refreshProjectionSection(); }
            });
        }
        if (btnProj60 != null) {
            btnProj60.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { projectionHorizonDays = 60; refreshProjectionSection(); }
            });
        }
        if (btnProj90 != null) {
            btnProj90.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { projectionHorizonDays = 90; refreshProjectionSection(); }
            });
        }
        if (btnProjectionScenario != null) {
            btnProjectionScenario.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { showProjectionScenarioDialog(); }
            });
        }
        if (btnProjectionClearScenario != null) {
            btnProjectionClearScenario.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { activeScenario = null; refreshProjectionSection(); }
            });
        }
        if (btnAddSavingsGoal != null) {
            btnAddSavingsGoal.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { showAddOrEditSavingsGoalDialog(null); }
            });
        }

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

        btnAddMerchantRule.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showAddOrEditMerchantRuleDialog(null); }
        });
    }

    private MoneyUtils.DecimalConvention getActiveDecimalConvention() {
        return repository != null ? repository.getDecimalConvention() : db.getDecimalConvention();
    }

    private void configureAmountEditText(EditText et, int scale, boolean allowNegative) {
        if (et == null) return;
        MoneyUtils.DecimalConvention conv = getActiveDecimalConvention();
        String example = MoneyUtils.formatExampleForConvention(conv, scale);
        CharSequence existingHint = et.getHint();
        if (existingHint == null || existingHint.length() == 0) {
            et.setHint("Ej. " + example);
        } else {
            String h = existingHint.toString();
            if (!h.contains(example) && !h.contains("Ej.")) {
                et.setHint(h + " (ej. " + example + ")");
            }
        }
        et.setKeyListener(DigitsKeyListener.getInstance(allowNegative ? "0123456789.,-" : "0123456789.,"));
    }

    private void setHistoryFilter(String filter) {
        currentFilterType = filter;
        historyPageLimit = TransactionsPageSnapshot.DEFAULT_PAGE_SIZE;
        int inactiveChipText = getThemeColor(R.color.text_primary);
        btnFilterAll.setBackgroundResource("ALL".equals(filter) ? R.drawable.bg_button_primary : R.drawable.bg_card);
        btnFilterAll.setTextColor("ALL".equals(filter) ? Color.WHITE : inactiveChipText);
        btnFilterExpense.setBackgroundResource("EXPENSE".equals(filter) ? R.drawable.bg_button_expense : R.drawable.bg_card);
        btnFilterExpense.setTextColor("EXPENSE".equals(filter) ? Color.WHITE : inactiveChipText);
        btnFilterIncome.setBackgroundResource("INCOME".equals(filter) ? R.drawable.bg_button_income : R.drawable.bg_card);
        btnFilterIncome.setTextColor("INCOME".equals(filter) ? Color.WHITE : inactiveChipText);
        if (btnFilterTransfers != null) {
            btnFilterTransfers.setBackgroundResource("TRANSFER".equals(filter) ? R.drawable.bg_button_primary : R.drawable.bg_card);
            btnFilterTransfers.setTextColor("TRANSFER".equals(filter) ? Color.WHITE : inactiveChipText);
        }
        btnFilterWallet.setBackgroundResource("GOOGLE_WALLET".equals(filter) ? R.drawable.bg_button_primary : R.drawable.bg_card);
        btnFilterWallet.setTextColor("GOOGLE_WALLET".equals(filter) ? Color.WHITE : inactiveChipText);
        refreshHistoryView();
    }

    // -------------------- DASHBOARD & SELECTIVE DOMAIN REFRESH (PHASE 6 — P1) --------------------

    /**
     * Bridge method preserved for existing mutation call sites: instead of synchronously rebuilding
     * every hidden tab on the UI thread, delegates to {@link DomainInvalidationBus} so only the
     * active visible screen refreshes immediately (and off-thread where extracted) while inactive
     * domains remain marked dirty until opened.
     */
    private void refreshAllData() {
        if (invalidationBus != null) {
            invalidationBus.invalidateAll();
        } else {
            refreshDashboardAsync();
        }
    }

    private void refreshDashboardAsync() {
        if (dashboardController == null) return;
        dashboardController.loadDashboardAsync(new AsyncTaskDispatcher.Callback<DashboardSnapshot>() {
            @Override
            public void onSuccess(DashboardSnapshot snapshot) {
                if (isFinishing() || snapshot == null) return;
                renderDashboardSnapshot(snapshot);
            }

            @Override
            public void onError(Exception error) {
                // Keep previous rendered state intact on transient read error
            }
        });
    }

    private void renderDashboardSnapshot(DashboardSnapshot snap) {
        CurrencyItem defCur = snap.defaultCurrency;
        if (defCur == null) return;

        if (tvBalanceLabel != null) {
            tvBalanceLabel.setText("PATRIMONIO NETO (" + defCur.code + ")");
        }

        // 1. Net Worth (Assets − Credit Card Liabilities) + Liquid vs Card Debt breakdown
        tvTotalBalance.setText(MoneyUtils.formatMoneyWithCode(snap.netWorthBaseMinor, defCur.scale, defCur.symbol, defCur.code));
        tvTotalBalance.setTextColor(getThemeColor(snap.netWorthBaseMinor < 0 ? R.color.expense_dark : R.color.primary_dark));

        if (tvLiquidVsDebtSummary != null) {
            tvLiquidVsDebtSummary.setText("Liquidez en cuentas: "
                    + MoneyUtils.formatMoney(snap.liquidAssetsBaseMinor, defCur.scale, defCur.symbol)
                    + "  •  Deuda tarjetas: "
                    + MoneyUtils.formatMoney(snap.creditCardDebtBaseMinor, defCur.scale, defCur.symbol));
        }

        // Separate non-mixed historical base balances if any exist
        if (tvOtherBaseBalancesBanner != null) {
            if (!snap.otherBaseBalancesMinor.isEmpty()) {
                StringBuilder sb = new StringBuilder("Saldos históricos sin mezclar en otra moneda base: ");
                boolean first = true;
                for (Map.Entry<String, Long> entry : snap.otherBaseBalancesMinor.entrySet()) {
                    if (!first) sb.append(" • ");
                    int sc = snap.getCurrencyScale(entry.getKey());
                    String sym = snap.getCurrencySymbol(entry.getKey());
                    sb.append(MoneyUtils.formatMoneyWithCode(entry.getValue(), sc, sym, entry.getKey()));
                    first = false;
                }
                tvOtherBaseBalancesBanner.setText(sb.toString());
                tvOtherBaseBalancesBanner.setVisibility(View.VISIBLE);
            } else {
                tvOtherBaseBalancesBanner.setVisibility(View.GONE);
            }
        }

        // 2. Month Income, Expense, Net Savings & Savings Rate
        tvMonthIncome.setText(MoneyUtils.formatMoney(snap.monthIncomeMinor, defCur.scale, defCur.symbol));
        tvMonthExpense.setText(MoneyUtils.formatMoney(snap.monthExpenseMinor, defCur.scale, defCur.symbol));
        if (tvMonthSavingsRate != null) {
            String rateText = (snap.savingsRatePercent == null) ? "No disponible" : (snap.savingsRatePercent.toPlainString() + "%");
            tvMonthSavingsRate.setText("Ahorro neto del mes: "
                    + MoneyUtils.formatMoney(snap.netSavingsMinor, defCur.scale, defCur.symbol)
                    + "  •  Tasa de ahorro: " + rateText);
            tvMonthSavingsRate.setTextColor(getThemeColor(snap.netSavingsMinor < 0 ? R.color.expense_dark : R.color.income_dark));
        }

        // 3. Budget Limit (exact BigDecimal ratio + daily available spend + explicit overbudget warning)
        if (snap.monthlyLimitMinor > 0 && snap.generalBudgetStatus != null) {
            BudgetAnalyticsUtils.BudgetStatus generalBudget = snap.generalBudgetStatus;
            int progress = generalBudget.percentUsed != null
                    ? Math.min(100, Math.max(0, generalBudget.percentUsed.intValue()))
                    : 0;
            pbBudgetProgress.setProgress(progress);

            String spentFmt = MoneyUtils.formatMoney(snap.monthExpenseMinor, defCur.scale, defCur.symbol);
            String limitFmt = MoneyUtils.formatMoney(snap.monthlyLimitMinor, defCur.scale, defCur.symbol);
            String pctStr = generalBudget.percentUsed != null ? generalBudget.percentUsed.toPlainString() : "0";
            if (generalBudget.isOverBudget) {
                String overFmt = MoneyUtils.formatMoney(generalBudget.overBudgetMinor, defCur.scale, defCur.symbol);
                tvBudgetStatus.setText("⚠️ ¡Sobregasto! Gastado: " + spentFmt + " / " + limitFmt + " (" + pctStr + "%) • Restante: -" + overFmt);
                tvBudgetStatus.setTextColor(getThemeColor(R.color.expense_dark));
                if (tvBudgetDailyAvailable != null) {
                    tvBudgetDailyAvailable.setText("Gasto diario disponible: " + MoneyUtils.formatMoney(0L, defCur.scale, defCur.symbol)
                            + " (límite excedido en " + overFmt + ")");
                    tvBudgetDailyAvailable.setTextColor(getThemeColor(R.color.expense_dark));
                    tvBudgetDailyAvailable.setVisibility(View.VISIBLE);
                }
            } else {
                String remFmt = MoneyUtils.formatMoney(generalBudget.remainingMinor, defCur.scale, defCur.symbol);
                tvBudgetStatus.setText("Gastado: " + spentFmt + " de " + limitFmt + " (" + pctStr + "%) • Restante: " + remFmt);
                tvBudgetStatus.setTextColor(getThemeColor(generalBudget.reached80 ? R.color.warning_dark : R.color.text_secondary));
                if (tvBudgetDailyAvailable != null) {
                    String dailyFmt = MoneyUtils.formatMoney(generalBudget.dailyAvailableMinor, defCur.scale, defCur.symbol);
                    tvBudgetDailyAvailable.setText("Gasto diario disponible: " + dailyFmt + "/día (" + snap.remainingDaysInMonth + " día(s) restantes incl. hoy)");
                    tvBudgetDailyAvailable.setTextColor(getThemeColor(R.color.primary_dark));
                    tvBudgetDailyAvailable.setVisibility(View.VISIBLE);
                }
            }
        } else {
            pbBudgetProgress.setProgress(0);
            tvBudgetStatus.setText("Límite mensual no configurado.");
            tvBudgetStatus.setTextColor(getThemeColor(R.color.text_secondary));
            if (tvBudgetDailyAvailable != null) tvBudgetDailyAvailable.setVisibility(View.GONE);
        }

        if (tvDashboardUpcomingPayments != null) {
            tvDashboardUpcomingPayments.setText(snap.upcomingPaymentsText);
        }
        applyThemeMode();

        // 4. Review Tray & Recent List from immutable snapshot
        renderReviewTray(snap.reviewTrayItems, snap);
        renderRecentList(snap.recentTransactions);
        updateWalletPermissionBadge();
    }

    private void renderReviewTray(List<PendingNotificationItem> items, DashboardSnapshot snap) {
        if (llReviewTrayCard == null || llReviewTrayList == null) return;
        llReviewTrayList.removeAllViews();

        if (items == null || items.isEmpty()) {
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
            String sym = snap != null ? snap.getCurrencySymbol(item.detectedCurrencyCode) : db.getCurrencySymbol(item.detectedCurrencyCode);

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
                btnAccept.setText("✓ OK");
                btnUndoOrDismiss.setText("↶ Deshacer");

                btnAccept.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        db.updatePendingNotificationStatus(item.id, PendingNotificationItem.STATUS_ACCEPTED, item.linkedTransactionUuid);
                        invalidationBus.invalidate(DomainInvalidationBus.Domain.DASHBOARD);
                    }
                });

                btnEdit.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        showAddTransactionDialog(
                                Transaction.TYPE_EXPENSE,
                                "✎ Editar Captura Automática",
                                "Al guardar se actualizará el movimiento capturado y se recordará tu preferencia.",
                                item.merchantHint,
                                item.suggestedCategory,
                                item.suggestedAccountId,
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
                                        invalidationBus.invalidateLedgerChange();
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
                        invalidationBus.invalidateLedgerChange();
                        Toast.makeText(MainActivity.this, "↶ Captura automática deshecha.", Toast.LENGTH_SHORT).show();
                    }
                });
            } else {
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
                                item.suggestedAccountId,
                                item.detectedAmountMinor,
                                item.detectedCurrencyCode,
                                item.sourceType,
                                false,
                                new TransactionSavedListener() {
                                    @Override
                                    public void onTransactionSaved(String newTxUuid) {
                                        db.updatePendingNotificationStatus(item.id, PendingNotificationItem.STATUS_ACCEPTED, newTxUuid);
                                        invalidationBus.invalidateLedgerChange();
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
                        invalidationBus.invalidate(DomainInvalidationBus.Domain.DASHBOARD);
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

        Long targetAcct = (item.suggestedAccountId != null && item.suggestedAccountId > 0)
                ? item.suggestedAccountId : db.getDefaultAssetAccount().id;
        String txUuid = UUID.randomUUID().toString();
        Transaction t = new Transaction(
                txUuid,
                Transaction.TYPE_EXPENSE,
                targetAcct,
                null,
                null,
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
        BudgetManager.checkCreditCardAlerts(this, targetAcct);
        if (financialPet != null) financialPet.onReconciliationHabitCompleted();
        invalidationBus.invalidateLedgerChange();
        Toast.makeText(this, "Movimiento confirmado y registrado.", Toast.LENGTH_SHORT).show();
    }

    private void renderRecentList(List<Transaction> recentList) {
        llRecentTransactions.removeAllViews();
        if (recentList == null || recentList.isEmpty()) {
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

        final String monthKey = sdf.format(currentSelectedCal.getTime());
        String displayMonth = displaySdf.format(currentSelectedCal.getTime());
        tvSelectedMonth.setText(displayMonth.substring(0, 1).toUpperCase(Locale.getDefault()) + displayMonth.substring(1));

        populateHistoryFilterSpinnersIfNeeded();

        TransactionFilterUtils.FilterCriteria criteria = new TransactionFilterUtils.FilterCriteria();
        criteria.monthYear = monthKey;
        if ("GOOGLE_WALLET".equals(currentFilterType)) {
            criteria.source = Transaction.SOURCE_WALLET;
        } else if (!"ALL".equals(currentFilterType)) {
            criteria.type = currentFilterType;
        }
        if (etHistorySearch != null) {
            criteria.searchQuery = etHistorySearch.getText().toString();
        }
        if (spHistoryAccount != null && spHistoryAccount.getSelectedItemPosition() > 0
                && spHistoryAccount.getSelectedItemPosition() <= historyFilterAccountIds.size()) {
            criteria.accountId = historyFilterAccountIds.get(spHistoryAccount.getSelectedItemPosition() - 1);
        }
        if (spHistoryCurrency != null && spHistoryCurrency.getSelectedItemPosition() > 0
                && spHistoryCurrency.getSelectedItemPosition() <= historyFilterCurrencyCodes.size()) {
            criteria.currencyCode = historyFilterCurrencyCodes.get(spHistoryCurrency.getSelectedItemPosition() - 1);
        }
        if (spHistorySort != null) {
            int spPos = spHistorySort.getSelectedItemPosition();
            if (spPos == 1) criteria.sortBy = TransactionFilterUtils.SORT_DATE_ASC;
            else if (spPos == 2) criteria.sortBy = TransactionFilterUtils.SORT_AMOUNT_DESC;
            else if (spPos == 3) criteria.sortBy = TransactionFilterUtils.SORT_AMOUNT_ASC;
            else criteria.sortBy = TransactionFilterUtils.SORT_DATE_DESC;
        }

        transactionsController.loadPageAsync(monthKey, criteria, historyPageLimit,
                new AsyncTaskDispatcher.Callback<TransactionsPageSnapshot>() {
                    @Override
                    public void onSuccess(TransactionsPageSnapshot snapshot) {
                        if (isFinishing() || snapshot == null) return;
                        renderTransactionsPage(snapshot);
                    }

                    @Override
                    public void onError(Exception error) {}
                });
    }

    private void renderTransactionsPage(TransactionsPageSnapshot snap) {
        CurrencyItem defCur = snap.defaultCurrency;
        if (defCur != null) {
            tvHistoryMonthIncome.setText(MoneyUtils.formatMoney(snap.monthIncomeMinor, defCur.scale, defCur.symbol));
            tvHistoryMonthExpense.setText(MoneyUtils.formatMoney(snap.monthExpenseMinor, defCur.scale, defCur.symbol));
            tvHistoryMonthNet.setText(MoneyUtils.formatMoney(snap.monthNetMinor, defCur.scale, defCur.symbol));
        }

        llHistoryTransactions.removeAllViews();
        if (snap.visibleTransactions.isEmpty()) {
            TextView emptyTv = new TextView(this);
            emptyTv.setText("No hay movimientos que coincidan con los filtros seleccionados.");
            emptyTv.setPadding(30, 40, 30, 40);
            emptyTv.setTextColor(getThemeColor(R.color.text_secondary));
            emptyTv.setGravity(android.view.Gravity.CENTER);
            llHistoryTransactions.addView(emptyTv);
            return;
        }

        int groupHeaderColor = getThemeColor(R.color.text_secondary);
        LayoutInflater inflater = LayoutInflater.from(this);

        for (TransactionsPageSnapshot.DateGroup group : snap.dateGroups) {
            TextView tvHeader = new TextView(this);
            StringBuilder hdr = new StringBuilder(group.dateIso);
            hdr.append("  •  ").append(group.items.size()).append(group.items.size() == 1 ? " mov." : " movs.");
            if (defCur != null) {
                if (group.dayExpenseBaseMinor > 0) {
                    hdr.append("  •  -").append(MoneyUtils.formatMoney(group.dayExpenseBaseMinor, defCur.scale, defCur.symbol));
                }
                if (group.dayIncomeBaseMinor > 0) {
                    hdr.append("  •  +").append(MoneyUtils.formatMoney(group.dayIncomeBaseMinor, defCur.scale, defCur.symbol));
                }
            }
            tvHeader.setText(hdr.toString());
            tvHeader.setTextSize(11);
            tvHeader.setTypeface(null, android.graphics.Typeface.BOLD);
            tvHeader.setTextColor(groupHeaderColor);
            tvHeader.setPadding(8, 16, 8, 6);
            llHistoryTransactions.addView(tvHeader);

            for (final Transaction t : group.items) {
                View itemView = inflater.inflate(R.layout.item_transaction, llHistoryTransactions, false);
                bindTransactionView(itemView, t);
                llHistoryTransactions.addView(itemView);
            }
        }

        if (snap.hasMore) {
            int remaining = snap.totalFilteredCount - snap.visibleTransactions.size();
            Button btnLoadMore = new Button(this);
            btnLoadMore.setText("Cargar más movimientos (mostrando "
                    + snap.visibleTransactions.size() + " de " + snap.totalFilteredCount
                    + ", quedan " + remaining + ")");
            btnLoadMore.setTextSize(12);
            btnLoadMore.setTextColor(Color.WHITE);
            btnLoadMore.setBackgroundResource(R.drawable.bg_button_primary);
            btnLoadMore.setMinHeight((int) (48 * getResources().getDisplayMetrics().density));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 14, 0, 12);
            btnLoadMore.setLayoutParams(lp);
            btnLoadMore.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    historyPageLimit += TransactionsPageSnapshot.DEFAULT_PAGE_SIZE;
                    refreshHistoryView();
                }
            });
            llHistoryTransactions.addView(btnLoadMore);
        }
    }

    // -------------------- CATEGORIES TAB --------------------

    private void refreshCategoriesView() {
        refreshAnalyticsTrend();
        int inactiveCatText = getThemeColor(R.color.text_primary);
        btnCatPeriodMonth.setBackgroundResource(catFilterByMonth ? R.drawable.bg_button_primary : R.drawable.bg_card);
        btnCatPeriodMonth.setTextColor(catFilterByMonth ? Color.WHITE : inactiveCatText);
        btnCatPeriodAll.setBackgroundResource(!catFilterByMonth ? R.drawable.bg_button_primary : R.drawable.bg_card);
        btnCatPeriodAll.setTextColor(!catFilterByMonth ? Color.WHITE : inactiveCatText);
        llCatMonthSelector.setVisibility(catFilterByMonth ? View.VISIBLE : View.GONE);

        boolean isExpense = Transaction.TYPE_EXPENSE.equals(catCurrentType);
        btnCatTypeExpense.setBackgroundResource(isExpense ? R.drawable.bg_button_expense : R.drawable.bg_card);
        btnCatTypeExpense.setTextColor(isExpense ? Color.WHITE : inactiveCatText);
        btnCatTypeIncome.setBackgroundResource(!isExpense ? R.drawable.bg_button_income : R.drawable.bg_card);
        btnCatTypeIncome.setTextColor(!isExpense ? Color.WHITE : inactiveCatText);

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
        tvCatGrandTotal.setTextColor(getThemeColor(isExpense ? R.color.expense_dark : R.color.income_dark));

        llCategoriesList.removeAllViews();
        if (summaries.isEmpty()) {
            TextView emptyTv = new TextView(this);
            emptyTv.setText(isExpense
                    ? "No hay gastos registrados en este periodo."
                    : "No hay ingresos registrados en este periodo.");
            emptyTv.setPadding(30, 40, 30, 40);
            emptyTv.setTextColor(getThemeColor(R.color.text_secondary));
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
            tvTotal.setTextColor(getThemeColor(isExpense ? R.color.expense_dark : R.color.income_dark));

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
        if (backupCoordinator == null) return;
        backupCoordinator.loadBackupSummaryAsync(new AsyncTaskDispatcher.Callback<BackupCoordinator.BackupViewSummary>() {
            @Override
            public void onSuccess(BackupCoordinator.BackupViewSummary res) {
                if (isFinishing() || res == null || res.stats == null) return;
                DatabaseHelper.BackupStats s = res.stats;
                tvBackupSummaryStats.setText("Datos actuales listos para respaldar: " +
                        s.transactionsCount + " movimientos (" + s.transfersCount + " transferencias), " +
                        s.accountsCount + " cuentas/tarjetas, " +
                        s.categoriesCount + " categorías, " +
                        s.merchantRulesCount + " reglas de comercio, " +
                        s.fixedCount + " fijos, " +
                        s.remindersCount + " recordatorios y " +
                        s.currenciesCount + " monedas (esquema v" + BackupManager.CURRENT_SCHEMA_VERSION + ").");

                if (btnRevertLastRestore != null) {
                    btnRevertLastRestore.setVisibility(res.hasPreRestoreSnapshot ? View.VISIBLE : View.GONE);
                }
                if (tvLocalSnapshotsInfo != null) {
                    tvLocalSnapshotsInfo.setText("Copias previas automáticas en almacenamiento privado local (sin cifrar, retención máx. "
                            + AtomicSnapshotStore.MAX_RETENTION_COPIES + "): " + res.localSnapshotCount
                            + " copia(s) guardada(s).");
                }
                if (btnClearLocalSnapshots != null) {
                    btnClearLocalSnapshots.setVisibility(res.localSnapshotCount > 0 ? View.VISIBLE : View.GONE);
                }
                cachedCloudSafHistory = res.cloudSafHistory != null
                        ? new ArrayList<>(res.cloudSafHistory) : new ArrayList<CloudSafBackupPolicy.CloudBackupRecord>();
                if (tvCloudSafLastBackup != null) {
                    tvCloudSafLastBackup.setText(res.lastCloudSafBackupAt != null && !res.lastCloudSafBackupAt.isEmpty()
                            ? ("✅ Última copia .argonbackup confirmada: " + res.lastCloudSafBackupAt
                                + " (" + cachedCloudSafHistory.size() + " registro(s) en historial)")
                            : "Última copia .argonbackup confirmada: Ninguna todavía");
                }
                if (btnCloudSafHistory != null) {
                    btnCloudSafHistory.setVisibility(cachedCloudSafHistory.isEmpty() ? View.GONE : View.VISIBLE);
                }
            }

            @Override
            public void onError(Exception error) {}
        });
    }

    private void startExportCloudSafBackup() {
        if (etCloudSafPassword == null) return;
        char[] pwd = etCloudSafPassword.getText().toString().toCharArray();
        try {
            CloudSafBackupPolicy.validateCloudExportPassword(pwd);
        } catch (IllegalArgumentException e) {
            etCloudSafPassword.setError(e.getMessage());
            etCloudSafPassword.requestFocus();
            return;
        } finally {
            Arrays.fill(pwd, '\0');
        }

        try {
            String compact = new SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(new Date());
            String fileName = CloudSafBackupPolicy.suggestCloudBackupFilename(compact);
            Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("application/octet-stream");
            intent.putExtra(Intent.EXTRA_TITLE, fileName);
            startActivityForResult(intent, REQ_EXPORT_CLOUD_SAF_BACKUP);
        } catch (Exception e) {
            tvBackupStatus.setText("❌ No hay un proveedor de documentos compatible disponible: " + e.getMessage());
            Toast.makeText(this, "No se encontró selector SAF disponible en este dispositivo.", Toast.LENGTH_LONG).show();
        }
    }

    private void showCloudSafHistoryDialog() {
        StringBuilder sb = new StringBuilder();
        sb.append("Últimas copias .argonbackup verificadas (máx. ")
          .append(CloudSafBackupPolicy.MAX_HISTORY_RECORDS)
          .append(" registros locales; Argon nunca borra archivos en tu nube):\n\n");
        for (CloudSafBackupPolicy.CloudBackupRecord r : cachedCloudSafHistory) {
            sb.append("• ").append(r.timestamp)
              .append("\n  Archivo: ").append(r.fileName)
              .append(" (").append(r.bytes).append(" bytes • cifrado v").append(r.cryptoVersion).append(")\n\n");
        }
        new AlertDialog.Builder(this)
                .setTitle("☁️ Historial de Copias Confirmadas")
                .setMessage(sb.toString().trim())
                .setPositiveButton("Cerrar", null)
                .show();
    }

    private char[] getOptionalExportPasswordOrValidate() {
        if (!cbEncryptBackup.isChecked()) {
            return null;
        }
        String pwd = etBackupPassword.getText().toString();
        if (pwd.length() < BackupCrypto.MIN_NEW_PASSWORD_LENGTH) {
            etBackupPassword.setError("Usa al menos " + BackupCrypto.MIN_NEW_PASSWORD_LENGTH
                    + " caracteres para cifrar nuevos respaldos (AES-256-GCM + PBKDF2 v2).");
            return new char[0]; // Sentinel indicating validation error
        }
        return pwd.toCharArray();
    }

    private void startExportBackupFile() {
        char[] pwd = getOptionalExportPasswordOrValidate();
        if (pwd != null && pwd.length == 0) return;
        boolean encrypted = (pwd != null);
        if (pwd != null) Arrays.fill(pwd, '\0');

        try {
            SimpleDateFormat sdf = new SimpleDateFormat("yyyyMMdd_HHmm", Locale.US);
            String suffix = encrypted ? "_cifrado.json" : ".json";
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

    private void executeShareIntent(final char[] pwd) {
        final boolean encrypted = (pwd != null && pwd.length > 0);
        tvBackupStatus.setText(encrypted ? "⏳ Cifrando respaldo con AES-256-GCM (PBKDF2 v2)..." : "⏳ Generando respaldo...");
        boolean scheduled = backupCoordinator.createBackupJsonAsync(pwd, new AsyncTaskDispatcher.Callback<String>() {
            @Override
            public void onSuccess(String json) {
                if (isFinishing()) return;
                if (encrypted && etBackupPassword != null) etBackupPassword.setText("");
                Intent shareIntent = new Intent(Intent.ACTION_SEND);
                shareIntent.setType("application/json");
                shareIntent.putExtra(Intent.EXTRA_SUBJECT, encrypted
                        ? "Respaldo Cifrado Control de gastos (.json)"
                        : "Respaldo Control de gastos (.json)");
                shareIntent.putExtra(Intent.EXTRA_TEXT, json);
                startActivity(Intent.createChooser(shareIntent, "Enviar respaldo"));

                tvBackupStatus.setText("✅ Respaldo generado (" + (encrypted ? "cifrado AES-256-GCM v2" : "sin cifrar")
                        + ") sin exponer en el portapapeles.");
            }

            @Override
            public void onError(Exception e) {
                if (isFinishing()) return;
                tvBackupStatus.setText("❌ Error al preparar respaldo: " + e.getMessage());
                Toast.makeText(MainActivity.this, "Error al preparar respaldo: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        });
        if (pwd != null) Arrays.fill(pwd, '\0');
        if (!scheduled) {
            Toast.makeText(this, "Ya hay una operación de respaldo en curso...", Toast.LENGTH_SHORT).show();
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
        tv.setText("🔐 Este respaldo está cifrado con AES-256-GCM (compatible con v1 y v2). Ingresa su contraseña:");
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
        final int selectedMode = rbRestoreReplace.isChecked() ? BackupManager.MODE_REPLACE : BackupManager.MODE_MERGE;
        tvBackupStatus.setText("⏳ Validando integridad del respaldo...");
        boolean scheduled = backupCoordinator.decryptAndValidateAsync(rawContent, password,
                new AsyncTaskDispatcher.Callback<BackupManager.ValidatedBackupPlan>() {
                    @Override
                    public void onSuccess(BackupManager.ValidatedBackupPlan plan) {
                        if (isFinishing()) return;
                        tvBackupStatus.setText("📋 Vista previa lista. Ningún dato se ha modificado aún.");
                        showBackupPreviewConfirmationDialog(plan, selectedMode);
                    }

                    @Override
                    public void onError(Exception e) {
                        if (isFinishing()) return;
                        tvBackupStatus.setText("❌ Validación rechazada (ningún dato fue modificado): " + e.getMessage());
                        Toast.makeText(MainActivity.this, "Respaldo rechazado: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    }
                });
        if (password != null) Arrays.fill(password, '\0');
        if (!scheduled) {
            Toast.makeText(this, "Ya hay una validación en curso...", Toast.LENGTH_SHORT).show();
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
               .append("• Cuentas y tarjetas: ").append(plan.accounts.size()).append("\n")
               .append("• Categorías: ").append(plan.categories.size()).append("\n")
               .append("• Transferencias propias: ").append(plan.transfers.size()).append("\n")
               .append("• Reglas de comercios: ").append(plan.merchantRules.size()).append("\n")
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
                   .append("\n(Se creará y verificará una copia previa atómica local; si falla, la restauración se aborta sin modificar datos).");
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
            cbConfirmEmptyReplace.setTextColor(getThemeColor(R.color.expense_dark));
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
                                final boolean skipLegacy = mode == BackupManager.MODE_MERGE
                                        && plan.possibleLegacyMatchesCount > 0
                                        && cbSkipLegacyMatches.isChecked();
                                tvBackupStatus.setText("⏳ Creando copia previa atómica y restaurando...");
                                backupCoordinator.executeRestoreAsync(plan, mode, skipLegacy, true,
                                        new AsyncTaskDispatcher.Callback<String>() {
                                            @Override
                                            public void onSuccess(String msg) {
                                                if (isFinishing()) return;
                                                invalidationBus.invalidateAll();
                                                tvBackupStatus.setText("✅ " + msg);
                                                Toast.makeText(MainActivity.this, msg, Toast.LENGTH_LONG).show();
                                            }

                                            @Override
                                            public void onError(Exception e) {
                                                if (isFinishing()) return;
                                                tvBackupStatus.setText("❌ Fallo revertido atómicamente: " + e.getMessage());
                                                Toast.makeText(MainActivity.this, "Error revertido sin daños: " + e.getMessage(), Toast.LENGTH_LONG).show();
                                            }
                                        });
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
                        tvBackupStatus.setText("⏳ Recuperando estado previo...");
                        backupCoordinator.revertLastRestoreAsync(new AsyncTaskDispatcher.Callback<String>() {
                            @Override
                            public void onSuccess(String res) {
                                if (isFinishing()) return;
                                invalidationBus.invalidateAll();
                                tvBackupStatus.setText("⏪ Estado previo recuperado: " + res);
                                Toast.makeText(MainActivity.this, "Estado previo recuperado con éxito.", Toast.LENGTH_LONG).show();
                            }

                            @Override
                            public void onError(Exception e) {
                                if (isFinishing()) return;
                                tvBackupStatus.setText("❌ No se pudo revertir: " + e.getMessage());
                                Toast.makeText(MainActivity.this, "No se pudo revertir: " + e.getMessage(), Toast.LENGTH_LONG).show();
                            }
                        });
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void confirmClearLocalSnapshots() {
        new AlertDialog.Builder(this)
                .setTitle("🧹 Eliminar copias previas locales")
                .setMessage("Esto eliminará las copias previas sin cifrar guardadas en el almacenamiento privado de Argon. Tus datos actuales no cambiarán, pero no podrás revertir una restauración anterior.")
                .setPositiveButton("Eliminar copias", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        backupCoordinator.clearLocalSnapshotsAsync(new AsyncTaskDispatcher.Callback<Boolean>() {
                            @Override
                            public void onSuccess(Boolean ok) {
                                if (isFinishing()) return;
                                refreshBackupView();
                                tvBackupStatus.setText("🧹 Copias previas locales eliminadas.");
                                Toast.makeText(MainActivity.this, "Copias previas eliminadas.", Toast.LENGTH_SHORT).show();
                            }

                            @Override
                            public void onError(Exception e) {
                                if (isFinishing()) return;
                                Toast.makeText(MainActivity.this, "Error: " + e.getMessage(), Toast.LENGTH_LONG).show();
                            }
                        });
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == AppLockManager.REQ_CONFIRM_DEVICE_CREDENTIAL) {
            if (resultCode == Activity.RESULT_OK) {
                appLockManager.markUnlocked();
                updateWalletPermissionBadge();
                if (invalidationBus != null) {
                    invalidationBus.invalidate(DomainInvalidationBus.Domain.DASHBOARD, DomainInvalidationBus.Domain.PET);
                }
            } else {
                appLockManager.markCredentialCancelled();
                finish();
            }
            return;
        }
        if (resultCode != Activity.RESULT_OK || data == null || data.getData() == null) {
            if (requestCode == REQ_EXPORT_CLOUD_SAF_BACKUP || requestCode == REQ_IMPORT_BACKUP_FILE
                    || requestCode == REQ_EXPORT_BACKUP_FILE || requestCode == REQ_IMPORT_CSV_FILE) {
                if (tvBackupStatus != null) {
                    tvBackupStatus.setText("ℹ️ Operación cancelada por el usuario. Tus datos no fueron modificados.");
                }
            }
            return;
        }

        Uri uri = data.getData();

        if (requestCode == REQ_IMPORT_CSV_FILE) {
            if (tvBackupStatus != null) tvBackupStatus.setText("⏳ Analizando archivo CSV (vista previa y deduplicación)...");
            backupCoordinator.readBackupFromUriAsync(uri, new AsyncTaskDispatcher.Callback<String>() {
                @Override
                public void onSuccess(String csvContent) {
                    if (isFinishing()) return;
                    validateAndPreviewCsvImport(csvContent);
                }

                @Override
                public void onError(Exception e) {
                    if (isFinishing()) return;
                    if (tvBackupStatus != null) tvBackupStatus.setText("❌ Error al leer CSV: " + e.getMessage());
                    Toast.makeText(MainActivity.this, "Error al leer CSV: " + e.getMessage(), Toast.LENGTH_LONG).show();
                }
            });
            return;
        }

        if (requestCode == REQ_EXPORT_CLOUD_SAF_BACKUP) {
            char[] pwd = etCloudSafPassword != null ? etCloudSafPassword.getText().toString().toCharArray() : new char[0];
            try {
                CloudSafBackupPolicy.validateCloudExportPassword(pwd);
            } catch (IllegalArgumentException e) {
                if (etCloudSafPassword != null) etCloudSafPassword.setError(e.getMessage());
                Arrays.fill(pwd, '\0');
                return;
            }
            tvBackupStatus.setText("⏳ Cifrando (.argonbackup v2) y verificando lectura en proveedor...");
            backupCoordinator.exportEncryptedCloudSafAsync(uri, pwd,
                    new AsyncTaskDispatcher.Callback<BackupCoordinator.CloudSafExportResult>() {
                        @Override
                        public void onSuccess(BackupCoordinator.CloudSafExportResult res) {
                            if (isFinishing() || res == null) return;
                            if (etCloudSafPassword != null) etCloudSafPassword.setText("");
                            refreshBackupView();
                            tvBackupStatus.setText("✅ Copia .argonbackup verificada (" + res.fileName
                                    + " • " + res.writtenBytes + " bytes • " + res.timestamp + ")");
                            Toast.makeText(MainActivity.this,
                                    "☁️ Copia cifrada .argonbackup verificada con éxito.", Toast.LENGTH_LONG).show();
                        }

                        @Override
                        public void onError(Exception e) {
                            if (isFinishing()) return;
                            tvBackupStatus.setText("❌ " + e.getMessage());
                            Toast.makeText(MainActivity.this, e.getMessage(), Toast.LENGTH_LONG).show();
                        }
                    });
            Arrays.fill(pwd, '\0');
        } else if (requestCode == REQ_EXPORT_BACKUP_FILE) {
            char[] pwd = getOptionalExportPasswordOrValidate();
            if (pwd != null && pwd.length == 0) return;
            tvBackupStatus.setText(pwd != null ? "⏳ Cifrando y guardando respaldo..." : "⏳ Guardando respaldo...");
            backupCoordinator.exportBackupToUriAsync(uri, pwd, new AsyncTaskDispatcher.Callback<Boolean>() {
                @Override
                public void onSuccess(Boolean encrypted) {
                    if (isFinishing()) return;
                    etBackupPassword.setText("");
                    tvBackupStatus.setText("✅ Respaldo guardado (" + (Boolean.TRUE.equals(encrypted) ? "Cifrado AES-256-GCM v2" : "JSON sin cifrar")
                            + " • " + DatabaseHelper.getCurrentDateTime() + ")");
                    Toast.makeText(MainActivity.this, "¡Archivo de respaldo guardado con éxito!", Toast.LENGTH_LONG).show();
                }

                @Override
                public void onError(Exception e) {
                    if (isFinishing()) return;
                    tvBackupStatus.setText("❌ Error al guardar archivo: " + e.getMessage());
                    Toast.makeText(MainActivity.this, "Error al guardar el archivo: " + e.getMessage(), Toast.LENGTH_LONG).show();
                }
            });
            if (pwd != null) Arrays.fill(pwd, '\0');
        } else if (requestCode == REQ_EXPORT_CSV_FILE) {
            if (tvBackupStatus != null) tvBackupStatus.setText("⏳ Exportando CSV UTF-8...");
            backupCoordinator.exportCsvToUriAsync(uri, new AsyncTaskDispatcher.Callback<Integer>() {
                @Override
                public void onSuccess(Integer count) {
                    if (isFinishing()) return;
                    if (tvBackupStatus != null) {
                        tvBackupStatus.setText("✅ CSV UTF-8 exportado (" + count + " movimientos • " + DatabaseHelper.getCurrentDateTime() + ")");
                    }
                    Toast.makeText(MainActivity.this, "¡Archivo CSV exportado con éxito!", Toast.LENGTH_LONG).show();
                }

                @Override
                public void onError(Exception e) {
                    if (isFinishing()) return;
                    if (tvBackupStatus != null) {
                        tvBackupStatus.setText("❌ Error al exportar CSV: " + e.getMessage());
                    }
                    Toast.makeText(MainActivity.this, "Error al exportar CSV: " + e.getMessage(), Toast.LENGTH_LONG).show();
                }
            });
        } else if (requestCode == REQ_IMPORT_BACKUP_FILE) {
            tvBackupStatus.setText("⏳ Leyendo archivo de respaldo...");
            backupCoordinator.readBackupFromUriAsync(uri, new AsyncTaskDispatcher.Callback<String>() {
                @Override
                public void onSuccess(String content) {
                    if (isFinishing()) return;
                    handleRawBackupInputForPreview(content);
                }

                @Override
                public void onError(Exception e) {
                    if (isFinishing()) return;
                    tvBackupStatus.setText("❌ Error al leer archivo (datos intactos): " + e.getMessage());
                    Toast.makeText(MainActivity.this, "No se pudo importar: " + e.getMessage(), Toast.LENGTH_LONG).show();
                }
            });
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
        Button btnEdit = (Button) view.findViewById(R.id.btnEditItem);
        Button btnDelete = (Button) view.findViewById(R.id.btnDeleteItem);

        boolean isTransferOut = Transaction.TYPE_TRANSFER_OUT.equals(t.type);
        boolean isTransferIn = Transaction.TYPE_TRANSFER_IN.equals(t.type);
        boolean isTransfer = isTransferOut || isTransferIn;
        boolean isExpense = Transaction.TYPE_EXPENSE.equals(t.type);
        boolean isOutflow = isExpense || isTransferOut;
        String txSym = db.getCurrencySymbol(t.currencyCode);

        tvTitle.setText(t.description != null && !t.description.isEmpty() ? t.description : "Sin concepto");
        String catDisplay = t.category != null ? t.category : "General";
        if (t.accountName != null && !t.accountName.isEmpty()) {
            catDisplay = t.accountName + " • " + catDisplay;
        }
        tvCategory.setText(catDisplay);
        tvDate.setText(t.date != null ? t.date : "");

        tvAmount.setText(MoneyUtils.formatSignedMoneyWithCode(
                t.originalAmountMinor, t.currencyScale, txSym, t.currencyCode, isOutflow));

        if (isTransfer) {
            tvIcon.setText("⇄");
            tvIcon.setContentDescription(isTransferOut ? "Transferencia de salida" : "Transferencia de entrada");
            tvIcon.setBackgroundResource(R.drawable.bg_button_primary);
            tvAmount.setTextColor(getThemeColor(isTransferOut ? R.color.primary_dark : R.color.info_dark));
        } else if (isExpense) {
            tvIcon.setText("▼");
            tvIcon.setContentDescription("Gasto");
            tvIcon.setBackgroundResource(R.drawable.bg_button_expense);
            tvAmount.setTextColor(getThemeColor(R.color.expense_dark));
        } else {
            tvIcon.setText("▲");
            tvIcon.setContentDescription("Ingreso");
            tvIcon.setBackgroundResource(R.drawable.bg_button_income);
            tvAmount.setTextColor(getThemeColor(R.color.income_dark));
        }

        if (tvConverted != null) {
            if (!t.baseCurrencyCode.equalsIgnoreCase(t.currencyCode)) {
                String baseSym = db.getCurrencySymbol(t.baseCurrencyCode);
                tvConverted.setVisibility(View.VISIBLE);
                tvConverted.setText("≈ " + MoneyUtils.formatSignedMoneyWithCode(
                        t.baseAmountMinor, t.baseCurrencyScale, baseSym, t.baseCurrencyCode, isOutflow));
            } else {
                tvConverted.setVisibility(View.GONE);
            }
        }

        if (!isTransfer) {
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
            } else if ("TRANSFER_FEE".equals(t.source)) {
                tvIcon.setText("🏦");
                tvIcon.setBackgroundResource(R.drawable.bg_button_expense);
            }
        }

        final boolean hasLinkedTransfer = (t.transferId != null && t.transferId > 0);
        if (btnEdit != null) {
            btnEdit.setVisibility(View.VISIBLE);
            btnEdit.setContentDescription(hasLinkedTransfer
                    ? "Editar transferencia " + (t.description != null ? t.description : "")
                    : "Editar movimiento " + (t.description != null ? t.description : ""));
            btnEdit.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (hasLinkedTransfer) {
                        showTransferDialog(t.transferId, null);
                    } else {
                        showEditTransactionDialog(t);
                    }
                }
            });
        }
        btnDelete.setContentDescription(hasLinkedTransfer
                ? "Anular transferencia " + (t.description != null ? t.description : "")
                : "Eliminar movimiento " + (t.description != null ? t.description : ""));

        btnDelete.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String dlgTitle = hasLinkedTransfer ? "Anular Transferencia Vinculada" : "Eliminar Movimiento";
                String dlgMsg = hasLinkedTransfer
                        ? "¿Deseas anular \"" + t.description + "\"?\n\nSe eliminarán atómicamente ambos lados de la transferencia (salida y entrada) y su comisión asociada para mantener cuadradas tus cuentas."
                        : "¿Deseas eliminar \"" + t.description + "\"?";

                                new AlertDialog.Builder(MainActivity.this)
                        .setTitle(dlgTitle)
                        .setMessage(dlgMsg)
                        .setPositiveButton(hasLinkedTransfer ? "Anular ambos lados" : "Eliminar", new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                if (!hasLinkedTransfer) {
                                    lastDeletedTransaction = t;
                                    if (llUndoDeleteBanner != null && tvUndoDeleteText != null) {
                                        tvUndoDeleteText.setText("Eliminado: " + (t.description != null && !t.description.isEmpty() ? t.description : t.category));
                                        llUndoDeleteBanner.setVisibility(View.VISIBLE);
                                    }
                                }
                                db.deleteTransaction(t.id);
                                invalidationBus.invalidateLedgerChange();
                                Toast.makeText(MainActivity.this,
                                        hasLinkedTransfer ? "Transferencia anulada en ambas cuentas" : "Movimiento eliminado (puedes pulsar Deshacer)",
                                        Toast.LENGTH_SHORT).show();
                            }
                        })
                        .setNegativeButton("Cancelar", null)
                        .show();
            }
        });
    }

    /**
     * Phase 7: Edits an existing non-transfer transaction atomically while preserving its UUID,
     * historical date/month, and explicit form decimal convention.
     */
    private void showEditTransactionDialog(final Transaction existing) {
        if (existing == null || existing.id <= 0) return;
        final MoneyUtils.DecimalConvention activeConv = getActiveDecimalConvention();

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(40, 24, 40, 12);

        TextView tvInfo = new TextView(this);
        tvInfo.setText("Fecha original: " + (existing.date != null ? existing.date : "")
                + " • Moneda: " + existing.currencyCode);
        tvInfo.setTextSize(11);
        tvInfo.setTextColor(getThemeColor(R.color.text_secondary));
        layout.addView(tvInfo);

        final RadioGroup rgType = new RadioGroup(this);
        rgType.setOrientation(RadioGroup.HORIZONTAL);
        final RadioButton rbExp = new RadioButton(this);
        rbExp.setText("Gasto");
        final RadioButton rbInc = new RadioButton(this);
        rbInc.setText("Ingreso");
        rgType.addView(rbExp);
        rgType.addView(rbInc);
        if (Transaction.TYPE_INCOME.equals(existing.type)) rbInc.setChecked(true);
        else rbExp.setChecked(true);
        layout.addView(rgType);

        final EditText etAmt = new EditText(this);
        etAmt.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        etAmt.setHint("Monto (" + existing.currencyCode + ", ej. "
                + MoneyUtils.formatExampleForConvention(activeConv, existing.currencyScale) + ")");
        configureAmountEditText(etAmt, existing.currencyScale, false);
        etAmt.setText(MoneyUtils.formatMinorForFormInput(existing.originalAmountMinor, existing.currencyScale, activeConv));
        layout.addView(etAmt);

        final EditText etDesc = new EditText(this);
        etDesc.setHint("Concepto o comercio");
        etDesc.setText(existing.description != null ? existing.description : "");
        layout.addView(etDesc);

        final EditText etCat = new EditText(this);
        etCat.setHint("Categoría");
        etCat.setText(existing.category != null ? existing.category : "General");
        layout.addView(etCat);

        final List<AccountItem> accounts = db.getAllAccounts(false);
        final Spinner spAcct = new Spinner(this);
        ArrayAdapter<AccountItem> acctAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, accounts);
        acctAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spAcct.setAdapter(acctAdapter);
        for (int i = 0; i < accounts.size(); i++) {
            if (existing.accountId != null && accounts.get(i).id == existing.accountId) {
                spAcct.setSelection(i);
                break;
            }
        }
        layout.addView(spAcct);

        new AlertDialog.Builder(this)
                .setTitle("✎ Editar Movimiento")
                .setView(layout)
                .setPositiveButton("Guardar cambios", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        long newOrigMinor;
                        try {
                            newOrigMinor = MoneyUtils.parseFormPositiveMajorToMinor(
                                    etAmt.getText().toString(), existing.currencyScale, activeConv);
                        } catch (Exception e) {
                            Toast.makeText(MainActivity.this, "Monto inválido: " + e.getMessage(), Toast.LENGTH_LONG).show();
                            return;
                        }

                        BigDecimal rate;
                        try {
                            rate = MoneyUtils.parsePositiveRate(existing.exchangeRateDecimal);
                        } catch (Exception e) {
                            rate = BigDecimal.ONE;
                        }
                        long newBaseMinor = existing.currencyCode.equalsIgnoreCase(existing.baseCurrencyCode)
                                ? newOrigMinor
                                : MoneyUtils.convertMinor(newOrigMinor, existing.currencyScale, rate, existing.baseCurrencyScale);

                        existing.type = rbInc.isChecked() ? Transaction.TYPE_INCOME : Transaction.TYPE_EXPENSE;
                        existing.originalAmountMinor = newOrigMinor;
                        existing.baseAmountMinor = newBaseMinor;
                        String desc = etDesc.getText().toString().trim();
                        existing.description = desc.isEmpty() ? "Sin concepto" : desc;
                        String cat = etCat.getText().toString().trim();
                        existing.category = cat.isEmpty() ? "General" : cat;
                        existing.categoryId = null; // Resolve categoryId cleanly on update
                        int pos = spAcct.getSelectedItemPosition();
                        if (pos >= 0 && pos < accounts.size()) {
                            existing.accountId = accounts.get(pos).id;
                        }

                        try {
                            repository.updateTransaction(existing);
                            BudgetManager.checkBudgetAndNotify(MainActivity.this);
                            invalidationBus.invalidateLedgerChange();
                            Toast.makeText(MainActivity.this, "Movimiento actualizado.", Toast.LENGTH_SHORT).show();
                        } catch (Exception e) {
                            Toast.makeText(MainActivity.this, "Error al actualizar: " + e.getMessage(), Toast.LENGTH_LONG).show();
                        }
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    // -------------------- RECURRING & REMINDERS TAB --------------------

    private void refreshRecurringView() {
        refreshProjectionSection();
        refreshSavingsGoalsSection();
        refreshFinancialCalendarSection();
        refreshCategoryBudgetsSection();
        llFixedList.removeAllViews();
        List<FixedTransaction> fixedList = db.getAllFixed();
        LayoutInflater inflater = LayoutInflater.from(this);

        if (fixedList.isEmpty()) {
            TextView emptyTv = new TextView(this);
            emptyTv.setText("No tienes gastos o ingresos fijos configurados.");
            emptyTv.setPadding(20, 20, 20, 20);
            emptyTv.setTextColor(getThemeColor(R.color.text_secondary));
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

                String acctSuffix = "";
                if (ft.accountId != null && ft.accountId > 0) {
                    AccountItem a = db.getAccountById(ft.accountId);
                    if (a != null) acctSuffix = " • " + a.name;
                }
                tvTitle.setText(ft.title + " • " + (ft.category != null ? ft.category : "Fijo") + acctSuffix);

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
                tvAmount.setTextColor(getThemeColor(isExpense ? R.color.expense_dark : R.color.income_dark));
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
            emptyTv.setTextColor(getThemeColor(R.color.text_secondary));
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
                    btnPaid.setBackgroundColor(getThemeColor(R.color.surface_secondary));
                    btnPaid.setTextColor(getThemeColor(R.color.text_secondary));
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
        if (tvWalletStatusBadge == null || btnEnableWalletPermission == null) return;
        if (hasAccess) {
            tvWalletStatusBadge.setText("Servicio Activo ✓");
            tvWalletStatusBadge.setBackgroundColor(getThemeColor(R.color.income));
            btnEnableWalletPermission.setText("Permiso Activo");
            btnEnableWalletPermission.setEnabled(false);
        } else {
            tvWalletStatusBadge.setText("Opcional / Desactivado");
            tvWalletStatusBadge.setBackgroundColor(getThemeColor(R.color.expense));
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
        showAddTransactionDialog(defaultType, null, null, null, null, null, 0L, null, "MANUAL", false, null);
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
        showAddTransactionDialog(
                defaultType, customTitle, customSubtitle, prefillDesc, prefillCategory,
                null, prefillAmountMinor, prefillCurrencyCode, sourceTag, isDailyBatchStep, savedListener);
    }

    private void showAddTransactionDialog(
            final String defaultType,
            final String customTitle,
            final String customSubtitle,
            final String prefillDesc,
            final String prefillCategory,
            final Long prefillAccountId,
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
        final RadioGroup rgType = (RadioGroup) dialogView.findViewById(R.id.rgTransactionType);
        final RadioButton rbExpense = (RadioButton) dialogView.findViewById(R.id.rbExpense);
        final RadioButton rbIncome = (RadioButton) dialogView.findViewById(R.id.rbIncome);
        final Spinner spAccount = (Spinner) dialogView.findViewById(R.id.spTransactionAccount);
        final Button btnQuickAddAccount = (Button) dialogView.findViewById(R.id.btnQuickAddAccount);
        final Spinner spCurrency = (Spinner) dialogView.findViewById(R.id.spTransactionCurrency);
        final Button btnQuickAddCurrency = (Button) dialogView.findViewById(R.id.btnQuickAddCurrency);
        final TextView tvAmountLabel = (TextView) dialogView.findViewById(R.id.tvAmountLabel);
        final EditText etAmount = (EditText) dialogView.findViewById(R.id.etAmount);
        final TextView tvConversionHint = (TextView) dialogView.findViewById(R.id.tvCurrencyConversionHint);
        final EditText etDescription = (EditText) dialogView.findViewById(R.id.etDescription);
        final Spinner spCategorySpinner = (Spinner) dialogView.findViewById(R.id.spTransactionCategorySpinner);
        final Button btnQuickAddCategory = (Button) dialogView.findViewById(R.id.btnQuickAddCategory);
        final EditText etCategory = (EditText) dialogView.findViewById(R.id.etCategory);
        final CheckBox cbRememberMerchant = (CheckBox) dialogView.findViewById(R.id.cbRememberMerchantRule);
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

        // Pre-apply local merchant rule if available
        MerchantRuleItem initialRule = (prefillDesc != null && !prefillDesc.isEmpty())
                ? db.findMatchingMerchantRule(prefillDesc) : null;
        String effectivePrefillCat = prefillCategory;
        Long effectivePrefillAcctId = prefillAccountId;
        if (initialRule != null) {
            if (effectivePrefillCat == null || effectivePrefillCat.isEmpty() || "General".equalsIgnoreCase(effectivePrefillCat)) {
                effectivePrefillCat = initialRule.targetCategory;
            }
            if (effectivePrefillAcctId == null && initialRule.targetAccountId != null) {
                effectivePrefillAcctId = initialRule.targetAccountId;
            }
        }
        if (effectivePrefillCat != null && !effectivePrefillCat.isEmpty()) {
            etCategory.setText(effectivePrefillCat);
        }

        // Pre-check local rule learning when confirming/editing from Review Tray
        if (cbRememberMerchant != null && savedListener != null && prefillDesc != null && !prefillDesc.trim().isEmpty()) {
            cbRememberMerchant.setChecked(true);
        }

        // 1. Accounts Spinner
        final List<AccountItem> accountList = new ArrayList<>();
        final ArrayAdapter<AccountItem> accountAdapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_item, accountList);
        accountAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spAccount.setAdapter(accountAdapter);

        List<AccountItem> activeAccts = db.getAllAccounts(false);
        if (activeAccts.isEmpty()) {
            activeAccts.add(db.getDefaultAssetAccount());
        }
        accountList.addAll(activeAccts);
        accountAdapter.notifyDataSetChanged();

        int initAcctIdx = 0;
        if (effectivePrefillAcctId != null && effectivePrefillAcctId > 0) {
            for (int i = 0; i < accountList.size(); i++) {
                if (accountList.get(i).id == effectivePrefillAcctId) {
                    initAcctIdx = i;
                    break;
                }
            }
        }
        spAccount.setSelection(initAcctIdx);

        // 2. Currencies Spinner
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

                AccountItem selAcct = (!accountList.isEmpty() && spAccount.getSelectedItemPosition() >= 0)
                        ? accountList.get(Math.min(spAccount.getSelectedItemPosition(), accountList.size() - 1)) : null;
                boolean isCardExpense = selAcct != null && selAcct.isCreditCard() && rbExpense.isChecked();
                MoneyUtils.DecimalConvention activeConv = getActiveDecimalConvention();
                String fmtEx = MoneyUtils.formatExampleForConvention(activeConv, sel.scale);
                tvAmountLabel.setText(isCardExpense
                        ? "MONTO (CARGO A TARJETA • " + sel.code + " " + sel.symbol + " • ej. " + fmtEx + ")"
                        : "MONTO (" + sel.code + " " + sel.symbol + " • ej. " + fmtEx + ")");
                etAmount.setHint("Ej. " + fmtEx);

                String amtStr = etAmount.getText().toString().trim();
                if (!defCur.code.equalsIgnoreCase(sel.code)) {
                    BigDecimal rate = sel.getRateBigDecimal();
                    try {
                        long origMinor = MoneyUtils.parseFormPositiveMajorToMinor(amtStr, sel.scale, activeConv);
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
                ? prefillCurrencyCode
                : (!accountList.isEmpty() ? accountList.get(initAcctIdx).currencyCode : db.getDefaultCurrency().code);
        int initScale = 2;
        for (int i = 0; i < currencyList.size(); i++) {
            if (currencyList.get(i).code.equalsIgnoreCase(wantedCode)) {
                spCurrency.setSelection(i);
                initScale = currencyList.get(i).scale;
                break;
            }
        }
        configureAmountEditText(etAmount, initScale, false);
        if (prefillAmountMinor > 0) {
            etAmount.setText(MoneyUtils.formatMinorForFormInput(prefillAmountMinor, initScale, getActiveDecimalConvention()));
        }
        updateConversionPreview.run();

        final boolean[] initialAccountBind = new boolean[]{true};
        spAccount.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (initialAccountBind[0]) {
                    initialAccountBind[0] = false;
                    updateConversionPreview.run();
                    return;
                }
                if (prefillCurrencyCode == null && position >= 0 && position < accountList.size()) {
                    String acctCur = accountList.get(position).currencyCode;
                    for (int i = 0; i < currencyList.size(); i++) {
                        if (currencyList.get(i).code.equalsIgnoreCase(acctCur)) {
                            spCurrency.setSelection(i);
                            break;
                        }
                    }
                }
                updateConversionPreview.run();
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });

        btnQuickAddAccount.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final int prevCount = accountList.size();
                showAddOrEditAccountDialog(null, new Runnable() {
                    @Override
                    public void run() {
                        accountList.clear();
                        accountList.addAll(db.getAllAccounts(false));
                        accountAdapter.notifyDataSetChanged();
                        if (accountList.size() > prevCount) {
                            spAccount.setSelection(accountList.size() - 1);
                        }
                        updateConversionPreview.run();
                    }
                });
            }
        });

        // 3. Categories Spinner + Custom Category
        final List<CategoryItem> categoryList = new ArrayList<>();
        final ArrayAdapter<CategoryItem> categoryAdapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_item, categoryList);
        categoryAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spCategorySpinner.setAdapter(categoryAdapter);
        final boolean[] suppressCatSpinner = new boolean[]{false};

        final Runnable reloadCategorySpinner = new Runnable() {
            @Override
            public void run() {
                suppressCatSpinner[0] = true;
                String currentTxType = rbIncome.isChecked() ? Transaction.TYPE_INCOME : Transaction.TYPE_EXPENSE;
                categoryList.clear();
                categoryList.addAll(db.getAllCategories(currentTxType, false));
                categoryAdapter.notifyDataSetChanged();

                String typedCat = etCategory.getText().toString().trim();
                int matchIdx = -1;
                for (int i = 0; i < categoryList.size(); i++) {
                    String disp = categoryList.get(i).getFullDisplayName();
                    if (disp.equalsIgnoreCase(typedCat) || categoryList.get(i).name.equalsIgnoreCase(typedCat)) {
                        matchIdx = i;
                        break;
                    }
                }
                if (matchIdx >= 0) {
                    spCategorySpinner.setSelection(matchIdx);
                }
                spCategorySpinner.post(new Runnable() {
                    @Override
                    public void run() {
                        suppressCatSpinner[0] = false;
                    }
                });
            }
        };
        reloadCategorySpinner.run();

        spCategorySpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (suppressCatSpinner[0]) return;
                if (position >= 0 && position < categoryList.size()) {
                    etCategory.setText(categoryList.get(position).getFullDisplayName());
                }
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });

        rgType.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(RadioGroup group, int checkedId) {
                reloadCategorySpinner.run();
                updateConversionPreview.run();
            }
        });

        btnQuickAddCategory.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final String curType = rbIncome.isChecked() ? Transaction.TYPE_INCOME : Transaction.TYPE_EXPENSE;
                showAddCategoryDialog(curType, new Runnable() {
                    @Override
                    public void run() {
                        List<CategoryItem> updated = db.getAllCategories(curType, false);
                        if (!updated.isEmpty()) {
                            etCategory.setText(updated.get(updated.size() - 1).getFullDisplayName());
                        }
                        reloadCategorySpinner.run();
                    }
                });
            }
        });

        // Live offline merchant rule suggestion while typing description
        etDescription.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                MerchantRuleItem rule = db.findMatchingMerchantRule(s != null ? s.toString() : "");
                if (rule != null) {
                    if (rule.targetCategory != null && !rule.targetCategory.isEmpty()) {
                        etCategory.setText(rule.targetCategory);
                        reloadCategorySpinner.run();
                    }
                    if (rule.targetAccountId != null && rule.targetAccountId > 0) {
                        for (int i = 0; i < accountList.size(); i++) {
                            if (accountList.get(i).id == rule.targetAccountId) {
                                spAccount.setSelection(i);
                                break;
                            }
                        }
                    }
                }
            }
            @Override public void afterTextChanged(Editable s) {}
        });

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
                AccountItem selAcct = db.getDefaultAssetAccount();
                int acctPos = spAccount.getSelectedItemPosition();
                if (acctPos >= 0 && acctPos < accountList.size()) {
                    selAcct = accountList.get(acctPos);
                }

                CurrencyItem selCur = db.getDefaultCurrency();
                int selPos = spCurrency.getSelectedItemPosition();
                if (selPos >= 0 && selPos < currencyList.size()) {
                    selCur = currencyList.get(selPos);
                }

                long origMinor;
                try {
                    origMinor = MoneyUtils.parseFormPositiveMajorToMinor(
                            etAmount.getText().toString(), selCur.scale, getActiveDecimalConvention());
                } catch (Exception e) {
                    etAmount.setError(e.getMessage());
                    return;
                }

                CurrencyItem baseCur = db.getDefaultCurrency();
                BigDecimal rate = baseCur.code.equalsIgnoreCase(selCur.code) ? BigDecimal.ONE : selCur.getRateBigDecimal();
                long baseMinor = MoneyUtils.convertMinor(origMinor, selCur.scale, rate, baseCur.scale);

                String type = rbIncome.isChecked() ? Transaction.TYPE_INCOME : Transaction.TYPE_EXPENSE;
                String rawDesc = etDescription.getText().toString().trim();
                String desc = rawDesc.isEmpty()
                        ? (type.equals(Transaction.TYPE_EXPENSE) ? "Gasto General" : "Ingreso General")
                        : rawDesc;
                String cat = etCategory.getText().toString().trim();
                if (cat.isEmpty()) cat = "General";

                Long matchedCatId = null;
                for (CategoryItem ci : categoryList) {
                    if (ci.getFullDisplayName().equalsIgnoreCase(cat) || ci.name.equalsIgnoreCase(cat)) {
                        matchedCatId = ci.id;
                        break;
                    }
                }

                boolean isFixed = cbIsFixed.isChecked();
                String currentMonth = DatabaseHelper.getCurrentMonthYear();
                String currentDateTime = DatabaseHelper.getCurrentDateTime();
                String txUuid = UUID.randomUUID().toString();

                Transaction t = new Transaction(
                        txUuid,
                        type,
                        selAcct.id,
                        matchedCatId,
                        null,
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

                if (cbRememberMerchant != null && cbRememberMerchant.isChecked() && !rawDesc.isEmpty()) {
                    db.upsertMerchantRule(rawDesc, cat, selAcct.id);
                }

                if (isFixed) {
                    int todayDay = Calendar.getInstance().get(Calendar.DAY_OF_MONTH);
                    FixedTransaction ft = new FixedTransaction(
                            desc, type, origMinor, selCur.code, selCur.scale, cat, todayDay, DatabaseHelper.getTodayDatePrefix());
                    ft.accountId = selAcct.id;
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
                    BudgetManager.checkCreditCardAlerts(MainActivity.this, selAcct.id);
                }

                if (savedListener != null) {
                    savedListener.onTransactionSaved(txUuid);
                }
                refreshAllData();
                dialog.dismiss();
                Toast.makeText(MainActivity.this,
                        "Guardado en " + selAcct.name + ": " + MoneyUtils.formatMoneyWithCode(origMinor, selCur.scale, selCur.symbol, selCur.code),
                        Toast.LENGTH_SHORT).show();

                if (isDailyBatchStep && !pendingDailyBatchTypes.isEmpty()) {
                    openNextDailyBatchItem();
                } else if (isDailyBatchStep && financialPet != null) {
                    financialPet.confirmDailyReview();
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
        final MoneyUtils.DecimalConvention activeConv = getActiveDecimalConvention();
        configureAmountEditText(etLimit, defCur.scale, false);
        long currentLimitMinor = db.getMonthlyExpenseLimitMinor();
        if (currentLimitMinor > 0) {
            etLimit.setText(MoneyUtils.formatMinorForFormInput(currentLimitMinor, defCur.scale, activeConv));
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
                        limitMinor = MoneyUtils.parseFormNonNegativeMajorToMinor(limitStr, defCur.scale, activeConv);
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
        final Spinner spFixedAccount = (Spinner) dialogView.findViewById(R.id.spFixedAccount);
        final Spinner spFixedCurrency = (Spinner) dialogView.findViewById(R.id.spFixedCurrency);
        final EditText etAmount = (EditText) dialogView.findViewById(R.id.etFixedAmount);
        final EditText etDay = (EditText) dialogView.findViewById(R.id.etFixedDay);
        Button btnCancel = (Button) dialogView.findViewById(R.id.btnCancelFixed);
        Button btnSave = (Button) dialogView.findViewById(R.id.btnSaveFixed);

        final List<AccountItem> accountList = new ArrayList<>(db.getAllAccounts(false));
        if (accountList.isEmpty()) {
            accountList.add(db.getDefaultAssetAccount());
        }
        if (existing != null && existing.accountId != null && existing.accountId > 0) {
            boolean found = false;
            for (AccountItem a : accountList) {
                if (a.id == existing.accountId) { found = true; break; }
            }
            if (!found) {
                AccountItem archivedAcct = db.getAccountById(existing.accountId);
                if (archivedAcct != null) accountList.add(archivedAcct);
            }
        }
        ArrayAdapter<AccountItem> acctAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, accountList);
        acctAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spFixedAccount.setAdapter(acctAdapter);
        if (existing != null && existing.accountId != null) {
            for (int i = 0; i < accountList.size(); i++) {
                if (accountList.get(i).id == existing.accountId) {
                    spFixedAccount.setSelection(i);
                    break;
                }
            }
        }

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

        final MoneyUtils.DecimalConvention fixedConv = getActiveDecimalConvention();
        configureAmountEditText(etAmount, existing != null ? existing.currencyScale : db.getDefaultCurrency().scale, false);
        if (existing != null) {
            tvDialogTitle.setText("Editar Movimiento Fijo");
            if (Transaction.TYPE_INCOME.equals(existing.type)) rbFixedIncome.setChecked(true);
            else rbFixedExpense.setChecked(true);
            etTitle.setText(existing.title);
            etCategory.setText(existing.category != null ? existing.category : "Fijo Mensual");
            etAmount.setText(MoneyUtils.formatMinorForFormInput(existing.amountMinor, existing.currencyScale, fixedConv));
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
                    amtMinor = MoneyUtils.parseFormPositiveMajorToMinor(etAmount.getText().toString(), selCur.scale, fixedConv);
                } catch (Exception e) {
                    etAmount.setError(e.getMessage());
                    return;
                }

                int day = 1;
                try {
                    day = RecurrenceCalendarUtils.clampDesiredDay(Integer.parseInt(dayStr));
                } catch (Exception ignored) {}

                String type = rbFixedExpense.isChecked() ? Transaction.TYPE_EXPENSE : Transaction.TYPE_INCOME;
                AccountItem selAcct = db.getDefaultAssetAccount();
                int acctIdx = spFixedAccount.getSelectedItemPosition();
                if (acctIdx >= 0 && acctIdx < accountList.size()) {
                    selAcct = accountList.get(acctIdx);
                }

                if (existing != null) {
                    existing.title = title;
                    existing.category = cat;
                    existing.type = type;
                    existing.accountId = selAcct.id;
                    existing.amountMinor = amtMinor;
                    existing.currencyCode = selCur.code;
                    existing.currencyScale = selCur.scale;
                    existing.dayOfMonth = day;
                    db.updateFixed(existing);
                } else {
                    FixedTransaction ft = new FixedTransaction(
                            title, type, amtMinor, selCur.code, selCur.scale, cat, day, DatabaseHelper.getTodayDatePrefix());
                    ft.accountId = selAcct.id;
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
        final MoneyUtils.DecimalConvention remConv = getActiveDecimalConvention();
        configureAmountEditText(etAmount, defCur.scale, false);

        if (existing != null) {
            etTitle.setText(existing.title);
            if (existing.amountMinor > 0) {
                etAmount.setText(MoneyUtils.formatMinorForFormInput(existing.amountMinor, existing.currencyScale, remConv));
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
                        amtMinor = MoneyUtils.parseFormNonNegativeMajorToMinor(amountStr, defCur.scale, remConv);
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
        if (cbGlobalBudgetAlert80 != null) {
            cbGlobalBudgetAlert80.setChecked(db.isBudgetAlertEnabled(80));
        }
        if (cbGlobalBudgetAlert100 != null) {
            cbGlobalBudgetAlert100.setChecked(db.isBudgetAlertEnabled(100));
        }
        if (swDarkMode != null) {
            swDarkMode.setChecked(db.isDarkModeEnabled());
        }
        if (swPetEnabled != null) {
            swPetEnabled.setChecked(db.isPetEnabled());
        }
        if (swLocalIntelligenceEnabled != null) {
            swLocalIntelligenceEnabled.setChecked(db.isLocalIntelligenceEnabled());
        }
        if (swAppLockEnabled != null) {
            swAppLockEnabled.setChecked(db.isAppLockEnabled());
        }
        if (cbRiskAlertsEnabled != null) {
            cbRiskAlertsEnabled.setChecked(db.isRiskAlertsEnabled());
        }
        if (cbHideAmountsLockscreen != null) {
            cbHideAmountsLockscreen.setChecked(db.isHideAmountsLockscreen());
        }
        if (rbDecimalDot != null && rbDecimalComma != null) {
            MoneyUtils.DecimalConvention conv = getActiveDecimalConvention();
            rbDecimalComma.setChecked(conv == MoneyUtils.DecimalConvention.COMMA_DECIMAL);
            rbDecimalDot.setChecked(conv != MoneyUtils.DecimalConvention.COMMA_DECIMAL);
        }
        suppressSettingsCheckboxCallbacks = false;

        refreshDailyCheckinUI();
        refreshCurrenciesList();
        refreshMerchantRulesList();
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
                    if (financialPet != null) financialPet.confirmDailyReview();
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
            @Override public void onClick(View v) {
                if (financialPet != null) financialPet.confirmDailyReview();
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

        final MoneyUtils.DecimalConvention curConv = getActiveDecimalConvention();
        configureAmountEditText(etRate, 2, false);
        final Runnable updateInverseText = new Runnable() {
            @Override
            public void run() {
                String code = etCode.getText().toString().trim().toUpperCase(Locale.US);
                if (code.isEmpty()) code = "MON";
                try {
                    BigDecimal r = MoneyUtils.parseFormPositiveRate(etRate.getText().toString(), curConv);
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
                        rateBd = MoneyUtils.parseFormPositiveRate(rateStr, curConv);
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

        final MoneyUtils.DecimalConvention factorConv = getActiveDecimalConvention();
        final EditText etFactor = new EditText(this);
        etFactor.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        String sugPlain = suggestedOldToNew.toPlainString();
        etFactor.setText(factorConv == MoneyUtils.DecimalConvention.COMMA_DECIMAL ? sugPlain.replace('.', ',') : sugPlain);
        etFactor.setHint("1 " + oldBase.code + " = ¿cuántos " + newBase.code + "?");
        configureAmountEditText(etFactor, 2, false);
        layout.addView(etFactor);

        new AlertDialog.Builder(this)
                .setTitle("Cambiar Moneda Base: " + oldBase.code + " → " + newBase.code)
                .setView(layout)
                .setPositiveButton("Convertir base histórica", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        try {
                            BigDecimal factor = MoneyUtils.parseFormPositiveRate(etFactor.getText().toString(), factorConv);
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

    // -------------------- PHASE 2: ACCOUNTS, CREDIT CARDS, TRANSFERS, CATEGORIES & MERCHANT RULES --------------------

    private void refreshAccountsView() {
        if (llAccountsList == null) return;

        CurrencyItem defCur = db.getDefaultCurrency();
        DatabaseHelper.NetWorthSummary nw = db.getNetWorthSummaryMinor();

        if (tvAccountsNetWorth != null) {
            tvAccountsNetWorth.setText(MoneyUtils.formatMoneyWithCode(
                    nw.netWorthBaseMinor, defCur.scale, defCur.symbol, defCur.code));
        }
        if (tvAccountsLiquidTotal != null) {
            tvAccountsLiquidTotal.setText(MoneyUtils.formatMoney(
                    nw.liquidAssetsBaseMinor, defCur.scale, defCur.symbol));
        }
        if (tvAccountsCardDebtTotal != null) {
            tvAccountsCardDebtTotal.setText(MoneyUtils.formatMoney(
                    nw.creditCardDebtBaseMinor, defCur.scale, defCur.symbol));
        }

        boolean showArchived = cbShowArchivedAccounts != null && cbShowArchivedAccounts.isChecked();
        List<AccountItem> accounts = db.getAllAccounts(showArchived);
        llAccountsList.removeAllViews();

        if (accounts.isEmpty()) {
            TextView emptyTv = new TextView(this);
            emptyTv.setText("No hay cuentas registradas. Toca '+ Cuenta / Tarjeta' para crear una.");
            emptyTv.setPadding(24, 30, 24, 30);
            emptyTv.setTextColor(getThemeColor(R.color.text_secondary));
            llAccountsList.addView(emptyTv);
            return;
        }

        LayoutInflater inflater = LayoutInflater.from(this);
        String todayIso = DatabaseHelper.getTodayDatePrefix();

        for (final AccountItem acct : accounts) {
            View itemView = inflater.inflate(R.layout.item_account, llAccountsList, false);
            TextView tvBadge = (TextView) itemView.findViewById(R.id.tvAccountIconBadge);
            TextView tvName = (TextView) itemView.findViewById(R.id.tvAccountName);
            TextView tvMeta = (TextView) itemView.findViewById(R.id.tvAccountMeta);
            TextView tvBalLabel = (TextView) itemView.findViewById(R.id.tvAccountBalanceLabel);
            TextView tvBalValue = (TextView) itemView.findViewById(R.id.tvAccountBalanceValue);
            LinearLayout llCardDetails = (LinearLayout) itemView.findViewById(R.id.llCardCreditDetails);
            ProgressBar pbUtil = (ProgressBar) itemView.findViewById(R.id.pbCardUtilization);
            TextView tvCardAvail = (TextView) itemView.findViewById(R.id.tvCardCreditAvailable);
            TextView tvCardDates = (TextView) itemView.findViewById(R.id.tvCardCycleDates);
            Button btnPayCard = (Button) itemView.findViewById(R.id.btnPayCreditCard);
            Button btnEdit = (Button) itemView.findViewById(R.id.btnEditAccount);
            Button btnArchive = (Button) itemView.findViewById(R.id.btnArchiveAccount);

            tvBadge.setText(acct.icon != null && !acct.icon.isEmpty() ? acct.icon : AccountItem.defaultIconForType(acct.type));
            try {
                GradientDrawable gd = new GradientDrawable();
                gd.setCornerRadius(20f);
                gd.setColor(Color.parseColor(acct.colorHex != null ? acct.colorHex : AccountItem.defaultColorForType(acct.type)));
                tvBadge.setBackground(gd);
            } catch (Exception ignored) {
                tvBadge.setBackgroundResource(R.drawable.bg_button_primary);
            }

            tvName.setText(acct.name + (acct.isArchived == 1 ? " (Archivada)" : ""));
            tvMeta.setText(AccountItem.typeLabelEs(acct.type) + " • " + acct.currencyCode);

            long valMinor = db.getAccountBalanceOrDebtMinor(acct);
            String sym = db.getCurrencySymbol(acct.currencyCode);

            if (acct.isCreditCard()) {
                // Credit Card: valMinor > 0 means pending debt (pasivo); valMinor < 0 means balance in favor
                tvBalLabel.setText(valMinor >= 0 ? "DEUDA ACTUAL (PASIVO)" : "SALDO A FAVOR");
                tvBalValue.setText(MoneyUtils.formatMoneyWithCode(Math.abs(valMinor), acct.currencyScale, sym, acct.currencyCode));
                tvBalValue.setTextColor(getThemeColor(valMinor > 0 ? R.color.expense_dark : R.color.income_dark));

                llCardDetails.setVisibility(View.VISIBLE);
                if (acct.creditLimitMinor > 0) {
                    long availMinor = AccountLedgerUtils.computeAvailableCreditMinor(acct.creditLimitMinor, valMinor);
                    BigDecimal utilPct = AccountLedgerUtils.computeCreditUtilizationPercent(acct.creditLimitMinor, valMinor);
                    pbUtil.setVisibility(View.VISIBLE);
                    pbUtil.setProgress(Math.min(100, Math.max(0, utilPct.setScale(0, RoundingMode.HALF_UP).intValue())));
                    tvCardAvail.setText("Crédito disponible (no es efectivo): "
                            + MoneyUtils.formatMoney(availMinor, acct.currencyScale, sym)
                            + " de " + MoneyUtils.formatMoney(acct.creditLimitMinor, acct.currencyScale, sym)
                            + " (" + utilPct.toPlainString() + "% usado)");
                } else {
                    pbUtil.setVisibility(View.GONE);
                    tvCardAvail.setText("Límite de crédito sin definir • Toca 'Editar' para configurarlo.");
                }

                String nextCut = acct.cutOffDay > 0 ? AccountLedgerUtils.computeNextCardCycleDate(todayIso, acct.cutOffDay) : "—";
                String nextDue = acct.paymentDueDay > 0 ? AccountLedgerUtils.computeNextCardCycleDate(todayIso, acct.paymentDueDay) : "—";
                tvCardDates.setText("Próximo corte: " + nextCut + "  •  Próxima fecha de pago: " + nextDue);

                if (acct.isArchived == 0) {
                    btnPayCard.setVisibility(View.VISIBLE);
                    btnPayCard.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            showTransferDialog(null, acct.id);
                        }
                    });
                } else {
                    btnPayCard.setVisibility(View.GONE);
                }
            } else {
                // Asset account (Cash, Bank, Savings, Other)
                tvBalLabel.setText("SALDO DISPONIBLE");
                String sign = valMinor < 0 ? "-" : "";
                tvBalValue.setText(sign + MoneyUtils.formatMoneyWithCode(Math.abs(valMinor), acct.currencyScale, sym, acct.currencyCode));
                tvBalValue.setTextColor(getThemeColor(valMinor < 0 ? R.color.expense_dark : R.color.income_dark));
                llCardDetails.setVisibility(View.GONE);
                btnPayCard.setVisibility(View.GONE);
            }

            btnEdit.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    showAddOrEditAccountDialog(acct, null);
                }
            });

            if (acct.isArchived == 1) {
                btnArchive.setText("Restaurar");
                btnArchive.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        db.setAccountArchived(acct.id, 0);
                        refreshAllData();
                        refreshAccountsView();
                        Toast.makeText(MainActivity.this, "Cuenta restaurada", Toast.LENGTH_SHORT).show();
                    }
                });
            } else {
                btnArchive.setText("Archivar");
                btnArchive.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        new AlertDialog.Builder(MainActivity.this)
                                .setTitle("Archivar / Eliminar Cuenta")
                                .setMessage("Si \"" + acct.name + "\" tiene movimientos o fijos históricos, se archivará sin borrar tu historial. Si está vacía, se eliminará.")
                                .setPositiveButton("Confirmar", new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface dialog, int which) {
                                        try {
                                            String action = db.archiveOrDeleteAccount(acct.id);
                                            refreshAllData();
                                            refreshAccountsView();
                                            Toast.makeText(MainActivity.this,
                                                    "ARCHIVED".equals(action)
                                                            ? "Cuenta archivada (historial conservado intacto)"
                                                            : "Cuenta sin movimientos eliminada",
                                                    Toast.LENGTH_SHORT).show();
                                        } catch (Exception e) {
                                            Toast.makeText(MainActivity.this, e.getMessage(), Toast.LENGTH_LONG).show();
                                        }
                                    }
                                })
                                .setNegativeButton("Cancelar", null)
                                .show();
                    }
                });
            }

            llAccountsList.addView(itemView);
        }
    }

    private void showAddOrEditAccountDialog(final AccountItem existing, final Runnable onSaved) {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_add_account, null);
        builder.setView(dialogView);
        final AlertDialog dialog = builder.create();

        TextView tvTitle = (TextView) dialogView.findViewById(R.id.tvAccountDialogTitle);
        final EditText etName = (EditText) dialogView.findViewById(R.id.etAccountName);
        final Spinner spType = (Spinner) dialogView.findViewById(R.id.spAccountType);
        final Spinner spCurrency = (Spinner) dialogView.findViewById(R.id.spAccountCurrency);
        final EditText etIcon = (EditText) dialogView.findViewById(R.id.etAccountIcon);
        final TextView tvInitialLabel = (TextView) dialogView.findViewById(R.id.tvAccountInitialLabel);
        final EditText etInitialBal = (EditText) dialogView.findViewById(R.id.etAccountInitialBalance);
        final LinearLayout llCardFields = (LinearLayout) dialogView.findViewById(R.id.llCreditCardFields);
        final EditText etCardLimit = (EditText) dialogView.findViewById(R.id.etCardCreditLimit);
        final EditText etCutOff = (EditText) dialogView.findViewById(R.id.etCardCutOffDay);
        final EditText etPayDue = (EditText) dialogView.findViewById(R.id.etCardPaymentDueDay);
        Button btnCancel = (Button) dialogView.findViewById(R.id.btnCancelAccount);
        Button btnSave = (Button) dialogView.findViewById(R.id.btnSaveAccount);

        final String[] typeCodes = new String[]{
                AccountItem.TYPE_BANK,
                AccountItem.TYPE_CASH,
                AccountItem.TYPE_SAVINGS,
                AccountItem.TYPE_CREDIT_CARD,
                AccountItem.TYPE_OTHER
        };
        final String[] typeLabels = new String[]{
                "🏦 Cuenta Bancaria",
                "💵 Efectivo",
                "🐷 Cuenta de Ahorro",
                "💳 Tarjeta de Crédito (Pasivo)",
                "💼 Otra Cuenta"
        };
        ArrayAdapter<String> typeAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, typeLabels);
        typeAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spType.setAdapter(typeAdapter);

        final List<CurrencyItem> currencies = db.getAllCurrencies();
        ArrayAdapter<CurrencyItem> curAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, currencies);
        curAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spCurrency.setAdapter(curAdapter);

        String targetCurCode = existing != null ? existing.currencyCode : db.getDefaultCurrency().code;
        for (int i = 0; i < currencies.size(); i++) {
            if (currencies.get(i).code.equalsIgnoreCase(targetCurCode)) {
                spCurrency.setSelection(i);
                break;
            }
        }

        MoneyUtils.DecimalConvention initAcctConv = getActiveDecimalConvention();
        int acctInitScale = existing != null ? existing.currencyScale : db.getDefaultCurrency().scale;
        configureAmountEditText(etInitialBal, acctInitScale, true);
        configureAmountEditText(etCardLimit, acctInitScale, false);
        if (existing != null) {
            tvTitle.setText("✎ Editar " + existing.name);
            etName.setText(existing.name);
            etIcon.setText(existing.icon);
            etInitialBal.setText(MoneyUtils.formatMinorForFormInput(existing.initialBalanceMinor, existing.currencyScale, initAcctConv));
            for (int i = 0; i < typeCodes.length; i++) {
                if (typeCodes[i].equalsIgnoreCase(existing.type)) {
                    spType.setSelection(i);
                    break;
                }
            }
            if (existing.creditLimitMinor > 0) {
                etCardLimit.setText(MoneyUtils.formatMinorForFormInput(existing.creditLimitMinor, existing.currencyScale, initAcctConv));
            }
            if (existing.cutOffDay > 0) etCutOff.setText(String.valueOf(existing.cutOffDay));
            if (existing.paymentDueDay > 0) etPayDue.setText(String.valueOf(existing.paymentDueDay));
        }

        spType.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                String code = typeCodes[position];
                boolean isCard = AccountItem.TYPE_CREDIT_CARD.equals(code);
                llCardFields.setVisibility(isCard ? View.VISIBLE : View.GONE);
                tvInitialLabel.setText(isCard
                        ? "DEUDA INICIAL PENDIENTE (0 SI ESTÁ AL DÍA)"
                        : "SALDO INICIAL DE LA CUENTA");
                if (existing == null) {
                    etIcon.setText(AccountItem.defaultIconForType(code));
                }
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });

        btnCancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dialog.dismiss(); }
        });

        btnSave.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String name = etName.getText().toString().trim();
                if (name.isEmpty()) {
                    etName.setError("Ingresa un nombre o alias");
                    return;
                }

                String selType = typeCodes[Math.max(0, spType.getSelectedItemPosition())];
                boolean isCard = AccountItem.TYPE_CREDIT_CARD.equals(selType);

                CurrencyItem selCur = db.getDefaultCurrency();
                int curIdx = spCurrency.getSelectedItemPosition();
                if (curIdx >= 0 && curIdx < currencies.size()) {
                    selCur = currencies.get(curIdx);
                }

                String initStr = etInitialBal.getText().toString().trim();
                MoneyUtils.DecimalConvention acctConv = getActiveDecimalConvention();
                long initMinor = 0L;
                if (!initStr.isEmpty()) {
                    try {
                        if (isCard) {
                            initMinor = MoneyUtils.parseFormNonNegativeMajorToMinor(initStr, selCur.scale, acctConv);
                        } else {
                            initMinor = MoneyUtils.parseFormSignedMajorToMinor(initStr, selCur.scale, acctConv);
                        }
                    } catch (Exception e) {
                        etInitialBal.setError(e.getMessage());
                        return;
                    }
                }

                long limitMinor = 0L;
                int cutDay = 0;
                int dueDay = 0;
                if (isCard) {
                    String limStr = etCardLimit.getText().toString().trim();
                    if (!limStr.isEmpty()) {
                        try {
                            limitMinor = MoneyUtils.parseFormNonNegativeMajorToMinor(limStr, selCur.scale, acctConv);
                        } catch (Exception e) {
                            etCardLimit.setError(e.getMessage());
                            return;
                        }
                    }
                    String cutStr = etCutOff.getText().toString().trim();
                    if (!cutStr.isEmpty()) {
                        try {
                            cutDay = Integer.parseInt(cutStr);
                            if (cutDay < 1 || cutDay > 31) {
                                etCutOff.setError("Día entre 1 y 31");
                                return;
                            }
                        } catch (Exception e) {
                            etCutOff.setError("Día inválido");
                            return;
                        }
                    }
                    String dueStr = etPayDue.getText().toString().trim();
                    if (!dueStr.isEmpty()) {
                        try {
                            dueDay = Integer.parseInt(dueStr);
                            if (dueDay < 1 || dueDay > 31) {
                                etPayDue.setError("Día entre 1 y 31");
                                return;
                            }
                        } catch (Exception e) {
                            etPayDue.setError("Día inválido");
                            return;
                        }
                    }
                }

                String icon = etIcon.getText().toString().trim();
                if (icon.isEmpty()) icon = AccountItem.defaultIconForType(selType);
                String colorHex = existing != null && existing.colorHex != null
                        ? existing.colorHex : AccountItem.defaultColorForType(selType);

                AccountItem item = existing != null ? existing : new AccountItem();
                item.name = name;
                item.type = selType;
                item.currencyCode = selCur.code;
                item.currencyScale = selCur.scale;
                item.initialBalanceMinor = initMinor;
                item.creditLimitMinor = isCard ? limitMinor : 0L;
                item.cutOffDay = isCard ? cutDay : 0;
                item.paymentDueDay = isCard ? dueDay : 0;
                item.icon = icon;
                item.colorHex = colorHex;

                long savedId = db.insertOrUpdateAccount(item);
                if (isCard) {
                    BudgetManager.checkCreditCardAlerts(MainActivity.this, savedId);
                }

                refreshAllData();
                refreshAccountsView();
                if (onSaved != null) onSaved.run();
                dialog.dismiss();
                Toast.makeText(MainActivity.this,
                        existing != null ? "Cuenta actualizada" : "Cuenta creada: " + name,
                        Toast.LENGTH_SHORT).show();
            }
        });

        dialog.show();
    }

    private void showTransferDialog(final Long editTransferId, final Long preselectedToCardId) {
        final TransferItem existing = (editTransferId != null && editTransferId > 0)
                ? db.getTransferById(editTransferId) : null;

        final List<AccountItem> accounts = new ArrayList<>(db.getAllAccounts(false));
        if (existing != null) {
            boolean hasFrom = false, hasTo = false;
            for (AccountItem a : accounts) {
                if (a.id == existing.fromAccountId) hasFrom = true;
                if (a.id == existing.toAccountId) hasTo = true;
            }
            if (!hasFrom) {
                AccountItem af = db.getAccountById(existing.fromAccountId);
                if (af != null) accounts.add(af);
            }
            if (!hasTo) {
                AccountItem at = db.getAccountById(existing.toAccountId);
                if (at != null) accounts.add(at);
            }
        }

        if (accounts.size() < 2) {
            new AlertDialog.Builder(this)
                    .setTitle("Se necesitan al menos 2 cuentas")
                    .setMessage("Para registrar una transferencia propia o pago de tarjeta necesitas tener al menos 2 cuentas activas (ej. tu Cuenta Bancaria y Efectivo o una Tarjeta de Crédito).\n\n¿Deseas crear otra cuenta o tarjeta ahora?")
                    .setPositiveButton("Crear Cuenta / Tarjeta", new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface dialog, int which) {
                            showAddOrEditAccountDialog(null, new Runnable() {
                                @Override
                                public void run() {
                                    if (db.getAllAccounts(false).size() >= 2) {
                                        showTransferDialog(editTransferId, preselectedToCardId);
                                    }
                                }
                            });
                        }
                    })
                    .setNegativeButton("Cancelar", null)
                    .show();
            return;
        }

        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_transfer, null);
        builder.setView(dialogView);
        final AlertDialog dialog = builder.create();

        TextView tvTitle = (TextView) dialogView.findViewById(R.id.tvTransferDialogTitle);
        final TextView tvSubtitle = (TextView) dialogView.findViewById(R.id.tvTransferDialogSubtitle);
        final Spinner spFrom = (Spinner) dialogView.findViewById(R.id.spTransferFrom);
        final Spinner spTo = (Spinner) dialogView.findViewById(R.id.spTransferTo);
        final TextView tvFromAmtLabel = (TextView) dialogView.findViewById(R.id.tvTransferFromAmountLabel);
        final EditText etFromAmt = (EditText) dialogView.findViewById(R.id.etTransferFromAmount);
        final LinearLayout llCrossCur = (LinearLayout) dialogView.findViewById(R.id.llTransferCrossCurrency);
        final TextView tvToAmtLabel = (TextView) dialogView.findViewById(R.id.tvTransferToAmountLabel);
        final EditText etToAmt = (EditText) dialogView.findViewById(R.id.etTransferToAmount);
        final TextView tvRatePreview = (TextView) dialogView.findViewById(R.id.tvTransferRatePreview);
        final TextView tvFeeLabel = (TextView) dialogView.findViewById(R.id.tvTransferFeeLabel);
        final EditText etFee = (EditText) dialogView.findViewById(R.id.etTransferFee);
        final EditText etNote = (EditText) dialogView.findViewById(R.id.etTransferNote);
        Button btnCancel = (Button) dialogView.findViewById(R.id.btnCancelTransfer);
        Button btnSave = (Button) dialogView.findViewById(R.id.btnSaveTransfer);

        ArrayAdapter<AccountItem> fromAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, accounts);
        fromAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spFrom.setAdapter(fromAdapter);

        ArrayAdapter<AccountItem> toAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, accounts);
        toAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spTo.setAdapter(toAdapter);

        int fromIdx = 0;
        int toIdx = 1;
        MoneyUtils.DecimalConvention initTrfConv = getActiveDecimalConvention();
        int defTrfScale = db.getDefaultCurrency().scale;
        configureAmountEditText(etFromAmt, defTrfScale, false);
        configureAmountEditText(etToAmt, defTrfScale, false);
        configureAmountEditText(etFee, defTrfScale, false);

        if (existing != null) {
            tvTitle.setText("✎ Editar Transferencia Vinculada");
            btnSave.setText("Guardar Cambios");
            for (int i = 0; i < accounts.size(); i++) {
                if (accounts.get(i).id == existing.fromAccountId) fromIdx = i;
                if (accounts.get(i).id == existing.toAccountId) toIdx = i;
            }
            etFromAmt.setText(MoneyUtils.formatMinorForFormInput(existing.fromAmountMinor, existing.fromCurrencyScale, initTrfConv));
            etToAmt.setText(MoneyUtils.formatMinorForFormInput(existing.toAmountMinor, existing.toCurrencyScale, initTrfConv));
            if (existing.feeAmountMinor > 0) {
                etFee.setText(MoneyUtils.formatMinorForFormInput(existing.feeAmountMinor, existing.fromCurrencyScale, initTrfConv));
            }
            etNote.setText(existing.description != null ? existing.description : "");
        } else if (preselectedToCardId != null && preselectedToCardId > 0) {
            tvTitle.setText("💳 Pagar Tarjeta de Crédito");
            for (int i = 0; i < accounts.size(); i++) {
                if (accounts.get(i).id == preselectedToCardId) {
                    toIdx = i;
                    break;
                }
            }
            for (int i = 0; i < accounts.size(); i++) {
                if (i != toIdx && !accounts.get(i).isCreditCard()) {
                    fromIdx = i;
                    break;
                }
            }
            if (fromIdx == toIdx) {
                fromIdx = (toIdx == 0) ? 1 : 0;
            }
            AccountItem card = accounts.get(toIdx);
            long debtMinor = db.getAccountBalanceOrDebtMinor(card);
            String cardSym = db.getCurrencySymbol(card.currencyCode);
            if (debtMinor > 0) {
                tvSubtitle.setText("Deuda pendiente actual en " + card.name + ": "
                        + MoneyUtils.formatMoneyWithCode(debtMinor, card.currencyScale, cardSym, card.currencyCode)
                        + " • Reduce efectivo del banco y reduce tu pasivo sin duplicar gasto.");
                if (accounts.get(fromIdx).currencyCode.equalsIgnoreCase(card.currencyCode)) {
                    etFromAmt.setText(MoneyUtils.formatMinorForFormInput(debtMinor, card.currencyScale, initTrfConv));
                } else {
                    etToAmt.setText(MoneyUtils.formatMinorForFormInput(debtMinor, card.currencyScale, initTrfConv));
                }
            }
        }

        spFrom.setSelection(fromIdx);
        spTo.setSelection(toIdx);

        final boolean[] userEditedDestAmount = new boolean[]{existing != null};
        final boolean[] suppressAutoDest = new boolean[]{false};

        final Runnable updateCrossCurrencyUI = new Runnable() {
            @Override
            public void run() {
                AccountItem fAcct = accounts.get(Math.max(0, spFrom.getSelectedItemPosition()));
                AccountItem tAcct = accounts.get(Math.max(0, spTo.getSelectedItemPosition()));
                String fSym = db.getCurrencySymbol(fAcct.currencyCode);
                String tSym = db.getCurrencySymbol(tAcct.currencyCode);

                tvFromAmtLabel.setText("MONTO DE SALIDA (" + fAcct.currencyCode + " " + fSym + ")");
                tvFeeLabel.setText("COMISIÓN BANCARIA OPCIONAL EN " + fAcct.currencyCode + " (SE REGISTRA COMO GASTO)");

                boolean cross = !fAcct.currencyCode.equalsIgnoreCase(tAcct.currencyCode);
                if (cross) {
                    llCrossCur.setVisibility(View.VISIBLE);
                    tvToAmtLabel.setText("MONTO ACREDITADO EN DESTINO (" + tAcct.currencyCode + " " + tSym + ")");

                    if (!userEditedDestAmount[0]) {
                        try {
                            MoneyUtils.DecimalConvention trfConv = getActiveDecimalConvention();
                            long fMinor = MoneyUtils.parseFormPositiveMajorToMinor(etFromAmt.getText().toString(), fAcct.currencyScale, trfConv);
                            CurrencyItem baseCur = db.getDefaultCurrency();
                            CurrencyItem fCur = db.getCurrencyByCode(fAcct.currencyCode);
                            CurrencyItem tCur = db.getCurrencyByCode(tAcct.currencyCode);
                            BigDecimal fToBase = (fCur != null && !baseCur.code.equalsIgnoreCase(fAcct.currencyCode))
                                    ? fCur.getRateBigDecimal() : BigDecimal.ONE;
                            BigDecimal tToBase = (tCur != null && !baseCur.code.equalsIgnoreCase(tAcct.currencyCode))
                                    ? tCur.getRateBigDecimal() : BigDecimal.ONE;
                            BigDecimal crossRate = fToBase.divide(tToBase, 8, RoundingMode.HALF_UP);
                            long sugToMinor = MoneyUtils.convertMinor(fMinor, fAcct.currencyScale, crossRate, tAcct.currencyScale);
                            suppressAutoDest[0] = true;
                            etToAmt.setText(MoneyUtils.formatMinorForFormInput(sugToMinor, tAcct.currencyScale, trfConv));
                            suppressAutoDest[0] = false;
                        } catch (Exception ignored) {}
                    }

                    try {
                        MoneyUtils.DecimalConvention trfConv = getActiveDecimalConvention();
                        BigDecimal fMaj = MoneyUtils.parseFormDecimalStrict(etFromAmt.getText().toString(), trfConv);
                        BigDecimal tMaj = MoneyUtils.parseFormDecimalStrict(etToAmt.getText().toString(), trfConv);
                        if (fMaj.compareTo(BigDecimal.ZERO) > 0 && tMaj.compareTo(BigDecimal.ZERO) > 0) {
                            BigDecimal effRate = tMaj.divide(fMaj, 6, RoundingMode.HALF_UP).stripTrailingZeros();
                            tvRatePreview.setText("Tipo de cambio aplicado: 1 " + fAcct.currencyCode
                                    + " = " + effRate.toPlainString() + " " + tAcct.currencyCode);
                        } else {
                            tvRatePreview.setText("");
                        }
                    } catch (Exception e) {
                        tvRatePreview.setText("");
                    }
                } else {
                    llCrossCur.setVisibility(View.GONE);
                }
            }
        };
        updateCrossCurrencyUI.run();

        AdapterView.OnItemSelectedListener acctListener = new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) { updateCrossCurrencyUI.run(); }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        };
        spFrom.setOnItemSelectedListener(acctListener);
        spTo.setOnItemSelectedListener(acctListener);

        etFromAmt.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { updateCrossCurrencyUI.run(); }
            @Override public void afterTextChanged(Editable s) {}
        });

        etToAmt.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (!suppressAutoDest[0]) {
                    userEditedDestAmount[0] = true;
                    updateCrossCurrencyUI.run();
                }
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        btnCancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dialog.dismiss(); }
        });

        btnSave.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                AccountItem fAcct = accounts.get(Math.max(0, spFrom.getSelectedItemPosition()));
                AccountItem tAcct = accounts.get(Math.max(0, spTo.getSelectedItemPosition()));

                if (fAcct.id == tAcct.id) {
                    Toast.makeText(MainActivity.this, "Elige una cuenta origen y destino distintas.", Toast.LENGTH_LONG).show();
                    return;
                }

                MoneyUtils.DecimalConvention trfSaveConv = getActiveDecimalConvention();
                long fromMinor;
                try {
                    fromMinor = MoneyUtils.parseFormPositiveMajorToMinor(etFromAmt.getText().toString(), fAcct.currencyScale, trfSaveConv);
                } catch (Exception e) {
                    etFromAmt.setError(e.getMessage());
                    return;
                }

                boolean cross = !fAcct.currencyCode.equalsIgnoreCase(tAcct.currencyCode);
                long toMinor;
                String rateStr = "1";
                if (cross) {
                    try {
                        toMinor = MoneyUtils.parseFormPositiveMajorToMinor(etToAmt.getText().toString(), tAcct.currencyScale, trfSaveConv);
                        BigDecimal fMaj = MoneyUtils.minorToMajor(fromMinor, fAcct.currencyScale);
                        BigDecimal tMaj = MoneyUtils.minorToMajor(toMinor, tAcct.currencyScale);
                        BigDecimal eff = tMaj.divide(fMaj, 8, RoundingMode.HALF_UP);
                        rateStr = MoneyUtils.normalizeRateString(eff);
                    } catch (Exception e) {
                        etToAmt.setError(e.getMessage());
                        return;
                    }
                } else {
                    toMinor = fromMinor;
                }

                long feeMinor = 0L;
                String feeStr = etFee.getText().toString().trim();
                if (!feeStr.isEmpty() && !"0".equals(feeStr)) {
                    try {
                        feeMinor = MoneyUtils.parseFormNonNegativeMajorToMinor(feeStr, fAcct.currencyScale, trfSaveConv);
                    } catch (Exception e) {
                        etFee.setError(e.getMessage());
                        return;
                    }
                }

                String note = etNote.getText().toString().trim();
                String dateToUse = existing != null ? existing.date : DatabaseHelper.getCurrentDateTime();

                try {
                    db.saveOrUpdateTransferAtomic(
                            existing != null ? existing.id : null,
                            fAcct.id,
                            tAcct.id,
                            fromMinor,
                            toMinor,
                            rateStr,
                            feeMinor,
                            dateToUse,
                            note
                    );

                    if (feeMinor > 0) {
                        BudgetManager.checkBudgetAndNotify(MainActivity.this);
                    }
                    BudgetManager.checkCreditCardAlerts(MainActivity.this, tAcct.id);
                    BudgetManager.checkCreditCardAlerts(MainActivity.this, fAcct.id);

                    refreshAllData();
                    refreshAccountsView();
                    refreshHistoryView();
                    dialog.dismiss();

                    Toast.makeText(MainActivity.this,
                            tAcct.isCreditCard()
                                    ? "💳 Pago de tarjeta registrado sin duplicar gasto."
                                    : "⇄ Transferencia propia ejecutada atómicamente.",
                            Toast.LENGTH_LONG).show();
                } catch (Exception e) {
                    Toast.makeText(MainActivity.this, "Error en transferencia: " + e.getMessage(), Toast.LENGTH_LONG).show();
                }
            }
        });

        dialog.show();
    }

    private void showAddCategoryDialog(final String defaultType, final Runnable onSaved) {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(44, 28, 44, 12);

        TextView tvNameLbl = new TextView(this);
        tvNameLbl.setText("NOMBRE DE LA CATEGORÍA O SUBCATEGORÍA");
        tvNameLbl.setTextSize(11);
        tvNameLbl.setTextColor(getThemeColor(R.color.text_secondary));
        layout.addView(tvNameLbl);

        final EditText etCatName = new EditText(this);
        etCatName.setHint("Ej. Cafetería, Mascotas, Freelance...");
        etCatName.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        layout.addView(etCatName);

        TextView tvTypeLbl = new TextView(this);
        tvTypeLbl.setText("TIPO");
        tvTypeLbl.setTextSize(11);
        tvTypeLbl.setPadding(0, 16, 0, 0);
        tvTypeLbl.setTextColor(getThemeColor(R.color.text_secondary));
        layout.addView(tvTypeLbl);

        final RadioGroup rgCatType = new RadioGroup(this);
        rgCatType.setOrientation(LinearLayout.HORIZONTAL);
        final RadioButton rbExp = new RadioButton(this);
        rbExp.setText("Gasto");
        final RadioButton rbInc = new RadioButton(this);
        rbInc.setText("Ingreso");
        final RadioButton rbBoth = new RadioButton(this);
        rbBoth.setText("Ambos");
        rgCatType.addView(rbExp);
        rgCatType.addView(rbInc);
        rgCatType.addView(rbBoth);
        if (CategoryItem.TYPE_INCOME.equalsIgnoreCase(defaultType)) rbInc.setChecked(true);
        else rbExp.setChecked(true);
        layout.addView(rgCatType);

        TextView tvParentLbl = new TextView(this);
        tvParentLbl.setText("CATEGORÍA PADRE OPCIONAL (PARA SUBCATEGORÍAS)");
        tvParentLbl.setTextSize(11);
        tvParentLbl.setPadding(0, 16, 0, 4);
        tvParentLbl.setTextColor(getThemeColor(R.color.text_secondary));
        layout.addView(tvParentLbl);

        final Spinner spParent = new Spinner(this);
        final List<CategoryItem> parentCandidates = new ArrayList<>();
        final List<String> parentLabels = new ArrayList<>();
        final ArrayAdapter<String> parentAdapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_item, parentLabels);
        parentAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spParent.setAdapter(parentAdapter);
        layout.addView(spParent);

        final Runnable reloadParents = new Runnable() {
            @Override
            public void run() {
                String t = rbInc.isChecked() ? CategoryItem.TYPE_INCOME
                        : (rbBoth.isChecked() ? CategoryItem.TYPE_BOTH : CategoryItem.TYPE_EXPENSE);
                parentCandidates.clear();
                parentLabels.clear();
                parentLabels.add("— Categoría principal (sin padre) —");
                for (CategoryItem root : db.getTopLevelCategories("BOTH".equals(t) ? null : t)) {
                    parentCandidates.add(root);
                    parentLabels.add("Subcategoría de: " + root.name);
                }
                parentAdapter.notifyDataSetChanged();
            }
        };
        reloadParents.run();

        rgCatType.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(RadioGroup group, int checkedId) {
                reloadParents.run();
            }
        });

        new AlertDialog.Builder(this)
                .setTitle("🏷️ Nueva Categoría / Subcategoría")
                .setView(layout)
                .setPositiveButton("Guardar", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String name = etCatName.getText().toString().trim();
                        if (name.isEmpty()) {
                            Toast.makeText(MainActivity.this, "El nombre no puede estar vacío.", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        String type = rbInc.isChecked() ? CategoryItem.TYPE_INCOME
                                : (rbBoth.isChecked() ? CategoryItem.TYPE_BOTH : CategoryItem.TYPE_EXPENSE);
                        int pSel = spParent.getSelectedItemPosition();
                        Long parentId = (pSel > 0 && (pSel - 1) < parentCandidates.size())
                                ? parentCandidates.get(pSel - 1).id : null;

                        CategoryItem cat = new CategoryItem(name, type, parentId, "•", "#5E72E4");
                        db.insertOrUpdateCategory(cat);
                        refreshCategoriesView();
                        if (onSaved != null) onSaved.run();
                        Toast.makeText(MainActivity.this, "Categoría guardada: " + name, Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void showManageCategoriesDialog() {
        final List<CategoryItem> all = db.getAllCategories(null, true);
        if (all.isEmpty()) {
            Toast.makeText(this, "No hay categorías registradas.", Toast.LENGTH_SHORT).show();
            return;
        }

        String[] labels = new String[all.size()];
        for (int i = 0; i < all.size(); i++) {
            CategoryItem c = all.get(i);
            String typeTag = CategoryItem.TYPE_INCOME.equals(c.type) ? "Ingreso"
                    : (CategoryItem.TYPE_BOTH.equals(c.type) ? "Ambos" : "Gasto");
            labels[i] = c.getFullDisplayName() + " [" + typeTag + "]"
                    + (c.isArchived == 1 ? " (Archivada — toca para restaurar)" : " — toca para archivar");
        }

        new AlertDialog.Builder(this)
                .setTitle("⚙️ Gestionar y Archivar Categorías")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        final CategoryItem selected = all.get(which);
                        if (selected.isArchived == 1) {
                            db.setCategoryArchived(selected.id, 0);
                            refreshCategoriesView();
                            Toast.makeText(MainActivity.this,
                                    "Categoría restaurada: " + selected.getFullDisplayName(),
                                    Toast.LENGTH_SHORT).show();
                        } else {
                            String res = db.archiveOrDeleteCategory(selected);
                            refreshCategoriesView();
                            Toast.makeText(MainActivity.this,
                                    "ARCHIVED".equals(res)
                                            ? "Categoría en uso archivada (tus movimientos históricos se conservan intactos)."
                                            : "Categoría sin uso eliminada.",
                                    Toast.LENGTH_LONG).show();
                        }
                    }
                })
                .setNegativeButton("Cerrar", null)
                .show();
    }

    private void refreshMerchantRulesList() {
        if (llMerchantRulesList == null) return;
        llMerchantRulesList.removeAllViews();

        List<MerchantRuleItem> rules = db.getAllMerchantRules();
        if (rules.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("Aún no tienes reglas locales de comercios. Añade una aquí o marca 'Recordar categoría y cuenta' al registrar un gasto.");
            empty.setTextSize(11);
            empty.setTextColor(getThemeColor(R.color.text_secondary));
            empty.setPadding(8, 8, 8, 8);
            llMerchantRulesList.addView(empty);
            return;
        }

        for (final MerchantRuleItem rule : rules) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(12, 10, 12, 10);
            row.setBackgroundResource(R.drawable.bg_badge);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 0, 0, 8);
            row.setLayoutParams(lp);

            TextView tvInfo = new TextView(this);
            LinearLayout.LayoutParams infoLp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            tvInfo.setLayoutParams(infoLp);
            String acctPart = (rule.targetAccountName != null && !rule.targetAccountName.isEmpty())
                    ? (" • " + rule.targetAccountName) : "";
            tvInfo.setText("\"" + rule.merchantPattern + "\" → " + rule.targetCategory + acctPart);
            tvInfo.setTextSize(12);
            tvInfo.setTextColor(getThemeColor(R.color.text_primary));
            row.addView(tvInfo);

            Button btnEdit = new Button(this);
            btnEdit.setText("Editar");
            btnEdit.setTextSize(10);
            btnEdit.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    showAddOrEditMerchantRuleDialog(rule);
                }
            });
            row.addView(btnEdit);

            Button btnDel = new Button(this);
            btnDel.setText("✕");
            btnDel.setTextSize(10);
            btnDel.setTextColor(getThemeColor(R.color.expense_dark));
            btnDel.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    db.deleteMerchantRule(rule.id);
                    refreshMerchantRulesList();
                    Toast.makeText(MainActivity.this, "Regla local eliminada", Toast.LENGTH_SHORT).show();
                }
            });
            row.addView(btnDel);

            llMerchantRulesList.addView(row);
        }
    }

    private void showAddOrEditMerchantRuleDialog(final MerchantRuleItem existing) {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(44, 24, 44, 12);

        TextView tvPat = new TextView(this);
        tvPat.setText("TEXTO / NOMBRE DEL COMERCIO");
        tvPat.setTextSize(11);
        tvPat.setTextColor(getThemeColor(R.color.text_secondary));
        layout.addView(tvPat);

        final EditText etPattern = new EditText(this);
        etPattern.setHint("Ej. uber, la torre, netflix, starbucks...");
        if (existing != null) etPattern.setText(existing.merchantPattern);
        layout.addView(etPattern);

        TextView tvCat = new TextView(this);
        tvCat.setText("CATEGORÍA ASIGNADA");
        tvCat.setTextSize(11);
        tvCat.setPadding(0, 14, 0, 0);
        tvCat.setTextColor(getThemeColor(R.color.text_secondary));
        layout.addView(tvCat);

        final EditText etTargetCat = new EditText(this);
        etTargetCat.setHint("Ej. Transporte, Supermercado, Suscripciones...");
        if (existing != null) etTargetCat.setText(existing.targetCategory);
        layout.addView(etTargetCat);

        TextView tvAcct = new TextView(this);
        tvAcct.setText("CUENTA O TARJETA PREFERIDA (OPCIONAL)");
        tvAcct.setTextSize(11);
        tvAcct.setPadding(0, 14, 0, 4);
        tvAcct.setTextColor(getThemeColor(R.color.text_secondary));
        layout.addView(tvAcct);

        final Spinner spTargetAcct = new Spinner(this);
        final List<AccountItem> activeAccts = db.getAllAccounts(false);
        List<String> acctLabels = new ArrayList<>();
        acctLabels.add("— Sin cuenta fija (usar predeterminada) —");
        int preIdx = 0;
        for (int i = 0; i < activeAccts.size(); i++) {
            AccountItem a = activeAccts.get(i);
            acctLabels.add(a.toString());
            if (existing != null && existing.targetAccountId != null && existing.targetAccountId == a.id) {
                preIdx = i + 1;
            }
        }
        ArrayAdapter<String> acctAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, acctLabels);
        acctAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spTargetAcct.setAdapter(acctAdapter);
        spTargetAcct.setSelection(preIdx);
        layout.addView(spTargetAcct);

        new AlertDialog.Builder(this)
                .setTitle(existing != null ? "✎ Editar Regla de Comercio" : "🏪 Nueva Regla Local de Comercio")
                .setView(layout)
                .setPositiveButton("Guardar Regla", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String pat = etPattern.getText().toString().trim();
                        String cat = etTargetCat.getText().toString().trim();
                        if (pat.length() < 2) {
                            Toast.makeText(MainActivity.this, "Ingresa al menos 2 letras para el comercio.", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        if (cat.isEmpty()) cat = "Compras";
                        int sel = spTargetAcct.getSelectedItemPosition();
                        Long acctId = (sel > 0 && (sel - 1) < activeAccts.size()) ? activeAccts.get(sel - 1).id : null;

                        if (existing != null && !MerchantRuleItem.normalizePattern(pat).equals(existing.merchantPattern)) {
                            db.deleteMerchantRule(existing.id);
                        }
                        db.upsertMerchantRule(pat, cat, acctId);
                        refreshMerchantRulesList();
                        Toast.makeText(MainActivity.this, "Regla local guardada", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    // ==================== PHASE 3: DASHBOARD, ANALYTICS, BUDGETS, CSV & DARK THEME ====================

    private void applyThemeMode() {
        boolean dark = db != null && db.isDarkModeEnabled();
        if (dark != activeDarkMode && !recreatingForTheme) {
            saveDarkModePref(this, dark);
            recreatingForTheme = true;
            recreate();
            return;
        }
        if (rootMainLayout != null) {
            rootMainLayout.setBackgroundColor(getThemeColor(R.color.background));
        }
        if (llBottomNavBar != null) {
            llBottomNavBar.setBackgroundColor(getThemeColor(R.color.surface));
        }
        if (chartMonthlyTrend != null) {
            chartMonthlyTrend.setDarkMode(activeDarkMode);
        }
    }

    private void refreshDashboardUpcomingPayments(CurrencyItem defCur) {
        if (tvDashboardUpcomingPayments == null) return;
        StringBuilder sb = new StringBuilder();
        int count = 0;

        // 1. Upcoming unpaid reminders
        for (ReminderItem r : db.getAllReminders()) {
            if (r.isPaid == 1) continue;
            if (count > 0) sb.append("\n");
            sb.append("• ").append(r.title).append(" (").append(r.dueDate).append(")");
            if (r.amountMinor > 0) {
                sb.append(" — ").append(MoneyUtils.formatMoneyWithCode(r.amountMinor, r.currencyScale,
                        db.getCurrencySymbol(r.currencyCode), r.currencyCode));
            }
            count++;
            if (count >= 4) break;
        }

        // 2. Upcoming credit card payment due dates (if debt > 0)
        if (count < 4) {
            String todayIso = DatabaseHelper.getTodayDatePrefix();
            for (AccountItem acc : db.getAllAccounts(false)) {
                if (!acc.isCreditCard() || acc.paymentDueDay <= 0) continue;
                long debt = db.getAccountBalanceOrDebtMinor(acc);
                if (debt <= 0) continue;
                String nextDue = AccountLedgerUtils.computeNextCardCycleDate(todayIso, acc.paymentDueDay);
                if (count > 0) sb.append("\n");
                sb.append("• 💳 Pago ").append(acc.name).append(" (").append(nextDue).append(") — ")
                  .append(MoneyUtils.formatMoneyWithCode(debt, acc.currencyScale, db.getCurrencySymbol(acc.currencyCode), acc.currencyCode));
                count++;
                if (count >= 4) break;
            }
        }

        if (count == 0) {
            tvDashboardUpcomingPayments.setText("Sin pagos próximos ni recordatorios pendientes.");
        } else {
            tvDashboardUpcomingPayments.setText(sb.toString());
        }
    }

    private void populateHistoryFilterSpinnersIfNeeded() {
        if (spHistoryAccount == null || spHistoryCurrency == null) return;
        suppressHistorySpinnerCallbacks = true;
        try {
            int prevAcctPos = Math.max(0, spHistoryAccount.getSelectedItemPosition());
            List<String> acctLabels = new ArrayList<>();
            acctLabels.add("Todas las cuentas");
            historyFilterAccountIds.clear();
            for (AccountItem a : db.getAllAccounts(true)) {
                acctLabels.add(a.name);
                historyFilterAccountIds.add(a.id);
            }
            ArrayAdapter<String> acctAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, acctLabels);
            acctAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            spHistoryAccount.setAdapter(acctAdapter);
            if (prevAcctPos < acctLabels.size()) spHistoryAccount.setSelection(prevAcctPos);

            int prevCurPos = Math.max(0, spHistoryCurrency.getSelectedItemPosition());
            List<String> curLabels = new ArrayList<>();
            curLabels.add("Todas monedas");
            historyFilterCurrencyCodes.clear();
            for (CurrencyItem c : db.getAllCurrencies()) {
                curLabels.add(c.code);
                historyFilterCurrencyCodes.add(c.code);
            }
            ArrayAdapter<String> curAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, curLabels);
            curAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            spHistoryCurrency.setAdapter(curAdapter);
            if (prevCurPos < curLabels.size()) spHistoryCurrency.setSelection(prevCurPos);
        } finally {
            suppressHistorySpinnerCallbacks = false;
        }
    }

    private static final class AnalyticsBundle {
        CurrencyItem defCur;
        boolean darkMode;
        int chartMode;
        List<BudgetAnalyticsUtils.MonthlyTrendPoint> trend;
        BudgetAnalyticsUtils.MonthComparison monthCmp;
        LocalAnalyticsEngine.DailyExpenseStats stats30;
        LocalAnalyticsEngine.NormalizedMonthComparison normCmp;
        Set<String> ignoredKeys;
        List<LocalAnalyticsEngine.CategoryIqrReport> iqrReports;
        List<LocalAnalyticsEngine.AnalyticsSuggestion> suggestions;
        LocalAnalyticsEngine.ExecutiveSummary execSummary;
        // Phase 10: Local Explainable Intelligence
        boolean localIntelligenceEnabled;
        LocalIntelligenceEngine.ExplainableForecast forecast30;
        List<LocalIntelligenceEngine.DetectedRecurrence> detectedRecurrences;
        LocalIntelligenceEngine.SmallExpensesSummary smallExpenses;
    }

    private void refreshAnalyticsTrend() {
        if (chartMonthlyTrend == null) return;

        // Style range & mode buttons immediately on UI thread
        styleToggleBtn(btnTrend3M, analyticsMonthRange == 3);
        styleToggleBtn(btnTrend6M, analyticsMonthRange == 6);
        styleToggleBtn(btnTrend12M, analyticsMonthRange == 12);
        styleToggleBtn(btnChartModeFlow, analyticsChartMode == AnalyticsChartView.MODE_INCOME_EXPENSE);
        styleToggleBtn(btnChartModeBalance, analyticsChartMode == AnalyticsChartView.MODE_BALANCE_LINE);

        final int rangeSnapshot = analyticsMonthRange;
        final int modeSnapshot = analyticsChartMode;

        // Offload single-read analytics + Phase 5 IQR & executive summary computation to background executor (Phase 6 — P1)
        taskDispatcher.submitLatestRead("analytics_trend", new Callable<AnalyticsBundle>() {
            @Override
            public AnalyticsBundle call() {
                AnalyticsBundle b = new AnalyticsBundle();
                b.defCur = db.getDefaultCurrency();
                b.darkMode = db.isDarkModeEnabled();
                b.chartMode = modeSnapshot;

                String endMonth = DatabaseHelper.getCurrentMonthYear();
                String todayIso = DatabaseHelper.getTodayDatePrefix();
                String start30Iso = LocalAnalyticsEngine.shiftDateIso(todayIso, -29);
                List<String> windowMonths = BudgetAnalyticsUtils.generateRecentMonths(endMonth, rangeSnapshot);
                long startingBalanceBeforeWindow = db.getCumulativeFlowBeforeMonthMinor(windowMonths.get(0));
                List<Transaction> allTxs = db.getTransactions(null, null, 0);

                b.trend = BudgetAnalyticsUtils.computeMonthlyTrend(
                        endMonth, rangeSnapshot, startingBalanceBeforeWindow, allTxs);
                b.monthCmp = BudgetAnalyticsUtils.computeMonthComparison(endMonth, allTxs);

                b.stats30 = LocalAnalyticsEngine.computeDailyExpenseStats(
                        start30Iso, todayIso, b.defCur.code, allTxs);
                b.normCmp = LocalAnalyticsEngine.computeNormalizedMonthComparison(
                        endMonth, todayIso, b.defCur.code, allTxs);
                b.ignoredKeys = db.getIgnoredAnalyticsSuggestionKeys();
                b.iqrReports = LocalAnalyticsEngine.detectUnusualExpensesByCategory(
                        b.defCur.code, allTxs, LocalAnalyticsEngine.DEFAULT_MIN_IQR_SAMPLE, b.ignoredKeys);
                List<MerchantRuleItem> localRules = db.getAllMerchantRules();
                b.suggestions = LocalAnalyticsEngine.buildExplainableSuggestions(
                        endMonth, b.defCur.code, b.defCur.scale, b.defCur.symbol,
                        b.stats30, b.iqrReports, allTxs, localRules, b.ignoredKeys);
                b.execSummary = LocalAnalyticsEngine.computeExecutiveSummary(
                        endMonth, todayIso, b.defCur.code, b.stats30, allTxs);

                // Phase 10: Explainable Forecast with Uncertainty, Recurrence Detection & Small Expenses Summary
                b.localIntelligenceEnabled = db.isLocalIntelligenceEnabled();
                if (b.localIntelligenceEnabled) {
                    List<FixedTransaction> allFixed = db.getAllFixed();
                    DatabaseHelper.NetWorthSummary nw = db.getNetWorthSummaryMinor();
                    FinancialPlanningUtils.ProjectionResult baseProj30 = FinancialPlanningUtils.computeCashFlowProjection(
                            todayIso, 30, nw.liquidAssetsBaseMinor,
                            allFixed, db.getAppliedOccurrenceKeysSet(),
                            db.getAllReminders(), db.getAllAccounts(false),
                            db.getCreditCardDebtsBaseMap(), db.getCurrencyRatesToBaseMap(),
                            b.defCur.scale, null);
                    b.forecast30 = LocalIntelligenceEngine.computeExplainableCashFlowForecast(
                            todayIso, 30, b.defCur.code, baseProj30, allTxs);
                    b.detectedRecurrences = LocalIntelligenceEngine.detectSubscriptionsAndRecurrences(
                            b.defCur.code, allTxs, allFixed);
                    long smallThresh = LocalIntelligenceEngine.defaultSmallExpenseThresholdMinor(b.defCur.scale);
                    b.smallExpenses = LocalIntelligenceEngine.analyzeSmallExpenses(
                            endMonth, b.defCur.code, smallThresh, allTxs);
                }
                return b;
            }
        }, new AsyncTaskDispatcher.Callback<AnalyticsBundle>() {
            @Override
            public void onSuccess(AnalyticsBundle b) {
                if (isFinishing() || b == null) return;
                renderAnalyticsBundle(b);
            }

            @Override
            public void onError(Exception error) {}
        });
    }

    private void refreshLocalAnalyticsPhase5() {
        refreshAnalyticsTrend();
    }

    private void renderAnalyticsBundle(AnalyticsBundle b) {
        final CurrencyItem defCur = b.defCur;
        if (defCur == null) return;

        chartMonthlyTrend.setDarkMode(b.darkMode);
        chartMonthlyTrend.setData(b.trend, b.chartMode);

        if (tvTrendTextSummary != null && b.trend != null && !b.trend.isEmpty()) {
            BudgetAnalyticsUtils.MonthlyTrendPoint latest = b.trend.get(b.trend.size() - 1);
            String rateStr = latest.savingsRatePercent == null
                    ? "N/D (sin ingresos)"
                    : (latest.savingsRatePercent.toPlainString() + "%");
            String summaryText = "Mes " + latest.monthYear + ": Ingresos "
                    + MoneyUtils.formatMoney(latest.incomeMinor, defCur.scale, defCur.symbol)
                    + " • Gastos " + MoneyUtils.formatMoney(latest.expenseMinor, defCur.scale, defCur.symbol)
                    + " • Ahorro " + MoneyUtils.formatMoney(latest.netSavingsMinor, defCur.scale, defCur.symbol)
                    + " (" + rateStr + ")";
            tvTrendTextSummary.setText(summaryText);
            chartMonthlyTrend.setContentDescription("Gráfica de tendencia financiera. " + summaryText);
        }

        if (tvMonthComparisonSummary != null && b.monthCmp != null) {
            BudgetAnalyticsUtils.MonthComparison cmp = b.monthCmp;
            String expSign = cmp.expenseDeltaMinor >= 0 ? "+" : "-";
            String expAbs = MoneyUtils.formatMoney(Math.abs(cmp.expenseDeltaMinor), defCur.scale, defCur.symbol);
            String expPct = cmp.expenseDeltaPercent == null ? "N/D" : (expSign + cmp.expenseDeltaPercent.abs().toPlainString() + "%");

            String incSign = cmp.incomeDeltaMinor >= 0 ? "+" : "-";
            String incAbs = MoneyUtils.formatMoney(Math.abs(cmp.incomeDeltaMinor), defCur.scale, defCur.symbol);
            String incPct = cmp.incomeDeltaPercent == null ? "N/D" : (incSign + cmp.incomeDeltaPercent.abs().toPlainString() + "%");

            tvMonthComparisonSummary.setText("Comparativa " + cmp.currentMonth + " vs " + cmp.previousMonth + ":\n"
                    + "• Gastos: " + expSign + expAbs + " (" + expPct + ")\n"
                    + "• Ingresos: " + incSign + incAbs + " (" + incPct + ")");
        }

        if (tvDailyStatsSummary == null || b.stats30 == null) return;

        LocalAnalyticsEngine.DailyExpenseStats stats30 = b.stats30;
        if (tvDailyStatsMeta != null) {
            tvDailyStatsMeta.setText("Intervalo " + stats30.startDateIso + " a " + stats30.endDateIso
                    + " (" + stats30.totalDays + " días: " + stats30.activeSpendDays + " con gasto, "
                    + stats30.zeroSpendDays + " días sin gasto incluidos).");
        }

        String meanFmt = MoneyUtils.formatMoney(stats30.meanDailyMinor, defCur.scale, defCur.symbol);
        String medFmt = MoneyUtils.formatMoney(stats30.medianDailyMinor, defCur.scale, defCur.symbol);
        String popSdFmt = MoneyUtils.formatMoney(stats30.stdDevPopulationMinor, defCur.scale, defCur.symbol);
        String samSdFmt = stats30.stdDevSampleMinor != null
                ? MoneyUtils.formatMoney(stats30.stdDevSampleMinor, defCur.scale, defCur.symbol) : "N/D";
        String ma7Fmt = stats30.movingAvg7DaysMinor != null
                ? MoneyUtils.formatMoney(stats30.movingAvg7DaysMinor, defCur.scale, defCur.symbol) : "N/D";
        String ma30Fmt = stats30.movingAvg30DaysMinor != null
                ? MoneyUtils.formatMoney(stats30.movingAvg30DaysMinor, defCur.scale, defCur.symbol) : "N/D";

        tvDailyStatsSummary.setText("• Media diaria (N=" + stats30.totalDays + "): " + meanFmt
                + "  •  Mediana: " + medFmt + "\n"
                + "• Desv. Estándar — Población (σ, N): " + popSdFmt + "  •  Muestra (s, N-1): " + samSdFmt + "\n"
                + "• Media Móvil 7 días: " + ma7Fmt + "/día  •  Media Móvil 30 días: " + ma30Fmt + "/día");

        LocalAnalyticsEngine.NormalizedMonthComparison normCmp = b.normCmp;
        if (tvNormalizedMonthComparison != null && normCmp != null) {
            String curAmtFmt = MoneyUtils.formatMoney(normCmp.currentExpenseMinor, defCur.scale, defCur.symbol);
            String prevWinFmt = MoneyUtils.formatMoney(normCmp.previousComparableWindowExpenseMinor, defCur.scale, defCur.symbol);
            String deltaSign = normCmp.comparableDeltaMinor >= 0 ? "+" : "-";
            String deltaAbsFmt = MoneyUtils.formatMoney(Math.abs(normCmp.comparableDeltaMinor), defCur.scale, defCur.symbol);
            String deltaPctStr = normCmp.comparableDeltaPercent != null
                    ? (deltaSign + normCmp.comparableDeltaPercent.abs().toPlainString() + "%")
                    : "N/D (sin base comparable)";
            String curRateFmt = MoneyUtils.formatMoney(normCmp.currentDailyRateMinor, defCur.scale, defCur.symbol);
            String prevFullRateFmt = MoneyUtils.formatMoney(normCmp.previousFullDailyRateMinor, defCur.scale, defCur.symbol);
            String ratePctStr = normCmp.dailyRateDeltaPercent != null
                    ? ((normCmp.dailyRateDeltaMinor >= 0 ? "+" : "-") + normCmp.dailyRateDeltaPercent.abs().toPlainString() + "%")
                    : "N/D";

            String headerNorm = normCmp.isIncompleteCurrentMonth
                    ? ("Comparativa normalizada (mes incompleto: días 1–" + normCmp.elapsedDaysCurrent
                            + " de " + normCmp.currentMonth + " vs días 1–" + normCmp.comparableDaysPrevious
                            + " de " + normCmp.previousMonth + "):")
                    : ("Comparativa mensual completa (" + normCmp.currentMonth + " vs " + normCmp.previousMonth + "):");

            tvNormalizedMonthComparison.setText(headerNorm + "\n"
                    + "• Ventana comparable: " + curAmtFmt + " vs " + prevWinFmt + " (" + deltaSign + deltaAbsFmt + " / " + deltaPctStr + ")\n"
                    + "• Ritmo diario actual: " + curRateFmt + "/día vs mes anterior completo: " + prevFullRateFmt + "/día (" + ratePctStr + ")");
        }

        if (btnRestoreIgnoredSuggestions != null) {
            btnRestoreIgnoredSuggestions.setVisibility(b.ignoredKeys == null || b.ignoredKeys.isEmpty() ? View.GONE : View.VISIBLE);
        }

        int evalCats = 0;
        int insuffCats = 0;
        int outlierCount = 0;
        if (b.iqrReports != null) {
            for (LocalAnalyticsEngine.CategoryIqrReport rep : b.iqrReports) {
                if (rep.hasSufficientEvidence) {
                    evalCats++;
                    outlierCount += rep.unusualExpenses.size();
                } else {
                    insuffCats++;
                }
            }
        }
        if (tvIqrEvidenceSummary != null) {
            tvIqrEvidenceSummary.setText("Tukey IQR (Q3 + 1.5×IQR, mínimo " + LocalAnalyticsEngine.DEFAULT_MIN_IQR_SAMPLE
                    + " registros/categoría): " + evalCats + " categorías evaluadas (" + outlierCount
                    + " sugerencias inusuales), " + insuffCats
                    + " con evidencia insuficiente. Resultados son sugerencias locales, no fraude confirmado.");
        }

        List<LocalAnalyticsEngine.AnalyticsSuggestion> suggestions = b.suggestions;
        if (llLocalSuggestionsList != null) {
            llLocalSuggestionsList.removeAllViews();
            int titleCol = b.darkMode ? Color.parseColor("#F1F2FA") : Color.parseColor("#20243A");
            int bodyCol = b.darkMode ? Color.parseColor("#AAB0C4") : Color.parseColor("#62697D");

            if (suggestions == null || suggestions.isEmpty()) {
                TextView tvNone = new TextView(this);
                tvNone.setText("Sin sugerencias ni gastos inusuales pendientes en este momento. Todo se analiza 100% offline en tu dispositivo.");
                tvNone.setTextSize(11);
                tvNone.setTextColor(bodyCol);
                tvNone.setPadding(6, 4, 6, 4);
                llLocalSuggestionsList.addView(tvNone);
            } else {
                for (final LocalAnalyticsEngine.AnalyticsSuggestion sug : suggestions) {
                    LinearLayout card = new LinearLayout(this);
                    card.setOrientation(LinearLayout.VERTICAL);
                    card.setBackgroundResource(R.drawable.bg_badge);
                    card.setPadding(12, 10, 12, 10);
                    LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                    clp.setMargins(0, 0, 0, 8);
                    card.setLayoutParams(clp);

                    TextView tvT = new TextView(this);
                    tvT.setText(sug.title);
                    tvT.setTextSize(12);
                    tvT.setTextColor(titleCol);
                    tvT.setTypeface(null, android.graphics.Typeface.BOLD);
                    card.addView(tvT);

                    TextView tvE = new TextView(this);
                    tvE.setText(sug.explanation);
                    tvE.setTextSize(11);
                    tvE.setTextColor(bodyCol);
                    tvE.setPadding(0, 4, 0, 6);
                    card.addView(tvE);

                    LinearLayout actions = new LinearLayout(this);
                    actions.setOrientation(LinearLayout.HORIZONTAL);

                    if (LocalAnalyticsEngine.AnalyticsSuggestion.TYPE_RECATEGORIZE.equals(sug.type)
                            && sug.relatedTransaction != null && sug.suggestedCategory != null) {
                        Button btnApply = new Button(this);
                        btnApply.setText("✓ Aplicar y aprender");
                        btnApply.setTextSize(11);
                        btnApply.setTextColor(Color.WHITE);
                        btnApply.setBackgroundResource(R.drawable.bg_button_primary);
                        btnApply.setPadding(16, 4, 16, 4);
                        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                        blp.setMargins(0, 0, 8, 0);
                        btnApply.setLayoutParams(blp);
                        btnApply.setOnClickListener(new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                db.updateTransactionCategory(sug.relatedTransaction.id, sug.suggestedCategory, sug.relatedTransaction.type);
                                if (sug.relatedTransaction.description != null && !sug.relatedTransaction.description.trim().isEmpty()) {
                                    db.upsertMerchantRule(sug.relatedTransaction.description, sug.suggestedCategory, sug.relatedTransaction.accountId);
                                }
                                invalidationBus.invalidateLedgerChange();
                                Toast.makeText(MainActivity.this,
                                        "Categoría actualizada a " + sug.suggestedCategory + " y regla local guardada.",
                                        Toast.LENGTH_SHORT).show();
                            }
                        });
                        actions.addView(btnApply);
                    } else if (LocalAnalyticsEngine.AnalyticsSuggestion.TYPE_UNUSUAL_IQR.equals(sug.type)
                            && sug.relatedTransaction != null) {
                        Button btnFix = new Button(this);
                        btnFix.setText("✎ Corregir categoría");
                        btnFix.setTextSize(11);
                        btnFix.setTextColor(Color.WHITE);
                        btnFix.setBackgroundResource(R.drawable.bg_button_primary);
                        btnFix.setPadding(16, 4, 16, 4);
                        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                        blp.setMargins(0, 0, 8, 0);
                        btnFix.setLayoutParams(blp);
                        btnFix.setOnClickListener(new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                showQuickReclassifyDialog(sug.relatedTransaction);
                            }
                        });
                        actions.addView(btnFix);
                    }

                    Button btnIgnore = new Button(this);
                    btnIgnore.setText("Ignorar");
                    btnIgnore.setTextSize(11);
                    btnIgnore.setTextColor(bodyCol);
                    btnIgnore.setBackgroundResource(R.drawable.bg_card);
                    btnIgnore.setPadding(16, 4, 16, 4);
                    btnIgnore.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            db.ignoreAnalyticsSuggestion(sug.suggestionKey);
                            refreshAnalyticsTrend();
                            Toast.makeText(MainActivity.this, "Sugerencia ignorada.", Toast.LENGTH_SHORT).show();
                        }
                    });
                    actions.addView(btnIgnore);

                    card.addView(actions);
                    llLocalSuggestionsList.addView(card);
                }
            }
        }

        if (tvExecutiveLocalSummary != null && b.execSummary != null) {
            LocalAnalyticsEngine.ExecutiveSummary exec = b.execSummary;

            StringBuilder sb = new StringBuilder();
            String recFmt = MoneyUtils.formatMoney(exec.recurringExpenseMinor, defCur.scale, defCur.symbol);
            String varFmt = MoneyUtils.formatMoney(exec.variableExpenseMinor, defCur.scale, defCur.symbol);
            String recPctStr = exec.recurringSharePercent != null
                    ? (exec.recurringSharePercent.toPlainString() + "%") : "N/D";
            sb.append("• Fijos vs Variables (mes actual): Fijos ").append(recFmt)
              .append(" (").append(recPctStr).append(") • Variables ").append(varFmt).append("\n");

            String paceSuffix = exec.paceDeltaPercent != null
                    ? (" (" + (exec.paceDeltaPercent.compareTo(BigDecimal.ZERO) >= 0 ? "+" : "")
                            + exec.paceDeltaPercent.toPlainString() + "% MA7 vs MA30)")
                    : "";
            sb.append("• Tendencia de ritmo: ").append(exec.paceTrendLabel).append(paceSuffix).append("\n");

            if (!exec.topCategories.isEmpty()) {
                sb.append("• Top categorías del mes:\n");
                int maxC = Math.min(3, exec.topCategories.size());
                for (int i = 0; i < maxC; i++) {
                    LocalAnalyticsEngine.TopCategoryDelta tc = exec.topCategories.get(i);
                    String cAmt = MoneyUtils.formatMoney(tc.currentMinor, defCur.scale, defCur.symbol);
                    String share = tc.sharePercent != null ? (tc.sharePercent.toPlainString() + "%") : "N/D";
                    String dPct = tc.deltaPercent != null
                            ? ((tc.deltaMinor >= 0 ? "+" : "-") + tc.deltaPercent.abs().toPlainString() + "% vs comparable")
                            : "sin base comparable";
                    sb.append("   - ").append(tc.category).append(": ").append(cAmt)
                      .append(" (").append(share).append(", ").append(dPct).append(")\n");
                }
            }

            if (!exec.frequentMerchants.isEmpty()) {
                sb.append("• Comercios frecuentes (30 días):\n");
                int maxM = Math.min(3, exec.frequentMerchants.size());
                for (int i = 0; i < maxM; i++) {
                    LocalAnalyticsEngine.MerchantFrequency mf = exec.frequentMerchants.get(i);
                    sb.append("   - ").append(mf.displayName).append(" (").append(mf.count).append("×): ")
                      .append(MoneyUtils.formatMoney(mf.totalExpenseMinor, defCur.scale, defCur.symbol))
                      .append(" • prom. ")
                      .append(MoneyUtils.formatMoney(mf.averageTicketMinor, defCur.scale, defCur.symbol))
                      .append("\n");
                }
            } else {
                sb.append("• Comercios frecuentes (30 días): Sin comercios repetidos (≥ 2 veces) todavía.");
            }

            tvExecutiveLocalSummary.setText(sb.toString().trim());
        }

        // Phase 10: Render Local Explainable Intelligence Card (opt-outable from Perfil)
        if (llLocalIntelligenceCard != null) {
            if (!b.localIntelligenceEnabled) {
                llLocalIntelligenceCard.setVisibility(View.GONE);
            } else {
                llLocalIntelligenceCard.setVisibility(View.VISIBLE);
                renderLocalIntelligencePhase10(b, defCur);
            }
        }
    }

    private void renderLocalIntelligencePhase10(AnalyticsBundle b, final CurrencyItem defCur) {
        if (tvExplainableForecast != null && b.forecast30 != null) {
            LocalIntelligenceEngine.ExplainableForecast f = b.forecast30;
            String expFmt = MoneyUtils.formatMoney(f.expectedEndingMinor, defCur.scale, defCur.symbol);
            String consFmt = MoneyUtils.formatMoney(f.conservativeEndingMinor, defCur.scale, defCur.symbol);
            String optFmt = MoneyUtils.formatMoney(f.optimisticEndingMinor, defCur.scale, defCur.symbol);
            String varFmt = MoneyUtils.formatMoney(f.expectedVariableSpendMinor, defCur.scale, defCur.symbol);
            String uncFmt = MoneyUtils.formatMoney(f.uncertaintyMarginMinor, defCur.scale, defCur.symbol);

            StringBuilder fsb = new StringBuilder();
            fsb.append("📈 Predicción explicable a ").append(f.horizonDays).append(" días (incluyendo gasto variable):\n")
               .append("• Saldo esperado: ").append(expFmt).append(" (gasto variable est. −").append(varFmt).append(")\n")
               .append("• Rango de incertidumbre (±").append(uncFmt).append("): ")
               .append(consFmt).append(" (conservador)  ↔  ").append(optFmt).append(" (optimista)\n")
               .append("• Nivel de incertidumbre: ").append(f.highUncertainty ? "Alto (muestra variable limitada o dispersa)" : "Moderado")
               .append(" • Base: ").append(f.observedVariableDays).append(" día(s) con gasto variable en 30d.\n")
               .append("ℹ️ Estimación estadística 100% local — nunca es puntaje crediticio ni garantía.");
            tvExplainableForecast.setText(fsb.toString());
        }

        if (llDetectedSubscriptionsList != null) {
            llDetectedSubscriptionsList.removeAllViews();
            int titleCol = b.darkMode ? Color.parseColor("#F1F2FA") : Color.parseColor("#20243A");
            int bodyCol = b.darkMode ? Color.parseColor("#AAB0C4") : Color.parseColor("#62697D");

            if (b.detectedRecurrences == null || b.detectedRecurrences.isEmpty()) {
                TextView tvNone = new TextView(this);
                tvNone.setText("Sin pagos recurrentes o suscripciones nuevas detectadas en tu historial local.");
                tvNone.setTextSize(12);
                tvNone.setTextColor(bodyCol);
                llDetectedSubscriptionsList.addView(tvNone);
            } else {
                int shown = Math.min(5, b.detectedRecurrences.size());
                for (int i = 0; i < shown; i++) {
                    final LocalIntelligenceEngine.DetectedRecurrence rec = b.detectedRecurrences.get(i);
                    LinearLayout row = new LinearLayout(this);
                    row.setOrientation(LinearLayout.VERTICAL);
                    row.setBackgroundResource(R.drawable.bg_badge);
                    row.setPadding(12, 10, 12, 10);
                    LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                    rlp.setMargins(0, 0, 0, 8);
                    row.setLayoutParams(rlp);

                    TextView tvTitle = new TextView(this);
                    tvTitle.setText(rec.displayName + " • " + rec.cadenceLabel
                            + " (confianza " + rec.confidenceLabel + ")");
                    tvTitle.setTextSize(12);
                    tvTitle.setTypeface(null, android.graphics.Typeface.BOLD);
                    tvTitle.setTextColor(titleCol);
                    row.addView(tvTitle);

                    String avgFmt = MoneyUtils.formatMoney(rec.averageAmountMinor, rec.currencyScale, defCur.symbol);
                    String monFmt = MoneyUtils.formatMoney(rec.estimatedMonthlyMinor, rec.currencyScale, defCur.symbol);
                    String yrFmt = MoneyUtils.formatMoney(rec.estimatedAnnualMinor, rec.currencyScale, defCur.symbol);
                    TextView tvDesc = new TextView(this);
                    tvDesc.setText("Promedio: " + avgFmt + " (" + rec.occurrencesCount + " veces) • Est. "
                            + monFmt + "/mes (" + yrFmt + "/año) • Próx. estimado: " + rec.nextEstimatedDateIso
                            + (rec.alreadyTrackedAsFixed ? " • ✓ Ya registrado en Fijos" : ""));
                    tvDesc.setTextSize(11);
                    tvDesc.setTextColor(bodyCol);
                    row.addView(tvDesc);

                    if (!rec.alreadyTrackedAsFixed) {
                        Button btnTrack = new Button(this);
                        btnTrack.setText("+ Registrar como Fijo Mensual");
                        btnTrack.setTextSize(11);
                        btnTrack.setTextColor(Color.WHITE);
                        btnTrack.setBackgroundResource(R.drawable.bg_button_primary);
                        btnTrack.setMinHeight((int) (48 * getResources().getDisplayMetrics().density));
                        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                        blp.setMargins(0, 6, 0, 0);
                        btnTrack.setLayoutParams(blp);
                        btnTrack.setOnClickListener(new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                int day = 1;
                                try {
                                    if (rec.lastDateIso != null && rec.lastDateIso.length() >= 10) {
                                        day = Integer.parseInt(rec.lastDateIso.substring(8, 10));
                                    }
                                } catch (Exception ignored) {}
                                FixedTransaction ft = new FixedTransaction(
                                        rec.displayName,
                                        Transaction.TYPE_EXPENSE,
                                        rec.averageAmountMinor,
                                        rec.currencyCode,
                                        rec.currencyScale,
                                        rec.category,
                                        RecurrenceCalendarUtils.clampDesiredDay(day),
                                        DatabaseHelper.getTodayDatePrefix()
                                );
                                ft.accountId = db.getDefaultAssetAccount().id;
                                db.insertFixed(ft);
                                invalidationBus.invalidateAll();
                                Toast.makeText(MainActivity.this,
                                        "Suscripción '" + rec.displayName + "' agregada a Fijos Mensuales.",
                                        Toast.LENGTH_LONG).show();
                            }
                        });
                        row.addView(btnTrack);
                    }
                    llDetectedSubscriptionsList.addView(row);
                }
            }
        }

        if (tvSmallExpensesSummary != null && b.smallExpenses != null) {
            LocalIntelligenceEngine.SmallExpensesSummary sm = b.smallExpenses;
            String thFmt = MoneyUtils.formatMoney(sm.thresholdMinor, defCur.scale, defCur.symbol);
            if (sm.smallCount == 0) {
                tvSmallExpensesSummary.setText("Sin gastos menores o iguales a " + thFmt + " registrados en " + sm.monthYear + ".");
            } else {
                String totFmt = MoneyUtils.formatMoney(sm.smallTotalMinor, defCur.scale, defCur.symbol);
                String avgFmt = MoneyUtils.formatMoney(sm.averageTicketMinor, defCur.scale, defCur.symbol);
                String pctStr = sm.sharePercent != null ? (sm.sharePercent.toPlainString() + "%") : "0%";
                StringBuilder ssb = new StringBuilder();
                ssb.append("Gastos ≤ ").append(thFmt).append(" en ").append(sm.monthYear).append(": ")
                   .append(sm.smallCount).append(" registros • Acumulado ").append(totFmt)
                   .append(" (").append(pctStr).append(" del gasto mensual • prom. ").append(avgFmt).append(").");
                if (!sm.topDrivers.isEmpty()) {
                    ssb.append("\nPrincipales conceptos: ");
                    for (int i = 0; i < sm.topDrivers.size(); i++) {
                        LocalIntelligenceEngine.SmallExpenseBucket d = sm.topDrivers.get(i);
                        if (i > 0) ssb.append(" • ");
                        ssb.append(d.label).append(" (").append(d.count).append("× ")
                           .append(MoneyUtils.formatMoney(d.totalMinor, defCur.scale, defCur.symbol)).append(")");
                    }
                }
                tvSmallExpensesSummary.setText(ssb.toString());
            }
        }
    }

    private void showQuickReclassifyDialog(final Transaction tx) {
        final List<CategoryItem> cats = db.getAllCategories(Transaction.TYPE_EXPENSE, false);
        String[] labels = new String[cats.size()];
        for (int i = 0; i < cats.size(); i++) {
            labels[i] = cats.get(i).getFullDisplayName();
        }
        if (labels.length == 0) {
            Toast.makeText(this, "No hay categorías disponibles.", Toast.LENGTH_SHORT).show();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Corregir categoría de: " + tx.description)
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String chosen = cats.get(which).getFullDisplayName();
                        db.updateTransactionCategory(tx.id, chosen, tx.type);
                        refreshAllData();
                        refreshCategoriesView();
                        Toast.makeText(MainActivity.this, "Categoría corregida a: " + chosen, Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void styleToggleBtn(Button btn, boolean active) {
        if (btn == null) return;
        btn.setBackgroundResource(active ? R.drawable.bg_button_primary : R.drawable.bg_button_secondary);
        btn.setTextColor(active ? Color.WHITE : getThemeColor(R.color.primary_dark));
    }

    private void refreshCategoryBudgetsSection() {
        if (llCategoryBudgetsList == null) return;
        llCategoryBudgetsList.removeAllViews();

        String currentMonth = DatabaseHelper.getCurrentMonthYear();
        String todayIso = DatabaseHelper.getTodayDatePrefix();
        CurrencyItem defCur = db.getDefaultCurrency();
        long generalLimitMinor = db.getMonthlyExpenseLimitMinor();
        List<CategoryBudgetItem> budgets = db.getAllCategoryBudgets(false);
        List<Transaction> monthTxs = db.getTransactions(currentMonth, Transaction.TYPE_EXPENSE, 0);

        BudgetAnalyticsUtils.BudgetOverview overview = BudgetAnalyticsUtils.computeBudgetOverview(
                currentMonth, todayIso, generalLimitMinor, budgets, monthTxs);

        if (tvBudgetAllocationSummary != null) {
            if (budgets.isEmpty()) {
                tvBudgetAllocationSummary.setText("Sin presupuestos por categoría. Total gastado del mes: "
                        + MoneyUtils.formatMoney(overview.totalExpenseMinor, defCur.scale, defCur.symbol));
            } else {
                String sumLim = MoneyUtils.formatMoney(overview.sumCategoryLimitsMinor, defCur.scale, defCur.symbol);
                String unbud = MoneyUtils.formatMoney(overview.unbudgetedSpentMinor, defCur.scale, defCur.symbol);
                String genStr = generalLimitMinor > 0
                        ? (" • Límite general: " + MoneyUtils.formatMoney(generalLimitMinor, defCur.scale, defCur.symbol))
                        : "";
                tvBudgetAllocationSummary.setText("Suma categorías: " + sumLim + genStr + " • Gasto no presupuestado: " + unbud);
            }
        }

        if (budgets.isEmpty()) return;

        LayoutInflater inflater = LayoutInflater.from(this);
        for (int i = 0; i < budgets.size() && i < overview.categoryStatuses.size(); i++) {
            final CategoryBudgetItem item = budgets.get(i);
            final BudgetAnalyticsUtils.BudgetStatus st = overview.categoryStatuses.get(i);

            View row = inflater.inflate(R.layout.item_budget, llCategoryBudgetsList, false);
            TextView tvName = (TextView) row.findViewById(R.id.tvBudgetCatName);
            TextView tvPct = (TextView) row.findViewById(R.id.tvBudgetCatPercent);
            ProgressBar pb = (ProgressBar) row.findViewById(R.id.pbBudgetCat);
            TextView tvAmounts = (TextView) row.findViewById(R.id.tvBudgetCatAmounts);
            TextView tvDaily = (TextView) row.findViewById(R.id.tvBudgetCatDaily);
            Button btnEdit = (Button) row.findViewById(R.id.btnEditBudgetCat);
            Button btnDel = (Button) row.findViewById(R.id.btnDeleteBudgetCat);

            tvName.setText(item.categoryName);
            String pctStr = st.percentUsed != null ? (st.percentUsed.toPlainString() + "%") : "0%";
            tvPct.setText(pctStr);
            tvPct.setTextColor(getThemeColor(st.isOverBudget ? R.color.expense_dark : (st.reached80 ? R.color.warning_dark : R.color.primary_dark)));
            pb.setProgress(st.percentUsed != null ? Math.min(100, Math.max(0, st.percentUsed.intValue())) : 0);

            String spentFmt = MoneyUtils.formatMoney(st.spentMinor, defCur.scale, defCur.symbol);
            String planFmt = MoneyUtils.formatMoney(st.plannedMinor, defCur.scale, defCur.symbol);
            if (st.isOverBudget) {
                String overFmt = MoneyUtils.formatMoney(st.overBudgetMinor, defCur.scale, defCur.symbol);
                tvAmounts.setText("Gastado: " + spentFmt + " / " + planFmt + "  •  ⚠️ Sobregasto: -" + overFmt);
                tvAmounts.setTextColor(getThemeColor(R.color.expense_dark));
                tvDaily.setText("Disponible diario: " + MoneyUtils.formatMoney(0L, defCur.scale, defCur.symbol) + " (presupuesto excedido)");
            } else {
                String remFmt = MoneyUtils.formatMoney(st.remainingMinor, defCur.scale, defCur.symbol);
                String dailyFmt = MoneyUtils.formatMoney(st.dailyAvailableMinor, defCur.scale, defCur.symbol);
                tvAmounts.setText("Gastado: " + spentFmt + " / " + planFmt + "  •  Restante: " + remFmt);
                tvDaily.setText("Disponible diario: " + dailyFmt + "/día (" + st.daysRemainingIncludingToday + " día(s) incl. hoy)");
            }

            btnEdit.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { showAddOrEditCategoryBudgetDialog(item); }
            });
            btnDel.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    new AlertDialog.Builder(MainActivity.this)
                            .setTitle("Eliminar presupuesto")
                            .setMessage("¿Eliminar el presupuesto mensual para \"" + item.categoryName + "\"?")
                            .setPositiveButton("Eliminar", new DialogInterface.OnClickListener() {
                                @Override public void onClick(DialogInterface dialog, int which) {
                                    db.deleteCategoryBudget(item.id);
                                    refreshCategoryBudgetsSection();
                                }
                            })
                            .setNegativeButton("Cancelar", null)
                            .show();
                }
            });

            llCategoryBudgetsList.addView(row);
        }
    }

    private void showAddOrEditCategoryBudgetDialog(final CategoryBudgetItem existing) {
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_add_budget, null);
        final EditText etCat = (EditText) view.findViewById(R.id.etBudgetCategoryName);
        final EditText etLimit = (EditText) view.findViewById(R.id.etBudgetLimitAmount);
        final CheckBox cb80 = (CheckBox) view.findViewById(R.id.cbBudgetAlert80);
        final CheckBox cb100 = (CheckBox) view.findViewById(R.id.cbBudgetAlert100);

        final CurrencyItem defCur = db.getDefaultCurrency();
        final MoneyUtils.DecimalConvention budConv = getActiveDecimalConvention();
        configureAmountEditText(etLimit, defCur.scale, false);
        if (existing != null) {
            etCat.setText(existing.categoryName);
            etLimit.setText(MoneyUtils.formatMinorForFormInput(existing.limitMinor, defCur.scale, budConv));
            cb80.setChecked(existing.alert80Enabled);
            cb100.setChecked(existing.alert100Enabled);
        }

        new AlertDialog.Builder(this)
                .setTitle(existing != null ? "✎ Editar Presupuesto por Categoría" : "🎯 Nuevo Presupuesto por Categoría")
                .setView(view)
                .setPositiveButton("Guardar", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String catName = etCat.getText().toString().trim();
                        String amtStr = etLimit.getText().toString().trim();
                        if (catName.isEmpty()) {
                            Toast.makeText(MainActivity.this, "Ingresa una categoría.", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        try {
                            long limMinor = MoneyUtils.parseFormPositiveMajorToMinor(amtStr, defCur.scale, budConv);
                            CategoryBudgetItem item = existing != null ? existing : new CategoryBudgetItem();
                            item.categoryName = catName;
                            item.limitMinor = limMinor;
                            item.currencyCode = defCur.code;
                            item.currencyScale = defCur.scale;
                            item.alert80Enabled = cb80.isChecked();
                            item.alert100Enabled = cb100.isChecked();
                            db.saveOrUpdateCategoryBudget(item);
                            BudgetManager.checkBudgetAndNotify(MainActivity.this);
                            invalidationBus.invalidatePlanningChange();
                            Toast.makeText(MainActivity.this, "Presupuesto guardado", Toast.LENGTH_SHORT).show();
                        } catch (Exception e) {
                            Toast.makeText(MainActivity.this, "Monto inválido: " + e.getMessage(), Toast.LENGTH_LONG).show();
                        }
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void startExportCsvFile() {
        try {
            Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("text/csv");
            String dateStamp = new SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(new Date());
            intent.putExtra(Intent.EXTRA_TITLE, "ControlDeGastos_" + dateStamp + ".csv");
            startActivityForResult(intent, REQ_EXPORT_CSV_FILE);
        } catch (Exception e) {
            Toast.makeText(this, "No se pudo abrir el selector de archivos: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void startImportCsvFile() {
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            startActivityForResult(intent, REQ_IMPORT_CSV_FILE);
        } catch (Exception e) {
            Toast.makeText(this, "No se pudo abrir el selector de archivos: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void validateAndPreviewCsvImport(final String csvContent) {
        final MoneyUtils.DecimalConvention activeConv = getActiveDecimalConvention();
        taskDispatcher.submitLatestRead("csv_import_preview", new Callable<CsvImportUtils.CsvImportPlan>() {
            @Override
            public CsvImportUtils.CsvImportPlan call() {
                CurrencyItem defCur = db.getDefaultCurrency();
                AccountItem defAcct = db.getDefaultAssetAccount();
                Map<String, Long> acctByName = new java.util.HashMap<>();
                for (AccountItem a : db.getAllAccounts(true)) {
                    if (a != null && a.name != null) {
                        acctByName.put(a.name.trim().toLowerCase(Locale.ROOT), a.id);
                    }
                }
                return CsvImportUtils.prepareImportPlan(
                        csvContent,
                        activeConv,
                        defCur.code,
                        defCur.scale,
                        defAcct != null ? defAcct.id : null,
                        acctByName,
                        db.getAllTransactionUuids(),
                        db.getTransactions(null, null, 0)
                );
            }
        }, new AsyncTaskDispatcher.Callback<CsvImportUtils.CsvImportPlan>() {
            @Override
            public void onSuccess(CsvImportUtils.CsvImportPlan plan) {
                if (isFinishing() || plan == null) return;
                showCsvImportPreviewDialog(plan);
            }

            @Override
            public void onError(Exception e) {
                if (isFinishing()) return;
                if (tvBackupStatus != null) tvBackupStatus.setText("❌ CSV rechazado (sin cambios): " + e.getMessage());
                Toast.makeText(MainActivity.this, "CSV inválido: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        });
    }

    private void showCsvImportPreviewDialog(final CsvImportUtils.CsvImportPlan plan) {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(40, 24, 40, 12);

        StringBuilder sb = new StringBuilder();
        sb.append("Filas leídas: ").append(plan.totalDataRows).append("\n")
          .append("• Nuevos movimientos válidos: ").append(plan.validNewTransactions.size()).append("\n")
          .append("• Duplicados exactos (UUID) omitidos: ").append(plan.exactUuidDuplicateCount).append("\n")
          .append("• Posibles duplicados (fecha+monto+concepto): ").append(plan.probableDuplicateTransactions.size()).append("\n")
          .append("• Filas con advertencias/errores omitidas: ").append(plan.rowErrors.size());

        if (!plan.rowErrors.isEmpty()) {
            sb.append("\n\nDetalle (primeras advertencias):\n");
            int maxErr = Math.min(5, plan.rowErrors.size());
            for (int i = 0; i < maxErr; i++) {
                sb.append("- ").append(plan.rowErrors.get(i)).append("\n");
            }
        }

        TextView tv = new TextView(this);
        tv.setText(sb.toString().trim());
        tv.setTextSize(12);
        layout.addView(tv);

        final CheckBox cbIncludeProbableDupes = new CheckBox(this);
        if (!plan.probableDuplicateTransactions.isEmpty()) {
            cbIncludeProbableDupes.setText("Incluir también los " + plan.probableDuplicateTransactions.size()
                    + " posibles duplicados (desmarcado por defecto para evitar repetir movimientos).");
            cbIncludeProbableDupes.setChecked(false);
            cbIncludeProbableDupes.setTextSize(11);
            layout.addView(cbIncludeProbableDupes);
        }

        new AlertDialog.Builder(this)
                .setTitle("📥 Vista Previa de Importación CSV")
                .setView(layout)
                .setPositiveButton("Importar Atómicamente", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        final List<Transaction> toInsert = new ArrayList<>(plan.validNewTransactions);
                        if (!plan.probableDuplicateTransactions.isEmpty() && cbIncludeProbableDupes.isChecked()) {
                            toInsert.addAll(plan.probableDuplicateTransactions);
                        }
                        if (toInsert.isEmpty()) {
                            Toast.makeText(MainActivity.this, "No hay filas nuevas para importar.", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        if (tvBackupStatus != null) tvBackupStatus.setText("⏳ Importando movimientos CSV...");
                        taskDispatcher.submitSerializedAction("csv_import_commit", new Callable<Integer>() {
                            @Override
                            public Integer call() {
                                return db.importTransactionsAtomic(toInsert);
                            }
                        }, new AsyncTaskDispatcher.Callback<Integer>() {
                            @Override
                            public void onSuccess(Integer count) {
                                if (isFinishing()) return;
                                invalidationBus.invalidateLedgerChange();
                                String msg = "✅ CSV importado: " + count + " movimiento(s) agregado(s).";
                                if (tvBackupStatus != null) tvBackupStatus.setText(msg);
                                Toast.makeText(MainActivity.this, msg, Toast.LENGTH_LONG).show();
                            }

                            @Override
                            public void onError(Exception e) {
                                if (isFinishing()) return;
                                if (tvBackupStatus != null) tvBackupStatus.setText("❌ Fallo revertido en importación CSV: " + e.getMessage());
                                Toast.makeText(MainActivity.this, "Error en CSV: " + e.getMessage(), Toast.LENGTH_LONG).show();
                            }
                        });
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void shareCsvSafely() {
        if (tvBackupStatus != null) tvBackupStatus.setText("⏳ Generando archivo CSV UTF-8...");
        backupCoordinator.buildCsvForShareAsync(new AsyncTaskDispatcher.Callback<BackupCoordinator.CsvExportResult>() {
            @Override
            public void onSuccess(BackupCoordinator.CsvExportResult res) {
                if (isFinishing() || res == null) return;
                Intent sendIntent = new Intent(Intent.ACTION_SEND);
                sendIntent.setType("text/csv");
                sendIntent.putExtra(Intent.EXTRA_SUBJECT, "Control de Gastos Argon — Exportación CSV");
                sendIntent.putExtra(Intent.EXTRA_TEXT, res.csvContent);
                startActivity(Intent.createChooser(sendIntent, "Compartir CSV de movimientos"));
                if (tvBackupStatus != null) {
                    tvBackupStatus.setText("✅ CSV UTF-8 listo (" + res.exportedCount + " movimientos).");
                }
            }

            @Override
            public void onError(Exception e) {
                if (isFinishing()) return;
                Toast.makeText(MainActivity.this, "Error al compartir CSV: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        });
    }

    // ==================== PHASE 4: PROJECTIONS (30/60/90D), SAVINGS GOALS & FINANCIAL CALENDAR ====================

    private void refreshProjectionSection() {
        if (tvProjectionSummary == null) return;
        styleToggleBtn(btnProj30, projectionHorizonDays == 30);
        styleToggleBtn(btnProj60, projectionHorizonDays == 60);
        styleToggleBtn(btnProj90, projectionHorizonDays == 90);
        if (btnProjectionClearScenario != null) {
            btnProjectionClearScenario.setVisibility(activeScenario != null ? View.VISIBLE : View.GONE);
        }

        CurrencyItem defCur = db.getDefaultCurrency();
        int baseScale = defCur != null ? defCur.scale : 2;
        String sym = defCur != null ? defCur.symbol : "Q";
        String todayIso = DatabaseHelper.getTodayDatePrefix();
        DatabaseHelper.NetWorthSummary nw = db.getNetWorthSummaryMinor();

        FinancialPlanningUtils.ProjectionResult proj = FinancialPlanningUtils.computeCashFlowProjection(
                todayIso, projectionHorizonDays, nw.liquidAssetsBaseMinor,
                db.getAllFixed(), db.getAppliedOccurrenceKeysSet(),
                db.getAllReminders(), db.getAllAccounts(false),
                db.getCreditCardDebtsBaseMap(), db.getCurrencyRatesToBaseMap(),
                baseScale, activeScenario);

        StringBuilder sb = new StringBuilder();
        sb.append(proj.isScenario ? "🧪 Escenario: " + proj.scenarioLabel : "📌 Base confirmada")
          .append(" (").append(proj.startDateIso).append(" → ").append(proj.endDateIso).append(")\n")
          .append("• Liquidez inicial: ").append(MoneyUtils.formatMoney(proj.startingLiquidMinor, baseScale, sym)).append("\n")
          .append("• Ingresos previstos: +").append(MoneyUtils.formatMoney(proj.totalProjectedIncomeMinor, baseScale, sym)).append("\n")
          .append("• Compromisos previstos: −").append(MoneyUtils.formatMoney(proj.totalProjectedExpenseMinor, baseScale, sym))
          .append(" (").append(proj.pendingEvents.size()).append(" evento(s))\n")
          .append("• Saldo proyectado final: ").append(MoneyUtils.formatMoney(proj.endingBalanceMinor, baseScale, sym)).append("\n")
          .append("• Saldo mínimo proyectado: ").append(MoneyUtils.formatMoney(proj.minProjectedBalanceMinor, baseScale, sym))
          .append(" (el ").append(proj.minBalanceDateIso).append(")");

        if (proj.hasDeficitRisk()) {
            sb.append("\n⚠️ Alerta de déficit estimado a partir del ").append(proj.firstDeficitDateIso);
            tvProjectionSummary.setTextColor(getThemeColor(R.color.expense_dark));
        } else {
            tvProjectionSummary.setTextColor(getThemeColor(R.color.text_primary));
        }
        tvProjectionSummary.setText(sb.toString());

        if (tvProjectionAssumptions != null) {
            StringBuilder asb = new StringBuilder("Supuestos del cálculo:\n");
            for (String a : proj.assumptions) {
                asb.append("• ").append(a).append("\n");
            }
            tvProjectionAssumptions.setText(asb.toString().trim());
        }
    }

    private void showProjectionScenarioDialog() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(40, 24, 40, 12);

        final EditText etLabel = new EditText(this);
        etLabel.setHint("Nombre del escenario (ej. Compra imprevista)");
        etLabel.setText(activeScenario != null ? activeScenario.label : "Escenario temporal");
        layout.addView(etLabel);

        final CurrencyItem defCur = db.getDefaultCurrency();
        final MoneyUtils.DecimalConvention scenConv = getActiveDecimalConvention();
        final EditText etExtraExp = new EditText(this);
        etExtraExp.setHint("Gasto único extra estimado (ej. " + MoneyUtils.formatExampleForConvention(scenConv, defCur.scale) + ")");
        etExtraExp.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        configureAmountEditText(etExtraExp, defCur.scale, false);
        layout.addView(etExtraExp);

        final EditText etExtraInc = new EditText(this);
        etExtraInc.setHint("Ingreso único extra estimado (ej. 0)");
        etExtraInc.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        configureAmountEditText(etExtraInc, defCur.scale, false);
        layout.addView(etExtraInc);

        TextView note = new TextView(this);
        note.setText("Simulación 100% temporal en memoria: nunca modifica tus saldos ni guarda movimientos reales.");
        note.setTextSize(11);
        note.setTextColor(getThemeColor(R.color.text_secondary));
        note.setPadding(0, 12, 0, 0);
        layout.addView(note);

        new AlertDialog.Builder(this)
                .setTitle("🧪 Simular Escenario de Flujo")
                .setView(layout)
                .setPositiveButton("Simular", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String lbl = etLabel.getText().toString().trim();
                        if (lbl.isEmpty()) lbl = "Escenario temporal";
                        long extraExp = 0L;
                        long extraInc = 0L;
                        try {
                            String eStr = etExtraExp.getText().toString().trim();
                            if (!eStr.isEmpty() && !"0".equals(eStr)) {
                                extraExp = MoneyUtils.parseFormNonNegativeMajorToMinor(eStr, defCur.scale, scenConv);
                            }
                            String iStr = etExtraInc.getText().toString().trim();
                            if (!iStr.isEmpty() && !"0".equals(iStr)) {
                                extraInc = MoneyUtils.parseFormNonNegativeMajorToMinor(iStr, defCur.scale, scenConv);
                            }
                        } catch (Exception e) {
                            Toast.makeText(MainActivity.this, "Monto de escenario inválido: " + e.getMessage(), Toast.LENGTH_LONG).show();
                            return;
                        }
                        activeScenario = new FinancialPlanningUtils.ScenarioAdjustment(lbl, extraInc, extraExp, 0L);
                        refreshProjectionSection();
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void refreshSavingsGoalsSection() {
        if (llSavingsGoalsList == null) return;
        llSavingsGoalsList.removeAllViews();

        CurrencyItem defCur = db.getDefaultCurrency();
        int baseScale = defCur != null ? defCur.scale : 2;
        String sym = defCur != null ? defCur.symbol : "Q";
        String todayIso = DatabaseHelper.getTodayDatePrefix();

        List<SavingsGoalItem> goals = db.getAllSavingsGoals(false);
        DatabaseHelper.NetWorthSummary nw = db.getNetWorthSummaryMinor();
        long unallocatedMinor = FinancialPlanningUtils.computeUnallocatedLiquidityMinor(
                nw.liquidAssetsBaseMinor, goals, db.getCurrencyRatesToBaseMap(), baseScale);

        if (tvGoalsLiquidityStatus != null) {
            if (unallocatedMinor < 0) {
                tvGoalsLiquidityStatus.setText("⚠️ Metas exceden liquidez actual por "
                        + MoneyUtils.formatMoney(Math.abs(unallocatedMinor), baseScale, sym));
                tvGoalsLiquidityStatus.setTextColor(getThemeColor(R.color.expense_dark));
            } else {
                tvGoalsLiquidityStatus.setText("Liquidez libre sin asignar a metas: "
                        + MoneyUtils.formatMoney(unallocatedMinor, baseScale, sym));
                tvGoalsLiquidityStatus.setTextColor(getThemeColor(R.color.text_secondary));
            }
        }

        if (goals.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("No tienes metas de ahorro todavía. Crea una para asignar ahorros sin afectar tus gastos del mes.");
            empty.setTextSize(12);
            empty.setTextColor(getThemeColor(R.color.text_secondary));
            empty.setPadding(8, 12, 8, 8);
            llSavingsGoalsList.addView(empty);
            return;
        }

        LayoutInflater inflater = LayoutInflater.from(this);
        for (final SavingsGoalItem g : goals) {
            View row = inflater.inflate(R.layout.item_savings_goal, llSavingsGoalsList, false);
            TextView tvName = (TextView) row.findViewById(R.id.tvGoalName);
            TextView tvPct = (TextView) row.findViewById(R.id.tvGoalPercent);
            ProgressBar pb = (ProgressBar) row.findViewById(R.id.pbGoalProgress);
            TextView tvAmts = (TextView) row.findViewById(R.id.tvGoalAmounts);
            TextView tvReq = (TextView) row.findViewById(R.id.tvGoalRequirement);
            Button btnContrib = (Button) row.findViewById(R.id.btnGoalContribute);
            Button btnWithdraw = (Button) row.findViewById(R.id.btnGoalWithdraw);
            Button btnDelete = (Button) row.findViewById(R.id.btnGoalDelete);

            tvName.setText(g.isCompleted() ? "🏆 " + g.name : "🎯 " + g.name);
            BigDecimal pct = g.getProgressPercent();
            tvPct.setText(pct.toPlainString() + "%");
            pb.setProgress(Math.min(100, Math.max(0, pct.intValue())));

            String gSym = db.getCurrencySymbol(g.currencyCode);
            tvAmts.setText("Acumulado: " + MoneyUtils.formatMoney(g.savedAmountMinor, g.currencyScale, gSym)
                    + " / " + MoneyUtils.formatMoney(g.targetAmountMinor, g.currencyScale, gSym)
                    + " • Falta: " + MoneyUtils.formatMoney(g.getRemainingMinor(), g.currencyScale, gSym));

            FinancialPlanningUtils.GoalRequirement req = FinancialPlanningUtils.computeGoalRequirement(g, todayIso);
            if (g.isCompleted()) {
                tvReq.setText("¡Meta completada!");
                tvReq.setTextColor(getThemeColor(R.color.income_dark));
            } else if (g.targetDate != null && !g.targetDate.isEmpty()) {
                if (req.isPastTargetDate) {
                    tvReq.setText("Fecha objetivo alcanzada (" + g.targetDate + ") • Faltan "
                            + MoneyUtils.formatMoney(req.remainingMinor, g.currencyScale, gSym));
                    tvReq.setTextColor(getThemeColor(R.color.expense_dark));
                } else {
                    tvReq.setText("Meta: " + g.targetDate + " (" + req.daysRemaining + "d) • Aporte sugerido: "
                            + MoneyUtils.formatMoney(req.requiredMonthlyMinor, g.currencyScale, gSym) + "/mes ("
                            + MoneyUtils.formatMoney(req.requiredDailyMinor, g.currencyScale, gSym) + "/día)");
                }
            } else {
                tvReq.setText("Sin fecha objetivo fija • Aporte libre sin contar como gasto");
            }

            btnContrib.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { showGoalContributionDialog(g, GoalContributionItem.TYPE_CONTRIBUTE); }
            });
            btnWithdraw.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { showGoalContributionDialog(g, GoalContributionItem.TYPE_WITHDRAW); }
            });
            btnWithdraw.setEnabled(g.savedAmountMinor > 0);
            btnWithdraw.setAlpha(g.savedAmountMinor > 0 ? 1f : 0.45f);
            btnDelete.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    new AlertDialog.Builder(MainActivity.this)
                            .setTitle("Archivar / Eliminar Meta")
                            .setMessage("¿Archivar o eliminar la meta \"" + g.name + "\"? Esto no borra dinero real de tus cuentas.")
                            .setPositiveButton("Confirmar", new DialogInterface.OnClickListener() {
                                @Override public void onClick(DialogInterface dialog, int which) {
                                    db.deleteOrArchiveSavingsGoal(g.id);
                                    refreshSavingsGoalsSection();
                                }
                            })
                            .setNegativeButton("Cancelar", null)
                            .show();
                }
            });

            llSavingsGoalsList.addView(row);
        }
    }

    private void showAddOrEditSavingsGoalDialog(final SavingsGoalItem existing) {
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_add_goal, null);
        final EditText etName = (EditText) view.findViewById(R.id.etGoalName);
        final EditText etTarget = (EditText) view.findViewById(R.id.etGoalTargetAmount);
        final EditText etDate = (EditText) view.findViewById(R.id.etGoalTargetDate);
        final CurrencyItem defCur = db.getDefaultCurrency();
        final MoneyUtils.DecimalConvention goalConv = getActiveDecimalConvention();
        configureAmountEditText(etTarget, defCur.scale, false);

        if (existing != null) {
            etName.setText(existing.name);
            etTarget.setText(MoneyUtils.formatMinorForFormInput(existing.targetAmountMinor, defCur.scale, goalConv));
            etDate.setText(existing.targetDate);
        }

        new AlertDialog.Builder(this)
                .setTitle(existing != null ? "✎ Editar Meta de Ahorro" : "🎯 Nueva Meta de Ahorro")
                .setView(view)
                .setPositiveButton("Guardar", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String name = etName.getText().toString().trim();
                        String amtStr = etTarget.getText().toString().trim();
                        String targetDate = etDate.getText().toString().trim();
                        if (name.isEmpty()) {
                            Toast.makeText(MainActivity.this, "Ingresa un nombre para la meta.", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        if (!targetDate.isEmpty()) {
                            try {
                                RecurrenceCalendarUtils.parseYearMonthDay(targetDate);
                            } catch (Exception e) {
                                Toast.makeText(MainActivity.this, "Usa formato de fecha AAAA-MM-DD.", Toast.LENGTH_LONG).show();
                                return;
                            }
                        }
                        try {
                            long targetMinor = MoneyUtils.parseFormPositiveMajorToMinor(amtStr, defCur.scale, goalConv);
                            SavingsGoalItem g = existing != null ? existing : new SavingsGoalItem();
                            g.name = name;
                            g.targetAmountMinor = targetMinor;
                            g.currencyCode = defCur.code;
                            g.currencyScale = defCur.scale;
                            g.targetDate = targetDate;
                            db.saveOrUpdateSavingsGoal(g);
                            invalidationBus.invalidatePlanningChange();
                            Toast.makeText(MainActivity.this, "Meta guardada", Toast.LENGTH_SHORT).show();
                        } catch (Exception e) {
                            Toast.makeText(MainActivity.this, "Monto inválido: " + e.getMessage(), Toast.LENGTH_LONG).show();
                        }
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void showGoalContributionDialog(final SavingsGoalItem goal, final String type) {
        final boolean isWithdraw = GoalContributionItem.TYPE_WITHDRAW.equals(type);
        final MoneyUtils.DecimalConvention contribConv = getActiveDecimalConvention();
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(40, 24, 40, 12);

        final EditText etAmt = new EditText(this);
        etAmt.setHint((isWithdraw ? "Monto a retirar / desasignar" : "Monto a aportar a la meta")
                + " (ej. " + MoneyUtils.formatExampleForConvention(contribConv, goal.currencyScale) + ")");
        etAmt.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        configureAmountEditText(etAmt, goal.currencyScale, false);
        layout.addView(etAmt);

        final EditText etNote = new EditText(this);
        etNote.setHint("Nota opcional");
        layout.addView(etNote);

        CurrencyItem defCur = db.getDefaultCurrency();
        int baseScale = defCur != null ? defCur.scale : 2;
        final long unallocatedMinor = FinancialPlanningUtils.computeUnallocatedLiquidityMinor(
                db.getNetWorthSummaryMinor().liquidAssetsBaseMinor,
                db.getAllSavingsGoals(false),
                db.getCurrencyRatesToBaseMap(),
                baseScale);

        TextView hint = new TextView(this);
        hint.setText(isWithdraw
                ? "Disponible en esta meta: " + MoneyUtils.formatMoney(goal.savedAmountMinor, goal.currencyScale, db.getCurrencySymbol(goal.currencyCode))
                : "Liquidez libre sin asignar a otras metas: " + MoneyUtils.formatMoney(Math.max(0L, unallocatedMinor), baseScale, defCur.symbol)
                + "\nEste aporte NO se contabiliza como gasto del mes.");
        hint.setTextSize(11);
        hint.setTextColor(getThemeColor(R.color.text_secondary));
        hint.setPadding(0, 10, 0, 0);
        layout.addView(hint);

        new AlertDialog.Builder(this)
                .setTitle((isWithdraw ? "− Retirar de " : "+ Aportar a ") + goal.name)
                .setView(layout)
                .setPositiveButton(isWithdraw ? "Retirar" : "Aportar", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        try {
                            long amtMinor = MoneyUtils.parseFormPositiveMajorToMinor(
                                    etAmt.getText().toString().trim(), goal.currencyScale, contribConv);
                            if (!isWithdraw && amtMinor > unallocatedMinor) {
                                Toast.makeText(MainActivity.this,
                                        "No hay suficiente liquidez libre sin asignar para evitar contar el mismo dinero dos veces.",
                                        Toast.LENGTH_LONG).show();
                                return;
                            }
                            db.recordGoalContributionAtomic(goal.id, type, amtMinor, etNote.getText().toString(), null);
                            if (!isWithdraw && financialPet != null) {
                                boolean nowCompleted = (goal.savedAmountMinor + amtMinor) >= goal.targetAmountMinor
                                        && goal.targetAmountMinor > 0;
                                financialPet.onSavingsGoalMilestone(goal.uuid, false);
                                if (nowCompleted) {
                                    financialPet.onSavingsGoalMilestone(goal.uuid, true);
                                }
                            }
                            invalidationBus.invalidatePlanningChange();
                            Toast.makeText(MainActivity.this,
                                    isWithdraw ? "Retiro de meta registrado" : "Aporte registrado (sin afectar gastos globales)",
                                    Toast.LENGTH_SHORT).show();
                        } catch (Exception e) {
                            Toast.makeText(MainActivity.this, "Error: " + e.getMessage(), Toast.LENGTH_LONG).show();
                        }
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void refreshFinancialCalendarSection() {
        if (tvFinancialCalendarSummary == null) return;
        CurrencyItem defCur = db.getDefaultCurrency();
        int baseScale = defCur != null ? defCur.scale : 2;
        String sym = defCur != null ? defCur.symbol : "Q";
        String todayIso = DatabaseHelper.getTodayDatePrefix();
        String monthStart = DatabaseHelper.getCurrentMonthYear() + "-01";
        String windowEnd = FinancialPlanningUtils.addDaysIso(todayIso, 30);

        List<FinancialPlanningUtils.CalendarEvent> events = FinancialPlanningUtils.buildCalendarEvents(
                todayIso, monthStart, windowEnd,
                db.getAllFixed(), db.getAppliedOccurrenceKeysSet(),
                db.getAllReminders(), db.getAllAccounts(false),
                db.getCreditCardDebtsBaseMap(), db.getCurrencyRatesToBaseMap(),
                baseScale);

        if (events.isEmpty()) {
            tvFinancialCalendarSummary.setText("Sin pagos recurrentes, vencimientos de tarjeta ni recordatorios en este período.");
            return;
        }

        StringBuilder sb = new StringBuilder();
        int shown = 0;
        for (FinancialPlanningUtils.CalendarEvent ev : events) {
            if (shown > 0) sb.append("\n");
            String badge = FinancialPlanningUtils.STATUS_PAID.equals(ev.status) ? "✅ PAGADO"
                    : (FinancialPlanningUtils.STATUS_OVERDUE.equals(ev.status) ? "🔴 VENCIDO" : "🟡 PENDIENTE");
            String sign = ev.isIncome ? "+" : "−";
            sb.append(ev.dateIso).append(" · [").append(badge).append("] ")
              .append(ev.title).append(" (").append(sign)
              .append(MoneyUtils.formatMoney(ev.amountBaseMinor, baseScale, sym)).append(")");
            shown++;
            if (shown >= 12) {
                sb.append("\n... y ").append(events.size() - shown).append(" evento(s) más.");
                break;
            }
        }
        tvFinancialCalendarSummary.setText(sb.toString());
    }
}
