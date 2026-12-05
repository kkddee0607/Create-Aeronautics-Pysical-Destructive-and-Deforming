package com.physicaldestroydeform.stress;

import com.physicaldestroydeform.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;
import static com.physicaldestroydeform.stress.StressPropagation.*;

/** stabilizerFix (IDS 1.0.13 §43.11): S2 parcel re-entry and journal v6. */
class StabilizerStressParcelTest {
    @Test void newRuntimeReservationsUseS2WithoutCollisionModeSwitches() {
        var policy = StressRuntime.configuredPolicy();
        assertTrue(policy.rootResponse());
        assertTrue(policy.parcelMerge());
    }

    @TempDir Path dir;
    private static Node node(int x,String id){return new Node(new Cell("owner",x,0,0),"stone",id,new MaterialProperties(0,255,0,0,false));}
    private final Node a=node(0,"a"),b=node(1,"b"),c=node(2,"c");
    private Probe line(Cell cell){
        for(Node n:List.of(a,b,c))if(n.cell().equals(cell))return Probe.solid(n);
        return Probe.empty();
    }
    private Probe pair(Cell cell){return cell.equals(a.cell())?Probe.solid(a):cell.equals(b.cell())?Probe.solid(b):Probe.empty();}
    private Session run(Policy p,java.util.function.Function<Cell,Probe> world){
        var s=new Session(List.of(new Seed(a,100,null)),p,DamageModel.Settings.defaults(),0);
        s.advance(world::apply,0,512);assertTrue(s.finished());return s;
    }

    @Test void parcelReentryReachesAnUnvisitedReceiverAndConservesQ(){
        var legacy=run(Policy.defaults(),this::line);
        var parcel=run(Policy.defaults().withParcelMerge(true),this::line);
        double legacyLoop=legacy.ledger().reasons().getOrDefault(Unused.LOOP_OR_LATE_UNUSED,0d);
        double parcelLoop=parcel.ledger().reasons().getOrDefault(Unused.LOOP_OR_LATE_UNUSED,0d);
        assertTrue(legacyLoop>0,"the S0 line loses the back-edge share");
        assertTrue(parcelLoop<legacyLoop,"S2 re-delivers it to C instead");
        assertTrue(parcel.parcelDeliveredQ()>0);assertTrue(parcel.parcelCount()>0);
        assertEquals(parcel.ledger().reservedQ(),parcel.ledger().accountedQ(),1e-9,"no Q created or lost");
        assertEquals(0,parcel.ledger().pendingQ(),1e-9);
        assertEquals(0,legacy.parcelDeliveredQ(),0,"S0/S1 never create parcels");
    }
    @Test void parcelWithoutAReceiverFallsBackToTheLegacyLoopClosure(){
        var legacy=run(Policy.defaults(),this::pair);
        var parcel=run(Policy.defaults().withParcelMerge(true),this::pair);
        assertEquals(legacy.ledger(),parcel.ledger(),"a two-block line has no other receiver: identical result");
        assertEquals(0,parcel.parcelCount());
    }
    @Test void policyLabelsAndCompatibility(){
        assertEquals("S0",Policy.defaults().label());
        assertEquals("S1+S2_PARCEL",Policy.defaults().withRootResponse(true).withParcelMerge(true).label());
        assertTrue(Policy.defaults().withParcelMerge(true).withRootResponse(true).parcelMerge(),"withRootResponse keeps S2");
        assertFalse(Policy.defaults().parcelMerge());
    }
    @Test void journalV6RoundTripsAndOlderFormatsStayReadable() throws Exception {
        var seeds=List.of(new Seed(a,100,null));
        var s2=new StressReservationJournal.Reservation("s2",1,0,Policy.defaults().withParcelMerge(true),DamageModel.Settings.defaults(),seeds);
        var s1=new StressReservationJournal.Reservation("s1",1,0,Policy.defaults().withRootResponse(true),DamageModel.Settings.defaults(),seeds);
        var s0=new StressReservationJournal.Reservation("s0",1,0,Policy.defaults(),DamageModel.Settings.defaults(),seeds);
        var j=new StressReservationJournal(dir);j.reserve(s2);j.reserve(s1);j.reserve(s0);
        var reopened=new StressReservationJournal(dir);
        assertEquals(s2,reopened.get("s2").reservation());
        assertTrue(reopened.get("s2").reservation().policy().parcelMerge(),"a resumed S2 reservation stays S2");
        assertEquals(s1,reopened.get("s1").reservation());assertEquals(s0,reopened.get("s0").reservation());
    }
}
