#include "jpegli_core.h"

#include <cstdlib>
#include <cstring>
#include <stdexcept>

#include "lib/jpegli/encode.h"

namespace {

struct JpegliError : std::runtime_error {
  JpegliError() : std::runtime_error("jpegli") {}
};

// libjpeg's default error handler calls exit(); throw instead so the app survives.
void ThrowOnError(j_common_ptr) { throw JpegliError(); }
void Silent(j_common_ptr, int) {}

}  // namespace

bool squeeze_encode_rgba(const uint8_t* rgba, int width, int height, int stride,
                         int quality, std::vector<uint8_t>& out) {
  out.clear();
  if (rgba == nullptr || width <= 0 || height <= 0) return false;
  jpeg_compress_struct cinfo;
  jpeg_error_mgr jerr;
  std::memset(&cinfo, 0, sizeof(cinfo));
  cinfo.err = jpegli_std_error(&jerr);
  jerr.error_exit = ThrowOnError;
  jerr.emit_message = Silent;
  unsigned char* buf = nullptr;
  unsigned long size = 0;
  bool ok = false;
  std::vector<uint8_t> row(static_cast<size_t>(width) * 3);
  try {
    jpegli_create_compress(&cinfo);
    jpegli_mem_dest(&cinfo, &buf, &size);
    cinfo.image_width = width;
    cinfo.image_height = height;
    cinfo.input_components = 3;
    cinfo.in_color_space = JCS_RGB;
    jpegli_set_defaults(&cinfo);
    jpegli_set_quality(&cinfo, quality, TRUE);
    jpegli_set_progressive_level(&cinfo, 2);   // progressive: smaller files
    jpegli_start_compress(&cinfo, TRUE);
    while (cinfo.next_scanline < cinfo.image_height) {
      const uint8_t* src = rgba + static_cast<size_t>(cinfo.next_scanline) * stride;
      for (int x = 0; x < width; ++x) {
        row[x * 3 + 0] = src[x * 4 + 0];
        row[x * 3 + 1] = src[x * 4 + 1];
        row[x * 3 + 2] = src[x * 4 + 2];
      }
      JSAMPROW r = row.data();
      jpegli_write_scanlines(&cinfo, &r, 1);
    }
    jpegli_finish_compress(&cinfo);
    out.assign(buf, buf + size);
    ok = true;
  } catch (...) {
    ok = false;
  }
  jpegli_destroy_compress(&cinfo);
  if (buf) std::free(buf);
  if (!ok) out.clear();
  return ok;
}
