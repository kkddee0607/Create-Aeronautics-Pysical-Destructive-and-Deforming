package com.physicaldestroydeform.collision;

import com.physicaldestroydeform.collision.ImpactAuthority.Feature;
import com.physicaldestroydeform.collision.ImpactBudgetLedger.Status;
import com.physicaldestroydeform.collision.ImpactBudgetLedger.Use;
import org.junit.jupiter.api.Test;
import java.util.EnumSet;
import static com.physicaldestroydeform.collision.GameImpactCredit.*;
import static org.junit.jupiter.api.Assertions.*;

/** stabilizerFix (IDS 1.0.13 §43.9): per-feature authority and the once-only F/Q budget. */
class ImpactAuthorityLedgerTest {
    private static final String DIM="minecraft:overworld";
    private static final Pair PP=Pair.canonical("run",DIM,new Owner("PLOT:a",1),new Owner("PLOT:b",1));
    private static ImpactToken token(long tick){return ImpactToken.of(PP,"r1",1,tick,0);}

    @Test void missingDirectionKeepsDirectDamageAndUndirectedStressOnly(){
        var a=new ImpactAuthority(true,true,true,false,false,true);
        assertTrue(a.directionOnlyMissing());
        assertEquals(EnumSet.of(Feature.DIRECT_DAMAGE,Feature.BREAK,Feature.UNDIRECTED_STRESS),a.allowed());
        assertFalse(a.allows(Feature.DIRECTIONAL_FORCE));assertFalse(a.allows(Feature.GRID_DEFORMATION));
        assertTrue(a.withDirection(true).allows(Feature.GRID_DEFORMATION));
        assertFalse(a.withDirection(true).allows(Feature.CROSS_OWNER_TRANSFER),"transfer needs its own proof");
        assertTrue(a.withDirection(true).withTransfer(true).allows(Feature.CROSS_OWNER_TRANSFER));
    }
    @Test void unprovedImpactBudgetOrTargetAuthorizesNothing(){
        assertTrue(ImpactAuthority.NONE.allowed().isEmpty());
        assertTrue(new ImpactAuthority(false,true,true,true,true,true).allowed().isEmpty());
        assertTrue(new ImpactAuthority(true,false,true,true,true,true).allowed().isEmpty());
        assertTrue(new ImpactAuthority(true,true,false,true,true,true).allowed().isEmpty());
        assertFalse(new ImpactAuthority(true,true,true,true,false,false).allows(Feature.BREAK),"break needs mutation safety");
    }
    @Test void tokenIssuesOnceAndDuplicatesAreRefused(){
        var l=new ImpactBudgetLedger();
        assertEquals(Status.ISSUED,l.issueOnce(token(10),5000,40));
        assertEquals(Status.DUPLICATE_TOKEN,l.issueOnce(token(10),5000,40));
        assertEquals(1,l.duplicates());
        assertEquals(Status.ISSUED,l.issueOnce(token(11),5000,40),"a different native tick is a different token");
        assertEquals(Status.INVALID_AMOUNT,l.issueOnce(token(12),5000,Double.NaN));
    }
    @Test void sharedBudgetInvariantHoldsThroughReserveAndSettle(){
        var l=new ImpactBudgetLedger();var t=token(10);l.issueOnce(t,5000,100);
        var damage=l.reserveDamage(t,"0,0,0",60).reservation();
        var stress=l.reserve(t,Use.STRESS,"s",25).reservation();
        var deform=l.reserveDeformation(t,"0,0,0",15).reservation();
        assertEquals(Status.INSUFFICIENT_BUDGET,l.reservePropagation(t,"route",1).status(),"all Q already reserved");
        assertEquals(Status.ISSUED,l.settle(damage,55,5,false));
        assertEquals(Status.ALREADY_SETTLED,l.settle(damage,55,5,false),"a receipt is final and single");
        assertEquals(Status.ISSUED,l.settle(stress,10,0,true));
        assertEquals(Status.ISSUED,l.settle(deform,0,0,false));
        var s=l.snapshot(t);
        assertEquals(100,s.issued(),1e-9);assertEquals(s.issued(),s.accounted(),1e-9);
        assertEquals(65,s.consumed(),1e-9);assertEquals(5,s.absorbed(),1e-9);assertEquals(15,s.pending(),1e-9);assertEquals(15,s.unused(),1e-9);
        assertEquals(55,s.consumedByUse().get(Use.DAMAGE),1e-9);
    }
    @Test void invalidReceiptReturnsTheWholeReservationUnspent(){
        var l=new ImpactBudgetLedger();var t=token(10);l.issueOnce(t,1,10);
        var r=l.reserveRegion(t,"r",10).reservation();
        assertEquals(Status.INVALID_AMOUNT,l.settle(r,11,0,false));
        var s=l.snapshot(t);assertEquals(10,s.unused(),1e-9);assertEquals(0,s.consumed(),1e-9);assertEquals(0,s.reserved(),1e-9);
    }
    @Test void groundedTransferDrawsOnTheOriginBudgetOnly(){
        var l=new ImpactBudgetLedger();var origin=token(10);l.issueOnce(origin,8000,50);
        var transfer=l.reserveTransfer(origin,"B-WORLD-persistent",20);
        assertTrue(transfer.ok());
        assertEquals(Status.ISSUED,l.settleTransfer(transfer.reservation(),20));
        assertEquals(1,l.size(),"the receiving persistent contact issued no second budget");
        assertEquals(20,l.snapshot(origin).consumedByUse().get(Use.TRANSFER),1e-9);
        assertEquals(Status.UNKNOWN_TOKEN,l.reserveTransfer(token(99),"x",1).status());
    }
    @Test void ownerChangeReturnsOpenReservationsAndBlocksFurtherDraws(){
        var l=new ImpactBudgetLedger();var t=token(10);l.issueOnce(t,1,30);
        l.reserveDamage(t,"x",10);
        l.invalidateOwner("PLOT:b");
        var s=l.snapshot(t);
        assertEquals(30,s.unused(),1e-9);assertEquals(0,s.available(),1e-9);
        assertEquals(Status.INSUFFICIENT_BUDGET,l.reserveDamage(t,"x",1).status());
        assertFalse(t.ownersMatch(Pair.canonical("run",DIM,new Owner("PLOT:a",1),new Owner("PLOT:b",2))));
        assertTrue(t.ownersMatch(PP));
    }
    @Test void capacityEvictsOnlySettledTokens(){
        var l=new ImpactBudgetLedger();
        for(int i=0;i<ImpactBudgetLedger.MAX_TOKENS;i++){l.issueOnce(token(i),1,1);}
        assertEquals(Status.CAPACITY,l.issueOnce(token(-0L+ImpactBudgetLedger.MAX_TOKENS),1,1));
        l.closeFree(token(0));
        assertEquals(Status.ISSUED,l.issueOnce(token(ImpactBudgetLedger.MAX_TOKENS+1),1,1));
        assertFalse(l.issued(token(0)));
        assertThrows(IllegalArgumentException.class,()->ImpactToken.of(PP," ",0,0,0));
    }
}
