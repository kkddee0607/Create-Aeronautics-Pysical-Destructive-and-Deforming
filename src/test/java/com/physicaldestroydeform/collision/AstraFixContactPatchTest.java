package com.physicaldestroydeform.collision;

import com.physicaldestroydeform.DamageModel;
import com.physicaldestroydeform.MaterialProperties;
import com.physicaldestroydeform.diagnostics.NativeCollisionTelemetry.Contact;
import com.physicaldestroydeform.diagnostics.NativeCollisionTelemetry.OwnerFrame;
import java.util.*;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static com.physicaldestroydeform.collision.SuperFixBilateralSurfaceTest.*;

class AstraFixContactPatchTest {
    private static final ContactBatchStamp STAMP=new ContactBatchStamp(new Object(),new Object(),DIM,5,5);
    private static FrameMath.Pose effect(){return new FrameMath.Pose(new FrameMath.Vec(.1,.2,0),ZERO,new FrameMath.Vec(1,1,1),0,0,Math.sin(.025),Math.cos(.025));}
    private static Contact witness(double x,double z,double bx,double bz,long poll,double scalar){
        return new Contact(7,-1,scalar,0,1,0,0,-1,0,x,65,z,bx,65,bz,DIM,5,new OwnerFrame(ID,effect()),null,false,STAMP,poll);
    }
    private static List<Contact> corners(int size){var out=new ArrayList<Contact>();for(double x:new double[]{.1,size-.1})for(double z:new double[]{.1,size-.1})out.add(witness(x,z,x,z,1,3000));return out;}
    private static BilateralContactSurface.ShapeReader surface(int a,int b,boolean ring,boolean unknown){
        return new BilateralContactSurface.ShapeReader(){
            public BilateralContactSurface.Cell get(int side,BlockPos pos){
                int n=side==0?a:b,x=pos.getX(),z=pos.getZ();
                if(pos.getY()!=(side==0?64:65)||x<0||z<0||x>=n||z>=n)return null;
                if(ring&&x>0&&z>0&&x<n-1&&z<n-1||unknown&&side==1&&x==2&&z==2)return null;
                return new BilateralContactSurface.Cell(target(side,x,z),pos,List.of(CUBE));
            }
            public boolean unresolvedCell(int side,BlockPos p){return unknown&&side==1&&p.equals(new BlockPos(2,65,2));}
            public boolean exposed(int side,FrameMath.Vec p,com.physicaldestroydeform.deform.MovePlan.SignedAxes axis){return true;}
        };
    }
    private static ContactFacePatch.Result model(List<Contact> records,BilateralContactSurface.ShapeReader reader,int cap){
        return ContactFacePatch.reconstruct(records.stream().map(c->new ContactFacePatch.Witness(c,BilateralContactSurface.patchFrame(PAIR,c,5))).toList(),reader,cap);
    }
    @Test void rotatedEffectWithIndependentLocalAnchorsRecoversEveryCell(){
        for(int n:new int[]{1,3,5,9}){
            var r=model(corners(n),surface(n,n,false,false),32768);
            assertFalse(r.incomplete());assertEquals(n*n,r.pairs().size(),"size="+n);
            assertTrue(r.pairs().contains(new BilateralContactSurface.Match(target(0,n/2,n/2),target(1,n/2,n/2))));
        }
    }
    @Test void ringDoesNotFillItsHoleAndPartialCounterpartDoesNotExtrapolate(){
        var ring=model(corners(5),surface(5,5,true,false),32768);
        assertEquals(16,ring.pairs().size());assertFalse(ring.incomplete());
        assertEquals(9,model(corners(3),surface(5,3,false,false),32768).pairs().size());
    }
    @Test void sparseAndCollinearEvidenceCannotAuthorizeArea(){
        assertTrue(model(corners(5).subList(0,1),surface(5,5,false,false),32768).pairs().isEmpty());
        var line=List.of(witness(.1,.1,.1,.1,1,3000),witness(2,.1,2,.1,1,3000),witness(4.9,.1,4.9,.1,1,3000));
        assertTrue(model(line,surface(5,5,false,false),32768).pairs().isEmpty());
    }
    @Test void separatePollsCannotCreateOnePatch(){
        var records=corners(5);var split=new ArrayList<Contact>();int i=0;
        for(var c:records)split.add(witness(c.contactAX(),c.contactAZ(),c.contactBX(),c.contactBZ(),++i,3000));
        var r=model(split,surface(5,5,false,false),32768);
        assertFalse(r.incomplete());assertTrue(r.pairs().isEmpty());
    }
    @Test void validScalarVariationDoesNotChangeSamePollGeometry(){
        var records=corners(5);
        var baseline=model(records,surface(5,5,false,false),32768);
        assertFalse(baseline.incomplete());assertEquals(25,baseline.pairs().size());
        // IDS 1.0.13: the scalar is only validated as a finite nonnegative
        // source field, not used as a geometry-group key or a force budget.
        var varied=new ArrayList<Contact>();int i=0;
        double[] scalars={0,0.1,3001,40000};
        for(var c:records)varied.add(witness(c.contactAX(),c.contactAZ(),c.contactBX(),c.contactBZ(),1,scalars[i++]));
        var r=model(varied,surface(5,5,false,false),32768);
        assertFalse(r.incomplete());
        assertEquals(new HashSet<>(baseline.pairs()),new HashSet<>(r.pairs()));
        assertEquals(baseline.pairs().size(),r.pairs().size());
        for(int j=0;j<records.size();j++){
            assertEquals(baseline.coveredA().get(records.get(j)),r.coveredA().get(varied.get(j)));
            assertEquals(baseline.coveredB().get(records.get(j)),r.coveredB().get(varied.get(j)));
        }
    }
    @Test void invalidScalarsCannotSupplyGeometryWitnesses(){
        for(double scalar:new double[]{-1,Double.NaN,Double.POSITIVE_INFINITY,Double.NEGATIVE_INFINITY}){
            var records=new ArrayList<Contact>();
            for(var c:corners(5))records.add(witness(c.contactAX(),c.contactAZ(),c.contactBX(),c.contactBZ(),1,scalar));
            var r=model(records,surface(5,5,false,false),32768);
            assertTrue(r.pairs().isEmpty(),"invalid scalar="+scalar);
        }
    }
    @Test void incompatibleCorrespondenceAndUnloadedCellsCannotCertifyPatch(){
        var records=new ArrayList<>(corners(5));records.set(3,witness(4.9,4.9,3.9,4.9,1,3000));
        assertTrue(model(records,surface(5,5,false,false),32768).pairs().isEmpty());
        var unknown=model(corners(5),surface(5,5,false,true),32768);assertTrue(unknown.incomplete());assertTrue(unknown.pairs().isEmpty());
        var capped=model(corners(5),surface(5,5,false,false),1);assertTrue(capped.incomplete());assertTrue(capped.pairs().isEmpty());
    }
    @Test void fourIndependentAgreeingCornersSurviveOneOutlier(){
        var records=new ArrayList<>(corners(5));records.add(witness(2.1,2.1,3.1,2.1,1,3000));
        var r=model(records,surface(5,5,false,false),32768);
        assertEquals(25,r.pairs().size());assertFalse(r.coveredA().containsKey(records.getLast()));
        Collections.reverse(records);
        assertEquals(new HashSet<>(r.pairs()),new HashSet<>(model(records,surface(5,5,false,false),32768).pairs()));
    }
    @Test void duplicateOutlierDoesNotCreateAdditionalIndependentSupport(){
        var records=new ArrayList<>(corners(5));records.set(3,witness(4.9,4.9,3.9,4.9,1,3000));
        records.add(records.getFirst());records.add(records.getFirst());
        assertTrue(model(records,surface(5,5,false,false),32768).pairs().isEmpty());
    }
    @Test void realDisjointIslandsCannotUseOneHullToBridgeGap(){
        var reader=new BilateralContactSurface.ShapeReader(){
            public BilateralContactSurface.Cell get(int side,BlockPos p){return p.getX()==2?null:surface(5,5,false,false).get(side,p);}
            public boolean exposed(int side,FrameMath.Vec p,com.physicaldestroydeform.deform.MovePlan.SignedAxes axis){return true;}
        };
        assertTrue(model(corners(5),reader,32768).pairs().isEmpty());
    }
    private static GameImpactCredit.Budget decision(){
        return GameImpactCredit.measured(50_000,5,5,GameImpactCredit.Settings.provisional());
    }
    private static ContactCreditLedger.Grant grant(ContactCreditLedger ledger,GameImpactCredit.Budget decision,List<ContactCreditLedger.Region> regions){
        return ledger.issueContactSeeds(PAIR,decision,ContactCreditLedger.Source.SABLE_POST_EFFECT,regions,0,0,
                (from,x,y,z)->ForcePropagation.Probe.empty(),t->new MaterialProperties(0,255,0,0,false),GameImpactCredit.Settings.provisional(),DamageModel.Settings.defaults(),Map.of(),null,null);
    }
    @Test void integratedLedgerUsesUnionOnceWithTwentyFiveEqualSeedsPerSide(){
        var base=new SableContactRegions.Result(List.of(new ContactCreditLedger.Region(target(0,0,0),target(1,0,0))),SableContactRegions.Status.PROVED,1,1,0,"R2","R2");
        var merged=SableContactRegions.mergePatch(base,model(corners(5),surface(5,5,false,false),32768));
        assertEquals(48,merged.patchSeeds().size());assertEquals(49,merged.regions().size());
        var ledger=new ContactCreditLedger();var d=decision();var g=grant(ledger,d,merged.regions());assertTrue(g.credited(),ledger.lastPropagationFailure());
        for(var side:List.of(g.propagationA(),g.propagationB())){
            assertEquals(25,side.shares().stream().filter(s->s.layer()==0).count());
            for(var share:side.shares())assertEquals(d.peakForce()/2/25,share.allocatedF(),1e-7);
            assertEquals(0,side.directUnresolvedF(),1e-7);
        }
        assertEquals(g.issuedQ(),g.accounted(),1e-6);assertEquals(ContactCreditLedger.Status.DUPLICATE_CAUSE,grant(ledger,d,merged.regions()).status());
    }
    @Test void patchReservationRefinementRequiresSameWitnessEvidence(){
        var c1=witness(.1,.1,.1,.1,1,3000);var c2=witness(.2,.1,.2,.1,1,3000);
        var candidates=List.of(target(0,0,0),target(0,0,1));
        var base=SableContactRegions.collect(PAIR,List.of(c1,c2),(c,owner,budget)->owner.equals(PLOT)?new SableContactRegions.Check(candidates,2):new SableContactRegions.Check(List.of(target(1,0,0)),1));
        assertEquals(2,base.reservedA());var a=Set.copyOf(candidates);
        var pairs=List.of(new BilateralContactSurface.Match(candidates.get(0),target(1,0,0)),new BilateralContactSurface.Match(candidates.get(1),target(1,0,0)));
        var one=SableContactRegions.mergePatch(base,new ContactFacePatch.Result(pairs,Map.of(c1,a),Map.of(),1,false));
        assertEquals(1,one.reservedA());
        var both=SableContactRegions.mergePatch(base,new ContactFacePatch.Result(pairs,Map.of(c1,a,c2,a),Map.of(),1,false));
        assertEquals(0,both.reservedA());
        assertEquals(2,both.patchSeeds().size());
    }
    @Test void modelDoesNotAverageMixedOpposingElasticity(){
        var a=target(0,1,1);var b=target(1,1,1);var c=target(1,1,2);
        var regions=List.of(new ContactCreditLedger.Region(target(0,0,0),target(1,0,0)),new ContactCreditLedger.Region(a,null,List.of(b,c),true));
        var d=decision();var g=new ContactCreditLedger().issueContactSeeds(PAIR,d,ContactCreditLedger.Source.SABLE_POST_EFFECT,regions,0,0,
                (from,x,y,z)->ForcePropagation.Probe.empty(),t->new MaterialProperties(0,255,0,t.equals(c)?100:0,false),GameImpactCredit.Settings.provisional(),DamageModel.Settings.defaults(),Map.of(),null,null);
        assertTrue(g.credited());assertEquals(d.peakForce()/4,g.propagationA().directUnresolvedF(),1e-7);
        assertTrue(g.propagationA().shares().stream().noneMatch(v->v.target().equals(a)));
        assertEquals(g.issuedQ(),g.accounted(),1e-6);
    }
    
