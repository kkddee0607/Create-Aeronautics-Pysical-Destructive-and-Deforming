package com.physicaldestroydeform.stress;

import com.physicaldestroydeform.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;
import static com.physicaldestroydeform.stress.StressPropagation.*;

class RootFixStressPolicyTest {
    @TempDir Path dir;
    private final Node a=new Node(new Cell("owner",0,0,0),"stone","a",new MaterialProperties(0,255,0,0,false));
    private final Node b=new Node(new Cell("owner",1,0,0),"stone","b",new MaterialProperties(0,255,0,0,false));
    private List<Seed> roots(){return List.of(new Seed(a,100,null),new Seed(b,100,null));}
    private Probe read(Cell c){return c.equals(a.cell())?Probe.solid(a):c.equals(b.cell())?Probe.solid(b):Probe.empty();}
    @Test void s1ReceivesOnceAtDepthOneAndSettlesOriginalReservation(){
        var s=new Session(roots(),Policy.defaults().withRootResponse(true),DamageModel.Settings.defaults(),0);
        s.advance(this::read,0,512);
        assertTrue(s.finished());assertEquals(2,s.plans().size());
        assertTrue(s.plans().stream().allMatch(n->n.depth()==1&&n.incomingQ()==100));
        assertEquals(120,s.ledger().directQ(),1e-9);assertEquals(200,s.ledger().accountedQ(),1e-9);
        assertEquals(200,s.ledger().reservedQ(),1e-9);
    }
    @Test void s0RemainsUnchanged(){
        var s=new Session(roots(),Policy.defaults(),DamageModel.Settings.defaults(),0);s.advance(this::read,0,512);
        assertTrue(s.finished());assertTrue(s.plans().isEmpty());assertEquals(200,s.ledger().unusedQ(),1e-9);
    }
    @Test void s1ReservationRoundTripsWithoutChangingS0Format() throws Exception {
        var r=new StressReservationJournal.Reservation("rootfix",1,0,Policy.defaults().withRootResponse(true),DamageModel.Settings.defaults(),roots());
        var j=new StressReservationJournal(dir);j.reserve(r);
        var loaded=new StressReservationJournal(dir).get("rootfix");assertEquals(r,loaded.reservation());
        var session=r.resumePlanning(0);session.advance(this::read,0,512);j.seal("rootfix",session);
        var sealed=new StressReservationJournal(dir).get("rootfix");
        assertEquals(session.plans(),sealed.plans());assertEquals(session.ledger(),sealed.ledger());
        var legacy=new StressReservationJournal.Reservation("legacy",1,0,Policy.defaults(),DamageModel.Settings.defaults(),roots());
        j.reserve(legacy);assertEquals(legacy,new StressReservationJournal(dir).get("legacy").reservation());
    }
}
