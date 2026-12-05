package com.physicaldestroydeform.collision;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * PDD IDS 1.0.5-A (§22-23) bounded, read-only game-credit policy.
 *
 * <p>This is deliberately not a physics engine and force is not an impulse or
 * energy. A caller must prove owner identity, target identity and approaching/
 * separated geometry independently. The caller runs this on the server thread.
 * No Minecraft/Sable mutable object crosses this boundary.</p>
 */
public final class GameImpactCredit {
    public static final int MAX_NODES_PER_SIDE = 32_768;
    public static final String POLICY_REVISION = "PDD-IDS-1.0.11/0.6.1-rootFix2-IPC-REGION-AUTHORIZATION";
    // User's 100^3 blocks * 4 mass-units/block * 10 m/s. This is a
    // GAME F index (mass * speed); without stopping time it is NOT Newtons.
    public static final double MAX_GAME_F = 100d * 100d * 100d * 4d * 10d;

    public record Settings(double forceEnter, double forceFloor, double forceGain,
                           double maxGroupQ, int separatedFrames, int maxEntries,
                           long maxIdleTicks, double risingRatio, int quietFrames) {
        /** Preserve existing callers and the 0.3.0 policy construction contract. */
        public Settings(double forceEnter,double forceFloor,double forceGain,
                        double maxGroupQ,int separatedFrames,int maxEntries,long maxIdleTicks) {
            this(forceEnter,forceFloor,forceGain,maxGroupQ,separatedFrames,
                    maxEntries,maxIdleTicks,1.8,2);
        }
        public Settings {
            if (!Double.isFinite(forceEnter) || forceEnter < 0 ||
                !Double.isFinite(forceFloor) || forceFloor < 0 ||
                !Double.isFinite(forceGain) || forceGain < 0 || forceGain > 1 ||
                !Double.isFinite(maxGroupQ) || maxGroupQ < 0 ||
                separatedFrames < 2 || maxEntries < 1 || maxIdleTicks < 1 ||
                !Double.isFinite(risingRatio) || risingRatio < 1 || quietFrames < 2)
                throw new IllegalArgumentException("invalid provisional credit settings");
        }
        /** A finite source F above the gameplay cap saturates; it does not reject.
         * This game-scale factor is provisional, not a calibrated SI force. */
        public static Settings provisional() { return new Settings(2, 2, 0.1, 0.1*(MAX_GAME_F-2), 2, 4096, 600); }
        /** Per-version developer defaults, operator-overridable after gameplay testing. */
        public static Settings fromSystemProperties() {
            Settings d=provisional();
            double floor=numeric("forceFloor",d.forceFloor());
            double gain=boundedGain("forceGain",d.forceGain());
            // When the operator changes k, the default Q envelope follows it.
            // An explicitly configured maxGroupQ remains an independent, smaller safety budget.
            double derivedCap=gain*Math.max(0,MAX_GAME_F-floor);
            return new Settings(
                numeric("forceEnter",d.forceEnter()),floor,
                gain,numeric("maxGroupQ",derivedCap),
                Math.max(2,whole("separatedFrames",d.separatedFrames())),
                whole("maxEntries",d.maxEntries()),
                positiveTicks("maxIdleTicks",d.maxIdleTicks()),
                Math.max(1,numeric("risingRatio",d.risingRatio())),
                Math.max(2,whole("quietFrames",d.quietFrames())));
        }
        private static double numeric(String name,double fallback) {
            String text=System.getProperty("pdd.realfix."+name);
            if(text==null)return fallback;
            try {double value=Double.parseDouble(text);
                if(!Double.isFinite(value)||value<0) return fallback;
                return value;
            } catch(NumberFormatException malformed) {return fallback;}
        }
        private static double boundedGain(String name,double fallback) {
            double value=numeric(name,fallback);
            return value<=1?value:fallback;
        }
        private static int whole(String name,int fallback) {
            double value=numeric(name,fallback);
            return value>=1&&value<=Integer.MAX_VALUE&&value==Math.rint(value)?(int)value:fallback;
        }
        private static long positiveTicks(String name,long fallback) {
            double value=numeric(name,fallback);
            return value>=1 && value<=Long.MAX_VALUE && value==Math.rint(value)
                    ? (long)value : fallback;
        }
        public double candidate(double peak) {
            if (!Double.isFinite(peak) || peak < forceEnter) return 0;
            return Math.min(maxGroupQ, forceGain * Math.max(0, Math.min(MAX_GAME_F,peak) - forceFloor));
        }
    }

