package com.example.stegovaultmp.utils;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Log;

import java.io.File;

public class ImageAnalyzer {
    private static final String TAG = "ImageAnalyzer";
    
    // Security thresholds
    private static final double LOW_SECURITY_THRESHOLD = 30.0;  // Below this = low security
    private static final double HIGH_SECURITY_THRESHOLD = 80.0; // Above this = high security
    
    /**
     * Analyze image security based on pixel color standard deviation
     * @param imagePath Path to the image file
     * @return SecurityAnalysis object with results
     */
    public static SecurityAnalysis analyzeImageSecurity(String imagePath) {
        try {
            Bitmap bitmap = BitmapFactory.decodeFile(imagePath);
            if (bitmap == null) {
                Log.e(TAG, "Failed to load image for analysis");
                return new SecurityAnalysis(false, 0.0, "Failed to load image");
            }
            
            SecurityAnalysis analysis = analyzeImageSecurity(bitmap);
            bitmap.recycle(); // Free memory
            return analysis;
            
        } catch (Exception e) {
            Log.e(TAG, "Error analyzing image: " + e.getMessage(), e);
            return new SecurityAnalysis(false, 0.0, "Analysis failed: " + e.getMessage());
        }
    }
    
    /**
     * Analyze image security based on pixel color standard deviation
     * @param bitmap The image bitmap to analyze
     * @return SecurityAnalysis object with results
     */
    public static SecurityAnalysis analyzeImageSecurity(Bitmap bitmap) {
        try {
            if (bitmap == null) {
                return new SecurityAnalysis(false, 0.0, "Null bitmap provided");
            }
            
            // Calculate standard deviation of pixel colors
            double stdDeviation = calculatePixelStandardDeviation(bitmap);
            
            // Determine security level based on standard deviation
            String securityLevel;
            boolean isHighSecurity;
            
            if (stdDeviation < LOW_SECURITY_THRESHOLD) {
                securityLevel = "⚠️ Low Security";
                isHighSecurity = false;
            } else if (stdDeviation >= HIGH_SECURITY_THRESHOLD) {
                securityLevel = "✅ High Security";
                isHighSecurity = true;
            } else {
                securityLevel = "🔒 Medium Security";
                isHighSecurity = true; // Medium is acceptable
            }
            
            Log.d(TAG, String.format("Analysis complete - StdDev: %.2f, Level: %s", stdDeviation, securityLevel));
            
            return new SecurityAnalysis(isHighSecurity, stdDeviation, securityLevel);
            
        } catch (Exception e) {
            Log.e(TAG, "Error during analysis: " + e.getMessage(), e);
            return new SecurityAnalysis(false, 0.0, "Analysis error: " + e.getMessage());
        }
    }
    
    /**
     * Calculate standard deviation of pixel color values
     */
    private static double calculatePixelStandardDeviation(Bitmap bitmap) {
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        
        // Sample pixels (for performance, we don't analyze every pixel in large images)
        int sampleSize = Math.min(width * height, 10000); // Max 10k samples
        int step = Math.max(1, (width * height) / sampleSize);
        
        double[] colorValues = new double[sampleSize];
        int pixelCount = 0;
        
        for (int y = 0; y < height && pixelCount < sampleSize; y += Math.max(1, step / width)) {
            for (int x = 0; x < width && pixelCount < sampleSize; x += Math.max(1, step / height)) {
                int pixel = bitmap.getPixel(x, y);
                
                // Extract RGB components
                int red = (pixel >> 16) & 0xFF;
                int green = (pixel >> 8) & 0xFF;
                int blue = pixel & 0xFF;
                
                // Calculate average color intensity
                double intensity = (red + green + blue) / 3.0;
                colorValues[pixelCount++] = intensity;
            }
        }
        
        // Trim array to actual sample count
        double[] actualValues = new double[pixelCount];
        System.arraycopy(colorValues, 0, actualValues, 0, pixelCount);
        
        return calculateStandardDeviation(actualValues);
    }
    
    /**
     * Calculate standard deviation of an array of values
     */
    private static double calculateStandardDeviation(double[] values) {
        if (values.length == 0) return 0.0;
        
        // Calculate mean
        double sum = 0.0;
        for (double value : values) {
            sum += value;
        }
        double mean = sum / values.length;
        
        // Calculate variance
        double variance = 0.0;
        for (double value : values) {
            variance += Math.pow(value - mean, 2);
        }
        variance /= values.length;
        
        // Return standard deviation
        return Math.sqrt(variance);
    }
    
    /**
     * Get detailed analysis report
     */
    public static String getDetailedReport(String imagePath) {
        SecurityAnalysis analysis = analyzeImageSecurity(imagePath);
        
        StringBuilder report = new StringBuilder();
        report.append("=== IMAGE SECURITY ANALYSIS ===\n\n");
        report.append("Security Level: ").append(analysis.securityLevel).append("\n");
        report.append(String.format("Standard Deviation: %.2f\n", analysis.standardDeviation));
        report.append("Recommended for Steganography: ").append(analysis.isHighSecurity ? "YES" : "NO").append("\n\n");
        
        // Add recommendations
        report.append("=== RECOMMENDATIONS ===\n");
        if (analysis.standardDeviation < LOW_SECURITY_THRESHOLD) {
            report.append("• This image has low color variation\n");
            report.append("• Consider using an image with more texture\n");
            report.append("• Plain colors make hidden data more detectable\n");
        } else if (analysis.standardDeviation >= HIGH_SECURITY_THRESHOLD) {
            report.append("• This image has excellent color variation\n");
            report.append("• Highly suitable for steganography\n");
            report.append("• Hidden data will be difficult to detect\n");
        } else {
            report.append("• This image has moderate color variation\n");
            report.append("• Acceptable for basic steganography\n");
            report.append("• Consider using more complex images for better security\n");
        }
        
        return report.toString();
    }
    
    /**
     * Security analysis result class
     */
    public static class SecurityAnalysis {
        public final boolean isHighSecurity;
        public final double standardDeviation;
        public final String securityLevel;
        public final String detailedMessage;
        
        public SecurityAnalysis(boolean isHighSecurity, double standardDeviation, String securityLevel) {
            this.isHighSecurity = isHighSecurity;
            this.standardDeviation = standardDeviation;
            this.securityLevel = securityLevel;
            this.detailedMessage = securityLevel + " (StdDev: " + String.format("%.1f", standardDeviation) + ")";
        }
        
        /**
         * Get security percentage (0-100)
         */
        public int getSecurityPercentage() {
            return (int) Math.min(100, (standardDeviation / 80.0) * 100);
        }
    }
}
