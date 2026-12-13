#include <jni.h>
#include <cmath>
#include <cstdint>
#include <cstring>
#include <algorithm>

#if defined(__aarch64__)
#include <arm_neon.h>
#endif

namespace {

constexpr float INV_16 = 1.0f / 32768.0f;
constexpr float INV_24 = 1.0f / 8388608.0f;
constexpr double INV_32 = 1.0 / 2147483648.0;
constexpr double STATE_LIMIT = 1e6;
constexpr double LIMITER_KNEE = 0.8912509381337456;
constexpr double LIMITER_SPAN = 1.0 - LIMITER_KNEE;

inline double limiterCurve(double x) {
    const double y = LIMITER_KNEE + LIMITER_SPAN * std::tanh((x - LIMITER_KNEE) / LIMITER_SPAN);
    return y < 1.0 ? y : 1.0;
}

} // namespace

extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_ikko_aura_core_audio_dsp_DspNative_nativeDecodePcm(
    JNIEnv* env,
    jclass,
    jobject inputBuffer,
    jint byteOffset,
    jint encoding,
    jfloatArray outArray,
    jint samples
) {
    if (samples <= 0) return JNI_TRUE;
    auto* base = static_cast<const uint8_t*>(env->GetDirectBufferAddress(inputBuffer));
    if (!base) return JNI_FALSE;
    const uint8_t* src = base + byteOffset;

    auto* dst = static_cast<float*>(env->GetPrimitiveArrayCritical(outArray, nullptr));
    if (!dst) return JNI_FALSE;

    switch (encoding) {
        case 1: { // PCM_16BIT
            int i = 0;
#if defined(__aarch64__)
            const float32x4_t vScale = vdupq_n_f32(INV_16);
            for (; i + 8 <= samples; i += 8) {
                int16x8_t raw;
                std::memcpy(&raw, src + i * 2, 16);
                int32x4_t lo = vmovl_s16(vget_low_s16(raw));
                int32x4_t hi = vmovl_high_s16(raw);
                vst1q_f32(dst + i, vmulq_f32(vcvtq_f32_s32(lo), vScale));
                vst1q_f32(dst + i + 4, vmulq_f32(vcvtq_f32_s32(hi), vScale));
            }
#endif
            for (; i < samples; ++i) {
                int16_t v;
                std::memcpy(&v, src + i * 2, 2);
                dst[i] = static_cast<float>(v) * INV_16;
            }
            break;
        }
        case 2: { // PCM_24BIT little-endian signed
            for (int i = 0; i < samples; ++i) {
                const uint8_t* p = src + i * 3;
                const int32_t v = (static_cast<int32_t>(static_cast<int8_t>(p[2])) << 16)
                                | (static_cast<int32_t>(p[1]) << 8)
                                | static_cast<int32_t>(p[0]);
                dst[i] = static_cast<float>(v) * INV_24;
            }
            break;
        }
        case 3: { // PCM_32BIT
            for (int i = 0; i < samples; ++i) {
                int32_t v;
                std::memcpy(&v, src + i * 4, 4);
                dst[i] = static_cast<float>(static_cast<double>(v) * INV_32);
            }
            break;
        }
        case 4: { // PCM_FLOAT
            std::memcpy(dst, src, static_cast<size_t>(samples) * sizeof(float));
            break;
        }
        default:
            env->ReleasePrimitiveArrayCritical(outArray, dst, JNI_ABORT);
            return JNI_FALSE;
    }

    env->ReleasePrimitiveArrayCritical(outArray, dst, 0);
    return JNI_TRUE;
}

