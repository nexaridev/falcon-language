package falcon;

import java.lang.reflect.Array;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.List;

/** Public Java calls, conservative overload inference and retained interface callbacks. */
final class JavaInterop {
    interface Callback { Object call(List<Object> arguments); }
    interface DispatchCallback { Object call(String method, List<Object> arguments); }
    private JavaInterop() {}

    static Object invoke(String operation, List<Object> a) throws Exception {
        return switch (operation) {
            case "java.autoConstruct", "java.autoStatic", "java.autoCall" -> automatic(operation, a);
            case "java.construct" -> {
                Class<?>[] signature = signature((List<?>) a.get(1));
                yield normalize(load((String) a.get(0)).getConstructor(signature)
                        .newInstance(arguments(signature, (List<?>) a.get(2))));
            }
            case "java.call", "java.callStatic" -> {
                boolean isStatic = operation.equals("java.callStatic");
                Class<?> owner = isStatic ? load((String) a.get(0)) : a.get(0).getClass();
                Class<?>[] signature = signature((List<?>) a.get(2));
                Method method = accessible(owner, (String) a.get(1), signature);
                if (Modifier.isStatic(method.getModifiers()) != isStatic)
                    throw new IllegalArgumentException("Use callStatic for static methods and call for instance methods.");
                yield normalize(method.invoke(isStatic ? null : a.get(0), arguments(signature, (List<?>) a.get(3))));
            }
            case "java.getField", "java.getStatic", "java.setField", "java.setStatic" -> {
                boolean isStatic = operation.endsWith("Static");
                Class<?> owner = isStatic ? load((String) a.get(0)) : a.get(0).getClass();
                var field = owner.getField((String) a.get(1));
                if (Modifier.isStatic(field.getModifiers()) != isStatic) throw new IllegalArgumentException("Field static/instance mismatch.");
                Object target = isStatic ? null : a.get(0);
                if (operation.startsWith("java.set")) { field.set(target, convert(a.get(2), field.getType())); yield null; }
                yield normalize(field.get(target));
            }
            case "java.implement" -> implement(load((String) a.get(0)), a.get(1));
            case "java.proxy" -> proxy((List<?>) a.get(0), (DispatchCallback) a.get(1));
            default -> throw new IllegalArgumentException("Unknown Java operation: " + operation);
        };
    }

    // Prefer exact Falcon/JVM types, reject ties rather than choosing an arbitrary overload.
    private static Object automatic(String operation, List<Object> a) throws Exception {
        boolean constructor = operation.equals("java.autoConstruct");
        boolean staticCall = operation.equals("java.autoStatic");
        Class<?> owner = constructor || staticCall ? load((String) a.get(0)) : a.get(0).getClass();
        List<?> values = (List<?>) a.get(constructor ? 1 : 2);
        java.lang.reflect.Executable best = null;
        int bestScore = Integer.MAX_VALUE; boolean ambiguous = false;
        java.lang.reflect.Executable[] members = constructor ? owner.getConstructors() : owner.getMethods();
        for (var member : members) {
            if (member instanceof Method method && (!method.getName().equals(a.get(1))
                    || Modifier.isStatic(method.getModifiers()) != staticCall || method.isBridge() || method.isSynthetic())) continue;
            Class<?>[] types = member.getParameterTypes();
            if (types.length != values.size()) continue;
            int score = 0; boolean valid = true;
            for (int i = 0; i < types.length; i++) {
                try { convert(values.get(i), types[i]); score += conversionScore(values.get(i), types[i]); }
                catch (IllegalArgumentException e) { valid = false; break; }
            }
            if (!valid) continue;
            if (score < bestScore) { best = member; bestScore = score; ambiguous = false; }
            else if (score == bestScore && best != null
                    && !Arrays.equals(best.getParameterTypes(), types)) ambiguous = true;
        }
        String label = owner.getName() + (constructor ? " constructor" : "." + a.get(1));
        if (best == null) throw new IllegalArgumentException("No compatible public Java overload: " + label + ". Use the explicit-signature Java bridge.");
        if (ambiguous) throw new IllegalArgumentException("Ambiguous Java overload: " + label + ". Use the explicit-signature Java bridge.");
        Object[] converted = arguments(best.getParameterTypes(), values);
        try {
            if (best instanceof java.lang.reflect.Constructor<?> ctor) return normalize(ctor.newInstance(converted));
            Method method = accessible(owner, best.getName(), best.getParameterTypes());
            return normalize(method.invoke(staticCall ? null : a.get(0), converted));
        } catch (java.lang.reflect.InvocationTargetException e) {
            throw new IllegalArgumentException("Java call failed: " + label + ": " + e.getCause(), e.getCause());
        }
    }

    private static int conversionScore(Object value, Class<?> type) {
        if (value == null) return 10;
        if (type == value.getClass()) return 0;
        if ((value instanceof Long && type == long.class) || (value instanceof Double && type == double.class)
                || (value instanceof Boolean && type == boolean.class)) return 0;
        if (value instanceof Long && (type == int.class || type == Integer.class)) return 2;
        if (value instanceof Long && (type == double.class || type == Double.class)) return 4;
        if (type == Object.class) return 20;
        if (type.isInstance(value)) return 8;
        return 6;
    }

