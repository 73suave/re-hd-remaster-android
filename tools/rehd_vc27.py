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
    for p, s in files.items():
        if s != p.read_text():
            p.write_text(s)
