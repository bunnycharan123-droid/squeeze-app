#pragma once
#include <cstdint>
#include <vector>

// Encodes an RGBA_8888 image with Google's jpegli encoder.
// Returns false (and leaves out empty) if anything goes wrong.
bool squeeze_encode_rgba(const uint8_t* rgba, int width, int height, int stride,
                         int quality, std::vector<uint8_t>& out);
