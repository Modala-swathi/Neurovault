package com.example.stegovaultmp.security;

import android.content.Context;
import android.util.Log;

import com.example.stegovaultmp.model.SwarmNode;
import com.example.stegovaultmp.network.SwarmManager;
import com.example.stegovaultmp.utils.AuditLogger;

import java.io.File;
import java.util.List;

/**
 * FailoverManager
 *
 * Handles:
 * - Offline device recovery
 * - Encrypted shard migration
 * - Redundant backup reassignment
 * - Swarm self-healing
 */
public class FailoverManager {

    private static final String TAG = "FailoverManager";

    // Singleton instance
    private static FailoverManager instance;

    private final Context context;

    /**
     * Private constructor
     */
    private FailoverManager(Context context) {
        this.context = context.getApplicationContext();
    }

    /**
     * Singleton access
     */
    public static synchronized FailoverManager getInstance(
            Context context
    ) {

        if (instance == null) {
            instance = new FailoverManager(context);
        }

        return instance;
    }

    // =========================================================
    // MAIN FAILOVER LOGIC
    // =========================================================

    /**
     * Handles offline peer recovery
     */
    public void handleOfflinePeer(
            SwarmNode offlineNode
    ) {

        try {

            Log.e(TAG,
                    "Handling offline node: "
                            + offlineNode.getDeviceName());

            AuditLogger.logEvent(
                    context,
                    "FAILOVER",
                    "Offline node detected: "
                            + offlineNode.getDeviceName()
            );

            // STEP 1
            // Find replacement node
            SwarmNode replacementNode =
                    findReplacementNode(
                            offlineNode
                    );

            if (replacementNode == null) {

                Log.e(TAG,
                        "No replacement node available");

                AuditLogger.logEvent(
                        context,
                        "FAILOVER",
                        "No replacement node available"
                );

                return;
            }

            Log.d(TAG,
                    "Replacement node selected: "
                            + replacementNode.getDeviceName());

            // STEP 2
            // Recover encrypted shards/files
            migrateOfflineNodeData(
                    offlineNode,
                    replacementNode
            );

            // STEP 3
            // Reassign ownership metadata
            reassignNodeOwnership(
                    offlineNode,
                    replacementNode
            );

            // STEP 4
            // Final log
            AuditLogger.logEvent(
                    context,
                    "FAILOVER",
                    "Failover completed from "
                            + offlineNode.getDeviceName()
                            + " to "
                            + replacementNode.getDeviceName()
            );

            Log.d(TAG,
                    "Failover completed successfully");

        } catch (Exception e) {

            Log.e(TAG,
                    "Failover failed",
                    e);

            AuditLogger.logEvent(
                    context,
                    "FAILOVER",
                    "Failover error: "
                            + e.getMessage()
            );
        }
    }

    // =========================================================
    // REPLACEMENT NODE SELECTION
    // =========================================================

    /**
     * Finds healthiest online node
     */
    private SwarmNode findReplacementNode(
            SwarmNode offlineNode
    ) {

        List<SwarmNode> onlineNodes =
                SwarmManager.getInstance()
                        .getOnlinePeers();

        SwarmNode bestNode = null;

        long highestStorage = 0;

        for (SwarmNode node : onlineNodes) {

            // Skip offline node
            if (node.getIpAddress()
                    .equals(offlineNode.getIpAddress())) {
                continue;
            }

            // Prefer highest storage node
            if (node.getStorageAvailable()
                    > highestStorage) {

                highestStorage =
                        node.getStorageAvailable();

                bestNode = node;
            }
        }

        return bestNode;
    }

    // =========================================================
    // DATA MIGRATION
    // =========================================================

