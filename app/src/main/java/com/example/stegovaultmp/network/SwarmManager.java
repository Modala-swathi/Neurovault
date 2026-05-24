package com.example.stegovaultmp.network;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.example.stegovaultmp.model.SwarmNode;
import com.example.stegovaultmp.security.FailoverManager;
import com.example.stegovaultmp.utils.AuditLogger;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * SwarmManager
 *
 * Central manager for all connected swarm devices.
 *
 * Responsibilities:
 * - Store peer devices
 * - Update heartbeats
 * - Detect offline nodes
 * - Trigger failover
 * - Provide peer lists
 */
public class SwarmManager {

    private static final String TAG = "SwarmManager";

    // Node timeout
    private static final long NODE_TIMEOUT = 15000; // 15 sec

    // Monitoring interval
    private static final long MONITOR_INTERVAL = 5000;

    // Singleton instance
    private static SwarmManager instance;

    // Stores all connected peers
    private final ConcurrentHashMap<String, SwarmNode> peerMap =
            new ConcurrentHashMap<>();

    // Context
    private Context context;

    // Monitor thread
    private final Handler monitorHandler =
            new Handler(Looper.getMainLooper());

    private Runnable monitorRunnable;

    /**
     * Private constructor
     */
    private SwarmManager() {
    }

    /**
     * Singleton access
     */
    public static synchronized SwarmManager getInstance() {

        if (instance == null) {
            instance = new SwarmManager();
        }

        return instance;
    }

    /**
     * Initialize manager
     */
    public void initialize(Context context) {

        this.context = context.getApplicationContext();

        startNodeMonitor();

        Log.d(TAG, "SwarmManager initialized");

        AuditLogger.logEvent(
                this.context,
                "SWARM",
                "SwarmManager initialized"
        );
    }

    // =========================================================
    // NODE MANAGEMENT
    // =========================================================

    /**
     * Add a new peer
     */
    public void addPeer(
            String deviceId,
            String deviceName,
            String ipAddress
    ) {

        SwarmNode node =
                new SwarmNode(
                        deviceId,
                        deviceName,
                        ipAddress
                );

        peerMap.put(ipAddress, node);

        Log.d(TAG,
                "Peer added: "
                        + deviceName
                        + " | "
                        + ipAddress);

        AuditLogger.logEvent(
                context,
                "SWARM",
                "Peer joined: "
                        + deviceName
        );
    }

    /**
     * Remove peer
     */
    public void removePeer(String ipAddress) {

        SwarmNode removed =
                peerMap.remove(ipAddress);

        if (removed != null) {

            Log.d(TAG,
                    "Peer removed: "
                            + removed.getDeviceName());

            AuditLogger.logEvent(
                    context,
                    "SWARM",
                    "Peer removed: "
                            + removed.getDeviceName()
            );
        }
    }

    /**
     * Update heartbeat timestamp
     */
    public void updateHeartbeat(
            String ipAddress,
            long timestamp
    ) {

        SwarmNode node =
                peerMap.get(ipAddress);

        if (node != null) {

            node.setLastHeartbeat(timestamp);

            node.setOnline(true);

            Log.d(TAG,
                    "Heartbeat updated for "
                            + node.getDeviceName());

        } else {

            // Unknown peer discovered
            SwarmNode newNode =
                    new SwarmNode(
                            ipAddress,
                            "Unknown Device",
                            ipAddress
                    );

            newNode.setLastHeartbeat(timestamp);

            peerMap.put(ipAddress, newNode);

            Log.d(TAG,
                    "New peer auto-discovered: "
                            + ipAddress);
        }
    }

    /**
     * Get all peers
     */
    public List<SwarmNode> getAllPeers() {

        return new ArrayList<>(peerMap.values());
    }

    /**
     * Get only online peers
     */
    public List<SwarmNode> getOnlinePeers() {

        List<SwarmNode> onlinePeers =
                new ArrayList<>();

        for (SwarmNode node : peerMap.values()) {

            if (node.isOnline()) {
                onlinePeers.add(node);
            }
        }

        return onlinePeers;
    }

    /**
     * Get peer by IP
     */
    public SwarmNode getPeer(String ipAddress) {

        return peerMap.get(ipAddress);
    }

    /**
     * Get peer IP addresses
     */
    public List<String> getPeerIpAddresses() {

        List<String> ipList =
                new ArrayList<>();

        for (SwarmNode node : peerMap.values()) {

            if (node.isOnline()) {
                ipList.add(node.getIpAddress());
            }
        }

        return ipList;
    }

    // =========================================================
    // NODE MONITORING
    // =========================================================

    /**
     * Starts timeout monitor
     */
    private void startNodeMonitor() {

        monitorRunnable = new Runnable() {
            @Override
            public void run() {

                checkOfflineNodes();

                monitorHandler.postDelayed(
                        this,
                        MONITOR_INTERVAL
                );
            }
        };

        monitorHandler.post(monitorRunnable);
    }

    /**
     * Detects offline peers
     */
    private void checkOfflineNodes() {

        long currentTime =
                System.currentTimeMillis();

        Iterator<SwarmNode> iterator =
                peerMap.values().iterator();

        while (iterator.hasNext()) {

            SwarmNode node = iterator.next();

            long diff =
                    currentTime
                            - node.getLastHeartbeat();

            if (diff > NODE_TIMEOUT
                    && node.isOnline()) {

                node.setOnline(false);

                Log.e(TAG,
                        "Peer offline: "
                                + node.getDeviceName());

                AuditLogger.logEvent(
                        context,
                        "SWARM",
                        "Peer offline detected: "
                                + node.getDeviceName()
                );

                // Trigger failover
                triggerFailover(node);
            }
        }
    }

    // =========================================================
    // FAILOVER
    // =========================================================

    /**
     * Starts failover process
     */
    private void triggerFailover(
            SwarmNode offlineNode
    ) {

        try {

            Log.d(TAG,
                    "Starting failover for "
                            + offlineNode.getDeviceName());

            AuditLogger.logEvent(
                    context,
                    "SWARM",
                    "Failover triggered for "
                            + offlineNode.getDeviceName()
            );

            FailoverManager
                    .getInstance(context)
                    .handleOfflinePeer(offlineNode);

        } catch (Exception e) {

            Log.e(TAG,
                    "Failover error",
                    e);

            AuditLogger.logEvent(
                    context,
                    "SWARM",
                    "Failover error: "
                            + e.getMessage()
            );
        }
    }

    // =========================================================
    // UTILITY METHODS
    // =========================================================

    /**
     * Returns online node count
     */
    public int getOnlineNodeCount() {

        int count = 0;

        for (SwarmNode node : peerMap.values()) {

            if (node.isOnline()) {
                count++;
            }
        }

        return count;
    }

    /**
     * Clears all peers
     */
    public void clearPeers() {

        peerMap.clear();

        Log.d(TAG,
                "All swarm peers cleared");
    }

    /**
     * Stops monitoring
     */
    public void shutdown() {

        if (monitorRunnable != null) {

            monitorHandler.removeCallbacks(
                    monitorRunnable
            );
        }

        peerMap.clear();

        Log.d(TAG,
                "SwarmManager shutdown");

        AuditLogger.logEvent(
                context,
                "SWARM",
                "SwarmManager shutdown"
        );
    }
}