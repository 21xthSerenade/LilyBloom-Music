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
#include <cmath>
#include <complex>
#include <numeric>
#include <vector>

namespace lilybloom::smart {
namespace {


#include "tempo_onset_internal.h"

}

TempoResult AnalyzeTempo(
  const std::vector<float>& samples,
  double sample_rate,
  double duration,
  double audible_start
) {
  TempoResult result;
  constexpr size_t frame_size = 512;
  constexpr size_t hop_size = 128;
  const auto envelopes = OnsetEnvelope(samples, sample_rate, frame_size, hop_size);
  const auto& envelope = envelopes.full;
  if (envelope.size() < 64) return result;

  const double frames_per_second = sample_rate / hop_size;
  const size_t search_limit = std::min(
    envelope.size(),
    static_cast<size_t>(frames_per_second * kMaxTempoSearchSeconds)
  );
  const int minimum_lag = std::max(2, static_cast<int>(std::floor(frames_per_second * 60.0 / 200.0)));
  const int maximum_lag = static_cast<int>(std::ceil(frames_per_second * 60.0 / 70.0));
  std::vector<double> scores(maximum_lag + 1, 0);
  int best_lag = minimum_lag;
  for (int lag = minimum_lag; lag <= maximum_lag; ++lag) {
    const double bpm = frames_per_second * 60.0 / lag;
    const double tempo_prior = std::exp(-std::pow((bpm - 118.0) / 75.0, 2.0));
    scores[lag] = Correlation(envelope, lag, search_limit) +
      0.42 * Correlation(envelope, lag * 2, search_limit) +
      0.08 * tempo_prior;
    if (scores[lag] > scores[best_lag]) best_lag = lag;
  }

  {
    double best_metrical = -1;
    int metrical_lag = best_lag;
    for (const double ratio : {0.5, 1.0, 2.0}) {
      const int candidate = static_cast<int>(std::lround(best_lag * ratio));
      if (candidate < minimum_lag || candidate > maximum_lag) continue;
      const double bpm = frames_per_second * 60.0 / candidate;
      const double score =
        Correlation(envelope, candidate, search_limit) * MetricalPrior(bpm);
      if (score > best_metrical) {
        best_metrical = score;
        metrical_lag = candidate;
      }
    }
    best_lag = metrical_lag;
  }

  double refined_lag = best_lag;
  if (best_lag > minimum_lag && best_lag < maximum_lag) {
    const double left = Correlation(envelope, best_lag - 1, search_limit);
    const double center = Correlation(envelope, best_lag, search_limit);
    const double right = Correlation(envelope, best_lag + 1, search_limit);
    const double denominator = left - 2.0 * center + right;
    if (std::abs(denominator) > 1e-9) {
      refined_lag += Clamp(0.5 * (left - right) / denominator, -0.5, 0.5);
    }
  }

  const auto estimate_phase = [&](double lag, size_t limit) {
    const int phase_count = std::max(1, static_cast<int>(std::round(lag)));
    const double end = static_cast<double>(std::min(limit, envelope.size()));
    double best_score = -1;
    int best = 0;
    for (int phase = 0; phase < phase_count; ++phase) {
      double score = 0;
      int count = 0;
      for (double position = phase; position < end; position += lag) {
        score += SampleEnvelope(envelope, position);
        ++count;
      }
      score /= std::max(1, count);
      if (score > best_score) {
        best_score = score;
        best = phase;
      }
    }
    return std::pair<int, double>{best, best_score};
  };

  constexpr double kPhaseSearchSeconds = 30.0;
  auto [best_phase, best_phase_score] = estimate_phase(
    refined_lag,
    static_cast<size_t>(frames_per_second * kPhaseSearchSeconds)
  );

  const auto anchor_first_beat = [&](int phase, double lag) {
    const double interval_seconds = lag / frames_per_second;
    double first = phase / frames_per_second;
    while (first + interval_seconds < audible_start - 0.15) first += interval_seconds;
    while (first > audible_start + interval_seconds) first -= interval_seconds;
    result.first_beat = std::max(0.0, first);
  };
  anchor_first_beat(best_phase, refined_lag);

  const double envelope_end = static_cast<double>(envelope.size()) - 1;
  const double last_frame = duration * frames_per_second;

  struct TrackedGrid {
    std::vector<double> beats;
    std::vector<double> intervals;
  };

  const auto track = [&](double start_lag) {
    TrackedGrid grid;
    const double search_radius = start_lag * 0.25;
    constexpr double kPhaseGain = 0.20;
    constexpr double kIntervalGain = 0.01;
    const double max_interval_drift = start_lag * 0.03;

    double position = result.first_beat * frames_per_second;
    double interval = start_lag;

    while (position <= last_frame + 1e-6) {
      grid.beats.push_back(std::max(0.0, position));
      const double predicted = position + interval;
      if (predicted > last_frame + 1e-6) break;

      if (predicted + search_radius < envelope_end) {
        double best_value = -1;
        double best_offset = 0;
        const int low = static_cast<int>(std::floor(predicted - search_radius));
        const int high = static_cast<int>(std::ceil(predicted + search_radius));
        for (int frame = std::max(0, low);
             frame <= high && frame < static_cast<int>(envelope.size()); ++frame) {
          if (envelope[frame] > best_value) {
            best_value = envelope[frame];
            best_offset = frame;
          }
        }
        if (best_value > 0.15) {
          const auto index = static_cast<size_t>(best_offset);
          if (index > 0 && index + 1 < envelope.size()) {
            const double left = envelope[index - 1];
            const double center = envelope[index];
            const double right = envelope[index + 1];
            const double denominator = left - 2.0 * center + right;
            if (std::abs(denominator) > 1e-9) {
              best_offset += Clamp(0.5 * (left - right) / denominator, -0.5, 0.5);
            }
          }
          const double error = best_offset - predicted;
          position = predicted + kPhaseGain * error;
          interval = Clamp(
            interval + kIntervalGain * error,
            start_lag - max_interval_drift,
            start_lag + max_interval_drift
          );
          grid.intervals.push_back(interval);
          continue;
        }
      }
      position = predicted;
    }
    return grid;
  };

  const auto learning = track(refined_lag);
  auto grid = learning;
  if (learning.intervals.size() >= 8) {
    auto sorted = learning.intervals;
    std::nth_element(sorted.begin(), sorted.begin() + sorted.size() / 2, sorted.end());
    const double locked = sorted[sorted.size() / 2];
    if (locked > 0) refined_lag = locked;
    const auto relocked = estimate_phase(refined_lag, envelope.size());
    best_phase = relocked.first;
    best_phase_score = relocked.second;
    anchor_first_beat(best_phase, refined_lag);
    grid = track(refined_lag);
  }
  result.beats.reserve(grid.beats.size());
  for (const double frame : grid.beats) result.beats.push_back(frame / frames_per_second);
  result.bpm = frames_per_second * 60.0 / refined_lag;
  result.beat_interval = 60.0 / result.bpm;

  int downbeat_offset = 0;
  double downbeat_score = -1;
  for (int offset = 0; offset < 4; ++offset) {
    double low_score = 0;
    double full_score = 0;
    int count = 0;
    for (size_t beat = offset; beat < result.beats.size() && beat < 256; beat += 4) {
      const double position_frames = result.beats[beat] * frames_per_second;
      low_score += SampleEnvelope(envelopes.low, position_frames);
      full_score += SampleEnvelope(envelope, position_frames);
      ++count;
    }
    const double score = (low_score + 0.4 * full_score) / std::max(1, count);
    if (score > downbeat_score) {
      downbeat_score = score;
      downbeat_offset = offset;
    }
  }
  for (size_t beat = downbeat_offset; beat < result.beats.size(); beat += 4) {
    result.downbeats.push_back(result.beats[beat]);
  }

  const double frame_centre_seconds = frame_size / (2.0 * sample_rate);
  result.first_beat += frame_centre_seconds;
  for (double& beat : result.beats) beat += frame_centre_seconds;
  for (double& beat : result.downbeats) beat += frame_centre_seconds;

  double runner_up = 0;
  for (int lag = minimum_lag; lag <= maximum_lag; ++lag) {
    if (std::abs(lag - best_lag) > 2) runner_up = std::max(runner_up, scores[lag]);
  }
  const double separation = (scores[best_lag] - runner_up) / std::max(0.05, scores[best_lag]);
  result.confidence = Clamp(
    0.35 * scores[best_lag] + 0.35 * best_phase_score + 0.3 * std::max(0.0, separation),
    0.0,
    1.0
  );
  if (!std::isfinite(result.bpm) || result.bpm < 60 || result.bpm > 220) return TempoResult{};
  return result;
}

}
