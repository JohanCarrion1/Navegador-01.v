package pe.johan.shell;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

/** Opens this app's site in an Astra window, so it uses the browser's zoom, view and blocking. */
public class Launch extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        try {
            String url = getPackageManager().getActivityInfo(getComponentName(), PackageManager.GET_META_DATA)
                    .metaData.getString("url");
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    .setClassName("pe.johan.astra", "pe.johan.astra.WebAppActivity")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            Toast.makeText(this, "Necesitas tener Astra instalado", Toast.LENGTH_LONG).show();
        }
        finish();
    }
}
