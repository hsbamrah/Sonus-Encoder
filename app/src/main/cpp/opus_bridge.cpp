#include "opus_bridge.h"

#include <algorithm>
#include <atomic>
#include <cmath>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <fstream>
#include <iomanip>
#include <iostream>
#include <sstream>
#include <string>
#include <vector>

#include <opus.h>
#include <opus_multistream.h>

namespace {

std::atomic<bool> gOpusCancelRequested(false);

uint16_t readLE16(const uint8_t* p) {
    return static_cast<uint16_t>(p[0]) | (static_cast<uint16_t>(p[1]) << 8);
}

uint32_t readLE32(const uint8_t* p) {
    return static_cast<uint32_t>(p[0]) |
           (static_cast<uint32_t>(p[1]) << 8) |
           (static_cast<uint32_t>(p[2]) << 16) |
           (static_cast<uint32_t>(p[3]) << 24);
}

void pushLE16(std::vector<uint8_t>& out, uint16_t v) {
    out.push_back(static_cast<uint8_t>(v & 0xFF));
    out.push_back(static_cast<uint8_t>((v >> 8) & 0xFF));
}

void pushLE32(std::vector<uint8_t>& out, uint32_t v) {
    out.push_back(static_cast<uint8_t>(v & 0xFF));
    out.push_back(static_cast<uint8_t>((v >> 8) & 0xFF));
    out.push_back(static_cast<uint8_t>((v >> 16) & 0xFF));
    out.push_back(static_cast<uint8_t>((v >> 24) & 0xFF));
}

void pushBE32(std::vector<uint8_t>& out, uint32_t v) {
    out.push_back(static_cast<uint8_t>((v >> 24) & 0xFF));
    out.push_back(static_cast<uint8_t>((v >> 16) & 0xFF));
    out.push_back(static_cast<uint8_t>((v >> 8) & 0xFF));
    out.push_back(static_cast<uint8_t>(v & 0xFF));
}

void pushLE64(std::vector<uint8_t>& out, uint64_t v) {
    for (int i = 0; i < 8; ++i) {
        out.push_back(static_cast<uint8_t>((v >> (i * 8)) & 0xFF));
    }
}

void pushStr(std::vector<uint8_t>& out, const std::string& s) {
    out.insert(out.end(), s.begin(), s.end());
}

std::string base64Encode(const uint8_t* data, size_t len) {
    static const char kTable[] =
        "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
    std::string out;
    out.reserve(((len + 2) / 3) * 4);
    size_t i = 0;
    while (i + 3 <= len) {
        const uint32_t v = (static_cast<uint32_t>(data[i]) << 16) |
                           (static_cast<uint32_t>(data[i + 1]) << 8) |
                           static_cast<uint32_t>(data[i + 2]);
        out.push_back(kTable[(v >> 18) & 0x3F]);
        out.push_back(kTable[(v >> 12) & 0x3F]);
        out.push_back(kTable[(v >> 6) & 0x3F]);
        out.push_back(kTable[v & 0x3F]);
        i += 3;
    }
    const size_t rem = len - i;
    if (rem == 1) {
        const uint32_t v = static_cast<uint32_t>(data[i]) << 16;
        out.push_back(kTable[(v >> 18) & 0x3F]);
        out.push_back(kTable[(v >> 12) & 0x3F]);
        out.push_back('=');
        out.push_back('=');
    } else if (rem == 2) {
        const uint32_t v = (static_cast<uint32_t>(data[i]) << 16) |
                           (static_cast<uint32_t>(data[i + 1]) << 8);
        out.push_back(kTable[(v >> 18) & 0x3F]);
        out.push_back(kTable[(v >> 12) & 0x3F]);
        out.push_back(kTable[(v >> 6) & 0x3F]);
        out.push_back('=');
    }
    return out;
}

uint32_t oggCrc32(const uint8_t* data, size_t len) {
    static uint32_t table[256];
    static bool initialized = false;
    if (!initialized) {
        for (uint32_t i = 0; i < 256; ++i) {
            uint32_t r = i << 24;
            for (int j = 0; j < 8; ++j) {
                r = (r & 0x80000000U) ? ((r << 1) ^ 0x04C11DB7U) : (r << 1);
            }
            table[i] = r;
        }
        initialized = true;
    }

    uint32_t crc = 0;
    for (size_t i = 0; i < len; ++i) {
        crc = (crc << 8) ^ table[((crc >> 24) ^ data[i]) & 0xFFU];
    }
    return crc;
}

class OggWriter {
public:
    OggWriter(std::ostream& out, uint32_t serial)
        : out_(out), serial_(serial), pageSeq_(0), bytesWritten_(0) {}

