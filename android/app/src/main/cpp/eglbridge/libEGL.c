/*
 * libEGL.so.1 —— Torii 的 EGL 桥。
 *
 * 背景（真机日志实锤）：
 *   Wine 10 的 wgl 只走 EGL（win32u.so 里有 egl_init / describe_egl_config，
 *   全库没有一个 glX 符号）。容器里却只有 gladio 的 libGL.so.1（纯 GLX），
 *   于是 gl 初始化必定死在：
 *       [BOX64] Error initializing native libEGL.so.1
 *       err:wgl:egl_init Failed to load libEGL.so.1
 *   D3D9 的 GalGame 平时靠 DXVK/Vulkan 出画面，看不出问题；
 *   一旦 quartz 播放过场动画（Video Renderer -> ddraw -> wined3d -> wgl），
 *   没有 GL 就没有画面 —— 表现就是「剧情一到 OP 就永久黑屏」。
 *
 * 本文件把 EGL 1.4 子集实现在 gladio 的 GLX 之上：
 *   EGLDisplay  = X11 Display*
 *   EGLConfig   = glXGetFBConfigs 返回的表项
 *   EGLContext  = glXCreateContextAttribsARB
 *   EGLSurface  = glXCreateWindow / glXCreatePbuffer
 *   SwapBuffers = glXSwapBuffers
 *
 * 编译目标必须是 **aarch64**（和 gladio 的 libGL.so.1 同架构）：
 * box64 的 wrapped-libs 里有 libEGL.so.1，x86_64 的 wine 调 dlopen 时
 * 由 box64 把这个原生库包一层转发过去，否则 x86_64 版根本不会被识别。
 *
 * 诊断日志写 /tmp/torii_egl.log 与 /sdcard/torii_egl.log（尽力而为）。
 */

#define _GNU_SOURCE
#include <dlfcn.h>
#include <stdarg.h>
#include <stddef.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

/* ------------------------------------------------------------------ */
/* 基础类型                                                            */
/* ------------------------------------------------------------------ */

typedef void *EGLDisplay;
typedef void *EGLConfig;
typedef void *EGLContext;
typedef void *EGLSurface;
typedef void *EGLClientBuffer;
typedef void *EGLImage;
typedef void *EGLSync;
typedef unsigned int EGLBoolean;
typedef unsigned int EGLenum;
typedef int EGLint;
typedef intptr_t EGLAttrib;
typedef void (*__eglMustCastToProperFunctionPointerType)(void);
typedef void *EGLNativeDisplayType;
typedef unsigned long EGLNativeWindowType; /* X11 Window (XID) */
typedef unsigned long EGLNativePixmapType;

typedef struct _XDisplay Display;
typedef unsigned long XID;
typedef XID GLXDrawable;
typedef XID GLXWindow;
typedef XID GLXPbuffer;
typedef struct __GLXFBConfigRec *GLXFBConfig;
typedef struct __GLXcontextRec *GLXContext;

#define EGLAPI __attribute__((visibility("default")))
#define EGL_NO_DISPLAY ((EGLDisplay)0)
#define EGL_NO_CONTEXT ((EGLContext)0)
#define EGL_NO_SURFACE ((EGLSurface)0)
#define EGL_NO_IMAGE ((EGLImage)0)
#define EGL_NO_SYNC ((EGLSync)0)
#define EGL_DEFAULT_DISPLAY ((EGLNativeDisplayType)0)
#define EGL_DONT_CARE ((EGLint)-1)
#define EGL_NONE 0x3038
#define EGL_TRUE 1
#define EGL_FALSE 0

/* EGL 错误码 */
#define EGL_SUCCESS 0x3000
#define EGL_NOT_INITIALIZED 0x3001
#define EGL_BAD_ACCESS 0x3002
#define EGL_BAD_ALLOC 0x3003
#define EGL_BAD_ATTRIBUTE 0x3004
#define EGL_BAD_CONFIG 0x3005
#define EGL_BAD_CONTEXT 0x3006
#define EGL_BAD_CURRENT_SURFACE 0x3007
#define EGL_BAD_DISPLAY 0x3008
#define EGL_BAD_MATCH 0x3009
#define EGL_BAD_NATIVE_PIXMAP 0x300A
#define EGL_BAD_NATIVE_WINDOW 0x300B
#define EGL_BAD_PARAMETER 0x300C
#define EGL_BAD_SURFACE 0x300D
#define EGL_CONTEXT_LOST 0x300E

/* EGL 配置属性 */
#define EGL_BUFFER_SIZE 0x3020
#define EGL_ALPHA_SIZE 0x3021
#define EGL_BLUE_SIZE 0x3022
#define EGL_GREEN_SIZE 0x3023
#define EGL_RED_SIZE 0x3024
#define EGL_DEPTH_SIZE 0x3025
#define EGL_STENCIL_SIZE 0x3026
#define EGL_CONFIG_CAVEAT 0x3027
#define EGL_CONFIG_ID 0x3028
#define EGL_LEVEL 0x3029
#define EGL_MAX_PBUFFER_HEIGHT 0x302A
#define EGL_MAX_PBUFFER_PIXELS 0x302B
#define EGL_MAX_PBUFFER_WIDTH 0x302C
#define EGL_NATIVE_RENDERABLE 0x302D
#define EGL_NATIVE_VISUAL_ID 0x302E
#define EGL_NATIVE_VISUAL_TYPE 0x302F
#define EGL_SAMPLES 0x3031
#define EGL_SAMPLE_BUFFERS 0x3032
#define EGL_SURFACE_TYPE 0x3033
#define EGL_TRANSPARENT_TYPE 0x3034
#define EGL_TRANSPARENT_BLUE_VALUE 0x3035
#define EGL_TRANSPARENT_GREEN_VALUE 0x3036
#define EGL_TRANSPARENT_RED_VALUE 0x3037
#define EGL_COLOR_BUFFER_TYPE 0x303F
#define EGL_ALPHA_MASK_SIZE 0x303E
#define EGL_LUMINANCE_SIZE 0x303D
#define EGL_RENDERABLE_TYPE 0x3040
#define EGL_CONFORMANT 0x3042
#define EGL_MATCH_NATIVE_PIXMAP 0x3041

#define EGL_SLOW_CONFIG 0x3050
#define EGL_NON_CONFORMANT_CONFIG 0x3051
#define EGL_TRANSPARENT_RGB 0x3052
#define EGL_RGB_BUFFER 0x308E
#define EGL_LUMINANCE_BUFFER 0x308F

/* 查询字符串 */
#define EGL_VENDOR 0x3053
#define EGL_VERSION 0x3054
#define EGL_EXTENSIONS 0x3055
#define EGL_CLIENT_APIS 0x308D
#define EGL_HEIGHT 0x3056
#define EGL_WIDTH 0x3057
#define EGL_SWAP_BEHAVIOR 0x3093
#define EGL_BUFFER_PRESERVED 0x3094
#define EGL_BUFFER_DESTROYED 0x3095
#define EGL_RENDER_BUFFER 0x3086
#define EGL_BACK_BUFFER 0x3084
#define EGL_FRONT_BUFFER 0x3085
#define EGL_MULTISAMPLE_RESOLVE 0x3099
#define EGL_MULTISAMPLE_RESOLVE_DEFAULT 0x309A
#define EGL_MULTISAMPLE_RESOLVE_BOX 0x309B
#define EGL_HORIZONTAL_RESOLUTION 0x3090
#define EGL_VERTICAL_RESOLUTION 0x3091
#define EGL_PIXEL_ASPECT_RATIO 0x3092

/* 位掩码 */
#define EGL_PIXMAP_BIT 0x0001
#define EGL_PBUFFER_BIT 0x0002
#define EGL_WINDOW_BIT 0x0004
#define EGL_MULTISAMPLE_RESOLVE_BOX_BIT 0x0200
#define EGL_SWAP_BEHAVIOR_PRESERVED_BIT 0x0400
#define EGL_OPENGL_ES_BIT 0x0001
#define EGL_OPENVG_BIT 0x0002
#define EGL_OPENGL_ES2_BIT 0x0004
#define EGL_OPENGL_BIT 0x0008

/* API / 上下文属性 */
#define EGL_OPENGL_ES_API 0x30A0
#define EGL_OPENGL_API 0x30A2
#define EGL_CONTEXT_MAJOR_VERSION 0x3098
#define EGL_CONTEXT_MINOR_VERSION 0x30FB
#define EGL_CONTEXT_OPENGL_PROFILE_MASK 0x30FD
#define EGL_CONTEXT_OPENGL_RESET_NOTIFICATION_STRATEGY 0x31BD
#define EGL_CONTEXT_OPENGL_DEBUG 0x31B0
#define EGL_CONTEXT_OPENGL_FORWARD_COMPATIBLE 0x31B1
#define EGL_CONTEXT_OPENGL_ROBUST_ACCESS 0x31B2
#define EGL_CONTEXT_OPENGL_CORE_PROFILE_BIT 0x00000001
#define EGL_CONTEXT_OPENGL_COMPATIBILITY_PROFILE_BIT 0x00000002

/* 平台 */
#define EGL_PLATFORM_X11_KHR 0x31D5
#define EGL_PLATFORM_X11_SCREEN_KHR 0x31D6

