# seonVoice

마이크로 들어온 목소리를 분석해 **음정·공명(포먼트)·성도 모양**을 실시간으로 시각화하는 발성/음정 교정 도구.
물리 기반 음성 합성기(예: CHIMERA, VocalTractLab)가 "성대·성도 → 소리"를 만든다면, seonVoice는 그 반대인 **"소리 → 성대·성도 상태"를 역추정**하는 것을 목표로 한다.

> 성도 모양은 소리로부터 역추정한 근사치이며 의료적 진단 용도가 아니다.

두 가지로 제공된다.

- **웹 앱** (TypeScript + Vite) — 프레임워크 레퍼런스 구현, 이 폴더 루트
- **안드로이드 앱** (Kotlin + Jetpack Compose) — [`android/`](android/)

## 노래방 모드 (음정 막대 + 실시간 교정)

1. **유튜브 링크** (예: TJ노래방 영상)를 넣는다. 안드로이드에서는 유튜브 앱의 [공유] → seonVoice 로도 넘길 수 있다.
   - **안드로이드 (추천): [유튜브 앱에서 부르기]** — 로그인된 실제 유튜브 앱에서 영상을 틀고, 그 위에 seonVoice 음정 막대 창(오버레이)을 띄운다. [알림 접근]을 허용하면 유튜브 앱의 재생 위치를 미디어 세션(안드로이드 공식 API)으로 읽어 자동으로 맞춘다. 허용하지 않으면 수동 싱크.
   - **앱/웹 안 임베드 재생** — 유튜브가 앱 WebView나 일부 환경에서 "로그인하여 봇이 아님을 확인하세요"로 재생을 막는 경우가 있어 보조 수단으로만 둔다.
   - **수동 싱크** — 영상을 다른 탭·TV·PC로 틀고, 첫 가사가 나오는 순간 **[지금 첫 음!]**(웹: 스페이스)을 누른다. 이후 ◀/▶(웹: ←/→)로 0.1초씩 미세 조정.
2. **음정 막대**를 불러온다.
   - **MIDI 파일** — 가장 정확. 보컬 음역의 단선율 트랙을 자동 선택하고 템포 변화를 반영한다.
   - **오디오 파일에서 자동 추출** — 원곡이나 멜로디가 들어간 반주 파일에서 주선율을 뽑아 반음 단위 막대로 만든다. 유튜브 영상을 띄우지 않았다면 이 파일을 반주로 재생한다.
3. **[노래 시작]** → 마이크 음정을 목표 음과 비교해 **▲ 올려요 / ▼ 내려요 / ● 좋아요**, 센트 편차, 점수를 실시간 표시한다.
   - 키 조절(♭/♯), 옥타브 무시(남녀 키 차이 허용), 싱크 오프셋, 반응 지연 보정
   - 안드로이드는 스피커 반주가 마이크로 섞이는 것을 줄이는 에코 제거 옵션이 있다. 이어폰을 쓰면 더 정확하다.

**유튜브 오디오를 직접 받아 자동 추출하지 않는 이유:** 유튜브 스트림을 내려받거나 오디오를 추출하는 것은 YouTube 서비스 약관 위반이고, TJ 반주는 저작물이다. 그런 기능이 있는 앱은 Play 스토어에서 내려간다. 그래서 영상은 공식 임베드로 재생만 하고, 음정 막대는 사용자가 가진 MIDI나 오디오 파일에서 만든다. 퍼가기가 금지된 영상은 임베드로 재생되지 않는다.

## 실행

```bash
npm install
npm run dev        # http://localhost:5173 → [마이크 시작] 또는 [데모]
npm test           # DSP·파이프라인·노래방 단위 테스트
npm run build      # 타입 검사 + 프로덕션 빌드 (dist/)
```

마이크 권한은 `localhost` 또는 HTTPS에서만 동작한다. 브라우저의 에코 제거·노이즈 억제·자동 게인은 분석을 왜곡하므로 꺼서 요청한다.

