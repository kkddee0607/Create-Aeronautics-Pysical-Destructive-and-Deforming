package com.physicaldestroydeform.collision;

import com.physicaldestroydeform.diagnostics.NativeCollisionTelemetry.Contact;
import com.physicaldestroydeform.diagnostics.NativeCollisionTelemetry.OwnerFrame;
import com.physicaldestroydeform.diagnostics.RogTrace;
import com.physicaldestroydeform.diagnostics.RogTrace.Stage;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.phys.AABB;
import java.util.*;
import java.util.function.Consumer;
import static com.physicaldestroydeform.collision.GameImpactCredit.*;
import static com.physicaldestroydeform.collision.FrameMath.*;

/** Same-capture regional authority. Geometry/credits remain in the existing
 * R2, F ledger and safe commit paths. No native callback or solver changes. */
final class DcrtContactBatch {
    private static final int MAX_GAP_BOXES=128,MAX_FOOTPRINT=128;
    private record NormalKey(int a,int b,double ax,double ay,double az,double bx,double by,double bz,
                             OwnerFrame fa,OwnerFrame fb) {
        static NormalKey of(Contact c){return new NormalKey(c.idA(),c.idB(),c.ax(),c.ay(),c.az(),c.bx(),c.by(),c.bz(),c.frameA(),c.frameB());}
    }
    private record Candidate(List<DirectionalContactRegions.Track> tracks,List<Contact> records,
                             NativeEffectDirection.Result normal,double closing) {}
    private record Part(Candidate candidate,TargetDirections directions,SableContactRegions.Prepared prepared,
                        SableContactRegions.Result authorized) {}
    private final List<Part> parts;
    private DirectionalContactRegions pendingHistory;
    private long pendingTick=-1;
    private final List<Contact> records;
    private final SableContactRegions.Result direct;
    private final TargetDirections directions=new TargetDirections();
    private final boolean secondarySafe;
    private boolean incompleteObservation;
    private final int observed,excluded,unknown;
    private final double excludedPeak;
    private Map<Target,ForcePropagation.Orientation> seedDirections=Map.of();
    private Map<ContactCreditLedger.SeedContact,List<ForcePropagation.Orientation>> seedContacts=Map.of();
    private SableContactRegions.Result expanded;
    private DcrtContactBatch(List<Part> parts,boolean secondarySafe,int observed,int excluded,int unknown,double excludedPeak){
        this.parts=List.copyOf(parts);this.secondarySafe=secondarySafe;this.observed=observed;this.excluded=excluded;this.unknown=unknown;this.excludedPeak=excludedPeak;
        var list=new ArrayList<Contact>();var results=new ArrayList<SableContactRegions.Result>();
        for(var part:parts){list.addAll(part.candidate.records);results.add(part.authorized);}
        records=List.copyOf(list);direct=combine(results);
    }
    boolean authorized(){return !parts.isEmpty()&&direct.verified();}
    boolean secondarySafe(){return secondarySafe;}
    boolean incompleteObservation(){return incompleteObservation;}
    /** rootFix-rogFix diagnostics: why the whole Pair became UNKNOWN (null when it did not). */
    private String incompleteCause;
    String incompleteCause(){return incompleteCause;}
    /** rootFix-rogFix diagnostics: per-region outcome counts of this selection. */
    private Map<String,Integer> verdicts=Map.of();
    Map<String,Integer> verdicts(){return verdicts;}
    String verdictSummary(){
        if(incompleteCause!=null)return "INCOMPLETE:"+incompleteCause;
        return verdicts.isEmpty()?"NO_REGION":verdicts.toString();
    }
    void reserve(DirectionalContactRegions history,long tick){
        if(pendingHistory!=null)throw new IllegalStateException("batch already reserved");
        // Register before the loop so a partial reservation is also resolved by the caller.
        pendingHistory=history;pendingTick=tick;
        for(var part:parts)for(var track:part.candidate.tracks)history.reserve(track);
    }
    void finish(boolean sealed){
        if(pendingHistory==null)return;
        for(var part:parts)for(var track:part.candidate.tracks)pendingHistory.finish(track,pendingTick,sealed);
        pendingHistory=null;pendingTick=-1;
    }
    void quarantine(){
        if(pendingHistory==null)return;
        for(var part:parts)for(var track:part.candidate.tracks){pendingHistory.finish(track,pendingTick,false);pendingHistory.unknown(track,pendingTick);}
        pendingHistory=null;pendingTick=-1;
    }
    List<Contact> records(){return records;}
    SableContactRegions.Result direct(){return direct;}
    TargetDirections directions(){return directions;}
    Map<Target,ForcePropagation.Orientation> seedDirections(){return seedDirections;}
    Map<ContactCreditLedger.SeedContact,List<ForcePropagation.Orientation>> seedContacts(){return seedContacts;}
    NativeEffectDirection.Result normal(){return parts.size()==1?parts.getFirst().candidate.normal:NativeEffectDirection.unknown(parts.isEmpty()?"DCRT_NO_APPROVAL":"DCRT_MULTIPLE_REGION_DIRECTIONS");}
    double peak(){return records.stream().mapToDouble(Contact::rawImpactScalar).max().orElse(0);}
    List<ObservedForce> forces(){
        var out=new ArrayList<ObservedForce>(records.size());int i=0;
        for(var c:records)out.add(new ObservedForce(c.idA(),c.idB(),c.rawImpactScalar(),i++));
        return out;
    }
    SableContactRegions.Result expand(Pair pair){
        if(expanded!=null)return expanded;
        var results=new ArrayList<SableContactRegions.Result>();var orientations=new HashMap<Target,ForcePropagation.Orientation>();
        var contacts=new HashMap<ContactCreditLedger.SeedContact,LinkedHashSet<ForcePropagation.Orientation>>();
        for(var part:parts){
            var result=part.prepared.expand();
            results.add(result);directions.mergeFrom(part.directions);
            boolean directionVerified=part.candidate.normal.owners().size()==2;
            if(!directionVerified)for(var r:result.regions()){
                if(r.a()!=null)directions.denyMixedSeed(r.a());
                if(r.b()!=null)directions.denyMixedSeed(r.b());
            }
            for(var r:result.regions()){
                if(r.a()!=null){var n=directionVerified?part.candidate.normal.forOwner(pair.a().stableKey()):new ForcePropagation.Orientation(null,"DCRT_CONFLICT");mergeDirection(orientations,r.a(),n);
                    contacts.computeIfAbsent(new ContactCreditLedger.SeedContact(r.a(),r.b()==null?r.opposingCandidates():List.of(r.b())),k->new LinkedHashSet<>()).add(n);}
                if(r.b()!=null){var n=directionVerified?part.candidate.normal.forOwner(pair.b().stableKey()):new ForcePropagation.Orientation(null,"DCRT_CONFLICT");mergeDirection(orientations,r.b(),n);
                    contacts.computeIfAbsent(new ContactCreditLedger.SeedContact(r.b(),r.a()==null?r.opposingCandidates():List.of(r.a())),k->new LinkedHashSet<>()).add(n);}
            }
        }
        orientations.forEach((target,n)->{if("DCRT_CONFLICT".equals(n.evidence()))directions.denyMixedSeed(target);});
        expanded=combine(results);
        var seeds=new HashSet<Target>();for(var r:expanded.regions()){if(r.a()!=null)seeds.add(r.a());if(r.b()!=null)seeds.add(r.b());}
        orientations.keySet().retainAll(seeds);seedDirections=Map.copyOf(orientations);
        var byContact=new HashMap<ContactCreditLedger.SeedContact,List<ForcePropagation.Orientation>>();
        contacts.forEach((k,v)->{if(seeds.contains(k.target()))byContact.put(k,List.copyOf(v));});
        seedContacts=Map.copyOf(byContact);
        return expanded;
    }
    void inputLog(long episode,double peak){
        if(RogTrace.eventSlot(Stage.R06,"DCRT_AUTHORIZED_INPUT"))RogTrace.detail(Stage.R06,"DCRT_AUTHORIZED_INPUT",
                "state=AUTHORIZED_INPUT actualGrant=NOT_IMPLIED episode={} eligibleRegions={} eligibleRecords={} excludedRecords={} unknownRecords={} excludedPeak={} eventF={} sideF={} seedDirections={} rawSubstep=UNKNOWN",
                episode,parts.size(),records.size(),excluded,unknown,excludedPeak,peak,peak/2,seedDirections.size());
    }
    private static void mergeDirection(Map<Target,ForcePropagation.Orientation> out,Target target,ForcePropagation.Orientation normal){
        out.merge(target,normal,(a,b)->a.verified()&&b.verified()&&a.inward().dot(b.inward())>1-1e-8?a:new ForcePropagation.Orientation(null,"DCRT_CONFLICT"));
    }

