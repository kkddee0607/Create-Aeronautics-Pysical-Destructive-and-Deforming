# PDD 0.6.2 — Physical Destructive and Deforming

운동량 기반 단일 피해 경로 재작업본. 대상 JAR: `physical-destroy-deform-0.6.2.jar`.

- [현행 IDS 1.0.13](docs/PDD-1.0.13-Integrated-Design-Specification.md)
- [개발 검증 보고서](docs/verification/PDD-0.6.2-REWORK.md)
- [검증 규약](docs/PDD-RELEASE-VERIFICATION-RULES.md)

기존 충돌 승인기는 제거하고 실제 solver step 전후 운동량으로 F/Q를 추정한다. Native/callback/국소 형상은 위치와 법선만 제공한다. 기존 World/Plot damage, 변형, 파괴, 물성, Copycat, F 전파, 저장을 보존한다. 새 Stress 예약은 연결 root 영역 경계 전파와 v7 저장을 사용한다. 외력/조인트 분리 및 복합 접촉의 정확도, 모든 장면에서의 복원, 신규 F 단위는 미검증이다.

사용자 검증: `./gradlew clean test --no-daemon`, `./gradlew build --no-daemon`. 전체 빌드/JUnit/Actions/인게임은 미실행. 첨부본 기준으로 개편했으므로 최신 main에 자동 Apply하기 전에 변경 및 삭제 경로를 검토해야 한다.

JVM: `-Dpdd.logs=native,contact,force,damage,stress,deform,commit -Dpdd.diagnostics.mode=DEBUG`
