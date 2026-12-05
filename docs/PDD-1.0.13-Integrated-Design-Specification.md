# PDD 통합 설계서 1.0.13

**Physical Destruction and Deforming — 전 릴리스 공통 설계 규범 / 0.6.2 운동량 기반 단일 피해 경로**

> 개정일: 2026-12-05 (KST). 이 문서는 사용자가 첨부한 IDS 1.0.12를 계승하고, 실제 0.6.2-buildFix의 소스 및 기존 IDS 1.0.20의 변경 사항을 통합한 **1.0.13** 개정본이다. 문서 버전은 사용자의 요청에 따라 1.0.12 다음 번호로 정리하며 모드 버전은 0.6.2 그대로다. 1.0.20의 번호를 새로운 모드 버전으로 해석하지 않는다. 과거 승인/재무장/실행 모드는 현행 규범에서 제거한다. 사용자가 확정한 물성·F-first·변형·응력·저장·Copycats+·후속 기능 목표는 유지한다.

| 기준 | 값 |
|---|---|
| 직접 부모 문서 | `PDD-1.0.12-Integrated-Design-Specification.md` |
| 부모 문서 SHA-256 | `dfede4eaf35f4837ed9f35f5f76db042ad3f69808bfa27026f5c96ed91986a31` |
| 최신 main 분석 기준 | `9b784f3b5adb193d3b18f7582ebf642ddee30f70` (실패한 Manual Build의 SHA) |
| 소스 기준 | `PDD-0.6.2-buildfix-FULL-SOURCE.zip` (main 대비 JUnit 파일 1개 변경) |
| ZIP SHA-256 | `edbac8cba4371f15d34b5b47474d8a388dbbca653638d8b7b4f79774e19a7949` |
| 현행 참고 문서 | `docs/PDD-1.0.20-Integrated-Design-Specification.md` (0.6.2 원본 규약) |
| 검증 범위 | 소스 및 문서 대조; 실제 Gradle/JUnit/인게임 미실행 |
| 목표 | PDD 1.0.0 및 DVT Fracture / Big Bang / Reinforce |

## 개정 규칙 및 효력

- **[NORMATIVE]** 본문과 부록 A~D의 유지 규범, `PDD-RELEASE-VERIFICATION-RULES.md`를 현행 계약으로 읽는다. 개정 이전 1.0.12 이하의 상충 규칙은 소급 적용하지 않는다. 본 문서가 이전 승인기를 다시 구현하라는 뜻은 아니다.
- **[SRC]** 기준 소스에서 확인한 구현. **[DESIGN]** 목표/필수 불변식. **[DEV_POLICY]** 조정 가능한 개발 수치. **[UNVERIFIED]** 실제 API 의미 또는 동작의 실증이 필요한 항목. **[HISTORICAL]** 폐기·과거 분석용 정보. 소스 존재, 테스트 선언, 실제 테스트 결과, 인게임 결과를 혼동하지 않는다.
- 사용자 명시 요구 > 승인된 현행 설계 > 실제 의존 JAR/API 제약 > 구현 및 검증 증거 순으로 판단한다. 코드 불일치 자체를 기능 목표 삭제의 근거로 쓰지 않는다.
- 이번 문서 개정은 코드 수정이 아니다. 기존 1.0.20을 대체 등록할 경우 §38의 파일명 검사를 함께 확인해야 한다. 물리/저장 알고리즘 revision 문자열을 문서 번호와 맞추기 위해 임의로 변경하지 않는다.

### 1.0.12 → 1.0.13 변경 대응표

| 과거 설계 | 현행 규칙 |
|---|---|
| LEGACY/SHADOW/EXPERIMENTAL 선택 | 단일 MomentumRuntimeBridge, 승인 모드 없음 |
| PRE 연속 이력으로 분리·접근 증명 | 실제 동일 solver 호출 전후 운동량 측정; 위치 복원은 별도 |
| DCRT/IPC/Region rearm, Pair당 승인 슬롯 | 폐기; 현행 계측·형상·NNLS 작업 상한 적용 |
| Native force scalar 대표값으로 F 발행 | 폐기; J 추정 / 실제 dt로 F 후보 계산 |
| 최초 승인 + 정확히 다음 1프레임 peak | 연속 양수 patch 측정의 최대값, 명시적 0/완전 부재에서 봉인 |
| signed closing ≥0.15, 분리 거리 0.25 | 각각 impulse-induced speed 하한, witness 대응 허용차로 의미 변경; 물리 상수 아님 |
| 구 1/32 gap, Plot당 정밀 승인 5 Pair | 현행 신규 피해 승인 조건 아님; 위치 bin 1/32는 별개의 공간 분류 |
| Stress S1 및 S2 parcel | 신규 예약 S1+S2+ROOT_BOUNDARY; 기존 예약의 정책 유지 |
| 하류 Q<1 절단 | 원천 Q<1만 미발행; 양수 하류 Q 보존, fixed point에서 처리 |
| 기존 H/T/D/E 및 저장/커밋 | 보존; Stress v7 확장, 기존 reader 유지 |

### 전체 작동 경로

```text
Sable 원본 physicsTick(dt) — 정확히 1회
  PRE snapshot -> 원본 solver -> POST snapshot
  + 원본 Native 15-double 위치/법선 및 기존 callback 관측
  -> same-capture / owner / mass-origin 검증
  -> 제한된 국소 형상 복원, 접촉 patch 구성
  -> 동적 body 연결 성분별 운동량 NNLS (normal J 추정)
  -> J/dt 및 impulse-induced speed -> 연속 peak 단일 봉인
  -> 실제 owner-local 접촉면 / 재질 / 방향 검증 및 부분 예약
  -> GameImpactCredit + ContactCreditLedger(Source.MOMENTUM)
  -> F-first, 경로별 E, block G(F), 측별/group cap
  -> DamageModel (직접 60 / 변형 예약 15 / Stress 25)
  -> World/Plot offer -> 서버 안전 단계의 CAS / Stress graph 봉인
  -> 실제 손상·변형·파괴 -> readback / receipt / journal / lineage
```

쉽게 말하면, Sable이 물체를 움직인 전후를 비교해 얼마나 운동량이 바뀌었는지 측정한다. 충돌 위치 자료는 그 변화를 어느 접촉면에 배정할지 알려준다. Native가 보고한 힘 숫자를 그대로 피해로 주지 않으므로 지속 접촉 승인기의 잘못된 잠금에 의존하지 않는다. 다만 운동량 변화에는 충돌 외의 힘도 섞일 수 있으므로 정확한 충격의 역산이 항상 가능한 것은 아니다.

## 0. 정의와 개발 목표
World와 Sable Plot의 실제 충돌에 대해 손상, 변형, 파괴, 내부 응력을 적용하는 게임 모드다. 기존 승인/재무장 상태가 접지 Plot과 별도의 충돌면에 피해 지급을 막아서는 안 된다. Sable, Create 원본 물리 및 콜백 동작을 보존한다.

**목표와 비목표 [NORMATIVE]**: World–Plot 및 Plot–Plot 실제 대상의 양측 피해, 누적 손상, 연성 기반 격자 이동, 파괴, 내부 응력, 희소 저장과 복구, 균열 표시 및 외부 피해 확장을 최종 PDD 1.0.0의 목표로 유지한다. Sable의 CCD·반발·solver·split·mass/collider 갱신을 PDD가 다시 수행하지 않는다. 특수 callback의 null 의미, 호출 순서/횟수/반환/예외를 보존한다. DVT는 별도 물리 엔진이 아닌 공통 손상·원장·재료·커밋 계층의 확장이다.

## 1. 단위와 입력
JDK 21, Minecraft 1.21.1, NeoForge 21.1.228, Sable 2.0.6 / Companion 1.6.0, Create 6.0.10, Aeronautics 1.3.2. 실제 pipeline step 인수 dt, 동일 solver 호출의 전후 강체 질량, COM, 선속도, 각속도와 관성텐서를 읽는다. Native 기록은 형상 위치/법선이며 F 원천이 아니다. 원본 호출은 한 번만 수행한다.

### 1.1 API 및 의미의 경계

| 호출 또는 자료 | 역할 | 제한 |
|---|---|---|
| `PhysicsPipeline.physicsTick(double)` | 실제 solver 호출 및 dt | `SableStepSnapshotMixin`의 WrapOperation에서 원본 1회 |
| `PhysicsPipeline.readPose(sub,new Pose3d(sub.logicalPose()))` | Native의 현재 pose를 복사 | POST의 ordinary logicalPose는 아직 갱신 전일 수 있음 |
| `getPhysicsHandle`, `getLinearVelocity(Vector3d)`, `getAngularVelocity(Vector3d)` | 강체의 속도 읽기 | raw 속도 단위/좌표계 실게임 교정 필요 |
| `getMassTracker`, `getMass`, `getCenterOfMass`, `getInertiaTensor` | 질량, COM, 관성 읽기 | mass/origin/scale/local inertia가 변하면 동일 body로 차분 금지 |
| `Rapier3D.clearCollisions(long)` | 기존 효과 배열 | 원본 소비 중 1회 관측; 별도 drain 금지 |
| `ServerSubLevel.getPlot()` 및 embedded accessor | 실제 owner-local 블록 접근 | 외부 world 좌표와 storage 좌표 혼용 금지 |

[API_EVIDENCE 이력] 1.0.12의 Sable 2.0.6 바이트코드 조사에서 `dt=0.05/substepsPerTick`이 확인됐으나 현행은 실제 호출 인수 자체를 사용한다. 15-double ABI: [0,1] body ID (-1 정적 World 후보), [2] force event scalar, [3..5]/[6..8] 양측 local normal, [9..11]/[12..14] 양측 local point. pinned Rust 분석상 동일 event scalar가 점마다 복제되고 0.1 미만 필터 및 100 record 상한이 존재한다. 이를 per-point impulse 또는 전수 접촉으로 해석하지 않는다. Sable Companion 등의 Jar-in-Jar가 Java compileClasspath에 자동 포함된다고 가정하지 않는다. 구체 API 의미는 실제 대상 JAR과 실행 증거로 구분한다.

## 2. 소유권과 시간
`ContactBatchStamp`, UUID, runtime ID, generation, dimension, actual server/level identity를 확인한다. native gameTime과 serverTick은 별개다. 삭제, 재생성, 질량/관성/로컬 원점 변경 구간은 그대로 동일 body로 처리하지 않는다.

실제 타깃은 `(dimension, WORLD 또는 stable Plot UUID, owner generation, owner-local BlockPos, fingerprint)`로 식별한다. `runtimeId`만 영구 키로 사용하지 않는다. `ContactBatchStamp`의 sameCapture/current 여부를 시간·scene 검증에 사용하지만 legacy Native의 solver substep 번호를 새로 얻는 것은 아니다. 월드의 같은 XYZ와 Plot의 같은 XYZ는 별개다. `sameBody`는 UUID/runtimeId, scale, rotationPoint, mass, local COM, local inertia 일치를 확인한다. owner lifecycle binding이 stale/orphaned/변경 중이면 지급 대상에서 제외한다.

## 3. 운동 측정
`MomentumStepCapture`, `SableStepSnapshotMixin`의 PRE_STEP/POST_STEP에서 실제 readPose/velocity/mass를 읽는다. queued forces 이후와 solver 이후의 차이를 사용한다. 불완전한 샘플과 실제 0은 다르다.

### 3.1 캡처 수명과 한도 [SRC]

`MomentumStepCapture.before/after`는 같은 step sequence와 실제 dt로 immutable `Frame`/`Interval`을 구성한다. `SableFrameCapture.onPre/onPost`의 외곽 pose 이력은 geometry 보조용이며 운동량 측정 시점을 대신하지 않는다. 원본 solver 호출은 관측 예외 처리 바깥에 있다. 몸체 최대 4096/캡처, interval queue 512, `captured/ dropped/errors` 계수 중 실제 summary는 `steps/dropped/errors`를 출력한다. 무효 handle, mass, 중복 ID, queue 포화, 누락은 0 운동량으로 해석하지 않는다. 물리 단계에는 월드 변경·파일 IO·레시피 탐색을 추가하지 않는다. 각 서버 틱에서 drain하고 live scene을 검사한다.

## 4. 접촉 위치 공급
`NativeCollisionTelemetry`와 원본 특수 블록 callback을 관측한다. Native force scalar는 게임 피해 예산에 사용하지 않는다. 기존 배열 100개 제한은 여전히 존재한다. 누락된 위치는 현재 실제 충돌 형상 후보에서 보완한다.

Native cap은 누락 위치의 가능성을 뜻한다. 기록을 강제로 분리/재무장시키거나 원시 힘을 보충하지 않는다. callback의 abs velocity, 반환 collision response는 충격량이 아니다. callback이 `removeCollision`인 경우 복원 후보에서 제외한다. 원본 특수 callback의 양측 실제 블록 단서는 읽기 전용으로 재사용한다.

## 5. 국소 접촉 복원
`MomentumContactRecovery`는 Plot bounds, loaded owner-local collision shape, PRE/POST 사이 제한된 보간과 SAT를 사용한다. 최대 셀 4096, SAT 8192, witness 256, 작업 32768. 정당한 target을 확인하지 못하면 미지급. 원본 manifold의 완전한 복제나 고속 연속 충돌의 정확한 복원을 주장하지 않는다.

### 5.1 대응 및 복원 [SRC]

`MomentumContactMath.locate`는 PRE/POST 양측 witness 간 차이 벡터의 선형 sweep에서 최소 거리의 t∈[0,1]을 구해 위치를 연결한다. 거리 ≤0.25, 양측 유효 법선의 내적 <0을 사용한다(과거 -0.98 일괄 승인 조건이 아님). 별도 downstream 방향 검증은 유지한다. 이 방식은 실제 manifold 시각을 찾아낸 것이 아니다.

`MomentumContactRecovery`: 변화가 있으나 관측 patch가 없거나 Native cap에 걸린 body 및 유효 callback을 대상으로, loaded Plot bounds 내 실제 collision boxes를 읽는다. 후보 탐색 pose 샘플은 0/.5/1, 셀쌍 SAT 샘플은 0/.25/.5/.75/1. ShapeRevision 변경 셀은 제외하고 셀쌍/복원 witness 중복을 제거한다. OBB 분리축 검사와 support point 거리 제한을 통과한 위치를 scalar=0, 음수 poll ID의 복원 record로 제공한다. 형상 복원은 F 원천이 아니다. 미로드 셀을 air로 단정하거나 강제 chunk load하지 않는다. 예산 초과는 `recoveryExhausted`이며 전수 탐색 완료로 간주하지 않는다.

`LocalKey`는 canonical pair/owner generation, 양측 local normal 성분 ×1024의 반올림과 normal·point ×32의 평면 bin으로 묶는다. 동일 witness 중복은 좌표·법선으로 제거하고 평균 위치/단위 법선을 사용한다. 1/32는 위치 분류이며 과거 재접촉 gap 승인 조건이 아니다. 평면 bin의 서로 떨어진 면이 합쳐지거나 회전 중 bin이 갈릴 위험은 인게임 검증 대상이다.

## 6. 충격량 추정
Δp=m(v_post−v_pre), ΔL=I_postω_post−I_preω_pre. 접촉면의 단위 법선과 COM 기준 모멘트암을 열벡터로 구성하여 `MomentumImpactSolver`의 비음수 최소제곱으로 두 body의 동일 접촉에 대해 하나의 J를 추정한다. 다중 접촉에서 측정 운동량을 각 점에 복제하지 않는다. 외력 제거항은 독립적으로 측정 가능한 경우에만 사용해야 한다. 현재 런타임은 0으로 두며 정확한 외력/조인트 분리가 미확정이다. 순운동량 변화의 역문제는 해가 유일하지 않을 수 있고 압축 상쇄나 마찰을 완전히 복구하지 못한다.

### 6.1 수학적 모델 [SRC / DEV_POLICY]

각 body i에 대해 `b_i = [m_i(v_post−v_pre)−excludedLinear, (I_post ω_post−I_pre ω_pre−excludedAngular)/L0]`. 접촉 patch k의 법선 n은 B→A 방향의 단위 벡터다. A행은 `[n, (p−COM_A,pre)×n/L0]`, 동적 B행은 `[-n, (p−COM_B,pre)×(-n)/L0]`; 정적 World에는 동적 행을 생성하지 않는다. 모든 patch 열을 묶어 `min ||A J−b||², J≥0`를 푼다. 고정 PRE COM 모멘트암은 근사다. 분리된 동적 body 연결 성분마다 풀어 관계없는 접촉의 실패가 다른 성분을 전부 거절하지 않도록 한다.

| 설정 | 기준 소스 |
|---|---:|
| torqueLength L0 | 1 |
| residualTolerance | 0.05 |
| convergenceTolerance | 1e-8 |
| maxSweeps | 256 |
| maxPatches / dynamic bodies per component | 128 / 256 |

