/**
 * RE HD Remaster - Android native entry point.
 *
 * Largely based on the Android port in EvilNathan/cod3-android (BSD-3-Clause).
 * SDLActivity starts this thread, the ReXGlue runtime mounts the game folder
 * (/sdcard/REHDRemaster) from the phone, loads default.xex and runs the
 * recompiled guest.
 *
 * Note: the nacho_* globals resolved via dlsym below (pacing, present
 * counter, driver path) are the internal patch markers shared with
 * tools/patch_rexglue.py and the sibling Doritos/Trials HD ports; they
 * are not
 * user-facing names and are kept identical on purpose.
 */

#include <SDL3/SDL_main.h>
#include <SDL3/SDL_hints.h>
#include <SDL3/SDL_system.h>

#include <android/log.h>
#include <dlfcn.h>
#include <fcntl.h>
#include <jni.h>
#include <signal.h>
#include <sys/resource.h>
#include <sys/stat.h>
#include <sys/system_properties.h>  // NACHO_FENCE66: read debug.radv_xclipse_uf
#include <unistd.h>
#include <unwind.h>

#include <algorithm>
#include <atomic>
#include <cstdlib>
#include <exception>
#include <typeinfo>
#include <cstdio>
#include <cstring>
#include <filesystem>
#include <map>
#include <memory>
#include <mutex>
#include <thread>
#include <chrono>
#include <string>
#include <tuple>  // NACHO_ALFA8B
#include <utility>
#include <vector>

#include <rex/cvar.h>
#include <rex/logging.h>
#include <rex/main_android.h>
#include <rex/platform.h>
#include <rex/rex_app.h>
#include <rex/ui/windowed_app.h>
#include <rex/ui/windowed_app_context_sdl.h>

#include "rehd_init.h"

// Import-stub aliases. One guest address is an xboxkrnl import thunk
// (16-byte stub: ordinal word + mtctr/bctr) that the pointer sweep
// registered in the manifest as a sub_* function. Codegen emits
// declaration/registration but no body, so the first link failed with
// exactly one undefined symbol. Ordinal read from the XEX image
// (0x155) and cross-checked in the SDK export table
// (src/kernel/xboxkrnl/export_table.inc): KeTlsSetValue.
extern "C" {
REX_EXTERN(__imp__KeTlsSetValue);

REX_FUNC(sub_8392FFF4) { __imp__KeTlsSetValue(ctx, base); }  // ordinal 0x155
}

#if REX_PLATFORM_ANDROID

