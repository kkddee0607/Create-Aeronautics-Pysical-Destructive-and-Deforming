# PDD 0.6.1-nativeFix2 — TEST-APPLY 개발·검증 보고서

2026-12-01. **부분 구현 테스트 후보. 전체 소스 트리 배포, 기능 전체 완료 아님. 실제 빌드 및 인게임 미검증.**

## 1. 기준 및 원본 무결성

- Repository: `kkddee0607/Create-Aeronautics-Pysical-Destructive-and-Deforming`, `main`.
- GitHub API 확인 commit: `b8902c0cb03cf5ccde90b0a0ef8bf089742db955`.
- Tree: `35e451bf7c8360897d7a2831c0aea64a09299b27` (442 blob, truncated=false).
- 사용자 제공 `PDD-0.6.1-nativeFix-FULL-SOURCE-TEST-APPLY.zip`을 CRC 검사 후 복원했다. 실행 권한 `gradlew` 100755를 보존하고 Git index를 구성해 `git write-tree`로 원격 Tree와 정확히 일치함을 확인했다. 첨부 ZIP과 main의 파일 내용/경로/모드 차이 0.
- 기준 IDS 1.0.10은 저장소 문서와 첨부 MD의 바이트가 일치한다. IDS 본문 및 확정 수치는 변경하지 않았다.
- `.github/workflows/apply-pdd-zip.yml`, `build-gradle.yml`, `pdd-callback-test.yml`, `build.gradle`, Gradle Wrapper 및 JUnit 설정을 확인했다. 원격 변경, Actions 실행·재실행, commit/push 없음.

## 2. 변경 사항 및 적용 범위

| 이전 계획 | 이번 적용 | 한계 |
|---|---|---|
| P01 Native 절단 전 독립 관측 | 기존 포화 감지/UNKNOWN 및 직접 Q 차단 보존 | Native exporter 없음. 실제 잘린 force/Pair/substep 복구 불가. 부분집합 승인도 사용하지 않음 |
| P02/P03 독립 지역 분리·재무장 | capped positive witness와 구별되는 이전 양측 지역에 현행 endpoint gap 검사 요청; 실제 긍정 gap 두 번 후 동일 paired witness의 재접근에 연결. planar 검사 실패 시 기존 양측 SAT 검사 fallback | 전체 coplanar component 검사 한계, 256 공유 셀 예산 및 상대 회전의 연속성 미해결. 실제 승인 개선 정도 미검증 |
| P04 넓은 면 초기 Seed 복원 | partial consensus에서 unique A/B anchor 투표와 승인 source 보존을 분리. 기존 독립 anchor 하한, source grouping, 양측 실제 형상, hull/component와 보존 원장 유지 | scalar/pose/source-time 그룹 단절, 실제 넓은 접촉 정확도 미검증 |
| P05 지속 접촉 F 전달 | 이전 unspent authorization만을 이유로 현재 read-only graph audit 후보를 제외하지 않음. 현재 직접 후보, 최근 separation, mass/capture/owner/current/all-PRE 압축 검사 그대로 | 누락된 실제 접촉은 여전히 알 수 없음. 실제 World–Plot–Plot 전달 결과 미검증 |
| P06 블록별 Q 소멸 | 경계 회귀 추가; 원인 확인 가능 | 확정 `MIN_ISSUED_Q=1.0`, `MIN_PROPAGATED_F=1.0`, forceFloor=2, gain=.1 그대로; 하한 정책 개정 없음 |
| P07 Stress root 수신 | 기존 ROOT_REENTRY 원장 및 관련 회귀 보존 | IDS 24/30 정책 재설계 미구현. 60/15/25 예약 비율, 저장/Apply 규칙 보존 |
| P08 물성/변형/파괴/Copycats/Lineage | 기존 기능과 테스트 유지 | 실제 변형 성공, 물성 소비와 split/merge/restore 미검증 |
| P09 진단·비용 | `CAP_REGIONAL_GAP_REQUEST`, `DCRT_APPROACH` 최근 지역 증거 수, 기존 관측/graph/force/stress 진단 활용 | 전체 신규 진단 계약 및 실제 성능 검증 미완료 |

### 2.1 실제 실행 경로

