/*
 * Ported from Orchard (https://github.com/SFG5453/Orchard), whose native mel
 * front end this file is adapted from almost unchanged: every constant here
 * is dictated by the Beat This! model's training data, not a preference, so
 * reimplementing it from a description would silently retrain the input
 * distribution the network has never seen.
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

#include <cstddef>
#include <vector>

namespace lilybloom::smart {

inline constexpr double kBeatSpectrogramSampleRate = 22050;
inline constexpr size_t kBeatSpectrogramMels = 128;
inline constexpr size_t kBeatSpectrogramFft = 1024;
inline constexpr size_t kBeatSpectrogramHop = 441;

struct BeatSpectrogram {
  std::vector<float> values;
  size_t frames = 0;
};

/** Computes the log-mel spectrogram the beat model expects. */
BeatSpectrogram ComputeBeatSpectrogram(
  const std::vector<float>& samples,
  double sample_rate
);

}
