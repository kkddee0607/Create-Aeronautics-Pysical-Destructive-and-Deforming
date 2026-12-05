# PDD 0.6.1-duoDCRTFix — TEST-APPLY 개발·검증 보고

## 1. 기준과 상태

- GitHub: `kkddee0607/Create-Aeronautics-Pysical-Destructive-and-Deforming`, main `666171bf80e5072c9d9fe987a7298da3456c673f`, tree `a7d9bd93f47c2d347743283e981dcd677b577125`.
- 사용자가 첨부한 duoMoreFix TEST-APPLY ZIP의 431개 파일/모드를 복원하고 Git index tree를 비교했다. tree 정확히 일치. 이전 main의 Manual Build 46158569092 성공은 이전 버전의 근거로만 사용한다.
- 기준 설계: IDS 1.0.10 SHA-256 `aa6d6fd42fd829b1dc5b9423c106364fba475b67be40a78e11cfb23fa99b0750`.
- Astra 해결 문서 원본: `docs/research/PDD-duoMoreFix-root-cause-and-algorithms.md`, SHA-256 `f323046f0b06d4b5b95a369bf6b701248df4f755f93575c81b48e96a5ee4c6cb`.
- 이 산출물은 GitHub Apply 및 실제 검증을 위한 **테스트 후보**다. 전체 요구 구현 완료 및 오류 해결 확정으로 표시하지 않는다. 원본 콜백 계약, 설계 수치, 저장 포맷 및 기존 테스트를 보존한다.
- 원격 수정/커밋/푸시/Actions 실행 0. 실제 Gradle/JUnit 실행 0. 프로젝트 규약상 RED→GREEN 실측도 사용자가 수행한다. AI 저자 자체 검토이며 별도 독립 검수자가 실행한 검증이 아니다.

## 2. 변경 및 제한

| 항목 | 반영한 동작 | 잔여 제한 |
|---|---|---|
| Native 수집 | `NativeObservationQuality`에서 cap, transport, malformed, capture, mass 증거 상태를 분리. 불완전 차원 내 미관측 pair도 분리로 취급하지 않음 | 기존 100개 절단 전 보고, pair별 produced/retained/dropped, batch directory/sequence는 원본 Sable 확장 필요. 새 ABI를 가정하지 않음 |
| DCRT 권한 | `OBSERVATION_UNKNOWN`, 기존 issued episode/generation 보존, gap 연속성 초기화, 옛 ARMED 재사용 방지, 미소비 지역은 최신 독립 접근으로만 재시도 | 실제 bridge selection→issue의 모든 예외·재시작 fixture 미작성. 정상/부분 승인 인게임 검증 필요 |
| 양측 지역 | `FacePair`, `DcrtLocalGap`의 양측 owner-local actual shape + current pose + SAT projection gap 하한, 이전 접촉 면 주변 coplanar 연결 후보 및 상대 guard 검사, owner generation 확인 | 국소 검사 128 footprint 및 기존 공유 tick budget으로 제한. 모든 상대 회전의 연속 이동 증명, face incarnation 전용 감시·전체 polygon contact-domain 폐쇄는 미완료. 불확정은 UNKNOWN. 큰 평면은 예산 초과 가능 |
| 사전 접근 | 복수 seam 후보 전체의 PRE projection 하한, finite 및 >1/32; 기존 closing >=0.15 및 source/normal gate 유지 | 정확한 native 발생 substep 없음. 회전-only 승인을 활성화하지 않음. 모든 실패 원인을 독립적으로 분류하는 것은 아직 불완전 |
| PRE_STEP | 실제 physicsTick(D)V 직전 별도 읽기 전용 샘플; 기존 PRE_SOLVER 권한 유지 | DEBUG/Native 주기 진단만. 실제 mixin 적용 및 플랫폼 별 시점은 인게임 검증 필요 |
| 면 복원 | 권한 레코드와 보조 geometry 후보 분리. 같은 route + poll/stamp/owner/pose/scalar, 양측 실제 면/대응 모델, 동일 연결 성분의 승인 anchor 요구. F peak는 authorization only. 부분합의 최대64 모델과 기존 수치/strict majority/양측 4개 unique anchor 유지 | 정확 복원은 기존 권한 레코드 경로 유지, 추가 geometry-only는 근사 모델 경로에서 사용. 진짜 substep provenance 미확인이라 scalar merge 금지. Episode77의 실제 42개 귀속/25 seed 결과는 미확정 |
| Stress | `unsafePhysicsPhase`를 일시대기로 분리하는 gate 및 검증 사유 로그. 원래 TTL, visited/root, dirty/replay, receipt/가중치 유지 | 모든 STALE_NODE 세부 원인/ApplyId 대응 및 추가 revision별 캐시 최적화는 미구현. 기존 알고리즘을 보존하며 근거 없는 무효화 완화 안 함 |
| 진단 | 핵심 witness DEBUG evidence slot, reason count, source/region/coverage/F plan/Stress 출력. 기존 채널 정책·출력 cap 유지 | Astra §10의 모든 필드를 전부 동일한 join key/구조로 제공하지는 않음. 로그 OFF/ON의 실제 in-game 결과 비교 필요 |

