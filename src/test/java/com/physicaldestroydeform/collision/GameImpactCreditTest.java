package com.physicaldestroydeform.collision;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class GameImpactCreditTest {
    @Test void measuredBudgetHasSingleSourceAndTwoEqualSides(){var b=GameImpactCredit.measured(42,1,10,new GameImpactCredit.Settings(2,2,.25,64));assertTrue(b.credited());assertEquals(10,b.issuedQ());assertEquals(5,b.allocation().sideA());assertEquals(5,b.allocation().sideB());assertEquals(1,b.episodeGeneration());}
    @Test void noDamageForZeroOrSubMinimumRootQ(){for(double f:new double[]{0,2,11.999})assertFalse(GameImpactCredit.measured(f,1,10,GameImpactCredit.Settings.provisional()).credited());assertTrue(GameImpactCredit.measured(12,1,10,GameImpactCredit.Settings.provisional()).credited());}
    @Test void unknownOppositeShareRemainsUnused(){var b=GameImpactCredit.measured(42,1,10,new GameImpactCredit.Settings(2,2,.25,64),true,false);assertEquals(5,b.allocation().sideA());assertEquals(0,b.allocation().sideB());assertEquals(5,b.allocation().unused());}
    @Test void invalidInputsAreNotPhysicalMeasurements(){for(double f:new double[]{-1,Double.NaN,Double.POSITIVE_INFINITY})assertThrows(IllegalArgumentException.class,()->GameImpactCredit.measured(f,1,10,GameImpactCredit.Settings.provisional()));assertThrows(IllegalArgumentException.class,()->GameImpactCredit.measured(100,0,10,GameImpactCredit.Settings.provisional()));}
    @Test void finiteUpperCapRemainsBinding(){var b=GameImpactCredit.measured(1e20,2,10,GameImpactCredit.Settings.provisional());assertEquals(40_000_000,b.peakForce());assertEquals(3_999_999.8,b.issuedQ(),1e-6);assertEquals(b.issuedQ(),b.allocation().total(),1e-6);}
}
