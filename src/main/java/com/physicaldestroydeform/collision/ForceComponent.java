package com.physicaldestroydeform.collision;

import com.physicaldestroydeform.collision.FrameMath.Vec;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** PDD 0.6.1-stabilizerFix (IDS 1.0.13 §43.10): one directional F component arriving at a
 * target. Components of different directions are kept apart; they are never cancelled
 * into one net force for DAMAGE purposes.
 *
 * <ul>
 *   <li>Same-direction components may merge.</li>
 *   <li>Opposite components cancel only in the net MOVE direction; their compression
 *       ({@link Resolution#compressionF()}) stays a damage budget within the issued F.</li>
 *   <li>Grid deformation needs ONE agreed direction; mixed directions withhold it.</li>
 * </ul>
 * The live regional F graph ({@link ForcePropagation}) already routes these components
 * independently; this record exposes the same contract for compression accounting. */
public record ForceComponent(ImpactToken origin,GameImpactCredit.Target target,Vec direction,double remainingF,int depth) {
    /** Unchanged legacy agreement bound for one direction (cos ~ 11.5 degrees). */
    public static final double SAME_DIRECTION_COS=.98;
    public ForceComponent {
        Objects.requireNonNull(target);
        if(!Double.isFinite(remainingF)||remainingF<0||depth<0)throw new IllegalArgumentException("invalid F component");
        if(direction!=null)direction=direction.unit();
    }
    public record Resolution(double totalF,Vec net,double netF,double compressionF,Vec deformationDirection,int directions) {}
    /** Resolves the components of ONE target. {@code totalF} is the damage-relevant sum;
     * {@code netF} only describes motion. Unknown directions add damage but no direction. */
    public static Resolution resolve(List<ForceComponent> components){
        double total=0;Vec net=new Vec(0,0,0);
        var groups=new ArrayList<Vec>();boolean unknown=false;
        for(var c:components){
            if(c==null)continue;
            total+=c.remainingF();
            if(c.direction()==null){if(c.remainingF()>0)unknown=true;continue;}
            net=net.plus(c.direction().times(c.remainingF()));
            boolean merged=false;
            for(var g:groups)if(g.dot(c.direction())>=SAME_DIRECTION_COS){merged=true;break;}
            if(!merged&&c.remainingF()>0)groups.add(c.direction());
        }
        double netF=Math.sqrt(net.squareLength());
        double directional=0;for(var c:components)if(c!=null&&c.direction()!=null)directional+=c.remainingF();
        double compression=Math.max(0,directional-netF);
        Vec deform=!unknown&&groups.size()==1&&netF>0?net.unit():null;
        return new Resolution(total,netF>0?net.unit():null,netF,compression,deform,groups.size()+(unknown?1:0));
    }

}
