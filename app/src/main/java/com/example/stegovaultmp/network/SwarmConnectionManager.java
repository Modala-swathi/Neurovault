package com.example.stegovaultmp.network;

import android.content.Context;
import android.net.wifi.p2p.WifiP2pConfig;
import android.net.wifi.p2p.WifiP2pDevice;
import android.net.wifi.p2p.WifiP2pDeviceList;
import android.net.wifi.p2p.WifiP2pInfo;
import android.net.wifi.p2p.WifiP2pManager;
import android.os.Looper;
import android.util.Log;

public class SwarmConnectionManager {

    private static final String TAG = "SWARM_CONN";

    private WifiP2pManager manager;
    private WifiP2pManager.Channel channel;
    private Context context;

    private WifiP2pManager.PeerListListener peerListListener;
    private WifiP2pManager.ConnectionInfoListener connectionInfoListener;

    public SwarmConnectionManager(Context ctx) {
        this.context = ctx.getApplicationContext();

        manager = (WifiP2pManager) ctx.getSystemService(Context.WIFI_P2P_SERVICE);

        if (manager == null) {
            Log.e(TAG, "WiFiP2pManager not available");
            return;
        }

        channel = manager.initialize(ctx, Looper.getMainLooper(), null);

        Log.d(TAG, "SwarmConnectionManager initialized");
    }

    // =========================================================
    // DISCOVER PEERS
    // =========================================================
    public void discoverPeers() {

        if (manager == null || channel == null) return;

        manager.discoverPeers(channel, new WifiP2pManager.ActionListener() {
            @Override
            public void onSuccess() {
                Log.d(TAG, "Peer discovery started");
            }

            @Override
            public void onFailure(int reason) {
                Log.e(TAG, "Discovery failed: " + reason);
            }
        });
    }

    // =========================================================
    // LISTEN FOR PEERS
    // =========================================================
    public void setPeerListener(WifiP2pManager.PeerListListener listener) {
        this.peerListListener = listener;

        manager.requestPeers(channel, new WifiP2pManager.PeerListListener() {
            @Override
            public void onPeersAvailable(WifiP2pDeviceList peerList) {

                Log.d(TAG, "Peers found: " + peerList.getDeviceList().size());

                if (peerListListener != null) {
                    peerListListener.onPeersAvailable(peerList);
                }
            }
        });
    }

    // =========================================================
    // CONNECT TO DEVICE
    // =========================================================
    public void connectToDevice(WifiP2pDevice device) {

        if (manager == null || channel == null) return;

        WifiP2pConfig config = new WifiP2pConfig();
        config.deviceAddress = device.deviceAddress;

        manager.connect(channel, config, new WifiP2pManager.ActionListener() {
            @Override
            public void onSuccess() {
                Log.d(TAG, "Connecting to: " + device.deviceName);
            }

            @Override
            public void onFailure(int reason) {
                Log.e(TAG, "Connection failed: " + reason);
            }
        });
    }

    // =========================================================
    // CONNECTION INFO (IMPORTANT FIX)
    // =========================================================
    public void setConnectionInfoListener(WifiP2pManager.ConnectionInfoListener listener) {
        this.connectionInfoListener = listener;

        manager.requestConnectionInfo(channel, new WifiP2pManager.ConnectionInfoListener() {
            @Override
            public void onConnectionInfoAvailable(WifiP2pInfo info) {

                Log.d(TAG, "Connection info received");

                if (connectionInfoListener != null) {
                    connectionInfoListener.onConnectionInfoAvailable(info);
                }

                if (info.groupFormed) {
                    Log.d(TAG, "Group formed. Owner: " + info.isGroupOwner);
                } else {
                    Log.e(TAG, "Group NOT formed");
                }
            }
        });
    }

    // =========================================================
    // DISCONNECT
    // =========================================================
    public void disconnect() {

        if (manager == null || channel == null) return;

        manager.removeGroup(channel, new WifiP2pManager.ActionListener() {
            @Override
            public void onSuccess() {
                Log.d(TAG, "Disconnected from swarm");
            }

            @Override
            public void onFailure(int reason) {
                Log.e(TAG, "Disconnect failed: " + reason);
            }
        });
    }
}