package ir.hamzah.securechat;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.WindowManager;

/** Common behaviour: no screenshots / recents thumbnails, and PIN lock when returning from background. */
public class Base extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setStatusBarColor(Ui.BLUE_D);
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (Lock.started == 0 && Lock.needs(this)) {
            Lock.unlocked = false;
            startActivity(new Intent(this, LockActivity.class));
        }
        Lock.started++;
    }

    @Override
    protected void onStop() {
        super.onStop();
        Lock.started--;
        if (Lock.started <= 0) {
            Lock.started = 0;
            Lock.bgAt = System.currentTimeMillis();
        }
    }
}
