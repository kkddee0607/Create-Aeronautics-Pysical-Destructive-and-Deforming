# PDD 통합 설계서 1.0.19

**Create: Physical Destructive and Deforming (PDD) — Native Contact Bridge 통합 개정**  
문서 기준일: 2026-12-05 · 형식: 단일 현행 통합 규범 · 개발 대상: Minecraft Java 1.21.1 / NeoForge

> 이 문서는 IDS 1.0.18을 대체하는 전체 통합 설계서다. 기존 §0~§37의 주제, 물성·F/Q·응력·변형·파괴·영속성 및 1.0.0까지의 로드맵을 유지하고, 충돌 정보 공급·신규 충격 판정·F 산출은 Native Contact Bridge(NCB) 기반 단일 경로로 교체한다. 모든 구현자는 이 문서의 현행 규범만 적용한다. 과거 설계서, 검증 보고서, 로그, 기존 코드에서 발견되는 상충한 승인 조건을 추가 요구로 해석하거나 복구하지 않는다.
>
> **문서의 승인과 소스의 구현 완료는 다르다.** NCB 공급 계약과 목표 알고리즘은 신규 개발 요구사항이다. Native 확장 및 충격 성분 추출의 실현 가능성 검증, 이용 허가, 실제 컴파일·JUnit·Actions·게임 실행은 이 문서의 생성으로 완료되지 않는다. §3, §6, §31, §37의 게이트를 적용한다.

| 기준 | 값 |
|---|---|
| PDD 기준 소스 | 0.6.1-pleaseFix3 |
| main SHA | `83542635915a524ea39c6f19bb0428f8947a84bb` |
| 개정 원본 | `docs/PDD-1.0.18-Integrated-Design-Specification.md` |
| 원본 Git Blob | `d13f48b8fa706f589354b5fabdf9bab33c82cfc4` (480,300 bytes) |
| Minecraft / NeoForge | 1.21.1 / 기존 21.1.x 설정 유지, 실제 시험 21.1.267 |
| Sable | 2.0.6, 소스 `ad8b4d377741fbd923f4d863b2cf9e462daff9a6` |
| Rapier | Sable 고정 fork `38e92f117590862481a53df6fc69a5d893e29186` |
| Create / Aeronautics | 6.0.10 / bundled 1.3.2 |
| Copycats+ | 3.0.11, 선택 의존성 |
| 개정 범위 | 충돌 입력과 F 산출 교체, 기존 하류 피해 엔진 재사용 |
| 목표 릴리스 | 0.6.1 안정화 단계에서 교체 및 실증 완료 → 0.7.0 |

## 0. 판독법·용어·규범의 강제력

### 0.1 문서 권위

- **NORMATIVE**: 이 문서에서 요구하는 구현 및 검증 계약. 아래 기본 개발값은 별도 명시 없는 한 유지한다.
- **API_EVIDENCE**: 고정 소스 또는 JAR에서 확인한 사실. 내부 API의 존재가 공개 Java 호출 가능성이나 런타임 동작을 보증하지 않는다.
- **DEV_POLICY**: 기존 게임 밸런스·성능 개발 프로필. 변경은 근거·revision·회귀 검증을 수반하며 물리 실측 상수라고 주장하지 않는다.
- **VALIDATION_REQUIRED**: 이 문서가 확정한 목표의 실현 방법 또는 운영상 실증이 필요한 항목. 미확정 수치·호출 경로를 만들어내지 않는다.
- 구현/시험 상태는 별도 릴리스 보고서에 기록한다. `NOT_RUN`, `BLOCKED`, `FAIL`, `PASS`를 혼동하지 않는다. 역사적 구현 설명과 개정판 중첩은 현행 설계 본문에 싣지 않는다.

### 0.2 용어

| 용어 | 의미 |
|---|---|
| Scene | Sable의 한 물리 세계(서버 실행·차원·세대와 연결) |
| Plot | Sable SubLevel, 외부 위치·회전과 내부 블록 격자를 가진 강체 구조물 |
| owner | STATIC_WORLD 또는 SABLE_PLOT의 안정적인 식별자와 생성 세대 |
| contact | 솔버가 실제로 처리하는 접촉 제약과 해당 위치·법선 |
| manifold | 동일 충돌체 쌍의 국소 접촉점 집합. 영구 ID로 간주하지 않음 |
| step / substep | 실제 Native 계산 순서와 시간 간격. 서버 틱/월드 gameTime과 별개 |
| impulse J | Native 솔버가 계산한 충격량. 지지력·마찰·보정 성분 구분 필요 |
| F | 충격 성분에서 정규화한 PDD 게임용 힘 지표 |
| Q | PDD 피해 예산. SI 에너지와 동일하지 않음 |
| Credit / ApplyId | 원인별 유일 예산 / 실제 대상별 유일 적용 ID |
| target | 실제 소유 공간·좌표·세대·블록 상태가 검증된 대상 |
| NCB | 승인된 Native 솔버 관측 정보의 단일 PDD 공급부 |

### 0.3 범위와 우선순위

PDD는 Sable의 물리 응답을 바꾸지 않는다. 실제 충격과 피해 대상에 대한 최소한의 사실 검증은 필수이나 접촉 중인 물체 전체의 분리, 임의 기하학적 재무장, 반복 보류를 새로운 충격의 허용 조건으로 삼지 않는다. 필요한 입력이 공급되지 않으면 해당 source 계약을 보완한다. 물리 자료가 없다는 이유로 새로운 예외 승인기를 반복 추가하지 않는다.

## 1. 개발 목적·기능 정의

### 1.1 최종 기능

PDD는 Create Aeronautics의 구조물↔World, Plot↔Plot 충돌로 실제 블록의 누적 손상, 변형, 파괴, 응력 전달, 파편과 상태 이전, 저장 및 균열 표시를 구현하는 서버 권위 NeoForge 애드온이다. PDD의 책임은 재료 반응과 블록 변경이지 물리 엔진의 재구현이 아니다.

1. 접지 Plot이 다른 Plot과 충돌해도 신규 충격을 독립적으로 처리한다.
2. 바닥을 미끄러지다가 벽에 충돌하거나 벽에 접촉한 채 바닥에 닿을 때 새로운 면의 충격을 처리한다. 정지 지지력과 접선 미끄럼으로 반복 피해를 만들지 않는다.
3. 넓은 접촉면, 저속 고질량, 고속, 회전·전복, 양방향 압축, 여러 소유자 연쇄 충돌을 같은 충격 분리 원리로 처리한다.
4. 최초 충격에 의해 생성된 F/Q의 원장으로 전체 피해를 제한한다. 실제 접촉면과 이웃으로 분배하고 힘의 전파와 Q-stress를 분리한다.
5. H/T/D/E, 외부/내장 CSV, 재료 추론·캐시, Copycats+ 재질 및 향후 DVT modifier를 공통 적용한다.
6. 실제 World/Plot 손상·변형·파괴·드롭, 구조물 분리 및 상태 이전, 저장·재시작·시각화를 일관되게 처리한다.
7. 0.8.1의 외부 폭발·투사체·엔티티 피해, 0.9.x의 성능·안정성, 1.0.0 및 DVT 계승까지 보존한다.

### 1.2 비목표

범용 물리 솔버·CCD·반발·질량·glue/split의 재구현, 원본 물리 콜백의 변경, 동일 충돌에 추가 impulse 적용, 마찰 마모/정적 하중 파괴의 별도 물리 모델, 모든 Create 기계의 자체 시뮬레이션, DVT 2.0/3.0의 선행 구현을 금지한다. 정지 압축에 의한 장기 크리프 등 별도 기능을 이번 교체에 추가하지 않는다.

### 1.3 책임 경계

| 소유자 | 책임 |
|---|---|
| Minecraft / NeoForge | 월드, 블록, 청크, 서버 이벤트, 드롭 및 저장 기본 계약 |
| Create / Aeronautics | 기계·레시피·물리 구조물 구성 |
| Sable / Rapier | 충돌 검출, 제약 해결, 운동, mass/collider, split/merge |
| NCB | 실제 접촉 입력·출력의 동시점 읽기, 개별 충격 데이터 공급 |
| PDD | 신규 충격 성분의 게임 예산, 분배, 물성, 피해, 안전 커밋 |
| DVT | 독립 외부 원인/동적 물성 수정자로 PDD 엔진 재사용 |

## 2. 증거의 재사용 규칙

정적 사실(정확한 소스·JAR·ABI·시그니처·수식)과 동적 검증(빌드/실제 테스트 환경)을 구분한다. Git SHA, Blob SHA, JAR SHA-256, API descriptor, 계약 revision을 보관한다. 동일 출처와 계약이면 확인한 사실을 재사용하고, API/ABI/모드 버전/물성 정책/저장 스키마가 바뀌면 영향 범위만 다시 검증한다. 물리 동작의 추론은 실제 측정과 구분한다.

검증 보고서는 `sourceCommit`, `artifactHashes`, `algorithmRevision`, `capabilities`, `testCommand`, `environment`, `result`, `evidenceRef`, `remainingRisk`를 갖는다. 정적 확인을 실제 실행으로 기록하지 않는다. 신규 소스의 기존 버그와 신설 기능 미검증을 구분하고, 문제를 해결하기 위한 근거가 확보되면 동일한 연구를 매 버전 반복하지 않는다.

## 3. 기술 분석·외부 API 경계

### 3.1 고정된 Sable / Rapier 근거

Sable 2.0.6의 `sable_rapier/src/main/rust/rapier/src/lib.rs`의 `clearCollisions`는 `reported.truncate(100)` 이후 15-double 레코드를 반환하고 `reported.clear()`로 목록을 비운다. 잘린 자료는 Java에서 복구할 수 없다. `event_handler.rs::handle_contact_force_event`는 접촉점마다 같은 `total_force_magnitude`를 복사한다. Rapier `physics_pipeline.rs`는 이 값을 `pair.total_impulse_magnitude() * inv_dt`로 계산한다. 따라서 해당 반환값은 개별 접촉점의 법선 충격량이 아니다.

이 반환 API는 **Sable의 자체 효과 처리 전용으로 보존**한다. PDD의 피해 원천으로 사용하지 않는다. 수집부는 절단 전의 실제 제약·접촉 자료를 별도로 제공해야 한다. 원본 API를 반복 호출하거나 반환 배열을 변형하지 않는다.

| 실제 API/자료형 | 확인된 역할 |
|---|---|
| `Rapier3D.step(long,double)` | Sable가 Native 물리 step을 실행하는 내부 JNI |
| `Rapier3D.clearCollisions(long): double[]` | Sable 사후 효과 전용, PDD 신규 원인 공급부가 아님 |
| `RapierPhysicsPipeline.physicsTick(double)` | 원본 `Rapier3D.step` 호출 경계 |
| `RapierPhysicsPipeline.postPhysicsTicks()` | 원본 `processCollisionEffects()` 호출 경계 |
| `SolverContact.point` / `dist` | solver 접촉점의 world 위치 / 법선 간격 |
| `SolverContact.contact_id` / `is_new` | manifold 점 인덱스 / solver 신규 접촉 힌트 |
| `ContactManifoldData.normal` | solver 법선 |
| `ContactData.impulse` | 개별 법선 충격량 |
| `ContactData.tangent_impulse` | 법선 직교 방향 마찰 충격량 |
| `ContactData.warmstart_impulse` | 다음 계산의 초기 추정으로 사용되는 값, 지지력과 동일하지 않음 |
| `RigidBody.velocity_at_point()` | 선형·회전이 결합된 점 속도 |
| `SableManifoldInfoMap`, `dispatcher.rs` | native step-local 블록 쌍 대응. Java 공개 getter가 아님 |

`hooks.rs::modify_solver_contacts`는 `needs_hooks` 조건에 따라 건너뛸 수 있으며 callback 전달 속도에 `abs()`를 적용한다. 따라서 일반 접촉의 전수 공급 또는 signed closing의 권위 있는 자료로 삼지 않는다. Fake/kinematic velocity는 실제 solver에 사용된 의미와 양측 적용을 소스에서 확인하고 기록한다.

### 3.2 실제 Java API와 소유자 처리

| API | 역할·제약 |
|---|---|
| `BlockWithSubLevelCollisionCallback.sable$getCallback(BlockState)` | 원본 factory. null도 의미가 있으므로 반환 보존 |
| `BlockSubLevelCollisionCallback.onCollision(int,int,int,int,int,int,double,double,double,double,boolean): double[]` | 원본 JNI callback 어댑터. 4-double 응답과 호출 횟수/순서 보존 |
| `sable$onCollision(BlockPos,BlockPos,Vector3d,double): CollisionResult` | 특수 블록 응답. PDD 신규 Credit 원천으로 사용하지 않음 |
| `ServerSubLevel.getUniqueId()`, `isRemoved()`, `getPlot()`, `logicalPose()` | stable owner 및 실제 pose/수명 확인 |
| `LevelPlot.getEmbeddedLevelAccessor()` | Plot 내부 블록 접근. 좌표에 중심 offset이 더해지는 계약 확인 |
| `SubLevelPhysicsSystem.getPipeline()`, `getPhysicsHandle(ServerSubLevel)` | 물리 시스템/바디 접근, Native owner 매핑 검증 및 진단 |
| `RigidBodyHandle` velocity API, `MassTracker` | 질량·관성·속도 진단 또는 검증, 전체 바디 속도를 접점 실제 속도로 오인 금지 |

외부 API는 대상 JAR의 선언/접근 제한자/반환형/실제 호출 위치로 최종 확정한다. `FrameMath`, `ContactBatchStamp`, `OwnerResolver`, `PlotOwnerFence`, `PlotIncarnation` 등 기존 검증된 좌표/소유자 코드를 재사용한다. 기존 콜백 자체를 제거하거나 호출을 늘리지 않는다. 순수 읽기 observer가 더 이상 필요하지 않으면 제거하되 기존 Sable의 기능을 바꾸지 않는다.

### 3.3 Native 공급 구현 방식과 허가

**선택한 목표**는 Sable/Rapier에 허가된 읽기 전용 접촉 공급 ABI를 마련하고 NCB Java 어댑터로 소비하는 방식이다. 별도 물리 엔진이나 Native 바이너리 덮어쓰기 방식이 아니다. 업스트림 API 추가가 우선이다. 기존 공개 Java API만으로 전체 개별 접촉 정보를 얻을 수 있다고 주장하지 않는다.

Native 변경은 원본 솔버 응답·스텝·thread scheduling·callback 반환·기존 효과 배열을 보존하는 최소 관측 변경이어야 한다. 수정된 Sable/Rapier가 필요한 경우 정확한 배포 JAR 소스와 Native ABI/플랫폼/로드 방식, PolyForm Shield 1.0.0 및 Rapier 별도 라이선스, 사용 목적과 재배포 권한을 확인한다. **업스트림 허가 확인 전 Native fork의 재배포 또는 기존 Sable Native 대체를 금지한다.** 소스 접근은 재배포 허가와 다르다.

Sable의 공개 빌드 경로는 Docker 기반 `sable_rapier:buildImages`, `sable_rapier:buildRustNatives`다. 실제 배포용 JNI 서명과 대상 소스 일치, Windows/Linux/macOS 지원 대상 및 Android ARM/SableBridge 환경은 독립 검증이 필요하다. 일부 소스/배포 ABI 차이는 재확인이 필요하므로 원본 소스를 그대로 빌드한 Native가 기존 JAR과 호환된다고 가정하지 않는다.

### 3.4 의존성·비침습 계약

