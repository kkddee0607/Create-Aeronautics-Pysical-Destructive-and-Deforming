package com.physicaldestroydeform.stress;

import java.util.*;
import java.nio.file.*;
import java.io.IOException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;
import static com.physicaldestroydeform.stress.StressPropagation.*;
import static com.physicaldestroydeform.stress.StressRuntimeProtocolTest.*;

class FixCommitTest {
    @TempDir Path dir;
    private static Policy policy(){return Policy.defaults().withRootResponse(true).withParcelMerge(true).withRootBoundary(true);}
    @Test void t25FrozenOriginAfterRemoval()throws Exception{
        var j=new StressReservationJournal(dir);
        var r=reservation("frozen",policy());j.reserve(r);
        j.snapshot("frozen",Map.of(node(0).cell(),Probe.solid(node(0)),node(1).cell(),Probe.solid(node(1))));
        var saved=new StressReservationJournal(dir).get("frozen");
        var graph=saved.snapshot();
        var s=r.resumePlanning(101);s.advance(c->graph.getOrDefault(c,Probe.empty()),101,512);
        assertEquals(node(1),s.plans().getFirst().node());assertEquals(100,s.ledger().accountedQ(),1e-8);
    }
    @Test void t26BeforeFullPlan()throws Exception{
        var j=new StressReservationJournal(dir);var r=reservation("early",policy());j.reserve(r);
        var s=r.resumePlanning(100);var graph=new TreeMap<Cell,Probe>();
        s.advance(c->graph.computeIfAbsent(c,k->line(8).read(k)),100,1);
        assertTrue(s.rootsExpanded());assertFalse(s.finished());j.sealProgress("early",s,graph);
        var after=new StressReservationJournal(dir).get("early");
        assertFalse(after.holdsOrigins());assertEquals(graph,after.snapshot());assertTrue(after.ledger().pendingQ()>0);
    }
    @Test void t29OnlyMissingSideRegisters()throws Exception{
        var a=reservation("world",policy());var b=reservation("plot",policy());
        var pending=new CommitOutbox(dir);pending.stage(List.of(a,b));
        var j=new StressReservationJournal(dir);assertTrue(j.reserve(a));
        var restart=new CommitOutbox(dir);var file=restart.next();var pair=restart.read(file);
        var recovered=new StressReservationJournal(dir);assertFalse(recovered.reserve(pair.getFirst()));assertTrue(recovered.reserve(pair.getLast()));
        restart.finish(file);assertNull(new CommitOutbox(dir).next());
    }
    @Test void t30DuplicateAfterRestart()throws Exception{
        var r=reservation("once",policy());var j=new StressReservationJournal(dir);j.reserve(r);
        var s=r.resumePlanning(100);s.advance(line(1),100,512);j.seal("once",s);
        var restored=new StressReservationJournal(dir);
        assertFalse(restored.reserve(r));assertEquals(100,restored.get("once").ledger().accountedQ(),1e-9);
    }
    @Test void t31TruncatedPairNeverPartiallyLoads()throws Exception{
        var box=new CommitOutbox(dir);var f=box.stage(List.of(reservation("a",policy()),reservation("b",policy())));
        var data=Files.readAllBytes(f);Files.write(f,Arrays.copyOf(data,data.length-1));
        assertThrows(IOException.class,()->box.read(f));assertTrue(Files.exists(f));
    }
}
