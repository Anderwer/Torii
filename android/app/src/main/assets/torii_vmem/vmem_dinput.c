#include <windows.h>

__asm__(".globl fixup_log_c\n.set fixup_log_c, _fixup_log_c\n.globl g_fx_tramp\n.set g_fx_tramp, _g_fx_tramp\n.globl g_rb_tramp\n.set g_rb_tramp, _g_rb_tramp\n.globl resize_fix_c\n.set resize_fix_c, _resize_fix_c\n.globl g_cm_tramp\n.set g_cm_tramp, _g_cm_tramp\n.globl cursor_fix_c\n.set cursor_fix_c, _cursor_fix_c\n");

/*
 * Torii compatibility shim for SORCERY JOKERS ("ShiinaRio" engine memory
 * probing, WineHQ bug 43119).
 *
 * Installed into the game folder as dinput.dll (the game imports only
 * DirectInputCreateA from it; forwarded to dinput_real.dll).  Hooks:
 *   - main module GetProcAddress -> VirtualAlloc / GlobalMemoryStatusEx
 *   - main module GlobalMemoryStatus (IAT)
 *   - kernelbase!GlobalMemoryStatusEx (inline, 5-byte hotpatch prologue)
 *   - main module resize API (VA 0x426bd0): promote tiny same-aspect
 *     windowed requests to the full window client size, so the game renders
 *     natively instead of a blurry 848x477 surface
 *   - main module cursor-position API (VA 0x40d7c0): scale client mouse
 *     coordinates back into the engine's 848x477 logical space when the
 *     render surface was promoted
 * Reports real free virtual address space instead of Wine's
 * totalVirtual - WorkingSetSize.
 *
 * Diagnostic log: torii_vmem.log next to the DLL (read by ToriiCompat).
 * Policy overrides: torii_vmem_cfg.txt next to the DLL (copied from /sdcard
 * by ToriiCompat), keys: mode=pass|block, range=LO-HI, tiny=HEX,
 * gms=fix|orig|val:HEX.
 */

typedef BOOL (WINAPI *GMS_t)(LPMEMORYSTATUS);
typedef BOOL (WINAPI *GMSEx_t)(LPMEMORYSTATUSEX);
typedef LPVOID (WINAPI *VA_t)(LPVOID, SIZE_T, DWORD, DWORD);
typedef BOOL (WINAPI *VF_t)(LPVOID, SIZE_T, DWORD);
typedef FARPROC (WINAPI *GPA_t)(HMODULE, LPCSTR);
typedef BOOL (WINAPI *PF_t)(DWORD);
typedef void (WINAPI *GSI_t)(LPSYSTEM_INFO);
typedef int (WINAPI *GSM_t)(int);
typedef BOOL (WINAPI *GCR_t)(HWND, LPRECT);
typedef HWND (WINAPI *GFW_t)(void);
typedef BOOL (WINAPI *GCP_t)(LPPOINT);
typedef BOOL (WINAPI *STC_t)(HWND, LPPOINT);

static GMS_t g_orig_gms;
static GMSEx_t g_orig_gms_ex;
static VA_t g_orig_va;
static VF_t g_orig_vf;
static GPA_t g_orig_gpa;
static PF_t g_orig_pf;
static GSI_t g_orig_gsi;
static GSM_t g_gsm;
static GCR_t g_gcr;
static GFW_t g_gfw;
static GCP_t g_gcp;
static STC_t g_stc;
static HINSTANCE g_hinst;
static void *g_di_create;
static HMODULE g_di_mod;
static DWORD g_ex_calls;
static DWORD g_gms_calls;
static DWORD g_va_logs;
static DWORD g_ffi_calls;
static DWORD g_ev_count;
static DWORD g_t0;
BYTE *g_fx_tramp;
static int g_fx_patched;
static DWORD g_fx_calls;
#define TRACK_N 1024
static DWORD g_track_addr[TRACK_N];
static DWORD g_track_size[TRACK_N];
static DWORD g_track_n;
static char g_log_path[MAX_PATH];
static char g_cfg_path[MAX_PATH];

static int cfg_mode;        /* 0 = block outside range, 1 = pass everything */
static int cfg_gms;         /* 0 = fix (VirtualQuery sum), 1 = orig, 2 = fixed value */
static DWORD cfg_lo, cfg_hi, cfg_tiny, cfg_gms_val;
static DWORD cfg_blk_lo, cfg_blk_hi;
static int cfg_blk_on;
static int cfg_fxskip;
static int cfg_fxwait;
static int cfg_fxsafe;
static DWORD cfg_nproc;
static int cfg_inert;
static int cfg_nosound;
static int cfg_unwind;
static int cfg_resize;
static int cfg_loaded;

static void build_paths(void)
{
    DWORD n = GetModuleFileNameA(g_hinst, g_log_path, MAX_PATH);
    DWORD i;
    const char *name = "torii_vmem.log";
    const char *cfg = "torii_vmem_cfg.txt";
    DWORD j = 0;
    char *base = g_log_path;
    if (!n || n >= MAX_PATH - 24) { g_log_path[0] = 0; return; }
    for (i = n; i > 0; i--) {
        if (base[i - 1] == '\\' || base[i - 1] == '/') break;
    }
    if (!i) { g_log_path[0] = 0; return; }
    while (name[j] && i + j + 1 < MAX_PATH) { base[i + j] = name[j]; j++; }
    base[i + j] = 0;

    n = GetModuleFileNameA(g_hinst, g_cfg_path, MAX_PATH);
    if (!n || n >= MAX_PATH - 24) { g_cfg_path[0] = 0; return; }
    for (i = n; i > 0; i--) {
        if (g_cfg_path[i - 1] == '\\' || g_cfg_path[i - 1] == '/') break;
    }
    j = 0;
    while (cfg[j] && i + j + 1 < MAX_PATH) { g_cfg_path[i + j] = cfg[j]; j++; }
    g_cfg_path[i + j] = 0;
}

static void log_write(const char *buf, DWORD len)
{
    static HANDLE h = INVALID_HANDLE_VALUE;
    if (!g_log_path[0]) return;
    if (h == INVALID_HANDLE_VALUE)
        h = CreateFileA(g_log_path, FILE_APPEND_DATA, FILE_SHARE_READ | FILE_SHARE_WRITE, 0,
                        OPEN_ALWAYS, FILE_ATTRIBUTE_NORMAL, 0);
    if (h != INVALID_HANDLE_VALUE) {
        DWORD written = 0;
        WriteFile(h, buf, len, &written, 0);
    }
}

static void log_hex(const char *tag, DWORD_PTR value)
{
    char buf[96];
    char hex[24];
    int n = 0, i, len = 0;
    unsigned long long v = (unsigned long long)value;
    static const char digits[] = "0123456789abcdef";
    if (!v) hex[n++] = '0';
    while (v > 0 && n < 20) { hex[n++] = digits[v & 15]; v >>= 4; }
    while (tag[len] && len < 40) { buf[len] = tag[len]; len++; }
    for (i = n - 1; i >= 0 && len < 88; i--) buf[len++] = hex[i];
    buf[len++] = '\n';
    log_write(buf, (DWORD)len);
}

