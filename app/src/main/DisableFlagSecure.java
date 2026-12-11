package io.github.lsposed.disableflagsecure;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.util.Log;
import android.util.Pair;
import android.view.Surface;
import android.view.SurfaceControl;

import androidx.annotation.NonNull;
import androidx.annotation.RequiresApi;

import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;

import io.github.libxposed.api.XposedModule;

@SuppressLint({"PrivateApi", "BlockedPrivateApi"})
public class DisableFlagSecure extends XposedModule {
    private static final String TAG = "DisableFlagSecure";
    private static final String SYSTEMUI = "com.android.systemui";
    private static final String OPLUS_APPPLATFORM = "com.oplus.appplatform";
    private static final String OPLUS_SCREENSHOT = "com.oplus.screenshot";
    private static final String FLYME_SYSTEMUIEX = "com.flyme.systemuiex";
    private static final String MIUI_SCREENSHOT = "com.miui.screenshot";
    private static final String OPLUS_SCREENRECORDER = "com.oplus.screenrecorder";

    private static XposedModule module;

    /**
     * True on Android 16 QPR2 (36.1) and everything newer, including Android 17 (37).
     * From this release on the native screen capture entry points live in
     * android.window.ScreenCaptureInternal.
     */
    private static boolean isBaklava1OrNewer() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA &&
                Build.VERSION.SDK_INT_FULL >= Build.VERSION_CODES_FULL.BAKLAVA_1;
    }
    private Pair<String, ClassLoader> param;
    private final Set<String> hookedIds = new HashSet<>();

    @Override
    public void onModuleLoaded(@NonNull ModuleLoadedParam param) {
        module = this;
    }

    @Override
    public void onSystemServerStarting(@NonNull SystemServerStartingParam param) {
        var classLoader = param.getClassLoader();
        this.param = Pair.create("system", classLoader);
        try {
            deoptimizeSystemServer(classLoader);
        } catch (Throwable t) {
            log(Log.ERROR, TAG, "deoptimize system server failed", t);
        }

        hookSystemServer(classLoader);
    }

    private void hookSystemServer(ClassLoader classLoader) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            // Screen record detection (V~Baklava)
            try {
                hookWindowManagerService(classLoader);
            } catch (Throwable t) {
                log(Log.ERROR, TAG, "hook WindowManagerService failed", t);
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            // Screenshot detection (U~Baklava)
            try {
                hookActivityTaskManagerService(classLoader);
            } catch (Throwable t) {
                log(Log.ERROR, TAG, "hook ActivityTaskManagerService failed", t);
            }

            // Xiaomi HyperOS (U~Baklava)
            // OS2.0.300.1.WOCCNXM
            try {
                hookHyperOS(classLoader);
            } catch (ClassNotFoundException ignored) {
            } catch (Throwable t) {
                log(Log.ERROR, TAG, "hook HyperOS failed", t);
            }
        }

        // ScreenCapture in WindowManagerService (S~Baklava)
        try {
            hookScreenCapture(classLoader);
        } catch (Throwable t) {
            log(Log.ERROR, TAG, "hook ScreenCapture failed", t);
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            // Blackout permission check (S~T)
            try {
                hookActivityManagerService(classLoader);
            } catch (Throwable t) {
                log(Log.ERROR, TAG, "hook ActivityManagerService failed", t);
            }
        }

        // WifiDisplay (S~Baklava) / OverlayDisplay (S~Baklava) / VirtualDisplay (U~Baklava)
        try {
            hookDisplayControl(classLoader);
        } catch (Throwable t) {
            log(Log.ERROR, TAG, "hook DisplayControl failed", t);
        }

        // VirtualDisplay with MediaProjection (S~Baklava)
        try {
            hookVirtualDisplayAdapter(classLoader);
        } catch (Throwable t) {
            log(Log.ERROR, TAG, "hook VirtualDisplayAdapter failed", t);
        }

        // OneUI
        try {
            hookScreenshotHardwareBuffer(classLoader);
        } catch (Throwable t) {
            if (!(t instanceof ClassNotFoundException)) {
                log(Log.ERROR, TAG, "hook ScreenshotHardwareBuffer failed", t);
            }
        }
        try {
            hookOneUI(classLoader);
        } catch (Throwable t) {
            if (!(t instanceof ClassNotFoundException)) {
                log(Log.ERROR, TAG, "hook OneUI failed", t);
            }
        }

        // secureLocked flag
        try {
            // Screenshot
            hookWindowState(classLoader);
        } catch (Throwable t) {
            log(Log.ERROR, TAG, "hook WindowState failed", t);
        }

        // oplus dumpsys
        // dumpsys window screenshot systemQuickTileScreenshotOut display_id=0
        try {
            hookOplus(classLoader);
        } catch (Throwable t) {
            if (!(t instanceof ClassNotFoundException)) {
                log(Log.ERROR, TAG, "hook Oplus failed", t);
            }
        }
    }

    @SuppressLint("PrivateApi")
    @Override
    public void onPackageReady(@NonNull PackageReadyParam param) {
        if (!param.isFirstPackage()) return;

        var classLoader = param.getClassLoader();
        var packageName = param.getPackageName();
        this.param = Pair.create(packageName, classLoader);
        hookPackage(packageName, classLoader);
    }

    private void hookPackage(String packageName, ClassLoader classLoader) {
        switch (packageName) {
            case OPLUS_SCREENSHOT:
                // Oplus Screenshot 15.0.0
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                    try {
                        hookOplusScreenCapture(classLoader);
                    } catch (Throwable t) {
                        if (!(t instanceof ClassNotFoundException)) {
                            log(Log.ERROR, TAG, "hook OplusScreenCapture failed", t);
                        }
                    }
                }
                try {
                    hookOplusHardwareBuffer(classLoader);
                } catch (Throwable t) {
                    if (!(t instanceof ClassNotFoundException)) {
                        log(Log.ERROR, TAG, "hook Oplus ScreenshotHardwareBuffer failed", t);
                    }
                }
            case FLYME_SYSTEMUIEX:
            case OPLUS_APPPLATFORM:
                // Flyme SystemUI Ext 10.3.0
                // OPlus AppPlatform 13.1.0 / 14.0.0
                try {
                    hookScreenshotHardwareBuffer(classLoader);
                } catch (Throwable t) {
                    if (!(t instanceof ClassNotFoundException)) {
                        log(Log.ERROR, TAG, "hook ScreenshotHardwareBuffer failed", t);
                    }
                }
            case SYSTEMUI:
            case MIUI_SCREENSHOT:
                if (OPLUS_APPPLATFORM.equals(packageName) || OPLUS_SCREENSHOT.equals(packageName) ||
                        Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    // ScreenCapture in App (S~T) (OPlus S~V)
                    // TODO: test Oplus Baklava
                    try {
                        hookScreenCapture(classLoader);
                    } catch (Throwable t) {
                        log(Log.ERROR, TAG, "hook ScreenCapture failed", t);
                    }
                }
                break;
            case OPLUS_SCREENRECORDER:
                try {
                    hookOplusHardwareBuffer(classLoader);
                } catch (Throwable t) {
                    if (!(t instanceof ClassNotFoundException)) {
                        log(Log.ERROR, TAG, "hook Oplus ScreenshotHardwareBuffer failed", t);
                    }
                }
                try {
                    hookOplusInfoMonitor(classLoader);
                } catch (Throwable t) {
                    if (!(t instanceof ClassNotFoundException)) {
                        log(Log.ERROR, TAG, "hook OplusInfoMonitor failed", t);
                    }
                }
                break;
            default:
                try {
                    hookOnResume();
                } catch (Throwable ignored) {
                }
        }
    }

    @Override
    public boolean onHotReloading(@NonNull HotReloadingParam param) {
        param.setSavedInstanceState(this.param);
        return true;
    }

    @Override
    public void onHotReloaded(@NonNull HotReloadedParam param) {
        var isSystemServer = param.isSystemServer();
        if (param.getSavedInstanceState() instanceof Pair<?, ?> pair
                && pair.first instanceof String packageName
                && pair.second instanceof ClassLoader classLoader) {
            this.param = Pair.create(packageName, classLoader);
            try {
                if (isSystemServer) {
                    hookSystemServer(classLoader);
                } else {
                    hookPackage(packageName, classLoader);
                }
            } catch (Throwable tr) {
                log(Log.ERROR, TAG, "Hot reload failed", tr);
            }
        }
        param.getOldHookHandles().forEach(h -> {
            if (!hookedIds.contains(h.getId())) {
                h.unhook();
            }
        });
    }

    private void deoptimizeSystemServer(ClassLoader classLoader) throws ClassNotFoundException {
        deoptimizeMethods(
                classLoader.loadClass("com.android.server.wm.WindowStateAnimator"),
                "createSurfaceLocked");

        deoptimizeMethods(
                classLoader.loadClass("com.android.server.wm.WindowManagerService"),
                "relayoutWindow");

        for (int i = 0; i < 20; i++) {
            try {
                var clazz = classLoader.loadClass("com.android.server.wm.RootWindowContainer$$ExternalSyntheticLambda" + i);
                if (BiConsumer.class.isAssignableFrom(clazz)) {
                    deoptimizeMethods(clazz, "accept");
                }
            } catch (ClassNotFoundException ignored) {
            }
            try {
                var clazz = classLoader.loadClass("com.android.server.wm.DisplayContent$" + i);
                if (BiPredicate.class.isAssignableFrom(clazz)) {
                    deoptimizeMethods(clazz, "test");
                }
            } catch (ClassNotFoundException ignored) {
            }
        }
    }

    private void deoptimizeMethods(Class<?> clazz, String... names) {
        var list = Arrays.asList(names);
        Arrays.stream(clazz.getDeclaredMethods())
                .filter(method -> list.contains(method.getName()))
                .forEach(this::deoptimize);
    }

    private void hookWindowState(ClassLoader classLoader) throws ClassNotFoundException, NoSuchMethodException {
        var windowStateClazz = classLoader.loadClass("com.android.server.wm.WindowState");
        var systemServerCl = windowStateClazz.getClassLoader();
        var isSecureLockedMethod = windowStateClazz.getDeclaredMethod("isSecureLocked");
        hookE(isSecureLockedMethod).intercept(chain -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                var walker = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);
                var match = walker.walk(frames -> frames
                        .anyMatch(frame -> frame.getDeclaringClass() != null &&
                                frame.getDeclaringClass().getClassLoader() == systemServerCl &&
                                (frame.getMethodName().equals("setInitialSurfaceControlProperties") ||
                                        frame.getMethodName().equals("createSurfaceLocked"))));
                if (match) return chain.proceed();
            } else {
                var stackTrace = new Throwable().getStackTrace();
                for (var frame : stackTrace) {
                    var name = frame.getMethodName();
                    try {
                        if ((name.equals("setInitialSurfaceControlProperties") ||
                                name.equals("createSurfaceLocked")) &&
                                classLoader.loadClass(frame.getClassName()).getClassLoader() == systemServerCl) {
                            return chain.proceed();
                        }
                    } catch (ClassNotFoundException ignored) {
                    }
                }
            }
            return false;
        });
    }

    private static String[][] screenCaptureCandidates() {
        if (isBaklava1OrNewer()) {
            // Android 16 QPR2 / Android 17+: ScreenCaptureInternal first, ScreenCapture as a fallback
            return new String[][]{
                    {"android.window.ScreenCaptureInternal", "android.window.ScreenCaptureInternal$CaptureArgs"},
                    {"android.window.ScreenCapture", "android.window.ScreenCapture$CaptureArgs"}
            };
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return new String[][]{
                    {"android.window.ScreenCapture", "android.window.ScreenCapture$CaptureArgs"}
            };
        }
        return new String[][]{
                {"android.view.SurfaceControl", "android.view.SurfaceControl$CaptureArgs"}
        };
    }

    private static Field findSecureLayersField(Class<?> captureArgsClazz) throws NoSuchFieldException {
        // mSecureContentPolicy (int) on Android 16 QPR2+, mCaptureSecureLayers (boolean) before that
        for (var name : new String[]{"mSecureContentPolicy", "mCaptureSecureLayers"}) {
            try {
                var field = captureArgsClazz.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException ignored) {
            }
        }
        throw new NoSuchFieldException("secure layers field not found in " + captureArgsClazz.getName());
    }

    private void hookScreenCapture(ClassLoader classLoader) throws ClassNotFoundException, NoSuchFieldException {
        Throwable last = null;
        for (var names : screenCaptureCandidates()) {
            try {
                var screenCaptureClazz = classLoader.loadClass(names[0]);
                var captureArgsClazz = classLoader.loadClass(names[1]);
                var captureSecureLayersField = findSecureLayersField(captureArgsClazz);
                var isBooleanField = captureSecureLayersField.getType() == boolean.class;
                Hooker hooker = chain -> {
                    var captureArgs = chain.getArg(0);
                    try {
                        if (isBooleanField) {
                            captureSecureLayersField.set(captureArgs, true);
                        } else {
                            captureSecureLayersField.set(captureArgs, 1);
                        }
                    } catch (IllegalAccessException t) {
                        module.log(Log.ERROR, TAG, "ScreenCaptureHooker failed", t);
                    }
                    return chain.proceed();
                };
                int hooked = hookMethods(screenCaptureClazz, hooker, "nativeCaptureDisplay")
                        + hookMethods(screenCaptureClazz, hooker, "nativeCaptureLayers");
                if (hooked > 0) return;
            } catch (ClassNotFoundException | NoSuchFieldException e) {
                last = e;
            }
        }
        if (last instanceof ClassNotFoundException cnfe) throw cnfe;
        if (last instanceof NoSuchFieldException nsfe) throw nsfe;
        throw new ClassNotFoundException("no usable ScreenCapture class found");
    }

    private void hookDisplayControl(ClassLoader classLoader) throws ClassNotFoundException, NoSuchMethodException {
        var displayControlClazz = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE ?
                classLoader.loadClass("com.android.server.display.DisplayControl") :
                SurfaceControl.class;
        var systemServerCl = displayControlClazz.getClassLoader();
        var method = displayControlClazz.getDeclaredMethod(
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM ?
                        "createVirtualDisplay" :
                        "createDisplay", String.class, boolean.class);
        hookE(method).intercept(chain -> {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                var stackTrace = new Throwable().getStackTrace();
                for (var frame : stackTrace) {
                    var name = frame.getMethodName();
                    try {
                        if (name.equals("createVirtualDisplayLocked") &&
                                classLoader.loadClass(frame.getClassName()).getClassLoader() == systemServerCl) {
                            return chain.proceed();
                        }
                    } catch (ClassNotFoundException ignored) {
                    }
                }
            }
            var args = chain.getArgs().toArray();
            args[1] = true;
            return chain.proceed(args);
        });
    }

    private void hookVirtualDisplayAdapter(ClassLoader classLoader) throws ClassNotFoundException {
        int hooked = 0;
        try {
            hooked = hookCreateVirtualDisplayLocked(
                    classLoader.loadClass("com.android.server.display.VirtualDisplayAdapter"));
        } catch (ClassNotFoundException e) {
            log(Log.WARN, TAG, "VirtualDisplayAdapter not found, trying DisplayManagerService");
        }
        if (hooked == 0) {
            // Some builds no longer expose createVirtualDisplayLocked on the adapter
            hooked = hookCreateVirtualDisplayLocked(
                    classLoader.loadClass("com.android.server.display.DisplayManagerService"));
        }
        if (hooked == 0) {
            log(Log.WARN, TAG, "createVirtualDisplayLocked not found, screen record of secure content may fail");
        }
    }

    private int hookCreateVirtualDisplayLocked(Class<?> clazz) {
        int hooked = 0;
        for (var method : clazz.getDeclaredMethods()) {
            if (!method.getName().equals("createVirtualDisplayLocked")) continue;
            var types = method.getParameterTypes();
            // (callback, projection, callerUid, packageName, ..., Surface, flags, ...)
            if (types.length < 4 || types[2] != int.class) continue;

            // Prefer the int that directly follows the Surface parameter, else the first int after the caller uid
            int flagsIndex = -1;
            for (int i = 3; i < types.length - 1; i++) {
                if (types[i] == Surface.class && types[i + 1] == int.class) {
                    flagsIndex = i + 1;
                    break;
                }
            }
            for (int i = 3; flagsIndex < 0 && i < types.length; i++) {
                if (types[i] == int.class) flagsIndex = i;
            }
            if (flagsIndex < 0) {
                log(Log.WARN, TAG, "flag not found in " + method.toGenericString());
                continue;
            }

            final int index = flagsIndex;
            hookE(method).intercept(chain -> {
                var caller = (int) chain.getArg(2);
                if (caller >= 10000 && chain.getArg(1) == null) {
                    // not os and not media projection
                    return chain.proceed();
                }
                var args = chain.getArgs().toArray();
                args[index] = ((int) args[index]) | DisplayManager.VIRTUAL_DISPLAY_FLAG_SECURE;
                return chain.proceed(args);
            });
            hooked++;
        }
        return hooked;
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private void hookActivityTaskManagerService(ClassLoader classLoader) throws ClassNotFoundException, NoSuchMethodException {
        var activityTaskManagerServiceClazz = classLoader.loadClass("com.android.server.wm.ActivityTaskManagerService");
        var iBinderClazz = classLoader.loadClass("android.os.IBinder");
        var iScreenCaptureObserverClazz = classLoader.loadClass("android.app.IScreenCaptureObserver");
        var method = activityTaskManagerServiceClazz.getDeclaredMethod("registerScreenCaptureObserver", iBinderClazz, iScreenCaptureObserverClazz);
        hookE(method).intercept(chain -> null);
    }

    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    private void hookWindowManagerService(ClassLoader classLoader) throws ClassNotFoundException, NoSuchMethodException {
        var windowManagerServiceClazz = classLoader.loadClass("com.android.server.wm.WindowManagerService");
        var iScreenRecordingCallbackClazz = classLoader.loadClass("android.window.IScreenRecordingCallback");
        var method = windowManagerServiceClazz.getDeclaredMethod("registerScreenRecordingCallback", iScreenRecordingCallbackClazz);
        hookE(method).intercept(chain -> false);
    }

    private void hookActivityManagerService(ClassLoader classLoader) throws ClassNotFoundException, NoSuchMethodException {
        var activityTaskManagerServiceClazz = classLoader.loadClass("com.android.server.am.ActivityManagerService");
        var method = activityTaskManagerServiceClazz.getDeclaredMethod("checkPermission", String.class, int.class, int.class);
        hookE(method).intercept(chain -> {
            var permission = chain.getArg(0);
            if ("android.permission.CAPTURE_BLACKOUT_CONTENT".equals(permission)) {
                var args = chain.getArgs().toArray();
                args[0] = "android.permission.READ_FRAME_BUFFER";
                return chain.proceed(args);
            }
            return chain.proceed();
        });
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private void hookHyperOS(ClassLoader classLoader) throws ClassNotFoundException {
        var windowManagerServiceImplClazz = classLoader.loadClass("com.android.server.wm.WindowManagerServiceImpl");
        hookMethods(windowManagerServiceImplClazz, chain -> false, "notAllowCaptureDisplay");
    }

    private void hookScreenshotHardwareBuffer(ClassLoader classLoader) throws ClassNotFoundException, NoSuchMethodException {
        String[] candidates;
        if (isBaklava1OrNewer()) {
            // Android 16 QPR2 / Android 17+: renamed to ScreenCaptureInternal$ScreenshotHardwareBuffer
            candidates = new String[]{
                    "android.window.ScreenCaptureInternal$ScreenshotHardwareBuffer",
                    "android.window.ScreenCapture$ScreenshotHardwareBuffer"
            };
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            candidates = new String[]{"android.window.ScreenCapture$ScreenshotHardwareBuffer"};
        } else {
            candidates = new String[]{"android.view.SurfaceControl$ScreenshotHardwareBuffer"};
        }

        boolean classFound = false;
        boolean hooked = false;
        for (var name : candidates) {
            Class<?> clazz;
            try {
                clazz = classLoader.loadClass(name);
            } catch (ClassNotFoundException ignored) {
                continue;
            }
            classFound = true;
            try {
                var method = clazz.getDeclaredMethod("containsSecureLayers");
                hookE(method).intercept(chain -> false);
                hooked = true;
            } catch (NoSuchMethodException ignored) {
            }
        }
        if (!classFound) {
            throw new ClassNotFoundException(candidates[0]);
        }
        if (!hooked) {
            throw new NoSuchMethodException("containsSecureLayers");
        }
    }

    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    private void hookOplusScreenCapture(ClassLoader classLoader) throws ClassNotFoundException, NoSuchMethodException {
        var oplusScreenCaptureClazz = classLoader.loadClass("com.oplus.screenshot.OplusScreenCapture$CaptureArgs$Builder");
        var method = oplusScreenCaptureClazz.getDeclaredMethod("setUid", long.class);
        hookE(method).intercept(chain -> {
            var args = chain.getArgs().toArray();
            args[0] = -1;
            return chain.proceed(args);
        });
    }

    private void hookOplus(ClassLoader classLoader) throws ClassNotFoundException {
        // caller: com.android.server.wm.OplusLongshotWindowDump#dumpWindows
        var longshotMainClazz = classLoader.loadClass("com.android.server.wm.OplusLongshotMainWindow");
        hookMethods(longshotMainClazz, chain -> false, "hasSecure");
    }

    private void hookOneUI(ClassLoader classLoader) throws ClassNotFoundException {
        var wmScreenshotControllerClazz = classLoader.loadClass("com.android.server.wm.WmScreenshotController");
        int hooked = 0;
        for (var method : wmScreenshotControllerClazz.getDeclaredMethods()) {
            var name = method.getName();
            if ((name.equals("canBeScreenshotTarget") || name.equals("isCaptureTarget"))
                    && method.getReturnType() == boolean.class) {
                hookE(method).intercept(chain -> true);
                hooked++;
            }
        }
        if (hooked == 0) {
            log(Log.WARN, TAG, "no screenshot target method found in WmScreenshotController");
        }
    }

    private int hookMethods(Class<?> clazz, Hooker hooker, String... names) {
        var list = Arrays.asList(names);
        int hooked = 0;
        for (var method : clazz.getDeclaredMethods()) {
            if (list.contains(method.getName())) {
                hookE(method).intercept(hooker);
                hooked++;
            }
        }
        if (hooked == 0) {
            log(Log.WARN, TAG, "no method " + list + " found in " + clazz.getName());
        }
        return hooked;
    }

    private HookBuilder hookE(Executable executable) {
        var builder = hook(executable);

        if (getApiVersion() >= 102) {
            var id = executable.toGenericString();
            builder.setId(id);
            hookedIds.add(id);
        }

        return builder;
    }

    private void hookOplusHardwareBuffer(ClassLoader classLoader) throws ClassNotFoundException, NoSuchMethodException {
        var clazz = classLoader.loadClass("com.oplus.screenshot.OplusScreenCapture$ScreenshotHardwareBuffer");
        var method = clazz.getDeclaredMethod("containsSecureLayers");
        hookE(method).intercept(chain -> false);
    }

    private void hookOplusInfoMonitor(ClassLoader classLoader) throws ClassNotFoundException, NoSuchMethodException {
        var oplusInfoMonitorClazz = classLoader.loadClass("com.oplus.display.OplusInfoMonitor");
        var listenerClazz = classLoader.loadClass("com.oplus.display.OplusInfoMonitor$OplusInfoMonitorListener");
        var method = oplusInfoMonitorClazz.getDeclaredMethod("registerSfEvent", listenerClazz, int.class, String.class);
        hookE(method).intercept(chain -> {
            var listener = chain.getArg(0);
            var tag = chain.getArg(2);
            if ("com.oplus.screenrecordersecure".equals(tag)
                    && listener != null
                    && listener.getClass().getName().startsWith("com.oplus.screenrecorder.")) {
                return null;
            }
            return chain.proceed();
        });
    }

    private void hookOnResume() throws NoSuchMethodException {
        var method = Activity.class.getDeclaredMethod("onResume");
        hookE(method).intercept(chain -> {
            var activity = (Activity) chain.getThisObject();
            new AlertDialog.Builder(activity)
                    .setTitle("Enable Screenshot")
                    .setMessage("Incorrect module usage, remove this app from scope.")
                    .setCancelable(false)
                    .setPositiveButton("OK", (dialog, which) -> System.exit(0))
                    .show();
            return chain.proceed();
        });
    }
}
