# PDD 0.6.1-duoDCRTFix2 — TEST-APPLY 검증 보고서

상태: **전체 소스 검증용 후보 / 일부 설계 구현 및 정적 검토 / 실제 빌드·게임 미검증**. 모든 Astra 요구사항 완료판이 아니다. Apply는 사용자의 빌드·게임 테스트를 위한 등록 단계이다. 이 ZIP의 생성은 빌드 성공을 의미하지 않는다.

## 1. 기준 자료 및 일차 검토

- Repository: kkddee0607/Create-Aeronautics-Pysical-Destructive-and-Deforming
- main SHA `ee4cd7211a7372f4c59fa00f31408aab13c48dc6`, tree `1500095f1960c76f890b6d2fa4addde568ef37c8`, 437 blob, 6,209,920 bytes, tree not truncated. GitHub API 조회 + 이전 전체 소스 ZIP의 복원 및 `git write-tree` 일치. 기존 staged index가 원본임. 원격 변경 없음.
- 기준 버전 Actions #46252909298 PDD Manual Build success. 신규 버전의 성공 근거가 아님.
- Astra 상세 설계 원문: `docs/research/PDD-duoDCRTFix-Technical-Resolution-Design.md`, SHA256 `d166c038f5245d480049223eed4233741512cc7b6daa3382c71806f1ceead23c`.
- IDS 1.0.10 원본 유지: SHA256 `aa6d6fd42fd829b1dc5b9423c106364fba475b67be40a78e11cfb23fa99b0750`.
- 설계 검토: 관측 완전성/현재 전달 레코드/독립 기하/신규 충격/기존 F 전달의 권한 구별은 타당하다. Legacy cap에서 보이지 않는 사건을 추정할 수 없다. 정확한 시점 없는 scalar 합치기나 회전 충격 신규 승인은 채택하지 않는다. S0와 S1/S2는 결과가 다른 정책이며 후자 및 면적 가중, G(F) 적용 시점 개정은 미승인이다. 사용자 개발 규약에 따라 수치·save schema·원본 callback을 유지한다.

## 2. 실제 변경 범위