    @Test void exactAuthorizationDoesNotExecuteGamePatchBeforeSeal(){
        var base=new SableContactRegions.Result(roots(),SableContactRegions.Status.PROVED,1,1,0,"R2","R2");
        int[] calls={0,0};var p=new SableContactRegions.Prepared(base,()->{calls[0]++;return base;},r->{calls[1]++;return r;});
        assertSame(base,p.exact());assertArrayEquals(new int[]{1,0},calls);assertSame(base,p.expand());assertSame(base,p.expand());assertArrayEquals(new int[]{1,1},calls);
    }
    @Test void geometryOnlyWitnessesCanRestoreAuthorizedComponentButCannotAuthorizeIt(){
        var records=corners(5);var w=records.stream().map(c->new ContactFacePatch.Witness(c,BilateralContactSurface.patchFrame(PAIR,c,5),1)).toList();
        assertEquals(25,ContactFacePatch.reconstruct(w,surface(5,5,false,false),32768,Set.of(records.getFirst())).pairs().size());
        assertTrue(ContactFacePatch.reconstruct(w,surface(5,5,false,false),32768,Set.of()).pairs().isEmpty());
    }
    @Test void coverageFromAnotherRegionCannotCompleteAnAuthorizedPatch(){
        var records=corners(5);var w=records.stream().map(c->new ContactFacePatch.Witness(c,BilateralContactSurface.patchFrame(PAIR,c,5),c.equals(records.getFirst())?1:2)).toList();
        assertTrue(ContactFacePatch.reconstruct(w,surface(5,5,false,false),32768,Set.of(records.getFirst())).pairs().isEmpty());
    }
    @Test void twoOutliersDoNotEraseSixAgreeingAnchors(){
        var r=new ArrayList<>(corners(5));r.add(witness(.1,2.1,.1,2.1,1,3000));r.add(witness(4.9,2.1,4.9,2.1,1,3000));
        r.add(witness(1.1,1.1,2.1,1.1,1,3000));r.add(witness(3.1,3.1,2.1,3.1,1,3000));
        var fit=model(r,surface(5,5,false,false),32768);assertEquals(25,fit.pairs().size());
        assertFalse(fit.coveredA().containsKey(r.get(6)));assertFalse(fit.coveredA().containsKey(r.get(7)));
    }
    @Test void sixtyFourAnchorsLeaveRoomForTripleModels(){
        var records=new ArrayList<Contact>();
        for(int x=0;x<8;x++)for(int z=0;z<8;z++){
            double offset=x==z&&x>=2&&x<=5?.25:0;
            records.add(witness(x+.5,z+.5,x+.5+offset,z+.5,1,3000));
        }
        var r=model(records,surface(8,8,false,false),32768);
        assertEquals(64,r.pairs().size(),r.outcomes().toString());
        int leave=r.outcomes().getOrDefault("PATCH_TRIAL_LEAVE_ONE_OUT",0);
        int triple=r.outcomes().getOrDefault("PATCH_TRIAL_TRIPLE",0);
        assertTrue(leave>0&&triple>0);assertTrue(leave+triple<=64);
    }
    @Test void partialConsensusRetainsAuthorizedDuplicateWithoutCountingItTwice(){
        var records=new ArrayList<>(corners(5));records.add(witness(2.1,2.1,3.1,2.1,1,3000));
        var c=records.getFirst();
        // Different raw normal, same audited chart and local anchor. The original
        // geometry-only source must not erase the independent authorized source.
        var duplicate=new Contact(c.idA(),c.idB(),c.rawImpactScalar(),0,.999,0,0,-.999,0,
                c.contactAX(),c.contactAY(),c.contactAZ(),c.contactBX(),c.contactBY(),c.contactBZ(),
                c.dimension(),c.serverTick(),c.frameA(),c.frameB(),c.capSaturated(),c.runtimeStamp(),c.pollId());
        assertNotEquals(c,duplicate);records.add(duplicate);
        var witnesses=records.stream().map(r->new ContactFacePatch.Witness(r,BilateralContactSurface.patchFrame(PAIR,r,5),1)).toList();
        var model=ContactFacePatch.reconstruct(witnesses,surface(5,5,false,false),32768,Set.of(duplicate));
        assertEquals(25,model.pairs().size(),model.outcomes().toString());
        assertTrue(model.coveredA().containsKey(duplicate));assertFalse(model.coveredA().containsKey(records.get(4)));
        Collections.reverse(records);
        var reversed=ContactFacePatch.reconstruct(records.stream().map(r->new ContactFacePatch.Witness(r,BilateralContactSurface.patchFrame(PAIR,r,5),1)).toList(),surface(5,5,false,false),32768,Set.of(duplicate));
        assertEquals(new HashSet<>(model.pairs()),new HashSet<>(reversed.pairs()));
    }
}
