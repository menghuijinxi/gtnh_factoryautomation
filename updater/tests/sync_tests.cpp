#include "sync.hpp"
#include <iostream>
#include <fstream>
#include <stdexcept>

using namespace syncmod;
void check(bool value, const char* message) { if (!value) throw std::runtime_error(message); }
template<class Action> void rejects(Action action) { bool rejected = false; try { action(); } catch (...) { rejected = true; } check(rejected, "expected rejection"); }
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
        auto work = game / L".gtnh-mod-sync";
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
        fs::remove_all(game);
        std::cout << "Sync identity, preservation, path safety, hash, transaction and recovery checks passed\n"; return 0;
    } catch (const std::exception& error) { std::cerr << error.what() << '\n'; return 1; }
}
