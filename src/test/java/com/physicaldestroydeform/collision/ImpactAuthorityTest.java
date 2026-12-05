package com.physicaldestroydeform.collision;

import com.physicaldestroydeform.collision.ImpactAuthority.Feature;
import org.junit.jupiter.api.Test;
import java.util.EnumSet;
import static org.junit.jupiter.api.Assertions.*;

/** stabilizerFix (IDS 1.0.13 §43.9): per-feature authority. */
class ImpactAuthorityTest {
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

}
