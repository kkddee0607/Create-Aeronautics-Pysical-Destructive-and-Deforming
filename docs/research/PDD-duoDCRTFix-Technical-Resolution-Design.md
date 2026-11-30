# PDD 0.6.1-duoDCRTFix 상세 해결 설계 검토서

작성일: 2026-11-30. 상태: **문제 명세 정정 확정 / 해결 설계 제안 / IDS 개정 미승인 / 구현 없음**.

이 문서는 사용자가 제시한 30개 문제의 최종 정정을 통합하고, 구현 가능한 해결 절차와 현재 증거로 불가능한 범위를 구분한다. 기존 IDS를 변경하거나 새 개발 버전을 승인하는 문서가 아니다. 모든 새 자료형·메서드 이름은 별도 표시가 없는 한 PDD 내부 설계 제안이며, 외부 모드에 이미 존재하는 API라는 뜻이 아니다.

## 1. 결론과 적용 경계

현재 구조에 승인 예외를 더 붙이는 방식만으로는 충분하지 않다. `RealFixRuntimeBridge`의 처리 흐름을 **관측 품질, 지역 접촉 이력, 독립 충격 권한, 접촉면 배분 증거, 기존 F 전달 증거, 실제 변경 트랜잭션**으로 분리하는 구조 변경을 권고한다. 기존 원장·물성·안전 커밋·저장 구현은 재사용한다.

다만 재설계가 없는 Native 정보를 만들어 주지는 않는다. 현행 15-double 배열에서 잘린 레코드, 실제 접촉 substep, 개별 접점 impulse를 복원할 수 없다. 따라서 다음 두 경로를 명시적으로 구분한다.

1. **현행 JAR 호환 경로:** 독립 형상 증거까지 차원 전체 UNKNOWN으로 무효화하는 문제, 지속 접촉 전달과 Credit FSM의 결합, 접촉면 탐색·모델 예산 배치, 재검증·재시도·진단을 개선한다. 포화 상황의 모든 신규 충돌 승인을 보장하지 않는다.
2. **관측 능력 확장 경로:** Sable/Android Native의 버전이 일치하는 수동 관측 exporter를 별도 개발·검증해야 포화 손실과 정확한 시점 연결을 근본적으로 해결할 수 있다. 현재 첨부 JAR에는 그 exporter API가 없다. 본 문서는 필요한 계약만 정의한다.

Stress의 높은 미사용은 캐시 개선만으로 해결되지 않는다. 기존 Root 재진입 금지를 유지하면 높은 정산 비율은 남을 수 있다. 이를 바꾸는 통합 응답 그래프는 IDS 개정 후보로만 제시한다.

## 2. 확보한 기준과 증거 수준

| 항목 | 확인 결과 |
|---|---|
| Repository | `kkddee0607/Create-Aeronautics-Pysical-Destructive-and-Deforming` |
| 이번 조회 main | `ee4cd7211a7372f4c59fa00f31408aab13c48dc6` |
| Git Tree | `1500095f1960c76f890b6d2fa4addde568ef37c8` |
| 로컬 무결성 | 437개 Tree 항목의 파일 바이트를 Git Blob SHA와 비교, 불일치 0 |
| 소스 버전 | `0.6.1-duoDCRTFix` |
| 설계서 | 저장소 IDS 1.0.10과 첨부 IDS 바이트 동일 |
| 분석 | 소스·테스트·Gradle·검증 보고서·로그·선택한 실제 JAR 클래스 정적 분석 |
| 미수행 | Gradle/JUnit/Actions 실행, 게임 재현, Native 바이너리 빌드, 소스 수정 |
| 미확보 | Android SableBridge 2.2의 정확한 Native 바이너리와 upstream 빌드 대응 증거 |

`확정`은 실제 읽은 코드·바이트·로그 사실이다. `원인 후보`는 그 사실로부터 추론한 실제 장면의 원인이다. `제안`은 구현 전 설계다. 정적 검토를 실행 성공으로 표현하지 않는다.

### 2.1 원문 문제 명세의 최종 정정

| ID | 최종 분류와 정정 내용 |
|---|---|
| P0-01 | 외부 관측 상한 확인. 100개 반환은 포화이며 매번 실제 절단됐다는 증거는 아니다. Android와 upstream 동일성 미확인. |
| P0-02 | batch 품질을 Pair에 일괄 적용하는 구조 확인. 특정 Pair의 누락·완전성은 모두 미증명. 레코드 수가 적다고 완전하지 않다. |
| P0-03 | substep 연결 부족 확인. 최초 PRE와 최종 접촉 기록의 시간 대응은 미완료. |
| P0-04 | 접지 상태의 독립 충돌 실패는 사용자 재현 및 거절 로그가 있는 기능 문제. 모든 사례의 원인이 하나라고 확정하지 않는다. |
| P0-05 | 같은 처리 주기의 불완전 차원에서 미관측 기존 Pair의 독립 형상 분리 검사를 건너뛰고 사전 재무장 후보도 제외하는 코드 확인. 영구적인 차원 전체 정지라는 뜻은 아니다. |
| P0-06 | 국소 `PROVED` 출력 없음. `CONTACT_OR_NEAR`는 요구 분리 증명 실패이며 실제 접촉 확정과 같지 않다. |
| P0-07 | 공유 256회 셀 읽기 예산과 footprint 128 제한 확인. 특정 Pair의 무한 기아는 아직 실측 미입증. |
| P0-08 | tick 30359의 46개 레코드에서 `NO_POSITIVE_GAP` 확인. 46회의 독립 충격 누락이나 46건 모두 오거절이라는 뜻은 아니다. |
| P0-09 | 지속·슬라이딩·분리·합류·새 원인의 통합 회귀 부족. consumed 상태가 너무 넓게 전파되는지 검사 필요. |
| P1-10 | 회전 전용 접근 권한 미완료. 각속도 getter 존재만으로 단위·시점·접점 대응까지 검증되지 않는다. |
| P0-11 | 27개 요약에서 직접 202, 정확 복원 313, 최종 395; Seed 1/1 8건. 사건·측별 대상 누적이며 전역 고유 블록 수가 아니다. |
| P0-12 | Episode 12는 직접 1/1, 정확 1/1, 최종 1/1. 후속 F 전파 이전의 복원 실패 사례다. 실제 넓은 면이었는지는 장면 증거 추가 필요. |
| P1-13 | `PATCH_INCONSISTENT_CORRESPONDENCE` 상세 출력 5건, 계측 11건, 생략 6건. 이미 복수 이상점 후보 탐색이 존재한다. |
| P1-14 | 분배 모델의 제약과 공간 정확성 검증 부족. 50:50·상대 E 미확정 정산 자체를 코드 오류로 분류하지 않는다. |
| P0-15 | Credit 25건 중 교차 간선 사용 1건. 교차 전달 가능 사건의 분모가 없어 성공률 계산 불가. 제3 owner 최종 커밋은 별도 확인 대상. |
| P0-16 | `sourceComplete` 및 이전·현재 ACTIVE/DUPLICATE 조건으로 전달 후보를 제한하는 결합 확인. |
| P1-17 | F-first 정책의 실제 구조별 회귀 부족. 70:30 등의 수치가 현재 실패의 직접 원인이라는 증거 없음. |
| P0-18 | 15개 고유 작업 예약 Q 8,838.9872, 미사용 6,801.9692. 높은 미사용은 관측 사실이며 자동 버그 판정은 불가. |
| P1-19 | 같은 15개 작업에서 ROOT_REENTRY 6,646.9035. 미사용의 97.72%, 예약의 75.20%. 현행 정책의 실제 지배적 결과다. |
| P1-20 | 재검증·복구 통합 회귀 부족. 위 15개 요약은 SEALED/pendingQ=0/finished=true; TTL·STALE가 이 표본 미사용의 주원인이라는 근거 없음. |
| P1-21 | 물성 균형은 상위 승인·분포가 불안정한 상태에서 확정 불가. 재질 탓과 승인 거절을 분리해야 한다. |
| P2-22 | Slime CSV T=19, 코드 T≥64. IDS에 명시된 개발 보정이며 이번에 바꾸지 않는다. |
| P1-23 | 변형 RESULT 86건: 임계 미달 79, BLOCKED 5, DEFERRED 2. 실제 이동 성공 미확인이지 기능 부재 증거는 아니다. |
| P1-24 | 검증되지 않은 방향의 이동 금지는 현행 계약. 회전 증거 부족에 따른 적용 범위는 미완료. |
| P1-25 | 승인·피해 계획·실제 파괴의 사건 연결 검증 부족. 각 veto의 정당성을 개별 판정해야 한다. |
| P1-26 | 최신 로그 Copycat liveReads/targetReads=0. 이번 시험의 물성 소비 미검증. Catwalk 등록 이상과 핵심 충돌 실패의 인과관계 없음. |
| P1-27 | 실제 Native 블록 대응 관측 경로 존재. split/merge/reassembly 전체 연속성 미검증. |
| P1-28 | F/Q 25/25 정합은 승인 완전성·공간 정확성·실제 커밋 성공을 보증하지 않는다. |
| P1-29 | 이번 버전 `DCRT_WITNESS_PROOF` 상세 19건 존재. 현재 결함은 전면 로그 부재가 아니라 단계 간 인과 추적 부족이다. |
| P2-30 | 상한 존재와 상한 때문에 실제 유효 충돌이 소실되는 문제를 구분. 로그 OFF/ON의 물리 결과 동등성은 별도 회귀 필요. |

기존의 “접촉면은 해결됐으므로 Stress에 집중” 판정은 철회한다. 반대로 “0.6.x에서 Stress가 추가됐으므로 Stress가 충돌 회귀의 직접 원인”이라는 인과관계도 아직 입증되지 않았다.

### 2.2 실제 JAR 조사 범위

| JAR | 이번 정적 확인 | 사용 범위와 한계 |
|---|---|---|
| Sable 2.0.6 | 내장 Rapier JAR의 `Rapier3D.clearCollisions(J)[D`는 package-private static native; `RapierPhysicsPipeline.processCollisionEffects()V` private; `physicsTick(D)V` public | 기존 반환 배열의 수동 관측 가능. 절단 전 배열을 반환하는 공개 API는 확인하지 못함 |
| Sable 2.0.6 | `SubLevelPhysicsSystem.tickPipelinePhysics`, `RigidBodyHandle.getLinearVelocity/getAngularVelocity`, `SubLevelAssemblyHelper.moveBlocks` 선택 클래스 역컴파일 | 실제 호출 순서·getter·블록 이동 관측 근거. 정확한 Android solver 단위 보증은 아님 |
| Create 6.0.10 | `KineticBlockEntity`, `SuperGlueEntity`, `CopycatBlockEntity` | 기계·glue 변경 부작용과 읽기 검사의 근거. 네트워크를 임의로 다시 조립하는 API를 새로 가정하지 않음 |
| Aeronautics bundled 1.3.2 | 내장 Aeronautics/Offroad/Simulated 목록, Aeronautics의 `ContraptionColliderMixin`, `SimAssemblyHelperMixin`, Simulated의 `HoneyGlueEntity` | 프로펠러 entity 충돌·조립·glue는 별도 경로. 해당 믹스를 전체 Plot 접촉 공급자로 오인하지 않음 |
| Copycats+ 3.0.11 | `ICopycatBlockEntity.getMaterial():BlockState`, `IMultiStateCopycatBlockEntity.getMaterialItemStorage()`, `MaterialItemStorage.getMaterialMap():Map<String,BlockState>`, `IMultiStateCopycatBlock.storageProperties():Set<String>`, `partExists(BlockState,String):boolean` | 현행 선택 resolver 유지 가능. 클래스 존재가 모든 Copycat의 이동·드롭 안전성을 뜻하지 않음 |

Create/Aeronautics의 선택 클래스 확인을 전체 JAR 실행 검증이라고 주장하지 않는다. 원본 클래스 descriptor 및 CFR 0.152 역컴파일을 분석에 사용했으며 모드를 실행하지 않았다. JAR-in-JAR의 존재와 Gradle compileClasspath 포함은 다른 문제다. 현재 `build.gradle`은 Sable-common 2.0.6, Companion 1.6.0, Java 21, NeoForge 21.1.228, JUnit 5.11.4를 사용한다. 실제 의존성 해석은 사용자 검증 사항이다.

## 3. 현재 호출 경로와 재설계 경계

### 3.1 현재 순서

Sable JAR에서 확인한 물리 순서:

1. `pipeline.prePhysicsTicks()`.
2. substep마다 mass 갱신, 각 Plot의 `prePhysicsTick`, Sable pre 이벤트.
3. 현행 PDD `SableStepSnapshotMixin`의 `onPre`: **queued force 적용 전** PRE_SOLVER 수집.
4. `applyQueuedForces`.
5. PDD `onPreStep`: 실제 `pipeline.physicsTick(dt)` 직전. 현재 진단용.
6. solver, 제거 처리, pose 갱신, post 이벤트.
7. 전체 substep 종료 후 `pipeline.postPhysicsTicks()`와 `processCollisionEffects()`.
8. `clearCollisions()` 반환 배열을 `RapierCollisionTelemetryMixin`이 원본 그대로 반환하면서 관측.
9. `NativeCollisionTelemetry.drain`, `NativeEffectGroups`, `RealFixRuntimeBridge`, `DcrtContactBatch.select`.
10. R2 대상 감사, `Prepared.expand`, 정확 복원, `ContactFacePatch`, `ContactCreditLedger`, `ForcePropagation`.
11. `MaterialPlanner` 및 World/Plot Intent; Stress 예약·계산·handoff, Move 및 안전 커밋, Receipt.

