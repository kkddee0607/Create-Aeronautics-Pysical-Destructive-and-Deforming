# PDD 0.6.1-duoMoreFix 근본 원인 및 해결 알고리즘

분석 기준: GitHub main `666171bf80e5072c9d9fe987a7298da3456c673f`, IDS 1.0.10, 이번 첨부 로그 2개, Sable 2.0.6 및 관련 첨부 JAR. 해결 설계만 작성했다. 프로젝트 소스 수정·Gradle·JUnit·Actions 실행은 하지 않았다.

## 1. 결론과 증거 수준

현재 문제는 Stress 하나로 설명되지 않는다. Native 관측 손실, 관측과 승인 상태의 혼용, Plot–Plot 지역 재무장 미지원, 승인 레코드와 면 복원 레코드의 결합이 서로 다른 단계에서 작용한다.

| 판정 | 확인 내용 |
|---|---|
| 확정 | Java가 받는 15-double 배열에는 절단 전 개수·Pair별 누락 수·레코드별 substep/접촉 생성 자세가 없다. 기존 공개/패키지 API에서 이를 복구하는 읽기 경로를 확인하지 못했다. |
| 확정 | IDS가 인용한 Sable Rust 소스의 `clearCollisions`는 scene 보고 버퍼를 `truncate(100)`한 뒤 직렬화하고 전체 버퍼를 비운다. Java 재호출로 꼬리를 가져오는 구조가 아니다. |
| 확정 | `DcrtContactBatch`의 `WorldFootprint`, `positiveWorldGap`, 브리지의 `localRegionGap`은 World–Plot 전용이다. Plot–Plot 최초 접근은 별도 경로로 가능하지만 지역 분리 후 재무장은 동등하게 구현되지 않았다. |
| 확정 | Native 포화로 지역 선택이 거절되어도 브리지의 별도 `incomplete` 조건에는 `saturatedPoll`이 없다. 일반 `credit.step`으로 들어가면 미승인 접촉도 Pair `ARMED→ACTIVE`를 일으킨다. 이는 실제 Q 소비와 다르지만 재시도 기회를 좁힌다. |
| 확정 | Episode 77은 50개 중 접근 승인 8개만 복원으로 넘어가고 초기 Seed가 양측 각각 1개가 됐다. 축소는 Stress 이전이다. |
| 확정 | `DCRT_WITNESS_PROOF`는 `sample()` 경로여서 DEBUG만으로 출력되지 않는다. 첫 로그 마지막 누적 계수는 `126/0/126`이다. |
| 미확정 | 제외된 42개가 모두 정상 충돌면인지, 실제 충돌이 넓은 면인지. 현재 로그에는 전체 원시점·각 접근 속도·형상 스냅샷이 없다. |
| 미확정 | 배포 Native 바이너리와 pinned Rust 소스의 완전한 빌드 동일성. Java JAR 경계는 직접 역분석했고 Rust 알고리즘은 지정 커밋 소스로 확인했다. 이를 Native 바이너리 전체 검증으로 표현하지 않는다. |

따라서 기존 분석의 “접촉면은 해결됐으니 Stress를 우선 수정”은 이번 로그의 원인 분리에 맞지 않는다. 접촉 파이프라인을 먼저 고쳐야 한다. 단, 0.5.0으로 전체 되돌리거나 안전 임계값을 늘리는 방식은 채택하지 않는다.

## 2. 실제 분석 범위

- GitHub API로 main SHA 확인 후 git으로 같은 커밋 확보. 추적 파일 431개를 Git blob SHA와 비교해 불일치 0개. `git fsck --connectivity-only` 이상 없음, 작업 트리 변경 없음.
- `build.gradle`, Wrapper 관련 구조, src/main/src/test, Build/Callback/Apply 워크플로 확인. Apply 보호 루트는 `.git`, `.github`, `incoming`, `gradlew`, `gradlew.bat`, `gradle`이다.
- 이번 `latestlog.txt`: 3,718,578바이트, 8,379줄. `latestlog (1).txt`: 4,619,718바이트, 10,204줄. 과거 3개 로그의 통계를 섞지 않았다.
- Sable 내장 `sable_rapier` JAR의 `Rapier3D`, `RapierPhysicsPipeline` 및 본체 `SubLevelPhysicsSystem`을 CFR로 역분석했다. `clearCollisions(long)`은 package-private native, `processCollisionEffects()`는 private다. 후자는 `postPhysicsTicks()`에서 실행된다.
- True Impact의 배열 관측도 `clearCollisions` 반환 이후다. Collision Damage/Sable Impact의 블록 콜백 교체는 절단 전 동일한 force 보고 전체를 제공하는 대체 API가 아니다. 해당 방식을 PDD에 복제하지 않는다.
- `sable_optimizer` JAR은 비활성 Plot의 `updatePose`를 취소할 수 있다. 물리 속도와 `logicalPose`가 같은 시점이라는 가정을 깨뜨릴 잠재적 호환 지점이다. 이번 두 로그의 로드 목록에는 해당 모드가 확인되지 않아 이번 원인으로 단정하지 않는다.
- Create, Aeronautics bundled, Copycats JAR의 패키지/내장 구조를 확인했다. 전체 모드의 모든 API를 감사한 것은 아니다. 이번 설계는 새 Create/Aeronautics/Copycats API를 요구하지 않고 기존 OwnerResolver·재질/형상 어댑터를 유지한다.

## 3. Native 100개 상한

### 3.1 현재 배포본에서 가능한 것과 불가능한 것

원래 호출 흐름은 `각 Java physics substep → Rapier step → 모든 substep 종료 → postPhysicsTicks → processCollisionEffects → clearCollisions → 원래 효과 처리`다. Native 보고 버퍼는 여러 substep의 레코드를 누적할 수 있다.

Rust `handle_contact_force_event`는 하나의 contact-pair force 값을 manifold의 여러 point에 반복 기록한다. 따라서 레코드 수는 접촉 블록 수/면적/독립 충격 수가 아니고, 동일 scalar도 안정된 manifold ID가 아니다.

이 force가 같은 Native contact-pair의 여러 manifold에 복제됐다면, wall 레코드만 선택해도 물리적인 floor 힘 성분을 수치상 분해했다고 할 수 없다. IDS의 `max(eligible F_raw)`는 승인 영역을 고르는 게임 예산 정책이다. 지지 seed/독립 credit은 제외할 수 있지만 원시 총 force의 지역별 실제 기여율은 현 payload로 구할 수 없으며, 임의 비율로 빼지 않는다. 또한 complete는 이 source가 보고하기로 한 레코드의 완전성이지 엔진의 모든 저강도/미보고 물리 접촉을 관측했다는 뜻이 아니다.

반환 100개가 정확히 전체 100개였는지, 1,000개 중 앞 100개였는지는 현 payload로 구별할 수 없다. 관측된 Pair P가 8개뿐이어도 숨은 꼬리에 P의 기록이 더 있을 수 있다. 공간적 gap 검사는 물체의 분리를 증명할 수 있지만 보고 버퍼의 완전성을 증명하지 못한다.

금지할 우회:

- `clearCollisions` 재호출/중간 substep drain: 원본 소비 시점과 효과를 바꾸고, 첫 호출에서 꼬리가 이미 폐기된다.
- Java 반환 후 바닥 레코드 삭제: 이미 사라진 다른 충돌을 복구하지 못한다.
- 100개 중 특정 Pair의 개수가 작다는 이유로 complete 처리.
- 침묵/관측 누락을 분리로 처리, 속도·질량으로 누락 F 추정.
- 모든 블록에 새 Native 콜백 설치, 콜백 반환 변경, 기존 100개 순서나 내용을 바꾸는 force 정렬.

