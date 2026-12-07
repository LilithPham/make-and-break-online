@echo off
rem Builds build\make-n-break.jar on Windows with nothing but the JDK (Java 21+).
rem (Or open the folder in IntelliJ IDEA and run com.makenbreak.App.)
cd /d "%~dp0"
if exist build rmdir /s /q build
mkdir build\classes
javac --release 21 -encoding UTF-8 -d build\classes src\main\java\com\makenbreak\*.java src\main\java\com\makenbreak\api\*.java src\main\java\com\makenbreak\game\*.java src\main\java\com\makenbreak\http\*.java src\main\java\com\makenbreak\json\*.java src\main\java\com\makenbreak\match\*.java src\main\java\com\makenbreak\model\*.java src\main\java\com\makenbreak\persistence\*.java src\main\java\com\makenbreak\room\*.java src\main\java\com\makenbreak\user\*.java || exit /b 1
xcopy /e /i /q src\main\resources\public build\classes\public > nul
echo Main-Class: com.makenbreak.App> build\manifest.txt
jar --create --file build\make-n-break.jar --manifest build\manifest.txt -C build\classes . || exit /b 1
echo Built build\make-n-break.jar  -^>  run:  java -jar build\make-n-break.jar
