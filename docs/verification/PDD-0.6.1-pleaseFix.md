# PDD 0.6.1-pleaseFix 검증 보고서 (IDS 1.0.16 §46)

## 기준
- main `f1bd86eba662847980600956d78d5f580cda010b` (0.6.1-stabilizerFix-solomonSolve2, IDS 1.0.15).
- 입력 요구: "PDD 0.6.2-regionProof" 정리의 문제 목록과 P0 제안. SHADOW/병렬 기능 추가 없이 실제 경로 보완. 기존 안전 규약 유지.
- 기존 상태 재현: 변경 전 `./gradlew test`(LEGACY) + `solomonSolve2ActualTest` 1100/1100 PASS.

## 구현 요약 (상세는 IDS 1.0.16 §46)
| 문제 | 원인 | 보완 | 스위치 |
|---|---|---|---|
| 접지 Plot 피격 거절 | Native cap 차원에서 poll에 없는 ARMED Pair가 0.25 full gap 미증명 시 ARMED 상실 | 양의 기하 gap(>1/32, World는 clearance 증명)일 때만 ARMED 유지 | `capArmedRetention` |
| 미끄럼·회전·저속 충돌 거절 | 단일 PRE gap(>1/32) + 선속도 전용 접근 게이트 | GLS: K=4틱 PRE pose의 동일 witness gap 시계열로 분리·기하 접근속도(≥0.15) 증명 | `gls` |
| 연쇄·복합 충돌 약화 | 경로 모호 record가 후보 Region을 UNKNOWN으로 초기화 | 이번 틱 보류 + gap 사슬만 절단, phase 유지 | `regionIsolation` |
| 넓은 면의 꼭짓점 파괴 | 미완 면 성분 전체 폐기 | 검증된 쌍만 채택, frontier를 미해결 지분으로 예약(재분배 없음) | `partialComponents` |

모든 스위치는 EXPERIMENTAL에서만 실제 경로에 작동하며 `-Dpdd.pleasefix.<name>=false`로 개별 롤백한다. LEGACY는 기존 경로 그대로다. 새 승인 문턱은 없다(1/32, 0.15, 0.25 유지. K=4는 증명 시간창).

## 시험 중 발견하여 철회한 변경
- **접선 sweep 완화(면내 0.5블록)**: 새 EXPERIMENTAL JVM에서 `FinalLastFixSurfaceTest.tangentialDriftCannotAuthorizeNormalOnlySweep` 실패. 법선 전용 sweep 모델로는 면내 경로를 표현할 수 없다는 기하 건전성 계약이므로, 시험을 고치지 않고 기능을 제거했다. 미끄럼 후 충돌 승인은 GLS가 담당한다.

## 시험 계약 변경
- 신규 `PleaseFixTest` 26 @Test:
  - GLS 순수 규칙 11개
  - 실제 PRE pose 기반 GLS 1개
  - Region 격리 2개
  - cap ARMED 유지 1개
  - 부분 성분 2개(F 분산 ≤1.5×, 미해결 F 유지, issuedQ==accounted)
  - 모드 게이트·시간창 2개
  - §46.5 EXPERIMENTAL 대응 계약 7개
- 기존 시험의 단언과 기대값은 수정하지 않았다. 바뀐 것은 OriginFix/DuperFix/FinalFix 3개 파일의 fixture helper 가시성(`private static` → package-private)뿐이다.
- LEGACY "미완 성분 비공개" 정책 시험 7개는 LEGACY `test`에서 그대로 실행되고 통과한다. EXPERIMENTAL JVM에서는 이 7개만 이름으로 제외하고 각 대응 시험으로 대체 계약을 검사한다. `check-duperfix-contract.py`가 제외 목록(정확히 7개), 원 시험의 존재, 대응 시험의 존재를 강제한다.
- Gradle:
  - focused ON/OFF 목록에 PleaseFixTest를 추가했다.
  - EXPERIMENTAL 별도 JVM `pleaseFixActualTest`를 추가했다. PleaseFix와 기존 면/Region/RootFix3 fixture 13개 클래스를 실행한다.
  - `pleaseFixCheck`는 `solomonSolve2Check`와 `pleaseFixActualTest`를 의존하고, `check`는 `pleaseFixCheck`를 의존한다.
- 정적 계약:
  - EXPECTED_TESTS는 1126이다.
  - 버전, README, JAR 이름을 갱신했다.
  - pleaseFix 배선 검사(GLS, isolate, cap ARMED, 부분 성분)를 추가했다.

## 실제 실행 결과 (AI 컨테이너, Java 21, Gradle 8.10.2 wrapper, `--offline`)
명령: `./gradlew clean test check build --no-daemon --offline` → **BUILD SUCCESSFUL**

| 태스크 | 모드 | 결과 |
|---|---|---|
| `test` | LEGACY | 1126 / 1126 PASS |
| `pleaseFixActualTest` | EXPERIMENTAL | 164 / 164 PASS |
| `solomonSolve2ActualTest` | EXPERIMENTAL | 54 / 54 PASS |
| `duoDcrtTest` (log ON) | LEGACY | 413 / 413 PASS |
| `duoDcrtLogOffTest` | LEGACY | 413 / 413 PASS |
| `pddReleaseContract`, `pddWiringContract` | static | PASS |
| `jar` | - | `build/libs/physical-destroy-deform-0.6.1-pleaseFix.jar` |

`python3 scripts/check-duperfix-contract.py`의 결과는 PASS(1126 @Test, 160 files)다. `python3 scripts/check-superfix-assertions.py`도 PASS다.

AI 실행은 Linux 컨테이너의 오프라인 캐시에서 이루어졌다. GitHub Actions와 인게임(Sable Native 실제 충돌) 검증은 실행하지 않았으므로 사용자 검증 대상이다.

