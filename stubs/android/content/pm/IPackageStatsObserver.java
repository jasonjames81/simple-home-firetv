package android.content.pm;
/** Compile-time stand-in for a hidden Android interface; not packed into the app. */
public interface IPackageStatsObserver extends android.os.IInterface {
  void onGetStatsCompleted(PackageStats s, boolean ok) throws android.os.RemoteException;
  abstract class Stub extends android.os.Binder implements IPackageStatsObserver { public android.os.IBinder asBinder() { return this; } }
}
