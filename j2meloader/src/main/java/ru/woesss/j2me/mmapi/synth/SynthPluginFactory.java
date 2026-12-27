/*
 * Copyright 2023-2024 Yury Kharchenko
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

package ru.woesss.j2me.mmapi.synth;

import android.util.Log;

import java.util.List;

import javax.microedition.shell.MicroLoader;
import javax.microedition.util.ContextHolder;

import ru.playsoftware.j2meloader.R;
import ru.woesss.j2me.mmapi.Plugin;
import ru.woesss.j2me.mmapi.synth.eas.LibEAS;
import ru.woesss.j2me.mmapi.synth.tsf.LibTSF;

public class SynthPluginFactory {
	private static final String TAG = SynthPluginFactory.class.getSimpleName();
	private static volatile boolean easSoundBankLoaded = false;

	public static void loadPlugins(List<Plugin> plugins) {
		String soundBank = MicroLoader.getSoundBank();
		if (soundBank == null) {
			clearEasIfLoaded();
			plugins.add(new MIDIDevicePlugin());
			return;
		}
		String lower = soundBank.toLowerCase();
		if (lower.endsWith(".sf2")) {
			clearEasIfLoaded();
			try {
				plugins.add(new SynthPlugin(new LibTSF(soundBank)));
			} catch (Throwable e) {
				Log.w(TAG, "create TSF plugin failed", e);
			}
			if (plugins.isEmpty()) {
				try {
					plugins.add(new SynthPlugin(new LibEAS(soundBank)));
					easSoundBankLoaded = true;
				} catch (Throwable e) {
					easSoundBankLoaded = false;
					Log.w(TAG, "fallback EAS plugin failed", e);
				}
			}
		} else {
			try {
				plugins.add(new SynthPlugin(new LibEAS(soundBank)));
				easSoundBankLoaded = true;
			} catch (Throwable e) {
				easSoundBankLoaded = false;
				Log.w(TAG, "create EAS plugin failed", e);
			}
			if (plugins.isEmpty()) {
				try {
					plugins.add(new SynthPlugin(new LibTSF(soundBank)));
				} catch (Throwable e) {
					Log.w(TAG, "fallback TSF plugin failed", e);
				}
			}
		}
		if (plugins.isEmpty()) {
			if (ContextHolder.getActivity() != null) {
				ContextHolder.getActivity().toast(R.string.msg_unsupported_soundbank);
			}
			plugins.add(new MIDIDevicePlugin());
		}
	}

	private static void clearEasIfLoaded() {
		if (!easSoundBankLoaded) {
			return;
		}
		try {
			new LibEAS().loadSoundBank(null);
		} catch (Throwable e) {
			Log.w(TAG, "clear EAS sound bank failed", e);
		}
		easSoundBankLoaded = false;
	}
}
