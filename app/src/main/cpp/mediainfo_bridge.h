#pragma once

#include <cstddef>
#include <cstdint>
#include <string>

std::string getSonusMediaInfoVersion();
std::string inspectMediaInfoFilePath(const std::string& filePath, const std::string& displayName);
std::string inspectMediaInfoFd(int fd, const std::string& displayName);
std::string inspectMediaInfoBytes(const uint8_t* data, size_t size, const std::string& displayName);