1. `RealFixRuntimeBridge`가 capture, mass epoch, owner를 검사하고 `DcrtContactBatch.select`에 전달한다. 기존 `NativeObservationQuality.NATIVE_POLL_CAP`에서만 유효한 positive witness를 별도 검토한다. invalid transport/capture/record/mass는 hard fence다.
2. 포화 입력의 모든 positive record에 대해 source-local witness 및 검증 normal을 확인한다. 이전 track과 양측 상대변환에서 `DISJOINT`로 분류되는 후보만 기존 공유 지역 gap queue에 요청한다. 이는 **요청**이지 gap 승인이나 신규 Credit이 아니다. 관련 또는 모호 track은 UNKNOWN이고 consumed는 유지한다.
3. selection에서 처리한 UNKNOWN을 브리지에서 다시 무효화하지 않는다. 요청은 현재 shape/pose/generation, 공유 예산, 현재 tick을 확인한 뒤 `separated` 또는 `noteObservationIncomplete`로 정산한다. 예외 시 신규 요청을 폐기한다. 같은 tick 중복 gap count 금지.
4. 기존 planar World clearance 실패는 bilateral gap 증명 실패와 동의어가 아니다. 이미 확보한 양측 paired footprint로 동일 256 셀 예산 안에서 fallback한다. 예산/shape/pose 불충분 시 false. 정상 planar 성공은 기존 동작 그대로다.
5. 최근 2회 긍정 gap(`lastGap==now-1`)의 ARMED track에 현재 같은 paired witness 및 접근 후보가 있을 때, 기존 형상 일치 재감사를 수행한다. 기존 PRE의 source/capture/pose/양측 R2 witness 및 signed closing 검사는 그대로 요구하며 **gap 판정만** 독립 증거로 대체한다. 원장 seal, 1 Pair/tick Credit, F peak, seed 구분 유지. 포화 상태에서는 이 승인 경로에 도달할 수 없다. 정밀한 solver substep 연계가 아니라 기존 game policy endpoint 증거다.
6. `ContactFacePatch.partialFit`는 동일 A점의 서로 다른 B점 충돌을 기존처럼 거절한다. 모델 투표는 unique A/B 위치만 사용하고, 승리 inlier의 모든 동의 original source를 복구한다. geometry-only duplicate가 승인 source를 숨기는 현상을 방지한다. 승인 component, 실제 양측 면, 모델 오차, 독립 anchor 수, 최대 64 모델/기존 작업 예산은 유지한다. 동일 위치의 원본 source 수가 늘어도 독립 anchor 투표 수 및 F peak는 증가하지 않는다.
7. `VerifiedContactGraph`는 현재 독립 승인 후보를 계속 제외한다. 이전 unspent latch만으로 read-only audit를 차단하지 않는다. 기존 현재/모든 PRE 압축 및 양측 shape/owner/generation 검사를 통과해야 이미 발행된 F를 전달한다. 신규 Q를 별도 발행하지 않는다.

### 2.2 변경 파일

- Production: `collision/DcrtContactBatch.java`, `collision/DirectionalContactRegions.java`, `collision/RealFixRuntimeBridge.java`, `collision/ContactFacePatch.java`.
- Tests: `collision/DuoDcrtFixTest.java`, `collision/AstraFixContactPatchTest.java`, `collision/DuperFixPropagationTest.java`.
- Release metadata/test configuration: `README.md`, `build.gradle`, `scripts/check-duperfix-contract.py`, `src/main/resources/META-INF/neoforge.mods.toml`, `PhysicalDestroyDeform.java`.
- Added: this report. No existing file removed. Existing storage schemas, physics callbacks, material CSV, wrapper, dependencies and workflows unchanged.

## 3. 실제 외부 API 점검

