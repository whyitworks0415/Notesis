# 화면 레이아웃 분류

앱의 UI를 **화면에 보이는 자리** 기준으로 나눈 목록입니다. 디자인 시안을 만들거나 고칠 때 이 번호로 부릅니다. 0.99.49(290)의 코드를 읽고 정리했습니다.

`시안`은 **Appearance → 배치**에서 고를 수 있는 A~D가 이미 있는 부분입니다(`DesignArea`).

## 1. 화면

| 번호 | 화면 | 들어 있는 것 | 코드 | 시안 |
|---|---|---|---|---|
| 1-1 | 첫 화면(서재) | 이어 쓰기, 폴더, 스마트 폴더, 노트 카드, Markdown 노트, 볼트 | `HomeScreen.kt`, `HomeBoard.kt`, `HomeLibrary.kt` | `HOME` |
| 1-2 | 노트 필기 화면 | 종이, 도구막대, 분할 화면 | `NoteScreen.kt`, `InkCanvasView.kt` | – |
| 1-3 | Markdown 화면 | 노트 편집·읽기, 볼트 | `MarkdownNoteScreen.kt`, `MarkdownVaultScreen.kt` | – |
| 1-4 | 문서 보기 화면 | 읽기 전용 문서, PDF로 만들기 | `ReadOnlyDocumentScreen.kt`, `DocumentPdfLayout.kt` | – |
| 1-5 | 모양 설정 화면 | 스킨, 색, 배경, 배치 | `SkinSettingsScreen.kt` | – |

## 2. 상단 바

| 번호 | 자리 | 들어 있는 것 | 코드 | 시안 |
|---|---|---|---|---|
| 2-1 | 첫 화면 | 제목, 검색, 선택, 정렬, 새 폴더, 도구, 더 보기 | `HomeScreen.kt` (`topBar`) | – |
| 2-2 | 필기 화면 도구막대 | 도구와 기능 버튼. 옆으로 세우거나 옮길 수 있음 | `NoteToolbar.kt`, `FloatingToolbar.kt` | – |
| 2-3 | 휴대폰 필기 화면 | 뒤로, 제목, 쪽수, 실행 취소, 설정 | `PhoneUi.kt` (`PhoneNoteTopBar`) | – |
| 2-4 | Markdown·문서 화면 | 제목과 메뉴 | 각 화면의 `TopAppBar` | – |

## 3. 하단 바

| 번호 | 자리 | 들어 있는 것 | 코드 | 시안 |
|---|---|---|---|---|
| 3-1 | 첫 화면 | 필터 바, 새 노트 버튼, 휴대폰 하단 바 | `LibraryFilterBar`, `NewNoteDial`, `PhoneHomeBottomBar` | – |
| 3-2 | 첫 화면에서 여러 개 선택 | 이동, 이름 변경, 병합, 내보내기, 삭제 | `HomeScreen.kt` (`SelectionActions`) | – |
| 3-3 | 휴대폰 필기 도구 | 도구, 빠른 색·굵기, 추가 도구 | `PhoneUi.kt` (`PhoneNoteBottomDock`) | – |
| 3-4 | 작업 중에만 나오는 바 | 붙여넣기, 사진 편집, 글자 선택, 가리개 학습, 녹음 재생, 발표 | `NoteScreen.kt` (`PasteBar`, `ImageActions`, `StudyBar` 등) | – |
| 3-5 | Markdown 서식 바 | 서식, 실행 취소 | `MarkdownNoteScreen.kt` (`FormatBar`) | – |

## 4. 사이드바

다섯 사이드바는 **하나의 패널**입니다. 맨 위의 같은 탭으로 오가고, 폭을 함께 씁니다(`SidePanel.kt`). 새 사이드바를 따로 만들지 않고 탭으로 넣습니다.

| 번호 | 탭 | 들어 있는 것 | 코드 | 시안 |
|---|---|---|---|---|
| 4-1 | 페이지 | 페이지 목록, 노트 검색, 책갈피, 목차, 가리개, 다른 노트 | `PageSidebar.kt` | – |
| 4-2 | 레이어 | 레이어 목록과 편집 | `Layers.kt` (`LayerPanel`) | – |
| 4-3 | 에이전트 | 대화, 요청 입력 | `AgentSidebar.kt` | – |
| 4-4 | 웹 | 웹과 AI 사이트. 노트 옆에 고정되며, 창으로 띄울 수도 있음 | `WebPanel.kt` | – |
| 4-5 | 설정 | 빠른 버튼과 설정 항목 | `SettingsSidebar.kt` | `SETTINGS` |

## 5. 팝업

| 번호 | 종류 | 들어 있는 것 | 코드 | 시안 |
|---|---|---|---|---|
| 5-1 | 도구 설정 | 펜 설정, 도형, 색상표 | `ToolSettingsDialog.kt`, `ShapePicker.kt` | `PEN_POPUP` |
| 5-2 | 메뉴 | 기능 메뉴, 다른 노트, AI, 정렬, 더 보기, 노트 카드 메뉴 | `FunctionsLayouts.kt`, `AppMenu.kt` | `FUNCTIONS` |
| 5-3 | 선택한 것 옆에 뜨는 바 | 올가미 선택 바 | `SelectionLayouts.kt`, `AnchoredMenu.kt` | `SELECTION_BAR` |
| 5-4 | 작업 창 | 계산기·시계·달력·할 일, 마이크, 터미널, 노트 스튜디오, 라이브러리 허브, 에이전트 연결 | `ToolPanel.kt`를 쓰는 패널 | – |
| 5-5 | 입력·선택 창 | 페이지 추가, 글상자, 링크, 사진 자르기, 캡처, 내보내기, 폴더, 이름 | `NoteDialogs.kt` 등 (`AppDialog.kt`) | – |
| 5-6 | 확인·경고 창 | 삭제 확인, 비밀번호, 업데이트 | `AppDialog.kt` | – |

## 6. 화면 위에 떠 있는 것

| 번호 | 종류 | 들어 있는 것 | 코드 | 시안 |
|---|---|---|---|---|
| 6-1 | 참고 노트 창 | 다른 노트를 띄워 보고 쓰는 창 | `ReferencePanel.kt` | – |
| 6-2 | 이동 도구 | 뒤로 가기 버튼, 페이지 스크롤 막대, 미니맵, "이전 위치로" | `NoteScreen.kt` | – |
| 6-3 | 알림·안내 | 시계·타이머, 짧은 알림, 팁, 튜토리얼 | `ClockOverlay.kt`, `Tutorial.kt` | – |

## 다음에 만들 시안 순서

1. 필기 화면과 도구막대 (1-2, 2-2). `docs/design-writing-screen.md`를 따릅니다.
2. 페이지 탭 (4-1)
3. 첫 화면의 상단 바와 하단 바 (2-1, 3-1)
4. 작업 중에만 나오는 바 (3-4). 따로 만들어진 여섯 가지를 한 모양으로 맞춥니다.
5. 입력·확인 창 (5-5, 5-6). 틀 하나를 정해 전체에 적용합니다.
