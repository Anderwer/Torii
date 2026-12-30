/*
 * torii_gdi_cp.dll — Torii 通用 ANSI/Unicode 代码页归一化器。
 *
 * 1) 对已加载模块导入的 MultiByteToWideChar：Wine 的 GDI DC 代码页由当前字体
 *    charset 决定，而 Windows 上 ANSI 文本/引擎转换按进程 ACP 工作。中文/日文补丁
 *    常出现进程 ACP=932 但字体 DC=936，或 ACP=936 但 DC=932，导致正文被按错误
 *    代码页解码成乱码。这里把 932/936 统一到进程 ACP，其他代码页原样透传。
 * 2) 翻译 Hook DLL（MyHook 类）在日文进程 ACP=932 下把 UTF-8 译文经 CP_ACP 转成
 *    ANSI 写入内存词典，简体专用字会退化成 '?'。该词典在 DLL 加载时已经生成，
 *    无法再还原。因此在它的 SysAllocString 翻译入口上装 hook：直接读取同目录的
 *    dyChs.json（UTF-8）建立原文→译文表，命中时返回完整 Unicode 译文的 BSTR，
 *    不再经过有损的 CP932 往返。
 */
#define WIN32_LEAN_AND_MEAN
#include <windows.h>
#include <winternl.h>

#ifndef BSTR_DEFINED
#define BSTR_DEFINED
typedef wchar_t *BSTR;
#endif

typedef UINT (WINAPI *MB2WC_t)(UINT, DWORD, LPCCH, int, LPWSTR, int);
typedef int (WINAPI *WC2MB_t)(UINT, DWORD, LPCWCH, int, LPSTR, int, LPCCH, LPBOOL);
typedef BSTR (WINAPI *SysAllocStringLen_t)(LPCWSTR, UINT);
static MB2WC_t g_real_mb2wc;
static WC2MB_t g_real_wc2mb;
static SysAllocStringLen_t g_sys_alloc_len;
static HINSTANCE g_hinst;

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

static int streq(const char *a, const char *b) {
    while (*a && *b && *a == *b) { a++; b++; }
    return *a == 0 && *b == 0;
}

static UINT normalize_cp(UINT cp) {
    if (cp != 932 && cp != 936) return cp;
    UINT acp = GetACP();
    if ((acp == 932 || acp == 936) && cp != acp) return acp;
    return cp;
}

static UINT WINAPI my_mb2wc(UINT cp, DWORD flags, LPCCH src, int len, LPWSTR dst, int dstlen) {
    if (!g_real_mb2wc) return 0;
    return g_real_mb2wc(normalize_cp(cp), flags, src, len, dst, dstlen);
}

/* ---------------- 译文表（dyChs.json） ---------------- */

typedef struct ToriiEntry {
    char *key;
    char *val;
    struct ToriiEntry *next;
} ToriiEntry;

#define MAP_BUCKETS 131072

static ToriiEntry **g_buckets;
static HANDLE g_heap;

static DWORD map_hash(const char *s) {
    DWORD h = 2166136261u;
    while (*s) {
        h ^= (unsigned char)*s++;
        h *= 16777619u;
    }
    return h;
}

static char *heap_dup(const char *s, DWORD len) {
    char *p = (char *)HeapAlloc(g_heap, 0, len + 1);
    if (!p) return NULL;
    for (DWORD i = 0; i <= len; i++) p[i] = s[i];
    return p;
}

static void map_insert(char *key, char *val) {
    if (!g_buckets || !key || !val) return;
    DWORD h = map_hash(key) & (MAP_BUCKETS - 1);
    ToriiEntry *e = (ToriiEntry *)HeapAlloc(g_heap, 0, sizeof(ToriiEntry));
    if (!e) return;
    e->key = key;
    e->val = val;
    e->next = g_buckets[h];
    g_buckets[h] = e;
}

static const char *map_lookup(const char *key) {
    if (!g_buckets || !key) return NULL;
    ToriiEntry *e = g_buckets[map_hash(key) & (MAP_BUCKETS - 1)];
    for (; e; e = e->next) {
        if (streq(e->key, key)) return e->val;
    }
    return NULL;
}

static const char *skip_ws(const char *p, const char *end) {
    while (p < end && (*p == ' ' || *p == '\t' || *p == '\r' || *p == '\n')) p++;
    return p;
}

static int hex_val(char c) {
    if (c >= '0' && c <= '9') return c - '0';
    if (c >= 'a' && c <= 'f') return c - 'a' + 10;
    if (c >= 'A' && c <= 'F') return c - 'A' + 10;
    return -1;
}

