# LilyBloom Music

LilyBloom Music is a fork of BitChord by kushagrasinghx and contributors:
https://github.com/kushagrasinghx/BitChord

Original work is licensed under GNU GPL-3.0. LilyBloom Music is distributed
under the same GPL-3.0 license; see LICENSE. All original copyright
notices are retained. YouTube Music endpoints are unchanged from upstream.

Two behaviours follow upstream BitChord v1.11.1, reimplemented in
LilyBloom's own code rather than merged: LRC background-vocal lines tagged
`[bg:]` are shown as the small answering line under the lead lyric, and a
YouTube stream connection that is refused is retried once with IPv4
forced.

The song poster editor's photo cut-out uses Google ML Kit subject
segmentation (com.google.android.gms:play-services-mlkit-subject-segmentation),
whose model is delivered by Google Play services and runs on device.

The Dynamic Island's two-window technique (a full-width touch-through draw
window with an invisible touch window kept exactly over the island, so the
morph never jumps) is adapted from Dynamic Island for Android by Arusaky:
https://github.com/Arusaky/Dynamic-Island-

That work is used under the MIT License. At the time of adaptation the
upstream repository contained no LICENSE file and no copyright line, so no
copyright notice is reproduced here rather than an invented one; the MIT
terms below are included in full.

MIT License

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in
all copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.

Liquid glass lens optics (SDF refraction, dispersion, specular, adaptive
tint, material variants, liquid merge and press) are ported from
Liquid-Glass-Android by QWEA0 (pandadog):
https://github.com/QWEA0/Liquid-Glass-Android

Copyright (c) 2025-2026 pandadog. Used under the MIT License; the MIT terms
above apply to that work as well.