    /** Ordering uses stable owner identity plus owner generation, not runtime ID. */
    public record Owner(String stableKey, long generation) implements Comparable<Owner> {
        public Owner {
            if (stableKey == null || stableKey.isBlank() || generation < 0)
                throw new IllegalArgumentException("invalid owner");
        }
        @Override public int compareTo(Owner other) {
            int compare = stableKey.compareTo(other.stableKey);
            return compare != 0 ? compare : Long.compare(generation, other.generation);
        }
    }
    public record Pair(String runId, String dimension, Owner a, Owner b) {
        public Pair {
            if (runId == null || runId.isBlank() || dimension == null || dimension.isBlank()
                    || a == null || b == null || a.equals(b) || a.compareTo(b) >= 0)
                throw new IllegalArgumentException("pair requires canonical distinct owners");
        }
        public static Pair canonical(String runId, String dimension, Owner first, Owner second) {
            Objects.requireNonNull(first); Objects.requireNonNull(second);
            return first.compareTo(second) < 0 ? new Pair(runId, dimension, first, second)
                    : new Pair(runId, dimension, second, first);
        }
    }
    /** A target is verified by a separate owner-local BlockState and geometry audit. */
    public record Target(String ownerKey, String localBlock, String fingerprint) {
        public Target {
            if (ownerKey == null || ownerKey.isBlank() || localBlock == null || localBlock.isBlank()
                    || fingerprint == null || fingerprint.isBlank())
                throw new IllegalArgumentException("unverified target identity");
        }
    }
    public record ObservedForce(int bodyA, int bodyB, double force, int ordinal) {
        public ObservedForce {
            if (bodyA < -1 || bodyB < -1 || (bodyA == -1 && bodyB == -1)
                    || !Double.isFinite(force) || force < 0 || ordinal < 0)
                throw new IllegalArgumentException("invalid native force observation");
        }
    }
    public enum Phase { UNINITIALIZED, ARMED, ACTIVE, COOLING, OBSERVATION_UNKNOWN }
    public enum Reason {
        SEPARATION_WARMUP, INITIAL_CONTACT_UNKNOWN, NOT_ARMED,
        UNKNOWN_SEPARATION, APPROACH_UNVERIFIED, TARGET_UNVERIFIED,
        BELOW_THRESHOLD, APPROVED, DUPLICATE_EPISODE, STALE_FRAME,
        INVALID_FORCE, STATE_CAPACITY_EXCEEDED
    }
    public record Allocation(double sideA, double sideB, double unused) {
        public Allocation {
            if (!Double.isFinite(sideA) || !Double.isFinite(sideB) ||
                !Double.isFinite(unused) || sideA < 0 || sideB < 0 || unused < 0)
                throw new IllegalArgumentException("invalid allocation");
        }
        public double total() { return sideA+sideB+unused; }
    }
    public record Decision(Phase phase, Reason reason, double peakForce,
                           double issuedQ, Allocation allocation,
                           long episode, long episodeGeneration, long authorizationTick,
                           long tick, String policyRevision) {
        public boolean credited() { return reason == Reason.APPROVED && issuedQ > 0; }
    }
    /**
     * Already-grouped pair/tick input. A null target means unverified side;
     * caller MUST NOT manufacture a block target from body ID alone.
     */
    public record Frame(Pair pair, long tick, List<ObservedForce> records,
                        boolean positivelySeparated, boolean verifiedApproach,
                        Target targetA, Target targetB, double aggregatedPeak,
                        boolean independentlyVerifiedReimpact) {
        /** Existing eight-field source API keeps reimpact disabled by default. */
        public Frame(Pair pair,long tick,List<ObservedForce> records,
                     boolean positivelySeparated,boolean verifiedApproach,
                     Target targetA,Target targetB,double aggregatedPeak){
            this(pair,tick,records,positivelySeparated,verifiedApproach,targetA,targetB,
                    aggregatedPeak,false);
        }
        public Frame(Pair pair, long tick, List<ObservedForce> records,
                     boolean positivelySeparated, boolean verifiedApproach,
                     Target targetA, Target targetB) {
            this(pair,tick,records,positivelySeparated,verifiedApproach,targetA,targetB,
                    GameImpactCredit.peak(records),false);
        }
        public Frame {
            if (!Double.isFinite(aggregatedPeak) || aggregatedPeak < 0)
                throw new IllegalArgumentException("invalid native force peak");
            Objects.requireNonNull(records);
            if (records.isEmpty() && aggregatedPeak != 0)
                throw new IllegalArgumentException("peak without records");
            if (aggregatedPeak + 1e-12 < GameImpactCredit.peak(records))
                throw new IllegalArgumentException("inconsistent peak");
            Objects.requireNonNull(pair);
            records = List.copyOf(Objects.requireNonNull(records));
            if (tick < 0) throw new IllegalArgumentException("negative tick");
            if (targetA != null && !targetA.ownerKey().equals(pair.a().stableKey()))
                throw new IllegalArgumentException("wrong A target owner");
            if (targetB != null && !targetB.ownerKey().equals(pair.b().stableKey()))
                throw new IllegalArgumentException("wrong B target owner");
            if (independentlyVerifiedReimpact && (!verifiedApproach || positivelySeparated))
                throw new IllegalArgumentException("reimpact needs independent pre-impact approach");
            if (positivelySeparated && !records.isEmpty())
                throw new IllegalArgumentException("contact and proven separation contradict");
        }
        public double forcePeak() { return aggregatedPeak; }
    }

