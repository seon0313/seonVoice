# 조사 노트: 소리 → 성대·성도 역추정 (2026-12)

## 결론
실현 가능하다. 단, 단일 마이크 신호에서 성도·성대 형상을 복원하는 문제는 해가 유일하지 않으므로(ill-posed)
"정답 복원"이 아니라 "가장 그럴듯한 상태 추정 + 시각화"로 설계한다.

## 계층별 실현 가능성

| 계층 | 성숙도 | 근거 |
|---|---|---|
| 음정(F0)·센트 | 즉시 가능 | PESTO(<10ms 지연), SwiftF0(약 9.6만 파라미터, CPU에서 CREPE 대비 ~42배 빠름), FCPE |
| 포먼트·공명 (모음, 싱어스 포먼트, R1/R2 튜닝) | 가능 | LPC. WinSingad, Jeanneteau et al. 실시간 시각 피드백 연구 |
| 성도 단면적 | 근사 가능 | Wakita 1973 LPC 음향관(실시간 ~20fps 사례: Rossiter·Howard·Downes), 신경망: SPARC(14ch, 화자 무관), ARTI-6(후두·연구개·혀뿌리 6차원, r=0.87) |
| 성대 음원 (OQ, 기식/압착) | 가능하나 노이즈 큼 | IAIF·폐쇄구간 역필터링(Alku), H1-H2(Henrich), CPP/CPPS(음량·F0 영향 보정 필요), NAQ |
| 발성 기법 분류 | 가능 | VocalSet(20명, 17기법) CNN/SSL, CVT 보컬 모드 데이터셋(2026) |
| 성대 실제 형상 | 불가 | 모델 상태의 시각화로 대체 |

## 핵심 접근: 물리 합성기의 역방향 (analysis-by-synthesis)
- 물리 모델: CHIMERA(2026, Rust→WASM, 폐·성대·성도), Pink Trombone, VocalTractLab(19 DOF, 성문 모델 3종)
- 미분 가능 역추정: Südholt et al. DAFx 2023(Pink Trombone 경사하강), VocalTrax / Convolutional VocalTrax(2026), diffTLM(NeurIPS 2026, GPU 주파수영역 관 시뮬레이터, 비볼록성 지적), 배음 창법 역추정(2026)
- 실시간화: 시뮬레이터로 합성 데이터를 대량 생성 → 소리→파라미터 신경망(amortized inversion) → 실제 녹음으로 미세조정

## 리스크
- 노래 중 성대 상태 정답 데이터 부족 → EGG 동시 녹음 필요 (오디오→CQ 추정은 지속 발성 수준 연구만 존재)
- 마이크·방 음향 영향
- 고음에서 음원/필터 분리 곤란
- 교육 용어(CVT 등)와 데이터셋 라벨 불일치

## 참고 문헌
- SPARC: https://arxiv.org/abs/2406.12998
- ARTI-6: https://arxiv.org/abs/2509.21447
- rtMRI 혀 윤곽 역추정: https://arxiv.org/abs/2411.02037 , https://arxiv.org/html/2603.28723v1
- Pink Trombone 신경망 제어: https://arxiv.org/html/2406.14379v1
- Südholt 2023 성도 단면적 경사하강: https://arxiv.org/abs/2307.04702
- Convolutional VocalTrax: https://arxiv.org/pdf/2611.17181
- diffTLM: https://arxiv.org/pdf/2609.36737
- 배음 창법 미분 역추정: https://arxiv.org/html/2606.04943
- DDSP 리뷰: https://arxiv.org/pdf/2308.15422
- 성문 역필터링 비교(Alku): https://arxiv.org/pdf/2001.00840.pdf
- Henrich H1-H2/OQ: https://www.ee.columbia.edu/~dpwe/papers/HenAD01-glottal.pdf
- CPPS 노래 분석: https://pubmed.ncbi.nlm.nih.gov/35000836/
- JSLHR 2026 CPP/H1-H2와 성문 생리: https://pubs.asha.org/doi/10.1044/2026_JSLHR-25-00797
- 오디오→CQ(GRU): https://koreascience.kr/article/JAKO202422157618463.pdf
- 음성→EGG 변환: https://arxiv.org/pdf/1903.12248 , EGGCodec: https://arxiv.org/pdf/2508.08924
- 노래 긴장도 예측(JSLHR 2026): https://pubs.asha.org/doi/10.1044/2026_JSLHR-25-01016
- PESTO: https://arxiv.org/abs/2508.01488 , FCPE: https://arxiv.org/html/2509.15140v1 , SwiftF0: https://arxiv.org/html/2508.18440v1
- 실시간 LPC 단면적 표시: https://researchportal.hkust.edu.hk/en/publications/a-real-time-lpc-based-vocal-tract-area-display-for-voice-development/
- Shah 2007: https://www.isca-archive.org/interspeech_2007/shah07_interspeech.pdf
- WinSingad: https://en.wikipedia.org/wiki/Winsingad
- Jeanneteau (R2 튜닝 피드백): https://www.phys.unsw.edu.au/jw/reprints/Jeanneteau.pdf
- 실시간 발성 훈련 도구: https://arxiv.org/pdf/1909.03650.pdf
- 가창 평가 30년 서베이: https://arxiv.org/html/2601.12153v1
- VocalSet 기법 분류: https://arxiv.org/pdf/2206.12230 , https://arxiv.org/pdf/2306.12714
- 보컬 모드 데이터셋: https://arxiv.org/html/2601.18339v1
- 소프라노 rtMRI: https://www.ncbi.nlm.nih.gov/pmc/articles/PMC8273971/
- VocalTractLab: https://vocaltractlab.de/
- CHIMERA 소개: https://www.soundverse.ai/blog/article/chimera-vocal-synth-viral-tiktok-instagram
