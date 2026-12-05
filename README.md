# PDD 0.6.1-newFix — Physical Destruction and Deforming

IDS 1.0.19 이행 중인 개발 소스다. 기본 Sable 2.0.6에서 서버 시작 시
`[PDD-NCB] status=SOURCE_UNAVAILABLE`가 출력된다. 이 배포본은 충돌로 신규 피해를 발생시키지 않는다.
이미 저장된 피해 상태, 진행 중인 응력 예약과 World/Plot 커밋의 복구 경로는 계속 실행한다.

- Java 21에서 `./gradlew clean test --no-daemon` 및 `./gradlew build --no-daemon`을 실행한다.
- JAR 경로는 `build/libs/physical-destroy-deform-0.6.1-newFix.jar`다.
- 기존 테스트 서버에 이 버전의 PDD만 설치한 뒤 서버 폴더에서 `bash /path/to/scripts/run-newfix-server.sh 21.1.267`로 시작한다. 버전 인수는 실제 설치한 NeoForge 버전에 맞춘다.
- [현행 설계](docs/PDD-1.0.19-Integrated-Design-Specification.md) · [검증 결과와 남은 작업](docs/verification/PDD-0.6.1-newFix.md)

## 이전 개발 이력

**이전 개발 검증 후보: `0.6.1-pleaseFix3` (IDS 1.0.18 §48, 기반 IDS 1.0.17 §47 · 1.0.16 §46).** pleaseFix2 인게임 시험(Galaxy S21, NeoForge 21.1.267)에서 보고된 두 문제를 실제 경로에서 보완한다. SHADOW/병렬 평가 없음. EXPERIMENTAL에서만 작동하고 LEGACY는 그대로다. 새 물리 문턱 없음(1/32, 0.15, K=4, 30° 영역 허용각 재사용).
- **미끄러지는 동안 마찰 중인 정적 블록에 F 승인 → `normalSeparation` (§48.1):** GLS gap 시계열과 단일 PRE SAT 보조 증명이 *임의 축* SAT 분리를 인정해, 바닥과 같은 높이로 맞닿아 미끄러지는 블록이 다음 블록으로 넘어가는 접선 거리를 "분리 후 접근"으로 계산했다(PRE 속도에는 중력분이 있어 선속도 게이트도 통과). 이제 새 충돌 권한을 주는 분리는 **접촉 법선 축**(Native 법선 또는 그 30° 이내 상자 면 축)에서만 측정한다. 바닥→벽, 벽→바닥 충돌은 법선 방향 접근이라 그대로 승인된다.
- **접촉 중(접지) Plot에 다른 Plot이 충돌하면 거절 → `capOmission` (§48.2):** 접지 Plot의 World 접촉 기록이 Native poll 상한(100)을 채우면(시험 로그 47.8%) 첫 충돌 틱의 Plot–Plot 기록이 잘리고, 다음 틱 기록은 `CONTACT_BEGAN_PREVIOUS_TICK`으로 거절되었다. 이제 첫 접촉 틱부터 기록 틱 직전까지 **모든 poll이 포화**였고 **그 Pair의 기록이 그 사이 하나도 없을 때만** 그 규칙을 면제한다. 분리 증명, 마지막 Credit 이후 1회 지급, 2틱 재무장 인증, 기하 접근 속도는 그대로 요구한다.
- 롤백 스위치: 기존 6개 + `-Dpdd.pleasefix.normalSeparation=false`, `-Dpdd.pleasefix.capOmission=false`.
- 로그 키: `PROVED_CAP_OMITTED_FIRST_RECORD`, `PROVED_REARM_CAP_OMITTED`, `NORMAL_AXIS_SEPARATION_1_32` (기존 `PLEASEFIX_GLS_PROVED`/`PLEASEFIX_GLS_REARM` 줄에 표시).
- [통합설계서 1.0.18](docs/PDD-1.0.18-Integrated-Design-Specification.md) · [검증 보고](docs/verification/PDD-0.6.1-pleaseFix3.md) · [필수 배포 검증 규약](docs/PDD-RELEASE-VERIFICATION-RULES.md)
- JUnit 선언 1142개 (1134 + PleaseFixTest 8). Gradle: `./gradlew clean test --no-daemon`, `./gradlew build --no-daemon`.
- 인게임 시험 JVM: `bash scripts/run-pleasefix-test.sh args` / `scripts\run-pleasefix-test.bat args` 및 `scripts/pleasefix-jvm-args.txt`.
- **설치 대상:** `build/libs/physical-destroy-deform-0.6.1-pleaseFix3.jar` 단 하나. 백업 월드 사용. 저장 스키마 유지.

