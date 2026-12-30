/*
 * torii_gdi_cp.dll — Torii 通用 ANSI/Unicode 代码页归一化器。
 *
 * Wine 的 GDI DC 代码页由当前字体 charset 决定，而 Windows 上 ANSI 文本/引擎转换
 * 按进程 ACP 工作。中文/日文补丁常出现进程 ACP=932 但字体 DC=936，或 ACP=936 但
 * DC=932，导致正文被按错误代码页解码成乱码。
 *
 * 本 DLL 在进程启动时 hook 已加载模块导入表中的 MultiByteToWideChar：
 * 当调用方传入 932/936 且与进程 GetACP() 不一致时，改用进程 ACP；
 * 其他代码页（如 CP_UTF8=65001）原样透传。
 */
#define WIN32_LEAN_AND_MEAN
#include <windows.h>
#include <winternl.h>

typedef UINT (WINAPI *MB2WC_t)(UINT, DWORD, LPCCH, int, LPWSTR, int);
static MB2WC_t g_real_mb2wc;

typedef struct _MY_LIST_ENTRY { struct _MY_LIST_ENTRY *Flink, *Blink; } MY_LIST_ENTRY;
typedef struct _MY_LDR_ENTRY {
    MY_LIST_ENTRY InLoadOrderLinks;
    MY_LIST_ENTRY InMemoryOrderLinks;
    MY_LIST_ENTRY InInitializationOrderLinks;
    PVOID DllBase;
    PVOID EntryPoint;
    ULONG SizeOfImage;
    UNICODE_STRING FullDllName;
    UNICODE_STRING BaseDllName;
} MY_LDR_ENTRY;

static int streq_ci(const char *a, const char *b) {
    while (*a && *b) {
        char ca = *a++, cb = *b++;
        if (ca >= 'A' && ca <= 'Z') ca += 32;
        if (cb >= 'A' && cb <= 'Z') cb += 32;
        if (ca != cb) return 0;
    }
    return *a == 0 && *b == 0;
}

static UINT normalize_cp(UINT cp) {
    if (cp != 932 && cp != 936) return cp;
    UINT acp = GetACP();
    if ((acp == 932 || acp == 936) && cp != acp) return acp;
    return cp;
}

static UINT WINAPI my_mb2wc(UINT cp, DWORD flags, LPCCH src, int len, LPWSTR dst, int dstlen) {
    if (!g_real_mb2wc) {
        HMODULE h = GetModuleHandleA("kernelbase.dll");
        if (!h) h = GetModuleHandleA("kernel32.dll");
        if (h) g_real_mb2wc = (MB2WC_t)GetProcAddress(h, "MultiByteToWideChar");
    }
    if (!g_real_mb2wc) return 0;
    return g_real_mb2wc(normalize_cp(cp), flags, src, len, dst, dstlen);
}

static int hook_module_imports(HMODULE mod) {
    if (!mod) return 0;
    BYTE *base = (BYTE *)mod;
    IMAGE_DOS_HEADER *dos = (IMAGE_DOS_HEADER *)base;
    if (dos->e_magic != IMAGE_DOS_SIGNATURE) return 0;
    IMAGE_NT_HEADERS *nt = (IMAGE_NT_HEADERS *)(base + dos->e_lfanew);
    if (nt->Signature != IMAGE_NT_SIGNATURE) return 0;
    if (nt->OptionalHeader.Magic != IMAGE_NT_OPTIONAL_HDR32_MAGIC) return 0;
    DWORD rva = nt->OptionalHeader.DataDirectory[IMAGE_DIRECTORY_ENTRY_IMPORT].VirtualAddress;
    DWORD size = nt->OptionalHeader.DataDirectory[IMAGE_DIRECTORY_ENTRY_IMPORT].Size;
    if (!rva || !size) return 0;
    IMAGE_IMPORT_DESCRIPTOR *desc = (IMAGE_IMPORT_DESCRIPTOR *)(base + rva);
    int hooked = 0;
    for (; desc->Name; desc++) {
        if (!desc->OriginalFirstThunk) continue;
        IMAGE_THUNK_DATA *orig = (IMAGE_THUNK_DATA *)(base + desc->OriginalFirstThunk);
        IMAGE_THUNK_DATA *iat = (IMAGE_THUNK_DATA *)(base + desc->FirstThunk);
        for (; orig->u1.AddressOfData; orig++, iat++) {
            if (IMAGE_SNAP_BY_ORDINAL(orig->u1.Ordinal)) continue;
            IMAGE_IMPORT_BY_NAME *name = (IMAGE_IMPORT_BY_NAME *)(base + orig->u1.AddressOfData);
            if (!streq_ci((const char *)name->Name, "MultiByteToWideChar")) continue;
            if ((void *)iat->u1.Function == (void *)my_mb2wc) continue;
            DWORD old = 0;
            if (VirtualProtect(&iat->u1.Function, sizeof(void *), PAGE_READWRITE, &old)) {
                iat->u1.Function = (DWORD)(DWORD_PTR)my_mb2wc;
                VirtualProtect(&iat->u1.Function, sizeof(void *), old, &old);
                hooked++;
            }
        }
    }
    return hooked;
}

static int install_hooks(void) {
    LoadLibraryA("user32.dll");
    LoadLibraryA("gdi32.dll");
    LoadLibraryA("win32u.dll");
    if (!g_real_mb2wc) {
        HMODULE h = GetModuleHandleA("kernelbase.dll");
        if (!h) h = GetModuleHandleA("kernel32.dll");
        if (h) g_real_mb2wc = (MB2WC_t)GetProcAddress(h, "MultiByteToWideChar");
    }
    int total = 0;
    PEB *peb = NtCurrentTeb()->ProcessEnvironmentBlock;
    if (!peb || !peb->Ldr) return 0;
    MY_LIST_ENTRY *head = (MY_LIST_ENTRY *)&((PEB_LDR_DATA *)peb->Ldr)->InMemoryOrderModuleList;
    MY_LIST_ENTRY *cur = head->Flink;
    while (cur && cur != head) {
        MY_LDR_ENTRY *e = (MY_LDR_ENTRY *)((BYTE *)cur - sizeof(MY_LIST_ENTRY));
        total += hook_module_imports((HMODULE)e->DllBase);
        cur = cur->Flink;
    }
    return total;
}

BOOL WINAPI DllMain(HINSTANCE inst, DWORD reason, LPVOID reserved) {
    (void)reserved;
    if (reason == DLL_PROCESS_ATTACH) {
        DisableThreadLibraryCalls(inst);
        install_hooks();
    }
    return TRUE;
}