결정론적 순환 좌표 하강: `J_k=max(0,J_k+A_k·r/||A_k||²)`, residual `r=b−AJ`. projected gradient/KKT로 수렴 판정, 잔차를 최종 재계산, Gram-Schmidt로 rank 진단. 비수렴 성분은 미지급. **rank 부족 또는 residual mismatch는 현재 구현에서 ambiguous 계수이며 그 자체로 지급을 차단하지 않는다**. 수렴한 추정은 실제 피해 경로로 진행할 수 있으므로 정확한 impulse임을 주장하면 안 된다. 독립적으로 확보한 제외항만 빼는 것이 설계 목표지만 현재 런타임은 둘 다 0이다.

[UNVERIFIED] 마찰의 접선 impulse, 추진기/조인트·지속 지지, 상쇄 압축 및 관측 누락은 같은 순운동량을 만들 수 있다. 임의의 NNLS 해를 유일한 실제 접촉별 J라고 부르지 않는다. Sable 원본 변경 없이 현재 Java 자료로 가능한 추정 경로를 제공하는 것이 목적이다.

## 7. F 변환
J/dt를 게임 F 후보로 사용, 상한 40,000,000. 0.15의 impulse-induced speed 하한과 0.25 위치 대응 허용차는 기존 개발 기본값을 재사용한 미검증 값이지 물리 상수가 아니다. 실제 Native force 단위 및 신규 모델의 게임 피해 규모는 인게임 교정 대상이다.

실제 변환은 `j≥0`, `invNormalMass>0`, `dt>0` 및 finite를 검사한 뒤 `j × invNormalMass < 0.15`이면 0, 아니면 `F=min(40,000,000,j/dt)`다. invNormalMass는 양측 동적 body의 검증된 역유효질량 합(정적 World 기여 0)이며 COM·관성에 의한 회전 항을 포함한다. 이후 source candidate Q<1은 0으로 처리한다. 예: 질량 2, Δv=4, 단일 법선 및 모멘트암 0이면 J=8, dt=.025일 때 F=320, 기본 Q=31.8, 양측 각 15.9(분배 전). 이는 가상 수치이고 실제 인게임 단위 교정 결과가 아니다.

## 8. 연속 계측과 중복 방지
`MomentumPeakWindow`: 같은 접촉 패치의 연속 측정은 peak 하나로 정산한다. 실제 0 또는 완전한 부재와 누락은 구분한다. 세션/scene/patch, 순서 및 원장 고유 ID를 사용한다. 폐기된 충돌 승인기, 과거 분리 증명, 재무장, 모드 전환을 호출하지 않는다.

### 8.1 실제 peak 수명 [SRC]

- patch별 연속 양수 측정 중 최대 F 및 해당 시점 geometry/history를 보존한다. 고정 2-frame 창이 아니다. 새로 측정한 F가 더 크면 pending을 갱신한다.
- 동일 step 입력 재전달은 무출력; 충돌하는 동일 step 입력은 오류. `complete`인 interval의 patch 부재 또는 명시적 0은 기존 peak 봉인, incomplete 부재는 보류한다. 누락·건너뛴 step을 `hadMissingObservation`으로 기록한다.
- 실제 bridge는 미측정 pending의 모든 동적 body에 대해 선속도/각속도 차이가 매우 작음(제곱 ≤1e-18)을 확인하면 0을 넣는다. 이는 접촉별 impulse=0의 정확한 증명이 아니라 현행 근사 정책이며 상쇄 충돌 검증이 필요하다. `forceSettings.candidate(f)<1` 또한 측정 결과를 0으로 정규화한다.
- pending 최고 측정 시점이 서버 tick 기준 1보다 오래되면 dispatch하지 않는다. MAX_ACTIVE=4096, scene 유휴 600 tick 후 폐기, session 종료/예외 시 미봉인 peak 폐기. 누락을 근거로 지연 Credit을 합성하지 않는다.
- **[UNVERIFIED]** 매우 오래 지속되는 양수 patch, 포화/속도 상쇄, bin 분할/합쳐짐으로 과소·과대 지급될 가능성을 검증해야 한다. 과거 episode/재무장 FSM으로 복구하지 않는다.

## 9. F/Q 발행
`GameImpactCredit`은 순수 예산 및 소유자/타깃 데이터만 담당한다. G(F)=0.1×max(0,min(F,40,000,000)−2), 기본 최대 Q 3,999,999.8. 원천 Q<1은 미발행. 양측 50:50, 불명확한 측 몫을 반대측에 이전하지 않는다. `pdd.momentum.forceEnter/forceFloor/forceGain/maxGroupQ`는 게임 수치이며 기본값 유지.

`Settings.provisional()=(forceEnter=2,forceFloor=2,forceGain=.1,maxGroupQ=3,999,999.8)`; `candidate(f)=0` if nonfinite or f<forceEnter, else `min(maxGroupQ,forceGain×max(0,min(f,MAX_GAME_F)−forceFloor))`. `forceGain∈[0,1]`; 기타 설정은 유한 비음수. 원천 Q≥1, unique id>0, tick≥0에서 Budget. `episodeGeneration`이라는 잔존 필드명은 새 cause sequence이지 구 episode 상태기계가 아니다. 원천 group cap과 실제 block issuedQ는 구별한다. 양측 미검증 몫을 다른 측으로 이전하지 않는다.

## 10. 대상 확인
`OwnerResolver`, `SableConsumerTargets`, `OwnerLocalTargetCandidates`는 owner-local 위치, 실제 shape, fingerprint, loaded 여부를 확인한다. 미확정 target을 임의로 생성하지 않는다. 타깃 검증은 피해 위치 안전성이지 최초 충돌 증명이 아니다.

실제 block 접근 전에 owner, 현재 상태, fingerprint, loaded, shape 및 재질을 확인한다. Native 위치의 양측 correspondence와 실제 mutation target의 안전성은 별개다. 타깃 없음/모호함은 임의의 인접 Plot/블록으로 교체하지 않는다. 동일 위치의 여러 유효 seed/경로는 중복 제거한다. 방향의 불확실성과 타깃의 불확실성을 같은 거절 조건으로 혼용하지 않는다.

## 11. 접촉면 분산
`SableContactRegions`, `BilateralContactSurface`, `ContactFacePatch`: 여러 면의 실제 형상 대응을 계산, 확인된 부분과 미확정 영역을 구분한다. Native force의 동일/차이를 이유로 접촉면을 분리하지 않는다. 미확정 영역은 reserved로 원장에 남기고 꼭짓점에 몰아주지 않는다. 정밀 면적/회전 복원은 형상 예산과 실제 자료에 제한된다.

확인된 면의 직접 seed와 상대 재질 E 후보를 구성한다. 부분 복원에서는 확인된 seed와 미확인 면적에 해당하는 예약 몫을 분리하며 미확인 몫을 꼭짓점 seed에 집중시키지 않는다. 상대 E가 유일하거나 확인된 후보 전체가 같은 E일 때만 해당 접촉 감쇠를 적용한다. 실제 geometry 예산이나 상대 E가 불완전한 몫은 unresolved/unused로 정산한다. 넓은 접촉면, 비스듬한 면, 복수 재질, 회전, 분리된 면을 별도 회귀한다.

## 12. 힘 전파
`ForcePropagation`의 기존 F-first 알고리즘과 F 보존 원장 유지. 측별 32768 노드 상한. 기존 방향별 70:30, 접촉 감쇠 및 F 경로 정책 유지. 유효한 양수 하류 Q는 1 미만이라는 이유로 다시 절단하지 않는다. 소수 손상은 기존 fixed-point 정책으로 처리한다.

상세 계층별 F/Q 규칙은 부록 A. 원천 Q≥1과 하류 Q>0은 별개다. 원천 예산은 반분하되 블록 Q를 먼저 균분하지 않는다. 하류 G(F_i)의 양수가 1 미만이어도 cap 정산에 포함한다. `MIN_PROPAGATED_F=1`, `MIN_REMAINING_F=1/256`은 F의 제한이며 Q<1 절단이 아니다. 고정 깊이 대신 finite node cap과 최소 전파량을 사용한다.

## 13. 교차 소유자
`VerifiedContactGraph`는 실제 접촉 기록과 현재 target을 검증한 secondary 관계에만 사용한다. 자체 양수 예산 또는 열린 peak가 있는 pair는 secondary 목록에서 제외한다. 전파된 F를 새 충돌 예산으로 만들지 않는다. 동일 capture stamp가 아닌 위치는 transport 근거로 쓰지 않는다.

같은 stamp의 검증된 secondary만 사용하며 열린 peak 또는 자체 양수 측정이 있는 pair를 제외한다. 현행 후보 목록 최대 128, cross depth 4 / edges 128 / owners 8. 교차 owner는 실제 receiving target 및 압축/방향 검증을 거치고 기존 F만 이전한다. 원래 두 owner로의 순환 재진입 금지. Stress는 owner-local이며 교차 F 전파와 별개다. 교차 전달의 실제 인게임 성공은 미검증이다.

## 14. 물성
기존 물성 CSV 및 MaterialRegistry, MaterialProperties, TargetMaterials의 H/T/D/E와 unbreakable 계약을 보존한다. 물성의 추론/override/태그/등록 순서는 실제 기존 소스와 리소스가 권위 있다. 새 충돌 모델을 맞추기 위해 물성 수치를 바꾸지 않는다.

부록 B의 물성 원칙 및 범위를 승계한다. 물성 파일 경로, 속성별 우선순위, 불괴/보호, generation snapshot, 아이템 H/D/E와 블록 H/T/D/E의 분리를 유지한다. 물성 표의 좌표별 damage 저장 금지. 실제 소스/리소스와 달라지는 세부 후보 계수는 검증하거나 명시적인 변경 승인을 받는다.

## 15. Copycats+
실제 재질 조회와 owner-local NBT/재질 revision을 보존한다. 조회 불가 시 재질을 임의로 꾸며내지 않는다. 저장과 대상 검증의 실제 호환 경로를 유지한다.

부록 C에 1.0.12의 Copycats+ 상세 API/형상 모델/검증 게이트를 보존한다. 카피캣의 실제 BlockState/BE가 변경 대상이며 덧씌운 재질은 H/T/D/E 참조 정의다. 물성 lookup은 owner-local 및 active slot/revision 기반이며 조회 실패를 정상 기본재질로 위장하지 않는다. 선택 의존성, 재질 교체 후 damage 유지, 중복 drop 금지 및 안전한 NBT 이전을 유지한다.

## 16. DamageModel
기존 direct 60%, plastic 15%, stress 25%. 경도/탄성/연성 계산은 기존 DamageModel과 테스트의 수치를 유지한다. 기본 settings (.08,1.5,.15,1.5,2.6,1), opposing-contact F alpha .4. 흡수/미사용/소수 누적 및 파괴 기준을 변경하지 않는다.

부록 B의 계산식 참조. H/T/D/E는 각각 별개 속성. 자기 E 완충 1회 후 직접/예약/응력 분리, 자기 최종 손상 보정만 별도. 소수 상태는 damage 0..1024 및 remainder 0..255. 연성은 직접 피해 감쇠가 아니라 이동 후보 결정이다. 변형 실패 추가 Q는 동일 Credit의 예약에서만 소비한다.

## 17. 원장
`ContactCreditLedger`는 Source.MOMENTUM과 실제 봉인 Budget을 받아 F/Q를 분배한다. 가짜 승인 Decision이나 후속 승인기를 사용하지 않는다. 원천/양측/노드별 배정, 미사용, 감쇠, 미해결량을 보존한다.

원장의 핵심은 `source cause -> one Budget -> one bounded F/Q grant -> distinct ApplyId/Receipt`. raw F, group candidate Q, 실제 issued Q, absorbed, unused, reserved, applied를 분리한다. 원천 cap 미발행분은 미래 피해 예산이 아니다. 동일 원인·블록의 합류는 한 번 계산한다. 저장 복구/재시도/Stress는 새 source Budget을 발행하지 않는다.

## 18. 방향과 변형
`TargetDirections`, `MovePlan`, `MoveRuntime`은 확인된 실제 접촉 법선과 전파 방향으로 움직임을 결정한다. 방향 충돌이나 대상 불확정인 경우 이동을 지불하지 않아도 유효한 직접 damage와 Q 정산은 별도로 유지한다. 차단 변형/저장 계약 유지.

파괴 우선; 사건 시작 직전 잔여 T와 실제 damage-equivalent로 연성 후보 결정. `K(D)=1−.75D/100`; 최대 2축, 각 축 1칸, 방향 검증 및 역순 이동, 기존 목적지/CAS/BE/owner/rollback 정책을 유지한다. 방향 UNKNOWN은 이동 권한이 아니다. 부록 B의 상세 변형 규칙을 적용한다.

## 19. World commit
WorldCommitService.offer에서 실제 기존 원장 및 대상 material로 intent 생성, 실제 서버 틱에서 readback과 상태/손상/파괴 처리. offer 성공은 파괴 성공을 의미하지 않는다.

서버 안전 단계: preflight -> PREPARED/필요한 영속 기록 -> 실제 변경 -> 재읽기 -> receipt 및 dirty state. loaded/fingerprint/불괴/BE/claim/목적지 검증. 원래 게임 드롭을 중복 생성하지 않는다. 강제 종료의 모든 부작용에 대해 ACID를 보장한다고 주장하지 않는다.

## 20. Plot commit
PlotCommitService.offer, lifecycle binding과 UUID/generation 확인, local target로 실제 mutation 실행. 다른 Plot이나 World의 동일 정수 좌표로 오지급하지 않는다.

Plot의 UUID/lifecycle binding, runtime ID, incarnation/generation, embedded/local coordinate 및 Sable HeatMap/질량/collider/split 보호를 재확인한다. 실제 readback을 통과해야 성공. 이동·합체·분리 시 상태 이전과 보호가 불명확하면 격리하고 다른 owner에 임의 귀속하지 않는다.

## 21. Stress 예약
확정 Q의 Stress 몫만 예약한다. 재진입과 재시도는 새 Q를 발행하지 않는다. 기존 예약 복구와 receipt idempotence 유지.

Q-stress는 F-first 후 이미 배정한 각 블록의 stress 몫이다. Stress는 충돌 J, F 또는 G(F)를 다시 계산하지 않는다. source/seed/material snapshot, ApplyId 및 reservation ID에 연결된 유한 금액만 이전한다. root 집합은 direct 피해의 원래 F 대상들에서 구성한다.

## 22. 연결된 root 영역
새 예약은 S1+S2+ROOT_BOUNDARY 정책. 검증된 연결 root들을 하나의 영역으로 처리하고 내부 면을 제외한 실제 경계 이웃에 합산 Q를 분배한다. 단절 root, stale/unavailable/denied와 경계 부재는 분리하여 정산한다. 한 번 소비된 Q를 재발행하지 않는다.

### 22.1 연결 영역과 정산 [SRC]

`StressPropagation.Session.distributeRootRegions()`는 준비된 root 중 유효한 양수 seed를 모아 같은 owner-local 6면의 연결을 탐색한다. 각 연결 성분 root Q를 합산하고 root 사이 내부 edge를 경계 목록에서 제거한다. root 방향이 서로 다르면 대표 방향을 null로 처리한다. 외부 edge에 양의 가중치가 전혀 없으면 해당 실제 외부 edge를 동일 가중치로 사용한다. 유효 외부 이웃 부재는 NO_NEIGHBOR, stale/denied/unavailable은 정책에 따라 분리 정산한다. 내부 root edge에 다시 지급하거나 단절 root의 Q를 임의로 합산하지 않는다. 이 규칙은 이전 root 재진입으로 Q가 대량 미사용되는 문제를 줄이는 목적이지만 실제 효과는 인게임 미확정이다.

예시: 서로 연결된 root의 Q=10,20,30이고 유효 외부 경계가 한 개면 첫 전달 60. 이는 새 Q 생성이 아니며 이후 이웃에서 기존 E 완충, 직접 소비, 후속 전파, unused를 정산한다. 다른 성분은 별도로 처리한다.

## 23. 파괴 전 graph 봉인
새 root-boundary 예약은 기존 제한된 snapshot/plan을 끝낸 후 direct origin을 해제한다. 파괴 전 읽기와 durable publication 및 CAS를 유지한다. 대형/미로드 graph는 기존 TTL/작업 상한에 의해 대기할 수 있다. 즉시 직접 피해의 무조건 보장은 아니다.

`StressRuntime`은 root 확장이 끝나지 않았거나 rootBoundary 예약의 계획이 아직 끝나지 않은 경우 snapshot을 보존하고 direct origin을 풀기 위한 publication을 진행하지 않는다. bounded graph 계획 및 durable seal/CAS 완료 이후 해제. 따라서 파괴 전에 연결을 읽어낼 수 있으나 대형 구조물·미로드·틱 작업량·TTL로 직접 피해가 늦어질 수 있다. direct origin hold, plan publication, receipt, abort/unused를 별도 상태로 기록하고 실제 손상 지연을 무시하지 않는다.

