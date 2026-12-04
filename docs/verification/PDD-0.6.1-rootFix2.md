# PDD 0.6.1-rootFix2 — IDS 1.0.11 IPC(독립 Pair 충돌 처리) 구현·검증 보고

2026-12-01. **TEST-APPLY 후보. 설계안 전체 완료본이 아니다.** 아래 "구현하지 않은 항목"을 반드시 함께 확인한다.

## 1. 기준

- 기준 main `4114a0b0ee5d6b74bef32330b58590373b10c78e` (0.6.1-rootFix-buildFix), 설계 기준 IDS 1.0.10 → [IDS 1.0.11](../PDD-1.0.11-Integrated-Design-Specification.md).
- 이번 작업은 GitHub ZIP Apply가 아니라 저장소에 직접 커밋했다. `incoming/`은 변경하지 않았다(Apply 워크플로 미발동).
- 기준선 실측(수정 전 main, 이 작업 환경): `./gradlew test` → **929/929 통과**, BUILD SUCCESSFUL.

## 2. 원인 (코드 확인)

1. `DcrtContactBatch.select`가 poll 안의 record 하나라도 `capSaturated`면 해당 Pair의 직접 승인을 막았다(`||nativeCap`). `capSaturated`는 poll 전체(차원·틱 배치)에 붙으므로, 바닥에 놓인 큰 구조물의 지지 접촉이 100 record를 채우면 같은 틱의 무관한 Plot–Plot·벽 충돌까지 Q=0이 되었다.
2. 포화 시 `requestCappedGaps`가 이 Pair의 모든 Region을 UNKNOWN으로 지웠다(분리 증명된 일부 제외).
3. 신규 충격 승인은 record별 **PRE gap**(충돌 직전 프레임에 양측 블록이 떨어져 있었다는 증거)을 요구한다. 이 증거는 *최초 접촉 틱에만* 존재하므로, 그 틱이 포화로 거부되면 이후 틱(이미 접촉)에서는 영영 승인될 수 없었다.
4. IDS 1.0.10 G-REGION-02(바닥 99 + 벽 1, 즉 정확히 100 record)를 설계서가 요구했지만, 기존 단위 테스트는 법선 군집만 검사해 실제 경로의 포화 플래그를 거치지 않았다.

## 3. 변경 사항

| 설계안 | 구현 | 파일 |
|---|---|---|
| 7.2 Native 관측 품질과 승인 권한 분리 | `pairEvidenceUsable()=COMPLETE|NATIVE_POLL_CAP`. 포화 poll도 각 Pair의 반환 record를 기존 record별 증거(양측 normal, owner frame, PRE gap, closing≥0.15, R2)로 평가. 전송 손실·capture/record 무효는 계속 차단 | `NativeObservationQuality`, `DcrtContactBatch.admission/select`, `RealFixRuntimeBridge` |
| 12.1 포화로 전체 Region UNKNOWN 전환 폐기 | `requestCappedGaps` 제거. 반환되지 않은 Region은 일반 미관측 Region처럼 독립 양측 gap 검사 요청 → 실제 gap만 분리, 접촉 중이면 consumed 보존 UNKNOWN | `DcrtContactBatch` |
| 12.1 지역 분류 실패의 전체 Pair 전파 폐기 | 검증 불가 record는 그 record만 제외. 애매한 Region은 그 Region만 보류 | `DcrtContactBatch.select` |
| (안전 보강) | mass epoch 마스크(불안정 COM)를 포화 poll에도 적용 — 이전엔 COMPLETE에만 적용되어, 포화 승인 허용 시 누락될 수 있었음 | `RealFixRuntimeBridge` |
| 4장 Plot당 틱당 신규 충돌 5개 | 신규 충격 후보(최초 관측·새 방향·closing≥0.15)만 슬롯 요청. Plot–Plot 양측 동시 소비, World 무제한, 실패도 소비. 지지·미끄러짐은 미소비 | `PlotImpactScheduler`, `DcrtContactBatch.newImpactCandidate` |
| 4.4 초과분 유한 대기 | 최초 관측 증거(record·PRE·native tick) 그대로 최대 64개·3틱 보존, 재관측 시 원래 증거로 평가, 대기 중 상태 불변·접촉 취급, 만료 시 Q=0. 대기 Pair 우선 처리 | `PlotImpactScheduler`, `RealFixRuntimeBridge` |
| 8.2 2-frame 충격 peak | 승인 Credit을 다음 1 프레임 대기 → 같은 Region 방향(40°) record만 F1, 그 프레임에 새로 승인된 record 제외 → `min(MAX_GAME_F,max(F0,F1))`로 Q 재산출 후 1회 봉인. 봉인 프레임의 현재 cross-owner 그래프 사용(없으면 전달 없음). 대기 Pair는 자기 전달 그래프에서 제외. `-Dpdd.ipc.twoFramePeak=false`로 이전 동작 | `ImpactPeakCollector`, `GameImpactCredit.withSealedPeak`, `RealFixRuntimeBridge` |
| 11.3 로그 | `IPC_CAPPED_PAIR_ADMITTED`, `DCRT_AMBIGUOUS_REGION_WITHHELD`, `PLOT_BUDGET_DEFER`, `PLOT_BUDGET_PENDING_FULL`, `PENDING_RESUMED`, `PENDING_EXPIRED`, `F_PEAK_COLLECTING`, `F_PEAK_SEALED`(기존 RogTrace 채널·예산 사용) | — |
| 13장 설계서 | IDS 1.0.11 생성: 1.0.11 NORMATIVE 블록, §22.1/22.2.2/22.2.4/22.2.5/22.2.6/22.3 직접 개정, §39 추적 | `docs/PDD-1.0.11-...md` |

