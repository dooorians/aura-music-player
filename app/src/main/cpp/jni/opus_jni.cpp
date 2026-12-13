// Décodage Opus dans le processus de l'appli, par la libopus du système (voir prebuilt/README.md).
// Les appels sont ceux de C2SoftOpusDec (AOSP) : création multistream à 48 kHz, OPUS_SET_GAIN,
// opus_multistream_decode en 16 bits, OPUS_RESET_STATE au vidage. Le rognage des échantillons
// (retard du codec, pré-roulage) est fait côté Kotlin, comme le fait C2SoftOpusDec après l'appel.
#include <jni.h>
#include <cstdint>

extern "C" {
struct OpusMSDecoder;
OpusMSDecoder *opus_multistream_decoder_create(int32_t Fs, int channels, int streams, int coupled_streams,
                                               const unsigned char *mapping, int *error);
int opus_multistream_decode(OpusMSDecoder *st, const unsigned char *data, int32_t len, int16_t *pcm,
                            int frame_size, int decode_fec);
int opus_multistream_decoder_ctl(OpusMSDecoder *st, int request, ...);
void opus_multistream_decoder_destroy(OpusMSDecoder *st);
}

namespace {
constexpr int OPUS_OK = 0;
constexpr int OPUS_RESET_STATE = 4028;
constexpr int OPUS_SET_GAIN_REQUEST = 4034;
constexpr int RATE = 48000;
constexpr int MAX_SAMPLES_PER_CHANNEL = 960 * 6; // kMaxOpusOutputPacketSizeSamples
} // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_ikko_aura_player_opus_OpusNative_nativeCreate(JNIEnv *, jclass, jint channels, jint gainQ8) {
    // Une ou deux voies : la disposition par défaut de C2SoftOpusDec, {0, 1}, un flux.
    const unsigned char mapping[2] = {0, 1};
    int status = -1;
    OpusMSDecoder *d = opus_multistream_decoder_create(RATE, channels, 1, channels > 1 ? 1 : 0, mapping, &status);
    if (d == nullptr || status != OPUS_OK) {
        if (d != nullptr) opus_multistream_decoder_destroy(d);
        return 0;
    }
    if (opus_multistream_decoder_ctl(d, OPUS_SET_GAIN_REQUEST, static_cast<int32_t>(gainQ8)) != OPUS_OK) {
        opus_multistream_decoder_destroy(d);
        return 0;
    }
    return reinterpret_cast<jlong>(d);
}

JNIEXPORT jint JNICALL
Java_com_ikko_aura_player_opus_OpusNative_nativeDecode(JNIEnv *env, jclass, jlong handle, jobject in, jint offset,
                                                      jint size, jobject out) {
    auto *d = reinterpret_cast<OpusMSDecoder *>(handle);
    auto *src = static_cast<const unsigned char *>(env->GetDirectBufferAddress(in));
    auto *dst = static_cast<int16_t *>(env->GetDirectBufferAddress(out));
    if (d == nullptr || src == nullptr || dst == nullptr) return -1;
    return opus_multistream_decode(d, src + offset, size, dst, MAX_SAMPLES_PER_CHANNEL, 0);
}

JNIEXPORT void JNICALL
Java_com_ikko_aura_player_opus_OpusNative_nativeReset(JNIEnv *, jclass, jlong handle) {
    if (handle != 0) opus_multistream_decoder_ctl(reinterpret_cast<OpusMSDecoder *>(handle), OPUS_RESET_STATE);
}

JNIEXPORT void JNICALL
Java_com_ikko_aura_player_opus_OpusNative_nativeRelease(JNIEnv *, jclass, jlong handle) {
    if (handle != 0) opus_multistream_decoder_destroy(reinterpret_cast<OpusMSDecoder *>(handle));
}

} // extern "C"
