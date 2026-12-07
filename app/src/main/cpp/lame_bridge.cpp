#include "lame_bridge.h"

#include <lame.h>

#include <algorithm>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <sstream>
#include <vector>

namespace {

struct WavHeaderInfo {
    uint16_t audioFormat = 0;
    uint16_t channels = 0;
    uint32_t sampleRate = 0;
    uint16_t bitsPerSample = 0;
    int64_t dataOffset = -1;
    uint32_t dataSize = 0;
};

uint16_t readLe16(const uint8_t* p) {
    return static_cast<uint16_t>(p[0]) | (static_cast<uint16_t>(p[1]) << 8);
}

uint32_t readLe32(const uint8_t* p) {
    return static_cast<uint32_t>(p[0]) |
           (static_cast<uint32_t>(p[1]) << 8) |
           (static_cast<uint32_t>(p[2]) << 16) |
           (static_cast<uint32_t>(p[3]) << 24);
}

bool parseWavHeader(FILE* fp, WavHeaderInfo& out) {
    uint8_t riff[12];
    if (std::fread(riff, 1, 12, fp) != 12) {
        return false;
    }
    if (std::memcmp(riff, "RIFF", 4) != 0 || std::memcmp(riff + 8, "WAVE", 4) != 0) {
        return false;
    }

    bool foundFmt = false;
    bool foundData = false;
    uint8_t chunkHdr[8];

    while (std::fread(chunkHdr, 1, 8, fp) == 8) {
        const uint32_t chunkSize = readLe32(chunkHdr + 4);
        if (std::memcmp(chunkHdr, "fmt ", 4) == 0) {
            if (chunkSize < 16) {
                return false;
            }
            uint8_t fmtBuf[16];
            if (std::fread(fmtBuf, 1, 16, fp) != 16) {
                return false;
            }
            out.audioFormat = readLe16(fmtBuf + 0);
            out.channels = readLe16(fmtBuf + 2);
            out.sampleRate = readLe32(fmtBuf + 4);
            out.bitsPerSample = readLe16(fmtBuf + 14);
            if (chunkSize > 16) {
                std::fseek(fp, static_cast<long>(chunkSize - 16), SEEK_CUR);
            }
            foundFmt = true;
        } else if (std::memcmp(chunkHdr, "data", 4) == 0) {
            out.dataOffset = std::ftell(fp);
            out.dataSize = chunkSize;
            foundData = true;
            break;
        } else {
            const long skip = static_cast<long>(chunkSize) + (chunkSize & 1u ? 1L : 0L);
            if (std::fseek(fp, skip, SEEK_CUR) != 0) {
                break;
            }
        }
    }

    return foundFmt && foundData &&
           out.audioFormat == 1 &&
           out.bitsPerSample == 16 &&
           (out.channels == 1 || out.channels == 2) &&
           out.sampleRate >= 8000 && out.sampleRate <= 48000;
}

} // namespace

std::string getSonusLameVersion() {
    const char* ver = get_lame_version();
    if (ver != nullptr && ver[0] != '\0') {
        return std::string("LAME ") + ver + " (MPEG-1/2 Layer III MP3)";
    }
    return "LAME 3.100 (MPEG-1/2 Layer III MP3)";
}