---

## 역사적 배포 기록 (현재 실행 규약 아님)

**이전 테스트 후보: `0.6.1-pleaseFix2` (IDS 1.0.17 §47, 기반 IDS 1.0.16 §46).** pleaseFix 인게임 로그(`latest.log`, Android NeoForge 21.1.267)에서 기능이 거의 작동하지 않은 원인 2가지를 실제 경로에서 보완한다. SHADOW/병렬 평가는 없으며 EXPERIMENTAL에서만 작동하고 LEGACY는 기존 경로 그대로다.
- **원인 1 — Region 경로 모호 교착 (Region 판정의 95%):** 한 Native record가 같은 방향의 옛 Region 여러 개에 걸리면 1.0.16 격리가 매 틱 그 Region들을 보류하여 영원히 판정이 나지 않았다. **보완(§47.1 `routeMerge`):** 후보 Region들을 가장 최근 Region 하나로 병합하되 가장 보수적인 latch(소비 여부 OR, 최신 Credit 틱, 모두 ARMED가 아니면 gap 사슬 초기화)를 물려받는다. 병합은 권한을 제거할 뿐 만들지 않는다. PENDING 예약은 병합하지 않는다.
- **원인 2 — 소비·관측된 Region 재무장 불가:** 국소 평면 gap 증명이 실제 환경에서 항상 `NO_PLANAR_WORLD_FOOTPRINT`로 실패해 한 번 접촉한 Region은 12~25 b/s 재충돌도 `NO_SHAPE_AUDIT|APPROACHING|IMPACT_F`로 거절되었다. **보완(§47.2 `glsRearm`):** GLS 증명에 ARMED와 같은 2틱 연속 분리 인증(분리 틱의 이전 틱 존재 + 그 사이 모든 instant gap>1/32)을 더해 재무장한다. 마지막 Credit 이후 분리만 인정, 1/32·0.15 문턱 그대로.
- 진단: `PRE_GAP_DETAIL`에 `gls=` 증명 요약, 새 로그 키 `PLEASEFIX_ROUTE_MERGED`, `PLEASEFIX_GLS_REARM`, `PLEASEFIX_GLS_REARM_REJECTED`, 판정 `ROUTE_MERGED_CONSERVATIVE`, `CANDIDATE_GLS_REARM_PROVED`.
- 롤백 스위치: 기존 4개 + `-Dpdd.pleasefix.routeMerge=false`, `-Dpdd.pleasefix.glsRearm=false`.
- [통합설계서 1.0.17](docs/PDD-1.0.17-Integrated-Design-Specification.md) · [검증 보고](docs/verification/PDD-0.6.1-pleaseFix2.md) · [필수 배포 검증 규약](docs/PDD-RELEASE-VERIFICATION-RULES.md)
- JUnit 선언 1134개 (1126 + PleaseFixTest 8). Gradle: `./gradlew clean test --no-daemon`, `./gradlew build --no-daemon` (`check` → `pleaseFixCheck` → 기존 전체 게이트 + EXPERIMENTAL 실제 경로 JVM `pleaseFixActualTest`).
- 인게임 시험 JVM: `scripts/run-pleasefix-test.sh` / `scripts/run-pleasefix-test.bat` 및 `scripts/pleasefix-jvm-args.txt`.
- **설치 대상:** `build/libs/physical-destroy-deform-0.6.1-pleaseFix2.jar` 단 하나. 백업 월드 사용. 저장 스키마 유지.

