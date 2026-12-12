package com.aether.one;

import android.content.ComponentName;

/** One launchable app. Immutable, so it is safe to share across threads. */
final class App {
    final String label, pkg, cls;
    final boolean tv;

    App(String label, String pkg, String cls, boolean tv) {
        this.label = label; this.pkg = pkg; this.cls = cls; this.tv = tv;
    }

    String key() { return pkg + "/" + cls; }

    ComponentName cn() { return new ComponentName(pkg, cls); }
}
