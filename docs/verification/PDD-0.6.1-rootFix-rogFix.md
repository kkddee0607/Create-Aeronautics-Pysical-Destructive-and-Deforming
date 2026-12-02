# PDD 0.6.1-rootFix-rogFix — 거부 규약 검증 로그 강화 (판정 변경 없음)

2026-12-02. 기준: GitHub main `9b518a803a8bafba4c14f984defc0a7712e2a55c` (0.6.1-rootFix2, IDS 1.0.11). **커밋·푸시하지 않고 Apply용 전체 소스 ZIP으로 제공한다.**

## 1. 목적과 원칙

rootFix2 로그에서 신규 충격이 `INITIAL_CONTACT_UNKNOWN`, `DUPLICATE_EPISODE`, `NO_POSITIVE_GAP`, `NORMAL_UNVERIFIED` 등으로 거절되었으나, 기존 로그로는 **어느 조건이 어떤 측정값 때문에** 거절했는지 구분할 수 없었다. 이번 버전은 판정·피해·저장 로직을 바꾸지 않고, 의심 규약마다 원인과 수치를 기록한다.

- 모든 신규 진단은 `pdd.logs`에 `contact` 또는 `native`가 있을 때만 계산한다. 끄면 추가 계산·할당이 없다.
- 진단 함수는 판정 함수를 다시 계산할 뿐 결과를 바꾸거나 캐시하지 않는다. 판정 조건의 평가 순서와 블록 읽기(예산 소비)는 원래와 동일하게 유지했다.
- 판정 정책 revision(`PDD-IDS-1.0.11/0.6.1-rootFix2-IPC-REGION-AUTHORIZATION`), 저장 형식, IDS 1.0.11은 변경하지 않았다.

## 2. 거부 원장 `[PDD-ROG-REJECT]`

상세 줄은 틱당 예산 때문에 일부만 출력되지만, 원장은 **세션 누적 횟수**를 빠짐없이 센다. `pdd.rog.summaryTicks`(기본 100틱)마다와 서버 종료(`phase=STOP`) 시 규약별 한 줄로 출력된다.

```
[PDD-ROG-REJECT] phase=STOP ... rule=PRE_GAP total=... reasons={NO_POSITIVE_GAP:WITHIN_1_32_AT_PRE:APPROACHING:12,...}
```