**이전 테스트 후보: `0.6.1-pleaseFix` (IDS 1.0.16 §46).** 자연스러운 충돌 파괴를 막던 실제 경로의 증명 결함을 보완한다. SHADOW/병렬 평가는 없으며 모든 보완은 기본 EXPERIMENTAL 실제 경로에서만 작동하고, LEGACY는 기존 경로 그대로다.
- **GLS (Geometric Lookback Separation):** 단일 PRE gap(>1/32)이 실패하면, 동일 목격 블록 쌍을 최근 K=4틱의 실제 PRE pose에서 재측정해 분리 시점과 기하 접근속도(pose 차분, 회전 포함)를 증명한다. 누락 틱=UNKNOWN, 이전 틱 접촉=REJECTED, 마지막 Credit 이전 분리 재사용 금지. 1/32·0.15 문턱은 그대로.
- **Region 격리:** 경로가 모호한 Native record는 해당 틱의 후보 Region만 보류하고 gap 사슬만 끊는다. 기존처럼 Region 상태를 UNKNOWN으로 지우지 않는다.
- **Native 포화 ARMED 유지:** poll cap에 걸린 차원에서 poll에 없는 ARMED Pair는 양의 기하 gap(>1/32, World는 clearance 증명)이 있을 때만 ARMED를 유지한다.
- **부분 면 성분 / 접선 sweep:** 예산·판독 불가로 중단된 양측 면 성분은 이미 검증·인가된 블록 쌍을 채택하고 미탐색 경계 셀마다 미해결 지분을 예약한다(F 재분배 없음). 관측 sweep은 기존대로 법선 방향만 허용한다(면내 미끄럼은 GLS가 증명).
- 롤백 스위치: `-Dpdd.pleasefix.gls=false`, `.regionIsolation=false`, `.capArmedRetention=false`, `.partialComponents=false`.
- [통합설계서 1.0.16](docs/PDD-1.0.16-Integrated-Design-Specification.md) · [검증 보고](docs/verification/PDD-0.6.1-pleaseFix.md) · [필수 배포 검증 규약](docs/PDD-RELEASE-VERIFICATION-RULES.md)
- JUnit 선언 1126개 (1100 + PleaseFixTest 26). Gradle: `./gradlew clean test --no-daemon`, `./gradlew build --no-daemon` (`check` → `pleaseFixCheck` → 기존 전체 게이트 + EXPERIMENTAL 실제 경로 JVM `pleaseFixActualTest`).
- 인게임 시험 JVM: `scripts/run-pleasefix-test.sh` / `scripts/run-pleasefix-test.bat` 및 `scripts/pleasefix-jvm-args.txt`.
- **설치 대상:** `build/libs/physical-destroy-deform-0.6.1-pleaseFix.jar` 단 하나. 백업 월드 사용. 저장 스키마 유지.

**이전 테스트 후보: `0.6.1-stabilizerFix-solomonSolve2` (IDS 1.0.15 §45).**
SHADOW 병렬 평가, 가상 피해 및 R4 미리보기 제거. 기본 EXPERIMENTAL은 실제 피해 경로이며, 보정이 부족한 연속 PRE 증명은 실행하지 않고 검증된 기존 DCRT와 SAT 분리 증명을 사용한다. LEGACY는 실제 구형 피해 처리 호환 모드다. 이전 SHADOW 값은 LEGACY로 해석한다.
- [통합설계서 1.0.15](docs/PDD-1.0.15-Integrated-Design-Specification.md) · [검증 보고](docs/verification/PDD-0.6.1-stabilizerFix-solomonSolve2.md) · [필수 배포 검증 규약](docs/PDD-RELEASE-VERIFICATION-RULES.md)
- JUnit 선언 1100개: 기존 1117개 중 폐기 기능 테스트 19개 제거, 신규 2개 추가. 실제 빌드/JUnit은 사용자 검증 대상.
- 사용자 실행: `./gradlew clean test --no-daemon`, `./gradlew build --no-daemon` (전체·집중 ON/OFF·실제 모드 및 정적 검사).
- JVM: `-Dpdd.rootfix3.mode=EXPERIMENTAL -Dpdd.logs=ALL -Dpdd.rog.enabled=true -Dpdd.diagnostics.mode=DEBUG -Dpdd.rootfix3.diagnostics=true -Dpdd.rog.maxPerTick=192 -Dpdd.rog.maxCharsPerTick=131072 -Dpdd.rootfix3.summaryTicks=200`
- **설치 대상:** `build/libs/physical-destroy-deform-0.6.1-stabilizerFix-solomonSolve2.jar` 단 하나. 백업 월드 사용. 저장 스키마 유지. 과거 README의 모드/명령은 현재 실행 규약이 아니다.

**이전 테스트 후보: `0.6.1-rootFix3-fix3`.** fix2 GitHub Actions에서 JUnit 1건이 실패한 원인을 수정했습니다. Native의 실제 접촉 substep이 없을 때 첫 접촉 이후 EFFECT 자세가 물리적으로 도달 불가능한 깊이까지 관통한 경우에도 승인되던 경로를 차단합니다. 충격 전 속도로 첫 접촉을 검증하는 fix2 개선은 유지합니다. [검증 보고](docs/verification/PDD-0.6.1-rootFix3-fix3.md).
- **설치 대상:** `build/libs/physical-destroy-deform-0.6.1-rootFix3-fix3.jar` 단 하나. 실제 Gradle/JUnit과 인게임은 사용자 검증 대상입니다.


