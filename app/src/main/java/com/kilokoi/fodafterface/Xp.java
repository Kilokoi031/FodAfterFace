// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 zyl6932 (HyperMusicCover, https://github.com/zyl6932/HyperMusicCover)
// Modifications Copyright (C) 2026 Lewewe (HyperMusicCover-Enhanced, https://github.com/Lewewe/HyperMusicCover-Enhanced)
// Extracted from HyperMusicCover-Enhanced for the standalone FodAfterFace module.
package com.kilokoi.fodafterface;

import android.util.Log;

import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import io.github.libxposed.api.XposedInterface;

/**
 * A small subset of the classic XposedHelpers, implemented on plain reflection.
 *
 * The modern Xposed API (io.github.libxposed, API 102) deliberately ships no helpers: it gives
 * you {@link XposedInterface#hook(Executable)} over a java.lang.reflect.Executable and nothing
 * else. Reading a private field off a hooked instance, calling a method by name, and hooking
 * every overload of a name therefore all go through reflection here.
 *
 * This file is adapted from HyperMusicCover-Enhanced's Xp.java (AGPL-3.0-only); only the pieces
 * the fingerprint-after-face-unlock feature needs are kept.
 */
final class Xp {

    private Xp() {
    }

    private static volatile XposedInterface sApi;

    static void attach(XposedInterface api) {
        sApi = api;
    }

    static XposedInterface api() {
        XposedInterface api = sApi;
        if (api == null) throw new IllegalStateException("Xposed framework not attached yet");
        return api;
    }

    // ---------------------------------------------------------------- logging

    /** The framework log, which is where LSPosed collects module output. */
    static void log(String msg) {
        write(Log.INFO, msg);
    }

    /** Something that did not work: a hook, a lookup, a call. Always written. */
    static void w(String msg) {
        write(Log.WARN, msg);
    }

    private static void write(int priority, String msg) {
        XposedInterface api = sApi;
        if (api != null) api.log(priority, "FodAfterFace", msg);
        else Log.println(priority, "FodAfterFace", msg);
    }

    // ---------------------------------------------------------------- lookup

    static Class<?> findClass(String name, ClassLoader loader) {
        try {
            return Class.forName(name, false, loader);
        } catch (ClassNotFoundException e) {
            throw new IllegalArgumentException("no class " + name, e);
        }
    }

    // ---------------------------------------------------------------- hooking

    /** Every overload of a name, the way XposedBridge.hookAllMethods worked. */
    static List<XposedInterface.HookHandle> hookAll(Class<?> cls, String name,
                                                    XposedInterface.Hooker hooker) {
        List<XposedInterface.HookHandle> handles = new ArrayList<>();
        for (Method m : cls.getDeclaredMethods()) {
            if (m.getName().equals(name)) handles.add(api().hook(m).intercept(hooker));
        }
        if (handles.isEmpty()) {
            throw new IllegalArgumentException("no method " + cls.getName() + "." + name);
        }
        return handles;
    }

    /**
     * A lambda body, under either name D8 may have given it. A lambda compiles to a synthetic
     * lambda$enclosing$N method, but when a subclass has to reach it D8 appends the declaring
     * class instead. Matching only the plain name breaks on such builds, so both forms match.
     */
    static List<XposedInterface.HookHandle> hookAllLambdas(Class<?> cls, String name,
                                                           XposedInterface.Hooker hooker) {
        List<XposedInterface.HookHandle> handles = new ArrayList<>();
        String mangled = name + "$";
        for (Method m : cls.getDeclaredMethods()) {
            String n = m.getName();
            if (n.equals(name) || n.startsWith(mangled)) {
                handles.add(api().hook(m).intercept(hooker));
            }
        }
        if (handles.isEmpty()) {
            throw new IllegalArgumentException("no method " + cls.getName() + "." + name
                    + " (nor " + mangled + "<class>)");
        }
        return handles;
    }

    static XposedInterface.HookHandle hook(Executable target, XposedInterface.Hooker hooker) {
        return api().hook(target).intercept(hooker);
    }

