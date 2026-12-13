# PDD 0.6.2-Fix — Physical Destructive and Deforming

운동량 기반 단일 피해 경로 재작업본. 대상 JAR: `physical-destroy-deform-0.6.2-Fix.jar`.

- [현행 IDS 1.0.13](docs/PDD-1.0.13-Integrated-Design-Specification.md)
- [이전 0.6.2 검증 보고서](docs/verification/PDD-0.6.2-REWORK.md)
- [검증 규약](docs/PDD-RELEASE-VERIFICATION-RULES.md)

기준 main `e2ae05f1149d31b8a6b980ac6c0e533bb0580dc2`. 이번 Fix 명세를 IDS 1.0.13보다 우선 적용했다. 빌드와 인게임 승인 전 개발본이다.

- 물리 step 내부에서 관측한 속도 변화와 중력을 분리한다. Rapier 내부 조인트의 단위와 방향은 미확정이다. PRE 이전에 가해진 추진력의 지속 반작용은 실측 검증이 필요하다.
- 충격 최고값은 관측 누락이나 지급 하한만으로 정산하지 않는다. 관측 체크포인트는 재시작 시 미정산 내역으로 남는다. 세션이 달라지면 블록 동일성을 증명할 수 없어 자동 지급하지 않는다.
- 양측 작업은 commit-outbox 파일이 내구성 있게 생성된 후 기존 v7 응력 저널로 넘어간다. 이 시점 이전의 종료나 저장 실패는 손실 가능 구간이다. 재시도는 고정된 ApplyId와 설치 식별자를 사용한다. 응력 전파가 끝나기 전에 원본과 경계를 저장하고 직접 피해를 해제한다.
- 전체 테스트 선언 837개, 테스트 소스 131개. FixMomentumTest와 FixCommitTest는 수치와 프로토콜 시험이다. T24·27·28·32는 각각 알려진 외력, 질량 변경, 변경 감지, 부분 형상까지만 확인한다. 실제 조인트, 분할, 재설치, Copycat 및 강제 종료 시험은 별도다.
- Apply는 .github와 Gradle wrapper를 보존한다. 기존 Actions의 아티팩트 표시명은 이전 버전으로 남을 수 있다. JAR 버전은 build.gradle에서 결정한다.

사용자 검증: `./gradlew clean test --no-daemon`, `./gradlew build --no-daemon`. 전체 빌드/JUnit/Actions/인게임은 미실행. 첨부본 기준으로 개편했으므로 최신 main에 자동 Apply하기 전에 변경 및 삭제 경로를 검토해야 한다.

JVM: `-Dpdd.logs=native,contact,force,damage,stress,deform,commit -Dpdd.diagnostics.mode=DEBUG`