## 24. Stress 전파와 저장
기존 depth 4, maxNodes 128, tick work 512, minQ 1/256, TTL 1200 기본값. 새 예약 v7에 rootBoundary 플래그 저장; 이전 v1~v6 reader와 기존 예약 정책 유지. S2 parcel, 합류, 재진입 금지 및 receipt 보존.

기본 `Policy` 수치의 의미: 깊이 4, maxNodes 128(파생 처리), per-tick 512 작업, minQ=1/256(합류 후), TTL=1200 ticks. `MAX_ROOTS=2×32768`은 root 별도 상한. rootBoundary는 rootResponse 및 parcelMerge가 함께 참일 때 유효하다. 신규 예약은 v7(rootBoundary flag), 구 S2 v6/S1 v5/S0 v4 및 v1~v6 reader 호환을 보존한다. v7을 이전 writer/reader에서 읽는 하위 호환을 보장하지 않는다. 새 예약 정책은 기존 저널 예약의 정책을 소급 변경하지 않는다. 배치 합류, 이미 방문한 노드 재진입 방지, 늦은 도착/TTL 정산, receipt idempotence, 유효 이웃의 E 1회 적용을 유지한다.

## 25. Lineage
Plot 분할, 이동, 해체, owner generation 변경과 HeatMap/damage 상태 이전 계약 유지. 다른 owner의 과거 기록을 신규 owner의 충돌 근거로 쓰지 않는다.

현재 owner의 UUID/좌표/state와 lineage를 확인할 수 있는 경우에만 실제 동일 블록의 damage/remainder/deformation, 재질/BE 정보를 이동한다. 합체/분리/재조립에서 단순 위치 유사성이나 과거 runtime ID로 소유권을 추측하지 않는다. stale/orphaned 상태를 격리한다. 실제 Sable split, collider rebuild, HeatMap 해제/복구의 결과는 게임으로 검증한다.

## 26. 저장 복구
World/Plot 영속 damage, 고유 ApplyId, PREPARED/DEFERRED/receipt, 저널 CRC와 원본 recovery 기능을 보존한다. 이미 소비된 Q를 재발행하지 않는다. 신규 v7 기록을 옛 버전 writer로 읽을 수 있다고 주장하지 않는다.

희소 저장은 실제 변경된 위치의 상태만 관리한다. T1024, damage u16 + remainder u8, deformation u8 및 시각 상태를 구별한다. ApplyId와 source ID 수명은 독립. PREPARED는 부작용 가능성을 재대조하고, DEFERRED의 미영속 계획은 임의 복구하지 않는다. WAL/CRC/receipt, rollback 또는 quarantine을 보존한다. 신규 v7 월드를 구 버전으로 되돌리기 전 호환 검증 및 백업 필수.

## 27. 수치 안전
유한 입력, 양의 dt, 유효 질량 및 관성, 분모, 범위, 상한을 확인한다. 로그 비활성 여부가 기능을 바꾸지 않도록 한다. 잔차와 비유일성은 정보 부족의 표시이며 유일한 정확한 충격량 증명은 아니다.

극단값(0/음수/NaN/Infinity, 매우 큰 질량/속도, singular inertia, 0 dt, rank 부족, 중복 patch, overflow, 미로드, 동일 위치 다른 owner)을 검사한다. 계산의 유효성과 물리적 원인의 정확성은 별개다. source scalar를 진짜 impulse로 혼용하지 않고 F/Q 및 damage 단위를 분리한다. 로그 OFF와 ON에서 동일 기능/예산이어야 한다.

## 28. 실행 계약
`PhysicalDestroyDeform`의 단일 `MomentumRuntimeBridge` 연결만 실행한다. Native callback 횟수, 순서, 응답, 반환값 보존. 관측 queue는 bounded. 서버 스레드에서 target/commit을 처리한다. 원본 모드 원격 수정이나 Native 재배포는 없다.

정적 entrypoint는 `PhysicalDestroyDeform` → `new MomentumRuntimeBridge()` 하나다. `SableStepSnapshotMixin`의 원본 호출, 기존 Native 효과 관측, 특수 callback의 return/exception, server mutation 경계를 유지한다. observer 실패가 solver를 재호출하거나 결과를 변경하게 해서는 안 된다. Sable 자체를 패치·재배포하는 별도 Native backend는 이번 범위가 아니다.

## 29. 설정
충돌 승인 모드 및 재무장 스위치 없음. 게임 F/Q 수치 및 기존 material/stress 설정만 유지. JVM `-Dpdd.logs=native,contact,force,damage,stress,deform,commit -Dpdd.diagnostics.mode=DEBUG`.

`LogSelection.configured(String, Predicate<String>)`의 현행 정책: 명시 `pdd.logs`가 있으면 해당 값 우선, 쉼표 구분, 대소문자 무관, OFF는 전체 routine channel 비활성. null은 기존 legacy flag를 확인하고 없으면 빈 집합. force/stress를 자동 활성화하는 세 번째 boolean은 제거됐다. 채널 native/contact/force/damage/stress/deform/commit/copycat/lineage/storage/network/perf. all 및 off, 기존 pdd.rog.enabled 등 선택 legacy flags 유지. DEBUG는 진단 상세도이지 채널 자동 활성화가 아니다. 오류/START/SUMMARY/CREDIT 등 무조건 출력되는 별도 기록은 routine 채널 OFF와 구분한다. `pdd.momentum.*` 게임 수치는 문서 번호 변경 때문에 수정하지 않는다.

## 30. 진단
[PDD-MOMENTUM] START/SUMMARY/CREDIT, captured/dropped/errors, ambiguous/unavailable/unresolved/missingLocation/recoveredWitnesses/recoveryExhausted, F/Q/unused, 실제 commit와 Stress receipt를 대조한다. 측정치만 보고 실제 파괴 성공이라고 주장하지 않는다.

필수 대조: scene/owner/step/stamp, source 및 patch, 측정 성공/누락/포화/복원 한도, ambiguous/unresolved, F 및 side/group Q, actual targets, material generation/H/T/D/E, damage/blocked move/stress/commit, ApplyId/receipt, 경과 시간 및 heap. 현재 `[PDD-MOMENTUM] phase=SUMMARY`는 steps/dropped/errors/issued/unavailable/ambiguous/unresolved/missingLocation/recoveredWitnesses/recoveryExhausted를 출력한다. 개별 Δp/ΔL·rank/residual의 상세 로그가 모두 구현됐다고 주장하지 않는다. 필요한 진단이 없으면 후속 보강하고 기능 대체 금지.

## 31. 소스 정리
삭제된 승인 전용 소스, 테스트, 설정, 과거 버전별 검사 체인을 재도입하지 않는다. 기존 이름의 순수 geometry/원장/저장/진단 코드는 해당 실제 기능 때문에 남길 수 있다. 단순 이름 변경이 기능 제거를 의미하지 않는다.

과거 승인 전용 코드 및 테스트 목록은 `scripts/retired-classes.txt`, `scripts/retired-test-suites.txt`에 기록되어 있다. 과거 명칭이 남은 geometry/원장/저장/진단 클래스는 실제 현재 용도를 확인하여 보존한다. 정책 문서의 폐기 목록은 구현을 복원하는 지시가 아니다. 후속 버전은 1.0.13의 현행 계산 경로를 유지한다.

## 32. Gradle
Java 21, Wrapper/NeoForge/공식 Sable compileOnly 및 Companion test runtime 의존성 보존. `momentumQuietTest`, `momentumSourceCheck`, 일반 test/check에 실제 현재 테스트를 연결한다. 고정 옛 테스트 개수로 검증하지 않는다.

`build.gradle`: ModDevGradle 2.0.78, JUnit Jupiter 5.11.4, Gradle Wrapper 8.10.2, Sable common compileOnly/testImplementation, Companion common compileOnly/testRuntimeOnly, 기존 test compile/runtime classpath 유지. `test`는 `pdd.logs=contact,force,commit,stress,copycat`, `momentumQuietTest`는 off. `check`는 집중 테스트와 `momentumSourceCheck`를 연결한다. 일반 테스트/기존 callback 테스트를 삭제하거나 비활성화하지 않는다. 문서 파일명 변경 시 §38 참조.

## 33. JUnit
계산, 합류, 중복, 반발, 회전, 불완전 observation, peak, owner-local geometry, budget, 소수 Q, root boundary, v7 roundtrip 및 기존 안전/저장 회귀를 검증한다. 삭제된 알고리즘만 참조하는 테스트는 삭제, 남은 계약의 단언은 보존한다.

0.6.2-buildFix의 수정: `StabilizerLogStartupTest`의 구 `configured(raw,flag,boolean)` 3곳은 실제 2인수 API와 달라 `compileTestJava`에서 실패했다. 기존 세 테스트 메서드를 유지하고 마지막 검증을 기본 OFF, 명시 FORCE/STRESS, OFF 우선, legacy FORCE/STRESS로 변경했다. 원래 기능 코드 및 Gradle 설정은 변경하지 않았다. 800개 @Test 선언/129개 Java 테스트 파일은 인벤토리이며 실제 발견/통과 수가 아니다. 실제 오류 원인이 생산 코드 결함이라면 테스트 기대값을 조정해 숨기지 않는다.

## 34. 인게임 1차
정지·미끄럼→벽, 벽 접촉→바닥, 접지 Plot 피격, Plot-Plot 반발, 회전, 넓은 접촉면을 순서대로 시험한다. 각 장면 실제 로그와 블록 변화 대조. 바닥 지지에 무한 Q 없음, 독립 충돌 누락 없음, 동일 원천 중복 없음이 목표이다.

1차 시험에서는 정지 20초, 지속 압착/미끄럼, 벽→바닥, 바닥 접지 Plot에 다른 Plot 피격, 분리 후 재충돌, 순수 회전 및 넓은 면을 장면 ID로 구분한다. 같은 사건의 실제 블록 변화와 원장/peak/receipt를 비교한다. 고정 장면의 기준 결과는 테스트 환경·모드 버전·시각을 기록한다. 미관측 충돌을 정상 완료로 처리하지 않는다.

## 35. 인게임 2차
동시 다중 접촉/추진기/조인트, Plot 분할과 Copycat, Stress 전파와 직접 피해 순서, 저장 후 재접속, 반복 충돌, F/Q 회계 비교. 단위와 속도 바닥값을 검증한다. 미확인 오차를 해결한 것으로 간주하지 않는다.

2차 시험은 1차 결과의 원인 및 불확실성을 반영해 복합 압축, 추진/조인트, root-boundary 합류 및 direct hold, Copycat 단일/복합, World/Plot 변형, 분할, 저장/reload 및 재접속을 확인한다. 정산 합과 actual readback, 이동/파괴 중복, 장시간 성능·heap을 비교한다. 제출 로그: 원본 latest.log 및 장면 표시/실제 변화, 사용 모드 조합·설정, Actions 실패/성공 로그. 실측 없이 통과 선언 금지.

## 36. 실제 검증 및 배포
AI는 정적/수치 검토 및 ZIP 생성, 사용자는 `./gradlew clean test --no-daemon`, `./gradlew build --no-daemon`, Actions와 인게임. 프로젝트 루트, 필수 파일 및 CRC 확인. 최신 main과 원본 tree 차이를 밝힌다. 현재 산출물은 실증되지 않은 소스 재작업본이고 최신 main Apply 적합성도 미확정이다.

문서 작성 당시 이전 Actions는 `compileJava`, `processResources` 성공 후 `compileTestJava` 실패(3 오류), JUnit/JAR 미실행. 수정 ZIP의 실제 빌드·테스트·인게임은 별도 검증해야 한다. 최신 main 원격 수정 없음. AI의 정적 검토/ZIP과 사용자의 실제 실행 구분을 유지한다. 소스 ZIP 루트에서 `.github`, `.git`, `incoming`, `gradlew`, `gradlew.bat`, `gradle`는 Apply 보호 대상이다. ZIP은 전체 프로젝트 구조이며 현재 문서만 전달하는 요청에는 ZIP을 새로 만들지 않는다.

## 37. 남은 위험 및 완료 기준
외력·조인트 impulse 및 지속 지지력의 정확한 분리, 동시 압축의 null-space, native effect의 substep 미식별, 제한 복원의 누락, 접촉 크기/게임 F 단위 교정, 실게임 접지 피격/벽 충돌 및 성능 회귀는 실제 검증 또는 추가 데이터가 필요하다. 기존 Sable의 수치 부족 때문에 유일한 실제 충격을 복원할 수 없는 장면이 존재한다. 정확한 물리 해결은 모든 충돌에 대한 측정 가능한 추가 정보가 필요하다. 0.7.x 진입은 핵심 인게임 검증과 실제 빌드 성공 이후다. 이후 버전의 외부 충격·시각·DVT 연동 등은 별도 사용자 확정 개발 지시를 적용하며 이번에 임의 구현하거나 삭제하지 않는다.

### 37.1 후속 로드맵 [DESIGN, 아직 합격 아님]

부록 D 참조. 0.6.2는 운동량 추정/접촉면/Stress 전환의 실게임 안정화 단계다. 0.7.0 진입은 실제 Gradle/JUnit/Actions 및 핵심 인게임 합격 이후. 0.7.0 World 변형 회귀, 0.7.1 Plot 변형/기계·회전, 0.8.0 균열/동기화, 0.8.1 외부 피해, 0.9.0 성능, 0.9.1 RC, 1.0.0 및 DVT 계승을 유지한다. 미확인 기술을 확정 수치로 바꾸지 않는다.

## 38. 문서 교체 시 현재 소스와의 호환 주의

**[SRC]** 0.6.2의 `scripts/check-momentum-contract.py` 마지막 `current IDS` 검사는 `docs/PDD-1.0.20-Integrated-Design-Specification.md`의 존재를 하드코딩한다. 이 문서를 `docs/PDD-1.0.13-Integrated-Design-Specification.md`로 등록한 후 기존 1.0.20을 삭제하면 그대로는 `momentumSourceCheck`에서 실패할 수 있다. 사용자가 문서만 교체할 경우 해당 검사 경로를 1.0.13으로 동기화하거나, 검사 수정 전까지 기존 경로를 유지한다. `GameImpactCredit.POLICY_REVISION`, `ContactCreditLedger.ALGORITHM_REVISION`, `DamageModel.ALGORITHM_REVISION` 등의 기존 문자열은 실제 원장/저장 정책의 이력 식별자이므로 단순 문서 번호 변경으로 일괄 치환하지 않는다. 이번 산출물에서는 코드·Gradle·테스트·Actions를 변경하지 않는다.

## 부록 A. F-first 및 단일 원장 상세 계약

아래는 IDS 1.0.12 §30에서 계승한 downstream 수학을 현행 source와 맞춘 규칙이다. **source는 측정된 운동량 peak이며 구 신규 충격 승인기나 rearm 조건을 포함하지 않는다.**

### A.1 증거 및 측별 시작

`EventId=(serverRun,dimension,sourceKind,canonicalOwners,generations,episodeGeneration,policyRevision)`에 봉인된 운동량 peak의 `F_event≥0`을 1회만 저장한다. **F는 J/dt에서 얻은 게임 강도**다. 15-double의 scalar는 피해 원천에서 제외한다. 소유자별 budget `F_side=A/B share=0.5 F_event`. 한 owner만 검증됐다고 다른 측의 상한을 가져오지 않는다. 실제 owner-local 검증을 통과한 bilateral patch 실제 표면 블록만 최초 seed이며 다중 seed에는 동일한 초기 F를 나눈다. 미확정으로 예약된 seed 몫을 검증 seed에 재분배하지 않는다. 상대측 material E가 정확히 확인되거나 가능한 상대 후보 전체가 동일 E일 때만 `t_c(E)`를 적용한다. 후보 누락·혼합 E·미확정 재질이면 해당 몫은 `unresolvedF`. 같은 확정 상대 후보의 중복 coverage는 정규화/중복 제거한다. 복원 patch는 독립 F 승인 근거가 아니다. 타깃 owner/local XYZ 및 generation이 중복되는 seed는 합치고 fingerprint 충돌은 reject.

### A.2 그래프, 방문, 방향