`onPreStep`에서 값을 읽었다는 사실만으로 solver가 queued force를 적분한 **접촉 직전 속도**를 확보한 것은 아니다. force accumulator와 velocity 갱신 시점을 추가로 구별해야 한다.

### 3.2 권고 구조: 권한별 증거 분리

새 내부 데이터 계약 후보:

| 증거 | 키·내용 | 허용되는 판단 |
|---|---|---|
| ObservationEvidence | scene/dimension/poll/substep capability, 원본 record, 소유자 epoch, 누락 범위 | 무엇을 관측했고 무엇을 모르는가 |
| SeparationCertificate | Pair/region, 양측 shape revision·pose·시각, 검사 domain, 긍정 gap 하한 | 해당 지역의 분리만 증명 |
| ImpactAuthorization | 독립 원인·접근·R2·원장 상태, 사용할 원본 force 출처 | 신규 Credit 발행 후보 |
| SurfaceEvidence | 승인 영역과 연결된 양측 실제 표면·대응·신뢰 종류 | 이미 승인된 F의 초기 Seed 배분 |
| TransportEvidence | 현재 압축 접촉·양측 형상·시점·방향·재질 | 이미 존재하는 F의 이동 |
| MutationIntent | CreditId/ApplyId, target incarnation/material revision, before-state | 최종 재검증 뒤 서버 변경 |

증거는 불변 값으로 전달한다. boolean `complete` 하나로 전부 대표하지 않는다. UNKNOWN은 관측 품질이고, consumed는 이미 지출한 권한이다. UNKNOWN 발생 시 consumed를 지우지 않으며, 독립적인 최신 형상 증명의 참·거짓도 덮어쓰지 않는다.

기존 `GameImpactCredit`의 Pair 단위 1회 발행 상한, `ContactCreditLedger`의 봉인, 커밋 Receipt는 유지한다. `RealFixRuntimeBridge`는 이 단계들의 순서를 조정하는 역할로 좁힌다. 새 거대한 전역 물리 관리자를 만들 필요는 없다.

### 3.3 결정 순서

1. 동일 processing stamp의 원본 입력을 동결하고 범위별 품질을 계산한다.
2. generation/좌표/원본 시간 증거를 검사한다.
3. 지역 추적과 독립 형상 증명을 평가한다. 아직 Credit을 발행하지 않는다.
4. 모든 Pair의 직접 충격 후보를 먼저 결정한다.
5. 직접 승인 영역만 F peak에 참여시킨다. 보조 형상 기록은 peak를 높이지 않는다.
6. 승인 영역의 접촉면을 복원하고 대상·미확정 몫·재질을 봉인한다.
7. 직접 후보와 독립적인 지속 접촉 증거로 전달 그래프를 만든다. 순회 순서에 따라 secondary 자격이 달라지지 않게 한다.
8. 기존 F-first를 한 번 실행하고 원장을 봉인한다.
9. 기존 정책으로 damage/deform/stress를 계획한다. 개정 응답 모델은 별도 policy revision에서만 선택한다.
10. 서버 안전 시점에서 동일 ApplyId로 변경·readback·Receipt·복구를 수행한다.

상위 단계의 후보 생성은 하위 변경 권한이 아니다. 현재 자료로 증명할 수 없는 입력은 해당 기능만 보류하며 별개의 증거까지 무효화하지 않는다.

## 4. Native 관측 상한과 불확실성

### 4.1 근본 한계의 증명

같은 반환 prefix P(100개)를 갖는 두 실제 장면을 생각한다. 장면 A는 P만 생성했고, 장면 B는 P 뒤에 새로운 Pair의 충돌 X를 생성했다. `truncate(100)` 이후 관측은 동일하다. P만 받는 Java 알고리즘은 A와 B를 구별할 수 없다. Pair에 속한 반환 수가 1개·7개라는 사실도 이 구별을 제공하지 않는다.

따라서 다음은 불가능하다.

- 단순 버퍼 증대로 Native가 이미 폐기한 데이터를 복원.
- 같은 `clearCollisions()`를 다시 호출하여 다음 페이지를 얻음. 확인된 upstream은 반환 후 원본 버퍼를 비운다.
- 반복 poll이나 앞뒤 틱 표본을 합쳐 같은 사건의 완전한 관측으로 승격.
- 포화 poll의 작은 Pair를 경험적 확률만으로 COMPLETE 처리.
- 바닥 레코드를 Java에서 제거하여 이미 사라진 벽 기록을 확보.

### 4.2 현행 API에서 가능한 범위 격리

`NativeObservationQuality`를 논리적으로 다음 축으로 나눈다. 새 구조 이름은 제안이다.

- transport integrity: 배열·큐·capture 전달의 무결성.
- batch coverage: 해당 exporter가 보내기로 한 보고서의 완전성.
- pair coverage: Pair별 생성/반환 수가 검증된 경우에만 COMPLETE.
- positive record validity: 실제 받은 개별 기록의 owner/epoch/값 유효성.
- geometry validity: 별도의 같은 시점 형상 증명 유효성.

현재 API에서 cap 발생 시 batch/pair coverage는 UNKNOWN을 유지한다. 신규 Credit의 현행 cap 거절도 유지한다. 대신 형상만으로 입증하는 분리 검사와 후보 이력 갱신은 Native cap 때문에 건너뛰지 않는다. 이 변경은 cap을 분리 근거로 쓰는 것이 아니다. **서로 다른 출처의 긍정 분리 증거를 보존하는 것**이다. IDS §22.2.2의 UNKNOWN 범위 해석은 개정 문구로 명확히 해야 한다.

반례: 포화뿐 아니라 owner generation이 달라졌다면 기존 형상 certificate도 폐기한다. frame 자체가 잘못됐으면 그 frame에 의존하는 모든 증거를 보류한다. 지역 결함을 무조건 좁히는 것이 아니라 의존 범위만큼 전파한다.

### 4.3 절단 전 관측 확장 계약 — 외부 작업 필요

기존 solver·callback·원본 100개 배열·횟수·순서·예외를 그대로 두는 **추가 수동 관측 채널**이 우선 후보다. 실제 구현 지점은 확인한 upstream `reported_collisions` 생산부 또는 절단 직전이다. 새 JNI 이름·ABI는 아직 확정하지 않는다.

필수 계약:

1. solver 보고를 생산하는 동안 원본 경로와 독립된 bounded 관측 버퍼에 복사하거나, 절단 전에 불변 snapshot을 만든다. 포인터를 solver 종료 후 임의 참조하지 않는다.
2. scene generation, tick, exporter sequence, Pair별 생성·전달·유실 수, 전체 overflow 상태를 함께 봉인한다.
3. `generated(P)=delivered(P)`이고 해당 Pair metadata 자체가 완전할 때만 Pair COMPLETE. metadata 저장도 포화되면 전체 미지 범위를 남긴다.
4. 한 Pair가 넘친 경우 다른 Pair의 완전성이 별도 확인되도록 Pair별 계수와 overflow 범위를 분리한다. Pair 목록 자체의 완전성도 필요하다.
5. floor/support 분류로 원본 solver 보고를 제거하지 않는다. 추가 관측 채널은 Pair별 공정 배분 또는 완결된 Pair 묶음 전달을 할 수 있다. 같은 Plot–World Pair 내부의 바닥/벽 경쟁에는 Pair 분배만으로 부족하다.
6. substep ID를 추가할 경우 worker의 실제 event 발생 시각과 정확히 연결해야 한다. Java 수신 순번이나 manifold 배열 index를 영구 contact ID로 쓰지 않는다.
7. 물리 thread에서 파일 IO, 월드 조회, 동기 대기, 무제한 할당을 하지 않는다. 관측 버퍼가 가득 차면 구체적인 loss를 보고하고 원본 물리 계산을 진행한다.
8. Windows/Linux/Android Native 각각 원본/확장 바이너리, SableBridge loader, ABI·버전 handshake, 재진입·병렬 event의 동작을 검증한다.

전체 고부하에서 무손실과 고정 메모리를 동시에 무조건 보장할 수는 없다. 보장할 것은 상한 내 완전성, 상한 초과의 정확한 범위, Pair별 공정성이다. Native 확장이 확보되기 전 “접지 충돌 문제 완전 해결”이라고 약속하지 않는다.

**일부 받은 record만으로 신규 승인하는 대안도 검토했다.** 수학적으로 실제 독립 충격의 존재 증명은 모든 접촉의 완전한 열거와 같지 않다. 누락과 무관하게 성립하는 source-bound 충격 certificate, 완전한 소비 이력, 확정된 해당 지역의 배분 domain이 있다면 관측된 eligible peak만 사용하는 하한 예산 정책을 정의할 여지는 있다. 하지만 legacy의 시점·원인·지역별 scalar 대응이 불충분한 현재 상태에서 단순 `cap=false` 우회로 구현할 수 없다. 누락 기록이 존재해도 승인 증명이 변하지 않는다는 성질을 증명해야 하며, 원래 Pair peak보다 작다는 사실만으로 올바른 target·원인까지 보증되지 않는다. 현행 IDS의 cap 금지와도 다르므로 이번 권고 구현 경로에 포함하지 않는다.

### 4.4 force 의미의 추가 제한

upstream `handle_contact_force_event`는 contact pair의 `total_force_magnitude`를 여러 manifold point에 반복 기록한다. 이는 개별 접점 force/impulse가 아니다. 같은 Pair의 바닥·벽 효과가 섞이면 레코드 필터링으로 scalar의 지역 기여까지 분해할 수 없다. IDS의 대표 peak는 게임 예산으로 유지하며, 지역별 물리 impulse를 주장하려면 별도 실제 solver 자료와 단위를 확보해야 한다.

### 4.5 비용·회귀

현행 분리형 품질은 O(R) record 처리와 O(P) Pair metadata다. Native 확장은 O(R_generated) 생산 비용이 있어 별도 성능 검증 대상이다. 테스트: 99/100/101개, 바닥 100+벽 1, Pair A overflow와 Pair B complete, metadata overflow, 동일 poll 재전달, 순서 permutation, callback 반환 배열 동일성, 관측 OFF/ON에서 solver 설정·호출 순서 동일성을 확인한다. 상세 기대값은 §13에 정의한다.

## 5. DCRT 지역 충돌·재무장 재설계

### 5.1 근본 원인과 수정 대상

대상: `RealFixRuntimeBridge`, `DcrtContactBatch`, `DirectionalContactRegions`, `DcrtSpatialFootprint`, `DcrtLocalGap`, `GameImpactCredit`, `RegionalContactProof`, `NativeApproachEvidence`.

현재 흐름은 Pair의 완전성·FSM 상태·지역 이력·새 접근·국소 분리·전달 자격을 한 번에 판정한다. `incompleteDimensions`에서 미관측 Pair를 먼저 UNKNOWN 처리하고 `continue`하여 독립적인 형상 검사를 차단한다. 지역 검사는 같은 평면의 연결 면까지 넓게 따라가므로 떨어진 충돌 지역과 지속 접촉면이 검사 범위에서 다시 결합할 수 있다. 예산 종료도 이력 의미와 섞인다.

기존 구조를 유지한 단일 조건 완화는 추천하지 않는다. **Pair 원장 관리와 Region의 증거 상태를 분리하는 재설계**가 적절하다. 기존 클래스 이름을 반드시 폐기할 필요는 없으며 데이터 계약과 호출 순서를 변경한다.

### 5.2 직교 상태

Region마다 다음을 별도 보유한다.

- 관측 상태: VALID_POSITIVE / ABSENT_UNPROVEN / INCOMPLETE / INVALID_EPOCH.
- 형상 상태: CONTACT_PROVED / SEPARATION_PROVED / UNPROVEN.
- 충격 권한: UNARMED / ARMED / RESERVED / CONSUMED.
- 이미 소비한 원인: CreditId와 consumed lineage. 후속 관측 누락으로 삭제하지 않는다.
- 독립 분리 증명 chain: 동일 region identity·generation에서 유효한 두 sample.

예산 부족은 `UNPROVEN`을 뜻한다. 실제 분리도 실제 접촉도 아니다. 이전 consumed 사실은 유지하고, 연속 2회 분리가 필요한 chain은 중간 시점의 분리가 미증명이면 연속으로 계산하지 않는다. 이후 최신 증거로 다시 두 sample을 확보한다.

### 5.3 접촉 지역의 정의

지역을 “같은 평면에 연결된 구조물 전체”로 정의하지 않는다. **같은 시간의 양측 표면이 실제 접촉 가능한 범위에서 만나는 연결 성분**으로 정의한다.

1. 검증된 각 record를 양측 owner-local face와 face polygon에 연결한다. 각 face는 owner/generation/cell/incarnation/shape revision/normal을 가진다.
2. 같은 source cohort에서 양측 접촉 가능 polygon을 구한다. 정확한 상대 pose가 없는 legacy 기록은 기존 검증된 대응 chart 범위만 사용한다.
3. 양측에서 접촉 polygon이 실제로 이어질 때만 같은 성분으로 연결한다. 한쪽 구조물 면의 인접성만으로 합치지 않는다.
4. 양측 노출면에서 링의 구멍·비접촉 간극·다른 normal·다른 시간 cohort를 통과하지 않는다.
5. 과거 지역과 현재 지역은 양측 owner-local domain overlap, 검증된 상대 변환, normal 연속성으로 매칭한다. centroid 하나나 block 좌표 하나로 새 episode를 만들지 않는다.
6. split은 기존 consumed 원인의 부분 영역을 상속한다. merge는 부모 consumed 원인의 합집합을 상속한다. 불확정 부분만 UNKNOWN으로 두며 임의의 새 unconsumed region으로 승격하지 않는다.