    private static final class State {
        Phase phase=Phase.UNINITIALIZED;
        int separatedSamples;
        long tick=-1;
        long episode;
        long episodeGeneration;
        long authorizationTick=-1;
        boolean pendingApproach;
        int burstFrames;
    }
    private final Settings config;
    private final Map<Pair,State> states=new HashMap<>();
    // Durable CreditId outlives the bounded contact cache. Never recycle its
    // sequence on prune, owner invalidation or clear; the run ID scopes restarts.
    private long nextEpisodeGeneration;
    private long newEpisodeGeneration() {
        return nextEpisodeGeneration=Math.incrementExact(nextEpisodeGeneration);
    }
    public GameImpactCredit(Settings config) { this.config=Objects.requireNonNull(config); }
    public Settings settings() { return config; }
    public int activePairs() { return states.size(); }
    /** Read-only state snapshot for independently proven pre-contact clearance. */
    public Phase phase(Pair pair) {
        State state=states.get(Objects.requireNonNull(pair));
        return state==null?Phase.UNINITIALIZED:state.phase;
    }
    /** Episode generation increments on contact after rearm even when Q stays zero. */
    public long episodeGeneration(Pair pair) {
        State s=states.get(Objects.requireNonNull(pair));
        return s==null?0:s.episodeGeneration;
    }
    /** Immutable verification-only snapshot. Does not advance, rearm or consume evidence. */
    public record EvidenceSnapshot(Phase phase,long stateTick,int separatedSamples,
                                   boolean pendingApproach,int burstFrames,long episode,
                                   long episodeGeneration,long authorizationTick) {
        public boolean hasUnspentAuthorization() {
            return phase==Phase.ACTIVE && pendingApproach && burstFrames<2;
        }
    }
    public EvidenceSnapshot evidence(Pair pair) {
        State s=states.get(Objects.requireNonNull(pair));
        return s==null?new EvidenceSnapshot(Phase.UNINITIALIZED,-1,0,false,0,0,0,-1)
                :new EvidenceSnapshot(s.phase,s.tick,s.separatedSamples,s.pendingApproach,
                        s.burstFrames,s.episode,s.episodeGeneration,s.authorizationTick);
    }
    /** An unproved intervening frame breaks the consecutive-clearance streak. */
    public void invalidateSeparationStreak(Pair pair) {
        State s=states.get(Objects.requireNonNull(pair));
        if(s!=null && (s.phase==Phase.COOLING || s.phase==Phase.UNINITIALIZED || s.phase==Phase.OBSERVATION_UNKNOWN))
            s.separatedSamples=0;
    }
    /** Invalidate usable approach authority without minting an episode or touching
     * the last issued identity. Later resting contact cannot spend the old ARMED proof. */
    void observeUnknown(Pair pair,long tick){
        Objects.requireNonNull(pair);
        State s=states.get(pair);
        if(s==null){if(states.size()>=config.maxEntries())return;s=new State();states.put(pair,s);}
        if(tick<=s.tick)return;
        s.tick=tick;s.phase=Phase.OBSERVATION_UNKNOWN;s.separatedSamples=0;
        s.pendingApproach=false;s.burstFrames=2;
    }
    public void clear() { states.clear(); }
    /** Recycled native bodies or removed plots cannot retain the old episode. */
    public void invalidateOwner(String stableOwner) {
        Objects.requireNonNull(stableOwner);
        states.keySet().removeIf(p -> p.a().stableKey().equals(stableOwner)
                || p.b().stableKey().equals(stableOwner));
    }
    /** Optional verified surface re-approach gate, not a force-only shortcut. */
    public boolean risingEdge(double baseline,double current,int quietFrames,
                              boolean separatelyVerifiedRegionApproach) {
        return separatelyVerifiedRegionApproach && quietFrames>=config.quietFrames()
                && Double.isFinite(baseline) && baseline>0
                && Double.isFinite(current) && current>=config.forceEnter()
                && current>=baseline*config.risingRatio();
    }

