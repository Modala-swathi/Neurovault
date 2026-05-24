package com.example.stegovaultmp.network;

import android.os.Handler;
import android.os.Looper;

import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;

public class FileSenderTask {

    public interface Callback {
        void onComplete(boolean success, String message);
    }

    private static final int PORT = 8988;
    private final String groupOwnerIp;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public FileSenderTask(String groupOwnerIp) {
        this.groupOwnerIp = groupOwnerIp;
    }

    /**
     * 🔥 UPDATED: Now sends SHARE instead of full key
     */
    public void send(String filePath,
                     String originalFileName,
                     String ivBase64,
                     String share,   // 🔥 changed from keyBase64 → share
                     Callback callback) {

        new Thread(() -> {
            boolean success = false;
            String message = "Transfer failed";

            try {
                File file = new File(filePath);
                if (!file.exists()) {
                    message = "File not found";
                } else {
                    int maxRetries = 10;
                    int delayMs = 1000;
                    for (int attempt = 1; attempt <= maxRetries; attempt++) {
                        try (Socket socket = new Socket()) {
                            socket.connect(new InetSocketAddress(groupOwnerIp, PORT), 5000);
                            
                            try (FileInputStream fis = new FileInputStream(file)) {
                                OutputStream outputStream = socket.getOutputStream();
                                DataOutputStream dos = new DataOutputStream(outputStream);

                                String safeName = originalFileName == null ? file.getName() : originalFileName;
                                String safeIv = ivBase64 == null ? "" : ivBase64;
                                String safeShare = share == null ? "" : share;

                                // 🔥 SEND METADATA
                                dos.writeUTF(safeName);
                                dos.writeUTF(safeIv);
                                dos.writeUTF(safeShare);   // ✅ sending SHARE instead of key

                                // 🔥 SEND FILE SIZE
                                dos.writeLong(file.length());

                                // 🔥 SEND FILE DATA
                                byte[] buffer = new byte[4096];
                                int bytesRead;
                                while ((bytesRead = fis.read(buffer)) != -1) {
                                    dos.write(buffer, 0, bytesRead);
                                }

                                dos.flush();
                                success = true;
                                message = "Transfer complete";
                                break; // Success, exit retry loop
                            }
                        } catch (java.net.ConnectException ce) {
                            if (attempt < maxRetries) {
                                Thread.sleep(delayMs);
                            } else {
                                message = "Connection refused after retries. Receiver not ready.";
                            }
                        } catch (Exception e) {
                            message = e.getMessage() == null ? "Transfer failed" : e.getMessage();
                            break; // other error, don't retry
                        }
                    }
                }
            } catch (Exception e) {
                message = e.getMessage() == null ? "Transfer failed" : e.getMessage();
            }

            boolean finalSuccess = success;
            String finalMessage = message;

            mainHandler.post(() -> {
                if (callback != null) {
                    callback.onComplete(finalSuccess, finalMessage);
                }
            });

        }).start();
    }
}