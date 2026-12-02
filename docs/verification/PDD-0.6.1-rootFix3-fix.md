# PDD 0.6.1-rootFix3-fix — 최신 main rootFix3 보완 개발·검증 보고

2026-12-03. **TEST-APPLY 후보.** 커밋·푸시·PR·Actions 실행 없음. Apply용 전체 소스 ZIP으로 제공한다.

## 0. 한눈에 보기 (쉬운 설명)

**무엇을 하는 기능인가.** 두 물체가 부딪히면 Sable 물리 엔진이 "닿았다"는 기록(Native record)을 남긴다. 그런데 그 기록만으로는 *새로 부딪힌 것*인지, *계속 닿아 있는 것*(바닥에 놓인 상태, 벽을 미는 상태)인지 알 수 없다. 그래서 PDD는 "부딪히기 직전에 실제로 떨어져 있었는가"를 증명해야만 피해를 준다.

**기존 방식(LEGACY)의 약점.** 현재 틱의 *가장 이른 한 순간*만 보고 간격이 1/32블록보다 크면 "떨어져 있었다"고 인정했다. 빠르게 날아온 물체는 그 한 순간에 이미 파고들어 있고(간격 음수), 천천히 다가온 물체는 그 순간 간격이 1/32보다 작다. 둘 다 진짜 충돌인데 거절된다.

**rootFix3(최신 main)가 시도한 것.** 직전 틱까지 여러 순간을 이어서 보고 "떨어져 있다가 → 다가와서 → 닿았다"를 증명하는 연속 PRE 증명을 넣었다. 방향은 맞지만, 실제로 컴파일·테스트해 보니 다음 결함이 있었다.

| 결함 | 왜 문제인가 (인과) | 증거 |
|---|---|---|
| ① 접근 속도를 **마지막 PRE**에서 측정 | 빠른 충돌은 첫 substep에서 엔진이 이미 멈춰 세운다. 마지막 PRE 속도는 0에 가깝다 → "접근하지 않음"으로 거절. 로그의 Plot–Plot(F 25,985.65, closing 20.16, gap −0.07702) 사건이 정확히 이 경우 | `RootFix3LatestMainDefectTest` 수정 전 실행: `reason=NOT_CLOSING ==> expected APPROVED but was REJECTED` |
| ② 직전 틱에 이미 시작된 접촉을 검사하지 않음 | 100 record 포화로 최초 기록이 빠진 뒤 계속 닿아 있으면, 2틱 전 분리 기록을 근거로 **늦게** 새 충격으로 승인될 수 있다(지시서 3.6이 금지한 경우) | 같은 테스트의 두 번째 사례 |
| ③ 운동 잔차를 충격 구간에도 적용 | 부딪힌 substep은 속도가 급변하므로 "속도×시간 ≠ 이동량"이 당연하다. 이를 오차로 보면 진짜 충돌이 모두 UNCERTAIN | 코드 검토(평균 속도 20→0 구간 잔차 ≈0.25블록) |
| ④ 전역 형상 revision 하나 | 월드 어디서든 블록 하나 바뀌면(작물·물·레드스톤) 모든 이력이 무효 → 실제 서버에서 거의 항상 UNCERTAIN. 반대로 마지막 PRE 이후 목격 블록이 바뀐 경우는 못 잡음 | 코드 검토 |
| ⑤ EXPERIMENTAL이 기존 Region 자격·법선·0.15 게이트를 우회 | IDS 1.0.12 본문("Region·Episode·0.25 재무장 유지")과 지시서 9장에 어긋남. 법선은 F 방향 증명에도 쓰이므로 피해 계약 변경 | 코드 검토(`continuous::permits`가 `history.eligible` 대체, PRE 없는 법선 검증) |
| ⑥ 보정 전 SHADOW가 판단을 전혀 하지 않음 | 보정값이 NaN이면 첫 줄에서 `CALIBRATION_MISSING` → 1차 인게임 시험에서 비교 자료가 0. 보정값을 정할 근거(잔차·간격 계열)도 로그에 안 나옴 | 코드 검토 |
| ⑦ 독립 예산(12 Pair/틱)을 정지 접촉 Pair가 먼저 소비 | 바닥에 놓인 Plot이 많으면 실제 충돌 Pair가 매 틱 굶는다 | 코드 검토 |