| rule | 세는 것 | 주요 reason 키 |
|---|---|---|
| `APPROACH` | record별 접근 속도 분류 | `APPROACHING`, `SLOW_0.05_TO_0.15`, `RESTING_0_TO_0.05`, `RECEDING_SLOW`, `SEPARATING`, `NO_PRE_FRAME_FOR_TICK`, `PRE_CONTAINER_UNAVAILABLE`, `PRE_EPOCH_DUPLICATE_OR_NEGATIVE`, `NORMAL_UNVERIFIED`, `PRE_BODY_A/B_MISSING|DUPLICATE|INVALID_STATE` |
| `PRE_GAP` | 접근 record의 PRE 간격 증명 실패 | `NO_POSITIVE_GAP:OVERLAP_AT_PRE`, `NO_POSITIVE_GAP:WITHIN_1_32_AT_PRE`, `INVALID_CAPTURE:*`, `INVALID_POSE:*`, `AMBIGUOUS_TARGET:NO_WITNESS_BLOCK_A/B`, `AUDIT_BUDGET_EXHAUSTED:*`, `SUPPORT_CONTACT:*`, `AUDIT_UNPROVED:*` (접근 속도가 0.15 이상이었으면 `:APPROACHING` 접미) |
| `NORMAL` | 법선 검증 실패 이유 | `PLOT_NORMAL_LINEAR_FRAME_UNVERIFIED`, `NATIVE_OPPOSING_NORMALS_DISAGREE`, `NATIVE_NORMAL_FRAME_ROUNDTRIP_FAILED`, `OWNER_OR_EFFECT_POSE_UNVERIFIED`, `OWNER_FRAME_INVALID` 등 |
| `REGION` | DCRT 지역별 판정 | `ACCEPTED`, `CANDIDATE_PROVED`, `CANDIDATE_PRE_GAP_UNPROVED`, `NOT_ELIGIBLE_<phase>[_CONSUMED]|APPROACHING|IMPACT_F`, `NO_SHAPE_AUDIT|…`, `NOT_APPROACHING|…`, `NEW_REGION_NOT_DISCONNECTED_FROM_PRIOR`, `ROUTE_REGION_RESERVED_UNSEALED`, `ACCEPT_TARGET_AUDIT_UNVERIFIED_*` 등 |
| `DCRT_INCOMPLETE` | Pair 전체가 UNKNOWN이 된 이유 | `ADMISSION_*`, `ALL_RECORDS_UNVERIFIABLE`, `DIRECTION_CLUSTER_LIMIT`, `GROUP_NORMAL_UNVERIFIED`, `*_WORK_EXHAUSTED`, `REGION_TRACK_CAPACITY` |
| `CREDIT` | 모든 Credit 판정 | `<Reason>|ORDINARY/REGIONAL|FROM_<이전 phase>|IMPACT_F/LOW_F` (IMPACT_F = 후보 Q≥1인 힘) |
| `OBS_UNKNOWN` | Pair 권한이 UNKNOWN으로 바뀐 원인 | `CAPPED_DIMENSION_ABSENT_NO_FULL_GAP|FROM_ARMED`, `DCRT_<incomplete 원인>`, `SOURCE_<quality>`, `AMBIGUOUS_STABLE_OWNER_PAIR`, `OWNER_GENERATION_CHANGED`, `INCOMPLETE_DIMENSION_NOT_OBSERVED` |
| `LOCAL_GAP` / `_PLANAR` / `_BILATERAL` | 지역 분리 검사 결과 | `PROVED`, `NOT_PROVED`, `BUDGET_CELLS_EXHAUSTED`, `BUDGET_GEOMETRY_EXHAUSTED`, `SKIP_INCOMPLETE_DIMENSION` (+`|STREAK_LOST`, `|ARMED_LOST`, `|CONSUMED_REGION`); 경로별 `PLOT_AABB_NOT_CLEAR_0.25`, `POSE_A_INCOMPATIBLE_WITH_CONTACT_SAMPLE`, `CONTACT_OR_NEAR` 등 |
| `PAIR_GAP` | Pair 전체 분리 증명 | `PROVED/NOT_PROVED|WORLD_CLEARANCE_*|PLOT_AABB|CAPPED_DIMENSION` |
| `NATIVE_POLL` | 포화 poll과 구성 | `SATURATED_AT_100`, `BELOW_CAP`, `CAPPED_POLL_PAIR_WORLD_PLOT/PLOT_PLOT`, `CAPPED_POLL_CONTAINS_PLOT_PLOT` |
| `F_PEAK`, `PLOT_BUDGET`, `PAIR_STATE` | rootFix2 기능 결과 | `RAISED_BY_NEXT_FRAME`, `NO_NEXT_FRAME_KEPT_F0`, `DEFERRED`, `RESUMED`, `EXPIRED`, `TRACKED_PAIR_CAPACITY_FULL_Q0` |

키는 최대 1024개이며 넘치면 `OTHER_REASONS`로 합쳐 `keyOverflow`에 표시한다(버리지 않음).

## 3. 상세 로그 (값 포함)

