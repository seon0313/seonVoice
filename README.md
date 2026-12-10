# seonVoice

마이크로 들어온 목소리를 분석해 **음정·공명(포먼트)·성도 모양**을 실시간으로 시각화하는 발성/음정 교정 도구.
물리 기반 음성 합성기(예: CHIMERA, VocalTractLab)가 "성대·성도 → 소리"를 만든다면, seonVoice는 그 반대인 **"소리 → 성대·성도 상태"를 역추정**하는 것을 목표로 한다.

> 성도 모양은 소리로부터 역추정한 근사치이며 의료적 진단 용도가 아니다.

## 실행

```bash
npm install
npm run dev        # http://localhost:5173 → [마이크 시작] 또는 [데모]
npm test           # DSP·파이프라인 단위 테스트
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

## 로드맵

- **2단계 — 성대(음원) 지표**: IAIF 성문 역필터링 → 열림 비율(OQ)·NAQ, H1–H2, CPP(S) 기반 기식성/압착 게이지, HNR. 음량·F0 의존성 보정.
- **3단계 — 역추정 모델**: `tube.ts`(또는 VocalTractLab/CHIMERA급 물리 모델)로 (파라미터, 소리) 쌍을 대량 생성해 신경망을 학습 → 실시간 성대·성도 파라미터 추정. 발성 기법 분류(VocalSet: 흉성/가성/벨팅/브레시/프라이).
- **4단계 — 검증**: EGG(전기성문파형) 동시 녹음으로 성대 지표 정확도 측정.
- 성능: 분석을 AudioWorklet/Worker로 이전, 핵심 DSP를 Rust→WASM으로.

관련 논문·자료 정리는 [`docs/research.md`](docs/research.md).
