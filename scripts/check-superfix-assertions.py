#!/usr/bin/env python3
"""Read-only duoDCRTFix contact routing guard; not compilation or JUnit."""
from pathlib import Path
import re
root=Path(__file__).resolve().parents[1]
main=root/'src/main/java/com/physicaldestroydeform/collision'
java=list((root/'src/main/java').rglob('*.java'))+list((root/'src/test/java').rglob('*.java'))
removed=re.compile(r'\b(?:pendingPatchTargets|needsFallback|pairVerifiedSurfaces|uniformPatchAxis|patchFrames)\b')
errors=[f'{p.relative_to(root)}: obsolete unilateral path' for p in java if removed.search(p.read_text())]
bridge=(main/'RealFixRuntimeBridge.java').read_text()
for term in ('DcrtContactBatch.select(', 'credit.stepRegional(frame)', 'selection.forces()', 'selection.expand(pair)', 'selection.seedContacts()', 'regionLedger.issueContactSeeds(', 'damageRegions.reservedA()', 'damageRegions.reservedB()', 'OwnerResolver.matchesSnapshot('):
    if term not in bridge:errors.append(f'missing live direct-seed wiring: {term}')
if bridge.find('var damageRegions=')>bridge.find('regionLedger.issueContactSeeds('):errors.append('expansion must precede sealing')
dcrt=(main/'DcrtContactBatch.java').read_text()
for term in ('SableContactRegions.prepare(', 'selected.exact()', 'part.prepared.expand()', 'provedRecords(', 'preGap(', 'history.reserve(', 'pendingHistory.finish(', 'prepared.disconnected(', 'history.eligible(', 'mapToDouble(Contact::rawImpactScalar).max()'):
    if term not in dcrt:errors.append(f'missing DCRT authority or shared budget: {term}')
for term in ('probeReimpact', 'lastCreditedRegions'):
    if term in bridge:errors.append(f'retired pair-wide authorization: {term}')
force=(main/'ForcePropagation.java').read_text()
for term in ('regionalDirections', 'DCRT_CONFLICT', 'child.incoming+=part'):
    if term not in force:errors.append(f'missing shared regional F merge: {term}')
surface=(main/'BilateralContactSurface.java').read_text()
stress=(main.parent/'stress/StressRuntime.java').read_text()
for term in ('clipHalfPlane(', 'exteriorFaces(', 'Overlap.UNKNOWN'):
    if term not in surface:errors.append(f'missing bilateral geometry: {term}')
for term in ('wakeIndex.wake(', 'StressResidualWait.readyForResidualWait(', 'releasePlanning(job)', '"RESIDUAL"'):
    if term not in stress:errors.append(f'missing stress residual scheduling: {term}')
regions=(main/'SableContactRegions.java').read_text()
ledger=(main/'ContactCreditLedger.java').read_text()
for term in ('ContactFacePatch.reconstruct(', 'mergePatch(', 'refineGroups(', 'Result exact()'):
    if term not in regions:errors.append(f'missing integrated patch routing: {term}')
for term in ('ownerLocalPatch()', 'CONTACT_PATCH_CONSENSUS'):
    if term not in ledger:errors.append(f'missing distinct patch evidence: {term}')
for term in ('StressSnapshotRepair.retire(', 'StressSnapshotRepair.verifyPrefix('):
    if term not in stress:errors.append(f'missing bounded stress repair: {term}')
if 'BILATERAL_CLOSED_ONLY' in bridge or 'speculativeDamageSeeds=0' in bridge:errors.append('stale face policy')
patch=(main/'ContactFacePatch.java').read_text()
logs=(main.parent/'diagnostics/LogSelection.java').read_text()
for term in ('partialFit(', 'inliers.size()<4', 'patchReserve'):
    if term not in patch+regions:errors.append(f'missing bounded partial patch: {term}')
if 'job.validationIndex>=job.validation.size()' not in stress or 'invalidate(job,probe.getKey());return;' in stress:errors.append('stress must gather a full validation batch before replay')
if 'System.getProperty("pdd.logs")' not in logs:errors.append('missing startup log selection')
for term in ('NativeObservationQuality.classify(', 'credit.observeUnknown(', 'DcrtLocalGap.prove(', 'F_PLAN_SUMMARY'):
    if term not in bridge:errors.append(f'missing duoDCRTFix runtime wiring: {term}')
for term in ('CoverageKey', 'DCRT_WITNESS_PROOF', 'positiveCandidateGap('):
    if term not in dcrt:errors.append(f'missing duoDCRTFix source proof: {term}')
