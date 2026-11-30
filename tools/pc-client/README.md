# Notesis PC Companion Client & Encrypted Relay

PC에서 키보드로 텍스트 상자·표·구문 강조 코드 블록을 편집하면서 태블릿의 손글씨와 동시에 작업할 수 있는 클라이언트와 외부 네트워크 중계 서버입니다. 외부 npm 패키지 없이 Node.js 기본 모듈만으로 실행됩니다.

## 1. 암호화 중계 서버 (외부 네트워크)

같은 Wi-Fi가 아닐 때 기기끼리 AES-256-GCM 암호화 봉투를 중계합니다. 중계 서버는 방 키나 평문 노트를 보지 못합니다.

```bash
node tools/collab-relay/server.mjs --port 47830
```

## 2. PC 클라이언트 실행

```bash
node tools/pc-client/server.mjs --port 47840
```

브라우저에서 `http://127.0.0.1:47840` 을 열고 태블릿의 LAN 주소(`ws://<태블릿IP>:47831`) 또는 중계 서버 주소(`ws://<중계서버>:47830`), 방 ID, 페어링 키를 입력해 연결합니다.

## 3. 자동 테스트

```bash
node tools/pc-client/test.mjs
```
