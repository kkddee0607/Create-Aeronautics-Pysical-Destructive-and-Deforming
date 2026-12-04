package com.physicaldestroydeform.collision;

import java.util.Locale;
import java.util.StringJoiner;

/** IDS 1.0.16 (0.6.1-pleaseFix) actual-path proof extensions. Every switch is an
 * ACTUAL damage-path change, never a parallel simulation, and is effective only in
 * EXPERIMENTAL. LEGACY keeps the historical path byte-for-byte. Each switch can be
 * disabled with {@code -Dpdd.pleasefix.<name>=false} for an in-game rollback.
 *
 * <ul>
 * <li>{@code gls}: Geometric Lookback Separation (§46.2) replaces the single-instant
 *     PRE gap only when that test fails, and supplies a geometric closing speed.</li>
 * <li>{@code regionIsolation}: an ambiguously routed Native record withholds the
 *     candidate regions for this tick only and breaks their gap chain; it no longer
 *     erases their phase (§46.3).</li>
 * <li>{@code capArmedRetention}: a Pair absent from a saturated Native poll keeps an
 *     earlier ARMED state while a positive geometric gap &gt; 1/32 is proven (§46.4).</li>
 * <li>{@code partialComponents}: a bilateral face component that exhausts its budget
 *     keeps its individually verified, connected, authorized pairs and reserves one
 *     unresolved share per unexplored frontier cell (§46.5).</li>
 * <p>The observed sweep stays normal-only: a tangential path is not representable by the
 * normal-bracket sweep model (FinalLastFix contract), so in-plane sliding is handled by the
 * GLS separation proof, not by relaxing the face sweep (§46.5).</p>
 * </ul> */
public record PleaseFixSettings(boolean gls,boolean regionIsolation,boolean capArmedRetention,
                                boolean partialComponents) {
    public static final String REVISION="PDD-0.6.1-pleaseFix/IDS-1.0.16";
    private static volatile PleaseFixSettings current=fromSystemProperties();

    public static PleaseFixSettings fromSystemProperties(){
        return new PleaseFixSettings(flag("gls"),flag("regionIsolation"),flag("capArmedRetention"),
                flag("partialComponents"));
    }
    public static PleaseFixSettings defaults(){return new PleaseFixSettings(true,true,true,true);}
    public static PleaseFixSettings disabled(){return new PleaseFixSettings(false,false,false,false);}
    private static boolean flag(String key){
        String raw=System.getProperty("pdd.pleasefix."+key);
        return raw==null||!"false".equals(raw.strip().toLowerCase(Locale.ROOT));
    }
    public static PleaseFixSettings current(){return current;}
    /** Test/bootstrap hook only. Returns the previous value so a test can restore it. */
    public static PleaseFixSettings override(PleaseFixSettings next){
        var old=current;current=next==null?fromSystemProperties():next;return old;
    }
    private static boolean actual(){return StabilizerSettings.current().authority();}
    public static boolean glsActive(){return actual()&&current.gls;}
    public static boolean regionIsolationActive(){return actual()&&current.regionIsolation;}
    public static boolean capArmedRetentionActive(){return actual()&&current.capArmedRetention;}
    public static boolean partialComponentsActive(){return actual()&&current.partialComponents;}
    public static String summary(){
        var c=current;var j=new StringJoiner(",","{","}");
        j.add("actual="+actual()).add("gls="+c.gls).add("lookbackTicks="+GeometricLookbackSeparation.LOOKBACK_TICKS)
                .add("regionIsolation="+c.regionIsolation).add("capArmedRetention="+c.capArmedRetention)
                .add("partialComponents="+c.partialComponents);
        return REVISION+" "+j;
    }
}
