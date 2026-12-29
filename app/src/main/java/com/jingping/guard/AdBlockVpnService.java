package com.jingping.guard;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.VpnService;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.system.OsConstants;
import android.util.Log;

import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * A DNS-only local VPN. Only DNS packets are taken from the TUN device, so
 * normal browsing traffic never passes through this app. Blocked names get a
 * local sinkhole answer; everything else is forwarded to a public resolver.
 */
public class AdBlockVpnService extends VpnService {
    private static final String TAG = "JingPingVpn";
    private static final String DNS_VIRTUAL_IP = "10.111.222.2";
    private static final int DNS_PORT = 53;
    private static final String[] UPSTREAM_DNS = {"223.5.5.5", "119.29.29.29", "114.114.114.114"};

    private static volatile boolean sRunning;
    private static volatile AdBlockVpnService sInstance;

    /** Immutable current upstream list; replaced atomically on network changes. */
    private volatile List<String> upstreamDns = Collections.emptyList();

    private final Object tunWriteLock = new Object();
    private final Object statLock = new Object();
    private volatile boolean stopping;
    private ConnectivityManager.NetworkCallback networkCallback;
    private ParcelFileDescriptor tunFd;
    private FileInputStream tunIn;
    private FileOutputStream tunOut;
    private Thread readerThread;
    private ThreadPoolExecutor resolverPool;
    private BlockList blockList;
    private long pendingBlocked;
    private int nextIpId = 1;
    private final Handler protectionHandler = new Handler(Looper.getMainLooper());
    private final Runnable protectionCheck = new Runnable() {
        @Override
        public void run() {
            Notifier.updateAccessibilityAlert(AdBlockVpnService.this);
            protectionHandler.postDelayed(this, 30000L);
        }
    };

    public static boolean isRunning() {
        return sRunning;
    }

    /**
     * Blocked DNS answers are counted in memory and persisted in small batches
     * to avoid a disk write per query. UI screens call this before reading the
     * counters so the display reflects recent blocks immediately.
     */
    public static void flushPendingStats() {
        AdBlockVpnService service = sInstance;
        if (service != null) service.flushBlocked();
    }

    /** Only call after VpnService.prepare() has returned null / consent was given. */
    public static void startVpn(Context context) {
        Prefs.setVpnDesired(context, true);
        Intent intent = new Intent(context, AdBlockVpnService.class);
        if (Build.VERSION.SDK_INT >= 26) {
            context.startForegroundService(intent);
        } else {
            context.startService(intent);
        }
    }

    public static void stopVpn(Context context) {
        Prefs.setVpnDesired(context, false);
        Prefs.setVpnRunning(context, false);
        context.stopService(new Intent(context, AdBlockVpnService.class));
    }

    @Override
    public void onCreate() {
        super.onCreate();
        sInstance = this;
        Notifier.createChannels(this);
        registerNetworkCallbackCompat();
        protectionHandler.removeCallbacks(protectionCheck);
        // Let the accessibility service finish binding after boot/reopen before
        // deciding that it is missing.
        protectionHandler.postDelayed(protectionCheck, 15000L);
    }

