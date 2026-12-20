package android.net.wifi;

import android.os.Parcel;
import android.os.Parcelable;

/** Compile-time stub only (Builder is @SystemApi); framework class used at runtime. */
public class SoftApConfiguration implements Parcelable {
    public static final int BAND_2GHZ = 1;
    public static final int BAND_5GHZ = 2;
    public static final int BAND_6GHZ = 4;

    public String getSsid() { throw new RuntimeException("stub!"); }
    public WifiSsid getWifiSsid() { throw new RuntimeException("stub!"); }
    public int getSecurityType() { throw new RuntimeException("stub!"); }
    public boolean isHiddenSsid() { throw new RuntimeException("stub!"); }
    public int getBand() { throw new RuntimeException("stub!"); }
    @Override public int describeContents() { throw new RuntimeException("stub!"); }
    @Override public void writeToParcel(Parcel dest, int flags) { throw new RuntimeException("stub!"); }
    public static final Creator<SoftApConfiguration> CREATOR = null;

    public static final class Builder {
        public Builder() { throw new RuntimeException("stub!"); }
        public Builder(SoftApConfiguration config) { throw new RuntimeException("stub!"); }
        public Builder setBand(int band) { throw new RuntimeException("stub!"); }
        public SoftApConfiguration build() { throw new RuntimeException("stub!"); }
    }
}