/* GLX */
#define GLX_USE_GL 1
#define GLX_BUFFER_SIZE 2
#define GLX_LEVEL 3
#define GLX_RGBA 4
#define GLX_DOUBLEBUFFER 5
#define GLX_RED_SIZE 8
#define GLX_GREEN_SIZE 9
#define GLX_BLUE_SIZE 10
#define GLX_ALPHA_SIZE 11
#define GLX_DEPTH_SIZE 12
#define GLX_STENCIL_SIZE 13
#define GLX_CONFIG_CAVEAT 0x20
#define GLX_X_VISUAL_TYPE 0x22
#define GLX_NONE 0x8000
#define GLX_SLOW_CONFIG 0x8001
#define GLX_TRUE_COLOR 0x8002
#define GLX_DIRECT_COLOR 0x8003
#define GLX_PSEUDO_COLOR 0x8004
#define GLX_STATIC_COLOR 0x8005
#define GLX_GRAY_SCALE 0x8006
#define GLX_STATIC_GRAY 0x8007
#define GLX_NON_CONFORMANT_CONFIG 0x800D
#define GLX_DRAWABLE_TYPE 0x8010
#define GLX_RENDER_TYPE 0x8011
#define GLX_X_RENDERABLE 0x8012
#define GLX_FBCONFIG_ID 0x8013
#define GLX_MAX_PBUFFER_WIDTH 0x8016
#define GLX_MAX_PBUFFER_HEIGHT 0x8017
#define GLX_MAX_PBUFFER_PIXELS 0x8018
#define GLX_VISUAL_ID 0x800B
#define GLX_SCREEN 0x800C
#define GLX_PRESERVED_CONTENTS 0x801B
#define GLX_LARGEST_PBUFFER 0x801C
#define GLX_WIDTH 0x801D
#define GLX_HEIGHT 0x801E
#define GLX_WINDOW_BIT 0x00000001
#define GLX_PIXMAP_BIT 0x00000002
#define GLX_PBUFFER_BIT 0x00000004
#define GLX_RGBA_BIT 0x00000001
#define GLX_PBUFFER_WIDTH 0x8041
#define GLX_PBUFFER_HEIGHT 0x8040
#define GLX_DONT_CARE 0xFFFFFFFF
#define GLX_SAMPLE_BUFFERS 0x186A0
#define GLX_SAMPLES 0x186A1
#define GLX_CONTEXT_DEBUG_BIT_ARB 0x00000001
#define GLX_CONTEXT_FORWARD_COMPATIBLE_BIT_ARB 0x00000002
#define GLX_CONTEXT_MAJOR_VERSION_ARB 0x2091
#define GLX_CONTEXT_MINOR_VERSION_ARB 0x2092
#define GLX_CONTEXT_FLAGS_ARB 0x2094
#define GLX_CONTEXT_PROFILE_MASK_ARB 0x9126
#define GLX_CONTEXT_CORE_PROFILE_BIT_ARB 0x00000001
#define GLX_CONTEXT_COMPATIBILITY_PROFILE_BIT_ARB 0x00000002

/* ------------------------------------------------------------------ */
/* 日志                                                                */
/* ------------------------------------------------------------------ */

static FILE *g_log_tmp = NULL;
static FILE *g_log_sd = NULL;
static int g_log_tried = 0;
static int g_verbose = 1;

/* 两个落点都写：/tmp 每次启动被清空，/sdcard 留给事后取日志。 */
static void egl_log(const char *fmt, ...)
{
    va_list ap, ap2;
    if (!g_verbose) return;
    if (!g_log_tried) {
        g_log_tried = 1;
        g_log_tmp = fopen("/tmp/torii_egl.log", "a");
        g_log_sd = fopen("/sdcard/torii_egl.log", "a");
    }
    if (!g_log_tmp && !g_log_sd) return;
    va_start(ap, fmt);
    if (g_log_tmp) {
        va_copy(ap2, ap);
        vfprintf(g_log_tmp, fmt, ap2);
        va_end(ap2);
        fputc('\n', g_log_tmp);
        fflush(g_log_tmp);
    }
    if (g_log_sd) {
        vfprintf(g_log_sd, fmt, ap);
        fputc('\n', g_log_sd);
        fflush(g_log_sd);
    }
    va_end(ap);
}

/* ------------------------------------------------------------------ */
/* 构建标记：每次加载打一行，用来确认设备上跑的是哪一版桥（排查「改了没生效」）。 */
__attribute__((constructor)) static void torii_egl_ctor(void)
{
    egl_log("[torii-egl] bridge v5 loaded (has eglClientWaitSync)");
}

/* libGL（gladio）延迟加载                                             */
/* ------------------------------------------------------------------ */

static void *g_gl_handle = NULL;
static int g_gl_state = 0; /* 0=未试 1=成功 -1=失败 */

typedef GLXFBConfig *(*PFN_glXGetFBConfigs)(Display *, int, int *);
typedef GLXFBConfig *(*PFN_glXChooseFBConfig)(Display *, int, const int *, int *);
typedef int (*PFN_glXGetFBConfigAttrib)(Display *, GLXFBConfig, int, int *);
typedef int (*PFN_glXQueryVersion)(Display *, int *, int *);
typedef XID (*PFN_glXCreateWindow)(Display *, GLXFBConfig, XID, const int *);
typedef void (*PFN_glXDestroyWindow)(Display *, GLXWindow);
typedef GLXPbuffer (*PFN_glXCreatePbuffer)(Display *, GLXFBConfig, const int *);
typedef void (*PFN_glXDestroyPbuffer)(Display *, GLXPbuffer);
typedef void (*PFN_glXQueryDrawable)(Display *, GLXDrawable, int, unsigned int *);
typedef GLXContext (*PFN_glXCreateContextAttribsARB)(Display *, GLXFBConfig, GLXContext, int, const int *);
typedef GLXContext (*PFN_glXCreateNewContext)(Display *, GLXFBConfig, int, GLXContext, int);
typedef void (*PFN_glXDestroyContext)(Display *, GLXContext);
typedef int (*PFN_glXMakeContextCurrent)(Display *, GLXDrawable, GLXDrawable, GLXContext);
typedef void (*PFN_glXSwapBuffers)(Display *, GLXDrawable);
typedef GLXContext (*PFN_glXGetCurrentContext)(void);
typedef GLXDrawable (*PFN_glXGetCurrentDrawable)(void);
typedef __eglMustCastToProperFunctionPointerType (*PFN_glXGetProcAddress)(const unsigned char *);
typedef void (*PFN_glXWaitX)(void);
typedef void (*PFN_glXWaitGL)(void);
typedef void (*PFN_glXSwapIntervalEXT)(Display *, GLXDrawable, int);
typedef int (*PFN_glXSwapIntervalMESA)(unsigned int);

static PFN_glXGetFBConfigs p_glXGetFBConfigs;
static PFN_glXChooseFBConfig p_glXChooseFBConfig;
static PFN_glXGetFBConfigAttrib p_glXGetFBConfigAttrib;
static PFN_glXQueryVersion p_glXQueryVersion;
static PFN_glXCreateWindow p_glXCreateWindow;
static PFN_glXDestroyWindow p_glXDestroyWindow;
static PFN_glXCreatePbuffer p_glXCreatePbuffer;
static PFN_glXDestroyPbuffer p_glXDestroyPbuffer;
static PFN_glXQueryDrawable p_glXQueryDrawable;
static PFN_glXCreateContextAttribsARB p_glXCreateContextAttribsARB;
static PFN_glXCreateNewContext p_glXCreateNewContext;
static PFN_glXDestroyContext p_glXDestroyContext;
static PFN_glXMakeContextCurrent p_glXMakeContextCurrent;
static PFN_glXSwapBuffers p_glXSwapBuffers;
static PFN_glXGetCurrentContext p_glXGetCurrentContext;
static PFN_glXGetCurrentDrawable p_glXGetCurrentDrawable;
static PFN_glXGetProcAddress p_glXGetProcAddress;
static PFN_glXWaitX p_glXWaitX;
static PFN_glXWaitGL p_glXWaitGL;
static PFN_glXSwapIntervalEXT p_glXSwapIntervalEXT;
static PFN_glXSwapIntervalMESA p_glXSwapIntervalMESA;

static void *g_x11_handle = NULL;
static Display *(*p_XOpenDisplay)(const char *) = NULL;

static int gl_load(void)
{
    if (g_gl_state) return g_gl_state > 0;

    g_gl_handle = dlopen("libGL.so.1", RTLD_NOW | RTLD_GLOBAL);
    if (!g_gl_handle) g_gl_handle = dlopen("libGL.so", RTLD_NOW | RTLD_GLOBAL);
    if (!g_gl_handle) {
        egl_log("[torii-egl] dlopen libGL.so.1 failed: %s", dlerror());
        g_gl_state = -1;
        return 0;
    }

#define GETP(var, name) var = (void *)dlsym(g_gl_handle, name)
    GETP(p_glXGetFBConfigs, "glXGetFBConfigs");
    GETP(p_glXChooseFBConfig, "glXChooseFBConfig");
    GETP(p_glXGetFBConfigAttrib, "glXGetFBConfigAttrib");
    GETP(p_glXQueryVersion, "glXQueryVersion");
    GETP(p_glXCreateWindow, "glXCreateWindow");
    GETP(p_glXDestroyWindow, "glXDestroyWindow");
    GETP(p_glXCreatePbuffer, "glXCreatePbuffer");
    GETP(p_glXDestroyPbuffer, "glXDestroyPbuffer");
    GETP(p_glXQueryDrawable, "glXQueryDrawable");
    GETP(p_glXCreateContextAttribsARB, "glXCreateContextAttribsARB");
    GETP(p_glXCreateNewContext, "glXCreateNewContext");
    GETP(p_glXDestroyContext, "glXDestroyContext");
    GETP(p_glXMakeContextCurrent, "glXMakeContextCurrent");
    GETP(p_glXSwapBuffers, "glXSwapBuffers");
    GETP(p_glXGetCurrentContext, "glXGetCurrentContext");
    GETP(p_glXGetCurrentDrawable, "glXGetCurrentDrawable");
    GETP(p_glXGetProcAddress, "glXGetProcAddressARB");
    if (!p_glXGetProcAddress) GETP(p_glXGetProcAddress, "glXGetProcAddress");
    GETP(p_glXWaitX, "glXWaitX");
    GETP(p_glXWaitGL, "glXWaitGL");
    GETP(p_glXSwapIntervalEXT, "glXSwapIntervalEXT");
    GETP(p_glXSwapIntervalMESA, "glXSwapIntervalMESA");
#undef GETP

    if (!p_glXCreateContextAttribsARB && p_glXGetProcAddress)
        p_glXCreateContextAttribsARB = (void *)p_glXGetProcAddress((const unsigned char *)"glXCreateContextAttribsARB");
    if (!p_glXCreateWindow && p_glXGetProcAddress)
        p_glXCreateWindow = (void *)p_glXGetProcAddress((const unsigned char *)"glXCreateWindow");
    if (!p_glXCreatePbuffer && p_glXGetProcAddress)
        p_glXCreatePbuffer = (void *)p_glXGetProcAddress((const unsigned char *)"glXCreatePbuffer");
    if (!p_glXQueryDrawable && p_glXGetProcAddress)
        p_glXQueryDrawable = (void *)p_glXGetProcAddress((const unsigned char *)"glXQueryDrawable");
    if (!p_glXDestroyWindow && p_glXGetProcAddress)
        p_glXDestroyWindow = (void *)p_glXGetProcAddress((const unsigned char *)"glXDestroyWindow");
    if (!p_glXDestroyPbuffer && p_glXGetProcAddress)
        p_glXDestroyPbuffer = (void *)p_glXGetProcAddress((const unsigned char *)"glXDestroyPbuffer");

    if (!p_glXGetFBConfigAttrib || (!p_glXMakeContextCurrent && !p_glXSwapBuffers)) {
        egl_log("[torii-egl] libGL loaded but missing required glX entry points");
        g_gl_state = -1;
        return 0;
    }

    g_gl_state = 1;
    egl_log("[torii-egl] libGL.so.1 loaded");
    return 1;
}

