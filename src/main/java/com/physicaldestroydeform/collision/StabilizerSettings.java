package com.physicaldestroydeform.collision;

import java.util.Locale;
import java.util.StringJoiner;

/** Actual feature switches; calibrated continuous proof is separately gated by RootFix3Settings.
 * LEGACY is a real rollback path, not a parallel simulation. */
public record StabilizerSettings(RootFix3Mode mode,boolean regionBatch,boolean satGeometry,
        boolean candidateIntervalNormal,boolean diagonalFaces,boolean stressParcels,
        boolean partialAuthority) {
    public static final String REVISION="PDD-0.6.1-stabilizerFix-solomonSolve2/IDS-1.0.15";
    private static volatile StabilizerSettings current=fromSystemProperties();

    public static StabilizerSettings fromSystemProperties(){
        return new StabilizerSettings(RootFix3Mode.configured(),flag("regionBatch"),flag("satGeometry"),
                flag("candidateIntervalNormal"),flag("diagonalFaces"),flag("stressParcels"),
                flag("partialAuthority"));
    }
    /** All features on (defaults) for the given mode. */
    public static StabilizerSettings defaults(RootFix3Mode mode){
        return new StabilizerSettings(mode,true,true,true,true,true,true);
    }
    /** Every stabilizer feature off: exact rootFix3-fix3 behavior in every mode. */
    public static StabilizerSettings disabled(RootFix3Mode mode){
        return new StabilizerSettings(mode,false,false,false,false,false,false);
    }
    private static boolean flag(String key){
        String raw=System.getProperty("pdd.stabilizer."+key);
        return raw==null||!"false".equals(raw.strip().toLowerCase(Locale.ROOT));
    }
    public static StabilizerSettings current(){return current;}
    public StabilizerSettings withMode(RootFix3Mode m){
        return new StabilizerSettings(m==null?RootFix3Mode.LEGACY:m,regionBatch,satGeometry,candidateIntervalNormal,
                diagonalFaces,stressParcels,partialAuthority);
    }
    /** Test/bootstrap hook only. Returns the previous value so a test can restore it. */
    public static StabilizerSettings override(StabilizerSettings next){
        var old=current;current=next==null?fromSystemProperties():next;return old;
    }
    /** True when the stabilizer may change ACTUAL damage (EXPERIMENTAL only). */
    public boolean authority(){return mode==RootFix3Mode.EXPERIMENTAL;}
    /** True only for the actual improved path. */
    public boolean evaluates(){return mode!=RootFix3Mode.LEGACY;}

    public boolean solomonAuthority(){return authority()&&regionBatch&&partialAuthority;}
    public boolean regionBatchActive(){return evaluates()&&regionBatch;}
    public boolean satGeometryActive(){return evaluates()&&satGeometry;}
    /** Changes the legacy DCRT normal gate: EXPERIMENTAL only. */
    public boolean candidateIntervalNormalAuthority(){return authority()&&candidateIntervalNormal;}
    /** Changes the legacy bilateral face selection: EXPERIMENTAL only. */
    public boolean diagonalFacesAuthority(){return authority()&&diagonalFaces;}
    /** New stress reservations use the S2 parcel policy: EXPERIMENTAL only. */
    public boolean stressParcelsAuthority(){return authority()&&stressParcels;}
    /** EXPERIMENTAL with a partially verified calibration keeps the legacy authority
     * instead of refusing every Pair (IDS §43.9). */
    public boolean partialAuthorityActive(){return authority()&&partialAuthority;}
    public String summary(){
        var j=new StringJoiner(",","{","}");
        j.add("mode="+mode).add("authority="+(authority()?"EXPERIMENTAL_ONLY":"LEGACY_DAMAGE_PATH"))
                .add("solomonAuthority="+solomonAuthority()).add("regionBatch="+regionBatch).add("satGeometry="+satGeometry)
                .add("candidateIntervalNormal="+candidateIntervalNormal).add("diagonalFaces="+diagonalFaces)
                .add("stressParcels="+stressParcels).add("partialAuthority="+partialAuthority);
        return REVISION+" "+j;
    }
}