namespace {

constexpr char kAppIdentifier[] = "rehd";

#define ALOGE(...) __android_log_print(ANDROID_LOG_ERROR, "rehd", __VA_ARGS__)
#define ALOGI(...) __android_log_print(ANDROID_LOG_INFO, "rehd", __VA_ARGS__)

// rexui is an OBJECT library linked into BOTH libmain.so and
// librexruntime.so, so presenter/vulkan_instance -- and every nacho_*
// global in them -- exist twice in the process. Writing only the
// copy dlsym(RTLD_DEFAULT) finds first is how RADV got "staged" but
// never adopted (2026-12-16): the Vulkan instance was created by
// the other copy, whose driver-path global was still empty.
// Resolve in every loaded copy; write all, sum counters across all.
std::vector<void*> NachoResolveAll(const char* name) {
  std::vector<void*> out;
  auto add = [&](void* sym) {
    if (!sym) return;
    for (void* existing : out) {
      if (existing == sym) return;
    }
    out.push_back(sym);
  };
  add(dlsym(RTLD_DEFAULT, name));
  for (const char* lib :
       {"librexruntime.so", "librexgpu-xenos.so", "libmain.so"}) {
    if (void* handle = dlopen(lib, RTLD_NOW | RTLD_LOCAL)) {
      add(dlsym(handle, name));
    }
  }
  return out;
}

template <typename T>
void NachoWriteAll(const char* name, T value) {
  for (void* sym : NachoResolveAll(name)) {
    static_cast<std::atomic<T>*>(sym)->store(value,
                                             std::memory_order_relaxed);
  }
}

// Sum of an atomic counter across every copy that defines it.
unsigned long long NachoCounterSum(const char* name) {
  unsigned long long total = 0;
  for (void* sym : NachoResolveAll(name)) {
    total += static_cast<std::atomic<unsigned long long>*>(sym)->load(
        std::memory_order_relaxed);
  }
  return total;
}

// NACHO_ETAPAS: stage/done/total nao somam copias (soma dobraria
// etapa); simbolo unico no librexgpu-xenos, max e a leitura certa.
unsigned long long NachoCounterMax(const char* name) {
  unsigned long long best = 0;
  for (void* sym : NachoResolveAll(name)) {
    unsigned long long v =
        static_cast<std::atomic<unsigned long long>*>(sym)->load(
            std::memory_order_relaxed);
    if (v > best) best = v;
  }
  return best;
}

bool NachoCounterExists(const char* name) {
  return !NachoResolveAll(name).empty();
}

// Written by Java before the SDL thread starts, read on the SDL thread.
std::mutex g_paths_mutex;
std::string g_game_data_path;

// Kept open so a crashing thread can still write to it.
std::atomic<int> g_crash_fd{-1};
char g_crash_path[512] = "/sdcard/REHDRemaster/rehd-log.txt";

void SetHostPaths(std::string game_data) {
  std::lock_guard lock(g_paths_mutex);
  g_game_data_path = std::move(game_data);
}

std::string GetGameDataPath() {
  std::lock_guard lock(g_paths_mutex);
  return g_game_data_path;
}

// Launcher options (MainActivity writes rehd-options.txt in the game
// folder; SharedPreferences is the UI-side copy). Read once at startup:
// resolution_scale needs a restart in the SDK anyway, and fps_cap /
// frame_gen are applied to the presenter globals before the app starts.
struct Rev2Options {
  int fps_cap = 30;          // 0 = unlimited; 30 = original 360 target
  int resolution_scale = 1;  // integer draw scale: 1=720p 2=1440p 3=2160p
  int frame_gen = 1;         // 1 = off, 2 = duplication pacing 2x
  // Performance A/B toggles (Desempenho tab). Defaults are the fast path:
  // memexport readback and host occlusion queries both force mid-frame
  // GPU/CPU synchronization; anisotropic_override=3 (8x) taxes texture
  // sampling on a tile GPU. All reversible from the launcher, no rebuild.
  int memexport_readback = 0;  // 0 = off (fast), 1 = on (accurate)
  int occlusion_query = 0;     // 0 = fake count, 1 = host queries
  int anisotropic = 0;         // 0 = off, 1 = 8x override
  int video_mode = 720;        // guest video mode height: 720 or 540
  int submit_each_buffer = 2;  // beta1: aligned with launcher default
                          // (2 = coalesced 8 ms, alfa5); grouped
                          // starved the GPU, per-buffer broke passes
  // Async pipeline compilation: by default the SDK SKIPS presenting a
  // frame that used a placeholder pipeline, which reads as a visible
  // FPS drop whenever a new shader appears. Presenting it (placeholder
  // draw may be missing for a frame or two) keeps cadence smooth.
  int skip_incomplete_frames = 0;  // 0 = present, 1 = skip (SDK default)
  // Pipeline creation threads: SDK default is 3/4 of cores (6 on the
  // S24 FE), competing with the guest during gameplay compilations and
  // feeding sustained CPU/heat (measured in the sibling Doritos port).
  // 2 is plenty with the cache.
  int pipeline_threads = 2;
  // clear_memory_page_state (SDK default on): at frame end the shared
  // memory page-valid state is refreshed from GPU-written memory,
  // which can force large re-uploads of CPU-written pages next frame
  // (CrownPark fork profiles set it off; documented hazard is tile
  // texture corruption in some titles). Default fast/off here, A/B
  // reversible from the launcher if textures glitch.
  int clear_page_state = 0;  // vc9: volta vc7 (vc8 custou FPS, Chris nao era isso)
  int affinity = 1;          // 1 = guest/CP threads on big cores
  int msaa2x = 0;            // 0 = native 2x MSAA off (fast)
  int async_shaders = 1;     // 1 = async compile (debug3: sync
                          // compile on the CP thread froze
                          // first-appearance pipelines)
  int descriptor_reuse = 1;  // 1 = reuse identical texture/sampler sets
  int vrs = 2;               // beta1: 2x2; 0=off 1=2x1 2=2x2 3=4x2 4=4x4
  int fifo_present = 1;      // alfa12: FIFO default (queue absorbs
                             // 30 fps production jitter); 0 = mailbox
  int gamma_fast = 0;        // 1 = gamma RT as sRGB (half bandwidth)
  int unclipped_cpu = 1;     // NACHO_TRANSICAO: 1 = execute unclipped draw VS on CPU (bounds EDRAM)
  // "system", "radv" (RADV Xclipse) or "mali" (MaliSX2, GPU Mali).
  // Beta1: aligned with launcher default radv even when
  // rehd-options.txt is missing (clean fallback to system if the
  // embedded driver cannot load on this GPU).
  std::string vulkan_driver = "radv";
  int eco_mode = 0;  // beta2: bateria/calor (cap30, VRS, sem extras)
  int texture_quality = 0;  // beta3/0153: 0=alta 1=baixa 2=minima
  int raid_light = 0;       // beta0.15.3: preset capar textura/pixel
  int downscale_3_4 = 0;    // beta0.15.4: interno 960x540 (3/4), A/B
  int driver_loader = 1;  // beta7: 1=loader privado+hook (AdrenoTools),
                          // 0=rota direta antiga (rollback sem build)
  // NACHO_FENCE66: RADV Xclipse por padrao remove/substitui o user
  // fence dos submits graficos (knob do driver, default 0 no .so);
  // 1 = setenv RADV_XCLIPSE_UF=1 antes de qualquer dlopen do driver
  // (default ON nesta build de teste), 0 = env "0" (rollback A/B sem
  // build; linha preservada pelo launcher ao reescrever as opcoes).
  int radv_user_fence = 1;
  int present_device = 1;  // NACHO_FENCE67: separate present VkDevice
  int sys_norm16_keep = 1;  // NACHO_SYSFMT68: keep norm16 (nearest)
  // vc5: defaults diagnosticos herdados do Revelations 2 dropavam
  // DXN/DXT5A e a familia norm16 inteira -> Chris branco no HD
  // Remaster (k_16_16 nao suportado 958x no log vc4, RADV).
  int sys_dxn = 1;
  int sys_dxt5a = 1;
  int sys_norm16_drop = 0;
  int sys_rt_blend = 1;     // NACHO_SYSFMT70: require RT blend bit
  // beta0.15.0 A/B bug grafico Raid (personagem invisivel + placa
  // listrada): defaults = comportamento atual (beta13/14).
  // skip_dump=0 volta o dump RT->EDRAM (teste 1);
  // skip_mirror_notex=0 volta o espelho p/ destino sem textura (teste 2).
  // vc8: skips de resolve/mirror/dump herdados do Revelations 2
  // desligados neste titulo (Chris pele estourada, colete ok,
  // RT float de iluminacao ativo; correcao antes de performance).
  int skip_dump = 1;  // vc9 restaurado vc7
  int skip_mirror_notex = 1;  // vc9 restaurado vc7
  int mali_device = 0;  // vc26: launcher detectou GPU Mali
  int mali_preset = 0;  // vc26: preset Mali aplicado (log)
};

Rev2Options ReadRev2Options(const std::string& game_data) {
  Rev2Options options;
  if (game_data.empty()) {
    return options;
  }
  const std::string path = game_data + "/rehd-options.txt";
  FILE* file = std::fopen(path.c_str(), "r");
  if (!file) {
    return options;
  }
  char line[128];
  while (std::fgets(line, sizeof(line), file)) {
    int value = 0;
    if (std::sscanf(line, "fps_cap=%d", &value) == 1) {
      options.fps_cap = value;
    } else if (std::sscanf(line, "resolution_scale=%d", &value) == 1) {
      options.resolution_scale = value;
    } else if (std::sscanf(line, "frame_gen=%d", &value) == 1) {
      options.frame_gen = value;
    } else if (std::sscanf(line, "memexport_readback=%d", &value) == 1) {
      options.memexport_readback = value;
    } else if (std::sscanf(line, "occlusion_query=%d", &value) == 1) {
      options.occlusion_query = value;
    } else if (std::sscanf(line, "anisotropic=%d", &value) == 1) {
      options.anisotropic = value;
    } else if (std::sscanf(line, "video_mode=%d", &value) == 1) {
      options.video_mode = value;
    } else if (std::sscanf(line, "submit_each_buffer=%d", &value) == 1) {
      options.submit_each_buffer = value;
    } else if (std::sscanf(line, "skip_incomplete_frames=%d", &value) == 1) {
      options.skip_incomplete_frames = value;
    } else if (std::sscanf(line, "pipeline_threads=%d", &value) == 1) {
      options.pipeline_threads = value;
    } else if (std::sscanf(line, "clear_page_state=%d", &value) == 1) {
      options.clear_page_state = value;
    } else if (std::sscanf(line, "affinity=%d", &value) == 1) {
      options.affinity = value;
    } else if (std::sscanf(line, "msaa2x=%d", &value) == 1) {
      options.msaa2x = value;
    } else if (std::sscanf(line, "async_shaders=%d", &value) == 1) {
      options.async_shaders = value;
    } else if (std::sscanf(line, "descriptor_reuse=%d", &value) == 1) {
      options.descriptor_reuse = value;
    } else if (std::sscanf(line, "vrs=%d", &value) == 1) {
      options.vrs = value;
    } else if (std::sscanf(line, "fifo_present=%d", &value) == 1) {
      options.fifo_present = value;
    } else if (std::sscanf(line, "gamma_fast=%d", &value) == 1) {
      options.gamma_fast = value;
    } else if (std::sscanf(line, "unclipped_cpu=%d", &value) == 1) {
      options.unclipped_cpu = value;
    } else if (std::sscanf(line, "eco_mode=%d", &value) == 1) {
      options.eco_mode = value;
    } else if (std::sscanf(line, "texture_quality=%d", &value) == 1) {
      options.texture_quality = value;
    } else if (std::sscanf(line, "driver_loader=%d", &value) == 1) {
      options.driver_loader = value;
    } else if (std::sscanf(line, "radv_user_fence=%d", &value) == 1) {
      options.radv_user_fence = value;  // NACHO_FENCE66
    } else if (std::sscanf(line, "present_device=%d", &value) == 1) {
      options.present_device = value;  // NACHO_FENCE67
    } else if (std::sscanf(line, "sys_norm16_keep=%d", &value) == 1) {
      options.sys_norm16_keep = value;  // NACHO_SYSFMT68
    } else if (std::sscanf(line, "sys_dxn=%d", &value) == 1) {
      options.sys_dxn = value;  // NACHO_SYSFMT69
    } else if (std::sscanf(line, "sys_dxt5a=%d", &value) == 1) {
      options.sys_dxt5a = value;  // NACHO_SYSFMT69
    } else if (std::sscanf(line, "sys_norm16_drop=%d", &value) == 1) {
      options.sys_norm16_drop = value;  // NACHO_SYSFMT69
    } else if (std::sscanf(line, "sys_rt_blend=%d", &value) == 1) {
      options.sys_rt_blend = value;  // NACHO_SYSFMT70
    } else if (std::sscanf(line, "skip_dump=%d", &value) == 1) {
      options.skip_dump = value;
    } else if (std::sscanf(line, "skip_mirror_notex=%d", &value) == 1) {
      options.skip_mirror_notex = value;
    } else if (std::sscanf(line, "raid_light=%d", &value) == 1) {
      options.raid_light = value;
    } else if (std::sscanf(line, "downscale_3_4=%d", &value) == 1) {
      options.downscale_3_4 = value;
    } else if (std::sscanf(line, "mali_device=%d", &value) == 1) {
      options.mali_device = value;  // vc26
    } else if (char driver[64];
               std::sscanf(line, "vulkan_driver=%63s", driver) == 1) {
      options.vulkan_driver = driver;
    }
  }
  std::fclose(file);
  if (options.fps_cap < 0 || options.fps_cap > 240) options.fps_cap = 30;
  if (options.resolution_scale < 1 || options.resolution_scale > 3) {
    options.resolution_scale = 1;
  }
  if (options.frame_gen != 2) options.frame_gen = 1;
  options.memexport_readback = options.memexport_readback ? 1 : 0;
  options.occlusion_query = options.occlusion_query ? 1 : 0;
  options.anisotropic = options.anisotropic ? 1 : 0;
  if (options.video_mode != 540 && options.video_mode != 480) {
    options.video_mode = 720;
  }
  if (options.submit_each_buffer < 0 || options.submit_each_buffer > 4) {
    options.submit_each_buffer = 2;  // alfa5: 0 grouped, 1 per-buffer, 2 coalesced
  }
  options.skip_incomplete_frames = options.skip_incomplete_frames ? 1 : 0;
  if (options.pipeline_threads < 1 || options.pipeline_threads > 6) {
    options.pipeline_threads = 2;
  }
  options.clear_page_state = options.clear_page_state ? 1 : 0;
  options.affinity = options.affinity ? 1 : 0;
  options.msaa2x = options.msaa2x ? 1 : 0;
  options.async_shaders = options.async_shaders ? 1 : 0;
  options.descriptor_reuse = options.descriptor_reuse ? 1 : 0;
  if (options.vrs < 0 || options.vrs > 4) options.vrs = 0;
  options.fifo_present = options.fifo_present ? 1 : 0;
  options.gamma_fast = options.gamma_fast ? 1 : 0;
  options.unclipped_cpu = options.unclipped_cpu ? 1 : 0;
  options.eco_mode = options.eco_mode ? 1 : 0;
  if (options.texture_quality < 0 || options.texture_quality > 2) {
    options.texture_quality = 0;  // beta0.15.3: 0/1/2
  }
  options.raid_light = options.raid_light ? 1 : 0;
  options.downscale_3_4 = options.downscale_3_4 ? 1 : 0;
  // beta0.15.4: downscale 3/4 exclusivo com upscale inteiro;
  // quem manda e o nativo (options editado a mao idem).
  if (options.resolution_scale > 1) options.downscale_3_4 = 0;
  options.driver_loader = options.driver_loader ? 1 : 0;  // beta7
  options.radv_user_fence = options.radv_user_fence ? 1 : 0;  // NACHO_FENCE66
  options.present_device = options.present_device ? 1 : 0;  // NACHO_FENCE67
  options.sys_norm16_keep = options.sys_norm16_keep ? 1 : 0;  // NACHO_SYSFMT68
  options.sys_dxn = options.sys_dxn ? 1 : 0;  // NACHO_SYSFMT69
  options.sys_dxt5a = options.sys_dxt5a ? 1 : 0;  // NACHO_SYSFMT69
  options.sys_norm16_drop = options.sys_norm16_drop ? 1 : 0;  // NACHO_SYSFMT69
  options.sys_rt_blend = options.sys_rt_blend ? 1 : 0;  // NACHO_SYSFMT70
  options.skip_dump = 1;  // vc9 forcado vc7, vence vc8
  options.skip_mirror_notex = 1;  // vc9 forcado vc7
  options.clear_page_state = 0;  // vc9 forcado vc7
  options.texture_quality = 0;  // vc10 mantem vc9 (mip eliminado)
  options.vrs = 0;  // vc10 mantem vc9 (VRS eliminado)
  options.sys_norm16_keep = 0;  // vc10: norm16 nearest listra normal/spec; float linear
  if (options.raid_light) {
    // Beta0.15.3 Raid leve (autorizado: capar textura/pixel).
    // Corte honesto atras de toggle, default desligado:
    // textura minima (2 mips DXT), VRS 4x4 clampado pelo
    // device, gamma sRGB (metade da banda do RT), sem
    // aniso/MSAA, 1 thread de shader, cap 30 sem frame gen.
    // Driver/pacing/resolve/licenca intocados.
    options.fps_cap = 30;
    options.frame_gen = 1;
    options.vrs = 4;
    options.texture_quality = 2;
    options.gamma_fast = 1;
    options.anisotropic = 0;
    options.msaa2x = 0;
    options.pipeline_threads = 1;
  }
  if (options.eco_mode) {
    // Beta2 modo economia: 30 FPS sempre, sem frame gen, VRS 4x2,
    // sem aniso/MSAA, 1 thread de shader. Sombras/efeitos do guest
    // nao tem hook seguro; o corte e shading + trabalho extra.
    options.fps_cap = 30;
    options.frame_gen = 1;
    if (options.vrs < 3) options.vrs = 3;
    options.anisotropic = 0;
    options.msaa2x = 0;
    options.pipeline_threads = 1;
  }
  options.mali_device = options.mali_device ? 1 : 0;
  {
    // vc26 preset Mali (log G615 MC6 vc25: ~10 FPS, GPU
    // 100-160 ms/frame, fence_wait 40-50 ms, ~20 resolves de
    // tela cheia/frame em 720p, upload ate 48 MB/s, cap 60 num
    // titulo 30, VRS sem extensao no MaliSX2). GPU Mali e
    // tile-based: cada resolve/pass break descarrega tile pra
    // DRAM, entao o custo e pixel+banda, nao draw count.
    // Corte so em Mali (driver mali ou GPU Mali detectada,
    // mesmo com driver do sistema): cap 30 nativo, interno
    // 960x540 (-44% pixel/resolve), gamma RT 8-bit (metade da
    // banda), textura baixa (mip skip, menos upload), FIFO.
    // Xclipse/Adreno intocados. Rollback A/B sem build:
    // arquivo vazio rehd-vc26-fallback.txt na pasta do jogo.
    std::error_code vc26_ec;
    const bool vc26_off = std::filesystem::is_regular_file(
        std::filesystem::path(game_data) / "rehd-vc26-fallback.txt",
        vc26_ec);
    if (!vc26_off &&
        (options.mali_device || options.vulkan_driver == "mali")) {
      options.mali_preset = 1;
      if (options.fps_cap == 0 || options.fps_cap > 30) {
        options.fps_cap = 30;
      }
      options.frame_gen = 1;
      if (options.resolution_scale == 1) options.downscale_3_4 = 1;
      options.gamma_fast = 1;
      if (options.texture_quality < 1) options.texture_quality = 1;
      options.anisotropic = 0;
      options.msaa2x = 0;
      options.fifo_present = 1;
    }
  }
  if (options.vulkan_driver != "radv" &&
      options.vulkan_driver != "radv_new" &&
      options.vulkan_driver != "turnip" &&
      options.vulkan_driver != "powervr" &&
      options.vulkan_driver != "custom" &&
      options.vulkan_driver != "panvk_frist" &&
      options.vulkan_driver != "panvk_faux") {
    options.vulkan_driver = "system";
  }
  return options;
}

// The pacing globals live in librexruntime (NACHO_PACING patch in
// tools/patch_rexglue.py); resolve via dlsym so a missing symbol just
// leaves the presenter defaults (cap 30, frame gen off).
void ApplyPacingOptions(const Rev2Options& options) {
  NachoWriteAll<int>("nacho_fps_cap", options.fps_cap);
  NachoWriteAll<int>("nacho_frame_gen", options.frame_gen);
  NachoWriteAll<int>("nacho_affinity_enabled", options.affinity);
  NachoWriteAll<int>("nacho_descriptor_reuse", options.descriptor_reuse);
}

// Custom Vulkan driver: RADV Xclipse ("radv", default on the
// professor's S24 FE) or MaliSX2 ("mali", for a friend's Mali GPU;
// alfa7). Both are embedded in the APK (jniLibs/arm64-v8a:
// libvulkan_radeon.so / libvulkan_malisx2.so); a newer .so dropped
// in <game>/driver/ wins (vulkan.radeon.so for RADV,
// libvulkan_malisx2.so for MaliSX2). dlopen from shared storage is
// blocked by W^X / linker namespaces, so copy the .so into the
// app's internal storage and hand that path to the SDK via the
// nacho_vulkan_driver_path global (NACHO_DRIVER patch in
// tools/patch_rexglue.py). The SDK probes the ICD and falls back to
// the system driver in the same launch if anything fails. Returns a
// human-readable status for the REHD_DRIVER log line, naming which
// driver was staged.

// Beta7: private copy of the system Vulkan loader with a patched
// DT_SONAME, so the linker does not deduplicate it against the
// libvulkan.so already loaded in the process (liblinkernsbypass
// trick). The copy is loaded in the driver namespace after the hook
// library; the loader then provides VK_KHR_surface/android_surface/
// swapchain (implemented in the loader on Android, never in the
// driver) on top of the custom HAL the hook delivers.
bool NachoStagePrivateLoader(const std::filesystem::path& dest) {
  namespace fs = std::filesystem;
  std::error_code ec;
  const fs::path source = "/system/lib64/libvulkan.so";
  FILE* in = std::fopen(source.c_str(), "rb");
  if (!in) {
    return false;
  }
  std::fseek(in, 0, SEEK_END);
  const long size = std::ftell(in);
  std::fseek(in, 0, SEEK_SET);
  if (size <= 0) {
    std::fclose(in);
    return false;
  }
  std::vector<char> bytes(static_cast<size_t>(size));
  const bool read_ok =
      std::fread(bytes.data(), 1, bytes.size(), in) == bytes.size();
  std::fclose(in);
  if (!read_ok) {
    return false;
  }
  // Minimal ELF64 walk: program headers -> PT_DYNAMIC -> DT_SONAME
  // string offset in DT_STRTAB; vaddr->offset via PT_LOAD.
  auto u16 = [&](size_t off) {
    uint16_t v = 0;
    std::memcpy(&v, bytes.data() + off, sizeof(v));
    return v;
  };
  auto u32 = [&](size_t off) {
    uint32_t v = 0;
    std::memcpy(&v, bytes.data() + off, sizeof(v));
    return v;
  };
  auto u64 = [&](size_t off) {
    uint64_t v = 0;
    std::memcpy(&v, bytes.data() + off, sizeof(v));
    return v;
  };
  if (bytes.size() < 64 || std::memcmp(bytes.data(), "\x7f""ELF", 4) != 0 ||
      bytes[4] != 2 /*ELFCLASS64*/) {
    return false;
  }
  const uint64_t phoff = u64(32);
  const uint16_t phentsize = u16(54);
  const uint16_t phnum = u16(56);
  uint64_t dynamic_off = 0;
  struct LoadSeg { uint64_t vaddr, offset, filesz; };
  std::vector<LoadSeg> loads;
  for (uint16_t i = 0; i < phnum; ++i) {
    const size_t ph = static_cast<size_t>(phoff) + size_t(i) * phentsize;
    if (ph + 56 > bytes.size()) return false;
    const uint32_t type = u32(ph);
    if (type == 1 /*PT_LOAD*/) {
      loads.push_back({u64(ph + 16), u64(ph + 8), u64(ph + 32)});
    } else if (type == 2 /*PT_DYNAMIC*/) {
      dynamic_off = u64(ph + 8);
    }
  }
  if (!dynamic_off) {
    return false;
  }
  uint64_t strtab_vaddr = 0;
  int64_t soname_str_off = -1;
  for (size_t off = static_cast<size_t>(dynamic_off);
       off + 16 <= bytes.size(); off += 16) {
    const int64_t tag = static_cast<int64_t>(u64(off));
    const uint64_t val = u64(off + 8);
    if (tag == 0) break;
    if (tag == 5 /*DT_STRTAB*/) strtab_vaddr = val;
    if (tag == 14 /*DT_SONAME*/) soname_str_off = static_cast<int64_t>(val);
  }
  if (!strtab_vaddr || soname_str_off < 0) {
    return false;
  }
  uint64_t strtab_off = 0;
  for (const LoadSeg& seg : loads) {
    if (strtab_vaddr >= seg.vaddr &&
        strtab_vaddr < seg.vaddr + seg.filesz) {
      strtab_off = seg.offset + (strtab_vaddr - seg.vaddr);
      break;
    }
  }
  const size_t soname_off =
      static_cast<size_t>(strtab_off) + static_cast<size_t>(soname_str_off);
  static constexpr char kNewSoname[] = "nacho_vk.so";
  if (soname_off + sizeof(kNewSoname) > bytes.size() ||
      std::strcmp(bytes.data() + soname_off, "libvulkan.so") != 0) {
    return false;
  }
  std::memcpy(bytes.data() + soname_off, kNewSoname, sizeof(kNewSoname));
  FILE* out = std::fopen(dest.c_str(), "wb");
  if (!out) {
    return false;
  }
  const bool write_ok =
      std::fwrite(bytes.data(), 1, bytes.size(), out) == bytes.size();
  std::fclose(out);
  if (write_ok) {
    ::chmod(dest.c_str(), 0755);
  }
  return write_ok;
}


// vc30: reconhecedor global de driver Vulkan (sem tocar launcher/fontes).
// Qualquer .so arm64 em driver/ (recursivo) ou na raiz do jogo e
// classificado pelo nome e pelas strings internas: Turnip/Freedreno,
// Mali/MaliSX2, RADV/Radeon/Xclipse, PowerVR ou generico Vulkan.
std::string NachoRecognizeDriver(const std::filesystem::path& path) {
  std::string name = path.filename().string();
  for (char& c : name) c = std::tolower((unsigned char)c);
  auto has = [&](const char* k){ return name.find(k)!=std::string::npos; };
  if (has("freedreno")||has("turnip")||has("adreno")) return "turnip";
  if (has("malisx")||has("mali")) return "mali";
  if (has("radeon")||has("radv")||has("xclipse")) return "radv";
  if (has("powervr")||has("img")) return "powervr";
  FILE* f=std::fopen(path.c_str(),"rb"); if(!f) return "";
  std::string buf; buf.resize(4<<20);
  size_t n=std::fread(buf.data(),1,buf.size(),f); std::fclose(f); buf.resize(n);
  if (n<20 || std::memcmp(buf.data(),"\x7f""ELF",4)!=0 || buf[4]!=2) return "";
  uint16_t machine=0; std::memcpy(&machine,buf.data()+18,2);
  if (machine!=183) return "";  // EM_AARCH64
  std::string low=buf; for(char& c:low)c=std::tolower((unsigned char)c);
  auto s_has=[&](const char* k){return low.find(k)!=std::string::npos;};
  if (s_has("freedreno")||s_has("turnip")) return "turnip";
  if (s_has("malisx")||s_has("mali-g")||s_has("libvulkan_mali")) return "mali";
  if (s_has("radv")||s_has("radeon")||s_has("xclipse")) return "radv";
  if (s_has("powervr")) return "powervr";
  if (s_has("vkgetinstanceprocaddr")||s_has("vulkan")) return "custom";
  return "";
}

std::string PrepareVulkanDriver(const std::string& game_data,
                                const Rev2Options& options,
                                const std::string& lib_dir) {
  // NACHO_FENCE66: set the RADV Xclipse user-fence knob in the
  // process environment BEFORE the driver is dlopened anywhere.
  // This function only stages paths into SDK globals; the actual
  // dlopen happens later in VulkanInstance::Create
  // (NachoTryCustomDriverViaLoader -> hook -> LoadCustomDriver, or
  // the direct NachoTryCustomDriver fallback), and the driver reads
  // the knob once (cached) on its first qualifying graphics submit:
  // getenv("RADV_XCLIPSE_UF") wins over the debug.radv_xclipse_uf
  // property, atoi-parsed, default 0 (verified in the embedded
  // libvulkan_radeon.so). The property itself cannot be set from an
  // untrusted app, so env is the route; the prop is only read back
  // for the proof line. Setting the env unconditionally (also for
  // mali/user/system) is harmless -- non-RADV drivers ignore it --
  // and covers a RADV build dropped in as "custom". Explicit "0"
  // (not unsetenv) makes the A/B rollback win over any inherited
  // env/prop. Driver-side confirmation, if logcat is captured:
  // "[ARM] user_fence=1 (env)" (tag RADV_ARM).
  {
    const char* uf_value = options.radv_user_fence ? "1" : "0";
    const int setenv_rc = ::setenv("RADV_XCLIPSE_UF", uf_value, 1);
    const char* env_now = std::getenv("RADV_XCLIPSE_UF");
    char prop_value[PROP_VALUE_MAX] = {0};
    const int prop_len =
        __system_property_get("debug.radv_xclipse_uf", prop_value);
    std::fprintf(stderr,
                 "NACHO_FENCE66 radv_user_fence=%d setenv_rc=%d "
                 "env RADV_XCLIPSE_UF=%s prop debug.radv_xclipse_uf=%s "
                 "driver=%s\n",
                 options.radv_user_fence, setenv_rc,
                 env_now ? env_now : "(null)",
                 prop_len > 0 ? prop_value : "(unset)",
                 options.vulkan_driver.c_str());
    ALOGI("NACHO_FENCE66 radv_user_fence=%d env RADV_XCLIPSE_UF=%s "
          "prop debug.radv_xclipse_uf=%s driver=%s",
          options.radv_user_fence, env_now ? env_now : "(null)",
          prop_len > 0 ? prop_value : "(unset)",
          options.vulkan_driver.c_str());
  }
  if (options.vulkan_driver != "radv" &&
      options.vulkan_driver != "radv_new" &&
      options.vulkan_driver != "turnip" &&
      options.vulkan_driver != "powervr" &&
      options.vulkan_driver != "custom" &&
      options.vulkan_driver != "panvk_frist" &&
      options.vulkan_driver != "panvk_faux") {
    return "system";
  }
  const bool mali = options.vulkan_driver == "mali";
  const bool radv_new = options.vulkan_driver == "radv_new";
  // 1.0: turnip/powervr/custom = driver do usuario em driver/<tipo>/
  // ou driver/ (zip AdrenoTools ja extraido pelo launcher). Mesmo
  // loader+hook; sem arquivo, fallback sistema. Sem stub libhardware
  // (Turnip/PowerVR resolvem gralloc pelo namespace, como MaliSX2).
  const bool panvk = options.vulkan_driver == "panvk_frist" ||
                     options.vulkan_driver == "panvk_faux";
  const bool user_driver = options.vulkan_driver == "turnip" ||
                           options.vulkan_driver == "powervr" ||
                           options.vulkan_driver == "custom" || panvk;
  const char* tag = mali ? "mali" : (radv_new ? "radv_new"
                    : user_driver ? options.vulkan_driver.c_str()
                                  : "radv");
  namespace fs = std::filesystem;
  const fs::path driver_dir = fs::path(game_data) / "driver";
  std::error_code ec;
  fs::path source;
  if (panvk && !lib_dir.empty()) {
    const fs::path embedded = fs::path(lib_dir) /
        (options.vulkan_driver == "panvk_frist"
             ? "libvulkan_panvk_frist.so" : "libvulkan_panvk_faux.so");
    ec.clear();
    if (fs::is_regular_file(embedded, ec)) source = embedded;
    std::fprintf(stderr, "vc34: panvk embedded=%s found=%d\n",
                 embedded.string().c_str(), int(!source.empty()));
  }
  if (user_driver && source.empty()) {
    const char* preferred[] = {"libvulkan_freedreno.so",
        "vulkan.freedreno.so", "vulkan.adreno.so",
        "vulkan.powervr.so", "libvulkan_powervr.so"};
    const fs::path dirs[] = {driver_dir / options.vulkan_driver,
                             driver_dir / "imported", driver_dir,
                             fs::path(game_data)};
    for (const fs::path& dir : dirs) {
      for (const char* name : preferred) {
        ec.clear();
        if (fs::is_regular_file(dir / name, ec)) {
          source = dir / name;
          break;
        }
      }
      if (!source.empty()) break;
      ec.clear();
      for (const auto& entry : fs::directory_iterator(dir, ec)) {
        const std::string name = entry.path().filename().string();
        if (entry.is_regular_file(ec) &&
            entry.path().extension() == ".so" &&
            name != "libhardware.so") {
          const std::string kind = NachoRecognizeDriver(entry.path());
          if (kind.empty()) continue;
          if (options.vulkan_driver != "custom" &&
              kind != options.vulkan_driver && kind != "custom") continue;
          std::fprintf(stderr, "vc30: driver_recognized=%s file=%s\n",
                       kind.c_str(), entry.path().string().c_str());
          source = entry.path();
          break;
        }
      }
      if (!source.empty()) break;
    }
    if (source.empty()) {
      ec.clear();
      for (const auto& entry : fs::recursive_directory_iterator(driver_dir, ec)) {
        if (!entry.is_regular_file(ec) || entry.path().extension() != ".so") continue;
        const std::string kind = NachoRecognizeDriver(entry.path());
        if (kind.empty()) continue;
        if (options.vulkan_driver != "custom" && kind != options.vulkan_driver && kind != "custom") continue;
        std::fprintf(stderr, "vc30: driver_recognized=%s file=%s\n", kind.c_str(), entry.path().string().c_str());
        source = entry.path(); break;
      }
    }
    if (source.empty()) {
      return options.vulkan_driver +
             " requested but no user .so in " + driver_dir.string() +
             " (system fallback)";
    }
  } else if (mali) {
    // Exact name only: never stage vulkan.radeon.so (or any other
    // .so) as the Mali driver. A user-dropped newer MaliSX2 in
    // driver/ wins over the embedded one.
    ec.clear();
    if (fs::is_regular_file(driver_dir / "libvulkan_malisx2.so", ec)) {
      source = driver_dir / "libvulkan_malisx2.so";
    } else if (!lib_dir.empty()) {
      const fs::path embedded =
          fs::path(lib_dir) / "libvulkan_malisx2.so";
      ec.clear();
      if (fs::is_regular_file(embedded, ec)) {
        source = embedded;
      }
    }
    if (source.empty()) {
      return "mali requested but no libvulkan_malisx2.so in " +
             driver_dir.string() +
             " or embedded in the APK (system fallback)";
    }
  } else {
    // Search order: <game>/driver/ (canonical), then the game folder
    // root, then the sibling Doritos/Trials HD ports' driver folders
    // -- the zip/.so was already on the phone for Doritos and "not
    // found" here was a path problem, not a missing driver. The
    // launcher also copies/extracts into <game>/driver/ and shows
    // where it came from; this native fallback covers a launch that
    // skipped the launcher status.
    const fs::path search_dirs[] = {driver_dir, fs::path(game_data),
                                    fs::path("/sdcard/Doritos/driver"),
                                    fs::path("/sdcard/TrialsHD/driver")};
    // radv_new: embedded 1fb017b only, clean A/B vs cc87fdf --
    // a .so in driver/ must not hijack the new-driver test.
    for (const fs::path& dir : search_dirs) {
      if (radv_new) break;
      ec.clear();
      if (fs::is_regular_file(dir / "vulkan.radeon.so", ec)) {
        source = dir / "vulkan.radeon.so";
        break;
      }
      // Any other .so in the folder counts (renamed driver builds),
      // except the MaliSX2 driver and the libhardware stub, which
      // must never be staged as RADV now that both ship together.
      ec.clear();
      for (const auto& entry : fs::directory_iterator(dir, ec)) {
        const std::string name = entry.path().filename().string();
        if (entry.is_regular_file(ec) &&
            entry.path().extension() == ".so" &&
            name != "libvulkan_malisx2.so" &&
            name != "libhardware.so") {
          source = entry.path();
          break;
        }
      }
      if (!source.empty()) {
        break;
      }
    }
    if (source.empty() && !lib_dir.empty()) {
      // Alfa4: RADV Xclipse embedded in the APK (jniLibs), per the
      // professor's order to stuff the driver into the game itself.
      // A user-dropped zip/.so in driver/ still wins (newer builds).
      const fs::path embedded = fs::path(lib_dir) /
          (radv_new ? "libvulkan_radeon_new.so"
                    : "libvulkan_radeon.so");
      ec.clear();
      if (fs::is_regular_file(embedded, ec)) {
        source = embedded;
      }
    }
    if (source.empty()) {
      return "radv requested but no .so in " + driver_dir.string() +
             ", game folder, /sdcard/Doritos/driver, "
             "/sdcard/TrialsHD/driver or embedded (system fallback)";
    }
  }
  const char* internal = SDL_GetAndroidInternalStoragePath();
  if (!internal || !*internal) {
    return std::string(tag) +
           " requested but internal storage unavailable (system fallback)";
  }
  // Alfa4 RADV route: preload the stub libhardware.so shipped in the
  // APK (native library dir) with RTLD_GLOBAL. The driver's only
  // libhardware import is hw_get_module, which Mesa treats as
  // optional ("No gralloc hwmodule detected"); with the stub already
  // loaded, the driver's DT_NEEDED libhardware.so resolves by SONAME
  // and plain dlopen succeeds -- no linker namespace needed. The
  // namespace route in the SDK loader remains as fallback.
  // Alfa6: do NOT preload the stub here. Preloading it made plain
  // dlopen succeed and the namespace route (real gralloc) was never
  // tried; with the stub Mesa announced no Android surface. Hand
  // the stub path to the SDK loader, which tries namespace first
  // and preloads the stub only as fallback.
  // Alfa7 MaliSX2: no stub at all. Its DT_NEEDED is only
  // liblog/libm/libdl/libc (checked with readelf), so there is no
  // libhardware to resolve and handing the stub over could only
  // hide the real gralloc from it.
  std::string stub_status =
      (mali || user_driver)
          ? "no libhardware stub (namespace gralloc)"
          : "stub path handed to SDK (namespace first)";
  if (!mali && !user_driver && !lib_dir.empty()) {
    const std::string stub_path = lib_dir + "/libhardware.so";
    for (void* sym : NachoResolveAll("nacho_hardware_stub_path")) {
      std::snprintf(static_cast<char*>(sym), 512, "%s", stub_path.c_str());
    }
  }
  std::fprintf(stderr, "REHD_DRIVER: %s %s\n", tag, stub_status.c_str());
  const fs::path dest_dir = fs::path(internal) / "driver";
  fs::create_directories(dest_dir, ec);
  const fs::path dest = dest_dir / (panvk ? fs::path("libvulkan_panfrost.so") : source.filename());
  const auto source_size = fs::file_size(source, ec);
  ec.clear();
  const auto dest_size = fs::file_size(dest, ec);
  bool needs_copy = ec || dest_size != source_size;
  if (!needs_copy) {
    // Same size is not same driver (embedded vs a same-size newer
    // .so dropped in driver/, same filename): compare bytes so a
    // swapped driver is never silently kept stale in staging.
    FILE* a = std::fopen(source.c_str(), "rb");
    FILE* b = std::fopen(dest.c_str(), "rb");
    if (!a || !b) {
      needs_copy = true;
    } else {
      char buf_a[64 * 1024];
      char buf_b[64 * 1024];
      while (true) {
        const size_t na = std::fread(buf_a, 1, sizeof(buf_a), a);
        const size_t nb = std::fread(buf_b, 1, sizeof(buf_b), b);
        if (na != nb || std::memcmp(buf_a, buf_b, na) != 0) {
          needs_copy = true;
          break;
        }
        if (na == 0) break;
      }
    }
    if (a) std::fclose(a);
    if (b) std::fclose(b);
  }
  if (needs_copy) {
    ec.clear();
    if (!fs::copy_file(source, dest, fs::copy_options::overwrite_existing,
                       ec)) {
      return std::string(tag) +
             " copy to internal storage failed: " + ec.message() +
             " (system fallback)";
    }
  }
  ::chmod(dest.c_str(), 0755);
  const std::vector<void*> path_globals =
      NachoResolveAll("nacho_vulkan_driver_path");
  if (path_globals.empty()) {
    return std::string(tag) +
           " staged but SDK global missing (system fallback)";
  }
  for (void* sym : path_globals) {
    std::snprintf(static_cast<char*>(sym), 512, "%s", dest.c_str());
  }
  // Beta7: private loader + hook (driver_loader=0 keeps the old
  // direct-ICD route as rollback). Paths go to SDK globals; empty
  // loader path = SDK skips the loader route.
  std::string loader_status = "loader route off (driver_loader=0)";
  if (options.driver_loader) {
    const fs::path loader_dest = dest_dir / "libvulkan_nacho.so";
    const std::string hook_path =
        lib_dir.empty() ? std::string() : lib_dir + "/libvulkan_hook.so";
    ec.clear();
    if (!hook_path.empty() && fs::is_regular_file(hook_path, ec) &&
        NachoStagePrivateLoader(loader_dest)) {
      for (void* sym : NachoResolveAll("nacho_vulkan_loader_path")) {
        std::snprintf(static_cast<char*>(sym), 512, "%s",
                      loader_dest.c_str());
      }
      for (void* sym : NachoResolveAll("nacho_vulkan_hook_path")) {
        std::snprintf(static_cast<char*>(sym), 512, "%s",
                      hook_path.c_str());
      }
      loader_status = "private loader staged at " + loader_dest.string() +
                      " hook " + hook_path;
    } else {
      loader_status =
          "private loader staging failed (direct route fallback)";
    }
  }
  std::fprintf(stderr, "REHD_DRIVER: %s\n", loader_status.c_str());
  return std::string(tag) + " staged at " + dest.string() + " (from " +
         source.string() + ", " +
         std::to_string(path_globals.size()) + " copies written; " +
         stub_status + "; " + loader_status + ")";
}

void WriteRaw(int fd, const char* text) {
  if (fd < 0 || !text) {
    return;
  }
  const size_t len = std::strlen(text);
  ssize_t written = 0;
  while (static_cast<size_t>(written) < len) {
    const ssize_t n = ::write(fd, text + written, len - written);
    if (n <= 0) {
      return;
    }
    written += n;
  }
}

struct TraceState {
  int fd;
  int depth;
};

_Unwind_Reason_Code TraceFrame(struct _Unwind_Context* ctx, void* arg) {
  auto* state = static_cast<TraceState*>(arg);
  if (state->depth >= 40) {
    return _URC_END_OF_STACK;
  }
  const uintptr_t ip = _Unwind_GetIP(ctx);
  if (ip) {
    // Module + offset + nearest symbol, not just the raw address: a
    // bare 0x6eb6... cannot be symbolized offline without the load
    // base (the 2026-12-15 mission abort was exactly that dead end).
    // dladdr is not formally async-signal-safe, but in practice it
    // only walks the linker's already-loaded list; the raw address
    // is printed first either way.
    char line[512];
    Dl_info info {};
    if (dladdr(reinterpret_cast<void*>(ip), &info) && info.dli_fname) {
      const char* base = std::strrchr(info.dli_fname, '/');
      base = base ? base + 1 : info.dli_fname;
      const uintptr_t module_off =
          ip - reinterpret_cast<uintptr_t>(info.dli_fbase);
      const uintptr_t sym_off =
          info.dli_saddr
              ? ip - reinterpret_cast<uintptr_t>(info.dli_saddr)
              : 0;
      std::snprintf(line, sizeof(line), "  #%02d %p %s+0x%zx %s+0x%zx\n",
                    state->depth, reinterpret_cast<void*>(ip), base,
                    static_cast<size_t>(module_off),
                    info.dli_sname ? info.dli_sname : "?", 
                    static_cast<size_t>(sym_off));
    } else {
      std::snprintf(line, sizeof(line), "  #%02d %p ?\n", state->depth,
                    reinterpret_cast<void*>(ip));
    }
    WriteRaw(state->fd, line);
    ++state->depth;
  }
  return _URC_NO_REASON;
}

void CrashHandler(int sig) {
  int fd = g_crash_fd.load();
  if (fd < 0) {
    fd = ::open(g_crash_path, O_WRONLY | O_CREAT | O_APPEND, 0644);
  }
  char header[64];
  const int n = std::snprintf(header, sizeof(header),
                              "\n=== native crash, signal %d ===\n", sig);
  WriteRaw(fd, header);
  TraceState state{fd, 0};
  _Unwind_Backtrace(TraceFrame, &state);
  ::fsync(fd);
  if (fd >= 0 && fd != g_crash_fd.load()) {
    ::close(fd);
  }
  ::signal(sig, SIG_DFL);
  ::raise(sig);
}

// Give the crash handler its own stack on this thread, so even a host
  // stack overflow still writes a dump
// instead of double-faulting inside the handler. Guest threads get
// theirs from the SDK patch (NACHO_SIGALTSTACK in threading_posix.cpp).
void InstallAltStack() {
  stack_t alt{};
  alt.ss_size = 64 * 1024;
  alt.ss_sp = std::malloc(alt.ss_size);
  if (alt.ss_sp) {
    ::sigaltstack(&alt, nullptr);
  }
}

// Assert failures (rex_assert_fail), FatalError and std::terminate all
// print their message to stderr and abort; on Android stderr goes to
// logcat, which we never see, so the 2026-12-15 mission abort arrived
// as a bare signal 6. Redirect stderr to a file in the game folder
// and name uncaught exceptions in the crash file before aborting.
void TerminateHandler() {
  int fd = g_crash_fd.load();
  if (fd < 0) {
    fd = ::open(g_crash_path, O_WRONLY | O_CREAT | O_APPEND, 0644);
  }
  WriteRaw(fd, "\n=== std::terminate");
  if (std::exception_ptr eptr = std::current_exception()) {
    try {
      std::rethrow_exception(eptr);
    } catch (const std::exception& e) {
      WriteRaw(fd, ": ");
      WriteRaw(fd, typeid(e).name());
      WriteRaw(fd, ": ");
      WriteRaw(fd, e.what());
    } catch (...) {
      WriteRaw(fd, ": unknown exception");
    }
  }
  WriteRaw(fd, " ===\n");
  if (fd >= 0) {
    ::fsync(fd);
  }
  std::abort();  // CrashHandler writes the backtrace.
}

void RedirectStderrToGameDir(const std::string& game_dir) {
  const std::string path = game_dir + "/rehd-log.txt";  // single log file
  const int fd = ::open(path.c_str(), O_WRONLY | O_CREAT | O_APPEND, 0644);
  if (fd >= 0) {
    ::dup2(fd, STDERR_FILENO);
    if (fd > STDERR_FILENO) {
      ::close(fd);
    }
    std::setvbuf(stderr, nullptr, _IONBF, 0);
  }
  std::set_terminate(TerminateHandler);
}

void InstallCrashHandler() {
  InstallAltStack();
  struct sigaction action {};
  action.sa_handler = CrashHandler;
  action.sa_flags = SA_RESETHAND | SA_ONSTACK;
  sigemptyset(&action.sa_mask);
  for (const int sig : {SIGSEGV, SIGABRT, SIGILL, SIGFPE, SIGBUS, SIGTRAP}) {
    ::sigaction(sig, &action, nullptr);
  }
}

// Per-thread CPU snapshot from /proc/self/task/*/stat (utime+stime
// ticks + comm). The 60 fps mission burns ~390% total; without this
// the heat hunt is guessing which of the ~64 threads spin.
struct ThreadCpu {
  std::string name;
  unsigned long long ticks = 0;
};
std::map<int, ThreadCpu> ReadThreadCpu() {
  std::map<int, ThreadCpu> out;
  namespace fs = std::filesystem;
  std::error_code ec;
  for (const auto& entry : fs::directory_iterator("/proc/self/task", ec)) {
    const std::string tid_str = entry.path().filename().string();
    char* end = nullptr;
    const long tid = std::strtol(tid_str.c_str(), &end, 10);
    if (!end || *end) continue;
    FILE* f = std::fopen((entry.path() / "stat").c_str(), "r");
    if (!f) continue;
    char buf[1024];
    const size_t n = std::fread(buf, 1, sizeof(buf) - 1, f);
    std::fclose(f);
    if (!n) continue;
    buf[n] = 0;
    const char* open = std::strchr(buf, '(');
    const char* close = std::strrchr(buf, ')');
    if (!open || !close || close < open) continue;
    ThreadCpu tc;
    tc.name.assign(open + 1, close);
    // Tokens after comm start at field 3 (state); utime=14, stime=15.
    const char* p = close + 1;
    unsigned long long fields[13] = {};
    bool ok = true;
    for (int i = 0; i < 13; ++i) {
      while (*p == ' ') ++p;
      if (i == 0) {  // state char
        if (!*p) { ok = false; break; }
        ++p;
        continue;
      }
      char* e = nullptr;
      fields[i] = std::strtoull(p, &e, 10);
      if (e == p) { ok = false; break; }
      p = e;
    }
    if (!ok) continue;
    tc.ticks = fields[11] + fields[12];
    out[static_cast<int>(tid)] = std::move(tc);
  }
  return out;
}

// The SDK installs its own SIGSEGV/SIGILL handler for guest faults after
// JNI_OnLoad, replacing ours. Reclaim the signals it does not own, and
// leave an atexit marker so a clean exit is distinguishable from a kill.
void InstallLateDiagnostics() {
  InstallAltStack();
  struct sigaction action {};
  action.sa_handler = CrashHandler;
  action.sa_flags = SA_RESETHAND | SA_ONSTACK;
  sigemptyset(&action.sa_mask);
  for (const int sig : {SIGABRT, SIGFPE, SIGBUS, SIGTERM, SIGTRAP}) {
    ::sigaction(sig, &action, nullptr);
  }
  std::atexit([]() {
    int fd = g_crash_fd.load();
    if (fd >= 0) {
      const char msg[] = "\n=== atexit: clean native exit ===\n";
      ssize_t unused = ::write(fd, msg, sizeof(msg) - 1);
      (void)unused;
      ::fsync(fd);
    }
  });
  // Performance summary every 10 s (was: 1 s heartbeat + forced flush,
  // which kept the storage busy for the whole session). FPS comes from
  // the same present counter the overlay reads; no FlushLogging here,
  // the log_flush_interval cvar batches the writes.
  std::thread([]() {
    // Counters are summed across every library copy that defines
    // them (rexui OBJECT lib is linked twice; see NachoResolveAll).
    auto hist_bucket = [](int b) {
      unsigned long long total = 0;
      for (void* sym : NachoResolveAll("nacho_frame_hist")) {
        total += static_cast<std::atomic<unsigned long long>*>(sym)[b]
                     .load(std::memory_order_relaxed);
      }
      return total;
    };
    unsigned long long last_hist[12] = {};  // raid0152
    for (int b = 0; b < 12; ++b) last_hist[b] = hist_bucket(b);
    unsigned long long last_sum = NachoCounterSum("nacho_frame_sum_ns");
    unsigned long long last_frames = NachoCounterSum("nacho_present_count");
    unsigned long long last_generated =
        NachoCounterSum("nacho_generated_count");
    unsigned long long last_stat[220] = {};  // NACHO_FRENTE_C
    const char* const names29[] = {"vc29_copies","vc29_blocks","vc29_texels",
                                 "vc29_replace","vc29_handoff_ns","vc29_tiles","vc29_full"};
    unsigned long long prev29[7]{};
    const char* mode29 = std::getenv("REHD_VC29");
    const bool monitor29 = mode29 && *mode29 != '0';
    const bool half29 = monitor29 && *mode29 == '1';
    const char* const names28[] = {"vc28_guest", "vc28_empty", "vc28_draw",
        "vc28_dump", "vc28_reuse", "vc28_direct", "vc28_mirror", "vc28_subset"};
    unsigned long long prev28[8]{};
    const char* req28 = std::getenv("REHD_VC28");
    const bool monitor28 = req28 && req28[0] == '1';
    const char* stat_names[220] = {  // NACHO_FRENTE_C
        "nacho_stat_draws",      "nacho_stat_reg_writes",
        "nacho_stat_const_written", "nacho_stat_const_skipped",
        "nacho_stage_draw_ns",   "nacho_stage_bind_ns",
        "nacho_stage_fence_ns",  "nacho_stage_cp_ns",
        "nacho_stage_pace_ns", "nacho_stat_submissions",
        "nacho_stat_render_passes", "nacho_stat_barriers",
        "nacho_stat_upload_bytes", "nacho_stat_video_uploads",
        "nacho_stat_pipeline_wait_ns", "nacho_stat_stale_faults",
        "nacho_stat_pass_begins", "nacho_stat_pass_switch_ends",
        "nacho_stat_barrier_items", "nacho_stat_barrier_groups_merged",
        "nacho_stat_barriers_skipped_equal", "nacho_stat_upload_batches",
        "nacho_stat_texture_loads", "nacho_stat_scratch_barrier_skipped",
        "nacho_stat_shared_barrier_narrowed",
        // NACHO_ALFA8
        "nacho_stat_splits_avoided", "nacho_stat_guest_begins",
        "nacho_stat_transfer_begins", "nacho_stat_draws_vertex_upload",
        "nacho_stat_transfer_area_px", "nacho_stat_transfer_full_px",
        // NACHO_ALFA8B
        "nacho_stat_tex_watch_cpu", "nacho_stat_tex_watch_gpu",
        "nacho_stat_tex_miss",
        // NACHO_ALFA9: timer spin + resolve histogram + direct
        // RT->texture resolve hits/fallback reasons.
        "nacho_timer_wait_iters", "nacho_stat_resolves",
        "nacho_stat_res_color", "nacho_stat_res_depth",
        "nacho_stat_res_msaa2", "nacho_stat_res_msaa4",
        "nacho_stat_res_expbias", "nacho_stat_res_swap",
        "nacho_stat_res_array", "nacho_stat_res_partial",
        "nacho_stat_res_dest_8888", "nacho_stat_res_dest_float",
        "nacho_stat_res_dest_other", "nacho_stat_direct_attempt",
        "nacho_stat_direct_success", "nacho_stat_direct_fallback",
        "nacho_stat_direct_tex_hit", "nacho_stat_direct_tex_px",
        "nacho_stat_direct_tex_exempt", "nacho_stat_dtex_fb_depth",
        "nacho_stat_dtex_fb_scaled", "nacho_stat_dtex_fb_msaa",
        "nacho_stat_dtex_fb_expbias", "nacho_stat_dtex_fb_swap",
        "nacho_stat_dtex_fb_array", "nacho_stat_dtex_fb_endian",
        "nacho_stat_dtex_fb_number", "nacho_stat_dtex_fb_format",
        "nacho_stat_dtex_fb_no_tex", "nacho_stat_dtex_fb_ambiguous",
        "nacho_stat_dtex_fb_tex_key", "nacho_stat_dtex_fb_outdated",
        "nacho_stat_dtex_fb_rt", "nacho_stat_dtex_fb_host_fmt",
        // NACHO_ALFA10: compute direct resolve + RT pair histogram.
        "nacho_stat_dtex_compute_hit", "nacho_stat_dtex_fb_storage",
        "nacho_stat_dtex_pair_gamma", "nacho_stat_dtex_pair_2101010",
        "nacho_stat_dtex_pair_8888", "nacho_stat_dtex_pair_float",
        "nacho_stat_dtex_pair_other",
        // NACHO_ALFA12: pacing misses + fb_no_tex split + flush
        // fusion proof.
        "nacho_stat_pace_miss", "nacho_stat_dtex_fb_notex_unaligned",
        "nacho_stat_dtex_fb_notex_px", "nacho_stat_flush_fused",
        // NACHO_ALFA13: mirror skip + poison readers.
        "nacho_stat_skip_mirror_direct", "nacho_stat_skip_mirror_notex",
        "nacho_stat_skip_mirror_reject", "nacho_stat_poison_read_tex",
        "nacho_stat_poison_read_vfetch",
        // NACHO_BETA1: P1 no-flush, P2 general skip + overlap
        // index, P3 RequestRanges fast-path, stage sub-timers,
        // transfer->guest fusion eligibility.
        "nacho_stat_resolve_skip_noflush",
        "nacho_stat_resolve_pass_was_open",
        "nacho_stat_skip_mirror_general", "nacho_stat_overlap_queries",
        "nacho_stat_overlap_rebuilds", "nacho_stat_reqranges_fast_hit",
        "nacho_stat_reqranges_fast_miss", "nacho_stage_reqranges_ns",
        "nacho_stage_overlap_ns", "nacho_stage_transfer_ns",
        "nacho_stage_texload_ns", "nacho_stage_resolve_ns",
        "nacho_stat_fuse_eligible", "nacho_stat_fuse_already",
        "nacho_stat_fuse_block_fb", "nacho_stat_fuse_block_pass",
        "nacho_stat_fuse_block_barrier",
        // NACHO_BETA2: skip_mirror_reject reasons.
        "nacho_stat_reject_direct_multicand",
        "nacho_stat_reject_direct_overlap",
        "nacho_stat_reject_direct_extent",
        "nacho_stat_reject_general_overlap",
        "nacho_stat_reject_general_unseen",
        // NACHO_BETA2: GPU timestamp totals.
        "nacho_gpu_ns_sum", "nacho_gpu_samples",
        // NACHO_BETA3
        "nacho_stat_passgpu_guest_ns", "nacho_stat_passgpu_transfer_ns",
        "nacho_stat_passgpu_other_ns", "nacho_stat_fuse_full_area_hits",
        "nacho_stat_dontcare_hits", "nacho_stat_shared_read_read_skips",
        "nacho_stat_resolve_kpx", "nacho_stat_texlow_applied",
        "nacho_stat_texlow_bytes_saved", "nacho_stat_texlow_skip_format",
        "nacho_stat_texlow_skip_other",
        // NACHO_BETA4
        "nacho_stat_tight_hits", "nacho_stat_tight_fallback",
        "nacho_stat_tight_area_px", "nacho_stat_tight_full_px",
        "nacho_stat_passgpu_sampled_submits",
        "nacho_stat_passgpu_total_submits",
        // NACHO_BETA6: cache dump, pipelines, io, empty pass, input.
        "nacho_stat_cache_dump_req", "nacho_stat_cache_dump_done",
        "nacho_stat_cache_dump_coalesced",
        "nacho_stat_pipe_created_runtime",
        "nacho_stat_pipe_created_precompile", "nacho_stat_io_open",
        "nacho_stat_io_reads", "nacho_stat_io_read_ns",
        "nacho_stat_io_open_ns", "nacho_stat_io_slow",
        "nacho_stat_pass_empty_guest",
        "nacho_stat_input_lat_samples", "nacho_stat_input_lat_ns_sum",
        // NACHO_BETA7: barrier overlap merge + fuse nivel 2.
        "nacho_stat_barrier_merge_buffer_overlap",
        "nacho_stat_barrier_merge_image_chain",
        "nacho_stat_barrier_merge_image_union",
        "nacho_stat_barrier_splits_current",
        "nacho_stat_fuse_l2_hits_depth", "nacho_stat_fuse_l2_hits_color",
        "nacho_stat_fuse_l2_hit_kpx", "nacho_stat_fuse_l2_survived",
        "nacho_stat_fuse_l2_closed_before_guest",
        "nacho_stat_fuse_l2_block_format",
        "nacho_stat_fuse_l2_block_source",
        "nacho_stat_fuse_l2_block_pitch",
        "nacho_stat_fuse_l2_block_msaa",
        "nacho_stat_fuse_l2_block_occlusion",
        "nacho_stat_fuse_l2_block_no_dynamic",
        "nacho_stat_fuse_l2_block_not_in_guest",
        // NACHO_BETA8: fuse coverage + input stages/per-source.
        "nacho_stat_fuse_l2_eval_dests",
        "nacho_stat_fuse_l2_eval_transfers",
        "nacho_stat_fuse_l2_eligible",
        "nacho_stat_fuse_l2_no_ctx_dests",
        "nacho_stat_fuse_l2_clear_dests",
        "nacho_stat_fuse_l2_block_flag",
        "nacho_stat_input_stamp_touch", "nacho_stat_input_stamp_sdl",
        "nacho_stat_input_getstate_calls",
        "nacho_stat_input_packet_changes",
        "nacho_stat_input_consumed_writes",
        "nacho_stat_input_present_seen",
        "nacho_stat_input_lat_samples_touch",
        "nacho_stat_input_lat_ns_touch",
        "nacho_stat_input_lat_samples_sdl",
        "nacho_stat_input_lat_ns_sdl",
        // NACHO_BETA12: lazy fused begin + guest coalesce.
        "nacho_stat_b12_lazy_saved", "nacho_stat_b12_coalesce_saved",
        "nacho_stat_b12_close_attach", "nacho_stat_b12_close_force",
        "nacho_stat_b12_close_classic",
        "nacho_stat_b12_inpass_barriers",
        // NACHO_BETA13: strict gate, pre-update flush, dump, gov.
        "nacho_stat_b13_pend_buf", "nacho_stat_b13_pend_img_layout",
        "nacho_stat_b13_pend_stage_nongfx", "nacho_stat_b13_pend_fb_src",
        "nacho_stat_b13_preupdate_flush", "nacho_stat_b13_strict_close",
        "nacho_stat_b13_dump_skipped", "nacho_stat_b13_gov_n1",
        "nacho_stat_b13_gov_n2plus", "nacho_stat_b13_gov_contained",
        "nacho_stat_b13_gov_partial", "nacho_stat_b13_gov_mip",
        // NACHO_BETA0151: Raid resolve fix counters.
        "nacho_stat_b0151_notex_partial_mirror",
        "nacho_stat_b0151_dump_kept",
        // NACHO_FLUIDEZ: passgpu light + barrier current scan.
        "nacho_stat_fluidez_passgpu_log_skipped",
        "nacho_stat_fluidez_barrier_scan_skipped",
        // NACHO_BETA0152: deferred pipeline cache dump.
        "nacho_stat_b0152_cache_dump_deferred",
        // NACHO_BETA0153: textura minima (2 mips).
        "nacho_stat_texlow2_applied",
        // NACHO_FRENTE_C: split transfer/other + dontcare fc.
        "nacho_stat_passgpu_transfer_depth_ns",
        "nacho_stat_passgpu_transfer_color_ns",
        "nacho_stat_passgpu_other_dispatch_ns",
        "nacho_stat_transfer_dontcare_fullcover",
        "nacho_stat_passgpu_agg_skipped",
        // NACHO_DOWNSCALE34
        "nacho_stat_downscale_direct_hit",
        "nacho_stat_downscale_direct_fallback",
        "nacho_stat_downscale_mirror_forced",
        "nacho_stat_downscale_64bpp4x_swap",
        "nacho_stat_downscale_direct_emit_fail",
        // NACHO_POS1_COALESCE
        "nacho_stat_pos1_coal_merged", "nacho_stat_pos1_coal_dedup",
        "nacho_stat_pos1_coal_chain",
        // NACHO_POST10 goverlap subclass probe/skip.
        "nacho_stat_gov2_miponly", "nacho_stat_gov2_scaledonly", "nacho_stat_gov2_lowmipbase", "nacho_stat_gov2_deadonly", "nacho_stat_gov2_n1basecont", "nacho_stat_gov2_n1mipcont", "nacho_stat_gov2_samebase", "nacho_stat_gov2_allold", "nacho_stat_gov2_alloutdated", "nacho_stat_gov2_skip_dead",
        // NACHO_POS2 barrier item subsume/noop probe.
        "nacho_stat_pos2_subsume_cand", "nacho_stat_pos2_noop_cand",
        "nacho_stat_barrier_q_cross"};
    for (int s = 0; s < 220; ++s) last_stat[s] = NachoCounterSum(stat_names[s]);  // NACHO_BETA8
    std::map<int, ThreadCpu> last_threads = ReadThreadCpu();
    const long clk_tck = sysconf(_SC_CLK_TCK);
    double last_cpu_s = -1.0;
    {
      struct rusage ru {};
      if (getrusage(RUSAGE_SELF, &ru) == 0) {
        last_cpu_s = ru.ru_utime.tv_sec + ru.ru_utime.tv_usec / 1e6 +
                     ru.ru_stime.tv_sec + ru.ru_stime.tv_usec / 1e6;
      }
    }
    for (int i = 1;; ++i) {
      // NACHO_FRENTE_C: clock GPU amostrado 2x/s na janela de
      // 10 s (min/avg/max), nao so foto no fim da janela.
      long gpu_clock_min = -1, gpu_clock_max = -1;
      long long gpu_clock_sum = 0;
      int gpu_clock_n = 0;
      for (int k = 0; k < 20; ++k) {
        std::this_thread::sleep_for(std::chrono::milliseconds(500));
        const char* paths[] = {
            "/sys/kernel/gpu/gpu_clock",
            "/sys/class/misc/mali0/device/clock",
            "/sys/devices/platform/17000000.mali/devfreq/17000000.mali/cur_freq",
        };
        for (const char* path : paths) {
          long v = -1;
          if (FILE* f = std::fopen(path, "r")) {
            if (std::fscanf(f, "%ld", &v) == 1 && v > 0) {
              if (gpu_clock_min < 0 || v < gpu_clock_min) gpu_clock_min = v;
              if (v > gpu_clock_max) gpu_clock_max = v;
              gpu_clock_sum += v;
              ++gpu_clock_n;
              std::fclose(f);
              break;
            }
            std::fclose(f);
          }
        }
      }
      const long gpu_clock_avg =
          gpu_clock_n ? long(gpu_clock_sum / gpu_clock_n) : -1;
      long rss_kb = -1;
      long threads = -1;
      long rss_anon_kb = -1, rss_file_kb = -1, vmswap_kb = -1;  // beta3
      if (FILE* f = std::fopen("/proc/self/status", "r")) {
        char line[256];
        while (std::fgets(line, sizeof(line), f)) {
          std::sscanf(line, "VmRSS: %ld kB", &rss_kb);
          std::sscanf(line, "Threads: %ld", &threads);
          std::sscanf(line, "RssAnon: %ld kB", &rss_anon_kb);
          std::sscanf(line, "RssFile: %ld kB", &rss_file_kb);
          std::sscanf(line, "VmSwap: %ld kB", &vmswap_kb);
        }
        std::fclose(f);
      }
      // beta4: pressao de memoria (PSI), major faults, corrente
      // da bateria e clock GPU via sysfs (pode negar: -1).
      static long long last_psi_some_us = -1;
      static long last_majflt = -1;
      long long psi_some_us = -1;
      if (FILE* f = std::fopen("/proc/pressure/memory", "r")) {
        char line[256];
        while (std::fgets(line, sizeof(line), f)) {
          long long total = -1;
          if (std::sscanf(line, "some avg10=%*f avg60=%*f avg300=%*f total=%lld",
                          &total) == 1) {
            psi_some_us = total;
          }
        }
        std::fclose(f);
      }
      long majflt = -1;
      if (FILE* f = std::fopen("/proc/self/stat", "r")) {
        char buf[1024];
        if (std::fgets(buf, sizeof(buf), f)) {
          // field 12 = majflt; comm may contain spaces/parens
          char* rp = std::strrchr(buf, ')');
          if (rp) {
            long vals[10] = {0};
            std::sscanf(rp + 2, "%*c %ld %ld %ld %ld %ld %ld %ld %ld %ld %ld",
                        &vals[0], &vals[1], &vals[2], &vals[3], &vals[4],
                        &vals[5], &vals[6], &vals[7], &vals[8], &vals[9]);
            majflt = vals[9];
          }
        }
        std::fclose(f);
      }
      const long long psi_delta_us =
          (psi_some_us >= 0 && last_psi_some_us >= 0)
              ? psi_some_us - last_psi_some_us : -1;
      const long majflt_delta =
          (majflt >= 0 && last_majflt >= 0) ? majflt - last_majflt : -1;
      last_psi_some_us = psi_some_us;
      last_majflt = majflt;
      long batt_ua = 0;
      bool batt_ua_ok = false;
      if (FILE* f = std::fopen(
              "/sys/class/power_supply/battery/current_now", "r")) {
        batt_ua_ok = std::fscanf(f, "%ld", &batt_ua) == 1;
        std::fclose(f);
      }
      long gpu_clock = -1;
      {
        const char* paths[] = {
            "/sys/kernel/gpu/gpu_clock",
            "/sys/class/misc/mali0/device/clock",
            "/sys/devices/platform/17000000.mali/devfreq/17000000.mali/cur_freq",
        };
        for (const char* path : paths) {
          if (FILE* f = std::fopen(path, "r")) {
            if (std::fscanf(f, "%ld", &gpu_clock) == 1) {
              std::fclose(f);
              break;
            }
            std::fclose(f);
          }
        }
      }
      long pss_kb = -1, swap_pss_kb = -1;  // beta3 smaps_rollup
      if (FILE* f = std::fopen("/proc/self/smaps_rollup", "r")) {
        char line[256];
        while (std::fgets(line, sizeof(line), f)) {
          std::sscanf(line, "Pss: %ld kB", &pss_kb);
          std::sscanf(line, "SwapPss: %ld kB", &swap_pss_kb);
        }
        std::fclose(f);
      }
      double cpu_pct = -1.0;
      {
        struct rusage ru {};
        if (getrusage(RUSAGE_SELF, &ru) == 0) {
          const double cpu_s =
              ru.ru_utime.tv_sec + ru.ru_utime.tv_usec / 1e6 +
              ru.ru_stime.tv_sec + ru.ru_stime.tv_usec / 1e6;
          if (last_cpu_s >= 0.0) cpu_pct = (cpu_s - last_cpu_s) * 10.0;
          last_cpu_s = cpu_s;
        }
      }
      const unsigned long long frames =
          NachoCounterSum("nacho_present_count");
      const unsigned long long gen_frames =
          NachoCounterSum("nacho_generated_count");
      const double gen_fps =
          static_cast<double>(gen_frames - last_generated) / 10.0;
      const double fps = static_cast<double>(
                             (frames - last_frames) -
                             (gen_frames - last_generated)) /
                         10.0;
      last_frames = frames;
      last_generated = gen_frames;
      double ft_avg = -1.0;
      double ft_max = -1.0;
      long ft_p50 = -1, ft_p95 = -1, ft_p99 = -1;
      unsigned long long over25 = 0, over33 = 0;
      {
        static constexpr long kBucketMs[12] = {17, 20, 25, 29, 33, 37,
                                              42, 50, 66, 100, 200, 999};  // raid0152
        unsigned long long delta_hist[12];
        unsigned long long total = 0;
        for (int b = 0; b < 12; ++b) {
          const unsigned long long cur = hist_bucket(b);
          delta_hist[b] = cur - last_hist[b];
          last_hist[b] = cur;
          total += delta_hist[b];
        }
        const unsigned long long sum =
            NachoCounterSum("nacho_frame_sum_ns");
        if (total > 0) {
          ft_avg = static_cast<double>(sum - last_sum) / 1e6 /
                   static_cast<double>(total);
          auto percentile = [&](double q) {
            const unsigned long long target =
                static_cast<unsigned long long>(total * q) + 1;
            unsigned long long acc = 0;
            for (int b = 0; b < 12; ++b) {
              acc += delta_hist[b];
              if (acc >= target) return kBucketMs[b];
            }
            return kBucketMs[11];
          };
          ft_p50 = percentile(0.50);
          ft_p95 = percentile(0.95);
          ft_p99 = percentile(0.99);
          over25 = 0; over33 = 0;  // raid0152: >25 = buckets 3+, >33 = 5+
          for (int b = 3; b < 12; ++b) over25 += delta_hist[b];
          for (int b = 5; b < 12; ++b) over33 += delta_hist[b];
        }
        last_sum = sum;
        unsigned long long max_ns = 0;
        for (void* sym : NachoResolveAll("nacho_frame_max_ns")) {
          const unsigned long long v =
              static_cast<std::atomic<unsigned long long>*>(sym)->exchange(
                  0, std::memory_order_relaxed);
          if (v > max_ns) max_ns = v;
        }
        ft_max = static_cast<double>(max_ns) / 1e6;
      }
      // Renderer counters + stage timers: draws/regw/const per s and
      // ms of wall time per second spent in IssueDraw, UpdateBindings,
      // fence waits and the whole CP execute loop. cp_ms near 1000 =
      // command processor saturated; fence_ms high = GPU/sync bound;
      // both low with low fps = guest CPU bound.
      double stat_rate[220];  // NACHO_FRENTE_C
      for (int s = 0; s < 220; ++s) {
        if (!NachoCounterExists(stat_names[s])) {
          stat_rate[s] = -1.0;
          continue;
        }
        const unsigned long long cur = NachoCounterSum(stat_names[s]);
        stat_rate[s] = static_cast<double>(cur - last_stat[s]) / 10.0;
        last_stat[s] = cur;
      }
      // Hottest threads this window (name:pct of one core).
      std::string hot;
      {
        std::map<int, ThreadCpu> now_threads = ReadThreadCpu();
        std::vector<std::tuple<double, std::string, int>> ranked;  // NACHO_ALFA8B tid
        for (const auto& [tid, tc] : now_threads) {
          auto it = last_threads.find(tid);
          if (it == last_threads.end() || clk_tck <= 0) continue;
          const double pct =
              static_cast<double>(tc.ticks - it->second.ticks) * 10.0 /
              static_cast<double>(clk_tck);
          if (pct >= 5.0) ranked.emplace_back(pct, tc.name, tid);  // NACHO_ALFA8B
        }
        std::sort(ranked.begin(), ranked.end(),
                  [](const auto& a, const auto& b) {
                    return std::get<0>(a) > std::get<0>(b);
                  });  // NACHO_ALFA8B
        for (size_t k = 0; k < ranked.size() && k < 6; ++k) {
          char piece[64];
          std::snprintf(piece, sizeof(piece), "%s%s(%d):%.0f%%",
                        k ? "," : "", std::get<1>(ranked[k]).c_str(),
                        std::get<2>(ranked[k]), std::get<0>(ranked[k]));  // NACHO_ALFA8B
          hot += piece;
        }
        if (hot.empty()) hot = "-";
        last_threads = std::move(now_threads);
      }
      // NACHO_BETA2: GPU time per frame (timestamp queries),
      // present-interval p50/p95, effective driver.
      double gpu_ms_frame = -1.0, gpu_ms_sub = -1.0, gpu_ms_max = -1.0;
      if (stat_rate[106] >= 0 && stat_rate[107] > 0) {
        gpu_ms_sub = stat_rate[106] / 1e6 / stat_rate[107];
        if (fps > 0) gpu_ms_frame = stat_rate[106] / 1e6 / fps;
      }
      {
        unsigned long long mx = 0;
        for (void* sym : NachoResolveAll("nacho_gpu_ns_max")) {
          const unsigned long long v =
              static_cast<std::atomic<unsigned long long>*>(sym)->exchange(
                  0, std::memory_order_relaxed);
          if (v > mx) mx = v;
        }
        if (mx) gpu_ms_max = static_cast<double>(mx) / 1e6;
      }
      int pi_p50 = -1, pi_p95 = -1;
      {
        static unsigned long long last_pi[16] = {};
        static const int kPiEdges[16] = {17, 20, 25, 29, 31, 33, 35, 40,
                                         45, 50, 60, 75, 100, 150, 250, 999};
        unsigned long long delta[16] = {};
        unsigned long long total = 0;
        for (void* sym : NachoResolveAll("nacho_present_hist")) {
          for (int b = 0; b < 16; ++b) {
            delta[b] += static_cast<std::atomic<unsigned long long>*>(sym)[b]
                            .load(std::memory_order_relaxed);
          }
        }
        for (int b = 0; b < 16; ++b) {
          const unsigned long long d = delta[b] - last_pi[b];
          last_pi[b] = delta[b];
          delta[b] = d;
          total += d;
        }
        if (total > 0) {
          unsigned long long acc = 0;
          for (int b = 0; b < 16; ++b) {
            acc += delta[b];
            if (pi_p50 < 0 && acc * 100 >= total * 50) pi_p50 = kPiEdges[b];
            if (pi_p95 < 0 && acc * 100 >= total * 95) pi_p95 = kPiEdges[b];
          }
        }
      }
      std::string driver_eff = "unknown";
      for (void* sym : NachoResolveAll("nacho_driver_effective")) {
        const char* s = static_cast<const char*>(sym);
        if (s[0] && std::strcmp(s, "unknown") != 0) {
          driver_eff = s;
          break;
        }
        if (s[0]) driver_eff = s;
      }
      // NACHO_BETA6/BETA8: input latency p50/p95 (ms buckets),
      // overall + per source (touch vs SDL pad), + dump max.
      int input_lat_p50 = -1, input_lat_p95 = -1;
      int input_lat_touch_p50 = -1, input_lat_touch_p95 = -1;
      int input_lat_sdl_p50 = -1, input_lat_sdl_p95 = -1;
      {
        static const int kIlEdges[8] = {8, 16, 25, 33, 50, 66, 100, 999};
        auto nacho_il_percentiles = [&](const char* hist_name,
                                        unsigned long long* last_il,
                                        int* p50, int* p95) {
          unsigned long long delta[8] = {};
          unsigned long long total = 0;
          for (void* sym : NachoResolveAll(hist_name)) {
            for (int b = 0; b < 8; ++b) {
              delta[b] +=
                  static_cast<std::atomic<unsigned long long>*>(sym)[b]
                      .load(std::memory_order_relaxed);
            }
          }
          for (int b = 0; b < 8; ++b) {
            const unsigned long long d = delta[b] - last_il[b];
            last_il[b] = delta[b];
            delta[b] = d;
            total += d;
          }
          if (total > 0) {
            unsigned long long acc = 0;
            for (int b = 0; b < 8; ++b) {
              acc += delta[b];
              if (*p50 < 0 && acc * 100 >= total * 50)
                *p50 = kIlEdges[b];
              if (*p95 < 0 && acc * 100 >= total * 95)
                *p95 = kIlEdges[b];
            }
          }
        };
        static unsigned long long last_il[8] = {};
        static unsigned long long last_il_touch[8] = {};
        static unsigned long long last_il_sdl[8] = {};
        nacho_il_percentiles("nacho_input_lat_hist", last_il,
                             &input_lat_p50, &input_lat_p95);
        nacho_il_percentiles("nacho_input_lat_hist_touch",
                             last_il_touch, &input_lat_touch_p50,
                             &input_lat_touch_p95);
        nacho_il_percentiles("nacho_input_lat_hist_sdl", last_il_sdl,
                             &input_lat_sdl_p50, &input_lat_sdl_p95);
      }
      unsigned long long cache_dump_ms_max = 0;
      for (void* sym : NachoResolveAll("nacho_cache_dump_ms_max")) {
        const unsigned long long v =
            static_cast<std::atomic<unsigned long long>*>(sym)->exchange(
                0, std::memory_order_relaxed);
        if (v > cache_dump_ms_max) cache_dump_ms_max = v;
      }
      if (monitor28) {
        double n28[8]{};
        for (int k = 0; k != 8; ++k) {
          const auto value = NachoCounterSum(names28[k]);
          n28[k] = value >= prev28[k] ? double(value - prev28[k]) : -1.0;
          prev28[k] = value;
        }
        unsigned long long peak28 = 0;
        for (void* ptr : NachoResolveAll("vc28_peak")) {
          const auto v = static_cast<std::atomic<unsigned long long>*>(ptr)
                             ->exchange(0, std::memory_order_relaxed);
          if (v > peak28) peak28 = v;
        }
        if (n28[0] > 0) {
          const auto per28 = [&](int k, double count) {
            return count > 0 && stat_rate[k] >= 0 ? stat_rate[k] * 10.0 / count : -1.0;
          };
          const double shown28 = fps * 10.0;
          const double g28 = n28[0];
          if (monitor29) {
            double z29[7]{};
            for (int k = 0; k < 7; ++k) {
              const auto value = NachoCounterSum(names29[k]);
              z29[k] = !NachoCounterExists(names29[k]) || value < prev29[k] ?
                  -1.0 : double(value-prev29[k]);
              prev29[k] = value;
            }
            const auto by29 = [](double n, double d) {
              return d > 0 && n >= 0 ? n/d : -1.0;
            };
            REXLOG_INFO("vc29: t={}s guest={:.0f} presented={:.0f} ratio={:.3f} "
                "exec/g={:.2f} exec/frame={:.2f} barriers/g={:.2f} draws_vk/g={:.2f} "
                "submits/g={:.2f} inflight_max={} gpu_ms_guest={:.2f} gpu_ms_frame={:.2f} "
                "reuse_saved={:.0f} reuse_pixels={:.0f} empty_saved={:.0f} dump_hits={:.0f} "
                "half_blocks4x4={:.0f} half_fetch_delta={:.0f} replaced={:.0f} handoff_ms_window={:.2f} "
                "tiles_saved={:.0f} full_saved={:.0f} upload_kb/g={:.2f} texloads/g={:.2f}",
                i*10, g28, shown28, shown28/g28, by29(z29[0],g28), by29(z29[0],shown28),
                per28(11,g28), n28[2]/g28, per28(9,g28), peak28,
                stat_rate[107]>0 && stat_rate[106]>=0 ? per28(106,g28)/1e6 : -1.0,
                gpu_ms_frame, n28[4], z29[2], n28[1], n28[7], z29[1],
                half29 && z29[1]>=0 ? z29[1]*5 : 0.0, z29[3], by29(z29[4],1e6),
                z29[5], z29[6], per28(12,g28)/1024.0, per28(22,g28));
          }
          REXLOG_INFO("vc28: t={}s guest={:.0f} presented={:.0f} inflight_max={} "
              "resolves/frame={:.2f} barriers/frame={:.2f} draws/frame={:.2f} submits/frame={:.2f} "
              "gpu_ms_frame={:.2f} res/g={:.2f} barriers/g={:.2f} issued/g={:.2f} submits/g={:.2f} "
              "gpu_ms_guest={:.2f} draws_vk/g={:.2f} dump/g={:.2f} direct/g={:.2f} mirror/g={:.2f} "
              "empty_saved={:.0f} reuse_saved={:.0f} dump_hits={:.0f}",
              i * 10, g28, shown28, peak28, per28(35, shown28), per28(11, shown28),
              per28(0, shown28), per28(9, shown28), gpu_ms_frame, per28(35, g28),
              per28(11, g28), per28(0, g28), per28(9, g28),
              stat_rate[107] > 0 && stat_rate[106] >= 0 ? per28(106, g28) / 1e6 : -1.0,
              n28[2]/g28, n28[3]/g28, n28[5]/g28, n28[6]/g28, n28[1], n28[4], n28[7]);
        }
      }
      REXLOG_INFO(
          "rehd perf t={}s fps_avg={:.1f} gen_fps={:.1f} cpu={:.0f}% "
          "threads={} rss={}MB ft_avg={:.1f}ms ft_p50<={}ms "
          "ft_p95<={}ms ft_p99<={}ms ft_max={:.1f}ms over25={} over33={} "
          "draws_s={:.0f} regw_s={:.0f} constw_s={:.0f} constskip_s={:.0f} "
          "draw_ms_s={:.0f} bind_ms_s={:.0f} fence_ms_s={:.0f} "
          "cp_ms_s={:.0f} pace_ms_s={:.0f} submits_s={:.0f} "
          "rpass_s={:.0f} barriers_s={:.0f} upload_kb_s={:.0f} "
          "video_up_s={:.0f} pipewait_ms_s={:.0f} stale_s={:.0f} "
          "passbegins_s={:.0f} passswitch_s={:.0f} barrieritems_s={:.0f} "
          "barriermerged_s={:.0f} barrierskip_s={:.0f} uploadbatches_s={:.0f} "
          "texloads_s={:.0f} scratchskip_s={:.0f} narrow_s={:.0f} "
          "splits_avoided_s={:.0f} guest_begins_s={:.0f} "
          "transfer_begins_s={:.0f} vtxup_draws_s={:.0f} "
          "transfer_area_pct={:.0f} texwatch_cpu_s={:.0f} "
          "texwatch_gpu_s={:.0f} texmiss_s={:.0f} "
          "timer_iters_s={:.0f} resolves_s={:.0f} res_color_s={:.0f} "
          "res_depth_s={:.0f} res_msaa2_s={:.0f} res_msaa4_s={:.0f} "
          "res_expbias_s={:.0f} res_swap_s={:.0f} res_array_s={:.0f} "
          "res_partial_s={:.0f} res_dest8888_s={:.0f} "
          "res_destfloat_s={:.0f} res_destother_s={:.0f} "
          "direct_attempt_s={:.0f} direct_success_s={:.0f} "
          "direct_fallback_s={:.0f} direct_tex_hit_s={:.0f} "
          "direct_tex_kpx_s={:.0f} direct_tex_exempt_s={:.0f} "
          "fb_depth_s={:.0f} fb_scaled_s={:.0f} fb_msaa_s={:.0f} "
          "fb_expbias_s={:.0f} fb_swap_s={:.0f} fb_array_s={:.0f} "
          "fb_endian_s={:.0f} fb_number_s={:.0f} fb_format_s={:.0f} "
          "fb_no_tex_s={:.0f} fb_ambiguous_s={:.0f} fb_tex_key_s={:.0f} "
          "fb_outdated_s={:.0f} fb_rt_s={:.0f} fb_host_fmt_s={:.0f} "
          "dtex_compute_s={:.0f} fb_storage_s={:.0f} "
          "pair_gamma_s={:.0f} pair_2101010_s={:.0f} pair_8888_s={:.0f} "
          "pair_float_s={:.0f} pair_other_s={:.0f} "
          "pace_miss_s={:.0f} fb_notex_unaligned_s={:.0f} "
          "fb_notex_kpx_s={:.0f} flush_fused_s={:.0f} "
          "skip_mirror_direct_s={:.0f} skip_mirror_notex_s={:.0f} "
          "skip_mirror_reject_s={:.0f} poison_read_tex_s={:.0f} "
          "poison_read_vfetch_s={:.0f} "
          "resolve_skip_noflush_s={:.0f} resolve_pass_was_open_s={:.0f} "
          "skip_mirror_general_s={:.0f} overlap_queries_s={:.0f} "
          "overlap_rebuilds_s={:.0f} reqranges_fast_hit_s={:.0f} "
          "reqranges_fast_miss_s={:.0f} stage_reqranges_ms_s={:.1f} "
          "stage_overlap_ms_s={:.1f} stage_transfer_ms_s={:.1f} "
          "stage_texload_ms_s={:.1f} stage_resolve_ms_s={:.1f} "
          "fuse_eligible_s={:.0f} fuse_already_s={:.0f} "
          "fuse_block_fb_s={:.0f} fuse_block_pass_s={:.0f} "
          "fuse_block_barrier_s={:.0f} "
          "reject_multicand_s={:.0f} reject_doverlap_s={:.0f} "
          "reject_extent_s={:.0f} reject_goverlap_s={:.0f} "
          "reject_unseen_s={:.0f} "
          "gpu_ms_frame={:.2f} gpu_ms_sub={:.2f} gpu_ms_max={:.2f} "
          "gpu_samples_s={:.0f} pi_p50<={}ms pi_p95<={}ms "
          "driver_eff={} "
          "passgpu_guest_ms_s={:.1f} passgpu_transfer_ms_s={:.1f} "
          "passgpu_other_ms_s={:.1f} "
          "passgpu_guest_est_ms_s={:.1f} passgpu_transfer_est_ms_s={:.1f} "
          "passgpu_other_est_ms_s={:.1f} passgpu_cov_pct={:.1f} "
          "tight_hits_s={:.0f} tight_fallback_s={:.0f} "
          "tight_area_pct={:.1f} fuse_full_area_s={:.0f} "
          "dontcare_s={:.0f} shared_rr_s={:.0f} resolve_kpx_s={:.0f} "
          "texlow_s={:.0f} texlow_kb_s={:.0f} texlow_skip_fmt_s={:.0f} "
          "texlow_skip_other_s={:.0f} texlow_total={} texlow_saved_mb={:.1f} "
          "rss_anon={}MB rss_file={}MB pss={}MB vmswap={}MB swap_pss={}MB "
          "psi_mem_some_ms_s={:.1f} majflt_s={:.1f} batt_ua={} "
          "gpu_clock={} gpu_clock_min={} gpu_clock_avg={} "
          "gpu_clock_max={} "
          "cache_dump_req_s={:.2f} cache_dump_done_s={:.2f} "
          "cache_dump_coalesced_s={:.2f} cache_dump_ms_max={} "
          "pipe_runtime_s={:.1f} pipe_precompile_s={:.1f} "
          "io_open_s={:.0f} io_reads_s={:.0f} io_read_ms_s={:.1f} "
          "io_open_ms_s={:.1f} io_slow_s={:.2f} "
          "pass_empty_guest_s={:.0f} input_lat_samples_s={:.1f} "
          "input_lat_ms_avg={:.2f} input_lat_p50<={}ms "
          "input_lat_p95<={}ms "
          "bmerge_buf_s={:.0f} bmerge_chain_s={:.0f} "
          "bmerge_union_s={:.0f} bsplits_cur_s={:.0f} "
          "fuse_l2_depth_s={:.0f} fuse_l2_color_s={:.0f} "
          "fuse_l2_kpx_s={:.0f} fuse_l2_survived_s={:.0f} "
          "fuse_l2_closed_s={:.0f} fuse_l2_block_format_s={:.0f} "
          "fuse_l2_block_source_s={:.0f} fuse_l2_block_pitch_s={:.0f} "
          "fuse_l2_block_msaa_s={:.0f} fuse_l2_block_occl_s={:.0f} "
          "fuse_l2_block_nodyn_s={:.0f} fuse_l2_block_notguest_s={:.0f} "
          "fuse_l2_eval_s={:.0f} fuse_l2_eval_tr_s={:.0f} "
          "fuse_l2_eligible_s={:.0f} fuse_l2_noctx_s={:.0f} "
          "fuse_l2_clear_s={:.0f} fuse_l2_blockflag_s={:.0f} "
          "in_stamp_touch_s={:.0f} in_stamp_sdl_s={:.0f} "
          "in_getstate_s={:.0f} in_packet_s={:.0f} "
          "in_consumed_s={:.0f} in_present_seen_s={:.0f} "
          "lat_touch_s={:.1f} lat_touch_avg={:.2f} "
          "lat_touch_p50<={}ms lat_touch_p95<={}ms "
          "lat_sdl_s={:.1f} lat_sdl_avg={:.2f} "
          "lat_sdl_p50<={}ms lat_sdl_p95<={}ms "
          "b12_lazy_saved_s={:.0f} b12_coalesce_saved_s={:.0f} "
          "b12_close_attach_s={:.0f} b12_close_force_s={:.0f} "
          "b12_close_classic_s={:.0f} b12_inpass_barriers_s={:.0f} "
          "b13_pend_buf_s={:.0f} b13_pend_layout_s={:.0f} "
          "b13_pend_nongfx_s={:.0f} b13_pend_fb_s={:.0f} "
          "b13_preflush_s={:.0f} b13_strict_close_s={:.0f} "
          "b13_dump_skip_s={:.0f} b13_gov_n1_s={:.0f} "
          "b13_gov_n2_s={:.0f} b13_gov_cont_s={:.0f} "
          "b13_gov_part_s={:.0f} b13_gov_mip_s={:.0f} "
          "b0151_notex_partial_mirror_s={:.0f} b0151_dump_kept_s={:.0f} "
          "fluidez_passgpu_log_skip_s={:.0f} "
          "fluidez_barrier_scan_skip_s={:.0f} "
          "b0152_cache_dump_deferred_s={:.0f} "
          "texlow2_s={:.0f} texlow2_total={} "
          "passgpu_transfer_depth_est_ms_s={:.1f} "
          "passgpu_transfer_color_est_ms_s={:.1f} "
          "passgpu_other_dispatch_est_ms_s={:.1f} "
          "transfer_dontcare_fc_s={:.0f} passgpu_agg_skip_s={:.0f} "
          "downscale_direct_hit_s={:.0f} "
          "downscale_direct_fallback_s={:.0f} "
          "downscale_mirror_forced_s={:.0f} "
          "downscale_64bpp4x_swap_s={:.0f} "
          "downscale_direct_emit_fail_s={:.0f} "
          "pos1_coal_merged_s={:.0f} pos1_coal_dedup_s={:.0f} "
          "pos1_coal_chain_s={:.0f} "
          "gov2_miponly_s={:.0f} gov2_scaledonly_s={:.0f} "
          "gov2_lowmipbase_s={:.0f} gov2_deadonly_s={:.0f} "
          "gov2_n1basecont_s={:.0f} gov2_n1mipcont_s={:.0f} "
          "gov2_samebase_s={:.0f} gov2_allold_s={:.0f} "
          "gov2_alloutdated_s={:.0f} gov2_skip_dead_s={:.0f} "
          "pos2_subsume_cand_s={:.0f} pos2_noop_cand_s={:.0f} barrier_q_cross_s={:.0f} "
          "hot=[{}]",
          i * 10, fps, gen_fps, cpu_pct, threads, rss_kb / 1024, ft_avg,
          ft_p50, ft_p95, ft_p99, ft_max, over25, over33, stat_rate[0],
          stat_rate[1], stat_rate[2], stat_rate[3], stat_rate[4] / 1e6,
          stat_rate[5] / 1e6, stat_rate[6] / 1e6, stat_rate[7] / 1e6,
          stat_rate[8] / 1e6, stat_rate[9], stat_rate[10], stat_rate[11],
          stat_rate[12] / 1024.0, stat_rate[13], stat_rate[14] / 1e6,
          stat_rate[15], stat_rate[16], stat_rate[17], stat_rate[18],
          stat_rate[19], stat_rate[20], stat_rate[21], stat_rate[22],
          stat_rate[23], stat_rate[24], stat_rate[25], stat_rate[26],
          stat_rate[27], stat_rate[28],
          stat_rate[30] > 0 ? 100.0 * stat_rate[29] / stat_rate[30] : 100.0,
          stat_rate[31], stat_rate[32], stat_rate[33], stat_rate[34],
          stat_rate[35], stat_rate[36], stat_rate[37], stat_rate[38],
          stat_rate[39], stat_rate[40], stat_rate[41], stat_rate[42],
          stat_rate[43], stat_rate[44], stat_rate[45], stat_rate[46],
          stat_rate[47], stat_rate[48], stat_rate[49], stat_rate[50],
          stat_rate[51] / 1024.0, stat_rate[52], stat_rate[53],
          stat_rate[54], stat_rate[55], stat_rate[56], stat_rate[57],
          stat_rate[58], stat_rate[59], stat_rate[60], stat_rate[61],
          stat_rate[62], stat_rate[63], stat_rate[64], stat_rate[65],
          stat_rate[66], stat_rate[67], stat_rate[68], stat_rate[69],
          stat_rate[70], stat_rate[71], stat_rate[72], stat_rate[73],
          stat_rate[74], stat_rate[75], stat_rate[76],
          stat_rate[77] / 1024.0, stat_rate[78], stat_rate[79],
          stat_rate[80], stat_rate[81], stat_rate[82], stat_rate[83],
          stat_rate[84], stat_rate[85], stat_rate[86], stat_rate[87],
          stat_rate[88], stat_rate[89], stat_rate[90],
          stat_rate[91] / 1e6, stat_rate[92] / 1e6, stat_rate[93] / 1e6,
          stat_rate[94] / 1e6, stat_rate[95] / 1e6, stat_rate[96],
          stat_rate[97], stat_rate[98], stat_rate[99], stat_rate[100],
          stat_rate[101], stat_rate[102], stat_rate[103], stat_rate[104],
          stat_rate[105], gpu_ms_frame, gpu_ms_sub, gpu_ms_max,
          stat_rate[107], pi_p50, pi_p95, driver_eff,
          stat_rate[108] / 1e6, stat_rate[109] / 1e6, stat_rate[110] / 1e6,
          // beta4: escala a amostra pra cobertura total
          stat_rate[108] / 1e6 * (stat_rate[123] > 0
                                      ? stat_rate[124] / stat_rate[123]
                                      : 0.0),
          stat_rate[109] / 1e6 * (stat_rate[123] > 0
                                      ? stat_rate[124] / stat_rate[123]
                                      : 0.0),
          stat_rate[110] / 1e6 * (stat_rate[123] > 0
                                      ? stat_rate[124] / stat_rate[123]
                                      : 0.0),
          stat_rate[124] > 0 ? 100.0 * stat_rate[123] / stat_rate[124] : 0.0,
          stat_rate[119], stat_rate[120],
          stat_rate[122] > 0 ? 100.0 * stat_rate[121] / stat_rate[122] : 0.0,
          stat_rate[111], stat_rate[112], stat_rate[113], stat_rate[114],
          stat_rate[115], stat_rate[116] / 1024.0, stat_rate[117],
          stat_rate[118], NachoCounterSum("nacho_stat_texlow_applied"),
          NachoCounterSum("nacho_stat_texlow_bytes_saved") / 1048576.0,
          rss_anon_kb / 1024, rss_file_kb / 1024, pss_kb / 1024,
          vmswap_kb / 1024, swap_pss_kb / 1024,
          psi_delta_us >= 0 ? psi_delta_us / 10000.0 : -1.0,
          majflt_delta >= 0 ? majflt_delta / 10.0 : -1.0,
          batt_ua_ok ? batt_ua : 0L, gpu_clock, gpu_clock_min,
          gpu_clock_avg, gpu_clock_max, stat_rate[125],
          stat_rate[126], stat_rate[127], cache_dump_ms_max,
          stat_rate[128], stat_rate[129], stat_rate[130],
          stat_rate[131], stat_rate[132] / 1e6, stat_rate[133] / 1e6,
          stat_rate[134], stat_rate[135], stat_rate[136],
          stat_rate[136] > 0 ? stat_rate[137] / 1e6 / stat_rate[136]
                             : -1.0,
          input_lat_p50, input_lat_p95, stat_rate[138], stat_rate[139],
          stat_rate[140], stat_rate[141], stat_rate[142], stat_rate[143],
          stat_rate[144], stat_rate[145], stat_rate[146], stat_rate[147],
          stat_rate[148], stat_rate[149], stat_rate[150], stat_rate[151],
          stat_rate[152], stat_rate[153], stat_rate[154], stat_rate[155],
          stat_rate[156], stat_rate[157], stat_rate[158], stat_rate[159],
          stat_rate[160], stat_rate[161], stat_rate[162], stat_rate[163],
          stat_rate[164], stat_rate[165], stat_rate[166],
          stat_rate[166] > 0 ? stat_rate[167] / 1e6 / stat_rate[166]
                             : -1.0,
          input_lat_touch_p50, input_lat_touch_p95, stat_rate[168],
          stat_rate[168] > 0 ? stat_rate[169] / 1e6 / stat_rate[168]
                             : -1.0,
          input_lat_sdl_p50, input_lat_sdl_p95, stat_rate[170],
          stat_rate[171], stat_rate[172], stat_rate[173],
          stat_rate[174], stat_rate[175], stat_rate[176],
          stat_rate[177], stat_rate[178], stat_rate[179],
          stat_rate[180], stat_rate[181], stat_rate[182],
          stat_rate[183], stat_rate[184], stat_rate[185],
          stat_rate[186], stat_rate[187], stat_rate[188],
          stat_rate[189], stat_rate[190], stat_rate[191],
          stat_rate[192], stat_rate[193],
          NachoCounterSum("nacho_stat_texlow2_applied"),
          // NACHO_FRENTE_C: split escalado pela cobertura.
          stat_rate[194] / 1e6 * (stat_rate[123] > 0
                                      ? stat_rate[124] / stat_rate[123]
                                      : 0.0),
          stat_rate[195] / 1e6 * (stat_rate[123] > 0
                                      ? stat_rate[124] / stat_rate[123]
                                      : 0.0),
          stat_rate[196] / 1e6 * (stat_rate[123] > 0
                                      ? stat_rate[124] / stat_rate[123]
                                      : 0.0),
          stat_rate[197], stat_rate[198], stat_rate[199],
          stat_rate[200], stat_rate[201], stat_rate[202],
          stat_rate[203], stat_rate[204], stat_rate[205],
          stat_rate[206], stat_rate[207], stat_rate[208],
          stat_rate[209], stat_rate[210], stat_rate[211],
          stat_rate[212], stat_rate[213], stat_rate[214],
          stat_rate[215], stat_rate[216], stat_rate[217],
          stat_rate[218], stat_rate[219], hot);
    }
  }).detach();
}

// ApplicationInfo.nativeLibraryDir without JNI: the load path of this library.
std::string QueryNativeLibraryDir() {
  Dl_info info{};
  if (dladdr(reinterpret_cast<void*>(&QueryNativeLibraryDir), &info) &&
      info.dli_fname) {
    std::string path(info.dli_fname);
    const size_t slash = path.find_last_of('/');
    if (slash != std::string::npos) {
      return path.substr(0, slash);
    }
  }
  return {};
}

JavaVM* QueryJavaVm() {
  auto* env = static_cast<JNIEnv*>(SDL_GetAndroidJNIEnv());
  JavaVM* vm = nullptr;
  if (env && env->GetJavaVM(&vm) == JNI_OK) {
    return vm;
  }
  return nullptr;
}

class Rev2AndroidApp final : public rex::ReXApp {
 public:
  using rex::ReXApp::ReXApp;

