# PDD 0.6.1-rootFix3 — 개발 및 검증 인계

## 0. 기준·검증 상태

- 2026-12-02 GitHub main `e9a31084756c5bcdba226329bd6015e103b128b1`; 사용자 첨부 전체 ZIP rootFix-rogFix, 455개 파일 6,946,658 bytes. 기준 Git Tree 전체 455개 확인, 기존 핵심 Git Blob SHA 대조.
- IDS 1.0.11 전체 승계 → `docs/PDD-1.0.12-Integrated-Design-Specification.md`에 신규 우선 계약 추가.
- Sable 2.0.6 JAR `SubLevelPhysicsSystem` 바이트코드의 `physicsTick(0.05/substepsPerTick)` 및 `getPartialPhysicsTick` 확인. `PhysicsConfigData.substepsPerTick` public int 확인. 단 raw velocity 단위, angular frame, Native solver substep 번호/skin은 미확정.
- NeoForge 21.1.228, Create 6.0.10, Aeronautics 1.3.2, Copycats 3.0.11 기 확보 JAR 대상. Sable 의존 API 컴파일 클래스패스는 기존 Gradle 설정 유지.
- **실제 Gradle, compileJava, compileTestJava, JUnit, build, Actions, 게임 실행 모두 미검증.** AI는 실행하지 않았다. `python scripts/check-duperfix-contract.py`, `python scripts/check-superfix-assertions.py` 정적 배선 확인만 수행.

## 1. 변경한 알고리즘

- `RootFix3PreHistory`: 동적 `substepsPerTick`를 가진 PRE snapshot 최근 3 게임 틱 및 최대 2048개 고정 크기 Ring. Copycat/Plot 전체 Shape 복사는 수행하지 않는다.
- `RootFix3ShapeRevision`: 블록 변경 콜백에서 전역 revision 증가. Native collider와 엔티티 형상 변화를 완전히 추적하는 것은 아니므로 미확정 상태를 따로 보고한다.
- `RootFix3Probe`: 원본 Native owner-local 기록 및 현재 R2에서 직접 확인한 원본 Witness voxel collision boxes를 시계열 PRE Pose에 투영한다. 동일한 증거에서 양측 gap, 선속도 closing 및 회전 접점 속도, COM 기반 선형 이동 오차, Quaternion 기반 각도 변화 오차를 계산한다.
- `RootFix3Continuity`: 1/32 gap 대신 실제 분리+수렴 gap+접근+도착 검증. PRE 누락/순서 변경/shape revision 변경/과거 증거 소비/미세 분리/접근 부족/장치 시간 결손은 각각 별도 거절·불확정 처리. 같은 Pair의 Region별 독립 ledger.
- `RootFix3Evaluator`: SHADOW에서 Legacy 상태를 건드리지 않는 별도 Ring/판정/가상 소비 장부/예산. 포화된 Native record를 추측으로 복구하지 않음. 기록당 witness cells 제한, 전체 SHADOW tick 작업 제한.
- `DcrtContactBatch.select` 원본 시그니처를 보존하고 새 증명 매개변수를 가진 overload 추가. LEGACY는 원래 규약, EXPERIMENTAL만 1/32 PRE-gap을 연속 증명으로 대체하고 Effect normal에 대한 모든 PRE 회전 동일 검사 대신 Native Effect normal 검증 + 연속 움직임/도착 확인을 사용한다. Native opposing normal 0.98 기준 유지. R2 exact/direct audit 및 해당 계약 유지.
- `RealFixRuntimeBridge`: 세 가지 실행 모드 판정 라우팅, LEGACY 원본 Impact Credit, SHADOW 독립 실행, EXPERIMENTAL 조건 미충족 시 Q=0. 기존 2-frame F, 측별 Credit/Q, Stress, Commit, WAL/Receipt 처리 변경 없음.
- `PhysicalDestroyDeform`: 서버 시작·종료 시 모드 및 증거 예산 요약.
- 기존 JUnit 삭제·비활성화 없음. 신규 순수 증명 및 고정 예산 테스트 49개 추가(`@Test` 소스 960→1009개). **테스트 성공을 의미하지 않는다.**

## 2. 서버 설정과 활성화 제한

### 안전한 기본 모드 (SHADOW)

```text
-Dpdd.rootfix3.mode=SHADOW
-Dpdd.logs=contact,native,force,stress,commit
-Dpdd.diagnostics.mode=DEBUG
```

실제 게임 승인·Credit·F/Q/저장·월드 변경은 rootFix-rogFix와 같은 LEGACY 로직만 사용한다. 신규 독립 판정은 비교 기록만 남긴다. 기본 물리 관련 설정 `contactTolerance`, `minimumSeparation`, `linearResidualLimit`, `angularResidualLimit`은 `NaN`(미설정)이며, 신규 경로 승인 없이 gap 분포/시간·속도 진단만 모은다. 검증된 값이 없다면 `[PDD-ROOTFIX3-COMPARE] ... NEW_UNCERTAIN`이 정상이다.

### 기존 동작으로 복귀

```text
-Dpdd.rootfix3.mode=LEGACY
```

