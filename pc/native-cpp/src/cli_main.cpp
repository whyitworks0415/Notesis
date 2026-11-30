#include "notesis/workspace.hpp"
#include <iostream>

int main() {
    notesis::SharedWorkspaceCrdt workspace("pc-cpp-cli", "notesis-pc-workspace.json");
    notesis::LocalSyncServer server(workspace, "notesis-home", "Notesis PC (C++)");
    if (!server.start(47895)) {
        std::cerr << "Failed to start local sync server\n";
        return 1;
    }
    std::cout << "Notesis PC C++ Sync Hub listening on http://127.0.0.1:" << server.port() << "\n";
    std::cout << "Press Enter to stop.\n";
    std::cin.get();
    server.stop();
    return 0;
}