**이번 rootFix3-fix가 한 일.** 위 결함을 고치고, 지시서 4·8장의 빠진 진단(속도 단위·각속도 좌표계 판별, 정지 접촉 분포, 비교 원장, 시험 구간 마커, `NO_SHAPE_AUDIT` 실제 원인, `ROUTE_AMBIGUOUS` 상세, 법선 시간 정합)을 추가했다. 기본 모드는 그대로 SHADOW라서 **실제 게임 판정·피해·저장은 기존 알고리즘과 같다.**

## 1. 기준과 소스 확보

- 기준: GitHub `origin/main` **`339c268ffde4b44060278925c87b4afad5705eeb`** (0.6.1-rootFix3, ZIP Apply). 그 직전 `e9a3108`(rootFix-rogFix).
- 이 환경에서 `git fetch`로 최신 main을 받아 그 위에 작업했다. 기준선 실측: 최신 main 그대로 `./gradlew test` → **1009/1009 통과**(이전 인계 문서의 "컴파일·JUnit 미실행"을 이번에 실제로 확인).
- Sable: `sable-common-1.21.1-2.0.6.jar` 바이트코드(javap)와 공식 Maven의 `sable-sable_rapier-1.21.1-2.0.6-sources.jar`(Java 소스) 확인. Create/Aeronautics JAR: 이 환경에서 `maven.createmod.net` 접근 불가. 이번 변경은 Create/Aeronautics API를 사용하지 않는다(기존 `MoveSafety`의 리플렉션 경로 불변).
- 원본 rootFix-rogFix 인게임 로그는 저장소·환경에 없어 수치(245건 등)를 원본과 재대조하지 못했다. 해당 거절을 만든 **코드 경로**는 소스로 확인했다.

## 2. 확인된 API / 미확인 API

| 항목 | 상태 | 근거 |
|---|---|---|
| substep Δt = `0.05 / substepsPerTick` | **확인** | `SubLevelPhysicsSystem.tickPipelinePhysics` 바이트코드; `RapierPhysicsPipeline.physicsTick` javadoc "time step of this physics substep [s]" |
| `substepsPerTick` 기본 2, 서버 설정 `SUB_LEVEL_SUBSTEPS_PER_TICK` | **확인** | `PhysicsConfigData` 생성자·`updateFromConfig` |
| `getConfig()`, `getPartialPhysicsTick()=(currentSubstep+1)/substeps` | **확인** | 바이트코드 |
| PRE 캡처 시점: `prePhysicsTick` 이벤트 직후, 큐 힘 적용·solver 전 | **확인** | 바이트코드 + 기존 Mixin |
| Native 기록은 모든 substep 후 `postPhysicsTicks → clearCollisions`에서 한 번에 수집, substep 번호 없음 | **확인** | `RapierPhysicsPipeline.processCollisionEffects` 소스 |
| 접촉점 = 회전점(질량중심) 기준 local, `add()`에서 rotationPoint=COM | **확인** | 소스 |
| 선속도 m/s·각속도 rad/s | **부분**: `addLinearAngularVelocities` 주석만. `getLinearVelocity/getAngularVelocity` 자체에는 단위 주석 없음 | 소스 |
| 각속도 좌표계(월드/바디) | **미확인** → `KINEMATICS|ANGULAR_FRAME_FIT` 진단으로 판별 | Native 바이너리만 존재 |
| Rapier fork의 contact skin·prediction distance·force 단위 | **미확인** | Native 소스 미확보 |
| manifold `local_n1/local_n2`가 한 시점의 상대 pose로 계산됨 | Rapier 일반 규약, **fork 미확인** → `NORMAL_TIME_FIT` 진단 | — |

## 3. 구현 (알고리즘과 호출 흐름)

### 3.1 연속 PRE 증명 결정 (`RootFix3Continuity`, IDS §R3F-1·2)

