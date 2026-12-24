/*
 * Copyright 2015-2016 Nickolay Savchenko
 * Copyright 2017-2021 Nikita Shakarun
 * Copyright 2019-2023 Yury Kharchenko
 * Copyright 2022-2024 Arman Jussupgaliyev
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package javax.microedition.shell;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import androidx.annotation.StringRes;

import java.lang.ref.WeakReference;

import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Displayable;
import javax.microedition.lcdui.overlay.OverlayView;

/**
 * Lightweight headless host bridging J2ME-Loader's engine APIs into KafeME's
 * Compose EmulatorScreen without replacing KafeME's UI, controls, or shaders.
 */
public class MicroActivity extends ContextWrapper {
	public interface HostCallback {
		void onCurrentChanged(Displayable current);
		void onExitRequested();
		void onToast(String message);
	}

	public static class BindingStub {
		public OverlayView overlayView;
	}

	public final BindingStub binding = new BindingStub();
	private final Handler mainHandler = new Handler(Looper.getMainLooper());
	private static volatile WeakReference<Activity> globalHostActivityRef;
	private WeakReference<Activity> hostActivityRef;
	private HostCallback hostCallback;
	private Displayable current;
	private volatile boolean visible = true;
	private volatile boolean pauseSuppressed;
	private String title = "";

	public static void setGlobalHostActivity(Activity activity) {
		globalHostActivityRef = activity != null ? new WeakReference<>(activity) : null;
	}

	public static Activity getGlobalHostActivity() {
		WeakReference<Activity> ref = globalHostActivityRef;
		return ref != null ? ref.get() : null;
	}

	public MicroActivity(Context context, Activity hostActivity, HostCallback callback) {
		super(hostActivity != null ? hostActivity : context);
		this.hostActivityRef = hostActivity != null ? new WeakReference<>(hostActivity) : null;
		this.hostCallback = callback;
	}

	public void setHostActivity(Activity activity) {
		this.hostActivityRef = activity != null ? new WeakReference<>(activity) : null;
	}

	public Activity getHostActivity() {
		Activity host = hostActivityRef != null ? hostActivityRef.get() : null;
		return host != null ? host : getGlobalHostActivity();
	}

	public void setHostCallback(HostCallback callback) {
		this.hostCallback = callback;
	}

	public String getAppName() {
		return title;
	}

	public void openOptionsMenu() {
		// KafeME provides its own quick menu overlay.
	}

	public void showExitConfirmation() {
		finish();
	}

	public void setCurrent(Displayable disp) {
		this.current = disp;
		if (disp instanceof Canvas) {
			((Canvas) disp).showHeadless();
		}
		HostCallback cb = hostCallback;
		if (cb != null) {
			cb.onCurrentChanged(disp);
		}
	}

	public Displayable getCurrent() {
		return current;
	}

	public boolean isVisible() {
		return visible;
	}

	public void setVisible(boolean visible) {
		this.visible = visible;
	}

	public void setPauseSuppressed(boolean suppressed) {
		this.pauseSuppressed = suppressed;
	}

	public boolean isPauseSuppressed() {
		return pauseSuppressed;
	}

	public void setTitle(CharSequence title) {
		this.title = title != null ? title.toString() : "";
	}

	public CharSequence getTitle() {
		return title;
	}

	public void runOnUiThread(Runnable action) {
		if (Looper.myLooper() == Looper.getMainLooper()) {
			action.run();
		} else {
			mainHandler.post(action);
		}
	}

	public void toast(@StringRes int resId) {
		toast(getString(resId));
	}

	public void toast(String message) {
		HostCallback cb = hostCallback;
		if (cb != null) {
			cb.onToast(message);
			return;
		}
		runOnUiThread(() -> Toast.makeText(getApplicationContext(), message, Toast.LENGTH_SHORT).show());
	}

	@Override
	public void startActivity(Intent intent) {
		Activity host = hostActivityRef != null ? hostActivityRef.get() : null;
		if (host != null) {
			host.startActivity(intent);
		} else {
			intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
			getApplicationContext().startActivity(intent);
		}
	}

	public void startActivityForResult(Intent intent, int requestCode) {
		Activity host = hostActivityRef != null ? hostActivityRef.get() : null;
		if (host != null) {
			host.startActivityForResult(intent, requestCode);
		}
	}

	public void finish() {
		visible = false;
		HostCallback cb = hostCallback;
		if (cb != null) {
			cb.onExitRequested();
		}
	}
}
