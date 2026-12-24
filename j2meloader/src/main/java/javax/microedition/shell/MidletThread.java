/*
 *  Copyright 2020 Yury Kharchenko
 *  Copyright 2022-2023 Arman Jussupgaliyev
 *
 *  Licensed under the Apache License, Version 2.0 (the "License");
 *  you may not use this file except in compliance with the License.
 *  You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 */

package javax.microedition.shell;

import android.os.Handler;
import android.os.HandlerThread;
import android.os.Message;
import android.util.Log;

import androidx.annotation.NonNull;

import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Displayable;
import javax.microedition.midlet.MIDlet;
import javax.microedition.midlet.MIDletStateChangeException;
import javax.microedition.util.ContextHolder;

public class MidletThread extends HandlerThread implements Handler.Callback {
	private static final String TAG = MidletThread.class.getName();
	private static final int INIT = 0;
	private static final int START = 1;
	private static final int PAUSE = 2;
	private static final int DESTROY = 3;
	private static final int UNINITIALIZED = 0;
	private static final int STARTED = 1;
	private static final int PAUSED = 2;
	private static final int DESTROYED = 3;

	public interface ExitListener {
		void onMidletDestroyed();
	}

	public static String[] startAfterDestroy;
	private static MidletThread instance;
	private static volatile ExitListener exitListener;
	private final MicroLoader microLoader;
	private final String mainClass;
	private MIDlet midlet;
	private final Handler handler;
	private volatile int state;
	private volatile boolean destroyRequested;

	private MidletThread(MicroLoader microLoader, String mainClass) {
		super("MidletMain");
		this.microLoader = microLoader;
		this.mainClass = mainClass;
		start();
		handler = new Handler(getLooper(), this);
		handler.obtainMessage(INIT).sendToTarget();
	}

	public static void setExitListener(ExitListener listener) {
		exitListener = listener;
	}

	static void create(MicroLoader microLoader, String mainClass) {
		stopAndReset();
		instance = new MidletThread(microLoader, mainClass);
	}

	public static void notifyDestroyed() {
		MidletThread cur = instance;
		if (cur != null) {
			cur.state = DESTROYED;
			cur.destroyRequested = true;
		}
		ExitListener listener = exitListener;
		if (listener != null) {
			listener.onMidletDestroyed();
		}
		MicroActivity activity = ContextHolder.getActivity();
		if (activity != null) {
			activity.finish();
		}
	}

	public static void notifyPaused() {
		MidletThread cur = instance;
		if (cur != null) {
			cur.state = PAUSED;
		}
	}

	static void pauseApp() {
		MidletThread cur = instance;
		if (cur != null && cur.handler != null) {
			cur.handler.obtainMessage(PAUSE).sendToTarget();
		}
	}

	public static void resumeApp() {
		MidletThread cur = instance;
		MicroActivity activity = ContextHolder.getActivity();
		if (cur != null && activity != null && activity.isVisible()) {
			cur.handler.obtainMessage(START).sendToTarget();
		}
	}

	static void destroyApp() {
		MicroActivity activity = ContextHolder.getActivity();
		if (activity != null) {
			Displayable current = activity.getCurrent();
			if (current instanceof Canvas) {
				Canvas canvas = (Canvas) current;
				canvas.postKeyPressed(Canvas.KEY_END);
				canvas.postKeyReleased(Canvas.KEY_END);
			}
		}
		MidletThread cur = instance;
		if (cur != null && cur.handler != null) {
			cur.handler.obtainMessage(DESTROY).sendToTarget();
		}
	}

	public static void stopAndReset() {
		MidletThread cur = instance;
		instance = null;
		if (cur != null) {
			cur.destroyRequested = true;
			try {
				if (cur.handler != null) {
					cur.handler.removeCallbacksAndMessages(null);
				}
				cur.quitSafely();
			} catch (Throwable ignored) {
			}
		}
	}

	@Override
	public boolean handleMessage(@NonNull Message msg) {
		if (destroyRequested && msg.what != DESTROY) {
			return true;
		}
		switch (msg.what) {
			case INIT:
				if (state != UNINITIALIZED) {
					break;
				}
				try {
					midlet = microLoader.loadMIDlet(this.mainClass);
					state = PAUSED;
				} catch (Throwable t) {
					Log.e(TAG, "Init midlet failed", t);
					notifyDestroyed();
				}
				break;
			case START:
				if (state != PAUSED) {
					break;
				}
				try {
					state = STARTED;
					midlet.startApp();
				} catch (MIDletStateChangeException e) {
					state = PAUSED;
					Log.w(TAG, "Midlet doesn't want to start!", e);
				} catch (Throwable t) {
					state = DESTROYED;
					Log.e(TAG, "Failed startApp", t);
					notifyDestroyed();
				}
				break;
			case PAUSE:
				if (state != STARTED) {
					break;
				}
				try {
					midlet.pauseApp();
					state = PAUSED;
				} catch (Throwable t) {
					Log.w(TAG, "pauseApp failed", t);
				}
				break;
			case DESTROY:
				if (state == DESTROYED) {
					break;
				}
				state = DESTROYED;
				try {
					if (midlet != null) {
						midlet.destroyApp(true);
					}
				} catch (Throwable t) {
					Log.w(TAG, "destroyApp failed", t);
				}
				quitSafely();
				break;
		}
		return true;
	}
}
