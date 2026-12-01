# PDD 0.6.1-rootFix — TEST-APPLY / 부분 구현

## 기준 및 적용 규약
- main `6a887b4475d838999753b463e2e3bb1d9390dc6c`, tree `5704a54cca67bb1d143f5329b72ed8ba06e47fb3`.
- 제공 GitHub ZIP의 443개 파일과 경로/Blob SHA/실행 모드로 계산한 전체 Git tree가 main과 동일. 첨부 IDS 1.0.10과 리포지토리 문서의 SHA256 동일.
- Apply는 incoming/*.zip 하나, 단일 Gradle 루트, 보호 경로 `.git`, `.github`, `incoming`, `gradlew`, `gradlew.bat`, `gradle`. 기존 파일 누락 시 삭제될 수 있으므로 전체 원본 보존. 기존 Actions/Wrapper 변경 없음.
- Sable 2.0.6 Rapier JAR의 `clearCollisions(long): double[]` native 호출과 기존 post-effect Mixin을 확인. 절단 이전 Android Native API는 미확보. Create/Aeronautics/Copycat 외부 API 변경 없음.

## IDS 1.0.10 대비 구현 변경 (rootFix 정책 후보)
- 기존 법선 축 선택 실패 시 실제 Anchor의 노출 형상면 후보를 열거한다. 정확 복원에서 실제 면 대향성 및 기존 겹침/침투 증명, 근사 복원에서 기존 대응/합의 검증 유지. 복수 후보로 불확정인 경우 보류한다. 기존 직접 Seed 및 F 발행 권한 불변.
- DCRT는 격자 변형용 2축 방향 대신 실제 형상면 후보를 사용한다. 같은 처리 틱·차원 내 조회 캐시 및 국소 형상 검사 작업 상한을 공유한다. 연속 두 표본 조건과 기존 256 신규 셀 검사 예산 유지. 상대 회전·큰 연결 면 재분류 전체 재설계는 미완료.
- 접촉 원장에는 검증된 상대 후보 그룹별 방향 출처를 보존한다. 기존 동일 Seed F 분배 및 E consensus 이후, 중복 없는 확인 방향별로 분배한다. 그래프는 노드당 최대 16 방향/교차 깊이 성분을 추적하고 초과 성분은 보수적 보류로 정산한다. 동일 노드의 local F 합산 후 G 1회, 기존 70:30 방향 가중·탄성·측별 Q 상한 유지. 혼합 방향의 변형은 보수적으로 보류. 교차 양측 충돌 시 겹친 owner 우선 보류 후 필요 시 기존 전체 cross 보류 fallback. 완전한 공통 수신 노드 정책은 미구현.
- S1: 최초 원본 F 피해 대상은 예약 Q 발신자로 유지한다. 같은 원본 타깃에 대한 최초 wave의 유입만 동일 identity에서 합산하여 별도 응력 반응 1회 허용한다. 다음 wave의 root 재진입 금지. 응력 노드 상한·TTL·최소 Q·owner-local 제약 유지. 기존 60% 직접 피해 분배, Q 회계 및 영속 prefix 검증 유지. S1 동일 root 응력 handoff는 기존 직접 피해 Receipt(APPLIED/ABORTED) 정산 전 대기하며 TTL 이후 기존 만료 경로 사용. 기존 S0 API 기본값 및 기존 v1~4 예약은 S0로 해석; 신규 S1 예약은 v5, S0 기록은 v4 canonical encoding 유지. 신규 런타임 기본 S1, `-Dpdd.stressRootResponse=false`로 신규 예약 S0 선택 가능. 이미 저장된 S1을 S0로 재해석하지 않는다. 이전 버전으로 다운그레이드 시 v5 미지원이므로 월드 백업 필수.
- 실제 Native pre-cap/Pair별 완전성, angular PRE 정합성, 상대 회전 DCRT 완전한 해결, 검증된 Lineage 예약 재바인딩 및 STALE 세분화, 최종 Credit 단위 Receipt 통합 진단은 미완료. 기존 안전 게이트 유지. 신규 FEATURE_RESOLUTION, REGION_GAP_COST, RESPONSE_SUMMARY 진단은 기존 채널/예산 사용.

## 검증
- Java 21 JavacTask.parse로 main 138개/test 144개 문법 파싱, 오류 0. 타입 해석/compileJava/compileTestJava/Gradle/JUnit/Actions/인게임 미실행. 실제 결과 없음. 전체 회귀 통과 주장 금지.
- 신규 JUnit: RootFixFeatureTest 3, RootFixStressPolicyTest 3, ForcePropagationTest 신규 1 및 기존 지역 방향 합류 테스트 기대값 1 변경. 기존 S0, callback, journal, shape 테스트 삭제 없음. F 합류 100→G(100) 단일, 분기 200 F 보존, S1 200 Q→120 direct Q 및 잔여 80 정산 기대값은 계산상 기대값이다.
- Gradle Java21/NeoForge21.1.228/Sable2.0.6/Companion1.6.0/JUnit5.11.4 유지. 기존 focused ON/OFF에 신규 테스트 포함, rootFixCheck를 check에 연결. 실제 실행은 사용자 담당.

## 사용자 검증
1. 원격 main과 원본 SHA 일치 여부 재확인. incoming에 기존 ZIP 없는지 확인하고 이 전체 ZIP 하나 업로드. Apply 완료 후 `./gradlew clean test --no-daemon`, `./gradlew build --no-daemon`. 필요 시 `./gradlew rootFixCheck --no-daemon`. Callback Contract Test 결과 및 전체 JUnit XML 확인. 실패 시 첫 오류와 로그 제출.
2. 월드 백업 후 rootFix JAR 하나만 설치. 기존 저장 데이터 삭제 금지. 테스트 A: 바닥 지속 접촉→벽 충돌, Plot-Plot 정면/사선, 실제 5×5 면 및 꼭짓점, 분리 후 재충돌. FEATURE_RESOLUTION/REGION_GAP_COST/F ledger와 신규 승인/중복 거절 기록을 비교. Native 포화는 여전히 차단 가능. 테스트 B: 연성/취성, S1 최초 root 응력/반복 진입 차단, 교차 owner 및 split, 재시작. RESPONSE_SUMMARY, STRESS_JOB_SUMMARY, APPLY_RECEIPT, PDD-MOVE 및 오류 제출. 동일 예약의 Q 보존, 원본 피해 선행, 중복 적용 없음, 정상 종료 확인. 상세 로그는 기존 DEBUG 채널 설정으로 제한 활성화.

이 ZIP은 전체 소스 TEST-APPLY 후보이며 요구 기능 전체 구현 완료/배포 승인본이 아니다.

## 0.6.1-rootFix-buildFix — 2026-12-01
- 기준 main `c85118d180d76bc7efb850901bdf22c2d5612820`, tree `93f94c9047eff6fe0c82b35d24edf30271f8657b`. 직전 TEST-APPLY ZIP 447개 파일로 계산한 전체 Git tree가 일치.
- 실제 Actions run 46625704637 / job 142566737137: compileJava, compileTestJava, processResources, test (928/928), jar 성공. build 중 duoDcrtLogOffTest 203개 중 1개 실패. StressPropagationTest.rootReentryDiagnosticPreservesOriginalLedger line 32에서 상세 진단 Map.get(ROOT_REENTRY)의 null unboxing NPE. JAR 업로드 생략.
- 원인: StressPropagation.Session의 상세 진단 Map은 LogSelection.Channel.STRESS 활성 시에만 할당/집계되고 OFF에서는 빈 Map 반환이 계약이다. 물리 Ledger의 unused/reasons는 항상 집계된다. 기존 테스트는 OFF에서 상세 진단 150 Q를 무조건 기대했다.
- 수정: 기존 S0 테스트는 ON에서 ROOT_REENTRY=150, OFF에서 빈 Map을 정확히 검증하고 두 모드 모두 reserved=unused=accounted=150, direct=pending=0, 원인 LOOP_OR_LATE_UNUSED=150, plans=0을 검증한다. S1 200 Q 회귀 테스트에는 direct=120, plasticUnused=30, unused=50, pending=0 및 ON/OFF 상세 집계를 추가하고, 고립 root 75 Q 전체 NO_NEIGHBOR 정산 회귀 테스트 1개를 추가했다.
- 기존 StressPropagation, StressRuntime, 저장 형식, 물리 정책 및 수치 불변. 새 의존성 및 진단 강제 활성화 없음. 기존 전체·ON·OFF 테스트 필터와 Actions/Wrapper 불변. 표시 버전만 `0.6.1-rootFix-buildFix`로 변경; 원장 알고리즘 revision은 유지. 실제 수정본 테스트 예상 수: 전체 929, focused 각 204 (이전 실행과 동일한 테스트 발견 조건 가정). 실제 결과 아님.
- Java 21 전체 282개 문법 파싱 오류 0. 테스트의 Q 기대값과 ON/OFF 분기 정적 검토. 실제 Gradle/JUnit/Actions/인게임은 사용자 검증 대기. 이전 rootFix의 Native/DCRT/회전/Lineage 등 미구현 항목은 이번 빌드 오류 수정으로 해결되지 않았다.
- 사용자: incoming ZIP 하나를 새 ZIP으로 교체 후 Apply, Manual Build. 필요 시 `./gradlew clean test --no-daemon`, `./gradlew build --no-daemon`, `./gradlew duoDcrtLogOffTest duoDcrtTest --no-daemon`. 이전 월드 백업 권장.
