package android.net;

import android.os.Binder;
import android.os.IBinder;
import android.os.IInterface;
import android.os.Parcel;
import android.os.RemoteException;
import android.os.ResultReceiver;

/** Compile-time stub only; the framework class is used at runtime. */
public interface ITetheringConnector extends IInterface {
    abstract class Stub extends Binder implements ITetheringConnector {
        public Stub() { throw new RuntimeException("stub!"); }
        public static ITetheringConnector asInterface(IBinder obj) { throw new RuntimeException("stub!"); }
        @Override public IBinder asBinder() { throw new RuntimeException("stub!"); }
        @Override public boolean onTransact(int code, Parcel data, Parcel reply, int flags)
                throws RemoteException { throw new RuntimeException("stub!"); }
        public static final String DESCRIPTOR = "android.net.ITetheringConnector";
    }

    void startTethering(TetheringRequestParcel request, String callerPkg,
                        String callingAttributionTag, IIntResultListener receiver);
    void startTethering(TetheringRequestParcel request, String callerPkg,
                        IIntResultListener receiver);
    void startTethering(int type, ResultReceiver receiver, boolean showProvisioningUi,
                        String callerPkg);
    void startTethering(int type, ResultReceiver receiver, boolean showProvisioningUi);

    void stopTethering(int type, String callerPkg, String callingAttributionTag,
                       IIntResultListener receiver);
    void stopTethering(int type, String callerPkg, IIntResultListener receiver);
    void stopTethering(int type);
}