정책 revision: `GameImpactCredit.POLICY_REVISION = PDD-IDS-1.0.11/0.6.1-rootFix2-IPC-REGION-AUTHORIZATION` (로그·미리보기 체크포인트 namespace에만 사용. 월드/Plot 저장 형식, WAL, Stress 저널 변경 없음).

## 4. 구현하지 않은 항목과 이유

| 설계안 항목 | 상태 | 이유 |
|---|---|---|
| 3장 Pair별 100 record Native 독립 관측 | 미구현 | Sable Rust `clearCollisions`가 poll 전체를 100으로 자른 뒤 반환한다. 절단 이전 exporter는 Sable/SableBridge Native 수정이 필요하고 Android Native ABI가 확보되지 않았다. Java만으로 "Pair별 100"을 구현했다고 표기하지 않는다. 이번 버전은 설계안의 "호환 모드"다 |
| 7.3 회전 접점 속도 | 미구현 | PRE 스냅샷에 `angularRaw/centerRaw`가 있고 `FrameMath.contactVelocity` 규약도 있으나, 단위·좌표계·동일 시점이 인게임으로 검증되지 않았다. 설계안 스스로 검증 전 활성화를 금지 |
| 5.4 짧은 substep 분리 재충돌 | 미구현 | 현 15-double ABI에 substep 분리 증거가 없다. 같은 Region 재충돌은 기존 실제 gap 2회 규칙 유지 |
| 3.3 World 내부 Region 관측 기회 분리 | 미구현 | Native 독립 관측이 전제 |
| 9장 접촉면 복원 추가 개선, 9.4 공통 수신 원장 | 미구현 | 별도 개정 범위 |
| 10장 Stress TTL·Lineage 개선 | 미구현 | 별도 개정 범위. S1 및 기존 정책 그대로 |
| 11장 로그 전면 구조화(62 MiB 감소) | 부분 | 신규 경로 로그만 추가. 기존 반복 Apply 로그 정리는 미실시 |

## 5. 빌드·JUnit 규약 변경

- `build.gradle`: 버전 `0.6.1-rootFix2`, `PDD-Revision` 동일. focused ON/OFF 목록에 `collision.RootFix2IpcTest` 추가. 신규 `pddReleaseContract`, `pddWiringContract`(python3 Exec, 정적 계약), 신규 `rootFix2Check` = `rootFixCheck` + 두 정적 계약. `check` → `rootFix2Check`. 기존 `duoDcrtFix2Check`~`rootFixCheck` 체인과 태스크 이름은 문서·명령 호환을 위해 유지.
- 정적 계약 스크립트 수정: 두 스크립트 모두 **수정 전 main에서 이미 실패**하고 있었다(release `0.6.1-nativeFix2`·테스트 수 921 고정, rootFix에서 바뀐 `selection.seedDirections()` 검사). Gradle/CI에 연결되지 않아 드러나지 않았다. 이번에 현재 값으로 고치고 Gradle 게이트에 연결했다. IPC 배선 검사와 폐기된 `requestCappedGaps`/`cappedPositiveInput`/`||nativeCap)` 재도입 감지를 추가했고, 재도입 시 실패하는지 실제로 확인했다.
- 신규 테스트 `RootFix2IpcTest` 17개: 포화 Pair 평가 허용·완전성 미주장, 전송/capture/빈/과다 입력 차단, 99 바닥 + 1 벽 100 record에서 벽 Region 유지, 지지 슬롯 미소비·새 방향/접근은 후보, Plot 5개·World 무제한·양측 동시 소비, 대기 증거의 원래 tick 유지·만료·상한·generation 구분·무효 증거 거부, 2-frame peak 상승·다른 방향/같은 프레임 제외·F0 봉인·MAX_GAME_F 포화·미승인 불가·상한.
- `DuoDcrtFixTest`: 폐기된 `requestCappedGaps`를 직접 호출하던 2개 테스트를 같은 안전 의도의 새 규칙 테스트로 교체(`cappedPollKeepsUnobservedRegionsAndRequiresAnActuallyProvedGap`, `invalidTransportStillBreaksAPriorRegionalGap`). 그 외 기존 테스트 삭제·비활성화·기대값 변경 없음.

