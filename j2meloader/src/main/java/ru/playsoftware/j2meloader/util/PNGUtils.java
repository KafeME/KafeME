/*
 * Copyright 2020 Nikita Shakarun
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

package ru.playsoftware.j2meloader.util;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.InputStream;

public class PNGUtils {
	private static BitmapFactory.Options createOptions() {
		BitmapFactory.Options options = new BitmapFactory.Options();
		options.inPreferredConfig = Bitmap.Config.ARGB_8888;
		options.inMutable = false;
		options.inScaled = false;
		return options;
	}

	public static Bitmap getFixedBitmap(InputStream stream) {
		try {
			byte[] data = IOUtils.toByteArray(stream);
			return getFixedBitmap(data, 0, data.length);
		} catch (Exception e) {
			e.printStackTrace();
			return null;
		}
	}

	public static Bitmap getFixedBitmap(byte[] imageData, int imageOffset, int imageLength) {
		try {
			return BitmapFactory.decodeByteArray(imageData, imageOffset, imageLength, createOptions());
		} catch (Exception e) {
			e.printStackTrace();
			return null;
		}
	}
}
