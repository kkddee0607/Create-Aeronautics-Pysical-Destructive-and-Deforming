# PDD 0.6.1-nativeFix — TEST-APPLY 개발·검증 보고서

## 1. 상태와 기준

이 패키지는 사용자 Apply 및 실제 빌드/인게임 검증용 전체 소스 후보이다. 전체 해결 설계 완료판이 아니다. 특히 Native 절단 이전 관측은 구현되지 않았고, 두께별 피해 누락의 정확한 최초 실패 단계는 실험별 관측을 연결해야 한다.

- Repository: `kkddee0607/Create-Aeronautics-Pysical-Destructive-and-Deforming`
- GitHub API로 확인한 main: `30c9a4687e5092afe30a6968247da29a58ab3625`
- Git tree: `ab7a6a81215ec01c827b257bd43644a929dd853a` (440 blobs, truncated=false).
- 확보 방식: 이전 전체 소스 ZIP을 별도 로컬 디렉터리에 복원, 원래 파일 모드 복구, Git index/tree 재계산. GitHub의 tree SHA와 일치. 원격 쓰기 없음.
- IDS 1.0.10 저장소 원본과 프로젝트 첨부 동일 SHA-256: `aa6d6fd42fd829b1dc5b9423c106364fba475b67be40a78e11cfb23fa99b0750`. 본 버전에서는 명세 변경 없음.
- 기준 버전의 기존 CI 성공은 nativeFix의 실제 검증 결과가 아니다.

## 2. 구현 및 결정

| 기능 | 실제 변경 및 검증 한계 |
|---|---|
| Native cap | 반환 100개 이상을 포화 처리. 99/100/101 경계 테스트 보완. 절단 전 복구/Pair별 완전성 확장 없음. |
| 관측 상태 | 관측 누락에 의한 UNKNOWN과 실제 Native record 존재 시각 분리. lastUnknownTick/lastMappedContactTick 별도 추적. mapped는 실제 접촉 완전성 인증이 아님. 기존 권한 취소/consumed 보존. |
| DCRT | 같은 Pair에서 다른 지역의 불확실성이 미관측 독립 track의 gap 요청을 막지 않도록 변경. 같은 tick의 ambiguous track 및 pending grant 제외. 요청은 승인 권한이 아니며 기존 기하 검사와 두 번 분리 조건을 유지. 전역 예산 소진 및 치명적 불완전 입력은 여전히 보류. |
| 교차 F | 선택적 graph 조회 및 외부 endpoint 오류를 해당 노드의 불확실 경계로 처리. 원본 노드 자체의 검증된 localF 보존. 소유자 자체 오류, 내부 fingerprint 오류 및 원장 검증은 유지. |
| 교차 graph | 포화 graph 및 대응 모순 endpoint를 verified empty로 취급하지 않음. 유효 간선 조회와 UNKNOWN 구별; 불확실 경계 처리로 더 보수적일 수 있음. |
| F/Q | IDS §30.3의 불확실한 노드 pendingForward 전체 보류, 50:50, 70:30, 부모/자식 탄성, F/Q 하한 유지. 간선 단위 재분배로 정책을 변경하지 않음. |
| 원장 fallback | 기존 holdCross 재계획을 보존하고 원인 로그 추가. 모든 계획 오류를 국소화한 것은 아님. |
| 접촉면 | 기존 exact/helper/patch 기능 및 scalar/pose 그룹 유지. 시간 동일성을 확인하지 못한 anchor 통합 금지. 정밀 복원 및 bilateral domain 재설계 미완료. |
| Stress | S0 ROOT_REENTRY 및 기존 60:15:25 보존. S1/S2는 IDS 개정 필요, 미적용. |
| 회전 | earliest PRE_SOLVER raw angular/linear/COM/mass 진단만. 정확한 Native substep 및 단위 증명 없이 회전 승인 금지. |
| Commit | 실제 저장/변형/lineage/copycat/receipt 계약 변경 없음. projection과 손상 계산 진단 추가. |
| 로그 | 반복되는 cap separation/UNKNOWN/transport 상태는 변화 또는 주기 출력, suppressed count 유지. 신규 단계별 로그는 기존 bounded evidence slot 사용. 기본 OFF. |

위 변경으로 기존 접지 문제나 꼭짓점 집중이 완전히 해결됐다고 선언하지 않는다. Native cap에서 신규 Credit 보류는 현재 IDS와 API 한계에 따라 유지한다. SableBridge Android native 바이너리의 정확한 ABI·절단 이전 생산량·manifold/substep 계약 미확보. 현행 코드에 없는 Native API는 추가하지 않았다. 전체 정밀 domain, split/merge, revision 기반 다중 틱 cursor는 미완료. 노드 전체 pendingForward 보류와 ROOT_REENTRY를 제거하면 정책과 저장 계약에 영향이 있으므로 사용자가 승인한 설계 변경이 없는 현재 유지한다.

## 3. 관련 JAR/API