- 같은 owner-local 공간에서 face-adjacent(6면) 실제 유효 블록만 탐색한다. 정적 World(-1)과 Plot, Plot↔Plot은 **절대 정수 좌표 직접 결합 금지**.
- Plan은 각 노드가 한 depth에 처음 확정되는 **방향 있는 유한 acyclic level graph**를 사용한다. `neighbors`는 실제 loaded/owner/fingerprint/eligibility를 검증해 `PRESENT`, `EMPTY`, `UNKNOWN`을 돌려준다. UNKNOWN을 종단으로 해석 금지.
- `verified normal`: owner-local inward vector 기준 `dot=Δ·n`; `dot<−1e-10` 역방향 제외, `dot>1e-10` 전방, 나머지 측방. 전방군에는 전달 F의 70%를 양의 투영에 비례, 측방군에는 30%를 균등. 한 그룹만 있으면 100%를 해당 그룹에 배정한다. 첫 씨앗부터 측방 허용; 사선 normal을 격자 face로 반올림하지 않는다. 과거 cone/first-parallel 규칙 폐기.
- `UNKNOWN normal`: 이미 봉인된 F에 대해 유효 6면 이웃으로 균등 분배. 양 방향 경로 모두 고정 depth cap 없음(`Integer.MAX_VALUE`), 측당 32768 node, 최소 전파 F=1, 방문/한도·loaded proof로 유한화. 방향 UNKNOWN은 이동 권한 아님. 한도는 terminal proof가 아니다.
- `VerifiedContactGraph`의 same-frame verified compression cross-owner 간선만 허용한다. 최대 depth 4/edges 128/owners 8, 양측 원래 owner로 재진입하는 교차 edge 차단 및 owner-local receiving orientation/positive projection 검증. 동일 사건에서 기존 F만 보내며 receiving 접촉 탄성 적용, 새 source Credit 금지. 불확정 압축/방향/owner는 unresolved. Q-stress는 여전히 owner-local이다.
- 방향 역방향으로 돌아온 블록·이미 확정된 노드는 재계산/재방문하지 않는다. 같은 층의 자식으로 2개 부모가 도착하면 **F를 합친 뒤 해당 자식 1회** 처리한다. HashMap 순회 순서가 결과를 좌우하지 않도록 position/owner 정렬한다.

### A.3 F 흐름과 정상 종단

```text
for each depth, each unique node n with incoming R_n:
  determine all PROVED eligible unvisited children C_n and uncertainty
  terminal = C_n.empty && no unknown/depth-limited/frontier evidence
  if terminal: localF_n=R_n; outF_n=0
  else: localF_n=R_n/2; pendingForward=R_n/2
  if unknown/blocked: unresolvedF+=pendingForward; outF_n=0
  elif C_n.exists:
        outF_n=pendingForward * t(E_n)
        dampedF+=pendingForward-outF_n
        weights = forward70_tangent30_or_uniform(C_n, signed_normal)
        for c in sorted(C_n):
            sent = outF_n * weights[c]
            # cross-owner only if validated; contact-damped amount accounted separately
            F_in[c] += transfer_with_contact_damping_if_cross(sent, c)
  # cutoff F<1 (residual/discard) and safety-bound unresolved are distinct; never terminal
  rawQ_n = G(localF_n) exactly once (after F graph available)
```

정상 종단의 `F` 전량 인수는 **단일 완성 경로뿐 아니라 실제 미처리 유효 이웃이 없고 불확실성이 없는 모든 분기 말단**에도 적용한다. 순환으로 이미 방문한 블록만 남았을 때의 종료는 그래프의 후보·검증 범위가 완전한 경우에만 정상으로 판정한다. 미로드/한도/불확실 방향에서 남은 F를 마지막 방문 블록에 몰아줘서는 안 된다.

### A.4 탄성: 실제 부모 경로별 Q와 자기 후속 F

`t(E)=rMin+(1-rMin)(1−E/100)^beta`, 개발 기본 `rMin=.15`, `beta=1.5`. `t(0)=1`, `t(100)=.15`.

- **상대 접촉 F 완충 (1.0.10):** `t_c(E)=1−α(1−t(E))`, `α=.4` [OBSERVED_BASELINE/DEV_POLICY]. `t_c(0)=1`, `t_c(100)=.66`. 최초 seed와 검증된 교차 소유자 접촉의 상대 재질 E에 적용; 같은 몫의 접촉 감쇠는 1회 회계. 다른 후보의 E를 추정 평균하지 않는다. 직접 접촉 회계 `F_side = F_forward + F_contactDamped + F_unresolved`. 예: E=25,50,75,100일 때 전달률 약 88.08%,78.02%,70.25%,66%.
- **후속 F 완충:** 각 부모 `n`의 다른 자식으로 향하는 F만 `t(E_n)`을 곱한다. 이미 그 부모에 할당된 local F나 unrelated branch를 사후 변경하지 않는다.
- **선행 부모 Q 완충:** 모든 자식 `c`가 동일 단계에 확정되고 `n→c` 실제 전달량 `w_nc>0`이 검증되면, `Q_pre_n=G(localF_n)`에 `T_parent = (Σ_c w_nc t(E_c))/(Σ_c w_nc)` **한 번** 곱한다. 즉 `Q_afterParent_n=Q_pre_n × T_parent`. `w_nc`는 부모에게서 자식으로 실제 보낸 F로, 다중 부모 자식에서는 각 부모 기여를 별도 보존한다. 다른 형제나 전혀 연결되지 않은 다른 부모의 탄성은 영향을 주지 않는다. 자식이 한 명이면 그 자식의 `t(E)`가 부모 Q에 적용된다.
- **자기 Q 완충:** 이렇게 **최종 확정된** `Q_afterParent_n`에 대해 `DamageModel`은 `Q_active_n=Q_afterParent_n×t(E_n)`를 *해당 Q 계정에 정확히 한 번* 적용한다. 이는 앞선 Q와 후속 F라는 별개 대상을 혼동한 중복 차감이 아니다. 양산 코드에서 `E_n`을 Q_active에 다시 곱하거나 neighborStress에서 같은 노드 E를 재적용하는 것은 금지.
- **부모 Q 감쇠 범위:** 직접 부모가 실제로 다음 child에게 보낸 경로만; v0.1의 미정 '모든 선행 블록을 무차별 감쇠'는 현재 v0.2 설계와 일치하지 않으므로 채택하지 않는다. 같은 층의 합류 자식은 Q 한 번. 부모별 가중치는 반드시 실제 전송 F로, 전역 layer-average 금지.
- 탄성으로 감소한 F는 `F_damped`, Q는 `Q_parentElasticDiscount`/`Q_selfElasticAbsorbed`로 각각 다른 계정에 기록한다. 서로 다른 단위의 금액을 더해 `Q_cap`에 맞추면 안 된다.

### A.5 Q 변환·cap·damage

`G(f)=0.1×max(0,min(f,40,000,000)−2.0)`는 **0.6.2에 유지된 개발 기준**이며 운영 정책 revision으로 조정 가능하다. 한 노드에 group cap을 중복 부여하는 것은 금지한다. 과거 `0.161/65536`은 0.4.0colFix2 이력이다. `Q_groupCap=min(config.maxGroupQ,G(F_event))`; `Q_sideCap=0.5×Q_groupCap`(현재 기본 A/B). `Q_raw_i=G(localF_i)`, `Q_path_i≤Q_raw_i`. 각 측 `ΣQ_path_i`가 cap보다 크면 
`scale=min(1,Q_sideCap/ΣQ_path_i)`로 비례 조정하고, `Q_i=Q_path_i×scale`로 제한한다. **0.6.2에서는 원천 Q<1만 미발행하고 양수 하류 Q는 1 미만이어도 유지한다.** 피해 누적의 1/256 fixed point는 별도 downstream이며 Q를 임의 올림·재배분하지 않는다. 그룹 전체 cap도 두 측 합산으로 검증한다. 미발행분은 `Q_unissued`, 경로 감쇠는 `Q_discounted`, 실제 safe commit 거절 몫은 `Q_unused`/Receipt로 기록한다.

- 예시: **측별 F=100**, 탄성=0, 5블록 직렬 연결에서 `F_i=[50,25,12.5,6.25,6.25]`이고 `G(F_i)=[4.8,2.3,1.05,0.425,0.425]`; 후보합 `9.0`, `G(100)=9.8`과 다르다. E=0·cap clipping 없음에서 현재 발행합은 `9.0`이며, 0.425 두 항도 보존한다. 미발행은 재배분하지 않는다. 이것은 forceFloor의 결과이고 남은 Q를 다시 다른 타깃에 발행하지 않는다.
- `Q_active=Q_i×t(E_self)`, `Q_direct=0.60 Q_active`, `Q_deformReserve=0.15 Q_active`, `Q_stress=0.25 Q_active`, `c_self=min(t(E),1−0.9E/100)/t(E)`, `rawDamage=Q_direct×2.6×(0.08+0.92(1-H/255)^1.5)×c_self`는 개발 정책. 손상 증분은 `floor(max(0,rawDamage)×256)`, **u16 damage(0..1024)+u8 remainder** 범위에서 포화. 같은 이벤트 여러 callback에서 올림 1 피해 반복 생성 금지.
- 최종 `Q_i`가 계산됐다고 actual APPLIED/Drop/Move가 성공하는 것은 아니다. 실제 World/Plot 안전 변경과 영속 Receipt는 별도 gate가 필요하다.

### A.6 F/Q 회계의 독립 정합성

```text
F_event = F_sideA + F_sideB
F_side = Σ_unique_assignedF + F_internalDamped + F_contactDamped + F_discarded + F_unresolved
Q_rawTotal = Σ_i G(F_assigned_i)
Q_rawTotal = Q_parentElasticDiscount + Q_afterParentTotal + Q_discarded_before_seal
Q_afterParentTotal = issuedQ + Q_unissuedByCap + Q_nonpositiveOrRejected
issuedQ = Σ_i Q_i (after cap, before self material response)
issuedQ = Q_selfAbsorbed + Q_active + Q_targetVetoUnused
Q_active = Q_direct + Q_deformReserve + Q_stress + Q_residualUnused
Q_deformReserve = Q_blocked_applied + Q_deformUnused     # ONLY if failed move; no duplicate
Q_blocked_applied <= min(G(F_i*(1-K(D_i))), Q_deformReserve)
rawDamageSelf = rawDirectDamage(E,H) * extraOwnDamageFactor(E)  # not Q debit
Q_appliedConsumed + Q_nonWorldAbsorbed + Q_unusedFinal + Q_boundedReserved = issuedQ
```

상기 등식은 **단위·계정 층을 혼동하지 않을 때**만 뜻이 있다. 특히 Q material response와 `Q_targetVetoUnused`는 서로 다른 타깃 집합에 대해 정산하고, `Q_appliedConsumed`는 direct/plastic/stress 분배의 선지출 숫자가 아니라 **실제 적용된 의도 예산**이다. `Q_nonWorldAbsorbed`는 자기 탄성 또는 그 밖의 승인된 비월드 소비이고, 이미 `Q_unusedFinal`로 처리한 경우 양쪽에 **중복 계상하지 않는다**. `D_raw` 같은 게임 damage 증가량을 Q budget으로 그대로 가산하지 않는다. 모든 단계에서 유한값, 비음수, 타입, `ε` 허용오차, 합계 상한, double conversion 방지 검증을 수행한다.

### A.7 변형 사건 연결 — F-first는 유지, 원장 예약만 별도 소비

`ForcePropagation`이 내놓은 **노드별 원본 `F_i`와 봉인 `Q_i`는 불변**이다. D/K 개시 검사는 같은 블록의 `DamageModel`이 계산한 최종 직접 손상 상당량과 `T_before`를 비교한다. 새 이동 계획은 F 그래프를 수정하거나 upstream parent Q를 재평가하지 않는다. 실패 추가 Q는 **사전에 예약된 `Q_deformReserve`에서만** 집행한다. `Q_stress`는 stress capability에서, `Q_direct`는 정상 손상에서 각각 이미 독립 소비되므로 재사용 금지.

`F_blocked_candidate=F_i(1−K(D))`를 다시 `G`에 넣는 것은 **미리 발행한 동일 사건에 귀속된 미소비 예약 상한을 평가**하는 것일 뿐, G 호출 횟수를 이용해 Credit를 무한 복제하는 것이 아니다. `Q_blocked_candidate`가 예약량보다 크면 **unfunded target shortfall(미발행 후보, 실제 unused Q가 아님)**로 기록한다. 검증되지 않은 방향은 물리적 차단 증거가 아니므로 기본적으로 이동과 추가 피해 모두 보류한다. 순환·분기 합류·반대 방향 충돌·이동 실패·서버 재시작 후 새 F를 생성하지 않는다.

## 부록 B. 물성·피해·변형·저장 상세 규범

1.0.12의 사용자 확정 기능 및 수학을 승계한다. 아래의 수치 중 후보/DEV_POLICY는 운영 실측 결과가 아니다. 현행 소스와 불일치하는 경우 조용히 변경하지 말고 차이와 원인을 보고한다.

### B.1 저장 단위·물성의 의미

| 값 | 유효 범위 | 물리/게임상의 역할 | 저장 수명 |
|---|---:|---|---|
| 경도 `H` | `u8: 0..255` | 동일하게 배분된 직접 손상 예산에 대한 저항 | 블록 정의/상태 정책 캐시 |
| 연성 `D` | `u8: 0..100` | **실제 이동 개시 배수 K(D)** 및 이동 실패 Q 후보. 정상 손상 감소에 사용하지 않음 | 블록 정의/상태 정책 캐시 |
| 탄성 `E` | `u8: 0..100` | PDD 피해 예산의 1회 충격 완충. 직접 손상 및 이웃 응력 감소에 동시에 기여 | 블록 정의/상태 정책 캐시 |
| 파괴 임계 `T` | **`u16: 1..1024`** + 별도 불괴 플래그 | 누적 손상이 도달해야 하는 파괴 기준. `H`·`D`와 구별 | 블록 정의/상태 정책 캐시 |
| 누적 손상 `damage` | **`u16: 0..1024`** | 좌표별 파괴 판정 상태; 별도 `remainder u8`로 1/256 미세손상 | 좌표별 희소 영속 상태 |
| 누적 변형 `deformation` | `u8: 0..255` | 좌표별 영구 변형 이력/능력 소진 | 좌표별 희소 영속 상태 |
| 균열 표시 `crackVisual` | `u8: 0..255` | 시각 정보, 물리 손상과 분리 | 좌표별 또는 표시 세션 |

경도·연성·탄성·변형·균열·소수 잔여는 1바이트 내지만 **T와 누적 손상은 0.5.0 이후 논리 u16(2바이트)**이다. 과거 모든 물성/상태를 1바이트라고 설명한 1.0.7 규칙은 T1024와 모순되므로 폐기한다. Java 객체의 실제 힙 점유량을 뜻하지 않는다. `MaterialDefinition`에는 프로필 ID·형상/기능 분류·불괴 정책·필요한 파생 계수를 둘 수 있지만, 좌표마다 공유 물성 전체를 복제하지 않는다.

- `H=255`는 무적이 아니다. `UNBREAKABLE`, `IMMUNE`, 보호/거부 정책만 절대 파괴를 금지한다.
- `D=100`은 이번 공통 이동 후보식에서 `K=0.25`로 **사건 직전 남은 임계의 25% 충격 상당량**부터 이동 후보가 된다는 뜻이다. `D=0`은 `K=1.0`이고 파괴 우선 때문에 사실상 정상적인 이동은 일어나지 않는다. 과거 `yieldThreshold` 독립 항복 게이트는 레거시 호환 필드일 뿐 새 이동의 2차 임계조건이 아니다.
- `E=100`은 최대 완충이지만 PDD 충돌 예산의 100% 소멸 또는 Sable의 반발/운동 응답 재계산이 아니다. `E`는 현실의 영률·반발계수·충격 흡수 에너지 실측값과 같지 않다.
- 재료 공학의 연성, 취성, 항복, 인성은 서로 다르다. PDD의 수치는 **Minecraft 게임용 피해/변형 모델**이며 바닐라 수치만으로 실제 물성을 측정했다고 주장하지 않는다.

### B.2 물성 초기화·재료 계층·조회 우선순위 (설치 블록 전수 스캔 금지)

**기본 설계:** `재료 계열(MaterialFamily) + 구체적 재료(MaterialProfile) + 상태·가공 보정(StateModifier)`를 사용하고, 같은 결과를 얻을 수 있는 단순 블록에는 계층 객체를 늘리지 않고 **최종 캐시 값만 저장**한다. `METAL` 하나의 연성/탄성 상수로 모든 금속을 결정하지 않는다. 순철·강철·구리 등은 서로 다른 구체적 프로필이고, 부식·가공·강화는 필요할 때만 별도 수정자다.