static int put_utf8(char *out, DWORD *o, DWORD cap, unsigned cp) {
    if (*o + 4 >= cap) return 0;
    if (cp < 0x80) {
        out[(*o)++] = (char)cp;
    } else if (cp < 0x800) {
        out[(*o)++] = (char)(0xC0 | (cp >> 6));
        out[(*o)++] = (char)(0x80 | (cp & 0x3F));
    } else if (cp < 0x10000) {
        out[(*o)++] = (char)(0xE0 | (cp >> 12));
        out[(*o)++] = (char)(0x80 | ((cp >> 6) & 0x3F));
        out[(*o)++] = (char)(0x80 | (cp & 0x3F));
    } else {
        out[(*o)++] = (char)(0xF0 | (cp >> 18));
        out[(*o)++] = (char)(0x80 | ((cp >> 12) & 0x3F));
        out[(*o)++] = (char)(0x80 | ((cp >> 6) & 0x3F));
        out[(*o)++] = (char)(0x80 | (cp & 0x3F));
    }
    return 1;
}

/** 解析一个 JSON 字符串（p 指向起始引号），把反转义后的 UTF-8 写入 out（NUL 结尾）。 */
static const char *parse_json_string(const char *p, const char *end, char *out, DWORD cap) {
    if (p >= end || *p != '"') return NULL;
    p++;
    DWORD o = 0;
    while (p < end) {
        unsigned char c = (unsigned char)*p++;
        if (c == '"') {
            if (o >= cap) return NULL;
            out[o] = 0;
            return p;
        }
        if (c == '\\') {
            if (p >= end) return NULL;
            char e = *p++;
            unsigned cp;
            switch (e) {
                case '"': cp = '"'; break;
                case '\\': cp = '\\'; break;
                case '/': cp = '/'; break;
                case 'b': cp = '\b'; break;
                case 'f': cp = '\f'; break;
                case 'n': cp = '\n'; break;
                case 'r': cp = '\r'; break;
                case 't': cp = '\t'; break;
                case 'u': {
                    if (p + 4 > end) return NULL;
                    unsigned v = 0;
                    for (int i = 0; i < 4; i++) {
                        int h = hex_val(p[i]);
                        if (h < 0) return NULL;
                        v = (v << 4) | (unsigned)h;
                    }
                    p += 4;
                    cp = v;
                    if (v >= 0xD800 && v <= 0xDBFF && p + 6 <= end && p[0] == '\\' && p[1] == 'u') {
                        unsigned lo = 0;
                        int ok = 1;
                        for (int i = 0; i < 4; i++) {
                            int h = hex_val(p[2 + i]);
                            if (h < 0) { ok = 0; break; }
                            lo = (lo << 4) | (unsigned)h;
                        }
                        if (ok && lo >= 0xDC00 && lo <= 0xDFFF) {
                            cp = 0x10000 + ((v - 0xD800) << 10) + (lo - 0xDC00);
                            p += 6;
                        }
                    }
                    break;
                }
                default: return NULL;
            }
            if (!put_utf8(out, &o, cap, cp)) return NULL;
        } else {
            if (o + 1 >= cap) return NULL;
            out[o++] = (char)c;
        }
    }
    return NULL;
}

static void parse_translation_json(const char *data, DWORD size) {
    const char *p = data;
    const char *end = data + size;
    char kbuf[2048];
    char vbuf[2048];
    p = skip_ws(p, end);
    if (p >= end || *p != '{') return;
    p++;
    for (;;) {
        p = skip_ws(p, end);
        if (p < end && *p == '}') break;
        const char *q = parse_json_string(p, end, kbuf, sizeof(kbuf));
        if (!q) break;
        p = skip_ws(q, end);
        if (p >= end || *p != ':') break;
        p++;
        p = skip_ws(p, end);
        q = parse_json_string(p, end, vbuf, sizeof(vbuf));
        if (!q) break;
        p = q;
        DWORD kl = 0, vl = 0;
        while (kbuf[kl]) kl++;
        while (vbuf[vl]) vl++;
        char *k = heap_dup(kbuf, kl);
        char *v = heap_dup(vbuf, vl);
        if (!k || !v) {
            if (k) HeapFree(g_heap, 0, k);
            if (v) HeapFree(g_heap, 0, v);
            break;
        }
        map_insert(k, v);
        p = skip_ws(p, end);
        if (p < end && *p == ',') { p++; continue; }
        if (p < end && *p == '}') break;
        break;
    }
}

