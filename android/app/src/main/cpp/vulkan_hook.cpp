// Beta7: hook library for the private-loader custom Vulkan driver
// route (AdrenoTools model). Loaded RTLD_GLOBAL into the dedicated
// linker namespace BEFORE the private copy of the system loader
// (libvulkan.so), so the loader's HAL lookup resolves to these
// symbols first. When the loader asks for "vulkan.<soc>.so", we hand
// it the staged custom driver (RADV Xclipse / MaliSX2, both export
// the HMI HAL module); anything else is forwarded to the real
// implementation in libvndksupport.so.
//
// Why: on Android, VK_KHR_surface / VK_KHR_android_surface /
// VK_KHR_swapchain are implemented by the system loader, not by the
// driver (Mesa disables them in Android builds on purpose). Loading
// the ICD directly can therefore never present. Loading a private
// copy of the loader with the custom driver as its HAL gives us the
// loader's WSI on top of the custom driver.
#include <android/dlext.h>
#include <android/log.h>
#include <dlfcn.h>

#include <cstdarg>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <string>

// Beta8: the private loader copy died at dlopen with
//   cannot locate symbol "_ZNSt3__122__libcpp_verbose_abortEPKcz"
//   referenced by ".../libvulkan_nacho.so"
// The system loader is built against the platform libc++
// (std::__1 inline namespace); the libc++.so that resolved inside
// our namespace (app/runtime copy) does not export that symbol, and
// the NDK libc++_shared.so cannot help either (std::__ndk1). This
// hook is loaded RTLD_GLOBAL into the namespace before the loader
// copy, so exporting the platform symbol here satisfies the loader
// regardless of which libc++.so the namespace resolves. Semantics
// match libc++: format the message, log it, abort.
extern "C" __attribute__((visibility("default"), noreturn)) void
nacho_libcpp_verbose_abort(const char* format, ...)
    asm("_ZNSt3__122__libcpp_verbose_abortEPKcz");
extern "C" __attribute__((visibility("default"), noreturn)) void
nacho_libcpp_verbose_abort(const char* format, ...) {
  char message[1024];
  va_list args;
  va_start(args, format);
  std::vsnprintf(message, sizeof(message), format, args);
  va_end(args);
  __android_log_print(ANDROID_LOG_FATAL, "rehd",
                      "NACHO_DRIVER_LOADER: libc++ verbose abort: %s",
                      message);
  std::fprintf(stderr, "libc++abi: terminating: %s\n", message);
  std::abort();
}