JNIEXPORT jboolean JNICALL
Java_com_ikko_aura_core_audio_dsp_DspNative_nativeBiquadProcess(
    JNIEnv* env,
    jclass,
    jfloatArray bufferArray,
    jint startFrame,
    jint frames,
    jint channels,
    jint count,
    jdoubleArray targetGainsArray,
    jdoubleArray currentGainsArray,
    jdoubleArray coeffsArray,
    jdoubleArray stateArray
) {
    if (channels <= 0 || frames <= 0 || count <= 0) return JNI_FALSE;

    auto* buf = static_cast<float*>(env->GetPrimitiveArrayCritical(bufferArray, nullptr));
    auto* tgt = static_cast<double*>(env->GetPrimitiveArrayCritical(targetGainsArray, nullptr));
    auto* cur = static_cast<double*>(env->GetPrimitiveArrayCritical(currentGainsArray, nullptr));
    auto* coeff = static_cast<double*>(env->GetPrimitiveArrayCritical(coeffsArray, nullptr));
    auto* st = static_cast<double*>(env->GetPrimitiveArrayCritical(stateArray, nullptr));

    if (!buf || !tgt || !cur || !coeff || !st) {
        if (st) env->ReleasePrimitiveArrayCritical(stateArray, st, JNI_ABORT);
        if (coeff) env->ReleasePrimitiveArrayCritical(coeffsArray, coeff, JNI_ABORT);
        if (cur) env->ReleasePrimitiveArrayCritical(currentGainsArray, cur, JNI_ABORT);
        if (tgt) env->ReleasePrimitiveArrayCritical(targetGainsArray, tgt, JNI_ABORT);
        if (buf) env->ReleasePrimitiveArrayCritical(bufferArray, buf, JNI_ABORT);
        return JNI_FALSE;
    }

    bool recovered = false;

    for (int f = 0; f < count; ++f) {
        if (cur[f] == 0.0 && tgt[f] == 0.0) continue;
        const int o = f * 5;
        const double b0 = coeff[o];
        const double b1 = coeff[o + 1];
        const double b2 = coeff[o + 2];
        const double a1 = coeff[o + 3];
        const double a2 = coeff[o + 4];

#if defined(__aarch64__)
        if (channels == 2) {
            const int so = f * 4;
            double s1Arr[2] = { st[so], st[so + 2] };
            double s2Arr[2] = { st[so + 1], st[so + 3] };
            float64x2_t vs1 = vld1q_f64(s1Arr);
            float64x2_t vs2 = vld1q_f64(s2Arr);
            const float64x2_t vb0 = vdupq_n_f64(b0);
            const float64x2_t vb1 = vdupq_n_f64(b1);
            const float64x2_t vb2 = vdupq_n_f64(b2);
            const float64x2_t va1 = vdupq_n_f64(a1);
            const float64x2_t va2 = vdupq_n_f64(a2);

            float* p = buf + startFrame * 2;
            for (int n = 0; n < frames; ++n, p += 2) {
                const float64x2_t x = vcvt_f64_f32(vld1_f32(p));
                const float64x2_t y = vaddq_f64(vmulq_f64(vb0, x), vs1);
                vs1 = vaddq_f64(vsubq_f64(vmulq_f64(vb1, x), vmulq_f64(va1, y)), vs2);
                vs2 = vsubq_f64(vmulq_f64(vb2, x), vmulq_f64(va2, y));
                vst1_f32(p, vcvt_f32_f64(y));
            }

            vst1q_f64(s1Arr, vs1);
            vst1q_f64(s2Arr, vs2);
            for (int c = 0; c < 2; ++c) {
                double s1 = s1Arr[c];
                double s2 = s2Arr[c];
                if (!(std::fabs(s1) < STATE_LIMIT && std::fabs(s2) < STATE_LIMIT)) {
                    s1 = 0.0;
                    s2 = 0.0;
                    recovered = true;
                }
                st[so + c * 2] = s1;
                st[so + c * 2 + 1] = s2;
            }
            continue;
        }
#endif

        for (int ch = 0; ch < channels; ++ch) {
            const int so = (f * channels + ch) * 2;
            double s1 = st[so];
            double s2 = st[so + 1];
            int idx = startFrame * channels + ch;
            const int end = (startFrame + frames) * channels;
            while (idx < end) {
                const double x = static_cast<double>(buf[idx]);
                const double y = b0 * x + s1;
                s1 = b1 * x - a1 * y + s2;
                s2 = b2 * x - a2 * y;
                buf[idx] = static_cast<float>(y);
                idx += channels;
            }
            if (!(std::fabs(s1) < STATE_LIMIT && std::fabs(s2) < STATE_LIMIT)) {
                s1 = 0.0;
                s2 = 0.0;
                recovered = true;
            }
            st[so] = s1;
            st[so + 1] = s2;
        }
    }

    env->ReleasePrimitiveArrayCritical(stateArray, st, 0);
    env->ReleasePrimitiveArrayCritical(coeffsArray, coeff, JNI_ABORT);
    env->ReleasePrimitiveArrayCritical(currentGainsArray, cur, JNI_ABORT);
    env->ReleasePrimitiveArrayCritical(targetGainsArray, tgt, JNI_ABORT);
    env->ReleasePrimitiveArrayCritical(bufferArray, buf, 0);
    return recovered ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_ikko_aura_core_audio_dsp_DspNative_nativeLimiterProcess(
    JNIEnv* env,
    jclass,
    jfloatArray bufferArray,
    jint startFrame,
    jint frames,
    jint channels,
    jdouble release,
    jdoubleArray gainInOut
) {
    if (channels <= 0 || frames <= 0) return JNI_FALSE;

    auto* buf = static_cast<float*>(env->GetPrimitiveArrayCritical(bufferArray, nullptr));
    auto* gArr = static_cast<double*>(env->GetPrimitiveArrayCritical(gainInOut, nullptr));
    if (!buf || !gArr) {
        if (gArr) env->ReleasePrimitiveArrayCritical(gainInOut, gArr, JNI_ABORT);
        if (buf) env->ReleasePrimitiveArrayCritical(bufferArray, buf, JNI_ABORT);
        return JNI_FALSE;
    }

    double g = gArr[0];
    bool sawNonFinite = false;

    if (channels == 2) {
        float* p = buf + startFrame * 2;
        for (int n = 0; n < frames; ++n, p += 2) {
            const float l = p[0];
            const float r = p[1];
            const float al = std::fabs(l);
            const float ar = std::fabs(r);
            if (!std::isfinite(al) || !std::isfinite(ar)) {
                p[0] = 0.0f;
                p[1] = 0.0f;
                sawNonFinite = true;
                continue;
            }
            const double peak = static_cast<double>(al > ar ? al : ar);
            const double needed = (peak > LIMITER_KNEE) ? (limiterCurve(peak) / peak) : 1.0;
            g = (needed < g) ? needed : (needed + (g - needed) * release);
            const float gf = static_cast<float>(g);
            float yl = l * gf;
            float yr = r * gf;
            p[0] = yl > 1.0f ? 1.0f : (yl < -1.0f ? -1.0f : yl);
            p[1] = yr > 1.0f ? 1.0f : (yr < -1.0f ? -1.0f : yr);
        }
    } else {
        int idx = startFrame * channels;
        const int end = (startFrame + frames) * channels;
        while (idx < end) {
            double peak = 0.0;
            bool finite = true;
            for (int c = 0; c < channels; ++c) {
                const float a = std::fabs(buf[idx + c]);
                if (!std::isfinite(a)) {
                    finite = false;
                } else if (static_cast<double>(a) > peak) {
                    peak = static_cast<double>(a);
                }
            }
            if (!finite) {
                for (int c = 0; c < channels; ++c) buf[idx + c] = 0.0f;
                sawNonFinite = true;
                idx += channels;
                continue;
            }
            const double needed = (peak > LIMITER_KNEE) ? (limiterCurve(peak) / peak) : 1.0;
            g = (needed < g) ? needed : (needed + (g - needed) * release);
            const float gf = static_cast<float>(g);
            for (int c = 0; c < channels; ++c) {
                const float y = buf[idx + c] * gf;
                buf[idx + c] = y > 1.0f ? 1.0f : (y < -1.0f ? -1.0f : y);
            }
            idx += channels;
        }
    }

    gArr[0] = g;
    env->ReleasePrimitiveArrayCritical(gainInOut, gArr, 0);
    env->ReleasePrimitiveArrayCritical(bufferArray, buf, 0);
    return sawNonFinite ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jdouble JNICALL
Java_com_ikko_aura_core_audio_dsp_DspNative_nativeLoudnessChunk(
    JNIEnv* env,
    jclass,
    jfloatArray bufferArray,
    jint startFrame,
    jint frames,
    jint channels,
    jdoubleArray shelfArray,
    jdoubleArray highPassArray,
    jdoubleArray shelfStateArray,
    jdoubleArray highPassStateArray,
    jdoubleArray weightsArray
) {
    if (channels <= 0 || frames <= 0) return 0.0;

    auto* buf = static_cast<float*>(env->GetPrimitiveArrayCritical(bufferArray, nullptr));
    auto* sh = static_cast<double*>(env->GetPrimitiveArrayCritical(shelfArray, nullptr));
    auto* hp = static_cast<double*>(env->GetPrimitiveArrayCritical(highPassArray, nullptr));
    auto* shSt = static_cast<double*>(env->GetPrimitiveArrayCritical(shelfStateArray, nullptr));
    auto* hpSt = static_cast<double*>(env->GetPrimitiveArrayCritical(highPassStateArray, nullptr));
    auto* wts = static_cast<double*>(env->GetPrimitiveArrayCritical(weightsArray, nullptr));

    if (!buf || !sh || !hp || !shSt || !hpSt || !wts) {
        if (wts) env->ReleasePrimitiveArrayCritical(weightsArray, wts, JNI_ABORT);
        if (hpSt) env->ReleasePrimitiveArrayCritical(highPassStateArray, hpSt, JNI_ABORT);
        if (shSt) env->ReleasePrimitiveArrayCritical(shelfStateArray, shSt, JNI_ABORT);
        if (hp) env->ReleasePrimitiveArrayCritical(highPassArray, hp, JNI_ABORT);
        if (sh) env->ReleasePrimitiveArrayCritical(shelfArray, sh, JNI_ABORT);
        if (buf) env->ReleasePrimitiveArrayCritical(bufferArray, buf, JNI_ABORT);
        return 0.0;
    }

    const double sb0 = sh[0], sb1 = sh[1], sb2 = sh[2], sa1 = sh[3], sa2 = sh[4];
    const double hb0 = hp[0], hb1 = hp[1], hb2 = hp[2], ha1 = hp[3], ha2 = hp[4];
    double stepEnergy = 0.0;

#if defined(__aarch64__)
    if (channels == 2) {
        double ss1Arr[2] = { shSt[0], shSt[2] };
        double ss2Arr[2] = { shSt[1], shSt[3] };
        double hs1Arr[2] = { hpSt[0], hpSt[2] };
        double hs2Arr[2] = { hpSt[1], hpSt[3] };
        float64x2_t vss1 = vld1q_f64(ss1Arr);
        float64x2_t vss2 = vld1q_f64(ss2Arr);
        float64x2_t vhs1 = vld1q_f64(hs1Arr);
        float64x2_t vhs2 = vld1q_f64(hs2Arr);

        const float64x2_t vsb0 = vdupq_n_f64(sb0), vsb1 = vdupq_n_f64(sb1), vsb2 = vdupq_n_f64(sb2);
        const float64x2_t vsa1 = vdupq_n_f64(sa1), vsa2 = vdupq_n_f64(sa2);
        const float64x2_t vhb0 = vdupq_n_f64(hb0), vhb1 = vdupq_n_f64(hb1), vhb2 = vdupq_n_f64(hb2);
        const float64x2_t vha1 = vdupq_n_f64(ha1), vha2 = vdupq_n_f64(ha2);
        const float64x2_t vw = vld1q_f64(wts);

        const float* p = buf + startFrame * 2;
        for (int n = 0; n < frames; ++n, p += 2) {
            const float64x2_t x = vcvt_f64_f32(vld1_f32(p));
            const float64x2_t y1 = vaddq_f64(vmulq_f64(vsb0, x), vss1);
            vss1 = vaddq_f64(vsubq_f64(vmulq_f64(vsb1, x), vmulq_f64(vsa1, y1)), vss2);
            vss2 = vsubq_f64(vmulq_f64(vsb2, x), vmulq_f64(vsa2, y1));

            const float64x2_t y2 = vaddq_f64(vmulq_f64(vhb0, y1), vhs1);
            vhs1 = vaddq_f64(vsubq_f64(vmulq_f64(vhb1, y1), vmulq_f64(vha1, y2)), vhs2);
            vhs2 = vsubq_f64(vmulq_f64(vhb2, y1), vmulq_f64(vha2, y2));

            const float64x2_t sq = vmulq_f64(vw, vmulq_f64(y2, y2));
            const double e = vgetq_lane_f64(sq, 0) + vgetq_lane_f64(sq, 1);
            if (std::isfinite(e)) stepEnergy += e;
        }

        vst1q_f64(ss1Arr, vss1);
        vst1q_f64(ss2Arr, vss2);
        vst1q_f64(hs1Arr, vhs1);
        vst1q_f64(hs2Arr, vhs2);
        shSt[0] = ss1Arr[0]; shSt[1] = ss2Arr[0]; shSt[2] = ss1Arr[1]; shSt[3] = ss2Arr[1];
        hpSt[0] = hs1Arr[0]; hpSt[1] = hs2Arr[0]; hpSt[2] = hs1Arr[1]; hpSt[3] = hs2Arr[1];
    } else
#endif
    {
        int idx = startFrame * channels;
        for (int n = 0; n < frames; ++n) {
            double energy = 0.0;
            for (int c = 0; c < channels; ++c) {
                const double w = wts[c];
                const double x = static_cast<double>(buf[idx + c]);
                const int so = c * 2;
                const double y1 = sb0 * x + shSt[so];
                shSt[so] = sb1 * x - sa1 * y1 + shSt[so + 1];
                shSt[so + 1] = sb2 * x - sa2 * y1;
                const double y2 = hb0 * y1 + hpSt[so];
                hpSt[so] = hb1 * y1 - ha1 * y2 + hpSt[so + 1];
                hpSt[so + 1] = hb2 * y1 - ha2 * y2;
                if (w != 0.0) energy += w * y2 * y2;
            }
            idx += channels;
            if (std::isfinite(energy)) stepEnergy += energy;
        }
    }

    env->ReleasePrimitiveArrayCritical(weightsArray, wts, JNI_ABORT);
    env->ReleasePrimitiveArrayCritical(highPassStateArray, hpSt, 0);
    env->ReleasePrimitiveArrayCritical(shelfStateArray, shSt, 0);
    env->ReleasePrimitiveArrayCritical(highPassArray, hp, JNI_ABORT);
    env->ReleasePrimitiveArrayCritical(shelfArray, sh, JNI_ABORT);
    env->ReleasePrimitiveArrayCritical(bufferArray, buf, JNI_ABORT);
    return stepEnergy;
}

JNIEXPORT jboolean JNICALL
Java_com_ikko_aura_core_audio_dsp_DspNative_nativeEncodeFloat(
    JNIEnv* env,
    jclass,
    jfloatArray srcArray,
    jint samples,
    jobject dstBuffer
) {
    if (samples <= 0) return JNI_TRUE;
    auto* dst = static_cast<uint8_t*>(env->GetDirectBufferAddress(dstBuffer));
    if (!dst) return JNI_FALSE;
    const jlong cap = env->GetDirectBufferCapacity(dstBuffer);
    const size_t bytes = static_cast<size_t>(samples) * sizeof(float);
    if (cap < static_cast<jlong>(bytes)) return JNI_FALSE;

    auto* src = static_cast<float*>(env->GetPrimitiveArrayCritical(srcArray, nullptr));
    if (!src) return JNI_FALSE;
    std::memcpy(dst, src, bytes);
    env->ReleasePrimitiveArrayCritical(srcArray, src, JNI_ABORT);
    return JNI_TRUE;
}

} // extern "C"