    public Decision step(Frame frame) {
        Objects.requireNonNull(frame);
        State s=states.get(frame.pair());
        if (s == null) {
            if (states.size() >= config.maxEntries()) return decision(new State(),
                    Reason.STATE_CAPACITY_EXCEEDED,frame,0);
            s=new State(); states.put(frame.pair(),s);
        }
        if (frame.tick() <= s.tick) return decision(s,Reason.STALE_FRAME,frame,0);
        s.tick=frame.tick();
        if (frame.positivelySeparated()) {
            if (s.phase == Phase.ACTIVE) { s.phase=Phase.COOLING; s.separatedSamples=1; s.pendingApproach=false; }
            else {s.separatedSamples++; if(s.separatedSamples >= config.separatedFrames()) s.phase=Phase.ARMED; }
            return decision(s,Reason.SEPARATION_WARMUP,frame,0);
        }
        if (frame.records().isEmpty()) {
            // Silence is NEVER an assertion that two objects separated.
            // It also cannot extend a pending first-impact burst indefinitely.
            s.pendingApproach=false;
            return decision(s,Reason.UNKNOWN_SEPARATION,frame,0);
        }
        if (s.phase == Phase.OBSERVATION_UNKNOWN) {
            // A fresh regional proof uses stepRegional; ordinary contact cannot
            // revive a permission obscured by a missing/invalid observation.
            s.separatedSamples=0;
            return decision(s,Reason.INITIAL_CONTACT_UNKNOWN,frame,0);
        }
        if (s.phase == Phase.COOLING || s.phase == Phase.UNINITIALIZED) {
            // A genuinely first observed approach may have no prior clearance
            // snapshot. Do not burn its ONLY opportunity when independent
            // geometry already proves approach and owner-local targets exist.
            // Cooling still requires normal positive rearm evidence.
            boolean firstApproach=s.phase==Phase.UNINITIALIZED && frame.verifiedApproach();
            s.phase=Phase.ACTIVE; s.separatedSamples=0;
            s.pendingApproach=firstApproach;
            s.authorizationTick=firstApproach?frame.tick():-1;
            s.burstFrames=0;
            s.episodeGeneration=newEpisodeGeneration();
            if(!firstApproach)return decision(s,Reason.INITIAL_CONTACT_UNKNOWN,frame,0);
        } else if (s.phase == Phase.ARMED) {
            s.phase=Phase.ACTIVE; s.separatedSamples=0;
            s.pendingApproach=frame.verifiedApproach();
            s.authorizationTick=s.pendingApproach?frame.tick():-1;
            s.episodeGeneration=newEpisodeGeneration();
            s.burstFrames=0;
        } else if (s.phase == Phase.ACTIVE && s.episode>0
                && frame.independentlyVerifiedReimpact() && frame.verifiedApproach()
                && frame.tick()-s.authorizationTick>=config.quietFrames()) {
            // A separate, independently velocity-proved regional impact can occur
            // without complete separation of a very large Plot from the World.
            // The caller must prove independently new pre-solver inward motion
            // and a different shape-audited contact region. No raw-force-only bypass.
            s.pendingApproach=true;s.authorizationTick=frame.tick();s.burstFrames=0;
            s.episodeGeneration=newEpisodeGeneration();
        } else if (s.phase == Phase.ACTIVE && s.episode==0 && frame.verifiedApproach()
                && (!s.pendingApproach || s.burstFrames>=2)
                && (s.authorizationTick<0 || frame.tick()-s.authorizationTick>=config.quietFrames())) {
            // An initially unknown collision can later become independently
            // proved. This one-time recovery is NEVER triggered by force size.
            // Once any credit issues, ordinary separation/rearm is mandatory.
            s.pendingApproach=true;s.authorizationTick=frame.tick();s.burstFrames=0;
            s.episodeGeneration=newEpisodeGeneration();
        } else if (s.phase != Phase.ACTIVE || !s.pendingApproach || s.burstFrames >= 2) {
            return decision(s,Reason.DUPLICATE_EPISODE,frame,0);
        }
        s.burstFrames++;
        if (!s.pendingApproach) return decision(s,Reason.APPROACH_UNVERIFIED,frame,0);
        if (frame.targetA() == null && frame.targetB() == null)
            return decision(s,Reason.TARGET_UNVERIFIED,frame,0);
        final double q=config.candidate(frame.forcePeak());
        // A sub-unit source Q is not a credit and must not consume the armed
        // episode. This is separate from the old G(F) forceFloor offset.
        if (q < 1.0) return decision(s,Reason.BELOW_THRESHOLD,frame,0);
        s.pendingApproach=false; // one-credit, including the burst's following frames
        s.episode++;
        return decision(s,Reason.APPROVED,frame,q);
    }