슬라이딩으로 새 블록을 만났다는 사실은 새 타격이 아니다. 과거 접촉의 이동으로 설명 가능한 영역에는 consumed 이력을 이어 붙인다. 반대로 바닥과 벽처럼 법선·접근·접촉 domain이 독립적으로 증명되는 영역은 기존 바닥 이력으로 차단하지 않는다. **새 region이라는 이름 자체도 신규 Credit 근거가 아니다.**

### 5.4 양측 Plot의 국소 분리 certificate

World는 항등 변환으로 취급하고 Plot 양측을 같은 알고리즘에 넣는다. owner-local 점 x의 월드 변환을 다음과 같이 고정한다.

`T_owner(x) = position + R * (x - rotationPoint)`

storage/embedded 변환은 별도이며 COM epoch와 같은 시점이어야 한다. 양측 상대 변환은 `T_B^-1 * T_A`다. 비단위 scale·무효 quaternion·owner 교체는 현행 capability 밖에서 보류한다.

분리 증명 절차:

1. 이전 지역의 양측 접촉 domain D_A, D_B와 그 domain을 정의한 실제 shape revision을 확보한다.
2. 같은 검증 시점의 T_A/T_B로 D_A를 B-local, D_B를 A-local에 변환한다.
3. domain의 보수적 bounding volume과 기존 gap threshold를 사용하여 상대 형상 후보 셀을 구한다. 로드된 제한 영역만 읽는다.
4. A domain 대 B 후보, B domain 대 A 후보를 모두 검사한다. 중간에 모르는 형상·셀·incarnation이 있으면 증명 실패다.
5. 분리축의 간격은 실제 거리의 하한이다. 단위축 u에 대해 `g_u=max(min_B(u·x)-max_A(u·x), min_A(u·x)-max_B(u·x))`. 오차 ε를 뺀 하한이 기존 재무장 gap 이상일 때 그 후보와 분리됐다고 증명할 수 있다.
6. SAT 하한만으로 결론이 안 나면, 동일한 실제 convex face/box에 한해 bounded closest-feature 거리 계산을 선택적으로 수행한다. vertex-face·edge-edge·교차 검사를 모두 포함하고 수치오차를 뺀 거리 하한만 사용한다. 이 절차는 추가 정적/JUnit 검증 전 활성화하지 않는다.
7. 양측 domain 전체가 모든 상대 후보로부터 분리됐을 때 certificate를 만든다. 같은 region의 두 연속 유효 sample로 재무장한다.

**역할이 다른 두 수치를 섞지 않는다.** 현재 full/local rearm의 약 0.25블록 기준과 신규 접근 witness의 1/32블록 pre-gap 기준은 같은 임계가 아니다. EPS를 포함한 기존 경계 의미를 그대로 fixture로 고정한다. 정확히 0.25와 0.25+ε도 별도 테스트한다.

반대면 조사에서 새로운 접촉 성분을 발견하면 그것을 별도 관측으로 기록한다. 이를 이전 지역의 분리 성공이나 실패로 무조건 덮어쓰지 않는다. 다만 이전 domain과 연속적인 슬라이딩 접촉이면 분리로 인정하지 않는다. domain을 증명할 수 없는 legacy 표본은 기존 넓은 보수 검사로 fallback하며 이를 정밀 지역 증명이라고 부르지 않는다.

국소 후보 열거의 완전성은 허용한 collision shape의 공간 범위에도 의존한다. 현행 cell-local box 범위를 벗어나는 형상은 검증된 별도 spatial bound가 없으면 UNKNOWN이다. 한 셀 guard만 읽고 임의 모드의 멀리 돌출된 형상까지 모두 없다고 판단하지 않는다. 이 제약은 실제 사용 shape 지원 범위로 기록한다.

### 5.5 사전 후보와 예산 공정성

접촉 후에만 과거 분리를 찾으면 최초 충돌을 영구적으로 놓칠 수 있다. 기존 `readServerBounds`가 이미 읽은 Plot 목록과 bounds를 재사용하여, 인접 Pair 및 기존 region의 작은 주변만 후보로 유지한다. 공간 bucket 또는 기존 인덱스로 O(P²) 전 Pair 비교를 피한다. broad phase 후보는 조회 예약일 뿐 피해 증거가 아니다.

공유 예산은 유지하면서 owner/Pair/region을 round-robin으로 순회한다. 이전 종료 cursor와 실제 소모 work를 저장한다. 새 충격 후보가 지속 지지 검사 뒤에만 배치되지 않게 독립 queue를 둔다. queue가 차면 명시적인 미검증 상태를 남긴다. cap 숫자를 임의 증가시키지 않는다.

검사를 여러 tick에 나눌 때 다른 시점의 셀을 합쳐 certificate를 만들지 않는다. 불변 snapshot 또는 읽은 모든 셀·shape revision과 상대 pose의 최종 동일 시점 검증이 있어야 한다. revision 알림이 실제 모든 외부 변경을 덮지 못하면 캐시를 권위 증거로 쓸 수 없고 live 재검증으로 돌아간다. 상대 운동이 계속 바뀌어 certificate가 무효화되는 경우는 지연이 아니라 새로운 관측 필요로 분류한다.

복잡도는 실제 조사 셀 S와 후보 face-box 검사 K에 대해 O(S+K), 캐시는 현재 job/epoch 내 bounded다. 공정 순회는 기아 위험을 줄이지만 고정 예산보다 높은 지속 유입에서 모든 충돌 검증을 보장하지 않는다.

한 certificate의 최소 검증 비용 자체가 256 셀보다 크고 여러 tick의 안전한 snapshot 일관성도 증명할 수 없다면, 순회 공정성만으로 그 certificate를 완성할 수 없다. 우선 domain 축소·중복 읽기 제거로 기존 상한 안에 들어오는지 확인한다. 그래도 넘으면 모든 변경을 포괄하는 검증된 revision snapshot 계약 또는 상한 정책 개정이 필요하다. 아직 없는 전체 mutation 알림 API를 가정하거나 최종 재검증 비용을 계수에서 빼서 해결됐다고 표시하지 않는다.

### 5.6 첫 충돌·재충돌의 호출 조건

- **첫 충돌:** Native 원본 기록 + 정확한 owner/R2 + 독립 pre-contact gap/approach 또는 유효 full-pair 분리 권한 + F gate.
- **지속 지지:** 새로운 Credit 0. 기존 F 전달은 §8의 별도 증거로 판단.
- **같은 지역 재충돌:** 기존 consumed를 유지하고 실제 분리·재접근을 새 원인으로 확인한 후 1회 발행.
- **다른 지역 충돌:** 별도 domain·normal·독립 접근을 증명한다. floor의 rest/quiet 상태를 가져오지 않는다.
- **관측 누락 뒤 재등장:** 누락 자체로 재무장하지 않는다. 최신 독립 증거가 없으면 신규 Q 0.
- **최초 관측이 이미 접촉 상태:** 과거 gap을 만들어내지 않는다. 이 경우를 완전히 해결하려면 사전 관측 또는 더 강한 Native 원인 증거가 필요하다.

## 6. 회전·복합 운동과 시점 증명

### 6.1 수학과 부호

같은 시점의 월드 접점 p, 질량중심 c, 선형 속도 v, 월드 각속도 ω가 검증됐을 때:

`v_A(p_A)=v_A+ω_A×(p_A-c_A)`

`v_B(p_B)=v_B+ω_B×(p_B-c_B)`

현행 A inward normal n_A 정의에서는 `closing=-(v_A(p_A)-v_B(p_B))·n_A`다. World의 속도·각속도는 0이다. A/B 순서를 바꾸면 normal도 뒤집어 closing 결과가 같아야 한다. p_A와 p_B는 서로 다른 witness이며 임의로 동일점으로 맞추지 않는다.

fixture: c_A=(0,0,0), p_A=(1,0,0), ω_A=(0,0,1), v_A=0, B 정지, n_A=(0,-1,0)이면 closing=1. 반대 회전은 -1, 중심에서의 회전 기여는 0이다. 이것은 수학 단위 fixture이며 실제 Native의 단위 검증을 대체하지 않는다.

### 6.2 필요한 증거와 현재 한계

getter와 upstream의 `rb.angvel()` 경로는 확인됐다. 하지만 Android 실행 Native, shape local frame, COM 변경, 실제 event substep까지 연결하는 계약은 아직 없다. 회전 전용 승인을 활성화하려면 다음을 모두 충족해야 한다.

1. getter의 좌표계·시간 단위·각도 단위를 실제 대상 바이너리에서 확인.
2. capture 때의 COM/pose/mass epoch와 Native witness의 epoch 일치.
3. solver event와 PRE_STEP의 substep 대응 확인. 하나의 tick을 같은 substep으로 간주하지 않음.
4. orientation 변화와 각속도의 consistency를 보조 확인. endpoint 보간만으로 중간 궤적을 사실로 만들지 않음.
5. 접근 normal이 해당 contact region의 것인지 검증. floor/wall 평균 normal 금지.

legacy feed에서는 현재 검증된 선형 경로를 유지한다. 최초 호환 PRE를 사용하고 나중 rebound가 그 이전 접근을 기계적으로 취소하지 않도록 호출 경로를 일관화한다. 다만 “어느 PRE에서든 접근이면 승인”은 금지한다. 그 PRE와 실제 record가 같은 원인임을 연결할 수 없는 복합 운동은 UNKNOWN이다.

`NativeApproachEvidence.independentlyApproaching()`는 모든 snapshot에 대한 `approaching()`도 호출하므로 후속 반대 속도를 거절하는 경로가 남아 있다. `earliestClosing()`과의 사용 위치를 구별해야 한다. 신규 설계에서는 각 승인 경로가 채택한 source frame/normal/원인 키를 명시하며 오래된 all-frame 부정 조건을 무조건 제거하지 않는다. 시점 검증 없이 결과가 좋은 PRE를 고르는 동작도 허용하지 않는다.

### 6.3 자연스러움에 관한 명세 검토

접촉이 한 번도 떨어지지 않은 상태에서 외부 충격이 추가되는 현상은 현실에 존재한다. 현행 “분리 또는 별도 검증된 독립 원인” 조건은 이를 일부만 표현한다. 외력의 합계 변화·force peak 상승·속도 진동만으로 새 원인을 확정할 수는 없다. 일반 외력의 출처를 식별하는 검증된 event API가 없는 동안 이 범위는 **미지원 물리 의미**로 남겨야 한다. 원인 token을 Native/외부 입력에서 받는 확장은 IDS 개정 후보이며 현재 callback에서 추측하지 않는다.

## 7. 넓은 접촉면과 Anchor 복원

### 7.1 실패 단계와 기존 기능

`DcrtContactBatch.select`가 승인 record를 선택하고 `SableContactRegions`가 직접 타깃을 감사한다. 정확 복원은 승인 record 중심이며 geometry-only 후보는 주로 `ContactFacePatch`에 들어간다. `ContactCreditLedger.seedSide`는 최종 seed와 reserved 수를 사용하여 F를 나눈다.

Episode 12의 후보 18/승인 6/모델 Anchor 8/그룹 2/최종 1·1은 이 경로에서 면을 확보하지 못한 사례다. 원장 정규화나 F 전파가 넓은 초기 Seed를 다시 축소한 증거는 아니다. 다른 사건은 각 단계별로 따로 판단한다.

현재 partialFit에는 leave-one-out 후 비공선 triple 모델 탐색이 이미 존재한다. `points.size()>=64`면 앞선 leave-one-out만으로 trials 64개가 채워져 triple 후보가 들어가지 못한다. 이것은 확인 가능한 예산 배치 문제다. “복수 이상점 알고리즘 신규 추가”가 아니라 기존 탐색의 기회 배분을 고치는 과제다.

### 7.2 승인 증거와 배분 증거 연결

1. `ImpactAuthorization`에 승인된 region 및 원본 record 집합을 고정한다.
2. 같은 Pair/generation/source cohort에서 geometry-only 후보를 별도 모은다.
3. helper는 실제 양측 형상·normal·대응·지역 연결을 통과해야 한다. 승인 anchor와 같은 접촉 성분에 연결된 helper만 채택한다.
4. 검증된 helper는 정확 복원 또는 근사 복원에 들어갈 수 있으나, 직접 새 충격 증거·F peak·Credit 개수에는 절대 들어가지 않는다.
5. 서로 다른 source phase/substep 또는 검증되지 않은 scalar 그룹은 합치지 않는다. 같은 scalar도 같은 manifold 증거는 아니다.
6. 실제 기록이 없는 영역을 hull만으로 채우지 않는다. 모든 최종 블록은 양측 실제 노출면과 유효 대응 면적을 다시 확인한다.

정확 복원의 helper 입력 확대는 원래 승인된 동일 사건의 배분 계약 안에서 구현할 수 있다. 단, 현행 `fromRecord()`의 pose/양측 검증 요구를 모두 만족한 helper만 정확 증거로 승격한다. final pose를 event pose로 대신 사용하는 shortcut은 금지한다.

### 7.3 두 복원 경로

**경로 A: 같은 시점의 상대 pose가 검증된 경우.**

`T_B^-1*T_A`를 사용하여 실제 양측 face polygon을 공통 접평면으로 투영한다. 반대 normal, 기존 gap/penetration 기준, 양측 노출면을 검사한다. polygon 교집합을 셀별로 분할하고 내부 구멍을 유지한다. 정확한 변환이 있으므로 표본에서 상대 변환을 다시 추정하는 affine fit은 필요하지 않다. Anchor는 해당 접촉 성분의 사건 연결에 사용한다. 현행 legacy에서 이 capability가 성립하는 경우만 사용할 수 있다.