Native 처리의 별도 확장은 신규 Rust 소스/ABI/플랫폼 배포(Windows/Linux/Android, SableBridge 포함) 작업이다. legacy 배열의 cap 해제, 재호출, 누락 F 추정, PDD 자체 임의 hook, 새 미확인 API를 추가하지 않았다. 따라서 포화된 기존 Sable JAR의 충돌 승인 자체를 복구하지 못할 수 있다.

## 3. API·수치 정적 검토

Minecraft 1.21.1, NeoForge 21.1.228, Java 21, ModDevGradle 2.0.78, Sable 2.0.6, Sable Companion 1.6.0, Create 6.0.10, Aeronautics 1.3.2, Copycats+ 3.0.11 대상. 기존 Gradle classpath/Wrapper/JUnit Jupiter 5.11.4 보존, 새 의존성 없음. 첨부 Sable JAR 및 내장 Rapier JAR bytecode에서 `SubLevelPhysicsSystem.tickPipelinePhysics`: `ServerSubLevel.applyQueuedForces` 이후 `PhysicsPipeline.physicsTick(D)V` 호출 확인. `Rapier3D.clearCollisions(long)` 원래 native 및 `RapierPhysicsPipeline.processCollisionEffects()` 원래 경로 보존. Sable의 실제 collider bakery가 개별 block box를 cell-local 0..1로 제한하는 경로 확인. 새로운 지역 검사에서 비유한/범위 밖 shape 또는 pose는 보류한다. 실제 배포 Native 바이너리와 pinned Rust source의 빌드 동일성은 미확정. Create/Aero/Copycats의 모든 API를 재검증한 것은 아니며 이번 변경은 새 API를 호출하지 않는다.

- F cap 40,000,000, 기존 0.1 gain / floor 2 / maxGroupQ, 1 최소 승인 Q, 양측 half-share, 70:30 전파, 탄성/피해/변형/Stress 식 변경 없음.
- 국소 분리 0.25 기준, floating-point 1e-5 보수 하한(정확 0.25 경계는 추가 승인하지 않음), 양측 실제 후보 모두 통과해야 한다. 0.30/0.251 → 승인 가능한 기하, 0.2499/접촉 → 거절, NaN/Inf/폭발 → UNKNOWN. 기존 World fast path 수치 보존.
- 누락 → 기존 issued identity 유지 → 최신 독립 접근 없이 Q=0. 두 독립 clearance 샘플 사이 누락은 연속성을 끊는다.
- 후보 preGap finite 검사에 차분 overflow도 포함. 접촉점 한 개 또는 선형 anchor를 넓은 면으로 채우지 않음.
- Java 21 JavacTask.parse 구문 분석(main/test) 277개 파일, 오류 0; 타입 attribution·실제 compileJava/compileTestJava와 다름. Python 정적 검사 두 개 PASS. Git diff --check PASS. baseline 테스트 메서드 이름 비교 누락 0.

## 4. JUnit 및 Gradle 사용자 검증