    /**
     * Migrates encrypted data
     */
    private void migrateOfflineNodeData(
            SwarmNode offlineNode,
            SwarmNode replacementNode
    ) {

        try {

            Log.d(TAG,
                    "Migrating encrypted data");

            AuditLogger.logEvent(
                    context,
                    "FAILOVER",
                    "Migrating encrypted data"
            );

            // Example vault directory
            File vaultDir =
                    new File(
                            context.getFilesDir(),
                            "vault"
                    );

            if (!vaultDir.exists()) {

                Log.e(TAG,
                        "Vault directory missing");

                return;
            }

            File[] encryptedFiles =
                    vaultDir.listFiles();

            if (encryptedFiles == null
                    || encryptedFiles.length == 0) {

                Log.d(TAG,
                        "No encrypted files found");

                return;
            }

            for (File file : encryptedFiles) {

                if (!file.isFile()) {
                    continue;
                }

                Log.d(TAG,
                        "Migrating file: "
                                + file.getName());

                AuditLogger.logEvent(
                        context,
                        "FAILOVER",
                        "Migrating: "
                                + file.getName()
                );

                // Secure transfer
                SecureMigrationManager
                        .getInstance(context)
                        .transferEncryptedFile(
                                file,
                                replacementNode
                        );
            }

        } catch (Exception e) {

            Log.e(TAG,
                    "Migration failed",
                    e);

            AuditLogger.logEvent(
                    context,
                    "FAILOVER",
                    "Migration failed: "
                            + e.getMessage()
            );
        }
    }

    // =========================================================
    // OWNERSHIP REASSIGNMENT
    // =========================================================

    /**
     * Reassigns shard ownership
     */
    private void reassignNodeOwnership(
            SwarmNode offlineNode,
            SwarmNode replacementNode
    ) {

        try {

            Log.d(TAG,
                    "Reassigning shard ownership");

            AuditLogger.logEvent(
                    context,
                    "FAILOVER",
                    "Reassigning shard ownership"
            );

            // TODO:
            // Later connect this with:
            // SplitKeyActivity
            // RecoverKeyActivity
            // SecretShareDatabase

            /*
             Example:

             share_2 belonged to Device B
             Device B offline

             Now:
             share_2 assigned to Device C
             */

        } catch (Exception e) {

            Log.e(TAG,
                    "Ownership reassignment failed",
                    e);
        }
    }

    // =========================================================
    // BATTERY CRITICAL FAILOVER
    // =========================================================

    /**
     * Optional:
     * Trigger migration before shutdown
     */
    public void handleLowBatteryNode(
            SwarmNode node
    ) {

        try {

            Log.w(TAG,
                    "Low battery detected on "
                            + node.getDeviceName());

            AuditLogger.logEvent(
                    context,
                    "FAILOVER",
                    "Low battery failover: "
                            + node.getDeviceName()
            );

            SwarmNode replacementNode =
                    findReplacementNode(node);

            if (replacementNode != null) {

                migrateOfflineNodeData(
                        node,
                        replacementNode
                );
            }

        } catch (Exception e) {

            Log.e(TAG,
                    "Low battery failover failed",
                    e);
        }
    }

    // =========================================================
    // NETWORK DISCONNECT FAILOVER
    // =========================================================

    /**
     * Handles WiFi Direct disconnects
     */
    public void handleNetworkDisconnect(
            SwarmNode node
    ) {

        try {

            Log.w(TAG,
                    "Network disconnect detected");

            AuditLogger.logEvent(
                    context,
                    "FAILOVER",
                    "Network disconnect: "
                            + node.getDeviceName()
            );

            handleOfflinePeer(node);

        } catch (Exception e) {

            Log.e(TAG,
                    "Disconnect failover failed",
                    e);
        }
    }

    // =========================================================
    // MANUAL FAILOVER
    // =========================================================

    /**
     * User-triggered backup migration
     */
    public void manualFailover(
            String targetIp
    ) {

        try {

            SwarmNode target =
                    SwarmManager.getInstance()
                            .getPeer(targetIp);

            if (target == null) {

                Log.e(TAG,
                        "Target node not found");

                return;
            }

            File vaultDir =
                    new File(
                            context.getFilesDir(),
                            "vault"
                    );

            File[] files =
                    vaultDir.listFiles();

            if (files == null) {
                return;
            }

            for (File file : files) {

                SecureMigrationManager
                        .getInstance(context)
                        .transferEncryptedFile(
                                file,
                                target
                        );
            }

            AuditLogger.logEvent(
                    context,
                    "FAILOVER",
                    "Manual failover completed"
            );

        } catch (Exception e) {

            Log.e(TAG,
                    "Manual failover failed",
                    e);
        }
    }
}