**경로 B: legacy 대응 chart가 필요한 경우.**

1. 기존 group 경계와 full fit을 유지한다.
2. full fit 실패 시 leave-one-out과 공간적으로 분산된 triple 후보를 결정론적으로 교차 생성한다. 전체 후보 64회·work cap은 유지하며 하나의 후보 종류가 전부 차지하지 않도록 한다.
3. 양측 4개 이상 독립 inlier와 strict majority, 기존 오차 1/32 및 scale/shear 기준을 유지한다.
4. 동일 A 위치에 상충 B 대응이 있으면 이를 단순 중복으로 제거하지 않는다. 실제 시간/성분을 분리할 증거가 있으면 별도 그룹, 없으면 해당 대응의 모호성을 유지한다.
5. 경쟁 모델이 같은 미확정 면을 서로 다르게 설명하면 그 면은 승인하지 않는다. 우세 표본 수만으로 넓은 hull 전체를 승인하지 않는다.
6. 선택된 inlier로 hull을 다시 만들고 실제 양측 shape clip·노출면·연결 성분을 통과한 부분만 최종 배분 증거로 사용한다.

bounded 64회 탐색은 모든 이상점 구성에서 정상 모델을 찾는 완전 탐색이 아니다. 더 많은 이상점을 반드시 복구한다는 보장은 하지 않는다. 3개 이하 anchor로 넓은 면을 허용하거나 기존 오차를 확대하는 방식은 채택하지 않는다.

### 7.4 실제 corner와 복원 실패 구별

구별 기준은 Native 점 개수가 아니라 검증된 양측 contact domain이다.

- 실제 corner/edge: 양측 면 교집합의 면적이 없거나 극히 제한적이며 이웃 face가 접촉 조건을 만족하지 않는다. 넓은 Seed를 만들지 않는다. 기존 직접 R2 target 권한은 유지한다.
- 넓은 면: 여러 셀의 실제 노출 face가 같은 승인된 접촉 domain에 포함된다. Sparse native corner만 있어도 검증된 범위만 확장한다.
- 모름: 현재 표본·pose·shape로 둘을 구별 못한다. `SURFACE_UNRESOLVED`이며 corner로 확정하지 않는다.

5×5 solid face fixture는 실제 시간/형상 proof가 모두 주어진 조건에서 각 측 25개 대상이 기대값이다. 중심이 빈 5×5 ring은 각 측 16개이며 내부 9개를 채우면 실패다. 실제 한 셀 corner fixture는 해당 직접 대상만 유지한다. 이는 통제된 fixture의 기대값이지 임의 게임 장면의 Seed 수 예언이 아니다.

### 7.5 원장 정규화와 면적 가중치의 구분

현행 유지: `F_side=F_event/2`, `share=F_side/(verified unique seeds + reserved slots)`. 중복 기록은 seed를 중복 생성하지 않는다. 상대 재질 미확정/상충 몫은 그대로 보류한다. 복원된 실제 대상과 원래 unresolved 후보가 동일함이 증명된 경우에만 예약을 해소한다. 봉인 이후 추가 지급하지 않는다.

개정 후보: 확정된 셀별 접촉 면적 a_i를 사용한 `w_i=a_i/Σa` 또는 확정된 양측 face-pair별 배분. 물리적인 점 impulse는 아니지만 full block과 얇은 부분 블록의 면적 차이를 표현한다. **미확정 면적을 0으로 넣고 남은 seed에 재정규화하면 안 된다.** domain 전체 면적이 완전하게 확인됐거나 미확정 영역의 몫을 따로 예약할 수 있는 경우에만 적용한다. 면적이 0인 실제 corner를 처리할 별도 정책과 기존 균등 정책 fallback도 명시해야 한다.

면적 가중은 IDS §22.2.4/§30.1의 seed 수 기반 배분을 바꾸므로 미승인이다. 먼저 복원 정확성을 고친 뒤 비교해야 하며, 피해량 증가로 복원 실패를 가려서는 안 된다.

성능은 shape 읽기 캐시를 공유하고 평면별 spatial bucket으로 후보 face 쌍을 줄인다. 결과를 바꾸는 face 생략은 금지한다. 기존 work 한도에서 검증된 부분과 미확정 부분을 분리하며, 모호한 한 영역 때문에 무관한 이미 검증된 영역을 폐기하지 않는다.

## 8. 지속 접촉을 통한 F 전달

### 8.1 근본 원인과 현행 증거

`eligibleSecondary`는 이전·현재 ACTIVE, DUPLICATE_EPISODE, 미사용 권한 없음 등을 요구한다. `sourceComplete`도 필요하다. 따라서 현재 실제 접촉이 있어도 cap으로 FSM이 UNKNOWN이면 그래프에 들어가지 못한다. `VerifiedContactGraph` 자체는 실제 양측 형상·정상 방향·owner·재질·PRE/final pose를 검증하는 별도 구조를 이미 가진다.

교차 F는 Q-stress와 다르다. 이 문서의 전달 대상 World/Plot은 같은 Minecraft dimension의 서로 다른 owner다. dimension을 넘는 전달은 제안하지 않는다.

### 8.2 전달 증거의 독립 판정

새 `TransportEvidence` 후보의 승인 조건:

1. 이미 발행된 원본 Credit이 존재하며 전달 예산은 그 F에서 차감한다.
2. 현재 처리 stamp의 실제 Native record와 양측 현재 shape·owner incarnation·재질이 검증된다. 과거 캐시만으로 접촉을 생성하지 않는다.
3. legacy에서는 기존 `VerifiedContactGraph`의 모든 필요한 PRE 및 final pose 검증을 유지한다. 기록 수신 시각만 같다고 실제 동시 접촉으로 가정하지 않는다.
4. 접촉이 원본 충격 이전부터 지속된 압축 경로임을 증명하거나, 같은 사건의 인과관계를 더 강한 Native 증거로 확인한다. 서로 다른 substep에서 번갈아 존재한 A-B/B-C를 동시 경로로 연결하지 않는다.
5. 해당 stamp의 모든 직접 승인 후보를 먼저 결정하고 신규 직접 원인이 될 Pair를 제외한다. 단순히 아직 순회하지 않아 Credit이 없는 Pair를 secondary로 쓰지 않는다.
6. `ACTIVE/DUPLICATE`라는 FSM 이름 대신 위 증거로 전달 가능 여부를 판정한다. consumed 이력은 유지하되 “새 Credit 없음”과 “현재 F 전달 없음”을 동일시하지 않는다.

cap이 있는 경우 실제 받은 record의 positive validity와 Pair complete는 다르다. cap만으로 현재 형상 검증 결과를 지우지 않을 수 있지만, 누락 때문에 위 시점·원인 분리를 증명할 수 없다면 여전히 전달 보류다. 이 범위 변경은 IDS §22.2.5의 의도를 구현하되 §22.2.2와의 UNKNOWN 적용 범위를 명문화해야 한다.

### 8.3 방향·회계

송신 owner-local F 방향 d_A를 월드로 옮기고 실제 경계 법선과의 압축 projection을 확인한다. 수신 방향은 월드 방향을 B-local로 변환한다. 유효 projection이 양수인 간선만 기존 방향 가중치에 들어간다. 서로 다른 접촉의 normal을 평균하여 새 압축 방향을 만들지 않는다.

기존 식을 유지한다. 중간 노드는 F의 절반을 인수하고 나머지에 자신의 E 전달률을 적용한다. 검증된 종단만 전량 인수한다. 교차 경계의 접촉 감쇠는 기존 `contactElasticityTransmissionPercent`에 따른다. 한 단계 회계:

`F_in = F_local + F_internal_absorbed + F_contact_absorbed + ΣF_children + F_unresolved + F_cutoff`

교차 depth 4, edges 128, owners 8, 원래 양측으로의 재진입 금지, node-once·동일 깊이 합류·공유 Credit을 유지한다. cap/unknown 간선은 실제 종단 증거가 아니다. 손실된 간선을 제외하고 다른 간선에 임의 증액하지 않는다.

성공 판정은 `crossEdges>0`가 아니라 송신 debit, 수신 F, 수신 Q, 수신 target·material, 동일 Credit의 ApplyId, 최종 Receipt/readback까지 이어져야 한다. 접촉 그래프는 owner 단위 각 한 점이 아니라 실제 block-face endpoint 단위여야 한다.

### 8.4 현재 모델이 표현하지 못하는 것

고정 70:30·역방향 금지 모델은 응력파의 반사·인장·비틀림을 완전하게 표현하지 않는다. 모든 접촉 물체가 항상 손상돼야 한다는 요구는 아니다. 해당 방향에서 실제 압축 전달 경로가 있는 경우를 검증해야 한다. 이방성 재료, 실제 impedance, 반사 계수 도입은 별도 물리 모델 개정이며 이번 문제의 필수 수정으로 끼워 넣지 않는다.

## 9. F-first와 Q-stress의 결합

### 9.1 확인된 원인

`StressRuntime.reserve`는 최초 접촉 Seed만이 아니라 F-first 이후 원본 damage intent 전체를 seed로 만든다. 각 seed의 Q는 그 intent의 `DamageModel.plan(...).stressQ()`다. `StressPropagation.Session` 생성 시 모든 seed cell이 `visited`에 등록된다. `distribute`는 전체 이웃 가중치로 나눈 뒤 visited 몫을 정산한다.

따라서 넓게 F 피해를 배치할수록 주변 블록들이 이미 Stress Root가 되고, 그 사이의 Q가 ROOT_REENTRY로 정산된다. 이 연결은 코드와 15개 작업의 실제 Q 집계로 확인된다. 다만 15개 작업은 전체 게임 상태의 모집단이 아니며 모든 unused가 부당하다는 뜻도 아니다.

| 마지막 작업별 상세 정산 | Q |
|---|---:|
| ROOT_REENTRY | 6,646.903486 |
| SAME_LEVEL_BACKEDGE | 85.400516 |
| LATE_ARRIVAL | 51.846061 |
| EARLIER_DEPTH_REENTRY | 17.517394 |
| BELOW_MIN_Q | 0.301749 |
| 합계 unused | 6,801.969207 |

### 9.2 선택 S0: 현행 의미 유지 — 즉시 구현 가능한 범위

Root node-once, 기존 분모·분배·60:15:25·깊이 4·파생 node 128·원래 TTL을 유지한다. 높은 ROOT_REENTRY는 정상 정산으로 기록한다. 이 정책 아래에서 개선할 수 있는 것은 다음뿐이다.

1. physics phase/HeatMap 대기를 실제 shape 교체와 구분한다. 임시 접근 불가를 STALE로 확정하지 않는다.
2. 동일 입력·정책·frozen snapshot에서는 기존 plan/ledger를 재사용한다.
3. 변경 셀과 그 의존 노드만 검증하되, 합류·분모·EMPTY/unknown 읽기까지 의존성에 포함한다.
4. 실제 변경된 원래 SOLID는 기존 가중치를 가진 DENIED sink로 바꾼다. 새 블록을 과거 경로에 추가하지 않는다.
5. 이미 봉인된 prefix·정산·ApplyId는 유지한다. replay가 이를 바꾸면 잔여분만 기존 규칙으로 보류한다.

이 경로는 불필요한 계산·일부 거절을 줄일 수 있지만 Root 정책에 의한 75.20% 예약 정산을 제거하는 해결책은 아니다. “Stress 전달 효율 해결”이라고 표시하지 않는다.

### 9.3 선택 S1: Credit별 통합 응답 DAG — 권고하는 IDS 개정 검토 후보

F-first와 Stress가 같은 블록을 서로 금지 대상으로 취급하는 대신, **같은 Credit에서 블록의 모든 허용 Q 유입을 모은 뒤 한 번 반응**시키는 모델이다. 직접 피해가 이미 커밋된 후 같은 블록에 보너스를 다시 지급하는 방식이 아니다.

호출 순서 변경:

1. 기존 F-first의 F 분배·부모 감쇠·G(F)·전역 Q cap을 먼저 완료한다.
2. 각 block i의 원본 sealed Q를 `b_i`로 보관한다. 이는 자기 E 적용 전의 실제 `origin.sealedQ`다. 기존 계산에서 이미 파생한 stressQ를 다시 독립 입력으로 더하지 않는다.
3. 같은 owner의 6면 실제 형상 그래프를 bounded snapshot으로 확보한다. F 교차는 앞 단계에서만 수행한다. Q-stress의 cross-owner 금지는 유지한다.
4. 결정론적 비순환 전달 순서를 정의한다. 초기 후보는 검증된 F 도달 depth를 root rank로 사용하고, 비root는 frozen 6면 경로에서 seed rank를 경계 조건으로 하는 최소 거리 rank를 계산한다. rank가 엄격히 증가하는 방향만 전달하고, 같은/낮은 rank는 sink로 정산한다. 해당 이웃의 원래 가중치를 분모에서 제거하지 않는다.
5. 모든 incoming Q를 rank 장벽에서 합류시킨 후 자기 E, direct/deform/stress 분배를 한 번 계산한다. 원래 b_i를 가진 블록도 다른 경로의 Q를 합류시킬 수 있다.
6. 각 Q는 자신의 최초 b_i에서부터 실제 이동한 edge 수를 가진다. `q_i[0..4]`처럼 잔여 깊이별 총량을 분리해, 다른 root로 들어갈 때 깊이를 0으로 리셋하지 않는다. max depth 몫은 기존 정산 계정으로 보낸다.
7. 하나의 `(CreditId, owner, incarnation, cell)`에 한 개의 최종 response plan과 ApplyId를 생성한다. 같은 노드에 기존 direct plan과 새 stress plan을 둘 다 발행하지 않는다.
8. bounded topology와 모든 선행 유입이 확정된 노드만 봉인한다. 기존 stream prefix를 수정하는 것이 아니라 해당 새 policy의 봉인 시점을 다시 정의한다.

