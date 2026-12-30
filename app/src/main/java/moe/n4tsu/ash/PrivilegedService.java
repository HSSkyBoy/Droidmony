package moe.n4tsu.ash;

import android.content.Context;
import android.net.wifi.ScanResult;
import android.net.wifi.WifiConfiguration;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Bundle;
import android.system.Os;
import android.util.Log;
import droidmony.WifiScan;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** Shizuku UserService running inside Shizuku's privileged process (shell/root). */
@SuppressWarnings({"deprecation", "unchecked"})
public class PrivilegedService extends IPrivilegedService.Stub {
  private static final String TAG = "msh.shizuku";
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

  private Context opContext() {
    Context base = this.context;
    if (base == null) {
      try {
        Class<?> at = Class.forName("android.app.ActivityThread");
        base = (Context) at.getMethod("currentApplication").invoke(null);
      } catch (Throwable t) {
        Log.w(TAG, "currentApplication: " + t);
      }
    }
    if (base == null) return null;
    int uid = Os.getuid();
    String pkg = uid == 2000 ? "com.android.shell" : uid == 0 ? "android" : null;
    if (pkg != null) {
      try {
        return base.createPackageContext(pkg, 0);
      } catch (Throwable t) {
        Log.w(TAG, "createPackageContext(" + pkg + "): " + t);
      }
    }
    return base;
  }

  private WifiManager wifi() {
    Context ctx = opContext();
    return ctx == null ? null : ctx.getSystemService(WifiManager.class);
  }

  private static String runCmd(String... args) {
    Process p = null;
    try {
      ProcessBuilder pb = new ProcessBuilder(args);
      pb.redirectErrorStream(true);
      p = pb.start();
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      byte[] buf = new byte[4096];
      try (InputStream in = p.getInputStream()) {
        int n;
        while ((n = in.read(buf)) >= 0) {
          out.write(buf, 0, n);
          if (out.size() >= 65536) break;
        }
      }
      p.waitFor(5, TimeUnit.SECONDS);
      return out.toString(StandardCharsets.UTF_8.name());
    } catch (Throwable t) {
      Log.w(TAG, "runCmd: " + t);
      return null;
    } finally {
      if (p != null) p.destroy();
    }
  }

  private static int runCmdExit(String... args) {
    Process p = null;
    try {
      ProcessBuilder pb = new ProcessBuilder(args);
      pb.redirectErrorStream(true);
      p = pb.start();
      try (InputStream in = p.getInputStream()) {
        byte[] buf = new byte[1024];
        while (in.read(buf) >= 0) { }
      }
      if (!p.waitFor(6, TimeUnit.SECONDS)) {
        p.destroyForcibly();
        return -1;
      }
      return p.exitValue();
    } catch (Throwable t) {
      Log.w(TAG, "runCmdExit: " + t);
      return -1;
    } finally {
      if (p != null) p.destroy();
    }
  }

  private static String quote(String s) {
    return "\"" + s + "\"";
  }

  private static String stripQuotes(String s) {
    if (s != null && s.length() >= 2 && s.startsWith("\"") && s.endsWith("\"")) {
      return s.substring(1, s.length() - 1);
    }
    return s == null ? "" : s;
  }

  private int invokeConnect(WifiManager wm, Class<?> argType, Object arg) {
    try {
      Class<?> listenerCls = Class.forName("android.net.wifi.WifiManager$ActionListener");
      Method connect = wm.getClass().getMethod("connect", argType, listenerCls);
      CountDownLatch latch = new CountDownLatch(1);
      AtomicInteger res = new AtomicInteger(-1);
      Object listener = Proxy.newProxyInstance(
          listenerCls.getClassLoader(),
          new Class<?>[]{listenerCls},
          (proxy, method, args) -> {
            String name = method.getName();
            if ("onSuccess".equals(name)) {
              res.set(0);
              latch.countDown();
            } else if ("onFailure".equals(name)) {
              res.set(-1);
              latch.countDown();
            }
            return null;
          });
      connect.invoke(wm, arg, listener);
      if (!latch.await(3, TimeUnit.SECONDS)) return -1;
      return res.get();
    } catch (Throwable t) {
      Log.w(TAG, "WifiManager.connect: " + t);
      return -2;
    }
  }

  @Override public boolean isWifiEnabled() {
    try {
      WifiManager wm = wifi();
      if (wm != null) return wm.isWifiEnabled();
    } catch (Throwable t) {
      Log.w(TAG, "isWifiEnabled: " + t);
    }
    String out = runCmd("/system/bin/cmd", "wifi", "status");
    return out != null && out.contains("Wifi is enabled");
  }

  @Override public boolean startWifiScan() {
    if (!isWifiEnabled()) return false;
    try {
      WifiManager wm = wifi();
      if (wm != null && wm.startScan()) return true;
    } catch (Throwable t) {
      Log.w(TAG, "startScan: " + t);
    }
    return runCmdExit("/system/bin/cmd", "wifi", "start-scan") == 0;
  }

