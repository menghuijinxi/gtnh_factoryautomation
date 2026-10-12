#pragma once
#include <windows.h>
#include <filesystem>
#include <functional>
#include <limits>
#include <map>
#include <set>
#include <stdexcept>
#include <string>
#include <vector>
#include <nlohmann/json.hpp>

namespace syncmod {
namespace fs = std::filesystem;
using Json = nlohmann::json;
using Log = std::function<void(const std::string&)>;
struct FileError : std::runtime_error {
    fs::path path;
    DWORD code;
    std::string modName;
    FileError(const std::string& action, const fs::path& path, DWORD code);
};
bool skipAntivirusBlock(const fs::path& work, const FileError& error, const std::string& modName, const Log& log);
struct Options {
    std::string server = "http://vat-n68.mutong1.com:21134";
    fs::path game;
    std::string fingerprint; // Optional publisher pin; default mode follows the server address.
    bool check = false;
    bool retryBlocked = false;
    fs::path prism;
    std::wstring instanceId;
};
struct Jar {
    fs::path path;
    std::set<std::string> ids;
    std::string hash;
    bool unimixinsBundle = false;
    std::set<std::string> retiredBundleIds;
    DWORD antivirusCode = 0;
};
struct Target {
    std::string name;
    std::set<std::string> ids;
    std::string hash;
    uint64_t size = 0;
};
class AntivirusCache {
    fs::path file;
    std::string server;
    Log log;
    Json entries = Json::array();
    void save() const;
    void add(const Target& target, DWORD code, const std::string& source);
public:
    AntivirusCache(const fs::path& work, const std::string& server, const Log& log);
    bool contains(const Target& target) const;
    bool remember(const Target& target, DWORD code);
    void forget(const Target& target);
    void clear();
    void importPrevious(const Json& state, const std::string& payloadHash, const std::vector<Target>& desired);
};
struct Change {
    Target target;
    std::vector<fs::path> old;
    unsigned stageIndex = std::numeric_limits<unsigned>::max();
    bool stageByHash = false; // Older journals and transaction fixtures use numeric stage files.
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
