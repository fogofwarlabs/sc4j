package demo;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.ServiceLoader;
import java.util.concurrent.ExecutionException;

/**
 * Runs what ordinary mod code uses of the JDK. Each line of the result is one part.
 */
public final class Everyday {
    public static String run() throws IOException, InterruptedException, ExecutionException, GeneralSecurityException {
        return String.join("\n", List.of(Language.run(), Threads.run(), Streams.run(), Pictures.run(), Values.run(), runServices()));
    }

    private static String runServices() {
        StringBuilder names = new StringBuilder();

        for (Runnable service : ServiceLoader.load(Runnable.class, Everyday.class.getClassLoader())) {
            names.append(service);
        }

        return names + " " + ResourceBundle.getBundle("demo.words", Locale.ROOT).getString("hello");
    }

    private Everyday() {
    }
}
