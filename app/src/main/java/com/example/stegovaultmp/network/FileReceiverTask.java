package com.example.stegovaultmp.network;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.io.DataInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.BindException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;

public class FileReceiverTask {

    public interface Callback {
        void onComplete(String outputPath, String message);
    }

    private static final int PORT = 8988;
    private static volatile boolean receivingInProgress = false;
    private final Context context;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public FileReceiverTask(Context context) {
        this.context = context.getApplicationContext();
    }

    public void receive(Callback callback) {
        new Thread(() -> {
            String outputPath = null;
            String message = "Receive failed";

            if (receivingInProgress) {
                String busyMessage = "Receiver already running. Wait for current transfer to finish.";
                mainHandler.post(() -> {
                    if (callback != null) {
                        callback.onComplete(null, busyMessage);
                    }
                });
                return;
            }

            receivingInProgress = true;

            try (ServerSocket serverSocket = new ServerSocket()) {
                serverSocket.setReuseAddress(true);
                serverSocket.bind(new InetSocketAddress(PORT));
                Socket client = serverSocket.accept();
                File receivedDir = new File(context.getFilesDir(), "trust_ring_received");
                if (!receivedDir.exists()) {
                    receivedDir.mkdirs();
                }

                DataInputStream dis = new DataInputStream(client.getInputStream());
                String originalName = dis.readUTF();
                String ivBase64 = dis.readUTF();
                String keyBase64 = dis.readUTF();
                long totalBytes = dis.readLong();

                String ts = String.valueOf(System.currentTimeMillis());
                String safeOriginal = (originalName == null || originalName.trim().isEmpty())
                        ? ("received_" + ts)
                        : originalName.replaceAll("[^a-zA-Z0-9._-]", "_");

                File out = new File(receivedDir, ts + "_" + safeOriginal + "_stego.png");

                try (InputStream inputStream = dis;
                     FileOutputStream fos = new FileOutputStream(out)) {

                    byte[] buffer = new byte[4096];
                    int bytesRead;
                    long remaining = totalBytes;
                    while (remaining > 0 && (bytesRead = inputStream.read(buffer, 0, (int) Math.min(buffer.length, remaining))) != -1) {
                        fos.write(buffer, 0, bytesRead);
                        remaining -= bytesRead;
                    }
                }

                File meta = new File(receivedDir, out.getName() + ".meta");
                try (FileOutputStream metaOut = new FileOutputStream(meta)) {
                    String metaContent = "originalName=" + safeOriginal + "\n"
                            + "iv=" + (ivBase64 == null ? "" : ivBase64) + "\n"
                            + "key=" + (keyBase64 == null ? "" : keyBase64) + "\n";
                    metaOut.write(metaContent.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                }

                client.close();
                outputPath = out.getAbsolutePath();
                message = "File received";
            } catch (BindException bindException) {
                message = "Bind failed on port " + PORT + ". Tap Receive again in 3 seconds.";
            } catch (Exception e) {
                message = e.getMessage() == null ? "Receive failed" : e.getMessage();
            } finally {
                receivingInProgress = false;
            }

            String finalOutputPath = outputPath;
            String finalMessage = message;
            mainHandler.post(() -> {
                if (callback != null) {
                    callback.onComplete(finalOutputPath, finalMessage);
                }
            });
        }).start();
    }
}
