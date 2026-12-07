@echo off
rem Compiles the server and the tests on Windows, then runs every test.
cd /d "%~dp0"
if exist build\test-classes rmdir /s /q build\test-classes
mkdir build\test-classes
javac --release 21 -encoding UTF-8 -d build\test-classes src\main\java\com\makenbreak\*.java src\main\java\com\makenbreak\api\*.java src\main\java\com\makenbreak\game\*.java src\main\java\com\makenbreak\http\*.java src\main\java\com\makenbreak\json\*.java src\main\java\com\makenbreak\match\*.java src\main\java\com\makenbreak\model\*.java src\main\java\com\makenbreak\persistence\*.java src\main\java\com\makenbreak\room\*.java src\main\java\com\makenbreak\user\*.java src\test\java\com\makenbreak\*.java || exit /b 1
java -cp build\test-classes com.makenbreak.TestRunner
