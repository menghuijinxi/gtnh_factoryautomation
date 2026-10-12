#include "sync.hpp"
#include <miniz.h>
#include <iostream>
#include <fstream>
#include <stdexcept>
#include <future>
#include <chrono>

using namespace syncmod;
void check(bool value, const char* message) { if (!value) throw std::runtime_error(message); }
template<class Action> void rejects(Action action) { bool rejected = false; try { action(); } catch (...) { rejected = true; } check(rejected, "expected rejection"); }
void writeJar(const fs::path& path, const Json& metadata, const std::string& plugin) {
    mz_zip_archive zip{};
    check(mz_zip_writer_init_heap(&zip, 0, 0) != 0, "fixture ZIP init");
    struct End { mz_zip_archive& zip; ~End() { mz_zip_writer_end(&zip); } } end{zip};
    auto info = metadata.dump();
    auto manifest = "Manifest-Version: 1.0\r\nFMLCorePlugin: " + plugin + "\r\n\r\n";
    check(mz_zip_writer_add_mem(&zip, "mcmod.info", info.data(), info.size(), MZ_BEST_SPEED) != 0, "fixture metadata");
    check(mz_zip_writer_add_mem(&zip, "META-INF/MANIFEST.MF", manifest.data(), manifest.size(), MZ_BEST_SPEED) != 0, "fixture plugin");
    void* bytes = nullptr; size_t size = 0;
    check(mz_zip_writer_finalize_heap_archive(&zip, &bytes, &size) != 0, "fixture ZIP finish");
    std::ofstream output(path, std::ios::binary); output.write(static_cast<const char*>(bytes), size); mz_free(bytes);
    check(output.good(), "fixture write");
}
int main(int count, char** args) {
    if (count > 1 && std::string(args[1]) == "--echo") {
        std::cout << "READY" << std::endl;
        std::string line; std::getline(std::cin, line); std::cout << line << std::endl; return 7;
    }
    try {
        const std::string hash(64, 'a'); Target target{"demo-new.jar", {"demo"}, hash, 100};
        check(plan({target}, {}).size() == 1, "missing common mod must download");
        check(plan({target}, {{L"mods/demo-old.jar", {"demo"}, std::string(64, 'b')}}).size() == 1, "older or newer local build must synchronize");
        check(plan({target}, {{L"mods/demo.jar", {"demo"}, hash}, {L"mods/client.jar", {"client"}, "extra"}}).empty(), "exact target and client extras must be kept");
        check(plan({}, {{L"mods/removed.jar", {"removed"}, "extra"}}).empty(), "server absent mod must be kept");
        auto duplicate = plan({target}, {{L"mods/demo.jar", {"demo"}, hash}, {L"mods/demo-old.jar", {"demo"}, "old"}});
        check(duplicate.size() == 1 && duplicate[0].old.size() == 2, "duplicate versions must be replaced together");
        rejects([&] { plan({target}, {{L"mods/merged.jar", {"demo", "unrelated"}, "old"}}); });
        rejects([&] { plan({target}, {{L"mods/demo-new.jar", {"unrelated"}, "old"}}); });
        Json manifest = {{"files", Json::array({{{"path", "mods/demo.jar"}, {"size", 100u}, {"sha256", hash}, {"mods", {{"demo", "1"}}}}})}};
        check(targets(manifest).size() == 1, "valid manifest");
        for (const auto& name : {"mods/../bad.jar", "mods/sub/bad.jar", "mods/CON.jar", "mods/x:bad.jar", "config/x.jar"}) {
            auto invalid = manifest; invalid["files"][0]["path"] = name; rejects([&] { targets(invalid); });
        }
        check(sha256({'a','b','c'}) == "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", "SHA256 vector");
        wchar_t temp[MAX_PATH]{}; GetTempPathW(MAX_PATH, temp);
        fs::path game = fs::path(temp) / (L"gtnh-sync-test-" + std::to_wstring(GetCurrentProcessId()));
        fs::create_directories(game / L"mods"); fs::create_directories(game / L".gtnh-mod-sync" / L"stage");
        auto bundleGame = game / L"bundle"; fs::create_directories(bundleGame / L"mods");
        auto bundlePath = bundleGame / L"mods/renamed-composite.jar";
        Json bundleMetadata = Json::array({{{"modid", "unimixins"}},
            {{"modid", "unimixins-mixin"}, {"parent", "unimixins"}},
            {{"modid", "gasstation"}, {"parent", "unimixins"}},
            {{"modid", "gasmix"}, {"parent", "unimixins"}}});
        const std::string allCore = "io.github.legacymoddingmc.unimixins.all.AllCore";
        // Folded manifest attributes must be read just like the Java JAR parser.
        writeJar(bundlePath, bundleMetadata, "io.github.legacymoddingmc.unimixins.all.\r\n AllCore");
        auto bundles = inventory(bundleGame);
        check(bundles[0].unimixinsBundle && bundles[0].retiredBundleIds == std::set<std::string>{"gasstation", "gasmix"}, "verified retired bundle members");
        Target newBundle{"new-composite.jar", {"unimixins", "unimixins-mixin"}, hash, 100};
        auto bundleChanges = plan({newBundle}, bundles);
        check(bundleChanges.size() == 1 && bundleChanges[0].old == std::vector<fs::path>{bundlePath}, "retired UniMixins children allow whole JAR replacement");
        Target splitModule{"split.jar", {"unimixins-mixin"}, hash, 100};
        rejects([&] { plan({splitModule}, bundles); });
        auto unrelatedMetadata = bundleMetadata;
        unrelatedMetadata.push_back({{"modid", "personalmod"}, {"parent", "unimixins"}});
        writeJar(bundlePath, unrelatedMetadata, allCore);
        rejects([&] { plan({newBundle}, inventory(bundleGame)); });
        writeJar(bundlePath, bundleMetadata, "different.core.Plugin");
        rejects([&] { plan({newBundle}, inventory(bundleGame)); });
        auto noParent = bundleMetadata; noParent[2].erase("parent");
        writeJar(bundlePath, noParent, allCore);
        rejects([&] { plan({newBundle}, inventory(bundleGame)); });
        // A separate GasStation JAR is an extra mod, never a retired bundle child.
        writeJar(bundlePath, Json::array({{{"modid", "gasstation"}}}), "different.core.Plugin");
        auto separate = inventory(bundleGame);
        auto keepSeparate = plan({newBundle}, separate);
        check(keepSeparate.size() == 1 && keepSeparate[0].old.empty(), "standalone GasStation must be kept");
        auto work = game / L".gtnh-mod-sync";
        auto hashFixture = work / L"stage/hash-test";
        std::ofstream(hashFixture, std::ios::binary) << "abc";
        auto blocker = CreateFileW(hashFixture.c_str(), GENERIC_READ, 0, nullptr, OPEN_EXISTING, FILE_ATTRIBUTE_NORMAL, nullptr);
        check(blocker != INVALID_HANDLE_VALUE, "hash fixture lock");
        auto delayedHash = std::async(std::launch::async, [&] { return hashFile(hashFixture); });
        auto waiting = delayedHash.wait_for(std::chrono::milliseconds(250));
        CloseHandle(blocker);
        check(waiting == std::future_status::timeout, "hash must wait for a transient file lock");
        check(delayedHash.get() == sha256({'a', 'b', 'c'}), "hash retries after lock release");
        bool missingExplained = false;
        try { hashFile(work / L"stage/missing-jar"); }
        catch (const std::exception& error) {
            std::string message = error.what();
            missingExplained = message.find("missing-jar") != std::string::npos && message.find("Windows error 2") != std::string::npos;
        }
        check(missingExplained, "hash errors must identify the path and Windows reason");
        std::vector<std::string> warnings;
        auto warningLog = [&](const std::string& message) { warnings.push_back(message); };
        for (DWORD code : {ERROR_VIRUS_INFECTED, ERROR_VIRUS_DELETED}) {
            FileError blocked("Cannot hash JAR", hashFixture, code);
            check(skipAntivirusBlock(work, blocked, "blocked.jar", warningLog), "confirmed antivirus blocking skips one mod");
            check(warnings[1].find("Skipping blocked.jar") != std::string::npos
                && warnings[1].find("continuing updates for other mods") != std::string::npos, "antivirus warning must identify the skipped mod and continuation");
            warnings.clear();
            std::ofstream(work / L"transaction.json") << "pending rollback";
            check(!skipAntivirusBlock(work, blocked, "blocked.jar", warningLog), "unresolved transaction prevents skipping after antivirus blocking");
            check(warnings.empty(), "failed rollback must not report launch allowed");
            fs::remove(work / L"transaction.json");
        }
        for (DWORD code : {ERROR_FILE_NOT_FOUND, ERROR_ACCESS_DENIED, ERROR_SHARING_VIOLATION, ERROR_LOCK_VIOLATION})
            check(!skipAntivirusBlock(work, FileError("Cannot hash JAR", hashFixture, code), "blocked.jar", warningLog), "ordinary file failures must still stop launch");
        check(warnings.empty(), "ordinary file failures must not become antivirus warnings");
        auto cacheWork = game / L"cache"; fs::create_directories(cacheWork);
        const std::string cacheAddress = "http://example.test:21134";
        Target otherTarget{"other.jar", {"other"}, std::string(64, 'b'), 100};
        AntivirusCache cache(cacheWork, cacheAddress, warningLog);
        check(!cache.remember(target, ERROR_ACCESS_DENIED) && !cache.contains(target), "ordinary file failures must never populate antivirus cache");
        check(cache.remember(target, ERROR_VIRUS_INFECTED), "225 persists an antivirus block");
        AntivirusCache reloaded(cacheWork, "HTTP://EXAMPLE.TEST:21134/", warningLog);
        check(reloaded.contains(target), "block survives restart and equivalent server URL spelling");
        auto renamed = target; renamed.name = "renamed.jar";
        check(reloaded.contains(renamed), "same blocked content is skipped even after rename");
        auto changed = target; changed.hash = otherTarget.hash;
        check(!reloaded.contains(changed), "new server digest must be retried");
        AntivirusCache differentServer(cacheWork, "http://different.test:21134", warningLog);
        check(!differentServer.contains(target), "cache cannot suppress another server's download");
        check(reloaded.remember(otherTarget, ERROR_VIRUS_DELETED), "226 persists an antivirus block");
        reloaded.forget(target);
        AntivirusCache restored(cacheWork, cacheAddress, warningLog);
        check(!restored.contains(target) && restored.contains(otherTarget), "verified manual restore removes only its own cache entry");
        restored.clear();
        check(!AntivirusCache(cacheWork, cacheAddress, warningLog).contains(otherTarget), "explicit retry clears persisted blocks");
        Json previous = {{"server", cacheAddress}, {"payloadHash", "signed-payload"}, {"skippedMods", Json::array({target.name})}};
        restored.importPrevious(previous, "different-payload", {target});
        check(!restored.contains(target), "old skip names cannot migrate to a different signed payload");
        restored.importPrevious(previous, "signed-payload", {target});
        check(AntivirusCache(cacheWork, cacheAddress, warningLog).contains(target), "0.1.5 skip result migrates without another download");
        restored.clear(); previous["antivirusCacheVersion"] = 1;
        restored.importPrevious(previous, "signed-payload", {target});
        check(!restored.contains(target), "cleared cache must not be repopulated from current-version partial state");
        std::ofstream(cacheWork / L"antivirus-cache.json", std::ios::trunc) << "{invalid";
        AntivirusCache malformed(cacheWork, cacheAddress, warningLog);
        check(!malformed.contains(target), "corrupt cache must not invent ignored mods");
        check(malformed.remember(target, ERROR_VIRUS_INFECTED), "new block replaces corrupt cache");
        check(AntivirusCache(cacheWork, cacheAddress, warningLog).contains(target), "repaired cache is readable on next launch");
        std::ofstream(game / L"mods/old.jar") << "old"; std::ofstream(work / L"stage/0") << "new";
        Target replacement{"new.jar", {"demo"}, hashFile(work / L"stage/0"), 3};
        apply(game, work, {{replacement, {game / L"mods/old.jar"}}});
        check(fs::exists(game / L"mods/new.jar") && !fs::exists(game / L"mods/old.jar"), "transaction replacement");
        check(fs::exists(work / L"backup/0"), "backup retained");
        std::ofstream(work / L"stage/0") << "next";
        std::ofstream(work / L"transaction.json") << Json({{"operations", Json::array({{{"index", 0}, {"name", "new.jar"},
            {"sha256", replacement.hash}, {"old", Json::array({{{"path", "mods/old.jar"}, {"backup", 0}}})}}})}}).dump();
        fs::remove(work / L"stage/0"); recover(game, work);
        check(fs::exists(game / L"mods/old.jar") && !fs::exists(game / L"mods/new.jar"), "interrupted transaction recovery");
        // Simulate recovery being killed after the new file was moved back to stage and an
        // original with the same destination name was restored, before journal deletion.
        std::ofstream(game / L"mods/new.jar") << "original";
        std::ofstream(work / L"transaction.json") << Json({{"operations", Json::array({{{"index", 0}, {"name", "new.jar"},
            {"sha256", replacement.hash}, {"old", Json::array({{{"path", "mods/new.jar"}, {"backup", 1}}})}}})}}).dump();
        recover(game, work);
        check(hashFile(game / L"mods/new.jar") == sha256({'o','r','i','g','i','n','a','l'}), "recovery itself must be resumable");
        // Skipping the middle download must keep each remaining JAR tied to its original stage index.
        auto sparseGame = game / L"sparse"; auto sparseWork = sparseGame / L".gtnh-mod-sync";
        fs::create_directories(sparseGame / L"mods"); fs::create_directories(sparseWork / L"stage");
        std::ofstream(sparseGame / L"mods/first-old.jar") << "old-first";
        std::ofstream(sparseGame / L"mods/blocked-old.jar") << "old-blocked";
        std::ofstream(sparseGame / L"mods/last-old.jar") << "old-last";
        std::ofstream(sparseWork / L"stage/0") << "new-first";
        std::ofstream(sparseWork / L"stage/1") << "blocked-content-must-not-install";
        std::ofstream(sparseWork / L"stage/2") << "new-last";
        Change first{{"first.jar", {"first"}, hashFile(sparseWork / L"stage/0"), 9}, {sparseGame / L"mods/first-old.jar"}, 0};
        Change last{{"last.jar", {"last"}, hashFile(sparseWork / L"stage/2"), 8}, {sparseGame / L"mods/last-old.jar"}, 2};
        apply(sparseGame, sparseWork, {first, last});
        check(hashFile(sparseGame / L"mods/first.jar") == first.target.hash
            && hashFile(sparseGame / L"mods/last.jar") == last.target.hash, "unblocked mods on both sides install from the correct stage files");
        check(hashFile(sparseGame / L"mods/blocked-old.jar") == sha256({'o','l','d','-','b','l','o','c','k','e','d'}), "skipped mod retains its old JAR");
        check(fs::exists(sparseWork / L"stage/1"), "skipped stage is not installed");
        std::ofstream(sparseWork / L"stage/0") << "next-first";
        std::ofstream(sparseWork / L"stage/2") << "next-last";
        first.old = {sparseGame / L"mods/first.jar"}; first.target.hash = hashFile(sparseWork / L"stage/0");
        last.old = {sparseGame / L"mods/last.jar"}; last.target.hash = hashFile(sparseWork / L"stage/2");
        auto lastLock = CreateFileW((sparseGame / L"mods/last.jar").c_str(), GENERIC_READ, FILE_SHARE_READ, nullptr, OPEN_EXISTING, FILE_ATTRIBUTE_NORMAL, nullptr);
        check(lastLock != INVALID_HANDLE_VALUE, "late installation failure fixture");
        bool lateFailureNamed = false;
        try { apply(sparseGame, sparseWork, {first, last}); }
        catch (const FileError& error) { lateFailureNamed = error.modName == "last.jar" && error.code == ERROR_SHARING_VIOLATION; }
        CloseHandle(lastLock);
        check(lateFailureNamed, "late installation failure identifies the affected mod after rollback");
        check(hashFile(sparseGame / L"mods/first.jar") == sha256({'n','e','w','-','f','i','r','s','t'})
            && hashFile(sparseGame / L"mods/last.jar") == sha256({'n','e','w','-','l','a','s','t'}), "sparse installation failure restores all original files");
        check(!fs::exists(sparseWork / L"transaction.json"), "rollback completes before retrying unblocked mods");
        apply(sparseGame, sparseWork, {first});
        check(hashFile(sparseGame / L"mods/first.jar") == first.target.hash, "remaining update succeeds after rollback and removal of failed mod");
        auto hashGame = game / L"hash-stage"; auto hashWork = hashGame / L".gtnh-mod-sync";
        fs::create_directories(hashGame / L"mods"); fs::create_directories(hashWork / L"stage");
        std::ofstream(hashGame / L"mods/first-old.jar") << "old-first";
        std::ofstream(hashGame / L"mods/last-old.jar") << "old-last";
        std::ofstream(hashWork / L"stage/0") << "blocked-leftover";
        first = {{"first.jar", {"first"}, sha256({'n','e','w','-','f','i','r','s','t'}), 9}, {hashGame / L"mods/first-old.jar"}, 0, true};
        last = {{"last.jar", {"last"}, sha256({'n','e','w','-','l','a','s','t'}), 8}, {hashGame / L"mods/last-old.jar"}, 1, true};
        std::ofstream(hashWork / L"stage" / wide(first.target.hash)) << "new-first";
        std::ofstream(hashWork / L"stage" / wide(last.target.hash)) << "new-last";
        auto leftoverLock = CreateFileW((hashWork / L"stage/0").c_str(), GENERIC_READ, 0, nullptr, OPEN_EXISTING, FILE_ATTRIBUTE_NORMAL, nullptr);
        check(leftoverLock != INVALID_HANDLE_VALUE, "unreadable legacy stage fixture");
        try { apply(hashGame, hashWork, {first, last}); }
        catch (...) { CloseHandle(leftoverLock); throw; }
        CloseHandle(leftoverLock);
        check(hashFile(hashWork / L"stage/0") == sha256({'b','l','o','c','k','e','d','-','l','e','f','t','o','v','e','r'}),
            "content-addressed staging cannot touch a blocked legacy slot belonging to another mod");
        first.old = {hashGame / L"mods/first.jar"}; first.target.hash = sha256({'n','e','x','t','-','f','i','r','s','t'});
        last.old = {hashGame / L"mods/last.jar"}; last.target.hash = sha256({'n','e','x','t','-','l','a','s','t'});
        std::ofstream(hashWork / L"stage" / wide(first.target.hash)) << "next-first";
        std::ofstream(hashWork / L"stage" / wide(last.target.hash)) << "next-last";
        lastLock = CreateFileW((hashGame / L"mods/last.jar").c_str(), GENERIC_READ, FILE_SHARE_READ, nullptr, OPEN_EXISTING, FILE_ATTRIBUTE_NORMAL, nullptr);
        check(lastLock != INVALID_HANDLE_VALUE, "content-addressed rollback fixture");
        rejects([&] { apply(hashGame, hashWork, {first, last}); });
        CloseHandle(lastLock);
        check(hashFile(hashGame / L"mods/first.jar") == sha256({'n','e','w','-','f','i','r','s','t'})
            && hashFile(hashGame / L"mods/last.jar") == sha256({'n','e','w','-','l','a','s','t'}), "content-addressed journal restores all originals after late failure");
        check(fs::exists(hashWork / L"stage" / wide(first.target.hash)) && !fs::exists(hashWork / L"transaction.json"),
            "content-addressed recovery returns installed files to their own digest paths");
        apply(hashGame, hashWork, {first});
        check(hashFile(hashGame / L"mods/first.jar") == first.target.hash, "content-addressed stage remains usable after rollback");
        fs::remove_all(game);
        std::cout << "Sync identity, preservation, path safety, hash, transaction and recovery checks passed\n"; return 0;
    } catch (const std::exception& error) { std::cerr << error.what() << '\n'; return 1; }
}