if 'STRESS_TEMPORARY_UNAVAILABLE' not in stress:errors.append('missing retryable stepping fence')
for term in ('positiveRecordsUsable(', 'gapOrder(', 'localGapOrder(', 'TRANSPORT_PROOF_SUMMARY', 'CAP_INDEPENDENT_SEPARATION'):
    if term not in bridge:errors.append(f'missing duoDCRTFix2 evidence routing: {term}')
for term in ('authorizedComponent(', 'EXACT_HELPER_UNLINKED'):
    if term not in surface:errors.append(f'missing exact helper fence: {term}')
for term in ('PATCH_TRIAL_TRIPLE', 'PATCH_TRIAL_LEAVE_ONE_OUT'):
    if term not in patch:errors.append(f'missing fair patch model work: {term}')
# rootFix2 / IDS 1.0.11 IPC: per-Pair admission, Plot budget, two-frame peak.
for term in ('quality.pairEvidenceUsable()', 'impactScheduler.tryAcquire(', 'impactScheduler.take(', 'impactScheduler.defer(', 'peakCollector.park(', 'peakCollector.observe(', 'sealDuePeaks(', 'credit.withSealedPeak('):
    if term not in bridge:errors.append(f'missing rootFix2 IPC wiring: {term}')
for term in ('admission(pairEvidenceUsable,input)', 'newImpactCandidate(', 'approvedDirections('):
    if term not in dcrt:errors.append(f'missing rootFix2 DCRT admission: {term}')
for term in ('requestCappedGaps', 'cappedPositiveInput', '||nativeCap)'):
    if term in bridge or term in dcrt:errors.append(f'retired poll-wide cap veto: {term}')
# rootFix-rogFix diagnostics must stay wired (they are read by no authorization).
for term in ('noteCreditDecision(', 'noteObservationUnknown(', 'noteLocalGap(', 'logPollComposition(', 'CAPPED_DIMENSION_ABSENT_NO_FULL_GAP', 'credit.explain(frame)'):
    if term not in bridge:errors.append(f'missing rootFix-rogFix bridge diagnostic: {term}')
for term in ('preGap(', 'GapDetail', 'regionVerdict(', 'NativeApproachEvidence.diagnose(', 'NativeEffectDirection.diagnose(', 'incompleteCause'):
    if term not in dcrt:errors.append(f'missing rootFix-rogFix DCRT diagnostic: {term}')
# rootFix3-fix: the new proof replaces ONLY the 1/32 PRE separation test; keep the legacy
# region/normal/approach gates, the per-section shape clock and the corrected decision.
for term in ('provedContinuousRecords(', 'continuous.permits(c)', 'projectedGap(', 'shapeUnchanged(', 'RootFix3Continuity.Kind.EFFECT'):
    if term not in dcrt:errors.append(f'missing rootFix3-fix DCRT wiring: {term}')
for term in ('continuous::permits', 'NativeEffectDirection.verify(pair,List.of(c)))', 'NativeEffectDirection.verify(pair,group);', 'NativeEffectDirection.verify(pair,eligible);'):
    if term in dcrt:errors.append(f'rootFix3-fix: EXPERIMENTAL must keep legacy region/normal gates: {term}')
cont=(main/'RootFix3Continuity.java').read_text()
for term in ('CONTACT_BEGAN_PREVIOUS_TICK', 'CONTACT_TIME_AMBIGUOUS', 's.get(i).closing(t.pointClosing())', 'Thresholds of(RootFix3Settings s)'):
    if term not in cont:errors.append(f'missing rootFix3-fix continuity decision: {term}')
if 'end.pointClosing() : end.linearClosing()' in cont:errors.append('rootFix3-fix: approach must not be measured at the last PRE')
# rootFix3-fix3: reject impossible extra inward motion after a confirmed
# first touch when the native substep is unknown; do not erase fast impacts.
for term in ('double extraClosure=s.get(firstTouch).gap()-s.get(c).gap()',
             'double possibleExtra=approach*subsequentSeconds',
             'extraClosure>possibleExtra+t.tolerance(possibleExtra,c-firstTouch)'):
    if term not in cont:errors.append(f'rootFix3-fix3 missing unknown-substep reach guard: {term}')
# rootFix3-fix2: post-solver velocity must not be averaged into the first
# contact arrival, and later EFFECT poses must not extend that travel window.
for term in ('int arrival=firstTouch;',
             'confirmedTouch&&j+1==firstTouch', 's.get(i).gap()-s.get(arrival).gap()'):
    if term not in cont:errors.append(f'rootFix3-fix2 arrival gate regression: {term}')

