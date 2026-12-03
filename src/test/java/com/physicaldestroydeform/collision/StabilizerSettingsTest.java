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
    @Test void retiredModeNeverStartsASecondSimulation(){
        assertEquals(RootFix3Mode.LEGACY,RootFix3Mode.parse("SHADOW"));
        assertEquals(RootFix3Mode.EXPERIMENTAL,RootFix3Mode.parse(null));
        var actual=StabilizerSettings.defaults(RootFix3Mode.EXPERIMENTAL);
        assertTrue(actual.authority());assertTrue(actual.regionBatchActive());assertTrue(actual.satGeometryActive());
    }
    @Test void legacyIsTheUntouchedPathAndExperimentalOwnsAuthority(){
        var legacy=StabilizerSettings.defaults(RootFix3Mode.LEGACY);
        assertFalse(legacy.evaluates());assertFalse(legacy.regionBatchActive());
        var exp=StabilizerSettings.defaults(RootFix3Mode.EXPERIMENTAL);
        assertTrue(exp.candidateIntervalNormalAuthority());assertTrue(exp.diagonalFacesAuthority());
        assertTrue(exp.stressParcelsAuthority());assertTrue(exp.partialAuthorityActive());
        var off=StabilizerSettings.disabled(RootFix3Mode.EXPERIMENTAL);
        assertFalse(off.regionBatchActive());assertFalse(off.diagonalFacesAuthority());assertFalse(off.partialAuthorityActive());
        assertEquals(RootFix3Mode.LEGACY,off.withMode(null).mode());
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
        var ev=new RootFix3Evaluator(linearOnly(RootFix3Mode.EXPERIMENTAL,false),false,StabilizerSettings.defaults(RootFix3Mode.LEGACY));
        assertEquals(RootFix3Mode.EXPERIMENTAL,ev.stabilizer().mode(),"the stabilizer follows the evaluator's mode");
        var t=ev.thresholds();
        assertNotNull(t);assertFalse(t.pointClosing(),"rotational closing stays blocked");
        assertTrue(ev.authorityThresholds());
        var legacyGate=new RootFix3Evaluator(linearOnly(RootFix3Mode.EXPERIMENTAL,false),false,StabilizerSettings.disabled(RootFix3Mode.EXPERIMENTAL));
        assertNull(legacyGate.thresholds(),"partial authority off: rootFix3-fix3 refuses as before");
        assertFalse(legacyGate.authorityThresholds());
        var legacy=new RootFix3Evaluator(linearOnly(RootFix3Mode.LEGACY,false),false,StabilizerSettings.defaults(RootFix3Mode.LEGACY));
        assertNull(legacy.thresholds(),"legacy never runs continuous proof");
        assertFalse(legacy.authorityThresholds());
        var full=new RootFix3Evaluator(linearOnly(RootFix3Mode.EXPERIMENTAL,true),false,StabilizerSettings.defaults(RootFix3Mode.EXPERIMENTAL));
        assertTrue(full.thresholds().pointClosing());
    }
    @Test void reportCarriesEveryStabilizerChannel(){
        var ev=new RootFix3Evaluator(linearOnly(RootFix3Mode.LEGACY,false),false,StabilizerSettings.defaults(RootFix3Mode.LEGACY));
        var tags=ev.stabilizerLines().stream().map(l->l[0]).toList();
        assertEquals(List.of("STABILIZER-OBSERVATION","STABILIZER-REGION","STABILIZER-MOTION","STABILIZER-GEOMETRY",
                "STABILIZER-AUTHORITY","STABILIZER-PERF"),tags);
        assertTrue(ev.modeStatus().contains("features=linear="));
        assertTrue(ev.modeStatus().contains(StabilizerSettings.REVISION));
    }
    @Test void recordCountNoLongerRefusesThePair(){
        String dim="minecraft:overworld";
        var pair=GameImpactCredit.Pair.canonical("run",dim,new GameImpactCredit.Owner("PLOT:a",1),new GameImpactCredit.Owner("WORLD:"+dim,1));
        var records=new ArrayList<Contact>();
        for(int i=0;i<RootFix3Evaluator.MAX_NATIVE_PER_PAIR+4;i++)records.add(new Contact(7,-1,100+i,0,-1,0,0,1,0,i,1,0,i,1,0,dim,5,null,null));
        var settings=linearOnly(RootFix3Mode.EXPERIMENTAL,true);
        var stabilized=new RootFix3Evaluator(settings,false,StabilizerSettings.defaults(RootFix3Mode.EXPERIMENTAL));
        stabilized.begin(5,List.of());
        var r=stabilized.evaluate(null,pair,records,5,true,false,true,true);
        assertEquals("PRE_HISTORY_INCOMPLETE",r.reason(),"20 records reach the per-region proof (here: missing PRE history)");
        assertEquals(1,stabilized.ledger().get("STABILIZER-OBSERVATION","RECORDS_OVER_LEGACY_16_EVALUATED"));
        var legacy=new RootFix3Evaluator(settings,false,StabilizerSettings.disabled(RootFix3Mode.EXPERIMENTAL));
        legacy.begin(5,List.of());
        var l=legacy.evaluate(null,pair,records,5,true,false,true,true);
        assertEquals("NATIVE_RECORD_WORK_CAP",l.reason(),"region batch off: rootFix3-fix3 cap unchanged");
        assertEquals(RootFix3Continuity.Verdict.BUDGET_EXHAUSTED,l.verdict());
    }
}
