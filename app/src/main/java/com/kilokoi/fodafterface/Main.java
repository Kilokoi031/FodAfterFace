// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 zyl6932 (HyperMusicCover, https://github.com/zyl6932/HyperMusicCover)
// Modifications Copyright (C) 2026 Lewewe (HyperMusicCover-Enhanced, https://github.com/Lewewe/HyperMusicCover-Enhanced)
// Modifications Copyright (C) 2026 Leaf
// Modifications Copyright (C) 2026 TakeKazeX
// Extracted from HyperMusicCover-Enhanced's "fodface" feature for a standalone module.
package com.kilokoi.fodafterface;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewTreeObserver;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface.PackageLoadedParam;

/**
 * Face unlock removes the under-display fingerprint icon.
 *
 * Standalone extraction of the "fodface" (fingerprint after face unlock) feature from
 * HyperMusicCover-Enhanced by Lewewe, which is itself based on HyperMusicCover by zyl6932.
 * The original mechanism is preserved: when a face unlock succeeds and the lock screen is kept
 * for a swipe, the module temporarily flips MiuiGxzwManager's own mDisableLockScreenFod switch
 * while updateGxzwState() runs, so the vendor dismisses the fingerprint windows on the lock
 * screen (but not in the bouncer and not in an app's own fingerprint prompt). The switch is
 * restored immediately afterwards, so a theme's own value is never overwritten.
 *
 * Only com.android.systemui is hooked. Requires HyperOS with an under-display fingerprint
 * sensor and LSPosed with the modern Xposed API (API 102).
 */
public class Main extends XposedModule {

    public Main() {
    }

    static final String TAG = "[FodAfterFace] ";

    /** Decides whether the fingerprint's windows are up at all. */
    private static final String CLS_FOD_MANAGER =
            "com.miui.keyguard.biometrics.fod.MiuiGxzwManager";
    /** Where a face unlock lands (sets mFaceUnlockMode) and where that mode is reset. */
    private static final String CLS_BIO_INJECTOR =
            "com.android.keyguard.injector.BiometricUnlockControllerInjector";
    private static final String CLS_BIO_UNLOCK =
            "com.android.systemui.statusbar.phone.BiometricUnlockController";

    // ---------------------------------------------------------------- state

    /** The feature's on/off switch, backed by the module's remote preferences. */
    private static volatile boolean sEnabled = true;
    /** Held so the preference listener is not collected. */
    private static SharedPreferences sPrefs;

    private static volatile Object sFodManager;
    /** True while the face layout (print away) is deliberately held over the start of a doze. */
    private static volatile boolean sFaceHeld;
    /** Uptime until which the print stays dismissed after the hold is let go. */
    private static volatile long sFodBackAt;
    /** One hold per face unlock: the release's own refresh must not hold again. */
    private static boolean sFaceHoldSpent;
    /** The face part of the last decided state, used to detect a face unlock/leave. */
    private static boolean sFaceSinkLast;

    private static Context sAppCtx;

    private static final String PREFS_GROUP = "module";
    private static final String PREF_ENABLED = "fod_after_face_enabled";

    private static final long DOZE_STILL_MS = 300;
    private static final long DOZE_DRAWN_MS = 600;
    private static final long FACE_HOLD_MAX_MS = 3000;
    /** The print comes back once the notification stack has had time to glide off its place. */
    private static final long STACK_GLIDE_MS = 360;

    // ---------------------------------------------------------------- entry

    @Override
    public void onPackageLoaded(PackageLoadedParam param) {
        Xp.attach(this);
        if (!"com.android.systemui".equals(param.getPackageName())) return;

        final ClassLoader cl = param.getDefaultClassLoader();
        readPrefs();
        installContainerHook(cl);
        installFodHooks(cl);
        Xp.log(TAG + "loaded into SystemUI");
    }

    /** Read the module's own preferences, shared with the settings UI, and follow changes live. */
    private void readPrefs() {
        try {
            SharedPreferences prefs = Xp.api().getRemotePreferences(PREFS_GROUP);
            sPrefs = prefs;
            sEnabled = prefs.getBoolean(PREF_ENABLED, true);
            prefs.registerOnSharedPreferenceChangeListener((shared, key) -> {
                if (key == null || PREF_ENABLED.equals(key)) {
                    sEnabled = shared.getBoolean(PREF_ENABLED, true);
                    refreshFod();
                }
            });
        } catch (Throwable t) {
            Xp.w(TAG + "preferences unavailable, defaulting to on: " + t);
        }
    }

    // ---------------------------------------------------------------- hooks