  @Override public Bundle getWifiScanResults() {
    Bundle b = new Bundle();
    if (!isWifiEnabled()) return b;
    try {
      WifiManager wm = wifi();
      if (wm != null) {
        List<ScanResult> res = wm.getScanResults();
        if (res != null && !res.isEmpty()) {
          b.putParcelableArrayList("list", new ArrayList<>(res));
          return b;
        }
      }
    } catch (Throwable t) {
      Log.w(TAG, "getScanResults: " + t);
    }
    String out = runCmd("/system/bin/cmd", "wifi", "list-scan-results");
    if (out != null && !out.isEmpty()) b.putString("cmd", out);
    return b;
  }

  @Override public String getConnectedWifi() {
    if (!isWifiEnabled()) return "";
    try {
      WifiManager wm = wifi();
      if (wm == null) return "";
      WifiInfo i = wm.getConnectionInfo();
      if (i == null || i.getNetworkId() == -1 || i.getFrequency() <= 0) return "";
      String s = i.getSSID();
      if (s == null || !s.startsWith("\"") || s.length() <= 2) return "";
      String ssid = s.substring(1, s.length() - 1).replace('\n', ' ');
      if (ssid.isEmpty() || "<unknown ssid>".equalsIgnoreCase(ssid)) return "";
      String bssid = i.getBSSID();
      if (bssid == null || bssid.isEmpty()) bssid = "02:00:00:00:00:00";
      return "ssid=" + ssid
          + "\nbssid=" + bssid
          + "\nrssi=" + i.getRssi()
          + "\nfreq=" + i.getFrequency()
          + "\nspeed=" + i.getLinkSpeed()
          + "\nsecurity=" + i.getCurrentSecurityType()
          + "\nstandard=" + i.getWifiStandard()
          + "\n";
    } catch (Throwable t) {
      Log.w(TAG, "getConnectedWifi: " + t);
      return "";
    }
  }

  @Override public int connectSavedWifi(String ssid, String bssid) {
    if (ssid == null || ssid.isEmpty() || !isWifiEnabled()) return -1;
    try {
      WifiManager wm = wifi();
      if (wm == null) return -1;
      List<WifiConfiguration> configs = wm.getConfiguredNetworks();
      if (configs == null || configs.isEmpty()) return -1;
      WifiConfiguration best = null;
      boolean wantBssid = bssid != null && !bssid.isEmpty();
      for (WifiConfiguration cfg : configs) {
        if (cfg == null || cfg.networkId < 0) continue;
        if (!ssid.equals(stripQuotes(cfg.SSID))) continue;
        if (wantBssid && cfg.BSSID != null && bssid.equalsIgnoreCase(cfg.BSSID)) {
          best = cfg;
          break;
        }
        if (best == null) best = cfg;
      }
      if (best == null) return -1;
      return invokeConnect(wm, int.class, best.networkId) == 0 ? 0 : -1;
    } catch (Throwable t) {
      Log.w(TAG, "connectSavedWifi: " + t);
      return -1;
    }
  }

  @Override public int connectWifi(String ssid, String bssid, int sec, String pass) {
    if (ssid == null || ssid.isEmpty() || !isWifiEnabled()) return -1;
    String p = pass == null ? "" : pass;
    if (!WifiScan.INSTANCE.validSecret(sec, p)) return -1;
    boolean rawHex = WifiScan.INSTANCE.isRawHexPsk(p);
    try {
      WifiManager wm = wifi();
      if (wm != null) {
        WifiConfiguration cfg = new WifiConfiguration();
        cfg.SSID = quote(ssid);
        if (bssid != null && WifiScan.INSTANCE.validBssid(bssid)) cfg.BSSID = bssid.toLowerCase(java.util.Locale.ROOT);
        int secType = switch (sec) {
          case 0 -> 0; // SECURITY_TYPE_OPEN
          case 1 -> 1; // SECURITY_TYPE_WEP
          case 4 -> 4; // SECURITY_TYPE_SAE
          case 6 -> 6; // SECURITY_TYPE_OWE
          default -> 2; // SECURITY_TYPE_PSK
        };
        try {
          Method sp = cfg.getClass().getMethod("setSecurityParams", int.class);
          sp.invoke(cfg, secType);
        } catch (Throwable t) {
          Log.w(TAG, "setSecurityParams: " + t);
        }
        if (sec == 2) {
          cfg.preSharedKey = rawHex ? p : quote(p);
        } else if (sec == 4) {
          cfg.preSharedKey = quote(p);
        } else if (sec == 1) {
          cfg.wepKeys[0] = rawHex ? p : quote(p);
          cfg.wepTxKeyIndex = 0;
        }
        int r = invokeConnect(wm, WifiConfiguration.class, cfg);
        if (r == 0) return 0;
        if (r == -1 && rawHex) return -1;
      }
    } catch (Throwable t) {
      Log.w(TAG, "connectWifi: " + t);
    }
    if (rawHex) return -1;
    String kind = WifiScan.INSTANCE.cmdSecArg(sec);
    if (sec == 0 || sec == 6) {
      return runCmdExit("/system/bin/cmd", "wifi", "connect-network", ssid, kind) == 0 ? 0 : -1;
    }
    return runCmdExit("/system/bin/cmd", "wifi", "connect-network", ssid, kind, p) == 0 ? 0 : -1;
  }
}
