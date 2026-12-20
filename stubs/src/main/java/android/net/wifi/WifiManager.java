package android.net.wifi;

import java.util.List;
import java.util.concurrent.Executor;

/** Compile-time stub only (SoftApCallback is @SystemApi); framework class used at runtime. */
public class WifiManager {
    public boolean is5GHzBandSupported() { throw new RuntimeException("stub!"); }
    public boolean is6GHzBandSupported() { throw new RuntimeException("stub!"); }
    public boolean isBridgedApConcurrencySupported() { throw new RuntimeException("stub!"); }
    public void registerSoftApCallback(Executor executor, SoftApCallback callback) {
        throw new RuntimeException("stub!");
    }
    public boolean startScan() { throw new RuntimeException("stub!"); }
    public List<ScanResult> getScanResults() { throw new RuntimeException("stub!"); }

    /**
     * On Android 16 / One UI 9 this is an INTERFACE (v1.4 log:
     * IncompatibleClassChangeError when stub declared it as abstract class).
     * All methods are default in the framework; mirror that here.
     */
    public interface SoftApCallback {
        default void onStateChanged(int state, int failureReason) { }
        default void onConnectedClientsChanged(List<WifiClient> clients) { }
        default void onConnectedClientsChanged(SoftApInfo info, List<WifiClient> clients) { }
        default void onInfoChanged(SoftApInfo info) { }
        default void onInfoChanged(List<SoftApInfo> infos) { }
        default void onCapabilityChanged(SoftApCapability capability) { }
        default void onBlockedClientConnecting(WifiClient client, int blockedReason) { }
    }
}