static void log_str(const char *tag, const char *text)
{
    char buf[256];
    int len = 0;
    while (tag[len] && len < 40) { buf[len] = tag[len]; len++; }
    if (text) {
        int i = 0;
        while (text[i] && len < 250) { buf[len++] = text[i++]; }
    }
    buf[len++] = '\n';
    log_write(buf, (DWORD)len);
}

static int append_hex(char *buf, int len, DWORD v)
{
    char tmp[12];
    int n = 0;
    static const char digits[] = "0123456789abcdef";
    if (!v) tmp[n++] = '0';
    while (v > 0 && n < 10) { tmp[n++] = digits[v & 15]; v >>= 4; }
    while (n > 0 && len < 120) buf[len++] = tmp[--n];
    return len;
}

static int append_dec(char *buf, int len, DWORD v)
{
    char tmp[16];
    int n = 0;
    if (!v) tmp[n++] = '0';
    while (v > 0 && n < 12) { tmp[n++] = (char)('0' + (v % 10)); v /= 10; }
    while (n > 0 && len < 120) buf[len++] = tmp[--n];
    return len;
}

static void log_ev(const char *tag, DWORD a, DWORD b, DWORD c, DWORD d)
{
    char buf[160];
    int len = 0;
    const char *p = tag;
    if (g_ev_count >= 400000) return;
    g_ev_count++;
    while (*p && len < 40) buf[len++] = *p++;
    buf[len++] = ' ';
    len = append_hex(buf, len, a);
    buf[len++] = ' ';
    len = append_hex(buf, len, b);
    buf[len++] = ' ';
    len = append_hex(buf, len, c);
    buf[len++] = ' ';
    len = append_hex(buf, len, d);
    buf[len++] = ' ';
    len = append_hex(buf, len, GetCurrentThreadId());
    buf[len++] = ' ';
    len = append_dec(buf, len, GetTickCount() - g_t0);
    buf[len++] = '\n';
    log_write(buf, (DWORD)len);
}

static int same_name(const char *a, const char *b)
{
    while (*a && *a == *b) { a++; b++; }
    return *a == *b;
}

static int parse_hex(const char *s, int len, DWORD *out)
{
    DWORD v = 0;
    int i = 0;
    if (len > 2 && s[0] == '0' && (s[1] == 'x' || s[1] == 'X')) i = 2;
    if (i >= len) return 0;
    for (; i < len; i++) {
        char c = s[i];
        DWORD d;
        if (c >= '0' && c <= '9') d = (DWORD)(c - '0');
        else if (c >= 'a' && c <= 'f') d = (DWORD)(c - 'a' + 10);
        else if (c >= 'A' && c <= 'F') d = (DWORD)(c - 'A' + 10);
        else return 0;
        v = (v << 4) | d;
    }
    *out = v;
    return 1;
}

static void parse_cfg(const char *buf)
{
    const char *p = buf;
    while (*p) {
        const char *line = p;
        int len;
        while (*p && *p != '\n' && *p != '\r') p++;
        len = (int)(p - line);
        while (*p == '\n' || *p == '\r') p++;
        if (len > 5 && line[0] == 'm' && line[1] == 'o' && line[2] == 'd' && line[3] == 'e' && line[4] == '=') {
            if (len >= 8 && line[5] == 'p') cfg_mode = 1;
            else if (len >= 9 && line[5] == 'b') cfg_mode = 0;
        }
        else if (len > 6 && line[0] == 'r' && line[1] == 'a' && line[2] == 'n' && line[3] == 'g' && line[4] == 'e' && line[5] == '=') {
            const char *s = line + 6;
            const char *dash = s;
            DWORD lo, hi;
            while (dash < line + len && *dash != '-') dash++;
            if (dash < line + len && parse_hex(s, (int)(dash - s), &lo)
                && parse_hex(dash + 1, (int)((line + len) - dash - 1), &hi)) {
                cfg_lo = lo; cfg_hi = hi;
            }
        }
        else if (len > 5 && line[0] == 't' && line[1] == 'i' && line[2] == 'n' && line[3] == 'y' && line[4] == '=') {
            DWORD v;
            if (parse_hex(line + 5, len - 5, &v)) cfg_tiny = v;
        }
        else if (len > 4 && line[0] == 'g' && line[1] == 'm' && line[2] == 's' && line[3] == '=') {
            if (len >= 6 && line[4] == 'o') cfg_gms = 1;
            else if (len >= 8 && line[4] == 'v' && line[5] == 'a' && line[6] == 'l' && line[7] == ':') {
                DWORD v;
                if (parse_hex(line + 8, len - 8, &v)) { cfg_gms_val = v; cfg_gms = 2; }
            }
            else if (len >= 6 && line[4] == 'f') cfg_gms = 0;
        }
        else if (len > 3 && line[0] == 'h' && line[1] == 'i' && line[2] == '=') {
            const char *s = line + 3;
            const char *dash = s;
            DWORD lo, hi;
            while (dash < line + len && *dash != '-') dash++;
            if (dash < line + len && parse_hex(s, (int)(dash - s), &lo)
                && parse_hex(dash + 1, (int)((line + len) - dash - 1), &hi)) {
                cfg_blk_lo = lo; cfg_blk_hi = hi; cfg_blk_on = 1;
            }
        }
        else if (len > 3 && line[0] == 'f' && line[1] == 'x' && line[2] == '=') {
            int k;
            if (len >= 7 && line[3] == 's' && line[4] == 'a' && line[5] == 'f' && line[6] == 'e') {
                cfg_fxsafe = 1;
            }
            else {
                for (k = 3; k < len; k++) {
                    if (line[k] == 's') cfg_fxskip = 1;
                    if (line[k] == 'w') cfg_fxwait = 1;
                }
            }
        }
        else if (len > 6 && line[0] == 'n' && line[1] == 'p' && line[2] == 'r' && line[3] == 'o' && line[4] == 'c' && line[5] == '=') {
            DWORD v;
            if (parse_hex(line + 6, len - 6, &v)) cfg_nproc = v;
        }
        else if (len > 5 && line[0] == 'i' && line[1] == 'n' && line[2] == 'e' && line[3] == 'r' && line[4] == 't') {
            cfg_inert = 1;
        }
        else if (len > 7 && line[0] == 'n' && line[1] == 'o' && line[2] == 's' && line[3] == 'o' && line[4] == 'u' && line[5] == 'n' && line[6] == 'd') {
            cfg_nosound = 1;
        }
        else if (len > 6 && line[0] == 'u' && line[1] == 'n' && line[2] == 'w' && line[3] == 'i' && line[4] == 'n' && line[5] == 'd') {
            cfg_unwind = 1;
        }
        else if (len > 7 && line[0] == 'r' && line[1] == 'e' && line[2] == 's' && line[3] == 'i'
                 && line[4] == 'z' && line[5] == 'e' && line[6] == '=') {
            cfg_resize = !(line[7] == '0' || line[7] == 'o' || line[7] == 'f');
        }
    }
}

