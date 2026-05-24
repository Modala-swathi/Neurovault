package com.example.stegovaultmp.model;

/**
 * SwarmNode
 *
 * Represents a connected peer device
 * inside the StegoVault swarm network.
 */
public class SwarmNode {

    // Device information
    private String deviceId;
    private String deviceName;
    private String ipAddress;

    // Heartbeat tracking
    private long lastHeartbeat;

    // Device state
    private boolean online;

    // Optional metrics
    private int batteryLevel;
    private long storageAvailable;

    /**
     * Default constructor
     */
    public SwarmNode() {
    }

    /**
     * Main constructor
     */
    public SwarmNode(
            String deviceId,
            String deviceName,
            String ipAddress
    ) {

        this.deviceId = deviceId;
        this.deviceName = deviceName;
        this.ipAddress = ipAddress;

        this.lastHeartbeat = System.currentTimeMillis();

        this.online = true;

        this.batteryLevel = 100;

        this.storageAvailable = 0;
    }

    /**
     * Updates heartbeat timestamp
     */
    public void updateHeartbeat() {

        this.lastHeartbeat = System.currentTimeMillis();

        this.online = true;
    }

    /**
     * Checks if device timed out
     */
    public boolean isTimedOut(long timeoutMillis) {

        long currentTime =
                System.currentTimeMillis();

        return (currentTime - lastHeartbeat)
                > timeoutMillis;
    }

    /**
     * Marks node offline
     */
    public void markOffline() {
        this.online = false;
    }

    /**
     * Marks node online
     */
    public void markOnline() {
        this.online = true;
        updateHeartbeat();
    }

    // =========================
    // Getters and Setters
    // =========================

    public String getDeviceId() {
        return deviceId;
    }

    public void setDeviceId(String deviceId) {
        this.deviceId = deviceId;
    }

    public String getDeviceName() {
        return deviceName;
    }

    public void setDeviceName(String deviceName) {
        this.deviceName = deviceName;
    }

    public String getIpAddress() {
        return ipAddress;
    }

    public void setIpAddress(String ipAddress) {
        this.ipAddress = ipAddress;
    }

    public long getLastHeartbeat() {
        return lastHeartbeat;
    }

    public void setLastHeartbeat(long lastHeartbeat) {
        this.lastHeartbeat = lastHeartbeat;
    }

    public boolean isOnline() {
        return online;
    }

    public void setOnline(boolean online) {
        this.online = online;
    }

    public int getBatteryLevel() {
        return batteryLevel;
    }

    public void setBatteryLevel(int batteryLevel) {
        this.batteryLevel = batteryLevel;
    }

    public long getStorageAvailable() {
        return storageAvailable;
    }

    public void setStorageAvailable(long storageAvailable) {
        this.storageAvailable = storageAvailable;
    }

    /**
     * Debug representation
     */
    @Override
    public String toString() {

        return "SwarmNode{" +
                "deviceId='" + deviceId + '\'' +
                ", deviceName='" + deviceName + '\'' +
                ", ipAddress='" + ipAddress + '\'' +
                ", lastHeartbeat=" + lastHeartbeat +
                ", online=" + online +
                ", batteryLevel=" + batteryLevel +
                ", storageAvailable=" + storageAvailable +
                '}';
    }
}