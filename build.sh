#!/bin/sh
# Builds make-n-break.jar with nothing but the JDK (Java 21+): compile, copy the web files, pack.
set -e
cd "$(dirname "$0")"
rm -rf build
mkdir -p build/classes
javac --release 21 -encoding UTF-8 -d build/classes $(find src/main/java -name '*.java')
cp -r src/main/resources/public build/classes/public
printf 'Main-Class: com.makenbreak.App\n' > build/manifest.txt
jar --create --file build/make-n-break.jar --manifest build/manifest.txt -C build/classes .
echo "Built build/make-n-break.jar  ->  run:  java -jar build/make-n-break.jar"
