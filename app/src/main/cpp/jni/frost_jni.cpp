// Le flou progressif du fond du lecteur, étape par étape, en natif : exactement les calculs de GroundFrost.progressive (Kotlin),
// rangés r, g, b côte à côte. Mêmes sommes entières ; mêmes opérations en virgule flottante, dans le même ordre et sans multiplication-
// addition fusionnée (-ffp-contract=off, voir CMakeLists.txt), donc les mêmes pixels (vérifié sur le téléphone contre la version Kotlin).
#include <jni.h>
#include <cstdint>
#include <cstring>

namespace {

// (x + half) / span sans division : x * m >> 32, vérifié contre la vraie division pour toutes les valeurs possibles (x <= 255 * span + half).
struct Div {
    uint32_t span, half;
    uint64_t m;
    bool exact;
    explicit Div(uint32_t s) : span(s), half(s / 2), m((((uint64_t)1) << 32) / s + 1), exact(true) {
        const uint32_t maxX = 255u * s + half;
        for (uint32_t x = 0; x <= maxX; ++x) {
            if ((uint32_t)((x * m) >> 32) != x / s) { exact = false; break; }
        }
    }
    inline int32_t operator()(int32_t sum) const {
        const uint32_t x = (uint32_t)(sum + (int32_t)half);
        return exact ? (int32_t)((x * m) >> 32) : (int32_t)(x / span);
    }
};

void boxBlurRgbRows(int32_t* rgb, int32_t* scratch, int32_t* sums, int width, int height, int r, int from) {
    const Div div((uint32_t)(2 * r + 1));
    const int lastX = width - 1;
    for (int y = from; y < height; ++y) {
        const int row = 3 * y * width;
        int32_t sr = 0, sg = 0, sb = 0;
        for (int i = -r; i <= r; ++i) {
            const int k = row + 3 * (i < 0 ? 0 : (i > lastX ? lastX : i));
            sr += rgb[k]; sg += rgb[k + 1]; sb += rgb[k + 2];
        }
        for (int x = 0; x < width; ++x) {
            const int o = row + 3 * x;
            scratch[o] = div(sr);
            scratch[o + 1] = div(sg);
            scratch[o + 2] = div(sb);
            const int add = x + r + 1;
            const int sub = x - r;
            const int a = row + 3 * (add > lastX ? lastX : add);
            const int d = row + 3 * (sub < 0 ? 0 : sub);
            sr += rgb[a] - rgb[d];
            sg += rgb[a + 1] - rgb[d + 1];
            sb += rgb[a + 2] - rgb[d + 2];
        }
    }
    const int lastY = height - 1;
    const int rowLen = 3 * width;
    std::memset(sums, 0, sizeof(int32_t) * rowLen);
    for (int i = -r; i <= r; ++i) {
        const int yy = from + i;
        const int32_t* src = scratch + (yy < from ? from : (yy > lastY ? lastY : yy)) * rowLen;
        for (int c = 0; c < rowLen; ++c) sums[c] += src[c];
    }
    for (int y = from; y < height; ++y) {
        int32_t* out = rgb + y * rowLen;
        for (int c = 0; c < rowLen; ++c) out[c] = div(sums[c]);
        const int32_t* addRow = scratch + (y + r + 1 > lastY ? lastY : y + r + 1) * rowLen;
        const int32_t* subRow = scratch + (y - r < from ? from : y - r) * rowLen;
        for (int c = 0; c < rowLen; ++c) sums[c] += addRow[c] - subRow[c];
    }
}

inline bool shows(int stage, int stages, float d) {
    if (stage == 1) return d <= 1.0f;
    if (stage == stages) return d > (float)(stage - 1);
    return d > (float)(stage - 1) && d <= (float)stage;
}

inline int32_t clamp255(int32_t v) { return v < 0 ? 0 : (v > 255 ? 255 : v); }

// Kotlin's Float.toInt(): toward zero, NaN to 0, saturating (the values here are always finite and small).
inline int32_t toInt(float f) {
    if (f != f) return 0;
    if (f >= 2147483647.0f) return 2147483647;
    if (f <= -2147483648.0f) return (int32_t)0x80000000;
    return (int32_t)f;
}

inline int32_t pixel(float rf, float gf, float bf, float sat) {
    const float lum = (0.213f * rf + 0.715f * gf) + 0.072f * bf;
    const int32_t rr = clamp255(toInt(lum + (rf - lum) * sat));
    const int32_t gg = clamp255(toInt(lum + (gf - lum) * sat));
    const int32_t bb = clamp255(toInt(lum + (bf - lum) * sat));
    return (int32_t)(0xFF000000u | ((uint32_t)rr << 16) | ((uint32_t)gg << 8) | (uint32_t)bb);
}

}  // namespace

