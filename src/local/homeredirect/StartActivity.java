package local.homeredirect;
import android.app.Activity; import android.content.Intent; import android.os.Bundle;
public class StartActivity extends Activity {
  @Override protected void onCreate(Bundle b) { super.onCreate(b); startService(new Intent(this, RedirectService.class)); finish(); }
}
