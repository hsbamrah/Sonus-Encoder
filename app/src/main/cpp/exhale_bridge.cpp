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
    if (preset.size() != 1) {
        return false;
    }
    const char c = preset[0];
    return (c >= 'a' && c <= 'g') || (c >= '0' && c <= '9');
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

    std::vector<char> arg0(7, '\0');
    std::memcpy(&arg0[0], "exhale", 6);
    std::vector<char> arg1(presetCode.begin(), presetCode.end());
    arg1.push_back('\0');
    std::vector<char> arg2(inputWavPath.begin(), inputWavPath.end());
    arg2.push_back('\0');
    std::vector<char> arg3(outputMp4Path.begin(), outputMp4Path.end());
    arg3.push_back('\0');

    char* argv[4] = { &arg0[0], &arg1[0], &arg2[0], &arg3[0] };

    gActiveExhaleProgress = onProgress ? &onProgress : nullptr;
    if (onProgress) {
        onProgress(0);
    }

    int exitCode = -1;
    try {
        exitCode = exhale_cli_main(4, argv);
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
