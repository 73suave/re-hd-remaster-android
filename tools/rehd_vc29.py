"""Reversible final layer after the vc28 SDK transformations."""
from pathlib import Path

def changes():
    v = 'src/graphics/vulkan/'
    h = 'include/rex/graphics/vulkan/'
    cp, rt, pc = (v+n+'.cpp' for n in ('command_processor','render_target_cache','pipeline_cache'))
    ch, rh = h+'command_processor.h', h+'render_target_cache.h'
    ui, vp = 'src/ui/presenter.cpp', 'src/ui/vulkan/vulkan_presenter.cpp'
    th = 'include/rex/graphics/pipeline/shader/spirv_translator.h'
    tr = 'src/graphics/pipeline/shader/spirv_translator.cpp'
    ops = {}
    def sub(p, a, b, count=1):
        ops.setdefault(p, []).append((a,b,count))
    def before(p, a, b):
        sub(p,a,b+a)
    before(ch,'  bool Vc28Mali() const', '''  bool Vc29() const { return vc29_; }
  bool Half29() const { return half29_; }
 private:
  bool vc29_ = false, half29_ = false;
 public:
''')
    before(cp,'  REXGPU_INFO("vc28: arm_active=', '''  const char* req29 = std::getenv("REHD_VC29");
  vc29_ = vc28_mali_ && req29 && (*req29 == '1' || *req29 == '2');
  half29_ = vc29_ && *req29 == '1' && REXCVAR_GET(nacho_downscale_3_4);
  REXGPU_INFO("vc29: arm_active={} half={} max_cp_fences={}", int(vc29_), int(half29_),
              vc29_ ? 2 : (vc28_mali_ ? 3 : 0));
''')
    sub(cp,'    REXGPU_INFO("NACHO_DOWNSCALE34: host RT 3/4', '''    if (half29_) REXGPU_INFO("vc29: host=640x360 guest=1280x720");
    else REXGPU_INFO("NACHO_DOWNSCALE34: host RT 3/4''')
    sub(cp,'return (samples * 16 + 8) / 9;', 'return half29_ ? samples * 4 : (samples * 16 + 8) / 9;')
    sub(cp,'*= 0.75f;', '*= (half29_ ? 0.5f : 0.75f);',5)
    sub(cp,'auto nacho_h34 = [](uint32_t v) { return (3 * v + 1) >> 2; };',
        'auto nacho_h34 = [this](uint32_t v) { return half29_ ? (v >> 1) : ((3 * v + 1) >> 2); };')
    # Same rounding as the programmed scissor, including odd origins.
    sub(cp,'    if (!s28.extent[0] || !s28.extent[1]) {','''    auto edge29 = [this](uint32_t n) {
      return half29_ ? n >> 1 : (3 * n + 1) >> 2;
    };
    if (!s28.extent[0] || !s28.extent[1] ||
        (vc29_ && REXCVAR_GET(nacho_downscale_3_4) &&
         (edge29(s28.offset[0]) == edge29(s28.offset[0]+s28.extent[0]) ||
          edge29(s28.offset[1]) == edge29(s28.offset[1]+s28.extent[1])))) {''')
    sub(cp,'''    if (!submission_open_ && submissions_in_flight_fences_.size() >= 3)
      await_submission = std::max<uint64_t>(await_submission, GetCurrentSubmission() - 3);''',
        '''    const uint64_t limit29 = vc29_ ? 2 : 3;
    if (!submission_open_ && submissions_in_flight_fences_.size() >= limit29)
      await_submission = std::max<uint64_t>(await_submission, GetCurrentSubmission() - limit29);''')
    # All callers of the host-coordinate helpers are instance methods.
    sub(rt,'inline uint32_t NachoHost34(uint32_t guest) {','''inline uint32_t NachoHost34(uint32_t guest, bool half) {
  if (half) return guest >> 1;''')
    sub(rt,'NachoHost34Extent(uint32_t guest_offset,','NachoHost34Extent(bool half, uint32_t guest_offset,')
    sub(rt,'NachoHost34(guest_offset + guest_extent)', 'NachoHost34(guest_offset + guest_extent, half)')
    sub(rt,'NachoHost34(guest_offset);','NachoHost34(guest_offset, half);')
    for field in ['resolve_clear_rectangle->','nacho_rects[nacho_j].','stencil_clear_rectangle.']:
        for axis in 'xy':
            old = field+axis+'_pixels'
            sub(rt,'NachoHost34('+old+')','NachoHost34('+old+', command_processor_.Half29())')
    sub(rt,'= NachoHost34Extent(', '= NachoHost34Extent(command_processor_.Half29(), ',2)
    sub(rt,'NachoHost34Extent(nacho_rects','NachoHost34Extent(command_processor_.Half29(), nacho_rects',2)
    sub(rt,'NachoHost34Extent(stencil_clear','NachoHost34Extent(command_processor_.Half29(), stencil_clear',2)
    sub(rt,' * 3 / 4', ' * (command_processor_.Half29() ? 2u : 3u) / 4',6)
    sub(rt,'* nacho_sy / 6;', '* nacho_sy / (command_processor_.Half29() ? 4u : 6u);')
    sub(rt,'*= 0.75f;', '*= (command_processor_.Half29() ? 0.5f : 0.75f);',2)
    sub(rt,'tile_width_samples = 60;', 'tile_width_samples = command_processor_.Half29() ? 40 : 60;')
    sub(rt,'tile_height_samples = 12;', 'tile_height_samples = command_processor_.Half29() ? 8 : 12;')
    sub(rt,'nacho_host_tile_w = (60 >>','nacho_host_tile_w = ((command_processor_.Half29() ? 40 : 60) >>')
    sub(rt,'builder.makeUintConstant(12),\n                            source_tile_index_y)',
           'builder.makeUintConstant(command_processor_.Half29() ? 8 : 12),\n                            source_tile_index_y)')
    sub(rt,'auto nacho_map34 = [&](spv::Id guest) {','''auto nacho_map34 = [&](spv::Id guest) {
      if (command_processor_.Half29()) return builder.createBinOp(
          spv::OpShiftRightLogical, type_uint, guest, builder.makeUintConstant(1));''')
    # These GLSL literals are compiled once on device. Reject changed templates.
    before(rt,'        if (command_processor_.Vc27Mali() && NachoDownscale34()) {','''        if (command_processor_.Half29()) {
          const std::string old29 = "ivec2((3 * coord + 1) >> 2)";
          auto at29 = nacho_dtex_source.find(old29);
          if (at29 == std::string::npos) return false;
          nacho_dtex_source.replace(at29, old29.size(), "ivec2(coord >> 1)");
        }
''')
    sub(rt,'nacho_dtex_source.substr(0, main27) + R"vc27(','''nacho_dtex_source.substr(0, main27) + (command_processor_.Half29() ?
                R"vc29(
void main() {
  ivec2 dst = ivec2(pc.rect.xy + gl_GlobalInvocationID.xy * 4u);
  if (any(greaterThanEqual(gl_GlobalInvocationID.xy * 4u, pc.rect.zw))) return;
  for (int j=0; j<2; ++j) for (int i=0; i<2; ++i) {
    ivec2 d = dst + 2*ivec2(i,j);
    vec4 v = texelFetch(src_image, d >> 1, 0);
    if ((pc.flags & 2u) != 0u) v.rgb = vec3(linear_to_pwl_gamma(v.r),
      linear_to_pwl_gamma(v.g), linear_to_pwl_gamma(v.b));
    if ((pc.flags & 1u) != 0u) v = v.bgra;
    imageStore(dst_image,d,v);
    imageStore(dst_image,d+ivec2(1,0),v);
    imageStore(dst_image,d+ivec2(0,1),v);
    imageStore(dst_image,d+ivec2(1),v);
  }
}
)vc29" : R"vc27(''')
    sub(rt,')vc27",\n                spv27',')vc27"),\n                spv27')
    before(rt,'        std::vector<uint32_t> nacho_spirv;\n        std::string nacho_error;\n        if (!command_processor_.CompileGlslToSpirv(\n                VK_SHADER_STAGE_COMPUTE_BIT, nacho_hds,', '''        if (command_processor_.Half29()) {
          auto replace29 = [&](const std::string& a, const std::string& b) {
            size_t pos = 0, n = 0;
            while ((pos = nacho_hds.find(a, pos)) != std::string::npos) {
              nacho_hds.replace(pos, a.size(), b);
              pos += b.size();
              ++n;
            }
            return n;
          };
          if (replace29("local_size_y = 6", "local_size_y = 4") != 1 ||
              replace29(" * 6u * samples_", " * 4u * samples_") != 3 ||
              replace29("60u", "40u") != 3 || replace29("12u", "8u") != 2 ||
              replace29("720u", "320u") != 1) return false;
        }
''')
    sub(th,'bool nacho_downscale_3_4 = false)', 'bool nacho_downscale_3_4 = false, bool half29 = false)')
    sub(th,'nacho_downscale_3_4_(nacho_downscale_3_4),','nacho_downscale_3_4_(nacho_downscale_3_4), half29_(half29),')
    sub(th,'bool nacho_downscale_3_4_;','bool nacho_downscale_3_4_; bool half29_;')
    sub(tr,'builder_->makeFloatConstant(4.0f / 3.0f)', 'builder_->makeFloatConstant(half29_ ? 2.0f : 4.0f / 3.0f)',2)
    sub(pc,'REXCVAR_GET(nacho_downscale_3_4));','REXCVAR_GET(nacho_downscale_3_4), command_processor_.Half29());',2)
    # VC28 kept only the last destination per RT and cleared it on any read.
    # Keep a content serial and one covered rectangle per live destination.
    tc = v+'texture_cache.cpp'
    tex = 'include/rex/graphics/pipeline/texture/cache.h'
    before(rh, '    uint64_t vc28_ticket = 0;', '''    uint64_t serial29 = 0;
''')
    before(rh, '      if (vc28_ticket) vc28_ticket = 0;', '''      if (serial29 && !(access_mask == VK_ACCESS_SHADER_READ_BIT &&
          layout == VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL)) serial29 = 0;
''')
    before(tex,'    uint64_t vc28_ticket = 0;', '''    uint32_t rect29[5]{};
''')
    before(h+'texture_cache.h','  uint64_t& Vc28Ticket(void* texture);','''  uint32_t* Rect29(void* texture);
''')
    before(tc, 'uint64_t& VulkanTextureCache::Vc28Ticket(void* texture) {','''uint32_t* VulkanTextureCache::Rect29(void* texture) {
  return static_cast<Texture*>(texture)->rect29;
}
''')
    sub(rt,'const bool same28 = eligible28 &&','const bool legacy29 = !command_processor_.Vc29() && eligible28 &&')
    before(rt,'          if (same28) {','''          auto* rect29 = command_processor_.Vc29() && eligible28 ?
              texture_cache.Rect29(nacho_dtex_candidate.texture) : nullptr;
          const bool hit29 = rect29 && src28->serial29 &&
              !nacho_dtex_candidate.base_outdated &&
              src28->current_layout() == VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL &&
              src28->serial29 == texture_cache.Vc28Ticket(nacho_dtex_candidate.texture) &&
              rect29[0] == nacho_dtex_flags &&
              resolve_info.nacho_rect_x0 >= rect29[1] && resolve_info.nacho_rect_y0 >= rect29[2] &&
              uint64_t(resolve_info.nacho_rect_x0) + nacho_dtex_copy_width <=
                  uint64_t(rect29[1]) + rect29[3] &&
              uint64_t(resolve_info.nacho_rect_y0) + nacho_dtex_copy_height <=
                  uint64_t(rect29[2]) + rect29[4];
          const bool same28 = hit29 || legacy29;
''')
    sub(rt,'const auto keep28 = src28->vc28_ticket;', 'const auto keep28 = hit29 ? src28->serial29 : src28->vc28_ticket;')
    sub(rt,'            if (eligible28) {\n              static std::atomic<uint64_t> serial28',
        '''            if (rect29) {
              static std::atomic<uint64_t> next29{0};
              if (!src28->serial29) src28->serial29 = next29.fetch_add(1, std::memory_order_relaxed)+1;
              texture_cache.Vc28Ticket(nacho_dtex_candidate.texture) = src28->serial29;
              rect29[0] = nacho_dtex_flags;
              rect29[1] = resolve_info.nacho_rect_x0;
              rect29[2] = resolve_info.nacho_rect_y0;
              rect29[3] = nacho_dtex_copy_width;
              rect29[4] = nacho_dtex_copy_height;
            } else if (eligible28) {
              static std::atomic<uint64_t> serial28''')
    # Extended merge only if the same image has disjoint explicit mip levels.
    sub(cp,'NachoBarrierRangesShareResource(bool ranges28,','NachoBarrierRangesShareResource(bool ranges28, bool ranges29,')
    sub(cp,'NachoBarrierRangesShareResource(vc28_mali_,','NachoBarrierRangesShareResource(vc28_mali_, vc29_,')
    before(cp,'      if (image_barriers[i].image == image_barriers[j].image) {','''      if (ranges29 && image_barriers[i].image == image_barriers[j].image) {
        const auto& a = image_barriers[i];
        const auto& b = image_barriers[j];
        const auto& x = a.subresourceRange;
        const auto& y = b.subresourceRange;
        if (a.srcQueueFamilyIndex == VK_QUEUE_FAMILY_IGNORED &&
            a.dstQueueFamilyIndex == VK_QUEUE_FAMILY_IGNORED &&
            b.srcQueueFamilyIndex == VK_QUEUE_FAMILY_IGNORED &&
            b.dstQueueFamilyIndex == VK_QUEUE_FAMILY_IGNORED &&
            x.levelCount != VK_REMAINING_MIP_LEVELS && y.levelCount != VK_REMAINING_MIP_LEVELS &&
            (uint64_t(x.baseMipLevel)+x.levelCount <= y.baseMipLevel ||
             uint64_t(y.baseMipLevel)+y.levelCount <= x.baseMipLevel)) continue;
      }
''')
    # Separate logical resolve requests, physical copies and texture sample work.
    metrics = ['copies','blocks','texels','tiles','full']
    before(cp,'extern "C" std::atomic<unsigned long long> nacho_stat_draws;',
           ''.join('extern "C" __attribute__((visibility("default"))) std::atomic<unsigned long long> vc29_'+n+'{0};\n' for n in metrics))
    before(rt,'extern "C" std::atomic<unsigned long long> nacho_stat_resolves;',
           ''.join('extern "C" std::atomic<unsigned long long> vc29_'+n+';\n' for n in metrics))
    before(rt,'              if (tile27) {','''              if (command_processor_.Vc29() && tile27) {
                vc29_blocks.fetch_add(uint64_t(nacho_dtex_copy_width/4) *
                                      (nacho_dtex_copy_height/4), std::memory_order_relaxed);
              }
''')
    before(rt,'          if (nacho_dtex_kind == 1) {','''          if (command_processor_.Vc29() && (nacho_dtex_kind || !nacho_skip_mirror)) {
            vc29_copies.fetch_add(1, std::memory_order_relaxed);
          }
''')
    before(rt,'            vc28_reuse.fetch_add(','''            if (hit29) vc29_texels.fetch_add(uint64_t(nacho_dtex_copy_width) *
                nacho_dtex_copy_height, std::memory_order_relaxed);
''')
    # UI ownership is mandatory when drawers are registered. On that route
    # avoid waiting for both UI tick and FIFO, and bound the pending handoff.
    before(ui,'#include <dlfcn.h>  // NACHO_BETA8', '#include <condition_variable>\n')
    before(ui,'// NACHO_PACING: FPS cap + frame generation','''extern "C" __attribute__((visibility("default"))) std::atomic<bool> vc29_present{false};
extern "C" __attribute__((visibility("default"))) std::atomic<unsigned long long> vc29_replace{0};
extern "C" __attribute__((visibility("default"))) std::atomic<unsigned long long> vc29_handoff_ns{0};
namespace {
std::condition_variable ready29;
std::mutex lock29;
}
''')
    before(vp,'extern "C" std::atomic<bool> vc28_guest_fifo;', 'extern "C" std::atomic<bool> vc29_present;\n')
    before(vp,'  vc28_guest_fifo.store(false, std::memory_order_relaxed);','''  vc29_present.store(false, std::memory_order_relaxed);
''')
    before(vp,'  vc28_guest_fifo.store(immediate28, std::memory_order_relaxed);','''  const char* mode29 = std::getenv("REHD_VC29");
  vc29_present.store(immediate28 && mode29 && (*mode29=='1' || *mode29=='2'),
                     std::memory_order_relaxed);
''')
    sub(ui,'  if (!REXCVAR_GET(host_present_from_non_ui_thread)) {','''  const bool vc29 = vc29_present.load(std::memory_order_relaxed);
  if (vc29) {
    static int last29 = -1;
    const int active29 = ui_drawers_.empty() ? 1 : 0;
    if (last29 != active29) {
      last29 = active29;
      REXLOG_INFO("vc29: direct_selected={} drawers={} allow_cvar={}", active29,
                  ui_drawers_.size(), int(REXCVAR_GET(host_present_from_non_ui_thread)));
    }
    return active29 ? PaintMode::kGuestOutputThreadImmediately : PaintMode::kUIThreadOnRequest;
  }
  if (!REXCVAR_GET(host_present_from_non_ui_thread)) {''')
    sub(ui,'      WaitForUITickFromUIThread();\n\n      paint_result = PaintAndPresent(draw_ui);',
        '''      const auto pending29 = guest_output_mailbox_acquired_and_ready_.load(std::memory_order_acquire);
      if (!vc29_present.load(std::memory_order_relaxed) ||
          (pending29 & 3u) == (pending29 >> 2)) WaitForUITickFromUIThread();

      paint_result = PaintAndPresent(draw_ui);''')
    before(ui,'  uint32_t last_acquired_and_ready =\n', '''  const bool handoff29 = vc29_present.load(std::memory_order_relaxed);
  if (handoff29 && is_active) {
    auto acquired29 = [&]() {
      const auto w = guest_output_mailbox_acquired_and_ready_.load(std::memory_order_acquire);
      return (w & 3u) == (w >> 2);
    };
    if (!acquired29()) {
      // No paint, queue or lifecycle mutex held. Never wait indefinitely
      // on a paused UI, lost surface, or non-consuming drawer.
      auto start29 = std::chrono::steady_clock::now();
      std::unique_lock<std::mutex> guard29(lock29);
      ready29.wait_for(guard29, std::chrono::milliseconds(8), acquired29);
      vc29_handoff_ns.fetch_add(std::chrono::duration_cast<std::chrono::nanoseconds>(
          std::chrono::steady_clock::now()-start29).count(), std::memory_order_relaxed);
    }
  }
''')
    before(ui,'  uint32_t last_acquired = last_acquired_and_ready & 3;', '''  if (handoff29 && (last_acquired_and_ready & 3u) != (last_acquired_and_ready >> 2))
    vc29_replace.fetch_add(1, std::memory_order_relaxed);
''')
    before(ui,'  uint32_t mailbox_index = desired_acquired_and_ready & 3;', '''  if (vc29_present.load(std::memory_order_relaxed)) {
    std::lock_guard<std::mutex> guard29(lock29);
    ready29.notify_one();
  }
''')
    # A host RT has one stamp per read-only lifetime. Track physical EDRAM
    # tiles, not requests. An external writer invalidates every owner.
    before(rh,'    uint64_t serial29 = 0;', '    uint64_t dump29 = 0;\n')
    before(rh,'      if (serial29 &&', '''      if (dump29 && !(access_mask == VK_ACCESS_SHADER_READ_BIT &&
          layout == VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL)) dump29 = 0;
''')
    before(rh,'  uint64_t vc27_epoch_ = 1;', '''  std::vector<uint64_t> owner29_;
  uint64_t dumpStamp29_ = 0;
  bool dumping29_ = false;
''')
    before(rt,'  if (edram_buffer_usage_ == new_usage) {','''  if (!dumping29_ && !owner29_.empty() &&
      (new_usage == EdramBufferUsage::kComputeWrite ||
       new_usage == EdramBufferUsage::kFragmentReadWrite ||
       new_usage == EdramBufferUsage::kTransferWrite)) owner29_.clear();
''')
    before(rt,'  // Clear previously set temporary indices.\n  for (const ResolveCopyDumpRectangle& rectangle : dump_rectangles_) {','''  const bool track29 = command_processor_.Vc29() && dump_pitch &&
      dump_rows && dump_row_length_used && dump_row_length_used <= dump_pitch &&
      uint64_t(dump_base) + uint64_t(dump_rows-1)*dump_pitch + dump_row_length_used
          <= xenos::kEdramTileCount;
  const bool read29 = track29 && edram_buffer_usage_ == EdramBufferUsage::kComputeRead;
  if (track29 && owner29_.empty()) owner29_.resize(xenos::kEdramTileCount, 0);
  auto valid29 = [&](const VulkanRenderTarget& r, uint32_t first, uint32_t width) {
    if (!read29 || !r.dump29 || uint64_t(first)+width > owner29_.size()) return false;
    for (uint32_t k=0; k<width; ++k) if (owner29_[first+k] != r.dump29) return false;
    return true;
  };
  if (read29) {
    bool all29 = true;
    uint64_t saved29 = 0;
    for (const auto& part : dump_rectangles_) {
      const auto& r = *static_cast<VulkanRenderTarget*>(part.render_target);
      ResolveCopyDumpRectangle::Dispatch spans[ResolveCopyDumpRectangle::kMaxDispatches];
      const auto n = part.GetDispatches(dump_pitch, dump_row_length_used, spans);
      for (uint32_t j=0; j<n && all29; ++j) {
        for (uint32_t y=0; y<spans[j].height_tiles; ++y) {
          if (!valid29(r,dump_base+spans[j].offset+y*dump_pitch,spans[j].width_tiles)) {
            all29=false;
            break;
          }
          saved29+=spans[j].width_tiles;
        }
      }
      if (!all29) break;
    }
    if (all29 && saved29) {
      vc29_tiles.fetch_add(saved29,std::memory_order_relaxed);
      vc29_full.fetch_add(1,std::memory_order_relaxed);
      return true;
    }
  }
''')
    sub(rt,'''  UseEdramBuffer(EdramBufferUsage::kComputeWrite);
  dump_invocations_.clear();''','''  dumping29_=track29;
  UseEdramBuffer(EdramBufferUsage::kComputeWrite);
  dumping29_=false;
  dump_invocations_.clear();''')
    sub(rt,'      const ResolveCopyDumpRectangle::Dispatch& dispatch = dispatches[i];','''      auto dispatch = dispatches[i];
      if (track29) {
        const auto original = dispatch.height_tiles;
        auto row29 = [&](uint32_t row) {
          return dump_base+dispatch.offset+row*dump_pitch;
        };
        // Trim complete rows only. Never generate extra dispatches for holes.
        while (dispatch.height_tiles && valid29(vulkan_rt,row29(0),dispatch.width_tiles)) {
          dispatch.offset += dump_pitch;
          --dispatch.height_tiles;
        }
        while (dispatch.height_tiles &&
               valid29(vulkan_rt,row29(dispatch.height_tiles-1),dispatch.width_tiles))
          --dispatch.height_tiles;
        if (dispatch.height_tiles != original)
          vc29_tiles.fetch_add(uint64_t(original-dispatch.height_tiles)*dispatch.width_tiles,
                               std::memory_order_relaxed);
        if (!dispatch.height_tiles) continue;
        if (!vulkan_rt.dump29) vulkan_rt.dump29=++dumpStamp29_;
        for (uint32_t row=0; row<dispatch.height_tiles; ++row) {
          const uint32_t first=row29(row);
          if (uint64_t(first)+dispatch.width_tiles > owner29_.size()) {
            owner29_.clear();
            return false;
          }
          std::fill_n(owner29_.begin()+first,dispatch.width_tiles,vulkan_rt.dump29);
        }
      }''')
    before(rt,'  if (vc27_rt && all_pipelines_available) {',
           '  if (track29 && !all_pipelines_available) owner29_.clear();\n')
    # Preserve the intra-pixel sample index when mapping a multisampled axis.
    sub(rt,'''auto nacho_map34 = [&](spv::Id guest) {
      if (command_processor_.Half29()) return builder.createBinOp(
          spv::OpShiftRightLogical, type_uint, guest, builder.makeUintConstant(1));''',
        '''auto nacho_map34 = [&](spv::Id guest, bool paired29) {
      if (command_processor_.Half29()) {
        auto half = builder.createBinOp(spv::OpShiftRightLogical, type_uint,
                                        guest, builder.makeUintConstant(1));
        if (!paired29) return half;
        return builder.createBinOp(spv::OpBitwiseOr,type_uint,
            builder.createBinOp(spv::OpBitwiseAnd,type_uint,half,builder.makeUintConstant(0xFFFFFFFEu)),
            builder.createBinOp(spv::OpBitwiseAnd,type_uint,guest,builder.makeUintConstant(1)));
      }''')
    sub(rt,'nacho_map34(tile_sample_x)', 'nacho_map34(tile_sample_x,key.msaa_samples >= xenos::MsaaSamples::k4X)')
    sub(rt,'nacho_map34(tile_sample_y)', 'nacho_map34(tile_sample_y,source_is_multisampled)')
    before('include/rex/graphics/shared_memory.h','  bool vc27_narrow_ = false;', '''  bool narrow29_ = false;
  uint32_t lastFault29_ = UINT32_MAX;
''')
    before(v+'shared_memory.cpp','  vc27_narrow_ = command_processor_.Vc27Mali();',
           '  narrow29_ = command_processor_.Vc29();\n')
    sub('src/graphics/shared_memory.cpp','''      const uint32_t mask = page_size_log2_ >= 16 ? 0u :
          ((1u << (16 - page_size_log2_)) - 1u);''',
        '''      // Under the watch lock. Narrow isolated faults, keep forward
      // streams coalesced. Only restrict the speculative extension.
      uint32_t span29 = 16;
      if (narrow29_) {
        if (lastFault29_ == UINT32_MAX || physical_address_start < lastFault29_ ||
            physical_address_start-lastFault29_ > 65536u) span29 = 14;
        lastFault29_ = physical_address_last;
      }
      const uint32_t mask = page_size_log2_ >= span29 ? 0u :
          ((1u << (span29 - page_size_log2_)) - 1u);''')
    sub(cp,'int(vc28_mali_), vc28_mali_ ? 3 : 0, int(vc28_mali_)',
           'int(vc28_mali_), vc29_ ? 2 : (vc28_mali_ ? 3 : 0), int(vc28_mali_)')
    sub(rt,'if (command_processor_.Vc29() && tile27)', 'if (command_processor_.Half29() && tile27)')
    sub(rt,'void VulkanRenderTargetCache::ClearCache() {','''void VulkanRenderTargetCache::ClearCache() {
  owner29_.clear();''')
    sub(rt,'void VulkanRenderTargetCache::Shutdown(bool from_destructor) {','''void VulkanRenderTargetCache::Shutdown(bool from_destructor) {
  owner29_.clear();''')
    return ops

def transform(sdk, restore=False):
    pending = {}
    for path, ops in changes().items():
        p = Path(sdk)/path
        if restore and not p.exists():
            continue
        s = p.read_text()
        marker = '\n// REHD VC29 final layer\n'
        if s.endswith(marker) != restore:
            continue
        if restore:
            s = s[:-len(marker)]
        for a,b,n in (reversed(ops) if restore else ops):
            if restore:
                a,b=b,a
            if s.count(a)!=n:
                raise SystemExit(f'vc29 {p}: expected {n}, got {s.count(a)} for {a[:85]!r}')
            s=s.replace(a,b)
        pending[p]=s if restore else s+marker
    for p,s in pending.items():
        p.write_text(s)
