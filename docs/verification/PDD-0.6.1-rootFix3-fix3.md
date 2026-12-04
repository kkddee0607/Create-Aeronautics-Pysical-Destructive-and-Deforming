# PDD 0.6.1-rootFix3-fix3 — 빌드 실패 분석 및 수정 사전 검증 보고

기준: GitHub `main` SHA `231bf47038a1062012d8f94e4eaea9d104e1480f` (rootFix3-fix2). 실제 사용자 ZIP `PDD-0.6.1-rootFix3-fix2-FULL-SOURCE-TEST-APPLY.zip` 475개 원본 파일은 GitHub Tree(475 Blob, 비압축 7,557,318바이트)와 Git Blob SHA 및 실행 권한 목록이 정확히 일치함. 작업자는 GitHub 읽기만 수행; 원격 변경 없음.

## 1. GitHub Actions 원본 실패 증거

- Run: https://github.com/kkddee0607/Create-Aeronautics-Pysical-Destructive-and-Deforming/actions/runs/46994102873
- Job ID: `143868695816`; 시각: 2026-12-02T23:23Z.
- `:compileJava`, `:compileTestJava`, `:processResources`, `:processTestResources` **성공**.
- `:test`: **1,043개 중 1,042개 성공, 1개 실패**.
- 최초 실패: `RootFix3FixScenarioTest.java:142`의 `unknownContactSubstepIsNeverResolvedFavourably()`; `expected: UNCERTAIN but was: APPROVED`.
- 연쇄 실패: `:test FAILED`로 작업 중단. `Build JAR` 단계는 **skipped**; Gradle 컴파일 실패가 아니다. Gradle 9.0 deprecation 경고는 이번 실패의 직접 원인이 아니다.

## 2. 원인과 코드 수정

- `RootFix3Continuity.span`: 접촉 후보가 여러 PRE/EFFECT 시점에 열려 있음에도, 최초 기하 접촉까지 한 번 도달한 사실을 그 이후 **더 깊어진 후보**까지 무조건 전파했다. Native 레코드가 실제 substep을 제공하지 않으므로 그 후보를 배제할 수 없어 전체 승인(`APPROVED`)은 잘못이다.
- 원래 `firstTouch` 적분을 유지하고, `c > firstTouch` 이후 **간격이 추가로 좁혀진 경우에만** 분리 시점의 충격 전 접근 속도에 해당 시점까지의 누적 구간 시간을 곱해 보수적인 추가 관통 가능 거리를 산출한다. 기존 Thresholds 허용치 포함 상한을 초과하면 해당 후보를 `ARRIVAL_UNPROVED`로 표시한다.
- 일부 후보 승인/일부 미도달: 기존 로직의 `CONTACT_TIME_AMBIGUOUS` 불확정 반환 → 신규 Credit 승인 불가. 기존 0.15 접근 기준, 1/32 Legacy, Region·법선·R2, F/Q·Stress·2-frame peak 및 저장 상태는 그대로 유지한다.
- SHADOW 임시 허용 오차는 **진단 비교에만** 사용하며 EXPERIMENTAL에 권한을 주지 않는다. Native 100 poll 상한과 미확정 Sable 각속도·skin 단위, 11.46° 회전 게이트는 이번에 변경하지 않았다.

## 3. 수치 가상 검토

| 사례 | 현재 PRE / EFFECT 간격 | 속도 × dt | 후속 관통 vs 상한 | 코드상 기대 |
|---|---|---|---|---|
| 기존 실패 재현 | 0.22, 0.12, 0.02, 0 → −0.5 | 4 × 0.025 = 0.1 | 0.5 > 0.1 + 0.115625 | `UNCERTAIN / CONTACT_TIME_AMBIGUOUS` |
| 정상 충돌 직후 0속도 | 0.11 → 0.01 → −0.01 | 4 × 0.025 = 0.1 | 0.02 <= 0.1 + 0.04 | `APPROVED` (CAL 입력상) |
| 기존 도달 유지 | 0.11 → 0.01 → −0.04 | 4 × 0.025 = 0.1 | 0.05 <= 0.1 + 0.04 | `APPROVED` (CAL 입력상) |
| 명백한 Effect 도달 불가 | 0.11 → 0.01 → −2 | 4 × 0.025 = 0.1 | 2.01 > 상한 | `UNCERTAIN` |

