#include "exhale_bridge.h"

#include <cstdio>
#include <cstring>
#include <mutex>
#include <string>
#include <thread>
#include <unistd.h>
#include <vector>

extern int exhale_cli_main(int argc, char* argv[]);

namespace {

std::mutex gExhaleMutex;
const std::function<void(int)>* gActiveExhaleProgress = nullptr;

bool isValidPresetCode(const std::string& preset) {
    if (preset.size() == 1) {
        const char c = preset[0];
        return (c >= 'a' && c <= 'g') || (c >= '0' && c <= '9');
    }
    return preset == "10" || preset == "11" || preset == "12";
}

} // namespace

void sonus_exhale_report_progress(int percent) {
    if (gActiveExhaleProgress != nullptr && *gActiveExhaleProgress) {
        int clamped = percent;
        if (clamped < 0) clamped = 0;
        if (clamped > 100) clamped = 100;
        (*gActiveExhaleProgress)(clamped);
    }
}

ExhaleBridgeResult runExhaleEncode(
    const std::string& presetCode,
    bool noiseFilling,
    int indepFramePeriod,
    const std::string& inputWavPath,
    const std::string& outputMp4Path,
    const std::function<void(int)>& onProgress
) {
    ExhaleBridgeResult result;
    result.exitCode = -1;

    if (!isValidPresetCode(presetCode)) {
        result.log = "Invalid exhale preset code. Expected a-g (xHE-AAC eSBR) or 0-9 (MPEG-D USAC).";
        return result;
    }
    if (inputWavPath.empty() || outputMp4Path.empty()) {
        result.log = "Input WAV path and output M4A/MP4 path must not be empty.";
        return result;
    }

    std::lock_guard<std::mutex> lock(gExhaleMutex);

    int pipeFds[2] = {-1, -1};
    if (pipe(pipeFds) != 0) {
        result.log = "Failed to allocate POSIX pipe for encoder output capture.";
        return result;
    }

    const int readFd = pipeFds[0];
    const int writeFd = pipeFds[1];

    std::fflush(stdout);
    std::fflush(stderr);

    const int savedStdout = dup(STDOUT_FILENO);
    const int savedStderr = dup(STDERR_FILENO);

    if (savedStdout < 0 || savedStderr < 0) {
        if (savedStdout >= 0) close(savedStdout);
        if (savedStderr >= 0) close(savedStderr);
        close(readFd);
        close(writeFd);
        result.log = "Failed to duplicate standard output file descriptors.";
        return result;
    }

    dup2(writeFd, STDOUT_FILENO);
    dup2(writeFd, STDERR_FILENO);
    close(writeFd);

    std::string capturedLog;
    std::thread readerThread([readFd, &capturedLog]() {
        char buf[1024];
        ssize_t bytesRead = 0;
        while ((bytesRead = read(readFd, buf, sizeof(buf))) > 0) {
            capturedLog.append(buf, static_cast<size_t>(bytesRead));
        }
    });

    const int clampedPeriod = (indepFramePeriod >= 1 && indepFramePeriod <= 99) ? indepFramePeriod : 0;
    const bool useExpertArgs = (!noiseFilling) || (clampedPeriod > 0) || (presetCode.size() > 1);

    std::vector<std::string> argStrings;
    argStrings.push_back("exhale");
    argStrings.push_back(presetCode);
    if (useExpertArgs) {
        argStrings.push_back(noiseFilling ? "y" : "n");
        argStrings.push_back(std::to_string(clampedPeriod));
    }
    argStrings.push_back(inputWavPath);
    argStrings.push_back(outputMp4Path);

    std::vector<std::vector<char>> argBuffers;
    argBuffers.reserve(argStrings.size());
    std::vector<char*> argv;
    argv.reserve(argStrings.size());
    for (const std::string& s : argStrings) {
        std::vector<char> buf(s.begin(), s.end());
        buf.push_back('\0');
        argBuffers.push_back(std::move(buf));
        argv.push_back(argBuffers.back().data());
    }

    gActiveExhaleProgress = onProgress ? &onProgress : nullptr;
    if (onProgress) {
        onProgress(0);
    }

    int exitCode = -1;
    try {
        exitCode = exhale_cli_main(static_cast<int>(argv.size()), argv.data());
    } catch (const std::exception& ex) {
        std::fprintf(stderr, "\nNative exception during exhale encode: %s\n", ex.what());
        exitCode = -2;
    } catch (...) {
        std::fprintf(stderr, "\nUnknown native exception during exhale encode.\n");
        exitCode = -3;
    }

    gActiveExhaleProgress = nullptr;

    std::fflush(stdout);
    std::fflush(stderr);

    dup2(savedStdout, STDOUT_FILENO);
    dup2(savedStderr, STDERR_FILENO);
    close(savedStdout);
    close(savedStderr);

    readerThread.join();
    close(readFd);

    result.exitCode = exitCode;
    result.log = capturedLog;
    return result;
}