여러 root가 같은 셀을 가리키는 경우 원본 F 원장의 중복 제거·전역 cap 이후의 몫만 `b_i`에 한 번 집계한다. 전달 방향이 충돌하면 현행 승인된 Q의 방향 UNKNOWN 의미를 명시적으로 사용한다. rank와 이웃 가중치는 계산 도중 바꾸지 않는다. 같은 rank/역방향을 sink로 전환하는 부분은 S1의 새 모델이며, 기존 Stress와 같다고 주장하지 않는다. 비root rank 계산은 고정 root rank를 경계 값으로 하는 bounded multi-source 최단거리 탐색으로 구현하고, 비용 상한 밖 미확정 경로는 닫힌 실제 경로로 간주하지 않는다.

보존식:

`q_i = b_i + Σ_j s_ji`

`a_i = t(E_i) q_i`, `absorbed_i = q_i-a_i`

`direct_i=0.60a_i`, `deform_i=0.15a_i`, `stressOut_i=0.25a_i`

`Σ outgoing + sink_i = stressOut_i`

내부 전달항을 소거하면:

`Σ b_i = Σ(absorbed_i + direct_i + deform_i + sink_i + pending_i)`

각 `b_i`가 한 번만 주입되고 DAG/깊이 제한으로 전달이 끝나므로 Q는 새로 생성되지 않는다. 자기 E는 그 노드에 들어온 Q에 한 번 적용한다. 합류 후 한 번의 고정소수점 변환을 하므로 기존 여러 plan별 floor와 값이 달라질 수 있다. **회계 보존이 기존 피해량 동일성을 뜻하지 않는다.**

수치 fixture: E=0, 두 root A/B 각각 b=100, A의 유효 stress 이웃은 B 하나, B의 유효 stress 이웃은 새 C 하나, 방향·rank 유효, D=4. A는 direct 60/deform 15/stress 25. B는 125를 받아 75/18.75/31.25. C는 31.25를 받아 18.75/4.6875/7.8125를 배분하고 마지막 stress는 이웃 없음 정산. 총 200=direct 153.75+deform 38.4375+unused 7.8125. 각 cell response는 1회다.

### 9.4 S1의 위험과 개정 사항

- 기존 Root 정산 정책, 직접 계획의 발행 시점, late arrival 의미, 일부 rounding, 저장 policy revision을 바꾼다. IDS §24.5/§30/§37.3 개정 필요.
- 위 rank는 게임 전달 모델이다. 방향 불명확·동일 rank의 측방 전달이 부족할 수 있다. 공간 대칭 fixture에서 방향 편향을 계측해야 한다. coordinate 순서로 동률 edge를 일방향화하는 shortcut은 사용하지 않는다.
- 큰 root 집합의 snapshot을 모으는 비용이 있다. root 상한과 derived node 상한을 합쳐 새로운 128 전체 제한으로 만들면 안 된다. root는 기존 상한, 파생 node 128, edge distance 4를 유지한다.
- O(D·(V+E)) work, D=4의 깊이별 누적량, O(DV+E) 메모리가 필요하다. full graph 수집과 durability가 기존 direct latency를 증가시킬 수 있다.
- 직접 파괴가 이미 시작된 사건을 새 정책으로 replay하지 않는다. 기존 작업은 저장된 기존 policy로 마무리한다. 새 사건만 새 정책을 사용한다.
- 60:15:25를 유지해도 수신 Q가 달라지므로 결과 피해는 바뀐다. 자연스러움·단조성·총 Q 보존·동일 Credit node-once를 함께 검증해야 한다.

S1을 지금 확정하지 않는다. S0 결과와 같은 frozen fixture에서 비교하고, 사용자가 원하는 “이미 직접 피해를 받은 구조 내부에도 후속 응력이 전달됨”의 의미를 만족하는지 판단해야 한다.

### 9.5 대안 S2: Root를 전달 전용으로 사용

기존 direct commit을 유지하면서 root에 도착한 Q는 손상 없이 감쇠·전달만 하는 방식이다. 이것도 root 재진입 정산 변경이며 IDS 개정이다. 유입 Q를 다른 root의 저장된 stressQ에 무조건 합치거나 깊이를 재설정하면 중복·순환이 발생한다. 별도 provenance, 동일 rank DAG, 원래 깊이 budget이 필요하다.

S2는 S1보다 커밋 변경이 작지만 직접 손상된 두꺼운 영역이 응력을 전달만 하고 추가 반응하지 않는 비직관성이 남는다. root 통과 시 E 감쇠와 자체 q의 이미 적용된 E를 분리해야 한다. 단순 `visited.remove(root)` 패치는 S1/S2 어느 쪽도 올바르게 구현하지 못한다.

### 9.6 STALE·TTL 및 증분 재검증

기존 journal enum ordinal은 재배열하지 않는다. 세부 사유는 우선 diagnostic enum과 metadata로 구분한다.

| 상태 | 처리 |
|---|---|
| 일시적인 unsafe physics/미로드/HeatMap 대기 | 원래 TTL·동일 ApplyId 내 WAIT. 새 Q 생성 금지 |
| BlockState 동일, incarnation/재질 revision 변경 | 과거 대상과 동일하다고 판단하지 않음. 해당 의존 영역 무효화 |
| 자기 direct로 원래 셀 파괴 | 기존 snapshot의 해당 route를 DENIED sink로 처리; 대체 블록에 지급 금지 |
| 이미 봉인된 prefix의 의미 변경 | 기존 prefix 유지, 재계산 잔여분 보류 |
| deadline 도달 | 남은 pending만 정산. 이전에 적용한 Q 재정산·재지급 금지 |

증분 캐시는 노드뿐 아니라 `read cell -> 해당 edge/분모/합류 barrier/plan` 역의존성을 기록한다. 영향 closure가 상한을 넘으면 기존 bounded replay로 fallback한다. FULL graph dependency 추적을 구현하기 전에는 “변경 셀 근처만 재계산”을 정확한 증분 계산이라고 주장하지 않는다.

## 10. 물성·손상·변형·파괴·Copycat·Lineage·복구

### 10.1 공통 target 계약과 호출 순서

모든 downstream 단계가 동일 `TargetRef`의 dimension, owner UUID/generation, owner-local cell, incarnation, BlockState fingerprint, material revision을 사용하도록 연결한다. 각 부품에서 World 좌표로 다시 추정하지 않는다.

순서: F/Q 봉인, 재질 snapshot, DamageModel 계획, 변형 예약, Stress 예약, 서버 live 재검증, 피해/이동/파괴 트랜잭션, readback, Receipt, lineage·복구 후속 처리. 최종 실행 순서는 현재 서비스의 durability 계약과 일치해야 하며 새 S1을 선택하면 직접 계획 봉인 위치를 별도 개정한다.

변경 대상은 `MaterialPlanner`, `TargetMaterials`, `WorldCommitCore/Service`, `PlotCommitService`, `MoveRuntime`, `MoveTransactionExecutor`, `NativeLineageTransfer`, 각 Journal의 **증거 연결과 상태 구분**이다. 모든 안전 veto를 제거하는 공통 approve 함수는 만들지 않는다.

### 10.2 물성과 누적 손상

현행 기본 식을 유지한다.

`h(H)=0.08+0.92(1-H_norm)^1.5`

`t(E)=0.15+0.85(1-E/100)^1.5`

`Q_active=t(E)Q`, `Q_direct=0.60Q_active`

`damage=Q_direct·2.6·h(H)·min(t(E),1-0.9E/100)/t(E)`

fixed 증가량은 현행 floor와 scale 256, saturating 상한을 따른다. 정수 damage와 remainder를 함께 보존한다. 이전 피해를 분모에 넣어 소실시키거나 매 충돌마다 remainder를 초기화하지 않는다. material 변경은 새 revision으로 새 계획을 검증하되 이미 커밋된 damage를 임의 삭제하지 않는다. 실제 다른 블록으로 교체된 경우는 incarnation을 구분한다.

F 입력이 같은 상황의 피해 미발생은 다음 순서로 설명해야 한다: 미승인, unresolved F, E 감쇠, G(F) floor/cap, H 영향, fixed rounding, T 미달, commit 대기/거절. 단순히 “재질이 단단하다”로 묶지 않는다.

**명세의 추가 제약:** 고유 Seed마다 G(F)의 floor를 적용하므로 넓은 면에서 총 Q도 달라질 수 있다. E=0·검증된 종단·reserved=0인 한 측 F=100의 예에서 한 seed면 G=9.8, 25개 seed에 각 F=4이면 합계 G=5.0이다. 넓은 접촉의 낮은 국소 압력과 일치하는 면도 있지만 총 피해의 면적 불변성을 보장하는 모델은 아니다. 먼저 분포 정확성을 검증하고, 전역 Q를 먼저 계산한 후 면적 분배하는 대안은 F-first 의미를 바꾸는 별도 개정으로 취급한다.

### 10.3 변형: 성공 경로와 정당한 차단 구분

`MovePlan.plan`은 잔여 파괴량 R과 `K(D)=1-0.75D/100`를 사용한다. normal fixed 증가량이 R 이상이면 BREAK_FIRST, `ceil(RK)` 미만이면 BELOW_YIELD, 그 사이에서 방향이 유효해야 이동 후보가 된다. 원래 `MaterialProperties.yieldThreshold`와 move yield 판정을 혼동하지 않는다.

기본 알고리즘:

1. 현재 source/destination와 단계별 이동 경로를 같은 owner-local에서 확인한다.
2. 방향은 승인 사건에서 target까지 전달된 검증된 값만 사용한다. sourceF 크기로 방향을 추정하지 않는다.
3. destination 점유와 실제 지지·연결·BE/glue/kinetic 상태를 검사한다.
4. `PlotMoveTopology`의 18-neighbor 관계는 Sable topology 근거에 따른 것이며 Stress의 6면 그래프와 다르다.
5. 로컬 5×5×5 내 우회경로를 못 찾은 것과 실제 고립을 구분한다. UNKNOWN이면 DEFERRED/UNKNOWN이며 BLOCKED 추가 피해를 지급하지 않는다.
6. 검증된 장애만 BLOCKED reserve 소비를 허용한다. 시간·예산 부족을 장애물로 간주하지 않는다.
7. PREPARED WAL 후 기존 setter 순서·place event·source 제거·readback을 유지한다. Plot 이동은 후속 clean HeatMap 증거를 기다린다.
8. 성공하면 기존 sparse damage/remainder·BE payload·material revision을 이전한다. 실패가 불확정이면 덮어쓰는 rollback 대신 quarantine한다.

자연스러운 소성 변형이 구조를 끊는 경우가 있으나, 현행 단일 블록 이동에서 그 결과를 지원하려면 Sable split/lineage와 원자적인 연계가 필요하다. **고립 veto 해제는 단순 최적화가 아니다.** Native 이동·분리 경로의 정확한 호출 계약을 확보하기 전에는 개정 후보로 남긴다. 물리적으로 분리되는 변형까지 지원한다는 주장은 하지 않는다.

### 10.4 실제 파괴와 기계·glue

H/T를 넘은 plan도 owner fence, incarnation, claims, physics phase, before image를 검사해야 한다. 같은 owner의 공통 HeatMap 대기는 공유할 수 있지만 최종 cell CAS와 material 재검증은 생략하지 않는다.

Create의 `KineticBlockEntity` 제거는 네트워크 처리를 수반한다. `SuperGlueEntity`, Aeronautics bundled의 `HoneyGlueEntity`도 단순 블록 NBT가 아니다. 기존 정상 API의 제거·갱신 경로를 사용하고, 수동 drop이나 임의 SU 재연결을 추가하지 않는다. 프로펠러 entity 충돌 mixin을 Plot Native 충돌의 대체 source로 사용하지 않는다.

기능성 BE를 모두 비활성화하는 방식과 모든 BE를 안전하다고 간주하는 방식 모두 부적절하다. 실제 클래스별 지원 계약을 등록하고 미지원 이유를 표시한다. 기존 지원 클래스는 회귀에서 유지한다.

### 10.5 Copycats+

현재 resolver API를 유지한다. single은 `getMaterial`, multi는 storageProperties/partExists/getMaterialMap을 사용하여 현재 활성 부분만 읽는다. 실제 형상 점유와 겹침을 처리한 가중치만 사용한다. material map에 이름이 있다고 비활성 슬롯을 사용하지 않는다.

현행 혼합: `H/D/E=round(Σw_i value_i / k)`, `T=clamp(round(Σw_i T_i),1,1024)`, `k=Σw_i`. H/D/E 평균과 T의 체적 반영을 혼동하지 않는다. 현행 sampling/shape policy를 바꾸려면 별도 revision과 비교 fixture가 필요하다.

계산 cache는 순수 입력 signature에만 적용한다. BE·level 객체를 장기 보유하지 않는다. 이동 중 snapshot NBT 사용은 기존 size cap과 안전 클래스 범위에서만 한다. 최종 커밋 전에 활성 슬롯·재질 revision을 다시 읽는다. 기존 재질 소모·drop callback을 원본과 중복 실행하지 않는다.

World와 Plot에서 동일 Copycat 형상·재질이면 같은 물성 signature와 계획 수치가 나와야 한다. 실제 이동 가능 여부는 owner topology 차이로 달라질 수 있으므로 모든 결과가 같아야 한다는 테스트는 잘못이다.

### 10.6 Lineage