**이전 테스트 후보: `0.6.1-rootFix3-fix2`.** 첨부된 Claude rootFix3-fix 소스를 기준으로 도착 거리 계산과 만료 PRE 정리를 보완한 전체 소스 배포본입니다. 실제 Gradle/JUnit 및 인게임 검증은 미실행입니다. [변경·검증 보고](docs/verification/PDD-0.6.1-rootFix3-fix2.md).
- 첫 접촉 직후 감속된 속도를 도착 거리 예측에 섞지 않으며, 이후 solver/EFFECT 상태를 새 충돌의 접근 거리로 중복 사용하지 않습니다.
- runtime stamp가 불명확한 PRE도 확인된 서버 틱 기준으로 보존 기한이 지나면 정리합니다.
- **설치 대상:** `build/libs/physical-destroy-deform-0.6.1-rootFix3-fix2.jar` 단 하나. 기존 설치 JAR 동시 사용 금지.


Minecraft 1.21.1 · Java 21 · NeoForge 21.1.228 · Sable 2.0.6 · Create 6.0.10 · Aeronautics 1.3.2. 선택 호환: Copycats+ 3.0.11.

[통합설계서 1.0.12 (§R3F 보완 포함)](docs/PDD-1.0.12-Integrated-Design-Specification.md) · [rootFix3-fix 검증 보고](docs/verification/PDD-0.6.1-rootFix3-fix.md) · [rootFix3 인계](docs/verification/PDD-0.6.1-rootFix3.md).

**이전 테스트 후보: 0.6.1-rootFix3-fix — 최신 main rootFix3 위에 결함 수정·누락 기능을 추가한 TEST-APPLY 후보.** 기본 SHADOW(실제 승인은 기존 알고리즘)이며 신규 연속 PRE 증명은 비교 기록만 남긴다.
- 고친 결함: 빠른 충돌에서 충격이 이미 해소된 마지막 PRE로 접근 속도를 재서 실제 신규 충격(F≈26,000, closing 20.16, PRE gap −0.077)을 거절하던 문제, 직전 틱에 이미 시작된 접촉(포화로 기록 누락)을 늦게 신규 충격으로 승인할 수 있던 문제, 아무 곳의 블록 변화 하나로 모든 PRE 이력이 무효가 되던 전역 형상 revision, EXPERIMENTAL이 기존 Region 재무장·법선·0.15 게이트를 우회하던 문제, 보정 전 SHADOW가 항상 `NEW_UNCERTAIN`만 내던 문제, 정지 접촉 Pair가 독립 예산을 먼저 써서 실제 충돌을 굶기던 문제.
- 추가: 비교 원장(`[PDD-ROOTFIX3-LEDGER]`), 보정용 분포(`[PDD-ROOTFIX3-DIST]`), 속도×dt·각속도 좌표계 판별 진단, 정지 접촉 표본, 분리 문턱 사다리, `/pdd mark <이름>` 시험 구간 마커, `NO_SHAPE_AUDIT` 실제 원인·`ROUTE_AMBIGUOUS` 상세·법선 시간 정합 진단.
- 권장 JVM 인수(1차 SHADOW): `-Dpdd.rootfix3.mode=SHADOW -Dpdd.logs=native,contact,force,damage,commit,perf -Dpdd.diagnostics.mode=DEBUG -Dpdd.rog.maxPerTick=192 -Dpdd.rog.maxCharsPerTick=131072`
- **설치 대상:** `build/libs/physical-destroy-deform-0.6.1-rootFix3-fix.jar` 단 하나. 저장 형식 변경 없음.


**이전 후보: 0.6.1-rootFix3** (최신 main `339c268`, 연속 PRE 증명 최초 도입). 아래는 당시 설명이다.


Minecraft 1.21.1 · Java 21 · NeoForge 21.1.228 · Sable 2.0.6 · Create 6.0.10 · Aeronautics 1.3.2. 선택 호환: Copycats+ 3.0.11.

