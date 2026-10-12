#include "sync.hpp"
#include <shellapi.h>
#include <shlobj.h>
#include <commctrl.h>
#include <fstream>
#include <iostream>
#include <thread>

using namespace syncmod;
namespace {
HWND window = nullptr, serverEdit = nullptr, gameEdit = nullptr, outputEdit = nullptr;
HWND prismEdit = nullptr, instanceEdit = nullptr, checkButton = nullptr, syncButton = nullptr, launchButton = nullptr;
bool busy = false;
constexpr UINT logMessage = WM_APP + 1, doneMessage = WM_APP + 2;
constexpr int idBrowse = 10, idCheck = 11, idSync = 12, idLaunch = 13;
Options initial;
fs::path configFile;
std::wstring quote(const std::wstring& value) {
    std::wstring output = L"\""; unsigned slashes = 0;
    for (auto ch : value) {
        if (ch == L'\\') { ++slashes; continue; }
        if (ch == L'\"') { output.append(slashes * 2 + 1, L'\\'); output += ch; }
        else { output.append(slashes, L'\\'); output += ch; }
        slashes = 0;
    }
    output.append(slashes * 2, L'\\'); output += L'\"'; return output;
}
DWORD process(const fs::path& executable, const std::vector<std::wstring>& args, bool wait, bool inheritStdio = false) {
    std::wstring command = quote(executable.wstring()); for (const auto& arg : args) command += L" " + quote(arg);
    STARTUPINFOW startup{}; startup.cb = sizeof(startup); PROCESS_INFORMATION child{};
    if (inheritStdio) {
        startup.dwFlags = STARTF_USESTDHANDLES;
        startup.hStdInput = GetStdHandle(STD_INPUT_HANDLE);
        startup.hStdOutput = GetStdHandle(STD_OUTPUT_HANDLE);
        startup.hStdError = GetStdHandle(STD_ERROR_HANDLE);
    }
    if (!CreateProcessW(executable.c_str(), command.data(), nullptr, nullptr, inheritStdio ? TRUE : FALSE,
        inheritStdio ? CREATE_SUSPENDED : 0, nullptr, nullptr, &startup, &child))
        throw std::runtime_error("Cannot start process: " + utf8(executable.wstring()));
    HANDLE job = nullptr;
    if (inheritStdio) {
        job = CreateJobObjectW(nullptr, nullptr);
        JOBOBJECT_EXTENDED_LIMIT_INFORMATION limits{};
        limits.BasicLimitInformation.LimitFlags = JOB_OBJECT_LIMIT_KILL_ON_JOB_CLOSE;
        if (!job || !SetInformationJobObject(job, JobObjectExtendedLimitInformation, &limits, sizeof(limits))
            || !AssignProcessToJobObject(job, child.hProcess)) {
            TerminateProcess(child.hProcess, 1); CloseHandle(child.hThread); CloseHandle(child.hProcess);
            if (job) CloseHandle(job);
            throw std::runtime_error("Cannot protect wrapped game process lifetime");
        }
        ResumeThread(child.hThread);
    }
    CloseHandle(child.hThread); DWORD result = 0;
    if (wait) { WaitForSingleObject(child.hProcess, INFINITE); GetExitCodeProcess(child.hProcess, &result); }
    CloseHandle(child.hProcess); if (job) CloseHandle(job); return result;
}
void launch(const Options& options) {
    if (options.prism.empty()) return;
    if (options.instanceId.empty()) throw std::runtime_error("--instance-id is required with --prism");
    process(options.prism, {L"--dir", options.prism.parent_path().wstring(), L"--launch", options.instanceId}, false);
}
fs::path gameDirectory(const fs::path& instance) {
    if (fs::is_directory(instance / L".minecraft")) return instance / L".minecraft";
    if (fs::is_directory(instance / L"minecraft")) return instance / L"minecraft";
    return instance;
}
void detectPrism(Options& options) {
    if (options.game.empty()) return;
    auto instance = options.game.filename() == L".minecraft" || options.game.filename() == L"minecraft" ? options.game.parent_path() : options.game;
    auto prism = instance.parent_path().parent_path() / L"prismlauncher.exe";
    if (options.prism.empty() && fs::is_regular_file(prism)) options.prism = prism;
    if (options.instanceId.empty() && !options.prism.empty()) options.instanceId = instance.filename().wstring();
}
void consoleLog(const std::string& message) {
    auto text = wide(message + "\r\n");
    HANDLE output = GetStdHandle(STD_OUTPUT_HANDLE); DWORD mode = 0, written = 0;
    if (output != INVALID_HANDLE_VALUE && GetConsoleMode(output, &mode)) WriteConsoleW(output, text.data(), static_cast<DWORD>(text.size()), &written, nullptr);
    else if (output && output != INVALID_HANDLE_VALUE) {
        auto bytes = message + "\r\n"; WriteFile(output, bytes.data(), static_cast<DWORD>(bytes.size()), &written, nullptr);
    }
}
void guiLog(const std::string& message) {
    auto* text = new std::wstring(wide(message + "\r\n"));
    if (!PostMessageW(window, logMessage, 0, reinterpret_cast<LPARAM>(text))) delete text;
}
std::wstring text(HWND control) {
    int size = GetWindowTextLengthW(control); std::wstring value(size + 1, L'\0');
    GetWindowTextW(control, value.data(), size + 1); value.resize(size); return value;
}
HWND control(const wchar_t* kind, const wchar_t* caption, DWORD style, int x, int y, int width, int height, int id = 0) {
    auto handle = CreateWindowExW(kind == std::wstring(L"EDIT") ? WS_EX_CLIENTEDGE : 0, kind, caption,
        WS_CHILD | WS_VISIBLE | style, x, y, width, height, window, reinterpret_cast<HMENU>(static_cast<INT_PTR>(id)), nullptr, nullptr);
    SendMessageW(handle, WM_SETFONT, reinterpret_cast<WPARAM>(GetStockObject(DEFAULT_GUI_FONT)), TRUE); return handle;
}
void save(const Options& options) {
    Json config = {{"server", options.server}, {"gameDir", utf8(options.game.wstring())},
        {"prism", utf8(options.prism.wstring())}, {"instanceId", utf8(options.instanceId)}};
    if (!options.fingerprint.empty()) config["fingerprint"] = options.fingerprint;
    auto temporary = configFile; temporary += L".tmp"; safePath(configFile); safePath(temporary);
    std::ofstream out(temporary, std::ios::binary); out << config.dump(2); out.close();
    if (!out.good() || !MoveFileExW(temporary.c_str(), configFile.c_str(), MOVEFILE_REPLACE_EXISTING | MOVEFILE_WRITE_THROUGH))
        throw std::runtime_error("Cannot save updater.json beside the EXE; use a writable directory");
}
LRESULT CALLBACK procedure(HWND hwnd, UINT message, WPARAM wparam, LPARAM lparam) {
    if (message == WM_CREATE) {
        window = hwnd;
        control(L"STATIC", L"服务器 HTTP 地址", 0, 18, 18, 150, 22);
        serverEdit = control(L"EDIT", wide(initial.server).c_str(), ES_AUTOHSCROLL | WS_TABSTOP, 170, 15, 495, 26);
        control(L"STATIC", L"实例或游戏目录", 0, 18, 57, 150, 22);
        gameEdit = control(L"EDIT", initial.game.c_str(), ES_AUTOHSCROLL | WS_TABSTOP, 170, 54, 415, 26);
        control(L"BUTTON", L"选择", WS_TABSTOP, 594, 54, 70, 26, idBrowse);
        control(L"STATIC", L"Prism 程序路径", 0, 18, 96, 150, 22);
        prismEdit = control(L"EDIT", initial.prism.c_str(), ES_AUTOHSCROLL | WS_TABSTOP, 170, 93, 495, 26);
        control(L"STATIC", L"Prism 实例 ID", 0, 18, 135, 150, 22);
        instanceEdit = control(L"EDIT", initial.instanceId.c_str(), ES_AUTOHSCROLL | WS_TABSTOP, 170, 132, 495, 26);
        checkButton = control(L"BUTTON", L"检查差异", WS_TABSTOP, 170, 173, 130, 32, idCheck);
        syncButton = control(L"BUTTON", L"同步共用 mod", WS_TABSTOP, 315, 173, 155, 32, idSync);
        launchButton = control(L"BUTTON", L"同步并启动", WS_TABSTOP, 485, 173, 180, 32, idLaunch);
        outputEdit = control(L"EDIT", L"客户端专用和额外 mod 将保留。\r\n", ES_MULTILINE | ES_READONLY | WS_VSCROLL, 18, 222, 647, 220);
        return 0;
    }
    if (message == WM_COMMAND && LOWORD(wparam) == idBrowse && !busy) {
        BROWSEINFOW info{}; info.hwndOwner = hwnd; info.lpszTitle = L"选择 Prism 实例目录或 .minecraft 游戏目录";
        info.ulFlags = BIF_RETURNONLYFSDIRS | BIF_NEWDIALOGSTYLE;
        auto item = SHBrowseForFolderW(&info); if (item) {
            wchar_t path[MAX_PATH]{}; if (SHGetPathFromIDListW(item, path)) {
                SetWindowTextW(gameEdit, path); Options detected; detected.game = gameDirectory(path); detectPrism(detected);
                if (!detected.prism.empty()) { SetWindowTextW(prismEdit, detected.prism.c_str()); SetWindowTextW(instanceEdit, detected.instanceId.c_str()); }
            } CoTaskMemFree(item);
        } return 0;
    }
    if (message == WM_COMMAND && (LOWORD(wparam) == idCheck || LOWORD(wparam) == idSync || LOWORD(wparam) == idLaunch) && !busy) {
        Options options; options.server = utf8(text(serverEdit)); options.game = gameDirectory(text(gameEdit));
        options.fingerprint = initial.fingerprint; options.check = LOWORD(wparam) == idCheck;
        options.prism = text(prismEdit); options.instanceId = text(instanceEdit);
        bool startGame = LOWORD(wparam) == idLaunch;
        try {
            if (startGame && (!fs::is_regular_file(options.prism) || options.instanceId.empty())) throw std::runtime_error("Set Prism executable and instance ID before launching");
            save(options);
        } catch (const std::exception& error) { guiLog(error.what()); return 0; }
        busy = true; EnableWindow(checkButton, FALSE); EnableWindow(syncButton, FALSE); EnableWindow(launchButton, FALSE);
        std::thread([options, startGame] {
            try { run(options, guiLog); if (startGame) { launch(options); guiLog("Prism launch requested."); } }
            catch (const std::exception& error) { guiLog(std::string("ERROR: ") + error.what()); }
            PostMessageW(window, doneMessage, 0, 0);
        }).detach(); return 0;
    }
    if (message == logMessage) {
        std::unique_ptr<std::wstring> messageText(reinterpret_cast<std::wstring*>(lparam));
        SendMessageW(outputEdit, EM_SETSEL, static_cast<WPARAM>(-1), static_cast<LPARAM>(-1));
        SendMessageW(outputEdit, EM_REPLACESEL, FALSE, reinterpret_cast<LPARAM>(messageText->c_str())); return 0;
    }
    if (message == doneMessage) { busy = false; EnableWindow(checkButton, TRUE); EnableWindow(syncButton, TRUE); EnableWindow(launchButton, TRUE); return 0; }
    if (message == WM_CLOSE && busy) { MessageBoxW(hwnd, L"正在同步，请等待完成后关闭。", L"GTNH Mod Sync", MB_OK); return 0; }
    if (message == WM_DESTROY) { PostQuitMessage(0); return 0; }
    return DefWindowProcW(hwnd, message, wparam, lparam);
}
}
int WINAPI wWinMain(HINSTANCE module, HINSTANCE, PWSTR, int show) {
    int count = 0; auto raw = CommandLineToArgvW(GetCommandLineW(), &count);
    std::vector<std::wstring> args(raw, raw + count); LocalFree(raw);
    bool cli = count > 1 && args[1] != L"--gui";
    HANDLE inherited = GetStdHandle(STD_OUTPUT_HANDLE);
    if (cli) { if (inherited == nullptr || inherited == INVALID_HANDLE_VALUE) AttachConsole(ATTACH_PARENT_PROCESS); }
    try {
        wchar_t executable[MAX_PATH]{}; GetModuleFileNameW(nullptr, executable, MAX_PATH);
        configFile = fs::path(executable).parent_path() / L"updater.json";
        for (size_t i = 1; i + 1 < args.size() && args[i] != L"--"; ++i) if (args[i] == L"--config") configFile = args[i + 1];
        if (fs::exists(configFile)) {
            safePath(configFile); std::ifstream input(configFile); Json config; input >> config;
            initial.server = config.value("server", initial.server);
            initial.game = wide(config.value("gameDir", std::string{})); initial.fingerprint = config.value("fingerprint", std::string{});
            initial.prism = wide(config.value("prism", std::string{})); initial.instanceId = wide(config.value("instanceId", std::string{}));
        }
        bool showKey = false, wrap = false, showInventory = false, launchAfter = false, prelaunch = false;
        size_t commandStart = 0;
        for (size_t i = 1; i < args.size(); ++i) {
            const auto& arg = args[i];
            auto value = [&]() -> std::wstring { if (++i >= args.size()) throw std::runtime_error("Missing argument value"); return args[i]; };
            if (arg == L"--gui") cli = false;
            else if (arg == L"--config") value();
            else if (arg == L"--server") initial.server = utf8(value());
            else if (arg == L"--game-dir") initial.game = value();
            else if (arg == L"--instance") initial.game = gameDirectory(value());
            else if (arg == L"--fingerprint") initial.fingerprint = utf8(value());
            else if (arg == L"--check") initial.check = true;
            else if (arg == L"--sync") initial.check = false;
            else if (arg == L"--prelaunch") { initial.check = false; prelaunch = true; }
            else if (arg == L"--retry-blocked") initial.retryBlocked = true;
            else if (arg == L"--show-key") showKey = true;
            else if (arg == L"--inventory") showInventory = true;
            else if (arg == L"--prism") { initial.prism = value(); launchAfter = true; }
            else if (arg == L"--launch") launchAfter = true;
            else if (arg == L"--instance-id") initial.instanceId = value();
            else if (arg == L"--wrap") wrap = true;
            else if (arg == L"--" && wrap) { commandStart = i + 1; break; }
            else if (arg == L"--help") {
                consoleLog("GTNH Mod Sync 0.1.6 (Windows x64, static C++ runtime)\n"
                    "--sync|--check --server http://host:port --instance PATH\n"
                    "--fingerprint SHA256 (optional strict publisher identity check)\n"
                    "--config PATH (defaults to updater.json beside EXE)\n"
                    "--prism PATH --instance-id ID (launch after successful sync)\n"
                    "--prelaunch (sync only; Prism continues launch, even if config contains prism)\n"
                    "--retry-blocked (clear this server's antivirus cache and retry blocked mods)\n"
                    "--show-key (displays untrusted network key; verify with server operator)\n"
                    "--inventory --instance PATH (read-only JSON JAR identities and hashes)\n"
                    "--wrap --instance PATH -- JAVA [ARGS...] (Prism game lifetime lock)\n"
                    "No arguments / --gui: native synchronization window"); return 0;
            } else throw std::runtime_error("Unknown argument: " + utf8(arg));
        }
        if (!cli) detectPrism(initial);
        if (showKey) { consoleLog("UNTRUSTED network key: verify against server console before using.");
            consoleLog(fetchText(initial.server, "/updates/v1/key")); return 0; }
        if (showInventory) {
            if (initial.game.empty()) throw std::runtime_error("Inventory requires --instance or --game-dir");
            Json result = Json::array();
            for (const auto& jar : inventory(initial.game)) result.push_back({{"path", utf8(jar.path.wstring())}, {"ids", jar.ids}, {"sha256", jar.hash}});
            consoleLog(result.dump()); return 0;
        }
        if (wrap) {
            if (initial.game.empty() || !commandStart || commandStart >= args.size()) throw std::runtime_error("Wrapper requires --instance PATH -- JAVA [ARGS]");
            auto work = fs::absolute(initial.game) / L".gtnh-mod-sync"; safePath(work); fs::create_directories(work);
            HANDLE lock = CreateFileW((work / L"sync.lock").c_str(), GENERIC_READ | GENERIC_WRITE, 0, nullptr, OPEN_ALWAYS, FILE_ATTRIBUTE_NORMAL, nullptr);
            if (lock == INVALID_HANDLE_VALUE) throw std::runtime_error("Instance is already updating or running");
            HANDLE running = CreateFileW((work / L"game.running").c_str(), GENERIC_READ | GENERIC_WRITE, 0, nullptr, OPEN_ALWAYS, FILE_ATTRIBUTE_NORMAL, nullptr);
            if (running == INVALID_HANDLE_VALUE) { CloseHandle(lock); throw std::runtime_error("Cannot acquire game lock"); }
            if (fs::exists(work / L"transaction.json")) { CloseHandle(running); CloseHandle(lock); throw std::runtime_error("Interrupted update requires recovery before game launch"); }
            auto exit = process(args[commandStart], {args.begin() + commandStart + 1, args.end()}, true, true);
            CloseHandle(running); CloseHandle(lock); return static_cast<int>(exit);
        }
        if (cli) {
            if (launchAfter && !prelaunch && (initial.prism.empty() || initial.instanceId.empty())) throw std::runtime_error("Launch requires Prism path and instance ID");
            run(initial, consoleLog); if (!initial.check && launchAfter && !prelaunch) launch(initial); return 0;
        }
        CoInitializeEx(nullptr, COINIT_APARTMENTTHREADED);
        WNDCLASSW cls{}; cls.lpfnWndProc = procedure; cls.hInstance = module; cls.lpszClassName = L"GTNHModSync";
        cls.hCursor = LoadCursorW(nullptr, IDC_ARROW); cls.hbrBackground = reinterpret_cast<HBRUSH>(COLOR_BTNFACE + 1); RegisterClassW(&cls);
        window = CreateWindowExW(0, cls.lpszClassName, L"GTNH 共用 mod 同步 0.1.6", WS_OVERLAPPED | WS_CAPTION | WS_SYSMENU | WS_MINIMIZEBOX,
            CW_USEDEFAULT, CW_USEDEFAULT, 703, 495, nullptr, nullptr, module, nullptr);
        if (!window) throw std::runtime_error("Cannot create updater window");
        ShowWindow(window, show); MSG message{};
        while (GetMessageW(&message, nullptr, 0, 0) > 0) { if (!IsDialogMessageW(window, &message)) { TranslateMessage(&message); DispatchMessageW(&message); } }
        CoUninitialize(); return 0;
    } catch (const std::exception& error) {
        if (cli) consoleLog(std::string("ERROR: ") + error.what()); else MessageBoxW(nullptr, wide(error.what()).c_str(), L"GTNH Mod Sync", MB_OK | MB_ICONERROR);
        return 1;
    }
}