    private static Object proxy(List<?> names, DispatchCallback callback) throws ClassNotFoundException {
        if (names.isEmpty()) throw new IllegalArgumentException("proxy needs at least one public interface.");
        Class<?>[] types = signature(names);
        for (Class<?> type : types) if (!type.isInterface() || !Modifier.isPublic(type.getModifiers()))
            throw new IllegalArgumentException("proxy accepts public interfaces only: " + type.getName());
        return Proxy.newProxyInstance(JavaInterop.class.getClassLoader(), types, (instance, method, args) -> {
            if (isObjectMethod(method)) return switch (method.getName()) {
                case "toString" -> "Falcon proxy " + names;
                case "hashCode" -> System.identityHashCode(instance);
                case "equals" -> instance == args[0];
                default -> throw new UnsupportedOperationException(method.getName());
            };
            if (method.isDefault()) return java.lang.reflect.InvocationHandler.invokeDefault(instance, method, args);
            var values = new java.util.ArrayList<Object>();
            if (args != null) for (Object argument : args) values.add(normalize(argument));
            Object result = callback.call(method.getName(), values);
            return method.getReturnType() == void.class ? null : convert(result, method.getReturnType());
        });
    }

    private static Object implement(Class<?> type, Object handler) {
        if (!type.isInterface() || !(handler instanceof Callback callback))
            throw new IllegalArgumentException("implement needs a public functional interface and a Falcon lambda.");
        var methods = Arrays.stream(type.getMethods()).filter(m -> Modifier.isAbstract(m.getModifiers()))
                .filter(m -> !isObjectMethod(m)).map(m -> m.getName() + Arrays.toString(m.getParameterTypes())).distinct().toList();
        if (methods.size() != 1) throw new IllegalArgumentException("Only single-abstract-method interfaces are supported.");
        return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, args) -> {
            if (isObjectMethod(method)) return switch (method.getName()) {
                case "toString" -> "Falcon callback " + type.getName();
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> proxy == args[0];
                default -> throw new UnsupportedOperationException();
            };
            if (method.isDefault()) return java.lang.reflect.InvocationHandler.invokeDefault(proxy, method, args);
            var values = new java.util.ArrayList<Object>();
            if (args != null) for (Object arg : args) values.add(normalize(arg));
            Object result = callback.call(values);
            return method.getReturnType() == void.class ? null : convert(result, method.getReturnType());
        });
    }

    private static boolean isObjectMethod(Method method) {
        try { Object.class.getMethod(method.getName(), method.getParameterTypes()); return true; }
        catch (NoSuchMethodException e) { return false; }
    }

    // JDK/Fabric collections can have non-public implementation classes.
    private static Method accessible(Class<?> owner, String name, Class<?>[] signature) throws NoSuchMethodException {
        Method candidate = owner.getMethod(name, signature);
        if (Modifier.isPublic(candidate.getDeclaringClass().getModifiers())) return candidate;
        for (Class<?> type : owner.getInterfaces()) {
            try { return accessible(type, name, signature); } catch (NoSuchMethodException ignored) { }
        }
        if (owner.getSuperclass() != null) return accessible(owner.getSuperclass(), name, signature);
        throw new NoSuchMethodException("No public declaration of " + owner.getName() + "." + name);
    }

    private static Class<?> load(String name) throws ClassNotFoundException {
        if (name.endsWith("[]")) return Array.newInstance(load(name.substring(0, name.length() - 2)), 0).getClass();
        return switch (name) {
            case "boolean" -> boolean.class; case "byte" -> byte.class; case "short" -> short.class;
            case "int" -> int.class; case "long" -> long.class; case "float" -> float.class;
            case "double" -> double.class; case "char" -> char.class;
            default -> Class.forName(name, true, JavaInterop.class.getClassLoader());
        };
    }
    private static Class<?>[] signature(List<?> names) throws ClassNotFoundException {
        Class<?>[] types = new Class<?>[names.size()];
        for (int i = 0; i < types.length; i++) types[i] = load((String) names.get(i));
        return types;
    }
    private static Object[] arguments(Class<?>[] types, List<?> values) {
        if (types.length != values.size()) throw new IllegalArgumentException("Java signature and argument counts differ.");
        Object[] args = new Object[types.length];
        for (int i = 0; i < args.length; i++) args[i] = convert(values.get(i), types[i]);
        return args;
    }
    private static Object convert(Object value, Class<?> type) {
        if (value == null && !type.isPrimitive()) return null;
        if (value != null && type.isInstance(value)) return value;
        if (type.isArray() && value instanceof List<?> list) {
            Object array = Array.newInstance(type.getComponentType(), list.size());
            for (int i = 0; i < list.size(); i++) Array.set(array, i, convert(list.get(i), type.getComponentType()));
            return array;
        }
        if (value instanceof Long n) {
            long x = n;
            if (type == long.class || type == Long.class) return x;
            if ((type == int.class || type == Integer.class) && x >= Integer.MIN_VALUE && x <= Integer.MAX_VALUE) return (int) x;
            if ((type == short.class || type == Short.class) && x >= Short.MIN_VALUE && x <= Short.MAX_VALUE) return (short) x;
            if ((type == byte.class || type == Byte.class) && x >= Byte.MIN_VALUE && x <= Byte.MAX_VALUE) return (byte) x;
            if (type == double.class || type == Double.class) return (double) x;
            if (type == float.class || type == Float.class) return (float) x;
        }
        if (value instanceof Double n) {
            if (type == double.class || type == Double.class) return n;
            if ((type == float.class || type == Float.class) && Double.isFinite(n) && Math.abs(n) <= Float.MAX_VALUE) return n.floatValue();
        }
        if (value instanceof Boolean && type == boolean.class) return value;
        if (value instanceof String s && s.length() == 1 && (type == char.class || type == Character.class)) return s.charAt(0);
        throw new IllegalArgumentException("Cannot convert Java argument to " + type.getTypeName());
    }
    static Object normalize(Object value) {
        if (value instanceof Integer || value instanceof Short || value instanceof Byte) return ((Number) value).longValue();
        if (value instanceof Float) return ((Float) value).doubleValue();
        if (value instanceof Character) return value.toString();
        return value;
    }
}
