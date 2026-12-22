@echo off
setlocal
call "%ProgramFiles%\Microsoft Visual Studio\18\Community\Common7\Tools\VsDevCmd.bat" -arch=x64 -host_arch=x64 >nul
if errorlevel 1 exit /b 1
cl /nologo /W4 /O2 /LD /MT /I"%~1\include" /I"%~1\include\win32" src\WinClick.c /Fo"build\WinClick.obj" /link user32.lib /OUT:"%~2\ScreenKoWindow.dll" /IMPLIB:build\WinClick.lib
