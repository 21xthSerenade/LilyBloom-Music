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

// Structure/cue building helpers. Included inside the anonymous namespace in audio_analysis.cpp;
// not a standalone header.

void BuildStructure(const EnvelopeResult& envelope, AnalysisResult& result) {
  const double phrase_seconds = result.beat_interval > 0 ? result.beat_interval * 32.0 : 16.0;
  const double phrase_start = !result.downbeats.empty()
    ? result.downbeats.front()
    : envelope.audible_start;
  const size_t first_window = static_cast<size_t>(envelope.audible_start / envelope.window_seconds);
  const size_t four_seconds = std::max<size_t>(1, 4.0 / envelope.window_seconds);
  const size_t quiet_windows = std::max<size_t>(1, std::round(3.0 / envelope.window_seconds));
  const size_t recovery_windows = std::max<size_t>(1, std::round(3.0 / envelope.window_seconds));
  size_t strong_window = first_window;
  for (size_t index = first_window; index + four_seconds <= envelope.levels.size(); ++index) {
    if (Average(envelope.levels, index, index + four_seconds) >= envelope.reference * 0.62) {
      strong_window = index;
      break;
    }
  }
  const double raw_intro = std::max(
    phrase_start + phrase_seconds,
    strong_window * envelope.window_seconds
  );
  result.intro_end_time = Clamp(
    NearestDownbeat(result.downbeats, raw_intro, raw_intro),
    envelope.audible_start,
    std::min(envelope.content_end, 48.0)
  );

  double raw_outro = std::max(result.intro_end_time, envelope.content_end - phrase_seconds);
  const size_t search_start = static_cast<size_t>(
    std::max(result.intro_end_time, envelope.content_end * 0.6) / envelope.window_seconds
  );
  for (size_t index = search_start; index + four_seconds < envelope.levels.size(); ++index) {
    const double section_average = Average(envelope.levels, index, index + four_seconds);
    const double tail_average = Average(envelope.levels, index, envelope.levels.size());
    if (section_average >= envelope.reference * 0.68 ||
        tail_average >= envelope.reference * 0.72) {
      continue;
    }
    if (!HasQuietThenRecovery(
      envelope.levels,
      index,
      std::max(quiet_windows, recovery_windows),
      envelope.reference
    )) {
      raw_outro = index * envelope.window_seconds;
      break;
    }
  }
  result.outro_start_time = Clamp(
    NearestDownbeat(result.downbeats, raw_outro, raw_outro),
    result.intro_end_time,
    envelope.content_end
  );

  result.phrase_boundaries.push_back(phrase_start);
  for (double time = phrase_start + phrase_seconds; time < envelope.content_end; time += phrase_seconds) {
    result.phrase_boundaries.push_back(time);
  }
  result.phrase_boundaries.push_back(result.intro_end_time);
  result.phrase_boundaries.push_back(result.outro_start_time);
  if (result.phrase_boundaries.empty() || result.phrase_boundaries.back() < envelope.content_end - 0.05) {
    result.phrase_boundaries.push_back(envelope.content_end);
  }
  std::sort(result.phrase_boundaries.begin(), result.phrase_boundaries.end());
  result.phrase_boundaries.erase(
    std::unique(
      result.phrase_boundaries.begin(),
      result.phrase_boundaries.end(),
      [](double left, double right) { return std::abs(left - right) < 0.05; }
    ),
    result.phrase_boundaries.end()
  );
  for (size_t index = 0; index + 1 < result.phrase_boundaries.size(); ++index) {
    const double start = result.phrase_boundaries[index];
    const double end = result.phrase_boundaries[index + 1];
    const size_t energy_start = static_cast<size_t>(start / envelope.window_seconds);
    const size_t energy_end = static_cast<size_t>(std::ceil(end / envelope.window_seconds));
    const double energy = Average(envelope.levels, energy_start, energy_end);
    std::string type = "body";
    if (end <= result.intro_end_time + 0.1) type = "intro";
    else if (start >= result.outro_start_time - 0.1) type = "outro";
    else if (energy < envelope.reference * 0.58) type = "breakdown";
    result.phrases.push_back({start, end, type, Clamp(energy / std::max(1e-6, envelope.reference), 0, 1)});
  }

  const double eight_bar_target = result.beat_interval > 0
    ? phrase_start + result.beat_interval * 32.0
    : result.intro_end_time;
  const double latest_cue = std::max(
    envelope.audible_start,
    std::min(36.0, envelope.content_end * 0.28)
  );
  const double bounded_target = std::min(latest_cue, eight_bar_target);
  result.mix_in_time = Clamp(
    DownbeatAtOrBefore(result.downbeats, bounded_target, bounded_target),
    envelope.audible_start,
    latest_cue
  );
  const size_t cue_window = static_cast<size_t>(result.mix_in_time / envelope.window_seconds);
  const double cue_energy = Average(envelope.levels, cue_window, cue_window + four_seconds);
  result.mix_in_confidence = Clamp(
    result.beat_confidence * 0.65 +
      Clamp(cue_energy / std::max(1e-6, envelope.reference), 0, 1) * 0.35,
    0,
    1
  );

  std::vector<MixCuePoint> mix_ins;
  mix_ins.push_back({result.audible_start_time, 0.8, "pickup"});
  if (result.mix_in_time > result.audible_start_time + 0.1) {
    mix_ins.push_back({result.mix_in_time, 0.9, "intro_drop"});
  }
  const double drop_cue = result.beat_interval > 0 ? phrase_start + result.beat_interval * 32.0 : result.intro_end_time;
  if (drop_cue > result.mix_in_time + 0.5 && drop_cue < envelope.content_end * 0.4) {
    const double aligned_drop = DownbeatAtOrBefore(result.downbeats, drop_cue, drop_cue);
    mix_ins.push_back({aligned_drop, 0.95, "main_drop"});
  }
  result.mix_in_candidates = std::move(mix_ins);

  std::vector<MixCuePoint> mix_outs;
  if (result.mix_out_time > 0 && result.mix_out_time < envelope.content_end - 1.0) {
    mix_outs.push_back({result.mix_out_time, 0.95, "energy_cliff"});
  }
  mix_outs.push_back({result.outro_start_time, 0.9, "outro_start"});
  mix_outs.push_back({envelope.content_end, 0.75, "content_end"});
  result.mix_out_candidates = std::move(mix_outs);
}
