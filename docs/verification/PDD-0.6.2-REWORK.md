# PDD 0.6.2 — 전체 소스 재작업 검증/인계 보고서

## 기준과 배포 범위
- 첨부 원본 `PDD-0.6.1-pleaseFix-source.zip`, SHA `73187c88969fb124f2145252adc1b80af8b5bf7b` 기반. 이전 작업에서 해당 Git tree와 누락된 incoming/.gitkeep 복원 후 비교 일치. 최신 main 조회 SHA `372d23940e9b8bfc8ea718b9c170c083f91d0a09`와 변경 파일 목록 비교. 최신 main 전체 바이트를 다시 복원한 것은 아님.
- 이전 0.6.2 체크포인트를 실제 로컬 수정한 전체 프로젝트. ZIP은 Apply 구조에 맞는 루트이지만 최신 main에 대한 Apply 안전성과 실제 빌드를 확정하지 않음. 원격 변경 없음.
- Sable 2.0.6, Create 6.0.10, Aeronautics 1.3.2, Copycats+ 3.0.11 첨부 JAR 검토. Sable/Companion/Rapier 실제 API 중 pipeline/readPose/velocity/mass, LevelPlot bounds, 관성 관련 호출 확인. Native getConstraintImpulses 존재 확인과 정확한 물리 시점/좌표계/부호의 확정은 별개.

## 구현한 변경
1. 구형 충돌 승인 클래스/모드/진단 전용 승인 수식과 폐기 알고리즘 전용 회귀를 제거. `GameImpactCredit`은 measured Budget과 소유자 자료형만 유지. Native F는 원천 예산에서 제외. MomentumRuntimeBridge에서 실제 ledger와 World/Plot offer 호출.
2. 실제 solver step 전후 계측 및 NNLS, patch peak 단일 예산. 연속 관측 누락과 실제 0 구분. Native/callback/보간 SAT에 의한 위치 보완을 실제 코드에 추가. 중복 셀쌍, 셀/SAT/전체 작업 수 제한, stale shape revision 검증.
3. 기존 접촉면 복원 유지 및 Native F 값에 의한 분리 제거, 부분 복원 활성화, 소수 하류 Q 유지. 동일 capture의 양수 예산 없는 secondary만 교차소유자 transport 후보로 연결. 실제 연결 성공은 미검증.
4. Stress의 새 예약은 연결된 root의 합산 Q를 영역 외부 경계에 지급. 기존 S1/S2 및 원장/receipt 유지. 신규 v7 저장, 기존 v1~v6 정책 복구. 신규 예약은 bounded plan 완료 후 direct origin 해제. 따라서 그래프를 먼저 보존하지만 처리 예산/미로드에 의해 direct 피해가 늦어질 수 있음.
5. 신규 IDS 1.0.20, 설정 namespace, Gradle 집중 테스트/정적 검사 갱신. 역사적 충돌 승인 문서는 삭제, 실제 남은 안전/재료/저장 회귀 보존. 폐기된 전용 테스트 삭제 목록은 scripts/retired-test-suites.txt. 변경 경로는 SOURCE-CHANGES.tsv.

## 사전 검증 (실제 실행 범위 명확히 구분)
- Java parser: 254 소스, 구문 오류 0. 이 검사는 타입/외부 API 연결이나 JUnit 성공을 증명하지 않음.
- JDK 21 standalone javac: FrameMath, ImpactMath, MomentumImpactSolver, MomentumPeakWindow, MomentumContactMath, GameImpactCredit, ContactGeometryProof 7개 순수 소스 컴파일 성공. StressPropagation 별도 컴파일은 독립 classpath에 SLF4J가 없어서 완료되지 않음. Gradle은 실제 의존성을 선언하고 있지만 해석 결과 미검증.
- 정적 계약 검사: 아래 결과. 전체 source의 삭제 심벌/폐기 property 문자열, metadata, 실제 경로, 집중 테스트 소스, 복원 및 root 경계 연결 확인. 800개 @Test 선언, 129 테스트 소스. 실제 발견/실행 테스트 수가 아님.
- 가상 수치: 질량2, Δv=(4,0,0), 단일 법선 X에서 J=8, dt=0.025일 때 F=320, Q=31.8, 양측 15.9. 단일 충격의 양측 반대 방향을 독립적으로 두 번 지급하지 않음. root 세 개 10/20/30 Q와 하나의 유효 외부 경계에서 초기 전달 60 Q, 같은 원장의 소비/흡수/미사용으로 종결. 단위/실제 인게임 결과와는 구분.
- compileJava/compileTestJava, processResources, JUnit, clean test, build/JAR, Actions, 인게임 모두 실제 미실행/미검증.

## 남은 한계 (완성본으로 확정 불가)
- 관측된 순운동량만으로 추진기·조인트·마찰·지속 지지력과 충돌 충격의 기여를 유일하게 분리할 수 없다. 현재 런타임의 독립 외력 제거항은 0이다. 정확한 외력/조인트 분리 알고리즘 미완료. 0.15 속도 하한/0.25 witness 허용차와 F의 실제 단위 교정이 필요하다.
- Native 배열에 substep ID가 없고 100개 cap 존재. 국소 복원은 실제 구현했지만 유한 샘플/SAT와 work cap 때문에 모든 누락/고속 회전/복합 충돌을 복원하지 못할 수 있다. 순운동량 상쇄는 NNLS에서도 정확한 충격을 유일하게 알 수 없다. 외력 혼입으로 오지급 가능성도 남는다.
- 최신 main 전체 byte-identical 복원과 통합 빌드, 모든 새 API 호출의 실제 런타임 확인은 미완료. 이 때문에 원격 Apply용 완성본 인증은 하지 않는다. 소스 전체와 검사 결과는 제공한다.

## 사용자 검증
1. 별도 로컬 작업 디렉터리에 ZIP을 풀어 `./gradlew clean test --no-daemon`, 이어 `./gradlew build --no-daemon` 실행. 실패 시 최초 오류와 XML/로그 확인. 신규 jar 목표명 physical-destroy-deform-0.6.2.jar. 기존 월드 사용 전 백업(Stress v7의 옛 버전 하위 호환 writer는 미보장).
2. JVM `-Dpdd.logs=native,contact,force,damage,stress,deform,commit -Dpdd.diagnostics.mode=DEBUG -Dpdd.rog.maxPerTick=192 -Dpdd.rog.maxCharsPerTick=131072`
3. 1차: 정지 20초, 미끄럼, 벽 충돌, 벽에 닿은 상태에서 바닥 충돌, 접지 Plot 피격, 회전, Plot-Plot 재충돌 및 넓은 면. [PDD-MOMENTUM] START/SUMMARY/CREDIT, 실제 COMMIT/블록 변화 대조. 정지 무한 피해 없음, 독립 충돌 정상 처리, 중복 원천 없음이 합격 기준.
4. 2차: 복합 접촉/추진/조인트, Stress 경계 전파, 분할/Copycat/저장 재접속. F/Q 회계, 실제 손상/변형/파괴, TTL/포화/회복, heap/지연 비교. 로그와 빌드 결과가 있어야 0.7.x 진입 여부 판단 가능.

### 실제 정적 검사 출력
```text
PASS metadata
PASS entrypoint
PASS old runtime not in production
PASS one original solver call
PASS single source
PASS actual commit wiring
PASS mixin present
PASS focused test sources
PASS release README
PASS retired symbols absent
PASS retired runtime properties absent
PASS geometry recovery wired
PASS root boundary active
PASS stress journal v7
PASS current IDS
JUnit @Test declarations (inventory, not executed): 800 files: 129
```