    private void registerNetworkCallbackCompat() {
        if (Build.VERSION.SDK_INT < 24) return;
        try {
            ConnectivityManager manager = (ConnectivityManager) getSystemService(
                    Context.CONNECTIVITY_SERVICE);
            if (manager == null) return;
            networkCallback = new ConnectivityManager.NetworkCallback() {
                @Override
                public void onAvailable(Network network) {
                    refreshUpstreams();
                }

                @Override
                public void onLinkPropertiesChanged(Network network, LinkProperties linkProperties) {
                    refreshUpstreams();
                }
            };
            manager.registerDefaultNetworkCallback(networkCallback);
        } catch (Exception e) {
            Log.w(TAG, "Unable to watch network changes", e);
            networkCallback = null;
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        boolean desiredBefore = Prefs.isVpnDesired(this);
        if (intent != null) {
            Prefs.setVpnDesired(this, true);
        } else if (!desiredBefore) {
            stopSelf();
            return START_NOT_STICKY;
        }

        try {
            startForegroundCompat();
        } catch (Exception e) {
            Log.e(TAG, "Unable to enter foreground", e);
            stopSelf();
            return START_NOT_STICKY;
        }

        if (sRunning) return START_STICKY;

        if (VpnService.prepare(this) != null) {
            Log.w(TAG, "VPN permission is not available");
            Notifier.notifyProtectionNeedsAttention(this,
                    "广告过滤还没有拿到系统的 VPN 授权。点开按引导重新开启即可。");
            stopForegroundCompat();
            stopSelf();
            return START_NOT_STICKY;
        }

        if (!startTunnel()) {
            Notifier.notifyProtectionNeedsAttention(this,
                    "广告过滤启动失败，可能被另一个 VPN 占用或被系统限制。点开重试，或先关闭其他 VPN。");
            stopForegroundCompat();
            stopSelf();
            return START_NOT_STICKY;
        }
        return START_STICKY;
    }

    private void startForegroundCompat() {
        android.app.Notification notification = Notifier.buildStatusNotification(this);
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(Notifier.ID_STATUS, notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(Notifier.ID_STATUS, notification);
        }
    }

    private void stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= 24) {
            stopForeground(STOP_FOREGROUND_REMOVE);
        } else {
            stopForeground(true);
        }
    }

    private boolean startTunnel() {
        blockList = BlockList.load(this);
        refreshUpstreams();
        try {
            Builder builder = new Builder();
            builder.setSession(getString(R.string.app_name) + " 广告过滤");
            builder.setMtu(1500);
            builder.addAddress("10.111.222.1", 30);
            builder.addDnsServer(DNS_VIRTUAL_IP);
            // Route ONLY the virtual DNS alias. Public resolvers are reached from
            // protected upstream sockets, and hard-coded DoH/TCP traffic to them
            // must not be swallowed by this VPN.
            builder.addRoute(DNS_VIRTUAL_IP, 32);
            // We only take over IPv4 DNS. Explicitly leave both families allowed
            // rather than blackholing IPv6 traffic; allowBypass() keeps apps that
            // need a direct socket (e.g. casting) working.
            builder.allowFamily(OsConstants.AF_INET);
            builder.allowFamily(OsConstants.AF_INET6);
            builder.allowBypass();
            if (Build.VERSION.SDK_INT >= 29) {
                builder.setMetered(false);
            }
            builder.setBlocking(true);

            ParcelFileDescriptor fd = builder.establish();
            if (fd == null) {
                Log.e(TAG, "establish() returned null");
                return false;
            }
            tunFd = fd;
            tunIn = new FileInputStream(fd.getFileDescriptor());
            tunOut = new FileOutputStream(fd.getFileDescriptor());
            stopping = false;

            resolverPool = new ThreadPoolExecutor(
                    3, 3, 30L, TimeUnit.SECONDS,
                    new ArrayBlockingQueue<>(256),
                    new ThreadFactory() {
                        private int count;

                        @Override
                        public Thread newThread(Runnable r) {
                            Thread thread = new Thread(r, "jp-dns-resolver-" + (++count));
                            thread.setDaemon(true);
                            return thread;
                        }
                    },
                    new ThreadPoolExecutor.DiscardPolicy());

            readerThread = new Thread(new Runnable() {
                @Override
                public void run() {
                    readLoop();
                }
            }, "jp-dns-reader");
            readerThread.start();

            sRunning = true;
            Prefs.setVpnRunning(this, true);
            Prefs.setVpnDesired(this, true);
            Log.i(TAG, "DNS filter started");
            return true;
        } catch (Exception e) {
            Log.e(TAG, "Unable to start DNS filter", e);
            closeTunnel();
            return false;
        }
    }

    private void readLoop() {
        final FileInputStream input = tunIn;
        if (input == null) return;
        byte[] packet = new byte[32767];
        while (!stopping) {
            int length;
            try {
                length = input.read(packet);
            } catch (Exception e) {
                if (!stopping) Log.w(TAG, "TUN read stopped", e);
                break;
            }
            if (length <= 0) {
                if (stopping) break;
                Log.w(TAG, "TUN read returned " + length + "; stopping service");
                break;
            }
            try {
                handlePacket(packet, length);
            } catch (RuntimeException e) {
                // One malformed/racy packet must never kill the only reader thread.
                Log.w(TAG, "Dropped packet after unexpected error", e);
            }
        }
        if (!stopping) {
            Log.w(TAG, "TUN reader exited unexpectedly; stopping service");
            stopSelf();
        }
    }

    private void handlePacket(byte[] packet, int length) {
        DnsPacket.UdpView udp = DnsPacket.parseIpv4Udp(packet, length);
        if (udp == null || udp.dstPort != DNS_PORT) return;

        DnsPacket.DnsQuery query = DnsPacket.parseDnsQuery(packet, udp.payloadOffset, udp.payloadLength);
        if (query == null) return;

        if (blockList != null && blockList.isBlocked(query.name)) {
            byte[] answer = DnsPacket.buildBlockedDnsResponse(packet, udp.payloadOffset, query);
            sendDnsPayload(udp.dstIp, DNS_PORT, udp.srcIp, udp.srcPort,
                    answer, 0, answer.length);
            countBlocked();
            return;
        }

        final ThreadPoolExecutor pool = resolverPool;
        if (pool == null) return;
        final byte[] dnsQuery = Arrays.copyOfRange(
                packet, udp.payloadOffset, udp.payloadOffset + udp.payloadLength);
        final byte[] clientIp = udp.srcIp.clone();
        final byte[] originalDstIp = udp.dstIp.clone();
        final int clientPort = udp.srcPort;
        try {
            pool.execute(new Runnable() {
                @Override
                public void run() {
                    forwardQuery(dnsQuery, clientIp, clientPort, originalDstIp, query);
                }
            });
        } catch (RejectedExecutionException e) {
            Log.w(TAG, "DNS queue full; dropping query");
        }
    }

    private void forwardQuery(byte[] dnsQuery, byte[] clientIp, int clientPort,
                              byte[] originalDstIp, DnsPacket.DnsQuery query) {
        if (stopping) return;
        byte[] response = null;
        for (String upstream : upstreamDns) {
            DatagramSocket socket = null;
            try {
                InetAddress address = InetAddress.getByAddress(parseIpv4(upstream));
                socket = new DatagramSocket();
                if (!protect(socket)) {
                    Log.w(TAG, "protect() failed for upstream socket");
                    continue;
                }
                socket.connect(address, DNS_PORT);
                socket.setSoTimeout(1200);
                socket.send(new DatagramPacket(dnsQuery, dnsQuery.length));
                byte[] buffer = new byte[4096];
                DatagramPacket incoming = new DatagramPacket(buffer, buffer.length);
                socket.receive(incoming);
                if (incoming.getLength() >= 12
                        && buffer[0] == dnsQuery[0] && buffer[1] == dnsQuery[1]
                        && (buffer[2] & 0x80) != 0) {
                    response = Arrays.copyOf(buffer, incoming.getLength());
                    break;
                }
            } catch (SocketTimeoutException e) {
                // Try the next resolver.
            } catch (Exception e) {
                if (!stopping) Log.w(TAG, "Upstream resolver failed", e);
            } finally {
                if (socket != null) socket.close();
            }
        }
        if (stopping) return;

        if (response == null) {
            response = DnsPacket.buildServFailResponse(dnsQuery, 0, query);
        }
        sendDnsPayload(originalDstIp, DNS_PORT, clientIp, clientPort, response, 0, response.length);
    }

    private void sendDnsPayload(byte[] srcIp, int srcPort, byte[] dstIp, int dstPort,
                                byte[] payload, int offset, int length) {
        int id;
        synchronized (statLock) {
            id = nextIpId++;
            if (nextIpId > 65535) nextIpId = 1;
        }
        byte[] out = DnsPacket.buildUdpPacket(srcIp, srcPort, dstIp, dstPort, payload, offset, length, id);
        final FileOutputStream output = tunOut;
        if (out == null || output == null) return;
        try {
            synchronized (tunWriteLock) {
                if (!stopping) output.write(out);
            }
        } catch (Exception e) {
            if (!stopping) Log.w(TAG, "TUN write failed", e);
        }
    }

    private void refreshUpstreams() {
        List<String> newest = new ArrayList<>();
        try {
            ConnectivityManager manager = (ConnectivityManager) getSystemService(
                    Context.CONNECTIVITY_SERVICE);
            if (manager != null) {
                // Prefer the active network while we are not the active VPN, then
                // validated underlying networks, then any remaining non-VPN network.
                Network active = manager.getActiveNetwork();
                addDnsFromNetwork(manager, active, newest);
                if (newest.size() < 2) {
                    for (Network network : manager.getAllNetworks()) {
                        if (network.equals(active)) continue;
                        NetworkCapabilities caps = manager.getNetworkCapabilities(network);
                        if (caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
                            addDnsFromNetwork(manager, network, newest);
                        }
                    }
                }
                if (newest.size() < 2) {
                    for (Network network : manager.getAllNetworks()) {
                        if (network.equals(active)) continue;
                        addDnsFromNetwork(manager, network, newest);
                    }
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Unable to read network DNS servers", e);
        }
        for (String fallback : UPSTREAM_DNS) {
            if (newest.contains(fallback)) continue;
            newest.add(fallback);
            if (newest.size() >= 4) break;
        }
        upstreamDns = Collections.unmodifiableList(newest);
    }

    private void addDnsFromNetwork(ConnectivityManager manager, Network network, List<String> out) {
        if (network == null || out.size() >= 2) return;
        NetworkCapabilities caps = manager.getNetworkCapabilities(network);
        if (caps == null || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                || caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
            return;
        }
        LinkProperties props = manager.getLinkProperties(network);
        if (props == null) return;
        for (InetAddress address : props.getDnsServers()) {
            if (!(address instanceof Inet4Address)) continue;
            String host = address.getHostAddress();
            if (host == null || DNS_VIRTUAL_IP.equals(host) || out.contains(host)) continue;
            out.add(host);
            if (out.size() >= 2) return;
        }
    }

    private static byte[] parseIpv4(String text) {
        String[] parts = text.split("\\.");
        if (parts.length != 4) return null;
        byte[] out = new byte[4];
        for (int i = 0; i < 4; i++) {
            out[i] = (byte) Integer.parseInt(parts[i]);
        }
        return out;
    }

    private void countBlocked() {
        synchronized (statLock) {
            pendingBlocked++;
            if (pendingBlocked >= 20) flushBlockedLocked();
        }
    }

    private void flushBlocked() {
        synchronized (statLock) {
            flushBlockedLocked();
        }
    }

    private void flushBlockedLocked() {
        if (pendingBlocked > 0) {
            Prefs.addStat(this, Prefs.STAT_AD_BLOCKED, pendingBlocked);
            pendingBlocked = 0;
        }
    }

    @Override
    public void onRevoke() {
        Log.i(TAG, "VPN permission was revoked by the system or another VPN");
        Prefs.setVpnDesired(this, false);
        closeTunnel();
        if (!Prefs.isVpnDesired(this)) {
            Notifier.notifyProtectionNeedsAttention(this,
                    "广告过滤已关闭，可能是系统或其他 VPN 接管了连接。点开可以重新开启。");
        }
        stopSelf();
    }

    @Override
    public void onDestroy() {
        if (sInstance == this) sInstance = null;
        protectionHandler.removeCallbacks(protectionCheck);
        if (networkCallback != null) {
            try {
                ConnectivityManager manager = (ConnectivityManager) getSystemService(
                        Context.CONNECTIVITY_SERVICE);
                if (manager != null) manager.unregisterNetworkCallback(networkCallback);
            } catch (Exception ignored) {
            }
            networkCallback = null;
        }
        closeTunnel();
        stopForegroundCompat();
        super.onDestroy();
    }

    private void closeTunnel() {
        stopping = true;
        sRunning = false;
        Prefs.setVpnRunning(this, false);
        flushBlocked();

        if (readerThread != null) {
            readerThread.interrupt();
            readerThread = null;
        }
        if (resolverPool != null) {
            resolverPool.shutdownNow();
            resolverPool = null;
        }
        try {
            if (tunIn != null) tunIn.close();
        } catch (Exception ignored) {
        }
        try {
            if (tunOut != null) tunOut.close();
        } catch (Exception ignored) {
        }
        try {
            if (tunFd != null) tunFd.close();
        } catch (Exception ignored) {
        }
        tunIn = null;
        tunOut = null;
        tunFd = null;
    }
}