[통합설계서 1.0.12](docs/PDD-1.0.12-Integrated-Design-Specification.md) · [rootFix-rogFix 진단 보고](docs/verification/PDD-0.6.1-rootFix3.md) · [rootFix2 검증 보고](docs/verification/PDD-0.6.1-rootFix2.md).

**이전 개발 후보: 0.6.1-rootFix3 — 기본 SHADOW(실제 승인은 기존 알고리즘), EXPERIMENTAL은 검증 조건 충족 시에만 선택 가능한 연속 PRE 증명 경로. 실제 빌드/JUnit/인게임 검증은 별도.** [추가 로그와 읽는 법](docs/verification/PDD-0.6.1-rootFix3.md).
- 판정·피해·저장은 rootFix2와 동일하다. 의심 거부 규약마다 이유와 측정값을 남기고, 규약별 세부 이유 횟수를 `[PDD-ROG-REJECT]` 원장으로 요약 주기와 종료 시점에 출력한다.
- 대상: 접근 속도 0.15(성분·회전 포함 접점 속도 진단), PRE 간격 1/32(minA·maxB·gap), 법선 검증(실제 실패 이유·회전 각도), DCRT 지역 판정, Credit 상태 머신 분기, `OBSERVATION_UNKNOWN` 진입 원인(포화 차원 미관측 Pair의 ARMED 취소 포함), 지역 gap 예산 소진에 따른 분리 기록·ARMED 유실, Native 포화 poll 구성.
- 권장 JVM 인수: `-Dpdd.logs=native,contact,force,damage,commit,perf -Dpdd.diagnostics.mode=DEBUG -Dpdd.rog.maxPerTick=192 -Dpdd.rog.maxCharsPerTick=131072 -Dpdd.rog.seedLimit=128 -Dpdd.verf.sampleTicks=100`
- **설치 대상:** `build/libs/physical-destroy-deform-0.6.1-rootFix3.jar` 단 하나. 저장 형식 변경 없음.


**이전 테스트 후보: 0.6.1-rootFix2 (IDS 1.0.11 IPC, TEST-APPLY).** [변경 사항·검증 결과·미구현 항목](docs/verification/PDD-0.6.1-rootFix2.md).
- Native poll 100 record 포화가 더 이상 모든 Pair의 충돌 승인을 막지 않는다. 각 Pair가 실제로 받은 record를 기존 record별 증거로 독립 평가한다(접지 Plot과 다른 Plot의 충돌, 바닥 접촉 중 벽 충돌).
- Plot당 서버 틱당 신규 충격 정밀 평가 5 Pair. 초과분은 최초 관측 증거 그대로 최대 3틱 대기 후 평가하거나 만료한다.
- 승인된 충격은 다음 1 프레임의 같은 지역 F까지 모아 `max(F0,F1)`로 한 번 봉인한다(`-Dpdd.ipc.twoFramePeak=false`로 이전 동작 비교 가능).
- 미구현: Pair별 Native 독립 관측(Sable Native 확장 필요), 회전 접점 속도 접근 증거, 짧은 substep 재충돌.
- **설치 대상:** `build/libs/physical-destroy-deform-0.6.1-rootFix2.jar` 단 하나. 기존 PDD JAR와 동시 설치 금지. 저장 형식 변경 없음(월드 백업 권장).


**이전 테스트 후보: 0.6.1-rootFix (부분 구현 / TEST-APPLY).** [변경 사항 및 미검증·미구현 항목](docs/verification/PDD-0.6.1-rootFix.md). 절단 전 Native 관측 및 회전·Lineage 전체 해결은 미완료.

**이전 GitHub Apply 검증용 테스트 후보: 0.6.1-nativeFix2 (부분 구현 / TEST-APPLY).** 포화 관측의 독립 지역 분리 검사 보존, 양측 지역 재무장 증거 연결, planar/bilateral gap 경로, 중복 Anchor 승인 출처 보존, 기존 F 교차 전달 후보 개선. IDS 1.0.10 유지. 절단 전 Native 채널, 정확한 회전/지역 경계 재설계, Q/Stress 정책 변경은 미완료. 실제 Gradle/JUnit/Actions/인게임 미검증. 설치 대상: `build/libs/physical-destroy-deform-0.6.1-nativeFix2.jar`. [검증 및 제한](docs/verification/PDD-0.6.1-nativeFix2.md).

