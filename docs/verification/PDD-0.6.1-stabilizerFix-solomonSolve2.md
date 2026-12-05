# PDD 0.6.1-stabilizerFix-solomonSolve2 검증 보고서

## 기준 및 실제 오류
- main `4c28ca213e53eba9f169546e433f3f666f96e758`, Git tree `eb28a6922c253433939caed9cf409e6ebc5d7d3e`.
- 입력 ZIP 500파일, 8,642,026바이트. Git blob bytes와 mode로 재구성한 root tree SHA가 정확히 일치, CRC PASS.
- Actions https://github.com/kkddee0607/Create-Aeronautics-Pysical-Destructive-and-Deforming/actions/runs/47109971703 : compileJava 성공, processResources 성공, compileTestJava 실패. SolomonSolveTest.java:16에서 Decision/Reason 양쪽 wildcard import 충돌 4건. JUnit 미실행, JAR 미생성.

## 구현
- Decision/Reason 명시 import. 중복 wildcard에 대한 정적 배포 검사 추가.
- SHADOW enum, 비교/가상 승인 및 피해 미리보기 원장, 분리 사다리, 후보 탐색, R4 추측 런타임 스캔, 비교 전용 SAT 진단, 미보정 threshold 및 peek 제거.
- 기본 EXPERIMENTAL 실제 기능, 보정 부족 시 기본 partialAuthority의 기존 DCRT/SAT 승인 경로. 명시 LEGACY는 실제 호환 피해 경로. 구 SHADOW 문자열은 LEGACY로 해석. 실제 승인 증거, F/Q, Stress, 저장/변형/Lineage 안전성 유지.
- 진단은 실제 Credit 기록 및 물리 보정 표본에 한정. 실제 피해 원장/영수증은 삭제하지 않음. 기존 preview 파일 자동 삭제 없음. MaterialPlanner 등 순수 기하·물성/경계 안전 시험 유틸은 런타임 병렬 평가와 달라 유지.

## 검증 및 배포 직전 규약
- 기존 1117개 중 삭제/교체된 가상 기능 전용 19개 제외: 가상 피해 ledger 6, checkpoint 2, preview 설정 1, 비교용 pose SAT 3, 가상 ImpactBudgetLedger 6, 가상 위조 영수증 1. 실제 Authority 테스트 2개는 ImpactAuthorityTest로 유지. 실제 회귀 2개 추가 → 1100 @Test, 159 테스트 파일.
- 미보정 비교의 수치 fixture를 명시적 합성 보정값으로 변경. 기존 실제 수학 계약 및 기대값 유지. 생산 물리값은 추가/수정하지 않음.
- Gradle 기존 full 및 focused ON/OFF의 과거 회귀는 LEGACY를 명시하고, 신규 실제 기능은 EXPERIMENTAL override로 검사. 실제 모드 전용 JVM solomonSolve2ActualTest 추가, check 및 solomonSolve2Check 연결. 기존 workflow/Wrapper/의존성 유지.
- Java 21 파싱 317개 파일, 오류 0. 타입 확인의 범위는 실제 실패 import 및 변경 심벌/호출/테스트의 정적 대조; 전체 classpath 타입 컴파일 아님.
- 두 static contract PASS. 선언 개수, 버전, import, focused 클래스 존재 및 retired 참조 검사 PASS.
- Sable 2.0.6, Create 6.0.10, Aeronautics 1.3.2 JAR CRC PASS. 이번 변경에 신규 외부 API 호출 없음. 기존 실제 의존성 해석은 사용자 Gradle 검증 대상.
- AI 실제 Gradle/JUnit/Actions/인게임 실행 없음. 미검증. 사용자 `./gradlew clean test --no-daemon`, `./gradlew build --no-daemon`. 실제 테스트 통과를 보장하지 않음.
- 필수 배포 검증 규약: docs/PDD-RELEASE-VERIFICATION-RULES.md. 향후 소스-설계-테스트-Gradle 최종 동기화 기준 명문화.

## 변경 파일
수정 27, 추가 4, 삭제 7. 총 497 파일.