    private static final class Route {
        DirectionalContactRegions.Track track;
        final List<Contact> records=new ArrayList<>();
        final List<DcrtSpatialFootprint.Sample> samples=new ArrayList<>();
        final List<DirectionalContactRegions.Track> prior;
        boolean unknown,withhold;
        Route(DirectionalContactRegions.Track track,List<DirectionalContactRegions.Track> prior){this.track=track;this.prior=prior;}
        void add(Contact c,DcrtSpatialFootprint.Sample s){records.add(c);samples.add(s);}
    }
    private record Cluster(DirectionalContactRegions.Direction direction,List<Route> routes) {}
    private static DcrtContactBatch incomplete(DirectionalContactRegions history,long now,List<Contact> records,String cause){
        history.incomplete(now);return incompleteResult(records,cause);
    }
    private static DcrtContactBatch incompleteResult(List<Contact> records,String cause){
        var result=new DcrtContactBatch(List.of(),false,0,records.size(),records.size(),peakOf(records));result.incompleteObservation=true;
        result.incompleteCause=cause==null?"UNSPECIFIED":cause;
        if(RogTrace.rejectEnabled())RogTrace.reject("DCRT_INCOMPLETE",result.incompleteCause);
        return result;
    }
    /** IDS 1.0.11 IPC admission of the records one Pair actually received. */
    enum Admission { ADMIT, NO_PAIR_EVIDENCE, EMPTY, TOO_MANY_WITNESSES }
    /** Native poll saturation is deliberately NOT an input. It means omitted
     * records are unknown; it is neither a veto for this Pair's returned
     * records nor evidence about any other Pair, region or separation. */
    static Admission admission(boolean pairEvidenceUsable,List<Contact> records){
        if(!pairEvidenceUsable)return Admission.NO_PAIR_EVIDENCE;
        if(records==null||records.isEmpty())return Admission.EMPTY;
        if(records.size()>DirectionalContactRegions.MAX_WITNESSES)return Admission.TOO_MANY_WITNESSES;
        return Admission.ADMIT;
    }
    /** Side-effect-free classification used before any shape audit is charged.
     * A Pair's first observation, a new verified contact direction or a measured
     * approach is a new-impact candidate; known non-approaching support is not.
     * This only selects work. Authority still needs the full DCRT proof. */
    static boolean newImpactCandidate(DirectionalContactRegions history,List<DirectionalContactRegions.Direction> directions,boolean anyApproaching){
        if(history.tracks().isEmpty()||anyApproaching)return true;
        for(var d:directions)if(d!=null&&!history.knownDirection(d))return true;
        return false;
    }
    static boolean newImpactCandidate(Pair pair,List<Contact> records,List<CollisionFrame.Snapshot> pre,long tick,DirectionalContactRegions history){
        if(history.tracks().isEmpty())return true;
        var proofs=new HashMap<NormalKey,NativeEffectDirection.Result>();var closing=new HashMap<NormalKey,Boolean>();
        var directions=new ArrayList<DirectionalContactRegions.Direction>(records.size());boolean approaching=false;
        for(var c:records){
            var key=NormalKey.of(c);
            var n=proofs.computeIfAbsent(key,k->NativeEffectDirection.verify(pair,List.of(c),pre));
            if(n.owners().size()!=2){directions.add(null);continue;}
            directions.add(new DirectionalContactRegions.Direction(n.forOwner(pair.a().stableKey()).inward(),n.forOwner(pair.b().stableKey()).inward()));
            approaching|=closing.computeIfAbsent(key,k->NativeApproachEvidence.regionApproach(NativeApproachEvidence.earliestClosing(pair,pre,n,tick)));
        }
        return newImpactCandidate(history,directions,approaching);
    }
    /** Owner-local directions of every approved region, for the two-frame peak window. */
    List<DirectionalContactRegions.Direction> approvedDirections(Pair pair){
        var out=new ArrayList<DirectionalContactRegions.Direction>(parts.size());
        for(var part:parts){
            var n=part.candidate.normal;if(n.owners().size()!=2)continue;
            out.add(new DirectionalContactRegions.Direction(n.forOwner(pair.a().stableKey()).inward(),n.forOwner(pair.b().stableKey()).inward()));
        }
        return List.copyOf(out);
    }
    static DcrtContactBatch select(MinecraftServer server,Pair pair,List<Contact> input,List<CollisionFrame.Snapshot> pre,
                                   long tick,long now,boolean pairEvidenceUsable,boolean fullPairArmed,Settings settings,
                                   DirectionalContactRegions history,Consumer<DirectionalContactRegions.Track> requestLocalGap){
        return select(server,pair,input,pre,tick,now,pairEvidenceUsable,fullPairArmed,settings,history,requestLocalGap,null);
    }
    /** EXPERIMENTAL uses a separately audited continuous witness certificate.
     * The null proof path above is byte-for-byte legacy authority. */
    static DcrtContactBatch select(MinecraftServer server,Pair pair,List<Contact> input,List<CollisionFrame.Snapshot> pre,
                                   long tick,long now,boolean pairEvidenceUsable,boolean fullPairArmed,Settings settings,
                                   DirectionalContactRegions history,Consumer<DirectionalContactRegions.Track> requestLocalGap,
                                   RootFix3Evaluator.Report continuous){
        return select(server,pair,input,pre,tick,now,pairEvidenceUsable,fullPairArmed,settings,history,requestLocalGap,continuous,null);
    }
    /** pleaseFix3 (IDS 1.0.18 §48.2): positive evidence that a Native record of this Pair can have
     * been omitted by the poll cap. {@code cappedTick} answers whether the Native poll of the
     * dimension was saturated in a native tick; {@code pairLastRecordTick} is the last native tick
     * in which this Pair had any record before the current one. Omission of a contact that began
     * in tick {@code t} is possible only when every tick from {@code t} up to the record's tick was
     * saturated and the Pair had no record since {@code t}. Absence alone never proves anything. */
    record CapOmission(java.util.function.LongPredicate cappedTick,long pairLastRecordTick){
        static final CapOmission NONE=new CapOmission(t->false,Long.MAX_VALUE);
        boolean omitted(long firstContactTick,long recordTick){
            if(firstContactTick>=recordTick||recordTick-firstContactTick>GeometricLookbackSeparation.LOOKBACK_TICKS)return false;
            if(pairLastRecordTick>=firstContactTick)return false;
            for(long t=firstContactTick;t<recordTick;t++)if(!cappedTick.test(t))return false;
            return true;
        }
    }
    /** Server thread only; set for the duration of one {@link #select} call. */
    private static CapOmission capOmission=CapOmission.NONE;
    static DcrtContactBatch select(MinecraftServer server,Pair pair,List<Contact> input,List<CollisionFrame.Snapshot> pre,
                                   long tick,long now,boolean pairEvidenceUsable,boolean fullPairArmed,Settings settings,
                                   DirectionalContactRegions history,Consumer<DirectionalContactRegions.Track> requestLocalGap,
                                   RootFix3Evaluator.Report continuous,List<CollisionFrame.Snapshot> lookback,CapOmission omission){
        var previous=capOmission;
        capOmission=omission==null?CapOmission.NONE:omission;
        try{return select(server,pair,input,pre,tick,now,pairEvidenceUsable,fullPairArmed,settings,history,requestLocalGap,continuous,lookback);}
        finally{capOmission=previous;}
    }
    /** pleaseFix (IDS 1.0.16 §46.2): {@code lookback} is the GLS PRE window (record tick and K
     * prior ticks) or null. Null keeps the previous path exactly. */
    static DcrtContactBatch select(MinecraftServer server,Pair pair,List<Contact> input,List<CollisionFrame.Snapshot> pre,
                                   long tick,long now,boolean pairEvidenceUsable,boolean fullPairArmed,Settings settings,
                                   DirectionalContactRegions history,Consumer<DirectionalContactRegions.Track> requestLocalGap,
                                   RootFix3Evaluator.Report continuous,List<CollisionFrame.Snapshot> lookback){
        final boolean gls=lookback!=null&&!lookback.isEmpty();
        var admission=admission(pairEvidenceUsable,input);
        boolean nativeCap=input!=null&&input.stream().anyMatch(Contact::capSaturated);
        if(admission!=Admission.ADMIT){
            if(RogTrace.periodic(Stage.R05,"DCRT_BUDGET"))RogTrace.detail(Stage.R05,"DCRT_BUDGET","records={} admission={} nativeCap={} reason=UNKNOWN_SOURCE_NO_DIRECT_GRANT",input==null?0:input.size(),admission,nativeCap);
            return incomplete(history,now,input==null?List.of():input,"ADMISSION_"+admission);
        }
        // rootFix-rogFix: diagnostics only. Never read by any authorization below.
        final boolean diag=RogTrace.rejectEnabled();
        final var verdicts=new LinkedHashMap<String,Integer>();
        final Consumer<String> verdict=v->{try{verdicts.merge(v,1,Integer::sum);if(diag)RogTrace.reject("REGION",v);}catch(RuntimeException diagnosticOnly){/* never authority */}};
        if(nativeCap&&RogTrace.periodic(Stage.R05,"IPC_CAPPED_PAIR_ADMITTED"))RogTrace.detail(Stage.R05,"IPC_CAPPED_PAIR_ADMITTED","records={} omittedRecords=UNKNOWN authority=RETURNED_RECORDS_ONLY coverageComplete=false",input.size());
        var proofs=new HashMap<NormalKey,NativeEffectDirection.Result>();
        var usable=new ArrayList<Contact>(input.size());
        var samples=new ArrayList<DcrtSpatialFootprint.Sample>(input.size());
        var normals=new ArrayList<DirectionalContactRegions.Direction>(input.size());
        int invalidWitnesses=0;
        for(var c:input){
            // rootFix3-fix: every mode keeps the legacy all-PRE normal gate; it also proves the F
            // direction used by damage, which this release must not change (IDS 1.0.12 §R3F-5).
            var n=proofs.computeIfAbsent(NormalKey.of(c),k->NativeEffectDirection.verify(pair,List.of(c),pre));
            var sample=DcrtSpatialFootprint.Sample.of(pair,c);
            if(n.owners().size()!=2||sample==null){
                // IPC: one unverifiable record is excluded on its own. It is
                // evidence neither of contact nor of separation for any region.
                invalidWitnesses++;
                String why=sample==null?"OWNER_FRAME_INVALID":n.reason();
                if(diag)try{
                    RogTrace.reject("NORMAL",why);
                    if(RogTrace.evidenceSlot(Stage.R03,"NORMAL_REJECT_DETAIL"))RogTrace.detail(Stage.R03,"NORMAL_REJECT_DETAIL",
                            "pair={} idA={} idB={} F={} candidateQ={} recordTick={} frameA={} frameB={} capSaturated={} {} authority=NONE",
                            pair,c.idA(),c.idB(),c.rawImpactScalar(),settings.candidate(c.rawImpactScalar()),c.serverTick(),c.frameA()!=null,c.frameB()!=null,c.capSaturated(),
                            sample==null?"reason=OWNER_FRAME_INVALID sourceSideA="+SableConsumerTargets.sourceSide(pair.a().stableKey(),c,pair.dimension())+" sourceSideB="+SableConsumerTargets.sourceSide(pair.b().stableKey(),c,pair.dimension())
                                    :NativeEffectDirection.diagnose(pair,List.of(c),pre)+" "+NormalTimeFit.evaluate(c,pre).brief()+" coordinate=WORLD_FROM_EFFECT_POSE");
                    // rootFix3-fix §5: would the record fit at a PRE instant? Analysis only, never admission.
                    if(sample!=null)RogTrace.reject("NORMAL_TIME_FIT",why+"|"+NormalTimeFit.evaluate(c,pre).fit());
                }catch(RuntimeException diagnosticOnly){RogTrace.reject("DIAGNOSTIC_FAULT","NORMAL_DETAIL");}
                if(RogTrace.evidenceSlot(Stage.R05,"DCRT_INVALID_WITNESS"))RogTrace.detail(Stage.R05,"DCRT_INVALID_WITNESS","reason={} nativeRecords={} policy=RECORD_EXCLUDED",sample==null?"OWNER_FRAME_INVALID":"NORMAL_UNVERIFIED:"+why,input.size());
                continue;
            }
            if(diag&&usable.isEmpty())try{RogTrace.reject("NORMAL_TIME_FIT","VERIFIED|"+NormalTimeFit.evaluate(c,pre).fit());}catch(RuntimeException diagnosticOnly){RogTrace.reject("DIAGNOSTIC_FAULT","NORMAL_TIME_FIT");}
            usable.add(c);samples.add(sample);normals.add(new DirectionalContactRegions.Direction(n.forOwner(pair.a().stableKey()).inward(),n.forOwner(pair.b().stableKey()).inward()));
        }
        if(usable.isEmpty())return incomplete(history,now,input,"ALL_RECORDS_UNVERIFIABLE");
        final List<Contact> records=List.copyOf(usable);
        var groups=DirectionalContactRegions.cluster(normals);
        if(groups.isEmpty())return incomplete(history,now,records,"DIRECTION_CLUSTER_LIMIT");
        if(fullPairArmed)history.resetForFullPair();
        var previous=List.copyOf(history.tracks());
        var clusters=new ArrayList<Cluster>();
        var used=new HashMap<DirectionalContactRegions.Track,Route>();
        var spatialWork=new DcrtSpatialFootprint.Work();
        boolean anyUnknown=invalidWitnesses>0;
        // Direction is a routing key, not authority. Match original witnesses
        // against all compatible old surfaces before inspecting a new target.
        for(var indices:groups){
            var group=indices.stream().map(records::get).toList();
            var normal=NativeEffectDirection.verify(pair,group,pre);
            if(normal.owners().size()!=2)return incomplete(history,now,records,"GROUP_NORMAL_UNVERIFIED");
            var direction=new DirectionalContactRegions.Direction(normal.forOwner(pair.a().stableKey()).inward(),normal.forOwner(pair.b().stableKey()).inward());
            // pleaseFix2 §47.1: a region merged away earlier in this batch is no longer a candidate.
            var prior=new ArrayList<>(previous.stream().filter(t->history.alive(t)&&history.directionMatches(t,direction)).toList());
            var matched=new LinkedHashMap<DirectionalContactRegions.Track,Route>();
            var fresh=new Route(null,prior);
            for(int i:indices){
                var sample=samples.get(i);var possible=new ArrayList<DirectionalContactRegions.Track>();
                // rootFix3-fix §8.4 diagnostics: the relation already computed for each prior (no second charge).
                final List<String> routeWhy=diag?new ArrayList<>():null;
                for(var t:prior){
                    var relation=spatialWork.relation(t.surface,t.probe,sample);
                    // Unverified/old footprint is not proof of disjointness.
                    if(relation!=DcrtSpatialFootprint.Relation.DISJOINT||t.lastSeen!=now-1&&t.phase!=DirectionalContactRegions.Phase.ARMED){
                        possible.add(t);
                        if(routeWhy!=null)routeWhy.add(relation!=DcrtSpatialFootprint.Relation.DISJOINT?"SPATIAL_"+relation:"STALE_FOOTPRINT");
                    }
                }
                if(spatialWork.exhausted())return incomplete(history,now,records,"ROUTING_WORK_EXHAUSTED");
                if(possible.size()>1){
                    if(routeWhy!=null)noteRouteAmbiguity(pair,possible,routeWhy,records.get(i),direction);
                    // pleaseFix2 §47.1: merge the indistinguishable regions conservatively (never adds
                    // authority) instead of withholding this spot for good. Not across clusters.
                    DirectionalContactRegions.Track survivor=null;
                    if(PleaseFixSettings.routeMergeActive()&&possible.stream().noneMatch(used::containsKey)){
                        var before=diag?describeTracks(possible):null;
                        survivor=history.merge(possible,now);
                        if(survivor!=null){
                            verdict.accept("ROUTE_MERGED_CONSERVATIVE");
                            if(RogTrace.evidenceSlot(Stage.R05,"PLEASEFIX_ROUTE_MERGED"))RogTrace.detail(Stage.R05,"PLEASEFIX_ROUTE_MERGED",
                                    "pair={} merged={} survivor={} phaseAfter={} consumedAfter={} lastCreditAfter={} recordTick={} authority=NONE_CONSERVATIVE_LATCH",
                                    pair,before,survivor.id,survivor.phase,survivor.consumed,survivor.lastCredit,records.get(i).serverTick());
                            Route into=matched.get(survivor);
                            for(var t:possible){
                                if(t==survivor)continue;
                                var moved=matched.remove(t);
                                if(moved==null)continue;
                                if(into==null){moved.track=survivor;matched.put(survivor,moved);into=moved;}
                                else{into.records.addAll(moved.records);into.samples.addAll(moved.samples);}
                            }
                            prior.removeIf(t->!history.alive(t));
                            matched.computeIfAbsent(survivor,t->new Route(t,List.of())).add(records.get(i),sample);
                            continue;
                        }
                    }
                    anyUnknown=true;verdict.accept("ROUTE_AMBIGUOUS_MULTIPLE_PRIOR_REGIONS");
                    // pleaseFix §46.3: only this record is unroutable. Withhold the candidate
                    // regions for this tick and break their gap chain; keep their phase.
                    for(var t:possible){if(PleaseFixSettings.regionIsolationActive())history.isolate(t,now);else{t.ambiguousTick=now;history.unknown(t,now);}}
                    continue;
                }
                if(possible.isEmpty())fresh.add(records.get(i),sample);
                else matched.computeIfAbsent(possible.getFirst(),t->new Route(t,List.of())).add(records.get(i),sample);
            }
            var routes=new ArrayList<>(matched.values());
            for(var r:routes){
                if(used.putIfAbsent(r.track,r)!=null||!history.touch(r.track,now,fullPairArmed)){
                    r.track.ambiguousTick=now;history.unknown(r.track,now);anyUnknown=true;
                    verdict.accept(r.track.pendingTick>=0?"ROUTE_REGION_RESERVED_UNSEALED":"ROUTE_TOUCH_CONFLICT");
                }
                if(!footprintStillCompatible(r.track,pair,r.records))r.track.footprint=null;
            }
            if(!fresh.records.isEmpty()){
                // Provisional components can only split authority after actual
                // shape proof. Sparse anchors of one surface remain together.
                var components=DcrtSpatialFootprint.components(fresh.samples);
                if(components.isEmpty())return incomplete(history,now,records,"COMPONENTS_UNRESOLVED");
                if(components.size()>DirectionalContactRegions.MAX_TRACKS)routes.add(fresh);
                else for(var component:components){var r=new Route(null,prior);for(int i:component)r.add(fresh.records.get(i),fresh.samples.get(i));routes.add(r);}
            }
            clusters.add(new Cluster(direction,routes));
        }
        var closing=new HashMap<NormalKey,Double>();
        var eligibleApproach=new HashSet<Contact>();
        // rootFix3-fix: the 0.15 approach gate is unchanged in every mode.
        for(var c:records){var key=NormalKey.of(c);double v=closing.computeIfAbsent(key,k->NativeApproachEvidence.earliestClosing(pair,pre,proofs.get(k),tick));if(NativeApproachEvidence.regionApproach(v))eligibleApproach.add(c);}
        if(diag)try{
            var closingDetails=new HashMap<NormalKey,NativeApproachEvidence.ClosingDetail>();
            Contact strongest=null;
            for(var c:records){
                var d=closingDetails.computeIfAbsent(NormalKey.of(c),k->NativeApproachEvidence.diagnose(pair,pre,proofs.get(k),tick,null));
                RogTrace.reject("APPROACH",d.bucket());
                if(!eligibleApproach.contains(c)&&(strongest==null||c.rawImpactScalar()>strongest.rawImpactScalar()))strongest=c;
            }
            if(strongest!=null&&settings.candidate(strongest.rawImpactScalar())>=1&&RogTrace.periodic(Stage.R05,"APPROACH_DETAIL")){
                var d=NativeApproachEvidence.diagnose(pair,pre,proofs.get(NormalKey.of(strongest)),tick,strongest);
                RogTrace.detail(Stage.R05,"APPROACH_DETAIL","records={} approaching={} strongestRejectedF={} candidateQ={} cause={} bucket={} closing={} threshold={} pointClosingUnverifiedOmega={} vA={} vB={} worldNormalA={} preEpoch={} preFramesForTick={} recordTick={} capSaturated={} source=EARLIEST_PRE_LINEAR authority=NONE",
                        records.size(),eligibleApproach.size(),strongest.rawImpactScalar(),settings.candidate(strongest.rawImpactScalar()),d.cause(),d.bucket(),d.closing(),NativeApproachEvidence.minClosingSpeed(),
                        d.pointClosing(),d.va(),d.vb(),d.worldNormal(),d.preEpoch(),d.preFramesForTick(),strongest.serverTick(),strongest.capSaturated());
            }
        }catch(RuntimeException diagnosticOnly){RogTrace.reject("DIAGNOSTIC_FAULT","APPROACH_DETAIL");}
        if(RogTrace.evidenceSlot(Stage.R05,"DCRT_CLOSING_SUMMARY")){
            double min=Double.POSITIVE_INFINITY,max=Double.NEGATIVE_INFINITY;int invalid=0,low=0;
            for(var c:records){double v=closing.get(NormalKey.of(c));if(!Double.isFinite(v))invalid++;else{min=Math.min(min,v);max=Math.max(max,v);if(!NativeApproachEvidence.regionApproach(v))low++;}}
            RogTrace.detail(Stage.R05,"DCRT_CLOSING_SUMMARY","raw={} approaching={} closingTooLow={} invalidPreOrNormal={} closingMin={} closingMax={} source=EARLIEST_PRE_LINEAR_ONLY",records.size(),eligibleApproach.size(),low,invalid,Double.isFinite(min)?min:"UNKNOWN",Double.isFinite(max)?max:"UNKNOWN");
        }
        // Audit once per direction, not once per provisional component. All
        // restricted views and separation probes share this charged cache.
        int auditCount=0;
        final boolean rearm=gls&&PleaseFixSettings.glsRearmActive();
        // pleaseFix3 §48.2: the previous tick's first record of a contact may have been omitted by
        // the cap. Only then may an impact-size record without a linear approach (the impulse has
        // already been applied) ask for the re-arm proof; GLS still has to prove separation,
        // closing and the two-tick certificate.
        final boolean lateFirstRecord=rearm&&PleaseFixSettings.capOmissionActive()&&capOmission.omitted(tick-1,tick);
        final Set<Contact> rearmApproach;
        if(lateFirstRecord){rearmApproach=new HashSet<>(eligibleApproach);rearmApproach.addAll(records);}
        else rearmApproach=eligibleApproach;
        for(var cluster:clusters)if(needsAudit(cluster,history,eligibleApproach,rearmApproach,settings,fullPairArmed,now,gls,rearm))auditCount++;
        int budget=SableContactRegions.RUNTIME_MAX_UNIQUE_CELLS_PER_SIDE/Math.max(1,auditCount);
        var accepted=new ArrayList<Part>();var admitted=new HashSet<Contact>();boolean restingOnly=true;
        for(var cluster:clusters){
            var routes=cluster.routes;
            boolean audit=needsAudit(cluster,history,eligibleApproach,rearmApproach,settings,fullPairArmed,now,gls,rearm);
            SableContactRegions.Prepared prepared=null;TargetDirections auditDirections=null;
            var auditRecords=new ArrayList<Contact>();
            if(audit){
                for(var r:routes)if(r.track==null||r.track.ambiguousTick!=now) auditRecords.addAll(r.records);
                if(!auditRecords.isEmpty()){
                    auditDirections=TargetDirections.forEvent(pair,auditRecords,pre,tick,true);
                    prepared=SableContactRegions.prepare(server,pair.dimension(),pair,auditRecords,auditDirections,budget);
                }
            }
            var fresh=new ArrayList<Route>();
            for(var r:routes){
                if(r.track!=null)continue;
                var face=prepared==null?null:surface(pair,r.records,prepared.auditBatch(),spatialWork);
                // New same-direction region needs actual bilateral disconnection
                // from old, still valid shapes. Unknown is never a new track.
                boolean independent=true;String notIndependent=null;
                for(var old:r.prior){
                    // Same short-circuit order and budget charges as the original single condition.
                    if(face==null)notIndependent="NO_CURRENT_SURFACE";
                    else if(old.surface==null)notIndependent="PRIOR_SURFACE_MISSING";
                    else if(!prepared.revalidateSpatial(old.surface,budget))notIndependent="PRIOR_SURFACE_REVALIDATE_FAILED";
                    else if(!prepared.disconnected(old.surface,face,budget,spatialWork))notIndependent="NOT_DISCONNECTED_FROM_PRIOR";
                    if(notIndependent!=null){independent=false;break;}
                }
                if(!independent){
                    anyUnknown=true;verdict.accept("NEW_REGION_"+notIndependent+(r.prior.size()>1?"_MULTI_PRIOR":""));
                    if(r.prior.size()==1&&r.prior.getFirst().ambiguousTick!=now){
                        var old=r.prior.getFirst();var route=used.get(old);
                        if(route==null&&history.touch(old,now,false)){
                            r.track=old;r.withhold=true;used.put(old,r);
                        }else if(route!=null&&routes.contains(route)){
                            route.records.addAll(r.records);route.samples.addAll(r.samples);route.withhold=true;r.unknown=true;
                        }else{r.unknown=true;old.ambiguousTick=now;history.unknown(old,now);}
                    }else{r.unknown=true;for(var old:r.prior){old.ambiguousTick=now;history.unknown(old,now);}}
                    continue;
                }
                // Merge raw fragments unless actual bilateral shapes prove
                // disconnection. This preserves wide, sparsely sampled patches.
                var joins=new ArrayList<Route>();
                for(var other:fresh){
                    var previousFace=surface(pair,other.records,prepared.auditBatch(),spatialWork);
                    if(face==null||previousFace==null||!prepared.disconnected(previousFace,face,budget,spatialWork))joins.add(other);
                }
                if(joins.isEmpty())fresh.add(r);
                else{
                    var merge=joins.getFirst();merge.records.addAll(r.records);merge.samples.addAll(r.samples);r.unknown=true;
                    for(int i=1;i<joins.size();i++){var other=joins.get(i);merge.records.addAll(other.records);merge.samples.addAll(other.samples);other.unknown=true;fresh.remove(other);}
                }
            }
            if(spatialWork.exhausted())return incomplete(history,now,records,"INDEPENDENCE_WORK_EXHAUSTED");
            for(var r:fresh){
                r.track=history.newTrack(cluster.direction,now,fullPairArmed);
                if(r.track==null)return incomplete(history,now,records,"REGION_TRACK_CAPACITY");
            }
            var eligible=new ArrayList<Contact>();var tracks=new ArrayList<DirectionalContactRegions.Track>();
            var coverage=new LinkedHashMap<Contact,Long>();
            for(var r:routes){
                var track=r.track;
                if(r.unknown||track==null||track.ambiguousTick==now){
                    verdict.accept(track!=null&&track.ambiguousTick==now?"REGION_AMBIGUOUS_THIS_TICK":r.unknown?"FRAGMENT_MERGED_OR_UNRESOLVED":"NO_REGION_TRACK");
                    anyUnknown|=track==null&&!r.unknown||track!=null&&track.ambiguousTick==now;restingOnly=false;continue;}
                // Preserve the previous certificate before updating the current footprint.
                // Only an immediately preceding two-sample gap, a matching bilateral
                // witness and a revalidated old shape can avoid repeating a PRE gap test.
                var reentry=new HashSet<Contact>();
                if(prepared!=null&&!fullPairArmed&&recentRegionalGap(track,now)&&!r.withhold){
                    for(int i=0;i<r.records.size();i++){
                        var c=r.records.get(i);
                        if(!eligibleApproach.contains(c))continue;
                        if(!spatialWork.charge(track.surface.pairs().size()+1))return incomplete(history,now,records,"REARM_WORK_EXHAUSTED");
                        if(rearmedWitness(track,now,r.samples.get(i)))reentry.add(c);
                    }
                    if(!reentry.isEmpty()&&!prepared.revalidateSpatial(track.surface,budget))reentry.clear();
                }
                var probe=DcrtSpatialFootprint.Probe.of(r.samples);
                if(prepared!=null){track.surface=surface(pair,r.records,prepared.auditBatch(),spatialWork);track.probe=probe;}
                else if(track.surface==null){track.probe=probe;}
                // Keep the old pose together with its verified surface; do
                // not replace only the pose using unaudited sliding samples.
                if(!track.observed||track.phase!=DirectionalContactRegions.Phase.ACTIVE_SPENT&&track.phase!=DirectionalContactRegions.Phase.OBSERVED_UNSPENT)restingOnly=false;
                var approaching=r.records.stream().filter(eligibleApproach::contains).toList();
                // rootFix3-fix: Region/Episode eligibility (ARMED, consumed latch, 0.25 re-arm) is the
                // legacy contract in every mode; the new proof only replaces the PRE separation test.
                boolean eligibleTrack=history.eligible(track,true,fullPairArmed);
                boolean velocityCandidate=!approaching.isEmpty()&&settings.candidate(peakOf(approaching))>=1;
                // pleaseFix GLS: impact-size records without a linear velocity approach may still be
                // proved by the geometric lookback (which then also supplies the approach).
                List<Contact> lookbackCandidates=List.of();
                if(!velocityCandidate&&gls&&!r.withhold&&prepared!=null&&eligibleTrack)
                    lookbackCandidates=r.records.stream().filter(c->!eligibleApproach.contains(c)&&settings.candidate(c.rawImpactScalar())>=1).toList();
                // pleaseFix2 §47.2: a region that is not eligible (spent or only observed in contact)
                // may be re-armed ONLY by a two-tick GLS separation of a velocity-approaching,
                // impact-size record's own witness pair after the region's last credit.
                List<Contact> rearmCandidates=List.of();
                if(!eligibleTrack&&rearm&&!fullPairArmed&&!r.withhold&&prepared!=null&&track.pendingTick<0&&lookback!=null&&!lookback.isEmpty())
                    rearmCandidates=r.records.stream().filter(c->rearmApproach.contains(c)&&settings.candidate(c.rawImpactScalar())>=1).toList();
                boolean candidate=!r.withhold&&prepared!=null&&(eligibleTrack&&(velocityCandidate||!lookbackCandidates.isEmpty())||!rearmCandidates.isEmpty());
                if(!candidate){
                    boolean impactF=r.records.stream().anyMatch(c->settings.candidate(c.rawImpactScalar())>=1);
                    verdict.accept(regionVerdict(r.withhold,prepared!=null,eligibleTrack,track,!approaching.isEmpty(),impactF));
                    if(diag&&prepared==null)try{RogTrace.reject("REGION_NO_AUDIT",noAuditCause(audit,track,history,fullPairArmed,now,!approaching.isEmpty(),
                            settings.candidate(peakOf(approaching))>=1)+(approaching.isEmpty()?"|NOT_APPROACHING":"|APPROACHING")+(impactF?"|IMPACT_F":"|LOW_F"));}
                        catch(RuntimeException diagnosticOnly){RogTrace.reject("DIAGNOSTIC_FAULT","REGION_NO_AUDIT");}
                }
                List<Contact> proved=List.of();boolean retryable=false;
                if(candidate){
                    restingOnly=false;
                    var proofRecords=velocityCandidate?approaching:lookbackCandidates;
                    var proof=!eligibleTrack?rearmRecords(pair,rearmCandidates,pre,proofs,prepared,lookback,track.lastCredit,track.id,lateFirstRecord)
                            :fullPairArmed&&velocityCandidate?new GapProof(approaching,false)
                            :continuous!=null?provedContinuousRecords(pair,proofRecords,pre,proofs,prepared,continuous,reentry,track.id,lookback,track.lastCredit)
                            :provedRecords(pair,proofRecords,pre,proofs,prepared,reentry,track.id,lookback,track.lastCredit);
                    proved=proof.records;retryable=proof.retryable;
                    boolean provedBelowQ=!proved.isEmpty()&&settings.candidate(peakOf(proved))<1;
                    if(settings.candidate(peakOf(proved))<1)proved=List.of();
                    verdict.accept(!proved.isEmpty()?(fullPairArmed?"CANDIDATE_FULL_PAIR_ARMED":!eligibleTrack?"CANDIDATE_GLS_REARM_PROVED":"CANDIDATE_PROVED")
                            :provedBelowQ?"CANDIDATE_PROVED_BELOW_Q":"CANDIDATE_PRE_GAP_UNPROVED"+(retryable?"_RETRYABLE":""));
                    if(!proved.isEmpty()){
                        eligible.addAll(proved);tracks.add(track);
                        for(var c:proved)coverage.put(c,track.id);
                        // The extra records are only candidate geometry anchors. They
                        // cannot enter direct targets, peak F, approach, or motion axes.
                        var groupsForRegion=new HashSet<CoverageKey>();
                        for(var c:proved){var k=CoverageKey.of(c);if(k!=null)groupsForRegion.add(k);}
                        for(var c:r.records){var k=CoverageKey.of(c);if(k!=null&&groupsForRegion.contains(k))coverage.putIfAbsent(c,track.id);}
                    }
                    if(!proved.isEmpty()?RogTrace.eventSlot(Stage.R05,"DCRT_APPROACH"):RogTrace.periodic(Stage.R05,"DCRT_APPROACH_REJECTED"))RogTrace.detail(Stage.R05,proved.isEmpty()?"DCRT_APPROACH_REJECTED":"DCRT_APPROACH","region={} positiveGap={} fullPairArmed={} recentRegionalGapWitnesses={} directStatus={} eligibleRecords={} observedRecords={} budgetPerSide={}",track.id,!proved.isEmpty(),fullPairArmed,reentry.size(),prepared.direct.status(),proved.size(),r.records.size(),budget);
                }
                // Only a proved but not yet sealed candidate may retry. A
                // fresh unspent region may also get a later independent proof.
                history.observed(track,!proved.isEmpty()||retryable);
            }
            if(!eligible.isEmpty()){
                var normal=NativeEffectDirection.verify(pair,eligible,pre);
                boolean unchanged=!prepared.extraReads()&&eligible.equals(auditRecords)&&coverage.size()==eligible.size()&&tracks.size()==1;
                var td=unchanged?auditDirections:TargetDirections.forEvent(pair,eligible,pre,tick,true);
                var selected=unchanged?prepared:prepared.restrict(server,pair,eligible,td,budget,coverage);
                if(RogTrace.evidenceSlot(Stage.R05,"DCRT_COVERAGE_CANDIDATES"))RogTrace.detail(Stage.R05,"DCRT_COVERAGE_CANDIDATES","observed={} authorization={} coverageCandidates={} geometryOnly={} regions={} policy=AUTH_PEAK_ONLY_LEGACY_PATCH_PROOF",auditRecords.size(),eligible.size(),coverage.size(),Math.max(0,coverage.size()-eligible.size()),tracks.size());
                var audited=selected.direct;
                if(!audited.verified())audited=selected.exact();
                boolean directionVerified=normal.owners().size()==2;
                boolean independentEvidence=eligible.stream().allMatch(c->proofs.get(NormalKey.of(c))!=null&&proofs.get(NormalKey.of(c)).owners().size()==2);
                var authority=new ImpactAuthority(independentEvidence,eligible.stream().anyMatch(c->settings.candidate(c.rawImpactScalar())>=1),audited.verified(),directionVerified,false,false);
                boolean directOnly=StabilizerSettings.current().solomonAuthority()&&authority.allows(ImpactAuthority.Feature.DIRECT_DAMAGE)&&!directionVerified;
                if(audited.verified()&&(directionVerified||directOnly)){
                    for(var track:tracks){
                        var region=routes.stream().filter(r->r.track==track).findFirst().orElseThrow();
                        var own=region.records.stream().filter(eligible::contains).toList();
                        // A multi-track union cannot become another track's local clearance footprint.
                        track.footprint=tracks.size()==1&&directionVerified?footprint(pair,own,normal,selected.direct):null;
                    }
                    accepted.add(new Part(new Candidate(List.copyOf(tracks),List.copyOf(eligible),normal,directionVerified?NativeApproachEvidence.earliestClosing(pair,pre,normal,tick):Double.NaN),td,selected,audited));admitted.addAll(eligible);
                    verdict.accept(directOnly?"SOLOMON_DIRECT_ONLY":"ACCEPTED");
                }else verdict.accept(!audited.verified()?"ACCEPT_TARGET_AUDIT_UNVERIFIED_"+selected.direct.status():"ACCEPT_UNION_NORMAL_UNVERIFIED_"+normal.reason());
            }
        }
        if(spatialWork.exhausted())return incomplete(history,now,records,"AUDIT_WORK_EXHAUSTED");
        // IPC: an ambiguous region withholds only itself (its tracks are already
        // UNKNOWN). Independently proved regions of the same Pair stay eligible.
        int beforeAmbiguityFilter=accepted.size();
        if(accepted.removeIf(p->p.candidate.tracks.stream().anyMatch(t->t.ambiguousTick==now))){
            for(int i=accepted.size();i<beforeAmbiguityFilter;i++)verdict.accept("ACCEPTED_THEN_AMBIGUOUS_WITHHELD");
            anyUnknown=true;admitted.clear();for(var p:accepted)admitted.addAll(p.candidate.records);
            if(RogTrace.periodic(Stage.R05,"DCRT_AMBIGUOUS_REGION_WITHHELD"))RogTrace.detail(Stage.R05,"DCRT_AMBIGUOUS_REGION_WITHHELD","remainingRegions={} policy=REGION_ONLY",accepted.size());
        }
        requestUnobservedGaps(history,now,requestLocalGap);
        int excluded=0;double excludedPeak=0;for(var c:records)if(!admitted.contains(c)){excluded++;excludedPeak=Math.max(excludedPeak,c.rawImpactScalar());}
        if(!accepted.isEmpty()&&RogTrace.eventSlot(Stage.R05,"DCRT_EXCLUDED_SUPPORT"))RogTrace.detail(Stage.R05,"DCRT_EXCLUDED_SUPPORT","observedRegions={} approvedRegions={} excludedRecords={} excludedPeak={} unknown={}",groups.size(),accepted.size(),excluded,excludedPeak,anyUnknown);
        var result=new DcrtContactBatch(accepted,restingOnly&&!anyUnknown,groups.size(),excluded,anyUnknown?excluded:0,excludedPeak);
        result.verdicts=java.util.Collections.unmodifiableMap(verdicts);
        return result;
    }
    /** rootFix3-fix §8.4: the real reason a route got no shape audit (diagnostic only).
     * {@code clusterAudit}: the cluster as a whole requested an audit. */
    static String noAuditCause(boolean clusterAudit,DirectionalContactRegions.Track track,DirectionalContactRegions history,
                               boolean fullPairArmed,long now,boolean approaching,boolean approachingImpactQ){
        if(clusterAudit)return "CLUSTER_AUDIT_RECORDS_EMPTY_ALL_ROUTES_AMBIGUOUS";
        if(track==null)return "NO_TRACK";
        if(track.ambiguousTick==now)return "TRACK_AMBIGUOUS_THIS_TICK";
        if(!history.eligible(track,true,fullPairArmed))return "TRACK_NOT_ELIGIBLE_"+track.phase+(track.consumed?"_CONSUMED":"")+(track.retry?"_RETRY":"")+(track.pendingTick>=0?"_PENDING":"");
        if(!approaching)return "NO_APPROACHING_RECORD";
        if(!approachingImpactQ)return "APPROACHING_BELOW_Q";
        return "OTHER";
    }
    /** rootFix3-fix §8.4: why a witness matched several prior regions. Diagnostic only. */
    private static void noteRouteAmbiguity(Pair pair,List<DirectionalContactRegions.Track> possible,List<String> why,
                                           Contact record,DirectionalContactRegions.Direction direction){
        try{
            int spatial=0,stale=0;for(var w:why)if(w.equals("STALE_FOOTPRINT"))stale++;else spatial++;
            RogTrace.reject("ROUTE_AMBIGUOUS","CANDIDATES_"+Math.min(possible.size(),9)+(possible.size()>9?"+":"")+"|SPATIAL_"+spatial+"|STALE_"+stale);
            if(RogTrace.periodic(Stage.R05,"ROUTE_AMBIGUOUS_DETAIL")){
                var j=new StringJoiner(",","[","]");
                for(int k=0;k<possible.size();k++){var t=possible.get(k);
                    j.add("{region="+t.id+" match="+why.get(k)+" phase="+t.phase+" consumed="+t.consumed+" lastSeen="+t.lastSeen+" lastGap="+t.lastGap
                            +" anchorA="+t.anchor.a()+" anchorB="+t.anchor.b()+" surface="+(t.surface!=null)+" probe="+(t.probe!=null)+"}");}
                RogTrace.detail(Stage.R05,"ROUTE_AMBIGUOUS_DETAIL","pair={} candidates={} directionA={} directionB={} recordF={} recordTick={} pointA={} pointB={} regions={} stateAfter=ALL_UNKNOWN_THIS_TICK authority=NONE",
                        pair,possible.size(),direction.a(),direction.b(),record.rawImpactScalar(),record.serverTick(),
                        SableConsumerTargets.candidate(record,true),SableConsumerTargets.candidate(record,false),j);
            }
        }catch(RuntimeException diagnosticOnly){RogTrace.reject("DIAGNOSTIC_FAULT","ROUTE_AMBIGUOUS");}
    }
    /** rootFix-rogFix: the first failing term of the candidate conjunction, in source
     * order, plus whether the region was approaching and carried impact-size F. */
    static String regionVerdict(boolean withhold,boolean audited,boolean eligible,DirectionalContactRegions.Track track,
                                boolean approaching,boolean impactF){
        String why;
        if(withhold)why="WITHHELD_SAME_DIRECTION_UNPROVEN";
        else if(!audited)why="NO_SHAPE_AUDIT";
        else if(!eligible)why="NOT_ELIGIBLE_"+(track==null?"NO_TRACK":track.phase+(track.consumed?"_CONSUMED":"")+(track.retry?"_RETRY":"")+(track.pendingTick>=0?"_PENDING":""));
        else if(!approaching)why="NOT_APPROACHING";
        else why="APPROACH_BELOW_Q";
        if(!why.equals("NOT_APPROACHING")&&!why.equals("APPROACH_BELOW_Q"))why+=approaching?"|APPROACHING":"|NOT_APPROACHING";
        return why+(impactF?"|IMPACT_F":"|LOW_F");
    }
    /** A different region's ambiguity cannot refute a fresh geometric gap.
     * Ambiguous tracks themselves remain UNKNOWN; the request supplies no authority. */
    static void requestUnobservedGaps(DirectionalContactRegions history,long now,
                                      Consumer<DirectionalContactRegions.Track> request){
        for(var track:history.tracks())if(track.lastSeen!=now&&track.ambiguousTick!=now&&track.pendingTick<0)
            request.accept(track);
    }
    private static boolean recentRegionalGap(DirectionalContactRegions.Track track,long now){
        return track.phase==DirectionalContactRegions.Phase.ARMED&&track.pendingTick<0&&track.ambiguousTick!=now
                &&track.gaps>=2&&track.lastGap==now-1&&track.surface!=null&&track.surface.valid()&&!track.surface.pairs().isEmpty();
    }
    static boolean rearmedWitness(DirectionalContactRegions.Track track,long now,DcrtSpatialFootprint.Sample sample){
        return sample!=null&&recentRegionalGap(track,now)&&track.surface.touches(sample);
    }
    /** Legacy records do not prove substep identity. Keep the old conservative
     * patch group key; never merge scalar/pose groups on temporal guesses. */
    record CoverageKey(long poll,ContactBatchStamp stamp,int a,int b,OwnerFrame fa,OwnerFrame fb,double scalar){
        static CoverageKey of(Contact c){
            if(c==null||c.pollId()<=0||!c.runtimeStamp().known()||!SableConsumerTargets.sourceRecordValid(c))return null;
            return new CoverageKey(c.pollId(),c.runtimeStamp(),c.idA(),c.idB(),c.frameA(),c.frameB(),c.rawImpactScalar());
        }
    }
    private static boolean needsAudit(Cluster cluster,DirectionalContactRegions history,Set<Contact> approaching,Set<Contact> rearmApproach,Settings settings,boolean fullPairArmed,long now,boolean gls,boolean rearm){
        for(var r:cluster.routes){
            if(r.track==null)return true; // first observation, including support
            if(r.track.ambiguousTick==now)continue;
            boolean eligible=history.eligible(r.track,true,fullPairArmed);
            // pleaseFix GLS: an eligible region with impact-size F may prove a geometric
            // approach that the linear velocity gate missed (rotation, slow approach).
            if(eligible&&r.records.stream().anyMatch(c->(gls||approaching.contains(c))&&settings.candidate(c.rawImpactScalar())>=1))return true;
            // pleaseFix2 §47.2: a spent/observed region is audited only for a velocity-approaching
            // impact-size record (a resting heavy contact is never audited for re-arm every tick).
            if(!eligible&&rearm&&!fullPairArmed&&r.track.pendingTick<0&&r.records.stream().anyMatch(c->rearmApproach.contains(c)&&settings.candidate(c.rawImpactScalar())>=1))return true;
        }
        return false;
    }
    private static String describeTracks(List<DirectionalContactRegions.Track> ts){
        var j=new StringJoiner(",","[","]");
        for(var t:ts)j.add("{region="+t.id+" phase="+t.phase+" consumed="+t.consumed+" lastSeen="+t.lastSeen+" lastCredit="+t.lastCredit+"}");
        return j.toString();
    }
    private static DcrtSpatialFootprint.Surface surface(Pair pair,List<Contact> records,OwnerResolver.NativeAuditBatch batch,DcrtSpatialFootprint.Work work){
        var a=new LinkedHashSet<DcrtSpatialFootprint.Face>();var b=new LinkedHashSet<DcrtSpatialFootprint.Face>();
        var pairs=new LinkedHashSet<DcrtSpatialFootprint.FacePair>();
        for(var c:records){
            var fa=sourceFaces(pair,c,true,batch,work);var fb=sourceFaces(pair,c,false,batch,work);
            if(fa==null||fb==null)return null;
            a.addAll(fa);b.addAll(fb);
            if(a.size()>MAX_FOOTPRINT||b.size()>MAX_FOOTPRINT)return null;
            for(var x:fa)for(var y:fb){if(!work.charge(1))return null;pairs.add(new DcrtSpatialFootprint.FacePair(x,y));if(pairs.size()>MAX_FOOTPRINT)return null;}
        }
        var result=new DcrtSpatialFootprint.Surface(List.copyOf(a),List.copyOf(b),List.copyOf(pairs));return result.valid()?result:null;
    }
    private static List<DcrtSpatialFootprint.Face> sourceFaces(Pair pair,Contact c,boolean onA,OwnerResolver.NativeAuditBatch batch,DcrtSpatialFootprint.Work work){
        String owner=(onA?pair.a():pair.b()).stableKey();int source=SableConsumerTargets.sourceSide(owner,c,pair.dimension());
        if(source==0)return null;
        var axes=ContactFeatureResolver.axes(c,source==1);var ws=witnesses(owner,c,source==1,batch);
        if(axes.isEmpty()||ws==null||ws.isEmpty())return null;
        var point=SableConsumerTargets.candidate(c,source==1);var out=new LinkedHashSet<DcrtSpatialFootprint.Face>();
        for(var axis:axes)for(var witness:ws){
            if(!batch.targetFace(owner,witness.pos,point,axis))continue;
            int i=axis.x()!=0?0:axis.y()!=0?1:2;int sign=axis.x()+axis.y()+axis.z();
            for(var box:witness.boxes){if(!work.charge(1))return null;var face=DcrtSpatialFootprint.Face.of(witness.target,witness.pos,box,i,sign);if(face.contains(point,new Vec(0,0,0),SableConsumerTargets.EPSILON))out.add(face);if(out.size()>MAX_FOOTPRINT)return null;}
        }
        return out.isEmpty()?null:List.copyOf(out);
    }
    private static double peakOf(List<Contact> records){return records.stream().mapToDouble(Contact::rawImpactScalar).max().orElse(0);}

