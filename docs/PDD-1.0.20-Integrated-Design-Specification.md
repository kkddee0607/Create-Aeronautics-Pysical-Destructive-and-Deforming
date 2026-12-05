# PDD IDS 1.0.20 — 운동량 기반 단일 피해 경로 (0.6.2)

현행 규약은 이 문서와 PDD-RELEASE-VERIFICATION-RULES.md만 참조한다. 과거 분리/재무장/충돌 승인 방식은 요구사항이 아니다. 기준 첨부본: `73187c88969fb124f2145252adc1b80af8b5bf7b`. 비교한 최신 main: `372d23940e9b8bfc8ea718b9c170c083f91d0a09`. 실제 빌드와 게임은 검증 대기 상태이다. 본 문서는 Native가 제공하지 않는 데이터가 측정되었다고 가정하지 않는다.

## 0. 정의와 개발 목표
World와 Sable Plot의 실제 충돌에 대해 손상, 변형, 파괴, 내부 응력을 적용하는 게임 모드다. 기존 승인/재무장 상태가 접지 Plot과 별도의 충돌면에 피해 지급을 막아서는 안 된다. Sable, Create 원본 물리 및 콜백 동작을 보존한다.
## 1. 단위와 입력
JDK 21, Minecraft 1.21.1, NeoForge 21.1.228, Sable 2.0.6 / Companion 1.6.0, Create 6.0.10, Aeronautics 1.3.2. 실제 pipeline step 인수 dt, 동일 solver 호출의 전후 강체 질량, COM, 선속도, 각속도와 관성텐서를 읽는다. Native 기록은 형상 위치/법선이며 F 원천이 아니다. 원본 호출은 한 번만 수행한다.
## 2. 소유권과 시간
`ContactBatchStamp`, UUID, runtime ID, generation, dimension, actual server/level identity를 확인한다. native gameTime과 serverTick은 별개다. 삭제, 재생성, 질량/관성/로컬 원점 변경 구간은 그대로 동일 body로 처리하지 않는다.
## 3. 운동 측정
`MomentumStepCapture`, `SableStepSnapshotMixin`의 PRE_STEP/POST_STEP에서 실제 readPose/velocity/mass를 읽는다. queued forces 이후와 solver 이후의 차이를 사용한다. 불완전한 샘플과 실제 0은 다르다.
## 4. 접촉 위치 공급
`NativeCollisionTelemetry`와 원본 특수 블록 callback을 관측한다. Native force scalar는 게임 피해 예산에 사용하지 않는다. 기존 배열 100개 제한은 여전히 존재한다. 누락된 위치는 현재 실제 충돌 형상 후보에서 보완한다.
## 5. 국소 접촉 복원
`MomentumContactRecovery`는 Plot bounds, loaded owner-local collision shape, PRE/POST 사이 제한된 보간과 SAT를 사용한다. 최대 셀 4096, SAT 8192, witness 256, 작업 32768. 정당한 target을 확인하지 못하면 미지급. 원본 manifold의 완전한 복제나 고속 연속 충돌의 정확한 복원을 주장하지 않는다.
## 6. 충격량 추정
Δp=m(v_post−v_pre), ΔL=I_postω_post−I_preω_pre. 접촉면의 단위 법선과 COM 기준 모멘트암을 열벡터로 구성하여 `MomentumImpactSolver`의 비음수 최소제곱으로 두 body의 동일 접촉에 대해 하나의 J를 추정한다. 다중 접촉에서 측정 운동량을 각 점에 복제하지 않는다. 외력 제거항은 독립적으로 측정 가능한 경우에만 사용해야 한다. 현재 런타임은 0으로 두며 정확한 외력/조인트 분리가 미확정이다. 순운동량 변화의 역문제는 해가 유일하지 않을 수 있고 압축 상쇄나 마찰을 완전히 복구하지 못한다.
## 7. F 변환
J/dt를 게임 F 후보로 사용, 상한 40,000,000. 0.15의 impulse-induced speed 하한과 0.25 위치 대응 허용차는 기존 개발 기본값을 재사용한 미검증 값이지 물리 상수가 아니다. 실제 Native force 단위 및 신규 모델의 게임 피해 규모는 인게임 교정 대상이다.
## 8. 연속 계측과 중복 방지
`MomentumPeakWindow`: 같은 접촉 패치의 연속 측정은 peak 하나로 정산한다. 실제 0 또는 완전한 부재와 누락은 구분한다. 세션/scene/patch, 순서 및 원장 고유 ID를 사용한다. 폐기된 충돌 승인기, 과거 분리 증명, 재무장, 모드 전환을 호출하지 않는다.
## 9. F/Q 발행
`GameImpactCredit`은 순수 예산 및 소유자/타깃 데이터만 담당한다. G(F)=0.1×max(0,min(F,40,000,000)−2), 기본 최대 Q 3,999,999.8. 원천 Q<1은 미발행. 양측 50:50, 불명확한 측 몫을 반대측에 이전하지 않는다. `pdd.momentum.forceEnter/forceFloor/forceGain/maxGroupQ`는 게임 수치이며 기본값 유지.
## 10. 대상 확인
`OwnerResolver`, `SableConsumerTargets`, `OwnerLocalTargetCandidates`는 owner-local 위치, 실제 shape, fingerprint, loaded 여부를 확인한다. 미확정 target을 임의로 생성하지 않는다. 타깃 검증은 피해 위치 안전성이지 최초 충돌 증명이 아니다.
## 11. 접촉면 분산
`SableContactRegions`, `BilateralContactSurface`, `ContactFacePatch`: 여러 면의 실제 형상 대응을 계산, 확인된 부분과 미확정 영역을 구분한다. Native force의 동일/차이를 이유로 접촉면을 분리하지 않는다. 미확정 영역은 reserved로 원장에 남기고 꼭짓점에 몰아주지 않는다. 정밀 면적/회전 복원은 형상 예산과 실제 자료에 제한된다.
## 12. 힘 전파
`ForcePropagation`의 기존 F-first 알고리즘과 F 보존 원장 유지. 측별 32768 노드 상한. 기존 방향별 70:30, 접촉 감쇠 및 F 경로 정책 유지. 유효한 양수 하류 Q는 1 미만이라는 이유로 다시 절단하지 않는다. 소수 손상은 기존 fixed-point 정책으로 처리한다.
## 13. 교차 소유자
`VerifiedContactGraph`는 실제 접촉 기록과 현재 target을 검증한 secondary 관계에만 사용한다. 자체 양수 예산 또는 열린 peak가 있는 pair는 secondary 목록에서 제외한다. 전파된 F를 새 충돌 예산으로 만들지 않는다. 동일 capture stamp가 아닌 위치는 transport 근거로 쓰지 않는다.
## 14. 물성
기존 물성 CSV 및 MaterialRegistry, MaterialProperties, TargetMaterials의 H/T/D/E와 unbreakable 계약을 보존한다. 물성의 추론/override/태그/등록 순서는 실제 기존 소스와 리소스가 권위 있다. 새 충돌 모델을 맞추기 위해 물성 수치를 바꾸지 않는다.
## 15. Copycats+
실제 재질 조회와 owner-local NBT/재질 revision을 보존한다. 조회 불가 시 재질을 임의로 꾸며내지 않는다. 저장과 대상 검증의 실제 호환 경로를 유지한다.
## 16. DamageModel
기존 direct 60%, plastic 15%, stress 25%. 경도/탄성/연성 계산은 기존 DamageModel과 테스트의 수치를 유지한다. 기본 settings (.08,1.5,.15,1.5,2.6,1), opposing-contact F alpha .4. 흡수/미사용/소수 누적 및 파괴 기준을 변경하지 않는다.
## 17. 원장
`ContactCreditLedger`는 Source.MOMENTUM과 실제 봉인 Budget을 받아 F/Q를 분배한다. 가짜 승인 Decision이나 후속 승인기를 사용하지 않는다. 원천/양측/노드별 배정, 미사용, 감쇠, 미해결량을 보존한다.
## 18. 방향과 변형
`TargetDirections`, `MovePlan`, `MoveRuntime`은 확인된 실제 접촉 법선과 전파 방향으로 움직임을 결정한다. 방향 충돌이나 대상 불확정인 경우 이동을 지불하지 않아도 유효한 직접 damage와 Q 정산은 별도로 유지한다. 차단 변형/저장 계약 유지.
## 19. World commit
WorldCommitService.offer에서 실제 기존 원장 및 대상 material로 intent 생성, 실제 서버 틱에서 readback과 상태/손상/파괴 처리. offer 성공은 파괴 성공을 의미하지 않는다.
## 20. Plot commit
PlotCommitService.offer, lifecycle binding과 UUID/generation 확인, local target로 실제 mutation 실행. 다른 Plot이나 World의 동일 정수 좌표로 오지급하지 않는다.
## 21. Stress 예약
확정 Q의 Stress 몫만 예약한다. 재진입과 재시도는 새 Q를 발행하지 않는다. 기존 예약 복구와 receipt idempotence 유지.
## 22. 연결된 root 영역
새 예약은 S1+S2+ROOT_BOUNDARY 정책. 검증된 연결 root들을 하나의 영역으로 처리하고 내부 면을 제외한 실제 경계 이웃에 합산 Q를 분배한다. 단절 root, stale/unavailable/denied와 경계 부재는 분리하여 정산한다. 한 번 소비된 Q를 재발행하지 않는다.
## 23. 파괴 전 graph 봉인
새 root-boundary 예약은 기존 제한된 snapshot/plan을 끝낸 후 direct origin을 해제한다. 파괴 전 읽기와 durable publication 및 CAS를 유지한다. 대형/미로드 graph는 기존 TTL/작업 상한에 의해 대기할 수 있다. 즉시 직접 피해의 무조건 보장은 아니다.
## 24. Stress 전파와 저장
기존 depth 4, maxNodes 128, tick work 512, minQ 1/256, TTL 1200 기본값. 새 예약 v7에 rootBoundary 플래그 저장; 이전 v1~v6 reader와 기존 예약 정책 유지. S2 parcel, 합류, 재진입 금지 및 receipt 보존.
## 25. Lineage
Plot 분할, 이동, 해체, owner generation 변경과 HeatMap/damage 상태 이전 계약 유지. 다른 owner의 과거 기록을 신규 owner의 충돌 근거로 쓰지 않는다.
## 26. 저장 복구
World/Plot 영속 damage, 고유 ApplyId, PREPARED/DEFERRED/receipt, 저널 CRC와 원본 recovery 기능을 보존한다. 이미 소비된 Q를 재발행하지 않는다. 신규 v7 기록을 옛 버전 writer로 읽을 수 있다고 주장하지 않는다.
## 27. 수치 안전
유한 입력, 양의 dt, 유효 질량 및 관성, 분모, 범위, 상한을 확인한다. 로그 비활성 여부가 기능을 바꾸지 않도록 한다. 잔차와 비유일성은 정보 부족의 표시이며 유일한 정확한 충격량 증명은 아니다.
## 28. 실행 계약
`PhysicalDestroyDeform`의 단일 `MomentumRuntimeBridge` 연결만 실행한다. Native callback 횟수, 순서, 응답, 반환값 보존. 관측 queue는 bounded. 서버 스레드에서 target/commit을 처리한다. 원본 모드 원격 수정이나 Native 재배포는 없다.
## 29. 설정
충돌 승인 모드 및 재무장 스위치 없음. 게임 F/Q 수치 및 기존 material/stress 설정만 유지. JVM `-Dpdd.logs=native,contact,force,damage,stress,deform,commit -Dpdd.diagnostics.mode=DEBUG`.
## 30. 진단
[PDD-MOMENTUM] START/SUMMARY/CREDIT, captured/dropped/errors, ambiguous/unavailable/unresolved/missingLocation/recoveredWitnesses/recoveryExhausted, F/Q/unused, 실제 commit와 Stress receipt를 대조한다. 측정치만 보고 실제 파괴 성공이라고 주장하지 않는다.
## 31. 소스 정리
삭제된 승인 전용 소스, 테스트, 설정, 과거 버전별 검사 체인을 재도입하지 않는다. 기존 이름의 순수 geometry/원장/저장/진단 코드는 해당 실제 기능 때문에 남길 수 있다. 단순 이름 변경이 기능 제거를 의미하지 않는다.
## 32. Gradle
Java 21, Wrapper/NeoForge/공식 Sable compileOnly 및 Companion test runtime 의존성 보존. `momentumQuietTest`, `momentumSourceCheck`, 일반 test/check에 실제 현재 테스트를 연결한다. 고정 옛 테스트 개수로 검증하지 않는다.
## 33. JUnit
계산, 합류, 중복, 반발, 회전, 불완전 observation, peak, owner-local geometry, budget, 소수 Q, root boundary, v7 roundtrip 및 기존 안전/저장 회귀를 검증한다. 삭제된 알고리즘만 참조하는 테스트는 삭제, 남은 계약의 단언은 보존한다.
## 34. 인게임 1차
정지·미끄럼→벽, 벽 접촉→바닥, 접지 Plot 피격, Plot-Plot 반발, 회전, 넓은 접촉면을 순서대로 시험한다. 각 장면 실제 로그와 블록 변화 대조. 바닥 지지에 무한 Q 없음, 독립 충돌 누락 없음, 동일 원천 중복 없음이 목표이다.
## 35. 인게임 2차
동시 다중 접촉/추진기/조인트, Plot 분할과 Copycat, Stress 전파와 직접 피해 순서, 저장 후 재접속, 반복 충돌, F/Q 회계 비교. 단위와 속도 바닥값을 검증한다. 미확인 오차를 해결한 것으로 간주하지 않는다.
## 36. 실제 검증 및 배포
AI는 정적/수치 검토 및 ZIP 생성, 사용자는 `./gradlew clean test --no-daemon`, `./gradlew build --no-daemon`, Actions와 인게임. 프로젝트 루트, 필수 파일 및 CRC 확인. 최신 main과 원본 tree 차이를 밝힌다. 현재 산출물은 실증되지 않은 소스 재작업본이고 최신 main Apply 적합성도 미확정이다.
## 37. 남은 위험 및 완료 기준
외력·조인트 impulse 및 지속 지지력의 정확한 분리, 동시 압축의 null-space, native effect의 substep 미식별, 제한 복원의 누락, 접촉 크기/게임 F 단위 교정, 실게임 접지 피격/벽 충돌 및 성능 회귀는 실제 검증 또는 추가 데이터가 필요하다. 기존 Sable의 수치 부족 때문에 유일한 실제 충격을 복원할 수 없는 장면이 존재한다. 정확한 물리 해결은 모든 충돌에 대한 측정 가능한 추가 정보가 필요하다. 0.7.x 진입은 핵심 인게임 검증과 실제 빌드 성공 이후다. 이후 버전의 외부 충격·시각·DVT 연동 등은 별도 사용자 확정 개발 지시를 적용하며 이번에 임의 구현하거나 삭제하지 않는다.
