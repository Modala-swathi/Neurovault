package com.example.stegovaultmp.utils;

import android.content.Context;
import android.media.MediaPlayer;
import android.media.MediaRecorder;
import android.util.Log;

import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class VoiceRecorderManager {

    private static final String TAG = "VoiceRecorderManager";
    
    private MediaRecorder mediaRecorder;
    private MediaPlayer mediaPlayer;
    private String currentRecordingPath;
    private boolean isRecording = false;
    private boolean isPlaying = false;
    private final Context context;
    private final File recordingDir;
    
    private RecordingListener recordingListener;
    private PlaybackListener playbackListener;

    public interface RecordingListener {
        void onRecordingStarted();
        void onRecordingStopped(String filePath, long duration);
        void onRecordingError(String error);
    }

    public interface PlaybackListener {
        void onPlaybackStarted();
        void onPlaybackStopped();
        void onPlaybackError(String error);
    }

    public VoiceRecorderManager(Context context) {
        this.context = context;
        this.recordingDir = new File(context.getFilesDir(), "voice_memos");
        if (!recordingDir.exists()) {
            recordingDir.mkdirs();
        }
    }

    public void setRecordingListener(RecordingListener listener) {
        this.recordingListener = listener;
    }

    public void setPlaybackListener(PlaybackListener listener) {
        this.playbackListener = listener;
    }

    /**
     * Start recording a new voice memo
     */
    public void startRecording() {
        try {
            // Generate unique filename with timestamp
            String timestamp = new SimpleDateFormat("yyyy_MM_dd_HH_mm_ss", Locale.US).format(new Date());
            currentRecordingPath = new File(recordingDir, "voice_memo_" + timestamp + ".m4a").getAbsolutePath();

            mediaRecorder = new MediaRecorder();
            mediaRecorder.setAudioSource(MediaRecorder.AudioSource.MIC);
            mediaRecorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            mediaRecorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            mediaRecorder.setAudioEncodingBitRate(128000);
            mediaRecorder.setAudioSamplingRate(44100);
            mediaRecorder.setOutputFile(currentRecordingPath);

            mediaRecorder.prepare();
            mediaRecorder.start();
            isRecording = true;

            Log.d(TAG, "🎤 Recording started: " + currentRecordingPath);
            if (recordingListener != null) {
                recordingListener.onRecordingStarted();
            }
        } catch (IOException | IllegalStateException e) {
            Log.e(TAG, "❌ Error starting recording: " + e.getMessage());
            if (recordingListener != null) {
                recordingListener.onRecordingError(e.getMessage());
            }
            stopRecording();
        }
    }

    /**
     * Stop recording and return the file path
     */
    public String stopRecording() {
        try {
            if (mediaRecorder != null && isRecording) {
                mediaRecorder.stop();
                mediaRecorder.release();
                mediaRecorder = null;
                isRecording = false;

                long duration = getRecordingDuration(currentRecordingPath);
                Log.d(TAG, "✅ Recording stopped: " + currentRecordingPath + " (" + duration + "ms)");
                
                if (recordingListener != null) {
                    recordingListener.onRecordingStopped(currentRecordingPath, duration);
                }
                
                String path = currentRecordingPath;
                currentRecordingPath = null;
                return path;
            }
        } catch (Exception e) {
            Log.e(TAG, "❌ Error stopping recording: " + e.getMessage());
            if (recordingListener != null) {
                recordingListener.onRecordingError(e.getMessage());
            }
        }
        return null;
    }

    /**
     * Cancel recording without saving
     */
    public void cancelRecording() {
        try {
            if (mediaRecorder != null && isRecording) {
                mediaRecorder.stop();
                mediaRecorder.release();
                mediaRecorder = null;
                isRecording = false;

                // Delete the file
                if (currentRecordingPath != null) {
                    File file = new File(currentRecordingPath);
                    if (file.exists()) {
                        file.delete();
                    }
                }
                currentRecordingPath = null;

                Log.d(TAG, "❌ Recording cancelled");
            }
        } catch (Exception e) {
            Log.e(TAG, "❌ Error cancelling recording: " + e.getMessage());
        }
    }

    /**
     * Start playing a voice memo
     */
    public void startPlayback(String filePath) {
        try {
            if (mediaPlayer != null && isPlaying) {
                stopPlayback();
            }

            mediaPlayer = new MediaPlayer();
            mediaPlayer.setDataSource(filePath);
            mediaPlayer.setOnCompletionListener(mp -> {
                isPlaying = false;
                if (playbackListener != null) {
                    playbackListener.onPlaybackStopped();
                }
            });
            mediaPlayer.prepare();
            mediaPlayer.start();
            isPlaying = true;

            Log.d(TAG, "▶️ Playback started: " + filePath);
            if (playbackListener != null) {
                playbackListener.onPlaybackStarted();
            }
        } catch (IOException | IllegalStateException e) {
            Log.e(TAG, "❌ Error starting playback: " + e.getMessage());
            if (playbackListener != null) {
                playbackListener.onPlaybackError(e.getMessage());
            }
            stopPlayback();
        }
    }

    /**
     * Stop playback
     */
    public void stopPlayback() {
        try {
            if (mediaPlayer != null && isPlaying) {
                mediaPlayer.stop();
                mediaPlayer.release();
                mediaPlayer = null;
                isPlaying = false;

                Log.d(TAG, "⏹️ Playback stopped");
                if (playbackListener != null) {
                    playbackListener.onPlaybackStopped();
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "❌ Error stopping playback: " + e.getMessage());
        }
    }

    /**
     * Pause playback
     */
    public void pausePlayback() {
        try {
            if (mediaPlayer != null && isPlaying) {
                mediaPlayer.pause();
                isPlaying = false;
                Log.d(TAG, "⏸️ Playback paused");
            }
        } catch (Exception e) {
            Log.e(TAG, "❌ Error pausing playback: " + e.getMessage());
        }
    }

    /**
     * Resume playback
     */
    public void resumePlayback() {
        try {
            if (mediaPlayer != null && !isPlaying) {
                mediaPlayer.start();
                isPlaying = true;
                Log.d(TAG, "▶️ Playback resumed");
            }
        } catch (Exception e) {
            Log.e(TAG, "❌ Error resuming playback: " + e.getMessage());
        }
    }

    /**
     * Get the duration of a recording
     */
    private long getRecordingDuration(String filePath) {
        try {
            MediaPlayer tempPlayer = new MediaPlayer();
            tempPlayer.setDataSource(filePath);
            tempPlayer.prepare();
            long duration = tempPlayer.getDuration();
            tempPlayer.release();
            return duration;
        } catch (Exception e) {
            Log.e(TAG, "❌ Error getting recording duration: " + e.getMessage());
            return 0;
        }
    }

    /**
     * Format duration in milliseconds to readable format (mm:ss)
     */
    public static String formatDuration(long durationMs) {
        long seconds = (durationMs / 1000) % 60;
        long minutes = (durationMs / (1000 * 60)) % 60;
        return String.format(Locale.US, "%02d:%02d", minutes, seconds);
    }

    public boolean isRecording() {
        return isRecording;
    }

    public boolean isPlaying() {
        return isPlaying;
    }

    public String getCurrentRecordingPath() {
        return currentRecordingPath;
    }

    /**
     * Release all resources
     */
    public void release() {
        try {
            if (mediaRecorder != null && isRecording) {
                mediaRecorder.stop();
                mediaRecorder.release();
                mediaRecorder = null;
                isRecording = false;
            }
            if (mediaPlayer != null && isPlaying) {
                mediaPlayer.stop();
                mediaPlayer.release();
                mediaPlayer = null;
                isPlaying = false;
            }
        } catch (Exception e) {
            Log.e(TAG, "❌ Error releasing resources: " + e.getMessage());
        }
    }
}