- Sable 2.0.6 JAR SHA256 `9c199157843bf953a47dff625fc5bb41c01a90538d35ad18e6996bbcb8a617c2`. 내장 Rapier JAR의 `Rapier3D`에 `static native double[] clearCollisions(long)` 및 `static native void getLinearVelocity(long,int,double[])`, `getAngularVelocity(long,int,double[])` 확인. `RapierPhysicsPipeline` bytecode의 원본 호출 descriptor `(J)[D` 확인. `RapierCollisionTelemetryMixin`의 `@ModifyExpressionValue`는 원본 배열 반환, 원본 호출 횟수/순서 변경 없음. 절단 전 read-only exporter API 미확인. Android SableBridge 2.2의 실제 native source/binary, exact substep/pose/COM/angular unit 미확보. 공개 upstream Rust `truncate(100)`의 바이너리 동일성 미증명. 실제 Native 100개 생산량과 누락량은 UNKNOWN이다. 원래 clear를 재호출하지 않으며 Java 상한을 늘리지 않는다.
- Create 6.0.10 `ef87fe5709f1ba1f5b8bb20a2925b5afb4669e178fd6d8bf10c167759eefe37a`; Aeronautics bundled 1.3.2 `a3f330d4757640f8715d991a43eedb826e4d0e51558d859c843ae6693bd35f1e`; Copycats+ 3.0.11 `eab9c71e0cc133c38f1063fc9c892599207240a1f0559ce1e3ecddc4ad7aa759`. 선택 클래스/내장 JAR 구성 확인; 신규 외부 API 호출 없음. JAR-in-JAR compileClasspath 자동 포함을 가정하지 않음. 전체 외부 클래스 실행 검증은 아님.
- Java 21, NeoForge 21.1.228, Sable-common 2.0.6, Companion 1.6.0, JUnit 5.11.4, 기존 compileOnly/testImplementation/testRuntimeOnly 설정 유지. 실제 dependency resolution은 사용자 확인.

## 4. JUnit 및 정적 검토

기준 915 @Test 메서드 / 142 Java 테스트 파일. 신규 6개 추가, 기존 assertion 변경/삭제/비활성화 0. 총 921 @Test 메서드 / 142 파일. 이는 정적 인벤토리이고 실제 JUnit 실행 수가 아니다. 신규 동작 시험 5개와 기존 Q 수치 경계 1개를 추가했다. 기존 테스트를 수정된 동작과 무관하게 맞춰 통과시키는 작업은 하지 않았다.

| 신규 fixture | 정적 예상 |
|---|---|
| cappedIndependentRegionKeepsOnlyAnActuallyProvedGapStreak | 별개 region만 gap 요청; 요청 직후 권한 없음; 0.3 gap의 양측 증명과 연속 두 번 샘플 후 ARMED; cap 재접촉은 UNKNOWN, consumed 유지 |
| invalidCappedSampleCannotPreservePriorRegionalGap | 입력 없음은 UNKNOWN, gap count=0, consumed 유지 |
| recentBilateralRearmCanBeUsedOnlyByTheSamePairedWitness | 1회/오래된/다른 양측 witness/ambiguous tick 거절, 정확히 두 번+현재 동일 paired witness만 후보 |
| regionalFallbackStillRejectsUnknownAndUnchangedContact | planar 실패 시 bilateral 성공 경로; 실제 접촉 중에는 false; planar 성공 시 fallback 미호출 |
| partialConsensusRetainsAuthorizedDuplicateWithoutCountingItTwice | 5개 고유 위치 중 4개 일치, 동일점 duplicate 승인 source 보존; 합성 5×5 양측 25 pairs, outlier 제외; 입력 역순 동일 pair 집합 |
| fullyAssignedForceCanStillBeWithheldByTheFinalQFloor | terminal F 11.999/12.0/12.001 모두 배정, candidateQ .9999/1.0/1.0001, finalQ 0/1/1.0001, discardQ .9999/0/0 |

실제로 실행한 검증: Java 21 `JavacTask.parse()` (279 Java 파일, 문법 오류 0; type attribution/컴파일이 아님), `python scripts/check-duperfix-contract.py` PASS 921/142, `python scripts/check-superfix-assertions.py` PASS, `git diff --check` PASS. 소스 signature/caller/target/fence, local gap SAT, F/Q 정산 조건 및 경계 수치 정적 검토. 실제 RED/GREEN, compileJava, compileTestJava, JUnit, dependency resolution, processResources, jar, clean test, build, callback, Actions, 인게임 전부 미실행. 독립 reviewer 없음. 기존 원장/비율/하한 변화 없음. 특히 신규 5×5 fixture가 현재 Minecraft 형상 API와 함께 실제 pass하는지는 사용자 검증으로만 확정한다.

## 5. 사용자 검증

```sh
./gradlew clean test --no-daemon
./gradlew nativeFix2Check --no-daemon
./gradlew build --no-daemon
```

`nativeFix2Check`는 기존 `nativeFixCheck` -> `duoDcrtFix2Check` -> full JUnit + focused DEBUG/로그 OFF 별도 JVM을 호출한다. 기존 task/CI/Callback Test 보존, DuperFixPropagationTest를 focused gate에도 추가. JAR 예상 경로 `build/libs/physical-destroy-deform-0.6.1-nativeFix2.jar`. 실제 생성 아님. `incoming`에는 ZIP 한 개만 배치한 뒤 사용자 본인이 Apply 실행 결과와 Build/Callback Test 로그를 검증한다. ZIP의 보호 대상 `.git`, `.github`, `incoming`, `gradlew`, `gradlew.bat`, `gradle`은 기존대로이며 Apply의 기존 보호 동작을 변경하지 않는다.