### 3.2 권장 분리: 기존 API 경로 + 별도 관측 확장

**PDD만 수정하는 경로:** 포화는 UNKNOWN으로 보존하고 상태 소비 오류·복원 증거 손실·재무장을 수정한다. 포화로 전혀 전달되지 않은 충돌은 이 경로만으로 복구할 수 없다.

**Native 포화까지 해결하는 경로:** Sable 쪽에 별도의 읽기 전용 관측 채널이 필요하다. 다음은 새로 구현할 인터페이스 계약이며 현 JAR에 존재하는 API가 아니다. IDS §21.1/21.2의 현 observer 계약은 그대로 유지하고, 별도 capability/ABI 및 배포 검증을 명시해야 한다. PDD 단독 ZIP으로 해결 완료를 주장하면 안 된다.

구현 위치/순서:

1. Native 보고 생성 시 원래 `reported_collisions`와 원래 콜백은 그대로 유지한다.
2. 같은 보고 사실에서 PDD 전용 bounded 관측 버퍼와 Pair별 생산/손실 계수를 갱신한다. 모든 physics 계산 결과는 불변이다.
3. 원래 `clearCollisions` 호출의 절단 직전, 해당 scene/tick 관측 배치를 봉인한다. 원래 배열은 기존 첫 100개, 기존 순서·수치로 반환하고 기존 clear 동작도 유지한다.
4. PDD는 봉인된 별도 배치만 읽는다. 원래 큐를 비우거나 콜백을 재호출하지 않는다. 중복 배치는 batch sequence로 한 번만 소비한다.
5. 확장 capability가 없거나 ABI/scene/sequence가 맞지 않으면 기존 보수 경로로 내려간다.

관측 배치의 필수 메타데이터: `sceneGeneration, nativeTick, batchSequence, begin/end fence, body incarnation, produced/retained/dropped per Pair, directoryComplete, overflow flags`. 생산된 보고가 하나도 없는 Pair까지 부재를 증명하려면 Pair directory 전체의 완전성도 필요하다. 동일 body ID 재사용을 UUID로 나중에 임의 연결하지 않는다.

Pair complete 판정은 `sealed && 동일 scene/owner epoch && produced==retained && dropped==0 && 배치 전달 누락 없음`이다. 글로벌 legacy poll이 100개여도 확장 채널이 P를 완전히 전달했다면 P만 독립적으로 complete가 될 수 있다. Pair directory 자체가 잘리면 디렉터리에 없는 Pair의 완전성은 UNKNOWN이다.

### 3.3 바닥 점유 해결과 비용 제한

추가 채널은 글로벌 선착순 FIFO 대신 bounded Pair별 버킷을 사용한다. 한 Pair가 다른 Pair의 용량을 모두 빼앗지 않도록 예약을 분리하고, 소비 시 공정하게 순회한다. 원래 Native 100개 버퍼는 바꾸지 않는다.

바닥 접촉을 생산 시 삭제하는 것은 피한다. 분류 오류가 원인 증거를 없애기 때문이다. 먼저 원시 보고를 보존하고 PDD에서 지지/신규 충돌을 분류한다. 압축은 같은 Pair·같은 생성 시점·동일 양측 점/법선/프레임 등 의미가 완전히 같은 레코드에만 허용하며 반복 수와 최대 scalar를 보존한다. 위치 근사 양자화로 다른 접촉을 합치지 않는다.

기존 PDD 관측 상한/형상 감사 상한은 유지한다. 별도 버퍼·Pair directory에도 고정 용량과 손실 계수가 필요하다. 초과하면 해당 Pair만 UNKNOWN이며, 안전한 무제한 완전 관측은 보장할 수 없다. Native hot path에서 파일 IO·JNI 사용자 콜백·블록 조회·대기형 큐를 실행하지 않는다. 진단 할당 실패가 원래 물리를 실패시키지 않도록 한다.

추가 native step ID는 Java substep과 연결할 수 있지만 Rapier 내부 CCD/접촉 생성 시점까지 자동 증명하지는 않는다. 보고 시점의 자세를 접촉 생성 자세로 둔갑시키지 않는다. 정밀 복원에 쓸 자세는 별도 source-phase 계약으로 검증해야 한다.

## 4. DCRT Plot–Plot: 양측 지역 증명

### 4.1 실제 제한

`WorldFootprint`의 World 평면·대상 목록, `positiveWorldGap`의 전체 Plot AABB 투영, `localRegionGap`의 World full cube 재검사는 Plot–Plot에 적용되지 않는다. World 지지 접촉은 다른 Pair의 원장을 직접 잠그는 규칙이 아니라 글로벌 poll 포화, snapshot/법선 변화, 불완전한 지역 증명과 결합할 수 있다. “World에 닿았으니 Plot–Plot 금지”라는 단일 조건으로 설명하면 부정확하다.

현재 `DcrtSpatialFootprint.Surface.relation`은 상대 선형변환이 같을 때만 translation sweep으로 DISJOINT를 낸다. 회전하면 UNKNOWN이다. 또한 같은 owner 표면이 연결됐다는 이유만으로 두 접촉이 연결된 것으로 보는 보수 경로와, 새 지역에 양측 표면 전체의 단절을 요구하는 경로가 있다. 넓고 평평한 공통 면 위의 서로 다른 접촉을 구별하기 어렵다.

### 4.2 새 데이터: 양측 face-pair footprint

World를 항등 pose인 owner로 취급해 공통 자료구조를 쓴다. 새 타입은 PDD 내부 설계다.

- Pair owner/generation, capture/tick, COM·shape·material revision.
- A/B 각 실제 collision-box 외부 면의 local polygon, inward normal, block identity/incarnation.
- 실제 대응하는 `(faceA, faceB, contact-domain)` 간선.
- 관측 자세 A/B와 상대변환 `T_AB = inverse(T_A) × T_B`.
- bounded 경계/guard, 관측 품질, 기존 consumed lineage, 마지막 긍정 gap 샘플.

면은 렌더링 면이 아니라 기존 Sable 대응 VoxelShape에서 구한다. composite 내부 면은 제외한다. World/Plot 좌표, storage/embedded/body 좌표를 별도 타입 또는 명시 필드로 구분한다.

### 4.3 지역 연결성 및 회전 대응

1. 같은 capture의 source-valid 레코드를 방향 후보로 묶는다. 30°/40°는 기존 분류값을 유지한다.
2. R2로 양측 실제 local face를 얻는다. seam에서 여러 블록이 후보여도 하나를 임의 선택하지 않는다.
3. 양측 face-pair가 이루는 접촉 영역의 그래프를 만든다. 한쪽 고체 표면이 연결됐다는 사실만으로 간선을 연결하지 않는다. 양측 대응 접촉 영역이 실제로 연속이어야 한다.
4. 이전 footprint와 현재 footprint를 상대변환으로 같은 local 기준계에 옮겨 비교한다. 회전은 꼭짓점 전체를 변환하고 normal은 검증된 normal transform을 쓴다. centroid/대표 블록 한 점의 이동으로 새 지역을 만들지 않는다.
5. 연속 접촉 추적은 공통 face identity, 실제 접촉 영역의 겹침, 검증된 이동 구간의 보수적 swept bound로 한다. swept bound의 겹침은 연속 가능성일 뿐 신규 승인 근거가 아니다.
6. 분리·합류가 모호하면 기존 consumed latch를 합집합으로 승계한다. 새로운 region ID를 얻었다는 이유로 신용을 초기화하지 않는다.

