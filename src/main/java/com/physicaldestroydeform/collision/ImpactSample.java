package com.physicaldestroydeform.collision;

/** Per-event diagnostics. The 50 ms bucket is a server tick, never a second payout. */
final class ImpactSample {
    private double totalJ,peakF,bucketTime,bucketJ,highestMean;
    void add(double j,double dt){
        if(!Double.isFinite(j)||j<0||!Double.isFinite(dt)||dt<=0)throw new IllegalArgumentException();
        double f=j/dt;totalJ+=j;peakF=Math.max(peakF,f);
        double portion=Math.min(.05-bucketTime,dt);
        bucketJ+=portion*f;bucketTime+=portion;
        if(bucketTime>=.05){
            highestMean=Math.max(highestMean,bucketJ/.05);
            double rest=dt-portion;
            if(rest>=.05)highestMean=Math.max(highestMean,f);
            bucketTime=rest%.05;bucketJ=bucketTime*f;
        }
    }
    double total(){return totalJ;}
    double peak(){return peakF;}
    double mean(){return Math.max(highestMean,bucketJ/.05);}
}
