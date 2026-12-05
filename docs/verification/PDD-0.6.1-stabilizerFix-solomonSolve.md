# PDD-0.6.1-stabilizerFix-solomonSolve — 개발 검증 후보 보고서

## 1. 기준 및 무결성
- 기준 SHA: `6e5a94556784740ab22cf390121b89da92265b40` / tree `e47e3aa03b6fbb9f1b1f227a33c9e216cfc74b28`.
- 원본 497개 파일, 8,160,374 bytes, 경로·Git mode·Blob SHA 기반 지문 `2a29f897`. GitHub connector로 최신 tree와 변경 파일을 확인했으며, DNS 실패로 기존 정확한 ZIP + GitHub blob 복원을 사용했다. 원본 지문 일치.
- 기준 Actions run 47093012726, job 144206627325: 1,102/1,102 성공. 이것은 **기준 버전만의 결과**다.
- 새 버전: 기존 24개 수정, 신규 3개, 삭제 0개. 전체 소스 500개.
- 전체 IDS 1.0.14 §44 및 역사적 원문 보존. 원격 파일/브랜치/Actions 변경 없음.

## 2. 구현/미완료
- 실제 EXP에서 SAT 분리 대안, 독립 지역 증거 검증, 미완료 원본 증거 보존, 제한적 직접 손상 권한, 복수 exact 면, 후단 소량 Q, 방향 합성 구분, S2 source·수용자 일치, 진단 기본값을 연결했다.
- 1/32, 0.15, 0.25 등 물리값을 임의 변경하지 않았다. 실제 기존 충돌 승인과 검증된 기하 경로는 보존하며 미보정 연속 PRE는 비교 전용이다. 단일 실제 `ContactCreditLedger` 유지.
- 회전-only·저속 신규 승인, 모든 provisional 승인 실제 전환, 완전 다중 깊이 Stress 재정산, 동일 Pair 복합 원인의 causal transfer, 부분 실제 지급 후 이어지는 잔여 지급, sub-quantum 영속 누적, exhaustive 사문화 판정은 미완료. 소재 전달률은 유지. 전체 해결 완료판이 아니다.
- 기존 안전/호환 테스트는 삭제할 정당한 근거가 없으므로 모두 유지했다. 기존 1,102 + 신규 15 = 1,117 @Test 선언(162개 테스트 파일). 버전·Gradle 집중 ON/OFF 및 정적 기대 수 업데이트.

## 3. 검증
- Sable 2.0.6 / Create 6.0.10 / Aeronautics 1.3.2 bundled / Copycats+ 3.0.11 JAR CRC 확인. Sable PhysicsPipeline 시그니처 javap 확인. 새로운 외부 호출, 추가 Native clearCollisions 또는 callback 변경 없음. 외부 의존성 해석 자체는 사용자 빌드에서 검증한다.
- `python scripts/check-duperfix-contract.py`: PASS.
- `python scripts/check-superfix-assertions.py`: PASS.
- Java 21 JavacTask.parse(): 323 Java 파일, 구문 오류 0; 타입 해석·컴파일이 아니다.
- 실제 compileJava/compileTestJava/processResources/JUnit/jar/clean test/build/Actions/인게임: 신규 버전 미실행·미검증. 구문·정적 점검을 빌드 성공으로 해석하지 말 것.
- 예상 게임 사례: 동일 지역 승인·거절 충돌이면 해당 지역만 보류; 다른 지역 승인 유지. 미완료 보고서 지급 금지. SAT 하한이 1/32 이하/불명일 때 대체 분리 실패. 실제 사건에서 소수 Q 지분 보존. 원인당 중복 지급 없음. 테스트 선언의 기대값은 이러한 변경에 맞추며 기존 유효 계약 테스트 보존.

## 4. Apply 및 사용자 시험
전체 ZIP의 루트에 Gradle과 src가 있으며 .github, incoming, gradlew, gradlew.bat, gradle은 Apply 보호 경로와 일치하도록 보존했다. 백업 월드, 기존 PDD JAR 제거 후 단일 신규 JAR 사용.

