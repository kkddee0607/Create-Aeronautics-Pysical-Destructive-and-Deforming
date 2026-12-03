package com.physicaldestroydeform.collision;

import java.util.Locale;

/** Actual damage modes only, frozen at server bootstrap. Old SHADOW/unknown values use LEGACY. */
public enum RootFix3Mode {
    LEGACY, EXPERIMENTAL;
    public static RootFix3Mode parse(String value) {
        if(value==null)return EXPERIMENTAL;
        return switch(value.strip().toUpperCase(Locale.ROOT)) {
            case "EXPERIMENTAL" -> EXPERIMENTAL;
            case "LEGACY" -> LEGACY;
            default -> LEGACY;
        };
    }
    public static RootFix3Mode configured(){return parse(System.getProperty("pdd.rootfix3.mode"));}
}