주의: 이 수치는 신규 하드코딩된 물성 수치가 아니라 기존 JUnit 합성 입력이다. 실제 게임에서 Sable의 속도 단위·접촉 허용오차가 검증됐음을 뜻하지 않는다.

## 4. 파일·사전 검증

- 기존 수정: `src/main/java/com/physicaldestroydeform/collision/RootFix3Continuity.java` 및 버전 표시·문서·정적 계약 검사만. 신규: `src/test/java/com/physicaldestroydeform/collision/RootFix3Fix3RegressionTest.java` 4개 `@Test`, 본 보고서.
- 원본 JUnit 수정·삭제·비활성화 **0**. 소스 `@Test` 1,043 + 4 = **1,047개**.
- 정적 검사 PASS: `python scripts/check-duperfix-contract.py`, `python scripts/check-superfix-assertions.py`.
- 전체 ZIP CRC, SHA-256 목록, 원본 475개 경로 보존, Gradle Wrapper 및 기존 `.github` 바이트·실행 권한 보존, Apply 로컬 모의 동기화 및 재해시 검증. 실제 Gradle/JUnit, Actions 또는 인게임은 **실행하지 않았으며 미검증**.

## 5. 사용자 실제 검증 및 인게임

1. ZIP 하나만 `incoming/`으로 사용자 업로드/Apply. 변경된 main에서 `./gradlew clean test --no-daemon`와 `./gradlew build --no-daemon` 실행. 예상 테스트 개수 1,047개; 현재 PASS 선언 불가.
2. 빌드 성공 시 SHADOW로 첫 인게임 실험. JVM 옵션: `-Dpdd.rootfix3.mode=SHADOW -Dpdd.logs=native,contact,force,damage,commit,perf -Dpdd.diagnostics.mode=DEBUG -Dpdd.rootfix3.diagnostics=true -Dpdd.rog.maxPerTick=192 -Dpdd.rog.maxCharsPerTick=131072`.
3. `/pdd mark fast_impact`, `/pdd mark prolonged_contact`, `/pdd mark rotation`으로 시험 구간 표시. 빠른 Plot–Plot 첫 충돌·정지 접촉·회전 충돌의 `CONTACT_TIME_AMBIGUOUS`, `ARRIVAL_UNPROVED`, PRE/effect 원장, F/Q 적용 여부, 비용 지표를 비교. 정상 빠른 충돌의 SHADOW 신규 승인율 및 불확정율을 원본 fix2와 비교하며 실제 피해는 기존 경로만 변경 없이 처리돼야 한다.
4. 2차 EXPERIMENTAL은 SHADOW에서 실제 접촉 skin·속도·회전 좌표계·형상 변경 범위가 확인되어 사용자가 승인한 경우에만 실시. 미충족인 한 fail-closed가 정상이다. `latest.log`, crash report가 있으면 함께 제출.

## 6. 미검증·남은 위험

- Sable Native의 각 레코드 충돌 substep은 없음: 현재 구현은 모든 가능한 접촉 순간 보수적 검사를 수행한다. 상한 추정이 실제 솔버 보정 이동과 일치하는지는 인게임 실측이 필요하다.
- 각속도 좌표계, 11.46° 법선 조건, 원래 Native poll 상한, 실제 F/Q·변형·파괴 결과는 이번 수정 범위 밖이다.
- 해당 JUnit의 통과는 **기대 결과**이지 AI가 실제 실행해 확인한 결과가 아니다.