- Minecraft/NeoForge/Create/Aeronautics/Sable의 대상 버전, Jar-in-Jar 의존성, Java 21, Wrapper, compile/test/runtime classpath를 실제 확인한다. Copycats+는 선택적 호환 모드다.
- 서버에서 Native 기능 존재/ABI revision/레코드 크기/좌표·단위 계약을 확인한다. 미지원이면 충돌 source에 `SOURCE_UNAVAILABLE` 상태를 표시하고 다른 공통 기능/저장 상태는 보존한다. 정상 지원으로 표시하거나 잘린 자료 기반의 대체 승인 경로를 가동하지 않는다.
- 비교 애드온의 코드는 라이선스 없이 복제하지 않는다. 기존 Sable Optimizer 및 기타 모드의 물리/콜백 수명주기 변경과 충돌 여부를 실제로 확인한다.

## 4. 아키텍처·단방향 의존성

```text
Sable/Rapier 원본 물리 계산
  -> NCB: solver contact PRE/POST snapshot, identity, actual step
  -> 충격 성분 추출 및 동일 원인 집계
  -> 원인별 단일 Credit + 양측 owner-local seed
  -> 접촉면 복원 / F-first / Q cap
  -> MaterialSnapshot / DamageModel / Q-stress / MovePlan
  -> World/Plot 안전 Commit / Receipt / 저장 / Lineage / 시각 delta
```

위 경로가 유일한 collision damage 실행 경로다. Native 수집에서는 데이터를 복사·집계할 뿐 서버 월드나 물성 상태를 읽거나 변경하지 않는다. Java 서버 단계에서만 target/material/plan을 확정하고 커밋한다. 영향이 없는 기존 하류 클래스는 재사용한다. 신규 NCB 타입은 기존 코드와 맞추되 기능이 없는 추상화·거대한 중복 관리자를 만들지 않는다.

| 계층 | 입력 → 출력 | 수명 |
|---|---|---|
| NCB transport | native solver sample → immutable step batch | step/배치 소비까지 |
| Impact extraction | 실제 샘플 → 충격 성분/원인/접촉 seed | 단일 원인의 수집·봉인까지 |
| Credit | source ID + F → side caps / 원장 | 봉인·정산 및 중복 차단 |
| Surface / F graph | 확인된 seed + material → F/Q plan | 원래 owner/material generation |
| Damage / Stress / Move | 봉인 Q + 상태 → intent/reservation | 처리/정산·복구까지 |
| Commit / Storage | 검증된 intent → 실제 결과 | 영속 Receipt 및 sparse state |

## 5. 필수 데이터 최소집합·품질

### 5.1 NCB 레코드

다음은 **신설 내부 ABI의 요구사항**이며 기존 외부 API에 이미 존재하는 메서드/레코드라는 의미가 아니다.

| 필드 | 의미 |
|---|---|
| abiRevision, batchSequence, sceneEpoch, serverRun, dimension | 버전 및 출처 식별 |
| nativeStepId, nativeSubstepId, dtSeconds, phase | 정확한 물리 시점/유한 양수 dt |
| serverTick, worldGameTime | 운용·로그용 별도 clock, Native 비교에 혼용 금지 |
| colliderA/B handle + generation, owner mapping | 물리 객체·소유 공간의 정체성 |
| manifold index / point index / lifetime key | step 내 고유 접촉 식별 및 가능한 연속성 연결 |
| blockA/B owner-local position, shape identity/revision | 실제 블록 쌍의 직접 증거 |
| localPointA/B, worldPoint, normalWorld, pose/transform epoch | 위치·법선·방향의 동일 시점 계약 |
| signed relative point velocity PRE/POST | 접근/이탈의 실제 운동 정보 |
| distance, active solver constraint flags, isNew | 접촉 상태, 보조 정보 |
| normalImpulse, tangentImpulse, warmstartImpulse | 실제 solver 결과와 초기값 구분 |
| source attribution / continuous load / bias evidence | §6의 충격 성분 추출 근거 |
| coverage status, produced, delivered, overflow, invalid, deferred | 자료 손실/완전성 확인 |

`contact_id`는 manifold 안에서의 인덱스일 뿐이다. 영구 identity를 단독으로 부여하지 않는다. 실제 원인 키는 `sceneEpoch + collider generations + native step/substep + solver constraint/sample identity`로 중복 없는 값을 구성한다. 연속 사건의 키는 실제 접촉 제약의 생명주기/접촉점 대응으로 연결하고 형상 변경/owner 재사용 시 새 세대를 부여한다. ID 순서나 블록 정수 위치만으로 새로운 충격을 생성하지 않는다.

### 5.2 Native 수집 시점

1. 실제 solver가 선택한 접촉 제약의 입력을, 콜백의 contact 제거/변경 결과가 반영되고 속도 제약을 해결하기 전에 기록한다. 외력 적분 전후의 속도·지속 하중, bias/restitution 및 실제 dt를 분리할 수 있는 지점을 조사한다.
2. 기존 solver를 변경 없이 수행한다. 같은 실제 제약의 적용된 법선·마찰 충격량과 POST 운동을 수집한다. 내부 solver substep/iteration 및 warmstart 의미는 Rapier 고정 소스에서 검증하고 한 번만 집계한다.
3. manifold map이 초기화되거나 solver points가 교체되기 전에 블록/접촉 대응을 snapshot한다. 단계 간 index 재사용·누락을 정상으로 위장하지 않는다.
4. step 배치의 완결성/손실을 표시하고 PDD에 별도 drain을 제공한다. Sable의 기존 effect list를 소비하지 않는다. Native→Java 전달은 primitive array 또는 검증된 고정 레코드 배치, 버전·길이 검증, thread-safe ownership과 해제 계약을 갖는다.

### 5.3 품질 및 타깃

| 상태 | 의미 및 처리 |
|---|---|
| `COMPLETE` | 유효한 실제 제약 및 owner/좌표/시점, 원인 단위 자료가 완결 |
| `PARTIAL` | 일부 고유 자료만 확인. 그 부분의 독립 원인/예산은 보존하며 나머지를 추측하지 않음 |
| `INVALID` / `UNAVAILABLE` | 형식, 세대, 단위, source 계약 미확인. 해당 자료에서 F 생성 불가 |

한 접촉점/대상의 불명확함이 다른 확인된 접촉점의 실제 피해를 무효화하지 않는다. 원인과 소유자·블록이 확인됐으나 합성 이동 방향이 모호한 경우 직접 손상/비방향 Stress를 유지하고 이동만 제한한다. 방향을 알 수 없어도 신규 원인 자체가 확인됐다는 전제가 필요하다. 실제 접촉 없는 블록을 가까운 좌표로 임의 선택하지 않는다.

## 6. 충격 성분·F/Q 원장

### 6.1 운동과 지지력의 구분

A에서 B로 향하는 단위 법선 `n`을 정의한다. 접점 속도는 실제 Native의 `velocity_at_point()` 또는 동등한 검증된 solver 값으로 확보한다.

```text
v_point = v_COM + omega_world × (p_world - COM_world)
v_close = max(0, dot(v_point_A - v_point_B, n_AtoB))
J_normal = solver가 해당 제약에 실제 적용한 법선 충격량
J_tangent = 실제 마찰 충격량 (PDD 충돌 F에는 포함하지 않음)
```

법선 방향의 상대 운동만이 신규 충돌 원인 후보이다. 기존 접촉 여부나 Plot의 다른 면·다른 owner 접촉 여부는 신규 충격 금지 조건이 아니다. 새로운 접촉점 여부만으로도 신규 피해를 만들지 않는다. 같은 평면의 접선 미끄럼으로 새로운 블록 좌표가 등장하더라도 수직 충격을 만들어내지 않는다. 정지 지지력·정상 중력 적분·위치 보정은 신규 충돌 예산이 아니다. 회전·전복으로 독립적으로 닫히는 접촉면은 같은 원리로 처리한다.

### 6.2 충격 성분 추출 — 구현 전 필수 검증

```text
J_normal = J_impact + J_nonImpact
0 <= J_impact <= J_normal
J_nonImpact: 지속 하중, 위치 안정화 등 신규 충돌에 귀속하지 않는 성분
```

위 등식은 분류 계약이지 기존 Rapier가 `J_impact`라는 필드를 제공한다는 뜻이 아니다. 또한 일반 다중 제약 문제에서 POST impulse와 PRE/POST 속도만으로 물리적으로 유일한 분해를 얻을 수 있다고 가정하지 않는다.

**필수 구현 과제**: 고정 Rapier solver의 contact constraint 준비/속도 갱신/외력 적분/position-bias/restitution 및 warmstart/writeback 경로를 분석한다. 그 경로에서 실제 충돌로 소멸·반전되는 법선 상대 운동에 대응하는 impulse와 지속 외력에 대한 반력을 구별할 수 있는 관측 또는 검증 가능한 source-attribution 모델을 마련한다. 동일 solver 제약의 값과 실제 dt를 사용하고 독립 물리 엔진을 재실행하지 않는 방식을 우선한다. 여러 접촉이 같은 운동량을 소모할 때 제약 또는 island 수준의 공통 원인 예산으로 중복을 막는다.

다음 사항을 만족하는 **하나의 알고리즘**을 정적/수치 fixture와 Native 실제 시험으로 확정해야 한다.

- 정지·지속 지지·접선 미끄럼 → 신규 충격 성분 0(수치오차 범위의 측정 근거 명시).
- 기존 지지면이 있더라도 새 법선 충격의 독립적 운동 성분은 보존.
- 저속 고질량, 회전, 전복, 여러 접촉점과 압축 전달을 합리적으로 처리하며 별도 분리 거리·고정 재무장 횟수·최소 이동속도를 새 허용 조건으로 추가하지 않음.
- `is_new` 또는 `warmstart_impulse` 하나를 충돌 판정이나 지지력 대용으로 사용하지 않음. `max(0,J_normal-warmstart_impulse)`를 실제 충돌량으로 단정하지 않음. 질량×속도를 관측되지 않은 충격량으로 생성하지 않음.
- 동일 운동 성분을 여러 point/substep/연쇄 접촉에서 다시 신규 원인으로 발행하지 않음. 이미 발행된 충격의 전달은 원래 Credit 안에서 처리.

이 성분 추출은 **VALIDATION_REQUIRED**다. 정확한 수식/solver hook/단위·보정이 확정되지 않았으면 그 자료를 `J_impact`로 이름만 바꿔 적용하지 않는다. 구현자가 조사·fixture·원본 비교로 계약을 확정할 책임이 있으며, 미확정 상태에서 0.7.x 진입 또는 완전 구현을 선언하지 않는다. 단순 정상 착지·벽 충돌을 처리할 수 있는 최소의 실제 source attribution을 우선 완성하고 별도 장기 정밀 물리 모델로 범위를 확대하지 않는다.

### 6.3 F 산출과 같은 사건 집계

고유 접촉점 i의 검증된 신규 성분에 대해 `F_i = J_impact,i / dt_i`. 동일한 실제 물리 시간 구간의 중복 없는 접촉점에 대해 `F_step = Σ F_i`. 물리 시간이 다른 구간의 힘을 단순 합산하지 않는다. 같은 충돌 원인의 substep별 집계는 실제 solver step의 단위/누적 범위를 확인한 뒤 정의한다. 기존 peak 기반 게임 밸런스를 유지하기 위한 기본 후보는 **동일 원인별 검증된 step F의 최댓값**을 1회 봉인하는 것이며, 서로 다른 충돌을 하나로 합치거나 이미 소비된 step을 재사용하지 않는다. `dt`가 바뀌는 환경에서 수치가 달라지는 정도는 §15의 시험으로 검증한다. 정밀 SI force와 게임 F는 구분한다.

원인별 접촉점의 상대 비중은 신규 충격 성분으로부터 확정한다. 동일 source sample을 두 원인에 중복 넣지 않으며 `Σ_region F_region <= F_event`가 유지되어야 한다. 두 면에서 독립된 실제 원인이 증명되면 각 원인에 대한 독립 예산을 허용한다. 같은 Pair·틱이라는 이유로 무조건 거절하거나 무제한 발행하지 않는다. 구형 Pair 상태에 의존하지 않고 Native source identity와 원인 회계로 중복을 막는다.

### 6.4 게임 예산

```text
F_event = min(40_000_000, verified event F)
G(f) = 0.1 * max(0, min(f, 40_000_000) - 2)
Q_groupCap = min(config.maxGroupQ, G(F_event))
F_sideA = F_sideB = 0.5 * F_event
Q_sideA = Q_sideB = 0.5 * Q_groupCap
```

`maxGroupQ=3_999_999.8`, source Credit 최저 Q=1.0은 기존 개발용 예산 정책이다. 새 F의 실제 손상 규모·질량/속도 단조성·substep 민감도를 측정한 뒤 사용자 승인으로 변경할 수 있다. 임의의 보정 배율은 추가하지 않는다. 실제 전파 대상별 Q는 §30의 F-first에서 결정하고 한 측이 불명확하다고 다른 측에 그 몫을 더하지 않는다.

### 6.5 원장 수명

CreditId는 실제 원인과 owner generation을 포함하고 ApplyId와 구별한다. 발행, 예약, 전달, 소비, 흡수, 미사용을 배타적으로 정산한다. Native/Java 재전달, 서버 재시작, 재시도, split, material 변경이 이미 소비한 F/Q를 재발행하지 않도록 한다. 정확한 동일 원인 식별이 불가능한 자료는 미사용으로 남긴다. 원장 eviction은 신규 충돌의 증거가 아니다. F와 Q는 서로 다른 회계 층이며 혼합 합계를 만들지 않는다.

## 7. 물성 등록·피해·변형·파괴 모델

### 7.0 정적 정의와 동적 상태

물성은 설치 좌표마다 복제하지 않고 등록 정의 및 필요한 상태 속성별 immutable `MaterialSnapshot`으로 관리한다. 서버 시작/레시피·데이터팩 갱신 시 실제 등록 블록·아이템 정의를 캐시한다. 동일 generation의 불변 물성으로 F 전파부터 Q/피해 계획까지 일관되게 처리한다. 실제 설치 월드를 전수 조사하지 않는다.

| 필드 | 범위/저장 | 의미 |
|---|---|---|
| H | 0..255, u8 | 직접 손상 저항. 255는 불괴와 다름 |
| T | 1..1024, u16 | 누적 손상 파괴 기준. 별도 unbreakable flag |
| D | 0..100, u8 | 연성, 이동 개시 배수. 정상 손상량 불감쇠 |
| E | 0..100, u8 | 게임 예산 완충 및 자기 손상 보정 |
| damage | 0..1024, u16 | 좌표별 누적 손상 |
| remainder | 0..255, u8 | 1/256 손상 누적 |
| deformation | 0..255, u8 | 실제 이동 성공 이력, 포화 증가 |
| crackVisual | 0..255, u8 | 시각 표시, 실제 damage와 분리 |

H/T/D/E는 게임 모델이다. 물리 밀도·영률·실제 파괴인성을 자동 측정하는 값이 아니다. H=255도 명시적인 불괴·보호 정책과 구별한다.

### 7.1 물성 4계층 및 CSV

속성별 우선순위: **외부 사용자 CSV → 호환 외부 JSON(같은 외부 명시 계층) → JAR 내부 명시 CSV → 등록/태그/재료 profile/지원 레시피 추론 → 안전 기본값**. 사용자 4계층 정책을 유지한다. 실제 BlockState 차이와 DVT modifier는 명시값·보호 정책을 존중하는 독립 보정이다.

```text
JAR: src/main/resources/pdd/materials/blocks.csv
     src/main/resources/pdd/materials/items.csv
외부: <gameDir>/mods/pdd/materials/blocks.csv
      <gameDir>/mods/pdd/materials/items.csv
호환: <gameDir>/config/pdd-materials.json
```

