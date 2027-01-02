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

#include "audio_analysis.h"

#include <algorithm>
#include <array>
#include <cmath>
#include <complex>
#include <numeric>
#include <string>
#include <utility>
#include <vector>

namespace lilybloom::smart {
namespace {


#include "audio_envelope_internal.h"
#include "audio_key_timbre_internal.h"
#include "audio_structure_internal.h"

}

AnalysisResult AnalyzeAudio(
  const std::vector<float>& samples,
  double sample_rate,
  double supplied_duration
) {
  AnalysisResult result;
  result.duration = supplied_duration > 0 ? supplied_duration : samples.size() / sample_rate;
  if (samples.empty() || sample_rate < 1000 || result.duration <= 0) return result;
  const auto envelope = AnalyzeEnvelope(samples, sample_rate, result.duration);
  result.audible_start_time = envelope.audible_start;
  result.pickup_time = envelope.audible_start;
  result.pickup_confidence = envelope.pickup_confidence;
  result.content_end_time = envelope.content_end;
  result.mix_out_time = FindMixOutTime(samples, sample_rate, result.duration, envelope);

  const auto tempo = AnalyzeTempo(samples, sample_rate, result.duration, envelope.audible_start);
  result.bpm = tempo.bpm;
  result.beat_interval = tempo.beat_interval;
  result.first_beat = tempo.first_beat;
  result.beat_confidence = tempo.confidence;
  result.beats = tempo.beats;
  result.downbeats = tempo.downbeats;

  double square_sum = 0;
  double peak = 0;
  const size_t content_start = std::min(samples.size(), static_cast<size_t>(envelope.audible_start * sample_rate));
  const size_t content_end = std::min(samples.size(), static_cast<size_t>(envelope.content_end * sample_rate));
  for (size_t index = content_start; index < content_end; ++index) {
    square_sum += samples[index] * samples[index];
    peak = std::max(peak, std::abs(static_cast<double>(samples[index])));
  }
  const double rms = std::sqrt(square_sum / std::max<size_t>(1, content_end - content_start));
  result.loudness_lufs = std::max(-70.0, ToDb(rms) - 0.691);
  result.peak_dbfs = ToDb(peak);
  result.dynamic_range_db = Clamp(
    ToDb(Percentile(envelope.levels, 0.95)) - ToDb(Percentile(envelope.levels, 0.2)),
    0,
    70
  );

  const size_t curve_stride = std::max<size_t>(1, (envelope.levels.size() + 239) / 240);
  for (size_t index = 0; index < envelope.levels.size(); index += curve_stride) {
    const double time = index * envelope.window_seconds;
    const double norm = Clamp(envelope.levels[index] / std::max(1e-6, envelope.reference), 0, 1.5);
    result.energy_curve.push_back({time, norm});
    result.mid_energy_curve.push_back({time, norm * 1.0});
    result.high_energy_curve.push_back({time, norm * 0.7});
  }
  std::vector<EnergyPoint> low_frames;
  std::vector<EnergyPoint> vocal_frames;
  AnalyzeKeyAndTimbre(
    samples,
    sample_rate,
    envelope.audible_start,
    envelope.content_end,
    result,
    low_frames,
    vocal_frames
  );
  std::vector<double> low_values;
  low_values.reserve(low_frames.size());
  for (const EnergyPoint& frame : low_frames) low_values.push_back(frame.energy);
  const double low_reference = Percentile(std::move(low_values), 0.85);
  size_t low_cursor = 0;
  for (const EnergyPoint& point : result.energy_curve) {
    while (low_cursor + 1 < low_frames.size() &&
           std::abs(low_frames[low_cursor + 1].time - point.time) <
             std::abs(low_frames[low_cursor].time - point.time)) {
      ++low_cursor;
    }
    const double energy = low_frames.empty() || point.energy <= 0.1 || low_reference <= 1e-9
      ? 0.0
      : Clamp(low_frames[low_cursor].energy / low_reference, 0, 1.5);
    result.low_energy_curve.push_back({point.time, energy});
  }
  size_t frame_cursor = 0;
  for (const EnergyPoint& point : result.energy_curve) {
    while (frame_cursor + 1 < vocal_frames.size() &&
           std::abs(vocal_frames[frame_cursor + 1].time - point.time) <
             std::abs(vocal_frames[frame_cursor].time - point.time)) {
      ++frame_cursor;
    }
    const double probability = vocal_frames.empty()
      ? result.vocal_probability
      : vocal_frames[frame_cursor].energy;
    result.vocal_activity_mask.push_back(
      Clamp(probability * (point.energy > 0.25 ? 1.0 : 0.3), 0, 1)
    );
  }
  BuildStructure(envelope, result);
  return result;
}

}