쉬운 그림: 같은 두 블록(목격 블록)의 간격을 *직전 틱의 모든 substep → 현재 틱의 모든 substep → 틱 끝(Effect)* 순서로 줄 세운다. 현재 틱에서 간격이 `separation` 이하인 순간은 모두 "여기서 부딪혔을 수도 있는 순간"이다(기록에 substep 번호가 없으므로 하나를 고르지 않는다). 각 순간마다:

1. 거꾸로 걸어가 처음 만나는 `간격 > separation` 순간 = **분리 증거**. 같은 Region 키에서 이미 본/쓴 것보다 새로워야 한다.
2. 그 사이에 **직전 틱의 확실한 접촉**(`간격 ≤ touch`)이 있으면 → 오래된 접촉(`CONTACT_BEGAN_PREVIOUS_TICK`, 거절).
3. 분리 전에 확실한 접촉이 있었으면 → 튕김/진동(`EXISTING_CONTACT`, 거절).
4. **분리 순간의 접근 속도**가 기존 0.15 이상이어야 한다(충격이 해소되기 전 속도).
5. 분리부터 첫 접촉까지의 자유 비행 구간만 운동 잔차를 검사한다.
6. 간격이 줄어든 양이 측정 속도로 갈 수 있는 거리 안이어야 한다(순간이동·단위 오류 방지).

모든 후보 순간이 통과해야 승인, 일부만 통과하면 `CONTACT_TIME_AMBIGUOUS`(불확정). `touch < 간격 ≤ separation`은 "다가오는 중" 대역이라 저속 접근이 직전 틱에 이 대역에 들어간 것을 오래된 접촉으로 오판하지 않는다.

### 3.2 목격 블록 시계열 (`DcrtContactBatch.continuousProbe`, `projectedGap`)

- 각 순간의 간격 = 그 순간 양측 pose로 기존 1/32 판정과 **같은 모서리 투영**. 양수 투영 간격은 어느 축에서든 실제 거리의 하한이라 회전 중에도 건전하다.
- 과거 순간의 pose가 쓸 수 없으면(본체 부재·회전점 변경 등) 그 이전 이력만 잘라낸다. 현재 틱 순간이 쓸 수 없으면 프로브 무효.
- Effect pose(틱 종료 상태)를 마지막 순간으로 추가한다. 없으면 만들지 않는다.
- 운동 잔차 = `|ΔCOM − v_next·dt|`(반암시적 적분)와 사다리꼴 중 작은 값. 어느 규약이 맞는지는 운동학 진단으로 확인한다.

### 3.3 섹션 단위 형상 시계 (`RootFix3ShapeRevision`, §R3F-3)

블록이 바뀔 때 그 블록이 있는 16×16×16 섹션에만 순번을 찍는다. 각 PRE는 캡처 순번을 갖고, 목격 블록 섹션이 그 뒤 찍혔으면(지금의 형상 기준) 그 순간은 무효. 다른 곳의 블록 변화는 영향이 없다. 표가 가득 차거나 위치를 모르는 변경은 이전 전체를 무효로 한다(안전한 쪽).

### 3.4 모드와 호출 흐름 (`RealFixRuntimeBridge`)

```
틱 시작: rootFix3.begin(PRE 링 갱신, 운동학 표본)
Pair마다:
  EXPERIMENTAL인데 보정·증빙 미충족 → 기존과 같이 Q=0(ROOTFIX3_UNVERIFIED_*)
  isNewCandidate = 기존 분류(최초 관측·새 방향·접근)  ← Plot 5 슬롯 의미 그대로
  슬롯 부족 → 원래 증거로 대기열(신규 증명도 이때 실행하지 않음)
  rootFix3.evaluate(후보만 독립 예산 사용 / 비후보는 REST 표본 ≤2개/틱)
  EXPERIMENTAL이고 독립 예산 소진 → 원래 증거로 대기열
  DcrtContactBatch.select(SHADOW·LEGACY: null = 기존 경로 그대로, EXPERIMENTAL: 보고서)
  Credit 판정(기존) → rootFix3.compare(비교 원장/상세)
틱 끝: rootFix3.endTick(주기 요약)
종료: [PDD-ROOTFIX3] phase=STOP + 원장·분포 전체
```