- 블록 필수 인식 열 `id,H,D,E,T,unbreakable`; 아이템 `id,H,D,E`, 검증된 `corresponding_block_id` 선택. 아이템 T/HP를 생성하지 않는다. 출처·profile·confidence 등은 진단용.
- UTF-8/BOM, CSV quoting/escaping, header 위치 매핑. 빈 값은 미제공, 0은 명시값. 잘못된 ID/범위/중복 행을 기록한다. 동일 파일의 중복 ID는 해당 ID의 외부 override 전체를 거절한다. 미등록 ID는 skip. 유효하지 않은 값은 silent clamp하지 않는다.
- 외부 CSV와 JSON의 동일 필드는 CSV 우선, CSV 공란이면 JSON을 사용. state-specific rule 충돌은 명시 CSV 우선 기본값과 충돌 진단을 유지한다. 사용자 파일 자동 삭제 금지. 외부/내부 소스 파일의 크기/행/필드 한도 적용. 전체 파일 I/O/schema 실패는 기존 완성 snapshot 유지; 최초면 유효한 하위 source로 진행한다.
- 지원 제작법·태그·채굴 등급·명시 material family/profile/state modifier로 미제공 필드만 결정. 레시피 순환/복수 후보/미지원 recipe는 결정론적으로 해소 또는 fallback. ID 문자열이나 투입 개수로 재료 또는 실제 질량을 확정하지 않는다. 실제 월드 문맥을 요구하는 속성은 허구 context로 호출하지 않는다.
- 공기·유체·비충돌 장식·불괴·claim/BE·owner eligibility는 물성 결정 후 별도 검증한다. CSV `unbreakable=0`으로 원본 불괴·보호를 해제하지 않는다. reload가 기존 피해를 지우거나 바로 파괴시키지 않는다.

### 7.2 H/T 추론 기본식과 앵커

`S=clamp(ln(1+s)/ln56,0,1)`, `B=clamp(ln(1+b)/ln1201,0,1)`; 유한 비음수 채굴경도 s, 폭발저항 b만 사용한다.

`H_base=round(255*(0.60*S+0.35*B+0.05*R))`, `H=clamp(H_base+deltaH_material+deltaH_state,0,255)`.

`R`은 확인된 요구 도구 등급 힌트로 미확인 0, 나무 .15/돌 .35/철 .65/다이아몬드 이상 1.0의 개발 후보. `T_base=round(1+1023*(H/255)^0.65)`; `T=clamp(T_base+deltaT_material+deltaT_state+deltaT_shape,1,1024)`.

추론식은 미제공 필드의 개발용 fallback이다. 사용자·내장 CSV 명시값을 덮지 않는다. 원래 명시 앵커: 취약 장식 H0/T1, 보강된 심층암 H255/T255, 흑요석 D0/E0, 금 블록 D100, 슬라임 E100. 실제 정의 표와 특수 프로필 차이는 명시 출처 우선순위로 해석한다. 물성 H에 형상 비율을 직접 곱하지 않는다. T와 접촉 면적에서 구조 형상을 반영한다. 불괴는 별도 정책이다. 재료별 보정값을 임의로 추가하지 않는다.

### 7.3 Q·탄성·경도·손상

```text
h = H/255; e = E/100
t(E) = 0.15 + 0.85*(1-e)^1.5
Q_active = Q_i*t(E); Q_absorbed = Q_i-Q_active
Q_direct = 0.60*Q_active
Q_deformReserve = 0.15*Q_active
Q_stress = Q_active-Q_direct-Q_deformReserve
hardnessFactor = 0.08+0.92*(1-h)^1.5
r_self = min(t(E),1-0.90*e)
c_self = r_self/t(E)
rawDamage = Q_direct*2.6*hardnessFactor*c_self
```

`c_self`는 자기 최종 damage의 보정일 뿐 Q/F를 다시 차감하거나 이웃에게 전달하지 않는다. E=0의 자기 손상 유지율 100%, E=100의 유지율 10%. Q 자기 탄성은 한 유입에 한 번만 적용하며, 부모 Q/후속 F/접촉 감쇠의 서로 다른 계정은 §30에서 정의한다. 연성 D는 이 손상식을 낮추지 않는다. 모든 수치 finite/비음수/범위 확인. 음수·NaN/Inf 입력은 안전 거절하고 0 나눗셈을 금지한다.

```text
oldFixed = damageU16*256 + remainderU8
incrementFixed = floor(max(0,rawDamage)*256)
nextFixed = min(1024*256,oldFixed+incrementFixed)
damageU16 = floor(nextFixed/256)
remainderU8 = nextFixed%256
```

곱셈 전 포화 검증으로 overflow를 막는다. 반복 미세량에 `ceil`로 1을 생성하지 않는다. 유효한 하류 Q가 1 미만인 경우도 실제 소수 손상으로 표현 가능한 몫은 유지한다(§30.5). 손상 저장 최소 정밀도 이하 잔여 처리 변경은 schema/회계 검토를 동반하며 피해를 올림하지 않는다. `fixedPointScale=256`은 영속 계약이며 즉석 변경 금지. 상태가 0인 좌표는 별도 저장하지 않는다.

### 7.4 연성·격자 이동

`K(D)=1-0.75*(D/100)`; D0→1, D100→.25. `R_before=max(0,T*256-damageBeforeFixed)`. 같은 사건의 `eventNormalDamageFixed=floor(rawDamage*256)`를 남은 임계와 비교한다. 사건 시작 직전의 상태를 기준으로 한다.

- 파괴 임계에 도달하면 파괴 우선, 이동 계획 없음. 미파괴 상태에서 `R_before>0 && eventNormalDamageFixed>=ceil(R_before*K(D))`이면 이동 후보.
- 검증된 owner-local inward normal(밀리는 방향)을 사용한다. 최대 두 축, 각 축 ±1칸. 절댓값 내림차순, 동률 X→Z→Y, 두 번째 축 크기가 첫째의 50% 이상이면 대각선 후보. 방향 불확실/합력 상쇄는 이동만 제한, 실제 직접 피해를 제거하지 않는다.
- 블록/사건당 1회 이동, F 전파 순서 역순, 같은 깊이 결정론적 key 역순. 선행 이동이 비운 위치는 검증 후 사용 가능. 점유, 대각선 경유 셀, chunk, protection/BE/기계/glue, owner/lifecycle 검사. 순환 이동 원자성이 입증되지 않으면 실행하지 않는다.
- 실제 BlockState/BE NBT/손상/변형/재료 revision/owner key를 이동 transaction으로 함께 이전한다. 성공 시 deformationU8 1 증가(255 포화). 실패나 rollback은 이동 성공으로 기록하지 않는다. 원래 손상은 보존한다.

### 7.5 차단 변형의 예약 예산

```text
F_blocked_candidate = F_local*(1-K(D))
Q_blocked_candidate = G(F_blocked_candidate)
Q_blocked_applied = min(Q_blocked_candidate,Q_deformReserve)
additionalRawDamage = Q_blocked_applied*2.6*hardnessFactor*c_self
```

정상 손상과 독립된 동일 Credit의 미사용 변형 예약에 한해 실제 기하/목적지 차단이 확인된 경우만 집행한다. 이미 자기 E를 적용했으므로 다시 적용하지 않는다. 추가 연성 판정/Stress/신규 Credit 금지. 예약 부족량은 `shortfall`로 기록하며 원래 Q를 복제하지 않는다. 이동 성공·후보 아님·방향 미확정 등은 예약 잔량 UNUSED. 차단 추가 손상이 T에 도달하면 파괴 우선. 영속 ApplyId로 재시작 중복 방지.

### 7.6 파괴

`damageFixed>=T*256`이며 실제 보호·불괴·owner/BE/loaded 정책을 통과한 블록만 DestroyIntent. 실제 적용 성공 후 상태 제거/이전·드롭·시각화·Receipt를 반영한다. PDD는 구조물 전체를 강제 삭제하지 않으며 Sable의 collider 재구성과 split을 이용한다.

## 8. 주변 응력·구조물 연결성·파편

| 항목 | F-first | Q-stress |
|---|---|---|
| 원천 | 원인별 실제 충격 F | 확정 Q의 25% Stress 예약 |
| 방향 | 검증된 접촉 법선/경로 | 유효 동일 owner-local 6면 연결 |
| 변환 | G(F) 노드별 1회 | Q 그대로, G 재호출 없음 |
| 교차 owner | 검증된 압축 간선에서 원래 F만 | 금지(각 owner의 실제 F 피해 seed에서 자체 응력 생성 가능) |
| 정산 | 배정/감쇠/절단/미해결 F | 예약/흡수/직접/변형/전달/미사용 Q |

Stress는 `StressPropagation`, `StressParcel`, `StressRuntime`의 S2 구조를 재사용한다. 각 파생 노드의 새로운 유입에 자기 E 한 번 적용. 같은 depth의 동일 타깃 유입은 합산한 뒤 한 번 계획. 직접 손상과 변형 예약을 재전파하지 않는다. 연결된 유효 이웃에 방향 가중치 또는 균등(방향 불명인 경우)을 적용한다. 순환·재진입·중복 전달은 원장에 귀속시킨다. 미사용 parcel을 같은 부모의 아직 미방문한 적격 수용자에게 재배분하는 S2 경로는 고유 전달 ID로 한 번만 수행한다. 이미 지출된 parcel, root 재진입, stale owner, 중복 후속 도착은 재발행하지 않는다. 깊이/노드/틱/TTL 상한은 §23 및 §24.5. 무한 순환이나 다중 파동 정밀 모델을 이번 단계에 새로 도입하지 않는다.

Sable의 정상 split/merge/assembly 및 collider/mass/HeatMap 수명주기만 파편에 사용한다. 정확한 블록 대응으로 희소 상태를 이전하고 좌표 근접/동일 pose를 lineage 근거로 삼지 않는다. 복잡한 구조물의 glue/기계 연결은 검증 가능한 기존 연결 데이터로만 해석한다.

## 9. 서버 커밋·상태 저장·시각화

### 9.1 실행 단계

```text
NCB immutable batch -> source attribution/credit -> owner-local target snapshot
 -> F/Q plan freeze -> material/damage/stress/move intent
 -> server-safe preflight -> durable PREPARED -> owner-specific mutation
 -> readback/reconcile -> receipt/sparse dirty state -> visual delta
```

물리 스레드나 callback에서 월드를 읽거나 변경하지 않는다. 계획은 physics 외부의 안전한 서버 단계에서만 소비한다. post 이벤트라는 이유만으로 안전한 시점이라고 단정하지 않고 실제 stepping/split/owner lifecycle을 확인한다. 원래 source tick, server tick, owner/material generation, policy revision을 보존한다. 이미 확정된 원인을 reload 뒤 재발행하지 않는다.

### 9.2 World/Plot mutation 계약

실제 `WorldCommitCore/Service`, `NeoForgeWorldGateway`, `PlotCommitService`, `NeoForgePlotGateway`, `PlotOwnerFence`, `PlotHeatMapReadCache` 및 실제 이동 gateway를 재사용한다. World와 Plot의 실제 접근자에 전달할 좌표가 타깃 키다. World 접촉점을 곧바로 Plot 저장 좌표로 사용하지 않는다. commit 전 loaded chunk, 차원/stable owner/generation, state/BE fingerprint, material revision, claims·불괴·권한·기계/glue/멀티블록, 목적지, 기존 Receipt를 검증한다. 청크 강제 로드 금지. 실제 변경 결과를 재조회하고 정상 collider·mass·split 갱신 경로를 유지한다.

### 9.3 영속 계약

`WorldPersistentJournal` 현행 schema 6과 실제 Plot/Move/Lineage 저널의 형식·이전 호환 reader를 보존한다. 충돌 공급부 교체만으로 damage 저장 형식을 변경하지 않는다. `StressReservationJournal` v6 및 기존 v4/v5 읽기·복구 호환을 유지한다. 정확한 디스크 필드는 실제 클래스에서 대조한다. 아래는 논리 스키마이지 새 포맷의 선언이 아니다.

```text
SparseState = (dimension,ownerSpace,stableOwnerId,ownerGeneration,ownerLocalPos,
               blockIdentity,damageU16,remainderU8,deformationU8,crackVisualU8,
               materialRevision,lastUpdateTick)
Receipt = (CreditId,ApplyId,target,expectedRevision,actualOutcome,settledBudget)
```

chunk/plot 분할 저장, dirty batch, WAL/CRC/checkpoint, receipt 중복 방지, 데이터 손상 quarantine, schema migration. `PREPARED`는 부작용 가능 단계, `DEFERRED`는 실행 전 보류 단계로 구분한다. 미영속 실행 계획을 재시작 시 새 피해로 복원하지 않는다. PREPARED의 실제 변경 여부는 source/destination 재조회 및 원래 idempotent 복구 정책에 따라 판정한다. `CLEAN`은 정상 종료 상태이며 강제 종료 exactly-once 증명으로 사용하지 않는다.

### 9.4 균열 및 시각화

실제 damage와 `crackVisual`은 별개. 유효 T에 따른 표시 비율과 서버 delta를 이용한다. 표시 fade로 실제 damage를 회복시키지 않는다. 균열 텍스처/추적 플레이어/재접속 snapshot/Plot 회전 및 좌표/차원 전환/언로드 정리. 클라이언트는 피해 결정권 없음. 장기 미사용 블록의 표현/저장 경량화는 기존 실제 손상 보존 계약에 따르며 임의로 정상화·회복시키지 않는다.

## 10. 폭발·투사체·엔티티 사건의 PDD 통합

0.8.1에서 원본 vanilla/모드의 폭발·타격 결과를 먼저 존중하고, 살아남은 확인된 타깃에 추가 게임 Q를 발행한다. `SABLE_COLLISION`, `EXPLOSION_EVENT`, `PROJECTILE`, `ENTITY_HIT`, 미래 DVT 기관 고장 source는 각자 고유 causeId와 원인별 증거를 사용한다. `parentCauseGroup`으로 인과관계를 연결하되 독립적인 실제 사건의 피해를 무조건 삭제하지 않는다. 원래 파괴/드롭 중복 금지. 물리 값이 없으면 해당 외부 사건용 승인된 게임 변환식을 사용하고 SI 에너지나 Native 충격으로 명명하지 않는다. Q를 F로 역변환하지 않는다. 공통 MaterialSnapshot, DamageModel, Commit/Receipt, 보호·저장·lineage를 재사용한다. 정확한 이벤트 hook과 변환 계수는 해당 버전의 실제 API와 밸런스 검증을 거쳐 확정한다. DVT 기관 연쇄 폭발/함선 질량 추가 증폭은 PDD 범위 밖이다.

## 11. 처리량·큐·서버 성능 계약

NCB는 실제 solver에서 생성한 접촉점을 처리하므로 전체 월드 AABB/블록 스캔이나 과거 틱 전체의 재구성이 필요하지 않다. 원본 solver iteration 수를 늘리지 않으며 read-only 관측의 비용을 측정한다. Native에서 같은 원인/면의 고유 성분을 손실 없이 집계할 수 있을 때 압축하고, Java에 배치로 전달한다. 단순한 선착순 절단, 모든 정지 접촉의 무제한 객체 생성, 전역 동기 대기 금지.

- 원인별 독립 충격 자료 및 접촉 seed 분포를 보존하며, 정지 접촉은 필요한 압축 전달 그래프 자료만 유지한다. 압축은 합계·방향·블록 대응 및 불확정 영역을 훼손하지 않아야 한다.
- Native와 Java 큐는 유한 용량/수명/작업 예산을 갖는다. 정확한 capacity는 실제 부하 시험과 플랫폼 메모리로 결정한다. 잘린 수·보류·손실·시퀀스 누락을 측정하고 원본 solver 정체를 유발하지 않는다. 압력 시 미확정 source를 가짜 복구하지 않으며 목표 인게임 시험에서는 유효 충격 유실이 없어야 한다.
- target/shape/material lookup은 실제 후보 주변에서만 읽고 generation 기반 캐시를 사용한다. 광역 형상 검사, 반복 PRE 이력 복원, 충돌 자체를 다시 추론하는 과거 분리 검사 경로는 두지 않는다.
- F 그래프, Stress, World/Plot 변경 및 저장은 서로 별도 bounded 작업이다. 보류는 원래 source/ApplyId 및 만료를 유지한다. 잔량 무음 유실이나 강제 청크로드 금지.
- 계측: native produced/delivered/overflow, step latency, JNI bytes/calls, Java alloc/heap/RSS, source attribution, F graph, Stress, commit/IO/visual의 P50/P95/P99, 큐 크기/만료, TPS/MSPT, 원본과 신규 관측부 ON/OFF 물리 응답 비교. 로그 OFF가 피해·호출 순서·결과를 바꾸지 않는다.