shape=(main/'RootFix3ShapeRevision.java').read_text()
if 'changedSince(' not in shape:errors.append('missing per-section shape clock')
tracker=(main.parent/'world/WorldBlockMutationTracker.java').read_text()
if 'RootFix3ShapeRevision.changed(level.dimension()' not in tracker:errors.append('block changes must stamp their own section')
for term in ('rootFix3.invalidateOwner(', 'rootFix3.endTick(', 'boolean deferPair=isNewCandidate&&!impactScheduler.tryAcquire(pair);', 'rootFix3.recordActual(', 'rootFix3.finishActual(', 'selection.verdictSummary())'):
    if term not in bridge:errors.append(f'missing rootFix3-fix bridge wiring: {term}')
credit=(main/'GameImpactCredit.java').read_text()
if 'Reason predict(Frame frame)' not in credit:errors.append('missing rootFix-rogFix credit predictor')
# pleaseFix / IDS 1.0.16 §46: GLS authority, region isolation, cap ARMED retention, partial components.
gls=(root/'src/main/java/com/physicaldestroydeform/collision/GeometricLookbackSeparation.java').read_text(encoding='utf8')
for term in ('CONTACT_BEGAN_PREVIOUS_TICK','SEPARATION_NOT_AFTER_LAST_CREDIT','TICK_MISSING_IN_WINDOW','CONTACT_TIME_AMBIGUOUS','LOOKBACK_TICKS=4'):
    if term not in gls:errors.append(f'missing pleaseFix GLS rule: {term}')
for term in ('lookbackProof(','"GLS_LOOKBACK"','geometricApproach(','history.isolate(t,now)','track.lastCredit'):
    if term not in dcrt:errors.append(f'missing pleaseFix DCRT wiring: {term}')
for term in ('rootFix3.lookback(pair.dimension(),evidenceTick)','capArmedGap(','PLEASEFIX_CAP_ARMED_RETAINED'):
    if term not in bridge:errors.append(f'missing pleaseFix bridge wiring: {term}')
for term in ('adoptPartial(','partialReservedA'):
    if term not in surface:errors.append(f'missing pleaseFix surface wiring: {term}')
if 'partialReserved[0]' not in regions:errors.append('pleaseFix partial frontier must be reserved, not redistributed')
# pleaseFix2 / IDS 1.0.17 §47: conservative route merge and GLS two-tick re-arm.
dregions=(root/'src/main/java/com/physicaldestroydeform/collision/DirectionalContactRegions.java').read_text(encoding='utf8')
for term in ('Track merge(List<Track> candidates,long tick)','t.pendingTick>=0||!tracks.contains(t))return null','survivor.footprint=null'):
    if term not in dregions:errors.append(f'missing pleaseFix2 merge rule: {term}')
for term in ('evaluateRearm(','REARM_SINGLE_TICK_SEPARATION','PROVED_REARM'):
    if term not in gls:errors.append(f'missing pleaseFix2 GLS re-arm rule: {term}')
for term in ('history.merge(possible,now)','"ROUTE_MERGED_CONSERVATIVE"','"PLEASEFIX_ROUTE_MERGED"','rearmRecords(','"PLEASEFIX_GLS_REARM"','PleaseFixSettings.glsRearmActive()','PleaseFixSettings.routeMergeActive()'):
    if term not in dcrt:errors.append(f'missing pleaseFix2 DCRT wiring: {term}')
# pleaseFix3 / IDS 1.0.18 §48: normal-axis separation and Native-cap omitted first record.
for term in ('static double normalAxisGap(','PleaseFixSettings.normalSeparationActive()?normalAxisGap(','"NORMAL_AXIS_SEPARATION_1_32"',
             'record CapOmission(','capOmission.omitted(tick-1,tick)','PleaseFixSettings.capOmissionActive()'):
    if term not in dcrt:errors.append(f'missing pleaseFix3 DCRT wiring: {term}')
for term in ('PROVED_CAP_OMITTED_FIRST_RECORD','firstContactOmitted.test(x.tick())'):
    if term not in gls:errors.append(f'missing pleaseFix3 GLS rule: {term}')
for term in ('noteCappedTick(stamp.dimension,stamp.tick)','new DcrtContactBatch.CapOmission(','final long priorRecordTick=t.lastRecordTick;'):
    if term not in bridge:errors.append(f'missing pleaseFix3 bridge wiring: {term}')
if errors:raise SystemExit('\n'.join(errors))
print('DuoDCRTFix static contact routing guard PASS: exact/patch/ledger, stress repair, rootFix2 IPC, rootFix-rogFix diagnostics, rootFix3-fix, pleaseFix (GLS, isolation, cap ARMED, partial components) pleaseFix2 (route merge, GLS re-arm) and pleaseFix3 (normal-axis separation, cap-omitted first record) wiring present')