static int load_translation_from(const wchar_t *path) {
    HANDLE h = CreateFileW(path, GENERIC_READ,
                           FILE_SHARE_READ | FILE_SHARE_WRITE | FILE_SHARE_DELETE,
                           NULL, OPEN_EXISTING, FILE_ATTRIBUTE_NORMAL, NULL);
    if (h == INVALID_HANDLE_VALUE) return 0;
    LARGE_INTEGER li;
    if (!GetFileSizeEx(h, &li) || li.QuadPart <= 0 || li.QuadPart > 64 * 1024 * 1024) {
        CloseHandle(h);
        return 0;
    }
    DWORD size = (DWORD)li.QuadPart;
    char *data = (char *)HeapAlloc(g_heap, 0, size + 1);
    if (!data) { CloseHandle(h); return 0; }
    DWORD total = 0;
    while (total < size) {
        DWORD got = 0;
        if (!ReadFile(h, data + total, size - total, &got, NULL) || got == 0) break;
        total += got;
    }
    CloseHandle(h);
    if (total != size) {
        HeapFree(g_heap, 0, data);
        return 0;
    }
    data[size] = 0;
    parse_translation_json(data, size);
    HeapFree(g_heap, 0, data);
    return 1;
}

static DWORD wlen(const wchar_t *s) {
    DWORD n = 0;
    while (s && s[n]) n++;
    return n;
}

static void wcopy(wchar_t *dst, const wchar_t *src, DWORD cap) {
    DWORD i = 0;
    if (!cap) return;
    while (src[i] && i + 1 < cap) { dst[i] = src[i]; i++; }
    dst[i] = 0;
}

static void wappend(wchar_t *dst, const wchar_t *src, DWORD cap) {
    DWORD n = wlen(dst);
    wcopy(dst + n, src, cap > n ? cap - n : 0);
}

static void dir_of(wchar_t *path) {
    int last = -1;
    for (int i = 0; path[i]; i++) {
        if (path[i] == '\\' || path[i] == '/') last = i;
    }
    if (last >= 0) path[last + 1] = 0;
}

static void load_translation_map(void) {
    static const wchar_t file[] = L"dyChs.json";
    wchar_t path[1024];

    g_heap = GetProcessHeap();
    g_buckets = (ToriiEntry **)HeapAlloc(g_heap, HEAP_ZERO_MEMORY,
                                         MAP_BUCKETS * sizeof(ToriiEntry *));
    if (!g_buckets) return;

    if (GetModuleFileNameW(g_hinst, path, 1024)) {
        dir_of(path);
        wappend(path, file, 1024);
        if (load_translation_from(path)) return;
    }
    if (GetModuleFileNameW(NULL, path, 1024)) {
        dir_of(path);
        wappend(path, file, 1024);
        if (load_translation_from(path)) return;
    }
    DWORD cwd = GetCurrentDirectoryW(1024, path);
    if (cwd > 0 && cwd < 1024) {
        if (path[cwd - 1] != '\\' && path[cwd - 1] != '/') wappend(path, L"\\", 1024);
        wappend(path, file, 1024);
        if (load_translation_from(path)) return;
    }
}

static int wide_to_utf8(LPCWSTR w, char *dst, int cap) {
    if (!g_real_wc2mb || !w || !dst || cap <= 0) return 0;
    int n = g_real_wc2mb(65001, 0, w, -1, dst, cap, NULL, NULL);
    return n > 0;
}

static BSTR bstr_from_utf8(const char *v) {
    if (!g_real_mb2wc || !g_sys_alloc_len || !v) return NULL;
    int n = (int)g_real_mb2wc(65001, 0, v, -1, NULL, 0);
    if (n <= 0) return NULL;
    wchar_t *w = (wchar_t *)HeapAlloc(g_heap, 0, (SIZE_T)n * sizeof(wchar_t));
    if (!w) return NULL;
    int got = (int)g_real_mb2wc(65001, 0, v, -1, w, n);
    BSTR b = NULL;
    if (got > 0) {
        DWORD len = wlen(w);
        b = g_sys_alloc_len(w, len);
    }
    HeapFree(g_heap, 0, w);
    return b;
}

/* ---------------- MyHook SysAllocString 翻译入口 hook ---------------- */

typedef BSTR (WINAPI *SysAllocW_t)(LPCWSTR);
static SysAllocW_t g_orig_sysalloc;

static int in_module(const void *addr, HMODULE h) {
    if (!h || !addr) return 0;
    BYTE *base = (BYTE *)h;
    IMAGE_DOS_HEADER *dos = (IMAGE_DOS_HEADER *)base;
    if (dos->e_magic != IMAGE_DOS_SIGNATURE) return 0;
    IMAGE_NT_HEADERS *nt = (IMAGE_NT_HEADERS *)(base + dos->e_lfanew);
    if (nt->Signature != IMAGE_NT_SIGNATURE) return 0;
    DWORD a = (DWORD)(DWORD_PTR)addr;
    return a >= (DWORD)(DWORD_PTR)base
        && a < (DWORD)(DWORD_PTR)base + nt->OptionalHeader.SizeOfImage;
}

