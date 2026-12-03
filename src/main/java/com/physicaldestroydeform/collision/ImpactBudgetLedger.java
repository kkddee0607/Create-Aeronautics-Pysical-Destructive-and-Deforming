package com.physicaldestroydeform.collision;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** PDD 0.6.1-stabilizerFix (IDS 1.0.13 §43.9.3): one F/Q budget per proved impact token.
 *
 * <p>Accounting invariant of every token (game-model bookkeeping, NOT physical energy
 * conservation):</p>
 * <pre>Q_issued = Q_absorbed + Q_consumed + Q_reserved + Q_unused + Q_pending</pre>
 *
 * <ul>
 *   <li>{@link #issueOnce} issues a token's budget exactly once; a second issue of the same
 *       token is refused (no double payment of one impact).</li>
 *   <li>Region, damage, propagation, deformation and transfer reservations share the
 *       token's single budget; a reservation can be settled once.</li>
 *   <li>A settled amount is final. An unspent part of a reservation returns to the token
 *       as {@code unused} (default) or {@code pending}; it is never re-counted as consumed.</li>
 *   <li>A transfer (grounded-Plot chain impact, IDS §43.7.4) draws on the ORIGIN token's
 *       budget; the receiving contact never issues a second independent budget for it.</li>
 * </ul>
 * Bounded: at most {@link #MAX_TOKENS} live tokens; fully settled tokens are evicted first. */
public final class ImpactBudgetLedger {
    public static final int MAX_TOKENS=4096, MAX_RESERVATIONS_PER_TOKEN=4096;
    private static final double EPS=1e-9;
    public enum Use { REGION, DAMAGE, PROPAGATION, DEFORMATION, STRESS, TRANSFER }
    public enum Status { ISSUED, DUPLICATE_TOKEN, INVALID_AMOUNT, CAPACITY, UNKNOWN_TOKEN, INSUFFICIENT_BUDGET, ALREADY_SETTLED, OWNER_CHANGED }
    public record Reservation(ImpactToken token,long id,Use use,String key,double amount) {}
    public record Outcome(Status status,Reservation reservation) {
        public boolean ok(){return status==Status.ISSUED;}
    }
    public record Snapshot(double sourceF,double issued,double absorbed,double consumed,double reserved,double unused,double pending,
                           Map<Use,Double> consumedByUse) {
        public double accounted(){return absorbed+consumed+reserved+unused+pending;}
        public double available(){return issued-accounted();}
    }
    private static final class Budget {
        final ImpactToken token;final double sourceF,issued;
        double absorbed,consumed,reserved,unused,pending;
        final EnumMap<Use,Double> byUse=new EnumMap<>(Use.class);
        final Map<Long,Reservation> open=new HashMap<>();
        Budget(ImpactToken token,double sourceF,double issued){this.token=token;this.sourceF=sourceF;this.issued=issued;}
        double free(){return issued-(absorbed+consumed+reserved+unused+pending);}
        boolean settled(){return open.isEmpty()&&free()<=EPS;}
        Snapshot snapshot(){return new Snapshot(sourceF,issued,absorbed,consumed,reserved,unused,pending,Map.copyOf(byUse));}
        void verify(){
            double a=absorbed+consumed+reserved+unused+pending;
            if(!Double.isFinite(a)||a>issued+Math.max(EPS,issued*1e-12)||absorbed<-EPS||consumed<-EPS||reserved<-EPS||unused<-EPS||pending<-EPS)
                throw new IllegalStateException("impact budget invariant failed for "+token.id());
        }
    }
    private final LinkedHashMap<ImpactToken,Budget> budgets=new LinkedHashMap<>();
    private long nextReservation=1,duplicates,refusals;

    /** Issues the token's Q exactly once. {@code sourceF} is the game F proxy (diagnostic). */
    public Status issueOnce(ImpactToken token,double sourceF,double q){
        Objects.requireNonNull(token);
        if(!Double.isFinite(q)||q<0||!Double.isFinite(sourceF)||sourceF<0){refusals++;return Status.INVALID_AMOUNT;}
        if(budgets.containsKey(token)){duplicates++;return Status.DUPLICATE_TOKEN;}
        if(budgets.size()>=MAX_TOKENS&&!evictSettled()){refusals++;return Status.CAPACITY;}
        budgets.put(token,new Budget(token,sourceF,q));
        return Status.ISSUED;
    }
    private boolean evictSettled(){
        var it=budgets.entrySet().iterator();
        while(it.hasNext()){var e=it.next();if(e.getValue().settled()){it.remove();return true;}}
        return false;
    }
    public Outcome reserve(ImpactToken token,Use use,String key,double amount){
        Objects.requireNonNull(use);
        var b=budgets.get(token);
        if(b==null)return new Outcome(Status.UNKNOWN_TOKEN,null);
        if(!Double.isFinite(amount)||amount<0)return new Outcome(Status.INVALID_AMOUNT,null);
        if(amount>b.free()+EPS)return new Outcome(Status.INSUFFICIENT_BUDGET,null);
        if(b.open.size()>=MAX_RESERVATIONS_PER_TOKEN)return new Outcome(Status.CAPACITY,null);
        var r=new Reservation(token,nextReservation++,use,key==null?"":key,Math.min(amount,Math.max(0,b.free())));
        b.open.put(r.id(),r);b.reserved+=r.amount();b.verify();
        return new Outcome(Status.ISSUED,r);
    }
    public Outcome reserveRegion(ImpactToken token,String region,double amount){return reserve(token,Use.REGION,region,amount);}
    public Outcome reserveDamage(ImpactToken token,String target,double amount){return reserve(token,Use.DAMAGE,target,amount);}
    public Outcome reservePropagation(ImpactToken token,String route,double amount){return reserve(token,Use.PROPAGATION,route,amount);}
    public Outcome reserveDeformation(ImpactToken token,String target,double amount){return reserve(token,Use.DEFORMATION,target,amount);}
    /** Grounded-Plot chain impact: a share of the ORIGIN budget routed through a persistent
     * contact region. The receiver issues nothing itself. */
    public Outcome reserveTransfer(ImpactToken origin,String contactRegion,double amount){return reserve(origin,Use.TRANSFER,contactRegion,amount);}

    /** Settles a reservation once: {@code consumed} is final, {@code absorbed} is elastic loss,
     * the rest returns to unused (or pending when {@code keepPending}). */
    public Status settle(Reservation r,double consumed,double absorbed,boolean keepPending){
        if(r==null)return Status.UNKNOWN_TOKEN;
        var b=budgets.get(r.token());
        if(b==null)return Status.UNKNOWN_TOKEN;
        var original=b.open.get(r.id());
        if(original==null)return Status.ALREADY_SETTLED;
        if(!original.equals(r))return Status.INVALID_AMOUNT;
        b.open.remove(r.id());
        if(!Double.isFinite(consumed)||!Double.isFinite(absorbed)||consumed<0||absorbed<0||consumed+absorbed>r.amount()+EPS){
            // Refuse the receipt but never lose the reservation: everything returns unspent.
            b.reserved-=r.amount();if(keepPending)b.pending+=r.amount();else b.unused+=r.amount();b.verify();
            return Status.INVALID_AMOUNT;
        }
        b.reserved-=r.amount();b.consumed+=consumed;b.absorbed+=absorbed;
        b.byUse.merge(r.use(),consumed,Double::sum);
        double rest=Math.max(0,r.amount()-consumed-absorbed);
        if(keepPending)b.pending+=rest;else b.unused+=rest;
        b.verify();return Status.ISSUED;
    }
    public Status settleTransfer(Reservation r,double deliveredToVerifiedTargets){return settle(r,deliveredToVerifiedTargets,0,false);}
    /** Closes whatever is not reserved as unused (end of the impact's planning). */
    public void closeFree(ImpactToken token){
        var b=budgets.get(token);if(b==null)return;
        double free=b.free();if(free>0)b.unused+=free;b.verify();
    }
    /** Owner/generation change: every open reservation of the token returns unused; the
     * budget can never be drawn again. */
    public void invalidateOwner(String owner){
        for(var b:new ArrayList<>(budgets.values())){
            if(!b.token.pair().a().stableKey().equals(owner)&&!b.token.pair().b().stableKey().equals(owner))continue;
            for(var r:new ArrayList<>(b.open.values())){b.open.remove(r.id());b.reserved-=r.amount();b.unused+=r.amount();}
            double free=b.free();if(free>0)b.unused+=free;b.verify();
        }
    }
    public Snapshot snapshot(ImpactToken token){var b=budgets.get(token);return b==null?null:b.snapshot();}
    public boolean issued(ImpactToken token){return budgets.containsKey(token);}
    public int size(){return budgets.size();}
    public long duplicates(){return duplicates;}
    public long refusals(){return refusals;}
    public List<ImpactToken> tokens(){return List.copyOf(budgets.keySet());}
    public void clear(){budgets.clear();duplicates=refusals=0;}
    public String summary(){
        double issued=0,consumed=0,unused=0,reserved=0;
        for(var b:budgets.values()){issued+=b.issued;consumed+=b.consumed;unused+=b.unused;reserved+=b.reserved;}
        return "tokens="+budgets.size()+" issuedQ="+issued+" consumedQ="+consumed+" reservedQ="+reserved+" unusedQ="+unused+" duplicatesRefused="+duplicates+" refusals="+refusals;
    }
}
