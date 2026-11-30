#include "notesis/workspace.hpp"

#include <cassert>
#include <iostream>

int main() {
    using namespace notesis;

    // 1. SHA-256 standard test vector ("abc")
    assert(sha256Hex("abc") == "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    assert(deriveRoomKeyHex("room-1", "secret").size() == 64);

    // 2. Pairing invite encode/decode round-trip (matches Android DevicePairingInvite)
    PairingInvite inv;
    inv.roomId = "room-home";
    inv.passphrase = "pass-1234";
    inv.hostName = "Desktop PC";
    inv.hostKind = "pc_cpp";
    inv.lanUrl = "http://192.168.0.10:47895";
    std::string encoded = inv.encode();
    auto decoded = PairingInvite::decode(encoded);
    assert(decoded.has_value());
    assert(decoded->roomId == "room-home");
    assert(decoded->passphrase == "pass-1234");
    assert(decoded->hostName == "Desktop PC");

    // 3. HLC CRDT convergence across two independent nodes
    SharedWorkspaceCrdt pc("pc-node");
    SharedWorkspaceCrdt phone("phone-node");

    auto t1 = pc.addTodo("Build C++ app", "PC", 1000);
    auto t2 = phone.addTodo("Test phone UI", "Phone", 1010);
    auto n1 = pc.upsertNote("n-shared", "Shared Spec", "Draft v1", 1020);

    phone.mergeStateJson(pc.exportStateJson(), 1050);
    pc.mergeStateJson(phone.exportStateJson(), 1060);
    assert(pc.liveTodos().size() == 2);
    assert(phone.liveTodos().size() == 2);
    assert(phone.liveNotes().size() == 1);
    assert(phone.liveNotes()[0].body == "Draft v1");

    // Phone checks off t1, PC updates note body -> both converge
    phone.toggleTodo(t1.id, 2000);
    pc.upsertNote(n1.id, "Shared Spec", "Draft v2", 2010);
    pc.mergeStateJson(phone.exportStateJson(), 2050);
    phone.mergeStateJson(pc.exportStateJson(), 2060);
    bool t1Done = false;
    for (const auto& t : pc.liveTodos()) if (t.id == t1.id) t1Done = t.done;
    assert(t1Done);
    assert(phone.liveNotes()[0].body == "Draft v2");

    // 4. Live localhost HTTP sync between two C++ nodes + TerminalBridge hook
    LocalSyncServer server(pc, "room-home", "PC Hub");
    assert(server.start(0));
    int port = server.port();
    assert(port > 0);

    SharedWorkspaceCrdt tablet("tablet-node");
    tablet.addTodo("Draw diagram on tablet", "Tablet", 3000);
    assert(syncWithHttpPeer("127.0.0.1", port, tablet));
    assert(tablet.liveTodos().size() == 3);
    assert(pc.liveTodos().size() == 3);

    TerminalBridge bridge(pc);
    std::string statusJson = bridge.executeCommand("status");
    assert(statusJson.find("\"ok\":true") != std::string::npos);

    server.stop();
    std::cout << "ALL C++ NOTESIS PC CORE & SYNC TESTS PASSED\n";
    return 0;
}
