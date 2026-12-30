# 오디오 플레이어

mp3, flac, ape 파일을 폴더 단위로 재생하는 Android 앱입니다. (Android 7.0 이상)

**[최신 버전 APK 내려받기](https://github.com/ken6502m/audio_player/releases/latest)**

## 기능

- 기본 폴더 지정, 내장 메모리와 SD 카드 폴더 탐색
- 고른 곡부터 같은 폴더의 모든 곡을 반복 재생 (한 곡 반복, 섞어 듣기 지원)
- CUE 시트를 읽어 앨범 파일 하나를 트랙별로 표시하고 재생 (UTF-8, CP949)
- 홈 화면으로 나가거나 화면이 꺼져도 계속 재생, 마지막 곡과 위치 기억

## 설치

1. 위 링크에서 `app-audioplayer.apk`를 내려받아 엽니다.
2. "출처를 알 수 없는 앱" 설치를 허용합니다.
3. 처음 실행하면 "모든 파일 접근" 권한을 허용합니다. 고른 폴더의 음악과 cue 파일을 읽는 데 쓰며, 앱에는 인터넷 권한이 없습니다.

## 빌드

JDK 17, Android SDK 36, NDK 30.0.16248370 이 필요합니다.

```
./gradlew assembleRelease
```

## 라이선스

직접 작성한 코드는 [MIT](LICENSE) 라이선스입니다. 다음 구성 요소는 각자의 라이선스를 따릅니다.

- `app/src/main/cpp/mac`: Monkey's Audio SDK, Copyright Matthew T. Ashland ([3-Clause BSD](app/src/main/cpp/mac/License.txt), [수정한 곳](app/src/main/cpp/README.md))
- AndroidX, Jetpack Compose, Media3, Kotlin, Guava: Apache License 2.0
