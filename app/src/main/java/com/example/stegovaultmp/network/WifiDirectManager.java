package com.example.stegovaultmp.network;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.NetworkInfo;
import android.net.wifi.p2p.WifiP2pConfig;
import android.net.wifi.p2p.WifiP2pDevice;
import android.net.wifi.p2p.WifiP2pGroup;
import android.net.wifi.p2p.WifiP2pInfo;
import android.net.wifi.p2p.WifiP2pManager;
import android.net.wifi.WpsInfo;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.Manifest;
import android.content.pm.PackageManager;

import androidx.core.content.ContextCompat;

import com.example.stegovaultmp.network.SwarmManager;
import com.example.stegovaultmp.utils.AuditLogger;

import java.util.ArrayList;
import java.util.List;

public class WifiDirectManager {

    private static final String TAG = "WifiDirectManager";

    public interface PeerDiscoveryListener {
        void onPeersFound(List<WifiP2pDevice> peers);
        void onDiscoveryFailed(String reason);
    }

    public interface ConnectionListener {
        void onConnected(String groupOwnerAddress, boolean isGroupOwner);
        void onFailed(String reason);
    }

    private final Activity activity;
    private final WifiP2pManager manager;
    private final WifiP2pManager.Channel channel;

    private BroadcastReceiver receiver;
    private boolean receiverRegistered = false;

    private PeerDiscoveryListener peerDiscoveryListener;
    private ConnectionListener connectionListener;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public WifiDirectManager(Activity activity) {
        this.activity = activity;

        this.manager = (WifiP2pManager) activity.getSystemService(Context.WIFI_P2P_SERVICE);

        this.channel = manager == null
                ? null
                : manager.initialize(activity, activity.getMainLooper(), null);
    }

    public boolean isReady() {
        return manager != null && channel != null;
    }

    // =========================================================
    // DISCOVERY
    // =========================================================

    public void startDiscovery(
            PeerDiscoveryListener peerListener,
            ConnectionListener connListener
    ) {

        this.peerDiscoveryListener = peerListener;
        this.connectionListener = connListener;

        if (!isReady()) {
            connListener.onFailed("Wi-Fi Direct not available");
            return;
        }

        registerReceiverIfNeeded();

        requireWifiPermissionOrFail(() -> {
            resetP2pState(() -> discoverPeersInternal());
        });
    }
    private boolean hasWifiPermissions() {
        if (activity.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            return false;
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return activity.checkSelfPermission(Manifest.permission.NEARBY_WIFI_DEVICES)
                    == PackageManager.PERMISSION_GRANTED;
        }

        return true;
    }
    private void requireWifiPermissionOrFail(Runnable action) {

        if (!hasWifiPermissions()) {

            if (connectionListener != null) {
                connectionListener.onFailed(
                        "WiFi Direct permission not granted"
                );
            }

            return;
        }

        try {
            action.run();
        } catch (SecurityException e) {

            if (connectionListener != null) {
                connectionListener.onFailed("Permission denied: " + e.getMessage());
            }
        }
    }

    private void discoverPeersInternal() {

        manager.discoverPeers(channel, new WifiP2pManager.ActionListener() {
            @Override
            public void onSuccess() {
                Log.d(TAG, "Peer discovery started");
            }

            @Override
            public void onFailure(int reason) {

                String msg = "Discovery failed: " + reasonToText(reason);

                Log.e(TAG, msg);

                if (peerDiscoveryListener != null) {
                    peerDiscoveryListener.onDiscoveryFailed(msg);
                }
            }
        });
    }

    // =========================================================
    // CONNECTION
    // =========================================================

    public void connectToPeer(
            WifiP2pDevice device,
            ConnectionListener connListener
    ) {

        this.connectionListener = connListener;

        if (!isReady()) {
            connListener.onFailed("Wi-Fi Direct not available");
            return;
        }

        registerReceiverIfNeeded();

        requireWifiPermissionOrFail(() -> {
            WifiP2pConfig config = new WifiP2pConfig();
            config.deviceAddress = device.deviceAddress;
            config.wps.setup = WpsInfo.PBC;

            manager.connect(channel, config, new WifiP2pManager.ActionListener() {
                @Override
                public void onSuccess() {
                    Log.d(TAG, "Connecting to peer...");
                }

                @Override
                public void onFailure(int reason) {
                    connListener.onFailed("Connect failed: " + reasonToText(reason));
                }
            });
        });
    }

    // =========================================================
    // GROUP CREATION
    // =========================================================

    public void createGroup(ConnectionListener connListener) {

        this.connectionListener = connListener;

        if (!isReady()) {
            connListener.onFailed("Wi-Fi Direct not available");
            return;
        }

        registerReceiverIfNeeded();

        requireWifiPermissionOrFail(() -> {
            manager.createGroup(channel, new WifiP2pManager.ActionListener() {
                @Override
                public void onSuccess() {
                    Log.d(TAG, "Group creation initiated");
                }

                @Override
                public void onFailure(int reason) {
                    connListener.onFailed("Group failed: " + reasonToText(reason));
                }
            });
        });
    }