  static std::unique_ptr<rex::ui::WindowedApp> Create(
      rex::ui::WindowedAppContext& app_context) {
    return std::unique_ptr<Rev2AndroidApp>(
        new Rev2AndroidApp(app_context, "rehd", PPCImageConfig));
  }

  void OnPreSetup(rex::RuntimeConfig& config) override {
    // The SDK default is headless. The Xenos plugin ships next to libmain.so.
    config.gpu_plugin = "xenos";
  }

  void OnConfigurePaths(rex::PathConfig& paths) override {
    const std::string game_data = GetGameDataPath();
    if (!game_data.empty()) {
      paths.game_data_root = game_data;
      paths.update_data_root.clear();
      const std::filesystem::path user_root =
          std::filesystem::path(game_data) / "rehd-data";
      paths.user_data_root = user_root;
      paths.cache_root = user_root / "cache";
      paths.metadata_root = user_root / "metadata";
      paths.config_path = user_root / "rehd.toml";
    }
  }
};

int RunAndroidApp(int argc, char** argv) {
  const std::string game_data = GetGameDataPath();
  ALOGI("android_main: enter, game data dir=%s", game_data.c_str());

  const std::string lib_dir = QueryNativeLibraryDir();
  JavaVM* java_vm = QueryJavaVm();
  if (!java_vm) {
    ALOGE("android_main: JavaVM unavailable");
    return EXIT_FAILURE;
  }

  SDL_SetHint(SDL_HINT_ORIENTATIONS, "LandscapeLeft LandscapeRight");
  // Zandatsu: the poll-sentinel event keeps the SDL UI/event thread
  // waking at ~99% of a core in their profile; we never consume it.
  SDL_SetHint(SDL_HINT_POLL_SENTINEL, "0");
  rex::SetAndroidApplicationContext(java_vm, SDL_GetAndroidActivity(),
                                    lib_dir.c_str());

  auto remaining = rex::cvar::Init(argc, argv);
  (void)remaining;
  rex::cvar::ApplyEnvironment();

  // Separate file so the launcher can regenerate rehd-options.txt safely.
  // VC18: previous fallback files are ignored; principal routes only.
  const int vc13_rc = ::setenv("REHD_VC13_FRESH", "0", 1);

  // Keep a log next to the game so a phone-only test can still be debugged.
  // Archive the previous run's log first so each launch starts a fresh
  // rehd-log.txt instead of appending to (and rotating) the old one.
  if (!game_data.empty()) {
    namespace fs = std::filesystem;
    std::error_code ec;
    const fs::path log_file = fs::path(game_data) / "rehd-log.txt";
    // Single log file (professor order): java + stderr + native + crash
    // all append here; no prev/rotation files.
    const std::string log_path = log_file.string();
    if (FILE* probe = std::fopen(log_path.c_str(), "a")) {
      std::fprintf(probe, "\n=== REHD session Beta 1.0 vc44 single-log ===\n");
      std::fclose(probe);
      rex::cvar::SetFlagByName("log_file", log_path);
    }
  }
  // Runtime logging stays at info: debug logs one PRESENT line per frame
  // plus per-draw GPU chatter, all written to /sdcard while playing -
  // measurable CPU/IO and heat on the phone. Errors/warnings and the
  // 10 s perf summary still land in the log. For a bring-up session,
  // drop an empty "rehd-debug-log" file in the game folder to get
  // debug verbosity back for that launch.
  const bool debug_log =
      !game_data.empty() &&
      std::filesystem::exists(std::filesystem::path(game_data) /
                              "rehd-debug-log");
  rex::cvar::SetFlagByName("log_level", debug_log ? "debug" : "info");
  rex::cvar::SetFlagByName("log_flush_interval", debug_log ? "1" : "5");
  rex::cvar::SetFlagByName("log_max_file_size_mb", "512");  // single log, no rotation files
  rex::cvar::SetFlagByName("log_max_files", "1");
  // Persistent shader storage + async pipeline creation are SDK defaults;
  // pin them so a stray rehd.toml cannot turn the caches off. The shader
  // storage lives under cache_root (rehd-data/cache), and the Vulkan
  // driver pipeline cache blob is persisted next to it by the
  // NACHO_VK_PIPELINE_CACHE patch in tools/patch_rexglue.py.
  rex::cvar::SetFlagByName("store_shaders", "true");
  // async_shaders option applied below, after options are read.
  // Bring-up safety net inherited from the sibling Doritos port:
  // mapping the first 64 KiB as readable/writable zeroes lets a guest
  // null-object dereference complete instead of fault-looping, while
  // the NACHO_UNREGISTERED / NACHO_NULL_FAULT logs identify the skipped
  // function/caller that produced the null pointer. Steady-state cost
  // is zero (only faults/unregistered calls take these paths).
  // Re-evaluate once RE HD Remaster runs menu + gameplay with zero hits.
  rex::cvar::SetFlagByName("protect_zero", "false");
  // Full game rather than the Xbox Live Arcade trial: the loose files
  // in /sdcard/REHDRemaster carry no STFS license, so report a full mask
  // (same setting the PC recomp uses; bring your own purchased copy).
  rex::cvar::SetFlagByName("license_mask", "1");
  // Launcher options: FPS cap + frame generation go to the presenter
  // pacing globals; resolution is the SDK's integer draw scale (the
  // guest renders 1280x720, so 1=720p, 2=2560x1440, 3=3840x2160; the
  // SDK has no fractional/downscale option). Present mode: forbid
  // IMMEDIATE (tearing + spin), keep MAILBOX under the pacing cap.
  const Rev2Options options = ReadRev2Options(game_data);
  std::error_code vc27_ec;
  const bool vc27_off = !game_data.empty() && std::filesystem::is_regular_file(
      std::filesystem::path(game_data) / "rehd-vc27-fallback.txt", vc27_ec);
  const bool vc27 = options.mali_preset && !vc27_off &&
      options.vulkan_driver != "radv" && options.vulkan_driver != "radv_new";
  std::error_code ec28;
  const bool off28 = !game_data.empty() && std::filesystem::is_regular_file(
      std::filesystem::path(game_data) / "rehd-vc28-fallback.txt", ec28);
  const bool request28 = vc27 && !off28;
  auto file29 = [&](const char* name) {
    std::error_code ec;
    return !game_data.empty() && std::filesystem::is_regular_file(
        std::filesystem::path(game_data) / name, ec);
  };
  const bool off29 = file29("rehd-vc29-fallback.txt");
  const bool quality29 = file29("rehd-vc29-540.txt");
  const int mode29 = !request28 || off29 ? 0 : (quality29 ? 2 : 1);
  const int rc29 = ::setenv("REHD_VC29", mode29 == 1 ? "1" : mode29 ? "2" : "0", 1);
  std::fprintf(stderr, "vc29: requested=%d rollback=%d mode=%d env_rc=%d\n",
               int(mode29 != 0), int(off29 || off28 || vc27_off), mode29, rc29);
  const int rc28 = ::setenv("REHD_VC28", request28 ? "1" : "0", 1);
  std::fprintf(stderr, "vc28: requested=%d rollback=%d env_rc=%d\n",
               int(request28), int(off28 || vc27_off), rc28);
  const int vc27_rc = ::setenv("REHD_VC27", vc27 ? "1" : "0", 1);
  std::fprintf(stderr, "vc27: requested=%d rollback=%d env_rc=%d\n",
               int(vc27), int(vc27_off), vc27_rc);
  ApplyPacingOptions(options);
  const std::string driver_status =
      PrepareVulkanDriver(game_data, options, lib_dir);
  rex::cvar::SetFlagByName("resolution_scale",
                           std::to_string(options.resolution_scale));
  // Set the per-axis scales too: GetConfigDrawResolutionScale only
  // honors the shared scale when it is non-default, and these are
  // what the texture/render-target caches actually read.
  rex::cvar::SetFlagByName("draw_resolution_scale_x",
                           std::to_string(options.resolution_scale));
  rex::cvar::SetFlagByName("draw_resolution_scale_y",
                           std::to_string(options.resolution_scale));
  rex::cvar::SetFlagByName("vulkan_allow_present_mode_immediate", "false");
  rex::cvar::SetFlagByName("vsync", "true");
  // Performance toggles. NOTE the readback trap in this SDK: the Vulkan
  // override (vulkan_readback_memexport=false) only applies when it is
  // NON-default, so by default the generic readback_memexport=true wins
  // and every memexport forces a mid-frame GPU->CPU sync. Setting the
  // generic flag is the only reliable off switch.
  rex::cvar::SetFlagByName("readback_memexport",
                           options.memexport_readback ? "true" : "false");
  rex::cvar::SetFlagByName("occlusion_query_enable",
                           options.occlusion_query ? "true" : "false");
  rex::cvar::SetFlagByName("anisotropic_override",
                           options.anisotropic ? "3" : "0");
  rex::cvar::SetFlagByName("nacho_beta3_texture_low",  // beta3
                           options.texture_quality ? "true" : "false");
  rex::cvar::SetFlagByName(  // beta0.15.3 mip skip 0/1/2
      "nacho_beta0153_texture_mip_skip",
      std::to_string(options.texture_quality));
  rex::cvar::SetFlagByName("vulkan_log_debug_messages", "false");
  rex::cvar::SetFlagByName("vulkan_submit_on_primary_buffer_end",
                           options.submit_each_buffer ? "true" : "false");
  // 1.2 A/B engasgos: 0 agrupado, 1 cada buffer, 2 coalescido
  // 8ms (padrao), 3 coalescido 4ms, 4 coalescido 16ms.
  rex::cvar::SetFlagByName(
      "nacho_submit_coalesce_ms",
      options.submit_each_buffer == 2   ? "8"
      : options.submit_each_buffer == 3 ? "4"
      : options.submit_each_buffer == 4 ? "16"
                                        : "0");
  rex::cvar::SetFlagByName("vulkan_async_skip_incomplete_frames",
                           options.skip_incomplete_frames ? "true" : "false");
  rex::cvar::SetFlagByName("vulkan_pipeline_creation_threads",
                           std::to_string(options.pipeline_threads));
  rex::cvar::SetFlagByName("clear_memory_page_state",
                           options.clear_page_state ? "true" : "false");
  // Brutal round (debug5) cvars, from CrownPark/rexauto/DOA4
  // research: FBO render-target path (never FSI: 25% of frame in
  // their MCLA profile), no resolve readback, no swap post effect,
  // no CPU vertex-shader execution for unclipped draws, no present
  // clear, native 2x MSAA off by default (toggle), texture cache
  // roomier so residency churn does not evict mid-gameplay.
  rex::cvar::SetFlagByName("render_target_path_vulkan", "fbo");
  // VC18: alternate route uses the SDK's complete 20e4 conversion.
  std::error_code vc18_ec;
  const bool vc18_full = !game_data.empty() && std::filesystem::is_regular_file(
      std::filesystem::path(game_data) / "rehd-vc18-fallback.txt", vc18_ec);
  rex::cvar::SetFlagByName("depth_float24_convert_in_pixel_shader",
                           vc18_full ? "true" : "false");
  std::fprintf(stderr, "vc18: requested=%s\n", vc18_full ? "20e4" : "half");
  rex::cvar::SetFlagByName("readback_resolve", "none");
  rex::cvar::SetFlagByName("vulkan_readback_resolve", "false");
  rex::cvar::SetFlagByName("swap_post_effect", "none");
  rex::cvar::SetFlagByName(
      "execute_unclipped_draw_vs_on_cpu_for_psi_render_backend", "false");
  rex::cvar::SetFlagByName("present_render_pass_clear", "false");
  rex::cvar::SetFlagByName("native_2x_msaa",
                           options.msaa2x ? "true" : "false");
  // REHD_VC19: keep the startup worker pool in both modes. The fallback
  // disables runtime placeholders only, without editing launcher preferences.
  std::error_code vc19_ec;
  const bool vc19_sync = !game_data.empty() && std::filesystem::is_regular_file(
      std::filesystem::path(game_data) / "rehd-vc19-fallback.txt", vc19_ec);
  const bool vc20s = vc27 || game_data.empty() || !std::filesystem::is_regular_file(
      std::filesystem::path(game_data) / "rehd-vc20-fallback.txt", vc19_ec);
  ::setenv("REHD_VC20_SHADERS", vc20s ? "1" : "0", 1);
  // vc27: never let a legacy file silently disable the full warmup.
  // Async placeholder hits in IssueDraw drop the draw. Require real PSOs.
  const bool vc19_async = !vc20s && options.async_shaders && !vc19_sync;
  std::fprintf(stderr, "vc20s: mode=%s\n", vc20s ? "all_known" : "vc19");
  std::fprintf(stderr, "vc26: mali_preset=%d mali_device=%d fps_cap=%d downscale_3_4=%d gamma_fast=%d texture_quality=%d fifo=%d\n", options.mali_preset, options.mali_device, options.fps_cap, options.downscale_3_4, options.gamma_fast, options.texture_quality, options.fifo_present);
  std::fprintf(stderr, "vc19: route=%s texture_soft_seconds=%d\n",
               vc19_async ? "critical" : "sync", (options.raid_light || options.mali_preset) ? 120 : 180);
  rex::cvar::SetFlagByName("async_shader_compilation",
                           vc19_async ? "true" : "false");
  // Beta0.15.3: Raid leve baixa o teto do cache de textura
  // (menos pressao de memoria/zRAM; log cap30 vmswap 536 MB).
  // vc26: Mali tambem usa teto menor (log G615: vmswap ~700 MB
  // com soft 768; menos pressao de memoria/zRAM).
  const bool small_tex_cache = options.raid_light || options.mali_preset;
  rex::cvar::SetFlagByName("texture_cache_memory_limit_soft",
                           small_tex_cache ? "384" : "768");
  rex::cvar::SetFlagByName("texture_cache_memory_limit_hard",
                           small_tex_cache ? "768" : "1536");
  rex::cvar::SetFlagByName("texture_cache_memory_limit_soft_lifetime",
                           small_tex_cache ? "120" : "180");
  rex::cvar::SetFlagByName("texture_cache_memory_limit_render_to_texture",
                           "64");
  // Below-720p internal resolution via the guest video mode. The
  // kernel clamps the reported mode to >=640x480, so 854x480 is the
  // floor; whether the game actually renders smaller depends on it
  // honoring the reported mode (the log/present size will tell).
  if (options.video_mode == 540) {
    rex::cvar::SetFlagByName("video_mode_width", "960");
    rex::cvar::SetFlagByName("video_mode_height", "540");
  } else if (options.video_mode == 480) {
    rex::cvar::SetFlagByName("video_mode_width", "854");
    rex::cvar::SetFlagByName("video_mode_height", "480");
  }
  // Independent of launcher options, which are rewritten on startup.
  const int vc17_rc = ::setenv("REHD_VC17_RASTER", "0", 1);
  std::fprintf(stderr, "vc17: requested=guest env_rc=%d std140=1 index24=1 vs_bounds=1\n",
               vc17_rc);
  const int vc16_rc = ::setenv("REHD_VC16_IMAGE", "0", 1);
  std::fprintf(stderr, "vc16: requested=ssbo env_rc=%d\n", vc16_rc);
  const int vc15_rc = ::setenv("REHD_VC15_EDGE", "0", 1);
  std::fprintf(stderr, "vc15: exp_fix=1 cube_mask=1 edge_requested=0 env_rc=%d\n",
               vc15_rc);
  // Guest threads must NOT be pinned to host cores 0-5 (the little
  // A520 cluster on Exynos): SDK default already ignores affinities,
  // pin it so a stray rehd.toml cannot re-enable the pinning.
  rex::cvar::SetFlagByName("ignore_thread_affinities", "true");
  // Alfa4 toggles: VRS fragment-rate cut (480p-class shading cost),
  // FIFO present, gamma RT bandwidth, unclipped-draw CPU extent.
  rex::cvar::SetFlagByName("vulkan_fragment_shading_rate",
                           std::to_string(options.vrs));
  if (options.fifo_present) {
    rex::cvar::SetFlagByName("vulkan_allow_present_mode_mailbox", "false");
    rex::cvar::SetFlagByName("vulkan_allow_present_mode_fifo_relaxed",
                             "false");
  }
  rex::cvar::SetFlagByName("gamma_render_target_as_unorm16",
                           options.gamma_fast ? "false" : "true");
  rex::cvar::SetFlagByName("execute_unclipped_draw_vs_on_cpu",
                           options.unclipped_cpu ? "true" : "false");
  // beta0.15.0 A/B bug grafico Raid: defaults true = atual.
  rex::cvar::SetFlagByName("nacho_beta13_skip_dump_on_skip_mirror",
                           options.skip_dump ? "true" : "false");
  rex::cvar::SetFlagByName("nacho_alfa13_skip_mirror_notex",
                           options.skip_mirror_notex ? "true" : "false");
  // vc8: classe inteira de skips de resolve/mirror do Rev2 fora
  // neste titulo; marcador pra julgar engajamento no log.
  rex::cvar::SetFlagByName("nacho_alfa13_skip_mirror_direct", "true");  // vc9 vc7
  rex::cvar::SetFlagByName("nacho_beta1_skip_mirror_general", "true");  // vc9 vc7
  rex::cvar::SetFlagByName("nacho_beta1_skip_noflush", "true");  // vc9 vc7
  rex::cvar::SetFlagByName("nacho_alfa9_direct_tex_resolve", "true");  // vc9 vc7
  std::fprintf(stderr, "vc13: rebind=1 fresh=0 env_rc=%d driver=%s requested keep_norm=%d vrs=%d texture_quality=%d skip_dump=%d skip_mirror_notex=%d clear_page_state=%d\n",
               vc13_rc, options.vulkan_driver.c_str(), options.sys_norm16_keep, options.vrs, options.texture_quality,
               options.skip_dump, options.skip_mirror_notex, options.clear_page_state);
  // beta0.15.4: downscale interno 3/4, init-only, default off.
  rex::cvar::SetFlagByName("nacho_downscale_3_4",
                           options.downscale_3_4 ? "true" : "false");
  rex::cvar::SetFlagByName("nacho_present_device",  // NACHO_FENCE67
                           options.present_device ? "true" : "false");
  rex::cvar::SetFlagByName("nacho_norm16_keep_norm",  // NACHO_SYSFMT68
                           options.sys_norm16_keep ? "true" : "false");
  rex::cvar::SetFlagByName("nacho_dxn_fallback",  // NACHO_SYSFMT69
                           options.sys_dxn ? "true" : "false");
  rex::cvar::SetFlagByName("nacho_dxt5a_fallback",  // NACHO_SYSFMT69
                           options.sys_dxt5a ? "true" : "false");
  rex::cvar::SetFlagByName("nacho_norm16_drop",  // NACHO_SYSFMT69
                           options.sys_norm16_drop ? "true" : "false");
  rex::cvar::SetFlagByName("nacho_rt_blend_required",  // NACHO_SYSFMT70
                           options.sys_rt_blend ? "true" : "false");

  rex::InitLoggingEarly();

  REXLOG_INFO("android_main: app={} lib_dir={} protect_zero={}", kAppIdentifier, lib_dir,
              rex::cvar::GetFlagByName("protect_zero"));
  REXLOG_INFO("android_main: game data dir={}", game_data);
  REXLOG_INFO(
      "rehd options fps_cap={} resolution_scale={} frame_gen={}({}) "
      "memexport_readback={} occlusion_query={} anisotropic={} video_mode={} "
      "submit_each_buffer={} skip_incomplete_frames={} pipeline_threads={} "
      "clear_page_state={} affinity={} msaa2x={} async_shaders={} "
      "descriptor_reuse={} vrs={} fifo_present={} gamma_fast={} "
      "unclipped_cpu={} eco_mode={} texture_quality={} skip_dump={} "
      "skip_mirror_notex={} raid_light={} downscale_3_4={}",
      options.fps_cap, options.resolution_scale, options.frame_gen,
      options.frame_gen == 2 ? "2x" : "off",
      options.memexport_readback, options.occlusion_query, options.anisotropic,
      options.video_mode, options.submit_each_buffer,
      options.skip_incomplete_frames, options.pipeline_threads,
      options.clear_page_state, options.affinity, options.msaa2x,
      options.async_shaders, options.descriptor_reuse, options.vrs,
      options.fifo_present, options.gamma_fast, options.unclipped_cpu,
      options.eco_mode, options.texture_quality, options.skip_dump,
      options.skip_mirror_notex, options.raid_light,
      options.downscale_3_4);
  REXLOG_INFO("REHD_DRIVER: option={} {}", options.vulkan_driver,
              driver_status);
  // Early REXLOG lines can miss the file sink (logging initializes
  // later); stderr is redirected to rehd-stderr.txt and logcat
  // always captures, so the driver verdict is never invisible again
  // (2026-12-16: radv selected, system driver used, no reason logged).
  std::fprintf(stderr,
               "rehd options fps_cap=%d resolution_scale=%d frame_gen=%d(%s) eco_mode=%d "
               "video_mode=%d submit_each_buffer=%d "
               "skip_incomplete_frames=%d pipeline_threads=%d "
               "async_shaders=%d descriptor_reuse=%d vrs=%d "
               "fifo_present=%d gamma_fast=%d unclipped_cpu=%d texture_quality=%d "
               "skip_dump=%d skip_mirror_notex=%d raid_light=%d "
               "downscale_3_4=%d radv_user_fence=%d present_device=%d "
               "driver=%s\n",
               options.fps_cap, options.resolution_scale,
               options.frame_gen,
               options.frame_gen == 2 ? "2x" : "off", options.eco_mode,
               options.video_mode,
               options.submit_each_buffer, options.skip_incomplete_frames,
               options.pipeline_threads, options.async_shaders,
               options.descriptor_reuse, options.vrs, options.fifo_present,
               options.gamma_fast, options.unclipped_cpu,
               options.texture_quality, options.skip_dump,
               options.skip_mirror_notex, options.raid_light,
               options.downscale_3_4, options.radv_user_fence,
               options.present_device, options.vulkan_driver.c_str());
  std::fprintf(stderr, "REHD_DRIVER: option=%s %s\n",
               options.vulkan_driver.c_str(), driver_status.c_str());
  ALOGI("REHD_DRIVER: option=%s %s", options.vulkan_driver.c_str(),
        driver_status.c_str());

  if (game_data.empty()) {
    REXLOG_ERROR("android_main: no game data directory");
  } else {
    std::error_code ec;
    const auto xex = std::filesystem::path(game_data) / "default.xex";
    const auto size = std::filesystem::file_size(xex, ec);
    if (ec) {
      REXLOG_ERROR("android_main: default.xex missing in {}", game_data);
    } else {
      REXLOG_INFO("android_main: default.xex found ({} bytes)", size);
    }
  }
  rex::FlushLogging();

  InstallLateDiagnostics();
  if (!rex::InitializeAndroidSystemForApplicationContext()) {
    REXLOG_ERROR("android_main: InitializeAndroidSystemForApplicationContext failed");
    return EXIT_FAILURE;
  }

  int result = EXIT_FAILURE;
  {
    rex::ui::SDLWindowedAppContext app_context;
    if (!app_context.Initialize()) {
      REXLOG_ERROR("android_main: SDLWindowedAppContext::Initialize failed: {}",
                   SDL_GetError());
      return EXIT_FAILURE;
    }

    const auto creator = rex::ui::WindowedApp::GetCreator(kAppIdentifier);
    if (!creator) {
      REXLOG_ERROR("android_main: app '{}' is not registered", kAppIdentifier);
      return EXIT_FAILURE;
    }

    std::unique_ptr<rex::ui::WindowedApp> app = creator(app_context);
    if (!app->OnInitialize()) {
      REXLOG_ERROR("android_main: OnInitialize failed");
      return EXIT_FAILURE;
    }

    result = app_context.RunMainMessageLoop();
    app->InvokeOnDestroy();
  }

  rex::ShutdownAndroidSystem();
  REXLOG_INFO("android_main: exiting with code {}", result);
  rex::FlushLogging();
  return result;
}

}  // namespace