static void load_cfg(void)
{
    HANDLE h;
    char buf[512];
    DWORD n = 0;
    cfg_mode = 1;
    cfg_gms = 0;
    cfg_gms_val = 0;
    cfg_lo = 0x24000000;
    cfg_hi = 0x24800000;
    cfg_tiny = 0x10000;
    cfg_blk_on = 0;
    cfg_fxskip = 0;
    cfg_fxwait = 0;
    cfg_fxsafe = 0;
    cfg_nproc = 0;
    cfg_inert = 0;
    cfg_nosound = 0;
    cfg_unwind = 0;
    cfg_resize = 1;
    if (g_cfg_path[0]) {
        h = CreateFileA(g_cfg_path, GENERIC_READ, FILE_SHARE_READ | FILE_SHARE_WRITE, 0,
                        OPEN_EXISTING, FILE_ATTRIBUTE_NORMAL, 0);
        if (h != INVALID_HANDLE_VALUE) {
            if (ReadFile(h, buf, sizeof(buf) - 1, &n, 0)) {
                buf[n] = 0;
                parse_cfg(buf);
            }
            CloseHandle(h);
        }
    }
    cfg_loaded = 1;
}

static ULONGLONG scan_free_virtual64(void)
{
    ULONGLONG free_bytes = 0;
    ULONG_PTR addr = 0;
    MEMORY_BASIC_INFORMATION mbi;
    for (;;) {
        ULONG_PTR next;
        if (!VirtualQuery((LPCVOID)addr, &mbi, sizeof(mbi))) break;
        if (mbi.State == MEM_FREE) free_bytes += (ULONGLONG)mbi.RegionSize;
        next = (ULONG_PTR)mbi.BaseAddress + (ULONG_PTR)mbi.RegionSize;
        if (next <= addr) break;
        addr = next;
    }
    return free_bytes;
}

static DWORD pick_gms(DWORD orig, ULONGLONG free_bytes)
{
    if (!cfg_loaded) load_cfg();
    switch (cfg_gms) {
        case 1: return orig;
        case 2: return cfg_gms_val;
        default: return (DWORD)free_bytes;
    }
}

static void WINAPI hook_GlobalMemoryStatus(LPMEMORYSTATUS st)
{
    void *ra = __builtin_return_address(0);
    DWORD orig;
    DWORD val;
    if (!st) return;
    if (g_orig_gms) g_orig_gms(st);
    orig = st->dwAvailVirtual;
    val = pick_gms(orig, scan_free_virtual64());
    if (g_gms_calls < 60) {
        log_hex("gms ra=", (DWORD_PTR)ra);
        log_hex("gms len=", st->dwLength);
        log_hex("gms load=", st->dwMemoryLoad);
        log_hex("gms totalPhys=", st->dwTotalPhys);
        log_hex("gms availPhys=", st->dwAvailPhys);
        log_hex("gms totalPF=", st->dwTotalPageFile);
        log_hex("gms availPF=", st->dwAvailPageFile);
        log_hex("gms totalV=", st->dwTotalVirtual);
        log_hex("gms origV=", orig);
        log_hex("gms newV=", val);
    }
    g_gms_calls++;
    log_ev("gms", orig, val, (DWORD)(DWORD_PTR)ra, 0);
    st->dwAvailVirtual = val;
}

static void WINAPI hook_GlobalMemoryStatusEx(LPMEMORYSTATUSEX st)
{
    void *ra = __builtin_return_address(0);
    ULONGLONG orig;
    DWORD val;
    if (!st) return;
    if (g_orig_gms_ex) g_orig_gms_ex(st);
    orig = st->ullAvailVirtual;
    val = pick_gms((DWORD)orig, scan_free_virtual64());
    st->ullAvailVirtual = val;
    if (g_ex_calls < 60) {
        log_hex("ex ra=", (DWORD_PTR)ra);
        log_hex("ex load=", st->dwMemoryLoad);
        log_hex("ex totalPhys=", st->ullTotalPhys);
        log_hex("ex availPhys=", st->ullAvailPhys);
        log_hex("ex totalPF=", st->ullTotalPageFile);
        log_hex("ex availPF=", st->ullAvailPageFile);
        log_hex("ex totalV=", st->ullTotalVirtual);
        log_hex("ex orig=", orig);
        log_hex("ex new=", val);
    }
    g_ex_calls++;
    log_ev("gme", (DWORD)orig, val, (DWORD)(DWORD_PTR)ra, 0);
}

static BOOL WINAPI hook_VirtualFree(LPVOID addr, SIZE_T size, DWORD type)
{
    BOOL r = g_orig_vf ? g_orig_vf(addr, size, type) : 0;
    log_ev("vf", (DWORD)(DWORD_PTR)addr, (DWORD)size, type, (DWORD)r);
    return r;
}

static BOOL WINAPI hook_IsProcessorFeaturePresent(DWORD f)
{
    BOOL r = g_orig_pf ? g_orig_pf(f) : 0;
    log_ev("pf", f, (DWORD)r, 0, 0);
    return r;
}

static void WINAPI hook_GetSystemInfo(LPSYSTEM_INFO si)
{
    if (!si) return;
    if (g_orig_gsi) g_orig_gsi(si);
    if (cfg_nproc) si->dwNumberOfProcessors = cfg_nproc;
    log_ev("si page", si->dwPageSize, (DWORD)(DWORD_PTR)si->lpMinimumApplicationAddress,
           (DWORD)(DWORD_PTR)si->lpMaximumApplicationAddress, si->dwAllocationGranularity);
    log_ev("si nproc", si->dwNumberOfProcessors, si->dwProcessorType, si->wProcessorArchitecture, 0);
}

/*
 * Diagnostic only: SJS.EXE's unpacked helper at RVA 0x44530 walks a table of
 * blocks and rebases pointers.  The Wine crash happens inside it while it
 * reads a bogus table base (page fault at 0x7bbc2000).  Patch it after the
 * packer has unpacked the code and log its arguments.
 */
static DWORD lookup_alloc_size(DWORD ptr)
{
    DWORD i, n = g_track_n < TRACK_N ? g_track_n : TRACK_N;
    for (i = 0; i < n; i++) {
        DWORD idx = (g_track_n - 1 - i) % TRACK_N;
        if (g_track_addr[idx] == ptr) return g_track_size[idx];
    }
    return 0;
}

/*
 * 0x444530 的安全重实现：只改写落在本块范围内的偏移，坏掉的计数跳过。
 * 原实现遇到坏值会一路读到块外（Wine 下的崩溃点）。返回改写条目数。
 */
