package com.example.stegovaultmp.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.util.Base64;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.stegovaultmp.R;
import com.example.stegovaultmp.crypto.CryptoManager;
import com.example.stegovaultmp.database.FileItem;
import com.example.stegovaultmp.utils.VoiceRecorderManager;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;


public class FileAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    static final String SHARD_MESSAGE =
            "Master key purged. Please use the Recovery module to reconstruct this file.";

    private static final String TAG = "FileAdapter";

    private static final int VIEW_TYPE_FILE = 0;
    private static final int VIEW_TYPE_VOICE = 1;

    private List<FileItem> files = new ArrayList<>();
    private OnFileClickListener listener;
    private Context context;
    private CryptoManager cryptoManager;

    private boolean selectionMode = false;
    private Set<FileItem> selectedFiles = new HashSet<>();

    private String currentlyPlayingPath = null;
    private VoiceRecorderManager voicePlayer;

    public interface OnFileClickListener {
        void onFileClick(FileItem file);
        void onFileLongClick(FileItem file);
    }

    public FileAdapter(List<FileItem> files) {
        if (files != null) this.files = files;
    }

    public void setOnFileClickListener(OnFileClickListener listener) {
        this.listener = listener;
    }

    public void setContext(Context context) {
        this.context = context;
        if (voicePlayer == null && context != null) {
            voicePlayer = new VoiceRecorderManager(context);
        }
    }

    public void setCryptoManager(CryptoManager cryptoManager) {
        this.cryptoManager = cryptoManager;
    }

    public void updateFiles(List<FileItem> newFiles) {
        this.files = (newFiles != null) ? newFiles : new ArrayList<>();
        notifyDataSetChanged();
    }

    public void setSelectionMode(boolean enabled, Set<FileItem> selected) {
        this.selectionMode = enabled;
        this.selectedFiles = new HashSet<>(selected);
        notifyDataSetChanged();
    }

    public void clearSelection() {
        selectionMode = false;
        selectedFiles.clear();
        notifyDataSetChanged();
    }

    @Override
    public int getItemViewType(int position) {
        FileItem file = files.get(position);
        if (file != null && isAudioFile(file)) {
            return VIEW_TYPE_VOICE;
        }
        return VIEW_TYPE_FILE;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        if (context == null) context = parent.getContext();

        if (voicePlayer == null) {
            voicePlayer = new VoiceRecorderManager(context);
        }

        if (viewType == VIEW_TYPE_VOICE) {
            View view = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_vault_voice_memo, parent, false);
            return new VoiceViewHolder(view);
        } else {
            View view = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_vault_file, parent, false);
            return new FileViewHolder(view);
        }
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        FileItem file = files.get(position);

        if (file == null) return;

        if (holder instanceof VoiceViewHolder) {
            bindVoice((VoiceViewHolder) holder, file);
        } else {
            bindFile((FileViewHolder) holder, file);
        }
    }

    private void bindFile(FileViewHolder holder, FileItem file) {

        holder.fileName.setText(file.fileName);
        holder.fileDetails.setText(file.getDisplaySize() + " • " + file.getDisplayDate());

        boolean isSharded = file.isSharded;
        boolean isStego   = file.filePath != null && file.filePath.endsWith("_stego.png");

        // ── Thumbnail ──────────────────────────────────────────────────────────
        if (isSharded) {
            // Replace thumbnail with the shard-lock icon
            holder.thumbnail.setImageResource(R.drawable.ic_shard_lock);
            holder.thumbnail.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        } else if (isStego) {
            Bitmap bmp = BitmapFactory.decodeFile(file.filePath);
            holder.thumbnail.setImageBitmap(
                    bmp != null ? bmp
                                : BitmapFactory.decodeResource(context.getResources(),
                                        android.R.drawable.ic_menu_gallery)
            );
            holder.thumbnail.setScaleType(ImageView.ScaleType.CENTER_CROP);
        } else {
            holder.thumbnail.setImageResource(android.R.drawable.ic_menu_save);
            holder.thumbnail.setScaleType(ImageView.ScaleType.CENTER_CROP);
        }

        // ── Shard overlay views ────────────────────────────────────────────────
        int shardVis = isSharded ? View.VISIBLE : View.GONE;
        holder.shardScrim.setVisibility(shardVis);
        holder.shardOverlay.setVisibility(shardVis);
        holder.shardLabel.setVisibility(shardVis);
        holder.stegoBadge.setVisibility(View.GONE);

        // ── Opacity — sharded items appear dimmed / inaccessible ───────────────
        holder.itemView.setAlpha(isSharded ? 0.7f : 1.0f);

        // ── Selection highlight ────────────────────────────────────────────────
        holder.itemView.setBackgroundColor(
                selectedFiles.contains(file) ? Color.parseColor("#3D00E5FF") : Color.TRANSPARENT
        );

        // ── Click ──────────────────────────────────────────────────────────────
        holder.itemView.setOnClickListener(v -> {
            if (isSharded) {
                // Block access and inform user
                Toast.makeText(context, SHARD_MESSAGE, Toast.LENGTH_LONG).show();
            } else {
                if (listener != null) listener.onFileClick(file);
            }
        });

        // ── Long-press — still allow selection (e.g. for delete/reconstruct) ───
        holder.itemView.setOnLongClickListener(v -> {
            if (listener != null) listener.onFileLongClick(file);
            return true;
        });
    }

    private void bindVoice(VoiceViewHolder holder, FileItem file) {
        String voiceName = file.fileName;
        if (voiceName == null || voiceName.trim().isEmpty()) {
            voiceName = "Voice memo";
        }
        holder.fileName.setText(voiceName);
        holder.fileDetails.setText(file.getDisplaySize() + " • " + file.getDisplayDate());

        boolean playing = file.filePath != null && file.filePath.equals(currentlyPlayingPath);
        holder.btnPlay.setImageResource(
                playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play
        );

        holder.itemView.setBackgroundColor(
                selectedFiles.contains(file) ? Color.parseColor("#3D00E5FF") : Color.TRANSPARENT
        );

        holder.btnPlay.setOnClickListener(v -> toggleVoice(file, holder));

        holder.itemView.setOnLongClickListener(v -> {
            if (listener != null) listener.onFileLongClick(file);
            return true;
        });
    }

    private boolean isAudioFile(FileItem file) {
        if (file == null) {
            return false;
        }
        String type = file.fileType == null ? "" : file.fileType.toLowerCase();
        if (type.startsWith("audio/")) {
            return true;
        }
        String name = file.fileName == null ? "" : file.fileName.toLowerCase();
        if (name.matches(".*\\.(m4a|mp3|wav|aac|ogg)$")) {
            return true;
        }
        String path = file.filePath == null ? "" : file.filePath.toLowerCase();
        return path.contains("voice_memo_") && path.endsWith(".enc");
    }

    private void toggleVoice(FileItem file, VoiceViewHolder holder) {
        if (voicePlayer == null || cryptoManager == null) return;

        if (currentlyPlayingPath != null && currentlyPlayingPath.equals(file.filePath)) {
            voicePlayer.stopPlayback();
            currentlyPlayingPath = null;
            holder.btnPlay.setImageResource(android.R.drawable.ic_media_play);
            return;
        }

        try {
            File encFile = new File(file.filePath);
            byte[] encBytes = new byte[(int) encFile.length()];
            FileInputStream fis = new FileInputStream(encFile);
            fis.read(encBytes);
            fis.close();

            byte[] iv = Base64.decode(file.iv, Base64.NO_WRAP);
            byte[] dec = cryptoManager.decryptBytes(encBytes, iv);

            File temp = new File(context.getCacheDir(), "voice_temp.m4a");
            FileOutputStream fos = new FileOutputStream(temp);
            fos.write(dec);
            fos.close();

            voicePlayer.startPlayback(temp.getAbsolutePath());
            currentlyPlayingPath = file.filePath;

            holder.btnPlay.setImageResource(android.R.drawable.ic_media_pause);

        } catch (Exception e) {
            Log.e(TAG, "Voice playback error", e);
            Toast.makeText(context, "Playback error", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public int getItemCount() {
        return files != null ? files.size() : 0;
    }

    // ViewHolders
    static class FileViewHolder extends RecyclerView.ViewHolder {
        ImageView thumbnail;
        ImageView shardOverlay;
        View      shardScrim;
        TextView  shardLabel;
        TextView  fileName, fileDetails, stegoBadge;

        FileViewHolder(View v) {
            super(v);
            thumbnail    = v.findViewById(R.id.iv_thumbnail);
            shardScrim   = v.findViewById(R.id.view_shard_scrim);
            shardOverlay = v.findViewById(R.id.iv_shard_overlay);
            shardLabel   = v.findViewById(R.id.tv_shard_label);
            fileName     = v.findViewById(R.id.tv_file_name);
            fileDetails  = v.findViewById(R.id.tv_file_details);
            stegoBadge   = v.findViewById(R.id.tv_stego_badge);
        }
    }

    static class VoiceViewHolder extends RecyclerView.ViewHolder {
        TextView fileName, fileDetails;
        ImageButton btnPlay;
        ProgressBar progressBar;

        VoiceViewHolder(View v) {
            super(v);
            fileName = v.findViewById(R.id.tv_voice_file_name);
            fileDetails = v.findViewById(R.id.tv_voice_file_details);
            btnPlay = v.findViewById(R.id.btn_play_voice);
            progressBar = v.findViewById(R.id.pb_voice_playback);
        }
    }

    public void release() {
        if (voicePlayer != null) {
            voicePlayer.release();
        }
    }
}