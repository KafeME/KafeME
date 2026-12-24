package javax.microedition.lcdui;

import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import javax.microedition.lcdui.commands.ScreenSoftBar;

public abstract class Screen extends Displayable {

	private LinearLayout layout;

	@Override
	public View getDisplayableView() {
		if (layout == null) {
			layout = (LinearLayout) super.getDisplayableView();

			View screenView = getScreenView();
			screenView.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
			layout.addView(screenView);

			softBar = new ScreenSoftBar(this);
		}

		return layout;
	}

	@Override
	public void clearDisplayableView() {
		super.clearDisplayableView();
		layout = null;
		if (softBar != null) {
			softBar.closeMenu();
			softBar = null;
		}
		clearScreenView();
	}

	public abstract View getScreenView();

	public abstract void clearScreenView();
}
