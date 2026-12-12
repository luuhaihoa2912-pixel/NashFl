#include <jni.h>
#include <sys/system_properties.h>
#include <dirent.h>
#include <algorithm>
#include <cctype>
#include <cmath>
#include <cstdio>
#include <cstring>
#include <fstream>
#include <sstream>
#include <string>
#include <vector>

namespace {

std::string getSystemProp(const char* key) {
    char value[PROP_VALUE_MAX] = {0};
    int len = __system_property_get(key, value);
    if (len > 0) {
        return std::string(value, static_cast<size_t>(len));
    }
    return "";
}

std::string escapeJson(const std::string& input) {
    std::string out;
    out.reserve(input.size() + 8);
    for (char c : input) {
        switch (c) {
            case '\"': out += "\\\""; break;
            case '\\': out += "\\\\"; break;
            case '\n': out += "\\n"; break;
            case '\r': out += "\\r"; break;
            case '\t': out += "\\t"; break;
            default:
                if (static_cast<unsigned char>(c) >= 0x20) {
                    out += c;
                }
        }
    }
    return out;
}

struct MemSnapshot {
    long totalMb = 0;
    long availMb = 0;
    long swapTotalMb = 0;
    long swapFreeMb = 0;
};

MemSnapshot readMemInfo() {
    MemSnapshot mem;
    std::ifstream file("/proc/meminfo");
    if (!file.is_open()) return mem;
    std::string line;
    long memFreeKb = 0;
    long buffersKb = 0;
    long cachedKb = 0;
    long availKb = -1;
    long totalKb = 0;
    long swapTotalKb = 0;
    long swapFreeKb = 0;

    while (std::getline(file, line)) {
        std::istringstream iss(line);
        std::string key;
        long val = 0;
        if (iss >> key >> val) {
            if (key == "MemTotal:") totalKb = val;
            else if (key == "MemAvailable:") availKb = val;
            else if (key == "MemFree:") memFreeKb = val;
            else if (key == "Buffers:") buffersKb = val;
            else if (key == "Cached:") cachedKb = val;
            else if (key == "SwapTotal:") swapTotalKb = val;
            else if (key == "SwapFree:") swapFreeKb = val;
        }
    }
    if (availKb < 0) {
        availKb = memFreeKb + buffersKb + cachedKb;
    }
    mem.totalMb = totalKb / 1024L;
    mem.availMb = availKb / 1024L;
    mem.swapTotalMb = swapTotalKb / 1024L;
    mem.swapFreeMb = swapFreeKb / 1024L;
    return mem;
}

double readLoadAvg1m() {
    std::ifstream file("/proc/loadavg");
    if (!file.is_open()) return 0.0;
    double load1 = 0.0;
    file >> load1;
    if (std::isnan(load1) || load1 < 0.0) return 0.0;
    return load1;
}

int readCpuCoreCount() {
    DIR* dir = opendir("/sys/devices/system/cpu");
    if (!dir) return 8;
    int count = 0;
    struct dirent* entry;
    while ((entry = readdir(dir)) != nullptr) {
        const char* name = entry->d_name;
        if (std::strncmp(name, "cpu", 3) == 0 && std::isdigit(static_cast<unsigned char>(name[3]))) {
            count++;
        }
    }
    closedir(dir);
    return count > 0 ? count : 8;
}

long readMaxCurrentFreqKhz(int coreCount) {
    long maxCur = 0;
    int limit = std::min(coreCount, 16);
    for (int i = 0; i < limit; ++i) {
        std::string path = "/sys/devices/system/cpu/cpu" + std::to_string(i) + "/cpufreq/scaling_cur_freq";
        std::ifstream f(path);
        long freq = 0;
        if (f.is_open() && (f >> freq)) {
            if (freq > maxCur) maxCur = freq;
        }
    }
    return maxCur;
}

double readThermalZoneTempC() {
    DIR* dir = opendir("/sys/class/thermal");
    if (!dir) return -1.0;

    double bestSocTemp = -1.0;
    double fallbackTemp = -1.0;
    struct dirent* entry;
    while ((entry = readdir(dir)) != nullptr) {
        if (std::strncmp(entry->d_name, "thermal_zone", 12) != 0) continue;
        std::string base = std::string("/sys/class/thermal/") + entry->d_name;
        std::ifstream typeFile(base + "/type");
        std::ifstream tempFile(base + "/temp");
        std::string typeStr;
        double rawTemp = 0.0;
        if (!tempFile.is_open() || !(tempFile >> rawTemp)) continue;
        if (typeFile.is_open()) {
            std::getline(typeFile, typeStr);
        }
        double tempC = rawTemp;
        if (std::abs(tempC) > 1000.0) {
            tempC /= 1000.0;
        } else if (std::abs(tempC) > 150.0) {
            tempC /= 10.0;
        }
        if (tempC < 10.0 || tempC > 98.0) continue;

        std::string lower;
        lower.reserve(typeStr.size());
        for (char c : typeStr) lower.push_back(static_cast<char>(std::tolower(static_cast<unsigned char>(c))));

        if (lower.find("cpu") != std::string::npos ||
            lower.find("soc") != std::string::npos ||
            lower.find("mtkts") != std::string::npos ||
            lower.find("tsens") != std::string::npos ||
            lower.find("gpu") != std::string::npos) {
            if (tempC > bestSocTemp) bestSocTemp = tempC;
        } else if (fallbackTemp < 0.0) {
            fallbackTemp = tempC;
        }
    }
    closedir(dir);
    return bestSocTemp > 0.0 ? bestSocTemp : fallbackTemp;
}

int readCpuLoadPercent(long& prevTotalOut, long& prevIdleOut, int coreCount) {
    std::ifstream file("/proc/stat");
    if (!file.is_open()) {
        double load = readLoadAvg1m();
        return static_cast<int>(std::clamp((load / std::max(1, coreCount)) * 100.0, 5.0, 100.0));
    }
    std::string cpuLabel;
    long user = 0, nice = 0, sys = 0, idle = 0, iowait = 0, irq = 0, softirq = 0, steal = 0;
    if (!(file >> cpuLabel >> user >> nice >> sys >> idle >> iowait >> irq >> softirq >> steal)) {
        return 0;
    }
    long totalIdle = idle + iowait;
    long totalNonIdle = user + nice + sys + irq + softirq + steal;
    long total = totalIdle + totalNonIdle;

    int percent = 0;
    if (prevTotalOut > 0 && total > prevTotalOut) {
        long totalDelta = total - prevTotalOut;
        long idleDelta = totalIdle - prevIdleOut;
        if (totalDelta > 0) {
            double usage = (static_cast<double>(totalDelta - idleDelta) / static_cast<double>(totalDelta)) * 100.0;
            percent = static_cast<int>(std::clamp(std::lround(usage), 0L, 100L));
        }
    } else {
        double load = readLoadAvg1m();
        percent = static_cast<int>(std::clamp(std::lround((load / std::max(1, coreCount)) * 100.0), 4L, 100L));
    }
    prevTotalOut = total;
    prevIdleOut = totalIdle;
    return percent;
}

long gPrevTotal = 0;
long gPrevIdle = 0;

} // namespace

