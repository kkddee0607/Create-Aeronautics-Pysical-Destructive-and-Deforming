# PDD 0.6.1-pleaseFix2 검증 보고서 (IDS 1.0.17 §47)

## 기준
- 0.6.1-pleaseFix (IDS 1.0.16 §46) 전체 소스.
- 입력: 사용자 인게임 `latest.log`와 "기능은 실제로 인게임에선 작동하지 않았어"라는 보고.
- 원칙: SHADOW와 병렬 기능은 넣지 않는다. 기존 안전 규약을 유지한다.
  - 중복 F/Q 금지.
  - 지속 접촉에서 새 Q 금지.
  - 관측 누락을 분리로 보지 않는다.
  - owner/frame 검사.
  - WAL/Receipt/ApplyId.
  - 미보정 물리값 금지.

## 로그 분석 (요약. 수치 전체는 IDS 1.0.17 §47.0)
- **기능은 로드되고 작동했다.**
  - 시작 로그: `[PDD-PLEASEFIX] phase=START PDD-0.6.1-pleaseFix/IDS-1.0.16 {actual=true,…}`.
  - GLS 증명 14건(승인 3건), cap ARMED 유지 11건.
  - World 195 break / 284 damage, Plot 96 break / 147 damage.
- **승인 14건은 모두 Plot–World**였고, 대부분 Plot이 공중에 떠 있을 때(`CANDIDATE_FULL_PAIR_ARMED`)였다. 접지 상태에서는 사실상 승인되지 않았다.
- **원인 1: 경로 모호 교착.** Region 판정의 95%(35,432 / 37,248)가 `ROUTE_AMBIGUOUS_MULTIPLE_PRIOR_REGIONS`였다. 같은 방향의 옛 Region들이 매 틱 격리되어 그 접촉 지점은 영원히 판정되지 않았다.
- **원인 2: 재무장 불가.**
  - 국소 평면 gap이 100% `NO_PLANAR_WORLD_FOOTPRINT`였다.
  - 그래서 한 번 접촉한 Region은 12.7~24.6 b/s의 재충돌도 `NO_SHAPE_AUDIT|APPROACHING|IMPACT_F`로 거절되었다.
- **정당한 거절:**
  - GLS 거절 363건은 정지·지속 접촉이었다(NO_SEPARATION_IN_LOOKBACK, CONTACT_BEGAN_PREVIOUS_TICK, CONTACT_TIME_AMBIGUOUS).
  - Plot–Plot 접촉은 0.26 b/s와 0.05 b/s의 정지·저속 접촉뿐이었다.

## 보완
| 원인 | 보완 | 스위치 |
|---|---|---|
| 경로 모호 교착 | 후보 Region들을 최신 Region 하나로 보수적 병합한다(소비 OR, 최신 Credit, 모두 ARMED가 아니면 gap 사슬 초기화). PENDING은 병합하지 않는다. | `routeMerge` |
| 재무장 불가 | GLS + 2틱 연속 분리 인증(ARMED와 같은 2표본)으로 소비·관측 Region을 재무장한다. | `glsRearm` (`gls` 필요) |
| 진단 부족 | `PRE_GAP_DETAIL`에 `gls=` 요약을 추가하고, `PLEASEFIX_ROUTE_MERGED`와 `PLEASEFIX_GLS_REARM(_REJECTED)` 추적을 추가했다. | - |

새 물리 문턱은 없다(1/32, 0.15, 0.25, K=4 유지). LEGACY는 변경이 없다.

## 시험 계약 변경
- `PleaseFixTest`에 8개를 추가했다(26 → 34). 구성:
  - 재무장 4개.
  - 병합 3개.
  - `select` 통합 1개: 병합을 끄면 `ROUTE_AMBIGUOUS`, 켜면 `ROUTE_MERGED_CONSERVATIVE`이고 미승인이다.
- 모드 게이트 시험에 `routeMerge`와 `glsRearm`을 추가했다.
- 기존 시험의 단언과 기대값은 수정하지 않았다. 삭제한 시험도 없다.
- 정적 계약:
  - EXPECTED_TESTS를 1134로 바꿨다.
  - 버전, README, JAR 이름을 갱신했다.
  - pleaseFix2 배선 검사(merge, evaluateRearm, rearmRecords, 스위치)를 추가했다.

## 실제 실행 결과 (AI 컨테이너, Java 21, Gradle 8.10.2 wrapper, `--offline`)
명령: `./gradlew clean test check build --no-daemon --offline` → **BUILD SUCCESSFUL**

