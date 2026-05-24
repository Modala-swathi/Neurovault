package com.example.stegovaultmp.ui;

import android.Manifest;
import android.content.Intent;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.location.LocationManager;
import android.net.wifi.p2p.WifiP2pDevice;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;
import com.example.stegovaultmp.utils.AuditLogger;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.core.content.ContextCompat;

import com.example.stegovaultmp.R;
import com.example.stegovaultmp.network.FileReceiverTask;
import com.example.stegovaultmp.network.FileSenderTask;
import com.example.stegovaultmp.network.WifiDirectManager;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class TrustRingActivity extends BaseSecureActivity {

    public static final String EXTRA_MODE = "extra_mode";
    public static final String EXTRA_FILE_PATH = "extra_file_path";
    public static final String EXTRA_FILE_NAME = "extra_file_name";
    public static final String EXTRA_FILE_IV = "extra_file_iv";
    public static final String EXTRA_FILE_KEY = "extra_file_key";
    public static final String MODE_SEND = "send";
    public static final String MODE_RECEIVE = "receive";

    private TextView tvMode;
    private TextView tvStatus;
    private Button btnPrimary;
    private Button btnDiscover;
    private ListView lvPeers;
    private Button btnViewReceived;

    private String mode;
    private String filePath;
    private String fileName;
    private String fileIv;
    private String fileKey;

    private WifiDirectManager wifiDirectManager;
    private final List<WifiP2pDevice> peers = new ArrayList<>();
    private ArrayAdapter<String> peerAdapter;

    private final ActivityResultLauncher<String[]> permissionLauncher = registerForActivityResult(
            new ActivityResultContracts.RequestMultiplePermissions(),
            this::onPermissionResult
    );

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_trust_ring);

        Toolbar toolbar = findViewById(R.id.toolbarTrustRing);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle("NeuroVault");
            getSupportActionBar().setSubtitle("Wi-Fi Direct Trust Ring");
        }

        mode = getIntent().getStringExtra(EXTRA_MODE);
        if (mode == null) {
            mode = MODE_RECEIVE;
        }
        filePath = getIntent().getStringExtra(EXTRA_FILE_PATH);
        fileName = getIntent().getStringExtra(EXTRA_FILE_NAME);
        fileIv = getIntent().getStringExtra(EXTRA_FILE_IV);
        fileKey = getIntent().getStringExtra(EXTRA_FILE_KEY);

        initViews();
        setupPeerList();

        wifiDirectManager = new WifiDirectManager(this);
        if (!wifiDirectManager.isReady()) {
            setStatus("Wi-Fi Direct is unavailable on this device");
            disableActions();
            return;
        }

        // Always apply mode-specific UI first so receive mode never shows sender controls.
        configureModeUi();

        if (!hasRequiredPermissions()) {
            requestPermissions();
        }
        AuditLogger.log(
                this,
                "A trust ring is being created"
        );
    }

    private void initViews() {
        tvMode = findViewById(R.id.tvTrustMode);
        tvStatus = findViewById(R.id.tvTrustStatus);
        btnPrimary = findViewById(R.id.btnPrimaryAction);
        btnDiscover = findViewById(R.id.btnDiscoverPeers);
        lvPeers = findViewById(R.id.lvPeers);
        btnViewReceived = findViewById(R.id.btnViewReceived);

        btnViewReceived.setOnClickListener(v -> {
            Intent i = ReceivedFilesActivity.createIntent(this, ReceivedFilesActivity.INBOX_TRUST);
            startActivity(i);
        });
    }

    private void setupPeerList() {
        peerAdapter = new ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, new ArrayList<>()) {
            @Override
            public View getView(int position, View convertView, android.view.ViewGroup parent) {
                View view = super.getView(position, convertView, parent);
                TextView tv = view.findViewById(android.R.id.text1);
                if (tv != null) {
                    tv.setTextColor(Color.parseColor("#EDEBFF"));
                    tv.setTextSize(14f);
                    tv.setPadding(24, 24, 24, 24);
                }
                view.setBackgroundResource(R.drawable.bg_stat_card);
                return view;
            }
        };
        lvPeers.setAdapter(peerAdapter);

        lvPeers.setOnItemClickListener((parent, view, position, id) -> {
            if (!MODE_SEND.equals(mode)) {
                return;
            }
            if (position < 0 || position >= peers.size()) {
                return;
            }
            WifiP2pDevice device = peers.get(position);
            setStatus("Connecting to " + device.deviceName + "...");
            wifiDirectManager.connectToPeer(device, connectionListener);
        });
    }

    private void configureModeUi() {
        if (MODE_SEND.equals(mode)) {
            tvMode.setText("Mode: Send");
            btnPrimary.setText("Send Selected File");
            btnDiscover.setVisibility(View.VISIBLE);
            lvPeers.setVisibility(View.VISIBLE);
            btnViewReceived.setVisibility(View.GONE);

            if (filePath == null || !new File(filePath).exists()) {
                setStatus("Selected file is missing. Go back and select one file in vault.");
                btnPrimary.setEnabled(false);
            } else {
                setStatus("Discover peers, tap a device, then transfer starts automatically.");
            }

            btnDiscover.setOnClickListener(v -> startDiscovery());
            btnPrimary.setOnClickListener(v -> startDiscovery());
            return;
        }

        tvMode.setText("Mode: Receive");
        btnPrimary.setText("Start Receiving");
        btnDiscover.setVisibility(View.GONE);
        lvPeers.setVisibility(View.GONE);
        btnViewReceived.setVisibility(View.VISIBLE);
        setStatus("Start receiving to become Group Owner and wait for sender.");

        btnPrimary.setOnClickListener(v -> startReceiverMode());
    }

    private void startDiscovery() {
        String envIssue = getEnvironmentIssue();
        if (envIssue != null) {
            setStatus(envIssue);
            return;
        }
        setStatus("Scanning for nearby devices...");
        wifiDirectManager.startDiscovery(peerDiscoveryListener, connectionListener);
    }

    private void startReceiverMode() {
        String envIssue = getEnvironmentIssue();
        if (envIssue != null) {
            setStatus(envIssue);
            return;
        }
        setStatus("Creating Trust Ring group...");
        wifiDirectManager.createGroup(connectionListener);
    }

    private final WifiDirectManager.PeerDiscoveryListener peerDiscoveryListener = new WifiDirectManager.PeerDiscoveryListener() {
        @Override
        public void onPeersFound(List<WifiP2pDevice> foundPeers) {
            peers.clear();
            peers.addAll(foundPeers);

            List<String> labels = new ArrayList<>();
            for (WifiP2pDevice device : foundPeers) {
                String name = device.deviceName == null || device.deviceName.isEmpty()
                        ? device.deviceAddress : device.deviceName;
                labels.add(name + " (" + device.deviceAddress + ")");
            }

            peerAdapter.clear();
            peerAdapter.addAll(labels);
            peerAdapter.notifyDataSetChanged();

            if (foundPeers.isEmpty()) {
                setStatus("No peers found. Keep both phones on this screen and scan again.");
            } else {
                setStatus("Peers found: " + foundPeers.size() + ". Tap one device to connect.");
            }
        }

        @Override
        public void onDiscoveryFailed(String reason) {
            setStatus(reason);
        }
    };

    private final WifiDirectManager.ConnectionListener connectionListener = new WifiDirectManager.ConnectionListener() {
        @Override
        public void onConnected(String groupOwnerAddress, boolean isGroupOwner) {
            if (MODE_SEND.equals(mode)) {
                handleSendConnected(groupOwnerAddress, isGroupOwner);
            } else {
                handleReceiveConnected(isGroupOwner);
            }
        }

        @Override
        public void onFailed(String reason) {
            if (reason != null && reason.contains("ERROR(0)")) {
                setStatus("Wi-Fi Direct stack is busy (ERROR 0). Keep both screens open, turn Wi-Fi off/on once, then retry.");
                return;
            }
            if (reason != null && reason.contains("BUSY(2)")) {
                setStatus("Wi-Fi Direct is busy (BUSY 2). Wait 3 seconds and retry.");
                return;
            }
            setStatus(reason);
        }
    };

    private void handleSendConnected(String groupOwnerAddress, boolean isGroupOwner) {
        if (isGroupOwner) {
            setStatus("This phone became Group Owner. Retry so receiver phone becomes owner.");
            return;
        }

        setStatus("Connected. Sending file...");
        new FileSenderTask(groupOwnerAddress).send(filePath, fileName, fileIv, fileKey, (success, message) -> {
            setStatus(message);
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
        });
    }

    private void handleReceiveConnected(boolean isGroupOwner) {
        if (!isGroupOwner) {
            setStatus("Connected as client. Retry if needed so this phone becomes Group Owner.");
            return;
        }

        setStatus("Connected. Waiting for incoming file...");
        new FileReceiverTask(this).receive((outputPath, message) -> {
            if (outputPath != null) {
                setStatus("Received: " + outputPath);
                Toast.makeText(this, "File received", Toast.LENGTH_SHORT).show();
                Intent i = ReceivedFilesActivity.createIntent(this, ReceivedFilesActivity.INBOX_TRUST);
                startActivity(i);
            } else {
                setStatus(message);
            }
        });
    }

    private boolean hasRequiredPermissions() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            return false;
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(this, Manifest.permission.NEARBY_WIFI_DEVICES)
                != PackageManager.PERMISSION_GRANTED) {
            return false;
        }

        return true;
    }

    private void requestPermissions() {
        List<String> permissions = new ArrayList<>();
        permissions.add(Manifest.permission.ACCESS_FINE_LOCATION);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.NEARBY_WIFI_DEVICES);
        }

        permissionLauncher.launch(permissions.toArray(new String[0]));
    }

    private void onPermissionResult(@NonNull Map<String, Boolean> result) {
        boolean allGranted = true;
        for (Boolean granted : result.values()) {
            if (!Boolean.TRUE.equals(granted)) {
                allGranted = false;
                break;
            }
        }

        if (allGranted) {
            // Mode UI is already configured; keep actions active.
            configureModeUi();
        } else {
            setStatus("Required permissions denied. Wi-Fi Direct cannot start.");
            disableActions();
        }
    }

    private String getEnvironmentIssue() {
        WifiManager wifiManager = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        if (wifiManager == null || !wifiManager.isWifiEnabled()) {
            return "Turn ON Wi-Fi on both phones, then retry.";
        }

        if (!isLocationEnabled()) {
            return "Turn ON Location services on both phones, then retry.";
        }

        if (!hasRequiredPermissions()) {
            return "Required permissions denied. Grant them and retry.";
        }

        return null;
    }

    private boolean isLocationEnabled() {
        LocationManager locationManager = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        if (locationManager == null) {
            return false;
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return locationManager.isLocationEnabled();
        }

        return locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)
                || locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER);
    }

    private void disableActions() {
        btnPrimary.setEnabled(false);
        btnDiscover.setEnabled(false);
        if (MODE_RECEIVE.equals(mode)) {
            btnDiscover.setVisibility(View.GONE);
            lvPeers.setVisibility(View.GONE);
        }
    }

    private void setStatus(String status) {
        tvStatus.setText(status);
    }

    @Override
    public boolean onSupportNavigateUp() {
        finish();
        return true;
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (wifiDirectManager != null) {
            wifiDirectManager.removeGroup();
            wifiDirectManager.stop();
        }
    }
}