| 영역 | 적용 사항 | 남은 한계 |
|---|---|---|
| Native 품질 | `NativeObservationQuality`에서 positive record 사용과 complete를 구별. cap 차원과 transport/capture/record invalid 차원을 별도 취급. `OBSERVATION_SUMMARY` | legacy cap 신규 Credit 금지는 그대로. Android Native exporter/ABI/substep 없음. |
| 독립 기하 | `RealFixRuntimeBridge`의 미관측 기존 Pair full clearance 및 prearm이 unrelated cap 때문에 skip되지 않음. generation 확인. cap 중 gap 미증명일 때 오래된 pair 권한 무효화. | 실제 관측된 cap Pair의 모든 독립 지역 이력까지 분리하지 못함. 해당 Pair 신규 승인은 차단. |
| 지역 분리 | 관측된 Pair의 미사용 track와 미관측 Pair의 track를 공통 bounded queue에 넣어 canonical order 및 cursor로 순회. 256 기존 budget 유지, 첫 긍정 sample의 다음 tick 우선. BUDGET/미증명은 UNKNOWN이고 consumed 보존. `DcrtLocalGap`에 추가 유효 접평면 축 projection 적용. | 이전 surface의 완전한 bilateral contact domain closure 및 split/merge consumed lineage 재설계는 미완료. 기존 넓은 coplanar 탐색 유지. 다중 tick snapshot 인증 없음; 한 번에 budget을 초과하는 경우 미증명. 새 broad-phase spatial index 없음; 기존 bounded prearm 사용. |
| 교차 F | `eligibleSecondary`는 신규 직접 후보/분리/invalid capture/mass 제외, ACTIVE/DUPLICATE 자체를 요구하지 않음. `VerifiedContactGraph.observe`는 같은 stamp의 실제 기록, 모든 관련 PRE 및 effect pose, 양측 shape·재질·generation을 기존 방법으로 재검증. 직접 후보를 먼저 결정하고 기존 단일 Credit에서만 전파. cap 기록 자체의 존재는 graph audit 후보가 될 수 있으나 누락을 복구하지 않음. | legacy cap에 동일 stamp 신규 Credit 없음 → 해당 stamp에서 실제 F 전달이 보장되지 않음. 정확한 substep 사이 연속 압축 증명 없음. 교차 간선 사용률/실제 적용 개선 미검증. 추가 graph 감사 비용 가능. |
| 정확 복원 | `SableContactRegions` → `BilateralContactSurface.Helper`: 같은 legacy CoverageKey·지역·FrameKey, 승인 anchor와 실제 closed component 연결을 요구. direct가 이미 verified일 때만 helper 사용. 미확정/별도 섬 제외. | 확장량 개선은 미검증. 기존 정확 경로가 이미 완전한 component를 탐색한 경우 helper로 추가 대상 없음. 실제 event pose/sweep 또는 다른 scalar의 병합은 보수적으로 기존 제한 유지. |
| 근사 복원 | 기존 64회 partial-fit 안에서 leave-one-out/triple을 교차 배치. spatial spread 8 anchors, 기존 오차·strict majority·양측 unique·면 노출·work cap 유지. trial 종류별 counter. | 모든 64-anchor 이상점 배치에서 복원 보장 아님. 같은 region이라도 scalar/key 분할 유지. |
| Stress | S0 node-once/ROOT_REENTRY·기존 분배, depth4/node128/TTL1200 유지. 기존 일시적 접근 대기 및 frozen replay 경로 재사용. RESPONSE_SUMMARY/STRESS_SOURCE_LINK 추가. | S1/S2 미승인. full reverse-dependency cache 및 모든 STALE/WAIT 경로의 신규 최적화 미완료. ROOT_REENTRY 예약 손실률 감소를 보장하지 않음. |
| 변형/Copycat/Lineage/저장 | 기존 정책 및 API·원장·Receipt/schema 유지. 기존 PlotMoveTopology는 범위 밖 연결 미증명을 UNKNOWN으로 반환하는 경로가 존재. 커밋에서 APPLY_SOURCE/APPLY_SUMMARY correlation 추가. | 새로운 mutation algorithm, Copycat/lineage/복구 전수 통합 검증 미실행. |
| 진단 | 기존 RogTrace 제한·채널·OFF 기본값 유지. 새로운 이벤트는 관측·proof·계획·receipt를 구분. | 샘플링으로 상세 생략 가능. 모든 ApplyId와 source-to-stress 전체 provenance의 완전한 추적 및 ON/OFF 실제 동등성 미검증. |

원본 F 최대 40,000,000, 50:50, 70:30, F→Q, H/T/D/E, S0 60:15:25, 저장 enum/schema 및 build dependency 변경하지 않았다. 실제 좌표/owner 자료 없는 Native 확장 JNI를 만들지 않았다. cap만 보고 실제 손실량을 추정하거나 옛 Credit을 나중에 지급하지 않는다. 새 각속도 권한 경로 없음. 새 외부 의존성 없음.

## 3. API/의존성 확인

첨부 JAR SHA256 (Astra 문서와 일치):
- Sable2.0.6 `9c199157843bf953a47dff625fc5bb41c01a90538d35ad18e6996bbcb8a617c2`
- Create6.0.10 `ef87fe5709f1ba1f5b8bb20a2925b5afb4669e178fd6d8bf10c167759eefe37a`
- Aeronautics1.3.2 `a3f330d4757640f8715d991a43eedb826e4d0e51558d859c843ae6693bd35f1e`
- Copycats+3.0.11 `eab9c71e0cc133c38f1063fc9c892599207240a1f0559ce1e3ecddc4ad7aa759`

