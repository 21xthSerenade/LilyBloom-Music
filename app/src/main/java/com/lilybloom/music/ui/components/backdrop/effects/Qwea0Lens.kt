/*
 * Lens optics ported from QWEA0/Liquid-Glass-Android (MIT, pandadog)
 * https://github.com/QWEA0/Liquid-Glass-Android into the Kyant0 backdrop
 * effect scope. SDF, smin merge, dispersion, specular and tint formulas
 * follow GlassLensRenderer; coordinates adapted to backdrop padding.
 */
package com.lilybloom.music.ui.components.backdrop.effects

import androidx.compose.foundation.shape.AbsoluteRoundedCornerShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.util.fastCoerceAtLeast
import androidx.compose.ui.util.fastCoerceAtMost
import com.lilybloom.music.ui.components.backdrop.BackdropEffectScope
import com.lilybloom.music.ui.components.backdrop.internal.RuntimeShaderEffect
import com.lilybloom.music.ui.components.backdrop.isRuntimeShaderSupported
import org.intellij.lang.annotations.Language

@Language("AGSL")
private const val Qwea0LensShader = """
uniform shader content;
uniform float2 size;
uniform float2 offset;
uniform float4 cornerRadii;
uniform float bevel;
uniform float refractPx;
uniform float dispersion;
uniform float2 lightDir;
uniform float specStrength;
uniform float adaptiveTint;
uniform float dimAmount;
uniform float press;
uniform float2 touchPos;
uniform float2 mergeCenter;
uniform float2 mergeHalf;
uniform float mergeRadius;
uniform float blendK;

float sdBox4(float2 p, float2 b, float4 r) {
    float rx = (p.x > 0.0) ? ((p.y > 0.0) ? r.z : r.y) : ((p.y > 0.0) ? r.w : r.x);
    float2 q = abs(p) - b + rx;
    return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - rx;
}
float sdBox(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + r;
    return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - r;
}
float sminPoly(float a, float b, float k) {
    float h = clamp(0.5 + 0.5 * (b - a) / k, 0.0, 1.0);
    return mix(b, a, h) - k * h * (1.0 - h);
}
float lensSDF(float2 p, float2 halfSize) {
    float d = sdBox4(p, halfSize, cornerRadii);
    if (mergeHalf.x > 0.5 && blendK > 0.5) {
        d = sminPoly(d, sdBox(p - mergeCenter, mergeHalf, mergeRadius), blendK);
    }
    return d;
}
half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    float2 p = (coord + offset) - halfSize;
    float d = lensSDF(p, halfSize);
    float2 n = float2(
        lensSDF(p + float2(1.0, 0.0), halfSize) - lensSDF(p - float2(1.0, 0.0), halfSize),
        lensSDF(p + float2(0.0, 1.0), halfSize) - lensSDF(p - float2(0.0, 1.0), halfSize));
    float nLen = length(n);
    n = nLen > 0.0001 ? n / nLen : float2(0.0, -1.0);
    float t = clamp(-d / max(bevel, 1.0), 0.0, 1.0);
    float gB = pow(5.0, -2.0);
    float slope = (pow(1.0 + 4.0 * t, -2.0) - gB) / (1.0 - gB);
    float refr = refractPx * (1.0 + 0.6 * press);
    float2 off = n * (-slope * refr);
    if (press > 0.001) {
        float2 tp = p - touchPos;
        float tr = length(tp);
        float sigma = max(max(halfSize.x, halfSize.y), 1.0);
        float bump = press * exp(-(tr * tr) / (sigma * sigma * 0.30));
        if (tr > 1.0) off -= (tp / tr) * (bump * refr * 0.5);
    }
    float3 col = float3(
        content.eval(coord + off * (1.0 - dispersion * slope)).r,
        content.eval(coord + off).g,
        content.eval(coord + off * (1.0 + dispersion * slope)).b);
    if (adaptiveTint > 0.5) {
        float lum = dot(col, float3(0.2126, 0.7152, 0.0722));
        float e = smoothstep(0.35, 0.75, lum);
        col = mix(col, float3(1.0 - e), 0.14 + 0.08 * e);
    }
    col = col * (1.0 - dimAmount);
    float facing = dot(n, -lightDir);
    float lobeF = pow(max(facing, 0.0), 4.5);
    float lobeB = pow(max(-facing, 0.0), 4.5);
    float bandW = clamp(bevel * 0.3, 2.0, 6.0);
    float glowIn = clamp((-d - 1.0) / 2.0, 0.0, 1.0);
    float glow = glowIn * pow(clamp(1.0 - (-d - 3.0) / bandW, 0.0, 1.0), 1.5);
    float hair = clamp(1.0 - abs(d + 1.0) / 2.0, 0.0, 1.0);
    float spec = (hair * 0.70 * (lobeF + lobeB) + glow * 0.10 * lobeF)
        * specStrength * (1.0 - 0.35 * press);
    col = clamp(col + float3(spec), float3(0.0), float3(1.0));
    return half4(half3(col), content.eval(coord).a);
}
"""

fun BackdropEffectScope.qwea0Lens(
    bevel: Float,
    refract: Float,
    dispersion: Float,
    lightDir: Offset,
    specStrength: Float,
    adaptiveTint: Boolean,
    dimAmount: Float,
    press: Float,
    touch: Offset,
    mergeCenter: Offset,
    mergeSize: Size,
    mergeRadius: Float,
    blendK: Float,
) {
    if (!isRuntimeShaderSupported() || bevel <= 0f || refract <= 0f) return
    if (padding > 0f) padding = (padding - bevel).fastCoerceAtLeast(0f)
    val radii = qwea0CornerRadii ?: return
    val shader = obtainRuntimeShader("Qwea0Lens", Qwea0LensShader).apply {
        setFloatUniform("size", size.width, size.height)
        setFloatUniform("offset", -padding, -padding)
        setFloatUniform("cornerRadii", radii)
        setFloatUniform("bevel", bevel)
        setFloatUniform("refractPx", refract)
        setFloatUniform("dispersion", dispersion)
        setFloatUniform("lightDir", lightDir.x, lightDir.y)
        setFloatUniform("specStrength", specStrength)
        setFloatUniform("adaptiveTint", if (adaptiveTint) 1f else 0f)
        setFloatUniform("dimAmount", dimAmount)
        setFloatUniform("press", press)
        setFloatUniform("touchPos", touch.x, touch.y)
        setFloatUniform("mergeCenter", mergeCenter.x, mergeCenter.y)
        setFloatUniform("mergeHalf", mergeSize.width / 2f, mergeSize.height / 2f)
        setFloatUniform("mergeRadius", mergeRadius)
        setFloatUniform("blendK", blendK)
    }
    effect(RuntimeShaderEffect(shader, "content"))
}

private val BackdropEffectScope.qwea0CornerRadii: FloatArray?
    get() {
        val maxRadius = size.minDimension / 2f
        val corners = when (val s = shape) {
            is AbsoluteRoundedCornerShape ->
                listOf(s.topStart, s.topEnd, s.bottomEnd, s.bottomStart)
            is CornerBasedShape -> if (layoutDirection == LayoutDirection.Ltr) {
                listOf(s.topStart, s.topEnd, s.bottomEnd, s.bottomStart)
            } else {
                listOf(s.topEnd, s.topStart, s.bottomStart, s.bottomEnd)
            }
            else -> return null
        }
        return FloatArray(4) { corners[it].toPx(size, this).fastCoerceAtMost(maxRadius) }
    }