1. 서버 초기화 및 데이터팩/레시피 리로드 시 **`BuiltInRegistries.BLOCK`의 등록 블록 ID**를 열거한다. 블록별 가능한 대표 기본 상태를 해석하며, 실제 `BlockState`에 따라 원시 속성·형상·정책이 달라지는 경우에만 해당 차이를 추가 캐시한다. 임의 월드 좌표가 필요한 API 결과를 없는 월드 문맥으로 확정하지 않는다.
2. 입력: 안전하게 조회 가능한 블록 채굴 경도 `s`, 폭발 저항력 `b`, 바닐라의 명시적인 적정 도구/채굴 등급 태그, 재료 관련 태그, 충돌 형상·기능, 출력/재료 해석이 가능한 제작법. **도구 등급은 재료 강도 자체가 아니라 아이템 드롭·채굴 제한의 약한 보조 힌트**다.
3. **1.0.7 최종 로딩 순위:** `외부 명시값(CSV·호환 JSON) > JAR 내장 명시 블록·아이템값 > 미정 필드에 한한 등록/태그/재료 프로필/제작법 추론 > 명시 기본값`. 그 뒤 별도 검증된 `BlockState` 차이와 DVT의 허용된 동적 modifier를 적용하되, 사용자 명시값·불괴 정책·타깃 적격성을 조용히 뒤집지 않는다. 원본 1.0.6의 `inferred → family → state → explicit → user`는 **구현 순서/역사적 표현**이며, 사용자 CSV보다 JAR/추론을 우선하는 조항이 아니다.
4. 태그/레지스트리 식별자가 명시하는 재료를 우선 신뢰한다. ID에 `steel`, `rust`, `gold` 등의 문자열이 들어갔다는 사실만으로 재료를 **확정하지 않는다**. 제작법은 여러 후보에서 신뢰도를 평가하는 보조 근거이며, 투입 아이템 비율을 물리적 질량·부피 분율로 자동 간주하지 않는다. 미지원 레시피·비정상 속성은 원소별 fallback 후 이유를 남긴다.
5. 공기·유체·불괴 블록·교체 가능 장식·충돌 형상이 없는 블록은 **별도 target eligibility / protection policy**를 적용한다. `H=0`인 레드스톤 가루·잔디도 실제 접촉이 없으면 Sable 충돌이 생겼다고 가정하지 않는다. 별도 폭발/투사체 피해 대상 여부는 source 정책으로 판정한다.
6. 물성은 immutable registry를 **세대별 원자적 교체**한다. 이미 봉인된 사건은 사용한 `materialGeneration`과 `algorithmVersion`을 보존해 재로드 도중 다른 버전의 물성과 섞이지 않도록 한다. 좌표별 누적 손상은 물성 캐시와 분리한다.

**세분화 예:** `METAL/IRON`과 `METAL/STEEL`은 서로 다른 기본값을 가진다. `IRON + CORRODED`는 부식 상태 보정을 받는다. 약해진 구조가 더 일찍 이동해야 한다면 새 모델에서는 `T`/기존 손상 또는 **정의된 D→K** 보정으로 명시해야 하며, 과거 독립 `yieldThreshold`를 다시 활성화해 이중 게이트로 사용하지 않는다. 강철은 조성/열처리에 따라 고연성과 저연성 모두 가능하므로 재료명만으로 일방적 순위를 강제하지 않는다. `WHEEL/COMPLIANT` 같은 검증된 **기능 프로필**은 단순 금속 평균보다 우선 적용할 수 있다. 단, 실제 Aeronautics의 철·강철·부식 블록·바퀴 블록 ID 및 구체적 속성은 대상 레지스트리/게임 증거로 확인한 후에만 매핑한다. 부식이 월드 내 시간 경과로 자동 진행되는 기능은 DVT 3.0 범위이며 PDD 1.0에서 선행 구현하지 않는다.


### B.2.1 CSV 파일·스키마·파서·캐시 (1.0.7 통합)

**기본 리소스 설계 경로(개발 계약, NeoForge 내장 자동 CSV 기능으로 오해 금지):**

```text
PDD JAR:  src/main/resources/pdd/materials/blocks.csv
          src/main/resources/pdd/materials/items.csv
User:     <gameDir>/mods/pdd/materials/blocks.csv
          <gameDir>/mods/pdd/materials/items.csv
Legacy:   <gameDir>/config/pdd-materials.json  (계속 읽기)
```

- 게임 디렉터리의 `mods/` 하위 CSV 외부 값이 사용자 요구의 최우선 정적 소스다. 위 파일 경로 자체는 구현 정책 제안이며, 현재 Sable/NeoForge에 실제 있는 API라 주장하지 않는다. 외부 경로는 정규화·고정된 경계 내에서만 조회한다.
- 블록 헤더 **`id,H,D,E,T,unbreakable`** 필수 인식; 참고 열 `namespace,name,display_name,eligibility,profile,profile_basis,confidence,source,vanilla_strength,vanilla_blast_resistance,vanilla_bbox,notes`는 진단용으로 취급. 아이템 헤더 **`id,H,D,E`** 및 대응 `corresponding_block_id`를 검증할 수 있다. 아이템 스키마에 T를 임의 추가하지 않는다.
- CSV는 UTF-8 및 선택적 BOM, 정식 `"..."`·쉼표 escaping으로 처리한다. `split(",")` 금지. 헤더로 열 위치 판정, 구분된 registry ID 확인, 잘못된 정수/범위/중복 ID의 행 단위 reject. **빈 값=미제공, 명시적 `0`=실제 0**; 외부 속성 일부만 주면 나머지는 하위 소스를 유지한다. 잘못된 범위를 silent clamp로 덮지 않는다.
- 유효 범위 `H 0..255`, `D/E 0..100`, **`T 1..1024`**, `unbreakable∈{0,1}`. `yieldThreshold`는 구 바이너리/JSON 호환 입력으로 읽을 수 있어도 새 이동 게이트에는 적용하지 않는다. Registry 미등록 ID는 기록하고 skip; 실제 설치 모드의 모든 ID가 파일에 존재한다고 가정하지 않는다.
- 같은 파일 내 ID 중복은 **그 ID의 외부 override 전체 reject**(동일 파일의 마지막 행 승리 금지); 잘못된 행은 주변 정상 행을 저해하지 않는다. 파일 전체 손상·부적합 schema·I/O 실패 시에는 **이전 완성 snapshot을 유지**하고, 최초 로딩이면 정상 JAR 데이터와 하위 fallback으로 진행한다. 외부 명시값이 유효한 범위 밖인 경우 로더 자체가 게임을 크래시하지 않도록 진단하며, 단 새 불완전 snapshot은 절대 원자 공개하지 않는다.
- 오픈/파서 경계 한도는 파일 크기·행수·필드 크기·로그 건수를 운영 설정으로 제한한다. 장애 원인 `INVALID_HEADER`, `INVALID_ID`, `DUPLICATE_ID`, `INVALID_RANGE`, `UNREGISTERED_ID`, `RECIPE_CYCLE`, `LOW_CONFIDENCE`, `IO_FAILURE` 등을 분리한다.
- 레지스트리/recipe/tags가 준비된 **서버 시작 또는 지원되는 안전 reload** 시점에 등록 **블록·아이템 정의**를 캐시한다. 실제 월드에 설치된 블록 좌표를 전수 조사하지 않으며 callback/물리 hot path I/O·레시피 탐색을 금지한다. 속성별 미정 필드에 대해서만 추론하고, 참조 순환·복수 레시피·태그 대체를 결정론적으로 처리한다.
- `MaterialSnapshot(generation, algorithmRevision, sourceHashes, definitions, stateOverrides)`는 불변으로 준비 후 원자 교체한다. 서버 권위 snapshot만이 Q→피해를 결정하며 클라이언트 CSV는 게임 피해에 영향 금지. 이미 승인된 이벤트는 과거 generation을 유지한다.
- **원본 CSV 검증 고정 기록(2026-11-06):** `blocks.csv` 1,844 레코드(`sha256=8977bde3dcad2ba604a0b22ef593712b833b72a2776375b2397bc7dffd780a46`), `items.csv` 2,159(`sha256=b82b6fe736e9ebc0fba75f983df4f7bbdaae1588e2320825343fc4bf3eb33e67`); 두 파일 모두 해당 필수 속성 열에 공란·중복 ID 없음. 단, **레지스트리 등록/밸런스/인게임 합격의 증거가 아니다**. 설명·출처 열을 제거한 경량 JAR 파일은 생성 과정과 새 해시를 남긴다.

### B.2.2 기존 JSON과 CSV 호환: 동일 4계층 내부의 결정론적 정책

**해석 원칙:** 사용자 명시 4단계는 *정적 데이터 소스 계층*이다. 기존 `config/pdd-materials.json`을 숨기거나 삭제하지 않고, **외부 명시 설정 1계층의 레거시 형식**으로 보존한다. 순위는 **CSV의 동일 필드 > JSON의 동일 필드 > JAR 내장값 > 추론 > 기본값**이지만 JSON을 다섯 번째 별도 설계 계층으로 도입하는 것이 아니라 최상위 **외부 입력의 내부 충돌 해소 순위**다.

| 상황 | 정의별 필드 결과 | 추가 규칙 |
|---|---|---|
| CSV 행·필드 유효, JSON도 동일 정의 필드 설정 | CSV 선택 | 충돌 ID·필드·두 값·선택값을 요약 로그로 표시 (silent ignore 금지) |
| CSV 행 없음/필드 공란, JSON 유효 | JSON 선택 | 기존 사용자 JSON 유지 |
| 둘 다 미제공, JAR 값 있음 | JAR 선택 | static profile 후보가 JAR explicit을 덮지 않음 |
| 모든 정적 명시 소스에 빈 필드 | supported inference, 그다음 fallback | 인덱스/재귀 순환을 건너뛰고 안전 종료 |
| JSON의 기존 state-specific rule | **정의별 값 산출 이후 실제 state 전용 override** | 적용 시 `stateRule` 출처 추적. CSV에서 명시한 정의별 사용자값과 충돌할 경우 기본은 CSV 사용자 명시 필드를 우선하고, 상충 state-rule은 경고·보존/미적용을 명확히 기록. state 우선 정책은 별도 운영 옵션으로만 허가 |

이 충돌 해결 정책은 **1.0.7 설계안의 결정론적 호환 기본값**이지 사용자와 검증을 마친 밸런스 수치가 아니다. 기존 운영자의 파일을 자동 삭제·이름 변경하거나 암묵적으로 무시하지 않는다. 추후 state-selector CSV를 정식 스키마로 추가하는 경우 상태 특정도와 source 우선순위를 동시에 검증해야 한다.

**오버라이드가 보호를 해제하지 않는 순서:** `data value resolution → state-specific material adjustment → optional DVT dynamic modifier → actual collision eligibility / vanilla unbreakable / claim / BE / owner / loaded / CAS veto`. 바닐라의 불괴·보호는 파일의 `unbreakable=0`으로 낮출 수 없다. 물성 변경으로 과거 `damage/deformation`을 지우거나 리로드 순간 새 `T`에 맞춰 기존 블록을 즉시 파괴하지 않는다.

### B.3 경도 H와 파괴 임계 T의 공통 원시 입력·독립 보정

경도는 바닐라 강도 속성을 기준으로 자동 추정한다. `s`와 `b`는 **비음수·유한 값일 때만** 아래 후보식에 투입한다. 불괴 파괴 속도(음수)와 강제 보호 정책은 먼저 분기한다.

\[
S=\operatorname{clamp}\left(\frac{\ln(1+s)}{\ln56},0,1\right),\qquad
B=\operatorname{clamp}\left(\frac{\ln(1+b)}{\ln1201},0,1\right)
\]
\[
H_{base}=\operatorname{round}\left(255(0.60S+0.35B+0.05R)\right)
\]
\[
H=\operatorname{clamp}(H_{base}+\Delta H_{material}+\Delta H_{state},0,255)
\]

- `R∈[0,1]`: **실제 확인된** 요구 도구 등급에서 얻는 약한 보조 계수. 명시적 제한이 없다면 `R=0`; 보정 후보는 나무 0.15, 돌 0.35, 철 0.65, 다이아몬드 이상 1.0이다. 각 등급의 실제 판별 태그/버전 API는 구현에서 검증한다. 판별되지 않은 모드 도구의 등급을 이름으로 꾸며내지 않는다.
- 가중치 `0.60/0.35/0.05`, 정규화 기준 `55/1200`, 재료/상태 `ΔH`는 **밸런스 정책 후보**다. 원래 1.0.0의 `0.65/0.35`, `ln51`은 이 후보로 대체하지만, 실제 게임 물성의 실측 사실로 간주하지 않는다.
- 레드스톤 가루·짧은 잔디 등 최소 강도형 장식 블록은 `H=0`, `T=1`의 기준 예외가 될 수 있다. **보강된 심층암**은 채굴 가능한 기준 상한으로 `H=255`, `T=255`를 **기존 명시 앵커(1024 허용범위 내)**로 지정한다. 기반암 등 불괴 블록은 `H=255` 대신 **불괴 정책**이 파괴를 막는다. 앵커 외 수치는 단정하지 않는다.
- **블록의 형상은 재료 경도에 직접 곱하지 않는다.** 유리판·반 블록·철창·바퀴 등의 충돌 접촉 면적/구조적 취약성은 `contactGeometry`, `shapeFactor`, `T` 및 별도 사건 배분 정책에서 처리한다. 형상이 낮다고 금속 자체의 경도를 낮추지 않는다.

파괴 임계값의 **무보정 초기 후보식**은 아래와 같다.

\[
h=H/255,\qquad
T_{base}=\operatorname{round}\left(1+1023h^{0.65}\right)
\]
\[
T=\operatorname{clamp}\left(T_{base}+\Delta T_{material}+\Delta T_{state}+\Delta T_{shape},1,1024\right)
\]

`T`는 공통 기본값을 `H`에서 시작할 수 있지만, **최종값은 재료 파괴 특성·구조 형상·상태의 별도 보정**을 받는다. 같은 `H`라도 취성 유리와 금속은 서로 다른 `T`를 가질 수 있다. 기본식만으로 모든 재료의 파괴인성을 설명한다고 주장하지 않는다. `T_base` 지수 `0.65`, 모든 `ΔT`는 POLICY다. 현재 `MaterialProperties.defaultThreshold(H)`는 `round(1+1023×(H/255)^0.65)`를 채택하지만, 명시 CSV/정의·상태 override가 더 우선한다. 제작법/재료 힌트로 두 값이 보정되더라도 피해 계산의 `H`와 파괴 조건의 `T`를 혼합하지 않는다.

### B.4 탄성 E의 두 역할과 에너지 원장 내 1회 완충

**기준 앵커:** 흑요석 `E=0`, 슬라임 블록 `E=100`. `E`는 0~100을 블록 정의/상태별로 캐싱하고, 재료군·구체적 재료·가공/상태·기능 프로필로 산출한다. 바닐라의 경도/폭발 저항만으로 충격 완충률을 결정할 보편적 물리식은 없다.

기본 완충곡선은 다음 **조정 가능한 후보**로 정의한다.

\[
e=E/100,\qquad
f_E(e)=r_{min}+(1-r_{min})(1-e)^\beta,
\quad 0<r_{min}\le1,\ \beta>0
\]
\[
Q_{active}=Q_{incoming}f_E(e),\qquad
Q_{absorbed}=Q_{incoming}-Q_{active}
\]

- 후보 기본 파라미터: `rMin=0.15`, `beta=1.5`. 두 값은 시험 전 **POLICY**로서 튜닝 가능하다. `E=0`이면 전량 활성화되고, `E=100`에서도 비율 `rMin`만큼의 PDD 피해 예산이 남는다. 바퀴·고무형 블록은 확인된 기능 프로필을 통해 높은 E를 가질 수 있지만, 기본 보호/무적은 아니다. 예시 후보 `E=35`(일반 금속), `E=85`(고탄성 바퀴)는 **실제 Aeronautics 물성 확인값이 아니다**.
- **PDD의 손상 계획 예산만 완충**한다. Sable이 계산한 접촉 힘·임펄스·반발 속도·변형된 질량을 바꾸거나 `applyImpulseAtPoint`를 호출하지 않는다. `ABSORBED`는 solver 에너지가 열/탄성 에너지로 실제 변환됐다는 뜻이 아닌 **PDD 내부 원장 처리 분류**다.
- 원장: `Q_incoming = Q_absorbed + Q_active`; 이어 `Q_active = Q_direct + Q_deformReserve + Q_stress + Q_unused` (0.5.0 코드의 `plasticQ` 명칭은 레거시 호환). 동일 시점·동일 유입분에 `f_E`를 두 번 적용하거나, 옛 `Q_i(1-e_i)` 감쇠를 추가로 적용하지 않는다. 각 debit은 하나의 원장 계정에서만 차감한다.
- 주변 노드에 도착한 `Q_stress`는 해당 노드의 **새로운 유입 예산**으로 취급하고 그 노드의 `E`를 한 번 적용한다. 복수 경로 유입은 노드에서 합산한 뒤 처리한다. 동일 사건의 같은 노드를 여러 번 재진입시켜 원래 예산을 복제하지 않는다. 회수·순환·최소량·방문 상한은 8절을 따른다.
- **정상 접지 보호:** 정지 접촉·동일 원천의 다중 콜백만으로 새 예산을 생성하지 않는다(§6~8). 높은 E는 착지 충격 피해를 완화하지만 지면에 닿아 있다는 이유로 반복 피해를 만들지 않는 주된 보호는 운동량 모델 및 연속 peak 정산 계약이며, 정지 지지력 분리는 실제 검증이 필요하다.