JAR-in-JAR 추출, `javap` 확인: Rapier3D `static native double[] clearCollisions(long)` (package-private), RapierPhysicsPipeline `private void processCollisionEffects()`, `public void physicsTick(double)`; ServerSubLevelContainer `List<ServerSubLevel> getAllSubLevels()`, ServerSubLevel `int getRuntimeId()`, SubLevel `Pose3d logicalPose()`, `BoundingBox3dc boundingBox()`, UUID `getUniqueId()`, `boolean isRemoved()`, RigidBodyHandle `Vector3dc getLinearVelocity/getAngularVelocity()`. 신규 코드는 기존 owner/shape reader를 재사용. Create/Aeronautics/Copycat의 새로운 API 호출 없음; 이들의 모든 API를 독립적으로 재검증한 것은 아님. Android SableBridge 2.2의 실제 Native binary 및 대응 소스 미확보.

Java21/NeoForge21.1.228/ModDevGradle2.0.78/Sable common2.0.6/Companion common1.6.0/JUnit5.11.4 유지. compileClasspath, testCompileClasspath, testRuntimeClasspath에 대한 기존 선언 보존. 실제 의존성 resolve 및 Java type attribution은 미실행.

## 4. 검증 및 JUnit

- Java21 JavacTask.parse 구문 검사: 278 Java 파일, 오류 0. 컴파일이나 타입 해석 아님.
- `scripts/check-duperfix-contract.py` PASS, `scripts/check-superfix-assertions.py` PASS, `git diff --check` PASS.
- 기존 140개 Java test 파일, 901 @Test 보존(SecondaryContactPolicyTest 2개는 설계상 변경된 자격 의미에 맞게 수정; 삭제/비활성화 없음). 신규 7개: DuoDcrtFix2Test 5, AstraFixContactPatchTest 1, SuperFixBilateralSurfaceTest 1. 전체 141개 테스트 Java 파일, 908 @Test 선언.
- 신규 fixture: quality/cap/invalid mass/transport, unrelated cap 및 독립 pair gap과 최신 실제 impact, region consumed 유지, canonical cursor 회전, 64개 anchor 중 4 이상치 fixture, 다른 component의 helper 차단. 직접 gate와 기존 graph 테스트는 별개이며 전부 실게임 경로를 대체하지 않는다.
- 기대값 정적/가상검토: cap=true에서 complete=false, Q 직접 승인 금지 유지; 1/2 gap sample 후 Phase.ARMED; 2개 region sample 후 소비 이력 유지; 다음 미증명 sample에서 UNKNOWN; 64 trial의 두 종류 합계 <=64. helper는 linked component가 아니면 publication 없음. 기존 F/Q 수치 및 저장값 변경 없음. 실제 JUnit 결과는 아님.
- Astra 76개 시나리오는 원문 §13에 보존. 신규/기존 fixture 일부 대응(N01–07, D01–06/D11–14, F01–14/F16 일부, S0 기존, M/I 기존), **76개 전부 독립 통합 테스트로 구현 또는 검증한 것은 아님**. N08–09 외부 exporter, D15–18 rotation/substep, F15–19 전체 cross-owner runtime/commit, S08–10 미승인 S1, I07–12 전체 crash/log parity 등의 전수 성공 미검증. 기존 full-suite gate 유지. 전체 test task 및 기존 focused ON/OFF task에 신규 클래스 포함, aggregate `duoDcrtFix2Check` 추가.
- 실제 Gradle/JUnit/compileJava/compileTestJava/processResources/jar/clean test/build/Actions/in-game **0회, 모두 사용자 검증 대기**. 규약 때문에 TDD RED/GREEN 실제 실행 및 별도 subagent review는 하지 않았다. 작성자의 정적 self-review만 수행; 실제 type/linkage/test failure 가능.

## 5. 사용자 빌드/Apply

