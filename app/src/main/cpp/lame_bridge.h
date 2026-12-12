#pragma once

#include <cstdint>
#include <functional>
#include <string>
#include <vector>

struct LameBridgeResult {
    int exitCode;
    std::string log;
};

struct LameEncodeOptions {
    int rateMode = 0;          // 0 = CBR, 1 = VBR (V0..V9), 2 = ABR
    int vbrQuality = 2;        // 0..9 (V0 best .. V9 smallest)
    int stereoMode = 0;        // 0 = Joint Stereo, 1 = True Stereo, 2 = Forced M/S
    int algorithmQuality = 2;  // 0..9 (0 best .. 9 fastest)
    int lowpassHz = 0;         // 0 = Auto, else explicit cutoff in Hz
};

struct LameId3Tags {
    std::string title;
    std::string artist;
    std::string album;
    std::string year;
    std::string genre;
    std::vector<uint8_t> coverArtBytes;
};

LameBridgeResult runLameMp3Encode(
    int bitrateKbps,
    const std::string& inputWavPath,
    const std::string& outputMp3Path,
    const LameEncodeOptions& options,
    const LameId3Tags& tags,
    const std::function<void(int)>& progressCallback = nullptr
);

void requestLameCancel();
void clearLameCancel();

std::string getSonusLameVersion();
