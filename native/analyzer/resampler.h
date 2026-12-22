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

// Sample-rate conversion for the DSP analyzer's front end. The analyzer accepts exactly
// kAnalysisSampleRate (see audio_analysis.h / TrackFeatures.kt) and refuses anything else, so
// something has to convert; streams arrive at 44.1 or 48 kHz.

#pragma once

#include <cstddef>
#include <vector>

namespace lilybloom::smart {

// Zero crossings kept either side of each output sample. Higher is a better
// stopband at linear cost; 32 puts the aliasing well below the noise floor of
// anything that reaches this code as lossy audio.
inline constexpr size_t kResamplerZeroCrossings = 32;

/** Resamples contiguous mono float PCM from `input_rate` to `output_rate`. Returns the input
 * unchanged when the rates already match, and an empty vector when either rate is not positive or
 * the input is empty. */
std::vector<float> Resample(
  const std::vector<float>& input,
  double input_rate,
  double output_rate
);

}  // namespace lilybloom::smart