**이전 GitHub Apply 검증용 테스트 후보: 0.6.1-duoDCRTFix (TEST-APPLY).** Native 관측 품질·권한 분리, bounded 양측 지역 분리, 승인/기하 증거 분리, 보수적 다중 이상치 대응 복원 및 진단. 기존 100개 Native 상한 해소는 별도 Sable 확장 필요. 실제 Gradle/JUnit/Actions/인게임 미검증. 기본 상세 로그 OFF. 설치 대상: `build/libs/physical-destroy-deform-0.6.1-duoDCRTFix.jar`. [검증 및 남은 제한](docs/verification/PDD-0.6.1-duoDCRTFix.md).

**직전 배포판: 0.6.1-rogFix.** [검증 보고](docs/verification/PDD-0.6.1-rogFix.md).

**직전 배포판: 0.6.1-originlastFix.** [검증 보고](docs/verification/PDD-0.6.1-originlastFix.md).

**이전 진단판:** [0.6.1-finalFix-rogFix](docs/verification/PDD-0.6.1-finalFix-rogFix.md).

**직전 배포판: 0.6.1-finalFix.** Native 효과 레코드 100개 포화를 이유로 이미 완전히 증명된 독립 접촉면까지 거절하던 전역 승인 게이트를 분리했다. 실제 형상·외부면·접촉 면적·owner/Pose 검증을 통과한 연결 성분은 개별 인증하며, 예산 초과 성분만 보류한다. Native 접촉점 차이는 후보 단계에서만 완화하고 실제 접촉면의 1/32블록 관통 상한, 양의 면적, 두 면 노출 검증을 유지한다. 동일 사건의 F/Q·원장·콜백·내구 저장 순서를 변경하지 않는다. 독립 연결 성분 및 100 Native 레코드의 중복 탐색 회귀 테스트를 추가했다. Sable Rust 100개 원본 제한과 동기 WAL fsync는 이 Java 모드만으로 제거되지 않으며 실측 TPS 개선을 보증하지 않는다. 현재 설치 대상: `build/libs/physical-destroy-deform-0.6.1-finalFix.jar`. 시작 로그·NeoForge 모드 목록 버전을 통일했다. [finalFix 검증 문서](docs/verification/PDD-0.6.1-finalFix.md).

**기존 originFix-buildFix 개발 이력:** 아래는 이전 배포의 설명이며 설치 대상은 아니다.

**이전 배포판 이력: 0.6.1-originFix-buildFix.** GitHub Actions #45613784031에서 실패한 부분 충돌면 연결성 회귀를 실제 면 양쪽의 연결성 검사로 수정했다. Native가 직접 증명한 서로 떨어진 두 면은 각각 승인되며, 단일 Native 증거가 한쪽의 빈 간격을 건너뛰지 못하도록 한다. duperFix-buildFix의 F/Q·충돌 승인·Sable 원본 콜백 및 WAL을 보존하면서, Native 접촉 기록의 동일 프레임 면 중복 탐색을 통합하고 A/B 양쪽 격자를 독립적으로 탐색한다. 실제 양측 충돌면의 양수 교차 면적과 외부면만 인증하고, 상대 후보 수 8개 초과시 이미 검증된 블록쌍을 임의 폐기하지 않도록 singleton 연결로 전달한다. 정렬 면의 정수 후보 범위를 좁혀 과다한 polygon 검사를 줄였다. 미완성·미확정 면은 기존 보수 정책으로 처리한다.

**설계 대비 남은 제약:** 현재 Sable Java ABI에는 블록별 독립 solver F가 없고, originFix의 면 감사와 WAL fsync는 아직 동기식이다. 틱 간 면 스캔 재개, 내구성 증명된 비동기 WAL/checkpoint, Stress 전파 분할은 이번 코드에 구현되지 않았다. 대형 접촉 또는 느린 디스크에서 렉이 완전히 사라졌다고 주장할 수 없다. 이 사실을 감추기 위해 게임 충격량·저장 순서를 바꾸지 않았다.

**설치 대상:** `build/libs/physical-destroy-deform-0.6.1-originFix-buildFix.jar` 단 하나. 기존 PDD JAR와 동시 설치 금지. NeoForge 모드 목록 및 서버 시작 로그의 버전은 `0.6.1-originFix-buildFix`이다. 실제 Gradle/JUnit·Actions·인게임 검증은 사용자가 수행한다.

**아래는 이전 버전의 변경 기록이다.** 과거 ZIP/JAR 설치 지시는 현재 버전에 적용하지 않는다.

