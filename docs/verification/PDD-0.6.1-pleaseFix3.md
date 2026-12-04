# PDD 0.6.1-pleaseFix3 검증 보고서 (IDS 1.0.18 §48)

## 기준과 입력
- 기준 소스는 0.6.1-pleaseFix2 (IDS 1.0.17 §47)이다.
- 입력은 pleaseFix2 인게임 시험의 사용자 보고와 GPT 로그 요약이다. 로그는 73 MB라 원본은 받지 못했다.
  1. 아직 접촉 중인 Plot에 다른 Plot이 충돌하면 승인이 거절된다.
  2. 미끄러지는 도중 마찰 중인 정적 블록에 F가 승인된다. 바닥→벽, 벽→바닥 파괴는 의도대로였다.
- 다음 원칙은 유지한다.
  - SHADOW/병렬 기능은 넣지 않는다.
  - 중복 F/Q 금지.
  - 지속 접촉에서 새 Q 금지.
  - 관측 누락을 분리로 보지 않는다.
  - owner/frame 검사.
  - WAL/Receipt/ApplyId.
  - 미보정 물리값 금지.

## 원인과 보완
| 보고 | 원인 | 보완 | 스위치 |
|---|---|---|---|
| 미끄럼 마찰에 F | GLS gap 시계열과 단일 PRE SAT 보조 증명이 임의 축 SAT 분리를 인정했다. 맞닿아 미끄러지는 블록이 다음 블록으로 넘어가는 접선 거리가 "분리 후 접근"이 되었다. PRE 선속도에는 중력분이 있어 선속도 게이트도 통과했다. **코드와 단위 시험으로 재현했다.** | 새 충돌 권한을 주는 분리는 접촉 법선 축(± 30° 면 축)에서만 측정한다. | `normalSeparation` |
| 접지 Plot 피격 거절 | 접지 Plot의 World 접촉 기록이 poll 상한 100을 채웠다(시험 47.8%). 첫 충돌 틱의 Plot–Plot 기록이 잘리고, 다음 틱 기록은 `CONTACT_BEGAN_PREVIOUS_TICK`으로 거절되었다. **코드 경로로 도출했고 로그로는 미확정이다.** | 그 사이 모든 poll이 포화였고 Pair 기록이 없었다는 양성 증거가 있을 때만 이전 틱 접촉 규칙을 면제한다. 나머지 GLS 규칙은 모두 유지한다. | `capOmission` (`gls` 필요) |

새 물리 문턱은 없다. 1/32, 0.15, K=4, 30° 영역 허용각(기존 `ENTER`)을 그대로 쓴다. LEGACY는 변경이 없다.

## 시험 계약 변경
- `PleaseFixTest`에 8개를 추가했다(34 → 42).
  - §48.1 3개. 바닥 미끄럼 재현(법선 gap 0 대 SAT 0.5), 실제 법선 접근 유지, 실제 PRE pose 미끄럼 시계열이 증명되지 않음을 검사한다. 롤백 시 1.0.17 동작 재현도 포함한다.
  - §48.2 5개.
- 모드 게이트 시험에 `normalSeparation`, `capOmission`을 추가했다.
- 기존 시험의 단언과 기대값은 수정하지 않았다. 삭제도 없다.
- `PleaseFixSettings` 6인자 생성자는 유지했다(§48 스위치 on).
- 정적 계약:
  - EXPECTED_TESTS를 1142로 바꿨다.
  - 버전, README, JAR 이름을 갱신했다.
  - pleaseFix3 배선 검사를 추가했다(normalAxisGap, CapOmission, 차원별 포화 틱 기록, Pair 기록 틱).

## 실제 실행 결과 (AI 컨테이너, Java 21, Gradle 8.10.2 wrapper, `--offline`)
명령: `./gradlew clean test check build --no-daemon --offline` → **BUILD SUCCESSFUL**

| 태스크 | 모드 | 결과 |
|---|---|---|
| `test` | LEGACY | 1142 / 1142 PASS |
| `pleaseFixActualTest` | EXPERIMENTAL | 180 / 180 PASS |
| `solomonSolve2ActualTest` | EXPERIMENTAL | 70 / 70 PASS |
| `duoDcrtTest` (log ON) | LEGACY | 429 / 429 PASS |
| `duoDcrtLogOffTest` | LEGACY | 429 / 429 PASS |
| `pddReleaseContract`, `pddWiringContract` | static | PASS |
| `jar` | - | `build/libs/physical-destroy-deform-0.6.1-pleaseFix3.jar` |

