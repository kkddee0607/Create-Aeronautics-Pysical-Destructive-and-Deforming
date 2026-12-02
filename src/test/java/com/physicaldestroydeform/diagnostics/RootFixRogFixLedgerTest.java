package com.physicaldestroydeform.diagnostics;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** rootFix-rogFix rejection ledger: session totals, bounded keys, ordered summary. */
class RootFixRogFixLedgerTest {
    @Test void countsPerRuleAndReasonAndSummarisesInDescendingOrder(){
        var s=new RogTrace.State("s",64,8,1,100);s.begin(1);
        s.reject("PRE_GAP","NO_POSITIVE_GAP:OVERLAP_AT_PRE");
        s.reject("PRE_GAP","NO_POSITIVE_GAP:WITHIN_1_32_AT_PRE");
        s.reject("PRE_GAP","NO_POSITIVE_GAP:WITHIN_1_32_AT_PRE");
        s.reject("APPROACH","RESTING_0_TO_0.05");
        assertEquals(2,s.rejected("PRE_GAP","NO_POSITIVE_GAP:WITHIN_1_32_AT_PRE"));
        assertEquals(1,s.rejected("APPROACH","RESTING_0_TO_0.05"));
        var summary=s.rejectionSummary();
        assertEquals(java.util.List.of("PRE_GAP","APPROACH"),java.util.List.copyOf(summary.keySet()));
        assertEquals("total=3 reasons={NO_POSITIVE_GAP:WITHIN_1_32_AT_PRE:2,NO_POSITIVE_GAP:OVERLAP_AT_PRE:1}",summary.get("PRE_GAP"));
        // Session totals survive tick changes (they are not per-window counters).
        s.begin(2);s.reject("APPROACH","RESTING_0_TO_0.05");
        assertEquals(2,s.rejected("APPROACH","RESTING_0_TO_0.05"));
    }
    @Test void keysAreBoundedAndOverflowIsCountedNotDropped(){
        var s=new RogTrace.State("s",64,8,1,100);s.begin(1);
        for(int i=0;i<RogTrace.MAX_REJECTION_KEYS+50;i++)s.reject("REGION","V"+i);
        assertTrue(s.rejections.size()<=RogTrace.MAX_REJECTION_KEYS);
        assertTrue(s.rejected("REGION","OTHER_REASONS")>=50);
        assertTrue(s.rejectionOverflow>=50);
        long total=0;for(var c:s.rejections.values())total+=c[0];
        assertEquals(RogTrace.MAX_REJECTION_KEYS+50,total);
    }
    @Test void blankAndOversizedLabelsAreNormalised(){
        var s=new RogTrace.State("s",64,8,1,100);s.begin(1);
        s.reject(null,null);s.reject(" ","");
        assertEquals(2,s.rejected("UNKNOWN_RULE","UNSPECIFIED"));
        s.reject("CREDIT","x".repeat(500));
        assertEquals(1,s.rejected("CREDIT","x".repeat(120)));
    }
    @Test void publicEntryPointsAreSafeWithoutAServerSession(){
        // No RogTrace.start(): the ledger must be a no-op, never an exception.
        assertFalse(RogTrace.rejectEnabled());
        RogTrace.reject("CREDIT","APPROVED");
    }
}
