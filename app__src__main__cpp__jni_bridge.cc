#include <android/bitmap.h>
#include <jni.h>

#include <vector>

#include "jpegli_core.h"

// Kotlin: Jpegli.encode(bitmap: Bitmap, quality: Int): ByteArray?
extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_charan_squeeze_Jpegli_encode(JNIEnv* env, jclass, jobject bitmap, jint quality) {
  AndroidBitmapInfo info;
  if (AndroidBitmap_getInfo(env, bitmap, &info) != ANDROID_BITMAP_RESULT_SUCCESS) return nullptr;
  if (info.format != ANDROID_BITMAP_FORMAT_RGBA_8888) return nullptr;
  void* pixels = nullptr;
  if (AndroidBitmap_lockPixels(env, bitmap, &pixels) != ANDROID_BITMAP_RESULT_SUCCESS) return nullptr;
  std::vector<uint8_t> out;
  bool ok = squeeze_encode_rgba(static_cast<const uint8_t*>(pixels), info.width, info.height,
                                info.stride, quality, out);
  AndroidBitmap_unlockPixels(env, bitmap);
  if (!ok || out.empty()) return nullptr;
  jbyteArray arr = env->NewByteArray(static_cast<jsize>(out.size()));
  if (arr == nullptr) return nullptr;
  env->SetByteArrayRegion(arr, 0, static_cast<jsize>(out.size()), reinterpret_cast<const jbyte*>(out.data()));
  return arr;
}
