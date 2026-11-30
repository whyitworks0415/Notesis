# Notesis PC Native App (C++17)

Zero-dependency C++17 desktop companion app and local sync hub for Notesis.
Syncs **Shared Notes** and **Shared Todos** with Android Tablet, Android Phone, and the PC Web App (`pc/webapp/`), and exposes `/api/terminal` for future PC terminal integration.

## Build & Test (Windows — MinGW / Ninja or MSVC)

```powershell
cmake -S pc/native-cpp -B pc/native-cpp/build -G "MinGW Makefiles"
cmake --build pc/native-cpp/build
.\pc\native-cpp\build\notesis_core_tests.exe
.\pc\native-cpp\build\notesis_pc.exe
```

## Build & Test (Linux / macOS)

```bash
cmake -S pc/native-cpp -B pc/native-cpp/build
cmake --build pc/native-cpp/build
./pc/native-cpp/build/notesis_core_tests
./pc/native-cpp/build/notesis_pc
```