#### B.4.1 자기 최종 손상 탄성 보정 (F/Q 전달과 별도)

`e=E/100`, `t(e)=0.15+0.85(1-e)^1.5`, `r_self(e)=min(t(e),1−0.90e)`, `c_self(e)=r_self(e)/t(e)`. 해당 블록이 이미 자기 Q를 `qActive=qIncoming×t`로 변환했으므로 **자기만** `rawDirectDamage=qDirect×damageGain×hardnessFactor×c_self(e)`를 적용한다. `E=0 →100%`, `E=100 →10%`의 **E=0 기준 최종 손상 유지율**이다. 기존 완충이 새 목표보다 큰 구간은 `min`이 기존식을 보존한다. 추가 보정은 Q/F 원장 수치가 아니며 다른 블록·부모 Q·자식 F·Q-stress에 전파하지 않는다. 회계 검사는 `qIncoming=qAbsorbed+qActive`, `qActive=qDirect+qDeformReserved+qStress+unused`로 별도로 수행한다. `t>0`은 검증된 설정 계약이라 0 나눗셈 없음.


### B.5 에너지→손상 및 경도

\[
h=H/255,\qquad f_H(h)=f_{min}+(1-f_{min})(1-h)^\gamma
\]
\[
D_{raw}=F(Q_{direct}, materialProfile)f_H(h),\quad
0<f_{min}\le1,\;\gamma>0,\;F(0)=0
\]

`Q_direct`는 **B.4절에서 탄성을 한 번 적용한 `Q_active` 중 직접 손상으로 배정한 예산**이다. 이 식에 **Q 또는 F를 다시 감쇠하는 `f_E`나 연성 D 감쇠를 곱하지 않는다.** 다만 자신에게만 적용되는 독립 손상 보정 `c_self(E)=min(t(E),1−0.9E/100)/t(E)`는 §B.4 및 §16처럼 최종 원시 손상에 **한 번** 적용한다. `F`의 개발 기본값은 §16 및 부록 B의 `F(Q_direct)=Q_direct×damageGain`, `damageGain`은 정책 세대별 명시값으로 단조·유한·비음수 검증한다. 1.0.6 당시 `1.0`은 역사적 후보이며 **0.5.0-rogFix 개발 프로필도 `2.6`**을 사용한다(§16). 사용자 값 확정은 해당 기능 버전 이후이며 설정으로 외부화한다. `H`가 높을수록 동일 `Q_direct`의 피해가 증가하지 않아야 한다. `H=255`도 불괴는 아니며 `UNBREAKABLE`이 우선한다. 비정상 부동소수값은 `INVALID_ENERGY`로 거절하고 계획 생성을 중단한다. 손상 수치 `D_raw`의 `D` 표기는 연성 `D`와 다르므로 구현에서는 `rawDamage`처럼 혼동 없는 이름을 쓴다.

### B.6 미세 피해 양자화 — 반복 접촉 과대평가 방지

양수의 모든 손상을 `ceil`해 바로 1 damage로 만들면 미세 접촉의 반복으로 비현실적인 붕괴가 발생한다. 소수 누적이 필요할 때는 `damageU16` 밖의 **필수 1바이트 remainder**를 기존 희소 손상 기록과 함께 영속 저장한다.

```text
fixedPoint = damageU16 * scale + remainder
increment = floor(max(0, damageFloat) * scale)
next = min(1024 * scale, fixedPoint + increment)  # 0..1024, fully saturated
damageU16 = floor(next / scale)
remainder = next % scale
```

`scale=256`은 0.5.0 기준 영속 스키마·계산 계약이다. 향후 운영값을 바꾸려면 **스키마/양자화/영수증/기존 데이터의 명시적 마이그레이션**을 동반해야 하며 즉석 런타임 변경을 허용하지 않는다. 미세손상 누락을 막기 위해 `remainderU8`을 손상 상태와 함께 보존한다. T1024 저장의 `damageU16 + remainderU8`를 확정 기반으로 사용한다. 레거시 `pack24`는 damage≤255 상태만 표현할 수 있으므로 새 스키마 저장기로 사용하지 않는다. `crackVisual`을 remainder와 같은 byte에 중복 인코딩하여 두 값의 의미를 훼손하지 않는다. 작은 피해 보존을 위해 월드 전체에 별도 상태를 할당할 필요는 없다.

### B.7 연성 및 영구 변형 — 1.0.8 공통 규범

**[USER_CONFIRMED]** 연성 `D (0..100)`은 경도 H나 탄성 E처럼 **정상 손상량을 낮추지 않는다**. 최종 목적은 실제 블록의 *격자 이동*이다. 한 사건의 F-first 분배와 재료 적용이 끝나고 **파괴 판정이 우선**한 뒤 이동 여부를 결정한다. 과거 `yieldThreshold`, `plasticCapacity`, `Q_plastic - yieldQ`, `deformGain`으로 정의한 연속 소성 피해 모델은 **1.0.7 HISTORICAL**이며 새 이동 개시를 중복 판정하는 근거가 아니다. 바이너리 호환이 필요한 필드는 유지하되, 실제 이동을 위한 새로운 단일 판정 계약으로 대체한다.

**연성 앵커:** 금 블록 `D=100`, 흑요석 `D=0`; 구체적 물성값은 정의별 캐시 및 외부 CSV override를 따른다.

초기 연성 후보 프로필(게임 밸런스 예시, 검증·사용자 확정 전):

| 대표 재료 | 예시 D | 구분 |
|---|---:|---|
| 금 블록 | **100** | 확정 앵커 |
| 연질 구리 | 85 | 후보 |
| 일반 철 | 70 | 후보 |
| 나무 판자 | 35 | 후보 |
| 흙 | 25 | 후보(토양의 소성 거동을 게임상 D로 근사) |
| 일반 돌 | 10 | 후보 |
| 유리 | 3 | 후보 |
| 흑요석 | **0** | 확정 앵커 |

서로 다른 재료가 실제로 복합 구성된 것이 확실하고 기여 가중치 `w_i>0`의 의미가 명확할 때만 `D_mix = (Σ w_i D_i)/(Σ w_i)`를 *fallback 후보*로 사용할 수 있다. 합금·기계·타이어를 제작법 재료 개수만으로 평균내지 않는다.

**[DERIVED] 연성 개시 배수 및 동일 단위 비교:**

\[
K(D)=1-0.75\frac{D}{100},\quad K(0)=1,\quad K(100)=0.25
\]

- `R_before_fixed=max(0,T*256−damageBeforeFixed)`는 **해당 Credit의 사건 시작 직전** 확정 손상 상태에서 계산한다. `eventNormalDamageFixed=floor(rawDirectDamage_after_H_E_self*256)`는 같은 사건의 직접 손상이 파괴 임계치 단위로 환산된 값이다. `R_before_fixed>0`에서 `eventNormalDamageFixed >= R_before_fixed`면 파괴 계획을 우선하고 변형 계획은 발행하지 않는다.
- **파괴되지 않은 블록**에서 `eventNormalDamageFixed >= ceil(R_before_fixed*K(D))`이면 변형 후보로 삼는다. 이는 F[N]/Q[게임예산]와 T[손상단위]를 단순 대소비교하지 않고 **공통 damage-equivalent**로 환산하는 1.0.8 결정이다. Q-stress로 들어온 **별도 원인/다른 타깃 Q**를 같은 노드의 단일 충격량에 임의 추가하지 않는다. `eventNormalDamageFixed`가 0이면 R>0에 대한 이동 불가.
- 복수 부모에게서 도착한 F는 **원본 F-first 레이어에서 같은 블록·동일 사건 기준 합산**, 노드별 Q 생성·정상 손상·변형 판정은 단 한 번 한다. 방향은 검증된 사건 대표 inward/away normal로 정하며, 평형을 이루는 반대 유입은 `DIRECTION_AMBIGUOUS`로 이동만 보류한다.
- 이동 방향은 **충격으로 밀려나는 방향**으로 부호를 정규화한 owner-local 성분을 사용한다. `|nx|,|ny|,|nz|` 큰 순서로 최대 2축을 선택하고 각 부호로 정확히 ±1 block 이동한다. 크기 동률은 **X→Z→Y**로 결정론적으로 결정한다. 2위 축의 크기가 1위의 **50% 이상**이면 2축 대각선(기본 `[DEV_POLICY] diagonalRatio=0.5`), 아니면 1축. 법선이 미검증이면 손상만 허용, 이동 금지. 확인된 F-cone 방향이 자동으로 실제 이동 법선의 시점·부호까지 증명하지는 않는다.
- 블록당/사건당 실제 이동은 **최대 1회**, 각 축 최대 1칸이다. 여러 노드의 이동 순서는 **F-first 전파 순서 역순**(깊이 내 결정론적 target key 역순). 최초 소유좌표 기반 계획을 고정하고, 목적지 점유·예정된 선행 이동·대각선 경유 셀·청크·보호/claims·BE/멀티블록·glue·기계·질량·collider·split 수명주기를 함께 검증한다. 검증된 선행 이동이 비운 공간으로의 이전은 허용할 수 있으나 순환 의존성은 동시 원자성 입증 전에는 금지한다.
- 성공하면 **BlockState·BE NBT·PDD 손상(`u16+remainder`)·변형 이력(`u8`)·owner-local key·fingerprint**를 함께 이전·저장한다. `deformationU8`은 *실제 성공한 이동 횟수*로만 1 증가(255 포화)하며 소성 에너지 값이 아니다. 실패하거나 안전한 원자적 이전이 불가능하면 이동 성공 기록 금지, 기존 손상은 유지한다.
- 실패 추가 손상은 **이미 확정한 직접 손상과 독립**된 사전 확보 예약 예산에서만 소비한다(§B.7.1). 실패 추가 Q는 **D 재판정·재전파·새 Credit 발행 없이** *이미 자기 E를 통과한 예약값*에 H/자기 손상 보정만 적용해 기존 손상에 추가한다. 추가 E 재적용 금지. 추가 손상으로 T에 도달하면 파괴 계획을 우선 진행하고 이전 이동은 실행하지 않는다.

#### B.7.1 동일 Credit 변형 실패 Q 예산 (F/Q 회계)

```text
# Q_i: F-first + G + parent path attenuation + side/group cap finished
# qActive_i: self elasticity already applied exactly once
qDirect_i, qDeformReserved_i, qStress_i, qUnused_i = stable_partition(qActive_i)
# baseline reference 0.60 / 0.15 / 0.25. The 0.15 branch is a RESERVE,
# not already spent damage; no distribution from direct/stress committed amounts.
normalDamage_i = damage(qDirect_i, H_i, E_i, ownDamageCorrection)
if normalDamage_i reaches T: plan BREAK; move=false
elif moveCandidate and safeMove: plan MOVE; qDeformReserved -> UNUSED
elif moveCandidate and moveDeniedWithVerifiedGeometry:
    F_blocked_candidate = F_local_i * (1 - K(D_i))
    Q_blocked_candidate = G(F_blocked_candidate)  # same calibrated policy, not new grant
    Q_blocked_applied = min(Q_blocked_candidate, qDeformReserved_i)
    Q_blocked_shortfall = Q_blocked_candidate - Q_blocked_applied
    applyAdditionalDamage(Q_blocked_applied * damageGain * hardnessFactor(H_i) * extraOwnDamageFactor(E_i),
                          qAlreadySelfElastic=true, noDuctility=true, noStress=true, noNewCredit=true)
    qDeformReserved_remaining -> UNUSED
else: qDeformReserved -> UNUSED  # unknown direction is not verified blockage
assert sum_all_debits <= already_issued_Q_i
```

**중요:** `F_blocked_candidate`는 사용자 지정 이동 실패 비율을 F→Q 단위에 정규화한 **목표값**이다. 현재 개발 기준 예약률 `plasticShare=0.15`보다 후보가 클 수 있다. 그때 *원래 손상을 유지하고 중복 발행하지 않는 것*이 우선이라 `shortfall`을 기록한다. 사용자 수식의 목표량을 **항상 전액** 보장하려면 피해·응력·예약 파티션과 Cap 정책을 *사전* 재설계해야 하며, 이미 사용한 Q를 복제해 충당하는 것은 허용하지 않는다. 예약분이 실제 이동 성공/불필요 상태로 끝나면 소비하지 않고 `UNUSED`. 새 저장 상태의 변형 실패 영수증은 `ApplyId/CreditId`와 결합해 재부팅 후 중복 집행하지 않는다.

#### B.7.2 소유권·물리 수명주기·이동 원자성

- World와 Plot의 좌표계는 다르며 Plot 내 실제 한 칸 이동은 **embedded owner-local lattice**에서 실행해야 한다. 기존 정적 World 커밋처럼 `setBlock` 성공 여부만 보지 않고 Sable 측 질량/충돌체/연결·split 변화가 검증돼야 실제 성공 처리한다.
- `MovePlan={CreditId, targetKeyBefore, targetKeyAfter, directionEvidence, layerOrder, expectedOwnerGeneration, expectedFingerprints, blockState, bePayload?, sparseDamage, materialGeneration, policyRevision, reservedQ, rollbackOrQuarantineProof}`를 **설계 계약**으로 정의한다. 실제 Java 클래스/외부 Sable 메서드가 존재한다고 선언하는 명칭이 아니다.
- 한 블록 이동은 원본 제거·목적지 설치·BE/SparseDamage 이전·collider/mass 갱신·Receipt를 동등하게 복구할 수 있어야 한다. 부분 성공/강제종료 시 `PARTIAL_QUARANTINED` + 실제 World/Plot 재대조; 임의 자동 복제/재파괴·드롭 금지. 필요한 intent payload와 전후 이미지의 영속 저장 없이 이전 0.5.0 World `DEFERRED` 복구 구조만으로 Move exactly-once를 주장하면 안 된다.
- 원래 위치의 BlockState가 변경됐더라도 이동에 성공한 **정확한 같은 논리 블록**만 새 위치로 피해 이력을 이전한다. 단순 좌표 가까움, 재조립된 Plot UUID 유사성, 같은 BlockState만으로 소유자 이전을 승인하지 않는다.

### B.8 파괴 조건

`damageU16 >= failureThreshold`이고 `UNBREAKABLE/IMMUNE/VETO`가 없으며 해당 좌표의 fingerprint가 일치하면 `BreakIntent`로 승격한다. 파괴 임계값 `T`는 B.3절에 따라 H에서 출발할 수 있지만 **재료·상태·형상 보정 후 독립적으로 판정**한다. 기본 월드와 plot의 파괴/드롭 소유자를 분리하고, 원본 폭발/사용자 채굴/다른 모드와 경쟁할 때는 동일 fingerprint당 **최대 1회 실제 파괴/드롭**이 허용된다. 보호 대상이 전파 그래프의 통로라는 이유만으로 보호 무시나 우회 파괴를 하지 않는다.

### B.9 공통 DamageModel 계산 (현행 기본값)

```text
qActive = qTarget * t(E)  # 자기 E 한 번
qAbsorbed = qTarget - qActive
qDirect = .60 * qActive
qDeformReserve = .15 * qActive
qStress = qActive - qDirect - qDeformReserve
hardnessFactor = .08 + .92*(1-H/255)^1.5
selfExtra = min(t(E),1-.90*E/100)/t(E)
rawDirectDamage = qDirect*2.6*hardnessFactor*selfExtra
incrementFixed = floor(max(0,rawDirectDamage)*256)
newFixed = min(1024*256,oldDamage*256+oldRemainder+incrementFixed)
```

Q 분할 전 자기 E 적용, 최종 자기 damage 보정, 경도 H, 연성 D/K의 역할을 혼동하지 않는다. 이 계산을 F의 물리량이나 Joule 보존식으로 주장하지 않는다.

### B.10 영속성 및 시각화의 독립 계약

**균열 표시 [DESIGN]**

`damage`와 `crackVisual`은 별개다. 균열 표시가 시간에 따라 사라져도 `damage`가 자동 복구되지 않는다. Minecraft 기본 균열 텍스처 활용 가능성을 우선하고, 클라이언트는 서버가 보내는 **변경분 delta**만 표시한다. 추적 중인 플레이어만 동기화하며 월드 전체 블록을 매 틱 조회하지 않는다. 차원 전환·plot 추적/언로드·reconnect에서 과거 균열이 유령 표시로 남지 않아야 한다. 클라이언트는 서버 피해의 최종 판정자가 아니다.

## 부록 C. Copycats+ 호환 상세 (1.0.12 §36 계승)

사용자 확정 H/D/E 승계, T 형상 비율 및 DVT 공용 규약을 유지한다. 여기의 JAR API는 기존 고정 바이너리 조사 증거를 계승한 것으로 최신 모든 조합의 실행 검증이 아니다. 구 0.6.0 개발 시작 시점의 표현은 이력이며 0.6.2에서 새로 구현하라는 요구가 아니다.