## 12. DVT 장기 통합 설계

DVT는 PDD의 source/credit/material/planner/commit/state API를 공유한다. **DVT 1.0 Fracture**: PDD 손상·응력·변형·파쇄·저장·시각화 승계. **DVT 2.0 Big Bang**: 엔진/연료/기관 고장 및 연쇄 폭발, 전체 질량에 따른 별도 승인된 게임 증폭. **DVT 3.0 Reinforce**: 고글, tier insert 강화, 동적 material modifier, 부식·습윤 및 가변 질량. 모든 외부 원인에 Sable 접점이 필요하지 않으며 DVT는 독립 게임 Q를 공통 원장에 입력한다. 정적 Item H/D/E 및 Block H/T/D/E 정의 캐시와 좌표별 동적 상태를 분리한다. DVT 재료·보강/물리 변경은 별도 정책 승인/수명주기 및 migration을 거친다. PDD 단독 실행을 유지한다. §25 및 §36 참조.

## 13. 사용자 운영값·개발용 기본 프로필

§23의 수치표는 기존 생산 코드/설계의 개발값이다. 실제 Native 단위에 따른 F 규모의 변화는 §6의 독립 검증 후에만 조정한다. 설정 키와 기본값의 실제 Gradle/NeoForge/Java 선언을 확인한다. 알고리즘·물성·source revision을 원인과 묶고 실행 중 이미 발행된 원장을 재계산하지 않는다. 정상적인 피해를 막거나 발생시키기 위한 추가 거리·속도·재무장 설정을 만들지 않는다.

기존 `pdd.logs` 채널(NATIVE, CONTACT, FORCE, DAMAGE, STRESS, DEFORM, COMMIT, COPYCAT, LINEAGE, STORAGE, NETWORK, PERF), ALL/OFF/쉼표 선택과 diagnostics mode는 보존한다. 예시 진단 JVM 인수(기존 로그 계약을 유지하는 경우):

```text
-Dpdd.logs=ALL -Dpdd.rog.enabled=true -Dpdd.diagnostics.mode=DEBUG -Dpdd.rog.maxPerTick=192 -Dpdd.rog.maxCharsPerTick=131072
```

새 collision 공급부는 단일 실제 실행 경로이며 별도의 승인 모드를 사용하지 않는다. 정확한 NCB 지원/ABI 상태, 공급부 설정은 실제 구현 후 확정한다. 위 인수는 기존 logger를 위한 것이며 Native 확장을 설치하거나 활성화하는 명령이 아니다. 기본 로그에는 source capability와 실제 적용 상태를 표시한다.

## 14. 구현 로드맵과 선행 계약

개발 순서는 §37을 따른다. 0.6.1에서는 실제 Native 공급 계약 확보, 신규 충격 성분의 검증, 기존 하류 연결, 코드 정리, 실제 충돌 시험에 집중한다. 현재 하류 기능을 다른 버전으로 불필요하게 이월하지 않는다. 새 source가 검증되기 전 생산 경로를 교체 완료로 선언하지 않는다. 신규 경로가 정상 동작하면 대체된 승인 코드를 제거하고 단일 실제 경로만 배포한다. §31의 capability gate는 버전 번호보다 우선하되 범위 밖 기능을 추가하지 않는다.

## 15. 검증/진단 계획

### 15.1 핵심 Native 검증

| 시험 ID | 합격 조건 |
|---|---|
| NCB-ABI | 고정 소스/바이너리/단위/step/좌표/generation 계약, 지원 플랫폼별 실제 로딩, 호환 불가 명시 |
| NCB-OBS | PRE/POST 동일 제약 매칭, 실제 solver point/impulse, callback 원본 횟수·순서·반환과 solver motion 보존 |
| NCB-COVER | 101/수천 접촉, 다중 owner, 정지 접촉이 많은 환경에서도 독립 신규 충격 수집, 유실 측정, 배치 순서·재전달 검증 |
| NCB-UNITS | dt, 부호, 좌표 변환, 선형/회전/COM, 실제 impulse/writeback의 단위·합계 검증 |
| NCB-IMPACT | 정지/수평 미끄럼은 신규 Q 없음; 새로운 법선 충격은 처리; 저속 고질량/착지/전복/복합 제약/지속 외력 분리 |
| NCB-DEDUP | 동일 원인 양측/복수 point/반복 poll/substep/전달에서 중복 F/Q 없음, 실제 독립 원인은 유지 |
| NCB-FAIL | NaN/Inf, 잘못된 dt/좌표, stale generation, 빈 배치/overflow/형상 변경. 해당 자료에만 안전 실패, 타 원인 보존 |

### 15.2 피해 회귀

| 시험 ID | 합격 조건 |
|---|---|
| G-TARGET | owner-local 정확한 World/Plot 양측, 동일 XYZ의 다른 owner, unload/generation, double offset 방지 |
| G-F-SURFACE | 10×10 및 부분 형상, 넓은 면/모서리/대각선, 독립된 면 seed, 미확정 영역 미해결로 정산, 복원 실패 시 확인된 직접 피해 유지 |
| G-F-CROSS | 기존 지지면으로의 검증된 압축 전달, 외부 신규 Credit 중복 발행 금지, 반대 방향과 70:30 |
| G-F-LEDGER | F/Q 합계, side/group cap, 탄성 3계정, 자기 손상 보정, 다중 부모/노드 합류, 최소/최대/소수 값 |
| G-MATERIAL | CSV 4계층, H/T/D/E, 범위/빈 값/0/중복/quote, recipe cycle, reload, Copycats+ 활성 슬롯 |
| G-DAMAGE | 파괴 우선, fixed 256, H/E 극단, Q<1 하류, 60:15:25 및 포화 |
| G-DEFORM | D/K, 축/대각선/동률, 차단 예약, 이동 1회, BE/목적지/CAS·rollback |
| G-STRESS | 동일 원장, depth/node/cap/TTL, 합류/순환/재진입, v6 replay/기존 저장 호환 |
| G-COMMIT | 보호/불괴/loaded/BE, ApplyId, 실제 손상/파괴/드롭 1회, readback |
| G-SPLIT | 2개·다중 파편, 합체, stale owner, 실제 lineage 및 Copycat NBT/material revision |
| G-RECOVERY | 중간 실패·재시작·WAL/receipt·schema migration·오래된 원인 중복 금지 |
| G-VIS/EXT/PERF | 해당 버전의 시각·외부 사건·대형 부하 및 이전 활성 기능 회귀 |

신규 JUnit 및 Native 테스트는 정확한 입력·예상값/불변식을 검증한다. 소스 변경 후 import/시그니처·클래스패스·테스트 수·실제 실행 목록·Gradle `check` 의존성·Actions 및 정적 검사 수치를 맞춘다. 더 이상 존재하지 않는 승인 기능 전용 시험은 실제 대체 기능의 동일 목적 시험으로 교체한다. 기존 안전·물성·피해·저장 단언을 무조건 삭제하거나 구현 오류를 기대값으로 수용하지 않는다. AI는 실제 Gradle/JUnit 실행 없이 정적/가상 검토, 사용자가 실제 컴파일/시험 및 Actions·게임 검증을 한다.

### 15.3 수치 fixture

원인 F=1000, G=99.8, A/B F=500 및 Q 상한=49.9씩. 고유 접점이 4개이며 실제 `J_impact/dt`가 100,200,300,400일 때 합계 1000(동일 point 복사 1000 네 개는 아님). 어느 측이 미확인되어도 다른 측 Q 상한은 49.9. 정지 지지력이 100000이고 신규 벽 충격 F=5000일 때 신규 원천은 5000, G=499.8. 이러한 숫자는 fixture이지 실측 상수가 아니다. 서로 다른 dt/동일 사건의 검증된 물리 time 범위를 분리해 확인한다.

## 16. GitHub·모바일 배포를 위한 강제 개발 프로토콜

프로젝트 규약 v3.0을 준수한다. AI는 최신 main SHA, tree/blob/원본 파일·mode·wrapper/Gradle/test/Actions·의존성 확인, 구현, 정적/가상 검증, 전체 소스 ZIP 무결성 검사까지 수행한다. GitHub plugin → ZIP/git clone → 원본 URL → 사용자 소스 → 검증된 기존 소스 순으로 복원하며 동일 SHA의 누락·불일치를 해결한다. AI는 원격 변경·커밋·푸시·PR·Actions 실행/재실행 금지, 실제 Gradle/JUnit 실행 금지. 사용자가 Apply와 실제 검증을 담당한다.

배포본은 변경된 파일만이 아닌 전체 source tree, `src/main`, `src/test`, Gradle 설정/Wrapper, 문서, 모든 변경하지 않은 필수 파일을 포함한다. `.github`/Wrapper 등 Apply 보호 경로는 기존 워크플로 정책 그대로 보존한다. 구조/CRC/mode/내용/Apply 모의 검사를 수행한다. 소스 확보·구현·AI 사전검증·ZIP·실제 빌드·Actions·인게임 상태를 각각 구분한다. 모든 배포 직전 **생산 코드와 테스트 소스/기대값/수식/개수/Gradle 집중 시험·정적 검사 기준의 정합성**을 검토한다. 테스트 실패를 숨기지 않는다. actual `./gradlew clean test --no-daemon`, `./gradlew build --no-daemon` 및 필요 시 classpath 확인은 사용자 실행이다.

## 17. 전체 통합 알고리즘 — 의사코드

```text
server startup:
  verify NCB ABI & source capability; load immutable material registry
  restore sparse states, receipts, outstanding legitimate reservations
native step (observer only):
  capture actual constraint PRE and matched POST samples
  preserve original physics response and original callback sequence
  publish immutable versioned contact batch with coverage counters
server-safe stage:
  validate batch identity / units / generations
  derive verified impact component and causal source identity (§6)
  retain verified existing compression contacts for transport graph
  group unique contributions without duplication, seal F once per cause
  validate owner-local direct targets independently
  resolve verified contact patches; retain unresolved source shares
  freeze actual material snapshots at each participating target
  compute F-first graph, contact/parent/own attenuation, per-target capped Q (§30)
  issue immutable damage / move / stress intents, reserve unused branches
  process commit preflight, durable prepare, actual mutation/readback
  settle receipts and budgets, archive closed causes
  reconcile owner lineage and sparse state, send visual deltas
shutdown:
  close or persist bounded pending reservations; flush journal; log actual status
```

No callback may create a second damage Credit. No source identity is derived from a missing record. No incomplete plan becomes an actual success log.

## 18. 기준 아티팩트·근거 위치 색인

