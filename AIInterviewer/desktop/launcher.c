/*
 * AIInterviewer.exe — Windows launcher for Claire, the AI interviewer.
 * Runs python\python.exe with app\interviewer_app.py next to this executable.
 */
#include <windows.h>
#include <stdio.h>
#include <string.h>

static char g_root[MAX_PATH];
static char g_log[MAX_PATH];

static void log_line(const char *msg) {
    HANDLE h;
    DWORD written;
    SYSTEMTIME st;
    char line[1024];
    GetLocalTime(&st);
    _snprintf(line, sizeof(line),
              "[%04d-%02d-%02d %02d:%02d:%02d] %s\r\n",
              st.wYear, st.wMonth, st.wDay, st.wHour, st.wMinute, st.wSecond, msg);
    h = CreateFileA(g_log, FILE_APPEND_DATA, FILE_SHARE_READ, NULL,
                    OPEN_ALWAYS, FILE_ATTRIBUTE_NORMAL, NULL);
    if (h != INVALID_HANDLE_VALUE) {
        WriteFile(h, line, (DWORD)strlen(line), &written, NULL);
        CloseHandle(h);
    }
}

static void pause_console(void) {
    fprintf(stderr, "\nPress Enter to close...\n");
    fflush(stderr);
    getchar();
}

static void die(const char *msg) {
    char buf[1200];
    log_line(msg);
    _snprintf(buf, sizeof(buf),
              "%s\n\nTry START.bat in the same folder instead.\n"
              "Details: claire_startup.log",
              msg);
    MessageBoxA(NULL, buf, "Claire — AI Interviewer", MB_OK | MB_ICONERROR);
    fprintf(stderr, "ERROR: %s\n", msg);
    pause_console();
    ExitProcess(1);
}

int main(void) {
    char exePath[MAX_PATH];
    char python[MAX_PATH];
    char script[MAX_PATH];
    char cmd[2048];
    char *slash;
    DWORD n;
    STARTUPINFOA si;
    PROCESS_INFORMATION pi;
    DWORD code = 1;
    char detail[512];

    SetConsoleTitleA("Claire — AI Interviewer");

    n = GetModuleFileNameA(NULL, exePath, MAX_PATH);
    if (n == 0 || n >= MAX_PATH) die("Could not locate AIInterviewer.exe");

    strncpy(g_root, exePath, MAX_PATH - 1);
    g_root[MAX_PATH - 1] = 0;
    slash = strrchr(g_root, '\\');
    if (!slash) die("Bad install path");
    *slash = 0;

    _snprintf(g_log, MAX_PATH, "%s\\claire_startup.log", g_root);
    DeleteFileA(g_log);
    log_line("Launcher starting");
    log_line(exePath);

    _snprintf(python, MAX_PATH, "%s\\python\\python.exe", g_root);
    _snprintf(script, MAX_PATH, "%s\\app\\claire.py", g_root);
    if (GetFileAttributesA(script) == INVALID_FILE_ATTRIBUTES)
        _snprintf(script, MAX_PATH, "%s\\app\\interviewer_app.py", g_root);

    if (GetFileAttributesA(python) == INVALID_FILE_ATTRIBUTES)
        die("Missing python\\python.exe.\n\nUnzip the WHOLE AIInterviewer-Windows folder first.\nDo not run the .exe from inside the .zip window.");
    if (GetFileAttributesA(script) == INVALID_FILE_ATTRIBUTES)
        die("Missing app\\claire.py.\n\nUnzip the WHOLE folder, then run START.bat or AIInterviewer.exe.");

    if (!SetCurrentDirectoryA(g_root))
        die("Could not set working directory to the install folder.");

    SetEnvironmentVariableA("PYTHONPATH", "app");
    SetEnvironmentVariableA("PYTHONUTF8", "1");
    SetEnvironmentVariableA("PYTHONIOENCODING", "utf-8");

    /* Prefer lpApplicationName + args; more reliable on Windows. */
    _snprintf(cmd, sizeof(cmd), "\"%s\" -u \"%s\"", python, script);
    log_line(cmd);
    printf("Starting Claire...\n");
    printf("  %s\n\n", cmd);
    fflush(stdout);

    ZeroMemory(&si, sizeof(si));
    si.cb = sizeof(si);
    ZeroMemory(&pi, sizeof(pi));

    if (!CreateProcessA(python, cmd, NULL, NULL, TRUE, 0, NULL, g_root, &si, &pi)) {
        _snprintf(detail, sizeof(detail),
                  "Failed to start Python (Win32 error %lu).\nWindows may have blocked the download — try START.bat.",
                  GetLastError());
        die(detail);
    }

    WaitForSingleObject(pi.hProcess, INFINITE);
    GetExitCodeProcess(pi.hProcess, &code);
    CloseHandle(pi.hThread);
    CloseHandle(pi.hProcess);

    _snprintf(detail, sizeof(detail), "Python exited code=%lu", code);
    log_line(detail);

    if (code != 0) {
        fprintf(stderr, "\nClaire exited with error code %lu.\n", code);
        fprintf(stderr, "Open claire_startup.log or try START.bat.\n");
        MessageBoxA(NULL,
                    "Claire exited with an error.\n\n"
                    "1) Try START.bat\n"
                    "2) Open claire_startup.log\n"
                    "3) If Windows SmartScreen appeared, click More info → Run anyway",
                    "Claire — AI Interviewer", MB_OK | MB_ICONWARNING);
        pause_console();
    }
    return (int)code;
}
