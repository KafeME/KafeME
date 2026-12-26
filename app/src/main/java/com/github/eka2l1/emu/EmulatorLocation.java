/*
 * Copyright (c) 2020 EKA2L1 Team
 * Headless JNI stub matching EKA2L1 libnative-lib.so location symbols.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.github.eka2l1.emu;

public class EmulatorLocation {
    public static synchronized void start() {}

    public static synchronized void stop() {}

    private static native void onLocationChanged(
        double latitude,
        double longitude,
        float altitude,
        float accuracy,
        float speed,
        float bearing,
        long timestampMs
    );
}