// Called from GameActivity.onCreate() before SDL starts the native thread.
extern "C" JNIEXPORT void JNICALL
Java_com_netherfiles_rehd_GameActivity_nativeSetPaths(JNIEnv* env, jclass,
                                                  jstring game_dir) {
  std::string value;
  if (game_dir) {
    const char* utf = env->GetStringUTFChars(game_dir, nullptr);
    if (utf) {
      value = utf;
      env->ReleaseStringUTFChars(game_dir, utf);
    }
  }
  if (!value.empty()) {
    std::snprintf(g_crash_path, sizeof(g_crash_path), "%s/rehd-log.txt",
                  value.c_str());
    const int fd = ::open(g_crash_path, O_WRONLY | O_CREAT | O_TRUNC, 0644);
    if (fd >= 0) {
      g_crash_fd.store(fd);
    }
    RedirectStderrToGameDir(value);
  }
  ALOGI("nativeSetPaths: %s", value.c_str());
  SetHostPaths(std::move(value));
}

// Alfa11 touch HUD: Java sends the full pad state; it lands in
// atomics in librexruntime (patch_alfa11, mnk driver) and merges
// into guest user 0 like the keyboard/mouse synthetic device.
// Resolved pointers are cached: touch events are frequent and
// NachoResolveAll dlopens on every call.
// Beta8: touch stamp stage counter (only copy is here in libmain;
// perf sums copies, so exactly one). Source globals live in
// presenter.cpp (libmain + librexruntime copies, all written).
extern "C" __attribute__((visibility("default")))
std::atomic<unsigned long long> nacho_stat_input_stamp_touch{0};
namespace {
std::vector<void*>& NachoTouchSyms(const char* name) {
  static std::map<std::string, std::vector<void*>> cache;
  auto it = cache.find(name);
  if (it == cache.end()) {
    it = cache.emplace(name, NachoResolveAll(name)).first;
  }
  return it->second;
}
template <typename T>
void NachoTouchWrite(const char* name, T value) {
  for (void* sym : NachoTouchSyms(name)) {
    static_cast<std::atomic<T>*>(sym)->store(value,
                                             std::memory_order_relaxed);
  }
}
}  // namespace