extern "C" JNIEXPORT void JNICALL
Java_com_ikko_aura_ui_screens_nowplaying_GroundFrostNative_stage(
    JNIEnv* env, jclass, jintArray jCur, jintArray jPrev, jintArray jScratch, jintArray jSums, jintArray jOut,
    jint sw, jint sh, jint radius, jint passCount, jint from, jint exact, jint stage, jint stages,
    jfloatArray jDepth, jfloatArray jSat) {
    const int n = sw * sh;
    auto* cur = (int32_t*)env->GetPrimitiveArrayCritical(jCur, nullptr);
    auto* prev = (int32_t*)env->GetPrimitiveArrayCritical(jPrev, nullptr);
    auto* scratch = (int32_t*)env->GetPrimitiveArrayCritical(jScratch, nullptr);
    auto* sums = (int32_t*)env->GetPrimitiveArrayCritical(jSums, nullptr);
    auto* out = (int32_t*)env->GetPrimitiveArrayCritical(jOut, nullptr);
    auto* depth = (float*)env->GetPrimitiveArrayCritical(jDepth, nullptr);
    auto* sat = (float*)env->GetPrimitiveArrayCritical(jSat, nullptr);
    if (cur && prev && scratch && sums && out && depth && sat) {
        if (stage > 1) {
            const int at = 3 * exact * sw;
            std::memcpy(prev + at, cur + at, sizeof(int32_t) * (3 * n - at));
        }
        for (int p = 0; p < passCount; ++p) boxBlurRgbRows(cur, scratch, sums, sw, sh, radius, from);
        const float lowerBound = (float)(stage - 1);
        for (int sy = exact; sy < sh; ++sy) {
            if (!shows(stage, stages, depth[sy])) continue;
            const float s = sat[sy];
            const int rowOff = sy * sw;
            if (stage == 1) {
                for (int x = 0; x < sw; ++x) {
                    const int idx = rowOff + x;
                    const int k = 3 * idx;
                    out[idx] = pixel((float)cur[k], (float)cur[k + 1], (float)cur[k + 2], s);
                }
            } else {
                float f = depth[sy] - lowerBound;
                f = f < 0.0f ? 0.0f : (f > 1.0f ? 1.0f : f);
                const float inv = 1.0f - f;
                for (int x = 0; x < sw; ++x) {
                    const int idx = rowOff + x;
                    const int k = 3 * idx;
                    const float rf = (float)prev[k] * inv + (float)cur[k] * f;
                    const float gf = (float)prev[k + 1] * inv + (float)cur[k + 1] * f;
                    const float bf = (float)prev[k + 2] * inv + (float)cur[k + 2] * f;
                    out[idx] = pixel(rf, gf, bf, s);
                }
            }
        }
    }
    if (sat) env->ReleasePrimitiveArrayCritical(jSat, sat, JNI_ABORT);
    if (depth) env->ReleasePrimitiveArrayCritical(jDepth, depth, JNI_ABORT);
    if (out) env->ReleasePrimitiveArrayCritical(jOut, out, 0);
    if (sums) env->ReleasePrimitiveArrayCritical(jSums, sums, 0);
    if (scratch) env->ReleasePrimitiveArrayCritical(jScratch, scratch, 0);
    if (prev) env->ReleasePrimitiveArrayCritical(jPrev, prev, 0);
    if (cur) env->ReleasePrimitiveArrayCritical(jCur, cur, 0);
}
