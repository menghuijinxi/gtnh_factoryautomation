#pragma once
#include <windows.h>
#include <filesystem>
#include <functional>
#include <map>
#include <set>
#include <string>
#include <vector>
#include <nlohmann/json.hpp>

namespace syncmod {
namespace fs = std::filesystem;
using Json = nlohmann::json;
using Log = std::function<void(const std::string&)>;
struct Options {
    std::string server = "http://vat-n68.mutong1.com:21134";
    fs::path game;
    std::string fingerprint; // Optional publisher pin; default mode follows the server address.
    bool check = false;
    fs::path prism;
    std::wstring instanceId;
};
struct Jar {
    fs::path path;
    std::set<std::string> ids;
    std::string hash;
};
struct Target {
    std::string name;
    std::set<std::string> ids;
    std::string hash;
    uint64_t size = 0;
};
struct Change {
    Target target;
    std::vector<fs::path> old;
};
std::wstring wide(const std::string& text);
std::string utf8(const std::wstring& text);
std::string sha256(const std::vector<unsigned char>& data);
std::string hashFile(const fs::path& path);
std::set<std::string> jarIds(const fs::path& path);
std::vector<Jar> inventory(const fs::path& game);
std::vector<Target> targets(const Json& payload);
std::vector<Change> plan(const std::vector<Target>& desired, const std::vector<Jar>& local);
Json verify(const Json& envelope, const std::string& trustedFingerprint);
std::string keyFingerprint(const Json& key);
std::string fetchText(const std::string& server, const std::string& path);
void run(const Options& options, const Log& log);
void apply(const fs::path& game, const fs::path& work, const std::vector<Change>& changes);
void recover(const fs::path& game, const fs::path& work);
void safePath(const fs::path& path);
}