## 변경 파일
수정 16개, 추가 8개. 삭제는 없다.

### 수정
- `README.md`
- `build.gradle`
- `scripts/check-duperfix-contract.py`
- `scripts/check-superfix-assertions.py`
- `src/main/java/com/physicaldestroydeform/PhysicalDestroyDeform.java`
- `src/main/java/com/physicaldestroydeform/collision/BilateralContactSurface.java`
- `src/main/java/com/physicaldestroydeform/collision/DcrtContactBatch.java`
- `src/main/java/com/physicaldestroydeform/collision/DirectionalContactRegions.java`
- `src/main/java/com/physicaldestroydeform/collision/RealFixRuntimeBridge.java`
- `src/main/java/com/physicaldestroydeform/collision/RootFix3Evaluator.java`
- `src/main/java/com/physicaldestroydeform/collision/RootFix3PreHistory.java`
- `src/main/java/com/physicaldestroydeform/collision/SableContactRegions.java`
- `src/main/resources/META-INF/neoforge.mods.toml`
- `src/test/java/com/physicaldestroydeform/collision/DuperFixBilateralSurfaceTest.java` (가시성만)
- `src/test/java/com/physicaldestroydeform/collision/FinalFixContactSurfaceTest.java` (가시성만)
- `src/test/java/com/physicaldestroydeform/collision/OriginFixSurfaceTest.java` (가시성만)

### 추가
- `docs/PDD-1.0.16-Integrated-Design-Specification.md`
- `docs/verification/PDD-0.6.1-pleaseFix.md`
- `scripts/pleasefix-jvm-args.txt`
- `scripts/run-pleasefix-test.sh`
- `scripts/run-pleasefix-test.bat`
- `src/main/java/com/physicaldestroydeform/collision/GeometricLookbackSeparation.java`
- `src/main/java/com/physicaldestroydeform/collision/PleaseFixSettings.java`
- `src/test/java/com/physicaldestroydeform/collision/PleaseFixTest.java`

## 사용자 인게임 검증
JVM 인수는 `scripts/pleasefix-jvm-args.txt`에 있다. 출력은 `scripts/run-pleasefix-test.sh args`로 볼 수 있다.
```
-Dpdd.rootfix3.mode=EXPERIMENTAL -Dpdd.logs=ALL -Dpdd.rog.enabled=true -Dpdd.diagnostics.mode=DEBUG -Dpdd.rootfix3.diagnostics=true -Dpdd.rog.maxPerTick=192 -Dpdd.rog.maxCharsPerTick=131072 -Dpdd.rootfix3.summaryTicks=200 -Dpdd.pleasefix.gls=true -Dpdd.pleasefix.regionIsolation=true -Dpdd.pleasefix.capArmedRetention=true -Dpdd.pleasefix.partialComponents=true
```
- 서버: `scripts/run-pleasefix-test.sh server <NeoForge 21.1.228 서버 폴더>`. Windows에서는 `scripts\run-pleasefix-test.bat server <폴더>`. JAR를 설치하고(기존 PDD JAR는 `mods/.pdd-disabled/`로 이동) 서버를 시작하며, 종료 후 로그를 요약한다.
- 클라이언트: `install <인스턴스 폴더>`로 JAR를 넣고 출력된 인수를 런처의 JVM 인수에 붙인다. 시험이 끝나면 `summary <latest.log>`를 실행한다.
- 시작 로그에서 확인할 것:
  - `[PDD-SESSION] ... mode=EXPERIMENTAL`
  - `[PDD-PLEASEFIX] phase=START PDD-0.6.1-pleaseFix/IDS-1.0.16 {actual=true,...}`
- 증거 키:
  - `PLEASEFIX_GLS_PROVED`, `PLEASEFIX_CAP_ARMED_RETAINED`, `PLEASEFIX_PARTIAL_COMPONENT`
  - 거절 사유 `|GLS_<reason>`
  - `COMPONENT_DISCARDED` (감소 기대)
  - `[PDD-ROOTFIX3-ACTUAL] actualCredit=true`
- 시험 시나리오:
  1. 접지 Plot에 다른 Plot을 충돌시킨다.
  2. 바닥을 미끄러지다 벽에 충돌한다.
  3. 회전하며 충돌한다.
  4. 저속 고질량으로 충돌한다.
  5. 10×10 면을 평면 충돌시킨다.
  6. 정지 접촉을 장시간 유지한다(반복 피해 0이어야 함).
  7. 재충돌시킨다.
- 문제가 생기면 해당 스위치만 `=false`로 끄고 비교한다. 예: `--rollback=gls`.

## 한계 (미구현 / 미검증)
- 인게임 목표 수치는 측정하지 않았다: 접지 피격 승인 ≥90%, 미끄럼 후 승인 ≥90%, 직접 미해결 F ≤15%, 정지 반복 피해 0, 10×10 면 100 대상. 꼭짓점 집중 ≤1.5×는 단위 fixture로만 확인했다.
- GLS는 Native record가 존재하는 틱에만 작동한다. Native가 record 자체를 주지 않은 충돌은 여전히 증명되지 않는다. lookback 창이 불완전하면(PRE 누락) GLS를 실행하지 않는다.
- 부분 성분의 frontier 예약은 미탐색 면적의 하한이다. 총 F는 보존되지만 채택 seed당 지분이 실제보다 클 수 있다.
- 다음은 미구현이다:
  - 면적 가중 F 배관
  - ContactFacePatch scalar 분할
  - 면내 경로 swept volume
  - P1(증명 재개/캐시, 운동 보정, Native substep 조사, 동일 Pair 신규/지속 Region causal transfer)
  - P2 전 항목