회전 구간을 endpoint 보간만으로 채우지 않는다. 두 샘플 사이 실제 운동을 보증할 속도/각속도/시간 상한이 없으면 swept test는 UNKNOWN이다. 검증된 각변위 상한이 있으면 회전 반경에 따른 이동 상한으로 AABB를 팽창해 broad phase만 수행하고, 승인은 실제 면 증거로 한다. Native 내부 CCD 시점을 모르면 그 한계를 유지한다.

### 4.4 실제 국소 gap 증명

목표는 “예전에 맞닿은 두 개의 대표 블록이 떨어졌다”가 아니라 **그 지역이 상대의 다른 블록으로 미끄러져 계속 접촉하지 않음**을 증명하는 것이다.

1. 이전 face-pair contact-domain을 현재 상대 자세로 운반한다.
2. 운반된 영역과 분리 임계 0.25를 포함한 guard volume을 반대 owner-local 좌표로 변환한다.
3. 그 경계 안의 loaded collision shapes만 기존 감사 예산으로 읽는다. 필요 경계/인접 후보가 미로드·미검증·상한 초과면 UNKNOWN이다. 전역 World/Plot 체적 탐색을 하지 않는다.
4. broad phase로 후보를 줄이고, 각 box/convex face의 실제 변환된 형상 사이 분리 하한을 SAT의 separating projection 또는 검증된 convex distance로 계산한다. SAT에서 검증된 축의 양의 projection gap은 거리 하한으로 쓸 수 있다. AABB 겹침은 접촉 판정이 아니다.
5. 영역 내부 모든 잠재 접촉 후보와 열린 경계가 처리됐고 각 분리 하한이 기존 임계 이상일 때만 지역 gap=true. 빈 후보 목록은 탐색 범위의 완전성이 입증된 때만 의미가 있다.
6. 동일 region/cause, 동일 owner 세대, 연속된 독립 관측 2회에 대해 gap=true이면 ARMED. substep 2개를 서버 tick 2회로 중복 계산하지 않는다. 중간 unknown이면 연속 샘플 계수는 끊는다.

A/B를 바꿔도 같은 결론이어야 한다. 공통 외부 World 지지는 이 Pair의 국소 gap 증명을 막지 않는다. 반대로 floor에서 옆 셀로 이동한 것만으로 rearm하면 안 된다. 이전 블록뿐 아니라 guard 안의 대체 접촉 상대를 모두 검사하기 때문이다.

기존 128 footprint/16 track/32,768 측별 cell 감사 등 상한은 유지한다. 열린 대형 성분 전체를 상한 내 증명하지 못하면 UNKNOWN이다. 더 큰 범위까지 무조건 처리하려면 증명 자료의 별도 압축 설계가 필요하며 이번 제안은 상한을 늘려 숨기지 않는다.

### 4.5 승인 증명: 단일 exactWitness 의존 줄이기

현 `preGapStatus`는 양측 각각 유일한 target일 때만 실제 box를 PRE pose에 투영한다. voxel seam의 정상 복수 후보도 AMBIGUOUS_TARGET이 될 수 있다.

대안은 후보 중 하나를 고르는 것이 아니라 **증명 가능한 후보 전체에 대한 보수적 하한**이다. 동일 capture에서 R2 후보 집합과 shape가 완전하면 모든 후보 조합의 PRE 분리 하한을 검사한다. 모든 가능한 조합이 같은 방향으로 분리됐고 접근이 확인되면 ‘이 영역의 접근’은 증명할 수 있다. 하나라도 접촉/역방향/미확정이면 승인하지 않는다. target별 실제 지급은 이후 R2/상대 재질 합의로 별도 판단한다. 후보 폭발은 기존 예산 내에서만 처리한다.

새 지역 첫 접근에는 기존 PRE gap `>1/32`와 closing `>=0.15`, R2, 유효 force가 필요하다. 이미 소비된 지역 재무장은 2회 gap 및 기존 quiet/cause 계약을 유지한다. 접근 증명 없이 단지 넓은 면이 겹친다고 승인하지 않는다.

`exactWitness`의 단순 null 반환도 구조화 결과로 바꾼다. 후보 복수, shape 없음, 미로드, cache 미감사, 예산 부족, epoch 오류를 구별해야 한다. 예산 부족을 AMBIGUOUS_TARGET으로 오인해 불필요한 모델 fitting을 반복하지 않는다. 어느 경우에도 첫 후보 선택으로 성공시키지 않는다.

## 5. 관측 상태와 승인 상태를 분리하는 transaction

duoMoreFix의 region `reserve/finish`와 direct/patch seed 정규화는 유지한다. 다시 처음부터 만들 대상이 아니다. 남은 문제는 지역 선택 이전/이후 Pair FSM의 관측 혼용이다.

브리지에 하나의 `ObservationQuality` 판정을 둔다. 현재 `sourceComplete`, `saturatedPoll`, mass masking, capture mismatch, queue loss가 서로 다른 조건으로 사용되는 것을 통일한다. 결과는 COMPLETE, INCOMPLETE, INVALID와 구체 사유다.

권장 호출 순서:

1. Native batch/owner/epoch 검증 및 Pair completeness 판정.
2. 불완전하면 `observeUnknown`: lastSeen과 진단만 갱신, 신규 episode/authorization 생성 금지, consumed latch 보존. 기존 gap 증거는 기록으로 남기되 즉시 사용 가능한 ARMED 권한으로 간주하지 않는다.
3. 완전하면 region routing → 접근/분리 proof → 승인 후보 생성. 이 단계까지 Q/consumed를 변경하지 않는다.
4. 승인 후보의 별도 coverage 증거 감사 → seed/재질/방향/원장 검증.
5. Pair/tick 공유 Credit 예약 → ledger seal/issue → 성공 시 region 및 Pair 소비 확정.
6. 명확한 미발행 실패는 unspent로 복귀하지만 재시도에는 최신 독립 증거가 필요하다. 결과가 불확정하거나 durable 기록이 있으면 기존 Credit/ApplyId 조회로 복구하고 새 신용을 만들지 않는다.

포화 기간 뒤 완전한 resting record만 들어오면 신규 Q=0이다. 과거 ARMED를 보존했다는 이유로 지연 지급하지 않는다. 다음 완전한 입력에 새 독립 접근/분리 증거가 있을 때만 판정한다. 이미 봉인된 F를 보충하려고 누락 seed에 나중에 F를 더 지급하지 않는다.

현재 로그의 Pair `ACTIVE`는 곧 `ACTIVE_SPENT`를 뜻하지 않는다. 진단에도 observationPhase와 creditState를 별도로 표시해야 한다.

## 6. PRE snapshot·각속도·법선

실제 Sable 순서는 mass 갱신 → prePhysicsTick/event → PDD PRE capture → applyQueuedForces → physicsTick → pose 갱신 → post event다. 현재 PRE는 solver 전이지만 queued force 적용 이전이다. earliest PRE 선형속도만 쓰면 그 구간에서 바뀐 운동을 놓칠 수 있다. 이후 rebound를 최초 접근과 평균하지 않는 현 원칙은 옳다.