/* ------------------------------------------------------------------ */
/* Display / Config 表                                                 */
/* ------------------------------------------------------------------ */

typedef struct {
    GLXFBConfig fbconfig;
    int id;
    int valid;
} ToriiConfig;

#define MAX_CONFIGS 512
static ToriiConfig g_configs[MAX_CONFIGS];
static int g_config_count = 0;

typedef struct {
    Display *dpy;
    int screen;
    int initialized;
} ToriiDisplay;

static ToriiDisplay g_display;
static int g_current_error = EGL_SUCCESS;

static void set_error(int e) { g_current_error = e; }

static Display *resolve_display(EGLNativeDisplayType native)
{
    if (native && native != EGL_DEFAULT_DISPLAY) return (Display *)native;

    if (!g_x11_handle) {
        g_x11_handle = dlopen("libX11.so.6", RTLD_NOW | RTLD_GLOBAL);
        if (g_x11_handle) p_XOpenDisplay = (Display *(*)(const char *))dlsym(g_x11_handle, "XOpenDisplay");
    }
    if (!p_XOpenDisplay) return NULL;
    return p_XOpenDisplay(NULL);
}

static int ensure_display(Display *dpy)
{
    if (g_display.initialized && g_display.dpy == dpy) return 1;
    if (!dpy) { set_error(EGL_BAD_DISPLAY); return 0; }
    g_display.dpy = dpy;
    g_display.screen = 0;
    g_display.initialized = 1;
    return 1;
}

static int build_configs(Display *dpy)
{
    int n = 0;
    GLXFBConfig *fb = NULL;

    if (g_config_count > 0 && g_display.dpy == dpy) return 1;

    if (p_glXGetFBConfigs) fb = p_glXGetFBConfigs(dpy, g_display.screen, &n);
    if ((!fb || n <= 0) && p_glXChooseFBConfig) {
        int attribs[] = { GLX_X_RENDERABLE, 1, GLX_DRAWABLE_TYPE, GLX_WINDOW_BIT | GLX_PBUFFER_BIT,
                          GLX_RENDER_TYPE, GLX_RGBA_BIT, (int)GLX_DONT_CARE };
        fb = p_glXChooseFBConfig(dpy, g_display.screen, attribs, &n);
    }
    if (!fb || n <= 0) {
        egl_log("[torii-egl] no GLX FBConfigs (n=%d)", n);
        set_error(EGL_NOT_INITIALIZED);
        return 0;
    }

    if (n > MAX_CONFIGS) n = MAX_CONFIGS;
    g_config_count = 0;
    for (int i = 0; i < n; i++) {
        int have_rgba = 0;
        p_glXGetFBConfigAttrib(dpy, fb[i], GLX_RENDER_TYPE, &have_rgba);
        /* gladio 对不认识的属性返回 0；只有明确说「不是 RGBA」时才丢弃 */
        if (have_rgba && !(have_rgba & GLX_RGBA_BIT)) continue;
        g_configs[g_config_count].fbconfig = fb[i];
        g_configs[g_config_count].id = g_config_count + 1;
        p_glXGetFBConfigAttrib(dpy, fb[i], GLX_FBCONFIG_ID, &g_configs[g_config_count].id);
        g_configs[g_config_count].valid = 1;
        g_config_count++;
    }
    egl_log("[torii-egl] %d GLX FBConfigs (%d RGBA)", n, g_config_count);
    return g_config_count > 0;
}

static int config_index(EGLConfig cfg)
{
    if (!cfg) return -1;
    ToriiConfig *c = (ToriiConfig *)cfg;
    if (!c->valid) return -1;
    ptrdiff_t idx = c - g_configs;
    if (idx < 0 || idx >= g_config_count) return -1;
    return (int)idx;
}

static GLXFBConfig config_fb(EGLConfig cfg)
{
    int i = config_index(cfg);
    return i < 0 ? NULL : g_configs[i].fbconfig;
}

/* EGL 属性 -> GLX 属性 */
static int egl_to_glx_attrib(EGLint attr, EGLint *out)
{
    switch (attr) {
    case EGL_BUFFER_SIZE: *out = GLX_BUFFER_SIZE; return 1;
    case EGL_RED_SIZE: *out = GLX_RED_SIZE; return 1;
    case EGL_GREEN_SIZE: *out = GLX_GREEN_SIZE; return 1;
    case EGL_BLUE_SIZE: *out = GLX_BLUE_SIZE; return 1;
    case EGL_ALPHA_SIZE: *out = GLX_ALPHA_SIZE; return 1;
    case EGL_DEPTH_SIZE: *out = GLX_DEPTH_SIZE; return 1;
    case EGL_STENCIL_SIZE: *out = GLX_STENCIL_SIZE; return 1;
    case EGL_LEVEL: *out = GLX_LEVEL; return 1;
    case EGL_MAX_PBUFFER_WIDTH: *out = GLX_MAX_PBUFFER_WIDTH; return 1;
    case EGL_MAX_PBUFFER_HEIGHT: *out = GLX_MAX_PBUFFER_HEIGHT; return 1;
    case EGL_MAX_PBUFFER_PIXELS: *out = GLX_MAX_PBUFFER_PIXELS; return 1;
    case EGL_NATIVE_VISUAL_ID: *out = GLX_VISUAL_ID; return 1;
    case EGL_NATIVE_VISUAL_TYPE: *out = GLX_X_VISUAL_TYPE; return 1;
    case EGL_SAMPLES: *out = GLX_SAMPLES; return 1;
    case EGL_SAMPLE_BUFFERS: *out = GLX_SAMPLE_BUFFERS; return 1;
    case EGL_CONFIG_ID: *out = GLX_FBCONFIG_ID; return 1;
    default: return 0;
    }
}

static EGLint glx_caveat_to_egl(int caveat)
{
    switch (caveat) {
    case GLX_SLOW_CONFIG: return EGL_SLOW_CONFIG;
    case GLX_NON_CONFORMANT_CONFIG: return EGL_NON_CONFORMANT_CONFIG;
    default: return EGL_NONE;
    }
}

/* ------------------------------------------------------------------ */
/* Surface / Context                                                   */
/* ------------------------------------------------------------------ */

#define SURFACE_MAGIC 0x54535246u /* 'TSRF' */
#define CONTEXT_MAGIC 0x54435458u /* 'TCTX' */

typedef struct {
    unsigned int magic;
    int kind; /* 1 = window, 2 = pbuffer, 3 = pixmap */
    Display *dpy;
    GLXFBConfig fbconfig;
    GLXWindow win;
    GLXPbuffer pbuf;
    unsigned int width, height;
} ToriiSurface;

typedef struct {
    unsigned int magic;
    Display *dpy;
    GLXContext ctx;
} ToriiContext;

static EGLContext g_cur_ctx = 0;
static EGLSurface g_cur_draw = 0;
static EGLSurface g_cur_read = 0;

static GLXPbuffer g_dummy_pbuffer = 0;
static Display *g_dummy_dpy = NULL;
static GLXFBConfig g_dummy_fb = NULL;

static GLXPbuffer ensure_dummy_pbuffer(Display *dpy, GLXFBConfig fb)
{
    if (g_dummy_pbuffer && g_dummy_dpy == dpy) return g_dummy_pbuffer;
    if (!p_glXCreatePbuffer || !fb) return 0;
    int attribs[] = { GLX_PBUFFER_WIDTH, 1, GLX_PBUFFER_HEIGHT, 1, GLX_PRESERVED_CONTENTS, 0, EGL_NONE };
    GLXPbuffer pb = p_glXCreatePbuffer(dpy, fb, attribs);
    if (pb) {
        g_dummy_pbuffer = pb;
        g_dummy_dpy = dpy;
        g_dummy_fb = fb;
        egl_log("[torii-egl] dummy pbuffer created");
    }
    return pb;
}

/* ------------------------------------------------------------------ */
/* EGL API                                                             */
/* ------------------------------------------------------------------ */

EGLAPI EGLint eglGetError(void) { return g_current_error; }

EGLAPI EGLDisplay eglGetDisplay(EGLNativeDisplayType native)
{
    Display *dpy = resolve_display(native);
    if (!dpy) {
        set_error(EGL_BAD_DISPLAY);
        egl_log("[torii-egl] eglGetDisplay: no X11 display");
        return EGL_NO_DISPLAY;
    }
    if (!gl_load()) { set_error(EGL_NOT_INITIALIZED); return EGL_NO_DISPLAY; }
    if (!ensure_display(dpy)) return EGL_NO_DISPLAY;
    egl_log("[torii-egl] eglGetDisplay(%p)", (void *)dpy);
    return (EGLDisplay)&g_display;
}

EGLAPI EGLDisplay eglGetPlatformDisplayEXT(EGLenum platform, void *native_display, const EGLint *attribs)
{
    (void)platform;
    (void)attribs;
    return eglGetDisplay((EGLNativeDisplayType)native_display);
}

EGLAPI EGLDisplay eglGetPlatformDisplay(EGLenum platform, void *native_display, const EGLAttrib *attribs)
{
    (void)platform;
    (void)attribs;
    return eglGetDisplay((EGLNativeDisplayType)native_display);
}

EGLAPI EGLBoolean eglInitialize(EGLDisplay dpy, EGLint *major, EGLint *minor)
{
    ToriiDisplay *d = (ToriiDisplay *)dpy;
    int gmaj = 0, gmin = 0;

    if (!d || d != &g_display) { set_error(EGL_BAD_DISPLAY); return EGL_FALSE; }
    if (!gl_load()) { set_error(EGL_NOT_INITIALIZED); return EGL_FALSE; }
    if (!build_configs(d->dpy)) { set_error(EGL_NOT_INITIALIZED); return EGL_FALSE; }

    if (p_glXQueryVersion) p_glXQueryVersion(d->dpy, &gmaj, &gmin);
    egl_log("[torii-egl] eglInitialize ok (GLX %d.%d)", gmaj, gmin);

    if (major) *major = 1;
    if (minor) *minor = 4;
    set_error(EGL_SUCCESS);
    return EGL_TRUE;
}

