package android.net;

import android.os.Binder;
import android.os.IBinder;
import android.os.IInterface;
import android.os.Parcel;
import android.os.RemoteException;

/** Compile-time stub only; the framework class is used at runtime. */
public interface IIntResultListener extends IInterface {
    abstract class Stub extends Binder implements IIntResultListener {
        public Stub() { throw new RuntimeException("stub!"); }
        public static IIntResultListener asInterface(IBinder obj) { throw new RuntimeException("stub!"); }
        @Override public IBinder asBinder() { throw new RuntimeException("stub!"); }
        @Override public boolean onTransact(int code, Parcel data, Parcel reply, int flags)
                throws RemoteException { throw new RuntimeException("stub!"); }
    }
    void onResult(int resultCode);
}