extern "C" JNIEXPORT void JNICALL
Java_com_netherfiles_rehd_GameActivity_nativeTouchEnabled(JNIEnv*, jclass,
                                                             jint enabled) {
  NachoTouchWrite<uint32_t>("nacho_touch_enabled",
                            enabled ? 1u : 0u);
  ALOGI("touch HUD enabled=%d", enabled);
}

extern "C" JNIEXPORT void JNICALL
Java_com_netherfiles_rehd_GameActivity_nativeTouchState(
    JNIEnv*, jclass, jint buttons, jint lt, jint rt, jint lx, jint ly,
    jint rx, jint ry) {
  NachoTouchWrite<uint32_t>("nacho_touch_buttons",
                            static_cast<uint32_t>(buttons));
  NachoTouchWrite<uint32_t>("nacho_touch_lt", static_cast<uint32_t>(lt));
  NachoTouchWrite<uint32_t>("nacho_touch_rt", static_cast<uint32_t>(rt));
  NachoTouchWrite<int32_t>("nacho_touch_lx", lx);
  NachoTouchWrite<int32_t>("nacho_touch_ly", ly);
  NachoTouchWrite<int32_t>("nacho_touch_rx", rx);
  NachoTouchWrite<int32_t>("nacho_touch_ry", ry);
  // Beta7: touch never passes the SDL handler that stamps
  // nacho_input_event_ns, so beta6 input latency measured zero
  // samples. Stamp here (same steady_clock as SDL/presenter, all
  // copies), only when the state tuple actually changed.
  static int32_t nacho_last_touch[7] = {};
  const int32_t nacho_cur_touch[7] = {buttons, lt, rt, lx, ly, rx, ry};
  if (std::memcmp(nacho_last_touch, nacho_cur_touch,
                  sizeof(nacho_cur_touch)) != 0) {
    std::memcpy(nacho_last_touch, nacho_cur_touch,
                sizeof(nacho_cur_touch));
    // Beta8: stage counter + source tag (1=touch) on every copy,
    // so GetState (librexruntime) attributes the sample and the
    // perf log can prove which stage of the chain moved.
    nacho_stat_input_stamp_touch.fetch_add(
        1, std::memory_order_relaxed);
    NachoTouchWrite<int>("nacho_input_event_source", 1);
    NachoTouchWrite<long long>(
        "nacho_input_event_ns",
        (long long)std::chrono::duration_cast<std::chrono::nanoseconds>(
            std::chrono::steady_clock::now().time_since_epoch())
            .count());
  }
}

