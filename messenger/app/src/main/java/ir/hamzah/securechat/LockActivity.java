package ir.hamzah.securechat;

import android.app.Activity;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

public class LockActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setStatusBarColor(Ui.BLUE_D);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(Ui.BLUE);
        int p = Ui.dp(this, 32);
        root.setPadding(p, p, p, p);
        TextView lock = Ui.tv(this, "🔒", 56, 0xFFFFFFFF, false);
        lock.setGravity(Gravity.CENTER);
        root.addView(lock);
        TextView t = Ui.tv(this, "رمز قفل برنامه را وارد کنید", 18, 0xFFFFFFFF, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 16));
        root.addView(t);
        final EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        e.setGravity(Gravity.CENTER);
        e.setTextSize(28);
        e.setTextColor(0xFFFFFFFF);
        e.setBackground(Ui.shape(this, 0x33FFFFFF, 12, 12, 12, 12));
        root.addView(e, new LinearLayout.LayoutParams(Ui.dp(this, 220), -2));
        final TextView msg = Ui.tv(this, "", 14, 0xFFFFE0E0, false);
        msg.setGravity(Gravity.CENTER);
        msg.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12));
        root.addView(msg);
        TextView ok = Ui.btn(this, "باز کردن", 0xFFFFFFFF, Ui.BLUE);
        root.addView(ok, new LinearLayout.LayoutParams(Ui.dp(this, 220), -2));
        ok.setOnClickListener(v -> {
            int r = Lock.check(this, e.getText().toString());
            if (r == 0) {
                finish();
            } else {
                e.setText("");
                msg.setText(r > 0 ? "تلاش بیش از حد. " + r + " ثانیه صبر کنید" : "رمز اشتباه است");
            }
        });
        setContentView(root);
    }

    @Override
    public void onBackPressed() {
        moveTaskToBack(true);
    }
}