개선은 기존 PRE를 없애는 것이 아니라 용도를 명시한 읽기 전용 snapshot 추가다.

- `PRE_INPUT`: 기존 pre event 이후, 최초 독립 접근의 기준.
- `PRE_STEP`: 모든 applyQueuedForces 이후, 원래 physicsTick 호출 직전. 해당 step 입력의 실제 속도/자세 검증.
- `POST_STEP`: 같은 step의 결과와 자세 검증. 원래 원인 승인용 최초 속도를 덮어쓰지 않는다.

현재 Java substep index/순서를 읽어 snapshot에 넣을 수 있으나 legacy native 레코드를 특정 substep에 임의 배정해서는 안 된다. 원시점은 최종 effect pose와 함께 보고되며 생성 substep이 없다. 기존 all-substep pose agreement 0.995를 삭제하면 회전 오류를 숨기게 된다. 정확한 생성시점 provenance가 추가된 경로에서만 해당 frame과 직접 비교하는 더 강한 증명으로 대체한다.

회전 속도는 `v_point = v_linear + omega × (p_world − COM_world)`, `closing = −(v_pointA−v_pointB)·n_A_world`로 계산한다. A/B normal 반대성 및 canonical owner swap을 함께 검증한다. 방향을 격자 축으로 반올림하지 않는다.

JAR의 velocity API와 pinned Rust의 `rb.linvel()/angvel()`, Java dt=0.05/substeps 경로는 확인했다. 그러나 이것만으로 모든 런타임·optimizer·mass epoch·CCD contact 시점이 검증된 것은 아니다. 각속도를 무조건 활성화하지 않는다. 먼저 `omega=0`이 현 선형 결과와 일치하고, 회전-only 접근/이탈의 부호와 실제 native step의 시간 단위가 일치함을 로그로 검증한다. point/COM/frame이 미확정이면 회전 항은 승인 증거로 쓰지 않는다. 별도로 검증된 국소 gap 감소 증거가 있으면 그 계약으로 판정한다.

## 7. Episode 77: 50→8→1 추적

첫 로그 `17:34:26`, nativeTick=12162, serverTick=11420, runtimePair=0/10, episode=77.

| 단계 | 실제 관측 |
|---|---|
| Native | rawRecords=50, sourceCapSaturated=false, peak=179087.625 |
| DCRT | observedRecords=50, eligibleRecords=8, excludedRecords=42, fullPairArmed=true |
| R2 | inspectedRecords=8, verifiedA=1, verifiedB=1, regions=2 |
| 정확 복원 | bilateralPairs=0, baseRegions=2 → finalRegions=2 |
| 근사 복원 | modelPairs=0, patchSeeds=0, SCALE_SHEAR 2건, INCONSISTENT_CORRESPONDENCE 2건 |
| 원장 입력 | regions=2, patchSeeds=0 |
| 초기 F | A/B seedCount=1, effectiveCount=1. A reservedUnknown=1, B=0 |
| 후속 F 전파/계획 | DCRT_CREDIT_SEAL의 seedsA=43, seedsB=1. 이는 초기 접촉 Seed 개수와 다른 단계다. |

측별 F=89543.8125. A는 초기 지급 1개와 미확정 몫 1개로 나누어 preContactSeedF=44771.90625, 미확정 F=44771.90625가 남는다. 접촉 감쇠 후 초기 F는 A 40035.8578129263, B 80071.7156258526이다. 원장이 여러 초기 seed를 1개로 줄인 흔적은 이 사례에 없다. 원장에 들어오기 전에 이미 1개다.

fullPairArmed이므로 이 사건의 50→8은 `provedRecords`의 exactWitness gap 필터가 아니라 그 앞의 `eligibleApproach` 필터에서 발생한다. `DCRT_EXCLUDED_SUPPORT`라는 이름은 제외된 모든 42개가 지지 접촉이라고 입증했다는 뜻이 아니다. 각 normal별 closing 수치를 남겨야 한다.

patchOutcomes는 실패한 모델 그룹 수이고 개별 Anchor의 왜곡량/분할 사유는 아니다. 실제 면이 기울어져 현 근사 모델에 맞지 않았을 수도 있고, 서로 다른 시점의 대응점이 섞였을 수도 있다. 1/32 오차나 scale/shear 제한을 늘리는 근거로 삼을 수 없다.

## 8. 초기 F 면 복원 알고리즘

### 8.1 Authorization과 Coverage를 별도 증거로 유지

`DcrtContactBatch.Part/Candidate`에 세 집합을 구분한다.

- authorizationWitnesses: 신규 충격·peak F를 승인할 원본 증거.
- coverageWitnesses: 이미 승인된 동일 region/cause의 실제 면을 복원할 원본 증거.
- support/unknown: 지지 또는 귀속 미확정 증거. 직접 seed/peak에 포함하지 않는다.

coverage가 넓어져도 F_event는 authorizationWitnesses의 최대값 그대로다. 제외된 42개를 통째로 복원 집합에 되돌려 넣지 않는다.

coverage 편입 조건: 동일 Pair/generation/capture, 양측 source-valid local shape, 승인된 face-pair contact-domain과 실제 연속성, 호환 법선/대응 모델, 지속 지지 consumed 영역과 구별 가능. 다른 법선·분리 성분·미확정 시점의 기록은 제외한다. 같은 틱·같은 scalar만으로 귀속을 인정하지 않는다. 정확 시간 자료가 없으면 기존 bounded local patch 모델의 증거 수준 안에서만 복원한다.

한 점의 승인만으로 구조물 전체 평면을 채우지 않는다. Native 전체 관측이 불완전한 상태에서 coverage를 넓혀 승인 부족을 메우지도 않는다.

### 8.2 ContactFacePatch 그룹 분할

현 Group은 `pollId + runtimeStamp + rawImpactScalar + A/B pose + 양측 axis/sign/plane`다. scalar가 조금 다르면 같은 실제 면도 분리돼 Anchor 부족이 생길 수 있다. 반대로 같은 scalar는 같은 substep을 보증하지 않는다.

수정할 기준:

1. poll/capture/owner/mass epoch는 유지한다. 서로 다른 poll을 합치지 않는다.
2. 승인 region의 양측 actual face component와 검증된 좌표 대응을 주 기준으로 사용한다.
3. scalar는 geometry identity에서 빼되 원래 F provenance는 별도 보존한다. **이 변경은 검증된 같은 contact-domain/시간 호환성 증명이 있을 때만** 적용한다. legacy feed에서 그 증명이 없으면 기존 그룹을 유지한다.
4. pose/plane의 exact equality를 임의 epsilon 병합으로 바꾸지 않는다. 동일 실제 face ID/revision을 재사용해 숫자 표현 차이를 없애거나, 기존 허용오차 이내임을 별도 검증한다.
5. group split마다 `SOURCE_PHASE`, `OWNER_EPOCH`, `FACE_COMPONENT`, `PLANE`, `SCALAR_ONLY`, `MODEL_CONFLICT`를 집계해 과도한 분할을 실측한다.

### 8.3 정확 복원 → 근사 복원 → 보류

정확 복원은 원본 source에 연결된 실제 양측 외부 면을 같은 입증된 pose로 변환하고 polygon clipping으로 공통 영역을 구한다. Native 내부 시점이 불명확한 경우 최종 pose에 맞추어 witness를 강제로 평행 이동하지 않는다. 기존 tangent-invariant sweep의 증명이 가능한 경로는 그대로 활용한다.

