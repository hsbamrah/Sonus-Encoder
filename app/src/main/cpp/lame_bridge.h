#pragma once

#include <functional>
#include <string>

struct LameBridgeResult {
    int exitCode;
    std::string log;
};

struct LameId3Tags {
    std::string title;
    std::string artist;
    std::string album;
    std::string year;
    std::string genre;
};

LameBridgeResult runLameMp3Encode(
    int bitrateKbps,
    const std::string& inputWavPath,
    const std::string& outputMp3Path,
    const LameId3Tags& tags,
    const std::function<void(int)>& progressCallback = nullptr
);

std::string getSonusLameVersion();
