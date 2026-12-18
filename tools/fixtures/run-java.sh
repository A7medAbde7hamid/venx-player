#!/bin/bash
# Fixture tests for the Android transfer policy, run with a plain JDK.
# They use no network, no device and no Android classes.
set -e
cd "$(dirname "$0")/../.."
JAVAC=${JAVA_HOME:+$JAVA_HOME/bin/}javac
JAVA=${JAVA_HOME:+$JAVA_HOME/bin/}java
out=$(mktemp -d)
"$JAVAC" -encoding UTF-8 -d "$out" android/app/src/main/java/com/venx/music/WifiTransferPolicy.java tools/fixtures/WifiTransferPolicyTest.java
"$JAVA" -cp "$out" com.venx.music.WifiTransferPolicyTest
rm -rf "$out"