`SubLevelAssemblyHelper.moveBlocks`의 실제 source/destination 및 회전 state·payload 관측을 사용한다. body UUID 변화나 AABB 근접만으로 블록 대응을 만들지 않는다.

1. Native mapping을 journal에 기록하고 source/destination 중복·many-to-one·missing을 검사한다.
2. 완료 후 실제 양측 상태와 owner generation을 검증한다.
3. damage/remainder/material identity는 확인된 1:1 블록 대응으로 한 번만 이전한다.
4. 기존 Receipt는 ApplyId lineage와 함께 유지한다. “새 Plot이므로 새 피해”로 재발행하지 않는다.
5. Credit/region consumed는 새 owner가 무조건 unconsumed가 되지 않도록 과거 원인을 보존한다. 동시에 과거 ARMED 권한을 새 owner에 자동 승계하지 않는다.
6. 모호한 대응은 해당 셀·관련 작업만 격리한다. 다른 확정 대응까지 모두 무효화하지 않는다.

glue/BE payload와 상태 이전이 성공했더라도 physics topology 완료 시점은 별도로 검증한다. 재조립 후 위치만 같은 새 블록은 과거 incarnation이 아니다.

### 10.7 저장·복구

Minecraft 월드 저장과 PDD 파일을 단일 원자 트랜잭션으로 만들었다고 가정하지 않는다. 기존 WAL/Receipt를 사용하여 before/after/uncertain 상태를 분류한다.

| 재시작 관측 | 처리 |
|---|---|
| 정확한 before image·incarnation 유지, 미적용 증거 있음 | 원래 ApplyId/원래 TTL로 재개 가능성 검사 |
| 정확한 after image와 기존 Receipt/변경 증거 일치 | 기존 결과 유지, 재지급 0 |
| 같은 BlockState지만 실제 교체 여부 미확정 | fingerprint만으로 동일 블록 판정 금지, quarantine |
| lineage mapping 확인 | 해당 매핑에 따라 기존 상태 이전·재검증 |
| 미로드/physics 접근 불가 | WAIT. 미로드를 air로 해석하지 않음 |
| clock rollback | 원래 journal 시간 계약으로 처리, 새 TTL/새 Credit 금지 |

Receipt 압축은 이미 존재하는 인덱스·archive를 최적화한다. dedupe 키와 복구 증거를 시간만으로 삭제하지 않는다. 프로세스 crash, 월드 rollback, IO 오류는 다른 fixture로 나눈다.

## 11. 최적화가 기능을 바꾸지 않게 하는 조건

| 대상 | 구현 가능한 절감 | 보존해야 할 의미 | 예상 비용 |
|---|---|---|---|
| Native capture | 원본 primitive 값·epoch만 수동 복사, 서버에서 분류 | callback 횟수·반환·예외, 원본 배열 | O(R), bounded queue |
| 형상 읽기 | `(owner,generation,cell,incarnation,shapeRevision,capture)` 단위 공유 | unknown/empty 구별, 모든 consumer의 같은 시점 | O(S) cache |
| pose 변환 | owner pose당 inverse/rotation 1회 계산 | COM/scale/epoch 일치 | O(owners)+O(vertices) |
| patch fit | full fit 성공 시 종료, 후보 중복 제거, 모델 종류 간 예산 공정성 | 64 cap·strict majority·실제 양측 검증 | O(64A+geometry) |
| 지역 분리 | 실제 contact domain 한정, Pair 공정 queue | 두 연속 긍정 증명, 최신 최종 검증 | bounded S/K |
| 교차 그래프 | 실제 native endpoint 인덱스·동일 stamp proof memo | 만료된 edge 재사용 금지 | O(R+검증 edge) |
| Stress | frozen snapshot, reverse dependency, dirty set coalescing | 합류·분모·봉인 prefix·정산 보존 | O(영향 closure), 최악 기존 replay |
| HeatMap | owner/generation별 같은 대기 결과 공유 | 최종 블록 CAS 및 live probe | O(owner waits)+개별 commit |
| Receipt | 기존 인덱스·archive의 bounded cache | 영구 dedupe 의미와 복구 증거 | 기존 파일 IO 범위 |
| 진단 | event/Pair/job 집계, 상세 TRACE 표본 | 로그 설정이 물리 분기 입력이 되지 않음 | O(1) counters/event |

cache full은 가능한 한 원래 검사를 실행하는 cache miss로 처리한다. 계산 예산이 실제 소진된 경우는 별도 BUDGET 상태다. 캐시 저장 공간 부족과 물리 검증 실패를 같은 결과로 만들지 않는다. world/BE 참조를 장기 queue에 저장하지 않고 primitive key와 immutable snapshot만 보관한다.

모든 gate를 세 종류로 분류한다.

1. **물리 부정:** 충분한 증거로 실제 비접근·비접촉·장애 확인. 해당 원인/몫을 정산한다.
2. **증거 부족:** 시점·소유권·형상 미확정. 신규 피해를 만들지 않고 관련 범위만 보류한다.
3. **처리 대기:** 현재 증거를 유효하게 유지할 수 있는 예산·physics phase 대기. 같은 권한·ApplyId·원래 deadline 안에서만 재개한다.

한 번뿐인 충돌의 증거를 보존하지 않은 채 “다음 틱 재시도”라고 쓰면 실제로는 손실이다. 저장한 snapshot이 과거 관측 사실을 보존하는 것과, 과거 미승인 충격에 나중 새 권한을 발행하는 것은 다르다. 신규 Credit의 지연 봉인을 허용하려면 IDS의 최신 증거/소급 발행 금지와 정확히 합의해야 한다. 현행 명세에서는 권한 미발행 사건을 TTL queue에 넣어 나중 자동 승인하지 않는다.

## 12. IDS 유지·명확화·개정 후보

| 구분 | 항목 | 판단 근거 |
|---|---|---|
| 유지 | 원본 callback, owner/좌표/epoch, 원장 once, 실제 live mutation 검사 | 물리 결과의 정당성과 중복 방지의 기반 |
| 유지 | Native scalar 합산 금지, cap에서 없는 record 추정 금지 | 원본 자료에 없는 물리 사실 생성 방지 |
| 유지 | 50:50, 70:30, 중간 절반/종단 전량, G(F), H/T/D/E 기본값 | 현 실패의 직접 원인으로 확인되지 않았고 사용자 미승인 변경 금지 |
| 유지 | 기존 정책의 Stress root/node-once, depth/node/TTL | S0 호환 경로의 수치·저장 의미 |
| 유지 | Q-stress owner-local 6면, F만 검증된 cross-owner | 두 그래프 역할의 구분 |
| 구현 수정 | `incompleteDimensions`에 의한 독립 geometry 검사 skip, secondary FSM 결합 | 더 강한 기존 증거를 사용하기 전에 차단하는 구조 |
| 구현 수정 | helper geometry의 정확 경로 연결, patch 후보 예산, 시점·target provenance | 기존 G-F-SURFACE 요구의 실효성 |
| 명세 명확화 | cap UNKNOWN의 적용 범위와 독립 separation/transport certificate | §22.2.2 blanket UNKNOWN과 §22.2.5 전달 허용의 경계 |
| 명세 명확화 | 지역은 양측 실제 접촉 domain, native record identity는 원인 ID 아님 | 바닥/벽·슬라이딩·split/merge 구별 |
| 명세/의존성 개정 후보 | Native 수동 관측 exporter, Pair completeness, substep 계약 | 현행 Java feed만으로 cap 누락 해결 불가 |
| 개정 후보 | 전체 불완전 poll의 일부 증거로 신규 Credit 허용 | 현행 cap 승인 금지와 충돌. 단순 partial record로는 채택 불가 |
| 개정 후보 | S1 통합 response DAG / S2 Root 전달 | 직접 피해 영역 확장과 Stress의 실효성 충돌을 해소하나 결과 피해 변경 |
| 개정 후보 | 정확 면적 기반 F 배분·확정 opposing face별 E | seed 균등 및 상대 E consensus 정책 변경 |
| 개정 후보 | Q floor를 배분 후가 아닌 배분 전 적용 | 넓은 면의 총 Q 변화 감소 가능하나 F-first 계산 의미 변경 |
| 개정 후보 | 접촉 유지 중 별도 외력 원인, 회전 source capability | 실제 인과 token·시점 없이는 활성화 불가 |
| 개정 후보 | 분리되는 Plot 변형 지원 | 현 topology veto·Native split·복구 계약을 함께 바꿔야 함 |

**이번에 승인하지 않는 변경:** forceEnter/closing/gap 오차 완화, damageGain 증대, H/T 감소, 25% Stress의 강제 직접 피해 전환, root/visited 삭제, 미확정 E 평균, 모든 cap 제거, 임의 Receipt 삭제. 이는 원인 해결과 동일하지 않다.

수치 보존 경로와 물리 정책 개정 경로를 같은 빌드에서 동시에 바꾸면 결과 원인을 구별하기 어렵다. 다음 구현 시 현행 의미의 구조 개선을 먼저 회귀하고, 정책 개정 후보는 별도 revision·동일 frozen 입력 비교로 평가한다.

## 13. 회귀 테스트 명세

아래는 **JUnit 설계 입력·기대값**이다. 테스트 코드를 작성하거나 실행하지 않았다. 개수는 실제 통과 수가 아니다. 기존 테스트를 삭제·비활성화하지 않으며, 정책 개정 fixture는 기존 policy와 새 policy를 분리한다. `trusted` fixture는 테스트에서 명시한 증거를 뜻하며 현행 JAR가 그 증거를 제공한다는 의미가 아니다.

### 13.1 Native·범위 격리

| ID | 입력 | 기대값 |
|---|---|---|
| N01 | 유효 legacy 99 records, capture/queue 정상 | poll cap=false. 정상 감사로 진행. 모든 engine 접촉 완전성까지 주장하지 않음 |
| N02 | legacy 정확히 100 records | cap=true/coverage UNKNOWN, 실제 loss count UNKNOWN, 현행 신규 Credit=0 |
| N03 | 실제 101개 중 앞 100개만 반환하는 exporter fixture | 101번째 target 생성 0, omitted를 알고 있는 fixture 외 Java 추정 0 |
| N04 | floor 100개, 뒤 wall 1개 | 기존 callback 입력 동일; legacy에서는 벽 F 추정 0, 누락 한계 명시 |
| N05 | 같은 차원 A poll cap, 별개 B Pair 양측 AABB gap=1·generation 정상 | B의 실제 geometry 검사 수행, 첫 긍정 sample 저장. cap 자체로 B Credit 생성 안 함 |
| N06 | N05를 다음 연속 sample에서 반복, B geometry 동일 유효 | B separation chain=2. 이후 실제 충돌의 source gate는 별도 적용 |
| N07 | B generation 변경 또는 shape read 미로드 | B certificate 무효, ARMED 승계 0 |
| N08 | 확장 exporter mock: A generated=150/delivered=100, B=7/7, Pair metadata complete | A incomplete, B complete. 현재 legacy 경로에서는 같은 판정 불가능 |
| N09 | N08의 Pair metadata overflow | B 완전성도 증명 범위 밖이면 UNKNOWN, 잘못 COMPLETE 금지 |
| N10 | 동일 poll 두 번 전달, 기록 순서 shuffle | 발행·분배·Receipt 동등, Credit 중복 0 |

### 13.2 지역·접근·회전

| ID | 입력 | 기대값 |
|---|---|---|
| D01 | floor closing=0, wall closing=10, 서로 다른 검증 normal/domain, untruncated batch | floor 신규 Q=0, wall 독립 승인 1회, floor peak 미사용 |
| D02 | 같은 floor에서 owner-local 셀만 연속 이동 | 새 episode 0, consumed 유지 |
| D03 | 벽 계속 밀기, peak만 증가 | 신규 Credit 0 |
| D04 | 동일 region gap=1 두 연속 sample 후 접근=1 및 R2 | 재충돌 1회. 동일 관측 재전달은 0회 추가 |
| D05 | gap 한 번 후 접촉 또는 중간 UNKNOWN | 2회 분리로 간주하지 않음 |
| D06 | 접지 A/B의 독립 측면 충돌, Pair별 정상 관측·pre-gap·접근 제공 | 기존 A-World/B-World 소비가 A-B 승인을 막지 않음 |
| D07 | 같은 법선이나 떨어진 양측 contact polygon 2개 | 별도 지역 후보. 같은 tick 승인 시 하나의 Pair Credit 공유 |
| D08 | 한 소비 지역이 2개로 나뉜 뒤 합쳐짐 | 두 조각 새 Credit 0, merge consumed 원인 보존 |
| D09 | 접촉 domain은 분리됐으나 같은 구조물의 먼 coplanar 면은 계속 접촉 | 실제 domain closure·연속성 증명이 있으면 기존 지역 분리 가능; 단순 plane 전체 접촉으로 자동 거절 안 함 |
| D10 | domain 경계에서 sliding continuation이 실제 연결됨 | 분리 certificate 생성 0 |
| D11 | 양측 Plot 회전 0/90도, 같은 실제 domain을 좌표만 변환 | 유효 증거에서 같은 결과; World 항등 케이스와 계산 동등 |
| D12 | rearm gap=0.25 및 0.25+2ε, 나머지 유효 | 기존 EPS 하한식에 따라 경계를 구분; 0.25를 임의 통과시키지 않음 |
| D13 | pre-gap 1/32 경계의 양측 후보 중 하나만 불충족 | universal 증명이 필요한 경로에서 전체 witness 승인 금지 |
| D14 | 여러 Pair가 공유 예산 초과, 입력 순서 반복 변경 | 총 work cap 유지, cursor로 공정 기회, BUDGET를 CONTACT로 기록하지 않음 |
| D15 | 정확한 회전 fixture: p=(1,0,0), ω=(0,0,1), n=(0,-1,0) | closing=1, 각속도 반전 시 -1, COM점이면 0 |
| D16 | D15에서 angular 단위 또는 source substep 미검증 | 회전 전용 승인 0 |
| D17 | 최초 호환 PRE 접근, 후속 rebound, 정확한 첫 event 연결 제공 | 최초 원인 1회, rebound를 별도 피해나 최초 접근 취소로 사용하지 않음 |
| D18 | 같은 tick에 서로 다른 접촉·반동, event와 PRE 연결 불가 | 좋은 PRE 임의 선택 금지, UNKNOWN |