### 수정
- `README.md`
- `build.gradle`
- `scripts/check-duperfix-contract.py`
- `scripts/check-superfix-assertions.py`
- `src/main/java/com/physicaldestroydeform/PhysicalDestroyDeform.java`
- `src/main/java/com/physicaldestroydeform/collision/ContactPoseDiagnostics.java`
- `src/main/java/com/physicaldestroydeform/collision/NativeEffectDirection.java`
- `src/main/java/com/physicaldestroydeform/collision/RealFixRuntimeBridge.java`
- `src/main/java/com/physicaldestroydeform/collision/RootFix3Continuity.java`
- `src/main/java/com/physicaldestroydeform/collision/RootFix3Evaluator.java`
- `src/main/java/com/physicaldestroydeform/collision/RootFix3Mode.java`
- `src/main/java/com/physicaldestroydeform/collision/RootFix3Settings.java`
- `src/main/java/com/physicaldestroydeform/collision/SableContactRegions.java`
- `src/main/java/com/physicaldestroydeform/collision/StabilizerRegionClassifier.java`
- `src/main/java/com/physicaldestroydeform/collision/StabilizerSettings.java`
- `src/main/java/com/physicaldestroydeform/diagnostics/LogSelection.java`
- `src/main/resources/META-INF/neoforge.mods.toml`
- `src/test/java/com/physicaldestroydeform/collision/CollisionDiagnosticSamplingTest.java`
- `src/test/java/com/physicaldestroydeform/collision/RootFix3ContinuityTest.java`
- `src/test/java/com/physicaldestroydeform/collision/RootFix3Fix2RegressionTest.java`
- `src/test/java/com/physicaldestroydeform/collision/RootFix3Fix3RegressionTest.java`
- `src/test/java/com/physicaldestroydeform/collision/RootFix3FixScenarioTest.java`
- `src/test/java/com/physicaldestroydeform/collision/RootFix3InfrastructureTest.java`
- `src/test/java/com/physicaldestroydeform/collision/RootFix3LatestMainDefectTest.java`
- `src/test/java/com/physicaldestroydeform/collision/SolomonSolveTest.java`
- `src/test/java/com/physicaldestroydeform/collision/StabilizerNormalFaceTest.java`
- `src/test/java/com/physicaldestroydeform/collision/StabilizerSettingsTest.java`

### 추가
- `docs/PDD-1.0.15-Integrated-Design-Specification.md`
- `docs/PDD-RELEASE-VERIFICATION-RULES.md`
- `docs/verification/PDD-0.6.1-stabilizerFix-solomonSolve2.md`
- `src/test/java/com/physicaldestroydeform/collision/ImpactAuthorityTest.java`

### 삭제
- `src/main/java/com/physicaldestroydeform/collision/ImpactBudgetLedger.java`
- `src/main/java/com/physicaldestroydeform/material/PreviewDamageLedger.java`
- `src/main/java/com/physicaldestroydeform/state/PreviewCheckpoint.java`
- `src/test/java/com/physicaldestroydeform/collision/ContactPoseDiagnosticsTest.java`
- `src/test/java/com/physicaldestroydeform/collision/ImpactAuthorityLedgerTest.java`
- `src/test/java/com/physicaldestroydeform/material/PreviewDamageLedgerTest.java`
- `src/test/java/com/physicaldestroydeform/state/PreviewCheckpointTest.java`

## 사용자 인게임 검증
```
-Dpdd.rootfix3.mode=EXPERIMENTAL -Dpdd.logs=ALL -Dpdd.rog.enabled=true -Dpdd.diagnostics.mode=DEBUG -Dpdd.rootfix3.diagnostics=true -Dpdd.rog.maxPerTick=192 -Dpdd.rog.maxCharsPerTick=131072 -Dpdd.rootfix3.summaryTicks=200
```
기존 모드 SHADOW/preview 인수 제거, 백업 월드 사용. 보정값/attestation 임의 설정 금지. 시작 EXPERIMENTAL / solomonAuthority=true, 미보정이면 NONE_FALLBACK_TO_VERIFIED_DCRT. [PDD-ROOTFIX3-ACTUAL], ROG 실제 Credit/F/Q/Stress 및 변경 Receipt 확인. 1차 평면·대각선·Plot 접지/공중 충돌, 2차 정지·재충돌·다중 방향 시험. 정지 반복 피해 및 중복 발행 0, 실제 회계 오차 허용범위 내, 파괴/변형 대상 유효성 확인. 정상 종료 후 전체 latest.log 제출.

## 한계
미보정 회전·저속 충격의 독립 승인, Native 100 record 제한 및 정확한 substep 부재, 완전한 지속 접촉 전달 및 다중 경로 Stress 재정산/저장 이하 미소량 누적은 기존 미해결 사항이다. 이번 변경으로 해결했다고 주장하지 않는다.
