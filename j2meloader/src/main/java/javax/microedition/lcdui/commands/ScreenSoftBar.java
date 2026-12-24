package javax.microedition.lcdui.commands;

import javax.microedition.lcdui.Screen;

/** Minimal headless ScreenSoftBar replacing standalone ViewBinding soft button bar. */
public class ScreenSoftBar extends AbstractSoftKeysBar {
	public ScreenSoftBar(Screen target) {
		super(target, true);
		notifyChanged();
	}

	public void showMenu() {
		// KafeME provides its own quick menu overlay.
	}
}
