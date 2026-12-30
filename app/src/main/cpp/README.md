`mac/` 는 Monkey's Audio SDK 13.74 (https://www.monkeysaudio.com/developers.html, 3-Clause BSD) 의
`Source/MACLib`, `Source/Shared` 사본이다. 고친 곳은 `audio_player patch` 주석으로 표시했다.

- `Shared/StdLibFileIO.cpp`: 음악 파일을 읽기 전용으로 연다
- `Shared/CharacterHelper.cpp`: 이모지 등 4바이트 UTF-8 파일명 변환 오류 수정
