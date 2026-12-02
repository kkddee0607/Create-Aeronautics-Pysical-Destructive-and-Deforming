package com.physicaldestroydeform.collision;

import java.util.Locale;

/** Frozen at bridge creation/server startup; never hot-switched while Credit is live. */
public enum RootFix3Mode {
    LEGACY, SHADOW, EXPERIMENTAL;
    public static RootFix3Mode parse(String value) {
        if (value == null) return SHADOW;
        return switch (value.strip().toUpperCase(Locale.ROOT)) {
            case "LEGACY" -> LEGACY;
            case "SHADOW" -> SHADOW;
            case "EXPERIMENTAL" -> EXPERIMENTAL;
            default -> SHADOW; // Bad configuration must not enable real mutations.
        };
    }
    public static RootFix3Mode configured() {
        return parse(System.getProperty("pdd.rootfix3.mode", "SHADOW"));
    }
}