// Frames presented so far, for the FPS overlay in GameActivity. The counter
// lives in librexruntime (added by tools/patch_rexglue.py); resolved with
// dlsym so a missing symbol degrades to -1 instead of failing to link/load.
extern "C" JNIEXPORT jlong JNICALL
Java_com_netherfiles_rehd_GameActivity_nativePresentCount(JNIEnv*, jclass) {
  if (!NachoCounterExists("nacho_present_count")) {
    return -1;
  }
  return static_cast<jlong>(NachoCounterSum("nacho_present_count"));
}

// Alfa5 ms counter: {present, generated, frame_sum_ns, hist_total}.
// Same counters the 10 s perf log reads; GameActivity turns deltas
// into real FPS, generated FPS and mean frame time in milliseconds.
extern "C" JNIEXPORT jlongArray JNICALL
Java_com_netherfiles_rehd_GameActivity_nativeFrameStats(JNIEnv* env,
                                                          jclass) {
  jlong values[4] = {0, 0, 0, 0};
  values[0] = static_cast<jlong>(NachoCounterSum("nacho_present_count"));
  values[1] = static_cast<jlong>(NachoCounterSum("nacho_generated_count"));
  values[2] = static_cast<jlong>(NachoCounterSum("nacho_frame_sum_ns"));
  unsigned long long hist_total = 0;
  for (void* sym : NachoResolveAll("nacho_frame_hist")) {
    for (int b = 0; b < 12; ++b) {
      hist_total += static_cast<std::atomic<unsigned long long>*>(sym)[b].load(
          std::memory_order_relaxed);
    }
  }
  values[3] = static_cast<jlong>(hist_total);
  jlongArray out = env->NewLongArray(4);
  if (out) {
    env->SetLongArrayRegion(out, 0, 4, values);
  }
  return out;
}