EXPERIMENTAL에서 `select`가 바꾸는 것은 `provedContinuousRecords` 한 곳뿐이다: 기존 `provedRecords`와 같은 사전 검사(capture·법선·pose·목격 블록, 같은 순서와 읽기), 지역 2-gap 인증서(`PRIOR_REGIONAL_GAP`)와 full-pair ARMED 경로는 공유, **1/32 단일 순간 검사만** 연속 증명 `permits`로 대체, 최초 PRE 0.15 접근은 그대로.

### 3.5 SHADOW 독립성

- SHADOW는 `select`에 `null`을 넘겨 기존 경로를 그대로 탄다(테스트로 고정). 신규 증명은 자기 PRE 링, 자기 Region 소비 장부(가상), 자기 예산, 자기 블록 읽기 batch(읽기 전용)를 쓴다. Credit·Episode·Region·F/Q·Stress·월드 상태에 쓰지 않는다.
- PROVISIONAL(보정 전) 판정은 `permits()`가 항상 거짓 — 어떤 경로로도 권한이 되지 않는다(테스트 고정).
- 한계: SHADOW는 같은 관측 입력에 대한 판정 비교이지, 가상 피해가 반영된 별도 세계 시뮬레이션이 아니다. 기존 판정과 갈린 Region은 이후 상태가 실제와 다를 수 있다.

## 4. 기존 규약: 변경·유지·제거

| 규약 | LEGACY / SHADOW 권한 | EXPERIMENTAL |
|---|---|---|
| PRE gap > 1/32 (최초 PRE 한 순간) | 유지 | 연속 증명으로 대체(유일한 변경) |
| 접근 0.15 (최초 PRE 선속도) | 유지 | 유지 + 분리 순간 0.15 추가 |
| Native 반대 법선 0.98, 모든 PRE 회전 11.46° | 유지 | **유지**(최신 main의 완화를 되돌림) |
| Region 자격·consumed·0.25 2회 재무장 | 유지 | **유지**(최신 main의 우회를 되돌림) |
| Plot당 5 슬롯, 대기 64·3틱 | 유지 | 유지(독립 예산 소진도 대기열 사용) |
| Pair·틱 Credit 1회, 2-frame F, 측별 F/Q, Stress, 저장 | 유지 | 유지 |

제거한 규약: 최신 main의 "샘플 간 전역 revision이 다르면 무효" 규칙(섹션 시계로 대체, 테스트 1건 계약 변경 명시).

## 5. 진단 (지시서 4·8장)

| 로그 | 내용 |
|---|---|
| `[PDD-ROOTFIX3-LEDGER] rule=COMPARE` | `LEGACY_APPROVED/NEW_APPROVED`, `LEGACY_APPROVED/NEW_REJECTED`, `LEGACY_REJECTED/NEW_APPROVED`, `LEGACY_REJECTED/NEW_REJECTED`, `NEW_UNCERTAIN|…`, `NEW_BUDGET_EXHAUSTED|…`, `…/NEW_APPROVED_BELOW_Q`, `NOT_COMPARABLE|NOT_A_NEW_IMPACT_CANDIDATE`. PROVISIONAL 판정은 `PROVISIONAL|` 접두 |
| `rule=VERDICT / CANDIDATE / LADDER` | 판정·사유, 후보 순간별 결과, 분리 문턱 사다리(1/32~1/512)별 판정 수 |
| `rule=REST / REST_LADDER` + `[PDD-ROOTFIX3-DIST] REST|…` | 정지·압착·미끄러짐 계열 표본의 간격, 침투 깊이, 간격 진폭, 최대 접촉 전 간격, closing, Native F, 잔차. **사다리 PROVED 수 = 그 문턱에서의 오승인 위험** |
| `rule=KINEMATICS` + `DIST KINEMATIC|…` | `|ΔCOM−v_next·dt|/|ΔCOM|`, 사다리꼴 오차 구간, `ANGULAR_FRAME_FIT=WORLD/BODY/BOTH/NEITHER` |
| `[PDD-ROOTFIX3-COMPARE]` | Pair, Region 해시, Episode, 물리 틱, F, 허용 F, 기존 사유, 기존 지역 판정, 신규 사유, 순간별 `간격@선closing/점closing`(`P1x`=직전 틱, `Tx`=현재 틱, `E`=Effect), 후보, 사다리, 가상 Credit ID |
| `[PDD-ROOTFIX3-MARK]` | `/pdd mark <이름>` 이후 증분 |
| `[PDD-ROG-REJECT] rule=REGION_NO_AUDIT / ROUTE_AMBIGUOUS / NORMAL_TIME_FIT` | 감사 생략의 실제 원인, 모호 경로 후보 수·공간/오래된 footprint 구분(+`ROUTE_AMBIGUOUS_DETAIL`), 법선 실패 기록이 어느 PRE에서 맞는지(`NORMAL_REJECT_DETAIL`의 `timeFit=`) |

