@ECHO OFF
SETLOCAL
SET DIRNAME=%~dp0
IF "%DIRNAME%" == "" SET DIRNAME=.
SET APP_HOME=%DIRNAME%
SET APP_BASE_NAME=%~n0
SET CLASSPATH=%APP_HOME%\gradle\wrapper\gradle-wrapper.jar

SET JAVA_EXE=java.exe
WHERE java >NUL 2>&1
IF %ERRORLEVEL% EQU 0 GOTO execute

IF DEFINED JAVA_HOME (
  SET JAVA_EXE=%JAVA_HOME%\bin\java.exe
)

IF EXIST "%LOCALAPPDATA%\apk-tools\jre\bin\java.exe" (
  SET JAVA_EXE=%LOCALAPPDATA%\apk-tools\jre\bin\java.exe
)

:execute
"%JAVA_EXE%" %DEFAULT_JVM_OPTS% %JAVA_OPTS% %GRADLE_OPTS% "-Dorg.gradle.appname=%APP_BASE_NAME%" -classpath "%CLASSPATH%" org.gradle.wrapper.GradleWrapperMain %*
ENDLOCAL