| 태스크 | 모드 | 결과 |
|---|---|---|
| `test` | LEGACY | 1134 / 1134 PASS |
| `pleaseFixActualTest` | EXPERIMENTAL | 172 / 172 PASS |
| `solomonSolve2ActualTest` | EXPERIMENTAL | 62 / 62 PASS |
| `duoDcrtTest` (log ON) | LEGACY | 421 / 421 PASS |
| `duoDcrtLogOffTest` | LEGACY | 421 / 421 PASS |
| `pddReleaseContract`, `pddWiringContract` | static | PASS |
| `jar` | - | `build/libs/physical-destroy-deform-0.6.1-pleaseFix2.jar` |

정적 검사 결과:
- `python3 scripts/check-duperfix-contract.py`: PASS (1134 @Test, 160 files).
- `python3 scripts/check-superfix-assertions.py`: PASS.

GitHub Actions와 인게임(Sable Native 실제 충돌) 검증은 실행하지 않았다. 사용자 검증 대상이다.

## 변경 파일
수정 14개, 추가 2개. 삭제는 없다.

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
- `src/main/resources/META-INF/neoforge.mods.toml`
- `src/test/java/com/physicaldestroydeform/collision/PleaseFixTest.java`

### 추가
- `docs/PDD-1.0.17-Integrated-Design-Specification.md`
- `docs/verification/PDD-0.6.1-pleaseFix2.md`

## 사용자 인게임 검증
JVM 인수(`scripts/pleasefix-jvm-args.txt`, `scripts/run-pleasefix-test.sh args`):
```
-Dpdd.rootfix3.mode=EXPERIMENTAL -Dpdd.logs=ALL -Dpdd.rog.enabled=true -Dpdd.diagnostics.mode=DEBUG -Dpdd.rootfix3.diagnostics=true -Dpdd.rog.maxPerTick=192 -Dpdd.rog.maxCharsPerTick=131072 -Dpdd.rootfix3.summaryTicks=200 -Dpdd.pleasefix.gls=true -Dpdd.pleasefix.regionIsolation=true -Dpdd.pleasefix.capArmedRetention=true -Dpdd.pleasefix.partialComponents=true -Dpdd.pleasefix.routeMerge=true -Dpdd.pleasefix.glsRearm=true
```
- 시작 로그에서 `[PDD-PLEASEFIX] phase=START PDD-0.6.1-pleaseFix2/IDS-1.0.17 {…,routeMerge=true,glsRearm=true}`를 확인한다. `pleaseFix/IDS-1.0.16`이 보이면 옛 JAR가 로드된 것이다.
- 기대 변화:
  - `ROUTE_AMBIGUOUS`가 크게 감소한다.
  - `PLEASEFIX_ROUTE_MERGED`가 발생한다.
  - 접지 Plot 재충돌에서 `PLEASEFIX_GLS_REARM`과 `CANDIDATE_GLS_REARM_PROVED`가 발생한다.
  - `actualCredit=true`가 증가한다.
- 정지 접촉이 장시간 유지될 때는 `PLEASEFIX_GLS_REARM_REJECTED`(대부분 `NO_SEPARATION_IN_LOOKBACK`, `REARM_SINGLE_TICK_SEPARATION`)만 나와야 한다. 반복 피해는 0이어야 한다.
- 이전 로그에 없던 시나리오인 **고속 Plot–Plot 충돌**(두 비행체 정면 충돌, 접지 Plot에 고속 Plot 충돌)을 시험해야 한다.
- 시험 후 `scripts/run-pleasefix-test.sh summary <latest.log>`를 실행한다. Windows는 `.bat summary`이다.
- apply 워크플로는 ZIP의 실행 비트를 보존하지 않는다. Linux와 macOS에서는 `bash scripts/run-pleasefix-test.sh …`로 실행한다.
- 비교할 때는 `--rollback=routeMerge` 또는 `--rollback=glsRearm`을 쓴다. Windows는 `set PDD_ROLLBACK=…`이다.

## 한계 (미구현 / 미검증)
- 국소 평면 gap의 `NO_PLANAR_WORLD_FOOTPRINT` 근본 원인은 수리하지 않았다(대안 증명만 추가).
- 고속 Plot–Plot, 부분 면 성분(로그 0회)은 실측하지 못했다.
- Pair 단위 `OBSERVATION_UNKNOWN`(9,328)은 그대로 둔다(Region 경로가 권한).
- 인게임 목표 수치(§46 한계 항목)는 측정하지 않았다.