static DWORD safe_relocate(DWORD base, DWORD size, DWORD *bad)
{
    DWORD count, i, maxent, fixed = 0;
    if (!base || size < 8) return 0;
    if (bad) *bad = 0;
    if (*(DWORD *)base != 0x353253) {
        /* 内容没被正确初始化：写成“空 S2S 表”，别让后面拿垃圾计数去解引用 */
        *(DWORD *)base = 0x353253;
        *(DWORD *)(base + 4) = 0;
        if (bad) *bad |= 8;
        return 0;
    }
    count = *(DWORD *)(base + 4);
    maxent = (size - 8) / 4;
    if (count > maxent) { if (bad) *bad |= 1; count = maxent; }
    for (i = 0; i < count; i++) {
        DWORD *slot = (DWORD *)(base + 8 + i * 4);
        DWORD e = *slot;
        DWORD v, cnt2, j;
        if (e == 0) continue;
        v = base + e;
        if (v <= base || v + 0x14 > base + size) { if (bad) *bad |= 2; continue; }
        *slot = v;
        fixed++;
        cnt2 = *(DWORD *)(v + 4);
        if (cnt2 == 0) continue;
        {
            DWORD avail = (base + size - (v + 0x14)) / 4;
            if (cnt2 > avail) {
                /* 子表计数是垃圾：清成 0，别把整块都当成偏移数组去加 base */
                *(DWORD *)(v + 4) = 0;
                if (bad) *bad |= 4;
                continue;
            }
            for (j = 0; j < cnt2; j++) {
                DWORD *p = (DWORD *)(v + 0x14 + j * 4);
                *p = *p + base;
            }
        }
    }
    return fixed;
}

__attribute__((used)) DWORD fixup_log_c(DWORD ret, DWORD arg1, DWORD arg2)
{
    DWORD ptr = 0;
    DWORD cnt = 0;
    DWORD skip = 0;
    if (!cfg_loaded) load_cfg();
    if (g_fx_calls < 300) {
        log_hex("fx ret=", ret);
        log_hex("fx t=", arg1);
        log_hex("fx idx=", arg2);
    }
    if (arg1 != 0) {
        MEMORY_BASIC_INFORMATION mbi;
        DWORD slot = arg1 + arg2 * 4;
        if (VirtualQuery((LPCVOID)slot, &mbi, sizeof(mbi)) && mbi.State == MEM_COMMIT)
            ptr = *(DWORD *)slot;
        if (ptr != 0 && VirtualQuery((LPCVOID)(ptr + 4), &mbi, sizeof(mbi))
            && mbi.State == MEM_COMMIT)
            cnt = *(DWORD *)(ptr + 4);
    }
    if (g_fx_calls < 300) {
        log_hex("fx ptr=", ptr);
        log_hex("fx cnt=", cnt);
    }
    if (g_fx_calls < 60 && ptr != 0) {
        MEMORY_BASIC_INFORMATION mbi;
        if (VirtualQuery((LPCVOID)ptr, &mbi, sizeof(mbi)) && mbi.State == MEM_COMMIT) {
            DWORD *d = (DWORD *)ptr;
            DWORD i, page;
            log_ev("fxd", d[0], d[1], d[2], d[3]);
            log_ev("fxd", d[4], d[5], d[6], d[7]);
            if (g_fx_calls < 12) {
                log_ev("fxe", d[8], d[9], d[10], d[11]);
                log_ev("fxe", d[12], d[13], d[14], d[15]);
                log_ev("fxe", d[16], d[17], d[18], d[19]);
                log_ev("fxe", d[20], d[21], d[22], d[23]);
                for (page = 0; page < 8; page++) {
                    DWORD nz = 0, nzb = 0;
                    BYTE *pg = (BYTE *)ptr + page * 0x1000;
                    if (!VirtualQuery((LPCVOID)pg, &mbi, sizeof(mbi)) || mbi.State != MEM_COMMIT) break;
                    for (i = 0; i < 0x1000; i += 4)
                        if (*(DWORD *)(pg + i) != 0) nz++;
                    for (i = 0; i < 0x1000; i++)
                        if (pg[i] != 0) nzb++;
                    log_ev("fxn", page, nz, nzb, 0);
                    if (page == 0 && nz <= 16) {
                        DWORD shown = 0;
                        for (i = 0; i < 0x1000 && shown < 10; i += 4) {
                            DWORD v = *(DWORD *)(pg + i);
                            if (v != 0) {
                                log_ev("fxo", i, v, 0, 0);
                                shown++;
                            }
                        }
                    }
                }
            }
        }
    }
    if (cfg_fxwait && ptr != 0) {
        MEMORY_BASIC_INFORMATION mbi;
        if (VirtualQuery((LPCVOID)ptr, &mbi, sizeof(mbi)) && mbi.State == MEM_COMMIT
            && *(DWORD *)ptr != 0x353253) {
            Sleep(300);
            if (VirtualQuery((LPCVOID)ptr, &mbi, sizeof(mbi)) && mbi.State == MEM_COMMIT) {
                log_hex("fx wait0=", *(DWORD *)ptr);
                log_hex("fx wait1=", *(DWORD *)(ptr + 4));
            }
        }
    }
    if (cfg_fxskip && ptr != 0) {
        MEMORY_BASIC_INFORMATION mbi;
        if (VirtualQuery((LPCVOID)ptr, &mbi, sizeof(mbi)) && mbi.State == MEM_COMMIT
            && *(DWORD *)ptr != 0x353253) {
            log_hex("fx skip=", ptr);
            skip = 1;
        }
    }
    if (cfg_fxsafe && ptr != 0) {
        DWORD sz = lookup_alloc_size(ptr);
        DWORD bad = 0;
        DWORD fixed = 0;
        if (sz > 0) fixed = safe_relocate(ptr, sz, &bad);
        log_ev("fxs", sz, fixed, bad, 0);
        skip = 1;
    }
    g_fx_calls++;
    return skip;
}

static void __attribute__((naked, used)) hook_fixup(void)
{
    __asm__ __volatile__(
        "pushfl\n\t"
        "pushal\n\t"
        "movl 0x28(%esp), %eax\n\t"
        "movl 0x2c(%esp), %ecx\n\t"
        "movl 0x24(%esp), %edx\n\t"
        "pushl %ecx\n\t"
        "pushl %eax\n\t"
        "pushl %edx\n\t"
        "call fixup_log_c\n\t"
        "addl $12, %esp\n\t"
        "testl %eax, %eax\n\t"
        "jz 0f\n\t"
        "popal\n\t"
        "popfl\n\t"
        "ret\n\t"
        "0:\n\t"
        "popal\n\t"
        "popfl\n\t"
        "jmp *g_fx_tramp\n\t"
    );
}

