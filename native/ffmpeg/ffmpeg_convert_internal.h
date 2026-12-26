/*
 * Copyright (C) 2016 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * Modified for LilyBloom Music (2026): the media3 1.11.0 file, built against
 * librempeg rather than FFmpeg. librempeg has no libswresample, so the sample
 * format conversion swr_convert did is done by convertFrame below — only
 * ever a format change (planar -> interleaved, int/double -> float or s16),
 * never a rate or layout change, which is all media3 asked swresample for.
 */

#pragma once

// Sample-format conversion. Included at the end of ffmpeg_jni.cc, after its
// declarations and macros; not a standalone header.

static inline float sampleAt(const uint8_t* data, AVSampleFormat format,
                             int index) {
  switch (format) {
    case AV_SAMPLE_FMT_U8:
      return (static_cast<int>(data[index]) - 128) / 128.0f;
    case AV_SAMPLE_FMT_S16:
      return reinterpret_cast<const int16_t*>(data)[index] / 32768.0f;
    case AV_SAMPLE_FMT_S32:
      return static_cast<float>(
          reinterpret_cast<const int32_t*>(data)[index] / 2147483648.0);
    case AV_SAMPLE_FMT_FLT:
      return reinterpret_cast<const float*>(data)[index];
    case AV_SAMPLE_FMT_DBL:
      return static_cast<float>(reinterpret_cast<const double*>(data)[index]);
    default:
      return 0;
  }
}

static inline int16_t toS16(float value) {
  float scaled = value * 32768.0f;
  if (scaled >= 32767.0f) return 32767;
  if (scaled <= -32768.0f) return -32768;
  return static_cast<int16_t>(lrintf(scaled));
}

bool convertFrame(const AVFrame* frame, AVSampleFormat inputFormat,
                  int channelCount, AVSampleFormat outputFormat,
                  uint8_t* output) {
  const bool planar = av_sample_fmt_is_planar(inputFormat);
  const AVSampleFormat packed = av_get_packed_sample_fmt(inputFormat);
  if (packed != AV_SAMPLE_FMT_U8 && packed != AV_SAMPLE_FMT_S16 &&
      packed != AV_SAMPLE_FMT_S32 && packed != AV_SAMPLE_FMT_FLT &&
      packed != AV_SAMPLE_FMT_DBL) {
    return false;
  }
  const int samples = frame->nb_samples;
  // Already exactly what was asked for: a straight copy, which is also what
  // keeps a 16-bit source bit-exact on the 16-bit path.
  if (!planar && packed == outputFormat) {
    memcpy(output, frame->data[0],
           (size_t)samples * channelCount * av_get_bytes_per_sample(packed));
    return true;
  }
  float* outFloat = reinterpret_cast<float*>(output);
  int16_t* outS16 = reinterpret_cast<int16_t*>(output);
  for (int i = 0; i < samples; i++) {
    for (int c = 0; c < channelCount; c++) {
      const uint8_t* plane = planar ? frame->extended_data[c] : frame->data[0];
      const int index = planar ? i : i * channelCount + c;
      const int out = i * channelCount + c;
      if (outputFormat == AV_SAMPLE_FMT_S16 && packed == AV_SAMPLE_FMT_S16) {
        outS16[out] = reinterpret_cast<const int16_t*>(plane)[index];
      } else if (outputFormat == AV_SAMPLE_FMT_S16) {
        outS16[out] = toS16(sampleAt(plane, packed, index));
      } else {
        outFloat[out] = sampleAt(plane, packed, index);
      }
    }
  }
  return true;
}

void releaseContext(AVCodecContext* context) {
  if (!context) {
    return;
  }
  avcodec_free_context(&context);
}