## 구조

```
마이크 / 파일 / 합성 데모
   │  AudioWorklet (128샘플 블록)                      src/audio/
   ▼
Framer — 2048샘플 프레임, 1024 hop (~47fps)             src/core/framer.ts
   ▼
Pipeline — Analyzer를 의존 순서로 실행 → Features      src/core/pipeline.ts
   │   level → pitch → formants → vocalTract
   │   spectrum
   ▼
Visualizer — requestAnimationFrame마다 렌더           src/viz/
   튜너 · 음정 궤적 · 성도 모양 · 모음 공간(F1/F2) · 스펙트로그램
```

| 경로 | 내용 |
|---|---|
| `src/core/types.ts` | `Frame`, `Features`, `Analyzer`, `Visualizer` 인터페이스 — 확장의 기준점 |
| `src/dsp/` | 순수 함수 DSP: FFT, YIN, LPC(Levinson-Durbin), Wakita 단면적, 다운샘플, 음이름 변환 |
| `src/dsp/synth.ts` | 소스-필터 모음 합성기 (정답을 아는 테스트·데모 신호) |
| `src/dsp/tube.ts` | Kelly-Lochbaum 음향관 시뮬레이터 (단면적 → 소리). 역추정 검증용 정답 생성기이자, 이후 분석-합성 역추정의 렌더러 |
| `src/analyzers/` | 파이프라인 단계. `createDefaultPipeline()`이 1단계 묶음을 만든다 |
| `src/karaoke/` | 노래방: 멜로디 모델, MIDI 파서, 오디오 멜로디 자동 추출(Web Worker), 실시간 코치, 재생 시계(유튜브/오디오/스톱워치), 유튜브 링크 파서 |
| `src/viz/` | 캔버스 시각화 |
| `tests/` | Vitest — 사인파/합성 모음/음향관 시뮬레이션으로 정확도 검증 |

DSP와 파이프라인은 브라우저 API에 의존하지 않으므로 Node(테스트), 오프라인 분석, Web Worker로 옮기기 쉽다.

## 확장: 새 분석기 추가

1. `src/core/types.ts`의 `Features`에 키와 결과 타입 추가 (예: `glottal?: GlottalFeature`)
2. `Analyzer<'glottal'>` 구현 — `requires`에 필요한 선행 결과(예: `['pitch']`)
3. `createDefaultPipeline()`에 등록 → 실행 순서는 의존성으로 자동 정렬
4. 결과를 그릴 `Visualizer` 추가 후 `main.ts`에서 `addVisualizer`

같은 `Features` 키를 내놓는 한 구현은 교체 가능하다. 예: `PitchAnalyzer`(YIN) → PESTO/SwiftF0 신경망, `VocalTractAnalyzer`(Wakita) → 신경망 역추정기.

## 현재 구현 (1단계)과 검증 결과

| 기능 | 방법 | 검증 |
|---|---|---|
| 음정·센트 | YIN (~22kHz로 다운샘플) | 82–988Hz 사인파 3cent 이내, 합성 모음 5cent 이내 |
| 포먼트 | LPC 포락선 피크 (11kHz, 차수 13) | 5개 모음 F1/F2 12% 이내 (실측 대부분 5% 이내) |
| 성도 단면적 | Wakita(1973) LPC 무손실 음향관 | Kelly-Lochbaum 시뮬레이션 신호에서 형태 상관 r > 0.95 |
| 시각화 | 튜너, 음정 궤적(목표 음 지정), 성도 프로파일, F1-F2 모음 공간, 스펙트로그램+포먼트 | 브라우저에서 데모·가짜 마이크로 동작 확인 |

### 알려진 한계

