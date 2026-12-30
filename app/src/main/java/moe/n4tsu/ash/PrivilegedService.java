package moe.n4tsu.ash;

import android.content.Context;
import android.system.Os;

/** Minimal Shizuku UserService running inside Shizuku's privileged process. */
public class PrivilegedService extends IPrivilegedService.Stub {
  protected final Context context;

  public PrivilegedService() {
    this.context = null;
  }

  public PrivilegedService(Context context) {
    this.context = context;
  }

  @Override public void destroy() { System.exit(0); }
  @Override public void exit() { System.exit(0); }
  @Override public int uid() { return Os.getuid(); }
}