    /** rootFix-rogFix DIAGNOSTIC: the Reason {@link #step(Frame)} would return for
     * this frame from the CURRENT state, computed without mutating anything.
     * Kept branch-for-branch identical to step(); a regression test pins them. */
    Reason predict(Frame frame) {
        Objects.requireNonNull(frame);
        State s=states.get(frame.pair());
        if(s==null){if(states.size()>=config.maxEntries())return Reason.STATE_CAPACITY_EXCEEDED;s=new State();}
        if(frame.tick()<=s.tick)return Reason.STALE_FRAME;
        if(frame.positivelySeparated())return Reason.SEPARATION_WARMUP;
        if(frame.records().isEmpty())return Reason.UNKNOWN_SEPARATION;
        if(s.phase==Phase.OBSERVATION_UNKNOWN)return Reason.INITIAL_CONTACT_UNKNOWN;
        boolean pending;
        if(s.phase==Phase.COOLING||s.phase==Phase.UNINITIALIZED){
            if(!(s.phase==Phase.UNINITIALIZED&&frame.verifiedApproach()))return Reason.INITIAL_CONTACT_UNKNOWN;
            pending=true;
        }else if(s.phase==Phase.ARMED){
            pending=frame.verifiedApproach();
        }else if(s.phase==Phase.ACTIVE&&s.episode>0&&frame.independentlyVerifiedReimpact()&&frame.verifiedApproach()
                &&frame.tick()-s.authorizationTick>=config.quietFrames()){
            pending=true;
        }else if(s.phase==Phase.ACTIVE&&s.episode==0&&frame.verifiedApproach()&&(!s.pendingApproach||s.burstFrames>=2)
                &&(s.authorizationTick<0||frame.tick()-s.authorizationTick>=config.quietFrames())){
            pending=true;
        }else if(s.phase!=Phase.ACTIVE||!s.pendingApproach||s.burstFrames>=2){
            return Reason.DUPLICATE_EPISODE;
        }else pending=s.pendingApproach;
        if(!pending)return Reason.APPROACH_UNVERIFIED;
        if(frame.targetA()==null&&frame.targetB()==null)return Reason.TARGET_UNVERIFIED;
        if(config.candidate(frame.forcePeak())<1.0)return Reason.BELOW_THRESHOLD;
        return Reason.APPROVED;
    }
    /** DIAGNOSTIC: compact state + frame flags + predicted reason + what evidence would
     * change it. For logs only; never consulted by any authorization. */
    String explain(Frame frame) {
        State s=states.get(frame.pair());
        Reason r=predict(frame);
        String state=s==null?"state=NEW":"phase="+s.phase+" episode="+s.episode+" generation="+s.episodeGeneration
                +" separatedSamples="+s.separatedSamples+"/"+config.separatedFrames()+" pendingApproach="+s.pendingApproach
                +" burstFrames="+s.burstFrames+" authorizationTick="+s.authorizationTick+" lastTick="+s.tick
                +" authAge="+(s.authorizationTick<0?-1:frame.tick()-s.authorizationTick)+" quietFrames="+config.quietFrames();
        String need=switch(r){
            case INITIAL_CONTACT_UNKNOWN->s!=null&&s.phase==Phase.OBSERVATION_UNKNOWN
                    ?"REARM:"+config.separatedFrames()+"_POSITIVE_SEPARATION_SAMPLES_OR_REGIONAL_DCRT_PROOF"
                    :s!=null&&s.phase==Phase.COOLING?"REARM:POSITIVE_SEPARATION_TO_ARMED_OR_REGIONAL_DCRT_PROOF"
                    :"FIRST_CONTACT_NEEDS_VERIFIED_APPROACH_OR_REGIONAL_DCRT_PROOF";
            case DUPLICATE_EPISODE->"SAME_EPISODE:SEPARATION_COOLING_ARMED_OR_REGIONAL_DCRT_PROOF";
            case APPROACH_UNVERIFIED->"VERIFIED_PRE_SOLVER_APPROACH";
            case TARGET_UNVERIFIED->"OWNER_LOCAL_R2_TARGET";
            case BELOW_THRESHOLD->"Q_CANDIDATE>=1";
            default->"NONE";
        };
        return state+" verifiedApproach="+frame.verifiedApproach()+" reimpact="+frame.independentlyVerifiedReimpact()
                +" separatedFrame="+frame.positivelySeparated()+" records="+frame.records().size()+" F="+frame.forcePeak()
                +" candidateQ="+config.candidate(frame.forcePeak())+" predicted="+r+" need="+need;
    }

