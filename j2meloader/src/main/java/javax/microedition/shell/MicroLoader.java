/*
 * Copyright 2018-2021 Nikita Shakarun
 * Copyright 2019-2023 Yury Kharchenko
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

import android.content.Context;
import android.os.Environment;
import android.os.StrictMode;
import android.util.Log;
import android.util.SparseIntArray;
import android.view.KeyEvent;

import androidx.core.content.ContextCompat;
import androidx.preference.PreferenceManager;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.nio.charset.Charset;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Display;
import javax.microedition.lcdui.Displayable;
import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.event.EventQueue;
import javax.microedition.lcdui.keyboard.KeyMapper;
import javax.microedition.m3g.Graphics3D;
import javax.microedition.midlet.MIDlet;
import javax.microedition.util.ContextHolder;

import kotlin.io.ConstantsKt;
import kotlin.io.FilesKt;
import ru.playsoftware.j2meloader.config.Config;
import ru.playsoftware.j2meloader.config.ProfileModel;
import ru.playsoftware.j2meloader.config.ProfilesManager;
import ru.playsoftware.j2meloader.config.ShaderInfo;
import ru.playsoftware.j2meloader.util.Constants;
import ru.playsoftware.j2meloader.util.FileUtils;
import ru.woesss.j2me.jar.Descriptor;

public class MicroLoader {
	private static final String TAG = MicroLoader.class.getName();
	private static String soundBank;

	public ProfileModel params;
	private final File appDir;
	private final Context context;
	private final String workDir;
	private final String appDirName;

	public MicroLoader(Context context, String appPath) {
		this.context = context;
		this.appDir = new File(appPath);
		File converted = appDir.getParentFile();
		if (converted == null) {
			throw new NullPointerException("Can't access to parent of " + appPath);
		}
		workDir = converted.getParent();
		appDirName = appDir.getName();
	}

	public boolean init() {
		File config = new File(workDir + Config.MIDLET_CONFIGS_DIR + appDirName);
		ProfileModel loaded = ProfilesManager.loadConfig(config);
		if (loaded == null) {
			return false;
		}
		return initWithProfile(loaded);
	}

	public boolean initWithProfile(ProfileModel profile) {
		this.params = profile;
		Display.initDisplay();
		Graphics3D.initGraphics3D();
		File cacheDir = ContextHolder.getCacheDir();
		if (cacheDir != null && cacheDir.exists()) {
			FileUtils.clearDirectory(cacheDir);
		}
		File internalDriveDir = new File(Config.getFsInternalDir());
		ensureDirectory(internalDriveDir);
		File externalDriveDir = new File(Config.getFsExternalDir());
		ensureDirectory(externalDriveDir);
		File appDataDir = new File(Config.getDataDir(), appDirName);
		ensureDirectory(new File(appDataDir, "private"));
		ensureDirectory(new File(appDataDir, "cache"));
		ensureDirectory(new File(externalDriveDir, Environment.DIRECTORY_PICTURES));
		ensureDirectory(new File(externalDriveDir, Environment.DIRECTORY_MUSIC));
		StrictMode.ThreadPolicy policy = new StrictMode.ThreadPolicy.Builder()
				.permitNetwork()
				.penaltyLog()
				.build();
		StrictMode.setThreadPolicy(policy);
		return true;
	}

	private static void ensureDirectory(File dir) {
		if (!dir.isDirectory() && !dir.mkdirs()) {
			Log.w(TAG, "Can't create directory: " + dir);
		}
	}

	public LinkedHashMap<String, String> loadMIDletList() throws IOException {
		LinkedHashMap<String, String> midlets = new LinkedHashMap<>();
		Descriptor descriptor = new Descriptor(new File(appDir, Config.MIDLET_MANIFEST_FILE), false);
		Map<String, String> attr = descriptor.getAttrs();
		MIDlet.initProps(attr);
		for (int i = 1; ; i++) {
			String v = attr.get("MIDlet-" + i);
			if (v == null) {
				break;
			}
			int comma = v.indexOf(',');
			String clazz = v.substring(v.lastIndexOf(',') + 1).trim();
			String title = (comma >= 0 ? v.substring(0, comma) : v).trim();
			midlets.put(clazz, title);
		}
		return midlets;
	}

	public MIDlet loadMIDlet(String mainClass) throws ClassNotFoundException, InstantiationException,
			IllegalAccessException, NoSuchMethodException, InvocationTargetException, IOException {
		File dexSource = new File(appDir, Config.MIDLET_DEX_FILE);
		File codeCacheDir = ContextCompat.getCodeCacheDir(context);
		File dexOptDir = new File(codeCacheDir, Config.DEX_OPT_CACHE_DIR);
		if (dexOptDir.exists()) {
			FileUtils.clearDirectory(dexOptDir);
		} else if (!dexOptDir.mkdirs()) {
			throw new IOException("Can't create directory: [" + dexOptDir + ']');
		}
		File dexCache = new File(dexOptDir, appDirName + "_" + System.nanoTime() + ".dex");
		FilesKt.copyTo(dexSource, dexCache, true, ConstantsKt.DEFAULT_BUFFER_SIZE);
		if (!dexCache.setReadOnly()) {
			Log.w(TAG, "Could not mark dex cache read-only: " + dexCache);
		}
		ClassLoader loader = new AppClassLoader(dexCache.getAbsolutePath(),
				dexOptDir.getAbsolutePath(), context.getClassLoader(), appDir);
		Log.i(TAG, "loadMIDlet main: " + mainClass + " from dex:" + dexCache.getPath());
		//noinspection unchecked
		Class<MIDlet> clazz = (Class<MIDlet>) loader.loadClass(mainClass);
		Constructor<MIDlet> init = clazz.getDeclaredConstructor();
		init.setAccessible(true);
		return init.newInstance();
	}

	private void setProperties() {
		MidletSystem.clearProperties();
		final Locale defaultLocale = Locale.getDefault();
		final String country = defaultLocale.getCountry();
		System.setProperty("microedition.locale", defaultLocale.getLanguage()
				+ (country.length() == 2 ? "-" + country : ""));
		String dataUri = "file:///sys/" + appDirName;
		System.setProperty("fileconn.dir.cache", dataUri + "/cache/");
		System.setProperty("fileconn.dir.private", dataUri + "/private/");
		System.setProperty("fileconn.dir.photos",
				"file:///e:/" + Environment.DIRECTORY_PICTURES + "/");
		System.setProperty("fileconn.dir.music",
				"file:///e:/" + Environment.DIRECTORY_MUSIC + "/");
		System.setProperty("user.home", Config.getFsInternalDir());
	}

	public int getOrientation() {
		return params.orientation;
	}

	public boolean isPauseDisabled() {
		return params.disablePause;
	}

	void setLimitFps(int fps) {
		if (fps == -1) Canvas.setLimitFps(params.fpsLimit);
		else Canvas.setLimitFps(fps);
	}

	public void applyConfiguration() {
		try {
			ContextHolder.setVk(null);
			setProperties();

			if (params.systemProperties != null) {
				final String[] propLines = params.systemProperties.split("\n");
				for (String line : propLines) {
					String[] prop = line.split(":[ ]*", 2);
					if (prop.length == 2) {
						System.setProperty(prop[0], prop[1]);
						MidletSystem.setProperty(prop[0], prop[1]);
					}
				}
			}
			try {
				Charset.forName(System.getProperty("microedition.encoding"));
			} catch (Exception e) {
				System.setProperty("microedition.encoding", "ISO-8859-1");
				MidletSystem.setProperty("microedition.encoding", "ISO-8859-1");
			}

			int screenWidth = params.screenWidth;
			int screenHeight = params.screenHeight;
			Displayable.setVirtualSize(screenWidth, screenHeight);
			Canvas.setBackgroundColor(params.screenBackgroundColor);
			Canvas.setScale(params.screenGravity, params.screenScaleType, params.screenScaleRatio);
			Canvas.setFilterBitmap(params.screenFilter);
			EventQueue.setImmediate(params.immediateMode);
			Canvas.setGraphicsMode(params.graphicsMode, params.parallelRedrawScreen);
			Graphics3D.setUnlitTexturesWorkaround(params.m3gForceDisableLighting);
			ShaderInfo shader = params.shader;
			if (shader != null) {
				shader.dir = workDir + Config.SHADERS_DIR;
			}
			Canvas.setShaderFilter(shader);
			Canvas.setForceFullscreen(params.forceFullscreen);
			Canvas.setShowFps(params.showFps);
			Canvas.setLimitFps(params.fpsLimit);

			Font.applySettings(params);

			KeyMapper.setKeyphoneMode(PreferenceManager.getDefaultSharedPreferences(context)
					.getBoolean(Constants.PREF_KEYPHONE, false));
			KeyMapper.setKeyMapping(params);
			Canvas.setHasTouchInput(params.touchInput);
			if (params.soundBank != null) {
				File sb = new File(workDir + Config.SOUNDBANKS_DIR + params.soundBank);
				soundBank = sb.exists() ? sb.getPath() : null;
			} else {
				soundBank = null;
			}
		} catch (Exception e) {
			Log.e(TAG, "applyConfiguration failed", e);
		}
	}

	public int getMenuKeyCode() {
		SparseIntArray mappings = params.keyMappings;
		if (mappings == null) {
			return KeyEvent.KEYCODE_BACK;
		}
		int i = mappings.indexOfValue(KeyMapper.KEY_OPTIONS_MENU);
		if (i < 0) {
			return KeyEvent.KEYCODE_BACK;
		}
		return mappings.keyAt(i);
	}

	public static String getSoundBank() {
		return soundBank;
	}
}