EGLAPI EGLBoolean eglTerminate(EGLDisplay dpy)
{
    (void)dpy;
    g_config_count = 0;
    g_display.initialized = 0;
    set_error(EGL_SUCCESS);
    return EGL_TRUE;
}

EGLAPI const char *eglQueryString(EGLDisplay dpy, EGLint name)
{
    (void)dpy;
    switch (name) {
    case EGL_VENDOR: return "Torii (gladio GLX bridge)";
    case EGL_VERSION: return "1.4 Torii";
    case EGL_EXTENSIONS:
        return "EGL_KHR_create_context "
               "EGL_KHR_client_get_all_proc_addresses "
               "EGL_KHR_surfaceless_context "
               "EGL_EXT_platform_base "
               "EGL_EXT_platform_x11";
    case EGL_CLIENT_APIS: return "OpenGL";
    default: return NULL;
    }
}

static int attr_ge(int have, EGLint want)
{
    if (want == EGL_DONT_CARE) return 1;
    return have >= want;
}

EGLAPI EGLBoolean eglChooseConfig(EGLDisplay dpy, const EGLint *attribs, EGLConfig *configs,
                                  EGLint config_size, EGLint *num_config)
{
    ToriiDisplay *d = (ToriiDisplay *)dpy;
    if (!d || d != &g_display || !d->initialized) { set_error(EGL_BAD_DISPLAY); return EGL_FALSE; }
    if (!build_configs(d->dpy)) { set_error(EGL_NOT_INITIALIZED); return EGL_FALSE; }

    EGLint want_surface = EGL_WINDOW_BIT;
    EGLint want_renderable = EGL_OPENGL_BIT;
    EGLint want_red = EGL_DONT_CARE, want_green = EGL_DONT_CARE, want_blue = EGL_DONT_CARE;
    EGLint want_alpha = EGL_DONT_CARE, want_depth = EGL_DONT_CARE, want_stencil = EGL_DONT_CARE;
    EGLint want_samples = EGL_DONT_CARE, want_sample_buffers = EGL_DONT_CARE;
    EGLint want_caveat = EGL_DONT_CARE, want_visual = EGL_DONT_CARE, want_config_id = EGL_DONT_CARE;

    if (attribs) {
        for (const EGLint *a = attribs; a[0] != EGL_NONE; a += 2) {
            switch (a[0]) {
            case EGL_SURFACE_TYPE: want_surface = a[1]; break;
            case EGL_RENDERABLE_TYPE: want_renderable = a[1]; break;
            case EGL_RED_SIZE: want_red = a[1]; break;
            case EGL_GREEN_SIZE: want_green = a[1]; break;
            case EGL_BLUE_SIZE: want_blue = a[1]; break;
            case EGL_ALPHA_SIZE: want_alpha = a[1]; break;
            case EGL_DEPTH_SIZE: want_depth = a[1]; break;
            case EGL_STENCIL_SIZE: want_stencil = a[1]; break;
            case EGL_SAMPLES: want_samples = a[1]; break;
            case EGL_SAMPLE_BUFFERS: want_sample_buffers = a[1]; break;
            case EGL_CONFIG_CAVEAT: want_caveat = a[1]; break;
            case EGL_NATIVE_VISUAL_ID: want_visual = a[1]; break;
            case EGL_CONFIG_ID: want_config_id = a[1]; break;
            default: break;
            }
        }
    }

    int found = 0;
    for (int i = 0; i < g_config_count; i++) {
        GLXFBConfig fb = g_configs[i].fbconfig;
        int drawable = 0, render = 0, r = 0, g = 0, b = 0, a = 0;
        int depth = 0, stencil = 0, samples = 0, sample_buffers = 0, caveat = 0;
        int visual = 0, fbid = 0;

        p_glXGetFBConfigAttrib(d->dpy, fb, GLX_DRAWABLE_TYPE, &drawable);
        p_glXGetFBConfigAttrib(d->dpy, fb, GLX_RENDER_TYPE, &render);
        p_glXGetFBConfigAttrib(d->dpy, fb, GLX_RED_SIZE, &r);
        p_glXGetFBConfigAttrib(d->dpy, fb, GLX_GREEN_SIZE, &g);
        p_glXGetFBConfigAttrib(d->dpy, fb, GLX_BLUE_SIZE, &b);
        p_glXGetFBConfigAttrib(d->dpy, fb, GLX_ALPHA_SIZE, &a);
        p_glXGetFBConfigAttrib(d->dpy, fb, GLX_DEPTH_SIZE, &depth);
        p_glXGetFBConfigAttrib(d->dpy, fb, GLX_STENCIL_SIZE, &stencil);
        p_glXGetFBConfigAttrib(d->dpy, fb, GLX_SAMPLE_BUFFERS, &sample_buffers);
        p_glXGetFBConfigAttrib(d->dpy, fb, GLX_SAMPLES, &samples);
        p_glXGetFBConfigAttrib(d->dpy, fb, GLX_CONFIG_CAVEAT, &caveat);
        p_glXGetFBConfigAttrib(d->dpy, fb, GLX_VISUAL_ID, &visual);
        p_glXGetFBConfigAttrib(d->dpy, fb, GLX_FBCONFIG_ID, &fbid);

        if (render && !(render & GLX_RGBA_BIT)) continue;
        if (!(want_renderable & EGL_OPENGL_BIT) && !(want_renderable & EGL_OPENGL_ES2_BIT)) continue;

        int have_surface = 0;
        if (drawable & GLX_WINDOW_BIT) have_surface |= EGL_WINDOW_BIT;
        if (drawable & GLX_PBUFFER_BIT) have_surface |= EGL_PBUFFER_BIT;
        if (drawable & GLX_PIXMAP_BIT) have_surface |= EGL_PIXMAP_BIT;
        /* drawable 属性未知（=0）时按「窗口+pbuffer 都支持」处理，否则 gladio 上会一个配置都不剩 */
        if (!have_surface) have_surface = EGL_WINDOW_BIT | EGL_PBUFFER_BIT;
        if ((have_surface & want_surface) != want_surface) continue;

        if (!attr_ge(r, want_red)) continue;
        if (!attr_ge(g, want_green)) continue;
        if (!attr_ge(b, want_blue)) continue;
        if (!attr_ge(a, want_alpha)) continue;
        if (!attr_ge(depth, want_depth)) continue;
        if (!attr_ge(stencil, want_stencil)) continue;
        if (!attr_ge(samples, want_samples)) continue;
        if (!attr_ge(sample_buffers, want_sample_buffers)) continue;
        if (want_caveat != EGL_DONT_CARE && glx_caveat_to_egl(caveat) != want_caveat) continue;
        if (want_visual != EGL_DONT_CARE && visual != want_visual) continue;
        if (want_config_id != EGL_DONT_CARE && fbid != want_config_id) continue;

        if (configs && found < config_size) configs[found] = (EGLConfig)&g_configs[i];
        found++;
    }

    /* Wine 允许拿到 0 个配置后自己重试，这里如实回报 */
    if (num_config) *num_config = found;
    set_error(found > 0 ? EGL_SUCCESS : EGL_NOT_INITIALIZED);
    egl_log("[torii-egl] eglChooseConfig -> %d", found);
    return found > 0 ? EGL_TRUE : EGL_FALSE;
}

EGLAPI EGLBoolean eglGetConfigs(EGLDisplay dpy, EGLConfig *configs, EGLint config_size, EGLint *num_config)
{
    ToriiDisplay *d = (ToriiDisplay *)dpy;
    if (!d || d != &g_display) { set_error(EGL_BAD_DISPLAY); return EGL_FALSE; }
    if (!build_configs(d->dpy)) return EGL_FALSE;

    int n = g_config_count;
    if (configs) {
        int copy = n < config_size ? n : config_size;
        for (int i = 0; i < copy; i++) configs[i] = (EGLConfig)&g_configs[i];
    }
    if (num_config) *num_config = n;
    set_error(EGL_SUCCESS);
    return EGL_TRUE;
}

EGLAPI EGLBoolean eglGetConfigAttrib(EGLDisplay dpy, EGLConfig config, EGLint attribute, EGLint *value)
{
    ToriiDisplay *d = (ToriiDisplay *)dpy;
    GLXFBConfig fb = config_fb(config);
    int tmp = 0;

    if (!d || d != &g_display) { set_error(EGL_BAD_DISPLAY); return EGL_FALSE; }
    if (!fb) { set_error(EGL_BAD_CONFIG); return EGL_FALSE; }
    if (!value) { set_error(EGL_BAD_PARAMETER); return EGL_FALSE; }

    switch (attribute) {
    case EGL_SURFACE_TYPE: {
        int drawable = 0, bits = 0;
        p_glXGetFBConfigAttrib(d->dpy, fb, GLX_DRAWABLE_TYPE, &drawable);
        if (drawable & GLX_WINDOW_BIT) bits |= EGL_WINDOW_BIT;
        if (drawable & GLX_PBUFFER_BIT) bits |= EGL_PBUFFER_BIT;
        if (drawable & GLX_PIXMAP_BIT) bits |= EGL_PIXMAP_BIT;
        if (!bits) bits = EGL_WINDOW_BIT | EGL_PBUFFER_BIT;
        *value = bits;
        return EGL_TRUE;
    }
    case EGL_RENDERABLE_TYPE:
        *value = EGL_OPENGL_BIT;
        return EGL_TRUE;
    case EGL_CONFORMANT:
        *value = EGL_OPENGL_BIT;
        return EGL_TRUE;
    case EGL_COLOR_BUFFER_TYPE:
        *value = EGL_RGB_BUFFER;
        return EGL_TRUE;
    case EGL_LUMINANCE_SIZE:
    case EGL_ALPHA_MASK_SIZE:
        *value = 0;
        return EGL_TRUE;
    case EGL_TRANSPARENT_TYPE:
        *value = EGL_NONE;
        return EGL_TRUE;
    case EGL_TRANSPARENT_RED_VALUE:
    case EGL_TRANSPARENT_GREEN_VALUE:
    case EGL_TRANSPARENT_BLUE_VALUE:
        *value = 0;
        return EGL_TRUE;
    case EGL_NATIVE_RENDERABLE:
        *value = EGL_TRUE;
        return EGL_TRUE;
    case EGL_CONFIG_CAVEAT:
        p_glXGetFBConfigAttrib(d->dpy, fb, GLX_CONFIG_CAVEAT, &tmp);
        *value = glx_caveat_to_egl(tmp);
        return EGL_TRUE;
    default: break;
    }

    EGLint glx_attrib = 0;
    if (!egl_to_glx_attrib(attribute, &glx_attrib)) {
        set_error(EGL_BAD_ATTRIBUTE);
        return EGL_FALSE;
    }
    tmp = 0;
    if (p_glXGetFBConfigAttrib(d->dpy, fb, glx_attrib, &tmp) != 0) {
        /* gladio 对不认识的属性会返回非 0，按 0 处理即可 */
        tmp = 0;
    }
    if (attribute == EGL_MAX_PBUFFER_WIDTH && tmp <= 0) tmp = 4096;
    if (attribute == EGL_MAX_PBUFFER_HEIGHT && tmp <= 0) tmp = 4096;
    if (attribute == EGL_MAX_PBUFFER_PIXELS && tmp <= 0) tmp = 4096 * 4096;
    *value = tmp;
    set_error(EGL_SUCCESS);
    return EGL_TRUE;
}

