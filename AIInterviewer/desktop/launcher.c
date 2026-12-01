/*
 * AIInterviewer.exe — Windows launcher for Claire, the AI interviewer.
 * Runs python\python.exe with app\interviewer_app.py next to this executable.
 */
#include <windows.h>
#include <stdio.h>
#include <string.h>

static void die(const char *msg) {
    MessageBoxA(NULL, msg, "Claire — AI Interviewer", MB_OK | MB_ICONERROR);
    ExitProcess(1);
}

int main(void) {
    char exePath[MAX_PATH];
    char root[MAX_PATH];
    char python[MAX_PATH];
    char script[MAX_PATH];
    char cmd[2048];
    char *slash;
    DWORD n;
    STARTUPINFOA si;
    PROCESS_INFORMATION pi;
    DWORD code = 1;

    n = GetModuleFileNameA(NULL, exePath, MAX_PATH);
    if (n == 0 || n >= MAX_PATH) die("Could not locate AIInterviewer.exe");

    strncpy(root, exePath, MAX_PATH - 1);
    root[MAX_PATH - 1] = 0;
    slash = strrchr(root, '\\');
    if (!slash) die("Bad install path");
    *slash = 0;

    _snprintf(python, MAX_PATH, "%s\\python\\python.exe", root);
    _snprintf(script, MAX_PATH, "%s\\app\\interviewer_app.py", root);
    if (GetFileAttributesA(python) == INVALID_FILE_ATTRIBUTES)
        die("Missing python\\python.exe — re-unzip the AIInterviewer-Windows pack.");
    if (GetFileAttributesA(script) == INVALID_FILE_ATTRIBUTES)
        die("Missing app\\interviewer_app.py — re-unzip the AIInterviewer-Windows pack.");

    SetCurrentDirectoryA(root);
    SetEnvironmentVariableA("PYTHONPATH", "app");
    SetEnvironmentVariableA("PYTHONUTF8", "1");

    _snprintf(cmd, sizeof(cmd),
              "\"%s\" -u \"%s\"", python, script);

    ZeroMemory(&si, sizeof(si));
    si.cb = sizeof(si);
    ZeroMemory(&pi, sizeof(pi));

    if (!CreateProcessA(NULL, cmd, NULL, NULL, FALSE, 0, NULL, root, &si, &pi)) {
        die("Failed to start Claire. Try running python\\python.exe app\\interviewer_app.py");
    }

    WaitForSingleObject(pi.hProcess, INFINITE);
    GetExitCodeProcess(pi.hProcess, &code);
    CloseHandle(pi.hThread);
    CloseHandle(pi.hProcess);
    return (int)code;
}