extern "C" JNIEXPORT jstring JNICALL
Java_com_example_nativebridge_NativeTelemetryBridge_nativeReadTelemetryJson(
    JNIEnv* env,
    jobject /* thiz */
) {
    MemSnapshot mem = readMemInfo();
    int cores = readCpuCoreCount();
    int cpuLoad = readCpuLoadPercent(gPrevTotal, gPrevIdle, cores);
    double load1m = readLoadAvg1m();
    long curFreqKhz = readMaxCurrentFreqKhz(cores);
    double socTemp = readThermalZoneTempC();

    std::string model = getSystemProp("ro.product.model");
    std::string board = getSystemProp("ro.board.platform");
    std::string hardware = getSystemProp("ro.hardware");
    std::string brand = getSystemProp("ro.product.brand");
    std::string abi = getSystemProp("ro.product.cpu.abi");

    std::ostringstream json;
    json << "{"
         << "\"engine\":\"cpp_ndk_jni\","
         << "\"cpuLoadPercent\":" << cpuLoad << ","
         << "\"cpuCores\":" << cores << ","
         << "\"peakCurFreqMhz\":" << (curFreqKhz / 1000L) << ","
         << "\"loadAvg1m\":" << load1m << ","
         << "\"totalRamMb\":" << mem.totalMb << ","
         << "\"availableRamMb\":" << mem.availMb << ","
         << "\"swapTotalMb\":" << mem.swapTotalMb << ","
         << "\"swapUsedMb\":" << std::max(0L, mem.swapTotalMb - mem.swapFreeMb) << ","
         << "\"socTempCelsius\":" << socTemp << ","
         << "\"model\":\"" << escapeJson(model) << "\","
         << "\"brand\":\"" << escapeJson(brand) << "\","
         << "\"board\":\"" << escapeJson(board) << "\","
         << "\"hardware\":\"" << escapeJson(hardware) << "\","
         << "\"abi\":\"" << escapeJson(abi) << "\""
         << "}";

    return env->NewStringUTF(json.str().c_str());
}

extern "C" JNIEXPORT jdouble JNICALL
Java_com_example_nativebridge_NativeTelemetryBridge_nativeComputeGpuFillSavings(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jfloat downscaleFactor,
    jint nativeWidth,
    jint nativeHeight
) {
    double scale = std::clamp(static_cast<double>(downscaleFactor), 0.30, 1.0);
    double nativePixels = static_cast<double>(std::max(1, nativeWidth)) * static_cast<double>(std::max(1, nativeHeight));
    double scaledPixels = nativePixels * scale * scale;
    double savingsPercent = ((nativePixels - scaledPixels) / nativePixels) * 100.0;
    return std::clamp(savingsPercent, 0.0, 95.0);
}