    private static void installFodHooks(ClassLoader cl) {
        // The print gone after a face unlock. Through the OEM's own switch for it:
        // mDisableLockScreenFod, which lock screen themes set with their disableFod command and
        // which makes updateGxzwState dismiss the print's windows on the lock screen - not in the
        // bouncer, not in an app's prompt. Held only for the length of each call, so a theme's
        // own value is never overwritten, and the state is asked again whenever a face unlock
        // lands or is reset, since nothing else in that class would notice.
        try {
            Xp.hookAll(Xp.findClass(CLS_FOD_MANAGER, cl), "updateGxzwState", chain -> {
                Object mgr = chain.getThisObject();
                sFodManager = mgr;
                if (sAppCtx == null) sAppCtx = contextOf(mgr);
                if (!faceSinkNow(mgr.getClass().getClassLoader())) return chain.proceed();
                boolean was = Boolean.TRUE.equals(Xp.getObjectField(mgr, "mDisableLockScreenFod"));
                Xp.setBooleanField(mgr, "mDisableLockScreenFod", true);
                try {
                    return chain.proceed();
                } finally {
                    Xp.setBooleanField(mgr, "mDisableLockScreenFod", was);
                }
            });
            Xp.log(TAG + "updateGxzwState hooked");
        } catch (Throwable t) {
            Xp.w(TAG + "updateGxzwState hook failed, the print stays: " + t);
        }

        // The doze has a branch of its own in updateGxzwState that shows the print without
        // reading mDisableLockScreenFod, so while the face layout is held over the doze's start
        // (sFaceHeld) the show itself is turned into a dismiss.
        try {
            Xp.hookAll(Xp.findClass(CLS_FOD_MANAGER, cl), "dismissGxzwIconView", chain -> {
                java.util.List<Object> a = chain.getArgs();
                boolean hold = sFaceHeld || SystemClock.uptimeMillis() < sFodBackAt;
                if (hold && a.size() == 1 && Boolean.FALSE.equals(a.get(0))) {
                    return chain.proceed(new Object[] {true});
                }
                return chain.proceed();
            });
            Xp.log(TAG + "dismissGxzwIconView hooked");
        } catch (Throwable t) {
            Xp.w(TAG + "dismissGxzwIconView hook failed: " + t);
        }

        // Ask the OEM to re-decide whether the print is up whenever a face unlock lands or the
        // biometric mode is reset. R8 suffixes both lambda names ($1); hookAllLambdas takes the
        // plain one or any suffix.
        try {
            XposedInterface.Hooker refresh = chain -> {
                Object result = chain.proceed();
                refreshFod();
                return result;
            };
            Xp.hookAllLambdas(Xp.findClass(CLS_BIO_INJECTOR, cl), "onBiometricAuthenticated", refresh);
            Xp.hookAllLambdas(Xp.findClass(CLS_BIO_UNLOCK, cl), "resetMode", refresh);
            Xp.log(TAG + "face unlock refresh hooked");
        } catch (Throwable t) {
            Xp.w(TAG + "face unlock refresh hook failed: " + t);
        }
    }

    // ---------------------------------------------------------------- logic

    /**
     * Whether a face has unlocked and the lock screen is being kept for a swipe - the OEM's own
     * answer (MiuiFaceUnlockManager: face unlock mode AND "stay on lock screen" on).
     */
    private static boolean faceStayed(ClassLoader cl) {
        try {
            Class<?> iface = Class.forName(
                    "com.miui.interfaces.keyguard.IMiuiFaceUnlockManager", false, cl);
            Class<?> iim = Class.forName(
                    "com.miui.systemui.interfacesmanager.InterfacesImplManager", false, cl);
            Object face = iim.getMethod("getImpl", Class.class).invoke(null, iface);
            return face != null
                    && Boolean.TRUE.equals(Xp.callMethod(face, "isFaceUnlockSuccessAndStayScreen"));
        } catch (Throwable t) {
            // No answer keeps the print: a missing fingerprint is worse than a visible one.
            return false;
        }
    }

    /** The print taken away: a face unlock kept, or held over the doze. */
    private static boolean faceSinkNow(ClassLoader cl) {
        return sEnabled && (sFaceHeld || faceStayed(cl));
    }