[0.6.1 superFix-buildFix2 JUnit 수정·CI 계약 점검](docs/verification/PDD-0.6.1-superFix-buildFix2.md). 기준 main SHA `3fef89e0636f51e969a6e334b42cb9994c5fb250`. 2026-11-25 Actions: 기존 Java 컴파일 성공, JUnit 781건 중 1건의 상충된 테스트 기대값 수정. 기존 superFix 양측 접촉면/F/Q/저장 알고리즘은 변경하지 않음. 당시 설치 대상은 `physical-destroy-deform-0.6.1-superFix-buildFix2.jar`였다.

[0.6.1 superFix-buildFix 컴파일 수정 및 재발 방지](docs/verification/PDD-0.6.1-superFix-buildFix.md). 기준 main SHA `02063617f0c7d92a10c7e0484a9fa68f15ab776f`. 당시에는 `physical-destroy-deform-0.6.1-superFix-buildFix.jar`만 설치하도록 안내했다. 기존 접촉면 검증 알고리즘·F/Q·저장·JUnit 기대값은 변경하지 않는다.

[0.6.1 superFix 접촉면 복구 및 회귀 검증](docs/verification/PDD-0.6.1-superFix.md). 기준 main SHA `eb25244f133442550449ece88b3ff87128ad84fc`. 기존 `0.6.1-optiFix3-buildFix`의 물리·저장·진단 계약은 보존하고, 양측 동일 프레임 접촉 증명이 확인된 실제 면 셀만 추가 F를 배정한다. 이전 버전의 구현·설계 검증 내용이다. 당시 설치 대상은 superFix-buildFix2였다.

[0.6.1 optiFix3-buildFix 컴파일 수정 안내](docs/verification/PDD-0.6.1-optiFix3-buildFix.md). 이번 수정 기준 main SHA `57e19941da4716c78745ab15813935f6f690d97a`.

[0.6.1 optiFix3 검증 및 인게임 절차](docs/verification/PDD-0.6.1-optiFix3.md). 원래 optiFix3 개발 기준 SHA `077cc8769b170732ee7668bfdfbe6e3efd442a68`. 기존 월드를 백업한 뒤 수정판 `physical-destroy-deform-0.6.1-optiFix3-buildFix.jar` 하나만 사용한다. 기존 데이터 디렉터리는 유지한다. [optiFix2 검증](docs/verification/PDD-0.6.1-optiFix2.md). [spreadFix 검증](docs/verification/PDD-0.6.1-spreadFix.md) · [이전 0.6.1 fix 검증](docs/verification/PDD-0.6.1-Fix.md).

[0.6.0 BuildFix: CI 실패 원인 및 회귀 검증](docs/verification/PDD-0.6.0-BuildFix.md) — 파괴 한도 및 좌표별 공기 상태를 정확히 검증하도록 테스트를 수정. 게임 런타임·물성 수치·버전은 변경하지 않음.

[0.6.0 Fix: 방향 증거 및 인게임 검증](docs/verification/PDD-0.6.0-Fix.md) — 기존 접촉 형상 감사에서 블록별 이동 방향을 검증하고, 완전히 입증된 평면 내부에 한해 방향을 복원. 포화·모호한 증거에서는 기존 안전 제한 유지. 모드 버전과 저장 스키마는 0.6.0 유지.

[0.6.0 Fix2: 충돌 ID·Plot 생명주기·응력 비용 및 회귀 검증](docs/verification/PDD-0.6.0-Fix2.md). 물성·F/Q 공식 및 응력 상한은 유지하고 중복 작업과 일상 로그 비용을 줄인다. 상세 진단 시 JVM 옵션 `-Dpdd.diagnostics.fullTrace=true`를 사용한다.

[0.6.0 Fix3: 응력 완료 원장 압축·복구 및 반복 연산 절감](docs/verification/PDD-0.6.0-Fix3.md). 월드 백업을 먼저 만들고, 기존 v4 응력 원장은 삭제하지 않는다. 완료 원장만 증명 후 `closed-v1`로 이전한다. 실제 빌드는 사용자 검증 대기.

[0.6.0 Fix4: 대형 충돌 응력 예약·분할 처리·로그 경량화](docs/verification/PDD-0.6.0-Fix4.md). 한쪽 F 상한 32,768, 양쪽 합계 65,536개까지 동일 예약으로 보존. 128개 파생 상한/512 공통 작업량/원본 TTL 유지. 대형 원장만 압축하고 원래 v4 해시 및 CRC를 유지한다. 월드 백업 필수.