```sh
./gradlew clean test --no-daemon
./gradlew build --no-daemon
```

실제 적용 1차 JVM:

```
-Dpdd.rootfix3.mode=EXPERIMENTAL -Dpdd.logs=ALL -Dpdd.rog.enabled=true -Dpdd.diagnostics.mode=DEBUG -Dpdd.rootfix3.diagnostics=true -Dpdd.rog.maxPerTick=192 -Dpdd.rog.maxCharsPerTick=131072 -Dpdd.rootfix3.summaryTicks=200
```

기존 SHADOW 기록과 동일한 구조·충돌 조건으로 World–Plot 넓은 면, 공중/접지 Plot–Plot, 비스듬한 접촉, 정지·미끄러짐을 시험한다. 시작 `mode=EXPERIMENTAL`, `solomonAuthority=true`, 채널과 diagnostics 활성 여부를 확인한다. 미보정 상태에서 `PROVISIONAL_COMPARISON_ONLY`는 정상이다. `SOLOMON_SAT_GAP`, `SOLOMON_DIRECT_ONLY`, `SOLOMON_TRANSFERRED_F` 발생 여부와 CREDIT, F/Q, 실제 블록 Receipt, Stress 및 성능을 함께 확인한다. 로그 미발생만으로 기능 실패라고 단정하지 않는다.

2차 시험은 저장·재접속 후 동일 접촉 반복, 새로운 분리·재충돌, 다방향 충격과 Stress 경로, 소유자 변화의 중복/유실 여부에 집중한다. 정지 접촉 반복 신규 Q=0, 동일 원인 중복 Credit=0, F/Q 회계 유지, 타 owner 오파괴 없음, 월드 정상 저장을 확인한다. 전후 heap, 틱/작업 상한, 차단 사유와 전체 latest.log를 제출한다. 실제 성능 또는 자연스러운 파괴를 사전 보장하지 않는다. 검증되지 않은 `operatorApproved`, velocity/skin/angular flags나 임의 보정값은 추가하지 않는다.

## 5. 변경 파일
- README.md
- build.gradle
- docs/PDD-1.0.14-Integrated-Design-Specification.md
- docs/verification/PDD-0.6.1-stabilizerFix-solomonSolve.md
- scripts/check-duperfix-contract.py
- src/main/java/com/physicaldestroydeform/PhysicalDestroyDeform.java
- src/main/java/com/physicaldestroydeform/collision/BilateralContactSurface.java
- src/main/java/com/physicaldestroydeform/collision/ContactCreditLedger.java
- src/main/java/com/physicaldestroydeform/collision/DcrtContactBatch.java
- src/main/java/com/physicaldestroydeform/collision/ForcePropagation.java
- src/main/java/com/physicaldestroydeform/collision/ImpactAuthority.java
- src/main/java/com/physicaldestroydeform/collision/ImpactBudgetLedger.java
- src/main/java/com/physicaldestroydeform/collision/ImpactToken.java
- src/main/java/com/physicaldestroydeform/collision/RealFixRuntimeBridge.java
- src/main/java/com/physicaldestroydeform/collision/RootFix3Evaluator.java
- src/main/java/com/physicaldestroydeform/collision/SableContactRegions.java
- src/main/java/com/physicaldestroydeform/collision/StabilizerContactBatch.java
- src/main/java/com/physicaldestroydeform/collision/StabilizerMotion.java
- src/main/java/com/physicaldestroydeform/collision/StabilizerSettings.java
- src/main/java/com/physicaldestroydeform/diagnostics/LogSelection.java
- src/main/java/com/physicaldestroydeform/plot/PlotIntentMapper.java
- src/main/java/com/physicaldestroydeform/stress/StressPropagation.java
- src/main/java/com/physicaldestroydeform/world/WorldIntentMapper.java
- src/main/resources/META-INF/neoforge.mods.toml
- src/test/java/com/physicaldestroydeform/collision/RootFix3FixScenarioTest.java
- src/test/java/com/physicaldestroydeform/collision/SolomonSolveTest.java
- src/test/java/com/physicaldestroydeform/diagnostics/StabilizerLogStartupTest.java
