package dev.moyu.core

import android.os.Parcel
import android.os.ResultReceiver

/** Cross-process bundles must carry the framework class name, not an anonymous callback subclass. */
fun ResultReceiver.remoteHandle():ResultReceiver {
    val parcel=Parcel.obtain()
    return try {
        writeToParcel(parcel,0)
        parcel.setDataPosition(0)
        ResultReceiver.CREATOR.createFromParcel(parcel)
    } finally { parcel.recycle() }
}