static void try_patch_fixup(void)
{
    BYTE *base;
    BYTE *p;
    DWORD old;
    int i;
    if (g_fx_patched) return;
    base = (BYTE *)GetModuleHandleW((LPCWSTR)0);
    if (!base) return;
    p = base + 0x44530;
    if (p[0] != 0x9c || p[1] != 0x60 || p[2] != 0x8b || p[3] != 0x5c
        || p[4] != 0x24 || p[5] != 0x28) return;
    if (!g_fx_tramp) {
        g_fx_tramp = (BYTE *)VirtualAlloc(0, 64, MEM_COMMIT | MEM_RESERVE, PAGE_EXECUTE_READWRITE);
        if (!g_fx_tramp) return;
    }
    for (i = 0; i < 6; i++) g_fx_tramp[i] = p[i];
    g_fx_tramp[6] = 0xE9;
    *(int *)(g_fx_tramp + 7) = (int)((p + 6) - (g_fx_tramp + 11));
    if (!VirtualProtect(p, 5, PAGE_EXECUTE_READWRITE, &old)) return;
    p[0] = 0xE9;
    *(int *)(p + 1) = (int)((BYTE *)hook_fixup - (p + 5));
    VirtualProtect(p, 5, old, &old);
    FlushInstructionCache(GetCurrentProcess(), p, 5);
    g_fx_patched = 1;
    log_hex("fx patched=", (DWORD_PTR)p);
}

static int g_misc_patched;
static int g_misc_tries;

/*
 * 临时实验：nosound=1 时让 OGV / OggS 两个音频解码函数直接返回 NULL，
 * 看引擎能不能在“没声音”的情况下把启动流程走完。
 */
static void try_patch_misc(void)
{
    BYTE *base;
    BYTE *p;
    DWORD old;
    int ok = 0;
    base = (BYTE *)GetModuleHandleW((LPCWSTR)0);
    if (!base) return;
    g_misc_tries++;
    if (g_misc_tries % 500 == 1) log_hex("misc w=", *(DWORD *)(base + 0x48f280));
    if (cfg_nosound) {
        p = base + 0x48f280;
        if (p[0] == 0x51 && p[1] == 0x53 && p[2] == 0x55 && p[3] == 0x8b) {
            if (VirtualProtect(p, 8, PAGE_EXECUTE_READWRITE, &old)) {
                p[0] = 0x31; p[1] = 0xC0; p[2] = 0xC3;
                VirtualProtect(p, 8, old, &old);
                FlushInstructionCache(GetCurrentProcess(), p, 8);
                log_hex("nosound ogv=", (DWORD_PTR)p);
                ok = 1;
            }
        }
        p = base + 0x48ec20;
        if (p[0] == 0xb8 && p[1] == 0x1c && p[2] == 0x13) {
            if (VirtualProtect(p, 8, PAGE_EXECUTE_READWRITE, &old)) {
                p[0] = 0x31; p[1] = 0xC0; p[2] = 0xC3;
                VirtualProtect(p, 8, old, &old);
                FlushInstructionCache(GetCurrentProcess(), p, 8);
                log_hex("nosound ogg=", (DWORD_PTR)p);
                ok = 1;
            }
        }
    }
    if (ok || g_misc_tries > 12000) {
        g_misc_patched = 1;
        log_str("misc patched=", "1");
    }
}

static LPVOID WINAPI ffi_VirtualAlloc(LPVOID addr, SIZE_T size, DWORD type, DWORD prot)
{
    LPVOID r = g_orig_va ? g_orig_va(addr, size, type, prot) : 0;
    if (size >= 0x10000) {
        log_ev("vad", (DWORD)size, (DWORD)(DWORD_PTR)r, type, (DWORD)(DWORD_PTR)addr);
        if (g_va_logs < 40 && size >= 0x100000) {
            log_hex("va size=", (DWORD_PTR)size);
            log_hex("va type=", type);
            log_hex("va ret=", (DWORD_PTR)r);
            g_va_logs++;
        }
    }
    return r;
}

/*
 * Returned only from the hooked GetProcAddress.  The engine resolves
 * "VirtualAlloc" through GetProcAddress inside its VM's fill routine and uses
 * the result to fill the 32-bit address space.
 */
BYTE *g_rb_tramp;
static int g_rb_patched;
static DWORD g_design_w, g_design_h;

void __attribute__((used)) resize_fix_c(DWORD *args)
{
    DWORD ret = ((DWORD *)args)[-1];
    DWORD w = args[0], h = args[1];
    int sw = 0, sh = 0;
    int tw, th;
    long long lhs, rhs, diff;
    log_ev("rb", ret, w, h, args[2]);
    log_hex("rb4=", args[3]);
    if (!cfg_resize) return;
    if (!g_gsm) return;
    sw = g_gsm(0);
    sh = g_gsm(1);
    if (sw < 320 || sh < 200 || w < 320 || h < 200) return;
    if (w >= (DWORD)sw || h >= (DWORD)sh) return;
    // 只有「和桌面同宽高比、且明显小于桌面」的窗口化请求才提升到桌面分辨率。
    // 椎名里緒在窗口模式启动时会把 1920x1080 重设成 848x477（16:9 约 1/2.26），
    // 旧 DirectDraw 路径不会放大，导致手机双指放大后文字发糊。
    if ((long long)w * 5 > (long long)sw * 4 && (long long)h * 5 > (long long)sh * 4) return;
    lhs = (long long)w * sh;
    rhs = (long long)h * sw;
    diff = lhs > rhs ? lhs - rhs : rhs - lhs;
    if (diff * 100 > rhs) return;
    tw = sw;
    th = sh;
    // 目标是实际客户区尺寸（主窗口带标题栏，客户区往往比桌面矮几十像素）。
    // 引擎表面与客户区 1:1 对齐时鼠标命中测试才不会偏；否则渲染 1080 高、
    // 窗口只有 1065 高，伸缩会让标题菜单点不中。
    if (g_gfw && g_gcr) {
        HWND fg = g_gfw();
        RECT rc;
        if (fg && g_gcr(fg, &rc)) {
            int cw = (int)(rc.right - rc.left);
            int ch = (int)(rc.bottom - rc.top);
            if (cw >= 320 && ch >= 200 && cw <= sw && ch <= sh) {
                tw = cw;
                th = ch;
            }
        }
    }
    args[0] = (DWORD)(tw & ~1);
    args[1] = (DWORD)(th & ~1);
    g_design_w = w;
    g_design_h = h;
    log_ev("rbov", args[0], args[1], w, h);
}

static void __attribute__((naked, used)) hook_resize(void)
{
    __asm__ __volatile__(
        "pushal\n\t"
        "pushfl\n\t"
        "movl %esp, %ebx\n\t"
        "leal 40(%ebx), %eax\n\t"
        "pushl %eax\n\t"
        "call resize_fix_c\n\t"
        "addl $4, %esp\n\t"
        "movl %ebx, %esp\n\t"
        "popfl\n\t"
        "popal\n\t"
        "jmp *g_rb_tramp\n\t"
    );
}

