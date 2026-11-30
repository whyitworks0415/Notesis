#include "notesis/workspace.hpp"

#ifdef _WIN32
#include <windows.h>
#include <shellapi.h>
#include <cstring>
#include <string>
#include <vector>

namespace {

constexpr int ID_EDIT_INVITE = 100;
constexpr int ID_EDIT_ROOM = 101;
constexpr int ID_EDIT_PASS = 102;
constexpr int ID_EDIT_PEER = 103;
constexpr int ID_BTN_SYNC = 104;
constexpr int ID_BTN_INVITE = 105;
constexpr int ID_BTN_WEBAPP = 106;
constexpr int ID_BTN_CONNECT_CODE = 107;
constexpr int ID_BTN_MODE = 108;
constexpr int ID_LIST_NOTES = 201;
constexpr int ID_EDIT_NOTE_TITLE = 202;
constexpr int ID_EDIT_NOTE_BODY = 203;
constexpr int ID_BTN_NOTE_SAVE = 204;
constexpr int ID_BTN_NOTE_NEW = 205;
constexpr int ID_LIST_TODOS = 301;
constexpr int ID_EDIT_TODO = 302;
constexpr int ID_BTN_TODO_ADD = 303;
constexpr int ID_BTN_TODO_TOGGLE = 304;
constexpr int ID_BTN_TODO_DEL = 305;
constexpr int ID_STATUS_TEXT = 401;
constexpr UINT WM_SYNC_REFRESH = WM_USER + 42;

struct AppState {
    notesis::SharedWorkspaceCrdt workspace{"pc-cpp-win", "notesis-pc-workspace.json"};
    std::unique_ptr<notesis::LocalSyncServer> server;
    std::vector<notesis::SharedNoteItem> shownNotes;
    std::vector<notesis::SharedTodoItem> shownTodos;
    std::string selectedNoteId;

    bool buildCodeUnlocked = false;
    bool expertMode = false;

