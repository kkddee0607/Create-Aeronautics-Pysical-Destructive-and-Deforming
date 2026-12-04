package com.physicaldestroydeform.collision;

/** Completeness of the observed legacy report, not of all engine contacts. */
enum NativeObservationQuality {
    COMPLETE, NATIVE_POLL_CAP, TRANSPORT_LOSS, INVALID_RECORD, INVALID_CAPTURE, MASS_EPOCH_UNKNOWN, REGION_UNKNOWN;
    static NativeObservationQuality classify(boolean transportComplete,boolean pollCap,
            boolean recordsValid,boolean captureValid,boolean massValid){
        if(!transportComplete)return TRANSPORT_LOSS;
        if(!recordsValid)return INVALID_RECORD;
        if(!captureValid)return INVALID_CAPTURE;
        if(pollCap)return NATIVE_POLL_CAP;
        if(!massValid)return MASS_EPOCH_UNKNOWN;
        return COMPLETE;
    }
    boolean complete(){return this==COMPLETE;}
    /** Coverage is not validity of an actually delivered record. The latter
     * still requires a complete capture, mass epoch and per-record audit. */
    boolean positiveRecordsUsable(boolean massValid){return massValid&&(this==COMPLETE||this==NATIVE_POLL_CAP);}
    /** A capped poll does not invalidate a separately read current shape. */
    boolean independentGeometryUsable(){return this==COMPLETE||this==NATIVE_POLL_CAP;}
}