    /** Production DCRT entry. Caller has already verified independently armed
     * regional witnesses and supplies ONLY eligible native records. The same
     * Pair state/sequence enforces one credit per tick even across regions. */
    Decision stepRegional(Frame frame) {
        Objects.requireNonNull(frame);
        if(frame.positivelySeparated()||!frame.verifiedApproach()||frame.records().isEmpty())
            throw new IllegalArgumentException("regional proof required");
        State s=states.get(frame.pair());
        if(s==null){
            if(states.size()>=config.maxEntries())return decision(new State(),Reason.STATE_CAPACITY_EXCEEDED,frame,0);
            s=new State();states.put(frame.pair(),s);
        }
        if(frame.tick()<=s.tick)return decision(s,Reason.STALE_FRAME,frame,0);
        s.tick=frame.tick();s.phase=Phase.ACTIVE;s.separatedSamples=0;s.pendingApproach=false;s.burstFrames=2;
        if(frame.targetA()==null&&frame.targetB()==null)return decision(s,Reason.TARGET_UNVERIFIED,frame,0);
        double q=config.candidate(frame.forcePeak());
        if(q<1)return decision(s,Reason.BELOW_THRESHOLD,frame,0);
        s.episodeGeneration=newEpisodeGeneration();s.authorizationTick=frame.tick();s.episode++;
        return decision(s,Reason.APPROVED,frame,q);
    }

