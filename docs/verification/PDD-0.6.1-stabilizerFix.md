# PDD 0.6.1-stabilizerFix — 변경·검증 보고

- 기준: `0.6.1-rootFix3-fix3`(IDS 1.0.12) → `0.6.1-stabilizerFix`(IDS 1.0.13, [§43](../PDD-1.0.13-Integrated-Design-Specification.md)).
- 저장 형식: 월드 저장 스키마 0.6.1 유지. Stress 예약 저널만 S2 예약에 v6를 쓰며 v4/v5 기록 바이트는 동일하다.
- 기본 모드 SHADOW: **실제 피해는 기존 경로 그대로**이며 안정화 결과는 원장·로그에만 남는다.

## 1. 바뀐 것

| 영역 | 내용 | 실제 피해 영향 |
|---|---|---|
| Region 단위 Native 평가 | record 16개 상한으로 Pair를 거부하지 않음. 정규 순서·중복 병합, 승인 Region 보존(순서 무관 집계), 재개 가능한 예산(continuation) | SHADOW: 없음(비교 판정). EXPERIMENTAL: 신규 충격 판정 |
| SAT 15축 | 투영 간격 0.25 미만에서 OBB 분리축 하한으로 보강(낮추지 않음) | 연속 PRE 판정 |
| 후보 구간 법선 | all-PRE 11.46° 자세 게이트 실패 시 모든 PRE 순간에서 법선 대립 검증 | EXPERIMENTAL만 |
| 대각 면 | 지배 면이 0.02 넘게 우세할 때만 선택(45° 동률은 여전히 거부) | EXPERIMENTAL만 |
| 부분 권한 | 선형 증거(보정·skin·속도·형상)만으로 보정 임계값 사용(회전 접점 속도 금지). 증거 부족 시 legacy 1/32 유지 | EXPERIMENTAL만 |
| Stress S2 | 재진입 몫을 같은 부모의 미방문 수용자에게 1회 전달(고유 ID), 저널 v6 | EXPERIMENTAL 신규 예약만 |
| F/Q 원장 | 1회 발행·예약·정산·불변식, 전달 충격 원 예산 인출 | SHADOW 가상 원장만 |
| 운동 검증 | 속도 단위·각속도 좌표계 세션 통계, PRE_STEP 비교 | 없음(진단) |
| 로그 | `[PDD-LOGS]` 시작 보고(알 수 없는 토큰), `[PDD-STABILIZER]`, `[PDD-STABILIZER-*]` 7줄 | 없음 |

연결하지 않은 것(API·테스트만): `ImpactAuthority` 기능별 권한, `ForceComponent`/재료 전달 가중치(기본 50:50/70:30 유지), 전달 충격의 실제 피해, PRE_STEP 속도 권한, micro-Q 변경.

## 2. 빌드·테스트(이 배포 제작 환경에서 실제 실행)

- `./gradlew test --no-daemon`: **1,102 tests, 0 failures, 0 errors, 0 skipped** (기존 1,047 + 신규 55).
- 신규: `StabilizerContactBatchTest` 10, `ContactGeometryProofTest` 12, `ImpactAuthorityLedgerTest` 8, `StabilizerMotionTest` 9, `StabilizerSettingsTest` 7, `StabilizerNormalFaceTest` 3, `StabilizerStressParcelTest` 4, `StabilizerLogStartupTest` 2.
- 정적 계약: `scripts/check-duperfix-contract.py`(release `0.6.1-stabilizerFix`, `EXPECTED_TESTS=1102`), `scripts/check-superfix-assertions.py`.
- Gradle: 집중 진단 JVM `duoDcrtTest`(logs ON)/`duoDcrtLogOffTest`(OFF)에 Stabilizer 테스트 추가, `stabilizerFixCheck` 작업 추가(`check`에 연결).
- 인게임·GitHub Actions 결과는 사용자 검증 대상이다.

## 3. 기능 끄기

`-Dpdd.stabilizer.regionBatch=false`, `satGeometry`, `candidateIntervalNormal`, `diagonalFaces`, `stressParcels`, `partialAuthority`, `legacyCandidateDiscovery`. 모두 끄면 모든 모드에서 rootFix3-fix3와 같다. `-Dpdd.rootfix3.mode=LEGACY`는 안정화 평가 자체를 하지 않는다.

## 4. 권장 1차 시험(SHADOW)

`-Dpdd.rootfix3.mode=SHADOW -Dpdd.logs=native,contact,force,damage,commit,perf -Dpdd.diagnostics.mode=DEBUG -Dpdd.rog.maxPerTick=192 -Dpdd.rog.maxCharsPerTick=131072`

확인할 로그:
1. 시작 `[PDD-LOGS] ... unknownTokens=[]` — 비어 있지 않으면 `pdd.logs` 철자/구분자(쉼표만) 확인.
2. `[PDD-STABILIZER-OBSERVATION] recordsOverLegacy16=` — 0보다 크면 rootFix3-fix3가 거부했던 Pair를 이번 버전이 평가함.
3. `[PDD-STABILIZER-REGION]` 상태 분포, `STABILIZER-DISCOVERY|...|LEGACY_EXCLUDED_NEW_WOULD_APPROVE` 횟수.
4. `[PDD-STABILIZER-MOTION] velocityUnit={...} angularFrame={...}` — CONSISTENT / WORLD|BODY 판정이 나오면 해당 증빙(`pdd.rootfix3.velocityVerified`, `angularFrameVerified`)의 근거 자료로 사용.
5. `[PDD-STABILIZER-FQ]` — `INVARIANT_VIOLATION`이 0이어야 함.

## 5. 남은 위험

- Native record에 substep·collider generation이 없음(Sable 측). 100 record poll 상한 유지.
- 45° 정확한 동률 면, 0.02 이내 면 우세는 모호로 남김.
- 재료 가중치·전달 충격은 실측·보정 전 실제 경로 미연결.
