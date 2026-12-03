package com.physicaldestroydeform.collision;

import com.physicaldestroydeform.diagnostics.NativeCollisionTelemetry.Contact;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

/** stabilizerFix (IDS 1.0.13 §43.2/§43.15): mode gating and partial (linear-only) authority. */
class StabilizerSettingsTest {
    private static RootFix3Settings linearOnly(RootFix3Mode m,boolean frame){
        return new RootFix3Settings(m,.02,.06,.01,.01,true,true,frame,true,true);
    }
    @Test void shadowEvaluatesButNeverChangesDamage(){
        var s=StabilizerSettings.defaults(RootFix3Mode.SHADOW);
        assertTrue(s.evaluates());assertTrue(s.regionBatchActive());assertTrue(s.satGeometryActive());
        assertFalse(s.authority());assertFalse(s.candidateIntervalNormalAuthority());assertFalse(s.diagonalFacesAuthority());
        assertFalse(s.stressParcelsAuthority());assertFalse(s.partialAuthorityActive());
        assertTrue(s.legacyCandidateDiscoveryActive());
        assertTrue(s.summary().contains("NONE_LEGACY_DAMAGE_PATH"));
    }
    @Test void legacyIsTheUntouchedPathAndExperimentalOwnsAuthority(){
        var legacy=StabilizerSettings.defaults(RootFix3Mode.LEGACY);
        assertFalse(legacy.evaluates());assertFalse(legacy.regionBatchActive());assertFalse(legacy.legacyCandidateDiscoveryActive());
        var exp=StabilizerSettings.defaults(RootFix3Mode.EXPERIMENTAL);
        assertTrue(exp.candidateIntervalNormalAuthority());assertTrue(exp.diagonalFacesAuthority());
        assertTrue(exp.stressParcelsAuthority());assertTrue(exp.partialAuthorityActive());
        assertFalse(exp.legacyCandidateDiscoveryActive(),"discovery is a SHADOW comparison");
        var off=StabilizerSettings.disabled(RootFix3Mode.EXPERIMENTAL);
        assertFalse(off.regionBatchActive());assertFalse(off.diagonalFacesAuthority());assertFalse(off.partialAuthorityActive());
        assertEquals(RootFix3Mode.SHADOW,off.withMode(null).mode());
    }
    @Test void overrideIsRestorable(){
        var old=StabilizerSettings.override(StabilizerSettings.disabled(RootFix3Mode.EXPERIMENTAL));
        try{assertFalse(StabilizerSettings.current().regionBatch());}
        finally{StabilizerSettings.override(old);}
        assertSame(old,StabilizerSettings.current());
    }
    @Test void linearEvidenceDoesNotNeedTheAngularFrame(){
        var s=linearOnly(RootFix3Mode.EXPERIMENTAL,false);
        assertTrue(s.linearEvidenceReady());assertTrue(s.linearExperimentalReady());
        assertFalse(s.evidenceReady());assertFalse(s.experimentalReady());
        assertEquals("linear=READY,rotational=BLOCKED,unmet=ANGULAR_FRAME_NOT_VERIFIED",s.featureStatus());
        assertFalse(new RootFix3Settings(RootFix3Mode.EXPERIMENTAL,Double.NaN,.06,.01,.01,true,true,false,true,true).linearEvidenceReady(),
                "no invented tolerance: an uncalibrated value blocks the linear family too");
    }
    @Test void experimentalPartialAuthorityUsesCalibratedLinearThresholdsOnly(){
        var ev=new RootFix3Evaluator(linearOnly(RootFix3Mode.EXPERIMENTAL,false),false,StabilizerSettings.defaults(RootFix3Mode.SHADOW));
        assertEquals(RootFix3Mode.EXPERIMENTAL,ev.stabilizer().mode(),"the stabilizer follows the evaluator's mode");
        var t=ev.thresholds();
        assertNotNull(t);assertFalse(t.provisional());assertFalse(t.pointClosing(),"rotational closing stays blocked");
        assertTrue(ev.authorityThresholds());
        var legacyGate=new RootFix3Evaluator(linearOnly(RootFix3Mode.EXPERIMENTAL,false),false,StabilizerSettings.disabled(RootFix3Mode.EXPERIMENTAL));
        assertNull(legacyGate.thresholds(),"partial authority off: rootFix3-fix3 refuses as before");
        assertFalse(legacyGate.authorityThresholds());
        var shadow=new RootFix3Evaluator(linearOnly(RootFix3Mode.SHADOW,false),false,StabilizerSettings.defaults(RootFix3Mode.SHADOW));
        assertTrue(shadow.thresholds().provisional(),"SHADOW never gains authority");
        assertFalse(shadow.authorityThresholds());
        var full=new RootFix3Evaluator(linearOnly(RootFix3Mode.EXPERIMENTAL,true),false,StabilizerSettings.defaults(RootFix3Mode.EXPERIMENTAL));
        assertTrue(full.thresholds().pointClosing());
    }
    @Test void reportCarriesEveryStabilizerChannel(){
        var ev=new RootFix3Evaluator(linearOnly(RootFix3Mode.SHADOW,false),false,StabilizerSettings.defaults(RootFix3Mode.SHADOW));
        var tags=ev.stabilizerLines().stream().map(l->l[0]).toList();
        assertEquals(List.of("STABILIZER-OBSERVATION","STABILIZER-REGION","STABILIZER-MOTION","STABILIZER-GEOMETRY",
                "STABILIZER-AUTHORITY","STABILIZER-FQ","STABILIZER-PERF"),tags);
        assertTrue(ev.modeStatus().contains("features=linear="));
        assertTrue(ev.modeStatus().contains(StabilizerSettings.REVISION));
    }
    @Test void recordCountNoLongerRefusesThePair(){
        String dim="minecraft:overworld";
        var pair=GameImpactCredit.Pair.canonical("run",dim,new GameImpactCredit.Owner("PLOT:a",1),new GameImpactCredit.Owner("WORLD:"+dim,1));
        var records=new ArrayList<Contact>();
        for(int i=0;i<RootFix3Evaluator.MAX_NATIVE_PER_PAIR+4;i++)records.add(new Contact(7,-1,100+i,0,-1,0,0,1,0,i,1,0,i,1,0,dim,5,null,null));
        var settings=linearOnly(RootFix3Mode.SHADOW,false);
        var stabilized=new RootFix3Evaluator(settings,false,StabilizerSettings.defaults(RootFix3Mode.SHADOW));
        stabilized.begin(5,List.of());
        var r=stabilized.evaluate(null,pair,records,5,true,false,true,true);
        assertEquals("PRE_HISTORY_INCOMPLETE",r.reason(),"20 records reach the per-region proof (here: missing PRE history)");
        assertEquals(1,stabilized.ledger().get("STABILIZER-OBSERVATION","RECORDS_OVER_LEGACY_16_EVALUATED"));
        var legacy=new RootFix3Evaluator(settings,false,StabilizerSettings.disabled(RootFix3Mode.SHADOW));
        legacy.begin(5,List.of());
        var l=legacy.evaluate(null,pair,records,5,true,false,true,true);
        assertEquals("NATIVE_RECORD_WORK_CAP",l.reason(),"region batch off: rootFix3-fix3 cap unchanged");
        assertEquals(RootFix3Continuity.Verdict.BUDGET_EXHAUSTED,l.verdict());
    }
}
