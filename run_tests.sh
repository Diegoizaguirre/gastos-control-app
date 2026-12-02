#!/usr/bin/env bash
set -e

PROJECT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
JAVAC=/home/izaguirre/tools/jdk17/bin/javac
JAVA=/home/izaguirre/tools/jdk17/bin/java

cd "$PROJECT_DIR"
rm -rf test_bin
mkdir -p test_bin

"$JAVAC" -d test_bin \
    src/com/controlgastos/argon/MoneyUtils.java \
    src/com/controlgastos/argon/BackupCrypto.java \
    src/com/controlgastos/argon/RecurrenceCalendarUtils.java \
    src/com/controlgastos/argon/NotificationIdempotencyUtils.java \
    src/com/controlgastos/argon/AccountItem.java \
    src/com/controlgastos/argon/CategoryItem.java \
    src/com/controlgastos/argon/TransferItem.java \
    src/com/controlgastos/argon/MerchantRuleItem.java \
    src/com/controlgastos/argon/Transaction.java \
    src/com/controlgastos/argon/AccountLedgerUtils.java \
    src/com/controlgastos/argon/CategoryBudgetItem.java \
    src/com/controlgastos/argon/BudgetAnalyticsUtils.java \
    src/com/controlgastos/argon/TransactionFilterUtils.java \
    src/com/controlgastos/argon/CsvExportUtils.java \
    src/com/controlgastos/argon/FixedTransaction.java \
    src/com/controlgastos/argon/ReminderItem.java \
    src/com/controlgastos/argon/FinancialPetCore.java \
    src/com/controlgastos/argon/SavingsGoalItem.java \
    src/com/controlgastos/argon/GoalContributionItem.java \
    src/com/controlgastos/argon/FinancialPlanningUtils.java \
    src/com/controlgastos/argon/LocalAnalyticsEngine.java \
    tests/Phase1TestSuite.java \
    tests/Phase2TestSuite.java \
    tests/Phase3TestSuite.java \
    tests/Phase4TestSuite.java \
    tests/Phase5TestSuite.java

"$JAVA" -cp test_bin com.controlgastos.argon.Phase1TestSuite
"$JAVA" -cp test_bin com.controlgastos.argon.Phase2TestSuite
"$JAVA" -cp test_bin com.controlgastos.argon.Phase3TestSuite
"$JAVA" -cp test_bin com.controlgastos.argon.Phase4TestSuite
"$JAVA" -cp test_bin com.controlgastos.argon.Phase5TestSuite
rm -rf test_bin
