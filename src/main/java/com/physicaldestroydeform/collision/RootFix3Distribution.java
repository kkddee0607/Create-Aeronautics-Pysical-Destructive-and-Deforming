package com.physicaldestroydeform.collision;

import java.util.Arrays;

/** Fixed-memory distribution, complete count but bounded deterministic samples.
 * A low-closing native event is NOT automatically certified stationary contact. */
final class RootFix3Distribution {
    private static final int SAMPLES=1024;
    private final double[] gapSamples=new double[SAMPLES],closingSamples=new double[SAMPLES];
    private long total,nonfinite;
    private double min=Double.POSITIVE_INFINITY,max=Double.NEGATIVE_INFINITY;
    private double minClosing=Double.POSITIVE_INFINITY,maxClosing=Double.NEGATIVE_INFINITY;
    void add(double gap,double closing) {
        if(!Double.isFinite(gap)||!Double.isFinite(closing)){nonfinite++;return;}
        total++;min=Math.min(min,gap);max=Math.max(max,gap);
        minClosing=Math.min(minClosing,closing);maxClosing=Math.max(maxClosing,closing);
        int i=(int)((total-1)%SAMPLES);
        gapSamples[i]=gap;closingSamples[i]=closing;
    }
    long total(){return total;}
    long nonfinite(){return nonfinite;}
    String summary(){
        int n=(int)Math.min(total,SAMPLES);
        if(n==0)return "samples=0 total=0 nonfinite="+nonfinite;
        double[] g=Arrays.copyOf(gapSamples,n),c=Arrays.copyOf(closingSamples,n);
        Arrays.sort(g);Arrays.sort(c);
        return "total="+total+" stored="+n+" overwritten="+Math.max(0,total-SAMPLES)+
                " nonfinite="+nonfinite+" gapMin="+min+" gapMax="+max+
                " gapP05="+quantile(g,.05)+" gapP50="+quantile(g,.5)+
                " gapP90="+quantile(g,.90)+" gapP99="+quantile(g,.99)+
                " closingMin="+minClosing+" closingMax="+maxClosing+
                " closingP50="+quantile(c,.5)+" closingP90="+quantile(c,.9);
    }
    static double quantile(double[] sorted,double fraction){
        if(sorted.length==0||!Double.isFinite(fraction))return Double.NaN;
        double rank=Math.max(0,Math.min(sorted.length-1,(sorted.length-1)*fraction));
        int low=(int)Math.floor(rank),high=(int)Math.ceil(rank);
        return sorted[low]*(1-(rank-low))+sorted[high]*(rank-low);
    }
    void clear(){total=nonfinite=0;min=minClosing=Double.POSITIVE_INFINITY;max=maxClosing=Double.NEGATIVE_INFINITY;}
}
