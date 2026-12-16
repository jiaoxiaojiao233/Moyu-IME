package dev.moyu.capture;
import android.os.ParcelFileDescriptor;
interface ISnapshot {
    ParcelFileDescriptor take() = 1;
    void cancel() = 2;
    void destroy() = 16777114;
}