    enum GapStatus { PROVED, AMBIGUOUS_TARGET, NO_POSITIVE_GAP, INVALID_POSE, INVALID_CAPTURE, SUPPORT_CONTACT, APPROACH_UNPROVED, AUDIT_BUDGET_EXHAUSTED }
    /** Independent evidence belongs to a single original native record. The
     * complete-input gate is applied before this method, never bypassed here. */
    private record GapProof(List<Contact> records,boolean retryable) {}
    /** EXPERIMENTAL: identical to {@link #provedRecords} (capture, normal, pose and witness
     * prechecks in the same order with the same reads; the regional two-gap certificate
     * PRIOR_REGIONAL_GAP stays a shared proof) except that the fixed 1/32 single-instant
     * gap is replaced by the continuous temporal certificate of the very same record. */
    private static GapProof provedContinuousRecords(Pair pair,List<Contact> records,List<CollisionFrame.Snapshot> pre,
                    Map<NormalKey,NativeEffectDirection.Result> normals,SableContactRegions.Prepared prepared,
                    RootFix3Evaluator.Report continuous,Set<Contact> reentry,long region,
                    List<CollisionFrame.Snapshot> lookback,long lastCredit) {
        final boolean diag=RogTrace.rejectEnabled();
        if(prepared.direct.trace().failure()!=SableContactRegions.AuditFailure.NONE
                &&prepared.direct.trace().failure()!=SableContactRegions.AuditFailure.NO_VERIFIED_REGION){
            if(diag)RogTrace.reject("PRE_GAP","CPP|AUDIT_UNPROVED:"+prepared.direct.trace().failure());
            return new GapProof(List.of(),true);
        }
        var first=NativeApproachEvidence.earliest(pair,pre,records.getFirst().serverTick());
        if(first==null){if(diag)RogTrace.reject("PRE_GAP","CPP|PRE_FRAME_MISSING");return new GapProof(List.of(),false);}
        var verified=new ArrayList<Contact>();boolean retryable=false;
        for(var c:records) {
            var normal=normals.get(NormalKey.of(c));
            var detail=preGap(pair,c,first,normal,prepared.auditBatch(),reentry.contains(c),lookback,lastCredit);
            var status=detail.status();
            if(status==GapStatus.INVALID_CAPTURE||status==GapStatus.INVALID_POSE||status==GapStatus.AUDIT_BUDGET_EXHAUSTED){
                if(diag)RogTrace.reject("PRE_GAP","CPP|"+status+":"+detail.cause());
                return new GapProof(List.of(),status==GapStatus.AUDIT_BUDGET_EXHAUSTED);
            }
            if(status==GapStatus.AMBIGUOUS_TARGET){retryable=true;if(diag)RogTrace.reject("PRE_GAP","CPP|AMBIGUOUS_TARGET:"+detail.cause());continue;}
            boolean prior="PRIOR_REGIONAL_GAP".equals(detail.cause());
            boolean lookbackProved=detail.lookback()!=null&&detail.lookback().proved();
            boolean proved=prior||lookbackProved||continuous.permits(c);
            if(proved){
                double closing=NativeApproachEvidence.earliestClosing(pair,pre,normal,c.serverTick());
                if(!NativeApproachEvidence.regionApproach(closing)&&!geometricApproach(pair,c,normal,prepared.auditBatch(),lookback,lastCredit,detail)){if(diag)RogTrace.reject("PRE_GAP","CPP|SUPPORT_CONTACT");continue;}
                verified.add(c);
            }else if(diag)RogTrace.reject("PRE_GAP","CPP|"+continuous.reasonFor(c)+"|legacy="+detail.cause());
        }
        return new GapProof(List.copyOf(verified),retryable);
    }
    private static GapProof provedRecords(Pair pair,List<Contact> records,List<CollisionFrame.Snapshot> pre,
                          Map<NormalKey,NativeEffectDirection.Result> normals,SableContactRegions.Prepared prepared,Set<Contact> reentry,long region,
                          List<CollisionFrame.Snapshot> lookback,long lastCredit){
        final boolean diag=RogTrace.rejectEnabled();
        if(prepared.direct.trace().failure()!=SableContactRegions.AuditFailure.NONE
                &&prepared.direct.trace().failure()!=SableContactRegions.AuditFailure.NO_VERIFIED_REGION){
            if(diag)RogTrace.reject("PRE_GAP","AUDIT_UNPROVED:"+prepared.direct.trace().failure());
            if(RogTrace.evidenceSlot(Stage.R05,"DCRT_WITNESS_PROOF"))RogTrace.detail(Stage.R05,"DCRT_WITNESS_PROOF","records={} eligible=0 reason=AUDIT_UNPROVED failure={}",records.size(),prepared.direct.trace().failure());
            return new GapProof(List.of(),true);
        }
        var first=NativeApproachEvidence.earliest(pair,pre,records.getFirst().serverTick());
        if(first==null){
            if(diag)RogTrace.reject("PRE_GAP","PRE_FRAME_MISSING");
            if(RogTrace.evidenceSlot(Stage.R05,"DCRT_WITNESS_PROOF"))RogTrace.detail(Stage.R05,"DCRT_WITNESS_PROOF","records={} eligible=0 reason=PRE_FRAME_MISSING",records.size());
            return new GapProof(List.of(),false);
        }
        var accepted=new ArrayList<Contact>();boolean retryable=false;
        var counts=RogTrace.stageEnabled(Stage.R05)?new EnumMap<GapStatus,Integer>(GapStatus.class):null;
        for(var record:records){
            var normal=normals.get(NormalKey.of(record));
            var detail=preGap(pair,record,first,normal,prepared.auditBatch(),reentry.contains(record),lookback,lastCredit);
            var status=detail.status();
            double closing=Double.NaN;
            if(status==GapStatus.PROVED){
                closing=NativeApproachEvidence.earliestClosing(pair,pre,normal,record.serverTick());
                // pleaseFix GLS: a geometric closing of the same witness pair is approach evidence
                // equivalent to the linear velocity gate (same 0.15 threshold).
                if(!NativeApproachEvidence.regionApproach(closing)&&!geometricApproach(pair,record,normal,prepared.auditBatch(),lookback,lastCredit,detail))
                    status=Double.isFinite(closing)?GapStatus.SUPPORT_CONTACT:GapStatus.APPROACH_UNPROVED;
            }
            if(diag&&status!=GapStatus.PROVED)try{
                // earliestClosing is pure; recomputed here only for the diagnostic line.
                if(!Double.isFinite(closing))closing=NativeApproachEvidence.earliestClosing(pair,pre,normal,record.serverTick());
                boolean approachingNow=NativeApproachEvidence.regionApproach(closing);
                RogTrace.reject("PRE_GAP",status+":"+detail.cause()+(approachingNow?":APPROACHING":""));
                if(RogTrace.evidenceSlot(Stage.R05,"PRE_GAP_DETAIL"))RogTrace.detail(Stage.R05,"PRE_GAP_DETAIL",
                        "region={} status={} cause={} minA={} maxB={} gap={} requiredGap>{} gapBucket={} witnessesA={} witnessesB={} closing={} closingThreshold={} F={} recordTick={} preEpoch={} preTick={} sameCapture={} priorRegionalGap={} capSaturated={} gls={} authority=NONE",
                        region,status,detail.cause(),detail.minA(),detail.maxB(),detail.gap(),RealFixBoundsEvidence.APPROACH_DELTA,gapBucket(detail.gap()),
                        detail.witnessesA(),detail.witnessesB(),closing,NativeApproachEvidence.minClosingSpeed(),record.rawImpactScalar(),record.serverTick(),
                        first.epoch(),first.serverTick(),!record.runtimeStamp().known()||record.runtimeStamp().sameCapture(first.runtimeStamp()),
                        reentry.contains(record),record.capSaturated(),detail.lookback()==null?"NOT_RUN":detail.lookback().brief());
            }catch(RuntimeException diagnosticOnly){RogTrace.reject("DIAGNOSTIC_FAULT","PRE_GAP_DETAIL");}
            // Invalid capture/pose affects temporal completeness, not just the
            // material identity of one record. Fail the whole region closed.
            if(status==GapStatus.INVALID_CAPTURE||status==GapStatus.INVALID_POSE||status==GapStatus.AUDIT_BUDGET_EXHAUSTED){
                if(counts!=null)RogTrace.countOnly(Stage.R05,"DCRT_WITNESS_"+status.name());
                if(RogTrace.evidenceSlot(Stage.R05,"DCRT_WITNESS_PROOF"))RogTrace.detail(Stage.R05,"DCRT_WITNESS_PROOF","records={} eligible=0 reason={}",records.size(),status);
                return new GapProof(List.of(),status==GapStatus.AUDIT_BUDGET_EXHAUSTED);
            }
            retryable|=status==GapStatus.AMBIGUOUS_TARGET;
            if(status==GapStatus.PROVED)accepted.add(record);
            if(counts!=null){counts.merge(status,1,Integer::sum);RogTrace.countOnly(Stage.R05,"DCRT_WITNESS_"+status.name());}
        }
        if(counts!=null&&RogTrace.evidenceSlot(Stage.R05,"DCRT_WITNESS_PROOF"))RogTrace.detail(Stage.R05,"DCRT_WITNESS_PROOF","records={} eligible={} outcomes={}",records.size(),accepted.size(),counts);
        return new GapProof(List.copyOf(accepted),retryable);
    }
    /** pleaseFix2 (IDS 1.0.17 §47.2): re-arm proof for a region that is not eligible. The same
     * capture, normal, PRE pose and witness prechecks as {@link #provedRecords} (via preGap, whose
     * single-instant gap is deliberately NOT accepted here), the existing 0.15 linear approach, and
     * a two-tick GLS separation of the record's own witness pair strictly after the region's last
     * credit. Invalid capture/pose fails the whole region closed, as in provedRecords. */
    private static GapProof rearmRecords(Pair pair,List<Contact> records,List<CollisionFrame.Snapshot> pre,
                                         Map<NormalKey,NativeEffectDirection.Result> normals,SableContactRegions.Prepared prepared,
                                         List<CollisionFrame.Snapshot> lookback,long lastCredit,long region,boolean lateFirstRecord){
        final boolean diag=RogTrace.rejectEnabled();
        if(records.isEmpty()||lookback==null||lookback.isEmpty())return new GapProof(List.of(),false);
        if(prepared.direct.trace().failure()!=SableContactRegions.AuditFailure.NONE
                &&prepared.direct.trace().failure()!=SableContactRegions.AuditFailure.NO_VERIFIED_REGION){
            if(diag)RogTrace.reject("GLS_REARM","AUDIT_UNPROVED:"+prepared.direct.trace().failure());
            return new GapProof(List.of(),true);
        }
        var first=NativeApproachEvidence.earliest(pair,pre,records.getFirst().serverTick());
        if(first==null){if(diag)RogTrace.reject("GLS_REARM","PRE_FRAME_MISSING");return new GapProof(List.of(),false);}
        var accepted=new ArrayList<Contact>();boolean retryable=false;
        for(var record:records){
            var normal=normals.get(NormalKey.of(record));
            var detail=preGap(pair,record,first,normal,prepared.auditBatch(),false);
            var status=detail.status();
            if(status==GapStatus.INVALID_CAPTURE||status==GapStatus.INVALID_POSE||status==GapStatus.AUDIT_BUDGET_EXHAUSTED){
                if(diag)RogTrace.reject("GLS_REARM",status+":"+detail.cause());
                return new GapProof(List.of(),status==GapStatus.AUDIT_BUDGET_EXHAUSTED);
            }
            if(status==GapStatus.AMBIGUOUS_TARGET){retryable=true;if(diag)RogTrace.reject("GLS_REARM","AMBIGUOUS_TARGET:"+detail.cause());continue;}
            // §48.2: a late first record (previous record omitted by the cap) has already received its
            // impulse; its approach is the GLS geometric closing below, never its force.
            if(!lateFirstRecord&&!NativeApproachEvidence.regionApproach(NativeApproachEvidence.earliestClosing(pair,pre,normal,record.serverTick()))){
                if(diag)RogTrace.reject("GLS_REARM","NOT_APPROACHING");continue;}
            int sa=SableConsumerTargets.sourceSide(pair.a().stableKey(),record,pair.dimension());
            int sb=SableConsumerTargets.sourceSide(pair.b().stableKey(),record,pair.dimension());
            List<Witness> a,b;
            try{a=witnesses(pair.a().stableKey(),record,sa==1,prepared.auditBatch());b=witnesses(pair.b().stableKey(),record,sb==1,prepared.auditBatch());}
            catch(RuntimeException invalid){if(diag)RogTrace.reject("GLS_REARM","WITNESS_EXCEPTION");continue;}
            if(a==null||b==null||a.isEmpty()||b.isEmpty()){if(diag)RogTrace.reject("GLS_REARM","NO_WITNESS");continue;}
            var gls=lookbackProof(pair,record,normal,a,b,lookback,lastCredit,true);
            if(diag)RogTrace.reject("GLS_REARM",gls.status()+":"+gls.reason());
            if(gls.proved()){
                accepted.add(record);
                if(RogTrace.evidenceSlot(Stage.R05,"PLEASEFIX_GLS_REARM"))RogTrace.detail(Stage.R05,"PLEASEFIX_GLS_REARM",
                        "pair={} region={} lastCredit={} {} F={} authority=GEOMETRIC_LOOKBACK_REARM",pair,region,lastCredit,gls.brief(),record.rawImpactScalar());
            }else if(RogTrace.periodic(Stage.R05,"PLEASEFIX_GLS_REARM_REJECTED"))RogTrace.detail(Stage.R05,"PLEASEFIX_GLS_REARM_REJECTED",
                    "pair={} region={} lastCredit={} {} F={} authority=NONE",pair,region,lastCredit,gls.brief(),record.rawImpactScalar());
        }
        return new GapProof(List.copyOf(accepted),retryable);
    }
    /** rootFix-rogFix: the PRE gap decision plus the measured values behind it. */
    record GapDetail(GapStatus status,String cause,double minA,double maxB,int witnessesA,int witnessesB,
                     GeometricLookbackSeparation.Proof lookback){
        GapDetail(GapStatus status,String cause,double minA,double maxB,int witnessesA,int witnessesB){
            this(status,cause,minA,maxB,witnessesA,witnessesB,null);
        }
        double gap(){return minA-maxB;}
        static GapDetail of(GapStatus status,String cause){return new GapDetail(status,cause,Double.NaN,Double.NaN,-1,-1);}
    }
    static String gapBucket(double gap){
        if(!Double.isFinite(gap))return "UNMEASURED";
        if(gap<-0.25)return "DEEP_OVERLAP_LT_-0.25";
        if(gap<0)return "OVERLAP_-0.25_TO_0";
        if(gap<=RealFixBoundsEvidence.APPROACH_DELTA)return "TOUCH_0_TO_1/32";
        if(gap<0.25)return "GAP_1/32_TO_0.25";
        return "GAP_GE_0.25";
    }
    /** Same checks, order and block reads as the former preGapStatus; only the cause is added. */
    private static GapDetail preGap(Pair pair,Contact record,CollisionFrame.Snapshot first,
                          NativeEffectDirection.Result normal,OwnerResolver.NativeAuditBatch batch,boolean priorGap){
        return preGap(pair,record,first,normal,batch,priorGap,null,-1);
    }
    private static GapDetail preGap(Pair pair,Contact record,CollisionFrame.Snapshot first,
                          NativeEffectDirection.Result normal,OwnerResolver.NativeAuditBatch batch,boolean priorGap,
                          List<CollisionFrame.Snapshot> lookback,long lastCredit){
        int sa=SableConsumerTargets.sourceSide(pair.a().stableKey(),record,pair.dimension());
        int sb=SableConsumerTargets.sourceSide(pair.b().stableKey(),record,pair.dimension());
        if(sa==0)return GapDetail.of(GapStatus.INVALID_CAPTURE,"SOURCE_SIDE_A_UNRESOLVED");
        if(sb==0)return GapDetail.of(GapStatus.INVALID_CAPTURE,"SOURCE_SIDE_B_UNRESOLVED");
        if(sa==sb)return GapDetail.of(GapStatus.INVALID_CAPTURE,"SOURCE_SIDES_IDENTICAL");
        if(record.runtimeStamp().known()&&!record.runtimeStamp().sameCapture(first.runtimeStamp()))return GapDetail.of(GapStatus.INVALID_CAPTURE,"RECORD_PRE_CAPTURE_MISMATCH");
        if(normal==null||normal.owners().size()!=2)return GapDetail.of(GapStatus.INVALID_POSE,"NORMAL_UNVERIFIED");
        var pa=BilateralContactSurface.prePose(record,sa==1,first);var pb=BilateralContactSurface.prePose(record,sb==1,first);
        if(pa==null)return GapDetail.of(GapStatus.INVALID_POSE,"PRE_POSE_A_UNAVAILABLE");
        if(pb==null)return GapDetail.of(GapStatus.INVALID_POSE,"PRE_POSE_B_UNAVAILABLE");
        try{
            Vec inward=pa.toWorldNormal(normal.forOwner(pair.a().stableKey()).inward());
            var a=witnesses(pair.a().stableKey(),record,sa==1,batch);
            var b=witnesses(pair.b().stableKey(),record,sb==1,batch);
            if(a==null)return GapDetail.of(GapStatus.AUDIT_BUDGET_EXHAUSTED,"WITNESS_A_UNCACHED_OR_UNREADABLE");
            if(b==null)return GapDetail.of(GapStatus.AUDIT_BUDGET_EXHAUSTED,"WITNESS_B_UNCACHED_OR_UNREADABLE");
            if(a.isEmpty())return new GapDetail(GapStatus.AMBIGUOUS_TARGET,"NO_WITNESS_BLOCK_A",Double.NaN,Double.NaN,0,b.size());
            if(b.isEmpty())return new GapDetail(GapStatus.AMBIGUOUS_TARGET,"NO_WITNESS_BLOCK_B",Double.NaN,Double.NaN,a.size(),0);
            // A recent independent endpoint certificate replaces only the gap,
            // never capture, pose, current R2 witness or signed approach validation.
            if(priorGap)return new GapDetail(GapStatus.PROVED,"PRIOR_REGIONAL_GAP",Double.NaN,Double.NaN,a.size(),b.size());
            // A seam can prove approach without choosing one of its candidates.
            // Payment still requires the separate direct/exact target audit.
            double minA=Double.POSITIVE_INFINITY,maxB=Double.NEGATIVE_INFINITY;
            for(var w:a)minA=Math.min(minA,projection(w.boxes,w.pos,pa,inward,true));
            for(var w:b)maxB=Math.max(maxB,projection(w.boxes,w.pos,pb,inward,false));
            if(!Double.isFinite(minA)||!Double.isFinite(maxB))return new GapDetail(GapStatus.INVALID_POSE,"PROJECTION_NONFINITE",minA,maxB,a.size(),b.size());
            boolean positive=positiveCandidateGap(minA,maxB);
            if(!positive&&StabilizerSettings.current().solomonAuthority()&&StabilizerSettings.current().satGeometryActive()
                    &&record.runtimeStamp().sameCapture(first.runtimeStamp())&&shapeUnchanged(pair.dimension(),a,b,first.shapeRevision())
                    &&candidateSectionsUnchanged(record,first.shapeRevision())){
                if(PleaseFixSettings.normalSeparationActive()){
                    // §48.1: the fallback may only find a better NORMAL axis (rotated face), never a
                    // tangential one; the linear approach below is unchanged.
                    double normalGap=normalAxisGap(a,b,pa,pb,normal.forOwner(pair.a().stableKey()).inward());
                    if(Double.isFinite(normalGap)&&normalGap>RealFixBoundsEvidence.APPROACH_DELTA){
                        if(RogTrace.evidenceSlot(Stage.R05,"SOLOMON_SAT_GAP"))RogTrace.detail(Stage.R05,"SOLOMON_SAT_GAP","pair={} projection={} separationLowerBound={} threshold={} axis=NORMAL_30 authority=GEOMETRIC_SEPARATION_ONLY",pair,minA-maxB,normalGap,RealFixBoundsEvidence.APPROACH_DELTA);
                        return new GapDetail(GapStatus.PROVED,"NORMAL_AXIS_SEPARATION_1_32",minA,maxB,a.size(),b.size());
                    }
                }else{
                var aa=orientedBoxes(a,pa);var bb=orientedBoxes(b,pb);
                if(aa!=null&&bb!=null){
                    var sat=ContactGeometryProof.testSeparatingAxes(aa,bb);
                    if(positiveSatGap(sat)){
                        if(RogTrace.evidenceSlot(Stage.R05,"SOLOMON_SAT_GAP"))RogTrace.detail(Stage.R05,"SOLOMON_SAT_GAP","pair={} projection={} separationLowerBound={} threshold={} authority=GEOMETRIC_SEPARATION_ONLY",pair,minA-maxB,sat.bound(),RealFixBoundsEvidence.APPROACH_DELTA);
                        return new GapDetail(GapStatus.PROVED,"SAT_SEPARATION_1_32",minA,maxB,a.size(),b.size());
                    }
                }
                }
            }
            if(!positive&&lookback!=null&&!lookback.isEmpty()){
                // pleaseFix GLS: the same witness pair, the actual PRE poses of the record tick and
                // K prior ticks. Replaces only this single-instant gap test.
                var gls=lookbackProof(pair,record,normal,a,b,lookback,lastCredit);
                if(RogTrace.rejectEnabled())RogTrace.reject("GLS",gls.status()+":"+gls.reason());
                if(gls.proved()){
                    if(RogTrace.evidenceSlot(Stage.R05,"PLEASEFIX_GLS_PROVED"))RogTrace.detail(Stage.R05,"PLEASEFIX_GLS_PROVED","pair={} {} preGap={} authority=GEOMETRIC_LOOKBACK_SEPARATION",pair,gls.brief(),minA-maxB);
                    return new GapDetail(GapStatus.PROVED,"GLS_LOOKBACK",minA,maxB,a.size(),b.size(),gls);
                }
                return new GapDetail(GapStatus.NO_POSITIVE_GAP,(minA-maxB<0?"OVERLAP_AT_PRE":"WITHIN_1_32_AT_PRE")+"|GLS_"+gls.reason(),minA,maxB,a.size(),b.size(),gls);
            }
            return new GapDetail(positive?GapStatus.PROVED:GapStatus.NO_POSITIVE_GAP,
                    positive?"POSITIVE_GAP":minA-maxB<0?"OVERLAP_AT_PRE":"WITHIN_1_32_AT_PRE",minA,maxB,a.size(),b.size());
        }catch(RuntimeException invalid){return GapDetail.of(GapStatus.INVALID_POSE,"EXCEPTION_"+invalid.getClass().getSimpleName());}
    }
    /** pleaseFix GLS approach evidence for a record whose separation is already proved: the
     * lookback proof of the gap step when present, else a fresh lookback of the same witness pair. */
    private static boolean geometricApproach(Pair pair,Contact record,NativeEffectDirection.Result normal,OwnerResolver.NativeAuditBatch batch,
                                             List<CollisionFrame.Snapshot> lookback,long lastCredit,GapDetail detail){
        if(detail!=null&&detail.lookback()!=null)return detail.lookback().proved();
        if(lookback==null||lookback.isEmpty()||"PRIOR_REGIONAL_GAP".equals(detail==null?null:detail.cause()))return false;
        int sa=SableConsumerTargets.sourceSide(pair.a().stableKey(),record,pair.dimension());
        int sb=SableConsumerTargets.sourceSide(pair.b().stableKey(),record,pair.dimension());
        if(sa==0||sb==0||sa==sb||normal==null||normal.owners().size()!=2)return false;
        try{
            var a=witnesses(pair.a().stableKey(),record,sa==1,batch);var b=witnesses(pair.b().stableKey(),record,sb==1,batch);
            if(a==null||b==null||a.isEmpty()||b.isEmpty())return false;
            var gls=lookbackProof(pair,record,normal,a,b,lookback,lastCredit);
            if(RogTrace.rejectEnabled())RogTrace.reject("GLS_APPROACH",gls.status()+":"+gls.reason());
            return gls.proved();
        }catch(RuntimeException invalid){return false;}
    }
    /** pleaseFix GLS: measured gap series of ONE record's witness pair over the lookback window.
     * An unusable instant (clock, container, capture identity, pose) is recorded as shape-invalid,
     * which truncates older history and makes a current-tick instant UNKNOWN. */
    static GeometricLookbackSeparation.Proof lookbackProof(Pair pair,Contact record,NativeEffectDirection.Result normal,
                                                           List<Witness> a,List<Witness> b,List<CollisionFrame.Snapshot> lookback,long lastCredit){
        return lookbackProof(pair,record,normal,a,b,lookback,lastCredit,false);
    }
    static GeometricLookbackSeparation.Proof lookbackProof(Pair pair,Contact record,NativeEffectDirection.Result normal,
                                                           List<Witness> a,List<Witness> b,List<CollisionFrame.Snapshot> lookback,long lastCredit,boolean rearm){
        int sa=SableConsumerTargets.sourceSide(pair.a().stableKey(),record,pair.dimension());
        int sb=SableConsumerTargets.sourceSide(pair.b().stableKey(),record,pair.dimension());
        Vec inward=normal==null||normal.owners().size()!=2?null:normal.forOwner(pair.a().stableKey()).inward();
        if(sa==0||sb==0||sa==sb||inward==null)return GeometricLookbackSeparation.evaluate(List.of(),record.serverTick(),lastCredit,NativeApproachEvidence.minClosingSpeed());
        var stats=StabilizerSettings.current().satGeometryActive()?new GeometryStats():null;
        var instants=new ArrayList<GeometricLookbackSeparation.Instant>();
        for(var snap:lookback){
            if(snap==null||snap.phase()!=CollisionFrame.Phase.PRE_SOLVER||!pair.dimension().equals(snap.dimension())||snap.serverTick()>record.serverTick())continue;
            boolean current=snap.serverTick()==record.serverTick();
            var clock=snap.clock();
            boolean usable=clock.valid()&&snap.containerAvailable()&&snap.shapeRevision()>=0;
            if(usable&&record.runtimeStamp().known()&&(!snap.runtimeStamp().known()
                    ||record.runtimeStamp().serverIdentity()!=snap.runtimeStamp().serverIdentity()
                    ||record.runtimeStamp().levelIdentity()!=snap.runtimeStamp().levelIdentity()
                    ||current&&!record.runtimeStamp().sameCapture(snap.runtimeStamp())))usable=false;
            Pose pa=null,pb=null;
            if(usable){pa=BilateralContactSurface.prePose(record,sa==1,snap);pb=BilateralContactSurface.prePose(record,sb==1,snap);usable=pa!=null&&pb!=null;}
            if(!usable){instants.add(new GeometricLookbackSeparation.Instant(snap.serverTick(),clock.valid()?clock.index():-1,Double.NaN,Double.NaN,false));continue;}
            // pleaseFix3 §48.1: an approach is a closing ALONG the contact normal. A tangential
            // separation (SAT on any axis) is how sliding onto the next block looks; never authority.
            double gap=PleaseFixSettings.normalSeparationActive()?normalAxisGap(a,b,pa,pb,inward):instantGap(a,b,pa,pb,inward,stats);
            boolean valid=shapeUnchanged(pair.dimension(),a,b,snap.shapeRevision())&&candidateSectionsUnchanged(record,snap.shapeRevision());
            instants.add(new GeometricLookbackSeparation.Instant(snap.serverTick(),clock.index(),clock.withinTickSeconds(),gap,valid));
        }
        final var omission=capOmission;final long recordTick=record.serverTick();
        java.util.function.LongPredicate omitted=PleaseFixSettings.capOmissionActive()?t->omission.omitted(t,recordTick):GeometricLookbackSeparation.NO_OMISSION;
        return rearm?GeometricLookbackSeparation.evaluateRearm(instants,recordTick,lastCredit,NativeApproachEvidence.minClosingSpeed(),omitted)
                :GeometricLookbackSeparation.evaluate(instants,recordTick,lastCredit,NativeApproachEvidence.minClosingSpeed(),omitted);
    }
    /** rootFix3: read-only, same-witness temporal geometry. All collision boxes
     * are audited ONCE from the live owner and transformed against each PRE pose.
     * This cannot claim historical shapes across a mutation epoch. */
    static RootFix3Probe continuousProbe(Pair pair,Contact record,List<CollisionFrame.Snapshot> history,
                                        OwnerResolver.NativeAuditBatch batch) {
        return continuousProbe(pair,record,history,batch,null);
    }
    /** stabilizerFix (IDS 1.0.13 §43.6) geometry counters. {@code null} = legacy projection only. */
    static final class GeometryStats {
        long projected,satTests,satRaised,satSeparatedOnly,satUnknown,satNoAxis,satCacheHits;
        private record SatKey(List<Witness> a,List<Witness> b,Pose pa,Pose pb){}
        private final Map<SatKey,ContactGeometryProof.Result> cache=new LinkedHashMap<>();
        private long tick=Long.MIN_VALUE;
        void begin(long now){if(tick!=now){cache.clear();tick=now;}}
        void clear(){cache.clear();tick=Long.MIN_VALUE;projected=satTests=satRaised=satSeparatedOnly=satUnknown=satNoAxis=satCacheHits=0;}
        ContactGeometryProof.Result sat(List<Witness> a,List<Witness> b,Pose pa,Pose pb){
            var key=new SatKey(List.copyOf(a),List.copyOf(b),pa,pb);
            var prior=cache.get(key);if(prior!=null){satCacheHits++;return prior;}
            var aa=orientedBoxes(a,pa);var bb=orientedBoxes(b,pb);
            if(aa==null||bb==null)return null;
            var result=ContactGeometryProof.testSeparatingAxes(aa,bb);satTests++;
            if(cache.size()<128)cache.put(key,result);
            return result;
        }
        String brief(){return "projected="+projected+" satTests="+satTests+" satRaisedGap="+satRaised+" satOnlySeparation="+satSeparatedOnly
                +" satNoSeparatingAxis="+satNoAxis+" satUnknown="+satUnknown+" satCacheHits="+satCacheHits;}
    }
    /** SAT refinement band: above it every threshold already sees separation (the legacy 0.25
     * re-arm distance). A work bound only; SAT can only RAISE a sound lower bound. */
    static final double SAT_REFINE_BELOW=0.25;
    /** Projected gap, refined by the composite 15-axis SAT proof when {@code stats!=null}. */
    /** pleaseFix3 (IDS 1.0.18 §48.1): separation of the witness sets ALONG the contact normal.
     * Candidate axes are the Native normal itself and every box face axis of either side within
     * the 30° region tolerance of it ({@link DirectionalContactRegions#ENTER_COS}); a rotated face
     * may separate better than the exact Native normal. Each candidate is the union projection
     * gap {@code min_A - max_B} (sound on that axis). A face axis far from the normal - the only
     * axis that separates a block sliding onto the next block of the surface it rubs - is never
     * used. Never larger than a SAT bound; equal to {@link #projectedGap} for an axis-aligned pair. */
    static double normalAxisGap(List<Witness> a,List<Witness> b,Pose pa,Pose pb,Vec inwardLocalA){
        Vec n=pa.toWorldNormal(inwardLocalA).unit();
        var axes=new ArrayList<Vec>(7);axes.add(n);
        for(var pose:new Pose[]{pa,pb})for(var local:new Vec[]{new Vec(1,0,0),new Vec(0,1,0),new Vec(0,0,1)}){
            Vec u=pose.toWorldVector(local).unit();double c=u.dot(n);
            if(Math.abs(c)>=DirectionalContactRegions.ENTER_COS-1e-12)axes.add(c<0?u.times(-1):u);
        }
        double best=Double.NEGATIVE_INFINITY;
        for(var axis:axes){
            double minA=Double.POSITIVE_INFINITY,maxB=Double.NEGATIVE_INFINITY;
            for(var w:a)minA=Math.min(minA,projection(w.boxes,w.pos,pa,axis,true));
            for(var w:b)maxB=Math.max(maxB,projection(w.boxes,w.pos,pb,axis,false));
            double gap=minA-maxB;
            if(!Double.isFinite(gap))return Double.NaN;
            best=Math.max(best,gap);
        }
        return best;
    }
    static double instantGap(List<Witness> a,List<Witness> b,Pose pa,Pose pb,Vec inward,GeometryStats stats){
        double projected=projectedGap(a,b,pa,pb,inward);
        if(stats==null)return projected;
        stats.projected++;
        if(!Double.isFinite(projected)||projected>=SAT_REFINE_BELOW)return projected;
        var sat=stats.sat(a,b,pa,pb);
        if(sat==null){stats.satUnknown++;return projected;}
        switch(sat.status()){
            case UNKNOWN -> stats.satUnknown++;
            case NO_SEPARATING_AXIS -> stats.satNoAxis++;
            case SEPARATED -> {if(sat.bound()>projected){stats.satRaised++;if(projected<=0)stats.satSeparatedOnly++;}}
        }
        return ContactGeometryProof.refinedGap(projected,sat);
    }
    private static List<ContactGeometryProof.OrientedBox> orientedBoxes(List<Witness> side,Pose pose){
        var out=new ArrayList<ContactGeometryProof.OrientedBox>();
        for(var w:side)for(var box:w.boxes()){
            if(out.size()>=ContactGeometryProof.MAX_COMPONENTS_PER_SIDE)return null;
            out.add(ContactGeometryProof.OrientedBox.of(new Vec(w.pos().getX()+box.minX,w.pos().getY()+box.minY,w.pos().getZ()+box.minZ),
                    new Vec(w.pos().getX()+box.maxX,w.pos().getY()+box.maxY,w.pos().getZ()+box.maxZ),pose));
        }
        return out;
    }
    static RootFix3Probe continuousProbe(Pair pair,Contact record,List<CollisionFrame.Snapshot> history,
                                        OwnerResolver.NativeAuditBatch batch,GeometryStats geometry) {
        if(pair==null||record==null||history==null||history.size()<2||batch==null)
            return RootFix3Probe.invalid("NO_NATIVE_OR_PRE");
        var n=NativeEffectDirection.verify(pair,List.of(record));
        if(n.owners().size()!=2)return RootFix3Probe.invalid("NORMAL_"+n.reason());
        int sa=SableConsumerTargets.sourceSide(pair.a().stableKey(),record,pair.dimension());
        int sb=SableConsumerTargets.sourceSide(pair.b().stableKey(),record,pair.dimension());
        if(sa==0||sb==0||sa==sb)return RootFix3Probe.invalid("OWNER_SIDE_INVALID");
        try {
            var a=witnesses(pair.a().stableKey(),record,sa==1,batch);
            var b=witnesses(pair.b().stableKey(),record,sb==1,batch);
            if(a==null||b==null||a.isEmpty()||b.isEmpty())return RootFix3Probe.invalid("SAME_WITNESS_SHAPE_UNPROVED");
            var ids=new ArrayList<String>();
            for(var w:a)ids.add("A:"+w.target());
            for(var w:b)ids.add("B:"+w.target());
            ids.sort(String::compareTo);
            // Native local axes are stable under rotations. Multiple distinct
            // actual blocks/regions get independent, fingerprinted token keys.
            String key=String.join("|",ids)+"|"+ContactFeatureResolver.axes(record,sa==1)
                    +"|"+ContactFeatureResolver.axes(record,sb==1);
            var region=new RootFix3Continuity.Key(pair,key);
            var observations=new ArrayList<RootFix3Continuity.Sample>();
            Vec inward=n.forOwner(pair.a().stableKey()).inward();
            Vec ca=SableConsumerTargets.candidate(record,sa==1);
            Vec cb=SableConsumerTargets.candidate(record,sb==1);
            CollisionFrame.Snapshot prior=null;
            for(var snap:history) {
                if(snap==null||snap.phase()!=CollisionFrame.Phase.PRE_SOLVER||
                        !pair.dimension().equals(snap.dimension()))continue;
                boolean current=snap.serverTick()==record.serverTick();
                var clock=snap.clock();
                // rootFix3-fix: an unusable OLDER instant truncates the history before it;
                // only an unusable instant of the record's own tick invalidates the probe.
                String problem=null;
                if(!clock.valid() || !snap.containerAvailable() ||snap.shapeRevision()<0)problem="PRE_CLOCK_OR_SHAPE_UNKNOWN";
                else if(record.runtimeStamp().known()&&(!snap.runtimeStamp().known()
                        ||record.runtimeStamp().serverIdentity()!=snap.runtimeStamp().serverIdentity()
                        ||record.runtimeStamp().levelIdentity()!=snap.runtimeStamp().levelIdentity()
                        ||current&&!record.runtimeStamp().sameCapture(snap.runtimeStamp())))problem="SERVER_OR_LEVEL_CAPTURE_CHANGED";
                Pose pa=null,pb=null;CollisionFrame.Body ba=null,bb=null;
                if(problem==null){
                    pa=BilateralContactSurface.prePose(record,sa==1,snap);
                    pb=BilateralContactSurface.prePose(record,sb==1,snap);
                    if(pa==null||pb==null)problem="PRE_OWNER_POSE_INVALID";
                }
                if(problem==null)try{
                    ba=RootFix3Probe.body(snap,pair.a().stableKey());
                    bb=RootFix3Probe.body(snap,pair.b().stableKey());
                }catch(IllegalArgumentException missing){problem="PRE_OWNER_BODY_INVALID";}
                if(problem!=null){
                    if(current)return RootFix3Probe.invalid(problem);
                    observations.clear();prior=null;continue;
                }
                Vec world=pa.toWorldNormal(inward);
                double gap=instantGap(a,b,pa,pb,inward,geometry);
                double lin=RootFix3Probe.closing(ba,bb,world,ca,cb,false);
                double point=RootFix3Probe.closing(ba,bb,world,ca,cb,true);
                double motion=Double.NaN,angular=Double.NaN;
                if(prior!=null) {
                    double dt=RootFix3Probe.elapsed(prior,snap);
                    var oldA=RootFix3Probe.body(prior,pair.a().stableKey());
                    var oldB=RootFix3Probe.body(prior,pair.b().stableKey());
                    double la=RootFix3Probe.bestLinearResidual(oldA,ba,dt);
                    double lb=RootFix3Probe.bestLinearResidual(oldB,bb,dt);
                    double aa=RootFix3Probe.angularResidual(oldA,ba,dt);
                    double ab=RootFix3Probe.angularResidual(oldB,bb,dt);
                    motion=Math.max(la,lb);angular=Math.max(aa,ab);
                }
                observations.add(new RootFix3Continuity.Sample(snap.serverTick(),clock.index(),clock.count(),
                        snap.epoch(),snap.shapeRevision(),clock.secondsPerStep(),gap,lin,point,motion,angular,
                        RootFix3Continuity.Kind.PRE,shapeUnchanged(pair.dimension(),a,b,snap.shapeRevision())));
                prior=snap;
            }
            // End-of-tick instant: the effect-phase owner poses captured after the last
            // substep. No block can change inside the native step, so it shares the last
            // PRE's shape validity. Omitted (never guessed) when unavailable.
            if(prior!=null&&prior.serverTick()==record.serverTick()&&prior.clock().index()==prior.clock().count()-1){
                Pose ea=effectPose(record,sa==1),eb=effectPose(record,sb==1);
                if(ea!=null&&eb!=null){
                    double effectGap=instantGap(a,b,ea,eb,inward,geometry);
                    var last=observations.getLast();
                    if(Double.isFinite(effectGap))observations.add(new RootFix3Continuity.Sample(record.serverTick(),prior.clock().count(),prior.clock().count(),
                            prior.epoch(),prior.shapeRevision(),prior.clock().secondsPerStep(),effectGap,Double.NaN,Double.NaN,Double.NaN,Double.NaN,
                            RootFix3Continuity.Kind.EFFECT,last.shapeValid()));
                }
            }
            return new RootFix3Probe(region,observations,"GEOMETRY_OBSERVED");
        }catch(RuntimeException invalid){return RootFix3Probe.invalid("SHAPE_OR_POSE_EXCEPTION_"+invalid.getClass().getSimpleName());}
    }
    record Witness(Target target,BlockPos pos,List<AABB> boxes) {}
    /** rootFix3-fix: the same witness pair projected on A's inward normal at ONE instant's poses
     * (identical corner projection to the legacy single-instant PRE gap). A positive value is a
     * lower bound of the true distance of the witness boxes on any axis (separating-axis), so it
     * is a sound separation proof under rotation as well. */
    static double projectedGap(List<Witness> a,List<Witness> b,Pose pa,Pose pb,Vec inwardLocalA){
        Vec world=pa.toWorldNormal(inwardLocalA);
        double minA=Double.POSITIVE_INFINITY,maxB=Double.NEGATIVE_INFINITY;
        for(var w:a)minA=Math.min(minA,projection(w.boxes,w.pos,pa,world,true));
        for(var w:b)maxB=Math.max(maxB,projection(w.boxes,w.pos,pb,world,false));
        return minA-maxB;
    }
    private static final Pose EFFECT_WORLD=new Pose(new Vec(0,0,0),new Vec(0,0,0),new Vec(1,1,1),0,0,0,1);
    /** Effect-phase pose of one record side (World: fixed basis). Unit scale only, as prePose. */
    private static Pose effectPose(Contact record,boolean first){
        int id=first?record.idA():record.idB();
        if(id==-1)return EFFECT_WORLD;
        var f=first?record.frameA():record.frameB();
        if(f==null||f.pose()==null||!f.pose().valid())return null;
        var sc=f.pose().scale();
        if(Math.abs(sc.x()-1)>1e-9||Math.abs(sc.y()-1)>1e-9||Math.abs(sc.z()-1)>1e-9)return null;
        return f.pose();
    }
    /** rootFix3-fix: no witness section changed after this instant (checked against the current shapes). */
    private static boolean shapeUnchanged(String dimension,List<Witness> a,List<Witness> b,long revision){
        for(var w:a)if(RootFix3ShapeRevision.changedSince(dimension,w.pos.getX(),w.pos.getY(),w.pos.getZ(),revision))return false;
        for(var w:b)if(RootFix3ShapeRevision.changedSince(dimension,w.pos.getX(),w.pos.getY(),w.pos.getZ(),revision))return false;
        return true;
    }
    private static boolean candidateSectionsUnchanged(Contact record,long revision){
        for(boolean side:new boolean[]{true,false}){
            var point=SableConsumerTargets.candidate(record,side);if(point==null)return false;
            for(var pos:SableConsumerTargets.cells(point))if(RootFix3ShapeRevision.changedSince(record.dimension(),pos.getX(),pos.getY(),pos.getZ(),revision))return false;
        }
        return true;
    }
    static boolean positiveSatGap(ContactGeometryProof.Result sat){
        return sat!=null&&sat.separated()&&Double.isFinite(sat.bound())&&sat.bound()>RealFixBoundsEvidence.APPROACH_DELTA;
    }
    static boolean positiveCandidateGap(double minA,double maxB){
        double gap=minA-maxB;
        return Double.isFinite(minA)&&Double.isFinite(maxB)&&Double.isFinite(gap)&&gap>RealFixBoundsEvidence.APPROACH_DELTA;
    }
    private static List<Witness> witnesses(String owner,Contact record,boolean a,OwnerResolver.NativeAuditBatch batch){
        var point=SableConsumerTargets.candidate(record,a);var axes=ContactFeatureResolver.axes(record,a);
        if(point==null||axes.isEmpty())return List.of();
        var found=new ArrayList<Witness>();
        for(var pos:SableConsumerTargets.cells(point)){
            if(!batch.cached(owner,pos))return null;
            var checked=batch.inspectCell(owner,pos).result();
            if(!checked.verified()){
                if(!OwnerResolver.knownNoShape(checked))return null;
                continue;
            }
            if(!batch.contains(owner,pos,point,1e-6)||axes.stream().noneMatch(axis->batch.targetFace(owner,pos,point,axis)))continue;
            var k=checked.key();var target=new Target(owner,k.x()+","+k.y()+","+k.z(),k.fingerprint());
            var boxes=batch.boxes(owner,pos);if(boxes.isEmpty()||boxes.size()>MAX_GAP_BOXES)return null;
            found.add(new Witness(target,pos,boxes));
        }
        return List.copyOf(found);
    }
    private static double projection(List<AABB> boxes,BlockPos pos,Pose pose,Vec normal,boolean minimum){
        double value=minimum?Double.POSITIVE_INFINITY:Double.NEGATIVE_INFINITY;
        for(var box:boxes)for(int i=0;i<8;i++){
            var p=new Vec(pos.getX()+((i&1)==0?box.minX:box.maxX),pos.getY()+((i&2)==0?box.minY:box.maxY),pos.getZ()+((i&4)==0?box.minZ:box.maxZ));
            double d=pose.toWorldPoint(p).dot(normal);value=minimum?Math.min(value,d):Math.max(value,d);
        }
        return value;
    }
    /** Local rearm only for a bounded planar World footprint. The caller
     * must verify loaded, unchanged full collision cubes and whole-Plot gap.
     * No absence-of-record or outward-speed rearm. */
    private static DirectionalContactRegions.WorldFootprint footprint(Pair pair,List<Contact> records,NativeEffectDirection.Result normal,SableContactRegions.Result direct){
        String owner=pair.a().stableKey().startsWith("WORLD:")?pair.a().stableKey():pair.b().stableKey().startsWith("WORLD:")?pair.b().stableKey():null;
        if(owner==null)return null;
        Vec n=normal.forOwner(owner).inward();if(n==null)return null;
        Vec axis=cardinal(n);if(axis==null)return null;
        var targets=new LinkedHashSet<Target>();
        boolean onA=owner.equals(pair.a().stableKey());
        for(var r:direct.regions()){
            var t=onA?r.a():r.b();if(t!=null)targets.add(t);
            if(targets.size()>MAX_FOOTPRINT)return null;
        }
        if(targets.isEmpty()||(onA?direct.reservedA():direct.reservedB())!=0)return null;
        double plane=Double.NaN;
        for(var c:records){int side=SableConsumerTargets.sourceSide(owner,c,pair.dimension());if(side==0)return null;var p=SableConsumerTargets.candidate(c,side==1);if(p==null)return null;
            double d=p.dot(axis);if(!Double.isFinite(d)||Double.isFinite(plane)&&Math.abs(d-plane)>SableConsumerTargets.EPSILON)return null;plane=d;}
        for(var t:targets){var q=t.localBlock().split(",");if(q.length!=3)return null;
            try{int x=Integer.parseInt(q[0]),y=Integer.parseInt(q[1]),z=Integer.parseInt(q[2]);double near=new Vec(x,y,z).dot(axis)+Math.min(0,axis.x())+Math.min(0,axis.y())+Math.min(0,axis.z());if(Math.abs(near-plane)>SableConsumerTargets.EPSILON)return null;}
            catch(NumberFormatException bad){return null;}}
        return new DirectionalContactRegions.WorldFootprint(owner,axis,plane,List.copyOf(targets));
    }
    private static Vec cardinal(Vec n){
        double[] c={n.x(),n.y(),n.z()};int i=0;for(int j=1;j<3;j++)if(Math.abs(c[j])>Math.abs(c[i]))i=j;
        if(Math.abs(c[i])<1-1e-8)return null;double v=Math.copySign(1,c[i]);return new Vec(i==0?v:0,i==1?v:0,i==2?v:0);
    }
    private static boolean footprintStillCompatible(DirectionalContactRegions.Track track,Pair pair,List<Contact> records){
        var f=track.footprint;if(f==null)return true;
        for(var c:records){int side=SableConsumerTargets.sourceSide(f.owner(),c,pair.dimension());if(side==0)return false;var p=SableConsumerTargets.candidate(c,side==1);if(p==null||Math.abs(p.dot(f.inward())-f.plane())>SableConsumerTargets.EPSILON)return false;}
        return true;
    }
    static boolean positiveWorldGap(DirectionalContactRegions.WorldFootprint f,RealFixBoundsEvidence.Box plot){
        if(f==null||plot==null)return false;Vec n=f.inward();
        double max=(n.x()>=0?plot.maxX():plot.minX())*n.x()+(n.y()>=0?plot.maxY():plot.minY())*n.y()+(n.z()>=0?plot.maxZ():plot.minZ())*n.z();
        return f.plane()-SableConsumerTargets.EPSILON-max>=RealFixBoundsEvidence.SEPARATION_THRESHOLD;
    }
    private record CellKey(String owner,String block){
        static CellKey of(Target t){return new CellKey(t.ownerKey(),t.localBlock());}
    }
    private static void addIdentity(Map<CellKey,Target> identities,Set<CellKey> conflicts,Target target){
        if(target==null)return;
        var key=CellKey.of(target);var prior=identities.putIfAbsent(key,target);
        if(prior!=null&&!prior.equals(target))conflicts.add(key);
    }
    private static boolean conflict(Set<CellKey> conflicts,Target target){return target!=null&&conflicts.contains(CellKey.of(target));}
    private static List<Target> canonicalGroup(List<Target> group,Map<CellKey,Target> identities){
        return group.stream().map(t->identities.getOrDefault(CellKey.of(t),t)).distinct()
                .sorted(Comparator.comparing(Target::ownerKey).thenComparing(Target::localBlock).thenComparing(Target::fingerprint)).toList();
    }
    private static void mergeSources(Map<Contact,List<Target>> into,Map<Contact,List<Target>> from){
        from.forEach((k,v)->into.merge(k,v,(a,b)->{var out=new LinkedHashSet<Target>(a);out.addAll(b);return List.copyOf(out);}));
    }
    /** One pair/generation, one payable identity per cell. A patch that overlaps a
     * direct seed may supply only material evidence, never a second patch seed.
     * Conflicting identities/models are reserved, not redistributed. */
    static SableContactRegions.Result combine(List<SableContactRegions.Result> input){
        if(input.isEmpty())return SableContactRegions.skippedDuplicate();
        var raw=new LinkedHashSet<ContactCreditLedger.Region>();
        var aa=new HashSet<Target>();var ab=new HashSet<Target>();
        var ga=new ArrayList<List<Target>>();var gb=new ArrayList<List<Target>>();
        var sa=new HashMap<Contact,List<Target>>();var sb=new HashMap<Contact,List<Target>>();
        var identities=new HashMap<CellKey,Target>();var conflicts=new HashSet<CellKey>();
        int ca=0,cb=0,ua=0,ub=0,rejected=0,processed=0;boolean complete=true;
        for(var r:input){
            raw.addAll(r.regions());aa.addAll(r.ambiguousA());ab.addAll(r.ambiguousB());ga.addAll(r.groupsA());gb.addAll(r.groupsB());
            mergeSources(sa,r.sourceGroupsA());mergeSources(sb,r.sourceGroupsB());
            ca+=r.checksA();cb+=r.checksB();ua+=r.unknownA();ub+=r.unknownB();rejected+=r.rejected();processed+=r.trace().processedRecords();complete&=r.status()==SableContactRegions.Status.PROVED;
        }
        for(var r:raw){addIdentity(identities,conflicts,r.a());addIdentity(identities,conflicts,r.b());for(var t:r.opposingCandidates())addIdentity(identities,conflicts,t);}
        for(var g:ga)for(var t:g)addIdentity(identities,conflicts,t);
        for(var g:gb)for(var t:g)addIdentity(identities,conflicts,t);
        var regions=new LinkedHashSet<ContactCreditLedger.Region>();
        var models=new LinkedHashMap<Target,Set<ContactCreditLedger.Region>>();
        var direct=new HashSet<Target>();var patch=new HashSet<Target>();
        for(var r:raw){
            boolean badA=conflict(conflicts,r.a()),badB=conflict(conflicts,r.b());
            if(badA)ga.add(List.of(identities.get(CellKey.of(r.a()))));
            if(badB)gb.add(List.of(identities.get(CellKey.of(r.b()))));
            Target a=badA?null:r.a(),b=badB?null:r.b();
            if(a==null&&b==null)continue;
            var peers=badA||badB||r.opposingCandidates().stream().anyMatch(t->conflict(conflicts,t))?List.<Target>of():r.opposingCandidates();
            var clean=new ContactCreditLedger.Region(a,b,peers,r.ownerLocalPatch());
            if(r.ownerLocalPatch())models.computeIfAbsent(a!=null?a:b,k->new LinkedHashSet<>()).add(clean);
            else{regions.add(clean);if(a!=null)direct.add(a);if(b!=null)direct.add(b);}
        }
        int overlap=0,withheld=0;
        for(var entry:models.entrySet()){
            var target=entry.getKey();var set=entry.getValue();var r=set.iterator().next();
            if(direct.contains(target)){
                overlap++;
                // Exact/direct evidence is retained. Approximate peers contribute
                // only if they agree; incompatible models retain an unresolved share.
                regions.add(new ContactCreditLedger.Region(r.a(),r.b(),set.size()==1?r.opposingCandidates():List.of()));
            }else if(set.size()==1){regions.add(r);patch.add(target);}
            else{(r.a()!=null?ga:gb).add(List.of(target));withheld++;}
        }
        if(input.size()==1&&overlap==0&&withheld==0&&conflicts.isEmpty())return input.getFirst();
        var a=new HashSet<Target>();var b=new HashSet<Target>();
        for(var r:regions){if(r.a()!=null)a.add(r.a());if(r.b()!=null)b.add(r.b());}
        var groupsA=ga.stream().map(g->canonicalGroup(g,identities)).toList();
        var groupsB=gb.stream().map(g->canonicalGroup(g,identities)).toList();
        sa.replaceAll((k,v)->canonicalGroup(v,identities));sb.replaceAll((k,v)->canonicalGroup(v,identities));
        aa=new HashSet<>(canonicalGroup(new ArrayList<>(aa),identities));ab=new HashSet<>(canonicalGroup(new ArrayList<>(ab),identities));
        for(var g:groupsA)aa.addAll(g);for(var g:groupsB)ab.addAll(g);
        // A withheld patch is not confirmed just because another patch candidate
        // mentions it; existing source ambiguity remains part of the reservation.
        var confirmedA=new HashSet<>(a);confirmedA.removeAll(patch);var confirmedB=new HashSet<>(b);confirmedB.removeAll(patch);
        int ra=Math.addExact(ua,SableContactRegions.additionalReservation(groupsA,confirmedA));
        int rb=Math.addExact(ub,SableContactRegions.additionalReservation(groupsB,confirmedB));
        int cap=SableContactRegions.RUNTIME_MAX_UNIQUE_CELLS_PER_SIDE;
        boolean over=ca>cap||cb>cap||(long)a.size()+ra>ContactCreditLedger.MAX_TARGETS_PER_SIDE||(long)b.size()+rb>ContactCreditLedger.MAX_TARGETS_PER_SIDE||regions.size()>ContactCreditLedger.MAX_REGIONS;
        var status=over?SableContactRegions.Status.TOO_BROAD:regions.isEmpty()?SableContactRegions.Status.NO_VERIFIED_REGION:complete&&conflicts.isEmpty()&&withheld==0?SableContactRegions.Status.PROVED:SableContactRegions.Status.PARTIAL;
        var trace=new SableContactRegions.Trace(over?SableContactRegions.AuditFailure.REGION_LIMIT:SableContactRegions.AuditFailure.NONE,-1,processed,Math.max(0,cap-ca),Math.max(0,cap-cb),0,0,a.size(),b.size(),regions.size(),rejected,"DCRT_REGIONS="+input.size()+" duplicatePatch="+overlap+" withheldModel="+withheld+" identityConflict="+conflicts.size());
        if(RogTrace.sample(Stage.R04,"DCRT_CANONICAL_SEEDS"))RogTrace.detail(Stage.R04,"DCRT_CANONICAL_SEEDS","regions={} directPatchOverlap={} withheldModels={} identityConflicts={} reservedA={} reservedB={}",regions.size(),overlap,withheld,conflicts.size(),ra,rb);
        return new SableContactRegions.Result(over?List.of():List.copyOf(regions),status,ca,cb,rejected,a.isEmpty()?"UNVERIFIED":"R2_DCRT_REGION",b.isEmpty()?"UNVERIFIED":"R2_DCRT_REGION",trace,aa,ab,ua,ub,groupsA,groupsB,patch,sa,sb,ra,rb);
    }
}