신규 Ring/SHADOW 판정을 실행하지 않는다. 서버 재시작 후 적용. 설정값은 서버 시작 시 고정된다.

### 신규 피해 승인 실험 (사전 검증 완료 조건에서만)

```text
-Dpdd.rootfix3.mode=EXPERIMENTAL
-Dpdd.rootfix3.contactTolerance=<실측값>
-Dpdd.rootfix3.minimumSeparation=<실측값>
-Dpdd.rootfix3.linearResidualLimit=<실측값>
-Dpdd.rootfix3.angularResidualLimit=<실측값>
-Dpdd.rootfix3.skinVerified=true
-Dpdd.rootfix3.velocityVerified=true
-Dpdd.rootfix3.angularFrameVerified=true
-Dpdd.rootfix3.shapeMutationCoverageVerified=true
-Dpdd.rootfix3.operatorApproved=true
```

**위 값은 예시 형식일 뿐 실측값은 제공되지 않았다.** 특히 Native collider generation, contact skin 및 속도 검증이 없기 때문에 이 설정을 현재 사실인 것처럼 참으로 입력해서는 안 된다. 임의 설정으로 `operatorApproved`를 true로 바꾸는 행위는 검증이 아니다. 미검증 상태에는 `ROOTFIX3_UNVERIFIED_...`로 피해 0 처리된다.

## 3. 두 번의 인게임 시험

### 1차 — SHADOW; 통제 조건·Marker

같은 월드, 같은 구조물/블록 물성, 동일 Sable 설정으로 각각 이름을 붙여 `[T01] START` 시간 기록 후 `[T01] END` 시간 기록(운영자 콘솔 메시지 또는 로그에 시간 표시). 순서:

1. T01: 바닥에 Plot 정지 10초, T02: 지속 압착 10초, T03: 벽면 미끄러짐 10초.
2. T04: 저속 World–Plot 접근·접촉, T05: 고속 World–Plot, T06: Plot–Plot, T07: 회전 Plot–Plot.
3. T08: 동일 Pair를 분리시켰다가 다시 충돌 3회, T09: 접지 중 Plot에 다른 Plot의 충격 3회.

기대: 실제 LEGACY Credit/2-frame F/Q/피해량은 rootFix-rogFix와 같음. 정지/압착/미끄러짐에서 신규 `APPROVED` 없음(문턱 검증 전은 `NEW_UNCERTAIN`). 이동량·속도 raw·dt·회전 delta 오차, Native normal 양측 내적, gap 분포 및 제한 예산을 관측. 필요한 제출물: `latest.log`, 종료 `[PDD-ROOTFIX3] phase=STOP`, `[PDD-ROOTFIX3-COMPARE]`, `[PDD-ROG-REJECT] phase=STOP`, 사건 시작/종료 시각, JVM flags, mod 목록/버전, 충돌 영상 또는 좌표/속도. 포화된 Native 분량이나 정보 없는 분리 기록을 새 충격으로 확정하지 않는다.

### 2차 — EXPERIMENTAL; 1차 통과시에만

동일한 장면과 물성을 재현. T11 첫 충돌, T12 분리/재충돌, T13 회전, T14 Region 독립 충돌, T15 정지/지속 압착·미끄러짐, T16 실제 블록 균열/손상·변형/파괴, T17 저장/재접속/복구/정상 종료. 

성공 기준: 실제 신규 충격 1건당 같은 Pair·틱에서 1 Credit 이하, 동일 Episode 중복 0, 정확한 2-frame F peak 봉인, F/Q 측별 회계, Stress S1과 기존 저장 영속 계약 정상, 정지·압착 중에는 새로운 피해 0. 원본 콜백 횟수/순서/반환과 Native 처리는 불변. 실패 기준: 크래시/오배정/중복/UNKNOWN에서 피해/소비된 증거 재사용/비정상 튕김. 1차에서 필수 검증 근거 부족 시 2차 실행 금지.

## 4. 알려진 미확정 위험

- SHADOW는 독립 승인 판단일 뿐 완전한 별도 물리 세계 재시뮬레이션이 아니다.
- Per-Pair Native 관측 독립화와 native substep 번호 확보는 구현되지 않았다.
- Sable skin·solver 오차·원시 velocity 단위·각속도 frame/COM 및 collider shape generation은 실제 추가 검증이 필요하다.
- 모드 실험 경로도 후속 직접 대상의 일부 PRE 방향/증명 조건이 남아 있을 수 있다. 민감한 회전·복합 접촉의 부정확 판정/UNKNOWN을 인게임으로 확인한다.
- 실제 JVM JUnit 전체 테스트는 사용자 실행 대상. 예상값을 테스트에 맞추도록 생산 로직을 임의로 조정해서는 안 된다.

## 5. 사용자 실행 명령

```bash
./gradlew clean test --no-daemon
./gradlew build --no-daemon
```

필요 시 `./gradlew rootFix3Check --no-daemon` 및 `./gradlew dependencies --configuration testRuntimeClasspath` 확인. GitHub Actions는 GitHub 업로드·Apply 이후 사용자만 실행한다.