// Beta2: effective Vulkan driver for the overlay (custom:<device>,
// system, system(fallback:...)). Set by the SDK probe; empty until
// graphics init decides.
extern "C" JNIEXPORT jstring JNICALL
Java_com_netherfiles_rehd_GameActivity_nativeDriverEffective(
    JNIEnv* env, jclass) {
  for (void* sym : NachoResolveAll("nacho_driver_effective")) {
    const char* s = static_cast<const char*>(sym);
    if (s[0] && std::strcmp(s, "unknown") != 0) {
      return env->NewStringUTF(s);
    }
  }
  return env->NewStringUTF("unknown");
}

extern "C" JNIEXPORT jlongArray JNICALL
Java_com_netherfiles_rehd_GameActivity_nativePrecompileStats(JNIEnv* env, jclass) {
  // {done,total,state, stage,stage_done,stage_total,stage_extra}
  // NACHO_ETAPAS: 3 primeiros antigos (log/compat), resto por etapa.
  jlong values[7] = {(jlong)NachoCounterSum("nacho_stat_precompile_done"),
                     (jlong)NachoCounterSum("nacho_stat_precompile_total"),
                     (jlong)NachoCounterSum("nacho_stat_precompile_state"),
                     (jlong)NachoCounterMax("nacho_stat_precompile_stage"),
                     (jlong)NachoCounterMax("nacho_stat_precompile_stage_done"),
                     (jlong)NachoCounterMax("nacho_stat_precompile_stage_total"),
                     (jlong)NachoCounterMax("nacho_stat_precompile_stage_extra")};
  jlongArray out = env->NewLongArray(7);
  if (out) env->SetLongArrayRegion(out, 0, 7, values);
  return out;
}
REX_DEFINE_APP(rehd, Rev2AndroidApp::Create);

int main(int argc, char* argv[]) {
  return RunAndroidApp(argc, argv);
}

// Runs as soon as libmain.so is loaded, before any native call from Java.
extern "C" JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM*, void*) {
  InstallCrashHandler();
  return JNI_VERSION_1_6;
}

#endif  // REX_PLATFORM_ANDROID
