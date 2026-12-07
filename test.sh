#!/bin/sh
# Compiles the server and the tests, then runs every test (no downloads needed).
set -e
cd "$(dirname "$0")"
rm -rf build/test-classes
mkdir -p build/test-classes
javac --release 21 -encoding UTF-8 -d build/test-classes $(find src/main/java src/test/java -name '*.java')
java -cp build/test-classes com.makenbreak.TestRunner