현 approximate affine chart는 near-parallel 면 전용이다. 실제로 기울어진 면이 scale/shear 검사에 실패하면 그 거절은 정상일 수 있다. 정확 pose/평면 관계가 확보된 경우에는 그 변환에서 유도한 face projection을 적용할 수 있다. 이 경우 근사 fit 제약을 낮춘 것이 아니라 더 강한 기하 증명을 사용하는 별도 경로다.

복수 outlier를 처리할 때는 기존 예산 내 결정론적 모델 후보를 만든다. 충분히 떨어진 비공선 3개로 모델 생성, 승인에는 양측 각 4개 이상 distinct inlier·strict majority·forward/inverse residual≤1/32·기존 orientation/scale/shear 검사 유지. 동률/상충 모델은 보류한다. 예산을 다 쓰면 성공한 척하지 않는다. 선택된 inlier hull만 다시 만들고 양측 실제 면으로 잘라 연결 성분을 검사한다.

구체적으로 양측 대응점 좌표를 정렬·중복 제거하고, farthest-point 순서로 spatially spread anchor 순열을 만든다. 그 순열의 비공선 triple을 결정론적으로 열거하되 기존 최대 64개 모델과 공통 work budget에서 중단한다. 각 모델을 전체 후보에 대조해 inlier 집합을 얻고 동등 chart를 중복 제거한다. 지지도가 가장 큰 모델도 경쟁 모델과의 모호성·성분별 실제 면 검사를 통과해야 한다. 확실한 모델을 예산 안에 찾지 못하면 미복원이지 전체 실패를 숨기는 임의 모델 선택이 아니다.

기존 단일 정상 모델의 3점 복원 경로는 보존한다. 부분 합의의 4점 요구와 혼동해 모든 기존 경로를 일괄 강화하지 않는다. 단일 점/일직선 Anchor만으로 면적을 만드는 fallback은 추가하지 않는다.

### 8.4 진짜 꼭짓점 충돌과 오류 구별

판정은 세 종류다.

- 실제 면적이 입증됨: 양측 형상 overlap/contact-domain에 양의 면적이 있고 복수 셀을 덮으며, 각 연결 성분이 독립적인 2D 증거를 갖는다. 해당 셀을 복원한다.
- 실제 점/선 접촉이 입증됨: 같은 시점 실제 형상의 접촉이 점/선으로 퇴화하고 주변 양의 면적이 없다. 기존 직접 R2 대상만 유지한다.
- 판정 불가: Anchor 부족/pose 불명/상한/부분 관측. 이를 진짜 꼭짓점 접촉으로도, 넓은 면으로도 단정하지 않는다.

면적은 지급 대상 검증에만 사용한다. IDS의 seed별 균등 F를 면적 비례 가중치로 바꾸지 않는다. unique owner+generation+cell+incarnation으로 중복 제거하고 direct/exact/patch provenance를 병합한다. 상대 E가 혼합/불명인 몫은 그대로 보류한다. 방향별 F 전파의 70:30, G(F), 접촉 탄성 및 DamageModel은 유지한다.

## 9. Stress: 실제 로그와 수정 경계

둘째 로그에서 job별 마지막 `STRESS_JOB_SUMMARY` 164개를 취하면 예약 Q 합 33650.2338446, STALE_NODE 7094.4142895, LOOP_OR_LATE_UNUSED 20171.9077665다. 복구 작업을 포함한 관측 집계이며 신규 충돌만의 효율 지표가 아니다.

STALE_NODE의 약 99.943%는 두 작업에 집중된다. 각각 changedCells=46/39, STALE Q=394.7526475/6695.624463, reservedQ=426.5978091/6794.9760635이다. 두 작업 모두 같은 Plot 소유자에서 변경 셀을 모아 한 번 replay했다. 무엇이 각 블록을 바꿨는지까지 현재 요약은 보여주지 않는다.

summary와 세부 breakdown이 모두 있는 163개 job에서 ROOT_REENTRY=18715.8492723, 대응 LOOP 합=18752.9394723으로 약 99.802%다. 세부 기록이 없는 job까지 이 비율을 확장하면 안 된다. 이는 기존 직접 F 계획 전체를 root로 등록하고 재진입을 막는 구조와 일치한다.

TTL 7건은 모두 만료 전에 계획을 생성했다. 최종 planCount는 86,9,8,16,8,6,10이다. 그중 하나는 복구 작업이다. 만료 자체를 무진행 루프라고 볼 근거는 없다. 실제 적용 여부는 별도 ApplyId/Receipt와 대조해야 한다.

### 9.1 보존할 정산

- ROOT_REENTRY: 같은 Credit에서 이미 직접 피해 origin인 노드로의 재진입을 막는다. visited 제거나 root를 최초 접촉점만으로 줄이는 수정은 금지한다.
- 영구 STALE: 교체/파괴/incarnation·owner/material 불일치면 새 블록에 과거 Q 지급 금지. 실제 파괴가 원인이면 높은 stale 비율도 정상일 수 있다.
- TTL: depth/node cap residual 또는 미로드 대기는 원래 생성 시점+1200tick에 정산한다. 재계산으로 연장하지 않는다.

### 9.2 세분화와 재시도

`STALE_NODE`를 진단에서 ROOT_REMOVED, TARGET_REPLACED, OWNER_CHANGED, MATERIAL_CHANGED, FROZEN_RETIRED, TEMPORARY_UNAVAILABLE로 구분하고 원래·실제 incarnation, 변경 원인 ApplyId/외부 변경, 영향 Q를 연결한다. 기존 영속 enum ordinal은 바꾸지 않는다.

`live()`가 unsafePhysicsPhase 같은 일시적 사유를 DENIED로 만드는 경로는 검토 대상이다. 해당 값이 영구 차단이 아니라 실제 일시 대기임을 adapter에서 증명한 경우만 UNAVAILABLE로 표현해 원래 TTL 내 재시도한다. 미로드/이동 fence는 이미 null→UNAVAILABLE인 경로가 있으므로 중복 구현하지 않는다. 영구 claims/BE/owner 차단을 재시도로 바꾸지 않는다.

동일 충돌의 직접 파괴 때문에 root가 사라졌다는 이유로 원래 node를 가짜로 살려 Stress를 발행하지 않는다. ‘파괴되기 전 root가 응력을 먼저 방출’하는 모델은 별도 시간/예약 계약 변경이며 이번 수치·안전 보존 작업에 몰래 포함할 수 없다.

### 9.3 CPU·메모리 최적화

