package pe.johan.shell;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

/**
 * Opens this app's site in an Astra window. This activity stays underneath as the root of the task,
 * so Android shows this app's name and icon in recents instead of Astra's.
 */
public class Launch extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) return; // the Astra window is already on top
        try {
            String url = getPackageManager().getActivityInfo(getComponentName(), PackageManager.GET_META_DATA)
                    .metaData.getString("url");
            // No NEW_TASK flag: the window has to join this app's task.
            startActivityForResult(new Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    .setClassName("pe.johan.astra", "pe.johan.astra.WebAppActivity"), 1);
        } catch (Exception e) {
            Toast.makeText(this, "Necesitas tener Astra instalado", Toast.LENGTH_LONG).show();
            finish();
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        finishAndRemoveTask();
    }
}
