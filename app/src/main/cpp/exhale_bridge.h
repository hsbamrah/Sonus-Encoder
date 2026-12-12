#ifndef SONUS_EXHALE_BRIDGE_H
#define SONUS_EXHALE_BRIDGE_H

#include <functional>
#include <string>

struct ExhaleBridgeResult {
    int exitCode;
    std::string log;
};

/**
 * Encodes an uncompressed PCM WAV file into an ISO/IEC 23003-3 xHE-AAC / MPEG-D USAC
 * M4A/MP4 bitstream using the embedded exhale v1.2.2 encoder.
 *
 * @param presetCode Preset code: "a"-"g" (xHE-AAC eSBR) or "0"-"9" (MPEG-D USAC).
 * @param noiseFilling Enable or disable USAC noise filling (default true).
 * @param indepFramePeriod Independent/random-access frame interval (0 = Auto, else 1..99).
 * @param inputWavPath Path to 16-bit PCM WAV file (24/32/44.1/48 kHz, 1/2/6 channels).
 * @param outputMp4Path Destination .m4a or .mp4 file path.
 * @param onProgress Optional synchronous callback invoked with percentage 0..100 on caller thread.
 */
ExhaleBridgeResult runExhaleEncode(
    const std::string& presetCode,
    bool noiseFilling,
    int indepFramePeriod,
    const std::string& inputWavPath,
    const std::string& outputMp4Path,
    const std::function<void(int)>& onProgress = nullptr
);

#endif // SONUS_EXHALE_BRIDGE_H
