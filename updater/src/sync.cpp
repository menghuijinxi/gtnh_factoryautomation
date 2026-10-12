#include "sync.hpp"
#include <winhttp.h>
#include <bcrypt.h>
#include <wincrypt.h>
#include <miniz.h>
#include <algorithm>
#include <array>
#include <cctype>
#include <cstdlib>
#include <fstream>
#include <iterator>
#include <memory>
#include <sstream>
#include <stdexcept>

namespace syncmod {
namespace {
[[noreturn]] void fail(const std::string& message) { throw std::runtime_error(message); }
void require(bool condition, const std::string& message) { if (!condition) fail(message); }
Jar inspectJar(const fs::path& path);
std::string fileError(const std::string& action, const fs::path& path, DWORD error) {
    wchar_t message[2048]{};
    auto length = FormatMessageW(FORMAT_MESSAGE_FROM_SYSTEM | FORMAT_MESSAGE_IGNORE_INSERTS, nullptr, error,
        0, message, static_cast<DWORD>(std::size(message)), nullptr);
    std::wstring detail(message, length);
    while (!detail.empty() && (detail.back() == L'\r' || detail.back() == L'\n' || detail.back() == L' ')) detail.pop_back();
    std::string result = action + ": " + utf8(path.wstring()) + " (Windows error " + std::to_string(error);
    if (!detail.empty()) result += ": " + utf8(detail);
    result += ")";
    if (error == ERROR_VIRUS_INFECTED || error == ERROR_VIRUS_DELETED)
        result += ". Windows security software blocked this file; review Protection History and verify the official artifact.";
    return result;
}
DWORD streamError() {
    unsigned long error = 0; _get_doserrno(&error);
    return error ? static_cast<DWORD>(error) : GetLastError();
}
void logManualDownload(const std::string& server, const fs::path& game, const Target& target, const Log& log) {
    auto address = server;
    if (address.ends_with('/')) address.pop_back();
    log("  Download URL: " + address + "/updates/v1/objects/" + target.hash);
    log("  Save as: " + utf8((game / L"mods" / wide(target.name)).wstring()));
    log("  Expected SHA-256: " + target.hash);
}
struct Handle {
    HANDLE value = INVALID_HANDLE_VALUE;
    ~Handle() { if (value != INVALID_HANDLE_VALUE && value) CloseHandle(value); }
};
struct Internet {
    HINTERNET value = nullptr;
    ~Internet() { if (value) WinHttpCloseHandle(value); }
};
struct Algorithm {
    BCRYPT_ALG_HANDLE value = nullptr;
    ~Algorithm() { if (value) BCryptCloseAlgorithmProvider(value, 0); }
};
struct Hash {
    BCRYPT_HASH_HANDLE value = nullptr;
    ~Hash() { if (value) BCryptDestroyHash(value); }
};
struct Key {
    BCRYPT_KEY_HANDLE value = nullptr;
    ~Key() { if (value) BCryptDestroyKey(value); }
};
std::string hex(const std::vector<unsigned char>& bytes) {
    static const char digits[] = "0123456789abcdef";
    std::string result;
    for (auto byte : bytes) { result += digits[byte >> 4]; result += digits[byte & 15]; }
    return result;
}
std::vector<unsigned char> unhex(const std::string& text) {
    require(text.size() % 2 == 0, "Invalid hex length");
    auto digit = [](char c) -> int {
        if (c >= '0' && c <= '9') return c - '0';
        if (c >= 'a' && c <= 'f') return c - 'a' + 10;
        fail("Invalid lowercase hex");
    };
    std::vector<unsigned char> result;
    for (size_t i = 0; i < text.size(); i += 2) result.push_back(static_cast<unsigned char>((digit(text[i]) << 4) | digit(text[i + 1])));
    return result;
}
std::vector<unsigned char> base64(const std::string& text) {
    DWORD size = 0;
    require(CryptStringToBinaryA(text.c_str(), static_cast<DWORD>(text.size()), CRYPT_STRING_BASE64 | CRYPT_STRING_STRICT,
        nullptr, &size, nullptr, nullptr) != 0, "Invalid base64");
    std::vector<unsigned char> bytes(size);
    require(CryptStringToBinaryA(text.c_str(), static_cast<DWORD>(text.size()), CRYPT_STRING_BASE64 | CRYPT_STRING_STRICT,
        bytes.data(), &size, nullptr, nullptr) != 0, "Invalid base64");
    bytes.resize(size);
    return bytes;
}
std::vector<unsigned char> digest(const std::function<void(const std::function<void(const unsigned char*, ULONG)>&)>& feed) {
    Algorithm algorithm;
    require(BCryptOpenAlgorithmProvider(&algorithm.value, BCRYPT_SHA256_ALGORITHM, nullptr, 0) == 0, "Cannot initialize SHA256");
    Hash hash;
    require(BCryptCreateHash(algorithm.value, &hash.value, nullptr, 0, nullptr, 0, 0) == 0, "Cannot create SHA256");
    feed([&](const unsigned char* bytes, ULONG count) {
        require(BCryptHashData(hash.value, const_cast<PUCHAR>(bytes), count, 0) == 0, "SHA256 failed");
    });
    std::vector<unsigned char> result(32);
    require(BCryptFinishHash(hash.value, result.data(), 32, 0) == 0, "SHA256 failed");
    return result;
}
std::vector<unsigned char> readFile(const fs::path& path, size_t limit = 8 * 1024 * 1024) {
    safePath(path);
    require(fs::file_size(path) <= limit, "File exceeds read limit: " + utf8(path.wstring()));
    std::ifstream input(path, std::ios::binary);
    require(input.good(), "Cannot read file: " + utf8(path.wstring()));
    return {std::istreambuf_iterator<char>(input), std::istreambuf_iterator<char>()};
}
Json readJson(const fs::path& path) { auto data = readFile(path); return Json::parse(data.begin(), data.end()); }
void move(const fs::path& from, const fs::path& to, bool replace = false) {
    safePath(from); safePath(to);
    if (!MoveFileExW(from.c_str(), to.c_str(), MOVEFILE_WRITE_THROUGH | (replace ? MOVEFILE_REPLACE_EXISTING : 0))) {
        auto error = GetLastError();
        throw FileError("Cannot move file from " + utf8(from.wstring()), to, error);
    }
}
void writeJson(const fs::path& path, const Json& value) {
    safePath(path);
    auto temporary = path; temporary += L".tmp";
    safePath(temporary);
    std::string bytes = value.dump(2);
    Handle file{CreateFileW(temporary.c_str(), GENERIC_WRITE, 0, nullptr, CREATE_ALWAYS, FILE_ATTRIBUTE_NORMAL, nullptr)};
    require(file.value != INVALID_HANDLE_VALUE, "Cannot write local state");
    DWORD written = 0;
    require(WriteFile(file.value, bytes.data(), static_cast<DWORD>(bytes.size()), &written, nullptr) && written == bytes.size()
        && FlushFileBuffers(file.value), "Cannot flush local state");
    CloseHandle(file.value); file.value = INVALID_HANDLE_VALUE;
    move(temporary, path, true);
}
std::string lower(std::string text) {
    for (auto& c : text) c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
    return text;
}
std::string cacheServer(std::string server) {
    if (server.ends_with('/')) server.pop_back();
    return lower(server);
}
void validName(const std::string& name) {
    require(!name.empty() && name.size() < 240 && lower(name).ends_with(".jar"), "Invalid mod filename");
    for (auto c : name) require(static_cast<unsigned char>(c) >= 32 && std::string("<>:\"/\\|?*").find(c) == std::string::npos, "Unsafe filename");
    require(name.back() != '.' && name.back() != ' ', "Unsafe filename ending");
    auto stem = lower(name.substr(0, name.find('.')));
    require(stem != "con" && stem != "prn" && stem != "aux" && stem != "nul"
        && !(stem.size() == 4 && (stem.starts_with("com") || stem.starts_with("lpt")) && stem[3] >= '0' && stem[3] <= '9'), "Reserved filename");
}
bool overlap(const std::set<std::string>& a, const std::set<std::string>& b) {
    for (const auto& id : a) if (b.contains(id)) return true;
    return false;
}
std::set<std::string> unmatchedIds(const Target& target, const Jar& jar) {
    std::set<std::string> result;
    std::set_difference(jar.ids.begin(), jar.ids.end(), target.ids.begin(), target.ids.end(),
        std::inserter(result, result.end()));
    return result;
}
bool retiredBundleReplacement(const Target& target, const Jar& jar) {
    // UniMixins 0.2.0 retired GasStation/GasMix from its composite JAR. Require
    // the original AllCore plugin and explicit parent metadata before removing them.
    auto missing = unmatchedIds(target, jar);
    return !missing.empty() && jar.unimixinsBundle && target.ids.contains("unimixins")
        && std::includes(jar.retiredBundleIds.begin(), jar.retiredBundleIds.end(), missing.begin(), missing.end());
}
bool samePath(const fs::path& a, const fs::path& b) {
    return _wcsicmp(a.lexically_normal().c_str(), b.lexically_normal().c_str()) == 0;
}
std::vector<unsigned char> jarEntry(mz_zip_archive& zip, const std::string& name, size_t limit) {
    int index = mz_zip_reader_locate_file(&zip, name.c_str(), nullptr, 0);
    if (index < 0) return {};
    mz_zip_archive_file_stat stat{};
    require(mz_zip_reader_file_stat(&zip, index, &stat) && stat.m_uncomp_size <= limit, "JAR entry exceeds limit");
    std::vector<unsigned char> bytes(static_cast<size_t>(stat.m_uncomp_size));
    require(mz_zip_reader_extract_to_mem(&zip, index, bytes.data(), bytes.size(), 0) != 0, "Cannot decode JAR entry");
    return bytes;
}
struct ClassFile {
    const std::vector<unsigned char>& data;
    size_t pos = 0;
    std::vector<std::string> constants;
    unsigned u1() { require(pos < data.size(), "Truncated class metadata"); return data[pos++]; }
    unsigned u2() { auto a = u1(); return (a << 8) | u1(); }
    uint32_t u4() { auto a = u2(); return (a << 16) | u2(); }
    void skip(size_t count) { require(count <= data.size() - pos, "Truncated class metadata"); pos += count; }
    std::string constant(unsigned index) { require(index < constants.size(), "Invalid class constant"); return constants[index]; }
    std::string element() {
        auto tag = u1();
        if (tag == 's') return constant(u2());
        if (std::string("BCDFIJSZc").find(static_cast<char>(tag)) != std::string::npos) { skip(2); return {}; }
        if (tag == 'e') { skip(4); return {}; }
        if (tag == '@') { annotation(nullptr); return {}; }
        if (tag == '[') { auto count = u2(); require(count < 65536, "Invalid annotation array"); while (count--) element(); return {}; }
        fail("Unknown annotation value");
    }
    void annotation(std::set<std::string>* ids) {
        auto type = constant(u2()); auto count = u2();
        while (count--) {
            auto name = constant(u2()); auto value = element();
            if (ids && type == "Lcpw/mods/fml/common/Mod;" && name == "modid" && !value.empty()) ids->insert(value);
        }
    }
    void attributes(std::set<std::string>* ids) {
        auto count = u2();
        while (count--) {
            auto name = constant(u2()); auto size = u4();
            require(size <= data.size() - pos, "Truncated class attributes");
            auto end = pos + size;
            if (ids && (name == "RuntimeVisibleAnnotations" || name == "RuntimeInvisibleAnnotations")) {
                auto entries = u2(); while (entries--) annotation(ids);
            }
            require(pos <= end, "Invalid annotation size"); pos = end;
        }
    }
    void parse(std::set<std::string>& ids) {
        require(u4() == 0xcafebabe, "Invalid class file"); skip(4);
        auto count = u2(); constants.resize(count);
        for (unsigned i = 1; i < count; ++i) {
            auto tag = u1();
            switch (tag) {
            case 1: { auto length = u2(); require(length <= data.size() - pos, "Invalid UTF8 constant");
                constants[i] = std::string(reinterpret_cast<const char*>(data.data() + pos), length); skip(length); break; }
            case 3: case 4: case 9: case 10: case 11: case 12: case 17: case 18: skip(4); break;
            case 5: case 6: skip(8); ++i; break;
            case 7: case 8: case 16: case 19: case 20: skip(2); break;
            case 15: skip(3); break;
            default: fail("Unknown class constant tag");
            }
        }
        skip(6); auto interfaces = u2(); skip(interfaces * 2);
        for (int group = 0; group < 2; ++group) {
            auto members = u2(); while (members--) { skip(6); attributes(nullptr); }
        }
        attributes(&ids);
    }
};
void download(const std::string& server, const std::string& path, uint64_t limit,
    const std::function<void(const unsigned char*, DWORD)>& consume) {
    auto url = wide(server);
    URL_COMPONENTS components{}; components.dwStructSize = sizeof(components);
    components.dwHostNameLength = components.dwUrlPathLength = components.dwExtraInfoLength = static_cast<DWORD>(-1);
    require(WinHttpCrackUrl(url.c_str(), 0, 0, &components) != 0, "Invalid server URL");
    require(components.nScheme == INTERNET_SCHEME_HTTP || components.nScheme == INTERNET_SCHEME_HTTPS, "HTTP(S) required");
    require(components.dwExtraInfoLength == 0 && (components.dwUrlPathLength == 0
        || std::wstring(components.lpszUrlPath, components.dwUrlPathLength) == L"/"), "Server URL must have no path or query");
    Internet session{WinHttpOpen(L"GTNHModSync/0.1.6", WINHTTP_ACCESS_TYPE_NO_PROXY, nullptr, nullptr, 0)};
    require(session.value != nullptr, "Cannot initialize WinHTTP");
    WinHttpSetTimeouts(session.value, 8000, 8000, 30000, 30000);
    std::wstring host(components.lpszHostName, components.dwHostNameLength);
    Internet connection{WinHttpConnect(session.value, host.c_str(), components.nPort, 0)};
    require(connection.value != nullptr, "Cannot connect server");
    auto requestPath = wide(path);
    Internet request{WinHttpOpenRequest(connection.value, L"GET", requestPath.c_str(), nullptr, nullptr, nullptr,
        components.nScheme == INTERNET_SCHEME_HTTPS ? WINHTTP_FLAG_SECURE : 0)};
    require(request.value != nullptr, "Cannot create HTTP request");
    DWORD disable = WINHTTP_DISABLE_REDIRECTS;
    WinHttpSetOption(request.value, WINHTTP_OPTION_DISABLE_FEATURE, &disable, sizeof(disable));
    require(WinHttpSendRequest(request.value, nullptr, 0, nullptr, 0, 0, 0) && WinHttpReceiveResponse(request.value, nullptr), "Server unavailable or HTTP request failed");
    DWORD status = 0, bytes = sizeof(status);
    require(WinHttpQueryHeaders(request.value, WINHTTP_QUERY_STATUS_CODE | WINHTTP_QUERY_FLAG_NUMBER, nullptr, &status, &bytes, nullptr), "Cannot read HTTP status");
    require(status == 200, "HTTP " + std::to_string(status) + " from update service");
    std::array<unsigned char, 65536> buffer{};
    uint64_t total = 0;
    while (true) {
        DWORD count = 0;
        require(WinHttpReadData(request.value, buffer.data(), static_cast<DWORD>(buffer.size()), &count) != 0, "Download interrupted");
        if (!count) break;
        total += count; require(total <= limit, "Download exceeds advertised size"); consume(buffer.data(), count);
    }
}
std::vector<fs::path> jarPaths(const fs::path& game) {
    std::vector<fs::path> result;
    for (auto dir : {game / L"mods", game / L"mods" / L"1.7.10"}) {
        safePath(dir); if (!fs::exists(dir)) continue;
        for (const auto& entry : fs::directory_iterator(dir)) {
            if (lower(utf8(entry.path().extension().wstring())) != ".jar") continue;
            safePath(entry.path()); require(entry.is_regular_file(), "Mod JAR is not a regular file");
            result.push_back(entry.path());
        }
    }
    return result;
}
std::vector<Jar> scan(const fs::path& game, const Log& log, std::vector<Jar>* blocked = nullptr) {
    std::vector<Jar> result;
    for (const auto& path : jarPaths(game)) {
        if (blocked && std::any_of(blocked->begin(), blocked->end(), [&](const auto& jar) { return samePath(jar.path, path); })) continue;
        Jar jar{path};
        auto skip = [&](const FileError& error) {
            if (!blocked || !skipAntivirusBlock(game / L".gtnh-mod-sync", error, utf8(path.filename().wstring()), log)) return false;
            jar.antivirusCode = error.code;
            blocked->push_back(jar);
            return true;
        };
        try { jar = inspectJar(path); jar.hash = hashFile(path); result.push_back(std::move(jar)); }
        catch (const FileError& error) { if (!skip(error)) throw; }
        catch (const fs::filesystem_error& error) {
            if (!skip(FileError("Cannot scan local JAR", path, static_cast<DWORD>(error.code().value())))) throw;
        }
    }
    log("Scanned " + std::to_string(result.size()) + " local JAR files; extra mods will be kept.");
    return result;
}
void ensureNotRunning(const fs::path& game, std::vector<Jar>* blocked = nullptr, const Log& log = [](const std::string&) {}) {
    auto marker = game / L".gtnh-mod-sync" / L"game.running";
    // The wrapper holds this handle for the entire game lifetime. The updater itself uses a separate lock.
    safePath(marker);
    Handle check{CreateFileW(marker.c_str(), GENERIC_READ | GENERIC_WRITE, 0, nullptr, OPEN_ALWAYS, FILE_ATTRIBUTE_NORMAL, nullptr)};
    require(check.value != INVALID_HANDLE_VALUE, "This game instance is running (wrapper lock).");
    for (const auto& path : jarPaths(game)) {
        if (blocked && std::any_of(blocked->begin(), blocked->end(), [&](const auto& jar) { return samePath(jar.path, path); })) continue;
        Handle file{CreateFileW(path.c_str(), GENERIC_READ | DELETE, 0, nullptr, OPEN_EXISTING, FILE_ATTRIBUTE_NORMAL, nullptr)};
        if (file.value == INVALID_HANDLE_VALUE) {
            FileError error("Cannot access mod JAR; close this game instance before sync if the file is in use", path, GetLastError());
            if (!blocked || !skipAntivirusBlock(game / L".gtnh-mod-sync", error, utf8(path.filename().wstring()), log)) throw error;
            Jar jar{path}; jar.antivirusCode = error.code; blocked->push_back(std::move(jar));
        }
    }
    for (auto logPath : {game / L"logs" / L"latest.log", game / L"logs" / L"fml-client-latest.log"}) {
        safePath(logPath); if (!fs::exists(logPath)) continue;
        Handle file{CreateFileW(logPath.c_str(), GENERIC_WRITE, 0, nullptr, OPEN_EXISTING, FILE_ATTRIBUTE_NORMAL, nullptr)};
        require(file.value != INVALID_HANDLE_VALUE, "Game log is in use. Close this game instance before sync.");
    }
}
}

FileError::FileError(const std::string& action, const fs::path& path, DWORD code)
    : std::runtime_error(fileError(action, path, code)), path(path), code(code) {}
bool skipAntivirusBlock(const fs::path& work, const FileError& error, const std::string& modName, const Log& log) {
    if (error.code != ERROR_VIRUS_INFECTED && error.code != ERROR_VIRUS_DELETED) return false;
    // A failed rollback must still stop launch; the wrapper also enforces this journal guard.
    if (fs::exists(work / L"transaction.json")) return false;
    log(std::string("WARNING: ") + error.what());
    log("WARNING: Skipping " + modName + " after antivirus blocking; continuing updates for other mods.");
    return true;
}
AntivirusCache::AntivirusCache(const fs::path& work, const std::string& server, const Log& log)
    : file(work / L"antivirus-cache.json"), server(cacheServer(server)), log(log) {
    try {
        safePath(file); if (!fs::exists(file)) return;
        auto cache = readJson(file);
        require(cache.at("schema") == 1 && cache.at("entries").is_array() && cache["entries"].size() <= 4096, "Invalid antivirus cache");
        for (const auto& entry : cache["entries"]) {
            auto hash = entry.at("sha256").get<std::string>();
            require(hash.size() == 64 && unhex(hash).size() == 32 && entry.at("server").is_string(), "Invalid antivirus cache entry");
            validName(entry.at("name").get<std::string>());
            auto code = entry.at("windowsError").get<DWORD>();
            auto source = entry.at("source").get<std::string>();
            require((source == "windows" && (code == ERROR_VIRUS_INFECTED || code == ERROR_VIRUS_DELETED))
                || (source == "previous-state" && code == 0), "Invalid antivirus cache reason");
        }
        entries = std::move(cache["entries"]);
    } catch (const std::exception& error) {
        log(std::string("WARNING: Ignoring unreadable antivirus cache: ") + error.what());
    }
}
void AntivirusCache::save() const {
    try { writeJson(file, {{"schema", 1}, {"entries", entries}}); }
    catch (const std::exception& error) { log(std::string("WARNING: Cannot save antivirus cache; blocked files may be retried next launch: ") + error.what()); }
}
bool AntivirusCache::contains(const Target& target) const {
    return std::any_of(entries.begin(), entries.end(), [&](const auto& entry) {
        return entry.at("server") == server && entry.at("sha256") == target.hash;
    });
}
void AntivirusCache::add(const Target& target, DWORD code, const std::string& source) {
    if (contains(target)) return;
    if (entries.size() >= 4096) entries.erase(entries.begin());
    entries.push_back({{"server", server}, {"name", target.name}, {"sha256", target.hash}, {"windowsError", code}, {"source", source}});
    // Save immediately, so a later network error or interrupted update cannot lose the block record.
    save();
}
bool AntivirusCache::remember(const Target& target, DWORD code) {
    if (code != ERROR_VIRUS_INFECTED && code != ERROR_VIRUS_DELETED) return false;
    add(target, code, "windows"); return true;
}
void AntivirusCache::forget(const Target& target) {
    auto count = entries.size();
    std::erase_if(entries.get_ref<Json::array_t&>(), [&](const auto& entry) {
        return entry.at("server") == server && entry.at("sha256") == target.hash;
    });
    if (entries.size() != count) save();
}
void AntivirusCache::clear() {
    std::erase_if(entries.get_ref<Json::array_t&>(), [&](const auto& entry) { return entry.at("server") == server; });
    save();
}
void AntivirusCache::importPrevious(const Json& state, const std::string& payloadHash, const std::vector<Target>& desired) {
    if (state.contains("antivirusCacheVersion") || !state.contains("server") || !state["server"].is_string()
        || cacheServer(state["server"].get<std::string>()) != server || state.value("payloadHash", "") != payloadHash
        || !state.contains("skippedMods") || !state["skippedMods"].is_array()) return;
    for (const auto& target : desired) if (!contains(target)
        && std::find(state["skippedMods"].begin(), state["skippedMods"].end(), Json(target.name)) != state["skippedMods"].end()) {
        add(target, 0, "previous-state");
        log("Recovered previous antivirus block for " + target.name + "; repeated download will be skipped.");
    }
}
std::vector<Jar> inventory(const fs::path& game) { return scan(game, [](const std::string&) {}); }
std::wstring wide(const std::string& text) {
    if (text.empty()) return {};
    auto count = MultiByteToWideChar(CP_UTF8, MB_ERR_INVALID_CHARS, text.data(), static_cast<int>(text.size()), nullptr, 0);
    require(count > 0, "Invalid UTF8"); std::wstring result(count, L'\0');
    MultiByteToWideChar(CP_UTF8, MB_ERR_INVALID_CHARS, text.data(), static_cast<int>(text.size()), result.data(), count);
    return result;
}
std::string utf8(const std::wstring& text) {
    if (text.empty()) return {};
    auto count = WideCharToMultiByte(CP_UTF8, WC_ERR_INVALID_CHARS, text.data(), static_cast<int>(text.size()), nullptr, 0, nullptr, nullptr);
    require(count > 0, "Invalid Unicode"); std::string result(count, '\0');
    WideCharToMultiByte(CP_UTF8, WC_ERR_INVALID_CHARS, text.data(), static_cast<int>(text.size()), result.data(), count, nullptr, nullptr);
    return result;
}
void safePath(const fs::path& path) {
    auto absolute = fs::absolute(path).lexically_normal();
    fs::path current;
    for (const auto& component : absolute) {
        current /= component;
        DWORD attributes = GetFileAttributesW(current.c_str());
        require(attributes == INVALID_FILE_ATTRIBUTES || !(attributes & FILE_ATTRIBUTE_REPARSE_POINT), "Links/junctions are not allowed in update paths");
    }
}
std::string sha256(const std::vector<unsigned char>& data) {
    return hex(digest([&](const auto& feed) { feed(data.data(), static_cast<ULONG>(data.size())); }));
}
std::string hashFile(const fs::path& path) {
    safePath(path); std::ifstream input;
    for (unsigned attempt = 0; ; ++attempt) {
        _set_doserrno(0);
        input.open(path, std::ios::binary);
        if (input.good()) break;
        auto error = streamError();
        if ((error != ERROR_SHARING_VIOLATION && error != ERROR_LOCK_VIOLATION) || attempt >= 20)
            throw FileError("Cannot hash JAR", path, error);
        input.clear();
        Sleep(100);
    }
    return hex(digest([&](const auto& feed) {
        std::array<char, 65536> buffer{};
        while (input) {
            _set_doserrno(0);
            input.read(buffer.data(), buffer.size()); auto count = input.gcount();
            if (count) feed(reinterpret_cast<const unsigned char*>(buffer.data()), static_cast<ULONG>(count));
        }
        if (!input.eof()) {
            throw FileError("JAR hash read failed", path, streamError());
        }
    }));
}
namespace {
Jar inspectJar(const fs::path& path) {
    safePath(path);
    auto size = fs::file_size(path); require(size <= 512ULL * 1024 * 1024, "Invalid local JAR size");
    FILE* rawFile = nullptr;
    _set_doserrno(0);
    _wfopen_s(&rawFile, path.c_str(), L"rb");
    if (!rawFile) throw FileError("Cannot open local JAR", path, streamError());
    std::unique_ptr<FILE, decltype(&fclose)> file(rawFile, fclose);
    mz_zip_archive zip{};
    require(mz_zip_reader_init_cfile(&zip, file.get(), size, 0) != 0, "Invalid ZIP/JAR: " + utf8(path.wstring()));
    struct End { mz_zip_archive& zip; ~End() { mz_zip_reader_end(&zip); } } end{zip};
    std::set<std::string> ids;
    std::set<std::string> retiredChildren;
    auto info = jarEntry(zip, "mcmod.info", 1024 * 1024);
    if (!info.empty()) {
        auto root = Json::parse(info.begin(), info.end(), nullptr, false);
        if (!root.is_discarded()) {
            auto list = root.is_object() ? root.value("modList", Json::array()) : root;
            if (list.is_array()) for (auto& mod : list) if (mod.is_object() && mod.contains("modid") && mod["modid"].is_string()) {
                auto id = mod["modid"].get<std::string>(); if (!id.empty()) ids.insert(id);
                if ((id == "gasstation" || id == "gasmix") && mod.contains("parent") && mod["parent"] == "unimixins")
                    retiredChildren.insert(id);
            }
        }
    }
    if (ids.empty()) {
        auto countFiles = mz_zip_reader_get_num_files(&zip);
        for (mz_uint i = 0; i < countFiles; ++i) {
            mz_zip_archive_file_stat stat{}; require(mz_zip_reader_file_stat(&zip, i, &stat) != 0, "Invalid ZIP entries");
            std::string name = stat.m_filename;
            if (!name.ends_with(".class") || name.starts_with("META-INF/")) continue;
            auto bytes = jarEntry(zip, name, 8 * 1024 * 1024);
            ClassFile parser{bytes}; parser.parse(ids);
        }
    }
    bool unimixinsBundle = false;
    if (ids.empty() || ids.contains("unimixins")) {
        auto bytes = jarEntry(zip, "META-INF/MANIFEST.MF", 1024 * 1024);
        std::string text(bytes.begin(), bytes.end());
        for (size_t pos; (pos = text.find("\r\n ")) != std::string::npos;) text.erase(pos, 3);
        std::istringstream input(text); std::string line;
        std::set<std::string> pluginIds;
        while (std::getline(input, line)) for (const auto& attribute : {"FMLCorePlugin", "TweakClass"}) {
            std::string prefix = std::string(attribute) + ": ";
            if (line.starts_with(prefix)) {
                auto value = line.substr(prefix.size()); if (!value.empty() && value.back() == '\r') value.pop_back();
                if (!value.empty()) pluginIds.insert("jar:" + std::string(attribute) + ":" + value);
                if (std::string(attribute) == "FMLCorePlugin" && value == "io.github.legacymoddingmc.unimixins.all.AllCore")
                    unimixinsBundle = ids.contains("unimixins");
            }
        }
        if (ids.empty()) ids = std::move(pluginIds);
    }
    return {path, std::move(ids), {}, unimixinsBundle, unimixinsBundle ? std::move(retiredChildren) : std::set<std::string>{}};
}
}
std::set<std::string> jarIds(const fs::path& path) { return inspectJar(path).ids; }
std::string keyFingerprint(const Json& key) {
    require(key.at("algorithm") == "RSA-SHA256", "Unsupported signature algorithm");
    auto modulus = key.at("modulus").get<std::string>(); auto exponent = key.at("exponent").get<uint64_t>();
    require(modulus.size() == 512 && exponent == 65537, "Expected RSA-2048 public key with exponent 65537");
    unhex(modulus);
    auto text = modulus + ":" + std::to_string(exponent);
    return sha256({text.begin(), text.end()});
}
Json verify(const Json& envelope, const std::string& trustedFingerprint) {
    auto keyJson = envelope.at("key"); auto fingerprint = keyFingerprint(keyJson);
    if (!trustedFingerprint.empty()) {
        require(trustedFingerprint.size() == 64, "Optional fingerprint must contain 64 hex characters");
        require(fingerprint == lower(trustedFingerprint), "Server key fingerprint does not match configured publisher");
    }
    auto data = base64(envelope.at("payload").get<std::string>());
    auto signature = base64(envelope.at("signature").get<std::string>());
    require(data.size() <= 4 * 1024 * 1024 && signature.size() == 256, "Invalid signed envelope size");
    auto modulus = unhex(keyJson.at("modulus").get<std::string>());
    BCRYPT_RSAKEY_BLOB header{BCRYPT_RSAPUBLIC_MAGIC, 2048, 3, 256, 0, 0};
    std::vector<unsigned char> blob(sizeof(header)); memcpy(blob.data(), &header, sizeof(header));
    blob.insert(blob.end(), {1, 0, 1}); blob.insert(blob.end(), modulus.begin(), modulus.end());
    Algorithm algorithm; Key key;
    require(BCryptOpenAlgorithmProvider(&algorithm.value, BCRYPT_RSA_ALGORITHM, nullptr, 0) == 0
        && BCryptImportKeyPair(algorithm.value, nullptr, BCRYPT_RSAPUBLIC_BLOB, &key.value, blob.data(), static_cast<ULONG>(blob.size()), 0) == 0, "Cannot import public key");
    auto hash = unhex(sha256(data)); BCRYPT_PKCS1_PADDING_INFO padding{BCRYPT_SHA256_ALGORITHM};
    require(BCryptVerifySignature(key.value, &padding, hash.data(), 32, signature.data(), static_cast<ULONG>(signature.size()), BCRYPT_PAD_PKCS1) == 0, "Manifest signature verification failed");
    auto payload = Json::parse(data.begin(), data.end());
    require(payload.at("schema") == 1 && payload.at("minecraft") == "1.7.10"
        && payload.at("baseline") == "GTNH-2.9.0-RC-1" && payload.at("publisher") == fingerprint, "Manifest baseline/publisher mismatch");
    require(payload.at("sequence").is_number_unsigned() && payload.at("sequence").get<uint64_t>() > 0, "Invalid publication sequence");
    return payload;
}
std::vector<Target> targets(const Json& payload) {
    const auto& files = payload.at("files"); require(files.is_array() && !files.empty() && files.size() <= 1024, "Invalid common-mod list");
    std::vector<Target> result; std::set<std::string> ids, names; uint64_t total = 0;
    for (const auto& file : files) {
        auto path = file.at("path").get<std::string>(); require(path.starts_with("mods/"), "Manifest path outside mods");
        auto name = path.substr(5); validName(name); require(names.insert(lower(name)).second, "Duplicate destination filename");
        auto hash = file.at("sha256").get<std::string>(); require(hash.size() == 64, "Invalid SHA256"); unhex(hash);
        require(file.at("size").is_number_unsigned(), "Invalid file size"); auto size = file.at("size").get<uint64_t>();
        require(size > 0 && size <= 512ULL * 1024 * 1024, "Mod exceeds size limit"); total += size;
        require(total <= 8ULL * 1024 * 1024 * 1024, "Manifest exceeds 8 GiB limit");
        auto mods = file.at("mods"); require(mods.is_object() && !mods.empty() && mods.size() <= 128, "Missing mod identity");
        Target target{name, {}, hash, size};
        for (auto it = mods.begin(); it != mods.end(); ++it) {
            require(!it.key().empty() && it.key().size() < 512 && it.value().is_string(), "Invalid mod identity");
            require(ids.insert(it.key()).second, "Duplicate mod ID in manifest"); target.ids.insert(it.key());
        }
        result.push_back(std::move(target));
    }
    return result;
}
std::vector<Change> plan(const std::vector<Target>& desired, const std::vector<Jar>& local) {
    std::vector<Change> changes;
    for (const auto& target : desired) {
        Change change{target, {}}; bool exact = false; size_t matches = 0;
        for (const auto& jar : local) {
            bool matched = overlap(target.ids, jar.ids);
            if (matched) {
                auto missing = unmatchedIds(target, jar);
                if (!missing.empty() && !retiredBundleReplacement(target, jar)) {
                    std::string details;
                    for (const auto& id : missing) { if (!details.empty()) details += ", "; details += id; }
                    fail("Ambiguous multi-mod JAR replacement: " + utf8(jar.path.wstring())
                        + " -> " + target.name + "; unmatched IDs: " + details);
                }
                ++matches; change.old.push_back(jar.path); if (jar.hash == target.hash) exact = true;
            } else require(lower(utf8(jar.path.filename().wstring())) != lower(target.name), "Filename collision with an unrelated local mod");
        }
        if (!exact || matches > 1) changes.push_back(std::move(change));
    }
    return changes;
}
std::string fetchText(const std::string& server, const std::string& path) {
    std::string text; download(server, path, 8 * 1024 * 1024, [&](const unsigned char* bytes, DWORD count) {
        text.append(reinterpret_cast<const char*>(bytes), count);
    }); return text;
}
fs::path stageFile(const fs::path& work, const std::string& hash, unsigned index, bool byHash) {
    if (!byHash) return work / L"stage" / std::to_wstring(index);
    require(hash.size() == 64 && unhex(hash).size() == 32, "Invalid staged SHA256");
    return work / L"stage" / wide(hash);
}
void recover(const fs::path& game, const fs::path& work) {
    auto journalFile = work / L"transaction.json"; safePath(journalFile);
    if (!fs::exists(journalFile)) return;
    auto journal = readJson(journalFile);
    auto ops = journal.at("operations"); require(ops.is_array(), "Corrupt update journal");
    for (const auto& op : ops) {
        auto name = op.at("name").get<std::string>(); validName(name);
        auto destination = game / L"mods" / wide(name); safePath(destination);
        auto index = op.at("index").get<unsigned>(); require(index < 1024, "Invalid transaction index");
        auto stage = stageFile(work, op.at("sha256").get<std::string>(), index, op.value("stageByHash", false)); safePath(stage);
        auto olds = op.at("old"); bool backed = false;
        for (const auto& old : olds) {
            auto backupIndex = old.at("backup").get<unsigned>(); require(backupIndex < 8192, "Invalid backup index");
            auto backup = work / L"backup" / std::to_wstring(backupIndex); safePath(backup);
            if (fs::exists(backup)) backed = true;
        }
        if (!fs::exists(stage) && fs::exists(destination)) {
            require(hashFile(destination) == op.at("sha256").get<std::string>(), "Changed target prevents recovery");
            // Move back to stage before restoring originals. This makes rollback itself resumable
            // if the updater is killed halfway through recovery.
            move(destination, stage);
        } else if (backed && fs::exists(destination)) {
            // Stage still exists: target was not installed. Preserve unrelated destination files.
            bool originalAtDestination = false;
            for (const auto& old : olds) {
                auto relative = old.at("path").get<std::string>();
                if (relative == "mods/" + name && !fs::exists(work / L"backup" / std::to_wstring(old.at("backup").get<unsigned>()))) originalAtDestination = true;
            }
            require(originalAtDestination, "Destination collision prevents recovery");
        }
        for (const auto& old : olds) {
            auto relative = old.at("path").get<std::string>();
            std::string filename;
            if (relative.starts_with("mods/1.7.10/")) filename = relative.substr(12);
            else { require(relative.starts_with("mods/"), "Unsafe backup path"); filename = relative.substr(5); }
            validName(filename);
            auto original = game / wide(relative); safePath(original);
            auto backup = work / L"backup" / std::to_wstring(old.at("backup").get<unsigned>());
            if (fs::exists(backup)) move(backup, original);
        }
    }
    fs::remove(journalFile);
}
void apply(const fs::path& game, const fs::path& work, const std::vector<Change>& changes) {
    Json journal = {{"operations", Json::array()}}; unsigned backupIndex = 0;
    auto backupDir = work / L"backup"; safePath(backupDir); fs::create_directories(backupDir);
    std::string activeMod;
    try {
        std::set<unsigned> stageIndices;
        for (size_t i = 0; i < changes.size(); ++i) {
            const auto& change = changes[i]; Json olds = Json::array();
            activeMod = change.target.name;
            auto index = change.stageIndex == std::numeric_limits<unsigned>::max() ? static_cast<unsigned>(i) : change.stageIndex;
            require(index < 1024 && stageIndices.insert(index).second, "Invalid or duplicate staged file index");
            auto stage = stageFile(work, change.target.hash, index, change.stageByHash); safePath(stage);
            require(hashFile(stage) == change.target.hash, "Staged file changed");
            for (const auto& old : change.old) {
                auto relative = fs::relative(old, game); safePath(old);
                require(relative.begin() != relative.end() && *relative.begin() == L"mods", "Old file outside mods");
                auto backup = backupDir / std::to_wstring(backupIndex);
                if (fs::exists(backup)) fs::remove(backup);
                olds.push_back({{"path", utf8(relative.generic_wstring())}, {"backup", backupIndex++}});
            }
            journal["operations"].push_back({{"index", index}, {"stageByHash", change.stageByHash},
                {"name", change.target.name}, {"sha256", change.target.hash}, {"old", olds}});
        }
        activeMod.clear();
        writeJson(work / L"transaction.json", journal);
        for (const auto& op : journal["operations"]) {
            activeMod = op["name"].get<std::string>();
            for (const auto& old : op["old"]) move(game / wide(old["path"].get<std::string>()), backupDir / std::to_wstring(old["backup"].get<unsigned>()));
            move(stageFile(work, op["sha256"].get<std::string>(), op["index"].get<unsigned>(), op.value("stageByHash", false)),
                game / L"mods" / wide(op["name"].get<std::string>()));
        }
        activeMod.clear();
        fs::remove(work / L"transaction.json");
    } catch (FileError& error) {
        recover(game, work);
        error.modName = activeMod;
        throw;
    } catch (const fs::filesystem_error& error) {
        recover(game, work);
        FileError fileError("Cannot install mod", error.path1(), static_cast<DWORD>(error.code().value()));
        fileError.modName = activeMod;
        throw fileError;
    } catch (...) { recover(game, work); throw; }
}
void run(const Options& options, const Log& log) {
    require(!options.game.empty(), "Choose the instance's .minecraft directory");
    auto game = fs::absolute(options.game).lexically_normal(); safePath(game);
    require(fs::is_directory(game / L"mods"), "Selected game directory has no mods folder");
    auto work = game / L".gtnh-mod-sync"; safePath(work); fs::create_directories(work);
    Handle lock{CreateFileW((work / L"sync.lock").c_str(), GENERIC_READ | GENERIC_WRITE, 0, nullptr, OPEN_ALWAYS, FILE_ATTRIBUTE_NORMAL, nullptr)};
    require(lock.value != INVALID_HANDLE_VALUE, "Another updater is using this instance");
    if (fs::exists(work / L"transaction.json")) { ensureNotRunning(game); log("Recovering interrupted update..."); recover(game, work); }
    log("Reading server manifest...");
    auto envelope = Json::parse(fetchText(options.server, "/updates/v1/manifest"));
    auto payload = verify(envelope, options.fingerprint); auto desired = targets(payload);
    auto payloadHash = sha256(base64(envelope.at("payload").get<std::string>()));
    auto sequence = payload.at("sequence").get<uint64_t>();
    auto stateFile = work / L"state.json"; safePath(stateFile);
    Json state = Json::object();
    if (fs::exists(stateFile)) {
        state = readJson(stateFile);
        // Default mode follows the configured address without a manual publisher binding.
        // Retain publication ordering when this is the same server and signing identity.
        if (state.at("publisher") == payload.at("publisher") && state.value("server", options.server) == options.server) {
            require(sequence >= state.at("sequence").get<uint64_t>(), "Refusing a replayed older publication");
            if (sequence == state.at("sequence").get<uint64_t>()) require(state.at("payloadHash") == payloadHash, "Publication changed without a new sequence");
        }
    }
    AntivirusCache antivirusCache(work, options.server, log);
    if (options.retryBlocked) {
        if (!options.check) antivirusCache.clear();
        log("Retrying previously blocked mods for this server.");
    } else if (!options.check) antivirusCache.importPrevious(state, payloadHash, desired);
    std::vector<Jar> blocked;
    std::set<std::string> skipped;
    auto originalFiles = scan(game, log, &blocked);
    auto excludeBlocked = [&] {
        for (auto& jar : blocked) if (jar.ids.empty()) {
            for (const auto& original : originalFiles) if (samePath(jar.path, original.path)) jar.ids = original.ids;
        }
        for (const auto& target : desired) for (const auto& jar : blocked) {
            if ((overlap(target.ids, jar.ids) || samePath(jar.path.filename(), wide(target.name))) && skipped.insert(target.name).second) {
                log("Skipped mod: " + target.name + " (local JAR blocked by antivirus)");
                if (!options.check) antivirusCache.remember(target, jar.antivirusCode);
                logManualDownload(options.server, game, target, log);
            }
        }
    };
    auto eligibleTargets = [&] {
        std::vector<Target> result;
        for (const auto& target : desired) if (!skipped.contains(target.name)) result.push_back(target);
        return result;
    };
    if (!options.check) ensureNotRunning(game, &blocked, log);
    excludeBlocked();
    for (const auto& target : desired) if (!options.retryBlocked && !skipped.contains(target.name) && antivirusCache.contains(target)) {
        unsigned matches = 0; bool exact = false;
        for (const auto& jar : originalFiles) if (overlap(target.ids, jar.ids)) {
            ++matches; exact |= jar.hash == target.hash;
        }
        if (matches == 1 && exact) {
            if (!options.check) antivirusCache.forget(target);
            log("Local mod restored and verified: " + target.name + "; cached block no longer applies.");
        } else {
            skipped.insert(target.name);
            log("Skipping " + target.name + " (cached antivirus block for this SHA-256; no download).");
            logManualDownload(options.server, game, target, log);
        }
    }
    auto changes = plan(eligibleTargets(), originalFiles);
    log("Common mods: " + std::to_string(desired.size()) + "; files to sync: " + std::to_string(changes.size()));
    for (const auto& change : changes) {
        log("Sync " + change.target.name + " (replaces " + std::to_string(change.old.size()) + " local JARs)");
        if (change.old.empty()) log("  Reason: no local JAR with matching mod IDs was found (missing or quarantined).");
        else {
            if (change.old.size() > 1) log("  Reason: multiple local JARs provide the same mod IDs.");
            for (const auto& jar : originalFiles) if (std::find(change.old.begin(), change.old.end(), jar.path) != change.old.end()
                && jar.hash != change.target.hash)
                log("  Reason: local SHA-256 differs: " + utf8(jar.path.wstring()) + " (" + jar.hash + ")");
        }
        logManualDownload(options.server, game, change.target, log);
        for (const auto& jar : originalFiles) if (retiredBundleReplacement(change.target, jar)) {
            std::string retired;
            for (const auto& id : unmatchedIds(change.target, jar)) { if (!retired.empty()) retired += ", "; retired += id; }
            log("Verified UniMixins composite update; retired bundled IDs: " + retired);
        }
    }
    if (options.check) { log("Check complete; no mod files changed."); return; }
    auto stageDir = work / L"stage"; safePath(stageDir); fs::create_directories(stageDir);
    auto skipTarget = [&](const FileError& error, const Target& target) {
        if (!skipAntivirusBlock(work, error, target.name, log)) return false;
        antivirusCache.remember(target, error.code);
        skipped.insert(target.name);
        logManualDownload(options.server, game, target, log);
        return true;
    };
    std::vector<Change> ready;
    for (size_t i = 0; i < changes.size(); ++i) {
        auto& change = changes[i]; change.stageIndex = static_cast<unsigned>(i); change.stageByHash = true;
        auto stage = stageFile(work, change.target.hash, change.stageIndex, true); safePath(stage);
        try {
            // A blocked file left by an earlier plan must never be reused for a different mod.
            if (!(fs::exists(stage) && fs::file_size(stage) == change.target.size && hashFile(stage) == change.target.hash)) {
                log("Downloading " + change.target.name + "...");
                _set_doserrno(0);
                std::ofstream output(stage, std::ios::binary | std::ios::trunc);
                if (!output.good()) throw FileError("Cannot stage download", stage, streamError());
                download(options.server, "/updates/v1/objects/" + change.target.hash, change.target.size, [&](const unsigned char* data, DWORD count) {
                    _set_doserrno(0);
                    output.write(reinterpret_cast<const char*>(data), count);
                    if (!output.good()) throw FileError("Download disk write failed", stage, streamError());
                });
                _set_doserrno(0); output.close();
                if (!output.good()) throw FileError("Cannot finish download", stage, streamError());
            }
            require(hashFile(stage) == change.target.hash && fs::file_size(stage) == change.target.size, "Downloaded file checksum mismatch");
            auto downloaded = inspectJar(stage);
            require(downloaded.ids == change.target.ids, "Downloaded JAR identities do not match manifest");
            for (const auto& jar : originalFiles) {
                if (retiredBundleReplacement(change.target, jar))
                    require(downloaded.unimixinsBundle, "Retired UniMixins components require a replacement AllCore composite JAR");
            }
            ready.push_back(change);
        } catch (const FileError& error) { if (!skipTarget(error, change.target)) throw; }
        catch (const fs::filesystem_error& error) {
            if (!skipTarget(FileError("Cannot prepare downloaded JAR", stage, static_cast<DWORD>(error.code().value())), change.target)) throw;
        } catch (const std::exception& error) {
            fail("Download/verification failed for " + change.target.name + ": " + error.what());
        }
    }
    ensureNotRunning(game, &blocked, log);
    auto refreshedFiles = scan(game, log, &blocked);
    excludeBlocked();
    std::erase_if(ready, [&](const auto& change) { return skipped.contains(change.target.name); });
    auto isBlocked = [&](const fs::path& path) {
        return std::any_of(blocked.begin(), blocked.end(), [&](const auto& jar) { return samePath(jar.path, path); });
    };
    std::map<fs::path, std::string> before, after;
    for (const auto& file : originalFiles) if (!isBlocked(file.path)) before[file.path] = file.hash;
    for (const auto& file : refreshedFiles) if (!isBlocked(file.path)) after[file.path] = file.hash;
    require(before == after, "Local mod files changed during download; run sync again");
    auto refreshed = plan(eligibleTargets(), refreshedFiles);
    require(refreshed.size() == ready.size(), "Local mods changed during download; run sync again");
    for (size_t i = 0; i < ready.size(); ++i)
        require(refreshed[i].target.name == ready[i].target.name && refreshed[i].old == ready[i].old, "Local mods changed during download");
    while (!ready.empty()) {
        try { apply(game, work, ready); break; }
        catch (const FileError& error) {
            auto affected = std::find_if(ready.begin(), ready.end(), [&](const auto& change) { return change.target.name == error.modName; });
            if (affected == ready.end() || !skipTarget(error, affected->target)) throw;
            ready.erase(affected);
        }
    }
    writeJson(stateFile, {{"server", options.server}, {"publisher", payload.at("publisher")}, {"sequence", sequence},
        {"payloadHash", payloadHash}, {"antivirusCacheVersion", 1},
        {"complete", skipped.empty()}, {"skippedMods", skipped}});
    log("Installed " + std::to_string(ready.size()) + " mod updates; skipped " + std::to_string(skipped.size()) + " antivirus-blocked mods.");
    if (!skipped.empty()) log("WARNING: Skipped mods require manual handling; launch is allowed (exit code 0).");
    log("Synchronization complete for unblocked mods. Client-only and extra mods were kept.");
}
}
