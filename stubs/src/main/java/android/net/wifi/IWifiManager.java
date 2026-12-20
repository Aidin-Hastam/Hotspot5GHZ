package android.net.wifi;

import android.os.Binder;
import android.os.IBinder;
import android.os.IInterface;
import android.os.Parcel;
import android.os.RemoteException;

/** Compile-time stub only; the framework class is used at runtime. */
public interface IWifiManager extends IInterface {
    abstract class Stub extends Binder implements IWifiManager {
        public Stub() { throw new RuntimeException("stub!"); }
        public static IWifiManager asInterface(IBinder obj) { throw new RuntimeException("stub!"); }
        @Override public IBinder asBinder() { throw new RuntimeException("stub!"); }
        @Override public boolean onTransact(int code, Parcel data, Parcel reply, int flags)
                throws RemoteException { throw new RuntimeException("stub!"); }
        public static final String DESCRIPTOR = "android.net.wifi.IWifiManager";
    }

    boolean is5GHzBandSupported();
    boolean is6GHzBandSupported();
    int getWifiApState();
    boolean validateSoftApConfiguration(SoftApConfiguration config);
    SoftApConfiguration getSoftApConfiguration();
    boolean setSoftApConfiguration(SoftApConfiguration softApConfig, String packageName);
}