1. 기존 dirty set과 validation cursor 유지. 이번 replay 4건은 각 1회로 합계 changedCells=88이다. 이미 개선된 배치 처리를 다시 만들지 않는다.
2. 동일 검증 pass 동안 변경 revision을 저장하고 완료 직전 확인한다. pass 중 뒤늦은 변경이 있으면 영향 셀부터 다시 검증하고, 검증 완료 전 seal하지 않는다.
3. 형상 캐시는 같은 capture/owner generation/shape revision에서만 공유한다. point membership 결과는 점별로 검사한다. raw 좌표가 같아도 owner가 다르면 분리한다. pose만 바뀐 경우 local shape는 유효할 수 있지만 world projection/normal/gap cache는 폐기한다.
4. 재질 변경은 Q/상대 E 증거를 무효화한다. 형상이 그대로인지 독립 revision으로 확인되지 않으면 shape도 재검증한다. BE/Copycat 형상은 필요한 의존성이 증명된 범위에서만 캐시한다. 임의 모든 모드에 ‘변경 블록+6이웃이면 충분’이라고 가정하지 않는다.
5. 각 job의 불변 root 목록, cell key, adjacency/weight를 재사용하고 임시 TreeMap/Target 문자열 복제를 줄인다. 다른 job의 ledger나 visited를 공유하지 않는다.
6. bounded partial replay는 각 노드 최소 depth, 같은 깊이 parent 유입 Q, 원래 outgoing weight, plan/published 상태를 기록했을 때만 한다. 변경 영향의 합류 의존성까지 closure를 추적한다. depth/node cap의 전역 순서 결과가 바뀔 수 있으면 해당 cutoff 이후까지 재계산 범위를 넓힌다. prefix/partition 검증 불가 시 기존 bounded replay/보류로 내려간다.
7. root/derived/형상 각각 상한 유지. 처리 종료 후 session/snapshot 해제와 residual parking은 기존 구현 재사용. Receipt/closed archive의 중복 방지 기록을 TTL로 삭제하지 않는다.

부동소수점 합산 순서 변경으로 계획이 달라질 수 있으므로 최적화 후에도 canonical 순서와 partition 비교를 유지한다. ‘가중치 분모에서 차단 노드 제거’는 성능 최적화가 아니라 피해 분배 변경이므로 금지한다.

## 10. 최소 비용 진단

기본 OFF, `pdd.logs` 채널 선택 우선, legacy flag 호환을 유지한다. `DEBUG`는 선택한 채널의 핵심 요약을 허용하고, 노드별 원시 기록만 TRACE/선택 episode·job으로 제한한다. 기존 `DCRT_WITNESS_PROOF`를 `sample`에서 집계용 evidence/event slot으로 옮긴다. 출력 예산 초과 시 이유별 건수와 최초 실패를 요약 예약 슬롯에 남긴다.

새 로그명은 설계 제안이다.

| 로그/단계 | 필수 필드 |
|---|---|
| NATIVE_BATCH_SUMMARY | scene/tick/poll, returned, capSaturated, queueLost, perPairCompleteness, source capability |
| DCRT_REGION_SUMMARY | candidate/approachEligible/coverageEligible 수, support/unknown 구분, closing min/max, preEpoch, gap 사유, 이전/이후 상태, consumed |
| DCRT_WITNESS_PROOF | PROVED/AMBIGUOUS_TARGET/NO_GAP/INVALID_FRAME/BUDGET별 개수, 최초 사례 1개 |
| PATCH_GROUP_SUMMARY | 입력 Anchor, unique A/B, poll/phase/scalar 분할 수, 모델/inlier/outlier, residual 최대, scale/shear 실패, 실제 component 면적 |
| CONTACT_PIPELINE_SUMMARY | raw→sourceValid→auth→coverage→R2 A/B→exactAdded→patchAdded→canonical A/B→effective A/B, reserved 수/F |
| F_PLAN_SUMMARY | 초기 F seed 수와 후속 전파 node 수를 별도 표시, 방향 거절·상대 E 보류·F/Q 보존 |
| STRESS_VALIDATION_SUMMARY | job, stale 사유별 Q, mutation origin, revision 전후, 재사용/재검증/replay 셀, deadline |

공통 join key는 run/dimension/capture/poll/canonical Pair/region/episode/CreditId다. region 생성 전 실패도 추적되게 batch-local diagnostic ID를 둔다. 이는 권한 ID가 아니다. 핫패스에서는 enum별 primitive counter만 증가시키고 문자열·Map 직렬화는 실제 출력 slot 승인 후 한다. DEBUG에서 전체 점 배열을 찍지 않는다. OFF/ON의 신용·seed·F/Q·계획·Receipt는 동일해야 한다.

## 11. 구현 순서와 수정 대상

| 순서 | 대상 | 변경 내용 |
|---|---|---|
| 1 | NativeCollisionTelemetry, NativeEffectGroups, ContactBatchStamp, RealFixRuntimeBridge | 관측 품질 한 경로로 통합. 포화/epoch/drop을 일반 승인 FSM으로 넘기지 않음 |
| 2 | GameImpactCredit, DirectionalContactRegions, DcrtContactBatch | 관측·unspent·reservation·issued 분리. 최근 독립 증명 없는 retry 금지 |
| 3 | DcrtSpatialFootprint, DcrtContactBatch, RealFixRuntimeBridge.localRegionGap | 양측 face-pair footprint 및 bounded 국소 gap, 회전/연속성 증명 |
| 4 | SableFrameCapture, SableStepSnapshotMixin, NativeApproachEvidence, NativeEffectDirection | PRE 단계 명시·substep provenance·선형/회전 증거 구분. 기존 hook 순서 보존 |
| 5 | DcrtContactBatch.Part, SableContactRegions.Prepared | authorization/coverage 집합 분리, 동일 감사 cache·예산 공유 |
| 6 | BilateralContactSurface, ContactFacePatch | 실제 face-pair 기준 그룹, 검증된 projection, bounded 복수 outlier 합의 |
| 7 | ContactCreditLedger, ForcePropagation | 수식 변경 없이 단계별 counts/provenance 검증. 기존 정규화·70:30 보존 |
| 8 | StressRuntime, StressPropagation, StressSnapshotRepair, OwnerResolver | stale 원인·일시대기 분리, revision/dirty 의존성, 안전한 캐시 재사용 |
| 9 | RogTrace, LogSelection 및 관련 테스트 | DEBUG 핵심 증거 보장, 채널/OFF 회귀 |
| 별도 | Sable Native reporting/clearCollisions + versioned observer adapter | 원래 물리·콜백·100개 반환을 보존하는 절단 전 별도 관측. 새 ABI/플랫폼 검증 필요 |

원래 callback signature/반환·예외·횟수, DamageModel, F/Q 상한/배분, 기존 월드 저장/Apply 보호 계약은 수정하지 않는다. native adapter가 별도 빌드·배포되어야 한다면 이를 PDD의 일반 Java 수정과 구별해 인계한다.

## 12. JUnit 회귀 설계 — 입력과 기대값

아래는 작성할 테스트 계약이며 실행 결과가 아니다. 기존 테스트를 삭제하거나 새 구현에 맞추려고 실패 기대값을 임의 완화하지 않는다. legacy 순수 함수 fixture와 실제 bridge selection→issue 통합 fixture를 모두 둔다.