정적 검사 결과:
- `python3 scripts/check-duperfix-contract.py`: PASS (1142 @Test, 160 files).
- `python3 scripts/check-superfix-assertions.py`: PASS.

GitHub Actions와 인게임 검증은 실행하지 않았다.

## 변경 파일
수정 15개, 추가 2개. 삭제는 없다.

### 수정
- `README.md`
- `build.gradle`
- `scripts/check-duperfix-contract.py`
- `scripts/check-superfix-assertions.py`
- `scripts/pleasefix-jvm-args.txt`
- `scripts/run-pleasefix-test.sh`
- `scripts/run-pleasefix-test.bat`
- `src/main/java/com/physicaldestroydeform/PhysicalDestroyDeform.java`
- `src/main/java/com/physicaldestroydeform/collision/DcrtContactBatch.java`
- `src/main/java/com/physicaldestroydeform/collision/DirectionalContactRegions.java`
- `src/main/java/com/physicaldestroydeform/collision/GeometricLookbackSeparation.java`
- `src/main/java/com/physicaldestroydeform/collision/PleaseFixSettings.java`
- `src/main/java/com/physicaldestroydeform/collision/RealFixRuntimeBridge.java`
- `src/main/resources/META-INF/neoforge.mods.toml`
- `src/test/java/com/physicaldestroydeform/collision/PleaseFixTest.java`

### 추가
- `docs/PDD-1.0.18-Integrated-Design-Specification.md`
- `docs/verification/PDD-0.6.1-pleaseFix3.md`

## 사용자 인게임 검증
JVM 인수(`bash scripts/run-pleasefix-test.sh args`):
```
-Dpdd.rootfix3.mode=EXPERIMENTAL -Dpdd.logs=ALL -Dpdd.rog.enabled=true -Dpdd.diagnostics.mode=DEBUG -Dpdd.rootfix3.diagnostics=true -Dpdd.rog.maxPerTick=192 -Dpdd.rog.maxCharsPerTick=131072 -Dpdd.rootfix3.summaryTicks=200 -Dpdd.pleasefix.gls=true -Dpdd.pleasefix.regionIsolation=true -Dpdd.pleasefix.capArmedRetention=true -Dpdd.pleasefix.partialComponents=true -Dpdd.pleasefix.routeMerge=true -Dpdd.pleasefix.glsRearm=true -Dpdd.pleasefix.normalSeparation=true -Dpdd.pleasefix.capOmission=true
```
- 시작 로그에서 `[PDD-PLEASEFIX] phase=START PDD-0.6.1-pleaseFix3/IDS-1.0.18 {…,normalSeparation=true,capOmission=true}`를 확인한다.
- 시나리오 1(접지 Plot 피격):
  - 바닥에 놓인 Plot에 다른 Plot을 빠르게 충돌시킨다.
  - `PROVED_CAP_OMITTED_FIRST_RECORD` 또는 `PROVED_REARM_CAP_OMITTED`가 나오고 Plot–Plot 승인이 늘어야 한다.
  - 여전히 거절되면 그 시각 전후의 다음 줄을 추출해 달라. 원인 확정에 필요하다.
    - `REGION`, `PRE_GAP`, `GLS`, `GLS_REARM` 거절 사유.
    - `PRE_GAP_DETAIL`.
    - `DCRT_OBSERVATION_UNKNOWN`.
    - `PLOT_BUDGET`.
    - `NATIVE_CAP_AFFECTED_PAIR`.
- 시나리오 2(미끄럼):
  - 바닥 위를 길게 미끄러뜨린다. 바닥 블록 손상이 사라져야 한다.
  - 미끄러지다 벽에 부딪히거나 벽을 타다 바닥에 떨어지는 경우는 지금처럼 파괴되어야 한다.
- 비교용 롤백: `--rollback=normalSeparation` 또는 `--rollback=capOmission`.

## 한계 (미구현 / 미검증)
- §48.2 원인은 로그로 확정하지 못했다(요약본에 Plot–Plot 거절 사유 분포가 없음).
- 단일 PRE 법선 투영 > 1/32 + 선속도 게이트(1.0.15 경로)는 그대로다. 미끄럼 중 1/32 이상 실제로 튀었다가 다시 닿으면 법선 충돌로 승인될 수 있다.
- 실제 블록 이동 변형 0건, 물리 운동 보정 미완료, 국소 평면 gap(`NO_PLANAR_WORLD_FOOTPRINT`)은 이번 범위가 아니다.
