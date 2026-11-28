package dev.glassbreakcompat.client;

import dev.glassbreakcompat.ClientCompatConfig;

import java.lang.reflect.Method;

/** Detects an active shader pack (Iris / Oculus) without a hard dependency on it. */
public final class ShaderCompat {
    private static Object irisApi;
    private static Method inUse;
    private static boolean looked;

    private ShaderCompat() {}

    /** True when bullet holes should be drawn with plain vanilla particle rendering. */
    public static boolean useVanillaHoleRenderer() {
        if (ClientCompatConfig.ALWAYS_COMPAT_HOLES.get()) return true;
        return ClientCompatConfig.COMPAT_HOLES_WITH_SHADERS.get() && shaderPackActive();
    }

    public static boolean shaderPackActive() {
        if (!looked) {
            looked = true;
            try {
                Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                irisApi = api.getMethod("getInstance").invoke(null);
                inUse = api.getMethod("isShaderPackInUse");
            } catch (Throwable absent) {
                irisApi = null;
            }
        }
        if (irisApi == null) return false;
        try {
            return (boolean) inUse.invoke(irisApi);
        } catch (Throwable t) {
            return false;
        }
    }
}
