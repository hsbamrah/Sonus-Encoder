#include "mediainfo_bridge.h"

#include <algorithm>
#include <cerrno>
#include <cstring>
#include <fcntl.h>
#include <mutex>
#include <sys/stat.h>
#include <unistd.h>
#include <vector>

#include "MediaInfo/MediaInfo.h"
#include "ZenLib/Ztring.h"

namespace {

std::mutex gMediaInfoMutex;

ZenLib::Ztring toZtring(const std::string& s) {
    return ZenLib::Ztring().From_UTF8(s);
}

std::string formatReportFromInstance(MediaInfoLib::MediaInfo& mi, const std::string& displayName) {
    if (!displayName.empty()) {
        mi.Option(toZtring("File_FileName"), toZtring(displayName));
    }
    mi.Option(toZtring("Complete"), toZtring("0"));
    // Empty Inform string selects MediaInfo's standard human-readable Text output
    mi.Option(toZtring("Inform"), ZenLib::Ztring());
    std::string out = ZenLib::Ztring(mi.Inform()).To_UTF8();
    mi.Close();
    return out;
}

std::string inspectFromPosixFdLocked(int fd, const std::string& displayName) {
    if (fd < 0) {
        return std::string();
    }

    struct stat st {};
    bool hasSize = (fstat(fd, &st) == 0 && st.st_size > 0);
    off_t seekEnd = lseek(fd, 0, SEEK_END);
    bool isSeekable = (seekEnd >= 0);
    if (isSeekable) {
        lseek(fd, 0, SEEK_SET);
    }

    ZenLib::int64u totalSize = static_cast<ZenLib::int64u>(-1);
    if (isSeekable && seekEnd > 0) {
        totalSize = static_cast<ZenLib::int64u>(seekEnd);
    } else if (hasSize) {
        totalSize = static_cast<ZenLib::int64u>(st.st_size);
    }

    MediaInfoLib::MediaInfo mi;
    if (!displayName.empty()) {
        mi.Option(toZtring("File_FileName"), toZtring(displayName));
    }
    mi.Open_Buffer_Init(totalSize, 0);

    std::vector<uint8_t> buffer(65536);
    size_t iterations = 0;
    const size_t maxIterations = 65536; // safety cap (~4 GB sequential read)

    while (iterations++ < maxIterations) {
        ssize_t bytesRead = ::read(fd, buffer.data(), buffer.size());
        if (bytesRead < 0) {
            if (errno == EINTR) {
                continue;
            }
            break;
        }
        if (bytesRead == 0) {
            break;
        }

        size_t status = mi.Open_Buffer_Continue(buffer.data(), static_cast<size_t>(bytesRead));
        // Bit 3 (0x08) indicates MediaInfoLib has finalized parsing
        if ((status & 0x08) != 0) {
            break;
        }

        ZenLib::int64u goTo = mi.Open_Buffer_Continue_GoTo_Get();
        if (goTo != static_cast<ZenLib::int64u>(-1)) {
            if (!isSeekable) {
                break;
            }
            off_t newPos = lseek(fd, static_cast<off_t>(goTo), SEEK_SET);
            if (newPos < 0) {
                break;
            }
            mi.Open_Buffer_Init(totalSize, static_cast<ZenLib::int64u>(newPos));
        }
    }

    mi.Open_Buffer_Finalize();
    return formatReportFromInstance(mi, displayName);
}

} // namespace

std::string getSonusMediaInfoVersion() {
    std::lock_guard<std::mutex> lock(gMediaInfoMutex);
    MediaInfoLib::MediaInfo mi;
    std::string ver = ZenLib::Ztring(mi.Option(toZtring("Info_Version"))).To_UTF8();
    if (ver.empty()) {
        return "MediaInfoLib - v26.10";
    }
    return ver;
}

std::string inspectMediaInfoFilePath(const std::string& filePath, const std::string& displayName) {
    std::lock_guard<std::mutex> lock(gMediaInfoMutex);
    int fd = ::open(filePath.c_str(), O_RDONLY);
    if (fd < 0) {
        return std::string();
    }
    std::string effectiveName = displayName.empty() ? filePath : displayName;
    std::string report = inspectFromPosixFdLocked(fd, effectiveName);
    ::close(fd);
    return report;
}

std::string inspectMediaInfoFd(int fd, const std::string& displayName) {
    std::lock_guard<std::mutex> lock(gMediaInfoMutex);
    if (fd < 0) {
        return std::string();
    }
    // Duplicate FD so caller's ParcelFileDescriptor offset/lifecycle remains untouched
    int dupFd = ::dup(fd);
    if (dupFd < 0) {
        return inspectFromPosixFdLocked(fd, displayName);
    }
    std::string report = inspectFromPosixFdLocked(dupFd, displayName);
    ::close(dupFd);
    return report;
}

std::string inspectMediaInfoBytes(const uint8_t* data, size_t size, const std::string& displayName) {
    std::lock_guard<std::mutex> lock(gMediaInfoMutex);
    if (data == nullptr || size == 0) {
        return std::string();
    }

    MediaInfoLib::MediaInfo mi;
    if (!displayName.empty()) {
        mi.Option(toZtring("File_FileName"), toZtring(displayName));
    }
    mi.Open_Buffer_Init(static_cast<ZenLib::int64u>(size), 0);

    size_t offset = 0;
    const size_t chunkSize = 65536;
    while (offset < size) {
        size_t toFeed = std::min(chunkSize, size - offset);
        size_t status = mi.Open_Buffer_Continue(data + offset, toFeed);
        offset += toFeed;
        if ((status & 0x08) != 0) {
            break;
        }
        ZenLib::int64u goTo = mi.Open_Buffer_Continue_GoTo_Get();
        if (goTo != static_cast<ZenLib::int64u>(-1)) {
            if (goTo >= size) {
                break;
            }
            offset = static_cast<size_t>(goTo);
            mi.Open_Buffer_Init(static_cast<ZenLib::int64u>(size), goTo);
        }
    }

    mi.Open_Buffer_Finalize();
    return formatReportFromInstance(mi, displayName);
}