| 로그 | 단계/채널 | 출력 조건 | 핵심 필드 |
|---|---|---|---|
| `APPROACH_DETAIL` | R05 contact | 접근 실패 record 중 가장 큰 F가 후보 Q≥1일 때(주기 표본) | `closing`, `threshold`, `vA`, `vB`, `worldNormalA`, `preEpoch`, `pointClosingUnverifiedOmega` |
| `PRE_GAP_DETAIL` | R05 contact | PRE 간격 증명 실패 record | `minA`, `maxB`, `gap`, `requiredGap>0.03125`, `gapBucket`, `witnessesA/B`, `closing`, `recordTick`, `preEpoch`, `sameCapture` |
| `NORMAL_REJECT_DETAIL` | R03 native | 법선 검증 실패 record | 실제 reason과 측정값: `opposingDot`, `roundTripA/B`, `detail=ROTATION_DIFFERS … rotationDeltaDeg … limitDeg≈11.46`, `SCALE_DIFFERS`, `BODY_MISSING_IN_PRE`, `UUID_MISMATCH` |
| `CREDIT_REJECT_DETAIL` | R02 contact | 후보 Q≥1인 힘이 Credit으로 이어지지 않았을 때 | 이전 상태(`phase`, `episode`, `separatedSamples/2`, `pendingApproach`, `burstFrames`, `authAge`), `predicted`, `need`(재무장 조건), `dcrt=`(지역 판정 요약 또는 `INCOMPLETE:<원인>`) |
| `OBS_UNKNOWN_ENTER` | R02 contact | Pair 권한이 UNKNOWN으로 바뀔 때 | `cause`, `previousPhase`, `issuedEpisodes`, `regionPhases`, `consumedRegions`, `recovery` |
| `LOCAL_GAP_STREAK_LOST` | R02 contact | 분리 연속 기록 또는 ARMED가 사라질 때 | `outcome`, `phase`, `gaps`, `consecutiveMisses`, `cellsLeft`, `geometryLeft`, `effect` |
| `NATIVE_POLL_COMPOSITION` | R03 native | 포화 poll | Pair 수, World–Plot/Plot–Plot Pair·record 수, record 상위 8개 Pair |

`pointClosingUnverifiedOmega`는 회전 성분 `ω×r`을 포함한 접점 접근 속도이며, 기존 `FrameMath.contactVelocity` 규약(각속도 world frame 가정)으로 계산한다. **단위·좌표계 미검증 값이며 판정에 쓰지 않는다.** 선속도 `closing`과 크게 다르면 회전 충돌이 접근 속도 규약에서 걸리는지 판단하는 근거가 된다.

## 4. 코드 검토로 새로 찾은 의심 경로

로그 없이 코드만으로 확인한 경로다. 실제로 얼마나 자주 일어나는지는 이번 로그로 확인한다.

1. **포화 차원에서 보이지 않은 Pair의 ARMED 취소** (`OBS_UNKNOWN` `CAPPED_DIMENSION_ABSENT_NO_FULL_GAP|FROM_ARMED`). 포화된 차원에서 이번 틱 record가 없는 추적 Pair는 완전 분리가 증명되지 않으면 Pair 권한을 잃는다. rootFix2 로그의 포화율(약 92%)과 `INITIAL_CONTACT_UNKNOWN` 다수가 이 경로와 연결되는지 본다.
2. **지역 gap 예산 소진에 따른 분리 기록·ARMED 유실** (`LOCAL_GAP` `…|STREAK_LOST`, `…|ARMED_LOST`). 예산이 없으면 해당 지역이 UNKNOWN이 되어 연속 2회 분리 기록이 0으로 돌아가고, 이미 ARMED인 지역도 UNKNOWN이 된다. 예산 소진이 잦으면 이전에 충돌한 지역은 재무장이 거의 불가능하다.
3. **충돌 직후 회전으로 인한 법선 검증 실패** (`NORMAL` `PLOT_NORMAL_LINEAR_FRAME_UNVERIFIED`, 상세 `ROTATION_DIFFERS rotationDeltaDeg`). 한 틱의 모든 PRE substep 회전이 효과 단계 포즈와 약 11.46° 이내여야 한다.
4. **2-frame 대기 중인 지역의 다음 틱 처리** (`REGION` `ROUTE_REGION_RESERVED_UNSEALED`). 봉인 대기 중 같은 지역이 다시 관측되면 그 틱은 UNKNOWN으로 보류된다(중복 방지용, 설계상 의도).

## 5. 변경 파일

- 진단 추가(판정 불변): `diagnostics/RogTrace.java`(원장), `collision/NativeApproachEvidence.java`(`diagnose`), `collision/NativeEffectDirection.java`(`diagnose`, `substepDetail`), `collision/GameImpactCredit.java`(`predict`, `explain`), `collision/DcrtContactBatch.java`(`GapDetail`, `preGap`, `regionVerdict`, `incompleteCause`, verdict 집계), `collision/DirectionalContactRegions.java`(진단 전용 `gapMisses`), `collision/RealFixRuntimeBridge.java`(호출 지점, 지역 gap 경로별 이유).
- 테스트: `collision/RootFixRogFixDiagnosticsTest`(10), `diagnostics/RootFixRogFixLedgerTest`(4). 둘 다 focused 로그 ON/OFF JVM에 포함. `predict()`는 `step()`과 상태 머신 전 구간에서 일치하도록 고정했고, 한 분기를 일부러 바꾸면 테스트가 실패함을 확인했다.
- 빌드: 버전 `0.6.1-rootFix-rogFix`, `rootFixRogFixCheck`(= `rootFix2Check`) 및 `check` 연결, 정적 계약 갱신(`@Test` 960개, 진단 배선 검사, 판정 함수명 `preGapStatus`→`preGap`).

