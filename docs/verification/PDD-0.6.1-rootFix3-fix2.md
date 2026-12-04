# PDD 0.6.1-rootFix3-fix2 개발·사전 검증 보고

작성: 2026-12-03. 기준: 사용자 첨부 `PDD-0.6.1-rootFix3-fix-FULL-SOURCE-TEST-APPLY.zip`. GitHub main 확인 SHA `339c268ffde4b44060278925c87b4afad5705eeb`는 **rootFix3이며 fix 소스가 아니다**. 이 배포는 사용자 첨부 fix 전체 소스에서 이어 개발한 TEST-APPLY 후보이다. GitHub 변경·커밋·푸시·Actions 실행 없음.

## 1. 기준 복원

- 첨부 원본: 473개 파일, 비압축 총 7,541,118바이트, ZIP CRC 통과, SHA-256 `f0e8722152a2e1e2d90926cc89080b953d3e5a0bdf27d9e7d422ef3b8d3631b8`.
- 직전 rootFix3 ZIP 대비 수정 파일 17개, 신규 파일 6개, 삭제 0개. 비교한 직전 rootFix3 ZIP은 GitHub main `339c268` 시점의 소스다.
- 빌드 도구 및 대상: Minecraft 1.21.1, Java 21, NeoForge 21.1.228, Sable 2.0.6, Create 6.0.10, Aeronautics 1.3.2. 기존 Gradle/테스트 워크플로 유지.

## 2. rootFix3-fix에서 확인한 두 가지 후속 결함과 수정

### 결함 A — 이미 해소된 충돌 속도를 도착 거리 예측에 다시 사용

기존 `RootFix3Continuity.span()`은 분리 PRE `i`부터 각 가능한 접촉 시점 `c`까지 `(v_i+v_next)/2 * dt`를 합산했다. 첫 충돌 후 다음 PRE의 속도가 0이 되면, 최초 구간에 대해서도 도달 거리가 절반으로 줄어든다. 실제 수치 예시: 간격 `0.11 → 0.01`블록, 충격 전 closing `4`, dt `0.025s`, 충격 후 closing `0`. 기존 추정 도달 `0.05`블록, 관측 폐쇄 `0.10`블록, 허용 오차 `0.04` → `ARRIVAL_UNPROVED`. 실제 충격 전 도달 가능 거리는 `4*0.025=0.10`블록.

**수정:** 최초 확실한 접촉까지의 마지막 구간은 충격 전 velocity(구간 시작)를 사용하고, 첫 접촉 이후 PRE/EFFECT는 도착 거리에 추가하지 않는다. Native record의 substep 불명확성 때문에 나머지 후보 시점은 여전히 모두 검사한다. 기존 접촉 전 사다리꼴 근사, 미도달 거절, 기존 권한·Region·F/Q 로직은 유지한다.

**추가 주의:** 도달 거리만 고친 것으로 운동 잔차의 충격 구간 혼합이나 11.46° 법선 gate가 자동 해결되지는 않는다. 실제 EXPERIMENTAL 승인 전 별도 검증이 필요하다.

### 결함 B — UNKNOWN runtime stamp PRE가 보존 기간 후에도 남음

`RootFix3PreHistory.prune()`는 `runtimeStamp.known()`인 프레임만 삭제했다. UNKNOWN인 유효 PRE는 보존 기간이 지나도 살아남아 MAX_SNAPSHOTS 2048 한계 도달 시 최신 프레임을 밀어내 `windowIncomplete`의 허위 증가 및 감시 품질 악화를 초래할 수 있다.

**수정:** runtime stamp가 UNKNOWN이면 Snapshot.serverTick을 만료 시계로 사용한다. 유효한 현재·대기열 PRE는 그대로 보존한다. `windowIncomplete`는 실제 링 drop 발생 때만 유지한다.

## 3. 파일 및 회귀