static void try_patch_resize(void)
{
    BYTE *base;
    BYTE *p;
    DWORD old;
    int i;
    if (g_rb_patched) return;
    base = (BYTE *)GetModuleHandleW((LPCWSTR)0);
    if (!base) return;
    /* 内存反汇编里的 VA 是 0x426bd0，模块基址 0x400000，所以这里是 RVA 0x26bd0。 */
    p = base + 0x26bd0;
    if (p[0] != 0x8b || p[1] != 0x44 || p[2] != 0x24 || p[3] != 0x0c
        || p[4] != 0x83 || p[5] != 0xec || p[6] != 0x20) return;
    if (!g_rb_tramp) {
        g_rb_tramp = (BYTE *)VirtualAlloc(0, 64, MEM_COMMIT | MEM_RESERVE, PAGE_EXECUTE_READWRITE);
        if (!g_rb_tramp) return;
    }
    for (i = 0; i < 7; i++) g_rb_tramp[i] = p[i];
    g_rb_tramp[7] = 0xE9;
    *(int *)(g_rb_tramp + 8) = (int)((p + 7) - (g_rb_tramp + 12));
    if (!VirtualProtect(p, 7, PAGE_EXECUTE_READWRITE, &old)) return;
    p[0] = 0xE9;
    *(int *)(p + 1) = (int)((BYTE *)hook_resize - (p + 5));
    p[5] = 0x90; p[6] = 0x90;
    VirtualProtect(p, 7, old, &old);
    FlushInstructionCache(GetCurrentProcess(), p, 7);
    g_rb_patched = 1;
    log_str("rb=", "patched");
}

BYTE *g_cm_tramp;
static int g_cm_patched;

/*
 * 引擎把脚本画面的逻辑坐标固定在 848x477（第二个 resize 请求），
 * 实际渲染表面被我们提升到 1920x1064 后，引擎自己的鼠标坐标仍按
 * 窗口客户区原始像素返回（AdjustMousePos=0），导致菜单命中区与画面
 * 错位。这里直接替换引擎的“取鼠标客户区坐标”函数（VA 0x40d7c0）：
 * 覆盖分辨率时把客户区坐标按 设计尺寸 / 实际表面 比例缩回逻辑坐标；
 * 没覆盖时调用原函数，行为完全不变。
 */
void __attribute__((used)) cursor_fix_c(int *outX, int *outY)
{
    BYTE *base = (BYTE *)GetModuleHandleW((LPCWSTR)0);
    if (base && g_design_w >= 320 && g_design_h >= 200) {
        DWORD aw = *(DWORD *)(DWORD_PTR)(base + 0xc21f0);
        DWORD ah = *(DWORD *)(DWORD_PTR)(base + 0xc21f4);
        if (aw >= 320 && ah >= 200 && (aw != g_design_w || ah != g_design_h)) {
            POINT pt;
            DWORD hwnd = *(DWORD *)(DWORD_PTR)(base + 0x909bc4);
            if (g_gcp && g_gcp(&pt)) {
                if (g_stc && hwnd) g_stc((HWND)(DWORD_PTR)hwnd, &pt);
                if (outX) *outX = (int)((pt.x * (int)g_design_w) / (int)aw);
                if (outY) *outY = (int)((pt.y * (int)g_design_h) / (int)ah);
                return;
            }
            if (outX) *outX = 0;
            if (outY) *outY = 0;
            return;
        }
    }
    if (g_cm_tramp) {
        ((void (__cdecl *)(int *, int *))g_cm_tramp)(outX, outY);
    }
    else {
        if (outX) *outX = 0;
        if (outY) *outY = 0;
    }
}

static void try_patch_cursor(void)
{
    BYTE *base;
    BYTE *p;
    DWORD old;
    int i;
    if (g_cm_patched) return;
    base = (BYTE *)GetModuleHandleW((LPCWSTR)0);
    if (!base) return;
    /* 原函数 VA 0x40d7c0（RVA 0xd7c0），prologue 共 7 字节。 */
    p = base + 0xd7c0;
    if (p[0] != 0x83 || p[1] != 0xec || p[2] != 0x10 || p[3] != 0x8d
        || p[4] != 0x44 || p[5] != 0x24 || p[6] != 0x08) return;
    if (!g_cm_tramp) {
        g_cm_tramp = (BYTE *)VirtualAlloc(0, 64, MEM_COMMIT | MEM_RESERVE, PAGE_EXECUTE_READWRITE);
        if (!g_cm_tramp) return;
    }
    for (i = 0; i < 7; i++) g_cm_tramp[i] = p[i];
    g_cm_tramp[7] = 0xE9;
    *(int *)(g_cm_tramp + 8) = (int)((p + 7) - (g_cm_tramp + 12));
    if (!VirtualProtect(p, 7, PAGE_EXECUTE_READWRITE, &old)) return;
    p[0] = 0xE9;
    *(int *)(p + 1) = (int)((BYTE *)cursor_fix_c - (p + 5));
    p[5] = 0x90; p[6] = 0x90;
    VirtualProtect(p, 7, old, &old);
    FlushInstructionCache(GetCurrentProcess(), p, 7);
    g_cm_patched = 1;
    log_str("cursor=", "patched");
}

static LPVOID WINAPI ffi_EngineVirtualAlloc(LPVOID addr, SIZE_T size, DWORD type, DWORD prot)
{
    static DWORD blocked;
    static DWORD allowed_logs;
    int allow;
    LPVOID r;

    if (g_ffi_calls < 400 || !cfg_loaded) load_cfg();
    if (!g_fx_patched && g_ffi_calls < 4000) try_patch_fixup();
    if (!g_rb_patched && g_ffi_calls < 4000) try_patch_resize();
    if (!g_cm_patched && g_ffi_calls < 4000) try_patch_cursor();
    if (!g_misc_patched) try_patch_misc();
    allow = (size >= cfg_lo && size <= cfg_hi) || size < cfg_tiny || cfg_mode;
    r = allow ? (g_orig_va ? g_orig_va(addr, size, type, prot) : NULL) : NULL;
    if (r != 0 && cfg_blk_on && (DWORD)(DWORD_PTR)r >= cfg_blk_lo && (DWORD)(DWORD_PTR)r < cfg_blk_hi) {
        if (g_orig_vf) g_orig_vf(r, 0, MEM_RELEASE);
        log_ev("blkhi", (DWORD)size, (DWORD)(DWORD_PTR)r, 0, 0);
        r = NULL;
    }
    if (r != 0) {
        DWORD ti = g_track_n++ % TRACK_N;
        g_track_addr[ti] = (DWORD)(DWORD_PTR)r;
        g_track_size[ti] = (DWORD)size;
    }
    log_ev("ffi", (DWORD)size, (DWORD)(DWORD_PTR)r, (DWORD)type, (DWORD)(allow ? 1 : 0));
    if (r != 0 && size >= 8 && size <= 0x4000) {
        DWORD *d = (DWORD *)r;
        log_ev("nz", (DWORD)size, (DWORD)(DWORD_PTR)r, d[0], d[1]);
    }
    if (g_ffi_calls < 12) {
        log_hex("ffi va addr=", (DWORD_PTR)addr);
        log_hex("ffi va size=", (DWORD_PTR)size);
        log_hex("ffi va type=", type);
        log_hex("ffi va prot=", prot);
        log_hex("ffi va ret=", (DWORD_PTR)r);
        log_str("ffi va allow=", allow ? "1" : "0");
    }
    g_ffi_calls++;
    if (allow) {
        if (allowed_logs < 40 && (size >= 0x100000 || g_ffi_calls < 8)) {
            log_hex("allow va size=", (DWORD_PTR)size);
            log_hex("allow va ret=", (DWORD_PTR)r);
            allowed_logs++;
        }
    }
    else if (blocked < 24) {
        log_hex("blk va size=", (DWORD_PTR)size);
        blocked++;
    }
    return r;
}