원장은 세션 전체 집계(샘플 아님), 상세 줄은 Pair·범주별 간격(`pdd.rootfix3.detailIntervalTicks`, 기본 100)과 틱당 상한으로 샘플링하고 생략 수를 `rule=DETAIL`에 남긴다. 진단 표본기는 `pdd.logs`에 contact/native가 있거나 `-Dpdd.rootfix3.diagnostics=true`일 때만 동작한다.

## 6. 변경 파일

- 수정: `RootFix3Continuity`(결정 재작성, API·장부 보존), `RootFix3Evaluator`(후보 예산·REST·PROVISIONAL·사다리·원장·운동학·마커), `RootFix3PreHistory`(보존 6틱, 창 단위 누락), `RootFix3Probe`(반암시적 잔차), `RootFix3ShapeRevision`(섹션 시계), `DcrtContactBatch`(프로브 보완·`projectedGap`, EXPERIMENTAL 기존 게이트 복원, 8.4 진단), `RealFixRuntimeBridge`(슬롯 우선, 대기열, 비교·종료·소유자 무효화), `SableFrameCapture`(LinkageError 격리), `WorldBlockMutationTracker`(섹션 각인), `PhysicalDestroyDeform`(버전, `/pdd mark`, STOP 원장), `build.gradle`, `neoforge.mods.toml`, `README.md`, 정적 계약 스크립트 2개, IDS 1.0.12(§R3F·§40 추가).
- 신규: `RootFix3Ledger`, `KinematicCheck`, `NormalTimeFit`, 테스트 `RootFix3FixScenarioTest`(27), `RootFix3LatestMainDefectTest`(2).
- 삭제: 없음. 기존 테스트 삭제·비활성화 없음. 기존 테스트 1건(`RootFix3ContinuityTest.shapeRevisionChangesUnknown`)은 계약 변경(섹션 시계)에 맞춰 입력을 바꿨다(기대 사유 동일).

## 7. 실제로 실행한 검증 (이 환경)

Java 21.0.13, Gradle 8.10.2 wrapper, NeoForge 21.1.228, Sable-common 2.0.6. `./gradlew clean build --offline --no-daemon` → **BUILD SUCCESSFUL**.

| 태스크 | 결과 |
|---|---|
| `test` 전체 | **1038/1038 통과** (최신 main 1009 + 신규 29) |
| `duoDcrtTest` (진단 로그 ON, 별도 JVM) | **313/313 통과** |
| `duoDcrtLogOffTest` (로그 OFF, 별도 JVM) | **313/313 통과** |
| `pddReleaseContract` | PASS — 0.6.1-rootFix3-fix, `@Test` 1038개 |
| `pddWiringContract` | PASS — rootFix3-fix 배선 포함 |
| `jar` | `build/libs/physical-destroy-deform-0.6.1-rootFix3-fix.jar` |

결함 재발 검출 확인: 접근 속도 측정 시점을 마지막 순간으로 되돌리는 변이를 넣으면 JUnit 5건이 실패하고 정적 계약도 실패함을 확인한 뒤 원복했다.