실제 첨부 JAR SHA-256:
- Sable 2.0.6: `9c199157843bf953a47dff625fc5bb41c01a90538d35ad18e6996bbcb8a617c2`
- Create 6.0.10: `ef87fe5709f1ba1f5b8bb20a2925b5afb4669e178fd6d8bf10c167759eefe37a`
- Aeronautics 1.3.2: `a3f330d4757640f8715d991a43eedb826e4d0e51558d859c843ae6693bd35f1e`
- Copycats 3.0.11: `eab9c71e0cc133c38f1063fc9c892599207240a1f0559ce1e3ecddc4ad7aa759`

Sable 중첩 `sable-sable_rapier` JAR을 추출해 javap -p/-c로 확인. Rapier3D.clearCollisions(long): double[] 는 static native; RapierPhysicsPipeline.processCollisionEffects에서 clearCollisions(J)[D 호출 확인. 기존 콜백·반환 계약 유지. Java 선언에서 pre-truncate data를 별도로 소비할 API는 확인되지 않음. 각속도 accessor가 있다는 사실은 substep 정확성을 보장하지 않음. 새 외부 API/라이브러리 없음. Java 21, NeoForge 21.1.228, Sable common 2.0.6, companion common 1.6.0, JUnit 5.11.4 기존 Gradle 선언 및 classpath 구성을 유지. 실제 Gradle dependency resolution 및 runtime ABI 확인은 사용자 단계.

## 4. 테스트 및 정적 검토

기존 908 @Test 메서드 보존, 신규 7개 (NativeFixTest), NativeCollisionTelemetryTest 경계 수치 보완. 총 915 @Test 메서드(실제 수행 건수가 아님). 신규 테스트를 실제 실행하지 않았으며 RED/GREEN 실증 없음. 프로젝트 규약에 따라 정적·가상 검토만 시행.

| 신규 테스트 | 입력 및 예상 |
|---|---|
| unrelatedAmbiguityDoesNotPreventIndependentGapRequest | a ambiguous, b 독립 track; b만 요청, a UNKNOWN 및 consumed 유지, b 분리 2회 ARMED |
| sameTickAmbiguityCannotBecomeIndependentGapRequest | 당 tick ambiguity는 요청 없음 |
| repeatedDiagnosticStateIsBoundedButTransitionsAreImmediate | tick1 COOLING, tick2 ARMED 출력, 3..101 미출력, 102 출력 |
| unexpectedOptionalCrossLookupDoesNotDiscardVerifiedLocalHalf | F100, optional lookup 실패: localF50, unresolved50, finalQ>0 |
| unverifiedForeignOwnerWithholdsInsteadOfErasingLocalResponse | 외부 owner 검증 실패, F100에서 local50/unknown50 |
| directResponseExistsWhenThicknessPreventsCrossTransport | F100 E0, 두께1/10, root localF50·Q4.8 동일, World 수신은 얇은 경로에서만, F 보존 |
| malformedOptionalRecipientCoordinatesRemainUnresolved | 외부 좌표 invalid, root localF50/unknown50 |

두께 합성 테스트는 이미 승인된 F의 전달을 검증한다. 실제 DCRT 승인이나 Native 관측의 인게임 증명은 아니다. 새 graph ambiguity/cap 및 전체 bridge-commit 통합 회귀의 독립 fixture는 아직 부족하다.

- Java 21 JavacTask.parse 279개 Java 파일, 구문 오류 0. 타입 확인/compileJava/compileTestJava는 실행하지 않았다.
- `python scripts/check-duperfix-contract.py`: PASS, 915 @Test methods / 142 test Java files, metadata/import contract.
- `python scripts/check-superfix-assertions.py`: PASS.
- `git diff --check`: PASS.
- 작성자 자체 diff/경계 검토, 독립 검토자 없음. 실제 컴파일 및 Gradle/JUnit/Actions/인게임 nativeFix 미검증.

사용자:
```
./gradlew clean test --no-daemon
./gradlew nativeFixCheck --no-daemon
./gradlew build --no-daemon
```
`nativeFixCheck` -> 기존 `duoDcrtFix2Check` (full test + separate focused DEBUG/OFF JVMs). focused fixtures에 NativeFixTest 포함. 기본 build/workflow는 변경하지 않음. 별도 ON/OFF 테스트 task의 실행 및 물리 결과 비교 필요. JAR 예상 경로: `build/libs/physical-destroy-deform-0.6.1-nativeFix.jar`.

## 5. 진단 계약과 최대 두 세션

기본 `-Dpdd.logs=off` 또는 아무 인수 없음(legacy enable flag 없는 경우). 상세 로그는 선택한 채널에서만 생성. 중요 오류는 기존 정책 유지.

세션 A: 접지/두께/꼭짓점/교차 전파. 가능한 한 동일 재질·충돌면·초기 상태로 공중, 한쪽 접지, 양쪽 접지, B 두께1/2/4/6, 실제 면/꼭짓점, 분리 후 재충돌. 실험 시작 시각과 순서 및 각 A/B 크기와 재질 기록. raw F와 실제 운동 상태가 다를 수 있어 단순 파괴 유무만 비교하지 않는다. 작은 통제 실험 우선. 전체 로그 제출.
```
-Dpdd.logs=native,contact,force,damage,commit,perf -Dpdd.diagnostics.mode=DEBUG -Dpdd.rog.maxPerTick=128 -Dpdd.rog.maxCharsPerTick=65536 -Dpdd.rog.seedLimit=128 -Dpdd.verf.sampleTicks=100 -Dpdd.diagnostics.fullTrace=true
```
`fullTrace=true`는 관측/승인 결과를 더 촘촘히 기록하므로 이 짧은 세션에만 사용. 모든 출력 보장 아님: tick/char 예산이 존재하고 요약에 suppression 계수가 남는다. cap separation 반복은 fullTrace에서도 샘플링.

세션 B: Stress·변형·Copycat·Lineage·저장. 동일 재질 반복 피해, 실제 변형, Copycat 덧씌운 재질, 분리/조립 후 저장 및 정상 재접속. 기존 응력 정산, 실제 Receipt와 상태 이전 비교.
```
-Dpdd.logs=stress,damage,deform,commit,copycat,lineage,storage,perf -Dpdd.diagnostics.mode=DEBUG -Dpdd.rog.maxPerTick=128 -Dpdd.rog.maxCharsPerTick=65536 -Dpdd.rog.seedLimit=128
```

| 로그 | 실제 의미 |
|---|---|
| IMPACT_CAUSE_SUMMARY | pair/runtime IDs, raw peak, requestedQ, Native world record count by runtime ID, raw/mapped/unknown ticks, bounds. World record 존재는 실제 지지 접촉 확정 아님. requestedQ는 승인 판단값, 봉인/피해 아님. |
| IMPACT_PRE_MOTION | earliest PRE_SOLVER mass/linear/angular/center raw, 정확한 substep UNKNOWN |
| CAP_INDEPENDENT_SEPARATION / DCRT_OBSERVATION_UNKNOWN / TRANSPORT_PROOF_SUMMARY | 변화/주기 출력, suppressed count 유지. |
| FORCE_CUTOFF_SUMMARY | plan별 blocked 이유의 보류 F 및 threshold discard, graph audit edges (paid edge count 아님) |
| ROOT_Q_SUMMARY / ROOT_Q_SAMPLE | 봉인된 grant의 propagation plan에 있는 layer0 F/rawQ/finalQ, 최대 8 root 샘플/측. plan Q와 실제 sealed target Q 또는 damage는 구별. |
| SOURCE_PLAN_FALLBACK | 기존 cross plan 충돌/상한 fallback 실행 |
| IMPACT_PROJECTION_SUMMARY | Credit→World/Plot intent 수 및 sealed Q, 재질/owner/incarnation/rejected Q |
| DAMAGE_DELTA_SUMMARY | ApplyId, 이전 손상/나머지, fixed increment, 계획 손상, threshold 여부. plan-only. |
| 기존 DCRT_CREDIT_SEAL / CONTACT_PIPELINE_SUMMARY / APPLY_SOURCE / APPLY_SUMMARY / STRESS_SOURCE_LINK / RESPONSE_SUMMARY | 기존 관측과 원장, 실제 적용/receipt 연결 |

판정 순서: A-B native 없음 -> 관측 누락; cap -> 권한 보류; 비포화 거절 -> DCRT; 승인 후 seed 없음 -> 접촉면; rootF/Q 손실 -> 감쇠/보류; grant 없음 -> 원장; grant 후 intent 없음 -> projection; intent 후 적용 거절 -> commit; 적용 성공/threshold 미달 -> 정상 누적 피해. World 미도달만으로 A-B의 유효 원본 충격을 거절해서는 안 된다. 정확한 인게임 실패 분기를 찾기 전 특정 원인을 확정하지 않는다. 기존 성공한 cross 전파, 변형, lineage, 저장 경로 회귀 확인 필수.

## 6. 변경 파일 및 배포

기존 파일 삭제 없음. 변경 15개: README.md, build.gradle, scripts/check-duperfix-contract.py, PhysicalDestroyDeform.java, ContactCreditLedger.java, DcrtContactBatch.java, ForcePropagation.java, RealFixRuntimeBridge.java, VerifiedContactGraph.java, NativeCollisionTelemetry.java, PlotCommitService.java, WorldCommitCore.java, WorldCommitService.java, neoforge.mods.toml, NativeCollisionTelemetryTest.java. 신규 2개: NativeFixTest.java, 본 보고서. 전체 442개 파일, 425개 원본 동일 예정(아래 배포 검사에서 확인). Apply 보호 경로 `.git`, `.github`, `incoming`, `gradlew`, `gradlew.bat`, `gradle` 보존. 원격 업로드, Actions 실행, 커밋/푸시 없음.

Baseline check: 440/440 original ZIP blob hashes and executable flags equal Git index; 15 changed, 425 byte-identical, 2 added, 0 removed.