    bool writeRawPage(
        const std::vector<uint8_t>& lacing,
        const uint8_t* bodyData,
        size_t bodySize,
        uint8_t headerType,
        uint64_t granulePos
    ) {
        if (lacing.size() > 255) {
            return false;
        }

        std::vector<uint8_t> page;
        page.reserve(27 + lacing.size() + bodySize);

        pushStr(page, "OggS");
        page.push_back(0); // stream_structure_version
        page.push_back(headerType);
        pushLE64(page, granulePos);
        pushLE32(page, serial_);
        pushLE32(page, pageSeq_++);
        pushLE32(page, 0); // CRC placeholder at offset 22
        page.push_back(static_cast<uint8_t>(lacing.size()));
        page.insert(page.end(), lacing.begin(), lacing.end());
        if (bodySize > 0 && bodyData != nullptr) {
            page.insert(page.end(), bodyData, bodyData + bodySize);
        }

        const uint32_t crc = oggCrc32(&page[0], page.size());
        page[22] = static_cast<uint8_t>(crc & 0xFF);
        page[23] = static_cast<uint8_t>((crc >> 8) & 0xFF);
        page[24] = static_cast<uint8_t>((crc >> 16) & 0xFF);
        page[25] = static_cast<uint8_t>((crc >> 24) & 0xFF);

        out_.write(reinterpret_cast<const char*>(&page[0]), static_cast<std::streamsize>(page.size()));
        if (!out_.good()) {
            return false;
        }
        bytesWritten_ += page.size();
        return true;
    }

    bool writePage(
        const std::vector<std::vector<uint8_t>>& packets,
        uint8_t headerType,
        uint64_t granulePos
    ) {
        std::vector<uint8_t> lacing;
        std::vector<uint8_t> body;

        for (size_t i = 0; i < packets.size(); ++i) {
            const std::vector<uint8_t>& pkt = packets[i];
            size_t rem = pkt.size();
            while (rem >= 255) {
                lacing.push_back(255);
                rem -= 255;
            }
            lacing.push_back(static_cast<uint8_t>(rem));
            body.insert(body.end(), pkt.begin(), pkt.end());
        }

        return writeRawPage(lacing, body.empty() ? nullptr : &body[0], body.size(), headerType, granulePos);
    }

    // Writes a single potentially large packet (e.g., OpusTags with embedded cover art)
    // across one or more Ogg pages with proper RFC 3533 continuation flags and granule positions.
    bool writeLargePacket(
        const std::vector<uint8_t>& pkt,
        uint8_t firstPageFlags,
        uint64_t finalGranule
    ) {
        std::vector<uint8_t> allLacing;
        size_t rem = pkt.size();
        while (rem >= 255) {
            allLacing.push_back(255);
            rem -= 255;
        }
        allLacing.push_back(static_cast<uint8_t>(rem));

        size_t lacingIdx = 0;
        size_t byteOffset = 0;
        bool isFirstPage = true;

        while (lacingIdx < allLacing.size()) {
            const size_t segCount = std::min<size_t>(255, allLacing.size() - lacingIdx);
            const bool isLastPage = (lacingIdx + segCount >= allLacing.size());

            std::vector<uint8_t> pageLacing(
                allLacing.begin() + static_cast<std::ptrdiff_t>(lacingIdx),
                allLacing.begin() + static_cast<std::ptrdiff_t>(lacingIdx + segCount)
            );

            size_t chunkBytes = 0;
            for (size_t s = 0; s < segCount; ++s) {
                chunkBytes += pageLacing[s];
            }

            const uint8_t flags = isFirstPage ? firstPageFlags : static_cast<uint8_t>(0x01);
            const uint64_t granule = isLastPage ? finalGranule : 0xFFFFFFFFFFFFFFFFULL;

            const uint8_t* ptr = (chunkBytes > 0) ? (&pkt[0] + byteOffset) : nullptr;
            if (!writeRawPage(pageLacing, ptr, chunkBytes, flags, granule)) {
                return false;
            }

            lacingIdx += segCount;
            byteOffset += chunkBytes;
            isFirstPage = false;
        }
        return true;
    }