    /** IDS 1.0.11 two-frame peak: the same, still unsealed Credit with its event
     * peak raised to {@code max(F0,F1)} (saturated at MAX_GAME_F). Q is recomputed
     * from the profile; the verified/unverified side structure is preserved.
     * Identity, episode and generation are unchanged. Never lowers a peak and
     * never applies to a non-credited decision. The ledger seals the result once. */
    Decision withSealedPeak(Decision issued,double laterPeak) {
        Objects.requireNonNull(issued);
        if(!issued.credited()||!Double.isFinite(laterPeak)&&laterPeak!=Double.POSITIVE_INFINITY)return issued;
        double peak=Math.min(MAX_GAME_F,Math.max(issued.peakForce(),Math.max(0,laterPeak)));
        if(peak<=issued.peakForce())return issued;
        double q=Math.max(issued.issuedQ(),config.candidate(peak));
        var old=issued.allocation();
        double a=old.sideA()>0?q*0.5:0;
        double b=old.sideB()>0?q*0.5:0;
        return new Decision(issued.phase(),issued.reason(),peak,q,new Allocation(a,b,q-a-b),
                issued.episode(),issued.episodeGeneration(),issued.authorizationTick(),
                issued.tick(),issued.policyRevision());
    }

    /** A proposed Credit is provisional until the region/F-plan ledger seals it.
     * Only the exact, still-current accepted episode may be retired. Its
     * generation is never reused, and a new source-proved impact is required
     * before any further Q; a failed material/geometry plan cannot turn a
     * sustained force into an infinite retry loop. */
    public boolean abortUnissued(Pair pair, Decision attempted) {
        if (pair == null || attempted == null || !attempted.credited()) return false;
        State s = states.get(pair);
        if (s == null || s.tick != attempted.tick()
                || s.episode != attempted.episode()
                || s.episodeGeneration != attempted.episodeGeneration()
                || s.phase != Phase.ACTIVE) return false;
        s.episode--;
        s.pendingApproach = false;
        s.burstFrames = 2;
        return true;
    }

    public void prune(long tick) {
        states.entrySet().removeIf(e -> tick > e.getValue().tick &&
                tick - e.getValue().tick > config.maxIdleTicks());
    }
    private static Decision decision(State s,Reason reason,Frame frame,double q) {
        final double a=frame.targetA()==null?0:q*0.5;
        final double b=frame.targetB()==null?0:q*0.5;
        // Two targets resolving to exactly the same owned block do not double credit it.
        final double bShare=frame.targetA()!=null && frame.targetA().equals(frame.targetB())?0:b;
        return new Decision(s.phase,reason,Math.min(MAX_GAME_F,frame.forcePeak()),q,
                new Allocation(a,bShare,q-a-bShare),s.episode,s.episodeGeneration,
                s.authorizationTick,frame.tick(),POLICY_REVISION);
    }

    /**
     * Parse Sable's documented 15-double post-effect records.
     * Invalid record returns an empty batch (not a fabricated zero-ID owner).
     */
    public static List<ObservedForce> parse(double[] nativeArray) {
        if (nativeArray==null || nativeArray.length%15!=0) return List.of();
        List<ObservedForce> values=new ArrayList<>(nativeArray.length/15);
        for(int offset=0;offset<nativeArray.length;offset+=15) {
            boolean valid=true;
            for(int i=0;i<15;i++)valid&=Double.isFinite(nativeArray[offset+i]);
            double a=nativeArray[offset], b=nativeArray[offset+1], f=nativeArray[offset+2];
            valid &= a==Math.rint(a) && b==Math.rint(b) && a>=-1 && b>=-1
                    && a<=Integer.MAX_VALUE && b<=Integer.MAX_VALUE && f>=0
                    && !(a==-1 && b==-1);
            if (valid) values.add(new ObservedForce((int)a,(int)b,f,offset/15));
        }
        return List.copyOf(values);
    }

    /** Native force is the pair peak, NEVER a sum across points/manifolds. */
    public static double peak(List<ObservedForce> records) {
        return records.stream().mapToDouble(ObservedForce::force).max().orElse(0);
    }
}
