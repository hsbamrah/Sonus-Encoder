#ifndef SONUS_OPUS_BRIDGE_H
#define SONUS_OPUS_BRIDGE_H

#include <cstdint>
#include <functional>
#include <string>
#include <vector>

struct OpusBridgeResult {
    int exitCode;
    std::string log;
};

struct OpusEncodeOptions {
    int rateMode = 0;               // 0 = VBR, 1 = CVBR, 2 = CBR
    int application = 0;            // 0 = AUDIO, 1 = VOIP, 2 = RESTRICTED_LOWDELAY
    int signalHint = 0;             // 0 = AUTO, 1 = MUSIC, 2 = VOICE
    int complexity = 10;            // 0..10
    int frameDurationTenthsMs = 200;// 25, 50, 100, 200, 400, 600 (2.5..60 ms)
    int maxBandwidth = 0;           // 0 = AUTO, 1 = FB, 2 = SWB, 3 = WB, 4 = MB, 5 = NB
    bool dtxEnabled = false;        // Discontinuous transmission
};

struct OpusVorbisTags {
    std::string title;
    std::string artist;
    std::string album;
    std::string year;
    std::string genre;
    std::vector<uint8_t> coverArtBytes;
};

/**
 * Encodes an uncompressed 16-bit PCM WAV file (or "-" for stdin) into an RFC 7845
 * Ogg Opus (.opus / .ogg) stream using the bundled libopus 1.6.1 multistream encoder.
 */
OpusBridgeResult runOpusEncode(
    int bitrateKbps,
    const std::string& inputWavPath,
    const std::string& outputOpusPath,
    const OpusEncodeOptions& options,
    const OpusVorbisTags& tags,
    const std::function<void(int)>& onProgress = nullptr
);

void requestOpusCancel();
void clearOpusCancel();

std::string getSonusOpusVersion();

#endif // SONUS_OPUS_BRIDGE_H
