package dev.keyof.weather;

import android.content.SharedPreferences;
import android.os.Bundle;
import androidx.activity.EdgeToEdge;
import com.getcapacitor.BridgeActivity;
import dev.keyof.weather.widget.WeatherWorker;
import dev.keyof.weather.widget.WidgetStorage;

public class MainActivity extends BridgeActivity {

    // The web app shares the city and the alert settings through
    // @capacitor/preferences: apply a change right away instead of at the next
    // periodic refresh. Kept in a field: SharedPreferences only holds a weak
    // reference to its listeners.
    private final SharedPreferences.OnSharedPreferenceChangeListener appData =
        (preferences, key) -> WeatherWorker.onAppDataChanged(this, key);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        WidgetStorage.appPreferences(this).registerOnSharedPreferenceChangeListener(appData);
        WeatherWorker.refreshNow(this);
    }

    @Override
    public void onDestroy() {
        WidgetStorage.appPreferences(this).unregisterOnSharedPreferenceChangeListener(appData);
        super.onDestroy();
    }
}