- Java 수정: `RootFix3Continuity.java`, `RootFix3PreHistory.java`.
- 신규 JUnit: `RootFix3Fix2RegressionTest.java`, 5개 메서드. 기존 1,038개 유지하여 소스 상 총 `@Test` 1,043개(실행 수가 아님).
- 기존 README, Gradle 버전/JAR manifest, NeoForge mods.toml, 버전 로그, IDS 1.0.12 §41, 계약 검사 두 개 중 관련 스크립트를 갱신했다. 기존 테스트 삭제·비활성화 없음.
- Sable/Create/Aeronautics JAR 및 기존 인터페이스 호출은 변경하지 않았다. 외부 API 추가 없음.

## 4. 사전 검증 및 실제 미검증

- 정적 계약 PASS: `python scripts/check-duperfix-contract.py` — 1,043개 `@Test` 소스 인벤토리·버전·리소스 계약; `python scripts/check-superfix-assertions.py` — 기존 DCRT/Stress 연결과 rootFix3-fix2 첫 접촉 도착 거리 구성 검사. 이는 Java 컴파일/실행이 아니다.
- 수치 검토: `gap Δ=0.10`, `v·dt=0.10`, 기존 사다리꼴 `0.05`; 불가능한 `gap Δ=0.54`는 `v·dt=0.10` 및 tolerance 0.04로 도달할 수 없다.
- 전체 ZIP 생성 후 원본 473개 파일에서 수정 9개·신규 2개·삭제 0개, ZIP CRC, Gradle Wrapper 실행 권한, 보호 파일 바이트 보존을 확인했다. `339c268` rootFix3 ZIP을 기준으로 기존 Apply Python 동기화 절차를 로컬 모의 적용한 결과, 최종 475개 파일 해시가 개발본과 일치했다. GitHub Actions 자체를 실행한 것은 아니다.
- Java 컴파일·JUnit·Gradle build·Actions·인게임은 **미실행·미검증**이다. 앞선 Claude rootFix3-fix에서 보고한 1,038/1,038 성공은 원본의 보고이며 이번 1,043개 검증 결과가 아니다.
- 미해결: Native 100 poll 상한 및 substep 번호, 각속도 단위·좌표계, 접촉 skin 및 shape collider generation, 큰 회전(11.46°) 정합, 회전 전용 충돌, 최적화 성능/TPS 및 실제 F/Q 행동.

## 5. 사용자 Apply·검증

- 전체 ZIP 하나를 기존 GitHub `incoming/`에 업로드해 Apply를 사용자 본인이 실행한다. 기존 프로젝트의 보호 정책(`.github`, Wrapper, `.git`, incoming)을 변경하지 않았다.
- 사용자 환경에서 `./gradlew clean test --no-daemon` 및 `./gradlew build --no-daemon` 실행. 예상 테스트 원장 수는 1,043개이며 현재 성공 보장은 없다.
- 인게임 1차 SHADOW: JVM 인수 `-Dpdd.rootfix3.mode=SHADOW -Dpdd.logs=native,contact,force,damage,commit,perf -Dpdd.diagnostics.mode=DEBUG -Dpdd.rootfix3.diagnostics=true -Dpdd.rog.maxPerTick=192 -Dpdd.rog.maxCharsPerTick=131072`. `/pdd mark fast_impact`, `/pdd mark sustained_contact`, `/pdd mark rotation` 등으로 구간 표시하고 기록을 보존한다. `ARRIVAL_UNPROVED`, `NEW_APPROVED`, `CONTACT_TIME_AMBIGUOUS`, `PRE_HISTORY_INCOMPLETE`, `ROOTFIX3-COMPARE`의 증분과 PRE series를 확인한다. 정상·고속·정지 접촉에서 기존 LEGACY 손상 경로는 유지되어야 한다.
- 2차 EXPERIMENTAL은 1차로 접촉 허용오차·속도·각속도·형상 변경 범위를 확인해 operator 승인까지 충족된 경우에만 실시한다. 기본 설정에서 EXPERIMENTAL이 실제 Q를 모두 차단하는 것은 검증 누락에 대한 의도된 fail-closed이다.
- 제출 로그: `latest.log`, 오류 시 `crash-reports` 및 해당 구간을 분리한 마커 이후 기록. 시험 기준은 기존 §40와 user 실제 로그 통계(분리·접근·계약 위반 0건)를 비교한다.