| 근거 | 확인 범위 |
|---|---|
| [PDD 기준 main](https://github.com/kkddee0607/Create-Aeronautics-Pysical-Destructive-and-Deforming/tree/83542635915a524ea39c6f19bb0428f8947a84bb) | 실제 기준 클래스, Gradle/test/Actions, 문서 |
| [최신 개정 원본 IDS](https://github.com/kkddee0607/Create-Aeronautics-Pysical-Destructive-and-Deforming/blob/83542635915a524ea39c6f19bb0428f8947a84bb/docs/PDD-1.0.18-Integrated-Design-Specification.md) | 보존할 기능 및 주제/로드맵의 출처. 현행 규범으로 재적용하지 않음 |
| [Sable clearCollisions](https://github.com/ryanhcode/sable/blob/ad8b4d377741fbd923f4d863b2cf9e462daff9a6/sable_rapier/src/main/rust/rapier/src/lib.rs#L1250-L1300) | 반환 데이터 절단/clear 및 JNI format |
| [Sable event handler](https://github.com/ryanhcode/sable/blob/ad8b4d377741fbd923f4d863b2cf9e462daff9a6/sable_rapier/src/main/rust/rapier/src/event_handler.rs) | Pair 전체 force 복사 |
| [Sable hooks](https://github.com/ryanhcode/sable/blob/ad8b4d377741fbd923f4d863b2cf9e462daff9a6/sable_rapier/src/main/rust/rapier/src/hooks.rs) | 조건부 callback, velocity abs |
| [Rapier contact_pair](https://github.com/ryanhcode/rapier/blob/38e92f117590862481a53df6fc69a5d893e29186/src/geometry/contact_pair.rs) | 개별 normal/tangent/warmstart impulse, contact index |
| [Rapier physics_pipeline](https://github.com/ryanhcode/rapier/blob/38e92f117590862481a53df6fc69a5d893e29186/src/pipeline/physics_pipeline.rs) | impulse aggregate/dt와 solver 실행 흐름 |
| [Sable 라이선스](https://github.com/ryanhcode/sable/blob/ad8b4d377741fbd923f4d863b2cf9e462daff9a6/LICENSE.md) / [빌드 안내](https://github.com/ryanhcode/sable/blob/ad8b4d377741fbd923f4d863b2cf9e462daff9a6/README.md) | Native 수정/배포 제한 및 실제 빌드 방법 |
| [Copycats+ 공식 저장소](https://github.com/copycats-plus/copycats) / [호환 설계 자료](https://app.notion.com/p/41bb4bca68bd81868e6ae432cd60fe9b) | 실제 재질·활성 슬롯·DVT 호환 근거 |

대상 제공 JAR: Sable 2.0.6, Create 6.0.10, Aeronautics bundled 1.3.2, Copycats+ 3.0.11. 자료별 현재 SHA-256과 bytecode/API/플랫폼 의존성은 개발 시작 시 고정한다. 첨부 물성 CSV/XLSX의 원본 값은 물성 로더 우선순위에 따라 보존한다. 과거 검증 보고서는 참고 근거이며 현행 구현의 성공 판정은 아니다.

## 19. 통합 설계서 완료 판정과 설계 안정화

문서는 단일 현행 목표·수식·입력/출력·책임·검증 계획을 정의한다. 신규 NCB 소스 구현, 원인 성분 분리, 실제 호환 빌드와 인게임은 별도다. 미확인 사항을 해결한 뒤에만 해당 capability를 완료로 선언한다. 기존 잘 작동하는 기능을 재작성하지 않으며 같은 문제를 예외 승인 조건으로 누적 수정하지 않는다.

## 20. 구현 가능한 계약과 변경 원칙

소스와 설계가 충돌하면 이 문서를 기준으로 실제 영향을 확인하여 구현을 수정한다. 기존 클래스가 동일 기능을 제공하면 이름만 새로 바꾸거나 복제하지 않는다. 외부 API의 존재/허가/데이터 의미가 불확실하면 그 원천에서 검증한다. 설계상의 신규 필드·메서드 명칭은 실제 외부 API라고 주장하지 않는다. 물리 보정값·테스트 기대값·완료 결과를 임의 생성하지 않는다. 정적 진단만으로 기능을 대신하지 않는다.

## 21. 관측 소스·좌표계·타깃·접촉면 API 계약

### 21.1 좌표와 소유자

모든 Native 점/normal/relative velocity는 동일 물리 step과 변환 epoch를 사용한다. World/Plot의 owner-local 접점 및 격자 block은 실제 manifold 대응 자료에서 확보하거나 제한된 형상 감사로 확인한다. `FrameMath`의 점 변환은 translation/rotation/scale/rotation point를, 방향 변환은 올바른 방향·normal transform을 사용한다. point를 normal처럼 변환하지 않는다. 정규화된 법선은 A→B convention으로 고정하고 양측 내부 전파 방향을 각각 확인한다. 다른 owner의 동일 로컬 좌표는 별도 타깃이다.

`SableManifoldInfoMap`의 실제 블록 대응을 step 종료 전에 기록하고 `OwnerResolver`의 runtime→stable generation mapping을 검증한다. 직접 block 후보가 없으면 해당 접점에서 bounded owner-local shape 검사를 수행한다. 검증된 대상만 직접 seed. 두 측 위치/형상 불일치가 한 측의 이미 검증된 직접 피해까지 폐기하는 근거가 되지 않는다. 상대 재질 감쇠가 필요한 경우 §30.1을 적용한다.

### 21.2 접촉면 복원

`BilateralContactSurface`, `ContactFacePatch`, `SableContactRegions`, `ContactGeometryProof`, `TargetDirections`, `VerifiedContactGraph`의 실제 면/owner-local target 검증 부분을 유지한다. geometry는 **피해 위치 및 경로 확인**을 위해 사용하며 신규 충격을 승인하기 위한 독립 분리/재무장 증명이 아니다.

- 실제 Native 접점/법선/해당 원인의 점별 F를 anchor로 사용. 넓은 동일 접촉면을 양측 실제 형상·겹침·연결 성분으로 복원. 서로 다른 면/원인/방향을 평균해서 하나로 합치지 않는다. 실제 점과 대응 면이 검증된 경우에만 확장. 회전·사선·compound shape를 실제 기하로 다룬다.
- 원인 F를 보존하면서 고유 점/면의 기여 비중으로 seed에 배분한다. 같은 점이나 seed의 중복은 합치고 동일 source F를 면마다 복제하지 않는다. 동일한 실제 전면의 동등 후보는 고유 seed에 균등 분배; 부분 형상 면적 가중치는 실제 면과 검증된 overlap의 근거가 있을 때 적용한다.
- 검증된 부분 접촉 성분은 채택한다. 미탐색 frontier, 미로드, 불확실 면의 몫을 원장에 `directUnresolvedF`로 보존한다. 실제 점별 정보가 있는 seed를 복원 실패만으로 거부하지 않는다. 반대로 미확정 몫을 확인된 꼭짓점에 몰아주지 않는다. 기여량이 증명되지 않는 부분은 다른 seed로 무조건 재분배하지 않는다.
- `VerifiedContactGraph`는 실제 동시점의 압축 접촉 및 양측 target/normal/owner가 확인된 경우에만 원래 F를 교차 전달한다. 단순 AABB overlap이나 같은 좌표는 간선 근거가 아니다. 접촉면이 지속되고 있다는 사실이 기존 Credit의 전달을 막지 않는다. 새 예산은 발행하지 않는다.

## 22. 신규 충격·유한 예산·실제 소비 계약

### 22.1 단일 원인 발행

`GameImpactCredit`의 F/Q 함수·Cap·유일 ID·예산 수명은 재사용하며 별도의 Pair 단위 상태 머신이 독립 충돌을 막지 않도록 입력을 §6의 verified source로 개편한다. `ContactCreditLedger`는 실제 source contribution·원인 ID·측별 cap 및 target별 shares를 봉인한다. `RealFixRuntimeBridge`는 NCB 소비와 실제 피해 하류 호출을 연결한다. 과거 시간 이력에 의한 재승인 대신 실제 step/sample의 소비 원장으로 중복을 판정한다.

### 22.2 두 문제의 통일된 처리

| 실제 접촉 | 신규 원인 | 처리 |
|---|---|---|
| 정지 Plot ↔ World | 없음 | 신규 Q=0; 실제 지지 접촉 자료는 전달 그래프용 |
| 바닥을 미끄러지는 Plot | 접선 마찰뿐 | 신규 Q=0 |
| 공중 Plot A ↔ 접지 Plot B | A–B 신규 법선 충격 | 양측 피해; B의 지지면 때문에 거절하지 않음 |
| 바닥 접촉 Plot ↔ 벽 | 벽에서 신규 법선 충격 | 벽/Plot 피해. 바닥 반력 합산 금지 |
| 벽 접촉 Plot ↔ 바닥 | 바닥에서 신규 법선 충격 | 바닥/Plot 피해. 벽 반력 합산 금지 |
| 회전/전복 | 독립 접점의 충돌 운동 | 해당 접점의 충격 처리. 전체 Pair 분리 의무 없음 |
| 기존 접촉에 전달된 압축 | 원래 신규 충격의 전달 | 기존 원장의 남은 F로 처리. 별도 source 발행 금지 |

이 사례들은 모두 동일 §6의 물리 성분 추출·원인 회계로 처리한다. 면 종류별 예외 승인이나 고정 재장전 거리를 두지 않는다. 정지 하중에서 작은 실제 운동이 발생하면 실제 충격 성분과 규모를 계산하며 단순 지속 지지력 전체를 지급하지 않는다. 자연스러운 회전 충돌을 제거하지 않는다.

### 22.3 보류와 정산

정보 누락이나 Native/Java queue 문제는 관측 문제이며 분리나 새로운 충격이 아니다. 확인된 원인과 독립 점은 보존한다. 불확정 target/예약은 같은 source ID·generation·원래 만료 안에서만 재검사하고 새 F를 생성하지 않는다. `CreditId`/`ApplyId`를 보존하며 원장의 이미 지출된 금액을 늘리지 않는다. 정산 완료 뒤 같은 sample을 재수신해도 신규 피해를 만들지 않는다.

## 23. 개발용 수치 프로필·성능 상한

| 기능 | 유지할 개발값/계약 |
|---|---|
| G(F) | gain .1, floor 2, F cap 40,000,000, source Q min 1, Q cap 3,999,999.8 |
| F/Q A/B | .5/.5 |
| 전방/측방 | .70/.30; GEOMETRY_EPS=1e-10 (그래프 방향 수치 오차) |
| F 그래프 | 32768 nodes/측, 고정 depth cap 없음, min remaining F=1/256, min propagated F=1 |
| 교차 F | depth 4/edges 128/owners 8 |
| 접촉 대상 | 16384 targets/측, 32768 region-evidence entries; 접촉면 복원/감사 별도 작업 상한 |
| 원장 | 4096 entries, idle TTL 600 ticks, 미소비/영속 원인·영수증 보호 |
| t(E) / 접촉 완충 | rMin=.15, beta=1.5, contact alpha=.4 |
| H / 자기 손상 | fMin=.08, gamma=1.5, damageGain=2.6, c_self (§7) |
| Q 분기 | .60/.15/.25 |
| 손상 | T1024, fixed scale 256 |
| 이동 | D/K, diagonalRatio .5, 1~2축·1칸, 실제 대상/원인당 1회 |
| Stress | depth 4, derived nodes 128, roots 65536, work 512/tick, minQ 1/256, TTL 1200, quantum 16/large 64, origins/tick 64, archive/tick 4 |
| WorldPersistentJournal | schema 6, states/chunk 4096, total states/receipts 각 2,000,000, revisions/chunk 131072, total revisions 4,000,000, dirty batch 128, WAL 96 MiB/checkpoint 16 MiB |
| StressReservationJournal | version 6, MAX_RECORDS=8192, MAX_RECORD_BYTES=16 MiB, MAX_STORE_BYTES=64 MiB, logical store 128 MiB, archive cache 8 MiB |
| NCB transport 및 충격 성분 수치오차 | 실제 ABI/플랫폼/부하로 확정; 임의 고정 승인 수치 없음 |

숫자는 개발 프로필 또는 확인된 소스 상한이며 서로 다른 큐/회계/저장 범위를 혼동하지 않는다. 기존 상한은 무한 연산 방지·영속성 용도다. NCB source의 정상 신규 충격을 삭제하는 일률적 상한으로 사용하지 않는다. Java 하류의 기존 설정은 실제 코드와 비교하여 유지하고, 필요한 변경만 사용자에게 근거를 보고한다. 미세 Q는 §30.5의 정책이 적용된다.

## 24. 재료·손상·저장·응력·변형의 실제 처리

### 24.1 공통 피해 모델

H/T/D/E 및 fixed state의 권위는 §7, F/Q 경로는 §30이다. `DamageModel`은 immutable plan을 산출하며 자체로 월드를 변경하지 않는다. MaterialSnapshot과 actual target를 고정한 뒤 `WorldCommitService` 또는 `PlotCommitService`를 사용한다. 계획에 기록한 예산과 실제 사용된 예산은 별도 계정이다.

### 24.2 원장 및 소비

원인 Credit은 immutable F/group/side caps, source attribution, material/policy revision을 갖고 대상 plan은 `ApplyId`를 갖는다. 직접, Stress, 변형 예약 각각의 원래 Q를 소비/흡수/미사용/보류로 마감한다. 중복 callback, 예외, restart, 재계획에서 새 원인을 만들지 않는다.

### 24.3 World commit과 저장

`WorldCommitCore`/`WorldPersistentJournal`의 사전 검사, 원래 idempotent intent, WAL/CRC/shards/checkpoint 및 receipt를 보존한다. loaded/owner/fingerprint/BE/claim 보호; 실제 변경 후 readback. PREPARED의 불확정 변경은 재조회/격리, 실행 전 DEFERRED 미영속 payload는 명시 종료, 원래 source Q를 새로 발행하지 않는다. 실제 소스의 schema 6 호환과 기존 데이터 migration을 시험한다.

### 24.4 Plot commit과 lineage

`PlotOwnerFence`, `PlotIncarnation`, `PlotCommitService`, `PlotHeatMapTickWitness`, `NativeLineageTransfer`, `LineageRecovery`의 정확한 owner-local mapping, generation, actual block correspondence, split/merge/reassembly lifecycle 보호를 유지한다. 실제 Sable `SubLevelAssemblyHelper.moveBlocks`/원본 transform과 호출 반환을 관측하고 정확한 old/new 대응을 확보한다. 준비된 변경·재질·BE·손상/변형·receipt를 중복 없이 이전한다. 불명확 owner를 가까운 Plot로 대체하지 않는다.

### 24.5 Stress 실행과 복구

예약 → depth별 합류/계획 → bounded cursor validation → seal → 원래 ApplyId commit/receipt → closed/archive. 동일 검증 pass의 변경된 cell을 모아 완료 시 한 번 retire/replay한다. UNAVAILABLE은 원래 TTL 내 대기, DENIED는 지정 sink로 정산. stale node/owner/material 및 미로드를 새 budget으로 재계산하지 않는다. prefix/partition·residual parking·closed archive·clock rollback 보호. 기존 v4/v5 데이터와 v6 parcel 경로 복원 회귀, crash/restart와 원래 예약 유지. S2의 미방문 수용자 재배분은 이미 소비한 몫을 재사용하지 않는다. 현재 §23의 한도를 유지한다.

### 24.6 World/Plot 이동

§7.4/7.5의 K(D)·파괴 우선·검증된 1~2축 1칸 및 예약 Q를 사용한다. `MovePlan`, `MoveRuntime`, `MoveSafety`, `MoveTransactionExecutor`, `MoveTransactionJournal`의 source/destination expected state, BE NBT, sparse damage, owner generation, reserved Q, durable before image를 보존한다. rollback/partial quarantine 후 실제 재조회. 파괴 및 이동의 부작용/드롭 중복 금지. 0.7.x에서 심층 회귀하며 새로운 이동 물리 모델을 도입하지 않는다.

### 24.7 시각/외부 원인

§9.4/§10/§37의 버전별 기능과 동일 피해 원장을 사용한다. material revision 변경으로 현재 누적 손상을 지우지 않는다.

### 24.8 데이터 안전

수명주기, schema, 블록 identity 및 재질 revision은 source transport 교체와 독립이다. 기존 receipt의 source ID가 새로운 Native 원인과 충돌하지 않도록 namespace/policy revision을 구별하고 기존 상태·예약을 복구한다. 재시작 전 관측을 새 충돌로 재생하지 않는다.

## 25. PDD/DVT 범용 API 및 변경 비용 최소화

아래는 **내부 논리 타입**이며 컴파일 가능한 기존 외부 API 선언이 아니다. 기존 Java record/원장/adapter를 재사용한다.

```java
record SourceRef(String kind, String causeId, String parentCauseId,
                 String dimension, long sceneEpoch, String sourceRevision) {}
record TargetRef(String dimension, String ownerKind, String stableOwnerId,
                 long ownerGeneration, long localPos, String blockIdentity) {}
record MaterialSnapshot(int H, int T, int D, int E, boolean unbreakable,
                        long materialGeneration, String materialRevision) {}
record BudgetCredit(SourceRef source, String creditId, double gameQ) {}
record ApplyRef(String creditId, TargetRef target, String actionKind) {}
```

Source adapter는 실제 원인별 예산만 생성한다. material/planner/commit/state를 source 종류마다 복제하지 않는다. DVT 1.0은 Fracture/Stress/lineage, 2.0은 EngineFailureSource와 유한 연쇄 원장, 3.0은 instance-level insert 강화·보강 고글·동적 modifier를 사용한다. `T`는 u16 범위이며 u8 타입으로 축소하지 않는다. Copycats+/DVT 미설치 시 공통 클래스가 외부 타입을 강제 링크하지 않게 한다. 외부 API 확장은 실제 필요한 경계만 둔다.

## 26. 구현 완료·설계 충족·실제 검증 게이트

| 상태 | 조건 |
|---|---|
| 소스 확보 완료 | 최신 원본 SHA/Tree/Blob/필수 경로/의존성 확인 |
| 구현 완료 | 해당 버전 전체 기능과 불변식 연결, 미구현 명시 |
| AI 사전검증 완료 | 구문/타입/import/실제 API, 가상 실행/수치, 원장/설정/테스트·Apply 검사 |
| ZIP 완료 | 전체 프로젝트 및 CRC/mode/필수 파일·Apply 계약 확인 |
| 빌드/Actions 완료 | 사용자의 실제 compileJava/compileTestJava/JUnit/Gradle/JAR 및 Actions 성공 |
| 인게임 완료 | §27의 실제 장면과 회귀 통과 |

이 문서는 설계서이며 source/ZIP 개발 결과가 아니다. 전체 목표는 실제 시험 결과로만 완료한다.

## 27. 인게임 최대 두 세션 및 필수 로그

### 27.1 세션 A — 충돌 핵심

| 장면 | 합격 조건 |
|---|---|
| 공중 A → 바닥에 놓인 B | A–B 실제 신규 충격 수집, 양측 실제 피해, 바닥 접촉 때문에 거절되지 않음 |
| 바닥 접촉 상태로 수평 미끄럼 | 지속 지지력/마찰에 의한 불필요한 반복 파괴 없음 |
| 같은 Plot이 벽에 충돌 | 벽에 신규 피해, 바닥 반력 포함 금지 |
| 벽에 닿은 채 바닥 충돌 | 바닥에 신규 피해 |
| 무거운 Plot 정지 | 반복 신규 Q/피해 없음 |
| 회전·전복·넓은 면 | 실제 독립 접점 충돌을 처리, 꼭짓점 F 과집중 및 중복 없음 |

각 장면에서 동일 재료/질량/초기 조건을 기록하고 원인/접촉/피해 결과를 함께 확인한다. 손상이 임계 미달이라 파괴되지 않는 경우와 충격이 누락된 경우를 구분한다. 실제 강한 충돌의 피해를 충분히 유발하는 fixture를 사용한다. 장면 A의 기존 정지 접촉을 충분히 늘려 과거 반환 한도를 초과하는 상황도 검증한다.

### 27.2 세션 B — 회귀/안정성

World/Plot 양측, 다중 Plot 및 F 교차 전달, Q-stress, 차단 변형과 기존 이동 후보, Copycats+ 단일/다중 재질, 실제 파괴·drop, split/merge, 정상 저장/재접속, 지원 플랫폼, 대형 구조물 부하. 서버 강제종료 복구는 통제된 백업 시험 또는 자동 통합 fixture로 검증한다. 0.7.x의 심층 이동 검증을 0.6.1에서 전면 재설계하지 않는다.

### 27.3 로그

모든 신규 source 로그는 scene/dimension/step/substep/dt/collider generation/owner/block/contact/normal/velocity/normal&tangent impulse/impact contribution/coverage/causeId를 연결한다. 신규 충격 발생 여부 및 지지·보정 분리의 근거, 원인 F/Q, 미사용/전달/감쇠, target/material, damage before/after, Stress/Move/Break/Receipt, failure reason, queue/latency/heap를 기록한다. 제안 태그 `PDD-NCB-START`, `PDD-NCB-BATCH`, `PDD-IMPACT`, `PDD-CREDIT`, 기존 F/Q/Commit/Stress/Deform 태그를 실제 구현 명칭으로 확정한다. 요약 통계는 Pair 종류 및 cause별로 분리하고 로그 억제량/유실량을 실제 counter로 남긴다. 로그가 비활성이어도 동일 기능과 회계. 실제 로그로만 합격한다.

## 28. 문제 발생 시 최소 변경·증거 우선 해결 트리

원인 확인 순서: Native ABI/coverage → 실제 제약 매칭/물리 단위/충격 성분 → 고유 cause identity → owner-local target/면 복원 → F/Q 회계 → material → actual commit/readback → persistence. 값이 없으면 그 단계의 실제 공급을 고친다. 승인율이나 테스트를 맞추기 위해 물성·임계·다른 정상 기능을 수정하지 않는다. 결함을 새로운 예외 규약으로 가리지 않는다. 수치/조건을 변경할 이유가 있으면 원래 조건을 대체할 단일 모델 및 독립 회귀를 제시한다.

## 29. 기능 단위 구현 책임 매핑

| 대상 | 구현 책임 |
|---|---|
| 신설 NCB Native/Java transport | 실제 solver constraint PRE/POST, versioned ABI, 원인 자료 전달 |
| 신설 충격 성분·원인 집계 | §6 단일 source-attribution, 실제 source ID 및 F seal |
| `GameImpactCredit`, `ContactCreditLedger`, `RealFixRuntimeBridge` | 신규 source 연결, 기존 cap/원장 및 하류 호출 보존, 승인기 종속성 제거 |
| `BilateralContactSurface`, `ContactFacePatch`, `ContactGeometryProof`, `SableContactRegions`, `VerifiedContactGraph` | target/shape/압축 경로 검증 전용으로 정리 |
| `ForcePropagation`, `ForceComponent` | 기존 방향/다중 유입/F-first/탄성/예산, 실제 원인별 기여 연결 |
| `MaterialProperties`, `MaterialRegistry`, `TargetMaterials`, `CopycatMaterial`, `BlockDamageState`, `DamageModel` | 기존 물성/피해 계약 유지 |
| `StressPropagation`, `StressRuntime`, `StressParcel`, `StressReservationJournal` | 기존 S2/예약/복구 유지 |
| `MoveRuntime`, `MoveTransactionExecutor`, World/Plot commit/lineage/storage | 기존 실제 변경·영속성 유지 |

현행 source에 남아 있는 구형 추정 입력/승인기/재무장/과거 프레임 비교/별도 실행 모드와 그 전용 설정·진단·테스트를 전수 참조 감사하여 신규 경로가 대체한 뒤 제거한다. 불필요한 함수나 수치가 다른 정상 기능에 사용되는지 확인하고 공통 geometry/owner/ledger 등 재사용 코드는 유지한다. 구형 승인 알고리즘을 복원할 지시를 이 문서에 남기지 않는다.

## 30. F 선배분의 결정론적 상세 알고리즘

### 30.1 측별 시작 및 접촉면

각 Credit의 `F_event`와 `Q_groupCap`은 §6에서 봉인한다. A/B 측 각각 .5 F와 .5 Q cap. 고유 source 접점 및 접촉면별 실제 기여로 각 측 F를 나눈다. 복원된 같은 면의 검증된 seed는 source share 안에서 배분. 동일 seed는 합치고 미해결 몫을 확인된 곳에 몰지 않는다. 상대측 material E가 실제로 확인되거나 해당 후보가 모두 동일 E일 때만 접촉 완충을 정확히 적용한다. 혼합/미확정 상대 재질은 해당 부분만 별도 정산한다. `t_c(E)=1-.4*(1-t(E))`, E0→1, E100→.66. 실제 접촉 몫마다 한 번.

### 30.2 그래프·방향·방문

동일 owner의 실제 6면 인접 블록과 검증된 교차 owner 압축 간선. `PRESENT`, `EMPTY`, `UNKNOWN`을 구별한다. 한 depth의 동일 타깃 다중 유입은 합산한 뒤 1회 처리. 노드당 최초 depth, 유한 acyclic level graph, 결정론적 순서. 원래 방향 성분을 보존하고 반대 방향 합력 0이더라도 압축에 의한 실제 피해까지 0으로 만들지 않는다. 방향 미확정은 이미 검증된 피해의 균등 인접 전파만 허용하고 이동을 제한한다. 방향별 양의 dot 전방, 0 근처 측방, 음의 dot 역방향 제외. 전방70% (positive projection 비례), 측방30% (균등); 한 그룹만 있으면 해당 그룹100%. 실제 독립 방향 성분에 동일 F를 복제하지 않는다.

교차 owner는 실제 동시점 contact graph의 압축 간선·owner-local target/방향을 확인하고, 기존 F를 수신 측 접촉 완충 후 전달한다. 원래 양측 owner로의 교차 재진입·순환 금지. §23 상한. Q-stress를 별도 owner로 직접 전달하지 않는다.

### 30.3 F 흐름

```text
for each level, each unique node with receivedF R:
  determine actual eligible unvisited children and unknown boundary
  if proved terminal (no valid children and no uncertainty):
    localF=R; outgoing=0
  else:
    localF=R/2; pending=R/2
    if unresolved route: unresolvedF += pending
    else:
      outgoing=pending*t(E_parent)
      internalDampedF += pending-outgoing
      distribute outgoing by verified directional weights
      apply verified cross-contact damping to crossing shares
      merge contributions at next level
  rawQ=G(localF)
```

한도/미로드/미확인/최소 기준 절단은 정상 종단이 아니며 잔여 F를 현재 노드에 지급하지 않는다. `F<1`의 전파 절단과 계산 수치 잔량 1/256은 정산 계정에서 구별한다. 기존 전파 graph의 정상 기능·합류·시작 조건을 보존한다.

### 30.4 탄성의 계정 분리

`t(E)=.15+.85*(1-E/100)^1.5`. 접촉의 상대 재료에 `t_c(E)` 적용, 부모의 후속 F는 `t(E_parent)`로 감쇠한다. 선행 부모의 잠정 Q는 실제 자식으로 전송한 F 기여 `w_nc`에 대해 `T_parent=Σ(w_nc*t(E_child))/Σw_nc`로 한 번 완충한다. 실제 자식이 없으면 해당 부모 감쇠를 임의로 추가하지 않는다. 다른 부모/형제의 E를 전역 평균하지 않는다. 확정된 각 노드 Q는 자기 `t(E_self)` 한 번 적용, 자기 damage에만 `c_self` (§7). 서로 다른 F/Q 계정이므로 동일 몫을 두 번 차감하지 않는다.

### 30.5 Q 변환·cap·미세 피해

`Q_raw_i=G(localF_i)`를 노드별 한 번 산출. `Q_path_i<=Q_raw_i`. 측별 합이 상한보다 크면 `scale=min(1,Q_sideCap/ΣQ_path_i)`로 비례 제한, 합이 0이면 발행 0. `Q_i=Q_path_i*scale`. 원인 자체의 발행 하한 Q=1은 기존 게임 정책으로 유지하되, 이미 발행한 원인의 **양수 하류 Q<1**은 무조건 절단하지 않는다. 실제 fixed-point 손상 등 표현 가능한 몫에 사용하고 표현되지 못하는 미세량은 원장상 미사용/정산 정책을 따른다. 올림 피해나 잔액 재분배 금지. 정확한 영속 최소 정밀도는 1/256 damage 단위이다.

예: 측별 F=100, E=0, 5블록 직렬, `F_i=[50,25,12.5,6.25,6.25]`, `G=[4.8,2.3,1.05,.425,.425]`, cap 전 Q 합=9.0. 이 예는 별도 노드별 Q>=1 절단을 적용하지 않은 값이다. 전체 원인/측별 cap, 실제 material 반응 및 commit은 별도 적용한다.

### 30.6 회계

```text
F_event = F_sideA + F_sideB
F_side = assignedF + contactDampedF + internalDampedF + discardedF + unresolvedF
Q_raw = sum(G(assignedF_i))
Q_raw = parentElasticDiscountQ + afterParentQ + explicitlyDiscardedQ
Q_groupCap = allocatedQ + unallocatedQ
Q_i = Q_absorbed + Q_active
Q_active = Q_direct + Q_deformReserve + Q_stress + residualUnusedQ
Q_deformReserve = Q_blocked_applied + deformUnusedQ
Q_allocated = consumedQ + nonWorldAbsorbedQ + unusedQ + boundedReservedQ
```

모든 합계는 유한·비음수·회계층별 독립 검증, 작은 부동소수 허용오차는 실제 수치 오차 근거를 명시한다. 원장 합계에 rawDamage를 Q로 더하지 않는다. 차단 변형·Stress는 이미 예약한 원래 Q만 소비한다. 상대 contact gain, 자기 damage factor가 원인 F/Q를 늘리지 않는다. source/point/region/owner별 중복 방지. 기존 receipt와 정합성을 유지한다.

### 30.7 변형 연결

`F_i` 및 봉인 `Q_i` 불변. §7의 사건 직전 T/손상 및 K(D)를 사용하고 이동 실패 시 동일 예약만 사용한다. 방향 불확실/미확인 차단에서 추가 F/Q 발행 금지. 파괴/이동/응력/저장 모두 같은 원인 원장의 일부다.

## 31. 능력 기반 개발 게이트

| Gate | 선행 조건 | 완료 근거 |
|---|---|---|
| CAP-NCB | 허가·ABI·실제 플랫폼 | 실제 Native 데이터와 원본 동작 보존 |
| CAP-IMPACT | CAP-NCB | §6 성분 분리/원인 식별 수치 및 장면 시험 |
| CAP-F-FIRST | CAP-IMPACT 또는 독립 검증된 외부 source | §21/30 실제 면·방향·원장 |
| CAP-MATERIAL | 등록/정의 캐시 | H/T/D/E/CSV/Copycats+ 테스트 |
| CAP-COMMIT/STATE | 원장·material | 실제 World/Plot 적용/저장/복구 |
| CAP-STRESS | 원장/target/commit | S2 예약·전파·합류·재시작 |
| CAP-DEFORM | 방향/commit/예약/lineage | 실제 이동·실패·복구 |
| CAP-LINEAGE | Sable 실제 lifecycle | 정확한 상태 이전 |
| CAP-VIS/EXT/PERF | 관련 기존 기능 | 실제 해당 버전 테스트 |
| CAP-RELEASE | 모든 적용 gate | 실제 빌드/Actions/인게임 및 배포 권한 |

CAP-NCB/CAP-IMPACT가 충돌 공급부 교체 완료의 선행 조건이다. API가 없으면 미완료를 숨기거나 다른 추정 경로를 추가하지 않는다. 기존 월드 상태·외부 source 처리와 분리한다. 0.7.x 진입은 §27의 핵심 충돌 장면과 기존 회귀 성공에 따른다.

## 32. 정책 확정·개발값·실증 필요 구분

**확정 방향:** NCB 기반 단일 source, 기존 물성/원장/피해/저장 유지, 독립 충돌·지지/마찰 분리, 폐기된 추정 승인기 제거, 원래 일정 보존.

**유지할 개발값:** §7/23/30의 H/T/D/E 및 F/Q·Stress·변형 설정. 이 값은 현실 물리 상수가 아니며 새 F의 실제 피해 규모가 달라질 경우 근거를 얻어 사용자 승인 후 조정한다.

**실증 필요:** 허가된 Native ABI와 정확한 배포 artifact의 대응, 모든 물리 step의 coverage, 실제 solver에서 충격/지지·bias 성분의 추출 방법 및 동시점 point matching, 다중 접촉 source attribution, substep dt에 따른 F의 밸런스, Android ARM 포함 플랫폼 로딩. 이 항목을 새로운 고정 물리 수치나 완료 기록으로 대체하지 않는다. 개발자는 이 한정된 source 과제를 먼저 해결하고 기존 하류 기능을 전면 개편하지 않는다.

## 33. 통합 추적 체크리스트

- [ ] Native 정보 공급/성분 분리와 실제 유일 source ID 검증.
- [ ] 원본 solver·콜백·ABI·수명주기 보존.
- [ ] 접지 Plot 피격, 바닥→벽, 벽→바닥, 정지·미끄럼, 회전 충돌 시험.
- [ ] 넓은 면/정확한 owner-local target/부분 복원/교차 F/회계.
- [ ] 기존 H/T/D/E·CSV·Copycats+·손상/Stress/변형/파괴/저장·lineage 보존.
- [ ] 대체된 승인 코드/설정/테스트/현행 문서 정리, 실제 경로 단일화.
- [ ] 최신 소스와 Gradle/JUnit/Actions 정적 계약 및 전체 ZIP 대조.
- [ ] 실제 빌드·인게임·지원 플랫폼 결과와 미검증 항목 분리.

## 34. 기능 보존 및 소스 정리 감사

충돌 수집·원인 판정·F 산출의 변경 외에는 기존 실제 기능을 유지한다. 불필요해진 승인 모듈에 대한 의존성(예: 방향 자료형이나 상한)은 동일 역할의 작은 공통 타입/상수로 이동할 수 있다. 단순 참조가 남아 있다는 이유로 폐기된 승인기를 계속 실행하지 않는다. 기존 geometry는 접촉/target/이동 검사 용도에 한정한다. 기존 특수 callback의 실제 효과는 보존한다. 상한·receipt·저장 포맷·상태 이동을 변경할 때만 migration/회귀 근거를 요구한다. 새 코드는 source에 필요한 최소 구성으로 제한한다. 불필요해진 코드·설정·시험 항목의 삭제 내역은 릴리스 검증 보고서에만 기록한다.

## 35. 모든 릴리스 적용 검증 매트릭스

| 단계 | 검증 |
|---|---|
| 입력 | 정확한 고정 API/ABI, 실제 Native 자료, owner/시간/단위 |
| 원인 | 정지·접선·신규 법선·회전·복합 접촉, 원인 중복 없음 |
| 배분 | 실제 면/점·양측 cap·방향·F/Q/탄성·미세 손상 |
| 계획 | 물성 정의/실제 재질 revision, Stress/Move 예약 |
| 적용 | loaded/권한/불괴/BE/CAS, 실제 readback·드롭 |
| 영속 | stale/lineage/split/재시작/rollback, 동일 Credit/ApplyId |
| 배포 | 정확한 전체 source, Java 21 타입 및 import/API, Gradle/JUnit 목록/개수, Actions, 인게임 |

기능을 측정하는 시험을 실제 새 알고리즘에 맞게 유지한다. 동일 결과가 필요한 물성·안전·회계 시험의 단언을 임의 수정하지 않는다. 모든 JUnit 수는 실제 최종 테스트 선언과 실행 구성을 근거로 산정하며 예전 버전의 테스트 숫자를 상수로 상속하지 않는다.

## 36. Copycats+ 호환 — PDD 공통 MaterialSnapshot 및 DVT 재사용

### 36.1 범위와 확정 사항

- `[USER_CONFIRMED]` PDD 0.6.0부터 Copycats+ 호환을 구현한다. 덧씌운 재질의 H(경도), D(연성), E(탄성)를 사용하고, T(파괴 임계치)는 카피캣 종류 및 실제 설치 형상의 비율로 보정한다. Q-stress·단일 원장 기능을 보존한다.
- `[NORMATIVE]` PDD가 변경하는 대상은 실제 카피캣의 BlockState/BE/owner-local 위치다. 덧씌운 재질은 **물성의 참조 정의**이며 별도의 설치 블록이나 충격 타깃이 아니다. Sable의 질량·Collider·solver·원본 callback과 Copycats+ 자체 동작은 변경하지 않는다.
- `[NORMATIVE]` Copycats+는 선택적 호환 모드다. 미설치 시 PDD 단독 및 기존 Create/Aeronautics/Sable 구성이 정상 로드되어야 한다. DVT는 PDD 엔진을 재사용하며 별도 충돌 훅, 손상 저장소, 재질 해석기 또는 중복 Credit를 만들지 않는다.
- `[API_EVIDENCE]` 검증 대상 `copycats-3.0.11+mc.1.21.1-neoforge.jar`; SHA-256 `eab9c71e0cc133c38f1063fc9c892599207240a1f0559ce1e3ecddc4ad7aa759`; modId `copycats`; NeoForge ≥21.1.200, Create ≥6.0.8, Minecraft 1.21.1. 분석은 실제 클래스 파일 상속·메서드 descriptor·바이트코드·NBT·JSON을 읽은 정적 결과다. 신규 NCB 통합 후의 실제 컴파일·게임 호환성은 별도 시험한다.

### 36.2 실제 저장·조회 경로 및 API 증거

카피캣을 우클릭하여 재질을 덧씌우면 `useItemOn()`이 `getAcceptedBlockState()`로 허용 여부를 확인하고, 재질 `BlockState`와 소비 `ItemStack`을 BE의 `setMaterial()`·`setConsumedItem()`으로 저장한다. 다중 재질은 `getPropertyFromInteraction()`과 `partExists()`로 슬롯을 선택한다. `BlockEntityUtils.redraw()`는 서버 `setChanged()` 및 `sendBlockUpdated()` 경로를 갖는다. 클라이언트 렌더링은 저장된 재질을 모델 데이터로 사용한다. 덧씌운 재질은 실제 카피캣 BlockState를 대체하지 않는다.

패키지 `com.copycatsplus.copycats.foundation.copycat` (다중 재질 관련 클래스는 하위 `multistate`):

| 클래스/인터페이스 | 실제 공개 메서드와 반환형 | PDD 용도 |
|---|---|---|
| `ICopycatBlockEntity` | `getMaterial(): BlockState`, `hasCustomMaterial(): boolean`, `getConsumedItem(): ItemStack` | 단일 재질 읽기, 기본 재질 구분; 소비 아이템은 드롭 계약 확인에만 사용 |
| `IMultiStateCopycatBlockEntity extends ICopycatBlockEntity` | `getMaterialItemStorage(): MaterialItemStorage` | 복수 슬롯 저장소 조회 |
| `MaterialItemStorage` | `getMaterialMap(): Map<String, BlockState>` | 슬롯→재질 복사본 조회 |
| `MaterialItemStorage` | `getMaterialItem(String): MaterialItem` | 내부 `computeIfAbsent()`로 변경 가능; read-only 조회에는 사용 금지 |
| `IMultiStateCopycatBlock` | `storageProperties(): Set<String>`, `partExists(BlockState,String): boolean` | 정의된 슬롯 중 실제 존재하는 부분만 선택 |
| `IMultiStateCopycatBlock` | `defaultProperty(): String`, `vectorScale(BlockState): Vec3i`, `getVectorFromProperty(BlockState,String): Vec3i` | 기본 슬롯, 분할 격자 및 부분 위치 확인(형상 부피 자체를 보증하지 않음) |
| `ICopycatBlock` | `getMaterial(BlockGetter,BlockPos): BlockState` (static) | 단일 재질 접근 경로, owner 검증 후 사용 |
| `IMultiStateCopycatBlock` | `getMaterial(BlockGetter,BlockPos,String): BlockState` (static) | 슬롯 재질 접근 경로; 안전한 map 읽기를 우선 |

- `CCCopycatBlockEntity`는 `ICopycatBlockEntity`를 구현하고, `MultiStateCopycatBlockEntity`는 `IMultiStateCopycatBlockEntity`를 구현한다. 축·유체관 등 기능성 BE도 공통 인터페이스를 구현한다. 구체 장식용 BE 클래스 하나만 검사하면 기능성 카피캣이 누락된다.
- 다중 재질 `getMaterial()`은 실제로 **defaultProperty 한 슬롯만 반환**한다. 다중 재질 분기를 먼저 수행하며, 기본 슬롯 하나만 조회하는 단일 재질 분기로 보내지 않는다.
- 단일 NBT: `Material`, `Item`, `EnableCT`. 다중 NBT: `material_data` → 슬롯별 `material`, `consumedItem`, `enableCT`. 재질 조회에는 인터페이스를 사용하고 NBT는 검증된 이동·복구·영속화에 활용한다. 네트워크/클라이언트 렌더 캐시는 서버 물성의 권위 있는 원천이 아니다.
- `getAcceptedBlockState()`는 BlockItem을 검사하며 Copycat 재귀, 허용/금지 태그, BE 및 형상 등에 제한을 둔다. 임의로 해당 제한을 우회하거나 덧씌울 수 없는 원본 재질을 강제 적용하지 않는다.

### 36.3 실제 소유 공간과 스냅샷 경계

`STATIC_WORLD`는 검증된 `ServerLevel`의 실제 BlockState/BE, `PLOT`은 기존 Plot owner fence 및 owner-local 접근 경로로 조회한다. Sable 2.0.6에서 확인한 `ServerSubLevel.getPlot()` → `LevelPlot.getEmbeddedLevelAccessor()` → `EmbeddedPlotLevelAccessor.getBlockEntity(BlockPos)` / `getBlockState(BlockPos)`는 입력에 Plot 중심을 더해 실제 Level을 조회한다. 회전된 외부 세계 좌표 또는 이미 중심을 더한 저장 좌표를 다시 전달하지 않는다. `NeoForgePlotGateway`, `PlotKeyCodec`, `PlotOwnerFence`의 검증된 위치/UUID/incarnation 경로를 공유한다. 읽기·쓰기 모두 loaded/owner/epoch/heatmap/split 안전 계약을 유지한다.

같은 카피캣 BlockState에 서로 다른 덧씌운 재질이 존재하므로 정의별 fingerprint만으로 재질을 확정하지 않는다. 기존 정의별 registry는 유지하되, **검증된 실제 TargetKey 기준 불변 유효 재질 스냅샷**을 서버 단계에서 확정하는 얇은 adapter를 둔다. 실제 API 이름·콜백 시점은 해당 개발 SHA에서 확인한다.

```text
approved target/owner + bounded F graph candidate discovery (incl. neighbors)
  -> server-safe capture: actual BlockState + BE + active slot material states + shape + revision
  -> same generation definition lookup (H/T/D/E), shape + optional DVT modifier
  -> immutable owner-local effective material snapshots for every participating node
  -> F-first / parent-specific E / own E / capped Q / DamageModel / Q-stress
  -> validate same snapshot, target, owner epoch, BE and protections before mutation
```

E가 F전파 및 부모 Q 감쇠에 사용되므로 실제 재질 조회를 DamageModel 직전에만 수행해서는 안 된다. 해당 노드의 E가 최초 소비되는 시점 전에 결과를 확정한다. 직접 및 응력 이웃·DVT 외부 원인은 동일 객체의 같은 세대 스냅샷을 사용한다. 물리 콜백 또는 비서버 스레드는 BE/Level을 읽거나 변경하지 않는다. 대상 수·깊이·시한은 기존 bounded 플래너 정책을 따른다. 로드되지 않은 청크를 강제로 로드하지 않는다.

### 36.4 수치 모델 및 형상 계수

단일 재질의 원본 정의 값 `H_m∈[0,255]`, `D_m,E_m∈[0,100]`, `T_m∈[1,1024]`를 사용한다. 형상 계수 `k∈(0,1]`는 카피캣 종류·설치 상태·정책으로 결정한다. `H_c=H_m`, `D_c=D_m`, `E_c=E_m`, `T_c=clamp(round(T_m*k),1,1024)`. DVT 미활성 상태에서 H/D/E를 k와 곱하지 않는다. 파괴 우선, D/K, 탄성 1회, F/Q 회계 등 기존 규범은 동일하다.

`[DERIVED][DEV_POLICY]` 개발용 계수(사용자 승인된 물리 상수 아님): 형상 계수는 별도 PDD profile에 저장하고 변경 시 policy revision을 올린다. 고정 형상·수정 상태를 구분한다. 다른 모드의 점유/질량 JSON을 T로 오인하지 않는다.

| 카피캣 종류/상태 | 기본 k 또는 계산 규칙 | 검증할 상태 |
|---|---|---|
| Block | 1.0 | 단일 완전 블록 |
| Slab | 0.5 (단일), 1.0 (double) | 상/하·모든 축, 두 부분 혼합 |
| Stairs / Vertical Stairs | 기본 0.75; 다른 코너 형상은 검증된 점유 형상 비율 | inner/outer/straight, 방향 |
| Byte | 실제 존재 슬롯 수 / 8 | 1~8개, 혼합 재질 |
| Layer | layers / 8 | 1~8층, 모든 방향 |
| Beam / Vertical Step | 점유 형상 비율 | 축/크기 |
| Board / Box / Catwalk / Half Panel / Byte Panel | 중복 제외한 실제 설치 면적×두께의 전체 블록 대비 점유 비율 | 면 수, 모서리·겹침, 부분 제거 |
| Pane / Flat Pane | 0.25 초기 profile 후보; 연결 상태의 점유율 검증 후 확정 | 연결 없음/교차/수평 |
| Slope / Vertical Slope | 0.5 초기 profile 후보 | 회전, 실제 형상 |
| Slice / Vertical Slice / Corner Slice / Slope Layer / Half Layer 계열 | 실제 층 수·점유 형상에 비례, 최대 1.0 | 여러 기울기/부분/겹침 |
| Door / Trapdoor / Fence / Wall / Gate / Ladder / Button / Pressure Plate / Pipe / Shaft / Cogwheel 등 | 실제 검증 가능한 서버 형상 또는 명시 profile의 k | 개폐/연결/기계 작동, BE 보존 |
| Ghost Block 및 non-solid 상태 | 기존 물리 충돌 부적격 처리; k=0을 T=1의 충돌 타깃으로 승격하지 않음 | 비접촉, 외부 사건은 별도 승인 정책 |

일반 형상 비율은 검증된 `VoxelShape`의 AABB **합집합** 점유 체적을 1블록 기준으로 계산하는 PDD 게임 정책 후보이며, 교차 AABB를 단순 합산하지 않는다. 다중 슬롯은 실제 부분의 비겹침 체적/정책 비중으로 나눈다. 렌더링 모델, outline/collision shape, Sable 물리 volume이 항상 동일하다고 가정하지 않는다. 정확한 부피를 검증하기 어려운 형상은 명시 profile을 확인·검증하고, 미확인/누락된 형상이나 슬롯은 기존 안전한 원인 잔액으로 보류·거절한다. 잘못된 재질로 Q를 소비하거나 임의로 k=1을 적용하지 않는다. 계수 override는 finite, 양수, 최대 1, 결정론 및 동일 profile revision 검사를 충족해야 한다.

**복수 재질:** 실제 활성 슬롯 i에 비음수 점유 비중 `w_i`를 부여한다. `Σw_i=k≤1`, `k>0`, `p_i=w_i/k`, `Σp_i=1`. `H_c=round(Σp_i H_i)`, `D_c=round(Σp_i D_i)`, `E_c=round(Σp_i E_i)`, `T_c=clamp(round(Σw_i T_i),1,1024)`. 각 합산 후 최종 한 번만 반올림한다. 비활성 슬롯, 겹침, 기본값 중복, NaN/Infinity, 잘못된 재질 map 및 재귀 Copycat 재질을 거절한다. 기본 재질이 정상적으로 표시된 활성 슬롯은 Create의 `COPYCAT_BASE`에 해당하는 등록 물성(정상 기본 profile)을 사용한다. BE 누락/조회 실패와 정상 미설정은 구분한다. 원본 재질의 특수/불괴/BE/권한 상태를 카피캣에 무조건 복제하지 않는다. 실제 타깃의 보호 veto를 항상 존중하고 특수 재질의 처리 여부는 검증된 정책에 따른다.

| T1024 실제 CSV 기준 재질 | H | D | E | 원본 T | k=.5 T |
|---|---:|---:|---:|---:|---:|
| `minecraft:obsidian` | 239 | 0 | 0 | 986 | 493 |
| `minecraft:iron_block` | 112 | 70 | 35 | 546 | 273 |
| `minecraft:oak_planks` | 59 | 35 | 25 | 265 | 133 |
| `minecraft:glass` | 14 | 3 | 8 | 7 | 4 |

철/참나무 판자 각각 0.5인 double slab: H=86, D=53, E=30, T=406. 흑요석 Byte 1개: H=239, D=0, E=0, T=123. H/D/E는 재질 특성이고 T만 형상에 따라 감소한다. 전체 카피캣 좌표당 한 손상 상태/파괴 판정으로 처리한다. 부분별 파괴 및 별도 부분 손상 원장은 이 설계의 필수 목표가 아니다. 승인 없이 후속 버전 기능으로 추가하지 않는다.

`[API_EVIDENCE]` Copycats+ 3.0.11은 `data/copycats/physics_block_properties/`에 23개 Sable JSON을 포함한다. Beam/Byte `volume=.5`, Board/Pane/Catwalk `volume=.25`, Layer `volume=.125..1.0`, Half Panel `volume=0` 등은 예시다. 이는 Sable 물리 속성, PDD T의 근거가 아니다. PDD가 이 파일이나 Sable 물성/질량을 덮어쓰지 않는다.

### 36.5 캐시·revision·커밋과 상태 보존

1. 기존 정적 `MaterialRegistry.Snapshot`은 definition/state별 재질 표로 유지한다. owner-local 활성 슬롯·정확한 BlockState 및 shape, policy revision, generation으로 유효 물성 lookup을 결정한다. 매 충돌마다 레시피 추론, 전체 블록 조회 또는 NBT 직렬화를 하지 않는다. 읽기 전용 map을 불변 복사하고 기존 per-tick budget을 적용한다.
2. 블록의 **정체성/생성 세대**와 **재질 revision/CAS**를 분리한다. 재질 교체만으로 실제 같은 카피캣의 damage/remainder/deformation/보강 기록이 stale로 삭제될 수 있는 단일 fingerprint 변경 설계는 금지한다. 대신 계획에 정렬된 활성 슬롯의 canonical 재질 BlockState, 형상/BlockState, material generation 및 policy revision 스냅샷을 포함하고 서버 직전 재대조한다. 실제 교체는 기존 identity 규칙으로 새 블록을 구분한다. UI/CT만 바뀌는 설정은 물성 revision에 불필요하게 포함하지 않는다.
3. 재질 제거/교체, 부분 추가/제거, 회전/변형, unload/reload, Plot lineage, 데이터팩·정책 reload에서 관련 스냅샷만 무효화한다. 슬롯/형상 변경 후 현재 누적 손상은 보존한다. 재질 교체 또는 리로드만으로 즉시 파괴하지 않고 다음 승인된 피해 사건에서 새 T를 판정한다. 과거 피해를 비율 재조정해 회복시키지 않는다.
4. 계획 중 재질/형상/revision이 달라지면 기존 ApplyId를 유지한 채 동일 Credit 내 허용된 재계획 또는 명시 unused/abort 처리한다. 이미 지출한 F/Q를 새 재질에 재발행하지 않는다. 재계획 시 E/F 경로까지 재정합하지 못한다면 안전하게 거절한다. 동기화 실패를 기본 재질로 숨기지 않는다.
5. `ICopycatBlock.onRemove()`는 `getConsumedItem()`→`Block.popResource()` 경로, 다중 재질 `onRemove()`는 `getAllConsumedItems()`→`popResource()` 경로를 갖는다. 기존 World/Plot mutation 및 vanilla/Copycats+ 드롭 계약에서 한 번만 집행한다. PDD가 재질 아이템이나 카피캣 드롭을 추가 생성하지 않는다. 원본 callback/loot/기계 동작을 테스트로 보존한다.
6. BE 보호는 전역 해제하지 않는다. 일반 장식 카피캣의 안전한 BE 상태·drop 경로를 확인해 명시 allow policy를 적용하고, 기능성 축/관/톱니/문 등은 기존 기계 보호·연결·멀티블록·owner lifecycle 검사 및 안전한 경로가 증명되는 경우만 변경한다. 확인 실패는 veto이며 거짓 성공 금지. 카피캣 손상 조회와 안전한 실제 파괴의 승인 여부를 분리한다.
7. 실제 변형 및 이동에서는 기존 원자적 MoveIntent/복구 저널 계약에 실제 BlockState, BE NBT(모든 재질/소비 아이템/기계 데이터), sparse 손상, 보강, owner identity 및 material revision을 포함한다. 이동·split·합체 과정에서 원본 `onRemove` 드롭 등 이전 부작용이 발생하지 않도록 검증한다. 검증되지 않은 BE 이동을 강행하지 않는다. 이미 적용된 상태를 crash 복구에서 재파괴·재드롭하지 않는다.

### 36.6 선택적 의존성 및 개발 범위

Copycats+ JAR을 공식 릴리스 또는 제공된 해시 일치 JAR로 확보하고 대상 네임스페이스/시그니처/실제 caller를 다시 확인한다. NeoForge modId 확인 이후에만 Copycats+ 타입을 참조하는 별도 adapter를 로드한다. 공통 진입점·기본 클래스의 필드/메서드 서명 및 Mixin이 미설치 모드의 클래스를 강제 링크하지 않도록 격리한다. 기존 Gradle 설정 위에서 필요한 compileOnly/테스트 런타임 의존성 및 버전 호환성을 검증한다. Copycats+ JAR을 PDD JAR에 번들하거나 필수 runtime 의존성으로 강제하지 않는다. 라이선스·재배포 계약은 유지한다. 공개 API의 실제 서명은 정적 확인했지만 최종 의존성 해석과 게임 로딩은 사용자 검증 대상으로 구분한다. 기능이 없거나 지원되지 않는 정확한 버전은 명시적으로 보고하고 silent fallback으로 실제 물성 호환을 완료 처리하지 않는다.

### 36.7 DVT 및 고글 연결

`DVT 1.0 Fracture`는 실제 카피캣 파괴 후 기존 PDD/Sable 분리 결과를 재사용한다. `DVT 2.0 Big Bang`의 기관 폭발·폭발 생존 대상과 투사체 원인 adapter도 같은 물성을 소비한다. `DVT 3.0 Reinforce`는 원본 재질 definition이 아닌 검증된 실제 카피캣 instance에 동적 보강 상태를 저장한다. 보강은 tier별 **insert(대체) 방식**으로 단순 누적 add를 사용하지 않는다. H/D/E 보강값은 기존 DVT 정책에 따라 유효 물성에 적용하고, T 보강은 보강된 full-material 기준값에 k를 적용하여 형상 비율을 유지한다(보강 수치/최고 tier는 DVT 정책 승인 대상). 고글에 원본 또는 복합 재질, 기본/유효 H/T/D/E, 형상 k, 현재 피해·잔여 T·보강 tier를 실제 owner의 서버 권위 정보로 표시한다. 서버에 없는 재질을 고글이 추정하지 않는다.

### 36.8 게이트와 시험 — 기존 기능 필수, 후속 누적 회귀

| 게이트 | 최소 합격 조건 / 신규 순수 테스트 |
|---|---|
| `G-CC-01` | Copycats+ 미설치/설치 각각 로딩, JAR 버전/서명 및 classpath; 단일 재질 getMaterial, 정상 기본값, null/unloaded/unsupported 구별 |
| `G-CC-02` | Slab single/double 모든 축, Byte 1~8, Layer 1~8, Board/혼합 활성 슬롯, 누락 슬롯 제외, 비겹침 weight 및 k 경계; H/D/E 원본, 예시 T 정확 일치; NaN/범위/재귀 거절 |
| `G-CC-03` | 같은 카피캣 BlockState에 다른 재질의 World/Plot 물성 차이, owner local 좌표/중심 offset/회전, 이웃 E의 실제 재질 F/Q 정합, 기존 non-copycat 회귀 |
| `G-CC-04` | 교체/제거/부분 변경/정책 reload 후 손상·remainder 보존, stale material plan veto, 실제 블록 교체와 구분, Q 재발행 0 |
| `G-CC-05` | 장식 카피캣 실제 파괴·소비 재질 drop 1회, 기능성 BE/claim·unbreakable veto, 원본 callback·Sable lifecycle·owner fence 보존, 이동 시 NBT 보존 또는 명시적 veto |
| `G-CC-06` | F/Q 원장, 합류·순환·부모 E·자기 E·예약 Q 회귀 및 캐시 세대, bounded slot/노드 접근, null/예외/동시 변경, 로그와 actual commit readback 정합 |
| `G-CC-LINEAGE` (0.6.1) | split/merge/reassembly에서 실제 카피캣 BE/재질·damage/보강·owner CAS 이전, 고아 상태 격리 |
| `G-CC-MOVE` (0.7.x 심층 회귀) | World/Plot의 회전·이동·충돌/BE/기계 이동 및 rollback, 중복 소비 아이템 드롭 없음 |
| `G-CC-EXT/VIS/PERF` (0.8.x~1.0.0) | 외부 원인, 시각 동기화, 대형 부하·재시작·미설치 회귀, 기존 release gates 모두 사용 |

두 세션의 회귀 증거: A=정적 World의 흑요석 단일/반블록, 철·나무 double slab, Layer, 재질 교체 및 파괴/드롭; B=동일 구성 Plot↔World·Plot↔Plot 충돌, 재질 차이 E 전파 및 BFS 합류, HeatMap hold/split 보호, save/reload. 구조화 로그는 실제 owner·pos·state/material ids/active slots·k·H/T/D/E·generation·피해 전후/revision·거절 사유·Credit/ApplyId를 예산 안에서 출력한다. 실제 Gradle/JUnit/Actions/인게임 결과는 사용자가 제출한 근거로만 기록한다.

### 36.9 출처

Copycats+ 3.0.11 JAR 및 원본 CSV, [공식 리포지토리](https://github.com/copycats-plus/copycats), [Notion API 분석](https://app.notion.com/p/41bb4bca68bd81868e6ae432cd60fe9b). Notion은 자료 참조만 한다. 현재 문서와 일치하는 물성/소유자/저장 규약을 적용한다.

## 37. 버전별 실행 계획 — 구현·검증·인계

### 37.1 공통 원칙

최신 main을 고정하고 §16의 소스·JAR·Gradle·테스트·Apply 계약을 확인한다. 실제 실행이 필요한 검증은 사용자가 수행한다. 선행 기능을 생략하지 않고 변경 범위의 회귀를 누적한다. 아래 표는 **현행 설계의 기능 배치**이며 이전 출시판의 성공 여부 또는 구형 알고리즘을 재구현하라는 의미가 아니다.

### 37.2 선행 기능의 현행 계약

| 개발 단계 | 유지/구현해야 할 기능 |
|---|---|
| 0.1.x–0.2.x | 실제 소유 공간, 원본 콜백·물리 lifecycle 보존, 검증된 관측/target 경계 |
| 0.3.x | 원인별 충격 입력 및 Credit, World/Plot 실제 타깃, 방향과 유한 예산. 현행 §3–6 NCB 경로로 통일 |
| 0.4.0 | H/T1024/D/E, 정적 정의 캐시/CSV/추론, F-first, fixed damage 및 희소 상태 |
| 0.4.1 | 실제 World commit, 보호·불괴·BE, ApplyId, 최소 저장/복구, 드롭 |
| 0.5.0 | World/Plot 희소 상태·WAL/shard/receipt/dirty batch/migration, 자기 탄성 |
| 0.5.1 | 실제 Plot commit, owner/HeatMap/mass/collider/lifecycle, split 보호 |
| 0.5.2–0.5.x | K(D) 격자 변형/차단 예약/파괴 우선, 이동 transaction 및 복구 |
| 0.6.0 | bounded Q-stress, Copycats+ 호환, 실제 공통 material snapshot |
| 0.6.1 | lineage 및 기존 기능 안정화, NCB 충돌 공급·성분·F 산출 전면 교체 |

### 37.3 0.6.0 — Q-stress 및 Copycats+ 유지

실제 `StressPropagation`/`StressRuntime`/`StressReservationJournal` 및 `CopycatMaterial`/`TargetMaterials`를 재사용한다. §8/24.5/36의 모든 기능, 실제 재질 E가 최초 F/Q 계획 전에 사용되는 순서, owner/재질 revision·저장·드롭/BE 안전 계약을 유지한다. G-STRESS/G-CC-01~06 및 전체 물성/commit 회귀. 신규 source의 영향을 받는 타입/호출부만 수정한다.

### 37.4 0.6.1 — 근본 교체 및 안정화 (현행 최우선)

| 작업 | 구체적 결과 | 종료 검증 |
|---|---|---|
| A. Native 공급 가능성 확보 | 허가/ABI/실제 배포 대응, solver hook 및 PRE/POST 대응, 실제 step/point/impulse/블록/owner | NCB-ABI/OBS/UNITS |
| B. 단일 충격 성분 추출 | §6의 실제 물리 성분 및 원인 identity, Native/Java coverage 및 배치 집계 | NCB-IMPACT/COVER/DEDUP/FAIL |
| C. 실제 하류 연결 | 원인 F seal → 양측 cap → 기존 target/면/F propagation/Q → 실제 damage/Stress/commit | G-TARGET/F-SURFACE/F-CROSS/F-LEDGER/DAMAGE/COMMIT |
| D. 기존 상태·수명 유지 | owner/lineage/Copycats+/기존 schema, S2 및 변형 예약/저장/복구 | G-STRESS/SPLIT/CC/RECOVERY/DEFORM |
| E. 잉여 코드 정리 | 대체된 추정 입력·승인·재무장 전용 함수/설정/테스트 제거, 공통 코드 보존, 단일 실제 경로 | 전체 참조 감사/테스트 동기화/정적 계약 |
| F. 사용자 검증 | 전체 ZIP/Apply, 실제 compileJava/compileTestJava/JUnit/build/Actions, 최대 두 인게임 세션 | §27, §31 CAP-NCB 및 CAP-IMPACT 포함 전체 활성 gate |

A/B는 기존 Java 알고리즘의 예외를 추가하는 방식으로 우회할 수 없다. NCB 자체의 실제 구현이 가능하고 검증됐을 때 C/E를 수행한다. source attribution의 단일 알고리즘이 확정되기 전 상수/증명 규약을 무한 추가하지 않는다. 두 핵심 문제 및 정지/미끄럼·회전 회귀가 성공하면 0.7.x에 진입한다. 성능/변형 품질을 위한 다음 버전의 심층 개선까지 이번 단계에서 무한 확대하지 않는다. 기존 lineage의 정확한 old/new owner 및 block state 대응·이전·재시작은 유지한다. 신규 기능을 로그만으로 대체하지 않는다.

### 37.5 0.7.0 — World 변형 심층 회귀·품질 개선

기존 K(D), T_before, 파괴 우선, verified direction, 1~2축 1칸, 역순 vacate 및 동일 Credit 예약 Q를 유지한다. World MoveIntent의 pre-image/destination CAS/BE/sparse/owner 이동·rollback, 카피캣 재질·소비 아이템·보강, 기계 보호, 중복 drop 방지 및 batch cap 시험. 고/저 D, 방향 tie, 목적지 차단, 교차 이동, 다중 유입, 데이터팩, crash/restart를 검증한다. 새 이동 물리 엔진을 도입하지 않는다.

### 37.6 0.7.1 — Plot 변형·회전·기계 연결 심층 회귀

동일 MovePlan을 실제 Plot owner-local 접근자에 적용한다. 90° 및 일반 회전, 대형 구조물, split/merge, mass/collider/HeatMap, glue/BE/기계 데이터 이전과 실제 shape/slot mapping, 재시작을 시험한다. 기능성 BE의 안전 허용/거부를 검증한다. ghost 상태·재질 유실·drop·중복 Q 방지.

### 37.7 0.8.0 — 균열·시각화·동기화

서버 damage/remainder/T와 시각 fade 분리, dirty delta/owner-local/epoch/client tracking/reconnect, Copycats 외관 및 재질 변경, DVT 고글 기반 재사용. 2-client/차원 이동/owner packet/재질 변경/표시 fade 회귀.

### 37.8 0.8.1 — 폭발·투사체·엔티티 등 외부 사건

원본 Minecraft/모드 이벤트를 보존하는 adapter, parentCause 및 유일 원인, 실제 생존 타깃/재질/게임 예산, 방향성 충격/원장 및 안전 커밋. 외부 source 계수는 실제 API/게임 밸런스 근거 후 확정. 일반 및 카피캣 대상, projectile, 폭발/물리 연쇄, 동일 사건 중복 방지, 기존 보호·drop 회귀.

### 37.9 0.9.0 — 대형 서버 성능

10~15명 PvP, 대형 혼합 재질 함선, 복합 충돌의 실제 측정. Native observer/ABI/Java queue/접촉면·material/F/Q/Stress/commit/저널/visual 구간별 P50/P95/P99·CPU/heap/RSS/alloc/queue/TTL. 반복 전수 스캔 금지. 기존 최적화 모드와 실제 callback 계약·메모리 누수·owner unload/reload·split을 시험하고 확인된 병목만 개선한다.

### 37.10 0.9.1 RC — 통합 회귀 및 강제 종료 검수

모든 활성 gate, 실제 모드 조합, NCB 지원 플랫폼과 ABI, Copycats+ 설치/미설치, 원본 callback, 손상/변형/Stress/lineage/외부 원인/시각, 정책·저장 migration 및 강제 종료/복구. 실제 데이터 불일치·원장·receipt·drop의 원인을 수정하고 전체 ZIP 재배포. 미검증 기능을 RC 성공으로 표시하지 않는다.

### 37.11 1.0.0 — 공개 릴리스 및 DVT 계승

전체 기능·실제 테스트·지원 플랫폼/버전·설정·schema/설치 문서·소스 ZIP/JAR/검증 보고서 정합. Native 사용 및 배포 권한 확인. DVT 1.0 Fracture는 PDD 파괴·분리·저장 및 공통 물성 승계, DVT 2.0 Big Bang과 DVT 3.0 Reinforce는 §12/25/36.7의 source/modifier를 추가한다. PDD 피해 엔진을 복제하지 않는다.

### 37.12 설계 승인과 개발 완료의 구분

이 설계서의 파일 생성은 Native 확장, 원인 성분 분리, 실제 Gradle/JUnit/Actions/인게임의 완료 근거가 아니다. 다음 개발에서 A/B를 실제 확인하고 C~F를 진행한다. 원래 완료된 하류 기능을 보존하면서 소스 공급부의 문제를 제거하고, 핵심 0.6.1 시험을 통과하면 0.7.x로 진행한다.

---

**문서 끝 — IDS 1.0.19 단일 현행 규범.**