### C.1 범위와 확정 사항

- `[USER_CONFIRMED]` PDD 0.6.0부터 Copycats+ 호환을 구현한다. 덧씌운 재질의 H(경도), D(연성), E(탄성)를 사용하고, T(파괴 임계치)는 카피캣 종류 및 실제 설치 형상의 비율로 보정한다. 0.6.0의 기존 Q-stress·단일 원장 기능을 생략하거나 이월하지 않는다.
- `[NORMATIVE]` PDD가 변경하는 대상은 실제 카피캣의 BlockState/BE/owner-local 위치다. 덧씌운 재질은 **물성의 참조 정의**이며 별도의 설치 블록이나 충격 타깃이 아니다. Sable의 질량·Collider·solver·원본 callback과 Copycats+ 자체 동작은 변경하지 않는다.
- `[NORMATIVE]` Copycats+는 선택적 호환 모드다. 미설치 시 PDD 단독 및 기존 Create/Aeronautics/Sable 구성이 정상 로드되어야 한다. DVT는 PDD 엔진을 재사용하며 별도 충돌 훅, 손상 저장소, 재질 해석기 또는 중복 Credit를 만들지 않는다.
- `[API_EVIDENCE]` 검증 대상 `copycats-3.0.11+mc.1.21.1-neoforge.jar`; SHA-256 `eab9c71e0cc133c38f1063fc9c892599207240a1f0559ce1e3ecddc4ad7aa759`; modId `copycats`; NeoForge ≥21.1.200, Create ≥6.0.8, Minecraft 1.21.1. 분석은 실제 클래스 파일 상속·메서드 descriptor·바이트코드·NBT·JSON을 읽은 정적 결과다. 실제 컴파일 및 인게임 정합성은 미검증이다.

### C.2 실제 저장·조회 경로 및 API 증거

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

### C.3 실제 소유 공간과 스냅샷 경계

`STATIC_WORLD`는 검증된 `ServerLevel`의 실제 BlockState/BE, `PLOT`은 기존 Plot owner fence 및 owner-local 접근 경로로 조회한다. Sable 2.0.6에서 확인한 `ServerSubLevel.getPlot()` → `LevelPlot.getEmbeddedLevelAccessor()` → `EmbeddedPlotLevelAccessor.getBlockEntity(BlockPos)` / `getBlockState(BlockPos)`는 입력에 Plot 중심을 더해 실제 Level을 조회한다. 회전된 외부 세계 좌표 또는 이미 중심을 더한 저장 좌표를 다시 전달하지 않는다. `NeoForgePlotGateway`, `PlotKeyCodec`, `PlotOwnerFence`의 검증된 위치/UUID/incarnation 경로를 공유한다. 읽기·쓰기 모두 loaded/owner/epoch/heatmap/split 안전 계약을 유지한다.

개발자는 `MaterialRegistry.Snapshot`, `MaterialPlanner`, F-first 노드 계획, `WorldCommitCore` 및 Plot gateway를 함께 추적한다. 1.0.12에서 분석한 과거 SHA의 `MaterialPlanner.plan()`은 `Function<String,MaterialProperties>`를 받아 `target.fingerprint()`로만 조회한다. 이 문자열 조회만으로 같은 카피캣 BlockState에 서로 다른 덧씌운 재질을 구분할 수 없다. 기존 정의별 registry는 유지하되, **검증된 실제 TargetKey 기준 불변 유효 재질 스냅샷**을 서버 단계에서 확정하는 얇은 adapter를 둔다. 실제 API 이름·콜백 시점은 해당 개발 SHA에서 확인한다.

```text
verified target/owner + bounded F graph candidate discovery (incl. neighbors)
  -> server-safe capture: actual BlockState + BE + active slot material states + shape + revision
  -> same generation definition lookup (H/T/D/E), shape + optional DVT modifier
  -> immutable owner-local effective material snapshots for every participating node
  -> F-first / parent-specific E / own E / capped Q / DamageModel / Q-stress
  -> validate same snapshot, target, owner epoch, BE and protections before mutation
```

E가 F전파 및 부모 Q 감쇠에 사용되므로 실제 재질 조회를 DamageModel 직전에만 수행해서는 안 된다. 해당 노드의 E가 최초 소비되는 시점 전에 결과를 확정한다. 직접 및 응력 이웃·DVT 외부 원인은 동일 객체의 같은 세대 스냅샷을 사용한다. 물리 콜백 또는 비서버 스레드는 BE/Level을 읽거나 변경하지 않는다. 대상 수·깊이·시한은 기존 bounded 플래너 정책을 따른다. 로드되지 않은 청크를 강제로 로드하지 않는다.

### C.4 수치 모델 및 형상 계수

단일 재질의 원본 정의 값 `H_m∈[0,255]`, `D_m,E_m∈[0,100]`, `T_m∈[1,1024]`를 사용한다. 형상 계수 `k∈(0,1]`는 카피캣 종류·설치 상태·정책으로 결정한다. `H_c=H_m`, `D_c=D_m`, `E_c=E_m`, `T_c=clamp(round(T_m*k),1,1024)`. DVT 미활성 상태에서 H/D/E를 k와 곱하지 않는다. 파괴 우선, D/K, 탄성 1회, F/Q 회계 등 기존 규범은 동일하다.

`[DERIVED][DEV_POLICY]` 0.6.0 초기 계수(이전 분석의 권장값, 사용자 승인된 물리 상수 아님): 형상 계수는 별도 PDD profile에 저장하고 변경 시 policy revision을 올린다. 고정 형상·수정 상태를 구분한다. 다른 모드의 점유/질량 JSON을 T로 오인하지 않는다.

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

철/참나무 판자 각각 0.5인 double slab: H=86, D=53, E=30, T=406. 흑요석 Byte 1개: H=239, D=0, E=0, T=123. H/D/E는 재질 특성이고 T만 형상에 따라 감소한다. 0.6.0은 전체 카피캣 좌표당 한 손상 상태/파괴 판정으로 처리한다. 부분별 파괴 및 별도 부분 손상 원장은 이 설계의 필수 목표가 아니다. 승인 없이 후속 버전 기능으로 추가하지 않는다.

`[API_EVIDENCE]` Copycats+ 3.0.11은 `data/copycats/physics_block_properties/`에 23개 Sable JSON을 포함한다. Beam/Byte `volume=.5`, Board/Pane/Catwalk `volume=.25`, Layer `volume=.125..1.0`, Half Panel `volume=0` 등은 예시다. 이는 Sable 물리 속성, PDD T의 근거가 아니다. PDD가 이 파일이나 Sable 물성/질량을 덮어쓰지 않는다.

### C.5 캐시·revision·커밋과 상태 보존

1. 기존 정적 `MaterialRegistry.Snapshot`은 definition/state별 재질 표로 유지한다. owner-local 활성 슬롯·정확한 BlockState 및 shape, policy revision, generation으로 유효 물성 lookup을 결정한다. 매 충돌마다 레시피 추론, 전체 블록 조회 또는 NBT 직렬화를 하지 않는다. 읽기 전용 map을 불변 복사하고 기존 per-tick budget을 적용한다.
2. 블록의 **정체성/생성 세대**와 **재질 revision/CAS**를 분리한다. 재질 교체만으로 실제 같은 카피캣의 damage/remainder/deformation/보강 기록이 stale로 삭제될 수 있는 단일 fingerprint 변경 설계는 금지한다. 대신 계획에 정렬된 활성 슬롯의 canonical 재질 BlockState, 형상/BlockState, material generation 및 policy revision 스냅샷을 포함하고 서버 직전 재대조한다. 실제 교체는 기존 identity 규칙으로 새 블록을 구분한다. UI/CT만 바뀌는 설정은 물성 revision에 불필요하게 포함하지 않는다.
3. 재질 제거/교체, 부분 추가/제거, 회전/변형, unload/reload, Plot lineage, 데이터팩·정책 reload에서 관련 스냅샷만 무효화한다. 슬롯/형상 변경 후 현재 누적 손상은 보존한다. 재질 교체 또는 리로드만으로 즉시 파괴하지 않고 다음 유효한 피해 사건에서 새 T를 판정한다. 과거 피해를 비율 재조정해 회복시키지 않는다.
4. 계획 중 재질/형상/revision이 달라지면 기존 ApplyId를 유지한 채 동일 Credit 내 허용된 재계획 또는 명시 unused/abort 처리한다. 이미 지출한 F/Q를 새 재질에 재발행하지 않는다. 재계획 시 E/F 경로까지 재정합하지 못한다면 안전하게 거절한다. 동기화 실패를 기본 재질로 숨기지 않는다.
5. `ICopycatBlock.onRemove()`는 `getConsumedItem()`→`Block.popResource()` 경로, 다중 재질 `onRemove()`는 `getAllConsumedItems()`→`popResource()` 경로를 갖는다. 기존 World/Plot mutation 및 vanilla/Copycats+ 드롭 계약에서 한 번만 집행한다. PDD가 재질 아이템이나 카피캣 드롭을 추가 생성하지 않는다. 원본 callback/loot/기계 동작을 테스트로 보존한다.
6. BE 보호는 전역 해제하지 않는다. 일반 장식 카피캣의 안전한 BE 상태·drop 경로를 확인해 명시 allow policy를 적용하고, 기능성 축/관/톱니/문 등은 기존 기계 보호·연결·멀티블록·owner lifecycle 검사 및 안전한 경로가 증명되는 경우만 변경한다. 확인 실패는 veto이며 거짓 성공 금지. 카피캣 손상 조회와 안전한 실제 파괴의 승인 여부를 분리한다.
7. 실제 변형 및 이동에서는 기존 원자적 MoveIntent/복구 저널 계약에 실제 BlockState, BE NBT(모든 재질/소비 아이템/기계 데이터), sparse 손상, 보강, owner identity 및 material revision을 포함한다. 이동·split·합체 과정에서 원본 `onRemove` 드롭 등 이전 부작용이 발생하지 않도록 검증한다. 검증되지 않은 BE 이동을 강행하지 않는다. 이미 적용된 상태를 crash 복구에서 재파괴·재드롭하지 않는다.

### C.6 선택적 의존성 및 개발 범위

Copycats+ JAR을 공식 릴리스 또는 제공된 해시 일치 JAR로 확보하고 대상 네임스페이스/시그니처/실제 caller를 다시 확인한다. NeoForge modId 확인 이후에만 Copycats+ 타입을 참조하는 별도 adapter를 로드한다. 공통 진입점·기본 클래스의 필드/메서드 서명 및 Mixin이 미설치 모드의 클래스를 강제 링크하지 않도록 격리한다. 기존 Gradle 설정 위에서 필요한 compileOnly/테스트 런타임 의존성 및 버전 호환성을 검증한다. Copycats+ JAR을 PDD JAR에 번들하거나 필수 runtime 의존성으로 강제하지 않는다. 라이선스·재배포 계약은 유지한다. 공개 API의 실제 서명은 정적 확인했지만 최종 의존성 해석과 게임 로딩은 사용자 검증 대상으로 구분한다. 기능이 없거나 지원되지 않는 정확한 버전은 명시적으로 보고하고 silent fallback으로 실제 물성 호환을 완료 처리하지 않는다.

### C.7 DVT 및 고글 연결

`DVT 1.0 Fracture`는 실제 카피캣 파괴 후 기존 PDD/Sable 분리 결과를 재사용한다. `DVT 2.0 Big Bang`의 기관 폭발·폭발 생존 대상과 투사체 원인 adapter도 같은 물성을 소비한다. `DVT 3.0 Reinforce`는 원본 재질 definition이 아닌 검증된 실제 카피캣 instance에 동적 보강 상태를 저장한다. 보강은 tier별 **insert(대체) 방식**으로 단순 누적 add를 사용하지 않는다. H/D/E 보강값은 기존 DVT 정책에 따라 유효 물성에 적용하고, T 보강은 보강된 full-material 기준값에 k를 적용하여 형상 비율을 유지한다(보강 수치/최고 tier는 DVT 정책 승인 대상). 고글에 원본 또는 복합 재질, 기본/유효 H/T/D/E, 형상 k, 현재 피해·잔여 T·보강 tier를 실제 owner의 서버 권위 정보로 표시한다. 서버에 없는 재질을 고글이 추정하지 않는다.

### C.8 게이트와 시험 — 0.6.0 필수, 후속 누적 회귀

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

Copycats+ 두 세션 추가 증거: A=정적 World의 흑요석 단일/반블록, 철·나무 double slab, Layer, 재질 교체 및 파괴/드롭; B=동일 구성 Plot↔World·Plot↔Plot 충돌, 재질 차이 E 전파 및 BFS 합류, HeatMap hold/split 보호, save/reload. 구조화 로그는 실제 owner·pos·state/material ids/active slots·k·H/T/D/E·generation·피해 전후/revision·거절 사유·Credit/ApplyId를 예산 안에서 출력한다. 실제 Gradle/JUnit/Actions/인게임 결과는 사용자가 제출한 근거로만 기록한다.

### C.9 출처

