package com.physicaldestroydeform.collision;
import java.util.*;
import net.minecraft.core.BlockPos;
import com.physicaldestroydeform.MaterialProperties;
import com.physicaldestroydeform.DamageModel;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class PartialSurfaceMomentumTest {
    @Test void unreadableCellKeepsVerifiedPairsAndReservesTheFrontier(){
        var found=SuperFixBilateralSurfaceTest.surface(false,true,true,0);
        assertTrue(found.incomplete());
        assertFalse(found.matches().isEmpty(),"verified pairs of the stopped component are kept");
        assertTrue(found.matches().size()<25);
        assertTrue(found.partialReservedA()>0&&found.partialReservedB()>0);
        assertTrue(found.partialComponents()>0);
        var centreB=SuperFixBilateralSurfaceTest.target(1,2,2);
        assertTrue(found.matches().stream().noneMatch(m->centreB.equals(m.b())),"an unreadable cell is never paid");
    }
    @Test void partialComponentFIsSpreadAndUnresolvedShareIsNotRedistributed(){
        var found=SuperFixBilateralSurfaceTest.surface(false,true,true,0);
        var regions=SableContactRegions.mergeBilateralPairs(SuperFixBilateralSurfaceTest.roots(),found.matches());
        var decision=GameImpactCredit.measured(50_000,5,5,GameImpactCredit.Settings.provisional());
        var pair=SuperFixBilateralSurfaceTest.PAIR;
        var ledger=new ContactCreditLedger();
        var grant=ledger.issueContactSeeds(pair,decision,ContactCreditLedger.Source.SABLE_POST_EFFECT,regions,found.partialReservedA(),found.partialReservedB(),
                (from,x,y,z)->ForcePropagation.Probe.empty(),t->new MaterialProperties(0,255,0,0,false),
                GameImpactCredit.Settings.provisional(),DamageModel.Settings.defaults(),Map.of(),null,null);
        assertTrue(grant.credited(),ledger.lastPropagationFailure());
        var seeds=grant.propagationA().shares().stream().filter(s->s.layer()==0).mapToDouble(ForcePropagation.Share::allocatedF).toArray();
        assertTrue(seeds.length>4,"more than the four Native corner records receive F");
        double max=Arrays.stream(seeds).max().orElseThrow(),mean=Arrays.stream(seeds).average().orElseThrow();
        assertTrue(max<=1.5*mean,"corner concentration "+max/mean);
        assertTrue(grant.propagationA().directUnresolvedF()>0,"the frontier share stays unresolved");
        assertEquals(grant.issuedQ(),grant.accounted(),1e-5);
    }



    // bilateral overlap verified (a subset of the fully explored face), never an unknown/uncertain cell,
    // keeps earlier closed components and existing Native evidence, and reserves the unexplored frontier.
    private static void assertVerifiedPartial(BilateralContactSurface.Result partial,BilateralContactSurface.Result full){
        assertTrue(partial.incomplete(),partial.gate());
        assertFalse(full.incomplete(),full.gate());
        assertFalse(partial.matches().isEmpty(),"verified pairs of the interrupted component are kept");
        assertTrue(full.matches().containsAll(partial.matches()),"only individually verified pairs: "+partial.matches());
        assertTrue(partial.matches().size()<full.matches().size(),"the unexplored part is not invented");
        assertTrue(partial.partialComponents()>0);
        assertTrue(partial.partialReservedA()>=1&&partial.partialReservedB()>=1,"frontier reserved as unresolved shares");
    }
    @Test void OverflowPublishesOnlyVerifiedPairsAndReservesTheFrontier(){

        var partial=BilateralContactSurface.reconstruct(OriginFixSurfaceTest.frame(.5,.5,0),OriginFixSurfaceTest.twoSideReader(5,5),1);
        var full=BilateralContactSurface.reconstruct(OriginFixSurfaceTest.frame(.5,.5,0),OriginFixSurfaceTest.twoSideReader(5,5),32768);
        assertEquals(5,full.matches().size());
        assertVerifiedPartial(partial,full);
    }
    @Test void FailedExpansionKeepsExistingEvidenceAndAddsOnlyVerifiedPairs(){

        var a=OriginFixSurfaceTest.target(0,0,0);var b=OriginFixSurfaceTest.target(1,0,0);
        var base=List.of(new ContactCreditLedger.Region(a,b));
        var partial=BilateralContactSurface.reconstruct(OriginFixSurfaceTest.frame(.5,.5,0),OriginFixSurfaceTest.twoSideReader(5,5),1);
        var merged=SableContactRegions.mergeBilateralPairs(base,partial.matches());
        assertTrue(merged.containsAll(base));
        var verifiedA=new HashSet<GameImpactCredit.Target>();var verifiedB=new HashSet<GameImpactCredit.Target>();
        for(var m:partial.matches()){verifiedA.add(m.a());verifiedB.add(m.b());}
        verifiedA.add(a);verifiedB.add(b);
        for(var r:merged){
            if(r.a()!=null)assertTrue(verifiedA.contains(r.a()),"no pending seed outside verified pairs: "+r);
            if(r.b()!=null)assertTrue(verifiedB.contains(r.b()),"no pending seed outside verified pairs: "+r);
        }
    }
    @Test void InterruptedBudgetPaysOnlyVerifiedPairs(){

        var frame=DuperFixBilateralSurfaceTest.frame(DuperFixBilateralSurfaceTest.IDENTITY);
        var partial=BilateralContactSurface.reconstruct(frame,DuperFixBilateralSurfaceTest.reader(5,5,false,false),4);
        var full=BilateralContactSurface.reconstruct(frame,DuperFixBilateralSurfaceTest.reader(5,5,false,false),32768);
        assertEquals(25,full.matches().size());
        assertVerifiedPartial(partial,full);
        assertTrue(partial.matches().size()<=4,"the pair budget still bounds the published pairs");
    }
    @Test void IncompleteFirstComponentPublishesOnlyVerifiedPairs(){

        var frames=List.of(FinalFixContactSurfaceTest.frame(2.5),FinalFixContactSurfaceTest.frame(.5));
        var partial=BilateralContactSurface.reconstructAll(frames,FinalFixContactSurfaceTest.twoComponents(),2);
        var full=BilateralContactSurface.reconstructAll(frames,FinalFixContactSurfaceTest.twoComponents(),32);
        assertEquals(8,full.matches().size());
        assertVerifiedPartial(partial,full);
        assertTrue(partial.matches().size()<=2);
    }
    @Test void LaterOverflowKeepsTheEarlierClosedComponent(){

        var frames=List.of(FinalFixContactSurfaceTest.frame(.5),FinalFixContactSurfaceTest.frame(2.5));
        var partial=BilateralContactSurface.reconstructAll(frames,FinalFixContactSurfaceTest.twoComponents(),3);
        var full=BilateralContactSurface.reconstructAll(frames,FinalFixContactSurfaceTest.twoComponents(),32);
        assertVerifiedPartial(partial,full);
        assertTrue(partial.matches().contains(new BilateralContactSurface.Match(FinalFixContactSurfaceTest.target(0,0),FinalFixContactSurfaceTest.target(1,0))),
                "the first closed face retains proof");
        assertTrue(partial.matches().size()<=3);
    }
    @Test void UncertainExteriorIsNeverPublishedOrCachedAsNoncontact(){

        var known=FinalFixContactSurfaceTest.twoComponents();
        var reader=new BilateralContactSurface.ShapeReader(){
            boolean unknown;
            public BilateralContactSurface.Cell get(int side,BlockPos p){return known.get(side,p);}
            public boolean exposed(int side,FrameMath.Vec p,com.physicaldestroydeform.deform.MovePlan.SignedAxes axis){
                if(p.x()>3&&p.x()<4){unknown=true;return false;}return true;
            }
            public boolean takeUncertainExterior(){boolean b=unknown;unknown=false;return b;}
        };
        var frames=List.of(FinalFixContactSurfaceTest.frame(.5),FinalFixContactSurfaceTest.frame(2.5),FinalFixContactSurfaceTest.frame(4.5));
        var partial=BilateralContactSurface.reconstructAll(frames,reader,32);
        var full=BilateralContactSurface.reconstructAll(frames,known,32);
        assertVerifiedPartial(partial,full);
        var uncertainA=FinalFixContactSurfaceTest.target(0,3);var uncertainB=FinalFixContactSurfaceTest.target(1,3);
        assertTrue(partial.matches().stream().noneMatch(m->m.a().equals(uncertainA)||m.b().equals(uncertainB)),
                "an uncertain exterior is neither published nor treated as known noncontact");
        assertTrue(partial.matches().contains(new BilateralContactSurface.Match(FinalFixContactSurfaceTest.target(0,0),FinalFixContactSurfaceTest.target(1,0))));
    }
    @Test void UnknownShapeKeepsTheCertifiedNativeCornerPairs(){

        var partial=SuperFixBilateralSurfaceTest.surface(false,true,true,0);
        var full=SuperFixBilateralSurfaceTest.surface(false,false,false,0);
        assertEquals(25,full.matches().size());
        assertVerifiedPartial(partial,full);
        var unknown=SuperFixBilateralSurfaceTest.target(1,2,2);
        assertTrue(partial.matches().stream().noneMatch(m->m.b().equals(unknown)),"the unknown cell is never paired");
        var merged=SableContactRegions.mergeBilateralPairs(SuperFixBilateralSurfaceTest.roots(),partial.matches());
        assertTrue(merged.containsAll(SuperFixBilateralSurfaceTest.roots()),"certified Native corner pairs are not replaced");
        assertTrue(merged.stream().noneMatch(r->unknown.equals(r.b())));
    }

    // ---------------- Mode gating ----------------
}