EGLAPI EGLBoolean eglBindAPI(EGLenum api)
{
    if (api != EGL_OPENGL_API && api != EGL_OPENGL_ES_API) { set_error(EGL_BAD_PARAMETER); return EGL_FALSE; }
    set_error(EGL_SUCCESS);
    return EGL_TRUE;
}

EGLAPI EGLenum eglQueryAPI(void)
{
    set_error(EGL_SUCCESS);
    return EGL_OPENGL_API;
}

EGLAPI EGLBoolean eglReleaseThread(void)
{
    set_error(EGL_SUCCESS);
    return EGL_TRUE;
}

EGLAPI EGLBoolean eglWaitClient(void)
{
    if (p_glXWaitGL) p_glXWaitGL();
    set_error(EGL_SUCCESS);
    return EGL_TRUE;
}

EGLAPI EGLBoolean eglWaitGL(void)
{
    if (p_glXWaitGL) p_glXWaitGL();
    set_error(EGL_SUCCESS);
    return EGL_TRUE;
}

EGLAPI EGLBoolean eglWaitNative(EGLint engine)
{
    (void)engine;
    if (p_glXWaitX) p_glXWaitX();
    set_error(EGL_SUCCESS);
    return EGL_TRUE;
}

EGLAPI EGLContext eglCreateContext(EGLDisplay dpy, EGLConfig config, EGLContext share_context,
                                   const EGLint *attribs)
{
    ToriiDisplay *d = (ToriiDisplay *)dpy;
    GLXFBConfig fb = config_fb(config);
    GLXContext share = share_context ? ((ToriiContext *)share_context)->ctx : NULL;
    GLXContext ctx = NULL;

    if (!d || d != &g_display) { set_error(EGL_BAD_DISPLAY); return EGL_NO_CONTEXT; }
    if (!gl_load()) { set_error(EGL_NOT_INITIALIZED); return EGL_NO_CONTEXT; }
    if (!fb) {
        /* Wine 可能传 EGL_NO_CONFIG_KHR；挑第一个可用配置兜底 */
        if (g_config_count > 0) fb = g_configs[0].fbconfig;
        else { set_error(EGL_BAD_CONFIG); return EGL_NO_CONTEXT; }
    }

    int glx_attribs[24];
    int n = 0;
    int major = 1, minor = 0;
    int profile = 0, flags = 0;

    if (attribs) {
        for (const EGLint *a = attribs; a[0] != EGL_NONE; a += 2) {
            switch (a[0]) {
            case EGL_CONTEXT_MAJOR_VERSION: major = a[1]; break;
            case EGL_CONTEXT_MINOR_VERSION: minor = a[1]; break;
            case EGL_CONTEXT_OPENGL_PROFILE_MASK: profile = a[1]; break;
            case EGL_CONTEXT_OPENGL_DEBUG: if (a[1]) flags |= GLX_CONTEXT_DEBUG_BIT_ARB; break;
            case EGL_CONTEXT_OPENGL_FORWARD_COMPATIBLE: if (a[1]) flags |= GLX_CONTEXT_FORWARD_COMPATIBLE_BIT_ARB; break;
            default: break;
            }
        }
    }

    if (p_glXCreateContextAttribsARB) {
        glx_attribs[n++] = GLX_CONTEXT_MAJOR_VERSION_ARB;
        glx_attribs[n++] = major;
        glx_attribs[n++] = GLX_CONTEXT_MINOR_VERSION_ARB;
        glx_attribs[n++] = minor;
        if (profile & EGL_CONTEXT_OPENGL_CORE_PROFILE_BIT) {
            glx_attribs[n++] = GLX_CONTEXT_PROFILE_MASK_ARB;
            glx_attribs[n++] = GLX_CONTEXT_CORE_PROFILE_BIT_ARB;
        } else if (profile & EGL_CONTEXT_OPENGL_COMPATIBILITY_PROFILE_BIT) {
            glx_attribs[n++] = GLX_CONTEXT_PROFILE_MASK_ARB;
            glx_attribs[n++] = GLX_CONTEXT_COMPATIBILITY_PROFILE_BIT_ARB;
        }
        if (flags) {
            glx_attribs[n++] = GLX_CONTEXT_FLAGS_ARB;
            glx_attribs[n++] = flags;
        }
        glx_attribs[n++] = EGL_NONE;
        ctx = p_glXCreateContextAttribsARB(d->dpy, fb, share, 1, glx_attribs);
    }
    if (!ctx && p_glXCreateNewContext) ctx = p_glXCreateNewContext(d->dpy, fb, GLX_RGBA_BIT, share, 1);
    if (!ctx) {
        set_error(EGL_BAD_ALLOC);
        egl_log("[torii-egl] eglCreateContext failed (major=%d minor=%d)", major, minor);
        return EGL_NO_CONTEXT;
    }

    ToriiContext *c = (ToriiContext *)calloc(1, sizeof(ToriiContext));
    if (!c) { set_error(EGL_BAD_ALLOC); return EGL_NO_CONTEXT; }
    c->magic = CONTEXT_MAGIC;
    c->dpy = d->dpy;
    c->ctx = ctx;
    egl_log("[torii-egl] context created %p (gl %d.%d)", (void *)ctx, major, minor);
    set_error(EGL_SUCCESS);
    return (EGLContext)c;
}

EGLAPI EGLBoolean eglDestroyContext(EGLDisplay dpy, EGLContext ctx)
{
    ToriiContext *c = (ToriiContext *)ctx;
    if (!c || c->magic != CONTEXT_MAGIC) { set_error(EGL_BAD_CONTEXT); return EGL_FALSE; }
    if (p_glXDestroyContext) p_glXDestroyContext(c->dpy ? c->dpy : g_display.dpy, c->ctx);
    c->magic = 0;
    free(c);
    set_error(EGL_SUCCESS);
    return EGL_TRUE;
}

EGLAPI EGLSurface eglCreateWindowSurface(EGLDisplay dpy, EGLConfig config,
                                         EGLNativeWindowType win, const EGLint *attribs)
{
    ToriiDisplay *d = (ToriiDisplay *)dpy;
    GLXFBConfig fb = config_fb(config);
    (void)attribs;

    if (!d || d != &g_display) { set_error(EGL_BAD_DISPLAY); return EGL_NO_SURFACE; }
    if (!fb) {
        if (g_config_count > 0) fb = g_configs[0].fbconfig;
        else { set_error(EGL_BAD_CONFIG); return EGL_NO_SURFACE; }
    }
    if (!win) { set_error(EGL_BAD_NATIVE_WINDOW); return EGL_NO_SURFACE; }
    if (!p_glXCreateWindow) { set_error(EGL_BAD_ALLOC); return EGL_NO_SURFACE; }

    GLXWindow gwin = p_glXCreateWindow(d->dpy, fb, (XID)win, NULL);
    if (!gwin) {
        set_error(EGL_BAD_NATIVE_WINDOW);
        egl_log("[torii-egl] glXCreateWindow(0x%lx) failed", (unsigned long)win);
        return EGL_NO_SURFACE;
    }

    ToriiSurface *s = (ToriiSurface *)calloc(1, sizeof(ToriiSurface));
    if (!s) { set_error(EGL_BAD_ALLOC); return EGL_NO_SURFACE; }
    s->magic = SURFACE_MAGIC;
    s->kind = 1;
    s->dpy = d->dpy;
    s->fbconfig = fb;
    s->win = gwin;
    s->width = s->height = 0;
    egl_log("[torii-egl] window surface 0x%lx -> glxwin 0x%lx", (unsigned long)win, (unsigned long)gwin);
    set_error(EGL_SUCCESS);
    return (EGLSurface)s;
}

EGLAPI EGLSurface eglCreatePbufferSurface(EGLDisplay dpy, EGLConfig config, const EGLint *attribs)
{
    ToriiDisplay *d = (ToriiDisplay *)dpy;
    GLXFBConfig fb = config_fb(config);
    int width = 16, height = 16;

    if (!d || d != &g_display) { set_error(EGL_BAD_DISPLAY); return EGL_NO_SURFACE; }
    if (!fb) {
        if (g_config_count > 0) fb = g_configs[0].fbconfig;
        else { set_error(EGL_BAD_CONFIG); return EGL_NO_SURFACE; }
    }
    if (!p_glXCreatePbuffer) { set_error(EGL_BAD_ALLOC); return EGL_NO_SURFACE; }

    if (attribs) {
        for (const EGLint *a = attribs; a[0] != EGL_NONE; a += 2) {
            if (a[0] == EGL_WIDTH) width = a[1];
            else if (a[0] == EGL_HEIGHT) height = a[1];
        }
    }
    if (width <= 0) width = 16;
    if (height <= 0) height = 16;

    int glx_attribs[] = { GLX_PBUFFER_WIDTH, width, GLX_PBUFFER_HEIGHT, height, EGL_NONE };
    GLXPbuffer pb = p_glXCreatePbuffer(d->dpy, fb, glx_attribs);
    if (!pb) { set_error(EGL_BAD_ALLOC); return EGL_NO_SURFACE; }

    ToriiSurface *s = (ToriiSurface *)calloc(1, sizeof(ToriiSurface));
    if (!s) { set_error(EGL_BAD_ALLOC); return EGL_NO_SURFACE; }
    s->magic = SURFACE_MAGIC;
    s->kind = 2;
    s->dpy = d->dpy;
    s->fbconfig = fb;
    s->pbuf = pb;
    s->width = width;
    s->height = height;
    egl_log("[torii-egl] pbuffer surface %dx%d", width, height);
    set_error(EGL_SUCCESS);
    return (EGLSurface)s;
}