기존 885 @Test 보존, 신규 16 @Test, 총 901 @Test / 140 테스트 Java 파일(실행 건수 아님). `DuoDcrtFixTest` 10, `AstraFixContactPatchTest` +3, `NativeCollisionTelemetryTest` +1, `LogSelectionTest` +1, `DuoDcrtStressGateTest` +1.

신규 fixture 기대: 99/100 legacy cap, 99 floor+1 다른 pair가 포화 시 unknown, unchanged raw array, unknown 발행 보존, 최신 증거 재승인/같은 tick 중복 금지, 2회 분리 재무장, cube 양측 0.25 경계·공통 회전·swap·slide·shape/budget unknown, NaN/차분 overflow, 승인 anchor 없는 patch 거절, 다른 region 보조 증거 거절, 6 inlier/2 outlier 복원, Stress 일시/영구 차단 분리, 채널 독립 라우팅. 모든 기대값은 실제 실행 미확정. 기존 assertion을 새 코드에 맞춰 약화시키지 않았다.

Astra의 45개 검증 요구와 실제 구현/fixture 범위는 다음과 같다. `기존/신규 단위`는 부분 계약 검증이며 실제 bridge/native 통합 성공이 아님.

| 설계 ID | 현재 검증 범위 |
|---|---|
| N01,N02 | 신규 legacy 배열/품질 fixture |
| N03 | 기존 지역/정규화 fixture 참고, 별도 complete 99+1 bridge fixture 미작성 |
| N04–N07 | Native 확장 미구현; 실제 Native/ABI 동등성 미검증 |
| D01–D04 | 신규 양측 gap/연속 sample/slide 단위 fixture, 접지 Plot 통합 미검증 |
| D05 | 기존 공간분리 fixture 및 paired surface 구현, 같은 owner의 복잡 contact-domain 통합 미검증 |
| D06,D07 | 신규 공통 강체 회전/owner swap, 미로드/예산/scale 거절, 실제 상대 회전 연속성 미완료 |
| D08 | 신규 후보 gap 하한 수치 fixture, 실제 seam 2×2 통합 미작성 |
| S01,S02 | 신규 UNKNOWN/FSM, 기존 region reserve/finish 회귀 |
| S03 | 기존 generation/region cap, 전체 merge/split/restart 통합 미작성 |
| V01–V03 | 기존 approach/frame fixture 유지, PRE_STEP 진단만 추가 |
| V04,V05 | 회전-only 권한 미구현(미검증 단위·substep); 기존 권한 보존 |
| V06 | 기존 epoch/pose gate 회귀, optimizer 실제 실행 미검증 |
| F01,F02 | 기존 5x5/단일점/공선/구멍 fixture |
| F03 | 신규 권한 anchor가 있는 geometry-only patch, 실제 50→8 사건 원시 데이터 없음 |
| F04 | 기존 scalar/poll 분리 fixture; phase 입증 merge 미구현 |
| F05 | 신규 다중 outlier fixture + 기존 단일/충돌 모델 |
| F06–F09 | 기존 hole/overlap/reservation/propagation 회계 fixture 유지 |
| Q01–Q03 | 기존 Stress root/합류/incarnation fixture 유지 |
| Q04 | 신규 관측 gate fixture, 실제 temporary retry/TTL 통합 미검증 |
| Q05–Q07 | 기존 replay/limit/clock/TTL/receipt fixture 유지, 새로운 revision pass 최적화 미구현 |
| C01,C02 | 기존 cache 및 owner 계약 유지; 추가 선택 무효화 구현 미완료 |
| L01,L02 | 기존/신규 channel parser, reason route, RogTrace budget fixture |
| L03 | 동일 선택 fixture OFF/DEBUG 별도 Gradle JVM 작업 추가. 전체 Credit/Receipt 바이트 동등성 별도 검증 미완료 |

