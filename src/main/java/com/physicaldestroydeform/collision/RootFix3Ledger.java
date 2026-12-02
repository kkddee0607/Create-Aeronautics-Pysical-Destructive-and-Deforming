package com.physicaldestroydeform.collision;

import java.util.*;

/**
 * rootFix3-fix session ledger and calibration distributions (diagnostics only,
 * never read by any authorization). Server thread only, bounded.
 *
 * <p>Counts are complete session totals (never sampled); detailed log lines are
 * sampled separately, and every omitted detail is itself counted, so a summary can
 * never be mistaken for the sampled details or vice versa. Quantiles come from a
 * fixed reservoir and are labelled as such; min/max/count are exact.</p>
 */
final class RootFix3Ledger {
    static final int MAX_KEYS=2048,RESERVOIR=1024,MAX_SERIES=96;
    private final LinkedHashMap<String,long[]> counts=new LinkedHashMap<>();
    private Map<String,Long> lastMark=new HashMap<>();
    private long overflow,total,reportedTotal;
    private final LinkedHashMap<String,Series> series=new LinkedHashMap<>();
    private long seed=0x9E3779B97F4A7C15L;

    void count(String rule,String reason){
        String r=rule==null?"UNKNOWN":rule;
        String key=r+"|"+(reason==null?"UNSPECIFIED":reason.length()>160?reason.substring(0,160):reason);
        var c=counts.get(key);
        if(c==null){
            if(counts.size()>=MAX_KEYS-1){key=r+"|OTHER_REASONS";overflow++;c=counts.get(key);}
            if(c==null){c=new long[1];counts.put(key,c);}
        }
        c[0]++;total++;
    }
    long get(String rule,String reason){var c=counts.get(rule+"|"+reason);return c==null?0:c[0];}
    long keyOverflow(){return overflow;}
    boolean changedSinceReport(){return total!=reportedTotal;}
    void reported(){reportedTotal=total;}
    /** One line per rule, reasons in insertion order, session totals. */
    List<String> lines(){return group(k->counts.get(k)[0]);}
    /** Counts since the previous {@link #markNow()} (operator log marker). */
    List<String> delta(){return group(k->counts.get(k)[0]-lastMark.getOrDefault(k,0L));}
    void markNow(){var m=new HashMap<String,Long>();counts.forEach((k,v)->m.put(k,v[0]));lastMark=m;}
    private List<String> group(java.util.function.ToLongFunction<String> value){
        var byRule=new LinkedHashMap<String,List<String>>();
        for(var k:counts.keySet()){
            long v=value.applyAsLong(k);if(v==0)continue;
            String rule=k.substring(0,k.indexOf('|'));
            byRule.computeIfAbsent(rule,x->new ArrayList<>()).add(k.substring(rule.length()+1)+":"+v);
        }
        var out=new ArrayList<String>();
        byRule.forEach((rule,list)->out.add("rule="+rule+" reasons={"+String.join(",",list)+"} keyOverflow="+overflow));
        return out;
    }

    /** Adds a finite value to a named distribution (silently bounded in number of series). */
    void sample(String name,double value){
        if(!Double.isFinite(value))return;
        var s=series.get(name);
        if(s==null){if(series.size()>=MAX_SERIES){count("DISTRIBUTION","SERIES_LIMIT");return;}s=new Series();series.put(name,s);}
        s.add(value);
    }
    private final class Series {
        long n;double min=Double.POSITIVE_INFINITY,max=Double.NEGATIVE_INFINITY;final double[] values=new double[RESERVOIR];int size;
        void add(double v){
            n++;min=Math.min(min,v);max=Math.max(max,v);
            if(size<RESERVOIR){values[size++]=v;return;}
            seed^=seed<<13;seed^=seed>>>7;seed^=seed<<17;
            long slot=Math.floorMod(seed,n);if(slot<RESERVOIR)values[(int)slot]=v;
        }
        String describe(){
            if(n==0)return "n=0";
            var s=Arrays.copyOf(values,size);Arrays.sort(s);
            return "n="+n+" min="+f(min)+" p01="+f(q(s,.01))+" p50="+f(q(s,.5))+" p90="+f(q(s,.9))+" p99="+f(q(s,.99))
                    +" p999="+f(q(s,.999))+" max="+f(max)+" quantiles=RESERVOIR_"+size;
        }
    }
    static double q(double[] sorted,double p){return sorted.length==0?Double.NaN:sorted[Math.min(sorted.length-1,(int)Math.floor(p*(sorted.length-1)))];}
    static String f(double v){return Double.isFinite(v)?String.format(Locale.ROOT,"%.6f",v):String.valueOf(v);}
    List<String> distributionLines(){
        var out=new ArrayList<String>();series.forEach((k,v)->out.add("series="+k+" "+v.describe()+" authority=NONE"));return out;
    }
    String describe(String name){var s=series.get(name);return s==null?"n=0":s.describe();}
    void clear(){counts.clear();lastMark=new HashMap<>();overflow=0;total=0;reportedTotal=0;series.clear();}
}