| ID | 입력 | 기대값 |
|---|---|---|
| N01 | legacy poll 99개, 모든 transport/owner 검증 성공 | 상한 때문에 거절하지 않음. 승인 자체는 다른 증거로 별도 판정 |
| N02 | legacy poll 정확히 100개, floor99+wall1 | wall 레코드 존재와 무관하게 완전성 UNKNOWN, 신규 Q=0. 누락 개수는 UNKNOWN |
| N03 | 단위 군집 fixture에 명시적으로 complete인 floor99, wall1; floor closing0, wall10 | floor peak/seed 제외, wall 독립 승인 1회. N02와 다른 source-quality fixture임을 명시 |
| N04 | 확장 생산 floor150/wall4, wall retained4/dropped0, floor overflow | wall complete 가능, floor UNKNOWN. 기존 legacy 배열 첫100 byte-equivalent |
| N05 | Pair produced5/retained4, directory overflow, batch sequence gap 각각 | 해당 완전성 거절. 누락된 Pair를 COMPLETE로 만들지 않음 |
| N06 | 동일 확장 batch 재전달, body ID 재사용 | 동일 sequence 재소비0; incarnation 불일치 거절 |
| N07 | observer disabled/버퍼 full/오류 | 원래 callback 호출 횟수·순서·return/exception 및 legacy 반환 불변. 물리 동등성은 Native 통합 검증도 필요 |
| D01 | 양 Plot이 World에 지지, Plot–Plot gap0.30 두 tick 후 closing1 | 해당 Pair 신규1회, 양 World support 신규0 |
| D02 | gap0.2499, 0.25 경계와 epsilon 보수 하한 | 하한 미달 거절. 기존 >=0.25 계약을 epsilon 포함해 동일하게 판정 |
| D03 | gap true→unknown→true | 연속2회 아님, ARMED 금지 |
| D04 | 평면 위 옆 셀로 미끄러짐, 이전 상대 block만 사라지고 옆 block 접촉 유지 | guard 후보 발견, 분리/rearm0 |
| D05 | 같은 normal의 두 실제 분리된 contact-domain, 한 owner 고체 표면은 연결 | 양측 대응 영역이 독립임을 증명할 때만 별도 후보. 일방 연결만으로 강제 병합/분리 금지 |
| D06 | 90° 공통 강체 회전과 owner 순서 swap | 같은 상대 형상/접근 결과. inward 부호 일치 |
| D07 | 상대 회전, 중간 운동 bound 없음/shape 미로드/열린 경계/128초과 | UNKNOWN, 새 ID로 consumed 초기화 금지 |
| D08 | seam 후보2×2, PRE 모든 조합 gap>1/32 | region 접근 증명 가능. 한 조합 접촉/unknown이면 거절; 지급 대상은 별도 원장 감사 |
| S01 | ARMED에서 saturated contact, 이후 resting complete | Q=0 유지, 포화로 issued/consumed 전환 없음, 과거 권한 지연 지급0 |
| S02 | reserve 후 명확한 미발행 실패→최신 독립 접근 | 같은 미발행 원인으로 최대1회. 이미 sealed/불확정이면 신규 발행0 |
| S03 | region merge/split·cache eviction·generation 변경 | 기존 consumed 증거로 중복0, 새 세대에 old authorization 승계0 |
| V01 | closing0.149999/0.15, tangent0, separating−1 | 기존 경계대로 거절/통과/거절/거절. 다른 승인 조건도 충족한 fixture |
| V02 | earliest PRE closing1, 이후 rebound−1 | 최초 독립 접근을 평균으로 취소하지 않음; source temporal compatibility는 별도 유지 |
| V03 | omega0 | point-speed 결과가 기존 linear 결과와 일치 |
| V04 | A omega=(0,0,1), r=(1,0,0), linear0, B정지, nA=(0,−1,0) | 검증된 동일 시점 fixture closing1. r 반대면−1. frame/unit 미검증이면 승인0 |
| V05 | PRE_INPUT정지, PRE_STEP 접근; 신규 외력 원인 미확정 또는 이전 solver 반응 | PRE_STEP 속도만으로 재충격 발행0; gap/원인 독립 증명 있는 경우만 허용 |
| V06 | mass epoch 변화, native substep 미상, optimizer pose stale | 시간·COM 증명 거절. 최신 pose로 임의 보정0 |
| F01 | 합성 5×5 full-cube 맞대면, 네 모서리 비공선 대응·완전성/접근 증명 | 정확/근사 해당 경로에서 측별25 unique seeds. E0이면 측별F/25; 총F 증가0 |
| F02 | 실제 단일 꼭짓점 접촉, 1개 직접 유효 target/side | 임의 면 확장0. 기존 직접 seed만 |
| F03 | 50records/8auth fixture, 나머지42 중 동일 contact-domain 증명 subset만 제공 | 증명 subset만 coverage 편입. auth peak 불변. 실제 Ep77의 전체 원시자료 없이는 기대25 등 임의 지정 금지 |
| F04 | 같은 실제 면 scalar100/101 두 그룹, 동일 phase/대응 증명 있음/없음 | 증명 시 geometry 묶음 가능, peak=max eligible; 증명 없으면 합치지 않음 |
| F05 | 8anchor 중6 일치2outlier, 모델 후보가 기존 work budget 안에 있음 | >=4 distinct/strict majority/residual·shape 충족 모델만 복원. 4:4 경쟁이면 보류 |
| F06 | 링 구멍, 떨어진 섬, 공선점, scale/shear 초과 | 구멍/섬 간 빈공간 채움0; 퇴화/불허 모델 확장0 |
| F07 | direct와patch 동일 target, 서로 다른 incarnation/상충 모델 | 정상 overlap은1seed, 충돌은 영향 몫 보류. 중복 피해0 |
| F08 | sideF100, known seed1+reserved1, E0 | known50, unresolved50. 보류 몫을 known에100으로 증액하지 않음 |
| F09 | 복원25seed 이후 방향 전파 | 초기25 유지 여부와 후속 node 수 별도 검증, 기존70:30/역방향 거절/G(F) 회계 동일 |
| Q01 | root Q100, 동일가중치 이웃5 중4가 기존 root | 신규 이웃20, ROOT_REENTRY80. 신규에100 재분배 금지 |
| Q02 | diamond 동일 깊이 target에 Q10+20, E0 | 합류Q30에서 계획1회·E1회; direct18/plastic4.5/stress7.5. 다른 cap/threshold 영향 없는 fixture |
| Q03 | 동일 BlockState 재설치로 incarnation 변경, stale root Q100 | 새 블록 피해0, 원래 Q를 stale 정산. ordinary damage 증가만으로 incarnation이 바뀌지 않는 경로도 확인 |
| Q04 | 일시 unavailable→동일 node 복구 / 영구 owner 변경 | 전자는 원래 deadline 내 재검증, 후자는 과거 Q 신규 owner 지급0 |
| Q05 | 한 pass 중46셀 변경, 뒤늦은 추가 mutation | dirty 중복 제거·완료 전 revision 검증, 불완전 seal0, 기존 prefix/partition 보존 |
| Q06 | depth4/5,node128/129,minQ 1/256 전후, root65536/65537 | 각 기존 한도별 accepted/deferred/rejected, root cap과 derived cap 혼동0 |
| Q07 | created100, TTL1200, tick1299/1300; replay/restart | 원래 deadline1300 유지, TTL 정산1회, 기존 ApplyId 재지급0 |
| C01 | local shape 동일+pose변경 / block·BE·material revision변경 | 전자는 local cache만 재사용 가능, projection/gap 재계산. 후자는 영향 증거 무효화 |
| C02 | 동일 좌표 다른 owner, 동시 여러 job | shape identity/visited/ledger 교차 오염0 |
| L01 | 기본OFF, pdd.logs=off+legacy=true, contact+DEBUG | 앞2개 상세0, 마지막 핵심 witness 요약 출력, TRACE 미요구 |
| L02 | stress만/copycat만/TRACE 특정episode, 로그 cap 초과 | 채널 독립, 핵심 실패 계수 유지, 기록 예외가 물리 결과 변경0 |
| L03 | 동일 fixture 로그OFF/DEBUG/TRACE | CreditId/seed/F/Q/plan/Receipt 완전 동일 |