    size_t bytesWritten() const { return bytesWritten_; }

private:
    std::ostream& out_;
    uint32_t serial_;
    uint32_t pageSeq_;
    size_t bytesWritten_;
};

struct WavHeaderInfo {
    uint16_t audioFormat;
    uint16_t channels;
    uint32_t sampleRate;
    uint16_t bitsPerSample;
    uint32_t dataSize; // 0xFFFFFFFF if streamed from pipe
};

bool readExact(std::istream& in, uint8_t* dst, size_t n) {
    in.read(reinterpret_cast<char*>(dst), static_cast<std::streamsize>(n));
    return static_cast<size_t>(in.gcount()) == n;
}

bool skipBytes(std::istream& in, size_t n) {
    uint8_t scratch[512];
    size_t left = n;
    while (left > 0) {
        const size_t chunk = std::min(left, sizeof(scratch));
        if (!readExact(in, scratch, chunk)) {
            return false;
        }
        left -= chunk;
    }
    return true;
}

bool parseWavHeader(std::istream& in, WavHeaderInfo& info, std::string& err) {
    uint8_t riff[12];
    if (!readExact(in, riff, 12)) {
        err = "Input WAV stream is truncated or empty.";
        return false;
    }
    if (std::memcmp(riff, "RIFF", 4) != 0 || std::memcmp(riff + 8, "WAVE", 4) != 0) {
        err = "Input audio must be a standard RIFF WAVE stream.";
        return false;
    }

    bool foundFmt = false;
    bool foundData = false;
    info.audioFormat = 0;
    info.channels = 0;
    info.sampleRate = 0;
    info.bitsPerSample = 0;
    info.dataSize = 0;

    while (!foundData) {
        uint8_t chunkHdr[8];
        if (!readExact(in, chunkHdr, 8)) {
            err = "Unexpected EOF while scanning WAV chunks.";
            return false;
        }
        const uint32_t chunkSize = readLE32(chunkHdr + 4);

        if (std::memcmp(chunkHdr, "fmt ", 4) == 0) {
            if (chunkSize < 16) {
                err = "Invalid WAV fmt chunk size.";
                return false;
            }
            std::vector<uint8_t> fmt(chunkSize);
            if (!readExact(in, &fmt[0], chunkSize)) {
                err = "Truncated WAV fmt chunk.";
                return false;
            }
            info.audioFormat = readLE16(&fmt[0]);
            info.channels = readLE16(&fmt[2]);
            info.sampleRate = readLE32(&fmt[4]);
            info.bitsPerSample = readLE16(&fmt[14]);

            // Handle WAVE_FORMAT_EXTENSIBLE (0xFFFE) PCM subtype
            if (info.audioFormat == 0xFFFE && chunkSize >= 40) {
                const uint16_t subFormat = readLE16(&fmt[24]);
                info.audioFormat = subFormat;
            }
            if ((chunkSize & 1U) != 0) {
                skipBytes(in, 1);
            }
            foundFmt = true;
        } else if (std::memcmp(chunkHdr, "data", 4) == 0) {
            info.dataSize = chunkSize;
            foundData = true;
        } else {
            const size_t toSkip = static_cast<size_t>(chunkSize) + (chunkSize & 1U);
            if (!skipBytes(in, toSkip)) {
                err = "Unexpected EOF while skipping WAV metadata chunk.";
                return false;
            }
        }
    }

    if (!foundFmt) {
        err = "WAV stream is missing a fmt chunk.";
        return false;
    }
    if (info.audioFormat != 1 || info.bitsPerSample != 16) {
        err = "Only 16-bit linear PCM WAV input is supported by the Opus bridge.";
        return false;
    }
    if (info.channels != 1 && info.channels != 2 && info.channels != 6) {
        err = "Opus bridge supports 1 (mono), 2 (stereo), or 6 (5.1 surround) channels.";
        return false;
    }
    if (info.sampleRate != 8000 && info.sampleRate != 12000 &&
        info.sampleRate != 16000 && info.sampleRate != 24000 &&
        info.sampleRate != 48000) {
        err = "Opus sample rate must be 8000, 12000, 16000, 24000, or 48000 Hz.";
        return false;
    }
    return true;
}

std::vector<uint8_t> buildOpusHead(
    uint8_t channels,
    uint16_t preSkip48k,
    uint32_t inputSampleRate
) {
    std::vector<uint8_t> head;
    pushStr(head, "OpusHead");
    head.push_back(1); // Version 1 (RFC 7845)
    head.push_back(channels);
    pushLE16(head, preSkip48k);
    pushLE32(head, inputSampleRate);
    pushLE16(head, 0); // Output gain (0 dB)

    if (channels <= 2) {
        head.push_back(0); // Channel mapping family 0 (mono / stereo)
    } else {
        // Channel mapping family 1 (Vorbis 5.1 order: FL, FC, FR, BL, BR, LFE)
        head.push_back(1);
        head.push_back(4); // stream_count
        head.push_back(2); // coupled_count
        // Standard RFC 7845 5.1 channel mapping
        const uint8_t mapping51[6] = { 0, 4, 1, 2, 3, 5 };
        for (int i = 0; i < 6; ++i) {
            head.push_back(mapping51[i]);
        }
    }
    return head;
}

std::vector<uint8_t> buildOpusTags(const std::string& vendor, const OpusVorbisTags& meta) {
    std::vector<std::string> comments;
    comments.push_back("ENCODER=Sonus Encoder");
    if (!meta.title.empty()) comments.push_back("TITLE=" + meta.title);
    if (!meta.artist.empty()) comments.push_back("ARTIST=" + meta.artist);
    if (!meta.album.empty()) comments.push_back("ALBUM=" + meta.album);
    if (!meta.year.empty()) comments.push_back("DATE=" + meta.year);
    if (!meta.genre.empty()) comments.push_back("GENRE=" + meta.genre);

    // Embed FLAC METADATA_BLOCK_PICTURE (RFC 7845 / Xiph VorbisComment cover art standard)
    if (!meta.coverArtBytes.empty() && meta.coverArtBytes.size() <= 8u * 1024u * 1024u) {
        std::string mime = "image/jpeg";
        if (meta.coverArtBytes.size() >= 8 &&
            meta.coverArtBytes[0] == 0x89 && meta.coverArtBytes[1] == 0x50 &&
            meta.coverArtBytes[2] == 0x4E && meta.coverArtBytes[3] == 0x47) {
            mime = "image/png";
        }
        std::vector<uint8_t> picBlock;
        picBlock.reserve(32 + mime.size() + meta.coverArtBytes.size());
        pushBE32(picBlock, 3U); // Picture type 3: Cover (front)
        pushBE32(picBlock, static_cast<uint32_t>(mime.size()));
        pushStr(picBlock, mime);
        pushBE32(picBlock, 0U); // Description length
        pushBE32(picBlock, 0U); // Width
        pushBE32(picBlock, 0U); // Height
        pushBE32(picBlock, 0U); // Color depth
        pushBE32(picBlock, 0U); // Indexed colors
        pushBE32(picBlock, static_cast<uint32_t>(meta.coverArtBytes.size()));
        picBlock.insert(picBlock.end(), meta.coverArtBytes.begin(), meta.coverArtBytes.end());

        comments.push_back("METADATA_BLOCK_PICTURE=" + base64Encode(picBlock.data(), picBlock.size()));
    }

    std::vector<uint8_t> tags;
    pushStr(tags, "OpusTags");
    pushLE32(tags, static_cast<uint32_t>(vendor.size()));
    pushStr(tags, vendor);
    pushLE32(tags, static_cast<uint32_t>(comments.size()));
    for (const std::string& c : comments) {
        pushLE32(tags, static_cast<uint32_t>(c.size()));
        pushStr(tags, c);
    }
    return tags;
}

int sanitizeFrameDurationTenthsMs(int tenthsMs, int application) {
    int chosen = 200;
    switch (tenthsMs) {
        case 25:
        case 50:
        case 100:
        case 200:
        case 400:
        case 600:
            chosen = tenthsMs;
            break;
        default:
            chosen = 200;
            break;
    }
    // OPUS_APPLICATION_RESTRICTED_LOWDELAY only supports <= 20 ms frames
    if (application == 2 && chosen > 200) {
        chosen = 200;
    }
    return chosen;
}

} // namespace