1. 테스트 월드 백업. GitHub main의 `incoming/`에 이번 ZIP 하나만 올린 뒤 Apply 실행. 기존 보호 `.git,.github,incoming,gradlew,gradlew.bat,gradle` 유지.
2. `./gradlew clean test --no-daemon`
3. `./gradlew duoDcrtTest duoDcrtLogOffTest --no-daemon` (또는 `./gradlew duoDcrtFix2Check --no-daemon`)
4. `./gradlew build --no-daemon`. 실패 시 최초 컴파일/Assertion/원인과 전체 Actions 로그 제출. 기존 JAR 제거 후 `build/libs/physical-destroy-deform-0.6.1-duoDCRTFix2.jar`만 설치.
5. 의존성 문제 시 `./gradlew dependencies --configuration compileClasspath`, `testCompileClasspath`, `testRuntimeClasspath` 각 결과 제출.

## 6. 인게임 최대 두 세션

기본 OFF: `-Dpdd.logs=off` 또는 로그 관련 JVM 인수 없음. 필수 오류/시작 로그까지 사라진다는 뜻은 아님. 공통 DEBUG: `-Dpdd.diagnostics.mode=DEBUG -Dpdd.rog.maxPerTick=128 -Dpdd.rog.maxCharsPerTick=65536 -Dpdd.rog.seedLimit=128`. 상세 시 TRACE 사용; 출력 제한 유지. 장면 순서·배치도·Plot/owner id·재질·JAR hash·시험 시작/끝을 함께 제출. 테스트 world만 사용.

A JVM: `-Dpdd.logs=native,contact,force,commit,perf -Dpdd.diagnostics.mode=DEBUG -Dpdd.rog.maxPerTick=128 -Dpdd.rog.maxCharsPerTick=65536 -Dpdd.rog.seedLimit=128`

- 공중 A/B → 한쪽 접지 → 양쪽 접지 → 바닥 주행 후 벽 → 지속 밀기 → 실제 분리 2 sample 후 재충돌. 각각 독립 collision인지 표시. 별개 포화 pair가 있는 경우도 기록. legacy cap의 신규 Q=0은 남은 한계이고, 분리 자체의 긍정 proof는 별개로 나타나야 한다.
- 동일 재질 5×5 full face/ring(중앙 3×3 빈칸)/실제 corner, 가능하면 10×10. `CONTACT_PIPELINE_SUMMARY`의 direct/exact/final/reserved, `EXACT_HELPER_SUMMARY/UNLINKED`, `PATCH_GROUP_SUMMARY`, `PATCH_*`, `F_PLAN_SUMMARY`, F/Q 및 실제 파괴 확인. 실제 넓은 면 fixture에서 적절한 seed 분포, 구멍 0, 허위 추가 seed 0. 일반 장면 seed1/1 자체는 오류 확정 아님.
- A가 B를 충돌하고 B가 C/World에 이미 압축 접촉. 같은 source stamp/전체 pose에서 유효한 C 접촉인지 확인. `TRANSPORT_CANDIDATE_SUMMARY`, `TRANSPORT_PROOF_SUMMARY`, `PDD-CHAIN-LEDGER`, `APPLY_SOURCE`, `APPLY_SUMMARY`: C 신규 Credit=0, 송신/수신 F 및 같은 Credit/ApplyId, 실제 receipt 확인. UNKNOWN/invalid/다른 substep 불명확은 보류. 원래 cap 문제는 미해결.
- 로그: `OBSERVATION_SUMMARY`, `CAP_INDEPENDENT_SEPARATION`, `REGION_PROOF_SUMMARY`, `DCRT_LOCAL_GAP_*`, `DCRT_WITNESS_PROOF`, `DCRT_OBSERVATION_UNKNOWN`, `DCRT_CREDIT_SEAL`, `F_PLAN_SUMMARY`.

B JVM: `-Dpdd.logs=stress,commit,damage,deform,copycat,lineage,storage,perf -Dpdd.diagnostics.mode=DEBUG -Dpdd.rog.maxPerTick=128 -Dpdd.rog.maxCharsPerTick=65536 -Dpdd.rog.seedLimit=128`