    // =========================================================
    // SWARM INTEGRATION (IMPORTANT PART)
    // =========================================================
    public void removeGroup() {

        if (!isReady()) {
            return;
        }

        try {
            manager.removeGroup(channel, new WifiP2pManager.ActionListener() {
                @Override
                public void onSuccess() {
                    // group removed successfully
                }

                @Override
                public void onFailure(int reason) {
                    // optional logging
                }
            });
        } catch (Exception ignored) {}
    }
    private void registerToSwarm(WifiP2pDevice device, String ip) {

        SwarmManager.getInstance().addPeer(
                device.deviceAddress,
                device.deviceName != null ? device.deviceName : "Unknown",
                ip
        );

        AuditLogger.log(
                activity,
                "SWARM Peer registered: " + device.deviceName
        );
    }

    private void removeFromSwarm(String ip) {

        SwarmManager.getInstance().removePeer(ip);

        AuditLogger.log(
                activity,
                "SWARM Peer removed: " + ip
        );
    }

    // =========================================================
    // BROADCAST RECEIVER
    // =========================================================

    private void registerReceiverIfNeeded() {

        if (receiverRegistered) return;

        IntentFilter filter = new IntentFilter();

        filter.addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION);
        filter.addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION);
        filter.addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION);
        filter.addAction(WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION);

        receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {

                String action = intent.getAction();

                // -------------------------------------------------
                // STATE CHANGE
                // -------------------------------------------------
                if (WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION.equals(action)) {

                    int state = intent.getIntExtra(
                            WifiP2pManager.EXTRA_WIFI_STATE,
                            -1
                    );

                    if (state != WifiP2pManager.WIFI_P2P_STATE_ENABLED) {

                        if (connectionListener != null) {
                            connectionListener.onFailed(
                                    "Wi-Fi Direct disabled"
                            );
                        }
                    }
                }

                // -------------------------------------------------
                // PEERS FOUND
                // -------------------------------------------------
                if (WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION.equals(action)) {
                    requireWifiPermissionOrFail(() -> {
                        manager.requestPeers(channel, peerList -> {

                            List<WifiP2pDevice> peers =
                                    new ArrayList<>(peerList.getDeviceList());

                            if (peerDiscoveryListener != null) {
                                peerDiscoveryListener.onPeersFound(peers);
                            }
                        });
                    });
                }

                // -------------------------------------------------
                // CONNECTION STATE
                // -------------------------------------------------
                if (WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION.equals(action)) {
                    requireWifiPermissionOrFail(() -> {
                        manager.requestConnectionInfo(channel, info -> {
                            if (info != null && info.groupFormed) {
                                String ip = info.groupOwnerAddress != null
                                        ? info.groupOwnerAddress.getHostAddress()
                                        : null;
                                boolean isGroupOwner = info.isGroupOwner;

                                if (connectionListener != null) {
                                    connectionListener.onConnected(ip, isGroupOwner);
                                }

                                // 🔥 SWARM REGISTRATION HOOK
                                manager.requestGroupInfo(channel, (WifiP2pGroup group) -> {
                                    if (group != null && group.getOwner() != null) {
                                        WifiP2pDevice owner = group.getOwner();
                                        registerToSwarm(owner, ip);
                                    }
                                });
                            } else {
                                // Disconnected → remove from swarm
                                manager.requestGroupInfo(channel, group -> {
                                    if (group != null && group.getOwner() != null) {
                                        removeFromSwarm(group.getOwner().deviceAddress);
                                    }
                                });
                            }
                        });
                    });
                }
            }
        };

        activity.registerReceiver(receiver, filter);

        receiverRegistered = true;
    }

    // =========================================================
    // RESET / CLEAN STATE
    // =========================================================

    private void resetP2pState(Runnable next) {

        manager.removeGroup(channel, new WifiP2pManager.ActionListener() {
            @Override
            public void onSuccess() {
                mainHandler.postDelayed(next, 600);
            }

            @Override
            public void onFailure(int reason) {
                mainHandler.postDelayed(next, 600);
            }
        });
    }

    // =========================================================
    // STOP
    // =========================================================

    public void stop() {
        if (receiverRegistered && receiver != null) {
            try {
                activity.unregisterReceiver(receiver);
            } catch (Exception ignored) {}
            receiverRegistered = false;
        }
    }

    // =========================================================
    // UTIL
    // =========================================================

    private String reasonToText(int reason) {

        if (reason == WifiP2pManager.ERROR) return "ERROR";
        if (reason == WifiP2pManager.BUSY) return "BUSY";
        if (reason == WifiP2pManager.P2P_UNSUPPORTED) return "UNSUPPORTED";

        return String.valueOf(reason);
    }
}