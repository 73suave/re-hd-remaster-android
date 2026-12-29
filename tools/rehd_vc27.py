"""Mali-only additions to the vc26 ReXGlue patch sequence."""
from pathlib import Path

# 3/4 sampling maps 4 consecutive aligned coordinates to 0,1,1,2.
# The existing conversion is applied once for each distinct sample.
KERNEL = r"""
vec4 read27(ivec2 at) {
  vec4 v = texelFetch(src_image, at, 0);
  if ((pc.flags & 2u) != 0u) {
    v.rgb = vec3(linear_to_pwl_gamma(v.r), linear_to_pwl_gamma(v.g),
                 linear_to_pwl_gamma(v.b));
  }
  if ((pc.flags & 1u) != 0u) v = v.bgra;
  return v;
}
void row27(ivec2 dst, ivec2 src, bool twice) {
  vec4 a = read27(src);
  vec4 b = read27(src + ivec2(1,0));
  vec4 c = read27(src + ivec2(2,0));
  imageStore(dst_image, dst, a);
  imageStore(dst_image, dst + ivec2(1,0), b);
  imageStore(dst_image, dst + ivec2(2,0), b);
  imageStore(dst_image, dst + ivec2(3,0), c);
  if (twice) {
    imageStore(dst_image, dst + ivec2(0,1), a);
    imageStore(dst_image, dst + ivec2(1,1), b);
    imageStore(dst_image, dst + ivec2(2,1), b);
    imageStore(dst_image, dst + ivec2(3,1), c);
  }
}
void main() {
  uvec2 offset27 = gl_GlobalInvocationID.xy * 4u;
  if (any(greaterThanEqual(offset27, pc.rect.zw))) return;
  ivec2 dst = ivec2(pc.rect.xy + offset27);
  ivec2 src = (dst >> 2) * 3;
  row27(dst, src, false);
  row27(dst + ivec2(0,1), src + ivec2(0,1), true);
  row27(dst + ivec2(0,3), src + ivec2(0,2), false);
}
"""


