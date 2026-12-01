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
    tests/Phase1TestSuite.java \
    tests/Phase2TestSuite.java

"$JAVA" -cp test_bin com.controlgastos.argon.Phase1TestSuite
"$JAVA" -cp test_bin com.controlgastos.argon.Phase2TestSuite
rm -rf test_bin
