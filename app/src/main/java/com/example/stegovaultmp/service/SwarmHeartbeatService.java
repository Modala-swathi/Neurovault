package com.example.stegovaultmp.service;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

import com.example.stegovaultmp.R;
import com.example.stegovaultmp.network.SwarmManager;
import com.example.stegovaultmp.utils.AuditLogger;

import org.json.JSONObject;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.util.List;

/**
 * SwarmHeartbeatService
 *
 * Sends heartbeat packets to all connected peers
 * and listens for incoming heartbeats.
 */
public class SwarmHeartbeatService extends Service {

    private static final String TAG = "SwarmHeartbeat";

    // Heartbeat settings
    private static final int HEARTBEAT_INTERVAL = 5000; // 5 sec
    private static final int HEARTBEAT_PORT = 45454;

    private Handler heartbeatHandler;
    private Runnable heartbeatRunnable;

    private DatagramSocket receiveSocket;
    private boolean isRunning = false;

    private Thread receiverThread;

    @Override
    public void onCreate() {
        super.onCreate();

        Log.d(TAG, "SwarmHeartbeatService started");

        AuditLogger.logEvent(
                this,
                "SWARM",
                "Heartbeat service started"
        );

        startForegroundServiceNotification();

        isRunning = true;

        heartbeatHandler = new Handler(Looper.getMainLooper());

        startHeartbeatSender();

        startHeartbeatReceiver();
    }

    /**
     * Foreground notification
     */
    private void startForegroundServiceNotification() {

        String channelId = "swarm_heartbeat_channel";

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {

            NotificationChannel channel = new NotificationChannel(
                    channelId,
                    "Swarm Heartbeat",
                    NotificationManager.IMPORTANCE_LOW
            );

            NotificationManager manager =
                    getSystemService(NotificationManager.class);

            if (manager != null) {
                manager.createNotificationChannel(channel);
            }
        }

        Notification notification = new NotificationCompat.Builder(this, channelId)
                .setContentTitle("StegoVault Swarm Active")
                .setContentText("Monitoring peer devices...")
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .build();

        startForeground(1001, notification);
    }

    /**
     * Starts sending heartbeat packets periodically
     */
    private void startHeartbeatSender() {

        heartbeatRunnable = new Runnable() {
            @Override
            public void run() {

                sendHeartbeatToPeers();

                heartbeatHandler.postDelayed(
                        this,
                        HEARTBEAT_INTERVAL
                );
            }
        };

        heartbeatHandler.post(heartbeatRunnable);
    }

    /**
     * Sends heartbeat packet to all peers
     */
    private void sendHeartbeatToPeers() {

        new Thread(() -> {

            try {

                List<String> peers =
                        SwarmManager.getInstance().getPeerIpAddresses();

                for (String peerIp : peers) {

                    try {

                        JSONObject heartbeat = new JSONObject();

                        heartbeat.put("type", "heartbeat");
                        heartbeat.put("deviceId",
                                android.os.Build.MODEL);

                        heartbeat.put("timestamp",
                                System.currentTimeMillis());

                        heartbeat.put("status", "alive");

                        byte[] data =
                                heartbeat.toString().getBytes();

                        InetAddress address =
                                InetAddress.getByName(peerIp);

                        DatagramPacket packet =
                                new DatagramPacket(
                                        data,
                                        data.length,
                                        address,
                                        HEARTBEAT_PORT
                                );

                        DatagramSocket socket =
                                new DatagramSocket();

                        socket.send(packet);
                        socket.close();

                        Log.d(TAG,
                                "Heartbeat sent to: " + peerIp);

                    } catch (Exception e) {

                        Log.e(TAG,
                                "Failed sending heartbeat",
                                e);
                    }
                }

            } catch (Exception e) {

                Log.e(TAG,
                        "Error in heartbeat sender",
                        e);
            }

        }).start();
    }

    /**
     * Receives heartbeat packets
     */
    private void startHeartbeatReceiver() {

        receiverThread = new Thread(() -> {

            try {

                receiveSocket =
                        new DatagramSocket(HEARTBEAT_PORT);

                byte[] buffer = new byte[2048];

                while (isRunning) {

                    DatagramPacket packet =
                            new DatagramPacket(
                                    buffer,
                                    buffer.length
                            );

                    receiveSocket.receive(packet);

                    String message =
                            new String(
                                    packet.getData(),
                                    0,
                                    packet.getLength()
                            );

                    handleIncomingHeartbeat(
                            message,
                            packet.getAddress().getHostAddress()
                    );
                }

            } catch (Exception e) {

                Log.e(TAG,
                        "Heartbeat receiver stopped",
                        e);
            }

        });

        receiverThread.start();
    }

    /**
     * Processes incoming heartbeat
     */
    private void handleIncomingHeartbeat(
            String message,
            String senderIp
    ) {

        try {

            JSONObject json =
                    new JSONObject(message);

            String type =
                    json.getString("type");

            if (!type.equals("heartbeat")) {
                return;
            }

            String deviceId =
                    json.getString("deviceId");

            long timestamp =
                    json.getLong("timestamp");

            Log.d(TAG,
                    "Heartbeat received from "
                            + deviceId
                            + " IP: "
                            + senderIp);

            // Update peer state
            SwarmManager.getInstance()
                    .updateHeartbeat(
                            senderIp,
                            timestamp
                    );

            AuditLogger.logEvent(
                    this,
                    "SWARM",
                    "Heartbeat received from "
                            + deviceId
            );

        } catch (Exception e) {

            Log.e(TAG,
                    "Failed parsing heartbeat",
                    e);
        }
    }

    @Override
    public int onStartCommand(
            Intent intent,
            int flags,
            int startId
    ) {

        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();

        isRunning = false;

        if (heartbeatHandler != null
                && heartbeatRunnable != null) {

            heartbeatHandler.removeCallbacks(
                    heartbeatRunnable
            );
        }

        if (receiveSocket != null
                && !receiveSocket.isClosed()) {

            receiveSocket.close();
        }

        if (receiverThread != null) {
            receiverThread.interrupt();
        }

        AuditLogger.logEvent(
                this,
                "SWARM",
                "Heartbeat service stopped"
        );

        Log.d(TAG,
                "SwarmHeartbeatService destroyed");
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}