### 13.3 접촉면·F-first·교차 전달

| ID | 입력 | 기대값 |
|---|---|---|
| F01 | trusted 5×5 맞닿은 full face, 검증된 sparse corner anchors, E=0, reserved=0 | 최종 각 측 25개 unique target, 영역 외 seed 0 |
| F02 | 5×5 외곽 ring, 중앙 3×3 air | 각 측 16개, 구멍 내부 seed 0 |
| F03 | 실제 한 셀 corner 접촉, 주변 face 분리 | 직접 R2 대상 유지, 넓은 면 생성 0 |
| F04 | 승인 6/helper 12, helper만 peak가 큼 | F_event는 승인 기록의 max, helper는 증명된 표면 배분에만 참여 |
| F05 | 같은 geometry이나 서로 다른 미확인 source phase/scalar cohort | 임의 병합 0. exact exporter가 동일 시점을 증명한 별도 fixture에서만 병합 후보 |
| F06 | 64 anchors, 알려진 동일 모델 60개·outlier 4개; 첫 leave-one-out은 전부 실패 | 후보 64회 이내에 triple 종류도 실행. 테스트의 분산 배치에서 검증된 inlier 모델 복원. 모든 임의 60/4 배치 성공을 주장하지 않음 |
| F07 | 양측 4개 distinct inlier+1 outlier / 3개 inlier / 4:4 경쟁 | 첫 fixture 승인 가능, 나머지 근사 확대 거절 |
| F08 | 같은 A anchor에 상충 B, 시간·성분 분리 증거 없음 | 중복 제거로 충돌 은폐 금지, 해당 모호한 확대 0 |
| F09 | 같은 seed로 연결되는 중복 native/patch record | 고유 seed 1회, F 증가 0 |
| F10 | sideF=100, verified seeds=4, reserved=1, 모두 E=0 | 각 seed 20, unresolved 20; 25로 재분배 금지 |
| F11 | F10의 한 상대 후보 E가 서로 다름 | 그 후보 몫 보류, 임의 E 평균 금지 |
| F12 | E=0 중간 node F=100, 정상 자식 1개 종단 | local 50, child 50. child 실제 상태 미확정이면 정상 종단 전량 지급 금지 |
| F13 | E=0 outgoing=50, 전방 자식 1·측방 2, 모두 검증 | 기존 70:30에 따라 35/7.5/7.5, 합계 50 |
| F14 | F13의 분모에 포함돼야 하는 sink/미확정 route | 해당 몫 정산/보류, 다른 route 증액 금지 |
| F15 | A-B 충격, B-C는 모든 필요한 시점에서 검증된 지속 압축 접촉, C 직접 원인 없음 | 같은 Credit에서 C로 F 전달 가능. C 신규 Credit=0, 수신 Receipt까지 추적 |
| F16 | F15이나 B-C FSM만 UNKNOWN, 독립 transport proof 모두 유효 | 명확화된 정책에서 FSM 이름만으로 거절하지 않음 |
| F17 | A-B와 B-C 접촉이 서로 다른 substep에만 존재 | 동시 경로 구성 금지 |
| F18 | A-B-C-A cycle, depth/edge/owner 경계와 초과 | 원래 양측 재진입 0, cap 유지, 이미 소비한 F 재발행 0 |
| F19 | B-C가 같은 stamp의 독립 직접 승인 후보 | secondary와 direct 중복 원인 사용 금지; 후보 순서 변경 결과 동일 |

### 13.4 Stress·물성·변형

| ID | 입력 | 기대값 |
|---|---|---|
| S01 | 현행 S0 root R의 Q=100, 유효 동일 가중치 이웃 5개 중 4개 root | 신규 이웃 20, ROOT_REENTRY 80. 신규 이웃에 100 지급 금지 |
| S02 | diamond에서 같은 depth Q=10과 20이 같은 node에 도착, E=0 | 합류 Q=30, E/plan 1회, direct18/deform4.5/stress7.5 |
| S03 | 이미 봉인된 node로 늦은 Q=10 | 기존 policy 정산, 재커밋 0 |
| S04 | unsafe physics 한시 발생 후 해소, target identity 동일 | 원래 TTL 안에서 재개, STALE 확정 금지 |
| S05 | 같은 위치를 동일 BlockState로 교체하여 incarnation만 변경 | 기존 target 지급 0 |
| S06 | dirty 셀 영향 밖 prefix 존재, 분모 영향 포함 replay | prefix·기정산 동일, 영향 잔여만 처리 |
| S07 | TTL=1200, created=t, 시각 t+1199/t+1200 | 기존 경계에 맞게 WAIT/잔여 정산; deadline 연장 0 |
| S08 | S1 A/B b=100·E=0, A-B-C DAG, C에는 b=0 | §9.3의 200 보존 및 노드당 1 plan. 기존 S0와 결과 차이를 명시 |
| S09 | S1 root를 연속 통과하는 5-edge 경로 | 다른 root에서 depth 초기화 0, 4-edge 이후 몫 정산 |
| S10 | 기존 저장 job을 S1 지원 버전에서 로드 | 기존 policy replay, 새 정책 재계산·과거 Q 재지급 0 |
| M01 | Q=100,H=0,E=0,T=1024, previous=0 | active100, direct60, deform15, stress25, rawDamage156, fixed39936 |
| M02 | M01에서 E=100 | active15, rawDamage15.6; 자기 손상 E=0 대비 10%, E를 Q에 재차 적용하지 않음 |
| M03 | `addFixedDamage(1)`를 동일 incarnation에 256회 | damage 1, remainder 0. 매 입력 올림 없음 |
| M04 | T=100,beforeFixed=0,D=100, normalFixed=6399/6400/25599/25600 | BELOW_YIELD / 방향유효시 후보 / 후보 / BREAK_FIRST |
| M05 | M04 이동 후보, destination EMPTY·지원 BE·연결성 proof 유효 | 정상 이동·readback·원래 damage 이전·Receipt 1회 |
| M06 | M05 destination 실장애 / 미로드 / topology 예산 부족 | BLOCKED / DEFERRED 또는 UNKNOWN / UNKNOWN. 뒤 둘에 blocked damage 지급 금지 |
| M07 | source 제거 후 destination 고립이 완전히 증명됨 | 현행 topology veto, 이를 무조건 오거절로 판정하지 않음 |

### 13.5 통합·복구·로그

| ID | 입력 | 기대값 |
|---|---|---|
| I01 | Copycat 두 활성 part, w=.25/.25; H20/80,T100/300,D40/80,E0/100 | 현행 mix H50,T100,D60,E50. 비활성 part는 제외 |
| I02 | 동일 Copycat snapshot을 World/Plot에 제공 | 동일 material signature/계획 수치. 이동 veto는 owner 조건별로 별도 판정 |
| I03 | 예약 이후 Copycat 재질만 변경 | material revision mismatch로 stale 계획 지급 0, 이미 커밋한 누적 damage 임의 삭제 0 |
| I04 | 지원 Copycat 파괴, 원본 material drop callback | 원본 drop 1회, PDD 추가 수동 재료 drop 0 |
| I05 | Native 1:1 이동: 서로 다른 damage/remainder의 두 블록 | 각 상태 정확한 목적지로 1회 이전, 총 fixed damage 보존 |
| I06 | Native mapping many-to-one/누락/owner 불일치 | 해당 대응 격리, 정상 다른 대응과 분리, 손상 복제 0 |
| I07 | PREPARED 이전/이후, setter 사이, readback 이후 Receipt 전, Receipt 이후 강제 종료 | 각 단계의 before/after/uncertain 규칙, 동일 ApplyId 중복 적용 0 |
| I08 | 월드만 이전 시점으로 rollback, Receipt는 남음 | 실제 상태 reconciliation, 무조건 재지급·완료 주장 금지 |
| I09 | 동일 고정 입력·seed·run identity에서 logs OFF/채널별 ON/TRACE | Credit/F/Q/target/material/ApplyId/Receipt payload 동등. 진단 시간·문자만 다름 |
| I10 | cache cap=0/작은 cap/정상 cap, 충분한 work 예산 | 검증·배분·커밋 결과 동일, cache full 때문에 거절 0 |
| I11 | callback 예외/배열값/실행 순서 sentinel | 원본 callback 1회, 반환·예외 전달 동일, 관측실패는 별도 기록 |
| I12 | 점수 높은 미검증 피해 없이 모든 충돌 거절하는 가짜 구현 | 회계 PASS여도 양성 충돌 fixture 실패. 기능 완료 판정 금지 |

단위 fixture는 순수 기하·회계·FSM·mock gateway를 사용한다. 실제 Sable/NeoForge runtime 의존 검증은 별도의 사용자 Gradle/JUnit 및 인게임 절차로 분리한다. 테스트 기대값은 통과시키기 위해 변경하지 않고 정책 revision과 의미 차이를 먼저 문서화한다.

## 14. 진단 계약과 인게임 두 세션

### 14.1 최소 비용 인과 추적

공통 correlation: runId, dimension, source capture/poll, runtime Pair 및 stable owner/generation, region lineage, source evidence kind, CreditId, target owner-local cell/incarnation/material revision, ApplyId. Native substep이 없으면 `UNKNOWN` 그대로 기록한다.

| 요약 | 핵심 내용 |
|---|---|
| OBSERVATION_SUMMARY | returned/cap/transport loss/Pair coverage, 실제 loss와 unknown 구분 |
| REGION_PROOF_SUMMARY | previous consumed, 현재 domain, gap 하한·시점·접근, veto와 budget/wait 구분 |
| SURFACE_PIPELINE_SUMMARY | raw/authorized/helper/model anchors/각 측 unique direct-exact-final-reserved, 최초 탈락 단계 |
| FORCE_PLAN_SUMMARY | event peak 출처, 양측 몫, recipient/transport edge, 감쇠·unresolved·cutoff |
| RESPONSE_SUMMARY | policy revision, 원본 Q·root provenance·미사용 사유, 계획과 실제 적용 구분 |
| APPLY_SUMMARY | 동일 ApplyId의 queued/waited/applied/broken/moved/quarantined, 최종 readback |

NORMAL은 사건·job 요약, DEBUG는 핵심 거절의 사유별 bounded 표본과 계수, TRACE는 선택 사건의 상세 노드다. 기본 OFF 및 JVM 채널 선택을 유지한다. `seen/selected/suppressed`를 별도로 기록한다. substring 출현 수에는 주기 집계가 중복되므로 이벤트 수 집계는 정확한 `reason=` 상세 또는 최종 누적 counter를 사용한다. 새 로그 이름은 계약 제안이지 구현 사실이 아니다.

메모리·연산 계수: 읽은 셀 수, face-box 검사 수, 모델 trial 종류별 수, Pair별 budget wait age, snapshot bytes estimate, retained job/root/derived 수, cache hit/miss, 재검증 closure. 시간 측정은 진단이며 게임 판정에 사용하지 않는다.

### 14.2 세션 A — 충돌 승인·접촉면·구조적 전달

동일 물성의 작은 통제 구조물로 시작한다. scene/owner ID와 fixture 배치도를 기록한다. 공중 Plot–Plot, 한쪽/양쪽 접지 Plot–Plot, 바닥 주행 후 벽, 벽 계속 밀기, 실제 분리 후 재충돌, 5×5 full face/ring/corner, 회전 끝단, A-B-C 지속 접촉을 차례로 시험한다. 각 시험 전에 실제 분리 상태를 확보한다. 낮은 TPS 자체는 기능 결함으로 분류하지 않는다.

성공 기준: 양성 fixture에서 독립 원인당 1회 Credit, 지속 지지·밀기는 0회, 기대 domain 밖 Seed 0, ring hole 0, 교차 원장과 실제 recipient receipt 연결. cap 상황은 legacy 한계와 확장 exporter 결과를 별도 기록한다. 확장 미구현 상태에서 cap 양성 fixture까지 성공했다고 쓰지 않는다.

### 14.3 세션 B — 재질·반복 손상·변형·복구

H/T/D/E가 다른 통제 블록, single/multi Copycat, World/Plot의 변형 가능한 공간, 연결된 Plot 이동, 의도적 장애물, split/merge/reassembly, 저장 후 재시작을 시험한다. 희생 가능한 테스트 월드에서만 단계별 강제 종료를 수행한다.

성공 기준: material revision 일치, 독립 반복 충격의 누적 fixed damage, 실제 MOVE 성공 최소 한 fixture, 정당한 BLOCKED와 UNKNOWN 구분, 파괴/drop 1회, lineage의 개별 damage 보존, restart 중복 Receipt/피해 0. S1은 승인·구현 후에만 같은 scene의 S0와 비교한다.

두 세션은 주요 기능을 묶는 시험 계획이지, 모든 crash interleaving·모든 외부 모드 조합의 완전 검증을 보장하는 횟수 제한이 아니다. 실패 시 해당 최소 fixture의 추가 재현은 필요하다. 제출 로그에는 설정·정확한 JAR 해시·배치도 또는 장면 영상·각 시험 시작/끝 marker가 포함돼야 오거절을 판정할 수 있다.

