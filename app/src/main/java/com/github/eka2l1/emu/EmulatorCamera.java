/*
 * Copyright (c) 2020 EKA2L1 Team
 * Headless JNI stub matching EKA2L1 libnative-lib.so camera symbols.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.github.eka2l1.emu;

import android.util.Size;

public class EmulatorCamera {
    public static int getCameraCount() {
        return 0;
    }

    public static int initializeCamera(int index) {
        return -1;
    }

    public static void releaseCamera(int handle) {}

    public static void destroyCamera(int handle) {}

    public static void handleOrientationChangeForAllInstances() {}

    public static boolean setFlashMode(int handle, int flashMode) {
        return false;
    }

    public static int getFlashMode(int handle) {
        return 0;
    }

    public static boolean captureImage(int handle, int resolutionIndex, int format) {
        return false;
    }

    public static boolean receiveViewfinderFeed(int handle, int width, int height, int requestedFormat) {
        return false;
    }

    public static void stopViewfinderFeed(int handle) {}

    public static Size[] getOutputImageSizes(int handle) {
        return new Size[0];
    }

    public static boolean isCameraFacingFront(int handle) {
        return false;
    }

    public static int[] getSupportedImageOutputFormats() {
        return new int[0];
    }

    private static native int guestFrameRotation();
    private static native boolean doesCameraAllowNewFrame(int index);
    private static native void onCaptureImageDelivered(int index, byte[] rawData, int errorCode);
    public static native void onFrameViewfinderDelivered(int index, byte[] rawData, int errorCode);
}