**미검증:** GitHub Actions, 인게임 실행. 브리지 내부 호출 지점(서버 필요)은 단위 테스트로 직접 실행되지 않는다(순수 함수로 분리해 검증, 배선은 정적 계약과 코드 검토).

## 8. 지시서 30개 시나리오 대응

서버 없이 검증한 것(테스트 이름): 1·4 최초/고속 침투(`firstImpactAndFastPenetratingImpactAreApproved`), 2 1/32 미만(`newImpactBelowOneThirtySecondAtEarliestPre`), 3 저속(`slowApproachThroughTheBandIsNotOldContact`), 5·13 재충돌·증거 재사용(`reimpactNeedsFreshSeparationAndEvidenceIsConsumedOnce`), 6 회전(`rotationOnlyImpactNeedsAVerifiedAngularFrame`, `projectedGapIs…UnderRotation`), 7 독립 Region, 8~10 정지·압착·미끄러짐, 11 미세 진동, 12 침투 보정, 14 만료, 15 포화 후 지속 접촉, 16 generation, 17 형상 변경, 18 누락·순서, 19 substep 미확정, 20 법선·회전 좌표계, 21~22 NaN/0 나눗셈, 23~25 LEGACY 불활성·SHADOW 비권한, 26 독립 예산, 27 EXPERIMENTAL 안전 거절, 28 Pair·틱 Credit 1회, 29 2-frame 1회 봉인, 30 측별 회계. 기존 `RootFix3ContinuityTest`(36)·`RootFix3InfrastructureTest`(13)도 통과.

인게임으로만 확인 가능한 것: 실제 속도 단위·각속도 좌표계, 정지 접촉 간격 분포, 실제 손상·변형·파괴, 저장·복구.

## 9. 미확정 수치와 남은 위험

- `touch`, `separation`, 운동 잔차 한도: **미확정**. SHADOW는 기하 접촉 0과 기존 1/32로 비교만 한다. EXPERIMENTAL 값은 1차 시험의 `REST` 분포와 `REST_LADDER`(오승인 위험), `KINEMATICS`로 정해야 한다.
- 회전만으로 생긴 충돌(질량중심은 다가오지 않음)은 각속도 좌표계 검증 전까지 승인하지 않는다.
- 법선 시간 정합(R3F-5)은 제안 단계. 11.46° 초과 회전 기록은 여전히 거절된다.
- EXPERIMENTAL을 보정 없이 켜면 모든 충돌이 Q=0(최신 main과 같은 명시적 거절).
- Pair별 Native 독립 관측, Native substep 번호, 블록 외 콜라이더 변경 포착: 미구현(Sable Native 확장 필요).
- 같은 틱 안 "충돌→튕김→재접촉"은 보수적으로 불확정/거절될 수 있다.

## 10. 인게임 시험 (최대 2회)

### 1차 — SHADOW (필수)

JVM: `-Dpdd.rootfix3.mode=SHADOW -Dpdd.logs=native,contact,force,damage,commit,perf -Dpdd.diagnostics.mode=DEBUG -Dpdd.rog.maxPerTick=192 -Dpdd.rog.maxCharsPerTick=131072`. 월드 백업 후 이 JAR 하나만 설치.

각 시험 전후에 `/pdd mark T01 START`, `/pdd mark T01 END`(운영자 권한). 같은 구조물·같은 재질로:

| 번호 | 장면 | 무엇을 본다 |
|---|---|---|
| T01 | 바닥에 Plot 정지 10초 | `REST|…RESTING…` 간격·침투 분포, `REST_LADDER`의 문턱별 PROVED 수 |
| T02 | 벽에 지속 압착 10초 | 같음 + `PRESSING_SLOW` |
| T03 | 벽면 미끄러짐 10초 | `CONTACT_BEGAN_PREVIOUS_TICK`/`NO_VERIFIED_SEPARATION` |
| T04/T05 | 저속·고속 World–Plot 충돌 각 3회 | `COMPARE` `LEGACY_REJECTED/NEW_APPROVED` 여부, 시계열 |
| T06/T07 | Plot–Plot, 회전 Plot–Plot 각 3회 | `[PDD-ROOTFIX3-COMPARE]`의 선/점 closing, `KINEMATICS|ANGULAR_FRAME_FIT`, `NORMAL_TIME_FIT` |
| T08 | 같은 Pair 분리→재충돌 3회 | 재무장·증거 소비 |
| T09 | 접지 Plot에 다른 Plot 충돌 3회 | 독립 Region |

