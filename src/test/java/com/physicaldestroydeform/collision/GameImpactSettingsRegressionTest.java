package com.physicaldestroydeform.collision;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GameImpactSettingsRegressionTest {
    @Test void scaleFixDeveloperGainIsBoundedAndOperatorOverridable() {
        String prior=System.getProperty("pdd.momentum.forceGain");
        try {
            System.clearProperty("pdd.momentum.forceGain");
            assertEquals(0.1,GameImpactCredit.Settings.fromSystemProperties().forceGain(),1e-12);
            System.setProperty("pdd.momentum.forceGain","0.25");
            assertEquals(0.25,GameImpactCredit.Settings.fromSystemProperties().forceGain(),1e-12);
            System.setProperty("pdd.momentum.forceGain","NaN");
            assertEquals(0.1,GameImpactCredit.Settings.fromSystemProperties().forceGain(),1e-12);
            System.setProperty("pdd.momentum.forceGain","2.0");
            assertEquals(0.1,GameImpactCredit.Settings.fromSystemProperties().forceGain(),1e-12);
            assertThrows(IllegalArgumentException.class,
                    ()->new GameImpactCredit.Settings(2,2,2,65536));
        } finally {
            if(prior==null)System.clearProperty("pdd.momentum.forceGain");
            else System.setProperty("pdd.momentum.forceGain",prior);
        }
    }
    @Test void kOverrideRecomputesDefaultQCapButExplicitCapRemainsBinding() {
        String oldGain=System.getProperty("pdd.momentum.forceGain");
        String oldCap=System.getProperty("pdd.momentum.maxGroupQ");
        try {
            System.setProperty("pdd.momentum.forceGain","0.5");
            System.clearProperty("pdd.momentum.maxGroupQ");
            var override=GameImpactCredit.Settings.fromSystemProperties();
            assertEquals(0.5,override.forceGain());
            assertEquals(0.5*(GameImpactCredit.MAX_GAME_F-2),override.maxGroupQ(),1e-6);
            assertEquals(override.maxGroupQ(),override.candidate(1e20),1e-6);
            System.setProperty("pdd.momentum.maxGroupQ","1000");
            assertEquals(1000,GameImpactCredit.Settings.fromSystemProperties().candidate(1e20),1e-6);
        } finally {
            if(oldGain==null)System.clearProperty("pdd.momentum.forceGain");
            else System.setProperty("pdd.momentum.forceGain",oldGain);
            if(oldCap==null)System.clearProperty("pdd.momentum.maxGroupQ");
            else System.setProperty("pdd.momentum.maxGroupQ",oldCap);
        }
    }

}
