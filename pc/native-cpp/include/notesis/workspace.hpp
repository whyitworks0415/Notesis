#pragma once

#include <atomic>
#include <cstdint>
#include <functional>
#include <map>
#include <mutex>
#include <optional>
#include <string>
#include <thread>
#include <vector>

namespace notesis {

struct HlcTimestamp {
    int64_t wall = 0;
    int32_t counter = 0;
    std::string actor;

    bool operator<(const HlcTimestamp& o) const;
    bool operator>(const HlcTimestamp& o) const;
    bool operator==(const HlcTimestamp& o) const;
    bool operator>=(const HlcTimestamp& o) const;
};

class HlcClock {
public:
    explicit HlcClock(std::string actorId);
    HlcTimestamp tick(int64_t nowMs = 0);
    HlcTimestamp receive(const HlcTimestamp& remote, int64_t nowMs = 0);
    const std::string& actor() const { return actor_; }

private:
    std::string actor_;
    int64_t wall_ = 0;
    int32_t counter_ = 0;
    std::mutex mu_;
};

struct SharedTodoItem {
    std::string id;
    std::string text;
    bool done = false;
    std::string assignee;
    std::string dueDate;
    bool deleted = false;
    HlcTimestamp hlc;
};

struct SharedNoteItem {
    std::string id;
    std::string title;
    std::string body;
    std::vector<std::string> tags;
    bool deleted = false;
    HlcTimestamp hlc;
};

struct PairingInvite {
    std::string roomId;
    std::string passphrase;
    std::string hostName;
    std::string hostKind = "pc_cpp";
    std::string lanUrl;
    std::string relayUrl;

    std::string encode() const;
    static std::optional<PairingInvite> decode(const std::string& code);
};

// Pure C++17 SHA-256 + Base64URL helpers matching Android CollabCrypto & JS WebApp.
std::string sha256Hex(const std::string& input);
std::string deriveRoomKeyHex(const std::string& roomId, const std::string& passphrase);
std::string base64UrlEncode(const std::string& raw);
std::string base64UrlDecode(const std::string& b64);
int64_t currentTimeMs();
std::string generateId(const std::string& prefix);
std::string jsonEscape(const std::string& s);

/**
 * Thread-safe HLC-based LWW CRDT store for Shared Notes & Shared Todos.
 * Interoperable JSON wire format with Android DeviceSync.kt & pc/webapp.
 */
class SharedWorkspaceCrdt {
public:
    explicit SharedWorkspaceCrdt(std::string actorId, std::string storagePath = "");

    SharedTodoItem addTodo(const std::string& text, const std::string& assignee = "", int64_t nowMs = 0);
    std::optional<SharedTodoItem> toggleTodo(const std::string& id, int64_t nowMs = 0);
    std::optional<SharedTodoItem> deleteTodo(const std::string& id, int64_t nowMs = 0);

    SharedNoteItem upsertNote(const std::string& id, const std::string& title, const std::string& body, int64_t nowMs = 0);
    std::optional<SharedNoteItem> deleteNote(const std::string& id, int64_t nowMs = 0);

    bool mergeTodo(const SharedTodoItem& remote, int64_t nowMs = 0);
    bool mergeNote(const SharedNoteItem& remote, int64_t nowMs = 0);
    int mergeStateJson(const std::string& json, int64_t nowMs = 0);

    std::vector<SharedTodoItem> liveTodos() const;
    std::vector<SharedNoteItem> liveNotes() const;
    std::string exportStateJson() const;

    bool saveToDisk() const;
    bool loadFromDisk();

private:
    std::string storagePath_;
    mutable std::mutex mu_;
    mutable HlcClock clock_;
    std::map<std::string, SharedTodoItem> todos_;
    std::map<std::string, SharedNoteItem> notes_;

    std::string exportStateJsonLocked() const;
};

/**
 * Extension point for future PC terminal automation (`notesis ...` commands
 * routed through the running desktop app to linked Tablet/Phone devices).
 */
class TerminalBridge {
public:
    explicit TerminalBridge(SharedWorkspaceCrdt& workspace) : workspace_(workspace) {}
    std::string executeCommand(const std::string& commandLine);

private:
    SharedWorkspaceCrdt& workspace_;
};

/**
 * Embedded zero-dependency HTTP sync hub server so PC Web App, Android Tablet,
 * Android Phone, and future PC Terminal CLI can sync Shared Notes & Todos with
 * the native C++ desktop app over LAN or localhost.
 */
class LocalSyncServer {
public:
    LocalSyncServer(SharedWorkspaceCrdt& workspace, std::string roomId, std::string deviceName);
    ~LocalSyncServer();

    bool start(int preferredPort = 47895);
    void stop();
    int port() const { return boundPort_.load(); }
    bool running() const { return running_.load(); }
    void setOnChange(std::function<void()> cb) { onChange_ = std::move(cb); }

private:
    SharedWorkspaceCrdt& workspace_;
    TerminalBridge terminal_;
    std::string roomId_;
    std::string deviceName_;
    std::atomic<bool> running_{false};
    std::atomic<int> boundPort_{0};
    intptr_t listenSocket_ = -1;
    std::thread acceptThread_;
    std::function<void()> onChange_;

    void acceptLoop();
    void handleClient(intptr_t clientSock);
    std::string routeRequest(const std::string& method, const std::string& path, const std::string& body);
};

/** Synchronizes local CRDT state with a remote HTTP peer/hub (`POST /api/sync`). */
bool syncWithHttpPeer(const std::string& host, int port, SharedWorkspaceCrdt& workspace);

/** Verifies the developer/build code by SHA-256 without storing plaintext. */
bool verifyBuildCode(const std::string& code);

} // namespace notesis