## 6. 실제 실행한 검증

Java 21.0.13, Gradle 8.10.2(wrapper), NeoForge 21.1.228, Sable-common 2.0.6. `./gradlew clean build --no-daemon`, **BUILD SUCCESSFUL**:

| 태스크 | 결과 |
|---|---|
| `test` (전체) | **960/960 통과** (rootFix2 946 + 신규 14), 실패·스킵 0 |
| `duoDcrtTest` (진단 로그 ON, 별도 JVM) | **235/235 통과** |
| `duoDcrtLogOffTest` (로그 OFF, 별도 JVM) | **235/235 통과** |
| `pddReleaseContract` | PASS — 0.6.1-rootFix-rogFix, `@Test` 960개/147 파일 |
| `pddWiringContract` | PASS — rootFix2 IPC 및 rootFix-rogFix 진단 배선 |
| `jar` | `build/libs/physical-destroy-deform-0.6.1-rootFix-rogFix.jar` |

판정 불변 근거:
- 진단 추가 직후, 새 테스트 없이 rootFix2의 기존 946개 테스트를 그대로 실행해 전부 통과했다.
- `predict()`/`step()` 일치 테스트는 `predict()`의 한 분기를 일부러 바꾸면 실패(BUILD FAILED)함을 확인한 뒤 원복했다.
- 로그 ON 세션을 실제로 시작한 상태와 꺼진 상태에서 같은 입력의 DCRT 선택 결과가 같음을 테스트로 확인했다. 로그 ON JVM에서는 `[PDD-ROG-REJECT]`와 `NORMAL_REJECT_DETAIL` 줄이 실제로 출력되었고, 로그 OFF JVM에서는 0줄이었다.
- 브리지·DCRT의 모든 진단 블록은 자체 예외 처리로 격리했다. 진단 오류는 `DIAGNOSTIC_FAULT` 원장 키로만 남고, 판정의 예외 경로(Credit 취소, UNKNOWN 전환)로 전파되지 않는다.

한계: 브리지 안의 진단 호출 지점(서버 필요)은 단위 테스트로 직접 실행되지 않는다. 위의 격리와 인게임 로그로만 확인할 수 있다. 인게임 실행은 하지 않았다.

## 7. 인게임 시험

권장 JVM 인수(상세 줄이 늘어 예산을 조금 올림):

```
-Dpdd.logs=native,contact,force,damage,commit,perf -Dpdd.diagnostics.mode=DEBUG -Dpdd.rog.maxPerTick=192 -Dpdd.rog.maxCharsPerTick=131072 -Dpdd.rog.seedLimit=128 -Dpdd.verf.sampleTicks=100
```

1. 큰 Plot을 바닥에 정지 → `CREDIT` 원장에 `APPROVED`가 늘지 않아야 한다.
2. 접지 Plot에 다른 Plot 충돌, 바닥 주행 중 벽 충돌, 분리 후 같은 벽 재충돌을 각각 3회 이상, 시각을 기록한다.
3. 거절된 장면의 시각 근처에서 `CREDIT_REJECT_DETAIL`(predicted·need·dcrt)를 찾고, 이어서 `PRE_GAP_DETAIL`/`APPROACH_DETAIL`/`NORMAL_REJECT_DETAIL`/`LOCAL_GAP_STREAK_LOST`로 원인을 따라간다.
4. 세션 종료 후 `[PDD-ROG-REJECT] phase=STOP` 줄 전체와 `latest.log`를 함께 제출한다.

로그는 매우 커질 수 있다. 시험이 끝나면 `-Dpdd.logs=off`로 되돌린다.