## 15. 권고 구현 순서와 완료 판정

1. 이 문서의 정정본을 문제 명세 기준으로 사용한다. 새 알고리즘의 승인 상태와 분리한다.
2. 기존 policy로 authority separation, scope-aware invalidation, 지역 domain/분리 검사, 공정 예산을 구현한다.
3. 기존 복원기의 helper 연결·정확/근사 경로·64 trial 배치를 수정한다. 단계별 seed 회귀를 통과시킨다.
4. 지속 접촉 transport 증거를 독립 평가한다. 직접 충격과 인과 중복을 검증한다.
5. S0 Stress/commit/Copycat/lineage의 불필요한 재검증·대기 오분류를 수정한다.
6. Native 확장 ABI·Android 동일성의 별도 기술 검증을 수행한다. 확보 전에는 cap 해결 완료를 선언하지 않는다.
7. S1/S2, 면적 가중, scalar/시점 계약 등 개정 후보를 같은 입력으로 비교하고 사용자의 승인을 받아 IDS와 policy revision을 개정한다.
8. 이후에만 개발 규약 v3.0에 따른 전체 구현·정적 검증·전체 ZIP·사용자 실제 빌드/Actions·인게임 검증을 진행한다.

완료 기준은 세 축이다: **오승인 방지**, **증거가 충분한 실제 충돌의 승인·올바른 공간 분포**, **원장과 실제 변경 결과의 일치**. 회계만 PASS이거나 모든 것을 UNKNOWN으로 거절하는 구현은 완료가 아니다. 반대로 외부 관측 capability가 없는 상황에서 피해를 추정하여 성공률을 올리는 것도 완료가 아니다.

이번 산출물은 설계 문서다. 기존 GitHub·로컬 프로젝트 소스·IDS 원본을 수정하지 않았고 개발 ZIP을 제작하지 않았다. Gradle/JUnit/Actions·인게임은 미실행이다.

## 16. 공통 수치·경계 조건과 문서 검토

- NaN/Infinity/음수 force·Q·면적·질량·시간은 입력 단계에서 분류한다. 유효 값으로 clamp하여 증거를 만들어내지 않는다. 기존 설계의 유효 force/Q 상한만 유지한다.
- 유효 이웃·면적·가중치 합이 0인 경우 0으로 나누지 않는다. unknown 이웃과 검증된 빈 이웃을 구별하여 기존 NO_NEIGHBOR/withhold 정책을 적용한다.
- owner-local 정수 좌표 이동은 checked arithmetic을 사용한다. block 좌표 overflow를 반대편 월드 위치로 wrap시키지 않는다.
- quaternion 정규화 가능 여부·scale·COM epoch·world border와 큰 storage 좌표를 검증한다. 큰 좌표의 float 오차는 witness를 가까운 블록에 임의 snap하는 근거가 아니다.
- 동일 깊이 합류 및 seed 정렬은 canonical key로 고정한다. HashMap 순회 순서·로그 설정·예산 분할에 따라 floating summation 결과가 달라지지 않게 한다.
- 마지막 분배 몫은 기존처럼 residual을 사용하되 음수 residual/유효 범위를 넘는 오차는 숨기지 않는다. 새 원장 tolerance 수치는 이번 문서에서 확정하지 않는다.
- 점·선·면의 차원을 구별한다. 영면적 corner를 면적 분모에 넣지 않으며 거의 공선인 세 Anchor로 안정한 2D chart를 확정하지 않는다.
- split/merge/reload 뒤 같은 좌표·같은 BlockState라도 같은 incarnation임을 추정하지 않는다.
- 원본 Journal enum ordinal 및 schema를 보존한다. S1이나 Native capability metadata를 저장하려면 명시적 schema/policy version을 추가하고 기존 값의 decoding·구버전 replay를 유지한다. 기존 ordinal 중간 삽입은 금지한다.

이번 문서의 수치 예시는 보존식과 기존 함수식을 대입해 검토했다. S1 예시 총 Q=200, ROOT_REENTRY 비율 97.7203%/75.1998%를 별도 산술 확인했다. 이것은 실제 Java 테스트 또는 게임 검증이 아니다. 게임에서 관측하지 않은 성공률·성능 개선률·메모리 절감량은 제시하지 않는다.

## 17. 근거 링크와 입력 식별

아래 소스 링크는 모두 분석한 고정 커밋이다. 문서의 제안 클래스는 현재 저장소에 존재한다고 주장하지 않는다.

| 근거 | 확인 위치 |
|---|---|
| 기준 소스 | [main 고정 커밋](https://github.com/kkddee0607/Create-Aeronautics-Pysical-Destructive-and-Deforming/tree/ee4cd7211a7372f4c59fa00f31408aab13c48dc6) |
| IDS | [IDS 1.0.10](https://github.com/kkddee0607/Create-Aeronautics-Pysical-Destructive-and-Deforming/blob/ee4cd7211a7372f4c59fa00f31408aab13c48dc6/docs/PDD-1.0.10-Integrated-Design-Specification.md) §21.1~21.4, §22.2.1~6, §24.5~24.8, §30, §36, §37.3~4 |
| 현재 버전의 미완료 범위 | [duoDCRTFix 검증 보고서](https://github.com/kkddee0607/Create-Aeronautics-Pysical-Destructive-and-Deforming/blob/ee4cd7211a7372f4c59fa00f31408aab13c48dc6/docs/verification/PDD-0.6.1-duoDCRTFix.md) |
| 품질·FSM·secondary·dimension | [RealFixRuntimeBridge](https://github.com/kkddee0607/Create-Aeronautics-Pysical-Destructive-and-Deforming/blob/ee4cd7211a7372f4c59fa00f31408aab13c48dc6/src/main/java/com/physicaldestroydeform/collision/RealFixRuntimeBridge.java#L123) 123, 436~467, 729, 1229, 1275, 1875행 부근 |
| 지역 선택·cap·helper | [DcrtContactBatch](https://github.com/kkddee0607/Create-Aeronautics-Pysical-Destructive-and-Deforming/blob/ee4cd7211a7372f4c59fa00f31408aab13c48dc6/src/main/java/com/physicaldestroydeform/collision/DcrtContactBatch.java) select/expand/surface |
| 국소 gap | [DcrtLocalGap](https://github.com/kkddee0607/Create-Aeronautics-Pysical-Destructive-and-Deforming/blob/ee4cd7211a7372f4c59fa00f31408aab13c48dc6/src/main/java/com/physicaldestroydeform/collision/DcrtLocalGap.java) prove/side/separated |
| 접근 시점 | [NativeApproachEvidence](https://github.com/kkddee0607/Create-Aeronautics-Pysical-Destructive-and-Deforming/blob/ee4cd7211a7372f4c59fa00f31408aab13c48dc6/src/main/java/com/physicaldestroydeform/collision/NativeApproachEvidence.java), [SableStepSnapshotMixin](https://github.com/kkddee0607/Create-Aeronautics-Pysical-Destructive-and-Deforming/blob/ee4cd7211a7372f4c59fa00f31408aab13c48dc6/src/main/java/com/physicaldestroydeform/mixin/SableStepSnapshotMixin.java) |
| 직접·정확·근사 복원 | [SableContactRegions](https://github.com/kkddee0607/Create-Aeronautics-Pysical-Destructive-and-Deforming/blob/ee4cd7211a7372f4c59fa00f31408aab13c48dc6/src/main/java/com/physicaldestroydeform/collision/SableContactRegions.java#L331) |
| 모델 후보 예산 | [ContactFacePatch.partialFit](https://github.com/kkddee0607/Create-Aeronautics-Pysical-Destructive-and-Deforming/blob/ee4cd7211a7372f4c59fa00f31408aab13c48dc6/src/main/java/com/physicaldestroydeform/collision/ContactFacePatch.java#L274) |
| Seed 분모·상대 E | [ContactCreditLedger.seedSide](https://github.com/kkddee0607/Create-Aeronautics-Pysical-Destructive-and-Deforming/blob/ee4cd7211a7372f4c59fa00f31408aab13c48dc6/src/main/java/com/physicaldestroydeform/collision/ContactCreditLedger.java#L465) |
| F 전파 | [ForcePropagation](https://github.com/kkddee0607/Create-Aeronautics-Pysical-Destructive-and-Deforming/blob/ee4cd7211a7372f4c59fa00f31408aab13c48dc6/src/main/java/com/physicaldestroydeform/collision/ForcePropagation.java#L450), [VerifiedContactGraph](https://github.com/kkddee0607/Create-Aeronautics-Pysical-Destructive-and-Deforming/blob/ee4cd7211a7372f4c59fa00f31408aab13c48dc6/src/main/java/com/physicaldestroydeform/collision/VerifiedContactGraph.java) |
| Stress root·분배 | [StressPropagation](https://github.com/kkddee0607/Create-Aeronautics-Pysical-Destructive-and-Deforming/blob/ee4cd7211a7372f4c59fa00f31408aab13c48dc6/src/main/java/com/physicaldestroydeform/stress/StressPropagation.java#L144), [StressRuntime](https://github.com/kkddee0607/Create-Aeronautics-Pysical-Destructive-and-Deforming/blob/ee4cd7211a7372f4c59fa00f31408aab13c48dc6/src/main/java/com/physicaldestroydeform/stress/StressRuntime.java#L239) |
| 재검증 불변식 | [StressSnapshotRepair](https://github.com/kkddee0607/Create-Aeronautics-Pysical-Destructive-and-Deforming/blob/ee4cd7211a7372f4c59fa00f31408aab13c48dc6/src/main/java/com/physicaldestroydeform/stress/StressSnapshotRepair.java) |
| 물성·자기 손상 | [DamageModel](https://github.com/kkddee0607/Create-Aeronautics-Pysical-Destructive-and-Deforming/blob/ee4cd7211a7372f4c59fa00f31408aab13c48dc6/src/main/java/com/physicaldestroydeform/DamageModel.java), [CopycatMaterial](https://github.com/kkddee0607/Create-Aeronautics-Pysical-Destructive-and-Deforming/blob/ee4cd7211a7372f4c59fa00f31408aab13c48dc6/src/main/java/com/physicaldestroydeform/material/CopycatMaterial.java) |
| 변형·실행 | [MovePlan](https://github.com/kkddee0607/Create-Aeronautics-Pysical-Destructive-and-Deforming/blob/ee4cd7211a7372f4c59fa00f31408aab13c48dc6/src/main/java/com/physicaldestroydeform/deform/MovePlan.java), [MoveTransactionExecutor](https://github.com/kkddee0607/Create-Aeronautics-Pysical-Destructive-and-Deforming/blob/ee4cd7211a7372f4c59fa00f31408aab13c48dc6/src/main/java/com/physicaldestroydeform/deform/MoveTransactionExecutor.java), [PlotMoveTopology](https://github.com/kkddee0607/Create-Aeronautics-Pysical-Destructive-and-Deforming/blob/ee4cd7211a7372f4c59fa00f31408aab13c48dc6/src/main/java/com/physicaldestroydeform/plot/PlotMoveTopology.java) |
| Native lineage 관측 | [SableAssemblyLineageMixin](https://github.com/kkddee0607/Create-Aeronautics-Pysical-Destructive-and-Deforming/blob/ee4cd7211a7372f4c59fa00f31408aab13c48dc6/src/main/java/com/physicaldestroydeform/mixin/SableAssemblyLineageMixin.java) |
| upstream Native 절단 | [Sable Rust lib.rs](https://github.com/ryanhcode/sable/blob/ad8b4d377741fbd923f4d863b2cf9e462daff9a6/sable_rapier/src/main/rust/rapier/src/lib.rs#L1250) |
| upstream scalar 생산 | [Sable event_handler.rs](https://github.com/ryanhcode/sable/blob/ad8b4d377741fbd923f4d863b2cf9e462daff9a6/sable_rapier/src/main/rust/rapier/src/event_handler.rs) |
| 충돌 시험 로그 | [latestlog(20261129-111551).txt](https://chatgpt.com/library?file_id=libfile_dde9b7442dcc81919016ef9c5d9370da&account_id=personal) |
| Stress·변형 시험 로그 | [latestlog (1)(20261129-111548).txt](https://chatgpt.com/library?file_id=libfile_c8c182f794fc819183ae19ff3b0569c6&account_id=personal) |

입력 SHA-256:

| 파일 | SHA-256 |
|---|---|
| sable-neoforge-1.21.1-2.0.6.jar | `9c199157843bf953a47dff625fc5bb41c01a90538d35ad18e6996bbcb8a617c2` |
| create-1.21.1-6.0.10.jar | `ef87fe5709f1ba1f5b8bb20a2925b5afb4669e178fd6d8bf10c167759eefe37a` |
| create-aeronautics-bundled-1.21.1-1.3.2.jar | `a3f330d4757640f8715d991a43eedb826e4d0e51558d859c843ae6693bd35f1e` |
| copycats-3.0.11+mc.1.21.1-neoforge.jar | `eab9c71e0cc133c38f1063fc9c892599207240a1f0559ce1e3ecddc4ad7aa759` |
| IDS 1.0.10 첨부 | `aa6d6fd42fd829b1dc5b9423c106364fba475b67be40a78e11cfb23fa99b0750` |

문서의 JAR 확인은 위 첨부 바이트에 대한 것이다. upstream 링크는 source 근거이며 Android 배포 Native의 동일성 증명이 아니다. 과거 보고서의 계획·테스트 선언 수·미실행 항목은 실제 성공 결과로 사용하지 않았다.
