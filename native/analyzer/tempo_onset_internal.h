/*
 * Ported from Orchard (https://github.com/SFG5453/Orchard).
 *
 * Copyright (C) 2026 SFG545 (original Orchard implementation)
 * Copyright (C) 2026 Kushagra Singh (LilyBloom Music adaptation)
 *
 * Orchard's original source is licensed under the GNU Affero General Public
 * License, version 3 or later. Per AGPLv3 section 13, this file is combined
 * here into LilyBloom Music -- a work licensed under the GNU General Public
 * License, version 3 or later -- and remains itself governed by the AGPLv3
 * as part of that combination.
 *
 * This program is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU Affero
 * General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

#pragma once

// Onset-envelope helpers. Included inside the anonymous namespace in
// tempo_analysis.cpp; not a standalone header.

constexpr double kPi = 3.14159265358979323846;

constexpr double kMaxEnvelopeSeconds = 1200.0;

constexpr double kMaxTempoSearchSeconds = 180.0;

constexpr double kLowBandHz = 150.0;

double Clamp(double value, double minimum, double maximum) {
  return std::max(minimum, std::min(maximum, value));
}

void Fft(std::vector<std::complex<double>>& values) {
  const size_t size = values.size();
  for (size_t index = 1, swapped = 0; index < size; ++index) {
    size_t bit = size >> 1;
    for (; swapped & bit; bit >>= 1) swapped ^= bit;
    swapped ^= bit;
    if (index < swapped) std::swap(values[index], values[swapped]);
  }

  for (size_t length = 2; length <= size; length <<= 1) {
    const std::complex<double> root = std::polar(1.0, -2.0 * kPi / length);
    for (size_t start = 0; start < size; start += length) {
      std::complex<double> weight(1, 0);
      for (size_t offset = 0; offset < length / 2; ++offset) {
        const auto even = values[start + offset];
        const auto odd = values[start + offset + length / 2] * weight;
        values[start + offset] = even + odd;
        values[start + offset + length / 2] = even - odd;
        weight *= root;
      }
    }
  }
}

struct OnsetEnvelopes {
  std::vector<double> full;
  std::vector<double> low;
};

// Normalizes an onset envelope in place: subtract a local mean to suppress
// steady-state energy, then peak-normalize and sqrt-expand what remains so
// the quieter onsets still participate in correlation and phase scoring.
void NormalizeEnvelope(std::vector<double>& envelope, double frames_per_second) {
  if (envelope.empty()) return;
  const size_t radius = std::max<size_t>(2, static_cast<size_t>(frames_per_second * 0.35));
  std::vector<double> prefix(envelope.size() + 1, 0);
  for (size_t index = 0; index < envelope.size(); ++index) {
    prefix[index + 1] = prefix[index] + envelope[index];
  }
  for (size_t index = 0; index < envelope.size(); ++index) {
    const size_t left = index > radius ? index - radius : 0;
    const size_t right = std::min(envelope.size(), index + radius + 1);
    const double local_mean = (prefix[right] - prefix[left]) / std::max<size_t>(1, right - left);
    envelope[index] = std::max(0.0, envelope[index] - local_mean * 1.08);
  }

  const double peak = *std::max_element(envelope.begin(), envelope.end());
  if (peak > 0) {
    for (double& value : envelope) value = std::sqrt(value / peak);
  }
}

OnsetEnvelopes OnsetEnvelope(
  const std::vector<float>& samples,
  double sample_rate,
  size_t frame_size,
  size_t hop_size
) {
  OnsetEnvelopes result;
  const size_t maximum_samples = std::min(
    samples.size(),
    static_cast<size_t>(sample_rate * kMaxEnvelopeSeconds)
  );
  if (maximum_samples < frame_size) return result;

  const size_t frame_count = 1 + (maximum_samples - frame_size) / hop_size;
  const size_t low_band_bins = std::min<size_t>(
    frame_size / 2,
    std::max<size_t>(2, static_cast<size_t>(kLowBandHz * frame_size / sample_rate))
  );
  result.full.assign(frame_count, 0);
  result.low.assign(frame_count, 0);
  std::vector<double> previous(frame_size / 2, 0);
  std::vector<std::complex<double>> spectrum(frame_size);
  std::vector<double> window(frame_size);
  for (size_t index = 0; index < frame_size; ++index) {
    window[index] = 0.5 - 0.5 * std::cos(2.0 * kPi * index / (frame_size - 1));
  }

  for (size_t frame = 0; frame < frame_count; ++frame) {
    const size_t start = frame * hop_size;
    for (size_t index = 0; index < frame_size; ++index) {
      spectrum[index] = std::complex<double>(samples[start + index] * window[index], 0);
    }
    Fft(spectrum);

    double flux = 0;
    double low_flux = 0;
    for (size_t bin = 1; bin < frame_size / 2; ++bin) {
      const double magnitude = std::log1p(std::abs(spectrum[bin]));
      const double rise = std::max(0.0, magnitude - previous[bin]);
      flux += rise;
      if (bin < low_band_bins) low_flux += rise;
      previous[bin] = magnitude;
    }
    result.full[frame] = flux;
    result.low[frame] = low_flux;
  }

  const double frames_per_second = sample_rate / hop_size;
  NormalizeEnvelope(result.full, frames_per_second);
  NormalizeEnvelope(result.low, frames_per_second);
  return result;
}

double Correlation(const std::vector<double>& values, int lag, size_t limit) {
  const size_t length = std::min(limit, values.size());
  if (lag <= 0 || static_cast<size_t>(lag) >= length) return 0;
  double cross = 0;
  double left_energy = 0;
  double right_energy = 0;
  for (size_t index = lag; index < length; ++index) {
    const double left = values[index];
    const double right = values[index - lag];
    cross += left * right;
    left_energy += left * left;
    right_energy += right * right;
  }
  return cross / std::sqrt(std::max(1e-12, left_energy * right_energy));
}

double SampleEnvelope(const std::vector<double>& values, double position) {
  if (position < 0 || position >= values.size() - 1) return 0;
  const size_t left = static_cast<size_t>(position);
  const double fraction = position - left;
  return values[left] * (1.0 - fraction) + values[left + 1] * fraction;
}

double MetricalPrior(double bpm) {
  if (!(bpm > 0)) return 0;
  const double octaves = std::log2(bpm / 120.0) / 0.7;
  return std::exp(-0.5 * octaves * octaves);
}

