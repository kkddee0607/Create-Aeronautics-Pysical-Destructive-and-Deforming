package com.physicaldestroydeform.stress;
import org.junit.jupiter.api.Test;
import com.physicaldestroydeform.diagnostics.LogSelection;
import static org.junit.jupiter.api.Assertions.*;
final class StressPropagationTest {
    @Test void diamond(){StressPropagationSelfTest.diamond();}
    @Test void cycle(){StressPropagationSelfTest.cycle();}
    @Test void elasticityOnce(){StressPropagationSelfTest.elasticityOnce();}
    @Test void budgetAndTtl(){StressPropagationSelfTest.budgetAndTtl();}
    @Test void independentRootWait(){StressPropagationSelfTest.independentRootWait();}
    @Test void ownerBoundary(){StressPropagationSelfTest.ownerBoundary();}
    @Test void stale(){StressPropagationSelfTest.stale();}
    @Test void minimumAfterMerge(){StressPropagationSelfTest.minimumAfterMerge();}
    @Test void subthresholdRootsMerge(){StressPropagationSelfTest.subthresholdRootsMerge();}
    @Test void subthresholdParentsMerge(){StressPropagationSelfTest.subthresholdParentsMerge();}
    @Test void direction(){StressPropagationSelfTest.direction();}
    @Test void deniedShare(){StressPropagationSelfTest.deniedShare();}
    @Test void stop(){StressPropagationSelfTest.stop();}
    @Test void nodeCap(){StressPropagationSelfTest.nodeCap();}
    @Test void rootIdentity(){StressPropagationSelfTest.rootIdentity();}
    @Test void unbreakable(){StressPropagationSelfTest.unbreakable();}
    @Test void permutationAndTickSlicing(){StressPropagationSelfTest.permutationAndTickSlicing();}
    @Test void randomGraphs(){StressPropagationSelfTest.randomGraphs();}
    @Test void invalidInputs(){StressPropagationSelfTest.invalidInputs();}
    @Test void rootReentryDiagnosticPreservesOriginalLedger(){
        var m=new com.physicaldestroydeform.MaterialProperties(0,1024,0,0,false);
        var a=new StressPropagation.Node(new StressPropagation.Cell("WORLD:test:1",0,0,0),"stone","rev0",m);
        var b=new StressPropagation.Node(a.cell().offset(1,0,0),"stone","rev0",m);
        var s=new StressPropagation.Session(java.util.List.of(new StressPropagation.Seed(a,100,null),new StressPropagation.Seed(b,50,null)),
                StressPropagation.Policy.defaults(),com.physicaldestroydeform.DamageModel.Settings.defaults(),0);
        s.advance(c->c.equals(a.cell())?StressPropagation.Probe.solid(a):c.equals(b.cell())?StressPropagation.Probe.solid(b):StressPropagation.Probe.empty(),0,512);
        var ledger=s.ledger();
        assertTrue(ledger.finished());
        assertEquals(150d,ledger.reservedQ(),1e-9);
        assertEquals(150d,ledger.unusedQ(),1e-9);
        assertEquals(150d,ledger.accountedQ(),1e-9);
        assertEquals(java.util.Map.of(StressPropagation.Unused.LOOP_OR_LATE_UNUSED,150d),ledger.reasons());
        assertEquals(0d,ledger.directQ(),1e-9);
        assertEquals(0d,ledger.pendingQ(),1e-9);
        assertTrue(s.plans().isEmpty());
        // Detailed accounting is opt-in; the physical ledger is not.
        assertEquals(LogSelection.enabled(LogSelection.Channel.STRESS)
                ?java.util.Map.of(StressPropagation.UnusedDetail.ROOT_REENTRY,150d)
                :java.util.Map.of(),s.unusedBreakdown());
    }
}