static FARPROC WINAPI hook_GetProcAddress(HMODULE mod, LPCSTR name)
{
    static DWORD gpa_calls;
    FARPROC real;
    if (!g_orig_gpa) return 0;
    real = g_orig_gpa(mod, name);
    if (!name) return real;
    if (gpa_calls < 2000) {
        log_str("gpa ", name);
        log_hex("gpa mod=", (DWORD_PTR)mod);
        gpa_calls++;
    }
    if (same_name(name, "VirtualAlloc")) return (FARPROC)ffi_EngineVirtualAlloc;
    if (same_name(name, "VirtualFree")) {
        if (!g_orig_vf) g_orig_vf = (VF_t)real;
        return (FARPROC)hook_VirtualFree;
    }
    if (same_name(name, "IsProcessorFeaturePresent")) {
        if (!g_orig_pf) g_orig_pf = (PF_t)real;
        return (FARPROC)hook_IsProcessorFeaturePresent;
    }
    if (same_name(name, "GetSystemInfo")) {
        if (!g_orig_gsi) g_orig_gsi = (GSI_t)real;
        return (FARPROC)hook_GetSystemInfo;
    }
    if (same_name(name, "GlobalMemoryStatusEx")) return (FARPROC)hook_GlobalMemoryStatusEx;
    return real;
}

/*
 * kernelbase!GlobalMemoryStatusEx starts with "mov edi,edi; push ebp; mov
 * ebp,esp" (Wine 9.x/10.x and Windows 32-bit builds).  Inline-hook so direct
 * callers that resolved the address before GetProcAddress was hooked are also
 * covered.
 */
static int patch_export_ex(void)
{
    HMODULE kb = GetModuleHandleW(L"kernelbase.dll");
    BYTE *p;
    BYTE *tr;
    DWORD old;
    int i;
    if (!kb) return 0;
    p = (BYTE *)GetProcAddress(kb, "GlobalMemoryStatusEx");
    if (!p) return 0;
    if (p[0] != 0x8b || p[1] != 0xff || p[2] != 0x55 || p[3] != 0x8b || p[4] != 0xec) {
        log_hex("exhook unexpected=", (DWORD_PTR)p[0] | ((DWORD_PTR)p[1] << 8)
            | ((DWORD_PTR)p[2] << 16) | ((DWORD_PTR)p[3] << 24));
        return -1;
    }
    tr = (BYTE *)VirtualAlloc(0, 32, MEM_COMMIT | MEM_RESERVE, PAGE_EXECUTE_READWRITE);
    if (!tr) return -2;
    for (i = 0; i < 5; i++) tr[i] = p[i];
    tr[5] = 0xE9;
    *(int *)(tr + 6) = (int)((p + 5) - (tr + 10));
    if (!VirtualProtect(p, 5, PAGE_EXECUTE_READWRITE, &old)) return -3;
    p[0] = 0xE9;
    *(int *)(p + 1) = (int)((BYTE *)hook_GlobalMemoryStatusEx - (p + 5));
    VirtualProtect(p, 5, old, &old);
    FlushInstructionCache(GetCurrentProcess(), p, 5);
    g_orig_gms_ex = (GMSEx_t)tr;
    g_ex_calls = 0;
    return 1;
}

static int patch_main_iat(void)
{
    HMODULE exe = GetModuleHandleW((LPCWSTR)0);
    BYTE *base = (BYTE *)exe;
    IMAGE_DOS_HEADER *dos;
    IMAGE_NT_HEADERS *nt;
    IMAGE_DATA_DIRECTORY *dir;
    IMAGE_IMPORT_DESCRIPTOR *imp;
    int patched = 0;
    if (!exe || !base) return 0;
    dos = (IMAGE_DOS_HEADER *)base;
    if (dos->e_magic != IMAGE_DOS_SIGNATURE) return 0;
    nt = (IMAGE_NT_HEADERS *)(base + dos->e_lfanew);
    if (nt->Signature != IMAGE_NT_SIGNATURE) return 0;
    dir = &nt->OptionalHeader.DataDirectory[IMAGE_DIRECTORY_ENTRY_IMPORT];
    if (!dir->VirtualAddress) return 0;
    imp = (IMAGE_IMPORT_DESCRIPTOR *)(base + dir->VirtualAddress);
    for (; imp->Name; imp++) {
        IMAGE_THUNK_DATA *names;
        IMAGE_THUNK_DATA *iat;
        if (!imp->OriginalFirstThunk) continue;
        names = (IMAGE_THUNK_DATA *)(base + imp->OriginalFirstThunk);
        iat = (IMAGE_THUNK_DATA *)(base + imp->FirstThunk);
        for (; names->u1.AddressOfData; names++, iat++) {
            IMAGE_IMPORT_BY_NAME *ibn;
            DWORD old;
            const char *fn;
            ULONG_PTR target;
            if (names->u1.Ordinal & IMAGE_ORDINAL_FLAG) continue;
            ibn = (IMAGE_IMPORT_BY_NAME *)(base + names->u1.AddressOfData);
            fn = (const char *)ibn->Name;
            if (same_name(fn, "GlobalMemoryStatus")) target = (ULONG_PTR)hook_GlobalMemoryStatus;
            else if (same_name(fn, "VirtualAlloc")) {
                if (!g_orig_va) g_orig_va = (VA_t)(ULONG_PTR)iat->u1.Function;
                target = (ULONG_PTR)ffi_VirtualAlloc;
            }
            else if (same_name(fn, "GetProcAddress")) {
                if (!g_orig_gpa) g_orig_gpa = (GPA_t)(ULONG_PTR)iat->u1.Function;
                target = (ULONG_PTR)hook_GetProcAddress;
            }
            else if (same_name(fn, "VirtualFree")) {
                if (!g_orig_vf) g_orig_vf = (VF_t)(ULONG_PTR)iat->u1.Function;
                target = (ULONG_PTR)hook_VirtualFree;
            }
            else if (same_name(fn, "IsProcessorFeaturePresent")) {
                if (!g_orig_pf) g_orig_pf = (PF_t)(ULONG_PTR)iat->u1.Function;
                target = (ULONG_PTR)hook_IsProcessorFeaturePresent;
            }
            else if (same_name(fn, "GetSystemInfo")) {
                if (!g_orig_gsi) g_orig_gsi = (GSI_t)(ULONG_PTR)iat->u1.Function;
                target = (ULONG_PTR)hook_GetSystemInfo;
            }
            else continue;
            if ((void *)(ULONG_PTR)iat->u1.Function == (void *)target) continue;
            if (VirtualProtect(&iat->u1.Function, sizeof(iat->u1.Function), PAGE_READWRITE, &old)) {
                iat->u1.Function = target;
                VirtualProtect(&iat->u1.Function, sizeof(iat->u1.Function), old, &old);
                FlushInstructionCache(GetCurrentProcess(), &iat->u1.Function, sizeof(iat->u1.Function));
                patched++;
            }
        }
    }
    return patched;
}

