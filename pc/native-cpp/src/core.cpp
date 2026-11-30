#include "notesis/workspace.hpp"

#include <algorithm>
#include <array>
#include <chrono>
#include <cstring>
#include <fstream>
#include <iomanip>
#include <random>
#include <sstream>

#ifdef _WIN32
#include <winsock2.h>
#include <ws2tcpip.h>
using SocketHandle = SOCKET;
static constexpr SocketHandle INVALID_SOCK = INVALID_SOCKET;
static void closeSocket(SocketHandle s) { closesocket(s); }
#else
#include <arpa/inet.h>
#include <netdb.h>
#include <netinet/in.h>
#include <sys/socket.h>
#include <unistd.h>
using SocketHandle = int;
static constexpr SocketHandle INVALID_SOCK = -1;
static void closeSocket(SocketHandle s) { close(s); }
#endif

namespace notesis {

namespace {

#ifdef _WIN32
struct WinsockInit {
    WinsockInit() {
        WSADATA wsa{};
        WSAStartup(MAKEWORD(2, 2), &wsa);
    }
    ~WinsockInit() { WSACleanup(); }
};
void ensureSockets() {
    static WinsockInit init;
}
#else
void ensureSockets() {}
#endif

// Minimal self-contained JSON helpers for flat & array objects used by Notesis wire state.
std::string extractJsonString(const std::string& obj, const std::string& key) {
    const std::string needle = "\"" + key + "\"";
    auto pos = obj.find(needle);
    if (pos == std::string::npos) return "";
    pos = obj.find(':', pos + needle.size());
    if (pos == std::string::npos) return "";
    pos = obj.find('"', pos + 1);
    if (pos == std::string::npos) return "";
    std::string out;
    for (size_t i = pos + 1; i < obj.size(); ++i) {
        char c = obj[i];
        if (c == '\\' && i + 1 < obj.size()) {
            char n = obj[++i];
            if (n == 'n') out.push_back('\n');
            else if (n == 'r') out.push_back('\r');
            else if (n == 't') out.push_back('\t');
            else out.push_back(n);
        } else if (c == '"') {
            break;
        } else {
            out.push_back(c);
        }
    }
    return out;
}

bool extractJsonBool(const std::string& obj, const std::string& key, bool fallback = false) {
    const std::string needle = "\"" + key + "\"";
    auto pos = obj.find(needle);
    if (pos == std::string::npos) return fallback;
    pos = obj.find(':', pos + needle.size());
    if (pos == std::string::npos) return fallback;
    while (pos + 1 < obj.size() && (obj[pos + 1] == ' ' || obj[pos + 1] == '\t')) ++pos;
    if (obj.compare(pos + 1, 4, "true") == 0) return true;
    if (obj.compare(pos + 1, 5, "false") == 0) return false;
    return fallback;
}

int64_t extractJsonInt64(const std::string& obj, const std::string& key, int64_t fallback = 0) {
    const std::string needle = "\"" + key + "\"";
    auto pos = obj.find(needle);
    if (pos == std::string::npos) return fallback;
    pos = obj.find(':', pos + needle.size());
    if (pos == std::string::npos) return fallback;
    ++pos;
    while (pos < obj.size() && (obj[pos] == ' ' || obj[pos] == '\t')) ++pos;
    try {
        return std::stoll(obj.substr(pos));
    } catch (...) {
        return fallback;
    }
}

std::string extractJsonObject(const std::string& src, const std::string& key) {
    const std::string needle = "\"" + key + "\"";
    auto pos = src.find(needle);
    if (pos == std::string::npos) return "";
    pos = src.find('{', pos + needle.size());
    if (pos == std::string::npos) return "";
    int depth = 0;
    bool inStr = false;
    for (size_t i = pos; i < src.size(); ++i) {
        char c = src[i];
        if (inStr) {
            if (c == '\\') ++i;
            else if (c == '"') inStr = false;
        } else {
            if (c == '"') inStr = true;
            else if (c == '{') ++depth;
            else if (c == '}') {
                --depth;
                if (depth == 0) return src.substr(pos, i - pos + 1);
            }
        }
    }
    return "";
}

std::vector<std::string> extractJsonObjectArray(const std::string& src, const std::string& key) {
    std::vector<std::string> out;
    const std::string needle = "\"" + key + "\"";
    auto pos = src.find(needle);
    if (pos == std::string::npos) return out;
    pos = src.find('[', pos + needle.size());
    if (pos == std::string::npos) return out;
    bool inStr = false;
    int arrDepth = 0;
    int objDepth = 0;
    size_t objStart = std::string::npos;
    for (size_t i = pos; i < src.size(); ++i) {
        char c = src[i];
        if (inStr) {
            if (c == '\\') ++i;
            else if (c == '"') inStr = false;
            continue;
        }
        if (c == '"') { inStr = true; continue; }
        if (c == '[') { ++arrDepth; continue; }
        if (c == ']') {
            --arrDepth;
            if (arrDepth == 0) break;
            continue;
        }
        if (c == '{') {
            if (objDepth == 0 && arrDepth == 1) objStart = i;
            ++objDepth;
        } else if (c == '}') {
            --objDepth;
            if (objDepth == 0 && arrDepth == 1 && objStart != std::string::npos) {
                out.push_back(src.substr(objStart, i - objStart + 1));
                objStart = std::string::npos;
            }
        }
    }
    return out;
}

HlcTimestamp parseHlc(const std::string& obj) {
    auto h = extractJsonObject(obj, "hlc");
    if (h.empty()) return HlcTimestamp{extractJsonInt64(obj, "updatedAt", 0), 0, "remote"};
    return HlcTimestamp{
        extractJsonInt64(h, "wall", 0),
        static_cast<int32_t>(extractJsonInt64(h, "counter", 0)),
        extractJsonString(h, "actor"),
    };
}

} // namespace

// ---- HlcTimestamp & HlcClock ----

bool HlcTimestamp::operator<(const HlcTimestamp& o) const {
    if (wall != o.wall) return wall < o.wall;
    if (counter != o.counter) return counter < o.counter;
    return actor < o.actor;
}
bool HlcTimestamp::operator>(const HlcTimestamp& o) const { return o < *this; }
bool HlcTimestamp::operator==(const HlcTimestamp& o) const {
    return wall == o.wall && counter == o.counter && actor == o.actor;
}
bool HlcTimestamp::operator>=(const HlcTimestamp& o) const { return !(*this < o); }

HlcClock::HlcClock(std::string actorId) : actor_(std::move(actorId)) {}

HlcTimestamp HlcClock::tick(int64_t nowMs) {
    std::lock_guard<std::mutex> lk(mu_);
    int64_t now = nowMs > 0 ? nowMs : currentTimeMs();
    if (now > wall_) {
        wall_ = now;
        counter_ = 0;
    } else {
        ++counter_;
    }
    return HlcTimestamp{wall_, counter_, actor_};
}

HlcTimestamp HlcClock::receive(const HlcTimestamp& remote, int64_t nowMs) {
    std::lock_guard<std::mutex> lk(mu_);
    int64_t now = nowMs > 0 ? nowMs : currentTimeMs();
    int64_t maxWall = std::max({now, wall_, remote.wall});
    if (maxWall == wall_ && maxWall == remote.wall) {
        counter_ = std::max(counter_, remote.counter) + 1;
    } else if (maxWall == wall_) {
        ++counter_;
    } else if (maxWall == remote.wall) {
        wall_ = remote.wall;
        counter_ = remote.counter + 1;
    } else {
        wall_ = maxWall;
        counter_ = 0;
    }
    return HlcTimestamp{wall_, counter_, actor_};
}

// ---- Crypto / Encoding Utilities ----

int64_t currentTimeMs() {
    using namespace std::chrono;
    return duration_cast<milliseconds>(system_clock::now().time_since_epoch()).count();
}

std::string generateId(const std::string& prefix) {
    static thread_local std::mt19937_64 rng{std::random_device{}()};
    std::ostringstream oss;
    oss << prefix << "-" << std::hex << (rng() & 0xFFFFFFFFFFFFULL);
    return oss.str();
}

std::string jsonEscape(const std::string& s) {
    std::string out;
    out.reserve(s.size() + 8);
    for (unsigned char c : s) {
        switch (c) {
            case '"': out += "\\\""; break;
            case '\\': out += "\\\\"; break;
            case '\n': out += "\\n"; break;
            case '\r': out += "\\r"; break;
            case '\t': out += "\\t"; break;
            default:
                if (c < 0x20) {
                    char buf[8];
                    std::snprintf(buf, sizeof(buf), "\\u%04x", c);
                    out += buf;
                } else {
                    out.push_back(static_cast<char>(c));
                }
        }
    }
    return out;
}

std::string sha256Hex(const std::string& input) {
    static constexpr std::array<uint32_t, 64> K = {
        0x428a2f98,0x71374491,0xb5c0fbcf,0xe9b5dba5,0x3956c25b,0x59f111f1,0x923f82a4,0xab1c5ed5,
        0xd807aa98,0x12835b01,0x243185be,0x550c7dc3,0x72be5d74,0x80deb1fe,0x9bdc06a7,0xc19bf174,
        0xe49b69c1,0xefbe4786,0x0fc19dc6,0x240ca1cc,0x2de92c6f,0x4a7484aa,0x5cb0a9dc,0x76f988da,
        0x983e5152,0xa831c66d,0xb00327c8,0xbf597fc7,0xc6e00bf3,0xd5a79147,0x06ca6351,0x14292967,
        0x27b70a85,0x2e1b2138,0x4d2c6dfc,0x53380d13,0x650a7354,0x766a0abb,0x81c2c92e,0x92722c85,
        0xa2bfe8a1,0xa81a664b,0xc24b8b70,0xc76c51a3,0xd192e819,0xd6990624,0xf40e3585,0x106aa070,
        0x19a4c116,0x1e376c08,0x2748774c,0x34b0bcb5,0x391c0cb3,0x4ed8aa4a,0x5b9cca4f,0x682e6ff3,
        0x748f82ee,0x78a5636f,0x84c87814,0x8cc70208,0x90befffa,0xa4506ceb,0xbef9a3f7,0xc67178f2
    };
    auto rotr = [](uint32_t x, uint32_t n) { return (x >> n) | (x << (32 - n)); };
    uint32_t H[8] = {
        0x6a09e667,0xbb67ae85,0x3c6ef372,0xa54ff53a,
        0x510e527f,0x9b05688c,0x1f83d9ab,0x5be0cd19
    };
    std::vector<uint8_t> msg(input.begin(), input.end());
    uint64_t bitLen = static_cast<uint64_t>(msg.size()) * 8ULL;
    msg.push_back(0x80);
    while ((msg.size() % 64) != 56) msg.push_back(0x00);
    for (int i = 7; i >= 0; --i) msg.push_back(static_cast<uint8_t>((bitLen >> (i * 8)) & 0xFF));

    for (size_t off = 0; off < msg.size(); off += 64) {
        uint32_t w[64]{};
        for (int i = 0; i < 16; ++i) {
            w[i] = (uint32_t(msg[off + i * 4]) << 24) |
                   (uint32_t(msg[off + i * 4 + 1]) << 16) |
                   (uint32_t(msg[off + i * 4 + 2]) << 8) |
                   uint32_t(msg[off + i * 4 + 3]);
        }
        for (int i = 16; i < 64; ++i) {
            uint32_t s0 = rotr(w[i - 15], 7) ^ rotr(w[i - 15], 18) ^ (w[i - 15] >> 3);
            uint32_t s1 = rotr(w[i - 2], 17) ^ rotr(w[i - 2], 19) ^ (w[i - 2] >> 10);
            w[i] = w[i - 16] + s0 + w[i - 7] + s1;
        }
        uint32_t a=H[0], b=H[1], c=H[2], d=H[3], e=H[4], f=H[5], g=H[6], h=H[7];
        for (int i = 0; i < 64; ++i) {
            uint32_t S1 = rotr(e, 6) ^ rotr(e, 11) ^ rotr(e, 25);
            uint32_t ch = (e & f) ^ ((~e) & g);
            uint32_t t1 = h + S1 + ch + K[i] + w[i];
            uint32_t S0 = rotr(a, 2) ^ rotr(a, 13) ^ rotr(a, 22);
            uint32_t maj = (a & b) ^ (a & c) ^ (b & c);
            uint32_t t2 = S0 + maj;
            h = g; g = f; f = e; e = d + t1;
            d = c; c = b; b = a; a = t1 + t2;
        }
        H[0]+=a; H[1]+=b; H[2]+=c; H[3]+=d; H[4]+=e; H[5]+=f; H[6]+=g; H[7]+=h;
    }
    std::ostringstream oss;
    oss << std::hex << std::setfill('0');
    for (int i = 0; i < 8; ++i) oss << std::setw(8) << H[i];
    return oss.str();
}

std::string deriveRoomKeyHex(const std::string& roomId, const std::string& passphrase) {
    return sha256Hex("notesis-room-v1:" + roomId + ":" + passphrase);
}

bool verifyBuildCode(const std::string& code) {
    size_t start = 0;
    while (start < code.size() && (code[start] == ' ' || code[start] == '\t' || code[start] == '\r' || code[start] == '\n')) ++start;
    size_t end = code.size();
    while (end > start && (code[end - 1] == ' ' || code[end - 1] == '\t' || code[end - 1] == '\r' || code[end - 1] == '\n')) --end;
    static constexpr const char* kBuildCodeSha256 = "d8f75beea6cccc096f2657a59735bd3007af997a8762eb696f67d7df28572318";
    return sha256Hex(code.substr(start, end - start)) == kBuildCodeSha256;
}

std::string base64UrlEncode(const std::string& raw) {
    static constexpr char T[] = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";
    std::string out;
    int val = 0, valb = -6;
    for (unsigned char c : raw) {
        val = (val << 8) + c;
        valb += 8;
        while (valb >= 0) {
            out.push_back(T[(val >> valb) & 0x3F]);
            valb -= 6;
        }
    }
    if (valb > -6) out.push_back(T[((val << 8) >> (valb + 8)) & 0x3F]);
    return out;
}

std::string base64UrlDecode(const std::string& b64) {
    std::array<int, 256> T;
    T.fill(-1);
    const std::string chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";
    for (int i = 0; i < 64; ++i) T[static_cast<unsigned char>(chars[i])] = i;
    T['+'] = 62; T['/'] = 63;
    std::string out;
    int val = 0, valb = -8;
    for (unsigned char c : b64) {
        if (c == '=') break;
        int d = T[c];
        if (d == -1) continue;
        val = (val << 6) + d;
        valb += 6;
        if (valb >= 0) {
            out.push_back(static_cast<char>((val >> valb) & 0xFF));
            valb -= 8;
        }
    }
    return out;
}

std::string PairingInvite::encode() const {
    std::ostringstream oss;
    oss << "{\"v\":1"
        << ",\"room\":\"" << jsonEscape(roomId) << "\""
        << ",\"pass\":\"" << jsonEscape(passphrase) << "\""
        << ",\"hostName\":\"" << jsonEscape(hostName) << "\""
        << ",\"hostKind\":\"" << jsonEscape(hostKind) << "\""
        << ",\"lanUrl\":\"" << jsonEscape(lanUrl) << "\""
        << ",\"relayUrl\":\"" << jsonEscape(relayUrl) << "\"}";
    return "notesis-link://" + base64UrlEncode(oss.str());
}

std::optional<PairingInvite> PairingInvite::decode(const std::string& code) {
    const std::string prefix = "notesis-link://";
    if (code.rfind(prefix, 0) != 0) return std::nullopt;
    const std::string raw = base64UrlDecode(code.substr(prefix.size()));
    if (raw.empty() || raw.front() != '{') return std::nullopt;
    PairingInvite inv;
    inv.roomId = extractJsonString(raw, "room");
    inv.passphrase = extractJsonString(raw, "pass");
    inv.hostName = extractJsonString(raw, "hostName");
    inv.hostKind = extractJsonString(raw, "hostKind");
    inv.lanUrl = extractJsonString(raw, "lanUrl");
    inv.relayUrl = extractJsonString(raw, "relayUrl");
    if (inv.roomId.empty() || inv.passphrase.empty()) return std::nullopt;
    return inv;
}

// ---- SharedWorkspaceCrdt ----

SharedWorkspaceCrdt::SharedWorkspaceCrdt(std::string actorId, std::string storagePath)
    : storagePath_(std::move(storagePath)), clock_(std::move(actorId)) {
    if (!storagePath_.empty()) loadFromDisk();
}

SharedTodoItem SharedWorkspaceCrdt::addTodo(const std::string& text, const std::string& assignee, int64_t nowMs) {
    std::lock_guard<std::mutex> lk(mu_);
    SharedTodoItem item;
    item.id = generateId("todo");
    item.text = text;
    item.assignee = assignee;
    item.hlc = clock_.tick(nowMs);
    todos_[item.id] = item;
    if (!storagePath_.empty()) {
        std::ofstream ofs(storagePath_, std::ios::binary | std::ios::trunc);
        ofs << exportStateJsonLocked();
    }
    return item;
}

std::optional<SharedTodoItem> SharedWorkspaceCrdt::toggleTodo(const std::string& id, int64_t nowMs) {
    std::lock_guard<std::mutex> lk(mu_);
    auto it = todos_.find(id);
    if (it == todos_.end()) return std::nullopt;
    it->second.done = !it->second.done;
    it->second.hlc = clock_.tick(nowMs);
    if (!storagePath_.empty()) {
        std::ofstream ofs(storagePath_, std::ios::binary | std::ios::trunc);
        ofs << exportStateJsonLocked();
    }
    return it->second;
}

std::optional<SharedTodoItem> SharedWorkspaceCrdt::deleteTodo(const std::string& id, int64_t nowMs) {
    std::lock_guard<std::mutex> lk(mu_);
    auto it = todos_.find(id);
    if (it == todos_.end()) return std::nullopt;
    it->second.deleted = true;
    it->second.hlc = clock_.tick(nowMs);
    if (!storagePath_.empty()) {
        std::ofstream ofs(storagePath_, std::ios::binary | std::ios::trunc);
        ofs << exportStateJsonLocked();
    }
    return it->second;
}

SharedNoteItem SharedWorkspaceCrdt::upsertNote(const std::string& id, const std::string& title, const std::string& body, int64_t nowMs) {
    std::lock_guard<std::mutex> lk(mu_);
    SharedNoteItem item;
    item.id = id.empty() ? generateId("note") : id;
    item.title = title.empty() ? "Untitled" : title;
    item.body = body;
    item.deleted = false;
    item.hlc = clock_.tick(nowMs);
    notes_[item.id] = item;
    if (!storagePath_.empty()) {
        std::ofstream ofs(storagePath_, std::ios::binary | std::ios::trunc);
        ofs << exportStateJsonLocked();
    }
    return item;
}

std::optional<SharedNoteItem> SharedWorkspaceCrdt::deleteNote(const std::string& id, int64_t nowMs) {
    std::lock_guard<std::mutex> lk(mu_);
    auto it = notes_.find(id);
    if (it == notes_.end()) return std::nullopt;
    it->second.deleted = true;
    it->second.hlc = clock_.tick(nowMs);
    if (!storagePath_.empty()) {
        std::ofstream ofs(storagePath_, std::ios::binary | std::ios::trunc);
        ofs << exportStateJsonLocked();
    }
    return it->second;
}

bool SharedWorkspaceCrdt::mergeTodo(const SharedTodoItem& remote, int64_t nowMs) {
    std::lock_guard<std::mutex> lk(mu_);
    clock_.receive(remote.hlc, nowMs);
    auto it = todos_.find(remote.id);
    if (it != todos_.end() && it->second.hlc >= remote.hlc) return false;
    todos_[remote.id] = remote;
    if (!storagePath_.empty()) {
        std::ofstream ofs(storagePath_, std::ios::binary | std::ios::trunc);
        ofs << exportStateJsonLocked();
    }
    return true;
}

bool SharedWorkspaceCrdt::mergeNote(const SharedNoteItem& remote, int64_t nowMs) {
    std::lock_guard<std::mutex> lk(mu_);
    clock_.receive(remote.hlc, nowMs);
    auto it = notes_.find(remote.id);
    if (it != notes_.end() && it->second.hlc >= remote.hlc) return false;
    notes_[remote.id] = remote;
    if (!storagePath_.empty()) {
        std::ofstream ofs(storagePath_, std::ios::binary | std::ios::trunc);
        ofs << exportStateJsonLocked();
    }
    return true;
}

int SharedWorkspaceCrdt::mergeStateJson(const std::string& json, int64_t nowMs) {
    int applied = 0;
    for (const auto& obj : extractJsonObjectArray(json, "todos")) {
        SharedTodoItem t;
        t.id = extractJsonString(obj, "id");
        t.text = extractJsonString(obj, "text");
        t.done = extractJsonBool(obj, "done", false);
        t.assignee = extractJsonString(obj, "assignee");
        t.dueDate = extractJsonString(obj, "dueDate");
        t.deleted = extractJsonBool(obj, "deleted", false);
        t.hlc = parseHlc(obj);
        if (!t.id.empty() && mergeTodo(t, nowMs)) ++applied;
    }
    for (const auto& obj : extractJsonObjectArray(json, "notes")) {
        SharedNoteItem n;
        n.id = extractJsonString(obj, "id");
        n.title = extractJsonString(obj, "title");
        n.body = extractJsonString(obj, "body");
        n.deleted = extractJsonBool(obj, "deleted", false);
        n.hlc = parseHlc(obj);
        if (!n.id.empty() && mergeNote(n, nowMs)) ++applied;
    }
    return applied;
}

std::vector<SharedTodoItem> SharedWorkspaceCrdt::liveTodos() const {
    std::lock_guard<std::mutex> lk(mu_);
    std::vector<SharedTodoItem> out;
    for (const auto& kv : todos_) if (!kv.second.deleted) out.push_back(kv.second);
    std::sort(out.begin(), out.end(), [](const SharedTodoItem& a, const SharedTodoItem& b) {
        if (a.done != b.done) return !a.done;
        return a.hlc.wall > b.hlc.wall;
    });
    return out;
}

std::vector<SharedNoteItem> SharedWorkspaceCrdt::liveNotes() const {
    std::lock_guard<std::mutex> lk(mu_);
    std::vector<SharedNoteItem> out;
    for (const auto& kv : notes_) if (!kv.second.deleted) out.push_back(kv.second);
    std::sort(out.begin(), out.end(), [](const SharedNoteItem& a, const SharedNoteItem& b) {
        return a.hlc.wall > b.hlc.wall;
    });
    return out;
}

std::string SharedWorkspaceCrdt::exportStateJson() const {
    std::lock_guard<std::mutex> lk(mu_);
    return exportStateJsonLocked();
}

std::string SharedWorkspaceCrdt::exportStateJsonLocked() const {
    std::ostringstream oss;
    oss << "{\"todos\":[";
    bool first = true;
    for (const auto& kv : todos_) {
        const auto& t = kv.second;
        if (!first) oss << ',';
        first = false;
        oss << "{\"id\":\"" << jsonEscape(t.id) << "\""
            << ",\"text\":\"" << jsonEscape(t.text) << "\""
            << ",\"done\":" << (t.done ? "true" : "false")
            << ",\"assignee\":\"" << jsonEscape(t.assignee) << "\""
            << ",\"dueDate\":\"" << jsonEscape(t.dueDate) << "\""
            << ",\"deleted\":" << (t.deleted ? "true" : "false")
            << ",\"hlc\":{\"wall\":" << t.hlc.wall << ",\"counter\":" << t.hlc.counter
            << ",\"actor\":\"" << jsonEscape(t.hlc.actor) << "\"}}";
    }
    oss << "],\"notes\":[";
    first = true;
    for (const auto& kv : notes_) {
        const auto& n = kv.second;
        if (!first) oss << ',';
        first = false;
        oss << "{\"id\":\"" << jsonEscape(n.id) << "\""
            << ",\"title\":\"" << jsonEscape(n.title) << "\""
            << ",\"body\":\"" << jsonEscape(n.body) << "\""
            << ",\"tags\":[]"
            << ",\"deleted\":" << (n.deleted ? "true" : "false")
            << ",\"hlc\":{\"wall\":" << n.hlc.wall << ",\"counter\":" << n.hlc.counter
            << ",\"actor\":\"" << jsonEscape(n.hlc.actor) << "\"}}";
    }
    oss << "]}";
    return oss.str();
}

bool SharedWorkspaceCrdt::saveToDisk() const {
    if (storagePath_.empty()) return false;
    std::ofstream ofs(storagePath_, std::ios::binary | std::ios::trunc);
    if (!ofs) return false;
    ofs << exportStateJson();
    return ofs.good();
}

bool SharedWorkspaceCrdt::loadFromDisk() {
    if (storagePath_.empty()) return false;
    std::ifstream ifs(storagePath_, std::ios::binary);
    if (!ifs) return false;
    std::ostringstream ss;
    ss << ifs.rdbuf();
    mergeStateJson(ss.str());
    return true;
}

// ---- TerminalBridge ----

std::string TerminalBridge::executeCommand(const std::string& commandLine) {
    if (commandLine == "status") {
        return "{\"ok\":true,\"todos\":" + std::to_string(workspace_.liveTodos().size()) +
               ",\"notes\":" + std::to_string(workspace_.liveNotes().size()) + "}";
    }
    if (commandLine.rfind("todo add ", 0) == 0) {
        auto item = workspace_.addTodo(commandLine.substr(9), "terminal");
        return "{\"ok\":true,\"id\":\"" + jsonEscape(item.id) + "\"}";
    }
    return "{\"ok\":true,\"bridge\":\"ready\",\"echo\":\"" + jsonEscape(commandLine) + "\"}";
}

// ---- LocalSyncServer ----

LocalSyncServer::LocalSyncServer(SharedWorkspaceCrdt& workspace, std::string roomId, std::string deviceName)
    : workspace_(workspace), terminal_(workspace), roomId_(std::move(roomId)), deviceName_(std::move(deviceName)) {}

LocalSyncServer::~LocalSyncServer() { stop(); }

bool LocalSyncServer::start(int preferredPort) {
    if (running_.exchange(true)) return true;
    ensureSockets();
    SocketHandle sock = ::socket(AF_INET, SOCK_STREAM, 0);
    if (sock == INVALID_SOCK) { running_ = false; return false; }
    int opt = 1;
    setsockopt(sock, SOL_SOCKET, SO_REUSEADDR, reinterpret_cast<const char*>(&opt), sizeof(opt));

    sockaddr_in addr{};
    addr.sin_family = AF_INET;
    addr.sin_addr.s_addr = htonl(INADDR_ANY);
    addr.sin_port = htons(static_cast<uint16_t>(preferredPort));
    if (::bind(sock, reinterpret_cast<sockaddr*>(&addr), sizeof(addr)) != 0) {
        addr.sin_port = 0;
        if (::bind(sock, reinterpret_cast<sockaddr*>(&addr), sizeof(addr)) != 0) {
            closeSocket(sock);
            running_ = false;
            return false;
        }
    }
    socklen_t len = sizeof(addr);
    getsockname(sock, reinterpret_cast<sockaddr*>(&addr), &len);
    boundPort_ = ntohs(addr.sin_port);
    if (::listen(sock, 16) != 0) {
        closeSocket(sock);
        running_ = false;
        return false;
    }
    listenSocket_ = static_cast<intptr_t>(sock);
    acceptThread_ = std::thread(&LocalSyncServer::acceptLoop, this);
    return true;
}

void LocalSyncServer::stop() {
    if (!running_.exchange(false)) return;
    if (listenSocket_ != -1) {
        closeSocket(static_cast<SocketHandle>(listenSocket_));
        listenSocket_ = -1;
    }
    if (acceptThread_.joinable()) acceptThread_.join();
    boundPort_ = 0;
}

void LocalSyncServer::acceptLoop() {
    while (running_) {
        sockaddr_in cli{};
        socklen_t cliLen = sizeof(cli);
        SocketHandle client = ::accept(static_cast<SocketHandle>(listenSocket_), reinterpret_cast<sockaddr*>(&cli), &cliLen);
        if (client == INVALID_SOCK) break;
        std::thread(&LocalSyncServer::handleClient, this, static_cast<intptr_t>(client)).detach();
    }
}

void LocalSyncServer::handleClient(intptr_t clientSock) {
    SocketHandle sock = static_cast<SocketHandle>(clientSock);
    std::string raw;
    char buf[4096];
    int contentLen = 0;
    size_t headerEnd = std::string::npos;
    while (true) {
        int n = ::recv(sock, buf, sizeof(buf), 0);
        if (n <= 0) break;
        raw.append(buf, n);
        if (headerEnd == std::string::npos) {
            headerEnd = raw.find("\r\n\r\n");
            if (headerEnd != std::string::npos) {
                std::string headers = raw.substr(0, headerEnd);
                auto clPos = headers.find("Content-Length:");
                if (clPos == std::string::npos) clPos = headers.find("content-length:");
                if (clPos != std::string::npos) {
                    try { contentLen = std::stoi(headers.substr(clPos + 15)); } catch (...) {}
                }
            }
        }
        if (headerEnd != std::string::npos && static_cast<int>(raw.size() - (headerEnd + 4)) >= contentLen) break;
        if (raw.size() > 2 * 1024 * 1024) break;
    }
    if (headerEnd != std::string::npos) {
        std::istringstream iss(raw.substr(0, raw.find("\r\n")));
        std::string method, path;
        iss >> method >> path;
        std::string body = raw.substr(headerEnd + 4);
        std::string respBody = routeRequest(method, path, body);
        std::ostringstream resp;
        resp << "HTTP/1.1 200 OK\r\n"
             << "Content-Type: application/json; charset=utf-8\r\n"
             << "Access-Control-Allow-Origin: *\r\n"
             << "Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n"
             << "Access-Control-Allow-Headers: Content-Type\r\n"
             << "Content-Length: " << respBody.size() << "\r\n"
             << "Connection: close\r\n\r\n"
             << respBody;
        std::string s = resp.str();
        ::send(sock, s.data(), static_cast<int>(s.size()), 0);
    }
    closeSocket(sock);
}

std::string LocalSyncServer::routeRequest(const std::string& method, const std::string& path, const std::string& body) {
    if (method == "OPTIONS") return "{}";
    if (path == "/health") {
        return "{\"ok\":true,\"kind\":\"pc_cpp\",\"device\":\"" + jsonEscape(deviceName_) +
               "\",\"room\":\"" + jsonEscape(roomId_) + "\",\"port\":" + std::to_string(port()) + "}";
    }
    if (method == "GET" && path == "/api/state") {
        return workspace_.exportStateJson();
    }
    if (method == "POST" && path == "/api/sync") {
        int merged = workspace_.mergeStateJson(body);
        if (merged > 0 && onChange_) onChange_();
        return workspace_.exportStateJson();
    }
    if (method == "POST" && path == "/api/todo") {
        std::string text = extractJsonString(body, "text");
        std::string assignee = extractJsonString(body, "assignee");
        if (!text.empty()) {
            workspace_.addTodo(text, assignee);
            if (onChange_) onChange_();
        }
        return workspace_.exportStateJson();
    }
    if (method == "POST" && path == "/api/note") {
        std::string id = extractJsonString(body, "id");
        std::string title = extractJsonString(body, "title");
        std::string content = extractJsonString(body, "body");
        if (!title.empty()) {
            workspace_.upsertNote(id, title, content);
            if (onChange_) onChange_();
        }
        return workspace_.exportStateJson();
    }
    if (method == "POST" && path == "/api/terminal") {
        return terminal_.executeCommand(extractJsonString(body, "command"));
    }
    return "{\"ok\":false,\"error\":\"not_found\"}";
}

bool syncWithHttpPeer(const std::string& host, int port, SharedWorkspaceCrdt& workspace) {
    ensureSockets();
    SocketHandle sock = ::socket(AF_INET, SOCK_STREAM, 0);
    if (sock == INVALID_SOCK) return false;
    sockaddr_in addr{};
    addr.sin_family = AF_INET;
    addr.sin_port = htons(static_cast<uint16_t>(port));
    if (inet_pton(AF_INET, host.c_str(), &addr.sin_addr) != 1) {
        closeSocket(sock);
        return false;
    }
    if (::connect(sock, reinterpret_cast<sockaddr*>(&addr), sizeof(addr)) != 0) {
        closeSocket(sock);
        return false;
    }
    std::string body = workspace.exportStateJson();
    std::ostringstream req;
    req << "POST /api/sync HTTP/1.1\r\n"
        << "Host: " << host << ":" << port << "\r\n"
        << "Content-Type: application/json\r\n"
        << "Content-Length: " << body.size() << "\r\n"
        << "Connection: close\r\n\r\n"
        << body;
    std::string reqStr = req.str();
    ::send(sock, reqStr.data(), static_cast<int>(reqStr.size()), 0);
    std::string resp;
    char buf[4096];
    while (true) {
        int n = ::recv(sock, buf, sizeof(buf), 0);
        if (n <= 0) break;
        resp.append(buf, n);
    }
    closeSocket(sock);
    auto sep = resp.find("\r\n\r\n");
    if (sep == std::string::npos) return false;
    workspace.mergeStateJson(resp.substr(sep + 4));
    return true;
}

} // namespace notesis