EGLAPI EGLSurface eglCreatePixmapSurface(EGLDisplay dpy, EGLConfig config,
                                         EGLNativePixmapType pixmap, const EGLint *attribs)
{
    (void)dpy; (void)config; (void)pixmap; (void)attribs;
    set_error(EGL_BAD_NATIVE_PIXMAP);
    return EGL_NO_SURFACE;
}

EGLAPI EGLBoolean eglDestroySurface(EGLDisplay dpy, EGLSurface surface)
{
    ToriiSurface *s = (ToriiSurface *)surface;
    (void)dpy;
    if (!s || s->magic != SURFACE_MAGIC) { set_error(EGL_BAD_SURFACE); return EGL_FALSE; }
    if (s->kind == 1 && p_glXDestroyWindow) p_glXDestroyWindow(s->dpy, s->win);
    else if (s->kind == 2 && p_glXDestroyPbuffer) p_glXDestroyPbuffer(s->dpy, s->pbuf);
    s->magic = 0;
    free(s);
    set_error(EGL_SUCCESS);
    return EGL_TRUE;
}

EGLAPI EGLBoolean eglQuerySurface(EGLDisplay dpy, EGLSurface surface, EGLint attribute, EGLint *value)
{
    ToriiSurface *s = (ToriiSurface *)surface;
    (void)dpy;
    if (!s || s->magic != SURFACE_MAGIC) { set_error(EGL_BAD_SURFACE); return EGL_FALSE; }
    if (!value) { set_error(EGL_BAD_PARAMETER); return EGL_FALSE; }

    switch (attribute) {
    case EGL_WIDTH:
    case EGL_HEIGHT: {
        unsigned int v = 0;
        GLXDrawable drawable = s->kind == 1 ? (GLXDrawable)s->win : (GLXDrawable)s->pbuf;
        if (p_glXQueryDrawable) p_glXQueryDrawable(s->dpy, drawable, attribute == EGL_WIDTH ? GLX_WIDTH : GLX_HEIGHT, &v);
        if (v == 0) v = attribute == EGL_WIDTH ? s->width : s->height;
        *value = (EGLint)v;
        set_error(EGL_SUCCESS);
        return EGL_TRUE;
    }
    case EGL_CONFIG_ID: {
        int id = 0;
        if (p_glXGetFBConfigAttrib && s->fbconfig) p_glXGetFBConfigAttrib(s->dpy, s->fbconfig, GLX_FBCONFIG_ID, &id);
        *value = id;
        set_error(EGL_SUCCESS);
        return EGL_TRUE;
    }
    case EGL_SWAP_BEHAVIOR:
        *value = EGL_BUFFER_DESTROYED;
        set_error(EGL_SUCCESS);
        return EGL_TRUE;
    case EGL_RENDER_BUFFER:
        *value = EGL_BACK_BUFFER;
        set_error(EGL_SUCCESS);
        return EGL_TRUE;
    case EGL_SURFACE_TYPE:
        *value = s->kind == 1 ? EGL_WINDOW_BIT : EGL_PBUFFER_BIT;
        set_error(EGL_SUCCESS);
        return EGL_TRUE;
    case EGL_MULTISAMPLE_RESOLVE:
        *value = EGL_MULTISAMPLE_RESOLVE_DEFAULT;
        set_error(EGL_SUCCESS);
        return EGL_TRUE;
    case EGL_HORIZONTAL_RESOLUTION:
    case EGL_VERTICAL_RESOLUTION:
    case EGL_PIXEL_ASPECT_RATIO:
        *value = 1;
        set_error(EGL_SUCCESS);
        return EGL_TRUE;
    default:
        *value = 0;
        set_error(EGL_SUCCESS);
        return EGL_TRUE;
    }
}

EGLAPI EGLBoolean eglSurfaceAttrib(EGLDisplay dpy, EGLSurface surface, EGLint attribute, EGLint value)
{
    ToriiSurface *s = (ToriiSurface *)surface;
    (void)dpy;
    if (!s || s->magic != SURFACE_MAGIC) { set_error(EGL_BAD_SURFACE); return EGL_FALSE; }
    if (attribute == EGL_SWAP_BEHAVIOR) { set_error(EGL_SUCCESS); return EGL_TRUE; }
    set_error(EGL_SUCCESS);
    return EGL_TRUE;
}

EGLAPI EGLBoolean eglBindTexImage(EGLDisplay dpy, EGLSurface surface, EGLint buffer)
{
    (void)dpy; (void)surface; (void)buffer;
    set_error(EGL_BAD_SURFACE);
    return EGL_FALSE;
}

EGLAPI EGLBoolean eglReleaseTexImage(EGLDisplay dpy, EGLSurface surface, EGLint buffer)
{
    (void)dpy; (void)surface; (void)buffer;
    set_error(EGL_BAD_SURFACE);
    return EGL_FALSE;
}

EGLAPI EGLBoolean eglSwapInterval(EGLDisplay dpy, EGLint interval)
{
    ToriiDisplay *d = (ToriiDisplay *)dpy;
    if (!d || d != &g_display) { set_error(EGL_BAD_DISPLAY); return EGL_FALSE; }
    if (p_glXSwapIntervalEXT) {
        GLXDrawable cur = p_glXGetCurrentDrawable ? p_glXGetCurrentDrawable() : 0;
        if (cur) p_glXSwapIntervalEXT(d->dpy, cur, interval);
    }
    else if (p_glXSwapIntervalMESA) p_glXSwapIntervalMESA((unsigned int)(interval < 0 ? 0 : interval));
    set_error(EGL_SUCCESS);
    return EGL_TRUE;
}

EGLAPI EGLBoolean eglSwapBuffers(EGLDisplay dpy, EGLSurface surface)
{
    ToriiSurface *s = (ToriiSurface *)surface;
    (void)dpy;
    if (!s || s->magic != SURFACE_MAGIC) { set_error(EGL_BAD_SURFACE); return EGL_FALSE; }
    if (!p_glXSwapBuffers) { set_error(EGL_BAD_SURFACE); return EGL_FALSE; }
    p_glXSwapBuffers(s->dpy, s->kind == 1 ? (GLXDrawable)s->win : (GLXDrawable)s->pbuf);
    set_error(EGL_SUCCESS);
    return EGL_TRUE;
}

EGLAPI EGLBoolean eglSwapBuffersWithDamageKHR(EGLDisplay dpy, EGLSurface surface,
                                             EGLint *rects, EGLint n_rects)
{
    (void)rects; (void)n_rects;
    return eglSwapBuffers(dpy, surface);
}

EGLAPI EGLBoolean eglCopyBuffers(EGLDisplay dpy, EGLSurface surface, EGLNativePixmapType target)
{
    (void)dpy; (void)surface; (void)target;
    set_error(EGL_BAD_NATIVE_PIXMAP);
    return EGL_FALSE;
}

EGLAPI EGLBoolean eglMakeCurrent(EGLDisplay dpy, EGLSurface draw, EGLSurface read, EGLContext ctx)
{
    ToriiDisplay *d = (ToriiDisplay *)dpy;
    ToriiSurface *sd = (ToriiSurface *)draw;
    ToriiSurface *sr = (ToriiSurface *)read;
    ToriiContext *c = (ToriiContext *)ctx;
    GLXDrawable gdraw = 0, gread = 0;
    GLXContext gctx = NULL;

    if (!d || d != &g_display) { set_error(EGL_BAD_DISPLAY); return EGL_FALSE; }
    if (!p_glXMakeContextCurrent) { set_error(EGL_BAD_ALLOC); return EGL_FALSE; }

    if (ctx != EGL_NO_CONTEXT) {
        if (!c || c->magic != CONTEXT_MAGIC) { set_error(EGL_BAD_CONTEXT); return EGL_FALSE; }
        gctx = c->ctx;
    }

    if (sd && sd->magic == SURFACE_MAGIC) gdraw = sd->kind == 1 ? (GLXDrawable)sd->win : (GLXDrawable)sd->pbuf;
    if (sr && sr->magic == SURFACE_MAGIC) gread = sr->kind == 1 ? (GLXDrawable)sr->win : (GLXDrawable)sr->pbuf;
    if (!gread) gread = gdraw;

    /* 无 surface 的 make current（Wine 给 offscreen 用）：先试 surfaceless，失败再挂 1x1 pbuffer */
    if (gctx && !gdraw) {
        if (p_glXMakeContextCurrent(d->dpy, 0, 0, gctx)) {
            set_error(EGL_SUCCESS);
            return EGL_TRUE;
        }
        GLXFBConfig fb = g_config_count > 0 ? g_configs[0].fbconfig : NULL;
        GLXPbuffer pb = ensure_dummy_pbuffer(d->dpy, fb);
        if (pb && p_glXMakeContextCurrent(d->dpy, (GLXDrawable)pb, (GLXDrawable)pb, gctx)) {
            set_error(EGL_SUCCESS);
            return EGL_TRUE;
        }
        set_error(EGL_BAD_MATCH);
        egl_log("[torii-egl] surfaceless make current failed");
        return EGL_FALSE;
    }

    g_cur_ctx = ctx;
    g_cur_draw = draw;
    g_cur_read = read ? read : draw;

    if (!p_glXMakeContextCurrent(d->dpy, gdraw, gread, gctx)) {
        set_error(EGL_BAD_MATCH);
        egl_log("[torii-egl] glXMakeContextCurrent(0x%lx,0x%lx,%p) failed",
                (unsigned long)gdraw, (unsigned long)gread, (void *)gctx);
        return EGL_FALSE;
    }
    set_error(EGL_SUCCESS);
    return EGL_TRUE;
}

EGLAPI EGLContext eglGetCurrentContext(void) { return g_cur_ctx; }

EGLAPI EGLSurface eglGetCurrentSurface(EGLint readdraw)
{
    return readdraw == 0x3058 /* EGL_READ */ ? g_cur_read : g_cur_draw;
}

EGLAPI EGLDisplay eglGetCurrentDisplay(void) { return (EGLDisplay)&g_display; }

EGLAPI EGLBoolean eglQueryContext(EGLDisplay dpy, EGLContext ctx, EGLint attribute, EGLint *value)
{
    (void)dpy; (void)ctx; (void)attribute;
    if (value) *value = 0;
    set_error(EGL_SUCCESS);
    return EGL_TRUE;
}