    /**
     * Has the OEM re-decide whether the print is up, on the main thread where it decides it.
     * Also holds the print away over the start of a doze, so it does not flash back while the
     * screen stands still for the ~1s before the AOD draws.
     */
    private static void refreshFod() {
        Object mgr = sFodManager;
        if (mgr == null) return;
        Runnable r = () -> {
            ClassLoader cl = mgr.getClass().getClassLoader();
            // Read live: its 150ms cache still says lit as the sleep starts.
            if (sFaceSinkLast && !sFaceHeld && !sFaceHoldSpent && sEnabled && !readInteractive()
                    && !faceStayed(cl)) {
                sFaceHoldSpent = true;
                sFaceHeld = true;
                holdFaceOverDoze();
                return;
            }
            try {
                Xp.callMethod(mgr, "updateGxzwState");
            } catch (Throwable t) {
                Xp.w(TAG + "updateGxzwState failed: " + t);
            }
            boolean sink = faceSinkNow(cl);
            if (sink != sFaceSinkLast) {
                sFaceSinkLast = sink;
                if (sink) sFaceHoldSpent = false;
                Xp.log(TAG + "face sink=" + sink);
            }
        };
        if (Looper.myLooper() == Looper.getMainLooper()) r.run();
        else new Handler(Looper.getMainLooper()).post(r);
    }

    /**
     * Lets go of sFaceHeld at the first draw after the doze's stand-still, as soon as the screen
     * comes back on, or at FACE_HOLD_MAX_MS, whichever is first. A gap between two draws this
     * long is the doze's stand-still ending.
     */
    private static void holdFaceOverDoze() {
        final long start = SystemClock.uptimeMillis();
        final Handler main = new Handler(Looper.getMainLooper());
        final Runnable release = new Runnable() {
            boolean done;

            @Override
            public void run() {
                if (done) return;
                done = true;
                // The print comes back once the stack has had time to settle, not across it.
                sFodBackAt = SystemClock.uptimeMillis() + STACK_GLIDE_MS;
                sFaceHeld = false;
                Xp.log(TAG + "face layout let go after "
                        + (SystemClock.uptimeMillis() - start) + "ms");
                refreshFod();
                main.postDelayed(Main::refreshFod, STACK_GLIDE_MS + 16);
            }
        };
        main.postDelayed(release, FACE_HOLD_MAX_MS);
        View stack = stackView();
        if (stack == null) return;
        final ViewTreeObserver vto = stack.getViewTreeObserver();
        vto.addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            long last = start;

            @Override
            public boolean onPreDraw() {
                long now = SystemClock.uptimeMillis();
                // Some sleeps have no stand-still at all and draw the doze straight away: those
                // let go at the first draw past DOZE_DRAWN_MS. A stand-still draws nothing, so
                // that cannot fire inside one.
                if (now - last >= DOZE_STILL_MS || now - start >= DOZE_DRAWN_MS || !sFaceHeld
                        || readInteractive()) {
                    if (vto.isAlive()) vto.removeOnPreDrawListener(this);
                    main.removeCallbacks(release);
                    // Out of the draw pass: the release moves the stack and the print.
                    main.post(release);
                }
                last = now;
                return true;
            }
        });
    }

    /** SystemUI's notification stack, found from the keyguard's own window. */
    private static View stackView() {
        View c = sContainer;
        if (c == null) return null;
        int id = c.getResources().getIdentifier("notification_stack_scroller", "id",
                "com.android.systemui");
        return id == 0 ? null : c.getRootView().findViewById(id);
    }

    private static volatile View sContainer;
    private static volatile Class<?> sContainerCls;
    private static final String CLS_CONTAINER =
            "com.android.keyguard.clock.KeyguardClockContainer";

    /** Capture the keyguard container so the doze hold can watch the stack's draws. */
    private static void installContainerHook(ClassLoader cl) {
        try {
            sContainerCls = Xp.findClass(CLS_CONTAINER, cl);
            Xp.hookAll(sContainerCls, "onAttachedToWindow", chain -> {
                Object result = chain.proceed();
                View v = (View) chain.getThisObject();
                sContainer = v;
                if (sAppCtx == null) sAppCtx = v.getContext() != null
                        ? v.getContext().getApplicationContext() : null;
                return result;
            });
        } catch (Throwable t) {
            Xp.log(TAG + "clock container not found, doze hold degrades to a timer: " + t);
        }
    }

    private static Context contextOf(Object mgr) {
        try {
            Object c = Xp.getObjectField(mgr, "mContext");
            return c instanceof Context ? (Context) c : null;
        } catch (Throwable t) {
            return null;
        }
    }

    private static boolean readInteractive() {
        try {
            PowerManager pm = (PowerManager) sAppCtx.getSystemService(Context.POWER_SERVICE);
            return pm != null && pm.isInteractive();
        } catch (Throwable t) {
            return false;
        }
    }
}
