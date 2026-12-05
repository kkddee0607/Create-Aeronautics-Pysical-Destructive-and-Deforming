package com.physicaldestroydeform.collision;

/** No guessed 0.001/0.005 gap threshold is an authorization default.
 * The operator must calibrate these values from actual physical diagnostics before using calibrated continuous proof.
 * Explicit attestations are NOT a substitute for the first in-game test. */
public record RootFix3Settings(RootFix3Mode mode,double contactTolerance,double minimumSeparation,
        double linearResidualLimit,double angularResidualLimit,
        boolean skinVerified,boolean velocityVerified,boolean angularFrameVerified,
        boolean shapeMutationCoverageVerified,boolean operatorApproved) {
    public static RootFix3Settings fromSystemProperties() {
        return new RootFix3Settings(RootFix3Mode.configured(),read("contactTolerance"),
                read("minimumSeparation"),read("linearResidualLimit"),read("angularResidualLimit"),
                flag("skinVerified"),flag("velocityVerified"),flag("angularFrameVerified"),
                flag("shapeMutationCoverageVerified"),flag("operatorApproved"));
    }
    private static double read(String key) {
        try { return Double.parseDouble(System.getProperty("pdd.rootfix3."+key,"NaN")); }
        catch(RuntimeException invalid) {return Double.NaN;}
    }
    private static boolean flag(String key) {
        return "true".equalsIgnoreCase(System.getProperty("pdd.rootfix3."+key,"false"));
    }
    public boolean calibrated() {
        return Double.isFinite(contactTolerance) && contactTolerance>0
                && Double.isFinite(minimumSeparation) && minimumSeparation>2*contactTolerance
                && Double.isFinite(linearResidualLimit) && linearResidualLimit>0
                && Double.isFinite(angularResidualLimit) && angularResidualLimit>0;
    }
    public boolean evidenceReady() {
        return calibrated() && skinVerified && velocityVerified && angularFrameVerified
                && shapeMutationCoverageVerified;
    }
    public boolean experimentalReady() {
        return evidenceReady() && operatorApproved;
    }
    /** stabilizerFix (IDS 1.0.13 §43.15): straight-line evidence. The angular-velocity FRAME is
     * only needed by the contact-point (rotational) closing speed; the angular residual uses
     * |omega| and is frame independent. Without the frame verification the linear closing
     * proof may still authorize; the rotational path stays blocked. */
    public boolean linearEvidenceReady() {
        return calibrated() && skinVerified && velocityVerified && shapeMutationCoverageVerified;
    }
    public boolean linearExperimentalReady() {
        return linearEvidenceReady() && operatorApproved;
    }
    /** Which proof families EXPERIMENTAL may currently use. */
    public String featureStatus() {
        return "linear="+(linearExperimentalReady()?"READY":"BLOCKED")+",rotational="+(experimentalReady()?"READY":"BLOCKED")
                +",unmet="+unmet();
    }
    public String unmet() {
        if(!calibrated())return "UNCALIBRATED_CONTACT_OR_MOTION_TOLERANCE";
        if(!skinVerified)return "CONTACT_SKIN_NOT_VERIFIED";
        if(!velocityVerified)return "VELOCITY_UNIT_NOT_VERIFIED";
        if(!angularFrameVerified)return "ANGULAR_FRAME_NOT_VERIFIED";
        if(!shapeMutationCoverageVerified)return "SHAPE_MUTATION_COVERAGE_NOT_VERIFIED";
        if(!operatorApproved)return "EXPERIMENTAL_NOT_OPERATOR_APPROVED";
        return "READY_OPERATOR_ATTESTED";
    }
}