static __eglMustCastToProperFunctionPointerType torii_egl_lookup(const char *name);

EGLAPI __eglMustCastToProperFunctionPointerType eglGetProcAddress(const char *procname)
{
    __eglMustCastToProperFunctionPointerType own;
    if (!procname) return NULL;

    /* 先看本库自己的 EGL 入口（表在文件末尾，覆盖全部导出函数） */
    own = torii_egl_lookup(procname);
    if (own) return own;

    /* 再让 gladio 的 libGL 解析 GL/GLX 符号 */
    if (!gl_load()) return NULL;
    if (p_glXGetProcAddress) {
        void *p = (void *)p_glXGetProcAddress((const unsigned char *)procname);
        if (p) return (__eglMustCastToProperFunctionPointerType)p;
    }
    return (__eglMustCastToProperFunctionPointerType)dlsym(g_gl_handle, procname);
}

/* ------------------------------------------------------------------ */
/* EGL 1.5 / 厂商扩展                                                  */
/*                                                                    */
/* wine 的 egl_init 是「一个符号 dlsym 失败就整条 GL 链报废」，        */
/* 刚才就死在 eglClientWaitSync 上。这里把 box64 wrapper 表里所有       */
/* egl* 名字补齐：能做的给真实现，做不到的给安全空实现。                */
/* ------------------------------------------------------------------ */

#define EGL_SYNC_PRIOR_COMMANDS_COMPLETE 0x30F0
#define EGL_SYNC_STATUS 0x30F1
#define EGL_SIGNALED 0x30F2
#define EGL_UNSIGNALED 0x30F3
#define EGL_TIMEOUT_EXPIRED 0x30F5
#define EGL_WAIT_FAILED 0x30F6
#define EGL_CONDITION_SATISFIED 0x30F7
#define EGL_SYNC_FENCE 0x30F9
#define EGL_SYNC_FLUSH_COMMANDS_BIT 0x0001

#define SYNC_MAGIC 0x5453594Eu /* 'TSYN' */

typedef struct {
    unsigned int magic;
    EGLenum type;
    int signaled;
} ToriiSync;

static void gl_finish(void)
{
    static void (*p_glFinish)(void) = NULL;
    static int tried = 0;
    if (!tried) {
        tried = 1;
        if (p_glXGetProcAddress)
            p_glFinish = (void (*)(void))p_glXGetProcAddress((const unsigned char *)"glFinish");
    }
    if (p_glFinish) p_glFinish();
}

/* ---- fence / sync：用 glFinish 当作「命令已完成」的等价语义 ---- */

EGLAPI EGLSync eglCreateSync(EGLDisplay dpy, EGLenum type, const EGLAttrib *attribs)
{
    (void)dpy; (void)attribs;
    if (type != EGL_SYNC_FENCE && type != EGL_SYNC_PRIOR_COMMANDS_COMPLETE) {
        set_error(EGL_BAD_PARAMETER);
        return EGL_NO_SYNC;
    }
    ToriiSync *s = (ToriiSync *)calloc(1, sizeof(ToriiSync));
    if (!s) { set_error(EGL_BAD_ALLOC); return EGL_NO_SYNC; }
    s->magic = SYNC_MAGIC;
    s->type = type;
    s->signaled = 1;
    set_error(EGL_SUCCESS);
    return (EGLSync)s;
}

EGLAPI EGLSync eglCreateSyncKHR(EGLDisplay dpy, EGLenum type, const EGLint *attribs)
{
    return eglCreateSync(dpy, type, (const EGLAttrib *)attribs);
}

EGLAPI EGLint eglClientWaitSync(EGLDisplay dpy, EGLSync sync, EGLint flags, uint64_t timeout)
{
    ToriiSync *s = (ToriiSync *)sync;
    (void)dpy; (void)timeout;
    if (!s || s->magic != SYNC_MAGIC) { set_error(EGL_BAD_PARAMETER); return EGL_WAIT_FAILED; }
    /* 没有真正的 fence 对象：直接把 GL 命令清完，语义上等价于「信号已到」 */
    if (flags & EGL_SYNC_FLUSH_COMMANDS_BIT) gl_finish();
    s->signaled = 1;
    set_error(EGL_SUCCESS);
    return EGL_CONDITION_SATISFIED;
}

EGLAPI EGLint eglClientWaitSyncKHR(EGLDisplay dpy, EGLSync sync, EGLint flags, uint64_t timeout)
{
    return eglClientWaitSync(dpy, sync, flags, timeout);
}

EGLAPI EGLBoolean eglGetSyncAttrib(EGLDisplay dpy, EGLSync sync, EGLint attribute, EGLAttrib *value)
{
    ToriiSync *s = (ToriiSync *)sync;
    (void)dpy;
    if (!s || s->magic != SYNC_MAGIC) { set_error(EGL_BAD_PARAMETER); return EGL_FALSE; }
    if (!value) { set_error(EGL_BAD_PARAMETER); return EGL_FALSE; }
    if (attribute == EGL_SYNC_STATUS) *value = s->signaled ? EGL_SIGNALED : EGL_UNSIGNALED;
    else *value = 0;
    set_error(EGL_SUCCESS);
    return EGL_TRUE;
}

EGLAPI EGLBoolean eglGetSyncAttribKHR(EGLDisplay dpy, EGLSync sync, EGLint attribute, EGLint *value)
{
    EGLAttrib v = 0;
    if (!eglGetSyncAttrib(dpy, sync, attribute, &v)) return EGL_FALSE;
    if (value) *value = (EGLint)v;
    return EGL_TRUE;
}

EGLAPI EGLBoolean eglWaitSync(EGLDisplay dpy, EGLSync sync, EGLint flags)
{
    ToriiSync *s = (ToriiSync *)sync;
    (void)dpy; (void)flags;
    if (!s || s->magic != SYNC_MAGIC) { set_error(EGL_BAD_PARAMETER); return EGL_FALSE; }
    gl_finish();
    set_error(EGL_SUCCESS);
    return EGL_TRUE;
}

EGLAPI EGLBoolean eglWaitSyncKHR(EGLDisplay dpy, EGLSync sync, EGLint flags)
{
    return eglWaitSync(dpy, sync, flags);
}

EGLAPI EGLBoolean eglDestroySync(EGLDisplay dpy, EGLSync sync)
{
    ToriiSync *s = (ToriiSync *)sync;
    (void)dpy;
    if (!s || s->magic != SYNC_MAGIC) { set_error(EGL_BAD_PARAMETER); return EGL_FALSE; }
    s->magic = 0;
    free(s);
    set_error(EGL_SUCCESS);
    return EGL_TRUE;
}

EGLAPI EGLBoolean eglDestroySyncKHR(EGLDisplay dpy, EGLSync sync)
{
    return eglDestroySync(dpy, sync);
}

/* ---- 平台 surface（EGL 1.5 / EXT） ---- */

EGLAPI EGLSurface eglCreatePlatformWindowSurface(EGLDisplay dpy, EGLConfig config,
                                                 void *native_window, const EGLAttrib *attribs)
{
    (void)attribs;
    return eglCreateWindowSurface(dpy, config, (EGLNativeWindowType)native_window, NULL);
}

EGLAPI EGLSurface eglCreatePlatformWindowSurfaceEXT(EGLDisplay dpy, EGLConfig config,
                                                    void *native_window, const EGLint *attribs)
{
    (void)attribs;
    return eglCreateWindowSurface(dpy, config, (EGLNativeWindowType)native_window, NULL);
}

EGLAPI EGLSurface eglCreatePlatformPixmapSurface(EGLDisplay dpy, EGLConfig config,
                                                 void *native_pixmap, const EGLAttrib *attribs)
{
    (void)dpy; (void)config; (void)native_pixmap; (void)attribs;
    set_error(EGL_BAD_NATIVE_PIXMAP);
    return EGL_NO_SURFACE;
}

EGLAPI EGLSurface eglCreatePlatformPixmapSurfaceEXT(EGLDisplay dpy, EGLConfig config,
                                                    void *native_pixmap, const EGLint *attribs)
{
    return eglCreatePlatformPixmapSurface(dpy, config, native_pixmap, (const EGLAttrib *)attribs);
}

EGLAPI EGLSurface eglCreatePbufferFromClientBuffer(EGLDisplay dpy, EGLenum buftype,
                                                   EGLClientBuffer buffer, EGLConfig config,
                                                   const EGLint *attribs)
{
    (void)dpy; (void)buftype; (void)buffer; (void)config; (void)attribs;
    set_error(EGL_BAD_PARAMETER);
    return EGL_NO_SURFACE;
}

EGLAPI EGLBoolean eglPostSubBufferNV(EGLDisplay dpy, EGLSurface surface, EGLint x, EGLint y,
                                     EGLint width, EGLint height)
{
    (void)dpy; (void)surface; (void)x; (void)y; (void)width; (void)height;
    set_error(EGL_SUCCESS);
    return EGL_TRUE;
}

/* ---- image / DMABUF：一律「不支持」，wine 会走别的路 ---- */

EGLAPI EGLImage eglCreateImageKHR(EGLDisplay dpy, EGLContext ctx, EGLenum target,
                                  EGLClientBuffer buffer, const EGLint *attribs)
{
    (void)dpy; (void)ctx; (void)target; (void)buffer; (void)attribs;
    set_error(EGL_BAD_PARAMETER);
    return EGL_NO_IMAGE;
}

EGLAPI EGLImage eglCreateImage(EGLDisplay dpy, EGLContext ctx, EGLenum target,
                               EGLClientBuffer buffer, const EGLAttrib *attribs)
{
    (void)attribs;
    return eglCreateImageKHR(dpy, ctx, target, buffer, NULL);
}

EGLAPI EGLBoolean eglDestroyImageKHR(EGLDisplay dpy, EGLImage image)
{
    (void)dpy; (void)image;
    set_error(EGL_BAD_PARAMETER);
    return EGL_FALSE;
}

EGLAPI EGLBoolean eglDestroyImage(EGLDisplay dpy, EGLImage image) { return eglDestroyImageKHR(dpy, image); }

EGLAPI EGLBoolean eglQueryDmaBufFormatsEXT(EGLDisplay dpy, EGLint max_formats,
                                           EGLint *formats, EGLint *num_formats)
{
    (void)dpy; (void)max_formats; (void)formats;
    if (num_formats) *num_formats = 0;
    set_error(EGL_SUCCESS);
    return EGL_TRUE;
}

