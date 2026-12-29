/*
 * torii_inject.exe — Torii 的轻量 DLL 注入启动器。
 *
 * 用法：torii_inject.exe <game.exe> <patch.dll> [args...]
 * 路径相对 torii_inject.exe 所在目录解析（用宽字符 API，目录含中文/日文也能用），
 * 这样 winhandler 的 ANSI 命令行里只需要 ASCII 文件名。
 *
 * 流程：CreateProcessW(CREATE_SUSPENDED) → VirtualAllocEx/WriteProcessMemory →
 * CreateRemoteThread(LoadLibraryW) → 等注入线程结束 → ResumeThread → 等游戏退出。
 * 仅依赖 kernel32，不引入额外运行库。
 */
#include <windows.h>
#include <shellapi.h>
#include <wchar.h>

static void fail(const wchar_t *what, DWORD err) {
    (void)what; (void)err;
    ExitProcess(1);
}

static void append_quoted(wchar_t *dst, size_t cap, const wchar_t *src) {
    size_t len = wcslen(dst);
    if (len + 1 < cap) dst[len++] = L'"';
    for (const wchar_t *p = src; *p && len + 2 < cap; p++) dst[len++] = *p;
    if (len + 1 < cap) dst[len++] = L'"';
    dst[len] = 0;
}

int WINAPI WinMain(HINSTANCE hInst, HINSTANCE hPrev, LPSTR lpCmd, int nShow) {
    (void)hInst; (void)hPrev; (void)lpCmd; (void)nShow;
    int argc = 0;
    wchar_t **argv = CommandLineToArgvW(GetCommandLineW(), &argc);
    if (!argv) return 1;
    if (argc < 3) return 1;

    wchar_t self[MAX_PATH];
    DWORD n = GetModuleFileNameW(NULL, self, MAX_PATH);
    if (n == 0 || n >= MAX_PATH) fail(L"GetModuleFileNameW", GetLastError());
    wchar_t *slash = wcsrchr(self, L'\\');
    if (!slash) fail(L"self path", ERROR_BAD_PATHNAME);
    slash[1] = 0;
    size_t baseLen = wcslen(self);

    wchar_t game[MAX_PATH * 2];
    wchar_t dll[MAX_PATH * 2];
    if (wcslen(self) + wcslen(argv[1]) + 1 >= MAX_PATH * 2) fail(L"game path", ERROR_BUFFER_OVERFLOW);
    wcscpy(game, self);
    wcscat(game, argv[1]);
    if (wcslen(self) + wcslen(argv[2]) + 1 >= MAX_PATH * 2) fail(L"dll path", ERROR_BUFFER_OVERFLOW);
    wcscpy(dll, self);
    wcscat(dll, argv[2]);
    (void)baseLen;

    wchar_t cmdline[32768];
    cmdline[0] = 0;
    append_quoted(cmdline, 32768, game);
    for (int i = 3; i < argc; i++) {
        size_t len = wcslen(cmdline);
        if (len + 1 < 32768) cmdline[len++] = L' ';
        cmdline[len] = 0;
        append_quoted(cmdline, 32768, argv[i]);
    }

    STARTUPINFOW si;
    PROCESS_INFORMATION pi;
    ZeroMemory(&si, sizeof(si));
    si.cb = sizeof(si);
    ZeroMemory(&pi, sizeof(pi));
    if (!CreateProcessW(game, cmdline, NULL, NULL, FALSE, CREATE_SUSPENDED, NULL, NULL, &si, &pi))
        fail(L"CreateProcessW", GetLastError());

    SIZE_T len = (wcslen(dll) + 1) * sizeof(wchar_t);
    void *mem = VirtualAllocEx(pi.hProcess, NULL, len, MEM_COMMIT | MEM_RESERVE, PAGE_READWRITE);
    if (!mem) {
        DWORD err = GetLastError();
        TerminateProcess(pi.hProcess, 1);
        fail(L"VirtualAllocEx", err);
    }
    SIZE_T written = 0;
    if (!WriteProcessMemory(pi.hProcess, mem, dll, len, &written)) {
        DWORD err = GetLastError();
        TerminateProcess(pi.hProcess, 1);
        fail(L"WriteProcessMemory", err);
    }

    HMODULE kernel = GetModuleHandleW(L"kernel32.dll");
    LPTHREAD_START_ROUTINE loadLibrary = (LPTHREAD_START_ROUTINE)GetProcAddress(kernel, "LoadLibraryW");
    if (!loadLibrary) {
        TerminateProcess(pi.hProcess, 1);
        fail(L"GetProcAddress(LoadLibraryW)", GetLastError());
    }
    HANDLE thread = CreateRemoteThread(pi.hProcess, NULL, 0, loadLibrary, mem, 0, NULL);
    if (!thread) {
        DWORD err = GetLastError();
        TerminateProcess(pi.hProcess, 1);
        fail(L"CreateRemoteThread", err);
    }
    WaitForSingleObject(thread, 5000);
    DWORD module = 0;
    GetExitCodeThread(thread, &module);
    CloseHandle(thread);
    if (module == 0) {
        TerminateProcess(pi.hProcess, 1);
        fail(L"LoadLibraryW in target", GetLastError());
    }

    ResumeThread(pi.hThread);
    CloseHandle(pi.hThread);
    WaitForSingleObject(pi.hProcess, INFINITE);
    DWORD exitCode = 0;
    GetExitCodeProcess(pi.hProcess, &exitCode);
    CloseHandle(pi.hProcess);
    return (int)exitCode;
}