def apply(sdk: Path):
    src = sdk / 'src/graphics/vulkan'
    inc = sdk / 'include/rex/graphics/vulkan'
    cp, rt, pipe = [src / (x+'.cpp') for x in
                    ('command_processor','render_target_cache','pipeline_cache')]
    rh, ch = inc/'render_target_cache.h', inc/'command_processor.h'
    sh, sm = inc.parent/'shared_memory.h', src.parent/'shared_memory.cpp'
    files = {}

    def edit(p, old, new):
        if p not in files:
            files[p] = p.read_text()
        s = files[p]
        if s.count(new) == 1:
            return
        if s.count(old) != 1:
            raise SystemExit(f'vc27: expected one anchor in {p}: {old[:75]!r}')
        files[p] = s.replace(old, new, 1)

    def before(p, anchor, code):
        edit(p, anchor, code+anchor)

    before(ch, '  bool submission_open() const {', '''  bool Vc27Mali() const { return vc27_mali_; }
 private:
  bool vc27_mali_ = false;
 public:
''')
    before(cp, '#include <rex/graphics/vulkan/command_processor.h>', '#include <cstdlib>  // vc27\n')
    before(cp, '  // The unconditional inclusion of the vertex shader stage', '''  const char* vc27_requested = std::getenv("REHD_VC27");
  vc27_mali_ = device_properties.vendorID == 0x13B5u &&
               vc27_requested && vc27_requested[0] == '1';
  REXGPU_INFO("vc27: arm_active={} gpu={} driver={}", int(vc27_mali_),
              device_properties.deviceName, device_properties.driverVersion);
''')
    # Keep explicit queue flushes, waits, swaps and the fence ring. Only group
    # opportunistic primary-buffer ends while work is already in flight.
    edit(cp, '  const int32_t nacho_coalesce_ms = REXCVAR_GET(nacho_submit_coalesce_ms);',
         '''  int32_t nacho_coalesce_ms = REXCVAR_GET(nacho_submit_coalesce_ms);
  if (vc27_mali_ && nacho_coalesce_ms == 8 &&
      submissions_in_flight_fences_.size() >= 2) nacho_coalesce_ms = 16;''')
    # Delay the standalone pre-update flush. The first consumer (transfer,
    # dispatch or guest pass) still calls SubmitBarriers. Never weaken masks.
    edit(cp, '''    if (SubmitBarriers(false)) {
      nacho_stat_b13_preupdate_flush''', '''    if (!vc27_mali_ && SubmitBarriers(false)) {
      nacho_stat_b13_preupdate_flush''')
    edit(cp, '''          nacho_transfer_full_cover &&
          REXCVAR_GET(nacho_beta0153_transfer_dontcare_fullcover);''',
         '''          nacho_transfer_full_cover &&
          (vc27_mali_ || REXCVAR_GET(nacho_beta0153_transfer_dontcare_fullcover));''')

    # No change to virtual address space or GPU dirty bit rules. Reduce only
    # speculative CPU invalidation, preserving the complete fault interval.
    before(sh, '  uint32_t page_size_log2() const {', '  bool vc27_narrow_ = false;\n')
    before(src/'shared_memory.cpp', '  InitializeCommon();',
           '  vc27_narrow_ = command_processor_.Vc27Mali();\n')
    before(sm, '    if (page_first & 63) {\n      uint64_t gpu_written_start',
           '''    const uint32_t vc27_start = page_first, vc27_end = page_last;
''')
    key = '          (page_last & ~uint32_t(63)) + (std::max(rex::tzcnt(gpu_written_end), uint8_t(1)) - 1);\n    }'
    edit(sm, key, key+'''
    if (vc27_narrow_) {
      // Up to 64 KiB of lookahead per aligned block on 4K or 16K Android.
      const uint32_t mask = page_size_log2_ >= 16 ? 0u :
          ((1u << (16 - page_size_log2_)) - 1u);
      page_first = std::max(page_first, vc27_start & ~mask);
      page_last = std::min(page_last, vc27_end | mask);
    }''')

    before(rh, '  VkPipelineLayout nacho_dtex_pipeline_layout_ = VK_NULL_HANDLE;',
           '''  std::array<VkPipeline, 2> vc27_tiles_{};
  uint64_t vc27_epoch_ = 1;
  uint32_t vc27_base_ = 0, vc27_width_ = 0, vc27_rows_ = 0, vc27_pitch_ = 0;
''')
    before(rh, '    VkImageLayout current_layout() const {',
           '    uint64_t vc27_dump_ = 0;  // valid only until the next usage change\n')
    before(rh, '      current_stage_mask_ = stage_mask;', '''      if (vc27_dump_) vc27_dump_ = 0;
''')
    before(rt, '        std::vector<uint32_t> nacho_dtex_spirv;', '''        if (command_processor_.Vc27Mali() && NachoDownscale34()) {
          const auto main27 = nacho_dtex_source.find("void main()");
          std::vector<uint32_t> spv27;
          std::string err27;
          if (main27 != std::string::npos &&
              command_processor_.CompileGlslToSpirv(VK_SHADER_STAGE_COMPUTE_BIT,
                nacho_dtex_source.substr(0, main27) + R"vc27('''+KERNEL+''')vc27",
                spv27, err27)) {
            vc27_tiles_[i] = ui::vulkan::util::CreateComputePipeline(
                vulkan_device, nacho_dtex_pipeline_layout_, spv27.data(),
                sizeof(uint32_t) * spv27.size());
          }
          REXGPU_INFO("vc27: direct4x4={} format={}", int(vc27_tiles_[i] != VK_NULL_HANDLE),
                      nacho_dtex_formats[i]);
        }
''')
    before(rt, '  for (VkPipeline& nacho_dtex_pipeline : nacho_dtex_pipelines_) {',
           '''  for (auto& tile27 : vc27_tiles_) {
    if (tile27) ui::vulkan::util::DestroyAndNullHandle(dfn.vkDestroyPipeline, device, tile27);
  }
''')
    edit(rt, '''              command_processor_.BindExternalComputePipeline(
                  nacho_dtex_pipelines_[nacho_pipeline_index]);''',
         '''              const bool tile27 = vc27_tiles_[nacho_pipeline_index] &&
                  (nacho_dtex_flags & 4u) &&
                  !((resolve_info.nacho_rect_x0 | resolve_info.nacho_rect_y0 |
                     nacho_dtex_copy_width | nacho_dtex_copy_height) & 3u);
              command_processor_.BindExternalComputePipeline(tile27 ?
                  vc27_tiles_[nacho_pipeline_index] : nacho_dtex_pipelines_[nacho_pipeline_index]);''')
    key = '              nacho_dtex_groups_y = (nacho_dtex_copy_height + 7) / 8;'
    edit(rt, key, key+'''
              if (tile27) {
                nacho_dtex_groups_x = (nacho_dtex_copy_width + 31) / 32;
                nacho_dtex_groups_y = (nacho_dtex_copy_height + 31) / 32;
              }''')
    # Same live RT and exact tile rectangle, no intervening writes to either.
    # Never skip the texture/mirror operation, range tracking or resolve clear.
    before(rt, '  if (edram_buffer_usage_ == new_usage) {', '''  if (command_processor_.Vc27Mali() &&
      (new_usage == EdramBufferUsage::kComputeWrite ||
       new_usage == EdramBufferUsage::kFragmentReadWrite ||
       new_usage == EdramBufferUsage::kTransferWrite)) ++vc27_epoch_;
''')
    before(rt, '  // Clear previously set temporary indices.\n  for (const ResolveCopyDumpRectangle& rectangle : dump_rectangles_) {',
           '''  VulkanRenderTarget* vc27_rt = nullptr;
  if (command_processor_.Vc27Mali() && dump_rectangles_.size() == 1) {
    const auto& one = dump_rectangles_.front();
    if (one.row_first == 0 && one.rows == dump_rows && one.row_first_start == 0 &&
        one.row_last_end == dump_row_length_used) {
      vc27_rt = static_cast<VulkanRenderTarget*>(one.render_target);
      if (vc27_rt->vc27_dump_ == vc27_epoch_ && vc27_epoch_ &&
          edram_buffer_usage_ == EdramBufferUsage::kComputeRead &&
          vc27_rt->current_layout() == VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL &&
          dump_base == vc27_base_ && dump_row_length_used == vc27_width_ &&
          dump_rows == vc27_rows_ && dump_pitch == vc27_pitch_) return true;
    }
  }
''')
    before(rt, '  return all_pipelines_available;\n}\n\n}  // namespace rex::graphics::vulkan',
           '''  if (vc27_rt && all_pipelines_available) {
    vc27_rt->vc27_dump_ = vc27_epoch_;
    vc27_base_ = dump_base;
    vc27_width_ = dump_row_length_used;
    vc27_rows_ = dump_rows;
    vc27_pitch_ = dump_pitch;
  }
''')

    # Keep the portable native XPSo/XSH inputs. Scope opaque binary blobs
    # and vc19 journals by the actual device, not by a launcher label.
    before(pipe, '  auto shader_storage_root = cache_root / "shaders";', '''
  auto vc27_dir = cache_root;
  if (command_processor_.Vc27Mali()) {
    const auto& gpu27 = command_processor_.GetVulkanDevice()->properties();
    auto dir27 = cache_root / fmt::format("vk27-{:08x}-{:08x}-{:08x}",
        gpu27.vendorID, gpu27.deviceID, gpu27.driverVersion);
    std::error_code ec27;
    std::filesystem::create_directories(dir27, ec27);
    if (!ec27) vc27_dir = dir27;
  }
''')
    edit(pipe, '        cache_root / "vk_pipeline_cache.bin";',
         '        vc27_dir / "vk_pipeline_cache.bin";')
    edit(pipe, '  const auto vc19_path = cache_root / fmt::format(',
         '  const auto vc19_path = vc27_dir / fmt::format(')
    before(pipe, '  // REHD_VC19_READ', '''  // Import portable descriptions once. The vc19 reader validates hashes,
  // API version and device requirements before merging. Never import driver blobs.
  if (vc27_dir != cache_root) {
    const auto name27 = fmt::format("vc19-{:08X}-{}-{:08X}-{}.pso",
        title_id, pipeline_storage_magic_api, pipeline_storage_version_swapped,
        sizeof(PipelineStoredDescription));
    std::error_code ec27;
    if (!std::filesystem::exists(vc27_dir / name27, ec27) && !ec27) {
      std::filesystem::copy_file(cache_root / name27, vc27_dir / name27,
                                 std::filesystem::copy_options::skip_existing, ec27);
    }
  }
''')
    edit(pipe, 'std::filesystem::directory_iterator(cache_root, nacho_ec)',
         'std::filesystem::directory_iterator(vc27_dir, nacho_ec)')
    # Age cold textures sooner only when resident data exceeds the soft
    # target. Leave the hard limit and all in-flight protections unchanged.
    before(inc.parent/'pipeline/texture/cache.h','  struct TextureKey {',
           '  bool vc27_age_ = false;\n')
    key = 'bool VulkanTextureCache::Initialize() {'
    edit(src/'texture_cache.cpp', key, key+'\n  vc27_age_ = command_processor_.Vc27Mali();')
    key = '  uint32_t limit_soft_lifetime = REXCVAR_GET(texture_cache_memory_limit_soft_lifetime) * 1000;'
    edit(src.parent/'pipeline/texture/cache.cpp', key, key+'''
  if (vc27_age_ && limit_soft_lifetime > 45000u) limit_soft_lifetime = 45000u;''')
    # vc28. All edits validated in memory before writing the SDK.
    before(ch, '  bool Vc27Mali() const {', '''  bool Vc28Mali() const { return vc28_mali_; }
 private:
  bool vc28_mali_ = false;
 public:
''')
    before(cp, '  const char* vc27_requested =', '''  const char* request28 = std::getenv("REHD_VC28");
''')
    key = '  // fullDrawIndexUint32 is not supported.'
    # Insert after vc27's full anchor, outside its idempotence check.
    line = next(x for x in files[cp].splitlines() if x.startswith(key))
    edit(cp, line+'\n', line+'''
  vc28_mali_ = vc27_mali_ && request28 && request28[0] == '1';
  REXGPU_INFO("vc28: arm_active={} fence_limit={} coalesce_reverted={}",
              int(vc28_mali_), vc28_mali_ ? 3 : 0, int(vc28_mali_));
''')
    before(cp, '  if (nacho_coalesce_ms > 0) {', '''  if (vc28_mali_ && nacho_coalesce_ms == 16 &&
      REXCVAR_GET(nacho_submit_coalesce_ms) == 8) nacho_coalesce_ms = 8;
''')
    before(cp, '  CheckSubmissionFenceAndDeviceLoss(await_submission);', '''  if (vc28_mali_) {
    // Leave the storage ring intact. Only block on already submitted work.
    if (is_opening_frame && frame_current_ > 2)
      await_submission = std::max<uint64_t>(await_submission,
          closed_frame_submissions_[(frame_current_ - 2) % kMaxFramesInFlight]);
    if (!submission_open_ && submissions_in_flight_fences_.size() >= 3)
      await_submission = std::max<uint64_t>(await_submission, GetCurrentSubmission() - 3);
  }
''')
    stats = 'guest peak empty draw dump reuse direct mirror subset'.split()
    before(cp, 'extern "C" std::atomic<unsigned long long> nacho_stat_draws;',
           ''.join('extern "C" __attribute__((visibility("default"))) std::atomic<unsigned long long> vc28_'+n+'{0};\n' for n in stats))
    before(rt,'extern "C" std::atomic<unsigned long long> nacho_stat_resolves;',
           ''.join('extern "C" std::atomic<unsigned long long> vc28_'+n+';\n' for n in stats[4:]))
    before(cp, '    fences_free_.pop_back();\n\n    submission_open_ = false;', '''    if (vc28_mali_) {
      const auto n28 = submissions_in_flight_fences_.size();
      auto old28 = vc28_peak.load(std::memory_order_relaxed);
      while (old28 < n28 && !vc28_peak.compare_exchange_weak(
             old28, n28, std::memory_order_relaxed)) {}
    }
''')
    before(cp, '    closed_frame_submissions_[(frame_current_++)', '''    if (vc28_mali_) vc28_guest.fetch_add(1, std::memory_order_relaxed);
''')
    before(cp, '  // Two iterations because a submission (even the current one', '''  if (vc28_mali_ && is_rasterization_done && !memexport_writes_possible) {
    draw_util::Scissor s28;
    draw_util::GetScissor(regs, s28);
    if (!s28.extent[0] || !s28.extent[1]) {
      vc28_empty.fetch_add(1, std::memory_order_relaxed);
      return true;
    }
  }
''')
    for cmd in ('CmdVkDraw(', 'CmdVkDrawIndexed('):
        before(cp,'    deferred_command_buffer_.'+cmd+'primitive_processing_result.',
               '    if (vc28_mali_) vc28_draw.fetch_add(1, std::memory_order_relaxed);\n')
    # Never merge overlapping accesses or layout transitions. Explicit finite
    # buffer ranges can be tested without overflowing offset + size.
    edit(cp,'bool NachoBarrierRangesShareResource(\n','bool NachoBarrierRangesShareResource(bool ranges28,\n')
    edit(cp,'if (NachoBarrierRangesShareResource(\n','if (NachoBarrierRangesShareResource(vc28_mali_,\n')
    before(cp,'      if (buffer_barriers[i].buffer == buffer_barriers[j].buffer) {','''      if (ranges28 && buffer_barriers[i].buffer == buffer_barriers[j].buffer) {
        const auto& a = buffer_barriers[i];
        const auto& b = buffer_barriers[j];
        if (a.srcQueueFamilyIndex == VK_QUEUE_FAMILY_IGNORED &&
            a.dstQueueFamilyIndex == VK_QUEUE_FAMILY_IGNORED &&
            b.srcQueueFamilyIndex == VK_QUEUE_FAMILY_IGNORED &&
            b.dstQueueFamilyIndex == VK_QUEUE_FAMILY_IGNORED &&
            a.size != VK_WHOLE_SIZE && b.size != VK_WHOLE_SIZE &&
            (a.offset <= b.offset ? b.offset - a.offset >= a.size :
                                    a.offset - b.offset >= b.size)) continue;
      }
''')
    # FIFO remains on. Allow the SDK's synchronous guest-output path when
    # there are no UI drawers. Keep the separate-present-device path intact.
    vp = sdk/'src/ui/vulkan/vulkan_presenter.cpp'
    anchor = '  is_vsync_implicit_out = paint_context_.swapchain_is_fifo;\n  return SurfacePaintConnectResult::kSuccess;'
    edit(vp,anchor,'''  // vc28: this output is only a thread-selection hint to Presenter.
  const char* req28 = std::getenv("REHD_VC28");
  const char* req27 = std::getenv("REHD_VC27");
  const bool immediate28 = vulkan_device_->properties().vendorID == 0x13B5u &&
      req28 && *req28 == '1' && req27 && *req27 == '1';
  vc28_guest_fifo.store(immediate28, std::memory_order_relaxed);
  is_vsync_implicit_out = paint_context_.swapchain_is_fifo;
  if (immediate28) REXLOG_INFO("vc28: guest_present_allowed=1 fifo={}",
                               int(paint_context_.swapchain_is_fifo));
  return SurfacePaintConnectResult::kSuccess;''')
    before(vp, '#include <algorithm>',
           '#include <cstdlib>  // vc28\n')
    # Subsets of the last full, single-owner dump. No wrap or reinterpretation.
    before(rt, '  VulkanRenderTarget* vc27_rt = nullptr;', '''  if (command_processor_.Vc28Mali() && dump_rectangles_.size() == 1 &&
      dump_pitch && dump_pitch == vc27_pitch_ && vc27_width_ <= dump_pitch &&
      dump_base >= vc27_base_ && dump_rows && dump_row_length_used &&
      uint64_t(vc27_base_) + uint64_t(vc27_rows_) * dump_pitch <= xenos::kEdramTileCount) {
    const auto& sub28 = dump_rectangles_.front();
    auto* rt28 = static_cast<VulkanRenderTarget*>(sub28.render_target);
    const auto delta28 = dump_base - vc27_base_;
    if (sub28.row_first == 0 && sub28.rows == dump_rows && !sub28.row_first_start &&
        sub28.row_last_end == dump_row_length_used &&
        uint64_t(delta28 % dump_pitch) + dump_row_length_used <= vc27_width_ &&
        uint64_t(delta28 / dump_pitch) + dump_rows <= vc27_rows_ &&
        rt28->vc27_dump_ == vc27_epoch_ && vc27_epoch_ &&
        edram_buffer_usage_ == EdramBufferUsage::kComputeRead &&
        rt28->current_layout() == VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL) {
      vc28_subset.fetch_add(1, std::memory_order_relaxed);
      return true;
    }
  }
''')
    before(rt,'      command_buffer.CmdVkDispatch(\n          (draw_resolution_scale_x() *',
           '      if (command_processor_.Vc28Mali()) vc28_dump.fetch_add(1, std::memory_order_relaxed);\n')
    # One ticket per live image. A new ticket supersedes all prior copies,
    # including partial writes. Never test by raw pointer or VkImage identity.
    th, tc = inc/'texture_cache.h', src/'texture_cache.cpp'
    before(inc.parent/'pipeline/texture/cache.h','    uint64_t nacho_direct_resolve_generation() const {',
           '    uint64_t vc28_ticket = 0;\n')
    before(th, '  uint64_t NachoBumpDirectResolveGeneration(void* texture);',
           '''  uint64_t& Vc28Ticket(void* texture);
''')
    before(tc, 'uint64_t VulkanTextureCache::NachoBumpDirectResolveGeneration(void* texture) {',
           '''uint64_t& VulkanTextureCache::Vc28Ticket(void* texture) {
  return static_cast<Texture*>(texture)->vc28_ticket;
}

''')
    before(tc,'  return static_cast<Texture*>(texture)->NachoBumpDirectResolveGeneration();',
           '  if (command_processor_.Vc28Mali()) Vc28Ticket(texture) = 0;\n')
    before(tc, '  nacho_stat_texture_loads.fetch_add(1, std::memory_order_relaxed);',
           '  if (command_processor_.Vc28Mali()) texture.vc28_ticket = 0;\n')
    before(rh,'    uint64_t vc27_dump_ = 0;', '''    uint64_t vc28_ticket = 0;
    uint32_t vc28_flags = 0, vc28_x = 0, vc28_y = 0, vc28_w = 0, vc28_h = 0;
''')
    before(rh,'      if (vc27_dump_) vc27_dump_ = 0;', '      if (vc28_ticket) vc28_ticket = 0;\n')
    edit(rt,'          if (nacho_dtex_ok && nacho_dtex_compute) {','''          auto* src28 = nacho_dtex_source_rt;
          const bool eligible28 = command_processor_.Vc28Mali() && nacho_skip_mirror &&
              nacho_dtex_ok && nacho_dtex_compute && src28 &&
              nacho_dtex_candidate_count == 1 && !nacho_dtex_candidate.mip_max_level;
          const bool same28 = eligible28 && !nacho_dtex_candidate.base_outdated &&
              src28->vc28_ticket &&
              src28->vc28_ticket == texture_cache.Vc28Ticket(nacho_dtex_candidate.texture) &&
              src28->current_layout() == VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL &&
              src28->vc28_flags == nacho_dtex_flags &&
              src28->vc28_x == resolve_info.nacho_rect_x0 &&
              src28->vc28_y == resolve_info.nacho_rect_y0 &&
              src28->vc28_w == nacho_dtex_copy_width && src28->vc28_h == nacho_dtex_copy_height;
          if (same28) {
            // Preserve the logical write, watches, readback poison and guest clear.
            const auto keep28 = src28->vc28_ticket;
            nacho_dtex_generation = texture_cache.NachoBumpDirectResolveGeneration(
                nacho_dtex_candidate.texture);
            texture_cache.Vc28Ticket(nacho_dtex_candidate.texture) = keep28;
            nacho_dtex_emitted = true;
            vc28_reuse.fetch_add(1, std::memory_order_relaxed);
          } else if (nacho_dtex_ok && nacho_dtex_compute) {''')
    edit(rt,'              nacho_dtex_kind == 0) {\n            nacho_stat_downscale_direct_emit_fail',
            '              nacho_dtex_kind == 0 && !same28) {\n            nacho_stat_downscale_direct_emit_fail')
    before(rt,'          } else if (nacho_dtex_kind == 2) {','''            if (command_processor_.Vc28Mali()) vc28_direct.fetch_add(1, std::memory_order_relaxed);
            if (eligible28) {
              static std::atomic<uint64_t> serial28{0};
              src28->vc28_ticket = serial28.fetch_add(1, std::memory_order_relaxed) + 1;
              texture_cache.Vc28Ticket(nacho_dtex_candidate.texture) = src28->vc28_ticket;
              src28->vc28_flags = nacho_dtex_flags;
              src28->vc28_x = resolve_info.nacho_rect_x0;
              src28->vc28_y = resolve_info.nacho_rect_y0;
              src28->vc28_w = nacho_dtex_copy_width;
              src28->vc28_h = nacho_dtex_copy_height;
            }
''')
    before(rt, '          if (!nacho_skip_mirror) {  // NACHO_ALFA13\n            command_buffer.CmdVkDispatch(copy_group_count_x,',
           '          if (!nacho_skip_mirror && command_processor_.Vc28Mali()) vc28_mirror.fetch_add(1, std::memory_order_relaxed);\n')
    # Don't keep or merge byte-identical driver blobs. Prime the calling
    # thread even when the journal is empty, before gameplay starts.
    before(pipe, '                nacho_extra_bytes += nacho_blob.size();', '''                if (command_processor_.Vc28Mali() &&
                    (nacho_blob == nacho_seed ||
                     std::find(nacho_extra_seeds.begin(), nacho_extra_seeds.end(),
                               nacho_blob) != nacho_extra_seeds.end())) {
                  std::fclose(nacho_file);
                  continue;
                }
''')
    before(pipe,'  auto shader_storage_shareable_root = shader_storage_root / "shareable";',
           '''  if (command_processor_.Vc28Mali()) {
    const auto cache28 = NachoThreadPipelineCache(command_processor_.GetVulkanDevice());
    REXGPU_INFO("vc28: driver_cache_ready={}", int(cache28 != VK_NULL_HANDLE));
  }
''')
    # Existing LRU is submission-aware. Shorten cold retention only well above
    # the soft budget. No reduction to the hard ceiling or hot working set.
    before(inc.parent/'pipeline/texture/cache.h','  bool vc27_age_ = false;',
           '  bool vc28_age_ = false;\n')
    key = '  vc27_age_ = command_processor_.Vc27Mali();'
    edit(tc,key,key+'\n  vc28_age_ = command_processor_.Vc28Mali();')
    key = '    if (!limit_hard_exceeded && (texture->last_usage_time() + limit_soft_lifetime) > current_time) {'
    edit(src.parent/'pipeline/texture/cache.cpp',key,'''    const uint32_t cold28 = vc28_age_ &&
        total_host_memory_usage_mb > uint64_t(limit_soft_mb) + 128 &&
        limit_soft_lifetime > 20000u ? 20000u : limit_soft_lifetime;
    if (!limit_hard_exceeded && (texture->last_usage_time() + cold28) > current_time) {''')
    ui = sdk/'src/ui/presenter.cpp'
    before(vp, 'namespace rex {\nnamespace ui {\nnamespace vulkan {',
           'extern "C" std::atomic<bool> vc28_guest_fifo;\n')
    before(ui,'// NACHO_PACING: FPS cap + frame generation',
           'extern "C" __attribute__((visibility("default"))) std::atomic<bool> vc28_guest_fifo{false};\n')
    edit(ui,'  if (surface_paint_connection_has_implicit_vsync_) {',
         '''  if (surface_paint_connection_has_implicit_vsync_ &&
      !vc28_guest_fifo.load(std::memory_order_relaxed)) {''')
    before(ui,'    if (spin_from > now) {','''    if (vc28_guest_fifo.load(std::memory_order_relaxed)) {
      std::this_thread::sleep_until(nacho_next_deadline);
    } else {
''')
    before(ui,'    nacho_stage_pace_ns.fetch_add(', '    }  // vc28 legacy yield loop\n')
    before(ui,'          paint_result = PaintAndPresent(false);','''          if (vc28_guest_fifo.load(std::memory_order_relaxed)) {
            static bool first28 = true;
            if (first28) {
              first28 = false;
              REXLOG_INFO("vc28: guest_present_entered=1");
            }
          }
''')
    before(vp, '  // NACHO_FENCE67: decide present-device mode for this connection.',
           '  vc28_guest_fifo.store(false, std::memory_order_relaxed);\n')
    for p, s in files.items():
        if s != p.read_text():
            p.write_text(s)