EGLAPI EGLBoolean eglQueryDmaBufModifiersEXT(EGLDisplay dpy, EGLint format, EGLint max_modifiers,
                                             uint64_t *modifiers, EGLBoolean *external_only,
                                             EGLint *num_modifiers)
{
    (void)dpy; (void)format; (void)max_modifiers; (void)modifiers; (void)external_only;
    if (num_modifiers) *num_modifiers = 0;
    set_error(EGL_SUCCESS);
    return EGL_TRUE;
}

EGLAPI EGLBoolean eglExportDMABUFImageMESA(EGLDisplay dpy, EGLImage image, int *fds,
                                           EGLint *strides, EGLint *offsets)
{
    (void)dpy; (void)image; (void)fds; (void)strides; (void)offsets;
    set_error(EGL_BAD_PARAMETER);
    return EGL_FALSE;
}

EGLAPI EGLBoolean eglExportDMABUFImageQueryMESA(EGLDisplay dpy, EGLImage image, EGLint *fourcc,
                                                EGLint *num_planes, uint64_t *modifiers)
{
    (void)dpy; (void)image; (void)fourcc; (void)num_planes; (void)modifiers;
    set_error(EGL_BAD_PARAMETER);
    return EGL_FALSE;
}

EGLAPI EGLint eglDupNativeFenceFDANDROID(EGLDisplay dpy, EGLSync sync)
{
    (void)dpy; (void)sync;
    set_error(EGL_BAD_PARAMETER);
    return -1;
}

/* ---- 设备枚举 / 调试 / 杂项 ---- */

EGLAPI EGLBoolean eglQueryDevicesEXT(EGLint max_devices, void **devices, EGLint *num_devices)
{
    (void)max_devices; (void)devices;
    if (num_devices) *num_devices = 0;
    set_error(EGL_SUCCESS);
    return EGL_TRUE;
}

EGLAPI EGLBoolean eglQueryDeviceAttribEXT(void *device, EGLint attribute, EGLAttrib *value)
{
    (void)device; (void)attribute;
    if (value) *value = 0;
    set_error(EGL_BAD_PARAMETER);
    return EGL_FALSE;
}

EGLAPI const char *eglQueryDeviceStringEXT(void *device, EGLint name)
{
    (void)device; (void)name;
    return NULL;
}

EGLAPI EGLBoolean eglQueryDeviceBinaryEXT(void *device, EGLint name, EGLint max_size,
                                          void *value, EGLint *size)
{
    (void)device; (void)name; (void)max_size; (void)value;
    if (size) *size = 0;
    set_error(EGL_BAD_PARAMETER);
    return EGL_FALSE;
}

EGLAPI EGLBoolean eglQueryDisplayAttribEXT(EGLDisplay dpy, EGLint attribute, EGLAttrib *value)
{
    (void)dpy; (void)attribute;
    if (value) *value = 0;
    set_error(EGL_BAD_PARAMETER);
    return EGL_FALSE;
}

EGLAPI EGLint eglDebugMessageControlKHR(void *callback, const EGLAttrib *attrib_list)
{
    (void)callback; (void)attrib_list;
    set_error(EGL_SUCCESS);
    return EGL_SUCCESS;
}

EGLAPI EGLBoolean eglQueryDebugKHR(EGLint attribute, EGLAttrib *value)
{
    (void)attribute;
    if (value) *value = 0;
    set_error(EGL_SUCCESS);
    return EGL_TRUE;
}

EGLAPI EGLBoolean eglLabelObjectKHR(EGLDisplay dpy, EGLenum object_type, void *object,
                                    const char *label)
{
    (void)dpy; (void)object_type; (void)object; (void)label;
    set_error(EGL_SUCCESS);
    return EGL_TRUE;
}

EGLAPI EGLBoolean eglGetMscRateANGLE(EGLDisplay dpy, EGLSurface surface, EGLint *numerator,
                                     EGLint *denominator)
{
    (void)dpy; (void)surface;
    if (numerator) *numerator = 60;
    if (denominator) *denominator = 1;
    set_error(EGL_SUCCESS);
    return EGL_TRUE;
}

EGLAPI EGLBoolean eglGetSyncValuesCHROMIUM(EGLDisplay dpy, EGLSurface surface,
                                           EGLint *ust, EGLint *msc, EGLint *sbc)
{
    (void)dpy; (void)surface;
    if (ust) *ust = 0;
    if (msc) *msc = 0;
    if (sbc) *sbc = 0;
    set_error(EGL_SUCCESS);
    return EGL_TRUE;
}

EGLAPI const char *eglGetDisplayDriverName(EGLDisplay dpy)
{
    (void)dpy;
    return "gladio";
}

EGLAPI void eglSetBlobCacheFuncsANDROID(EGLDisplay dpy, void *set, void *get)
{
    (void)dpy; (void)set; (void)get;
}

EGLAPI EGLBoolean eglSwapBuffersWithDamageEXT(EGLDisplay dpy, EGLSurface surface,
                                              EGLint *rects, EGLint n_rects)
{
    (void)rects; (void)n_rects;
    return eglSwapBuffers(dpy, surface);
}

/* ------------------------------------------------------------------ */
/* eglGetProcAddress 用的名字表：必须覆盖本库导出的每个 EGL 函数       */
/* ------------------------------------------------------------------ */

#define EGL_ENTRY(n) { #n, (__eglMustCastToProperFunctionPointerType)n }

typedef struct {
    const char *name;
    __eglMustCastToProperFunctionPointerType fn;
} ToriiEglEntry;

static const ToriiEglEntry g_egl_entries[] = {
    EGL_ENTRY(eglGetError),
    EGL_ENTRY(eglGetDisplay),
    EGL_ENTRY(eglGetPlatformDisplay),
    EGL_ENTRY(eglGetPlatformDisplayEXT),
    EGL_ENTRY(eglInitialize),
    EGL_ENTRY(eglTerminate),
    EGL_ENTRY(eglQueryString),
    EGL_ENTRY(eglChooseConfig),
    EGL_ENTRY(eglGetConfigs),
    EGL_ENTRY(eglGetConfigAttrib),
    EGL_ENTRY(eglBindAPI),
    EGL_ENTRY(eglQueryAPI),
    EGL_ENTRY(eglReleaseThread),
    EGL_ENTRY(eglWaitClient),
    EGL_ENTRY(eglWaitGL),
    EGL_ENTRY(eglWaitNative),
    EGL_ENTRY(eglCreateContext),
    EGL_ENTRY(eglDestroyContext),
    EGL_ENTRY(eglCreateWindowSurface),
    EGL_ENTRY(eglCreatePbufferSurface),
    EGL_ENTRY(eglCreatePixmapSurface),
    EGL_ENTRY(eglDestroySurface),
    EGL_ENTRY(eglQuerySurface),
    EGL_ENTRY(eglSurfaceAttrib),
    EGL_ENTRY(eglBindTexImage),
    EGL_ENTRY(eglReleaseTexImage),
    EGL_ENTRY(eglSwapInterval),
    EGL_ENTRY(eglSwapBuffers),
    EGL_ENTRY(eglSwapBuffersWithDamageKHR),
    EGL_ENTRY(eglSwapBuffersWithDamageEXT),
    EGL_ENTRY(eglCopyBuffers),
    EGL_ENTRY(eglMakeCurrent),
    EGL_ENTRY(eglGetCurrentContext),
    EGL_ENTRY(eglGetCurrentSurface),
    EGL_ENTRY(eglGetCurrentDisplay),
    EGL_ENTRY(eglQueryContext),
    EGL_ENTRY(eglGetProcAddress),
    EGL_ENTRY(eglCreateSync),
    EGL_ENTRY(eglCreateSyncKHR),
    EGL_ENTRY(eglDestroySync),
    EGL_ENTRY(eglDestroySyncKHR),
    EGL_ENTRY(eglClientWaitSync),
    EGL_ENTRY(eglClientWaitSyncKHR),
    EGL_ENTRY(eglGetSyncAttrib),
    EGL_ENTRY(eglGetSyncAttribKHR),
    EGL_ENTRY(eglWaitSync),
    EGL_ENTRY(eglWaitSyncKHR),
    EGL_ENTRY(eglCreateImage),
    EGL_ENTRY(eglCreateImageKHR),
    EGL_ENTRY(eglDestroyImage),
    EGL_ENTRY(eglDestroyImageKHR),
    EGL_ENTRY(eglCreatePlatformWindowSurface),
    EGL_ENTRY(eglCreatePlatformWindowSurfaceEXT),
    EGL_ENTRY(eglCreatePlatformPixmapSurface),
    EGL_ENTRY(eglCreatePlatformPixmapSurfaceEXT),
    EGL_ENTRY(eglCreatePbufferFromClientBuffer),
    EGL_ENTRY(eglPostSubBufferNV),
    EGL_ENTRY(eglQueryDmaBufFormatsEXT),
    EGL_ENTRY(eglQueryDmaBufModifiersEXT),
    EGL_ENTRY(eglExportDMABUFImageMESA),
    EGL_ENTRY(eglExportDMABUFImageQueryMESA),
    EGL_ENTRY(eglDupNativeFenceFDANDROID),
    EGL_ENTRY(eglQueryDevicesEXT),
    EGL_ENTRY(eglQueryDeviceAttribEXT),
    EGL_ENTRY(eglQueryDeviceStringEXT),
    EGL_ENTRY(eglQueryDeviceBinaryEXT),
    EGL_ENTRY(eglQueryDisplayAttribEXT),
    EGL_ENTRY(eglDebugMessageControlKHR),
    EGL_ENTRY(eglQueryDebugKHR),
    EGL_ENTRY(eglLabelObjectKHR),
    EGL_ENTRY(eglGetMscRateANGLE),
    EGL_ENTRY(eglGetSyncValuesCHROMIUM),
    EGL_ENTRY(eglGetDisplayDriverName),
    EGL_ENTRY(eglSetBlobCacheFuncsANDROID),
};

static __eglMustCastToProperFunctionPointerType torii_egl_lookup(const char *name)
{
    unsigned int i;
    unsigned int n = (unsigned int)(sizeof(g_egl_entries) / sizeof(g_egl_entries[0]));
    for (i = 0; i < n; i++) {
        if (strcmp(g_egl_entries[i].name, name) == 0) return g_egl_entries[i].fn;
    }
    return NULL;
}
