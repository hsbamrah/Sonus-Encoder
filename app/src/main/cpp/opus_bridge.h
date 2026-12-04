#ifndef SONUS_OPUS_BRIDGE_H
#define SONUS_OPUS_BRIDGE_H

#include <functional>
#include <string>

struct OpusBridgeResult {
    int exitCode;
    std::string log;
};

/**
 * Encodes an uncompressed 16-bit PCM WAV file (or "-" for stdin) into an RFC 7845
 * Ogg Opus (.opus / .ogg) stream using the bundled libopus 1.6.1 multistream encoder.
 *
 * @param bitrateKbps Target bitrate in kbps (6 to 510).
 * @param inputWavPath Path to 16-bit PCM WAV file (8/12/16/24/48 kHz, 1/2/6 channels) or "-".
 * @param outputOpusPath Destination .opus or .ogg file path.
 * @param onProgress Optional synchronous callback invoked with percentage 0..100 on caller thread.
 */
OpusBridgeResult runOpusEncode(
    int bitrateKbps,
    const std::string& inputWavPath,
    const std::string& outputOpusPath,
    const std::function<void(int)>& onProgress = nullptr
);

std::string getSonusOpusVersion();

#endif // SONUS_OPUS_BRIDGE_H
