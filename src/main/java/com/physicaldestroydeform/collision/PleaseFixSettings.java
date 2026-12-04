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
 * <li>{@code routeMerge} (pleaseFix2 §47.1): Native records that overlap several old regions of
 *     one direction merge those regions into the most recently seen one, with the most
 *     conservative latch (consumed, latest credit, never ARMED unless all were ARMED), instead of
 *     withholding every later record of that spot forever.</li>
 * <li>{@code glsRearm} (pleaseFix2 §47.2): a spent or only-observed region may be re-armed for a
 *     velocity-approaching impact-size record by a two-tick GLS separation of that record's own
 *     witness pair after the region's last credit.</li>
 * </ul>
 * <p>The observed sweep stays normal-only: a tangential path is not representable by the
 * normal-bracket sweep model (FinalLastFix contract), so in-plane sliding is handled by the
 * GLS separation proof, not by relaxing the face sweep (§46.5).</p>
 */
public record PleaseFixSettings(boolean gls,boolean regionIsolation,boolean capArmedRetention,
                                boolean partialComponents,boolean routeMerge,boolean glsRearm) {
    public static final String REVISION="PDD-0.6.1-pleaseFix2/IDS-1.0.17";
    private static volatile PleaseFixSettings current=fromSystemProperties();

    public static PleaseFixSettings fromSystemProperties(){
        return new PleaseFixSettings(flag("gls"),flag("regionIsolation"),flag("capArmedRetention"),
                flag("partialComponents"),flag("routeMerge"),flag("glsRearm"));
    }
    public static PleaseFixSettings defaults(){return new PleaseFixSettings(true,true,true,true,true,true);}
    public static PleaseFixSettings disabled(){return new PleaseFixSettings(false,false,false,false,false,false);}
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
    public static boolean routeMergeActive(){return actual()&&current.routeMerge;}
    /** Re-arm needs the lookback itself, so it is active only together with {@code gls}. */
    public static boolean glsRearmActive(){return actual()&&current.gls&&current.glsRearm;}
    public static String summary(){
        var c=current;var j=new StringJoiner(",","{","}");
        j.add("actual="+actual()).add("gls="+c.gls).add("lookbackTicks="+GeometricLookbackSeparation.LOOKBACK_TICKS)
                .add("regionIsolation="+c.regionIsolation).add("capArmedRetention="+c.capArmedRetention)
                .add("partialComponents="+c.partialComponents)
                .add("routeMerge="+c.routeMerge).add("glsRearm="+c.glsRearm);
        return REVISION+" "+j;
    }
}
