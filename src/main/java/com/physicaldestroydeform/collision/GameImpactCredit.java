package com.physicaldestroydeform.collision;

import java.util.Objects;

/** Immutable owner identity and game budget conversion. No contact approval state. */
public final class GameImpactCredit {
    private GameImpactCredit() {}
    public static final String POLICY_REVISION="PDD-IDS-1.0.13/0.6.2-Fix-MOMENTUM";
    public static final double MAX_GAME_F=40_000_000d;
    public static final int MAX_NODES_PER_SIDE=32768;
    public record Settings(double forceEnter,double forceFloor,double forceGain,double maxGroupQ) {
        public Settings {
            if(!Double.isFinite(forceEnter)||forceEnter<0||!Double.isFinite(forceFloor)||forceFloor<0
                ||!Double.isFinite(forceGain)||forceGain<0||forceGain>1||!Double.isFinite(maxGroupQ)||maxGroupQ<0)
                throw new IllegalArgumentException("invalid game budget settings");
        }
        public static Settings provisional(){return new Settings(2,2,.1,3_999_999.8);}
        public static Settings fromSystemProperties(){
            Settings d=provisional();double floor=number("forceFloor",d.forceFloor()),gain=number("forceGain",d.forceGain());
            if(gain>1)gain=d.forceGain();
            return new Settings(number("forceEnter",d.forceEnter()),floor,gain,number("maxGroupQ",gain*Math.max(0,MAX_GAME_F-floor)));
        }
        private static double number(String k,double fallback){try{double v=Double.parseDouble(System.getProperty("pdd.momentum."+k,Double.toString(fallback)));return Double.isFinite(v)&&v>=0?v:fallback;}catch(NumberFormatException e){return fallback;}}
        public double candidate(double f){return !Double.isFinite(f)||f<forceEnter?0:Math.min(maxGroupQ,forceGain*Math.max(0,Math.min(MAX_GAME_F,f)-forceFloor));}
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
    public record Allocation(double sideA, double sideB, double unused) {
        public Allocation {
            if (!Double.isFinite(sideA) || !Double.isFinite(sideB) ||
                !Double.isFinite(unused) || sideA < 0 || sideB < 0 || unused < 0)
                throw new IllegalArgumentException("invalid allocation");
        }
        public double total() { return sideA+sideB+unused; }
    }
    /** One sealed, measured source. Generation is the unique cause sequence, not a contact episode. */
    public record Budget(double peakForce,double issuedQ,Allocation allocation,long episodeGeneration,long tick) {
        public boolean credited(){return Double.isFinite(issuedQ)&&issuedQ>=1&&episodeGeneration>0&&tick>=0;}
    }
    public static Budget measured(double f,long id,long tick,Settings settings){return measured(f,id,tick,settings,true,true);}
    static Budget measured(double f,long id,long tick,Settings settings,boolean a,boolean b){
        if(!Double.isFinite(f)||f<0||id<=0||tick<0)throw new IllegalArgumentException("invalid measured source");
        double peak=Math.min(f,MAX_GAME_F),q=settings.candidate(peak);if(q<1)q=0;
        double qa=a?q*.5:0,qb=b?q*.5:0;
        return new Budget(peak,q,new Allocation(qa,qb,q-qa-qb),id,tick);
    }
}
