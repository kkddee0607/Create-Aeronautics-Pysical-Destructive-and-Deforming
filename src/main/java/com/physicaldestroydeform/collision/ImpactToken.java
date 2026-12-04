package com.physicaldestroydeform.collision;

import java.util.Objects;

/** PDD 0.6.1-stabilizerFix (IDS 1.0.13 §43.7): identity of ONE independently proved impact.
 * {@code Pair -> Region -> ContactEpisode -> ImpactToken}. A token can be issued and
 * consumed once; a token is never re-armed. {@code subIndex} separates independent impacts
 * of the same region/tick only when they were proved independent (otherwise 0). */
public record ImpactToken(GameImpactCredit.Pair pair,String region,long episode,long nativeTick,int subIndex,
                          long ownerGenerationA,long ownerGenerationB) implements Comparable<ImpactToken> {
    public ImpactToken {
        Objects.requireNonNull(pair);
        if(region==null||region.isBlank())throw new IllegalArgumentException("unresolved token region");
        if(episode<0||nativeTick<0||subIndex<0)throw new IllegalArgumentException("invalid token clock");
    }
    public static ImpactToken of(GameImpactCredit.Pair pair,String region,long episode,long nativeTick,int subIndex){
        return new ImpactToken(pair,region,episode,nativeTick,subIndex,pair.a().generation(),pair.b().generation());
    }
    /** Owner change after issue: the old evidence must never be reused. */
    public boolean ownersMatch(GameImpactCredit.Pair current){
        return current!=null&&pair.runId().equals(current.runId())&&pair.dimension().equals(current.dimension())&&pair.a().stableKey().equals(current.a().stableKey())&&pair.b().stableKey().equals(current.b().stableKey())
                &&ownerGenerationA==current.a().generation()&&ownerGenerationB==current.b().generation();
    }
    public String id(){return pair.a().stableKey()+"|"+pair.b().stableKey()+"|"+Integer.toHexString(region.hashCode())+"|e"+episode+"|t"+nativeTick+"|s"+subIndex;}
    @Override public int compareTo(ImpactToken o){
        int c=pair.runId().compareTo(o.pair.runId());if(c!=0)return c;
        c=pair.dimension().compareTo(o.pair.dimension());if(c!=0)return c;
        c=pair.a().compareTo(o.pair.a());if(c!=0)return c;c=pair.b().compareTo(o.pair.b());if(c!=0)return c;
        c=region.compareTo(o.region);if(c!=0)return c;c=Long.compare(episode,o.episode);if(c!=0)return c;
        c=Long.compare(nativeTick,o.nativeTick);if(c!=0)return c;c=Integer.compare(subIndex,o.subIndex);if(c!=0)return c;
        c=Long.compare(ownerGenerationA,o.ownerGenerationA);return c!=0?c:Long.compare(ownerGenerationB,o.ownerGenerationB);
    }
}
