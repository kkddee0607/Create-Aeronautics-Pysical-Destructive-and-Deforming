# 0.6.1-newFix 개발 검증

**상태** — 기본 Sable 2.0.6에서 신규 충돌 피해는 OFF. CAP-NCB 및 CAP-IMPACT는 BLOCKED. 이 소스만으로 착지, 벽 충돌, Plot 간 충돌 파괴를 시험할 수 없다.

| 항목 | 근거 |
|---|---|
| sourceCommit | main 460d2a0b248449cb0891a6ec1b39318101c02930, tree f2fd608bee303210849c228544758270d5a91249 |
| algorithmRevision | IDS 1.0.19 §6.3–4, §8, §30.5. 실제 원인이 확정된 이후에 사용할 계산과 새 예약의 S2 정책 |
| environment | OpenJDK 21.0.13, Linux. 기본 빌드 대상 NeoForge 21.1.228 |
| artifactHashes (SHA-256) | Sable 배포 JAR 9c199157843bf953a47dff625fc5bb41c01a90538d35ad18e6996bbcb8a617c2, 내부 Rapier JAR 0f0ec5f9a0cdbff937fb36542eb568988f27e6eb7f848cb4df35ad202ced53a7 |
| wrapper | gradle-wrapper.jar SHA-256 7a9ce74cff467ca1bf60a4fcd9f05185acceda4d0f382434d393e17864262c5d |
| evidenceRef | Sable ad8b4d377741fbd923f4d863b2cf9e462daff9a6, Rapier 38e92f117590862481a53df6fc69a5d893e29186, 배포 파일 [Modrinth fg9dTRz9](https://modrinth.com/mod/sable/version/fg9dTRz9) |

## Native 공급 확인

배포 JAR 안의 Rapier3D 선언을 javap -p -s로 검사했다. step(JD)V, clearCollisions(J)[D가 있으며, 실제 접촉 제약의 PRE/POST, 세대 및 성분 귀속을 읽는 별도 drain은 없다. getConstraintImpulses(JJ[D)V는 별도 joint handle을 받는다. Sable의 event_handler.rs에서 point마다 pair의 total_force_magnitude를 복사하고 lib.rs의 clearCollisions에서 100개로 자른다.

Rapier velocity_solver.rs의 solve_constraints는 내부 substep마다 외력 속도 증가분을 먼저 더한 뒤 contact/joint update, warmstart, PGS, 위치 적분, bias 없는 stabilization을 수행한다. contact_with_coulomb_friction.rs의 writeback은 마지막 warmstart와 누적 impulse를 별도로 기록한다. 이 두 값의 차이만으로 접지 반력과 새 충격을 분리할 수 없다. Sable/Rapier 수정 배포 허가는 확인되지 않았다. 두 프로젝트의 소스나 Native 바이너리는 이 ZIP에 포함하지 않았다.

## 변경과 경계

- 기존 효과 배열과 특수 블록 콜백을 읽던 mixin 및 사전 프레임 수집을 제거했다. Plot 물리 수명 진단, lineage, 저장·예약 복구와 서버 커밋 처리는 유지한다. 기존 예측 승인 브리지는 역사적 회귀 픽스처용 test source set으로 이동했다.
- NativeImpactBudget은 **한 원인에 이미 귀속된** 접점별 입력을 받아 같은 실제 시간 구간의 J/dt를 합산한다. 정확히 같은 접점 재전달은 한 번 계산하고 충돌하는 중복 값과 서로 다른 dt를 거부한다. 구간이 다르면 peak를 사용하며 F 및 양측 Q 상한을 적용한다. 입력 취득, 원인 추출, 배치 간 영속 중복 방지, 서버 커밋은 이 계산의 기능 범위 밖이다.
- 하류 F-first의 노드 및 최종 측별 cap 조정에서 소수 Q를 보존한다. E=0, F=100 직렬 5블록의 Q는 4.8, 2.3, 1.05, 0.425, 0.425로 합계 9.0이다. 새 응력 예약은 S1+S2로 생성하고 과거 journal은 저장된 정책을 따른다.
- Gradle은 전체 JUnit, 진단 OFF 집중 시험, 현재 소스 계약을 검사한다. 교체된 승인 모드 전용 Gradle 체인과 과거 버전 전용 소스 문자열 검사를 제거했다. 예전 모드를 직접 다루는 기존 단위 fixture는 전체 테스트에 포함한다.

## 검증 결과

| testCommand / 시험 | result |
|---|---|
| python3 scripts/check-newfix-contract.py | PASS. JUnit @Test 선언 1,147개를 확인했다. |
| JDK compiler tree API parse, -source 21 | PASS. main/test Java 320개 파일 구문 해석 |
| StressPropagationSelfTest.main, Java 21 | PASS. 19개 시나리오, 결정론적 무작위 그래프 200개 포함 |
| Java 독립 수치 검사 | PASS. 주어진 충격 성분의 구간 합·peak, 재전달 충돌 거부, 정지 지지의 0 입력, F/Q 상한, S2 예약 합계 |
| ./gradlew test build --no-daemon | Wrapper 캐시 lock 디렉터리 생성에서 중단. Gradle 빌드/JUnit NOT_RUN |
| Actions / 인게임 / Native solver 자료와 결과 대조 | NOT_RUN |

**remainingRisk** — 실제 배포와 대응하고 사용 승인이 확인된 native source, solver 구간·constraint·owner 대응과 지속 하중의 분리 근거가 필요하다. 그 뒤 CAP-NCB와 CAP-IMPACT를 실제 접지·측면 충돌·미끄럼·회전 장면에서 통과시키고 동일 cause를 실제 서버 Credit, target/commit에 연결해야 한다. 현재 버전의 독립 시험은 이 검증을 대신하지 않는다.