    HWND hInvite{}, hRoomLabel{}, hRoom{}, hPassLabel{}, hPass{}, hPeerLabel{}, hPeer{}, hWebBtn{}, hModeBtn{}, hStatus{};
    HWND hNotesList{}, hNoteTitle{}, hNoteBody{};
    HWND hTodoList{}, hTodoInput{};
};

AppState* g_app = nullptr;

std::string getText(HWND h) {
    int len = GetWindowTextLengthA(h);
    if (len <= 0) return "";
    std::string s(static_cast<size_t>(len), '\0');
    GetWindowTextA(h, &s[0], len + 1);
    return s;
}

void setStatus(const std::string& msg) {
    if (g_app && g_app->hStatus) SetWindowTextA(g_app->hStatus, msg.c_str());
}

void applyModeVisibility() {
    if (!g_app) return;
    int show = g_app->expertMode ? SW_SHOW : SW_HIDE;
    ShowWindow(g_app->hRoomLabel, show);
    ShowWindow(g_app->hRoom, show);
    ShowWindow(g_app->hPassLabel, show);
    ShowWindow(g_app->hPass, show);
    ShowWindow(g_app->hPeerLabel, show);
    ShowWindow(g_app->hPeer, show);
    ShowWindow(g_app->hWebBtn, show);
    if (g_app->hModeBtn) {
        const char* label = g_app->expertMode ? "Mode: Expert" : (g_app->buildCodeUnlocked ? "Mode: Easy" : "Build Code");
        SetWindowTextA(g_app->hModeBtn, label);
    }
}

void refreshLists() {
    if (!g_app) return;
    g_app->shownNotes = g_app->workspace.liveNotes();
    SendMessageA(g_app->hNotesList, LB_RESETCONTENT, 0, 0);
    for (const auto& n : g_app->shownNotes) {
        SendMessageA(g_app->hNotesList, LB_ADDSTRING, 0, reinterpret_cast<LPARAM>(n.title.c_str()));
    }
    g_app->shownTodos = g_app->workspace.liveTodos();
    SendMessageA(g_app->hTodoList, LB_RESETCONTENT, 0, 0);
    for (const auto& t : g_app->shownTodos) {
        std::string label = (t.done ? "[x] " : "[ ] ") + t.text;
        SendMessageA(g_app->hTodoList, LB_ADDSTRING, 0, reinterpret_cast<LPARAM>(label.c_str()));
    }
}

void syncWithPeerHostPort(const std::string& peer) {
    auto colon = peer.find(':');
    std::string host = colon == std::string::npos ? peer : peer.substr(0, colon);
    int port = colon == std::string::npos ? 47895 : std::atoi(peer.substr(colon + 1).c_str());
    bool ok = notesis::syncWithHttpPeer(host, port, g_app->workspace);
    refreshLists();
    setStatus(ok ? ("Synced with " + peer) : ("Ready locally (could not reach " + peer + ")"));
}

LRESULT CALLBACK WndProc(HWND hwnd, UINT msg, WPARAM wParam, LPARAM lParam) {
    switch (msg) {
        case WM_CREATE: {
            HFONT font = static_cast<HFONT>(GetStockObject(DEFAULT_GUI_FONT));
            auto mk = [&](const char* cls, const char* txt, DWORD style, int x, int y, int w, int h, int id) {
                HWND ctl = CreateWindowExA(0, cls, txt, WS_CHILD | WS_VISIBLE | style, x, y, w, h, hwnd, reinterpret_cast<HMENU>(static_cast<intptr_t>(id)), nullptr, nullptr);
                SendMessageA(ctl, WM_SETFONT, reinterpret_cast<WPARAM>(font), TRUE);
                return ctl;
            };

            // Row 1 (Easy mode default): Invite code box + Connect + Copy Code + Sync + Mode toggle
            mk("STATIC", "Invite / Code:", 0, 12, 14, 78, 20, 0);
            g_app->hInvite = mk("EDIT", "", WS_BORDER | ES_AUTOHSCROLL, 94, 10, 340, 24, ID_EDIT_INVITE);
            mk("BUTTON", "Connect", BS_PUSHBUTTON, 442, 9, 86, 26, ID_BTN_CONNECT_CODE);
            mk("BUTTON", "Copy Invite", BS_PUSHBUTTON, 534, 9, 100, 26, ID_BTN_INVITE);
            mk("BUTTON", "Sync Now", BS_PUSHBUTTON, 640, 9, 96, 26, ID_BTN_SYNC);
            g_app->hModeBtn = mk("BUTTON", "Build Code", BS_PUSHBUTTON, 742, 9, 114, 26, ID_BTN_MODE);

            // Row 2 (Expert mode only, hidden by default)
            g_app->hRoomLabel = mk("STATIC", "Room:", 0, 12, 44, 42, 20, 0);
            g_app->hRoom = mk("EDIT", "notesis-home", WS_BORDER | ES_AUTOHSCROLL, 56, 40, 140, 24, ID_EDIT_ROOM);
            g_app->hPassLabel = mk("STATIC", "Pass:", 0, 206, 44, 38, 20, 0);
            g_app->hPass = mk("EDIT", "sync-pass", WS_BORDER | ES_AUTOHSCROLL, 246, 40, 130, 24, ID_EDIT_PASS);
            g_app->hPeerLabel = mk("STATIC", "Peer IP:Port:", 0, 386, 44, 78, 20, 0);
            g_app->hPeer = mk("EDIT", "127.0.0.1:47896", WS_BORDER | ES_AUTOHSCROLL, 468, 40, 200, 24, ID_EDIT_PEER);
            g_app->hWebBtn = mk("BUTTON", "Open Web App", BS_PUSHBUTTON, 678, 39, 178, 26, ID_BTN_WEBAPP);

            // Left: Shared Notes
            mk("STATIC", "Shared Notes", 0, 12, 74, 420, 20, 0);
            g_app->hNotesList = mk("LISTBOX", "", WS_BORDER | WS_VSCROLL | LBS_NOTIFY, 12, 96, 210, 360, ID_LIST_NOTES);
            g_app->hNoteTitle = mk("EDIT", "", WS_BORDER | ES_AUTOHSCROLL, 230, 96, 290, 24, ID_EDIT_NOTE_TITLE);
            g_app->hNoteBody = mk("EDIT", "", WS_BORDER | WS_VSCROLL | ES_MULTILINE | ES_AUTOVSCROLL | ES_WANTRETURN, 230, 126, 290, 294, ID_EDIT_NOTE_BODY);
            mk("BUTTON", "+ New Note", BS_PUSHBUTTON, 230, 428, 110, 28, ID_BTN_NOTE_NEW);
            mk("BUTTON", "Save", BS_PUSHBUTTON, 348, 428, 172, 28, ID_BTN_NOTE_SAVE);

            // Right: Shared Todo
            mk("STATIC", "Shared Todo", 0, 536, 74, 320, 20, 0);
            g_app->hTodoInput = mk("EDIT", "", WS_BORDER | ES_AUTOHSCROLL, 536, 96, 236, 24, ID_EDIT_TODO);
            mk("BUTTON", "+ Add", BS_PUSHBUTTON, 778, 95, 78, 26, ID_BTN_TODO_ADD);
            g_app->hTodoList = mk("LISTBOX", "", WS_BORDER | WS_VSCROLL | LBS_NOTIFY, 536, 126, 320, 294, ID_LIST_TODOS);
            mk("BUTTON", "Toggle Done", BS_PUSHBUTTON, 536, 428, 155, 28, ID_BTN_TODO_TOGGLE);
            mk("BUTTON", "Delete Task", BS_PUSHBUTTON, 701, 428, 155, 28, ID_BTN_TODO_DEL);

            g_app->hStatus = mk("STATIC", "Easy mode ready. Click 'Copy Invite' or paste a code to connect.", 0, 12, 468, 844, 22, ID_STATUS_TEXT);

            applyModeVisibility();

            g_app->server = std::make_unique<notesis::LocalSyncServer>(g_app->workspace, "notesis-home", "Notesis PC");
            g_app->server->setOnChange([hwnd]() { PostMessageA(hwnd, WM_SYNC_REFRESH, 0, 0); });
            if (g_app->server->start(47895)) {
                setStatus("Easy mode ready · Click 'Copy Invite' to connect Phone/Tablet, or paste a code and click 'Connect'.");
            }
            refreshLists();
            return 0;
        }
        case WM_SYNC_REFRESH:
            refreshLists();
            return 0;
        case WM_COMMAND: {
            int id = LOWORD(wParam);
            int code = HIWORD(wParam);
            if (id == ID_LIST_NOTES && code == LBN_SELCHANGE) {
                int sel = static_cast<int>(SendMessageA(g_app->hNotesList, LB_GETCURSEL, 0, 0));
                if (sel >= 0 && static_cast<size_t>(sel) < g_app->shownNotes.size()) {
                    const auto& n = g_app->shownNotes[sel];
                    g_app->selectedNoteId = n.id;
                    SetWindowTextA(g_app->hNoteTitle, n.title.c_str());
                    SetWindowTextA(g_app->hNoteBody, n.body.c_str());
                }
            } else if (id == ID_BTN_NOTE_NEW) {
                g_app->selectedNoteId.clear();
                SetWindowTextA(g_app->hNoteTitle, "");
                SetWindowTextA(g_app->hNoteBody, "");
                SetFocus(g_app->hNoteTitle);
            } else if (id == ID_BTN_NOTE_SAVE) {
                auto title = getText(g_app->hNoteTitle);
                auto body = getText(g_app->hNoteBody);
                if (!title.empty()) {
                    auto saved = g_app->workspace.upsertNote(g_app->selectedNoteId, title, body);
                    g_app->selectedNoteId = saved.id;
                    refreshLists();
                    setStatus("Saved shared note: " + saved.title);
                }
            } else if (id == ID_BTN_TODO_ADD) {
                auto txt = getText(g_app->hTodoInput);
                if (!txt.empty()) {
                    g_app->workspace.addTodo(txt, "PC");
                    SetWindowTextA(g_app->hTodoInput, "");
                    refreshLists();
                    setStatus("Added task: " + txt);
                }
            } else if (id == ID_BTN_TODO_TOGGLE) {
                int sel = static_cast<int>(SendMessageA(g_app->hTodoList, LB_GETCURSEL, 0, 0));
                if (sel >= 0 && static_cast<size_t>(sel) < g_app->shownTodos.size()) {
                    g_app->workspace.toggleTodo(g_app->shownTodos[sel].id);
                    refreshLists();
                }
            } else if (id == ID_BTN_TODO_DEL) {
                int sel = static_cast<int>(SendMessageA(g_app->hTodoList, LB_GETCURSEL, 0, 0));
                if (sel >= 0 && static_cast<size_t>(sel) < g_app->shownTodos.size()) {
                    g_app->workspace.deleteTodo(g_app->shownTodos[sel].id);
                    refreshLists();
                }
            } else if (id == ID_BTN_CONNECT_CODE) {
                auto raw = getText(g_app->hInvite);
                auto parsed = notesis::PairingInvite::decode(raw);
                if (!parsed.has_value()) {
                    setStatus("Invalid invite code. Paste a notesis-link:// code from your Tablet or Phone.");
                } else {
                    SetWindowTextA(g_app->hRoom, parsed->roomId.c_str());
                    SetWindowTextA(g_app->hPass, parsed->passphrase.c_str());
                    std::string lan = parsed->lanUrl;
                    auto schemeEnd = lan.find("://");
                    if (schemeEnd != std::string::npos) lan = lan.substr(schemeEnd + 3);
                    auto slash = lan.find('/');
                    if (slash != std::string::npos) lan = lan.substr(0, slash);
                    if (!lan.empty()) {
                        SetWindowTextA(g_app->hPeer, lan.c_str());
                        syncWithPeerHostPort(lan);
                    } else {
                        setStatus("Invite applied (room: " + parsed->roomId + ").");
                    }
                    SetWindowTextA(g_app->hInvite, "");
                }
            } else if (id == ID_BTN_MODE) {
                if (!g_app->buildCodeUnlocked) {
                    auto candidate = getText(g_app->hInvite);
                    if (notesis::verifyBuildCode(candidate)) {
                        g_app->buildCodeUnlocked = true;
                        g_app->expertMode = true;
                        SetWindowTextA(g_app->hInvite, "");
                        applyModeVisibility();
                        setStatus("Build code verified · Expert mode enabled (click button again to switch back to Easy mode).");
                    } else {
                        setStatus("To unlock Expert mode, enter the build code in the top box and click 'Build Code'.");
                    }
                } else {
                    g_app->expertMode = !g_app->expertMode;
                    applyModeVisibility();
                    setStatus(g_app->expertMode ? "Expert mode active (raw Room/Pass/Peer controls visible)." : "Easy mode active.");
                }
            } else if (id == ID_BTN_SYNC) {
                syncWithPeerHostPort(getText(g_app->hPeer));
            } else if (id == ID_BTN_INVITE) {
                notesis::PairingInvite inv;
                inv.roomId = getText(g_app->hRoom);
                inv.passphrase = getText(g_app->hPass);
                inv.hostName = "Notesis PC";
                inv.hostKind = "pc_cpp";
                inv.lanUrl = "http://127.0.0.1:" + std::to_string(g_app->server ? g_app->server->port() : 47895);
                std::string codeStr = inv.encode();
                if (OpenClipboard(hwnd)) {
                    EmptyClipboard();
                    HGLOBAL hMem = GlobalAlloc(GMEM_MOVEABLE, codeStr.size() + 1);
                    if (hMem) {
                        std::memcpy(GlobalLock(hMem), codeStr.c_str(), codeStr.size() + 1);
                        GlobalUnlock(hMem);
                        SetClipboardData(CF_TEXT, hMem);
                    }
                    CloseClipboard();
                }
                setStatus("Invite code copied! Paste it in Notesis on your Tablet, Phone, or Web App.");
            } else if (id == ID_BTN_WEBAPP) {
                ShellExecuteA(hwnd, "open", "http://127.0.0.1:47896", nullptr, nullptr, SW_SHOWNORMAL);
            }
            return 0;
        }
        case WM_DESTROY:
            if (g_app && g_app->server) g_app->server->stop();
            PostQuitMessage(0);
            return 0;
    }
    return DefWindowProcA(hwnd, msg, wParam, lParam);
}

} // namespace

int WINAPI WinMain(HINSTANCE hInst, HINSTANCE, LPSTR, int nShow) {
    AppState state;
    g_app = &state;

    WNDCLASSA wc{};
    wc.lpfnWndProc = WndProc;
    wc.hInstance = hInst;
    wc.lpszClassName = "NotesisPcDesktopWindow";
    wc.hbrBackground = reinterpret_cast<HBRUSH>(COLOR_WINDOW + 1);
    wc.hCursor = LoadCursor(nullptr, IDC_ARROW);
    RegisterClassA(&wc);

    HWND hwnd = CreateWindowExA(
        0, wc.lpszClassName, "Notesis PC",
        WS_OVERLAPPEDWINDOW & ~WS_THICKFRAME & ~WS_MAXIMIZEBOX,
        CW_USEDEFAULT, CW_USEDEFAULT, 886, 540,
        nullptr, nullptr, hInst, nullptr);
    ShowWindow(hwnd, nShow);
    UpdateWindow(hwnd);

    MSG msg{};
    while (GetMessageA(&msg, nullptr, 0, 0) > 0) {
        TranslateMessage(&msg);
        DispatchMessageA(&msg);
    }
    g_app = nullptr;
    return 0;
}
#endif
