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
    tests/Phase1TestSuite.java

"$JAVA" -cp test_bin com.controlgastos.argon.Phase1TestSuite
rm -rf test_bin
