package falcon;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

final class JavaInteropTest {
    public interface TwoMethods { long first(); String second(String value); }
    public static final class Fixture {
        public static Runnable callback;
        public static void store(Runnable value) { callback = value; }
    }
    static int run() throws Exception {
        Object builder = JavaInterop.invoke("java.construct", List.of("java.lang.StringBuilder", List.of(), List.of()));
        JavaInterop.invoke("java.call", List.of(builder, "append", List.of("java.lang.String"), List.of("Falcon")));
        Object result = JavaInterop.invoke("java.call", List.of(builder, "toString", List.of(), List.of()));
        if (!result.equals("Falcon")) throw new AssertionError("Java constructor/method failed");
        result = JavaInterop.invoke("java.callStatic", List.of("java.lang.Math", "max", List.of("int", "int"), List.of(2L, 9L)));
        if (!result.equals(9L)) throw new AssertionError("Java numeric conversion failed");
        result = JavaInterop.invoke("java.getStatic", List.of("java.lang.Integer", "MAX_VALUE"));
        if (!result.equals((long) Integer.MAX_VALUE)) throw new AssertionError("Java field conversion failed");
        try {
            JavaInterop.invoke("java.callStatic", List.of("java.lang.Math", "abs", List.of("int"), List.of(Long.MAX_VALUE)));
            throw new AssertionError("Java narrowing overflow was accepted");
        } catch (IllegalArgumentException expected) { }
        Path source = Files.createTempFile("falcon-java-callback-", ".fc");
        try {
            Files.writeString(source, """
                use "native/java.fc" as j
                func main() {
                    var callback = j.implement("java.util.function.IntUnaryOperator", (args: list) => 42)
                    say(j.call(callback, "applyAsInt", ["int"], [5]))
                    var later = j.implement("java.lang.Runnable", (args: list) => say("late callback"))
                    j.callStatic("falcon.JavaInteropTest$Fixture", "store", ["java.lang.Runnable"], [later])
                    var dispatch = j.proxy(["java.lang.Runnable", "java.lang.AutoCloseable"], (method: string, values: list) => say(method))
                    j.call(dispatch, "run", [], [])
                    j.call(dispatch, "close", [], [])
                }
                """);
            var bytes = new ByteArrayOutputStream();
            EmbeddedScript.run(source, "main", List.of(), new PrintStream(bytes, true, StandardCharsets.UTF_8), 1000);
            if (!bytes.toString(StandardCharsets.UTF_8).replace("\r\n", "\n").trim().equals("42\nrun\nclose"))
                throw new AssertionError("Falcon lambda to Java interface failed: " + bytes);
            Fixture.callback.run();
            if (!bytes.toString(StandardCharsets.UTF_8).contains("late callback"))
                throw new AssertionError("Callback did not survive initialization");
            Fixture.callback = null;
        } finally { Files.deleteIfExists(source); }
        Path imports = Files.createTempFile("falcon-java-import-", ".fc");
        try {
            Files.writeString(imports, """
                use java:java.lang.Math
                use java:java.lang.StringBuilder as Builder
                use java:java.lang.Integer as Int
                use "native/java.fc" as j
                func main() {
                    say(Math.max(2, 9))
                    var b = Builder.construct("Falcon")
                    say(j.autoCall(b, "toString", []))
                    say(Int.field("MAX_VALUE"))
                }
                """);
            var bytes = new ByteArrayOutputStream();
            EmbeddedScript.run(imports, "main", List.of(), new PrintStream(bytes), 1000);
            if (!bytes.toString(StandardCharsets.UTF_8).replace("\r\n", "\n").equals("9\nFalcon\n2147483647\n"))
                throw new AssertionError("Direct Java imports failed: " + bytes);
        } finally { Files.deleteIfExists(imports); }
        try {
            JavaInterop.invoke("java.autoStatic", java.util.Arrays.asList("java.lang.String", "valueOf", java.util.Arrays.asList((Object)null)));
            throw new AssertionError("Ambiguous Java overload was accepted");
        } catch (IllegalArgumentException expected) {
            if (!expected.getMessage().contains("Ambiguous")) throw expected;
        }
        Object proxy = JavaInterop.invoke("java.proxy", List.of(List.of("falcon.JavaInteropTest$TwoMethods", "java.lang.Runnable"),
                (JavaInterop.DispatchCallback) (method, arguments) -> switch (method) {
                    case "first" -> 7L; case "second" -> "hello " + arguments.get(0); default -> null;
                }));
        if (((TwoMethods)proxy).first() != 7 || !((TwoMethods)proxy).second("Falcon").equals("hello Falcon"))
            throw new AssertionError("Multi-method interface dispatch failed");
        ((Runnable)proxy).run();
        return 9;
    }
}
