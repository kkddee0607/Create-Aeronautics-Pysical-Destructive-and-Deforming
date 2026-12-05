package com.physicaldestroydeform.diagnostics;

import org.junit.jupiter.api.Test;
import java.util.EnumSet;
import static org.junit.jupiter.api.Assertions.*;

/** stabilizerFix (IDS 1.0.13 §43.16): the startup report says exactly how pdd.logs was read. */
class StabilizerLogStartupTest {
    @Test void unknownTokensAndSpaceSeparatedValuesAreReported(){
        String r=LogSelection.startupReport("native, contact,bogus",k->false,EnumSet.of(LogSelection.Channel.NATIVE,LogSelection.Channel.CONTACT));
        assertTrue(r.contains("source=PDD_LOGS_PROPERTY"));assertTrue(r.contains("unknownTokens=[bogus]"));
        assertTrue(r.contains("separator=COMMA_ONLY"));
        String spaced=LogSelection.startupReport("native contact",k->false,EnumSet.noneOf(LogSelection.Channel.class));
        assertTrue(spaced.contains("unknownTokens=[native contact]"),"a space is not a separator and is reported, not guessed");
    }
    @Test void sourceFallsBackToLegacyFlags(){
        assertTrue(LogSelection.startupReport(null,k->k.equals("pdd.rog.enabled"),EnumSet.noneOf(LogSelection.Channel.class)).contains("source=LEGACY_PDD_ROG_ENABLED"));
        String none=LogSelection.startupReport(null,k->false,EnumSet.noneOf(LogSelection.Channel.class));
        assertTrue(none.contains("raw=<unset>"));assertTrue(none.contains("source=LEGACY_FLAGS_OR_DEFAULT_OFF"));
        assertTrue(LogSelection.startupReport("off,all",k->false,EnumSet.noneOf(LogSelection.Channel.class)).contains("off=true unknownTokens=[]"));
    }
    @Test void defaultOffAndExplicitSelectionOverrideLegacyFlags(){
        assertTrue(LogSelection.configured(null,k->false).isEmpty());
        assertEquals(EnumSet.of(LogSelection.Channel.FORCE,LogSelection.Channel.STRESS),
                LogSelection.configured("force,stress",k->false));
        assertTrue(LogSelection.configured("OFF",k->true).isEmpty());
        assertEquals(EnumSet.of(LogSelection.Channel.FORCE,LogSelection.Channel.STRESS),
                LogSelection.configured(null,k->k.equals("pdd.f.trace.enabled")||k.equals("pdd.stress.trace")));
    }
}
