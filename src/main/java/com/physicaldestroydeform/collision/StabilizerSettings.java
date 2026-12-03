package com.physicaldestroydeform.collision;

import java.util.Locale;
import java.util.StringJoiner;

/** PDD 0.6.1-stabilizerFix (IDS 1.0.13 §43.2) feature switches.
 *
 * <p>The stabilizer computes its new proofs in every non-LEGACY mode, but a change of the
 * ACTUAL damage path is only allowed in {@link RootFix3Mode#EXPERIMENTAL}. LEGACY is the
 * byte-for-byte rootFix3-fix3 path and SHADOW keeps the legacy damage authority while the
 * stabilizer results are written to the comparison ledger only (IDS §43.15).</p>
 *
 * <p>Every feature can be switched off individually with {@code -Dpdd.stabilizer.<name>=false}.
 * No switch here introduces a calibrated physical number: thresholds that need in-game
 * calibration remain in {@link RootFix3Settings}.</p>
 *
 * <p>Frozen at class initialization (server start), like {@link RootFix3Mode#configured()}.
 * Tests replace the frozen value through {@link #override(StabilizerSettings)}.</p> */
public record StabilizerSettings(RootFix3Mode mode,boolean regionBatch,boolean satGeometry,
        boolean candidateIntervalNormal,boolean diagonalFaces,boolean stressParcels,
        boolean partialAuthority,boolean legacyCandidateDiscovery) {
    public static final String REVISION="PDD-0.6.1-stabilizerFix-solomonSolve/IDS-1.0.14";
    private static volatile StabilizerSettings current=fromSystemProperties();

    public static StabilizerSettings fromSystemProperties(){
        return new StabilizerSettings(RootFix3Mode.configured(),flag("regionBatch"),flag("satGeometry"),
                flag("candidateIntervalNormal"),flag("diagonalFaces"),flag("stressParcels"),
                flag("partialAuthority"),flag("legacyCandidateDiscovery"));
    }
    /** All features on (defaults) for the given mode. */
    public static StabilizerSettings defaults(RootFix3Mode mode){
        return new StabilizerSettings(mode,true,true,true,true,true,true,true);
    }
    /** Every stabilizer feature off: exact rootFix3-fix3 behavior in every mode. */
    public static StabilizerSettings disabled(RootFix3Mode mode){
        return new StabilizerSettings(mode,false,false,false,false,false,false,false);
    }
    private static boolean flag(String key){
        String raw=System.getProperty("pdd.stabilizer."+key);
        return raw==null||!"false".equals(raw.strip().toLowerCase(Locale.ROOT));
    }
    public static StabilizerSettings current(){return current;}
    public StabilizerSettings withMode(RootFix3Mode m){
        return new StabilizerSettings(m==null?RootFix3Mode.SHADOW:m,regionBatch,satGeometry,candidateIntervalNormal,
                diagonalFaces,stressParcels,partialAuthority,legacyCandidateDiscovery);
    }
    /** Test/bootstrap hook only. Returns the previous value so a test can restore it. */
    public static StabilizerSettings override(StabilizerSettings next){
        var old=current;current=next==null?fromSystemProperties():next;return old;
    }
    /** True when the stabilizer may change ACTUAL damage (EXPERIMENTAL only). */
    public boolean authority(){return mode==RootFix3Mode.EXPERIMENTAL;}
    /** True when the stabilizer evaluates at all (SHADOW comparison or EXPERIMENTAL). */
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
    /** SHADOW observes pairs the legacy classifier refused as a new impact. */
    public boolean legacyCandidateDiscoveryActive(){return mode==RootFix3Mode.SHADOW&&legacyCandidateDiscovery;}

    public String summary(){
        var j=new StringJoiner(",","{","}");
        j.add("mode="+mode).add("authority="+(authority()?"EXPERIMENTAL_ONLY":"NONE_LEGACY_DAMAGE_PATH"))
                .add("solomonAuthority="+solomonAuthority()).add("regionBatch="+regionBatch).add("satGeometry="+satGeometry)
                .add("candidateIntervalNormal="+candidateIntervalNormal).add("diagonalFaces="+diagonalFaces)
                .add("stressParcels="+stressParcels).add("partialAuthority="+partialAuthority)
                .add("legacyCandidateDiscovery="+legacyCandidateDiscovery);
        return REVISION+" "+j;
    }
}