실행(사용자):
```sh
./gradlew clean test --no-daemon
./gradlew duoDcrtTest duoDcrtLogOffTest --no-daemon
./gradlew build --no-daemon
```
Windows는 `gradlew.bat` 사용. Gradle의 새 Test 작업은 전체 기본 `test`를 대체하지 않는다. 실제 `compileJava`, `compileTestJava`, `test`, `processResources`, `jar`, `build`, Actions 모두 새 버전 미실행/미검증. 결과는 `build/test-results/test`, `build/test-results/duoDcrtTest`, `build/test-results/duoDcrtLogOffTest`의 XML 및 Gradle 로그 제출. 결과 JAR: `build/libs/physical-destroy-deform-0.6.1-duoDCRTFix.jar`.

## 5. 로그와 두 세션 검증

상세 진단 기본 OFF. 안전 오류·기존 필수 시작 메시지는 남는다. `pdd.logs` 명시값이 legacy 플래그보다 우선. `all`은 전체 채널, `off`는 명시적 비활성. DEBUG만 주면 상세 채널을 활성화하지 않는다. 기존 로그 예산을 보존한다.

세션 A — Native/DCRT/접촉/F:
```
-Dpdd.logs=native,contact,force,perf -Dpdd.diagnostics.mode=DEBUG -Dpdd.rog.maxPerTick=128 -Dpdd.rog.maxCharsPerTick=65536 -Dpdd.rog.seedLimit=128
```
같은 재료/크기/속력의 World–Plot, 양 Plot 공중, 한쪽/양쪽 World 지지, 바닥 지속 중 신규 벽, 접촉 지속/slide, 실제 분리 2 sample 후 재충돌, 공통 회전 및 상대 회전, 5×5/10×10 정면과 실제 꼭짓점, 다수 접촉으로 포화. 테스트 시각, Pair/구조 좌표, 실제 면적, 충돌 방향을 기록. `NATIVE_BATCH_SUMMARY`, `DCRT_OBSERVATION_UNKNOWN`, `DCRT_LOCAL_GAP_*`, `DCRT_CLOSING_SUMMARY`, `DCRT_WITNESS_PROOF`, `DCRT_COVERAGE_CANDIDATES`, `PATCH_GROUP_SUMMARY`, `CONTACT_PIPELINE_SUMMARY`, `F_PLAN_SUMMARY`, `DCRT_CREDIT_SEAL` 대조. 지속 지지·포화 unknown Q0, 새 증거만 credit, 양측 유효 seed와 후속 전파 수 분리, F/Q 회계 일치. legacy cap에서는 포화 충돌 승인 실패가 남을 수 있으므로 그 경우를 독립 집계. 필요 시 같은 세션의 선택 실패 episode만 `-Dpdd.diagnostics.mode=TRACE -Dpdd.rog.traceEpisode=<episodeGeneration>`으로 추가 진단(재시작 필요한 JVM 인수이며 최초 2세션 이후 추가 진단은 별도 요청 시). 실제 F cap까지 재현하면 saturation과 native cap 구별.

세션 B — Stress/변형/저장:
```
-Dpdd.logs=stress,commit,damage,deform,copycat,lineage,storage,perf -Dpdd.diagnostics.mode=DEBUG -Dpdd.rog.maxPerTick=128 -Dpdd.rog.maxCharsPerTick=65536 -Dpdd.rog.seedLimit=128
```
다중 root/같은 깊이 합류/순환, root 직접파괴, 동일 state 재설치, Copycat 변경, Plot split, 저장 재접속, TTL 정산. `STRESS_VALIDATION_SUMMARY`, `STRESS_TEMPORARY_UNAVAILABLE`, 기존 job replay/sealed/unused/deadline/receipt 로그 비교. 기존 root 재진입 차단, 기존 Q/ApplyId 재사용, 기한 연장/이중 지급 금지. 월드 백업 후 별도 테스트 월드 사용. 두 세션 전체 latest.log 및 실제 Gradle/Actions 결과 제출.

## 6. 배포 판정

전체 소스 TEST-APPLY 후보. PDD 단독의 수정과 upstream 확장이 필요한 미해결 Native 문제를 구분한다. 구현 전체 완료/실제 빌드 검증/인게임 성공 상태 아님. ZIP의 root와 파일 무결성 검사는 별도 외부 배포 보고에 기록한다.
