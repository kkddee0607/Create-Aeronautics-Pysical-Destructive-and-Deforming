package com.physicaldestroydeform.collision;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Bounded measurement window for one session/scene and strictly ordered physical intervals.
 * Groups contiguous positive measurements; this is not an Episode or contact-approval state machine.
 * An incomplete interval never turns missing patches into zero measurements.
 * Not a persistent Credit ledger; the caller must provide unique canonical patch/owner identities.
 */
public final class MomentumPeakWindow {
    public record Peak(String patch,long firstStep,long lastMeasuredStep,long peakStep,double force,
                       boolean hadMissingObservation) {}
    private final int maxActive;
    private final TreeMap<String,Peak> active=new TreeMap<>();
    private long lastStep=-1;
    private Map<String,Double> lastInput=Map.of();
    private boolean lastComplete;
    public MomentumPeakWindow(int maxActive) {
        if(maxActive<1||maxActive>4096)throw new IllegalArgumentException("invalid window capacity");
        this.maxActive=maxActive;
    }
    public synchronized List<Peak> accept(long step,Map<String,Double> measurements,boolean complete) {
        if(step<0||step<lastStep||measurements==null||measurements.size()>maxActive)
            throw new IllegalArgumentException("invalid interval");
        var input=new TreeMap<String,Double>();
        for(var e:measurements.entrySet()){
            if(e.getKey()==null||e.getKey().isBlank()||e.getValue()==null||!Double.isFinite(e.getValue())||e.getValue()<0)
                throw new IllegalArgumentException("invalid force measurement");
            input.put(e.getKey(),e.getValue());
        }
        if(step==lastStep){
            if(complete!=lastComplete||!lastInput.equals(input))throw new IllegalArgumentException("conflicting duplicate interval");
            return List.of();
        }
        boolean skipped=lastStep>=0&&step-lastStep>1;
        var next=new TreeMap<String,Peak>();var sealed=new ArrayList<Peak>();
        for(Peak old:active.values()){
            Double v=input.get(old.patch());
            boolean unknown=old.hadMissingObservation()||skipped||(!complete&&v==null);
            Peak updated=new Peak(old.patch(),old.firstStep(),old.lastMeasuredStep(),old.peakStep(),old.force(),unknown);
            if(v!=null&&v==0||v==null&&complete){sealed.add(updated);continue;}
            if(v!=null){
                boolean higher=v>old.force();
                updated=new Peak(old.patch(),old.firstStep(),step,higher?step:old.peakStep(),Math.max(v,old.force()),unknown);
            }
            next.put(old.patch(),updated);
        }
        for(var e:input.entrySet())if(e.getValue()>0&&!next.containsKey(e.getKey())){
            next.put(e.getKey(),new Peak(e.getKey(),step,step,step,e.getValue(),skipped));
        }
        if(next.size()>maxActive)throw new IllegalArgumentException("window capacity exceeded");
        active.clear();active.putAll(next);lastStep=step;lastInput=Map.copyOf(input);lastComplete=complete;
        return List.copyOf(sealed);
    }
    /** Discard on session end. A caller cannot manufacture a sealed event from missing data. */
    public synchronized int clearUnsealed(){int n=active.size();active.clear();lastInput=Map.of();lastStep=-1;lastComplete=false;return n;}
}
