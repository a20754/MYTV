package pt.minhatv.player;

import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.Configuration;

/** Os ecrãs foram desenhados para a TV: no telemóvel desenha-se tudo um pouco mais pequeno. */
final class Phone {
    private static final float SCALE = 0.8f;

    private Phone() {
    }

    static Context wrap(Context base) {
        Configuration now = base.getResources().getConfiguration();
        // Uma box de TV não tem ecrã tátil ou tem 540 dp ou mais; um telemóvel fica abaixo de 500.
        if (!base.getPackageManager().hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)
                || now.smallestScreenWidthDp >= 500) return base;
        Configuration small = new Configuration();
        small.densityDpi = Math.round(base.getResources().getDisplayMetrics().densityDpi * SCALE);
        return base.createConfigurationContext(small);
    }
}