[0.6.0 moreFix: 시간 역행 복원·진단 연산 개선](docs/verification/PDD-0.6.0-moreFix.md). 기존 월드 전체 백업 후 적용한다. JAR 파일명은 `physical-destroy-deform-0.6.0-moreFix.jar`, 시작 로그는 `revision=moreFix`이다. 기존 Fix4 JAR와 동시에 설치하지 않는다.

[0.6.0 deformFix: 접착된 Plot 벽 변형 안전 판정](docs/verification/PDD-0.6.0-deformFix.md). 동일 Plot의 검증된 Create Super Glue/Simulated Honey Glue 영역은 그대로 두고, 실제 엔티티와 구분한다. Sable의 18방향 연결성으로 이동 전후 연결을 검증한다. 기존 버전 대신 `physical-destroy-deform-0.6.0-deformFix.jar` 하나만 설치한다. 시작 로그: `revision=deformFix`.

## 기능

- 원본 Sable 콜백과 solver를 보존하는 F-first 충돌 Q, H/T/D/E 재질, 고정소수점 누적 손상 및 파괴.
- World와 Plot의 bounded 6면 Q-stress, 깊이별 합류, 원본 Q 예약과 stable ApplyId, 저장·재개 및 중복 차단.
- 블록별 접촉·부호 증거와 원래 F/층, 파괴 우선 K(D) 이동 판정, 역층 순서, 최대 2축 1칸 이동; 두 위치 CAS, 원본 setter, 손상/변형 이력 이전, 이후 Plot HeatMap 완료 확인.
- 확인된 이동 차단 시 원래 plastic Q 내에서만 추가 손상·파괴, shortfall 및 unused Q 기록, 불확실한 중단은 재실행하지 않고 격리.
- Copycats+ 단일/다중 재질과 형상 보정 T, 재질 revision 및 기존 손상 보존, 안전한 장식 BE의 NBT 이전, 기존 드롭 계약. 기능성/미확인 BE는 VETO.
- 실제 양측 접촉 블록의 탄성 감쇠 강도는 기존 곡선의 40%이며 단일 원장에 차감한다. 완전하게 입증된 후보 집합의 E가 일치할 때만 대응 재질로 사용할 수 있다. 불확실한 F는 unresolved로 닫는다.
- 동일 물리 프레임의 검증된 지속 압축 접촉을 별도 owner 전파 간선으로 사용한다. 독립 충돌로 승인된 경계 및 인과관계가 불명확한 경계는 제외한다. 접촉 이력은 현재의 물리·형상 증거를 대신하지 않는다.
- optiFix3는 기존 물리·저장 포맷·WAL fsync를 유지하면서 World/Plot WAL 채널을 재사용하고, manifest가 내구화된 **이후** 구세대 파일 정리를 제한된 백그라운드 작업으로 분리한다. Stress 저장 단계·manifest 세부 I/O를 계측하고 최대 절대 미확정 F 진단을 보완한다. 고위험 비동기 WAL/손상 지연 커밋은 **구현하지 않았다**. 상세 계약과 기존 로그 비교: [optiFix3 검증](docs/verification/PDD-0.6.1-optiFix3.md).

## 적용 및 검증

전체 소스 ZIP을 기존 저장소 `incoming/`에 넣고 Apply를 실행한다. Java 21에서:

```sh
./gradlew clean test --no-daemon
./gradlew build --no-daemon
```

실제 Gradle/JUnit, GitHub Actions 및 인게임 검증은 사용자 실행 전에는 NOT_RUN이다. 검증 로그의 주요 태그: `[PDD-0.6.0]`, `[PDD-STRESS-LEDGER]`, `[PDD-STRESS-APPLY]`, `[PDD-MOVE]`, `[PDD-DEFORM]`, `[PDD-DEFORM-Q]`, `[PDD-DEFORM-BLOCKED]`, `[PDD-COPYCAT]`, `[PDD-PERSIST]`. 상세 절차는 검증 문서를 참조한다.

deformFix 기준 moreFix ZIP은 main에서 확인한 커밋 `2723603a965b4b42ff9c806339819497b87d836f`에 업로드된 ZIP과 Git blob SHA가 일치한다. 기존 저장 데이터는 백업한 뒤 사용하고 구버전으로 다운그레이드하지 않는다. 안전하지 않은 소유권, 재질, 이동, 연결성 또는 HeatMap 상태는 허용하지 않는다.