    // ---------------------------------------------------------------- fields

    private static final ClassValue<java.util.concurrent.ConcurrentHashMap<String, Field>>
            DECLARED_FIELDS =
            new ClassValue<java.util.concurrent.ConcurrentHashMap<String, Field>>() {
                @Override
                protected java.util.concurrent.ConcurrentHashMap<String, Field> computeValue(
                        Class<?> type) {
                    java.util.concurrent.ConcurrentHashMap<String, Field> byName =
                            new java.util.concurrent.ConcurrentHashMap<>();
                    for (Field f : type.getDeclaredFields()) {
                        try {
                            f.setAccessible(true);
                        } catch (Throwable ignored) {
                        }
                        byName.put(f.getName(), f);
                    }
                    return byName;
                }
            };

    private static Field field(Object obj, String name) {
        for (Class<?> c = obj.getClass(); c != null; c = c.getSuperclass()) {
            Field f = DECLARED_FIELDS.get(c).get(name);
            if (f != null) return f;
        }
        throw new IllegalArgumentException("no field " + obj.getClass().getName() + "." + name);
    }

    static Object getObjectField(Object obj, String name) {
        try {
            return field(obj, name).get(obj);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    static void setBooleanField(Object obj, String name, boolean value) {
        try {
            field(obj, name).setBoolean(obj, value);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    // ---------------------------------------------------------------- calling

    /** Call by name, matching on arity and assignability the way XposedHelpers did. */
    static Object callMethod(Object obj, String name, Object... args) {
        Method m = findMethod(obj.getClass(), name, args);
        try {
            return m.invoke(obj, args);
        } catch (ReflectiveOperationException e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            throw new IllegalStateException(obj.getClass().getName() + "." + name + " threw", cause);
        }
    }

    private static final ClassValue<java.util.concurrent.ConcurrentHashMap<String, List<Method>>>
            DECLARED_METHODS =
            new ClassValue<java.util.concurrent.ConcurrentHashMap<String, List<Method>>>() {
                @Override
                protected java.util.concurrent.ConcurrentHashMap<String, List<Method>> computeValue(
                        Class<?> type) {
                    java.util.concurrent.ConcurrentHashMap<String, List<Method>> byName =
                            new java.util.concurrent.ConcurrentHashMap<>();
                    for (Method m : type.getDeclaredMethods()) {
                        try {
                            m.setAccessible(true);
                        } catch (Throwable ignored) {
                        }
                        List<Method> prev = byName.get(m.getName());
                        if (prev == null) {
                            prev = new ArrayList<>();
                            byName.put(m.getName(), prev);
                        }
                        prev.add(m);
                    }
                    return byName;
                }
            };

    private static Method findMethod(Class<?> cls, String name, Object[] args) {
        for (Class<?> c = cls; c != null; c = c.getSuperclass()) {
            List<Method> cands = DECLARED_METHODS.get(c).get(name);
            if (cands == null) continue;
            for (Method m : cands) {
                Class<?>[] p = m.getParameterTypes();
                if (p.length != args.length) continue;
                boolean fits = true;
                for (int i = 0; i < p.length && fits; i++) fits = accepts(p[i], args[i]);
                if (fits) return m;
            }
        }
        throw new IllegalArgumentException("no method " + cls.getName() + "." + name
                + "/" + args.length);
    }

    private static boolean accepts(Class<?> param, Object arg) {
        if (arg == null) return !param.isPrimitive();
        if (param.isPrimitive()) return boxed(param) == arg.getClass();
        return param.isAssignableFrom(arg.getClass());
    }

    private static Class<?> boxed(Class<?> primitive) {
        if (primitive == boolean.class) return Boolean.class;
        if (primitive == byte.class) return Byte.class;
        if (primitive == char.class) return Character.class;
        if (primitive == short.class) return Short.class;
        if (primitive == int.class) return Integer.class;
        if (primitive == long.class) return Long.class;
        if (primitive == float.class) return Float.class;
        if (primitive == double.class) return Double.class;
        return primitive;
    }
}