void requestOpusCancel() {
    gOpusCancelRequested.store(true);
}

void clearOpusCancel() {
    gOpusCancelRequested.store(false);
}

std::string getSonusOpusVersion() {
    const char* ver = opus_get_version_string();
    return ver ? std::string(ver) : std::string("libopus 1.6.1");
}

OpusBridgeResult runOpusEncode(
    int bitrateKbps,
    const std::string& inputWavPath,
    const std::string& outputOpusPath,
    const OpusEncodeOptions& options,
    const OpusVorbisTags& tags,
    const std::function<void(int)>& onProgress
) {
    clearOpusCancel();

    OpusBridgeResult result;
    result.exitCode = -1;

    if (bitrateKbps < 6 || bitrateKbps > 510) {
        result.log = "Opus bitrate must be between 6 and 510 kbps.";
        return result;
    }
    if (inputWavPath.empty() || outputOpusPath.empty()) {
        result.log = "Input WAV path and output Opus path must not be empty.";
        return result;
    }

    std::ifstream fileIn;
    std::istream* inStream = nullptr;
    if (inputWavPath == "-") {
        inStream = &std::cin;
    } else {
        fileIn.open(inputWavPath.c_str(), std::ios::binary);
        if (!fileIn.is_open()) {
            result.log = "Could not open input WAV file: " + inputWavPath;
            return result;
        }
        inStream = &fileIn;
    }

    WavHeaderInfo wav;
    std::string headerErr;
    if (!parseWavHeader(*inStream, wav, headerErr)) {
        result.log = headerErr;
        return result;
    }

    std::ofstream outFile(outputOpusPath.c_str(), std::ios::binary | std::ios::trunc);
    if (!outFile.is_open()) {
        result.log = "Could not open output Opus file for writing: " + outputOpusPath;
        return result;
    }

    const int channels = static_cast<int>(wav.channels);
    const opus_int32 sampleRate = static_cast<opus_int32>(wav.sampleRate);
    const int frameDurationTenths = sanitizeFrameDurationTenthsMs(options.frameDurationTenthsMs, options.application);
    const int frameSize = static_cast<int>((static_cast<int64_t>(sampleRate) * frameDurationTenths) / 10000);
    const uint64_t granuleScale = 48000ULL / static_cast<uint64_t>(sampleRate);

    int opusApp = OPUS_APPLICATION_AUDIO;
    if (options.application == 1) {
        opusApp = OPUS_APPLICATION_VOIP;
    } else if (options.application == 2) {
        opusApp = OPUS_APPLICATION_RESTRICTED_LOWDELAY;
    }

    int streams = 1;
    int coupledStreams = (channels == 2) ? 1 : 0;
    unsigned char mapping[6] = { 0, 1, 2, 3, 4, 5 };
    if (channels == 6) {
        streams = 4;
        coupledStreams = 2;
        const unsigned char map51[6] = { 0, 4, 1, 2, 3, 5 };
        std::memcpy(mapping, map51, 6);
    }

    int opusErr = OPUS_OK;
    OpusMSEncoder* encoder = opus_multistream_encoder_create(
        sampleRate,
        channels,
        streams,
        coupledStreams,
        mapping,
        opusApp,
        &opusErr
    );
    if (!encoder || opusErr != OPUS_OK) {
        result.log = std::string("Failed to initialize libopus encoder: ") + opus_strerror(opusErr);
        return result;
    }

    const opus_int32 targetBps = static_cast<opus_int32>(bitrateKbps) * 1000;
    opus_multistream_encoder_ctl(encoder, OPUS_SET_BITRATE(targetBps));

    const char* rateModeLabel = "VBR";
    if (options.rateMode == 1) {
        opus_multistream_encoder_ctl(encoder, OPUS_SET_VBR(1));
        opus_multistream_encoder_ctl(encoder, OPUS_SET_VBR_CONSTRAINT(1));
        rateModeLabel = "CVBR";
    } else if (options.rateMode == 2) {
        opus_multistream_encoder_ctl(encoder, OPUS_SET_VBR(0));
        opus_multistream_encoder_ctl(encoder, OPUS_SET_VBR_CONSTRAINT(0));
        rateModeLabel = "CBR";
    } else {
        opus_multistream_encoder_ctl(encoder, OPUS_SET_VBR(1));
        opus_multistream_encoder_ctl(encoder, OPUS_SET_VBR_CONSTRAINT(0));
    }

    const int clampedComplexity = std::max(0, std::min(10, options.complexity));
    opus_multistream_encoder_ctl(encoder, OPUS_SET_COMPLEXITY(clampedComplexity));

    opus_int32 signalCtl = OPUS_AUTO;
    if (options.signalHint == 1) {
        signalCtl = OPUS_SIGNAL_MUSIC;
    } else if (options.signalHint == 2) {
        signalCtl = OPUS_SIGNAL_VOICE;
    }
    opus_multistream_encoder_ctl(encoder, OPUS_SET_SIGNAL(signalCtl));

    switch (options.maxBandwidth) {
        case 1:
            opus_multistream_encoder_ctl(encoder, OPUS_SET_MAX_BANDWIDTH(OPUS_BANDWIDTH_FULLBAND));
            break;
        case 2:
            opus_multistream_encoder_ctl(encoder, OPUS_SET_MAX_BANDWIDTH(OPUS_BANDWIDTH_SUPERWIDEBAND));
            break;
        case 3:
            opus_multistream_encoder_ctl(encoder, OPUS_SET_MAX_BANDWIDTH(OPUS_BANDWIDTH_WIDEBAND));
            break;
        case 4:
            opus_multistream_encoder_ctl(encoder, OPUS_SET_MAX_BANDWIDTH(OPUS_BANDWIDTH_MEDIUMBAND));
            break;
        case 5:
            opus_multistream_encoder_ctl(encoder, OPUS_SET_MAX_BANDWIDTH(OPUS_BANDWIDTH_NARROWBAND));
            break;
        default:
            break; // Auto
    }

    opus_multistream_encoder_ctl(encoder, OPUS_SET_DTX(options.dtxEnabled ? 1 : 0));

    opus_int32 lookaheadSamples = 0;
    opus_multistream_encoder_ctl(encoder, OPUS_GET_LOOKAHEAD(&lookaheadSamples));
    const uint16_t preSkip48k = static_cast<uint16_t>(
        static_cast<uint64_t>(std::max<opus_int32>(0, lookaheadSamples)) * granuleScale
    );

    const std::string vendorStr = getSonusOpusVersion();
    const uint32_t serial = 0x534F4E55U ^ static_cast<uint32_t>(bitrateKbps * 2654435761U);
    OggWriter ogg(outFile, serial);

    // Page 0: BOS OpusHead
    {
        std::vector<std::vector<uint8_t>> p0(1, buildOpusHead(static_cast<uint8_t>(channels), preSkip48k, wav.sampleRate));
        if (!ogg.writePage(p0, 0x02, 0)) {
            opus_multistream_encoder_destroy(encoder);
            result.log = "Failed to write Ogg OpusHead page.";
            return result;
        }
    }

    // Page 1(+): OpusTags (supports multi-page continuation for embedded cover art)
    {
        const std::vector<uint8_t> tagsPacket = buildOpusTags(vendorStr, tags);
        if (!ogg.writeLargePacket(tagsPacket, 0x00, 0)) {
            opus_multistream_encoder_destroy(encoder);
            result.log = "Failed to write Ogg OpusTags page.";
            return result;
        }
    }

    const size_t bytesPerFrameSample = static_cast<size_t>(channels) * 2U;
    const size_t pcmFrameBytes = static_cast<size_t>(frameSize) * bytesPerFrameSample;
    std::vector<uint8_t> rawBuf(pcmFrameBytes);
    std::vector<opus_int16> pcmFrame(static_cast<size_t>(frameSize) * static_cast<size_t>(channels));
    std::vector<uint8_t> packetBuf(4096 * static_cast<size_t>(streams));

    const size_t maxPacketsPerPage = std::max<size_t>(16, std::min<size_t>(100, static_cast<size_t>(10000 / frameDurationTenths)));
    std::vector<std::vector<uint8_t>> pendingPackets;
    pendingPackets.reserve(maxPacketsPerPage);
    size_t pendingSegments = 0;

    uint64_t totalInputSamples = 0;
    uint64_t encodedGranule48k = 0;
    uint64_t totalAudioPacketBytes = 0;
    double sumSquares = 0.0;
    double peakAbs = 0.0;
    uint64_t totalScalarSamples = 0;

    const bool hasKnownDataLimit = (wav.dataSize != 0xFFFFFFFFU && wav.dataSize > 0);
    const uint64_t totalDataBytes = hasKnownDataLimit ? static_cast<uint64_t>(wav.dataSize) : 0ULL;
    uint64_t remainingDataBytes = hasKnownDataLimit ? totalDataBytes : UINT64_MAX;
    uint64_t processedDataBytes = 0ULL;
    int lastReportedPct = 0;
    if (onProgress) {
        onProgress(0);
    }

    auto flushPending = [&](bool isEos, uint64_t finalGranule) -> bool {
        if (pendingPackets.empty()) return true;
        const uint8_t flags = isEos ? 0x04 : 0x00;
        const bool ok = ogg.writePage(pendingPackets, flags, isEos ? finalGranule : encodedGranule48k);
        pendingPackets.clear();
        pendingSegments = 0;
        return ok;
    };

    auto encodeFrameAndQueue = [&](bool isFinalFrame, uint64_t finalGranule) -> bool {
        const opus_int32 encodedBytes = opus_multistream_encode(
            encoder,
            &pcmFrame[0],
            frameSize,
            &packetBuf[0],
            static_cast<opus_int32>(packetBuf.size())
        );
        if (encodedBytes < 0) {
            result.log = std::string("libopus encode error: ") + opus_strerror(encodedBytes);
            return false;
        }

        const size_t pktLen = static_cast<size_t>(encodedBytes);
        const size_t pktSegments = (pktLen / 255U) + 1U;

        if (!pendingPackets.empty() &&
            (pendingPackets.size() >= maxPacketsPerPage || pendingSegments + pktSegments > 255)) {
            if (!flushPending(false, 0)) {
                result.log = "Failed to write Ogg Opus audio page.";
                return false;
            }
        }

        pendingPackets.push_back(std::vector<uint8_t>(packetBuf.begin(), packetBuf.begin() + pktLen));
        pendingSegments += pktSegments;
        encodedGranule48k += static_cast<uint64_t>(frameSize) * granuleScale;
        totalAudioPacketBytes += pktLen;

        if (isFinalFrame) {
            if (!flushPending(true, finalGranule)) {
                result.log = "Failed to write final Ogg Opus EOS page.";
                return false;
            }
        }
        return true;
    };

    bool reachedEof = false;
    while (!reachedEof && remainingDataBytes > 0) {
        if (gOpusCancelRequested.load()) {
            opus_multistream_encoder_destroy(encoder);
            result.exitCode = -99;
            result.log = "Opus encoding cancelled.";
            return result;
        }

        const size_t wantBytes = static_cast<size_t>(
            std::min<uint64_t>(pcmFrameBytes, remainingDataBytes)
        );
        inStream->read(reinterpret_cast<char*>(&rawBuf[0]), static_cast<std::streamsize>(wantBytes));
        const size_t gotBytes = static_cast<size_t>(inStream->gcount());

        if (gotBytes == 0) {
            reachedEof = true;
            break;
        }

        if (hasKnownDataLimit) {
            remainingDataBytes -= gotBytes;
        }

        const size_t framesRead = gotBytes / bytesPerFrameSample;
        if (framesRead == 0) {
            reachedEof = true;
            break;
        }

        std::fill(pcmFrame.begin(), pcmFrame.end(), 0);
        for (size_t f = 0; f < framesRead; ++f) {
            const size_t byteOff = f * bytesPerFrameSample;
            const size_t dstOff = f * static_cast<size_t>(channels);

            if (channels == 6) {
                opus_int16 smpte[6];
                for (int c = 0; c < 6; ++c) {
                    const uint16_t u = readLE16(&rawBuf[byteOff + static_cast<size_t>(c) * 2U]);
                    smpte[c] = static_cast<opus_int16>(u);
                    const double norm = static_cast<double>(smpte[c]) / 32768.0;
                    sumSquares += norm * norm;
                    peakAbs = std::max(peakAbs, std::fabs(norm));
                    totalScalarSamples++;
                }
                pcmFrame[dstOff + 0] = smpte[0]; // FL
                pcmFrame[dstOff + 1] = smpte[2]; // FC
                pcmFrame[dstOff + 2] = smpte[1]; // FR
                pcmFrame[dstOff + 3] = smpte[4]; // BL
                pcmFrame[dstOff + 4] = smpte[5]; // BR
                pcmFrame[dstOff + 5] = smpte[3]; // LFE
            } else {
                for (int c = 0; c < channels; ++c) {
                    const uint16_t u = readLE16(&rawBuf[byteOff + static_cast<size_t>(c) * 2U]);
                    const opus_int16 s = static_cast<opus_int16>(u);
                    pcmFrame[dstOff + static_cast<size_t>(c)] = s;
                    const double norm = static_cast<double>(s) / 32768.0;
                    sumSquares += norm * norm;
                    peakAbs = std::max(peakAbs, std::fabs(norm));
                    totalScalarSamples++;
                }
            }
        }

        totalInputSamples += static_cast<uint64_t>(framesRead);
        if (gotBytes < wantBytes) {
            reachedEof = true;
        }

        if (!encodeFrameAndQueue(false, 0)) {
            opus_multistream_encoder_destroy(encoder);
            return result;
        }

        processedDataBytes += static_cast<uint64_t>(gotBytes);
        if (onProgress && hasKnownDataLimit && totalDataBytes > 0ULL) {
            int pct = static_cast<int>((processedDataBytes * 100ULL) / totalDataBytes);
            if (pct > 99) pct = 99;
            if (pct > lastReportedPct) {
                lastReportedPct = pct;
                onProgress(pct);
            }
        }
    }

    if (totalInputSamples == 0) {
        opus_multistream_encoder_destroy(encoder);
        result.log = "Input WAV contained zero audio frames.";
        return result;
    }

    const uint64_t finalGranule48k = static_cast<uint64_t>(preSkip48k) + totalInputSamples * granuleScale;
    std::fill(pcmFrame.begin(), pcmFrame.end(), 0);
    while (encodedGranule48k + static_cast<uint64_t>(frameSize) * granuleScale < finalGranule48k) {
        if (!encodeFrameAndQueue(false, 0)) {
            opus_multistream_encoder_destroy(encoder);
            return result;
        }
    }
    if (!encodeFrameAndQueue(true, finalGranule48k)) {
        opus_multistream_encoder_destroy(encoder);
        return result;
    }

    outFile.flush();
    opus_multistream_encoder_destroy(encoder);
    if (onProgress) {
        onProgress(100);
    }

    const double durationSec = static_cast<double>(totalInputSamples) / static_cast<double>(wav.sampleRate);
    const double actualAvgKbps = durationSec > 0.0
        ? (static_cast<double>(ogg.bytesWritten()) * 8.0) / (durationSec * 1000.0)
        : static_cast<double>(bitrateKbps);
    const double rms = totalScalarSamples > 0 ? std::sqrt(sumSquares / static_cast<double>(totalScalarSamples)) : 0.0;
    const double rmsDbfs = rms > 1e-9 ? 20.0 * std::log10(rms) : -96.0;
    const double peakDbfs = peakAbs > 1e-9 ? 20.0 * std::log10(peakAbs) : -96.0;

    std::ostringstream logStream;
    logStream << std::fixed << std::setprecision(2);
    logStream << "Encoder: " << vendorStr << " (RFC 6716 / RFC 7845 Ogg Opus)\n";
    logStream << "Encoding " << (wav.sampleRate / 1000) << "-kHz " << channels
              << "-channel 16-bit WAVE to Opus " << rateModeLabel << " at " << bitrateKbps
              << " kbit/s (complexity " << clampedComplexity << ", "
              << (static_cast<double>(frameDurationTenths) / 10.0) << " ms"
              << (options.dtxEnabled ? ", DTX" : "") << ")\n";
    logStream << "Done, actual average " << actualAvgKbps << " kbit/s (pre-skip "
              << preSkip48k << " samples)\n";
    logStream << "Input statistics:  File loudness " << rmsDbfs
              << " LUFS, sample peak level " << peakDbfs << " dBFS\n";

    result.exitCode = 0;
    result.log = logStream.str();
    return result;
}