- 실제 제공 Copycats+ 3.0.11, Sable 2.0.6, Create 6.0.10 JAR. Copycats+ SHA-256은 §C.1 참조.
- [Copycats+ 공식 리포지토리](https://github.com/copycats-plus/copycats), [공식 변경 이력](https://github.com/copycats-plus/copycats/blob/multiloader/CHANGELOG.md).
- 사용자와 작성한 비공개 Notion 분석 `PDD/DVT — Copycats+ 3.0.11 호환 설계 및 API 분석`. 본 문서는 그 분석을 독립 규범 및 검증 계획으로 통합한다.
- `PDD-0.4.1-Blocks-Material-Sheet-T1024.csv` (실제 원본 H/T/D/E 예시); §14~16 및 부록 B의 definition 우선순위·파괴·저장 계약.

## 부록 D. 후속 버전 로드맵 및 공통 검증

모든 항목은 [DESIGN]이며 실제 완료 선언이 아니다. 0.6.2의 실제 빌드와 인게임 검증을 선행한다. 기존 버전의 실행 검증을 무조건 다시 하는 대신 변경 영향 범위에 따른 회귀를 실시한다. 과거 승인 전용 기능은 재도입하지 않는다.

### D.5 0.7.0 — World 변형 심층 회귀·검증·품질 개선

- 0.5.x에서 정의·구현된 D/K, T_before, 파괴 우선, verified direction과 기존 1~2축 1칸, 역순 vacate 의존성, 동일 Credit 예약 Q만 사용한다. 새 변형 물리 모델을 도입하지 않는다.
- World MoveIntent의 pre-image·destination CAS·BE NBT·sparse state/owner 재귀속, 실패 rollback/quarantine, 재료 revision 재검사를 강화한다. Copycat 재질·소비 아이템·보강 보존, 불확정 기능성 BE veto, 이동과 파괴/드롭 중복 방지, batch cap을 검증한다.
- 테스트: 고·저 D, 파괴 우선, 방향 tie, 빈/막힌/교차 이동, reverse order, 다중 유입, 데이터팩 변경, forced crash·restart, 장식 카피캣 위치 이전 및 재질 일치. G-DEFORM-WORLD-REGRESSION/G-CC-MOVE(해당 World 범위).

### D.6 0.7.1 — Plot 변형·회전·기계 연결 심층 회귀

- 동일 MovePlan 모델을 검증된 Plot accessor/entry에 적용한다. 실제 owner-local 위치, 90도 및 일반 회전의 방향 변환, 구조·mass/collider·HeatMap·Sable split/merge, glue/BE/기계 데이터 이전을 검증한다. 위험한 기계 상태는 veto, PDD가 Sable 내부 재조립을 강제하지 않는다.
- 중복 변형·부유 ghost state·누락 물성·이중 drop을 방지하고 0.6.1 lineage와 원자적 복구를 통합한다. Copycat의 회전 재질/slot mapping을 실제 BlockState/NBT에 따라 처리한다. 이미 소비한 Q는 재발행하지 않는다.
- 테스트: 회전 대형 Plot, 여러 owner 동시 충돌, split 중 hold, copycat shaft/pipe/door 장식 및 기능성 BE의 안전 허용/거절, 질량/Collider lifecycle, save/reopen. G-DEFORM-PLOT-REGRESSION/G-CC-MOVE.

### D.7 0.8.0 — 균열·시각화·동기화

- 서버의 실제 damage/remainder/T와 시각 `crackVisual`/fade를 분리한다. 현재 유효 T로 표시 비율을 계산하고 material revision 갱신 시 실제 손상은 유지한다. dirty-only delta, owner-local/epoch, client tracking 및 reconnect snapshot을 사용한다. 표시 페이드가 실제 피해 회복으로 작동하지 않는다.
- 카피캣 외관/연결 텍스처를 변경하지 않으며 현존 블록 표시와 Plot 좌표/회전, 재질 변경을 동기화한다. DVT 고글은 이후 이 서버 snapshot 모델 재사용. G-VIS-01/G-CC-VIS: 2-client, reconnect, fake/stale owner packet, material swap, fade 후 실제 damage 일치, 빈 update O(0).

### D.8 0.8.1 — 폭발·투사체·엔티티 등 외부 사건

- 원인별 adapter로 실제 event/parentCause/반복 callback 식별, source evidence와 차원·owner-local 타깃·유한 F/Q를 확정한다. 원래 vanilla 폭발·투사체 처리를 먼저 보존하고 실제 생존 타깃에만 별도 승인된 PDD 피해를 적용한다. 실제 질량·속도 등 증거가 없으면 승인된 source policy만 사용한다.
- 동일 MaterialSnapshot(부록 C), 단일 원장/기존 damage 및 커밋/보호/BE/drop을 재사용한다. 원인이 연쇄되어도 별도 유효한 물리 사건의 피해를 임의 제거하지 않고 같은 사건을 중복 집행하지 않는다. G-EXT-01/G-CC-EXT: 일반/카피캣 폭발 survivor, projectile, 중복 이벤트, 비접촉 Ghost의 외부 사건 별도 정책, 원본 드롭·보호 회귀.

### D.9 0.9.0 — 병목 측정 및 대형 서버 성능

- 0.3.1 이후 계측·로그를 비교하고 실제 source/callback/geometry/material lookup/F graph/Q-stress/commit/persistence/visual 지표를 구간별 계측한다. 기존 예산, deterministic backlog·TTL과 missing/unresolved unused를 보존한다. 전체 월드 scan 및 좌표별 전체 재료 복제 금지.
- Copycat은 active slot 변경 시 invalidation, 정의/shape profile 캐시, bounded map 읽기, 재사용 immutable snapshot으로 비용을 제한한다. memory leak, chunk unload, owner split, policy reload 및 대형 함선의 동일 설정 OFF/ON 테스트. 기존 optimizer·Sable 호환성은 선택적, 원본 물리 callback의 횟수/순서/반환값 변경 금지.
- G-PERF-01/G-CC-PERF: 10~15명 PvP, 대형 혼합 재질 함선, TPS/MSPT P50/P95/P99·CPU/heap/alloc/queues/hold/skip 증거 기준; 실제 폰/서버 환경 명시. 사용자 테스트 전 가상 수치를 실측으로 보고하지 않는다.

### D.10 0.9.1 RC — 통합 회귀 및 강제 종료 검수

- 모든 활성 capability의 독립·통합 tests, classpath 및 서버/클라이언트 설치 조합, Copycats+ 미설치/설치, 원본 Sable callback contract, World/Plot/split/merge/변형/폭발·투사체·시각·재질/보강·저장 복구를 한 기준 SHA에 정합화한다.
- PREPARED/DEFERRED/rollback·save/reload, 중복 ApplyId, owner/material revision race, 강제 종료, drop/BE/claim 보호를 점검한다. 미확인 기능에는 NOT_RUN/BLOCKED를 표시하고 완료로 취급하지 않는다. 실제 오류는 원인 계층에서 수정 후 전체 ZIP 재배포. G-RC-01 및 이전 전체 gate.

### D.11 1.0.0 — 공개 릴리스 및 DVT 계승

- 모든 기존 기능과 0.6.0 이후 Copycats+ 호환 회귀 통과, 안정된 설정/정책 revision/schema migration 및 사용자 가이드/지원 버전 표, 소스 ZIP/빌드 JAR·설치 안내, 실제 Actions/Gradle/JUnit/게임 기록을 정리한다. 사용자가 검증한 범위만 통과로 지칭한다. G-RELEASE-01 및 모든 gate.
- DVT 1.0 Fracture는 PDD 파괴·분리·저장과 Copycat material adapter를 그대로 승계, DVT 2.0 Big Bang은 승인된 기관/외부 폭발 origin adapter, DVT 3.0 Reinforce는 실제 타깃 고글, insert 물성 보강/형상 T 및 sparse dynamic modifier를 동일 엔진에 연결한다. DVT 범위 밖 기능을 PDD 안정 릴리스에 임의 추가하지 않는다. 상세 내용 §25 및 부록 C.7 참조.

### D.12 증거 수명과 개발 규약

#### D.12.1 증거는 '정적 사실'과 '동적 결과'로 구분

| 등급 | 출처 | 판정 가능한 것 | 판정 불가능한 것 |
|---|---|---|---|
| `ABI` | 고정 해시 JAR + `javap` | 클래스·descriptor·호출 지점·명시 분기 | 실제 게임 충돌 포괄성·좌표 정확성 |
| `SRC` | Git commit SHA + 소스 | 알고리즘 구현 존재·가드/정책/호출 연결 | 모드 로딩 성공·TPS |
| `UNIT` | 커밋별 결정론적 시험 | 순수 수식·상태 인코딩·예산 불변식 | 실제 Sable/Aeronautics 사건 전송 |
| `BUILD` | CI run/artifact hash | 소스 빌드·테스트·패키징 | 피해가 게임에 적용됐다는 사실 |
| `GAME` | 정확한 모드 조합·시나리오·원본 로그/영상 | 해당 장면에서의 실제 동작 | 다른 버전·환경 전체로의 자동 일반화 |
| `PERF` | 부하·하드웨어·설정 동반 측정 | 정의한 성능 예산에서 결과 | 모든 서버 사양에서 무조건 성능 보장 |
| `DESIGN` | 승인된 문서 | 목표·불변조건·로드맵 | 이미 구현됐다는 증거 |

`ABI`와 `SRC`는 **동일 아티팩트 해시와 호출 계약이 유지되는 범위**에서 재사용한다. `UNIT/GAME/PERF`는 테스트 대상 코드와 의존/시나리오 영향 범위가 바뀌지 않는 한 재사용 가능하다. 테스트가 불가능한 상황은 `NOT_RUN`이지 `PASS`가 아니다.

#### D.12.2 검증 재실행을 허용하는 트리거 — 이 밖의 단순 '문서가 오래됨'은 트리거 아님

- 고정 JAR 버전/해시 변경, 콜백 메서드 또는 JVM descriptor 변경, Mixin 주입 실패.
- **실제 Git 코드**가 테스트된 경로를 변경함(메서드 구현·좌표 변환·물성·저장 형식·스레드/커밋·패킷·옵티마이저 어댑터).
- 새로운 충돌 타입/새 재료 source/새 타깃 공간 등 기존 테스트와 **범위가 다른** 입력 도입.
- 동일 조건에서 관측한 재현 가능 버그, 월드 무결성 위반, 새 모드와의 Mixin 충돌.
- CI/재현 로그에서 기존 게이트의 직접 실패 증거.

반대로 아래 사유만으로는 **재검증 릴리스 금지**: 과거 초안에 '미검증'이라는 문장이 있음, 다른 버전의 릴리스 노트가 진단 상태였음, 새 ChatGPT 대화에 로그가 안 붙어 있음, 이미 검증된 API를 모델이 모르겠다고 함. 근거가 현재 대화에 없으면 GitHub 누적 증거를 조회하고 검증 기록의 **해시·범위·조건을 비교**한다. 못 찾으면 `UNKNOWN`으로 기록하고, 새 버전 목표 구현에 필요한 최소 범위 내에서만 사실 확인을 한다.

#### D.12.3 검증 장부 스키마(설계 본문 밖에 둔다)

```yaml
requirement_id: PDD-COL-02
build_version: 0.3.0
commit_sha: <40-character-sha>
dependency_hashes: {sable: <sha256>, aeronautics: <sha256>}
evidence_type: UNIT | BUILD | GAME | ABI | SRC | PERF
scenario_id: SHIP_TERRAIN_ORDINARY
result: PASS | FAIL | BLOCKED | NOT_RUN
source_paths: [path/to/file.java]
artifact_url_or_log_path: path/to/evidence
checked_at_utc: <timestamp>
assumptions: [coordinate_transform_generation, physics_callback_phase]
```

장부는 `docs/verification/`에 기계 파싱 가능한 YAML/JSON으로 보관하거나 GitHub 이슈/액션 아티팩트를 연결한다. 새 버전이 만들어지면 장부만 추가하고 **설계서 버전은 그대로 유지**한다. 이슈가 `closed`인지보다 **승인 기준을 실제로 충족했는지**를 우선한다.

### D.13 외부 사건 및 DVT 범위

**외부 사건의 원인 공유·독립성**

실제 vanilla explosion은 기존 게임 파괴 결과를 유지한다. PDD는 원본 결과가 확정된 뒤 살아남은 검증 대상에만 추가 Credit를 부여한다. 투사체·엔티티·DVT 기관 고장은 각각 **실제 서버 측 원인**과 고유 ID가 필요하다. 원인 간 전파는 `parentCauseGroup`으로 추적하지만, 독립 사건까지 무조건 삭제하거나 복제하지 않는다. 공통 Material/Commit/State 코어 재사용. 관련 공식 hook의 이벤트 순서와 라이프사이클은 해당 기능 구현 시 대상 모드/NeoForge 실제 API로 확인한다.


- `DamageSource.VANILLA_EXPLOSION`: vanilla/기존 Aeronautics 폭발의 실제 파괴 결과를 우선 존중한다. 살아남은 블록/물리 구조물에 대한 PDD 추가 손상만 `sourceBudgetId`로 전달한다. 같은 블록의 중복 드롭·중복 파괴 금지.
- `DamageSource.PROJECTILE`: 물리적 속도·질량 정보가 신뢰 가능하면 정규화 예산으로 처리하고, 없으면 **명시적 정책 변환 함수**(`gameDamage→PddEnergyProxy`)를 사용한다. 게임의 health damage 수치를 SI 충돌 에너지로 오인하지 않는다.
- `DamageSource.ENTITY_HIT`: 투사체와 동일한 보호·인과 추적을 적용하되, 모든 일반 생물의 피격이 자동으로 물리 구조물 전체 충격이라는 가정을 금한다.
- 위 source는 각자 이벤트 ID를 가진다. `DamageSource.SABLE_COLLISION`의 동일 사건이 폭발 이벤트를 추가 발생시킨 경우에는 인과 연쇄 ID를 연결하여 예산 소유권을 분리한다.
- **PDD 1.0 범위:** 기본 폭발 잔여 손상, 일반 투사체/엔티티의 블록 피해 통합. **DVT 2.0 범위:** 작동 중 연료기관 충격→폭발, 함선 전체 질량에 따른 *별도* damage amplifier. 엔진 작동 판정과 추가 에너지 생성은 PDD 1.0에서 구현 금지.

**DVT 공통 계산 재사용**

DVT 1.0 Fracture는 PDD의 손상·Stress·Sable split 결과를 재사용한다. DVT 2.0 Big Bang은 고유 기관 폭발 원인·연쇄 상한·기존 폭발 후 survivors를 사용한다. DVT 3.0 Reinforce는 H/T/D/E에 대한 overlay Snapshot으로 작동하며 손상 원장을 다시 만들지 않는다. 외부 의존성 없는 PDD 단독 로드는 항상 요구된다. 새 DVT 전용 충돌 hook/Material damage engine/Commit ledger를 만들지 않는다(§25).


**핵심 결정:** DVT는 Rapier의 `solver J`나 ω를 요구하는 프레임워크가 아니라 **PDD의 game-budget/material/damage/deform/commit 엔진을 재사용하는 게임 시스템**이다. DVT 1/2/3 전체에 공통으로 필수인 것은 `(sourceKind, sourceCauseId, target, Q_game, materialContext, serverCommitEpoch)`이며 source별 물리 값은 입력 어댑터 안에 남긴다.

```java
// 규범적 계약; 현재 컴파일 가능한 외부 Java API의 선언이 아님.
record DamageSource(String kind, String id, long epoch, String causeGroup,
                    String quality, Object sourceMetric) {}
record TargetKey(String dimension,String ownerKind,String stableOwnerId,
                 long ownerGeneration,long blockPos,long blockFingerprint) {}
record BudgetCredit(DamageSource source,TargetKey target,double gameQ) {}
interface SourceBudgetAdapter { /* evidence -> bounded BudgetCredit or rejection */ }
interface MaterialResolver   { /* definition/cache + state/DVT modifier -> H/T/D/E */ }
interface DamagePlanner     { /* BudgetCredit + material + sparse state -> intents */ }
interface SafeCommitter     { /* validated world/plot mutation, BE/claim/rollback */ }
```

- **DVT 1.0 Fracture:** PDD 1.0 damage/plastic/stress/fracture/sparse-save/UI를 호출하거나 통합한다. 별도 collision resolver, own physics solver, double ledger 작성 금지.
- **DVT 2.0 Big Bang:** 기관/연료 폭발 조건은 `EngineFailureSource` → 게임 예산 정규화 → PDD planner. 기관 이력/연료 상태/실제 mass의 선택적 계수는 DVT 전용이며 raw Sable impulse가 필요 없다. 이벤트 규모/연쇄 보호는 bounded cause-group 원장으로 해결.
- **DVT 3.0 Reinforce:** 재료 오버라이드, 부식/수분/보강 효과는 `MaterialModifier`의 DVT 소유 정의 및 블록별 dynamic state로 반영. Sable mass/collider 변경을 요구할 때만 별도 승인된 physics lifecycle adapter를 호출. 서버 snapshot/rollback 및 이미 있는 block property와 충돌 시 precedence를 명시.
- `DamageSource` 원천은 collision뿐 아니라 `vanilla explosion`, `projectile`, `entity`, DVT engine failure도 허용한다. 게임 Q와 material accounting이 공통 단위이므로 **모든 추가 source에 Sable 접점/법선을 요구하지 않는다**.
- 정의별 material과 블록별 dynamic damage/state 분리, callback/event effect의 생명주기 격리, source별 유한 budget을 향후 전체 DVT 빌드가 그대로 사용한다.

## 부록 E. 원본 근거와 현행 검증 상태

- 입력 IDS 1.0.12 전체(첨부 파일); 현행 설계의 H/T/D/E, F-first, 저장·변형·Copycats+·DVT·로드맵을 계승하고, 대체된 승인 알고리즘의 본문과 과거 구현 현황은 이 개정본에서 재수록하지 않는다. 원래 역사적 분석은 기존 파일에 보존한다.
- 0.6.2-buildFix ZIP의 `docs/PDD-1.0.20-Integrated-Design-Specification.md`, `docs/PDD-RELEASE-VERIFICATION-RULES.md`, `docs/verification/PDD-0.6.2-REWORK.md`, `docs/verification/SOURCE-CHANGES.tsv`.
- 실제 핵심 경로: `src/main/java/com/physicaldestroydeform/` 아래 `PhysicalDestroyDeform.java`, `mixin/SableStepSnapshotMixin.java`, `collision/MomentumStepCapture.java`, `MomentumContactMath.java`, `MomentumContactRecovery.java`, `MomentumImpactSolver.java`, `MomentumPeakWindow.java`, `MomentumRuntimeBridge.java`, `GameImpactCredit.java`, `ContactCreditLedger.java`, `ForcePropagation.java`, `stress/StressPropagation.java`, `StressRuntime.java`, `StressReservationJournal.java`, `DamageModel.java`, `diagnostics/LogSelection.java`. 각 파일의 경로는 해당 패키지 하위로 해석한다.
- 수정 테스트: `src/test/java/com/physicaldestroydeform/diagnostics/StabilizerLogStartupTest.java`. buildFix에서 실제 기능 파일 변경 없음.
- [기준 GitHub main 커밋](https://github.com/kkddee0607/Create-Aeronautics-Pysical-Destructive-and-Deforming/commit/9b784f3b5adb193d3b18f7582ebf642ddee30f70), [실제 실패 Actions](https://github.com/kkddee0607/Create-Aeronautics-Pysical-Destructive-and-Deforming/actions/runs/47510605960/job/145644756206).

| 검증 | 상태 |
|---|---|
| 현행 0.6.2 소스 경로 존재 및 문서 대조 | SRC 확인 |
| buildFix의 정적 계약 검사 | 기존 보고 15/15; 이번 문서 개정은 별도 |
| 기준 main compileJava / processResources | 실제 성공 |
| 기준 main compileTestJava | 실제 실패(3개 오류) |
| buildFix compileTestJava / JUnit / build / Actions | 미검증 |
| 인게임 정지·접지 피격·충돌·Stress·변형·저장 | 미검증 |
| 외력/조인트 분리 및 유일한 J 역산 | 미확정 |

**최종 원칙:** 이 문서의 생성이 기능 구현이나 합격의 증거는 아니다. 현재 구현의 제한을 숨기지 않고 실제 로그와 변화로 다음 개발을 결정한다. 문서 업데이트만으로 게임 상수나 원장/저장 revision을 변경하지 않는다.
