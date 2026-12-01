package com.physicaldestroydeform.collision;

import com.physicaldestroydeform.diagnostics.NativeCollisionTelemetry.Contact;
import com.physicaldestroydeform.diagnostics.NativeCollisionTelemetry.OwnerFrame;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static com.physicaldestroydeform.collision.SuperFixBilateralSurfaceTest.*;

class RootFixFeatureTest {
    private static Contact oblique(Contact c) {
        double v=Math.sqrt(.5);
        return new Contact(c.idA(),c.idB(),c.rawImpactScalar(),v,v,0,-v,-v,0,
                c.contactAX(),c.contactAY(),c.contactAZ(),c.contactBX(),c.contactBY(),c.contactBZ(),
                DIM,5,new OwnerFrame(ID,POSE),null,false,c.runtimeStamp(),1);
    }
    @Test void obliqueWitnessUsesActualFaceForExactExpansion(){
        var shapes=reader(false,false);
        var frames=contacts(false,0).stream().map(RootFixFeatureTest::oblique)
                .map(c->BilateralContactSurface.fromRecord(PAIR,c,5,List.of(),shapes)).toList();
        assertTrue(frames.stream().allMatch(Objects::nonNull));
        assertEquals(25,BilateralContactSurface.reconstructAll(frames,shapes,32768).matches().size());
    }
    @Test void obliquePatchHasActualFaceAndDoesNotNeedDominantNormal(){
        var c=oblique(contacts(false,0).getFirst());
        var f=BilateralContactSurface.patchFrame(PAIR,c,5,reader(false,false));
        assertNotNull(f);assertEquals(-1,f.inwardA().y());assertEquals(1,f.inwardB().y());
        assertEquals(0,f.inwardA().x());
    }
    @Test void separatedSurfacesDoNotBecomeExactContact(){
        var shapes=reader(false,false);
        var source=oblique(contacts(false,0).getFirst());
        var displaced=new FrameMath.Pose(new FrameMath.Vec(0,-.2,0),ZERO,new FrameMath.Vec(1,1,1),0,0,0,1);
        var c=new Contact(source.idA(),source.idB(),source.rawImpactScalar(),source.ax(),source.ay(),source.az(),source.bx(),source.by(),source.bz(),source.contactAX(),source.contactAY(),source.contactAZ(),source.contactBX(),source.contactBY(),source.contactBZ(),DIM,5,new OwnerFrame(ID,displaced),null,false,source.runtimeStamp(),1);
        var f=BilateralContactSurface.fromRecord(PAIR,c,5,List.of(),shapes);
        assertTrue(BilateralContactSurface.reconstruct(f,shapes,32768).matches().isEmpty());
    }
}