namespace {

std::string g_driver_path;
void* g_namespace = nullptr;
int g_driver_loaded = 0;

// Beta9 crash fix: reentrancy guard. LoadCustomDriver() used to call
// android_dlopen_ext() -- the very symbol this hook interposes --
// with a path ending in vulkan.radeon.so, which matches
// IsVulkanHalName(), so the hook called itself forever and crashed.
// Two defenses: LoadCustomDriver now goes through RealDlopenExt()
// (__loader_android_dlopen_ext) directly, and any re-entry into the
// hook entry points on the same thread forwards straight to the
// real implementation without re-intercepting.
thread_local bool t_in_hook = false;

struct HookGuard {
  HookGuard() { t_in_hook = true; }
  ~HookGuard() { t_in_hook = false; }
};

using DlopenExtFn = void* (*)(const char*, int, const android_dlextinfo*);
DlopenExtFn RealDlopenExt() {
  static DlopenExtFn real = []() -> DlopenExtFn {
    if (void* libdl = dlopen("libdl.so", RTLD_NOW | RTLD_LOCAL)) {
      return reinterpret_cast<DlopenExtFn>(
          dlsym(libdl, "__loader_android_dlopen_ext"));
    }
    return nullptr;
  }();
  return real;
}

bool IsVulkanHalName(const char* name) {
  if (!name) {
    return false;
  }
  const char* base = std::strrchr(name, '/');
  base = base ? base + 1 : name;
  return std::strncmp(base, "vulkan.", 7) == 0 &&
         std::strstr(base, ".so") != nullptr;
}

void* LoadCustomDriver(int flags) {
  if (g_driver_path.empty()) {
    return nullptr;
  }
  // NACHO_FENCE66: proof the RADV_XCLIPSE_UF env set by main.cpp
  // (PrepareVulkanDriver) is still in the process environment at
  // the exact moment the custom driver is dlopened. The driver
  // reads it once (cached) on its first qualifying graphics
  // submit; env wins over debug.radv_xclipse_uf, default 0.
  {
    const char* uf = std::getenv("RADV_XCLIPSE_UF");
    __android_log_print(ANDROID_LOG_INFO, "rehd",
                        "NACHO_FENCE66 hook dlopen driver=%s "
                        "env RADV_XCLIPSE_UF=%s",
                        g_driver_path.c_str(), uf ? uf : "(null)");
    std::fprintf(stderr,
                 "NACHO_FENCE66 hook dlopen driver=%s "
                 "env RADV_XCLIPSE_UF=%s\n",
                 g_driver_path.c_str(), uf ? uf : "(null)");
  }
  void* handle = nullptr;
  if (g_namespace) {
    android_dlextinfo info{};
    info.flags = ANDROID_DLEXT_USE_NAMESPACE;
    info.library_namespace =
        reinterpret_cast<android_namespace_t*>(g_namespace);
    // Beta9: NEVER android_dlopen_ext here -- that resolves to this
    // hook itself and vulkan.radeon.so matches the HAL test, which
    // recursed until crash. Go straight to the real loader entry.
    if (DlopenExtFn real = RealDlopenExt()) {
      handle = real(g_driver_path.c_str(), flags | RTLD_LOCAL, &info);
    }
  }
  if (!handle) {
    handle = dlopen(g_driver_path.c_str(), flags | RTLD_LOCAL);
  }
  if (handle) {
    g_driver_loaded = 1;
    __android_log_print(ANDROID_LOG_INFO, "rehd",
                        "NACHO_DRIVER_LOADER: hook delivered custom "
                        "driver %s",
                        g_driver_path.c_str());
  } else {
    const char* error = dlerror();
    __android_log_print(ANDROID_LOG_ERROR, "rehd",
                        "NACHO_DRIVER_LOADER: hook dlopen custom "
                        "driver failed: %s",
                        error ? error : "unknown");
  }
  return handle;
}

using LoadSphalFn = void* (*)(const char*, int);
LoadSphalFn RealLoadSphal() {
  static LoadSphalFn real = []() -> LoadSphalFn {
    // Never RTLD_DEFAULT here: that would find this hook itself.
    if (void* lib = dlopen("libvndksupport.so", RTLD_NOW | RTLD_LOCAL)) {
      return reinterpret_cast<LoadSphalFn>(
          dlsym(lib, "android_load_sphal_library"));
    }
    return nullptr;
  }();
  return real;
}

}  // namespace

extern "C" {

__attribute__((visibility("default"))) void nacho_hook_init(
    const char* driver_path, void* ns) {
  g_driver_path = driver_path ? driver_path : "";
  g_namespace = ns;
  g_driver_loaded = 0;
}

__attribute__((visibility("default"))) int nacho_hook_driver_loaded() {
  return g_driver_loaded;
}

__attribute__((visibility("default"))) void* android_load_sphal_library(
    const char* name, int flags) {
  if (t_in_hook) {
    // Re-entry from inside the hook: forward, never re-intercept.
    if (LoadSphalFn real = RealLoadSphal()) {
      return real(name, flags);
    }
    return nullptr;
  }
  HookGuard guard;
  if (IsVulkanHalName(name)) {
    __android_log_print(ANDROID_LOG_INFO, "rehd",
                        "NACHO_DRIVER_LOADER: loader asked HAL %s", name);
    if (void* handle = LoadCustomDriver(flags)) {
      return handle;
    }
  }
  if (LoadSphalFn real = RealLoadSphal()) {
    return real(name, flags);
  }
  return nullptr;
}

__attribute__((visibility("default"))) void* android_dlopen_ext(
    const char* name, int flags, const android_dlextinfo* info) {
  if (t_in_hook) {
    // Re-entry from inside the hook: forward, never re-intercept.
    if (DlopenExtFn real = RealDlopenExt()) {
      return real(name, flags, info);
    }
    return dlopen(name, flags);
  }
  HookGuard guard;
  if (IsVulkanHalName(name)) {
    __android_log_print(ANDROID_LOG_INFO, "rehd",
                        "NACHO_DRIVER_LOADER: loader dlopen_ext HAL %s",
                        name);
    if (void* handle = LoadCustomDriver(flags)) {
      return handle;
    }
  }
  if (DlopenExtFn real = RealDlopenExt()) {
    return real(name, flags, info);
  }
  return dlopen(name, flags);
}

}  // extern "C"