- **성도 단면적**: Wakita 모델은 손실이 성문에만 있다고 가정한다. 실제 목소리(손실이 성도 전체에 분포, 음원 스펙트럼 기울기 변화)에서는 모양이 왜곡되고 구간별 지그재그가 생긴다. 시뮬레이션 신호에서는 정확하지만 실제 음성에서는 "대략적 경향" 수준이다 → 3단계에서 대체 예정.
- **고음**: F0가 높으면(대략 500Hz 이상) 배음 간격이 넓어 포먼트/성도 추정이 부정확해진다.
- 마이크 특성과 방 울림의 영향을 보정하지 않는다.

## 안드로이드 앱

```
android/
  core/   순수 Kotlin (안드로이드 의존성 없음): DSP, VoiceAnalyzer, MIDI, 멜로디 추출, KaraokeCoach — JVM 단위 테스트
  app/    Jetpack Compose UI: 노래방 탭(유튜브 WebView + 음정 막대), 발성 분석 탭(튜너·음정 기록·성도 모양)
```

- `core`는 웹의 `src/dsp`, `src/karaoke`와 같은 알고리즘을 Kotlin으로 옮긴 것이고, 같은 기준(사인파, 합성 모음, 합성 혼합음)으로 테스트한다.
- 유튜브 앱 모드: `OverlayService`(마이크 포그라운드 서비스 + `TYPE_APPLICATION_OVERLAY` Compose 창) + `MediaSessionClock`(`MediaSessionManager`, 알림 접근 필요). 필요한 권한: 마이크, 다른 앱 위에 표시, (선택) 알림 접근. APK로 직접 설치한 경우 Android 13+에서는 알림 접근 전에 [앱 정보 → ⋮ → 제한된 설정 허용]이 필요할 수 있다.
- 마이크: `AudioRecord`(48kHz float) → `Framer` → `VoiceAnalyzer`. 에코 제거를 켜면 `VOICE_COMMUNICATION` 소스와 `AcousticEchoCanceler`를 쓰고, 끄면 가공되지 않은 소스(`UNPROCESSED`, 미지원 기기는 `VOICE_RECOGNITION`)를 쓴다.
- 오디오 파일 디코딩: `MediaExtractor`/`MediaCodec` → 모노 PCM → `MelodyExtractor`
- 요구 사항: minSdk 26, compileSdk 37.2, AGP 9.5, Kotlin 2.5, Compose BOM 2026.12

```bash
cd android
./gradlew :core:test                 # DSP·노래방 로직 (JVM)
./gradlew :app:testDebugUnitTest     # Robolectric으로 실제 Compose 화면 구성 검사
./gradlew :app:assembleDebug         # app/build/outputs/apk/debug/app-debug.apk
```

Android SDK 경로는 `ANDROID_HOME` 또는 `android/local.properties`의 `sdk.dir`로 지정한다. Android Studio에서는 `android/` 폴더를 열면 된다.

## 로드맵

- **2단계 — 성대(음원) 지표**: IAIF 성문 역필터링 → 열림 비율(OQ)·NAQ, H1–H2, CPP(S) 기반 기식성/압착 게이지, HNR. 음량·F0 의존성 보정.
- **3단계 — 역추정 모델**: `tube.ts`(또는 VocalTractLab/CHIMERA급 물리 모델)로 (파라미터, 소리) 쌍을 대량 생성해 신경망을 학습 → 실시간 성대·성도 파라미터 추정. 발성 기법 분류(VocalSet: 흉성/가성/벨팅/브레시/프라이).
- **4단계 — 검증**: EGG(전기성문파형) 동시 녹음으로 성대 지표 정확도 측정.
- 성능: 분석을 AudioWorklet/Worker로 이전, 핵심 DSP를 Rust→WASM으로.
- 노래방: 가사 싱크(LRC) 표시, 음원 분리 모델(보컬/반주)로 MR에서도 정확한 멜로디 추출, 곡별 싱크 오프셋 저장, 구간 반복 연습.

관련 논문·자료 정리는 [`docs/research.md`](docs/research.md).
