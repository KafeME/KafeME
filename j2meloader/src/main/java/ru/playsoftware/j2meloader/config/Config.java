/*
 * Copyright 2018-2019 Nikita Shakarun
 * Copyright 2020-2023 Yury Kharchenko
 * Copyright 2022 Arman Jussupgaliyev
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

package ru.playsoftware.j2meloader.config;

import android.content.Context;
import android.os.Environment;

import java.io.File;

import javax.microedition.util.ContextHolder;

public class Config {
	public static final String DEX_OPT_CACHE_DIR = "dex_opt";
	public static final String FS_DIR = "/fs/";
	public static final String MIDLET_CONFIG_FILE = "/config.json";
	public static final String MIDLET_CONFIGS_DIR = "/configs/";
	public static final String MIDLET_DATA_DIR = "/data/";
	public static final String MIDLET_DEX_FILE = "/converted.dex";
	public static final String MIDLET_ICON_FILE = "/icon.png";
	public static final String MIDLET_KEY_LAYOUT_FILE = "/VirtualKeyboardLayout";
	public static final String MIDLET_MANIFEST_FILE = MIDLET_DEX_FILE + ".conf";
	public static final String MIDLET_RES_DIR = "/res";
	public static final String MIDLET_RES_FILE = "/res.jar";
	public static final String SCREENSHOTS_DIR;
	public static final String SHADERS_DIR = "/shaders/";
	public static final String SOUNDBANKS_DIR = "/soundbanks/";
	public static final String APPS_DB_NAME = "/J2ME-apps.db";

	private static String emulatorDir;
	private static String dataDir;
	private static String configsDir;
	private static String profilesDir;
	private static String appDir;

	static {
		Context context = ContextHolder.getAppContext();
		SCREENSHOTS_DIR = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
				+ "/KafeME";
		if (context != null) {
			initDirs(new File(context.getFilesDir(), "j2me").getAbsolutePath());
		} else {
			initDirs("/data/local/tmp/kafeme-j2me");
		}
	}

	public static synchronized void initRoot(File rootDir) {
		initDirs(rootDir.getAbsolutePath());
		new File(appDir).mkdirs();
		new File(dataDir).mkdirs();
		new File(configsDir).mkdirs();
		new File(profilesDir).mkdirs();
		new File(getFsInternalDir()).mkdirs();
		new File(getFsExternalDir()).mkdirs();
	}

	public static String getEmulatorDir() {
		return emulatorDir;
	}

	public static String getDataDir() {
		return dataDir;
	}

	public static String getConfigsDir() {
		return configsDir;
	}

	public static String getProfilesDir() {
		return profilesDir;
	}

	public static String getAppDir() {
		return appDir;
	}

	public static String getShadersDir() {
		return emulatorDir + SHADERS_DIR;
	}

	public static String getSoundbanksDir() {
		return emulatorDir + SOUNDBANKS_DIR;
	}

	public static String getFsInternalDir() {
		return emulatorDir + FS_DIR + "c/";
	}

	public static String getFsExternalDir() {
		return emulatorDir + FS_DIR + "e/";
	}

	public static void startApp(Context context, String name, String path, boolean showSettings) {
		startApp(context, name, path, showSettings, null);
	}

	public static void startApp(Context context, String name, String path, boolean showSettings, String arguments) {
		// Handled by KafeME host.
	}

	private static void initDirs(String path) {
		emulatorDir = path;
		dataDir = path + MIDLET_DATA_DIR;
		configsDir = path + MIDLET_CONFIGS_DIR;
		profilesDir = path + "/templates/";
		appDir = path + "/converted/";
	}
}
