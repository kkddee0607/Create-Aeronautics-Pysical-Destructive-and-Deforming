package com.physicaldestroydeform.stress;
import com.physicaldestroydeform.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;
import static com.physicaldestroydeform.stress.StressPropagation.*;
class RootBoundaryStressTest {
    @TempDir Path dir;
    private static Node node(int x){return new Node(new Cell("owner",x,0,0),"stone","id"+x,new MaterialProperties(0,255,0,0,false));}
    private static Policy policy(){return Policy.defaults().withRootResponse(true).withParcelMerge(true).withRootBoundary(true);}
    @Test void connectedRootsSendTheirCombinedQOnlyToExterior(){
        Node a=node(0),b=node(1),c=node(2),d=node(3);
        var nodes=List.of(a,b,c,d);var s=new Session(List.of(new Seed(a,10,null),new Seed(b,20,null),new Seed(c,30,null)),policy(),DamageModel.Settings.defaults(),0);
        s.advance(cell->nodes.stream().filter(n->n.cell().equals(cell)).findFirst().map(Probe::solid).orElseGet(Probe::empty),0,512);
        assertTrue(s.finished());assertEquals(60,s.ledger().accountedQ(),1e-9);assertEquals(1,s.ledger().uniqueNodes());
        assertEquals(60,s.plans().getFirst().incomingQ(),1e-9);assertEquals(d,s.plans().getFirst().node());
    }
    @Test void journalPreservesBoundaryPolicy() throws Exception {
        var r=new StressReservationJournal.Reservation("boundary",1,0,policy(),DamageModel.Settings.defaults(),List.of(new Seed(node(0),100,null)));
        var j=new StressReservationJournal(dir);j.reserve(r);assertEquals(r,new StressReservationJournal(dir).get("boundary").reservation());
    }
}
