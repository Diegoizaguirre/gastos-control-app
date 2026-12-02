#!/usr/bin/env bash
set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$PROJECT_DIR"

# Carga configuración local opcional (ignorada por Git)
if [ -f "$PROJECT_DIR/local.properties" ]; then
    while IFS='=' read -r raw_k raw_v || [ -n "$raw_k" ]; do
        case "$raw_k" in
            ""|\#*) continue ;;
        esac
        k="$(echo "$raw_k" | tr -d '[:space:]')"
        if [ -z "${!k:-}" ]; then
            export "$k=$raw_v"
        fi
    done < "$PROJECT_DIR/local.properties"
fi

if [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/javac" ]; then
    JAVAC="$JAVA_HOME/bin/javac"
    JAVA="$JAVA_HOME/bin/java"
else
    JAVAC="$(command -v javac || true)"
    JAVA="$(command -v java || true)"
fi

if [ -z "${JAVAC:-}" ] || [ -z "${JAVA:-}" ]; then
    echo "❌ Error: No se encontró javac/java. Exporta JAVA_HOME o configúralo en local.properties." >&2
    exit 1
fi

rm -rf test_bin
mkdir -p test_bin

CORE_SOURCES=(
    src/com/controlgastos/argon/MoneyUtils.java
    src/com/controlgastos/argon/BackupCrypto.java
    src/com/controlgastos/argon/AtomicSnapshotStore.java
    src/com/controlgastos/argon/RecurrenceCalendarUtils.java
    src/com/controlgastos/argon/NotificationIdempotencyUtils.java
    src/com/controlgastos/argon/AccountItem.java
    src/com/controlgastos/argon/CategoryItem.java
    src/com/controlgastos/argon/CurrencyItem.java
    src/com/controlgastos/argon/PendingNotificationItem.java
    src/com/controlgastos/argon/TransferItem.java
    src/com/controlgastos/argon/MerchantRuleItem.java
    src/com/controlgastos/argon/Transaction.java
    src/com/controlgastos/argon/AccountLedgerUtils.java
    src/com/controlgastos/argon/CategoryBudgetItem.java
    src/com/controlgastos/argon/BudgetAnalyticsUtils.java
    src/com/controlgastos/argon/TransactionFilterUtils.java
    src/com/controlgastos/argon/CsvExportUtils.java
    src/com/controlgastos/argon/CsvImportUtils.java
    src/com/controlgastos/argon/FixedTransaction.java
    src/com/controlgastos/argon/ReminderItem.java
    src/com/controlgastos/argon/FinancialPetCore.java
    src/com/controlgastos/argon/SavingsGoalItem.java
    src/com/controlgastos/argon/GoalContributionItem.java
    src/com/controlgastos/argon/FinancialPlanningUtils.java
    src/com/controlgastos/argon/LocalAnalyticsEngine.java
    src/com/controlgastos/argon/domain/DashboardSnapshot.java
    src/com/controlgastos/argon/domain/TransactionsPageSnapshot.java
    src/com/controlgastos/argon/domain/ContrastUtils.java
    src/com/controlgastos/argon/domain/LocalIntelligenceEngine.java
    src/com/controlgastos/argon/presentation/DomainInvalidationBus.java
    src/com/controlgastos/argon/backup/CloudSafBackupPolicy.java
)

EXISTING_CORE=()
for f in "${CORE_SOURCES[@]}"; do
    [ -f "$f" ] && EXISTING_CORE+=("$f")
done

TEST_SOURCES=()
for suite in tests/Phase*TestSuite.java; do
    [ -f "$suite" ] && TEST_SOURCES+=("$suite")
done

"$JAVAC" -d test_bin -source 8 -target 8 "${EXISTING_CORE[@]}" "${TEST_SOURCES[@]}"

for suite in "${TEST_SOURCES[@]}"; do
    cls="$(basename "$suite" .java)"
    "$JAVA" -cp test_bin "com.controlgastos.argon.$cls"
done

rm -rf test_bin
