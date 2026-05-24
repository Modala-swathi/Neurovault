package com.example.stegovaultmp.ai;

import android.graphics.Bitmap;
import android.graphics.Color;

/**
 * LSB (Least Significant Bit) Steganography
 *
 * Hides encrypted bytes inside image pixels using 2 LSBs of each R/G/B channel.
 * Capacity: width × height × 6 bits / 8 = (width × height × 3) / 4 bytes.
 *
 * Format stored in image: [4-byte big-endian length][data bytes...]
 */
public class StegoHelper {

    private static final int BITS_PER_CHANNEL = 2;
    private static final int LSB_MASK = 0x03;          // 0000 0011
    private static final int CLEAR_MASK = 0xFC;        // 1111 1100

    // ─────────────────────────────────────────────────────────────
    //  EMBED
    // ─────────────────────────────────────────────────────────────

    /**
     * Embeds {@code data} into {@code carrier}.
     * If the carrier is too small the image is tiled to create a larger canvas.
     *
     * @return a new Bitmap with the data hidden in its pixels
     */
    public static Bitmap embed(byte[] data, Bitmap carrier) {
        // Build payload: 4-byte big-endian length header + data
        byte[] payload = new byte[4 + data.length];
        payload[0] = (byte) ((data.length >> 24) & 0xFF);
        payload[1] = (byte) ((data.length >> 16) & 0xFF);
        payload[2] = (byte) ((data.length >> 8)  & 0xFF);
        payload[3] = (byte)  (data.length         & 0xFF);
        System.arraycopy(data, 0, payload, 4, data.length);

        // Calculate required canvas size (square)
        int totalBits  = payload.length * 8;
        int neededPx   = (int) Math.ceil(totalBits / 6.0); // 6 bits per pixel
        int side       = (int) Math.ceil(Math.sqrt(neededPx));
        if (side < carrier.getWidth())  side = carrier.getWidth();
        if (side < carrier.getHeight()) side = carrier.getHeight();

        int totalPx = side * side;

        // Scale carrier to fit the required canvas (avoids tiling repetition)
        int[] pixels = new int[totalPx];
        Bitmap scaled = Bitmap.createScaledBitmap(carrier, side, side, true);
        scaled.getPixels(pixels, 0, side, 0, 0, side, side);
        if (scaled != carrier) scaled.recycle();

        // Embed payload bits (2 bits per R, 2 per G, 2 per B)
        int bitPos = 0;
        for (int i = 0; i < totalPx && bitPos < totalBits; i++) {
            int r = (pixels[i] >> 16) & 0xFF;
            int g = (pixels[i] >> 8)  & 0xFF;
            int b =  pixels[i]        & 0xFF;

            r = (r & CLEAR_MASK) | getBitPair(payload, bitPos); bitPos += 2;
            if (bitPos < totalBits) { g = (g & CLEAR_MASK) | getBitPair(payload, bitPos); bitPos += 2; }
            if (bitPos < totalBits) { b = (b & CLEAR_MASK) | getBitPair(payload, bitPos); bitPos += 2; }

            pixels[i] = 0xFF000000 | (r << 16) | (g << 8) | b;
        }

        Bitmap result = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888);
        result.setPixels(pixels, 0, side, 0, 0, side, side);
        return result;
    }

    // ─────────────────────────────────────────────────────────────
    //  EXTRACT
    // ─────────────────────────────────────────────────────────────

    /**
     * Extracts hidden bytes from a stego image previously created with {@link #embed}.
     *
     * @throws IllegalStateException if the image does not appear to contain valid embedded data
     */
    public static byte[] extract(Bitmap stego) {
        int w = stego.getWidth();
        int h = stego.getHeight();
        int totalPx = w * h;

        int[] pixels = new int[totalPx];
        stego.getPixels(pixels, 0, w, 0, 0, w, h);

        // We only need enough bits for the 4-byte header first
        int headerBytes = 4;
        byte[] header   = extractBytes(pixels, 0, headerBytes);

        int dataLen = ((header[0] & 0xFF) << 24)
                    | ((header[1] & 0xFF) << 16)
                    | ((header[2] & 0xFF) <<  8)
                    |  (header[3] & 0xFF);

        int maxCapacity = (totalPx * 6) / 8 - 4;
        if (dataLen <= 0 || dataLen > maxCapacity) {
            throw new IllegalStateException(
                "Not a valid stego image (embedded length=" + dataLen
                + ", capacity=" + maxCapacity + ")");
        }

        // Extract the actual data (offset by 4 header bytes)
        return extractBytes(pixels, headerBytes, dataLen);
    }

    // ─────────────────────────────────────────────────────────────
    //  INTERNAL HELPERS
    // ─────────────────────────────────────────────────────────────

    /**
     * Reads {@code numBytes} bytes from the pixel array starting at byte offset {@code startByte}.
     * Each pixel contributes 2 bits per R/G/B channel = 6 bits per pixel.
     */
    private static byte[] extractBytes(int[] pixels, int startByte, int numBytes) {
        byte[] out    = new byte[numBytes];
        int startBit  = startByte * 8;
        int endBit    = startBit + numBytes * 8;
        int bitPos    = 0; // current bit position in the full stream

        for (int i = 0; i < pixels.length && bitPos < endBit; i++) {
            int r = (pixels[i] >> 16) & 0xFF;
            int g = (pixels[i] >> 8)  & 0xFF;
            int b =  pixels[i]        & 0xFF;
            int[] channels = {r, g, b};

            for (int c = 0; c < 3 && bitPos < endBit; c++) {
                int pair = channels[c] & LSB_MASK; // 2 bits

                // bit 1 (MSB of pair)
                if (bitPos >= startBit) {
                    int rel  = bitPos - startBit;
                    out[rel / 8] |= (((pair >> 1) & 1) << (7 - (rel % 8)));
                }
                bitPos++;

                // bit 2 (LSB of pair)
                if (bitPos >= startBit && bitPos < endBit) {
                    int rel  = bitPos - startBit;
                    out[rel / 8] |= ((pair & 1) << (7 - (rel % 8)));
                }
                bitPos++;
            }
        }
        return out;
    }

    /**
     * Reads 2 bits from {@code data} at bit position {@code bitPos}.
     * Returns an int with those 2 bits as the 2 LSBs.
     */
    private static int getBitPair(byte[] data, int bitPos) {
        int b1 = getBit(data, bitPos);
        int b2 = getBit(data, bitPos + 1);
        return (b1 << 1) | b2;
    }

    private static int getBit(byte[] data, int pos) {
        if (pos >= data.length * 8) return 0;
        return (data[pos / 8] >> (7 - (pos % 8))) & 1;
    }
}