### 인게임 세션 1 — 관측/지역/접촉면

`-Dpdd.logs=native,contact,force,damage,commit,perf -Dpdd.diagnostics.mode=DEBUG -Dpdd.rog.maxPerTick=128 -Dpdd.rog.maxCharsPerTick=65536 -Dpdd.rog.seedLimit=128 -Dpdd.verf.sampleTicks=100 -Dpdd.diagnostics.fullTrace=true`

- 소형 기준, 바닥 위 정지/이동/벽 충돌, 접지 Plot–Plot 충돌, 지역 분리 후 재충돌, 무관한 Plot 추가로 Native cap 유도. 5×5/10×10 정렬 면과 모서리·꼭짓점 비교. 동일 재질, 가능한 동일 속도; 각 조건 3회 및 시각 기록. cap이 풀린 다음 실제 재충돌 승인 1회 확인. cap 중 신규 Q=0, sustained pressure 신규 Q=0은 성공 기준이다.
- `OBSERVATION_SUMMARY`, `CAP_REGIONAL_GAP_REQUEST`, `DCRT_LOCAL_GAP_*`, `REGION_PROOF_SUMMARY`, `DCRT_APPROACH` (`recentRegionalGapWitnesses`), `DCRT_WITNESS_PROOF`, `DCRT_COVERAGE_CANDIDATES`, `PATCH_PARTIAL_CONSENSUS`, `PATCH_MODEL_ACCEPTED`, `DCRT_AUTHORIZED_INPUT` 및 F/Q ledger. cap requested>0만으로 rearm 성공 판정 금지. actual omitted=UNKNOWN 유지. full face Seed recall/precision은 장면과 로그를 비교한다.

### 인게임 세션 2 — 교차 전달/Q/Stress/변형·저장

`-Dpdd.logs=contact,force,stress,damage,deform,commit,copycat,lineage,storage,perf -Dpdd.diagnostics.mode=DEBUG -Dpdd.rog.maxPerTick=128 -Dpdd.rog.maxCharsPerTick=65536 -Dpdd.rog.seedLimit=128 -Dpdd.verf.sampleTicks=100 -Dpdd.diagnostics.fullTrace=false`

- A→B→World, A→World→B, A→B→C, 순환 및 전달 중 분리, 얇은/두꺼운 구조, 연성 재질/차단 변형, Copycats, split/merge/재조립, 저장·복구. 두께와 접지 면적을 구별하고 원본 F, root/전파 node 수 기록. `TRANSPORT_CANDIDATE_SUMMARY`, `TRANSPORT_PROOF_SUMMARY`, `F_PLAN_SUMMARY`, thresholdDiscardF/Q, Stress ROOT_REENTRY, COMMIT, deformation/lineage/storage receipt. 기존 Q가 0인 결과를 실제 피해 또는 성공으로 해석하지 않는다. Q/Stress 정책이 유지되므로 ROOT_REENTRY 고비율과 sub-unit Q 절단은 이번 버전에서 남을 수 있다.
- 각 실행의 전체 latest.log, 충돌 구조/재질/좌표/방향/상대속도 및 이벤트 시간, 비정상 종료 시 crash report 제출. 실제 장면과 로그 연결이 없는 경우 원인 확정 금지. 기기 성능 자체로 인한 TPS 문제는 기능 오류와 구분.

## 6. 남은 필수 범위

절단 전 채널은 현행 PDD-only Java ZIP으로 완성할 수 없다. 정확한 Sable/Android ABI 및 upstream 대응 소스, 기존 native 반환/소비 계약을 보존하는 별도 read-only 관측 구현과 플랫폼 검증이 필요하다. cap 상태 부분 승인, Q 하한 변경, Stress ROOT_REENTRY 수신 정책은 IDS 1.0.10의 별도 승인·개정 없이는 변경하지 않는다. 넓은 면의 실제 정확도, 회전 전용 접근, 전체 domain 경계/연속성의 새 구현, 제3 owner 실제 전달 및 변형 성공은 미확정이다. 이 보고서와 ZIP은 완료 버전이 아니라 실제 사용자 검증 가능한 부분 구현 후보다.