종료 후 제출: `latest.log` 전체(특히 `[PDD-ROOTFIX3] phase=STOP`, `[PDD-ROOTFIX3-LEDGER]`, `[PDD-ROOTFIX3-DIST]`, `[PDD-ROOTFIX3-MARK]`, `[PDD-ROOTFIX3-COMPARE]`, `[PDD-ROG-REJECT] phase=STOP`), JVM 인수, 장면별 시각.

**성공 기준(1차):** ① 실제 Credit·피해·저장이 rootFix-rogFix/rootFix3와 같음(SHADOW 무영향) ② T01~T03에서 PROVISIONAL `NEW_APPROVED`가 0 또는 원인이 설명되는 극소수 ③ T04~T09의 실제 충돌에서 신규 증명이 `APPROVED`이고, 기존이 거절한 경우가 `LEGACY_REJECTED/NEW_APPROVED`로 나타남 ④ `KINEMATICS`에서 이동 중(`SPEED_GE_1`) 오차가 대부분 `LT_5PCT` 이하(속도 단위 확인)이고 `ANGULAR_FRAME_FIT`이 한쪽(WORLD 또는 BODY)으로 일관됨 ⑤ 크래시·서버 틱 지연 없음.
**실패 기준:** 정지·압착에서 신규 승인 다수, 운동학 오차가 크거나 좌표계가 섞임, 실제 충돌에서 `NEW_UNCERTAIN`이 대부분 → 2차 금지, 로그와 함께 보고.

### 2차 — EXPERIMENTAL (1차 성공 시에만)

1차 분포로 정한 값만 입력한다(예시 아님, 실측값):
`-Dpdd.rootfix3.mode=EXPERIMENTAL -Dpdd.rootfix3.contactTolerance=<정지 접촉 간격 상한> -Dpdd.rootfix3.minimumSeparation=<REST_LADDER에서 PROVED 0인 가장 작은 값보다 여유 있게 큰 값, >2×tolerance> -Dpdd.rootfix3.linearResidualLimit=<자유 비행 잔차 p99 이상> -Dpdd.rootfix3.angularResidualLimit=<…> -Dpdd.rootfix3.skinVerified=true -Dpdd.rootfix3.velocityVerified=true -Dpdd.rootfix3.angularFrameVerified=<WORLD로 확인된 경우만 true> -Dpdd.rootfix3.shapeMutationCoverageVerified=true -Dpdd.rootfix3.operatorApproved=true`

T11 최초 충돌, T12 분리→재충돌, T13 회전, T14 독립 Region, T15 정지·압착·미끄러짐, T16 실제 균열/손상·변형·파괴, T17 저장→재접속→복구→정상 종료.

**성공 기준(2차):** 실제 신규 충격 1건당 같은 Pair·틱 Credit ≤1, 같은 Episode 중복 0, 2-frame F 한 번 봉인, 측별 F/Q 정상, Stress S1·저장 정상, 정지·압착·미끄러짐 신규 피해 0, 콜백·Native 처리 불변. **실패 기준:** 크래시, 중복 피해, UNKNOWN에서 피해, 증거 재사용, 정지 접촉 피해.

## 11. Apply와 ZIP

- 파일: `PDD-0.6.1-rootFix3-fix-FULL-SOURCE-TEST-APPLY.zip`. 저장소 루트 그대로(최상위에 `build.gradle`, `settings.gradle`, `src/main/java`). `build/`·`.gradle/` 제외, `.github/`·`gradle/`·`gradlew*`·`incoming/.gitkeep` 포함(Apply가 보호 경로로 무시). `incoming/`에 이 ZIP 하나만 올리면 Apply가 동기화한다.
- 사용자 실행: `./gradlew clean test --no-daemon`, `./gradlew build --no-daemon`(또는 `rootFix3FixCheck`).
