package com.example.stegovaultmp.network;

import android.content.Context;
import android.util.Log;

import java.io.*;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class SwarmTransferManager {

    private static final String TAG = "SWARM_TRANSFER";
    private static final int PORT = 8988;

    private final ExecutorService executor = Executors.newCachedThreadPool();

    private ServerSocket serverSocket;
    private boolean isServerRunning = false;

    // =========================================================
    // 📤 SEND FILE (CLIENT SIDE)
    // =========================================================
    public void sendFile(String hostAddress, File file) {

        executor.execute(() -> {

            if (file == null || !file.exists()) {
                Log.e(TAG, "File missing or invalid");
                return;
            }

            try (Socket socket = new Socket()) {

                socket.connect(
                        new java.net.InetSocketAddress(hostAddress, PORT),
                        8000 // timeout
                );

                socket.setSoTimeout(10000);

                try (FileInputStream fis = new FileInputStream(file);
                     OutputStream os = socket.getOutputStream()) {

                    byte[] buffer = new byte[4096];
                    int len;

                    while ((len = fis.read(buffer)) != -1) {
                        os.write(buffer, 0, len);
                    }

                    os.flush();
                }

                Log.d(TAG, "✅ File sent successfully to " + hostAddress);

            } catch (Exception e) {
                Log.e(TAG, "❌ Send failed: " + e.getMessage(), e);
            }
        });
    }

    // =========================================================
    // 📥 START SERVER (RECEIVER SIDE)
    // =========================================================
    public void startServer(Context context, OnFileReceivedListener listener) {

        executor.execute(() -> {

            try {

                serverSocket = new ServerSocket(PORT);
                isServerRunning = true;

                Log.d(TAG, "🟢 Server started on port " + PORT);

                while (isServerRunning) {

                    Socket client = serverSocket.accept();

                    executor.execute(() -> handleClient(context, client, listener));
                }

            } catch (Exception e) {
                Log.e(TAG, "❌ Server error: " + e.getMessage(), e);
            }
        });
    }

    // =========================================================
    // 📦 HANDLE INCOMING FILE
    // =========================================================
    private void handleClient(Context context,
                              Socket client,
                              OnFileReceivedListener listener) {

        File outputFile = new File(
                context.getFilesDir(),
                "swarm_received_" + System.currentTimeMillis() + ".zip"
        );

        try (InputStream is = client.getInputStream();
             FileOutputStream fos = new FileOutputStream(outputFile)) {

            byte[] buffer = new byte[4096];
            int len;

            while ((len = is.read(buffer)) != -1) {
                fos.write(buffer, 0, len);
            }

            fos.flush();

            Log.d(TAG, "📦 File received: " + outputFile.getName());

            if (listener != null) {
                listener.onFileReceived(outputFile);
            }

        } catch (Exception e) {
            Log.e(TAG, "❌ Receive failed: " + e.getMessage(), e);

        } finally {
            try {
                client.close();
            } catch (IOException ignored) {}
        }
    }

    // =========================================================
    // 🛑 STOP SERVER
    // =========================================================
    public void stopServer() {

        isServerRunning = false;

        try {
            if (serverSocket != null) {
                serverSocket.close();
            }
        } catch (Exception e) {
            Log.e(TAG, "Stop server error", e);
        }

        executor.shutdownNow();

        Log.d(TAG, "🔴 Server stopped");
    }

    // =========================================================
    // 📡 CALLBACK
    // =========================================================
    public interface OnFileReceivedListener {
        void onFileReceived(File file);
    }
}