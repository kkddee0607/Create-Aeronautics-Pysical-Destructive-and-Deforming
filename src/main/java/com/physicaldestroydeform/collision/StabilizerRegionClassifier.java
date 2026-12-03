package com.physicaldestroydeform.collision;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;

/** PDD 0.6.1-stabilizerFix (IDS 1.0.13 §43.7): independent region impact classification.
 *
 * <pre>
 * Native/owner observation invalid or saturated                -> UNKNOWN
 * verified new contact + approach evidence                      -> NEW_IMPACT
 * consumed impact, then verified separation and new approach    -> REIMPACT
 * persistent contact + proved independent external impact      -> TRANSFERRED_IMPACT
 * persistent contact without new impact evidence                -> PERSISTENT_CONTACT
 * the region's evidence was already consumed                    -> CONSUMED
 * </pre>
 *
 * <p>Absence of a Native record is never a separation; a consumed token is never re-armed;
 * an owner change discards the region (handled by the caller's ledger invalidation).</p> */
public final class StabilizerRegionClassifier {
    private StabilizerRegionClassifier(){}
    public enum State { UNKNOWN, SEPARATED, APPROACHING, NEW_IMPACT, PERSISTENT_CONTACT, REIMPACT, TRANSFERRED_IMPACT, CONSUMED }

    /** Classification of one rootFix3 region decision. {@code consumedBefore}: this region
     * already paid (real or virtual) an earlier impact. {@code transferProved}: an independent
     * origin impact was proved to reach this persistent contact (never inferred here). */
    public static State classify(RootFix3Continuity.Decision d,boolean consumedBefore,boolean transferProved){
        if(d==null)return State.UNKNOWN;
        if(d.verdict()==RootFix3Continuity.Verdict.APPROVED)return consumedBefore?State.REIMPACT:State.NEW_IMPACT;
        if(d.verdict()!=RootFix3Continuity.Verdict.REJECTED)return State.UNKNOWN;
        return switch(d.reason()){
            case EVIDENCE_ALREADY_CONSUMED -> State.CONSUMED;
            case EXISTING_CONTACT, CONTACT_BEGAN_PREVIOUS_TICK, NO_VERIFIED_SEPARATION, NOT_CLOSING ->
                    transferProved?State.TRANSFERRED_IMPACT:State.PERSISTENT_CONTACT;
            default -> State.UNKNOWN;
        };
    }
    /** True for the states that may issue a NEW independent budget (a transfer draws on the origin). */
    public static boolean issuesBudget(State s){return s==State.NEW_IMPACT||s==State.REIMPACT;}

    /** Bounded per-session region counters (SHADOW comparison; no authority). */
    public static final class Ledger {
        private static final int MAX_KEYS=256;
        private final EnumMap<State,Long> states=new EnumMap<>(State.class);
        private final LinkedHashMap<String,Long> transitions=new LinkedHashMap<>();
        public void count(String scope,State s){
            states.merge(s,1L,Long::sum);
            String k=scope+"|"+s;
            if(transitions.containsKey(k)||transitions.size()<MAX_KEYS)transitions.merge(k,1L,Long::sum);
        }
        public long get(State s){return states.getOrDefault(s,0L);}
        public Map<String,Long> scoped(){return Map.copyOf(transitions);}
        public void clear(){states.clear();transitions.clear();}
        public String summary(){return "states="+states+" scoped="+transitions;}
    }
}
