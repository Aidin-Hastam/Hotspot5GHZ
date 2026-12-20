package android.net;

import android.os.Parcel;
import android.os.Parcelable;

/** Compile-time stub only (hidden TetheringRequest); framework class used at runtime. */
public class TetheringManager {
    public static final int TETHERING_WIFI = 0;

    public static final class TetheringRequest implements Parcelable {
        public TetheringRequestParcel getParcel() { throw new RuntimeException("stub!"); }
        @Override public int describeContents() { throw new RuntimeException("stub!"); }
        @Override public void writeToParcel(Parcel dest, int flags) { throw new RuntimeException("stub!"); }
        public static final Creator<TetheringRequest> CREATOR = null;

        public static final class Builder {
            public Builder(int type) { throw new RuntimeException("stub!"); }
            public TetheringRequest build() { throw new RuntimeException("stub!"); }
        }
    }
}