N04~N07은 JUnit adapter fixture만으로 Native 동등성이 증명되지 않는다. 원본/확장 Sable의 동일 입력 callback trace·배열·body pose/velocity 비교 및 Linux/Windows/Android 대상 ABI 검증이 추가 필요하다. 실제 JUnit 개수·성공 여부는 사용자 실행 결과로만 확정한다.

## 13. 최대 두 번 인게임 검증

세션 A: `-Dpdd.logs=native,contact,force,perf -Dpdd.diagnostics.mode=DEBUG`. 기존 로그 상한 유지. 동일 재료·크기의 평면/꼭짓점 구조를 사용해 World–Plot, 양 Plot 공중, 한쪽 World 지지, 양쪽 World 지지, floor 지속 중 신규 벽, 접촉 유지, 분리2회 후 재충돌, 회전-only, 대형면 포화까지 같은 순서로 시험한다. 실패 사건만 TRACE episode를 선택한다. legacy 포화 fixture와 확장 complete fixture를 구별한다.

성공 기준: support/slide 신규Q0, 독립 타격 최대1 Credit/Pair/tick, 실제 입증된 넓은 면의 seed 복원, unknown 지급0, 재충돌1회, F/Q 보존, 원래 Sable 반응 동일. 비교할 때 승인 여부·초기seed·후속전파·실제파괴를 혼동하지 않는다.

세션 B: `-Dpdd.logs=stress,commit,damage,deform,copycat,lineage,storage,perf -Dpdd.diagnostics.mode=DEBUG`. 동일깊이 합류/순환/다중root, root 직접 파괴, 동일 state 재설치, Copycat 재질변경, Plot split, 저장/재시작, TTL을 묶는다. stale 원인의 실제 변경 증거, 원래 ApplyId/receipt, deadline, residual 정산을 대조한다. 기기 성능에 따른 TPS 저하는 기능 결함과 구분한다.

제출 자료는 두 세션 전체 로그와 테스트 구조/접촉 방향·기대면적이다. 실제 동일 장면 좌표나 구조 저장본 없이 Episode77을 ‘원래25면인데1개’처럼 사후 확정하지 않는다.

## 14. 근거 링크 및 상태

- [분석 main 커밋](https://github.com/kkddee0607/Create-Aeronautics-Pysical-Destructive-and-Deforming/tree/666171bf80e5072c9d9fe987a7298da3456c673f)
- [DcrtContactBatch.java](https://github.com/kkddee0607/Create-Aeronautics-Pysical-Destructive-and-Deforming/blob/666171bf80e5072c9d9fe987a7298da3456c673f/src/main/java/com/physicaldestroydeform/collision/DcrtContactBatch.java): select/restrict, provedRecords, footprint, combine.
- [RealFixRuntimeBridge.java](https://github.com/kkddee0607/Create-Aeronautics-Pysical-Destructive-and-Deforming/blob/666171bf80e5072c9d9fe987a7298da3456c673f/src/main/java/com/physicaldestroydeform/collision/RealFixRuntimeBridge.java): sourceComplete와 별도 incomplete, stepRegional/step, localRegionGap.
- [DcrtSpatialFootprint.java](https://github.com/kkddee0607/Create-Aeronautics-Pysical-Destructive-and-Deforming/blob/666171bf80e5072c9d9fe987a7298da3456c673f/src/main/java/com/physicaldestroydeform/collision/DcrtSpatialFootprint.java): relative translation, connected/disconnected.
- [ContactFacePatch.java](https://github.com/kkddee0607/Create-Aeronautics-Pysical-Destructive-and-Deforming/blob/666171bf80e5072c9d9fe987a7298da3456c673f/src/main/java/com/physicaldestroydeform/collision/ContactFacePatch.java): Group, fit, partialFit, connected component.
- [NativeApproachEvidence.java](https://github.com/kkddee0607/Create-Aeronautics-Pysical-Destructive-and-Deforming/blob/666171bf80e5072c9d9fe987a7298da3456c673f/src/main/java/com/physicaldestroydeform/collision/NativeApproachEvidence.java): earliestClosing.
- [NativeEffectDirection.java](https://github.com/kkddee0607/Create-Aeronautics-Pysical-Destructive-and-Deforming/blob/666171bf80e5072c9d9fe987a7298da3456c673f/src/main/java/com/physicaldestroydeform/collision/NativeEffectDirection.java): opposing normals 및 all-substep pose gate.
- [GameImpactCredit.java](https://github.com/kkddee0607/Create-Aeronautics-Pysical-Destructive-and-Deforming/blob/666171bf80e5072c9d9fe987a7298da3456c673f/src/main/java/com/physicaldestroydeform/collision/GameImpactCredit.java): ARMED→ACTIVE, stepRegional.
- [StressRuntime.java](https://github.com/kkddee0607/Create-Aeronautics-Pysical-Destructive-and-Deforming/blob/666171bf80e5072c9d9fe987a7298da3456c673f/src/main/java/com/physicaldestroydeform/stress/StressRuntime.java): reserve/live/validation/replay/TTL.
- [StressPropagation.java](https://github.com/kkddee0607/Create-Aeronautics-Pysical-Destructive-and-Deforming/blob/666171bf80e5072c9d9fe987a7298da3456c673f/src/main/java/com/physicaldestroydeform/stress/StressPropagation.java): roots/STALE/distribute.
- [RogTrace.java](https://github.com/kkddee0607/Create-Aeronautics-Pysical-Destructive-and-Deforming/blob/666171bf80e5072c9d9fe987a7298da3456c673f/src/main/java/com/physicaldestroydeform/diagnostics/RogTrace.java): sample/periodic/eventSlot.
- [Sable pinned clearCollisions](https://github.com/ryanhcode/sable/blob/ad8b4d377741fbd923f4d863b2cf9e462daff9a6/sable_rapier/src/main/rust/rapier/src/lib.rs#L1250)
- [Sable pinned event_handler](https://github.com/ryanhcode/sable/blob/ad8b4d377741fbd923f4d863b2cf9e462daff9a6/sable_rapier/src/main/rust/rapier/src/event_handler.rs)
- [Sable pinned step lifecycle](https://github.com/ryanhcode/sable/blob/ad8b4d377741fbd923f4d863b2cf9e462daff9a6/common/src/main/java/dev/ryanhcode/sable/sublevel/system/SubLevelPhysicsSystem.java#L250)

IDS 근거: 첨부 1.0.10 §21.1~21.4, §22.2.1~22.2.6, §24.5~24.5.1, §30, G-REGION/G-F/G-STRESS 회귀 계약. 문서 SHA-256 `aa6d6fd42fd829b1dc5b9423c106364fba475b67be40a78e11cfb23fa99b0750`.

첫 로그 SHA-256 `2c20a271ac0366451cdd769d953bd4be6daeece314bc6db1f5321cb32a6243a2`. 둘째 로그 `acba6697f9df962ad3c155db055d510cb42d59fc9cc7ad1ebd49676495be361c`.

완료 상태: 소스 확보/해당 경로 정적 분석/해결 설계 작성 완료. 구현·새 ZIP·compileJava·compileTestJava·JUnit·build·새 Actions·인게임 회귀는 수행하지 않았다. 새로운 Native API가 이미 사용 가능한 것처럼 표시하지 않았으며, 전체 기능 해결 가능 범위와 upstream 확장이 필요한 한계를 구분했다.