LameBridgeResult runLameMp3Encode(
    int bitrateKbps,
    const std::string& inputWavPath,
    const std::string& outputMp3Path,
    const LameId3Tags& tags,
    const std::function<void(int)>& progressCallback
) {
    std::ostringstream log;

    FILE* inFp = std::fopen(inputWavPath.c_str(), "rb");
    if (inFp == nullptr) {
        return { -1, "Unable to open input WAV for MP3 encoding: " + inputWavPath };
    }

    WavHeaderInfo wav;
    if (!parseWavHeader(inFp, wav)) {
        std::fclose(inFp);
        return { -2, "Invalid or unsupported WAV header for LAME MP3 (requires 16-bit PCM mono/stereo, 8-48 kHz)." };
    }

    FILE* outFp = std::fopen(outputMp3Path.c_str(), "wb");
    if (outFp == nullptr) {
        std::fclose(inFp);
        return { -3, "Unable to create output MP3 file: " + outputMp3Path };
    }

    const int clampedBitrate = std::max(32, std::min(320, bitrateKbps));

    lame_t gfp = lame_init();
    if (gfp == nullptr) {
        std::fclose(outFp);
        std::fclose(inFp);
        return { -4, "lame_init() failed." };
    }

    lame_set_in_samplerate(gfp, static_cast<int>(wav.sampleRate));
    lame_set_out_samplerate(gfp, static_cast<int>(wav.sampleRate));
    lame_set_num_channels(gfp, static_cast<int>(wav.channels));
    lame_set_mode(gfp, wav.channels == 1 ? MONO : JOINT_STEREO);
    lame_set_VBR(gfp, vbr_off);
    lame_set_brate(gfp, clampedBitrate);
    lame_set_quality(gfp, 2); // High quality psychoacoustic model
    lame_set_bWriteVbrTag(gfp, 1); // Write Info/Xing header for accurate duration & seeking
    lame_set_write_id3tag_automatic(gfp, 0);

    // Prepare ID3v2 tags (for maximum compatibility with legacy players & car stereos)
    id3tag_init(gfp);
    id3tag_add_v2(gfp);
    id3tag_v2_only(gfp);
    if (!tags.title.empty()) id3tag_set_title(gfp, tags.title.c_str());
    if (!tags.artist.empty()) id3tag_set_artist(gfp, tags.artist.c_str());
    if (!tags.album.empty()) id3tag_set_album(gfp, tags.album.c_str());
    if (!tags.year.empty()) id3tag_set_year(gfp, tags.year.c_str());
    if (!tags.genre.empty()) id3tag_set_genre(gfp, tags.genre.c_str());
    id3tag_set_comment(gfp, "Sonus Encoder");

    if (lame_init_params(gfp) < 0) {
        lame_close(gfp);
        std::fclose(outFp);
        std::fclose(inFp);
        return { -5, "lame_init_params() failed for requested bitrate/sample rate." };
    }

    // Write ID3v2 tag header at offset 0 if non-empty
    long audioStartOffset = 0;
    const size_t id3Size = lame_get_id3v2_tag(gfp, nullptr, 0);
    if (id3Size > 0) {
        std::vector<uint8_t> id3Buf(id3Size);
        const size_t writtenTag = lame_get_id3v2_tag(gfp, id3Buf.data(), id3Buf.size());
        if (writtenTag > 0) {
            std::fwrite(id3Buf.data(), 1, writtenTag, outFp);
            audioStartOffset = static_cast<long>(writtenTag);
        }
    }

    // Stream PCM blocks through LAME with large 8192-sample chunks for fast throughput
    constexpr size_t kChunkFrames = 8192;
    const size_t bytesPerFrame = static_cast<size_t>(wav.channels) * 2u;
    const uint64_t totalFrames = wav.dataSize / bytesPerFrame;

    std::vector<int16_t> pcmInterleaved(kChunkFrames * wav.channels);
    std::vector<int16_t> monoBuf;
    if (wav.channels == 1) {
        monoBuf.resize(kChunkFrames);
    }
    // LAME recommends mp3buf_size >= 1.25 * num_samples + 7200
    std::vector<uint8_t> mp3Buf(static_cast<size_t>(kChunkFrames * 1.25) + 16384);

    uint64_t framesRemaining = totalFrames;
    uint64_t framesProcessed = 0;
    int lastPercent = -1;
    int encodeError = 0;

    if (progressCallback) {
        progressCallback(0);
    }

    while (framesRemaining > 0) {
        const size_t toRead = static_cast<size_t>(std::min<uint64_t>(kChunkFrames, framesRemaining));
        const size_t samplesRead = std::fread(
            pcmInterleaved.data(),
            bytesPerFrame,
            toRead,
            inFp
        );
        if (samplesRead == 0) {
            break;
        }

        int encodedBytes = 0;
        if (wav.channels == 1) {
            encodedBytes = lame_encode_buffer(
                gfp,
                pcmInterleaved.data(),
                pcmInterleaved.data(),
                static_cast<int>(samplesRead),
                mp3Buf.data(),
                static_cast<int>(mp3Buf.size())
            );
        } else {
            encodedBytes = lame_encode_buffer_interleaved(
                gfp,
                pcmInterleaved.data(),
                static_cast<int>(samplesRead),
                mp3Buf.data(),
                static_cast<int>(mp3Buf.size())
            );
        }

        if (encodedBytes < 0) {
            encodeError = encodedBytes;
            break;
        }
        if (encodedBytes > 0) {
            if (std::fwrite(mp3Buf.data(), 1, static_cast<size_t>(encodedBytes), outFp) != static_cast<size_t>(encodedBytes)) {
                encodeError = -6;
                break;
            }
        }

        framesRemaining -= samplesRead;
        framesProcessed += samplesRead;

        if (progressCallback && totalFrames > 0) {
            const int pct = static_cast<int>((framesProcessed * 99u) / totalFrames);
            if (pct != lastPercent) {
                lastPercent = pct;
                progressCallback(pct);
            }
        }
    }

    if (encodeError == 0) {
        const int flushBytes = lame_encode_flush(
            gfp,
            mp3Buf.data(),
            static_cast<int>(mp3Buf.size())
        );
        if (flushBytes < 0) {
            encodeError = flushBytes;
        } else if (flushBytes > 0) {
            std::fwrite(mp3Buf.data(), 1, static_cast<size_t>(flushBytes), outFp);
        }
    }

    // Write Xing/Info frame at audioStartOffset for exact duration & fast scrubbing
    if (encodeError == 0) {
        const size_t xingSize = lame_get_lametag_frame(gfp, nullptr, 0);
        if (xingSize > 0 && xingSize <= mp3Buf.size()) {
            const size_t actualXing = lame_get_lametag_frame(gfp, mp3Buf.data(), mp3Buf.size());
            if (actualXing > 0 && std::fseek(outFp, audioStartOffset, SEEK_SET) == 0) {
                std::fwrite(mp3Buf.data(), 1, actualXing, outFp);
            }
        }
    }

    std::fflush(outFp);
    std::fclose(outFp);
    std::fclose(inFp);
    lame_close(gfp);

    if (encodeError != 0) {
        log << "LAME MP3 encoding failed with code " << encodeError;
        return { encodeError, log.str() };
    }

    if (progressCallback) {
        progressCallback(100);
    }

    log << getSonusLameVersion() << " encoded " << framesProcessed << " frames @ "
        << clampedBitrate << " kbps CBR (" << wav.channels << "ch, " << wav.sampleRate << " Hz)";
    return { 0, log.str() };
}
