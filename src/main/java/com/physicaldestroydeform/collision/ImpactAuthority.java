package com.physicaldestroydeform.collision;

import java.util.EnumSet;
import java.util.Set;

/** PDD 0.6.1-stabilizerFix (IDS 1.0.13 §43.9): per-feature damage authority.
 *
 * <p>A proved collision with a missing direction proof no longer loses ALL damage: only
 * the features that need the direction are withheld. A collision whose impact, budget or
 * target is not proved still authorizes nothing.</p>
 *
 * <pre>
 * DIRECT_DAMAGE        impact + budget + target
 * BREAK                DIRECT_DAMAGE + mutation safety
 * UNDIRECTED_STRESS    impact + budget + target (StressPropagation.Direction == null)
 * DIRECTIONAL_FORCE    impact + budget + target + direction
 * CROSS_OWNER_TRANSFER DIRECTIONAL_FORCE + transfer proof
 * GRID_DEFORMATION     impact + budget + target + direction + mutation safety
 * </pre> */
public record ImpactAuthority(boolean impactVerified,boolean budgetVerified,boolean targetVerified,
                              boolean directionVerified,boolean transferVerified,boolean mutationVerified) {
    public enum Feature { DIRECT_DAMAGE, BREAK, UNDIRECTED_STRESS, DIRECTIONAL_FORCE, CROSS_OWNER_TRANSFER, GRID_DEFORMATION }
    public static final ImpactAuthority NONE=new ImpactAuthority(false,false,false,false,false,false);

    /** Impact, budget and target: the common base of every feature. */
    public boolean base(){return impactVerified&&budgetVerified&&targetVerified;}
    public boolean allows(Feature f){
        if(!base())return false;
        return switch(f){
            case DIRECT_DAMAGE, UNDIRECTED_STRESS -> true;
            case BREAK -> mutationVerified;
            case DIRECTIONAL_FORCE -> directionVerified;
            case CROSS_OWNER_TRANSFER -> directionVerified&&transferVerified;
            case GRID_DEFORMATION -> directionVerified&&mutationVerified;
        };
    }
    public Set<Feature> allowed(){
        var out=EnumSet.noneOf(Feature.class);
        for(var f:Feature.values())if(allows(f))out.add(f);
        return out;
    }
    /** The direction is the ONLY missing proof: legacy refused the whole impact here. */
    public boolean directionOnlyMissing(){return base()&&!directionVerified;}
    /** An admitted immutable share is not a new budget. Caller has checked owner and live target. */
    public static ImpactAuthority sealedShare(ContactCreditLedger.Grant grant,ContactCreditLedger.Share share,boolean targetVerified,boolean directionVerified){
        if(grant==null||share==null)return NONE;
        boolean allocated=grant.credited()&&grant.ownerFor(share.target())!=null&&Double.isFinite(share.q())&&share.q()>=0;
        return new ImpactAuthority(grant.credited(),allocated,targetVerified,directionVerified,false,false);
    }
    public ImpactAuthority withDirection(boolean verified){return new ImpactAuthority(impactVerified,budgetVerified,targetVerified,verified,transferVerified,mutationVerified);}
    public ImpactAuthority withTransfer(boolean verified){return new ImpactAuthority(impactVerified,budgetVerified,targetVerified,directionVerified,verified,mutationVerified);}
    public ImpactAuthority withMutation(boolean verified){return new ImpactAuthority(impactVerified,budgetVerified,targetVerified,directionVerified,transferVerified,verified);}
    public String brief(){
        return "impact="+impactVerified+",budget="+budgetVerified+",target="+targetVerified+",direction="+directionVerified
                +",transfer="+transferVerified+",mutation="+mutationVerified+",allowed="+allowed();
    }
}