static BYTE *resolve_myhook_sysalloc_detour(void) {
    HMODULE my = GetModuleHandleA("MyHook.dll");
    if (!my) return NULL;
    HMODULE oa = GetModuleHandleA("oleaut32.dll");
    if (!oa) oa = LoadLibraryA("oleaut32.dll");
    if (oa) {
        BYTE *p = (BYTE *)GetProcAddress(oa, "SysAllocString");
        if (p) {
            if (p[0] == 0xE9) {
                INT32 rel = *(INT32 *)(p + 1);
                BYTE *t = p + 5 + rel;
                if (in_module(t, my)) return t;
            } else if (p[0] == 0x68 && p[5] == 0xC3) {
                BYTE *t = *(BYTE **)(p + 1);
                if (in_module(t, my)) return t;
            } else if (p[0] == 0xB8 && p[5] == 0xFF && p[6] == 0xE0) {
                BYTE *t = *(BYTE **)(p + 1);
                if (in_module(t, my)) return t;
            }
        }
    }
    // 已知 MyHook 构建：SysAllocString detour 在模块内偏移 0x2200。
    BYTE *cand = (BYTE *)my + 0x2200;
    if (in_module(cand, my) && cand[0] == 0x55 && cand[1] == 0x8b && cand[2] == 0xec
        && cand[3] == 0x6a && cand[4] == 0xff) {
        return cand;
    }
    return NULL;
}

static BSTR WINAPI my_sysalloc(LPCWSTR psz) {
    if (psz && g_buckets) {
        char key[1024];
        if (wide_to_utf8(psz, key, sizeof(key))) {
            const char *v = map_lookup(key);
            if (v) {
                BSTR b = bstr_from_utf8(v);
                if (b) return b;
            }
        }
    }
    if (g_orig_sysalloc) return g_orig_sysalloc(psz);
    return NULL;
}

static void *install_sysalloc_hook(BYTE *target) {
    if (!target || target[0] != 0x55 || target[1] != 0x8b || target[2] != 0xec
        || target[3] != 0x6a || target[4] != 0xff) {
        return NULL;
    }
    BYTE *tramp = (BYTE *)VirtualAlloc(NULL, 32, MEM_COMMIT | MEM_RESERVE, PAGE_EXECUTE_READWRITE);
    if (!tramp) return NULL;
    for (int i = 0; i < 5; i++) tramp[i] = target[i];
    tramp[5] = 0xE9;
    *(DWORD *)(tramp + 6) = (DWORD)((target + 5) - (tramp + 10));
    DWORD old = 0;
    if (!VirtualProtect(target, 5, PAGE_EXECUTE_READWRITE, &old)) {
        VirtualFree(tramp, 0, MEM_RELEASE);
        return NULL;
    }
    target[0] = 0xE9;
    *(DWORD *)(target + 1) = (DWORD)((BYTE *)my_sysalloc - (target + 5));
    VirtualProtect(target, 5, old ? old : PAGE_EXECUTE_READ, &old);
    FlushInstructionCache(GetCurrentProcess(), target, 5);
    return tramp;
}

static void install_sysalloc_translation_hook(void) {
    BYTE *detour = resolve_myhook_sysalloc_detour();
    if (!detour) return;
    void *tramp = install_sysalloc_hook(detour);
    if (tramp) g_orig_sysalloc = (SysAllocW_t)tramp;
}

/* ---------------- 导入表 MultiByteToWideChar 归一化 ---------------- */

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
    HMODULE kb = GetModuleHandleA("kernelbase.dll");
    HMODULE k32 = GetModuleHandleA("kernel32.dll");
    HMODULE kh = kb ? kb : k32;
    if (kh) {
        if (!g_real_mb2wc) g_real_mb2wc = (MB2WC_t)GetProcAddress(kh, "MultiByteToWideChar");
        if (!g_real_wc2mb) g_real_wc2mb = (WC2MB_t)GetProcAddress(kh, "WideCharToMultiByte");
    }
    if (!g_real_wc2mb && k32) g_real_wc2mb = (WC2MB_t)GetProcAddress(k32, "WideCharToMultiByte");
    HMODULE oa = GetModuleHandleA("oleaut32.dll");
    if (!oa) oa = LoadLibraryA("oleaut32.dll");
    if (oa && !g_sys_alloc_len) {
        g_sys_alloc_len = (SysAllocStringLen_t)GetProcAddress(oa, "SysAllocStringLen");
    }
    int total = 0;
    PEB *peb = NtCurrentTeb()->ProcessEnvironmentBlock;
    if (!peb || !peb->Ldr) return total;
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
        g_hinst = inst;
        g_heap = GetProcessHeap();
        install_hooks();
        if (GetModuleHandleA("MyHook.dll")) {
            load_translation_map();
            install_sysalloc_translation_hook();
        }
    }
    return TRUE;
}