## 6. 실제 실행한 검증 (이 작업 환경)

Java 21.0.13, Gradle 8.10.2(wrapper), NeoForge 21.1.228, Sable-common 2.0.6. `./gradlew clean build --no-daemon` 1회 실행, **BUILD SUCCESSFUL**:

| 태스크 | 결과 |
|---|---|
| `test` (전체) | **946/946 통과** (기준선 929 + 신규 17), 실패·스킵 0 |
| `duoDcrtTest` (진단 로그 ON, 별도 JVM) | **221/221 통과** (이전 204 + RootFix2IpcTest 17) |
| `duoDcrtLogOffTest` (로그 OFF, 별도 JVM) | **221/221 통과** |
| `pddReleaseContract` | PASS — 0.6.1-rootFix2, @Test 946개/145 파일 |
| `pddWiringContract` | PASS — exact/patch/ledger, stress repair, rootFix2 IPC 배선 |
| `jar` | `build/libs/physical-destroy-deform-0.6.1-rootFix2.jar` (1,390,848 bytes) |

인게임 실행은 하지 않았다(이 환경에서 불가). GitHub Actions 결과는 push 이후 Callback Contract Test(자동)와 Manual Build(수동)로 확인한다.

## 7. 사용자 인게임 검증

`-Dpdd.logs=native,contact,force,damage,commit,perf -Dpdd.diagnostics.mode=DEBUG -Dpdd.rog.maxPerTick=128 -Dpdd.rog.maxCharsPerTick=65536`

1. 큰 Plot을 바닥에 정지 → 신규 Q=0 유지(정지 지지 F가 커도 승인되면 실패).
2. 접지된 Plot에 다른 Plot 충돌 → `IPC_CAPPED_PAIR_ADMITTED` 후 Credit 발행. 이전 버전의 `NATIVE_POLL_CAP` 거절과 비교.
3. 바닥 주행 중 벽 충돌 → 벽 신규 Credit 1회, 바닥 seed 없음. 벽 지속 압착 → 추가 Q=0.
4. 분리 후 같은 벽 재충돌 → 1회.
5. 한 Plot에 6개 이상 동시 충돌 → `PLOT_BUDGET_DEFER` → `PENDING_RESUMED` 또는 `PENDING_EXPIRED`.
6. 강한 충돌에서 `F_PEAK_COLLECTING`/`F_PEAK_SEALED`의 `F0`→`Fevent`, `Q0`→`Q` 비교. 필요 시 `-Dpdd.ipc.twoFramePeak=false`로 같은 장면을 재현해 비교.
7. 정상 종료·재접속 후 손상 유지, 중복 적용 없음.

월드 백업 후 rootFix2 JAR 하나만 설치한다. 저장 형식 변경은 없다.

## 8. 남은 위험

- `RealFixRuntimeBridge`의 런타임 경로(MinecraftServer 필요)는 단위 테스트로 직접 실행되지 않는다. 신규 결정 로직은 순수 함수로 분리해 테스트했고, 브리지 배선은 정적 계약과 코드 검토로만 확인했다. 실제 동작은 인게임 로그로 확인해야 한다.
- 2-frame 봉인으로 모든 신규 Credit의 월드 반영이 1 서버 틱(50 ms) 늦어진다. 봉인 실패 시 이전처럼 같은 틱 롤백(`abortUnissued`)이 안 되는 경우가 있어 해당 Region은 보수적으로 UNKNOWN 처리된다.
- 포화 poll에서 누락된 record에 더 큰 F가 있었다면 F_event는 과소 평가된다(과대 평가 방향은 아님).