static void load_real_dinput(void)
{
    WCHAR path[MAX_PATH + 32];
    DWORD n;
    WCHAR *slash = path;
    WCHAR *p;
    WCHAR *name = L"dinput_real.dll";
    int i;
    if (!g_hinst) return;
    n = GetModuleFileNameW(g_hinst, path, MAX_PATH);
    if (!n || n >= MAX_PATH) return;
    for (p = path; *p; p++) {
        if (*p == L'\\' || *p == L'/') slash = p + 1;
    }
    for (i = 0; i < 20; i++) {
        slash[i] = name[i];
        if (!name[i]) break;
    }
    g_di_mod = LoadLibraryW(path);
    if (g_di_mod) g_di_create = (void *)GetProcAddress(g_di_mod, "DirectInputCreateA");
    log_hex("real dinput=", (DWORD_PTR)g_di_create);
}

HRESULT WINAPI DirectInputCreateA(HINSTANCE hinst, DWORD dwVersion, void **ppDI, void *punkOuter)
{
    typedef HRESULT (WINAPI *create_t)(HINSTANCE, DWORD, void **, void *);
    if (!g_di_create) load_real_dinput();
    if (!g_di_create) return E_FAIL;
    return ((create_t)g_di_create)(hinst, dwVersion, ppDI, punkOuter);
}

/* 诊断：崩溃时把异常地址、寄存器和栈上返回地址打进日志（不影响异常继续派发）。 */
static LONG CALLBACK torii_veh(PEXCEPTION_POINTERS ep)
{
    if (!ep || !ep->ExceptionRecord || !ep->ContextRecord) return EXCEPTION_CONTINUE_SEARCH;
    if (ep->ExceptionRecord->ExceptionCode == EXCEPTION_ACCESS_VIOLATION) {
        CONTEXT *c = ep->ContextRecord;
        DWORD *sp;
        DWORD i;
        log_ev("cxa", (DWORD)(DWORD_PTR)ep->ExceptionRecord->ExceptionAddress, c->Eip, c->Esp,
               (DWORD)(DWORD_PTR)ep->ExceptionRecord->ExceptionInformation[1]);
        log_ev("cxr", c->Eax, c->Ebx, c->Ecx, c->Edx);
        log_ev("cxr", c->Esi, c->Edi, c->Ebp, c->Esp);
        sp = (DWORD *)(DWORD_PTR)c->Esp;
        for (i = 0; i < 48; i += 4) {
            log_ev("sk", i * 4, sp[i], sp[i + 1], sp[i + 2]);
        }
        if (!cfg_loaded) load_cfg();
        if (cfg_unwind) {
            BYTE *base = (BYTE *)GetModuleHandleW((LPCWSTR)0);
            log_ev("uwb", (DWORD)(DWORD_PTR)base, c->Eip, (DWORD)(DWORD_PTR)c->Esp, 0);
            if (base && c->Eip >= (DWORD)(DWORD_PTR)(base + 0x48f430)
                && c->Eip <= (DWORD)(DWORD_PTR)(base + 0x48f454)) {
                DWORD *p = (DWORD *)(DWORD_PTR)c->Esp;
                DWORD k;
                log_ev("uwp", *(DWORD *)(DWORD_PTR)(c->Esp + 0x22e0), *(DWORD *)(DWORD_PTR)(c->Esp + 0x22ec),
                       *(DWORD *)(DWORD_PTR)(c->Esp + 0x22f4), *(DWORD *)(DWORD_PTR)(c->Esp + 0x22fc));
                for (k = 0; k < 0xA00; k++) {
                    if ((k & 0x3ff) == 0) {
                        MEMORY_BASIC_INFORMATION mbi;
                        BOOL q;
                        mbi.BaseAddress = 0; mbi.AllocationBase = 0; mbi.AllocationProtect = 0;
                        mbi.RegionSize = 0; mbi.State = 0; mbi.Protect = 0; mbi.Type = 0;
                        q = VirtualQuery((LPCVOID)(p + k), &mbi, sizeof(mbi));
                        log_ev("uwq", k, (DWORD)q, mbi.State, (DWORD)(DWORD_PTR)mbi.BaseAddress);
                        if (!q || mbi.State != MEM_COMMIT)
                            break;
                    }
                    if (p[k] == (DWORD)(DWORD_PTR)(base + 0x48f302)) {
                        DWORD S = (DWORD)(DWORD_PTR)(p + k);
                        DWORD old_ebx = *(DWORD *)(DWORD_PTR)(S - 0x22e0);
                        DWORD old_ebp = *(DWORD *)(DWORD_PTR)(S - 0x22e4);
                        DWORD old_esi = *(DWORD *)(DWORD_PTR)(S - 0x22e8);
                        DWORD old_edi = *(DWORD *)(DWORD_PTR)(S - 0x22ec);
                        log_ev("unwind", S, p[k], old_ebx, old_esi);
                        c->Ebx = old_ebx;
                        c->Ebp = old_ebp;
                        c->Esi = old_esi;
                        c->Edi = old_edi;
                        c->Esp = S + 4;
                        c->Eip = p[k];
                        return EXCEPTION_CONTINUE_EXECUTION;
                    }
                }
                log_ev("uwf", k, 0, 0, 0);
            }
        }
    }
    return EXCEPTION_CONTINUE_SEARCH;
}

BOOL WINAPI DllMain(HINSTANCE hinst, DWORD reason, LPVOID reserved)
{
    (void)reserved;
    if (reason == DLL_PROCESS_ATTACH) {
        int patched;
        g_hinst = hinst;
        g_t0 = GetTickCount();
        build_paths();
        load_cfg();
        DisableThreadLibraryCalls(hinst);
        log_hex("TORII_VMEM_SHIM attach=", (DWORD_PTR)GetModuleHandleW((LPCWSTR)0));
        if (cfg_inert) {
            log_str("inert=", "1");
            return TRUE;
        }
        g_orig_gms = (GMS_t)GetProcAddress(GetModuleHandleW(L"kernel32.dll"), "GlobalMemoryStatus");
        patched = patch_main_iat();
        log_hex("patched=", (DWORD_PTR)patched);
        log_hex("exhook=", (DWORD_PTR)patch_export_ex());
        {
            HMODULE u = LoadLibraryA("user32.dll");
            if (u) {
                g_gsm = (GSM_t)(void *)GetProcAddress(u, "GetSystemMetrics");
                g_gcr = (GCR_t)(void *)GetProcAddress(u, "GetClientRect");
                g_gfw = (GFW_t)(void *)GetProcAddress(u, "GetForegroundWindow");
                g_gcp = (GCP_t)(void *)GetProcAddress(u, "GetCursorPos");
                g_stc = (STC_t)(void *)GetProcAddress(u, "ScreenToClient");
            }
        }
        AddVectoredExceptionHandler(1, torii_veh);
    }
    return TRUE;
}