- 다중 root/분기/순환/교차 F 이후 S0 Stress. `RESPONSE_SUMMARY`, `STRESS_ROOT_SUMMARY`, `STRESS_SOURCE_LINK`, `STRESS_UNUSED_BREAKDOWN`, `STRESS_VALIDATION_SUMMARY`, `STRESS_TEMPORARY_UNAVAILABLE`, `STRESS_APPLY_RECEIPT`. ROOT_REENTRY 정산 유지, 예약/소비/미사용 합 보존, 중복 ApplyId 0.
- H/T/D/E 다른 블록과 연성 블록, 단일/복수 Copycat material, 실제 이동 가능 공간과 장애물 비교. 정상 move 및 break, BLOCKED와 UNKNOWN 구분, 동일 재질/owner mapping, 피해·재질 보존, drop 중복 0. Plot split/reassembly/저장 종료·재시작. 강제 종료는 희생 가능 world에 한정. 저장 정책과 복구 성공은 실제 로그 확인 필요.

## 7. 미완료 및 판단

- Native 확장 미구현: 포화 신규 충격을 반드시 승인할 수 없음. Sable/Android 별도 관측 채널 및 ABI 검증 필요. 실제 독립 회전 접촉의 substep 연결 불가.
- 모든 region의 정확한 접촉 domain·split/merge 이력·동일 시점 증명과 장기 공정 schedule은 미완료. 현재 수정은 차원 단위 cap 격리, bounded 순환 및 기존 형상 proof의 재사용에 한정. 현재 접지 Plot 문제 전체 해결로 주장하지 않는다.
- exact helper 경로는 실제 same-frame/authorized component만 허용하므로 개선량 미검증. 64 trial 개선은 제한된 모델 탐색이지 완전 탐색 아님.
- S0의 ROOT_REENTRY는 그대로이며 S1/S2·면적 가중·G(F) 위치 등은 IDS 승인 후 별도 작업. 전체 증분 Stress cache, 모든 변형·lineage·Copycat·복구 test 완료 아님.
- 76-case 전수 구현/통합 회귀 및 전체 로그 ON/OFF의 byte-equivalent result 미검증. 이 자료는 테스트 가능한 후보이며 0.6.1 완성 선언이 아니다.


## 8. 변경 파일 목록

기존 변경 21, 신규 3, 삭제 0. 전체 440개.

- `README.md`
- `build.gradle`
- `scripts/check-duperfix-contract.py`
- `scripts/check-superfix-assertions.py`
- `src/main/java/com/physicaldestroydeform/PhysicalDestroyDeform.java`
- `src/main/java/com/physicaldestroydeform/collision/BilateralContactSurface.java`
- `src/main/java/com/physicaldestroydeform/collision/ContactFacePatch.java`
- `src/main/java/com/physicaldestroydeform/collision/DcrtContactBatch.java`
- `src/main/java/com/physicaldestroydeform/collision/DcrtLocalGap.java`
- `src/main/java/com/physicaldestroydeform/collision/DirectionalContactRegions.java`
- `src/main/java/com/physicaldestroydeform/collision/NativeObservationQuality.java`
- `src/main/java/com/physicaldestroydeform/collision/RealFixRuntimeBridge.java`
- `src/main/java/com/physicaldestroydeform/collision/SableContactRegions.java`
- `src/main/java/com/physicaldestroydeform/collision/VerifiedContactGraph.java`
- `src/main/java/com/physicaldestroydeform/plot/PlotCommitService.java`
- `src/main/java/com/physicaldestroydeform/stress/StressRuntime.java`
- `src/main/java/com/physicaldestroydeform/world/WorldCommitService.java`
- `src/main/resources/META-INF/neoforge.mods.toml`
- `src/test/java/com/physicaldestroydeform/collision/AstraFixContactPatchTest.java`
- `src/test/java/com/physicaldestroydeform/collision/SecondaryContactPolicyTest.java`
- `src/test/java/com/physicaldestroydeform/collision/SuperFixBilateralSurfaceTest.java`
- `docs/research/PDD-duoDCRTFix-Technical-Resolution-Design.md`
- `docs/verification/PDD-0.6.1-duoDCRTFix2.md`
- `src/test/java/com/physicaldestroydeform/collision/DuoDcrtFix2Test.java`
